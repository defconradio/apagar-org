package org.apagar.androidApp

import android.app.Application
import org.apagar.shared.di.androidSpeechModule
import org.apagar.shared.di.initKoin
import org.apagar.shared.di.initLogger
import org.apagar.shared.domain.service.AndroidAuthBrowserBridge
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger

class AndroidApp : Application() {
    override fun onCreate() {
        super.onCreate()

        AndroidAuthBrowserBridge.initialize(this)
        initLogger(isDebug = BuildConfig.DEBUG)

        initKoin {
            if (BuildConfig.DEBUG) {
                androidLogger()
            }
            androidContext(this@AndroidApp)
            modules(androidSpeechModule)
        }
    }
}
