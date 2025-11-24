package dev.onelenyk.laas.legacy

import android.util.Log
import dev.onelenyk.laas.audio.buffer.AudioBuffer
import kotlinx.coroutines.*

/**
 * DEPRECATED: Replaced with android-vad WebRTC library integration in VADController.kt for improved reliability, accuracy, and frame-based processing.
 * This simple energy-based VAD has been superseded. Kept for historical reference.
 */
class VoiceActivityDetector(
    private val audioBuffer: AudioBuffer,
    var onSpeechDetected: () -> Unit,
    var onSilenceDetected: () -> Unit,
    var onRmsChanged: ((Float) -> Unit)? = null,
    private val threshold: Short = 1000, // Adjust this threshold based on your audio environment
    private val silenceDurationMillis: Long = 1000, // How long to wait for silence before triggering onSilenceDetected
    private val sampleRate: Int = 16000
) {

    @Volatile
    private var isDetecting = false
    private val vadScope = CoroutineScope(Dispatchers.Default)
    private var vadJob: Job? = null
    private var lastSpeechTimestamp: Long = 0L

    fun startDetecting() {
        if (isDetecting) {
            Log.w("VAD", "VAD is already detecting")
            return
        }
        isDetecting = true
        lastSpeechTimestamp = System.currentTimeMillis()
        Log.d("VAD", "VAD started detecting")

        vadJob = vadScope.launch {
            while (isActive) {
                val audioData = audioBuffer.readAllAndClear()
                if (audioData.isNotEmpty()) {
                    val isSpeech = detectSpeech(audioData)
                    if (isSpeech) {
                        onSpeechDetected.invoke()
                        lastSpeechTimestamp = System.currentTimeMillis()
                    } else {
                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastSpeechTimestamp > silenceDurationMillis) {
                            onSilenceDetected.invoke()
                        }
                    }
                } else {
                    // If no audio data, check for silence after a delay
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastSpeechTimestamp > silenceDurationMillis) {
                        onSilenceDetected.invoke()
                    }
                    delay(100) // Prevent busy-waiting
                }
            }
        }
    }

    fun stopDetecting() {
        if (!isDetecting) {
            Log.w("VAD", "VAD is not detecting")
            return
        }
        isDetecting = false
        vadJob?.cancel()
        vadJob = null
        Log.d("VAD", "VAD stopped detecting")
    }

    private fun detectSpeech(audioData: ShortArray): Boolean {
        // Simple energy-based VAD
        var sumOfSquares = 0L
        for (sample in audioData) {
            sumOfSquares += sample.toLong() * sample.toLong()
        }
        val rms = Math.sqrt(sumOfSquares.toDouble() / audioData.size).toFloat()
        val rmsDb = if (rms > 0) 20 * Math.log10(rms.toDouble()).toFloat() else 0f
        onRmsChanged?.invoke(rmsDb)
        return rms > threshold
    }
}
