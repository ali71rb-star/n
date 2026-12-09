package com.abrothers.neuralreader

import android.content.Context
import android.content.res.AssetManager
import java.io.File
import java.io.IOException

/** The Piper voices need the eSpeak data as real files; it is copied out of the APK once. */
object EspeakData {
    private const val VERSION = 2

    @Synchronized
    fun ensure(ctx: Context): File {
        val dst = File(ctx.filesDir, "espeak-ng-data")
        val marker = File(ctx.filesDir, "espeak-ng-data.ok$VERSION")
        if (marker.exists() && File(dst, "phontab").isFile) return dst
        dst.deleteRecursively()
        copy(ctx.assets, "espeak-ng-data", dst)
        val n = dst.walkTopDown().count { it.isFile }
        AppLog.add("eSpeak data ready ($n files, phontab=${File(dst, "phontab").isFile})")
        marker.writeText("ok")
        return dst
    }

    private fun copy(am: AssetManager, path: String, dst: File) {
        val names = am.list(path)
        if (names.isNullOrEmpty()) {
            try {
                dst.parentFile?.mkdirs()
                am.open(path).use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 16) } }
            } catch (e: IOException) {
                dst.mkdirs()   // an empty folder
            }
        } else {
            dst.mkdirs()
            for (n in names) copy(am, "$path/$n", File(dst, n))
        }
    }
}
