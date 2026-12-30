package com.example.keepnotes.ui.store

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.keepnotes.R
import com.example.keepnotes.databinding.ActivityMyAppsBinding
import com.example.keepnotes.utils.CrashLogger
import com.example.keepnotes.utils.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class MyAppsActivity : AppCompatActivity() {

    data class StoreApp(
        val name: String,
        val description: String,
        val version: String,
        val apkUrl: String,
        val apkName: String,
        val isInstalled: Boolean
    )

    companion object {
        private const val REPOS_URL = "https://api.github.com/users/edizdar/repos?per_page=100&sort=updated"
        private const val CACHE_FILE = "my_apps_cache.json"
        private const val CACHE_TTL_MS = 4L * 60L * 60L * 1000L
    }

    private lateinit var binding: ActivityMyAppsBinding
    private lateinit var adapter: StoreAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMyAppsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnRefresh.setOnClickListener { loadApps(forceRefresh = true) }

        adapter = StoreAdapter { app ->
            lifecycleScope.launch {
                UpdateManager.downloadAndInstallApk(this@MyAppsActivity, app.apkUrl, app.apkName)
            }
        }
        binding.rvApps.layoutManager = LinearLayoutManager(this)
        binding.rvApps.adapter = adapter

        loadApps(forceRefresh = false)
    }

    private fun loadApps(forceRefresh: Boolean) {
        binding.progressBar.visibility = View.VISIBLE
        binding.tvStatus.visibility = View.GONE

        lifecycleScope.launch {
            val cached = readCache()
            val cacheFresh = cached != null && (System.currentTimeMillis() - cached.first) < CACHE_TTL_MS
            if (!forceRefresh && cacheFresh) {
                showApps(cached!!.second)
                return@launch
            }

            val remote = fetchAndroidAppsFromGitHub()
            if (remote != null) {
                writeCache(remote)
                showApps(remote)
            } else if (cached != null) {
                showApps(cached.second)
                Toast.makeText(this@MyAppsActivity, R.string.store_offline_cached, Toast.LENGTH_SHORT).show()
            } else {
                binding.progressBar.visibility = View.GONE
                binding.tvStatus.text = getString(R.string.store_load_error)
                binding.tvStatus.visibility = View.VISIBLE
            }
        }
    }

    private fun showApps(apps: List<StoreApp>) {
        binding.progressBar.visibility = View.GONE
        adapter.submit(apps)
        if (apps.isEmpty()) {
            binding.tvStatus.text = getString(R.string.store_empty)
            binding.tvStatus.visibility = View.VISIBLE
        } else {
            binding.tvStatus.visibility = View.GONE
        }
    }

    private fun readCache(): Pair<Long, List<StoreApp>>? {
        return try {
            val file = File(filesDir, CACHE_FILE)
            if (!file.exists()) return null
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val ts = root.optLong("timestamp", 0L)
            val arr = root.optJSONArray("apps") ?: return null
            val list = mutableListOf<StoreApp>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "")
                list.add(
                    StoreApp(
                        name = name,
                        description = obj.optString("description", ""),
                        version = obj.optString("version", ""),
                        apkUrl = obj.optString("apkUrl", ""),
                        apkName = obj.optString("apkName", ""),
                        isInstalled = name.equals("KeepNotes", ignoreCase = true)
                    )
                )
            }
            ts to list
        } catch (_: Exception) {
            null
        }
    }

    private fun writeCache(apps: List<StoreApp>) {
        try {
            val arr = JSONArray()
            apps.forEach { app ->
                arr.put(JSONObject().apply {
                    put("name", app.name)
                    put("description", app.description)
                    put("version", app.version)
                    put("apkUrl", app.apkUrl)
                    put("apkName", app.apkName)
                })
            }
            val root = JSONObject().apply {
                put("timestamp", System.currentTimeMillis())
                put("apps", arr)
            }
            File(filesDir, CACHE_FILE).writeText(root.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private suspend fun fetchAndroidAppsFromGitHub(): List<StoreApp>? = withContext(Dispatchers.IO) {
        val currentVersion = UpdateManager.getCurrentVersion(this@MyAppsActivity)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(REPOS_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "KeepNotes-Android/$currentVersion")
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            val code = conn.responseCode
            if (code == 403 || code == 429 || code !in 200..299) {
                return@withContext null
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val repos = JSONArray(body)
            val result = mutableListOf<StoreApp>()

            for (i in 0 until repos.length()) {
                val repo = repos.optJSONObject(i) ?: continue
                if (repo.optBoolean("fork", false) || repo.optBoolean("archived", false)) continue
                val repoName = repo.optString("name", "")
                if (repoName.isBlank()) continue
                val desc = if (repo.isNull("description")) "" else repo.optString("description", "")
                val (release, rateLimited) = fetchAndroidAssetForRepo(repoName, currentVersion)
                if (rateLimited) break
                if (release != null) {
                    result.add(
                        StoreApp(
                            name = repoName,
                            description = desc,
                            version = release.first,
                            apkUrl = release.second,
                            apkName = release.third,
                            isInstalled = repoName.equals("KeepNotes", ignoreCase = true)
                        )
                    )
                }
            }
            result.sortedByDescending { it.isInstalled }
        } catch (e: Exception) {
            CrashLogger.logError(this@MyAppsActivity, "MyAppsFetch", e)
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchAndroidAssetForRepo(
        repoName: String,
        currentVersion: String
    ): Pair<Triple<String, String, String>?, Boolean> {
        var conn: HttpURLConnection? = null
        return try {
            val url = "https://api.github.com/repos/edizdar/$repoName/releases"
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "KeepNotes-Android/$currentVersion")
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            val code = conn.responseCode
            if (code == 403 || code == 429) return null to true
            if (code !in 200..299) return null to false
            val arr = JSONArray(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            var best: Triple<String, String, String>? = null
            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) continue
                val tag = rel.optString("tag_name", "").removePrefix("v").removePrefix("V")
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        val dlUrl = asset.optString("browser_download_url", "")
                        if (dlUrl.isNotBlank()) {
                            if (best == null || UpdateManager.compareVersions(tag, best.first) > 0) {
                                best = Triple(tag, dlUrl, name)
                            }
                        }
                        break
                    }
                }
            }
            best to false
        } catch (_: Exception) {
            null to false
        } finally {
            conn?.disconnect()
        }
    }

    private class StoreAdapter(
        private val onDownload: (StoreApp) -> Unit
    ) : RecyclerView.Adapter<StoreAdapter.ViewHolder>() {
        private var items: List<StoreApp> = emptyList()

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvAppName)
            val tvVersion: TextView = view.findViewById(R.id.tvAppVersion)
            val tvDesc: TextView = view.findViewById(R.id.tvAppDesc)
            val btnAction: Button = view.findViewById(R.id.btnAppAction)
        }

        fun submit(newItems: List<StoreApp>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app_store, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val app = items[position]
            val ctx = holder.itemView.context
            holder.tvName.text = app.name
            holder.tvVersion.text = "v${app.version}"
            holder.tvDesc.text = app.description.ifBlank { ctx.getString(R.string.store_no_description) }
            if (app.isInstalled) {
                holder.btnAction.text = ctx.getString(R.string.store_installed)
                holder.btnAction.isEnabled = false
            } else {
                holder.btnAction.text = ctx.getString(R.string.store_download)
                holder.btnAction.isEnabled = true
                holder.btnAction.setOnClickListener { onDownload(app) }
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
