package dev.onelenyk.laas.audio.vad

import android.content.Context
import android.util.Log
import dev.onelenyk.laas.audio.buffer.AudioRecorder
import dev.onelenyk.laas.permissions.PermissionData
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.konovalov.vad.webrtc.VadWebRTC
import com.konovalov.vad.webrtc.config.FrameSize
import com.konovalov.vad.webrtc.config.Mode
import com.konovalov.vad.webrtc.config.SampleRate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

class VADController(
    private val context: Context,
    private val permissionData: PermissionData,
    private val audioRecorder: AudioRecorder, // Injected
    private val silenceDurationMillis: Long = 1000L,
    private val frameSize: Int = 320,
    private val mode: Mode = Mode.VERY_AGGRESSIVE,
    private val speechDurationMs: Int = 50
) {
    // Removed internal AudioBuffer and AudioRecorder creation
    
    private val controllerScope = CoroutineScope(Dispatchers.Main)
    private val detectionScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
 
    private var vad: VadWebRTC? = null
    private var detectionJob: Job? = null
    private var lastSpeechTime: Long = 0L
    private var lastSilenceInvoke: Long = 0L
 
    var onSpeechDetected: (() -> Unit)? = null
    var onSilenceDetected: (() -> Unit)? = null

    private val _vadRmsLevel = MutableValue(0f)
    val vadRmsLevel: Value<Float> = _vadRmsLevel

    // Buffer to accumulate samples to match frameSize
    // private var processingBuffer = ShortArray(0) // Moved to local scope

    fun start() {
        Log.d("VADController", "Starting VAD")
        stop() // Ensure previous job is cancelled

        // audioRecorder.startRecording() // Managed externally or by Manager? 
        // For now, let's assume Manager starts it, or we start it if we are the primary driver.
        // But since we are moving to SharedFlow, multiple listeners might exist.
        // It's safer if the Manager starts the recorder. 
        // However, to preserve existing behavior for now, we can try starting it.
        audioRecorder.startRecording()
 
        vad = VadWebRTC(
            sampleRate = SampleRate.SAMPLE_RATE_16K,
            frameSize = FrameSize.FRAME_SIZE_320,
            mode = mode,
            silenceDurationMs = silenceDurationMillis.toInt(),
            speechDurationMs = speechDurationMs
        )
 
        lastSpeechTime = System.currentTimeMillis()
        lastSilenceInvoke = 0L
 
        detectionJob = detectionScope.launch {
            var buffer = ShortArray(0)
            try {
                audioRecorder.audioFlow.collect { chunk ->
                    buffer = processChunk(chunk, buffer)
                }
            } catch (e: Exception) {
                Log.e("VADController", "Detection loop error", e)
            }
        }
    }

    private fun processChunk(chunk: ShortArray, currentBuffer: ShortArray): ShortArray {
        // Append new data to buffer
        var processingBuffer = ShortArray(currentBuffer.size + chunk.size)
        System.arraycopy(currentBuffer, 0, processingBuffer, 0, currentBuffer.size)
        System.arraycopy(chunk, 0, processingBuffer, currentBuffer.size, chunk.size)

        // Process as many frames as possible
        var offset = 0
        while (processingBuffer.size - offset >= frameSize) {
            val frame = ShortArray(frameSize)
            System.arraycopy(processingBuffer, offset, frame, 0, frameSize)
            processFrame(frame)
            offset += frameSize
        }

        // Keep remaining data
        if (offset > 0) {
            val remaining = processingBuffer.size - offset
            val remainingBuffer = ShortArray(remaining)
            System.arraycopy(processingBuffer, offset, remainingBuffer, 0, remaining)
            return remainingBuffer
        }
        
        return processingBuffer
    }

    private fun processFrame(frame: ShortArray) {
        val isSpeech = vad?.isSpeech(frame) ?: false
        val rms = computeRms(frame)
        _vadRmsLevel.value = if (rms > 0f) (20 * log10(rms.toDouble())).toFloat() else 0f

        val currentTime = System.currentTimeMillis()
        if (isSpeech) {
            controllerScope.launch(Dispatchers.Main) {
                Log.d("VADController", "Speech detected with WebRTC VAD")
                onSpeechDetected?.invoke()
            }
            // We don't stop here anymore, we keep monitoring? 
            // Original logic stopped. But for "Continuous" we might want to keep going?
            // The request says "Once it detect voice - it should START a speech recognition".
            // So we notify and maybe pause VAD?
            // For now, let's keep the original behavior: notify. 
            // The Manager will decide what to do (e.g. stop VAD, start STT).
            // But wait, original code had `stop()` and `break`.
            // If I remove `stop()`, it will keep firing.
            // I'll leave it to the consumer to stop VAD if needed.
        } else {
            if (currentTime - lastSpeechTime > silenceDurationMillis &&
                currentTime - lastSilenceInvoke > 500L) {
                lastSilenceInvoke = currentTime
                controllerScope.launch(Dispatchers.Main) {
                    onSilenceDetected?.invoke()
                }
            }
        }
        if (isSpeech) lastSpeechTime = currentTime
    }

    fun stop() {
        Log.d("VADController", "Stopping VAD")
        _vadRmsLevel.value = 0f
        detectionJob?.cancel()
        detectionJob = null
        vad?.close()
        vad = null
        // audioRecorder.stopRecording() // Don't stop recorder, others might be using it
    }

    fun destroy() {
        stop()
        controllerScope.cancel()
        detectionScope.cancel()
        Log.d("VADController", "VADController destroyed")
    }
 
    private fun computeRms(audioData: ShortArray): Float {
        if (audioData.isEmpty()) return 0f
        var sumOfSquares = 0L
        for (sample in audioData) {
            sumOfSquares += sample.toLong() * sample.toLong()
        }
        return sqrt(sumOfSquares.toDouble() / audioData.size).toFloat()
    }
}