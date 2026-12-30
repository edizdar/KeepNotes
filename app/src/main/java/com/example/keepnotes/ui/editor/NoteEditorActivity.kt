package com.example.keepnotes.ui.editor

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.text.Html
import android.text.TextUtils
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.lifecycleScope
import com.example.keepnotes.R
import com.example.keepnotes.databinding.ActivityNoteEditorBinding
import com.example.keepnotes.databinding.ItemChecklistBinding
import com.example.keepnotes.databinding.ItemAudioBinding
import com.example.keepnotes.model.Note
import com.example.keepnotes.model.NoteStatus
import com.example.keepnotes.model.ChecklistItem
import com.example.keepnotes.model.AudioRecord
import com.example.keepnotes.ui.drawing.DrawingActivity
import com.example.keepnotes.ui.main.MainActivity
import com.example.keepnotes.drive.DriveManager
import com.example.keepnotes.utils.LocaleManager
import com.example.keepnotes.utils.LockManager
import com.example.keepnotes.utils.NoteColors
import com.example.keepnotes.utils.NoteExporter
import com.example.keepnotes.utils.NoteMenuHelper
import com.example.keepnotes.utils.NoteTitleHelper
import com.example.keepnotes.utils.ReminderScheduler
import com.example.keepnotes.utils.ThemeManager
import com.google.android.gms.auth.api.signin.GoogleSignIn
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.Date
import java.util.Locale

class NoteEditorActivity : AppCompatActivity() {

    companion object {
        const val RESULT_NOTE = "result_note"
        const val RESULT_CHANGED = "result_changed"
    }

    private lateinit var binding: ActivityNoteEditorBinding
    private lateinit var originalNote: Note
    private var currentNote: Note = Note()
    private var currentColor: String = "#FFFFFF"
    private var isBold = false
    private var isItalic = false
    private var isUnderline = false

