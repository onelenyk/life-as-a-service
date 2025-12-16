package dev.onelenyk.laas.audio.reco

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.post
import io.ktor.client.request.get
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.*
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import dev.onelenyk.laas.network.models.*

/**
 * Cloud STT Recognizer using HTTP transport
 * Buffers audio until stopRecognition(), then uploads to /stt/jobs and polls for result
 */
class CloudSTTRecognizer : STTRecognizer, KoinComponent {

    private val tag = "CloudSTTRecognizer"
    private val httpClient: HttpClient by inject()
    private val config: CloudSTTConfig by inject()
    
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null // Not used in HTTP, but keep for interface
    private var errorListener: ((String) -> Unit)? = null

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile
    private var isActive = false
    
    // Audio buffering for non-stream mode
    private val audioBuffer = mutableListOf<Short>()
    private var currentAudioId: String = ""
    
    override val isStreamBased: Boolean = false // HTTP is not stream-based

    override fun setResultListener(listener: (String) -> Unit) {
        this.resultListener = listener
    }

    override fun setPartialResultListener(listener: (String) -> Unit) {
        this.partialResultListener = listener
    }

    override fun setErrorListener(listener: (String) -> Unit) {
        this.errorListener = listener
    }

    override fun setModelLoadingProgressListener(listener: ((Float, String) -> Unit)?) {
        // No model loading for cloud-based STT
    }
    

    override fun startRecognition(): Boolean {
        if (isActive) {
            Log.w(tag, "Recognition already active")
            return false
        }

        Log.d(tag, "Starting recognition (HTTP-based)")
        isActive = true
        audioBuffer.clear()
        currentAudioId = java.util.UUID.randomUUID().toString()
        return true
    }


    override fun acceptWaveForm(buffer: ShortArray) {
        if (!isActive) return

        // Buffer audio for non-stream mode
        synchronized(audioBuffer) {
            audioBuffer.addAll(buffer.toList())
        }
        Log.d(tag, "Buffered ${buffer.size} samples, total: ${audioBuffer.size}")
    }

    /**
     * Set the audioId for the current recording session.
     * Call this before starting recognition to group audio chunks.
     */
    private var currentAudioUUID: java.util.UUID? = null
    
    fun setAudioId(audioId: java.util.UUID) {
        currentAudioUUID = audioId
        Log.d(tag, "Set audioId: $audioId")
    }
    
    fun clearAudioId() {
        currentAudioUUID = null
    }

    override fun stopRecognition() {
        if (!isActive) return

        Log.d(tag, "Stopping recognition, uploading audio")
        isActive = false

        scope.launch {
            try {
                val audioData = synchronized(audioBuffer) {
                    createWavBytes(audioBuffer.toShortArray())
                }
                
                if (audioData.isEmpty()) {
                    Log.w(tag, "No audio data to upload")
                    return@launch
                }

                val jobId = uploadAudio(audioData)
                if (jobId != null) {
                    val result = pollForResult(jobId)
                    if (result != null) {
                        withContext(Dispatchers.Main) {
                            resultListener?.invoke(result.text)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Error in stopRecognition", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("Upload error: ${e.message}")
                }
            }
        }
    }

    private fun createWavBytes(shortArray: ShortArray): ByteArray {
        if (shortArray.isEmpty()) return byteArrayOf()

        val sampleRate = 16000
        val channels = 1
        val bitsPerSample = 16
        val dataSize = shortArray.size * 2
        val totalSize = 44 + dataSize

        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // WAV header
        buffer.put("RIFF".toByteArray())
        buffer.putInt(totalSize - 8)
        buffer.put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray())
        buffer.putInt(16) // fmt chunk size
        buffer.putShort(1) // PCM format
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * channels * bitsPerSample / 8) // byte rate
        buffer.putShort((channels * bitsPerSample / 8).toShort()) // block align
        buffer.putShort(bitsPerSample.toShort())
        buffer.put("data".toByteArray())
        buffer.putInt(dataSize)

        // Audio data
        for (sample in shortArray) {
            buffer.putShort(sample)
        }

        return buffer.array()
    }

    private suspend fun uploadAudio(audioData: ByteArray): String? {
        try {
            val protocol = if (config.useHttps) "https" else "http"
            val url = "$protocol://${config.host}:${config.port}/stt/jobs"

            val response: HttpResponse = httpClient.post(url) {
                setBody(MultiPartFormDataContent(
                    formData {
                        append("audio", audioData, Headers.build {
                            append(HttpHeaders.ContentType, ContentType.parse("audio/wav").toString())
                            append(HttpHeaders.ContentDisposition, "form-data; name=\"audio\"; filename=\"audio.wav\"")
                        })
                        append("language", config.language)
                        append("segment_id", currentAudioId.toString())
                        append("start_ms", "0")
                    }
                ))
            }

            if (response.status.value == 202) {
                val enqueueResponse: STTJobEnqueueResponse = response.body()
                Log.d(tag, "Uploaded audio, job_id: ${enqueueResponse.job_id}")
                return enqueueResponse.job_id
            } else {
                Log.e(tag, "Upload failed: ${response.status}")
                return null
            }
        } catch (e: Exception) {
            Log.e(tag, "Upload error", e)
            return null
        }
    }

    private suspend fun pollForResult(jobId: String): STTResult? {
        val protocol = if (config.useHttps) "https" else "http"
        val url = "$protocol://${config.host}:${config.port}/stt/jobs/$jobId/wait?timeout_s=25"

        try {
            val response: HttpResponse = httpClient.get(url)
            if (response.status.value == 200) {
                val statusResponse: STTJobStatusResponse = response.body()
                if (statusResponse.status == "DONE" && statusResponse.result != null) {
                    Log.d(tag, "Got result: ${statusResponse.result.text}")
                    return statusResponse.result
                } else if (statusResponse.status == "ERROR") {
                    Log.e(tag, "Job error: ${statusResponse.error}")
                    withContext(Dispatchers.Main) {
                        errorListener?.invoke(statusResponse.error ?: "Unknown error")
                    }
                    return null
                }
            }
            Log.e(tag, "Poll failed: ${response.status}")
            return null
        } catch (e: Exception) {
            Log.e(tag, "Poll error", e)
            return null
        }
    }

    override fun destroy() {
        Log.d(tag, "Destroying CloudSTTRecognizer")
        isActive = false
        scope.cancel()
    }
}
