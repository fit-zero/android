package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ChatRole
import com.example.ui.CloudUiState
import com.example.ui.LocalChatItem
import com.example.ui.MainViewModel

@Composable
fun AssistantScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cloudMessagesState by viewModel.cloudMessagesState.collectAsStateWithLifecycle()
    val localMessages by viewModel.localOfflineMessages.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isThinking by viewModel.isAiThinking.collectAsStateWithLifecycle()
    val isOffline by viewModel.isEffectiveOffline.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceController.state.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var micPermissionError by remember { mutableStateOf<String?>(null) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = null
            viewModel.startVoiceConversation()
        } else {
            micPermissionError = "กรุณาอนุญาตการใช้ไมโครโฟนเพื่อคุยด้วยเสียงแบบเรียลไทม์"
        }
    }

    val displayMessages: List<LocalChatItem> = remember(cloudMessagesState, localMessages) {
        when (val state = cloudMessagesState) {
            is CloudUiState.Success -> {
                if (state.data.isNotEmpty()) {
                    state.data.map {
                        LocalChatItem(it.id, it.roleEnum, it.content, it.offlineGenerated)
                    }
                } else {
                    localMessages
                }
            }
            else -> localMessages
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(displayMessages.size, streamingReply) {
        if (displayMessages.isNotEmpty()) {
            listState.animateScrollToItem(displayMessages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Voice Orb & Real-Time Controls Card
        VoiceAssistantHeaderCard(
            isListening = voiceState.isListening,
            isSpeaking = voiceState.isSpeaking,
            partialTranscript = voiceState.partialTranscript,
            voiceAutoLoop = prefs.voiceAutoLoop,
            isOffline = isOffline,
            onToggleMic = {
                if (voiceState.isListening) {
                    viewModel.stopVoiceListening()
                } else {
                    val hasMic = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        viewModel.startVoiceConversation()
                    } else {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            },
            onStopSpeak = { viewModel.voiceController.stopSpeaking() },
            onToggleAutoLoop = { viewModel.toggleVoiceAutoLoop(it) },
            onToggleOffline = { viewModel.toggleOfflineMode(!prefs.offlineModeManual) },
            onClearChat = { viewModel.clearChatHistory() }
        )

        val errToShow = micPermissionError ?: voiceState.voiceError
        AnimatedVisibility(visible = errToShow != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clickable {
                        micPermissionError = null
                        viewModel.voiceController.clearVoiceError()
                    }
            ) {
                Text(
                    text = errToShow.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Quick Thai Commands Row
        val quickPrompts = listOf(
            "สรุปข่าวล่าสุดวันนี้",
            "กี่โมงแล้ว",
            "วันนี้วันอะไร",
            "เพิ่มงาน ประชุมทีมบ่ายสอง",
            "เล่นเพลง",
            "เปิดจัดการไฟล์"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickPrompts.forEach { cmd ->
                AssistChip(
                    onClick = { viewModel.sendUserPrompt(cmd, spokenMode = prefs.voiceAutoLoop) },
                    label = { Text(cmd, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        // Conversation List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (displayMessages.isEmpty() && streamingReply.isEmpty() && !isThinking) {
                item {
                    EmptyAssistantGuide(isOffline = isOffline)
                }
            }

            items(displayMessages, key = { it.id }) { msg ->
                ChatMessageBubble(
                    item = msg,
                    onSpeak = { viewModel.voiceController.speak(msg.content) }
                )
            }

            if (isThinking && streamingReply.isEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = "คู่คิด เอไอ กำลังคิดคำตอบ...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (streamingReply.isNotEmpty()) {
                item {
                    ChatMessageBubble(
                        item = LocalChatItem(
                            id = "streaming_live",
                            role = ChatRole.ASSISTANT,
                            content = streamingReply,
                            offlineGenerated = false
                        ),
                        onSpeak = { viewModel.voiceController.speak(streamingReply) }
                    )
                }
            }
        }

        // Text + Voice Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        if (isOffline) "พิมพ์คำสั่งออฟไลน์ (เช่น กี่โมงแล้ว, เพิ่มงาน...)"
                        else "พิมพ์คุยกับคู่คิด เอไอ เป็นภาษาไทย..."
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("assistant_input_field"),
                maxLines = 3,
                shape = RoundedCornerShape(20.dp)
            )
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier.size(50.dp)
            ) {
                IconButton(
                    onClick = {
                        val toSend = inputText
                        inputText = ""
                        viewModel.sendUserPrompt(toSend, spokenMode = false)
                    },
                    enabled = inputText.isNotBlank() && !isThinking,
                    modifier = Modifier.testTag("assistant_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "ส่งข้อความ",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceAssistantHeaderCard(
    isListening: Boolean,
    isSpeaking: Boolean,
    partialTranscript: String,
    voiceAutoLoop: Boolean,
    isOffline: Boolean,
    onToggleMic: () -> Unit,
    onStopSpeak: () -> Unit,
    onToggleAutoLoop: (Boolean) -> Unit,
    onToggleOffline: () -> Unit,
    onClearChat: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice_orb")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
        ),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Interactive Pulsing Mic Orb
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleMic)
                        .testTag("voice_orb_button")
                ) {
                    val orbColor = when {
                        isListening -> MaterialTheme.colorScheme.primary
                        isSpeaking -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = (size.minDimension / 2f) * if (isListening || isSpeaking) pulseScale * 0.84f else 0.82f
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(orbColor.copy(alpha = 0.45f), Color.Transparent)
                            ),
                            radius = size.minDimension / 2f
                        )
                        drawCircle(color = orbColor, radius = r)
                    }
                    Icon(
                        imageVector = when {
                            isListening -> Icons.Default.GraphicEq
                            isSpeaking -> Icons.AutoMirrored.Filled.VolumeUp
                            else -> Icons.Default.Mic
                        },
                        contentDescription = if (isListening) "กำลังฟังเสียง" else "กดเพื่อพูดภาษาไทย",
                        tint = if (isListening || isSpeaking) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isListening -> "กำลังฟังเสียงภาษาไทย..."
                            isSpeaking -> "กำลังพูดตอบกลับแบบเรียลไทม์"
                            isOffline -> "โหมดออฟไลน์ (คำสั่งพื้นฐาน)"
                            else -> "คู่คิด เอไอ พร้อมสนทนาแบบเรียลไทม์"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = partialTranscript.ifBlank {
                            if (isListening) "พูดคำสั่งหรือคำถามได้เลย..."
                            else "แตะที่ปุ่มไมค์เพื่อพูด หรือพิมพ์ข้อความด้านล่าง"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isSpeaking) {
                    IconButton(onClick = onStopSpeak) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "หยุดเสียงพูด",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                IconButton(onClick = onClearChat) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "ล้างประวัติสนทนา",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FilterChip(
                    selected = isOffline,
                    onClick = onToggleOffline,
                    label = {
                        Text(
                            if (isOffline) "ออฟไลน์อยู่" else "ออนไลน์ เอไอ",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isOffline) Icons.Default.WifiOff else Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "คุยเสียงต่อเนื่อง",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = voiceAutoLoop,
                        onCheckedChange = onToggleAutoLoop
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    item: LocalChatItem,
    onSpeak: () -> Unit
) {
    val isUser = item.role == ChatRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            modifier = Modifier.widthIn(max = 330.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = item.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface
                )
                if (!isUser) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (item.offlineGenerated) "ออฟไลน์" else "เจมิไน เอไอ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(
                            onClick = onSpeak,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "อ่านข้อความออกเสียง",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAssistantGuide(isOffline: Boolean) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isOffline) Icons.Default.MicOff else Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = "สวัสดีครับ! ผมคือ คู่คิด เอไอ",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "สั่งงานด้วยเสียงหรือข้อความภาษาไทยได้ทันที เช่น ถามข่าวล่าสุด เปิดแอปในเครื่อง เพิ่มรายการงาน ควบคุมเพลง หรือขอให้ช่วยร่างคำตอบแชทและอีเมล",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
