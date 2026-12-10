package com.abrothers.neuralreader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/** "Contact Us": builds the phone-info message and opens WhatsApp. */
object Contact {
    // Number as given by the developer (0347758735 -> +92347758735). Only 10 digits: please double check. Change it here only.
    const val WHATSAPP_NUMBER = "92347758735"

    private fun soc(): String =
        if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim() + " (hardware ${Build.HARDWARE})"
        else "${Build.HARDWARE} / board ${Build.BOARD}"

    fun info(ctx: Context): String {
        val target = try { ctx.applicationInfo.targetSdkVersion } catch (_: Throwable) { 0 }
        val sdk = Build.VERSION.SDK_INT
        val patch = if (Build.VERSION.SDK_INT >= 23) Build.VERSION.SECURITY_PATCH else "unknown"
        return "Phone manufacturer: ${Build.MANUFACTURER}\nBrand: ${Build.BRAND}\nDevice name: ${Build.DEVICE}\nModel: ${Build.MODEL}\n" +
            "Security patch level: $patch\nProcessor: ${soc()}\nCPU architecture: ${Build.SUPPORTED_ABIS.joinToString("/")}\n" +
            "Android version: ${Build.VERSION.RELEASE} (SDK $sdk)\nApp target SDK: $target"
    }

    const val FOOTER = "This information is taken only so the developer can find and fix bugs."

    fun message(ctx: Context): String =
        "Hello A Brothers,\n\n" + info(ctx) + "\n\n" + FOOTER + "\n\nMy message: "

    fun open(ctx: Context): Boolean = try {
        val uri = Uri.parse("https://wa.me/$WHATSAPP_NUMBER?text=" + Uri.encode(message(ctx)))
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: Throwable) { false }
}
