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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.onelenyk.laas.navigation.BackendSetupComponent
import dev.onelenyk.laas.navigation.DefaultBackendSetupComponent
import dev.onelenyk.laas.audio.reco.TransportType
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import dev.onelenyk.laas.audio.websocket.ConnectionState

@Composable
fun BackendSetupScreen(
    component: BackendSetupComponent,
    onBack: () -> Unit
) {
    val config by component.configState
    val testResult by component.testResultState
    val connectionState by (component as DefaultBackendSetupComponent).connectionState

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

        // Connection Status
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (connectionState.isConnected) 
                    Color(0xFFE8F5E9) else Color(0xFFF3F4F6)
            )
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (connectionState.isConnected) "● Connected" else "○ Disconnected",
                    color = if (connectionState.isConnected) 
                        Color(0xFF2E7D32) else Color(0xFF757575),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        
        // QR Code Connection
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Quick Connect", style = MaterialTheme.typography.titleSmall)
                
                Text(
                    text = "Scan QR code from dashboard to connect",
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
                    onClick = { permissionLauncher.launch(android.Manifest.permission.CAMERA) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF9C27B0)
                    )
                ) {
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
                                 // Parse result "IP:PORT"
                                 val parts = result.split(":")
                                 if (parts.size >= 2) {
                                     val host = parts[0]
                                     val port = parts[1].toIntOrNull() ?: 8000
                                     component.updateHost(host)
                                     component.updatePort(port.toString())
                                     // Trigger health check
                                     component.testHttpHealth()
                                 }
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { component.testWebSocketSTT() },
                        enabled = testResult !is dev.onelenyk.laas.navigation.BackendTestResult.Testing && connectionState.isConnected,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (testResult is dev.onelenyk.laas.navigation.BackendTestResult.Testing) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        }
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
                        if (testResult is dev.onelenyk.laas.navigation.BackendTestResult.Testing) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        }
                        Text("Send wokbalance.wav")
                    }
                }
                if (testResult !is dev.onelenyk.laas.navigation.BackendTestResult.Idle) {
                    Spacer(Modifier.height(8.dp))
                    TestResultCard(result = testResult, onClear = { /* TODO: implement clear */ })
                }
            }
        }

        // Manual Connection Control
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Manual Connection", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { (component as DefaultBackendSetupComponent).connect() },
                        enabled = !connectionState.isConnected,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Connect")
                    }
                    Button(
                        onClick = { (component as DefaultBackendSetupComponent).disconnect() },
                        enabled = connectionState.isConnected,
                        modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Disconnect")
                    }
                }
            }
        }

        // Logs
        val logs by (component as DefaultBackendSetupComponent).logs
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Logs", style = MaterialTheme.typography.titleSmall)
                    androidx.compose.material3.TextButton(
                        onClick = { (component as DefaultBackendSetupComponent).clearLogs() }
                    ) {
                        Text("Clear")
                    }
                }
                
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .background(Color(0xFFF5F5F5))
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            text = "No logs yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    } else {
                        Column {
                            logs.forEach { log ->
                                Text(
                                    text = log,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
        }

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
