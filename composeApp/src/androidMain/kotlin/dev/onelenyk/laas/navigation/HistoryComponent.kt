package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.MutableValue
import dev.onelenyk.laas.data.database.Transcription
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

interface HistoryComponent {
    val transcriptions: Value<List<Transcription>>
    fun deleteAll()
}

class DefaultHistoryComponent(
    componentContext: ComponentContext
) : HistoryComponent, ComponentContext by componentContext, KoinComponent {

    private val repository: TranscriptionRepository by inject()
    private val componentScope = CoroutineScope(Dispatchers.Main)

    override val transcriptions = MutableValue(emptyList<Transcription>())

    init {
        repository.getAllTranscriptions()
            .onEach { transcriptions.value = it }
            .launchIn(componentScope)
    }

    override fun deleteAll() {
        componentScope.launch {
            repository.deleteAll()
        }
    }
}
