package dev.onelenyk.laas.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.onelenyk.laas.data.database.Transcription
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.media.MediaPlayer
import android.net.Uri

@Composable
fun TranscriptionItem(
    transcription: Transcription,
    index: Int,
    modifier: Modifier = Modifier,
    onTranscribeClick: ((Transcription) -> Unit)? = null,
    isTranscribing: Boolean = false
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Index badge
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$index",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    // Status badge
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val stateColor = when (transcription.state) {
                            "RECORDING" -> MaterialTheme.colorScheme.primary
                            "SUCCESS" -> MaterialTheme.colorScheme.tertiary
                            "TRANSCRIBING" -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = transcription.state,
                            style = MaterialTheme.typography.labelSmall,
                            color = stateColor
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(4.dp))
                    
                    // Main text
                    if (transcription.text.isNotEmpty()) {
                        Text(
                            text = transcription.text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else if (transcription.partialText != null) {
                        Text(
                            text = transcription.partialText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "(No transcription)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                            .format(Date(transcription.timestamp)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Audio controls
            transcription.audioFilePath?.let { path ->
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(8.dp))
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val context = LocalContext.current
                    var isPlaying by remember { mutableStateOf(false) }
                    val mediaPlayer = remember { MediaPlayer() }
                    
                    DisposableEffect(Unit) {
                        onDispose {
                            mediaPlayer.release()
                        }
                    }
                    
                    // Play/Stop button
                    IconButton(
                        onClick = {
                            if (isPlaying) {
                                mediaPlayer.stop()
                                mediaPlayer.reset()
                                isPlaying = false
                            } else {
                                try {
                                    mediaPlayer.reset()
                                    mediaPlayer.setDataSource(context, Uri.parse(path))
                                    mediaPlayer.prepare()
                                    mediaPlayer.start()
                                    isPlaying = true
                                    mediaPlayer.setOnCompletionListener {
                                        isPlaying = false
                                        mediaPlayer.reset()
                                    }
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    isPlaying = false
                                }
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Stop" else "Play",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    
                    // Transcribe button (cloud icon)
                    if (onTranscribeClick != null) {
                        IconButton(
                            onClick = { onTranscribeClick(transcription) },
                            enabled = !isTranscribing,
                            modifier = Modifier.size(36.dp)
                        ) {
                            if (isTranscribing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CloudUpload,
                                    contentDescription = "Transcribe with Cloud",
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.width(4.dp))
                    
                    Text(
                        text = path.substringAfterLast("/"),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
