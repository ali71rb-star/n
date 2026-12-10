package com.abrothers.neuralreader

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var root: LinearLayout

    private lateinit var langSummary: TextView
    private lateinit var voiceSummary: TextView
    private lateinit var punctButton: Button
    private lateinit var numbersButton: Button
    private lateinit var engineNote: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        title = getString(R.string.app_name)
        if (!Integrity.ok(this)) {
            AlertDialog.Builder(this).setTitle("Unofficial copy")
                .setMessage("This copy was changed or re-signed, so it is not the original app by A Brothers. Please install the original version.")
                .setCancelable(false).setPositiveButton("Close") { _, _ -> finish() }.show()
            return
        }
        build()
        if (!prefs.firstRunDone) {
            prefs.firstRunDone = true
            offerMissing()
        }
    }

    /** Offers the default voices of the selected languages that are not on the phone yet, one pack after the other. */
    private fun offerMissing() {
        val missing = App.core.missingVoices()
        if (missing.isEmpty()) return
        val v = missing[0]
        AlertDialog.Builder(this)
            .setTitle("Download voices")
            .setMessage("The default voice for " + Langs.get(v.lang).name + " is not on the phone yet. " +
                "Next: " + Voices.packTitle(v) + ". Download it now?")
            .setPositiveButton("Download") { _, _ ->
                confirmDownload(v) { ok ->
                    if (ok) { App.core.preload() }
                    refresh()
                    if (ok) offerMissing()
                }
            }
            .setNegativeButton("Later", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        App.core.stopPreview()
        super.onPause()
    }

    // ------------------------------------------------------------------ layout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun build() {
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(scroll)

        // 1. TTS heading
        val h = TextView(this).apply {
            text = "TTS"
            textSize = 30f
            setTextColor(Color.parseColor("#1B5E20"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        }
        ViewCompat.setAccessibilityHeading(h, true)
        root.addView(h)

        // 2. Select Language
        addButton("Select Language") { chooseLanguages() }
        langSummary = addNote()

        // 3. Select Voices
        addButton("Select Voices") { chooseVoices() }
        voiceSummary = addNote()

        // 4. Play
        addButton("Play") { play() }
        addButton("Stop") { App.core.stopPreview() }

        // 5. Speed, pitch, volume
        addSeek("Speed", 25, ((prefs.speed - 0.5f) / 0.1f).toInt().coerceIn(0, 25),
            { p -> String.format("%.1fx", 0.5f + p * 0.1f) }) { p -> prefs.speed = 0.5f + p * 0.1f }
        addSeek("Pitch", 14, ((prefs.pitch - 0.7f) / 0.05f + 0.5f).toInt().coerceIn(0, 14),
            { p -> String.format("%.2f", 0.7f + p * 0.05f) }) { p -> prefs.pitch = 0.7f + p * 0.05f }
        addSeek("Volume", 18, ((prefs.volume - 0.2f) / 0.1f + 0.5f).toInt().coerceIn(0, 18),
            { p -> "${(20 + p * 10)} percent" }) { p -> prefs.volume = 0.2f + p * 0.1f }

        // 6. Punctuation, emoji, numbers
        punctButton = addButton("Punctuation") { choosePunctuation() }
        addCheck("Read emoji", prefs.readEmoji) { prefs.readEmoji = it }
        numbersButton = addButton("Numbers Voice") { chooseNumbers() }

        // 7. Engine
        addHeading("Engine")
        addButton("Set as default TTS engine") {
            try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            catch (e: Throwable) { try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Throwable) { toast("Cannot open settings") } }
        }
        engineNote = addNote()
        engineNote.text = "In Android Settings open Text-to-speech output, choose \"Neural TTS by A Brothers\" as the preferred engine."

        addButton("Show Log") { showLog() }
        addButton("Contact Us") { contactUs() }
    }

    private fun addHeading(t: String) {
        val v = TextView(this).apply {
            text = t
            textSize = 22f
            setTextColor(Color.parseColor("#1B5E20"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, dp(22), 0, dp(6))
        }
        ViewCompat.setAccessibilityHeading(v, true)
        root.addView(v)
    }

    private fun addButton(t: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            text = t
            textSize = 18f
            isAllCaps = false
            minimumHeight = dp(60)
            setOnClickListener { onClick() }
        }
        root.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return b
    }

    private fun addNote(): TextView {
        val v = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#333333"))
            setPadding(dp(4), 0, dp(4), dp(10))
        }
        root.addView(v)
        return v
    }

    private fun addCheck(t: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val c = CheckBox(this).apply {
            text = t
            textSize = 18f
            minimumHeight = dp(56)
            isChecked = checked
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        root.addView(c)
    }

    private fun addSeek(name: String, max: Int, initial: Int, fmt: (Int) -> String, onChange: (Int) -> Unit) {
        val label = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.BLACK)
            text = "$name: ${fmt(initial)}"
            setPadding(0, dp(14), 0, 0)
        }
        val sb = SeekBar(this).apply {
            this.max = max
            progress = initial
            contentDescription = name
            minimumHeight = dp(48)
        }
        ViewCompat.setStateDescription(sb, fmt(initial))
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                label.text = "$name: ${fmt(p)}"
                ViewCompat.setStateDescription(sb, fmt(p))
                if (fromUser) onChange(p)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        root.addView(label)
        root.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    // ------------------------------------------------------------------ state

    private fun refresh() {
        val langs = Langs.all.filter { it.code in prefs.enabledLangs }
        langSummary.text = "Selected: " + langs.joinToString(", ") { it.name }
        voiceSummary.text = langs.joinToString("\n") { l ->
            "${l.name}: ${Voices.byId(prefs.voiceFor(l.code))?.name ?: "-"}"
        }
        punctButton.text = "Punctuation: " + listOf("None", "Some", "All")[prefs.punctuation.coerceIn(0, 2)]
        numbersButton.text = "Numbers Voice: " + numbersName(prefs.numbersLang)
    }

    private fun numbersName(code: String) = if (code == "auto") "Same language as the text" else Langs.get(code).name

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    // ------------------------------------------------------------------ dialogs

    private fun chooseLanguages() {
        val all = Langs.all
        val checked = BooleanArray(all.size) { all[it].code in prefs.enabledLangs }
        AlertDialog.Builder(this)
            .setTitle("Select Language")
            .setMultiChoiceItems(all.map { it.name }.toTypedArray(), checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Save") { _, _ ->
                val sel = all.filterIndexed { i, _ -> checked[i] }.map { it.code }.toSet()
                if (sel.isEmpty()) toast("Choose at least one language")
                else {
                    prefs.enabledLangs = sel
                    if (prefs.numbersLang != "auto" && prefs.numbersLang !in sel) prefs.numbersLang = "auto"
                    refresh()
                    offerMissing()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseVoices() {
        val langs = Langs.all.filter { it.code in prefs.enabledLangs }
        val items = langs.map { "${it.name}: ${Voices.byId(prefs.voiceFor(it.code))?.name}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Select Voices")
            .setItems(items) { _, which -> pickVoice(langs[which]) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun pickVoice(lang: Lang) {
        val list = Voices.forLang(lang.code)
        val labels = list.map {
            when {
                VoiceStore.installed(this, it) -> it.name
                else -> it.name + " (download)"
            }
        }.toTypedArray()
        var sel = list.indexOfFirst { it.id == prefs.voiceFor(lang.code) }.coerceAtLeast(0)
        val dlg = AlertDialog.Builder(this)
            .setTitle("${lang.name} voice")
            .setSingleChoiceItems(labels, sel) { _, which -> sel = which }
            .setPositiveButton("Save") { _, _ ->
                val v = list[sel]
                if (VoiceStore.installed(this, v)) {
                    prefs.setVoice(lang.code, v.id)
                    App.core.preload()
                    refresh()
                } else {
                    confirmDownload(v) { ok ->
                        if (ok) { prefs.setVoice(lang.code, v.id); App.core.preload() }
                        refresh()
                    }
                }
            }
            .setNeutralButton("Play sample", null)
            .setNegativeButton("Cancel", null)
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val msg = App.core.playVoiceSample(list[sel]) { made ->
                if (made == 0L) runOnUiThread { toast("No sound was made.\n" + AppLog.last(3)) }
            }
            if (msg != null) toast(msg)
        }
    }

    /** Looks up the exact size, tells the pack name and its voices, then downloads on "Download". */
    private fun confirmDownload(v: Voice, done: (Boolean) -> Unit) {
        toast("Checking the download size ...")
        val app = applicationContext
        Thread {
            val size = VoiceStore.remoteSize(v)
            runOnUiThread {
                val sizeText = if (size > 0) VoiceStore.mb(size) else "about ${v.sizeMb} MB"
                AlertDialog.Builder(this)
                    .setTitle("Download " + v.name)
                    .setMessage(Voices.packTitle(v) + "\n\nDownload size: " + sizeText + "\nWi-Fi is recommended." +
                        (if (v.kind == Kind.KOKORO) "\n\nNote: this is a heavy voice. On many phones it speaks slower than real time, so there can be long delays. Piper voices are much faster." else ""))
                    .setPositiveButton("Download") { _, _ -> downloadVoice(v, done) }
                    .setNegativeButton("Cancel") { _, _ -> done(false) }
                    .show()
            }
        }.start()
    }

    private fun downloadVoice(v: Voice, done: (Boolean) -> Unit) {
        val title = Voices.packTitle(v)
        val text = TextView(this).apply {
            textSize = 18f
            setPadding(dp(24), dp(16), dp(24), dp(8))
            this.text = title + "\n0.0 MB of ... (0%)"
        }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, dp(8), dp(8))
            addView(text)
            addView(bar)
        }
        val cancel = AtomicBoolean(false)
        val dlg = AlertDialog.Builder(this)
            .setTitle("Downloading " + v.name)
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancel.set(true) }
            .create()
        dlg.show()
        val app = applicationContext
        Thread {
            var lastSaid = -1
            val err = VoiceStore.download(app, v, { got, total ->
                runOnUiThread {
                    if (got < 0) {
                        val up = total.toInt().coerceIn(0, 100)
                        bar.isIndeterminate = false
                        bar.progress = up
                        text.text = title + "\nUnpacking ... " + up + "%"
                        if (up / 10 != lastSaid || up == 0) {
                            lastSaid = up / 10
                            text.announceForAccessibility("Unpacking " + v.name + " " + up + " percent")
                        }
                    } else {
                        val pct = if (total > 0) (got * 100 / total).toInt().coerceIn(0, 100) else 0
                        bar.progress = pct
                        text.text = title + "\n" + VoiceStore.mb(got) + " of " +
                            (if (total > 0) VoiceStore.mb(total) else "...") + " (" + pct + "%)"
                        if (pct / 10 != lastSaid && total > 0) {
                            lastSaid = pct / 10
                            text.announceForAccessibility(v.name + " " + pct + " percent")
                        }
                    }
                }
            }, cancel)
            runOnUiThread {
                try { dlg.dismiss() } catch (_: Throwable) { }
                when {
                    err == null -> { toast(v.name + " is ready"); done(true) }
                    err == "Cancelled" -> { toast("Download cancelled"); done(false) }
                    else -> {
                        AlertDialog.Builder(this)
                            .setTitle("Download failed")
                            .setMessage("$err\n\nCheck the internet connection and try again.")
                            .setPositiveButton("OK", null).show()
                        done(false)
                    }
                }
            }
        }.start()
    }

    private fun choosePunctuation() {
        val names = arrayOf("None (do not speak punctuation)", "Some (speak symbols like @ # % &)", "All (speak every mark)")
        var sel = prefs.punctuation.coerceIn(0, 2)
        AlertDialog.Builder(this)
            .setTitle("Punctuation")
            .setSingleChoiceItems(names, sel) { _, w -> sel = w }
            .setPositiveButton("Save") { _, _ -> prefs.punctuation = sel; refresh() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseNumbers() {
        val codes = mutableListOf("auto")
        codes.addAll(listOf("en", "ur", "hi").filter { it in prefs.enabledLangs })
        val names = codes.map { numbersName(it) }.toTypedArray()
        var sel = codes.indexOf(prefs.numbersLang).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Numbers Voice")
            .setSingleChoiceItems(names, sel) { _, w -> sel = w }
            .setPositiveButton("Save") { _, _ -> prefs.numbersLang = codes[sel]; refresh() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Plays every selected language one after the other, each with its own voice. */
    private fun play() {
        val langs = Langs.all.filter { it.code in prefs.enabledLangs }
        val sb = StringBuilder()
        for (l in langs) sb.append(l.sample).append("\n")
        AppLog.add("Play: " + langs.joinToString(", ") { it.name + "=" + (Voices.byId(prefs.voiceFor(it.code))?.name ?: "?") })
        App.core.playPreview(sb.toString(), null) { made ->
            if (made == 0L) runOnUiThread { toast("No sound was made.\n" + AppLog.last(3)) }
        }
    }

    private fun contactUs() {
        AlertDialog.Builder(this)
            .setTitle("Contact Us on WhatsApp")
            .setMessage("This phone information will be put in your message:\n\n" + Contact.info(this) + "\n\n" + Contact.FOOTER)
            .setPositiveButton("Open WhatsApp") { _, _ -> if (!Contact.open(this)) toast("Could not open WhatsApp") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showLog() {
        val tv = TextView(this).apply { text = AppLog.text(); textSize = 14f; setPadding(dp(16), dp(8), dp(16), dp(8)); setTextIsSelectable(true) }
        val sv = ScrollView(this).apply { addView(tv) }
        AlertDialog.Builder(this)
            .setTitle("Log")
            .setView(sv)
            .setPositiveButton("Copy") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("log", AppLog.text()))
                toast("Copied")
            }
            .setNeutralButton("Clear") { _, _ -> AppLog.clear() }
            .setNegativeButton("Close", null)
            .show()
    }
}
