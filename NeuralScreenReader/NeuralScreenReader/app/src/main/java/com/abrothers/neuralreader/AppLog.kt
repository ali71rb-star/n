package com.abrothers.neuralreader

import android.util.Log

/** Small in-memory log, shown in the app under "Show Log" so problems can be copied and reported. */
object AppLog {
    private val lines = ArrayList<String>()
    private var file: java.io.File? = null

    /** Keeps the log in a file too, so it survives a crash of the app. */
    @Synchronized
    fun attach(f: java.io.File) {
        file = f
        try {
            if (f.exists()) {
                val old = f.readLines().takeLast(60)
                if (old.isNotEmpty()) { lines.add("--- log of the previous run ---"); lines.addAll(old); lines.add("--- this run ---") }
                f.delete()
            }
        } catch (_: Throwable) { }
    }

    @Synchronized
    fun add(msg: String) {
        Log.i("NeuralReader", msg)
        lines.add(msg)
        try { file?.appendText(msg.replace('\n', ' ') + "\n") } catch (_: Throwable) { }
        while (lines.size > 200) lines.removeAt(0)
    }

    @Synchronized
    fun error(where: String, e: Throwable) = add("$where: ${e.javaClass.simpleName}: ${e.message}")

    @Synchronized
    fun text(): String = if (lines.isEmpty()) "(empty)" else lines.joinToString("\n")

    @Synchronized
    fun last(n: Int): String = lines.takeLast(n).joinToString("\n")

    @Synchronized
    fun clear() = lines.clear()
}
