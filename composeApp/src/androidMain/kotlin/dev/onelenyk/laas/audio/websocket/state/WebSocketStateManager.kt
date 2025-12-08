package dev.onelenyk.laas.audio.websocket.state

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log
import dev.onelenyk.laas.audio.websocket.messages.ConnectionState
import dev.onelenyk.laas.audio.websocket.messages.ErrorMessage
import dev.onelenyk.laas.audio.websocket.messages.FinalResultMessage
import dev.onelenyk.laas.audio.websocket.messages.PartialResultMessage
import dev.onelenyk.laas.audio.websocket.messages.SessionFinishedMessage
import dev.onelenyk.laas.audio.websocket.messages.WebSocketMessage
import dev.onelenyk.laas.audio.websocket.state.HealthStatus
import dev.onelenyk.laas.audio.websocket.state.PingPongStatus
import dev.onelenyk.laas.audio.websocket.state.WebSocketEvent
import dev.onelenyk.laas.audio.websocket.state.WebSocketState

/**
 * Single source of truth for WebSocket state management
 * Handles all state transitions in a thread-safe manner
 */
class WebSocketStateManager(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    private val tag = "WebSocketStateManager"
    
    private val _state = MutableStateFlow(WebSocketState())
    val state: StateFlow<WebSocketState> = _state.asStateFlow()
    
    private val _events = Channel<WebSocketEvent>(capacity = Channel.UNLIMITED)
    private val mutex = Mutex()
    
    init {
        // Process events sequentially
        scope.launch {
            for (event in _events) {
                processEvent(event)
            }
        }
    }
    
    /**
     * Emit an event to be processed
     */
    fun emit(event: WebSocketEvent) {
        _events.trySend(event)
    }
    
    /**
     * Process a single event and update state
     */
    private suspend fun processEvent(event: WebSocketEvent) = mutex.withLock {
        val currentState = _state.value
        Log.d(tag, "Processing event: $event")
        
        val newState = when (event) {
            // State management events
            is WebSocketEvent.ConnectionStateChanged -> {
                currentState.copy(
                    connectionState = event.state,
                    sessionId = if (!event.state.isConnected) null else currentState.sessionId,
                    pingPongStatus = if (!event.state.isConnected) PingPongStatus.IDLE else currentState.pingPongStatus,
                    healthStatus = if (!event.state.isConnected) HealthStatus.UNKNOWN else currentState.healthStatus
                )
            }
            
            is WebSocketEvent.SessionStarted -> {
                currentState.copy(
                    sessionId = event.sessionId,
                    connectionState = currentState.connectionState.copy(sessionId = event.sessionId)
                )
            }
            
            is WebSocketEvent.SessionEnded -> {
                currentState.copy(
                    sessionId = null,
                    isTranscribing = false,
                    connectionState = currentState.connectionState.copy(sessionId = null)
                )
            }
            
            is WebSocketEvent.MessageReceived -> {
                val isTranscribing = when (event.message) {
                    is PartialResultMessage -> true
                    is FinalResultMessage -> false
                    is ErrorMessage -> false
                    is SessionFinishedMessage -> false
                    else -> currentState.isTranscribing
                }
                
                currentState.copy(
                    lastMessage = event.message,
                    isTranscribing = isTranscribing
                )
            }
            
            is WebSocketEvent.MessageSent -> {
                currentState.copy(lastMessage = event.message)
            }
            
            is WebSocketEvent.PingSent -> {
                currentState.copy(pingPongStatus = PingPongStatus.PING_SENT)
            }
            
            is WebSocketEvent.PongReceived -> {
                currentState.copy(pingPongStatus = PingPongStatus.PONG_RECEIVED)
            }
            
            is WebSocketEvent.PingTimeout -> {
                currentState.copy(
                    pingPongStatus = PingPongStatus.TIMEOUT,
                    connectionState = currentState.connectionState.copy(
                        lastError = "Ping timeout - connection may be lost"
                    )
                )
            }
            
            is WebSocketEvent.HealthCheckRequested -> {
                currentState.copy(healthStatus = HealthStatus.CHECKING)
            }
            
            is WebSocketEvent.HealthCheckCompleted -> {
                currentState.copy(
                    healthStatus = if (event.isHealthy) HealthStatus.HEALTHY else HealthStatus.UNHEALTHY
                )
            }
            
            is WebSocketEvent.ErrorOccurred -> {
                currentState.copy(
                    connectionState = currentState.connectionState.copy(lastError = event.error)
                )
            }
            
            is WebSocketEvent.Disconnected -> {
                currentState.copy(
                    connectionState = ConnectionState(isConnected = false),
                    sessionId = null,
                    isTranscribing = false,
                    pingPongStatus = PingPongStatus.IDLE,
                    healthStatus = HealthStatus.UNKNOWN
                )
            }
        }
        
        if (newState != currentState) {
            _state.value = newState
            Log.d(tag, "State updated: $newState")
        }
    }
    
    /**
     * Get current state snapshot
     */
    fun getCurrentState(): WebSocketState = _state.value
    
    /**
     * Observe specific state properties
     */
    fun observeConnectionState(): Flow<ConnectionState> =
        state.map { it.connectionState }.distinctUntilChanged()
    
    fun observeIsConnected(): Flow<Boolean> = 
        state.map { it.isConnected }.distinctUntilChanged()
    
    fun observeIsTranscribing(): Flow<Boolean> = 
        state.map { it.isTranscribing }.distinctUntilChanged()
    
    fun observeMessages(): Flow<WebSocketMessage> =
        state.mapNotNull { it.lastMessage }.distinctUntilChanged()
    
    fun observePingPongStatus(): Flow<PingPongStatus> =
        state.map { it.pingPongStatus }.distinctUntilChanged()
    
    fun observeHealthStatus(): Flow<HealthStatus> =
        state.map { it.healthStatus }.distinctUntilChanged()
    
    /**
     * Cleanup resources
     */
    fun cleanup() {
        scope.cancel()
        _events.close()
    }
}
