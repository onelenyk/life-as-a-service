package dev.onelenyk.laas.navigation

import androidx.compose.runtime.*
import dev.onelenyk.laas.ui.screens.*
import io.ktor.client.HttpClient
import android.content.Context

// Connection status for backend testing
enum class ConnectionStatus { Disconnected, Connected, Error }

// Backend configuration
data class BackendConfig(
    val host: String = "0.0.0.0",
    val port: Int = 8000,
    val useHttps: Boolean = false,
    val transport: String = "HTTP"
)

// Session state
enum class SessionState { None, Starting, Active, Finishing }

// Consolidated state model
data class BackendSetupState(
    val connectionStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val sessionState: SessionState = SessionState.None,
    val logs: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val host: String = "0.0.0.0",
    val port: String = "8000",
    val currentSessionId: String? = null,
    val isConfigValid: Boolean = false,
    val canTestHealth: Boolean = false,
    val canStartSession: Boolean = false,
    val canFinishSession: Boolean = false,
    val canEnqueueSTTJob: Boolean = false,
    val canGetSTTResult: Boolean = false,
    val currentSttJobId: String? = null,
    val isRecording: Boolean = false,
    val canRecordAudio: Boolean = false,
    val recordedAudioBytes: ByteArray? = null,
    val isPlayingAudio: Boolean = false,
    val canPlayAudio: Boolean = false,
    val baseUrl: String = "http://0.0.0.0:8000"
)

@Stable
interface BackendSetupComponent {
    // Consolidated state
    val state: androidx.compose.runtime.State<BackendSetupState>

    // Actions
    fun updateHost(host: String)
    fun updatePort(port: String)

    fun testHealth()
    fun startSession()
    fun finishSession()
    fun startAudioRecording()
    fun stopAudioRecording()
    fun enqueueSTTJob()
    fun enqueueRecordedAudio()
    fun playRecordedAudio()
    fun getSTTResult()
    fun clearLogs()

    // QR handling
    fun handleQRScanResult(qrData: String)

    // Navigation
    fun goBack()
}

object BackendSetupComponentFactory {
    fun create(httpClient: HttpClient, context: Context): BackendSetupComponent {
        return DefaultBackendSetupComponent(httpClient, context)
    }
}
