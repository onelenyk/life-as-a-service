package dev.onelenyk.laas.audio.websocket.state

import dev.onelenyk.laas.audio.websocket.messages.ConnectionState
import dev.onelenyk.laas.audio.websocket.messages.WebSocketMessage

/**
 * Single source of truth for WebSocket state
 */
data class WebSocketState(
    val connectionState: ConnectionState = ConnectionState(isConnected = false),
    val sessionId: String? = null,
    val lastMessage: WebSocketMessage? = null,
    val isTranscribing: Boolean = false,
    val pingPongStatus: PingPongStatus = PingPongStatus.IDLE,
    val healthStatus: HealthStatus = HealthStatus.UNKNOWN
) {
    val isConnected: Boolean get() = connectionState.isConnected
    val isConnecting: Boolean get() = connectionState.isConnecting
    val hasError: Boolean get() = connectionState.lastError != null
}

/**
 * Ping/Pong status for WebSocket liveness check
 */
enum class PingPongStatus {
    IDLE,
    PING_SENT,
    PONG_RECEIVED,
    TIMEOUT
}

/**
 * Health check status
 */
enum class HealthStatus {
    UNKNOWN,
    HEALTHY,
    UNHEALTHY,
    CHECKING
}

/**
 * Service layer events - only these come from WebSocketService implementations
 */
sealed class ServiceWebSocketEvent {
    data object Connected : ServiceWebSocketEvent()
    data class Message(val text: String) : ServiceWebSocketEvent()
    data class BinaryMessage(val data: ByteArray) : ServiceWebSocketEvent()
    data class Error(val error: Throwable) : ServiceWebSocketEvent()
    data class Closed(val reason: String) : ServiceWebSocketEvent()
}

/**
 * State management events - only these are used by WebSocketStateManager
 */
sealed class WebSocketEvent {
    // State management events (for WebSocketStateManager)
    data class ConnectionStateChanged(val state: ConnectionState) : WebSocketEvent()
    data class SessionStarted(val sessionId: String) : WebSocketEvent()
    data class SessionEnded(val sessionId: String) : WebSocketEvent()
    data class MessageReceived(val message: WebSocketMessage) : WebSocketEvent()
    data class MessageSent(val message: WebSocketMessage) : WebSocketEvent()
    data class PingSent(val timestamp: Long) : WebSocketEvent()
    data class PongReceived(val timestamp: Long) : WebSocketEvent()
    object PingTimeout : WebSocketEvent()
    object HealthCheckRequested : WebSocketEvent()
    data class HealthCheckCompleted(val isHealthy: Boolean) : WebSocketEvent()
    data class ErrorOccurred(val error: String) : WebSocketEvent()
    object Disconnected : WebSocketEvent()
}
