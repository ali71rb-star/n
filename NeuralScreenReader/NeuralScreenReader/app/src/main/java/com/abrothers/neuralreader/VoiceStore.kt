package com.abrothers.neuralreader

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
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
    /** [onProgress] gets (bytes downloaded so far, total bytes or -1); while unpacking it gets (-1, percent 0..100). */
    fun download(ctx: Context, v: Voice, onProgress: (Long, Long) -> Unit, cancel: AtomicBoolean): String? {
        val tmp = File(ctx.filesDir, "voices/${v.pack}.tmp")
        val errors = ArrayList<String>()
        for (src in v.sources) {
            if (cancel.get()) return "Cancelled"
            tmp.deleteRecursively()
            tmp.mkdirs()
            try {
                when (src) {
                    is Source.Archive -> downloadArchive(src.url, tmp, onProgress, cancel)
                    is Source.Files -> for (u in src.urls) {
                        if (cancel.get()) break
                        ParallelDownloader.fetch(u, File(tmp, u.substringAfterLast('/')), 4, onProgress, cancel)
                    }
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
        is Source.Files -> urls.first().substringAfterLast('/') + " (+ ${urls.size - 1} files)"
    }

    /** Exact size in bytes of the first download source, or -1 if it cannot be found out. */
    fun remoteSize(v: Voice): Long {
        val urls = when (val src = v.sources.firstOrNull()) {
            is Source.Archive -> listOf(src.url)
            is Source.Files -> src.urls
            else -> return -1
        }
        var sum = 0L
        for (u in urls) {
            val n = try {
                val c = URL(u).openConnection() as HttpURLConnection
                c.requestMethod = "HEAD"
                c.connectTimeout = 15000
                c.readTimeout = 15000
                c.instanceFollowRedirects = true
                c.setRequestProperty("User-Agent", "NeuralScreenReader/1.0")
                val r = if (c.responseCode == 200) c.contentLengthLong else -1
                c.disconnect()
                r
            } catch (e: Throwable) { -1L }
            if (n < 0) return -1
            sum += n
        }
        return sum
    }

    fun mb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)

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

    /** Downloads the archive over several connections, then unpacks it. (-1, -1) means "unpacking". */
    private fun downloadArchive(url: String, out: File, onProgress: (Long, Long) -> Unit, cancel: AtomicBoolean) {
        val archive = File(out.parentFile, out.name + ".tar.bz2")
        try {
            ParallelDownloader.fetch(url, archive, 8, onProgress, cancel)
            if (cancel.get()) return
            onProgress(-1, 0)
            val total = archive.length().coerceAtLeast(1)
            val counting = object : java.io.FilterInputStream(BufferedInputStream(archive.inputStream(), 1 shl 17)) {
                var n = 0L
                override fun read(): Int { val r = super.read(); if (r >= 0) n++; return r }
                override fun read(b: ByteArray, o: Int, l: Int): Int { val r = super.read(b, o, l); if (r > 0) n += r; return r }
            }
            var lastPct = -1
            TarArchiveInputStream(BZip2CompressorInputStream(counting)).use { tar ->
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
                    f.outputStream().use { o ->
                        val buf = ByteArray(1 shl 16)
                        while (true) {
                            val r = tar.read(buf)
                            if (r < 0) break
                            o.write(buf, 0, r)
                            val pct = (counting.n * 100 / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) { lastPct = pct; onProgress(-1, pct.toLong()) }
                        }
                    }
                }
            }
            onProgress(-1, 100)
        } finally {
            archive.delete()
        }
    }
}

/** Downloads a missing default voice in the background (used by the engine, no screen needed). */
object BackgroundDownloads {
    private val running = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun isRunning(pack: String) = running.containsKey(pack)

    fun ensure(ctx: Context, v: Voice) {
        if (VoiceStore.installed(ctx, v) || running.putIfAbsent(v.pack, true) != null) return
        val app = ctx.applicationContext
        Thread {
            AppLog.add("Downloading ${Voices.packTitle(v)} in the background")
            val err = VoiceStore.download(app, v, { _, _ -> }, AtomicBoolean(false))
            running.remove(v.pack)
            if (err == null) { App.core.preload() }
        }.start()
    }
}
