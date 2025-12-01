package dev.onelenyk.laas.data.model

import kotlinx.serialization.Serializable

@Serializable
data class VoskModel(
    val id: String,
    val name: String,
    val language: String,
    val languageCode: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    val description: String,
    val accuracy: String, // "Fast", "Good", "Best"
    val isDefault: Boolean = false
) {
    val sizeMB: Int
        get() = (sizeBytes / (1024 * 1024)).toInt()

    companion object {
        // Ukrainian Models
        val UKRAINIAN_SMALL = VoskModel(
            id = "vosk-model-small-uk-v3-small",
            name = "Ukrainian Small",
            language = "Ukrainian",
            languageCode = "uk",
            sizeBytes = 133 * 1024 * 1024L,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-uk-v3-small.zip",
            description = "Fast and accurate for most use cases",
            accuracy = "Good",
            isDefault = true
        )

        val UKRAINIAN_MEDIUM = VoskModel(
            id = "vosk-model-uk-v3",
            name = "Ukrainian Medium",
            language = "Ukrainian",
            languageCode = "uk",
            sizeBytes = 343 * 1024 * 1024L,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-uk-v3.zip",
            description = "Better accuracy, larger vocabulary",
            accuracy = "Best"
        )

        val UKRAINIAN_LGRAPH = VoskModel(
            id = "vosk-model-uk-v3-lgraph",
            name = "Ukrainian LGraph",
            language = "Ukrainian",
            languageCode = "uk",
            sizeBytes = 328 * 1024 * 1024L,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-uk-v3-lgraph.zip",
            description = "Alternative model with language graph",
            accuracy = "Best"
        )

        // English Models
        val ENGLISH_SMALL = VoskModel(
            id = "vosk-model-small-en-us-0.15",
            name = "English Small",
            language = "English (US)",
            languageCode = "en-US",
            sizeBytes = 40 * 1024 * 1024L,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            description = "Lightweight and fast",
            accuracy = "Fast"
        )

        val ENGLISH_MEDIUM = VoskModel(
            id = "vosk-model-en-us-0.22",
            name = "English Medium",
            language = "English (US)",
            languageCode = "en-US",
            sizeBytes = 1800 * 1024 * 1024L,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-en-us-0.22.zip",
            description = "High accuracy, large vocabulary",
            accuracy = "Best"
        )

        // All available models
        val ALL_MODELS = listOf(
            UKRAINIAN_SMALL,
            UKRAINIAN_MEDIUM,
            UKRAINIAN_LGRAPH,
            ENGLISH_SMALL,
            ENGLISH_MEDIUM
        )

        fun getById(id: String): VoskModel? = ALL_MODELS.find { it.id == id }
    }
}

enum class ModelStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
    ACTIVE,
    ERROR
}

data class ModelState(
    val model: VoskModel,
    val status: ModelStatus,
    val downloadProgress: Float = 0f,
    val errorMessage: String? = null
)
