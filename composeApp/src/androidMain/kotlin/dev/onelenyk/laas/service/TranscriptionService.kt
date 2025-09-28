package dev.onelenyk.laas.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.onelenyk.laas.R
import dev.onelenyk.laas.data.database.AppDatabase
import dev.onelenyk.laas.data.database.Transcription
import dev.onelenyk.laas.data.database.TranscriptionDao
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.app.NotificationManager
import dev.onelenyk.laas.audio.buffer.AudioBuffer
import dev.onelenyk.laas.audio.buffer.AudioRecorder
import dev.onelenyk.laas.audio.reco.VoskRecognizer
import dev.onelenyk.laas.permissions.DefaultPermissionData

class TranscriptionService : Service() {

    private lateinit var repository: TranscriptionRepository
    private lateinit var permissionData: PermissionData
    private lateinit var database: AppDatabase

    private lateinit var audioRecorder: AudioRecorder
    private lateinit var voskRecognizer: VoskRecognizer
    private lateinit var audioBuffer: AudioBuffer

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val CHANNEL_ID = "TranscriptionServiceChannel"
    private val NOTIFICATION_ID = 1

    override fun onCreate() {
        super.onCreate()
        // Initialize DI manually or use Koin if started
        database = AppDatabase.getDatabase(this)
        val dao = database.transcriptionDao()
        repository = TranscriptionRepository(dao)
        permissionData = DefaultPermissionData()
        createNotificationChannel()
        audioBuffer = AudioBuffer(capacity = 16000 * 5)
        voskRecognizer = VoskRecognizer(this)
        voskRecognizer.setResultListener { result ->
            serviceScope.launch {
                val timestamp = System.currentTimeMillis()
                val transcription = Transcription(text = result, timestamp = timestamp)
                repository.insert(transcription)
            }
        }
        audioRecorder = AudioRecorder(this, audioBuffer, permissionData)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (permissionData.permissionStatus.value != PermissionStatus.GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, createNotification("Listening for speech..."))

        audioRecorder.startRecording()
        voskRecognizer.startRecognition()

        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        audioRecorder.stopRecording()
        voskRecognizer.stopRecognition()
        voskRecognizer.destroy()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Transcription Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    private fun createNotification(content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Continuous Transcription")
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .build()
    }
}