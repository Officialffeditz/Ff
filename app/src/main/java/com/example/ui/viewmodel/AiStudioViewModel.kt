package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.repository.AiCoachRepository
import com.example.data.repository.CoachModelTier
import com.example.data.repository.StudioImageResolution
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CoachChatMessage(
    val id: String,
    val isFromUser: Boolean,
    val text: String,
    val modelLabel: String? = null
)

sealed interface TtsUiState {
    data object Idle : TtsUiState
    data object Generating : TtsUiState
    data object Playing : TtsUiState
    data class Ready(val byteCount: Int) : TtsUiState
    data class Error(val message: String) : TtsUiState
}

sealed interface ImageStudioUiState {
    data object Idle : ImageStudioUiState
    data object Loading : ImageStudioUiState
    data class Success(val bitmap: Bitmap, val resolution: StudioImageResolution) : ImageStudioUiState
    data class Error(val message: String) : ImageStudioUiState
}

class AiStudioViewModel(
    private val aiRepository: AiCoachRepository = AiCoachRepository()
) : ViewModel() {

    private val _selectedTier = MutableStateFlow(CoachModelTier.GENERAL)
    val selectedTier: StateFlow<CoachModelTier> = _selectedTier.asStateFlow()

    private val _messages = MutableStateFlow(
        listOf(
            CoachChatMessage(
                id = "welcome",
                isFromUser = false,
                text = "Welcome to Focuss Coach. Tell me what usually pulls you off-track—games, short video feeds, or late-night browsing—and we'll design a realistic schedule and strictness plan.",
                modelLabel = CoachModelTier.GENERAL.displayName
            )
        )
    )
    val messages: StateFlow<List<CoachChatMessage>> = _messages.asStateFlow()

    private val _isChatStreaming = MutableStateFlow(false)
    val isChatStreaming: StateFlow<Boolean> = _isChatStreaming.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _ttsState = MutableStateFlow<TtsUiState>(TtsUiState.Idle)
    val ttsState: StateFlow<TtsUiState> = _ttsState.asStateFlow()

    private val _selectedVoice = MutableStateFlow("Kore")
    val selectedVoice: StateFlow<String> = _selectedVoice.asStateFlow()

    private val _selectedResolution = MutableStateFlow(StudioImageResolution.RES_1K)
    val selectedResolution: StateFlow<StudioImageResolution> = _selectedResolution.asStateFlow()

    private val _imageState = MutableStateFlow<ImageStudioUiState>(ImageStudioUiState.Idle)
    val imageState: StateFlow<ImageStudioUiState> = _imageState.asStateFlow()

    private var ttsJob: Job? = null

    fun selectModelTier(tier: CoachModelTier) {
        _selectedTier.value = tier
        val history = buildHistoryContents()
        aiRepository.startOrSwitchChat(tier, history)
    }

    fun sendChatMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _isChatStreaming.value) return

        val tier = _selectedTier.value
        val userMsg = CoachChatMessage(
            id = "u_${System.currentTimeMillis()}",
            isFromUser = true,
            text = prompt
        )
        val assistantMsgId = "m_${System.currentTimeMillis() + 1}"
        val historyBeforeTurn = buildHistoryContents()

        _chatError.value = null
        _isChatStreaming.value = true
        _messages.value = _messages.value + userMsg + CoachChatMessage(
            id = assistantMsgId,
            isFromUser = false,
            text = "",
            modelLabel = tier.displayName
        )

        viewModelScope.launch {
            try {
                aiRepository.sendMessageStream(tier, prompt, historyBeforeTurn).collect { partial ->
                    updateAssistantMessage(assistantMsgId, partial)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Coach chat timed out", e)
                removeEmptyAssistant(assistantMsgId)
                _chatError.value = "Coach timed out after 60 seconds. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Coach chat failed", e)
                removeEmptyAssistant(assistantMsgId)
                _chatError.value = e.localizedMessage ?: "Unable to reach Focus Coach right now."
            } finally {
                _isChatStreaming.value = false
            }
        }
    }

    fun selectVoice(voice: String) {
        _selectedVoice.value = voice
    }

    fun speakText(scriptText: String) {
        val cleanText = scriptText.trim()
        if (cleanText.isEmpty()) {
            _ttsState.value = TtsUiState.Error("Enter text to synthesize a focus briefing.")
            return
        }
        ttsJob?.cancel()
        ttsJob = viewModelScope.launch {
            _ttsState.value = TtsUiState.Generating
            try {
                val audioBytes = aiRepository.generateSpeechAudio(cleanText, _selectedVoice.value)
                _ttsState.value = TtsUiState.Playing
                aiRepository.playPcmAudio(audioBytes)
                _ttsState.value = TtsUiState.Ready(audioBytes.size)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "TTS timed out", e)
                _ttsState.value = TtsUiState.Error("Audio briefing timed out after 60 seconds.")
            } catch (e: CancellationException) {
                _ttsState.value = TtsUiState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "TTS generation failed", e)
                _ttsState.value = TtsUiState.Error(e.localizedMessage ?: "Failed to generate focus audio.")
            }
        }
    }

    fun stopSpeech() {
        ttsJob?.cancel()
        _ttsState.value = TtsUiState.Idle
    }

    fun selectResolution(resolution: StudioImageResolution) {
        _selectedResolution.value = resolution
    }

    fun generateBackdrop(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) {
            _imageState.value = ImageStudioUiState.Error("Describe the calm focus scene you want to generate.")
            return
        }
        val res = _selectedResolution.value
        viewModelScope.launch {
            _imageState.value = ImageStudioUiState.Loading
            try {
                val bitmap = aiRepository.generateFocusBackdrop(clean, res)
                _imageState.value = ImageStudioUiState.Success(bitmap, res)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Backdrop generation timed out", e)
                _imageState.value = ImageStudioUiState.Error("Image generation timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Backdrop generation failed", e)
                _imageState.value = ImageStudioUiState.Error(
                    e.localizedMessage ?: "Image generation failed."
                )
            }
        }
    }

    private fun buildHistoryContents(): List<Content> =
        _messages.value
            .filter { it.id != "welcome" && it.text.isNotBlank() }
            .map { msg ->
                content(role = if (msg.isFromUser) "user" else "model") {
                    text(msg.text)
                }
            }

    private fun updateAssistantMessage(id: String, text: String) {
        _messages.value = _messages.value.map {
            if (it.id == id) it.copy(text = text) else it
        }
    }

    private fun removeEmptyAssistant(id: String) {
        _messages.value = _messages.value.filterNot { it.id == id && it.text.isBlank() }
    }

    companion object {
        private const val TAG = "AiStudioViewModel"

        fun provideFactory(): ViewModelProvider.Factory = viewModelFactory {
            initializer { AiStudioViewModel() }
        }
    }
}
