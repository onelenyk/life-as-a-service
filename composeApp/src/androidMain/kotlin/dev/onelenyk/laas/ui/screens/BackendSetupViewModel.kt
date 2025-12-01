package dev.onelenyk.laas.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.onelenyk.laas.audio.reco.CloudSTTConfig
import dev.onelenyk.laas.audio.reco.CloudSTTConfigProvider
import dev.onelenyk.laas.audio.reco.TransportType
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class BackendConfig(
    val host: String = "0.0.0.0",
    val port: Int = 8000,
    val useHttps: Boolean = false,
    val transport: TransportType = TransportType.WEBSOCKET
)

sealed class BackendTestResult {
    object Idle : BackendTestResult()
    object Testing : BackendTestResult()
    data class Success(val response: String) : BackendTestResult()
    data class Error(val message: String) : BackendTestResult()
}

class BackendSetupViewModel(
    private val httpClient: HttpClient
) : ViewModel() {
    private val _config = MutableStateFlow(BackendConfig())
    val config: StateFlow<BackendConfig> = _config.asStateFlow()

    private val _testResult = MutableStateFlow<BackendTestResult>(BackendTestResult.Idle)
    val testResult: StateFlow<BackendTestResult> = _testResult.asStateFlow()

    fun updateHost(host: String) {
        _config.value = _config.value.copy(host = host.trim())
        saveToProvider()
    }

    fun updatePort(port: String) {
        _config.value = _config.value.copy(port = port.toIntOrNull() ?: 8000)
        saveToProvider()
    }

    fun updateUseHttps(use: Boolean) {
        _config.value = _config.value.copy(useHttps = use)
        saveToProvider()
    }

    fun updateTransport(transport: TransportType) {
        _config.value = _config.value.copy(transport = transport)
        saveToProvider()
    }

    private fun saveToProvider() {
        CloudSTTConfigProvider.updateConfig(toCloudSTTConfig())
    }

    fun testHttpHealth() {
        viewModelScope.launch {
            _testResult.value = BackendTestResult.Testing
            try {
                val cfg = _config.value
                val protocol = if (cfg.useHttps) "https" else "http"
                val url = "$protocol://${cfg.host}:${cfg.port}/health"
                android.util.Log.d("BackendSetup", "Testing HTTP health: $url")
                
                val response = httpClient.get(url)
                val body = response.bodyAsText()
                
                android.util.Log.d("BackendSetup", "HTTP response: $body")
                _testResult.value = BackendTestResult.Success("HTTP OK: $body")
            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "HTTP health failed", e)
                _testResult.value = BackendTestResult.Error("HTTP health failed: ${e.message}")
            }
        }
    }

    fun testWebSocketConnection() {
        viewModelScope.launch {
            _testResult.value = BackendTestResult.Testing
            try {
                val cfg = _config.value
                val protocol = if (cfg.useHttps) "wss" else "ws"
                val url = "$protocol://${cfg.host}:${cfg.port}/ws/stt"
                
                android.util.Log.d("BackendSetup", "Testing WebSocket connection: $url")
                
                httpClient.webSocket(url) {
                    android.util.Log.d("BackendSetup", "WebSocket connected, sending metadata")
                    
                    // Send metadata
                    val metadata = """{"language":null,"segment_id":"test-001","start_ms":0}"""
                    android.util.Log.d("BackendSetup", "Sending metadata: $metadata")
                    send(Frame.Text(metadata))
                    
                    // Send empty binary to trigger close/response
                    android.util.Log.d("BackendSetup", "Sending end marker")
                    send(Frame.Binary(false, byteArrayOf()))
                    
                    // Wait for response
                    android.util.Log.d("BackendSetup", "Waiting for response...")
                    val response = (incoming.receive() as? Frame.Text)?.readText()
                    
                    if (response != null) {
                        android.util.Log.d("BackendSetup", "WebSocket response: $response")
                        _testResult.value = BackendTestResult.Success("WebSocket OK: $response")
                    } else {
                        android.util.Log.w("BackendSetup", "WebSocket: No response received")
                        _testResult.value = BackendTestResult.Error("WebSocket: No response")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "WebSocket connection failed", e)
                _testResult.value = BackendTestResult.Error("WebSocket failed: ${e.message}")
            }
        }
    }

    fun testWebSocketSTT() {
        viewModelScope.launch {
            _testResult.value = BackendTestResult.Testing
            try {
                val cfg = _config.value
                val protocol = if (cfg.useHttps) "wss" else "ws"
                val url = "$protocol://${cfg.host}:${cfg.port}/ws/stt"
                
                android.util.Log.d("BackendSetup", "Testing WebSocket STT: $url")
                
                httpClient.webSocket(url) {
                    android.util.Log.d("BackendSetup", "WebSocket STT connected, sending metadata")
                    
                    // Send metadata
                    val metadata = """{"language":"en","segment_id":"test-001","start_ms":0}"""
                    android.util.Log.d("BackendSetup", "Sending STT metadata: $metadata")
                    send(Frame.Text(metadata))
                    
                    // Send small test audio (1 second of silence)
                    android.util.Log.d("BackendSetup", "Generating 1 second of silence audio")
                    val silenceAudio = generateSilenceWav(16000, 1) // 1 second at 16kHz
                    android.util.Log.d("BackendSetup", "Sending silence audio: ${silenceAudio.size} bytes")
                    send(Frame.Binary(true, silenceAudio))
                    
                    // Send end marker
                    android.util.Log.d("BackendSetup", "Sending end marker for STT")
                    send(Frame.Binary(true, byteArrayOf()))
                    
                    // Wait for response
                    android.util.Log.d("BackendSetup", "Waiting for STT transcription response...")
                    val response = (incoming.receive() as? Frame.Text)?.readText()
                    
                    if (response != null) {
                        android.util.Log.d("BackendSetup", "STT transcription response: $response")
                        _testResult.value = BackendTestResult.Success("WebSocket STT OK: $response")
                    } else {
                        android.util.Log.w("BackendSetup", "WebSocket STT: No transcription response")
                        _testResult.value = BackendTestResult.Error("WebSocket STT: No response")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "WebSocket STT failed", e)
                _testResult.value = BackendTestResult.Error("WebSocket STT failed: ${e.message}")
            }
        }
    }
    
    private fun generateSilenceWav(sampleRate: Int, durationSeconds: Int): ByteArray {
        val samples = sampleRate * durationSeconds
        val dataSize = samples * 2
        val totalSize = 44 + dataSize
        
        android.util.Log.d("BackendSetup", "Generating WAV: sampleRate=$sampleRate, duration=${durationSeconds}s, samples=$samples, dataSize=$dataSize")
        
        return java.nio.ByteBuffer.allocate(totalSize).apply {
            order(java.nio.ByteOrder.LITTLE_ENDIAN)
            
            // WAV header
            put("RIFF".toByteArray())                     // ChunkID
            putInt(dataSize + 36)                          // ChunkSize
            put("WAVE".toByteArray())                     // Format
            put("fmt ".toByteArray())                     // Subchunk1ID
            putInt(16)                                    // Subchunk1Size
            putShort(1)                                   // AudioFormat (PCM)
            putShort(1)                                   // NumChannels
            putInt(sampleRate)                            // SampleRate
            putInt(sampleRate * 1 * 16 / 8)               // ByteRate
            putShort((1 * 16 / 8).toShort())              // BlockAlign
            putShort(16)                                  // BitsPerSample
            put("data".toByteArray())                     // Subchunk2ID
            putInt(dataSize)                              // Subchunk2Size
            
            android.util.Log.d("BackendSetup", "WAV header written, writing silence data...")
            
            // Silence data (all zeros)
            repeat(samples) {
                putShort(0)
            }
            
            android.util.Log.d("BackendSetup", "Silence WAV generated: ${totalSize} bytes total")
        }.array()
    }

    fun clearResult() {
        _testResult.value = BackendTestResult.Idle
    }

    // Expose CloudSTTConfig for use by CloudSTTRecognizer
    fun toCloudSTTConfig(): CloudSTTConfig {
        val cfg = _config.value
        return CloudSTTConfig(
            host = cfg.host,
            port = cfg.port,
            useHttps = cfg.useHttps,
            transport = cfg.transport,
            language = "uk" // Default language; can be made configurable later
        )
    }
}
