package dev.onelenyk.laas.data.state

/**
 * Voice recognition process states
 */
enum class VoiceRecognitionState {
    IDLE,               // Not active
    LISTENING,          // VAD active, waiting for speech
    SPEECH_DETECTED,    // Speech found, actively recording
    SILENCE_DETECTED,   // Speech ended, processing starts
    ERROR               // Generic error with message
}

/**
 * File/Transcription status states
 */
enum class TranscriptionFileStatus {
    RECORDING,          // Currently recording (new item shown)
    LOCALLY_SAVED,      // Audio saved locally after recording
    TRANSCRIBING,       // Being processed by server
    RESULT,             // Final transcription available
    ERROR               // Something failed
}

/**
 * Combined UI state for transcription
 */
data class TranscriptionUIState(
    val voiceState: VoiceRecognitionState = VoiceRecognitionState.IDLE,
    val fileStatus: TranscriptionFileStatus? = null,
    val currentText: String = "",
    val partialText: String = "",
    val duration: Long = 0L,
    val errorMessage: String? = null,
    val isTranscribing: Boolean = false
)
