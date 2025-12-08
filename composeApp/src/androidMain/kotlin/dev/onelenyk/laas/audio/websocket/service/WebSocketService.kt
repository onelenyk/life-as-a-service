package dev.onelenyk.laas.audio.websocket.service

import dev.onelenyk.laas.audio.websocket.state.ServiceWebSocketEvent
import kotlinx.coroutines.flow.Flow

interface WebSocketService {
    /**
     * Connect to the WebSocket URL.
     * Returns a flow of service-level WebSocket events.
     */
    fun connect(url: String): Flow<ServiceWebSocketEvent>

    /**
     * Send a text message.
     */
    suspend fun send(text: String)

    /**
     * Close the connection.
     */
    suspend fun close(reason: String = "Normal closure")

    /**
     * Check HTTP health of the endpoint.
     */
    suspend fun checkHealth(url: String): Boolean
}
