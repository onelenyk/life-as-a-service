package dev.onelenyk.laas.legacy

import android.util.Log
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.onelenyk.laas.audio.reco.BuiltInSTTRecognizer
import dev.onelenyk.laas.audio.vad.VADController
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel

@Deprecated("Use VoiceInteractionManager instead", ReplaceWith("dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager"))
class STTOrchestrator(
    private val builtInSTTRecognizer: BuiltInSTTRecognizer,
    private val vadController: VADController,
    private val transcriptionRepository: TranscriptionRepository,
    private val fallbackTimeoutMs: Long = 5000L, // 5 seconds default
    private val enableFallback: Boolean = true,
    private val enableSilenceFallback: Boolean = false,
) {
    private val _currentState = MutableValue(STTState.VAD_MONITORING)
    val currentState: Value<STTState> = _currentState

    private val _transcribedText = MutableValue("")
    val transcribedText: Value<String> = _transcribedText

    private val _partialTranscribedText = MutableValue("")
    val partialTranscribedText: Value<String> = _partialTranscribedText

    private val _rmsLevel = MutableValue(0f)
    val rmsLevel: Value<Float> = _rmsLevel
    val vadRmsLevel: Value<Float> = vadController.vadRmsLevel

    private val orchestratorScope = CoroutineScope(Dispatchers.Main)

    private var fallbackJob: Job? = null

    fun start() {
        Log.d("STTOrchestrator", "[VAD] Starting orchestrator in VAD_MONITORING state")
        _currentState.value = STTState.VAD_MONITORING

        // setupSTT()
        setupVAD()

        Log.d("STTOrchestrator", "[VAD] Setup complete, starting VAD monitoring")
    }

    private fun setupSTT() {
        Log.d("STTOrchestrator", "[STT] Setting up STT listeners")
        builtInSTTRecognizer.setResultListener { text ->
            Log.d("STTOrchestrator", "[STT] Final result received: $text")
            _transcribedText.value = text
            _partialTranscribedText.value = ""
            fallbackJob?.cancel()
            orchestratorScope.launch {
                transcriptionRepository.insertTranscription(text)
                Log.d(
                    "STTOrchestrator",
                    "[STT] Transitioning to VAD_MONITORING on final result completion"
                )
                delay(1000)
                transitionToVADMonitoring()
            }
        }

        builtInSTTRecognizer.setPartialResultListener { text ->
            Log.d("STTOrchestrator", "[STT] Partial result: $text")
            _partialTranscribedText.value = text
        }

        // RmsChanged not supported in generic interface
        // builtInSTTRecognizer.setOnRmsChangedListener { rmsdB ->
        //     _rmsLevel.value = rmsdB
        // }

        builtInSTTRecognizer.setErrorListener { errorMsg ->
            Log.e("STTOrchestrator", "[STT] Recognition error occurred: $errorMsg")
            _partialTranscribedText.value = ""
            _rmsLevel.value = 0f
            fallbackJob?.cancel()
            Log.d("STTOrchestrator", "[STT] Transitioning to VAD_MONITORING on error")
            orchestratorScope.launch {
                transitionToVADMonitoring()
            }

            // SpeechEnd not supported in generic interface
            /*
            builtInSTTRecognizer.setOnSpeechEndListener {
                val finishOnSpeechEnd = false
                if (finishOnSpeechEnd) {
                    Log.d("STTOrchestrator", "[STT] Speech end detected")
                    fallbackJob?.cancel()
                    Log.d("STTOrchestrator", "[STT] Transitioning to VAD_MONITORING on speech end")
                    orchestratorScope.launch {
                        transitionToVADMonitoring()
                    }
                }
            }
            */
            Log.d("STTOrchestrator", "[STT] STT listeners setup complete")
        }

    }

    private fun setupVAD() {
        Log.d("STTOrchestrator", "[VAD] Setting up VAD callbacks")
        vadController.onSpeechDetected = {
            Log.d("STTOrchestrator", "[VAD] Speech detected by VAD, transitioning to RECO_ACTIVE")
            if (_currentState.value == STTState.VAD_MONITORING) {
               // transitionToRecoActive()
            }
        }

        vadController.onSilenceDetected = {
            if (_currentState.value == STTState.RECO_ACTIVE && enableSilenceFallback) {
                Log.d(
                    "STTOrchestrator",
                    "[VAD] Silence detected by VAD, cancelling fallback and transitioning to VAD_MONITORING"
                )
                fallbackJob?.cancel()
                orchestratorScope.launch {
                    builtInSTTRecognizer.stopRecognition()
                    Log.d(
                        "STTOrchestrator",
                        "[VAD] Transitioning to VAD_MONITORING on silence detection"
                    )
                    transitionToVADMonitoring()
                }
            }
        }

        vadController.start()
        Log.d("STTOrchestrator", "[VAD] VAD monitoring started")
    }

    private fun transitionToRecoActive() {
        if (_currentState.value != STTState.VAD_MONITORING) {
            Log.d(
                "STTOrchestrator",
                "[VAD] Transition to RECO_ACTIVE skipped: not in VAD_MONITORING"
            )
            return
        }
        Log.d("STTOrchestrator", "[VAD] Transitioning to RECO_ACTIVE state")
        _currentState.value = STTState.RECO_ACTIVE
        _partialTranscribedText.value = "Speech Detected (VAD)"
        _rmsLevel.value = 0f

        orchestratorScope.launch {
            Log.d("STTOrchestrator", "[STT] Starting STT recognition with language uk-UA")
            builtInSTTRecognizer.startRecognition()
        }

        if (enableFallback) {
            Log.d("STTOrchestrator", "[VAD] Starting fallback timer for ${fallbackTimeoutMs}ms")
            fallbackJob?.cancel()
            fallbackJob = orchestratorScope.launch {
                delay(fallbackTimeoutMs)
                if (_currentState.value == STTState.RECO_ACTIVE) {
                    Log.d(
                        "STTOrchestrator",
                        "[VAD] Transitioning to VAD_MONITORING on fallback timeout"
                    )
                    transitionToVADMonitoring()
                }
            }
        } else {
            Log.d("STTOrchestrator", "[VAD] Fallback disabled, no timer started")
        }
    }

    private suspend fun transitionToVADMonitoring() {
        if (_currentState.value != STTState.RECO_ACTIVE) {
            Log.d(
                "STTOrchestrator",
                "[VAD] Transition to VAD_MONITORING skipped: not in RECO_ACTIVE"
            )
            return
        }
        Log.d("STTOrchestrator", "[VAD] Transitioning to VAD_MONITORING state")
        _currentState.value = STTState.VAD_MONITORING
        _partialTranscribedText.value = ""
        _rmsLevel.value = 0f
        vadController.start()
        Log.d("STTOrchestrator", "[VAD] VAD monitoring resumed")
    }

    fun destroy() {
        Log.d("STTOrchestrator", "[VAD] Destroying orchestrator")
        fallbackJob?.cancel()
        Log.d("STTOrchestrator", "[VAD] Fallback job cancelled")
        _currentState.value = STTState.RECO_FINISHED
        _partialTranscribedText.value = ""
        _transcribedText.value = ""
        orchestratorScope.launch {
            builtInSTTRecognizer.stopRecognition()
            Log.d("STTOrchestrator", "[STT] STT listening stopped")
        }
        vadController.destroy()
        Log.d("STTOrchestrator", "[VAD] VAD controller destroyed")
        orchestratorScope.cancel()
        Log.d("STTOrchestrator", "[VAD] Orchestrator scope cancelled")
    }
}
