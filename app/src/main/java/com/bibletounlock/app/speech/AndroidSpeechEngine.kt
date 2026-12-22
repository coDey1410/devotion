package com.bibletounlock.app.speech

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import java.util.Locale

/** The phone's own text-to-speech. Prefers voices stored on the phone, so narration works offline. */
class AndroidSpeechEngine(context: Context) : SpeechEngine {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val audio = this.context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) listener?.onInterrupted() }, main)
        .build()
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { listener?.onInterrupted() }
    }

    private var tts: TextToSpeech? = null
    private var ready = false
    private var listener: SpeechEngine.Listener? = null
    private var active = false

    override fun prepare(listener: SpeechEngine.Listener, onReady: (Boolean) -> Unit) {
        this.listener = listener
        if (ready) return onReady(true)
        tts?.shutdown()
        var created: TextToSpeech? = null
        created = TextToSpeech(context) { status ->
            // Can be called from inside the constructor, before `created` is set; posting avoids that.
            main.post {
                val engine = created
                if (engine != null && engine === tts) {
                    ready = status == TextToSpeech.SUCCESS && configure(engine)
                    onReady(ready)
                }
            }
        }
        tts = created
    }

    private fun configure(engine: TextToSpeech): Boolean {
        val locale = Locale.getDefault().takeIf { it.language == "en" } ?: Locale.US
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE &&
            engine.setLanguage(Locale.US) < TextToSpeech.LANG_AVAILABLE
        ) return false
        // Some engines throw here instead of returning null.
        runCatching {
            val current = engine.voice
            if (current == null || current.isNetworkConnectionRequired) {
                engine.voices.orEmpty()
                    .filter {
                        it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                    }
                    .maxWithOrNull(compareBy({ it.locale.country == locale.country }, { it.quality }))
                    ?.let(engine::setVoice)
            }
        }
        engine.setAudioAttributes(attributes)
        engine.setOnUtteranceProgressListener(Progress())
        return true
    }

    override fun speak(id: String, text: String, rate: Float): Boolean {
        val engine = tts?.takeIf { ready } ?: return false
        if (!active) {
            if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
            ContextCompat.registerReceiver(
                context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            active = true
        }
        engine.setSpeechRate(rate)
        val started = engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id) == TextToSpeech.SUCCESS
        // The voice's service may have died; reconnect on the next attempt.
        if (!started) ready = false
        return started
    }

    override fun stop() {
        if (ready) tts?.stop()
        if (active) {
            active = false
            audio.abandonAudioFocusRequest(focus)
            context.unregisterReceiver(unplugged)
        }
    }

    override fun release() {
        stop()
        listener = null
        ready = false
        tts?.shutdown()
        tts = null
    }

    /** Callbacks come from a binder thread. */
    private inner class Progress : UtteranceProgressListener() {
        override fun onStart(id: String) = deliver { onStart(id) }
        override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) = deliver { onWord(id, start) }
        override fun onDone(id: String) = deliver { onDone(id) }
        @Deprecated("Deprecated in Java")
        override fun onError(id: String) = deliver { onError(id) }
        override fun onError(id: String, errorCode: Int) = deliver { onError(id) }

        private fun deliver(event: SpeechEngine.Listener.() -> Unit) { main.post { listener?.event() } }
    }
}
