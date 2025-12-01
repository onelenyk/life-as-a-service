package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import dev.onelenyk.laas.ui.screens.BackendSetupViewModel
import org.koin.core.component.KoinComponent

interface BackendSetupComponent {
    fun onBack()
    fun getViewModel(): BackendSetupViewModel
}

class DefaultBackendSetupComponent(
    componentContext: ComponentContext,
    private val backendSetupViewModel: BackendSetupViewModel,
    private val goBack: () -> Unit
) : ComponentContext by componentContext, BackendSetupComponent, KoinComponent {

    override fun getViewModel(): BackendSetupViewModel = backendSetupViewModel

    override fun onBack() = goBack()
}
