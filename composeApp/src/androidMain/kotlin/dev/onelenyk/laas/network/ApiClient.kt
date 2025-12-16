package dev.onelenyk.laas.network

import dev.onelenyk.laas.network.models.*
import kotlin.Result

interface ApiClient {
    suspend fun getHealth(baseUrl: String): Result<HealthResponse>

    suspend fun startSession(baseUrl: String): Result<SessionStartResponse>

    suspend fun finishSession(sessionId: String, baseUrl: String): Result<SessionFinishResponse>

    suspend fun getSession(sessionId: String, baseUrl: String): Result<SessionResponse>

    suspend fun pingSession(sessionId: String, baseUrl: String): Result<Map<String, Any>>

    suspend fun enqueueSTTJob(
        audioBytes: ByteArray,
        sessionId: String,
        baseUrl: String,
        language: String = "uk",
        segmentId: String = "",
        startMs: Long = 0
    ): Result<STTJobEnqueueResponse>

    suspend fun getSTTJobStatus(jobId: String, baseUrl: String): Result<STTJobStatusResponse>

    suspend fun waitForSTTJob(jobId: String, baseUrl: String, timeoutSeconds: Int = 25): Result<STTJobStatusResponse>
}
