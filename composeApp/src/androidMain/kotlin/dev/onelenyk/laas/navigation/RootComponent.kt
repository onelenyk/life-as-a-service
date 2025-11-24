package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.push
import com.arkivanov.decompose.value.Value
import dev.onelenyk.laas.audio.reco.VoskRecognizer
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.screens.ModelManagementViewModel
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import dev.onelenyk.laas.legacy.STTComponent
import dev.onelenyk.laas.legacy.DefaultSTTComponent

class RootComponent(
    componentContext: ComponentContext,
) : ComponentContext by componentContext, KoinComponent {

    sealed class Dialog {
        data class Permissions(val status: PermissionStatus) : Dialog()
    }

    @Serializable
    sealed class DialogsConfig {
        @Serializable
        data object Permissions : DialogsConfig()
    }

    private val permissionData: PermissionData by inject()
    private val voskRecognizer: VoskRecognizer by inject()
    private val voiceInteractionManager: dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager by inject()
    private val transcriptionRepository: dev.onelenyk.laas.data.repository.TranscriptionRepository by inject()

    private val navigation = StackNavigation<Configuration>()

    val childStack: Value<ChildStack<*, Child>> =
        childStack(
            source = navigation,
            serializer = Configuration.serializer(),
            initialConfiguration = Configuration.Main,
            handleBackButton = true,
            childFactory = ::createChild
        )

    private val dialogNavigation = SlotNavigation<DialogsConfig>()
    private val _dialogNavigationState = childSlot(
        source = dialogNavigation,
        serializer = DialogsConfig.serializer(),
        handleBackButton = true,
    ) { configuration, componentContext ->
        when (configuration) {
            DialogsConfig.Permissions -> {
                Dialog.Permissions(permissionData.permissionStatus.value)
            }
        }
    }

    val dialogNavigationState: Value<ChildSlot<DialogsConfig, Dialog>> =
        _dialogNavigationState

    private fun createChild(config: Configuration, context: ComponentContext): Child =
        when (config) {
            is Configuration.Main -> Child.Main(mainComponent(context))
            is Configuration.Settings -> Child.Settings(settingsComponent(context))
            is Configuration.STT -> Child.STT(sttComponent(context))
            is Configuration.History -> Child.History(historyComponent(context))
        }

    private fun mainComponent(componentContext: ComponentContext): MainComponent =
        DefaultMainComponent(
            componentContext = componentContext,
            permissionData = permissionData,
            voiceInteractionManager = voiceInteractionManager,
            transcriptionRepository = transcriptionRepository,
            showPermissionDialog = {
                dialogNavigation.activate(DialogsConfig.Permissions)
            },
            hidePermissionDialog = {
                hidePermissionsDialog()
            }
        )


    private fun settingsComponent(componentContext: ComponentContext): SettingsComponent =
        DefaultSettingsComponent(
            componentContext = componentContext,
            onBack = { navigation.pop() }
        )

    private fun sttComponent(componentContext: ComponentContext): STTComponent =
        DefaultSTTComponent(
            componentContext = componentContext,
            onNavigateToHistory = { navigation.push(Configuration.History) }
        )

    private fun historyComponent(componentContext: ComponentContext): HistoryComponent =
        DefaultHistoryComponent(
            componentContext = componentContext,
        )

    fun hidePermissionsDialog() {
        dialogNavigation.dismiss()
    }

    sealed class Child {
        data class Main(val component: MainComponent) : Child()
        data class Settings(val component: SettingsComponent) : Child()
        data class STT(val component: STTComponent) : Child()
        data class History(val component: HistoryComponent) : Child()
    }

    @Serializable
    sealed class Configuration {
        @Serializable
        data object Main : Configuration()
        @Serializable
        data object Settings : Configuration()
        @Serializable
        data object STT : Configuration()
        @Serializable
        data object History : Configuration()
    }
}