package dev.onelenyk.laas.audio.orchestrator

import android.util.Log
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.onelenyk.laas.audio.buffer.AudioRecorder
import dev.onelenyk.laas.audio.reco.STTRecognizer
import dev.onelenyk.laas.audio.reco.CloudSTTRecognizer
import dev.onelenyk.laas.audio.vad.VADController
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import dev.onelenyk.laas.data.repository.RecordingRepository
import dev.onelenyk.laas.utils.WavFileSaver
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import java.util.ArrayDeque
import java.util.UUID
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
    private val sttRecognizer: STTRecognizer,
    private val transcriptionRepository: TranscriptionRepository,
    private val recordingRepository: RecordingRepository,
    private val context: Context
) {
    private val tag = "VoiceInteractionManager"
    private val wavFileSaver = WavFileSaver(context)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var processingJob: Job? = null
    private var currentTranscriptionId: Long? = null
    private var currentAudioId: UUID? = null

    private val _state = MutableValue(VoiceInteractionState.IDLE)
    val state: Value<VoiceInteractionState> = _state

    private val _transcription = MutableValue("")
    val transcription: Value<String> = _transcription

    private val _rmsDb = MutableValue(0f)
    val rmsDb: Value<Float> = _rmsDb

    private val _modelLoadingFraction = MutableValue(0f)
    val modelLoadingFraction: Value<Float> = _modelLoadingFraction

    private val _modelLoadingMessage = MutableValue("")
    val modelLoadingMessage: Value<String> = _modelLoadingMessage

    // Rolling buffer: Deque of ShortArray
    // We want ~1.5 seconds. 16000 samples/sec.
    // Each chunk is bufferSize/2 (e.g. 1280).
    // 1.5s * 16000 = 24000 samples.
    private val rollingBuffer = ArrayDeque<ShortArray>()
    private var rollingBufferSamples = 0
    private val MAX_BUFFER_SAMPLES = 24000

    // Debouncing to prevent rapid state transitions
    private var lastTransitionTime = 0L
    private val MIN_TRANSITION_INTERVAL_MS = 300L

    @Volatile
    private var isTransitioning = false

    @Volatile
    private var isRecognitionActive = false

    init {
        Log.d(tag, "init { } - setting model loading progress listener")
        sttRecognizer.setModelLoadingProgressListener { fraction, message ->
            _modelLoadingFraction.value = fraction
            _modelLoadingMessage.value = message
            Log.d(tag, "Model loading progress updated: fraction=$fraction, message=$message")
        }
    }

    fun start() {
        Log.d(tag, "start() called with state=${_state.value}")
        if (_state.value != VoiceInteractionState.IDLE) {
            Log.w(tag, "start() ignored because state is not IDLE")
            return
        }
        _state.value = VoiceInteractionState.LISTENING
        Log.d(tag, "State changed to LISTENING, starting AudioRecorder and VAD")

        // Always start recorder initially for VAD
        audioRecorder.startRecording()

        // Setup VAD
        vadController.onSpeechDetected = {
            Log.d(tag, "VAD onSpeechDetected, current state=${_state.value}")
            if (_state.value == VoiceInteractionState.LISTENING) {
                transitionToRecognizing()
            }
        }
        vadController.onSilenceDetected = {
            Log.d(tag, "VAD onSilenceDetected, current state=${_state.value}")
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
            // Update history with final result
            scope.launch(Dispatchers.IO) {
                Log.d(
                    tag,
                    "ResultListener: Updating history. currentTranscriptionId=$currentTranscriptionId, text=$text"
                )
                currentTranscriptionId?.let { id ->
                    transcriptionRepository.updateTranscription(id, text = text, state = "SUCCESS")
                    Log.d(tag, "ResultListener: Updated transcription $id to SUCCESS")
                } ?: run {
                    // Fallback if no ID (shouldn't happen with new flow)
                    val newId = transcriptionRepository.insertTranscription(text, state = "SUCCESS")
                    Log.d(
                        tag,
                        "ResultListener: Inserted new transcription $newId as SUCCESS (fallback)"
                    )
                }
                currentTranscriptionId = null
            }

            // For exclusive mic, we might want to go back to listening after a result
            if (!sttRecognizer.isStreamBased) {
                transitionToListening()
            }
        }
        sttRecognizer.setPartialResultListener { text ->
            Log.d(tag, "PartialResultListener received text length=${text.length}")
            _transcription.value = text

            // Update history with partial result
            scope.launch(Dispatchers.IO) {
                currentTranscriptionId?.let { id ->
                    transcriptionRepository.updateTranscription(id, partialText = text)
                }
            }
        }

        sttRecognizer.setErrorListener { error ->
            // On error, go back to listening (with debouncing)
            val now = System.currentTimeMillis()
            if (now - lastTransitionTime > MIN_TRANSITION_INTERVAL_MS && !isTransitioning) {
                Log.w(tag, "STT Error: $error - transitioning to listening")
                transitionToListening()
            } else {
                Log.w(tag, "STT Error: $error - ignoring (too soon)")
            }
        }

        // Audio Processing Loop (RMS & Buffer)
        processingJob = scope.launch(Dispatchers.Default) {
            audioRecorder.audioFlow.collect { chunk ->
                //  Log.v(tag, "audioFlow chunk received, size=${chunk.size}, state=${_state.value}")
                val rms = computeRms(chunk)
                _rmsDb.value = if (rms > 0) (20 * log10(rms.toDouble())).toFloat() else 0f

                if (_state.value == VoiceInteractionState.LISTENING) {
                    addToRollingBuffer(chunk)
                } else if (_state.value == VoiceInteractionState.RECOGNIZING) {
                    if (sttRecognizer.isStreamBased && isRecognitionActive) {
                        // Ensure all recognizer calls (start/stop/accept) happen on the main thread
                        withContext(Dispatchers.Main.immediate) {
                            sttRecognizer.acceptWaveForm(chunk)
                        }
                        // Save to file
                        wavFileSaver.appendAudio(chunk)
                    }
                }
            }
        }
    }

    fun stop() {
        Log.d(tag, "stop() called with state=${_state.value}")
        _state.value = VoiceInteractionState.IDLE
        processingJob?.cancel()
        vadController.stop()
        isRecognitionActive = false
        sttRecognizer.stopRecognition()
        audioRecorder.stopRecording()
        rollingBuffer.clear()
        rollingBufferSamples = 0
        Log.d(tag, "stop() completed: state=IDLE, buffers cleared")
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
            Log.w(tag, "transitionToRecognizing() - transition already in progress, ignoring")
            return
        }
        if (now - lastTransitionTime < MIN_TRANSITION_INTERVAL_MS) {
            Log.w(tag, "transitionToRecognizing() - transition too soon, ignoring")
            return
        }

        isTransitioning = true
        lastTransitionTime = now
        Log.d(
            tag,
            "transitionToRecognizing() starting, isStreamBased=${sttRecognizer.isStreamBased}"
        )

        scope.launch(Dispatchers.Main) {
            try {
                _state.value = VoiceInteractionState.RECOGNIZING
                Log.d(tag, "State changed to RECOGNIZING")

                if (sttRecognizer.isStreamBased) {
                    // Stream Mode: Keep recorder on, flush buffer, feed stream
                    Log.d(
                        tag,
                        "Starting stream-based recognition. rollingBufferSamples=$rollingBufferSamples, chunks=${rollingBuffer.size}"
                    )

                    // Generate audioId and set on recognizer
                    currentAudioId = UUID.randomUUID()
                    (sttRecognizer as? CloudSTTRecognizer)?.setAudioId(currentAudioId!!)

                    val started = sttRecognizer.startRecognition()
                    if (!started) {
                        Log.w(tag, "startRecognition() failed, reverting to LISTENING")
                        _state.value = VoiceInteractionState.LISTENING
                        currentAudioId = null
                        return@launch
                    }
                    isRecognitionActive = true

                    // Start saving to file and create Recording entry
                    val audioPath = wavFileSaver.startRecording()
                    scope.launch(Dispatchers.IO) {
                        // Create Recording entry with audioId
                        recordingRepository.startRecording(currentAudioId!!)
                        Log.d(
                            tag,
                            "Started recording: Created Recording ${currentAudioId} with state RECORDING"
                        )

                        // Also create legacy transcription entry for compatibility
                        currentTranscriptionId = transcriptionRepository.insertTranscription(
                            text = "",
                            state = "RECORDING",
                            audioFilePath = audioPath
                        )
                    }

                    val iterator = rollingBuffer.iterator()
                    while (iterator.hasNext()) {
                        val buf = iterator.next()
                        Log.d(tag, "Feeding buffered chunk to recognizer, size=${buf.size}")
                        sttRecognizer.acceptWaveForm(buf)
                        wavFileSaver.appendAudio(buf)
                    }
                    rollingBuffer.clear()
                    rollingBufferSamples = 0
                    Log.d(tag, "Rolling buffer cleared after feeding to recognizer")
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
                Log.d(tag, "transitionToRecognizing() finished")
            }
        }
    }

    private fun transitionToListening() {
        if (isTransitioning) {
            Log.w(tag, "transitionToListening() - transition already in progress, ignoring")
            return
        }

        isTransitioning = true
        lastTransitionTime = System.currentTimeMillis()
        Log.d(tag, "transitionToListening() starting, isStreamBased=${sttRecognizer.isStreamBased}")

        scope.launch(Dispatchers.Main) {
            try {
                isRecognitionActive = false
                sttRecognizer.stopRecognition()
                wavFileSaver.stopRecording()
                _state.value = VoiceInteractionState.LISTENING
                Log.d(tag, "State changed to LISTENING in transitionToListening()")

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
