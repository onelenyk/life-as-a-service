package dev.onelenyk.laas.data.repository

import dev.onelenyk.laas.network.ApiClient
import dev.onelenyk.laas.network.models.*
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class BackendRepository : KoinComponent {

    private val apiClient: ApiClient by inject()
    private var configuredBaseUrl: String = "http://0.0.0.0:8000"

    fun setupConfig(baseUrl: String) {
        configuredBaseUrl = baseUrl
    }

    suspend fun getHealth() = apiClient.getHealth(configuredBaseUrl)

    suspend fun startSession() = apiClient.startSession(configuredBaseUrl)

    suspend fun finishSession(sessionId: String) = apiClient.finishSession(sessionId, configuredBaseUrl)

    suspend fun getSession(sessionId: String) = apiClient.getSession(sessionId, configuredBaseUrl)

    suspend fun pingSession(sessionId: String) = apiClient.pingSession(sessionId, configuredBaseUrl)

    suspend fun enqueueSTTJob(
        audioBytes: ByteArray,
        sessionId: String,
        language: String = "uk",
        segmentId: String = "",
        startMs: Long = 0
    ) = apiClient.enqueueSTTJob(audioBytes, sessionId, configuredBaseUrl, language, segmentId, startMs)

    suspend fun getSTTJobStatus(jobId: String) = apiClient.getSTTJobStatus(jobId, configuredBaseUrl)

    suspend fun waitForSTTJob(jobId: String, timeoutSeconds: Int = 25) = apiClient.waitForSTTJob(jobId, configuredBaseUrl, timeoutSeconds)
}
