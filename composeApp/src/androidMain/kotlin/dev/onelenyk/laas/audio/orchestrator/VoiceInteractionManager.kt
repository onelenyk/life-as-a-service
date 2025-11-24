package dev.onelenyk.laas.audio.orchestrator

import android.util.Log
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.onelenyk.laas.audio.buffer.AudioRecorder
import dev.onelenyk.laas.audio.reco.STTRecognizer
import dev.onelenyk.laas.audio.vad.VADController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import java.util.ArrayDeque
import kotlin.math.log10
import kotlin.math.sqrt

enum class VoiceInteractionState {
    IDLE,
    LISTENING,   // VAD is active, buffering audio
    RECOGNIZING, // Speech detected, sending to STT
}

class VoiceInteractionManager(
    private val audioRecorder: AudioRecorder,
    private val vadController: VADController,
    private val sttRecognizer: STTRecognizer
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var processingJob: Job? = null

    private val _state = MutableValue(VoiceInteractionState.IDLE)
    val state: Value<VoiceInteractionState> = _state

    private val _transcription = MutableValue("")
    val transcription: Value<String> = _transcription

    private val _rmsDb = MutableValue(0f)
    val rmsDb: Value<Float> = _rmsDb

    // Rolling buffer: Deque of ShortArray
    // We want ~1.5 seconds. 16000 samples/sec.
    // Each chunk is bufferSize/2 (e.g. 1280).
    // 1.5s * 16000 = 24000 samples.
    private val rollingBuffer = ArrayDeque<ShortArray>()
    private var rollingBufferSamples = 0
    private val MAX_BUFFER_SAMPLES = 24000

    // Debouncing to prevent rapid state transitions
    private var lastTransitionTime = 0L
    private val MIN_TRANSITION_INTERVAL_MS = 1000L
    @Volatile
    private var isTransitioning = false

    fun start() {
        if (_state.value != VoiceInteractionState.IDLE) return
        _state.value = VoiceInteractionState.LISTENING
        
        // Always start recorder initially for VAD
        audioRecorder.startRecording()
        
        // Setup VAD
        vadController.onSpeechDetected = {
            if (_state.value == VoiceInteractionState.LISTENING) {
                transitionToRecognizing()
            }
        }
        vadController.onSilenceDetected = {
             if (_state.value == VoiceInteractionState.RECOGNIZING) {
                 // For stream-based, VAD silence triggers stop.
                 // For exclusive-mic, the recognizer itself usually handles end-of-speech,
                 // but we can use VAD as a backup if it's still running (which it isn't for exclusive).
                 if (sttRecognizer.isStreamBased) {
                     transitionToListening()
                 }
             }
        }
        vadController.start()

        // Setup STT Listeners
        sttRecognizer.setResultListener { text ->
             _transcription.value = text
             // For exclusive mic, we might want to go back to listening after a result
             if (!sttRecognizer.isStreamBased) {
                 transitionToListening()
             }
        }
        
        sttRecognizer.setErrorListener { error ->
            // On error, go back to listening (with debouncing)
            val now = System.currentTimeMillis()
            if (now - lastTransitionTime > MIN_TRANSITION_INTERVAL_MS && !isTransitioning) {
                Log.w("VoiceInteractionManager", "STT Error: $error - transitioning to listening")
                transitionToListening()
            } else {
                Log.w("VoiceInteractionManager", "STT Error: $error - ignoring (too soon)")
            }
        }

        // Audio Processing Loop (RMS & Buffer)
        processingJob = scope.launch(Dispatchers.Default) {
            audioRecorder.audioFlow.collect { chunk ->
                val rms = computeRms(chunk)
                _rmsDb.value = if (rms > 0) (20 * log10(rms.toDouble())).toFloat() else 0f

                if (_state.value == VoiceInteractionState.LISTENING) {
                    addToRollingBuffer(chunk)
                } else if (_state.value == VoiceInteractionState.RECOGNIZING) {
                    if (sttRecognizer.isStreamBased) {
                        sttRecognizer.acceptWaveForm(chunk)
                    }
                }
            }
        }
    }

    fun stop() {
        _state.value = VoiceInteractionState.IDLE
        processingJob?.cancel()
        vadController.stop()
        sttRecognizer.stopRecognition()
        audioRecorder.stopRecording()
        rollingBuffer.clear()
        rollingBufferSamples = 0
    }

    private fun addToRollingBuffer(chunk: ShortArray) {
        rollingBuffer.addLast(chunk)
        rollingBufferSamples += chunk.size
        while (rollingBufferSamples > MAX_BUFFER_SAMPLES) {
            val removed = rollingBuffer.removeFirst()
            rollingBufferSamples -= removed.size
        }
    }

    private fun transitionToRecognizing() {
        val now = System.currentTimeMillis()
        if (isTransitioning) {
            Log.w("VoiceInteractionManager", "Transition already in progress, ignoring")
            return
        }
        if (now - lastTransitionTime < MIN_TRANSITION_INTERVAL_MS) {
            Log.w("VoiceInteractionManager", "Transition too soon, ignoring")
            return
        }
        
        isTransitioning = true
        lastTransitionTime = now
        
        scope.launch(Dispatchers.Main) {
            try {
                _state.value = VoiceInteractionState.RECOGNIZING
                
                if (sttRecognizer.isStreamBased) {
                    // Stream Mode: Keep recorder on, flush buffer, feed stream
                    sttRecognizer.startRecognition()
                    val iterator = rollingBuffer.iterator()
                    while (iterator.hasNext()) {
                        sttRecognizer.acceptWaveForm(iterator.next())
                    }
                    rollingBuffer.clear()
                    rollingBufferSamples = 0
                } else {
                    // Exclusive Mode: Stop recorder (release mic), start recognizer
                    // Note: Rolling buffer is lost/unused here because we can't feed it.
                    audioRecorder.stopRecording()
                    vadController.stop() // Stop VAD too as it needs audio
                    delay(100) // Small delay to ensure mic is released
                    sttRecognizer.startRecognition()
                }
            } finally {
                isTransitioning = false
            }
        }
    }

    private fun transitionToListening() {
        if (isTransitioning) {
            Log.w("VoiceInteractionManager", "Transition already in progress, ignoring")
            return
        }
        
        isTransitioning = true
        lastTransitionTime = System.currentTimeMillis()
        
        scope.launch(Dispatchers.Main) {
            try {
                sttRecognizer.stopRecognition()
                _state.value = VoiceInteractionState.LISTENING
                
                if (!sttRecognizer.isStreamBased) {
                    // Exclusive Mode: Restart recorder and VAD
                    delay(500) // Delay before restarting to avoid rapid cycling
                    audioRecorder.startRecording()
                    delay(100) // Small delay between recorder and VAD start
                    vadController.start()
                }
            } finally {
                isTransitioning = false
            }
        }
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
