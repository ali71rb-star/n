package com.abrothers.neuralreader

import android.content.Context

/** Reads the bundled voice files from the APK (no encryption for now). */
object Crypt {
    fun asset(ctx: Context, name: String): ByteArray = ctx.assets.open(name).use { it.readBytes() }
}
