package com.abrothers.neuralreader

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Reads the text of whatever is focused, clicked or opened on the screen. */
class ReaderService : AccessibilityService() {
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var lastText = ""
    private var lastTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = Prefs(this)
        AppLog.add("Screen reader service connected")
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || !::prefs.isInitialized || !prefs.readScreen) return
        if (e.packageName?.toString() == packageName) return   // do not read our own settings screen
        try {
            when (e.eventType) {
                AccessibilityEvent.TYPE_VIEW_FOCUSED,
                AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,
                AccessibilityEvent.TYPE_VIEW_CLICKED,
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
                AccessibilityEvent.TYPE_VIEW_SELECTED -> say(textOf(e), true)

                AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> say(textOf(e), false)

                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    if (prefs.readWholeScreen) {
                        handler.removeCallbacksAndMessages(null)
                        handler.postDelayed({ say(wholeScreen(), true) }, 500)
                    } else {
                        say(textOf(e), true)
                    }
                }
            }
        } catch (t: Throwable) {
            AppLog.error("onAccessibilityEvent", t)
        }
    }

    override fun onInterrupt() {
        App.speech.stop()
    }

    override fun onDestroy() {
        App.speech.stop()
        super.onDestroy()
    }

    private fun say(text: String, interrupt: Boolean) {
        val t = text.trim()
        if (t.isEmpty()) return
        val now = System.currentTimeMillis()
        if (t == lastText && now - lastTime < 400) return
        lastText = t
        lastTime = now
        App.speech.speak(t, interrupt)
    }

    private fun textOf(e: AccessibilityEvent): String {
        val parts = ArrayList<String>()
        e.text?.forEach { if (!it.isNullOrBlank()) parts.add(it.toString()) }
        if (parts.isEmpty()) e.contentDescription?.let { if (it.isNotBlank()) parts.add(it.toString()) }
        if (parts.isEmpty()) e.source?.let { collect(it, parts, 0, 3) }
        return parts.joinToString(". ")
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int, maxDepth: Int) {
        val t = node.text?.toString()
        val d = node.contentDescription?.toString()
        when {
            !t.isNullOrBlank() -> out.add(t)
            !d.isNullOrBlank() -> out.add(d)
        }
        if (out.isEmpty() && depth < maxDepth) {
            for (i in 0 until node.childCount) {
                val c = node.getChild(i) ?: continue
                collect(c, out, depth + 1, maxDepth)
                if (out.size >= 6) break
            }
        }
    }

    private fun wholeScreen(): String {
        val root = rootInActiveWindow ?: return ""
        if (root.packageName?.toString() == packageName) return ""
        val parts = ArrayList<String>()
        var chars = 0
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (chars > 4000 || depth > 25) return
            if (!n.isVisibleToUser) return
            val t = n.text?.toString()?.takeIf { it.isNotBlank() }
                ?: n.contentDescription?.toString()?.takeIf { it.isNotBlank() }
            if (t != null) { parts.add(t); chars += t.length }
            for (i in 0 until n.childCount) { n.getChild(i)?.let { walk(it, depth + 1) } }
        }
        walk(root, 0)
        return parts.joinToString(". ")
    }
}
