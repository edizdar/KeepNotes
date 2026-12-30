package com.example.keepnotes.utils

import android.content.Context
import android.text.Html
import com.example.keepnotes.R
import com.example.keepnotes.model.Note

object NoteTitleHelper {

    const val DEFAULT_MAX_TITLE_CHARS = 60

    fun plainTextFromHtml(html: String): String {
        if (html.isBlank()) return ""
        return Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY)
            .toString()
            .replace("\uFFFC", "")
            .replace("\u00A0", " ")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
    }

    fun isContentEffectivelyEmpty(html: String): Boolean {
        if (html.contains("<img", ignoreCase = true)) return false
        return plainTextFromHtml(html).isBlank()
    }

    fun isNoteEffectivelyEmpty(note: Note): Boolean {
        return note.title.isBlank() &&
            isContentEffectivelyEmpty(note.content) &&
            note.checklistItems.all { it.text.isBlank() } &&
            note.audioRecords.isEmpty()
    }

    fun extractFirstSentenceTitle(text: String, maxChars: Int = DEFAULT_MAX_TITLE_CHARS): String {
        val firstLine = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return ""

        val normalized = firstLine.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return ""

        val sentenceEndIndex = normalized.indexOfFirst { it == '.' || it == '!' || it == '?' || it == '…' }
        val firstSentence = if (sentenceEndIndex >= 0) {
            normalized.substring(0, sentenceEndIndex + 1).trim()
        } else {
            normalized
        }

        if (firstSentence.length <= maxChars) return firstSentence
        return firstSentence.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "…"
    }

    fun resolveDisplayTitle(context: Context, note: Note): String {
        if (note.title.isNotBlank()) return note.title.trim()

        if (note.isChecklist) {
            val firstItem = note.checklistItems.firstOrNull { it.text.isNotBlank() }?.text
            if (!firstItem.isNullOrBlank()) {
                val extracted = extractFirstSentenceTitle(firstItem, DEFAULT_MAX_TITLE_CHARS)
                if (extracted.isNotEmpty()) return extracted
            }
            return context.getString(R.string.checklist_mode)
        }

        val plain = plainTextFromHtml(note.content)
        val extracted = extractFirstSentenceTitle(plain, DEFAULT_MAX_TITLE_CHARS)
        if (extracted.isNotEmpty()) return extracted

        if (note.content.contains("<img", ignoreCase = true)) {
            return context.getString(R.string.image_note_fallback)
        }
        if (note.audioRecords.isNotEmpty()) {
            return context.getString(R.string.voice_note_count, note.audioRecords.size)
        }
        return context.getString(R.string.untitled_note)
    }
}
