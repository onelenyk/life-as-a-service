package dev.onelenyk.laas.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import dev.onelenyk.laas.audio.orchestrator.VoiceInteractionState
import dev.onelenyk.laas.navigation.MainComponent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(component: MainComponent) {
    val model by component.model.subscribeAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Voice Recognition") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                actions = {
                    IconButton(onClick = component::onClearHistoryClick) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Clear History",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Status Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text("Status", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        when (model.voiceState) {
                            VoiceInteractionState.IDLE -> "Idle - Press mic to start"
                            VoiceInteractionState.LISTENING -> "Listening for speech..."
                            VoiceInteractionState.RECOGNIZING -> "Recognizing..."
                        }
                    )
                    
                    if (model.voiceState != VoiceInteractionState.IDLE) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Audio Level:")
                        Spacer(modifier = Modifier.height(4.dp))
                        val progress = maxOf(0f, minOf(1f, (model.rmsDb + 30f) / 30f))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            color = if (model.rmsDb > -10f) Color(0xFF4CAF50) else Color(0xFFFF9800),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "RMS: ${maxOf(-30f, model.rmsDb).toInt()} dB",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (model.rmsDb > -10f) Color(0xFF4CAF50) else Color(0xFFFF0000)
                        )
                    }
                }
            }

            // Microphone Button - Fixed size container
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                // Animated background circle
                val animatedScale = if (model.voiceState != VoiceInteractionState.IDLE) {
                    1f + ((model.rmsDb + 60f).coerceAtLeast(0f) / 60f) * 0.3f
                } else {
                    1f
                }

                Box(
                    modifier = Modifier
                        .size(100.dp * animatedScale)
                        .clip(CircleShape)
                        .background(
                            when (model.voiceState) {
                                VoiceInteractionState.IDLE -> MaterialTheme.colorScheme.secondary
                                VoiceInteractionState.LISTENING -> Color(0xFF2196F3) // Blue
                                VoiceInteractionState.RECOGNIZING -> Color(0xFFF44336) // Red
                            }
                        )
                        .clickable { component.onMicButtonClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Microphone",
                        tint = Color.White,
                        modifier = Modifier.size(50.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Current Transcription
            if (model.currentText.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Current:",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            model.currentText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // History
            if (model.transcriptionHistory.isNotEmpty()) {
                Text(
                    "History (${model.transcriptionHistory.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                )
                
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    reverseLayout = false // Newest items at top like chat
                ) {
                    items(model.transcriptionHistory.size) { index ->
                        // Newest item (index 0) should have highest number
                        val itemIndex = model.transcriptionHistory.size - index
                        val text = model.transcriptionHistory[index]
                        
                        Card(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Index badge
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$itemIndex",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                                
                                // Transcription text
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
