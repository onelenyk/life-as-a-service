package dev.onelenyk.laas.data.repository

import dev.onelenyk.laas.data.database.Transcription
import dev.onelenyk.laas.data.database.TranscriptionDao
import kotlinx.coroutines.flow.Flow

class TranscriptionRepository(private val transcriptionDao: TranscriptionDao) {
    val allTranscriptions: Flow<List<Transcription>> = transcriptionDao.getAll()

    suspend fun insert(transcription: Transcription) {
        transcriptionDao.insert(transcription)
    }
}
