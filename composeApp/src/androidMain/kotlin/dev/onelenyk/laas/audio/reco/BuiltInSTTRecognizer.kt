package dev.onelenyk.laas.audio.reco

import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Deprecated("Use CloudSTTRecognizer for real-time transcription", ReplaceWith("CloudSTTRecognizer"))
class BuiltInSTTRecognizer(private val context: Context) : STTRecognizer, RecognitionListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null
    private var errorListener: ((String) -> Unit)? = null

    override val isStreamBased: Boolean = false

    init {
        initRecognizer()
    }

    private fun initRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer?.setRecognitionListener(this)
        } else {
            Log.e("BuiltInSTT", "Speech Recognition not available on this device")
        }
    }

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

    }

    override fun startRecognition(): Boolean {
        if (speechRecognizer == null) {
            initRecognizer()
            if (speechRecognizer == null) return false
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uk-UA") // Default to Ukrainian as per project
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        GlobalScope.launch(Dispatchers.Main) {
            try {
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                e.printStackTrace()
                errorListener?.invoke(e.message ?: "Start listening failed")
            }
        }
        return true
    }

    override fun stopRecognition() {
        GlobalScope.launch(Dispatchers.Main) {
            speechRecognizer?.stopListening()
        }
    }

    override fun acceptWaveForm(buffer: ShortArray) {
        // No-op for Built-in recognizer (Exclusive Mic)
    }

    override fun destroy() {
        GlobalScope.launch(Dispatchers.Main) {
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
    }

    // RecognitionListener implementations
    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}

    override fun onError(error: Int) {
        val errorMessage = getErrorText(error)
        Log.e("BuiltInSTT", "Error: $error - $errorMessage")
        errorListener?.invoke(errorMessage)
    }

    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) {
            resultListener?.invoke(matches[0])
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) {
            partialResultListener?.invoke(matches[0])
        }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    private fun getErrorText(errorCode: Int): String {
        return when (errorCode) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
            SpeechRecognizer.ERROR_CLIENT -> "Client side error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
            SpeechRecognizer.ERROR_NETWORK -> "Network error"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
            SpeechRecognizer.ERROR_NO_MATCH -> "No match"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
            SpeechRecognizer.ERROR_SERVER -> "Server error"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input"
            else -> "Unknown error"
        }
    }
}