package com.abrothers.neuralreader

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings

/** Phone and Android details for the log, so a problem report says where it happened. */
object DeviceInfo {
    fun describe(ctx: Context): String {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Throwable) { "?" }
        return "DEVICE: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
            "patch ${Build.VERSION.SECURITY_PATCH}, ABI ${Build.SUPPORTED_ABIS.joinToString("/")}, " +
            "${Runtime.getRuntime().availableProcessors()} CPU cores, RAM ${mi.totalMem / 1048576} MB (free ${mi.availMem / 1048576} MB, low=${mi.lowMemory}), " +
            "app version $ver, ${engineLine(ctx)}"
    }

    /** Which TTS engine Android is using right now, and whether that is this app. */
    fun engineLine(ctx: Context): String = try {
        val eng = Settings.Secure.getString(ctx.contentResolver, "tts_default_synth")
        "default TTS engine: ${eng ?: "unknown"} (${if (eng == ctx.packageName) "this app is the default engine" else "this app is NOT the default engine"})"
    } catch (_: Throwable) { "default TTS engine: unknown" }
}