    // New fields
    private var driveManager: DriveManager? = null
    private var isChecklist = false
    private var checklistItems = mutableListOf<ChecklistItem>()
    private var audioRecords = mutableListOf<AudioRecord>()
    private var labels = mutableListOf<String>()
    private var reminderAt: Long = 0L
    private var reminderRepeat: String = ReminderScheduler.REPEAT_NONE

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) insertImageFromUri(uri)
    }

    private val drawingLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val path = result.data?.getStringExtra(DrawingActivity.RESULT_IMAGE_PATH)
            if (!path.isNullOrBlank()) {
                val file = File(path)
                if (file.exists()) {
                    val inserted = insertImageFromUri(Uri.fromFile(file))
                    if (inserted) {
                        try { file.delete() } catch (_: Exception) {}
                    }
                }
            }
        }
    }

    private val dictateLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                if (isChecklist) {
                    checklistItems.add(ChecklistItem(text = spoken))
                    checklistAdapter.notifyItemInserted(checklistItems.lastIndex)
                } else {
                    val currentHtml = binding.editor.html.orEmpty()
                    val encoded = TextUtils.htmlEncode(spoken)
                    binding.editor.html = if (currentHtml.isBlank()) encoded else "$currentHtml<br>$encoded"
                }
                scheduleSave()
            }
        }
    }

    private lateinit var checklistAdapter: ChecklistAdapter
    private lateinit var audioAdapter: AudioAdapter

    // Recording fields
    private var mediaRecorder: android.media.MediaRecorder? = null
    private var audioFile: File? = null
    private var recordStartTime: Long = 0L
    private val recordHandler = Handler(Looper.getMainLooper())
    private var recordRunnable: Runnable? = null
    private var recordingDialog: AlertDialog? = null

    // Playback fields
    private var mediaPlayer: android.media.MediaPlayer? = null
    private var activeAudioId: String? = null
    private var playSeekBarUpdateRunnable: Runnable? = null
    private val playSeekBarUpdateHandler = Handler(Looper.getMainLooper())

    private val requestAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            showRecordingDialog()
        } else {
            Toast.makeText(this, R.string.audio_permission_required, Toast.LENGTH_SHORT).show()
        }
    }

    // Anlık kayıt için
    private val autoSaveHandler = Handler(Looper.getMainLooper())
    private val autoSaveRunnable = Runnable { saveToResult() }
    private var hasChanges = false
    private var isInitialLoad = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNoteEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        currentNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(MainActivity.EXTRA_NOTE, Note::class.java) ?: Note()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(MainActivity.EXTRA_NOTE) ?: Note()
        }
        originalNote = currentNote
        currentColor = currentNote.color
        isChecklist = currentNote.isChecklist
        checklistItems = currentNote.checklistItems.toMutableList()
        audioRecords = currentNote.audioRecords.toMutableList()
        labels = currentNote.labels.toMutableList()
        reminderAt = currentNote.reminderAt
        reminderRepeat = currentNote.reminderRepeat

        val startMode = intent.getStringExtra(MainActivity.EXTRA_START_MODE)
        if (startMode == MainActivity.START_MODE_CHECKLIST && !isChecklist) {
            isChecklist = true
            if (checklistItems.isEmpty()) checklistItems.add(ChecklistItem())
        }

        val savedEmail = getSharedPreferences("keepnotes_user", Context.MODE_PRIVATE)
            .getString("google_email", null)
        val account = GoogleSignIn.getLastSignedInAccount(this)
        val email = account?.email ?: savedEmail
        if (!email.isNullOrBlank()) {
            driveManager = DriveManager(this).apply { initialize(account, email) }
        }

        setupEditor()
        setupToolbar()
        setupFormattingBar()
        setupChecklistRecyclerView()
        setupAudioRecyclerView()
        loadNote()
        updateBackground()
        updateReminderChip()
        isInitialLoad = false

        if (intent.getStringExtra(MainActivity.EXTRA_START_MODE) == MainActivity.START_MODE_VOICE) {
            binding.root.post { checkAudioPermissionAndRecord() }
        }
    }

    private inner class EditorImageBridge {
        @JavascriptInterface
        fun onImageClicked(currentWidthPercent: Int, currentAlign: String) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val safePct = currentWidthPercent.coerceIn(15, 100)
                val safeAlign = when (currentAlign) {
                    "center", "right" -> currentAlign
                    else -> "left"
                }
                showImageResizeDialog(safePct, safeAlign)
            }
        }
    }

    private fun setupEditor() {
        val isDark = ThemeManager.isDarkTheme(this)
        binding.editor.apply {
            setBackgroundColor(Color.TRANSPARENT)
            setEditorHeight(400)
            setEditorFontSize(16)
            setEditorFontColor(NoteColors.resolveTextColor(isDark))
            setEditorBackgroundColor(Color.TRANSPARENT)
            setPlaceholder(getString(R.string.note_hint))
            setPadding(12, 12, 12, 12)
            setInputEnabled(true)
            addJavascriptInterface(EditorImageBridge(), "KeepNotesImg")
            setOnInitialLoadListener { isReady ->
                if (isReady) {
                    injectImageResizeSupport()
                }
            }
            // Her değişiklikte anlık kayıt tetikle
            setOnTextChangeListener {
                scheduleSave()
            }
        }
        binding.etFindQuery.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString().orEmpty()
                if (q.isNotBlank()) binding.editor.findAllAsync(q) else binding.editor.clearMatches()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        binding.btnFindNext.setOnClickListener { binding.editor.findNext(true) }
        binding.btnFindClose.setOnClickListener {
            binding.etFindQuery.setText("")
            binding.editor.clearMatches()
            binding.findBar.visibility = View.GONE
        }
        binding.tvReminderChip.setOnClickListener { showReminderPicker() }
        // Başlık değişince de kaydet
        binding.etTitle.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { scheduleSave() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
    }

    // Kullanıcı yazmayı bıraktıktan 1 saniye sonra sonucu güncelle
    private fun scheduleSave() {
        if (isInitialLoad) return
        hasChanges = true
        autoSaveHandler.removeCallbacks(autoSaveRunnable)
        autoSaveHandler.postDelayed(autoSaveRunnable, 1000)
    }

    private fun hasActualChanges(): Boolean {
        val current = buildCurrentNote()
        val contentChanged = if (current.isChecklist || originalNote.isChecklist) {
            false
        } else {
            current.content.trim() != originalNote.content.trim()
        }
        return current.title != originalNote.title ||
            contentChanged ||
            current.color != originalNote.color ||
            current.isChecklist != originalNote.isChecklist ||
            current.checklistItems != originalNote.checklistItems ||
            current.audioRecords != originalNote.audioRecords ||
            current.labels != originalNote.labels ||
            current.isPinned != originalNote.isPinned ||
            current.status != originalNote.status ||
            current.reminderAt != originalNote.reminderAt ||
            current.reminderRepeat != originalNote.reminderRepeat
    }

    private fun injectImageResizeSupport() {
        val js = """
            (function() {
                if (!document.getElementById('kn-img-style')) {
                    var style = document.createElement('style');
                    style.id = 'kn-img-style';
                    style.innerHTML = '#editor img { max-width: 100%; height: auto; border-radius: 8px; display: block; margin: 8px 0; cursor: pointer; } ' +
                        '#editor img.kn-img-selected { outline: 3px solid #FBBC04; outline-offset: 2px; }';
                    document.head.appendChild(style);
                }
                if (!window.__knImgBound) {
                    window.__knImgBound = true;
                    document.addEventListener('click', function(e) {
                        var t = e.target;
                        if (t && t.tagName === 'IMG') {
                            var imgs = document.querySelectorAll('#editor img.kn-img-selected');
                            for (var i = 0; i < imgs.length; i++) imgs[i].classList.remove('kn-img-selected');
                            t.classList.add('kn-img-selected');
                            window.__knSelectedImg = t;
                            var pct = 100;
                            var w = t.style.width || '';
                            if (w.indexOf('%') !== -1) {
                                var parsed = parseInt(w, 10);
                                if (!isNaN(parsed) && parsed >= 15 && parsed <= 100) pct = parsed;
                            }
                            var align = 'left';
                            if (t.style.marginLeft === 'auto' && t.style.marginRight === 'auto') align = 'center';
                            else if (t.style.marginLeft === 'auto') align = 'right';
                            if (window.KeepNotesImg && window.KeepNotesImg.onImageClicked) {
                                window.KeepNotesImg.onImageClicked(pct, align);
                            }
                        } else {
                            var prev = document.querySelectorAll('#editor img.kn-img-selected');
                            for (var j = 0; j < prev.length; j++) prev[j].classList.remove('kn-img-selected');
                            window.__knSelectedImg = null;
                        }
                    }, true);
                }
            })();
        """.trimIndent()
        binding.editor.evaluateJavascript(js, null)
    }

    private fun normalizeInsertedImages() {
        val js = """
            (function() {
                var imgs = document.querySelectorAll('#editor img');
                var changed = false;
                for (var i = 0; i < imgs.length; i++) {
                    var img = imgs[i];
                    if (!img.style.width) {
                        img.style.width = '100%';
                        img.style.maxWidth = '100%';
                        img.style.height = 'auto';
                        img.style.display = 'block';
                        img.style.borderRadius = '8px';
                        img.style.margin = '8px 0';
                        changed = true;
                    }
                }
                if (changed && window.RE && window.RE.callback) {
                    window.RE.callback();
                }
            })();
        """.trimIndent()
        injectImageResizeSupport()
        binding.editor.evaluateJavascript(js, null)
    }

    private fun applySelectedImageStyle(widthPercent: Int, align: String) {
        val marginLeft: String
        val marginRight: String
        when (align) {
            "center" -> { marginLeft = "auto"; marginRight = "auto" }
            "right" -> { marginLeft = "auto"; marginRight = "0" }
            else -> { marginLeft = "0"; marginRight = "auto" }
        }
        val js = """
            (function() {
                var img = window.__knSelectedImg;
                if (img) {
                    img.classList.remove('kn-img-selected');
                    img.style.width = '${widthPercent}%';
                    img.style.maxWidth = '100%';
                    img.style.height = 'auto';
                    img.style.display = 'block';
                    img.style.borderRadius = '8px';
                    img.style.marginTop = '8px';
                    img.style.marginBottom = '8px';
                    img.style.marginLeft = '$marginLeft';
                    img.style.marginRight = '$marginRight';
                    window.__knSelectedImg = null;
                    if (window.RE && window.RE.callback) window.RE.callback();
                }
            })();
        """.trimIndent()
        binding.editor.evaluateJavascript(js, null)
        scheduleSave()
    }

    private fun removeSelectedImage() {
        val js = """
            (function() {
                var img = window.__knSelectedImg;
                if (img && img.parentNode) {
                    img.parentNode.removeChild(img);
                    window.__knSelectedImg = null;
                    if (window.RE && window.RE.callback) window.RE.callback();
                }
            })();
        """.trimIndent()
        binding.editor.evaluateJavascript(js, null)
        scheduleSave()
    }

    private fun clearSelectedImageHighlight() {
        val js = """
            (function() {
                var imgs = document.querySelectorAll('#editor img.kn-img-selected');
                for (var i = 0; i < imgs.length; i++) imgs[i].classList.remove('kn-img-selected');
                window.__knSelectedImg = null;
            })();
        """.trimIndent()
        binding.editor.evaluateJavascript(js, null)
    }

    private fun showImageResizeDialog(initialPercent: Int, initialAlign: String) {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (12 * density).toInt()
        var currentPercent = initialPercent.coerceIn(15, 100)
        var selectedAlign = initialAlign

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV / 2)
        }

        val tvSize = TextView(this).apply {
            text = getString(R.string.image_size_label, currentPercent)
            textSize = 15f
            setPadding(0, 0, 0, (8 * density).toInt())
        }
        container.addView(tvSize)

        val seekBar = SeekBar(this).apply {
            max = 85
            progress = (currentPercent - 15).coerceIn(0, 85)
        }
        container.addView(seekBar)

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (8 * density).toInt(), 0, (12 * density).toInt())
        }
        val presets = listOf(25, 50, 75, 100)
        presets.forEach { pct ->
            val btn = Button(this).apply {
                text = "$pct%"
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                setPadding(4, 4, 4, 4)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = if (pct != 100) (4 * density).toInt() else 0
                }
                setOnClickListener {
                    currentPercent = pct
                    seekBar.progress = (pct - 15).coerceIn(0, 85)
                    tvSize.text = getString(R.string.image_size_label, currentPercent)
                }
            }
            presetRow.addView(btn)
        }
        container.addView(presetRow)

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                currentPercent = (progress + 15).coerceIn(15, 100)
                tvSize.text = getString(R.string.image_size_label, currentPercent)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val alignRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val alignOptions = listOf(
            "left" to getString(R.string.image_align_left),
            "center" to getString(R.string.image_align_center),
            "right" to getString(R.string.image_align_right)
        )
        val alignButtons = mutableMapOf<String, Button>()
        fun refreshAlignButtons() {
            val activeColor = androidx.core.content.ContextCompat.getColor(this, R.color.fab_color)
            val inactiveColor = androidx.core.content.ContextCompat.getColor(this, R.color.divider_color)
            alignButtons.forEach { (key, btn) ->
                btn.alpha = if (key == selectedAlign) 1f else 0.65f
                btn.setBackgroundColor(if (key == selectedAlign) activeColor else inactiveColor)
            }
        }
        alignOptions.forEachIndexed { idx, (key, label) ->
            val btn = Button(this).apply {
                text = label
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                setTextColor(Color.parseColor("#212121"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = if (idx < alignOptions.lastIndex) (6 * density).toInt() else 0
                }
                setOnClickListener {
                    selectedAlign = key
                    refreshAlignButtons()
                }
            }
            alignButtons[key] = btn
            alignRow.addView(btn)
        }
        refreshAlignButtons()
        container.addView(alignRow)

        AlertDialog.Builder(this)
            .setTitle(R.string.image_resize_title)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                applySelectedImageStyle(currentPercent, selectedAlign)
            }
            .setNeutralButton(R.string.image_delete) { _, _ ->
                removeSelectedImage()
            }
            .setNegativeButton(R.string.cancel) { _, _ ->
                clearSelectedImageHighlight()
            }
            .setOnDismissListener {
                clearSelectedImageHighlight()
            }
            .show()
    }

    // Sonucu MainActivity'e hazırla (Activity kapanmadan)
    private fun saveToResult() {
        if (!hasChanges || !hasActualChanges()) return
        val note = buildCurrentNote()
        if (NoteTitleHelper.isNoteEffectivelyEmpty(note)) return
        val resultIntent = Intent().apply {
            putExtra(RESULT_NOTE, note)
            putExtra(RESULT_CHANGED, true)
        }
        setResult(RESULT_OK, resultIntent)
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { saveAndExit() }
        binding.btnColorPicker.setOnClickListener { showColorPicker() }
        binding.btnMore.setOnClickListener { showMoreOptions() }
        binding.btnChecklistToggle.setOnClickListener { toggleChecklistMode() }
        binding.btnRecordAudio.setOnClickListener { checkAudioPermissionAndRecord() }
        binding.btnReminder.setOnClickListener { showReminderPicker() }
        binding.btnInsertImage.setOnClickListener {
            if (isChecklist) toggleChecklistMode()
            pickImageLauncher.launch("image/*")
        }
        binding.btnDraw.setOnClickListener {
            if (isChecklist) toggleChecklistMode()
            drawingLauncher.launch(Intent(this, DrawingActivity::class.java))
        }
        binding.btnDictate.setOnClickListener { startVoiceDictation() }
        onBackPressedDispatcher.addCallback(this,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { saveAndExit() }
            })
    }

    private fun insertImageFromUri(uri: Uri): Boolean {
        return try {
            val imageBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: run {
                    Toast.makeText(this, R.string.image_error, Toast.LENGTH_SHORT).show()
                    return false
                }
            val rawBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                ?: run {
                    Toast.makeText(this, R.string.image_error, Toast.LENGTH_SHORT).show()
                    return false
                }

            val rotationDegrees = try {
                val exif = ExifInterface(ByteArrayInputStream(imageBytes))
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }

            val oriented = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            } else rawBitmap

            val maxWidth = 800
            val scaled = if (oriented.width > maxWidth) {
                val ratio = maxWidth.toFloat() / oriented.width.toFloat()
                Bitmap.createScaledBitmap(
                    oriented,
                    maxWidth,
                    (oriented.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else oriented

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
            val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (scaled !== oriented) scaled.recycle()
            if (oriented !== rawBitmap) oriented.recycle()
            rawBitmap.recycle()

            binding.editor.insertImage(dataUri, "image")
            binding.editor.postDelayed({ normalizeInsertedImages() }, 150)
            Toast.makeText(this, R.string.image_resize_hint, Toast.LENGTH_SHORT).show()
            scheduleSave()
            true
        } catch (_: Exception) {
            Toast.makeText(this, R.string.image_error, Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun startVoiceDictation() {
        val langTag = if (LocaleManager.getLanguage(this) == LocaleManager.LANG_EN) "en-US" else "tr-TR"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.dictate_prompt))
        }
        try {
            dictateLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.dictate_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showReminderPicker() {
        val cal = Calendar.getInstance()
        if (reminderAt > System.currentTimeMillis()) {
            cal.timeInMillis = reminderAt
        }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month)
                cal.set(Calendar.DAY_OF_MONTH, day)
                TimePickerDialog(
                    this,
                    { _, hour, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hour)
                        cal.set(Calendar.MINUTE, minute)
                        cal.set(Calendar.SECOND, 0)
                        cal.set(Calendar.MILLISECOND, 0)
                        val repeats = arrayOf(
                            getString(R.string.reminder_repeat_none),
                            getString(R.string.reminder_repeat_daily),
                            getString(R.string.reminder_repeat_weekly),
                            getString(R.string.reminder_clear)
                        )
                        AlertDialog.Builder(this)
                            .setTitle(R.string.reminder_repeat_title)
                            .setItems(repeats) { _, which ->
                                when (which) {
                                    0 -> {
                                        reminderAt = cal.timeInMillis
                                        reminderRepeat = ReminderScheduler.REPEAT_NONE
                                    }
                                    1 -> {
                                        reminderAt = cal.timeInMillis
                                        reminderRepeat = ReminderScheduler.REPEAT_DAILY
                                    }
                                    2 -> {
                                        reminderAt = cal.timeInMillis
                                        reminderRepeat = ReminderScheduler.REPEAT_WEEKLY
                                    }
                                    3 -> {
                                        reminderAt = 0L
                                        reminderRepeat = ReminderScheduler.REPEAT_NONE
                                    }
                                }
                                updateReminderChip()
                                scheduleSave()
                            }
                            .show()
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    true
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun updateReminderChip() {
        if (reminderAt <= 0L) {
            binding.tvReminderChip.visibility = View.GONE
            return
        }
        val tag = if (LocaleManager.getLanguage(this) == LocaleManager.LANG_EN) "en" else "tr"
        val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag(tag))
        val repeatLabel = when (reminderRepeat) {
            ReminderScheduler.REPEAT_DAILY -> " · " + getString(R.string.reminder_repeat_daily)
            ReminderScheduler.REPEAT_WEEKLY -> " · " + getString(R.string.reminder_repeat_weekly)
            else -> ""
        }
        binding.tvReminderChip.text = getString(R.string.reminder_chip_format, fmt.format(Date(reminderAt)) + repeatLabel)
        binding.tvReminderChip.visibility = View.VISIBLE
    }

    private fun setupFormattingBar() {
        binding.btnBold.setOnClickListener {
            isBold = !isBold; binding.editor.setBold()
            updateToggleState(binding.btnBold, isBold)
            scheduleSave()
        }
        binding.btnItalic.setOnClickListener {
            isItalic = !isItalic; binding.editor.setItalic()
            updateToggleState(binding.btnItalic, isItalic)
            scheduleSave()
        }
        binding.btnUnderline.setOnClickListener {
            isUnderline = !isUnderline; binding.editor.setUnderline()
            updateToggleState(binding.btnUnderline, isUnderline)
            scheduleSave()
        }
        binding.btnStrike.setOnClickListener { binding.editor.setStrikeThrough(); scheduleSave() }
        binding.btnFontSmall.setOnClickListener { binding.editor.setEditorFontSize(12); scheduleSave() }
        binding.btnFontMedium.setOnClickListener { binding.editor.setEditorFontSize(16); scheduleSave() }
        binding.btnFontLarge.setOnClickListener { binding.editor.setEditorFontSize(22); scheduleSave() }
        binding.btnFontXLarge.setOnClickListener { binding.editor.setEditorFontSize(28); scheduleSave() }
        binding.btnFontSans.setOnClickListener {
            binding.editor.evaluateJavascript("document.execCommand('fontName', false, 'sans-serif');", null)
            scheduleSave()
        }
        binding.btnFontSerif.setOnClickListener {
            binding.editor.evaluateJavascript("document.execCommand('fontName', false, 'serif');", null)
            scheduleSave()
        }
        binding.btnFontMono.setOnClickListener {
            binding.editor.evaluateJavascript("document.execCommand('fontName', false, 'monospace');", null)
            scheduleSave()
        }
        binding.btnBulletList.setOnClickListener { binding.editor.setBullets(); scheduleSave() }
        binding.btnNumberList.setOnClickListener { binding.editor.setNumbers(); scheduleSave() }
        binding.btnIndent.setOnClickListener { binding.editor.setIndent(); scheduleSave() }
        binding.btnOutdent.setOnClickListener { binding.editor.setOutdent(); scheduleSave() }
        binding.btnAlignLeft.setOnClickListener { binding.editor.setAlignLeft(); scheduleSave() }
        binding.btnAlignCenter.setOnClickListener { binding.editor.setAlignCenter(); scheduleSave() }
        binding.btnAlignRight.setOnClickListener { binding.editor.setAlignRight(); scheduleSave() }
        binding.btnColorRed.setOnClickListener { binding.editor.setTextColor(Color.parseColor("#F28B82")); scheduleSave() }
        binding.btnColorBlue.setOnClickListener { binding.editor.setTextColor(Color.parseColor("#4285F4")); scheduleSave() }
        binding.btnColorGreen.setOnClickListener { binding.editor.setTextColor(Color.parseColor("#34A853")); scheduleSave() }
        binding.btnColorOrange.setOnClickListener { binding.editor.setTextColor(Color.parseColor("#FBBC04")); scheduleSave() }
        binding.btnColorBlack.setOnClickListener { binding.editor.setTextColor(Color.parseColor("#212121")); scheduleSave() }
        binding.btnHighlightYellow.setOnClickListener { binding.editor.setTextBackgroundColor(Color.parseColor("#FFF475")); scheduleSave() }
        binding.btnHighlightGreen.setOnClickListener { binding.editor.setTextBackgroundColor(Color.parseColor("#CCFF90")); scheduleSave() }
        binding.btnHighlightNone.setOnClickListener { binding.editor.setTextBackgroundColor(Color.TRANSPARENT); scheduleSave() }
        binding.btnUndo.setOnClickListener { binding.editor.undo(); scheduleSave() }
        binding.btnRedo.setOnClickListener { binding.editor.redo(); scheduleSave() }
    }

    private fun updateToggleState(button: android.widget.ImageButton, active: Boolean) {
        button.setBackgroundResource(
            if (active) R.drawable.bg_format_btn_active else android.R.color.transparent
        )
    }

    private fun loadNote() {
        binding.etTitle.setText(currentNote.title)
        if (isChecklist) {
            binding.editor.visibility = View.GONE
            binding.layoutFormatting.visibility = View.GONE
            binding.rvChecklist.visibility = View.VISIBLE
        } else {
            binding.editor.visibility = View.VISIBLE
            binding.layoutFormatting.visibility = View.VISIBLE
            binding.rvChecklist.visibility = View.GONE
            if (currentNote.content.isNotEmpty()) {
                binding.editor.html = currentNote.content
            }
            binding.editor.postDelayed({ injectImageResizeSupport() }, 200)
        }
        updateChecklistToggleUI()
        updateAudioListVisibility()
        checklistAdapter.notifyDataSetChanged()
        audioAdapter.notifyDataSetChanged()
    }

    private fun showColorPicker() {
        val colors = NoteColors.colors
        val colorViews = Array(colors.size) { i ->
            android.widget.ImageView(this).apply {
                val size = resources.getDimensionPixelSize(R.dimen.color_circle_size)
                layoutParams = android.widget.GridLayout.LayoutParams().apply {
                    width = size; height = size; setMargins(8, 8, 8, 8)
                }
                background = createColorDrawable(colors[i])
                setOnClickListener {
                    currentColor = colors[i]
                    updateBackground()
                    hasChanges = true
                    saveToResult()
                }
            }
        }
        val grid = android.widget.GridLayout(this).apply {
            columnCount = 4; colorViews.forEach { addView(it) }
        }
        AlertDialog.Builder(this).setTitle(R.string.pick_color).setView(grid)
            .setPositiveButton(R.string.ok, null).show()
    }

    private fun createColorDrawable(hexColor: String): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(Color.parseColor(hexColor))
            setStroke(2, Color.parseColor("#CCCCCC"))
        }
    }

    private fun updateBackground() {
        val isDark = ThemeManager.isDarkTheme(this)
        val displayBg = NoteColors.resolveDisplayColor(currentColor, isDark)
        val displayText = NoteColors.resolveTextColor(isDark)
        binding.root.setBackgroundColor(displayBg)
        binding.etTitle.setTextColor(displayText)
        binding.editor.setEditorFontColor(displayText)
        // bg_color_btn.xml açık gri (#E0E0E0) olduğundan ikon daima koyu renk tutulur
        binding.btnColorPicker.setColorFilter(Color.parseColor("#212121"))
    }

    private fun showMoreOptions() {
        val note = buildCurrentNote()
        NoteMenuHelper.show(this, note, NoteMenuHelper.MenuCallbacks(
            onShare = {
                val uri = NoteExporter.exportHtml(this, note)
                NoteExporter.shareFile(this, uri, "text/html", note.title)
            },
            onExport = { showExportDialog(note) },
            onArchive = {
                val nextStatus = if (note.status == NoteStatus.ARCHIVED) NoteStatus.NORMAL else NoteStatus.ARCHIVED
                setResult(RESULT_OK, Intent().apply {
                    putExtra(RESULT_NOTE, note.copy(status = nextStatus))
                    putExtra(RESULT_CHANGED, true)
                }); finish()
            },
            onLock = {
                val nextStatus = if (note.status == NoteStatus.LOCKED) NoteStatus.NORMAL else NoteStatus.LOCKED
                if (nextStatus == NoteStatus.LOCKED && !LockManager.hasPin(this)) {
                    LockManager.showSetupPinDialog(this) {
                        setResult(RESULT_OK, Intent().apply {
                            putExtra(RESULT_NOTE, note.copy(status = NoteStatus.LOCKED))
                            putExtra(RESULT_CHANGED, true)
                        }); finish()
                    }
                } else {
                    setResult(RESULT_OK, Intent().apply {
                        putExtra(RESULT_NOTE, note.copy(status = nextStatus))
                        putExtra(RESULT_CHANGED, true)
                    }); finish()
                }
            },
            onTrash = {
                setResult(RESULT_OK, Intent().apply {
                    putExtra(RESULT_NOTE, note.copy(
                        status = NoteStatus.TRASH,
                        trashedAt = System.currentTimeMillis()
                    ))
                    putExtra(RESULT_CHANGED, true)
                }); finish()
            },
            onTogglePin = {
                currentNote = currentNote.copy(isPinned = !currentNote.isPinned)
                hasChanges = true
                saveToResult()
                Toast.makeText(this,
                    if (currentNote.isPinned) getString(R.string.pinned_msg) else getString(R.string.unpinned_msg),
                    Toast.LENGTH_SHORT).show()
            },
            onClearFormat = if (isChecklist) null else {
                {
                    binding.editor.removeFormat()
                    isBold = false; isItalic = false; isUnderline = false
                    updateToggleState(binding.btnBold, false)
                    updateToggleState(binding.btnItalic, false)
                    updateToggleState(binding.btnUnderline, false)
                    scheduleSave()
                }
            },
            onClearAll = { },
            onEditLabels = { showLabelsDialog() },
            onFindInNote = if (isChecklist) null else {
                {
                    binding.findBar.visibility = View.VISIBLE
                    binding.etFindQuery.requestFocus()
                }
            }
        ))
    }

    private fun showExportDialog(note: Note) {
        val formats = arrayOf("HTML", "TXT", "PDF", "DOCX")
        AlertDialog.Builder(this).setTitle(getString(R.string.format_pick)).setItems(formats) { _, which ->
            val (uri, mime, ext) = when (which) {
                0 -> Triple(NoteExporter.exportHtml(this, note), "text/html", "html")
                1 -> Triple(NoteExporter.exportTxt(this, note), "text/plain", "txt")
                2 -> Triple(NoteExporter.exportPdf(this, note), "application/pdf", "pdf")
                else -> Triple(NoteExporter.exportDocx(this, note),
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx")
            }
            AlertDialog.Builder(this).setItems(arrayOf(getString(R.string.share_label), getString(R.string.download_label))) { _, a ->
                if (a == 0) NoteExporter.shareFile(this, uri, mime, note.title)
                else {
                    val ok = NoteExporter.saveToDownloads(this, uri, "${note.title.ifBlank { "not" }}.$ext")
                    Toast.makeText(this, if (ok) getString(R.string.downloaded) else getString(R.string.error), Toast.LENGTH_SHORT).show()
                }
            }.show()
        }.show()
    }

    private fun buildCurrentNote(): Note {
        val cleanedContent = if (isChecklist) {
            ""
        } else {
            (binding.editor.html ?: "")
                .replace(" class=\"kn-img-selected\"", "")
                .replace("kn-img-selected", "")
        }
        return currentNote.copy(
            title = binding.etTitle.text.toString().trim(),
            content = cleanedContent,
            color = currentColor,
            isChecklist = isChecklist,
            checklistItems = if (isChecklist) checklistItems.toList() else emptyList(),
            audioRecords = audioRecords.toList(),
            labels = labels.toList(),
            reminderAt = reminderAt,
            reminderRepeat = reminderRepeat,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun saveAndExit() {
        autoSaveHandler.removeCallbacks(autoSaveRunnable)
        doSaveAndExit()
    }

    private fun doSaveAndExit() {
        val note = buildCurrentNote()
        if (hasActualChanges() && !NoteTitleHelper.isNoteEffectivelyEmpty(note)) {
            val resultIntent = Intent().apply {
                putExtra(RESULT_NOTE, note)
                putExtra(RESULT_CHANGED, true)
            }
            setResult(RESULT_OK, resultIntent)
        } else {
            setResult(RESULT_CANCELED)
        }
        finish()
    }

    // --- Checklist Mode implementation ---
    private fun setupChecklistRecyclerView() {
        checklistAdapter = ChecklistAdapter(checklistItems) {
            scheduleSave()
        }
        binding.rvChecklist.layoutManager = LinearLayoutManager(this)
        binding.rvChecklist.adapter = checklistAdapter

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                Collections.swap(checklistItems, from, to)
                checklistAdapter.notifyItemMoved(from, to)
                scheduleSave()
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })
        touchHelper.attachToRecyclerView(binding.rvChecklist)
    }

    private fun toggleChecklistMode() {
        isChecklist = !isChecklist
        updateChecklistToggleUI()

        if (isChecklist) {
            val rawHtml = binding.editor.html ?: ""
            binding.layoutFormatting.visibility = View.GONE
            binding.editor.visibility = View.GONE
            binding.rvChecklist.visibility = View.VISIBLE

            val plainText = Html.fromHtml(rawHtml, Html.FROM_HTML_MODE_LEGACY).toString()

            val lines = plainText.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            checklistItems.clear()
            if (lines.isNotEmpty()) {
                lines.forEach { line ->
                    checklistItems.add(ChecklistItem(text = line))
                }
            } else {
                checklistItems.add(ChecklistItem(text = ""))
            }
            checklistAdapter.notifyDataSetChanged()
        } else {
            binding.layoutFormatting.visibility = View.VISIBLE
            binding.editor.visibility = View.VISIBLE
            binding.rvChecklist.visibility = View.GONE

            val htmlBuilder = StringBuilder()
            checklistItems.forEach { item ->
                if (item.text.isNotEmpty()) {
                    htmlBuilder.append("<p>").append(TextUtils.htmlEncode(item.text)).append("</p>")
                }
            }
            binding.editor.html = htmlBuilder.toString()
        }
        scheduleSave()
    }

    private fun updateChecklistToggleUI() {
        val activeColor = androidx.core.content.ContextCompat.getColor(this, R.color.fab_color)
        val inactiveColor = androidx.core.content.ContextCompat.getColor(this, R.color.icon_color)
        binding.btnChecklistToggle.setColorFilter(if (isChecklist) activeColor else inactiveColor)
    }

    private fun addNewChecklistItem(position: Int) {
        val newItem = ChecklistItem()
        checklistItems.add(position, newItem)
        checklistAdapter.notifyItemInserted(position)
        scheduleSave()

        binding.rvChecklist.scrollToPosition(position)
        binding.rvChecklist.post {
            val viewHolder = binding.rvChecklist.findViewHolderForAdapterPosition(position) as? ChecklistAdapter.ViewHolder
            if (viewHolder != null) {
                viewHolder.binding.etText.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(viewHolder.binding.etText, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    // --- Audio Recording implementation ---
    private fun setupAudioRecyclerView() {
        audioAdapter = AudioAdapter(audioRecords) { record ->
            deleteAudioRecord(record)
        }
        binding.rvAudioRecords.layoutManager = LinearLayoutManager(this)
        binding.rvAudioRecords.adapter = audioAdapter
        updateAudioListVisibility()
    }

    private fun updateAudioListVisibility() {
        if (audioRecords.isEmpty()) {
            binding.rvAudioRecords.visibility = View.GONE
            return
        }
        binding.rvAudioRecords.visibility = View.VISIBLE
        val density = resources.displayMetrics.density
        val maxPx = (160 * density).toInt()
        val rowPx = (64 * density).toInt()
        val targetHeight = (audioRecords.size * rowPx).coerceAtMost(maxPx)
        val params = binding.rvAudioRecords.layoutParams
        if (params.height != targetHeight) {
            params.height = targetHeight
            binding.rvAudioRecords.layoutParams = params
        }
    }

    private fun checkAudioPermissionAndRecord() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            showRecordingDialog()
        } else {
            requestAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun showRecordingDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_recording, null)
        val tvStatus = dialogView.findViewById<TextView>(R.id.tvRecordingStatus)
        val btnStop = dialogView.findViewById<View>(R.id.btnStopRecording)

        if (!startRecording()) {
            return
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.recording_title)
            .setView(dialogView)
            .setCancelable(false)
            .create()

        recordingDialog = dialog
        dialog.show()

        recordRunnable = object : Runnable {
            override fun run() {
                if (mediaRecorder != null && recordStartTime > 0L) {
                    val elapsed = System.currentTimeMillis() - recordStartTime
                    tvStatus.text = getString(R.string.recording_status, formatDuration(elapsed))
                    recordHandler.postDelayed(this, 500)
                }
            }
        }
        recordHandler.post(recordRunnable!!)

        btnStop.setOnClickListener {
            recordRunnable?.let { recordHandler.removeCallbacks(it) }
            recordRunnable = null
            stopRecording()
            dialog.dismiss()
            recordingDialog = null
        }
    }

    private fun startRecording(): Boolean {
        val fileName = "audio_${System.currentTimeMillis()}.m4a"
        val file = File(filesDir, fileName)
        audioFile = file

        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            android.media.MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            android.media.MediaRecorder()
        }

        return try {
            recorder.apply {
                setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            recordStartTime = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.e("NoteEditor", "startRecording failed", e)
            try { recorder.release() } catch (_: Exception) {}
            if (file.exists()) file.delete()
            mediaRecorder = null
            audioFile = null
            recordStartTime = 0L
            Toast.makeText(this, getString(R.string.audio_start_failed, e.message ?: ""), Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun releaseMediaRecorderSafe() {
        recordRunnable?.let { recordHandler.removeCallbacks(it) }
        recordRunnable = null
        mediaRecorder?.let { recorder ->
            try {
                recorder.stop()
            } catch (e: Exception) {
                Log.e("NoteEditor", "stopRecording failed", e)
            }
            try {
                recorder.release()
            } catch (_: Exception) {}
        }
        mediaRecorder = null
    }

    private fun stopRecording() {
        val startMs = recordStartTime
        releaseMediaRecorderSafe()
        recordStartTime = 0L

        val file = audioFile
        audioFile = null
        if (file != null && file.exists()) {
            val duration = if (startMs > 0L) System.currentTimeMillis() - startMs else 0L
            if (duration < 1000 || file.length() == 0L) {
                file.delete()
                Toast.makeText(this, R.string.recording_too_short, Toast.LENGTH_SHORT).show()
            } else {
                val newRecord = AudioRecord(
                    localPath = file.absolutePath,
                    durationMs = duration,
                    fileName = file.name
                )
                audioRecords.add(newRecord)
                audioAdapter.notifyItemInserted(audioRecords.size - 1)
                updateAudioListVisibility()
                scheduleSave()
            }
        }
    }

    private fun deleteAudioRecord(record: AudioRecord) {
        if (activeAudioId == record.id) {
            stopAudioPlayback()
        }
        record.localPath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        }
        val index = audioRecords.indexOfFirst { it.id == record.id }
        if (index != -1) {
            audioRecords.removeAt(index)
            audioAdapter.notifyItemRemoved(index)
            updateAudioListVisibility()
            if (record.driveFileId != null) {
                lifecycleScope.launch {
                    driveManager?.deleteAudioFile(record.driveFileId)
                }
            }
            scheduleSave()
        }
    }

    // --- Audio Playback implementation ---
    private fun startAudioPlayback(record: AudioRecord) {
        val prevPos = activeAudioId?.let { id -> audioRecords.indexOfFirst { it.id == id } } ?: -1
        stopAudioPlayback()
        if (prevPos != -1) {
            audioAdapter.notifyItemChanged(prevPos)
        }

        val localFile = record.localPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (localFile != null && localFile.exists() && localFile.isFile) {
            initMediaPlayer(localFile.absolutePath, record)
        } else if (record.driveFileId != null) {
            val dm = driveManager
            if (dm == null) {
                Toast.makeText(this, R.string.audio_signin_needed, Toast.LENGTH_SHORT).show()
                return
            }
            Toast.makeText(this, R.string.audio_downloading, Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                try {
                    val safeAudioName = File(record.fileName).name.ifBlank { "audio_${record.id}.m4a" }
                    val destFile = File(filesDir, safeAudioName)
                    val ok = dm.downloadAudioFile(record.driveFileId, destFile.absolutePath)
                    if (ok) {
                        val idx = audioRecords.indexOfFirst { it.id == record.id }
                        if (idx != -1) {
                            audioRecords[idx] = audioRecords[idx].copy(localPath = destFile.absolutePath)
                        }
                        initMediaPlayer(destFile.absolutePath, record)
                    } else {
                        Toast.makeText(this@NoteEditorActivity, R.string.audio_download_failed, Toast.LENGTH_SHORT).show()
                    }
                } catch (_: Exception) {
                    Toast.makeText(this@NoteEditorActivity, R.string.audio_download_failed, Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(this, R.string.audio_not_found, Toast.LENGTH_SHORT).show()
        }
    }

    private fun findActiveAudioViewHolder(): AudioAdapter.ViewHolder? {
        val id = activeAudioId ?: return null
        val pos = audioRecords.indexOfFirst { it.id == id }
        if (pos == -1) return null
        return binding.rvAudioRecords.findViewHolderForAdapterPosition(pos) as? AudioAdapter.ViewHolder
    }

    private fun initMediaPlayer(filePath: String, record: AudioRecord) {
        try {
            val player = android.media.MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                start()
            }
            mediaPlayer = player
            activeAudioId = record.id

            val pos = audioRecords.indexOfFirst { it.id == record.id }
            if (pos != -1) {
                audioAdapter.notifyItemChanged(pos)
            }

            startSeekBarUpdates(player.duration.toLong().coerceAtLeast(record.durationMs))

            player.setOnCompletionListener {
                val prevPos = audioRecords.indexOfFirst { it.id == activeAudioId }
                stopAudioPlayback()
                if (prevPos != -1) {
                    audioAdapter.notifyItemChanged(prevPos)
                }
            }
        } catch (e: Exception) {
            Log.e("NoteEditor", "initMediaPlayer failed", e)
            stopAudioPlayback()
            Toast.makeText(this, R.string.audio_play_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleMediaPlayerPlayback(holder: AudioAdapter.ViewHolder) {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            holder.binding.btnPlayPause.setImageResource(R.drawable.ic_play)
        } else {
            mp.start()
            holder.binding.btnPlayPause.setImageResource(R.drawable.ic_pause)
        }
    }

    private fun stopAudioPlayback() {
        playSeekBarUpdateRunnable?.let { playSeekBarUpdateHandler.removeCallbacks(it) }
        playSeekBarUpdateRunnable = null
        mediaPlayer?.let { mp ->
            try {
                if (mp.isPlaying) {
                    mp.stop()
                }
            } catch (_: IllegalStateException) {}
            try {
                mp.release()
            } catch (_: Exception) {}
        }
        mediaPlayer = null
        activeAudioId = null
    }

    private fun startSeekBarUpdates(totalDurationMs: Long) {
        val totalText = formatDuration(totalDurationMs)
        playSeekBarUpdateRunnable = object : Runnable {
            override fun run() {
                val mp = mediaPlayer
                if (mp != null && activeAudioId != null) {
                    val holder = findActiveAudioViewHolder()
                    if (holder != null) {
                        val currentPos = mp.currentPosition
                        holder.binding.seekBar.max = mp.duration.coerceAtLeast(1)
                        holder.binding.seekBar.progress = currentPos
                        val currentText = formatDuration(currentPos.toLong())
                        holder.binding.tvDuration.text = "$currentText / $totalText"
                    }
                    playSeekBarUpdateHandler.postDelayed(this, 250)
                }
            }
        }
        playSeekBarUpdateHandler.post(playSeekBarUpdateRunnable!!)
    }

    private fun formatDuration(ms: Long): String {
        val totalSecs = ms / 1000
        val mins = totalSecs / 60
        val secs = totalSecs % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    // --- Labels Dialog implementation ---
    private fun getGlobalLabels(): Set<String> {
        val prefs = getSharedPreferences("labels_prefs", MODE_PRIVATE)
        return prefs.getStringSet("labels_set", emptySet()) ?: emptySet()
    }

    private fun showLabelsDialog() {
        val allLabels = getGlobalLabels().sorted().toTypedArray()
        if (allLabels.isEmpty()) {
            Toast.makeText(this, R.string.no_labels_yet, Toast.LENGTH_LONG).show()
            return
        }

        val tempLabels = labels.toMutableList()
        val checkedItems = BooleanArray(allLabels.size) { i ->
            tempLabels.contains(allLabels[i])
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.select_labels_title)
            .setMultiChoiceItems(allLabels, checkedItems) { _, which, isChecked ->
                val label = allLabels[which]
                if (isChecked) {
                    if (!tempLabels.contains(label)) {
                        tempLabels.add(label)
                    }
                } else {
                    tempLabels.remove(label)
                }
            }
            .setPositiveButton(R.string.ok) { _, _ ->
                labels.clear()
                labels.addAll(tempLabels)
                scheduleSave()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onPause() {
        super.onPause()
        autoSaveHandler.removeCallbacks(autoSaveRunnable)
        saveToResult()
        val prevPos = activeAudioId?.let { id -> audioRecords.indexOfFirst { it.id == id } } ?: -1
        stopAudioPlayback()
        if (prevPos != -1) {
            audioAdapter.notifyItemChanged(prevPos)
        }
    }

    override fun onDestroy() {
        autoSaveHandler.removeCallbacksAndMessages(null)
        recordingDialog?.dismiss()
        recordingDialog = null
        releaseMediaRecorderSafe()
        stopAudioPlayback()
        super.onDestroy()
    }

    // --- ChecklistAdapter inner class ---
    inner class ChecklistAdapter(
        private var items: MutableList<ChecklistItem>,
        private val onItemChanged: () -> Unit
    ) : RecyclerView.Adapter<ChecklistAdapter.ViewHolder>() {

        inner class ViewHolder(val binding: ItemChecklistBinding) :
            RecyclerView.ViewHolder(binding.root) {
            var textWatcher: android.text.TextWatcher? = null
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = ItemChecklistBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]

            holder.binding.etText.removeTextChangedListener(holder.textWatcher)
            holder.binding.checkBox.setOnCheckedChangeListener(null)

            holder.binding.checkBox.isChecked = item.isChecked
            holder.binding.etText.setText(item.text)
            updateTextPaintFlags(holder.binding.etText, item.isChecked)

            holder.binding.checkBox.setOnCheckedChangeListener { _, isChecked ->
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    items[pos] = items[pos].copy(isChecked = isChecked)
                    updateTextPaintFlags(holder.binding.etText, isChecked)
                    onItemChanged()
                }
            }

            holder.textWatcher = object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        items[pos] = items[pos].copy(text = s?.toString() ?: "")
                        onItemChanged()
                    }
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            }
            holder.binding.etText.addTextChangedListener(holder.textWatcher)

            holder.binding.etText.setOnKeyListener { _, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN) {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        addNewChecklistItem(pos + 1)
                        return@setOnKeyListener true
                    }
                }
                false
            }

            holder.binding.btnDelete.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    items.removeAt(pos)
                    notifyItemRemoved(pos)
                    onItemChanged()
                }
            }
        }

        override fun getItemCount(): Int = items.size

        private fun updateTextPaintFlags(editText: EditText, isChecked: Boolean) {
            if (isChecked) {
                editText.paintFlags = editText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                editText.setTextColor(Color.GRAY)
            } else {
                editText.paintFlags = editText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                editText.setTextColor(NoteColors.resolveTextColor(ThemeManager.isDarkTheme(this@NoteEditorActivity)))
            }
        }
    }

    // --- AudioAdapter inner class ---
    inner class AudioAdapter(
        private val items: MutableList<AudioRecord>,
        private val onDelete: (AudioRecord) -> Unit
    ) : RecyclerView.Adapter<AudioAdapter.ViewHolder>() {

        inner class ViewHolder(val binding: ItemAudioBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = ItemAudioBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val record = items[position]
            val mp = mediaPlayer
            val isActive = activeAudioId == record.id && mp != null
            val durationMs = if (isActive) mp!!.duration.toLong().coerceAtLeast(record.durationMs) else record.durationMs
            val durationText = formatDuration(durationMs)

            if (isActive) {
                val posMs = mp!!.currentPosition
                holder.binding.tvDuration.text = "${formatDuration(posMs.toLong())} / $durationText"
                holder.binding.btnPlayPause.setImageResource(if (mp.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
                holder.binding.seekBar.max = mp.duration.coerceAtLeast(1)
                holder.binding.seekBar.progress = posMs
            } else {
                holder.binding.tvDuration.text = "00:00 / $durationText"
                holder.binding.btnPlayPause.setImageResource(R.drawable.ic_play)
                holder.binding.seekBar.max = record.durationMs.toInt().coerceAtLeast(1)
                holder.binding.seekBar.progress = 0
            }

            holder.binding.btnPlayPause.setOnClickListener {
                if (activeAudioId == record.id && mediaPlayer != null) {
                    toggleMediaPlayerPlayback(holder)
                } else {
                    startAudioPlayback(record)
                }
            }

            holder.binding.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && activeAudioId == record.id && mediaPlayer != null) {
                        mediaPlayer?.seekTo(progress)
                        val currentText = formatDuration(progress.toLong())
                        holder.binding.tvDuration.text = "$currentText / $durationText"
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })

            holder.binding.btnDelete.setOnClickListener {
                onDelete(record)
            }
        }

        override fun getItemCount() = items.size
    }
}
