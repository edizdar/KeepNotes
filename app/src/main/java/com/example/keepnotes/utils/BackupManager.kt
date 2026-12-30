package com.example.keepnotes.utils

import android.content.Context
import android.net.Uri
import com.example.keepnotes.drive.DriveManager
import com.example.keepnotes.model.Note
import com.example.keepnotes.model.NoteStatus
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BackupManager {
    private val gson = Gson()
    private const val LABELS_PREF = "labels_prefs"
    private const val LABELS_KEY = "labels_set"
    private const val SYNC_PREF = "keepnotes_sync_prefs"
    private const val KEY_DELETED_IDS = "deleted_note_ids"

    suspend fun exportBackupZip(context: Context, destUri: Uri): Int = withContext(Dispatchers.IO) {
        var noteCount = 0
        val outStream = context.contentResolver.openOutputStream(destUri)
            ?: throw IllegalStateException("Cannot open destination stream")

        ZipOutputStream(outStream).use { zip ->
            val notesDir = File(context.filesDir, "notes")
            if (notesDir.exists()) {
                notesDir.listFiles { f -> f.isFile && f.extension == "json" }?.forEach { file ->
                    val raw = file.readText(Charsets.UTF_8)
                    val plain = NoteCrypto.decryptIfNeeded(raw)
                    zip.putNextEntry(ZipEntry("notes/${file.name}"))
                    zip.write(plain.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    noteCount++
                }
            }

            context.filesDir.listFiles { f ->
                f.isFile && (f.name.endsWith(".m4a") || f.name.endsWith(".mp4"))
            }?.forEach { audio ->
                zip.putNextEntry(ZipEntry("audio/${audio.name}"))
                FileInputStream(audio).use { it.copyTo(zip) }
                zip.closeEntry()
            }

            val mediaDir = File(context.filesDir, "media")
            if (mediaDir.exists()) {
                mediaDir.listFiles { f -> f.isFile }?.forEach { media ->
                    zip.putNextEntry(ZipEntry("media/${media.name}"))
                    FileInputStream(media).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }

            val labels = context.getSharedPreferences(LABELS_PREF, Context.MODE_PRIVATE)
                .getStringSet(LABELS_KEY, emptySet()) ?: emptySet()
            zip.putNextEntry(ZipEntry("labels.json"))
            zip.write(gson.toJson(labels.toList()).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        noteCount
    }

    suspend fun importBackupZip(context: Context, srcUri: Uri): Int = withContext(Dispatchers.IO) {
        var importedNotes = 0
        val inStream = context.contentResolver.openInputStream(srcUri)
            ?: throw IllegalStateException("Cannot open backup stream")

        val notesDir = File(context.filesDir, "notes").apply { if (!exists()) mkdirs() }
        val mediaDir = File(context.filesDir, "media").apply { if (!exists()) mkdirs() }
        val syncPrefs = context.getSharedPreferences(SYNC_PREF, Context.MODE_PRIVATE)
        val deletedIds = (syncPrefs.getStringSet(KEY_DELETED_IDS, emptySet()) ?: emptySet()).toMutableSet()
        var deletedModified = false
        val now = System.currentTimeMillis()

        ZipInputStream(inStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val safeName = File(entry.name).name
                    if (safeName.isNotBlank()) {
                        when {
                            entry.name.startsWith("notes/") && safeName.endsWith(".json") -> {
                                val target = File(notesDir, safeName)
                                val rawJson = zip.readBytes().toString(Charsets.UTF_8)
                                val plainJson = NoteCrypto.decryptIfNeeded(rawJson)
                                val parsed = try {
                                    gson.fromJson(plainJson, Note::class.java)?.let { DriveManager.sanitizeNote(it) }
                                } catch (_: Exception) {
                                    null
                                }
                                val toWrite = if (parsed != null) {
                                    if (deletedIds.remove(parsed.id)) {
                                        deletedModified = true
                                    }
                                    if (parsed.status != NoteStatus.TRASH && parsed.reminderAt > now) {
                                        try {
                                            ReminderScheduler.schedule(context, parsed)
                                        } catch (_: Exception) {
                                        }
                                    }
                                    NoteCrypto.encryptIfLocked(
                                        gson.toJson(parsed),
                                        parsed.status == NoteStatus.LOCKED
                                    )
                                } else {
                                    rawJson
                                }
                                target.writeText(toWrite, Charsets.UTF_8)
                                importedNotes++
                            }
                            entry.name.startsWith("audio/") -> {
                                val target = File(context.filesDir, safeName)
                                FileOutputStream(target).use { zip.copyTo(it) }
                            }
                            entry.name.startsWith("media/") -> {
                                val target = File(mediaDir, safeName)
                                FileOutputStream(target).use { zip.copyTo(it) }
                            }
                            entry.name == "labels.json" -> {
                                val text = zip.readBytes().toString(Charsets.UTF_8)
                                val type = object : TypeToken<List<String>>() {}.type
                                val restored: List<String>? = try {
                                    gson.fromJson(text, type)
                                } catch (_: Exception) {
                                    null
                                }
                                if (!restored.isNullOrEmpty()) {
                                    val prefs = context.getSharedPreferences(LABELS_PREF, Context.MODE_PRIVATE)
                                    val merged = (prefs.getStringSet(LABELS_KEY, emptySet()) ?: emptySet())
                                        .toMutableSet()
                                    merged.addAll(restored)
                                    prefs.edit().putStringSet(LABELS_KEY, merged).apply()
                                }
                            }
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (deletedModified) {
            syncPrefs.edit().putStringSet(KEY_DELETED_IDS, deletedIds).apply()
        }
        importedNotes
    }
}
