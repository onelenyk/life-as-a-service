package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.doOnDestroy
import dev.onelenyk.laas.audio.orchestrator.STTOrchestrator
import dev.onelenyk.laas.audio.orchestrator.STTState
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

interface STTComponent {
    val transcribedText: Value<String>
    val partialTranscribedText: Value<String>
    val currentState: Value<STTState>
    fun startListening()
    fun stopListening()
}

class DefaultSTTComponent(
    componentContext: ComponentContext,
) : STTComponent, ComponentContext by componentContext, KoinComponent {

    private val sttOrchestrator: STTOrchestrator by inject()

    override val transcribedText: Value<String> = sttOrchestrator.transcribedText
    override val partialTranscribedText: Value<String> = sttOrchestrator.partialTranscribedText
    override val currentState: Value<STTState> = sttOrchestrator.currentState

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
}
