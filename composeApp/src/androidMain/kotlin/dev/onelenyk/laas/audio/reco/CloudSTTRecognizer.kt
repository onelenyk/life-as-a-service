package dev.onelenyk.laas.audio.reco

import android.util.Log
import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
    val segments: List<STTSegment>? = null,
    val error: String? = null
)

@Serializable
data class STTSegment(
    val id: Int,
    val start: Float,
    val end: Float,
    val text: String
)

class CloudSTTRecognizer(
    // Config is now read from CloudSTTConfigProvider at runtime
) : STTRecognizer {

    private val tag = "CloudSTTRecognizer"
    private val json = Json { ignoreUnknownKeys = true }
    
    private var client: HttpClient? = null
    private var webSocketSession: DefaultClientWebSocketSession? = null
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null
    private var errorListener: ((String) -> Unit)? = null
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile
    private var isActive = false
    private var sessionJob: Job? = null

    // HTTP transport: buffer audio chunks until stopRecognition
    private val audioBuffer = ByteArrayOutputStream()
    private var httpJob: Job? = null

    override val isStreamBased: Boolean get() = CloudSTTConfigProvider.config.transport == TransportType.WEBSOCKET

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

    override fun startRecognition(): Boolean {
        if (isActive) {
            Log.w(tag, "Recognition already active")
            return false
        }

        val cfg = CloudSTTConfigProvider.config
        Log.d(tag, "Starting cloud STT recognition, transport=${cfg.transport}, endpoint=${if (cfg.transport == TransportType.WEBSOCKET) cfg.wsEndpoint else cfg.httpEndpoint}")
        isActive = true

        // Initialize Ktor client
        client = HttpClient(OkHttp) {
            install(WebSockets) {
                pingInterval = 20_000
            }
        }

        when (cfg.transport) {
            TransportType.WEBSOCKET -> startWebSocket()
            TransportType.HTTP -> startHttp()
        }

        return true
    }

    private fun startWebSocket() {
        sessionJob = scope.launch {
            try {
                connectAndStream()
            } catch (e: Exception) {
                Log.e(tag, "WebSocket session error", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("Connection error: ${e.message}")
                }
                this@CloudSTTRecognizer.isActive = false
            }
        }
    }

    private fun startHttp() {
        // HTTP is non-streaming: just collect audio until stopRecognition
        // No session job needed; acceptWaveForm will buffer
    }

    private suspend fun connectAndStream() {
        val currentClient = client ?: return
        val cfg = CloudSTTConfigProvider.config
        
        try {
            currentClient.webSocket(cfg.wsEndpoint) {
                webSocketSession = this
                Log.d(tag, "WebSocket connected to ${cfg.wsEndpoint}")

                // Send metadata as first message
                val metadata = STTMetadata(
                    language = cfg.language,
                    segment_id = System.currentTimeMillis().toString(),
                    start_ms = System.currentTimeMillis()
                )
                val metadataJson = json.encodeToString(metadata)
                send(Frame.Text(metadataJson))
                Log.d(tag, "Sent metadata: $metadataJson")

                // Listen for responses in a separate coroutine
                launch {
                    try {
                        for (frame in incoming) {
                            when (frame) {
                                is Frame.Text -> {
                                    val responseText = frame.readText()
                                    Log.d(tag, "Received response: $responseText")
                                    handleResponse(responseText)
                                }
                                is Frame.Close -> {
                                    Log.d(tag, "WebSocket closed by server")
                                    break
                                }
                                else -> {
                                    Log.v(tag, "Received frame: ${frame.frameType}")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(tag, "Error receiving frames", e)
                        withContext(Dispatchers.Main) {
                            errorListener?.invoke("Receive error: ${e.message}")
                        }
                    }
                }

                // Keep session alive while active
                while (isActive) {
                    delay(100)
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "WebSocket connection failed", e)
            withContext(Dispatchers.Main) {
                errorListener?.invoke("Connection failed: ${e.message}")
            }
        } finally {
            webSocketSession = null
            Log.d(tag, "WebSocket session ended")
        }
    }

    private suspend fun handleResponse(responseText: String) {
        try {
            val response = json.decodeFromString<STTResponse>(responseText)
            
            if (response.error != null) {
                Log.e(tag, "Server error: ${response.error}")
                withContext(Dispatchers.Main) {
                    errorListener?.invoke(response.error)
                }
                return
            }

            val text = response.text ?: ""
            if (text.isNotEmpty()) {
                Log.d(tag, "Transcription result: $text")
                withContext(Dispatchers.Main) {
                    resultListener?.invoke(text)
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Error parsing response", e)
            withContext(Dispatchers.Main) {
                errorListener?.invoke("Parse error: ${e.message}")
            }
        }
    }

    override fun acceptWaveForm(buffer: ShortArray) {
        if (!isActive) return

        when (CloudSTTConfigProvider.config.transport) {
            TransportType.WEBSOCKET -> acceptWaveFormWebSocket(buffer)
            TransportType.HTTP -> acceptWaveFormHttp(buffer)
        }
    }

    private fun acceptWaveFormWebSocket(buffer: ShortArray) {
        if (webSocketSession == null) return

        // Convert ShortArray to ByteArray (16-bit PCM to bytes)
        val byteBuffer = ByteBuffer.allocate(buffer.size * 2)
        byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        for (sample in buffer) {
            byteBuffer.putShort(sample)
        }
        val audioBytes = byteBuffer.array()

        // Send audio chunk as binary frame
        scope.launch {
            try {
                webSocketSession?.send(Frame.Binary(true, audioBytes))
                Log.v(tag, "Sent audio chunk: ${audioBytes.size} bytes")
            } catch (e: Exception) {
                Log.e(tag, "Error sending audio chunk", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("Send error: ${e.message}")
                }
            }
        }
    }

    private fun acceptWaveFormHttp(buffer: ShortArray) {
        // Buffer audio chunks as bytes
        val byteBuffer = ByteBuffer.allocate(buffer.size * 2)
        byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        for (sample in buffer) {
            byteBuffer.putShort(sample)
        }
        synchronized(audioBuffer) {
            audioBuffer.write(byteBuffer.array())
        }
    }

    override fun stopRecognition() {
        Log.d(tag, "Stopping cloud STT recognition")
        isActive = false
        
        when (CloudSTTConfigProvider.config.transport) {
            TransportType.WEBSOCKET -> stopWebSocket()
            TransportType.HTTP -> stopHttp()
        }
    }

    private fun stopWebSocket() {
        scope.launch {
            try {
                webSocketSession?.close(CloseReason(CloseReason.Codes.NORMAL, "Recognition stopped"))
                webSocketSession = null
                sessionJob?.cancelAndJoin()
                sessionJob = null
                Log.d(tag, "WebSocket stopped")
            } catch (e: Exception) {
                Log.e(tag, "Error stopping WebSocket", e)
            }
        }
    }

    private fun stopHttp() {
        httpJob = scope.launch {
            try {
                val currentClient = client ?: return@launch
                val cfg = CloudSTTConfigProvider.config
                val audioBytes: ByteArray
                synchronized(audioBuffer) {
                    audioBytes = audioBuffer.toByteArray()
                    audioBuffer.reset()
                }

                if (audioBytes.isEmpty()) {
                    Log.w(tag, "No audio data to send")
                    return@launch
                }

                Log.d(tag, "Sending ${audioBytes.size} bytes via HTTP POST to ${cfg.httpEndpoint}")

                // Prepare multipart form data
                val boundary = "----WebKitFormBoundary${System.currentTimeMillis()}"
                val formData = ByteArrayOutputStream()
                val writer = formData.writer()

                // Metadata part
                writer.append("--$boundary\r\n")
                    .append("Content-Disposition: form-data; name=\"language\"\r\n\r\n")
                    .append(cfg.language)
                    .append("\r\n")
                writer.append("--$boundary\r\n")
                    .append("Content-Disposition: form-data; name=\"segment_id\"\r\n\r\n")
                    .append(System.currentTimeMillis().toString())
                    .append("\r\n")
                writer.append("--$boundary\r\n")
                    .append("Content-Disposition: form-data; name=\"start_ms\"\r\n\r\n")
                    .append("0")
                    .append("\r\n")

                // Audio part
                writer.append("--$boundary\r\n")
                    .append("Content-Disposition: form-data; name=\"audio\"; filename=\"audio.wav\"\r\n")
                    .append("Content-Type: audio/wav\r\n\r\n")
                writer.flush()
                formData.write(audioBytes)
                writer.append("\r\n")
                writer.append("--$boundary--\r\n")
                writer.flush()

                val response = currentClient.post(cfg.httpEndpoint) {
                    header(HttpHeaders.ContentType, "multipart/form-data; boundary=$boundary")
                    setBody(formData.toByteArray())
                }

                val responseText = response.bodyAsText()
                Log.d(tag, "HTTP response: $responseText")
                handleResponse(responseText)
            } catch (e: Exception) {
                Log.e(tag, "HTTP POST error", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("HTTP error: ${e.message}")
                }
            }
        }
    }

    override fun destroy() {
        Log.d(tag, "Destroying CloudSTTRecognizer")
        stopRecognition()
        
        scope.launch {
            try {
                client?.close()
                client = null
            } catch (e: Exception) {
                Log.e(tag, "Error closing client", e)
            }
        }
        
        scope.cancel()
    }
}
