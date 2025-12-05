package dev.onelenyk.laas.data.repository

import dev.onelenyk.laas.data.database.AppDatabase
import dev.onelenyk.laas.data.database.Transcription
import kotlinx.coroutines.flow.Flow

class TranscriptionRepository(private val database: AppDatabase) {
    private val transcriptionDao = database.transcriptionDao()

    suspend fun insertTranscription(
        text: String, 
        state: String = "SUCCESS", 
        audioFilePath: String? = null,
        partialText: String? = null
    ): Long {
        val entity = Transcription(
            text = text, 
            state = state, 
            timestamp = System.currentTimeMillis(),
            audioFilePath = audioFilePath,
            partialText = partialText
        )
        return transcriptionDao.insert(entity)
    }

    suspend fun updateTranscription(
        id: Long, 
        text: String? = null, 
        state: String? = null,
        partialText: String? = null
    ) {
        val existing = transcriptionDao.getById(id) ?: return
        val updated = existing.copy(
            text = text ?: existing.text,
            state = state ?: existing.state,
            partialText = partialText ?: existing.partialText
        )
        transcriptionDao.update(updated)
    }

    fun getAllTranscriptions(): Flow<List<Transcription>> = transcriptionDao.getAllTranscriptions()

    suspend fun deleteAll() {
        transcriptionDao.deleteAll()
    }
}
