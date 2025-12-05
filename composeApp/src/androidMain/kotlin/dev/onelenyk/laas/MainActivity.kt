package dev.onelenyk.laas

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.arkivanov.decompose.defaultComponentContext
import dev.onelenyk.laas.audio.websocket.WebSocketAudioManager
import dev.onelenyk.laas.audio.websocket.SessionConfig
import dev.onelenyk.laas.navigation.RootComponent
import dev.onelenyk.laas.ui.RootContainer
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val tag = "MainActivity"
    private val webSocketManager = WebSocketAudioManager.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Workaround for Compose hover event crash
        // This catches the IllegalStateException from ACTION_HOVER_EXIT events
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (throwable is IllegalStateException && 
                throwable.message?.contains("ACTION_HOVER_EXIT") == true) {
                // Log the error but don't crash
                android.util.Log.w("MainActivity", "Caught hover event crash", throwable)
            } else {
                // Re-throw other exceptions
                Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(thread, throwable)
            }
        }

        // Initialize WebSocket connection
        initializeWebSocket()

        val root = RootComponent(
            componentContext = defaultComponentContext(),
            context = this
        )

        setContent {
            RootContainer(root)
        }
    }

    private fun initializeWebSocket() {
        GlobalScope.launch {
            try {
                val host = "192.168.110.211" // Replace with your server IP
                val port = 8000
                val useHttps = false
                
                Log.d(tag, "Initializing WebSocket connection to $host:$port")
                
                val connected = webSocketManager.connect(
                    host = host,
                    port = port,
                    useHttps = useHttps,
                    config = SessionConfig(
                        language = "uk",
                        model = "base"
                    )
                )
                
                if (connected) {
                    Log.d(tag, "WebSocket connected successfully")
                } else {
                    Log.e(tag, "Failed to connect WebSocket")
                }
                
            } catch (e: Exception) {
                Log.e(tag, "Error initializing WebSocket", e)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        GlobalScope.launch {
            try {
                Log.d(tag, "Disconnecting WebSocket")
                webSocketManager.disconnect()
            } catch (e: Exception) {
                Log.e(tag, "Error disconnecting WebSocket", e)
            }
        }
    }
}