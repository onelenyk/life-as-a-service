package dev.onelenyk.laas.audio.websocket

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.*
import java.util.Base64

/**
 * Manager for WebSocket Audio sessions.
 * Handles state, session lifecycle, and audio streaming.
 */
class WebSocketAudioManager private constructor() {
    private val tag = "WebSocketAudioManager"
    
    // Dependencies
    private val client = HttpClient(OkHttp) {
        install(WebSockets) {
            pingInterval = 20_000
        }
    }
    private val service = KtorWebSocketService(client)
    private val repository = WebSocketRepository(service)
    
    // State
    private var sessionId: String? = null
    private var audioSequence = 0
    
    private val _connectionState = MutableStateFlow(ConnectionState(isConnected = false))
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    
    private val _messages = MutableSharedFlow<WebSocketMessage>()
    val messages: SharedFlow<WebSocketMessage> = _messages.asSharedFlow()
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var sessionJob: Job? = null
    
    companion object {
        @Volatile
        private var INSTANCE: WebSocketAudioManager? = null
        
        fun getInstance(): WebSocketAudioManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: WebSocketAudioManager().also { INSTANCE = it }
            }
        }
    }
    
    /**
     * Connect to WebSocket
     */
    suspend fun connect(host: String, port: Int, useHttps: Boolean = false, config: SessionConfig = SessionConfig()): Boolean {
        val protocol = if (useHttps) "wss" else "ws"
        val url = "$protocol://$host:$port/ws/stt"
        
        // Reset state
        disconnect()
        
        return try {
            Log.d(tag, "Connecting to $url")
            
            // Start collecting events
            val connectedDeferred = CompletableDeferred<Boolean>()
            
            sessionJob = scope.launch {
                repository.connect(url).collect { event ->
                    when (event) {
                        is WebSocketRepoEvent.Connected -> {
                            Log.d(tag, "Connected")
                            _connectionState.value = ConnectionState(isConnected = true)
                            
                            // Start session
                            startSession(config)
                            connectedDeferred.complete(true)
                        }
                        is WebSocketRepoEvent.Message -> {
                            val msg = event.message
                            _messages.emit(msg)
                            updateConnectionStateFromMessage(msg)
                        }
                        is WebSocketRepoEvent.Error -> {
                            Log.e(tag, "Error: ${event.error.message}")
                            _connectionState.value = _connectionState.value.copy(
                                lastError = event.error.message
                            )
                            if (!connectedDeferred.isCompleted) {
                                connectedDeferred.complete(false)
                            }
                        }
                        is WebSocketRepoEvent.Closed -> {
                            Log.d(tag, "Closed: ${event.reason}")
                            _connectionState.value = ConnectionState(
                                isConnected = false,
                                lastError = "Closed: ${event.reason}"
                            )
                        }
                    }
                }
            }
            
            // Wait for connection (with timeout)
            withTimeoutOrNull(5000) {
                connectedDeferred.await()
            } ?: false
            
        } catch (e: Exception) {
            Log.e(tag, "Connection failed", e)
            false
        }
    }
    
    private suspend fun startSession(config: SessionConfig) {
        sessionId = UUID.randomUUID().toString()
        audioSequence = 0
        
        val startMessage = WebSocketMessageFactory.createStartSession(
            sessionId = sessionId!!,
            config = config
        )
        
        repository.sendMessage(startMessage)
        Log.d(tag, "Sent start session message")
    }
    
    /**
     * Send audio chunk
     */
    suspend fun sendAudio(audioData: ByteArray, isFinal: Boolean = false): Boolean {
        val currentSessionId = sessionId ?: return false
        if (!_connectionState.value.isConnected) return false
        
        return try {
            val base64Audio = Base64.getEncoder().encodeToString(audioData)
            val audioMessage = WebSocketMessageFactory.createAudioData(
                sessionId = currentSessionId,
                audio = base64Audio,
                sequence = audioSequence++,
                isFinal = isFinal
            )
            
            repository.sendMessage(audioMessage)
            true
        } catch (e: Exception) {
            Log.e(tag, "Failed to send audio", e)
            _connectionState.value = _connectionState.value.copy(
                lastError = "Send error: ${e.message}"
            )
            false
        }
    }
    
    /**
     * Send audio chunk (ShortArray)
     */
    suspend fun sendShortArray(audioData: ShortArray): Boolean {
        val byteBuffer = java.nio.ByteBuffer.allocate(audioData.size * 2)
        byteBuffer.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (sample in audioData) {
            byteBuffer.putShort(sample)
        }
        return sendAudio(byteBuffer.array())
    }
    
    /**
     * Disconnect
     */
    suspend fun disconnect() {
        try {
            sessionId?.let { id ->
                if (_connectionState.value.isConnected) {
                    val endMessage = WebSocketMessageFactory.createEndSession(id)
                    repository.sendMessage(endMessage)
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Error sending end session", e)
        }
        
        repository.disconnect()
        sessionJob?.cancel()
        sessionJob = null
        sessionId = null
        audioSequence = 0
        _connectionState.value = ConnectionState(isConnected = false)
    }
    
    /**
     * Test HTTP connection
     */
    suspend fun testHttpConnection(host: String, port: Int, useHttps: Boolean = false): Boolean {
        val protocol = if (useHttps) "https" else "http"
        val url = "$protocol://$host:$port"
        return repository.checkHealth(url)
    }
    
    /**
     * Get session ID
     */
    fun getSessionId(): String? = sessionId
    
    /**
     * Send test message
     */
    suspend fun sendTestMessage(): Boolean {
        if (!_connectionState.value.isConnected) return false
        
        return try {
            val testMessage = WebSocketMessageFactory.createStartSession(
                sessionId = UUID.randomUUID().toString(),
                config = SessionConfig(language = "uk", model = "base")
            )
            repository.sendMessage(testMessage)
            true
        } catch (e: Exception) {
            Log.e(tag, "Failed to send test message", e)
            false
        }
    }
    
    fun isConnected(): Boolean = _connectionState.value.isConnected
    
    fun getCurrentState(): ConnectionState = _connectionState.value
    
    private fun updateConnectionStateFromMessage(message: WebSocketMessage) {
        when (message) {
            is SessionStartedMessage -> {
                _connectionState.value = _connectionState.value.copy(
                    sessionId = message.sessionId
                )
            }
            is PartialResultMessage -> {
                _connectionState.value = _connectionState.value.copy(
                    isTranscribing = true
                )
            }
            is FinalResultMessage -> {
                _connectionState.value = _connectionState.value.copy(
                    isTranscribing = false
                )
            }
            is ErrorMessage -> {
                _connectionState.value = _connectionState.value.copy(
                    lastError = message.error,
                    isTranscribing = false
                )
            }
            is SessionFinishedMessage -> {
                Log.d(tag, "Session finished: ${message.sessionId}")
                _connectionState.value = _connectionState.value.copy(
                    isTranscribing = false
                )
            }
            else -> Unit
        }
    }

    /**
     * Transcribe a complete audio file and return the result.
     * Uses the existing WebSocket connection.
     * @param audioBytes Raw audio data (no WAV header expected, just PCM)
     * @return Transcription result or null if failed
     */
    suspend fun transcribeFile(audioBytes: ByteArray): String? {
        if (!isConnected()) {
            Log.e(tag, "transcribeFile: Not connected")
            return null
        }

        return try {
            Log.d(tag, "transcribeFile: Sending ${audioBytes.size} bytes")
            
            // Create a deferred to wait for result
            val resultDeferred = CompletableDeferred<String?>()
            
            // Collect messages until we get a final result
            val collectionJob = scope.launch {
                messages.collect { message ->
                    Log.d(tag, "transcribeFile: Received ${message.type}")
                    when (message) {
                        is FinalResultMessage -> {
                            Log.d(tag, "transcribeFile: Final result: ${message.text}")
                            resultDeferred.complete(message.text)
                        }
                        is ErrorMessage -> {
                            Log.e(tag, "transcribeFile: Error: ${message.error}")
                            resultDeferred.complete(null)
                        }
                        else -> Unit
                    }
                }
            }
            
            // Send the audio as final
            val sent = sendAudio(audioBytes, isFinal = true)
            if (!sent) {
                Log.e(tag, "transcribeFile: Failed to send audio")
                collectionJob.cancel()
                return null
            }
            
            // Wait for result with timeout
            val result = withTimeoutOrNull(30_000) {
                resultDeferred.await()
            }
            
            collectionJob.cancel()
            result
            
        } catch (e: Exception) {
            Log.e(tag, "transcribeFile: Exception", e)
            null
        }
    }
}

