package com.abrothers.neuralreader

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.attach(java.io.File(filesDir, "last-run.log"))
        reportLastExit()
        AppLog.add(DeviceInfo.describe(this))
        core = TtsCore(this)
        core.preload()
    }

    /** If the app was killed by a crash in the native engine, say so (Android 11+). */
    private fun reportLastExit() {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        try {
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            val e = am.getHistoricalProcessExitReasons(packageName, 0, 3).firstOrNull() ?: return
            val kind = when (e.reason) {
                android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE CRASH"
                android.app.ApplicationExitInfo.REASON_CRASH -> "JAVA CRASH"
                android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "KILLED: LOW MEMORY"
                android.app.ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                else -> "exit reason ${e.reason}"
            }
            AppLog.add("Last exit: $kind - ${e.description}")
            if (e.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE) {
                val raw = String(e.traceInputStream?.readBytes() ?: ByteArray(0), Charsets.ISO_8859_1)
                val words = Regex("[ -~]{6,}").findAll(raw).map { it.value.replace(Regex("/data/app/[^/]*/[^/]*/"), "") }.distinct().toList()
                AppLog.add("Crash trace:\n" + words.take(30).joinToString("\n"))
            }
        } catch (_: Throwable) { }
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
