package app.lamplight.reader

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

class ReaderSpeech(context: Context) : TextToSpeech.OnInitListener {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    var rate: Float = 1f
    var onDone: (() -> Unit)? = null
    private var player: MediaPlayer? = null
    private var sampleDone: (() -> Unit)? = null

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        engine?.language = Locale.US
        engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                main.post { onDone?.invoke() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { onDone?.invoke() }
            }
        })
    }

    fun speak(text: String, utteranceId: String) {
        val tts = engine ?: return
        if (!ready) return
        tts.setSpeechRate(rate.coerceIn(0.7f, 1.6f))
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        engine?.stop()
    }

    fun shutdown() {
        stopSample()
        engine?.stop()
        engine?.shutdown()
        engine = null
    }

    fun deviceVoices(): List<Voice> {
        return engine?.voices
            ?.filter { voice ->
                val features = voice.features
                features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            ?.sortedWith(compareBy({ it.locale.toLanguageTag() }, { it.name }))
            ?: emptyList()
    }

    fun selectVoice(name: String) {
        engine?.voices?.find { it.name == name }?.let { engine?.voice = it }
    }

    fun playSample(url: String, onFinished: () -> Unit) {
        stop()
        stopSample()
        sampleDone = onFinished
        val media = MediaPlayer()
        player = media
        media.setOnCompletionListener {
            stopSample()
            main.post { onFinished() }
        }
        media.setOnErrorListener { _, _, _ ->
            stopSample()
            main.post { onFinished() }
            true
        }
        try {
            media.setDataSource(url)
            media.setOnPreparedListener { it.start() }
            media.prepareAsync()
        } catch (_: Exception) {
            stopSample()
            onFinished()
        }
    }

    fun stopSample() {
        player?.setOnCompletionListener(null)
        player?.setOnErrorListener(null)
        try {
            player?.stop()
        } catch (_: Exception) {
            // Already stopped or not prepared.
        }
        player?.release()
        player = null
    }

    fun isReady(): Boolean = ready
}
