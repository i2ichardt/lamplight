package app.lamplight.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.min
import kotlin.math.roundToInt

fun splitSentences(text: String): List<String> {
    val clean = text.replace(Regex("\\s+"), " ").trim()
    if (clean.isEmpty()) return emptyList()
    val parts = clean.split(Regex("(?<=[.!?][\"”’]?)\\s+(?=[A-Z0-9“\"‘'])"))
    val out = ArrayList<String>()
    for (part in parts) {
        val bit = part.trim()
        if (bit.isEmpty()) continue
        if (bit.length <= 320) {
            out.add(bit)
        } else {
            var index = 0
            while (index < bit.length) {
                val slice = bit.substring(index, min(index + 240, bit.length)).trim()
                if (slice.isNotEmpty()) out.add(slice)
                index += 240
            }
        }
    }
    return out
}

private fun chaptersFrom(blocks: List<Pair<String, List<String>>>): List<Chapter> {
    return blocks.mapNotNull { (title, paragraphs) ->
        val sentences = paragraphs.flatMap { splitSentences(it) }.map { Sentence(it) }
        if (sentences.isEmpty()) null else Chapter(title.ifBlank { "Section" }, sentences)
    }
}

fun parseMarkdown(filename: String, raw: String): ParsedBook {
    val fm = Regex("^---\\r?\\n([\\s\\S]*?)\\r?\\n---\\r?\\n?").find(raw)
    val body = if (fm != null) raw.substring(fm.range.last + 1) else raw
    val fallback = filename.replace(Regex("\\.(md|markdown|txt)$", RegexOption.IGNORE_CASE), "")
        .replace('-', ' ')
        .replace('_', ' ')
        .ifBlank { "Untitled" }
    var title = fallback
    var author = ""
    if (fm != null) {
        val block = fm.groupValues[1]
        Regex("^title:\\s*[\"']?(.+?)[\"']?\\s*$", RegexOption.MULTILINE).find(block)?.let { title = it.groupValues[1] }
        Regex("^author:\\s*[\"']?(.+?)[\"']?\\s*$", RegexOption.MULTILINE).find(block)?.let { author = it.groupValues[1] }
    }
    val image = Regex("!\\[[^\\]]*\\]\\((https?://[^)\\s]+)\\)").find(body)?.groupValues?.get(1)
    val blocks = ArrayList<Pair<String, MutableList<String>>>()
    var currentTitle = title
    var current = ArrayList<String>()
    var inCode = false
    for (line in body.split(Regex("\\r?\\n"))) {
        if (line.trim().startsWith("```")) {
            inCode = !inCode
            continue
        }
        if (inCode) continue
        val heading = Regex("^(#{1,3})\\s+(.+)$").find(line.trim())
        if (heading != null) {
            if (current.isNotEmpty() || blocks.isNotEmpty()) blocks.add(currentTitle to current)
            currentTitle = heading.groupValues[2].replace(Regex("[*_`]"), "").trim()
            current = ArrayList()
            continue
        }
        if (line.trim().startsWith("|") || line.trim().startsWith("![")) continue
        val cleaned = line
            .replace(Regex("!\\[[^\\]]*\\]\\([^)]+\\)"), "")
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
            .replace(Regex("[*_]{1,3}([^*_]+)[*_]{1,3}"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("^>\\s?"), "")
            .replace(Regex("^[-*+]\\s+"), "")
            .replace(Regex("^\\d+\\.\\s+"), "")
            .trim()
        if (cleaned.isNotEmpty()) current.add(cleaned)
    }
    blocks.add(currentTitle to current)
    val chapters = chaptersFrom(blocks)
    if (chapters.isEmpty()) error("That file has no readable text.")
    return ParsedBook("md", title, author, chapters, null).also {
        // Remote markdown images are not embedded. The shelf can still take a cover later.
        if (image != null) Unit
    }
}

private fun xmlDocument(bytes: ByteArray) = DocumentBuilderFactory.newInstance().apply {
    isNamespaceAware = true
    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
}.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

private fun localName(node: Node): String = node.localName ?: node.nodeName.substringAfter(':')

private fun elementsNamed(root: Node, names: Set<String>): List<Element> {
    val out = ArrayList<Element>()
    fun walk(node: Node) {
        if (node is Element && localName(node) in names) out.add(node)
        val children = node.childNodes
        for (i in 0 until children.length) walk(children.item(i))
    }
    walk(root)
    return out
}

private fun joinZip(base: String, href: String): String {
    val parts = (base + href).split('/')
    val out = ArrayList<String>()
    for (part in parts) {
        val decoded = java.net.URLDecoder.decode(part, "UTF-8")
        if (decoded.isEmpty() || decoded == ".") continue
        if (decoded == "..") {
            if (out.isNotEmpty()) out.removeAt(out.lastIndex)
        } else {
            out.add(decoded)
        }
    }
    return out.joinToString("/")
}

private fun htmlBlocks(bytes: ByteArray): Pair<String?, List<String>> {
    return try {
        val doc = xmlDocument(bytes)
        val heading = elementsNamed(doc, setOf("h1", "h2")).firstOrNull()?.textContent?.replace(Regex("\\s+"), " ")?.trim()
        val paragraphs = elementsNamed(doc, setOf("h1", "h2", "h3", "p", "li", "blockquote"))
            .map { it.textContent.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
        if (paragraphs.isNotEmpty()) heading to paragraphs
        else heading to listOf(doc.documentElement?.textContent.orEmpty().replace(Regex("\\s+"), " ").trim()).filter { it.isNotEmpty() }
    } catch (_: Exception) {
        val text = bytes.toString(Charsets.UTF_8)
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        null to listOf(text).filter { it.isNotEmpty() }
    }
}

fun parseEpub(bytes: ByteArray, filename: String): ParsedBook {
    val temp = File.createTempFile("lamplight", ".epub")
    try {
        temp.writeBytes(bytes)
        ZipFile(temp).use { zip ->
            val container = zip.getEntry("META-INF/container.xml")?.let { entry ->
                zip.getInputStream(entry).use { it.readBytes() }
            } ?: error("That file is not an EPUB.")
            val containerText = container.toString(Charsets.UTF_8)
            val opfPath = Regex("full-path=\"([^\"]+)\"").find(containerText)?.groupValues?.get(1)
                ?: error("This EPUB has no package.")
            val opfEntry = zip.getEntry(opfPath) ?: error("This EPUB has no package.")
            val opfBytes = zip.getInputStream(opfEntry).use { it.readBytes() }
            val opf = xmlDocument(opfBytes)
            val title = elementsNamed(opf, setOf("title")).firstOrNull()?.textContent?.trim().orEmpty().ifBlank { filename }
            val author = elementsNamed(opf, setOf("creator")).firstOrNull()?.textContent?.trim().orEmpty()
            val base = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
            data class Item(val href: String, val type: String, val props: String)
            val manifest = LinkedHashMap<String, Item>()
            for (item in elementsNamed(opf, setOf("item"))) {
                val id = item.getAttribute("id")
                if (id.isBlank()) continue
                manifest[id] = Item(
                    item.getAttribute("href"),
                    item.getAttribute("media-type"),
                    item.getAttribute("properties"),
                )
            }
            val coverId = elementsNamed(opf, setOf("meta")).firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
            val coverItem = (coverId?.let { manifest[it] })
                ?: manifest.values.firstOrNull { it.props.contains("cover-image") }
            var cover: ByteArray? = null
            if (coverItem != null && coverItem.type.startsWith("image/")) {
                val entry = zip.getEntry(joinZip(base, coverItem.href))
                if (entry != null) {
                    cover = shrinkJpeg(zip.getInputStream(entry).use { it.readBytes() })
                }
            }
            val chapters = ArrayList<Chapter>()
            for (ref in elementsNamed(opf, setOf("itemref"))) {
                val item = manifest[ref.getAttribute("idref")] ?: continue
                if (!item.type.contains("html")) continue
                val entry = zip.getEntry(joinZip(base, item.href)) ?: continue
                val html = zip.getInputStream(entry).use { it.readBytes() }
                val (heading, paragraphs) = htmlBlocks(html)
                val sentences = paragraphs.flatMap { splitSentences(it) }.map { Sentence(it) }
                if (sentences.isEmpty()) continue
                val stem = item.href.substringAfterLast('/').replace(Regex("\\.x?html?$", RegexOption.IGNORE_CASE), "")
                    .replace('-', ' ')
                    .replace('_', ' ')
                chapters.add(Chapter(heading?.ifBlank { null } ?: stem.ifBlank { "Chapter" }, sentences))
            }
            if (chapters.isEmpty()) error("This EPUB has no readable text.")
            return ParsedBook("epub", title, author, chapters, cover)
        }
    } finally {
        temp.delete()
    }
}

fun parsePdf(context: Context, bytes: ByteArray, filename: String): ParsedBook {
    PDFBoxResourceLoader.init(context.applicationContext)
    val temp = File.createTempFile("lamplight", ".pdf", context.cacheDir)
    try {
        temp.writeBytes(bytes)
        val chapters = ArrayList<Chapter>()
        var title = filename.substringBeforeLast('.').ifBlank { "PDF" }
        var author = ""
        PDDocument.load(temp).use { document ->
            val info = document.documentInformation
            if (!info?.title.isNullOrBlank()) title = info.title.trim()
            if (!info?.author.isNullOrBlank()) author = info.author.trim()
            val pages = ArrayList<List<Sentence>>()
            for (page in 1..document.numberOfPages) {
                val stripper = PDFTextStripper()
                stripper.startPage = page
                stripper.endPage = page
                val text = stripper.getText(document).replace(Regex("(\\w)-\\s+(\\w)"), "$1$2")
                pages.add(splitSentences(text).map { Sentence(it) })
            }
            chapters.addAll(chaptersFromPdf(document, pages))
        }
        if (chapters.isEmpty()) {
            error("This PDF has no text layer. Scanned pages need OCR, which is not in this build.")
        }
        val cover = renderPdfCover(temp)
        return ParsedBook("pdf", title, author, chapters, cover)
    } finally {
        temp.delete()
    }
}

private val chapterHeading = Regex("(?i)^(chapter|part|book|section|prologue|epilogue|preface)\\b.{0,70}$")

fun liftChapterTitles(chapters: List<Chapter>): List<Chapter> {
    if (chapters.size < 2) return chapters
    if (chapters.any { !Regex("^Page \\d+$").matches(it.title) }) return chapters
    val flat = chapters.flatMap { it.sentences }
    val starts = flat.indices.filter { index ->
        val text = flat[index].text.trim()
        text.length in 4..80 && chapterHeading.matches(text)
    }
    if (starts.size < 2) return chapters
    val built = ArrayList<Chapter>()
    val marks = listOf(0) + starts.filter { it > 0 } + listOf(flat.size)
    val unique = marks.distinct().sorted()
    for (i in 0 until unique.lastIndex) {
        val from = unique[i]
        val to = unique[i + 1]
        if (from >= to) continue
        val slice = flat.subList(from, to)
        val title = if (starts.contains(from)) slice.first().text.trim() else "Opening"
        built.add(Chapter(title, slice))
    }
    return built.ifEmpty { chapters }
}

private fun chaptersFromPdf(document: PDDocument, pages: List<List<Sentence>>): List<Chapter> {
    val marks = outlineMarks(document)
    if (marks.size >= 2) {
        val built = ArrayList<Chapter>()
        for (index in marks.indices) {
            val start = marks[index].first
            val end = if (index + 1 < marks.size) marks[index + 1].first else pages.size
            val sentences = pages.subList(start.coerceAtLeast(0), end.coerceIn(start, pages.size)).flatten()
            if (sentences.isNotEmpty()) built.add(Chapter(marks[index].second, sentences))
        }
        if (built.isNotEmpty()) return built
    }
    val pageChapters = pages.mapIndexedNotNull { index, sentences ->
        if (sentences.isEmpty()) null else Chapter("Page ${index + 1}", sentences)
    }
    return liftChapterTitles(pageChapters)
}

private fun outlineMarks(document: PDDocument): List<Pair<Int, String>> {
    val marks = ArrayList<Pair<Int, String>>()
    try {
        var item: PDOutlineItem? = document.documentCatalog?.documentOutline?.firstChild
        while (item != null) {
            val title = item.title?.trim().orEmpty()
            val page = try {
                item.findDestinationPage(document)
            } catch (_: Exception) {
                null
            }
            val pageIndex = if (page == null) -1 else document.pages.indexOf(page)
            if (title.isNotEmpty() && pageIndex >= 0) marks.add(pageIndex to title)
            item = item.nextSibling
        }
    } catch (_: Exception) {
        return emptyList()
    }
    return marks.distinctBy { it.first }.sortedBy { it.first }
}

@Suppress("DEPRECATION")
private fun renderPdfCover(file: File): ByteArray? {
    return try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val width = 480
                    val height = (page.height * (width / page.width.toFloat())).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    jpegBytes(bitmap)
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}

fun jpegBytes(bitmap: Bitmap, quality: Int = 80): ByteArray {
    val stream = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
    bitmap.recycle()
    return stream.toByteArray()
}

fun shrinkJpeg(bytes: ByteArray, maxWidth: Int = 480): ByteArray {
    return try {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return bytes
        var sample = 1
        while (bounds.outWidth / sample > maxWidth * 2 || bounds.outHeight / sample > 640 * 2) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return bytes
        val scale = min(1f, min(maxWidth / bitmap.width.toFloat(), 640f / bitmap.height.toFloat()))
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = if (width == bitmap.width) bitmap else Bitmap.createScaledBitmap(bitmap, width, height, true)
        jpegBytes(scaled)
    } catch (_: Exception) {
        bytes
    }
}
