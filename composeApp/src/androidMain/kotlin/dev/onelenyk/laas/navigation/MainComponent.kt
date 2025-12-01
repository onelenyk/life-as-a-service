package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import dev.onelenyk.laas.audio.orchestrator.VoiceInteractionState
import dev.onelenyk.laas.data.database.Transcription
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.coroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

interface MainComponent {
    val model: Value<Model>
    
    fun onMicButtonClick()
    fun onClearHistoryClick()
    fun onModelSetupClick()
    fun onBackendSetupClick()

    data class Model(
        val currentText: String,
        val transcriptionHistory: List<String>,
        val voiceState: VoiceInteractionState,
        val rmsDb: Float,
        val vadRmsDb: Float,
        val permissionStatus: PermissionStatus,
        val modelLoadingFraction: Float,
        val modelLoadingMessage: String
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
    private val onNavigateToBackendSetup: () -> Unit
) : MainComponent, ComponentContext by componentContext {

    private val scope = coroutineScope

    // Buffer for the latest non-empty transcription during a recognition session.
    // We persist it to history once when recognition completes.
    private var pendingTranscription: String? = null

    private val _model = MutableValue(
        MainComponent.Model(
            currentText = "",
            transcriptionHistory = emptyList(),
            voiceState = VoiceInteractionState.IDLE,
            rmsDb = 0f,
            vadRmsDb = 0f,
            permissionStatus = permissionData.permissionStatus.value,
            modelLoadingFraction = 0f,
            modelLoadingMessage = ""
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

        // Listen to RMS levels (Decompose Value)
        voiceInteractionManager.rmsDb.subscribe { rms ->
            _model.update { it.copy(rmsDb = rms) }
        }

        // Listen to model loading progress (Decompose Values)
        voiceInteractionManager.modelLoadingFraction.subscribe { fraction ->
            _model.update { it.copy(modelLoadingFraction = fraction) }
        }
        voiceInteractionManager.modelLoadingMessage.subscribe { message ->
            _model.update { it.copy(modelLoadingMessage = message) }
        }
        
        // Listen to history changes
        transcriptionRepository.getAllTranscriptions().onEach { history ->
            val historyTexts: List<String> = history.map { it.text }
            _model.update { it.copy(transcriptionHistory = historyTexts) }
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
}
