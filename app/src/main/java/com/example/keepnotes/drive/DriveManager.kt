package com.example.keepnotes.drive

import android.content.Context
import android.util.Log
import com.example.keepnotes.model.AudioRecord
import com.example.keepnotes.model.Note
import com.example.keepnotes.model.NoteStatus
import com.example.keepnotes.utils.NoteCrypto
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.http.FileContent
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File as DriveFile
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.UUID

class DriveManager(private val context: Context) {

    companion object {
        private const val TAG = "DriveManager"
        private const val FOLDER_NAME = "KeepNotes"
        private const val APP_NAME = "KeepNotes"
        private const val SYNC_PREF = "keepnotes_sync_prefs"
        private const val KEY_DELETED_IDS = "deleted_note_ids"
        private val gson = Gson()

        /**
         * Gson bypasses Kotlin constructors and can inject nulls into non-null fields
         * when deserializing older note JSON files.
         */
        @Suppress("USELESS_ELVIS")
        internal fun sanitizeNote(raw: Note): Note {
            val safeId = (raw.id as String?)?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val safeTitle = (raw.title as String?) ?: ""
            val safeContent = (raw.content as String?) ?: ""
            val safeColor = (raw.color as String?)?.takeIf { it.isNotBlank() } ?: "#FFFFFF"
            val safeStatus = (raw.status as NoteStatus?) ?: NoteStatus.NORMAL
            val safeChecklist = (raw.checklistItems as List<com.example.keepnotes.model.ChecklistItem>?) ?: emptyList()
            val safeLabels = (raw.labels as List<String>?) ?: emptyList()
            val safeAudio = (raw.audioRecords as List<AudioRecord>?) ?: emptyList()
            val safeRepeat = (raw.reminderRepeat as String?) ?: ""
            return raw.copy(
                id = safeId,
                title = safeTitle,
                content = safeContent,
                color = safeColor,
                status = safeStatus,
                checklistItems = safeChecklist,
                labels = safeLabels,
                audioRecords = safeAudio,
                reminderRepeat = safeRepeat
            )
        }
    }

    private var driveService: Drive? = null
    private var folderId: String? = null
    private var currentAccountEmail: String? = null

    private val localNotesDir: File
        get() = File(context.filesDir, "notes").apply { if (!exists()) mkdirs() }

