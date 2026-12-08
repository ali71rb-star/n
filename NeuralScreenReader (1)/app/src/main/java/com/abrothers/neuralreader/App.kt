package com.abrothers.neuralreader

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        core = TtsCore(this)
    }

    companion object {
        lateinit var core: TtsCore
            private set
    }
}
