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

sealed class InternalVoiceInteractionStateEnum {
    object Idle : InternalVoiceInteractionStateEnum()
    data class Listening(val audioId: UUID? = null) : InternalVoiceInteractionStateEnum()
    data class Recognizing(val audioId: UUID) : InternalVoiceInteractionStateEnum()
}

sealed class VoiceInteractionEvent {
    object Start : VoiceInteractionEvent()
    object Stop : VoiceInteractionEvent()
    object SpeechDetected : VoiceInteractionEvent()
    object SilenceDetected : VoiceInteractionEvent()
    data class RecognitionResult(val text: String) : VoiceInteractionEvent()
    data class RecognitionError(val error: String) : VoiceInteractionEvent()
}

enum class VoiceInteractionStateEnum {
    IDLE,
    LISTENING,
    RECOGNIZING,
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

    private var currentState: InternalVoiceInteractionStateEnum = InternalVoiceInteractionStateEnum.Idle
        set(value) {
            field = value
            _state.value = when (value) {
                is InternalVoiceInteractionStateEnum.Idle -> VoiceInteractionStateEnum.IDLE
                is InternalVoiceInteractionStateEnum.Listening -> VoiceInteractionStateEnum.LISTENING
                is InternalVoiceInteractionStateEnum.Recognizing -> VoiceInteractionStateEnum.RECOGNIZING
            }
        }

    private val _state = MutableValue(VoiceInteractionStateEnum.IDLE)
    val state: Value<VoiceInteractionStateEnum> = _state

    private val _transcription = MutableValue("")
    val transcription: Value<String> = _transcription

    private val _rmsDb = MutableValue(0f)
    val rmsDb: Value<Float> = _rmsDb

    private val _modelLoadingFraction = MutableValue(0f)
    val modelLoadingFraction: Value<Float> = _modelLoadingFraction

    private val _modelLoadingMessage = MutableValue("")
    val modelLoadingMessage: Value<String> = _modelLoadingMessage

    // Rolling buffer: Deque of ShortArray (for stream-based, but keep for compatibility)
    private val rollingBuffer = ArrayDeque<ShortArray>()
    private var rollingBufferSamples = 0
    private val MAX_BUFFER_SAMPLES = 24000

    init {
        Log.d(tag, "init { } - setting model loading progress listener")
        sttRecognizer.setModelLoadingProgressListener { fraction, message ->
            _modelLoadingFraction.value = fraction
            _modelLoadingMessage.value = message
            Log.d(tag, "Model loading progress updated: fraction=$fraction, message=$message")
        }

        sttRecognizer.setResultListener { text ->
            handleEvent(VoiceInteractionEvent.RecognitionResult(text))
        }

        sttRecognizer.setPartialResultListener { text ->
            Log.d(tag, "PartialResultListener received text length=${text.length}")
            _transcription.value = text
            scope.launch(Dispatchers.IO) {
                currentTranscriptionId?.let { id ->
                    transcriptionRepository.updateTranscription(id, partialText = text)
                }
            }
        }

        sttRecognizer.setErrorListener { error ->
            handleEvent(VoiceInteractionEvent.RecognitionError(error))
        }
    }

    fun handleEvent(event: VoiceInteractionEvent) {
        Log.d(tag, "Handling event $event in state $currentState")
        when (currentState) {
            is InternalVoiceInteractionStateEnum.Idle -> {
                when (event) {
                    is VoiceInteractionEvent.Start -> {
                        currentState = InternalVoiceInteractionStateEnum.Listening()
                        startListening()
                    }
                    else -> Log.w(tag, "Ignored event $event in Idle")
                }
            }
            is InternalVoiceInteractionStateEnum.Listening -> {
                when (event) {
                    is VoiceInteractionEvent.SpeechDetected -> {
                        currentAudioId = UUID.randomUUID()
                        currentState = InternalVoiceInteractionStateEnum.Recognizing(currentAudioId!!)
                        startRecognizing()
                    }
                    is VoiceInteractionEvent.Stop -> {
                        currentState = InternalVoiceInteractionStateEnum.Idle
                        stopAll()
                    }
                    else -> Log.w(tag, "Ignored event $event in Listening")
                }
            }
            is InternalVoiceInteractionStateEnum.Recognizing -> {
                when (event) {
                    is VoiceInteractionEvent.SilenceDetected -> {
                        sttRecognizer.stopRecognition()
                        // Stay in Recognizing until result
                    }
                    is VoiceInteractionEvent.RecognitionResult -> {
                        val text = event.text
                        scope.launch(Dispatchers.IO) {
                            currentTranscriptionId?.let { id ->
                                transcriptionRepository.updateTranscription(id, text = text, state = "SUCCESS")
                            } ?: run {
                                val newId = transcriptionRepository.insertTranscription(text, state = "SUCCESS")
                                Log.d(tag, "Inserted new transcription $newId")
                            }
                            currentTranscriptionId = null
                        }
                        currentState = InternalVoiceInteractionStateEnum.Listening()
                        // Optionally restart listening if continuous
                    }
                    is VoiceInteractionEvent.RecognitionError -> {
                        Log.w(tag, "Recognition error: ${event.error}")
                        scope.launch(Dispatchers.IO) {
                            currentTranscriptionId?.let { id ->
                                transcriptionRepository.updateTranscription(id, state = "ERROR")
                            }
                            currentTranscriptionId = null
                        }
                        currentState = InternalVoiceInteractionStateEnum.Listening()
                    }
                    is VoiceInteractionEvent.Stop -> {
                        currentState = InternalVoiceInteractionStateEnum.Idle
                        stopAll()
                    }
                    else -> Log.w(tag, "Ignored event $event in Recognizing")
                }
            }
        }
    }

