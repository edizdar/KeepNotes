package com.example.keepnotes.ui.main

import android.graphics.Color
import android.text.Html
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.keepnotes.R
import com.example.keepnotes.databinding.ItemNoteBinding
import com.example.keepnotes.model.Note
import com.example.keepnotes.utils.NoteColors
import com.example.keepnotes.utils.ThemeManager

class NoteAdapter(
    private val onClick: (Note) -> Unit,
    private val onLongClick: (Note) -> Unit
) : ListAdapter<Note, NoteAdapter.NoteViewHolder>(NoteDiff) {

    var showPreview: Boolean = false
    var selectedIds: Set<String> = emptySet()

    object NoteDiff : DiffUtil.ItemCallback<Note>() {
        override fun areItemsTheSame(a: Note, b: Note) = a.id == b.id
        override fun areContentsTheSame(a: Note, b: Note) = a == b
    }

    inner class NoteViewHolder(val binding: ItemNoteBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private fun dpToPx(context: android.content.Context, dp: Int): Int {
            return (dp * context.resources.displayMetrics.density).toInt()
        }

        fun bind(note: Note) {
            val context = binding.root.context
            val isDark = ThemeManager.isDarkTheme(context)
            val isSelected = selectedIds.contains(note.id)

            val displayTitle = when {
                note.title.isNotBlank() -> note.title
                note.isChecklist -> note.checklistItems.firstOrNull { it.text.isNotBlank() }?.text
                    ?: context.getString(R.string.checklist_mode)
                note.audioRecords.isNotEmpty() -> context.getString(R.string.voice_note_count, note.audioRecords.size)
                else -> ""
            }
            binding.tvTitle.text = displayTitle
            binding.tvTitle.setTextColor(NoteColors.resolveTextColor(isDark))
            binding.tvTitle.visibility = if (displayTitle.isNotEmpty()) View.VISIBLE else View.GONE

            if (showPreview) {
                val preview = if (note.isChecklist) {
                    note.checklistItems.take(3).joinToString("\n") {
                        (if (it.isChecked) "✓ " else "○ ") + it.text
                    }.trim()
                } else {
                    Html.fromHtml(note.content, Html.FROM_HTML_MODE_LEGACY).toString().trim()
                }
                binding.tvContent.text = preview
                binding.tvContent.maxLines = 2
                binding.tvContent.setTextColor(
                    if (isDark) Color.parseColor("#B0B3B8") else Color.parseColor("#616161")
                )
                binding.tvContent.visibility = if (preview.isNotEmpty()) View.VISIBLE else View.GONE
            } else {
                binding.tvContent.visibility = View.GONE
            }

            binding.cardNote.setCardBackgroundColor(NoteColors.resolveDisplayColor(note.color, isDark))
            binding.cardNote.alpha = if (isSelected) 0.72f else 1f
            binding.cardNote.cardElevation = if (isSelected) 8f else 2f

            binding.ivPin.visibility = if (note.isPinned) View.VISIBLE else View.GONE
            binding.ivChecklistIndicator.visibility = if (note.isChecklist) View.VISIBLE else View.GONE
            binding.ivAudioIndicator.visibility = if (note.audioRecords.isNotEmpty()) View.VISIBLE else View.GONE
            binding.ivReminderIndicator.visibility = if (note.reminderAt > 0L) View.VISIBLE else View.GONE

            // Labels
            binding.layoutLabels.removeAllViews()
            if (note.labels.isNotEmpty()) {
                note.labels.forEach { label ->
                    val tvLabel = android.widget.TextView(context).apply {
                        text = label
                        textSize = 9f
                        setTextColor(Color.parseColor("#424242"))
                        setPadding(
                            dpToPx(context, 6),
                            dpToPx(context, 2),
                            dpToPx(context, 6),
                            dpToPx(context, 2)
                        )
                        background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.bg_label_chip)
                        val params = android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, dpToPx(context, 4), 0)
                        }
                        layoutParams = params
                    }
                    binding.layoutLabels.addView(tvLabel)
                }
            }

            val hasMeta = note.isChecklist || note.audioRecords.isNotEmpty() || note.labels.isNotEmpty() || note.reminderAt > 0L
            binding.layoutMeta.visibility = if (hasMeta) View.VISIBLE else View.GONE

            binding.cardNote.setOnClickListener { onClick(note) }
            binding.cardNote.setOnLongClickListener { onLongClick(note); true }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val binding = ItemNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return NoteViewHolder(binding)
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        holder.bind(getItem(position))
    }
}
