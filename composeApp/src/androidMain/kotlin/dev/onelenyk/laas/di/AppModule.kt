package dev.onelenyk.laas.di

import dev.onelenyk.laas.audio.VoskRecognizer
import dev.onelenyk.laas.data.model.ModelDownloader
import dev.onelenyk.laas.data.model.ModelManager
import dev.onelenyk.laas.permissions.DefaultPermissionData
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.ui.screens.ModelManagementViewModel
import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.module
import android.content.Context
import dev.onelenyk.laas.audio.BuiltInSTTRecognizer

val appModule = module {
    single<PermissionData> { DefaultPermissionData() }
    single { ModelManager(androidApplication()) }
    // Stubbed - no ModelDownloader impl
    single { VoskRecognizer(androidApplication()) }
    single { BuiltInSTTRecognizer(androidApplication() as Context) }
    // // Removed ModelManagementViewModel - removed ViewModel
}