package dev.onelenyk.laas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import dev.onelenyk.laas.navigation.STTComponent

@Composable
fun STTScreen(component: STTComponent) {
    val transcribedText by component.transcribedText.subscribeAsState()
    val isListening by component.isListening.subscribeAsState()
    val minSpeechLength = component.speechInputMinimumLengthMillis

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Built-in STT Screen",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                if (!isListening) {
                    component.startListening()
                }
            },
            enabled = !isListening
        ) {
            Text("Start Listening (Ukrainian)")
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                component.stopListening()
            },
            enabled = isListening
        ) {
            Text("Stop Listening")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text("Transcribed Text:")
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = transcribedText,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text("Status: ${if (isListening) "Listening..." else "Idle"}")
    }
}