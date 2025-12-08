package dev.onelenyk.laas.data.repository

import dev.onelenyk.laas.data.database.AppDatabase
import dev.onelenyk.laas.data.database.Recording
import dev.onelenyk.laas.data.database.RecordingState
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class RecordingRepository(private val database: AppDatabase) {
    private val recordingDao = database.recordingDao()

    /**
     * Create a new recording when audio capture starts.
     */
    suspend fun startRecording(audioId: UUID): Recording {
        val recording = Recording(
            audioId = audioId.toString(),
            startTime = System.currentTimeMillis(),
            state = RecordingState.RECORDING.name
        )
        recordingDao.upsert(recording)
        return recording
    }

    /**
     * Update recording when audio capture ends.
     */
    suspend fun finishRecording(
        audioId: UUID,
        audioFilePath: String?,
        durationMs: Long?
    ) {
        recordingDao.finishRecording(
            audioId = audioId.toString(),
            endTime = System.currentTimeMillis(),
            audioFilePath = audioFilePath,
            durationMs = durationMs,
            state = RecordingState.TRANSCRIBING.name
        )
    }

    /**
     * Update partial transcription text.
     */
    suspend fun updatePartialText(audioId: UUID, text: String) {
        recordingDao.updatePartialText(audioId.toString(), text)
    }

    /**
     * Update final transcription and mark as done.
     */
    suspend fun updateTranscription(audioId: UUID, text: String) {
        recordingDao.updateTranscription(
            audioId = audioId.toString(),
            text = text,
            state = RecordingState.DONE.name
        )
    }

    /**
     * Mark recording as error.
     */
    suspend fun markError(audioId: UUID, errorText: String?) {
        recordingDao.updateTranscription(
            audioId = audioId.toString(),
            text = errorText ?: "Error",
            state = RecordingState.ERROR.name
        )
    }

    /**
     * Get recording by audioId.
     */
    suspend fun getByAudioId(audioId: UUID): Recording? {
        return recordingDao.getByAudioId(audioId.toString())
    }

    /**
     * Get all recordings ordered by start time.
     */
    fun getAllRecordings(): Flow<List<Recording>> = recordingDao.getAllRecordings()

    /**
     * Delete a recording.
     */
    suspend fun delete(audioId: UUID) {
        recordingDao.deleteByAudioId(audioId.toString())
    }

    /**
     * Delete all recordings.
     */
    suspend fun deleteAll() {
        recordingDao.deleteAll()
    }
}
