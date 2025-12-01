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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.onelenyk.laas.audio.reco.TransportType
import dev.onelenyk.laas.ui.screens.BackendSetupViewModel

@Composable
fun BackendSetupScreen(
    viewModel: BackendSetupViewModel,
    onBack: () -> Unit
) {
    val config by viewModel.config.collectAsState()
    val testResult by viewModel.testResult.collectAsState()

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

        // Configuration Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Server Configuration", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = config.host,
                    onValueChange = viewModel::updateHost,
                    label = { Text("Host") },
                    placeholder = { Text("0.0.0.0") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = config.port.toString(),
                    onValueChange = viewModel::updatePort,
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
                        onCheckedChange = viewModel::updateUseHttps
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
                            onClick = { viewModel.updateTransport(TransportType.WEBSOCKET) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "WebSocket",
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = config.transport == TransportType.WEBSOCKET,
                                    onClick = { viewModel.updateTransport(TransportType.WEBSOCKET) }
                                )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.transport == TransportType.HTTP,
                            onClick = { viewModel.updateTransport(TransportType.HTTP) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "HTTP (POST)",
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = config.transport == TransportType.HTTP,
                                    onClick = { viewModel.updateTransport(TransportType.HTTP) }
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
                        onClick = { viewModel.testHttpHealth() },
                        enabled = testResult !is BackendTestResult.Testing,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (testResult is BackendTestResult.Testing) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        }
                        Text("Test HTTP")
                    }
                    Button(
                        onClick = { viewModel.testWebSocketConnection() },
                        enabled = testResult !is BackendTestResult.Testing,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (testResult is BackendTestResult.Testing) {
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
                        onClick = { viewModel.testWebSocketSTT() },
                        enabled = testResult !is BackendTestResult.Testing,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (testResult is BackendTestResult.Testing) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        }
                        Text("Test STT")
                    }
                }
                if (testResult !is BackendTestResult.Idle) {
                    Spacer(Modifier.height(8.dp))
                    TestResultCard(result = testResult, onClear = viewModel::clearResult)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TestResultCard(
    result: BackendTestResult,
    onClear: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = when (result) {
                is BackendTestResult.Success -> Color(0xFFE8F5E9)
                is BackendTestResult.Error -> Color(0xFFFFEBEE)
                is BackendTestResult.Testing -> Color(0xFFF3F4F6)
                else -> MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            when (result) {
                is BackendTestResult.Success -> {
                    Text(
                        text = "Success",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = result.response ?: "No response",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3
                    )
                }
                is BackendTestResult.Error -> {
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
                is BackendTestResult.Testing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                        Text(
                            text = "Testing...",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                else -> {}
            }
        }
    }
}
