package dev.onelenyk.laas.audio.reco

import android.content.Context
import android.util.Log
import io.github.givimad.whisperjni.WhisperContext
import io.github.givimad.whisperjni.WhisperFullParams
import io.github.givimad.whisperjni.WhisperJNI
import io.github.givimad.whisperjni.WhisperSamplingStrategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Paths

@Deprecated("Use CloudSTTRecognizer for better performance", ReplaceWith("CloudSTTRecognizer"))
class WhisperRecognizer(private val context: Context) : STTRecognizer {

    private var whisperJNI: WhisperJNI? = null
    private var whisperContext: WhisperContext? = null
    private var resultListener: ((String) -> Unit)? = null
    private var partialResultListener: ((String) -> Unit)? = null
    private var errorListener: ((String) -> Unit)? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private var recognitionJob: Job? = null
    private val audioBuffer = mutableListOf<Float>()
    private var isRecognizing = false

    override val isStreamBased: Boolean = true

    init {
        initWhisper()
    }

    private fun initWhisper() {
        scope.launch {
            try {
                WhisperJNI.loadLibrary()
                whisperJNI = WhisperJNI()
                val modelPath = copyAssetToCache(context, "models/ggml-tiny.bin")
                whisperContext = whisperJNI?.init(Paths.get(modelPath.absolutePath))
                if (whisperContext == null) {
                    withContext(Dispatchers.Main) {
                        errorListener?.invoke("Failed to initialize Whisper context")
                    }
                } else {
                    Log.d("WhisperRecognizer", "Whisper initialized successfully")
                }
            } catch (e: Exception) {
                Log.e("WhisperRecognizer", "Error initializing Whisper", e)
                withContext(Dispatchers.Main) {
                    errorListener?.invoke("Error initializing Whisper: ${e.message}")
                }
            }
        }
    }

    private fun copyAssetToCache(context: Context, assetPath: String): File {
        val file = File(context.cacheDir, File(assetPath).name)
        if (!file.exists()) {
            context.assets.open(assetPath).use { inputStream ->
                FileOutputStream(file).use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
        }
        return file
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
        // No-op for now as we load from assets
    }

    override fun startRecognition(): Boolean {
        if (whisperContext == null || whisperJNI == null) {
            Log.e("WhisperRecognizer", "Whisper not initialized")
            return false
        }
        isRecognizing = true
        audioBuffer.clear()
        return true
    }

    override fun stopRecognition() {
        if (!isRecognizing) return
        isRecognizing = false
        processAudioBuffer()
    }

    override fun acceptWaveForm(buffer: ShortArray) {
        if (!isRecognizing) return
        // Convert ShortArray (16-bit PCM) to FloatArray (normalized -1.0 to 1.0)
        val floatBuffer = FloatArray(buffer.size)
        for (i in buffer.indices) {
            floatBuffer[i] = buffer[i] / 32768.0f
        }
        synchronized(audioBuffer) {
            audioBuffer.addAll(floatBuffer.toList())
        }
    }

    private fun processAudioBuffer() {
        scope.launch {
            val jni = whisperJNI ?: return@launch
            val ctx = whisperContext ?: return@launch
            
            val samples: FloatArray
            synchronized(audioBuffer) {
                samples = audioBuffer.toFloatArray()
                audioBuffer.clear()
            }

            if (samples.isEmpty()) return@launch

            try {
                val params = WhisperFullParams(WhisperSamplingStrategy.GREEDY)
                params.language = "uk"
                params.printRealtime = false
                params.printProgress = false
                
                // Run full processing
                val result = jni.full(ctx, params, samples, samples.size)
                if (result != 0) {
                     withContext(Dispatchers.Main) {
                        errorListener?.invoke("Whisper processing failed with code $result")
                    }
                    return@launch
                }

                val numSegments = jni.fullNSegments(ctx)
                val sb = StringBuilder()
                for (i in 0 until numSegments) {
                    val text = jni.fullGetSegmentText(ctx, i)
                    sb.append(text)
                }
                val fullText = sb.toString().trim()
                
                withContext(Dispatchers.Main) {
                    Log.d("WhisperRecognizer", "Result: $fullText")
                    resultListener?.invoke(fullText)
                }

            } catch (e: Exception) {
                 Log.e("WhisperRecognizer", "Error processing audio", e)
                 withContext(Dispatchers.Main) {
                    errorListener?.invoke("Error processing audio: ${e.message}")
                }
            }
        }
    }

    override fun destroy() {
        whisperContext?.let { ctx ->
            whisperJNI?.free(ctx)
        }
        whisperContext = null
        whisperJNI = null
    }
}
