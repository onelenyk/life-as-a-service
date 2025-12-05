package dev.onelenyk.laas.audio.websocket

import kotlinx.coroutines.flow.Flow

interface WebSocketService {
    /**
     * Connect to the WebSocket URL.
     * Returns a flow of WebSocket events.
     */
    fun connect(url: String): Flow<WebSocketEvent>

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
