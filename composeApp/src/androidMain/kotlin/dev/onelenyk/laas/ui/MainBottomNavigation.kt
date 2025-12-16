package dev.onelenyk.laas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.jetbrains.stack.Children
import com.arkivanov.decompose.extensions.compose.jetbrains.stack.animation.slide
import com.arkivanov.decompose.extensions.compose.jetbrains.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import dev.onelenyk.laas.navigation.RootComponent
import dev.onelenyk.laas.ui.screens.HistoryScreen
import dev.onelenyk.laas.ui.screens.MainScreen
import dev.onelenyk.laas.ui.screens.SettingsScreen
import dev.onelenyk.laas.ui.screens.VoskModelSetupScreen
import dev.onelenyk.laas.ui.screens.BackendSetupScreen
import androidx.compose.runtime.collectAsState
import org.koin.compose.koinInject

@Composable
fun MainBottomNavigation(component: RootComponent) {
    val selectedTab by component.selectedTab.subscribeAsState()
    val childStack by component.childStack.subscribeAsState()

    Scaffold(
        bottomBar = {
            BottomNavigationBar(
                modifier = Modifier,
                selectedTab = selectedTab,
                onTabSelected = component::selectTab
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(bottom = 60.dp)
        ) {
            // Only show the main tab content, other screens will be pushed on top
            when (val child = childStack.active.instance) {
                is RootComponent.Child.Main -> MainScreen(child.component)
                is RootComponent.Child.Settings -> SettingsScreen(child.component)
                is RootComponent.Child.History -> HistoryScreen(child.component)
                is RootComponent.Child.VoskModelSetup -> {
                    val modelStates by child.component.modelStates.collectAsState()
                    val activeModelId by child.component.activeModelId.collectAsState()
                    VoskModelSetupScreen(
                        modelStates = modelStates,
                        activeModelId = activeModelId,
                        onDownloadModel = child.component::downloadModel,
                        onActivateModel = child.component::activateModel,
                        onDeleteModel = child.component::deleteModel,
                        onBack = child.component::onBack
                    )
                }
                
                is RootComponent.Child.BackendSetup -> {
                    val backendComponent = child.component
                    BackendSetupScreen(
                        // Consolidated state (hoisted from component)
                        state = backendComponent.state.value,

                        // Callbacks (MVI-style actions)
                        onHostChange = backendComponent::updateHost,
                        onPortChange = backendComponent::updatePort,
                        onTestHealth = backendComponent::testHealth,
                        onStartSession = backendComponent::startSession,
                        onFinishSession = backendComponent::finishSession,
                        onStartAudioRecording = backendComponent::startAudioRecording,
                        onStopAudioRecording = backendComponent::stopAudioRecording,
                        onEnqueueRecordedAudio = backendComponent::enqueueRecordedAudio,
                        onPlayRecordedAudio = backendComponent::playRecordedAudio,
                        onEnqueueSTTJob = backendComponent::enqueueSTTJob,
                        onGetSTTResult = backendComponent::getSTTResult,
                        onClearLogs = backendComponent::clearLogs,
                        onQrResult = backendComponent::handleQRScanResult,
                        onBack = backendComponent::goBack
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavigationBar(
    modifier: Modifier = Modifier,
    selectedTab: RootComponent.BottomTabConfig,
    onTabSelected: (RootComponent.BottomTabConfig) -> Unit
) {
    NavigationBar(modifier = modifier) {
        BottomNavigationItem(
            tab = RootComponent.BottomTabConfig.MainTab,
            selected = selectedTab == RootComponent.BottomTabConfig.MainTab,
            onClick = { onTabSelected(RootComponent.BottomTabConfig.MainTab) },
            icon = Icons.Default.Mic,
            label = "Main"
        )
        BottomNavigationItem(
            tab = RootComponent.BottomTabConfig.SettingsTab,
            selected = selectedTab == RootComponent.BottomTabConfig.SettingsTab,
            onClick = { onTabSelected(RootComponent.BottomTabConfig.SettingsTab) },
            icon = Icons.Default.Settings,
            label = "Settings"
        )
    }
}

@Composable
private fun BottomNavigationBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
private fun RowScope.BottomNavigationItem(
    tab: RootComponent.BottomTabConfig,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = label
            )
        },
        label = {
            Text(label)
        },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer
        )
    )
}
