package dev.onelenyk.laas.ui.screens

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.onelenyk.laas.data.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VoskModelSetupViewModel(
    private val modelManager: ModelManager,
    private val modelDownloader: ModelDownloader,
    // private val voskRecognizer: VoskRecognizer // Removed as Vosk is deprecated
) : ViewModel() {

    private val _modelStates = MutableStateFlow<List<ModelState>>(emptyList())
    val modelStates: StateFlow<List<ModelState>> = _modelStates.asStateFlow()

    private val _activeModelId = MutableStateFlow<String?>(null)
    val activeModelId: StateFlow<String?> = _activeModelId.asStateFlow()

    init {
        initializeModelStates()
    }

    private fun initializeModelStates() {
        val states = VoskModel.ALL_MODELS.map { model ->
            val isDownloaded = modelManager.isModelDownloaded(model.id)
            val status = when {
                isDownloaded -> ModelStatus.DOWNLOADED
                else -> ModelStatus.NOT_DOWNLOADED
            }
            ModelState(model, status)
        }
        _modelStates.value = states
        
        // Set default active model (first downloaded or default)
        val defaultModel = states.find { it.model.isDefault && it.status == ModelStatus.DOWNLOADED }
        _activeModelId.value = defaultModel?.model?.id
    }

    fun downloadModel(model: VoskModel) {
        Log.d("VoskModelSetupVM", "Starting download for ${model.name}")
        
        updateModelState(model.id) { it.copy(status = ModelStatus.DOWNLOADING, downloadProgress = 0f) }

        viewModelScope.launch {
            modelDownloader.downloadModel(
                url = model.downloadUrl,
                modelName = model.id,
                onProgress = { progress ->
                    updateModelState(model.id) { 
                        it.copy(downloadProgress = progress) 
                    }
                },
                onSuccess = { file ->
                    Log.d("VoskModelSetupVM", "Download successful: ${file.absolutePath}")
                    updateModelState(model.id) { 
                        it.copy(status = ModelStatus.DOWNLOADED, downloadProgress = 1f) 
                    }
                },
                onError = { exception ->
                    Log.e("VoskModelSetupVM", "Download failed", exception)
                    updateModelState(model.id) { 
                        it.copy(
                            status = ModelStatus.ERROR,
                            errorMessage = exception.message ?: "Download failed"
                        ) 
                    }
                }
            )
        }
    }

    fun activateModel(model: VoskModel) {
        Log.d("VoskModelSetupVM", "Activating model: ${model.name} - DISABLED (Vosk deprecated)")
        
        // voskRecognizer.loadModelFromPath(
        //     modelPath,
        //     onSuccess = {
        //         Log.d("VoskModelSetupVM", "Model activated successfully")
        //         
        //         // Update old active model to DOWNLOADED
        //         _activeModelId.value?.let { oldId ->
        //             updateModelState(oldId) { it.copy(status = ModelStatus.DOWNLOADED) }
        //         }
        //         
        //         // Update new active model to ACTIVE
        //         updateModelState(model.id) { it.copy(status = ModelStatus.ACTIVE) }
        //         _activeModelId.value = model.id
        //     },
        //     onError = { exception ->
        //         Log.e("VoskModelSetupVM", "Failed to activate model", exception)
        //         updateModelState(model.id) { 
        //             it.copy(
        //                 status = ModelStatus.ERROR,
        //                 errorMessage = "Failed to load model: ${exception.message}"
        //             ) 
        //         }
        //     }
        // )
        
        updateModelState(model.id) { 
            it.copy(
                status = ModelStatus.ERROR,
                errorMessage = "Model activation disabled (Vosk deprecated)"
            ) 
        }
    }

    fun deleteModel(model: VoskModel) {
        Log.d("VoskModelSetupVM", "Deleting model: ${model.name}")
        
        if (model.id == _activeModelId.value) {
            Log.w("VoskModelSetupVM", "Cannot delete active model")
            return
        }

        val deleted = modelManager.deleteModel(model.id)
        if (deleted) {
            updateModelState(model.id) { it.copy(status = ModelStatus.NOT_DOWNLOADED) }
        }
    }

    private fun updateModelState(modelId: String, update: (ModelState) -> ModelState) {
        _modelStates.value = _modelStates.value.map { state ->
            if (state.model.id == modelId) update(state) else state
        }
    }
}
