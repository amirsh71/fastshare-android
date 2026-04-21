package com.amirsh71.fastshare

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.amirsh71.fastshare.databinding.ActivityMainBinding
import com.amirsh71.fastshare.storage.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Settings / configuration screen.
 * Shown as the launcher entry point (has MAIN + LAUNCHER intent-filter).
 *
 * The user enters:
 *  – Mac base URL (e.g. http://amirs-macbook.local:8080)
 *  – Bearer auth token
 *  – One or more named destination folders
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PreferencesManager

    // Runtime notification permission (Android 13+)
    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result ignored — notifications are optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PreferencesManager.getInstance(this)

        loadPersistedSettings()
        setupClickListeners()
        requestNotificationPermissionIfNeeded()
    }

    // ── Permissions ───────────────────────────────────────────────────────────

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // ── Setup ─────────────────────────────────────────────────────────────────

    private fun loadPersistedSettings() {
        binding.editMacUrl.setText(prefs.macUrl)
        binding.editAuthToken.setText(prefs.authToken)
    }

    private fun setupClickListeners() {
        binding.btnSave.setOnClickListener           { saveSettings() }
        binding.btnTestConnection.setOnClickListener { testConnection() }
    }

    // ── Health check ─────────────────────────────────────────────────────────

    private fun testConnection() {
        val url = binding.editMacUrl.text.toString().trim()
        if (url.isEmpty()) {
            binding.tilMacUrl.error = "Enter a server URL first"
            return
        }
        binding.tilMacUrl.error = null

        // Show loading state
        binding.btnTestConnection.isEnabled = false
        binding.txtConnectionStatus.visibility = View.VISIBLE
        binding.txtConnectionStatus.text = "Checking…"
        binding.txtConnectionStatus.setTextColor(Color.parseColor("#9E9E9E"))

        val healthUrl = url.trimEnd('/') + "/health"

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val client = OkHttpClient.Builder()
                        .connectTimeout(5, TimeUnit.SECONDS)
                        .readTimeout(5, TimeUnit.SECONDS)
                        .build()
                    val response = client.newCall(
                        Request.Builder().url(healthUrl).get().build()
                    ).execute()
                    val code = response.code
                    val body = response.body?.string() ?: ""
                    response.close()
                    if (code == 200 && body.contains("ok")) "ok" else "http_$code"
                } catch (e: Exception) {
                    "error:${e.message}"
                }
            }

            // Back on main thread — update UI
            binding.btnTestConnection.isEnabled = true
            if (result == "ok") {
                binding.txtConnectionStatus.text = "✓  Connected"
                binding.txtConnectionStatus.setTextColor(Color.parseColor("#4CAF50"))
            } else {
                val detail = when {
                    result.startsWith("http_") -> "Server returned ${result.removePrefix("http_")}"
                    result.startsWith("error:") -> result.removePrefix("error:")
                    else -> "Unexpected response"
                }
                binding.txtConnectionStatus.text = "✗  $detail"
                binding.txtConnectionStatus.setTextColor(Color.parseColor("#F44336"))
            }
        }
    }

    // ── Actions ──────────────────────────────────────────────────────────────

    private fun saveSettings() {
        val url   = binding.editMacUrl.text.toString().trim()
        val token = binding.editAuthToken.text.toString().trim()

        if (url.isEmpty()) {
            binding.tilMacUrl.error = "Required"
            return
        } else {
            binding.tilMacUrl.error = null
        }

        if (token.isEmpty()) {
            binding.tilAuthToken.error = "Required"
            return
        } else {
            binding.tilAuthToken.error = null
        }

        prefs.macUrl    = url
        prefs.authToken = token
        Toast.makeText(this, "Settings saved ✓", Toast.LENGTH_SHORT).show()
    }

}
