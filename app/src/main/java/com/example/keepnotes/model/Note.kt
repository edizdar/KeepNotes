package com.example.keepnotes.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

enum class NoteStatus { NORMAL, ARCHIVED, TRASH, LOCKED }

@Parcelize
data class ChecklistItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String = "",
    val isChecked: Boolean = false
) : Parcelable

@Parcelize
data class AudioRecord(
    val id: String = java.util.UUID.randomUUID().toString(),
    val localPath: String? = null,
    val driveFileId: String? = null,
    val durationMs: Long = 0L,
    val fileName: String = ""
) : Parcelable

@Parcelize
data class Note(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String = "",
    val content: String = "",
    val color: String = "#FFFFFF",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val trashedAt: Long = 0L,
    val driveFileId: String? = null,
    val isPinned: Boolean = false,
    val status: NoteStatus = NoteStatus.NORMAL,
    val isChecklist: Boolean = false,
    val checklistItems: List<ChecklistItem> = emptyList(),
    val labels: List<String> = emptyList(),
    val audioRecords: List<AudioRecord> = emptyList(),
    val reminderAt: Long = 0L,
    val reminderRepeat: String = ""
) : Parcelable
