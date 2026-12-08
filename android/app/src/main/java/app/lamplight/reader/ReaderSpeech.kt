package app.lamplight.reader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

class ReaderSpeech(context: Context) : TextToSpeech.OnInitListener {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("lamplight", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private var engine: TextToSpeech? = TextToSpeech(app, this)
    private var ready = false
    var rate: Float = 1f
    var onDone: (() -> Unit)? = null
    private var player: MediaPlayer? = null
    private var track: AudioTrack? = null
    private var neuralDir: String? = prefs.getString("packDir", null)
    private var playToken = 0
    private val engines = LinkedHashMap<String, OfflineTts>()

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        engine?.language = Locale.US
        val saved = prefs.getString("voiceName", null)
        if (!saved.isNullOrBlank() && neuralDir == null) {
            engine?.voices?.find { it.name == saved }?.let { engine?.voice = it }
        }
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

    fun usingPack(): Boolean = !neuralDir.isNullOrBlank()

    fun packId(): String? = neuralDir?.let { File(it).name }

    fun savedPhoneVoice(): String? = prefs.getString("voiceName", null)

    fun speak(text: String, utteranceId: String) {
        val tts = engine ?: return
        if (!ready) return
        tts.setSpeechRate(rate.coerceIn(0.7f, 1.6f))
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun speakPack(text: String, speed: Float, stillCurrent: () -> Boolean, onFinished: () -> Unit, onError: (String) -> Unit) {
        val dir = neuralDir?.let { File(it) } ?: return onError("Choose a voice first.")
        speakFrom(dir, text, speed, speakerId(), stillCurrent, onFinished, onError)
    }

    fun speakFrom(
        dir: File,
        text: String,
        speed: Float,
        sid: Int,
        stillCurrent: () -> Boolean,
        onFinished: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val token = ++playToken
        work.execute {
            try {
                val tts = engineFor(dir)
                val audio = tts.generate(text, sid, speed.coerceIn(0.7f, 1.6f))
                main.post {
                    if (token != playToken || !stillCurrent()) return@post
                    playPcm(audio.samples, audio.sampleRate, token, stillCurrent, onFinished)
                }
            } catch (error: Exception) {
                main.post {
                    if (token == playToken) onError(error.message ?: "That voice could not speak.")
                }
            }
        }
    }

    fun readyDir(id: String): File? {
        val dir = VoicePacks.directory(app, id)
        return dir.takeIf { VoicePacks.isReady(app, id) }
    }

    fun speakerId(): Int = prefs.getInt("speakerId", 0)

    fun matchSpeaker(): Boolean = prefs.getBoolean("matchSpeaker", false)

    fun setMatchSpeaker(on: Boolean) {
        prefs.edit().putBoolean("matchSpeaker", on).apply()
    }

    fun stop() {
        playToken += 1
        engine?.stop()
        releaseTrack()
    }

    fun shutdown() {
        stopSample()
        stop()
        work.shutdownNow()
        releaseNeural()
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
        stop()
        neuralDir = null
        prefs.edit().remove("packDir").remove("speakerId").putString("voiceName", name).apply()
        engine?.voices?.find { it.name == name }?.let { engine?.voice = it }
    }

    fun selectPack(dir: File, speakerId: Int = 0) {
        stop()
        neuralDir = dir.absolutePath
        prefs.edit().putString("packDir", dir.absolutePath).putInt("speakerId", speakerId).remove("voiceName").apply()
    }

    fun warmPack() {
        val dir = neuralDir ?: error("No voice pack is selected.")
        engineFor(File(dir))
    }

    fun clearPack() {
        stop()
        neuralDir = null
        prefs.edit().remove("packDir").remove("speakerId").apply()
    }

    fun playSample(url: String, onFinished: () -> Unit) {
        stop()
        stopSample()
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
            val source = if (url.startsWith("asset:")) {
                val name = url.removePrefix("asset:")
                val dest = File(app.cacheDir, "samples/${name.substringAfterLast('/')}")
                if (!dest.exists() || dest.length() == 0L) {
                    dest.parentFile?.mkdirs()
                    app.assets.open(name).use { input -> dest.outputStream().use { input.copyTo(it) } }
                }
                dest.absolutePath
            } else {
                url
            }
            media.setDataSource(source)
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

    fun isReady(): Boolean = ready || usingPack()

    private fun engineFor(dir: File): OfflineTts {
        val key = dir.absolutePath
        engines.remove(key)?.let { existing ->
            engines[key] = existing
            return existing
        }
        val created = buildEngine(dir)
        engines[key] = created
        while (engines.size > 2) {
            val eldest = engines.entries.first()
            try {
                eldest.value.release()
            } catch (_: Exception) {
                // Already released.
            }
            engines.remove(eldest.key)
        }
        return created
    }

    private fun buildEngine(dir: File): OfflineTts {
        val onnx = dir.walkTopDown().firstOrNull { it.isFile && it.name.endsWith(".onnx") }
            ?: error("The voice model is missing. Download the pack again.")
        val tokens = dir.walkTopDown().firstOrNull { it.isFile && it.name == "tokens.txt" }
            ?: error("The voice pack is incomplete. Download it again.")
        val voices = dir.walkTopDown().firstOrNull { it.isFile && it.name == "voices.bin" }
        val dataDir = dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            ?: File(dir.parentFile, "espeak-ng-data").takeIf { it.isDirectory }
        if (voices != null) {
            val lexicon = dir.walkTopDown().firstOrNull { it.isFile && it.name == "lexicon-us-en.txt" }
            return OfflineTts(
                null,
                OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        kokoro = OfflineTtsKokoroModelConfig(
                            model = onnx.absolutePath,
                            voices = voices.absolutePath,
                            tokens = tokens.absolutePath,
                            dataDir = dataDir?.absolutePath ?: "",
                            lexicon = lexicon?.absolutePath ?: "",
                        ),
                        numThreads = 4,
                        debug = false,
                        provider = "cpu",
                    ),
                ),
            )
        }
        return OfflineTts(
            null,
            OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = onnx.absolutePath,
                        tokens = tokens.absolutePath,
                        dataDir = dataDir?.absolutePath ?: "",
                    ),
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                ),
            ),
        )
    }

    private fun playPcm(
        samples: FloatArray,
        sampleRate: Int,
        token: Int,
        stillCurrent: () -> Boolean,
        onFinished: () -> Unit,
    ) {
        releaseTrack()
        if (samples.isEmpty() || sampleRate <= 0) {
            onFinished()
            return
        }
        val pcm = ShortArray(samples.size) { index ->
            (samples[index].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        val bufferSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(pcm.size * 2)
        val audio = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(bufferSize)
            .build()
        track = audio
        audio.play()
        work.execute {
            var offset = 0
            while (offset < pcm.size && token == playToken && stillCurrent()) {
                val wrote = audio.write(pcm, offset, pcm.size - offset)
                if (wrote <= 0) break
                offset += wrote
            }
            val frames = pcm.size
            while (token == playToken && stillCurrent() && audio.playState == AudioTrack.PLAYSTATE_PLAYING && audio.playbackHeadPosition < frames) {
                Thread.sleep(40)
            }
            main.post {
                if (track === audio) releaseTrack()
                if (token == playToken && stillCurrent()) onFinished()
            }
        }
    }

    private fun releaseTrack() {
        try {
            track?.pause()
            track?.flush()
            track?.release()
        } catch (_: Exception) {
            // Track was already released.
        }
        track = null
    }

    private fun releaseNeural() {
        engines.values.forEach { engine ->
            try {
                engine.release()
            } catch (_: Exception) {
                // Engine was already released.
            }
        }
        engines.clear()
    }
}
