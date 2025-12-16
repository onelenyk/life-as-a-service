package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import dev.onelenyk.laas.audio.orchestrator.VoiceInteractionStateEnum as VoiceInteractionState
import dev.onelenyk.laas.data.database.Transcription
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import dev.onelenyk.laas.navigation.BackendConfig
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.coroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
// import dev.onelenyk.laas.audio.websocket.manager.WebSocketAudioManager // Removed as WebSocket deprecated
import dev.onelenyk.laas.data.config.AppConfig
import dev.onelenyk.laas.data.config.getBackendConfig
import android.util.Log
import java.io.File
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlinx.coroutines.flow.first
import dev.onelenyk.laas.audio.orchestrator.VoiceInteractionStateEnum

interface MainComponent {
    val model: Value<Model>
    
    fun onMicButtonClick()
    fun onClearHistoryClick()
    fun onModelSetupClick()
    fun onBackendSetupClick()
    fun onHistoryClick()
    fun onTranscribeClick(transcription: Transcription)

    data class Model(
        val currentText: String,
        val transcriptionHistory: List<Transcription>,
        val voiceState: VoiceInteractionStateEnum,
        val rmsDb: Float,
        val permissionStatus: PermissionStatus,
        val recordingDuration: Long = 0L  // Duration in milliseconds
    )
}


class DefaultMainComponent(
    componentContext: ComponentContext,
    private val permissionData: PermissionData,
    private val voiceInteractionManager: dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager,
    private val transcriptionRepository: TranscriptionRepository,
    private val showPermissionDialog: (PermissionStatus) -> Unit,
    private val hidePermissionDialog: () -> Unit,
    private val onNavigateToModelSetup: () -> Unit,
    private val onNavigateToBackendSetup: () -> Unit,
    private val onNavigateToHistory: () -> Unit
) : MainComponent, ComponentContext by componentContext, KoinComponent {
    private val tag = "MainComponent"
    // private val webSocketManager: WebSocketAudioManager by inject() // Removed as WebSocket deprecated
    private val appConfig: AppConfig by inject()

    private val scope = coroutineScope
    private var recordingStartTime: Long = 0L
    private var durationUpdateJob: kotlinx.coroutines.Job? = null

    // Buffer for the latest non-empty transcription during a recognition session.
    // We persist it to history once when recognition completes.
    private var pendingTranscription: String? = null

    private val _model = MutableValue(
        MainComponent.Model(
            currentText = "",
            transcriptionHistory = emptyList(),
            voiceState = VoiceInteractionState.IDLE,
            rmsDb = 0f,
            permissionStatus = permissionData.permissionStatus.value
        )
    )
    override val model: Value<MainComponent.Model> = _model

    init {
        // Listen to permission changes (StateFlow)
        permissionData.permissionStatus.onEach { status ->
            _model.update { it.copy(permissionStatus = status) }
            if (status == PermissionStatus.GRANTED) {
                hidePermissionDialog()
            }
        }.launchIn(scope)

        // Listen to voice state changes (Decompose Value)
        voiceInteractionManager.state.subscribe { state ->
            _model.update { it.copy(voiceState = state) }

            when (state) {
                VoiceInteractionState.IDLE -> {
                    // Stop duration tracking
                    durationUpdateJob?.cancel()
                    durationUpdateJob = null
                    _model.update { it.copy(recordingDuration = 0L) }
                }
                VoiceInteractionState.LISTENING -> {
                    // Start duration tracking if not already started
                    if (durationUpdateJob == null) {
                        recordingStartTime = System.currentTimeMillis()
                        durationUpdateJob = scope.launch {
                            while (isActive) {
                                val duration = System.currentTimeMillis() - recordingStartTime
                                _model.update { it.copy(recordingDuration = duration) }
                                kotlinx.coroutines.delay(100) // Update every 100ms
                            }
                        }
                    }
                }
                VoiceInteractionState.RECOGNIZING -> {
                    // Continue duration tracking (already started in LISTENING)
                }
            }

            // When we leave RECOGNIZING (back to LISTENING or IDLE),
            // persist the last buffered non-empty transcription once.
            if (state == VoiceInteractionState.LISTENING || state == VoiceInteractionState.IDLE) {
                val textToSave = pendingTranscription?.trim()
                if (!textToSave.isNullOrEmpty()) {
                    scope.launch {
                        transcriptionRepository.insertTranscription(textToSave)
                    }
                    pendingTranscription = null
                }
            }
        }

        // Listen to transcription updates (Decompose Value)
        voiceInteractionManager.transcription.subscribe { text ->
            val trimmed = text.trim()
            if (trimmed.isNotEmpty()) {
                _model.update { it.copy(currentText = trimmed) }
                // Buffer the latest non-empty text; it will be stored once when
                // recognition completes (see voiceInteractionManager.state listener).
                pendingTranscription = trimmed
            }
        }

        // Listen to RMS levels (Decompose Values)
        voiceInteractionManager.rmsDb.subscribe { rms ->
            _model.update { it.copy(rmsDb = rms) }
        }
        
        // Listen to history changes
        transcriptionRepository.getAllTranscriptions().onEach { history ->
            _model.update { it.copy(transcriptionHistory = history) }
        }.launchIn(scope)
    }

    override fun onMicButtonClick() {
        when (_model.value.permissionStatus) {
            PermissionStatus.GRANTED -> {
                when (_model.value.voiceState) {
                    VoiceInteractionState.IDLE -> {
                        voiceInteractionManager.start()
                    }
                    VoiceInteractionState.LISTENING,
                    VoiceInteractionState.RECOGNIZING -> {
                        voiceInteractionManager.stop()
                    }
                }
            }
            PermissionStatus.DENIED,
            PermissionStatus.NEVER_ASK_AGAIN -> {
                showPermissionDialog(_model.value.permissionStatus)
            }
            PermissionStatus.UNKNOWN -> {
                // Request permission via dialog
                showPermissionDialog(PermissionStatus.UNKNOWN)
            }
        }
    }

    override fun onClearHistoryClick() {
        scope.launch {
            transcriptionRepository.deleteAll()
            _model.update { it.copy(transcriptionHistory = emptyList(), currentText = "") }
        }
    }

    override fun onModelSetupClick() {
        onNavigateToModelSetup()
    }

    override fun onBackendSetupClick() {
        onNavigateToBackendSetup()
    }

    override fun onHistoryClick() {
        onNavigateToHistory()
    }

    override fun onTranscribeClick(transcription: Transcription) {
        val audioPath = transcription.audioFilePath ?: return
        val id = transcription.id

        scope.launch {
            try {
                // Check connection
                /*
                if (!webSocketManager.isConnected()) {
                    Log.e(tag, "WebSocket not connected")
                    transcriptionRepository.updateTranscription(id, state = "ERROR")
                    return@launch
                }
                */

                // Update state to TRANSCRIBING
                transcriptionRepository.updateTranscription(id, state = "TRANSCRIBING")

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
                    transcriptionRepository.updateTranscription(id, text = result, state = "SUCCESS")
                    Log.d(tag, "Transcription $id updated with: $result")
                } else {
                    transcriptionRepository.updateTranscription(id, state = "ERROR")
                }
                */

            } catch (e: Exception) {
                Log.e(tag, "Transcription failed for $id", e)
                transcriptionRepository.updateTranscription(id, state = "ERROR")
            } finally {
                // Transcription state is managed by the transcription itself
            }
        }
    }
}
