package app.lamplight.reader.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import app.lamplight.reader.BookMeta
import app.lamplight.reader.Bookmark
import app.lamplight.reader.Chapter
import app.lamplight.reader.LibraryStore
import app.lamplight.reader.ReaderSpeech
import app.lamplight.reader.VOICE_SAMPLES
import app.lamplight.reader.shrinkJpeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private class ShelfState(val store: LibraryStore, val speech: ReaderSpeech) {
    var books by mutableStateOf<List<BookMeta>>(emptyList())
    var openId by mutableStateOf<String?>(null)
    var chapters by mutableStateOf<List<Chapter>>(emptyList())
    var playing by mutableStateOf(false)
    var speed by mutableStateOf(1f)
    var sheet by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null)
    var pendingDelete by mutableStateOf<String?>(null)
    var previewId by mutableStateOf<String?>(null)
    var voiceName by mutableStateOf("")
    var voiceTick by mutableIntStateOf(0)
    private var generation = 0

    fun refresh() {
        books = store.list()
    }

    fun load() {
        store.ensureSeeded()
        refresh()
    }

    fun current(): BookMeta? = books.find { it.id == openId }

    fun open(id: String) {
        stopPlayback()
        chapters = store.chapters(id)
        openId = id
        sheet = null
    }

    fun close() {
        stopPlayback()
        openId = null
        chapters = emptyList()
        sheet = null
    }

    fun jump(chapterIndex: Int, sentenceIndex: Int) {
        val book = current() ?: return
        val ci = chapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
        val last = (chapters.getOrNull(ci)?.sentences?.lastIndex ?: 0).coerceAtLeast(0)
        val si = sentenceIndex.coerceIn(0, last)
        val next = book.copy(chapterIndex = ci, sentenceIndex = si)
        store.saveMeta(next)
        books = books.map { if (it.id == book.id) next else it }
        if (playing) speakCurrent()
    }

    fun stepSentence(delta: Int) {
        val book = current() ?: return
        if (chapters.isEmpty()) return
        var ci = book.chapterIndex
        var si = book.sentenceIndex + delta
        while (si < 0 && ci > 0) {
            ci -= 1
            si = chapters[ci].sentences.lastIndex
        }
        while (chapters.getOrNull(ci) != null && si > chapters[ci].sentences.lastIndex && ci < chapters.lastIndex) {
            ci += 1
            si = 0
        }
        val last = chapters[ci].sentences.lastIndex.coerceAtLeast(0)
        jump(ci, si.coerceIn(0, last))
    }

    fun stepChapter(delta: Int) {
        val book = current() ?: return
        if (chapters.isEmpty()) return
        jump((book.chapterIndex + delta).coerceIn(0, chapters.lastIndex), 0)
    }

    fun toggleBookmark() {
        val book = current() ?: return
        val text = chapters.getOrNull(book.chapterIndex)?.sentences?.getOrNull(book.sentenceIndex)?.text ?: return
        val existing = book.bookmarks.find {
            it.chapterIndex == book.chapterIndex && it.sentenceIndex == book.sentenceIndex
        }
        val marks = if (existing != null) {
            book.bookmarks.filter { it.id != existing.id }
        } else {
            listOf(
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    chapterIndex = book.chapterIndex,
                    sentenceIndex = book.sentenceIndex,
                    excerpt = text.take(90),
                    createdAt = System.currentTimeMillis(),
                ),
            ) + book.bookmarks
        }
        val next = book.copy(bookmarks = marks)
        store.saveMeta(next)
        books = books.map { if (it.id == book.id) next else it }
    }

    fun removeBookmark(id: String) {
        val book = current() ?: return
        val next = book.copy(bookmarks = book.bookmarks.filter { it.id != id })
        store.saveMeta(next)
        books = books.map { if (it.id == book.id) next else it }
    }

    fun play() {
        if (current() == null || chapters.isEmpty()) return
        if (!speech.isReady()) {
            error = "Speech is not ready on this phone yet."
            return
        }
        speech.stopSample()
        previewId = null
        playing = true
        speakCurrent()
    }

    fun pause() {
        playing = false
        generation += 1
        speech.stop()
    }

    fun stopPlayback() {
        playing = false
        generation += 1
        speech.onDone = null
        speech.stop()
        speech.stopSample()
        previewId = null
    }

    private fun speakCurrent() {
        val book = current() ?: return
        val text = chapters.getOrNull(book.chapterIndex)?.sentences?.getOrNull(book.sentenceIndex)?.text
        if (text.isNullOrBlank()) {
            playing = false
            return
        }
        val gen = ++generation
        speech.rate = speed
        speech.onDone = done@{
            if (gen != generation || !playing) return@done
            advance()
        }
        speech.speak(text, "line-$gen")
    }

    private fun advance() {
        val book = current() ?: return
        val chapter = chapters.getOrNull(book.chapterIndex) ?: return
        if (book.sentenceIndex < chapter.sentences.lastIndex) {
            place(book.chapterIndex, book.sentenceIndex + 1)
        } else if (book.chapterIndex < chapters.lastIndex) {
            place(book.chapterIndex + 1, 0)
        } else {
            playing = false
            return
        }
        speakCurrent()
    }

    private fun place(chapterIndex: Int, sentenceIndex: Int) {
        val book = current() ?: return
        val next = book.copy(chapterIndex = chapterIndex, sentenceIndex = sentenceIndex)
        store.saveMeta(next)
        books = books.map { if (it.id == book.id) next else it }
    }
}

