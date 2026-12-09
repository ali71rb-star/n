package com.abrothers.neuralreader

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.attach(java.io.File(filesDir, "last-run.log"))
        reportLastExit()
        core = TtsCore(this)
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
                val t = e.traceInputStream?.bufferedReader()?.readLines().orEmpty()
                val keep = t.filter { it.startsWith("signal") || it.startsWith("Abort") || it.contains("libsherpa") || it.contains("libonnx") || it.contains("backtrace") }
                AppLog.add("Crash trace:\n" + keep.take(14).joinToString("\n"))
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
