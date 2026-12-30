package com.example.keepnotes.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.ProgressBar
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.example.keepnotes.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {
    private const val RELEASES_URL = "https://api.github.com/repos/edizdar/KeepNotes/releases"
    private const val CACHE_PREF = "keepnotes_update_cache"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_LATEST_VERSION = "latest_version"
    private const val KEY_LATEST_NOTES = "latest_notes"
    private const val KEY_LATEST_URL = "latest_apk_url"
    private const val KEY_LATEST_FILE = "latest_apk_name"
    private const val CACHE_TTL_MS = 2L * 60L * 60L * 1000L

    data class ReleaseInfo(
        val version: String,
        val notes: String,
        val apkUrl: String,
        val apkName: String
    )

    fun getCurrentVersion(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.7.0"
        } catch (_: Exception) {
            "2.7.0"
        }
    }

    internal fun compareVersions(a: String, b: String): Int {
        val pa = a.removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    suspend fun fetchLatestRelease(context: Context, forceRefresh: Boolean): ReleaseInfo? =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(CACHE_PREF, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L)
            if (!forceRefresh && now - lastCheck < CACHE_TTL_MS) {
                val ver = prefs.getString(KEY_LATEST_VERSION, null)
                val url = prefs.getString(KEY_LATEST_URL, null)
                val name = prefs.getString(KEY_LATEST_FILE, null)
                val notes = prefs.getString(KEY_LATEST_NOTES, "").orEmpty()
                if (!ver.isNullOrBlank() && !url.isNullOrBlank() && !name.isNullOrBlank()) {
                    return@withContext ReleaseInfo(ver, notes, url, name)
                }
                return@withContext null
            }

            var conn: HttpURLConnection? = null
            try {
                val current = getCurrentVersion(context)
                conn = (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "KeepNotes-Android/$current")
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                val code = conn.responseCode
                if (code == 403 || code == 429 || code !in 200..299) {
                    return@withContext null
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONArray(body)
                var best: ReleaseInfo? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) continue
                    val tag = obj.optString("tag_name", "").trim()
                    if (tag.isEmpty()) continue
                    val assets = obj.optJSONArray("assets") ?: continue
                    var apkUrl: String? = null
                    var apkName: String? = null
                    for (j in 0 until assets.length()) {
                        val a = assets.optJSONObject(j) ?: continue
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkName = name
                            apkUrl = a.optString("browser_download_url", "")
                            break
                        }
                    }
                    if (!apkUrl.isNullOrBlank() && !apkName.isNullOrBlank()) {
                        val candidate = ReleaseInfo(
                            version = tag.removePrefix("v").removePrefix("V"),
                            notes = obj.optString("body", "").take(600),
                            apkUrl = apkUrl,
                            apkName = apkName
                        )
                        if (best == null || compareVersions(candidate.version, best.version) > 0) {
                            best = candidate
                        }
                    }
                }
                prefs.edit().apply {
                    putLong(KEY_LAST_CHECK, now)
                    if (best != null) {
                        putString(KEY_LATEST_VERSION, best.version)
                        putString(KEY_LATEST_NOTES, best.notes)
                        putString(KEY_LATEST_URL, best.apkUrl)
                        putString(KEY_LATEST_FILE, best.apkName)
                    } else {
                        remove(KEY_LATEST_VERSION)
                        remove(KEY_LATEST_NOTES)
                        remove(KEY_LATEST_URL)
                        remove(KEY_LATEST_FILE)
                    }
                }.apply()
                best
            } catch (_: Exception) {
                null
            } finally {
                conn?.disconnect()
            }
        }

    fun promptUpdate(activity: Activity, info: ReleaseInfo, onDownloadStart: (ReleaseInfo) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val notesText = info.notes.ifBlank { activity.getString(R.string.update_no_notes) }
        val message = activity.getString(R.string.update_message, info.version, notesText)
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_available_title))
            .setMessage(message)
            .setPositiveButton(activity.getString(R.string.update_download_install)) { _, _ ->
                onDownloadStart(info)
            }
            .setNegativeButton(activity.getString(R.string.update_later), null)
            .show()
    }

    suspend fun downloadAndInstallApk(
        activity: Activity,
        apkUrl: String,
        apkFileName: String
    ) {
        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val tvPercent = TextView(activity).apply {
            text = activity.getString(R.string.downloading_percent, 0)
            setPadding(0, 12, 0, 0)
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 36, 56, 20)
            addView(progressBar)
            addView(tvPercent)
        }

        val dialog = withContext(Dispatchers.Main) {
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.downloading_update))
                .setView(container)
                .setCancelable(false)
                .create().also { it.show() }
        }

        val outFile = withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val safeName = File(apkFileName).name.ifBlank { "update.apk" }
                val dir = File(activity.cacheDir, "updates").apply { if (!exists()) mkdirs() }
                val target = File(dir, safeName)
                conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "KeepNotes-Android/${getCurrentVersion(activity)}")
                }
                if (conn.responseCode !in 200..299) return@withContext null
                val total = conn.contentLength.toLong()
                var downloaded = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                withContext(Dispatchers.Main) {
                                    progressBar.progress = pct
                                    tvPercent.text = activity.getString(R.string.downloading_percent, pct)
                                }
                            }
                        }
                    }
                }
                target
            } catch (e: Exception) {
                CrashLogger.logError(activity, "UpdateDownload", e)
                null
            } finally {
                conn?.disconnect()
            }
        }

        withContext(Dispatchers.Main) {
            if (!activity.isFinishing && !activity.isDestroyed) {
                dialog.dismiss()
            }
            if (outFile == null || !outFile.exists()) {
                Toast.makeText(activity, R.string.update_download_failed, Toast.LENGTH_LONG).show()
                return@withContext
            }
            try {
                if (!activity.packageManager.canRequestPackageInstalls()) {
                    Toast.makeText(activity, R.string.update_install_permission_needed, Toast.LENGTH_LONG).show()
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")
                    )
                    activity.startActivity(permIntent)
                    return@withContext
                }
                val apkUri = FileProvider.getUriForFile(
                    activity,
                    "${activity.packageName}.provider",
                    outFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activity.startActivity(installIntent)
            } catch (e: Exception) {
                CrashLogger.logError(activity, "InstallApk", e)
                Toast.makeText(activity, R.string.update_install_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
