package com.example.data.repository

import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class CoachModelTier(
    val displayName: String,
    val modelId: String,
    val subtitle: String
) {
    GENERAL("Balanced Coach", "gemini-3.8-flash", "General focus coaching & daily check-ins"),
    DEEP_REASONING("Deep Strategist", "gemini-4-argon", "Complex habit architecture & schedule planning"),
    FAST("Quick Nudge", "gemini-3.5-flash-lite", "Ultra-fast anti-procrastination prompts")
}

enum class StudioImageResolution(
    val label: String,
    val description: String
) {
    RES_1K("1K", "1024px • Fast"),
    RES_2K("2K", "2048px • Crisp"),
    RES_4K("4K", "4096px • Studio")
}

class AiCoachRepository {

    private var activeChat: Chat? = null
    private var activeTier: CoachModelTier? = null

    private fun systemInstructionText(): Content = content {
        text(
            "You are the Focuss Deep-Work Coach, a calm, practical behavioral productivity strategist inside an Android distraction-prevention app. " +
                "Help the user build sustainable focus routines, choose realistic session lengths, configure strict vs flexible shields, and overcome urges to check distracting games or social feeds. " +
                "Keep replies structured, empathetic, concise, and actionable. " +
                "Never claim to directly control Android OS permissions—remind users that Focuss enforces blocking locally and deterministically on-device."
        )
    }

    fun startOrSwitchChat(
        tier: CoachModelTier,
        existingHistory: List<Content> = emptyList()
    ) {
        val model = Firebase.ai.generativeModel(
            modelName = tier.modelId,
            systemInstruction = systemInstructionText()
        )
        activeTier = tier
        activeChat = model.startChat(history = existingHistory)
    }

    fun sendMessageStream(
        tier: CoachModelTier,
        userMessage: String,
        history: List<Content>
    ): Flow<String> = flow {
        if (activeChat == null || activeTier != tier) {
            startOrSwitchChat(tier, history)
        }
        val chat = activeChat ?: error("Chat initialization failed")
        val accumulated = StringBuilder()
        withTimeout(60_000L) {
            chat.sendMessageStream(userMessage).collect { chunk ->
                val text = chunk.text.orEmpty()
                if (text.isNotEmpty()) {
                    accumulated.append(text)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("Coach returned an empty response.")
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun generateSpeechAudio(
        scriptText: String,
        voiceName: String = "Kore"
    ): ByteArray = withTimeout(60_000L) {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
                voice = Voice(voiceName)
            )
        }
        val ttsModel = Firebase.ai.generativeModel(
            modelName = "gemini-3.1-flash-tts-preview",
            generationConfig = config
        )
        val response = ttsModel.generateContent(scriptText)
        val audioPart = response.candidates.firstOrNull()
            ?.content?.parts
            ?.filterIsInstance<InlineDataPart>()
            ?.firstOrNull { it.mimeType.startsWith("audio/") }
            ?: throw IllegalStateException("No audio stream returned by Gemini TTS.")

        val bytes = audioPart.inlineData
        if (bytes.isEmpty()) {
            throw IllegalStateException("TTS returned an empty audio payload.")
        }
        bytes
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun generateFocusBackdrop(
        prompt: String,
        resolution: StudioImageResolution
    ): Bitmap = withTimeout(60_000L) {
        val sizeEnum = when (resolution) {
            StudioImageResolution.RES_1K -> ImageSize.SIZE_1K
            StudioImageResolution.RES_2K -> ImageSize.SIZE_2K
            StudioImageResolution.RES_4K -> ImageSize.SIZE_4K
        }
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            imageConfig = ImageConfig.builder()
                .setImageSize(sizeEnum)
                .build()
        }
        val imageModel = Firebase.ai.generativeModel(
            modelName = "gemini-3-pro-image",
            generationConfig = config
        )
        val fullPrompt = "Calm, distraction-free minimalist wallpaper artwork for a focus session: $prompt. Clean composition, no text or watermarks."
        val response = imageModel.generateContent(fullPrompt)
        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts
            ?.filterIsInstance<ImagePart>()
            ?.firstOrNull()
        imagePart?.image ?: throw IllegalStateException("No image was returned by the model.")
    }

    suspend fun playPcmAudio(rawBytes: ByteArray) = withContext(Dispatchers.IO) {
        val pcmBytes = if (rawBytes.size > 44 &&
            rawBytes[0] == 'R'.code.toByte() &&
            rawBytes[1] == 'I'.code.toByte() &&
            rawBytes[2] == 'F'.code.toByte() &&
            rawBytes[3] == 'F'.code.toByte()
        ) {
            rawBytes.copyOfRange(44, rawBytes.size)
        } else {
            rawBytes
        }

        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcmBytes.size.coerceAtMost(65536))

        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        try {
            audioTrack.play()
            var offset = 0
            val chunkSize = 4096
            while (offset < pcmBytes.size) {
                val len = minOf(chunkSize, pcmBytes.size - offset)
                val written = audioTrack.write(pcmBytes, offset, len)
                if (written < 0) break
                offset += written
            }
            audioTrack.stop()
        } catch (e: CancellationException) {
            try {
                audioTrack.pause()
                audioTrack.flush()
            } catch (_: Exception) {
            }
            throw e
        } catch (e: Exception) {
            Log.e("AiCoachRepo", "AudioTrack playback failed", e)
            throw e
        } finally {
            audioTrack.release()
        }
    }
}
