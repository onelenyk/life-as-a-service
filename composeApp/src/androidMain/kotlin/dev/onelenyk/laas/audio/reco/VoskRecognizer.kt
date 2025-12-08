package dev.onelenyk.laas.audio.reco

import android.content.Context
import android.util.Log
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.SpeechStreamService
import org.vosk.android.StorageService
import org.json.JSONObject
import java.io.File
import java.io.IOException

@Deprecated("Use CloudSTTRecognizer for better accuracy", ReplaceWith("CloudSTTRecognizer"))
class VoskRecognizer(private val context: Context) : STTRecognizer, RecognitionListener {

    private var model: org.vosk.Model? = null
    private var speechService: SpeechService? = null
    private var recognizer: Recognizer? = null
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null
    private var errorListener: ((String) -> Unit)? = null

    override val isStreamBased: Boolean = true

    init {
        LibVosk.setLogLevel(LogLevel.INFO)
        Log.d("VoskRecognizer", "Initializing VoskRecognizer")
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

    override fun setModelLoadingProgressListener(listener: ((Float, String) -> Unit)?) {
    }

    private fun initModel() {
        Log.d("VoskRecognizer", "Loading asset model")
        loadAssetModel()
    }

    private fun loadAssetModel() {
        StorageService.unpack(
            context,
            "uk-model-sm",
            "model",
            { unpackedModel -> 
                model = unpackedModel
                Log.d("VoskRecognizer", "Model loaded successfully from assets")
            }) { exception ->
            Log.e("VoskRecognizer", "Failed to load model from assets", exception)
            exception.printStackTrace()
            errorListener?.invoke(exception.message ?: "Model unpack error")
        }
    }

    fun loadModelFromPath(path: String?, onSuccess: () -> Unit, onError: (Exception) -> Unit) {
        if (path.isNullOrBlank()) {
            val ex = IllegalArgumentException("Model path is null or blank")
            onError(ex)
            return
        }

        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) {
            val ex = IOException("Model directory not found or not a directory: $path")
            Log.e("VoskRecognizer", ex.message ?: "Invalid model directory")
            onError(ex)
            return
        }

        Log.d("VoskRecognizer", "Loading model from path: $path, children=${dir.list()?.joinToString()}" )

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
                val jsonResult = rec.result
                val text = parseVoskJson(jsonResult)
                Log.d("VoskRecognizer", "Final result: $text")
                resultListener?.invoke(text)
            } else {
                val jsonPartial = rec.partialResult
                val text = parseVoskJson(jsonPartial)
                if (text.isNotEmpty()) {
                    partialResultListener?.invoke(text)
                }
            }
        }
    }

    override fun stopRecognition() {
        recognizer?.let { rec ->
            val jsonResult = rec.finalResult
            val text = parseVoskJson(jsonResult)
            Log.d("VoskRecognizer", "Final result on stop: $text")
            if (text.isNotEmpty()) {
                resultListener?.invoke(text)
            }
        }
        recognizer?.close()
        recognizer = null
    }

    private fun parseVoskJson(json: String): String {
        return try {
            val jsonObject = JSONObject(json)
            if (jsonObject.has("text")) {
                jsonObject.optString("text", "")
            } else {
                jsonObject.optString("partial", "")
            }
        } catch (e: Exception) {
            Log.e("VoskRecognizer", "Failed to parse JSON: $json", e)
            ""
        }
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