package dev.onelenyk.laas.navigation

import android.Manifest
import android.content.Context
import android.media.MediaPlayer
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import androidx.compose.runtime.mutableStateOf
import dev.onelenyk.laas.data.datastore.BackendConfig
import dev.onelenyk.laas.data.datastore.BackendPreferences
import dev.onelenyk.laas.data.repository.BackendRepository
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Default implementation of BackendSetupComponent
 * Handles HTTP backend testing logic with MVI-style state management
 */
class DefaultBackendSetupComponent(
    private val httpClient: HttpClient,
    private val context: Context,
) : BackendSetupComponent, KoinComponent {

    private val backendRepo: BackendRepository by inject()
    private val backendPreferences = BackendPreferences(context)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // Audio recording
    private var audioRecord: AudioRecord? = null
    private var recordingJob: kotlinx.coroutines.Job? = null
    private val recordingPcmBuffer = java.io.ByteArrayOutputStream()

    // Audio playback
    private var mediaPlayer: MediaPlayer? = null

    // State
    private val _state = mutableStateOf(BackendSetupState())
    override val state: androidx.compose.runtime.State<BackendSetupState> = _state

    // Computed state (derived from the consolidated state)
    private val isConfigValid: Boolean
        get() = _state.value.run {
            val host = host.trim()
            val port = port.trim()
            host.isNotEmpty() && host != "0.0.0.0" && port.isNotEmpty() && port.toIntOrNull() != null
        }

    private val baseUrl: String
        get() = _state.value.run {
            val host = host.trim()
            val port = port.trim()
            "http://$host:$port"
        }

    private val canTestHealth: Boolean
        get() = isConfigValid && !_state.value.isLoading

    private val canStartSession: Boolean
        get() = isConfigValid && _state.value.sessionState == SessionState.None && !_state.value.isLoading

    private val canFinishSession: Boolean
        get() = _state.value.sessionState == SessionState.Active && !_state.value.isLoading

    private val canTestSTT: Boolean
        get() = _state.value.sessionState == SessionState.Active && !_state.value.isLoading

    // Initialize state from persistent storage
    init {
        scope.launch {
            backendPreferences.backendConfig.collect { savedConfig ->
                updateState {
                    copy(
                        host = savedConfig.host,
                        port = savedConfig.port,
                        isConfigValid = isConfigValidFor(savedConfig.host, savedConfig.port)
                    )
                }
                updateComputedFlags()
                setupRepositoryConfig()
            }
        }
    }

    // Helper methods
    private fun addLog(message: String) {
        val timestamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        updateState { copy(logs = logs + "[$timestamp] $message") }
    }

    private fun updateState(update: BackendSetupState.() -> BackendSetupState) {
        _state.value = update(_state.value)
    }

    private fun isConfigValidFor(host: String, port: String): Boolean {
        val trimmedHost = host.trim()
        val trimmedPort = port.trim()
        return trimmedHost.isNotEmpty() && trimmedHost != "0.0.0.0" &&
               trimmedPort.isNotEmpty() && trimmedPort.toIntOrNull() != null
    }

    private fun updateComputedFlags() {
        val currentState = _state.value
        val newCanTestHealth = currentState.isConfigValid && !currentState.isLoading
        val newCanStartSession = currentState.isConfigValid &&
                                currentState.sessionState == SessionState.None &&
                                !currentState.isLoading
        val newCanFinishSession = currentState.sessionState == SessionState.Active &&
                                 !currentState.isLoading
        val newCanEnqueueSTTJob = currentState.sessionState == SessionState.Active &&
                                 !currentState.isLoading
        val newCanGetSTTResult = currentState.currentSttJobId != null &&
                                !currentState.isLoading
        val newCanRecordAudio = currentState.sessionState == SessionState.Active &&
                               !currentState.isLoading && !currentState.isRecording
        val newCanPlayAudio = currentState.recordedAudioBytes != null &&
                             !currentState.isLoading && !currentState.isRecording

        updateState {
            copy(
                canTestHealth = newCanTestHealth,
                canStartSession = newCanStartSession,
                canFinishSession = newCanFinishSession,
                canEnqueueSTTJob = newCanEnqueueSTTJob,
                canGetSTTResult = newCanGetSTTResult,
                canRecordAudio = newCanRecordAudio,
                canPlayAudio = newCanPlayAudio
            )
        }
    }

    private fun setupRepositoryConfig() {
        backendRepo.setupConfig(baseUrl)
    }

    override fun updateHost(host: String) {
        updateState { copy(host = host, isConfigValid = isConfigValidFor(host, port)) }
        updateComputedFlags()
        scope.launch {
            backendPreferences.saveBackendConfig(
                BackendConfig(host = host, port = _state.value.port)
            )
            setupRepositoryConfig()
        }
    }

    override fun updatePort(port: String) {
        updateState { copy(port = port, isConfigValid = isConfigValidFor(host, port)) }
        updateComputedFlags()
        scope.launch {
            backendPreferences.saveBackendConfig(
                BackendConfig(host = _state.value.host, port = port)
            )
            setupRepositoryConfig()
        }
    }

    override fun testHealth() {
        updateState { copy(isLoading = true) }
        updateComputedFlags()
        scope.launch {
            addLog("Testing health...")
            try {
                val result = backendRepo.getHealth()
                if (result.isSuccess) {
                    val response = result.getOrNull()!!
                    addLog("Health OK: ${response.status}")
                    updateState { copy(connectionStatus = ConnectionStatus.Connected) }
                } else {
                    val exception = result.exceptionOrNull()
                    addLog("Health failed: ${exception?.message}")
                    updateState { copy(connectionStatus = ConnectionStatus.Error) }
                }
            } finally {
                updateState { copy(isLoading = false) }
                updateComputedFlags()
            }
        }
    }

    override fun startSession() {
        updateState { copy(sessionState = SessionState.Starting, isLoading = true) }
        updateComputedFlags()
        scope.launch {
            addLog("Starting session...")
            try {
                val result = backendRepo.startSession()
                if (result.isSuccess) {
                    val response = result.getOrNull()!!
                    updateState {
                        copy(
                            currentSessionId = response.session_id,
                            sessionState = SessionState.Active
                        )
                    }
                    updateComputedFlags()
                    addLog("Session started: ${response.session_id}")
                } else {
                    val exception = result.exceptionOrNull()
                    updateState { copy(sessionState = SessionState.None) }
                    updateComputedFlags()
                    addLog("Session start failed: ${exception?.message}")
                }
            } finally {
                updateState { copy(isLoading = false) }
                updateComputedFlags()
            }
        }
    }

    override fun finishSession() {
        val sessionId = _state.value.currentSessionId ?: return
        updateState { copy(sessionState = SessionState.Finishing, isLoading = true) }
        updateComputedFlags()
        scope.launch {
            addLog("Finishing session...")
            try {
                val result = backendRepo.finishSession(sessionId)
                if (result.isSuccess) {
                    updateState {
                        copy(
                            sessionState = SessionState.None,
                            currentSessionId = null
                        )
                    }
                    updateComputedFlags()
                    addLog("Session finished")
                } else {
                    val exception = result.exceptionOrNull()
                    updateState { copy(sessionState = SessionState.Active) } // Revert back to active
                    updateComputedFlags()
                    addLog("Session finish failed: ${exception?.message}")
                }
            } finally {
                updateState { copy(isLoading = false) }
                updateComputedFlags()
            }
        }
    }

    override fun enqueueSTTJob() {
        val sessionId = _state.value.currentSessionId ?: return
        updateState { copy(isLoading = true) }
        updateComputedFlags()
        scope.launch {
            addLog("Enqueueing STT job...")
            try {
                // Read real audio data from assets
                val audioBytes = context.assets.open("wokbalance.wav").use { inputStream ->
                    inputStream.readBytes()
                }
                addLog("Loaded audio file: ${audioBytes.size} bytes")

                val result = backendRepo.enqueueSTTJob(audioBytes, sessionId)
                if (result.isSuccess) {
                    val response = result.getOrNull()!!
                    updateState { copy(currentSttJobId = response.job_id) }
                    addLog("STT job enqueued: ${response.job_id}")
                } else {
                    val exception = result.exceptionOrNull()
                    addLog("STT enqueue failed: ${exception?.message}")
                }
            } catch (e: Exception) {
                addLog("Failed to read audio file: ${e.message}")
            } finally {
                updateState { copy(isLoading = false) }
                updateComputedFlags()
            }
        }
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    override fun startAudioRecording() {
        try {
            val sampleRate = 16000
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val minBuffer = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
            if (minBuffer == AudioRecord.ERROR || minBuffer == AudioRecord.ERROR_BAD_VALUE) {
                throw IllegalStateException("AudioRecord.getMinBufferSize failed: $minBuffer")
            }

            recordingPcmBuffer.reset()
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                minBuffer * 2
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("AudioRecord not initialized")
            }

            audioRecord?.startRecording()

            recordingJob = scope.launch(Dispatchers.IO) {
                val buf = ByteArray(minBuffer)
                while (isActive) {
                    val n = audioRecord?.read(buf, 0, buf.size) ?: break
                    if (n > 0) {
                        recordingPcmBuffer.write(buf, 0, n)
                    }
                }
            }

            updateState { copy(isRecording = true) }
            updateComputedFlags()
            addLog("Started audio recording...")

        } catch (e: Exception) {
            addLog("Failed to start recording: ${e.message}")
            cleanupRecording()
        }
    }

    override fun stopAudioRecording() {
        try {
            recordingJob?.cancel()
            recordingJob = null

            audioRecord?.apply {
                try {
                    stop()
                } catch (e: IllegalStateException) {
                    // ignore
                }
                release()
            }
            audioRecord = null

            val pcmBytes = recordingPcmBuffer.toByteArray()
            val recordedBytes = if (pcmBytes.isNotEmpty()) {
                createWavBytesFromPcm16(pcmBytes, sampleRate = 16000, channels = 1)
            } else {
                null
            }

            updateState {
                copy(
                    isRecording = false,
                    recordedAudioBytes = recordedBytes
                )
            }
            updateComputedFlags()

            addLog("Recording stopped. Audio size: ${recordedBytes?.size ?: 0} bytes")

        } catch (e: Exception) {
            addLog("Failed to stop recording: ${e.message}")
            cleanupRecording()
        }
    }

    private fun createWavBytesFromPcm16(pcm16le: ByteArray, sampleRate: Int, channels: Int): ByteArray {
        val bitsPerSample = 16
        val dataSize = pcm16le.size
        val totalSize = 44 + dataSize
        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        buffer.put("RIFF".toByteArray())
        buffer.putInt(totalSize - 8)
        buffer.put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray())
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * channels * bitsPerSample / 8)
        buffer.putShort((channels * bitsPerSample / 8).toShort())
        buffer.putShort(bitsPerSample.toShort())
        buffer.put("data".toByteArray())
        buffer.putInt(dataSize)
        buffer.put(pcm16le)
        return buffer.array()
    }

    override fun enqueueRecordedAudio() {
        val sessionId = _state.value.currentSessionId ?: return
        val audioBytes = _state.value.recordedAudioBytes ?: run {
            addLog("No recorded audio available")
            return
        }

        updateState { copy(isLoading = true) }
        updateComputedFlags()

        scope.launch {
            addLog("Enqueueing recorded audio...")
            try {
                val result = backendRepo.enqueueSTTJob(audioBytes, sessionId)
                if (result.isSuccess) {
                    val response = result.getOrNull()!!
                    updateState { copy(currentSttJobId = response.job_id) }
                    addLog("Recorded audio STT job enqueued: ${response.job_id}")
                } else {
                    val exception = result.exceptionOrNull()
                    addLog("Recorded audio enqueue failed: ${exception?.message}")
                }
            } finally {
                updateState { copy(isLoading = false) }
                updateComputedFlags()
            }
        }
    }

    override fun playRecordedAudio() {
        val audioBytes = _state.value.recordedAudioBytes ?: run {
            addLog("No recorded audio available to play")
            return
        }

        try {
            // Stop any existing playback
            stopAudioPlayback()

            // Create temporary file for playback
            val tempFile = File.createTempFile("playback_audio", ".wav", context.cacheDir)
            tempFile.writeBytes(audioBytes)

            // Create and configure MediaPlayer
            mediaPlayer = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                setOnPreparedListener {
                    start()
                    updateState { copy(isPlayingAudio = true) }
                    addLog("Started audio playback")
                }
                setOnCompletionListener {
                    updateState { copy(isPlayingAudio = false) }
                    addLog("Audio playback completed")
                    cleanupPlayback()
                }
                setOnErrorListener { _, what, extra ->
                    addLog("Audio playback error: $what, $extra")
                    updateState { copy(isPlayingAudio = false) }
                    cleanupPlayback()
                    true
                }
                prepareAsync()
            }

        } catch (e: Exception) {
            addLog("Failed to start audio playback: ${e.message}")
            cleanupPlayback()
        }
    }

    override fun getSTTResult() {
        val jobId = _state.value.currentSttJobId ?: return
        updateState { copy(isLoading = true) }
        updateComputedFlags()
        scope.launch {
            addLog("Getting STT result for job: $jobId")
            try {
                val waitResult = backendRepo.waitForSTTJob(jobId)
                if (waitResult.isSuccess) {
                    val waitResponse = waitResult.getOrNull()!!
                    addLog("STT result: ${waitResponse.result?.text ?: "No text"}")
                } else {
                    val exception = waitResult.exceptionOrNull()
                    addLog("STT wait failed: ${exception?.message}")
                }
            } finally {
                updateState { copy(isLoading = false) }
                updateComputedFlags()
            }
        }
    }

    private fun stopAudioPlayback() {
        try {
            mediaPlayer?.apply {
                if (isPlaying) {
                    stop()
                }
                release()
            }
            mediaPlayer = null
            updateState { copy(isPlayingAudio = false) }
        } catch (e: Exception) {
            // Ignore cleanup errors
        }
    }

    private fun cleanupPlayback() {
        try {
            mediaPlayer?.release()
            mediaPlayer = null
            updateState { copy(isPlayingAudio = false) }
        } catch (e: Exception) {
            // Ignore cleanup errors
        }
    }

    private fun cleanupRecording() {
        try {
            recordingJob?.cancel()
            recordingJob = null

            audioRecord?.apply {
                try {
                    stop()
                } catch (e: IllegalStateException) {
                    // ignore
                }
                release()
            }
        } catch (e: Exception) {
            // Ignore cleanup errors
        }
        audioRecord = null
        recordingPcmBuffer.reset()
        updateState { copy(isRecording = false, recordedAudioBytes = null) }
        updateComputedFlags()
    }

    override fun clearLogs() {
        updateState { copy(logs = emptyList()) }
    }

    override fun handleQRScanResult(qrData: String) {
        addLog("QR scan result: $qrData")
        try {
            val url = java.net.URL(qrData)
            val host = url.host
            val port = url.port.toString().takeIf { it != "-1" } ?: "80"
            updateHost(host)
            updatePort(port)
        } catch (e: Exception) {
            addLog("Failed to parse QR data: ${e.message}")
        }
    }

    override fun goBack() {
        // Navigation handled by parent component
    }

    /**
     * Clean up resources
     */
    fun dispose() {
        scope.cancel()
    }
}
