package app.lamplight.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class LibraryStore(private val context: Context) {
    private val root = File(context.filesDir, "shelf").apply { mkdirs() }

    fun list(): List<BookMeta> {
        return root.listFiles()
            ?.mapNotNull { dir ->
                val meta = File(dir, "meta.json")
                if (!meta.isFile) null else decodeMeta(meta.readText())
            }
            ?.sortedByDescending { it.addedAt }
            ?: emptyList()
    }

    fun chapters(id: String): List<Chapter> {
        val file = File(root, "$id/body.json")
        if (!file.isFile) return emptyList()
        return decodeChapters(file.readText())
    }

    @Synchronized
    fun saveMeta(meta: BookMeta) {
        File(root, meta.id).mkdirs()
        File(root, "${meta.id}/meta.json").writeText(encodeMeta(meta))
    }

    fun replaceChapters(id: String, chapters: List<Chapter>) {
        val current = list().find { it.id == id } ?: return
        File(root, "$id/body.json").writeText(encodeChapters(chapters))
        val chapterIndex = current.chapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
        val lastSentence = (chapters.getOrNull(chapterIndex)?.sentences?.lastIndex ?: 0).coerceAtLeast(0)
        saveMeta(
            current.copy(
                chapterTitles = chapters.map { it.title },
                chapterIndex = chapterIndex,
                sentenceIndex = current.sentenceIndex.coerceIn(0, lastSentence),
            ),
        )
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }

    fun import(uri: Uri): BookMeta {
        val name = displayName(uri)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read that file.")
        val kind = kindOf(name, context.contentResolver.getType(uri))
        val parsed = when (kind) {
            "pdf" -> parsePdf(context, bytes, name)
            "epub" -> parseEpub(bytes, name)
            else -> parseMarkdown(name, bytes.toString(Charsets.UTF_8))
        }
        return writeBook(parsed)
    }

    fun setCover(id: String, jpeg: ByteArray?) {
        val current = list().find { it.id == id } ?: return
        val cover = File(root, "$id/cover.jpg")
        val path = if (jpeg == null) {
            cover.delete()
            null
        } else {
            cover.writeBytes(jpeg)
            cover.absolutePath
        }
        saveMeta(current.copy(coverPath = path))
    }

    fun ensureSeeded() {
        val flag = File(root, ".seeded")
        if (flag.exists() || list().isNotEmpty()) {
            if (!flag.exists()) flag.writeText("1")
            return
        }
        writeBook(
            ParsedBook(
                "md",
                "The Night Ferry",
                "Shelf copy",
                ferryChapters(),
                paintCover("The Night Ferry", "SHELF COPY"),
            ),
            id = "demo-ferry",
        )
        writeBook(
            ParsedBook("md", "Margin Notes", "Shelf copy", notesChapters(), null),
            id = "demo-notes",
        )
        flag.writeText("1")
    }

    private fun writeBook(parsed: ParsedBook, id: String = UUID.randomUUID().toString()): BookMeta {
        val dir = File(root, id).apply { mkdirs() }
        var coverPath: String? = null
        if (parsed.coverJpeg != null) {
            val cover = File(dir, "cover.jpg")
            cover.writeBytes(parsed.coverJpeg)
            coverPath = cover.absolutePath
        }
        val meta = BookMeta(
            id = id,
            title = parsed.title.ifBlank { "Untitled" },
            author = parsed.author,
            kind = parsed.kind,
            addedAt = System.currentTimeMillis(),
            coverPath = coverPath,
            chapterIndex = 0,
            sentenceIndex = 0,
            bookmarks = emptyList(),
            chapterTitles = parsed.chapters.map { it.title },
        )
        File(dir, "body.json").writeText(encodeChapters(parsed.chapters))
        saveMeta(meta)
        return meta
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index) ?: "Untitled"
            }
        }
        return uri.lastPathSegment ?: "Untitled"
    }

    private fun kindOf(name: String, mime: String?): String {
        val lower = name.lowercase()
        val type = mime.orEmpty()
        return when {
            lower.endsWith(".pdf") || type == "application/pdf" -> "pdf"
            lower.endsWith(".epub") || type.contains("epub") -> "epub"
            else -> "md"
        }
    }
}

private fun paintCover(title: String, kicker: String): ByteArray {
    val bitmap = Bitmap.createBitmap(480, 680, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.parseColor("#241E18"))
    val lamp = Paint().apply { color = Color.parseColor("#C4622D") }
    canvas.drawRect(0f, 0f, 28f, 680f, lamp)
    val kickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFF6EE")
        textSize = 28f
    }
    canvas.drawText(kicker, 56f, 140f, kickerPaint)
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFF6EE")
        textSize = 64f
    }
    var line = ""
    var y = 240f
    for (word in title.split(' ')) {
        val next = if (line.isEmpty()) word else "$line $word"
        if (titlePaint.measureText(next) > 380f) {
            canvas.drawText(line, 56f, y, titlePaint)
            line = word
            y += 76f
        } else {
            line = next
        }
    }
    if (line.isNotEmpty()) canvas.drawText(line, 56f, y, titlePaint)
    canvas.drawRect(56f, y + 28f, 140f, y + 38f, lamp)
    return jpegBytes(bitmap, 86)
}

