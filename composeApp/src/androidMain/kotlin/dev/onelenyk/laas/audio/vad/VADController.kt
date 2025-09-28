package dev.onelenyk.laas.audio.vad

import android.content.Context
import android.util.Log
import dev.onelenyk.laas.audio.buffer.AudioBuffer
import dev.onelenyk.laas.audio.buffer.AudioRecorder
import dev.onelenyk.laas.permissions.PermissionData
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class VADController(
    private val context: Context,
    private val permissionData: PermissionData,
    private val threshold: Short = 1000,
    private val silenceDurationMillis: Long = 1000
) {
    private val audioBuffer = AudioBuffer(capacity = 16000 * 5) // 5 seconds buffer
    private val audioRecorder = AudioRecorder(context, audioBuffer, permissionData)
    private val controllerScope = CoroutineScope(Dispatchers.Main)

    private var voiceActivityDetector: VoiceActivityDetector? = null

    var onSpeechDetected: (() -> Unit)? = null
    var onSilenceDetected: (() -> Unit)? = null

    fun start() {
        Log.d("VADController", "Starting VAD")
        audioRecorder.startRecording()

        voiceActivityDetector = VoiceActivityDetector(
            audioBuffer = audioBuffer,
            onSpeechDetected = {
                controllerScope.launch {
                    Log.d("VADController", "Speech detected, pausing VAD and triggering callback")
                    stop() // Pause recorder and VAD
                    delay(100) // Brief delay to release mic
                    onSpeechDetected?.invoke()
                }
            },
            onSilenceDetected = {
                controllerScope.launch {
                    onSilenceDetected?.invoke()
                }
            },
            threshold = threshold,
            silenceDurationMillis = silenceDurationMillis
        )

        voiceActivityDetector?.startDetecting()
    }

    fun stop() {
        Log.d("VADController", "Stopping VAD")
        audioRecorder.stopRecording()
        voiceActivityDetector?.stopDetecting()
    }

    fun destroy() {
        stop()
        controllerScope.cancel()
        Log.d("VADController", "VADController destroyed")
    }
}
