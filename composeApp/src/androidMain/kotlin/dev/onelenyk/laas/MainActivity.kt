package dev.onelenyk.laas

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.arkivanov.decompose.defaultComponentContext
// import dev.onelenyk.laas.audio.websocket.manager.WebSocketAudioManager // Removed as WebSocket deprecated
import dev.onelenyk.laas.navigation.RootComponent
import dev.onelenyk.laas.ui.RootContainer
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {

    private val tag = "MainActivity"
    // private val webSocketManager: WebSocketAudioManager by inject() // Removed as WebSocket deprecated

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Workaround for Compose hover event crash
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (throwable is IllegalStateException && 
                throwable.message?.contains("ACTION_HOVER_EXIT") == true) {
                android.util.Log.w("MainActivity", "Caught hover event crash", throwable)
            } else {
                Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(thread, throwable)
            }
        }

        val root = RootComponent(
            componentContext = defaultComponentContext(),
            context = this
        )

        setContent {
            RootContainer(root)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        GlobalScope.launch {
            try {
                Log.d(tag, "Disconnecting WebSocket")
                // webSocketManager.disconnect() // Removed as WebSocket deprecated
            } catch (e: Exception) {
                Log.e(tag, "Error disconnecting WebSocket", e)
            }
        }
    }
}