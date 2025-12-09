package dev.onelenyk.laas.audio.websocket.manager

import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.nio.ByteBuffer
import java.util.*
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import dev.onelenyk.laas.audio.websocket.service.WebSocketService
import dev.onelenyk.laas.audio.websocket.state.WebSocketStateManager
import dev.onelenyk.laas.audio.websocket.state.WebSocketState
import dev.onelenyk.laas.audio.websocket.state.WebSocketEvent
import dev.onelenyk.laas.audio.websocket.state.PingPongStatus
import dev.onelenyk.laas.audio.websocket.state.ServiceWebSocketEvent
import dev.onelenyk.laas.audio.websocket.messages.WebSocketMessageParser
import dev.onelenyk.laas.audio.websocket.messages.WebSocketMessage
import dev.onelenyk.laas.audio.websocket.messages.ConnectionState
import dev.onelenyk.laas.audio.websocket.messages.SessionStartedMessage
import dev.onelenyk.laas.audio.websocket.messages.ErrorMessage
import dev.onelenyk.laas.audio.websocket.messages.FinalResultMessage
import dev.onelenyk.laas.audio.websocket.messages.StartSessionMessage
import dev.onelenyk.laas.audio.websocket.messages.WebSocketMessageFactory
import dev.onelenyk.laas.audio.websocket.service.KtorWebSocketService

/**
 * WebSocket Audio Manager - Main API for WebSocket operations
 * Provides essential methods for connection, audio streaming, and state observation
 */
