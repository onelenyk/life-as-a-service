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

    data class Model(
        val currentText: String,
        val transcriptionHistory: List<String>,
        val voiceState: VoiceInteractionState,
        val rmsDb: Float,
        val vadRmsDb: Float,
        val permissionStatus: PermissionStatus
    )
}


class DefaultMainComponent(
    componentContext: ComponentContext,
    private val permissionData: PermissionData,
    private val voiceInteractionManager: dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager,
    private val transcriptionRepository: TranscriptionRepository,
    private val showPermissionDialog: (PermissionStatus) -> Unit,
    private val hidePermissionDialog: () -> Unit,
) : MainComponent, ComponentContext by componentContext {

    private val scope = coroutineScope

    private val _model = MutableValue(
        MainComponent.Model(
            currentText = "",
            transcriptionHistory = emptyList(),
            voiceState = VoiceInteractionState.IDLE,
            rmsDb = 0f,
            vadRmsDb = 0f,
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
        }

        // Listen to transcription updates (Decompose Value)
        voiceInteractionManager.transcription.subscribe { text ->
            if (text.isNotEmpty()) {
                _model.update { it.copy(currentText = text) }
                // Save to repository (history will update automatically via Flow)
                scope.launch {
                    transcriptionRepository.insertTranscription(text)
                }
            }
        }

        // Listen to RMS levels (Decompose Value)
        voiceInteractionManager.rmsDb.subscribe { rms ->
            _model.update { it.copy(rmsDb = rms) }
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
}
