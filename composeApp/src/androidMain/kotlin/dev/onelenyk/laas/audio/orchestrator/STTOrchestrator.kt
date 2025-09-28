package dev.onelenyk.laas.audio.orchestrator

import android.util.Log
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.onelenyk.laas.audio.reco.BuiltInSTTRecognizer
import dev.onelenyk.laas.audio.vad.VADController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class STTOrchestrator(
    private val builtInSTTRecognizer: BuiltInSTTRecognizer,
    private val vadController: VADController
) {
    private val _currentState = MutableValue(STTState.VAD_MONITORING)
    val currentState: Value<STTState> = _currentState

    private val _transcribedText = MutableValue("")
    val transcribedText: Value<String> = _transcribedText

    private val _partialTranscribedText = MutableValue("")
    val partialTranscribedText: Value<String> = _partialTranscribedText

    private val orchestratorScope = CoroutineScope(Dispatchers.Main)

    fun start() {
        _currentState.value = STTState.VAD_MONITORING
        Log.d("STTOrchestrator", "Starting in VAD_MONITORING state")
        builtInSTTRecognizer.setOnResultListener { text ->
            _transcribedText.value = text
            orchestratorScope.launch {
                delay(100)
                transitionToVADMonitoring()
            }
        }
        builtInSTTRecognizer.setOnPartialResultListener { text ->
            _partialTranscribedText.value = text
        }
        builtInSTTRecognizer.setOnErrorListener {
            orchestratorScope.launch {
                delay(100)
                transitionToVADMonitoring()
            }
        }
        builtInSTTRecognizer.setOnSpeechStartListener {
            // Handled by state machine
        }
        builtInSTTRecognizer.setOnSpeechEndListener {
            // This is a fallback, as onResults and onError are more reliable
            //    transitionToVADMonitoring()
        }

        vadController.onSpeechDetected = {
            if (_currentState.value == STTState.VAD_MONITORING) {
                transitionToRecoActive()
            }
        }

        vadController.onSilenceDetected = {
            orchestratorScope.launch {
                if (_currentState.value == STTState.RECO_ACTIVE) {
                    builtInSTTRecognizer.stopListening()
                }
            }
        }

        vadController.start()
    }

    private fun transitionToRecoActive() {
        if (_currentState.value != STTState.VAD_MONITORING) return
        _currentState.value = STTState.RECO_ACTIVE
        // VADController's onSpeechDetected already stops the VAD
        orchestratorScope.launch {
            builtInSTTRecognizer.startListening(language = "uk-UA")
        }
        Log.d("STTOrchestrator", "Transitioned to RECO_ACTIVE")
    }

    private suspend fun transitionToVADMonitoring() {
        if (_currentState.value != STTState.RECO_ACTIVE) return
        _currentState.value = STTState.VAD_MONITORING
        vadController.start() // Resume VAD
        Log.d("STTOrchestrator", "Transitioned to VAD_MONITORING")
    }

    fun destroy() {
        _currentState.value = STTState.RECO_FINISHED // Force cleanup
        vadController.destroy()
        orchestratorScope.launch { builtInSTTRecognizer.stopListening() }
        orchestratorScope.cancel()
        Log.d("STTOrchestrator", "Destroyed")
    }
}
