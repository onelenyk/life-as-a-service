package dev.onelenyk.laas.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transcriptions")
data class Transcription(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val text: String,
    val partialText: String? = null,
    val audioFilePath: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val state: String = "SUCCESS" // e.g., "SUCCESS", "ERROR", "RECORDING"
)
