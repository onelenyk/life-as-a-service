package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.MutableValue
import dev.onelenyk.laas.audio.BuiltInSTTRecognizer
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

interface STTComponent {
    val transcribedText: Value<String>
    val isListening: Value<Boolean>
    val speechInputMinimumLengthMillis: Long
    fun startListening()
    fun stopListening()
}

class DefaultSTTComponent(
    componentContext: ComponentContext,
    override val speechInputMinimumLengthMillis: Long = 1500L
) : STTComponent, ComponentContext by componentContext, KoinComponent {

    private val builtInSTTRecognizer: BuiltInSTTRecognizer by inject()

    override val transcribedText = MutableValue("")
    override val isListening = MutableValue(false)

    init {
        builtInSTTRecognizer.setResultListener { text ->
            transcribedText.value = text
            isListening.value = false
        }
    }

    override fun startListening() {
        builtInSTTRecognizer.startListening(
            language = "uk-UA",
            speechInputMinimumLengthMillis = speechInputMinimumLengthMillis.toInt()
        )
        isListening.value = true
    }

    override fun stopListening() {
        builtInSTTRecognizer.stopListening()
        isListening.value = false
    }
}