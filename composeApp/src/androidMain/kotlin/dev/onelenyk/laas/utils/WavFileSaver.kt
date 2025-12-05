package dev.onelenyk.laas.utils

import android.content.Context
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WavFileSaver(private val context: Context) {
    private val tag = "WavFileSaver"
    private var randomAccessFile: RandomAccessFile? = null
    private var currentFile: File? = null
    private var dataSize = 0
    private val sampleRate = 16000
    private val channels = 1
    private val bitsPerSample = 16

    fun startRecording(): String? {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val fileName = "vad_recording_$timestamp.wav"
            // Save to app's external files dir so it's accessible
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            currentFile = File(dir, fileName)
            
            Log.d(tag, "Starting new recording: ${currentFile?.absolutePath}")
            
            randomAccessFile = RandomAccessFile(currentFile, "rw")
            
            // Write placeholder header
            writeWavHeader(0)
            dataSize = 0
            
            return currentFile?.absolutePath
        } catch (e: Exception) {
            Log.e(tag, "Error starting recording", e)
            return null
        }
    }

    fun appendAudio(audioData: ShortArray) {
        if (randomAccessFile == null) return
        
        try {
            val buffer = ByteBuffer.allocate(audioData.size * 2)
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            for (sample in audioData) {
                buffer.putShort(sample)
            }
            val bytes = buffer.array()
            randomAccessFile?.write(bytes)
            dataSize += bytes.size
        } catch (e: Exception) {
            Log.e(tag, "Error appending audio", e)
        }
    }

    fun stopRecording() {
        try {
            randomAccessFile?.let { raf ->
                // Update header with final size
                raf.seek(0)
                writeWavHeader(dataSize)
                raf.close()
                Log.d(tag, "Recording saved: ${currentFile?.absolutePath}, size: $dataSize bytes")
            }
        } catch (e: Exception) {
            Log.e(tag, "Error stopping recording", e)
        } finally {
            randomAccessFile = null
            currentFile = null
            dataSize = 0
        }
    }

    private fun writeWavHeader(totalAudioLen: Int) {
        val totalDataLen = totalAudioLen + 36
        val longSampleRate = sampleRate.toLong()
        val byteRate = (sampleRate * channels * bitsPerSample / 8).toLong()
        
        val header = ByteArray(44)
        
        header[0] = 'R'.code.toByte() // RIFF/WAVE header
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = (totalDataLen shr 8 and 0xff).toByte()
        header[6] = (totalDataLen shr 16 and 0xff).toByte()
        header[7] = (totalDataLen shr 24 and 0xff).toByte()
        
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        
        header[12] = 'f'.code.toByte() // 'fmt ' chunk
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        
        header[16] = 16 // 4 bytes: size of 'fmt ' chunk
        header[17] = 0
        header[18] = 0
        header[19] = 0
        
        header[20] = 1 // format = 1 (PCM)
        header[21] = 0
        
        header[22] = channels.toByte()
        header[23] = 0
        
        header[24] = (longSampleRate and 0xff).toByte()
        header[25] = (longSampleRate shr 8 and 0xff).toByte()
        header[26] = (longSampleRate shr 16 and 0xff).toByte()
        header[27] = (longSampleRate shr 24 and 0xff).toByte()
        
        header[28] = (byteRate and 0xff).toByte()
        header[29] = (byteRate shr 8 and 0xff).toByte()
        header[30] = (byteRate shr 16 and 0xff).toByte()
        header[31] = (byteRate shr 24 and 0xff).toByte()
        
        header[32] = (channels * bitsPerSample / 8).toByte() // block align
        header[33] = 0
        
        header[34] = bitsPerSample.toByte() // bits per sample
        header[35] = 0
        
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        
        header[40] = (totalAudioLen and 0xff).toByte()
        header[41] = (totalAudioLen shr 8 and 0xff).toByte()
        header[42] = (totalAudioLen shr 16 and 0xff).toByte()
        header[43] = (totalAudioLen shr 24 and 0xff).toByte()
        
        randomAccessFile?.write(header)
    }
}
