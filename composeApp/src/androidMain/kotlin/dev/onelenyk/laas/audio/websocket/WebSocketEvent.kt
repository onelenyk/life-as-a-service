package dev.onelenyk.laas.audio.websocket

sealed interface WebSocketEvent {
    data object Connected : WebSocketEvent
    data class Message(val text: String) : WebSocketEvent
    data class Error(val error: Throwable) : WebSocketEvent
    data class Closed(val reason: String) : WebSocketEvent
}
