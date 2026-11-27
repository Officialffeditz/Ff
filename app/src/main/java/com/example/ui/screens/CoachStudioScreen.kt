package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.repository.CoachModelTier
import com.example.data.repository.StudioImageResolution
import com.example.ui.viewmodel.CoachChatMessage
import com.example.ui.viewmodel.ImageStudioUiState
import com.example.ui.viewmodel.TtsUiState

@Composable
fun CoachStudioScreen(
    selectedTier: CoachModelTier,
    messages: List<CoachChatMessage>,
    isChatStreaming: Boolean,
    chatError: String?,
    selectedVoice: String,
    ttsState: TtsUiState,
    selectedResolution: StudioImageResolution,
    imageState: ImageStudioUiState,
    onSelectTier: (CoachModelTier) -> Unit,
    onSendChat: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeech: () -> Unit,
    onSelectResolution: (StudioImageResolution) -> Unit,
    onGenerateBackdrop: (String) -> Unit
) {
    var activeSubTab by remember { mutableIntStateOf(0) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("AI Focus Studio", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Optional Gemini coaching, TTS audio briefings, and calm focus backdrops. Real-time app blocking remains 100% local and deterministic.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = activeSubTab == 0,
                        onClick = { activeSubTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 3),
                        modifier = Modifier.testTag("studio_tab_chat")
                    ) { Text("Coach Chat") }
                    SegmentedButton(
                        selected = activeSubTab == 1,
                        onClick = { activeSubTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 3),
                        modifier = Modifier.testTag("studio_tab_tts")
                    ) { Text("Voice TTS") }
                    SegmentedButton(
                        selected = activeSubTab == 2,
                        onClick = { activeSubTab = 2 },
                        shape = SegmentedButtonDefaults.itemShape(2, 3),
                        modifier = Modifier.testTag("studio_tab_backdrop")
                    ) { Text("Backdrops") }
                }
            }

            when (activeSubTab) {
                0 -> CoachChatPane(
                    selectedTier = selectedTier,
                    messages = messages,
                    isStreaming = isChatStreaming,
                    chatError = chatError,
                    onSelectTier = onSelectTier,
                    onSend = onSendChat,
                    onSpeakReply = onSpeakText
                )
                1 -> VoiceBriefingPane(
                    selectedVoice = selectedVoice,
                    ttsState = ttsState,
                    onSelectVoice = onSelectVoice,
                    onSpeak = onSpeakText,
                    onStop = onStopSpeech
                )
                else -> BackdropStudioPane(
                    selectedResolution = selectedResolution,
                    imageState = imageState,
                    onSelectResolution = onSelectResolution,
                    onGenerate = onGenerateBackdrop
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoachChatPane(
    selectedTier: CoachModelTier,
    messages: List<CoachChatMessage>,
    isStreaming: Boolean,
    chatError: String?,
    onSelectTier: (CoachModelTier) -> Unit,
    onSend: (String) -> Unit,
    onSpeakReply: (String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CoachModelTier.entries.forEach { tier ->
                FilterChip(
                    selected = selectedTier == tier,
                    onClick = { onSelectTier(tier) },
                    label = { Text(tier.displayName) },
                    modifier = Modifier.testTag("coach_model_${tier.name}")
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isFromUser) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (msg.isFromUser) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        modifier = Modifier.widthIn(max = 500.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!msg.isFromUser && msg.modelLabel != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = msg.modelLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (msg.text.isNotBlank()) {
                                        IconButton(
                                            onClick = { onSpeakReply(msg.text) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = "Read message aloud",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = msg.text.ifBlank { "Thinking..." },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        if (chatError != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = chatError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask your Focus Coach...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("coach_chat_input"),
                maxLines = 3
            )
            Button(
                onClick = {
                    val prompt = inputText
                    inputText = ""
                    onSend(prompt)
                },
                enabled = inputText.isNotBlank() && !isStreaming,
                modifier = Modifier
                    .height(54.dp)
                    .testTag("coach_chat_send_button")
            ) {
                if (isStreaming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceBriefingPane(
    selectedVoice: String,
    ttsState: TtsUiState,
    onSelectVoice: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onStop: () -> Unit
) {
    var scriptText by remember {
        mutableStateOf(
            "Take one slow breath. Your distracting games and feeds are paused for the next twenty-five minutes. Focus on a single clear milestone."
        )
    }
    val voices = listOf("Kore", "Charon", "Fenrir", "Puck")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Focus Audio Briefing (Gemini TTS)", style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Synthesize a calm pre-session grounding cue using Gemini Flash TTS.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            voices.forEach { voice ->
                FilterChip(
                    selected = selectedVoice == voice,
                    onClick = { onSelectVoice(voice) },
                    label = { Text(voice) }
                )
            }
        }

        OutlinedTextField(
            value = scriptText,
            onValueChange = { scriptText = it },
            label = { Text("Briefing Script") },
            minLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tts_script_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onSpeak(scriptText) },
                enabled = ttsState !is TtsUiState.Generating && ttsState !is TtsUiState.Playing,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("tts_play_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    when (ttsState) {
                        TtsUiState.Generating -> "Synthesizing..."
                        TtsUiState.Playing -> "Playing..."
                        else -> "Generate & Play"
                    }
                )
            }
            if (ttsState is TtsUiState.Generating || ttsState is TtsUiState.Playing) {
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop audio")
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Stop")
                }
            }
        }

        when (ttsState) {
            TtsUiState.Generating -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Generating speech audio...", style = MaterialTheme.typography.bodyMedium)
                }
            }
            is TtsUiState.Ready -> {
                Text(
                    text = "Playback completed (${ttsState.byteCount / 1024} KB synthesized).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            is TtsUiState.Error -> {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        text = ttsState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            else -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackdropStudioPane(
    selectedResolution: StudioImageResolution,
    imageState: ImageStudioUiState,
    onSelectResolution: (StudioImageResolution) -> Unit,
    onGenerate: (String) -> Unit
) {
    var prompt by remember {
        mutableStateOf("Serene minimalist cedar desk overlooking misty pine mountains at dawn, soft emerald light")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Calm Focus Backdrop Studio", style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Generate high-resolution visual anchors for your deep-work sessions. Select output resolution (1K, 2K, or 4K).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Scene Description") },
            minLines = 3,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("backdrop_prompt_input")
        )

        Text("Output Resolution", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioImageResolution.entries.forEach { res ->
                FilterChip(
                    selected = selectedResolution == res,
                    onClick = { onSelectResolution(res) },
                    label = { Text("${res.label} (${res.description})") },
                    modifier = Modifier.testTag("resolution_chip_${res.label}")
                )
            }
        }

        Button(
            onClick = { onGenerate(prompt) },
            enabled = imageState !is ImageStudioUiState.Loading,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("generate_backdrop_button")
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null)
            Spacer(modifier = Modifier.size(8.dp))
            Text("Generate ${selectedResolution.label} Backdrop")
        }

        when (imageState) {
            ImageStudioUiState.Idle -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Text("Enter a prompt and choose 1K, 2K, or 4K to generate a calm focus backdrop.")
                    }
                }
            }
            ImageStudioUiState.Loading -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Synthesizing ${selectedResolution.label} artwork (may take 30–60s)...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            is ImageStudioUiState.Success -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(
                            bitmap = imageState.bitmap.asImageBitmap(),
                            contentDescription = "Generated calm focus backdrop",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Text(
                            text = "Generated at ${imageState.resolution.label} (${imageState.bitmap.width}×${imageState.bitmap.height})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            is ImageStudioUiState.Error -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Generation error: ${imageState.message}",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}
