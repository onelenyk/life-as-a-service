package dev.onelenyk.laas

import android.app.Application
import dev.onelenyk.laas.di.appModule
import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class MainApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        
        // Initialize Napier for logging
        Napier.base(DebugAntilog())
        
        startKoin {
            androidContext(this@MainApplication)
            modules(appModule)
        }
    }
}
