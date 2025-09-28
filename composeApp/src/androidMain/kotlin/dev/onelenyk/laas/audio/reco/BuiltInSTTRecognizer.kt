package dev.onelenyk.laas.audio.reco

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BuiltInSTTRecognizer(private val context: Context) : RecognitionListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var onResultListener: ((String) -> Unit)? = null
    private var onPartialResultListener: ((String) -> Unit)? = null
    private var onSpeechStartListener: (() -> Unit)? = null
    private var onSpeechEndListener: (() -> Unit)? = null
    private var onErrorListener: ((Int) -> Unit)? = null

    @Volatile
    private var _isListening: Boolean = false

    init {
        // SpeechRecognizer.createSpeechRecognizer must be called on the main thread
        // We'll initialize it lazily or ensure it's called from the main thread when needed.
        // For now, we'll keep it in init and assume init is called on main thread or handle it later.
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer?.setRecognitionListener(this)
    }

    fun setOnResultListener(listener: (String) -> Unit) {
        onResultListener = listener
    }

    fun setOnPartialResultListener(listener: (String) -> Unit) {
        onPartialResultListener = listener
    }

    fun setOnSpeechStartListener(listener: () -> Unit) {
        onSpeechStartListener = listener
    }

    fun setOnSpeechEndListener(listener: () -> Unit) {
        onSpeechEndListener = listener
    }

    fun setOnErrorListener(listener: (Int) -> Unit) {
        onErrorListener = listener
    }

    suspend fun startListening(
        language: String = "uk-UA",
        prompt: String? = null,
        maxResults: Int = 1,
        speechInputMinimumLengthMillis: Int = 5000,
        speechInputCompleteSilenceLengthMillis: Int = 4000,
        speechInputPossiblyCompleteSilenceLengthMillis: Int = 3000,
        webSearchOnly: Boolean = false,
        preferOffline: Boolean = false
    ) = withContext(Dispatchers.Main) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)

            prompt?.let { putExtra(RecognizerIntent.EXTRA_PROMPT, it) }
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, maxResults)
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                speechInputMinimumLengthMillis
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                speechInputCompleteSilenceLengthMillis
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                speechInputPossiblyCompleteSilenceLengthMillis
            )
            putExtra(RecognizerIntent.EXTRA_WEB_SEARCH_ONLY, webSearchOnly)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        }
        speechRecognizer?.startListening(intent)
        _isListening = true
        Log.d("BuiltInSTT", "Recognition started")
    }

    suspend fun stopListening() = withContext(Dispatchers.Main) {
        speechRecognizer?.stopListening()
        _isListening = false
        Log.d("BuiltInSTT", "Recognition stopped")
    }

    fun isListening(): Boolean = _isListening

    suspend fun destroy() = withContext(Dispatchers.Main) {
        speechRecognizer?.destroy()
    }

    // RecognitionListener implementations
    override fun onReadyForSpeech(params: Bundle?) {
        Log.d("BuiltInSTT", "Ready for speech")
    }

    override fun onBeginningOfSpeech() {
        Log.d("BuiltInSTT", "Beginning of speech")
        onSpeechStartListener?.invoke()
    }

    override fun onRmsChanged(rmsdB: Float) {}

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        Log.d("BuiltInSTT", "End of speech")
        onSpeechEndListener?.invoke()
    }

    override fun onError(error: Int) {
        val errorMessage = getErrorText(error)
        Log.e("BuiltInSTT", "Error: $error - $errorMessage")
        this._isListening = false
        onErrorListener?.invoke(error)
    }

    private fun getErrorText(errorCode: Int): String {
        val message: String
        when (errorCode) {
            SpeechRecognizer.ERROR_AUDIO -> message = "Audio recording error"
            SpeechRecognizer.ERROR_CLIENT -> message = "Other client side errors"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> message = "Insufficient permissions"
            SpeechRecognizer.ERROR_NETWORK -> message = "Network related errors"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> message = "Network operation timed out"
            SpeechRecognizer.ERROR_NO_MATCH -> message = "No recognition result matched"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> message =
                "SpeechRecognizer service is currently busy"

            SpeechRecognizer.ERROR_SERVER -> message = "Server side errors"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> message = "No speech input"
            else -> message = "Unknown speech recognition error"
        }
        return message
    }

    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val text = matches?.getOrNull(0) ?: ""
        onResultListener?.invoke(text)
        Log.d("BuiltInSTT", "Final result: $text")
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val text = matches?.getOrNull(0) ?: ""
        onPartialResultListener?.invoke(text)
        Log.d("BuiltInSTT", "Partial result: $text")
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}
}