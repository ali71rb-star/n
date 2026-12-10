package com.abrothers.neuralreader

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * Nawa-TTS (Urdu, MIT licence, mahwizzzz): one small ONNX file, letters in -> sound out.
 * Inputs: tokens (int64 [1,n]), speaker (int64 [1]: 0 female, 1 male), pace (float [1]); output: audio (float).
 */
class NawaRunner private constructor(private val env: OrtEnvironment, private val session: OrtSession, private val ids: Map<Char, Long>) {
    val rate = 22050

    @Synchronized
    fun generate(text: String, speaker: Int, pace: Float): FloatArray {
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return FloatArray(0)
        val t1 = OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), longArrayOf(1, tokens.size.toLong()))
        val t2 = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(speaker.toLong())), longArrayOf(1))
        val t3 = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(pace.coerceIn(0.5f, 2.5f))), longArrayOf(1))
        try {
            session.run(mapOf("tokens" to t1, "speaker" to t2, "pace" to t3)).use { res ->
                val v = res[0].value
                return when (v) {
                    is Array<*> -> (v.firstOrNull() as? FloatArray) ?: FloatArray(0)
                    is FloatArray -> v
                    else -> FloatArray(0)
                }
            }
        } finally { t1.close(); t2.close(); t3.close() }
    }

    /** Letters the model knows; Arabic-style letter forms are turned into the Urdu ones, the rest is skipped. */
    private fun tokenize(text: String): LongArray {
        val out = ArrayList<Long>(text.length)
        var lastSpace = true
        for (raw in text) {
            val c = when (raw) {
                'ك' -> 'ک'; 'ي', 'ى' -> 'ی'; 'ه' -> 'ہ'; 'ة' -> 'ۃ'; '.' -> '۔'; ',' -> '،'; '?' -> '؟'
                '\n', '\t' -> ' '
                else -> raw
            }
            val id = ids[c] ?: continue
            if (c == ' ') { if (lastSpace) continue; lastSpace = true } else lastSpace = false
            out.add(id)
        }
        return out.toLongArray()
    }

    fun close() { try { session.close() } catch (_: Throwable) { } }

    companion object {
        @Volatile private var instance: NawaRunner? = null

        @Volatile private var failure: Throwable? = null

        private fun chain(e: Throwable): String {
            val sb = StringBuilder()
            var c: Throwable? = e; var n = 0
            while (c != null && n < 5) {
                sb.append(if (n == 0) "" else " <- caused by ").append(c.javaClass.name).append(": ").append(c.message)
                c.stackTrace.take(3).forEach { sb.append(" @").append(it.className.substringAfterLast('.')).append('.').append(it.methodName).append(':').append(it.lineNumber) }
                c = c.cause; n++
            }
            return sb.toString()
        }

        /** Says WHY the Urdu voice could not start: which class or native file is missing or broken. */
        private fun diagnose(ctx: Context) {
            try {
                val dir = java.io.File(ctx.applicationInfo.nativeLibraryDir)
                AppLog.add("NAWA WHY: native files on this phone: " + (dir.list()?.sorted()?.joinToString(", ") ?: "none") + " (ABI " + android.os.Build.SUPPORTED_ABIS.joinToString("/") + ")")
            } catch (e: Throwable) { AppLog.add("NAWA WHY: cannot list native files: $e") }
            for (lib in listOf("onnxruntime", "onnxruntime4j_jni")) {
                try { System.loadLibrary(lib); AppLog.add("NAWA WHY: native library $lib loads OK") }
                catch (e: Throwable) { AppLog.add("NAWA WHY: native library $lib FAILED to load: ${e.message}") }
            }
            try { Class.forName("ai.onnxruntime.OrtEnvironment", false, NawaRunner::class.java.classLoader); AppLog.add("NAWA WHY: class OrtEnvironment is inside the app") }
            catch (e: Throwable) { AppLog.add("NAWA WHY: class OrtEnvironment is NOT inside the app: $e") }
        }

        @Synchronized
        fun get(ctx: Context): NawaRunner {
            instance?.let { return it }
            failure?.let { throw it }
            try { return create(ctx) }
            catch (e: Throwable) {
                AppLog.add("NAWA WHY: the Urdu voice (Ayesha/Bilal) could not start: " + chain(e))
                diagnose(ctx)
                failure = e
                throw e
            }
        }

        private fun create(ctx: Context): NawaRunner {
            val t0 = System.currentTimeMillis()
            val env = OrtEnvironment.getEnvironment()
            val model = Crypt.asset(ctx, "nawa/nawa_fp32.onnx")
            val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4)) }
            val session = env.createSession(model, opts)
            val symbols = JSONObject(String(Crypt.asset(ctx, "nawa/tokenizer.json"), Charsets.UTF_8)).getJSONArray("symbols")
            val ids = HashMap<Char, Long>()
            for (i in 0 until symbols.length()) { val s = symbols.getString(i); if (s.length == 1) ids[s[0]] = i.toLong() }
            val r = NawaRunner(env, session, ids)
            r.generate("ہے", 0, 1f)   // warm-up
            AppLog.add("Nawa Urdu voice loaded in ${System.currentTimeMillis() - t0} ms")
            instance = r
            return r
        }
    }
}
