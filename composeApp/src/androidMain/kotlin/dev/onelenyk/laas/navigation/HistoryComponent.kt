package dev.onelenyk.laas.navigation

import android.util.Log
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.MutableValue
// import dev.onelenyk.laas.audio.websocket.manager.WebSocketAudioManager // Removed as WebSocket deprecated
import dev.onelenyk.laas.data.config.AppConfig
import dev.onelenyk.laas.data.config.getBackendConfig
import dev.onelenyk.laas.data.database.Transcription
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import dev.onelenyk.laas.navigation.BackendConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

interface HistoryComponent {
    val transcriptions: Value<List<Transcription>>
    fun deleteAll()
    fun transcribeAudio(transcription: Transcription)
}

class DefaultHistoryComponent(
    componentContext: ComponentContext
) : HistoryComponent, ComponentContext by componentContext, KoinComponent {
    private val tag = "HistoryComponent"
    private val appConfig: AppConfig by inject()

    private val repository: TranscriptionRepository by inject()
    // private val webSocketManager: WebSocketAudioManager by inject() // Removed as WebSocket deprecated
    private val componentScope = CoroutineScope(Dispatchers.Main)

    override val transcriptions = MutableValue(emptyList<Transcription>())

    init {
        repository.getAllTranscriptions()
            .onEach { transcriptions.value = it }
            .launchIn(componentScope)
    }

    override fun deleteAll() {
        componentScope.launch {
            repository.deleteAll()
        }
    }

    override fun transcribeAudio(transcription: Transcription) {
        val audioPath = transcription.audioFilePath ?: return
        val id = transcription.id

        componentScope.launch {
            try {
                // Check connection
                /*
                if (!webSocketManager.isConnected()) {
                    Log.e(tag, "WebSocket not connected")
                    repository.updateTranscription(id, state = "ERROR")
                    return@launch
                }
                */

                // Update state to TRANSCRIBING
                repository.updateTranscription(id, state = "TRANSCRIBING")

                // Read WAV file
                val audioBytes = withContext(Dispatchers.IO) {
                    val file = File(audioPath)
                    if (!file.exists()) {
                        throw IllegalStateException("Audio file not found: $audioPath")
                    }
                    file.readBytes()
                }

                // Skip WAV header (44 bytes) to get raw PCM
                val audioOnly = if (audioBytes.size > 44) audioBytes.copyOfRange(44, audioBytes.size) else audioBytes
                Log.d(tag, "Transcribing $id: ${audioOnly.size} bytes")

                // Get backend configuration
                val backendConfig = appConfig.getBackendConfig().first()

                // Transcribe with automatic WebSocket connection
                /*
                val result = webSocketManager.transcribeFile(
                    audioBytes = audioOnly,
                    host = backendConfig.host,
                    port = backendConfig.port
                )
                */

                // Update transcription with result
                /*
                if (result != null) {
                    repository.updateTranscription(id, text = result, state = "SUCCESS")
                    Log.d(tag, "Transcription $id updated with: $result")
                } else {
                    repository.updateTranscription(id, state = "ERROR")
                }
                */

            } catch (e: Exception) {
                Log.e(tag, "Transcription failed for $id", e)
                repository.updateTranscription(id, state = "ERROR")
            } finally {
                // Transcription state is managed by the transcription itself
            }
        }
    }
}

