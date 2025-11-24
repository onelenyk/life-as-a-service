package dev.onelenyk.laas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import dev.onelenyk.laas.legacy.STTState
import dev.onelenyk.laas.legacy.STTComponent

@Composable
fun STTScreen(component: STTComponent) {
    val transcribedText by component.transcribedText.subscribeAsState()
    val partialTranscribedText by component.partialTranscribedText.subscribeAsState()
    val currentState by component.currentState.subscribeAsState()
    val rms by component.rmsLevel.subscribeAsState()
    val vadRmsLevel by component.vadRmsLevel.subscribeAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Built-in STT Screen",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text("VAD Status", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    when (currentState) {
                        STTState.VAD_MONITORING -> "Monitoring for speech..."
                        STTState.RECO_ACTIVE -> "Paused"
                        STTState.RECO_FINISHED -> "Idle"
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text("Recognizer Status", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    when (currentState) {
                        STTState.VAD_MONITORING -> "Idle"
                        STTState.RECO_ACTIVE -> "Listening..."
                        STTState.RECO_FINISHED -> "Finished"
                    }
                )
                if (currentState == STTState.RECO_ACTIVE) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Audio Level:")
                    Spacer(modifier = Modifier.height(4.dp))
                    val progress = maxOf(0f, minOf(1f, (rms + 30f) / 30f))
                    LinearProgressIndicator(
                        progress = progress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                        color = if (rms > -10f) Color(0xFF4CAF50) else Color(0xFFFF9800),
                        trackColor = Color.LightGray
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "RMS: ${maxOf(-30f, rms).toInt()} dB",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (rms > -10f) Color(0xFF4CAF50) else Color(0xFFFF0000)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("Partial Text:")
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = partialTranscribedText,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("Final Text:")
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = transcribedText,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(onClick = { component.navigateToHistory() }) {
            Text("View History")
        }
    }
}