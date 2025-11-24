package dev.onelenyk.laas.audio.reco

import android.content.Context
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.SpeechStreamService
import org.vosk.android.StorageService
import java.io.IOException

class VoskRecognizer(private val applicationContext: Context) : STTRecognizer, RecognitionListener {

    private var model: org.vosk.Model? = null
    private var speechService: SpeechService? = null
    private var recognizer: Recognizer? = null
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null
    private var errorListener: ((String) -> Unit)? = null

    override val isStreamBased: Boolean = true

    init {
        LibVosk.setLogLevel(LogLevel.INFO)
        initModel()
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
            errorListener?.invoke(exception.message ?: "Model unpack error")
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

    // --- Stream Mode (Push Audio) ---
    override fun startRecognition(): Boolean {
        if (model == null) return false
        try {
            recognizer = Recognizer(model, 16000.0f)
            return true
        } catch (e: IOException) {
            e.printStackTrace()
            errorListener?.invoke(e.message ?: "Recognizer init error")
            return false
        }
    }

    override fun acceptWaveForm(buffer: ShortArray) {
        recognizer?.let { rec ->
            if (rec.acceptWaveForm(buffer, buffer.size)) {
                resultListener?.invoke(rec.result)
            } else {
                partialResultListener?.invoke(rec.partialResult)
            }
        }
    }

    override fun stopRecognition() {
        recognizer?.let { rec ->
            resultListener?.invoke(rec.finalResult)
        }
        recognizer?.close()
        recognizer = null
    }

    override fun destroy() {
        stopRecognition()
        speechService?.shutdown()
        model?.close()
    }

    // Legacy RecognitionListener methods (unused in Stream mode but kept for interface)
    override fun onResult(hypothesis: String?) {}
    override fun onPartialResult(hypothesis: String?) {}
    override fun onFinalResult(hypothesis: String?) {}
    override fun onError(exception: Exception?) {}
    override fun onTimeout() {}
}