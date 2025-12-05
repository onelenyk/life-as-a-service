package dev.onelenyk.laas.navigation

import androidx.compose.runtime.*
import dev.onelenyk.laas.ui.screens.*
import dev.onelenyk.laas.audio.reco.*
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

@Stable
interface BackendSetupComponent {
    val configState: androidx.compose.runtime.State<BackendConfig>
    val testResultState: androidx.compose.runtime.State<BackendTestResult>
    
    fun updateHost(host: String)
    fun updatePort(port: String)
    fun updateUseHttps(useHttps: Boolean)
    fun updateTransport(transport: TransportType)
    
    fun testHttpHealth()
    fun testWebSocketConnection()
    fun testWebSocketSTT()
    fun testAudioFile()
    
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
