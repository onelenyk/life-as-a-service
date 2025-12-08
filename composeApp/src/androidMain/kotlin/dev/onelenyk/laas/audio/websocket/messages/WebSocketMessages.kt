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
    val sessionId: String
}

// ============================================================================
// CLIENT → SERVER MESSAGES
// ============================================================================

@Serializable
data class StartSessionMessage(
    override val type: String = "start_session",
    @SerialName("session_id")
    override val sessionId: String,
    val config: SessionConfig
) : WebSocketMessage

@Serializable
data class AudioDataMessage(
    override val type: String = "audio_data", 
    @SerialName("session_id")
    override val sessionId: String,
    val audio: String, // Base64 encoded audio
    val sequence: Int,
    val isFinal: Boolean = false
) : WebSocketMessage

@Serializable
data class EndSessionMessage(
    override val type: String = "end_session",
    @SerialName("session_id")
    override val sessionId: String
) : WebSocketMessage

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
    val error: String
) : WebSocketMessage

@Serializable
data class SessionFinishedMessage(
    override val type: String = "session_finished",
    @SerialName("session_id")
    override val sessionId: String
) : WebSocketMessage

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
                "start_session" -> json.decodeFromString<StartSessionMessage>(text)
                "audio_data" -> json.decodeFromString<AudioDataMessage>(text)
                "end_session" -> json.decodeFromString<EndSessionMessage>(text)
                "session_started" -> json.decodeFromString<SessionStartedMessage>(text)
                "partial_result" -> json.decodeFromString<PartialResultMessage>(text)
                "final_result" -> json.decodeFromString<FinalResultMessage>(text)
                "error" -> json.decodeFromString<ErrorMessage>(text)
                "session_finished" -> json.decodeFromString<SessionFinishedMessage>(text)
                else -> throw IllegalArgumentException("Unknown type: $type")
            }
        } catch (e: Exception) {
            Log.e("WebSocketParser", "Failed to parse message: $text", e)
            throw IllegalArgumentException("Failed to parse WebSocket message", e)
        }
    }
    
    fun serializeMessage(message: WebSocketMessage): String {
        return try {
            when (message) {
                is StartSessionMessage -> json.encodeToString(message)
                is AudioDataMessage -> json.encodeToString(message)
                is EndSessionMessage -> json.encodeToString(message)
                is SessionStartedMessage -> json.encodeToString(message)
                is PartialResultMessage -> json.encodeToString(message)
                is FinalResultMessage -> json.encodeToString(message)
                is ErrorMessage -> json.encodeToString(message)
                is SessionFinishedMessage -> json.encodeToString(message)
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
        is StartSessionMessage,
        is AudioDataMessage,
        is EndSessionMessage -> true
        else -> false
    }
}

fun WebSocketMessage.isServerMessage(): Boolean {
    return when (this) {
        is SessionStartedMessage,
        is PartialResultMessage,
        is FinalResultMessage,
        is ErrorMessage,
        is SessionFinishedMessage -> true
        else -> false
    }
}

// ============================================================================
// FACTORY METHODS
// ============================================================================

object WebSocketMessageFactory {
    fun createStartSession(sessionId: String, config: SessionConfig) = 
        StartSessionMessage(sessionId = sessionId, config = config)
    
    fun createAudioData(sessionId: String, audio: String, sequence: Int, isFinal: Boolean = false) = 
        AudioDataMessage(sessionId = sessionId, audio = audio, sequence = sequence, isFinal = isFinal)
    
    fun createEndSession(sessionId: String) = 
        EndSessionMessage(sessionId = sessionId)
}