    private fun getDeletedIds(): MutableSet<String> {
        val prefs = context.getSharedPreferences(SYNC_PREF, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_DELETED_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun addDeletedId(id: String) {
        val prefs = context.getSharedPreferences(SYNC_PREF, Context.MODE_PRIVATE)
        val set = getDeletedIds()
        set.add(id)
        prefs.edit().putStringSet(KEY_DELETED_IDS, set).apply()
    }

    private fun removeDeletedId(id: String) {
        val prefs = context.getSharedPreferences(SYNC_PREF, Context.MODE_PRIVATE)
        val set = getDeletedIds()
        if (set.remove(id)) {
            prefs.edit().putStringSet(KEY_DELETED_IDS, set).apply()
        }
    }

    private fun resolveAudioRecords(records: List<AudioRecord>): List<AudioRecord> {
        return records.map { audio ->
            val rawName = (audio.fileName as String?) ?: ""
            val safeName = if (rawName.isNotBlank()) File(rawName).name else ""
            if (safeName.isNotBlank()) {
                audio.copy(
                    fileName = safeName,
                    localPath = File(context.filesDir, safeName).absolutePath
                )
            } else {
                audio.copy(fileName = "", localPath = null)
            }
        }
    }

    fun initialize(account: GoogleSignInAccount? = null, email: String? = null) {
        val targetEmail = account?.email ?: email
        if (targetEmail != currentAccountEmail) {
            folderId = null
            currentAccountEmail = targetEmail
        }
        if (targetEmail.isNullOrBlank()) {
            driveService = null
            folderId = null
            return
        }
        try {
            val credential = GoogleAccountCredential.usingOAuth2(
                context,
                listOf(DriveScopes.DRIVE_FILE)
            ).also {
                if (account?.account != null) {
                    it.selectedAccount = account.account
                } else {
                    it.selectedAccountName = targetEmail
                }
            }

            driveService = Drive.Builder(
                NetHttpTransport(),
                GsonFactory.getDefaultInstance(),
                credential
            ).setApplicationName(APP_NAME).build()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Drive", e)
            driveService = null
            folderId = null
        }
    }

    fun isInitialized(): Boolean = driveService != null

    private suspend fun ensureFolder(): String = withContext(Dispatchers.IO) {
        folderId?.let { return@withContext it }
        val service = driveService ?: throw IllegalStateException("Drive not initialized")

        val result = service.files().list()
            .setQ("mimeType='application/vnd.google-apps.folder' and name='$FOLDER_NAME' and trashed=false")
            .setSpaces("drive")
            .setFields("files(id)")
            .execute()

        val existing = result.files
        if (!existing.isNullOrEmpty()) {
            folderId = existing[0].id
            return@withContext folderId!!
        }

        val meta = DriveFile().apply {
            name = FOLDER_NAME
            mimeType = "application/vnd.google-apps.folder"
        }
        val folder = service.files().create(meta).setFields("id").execute()
        folderId = folder.id
        folderId!!
    }

    suspend fun uploadAudioFile(localPath: String, fileName: String): String = withContext(Dispatchers.IO) {
        val service = driveService ?: throw IllegalStateException("Drive not initialized")
        val fId = ensureFolder()
        val file = File(localPath)
        if (!file.exists() || !file.isFile) {
            throw FileNotFoundException("Local audio file not found: $localPath")
        }
        val content = FileContent("audio/mp4", file)
        val meta = DriveFile().apply {
            name = fileName
            parents = listOf(fId)
        }
        val driveFile = service.files().create(meta, content).setFields("id").execute()
        driveFile.id
    }

    suspend fun downloadAudioFile(driveFileId: String, localPath: String): Boolean = withContext(Dispatchers.IO) {
        val service = driveService ?: return@withContext false
        val file = File(localPath)
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { output ->
            service.files().get(driveFileId).executeMediaAndDownloadTo(output)
        }
        file.exists() && file.length() > 0L
    }

    suspend fun deleteAudioFile(driveFileId: String): Boolean = withContext(Dispatchers.IO) {
        val service = driveService ?: return@withContext false
        try {
            service.files().delete(driveFileId).execute()
            true
        } catch (e: GoogleJsonResponseException) {
            if (e.statusCode == 404) {
                true
            } else {
                Log.e(TAG, "Failed to delete audio file from drive", e)
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete audio file from drive", e)
            false
        }
    }

    private suspend fun syncNoteToDrive(service: Drive, note: Note): Note {
        val fId = ensureFolder()

        val updatedAudio = note.audioRecords.map { audio ->
            val localPath = audio.localPath
            if (audio.driveFileId == null && !localPath.isNullOrBlank()) {
                val localFile = File(localPath)
                if (localFile.exists() && localFile.isFile && audio.fileName.isNotBlank()) {
                    try {
                        val driveId = uploadAudioFile(localPath, audio.fileName)
                        audio.copy(driveFileId = driveId)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to upload audio ${audio.fileName}", e)
                        audio
                    }
                } else {
                    audio
                }
            } else {
                audio
            }
        }
        val noteToSave = note.copy(audioRecords = updatedAudio)
        val json = gson.toJson(noteToSave)
        val content = ByteArrayContent("application/json", json.toByteArray(Charsets.UTF_8))

        val finalDriveId = if (note.driveFileId != null) {
            try {
                val meta = DriveFile().apply { name = "${note.id}.json" }
                service.files().update(note.driveFileId, meta, content).execute()
                note.driveFileId
            } catch (e: GoogleJsonResponseException) {
                if (e.statusCode == 404) {
                    val meta = DriveFile().apply {
                        name = "${note.id}.json"
                        parents = listOf(fId)
                    }
                    service.files().create(meta, content).setFields("id").execute().id
                } else {
                    throw e
                }
            }
        } else {
            val meta = DriveFile().apply {
                name = "${note.id}.json"
                parents = listOf(fId)
            }
            service.files().create(meta, content).setFields("id").execute().id
        }

        return noteToSave.copy(driveFileId = finalDriveId)
    }

    private fun writeLocalNote(noteFile: File, note: Note) {
        val rawJson = gson.toJson(note)
        val persisted = NoteCrypto.encryptIfLocked(rawJson, note.status == NoteStatus.LOCKED)
        noteFile.writeText(persisted, Charsets.UTF_8)
    }

    suspend fun saveNote(note: Note): Note = withContext(Dispatchers.IO) {
        val cleanNote = sanitizeNote(note)
        removeDeletedId(cleanNote.id)

        // 1. Her zaman yerel depolamaya (cihaza) kaydet (kilitli notlar şifreli)
        val noteFile = File(localNotesDir, "${cleanNote.id}.json")
        writeLocalNote(noteFile, cleanNote)

        // 2. Google hesabı varsa Drive'a yedekle
        val service = driveService
        if (service != null) {
            try {
                val finalNote = syncNoteToDrive(service, cleanNote)
                writeLocalNote(noteFile, finalNote)
                return@withContext finalNote
            } catch (e: Exception) {
                Log.e(TAG, "Google Drive sync error, note saved locally only", e)
            }
        }

        cleanNote
    }

    suspend fun loadNotes(): List<Note> = withContext(Dispatchers.IO) {
        val notesMap = mutableMapOf<String, Note>()
        val deletedIds = getDeletedIds()

        // 1. Önce yerel cihazdaki notları yükle (Çevrimdışı / Hızlı)
        localNotesDir.listFiles { f -> f.extension == "json" }?.forEach { file ->
            try {
                val decrypted = NoteCrypto.decryptIfNeeded(file.readText(Charsets.UTF_8))
                val raw = gson.fromJson(decrypted, Note::class.java)
                if (raw != null) {
                    val note = sanitizeNote(raw)
                    if (!deletedIds.contains(note.id)) {
                        notesMap[note.id] = note.copy(audioRecords = resolveAudioRecords(note.audioRecords))
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error reading local note ${file.name}", e)
            }
        }

        // 2. Google hesabı bağlıysa Drive'dan da çekip yerelle eşitle (sayfalamalı)
        val service = driveService
        if (service != null) {
            try {
                val fId = ensureFolder()
                val seenDriveIds = mutableSetOf<String>()
                var pageToken: String? = null
                do {
                    val result = service.files().list()
                        .setQ("'$fId' in parents and name contains '.json' and trashed=false")
                        .setSpaces("drive")
                        .setPageSize(100)
                        .setPageToken(pageToken)
                        .setFields("nextPageToken, files(id,name)")
                        .execute()

                    result.files?.forEach { file ->
                        try {
                            val text = service.files().get(file.id)
                                .executeMediaAsInputStream()
                                .bufferedReader(Charsets.UTF_8)
                                .use { it.readText() }
                            val raw = gson.fromJson(text, Note::class.java) ?: return@forEach
                            val driveNote = sanitizeNote(raw)
                            seenDriveIds.add(driveNote.id)

                            // Çevrimdışı silinen notu Drive'dan da temizle, geri getirme
                            if (deletedIds.contains(driveNote.id)) {
                                try {
                                    service.files().delete(file.id).execute()
                                    driveNote.audioRecords.forEach { audio ->
                                        audio.driveFileId?.let { deleteAudioFile(it) }
                                    }
                                    removeDeletedId(driveNote.id)
                                } catch (e: Exception) {
                                    Log.e(TAG, "Failed to purge tombstoned note ${driveNote.id}", e)
                                }
                                return@forEach
                            }

                            val localNote = notesMap[driveNote.id]
                            if (localNote == null || driveNote.updatedAt > localNote.updatedAt) {
                                val mergedNote = driveNote.copy(
                                    driveFileId = file.id,
                                    audioRecords = resolveAudioRecords(driveNote.audioRecords)
                                )
                                notesMap[mergedNote.id] = mergedNote
                                writeLocalNote(File(localNotesDir, "${mergedNote.id}.json"), mergedNote)
                            } else if (localNote.updatedAt > driveNote.updatedAt) {
                                // Yerel sürüm daha yeniyse Drive'a geri gönder
                                try {
                                    val synced = syncNoteToDrive(service, localNote.copy(driveFileId = file.id))
                                    notesMap[synced.id] = synced
                                    writeLocalNote(File(localNotesDir, "${synced.id}.json"), synced)
                                } catch (e: Exception) {
                                    Log.e(TAG, "Failed to push newer local note ${localNote.id}", e)
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error loading note ${file.name} from drive", e)
                        }
                    }
                    pageToken = result.nextPageToken
                } while (!pageToken.isNullOrBlank())

                // Drive'da henüz olmayan yerel notları arka planda yükle
                notesMap.values.filter { it.driveFileId == null && !seenDriveIds.contains(it.id) }
                    .forEach { localOnly ->
                        try {
                            val synced = syncNoteToDrive(service, localOnly)
                            notesMap[synced.id] = synced
                            writeLocalNote(File(localNotesDir, "${synced.id}.json"), synced)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to upload local-only note ${localOnly.id}", e)
                        }
                    }
            } catch (e: Exception) {
                Log.e(TAG, "Google Drive sync error on load, returning local notes", e)
            }
        }

        notesMap.values.sortedWith(
            compareByDescending<Note> { it.isPinned }.thenByDescending { it.updatedAt }
        )
    }

    suspend fun deleteNote(note: Note) = withContext(Dispatchers.IO) {
        val cleanNote = sanitizeNote(note)

        // Yerel JSON ve ses dosyalarını sil
        val file = File(localNotesDir, "${cleanNote.id}.json")
        if (file.exists()) file.delete()
        cleanNote.audioRecords.forEach { audio ->
            val localFile = when {
                !audio.localPath.isNullOrBlank() -> File(audio.localPath)
                audio.fileName.isNotBlank() -> File(context.filesDir, audio.fileName)
                else -> null
            }
            if (localFile != null && localFile.exists() && localFile.isFile) {
                localFile.delete()
            }
        }

        // Çevrimdışı silmeyi işaretle
        addDeletedId(cleanNote.id)

        // Drive'dan sil
        val service = driveService
        if (service != null) {
            var driveDeleted = cleanNote.driveFileId == null
            cleanNote.driveFileId?.let { id ->
                try {
                    service.files().delete(id).execute()
                    driveDeleted = true
                } catch (e: GoogleJsonResponseException) {
                    if (e.statusCode == 404) {
                        driveDeleted = true
                    } else {
                        Log.e(TAG, "Error deleting note from Drive", e)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error deleting note from Drive", e)
                }
            }
            cleanNote.audioRecords.forEach { audio ->
                audio.driveFileId?.let { deleteAudioFile(it) }
            }
            if (driveDeleted) {
                removeDeletedId(cleanNote.id)
            }
        }
    }
}
