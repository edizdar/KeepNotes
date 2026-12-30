package com.example.keepnotes.utils

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.example.keepnotes.R
import com.example.keepnotes.model.Note
import com.example.keepnotes.model.NoteStatus

object NoteMenuHelper {

    data class MenuCallbacks(
        val onShare: () -> Unit = {},
        val onExport: () -> Unit = {},
        val onArchive: () -> Unit = {},
        val onLock: () -> Unit = {},
        val onTrash: () -> Unit = {},
        val onTogglePin: () -> Unit = {},
        val onClearFormat: (() -> Unit)? = null,
        val onClearAll: () -> Unit = {},
        val onRestore: () -> Unit = {},
        val onDeletePermanent: () -> Unit = {},
        val onEditLabels: (() -> Unit)? = null,
        val onFindInNote: (() -> Unit)? = null,
        val onStartMultiSelect: (() -> Unit)? = null
    )

    fun show(context: Context, note: Note, callbacks: MenuCallbacks) {
        val items = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        when (note.status) {
            NoteStatus.TRASH -> {
                items += context.getString(R.string.menu_restore);          actions += callbacks.onRestore
                items += context.getString(R.string.menu_delete_permanent); actions += callbacks.onDeletePermanent
            }
            NoteStatus.ARCHIVED -> {
                items += context.getString(R.string.menu_share);            actions += callbacks.onShare
                items += context.getString(R.string.menu_export);           actions += callbacks.onExport
                items += context.getString(R.string.menu_unarchive);        actions += callbacks.onArchive
                items += context.getString(R.string.menu_move_to_locked);   actions += callbacks.onLock
                items += context.getString(R.string.menu_trash);            actions += callbacks.onTrash
                callbacks.onEditLabels?.let { action ->
                    items += context.getString(R.string.menu_labels)
                    actions += action
                }
            }
            NoteStatus.LOCKED -> {
                items += context.getString(R.string.menu_share);            actions += callbacks.onShare
                items += context.getString(R.string.menu_export);           actions += callbacks.onExport
                items += context.getString(R.string.menu_unlock);           actions += callbacks.onLock
                items += context.getString(R.string.menu_trash);            actions += callbacks.onTrash
                callbacks.onEditLabels?.let { action ->
                    items += context.getString(R.string.menu_labels)
                    actions += action
                }
            }
            else -> {
                items += context.getString(R.string.menu_share);            actions += callbacks.onShare
                items += context.getString(R.string.menu_export);           actions += callbacks.onExport
                items += context.getString(R.string.menu_archive);          actions += callbacks.onArchive
                items += context.getString(R.string.menu_move_to_locked);   actions += callbacks.onLock
                items += context.getString(R.string.menu_trash);            actions += callbacks.onTrash
                items += if (note.isPinned) context.getString(R.string.menu_unpin)
                         else context.getString(R.string.menu_pin)
                actions += callbacks.onTogglePin
                callbacks.onClearFormat?.let { action ->
                    items += context.getString(R.string.menu_clear_format)
                    actions += action
                }
                callbacks.onEditLabels?.let { action ->
                    items += context.getString(R.string.menu_labels)
                    actions += action
                }
                callbacks.onFindInNote?.let { action ->
                    items += context.getString(R.string.menu_find_in_note)
                    actions += action
                }
                callbacks.onStartMultiSelect?.let { action ->
                    items += context.getString(R.string.menu_multi_select)
                    actions += action
                }
            }
        }

        AlertDialog.Builder(context)
            .setItems(items.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }
}
