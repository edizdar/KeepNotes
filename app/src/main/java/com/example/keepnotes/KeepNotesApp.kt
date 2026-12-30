package com.example.keepnotes

import androidx.multidex.MultiDexApplication
import com.example.keepnotes.utils.CrashLogger
import com.example.keepnotes.utils.LocaleManager
import com.example.keepnotes.utils.ThemeManager

class KeepNotesApp : MultiDexApplication() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        LocaleManager.applySavedLocale(this)
        ThemeManager.apply(this)
    }
}
