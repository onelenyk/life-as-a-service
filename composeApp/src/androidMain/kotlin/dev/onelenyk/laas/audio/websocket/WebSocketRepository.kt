package dev.onelenyk.laas.audio.websocket

import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

sealed interface WebSocketRepoEvent {
    data object Connected : WebSocketRepoEvent
    data class Message(val message: WebSocketMessage) : WebSocketRepoEvent
    data class Error(val error: Throwable) : WebSocketRepoEvent
    data class Closed(val reason: String) : WebSocketRepoEvent
}

/**
 * Repository for WebSocket API operations
 * Handles data transformation (parsing/serialization)
 */
class WebSocketRepository(
    private val service: WebSocketService
) {
    private val tag = "WebSocketRepository"
    private val messageParser = WebSocketMessageParser()

    /**
     * Connect to WebSocket and return flow of parsed events
     */
    fun connect(url: String): Flow<WebSocketRepoEvent> {
        return service.connect(url).map { event ->
            when (event) {
                is WebSocketEvent.Connected -> WebSocketRepoEvent.Connected
                is WebSocketEvent.Message -> {
                    try {
                        val message = messageParser.parseMessage(event.text)
                        WebSocketRepoEvent.Message(message)
                    } catch (e: Exception) {
                        Log.e(tag, "Failed to parse message: ${event.text}", e)
                        WebSocketRepoEvent.Error(e)
                    }
                }
                is WebSocketEvent.Error -> WebSocketRepoEvent.Error(event.error)
                is WebSocketEvent.Closed -> WebSocketRepoEvent.Closed(event.reason)
            }
        }
    }

    /**
     * Send a WebSocket message (serialized)
     */
    suspend fun sendMessage(message: WebSocketMessage) {
        val json = messageParser.serializeMessage(message)
        service.send(json)
    }

    /**
     * Close the connection
     */
    suspend fun disconnect() {
        service.close()
    }

    /**
     * Check HTTP health
     */
    suspend fun checkHealth(url: String): Boolean {
        return service.checkHealth(url)
    }
}
