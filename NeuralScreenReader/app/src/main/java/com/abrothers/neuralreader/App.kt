package com.abrothers.neuralreader

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        core = TtsCore(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // free the voices only when the system is really short of memory
        if (level >= TRIM_MEMORY_COMPLETE) core.unloadAll()
    }

    companion object {
        lateinit var core: TtsCore
            private set
    }
}
