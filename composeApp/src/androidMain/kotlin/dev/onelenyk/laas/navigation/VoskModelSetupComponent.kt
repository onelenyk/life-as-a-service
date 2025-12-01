package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import dev.onelenyk.laas.data.model.ModelState
import dev.onelenyk.laas.data.model.VoskModel
import kotlinx.coroutines.flow.StateFlow

interface VoskModelSetupComponent {
    val modelStates: StateFlow<List<ModelState>>
    val activeModelId: StateFlow<String?>
    
    fun downloadModel(model: VoskModel)
    fun activateModel(model: VoskModel)
    fun deleteModel(model: VoskModel)
    fun onBack()
}

class DefaultVoskModelSetupComponent(
    componentContext: ComponentContext,
    private val voskModelSetupViewModel: dev.onelenyk.laas.ui.screens.VoskModelSetupViewModel,
    private val onBackClicked: () -> Unit
) : VoskModelSetupComponent, ComponentContext by componentContext {

    override val modelStates: StateFlow<List<ModelState>>
        get() = voskModelSetupViewModel.modelStates

    override val activeModelId: StateFlow<String?>
        get() = voskModelSetupViewModel.activeModelId

    override fun downloadModel(model: VoskModel) {
        voskModelSetupViewModel.downloadModel(model)
    }

    override fun activateModel(model: VoskModel) {
        voskModelSetupViewModel.activateModel(model)
    }

    override fun deleteModel(model: VoskModel) {
        voskModelSetupViewModel.deleteModel(model)
    }

    override fun onBack() {
        onBackClicked()
    }
}
