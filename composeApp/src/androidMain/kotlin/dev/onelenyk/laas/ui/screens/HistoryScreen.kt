package dev.onelenyk.laas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.jetbrains.subscribeAsState
import dev.onelenyk.laas.data.database.Transcription
import dev.onelenyk.laas.navigation.HistoryComponent

import java.text.SimpleDateFormat
import java.util.*

@Composable
fun HistoryScreen(component: HistoryComponent) {
    val transcriptions by component.transcriptions.subscribeAsState()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Transcription History", style = MaterialTheme.typography.headlineMedium)

        Spacer(modifier = Modifier.height(16.dp))

        if (transcriptions.isEmpty()) {
            Text("No transcriptions yet.")
        } else {
            LazyColumn {
                items(transcriptions) { transcription ->
                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Text: ${transcription.text}", style = MaterialTheme.typography.bodyLarge)
                            Text("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(transcription.timestamp))}", style = MaterialTheme.typography.bodySmall)
                            Text("State: ${transcription.state}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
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