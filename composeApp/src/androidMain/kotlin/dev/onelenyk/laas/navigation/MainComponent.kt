package dev.onelenyk.laas.navigation

import androidx.activity.ComponentActivity
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionRequester
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.coroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

interface MainComponent {
    val model: Value<Model>

    fun onMicButtonClick()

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
    private val permissionRequester: PermissionRequester,
    private val activity: ComponentActivity,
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
        }.launchIn(coroutineScope)
    }

    override fun onMicButtonClick() {
        if (model.value.permissionStatus == PermissionStatus.GRANTED) {
            _model.update {
                it.copy(
                    micState = when (it.micState) {
                        MainComponent.MicState.IDLE -> MainComponent.MicState.LISTENING
                        MainComponent.MicState.LISTENING -> MainComponent.MicState.IDLE
                        MainComponent.MicState.SPEAKING -> MainComponent.MicState.IDLE
                    }
                )
            }
        } else {
            permissionRequester.requestRecordAudioPermission(activity)
        }
    }
}
