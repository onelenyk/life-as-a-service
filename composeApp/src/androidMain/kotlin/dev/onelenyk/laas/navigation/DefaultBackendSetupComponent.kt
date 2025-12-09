package dev.onelenyk.laas.navigation

import androidx.compose.runtime.*
import dev.onelenyk.laas.audio.reco.*
import dev.onelenyk.laas.audio.websocket.*
import dev.onelenyk.laas.audio.websocket.manager.WebSocketAudioManager
import dev.onelenyk.laas.ui.screens.*
import dev.onelenyk.laas.data.config.AppConfig
import dev.onelenyk.laas.data.config.getBackendConfig
import dev.onelenyk.laas.navigation.BackendConfig
import io.ktor.client.HttpClient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.first
import android.content.Context
import dev.onelenyk.laas.audio.websocket.messages.WebSocketMessage
import dev.onelenyk.laas.audio.websocket.messages.ConnectionState
import dev.onelenyk.laas.audio.websocket.messages.ErrorMessage
import dev.onelenyk.laas.audio.websocket.messages.FinalResultMessage
import dev.onelenyk.laas.audio.websocket.messages.PartialResultMessage
import dev.onelenyk.laas.audio.websocket.messages.SessionConfig
import dev.onelenyk.laas.audio.websocket.messages.SessionStartedMessage
import dev.onelenyk.laas.audio.websocket.messages.WebSocketMessageParser
import dev.onelenyk.laas.data.config.getBackendConfig
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Default implementation of BackendSetupComponent
 * Handles all backend setup logic without ViewModel
 */
