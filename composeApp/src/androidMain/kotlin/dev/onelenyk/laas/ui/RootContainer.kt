@file:Suppress("UNNECESSARY_SAFE_CALL")

package dev.onelenyk.laas.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import dev.onelenyk.laas.navigation.RootComponent
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionStatus
import dev.onelenyk.laas.ui.components.PermissionDialog
import dev.onelenyk.laas.ui.screens.HistoryScreen
import dev.onelenyk.laas.ui.screens.MainScreen
import dev.onelenyk.laas.ui.screens.SettingsScreen
import dev.onelenyk.laas.ui.screens.VoskModelSetupScreen
import dev.onelenyk.laas.ui.screens.BackendSetupScreen
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import org.koin.compose.koinInject

@Composable
fun RootContainer(component: RootComponent) {
    val permissionData: PermissionData = koinInject()
    val context = LocalContext.current

    // Use bottom navigation for main tabs
    MainBottomNavigation(component)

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
