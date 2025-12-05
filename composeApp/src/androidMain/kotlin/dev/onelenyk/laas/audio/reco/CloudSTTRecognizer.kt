package dev.onelenyk.laas.audio.reco

import android.util.Log
import dev.onelenyk.laas.audio.websocket.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class STTMetadata(
    val language: String = "uk",
    val segment_id: String = "",
    val start_ms: Long = 0
)

@Serializable
data class STTResponse(
    val segment_id: String? = null,
    val start_ms: Long? = null,
    val language: String? = null,
    val language_probability: Float? = null,
    val text: String? = null,
    val segments: List<STTResponseSegment>? = null,
    val error: String? = null
)

@Serializable
data class STTResponseSegment(
    val id: Int,
    val start: Float,
    val end: Float,
    val text: String
)

/**
 * Cloud STT Recognizer using WebSocket transport
 * WebSocket lifecycle is managed externally (e.g., in MainActivity)
 * This recognizer only sends audio if WebSocket is connected
 */
class CloudSTTRecognizer : STTRecognizer, WebSocketMessageHandler {

    private val tag = "CloudSTTRecognizer"
    private val json = Json { ignoreUnknownKeys = true }
    private val webSocketManager = WebSocketAudioManager.getInstance()
    
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null
    private var errorListener: ((String) -> Unit)? = null
    private var connectionStateListener: ((ConnectionState) -> Unit)? = null
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile
    private var isActive = false
    private var messageCollectionJob: Job? = null
    
    // Connection state
    private var currentState = ConnectionState(isConnected = false)

    override val isStreamBased: Boolean = true // WebSocket is always stream-based

    override fun setResultListener(listener: (String) -> Unit) {
        this.resultListener = listener
    }

    override fun setPartialResultListener(listener: (String) -> Unit) {
        this.partialResultListener = listener
    }

    override fun setErrorListener(listener: (String) -> Unit) {
        this.errorListener = listener
    }

    override fun setModelLoadingProgressListener(listener: ((Float, String) -> Unit)?) {
        // No model loading for cloud-based STT
    }
    
    fun setConnectionStateListener(listener: (ConnectionState) -> Unit) {
        this.connectionStateListener = listener
    }

    override fun startRecognition(): Boolean {
        if (isActive) {
            Log.w(tag, "Recognition already active")
            return false
        }

        if (!webSocketManager.isConnected()) {
            Log.e(tag, "Cannot start recognition: WebSocket not connected")
            errorListener?.invoke("WebSocket not connected")
            return false
        }

        Log.d(tag, "Starting recognition (WebSocket already connected)")
        isActive = true
        
        // Start collecting messages
        startMessageCollection()
        return true
    }

    private fun startMessageCollection() {
        messageCollectionJob = scope.launch {
            webSocketManager.messages.collect { message ->
                try {
                    onMessage(message)
                } catch (e: Exception) {
                    Log.e(tag, "Error handling message", e)
                }
            }
        }
        
        scope.launch {
            webSocketManager.connectionState.collect { state ->
                updateConnectionState(state)
            }
        }
    }

    override fun acceptWaveForm(buffer: ShortArray) {
        if (!isActive) return

        if (!webSocketManager.isConnected()) {
            Log.w(tag, "WebSocket not connected, cannot send audio")
            return
        }

        scope.launch {
            try {
                webSocketManager.sendShortArray(buffer)
            } catch (e: Exception) {
                Log.e(tag, "Error sending audio chunk", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("Send error: ${e.message}")
                }
            }
        }
    }

    override fun stopRecognition() {
        Log.d(tag, "Stopping recognition (WebSocket remains connected)")
        isActive = false
        
        messageCollectionJob?.cancel()
        messageCollectionJob = null
    }

    override suspend fun onMessage(message: WebSocketMessage) {
        when (message) {
            is SessionStartedMessage -> {
                Log.d(tag, "Session started: ${message.sessionId}")
                updateConnectionState(ConnectionState(
                    isConnected = true,
                    sessionId = message.sessionId
                ))
            }
            is PartialResultMessage -> {
                Log.d(tag, "Partial result: ${message.text}")
                withContext(Dispatchers.Main) {
                    partialResultListener?.invoke(message.text)
                }
            }
            is FinalResultMessage -> {
                Log.d(tag, "Final result: ${message.text}")
                withContext(Dispatchers.Main) {
                    resultListener?.invoke(message.text)
                }
            }
            is ErrorMessage -> {
                Log.e(tag, "Error from server: ${message.error}")
                updateConnectionState(currentState.copy(lastError = message.error))
                withContext(Dispatchers.Main) {
                    errorListener?.invoke(message.error)
                }
            }
            is SessionFinishedMessage -> {
                Log.d(tag, "Session finished: ${message.sessionId}")
            }
            else -> {
                Log.d(tag, "Unhandled message type: ${message.type}")
            }
        }
    }

    override suspend fun onConnectionStateChange(state: ConnectionState) {
        updateConnectionState(state)
    }

    private fun updateConnectionState(state: ConnectionState) {
        currentState = state
        scope.launch(Dispatchers.Main) {
            connectionStateListener?.invoke(state)
        }
    }

    override fun destroy() {
        Log.d(tag, "Destroying CloudSTTRecognizer")
        isActive = false
        messageCollectionJob?.cancel()
        scope.cancel()
    }
}