private fun ferryChapters(): List<Chapter> = chaptersOf(
    "The landing" to "The last ferry of the evening bumped the pilings and settled. Mara kept her coat closed against the river wind and watched the lamp on the cabin roof swing. A boy in a red cap took tickets without looking up. She had the return half of hers folded in a book she did not mean to finish tonight.",
    "A lamp on the water" to "Halfway across, the city thinned to a string of windows. Someone two benches over was reading aloud, quietly, as if the page might spook. The voice was steady. It made the dark water sound nearer than it was. Mara closed her eyes and counted the pauses between sentences.",
    "The return ticket" to "On the far dock she did not get off at once. The lamp kept its small circle, and the river kept moving through it. She unfolded the ticket, smoothed the crease, and put it back. There would be another boat. She wanted to hear the end of the chapter first.",
)

private fun notesChapters(): List<Chapter> = chaptersOf(
    "Why the margin" to "Write the thought where the sentence stopped you. A margin is a hallway, not a verdict. If the note outgrows the page, it wanted to be its own paragraph anyway.",
    "What to skip" to "Skip the code fence. Skip the web address hiding behind a link. Keep the words a person would actually say out loud. Headings are doors. Stop at the door, then walk through.",
    "Leaving a mark" to "A bookmark is a promise to the future reader, who is also you. Name the place by the sentence, not by a feeling you will not remember. Then go on, or stop. Both are reading.",
)

private fun chaptersOf(vararg sections: Pair<String, String>): List<Chapter> {
    return sections.map { (title, body) ->
        Chapter(title, splitSentences(body).map { Sentence(it) })
    }
}

private fun encodeMeta(meta: BookMeta): String {
    val marks = JSONArray()
    for (mark in meta.bookmarks) {
        marks.put(
            JSONObject()
                .put("id", mark.id)
                .put("chapterIndex", mark.chapterIndex)
                .put("sentenceIndex", mark.sentenceIndex)
                .put("excerpt", mark.excerpt)
                .put("createdAt", mark.createdAt),
        )
    }
    return JSONObject()
        .put("id", meta.id)
        .put("title", meta.title)
        .put("author", meta.author)
        .put("kind", meta.kind)
        .put("addedAt", meta.addedAt)
        .put("coverPath", meta.coverPath ?: JSONObject.NULL)
        .put("chapterIndex", meta.chapterIndex)
        .put("sentenceIndex", meta.sentenceIndex)
        .put("bookmarks", marks)
        .put("chapterTitles", JSONArray(meta.chapterTitles))
        .toString()
}

private fun decodeMeta(raw: String): BookMeta {
    val json = JSONObject(raw)
    val marks = json.getJSONArray("bookmarks")
    val bookmarks = buildList {
        for (i in 0 until marks.length()) {
            val mark = marks.getJSONObject(i)
            add(
                Bookmark(
                    id = mark.getString("id"),
                    chapterIndex = mark.getInt("chapterIndex"),
                    sentenceIndex = mark.getInt("sentenceIndex"),
                    excerpt = mark.getString("excerpt"),
                    createdAt = mark.getLong("createdAt"),
                ),
            )
        }
    }
    val titlesJson = json.getJSONArray("chapterTitles")
    val titles = buildList {
        for (i in 0 until titlesJson.length()) add(titlesJson.getString(i))
    }
    val cover = if (json.isNull("coverPath")) null else json.getString("coverPath")
    return BookMeta(
        id = json.getString("id"),
        title = json.getString("title"),
        author = json.optString("author"),
        kind = json.getString("kind"),
        addedAt = json.getLong("addedAt"),
        coverPath = cover,
        chapterIndex = json.getInt("chapterIndex"),
        sentenceIndex = json.getInt("sentenceIndex"),
        bookmarks = bookmarks,
        chapterTitles = titles,
    )
}

private fun encodeChapters(chapters: List<Chapter>): String {
    val array = JSONArray()
    for (chapter in chapters) {
        val sentences = JSONArray()
        for (sentence in chapter.sentences) sentences.put(sentence.text)
        array.put(JSONObject().put("title", chapter.title).put("sentences", sentences))
    }
    return array.toString()
}

private fun decodeChapters(raw: String): List<Chapter> {
    val array = JSONArray(raw)
    return buildList {
        for (i in 0 until array.length()) {
            val chapter = array.getJSONObject(i)
            val sentencesJson = chapter.getJSONArray("sentences")
            val sentences = buildList {
                for (s in 0 until sentencesJson.length()) add(Sentence(sentencesJson.getString(s)))
            }
            add(Chapter(chapter.getString("title"), sentences))
        }
    }
}
