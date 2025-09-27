package dev.onelenyk.laas.audio

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

class BuiltInSTTRecognizer(private val context: Context) : RecognitionListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var resultListener: ((String) -> Unit)? = null
    private var onSpeechStartListener: (() -> Unit)? = null
    private var onSpeechEndListener: (() -> Unit)? = null

    init {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer?.setRecognitionListener(this)
    }

    fun setResultListener(listener: (String) -> Unit) {
        resultListener = listener
    }



    fun startListening(
        language: String = "uk-UA",
        prompt: String? = null,
        maxResults: Int = 1,
        speechInputMinimumLengthMillis: Int = 15000,
        speechInputCompleteSilenceLengthMillis: Int = 3000,
        speechInputPossiblyCompleteSilenceLengthMillis: Int = 5000,
        webSearchOnly: Boolean = false,
        preferOffline: Boolean = false
    ) {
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
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, speechInputMinimumLengthMillis)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, speechInputCompleteSilenceLengthMillis)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, speechInputPossiblyCompleteSilenceLengthMillis)
            putExtra(RecognizerIntent.EXTRA_WEB_SEARCH_ONLY, webSearchOnly)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        }
        speechRecognizer?.startListening(intent)
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
    }

    fun destroy() {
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
    }

    override fun onError(error: Int) {
        val errorMessage = getErrorText(error)
        Log.e("BuiltInSTT", "Error: $error - $errorMessage")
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
        val text = matches?.get(0) ?: ""
        resultListener?.invoke(text)
        Log.d("BuiltInSTT", "Final result: $text")
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val text = matches?.get(0) ?: ""
        resultListener?.invoke(text) // Use same listener for partial/final
        Log.d("BuiltInSTT", "Partial result: $text")
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}
}