@Composable
fun LamplightApp(store: LibraryStore, speech: ReaderSpeech) {
    val state = remember { ShelfState(store, speech) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var coverFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { state.load() }
    }

    val pickBook = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            state.busy = "Reading the file…"
            state.error = null
            try {
                withContext(Dispatchers.IO) { store.import(uri) }
                state.refresh()
            } catch (error: Exception) {
                state.error = error.message ?: "Could not open that file."
            } finally {
                state.busy = null
            }
        }
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val id = coverFor
        coverFor = null
        if (uri == null || id == null) return@rememberLauncherForActivityResult
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { shrinkJpeg(it.readBytes()) }
            }
            if (jpeg != null) {
                withContext(Dispatchers.IO) { store.setCover(id, jpeg) }
                state.refresh()
            }
        }
    }

    BackHandler(enabled = state.sheet != null || state.openId != null) {
        when {
            state.sheet != null -> state.sheet = null
            else -> state.close()
        }
    }

    Box(Modifier.fillMaxSize().background(Paper)) {
        if (state.openId == null) {
            Shelf(state, onAdd = {
                pickBook.launch(
                    arrayOf(
                        "application/pdf",
                        "application/epub+zip",
                        "text/markdown",
                        "text/plain",
                        "text/*",
                    ),
                )
            }, onCover = { id ->
                coverFor = id
                pickCover.launch(arrayOf("image/*"))
            }, onClearCover = { id ->
                scope.launch {
                    withContext(Dispatchers.IO) { store.setCover(id, null) }
                    state.refresh()
                }
            })
        } else {
            Reader(state)
        }
        val sheet = state.sheet
        if (sheet != null) {
            Sheet(sheet, state)
        }
        state.error?.let { message ->
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Spine)
                    .padding(16.dp),
            ) {
                Text(message, color = LampInk)
                TextButton(onClick = { state.error = null }) { Text("Close", color = LampInk) }
            }
        }
        state.pendingDelete?.let { id ->
            val title = state.books.find { it.id == id }?.title ?: "this book"
            AlertDialog(
                onDismissRequest = { state.pendingDelete = null },
                title = { Text("Remove this book?") },
                text = { Text("$title leaves the shelf on this phone.") },
                confirmButton = {
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { store.delete(id) }
                            if (state.openId == id) state.close()
                            state.pendingDelete = null
                            state.refresh()
                        }
                    }) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = { state.pendingDelete = null }) { Text("Keep") }
                },
            )
        }
    }
}

@Composable
private fun Shelf(
    state: ShelfState,
    onAdd: () -> Unit,
    onCover: (String) -> Unit,
    onClearCover: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(28.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Reader", color = Lamp, style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                Text("Lamplight", style = androidx.compose.material3.MaterialTheme.typography.headlineLarge)
                Text(
                    "PDF, EPUB, and Markdown. Pick up where the sentence left off.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                )
            }
            RoundButton(onClick = { state.sheet = "voices" }) {
                Icon(Icons.Filled.Headphones, "Voices", tint = LampInk)
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier
                .clip(CircleShape)
                .background(Lamp)
                .clickable(enabled = state.busy == null, onClick = onAdd)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, null, tint = LampInk)
            Spacer(Modifier.width(8.dp))
            Text(state.busy ?: "Add a file", color = LampInk)
        }
        if (state.books.isEmpty()) {
            Text(
                "The shelf is empty. Add a PDF, an EPUB, or a Markdown note.",
                Modifier.padding(top = 32.dp),
                color = Muted,
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(state.books, key = { it.id }) { book ->
                    BookCard(book, onOpen = { state.open(book.id) }, onCover = { onCover(book.id) }, onClear = { onClearCover(book.id) }, onDelete = { state.pendingDelete = book.id })
                }
            }
        }
    }
}

