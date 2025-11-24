package dev.onelenyk.laas.audio.buffer

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

@SuppressLint("MissingPermission")
class AudioRecorder(
    private val context: Context,
    private val audioBuffer: AudioBuffer,
    private val permissionData: PermissionData
) {

    private data class AudioConfig(val sampleRate: Int, val channelConfig: Int, val audioFormat: Int)

    private var audioRecord: AudioRecord? = null
    @Volatile
    private var isRecording = false
    private val recordingScope = CoroutineScope(Dispatchers.IO)
    private var recordingJob: Job? = null

    private val _audioFlow = MutableSharedFlow<ShortArray>(
        replay = 0,
        extraBufferCapacity = 10,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val audioFlow: SharedFlow<ShortArray> = _audioFlow.asSharedFlow()

    fun startRecording() {
        Log.d("AudioRecorder", "Attempting to start recording with permission status: ${permissionData.permissionStatus.value}")
        if (isRecording) {
            Log.w("AudioRecorder", "Recording is already in progress")
            return
        }

        if (permissionData.permissionStatus.value != PermissionStatus.GRANTED) {
            Log.e("AudioRecorder", "Audio recording permission not granted")
            return
        }

        val config = findSupportedConfig()
        if (config == null) {
            Log.e("AudioRecorder", "No supported audio configuration found for this device.")
            return
        }

        val bufferSize = AudioRecord.getMinBufferSize(config.sampleRate, config.channelConfig, config.audioFormat)
        if (bufferSize == AudioRecord.ERROR || bufferSize == AudioRecord.ERROR_BAD_VALUE) {
            Log.e("AudioRecorder", "AudioRecord.getMinBufferSize failed for config: $config")
            return
        }

        audioRecord = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val audioFormat = AudioFormat.Builder()
                .setEncoding(config.audioFormat)
                .setSampleRate(config.sampleRate)
                .setChannelMask(config.channelConfig)
                .build()

            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(bufferSize)
                .build()
        } else {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                config.sampleRate,
                config.channelConfig,
                config.audioFormat,
                bufferSize
            )
        }

        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            Log.e("AudioRecorder", "AudioRecord initialization failed")
            audioRecord?.release()
            audioRecord = null
            return
        }

        audioRecord?.startRecording()
        isRecording = true
        Log.d("AudioRecorder", "Recording started with config: $config")

        recordingJob = recordingScope.launch {
            val shortBuffer = ShortArray(bufferSize / 2)
            while (isActive) {
                val readSize = audioRecord?.read(shortBuffer, 0, shortBuffer.size) ?: 0
                if (readSize > 0) {
                    val data = shortBuffer.copyOf(readSize)
                    audioBuffer.write(data)
                    _audioFlow.tryEmit(data)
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

    private fun findSupportedConfig(): AudioConfig? {
        val preferredSampleRates = intArrayOf(16000, 44100, 8000, 22050, 32000, 48000)
        val channelConfigs = intArrayOf(AudioFormat.CHANNEL_IN_MONO)
        val audioFormats = intArrayOf(AudioFormat.ENCODING_PCM_16BIT)

        for (rate in preferredSampleRates) {
            for (channel in channelConfigs) {
                for (format in audioFormats) {
                    val bufferSize = AudioRecord.getMinBufferSize(rate, channel, format)
                    if (bufferSize > 0) {
                        Log.d("AudioRecorder", "Found supported config: rate=$rate, channel=$channel, format=$format")
                        return AudioConfig(rate, channel, format)
                    }
                }
            }
        }
        Log.e("AudioRecorder", "No supported audio configuration found.")
        return null
    }
}