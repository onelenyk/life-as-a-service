package dev.onelenyk.laas.data.model

import android.app.Application
import java.io.File

class ModelManager(private val application: Application) {

    fun getModelsDirectory(): File {
        val modelsDir = File(application.filesDir, "vosk_models")
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }
        return modelsDir
    }

    fun getModelPath(modelName: String): String {
        return File(getModelsDirectory(), modelName).absolutePath
    }

    fun isModelDownloaded(modelName: String): Boolean {
        return File(getModelsDirectory(), modelName).exists()
    }

    fun deleteModel(modelName: String): Boolean {
        return File(getModelsDirectory(), modelName).deleteRecursively()
    }
}