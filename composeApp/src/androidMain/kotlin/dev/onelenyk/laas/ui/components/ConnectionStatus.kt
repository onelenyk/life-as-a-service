package dev.onelenyk.laas.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.onelenyk.laas.audio.websocket.messages.ConnectionState
import dev.onelenyk.laas.audio.websocket.messages.SessionConfig
import dev.onelenyk.laas.audio.websocket.manager.WebSocketAudioManager
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
fun ConnectionStatus(
    connectionState: ConnectionState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    
    // Determine status colors and icon
    val (backgroundColor, textColor, icon) = when {
        connectionState.isConnecting -> {
            Triple(
                Color.Blue.copy(alpha = 0.1f),
                Color.Blue,
                Icons.Default.Cloud
            )
        }
        connectionState.isConnected -> {
            Triple(
                Color.Green.copy(alpha = 0.1f),
                Color.Green,
                Icons.Default.Cloud
            )
        }
        connectionState.lastError != null -> {
            Triple(
                Color.Red.copy(alpha = 0.1f),
                Color.Red,
                Icons.Default.CloudOff
            )
        }
        else -> {
            Triple(
                Color.Gray.copy(alpha = 0.1f),
                Color.Gray,
                Icons.Default.CloudOff
            )
        }
    }
    
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = backgroundColor
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 2.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status icon
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(24.dp)
            )
            
            Spacer(modifier = Modifier.width(12.dp))
            
            // Status text
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "WebSocket Connection",
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor.copy(alpha = 0.7f)
                )
                Text(
                    text = connectionState.statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = textColor
                )
                
                // Show error details if available
                connectionState.lastError?.let { error ->
                    if (error.length > 50) {
                        Text(
                            text = error.take(47) + "...",
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor.copy(alpha = 0.7f)
                        )
                    }
                }
            }
            
            // Retry button
            if (connectionState.lastError != null && !connectionState.isConnecting) {
                IconButton(
                    onClick = onRetry,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Retry connection",
                        tint = textColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectionStatusRow(
    webSocketManager: WebSocketAudioManager = koinInject(),
    modifier: Modifier = Modifier
) {
    val connectionState: ConnectionState by webSocketManager.connectionState.collectAsState()
    val scope = rememberCoroutineScope()
    
    ConnectionStatus(
        connectionState = connectionState,
        onRetry = {
            scope.launch {
                // Try to reconnect using the stored URL
                connectionState.url?.let { url ->
                    val protocol = if (url.startsWith("wss://")) "wss" else "ws"
                    val cleanUrl = url.substringAfter("$protocol://")
                    val host = cleanUrl.substringBefore(":")
                    val port = cleanUrl.substringAfter(":").substringBefore("/")
                    webSocketManager.disconnect()
                    webSocketManager.connect(
                        host = host,
                        port = port.toInt(),
                        useHttps = protocol == "wss",
                        config = SessionConfig(language = "uk", model = "base")
                    )
                }
            }
        },
        modifier = modifier
    )
}
