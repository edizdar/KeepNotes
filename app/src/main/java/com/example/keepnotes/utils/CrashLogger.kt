package com.example.keepnotes.utils

import android.annotation.SuppressLint
import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashLogger {
    private const val PREF = "keepnotes_prefs"
    private const val KEY_HAD_CRASH = "had_crash"
    private const val MAX_LOG_BYTES = 256L * 1024L

    @Volatile
    private var installed = false

    @SuppressLint("ApplySharedPref")
    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeLog(appContext, "crash_log.txt", "UNCAUGHT [${thread.name}]", throwable)
                appContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_HAD_CRASH, true)
                    .commit()
            } catch (_: Exception) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun logError(context: Context, tag: String, throwable: Throwable) {
        try {
            writeLog(context.applicationContext, "app_log.txt", tag, throwable)
        } catch (_: Exception) {
        }
    }

    fun consumeCrashFlag(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val hadCrash = prefs.getBoolean(KEY_HAD_CRASH, false)
        if (hadCrash) {
            prefs.edit().putBoolean(KEY_HAD_CRASH, false).apply()
        }
        return hadCrash
    }

    private fun writeLog(context: Context, fileName: String, tag: String, throwable: Throwable) {
        val logsDir = File(context.filesDir, "logs").apply { if (!exists()) mkdirs() }
        val file = File(logsDir, fileName)
        if (file.exists() && file.length() > MAX_LOG_BYTES) {
            file.writeText("")
        }
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        file.appendText("[$ts] $tag\n$sw\n---\n", Charsets.UTF_8)
    }
}
