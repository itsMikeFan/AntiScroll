package io.github.itsmikefan.antiscroll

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

/** Checks the public repo's latest GitHub Release and installs it after verifying its SHA-256. */
class Updater(private val context: Context) {
    data class Release(val tag: String, val apkUrl: String, val sha256Url: String)

    /** The latest release if it is newer than this build, else null. */
    suspend fun checkForUpdate(): Release? = withContext(Dispatchers.IO) {
        val o = JSONObject(get("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").decodeToString())
        val tag = o.getString("tag_name")
        if (!Versions.isNewer(tag, BuildConfig.VERSION_NAME)) return@withContext null
        val assets = o.getJSONArray("assets").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val apk = assets.first { it.getString("name").endsWith(".apk") }
        val sha = assets.first { it.getString("name") == apk.getString("name") + ".sha256" }
        Release(tag, apk.getString("browser_download_url"), sha.getString("browser_download_url"))
    }

    /** Downloads the APK and refuses it unless it matches the published checksum. */
    suspend fun download(r: Release): File = withContext(Dispatchers.IO) {
        val expected = get(r.sha256Url).decodeToString().trim().substringBefore(' ').lowercase()
        val bytes = get(r.apkUrl)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(actual == expected) { "Checksum mismatch, update rejected" }
        File(context.cacheDir, "updates/antiscroll.apk").apply { parentFile?.mkdirs(); writeBytes(bytes) }
    }

    /** Hands the APK to the system installer; the user confirms. */
    fun install(apk: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "AntiScroll-updater")
        if (url.startsWith("https://api.github.com/")) c.setRequestProperty("Accept", "application/vnd.github+json")
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }
}
