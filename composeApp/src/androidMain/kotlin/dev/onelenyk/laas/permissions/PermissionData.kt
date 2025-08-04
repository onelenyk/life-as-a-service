package dev.onelenyk.laas.permissions

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface PermissionData {
    val permissionStatus: StateFlow<PermissionStatus>
    fun updatePermissionStatus(status: PermissionStatus)
}

class DefaultPermissionData : PermissionData {
    private val _permissionStatus = MutableStateFlow(PermissionStatus.DENIED)
    override val permissionStatus: StateFlow<PermissionStatus> = _permissionStatus

    override fun updatePermissionStatus(status: PermissionStatus) {
        _permissionStatus.value = status
    }
}
