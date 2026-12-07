package com.bfl.bflwh.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.bfl.bflwh.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A newer build published on the update server (see publish-update.ps1). */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String?,
    val sizeBytes: Long,
    val notes: String,
    val mandatory: Boolean,
)

/**
 * Over-the-internet self update: reads version.json from [BuildConfig.UPDATE_URL], downloads the
 * newer APK into the app cache and hands it to Android's package installer.
 *
 * version.json:
 * { "versionCode": 6, "versionName": "1.5", "apk": "bflwh.apk", "sha256": "...", "size": 123,
 *   "notes": "...", "mandatory": false }
 * "apk" may be relative to version.json's URL.
 */
object AppUpdater {

    private const val TIMEOUT_MS = 15_000
    private const val APK_MIME = "application/vnd.android.package-archive"

    val isConfigured: Boolean get() = BuildConfig.UPDATE_URL.isNotBlank()

    /** Returns the published update if it is newer than the installed build, else null. */
    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        val base = URL(BuildConfig.UPDATE_URL)
        val conn = (base.openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = false // a redirect means a login page, not our file
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val info = UpdateInfo(
                versionCode = json.getInt("versionCode"),
                versionName = json.optString("versionName"),
                apkUrl = URL(base, json.optString("apk", "bflwh.apk")).toString(),
                sha256 = json.optString("sha256").takeIf { it.isNotBlank() },
                sizeBytes = json.optLong("size", -1L),
                notes = json.optString("notes"),
                mandatory = json.optBoolean("mandatory", false),
            )
            info.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads the APK, reporting progress 0..1 (or -1 when the size is unknown). */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, "bflwh-${info.versionCode}.apk")

            val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = 60_000
                useCaches = false
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    error("Download failed (HTTP ${conn.responseCode})")
                }
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var read = 0L
                conn.inputStream.use { input ->
                    target.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            read += n
                            onProgress(if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else -1f)
                        }
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (info.sha256 != null && !info.sha256.equals(actual, ignoreCase = true)) {
                    target.delete()
                    error("Downloaded file is corrupt (checksum mismatch). Please try again.")
                }
                target
            } catch (t: Throwable) {
                target.delete()
                throw t
            } finally {
                conn.disconnect()
            }
        }

    /** Android 8+ requires the user to allow "Install unknown apps" for this app once. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