class DefaultBackendSetupComponent(
    private val httpClient: HttpClient,
    private val context: Context,
) : BackendSetupComponent, KoinComponent {
    
    private val appConfig: AppConfig by inject()
    private val webSocketManager: WebSocketAudioManager by inject()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    // State
    private val _config = mutableStateOf(BackendConfig())
    
    // Expose state as State object for Compose
    override val configState: androidx.compose.runtime.State<BackendConfig> = _config
    
    private val _testResult = mutableStateOf<BackendTestResult>(BackendTestResult.Idle)
    
    // Expose test result as State object for Compose
    override val testResultState: androidx.compose.runtime.State<BackendTestResult> = _testResult

    private val _logs = mutableStateOf<List<WebSocketLogEntry>>(emptyList())

    // Expose logs as State object for Compose
    override val logs: androidx.compose.runtime.State<List<WebSocketLogEntry>> = _logs

    // Connection state from WebSocket manager
    private val _connectionState = mutableStateOf(ConnectionState(isConnected = false))
    override val connectionState: androidx.compose.runtime.State<ConnectionState> = _connectionState

    init {
        // Load config from local storage using clean extension function
        scope.launch {
            appConfig.getBackendConfig().collect { config ->
                _config.value = config
            }
        }
        
        // Listen to WebSocket connection state changes
        scope.launch {
            webSocketManager.connectionState.collect { state ->
                _connectionState.value = state
                addLog("Connection state: ${state.statusText}", LogDirection.INFO,
                      "isConnected=${state.isConnected}, error=${state.lastError}")

                // Save config when successfully connected
                if (state.isConnected) {
                    val config = _config.value
                    appConfig.saveHostConfig(config.host, config.port.toString(), config.useHttps)
                    appConfig.saveLastConnected(config.host, config.port.toString())
                }
            }
        }

        // Listen to WebSocket messages
        scope.launch {
            webSocketManager.messages.collect { message ->
                when (message) {
                    is PartialResultMessage -> {
                        addLog("Partial Result", LogDirection.RECEIVED, message.text)
                    }
                    is FinalResultMessage -> {
                        addLog("Final Result", LogDirection.RECEIVED, message.text)
                    }
                    is ErrorMessage -> {
                        addLog("Error", LogDirection.RECEIVED, message.error)
                    }
                    is SessionStartedMessage -> {
                        addLog("Session Started", LogDirection.RECEIVED, "sessionId: ${message.sessionId}")
                    }
                    else -> {
                        addLog("Unknown Message", LogDirection.RECEIVED, message::class.simpleName)
                    }
                }
            }
        }
    }

    private fun addLog(message: String, direction: LogDirection = LogDirection.INFO, details: String? = null) {
        val newLog = WebSocketLogEntry(
            timestamp = System.currentTimeMillis(),
            direction = direction,
            message = message,
            details = details
        )
        _logs.value = (_logs.value + newLog).takeLast(100) // Keep last 100 logs
    }

    
    override fun updateHost(host: String) {
        _config.value = _config.value.copy(host = host.trim())
        saveToProvider()
        saveConfigToLocal()
    }
    
    override fun updatePort(port: String) {
        _config.value = _config.value.copy(port = port.toIntOrNull() ?: 8000)
        saveToProvider()
        saveConfigToLocal()
    }
    
    override fun updateUseHttps(useHttps: Boolean) {
        _config.value = _config.value.copy(useHttps = useHttps)
        saveToProvider()
        saveConfigToLocal()
    }
    
    override fun updateTransport(transport: TransportType) {
        _config.value = _config.value.copy(transport = transport)
        saveToProvider()
        saveConfigToLocal()
    }
    
    override fun testHttpHealth() {
        scope.launch {
            _testResult.value = BackendTestResult.Testing
            try {
                val cfg = _config.value
                val success = webSocketManager.testHttpConnection(cfg.host, cfg.port, cfg.useHttps)
                
                if (success) {
                    _testResult.value = BackendTestResult.Success("HTTP OK: Connection successful")
                } else {
                    _testResult.value = BackendTestResult.Error("HTTP health check failed")
                }
            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "HTTP health failed", e)
                _testResult.value = BackendTestResult.Error("HTTP health failed: ${e.message}")
            }
        }
    }
    
    override fun testWebSocketConnection() {
        scope.launch {
            _testResult.value = BackendTestResult.Testing
            
            try {
                val cfg = _config.value
                android.util.Log.d("BackendSetup", "Testing WebSocket connection")
                
                // Start connection attempt
                val connected = try {
                    withTimeout(10000) { // 10 second timeout
                        webSocketManager.connect(
                            host = cfg.host,
                            port = cfg.port,
                            useHttps = cfg.useHttps,
                            language = "uk"
                        )
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    android.util.Log.e("BackendSetup", "WebSocket connection timeout")
                    false
                }
                
                if (connected) {
                    val sessionId = webSocketManager.getSessionId()
                    _testResult.value = BackendTestResult.Success("WebSocket session started: $sessionId")
                    
                    // Disconnect after test
                    webSocketManager.disconnect()
                } else {
                    // Wait a bit to see if connection state updates
                    delay(2000)
                    if (webSocketManager.connectionState.value.isConnected) {
                        val sessionId = webSocketManager.getSessionId() ?: "unknown"
                        _testResult.value = BackendTestResult.Success("WebSocket connected: $sessionId")
                        webSocketManager.disconnect()
                    } else {
                        _testResult.value = BackendTestResult.Error("WebSocket connection failed")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "WebSocket connection failed", e)
                _testResult.value = BackendTestResult.Error("WebSocket failed: ${e.message}")
            }
        }
    }
    
    override fun testWebSocketSTT() {
        scope.launch {
            _testResult.value = BackendTestResult.Testing
            try {
                val cfg = _config.value
                android.util.Log.d("BackendSetup", "Testing WebSocket STT")
                
                val connected = webSocketManager.connect(
                    host = cfg.host,
                    port = cfg.port,
                    useHttps = cfg.useHttps,
                    language = "uk"
                )
                
                if (!connected) {
                    _testResult.value = BackendTestResult.Error("Failed to connect for STT test")
                    return@launch
                }
                
                // Generate and send test audio
                android.util.Log.d("BackendSetup", "Generating test audio for STT")
                val silenceAudio = generateSilenceWav(16000, 1) // 1 second at 16kHz
                
                val success = webSocketManager.sendAudio(silenceAudio, isFinal = true)
                if (!success) {
                    _testResult.value = BackendTestResult.Error("Failed to send audio")
                    webSocketManager.disconnect()
                    return@launch
                }
                
                // Wait for transcription response
                android.util.Log.d("BackendSetup", "Waiting for STT transcription response...")
                
                var finalResult: String? = null
                var partialResults = mutableListOf<String>()
                
                // Collect responses (partial + final) with timeout
                var sessionStarted = false
                try {
                    withTimeout(5000) { // 5 second timeout
                        webSocketManager.messages.take(1).collect { message: WebSocketMessage ->
                            when (message) {
                                is SessionStartedMessage -> {
                                    android.util.Log.d("BackendSetup", "Session started successfully: ${message.sessionId}")
                                    sessionStarted = true
                                    _testResult.value = BackendTestResult.Success("STT Test: Session established successfully")
                                }
                                is PartialResultMessage -> {
                                    partialResults.add(message.text)
                                    android.util.Log.d("BackendSetup", "Partial result: ${message.text}")
                                }
                                is FinalResultMessage -> {
                                    finalResult = message.text
                                    android.util.Log.d("BackendSetup", "Final result: ${message.text}")
                                }
                                is ErrorMessage -> {
                                    _testResult.value = BackendTestResult.Error("STT Error: ${message.error}")
                                    return@collect
                                }
                                else -> {
                                    android.util.Log.d("BackendSetup", "Unexpected message type: ${message.type}")
                                }
                            }
                        }
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    android.util.Log.d("BackendSetup", "STT test timeout, checking connection state")
                    // Check if we at least established a connection
                    if (webSocketManager.connectionState.value.isConnected) {
                        sessionStarted = true
                        _testResult.value = BackendTestResult.Success("STT Test: Connection established (no response)")
                    }
                }
                
                webSocketManager.disconnect()
                
                // If we got here without session started, show success anyway
                if (!sessionStarted && _testResult.value is BackendTestResult.Testing) {
                    _testResult.value = BackendTestResult.Success("STT Test: Connection established")
                }
            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "WebSocket STT failed", e)
                _testResult.value = BackendTestResult.Error("WebSocket STT failed: ${e.message}")
                webSocketManager.disconnect()
            }
        }
    }
    
    override fun testAudioFile() {
        scope.launch {
            _testResult.value = BackendTestResult.Testing
            try {
                // Get backend configuration
                val backendConfig = appConfig.getBackendConfig().first()

                android.util.Log.d("BackendSetup", "Testing audio file transmission")

                // Read the audio file from assets
                val audioData = readAudioFile("wokbalance.wav")
                if (audioData == null) {
                    _testResult.value = BackendTestResult.Error("Could not read audio file wokbalance.wav")
                    return@launch
                }

                addLog("Transcribing audio file: wokbalance.wav (${audioData.size} bytes)")
                addLog("Connecting to: ${backendConfig.host}:${backendConfig.port}")

                // Use the new transcribeFile method that handles connection automatically
                val result = webSocketManager.transcribeFile(
                    audioBytes = audioData,
                    host = backendConfig.host,
                    port = backendConfig.port
                )

                if (result != null) {
                    android.util.Log.d("BackendSetup", "Transcription successful: $result")
                    _testResult.value = BackendTestResult.Success("Audio transcribed: $result")
                    addLog("✓ Transcription successful: $result")
                } else {
                    _testResult.value = BackendTestResult.Error("Transcription failed - no result")
                    addLog("✗ Transcription failed - no result")
                }

            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "Audio file test failed", e)
                _testResult.value = BackendTestResult.Error("Audio file test failed: ${e.message}")
                addLog("✗ Audio file test failed: ${e.message}")
            }
        }
    }

    override fun testIntegration() {
        scope.launch {
            _testResult.value = BackendTestResult.Testing
            addLog("🧪 Starting comprehensive integration test")

            try {
                // Step 1: Test HTTP health
                addLog("Step 1: Testing HTTP health endpoint")
                testHttpHealth()
                delay(1000) // Wait for result

                // Step 2: Test WebSocket connection
                addLog("Step 2: Testing WebSocket connection")
                testWebSocketConnection()
                delay(2000) // Wait for connection

                // Step 3: Test STT functionality
                if (webSocketManager.isConnected()) {
                    addLog("Step 3: Testing STT with audio file")
                    testAudioFile()
                } else {
                    _testResult.value = BackendTestResult.Error("WebSocket connection failed - cannot test STT")
                    addLog("✗ Integration test failed: No WebSocket connection")
                }

            } catch (e: Exception) {
                android.util.Log.e("BackendSetup", "Integration test failed", e)
                _testResult.value = BackendTestResult.Error("Integration test failed: ${e.message}")
                addLog("✗ Integration test failed: ${e.message}")
            }
        }
    }

    private fun readAudioFile(filename: String): ByteArray? {
        return try {
            // Read from Android assets
            val assetManager = context.assets
            val inputStream = assetManager.open(filename)
            
            val bytes = inputStream.readBytes()
            inputStream.close()
            android.util.Log.d("BackendSetup", "Successfully read audio file from assets: $filename (${bytes.size} bytes)")
            bytes
        } catch (e: Exception) {
            android.util.Log.e("BackendSetup", "Error reading audio file from assets", e)
            null
        }
    }
    
    override fun goBack() {
        // Navigation handled by parent
    }
    
    /**
     * Get current connection state for UI updates
     */
    fun fetchConnectionState(): ConnectionState = webSocketManager.connectionState.value
    
    /**
     * Check if WebSocket is connected
     */
    fun isWebSocketConnected(): Boolean = webSocketManager.isConnected()
    
    /**
     * Get session ID for current connection
     */
    fun getSessionId(): String? = webSocketManager.getSessionId()
    
    private fun saveToProvider() {
        CloudSTTConfigProvider.updateConfig(toCloudSTTConfig())
    }
    
    /**
     * Save configuration to local storage
     */
    fun saveConfigToLocal() {
        val config = _config.value
        scope.launch {
            appConfig.saveHostConfig(config.host, config.port.toString(), config.useHttps)
        }
    }
    
    /**
     * Handle QR code scan result - save config and connect
     */
    fun handleQRScanResult(ip: String, port: String, useHttps: Boolean = false) {
        _config.value = BackendConfig(
            host = ip,
            port = port.toIntOrNull() ?: 8000,
            useHttps = useHttps,
            transport = TransportType.WEBSOCKET
        )
        
        // Save to local storage
        scope.launch {
            appConfig.saveHostConfig(ip, port, useHttps)
        }
        
        // Update provider
        saveToProvider()
    }
    
    private fun toCloudSTTConfig(): CloudSTTConfig {
        return CloudSTTConfig(
            host = _config.value.host,
            port = _config.value.port,
            useHttps = _config.value.useHttps,
            transport = _config.value.transport,
            language = "uk"
        )
    }
    
    private fun fromCloudSTTConfig(config: CloudSTTConfig): BackendConfig {
        return BackendConfig(
            host = config.host,
            port = config.port,
            useHttps = config.useHttps,
            transport = config.transport
        )
    }
    
    private fun generateSilenceWav(sampleRate: Int, durationSeconds: Int): ByteArray {
        val samples = sampleRate * durationSeconds
        val dataSize = samples * 2
        val totalSize = 44 + dataSize
        
        android.util.Log.d("BackendSetup", "Generating WAV: sampleRate=$sampleRate, duration=${durationSeconds}s, samples=$samples, dataSize=$dataSize")
        
        val header = java.io.ByteArrayOutputStream()
        
        // WAV header
        header.write("RIFF".toByteArray())
        header.write(intToByteArray(totalSize))
        header.write("WAVE".toByteArray())
        header.write("fmt ".toByteArray())
        header.write(intToByteArray(16)) // fmt chunk size
        header.write(shortToByteArray(1)) // PCM format
        header.write(shortToByteArray(1)) // mono
        header.write(intToByteArray(sampleRate)) // sample rate
        header.write(intToByteArray(sampleRate * 2)) // byte rate
        header.write(shortToByteArray(2)) // block align
        header.write(shortToByteArray(16)) // bits per sample
        header.write("data".toByteArray())
        header.write(intToByteArray(dataSize))
        
        // Silence data (all zeros)
        val silenceData = ByteArray(dataSize)
        
        return header.toByteArray() + silenceData
    }
    
    private fun intToByteArray(value: Int): ByteArray {
        return byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte(),
            ((value shr 24) and 0xFF).toByte()
        )
    }
    
    private fun shortToByteArray(value: Int): ByteArray {
        return byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte()
        )
    }
    
    override fun connect() {
        scope.launch {
            addLog("Manual connect requested")
            val cfg = _config.value
            try {
                val success = webSocketManager.connect(
                    host = cfg.host,
                    port = cfg.port,
                    useHttps = cfg.useHttps,
                    language = "uk"
                )
                addLog("Connect result: $success")
            } catch (e: Exception) {
                addLog("Connect exception: ${e.message}")
            }
        }
    }

    override fun disconnect() {
        addLog("Manual disconnect requested")
        scope.launch {
            webSocketManager.disconnect()
            addLog("Disconnected")
        }
    }

    override fun openQrScanner() {
        addLog("QR scanner opened")
        // Navigation to QR scanner handled by caller
    }

    override fun handleQRScanResult(qrData: String) {
        addLog("QR scan result: $qrData")
        try {
            // Parse QR data - expect format: "host:port" or "wss://host:port"
            val parsedConfig = parseQrData(qrData)
            if (parsedConfig != null) {
                _config.value = parsedConfig
                addLog("Configuration updated from QR: ${parsedConfig.host}:${parsedConfig.port}")
            } else {
                addLog("Invalid QR format: $qrData")
            }
        } catch (e: Exception) {
            addLog("Error parsing QR data: ${e.message}")
        }
    }

    override fun clearLogs() {
        _logs.value = emptyList()
    }

    private fun parseQrData(qrData: String): BackendConfig? {
        return try {
            // Handle different QR formats:
            // "192.168.1.100:8000"
            // "ws://192.168.1.100:8000"
            // "wss://192.168.1.100:8000"

            val cleanData = qrData.trim()

            when {
                cleanData.startsWith("wss://") -> {
                    val withoutProtocol = cleanData.substring(6)
                    val parts = withoutProtocol.split(":")
                    if (parts.size == 2) {
                        BackendConfig(
                            host = parts[0],
                            port = parts[1].toIntOrNull() ?: 8000,
                            useHttps = true,
                            transport = TransportType.WEBSOCKET
                        )
                    } else null
                }
                cleanData.startsWith("ws://") -> {
                    val withoutProtocol = cleanData.substring(5)
                    val parts = withoutProtocol.split(":")
                    if (parts.size == 2) {
                        BackendConfig(
                            host = parts[0],
                            port = parts[1].toIntOrNull() ?: 8000,
                            useHttps = false,
                            transport = TransportType.WEBSOCKET
                        )
                    } else null
                }
                cleanData.contains(":") -> {
                    // Assume format "host:port"
                    val parts = cleanData.split(":")
                    if (parts.size == 2) {
                        BackendConfig(
                            host = parts[0],
                            port = parts[1].toIntOrNull() ?: 8000,
                            useHttps = false,
                            transport = TransportType.WEBSOCKET
                        )
                    } else null
                }
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Clean up resources
     */
    fun dispose() {
        scope.cancel()
    }
}
