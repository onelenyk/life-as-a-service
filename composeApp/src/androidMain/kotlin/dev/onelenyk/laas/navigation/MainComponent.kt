package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import dev.onelenyk.laas.audio.reco.VoskRecognizer
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.coroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

interface MainComponent {
    val model: Value<Model>

    fun onMicButtonClick()
    fun navigateToSTTClick()
    fun navigateToSettingsClick()

    data class Model(
        val text: String,
        val micState: MicState,
        val permissionStatus: PermissionStatus
    )

    enum class MicState {
        IDLE,
        LISTENING,
        SPEAKING
    }
}

class DefaultMainComponent(
    componentContext: ComponentContext,
    private val permissionData: PermissionData,
    private val voskRecognizer: VoskRecognizer,
    private val showPermissionDialog: (PermissionStatus) -> Unit,
    private val hidePermissionDialog: () -> Unit,
    private val navigateToSettings: () -> Unit,
    private val navigateToSTT: () -> Unit,
) : MainComponent, ComponentContext by componentContext {


    private val _model = MutableValue(
        MainComponent.Model(
            text = "Hello from MainComponent!",
            micState = MainComponent.MicState.IDLE,
            permissionStatus = permissionData.permissionStatus.value
        )
    )
    override val model: Value<MainComponent.Model> = _model

    init {
        permissionData.permissionStatus.onEach { status ->
            _model.update { it.copy(permissionStatus = status) }
            if (status == PermissionStatus.GRANTED) {
                hidePermissionDialog()
            } else if (status != PermissionStatus.UNKNOWN) {
                showPermissionDialog(status)
            }
        }.launchIn(coroutineScope)

        voskRecognizer.setResultListener { text ->
            _model.update { it.copy(text = text) }
        }
    }

    override fun navigateToSTTClick() {
        navigateToSTT()
    }

    override fun navigateToSettingsClick() {
        navigateToSettingsClick()
    }

    override fun onMicButtonClick() {
        if (model.value.permissionStatus == PermissionStatus.GRANTED) {
            _model.update {
                it.copy(
                    micState = when (it.micState) {
                        MainComponent.MicState.IDLE -> {
                            voskRecognizer.startRecognition()
                            MainComponent.MicState.LISTENING
                        }
                        MainComponent.MicState.LISTENING -> {
                            voskRecognizer.stopRecognition()
                            MainComponent.MicState.IDLE
                        }
                        MainComponent.MicState.SPEAKING -> {
                            voskRecognizer.stopRecognition()
                            MainComponent.MicState.IDLE
                        }
                    }
                )
            }
        } else {
            showPermissionDialog(model.value.permissionStatus)
        }
    }
}
