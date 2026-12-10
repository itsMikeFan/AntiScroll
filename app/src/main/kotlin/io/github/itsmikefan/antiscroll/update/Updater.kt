package io.github.itsmikefan.antiscroll.update

import io.github.itsmikefan.antiscroll.BuildConfig

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.itsmikefan.antiscroll.core.Versions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Self-update from GitHub Releases (the app is sideloaded), following ProFit's updater,
 * plus a SHA-256 check against the checksum file the release workflow publishes.
 */
class Updater(private val context: Context) {
    data class Release(val versionCode: Int, val versionName: String, val apkUrl: String, val sha256Url: String, val notes: String)

    private val repo = BuildConfig.UPDATE_REPO
    private val downloadPrefix = "https://github.com/$repo/releases/download/"

    /** Debug builds have a different app id, so they never self-update. */
    val enabled = !BuildConfig.DEBUG

    /** The latest release if it is newer than this build, else null. Throws on network errors. */
    suspend fun checkForUpdate(): Release? = withContext(Dispatchers.IO) {
        val conn = open("https://api.github.com/repos/$repo/releases/latest")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        val o = try {
            if (conn.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return@withContext null // no release yet
            check(conn.responseCode == HttpURLConnection.HTTP_OK) { "GitHub answered ${conn.responseCode}" }
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
        val tag = o.getString("tag_name")
        val code = Versions.versionCodeFromTag(tag) ?: return@withContext null
        if (code <= BuildConfig.VERSION_CODE) return@withContext null
        val assets = o.getJSONArray("assets").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val apk = assets.firstOrNull { it.getString("name").endsWith(".apk") } ?: return@withContext null
        val sha = assets.firstOrNull { it.getString("name") == apk.getString("name") + ".sha256" } ?: return@withContext null
        val apkUrl = apk.getString("browser_download_url")
        val shaUrl = sha.getString("browser_download_url")
        // Only ever download from this repository's releases.
        if (!apkUrl.startsWith(downloadPrefix, true) || !shaUrl.startsWith(downloadPrefix, true)) return@withContext null
        Release(code, tag.removePrefix("v"), apkUrl, shaUrl, o.optString("body"))
    }

    /** Downloads the APK into the cache and refuses it unless it matches the published checksum. */
    suspend fun download(r: Release): File = withContext(Dispatchers.IO) {
        val expected = fetch(r.sha256Url).decodeToString().trim().substringBefore(' ').lowercase()
        val bytes = fetch(r.apkUrl)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(actual == expected) { "Checksum mismatch, update rejected" }
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        File(dir, "AntiScroll-${r.versionName}.apk").apply { writeBytes(bytes) }
    }

    fun canInstall() = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Hands the APK to the system installer; Android checks it is signed with the same key. */
    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun fetch(url: String): ByteArray {
        val c = open(url)
        try {
            check(c.responseCode == HttpURLConnection.HTTP_OK) { "Download failed (${c.responseCode})" }
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        setRequestProperty("User-Agent", "AntiScroll-updater")
        connectTimeout = 15_000
        readTimeout = 30_000
        instanceFollowRedirects = true
    }
}
