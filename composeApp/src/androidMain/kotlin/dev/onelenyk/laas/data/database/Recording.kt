package dev.onelenyk.laas.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Represents a single audio recording with its transcription.
 * audioId (UUID) is the primary key, synced with backend.
 */
@Entity(tableName = "recordings")
data class Recording(
    @PrimaryKey 
    val audioId: String,                      // UUID as string
    val startTime: Long,                       // When recording started
    val endTime: Long? = null,                 // When recording ended
    val audioFilePath: String? = null,         // Local WAV file path
    val transcription: String? = null,         // Final transcription text
    val partialText: String? = null,           // Interim/partial text
    val durationMs: Long? = null,              // Audio duration in ms
    val state: String = RecordingState.RECORDING.name
)

enum class RecordingState {
    RECORDING,      // Currently recording audio
    TRANSCRIBING,   // Audio sent, waiting for transcription
    DONE,           // Transcription complete
    ERROR           // Error occurred
}
