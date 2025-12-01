@file:Suppress("UNNECESSARY_SAFE_CALL")

package dev.onelenyk.laas.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.arkivanov.decompose.extensions.compose.jetbrains.stack.Children
import com.arkivanov.decompose.extensions.compose.jetbrains.stack.animation.slide
import com.arkivanov.decompose.extensions.compose.jetbrains.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import dev.onelenyk.laas.navigation.RootComponent
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.components.PermissionDialog
import dev.onelenyk.laas.ui.screens.HistoryScreen
import dev.onelenyk.laas.ui.screens.MainScreen
import dev.onelenyk.laas.ui.screens.SettingsScreen
import dev.onelenyk.laas.ui.screens.STTScreen
import dev.onelenyk.laas.ui.screens.VoskModelSetupScreen
import dev.onelenyk.laas.ui.screens.BackendSetupScreen
import androidx.compose.runtime.collectAsState
import org.koin.compose.koinInject

@Composable
fun RootContainer(component: RootComponent) {
    val permissionData: PermissionData = koinInject()
    val context = LocalContext.current

    Children(
        stack = component.childStack, animation = stackAnimation(slide())
    ) {
        when (val child = it.instance) {
            is RootComponent.Child.Main -> MainScreen(child.component)
            is RootComponent.Child.Settings -> SettingsScreen(child.component)
            is RootComponent.Child.STT -> STTScreen(child.component)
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
                BackendSetupScreen(
                    viewModel = child.component.getViewModel(),
                    onBack = child.component::onBack
                )
            }
        }
    }

    val dialogSlot by component.dialogNavigationState.subscribeAsState()
    dialogSlot.child?.instance?.also {
        when (it) {
            is RootComponent.Dialog.Permissions -> {
                PermissionDialog(permissionStatus = it.status, onPermissionRequested = {
                    permissionData.updatePermissionStatus(if (it) PermissionStatus.GRANTED else PermissionStatus.DENIED)
                    component.hidePermissionsDialog()
                }, onOpenSettings = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                    component.hidePermissionsDialog()
                }, onDismiss = {
                    component.hidePermissionsDialog()
                })
            }
        }
    }
}
