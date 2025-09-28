package dev.onelenyk.laas.audio.buffer

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import kotlinx.coroutines.*

@SuppressLint("MissingPermission")
class AudioRecorder(
    private val context: Context,
    private val audioBuffer: AudioBuffer,
    private val permissionData: PermissionData
) {

    private var audioRecord: AudioRecord? = null
    @Volatile
    private var isRecording = false
    private val recordingScope = CoroutineScope(Dispatchers.IO)
    private var recordingJob: Job? = null

    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    fun startRecording() {
        if (isRecording) {
            Log.w("AudioRecorder", "Recording is already in progress")
            return
        }

        if (permissionData.permissionStatus.value != PermissionStatus.GRANTED) {
            Log.e("AudioRecorder", "Audio recording permission not granted")
            return
        }

        val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        if (bufferSize == AudioRecord.ERROR || bufferSize == AudioRecord.ERROR_BAD_VALUE) {
            Log.e("AudioRecorder", "AudioRecord.getMinBufferSize failed")
            return
        }

        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            audioFormat,
            bufferSize
        )

        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            Log.e("AudioRecorder", "AudioRecord initialization failed")
            audioRecord?.release()
            audioRecord = null
            return
        }

        audioRecord?.startRecording()
        isRecording = true
        Log.d("AudioRecorder", "Recording started")

        recordingJob = recordingScope.launch {
            val shortBuffer = ShortArray(bufferSize / 2) // Divide by 2 because 16-bit PCM uses 2 bytes per sample
            while (isActive) {
                val readSize = audioRecord?.read(shortBuffer, 0, shortBuffer.size) ?: 0
                if (readSize > 0) {
                    audioBuffer.write(shortBuffer.copyOf(readSize))
                }
            }
        }
    }

    fun stopRecording() {
        if (!isRecording) {
            Log.w("AudioRecorder", "Recording is not in progress")
            return
        }

        isRecording = false
        recordingJob?.cancel()
        recordingJob = null

        audioRecord?.let {
            if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                it.stop()
            }
            it.release()
            audioRecord = null
            Log.d("AudioRecorder", "Recording stopped")
        }
    }

    fun isRecording(): Boolean = isRecording
}
