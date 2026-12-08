package com.abrothers.neuralreader

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        speech = SpeechManager(this)
    }

    companion object {
        lateinit var speech: SpeechManager
            private set
    }
}
