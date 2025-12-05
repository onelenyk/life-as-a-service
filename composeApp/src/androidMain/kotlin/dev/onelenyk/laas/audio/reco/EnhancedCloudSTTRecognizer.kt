package dev.onelenyk.laas.audio.reco

import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import dev.onelenyk.laas.audio.websocket.*

/**
 * Enhanced CloudSTTRecognizer using WebSocketService
 * Simplified implementation with repository pattern
 */
class EnhancedCloudSTTRecognizer : STTRecognizer, WebSocketMessageHandler {
    
    private val tag = "EnhancedCloudSTT"
    private val webSocketManager = WebSocketAudioManager.getInstance()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null
    private var errorListener: ((String) -> Unit)? = null
    private var connectionStateListener: ((ConnectionState) -> Unit)? = null
    
    @Volatile
    private var isActive = false
    private var messageCollectionJob: Job? = null
    
    override val isStreamBased: Boolean get() = true
    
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
        
        val cfg = CloudSTTConfigProvider.config
        Log.d(tag, "Starting enhanced WebSocket recognition")
        
        isActive = true
        
        // Start connection
        scope.launch {
            try {
                val connected = webSocketManager.connect(
                    host = cfg.host,
                    port = cfg.port,
                    useHttps = cfg.useHttps,
                    config = SessionConfig(
                        language = cfg.language,
                        model = "base"
                    )
                )
                
                if (connected) {
                    Log.d(tag, "WebSocket connected successfully")
                    startMessageCollection()
                } else {
                    Log.e(tag, "Failed to connect WebSocket")
                    withContext(Dispatchers.Main) {
                        errorListener?.invoke("Failed to connect")
                    }
                    this@EnhancedCloudSTTRecognizer.isActive = false
                }
            } catch (e: Exception) {
                Log.e(tag, "Connection error", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("Connection error: ${e.message}")
                }
                this@EnhancedCloudSTTRecognizer.isActive = false

            }
        }
        
        return true
    }
    
    override fun acceptWaveForm(buffer: ShortArray) {
        if (!isActive || !webSocketManager.isConnected()) return
        
        scope.launch {
            try {
                val success = webSocketManager.sendShortArray(buffer)
                if (!success) {
                    Log.w(tag, "Failed to send audio data")
                    withContext(Dispatchers.Main) {
                        errorListener?.invoke("Failed to send audio")
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Error sending audio", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("Audio send error: ${e.message}")
                }
            }
        }
    }
    
    override fun stopRecognition() {
        Log.d(tag, "Stopping enhanced WebSocket recognition")
        isActive = false
        
        scope.launch {
            try {
                webSocketManager.disconnect()
                messageCollectionJob?.cancel()
                Log.d(tag, "WebSocket disconnected")
            } catch (e: Exception) {
                Log.e(tag, "Error during disconnect", e)
            }
        }
    }
    
    override fun destroy() {
        Log.d(tag, "Destroying EnhancedCloudSTTRecognizer")
        stopRecognition()
        scope.cancel()
    }
    
    /**
     * Get current connection state
     */
    fun getCurrentConnectionState(): ConnectionState = webSocketManager.getCurrentState()
    
    /**
     * Test connection
     */
    suspend fun testConnection(): Boolean {
        val cfg = CloudSTTConfigProvider.config
        return webSocketManager.testHttpConnection(cfg.host, cfg.port, cfg.useHttps)
    }
    
    private fun startMessageCollection() {
        messageCollectionJob = scope.launch {
            webSocketManager.messages.collect { message ->
                try {
                    handleMessage(message)
                } catch (e: Exception) {
                    Log.e(tag, "Error handling message", e)
                }
            }
        }
        
        // Also listen for connection state changes
        scope.launch {
            webSocketManager.connectionState.collect { state ->
                withContext(Dispatchers.Main) {
                    connectionStateListener?.invoke(state)
                }
            }
        }
    }
    
    private suspend fun handleMessage(message: WebSocketMessage) {
        when (message) {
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
                Log.e(tag, "Server error: ${message.error}")
                withContext(Dispatchers.Main) {
                    errorListener?.invoke(message.error)
                }
            }
            is SessionStartedMessage -> {
                Log.d(tag, "Session started: ${message.sessionId}")
            }
            else -> {
                Log.d(tag, "Received message: ${message.type}")
            }
        }
    }
    
    // WebSocketMessageHandler interface
    override suspend fun onMessage(message: WebSocketMessage) {
        handleMessage(message)
    }
    
    override suspend fun onConnectionStateChange(state: ConnectionState) {
        withContext(Dispatchers.Main) {
            connectionStateListener?.invoke(state)
        }
    }
}
