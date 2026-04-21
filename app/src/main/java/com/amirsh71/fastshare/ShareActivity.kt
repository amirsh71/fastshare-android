package com.amirsh71.fastshare

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.amirsh71.fastshare.databinding.ActivityShareBinding
import com.amirsh71.fastshare.storage.PreferencesManager
import com.amirsh71.fastshare.ui.ShareFolderAdapter
import com.amirsh71.fastshare.upload.UploadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Share-target Activity — appears in the system Share Sheet as "Fast Mac Share".
 *
 * Design:
 *  – Transparent window with a card anchored to the bottom (bottom-sheet feel).
 *  – On open: fetch available directories from GET /directories, show spinner.
 *  – User taps a folder → Toast → Activity immediately finishes → upload runs in background.
 *  – The user is back in their original app within ~1 second.
 */
class ShareActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "FastShare/Share"
    }

    private lateinit var binding: ActivityShareBinding
    private lateinit var prefs: PreferencesManager
    private var fileUris: List<Uri> = emptyList()

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityShareBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PreferencesManager.getInstance(this)

        if (!prefs.isConfigured()) {
            Toast.makeText(
                this,
                "Open Fast Share to configure your Mac first",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        fileUris = extractUris(intent)
        if (fileUris.isEmpty()) {
            finish()
            return
        }

        // Tap the dim backdrop to dismiss
        binding.dimBackground.setOnClickListener { finish() }

        fetchDirectoriesAndShowList()
    }

    // ── Intent parsing ───────────────────────────────────────────────────────

    @Suppress("DEPRECATION")
    private fun extractUris(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            listOfNotNull(uri)
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    ?: emptyList()
            } else {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM) ?: emptyList()
            }
        }
        else -> emptyList()
    }

    // ── Fetch directories from server ────────────────────────────────────────

    private fun fetchDirectoriesAndShowList() {
        showLoading(true)

        val baseUrl = prefs.macUrl.trimEnd('/')
        val directoriesUrl = "$baseUrl/directories"
        Log.d(TAG, "Fetching directories from $directoriesUrl")

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val request = Request.Builder().url(directoriesUrl).get().build()
                    val response = httpClient.newCall(request).execute()
                    val body = response.body?.string() ?: ""
                    Log.d(TAG, "GET /directories → ${response.code}  body=$body")
                    if (!response.isSuccessful) {
                        return@withContext Result.failure<List<String>>(
                            Exception("Server returned ${response.code}")
                        )
                    }
                    val json = JSONObject(body)
                    val arr  = json.getJSONArray("directories")
                    val dirs = (0 until arr.length()).map { arr.getString(it) }
                    Log.d(TAG, "Received ${dirs.size} director(y/ies): $dirs")
                    Result.success(dirs)
                } catch (e: Exception) {
                    Log.e(TAG, "fetchDirectories failed: ${e.message}", e)
                    Result.failure(e)
                }
            }

            showLoading(false)

            result.onSuccess { dirs ->
                if (dirs.isEmpty()) {
                    showError("No directories configured on the Mac server.")
                } else {
                    showDirectoryList(dirs)
                }
            }
            result.onFailure { err ->
                showError("Could not reach Mac: ${err.message}")
            }
        }
    }

    private fun showLoading(loading: Boolean) {
        binding.progressDirectories.visibility  = if (loading) View.VISIBLE else View.GONE
        binding.recyclerShareFolders.visibility = if (loading) View.GONE   else View.VISIBLE
        binding.txtDirectoryError.visibility    = View.GONE
    }

    private fun showError(message: String) {
        binding.progressDirectories.visibility  = View.GONE
        binding.recyclerShareFolders.visibility = View.GONE
        binding.txtDirectoryError.visibility    = View.VISIBLE
        binding.txtDirectoryError.text          = message
    }

    private fun showDirectoryList(dirs: List<String>) {
        // The server returns plain directory names (e.g. "Desktop").
        // We use the name as both the display label and the upload destination identifier.
        val folders = dirs.map { PreferencesManager.Folder(name = it, id = it) }
        val adapter = ShareFolderAdapter(folders) { folder ->
            onFolderSelected(folder)
        }
        binding.recyclerShareFolders.apply {
            layoutManager = LinearLayoutManager(this@ShareActivity)
            this.adapter  = adapter
            visibility    = View.VISIBLE
        }
    }

    // ── Core: copy to cache → enqueue upload → dismiss ───────────────────────

    private fun onFolderSelected(folder: PreferencesManager.Folder) {
        Log.d(TAG, "Folder selected: '${folder.name}', ${fileUris.size} URI(s) to process")
        Toast.makeText(this, "Preparing to send to ${folder.name}…", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val cachedPaths = withContext(Dispatchers.IO) {
                fileUris.mapIndexed { i, uri ->
                    Log.d(TAG, "Processing URI [$i]: $uri  (scheme=${uri.scheme})")
                    cacheUri(uri)
                }.also { results ->
                    val failed = results.count { it == null }
                    if (failed > 0) Log.e(TAG, "$failed of ${fileUris.size} URI(s) failed to cache")
                }.filterNotNull()
            }

            if (cachedPaths.isEmpty()) {
                Log.e(TAG, "All URIs failed to cache — aborting upload")
                Toast.makeText(this@ShareActivity, "Could not read the shared file(s)", Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }

            Log.d(TAG, "All ${cachedPaths.size} file(s) cached OK — enqueuing upload to '${folder.name}'")
            enqueueUpload(folder, cachedPaths)
            finish()
        }
    }

    /**
     * Copies a content:// URI into [cacheDir]/fastshare_pending/ and returns
     * the absolute path, or null if the copy fails.
     */
    private fun cacheUri(uri: Uri): String? {
        return try {
            val mimeType = contentResolver.getType(uri) ?: "unknown"
            val fileName = resolveFileName(uri)
            Log.d(TAG, "  cacheUri: mimeType=$mimeType  resolvedName=$fileName")

            val dir = File(cacheDir, "fastshare_pending").also { it.mkdirs() }
            val dest = File(dir, "${System.currentTimeMillis()}_$fileName")

            val stream = contentResolver.openInputStream(uri)
            if (stream == null) {
                Log.e(TAG, "  cacheUri: openInputStream returned null for $uri — provider refused or URI expired")
                return null
            }

            val bytesCopied = stream.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }

            Log.d(TAG, "  cacheUri: wrote ${bytesCopied}B → ${dest.absolutePath}")

            if (!dest.exists() || dest.length() == 0L) {
                Log.e(TAG, "  cacheUri: dest file missing or empty after copy — disk full?")
                return null
            }

            dest.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "  cacheUri: exception for $uri — ${e.javaClass.simpleName}: ${e.message}", e)
            null
        }
    }

    private fun resolveFileName(uri: Uri): String {
        if (uri.scheme == "content") {
            contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        Log.d(TAG, "  resolveFileName: DISPLAY_NAME=$name")
                        return name
                    }
                }
            }
            Log.w(TAG, "  resolveFileName: DISPLAY_NAME column not found for $uri, falling back to lastPathSegment")
        }
        return uri.lastPathSegment ?: "file_${System.currentTimeMillis()}"
    }

    private fun enqueueUpload(folder: PreferencesManager.Folder, localPaths: List<String>) {
        val inputData = Data.Builder()
            .putStringArray(UploadWorker.KEY_FILE_PATHS, localPaths.toTypedArray())
            .putString(UploadWorker.KEY_FOLDER_ID,       folder.id)
            .putString(UploadWorker.KEY_FOLDER_NAME,     folder.name)
            .build()

        WorkManager.getInstance(this)
            .enqueue(OneTimeWorkRequestBuilder<UploadWorker>().setInputData(inputData).build())
    }
}
