package dev.onelenyk.laas.data.repository

import dev.onelenyk.laas.data.database.AppDatabase
import dev.onelenyk.laas.data.database.Transcription
import kotlinx.coroutines.flow.Flow

class TranscriptionRepository(private val database: AppDatabase) {
    private val transcriptionDao = database.transcriptionDao()

    suspend fun insertTranscription(text: String, state: String = "SUCCESS") {
        val entity = Transcription(text = text, state = state, timestamp = System.currentTimeMillis())
        transcriptionDao.insert(entity)
    }

    fun getAllTranscriptions(): Flow<List<Transcription>> = transcriptionDao.getAllTranscriptions()

    suspend fun deleteAll() {
        transcriptionDao.deleteAll()
    }
}
