package com.example.keepnotes.ui.main

import android.Manifest
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.example.keepnotes.R
import com.example.keepnotes.databinding.ActivityMainBinding
import com.example.keepnotes.drive.DriveManager
import com.example.keepnotes.model.Note
import com.example.keepnotes.model.NoteStatus
import com.example.keepnotes.ui.editor.NoteEditorActivity
import com.example.keepnotes.ui.help.HelpActivity
import com.example.keepnotes.ui.store.MyAppsActivity
import com.example.keepnotes.utils.AppLockManager
import com.example.keepnotes.utils.BackupManager
import com.example.keepnotes.utils.CrashLogger
import com.example.keepnotes.utils.LocaleManager
import com.example.keepnotes.utils.LockManager
import com.example.keepnotes.utils.NoteColors
import com.example.keepnotes.utils.NoteExporter
import com.example.keepnotes.utils.NoteMenuHelper
import com.example.keepnotes.utils.NoteTitleHelper
import com.example.keepnotes.utils.ReminderScheduler
import com.example.keepnotes.utils.ThemeManager
import com.example.keepnotes.utils.UpdateManager
import com.example.keepnotes.widget.KeepNotesWidgetProvider
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.services.drive.DriveScopes
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_NOTE = "extra_note"
        const val EXTRA_OPEN_NOTE_ID = "extra_open_note_id"
        const val EXTRA_START_MODE = "extra_start_mode"
        const val START_MODE_NOTE = "NOTE"
        const val START_MODE_CHECKLIST = "CHECKLIST"
        const val START_MODE_VOICE = "VOICE"
        private const val PREF_SETTINGS = "keepnotes_prefs"
        private const val KEY_SHOW_PREVIEW = "show_card_preview"
        private const val TRASH_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
    }

    private enum class SortOrder { NEWEST, OLDEST, TITLE_AZ, COLOR }
    private enum class TypeFilter { ALL, CHECKLIST, AUDIO, REMINDER }

    private lateinit var binding: ActivityMainBinding
    private lateinit var driveManager: DriveManager
    private lateinit var adapter: NoteAdapter
    private var allNotes: List<Note> = emptyList()
    private var isGridLayout = true
    private var currentSection = NoteStatus.NORMAL
    private var lockedUnlocked = false
    private var currentLabel: String? = null
    private var sortOrder = SortOrder.NEWEST
    private var typeFilter = TypeFilter.ALL
    private var multiSelectMode = false
    private val selectedIds = mutableSetOf<String>()
    private var pendingWidgetMode: String? = null
    private var pendingOpenNoteId: String? = null
    private var mInterstitialAd: InterstitialAd? = null
    private var adCounter = 0

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    val count = BackupManager.exportBackupZip(this@MainActivity, uri)
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.backup_exported, count),
                        Toast.LENGTH_LONG
                    ).show()
                } catch (e: Exception) {
                    CrashLogger.logError(this@MainActivity, "BackupExport", e)
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.backup_failed, e.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    val count = BackupManager.importBackupZip(this@MainActivity, uri)
                    updateDrawerMenu()
                    loadNotes()
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.backup_imported, count),
                        Toast.LENGTH_LONG
                    ).show()
                } catch (e: Exception) {
                    CrashLogger.logError(this@MainActivity, "BackupImport", e)
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.backup_failed, e.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private val signInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            val email = account.email ?: ""
            getSharedPreferences("keepnotes_user", Context.MODE_PRIVATE).edit()
                .putString("google_email", email)
                .apply()
            driveManager.initialize(account, email)
            updateDrawerUser(email)
            Toast.makeText(this, "Google: $email", Toast.LENGTH_SHORT).show()
            loadNotes()
        } catch (e: ApiException) {
            val sha1 = getCertificateSHA1()
            val errorMsg = when (e.statusCode) {
                10 -> "Google Cloud OAuth error (10 - DEVELOPER_ERROR).\n\n" +
                    "Package: $packageName\nSHA-1: $sha1"
                12500 -> getString(R.string.sign_in_failed, e.statusCode)
                else -> getString(R.string.sign_in_failed, e.statusCode)
            }
            AlertDialog.Builder(this)
                .setTitle("Google")
                .setMessage(errorMsg)
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }

    private val recoveryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val expectedEmail = getSavedEmail()
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            val authedEmail = account.email
            if (!expectedEmail.isNullOrBlank() && authedEmail.equals(expectedEmail, ignoreCase = true)) {
                AppLockManager.clearPassword(this)
                initApp()
            } else {
                Toast.makeText(this, getString(R.string.error), Toast.LENGTH_LONG).show()
                promptAppUnlock()
            }
        } catch (_: ApiException) {
            Toast.makeText(this, getString(R.string.error), Toast.LENGTH_SHORT).show()
            promptAppUnlock()
        }
    }

    private val editorLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val note = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(NoteEditorActivity.RESULT_NOTE, Note::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(NoteEditorActivity.RESULT_NOTE)
            } ?: return@registerForActivityResult
            if (NoteTitleHelper.isNoteEffectivelyEmpty(note)) return@registerForActivityResult
            saveNote(note)

            val changed = result.data?.getBooleanExtra(NoteEditorActivity.RESULT_CHANGED, true) ?: true
            if (changed) {
                adCounter++
                if (adCounter % 3 == 0) {
                    showInterstitialAd()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainContent) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.navigationView) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }

        captureLaunchExtras(intent)

        if (AppLockManager.isEnabled(this)) {
            promptAppUnlock()
        } else {
            initApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureLaunchExtras(intent)
        if (::driveManager.isInitialized) {
            handlePendingDeepLinks()
        }
    }

    private fun captureLaunchExtras(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_START_MODE)?.let {
            pendingWidgetMode = it
            intent.removeExtra(EXTRA_START_MODE)
        }
        intent.getStringExtra(EXTRA_OPEN_NOTE_ID)?.let {
            pendingOpenNoteId = it
            intent.removeExtra(EXTRA_OPEN_NOTE_ID)
        }
    }

    private fun getSavedEmail(): String? {
        val savedEmail = getSharedPreferences("keepnotes_user", Context.MODE_PRIVATE)
            .getString("google_email", null)
        return GoogleSignIn.getLastSignedInAccount(this)?.email ?: savedEmail
    }

    private fun promptAppUnlock() {
        AppLockManager.showUnlockDialog(
            context = this,
            onSuccess = { initApp() },
            onGoogleRecovery = { handleAppLockRecovery() }
        )
    }

    private fun handleAppLockRecovery() {
        val linkedEmail = getSavedEmail()
        if (linkedEmail.isNullOrBlank()) {
            AlertDialog.Builder(this)
                .setTitle(R.string.nav_app_lock)
                .setMessage(R.string.error)
                .setPositiveButton(R.string.ok) { _, _ -> promptAppUnlock() }
                .setCancelable(false)
                .show()
            return
        }
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DriveScopes.DRIVE_FILE))
            .build()
        val client = GoogleSignIn.getClient(this, gso)
        client.signOut().addOnCompleteListener {
            recoveryLauncher.launch(client.signInIntent)
        }
    }

    private fun getCertificateSHA1(): String {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                packageInfo.signatures
            }
            val cert = signatures?.firstOrNull()?.toByteArray() ?: return "N/A"
            val md = java.security.MessageDigest.getInstance("SHA1")
            val digest = md.digest(cert)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    private fun initApp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val email = getSavedEmail()
        val account = GoogleSignIn.getLastSignedInAccount(this)

        driveManager = DriveManager(this)
        driveManager.initialize(account, email)

        updateDrawerUser(email)
        setupDrawer()
        updateDrawerMenu()
        setupBackPress()
        setupRecyclerView()
        setupSelectionBar()
        setupSearch()
        setupFab()
        setupToolbar()
        binding.btnEmptyTrash.setOnClickListener { confirmEmptyTrash() }
        loadNotes()

        if (CrashLogger.consumeCrashFlag(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.crash_notice_title)
                .setMessage(R.string.crash_notice_msg)
                .setPositiveButton(R.string.ok, null)
                .show()
        }

        // Initialize AdMob before loading ads
        MobileAds.initialize(this) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                binding.adView.adListener = object : AdListener() {
                    override fun onAdFailedToLoad(adError: LoadAdError) {
                        Log.w("AdMob", "Banner load failed: ${adError.code} ${adError.message}")
                    }
                }
                binding.adView.loadAd(AdRequest.Builder().build())
                loadInterstitialAd()
            }
        }

        // Non-blocking background update check
        lifecycleScope.launch {
            val latest = UpdateManager.fetchLatestRelease(this@MainActivity, forceRefresh = false)
            if (latest != null &&
                UpdateManager.compareVersions(latest.version, UpdateManager.getCurrentVersion(this@MainActivity)) > 0
            ) {
                UpdateManager.promptUpdate(this@MainActivity, latest) { info ->
                    lifecycleScope.launch {
                        UpdateManager.downloadAndInstallApk(this@MainActivity, info.apkUrl, info.apkName)
                    }
                }
            }
        }
    }

    private fun setupDrawer() {
        binding.btnMenu.setOnClickListener {
            binding.drawerLayout.openDrawer(GravityCompat.START)
        }

        binding.navigationView.setNavigationItemSelectedListener { item ->
            binding.drawerLayout.closeDrawers()
            when (item.itemId) {
                R.id.nav_notes -> switchSection(NoteStatus.NORMAL)
                R.id.nav_archive -> switchSection(NoteStatus.ARCHIVED)
                R.id.nav_trash -> switchSection(NoteStatus.TRASH)
                R.id.nav_locked -> openLockedSection()
                R.id.nav_theme -> showThemeDialog()
                R.id.nav_language -> showLanguageDialog()
                R.id.nav_app_lock -> showAppLockMenu()
                R.id.nav_backup_restore -> showBackupRestoreDialog()
                R.id.nav_help -> startActivity(Intent(this, HelpActivity::class.java))
                R.id.nav_my_apps -> startActivity(Intent(this, MyAppsActivity::class.java))
                R.id.nav_update -> checkForUpdatesManually()
                R.id.nav_about -> showAboutDialog()
                R.id.nav_signout -> confirmSignOut()
                9999 -> showManageLabelsDialog()
                else -> {
                    if (item.itemId >= 10000) {
                        val labelIndex = item.itemId - 10000
                        val labels = getGlobalLabels().sorted()
                        if (labelIndex in labels.indices) {
                            filterByLabel(labels[labelIndex])
                        }
                    }
                }
            }
            true
        }
        binding.navigationView.setCheckedItem(R.id.nav_notes)
    }

    private fun showThemeDialog() {
        val options = arrayOf(
            getString(R.string.theme_system),
            getString(R.string.theme_light),
            getString(R.string.theme_dark)
        )
        val current = ThemeManager.getMode(this)
        AlertDialog.Builder(this)
            .setTitle(R.string.nav_theme)
            .setSingleChoiceItems(options, current) { dialog, which ->
                dialog.dismiss()
                if (which != current) {
                    ThemeManager.setMode(this, which)
                    recreate()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showLanguageDialog() {
        val options = arrayOf(
            getString(R.string.lang_tr),
            getString(R.string.lang_en)
        )
        val current = if (LocaleManager.getLanguage(this) == LocaleManager.LANG_EN) 1 else 0
        AlertDialog.Builder(this)
            .setTitle(R.string.nav_language)
            .setSingleChoiceItems(options, current) { dialog, which ->
                dialog.dismiss()
                val chosen = if (which == 1) LocaleManager.LANG_EN else LocaleManager.LANG_TR
                if (chosen != LocaleManager.getLanguage(this)) {
                    LocaleManager.setLanguage(this, chosen)
                    recreate()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showBackupRestoreDialog() {
        val options = arrayOf(
            getString(R.string.backup_export_option),
            getString(R.string.backup_import_option)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.nav_backup_restore)
            .setItems(options) { _, which ->
                if (which == 0) {
                    val name = "KeepNotes-Backup-${System.currentTimeMillis()}.zip"
                    exportBackupLauncher.launch(name)
                } else {
                    importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun checkForUpdatesManually() {
        lifecycleScope.launch {
            val latest = UpdateManager.fetchLatestRelease(this@MainActivity, forceRefresh = true)
            when {
                latest == null -> Toast.makeText(this@MainActivity, R.string.update_check_failed, Toast.LENGTH_SHORT).show()
                UpdateManager.compareVersions(latest.version, UpdateManager.getCurrentVersion(this@MainActivity)) > 0 -> {
                    UpdateManager.promptUpdate(this@MainActivity, latest) { info ->
                        lifecycleScope.launch {
                            UpdateManager.downloadAndInstallApk(this@MainActivity, info.apkUrl, info.apkName)
                        }
                    }
                }
                else -> Toast.makeText(this@MainActivity, R.string.update_up_to_date, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun switchSection(status: NoteStatus) {
        exitMultiSelect()
        currentSection = status
        currentLabel = null
        lockedUnlocked = false
        val title = when (status) {
            NoteStatus.NORMAL -> getString(R.string.status_notes)
            NoteStatus.ARCHIVED -> getString(R.string.status_archive)
            NoteStatus.TRASH -> getString(R.string.status_trash)
            NoteStatus.LOCKED -> getString(R.string.status_locked)
        }
        binding.tvSectionTitle.text = title
        binding.tvSectionTitle.visibility = if (status != NoteStatus.NORMAL) View.VISIBLE else View.GONE
        binding.fab.visibility = if (status == NoteStatus.NORMAL) View.VISIBLE else View.GONE
        filterAndShow()
    }

    private fun openLockedSection() {
        if (!LockManager.hasPin(this)) {
            LockManager.showSetupPinDialog(this) {
                currentSection = NoteStatus.LOCKED
                lockedUnlocked = true
                binding.tvSectionTitle.text = getString(R.string.status_locked)
                binding.tvSectionTitle.visibility = View.VISIBLE
                binding.fab.visibility = View.GONE
                filterAndShow()
            }
        } else {
            LockManager.showUnlockDialog(this, onSuccess = {
                currentSection = NoteStatus.LOCKED
                lockedUnlocked = true
                binding.tvSectionTitle.text = getString(R.string.status_locked)
                binding.tvSectionTitle.visibility = View.VISIBLE
                binding.fab.visibility = View.GONE
                filterAndShow()
            })
        }
    }

    private fun setupRecyclerView() {
        val showPreview = getSharedPreferences(PREF_SETTINGS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_PREVIEW, false)
        adapter = NoteAdapter(
            onClick = { note ->
                if (multiSelectMode) {
                    toggleSelection(note.id)
                } else {
                    if (note.status == NoteStatus.LOCKED && !lockedUnlocked) return@NoteAdapter
                    openEditor(note)
                }
            },
            onLongClick = { note ->
                if (multiSelectMode) {
                    toggleSelection(note.id)
                } else {
                    showNoteMenu(note)
                }
            }
        )
        adapter.showPreview = showPreview
        binding.recyclerView.adapter = adapter
        setGridLayout()
    }

    private fun setGridLayout() {
        val spanCount = if (!isGridLayout) {
            1
        } else if (resources.configuration.smallestScreenWidthDp >= 600) {
            3
        } else {
            2
        }
        binding.recyclerView.layoutManager =
            StaggeredGridLayoutManager(spanCount, StaggeredGridLayoutManager.VERTICAL)
    }

    private fun setupSelectionBar() {
        binding.btnSelectionClose.setOnClickListener { exitMultiSelect() }
        binding.btnSelectionPin.setOnClickListener {
            val targets = allNotes.filter { selectedIds.contains(it.id) }
            exitMultiSelect()
            applyBulkUpdate(targets) { it.copy(isPinned = !it.isPinned, updatedAt = System.currentTimeMillis()) }
        }
        binding.btnSelectionArchive.setOnClickListener {
            val targets = allNotes.filter { selectedIds.contains(it.id) }
            exitMultiSelect()
            applyBulkUpdate(targets) {
                val next = if (it.status == NoteStatus.ARCHIVED) NoteStatus.NORMAL else NoteStatus.ARCHIVED
                it.copy(status = next, updatedAt = System.currentTimeMillis())
            }
        }
        binding.btnSelectionDelete.setOnClickListener {
            val targets = allNotes.filter { selectedIds.contains(it.id) }
            val now = System.currentTimeMillis()
            exitMultiSelect()
            lifecycleScope.launch {
                val removedIds = mutableSetOf<String>()
                val updatedMap = mutableMapOf<String, Note>()
                targets.forEach { note ->
                    ReminderScheduler.cancel(this@MainActivity, note.id)
                    if (note.status == NoteStatus.TRASH) {
                        driveManager.deleteNote(note)
                        removedIds.add(note.id)
                    } else {
                        val saved = driveManager.saveNote(note.copy(status = NoteStatus.TRASH, trashedAt = now, updatedAt = now))
                        updatedMap[saved.id] = saved
                    }
                }
                allNotes = allNotes
                    .filterNot { removedIds.contains(it.id) }
                    .map { updatedMap[it.id] ?: it }
                filterAndShow()
                refreshWidgets()
            }
        }
        binding.btnSelectionColor.setOnClickListener {
            val colors = NoteColors.colors
            val grid = GridLayout(this).apply { columnCount = 4 }
            val size = resources.getDimensionPixelSize(R.dimen.color_circle_size)
            val dlg = AlertDialog.Builder(this)
                .setTitle(R.string.pick_color)
                .setView(grid)
                .setNegativeButton(R.string.cancel, null)
                .create()
            colors.forEach { hex ->
                val v = ImageView(this).apply {
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = size; height = size; setMargins(8, 8, 8, 8)
                    }
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(android.graphics.Color.parseColor(hex))
                        setStroke(2, android.graphics.Color.parseColor("#CCCCCC"))
                    }
                    setOnClickListener {
                        val targets = allNotes.filter { selectedIds.contains(it.id) }
                        dlg.dismiss()
                        exitMultiSelect()
                        applyBulkUpdate(targets) { it.copy(color = hex, updatedAt = System.currentTimeMillis()) }
                    }
                }
                grid.addView(v)
            }
            dlg.show()
        }
    }

    private fun applyBulkUpdate(targets: List<Note>, transform: (Note) -> Note) {
        if (targets.isEmpty()) return
        lifecycleScope.launch {
            val updatedMap = mutableMapOf<String, Note>()
            targets.forEach { note ->
                try {
                    val saved = driveManager.saveNote(transform(note))
                    if (saved.status == NoteStatus.TRASH) {
                        ReminderScheduler.cancel(this@MainActivity, saved.id)
                    } else {
                        ReminderScheduler.schedule(this@MainActivity, saved)
                    }
                    updatedMap[saved.id] = saved
                } catch (e: Exception) {
                    CrashLogger.logError(this@MainActivity, "BulkUpdate", e)
                }
            }
            allNotes = allNotes.map { updatedMap[it.id] ?: it }
            filterAndShow()
            refreshWidgets()
        }
    }

    private fun startMultiSelect(initialNoteId: String) {
        multiSelectMode = true
        selectedIds.clear()
        selectedIds.add(initialNoteId)
        updateSelectionUI()
    }

    private fun toggleSelection(noteId: String) {
        if (!selectedIds.add(noteId)) {
            selectedIds.remove(noteId)
        }
        if (selectedIds.isEmpty()) {
            exitMultiSelect()
        } else {
            updateSelectionUI()
        }
    }

    private fun exitMultiSelect() {
        multiSelectMode = false
        selectedIds.clear()
        binding.selectionBar.visibility = View.GONE
        binding.topBar.visibility = View.VISIBLE
        if (::adapter.isInitialized) {
            adapter.selectedIds = emptySet()
            adapter.notifyDataSetChanged()
        }
    }

    private fun updateSelectionUI() {
        binding.topBar.visibility = View.GONE
        binding.selectionBar.visibility = View.VISIBLE
        binding.tvSelectionCount.text = getString(R.string.selected_count, selectedIds.size)
        adapter.selectedIds = selectedIds.toSet()
        adapter.notifyDataSetChanged()
    }

    private fun setupSearch() {
        binding.searchView.setOnQueryTextListener(object :
            androidx.appcompat.widget.SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?) = true
            override fun onQueryTextChange(q: String?): Boolean {
                filterAndShow(q.orEmpty())
                return true
            }
        })
    }

    private fun filterAndShow(query: String = binding.searchView.query?.toString().orEmpty()) {
        var sectionNotes = allNotes.filter { it.status == currentSection }
        currentLabel?.let { label ->
            sectionNotes = sectionNotes.filter { it.labels.contains(label) }
        }
        sectionNotes = when (typeFilter) {
            TypeFilter.CHECKLIST -> sectionNotes.filter { it.isChecklist }
            TypeFilter.AUDIO -> sectionNotes.filter { it.audioRecords.isNotEmpty() }
            TypeFilter.REMINDER -> sectionNotes.filter { it.reminderAt > 0L }
            TypeFilter.ALL -> sectionNotes
        }
        var filtered = if (query.isBlank()) sectionNotes
        else sectionNotes.filter {
            it.title.contains(query, true) ||
                NoteTitleHelper.plainTextFromHtml(it.content).contains(query, true) ||
                it.checklistItems.any { item -> item.text.contains(query, true) }
        }
        filtered = when (sortOrder) {
            SortOrder.NEWEST -> filtered.sortedWith(compareByDescending<Note> { it.isPinned }.thenByDescending { it.updatedAt })
            SortOrder.OLDEST -> filtered.sortedWith(compareByDescending<Note> { it.isPinned }.thenBy { it.updatedAt })
            SortOrder.TITLE_AZ -> filtered.sortedWith(
                compareByDescending<Note> { it.isPinned }
                    .thenBy { NoteTitleHelper.resolveDisplayTitle(this, it).lowercase(java.util.Locale.getDefault()) }
            )
            SortOrder.COLOR -> filtered.sortedWith(compareByDescending<Note> { it.isPinned }.thenBy { it.color })
        }

        adapter.submitList(filtered)
        binding.tvEmptyTitle.text = when {
            query.isNotBlank() -> getString(R.string.no_search_results)
            currentSection == NoteStatus.ARCHIVED -> getString(R.string.empty_archive)
            currentSection == NoteStatus.TRASH -> getString(R.string.empty_trash)
            currentSection == NoteStatus.LOCKED -> getString(R.string.empty_locked)
            else -> getString(R.string.no_notes)
        }
        binding.tvEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        binding.btnEmptyTrash.visibility =
            if (currentSection == NoteStatus.TRASH && filtered.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun setupFab() {
        binding.fab.setOnClickListener { openEditor(null) }
    }

    private fun setupToolbar() {
        binding.btnLayoutToggle.setOnClickListener {
            isGridLayout = !isGridLayout
            setGridLayout()
            binding.btnLayoutToggle.setImageResource(
                if (isGridLayout) R.drawable.ic_view_list else R.drawable.ic_view_grid
            )
        }
        binding.btnSortFilter.setOnClickListener { showSortFilterDialog() }
    }

    private fun showSortFilterDialog() {
        val prefs = getSharedPreferences(PREF_SETTINGS, Context.MODE_PRIVATE)
        val previewOn = prefs.getBoolean(KEY_SHOW_PREVIEW, false)
        val options = arrayOf(
            getString(R.string.sort_newest),
            getString(R.string.sort_oldest),
            getString(R.string.sort_title_az),
            getString(R.string.sort_color),
            getString(R.string.filter_all),
            getString(R.string.filter_checklist),
            getString(R.string.filter_audio),
            getString(R.string.filter_reminder),
            getString(if (previewOn) R.string.toggle_preview_on else R.string.toggle_preview_off)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.sort_filter_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> sortOrder = SortOrder.NEWEST
                    1 -> sortOrder = SortOrder.OLDEST
                    2 -> sortOrder = SortOrder.TITLE_AZ
                    3 -> sortOrder = SortOrder.COLOR
                    4 -> typeFilter = TypeFilter.ALL
                    5 -> typeFilter = TypeFilter.CHECKLIST
                    6 -> typeFilter = TypeFilter.AUDIO
                    7 -> typeFilter = TypeFilter.REMINDER
                    8 -> {
                        val next = !previewOn
                        prefs.edit().putBoolean(KEY_SHOW_PREVIEW, next).apply()
                        adapter.showPreview = next
                        adapter.notifyDataSetChanged()
                    }
                }
                filterAndShow()
            }
            .show()
    }

    private fun confirmEmptyTrash() {
        val trashed = allNotes.filter { it.status == NoteStatus.TRASH }
        if (trashed.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.empty_trash_button)
            .setMessage(R.string.empty_trash_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                lifecycleScope.launch {
                    trashed.forEach {
                        ReminderScheduler.cancel(this@MainActivity, it.id)
                        driveManager.deleteNote(it)
                    }
                    allNotes = allNotes.filter { it.status != NoteStatus.TRASH }
                    filterAndShow()
                    refreshWidgets()
                    Toast.makeText(this@MainActivity, R.string.trash_emptied, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun loadNotes() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val loaded = driveManager.loadNotes()
                val now = System.currentTimeMillis()
                val expiredTrash = loaded.filter {
                    it.status == NoteStatus.TRASH && it.trashedAt > 0L && (now - it.trashedAt) > TRASH_RETENTION_MS
                }
                expiredTrash.forEach {
                    ReminderScheduler.cancel(this@MainActivity, it.id)
                    driveManager.deleteNote(it)
                }
                val expiredIds = expiredTrash.map { it.id }.toSet()
                allNotes = loaded.filterNot { expiredIds.contains(it.id) }
                filterAndShow()
                refreshWidgets()
                handlePendingDeepLinks()
            } catch (e: Exception) {
                CrashLogger.logError(this@MainActivity, "LoadNotes", e)
                Toast.makeText(this@MainActivity, getString(R.string.load_error, e.message ?: ""), Toast.LENGTH_LONG).show()
            } finally {
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun handlePendingDeepLinks() {
        pendingWidgetMode?.let { mode ->
            pendingWidgetMode = null
            openEditor(null, mode)
            return
        }
        pendingOpenNoteId?.let { noteId ->
            pendingOpenNoteId = null
            val target = allNotes.firstOrNull { it.id == noteId }
            if (target != null && target.status != NoteStatus.LOCKED) {
                openEditor(target)
            }
        }
    }

    private fun openEditor(note: Note?, startMode: String? = null) {
        val intent = Intent(this, NoteEditorActivity::class.java).apply {
            if (note != null) {
                putExtra(EXTRA_NOTE, note)
            } else {
                val newNote = Note(labels = currentLabel?.let { listOf(it) } ?: emptyList())
                putExtra(EXTRA_NOTE, newNote)
            }
            if (!startMode.isNullOrBlank()) {
                putExtra(EXTRA_START_MODE, startMode)
            }
        }
        editorLauncher.launch(intent)
    }

    private fun showNoteMenu(note: Note) {
        NoteMenuHelper.show(this, note, NoteMenuHelper.MenuCallbacks(
            onShare = {
                val uri = NoteExporter.exportHtml(this, note)
                NoteExporter.shareFile(this, uri, "text/html", note.title)
            },
            onExport = { showExportDialog(note) },
            onArchive = {
                val newStatus = if (note.status == NoteStatus.ARCHIVED) NoteStatus.NORMAL else NoteStatus.ARCHIVED
                saveNote(note.copy(status = newStatus, updatedAt = System.currentTimeMillis()))
                val msg = if (newStatus == NoteStatus.ARCHIVED) getString(R.string.archived) else getString(R.string.unarchived)
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            },
            onLock = {
                if (!LockManager.hasPin(this)) {
                    LockManager.showSetupPinDialog(this) {
                        saveNote(note.copy(status = NoteStatus.LOCKED, updatedAt = System.currentTimeMillis()))
                        Toast.makeText(this, getString(R.string.moved_to_locked), Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val newStatus = if (note.status == NoteStatus.LOCKED) NoteStatus.NORMAL else NoteStatus.LOCKED
                    saveNote(note.copy(status = newStatus, updatedAt = System.currentTimeMillis()))
                    val msg = if (newStatus == NoteStatus.LOCKED) getString(R.string.moved_to_locked) else getString(R.string.lock_removed)
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onTrash = {
                val now = System.currentTimeMillis()
                ReminderScheduler.cancel(this, note.id)
                saveNote(note.copy(status = NoteStatus.TRASH, trashedAt = now, updatedAt = now))
                Toast.makeText(this, getString(R.string.moved_to_trash), Toast.LENGTH_SHORT).show()
            },
            onTogglePin = {
                saveNote(note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis()))
            },
            onClearFormat = null,
            onClearAll = {},
            onRestore = {
                saveNote(note.copy(status = NoteStatus.NORMAL, trashedAt = 0L, updatedAt = System.currentTimeMillis()))
                Toast.makeText(this, R.string.restored_msg, Toast.LENGTH_SHORT).show()
            },
            onDeletePermanent = {
                AlertDialog.Builder(this)
                    .setTitle(R.string.delete_permanent_title)
                    .setMessage(R.string.delete_permanent_msg)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        lifecycleScope.launch {
                            try {
                                ReminderScheduler.cancel(this@MainActivity, note.id)
                                driveManager.deleteNote(note)
                                allNotes = allNotes.filter { it.id != note.id }
                                filterAndShow()
                                refreshWidgets()
                            } catch (e: Exception) {
                                Toast.makeText(this@MainActivity, getString(R.string.delete_error, e.message ?: ""), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .setNegativeButton(R.string.cancel, null).show()
            },
            onEditLabels = { showNoteLabelsDialog(note) },
            onStartMultiSelect = { startMultiSelect(note.id) }
        ))
    }

    private fun showNoteLabelsDialog(note: Note) {
        val allLabels = getGlobalLabels().sorted().toTypedArray()
        if (allLabels.isEmpty()) {
            Toast.makeText(this, R.string.no_labels_yet, Toast.LENGTH_LONG).show()
            return
        }
        val tempLabels = note.labels.toMutableList()
        val checkedItems = BooleanArray(allLabels.size) { i ->
            tempLabels.contains(allLabels[i])
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.select_labels_title)
            .setMultiChoiceItems(allLabels, checkedItems) { _, which, isChecked ->
                val label = allLabels[which]
                if (isChecked) {
                    if (!tempLabels.contains(label)) tempLabels.add(label)
                } else {
                    tempLabels.remove(label)
                }
            }
            .setPositiveButton(R.string.ok) { _, _ ->
                saveNote(note.copy(labels = tempLabels, updatedAt = System.currentTimeMillis()))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showExportDialog(note: Note) {
        val formats = arrayOf("HTML", "TXT", "PDF", "DOCX")
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.format_pick))
            .setItems(formats) { _, which ->
                val (uri, mime, ext) = when (which) {
                    0 -> Triple(NoteExporter.exportHtml(this, note), "text/html", "html")
                    1 -> Triple(NoteExporter.exportTxt(this, note), "text/plain", "txt")
                    2 -> Triple(NoteExporter.exportPdf(this, note), "application/pdf", "pdf")
                    else -> Triple(
                        NoteExporter.exportDocx(this, note),
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "docx"
                    )
                }
                val actions = arrayOf(getString(R.string.share_label), getString(R.string.download_label))
                AlertDialog.Builder(this)
                    .setItems(actions) { _, a ->
                        if (a == 0) NoteExporter.shareFile(this, uri, mime, note.title)
                        else {
                            val ok = NoteExporter.saveToDownloads(this, uri, "${note.title.ifBlank { "not" }}.$ext")
                            Toast.makeText(
                                this,
                                if (ok) getString(R.string.downloaded) else getString(R.string.error),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }.show()
            }.show()
    }

    private fun saveNote(note: Note) {
        lifecycleScope.launch {
            try {
                val saved = driveManager.saveNote(note)
                if (saved.status == NoteStatus.TRASH) {
                    ReminderScheduler.cancel(this@MainActivity, saved.id)
                } else {
                    ReminderScheduler.schedule(this@MainActivity, saved)
                }
                val existing = allNotes.find { it.id == saved.id }
                allNotes = if (existing != null) allNotes.map { if (it.id == saved.id) saved else it }
                else listOf(saved) + allNotes
                filterAndShow()
                refreshWidgets()
            } catch (e: Exception) {
                CrashLogger.logError(this@MainActivity, "SaveNote", e)
                Toast.makeText(this@MainActivity, getString(R.string.save_error, e.message ?: ""), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun refreshWidgets() {
        try {
            val manager = AppWidgetManager.getInstance(this)
            val ids = manager.getAppWidgetIds(ComponentName(this, KeepNotesWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val intent = Intent(this, KeepNotesWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                sendBroadcast(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun showAppLockMenu() {
        if (AppLockManager.isEnabled(this)) {
            val options = arrayOf(getString(R.string.nav_app_lock), getString(R.string.menu_unlock))
            AlertDialog.Builder(this)
                .setTitle(R.string.nav_app_lock)
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> AppLockManager.showSetPasswordDialog(this, onSet = {
                            Toast.makeText(this, R.string.ok, Toast.LENGTH_SHORT).show()
                        })
                        1 -> AppLockManager.showDisableDialog(this, onDisabled = {
                            Toast.makeText(this, R.string.lock_removed, Toast.LENGTH_SHORT).show()
                        })
                    }
                }
                .show()
        } else {
            AppLockManager.showSetPasswordDialog(this, onSet = {
                Toast.makeText(this, R.string.ok, Toast.LENGTH_SHORT).show()
            })
        }
    }

    private fun showAboutDialog() {
        val email = getSavedEmail() ?: "-"
        val version = UpdateManager.getCurrentVersion(this)
        val noteCount = allNotes.count { it.status == NoteStatus.NORMAL }
        val archiveCount = allNotes.count { it.status == NoteStatus.ARCHIVED }
        val trashCount = allNotes.count { it.status == NoteStatus.TRASH }

        val info = getString(R.string.about_message, version, email, noteCount, archiveCount, trashCount)
        val tv = TextView(this).apply {
            text = info
            autoLinkMask = Linkify.WEB_URLS
            movementMethod = LinkMovementMethod.getInstance()
            textSize = 14f
            setPadding(56, 20, 56, 12)
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_note_logo)
            val sz = (56 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                topMargin = 24
            }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(logo)
            addView(tv)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.about_title)
            .setView(container)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun updateDrawerUser(email: String?) {
        val header = binding.navigationView.getHeaderView(0)
        header.findViewById<TextView>(R.id.tvUserEmail)?.text =
            if (!email.isNullOrBlank()) email else getString(R.string.offline_local_mode)
        val signOutItem = binding.navigationView.menu.findItem(R.id.nav_signout)
        signOutItem?.title = if (email.isNullOrBlank()) {
            getString(R.string.sign_in_google)
        } else {
            getString(R.string.sign_out)
        }
    }

    private fun confirmSignOut() {
        val email = getSavedEmail()
        if (email.isNullOrBlank()) {
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
                .requestScopes(Scope(DriveScopes.DRIVE_FILE))
                .build()
            val client = GoogleSignIn.getClient(this, gso)
            signInLauncher.launch(client.signInIntent)
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.sign_out_title)
            .setMessage(R.string.sign_out_confirm)
            .setPositiveButton(R.string.sign_out) { _, _ -> signOut() }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun signOut() {
        getSharedPreferences("keepnotes_user", Context.MODE_PRIVATE).edit()
            .remove("google_email")
            .apply()
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
        GoogleSignIn.getClient(this, gso).signOut().addOnCompleteListener {
            driveManager.initialize(null)
            updateDrawerUser(null)
            Toast.makeText(this, R.string.offline_local_mode, Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    multiSelectMode -> exitMultiSelect()
                    binding.drawerLayout.isDrawerOpen(GravityCompat.START) -> binding.drawerLayout.closeDrawers()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun getGlobalLabels(): Set<String> {
        val prefs = getSharedPreferences("labels_prefs", MODE_PRIVATE)
        return prefs.getStringSet("labels_set", emptySet()) ?: emptySet()
    }

    private fun saveGlobalLabel(label: String) {
        val prefs = getSharedPreferences("labels_prefs", MODE_PRIVATE)
        val set = prefs.getStringSet("labels_set", emptySet())?.toMutableSet() ?: mutableSetOf()
        set.add(label)
        prefs.edit().putStringSet("labels_set", set).apply()
    }

    private fun deleteGlobalLabel(label: String) {
        val prefs = getSharedPreferences("labels_prefs", MODE_PRIVATE)
        val set = prefs.getStringSet("labels_set", emptySet())?.toMutableSet() ?: mutableSetOf()
        set.remove(label)
        prefs.edit().putStringSet("labels_set", set).apply()
    }

    private fun updateDrawerMenu() {
        val menu = binding.navigationView.menu
        menu.removeGroup(999)

        val labels = getGlobalLabels().sorted()
        labels.forEachIndexed { index, label ->
            val item = menu.add(999, 10000 + index, index, label)
            item.setIcon(R.drawable.ic_label)
            item.isCheckable = true
        }

        val manageItem = menu.add(999, 9999, 999, getString(R.string.manage_labels))
        manageItem.setIcon(R.drawable.ic_add)
    }

    private fun filterByLabel(label: String) {
        exitMultiSelect()
        currentSection = NoteStatus.NORMAL
        lockedUnlocked = false
        currentLabel = label
        binding.tvSectionTitle.text = label
        binding.tvSectionTitle.visibility = View.VISIBLE
        binding.fab.visibility = View.VISIBLE
        filterAndShow()
    }

    private fun showManageLabelsDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_manage_labels, null)
        val etNewLabel = dialogView.findViewById<EditText>(R.id.etNewLabel)
        val btnAddLabel = dialogView.findViewById<ImageButton>(R.id.btnAddLabel)
        val rvLabels = dialogView.findViewById<RecyclerView>(R.id.rvLabels)

        val labels = getGlobalLabels().sorted().toMutableList()
        lateinit var labelsAdapter: LabelsDialogAdapter
        labelsAdapter = LabelsDialogAdapter(labels.toList()) { label ->
            deleteLabelAndSave(label)
            labels.remove(label)
            labelsAdapter.update(labels.toList())
        }
        rvLabels.layoutManager = LinearLayoutManager(this)
        rvLabels.adapter = labelsAdapter

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.manage_labels)
            .setView(dialogView)
            .setPositiveButton(R.string.close) { d, _ -> d.dismiss() }
            .create()

        btnAddLabel.setOnClickListener {
            val text = etNewLabel.text.toString().trim()
            if (text.isNotEmpty() && !labels.contains(text)) {
                saveGlobalLabel(text)
                labels.add(text)
                labels.sort()
                labelsAdapter.update(labels.toList())
                etNewLabel.setText("")
                updateDrawerMenu()
            }
        }

        dialog.show()
    }

    private fun deleteLabelAndSave(label: String) {
        deleteGlobalLabel(label)
        updateDrawerMenu()
        if (currentLabel == label) {
            switchSection(NoteStatus.NORMAL)
        }
        val affected = allNotes.filter { it.labels.contains(label) }
        lifecycleScope.launch {
            affected.forEach { note ->
                val updatedNote = note.copy(
                    labels = note.labels.filter { it != label },
                    updatedAt = System.currentTimeMillis()
                )
                driveManager.saveNote(updatedNote)
            }
            loadNotes()
        }
    }

    private fun loadInterstitialAd() {
        val adRequest = AdRequest.Builder().build()
        InterstitialAd.load(
            this,
            getString(R.string.admob_interstitial_id),
            adRequest,
            object : InterstitialAdLoadCallback() {
                override fun onAdFailedToLoad(adError: LoadAdError) {
                    Log.w("AdMob", "Interstitial load failed: ${adError.code} ${adError.message}")
                    mInterstitialAd = null
                }

                override fun onAdLoaded(interstitialAd: InterstitialAd) {
                    mInterstitialAd = interstitialAd
                }
            }
        )
    }

    private fun showInterstitialAd() {
        if (mInterstitialAd != null) {
            mInterstitialAd?.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    mInterstitialAd = null
                    loadInterstitialAd()
                }
                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    mInterstitialAd = null
                }
            }
            mInterstitialAd?.show(this)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) {
            binding.adView.resume()
        }
    }

    override fun onPause() {
        if (::binding.isInitialized) {
            binding.adView.pause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        if (::binding.isInitialized) {
            binding.adView.destroy()
        }
        super.onDestroy()
    }

    private class LabelsDialogAdapter(
        private var items: List<String>,
        private val onDelete: (String) -> Unit
    ) : RecyclerView.Adapter<LabelsDialogAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvLabelName: TextView = view.findViewById(R.id.tvLabelName)
            val btnDeleteLabel: ImageButton = view.findViewById(R.id.btnDeleteLabel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_dialog_label, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val label = items[position]
            holder.tvLabelName.text = label
            holder.btnDeleteLabel.setOnClickListener { onDelete(label) }
        }

        override fun getItemCount() = items.size

        fun update(newItems: List<String>) {
            items = newItems
            notifyDataSetChanged()
        }
    }
}
