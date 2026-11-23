package com.bsbapp

import android.app.Application
import com.bsbapp.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class BsbApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@BsbApplication)
            modules(appModule)
        }
    }
}
