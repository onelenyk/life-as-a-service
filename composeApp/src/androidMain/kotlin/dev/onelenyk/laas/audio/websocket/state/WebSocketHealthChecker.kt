package dev.onelenyk.laas.audio.websocket.state

import kotlinx.coroutines.*
import android.util.Log
import dev.onelenyk.laas.audio.websocket.state.WebSocketStateManager
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.http.*

/**
 * Handles WebSocket health checks and ping/pong mechanism
 */
class WebSocketHealthChecker(
    private val httpClient: HttpClient,
    private val stateManager: WebSocketStateManager,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {
    private val tag = "WebSocketHealthChecker"
    
    private var pingJob: Job? = null
    private var healthCheckJob: Job? = null
    
    companion object {
        private const val PING_INTERVAL_MS = 30_000L // 30 seconds
        private const val PING_TIMEOUT_MS = 10_000L // 10 seconds
        private const val HEALTH_CHECK_INTERVAL_MS = 60_000L // 1 minute
    }
    
    /**
     * Start monitoring WebSocket connection health
     */
    fun startMonitoring() {
        startPingPong()
        startHealthChecks()
    }
    
    /**
     * Stop all monitoring
     */
    fun stopMonitoring() {
        pingJob?.cancel()
        healthCheckJob?.cancel()
        pingJob = null
        healthCheckJob = null
    }
    
    /**
     * Start ping/pong mechanism
     */
    private fun startPingPong() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive) {
                delay(PING_INTERVAL_MS)
                
                // Only send ping if connected
                if (stateManager.getCurrentState().isConnected) {
                    sendPing()
                }
            }
        }
    }
    
    /**
     * Send a ping message
     */
    private fun sendPing() {
        val timestamp = System.currentTimeMillis()
        stateManager.emit(WebSocketEvent.PingSent(timestamp))
        
        // Wait for pong response
        scope.launch {
            delay(PING_TIMEOUT_MS)
            
            val currentState = stateManager.getCurrentState()
            if (currentState.pingPongStatus == PingPongStatus.PING_SENT) {
                // No pong received within timeout
                stateManager.emit(WebSocketEvent.PingTimeout)
                Log.w(tag, "Ping timeout - connection may be lost")
            }
        }
    }
    
    /**
     * Handle ping sent event
     */
    fun handlePingSent() {
        val timestamp = System.currentTimeMillis()
        stateManager.emit(WebSocketEvent.PingSent(timestamp))
        
        // Wait for pong response
        scope.launch {
            delay(PING_TIMEOUT_MS)
            
            val currentState = stateManager.getCurrentState()
            if (currentState.pingPongStatus == PingPongStatus.PING_SENT) {
                // No pong received within timeout
                stateManager.emit(WebSocketEvent.PingTimeout)
                Log.w(tag, "Ping timeout - connection may be lost")
            }
        }
    }
    
    /**
     * Handle pong response
     */
    fun handlePong(timestamp: Long) {
        stateManager.emit(WebSocketEvent.PongReceived(timestamp))
        Log.d(tag, "Pong received for ping at $timestamp")
    }
    
    /**
     * Start periodic health checks
     */
    private fun startHealthChecks() {
        healthCheckJob?.cancel()
        healthCheckJob = scope.launch {
            while (isActive) {
                delay(HEALTH_CHECK_INTERVAL_MS)
                
                // Only check health if connected
                if (stateManager.getCurrentState().isConnected) {
                    performHealthCheck()
                }
            }
        }
    }
    
    /**
     * Perform a health check via HTTP endpoint
     */
    private fun performHealthCheck() {
        scope.launch {
            try {
                stateManager.emit(WebSocketEvent.HealthCheckRequested)
                
                // Get the current WebSocket URL to derive health endpoint
                val currentState = stateManager.getCurrentState()
                val wsUrl = currentState.connectionState.url ?: return@launch
                
                // Convert ws:// to http:// for health check
                val httpUrl = wsUrl.replace("ws://", "http://").replace("wss://", "https://")
                    .replace("/ws/stt", "/health")
                
                Log.d(tag, "Performing health check at: $httpUrl")
                
                val response = httpClient.get(httpUrl)
                val isHealthy = response.status.isSuccess()
                
                stateManager.emit(WebSocketEvent.HealthCheckCompleted(isHealthy))
                Log.d(tag, "Health check completed: ${if (isHealthy) "HEALTHY" else "UNHEALTHY"}")
                
            } catch (e: Exception) {
                Log.e(tag, "Health check failed", e)
                stateManager.emit(WebSocketEvent.HealthCheckCompleted(false))
                stateManager.emit(WebSocketEvent.ErrorOccurred("Health check failed: ${e.message}"))
            }
        }
    }
    
    /**
     * Perform an immediate health check
     */
    suspend fun checkHealthNow(): Boolean {
        return try {
            stateManager.emit(WebSocketEvent.HealthCheckRequested)
            
            val currentState = stateManager.getCurrentState()
            val wsUrl = currentState.connectionState.url ?: return false
            
            val httpUrl = wsUrl.replace("ws://", "http://").replace("wss://", "https://")
                .replace("/ws/stt", "/health")
            
            val response = httpClient.get(httpUrl)
            val isHealthy = response.status.isSuccess()
            
            stateManager.emit(WebSocketEvent.HealthCheckCompleted(isHealthy))
            isHealthy
            
        } catch (e: Exception) {
            Log.e(tag, "Immediate health check failed", e)
            stateManager.emit(WebSocketEvent.HealthCheckCompleted(false))
            false
        }
    }
    
    /**
     * Cleanup resources
     */
    fun cleanup() {
        stopMonitoring()
        scope.cancel()
    }
}
