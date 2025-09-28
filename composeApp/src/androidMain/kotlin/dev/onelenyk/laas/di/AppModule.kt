package dev.onelenyk.laas.di

import dev.onelenyk.laas.audio.reco.VoskRecognizer
import dev.onelenyk.laas.data.model.ModelDownloader
import dev.onelenyk.laas.data.model.ModelManager
import dev.onelenyk.laas.permissions.DefaultPermissionData
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.ui.screens.ModelManagementViewModel
import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.module
import android.content.Context
import dev.onelenyk.laas.audio.reco.BuiltInSTTRecognizer
import dev.onelenyk.laas.audio.buffer.AudioBuffer
import dev.onelenyk.laas.audio.buffer.AudioRecorder
import dev.onelenyk.laas.audio.orchestrator.STTOrchestrator
import dev.onelenyk.laas.audio.vad.VADController
import dev.onelenyk.laas.audio.vad.VoiceActivityDetector

val appModule = module {
    single<PermissionData> { DefaultPermissionData() }
    single { ModelManager(androidApplication()) }
    // Stubbed - no ModelDownloader impl
    single { VoskRecognizer(androidApplication()) }
    single { BuiltInSTTRecognizer(androidApplication() as Context) }
    single { AudioBuffer(capacity = 16000 * 5) } // 5 seconds of 16kHz 16-bit mono audio
    single { AudioRecorder(androidApplication() as Context, get<AudioBuffer>(), get<PermissionData>()) }
    single { VADController(androidApplication() as Context, get<PermissionData>()) }
    single { STTOrchestrator(get<BuiltInSTTRecognizer>(), get<VADController>()) }
    // // Removed ModelManagementViewModel - removed ViewModel
}