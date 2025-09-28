package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import dev.onelenyk.laas.ui.screens.SettingsScreen

interface SettingsComponent {
    val onBack: () -> Unit
}

class DefaultSettingsComponent(
    componentContext: ComponentContext,
    override val onBack: () -> Unit
) : SettingsComponent, ComponentContext by componentContext {

}