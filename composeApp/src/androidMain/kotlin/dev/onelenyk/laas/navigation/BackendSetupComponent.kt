package dev.onelenyk.laas.navigation

import androidx.compose.runtime.*
import dev.onelenyk.laas.ui.screens.*
import dev.onelenyk.laas.audio.reco.*
import dev.onelenyk.laas.audio.websocket.messages.ConnectionState
import io.ktor.client.HttpClient
import android.content.Context

/**
 * Component interface for Backend Setup screen
 * Provides state and actions for backend configuration and testing
 */
data class BackendConfig(
    val host: String = "0.0.0.0",
    val port: Int = 8000,
    val useHttps: Boolean = false,
    val transport: TransportType = TransportType.WEBSOCKET
)

sealed class BackendTestResult {
    object Idle : BackendTestResult()
    object Testing : BackendTestResult()
    data class Success(val message: String) : BackendTestResult()
    data class Error(val message: String) : BackendTestResult()
}

data class WebSocketLogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val direction: LogDirection,
    val message: String,
    val details: String? = null
)

enum class LogDirection {
    SENT, RECEIVED, INFO, ERROR
}

@Stable
interface BackendSetupComponent {
    val configState: androidx.compose.runtime.State<BackendConfig>
    val testResultState: androidx.compose.runtime.State<BackendTestResult>
    val connectionState: androidx.compose.runtime.State<ConnectionState>
    val logs: androidx.compose.runtime.State<List<WebSocketLogEntry>>

    fun updateHost(host: String)
    fun updatePort(port: String)
    fun updateUseHttps(useHttps: Boolean)
    fun updateTransport(transport: TransportType)

    fun connect()
    fun disconnect()
    fun testHttpHealth()
    fun testWebSocketConnection()
    fun testWebSocketSTT()
    fun testAudioFile()
    fun testIntegration()

    fun openQrScanner()
    fun handleQRScanResult(qrData: String)
    fun clearLogs()

    fun goBack()
}

/**
 * Factory for creating BackendSetupComponent
 */
object BackendSetupComponentFactory {
    fun create(httpClient: HttpClient, context: Context): BackendSetupComponent {
        return DefaultBackendSetupComponent(httpClient, context)
    }
}
