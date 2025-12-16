package dev.onelenyk.laas.network.models

import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    val details: Map<String, String>,
    val model_loaded: Boolean
)

@Serializable
data class SessionStartResponse(
    val session_id: String,
    val status: String
)

@Serializable
data class SessionFinishResponse(
    val session_id: String,
    val status: String
)

@Serializable
data class SessionResponse(
    val session_id: String,
    val status: String,
    val created_at: String,
    val finished_at: String? = null
)

@Serializable
data class STTJobEnqueueResponse(
    val job_id: String,
    val status: String,
    val message: String
)

@Serializable
data class STTResult(
    val text: String,
    val language: String,
    val language_probability: Float
)

@Serializable
data class STTJobStatusResponse(
    val job_id: String,
    val status: String,
    val created_at: String,
    val started_at: String? = null,
    val finished_at: String? = null,
    val error: String? = null,
    val result: STTResult? = null
)
