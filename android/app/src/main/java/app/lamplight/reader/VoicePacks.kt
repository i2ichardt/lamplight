package app.lamplight.reader

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object VoicePacks {
    fun directory(context: Context, id: String): File = File(context.filesDir, "voices/$id")

    fun isReady(context: Context, id: String): Boolean {
        val dir = directory(context, id)
        if (!dir.isDirectory) return false
        val hasModel = dir.walkTopDown().any { it.isFile && it.name.endsWith(".onnx") }
        val hasTokens = dir.walkTopDown().any { it.isFile && it.name == "tokens.txt" }
        if (!hasModel || !hasTokens) return false
        if (id == KOKORO_PACK) {
            return dir.walkTopDown().any { it.isFile && it.name == "voices.bin" }
        }
        return true
    }

    fun ensureBundled(context: Context) {
        for (path in listOf("voices/amy", "voices/ryan", "voices/espeak-ng-data")) {
            val id = path.substringAfterLast('/')
            val dest = if (id == "espeak-ng-data") File(context.filesDir, "voices/espeak-ng-data") else directory(context, id)
            if (id != "espeak-ng-data" && isReady(context, id)) continue
            if (id == "espeak-ng-data" && File(dest, "en_dict").isDirectory) continue
            dest.deleteRecursively()
            copyAssetDir(context, path, dest)
        }
    }

    private fun copyAssetDir(context: Context, assetPath: String, dest: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input -> dest.outputStream().use { input.copyTo(it) } }
        } else {
            dest.mkdirs()
            for (child in children) copyAssetDir(context, "$assetPath/$child", File(dest, child))
        }
    }

    fun download(context: Context, pack: VoiceSample, onProgress: (String) -> Unit) {
        val archive = pack.archiveUrl ?: error("This voice has a sample only. There is no pack to download.")
        val dest = directory(context, pack.packId)
        val staging = File(context.cacheDir, "voice-${pack.id}").apply {
            deleteRecursively()
            mkdirs()
        }
        val file = File(context.cacheDir, "${pack.id}.tar.bz2")
        try {
            onProgress("Downloading ${pack.name}…")
            downloadFile(archive, file) { read, total ->
                val note = if (total > 0) {
                    "Downloading ${pack.name}… ${read * 100 / total}%"
                } else {
                    "Downloading ${pack.name}…"
                }
                onProgress(note)
            }
            onProgress("Installing ${pack.name}…")
            extractTarBz2(file, staging)
            dest.deleteRecursively()
            dest.parentFile?.mkdirs()
            if (!staging.renameTo(dest)) {
                staging.copyRecursively(dest, overwrite = true)
                staging.deleteRecursively()
            }
            if (!isReady(context, pack.packId)) error("The pack downloaded, but the voice model was not inside it.")
        } finally {
            file.delete()
            staging.deleteRecursively()
        }
    }

    private fun downloadFile(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 20000
        connection.readTimeout = 120000
        connection.connect()
        if (connection.responseCode !in 200..299) {
            error("Download failed (${connection.responseCode}).")
        }
        val total = connection.contentLengthLong
        connection.inputStream.use { input ->
            FileOutputStream(dest).use { output ->
                val buffer = ByteArray(64 * 1024)
                var readTotal = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    readTotal += count
                    if (readTotal % (256 * 1024) < count) onProgress(readTotal, total)
                }
            }
        }
        connection.disconnect()
    }

    private fun extractTarBz2(archive: File, dest: File) {
        BZip2CompressorInputStream(archive.inputStream()).use { bzip ->
            TarArchiveInputStream(bzip).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/')
                    val out = File(dest, name)
                    val root = dest.canonicalFile
                    val target = out.canonicalFile
                    if (!target.path.startsWith(root.path + File.separator) && target != root) {
                        error("The pack contained an unsafe path.")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { tar.copyTo(it) }
                    }
                    entry = tar.nextEntry
                }
            }
        }
    }
}
