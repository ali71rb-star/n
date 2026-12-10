package com.abrothers.neuralreader

import android.content.Context
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Reads the encrypted voice files from the APK and decrypts them in memory only. */
object Crypt {
    private val k = byteArrayOf(0x41,0x42,0x72,0x6f,0x74,0x68,0x65,0x72,0x73,0x4e,0x65,0x75,0x72,0x61,0x6c,0x21)
    fun asset(ctx: Context, name: String): ByteArray {
        val key = ByteArray(16) { (k[it].toInt() xor 0x5A).toByte() }
        val iv = ByteArray(16) { (it * 7 + 3).toByte() }
        val c = Cipher.getInstance("AES/CTR/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return c.doFinal(ctx.assets.open(name).use { it.readBytes() })
    }
}
