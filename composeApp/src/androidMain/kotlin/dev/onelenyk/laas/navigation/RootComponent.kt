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
import com.arkivanov.decompose.router.stack.replaceAll
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.push
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
// import dev.onelenyk.laas.audio.reco.VoskRecognizer // Removed as Vosk deprecated
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.screens.ModelManagementViewModel
import dev.onelenyk.laas.ui.screens.VoskModelSetupViewModel
import android.content.Context
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import dev.onelenyk.laas.navigation.BackendSetupComponent
import dev.onelenyk.laas.navigation.DefaultBackendSetupComponent

class RootComponent(
    componentContext: ComponentContext,
    private val context: Context,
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
    // private val voskRecognizer: VoskRecognizer by inject() // Removed as Vosk deprecated
    private val voiceInteractionManager: dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager by inject()
    private val transcriptionRepository: dev.onelenyk.laas.data.repository.TranscriptionRepository by inject()
    // private val voskModelSetupViewModel: dev.onelenyk.laas.ui.screens.VoskModelSetupViewModel by inject() // Removed as Vosk deprecated
    private val httpClient: io.ktor.client.HttpClient by inject()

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
            is Configuration.History -> Child.History(historyComponent(context))
            // is Configuration.VoskModelSetup -> Child.VoskModelSetup(voskModelSetupComponent(context)) // Removed as Vosk deprecated
            is Configuration.BackendSetup -> Child.BackendSetup(backendSetupComponent(context))
            else -> throw IllegalStateException("Unknown configuration: $config")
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
            },
            onNavigateToModelSetup = {
                navigateToVoskModelSetup()
            },
            onNavigateToBackendSetup = {
                navigateToBackendSetup()
            },
            onNavigateToHistory = {
                navigation.push(Configuration.History)
            }
        )


    private fun settingsComponent(componentContext: ComponentContext): SettingsComponent =
        DefaultSettingsComponent(
            componentContext = componentContext,
            onBack = { /* No back needed for bottom tab */ },
            onNavigateToCloud = { navigateToBackendSetup() },
            onNavigateToVosk = { navigateToVoskModelSetup() },
            onNavigateToHistory = { navigation.push(Configuration.History) }
        )

    private fun historyComponent(componentContext: ComponentContext): HistoryComponent =
        DefaultHistoryComponent(
            componentContext = componentContext,
        )

    /*
    private fun voskModelSetupComponent(componentContext: ComponentContext): VoskModelSetupComponent =
        DefaultVoskModelSetupComponent(
            componentContext = componentContext,
            voskModelSetupViewModel = voskModelSetupViewModel,
            onBackClicked = { navigation.pop() }
        )
    */


    private fun backendSetupComponent(componentContext: ComponentContext): BackendSetupComponent =
        BackendSetupComponentFactory.create(httpClient, context)

    fun navigateToVoskModelSetup() {
        navigation.push(Configuration.VoskModelSetup)
    }

    fun navigateToBackendSetup() {
        navigation.push(Configuration.BackendSetup)
    }

    fun hidePermissionsDialog() {
        dialogNavigation.dismiss()
    }

    sealed class Child {
        data class Main(val component: MainComponent) : Child()
        data class Settings(val component: SettingsComponent) : Child()
        data class History(val component: HistoryComponent) : Child()
        data class VoskModelSetup(val component: VoskModelSetupComponent) : Child()
        data class BackendSetup(val component: BackendSetupComponent) : Child()
    }

    @Serializable
    sealed class Configuration {
        @Serializable
        data object Main : Configuration()
        @Serializable
        data object Settings : Configuration()
        @Serializable
        data object History : Configuration()
        @Serializable
        data object VoskModelSetup : Configuration()
        @Serializable
        data object BackendSetup : Configuration()
    }

    // Bottom tab configurations
    sealed class BottomTabConfig {
        data object MainTab : BottomTabConfig()
        data object SettingsTab : BottomTabConfig()
    }

    // Current selected tab
    private val _selectedTab = MutableValue(BottomTabConfig.MainTab as BottomTabConfig)
    val selectedTab: Value<BottomTabConfig> = _selectedTab

    fun selectTab(tab: BottomTabConfig) {
        _selectedTab.value = tab
        when (tab) {
            BottomTabConfig.MainTab -> navigation.replaceAll(Configuration.Main)
            BottomTabConfig.SettingsTab -> navigation.replaceAll(Configuration.Settings)
        }
    }
}