    fun start() {
        handleEvent(VoiceInteractionEvent.Start)
    }

    fun stop() {
        handleEvent(VoiceInteractionEvent.Stop)
    }

    private fun startListening() {
        Log.d(tag, "Starting listening")
        audioRecorder.startRecording()
        vadController.onSpeechDetected = {
            handleEvent(VoiceInteractionEvent.SpeechDetected)
        }
        vadController.onSilenceDetected = {
            handleEvent(VoiceInteractionEvent.SilenceDetected)
        }
        vadController.start()

        processingJob = scope.launch(Dispatchers.Default) {
            audioRecorder.audioFlow.collect { chunk ->
                val rms = computeRms(chunk)
                _rmsDb.value = if (rms > 0) (20 * log10(rms.toDouble())).toFloat() else 0f

                when (currentState) {
                    is InternalVoiceInteractionStateEnum.Listening -> addToRollingBuffer(chunk)
                    is InternalVoiceInteractionStateEnum.Recognizing -> {
                        if (sttRecognizer.isStreamBased) {
                            withContext(Dispatchers.Main.immediate) {
                                sttRecognizer.acceptWaveForm(chunk)
                            }
                            wavFileSaver.appendAudio(chunk)
                        } else {
                            // For non-stream, buffer until stop
                            addToRollingBuffer(chunk)
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    private fun startRecognizing() {
        Log.d(tag, "Starting recognizing, audioId=$currentAudioId")
        if (sttRecognizer.isStreamBased) {
            (sttRecognizer as? CloudSTTRecognizer)?.setAudioId(currentAudioId!!)
            val started = sttRecognizer.startRecognition()
            if (!started) {
                Log.w(tag, "Failed to start recognition")
                currentState = InternalVoiceInteractionStateEnum.Listening()
                return
            }
            val audioPath = wavFileSaver.startRecording()
            scope.launch(Dispatchers.IO) {
                recordingRepository.startRecording(currentAudioId!!)
                currentTranscriptionId = transcriptionRepository.insertTranscription(
                    text = "",
                    state = "RECORDING",
                    audioFilePath = audioPath
                )
            }
            // Feed buffered audio
            val iterator = rollingBuffer.iterator()
            while (iterator.hasNext()) {
                val buf = iterator.next()
                sttRecognizer.acceptWaveForm(buf)
                wavFileSaver.appendAudio(buf)
            }
            rollingBuffer.clear()
            rollingBufferSamples = 0
        } else {
            // Non-stream: start recognition (clear internal buffer)
            sttRecognizer.startRecognition()
            // Feed buffered audio to recognizer
            val iterator = rollingBuffer.iterator()
            while (iterator.hasNext()) {
                val buf = iterator.next()
                sttRecognizer.acceptWaveForm(buf)
            }
            rollingBuffer.clear()
            rollingBufferSamples = 0
        }
    }

    private fun stopAll() {
        processingJob?.cancel()
        vadController.stop()
        sttRecognizer.stopRecognition()
        audioRecorder.stopRecording()
        rollingBuffer.clear()
        rollingBufferSamples = 0
        Log.d(tag, "Stopped all")
    }

    private fun addToRollingBuffer(chunk: ShortArray) {
        rollingBuffer.addLast(chunk)
        rollingBufferSamples += chunk.size
        while (rollingBufferSamples > MAX_BUFFER_SAMPLES) {
            val removed = rollingBuffer.removeFirst()
            rollingBufferSamples -= removed.size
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
