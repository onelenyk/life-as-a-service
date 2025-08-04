package dev.onelenyk.laas.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import kotlin.concurrent.thread

@SuppressLint("MissingPermission")
class AudioRecorder(
    private val context: Context,
    private val audioBuffer: AudioBuffer,
    private val permissionData: PermissionData
) {

    private var audioRecord: AudioRecord? = null
    private var isRecording = false
    private var recordingThread: Thread? = null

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
        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            audioFormat,
            bufferSize
        )

        audioRecord?.let {
            it.startRecording()
            isRecording = true
            Log.d("AudioRecorder", "Recording started")

            recordingThread = thread(start = true) {
                while (isRecording) {
                    val buffer = ByteArray(bufferSize)
                    val readSize = it.read(buffer, 0, buffer.size)
                    if (readSize > 0) {
                        audioBuffer.add(buffer)
                    }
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
        recordingThread?.join()
        recordingThread = null

        audioRecord?.let {
            it.stop()
            it.release()
            audioRecord = null
            Log.d("AudioRecorder", "Recording stopped")
        }
    }
}