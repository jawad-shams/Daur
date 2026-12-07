package com.daur.app.track

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Spoken updates through the phone's own text-to-speech engine. English voices from Google's
 * speech engine work offline once their voice data is on the phone. Music is lowered while it speaks.
 */
class Voice(context: Context) : TextToSpeech.OnInitListener {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .build()
    private var ready = false
    private var pending = mutableListOf<String>()
    private var n = 0
    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val uk = tts.isLanguageAvailable(Locale.UK)
        tts.language = if (uk >= TextToSpeech.LANG_AVAILABLE) Locale.UK else Locale.US
        tts.setAudioAttributes(attrs)
        tts.setSpeechRate(1.0f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                audio.abandonAudioFocusRequest(focus)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                audio.abandonAudioFocusRequest(focus)
            }
        })
        ready = true
        pending.forEach { say(it) }
        pending.clear()
    }

    fun say(text: String) {
        if (!ready) {
            if (pending.size < 3) pending.add(text)
            return
        }
        audio.requestAudioFocus(focus)
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "daur-${n++}")
    }

    fun shutdown() {
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Exception) {
        }
        audio.abandonAudioFocusRequest(focus)
    }
}
