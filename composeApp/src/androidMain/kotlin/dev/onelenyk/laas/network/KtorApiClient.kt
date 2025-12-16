package dev.onelenyk.laas.network

import android.util.Log
import dev.onelenyk.laas.network.config.BackendApiConfig
import dev.onelenyk.laas.network.models.*
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.logging.*
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.util.logging.*
import io.github.aakira.napier.Napier
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import kotlin.time.Duration.Companion.seconds

class KtorApiClient(
    private val config: BackendApiConfig,
    private val httpClient: HttpClient = createDefaultHttpClient(config)
) : ApiClient, KoinComponent {

    private val json = Json { ignoreUnknownKeys = true }
    private val tag = "KtorApiClient"

    companion object {
        fun createDefaultHttpClient(config: BackendApiConfig): HttpClient {
            return HttpClient(OkHttp) {
                install(HttpTimeout) {
                    connectTimeoutMillis = config.connectTimeoutMs
                    requestTimeoutMillis = config.requestTimeoutMs
                    socketTimeoutMillis = config.socketTimeoutMs
                }

                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                        encodeDefaults = true
                    })
                }

                install(Logging) {
                    logger = object : io.ktor.client.plugins.logging.Logger {
                        override fun log(message: String) {
                            Napier.v("HTTP Client", null, message)
                        }
                    }
                    level = LogLevel.HEADERS
                }

                install(HttpRequestRetry) {
                    maxRetries = 3
                    retryIf { request, response ->
                        response.status.value in 500..599
                    }
                    delayMillis { retry ->
                        retry * 1000L // exponential backoff
                    }
                }
            }
        }
    }

    override suspend fun getHealth(baseUrl: String): Result<HealthResponse> = runCatching {
        val response = httpClient.get("$baseUrl/health")
        response.body<HealthResponse>()
    }

    override suspend fun startSession(baseUrl: String): Result<SessionStartResponse> = runCatching {
        val response = httpClient.post("$baseUrl/sessions/start")
        response.body<SessionStartResponse>()
    }

    override suspend fun finishSession(sessionId: String, baseUrl: String): Result<SessionFinishResponse> = runCatching {
        val response = httpClient.post("$baseUrl/sessions/$sessionId/finish")
        response.body<SessionFinishResponse>()
    }

    override suspend fun getSession(sessionId: String, baseUrl: String): Result<SessionResponse> = runCatching {
        val response = httpClient.get("$baseUrl/sessions/$sessionId")
        response.body<SessionResponse>()
    }

    override suspend fun pingSession(sessionId: String, baseUrl: String): Result<Map<String, Any>> = runCatching {
        val response = httpClient.post("$baseUrl/sessions/$sessionId/ping")
        response.body<Map<String, Any>>()
    }

    override suspend fun enqueueSTTJob(
        audioBytes: ByteArray,
        sessionId: String,
        baseUrl: String,
        language: String,
        segmentId: String,
        startMs: Long
    ): Result<STTJobEnqueueResponse> = runCatching {
        val response = httpClient.post("$baseUrl/stt/jobs") {
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("audio", audioBytes, Headers.build {
                            append(HttpHeaders.ContentType, ContentType.parse("audio/wav").toString())
                            append(
                                HttpHeaders.ContentDisposition,
                                "form-data; name=\"audio\"; filename=\"audio.wav\""
                            )
                        })
                        append("language", language)
                        append("segment_id", segmentId)
                        append("session_id", sessionId)
                        append("start_ms", startMs.toString())
                    }
                )
            )
        }
        response.body<STTJobEnqueueResponse>()
    }

    override suspend fun getSTTJobStatus(jobId: String, baseUrl: String): Result<STTJobStatusResponse> = runCatching {
        val response = httpClient.get("$baseUrl/stt/jobs/$jobId")
        response.body<STTJobStatusResponse>()
    }

    override suspend fun waitForSTTJob(jobId: String, baseUrl: String, timeoutSeconds: Int): Result<STTJobStatusResponse> = runCatching {
        val response = withTimeoutOrNull(timeoutSeconds.seconds) {
            httpClient.get("$baseUrl/stt/jobs/$jobId/wait") {
                parameter("timeout_s", timeoutSeconds)
            }
        } ?: throw Exception("Request timed out after $timeoutSeconds seconds")

        response.body<STTJobStatusResponse>()
    }
}
