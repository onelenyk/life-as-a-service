package dev.onelenyk.laas.audio.websocket.messages

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import android.util.Log
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// ============================================================================
// CORE MESSAGE TYPES
// ============================================================================

@Serializable
sealed interface WebSocketMessage {
    @SerialName("type")
    val type: String
    @SerialName("session_id")
    val sessionId: String?
}

// ============================================================================
// CLIENT → SERVER MESSAGES
// ============================================================================

// StartSession is sent as direct JSON, not wrapped in "type" field
@Serializable
data class StartSessionMessage(
    val language: String,
    @SerialName("session_id")
    val sessionId: String? = null
) {
    // StartSession is not a WebSocketMessage - it's sent as direct JSON
    // without any "type" field
}

// EndSession is sent as binary message (all-zeros UUID), not JSON

// AudioData is now sent as binary frames, not JSON messages

// ============================================================================
// SERVER → CLIENT MESSAGES
// ============================================================================

@Serializable
data class SessionStartedMessage(
    override val type: String = "session_started",
    @SerialName("session_id")
    override val sessionId: String
) : WebSocketMessage

@Serializable
data class PartialResultMessage(
    override val type: String = "partial_result",
    @SerialName("session_id")
    override val sessionId: String,
    val text: String,
    @SerialName("audio_id")
    val audioId: String? = null,
    val confidence: Float? = null
) : WebSocketMessage

@Serializable
data class FinalResultMessage(
    override val type: String = "final_result",
    @SerialName("session_id")
    override val sessionId: String,
    val text: String,
    @SerialName("audio_id")
    val audioId: String? = null,
    val segments: List<STTSegment>? = null,
    val language: String? = null,
    val languageProbability: Float? = null
) : WebSocketMessage

@Serializable
data class ErrorMessage(
    override val type: String = "error",
    @SerialName("session_id")
    override val sessionId: String,
    @SerialName("audio_id")
    val audioId: String? = null,
    val error: String
) : WebSocketMessage

// SessionFinished is not sent by our backend - connection closes instead

// ============================================================================
// SUPPORTING MODELS
// ============================================================================

@Serializable
data class SessionConfig(
    val language: String = "uk",
    val model: String = "base",
    val sampleRate: Int = 16000,
    val channels: Int = 1
)

@Serializable
data class STTSegment(
    val id: Int,
    val start: Float,
    val end: Float, 
    val text: String
)

@Serializable
data class ConnectionState(
    val isConnected: Boolean,
    val isConnecting: Boolean = false,
    val sessionId: String? = null,
    val lastError: String? = null,
    val isTranscribing: Boolean = false,
    val url: String? = null
) {
    val isDisconnected: Boolean get() = !isConnected && !isConnecting
    val statusText: String
        get() = when {
            isConnecting -> "Connecting..."
            isConnected -> "Connected"
            lastError != null -> "Error: $lastError"
            else -> "Disconnected"
        }
}

// ============================================================================
// MESSAGE PARSER
// ============================================================================

class WebSocketMessageParser {
    private val json = Json { 
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    
    fun parseMessage(text: String): WebSocketMessage {
        return try {
            val jsonObject = json.parseToJsonElement(text).jsonObject
            val type = jsonObject["type"]?.jsonPrimitive?.content
                ?: throw IllegalArgumentException("Missing type")
            
            when (type) {
                "session_started" -> json.decodeFromString<SessionStartedMessage>(text)
                "partial_result" -> json.decodeFromString<PartialResultMessage>(text)
                "final_result" -> json.decodeFromString<FinalResultMessage>(text)
                "error" -> json.decodeFromString<ErrorMessage>(text)
                else -> throw IllegalArgumentException("Unknown message type: $type")
            }
        } catch (e: Exception) {
            Log.e("WebSocketParser", "Failed to parse message: $text", e)
            throw IllegalArgumentException("Failed to parse WebSocket message", e)
        }
    }
    
    fun serializeMessage(message: Any): String {
        return try {
            when (message) {
                is StartSessionMessage -> {
                    // StartSession is sent as direct JSON without "type" wrapper
                    json.encodeToString(message)
                }
                is SessionStartedMessage -> json.encodeToString(message)
                is PartialResultMessage -> json.encodeToString(message)
                is FinalResultMessage -> json.encodeToString(message)
                is ErrorMessage -> json.encodeToString(message)
                else -> throw IllegalArgumentException("Unknown message type: ${message::class.simpleName}")
            }
        } catch (e: Exception) {
            Log.e("WebSocketParser", "Failed to serialize message: $message", e)
            throw IllegalArgumentException("Failed to serialize WebSocket message", e)
        }
    }
}

// ============================================================================
// MESSAGE HANDLER INTERFACE
// ============================================================================

interface WebSocketMessageHandler {
    suspend fun onMessage(message: WebSocketMessage)
    suspend fun onConnectionStateChange(state: ConnectionState)
}

// ============================================================================
// EXTENSIONS FOR EASY USAGE
// ============================================================================

fun WebSocketMessage.isClientMessage(): Boolean {
    return when (this) {
        is StartSessionMessage -> true
        else -> false
    }
}

fun WebSocketMessage.isServerMessage(): Boolean {
    return when (this) {
        is SessionStartedMessage,
        is PartialResultMessage,
        is FinalResultMessage,
        is ErrorMessage -> true
        else -> false
    }
}

// ============================================================================
// FACTORY METHODS
// ============================================================================

object WebSocketMessageFactory {
    fun createStartSession(language: String, sessionId: String? = null) =
        StartSessionMessage(language = language, sessionId = sessionId)
}
