package com.abrothers.neuralreader

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech

/** Gives the system a sample sentence for the chosen language. */
class GetSampleTextActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lang = Langs.fromTag(intent?.getStringExtra("language")) ?: Langs.get("en")
        val result = Intent()
        result.putExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT, lang.sample)
        setResult(RESULT_OK, result)
        finish()
    }
}
