package com.abrothers.neuralreader

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** Downloads neural voice packs into the app's private storage. */
object VoiceStore {
    private const val OK_FILE = ".ok"

    fun dir(ctx: Context, v: Voice) = File(ctx.filesDir, "voices/${v.pack}")

    fun installed(ctx: Context, v: Voice): Boolean = v.bundled || File(dir(ctx, v), OK_FILE).exists()

    fun delete(ctx: Context, v: Voice) { dir(ctx, v).deleteRecursively() }

    /** Returns null on success, otherwise a short error text. */
    fun download(ctx: Context, v: Voice, onProgress: (Int) -> Unit, cancel: AtomicBoolean): String? {
        val tmp = File(ctx.filesDir, "voices/${v.pack}.tmp")
        val errors = ArrayList<String>()
        for (src in v.sources) {
            if (cancel.get()) return "Cancelled"
            tmp.deleteRecursively()
            tmp.mkdirs()
            try {
                when (src) {
                    is Source.Archive -> downloadArchive(src.url, tmp, onProgress, cancel)
                }
                if (cancel.get()) { tmp.deleteRecursively(); return "Cancelled" }
                val model = tmp.walkTopDown().firstOrNull { it.isFile && it.extension == "onnx" }
                val tokens = tmp.walkTopDown().firstOrNull { it.isFile && it.name == "tokens.txt" }
                val voicesBin = tmp.walkTopDown().firstOrNull { it.isFile && it.name == "voices.bin" }
                if (model == null || tokens == null || (v.kind == Kind.KOKORO && voicesBin == null))
                    throw IllegalStateException("downloaded pack is incomplete")
                val target = dir(ctx, v)
                target.deleteRecursively()
                target.parentFile?.mkdirs()
                if (!tmp.renameTo(target)) throw IllegalStateException("could not move voice into place")
                File(target, OK_FILE).writeText("ok")
                AppLog.add("Voice ${v.name} installed")
                return null
            } catch (e: Throwable) {
                val msg = "${src.describe()}: ${e.message ?: e.javaClass.simpleName}"
                errors.add(msg)   // another source may still work; only reported if all fail
            }
        }
        tmp.deleteRecursively()
        val all = errors.joinToString("; ")
        AppLog.add("Download failed - $all")
        return all.ifEmpty { "no download source" }
    }

    private fun Source.describe() = when (this) {
        is Source.Archive -> url.substringAfterLast('/')
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "NeuralScreenReader/1.0")
        val code = c.responseCode
        if (code != 200) { c.disconnect(); throw IllegalStateException("HTTP $code") }
        return c
    }

    private class Counting(input: InputStream, val onBytes: (Long) -> Unit) : FilterInputStream(input) {
        var total = 0L
        override fun read(): Int { val b = super.read(); if (b >= 0) { total++; onBytes(total) }; return b }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) { total += n; onBytes(total) }
            return n
        }
    }

    private fun downloadArchive(url: String, out: File, onProgress: (Int) -> Unit, cancel: AtomicBoolean) {
        val c = open(url)
        try {
            val size = c.contentLengthLong
            var lastPct = -1
            val counting = Counting(c.inputStream) { bytes ->
                if (size > 0) {
                    val pct = (bytes * 100 / size).toInt().coerceIn(0, 99)
                    if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                }
            }
            TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(counting, 1 shl 16))).use { tar ->
                val root = out.canonicalPath
                while (true) {
                    if (cancel.get()) return
                    val e = tar.nextTarEntry ?: break
                    if (!e.isFile) continue
                    // drop the first folder of the archive, keep the rest
                    val rel = e.name.substringAfter('/', e.name)
                    val f = File(out, rel)
                    if (!f.canonicalPath.startsWith(root + File.separator)) continue   // safety
                    f.parentFile?.mkdirs()
                    f.outputStream().use { o -> tar.copyTo(o, 1 shl 16) }
                }
            }
            onProgress(100)
        } finally {
            c.disconnect()
        }
    }
}
