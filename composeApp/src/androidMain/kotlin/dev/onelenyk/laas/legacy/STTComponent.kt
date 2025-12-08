package dev.onelenyk.laas.legacy

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.doOnDestroy
import dev.onelenyk.laas.legacy.STTOrchestrator
import dev.onelenyk.laas.legacy.STTState
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

@Deprecated("Use VoiceInteractionManager and MainComponent instead", ReplaceWith("dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager"))
interface STTComponent {
    val transcribedText: Value<String>
    val partialTranscribedText: Value<String>
    val currentState: Value<STTState>
    val rmsLevel: Value<Float>
    val vadRmsLevel: Value<Float>
    fun startListening()
    fun stopListening()
    fun navigateToHistory()
}

@Deprecated("Use VoiceInteractionManager and MainComponent instead", ReplaceWith("dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager"))
class DefaultSTTComponent(
    componentContext: ComponentContext,
    private val onNavigateToHistory: () -> Unit
) : STTComponent, ComponentContext by componentContext, KoinComponent {

    private val sttOrchestrator: STTOrchestrator by inject()

    override val transcribedText: Value<String> = sttOrchestrator.transcribedText
    override val partialTranscribedText: Value<String> = sttOrchestrator.partialTranscribedText
    override val currentState: Value<STTState> = sttOrchestrator.currentState
    override val rmsLevel: Value<Float> = sttOrchestrator.rmsLevel
    override val vadRmsLevel: Value<Float> = sttOrchestrator.vadRmsLevel

    init {
        sttOrchestrator.start()

        lifecycle.doOnDestroy {
            sttOrchestrator.destroy()
        }
    }

    override fun startListening() {
        // Orchestrator handles this
    }

    override fun stopListening() {
        // Orchestrator handles this
    }

    override fun navigateToHistory() {
        onNavigateToHistory()
    }
}
