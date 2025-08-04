package dev.onelenyk.laas.permissions

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

interface PermissionRequester {
    fun requestRecordAudioPermission(activity: ComponentActivity)
    fun openAppSettings(activity: ComponentActivity)
}

class DefaultPermissionRequester(
    private val application: Application,
    private val permissionData: PermissionData
) : PermissionRequester {

    override fun requestRecordAudioPermission(activity: ComponentActivity) {
        val requestPermissionLauncher =
            activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
                val newStatus = if (isGranted) {
                    PermissionStatus.GRANTED
                } else {
                    if (activity.shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO)) {
                        PermissionStatus.DENIED
                    } else {
                        PermissionStatus.NEVER_ASK_AGAIN
                    }
                }
                permissionData.updatePermissionStatus(newStatus)
            }
        requestPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    override fun openAppSettings(activity: ComponentActivity) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        val uri = Uri.fromParts("package", application.packageName, null)
        intent.data = uri
        activity.startActivity(intent)
    }
}

