package dev.onelenyk.laas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import dev.onelenyk.laas.navigation.HistoryComponent
import dev.onelenyk.laas.ui.components.TranscriptionItem

@Composable
fun HistoryScreen(component: HistoryComponent) {
    val transcriptions by component.transcriptions.subscribeAsState()
    val transcribingId by component.transcribingId.subscribeAsState()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Transcription History", style = MaterialTheme.typography.headlineMedium)

        Spacer(modifier = Modifier.height(16.dp))

        if (transcriptions.isEmpty()) {
            Text("No transcriptions yet.")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(transcriptions.size) { index ->
                    val item = transcriptions[index]
                    TranscriptionItem(
                        transcription = item,
                        index = item.id.toInt(),
                        modifier = Modifier.padding(vertical = 4.dp),
                        onTranscribeClick = { component.transcribeAudio(it) },
                        isTranscribing = transcribingId == item.id
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = { component.deleteAll() },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Clear History")
        }
    }
}