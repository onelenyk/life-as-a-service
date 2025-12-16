package dev.onelenyk.laas.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.onelenyk.laas.data.model.ModelDownloader
import dev.onelenyk.laas.data.model.ModelManager
import kotlinx.coroutines.launch
import java.io.File

class ModelManagementViewModel(
    private val modelManager: ModelManager,
    private val modelDownloader: ModelDownloader,
    // private val voskRecognizer: VoskRecognizer // Removed as Vosk is deprecated
) : ViewModel() {

    var modelUrl by mutableStateOf("")
        private set

    var downloadProgress by mutableStateOf(0f)
        private set

    var downloadStatus by mutableStateOf("Idle")
        private set

    var currentModelPath: String? by mutableStateOf(null)
        private set

    init {
        // Plain interface - no init logic
    }

    fun onModelUrlChange(newUrl: String) {
        modelUrl = newUrl
    }

    fun downloadModel(modelName: String) {
        if (modelUrl.isBlank()) {
            downloadStatus = "Error: Model URL cannot be empty"
            return
        }

        downloadStatus = "Downloading..."
        downloadProgress = 0f

        viewModelScope.launch {
            modelDownloader.downloadModel(
                url = modelUrl,
                modelName = modelName,
                onProgress = { progress ->
                    downloadProgress = progress
                },
                onSuccess = { file ->
                    downloadStatus = "Download Complete: ${file.name}"
                    currentModelPath = file.absolutePath
                    loadModel(file.absolutePath)
                },
                onError = { exception ->
                    downloadStatus = "Download Failed: ${exception.localizedMessage}"
                }
            )
        }
    }

    fun loadModel(path: String?) {
        if (path == null) {
            // Logic to re-initialize with asset model
            // voskRecognizer.loadModelFromPath(null, onSuccess = {
            //     currentModelPath = "uk-model-sm"
            //     downloadStatus = "Loaded default asset model"
            // }, onError = {
            //     downloadStatus = "Failed to load default asset model: ${it.localizedMessage}"
            // })
            downloadStatus = "Model loading disabled (Vosk deprecated)"
        } else {
            // voskRecognizer.loadModelFromPath(path, onSuccess = {
            //     currentModelPath = path
            //     downloadStatus = "Loaded model from: ${path}"
            // }, onError = {
            //     downloadStatus = "Failed to load model from path: ${it.localizedMessage}"
            // })
            downloadStatus = "Model loading disabled (Vosk deprecated)"
        }
    }

    fun useDefaultModel() {
        loadModel(null)
    }

    fun loadDownloadedModel(modelName: String) {
        if (modelManager.isModelDownloaded(modelName)) {
            val path = modelManager.getModelPath(modelName)
            loadModel(path)
        } else {
            downloadStatus = "Error: Model '$modelName' not found locally."
        }
    }
}