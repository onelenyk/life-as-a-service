package dev.onelenyk.laas.data.config

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import dev.onelenyk.laas.navigation.BackendConfig
import dev.onelenyk.laas.audio.reco.TransportType

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_config")

class AppConfig(private val context: Context) {
    companion object {
        private val HOST_IP_KEY = stringPreferencesKey("host_ip")
        private val HOST_PORT_KEY = stringPreferencesKey("host_port")
        private val USE_HTTPS_KEY = booleanPreferencesKey("use_https")
        private val LAST_CONNECTED_KEY = stringPreferencesKey("last_connected")
    }

    val hostIp: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[HOST_IP_KEY] ?: "192.168.1.100"
    }

    val hostPort: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[HOST_PORT_KEY] ?: "8000"
    }

    val useHttps: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[USE_HTTPS_KEY] ?: false
    }

    val lastConnected: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[LAST_CONNECTED_KEY] ?: ""
    }

    suspend fun saveHostConfig(ip: String, port: String, useHttps: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[HOST_IP_KEY] = ip
            preferences[HOST_PORT_KEY] = port
            preferences[USE_HTTPS_KEY] = useHttps
        }
    }

    suspend fun saveLastConnected(ip: String, port: String) {
        context.dataStore.edit { preferences ->
            preferences[LAST_CONNECTED_KEY] = "$ip:$port"
        }
    }

    suspend fun clearConfig() {
        context.dataStore.edit { preferences ->
            preferences.clear()
        }
    }
}

// Extension function to get the whole backend config
fun AppConfig.getBackendConfig(): Flow<BackendConfig> {
    return combine(hostIp, hostPort, useHttps) { ip, port, useHttps ->
        BackendConfig(
            host = ip,
            port = port.toIntOrNull() ?: 8000,
            useHttps = useHttps,
            transport = TransportType.WEBSOCKET
        )
    }
}
