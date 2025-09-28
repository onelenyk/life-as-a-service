package dev.onelenyk.laas.data.model

// Plain interface - no implementation
interface ModelDownloader {
    suspend fun downloadModel(
        url: String,
        modelName: String,
        onProgress: (Float) -> Unit,
        onSuccess: (java.io.File) -> Unit,
        onError: (Exception) -> Unit
    )
}