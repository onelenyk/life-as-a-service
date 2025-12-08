package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import dev.onelenyk.laas.ui.screens.SettingsScreen

interface SettingsComponent {
    val onBack: () -> Unit
    val onNavigateToCloud: () -> Unit
    val onNavigateToVosk: () -> Unit
    val onNavigateToHistory: () -> Unit
}

class DefaultSettingsComponent(
    componentContext: ComponentContext,
    override val onBack: () -> Unit,
    override val onNavigateToCloud: () -> Unit,
    override val onNavigateToVosk: () -> Unit,
    override val onNavigateToHistory: () -> Unit
) : SettingsComponent, ComponentContext by componentContext {

}