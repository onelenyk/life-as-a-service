package dev.onelenyk.laas.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "backend_preferences")

class BackendPreferences(private val context: Context) {

    companion object {
        private val BACKEND_HOST = stringPreferencesKey("backend_host")
        private val BACKEND_PORT = stringPreferencesKey("backend_port")
    }

    val backendConfig: Flow<BackendConfig> = context.dataStore.data
        .map { preferences ->
            BackendConfig(
                host = preferences[BACKEND_HOST] ?: "0.0.0.0",
                port = preferences[BACKEND_PORT] ?: "8000"
            )
        }

    suspend fun saveBackendConfig(config: BackendConfig) {
        context.dataStore.edit { preferences ->
            preferences[BACKEND_HOST] = config.host
            preferences[BACKEND_PORT] = config.port
        }
    }

    suspend fun clearBackendConfig() {
        context.dataStore.edit { preferences ->
            preferences.remove(BACKEND_HOST)
            preferences.remove(BACKEND_PORT)
        }
    }
}

data class BackendConfig(
    val host: String = "0.0.0.0",
    val port: String = "8000"
)