class WebSocketAudioManager(
    private val service: WebSocketService,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) : KoinComponent {

    private val tag = "WebSocketAudioManager"
    private val stateManager: WebSocketStateManager by inject()
    private val messageParser = WebSocketMessageParser()
    
    companion object {
        private const val MAX_RECONNECT_ATTEMPTS = 3
        private const val RECONNECT_DELAY_MS = 2000L
    }
    
    // Internal state
    private var connectionJob: Job? = null
    private var reconnectAttempts = 0
    private val connectedDeferred = CompletableDeferred<Boolean>()
    
    // Essential public API - State observation
    val state: StateFlow<WebSocketState> = stateManager.state
    val connectionState: StateFlow<ConnectionState> = stateManager.observeConnectionState().stateIn(
        scope, SharingStarted.Eagerly, ConnectionState(isConnected = false)
    )
    val messages: SharedFlow<WebSocketMessage> = stateManager.observeMessages().shareIn(
        scope, SharingStarted.Eagerly, replay = 0
    )
    
    init {
        // Handle connection loss
        scope.launch {
            stateManager.observePingPongStatus().collect { status ->
                if (status == PingPongStatus.TIMEOUT) {
                    handleConnectionLoss()
                }
            }
        }
    }
    
    /**
     * Connect to WebSocket server
     */
    suspend fun connect(host: String, port: Int, useHttps: Boolean = false, language: String = "uk"): Boolean {
        val protocol = if (useHttps) "wss" else "ws"
        val url = "$protocol://$host:$port/ws/stt"

        disconnect()

        return try {
            Log.d(tag, "Connecting to $url")

            stateManager.emit(WebSocketEvent.ConnectionStateChanged(
                ConnectionState(isConnected = false, isConnecting = true, url = url)
            ))

            val connected = withTimeoutOrNull(5000) {
                establishConnection(url, language)
            } ?: false

            if (connected) {
                Log.d(tag, "Connected successfully")
            } else {
                stateManager.emit(WebSocketEvent.ErrorOccurred("Connection timeout"))
            }

            connected

        } catch (e: Exception) {
            Log.e(tag, "Connection failed", e)
            stateManager.emit(WebSocketEvent.ErrorOccurred("Connection failed: ${e.message}"))
            false
        }
    }
    
    /**
     * Establish WebSocket connection and handle events
     */
    private suspend fun establishConnection(url: String, language: String): Boolean {
        return try {
            val events = service.connect(url)

            connectionJob = scope.launch {
                events.collect { event ->
                    when (event) {
                        is ServiceWebSocketEvent.Connected -> {
                            stateManager.emit(WebSocketEvent.ConnectionStateChanged(
                                ConnectionState(isConnected = true, isConnecting = false, url = url)
                            ))
                            startSession(language)
                            connectedDeferred.complete(true)
                        }

                        is ServiceWebSocketEvent.Message -> {
                            try {
                                val message = messageParser.parseMessage(event.text)
                                handleIncomingMessage(message)
                            } catch (e: Exception) {
                                Log.e(tag, "Parse error", e)
                                stateManager.emit(WebSocketEvent.ErrorOccurred("Parse error"))
                            }
                        }

                        is ServiceWebSocketEvent.BinaryMessage -> {
                            // Handle binary messages (audio data from server if needed)
                            Log.v(tag, "Received binary message: ${event.data.size} bytes")
                        }

                        is ServiceWebSocketEvent.Error -> {
                            stateManager.emit(WebSocketEvent.ErrorOccurred(event.error.message ?: "Error"))
                            if (!connectedDeferred.isCompleted) connectedDeferred.complete(false)
                        }

                        is ServiceWebSocketEvent.Closed -> {
                            stateManager.emit(WebSocketEvent.Disconnected)
                        }
                    }
                }
            }

            connectedDeferred.await()

        } catch (e: Exception) {
            Log.e(tag, "Connection error", e)
            false
        }
    }
    
    /**
     * Handle incoming messages
     */
    private suspend fun handleIncomingMessage(message: WebSocketMessage) {
        stateManager.emit(WebSocketEvent.MessageReceived(message))

        when (message) {
            is SessionStartedMessage -> stateManager.emit(WebSocketEvent.SessionStarted(message.sessionId))
            is ErrorMessage -> stateManager.emit(WebSocketEvent.ErrorOccurred(message.error))
            else -> {
                // Handle pong messages for ping/pong monitoring
                if (message.type == "pong") {
                    // Pong received - connection is alive
                    Log.d(tag, "Pong received")
                }
            }
        }
    }
    
    /**
     * Start a transcription session
     */
    private suspend fun startSession(language: String) {
        val sessionMessage = WebSocketMessageFactory.createStartSession(
            language = language,
            sessionId = UUID.randomUUID().toString()
        )
        // Send StartSession as direct JSON (not wrapped in "type" field)
        sendStartSessionMessage(sessionMessage)
    }

    /**
     * Send WebSocket message
     */
    suspend fun sendMessage(message: WebSocketMessage): Boolean {
        return try {
            if (!stateManager.getCurrentState().isConnected) return false

            val json = messageParser.serializeMessage(message)
            service.send(json)
            stateManager.emit(WebSocketEvent.MessageSent(message))
            true

        } catch (e: Exception) {
            Log.e(tag, "Send failed", e)
            false
        }
    }

    /**
     * Send StartSession message as direct JSON
     */
    private suspend fun sendStartSessionMessage(message: StartSessionMessage): Boolean {
        return try {
            if (!stateManager.getCurrentState().isConnected) return false

            // StartSession is sent as direct JSON without "type" wrapper
            val json = messageParser.serializeMessage(message)
            service.send(json)
            // Note: StartSessionMessage is not a WebSocketMessage, so we don't emit MessageSent
            true

        } catch (e: Exception) {
            Log.e(tag, "StartSession send failed", e)
            false
        }
    }

    /**
     * Send audio data (main API method) - sends binary audio chunks
     */
    suspend fun sendAudio(audioData: ByteArray, isFinal: Boolean = false): Boolean {
        if (!stateManager.getCurrentState().isConnected) return false

        return try {
            // Generate unique audio_id for this chunk
            val audioId = UUID.randomUUID()

            if (isFinal) {
                // Send end session signal (all zeros UUID)
                val endSessionId = UUID(0L, 0L)
                sendAudioBinary(endSessionId, audioData)
            } else {
                // Send regular audio chunk
                sendAudioBinary(audioId, audioData)
            }

        } catch (e: Exception) {
            Log.e(tag, "Audio send failed", e)
            false
        }
    }
    
    /**
     * Send binary audio data
     */
    suspend fun sendAudioBinary(audioId: UUID, audioData: ByteArray): Boolean {
        return try {
            if (!stateManager.getCurrentState().isConnected) {
                Log.w(tag, "Cannot send binary audio - not connected")
                return false
            }
            
            // Create binary frame with audioId header
            val buffer = ByteBuffer.allocate(16 + audioData.size)
            
            // Write audioId as UUID bytes
            buffer.putLong(audioId.mostSignificantBits)
            buffer.putLong(audioId.leastSignificantBits)
            
            // Write audio data
            buffer.put(audioData)
            
            (service as KtorWebSocketService).sendBinary(buffer.array())
            Log.d(tag, "Binary audio sent: ${audioData.size} bytes")
            true
            
        } catch (e: Exception) {
            Log.e(tag, "Failed to send binary audio", e)
            stateManager.emit(WebSocketEvent.ErrorOccurred("Binary send failed: ${e.message}"))
            false
        }
    }
    
    
    /**
     * Handle connection loss
     */
    private fun handleConnectionLoss() {
        if (stateManager.getCurrentState().isConnected) {
            Log.w(tag, "Connection lost, attempting to reconnect")
            stateManager.emit(WebSocketEvent.Disconnected)
            attemptReconnect()
        }
    }

    /**
     * Disconnect from WebSocket
     */
    suspend fun disconnect() {
        try {
            val currentState = stateManager.getCurrentState()
            if (currentState.isConnected) {
                // Send end session signal (binary message with all-zeros UUID)
                val endSessionId = UUID(0L, 0L)
                sendAudioBinary(endSessionId, byteArrayOf())
                delay(100) // Give time for message to be sent
            }
        } catch (e: Exception) {
            Log.e(tag, "Error during disconnect", e)
        } finally {
            connectionJob?.cancel()
            connectionJob = null
            stateManager.emit(WebSocketEvent.Disconnected)
            reconnectAttempts = 0
        }
    }
    
    /**
     * Check connection health immediately
     */
    suspend fun checkHealth(): Boolean {
        // Simplified health check - just check if connected
        return isConnected()
    }
    
    /**
     * Check HTTP health endpoint
     */
    suspend fun testHttpConnection(host: String, port: Int, useHttps: Boolean): Boolean {
        val protocol = if (useHttps) "https" else "http"
        val url = "$protocol://$host:$port/health"
        return service.checkHealth(url)
    }
    
    /**
     * Get current session ID
     */
    fun getSessionId(): String? {
        return stateManager.getCurrentState().sessionId
    }
    
    /**
     * Check if WebSocket is connected
     */
    fun isConnected(): Boolean {
        return stateManager.getCurrentState().isConnected
    }
    
    /**
     * Send ShortArray as binary audio data
     */
    suspend fun sendShortArrayBinary(audioId: UUID, shortArray: ShortArray): Boolean {
        val byteArray = ByteArray(shortArray.size * 2)
        for (i in shortArray.indices) {
            val short = shortArray[i]
            byteArray[i * 2] = (short.toInt() shr 8).toByte()
            byteArray[i * 2 + 1] = short.toByte()
        }
        return sendAudioBinary(audioId, byteArray)
    }
    
    /**
     * Transcribe audio file - automatically connects if needed and sends audio
     */
    suspend fun transcribeFile(audioBytes: ByteArray, host: String = "localhost", port: Int = 8000): String? {
        try {
            // Connect if not already connected
            if (!isConnected()) {
                Log.d(tag, "Not connected, establishing connection to $host:$port")
                val connected = connect(host, port, useHttps = false, language = "uk")
                if (!connected) {
                    Log.e(tag, "Failed to connect to WebSocket server")
                    return null
                }

                // Wait a bit for connection to be fully established
                delay(500)
            }

            val resultDeferred = CompletableDeferred<String?>()
            val collectionJob = scope.launch {
                messages.collect { message ->
                    when (message) {
                        is FinalResultMessage -> resultDeferred.complete(message.text)
                        is ErrorMessage -> resultDeferred.complete(null)
                        else -> {}
                    }
                }
            }

            try {
                Log.d(tag, "Sending audio for transcription: ${audioBytes.size} bytes")
                sendAudio(audioBytes, isFinal = true)
                val result = withTimeoutOrNull(30000) {
                    resultDeferred.await()
                }
                Log.d(tag, "Transcription result: ${result?.take(50) ?: "null"}")
                return result
            } catch (e: Exception) {
                Log.e(tag, "Error during transcription", e)
                return null
            } finally {
                collectionJob.cancel()
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to transcribe file", e)
            return null
        }
    }
    
    /**
     * Cleanup resources
     */
    fun cleanup() {
        scope.launch {
            disconnect()
            stateManager.cleanup()
            scope.cancel()
        }
    }
    
    private fun attemptReconnect() {
        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
            Log.e(tag, "Max reconnect attempts reached")
            stateManager.emit(WebSocketEvent.ErrorOccurred("Max reconnect attempts reached"))
            return
        }
        
        reconnectAttempts++
        Log.d(tag, "Attempting to reconnect ($reconnectAttempts/$MAX_RECONNECT_ATTEMPTS)")
        
        scope.launch {
            delay(RECONNECT_DELAY_MS)
            
            val currentState = stateManager.getCurrentState()
            val url = currentState.connectionState.url
            
            if (url != null) {
                // Parse URL to extract host, port, and protocol
                val uri = java.net.URI(url)
                val host = uri.host
                val port = uri.port
                val useHttps = uri.scheme == "wss"
                
                if (host != null && port != -1) {
                    connect(host, port, useHttps, "uk")
                }
            }
        }
    }
}
