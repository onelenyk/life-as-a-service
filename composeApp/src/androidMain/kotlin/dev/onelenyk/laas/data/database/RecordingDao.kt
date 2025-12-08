package dev.onelenyk.laas.data.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recording: Recording)
    
    @Query("SELECT * FROM recordings WHERE audioId = :audioId")
    suspend fun getByAudioId(audioId: String): Recording?
    
    @Query("SELECT * FROM recordings ORDER BY startTime DESC")
    fun getAllRecordings(): Flow<List<Recording>>
    
    @Query("UPDATE recordings SET transcription = :text, state = :state WHERE audioId = :audioId")
    suspend fun updateTranscription(audioId: String, text: String, state: String)
    
    @Query("UPDATE recordings SET partialText = :text WHERE audioId = :audioId")
    suspend fun updatePartialText(audioId: String, text: String)
    
    @Query("UPDATE recordings SET endTime = :endTime, audioFilePath = :audioFilePath, durationMs = :durationMs, state = :state WHERE audioId = :audioId")
    suspend fun finishRecording(audioId: String, endTime: Long, audioFilePath: String?, durationMs: Long?, state: String)
    
    @Delete
    suspend fun delete(recording: Recording)
    
    @Query("DELETE FROM recordings WHERE audioId = :audioId")
    suspend fun deleteByAudioId(audioId: String)
    
    @Query("DELETE FROM recordings")
    suspend fun deleteAll()
}