@Composable
private fun BookCard(
    book: BookMeta,
    onOpen: () -> Unit,
    onCover: () -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit,
) {
    Column {
        Box(Modifier.clickable(onClick = onOpen)) {
            Cover(book)
        }
        Text(
            book.title,
            Modifier.padding(top = 8.dp).clickable(onClick = onOpen),
            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOf(book.kind.uppercase(), book.author).filter { it.isNotBlank() }.joinToString(" · "),
            color = Muted,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
        )
        Text(
            book.chapterTitles.getOrElse(book.chapterIndex) { "Start" },
            color = Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
        )
        Row {
            TextButton(onClick = onCover) {
                Icon(Icons.Filled.Image, null, Modifier.size(18.dp))
                Text("Cover")
            }
            if (book.coverPath != null) {
                IconButton(onClick = onClear) { Icon(Icons.Filled.Close, "Remove cover") }
            }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Remove ${book.title}") }
        }
    }
}

@Composable
private fun Cover(book: BookMeta) {
    val path = book.coverPath
    val bitmap = remember(path) { path?.let { BitmapFactory.decodeFile(it) } }
    if (bitmap != null) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(20.dp))
                .background(Spine),
        ) {
            Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Text(
                book.kind.uppercase(),
                Modifier.padding(8.dp).clip(CircleShape).background(Spine).padding(horizontal = 8.dp, vertical = 4.dp),
                color = LampInk,
            )
        }
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(20.dp))
                .background(Spine),
        ) {
            Box(Modifier.width(10.dp).fillMaxSize().background(Lamp))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.Bottom) {
                Spacer(Modifier.weight(1f))
                Text(book.kind.uppercase(), color = LampInk.copy(alpha = 0.7f))
                Text(book.title, color = LampInk, style = androidx.compose.material3.MaterialTheme.typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Reader(state: ShelfState) {
    val book = state.current() ?: return
    val chapter = state.chapters.getOrNull(book.chapterIndex) ?: return
    val marked = book.bookmarks.any { it.chapterIndex == book.chapterIndex && it.sentenceIndex == book.sentenceIndex }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { state.close() }) { Icon(Icons.Filled.ArrowBack, "Back to shelf", tint = Ink) }
            Column(Modifier.weight(1f)) {
                Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                Text(chapter.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted)
            }
            IconButton(onClick = { state.sheet = "chapters" }) { Icon(Icons.Filled.List, "Chapters", tint = Ink) }
            IconButton(onClick = { state.sheet = "bookmarks" }) {
                Icon(Icons.Filled.Bookmark, "Bookmarks", tint = if (book.bookmarks.isEmpty()) Ink else Lamp)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Text(chapter.title, Modifier.padding(top = 12.dp, bottom = 12.dp), style = androidx.compose.material3.MaterialTheme.typography.headlineMedium)
            chapter.sentences.forEachIndexed { index, sentence ->
                Text(
                    sentence.text,
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (index == book.sentenceIndex) Wash else Paper)
                        .clickable { state.jump(book.chapterIndex, index) }
                        .padding(12.dp),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Column(Modifier.fillMaxWidth().background(Spine).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(chapter.title, color = LampInk.copy(alpha = 0.7f), maxLines = 1, modifier = Modifier.weight(1f))
                Text("${book.sentenceIndex + 1} / ${chapter.sentences.size}", color = LampInk.copy(alpha = 0.7f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                DockButton("Previous chapter", { state.stepChapter(-1) }) { Icon(Icons.Filled.FastRewind, null, tint = LampInk) }
                DockButton("Previous sentence", { state.stepSentence(-1) }) { Icon(Icons.Filled.SkipPrevious, null, tint = LampInk) }
                IconButton(onClick = { if (state.playing) state.pause() else state.play() }, modifier = Modifier.size(64.dp).clip(CircleShape).background(Lamp)) {
                    Icon(if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (state.playing) "Pause" else "Play", tint = LampInk, modifier = Modifier.size(32.dp))
                }
                DockButton("Next sentence", { state.stepSentence(1) }) { Icon(Icons.Filled.SkipNext, null, tint = LampInk) }
                DockButton("Next chapter", { state.stepChapter(1) }) { Icon(Icons.Filled.FastForward, null, tint = LampInk) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("%.1f×".format(state.speed), color = LampInk.copy(alpha = 0.7f), modifier = Modifier.width(44.dp))
                Slider(
                    value = state.speed,
                    onValueChange = {
                        state.speed = it
                        state.speech.rate = it
                    },
                    valueRange = 0.7f..1.6f,
                    modifier = Modifier.weight(1f),
                )
            }
            Row {
                TextButton(onClick = { state.toggleBookmark() }) {
                    Icon(Icons.Filled.Bookmark, null, tint = if (marked) Lamp else LampInk)
                    Text(if (marked) "Marked" else "Mark", color = LampInk)
                }
                TextButton(onClick = { state.sheet = "voices" }) {
                    Icon(Icons.Filled.Headphones, null, tint = LampInk)
                    Text("Voices", color = LampInk)
                }
            }
        }
    }
}

@Composable
private fun DockButton(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        icon()
    }
}

@Composable
private fun RoundButton(onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Spine)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { icon() }
}

@Composable
private fun Sheet(kind: String, state: ShelfState) {
    Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.4f)).clickable { state.sheet = null }) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Sheet)
                .clickable(enabled = false) {}
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (kind) {
                        "chapters" -> "Chapters"
                        "bookmarks" -> "Bookmarks"
                        else -> "Voices"
                    },
                    Modifier.weight(1f),
                    style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                )
                IconButton(onClick = { state.sheet = null }) { Icon(Icons.Filled.Close, "Close") }
            }
            when (kind) {
                "chapters" -> ChapterList(state)
                "bookmarks" -> BookmarkList(state)
                else -> VoiceList(state)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ChapterList(state: ShelfState) {
    val book = state.current()
    state.chapters.forEachIndexed { index, chapter ->
        Text(
            chapter.title,
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (book?.chapterIndex == index) Wash else Sheet)
                .clickable {
                    state.jump(index, 0)
                    state.sheet = null
                }
                .padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}

@Composable
private fun BookmarkList(state: ShelfState) {
    val book = state.current()
    if (book == null || book.bookmarks.isEmpty()) {
        Text("No bookmarks yet. Mark keeps the sentence you are on.", color = Muted, modifier = Modifier.padding(vertical = 8.dp))
        return
    }
    book.bookmarks.forEach { mark ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Paper)
                    .clickable {
                        state.jump(mark.chapterIndex, mark.sentenceIndex)
                        state.sheet = null
                    }
                    .padding(12.dp),
            ) {
                Text(book.chapterTitles.getOrElse(mark.chapterIndex) { "Chapter" }, color = Muted)
                Text(mark.excerpt, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
            }
            IconButton(onClick = { state.removeBookmark(mark.id) }) { Icon(Icons.Filled.Delete, "Remove bookmark") }
        }
    }
}

