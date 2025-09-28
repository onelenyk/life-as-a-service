package dev.onelenyk.laas.ui.components

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import dev.onelenyk.laas.permissions.PermissionStatus

@Composable
fun PermissionDialog(
    permissionStatus: PermissionStatus,
    onPermissionRequested: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val requestPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        onPermissionRequested(isGranted)
    }

    LaunchedEffect(permissionStatus) {
        if (permissionStatus == PermissionStatus.UNKNOWN) {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    when (permissionStatus) {
        PermissionStatus.DENIED -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Permission Required") },
                text = { Text("Record audio permission is required for this feature.") },
                confirmButton = {
                    TextButton(onClick = { requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                        Text("Request Permission")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Dismiss")
                    }
                }
            )
        }
        PermissionStatus.NEVER_ASK_AGAIN -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Permission Denied Permanently") },
                text = { Text("Record audio permission was denied permanently. Please enable it in app settings.") },
                confirmButton = {
                    TextButton(onClick = onOpenSettings) {
                        Text("Open Settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Dismiss")
                    }
                }
            )
        }
        PermissionStatus.GRANTED -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Permission Granted") },
                text = { Text("Record audio permission has been granted.") },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Got It")
                    }
                }
            )
        }
        else -> { /* Do nothing for UNKNOWN (handled by LaunchedEffect) */ }
    }
}
