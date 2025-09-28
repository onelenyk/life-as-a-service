package dev.onelenyk.laas.audio.reco

import android.app.Application
import android.content.Context
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.SpeechStreamService
import org.vosk.android.StorageService
import java.io.IOException

class VoskRecognizer(private val applicationContext: Context) : RecognitionListener {

    private var model: org.vosk.Model? = null
    private var speechService: SpeechService? = null
    private var speechStreamService: SpeechStreamService? = null
    private var resultListener: ((String) -> Unit)? = null

    init {
        LibVosk.setLogLevel(LogLevel.INFO)
        initModel()
    }

    fun setResultListener(listener: (String) -> Unit) {
        this.resultListener = listener
    }

    private fun initModel() {
        loadAssetModel()
    }

    private fun loadAssetModel() {
        StorageService.unpack(
            applicationContext,
            "uk-model-sm",
            "model",
            { unpackedModel -> model = unpackedModel }) { exception ->
            exception.printStackTrace()
        }
    }

    fun loadModelFromPath(path: String?, onSuccess: () -> Unit, onError: (Exception) -> Unit) {
        stopRecognition()
        model?.close()

        try {
            model = org.vosk.Model(path)
            onSuccess()
        } catch (e: IOException) {
            e.printStackTrace()
            onError(e)
        }
    }

    fun startRecognition() {
        if (model == null) {
            // Model not ready, handle this case
            return
        }
        try {
            val rec = Recognizer(model, 16000.0f)
            speechService = SpeechService(rec, 16000.0f)
            speechService?.startListening(this)
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    fun stopRecognition() {
        speechService?.stop()
        speechService = null
    }

    fun destroy() {
        speechService?.stop();
        speechService?.shutdown();

        speechStreamService?.stop()
    }

    override fun onResult(hypothesis: String?) {
        hypothesis?.let { resultListener?.invoke(it) }
    }

    override fun onPartialResult(hypothesis: String?) {
        hypothesis?.let { resultListener?.invoke(it) }
    }

    override fun onFinalResult(hypothesis: String?) {
        hypothesis?.let { resultListener?.invoke(it) }
    }

    override fun onError(exception: Exception?) {
        exception?.printStackTrace()
    }

    override fun onTimeout() {
        // Handle timeout
    }
}