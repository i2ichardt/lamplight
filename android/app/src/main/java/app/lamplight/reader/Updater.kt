package app.lamplight.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdate(val version: String, val notes: String, val apkUrl: String)

object Updater {
    fun check(current: String): AppUpdate? {
        val connection = URL("https://api.github.com/repos/i2ichardt/lamplight/releases/latest").openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "Lamplight")
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.connectTimeout = 20000
        connection.readTimeout = 20000
        if (connection.responseCode !in 200..299) error("GitHub did not answer (${connection.responseCode}).")
        val json = JSONObject(connection.inputStream.bufferedReader().readText())
        connection.disconnect()
        val version = json.getString("tag_name").removePrefix("v")
        if (!isNewer(version, current)) return null
        val assets = json.getJSONArray("assets")
        var apk: String? = null
        for (index in 0 until assets.length()) {
            val asset = assets.getJSONObject(index)
            if (asset.getString("name").endsWith(".apk")) apk = asset.getString("browser_download_url")
        }
        return apk?.let { AppUpdate(version, json.optString("body"), it) }
    }

    fun download(context: Context, url: String, onProgress: (String) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val dest = File(dir, "lamplight-update.apk")
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "Lamplight")
        connection.connectTimeout = 20000
        connection.readTimeout = 120000
        connection.connect()
        if (connection.responseCode !in 200..299) error("Download failed (${connection.responseCode}).")
        val total = connection.contentLengthLong
        connection.inputStream.use { input ->
            dest.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var readTotal = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    readTotal += count
                    if (total > 0 && readTotal % (512 * 1024) < count) {
                        onProgress("Downloading update… ${readTotal * 100 / total}%")
                    }
                }
            }
        }
        connection.disconnect()
        return dest
    }

    fun install(context: Context, apk: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settings)
            error("Allow Lamplight to install updates, then tap Install again.")
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun isNewer(remote: String, current: String): Boolean {
        val next = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val here = current.split('.').map { it.toIntOrNull() ?: 0 }
        val count = maxOf(next.size, here.size)
        for (index in 0 until count) {
            val left = next.getOrElse(index) { 0 }
            val right = here.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }
}
