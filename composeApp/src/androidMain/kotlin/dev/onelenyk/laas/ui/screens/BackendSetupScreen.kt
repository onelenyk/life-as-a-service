package dev.onelenyk.laas.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Divider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.onelenyk.laas.navigation.BackendSetupComponent
import dev.onelenyk.laas.navigation.DefaultBackendSetupComponent
import dev.onelenyk.laas.navigation.WebSocketLogEntry
import dev.onelenyk.laas.navigation.LogDirection
import dev.onelenyk.laas.audio.reco.TransportType
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp

@Composable
fun BackendSetupScreen(
    component: BackendSetupComponent,
    onQrScanner: () -> Unit,
    onQrResult: (String) -> Unit,
    onBack: () -> Unit
) {
    val config by component.configState
    val testResult by component.testResultState
    val connectionState by component.connectionState
    val logs by component.logs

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
        Text(
            text = "Configure and test connection to the STT backend server.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Connection Status & Controls
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Connection Status", style = MaterialTheme.typography.titleSmall)

                // Status indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (connectionState.isConnected) "● Connected" else "○ Disconnected",
                            color = if (connectionState.isConnected)
                                Color(0xFF2E7D32) else Color(0xFF757575),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (connectionState.isTranscribing) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Transcribing...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row {
                        Button(
                            onClick = { component.connect() },
                            enabled = !connectionState.isConnected
                        ) {
                            Text("Connect")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { component.disconnect() },
                            enabled = connectionState.isConnected
                        ) {
                            Text("Disconnect")
                        }
                    }
                }

                if (connectionState.lastError != null) {
                    Text(
                        text = "Error: ${connectionState.lastError}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Quick Connect (QR Code)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Quick Connect", style = MaterialTheme.typography.titleSmall)

                Text(
                    text = "Scan QR code from backend dashboard to auto-configure connection",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // QR Scan Button
                var showQrScanner by remember { mutableStateOf(false) }
                val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (isGranted) {
                        showQrScanner = true
                    }
                }

                Button(
                    onClick = {
                        component.openQrScanner()
                        permissionLauncher.launch(android.Manifest.permission.CAMERA)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF9C27B0)
                    )
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan QR Code")
                }

                if (showQrScanner) {
                    androidx.compose.ui.window.Dialog(onDismissRequest = { showQrScanner = false }) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(400.dp)
                                .padding(16.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                        ) {
                             dev.onelenyk.laas.ui.components.QRCodeScanner { result ->
                                 showQrScanner = false
                                 component.handleQRScanResult(result)
                             }
                        }
                    }
                }
            }
        }

        // Configuration Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Server Configuration", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = config.host,
                    onValueChange = { component.updateHost(it) },
                    label = { Text("Host") },
                    placeholder = { Text("0.0.0.0") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = config.port.toString(),
                    onValueChange = { component.updatePort(it) },
                    label = { Text("Port") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Use HTTPS")
                    Switch(
                        checked = config.useHttps,
                        onCheckedChange = { component.updateUseHttps(it) }
                    )
                }
                // Transport selector
                Column(modifier = Modifier.selectableGroup()) {
                    Text("Transport", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.transport == TransportType.WEBSOCKET,
                            onClick = { component.updateTransport(TransportType.WEBSOCKET) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "WebSocket",
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = config.transport == TransportType.WEBSOCKET,
                                    onClick = { component.updateTransport(TransportType.WEBSOCKET) }
                                )
                        )
                    }
                }
            }
        }

        // Test Buttons
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Connection Tests", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { component.testHttpHealth() },
                        enabled = testResult !is dev.onelenyk.laas.navigation.BackendTestResult.Testing,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (testResult is dev.onelenyk.laas.navigation.BackendTestResult.Testing) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        }
                        Text("Test HTTP")
                    }
                    Button(
                        onClick = { component.testWebSocketConnection() },
                        enabled = testResult !is dev.onelenyk.laas.navigation.BackendTestResult.Testing && !connectionState.isConnected,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (testResult is dev.onelenyk.laas.navigation.BackendTestResult.Testing) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        }
                        Text("Test WebSocket")
                    }
                }
                // TODO: Add Test Integration Button

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { component.testWebSocketSTT() },
                        enabled = testResult !is dev.onelenyk.laas.navigation.BackendTestResult.Testing && connectionState.isConnected,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Test STT")
                    }
                    Button(
                        onClick = { component.testAudioFile() },
                        enabled = testResult !is dev.onelenyk.laas.navigation.BackendTestResult.Testing && connectionState.isConnected,
                        modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1976D2)
                        )
                    ) {
                        Text("Send Audio")
                    }
                }
                if (testResult !is dev.onelenyk.laas.navigation.BackendTestResult.Idle) {
                    Spacer(Modifier.height(8.dp))
                    TestResultCard(result = testResult, onClear = { /* TODO: implement clear */ })
                }
            }
        }


        // TODO: Add WebSocket Logs section

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TestResultCard(
    result: dev.onelenyk.laas.navigation.BackendTestResult,
    onClear: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = when (result) {
                is dev.onelenyk.laas.navigation.BackendTestResult.Success -> Color(0xFFE8F5E9)
                is dev.onelenyk.laas.navigation.BackendTestResult.Error -> Color(0xFFFFEBEE)
                is dev.onelenyk.laas.navigation.BackendTestResult.Testing -> Color(0xFFF3F4F6)
                else -> MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            when (result) {
                is dev.onelenyk.laas.navigation.BackendTestResult.Success -> {
                    Text(
                        text = "Success",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3
                    )
                }
                is dev.onelenyk.laas.navigation.BackendTestResult.Error -> {
                    Text(
                        text = "Error",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFC62828),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                is dev.onelenyk.laas.navigation.BackendTestResult.Testing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        Text(
                            text = "Testing...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}