@Composable
private fun VoiceList(state: ShelfState) {
    Text("Hear before you download", color = Muted)
    Text(
        "These are the published neural clips. Reading uses a voice already on this phone.",
        color = Muted,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    VOICE_SAMPLES.forEach { sample ->
        val active = state.previewId == sample.id
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    if (active) {
                        state.speech.stopSample()
                        state.previewId = null
                    } else {
                        state.pause()
                        state.previewId = sample.id
                        state.speech.playSample(sample.url) {
                            if (state.previewId == sample.id) state.previewId = null
                        }
                    }
                },
                modifier = Modifier.clip(CircleShape).background(Lamp),
            ) {
                Icon(if (active) Icons.Filled.Stop else Icons.Filled.PlayArrow, sample.name, tint = LampInk)
            }
            Column(Modifier.padding(start = 12.dp)) {
                Text(sample.name)
                Text(sample.detail, color = Muted)
            }
        }
    }
    Text("Read with", color = Muted, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
    val voices = remember(state.voiceTick) { state.speech.deviceVoices() }
    LaunchedEffect(Unit) { state.voiceTick += 1 }
    if (voices.isEmpty()) {
        Text("This phone has not listed a voice yet.", color = Muted)
    } else {
        voices.take(24).forEach { voice ->
            Text(
                "${voice.name}  ${voice.locale.toLanguageTag()}",
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (state.voiceName == voice.name) Wash else Sheet)
                    .clickable {
                        state.voiceName = voice.name
                        state.speech.selectVoice(voice.name)
                    }
                    .padding(vertical = 12.dp, horizontal = 8.dp),
            )
        }
    }
}
