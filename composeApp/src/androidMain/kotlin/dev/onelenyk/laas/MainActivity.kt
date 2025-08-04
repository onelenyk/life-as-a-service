package dev.onelenyk.laas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import com.arkivanov.decompose.defaultComponentContext
import dev.onelenyk.laas.navigation.RootComponent

import dev.onelenyk.laas.ui.RootContainer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val root = RootComponent(
            componentContext = defaultComponentContext(),
            activity = this,
        )

        (root.childStack.value.active.instance as? RootComponent.Child.Main)?.component?.start()

        setContent {
            RootContainer(root)
        }
    }
}

