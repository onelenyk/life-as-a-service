package dev.onelenyk.laas.audio.websocket.service

import android.util.Log
import dev.onelenyk.laas.audio.websocket.state.ServiceWebSocketEvent
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.http.isSuccess
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readReason
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive

class KtorWebSocketService(
    private val client: HttpClient
) : WebSocketService {
    private val tag = "KtorWebSocketService"
    private var session: DefaultWebSocketSession? = null

    override fun connect(url: String): Flow<ServiceWebSocketEvent> = callbackFlow {
        try {
            Log.d(tag, "Connecting to $url")
            client.webSocket(url) {
                session = this
                trySend(ServiceWebSocketEvent.Connected)
                
                try {
                    for (frame in incoming) {
                        when (frame) {
                            is Frame.Text -> {
                                val text = frame.readText()
                                trySend(ServiceWebSocketEvent.Message(text))
                            }
                            is Frame.Binary -> {
                                val data = frame.data
                                trySend(ServiceWebSocketEvent.BinaryMessage(data))
                            }
                            is Frame.Close -> {
                                val reason = frame.readReason()?.message ?: "Unknown"
                                trySend(ServiceWebSocketEvent.Closed(reason))
                                close()
                            }
                            else -> {
                                Log.v(tag, "Ignored frame: ${frame.frameType}")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(tag, "Error in WebSocket session", e)
                    trySend(ServiceWebSocketEvent.Error(e))
                }
            }
            Log.d(tag, "WebSocket session ended")
            trySend(ServiceWebSocketEvent.Closed("Session ended"))
        } catch (e: Exception) {
            Log.e(tag, "Connection failed", e)
            trySend(ServiceWebSocketEvent.Error(e))
        } finally {
            session = null
            awaitClose {
                Log.d(tag, "Flow closed")
            }
        }
    }

    override suspend fun send(text: String) {
        val currentSession = session
        if (currentSession != null && currentSession.isActive) {
            currentSession.send(Frame.Text(text))
        } else {
            throw IllegalStateException("WebSocket is not connected")
        }
    }

    /**
     * Send binary data
     */
    suspend fun sendBinary(data: ByteArray) {
        val currentSession = session
        if (currentSession != null && currentSession.isActive) {
            currentSession.send(Frame.Binary(true, data))
        } else {
            throw IllegalStateException("WebSocket is not connected")
        }
    }

    override suspend fun close(reason: String) {
        session?.close(CloseReason(CloseReason.Codes.NORMAL, reason))
        session = null
    }

    override suspend fun checkHealth(url: String): Boolean {
        return try {
            val response = client.get("$url/health")
            response.status.isSuccess()
        } catch (e: Exception) {
            Log.e(tag, "Health check failed", e)
            false
        }
    }
}
