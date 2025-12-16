package dev.onelenyk.laas.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Divider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.onelenyk.laas.navigation.ConnectionStatus
import dev.onelenyk.laas.navigation.SessionState
import dev.onelenyk.laas.navigation.BackendSetupState
import dev.onelenyk.laas.ui.components.QRCodeScanner

@Composable
fun BackendSetupScreen(
    // Consolidated state (hoisted from component)
    state: BackendSetupState,

    // Callbacks (MVI-style actions)
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onTestHealth: () -> Unit,
    onStartSession: () -> Unit,
    onFinishSession: () -> Unit,
    onStartAudioRecording: () -> Unit,
    onStopAudioRecording: () -> Unit,
    onEnqueueRecordedAudio: () -> Unit,
    onPlayRecordedAudio: () -> Unit,
    onEnqueueSTTJob: () -> Unit,
    onGetSTTResult: () -> Unit,
    onClearLogs: () -> Unit,
    onQrResult: (String) -> Unit,
    onBack: () -> Unit
) {
    var showQrScanner by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Text(
            text = "Backend Setup",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        // Connection Status Indicator
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Status: ", style = MaterialTheme.typography.bodyMedium)
                when (state.connectionStatus) {
                    ConnectionStatus.Disconnected -> {
                        Text("○ Disconnected", color = Color.Gray, fontWeight = FontWeight.Medium)
                    }
                    ConnectionStatus.Connected -> {
                        Text("● Connected", color = Color.Green, fontWeight = FontWeight.Medium)
                    }
                    ConnectionStatus.Error -> {
                        Text("● Error", color = Color.Red, fontWeight = FontWeight.Medium)
                    }
                }
                if (state.isLoading) {
                    Spacer(modifier = Modifier.width(8.dp))
                    CircularProgressIndicator(modifier = Modifier.width(16.dp))
                }
            }
        }

        // Server Configuration (Step 1)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Step 1: Server Configuration", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Configure your backend server connection",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = state.host,
                    onValueChange = onHostChange,
                    label = { Text("Host") },
                    placeholder = { Text("0.0.0.0") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.port,
                    onValueChange = onPortChange,
                    label = { Text("Port") },
                    placeholder = { Text("8000") },
                    modifier = Modifier.fillMaxWidth()
                )

                // QR Code Scanning
                Text("QR Code Scanning", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = "Scan QR code from backend dashboard to auto-configure connection",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = { showQrScanner = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Scan QR Code")
                }

                // Config validation indicator
                if (state.isConfigValid) {
                    Text(
                        text = "✓ Configuration is valid - proceed to Step 2",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Green
                    )
                } else {
                    Text(
                        text = "⚠ Please enter valid host and port",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Red
                    )
                }
            }
        }

        // Step 2: Backend Testing (enabled when config is valid)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Step 2: Backend Testing", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Test your backend connection and manage sessions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Health Check
                Text("Health Check", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Button(onClick = onTestHealth, enabled = state.canTestHealth, modifier = Modifier.fillMaxWidth()) {
                    Text("Test Health")
                }

                // Session Management
                Text("Session Management", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onStartSession,
                        enabled = state.canStartSession,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Start Session")
                    }
                    Button(
                        onClick = onFinishSession,
                        enabled = state.canFinishSession,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Finish Session")
                    }
                }

                // Session status indicator
                when (state.sessionState) {
                    SessionState.None -> {
                        Text(
                            text = "No active session",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    }
                    SessionState.Starting -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.width(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Starting session...",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    SessionState.Active -> {
                        Text(
                            text = "✓ Session active: ${state.currentSessionId ?: "unknown"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Green
                        )
                    }
                    SessionState.Finishing -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.width(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Finishing session...",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // STT Testing (enabled when session is active)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("STT Testing", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Test speech-to-text functionality with recorded or pre-loaded audio",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Audio Recording Section
                Text("Audio Recording", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (state.isRecording) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Recording",
                            tint = Color.Red,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Recording...", color = Color.Red, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onStartAudioRecording,
                        enabled = state.canRecordAudio,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = "Start Recording")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Record")
                    }
                    Button(
                        onClick = onStopAudioRecording,
                        enabled = state.isRecording,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop Recording")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop")
                    }
                }

                // Send Recorded Audio
                if (state.recordedAudioBytes != null) {
                    Text(
                        text = "Recorded audio: ${state.recordedAudioBytes?.size ?: 0} bytes",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Green
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPlayRecordedAudio,
                            enabled = state.canPlayAudio,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                        ) {
                            Icon(
                                imageVector = if (state.isPlayingAudio) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (state.isPlayingAudio) "Pause Audio" else "Play Audio"
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (state.isPlayingAudio) "Playing..." else "Play Audio")
                        }
                        Button(
                            onClick = onEnqueueRecordedAudio,
                            enabled = !state.isLoading && !state.isRecording,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Send to STT")
                        }
                    }

                    // Test Audio Section
                    Text("Test Audio", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Button(onClick = onEnqueueSTTJob, enabled = state.canEnqueueSTTJob, modifier = Modifier.fillMaxWidth()) {
                        Text("Request STT (Test File)")
                    }
                    Button(onClick = onGetSTTResult, enabled = state.canGetSTTResult, modifier = Modifier.fillMaxWidth()) {
                        Text("Get STT Result")
                    }

                    if (!state.canEnqueueSTTJob && state.sessionState == SessionState.None) {
                        Text(
                            text = "Start a session first to enable STT testing",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Red
                        )
                    }
                }
            }
        }

        // Interaction Logs
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Interaction Logs", style = MaterialTheme.typography.titleSmall)
                    Button(onClick = onClearLogs) {
                        Text("Clear")
                    }
                }

                LazyColumn(
                    modifier = Modifier.height(200.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(state.logs) { log ->
                        Text(
                            text = log,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Divider()
                    }
                }
            }
        }
    }

    // QR Scanner Dialog
    if (showQrScanner) {
        Dialog(onDismissRequest = { showQrScanner = false }) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(400.dp)
                    .padding(16.dp)
            ) {
                QRCodeScanner { result ->
                    showQrScanner = false
                    // Parse QR code URL to extract host and port
                    try {
                        val url = java.net.URL(result)
                        onHostChange(url.host)
                        onPortChange(url.port.toString().takeIf { it != "-1" } ?: "80")
                    } catch (e: Exception) {
                        // If parsing fails, pass raw result to callback
                        onQrResult(result)
                    }
                }
            }
        }
    }
}
