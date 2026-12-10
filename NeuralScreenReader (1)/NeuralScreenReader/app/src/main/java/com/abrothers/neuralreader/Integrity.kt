package com.abrothers.neuralreader

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** Checks that this app still has its original name/package and was signed with the A Brothers key. */
object Integrity {
    private const val PACKAGE = "com.abrothers.neuralreader"
    private const val CERT = "16ED8554C96B1FCB9E561B3D9854A1A8EBA58E29F670911E52F1BBAA9962B4B8"

    @Volatile private var cached: Boolean? = null

    fun ok(ctx: Context): Boolean {
        cached?.let { return it }
        val r = try { check(ctx) } catch (_: Throwable) { false }
        cached = r
        if (!r) AppLog.add("INTEGRITY: this copy is not the original A Brothers build (package or signature changed).")
        return r
    }

    @Suppress("DEPRECATION")
    private fun check(ctx: Context): Boolean {
        if (ctx.packageName != PACKAGE) return false
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val i = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            i.signingInfo?.apkContentsSigners
        } else ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures
        if (sigs == null || sigs.isEmpty()) return false
        return sigs.all { s ->
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02X".format(it) } == CERT
        }
    }
}
