package com.example.keepnotes.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.keepnotes.R
import com.example.keepnotes.ui.main.MainActivity
import java.io.File

class KeepNotesWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val notesDir = File(context.filesDir, "notes")
        val count = notesDir.listFiles { f -> f.isFile && f.extension == "json" }?.size ?: 0

        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_keepnotes)
            views.setTextViewText(
                R.id.tvWidgetCount,
                context.getString(R.string.widget_note_count, count)
            )
            views.setOnClickPendingIntent(
                R.id.btnWidgetNewNote,
                createLaunchIntent(context, 101, MainActivity.START_MODE_NOTE)
            )
            views.setOnClickPendingIntent(
                R.id.btnWidgetChecklist,
                createLaunchIntent(context, 102, MainActivity.START_MODE_CHECKLIST)
            )
            views.setOnClickPendingIntent(
                R.id.btnWidgetVoice,
                createLaunchIntent(context, 103, MainActivity.START_MODE_VOICE)
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    private fun createLaunchIntent(context: Context, requestCode: Int, mode: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_MODE, mode)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
