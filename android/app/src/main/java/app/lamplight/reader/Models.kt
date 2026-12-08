package app.lamplight.reader

data class Sentence(val text: String)

data class Chapter(val title: String, val sentences: List<Sentence>)

data class Bookmark(
    val id: String,
    val chapterIndex: Int,
    val sentenceIndex: Int,
    val excerpt: String,
    val createdAt: Long,
)

data class BookMeta(
    val id: String,
    val title: String,
    val author: String,
    val kind: String,
    val addedAt: Long,
    val coverPath: String?,
    val chapterIndex: Int,
    val sentenceIndex: Int,
    val bookmarks: List<Bookmark>,
    val chapterTitles: List<String>,
)

data class ParsedBook(
    val kind: String,
    val title: String,
    val author: String,
    val chapters: List<Chapter>,
    val coverJpeg: ByteArray?,
)

data class VoiceSample(
    val id: String,
    val name: String,
    val detail: String,
    val sampleUrl: String,
    val archiveUrl: String?,
    val included: Boolean = false,
    val packId: String = id,
    val speakerId: Int = 0,
)

const val KOKORO_PACK = "kokoro"
const val KOKORO_HEART = 3
const val KOKORO_ADAM = 11

private const val KOKORO_ARCHIVE =
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2"

val VOICE_SAMPLES = listOf(
    VoiceSample(
        "amy",
        "Amy",
        "Woman · English, US · included",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/amy/medium/samples/speaker_0.mp3",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-medium.tar.bz2",
        true,
    ),
    VoiceSample(
        "ryan",
        "Ryan",
        "Man · English, US · included",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/samples/speaker_0.mp3",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-ryan-medium.tar.bz2",
        true,
    ),
    VoiceSample(
        "lessac",
        "Lessac",
        "Piper · English, US · about 63 MB",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/samples/speaker_0.mp3",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
    ),
    VoiceSample(
        "alba",
        "Alba",
        "Piper · English, UK · about 63 MB",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alba/medium/samples/speaker_0.mp3",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_GB-alba-medium.tar.bz2",
    ),
    VoiceSample(
        "kokoro-heart",
        "Heart",
        "Kokoro · woman · English, US · about 132 MB",
        "asset:samples/heart.wav",
        KOKORO_ARCHIVE,
        packId = KOKORO_PACK,
        speakerId = KOKORO_HEART,
    ),
    VoiceSample(
        "kokoro-adam",
        "Adam",
        "Kokoro · man · English, US · same download as Heart",
        "asset:samples/adam.wav",
        KOKORO_ARCHIVE,
        packId = KOKORO_PACK,
        speakerId = KOKORO_ADAM,
    ),
)
