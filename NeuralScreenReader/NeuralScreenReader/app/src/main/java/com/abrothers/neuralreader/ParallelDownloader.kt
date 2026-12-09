package com.abrothers.neuralreader

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Downloads one file over several connections at once, so a fast line (20 MB/s) is really used. */
object ParallelDownloader {
    private const val CHUNK = 8L * 1024 * 1024

    private fun connect(url: String, range: String?): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "NeuralScreenReader/1.0")
        if (range != null) c.setRequestProperty("Range", range)
        return c
    }

    /** Total size if the server accepts byte ranges, otherwise -1. */
    private fun probe(url: String): Long {
        val c = connect(url, "bytes=0-0")
        try {
            if (c.responseCode != 206) return -1
            val range = c.getHeaderField("Content-Range") ?: return -1   // "bytes 0-0/12345"
            return range.substringAfterLast('/').trim().toLongOrNull() ?: -1
        } finally {
            c.disconnect()
        }
    }

    fun fetch(url: String, dest: File, connections: Int, onProgress: (Long, Long) -> Unit, cancel: AtomicBoolean) {
        val total = try { probe(url) } catch (e: Throwable) { -1 }
        if (total <= 0) { single(url, dest, onProgress, cancel); return }

        RandomAccessFile(dest, "rw").use { it.setLength(total) }
        val chunks = ((total + CHUNK - 1) / CHUNK).toInt()
        val nextChunk = AtomicInteger(0)
        val done = AtomicLong(0)
        val lastReport = AtomicLong(0)
        val failure = AtomicReference<Throwable?>(null)

        val workers = (1..minOf(connections, chunks)).map {
            thread(name = "dl") {
                try {
                    RandomAccessFile(dest, "rw").use { raf ->
                        val buf = ByteArray(64 * 1024)
                        while (failure.get() == null && !cancel.get()) {
                            val i = nextChunk.getAndIncrement()
                            if (i >= chunks) break
                            val start = i * CHUNK
                            val end = minOf(total, start + CHUNK) - 1
                            var attempt = 0
                            while (true) {
                                var got = 0L
                                try {
                                    val c = connect(url, "bytes=$start-$end")
                                    try {
                                        if (c.responseCode != 206) throw IOException("HTTP ${c.responseCode}")
                                        raf.seek(start)
                                        c.inputStream.use { input ->
                                            while (true) {
                                                if (cancel.get() || failure.get() != null) break
                                                val n = input.read(buf)
                                                if (n < 0) break
                                                raf.write(buf, 0, n)
                                                got += n
                                                val d = done.addAndGet(n.toLong())
                                                val last = lastReport.get()
                                                if (d - last >= 512 * 1024 && lastReport.compareAndSet(last, d)) onProgress(d, total)
                                            }
                                        }
                                    } finally {
                                        c.disconnect()
                                    }
                                    if (!cancel.get() && failure.get() == null && got != end - start + 1)
                                        throw IOException("short chunk")
                                    break
                                } catch (e: Throwable) {
                                    done.addAndGet(-got)
                                    attempt++
                                    if (attempt >= 3 || cancel.get()) throw e
                                }
                            }
                        }
                    }
                } catch (t: Throwable) {
                    failure.compareAndSet(null, t)
                }
            }
        }
        workers.forEach { it.join() }
        failure.get()?.let { throw it }
        if (!cancel.get()) onProgress(total, total)
    }

    /** Fallback: one plain connection. */
    private fun single(url: String, dest: File, onProgress: (Long, Long) -> Unit, cancel: AtomicBoolean) {
        val c = connect(url, null)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            var got = 0L
            var last = 0L
            c.inputStream.use { input ->
                dest.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (!cancel.get()) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        got += n
                        if (got - last >= 512 * 1024) { last = got; onProgress(got, total) }
                    }
                }
            }
            if (!cancel.get()) onProgress(got, if (total > 0) total else got)
        } finally {
            c.disconnect()
        }
    }
}
