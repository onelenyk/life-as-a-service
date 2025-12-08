package dev.onelenyk.laas.di

import dev.onelenyk.laas.data.model.ModelDownloader
import dev.onelenyk.laas.data.model.ModelManager
import dev.onelenyk.laas.data.model.KtorModelDownloader
import dev.onelenyk.laas.permissions.DefaultPermissionData
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.ui.screens.ModelManagementViewModel
import dev.onelenyk.laas.ui.screens.VoskModelSetupViewModel

import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.websocket.*
import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.module
import android.content.Context
import dev.onelenyk.laas.audio.reco.BuiltInSTTRecognizer
import dev.onelenyk.laas.audio.reco.WhisperRecognizer
import dev.onelenyk.laas.audio.reco.VoskRecognizer
import dev.onelenyk.laas.audio.reco.CloudSTTRecognizer
import dev.onelenyk.laas.data.config.AppConfig
import dev.onelenyk.laas.audio.reco.CloudSTTConfig
import dev.onelenyk.laas.audio.reco.CloudSTTConfigProvider
import dev.onelenyk.laas.audio.reco.STTRecognizer
import dev.onelenyk.laas.audio.buffer.AudioBuffer
import dev.onelenyk.laas.audio.buffer.AudioRecorder
import dev.onelenyk.laas.legacy.STTOrchestrator
import dev.onelenyk.laas.audio.orchestrator.VoiceInteractionManager
import dev.onelenyk.laas.audio.vad.VADController
import dev.onelenyk.laas.audio.websocket.service.KtorWebSocketService
import dev.onelenyk.laas.audio.websocket.service.WebSocketService
import dev.onelenyk.laas.audio.websocket.manager.WebSocketAudioManager
import dev.onelenyk.laas.audio.websocket.state.WebSocketStateManager
import dev.onelenyk.laas.legacy.VoiceActivityDetector
import dev.onelenyk.laas.data.database.AppDatabase
import dev.onelenyk.laas.data.repository.TranscriptionRepository
import dev.onelenyk.laas.data.repository.RecordingRepository
import dev.onelenyk.laas.navigation.DefaultHistoryComponent
import dev.onelenyk.laas.navigation.HistoryComponent


val appModule = module {
    single<PermissionData> { DefaultPermissionData() }
    single { ModelManager(androidApplication()) }
    
    // HTTP Client for model downloads and WebSocket connections
    single {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                requestTimeoutMillis = 600000 // 10 minutes
                connectTimeoutMillis = 60000  // 1 minute
            }
            install(WebSockets)
        }
    }
    
    // Model Downloader
    single<ModelDownloader> { KtorModelDownloader(get(), get()) }
    
    // ViewModels
    single { VoskModelSetupViewModel(get(), get(), get()) }

    // WebSocket
    single<WebSocketService> { KtorWebSocketService(get()) }
    single { WebSocketStateManager() }
    single<WebSocketAudioManager> { WebSocketAudioManager(get()) }
    
    // STT Recognizers
    single { VoskRecognizer(androidApplication()) }
    single { BuiltInSTTRecognizer(androidApplication()) }
    single { WhisperRecognizer(androidApplication()) }
    single { CloudSTTRecognizer() }
    
    // Active STT Recognizer - switch between recognizers here
    single<STTRecognizer> { get<CloudSTTRecognizer>() } // Using Cloud STT for testing
    
    // Audio
    single { AudioBuffer(capacity = 16000 * 5) } // 5 seconds of 16kHz 16-bit mono audio
    single { AudioRecorder(androidApplication() as Context, get<AudioBuffer>(), get<PermissionData>()) }
    single { VADController(androidApplication() as Context, get<PermissionData>(), get<AudioRecorder>()) }
    single { VoiceInteractionManager(get<AudioRecorder>(), get<VADController>(), get<STTRecognizer>(), get<TranscriptionRepository>(), get<RecordingRepository>(), androidApplication()) }
    // Data
    single { AppConfig(androidApplication()) }
    single { AppDatabase.getDatabase(androidApplication()) }
    single { TranscriptionRepository(get<AppDatabase>()) }
    single { RecordingRepository(get<AppDatabase>()) }
}