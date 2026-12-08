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
    val url: String,
)

val VOICE_SAMPLES = listOf(
    VoiceSample(
        "amy",
        "Amy",
        "Piper · English, US · 63 MB voice",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/amy/medium/samples/speaker_0.mp3",
    ),
    VoiceSample(
        "ryan",
        "Ryan",
        "Piper · English, US · 63 MB voice",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/samples/speaker_0.mp3",
    ),
    VoiceSample(
        "lessac",
        "Lessac",
        "Piper · English, US · 63 MB voice",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/samples/speaker_0.mp3",
    ),
    VoiceSample(
        "alba",
        "Alba",
        "Piper · English, UK · 63 MB voice",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alba/medium/samples/speaker_0.mp3",
    ),
    VoiceSample(
        "heart",
        "Heart",
        "Kokoro · English, US · part of the 140 MB pack",
        "https://huggingface.co/hexgrad/Kokoro-82M/resolve/main/samples/af_heart_0.wav",
    ),
)
