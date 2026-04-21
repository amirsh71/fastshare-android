package com.amirsh71.fastshare.storage

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Single source of truth for persisted settings.
 * Uses SharedPreferences so values are accessible synchronously from
 * both the UI and background WorkManager workers.
 */
class PreferencesManager private constructor(context: Context) {

    companion object {
        private const val PREFS_NAME = "fastshare_prefs"
        const val KEY_MAC_URL    = "mac_url"
        const val KEY_AUTH_TOKEN = "auth_token"
        const val KEY_FOLDERS    = "folders"

        @Volatile
        private var INSTANCE: PreferencesManager? = null

        fun getInstance(context: Context): PreferencesManager =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: PreferencesManager(context.applicationContext)
                    .also { INSTANCE = it }
            }
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ── Connection ──────────────────────────────────────────────────────────

    var macUrl: String
        get() = prefs.getString(KEY_MAC_URL, "") ?: ""
        set(value) { prefs.edit().putString(KEY_MAC_URL, value).apply() }

    var authToken: String
        get() = prefs.getString(KEY_AUTH_TOKEN, "") ?: ""
        set(value) { prefs.edit().putString(KEY_AUTH_TOKEN, value).apply() }

    // ── Destination folders ─────────────────────────────────────────────────
    // Stored as a JSON array of "displayName|serverId" strings.

    var folders: List<Folder>
        get() {
            val json = prefs.getString(KEY_FOLDERS, "[]") ?: "[]"
            return try {
                val arr = JSONArray(json)
                (0 until arr.length()).map { i ->
                    val raw   = arr.getString(i)
                    val parts = raw.split("|", limit = 2)
                    Folder(
                        name = parts.getOrElse(0) { "Folder $i" },
                        id   = parts.getOrElse(1) { "folder_$i" }
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { arr.put("${it.name}|${it.id}") }
            prefs.edit().putString(KEY_FOLDERS, arr.toString()).apply()
        }

    fun isConfigured(): Boolean =
        macUrl.isNotBlank() && authToken.isNotBlank()

    // ── Data model ──────────────────────────────────────────────────────────

    data class Folder(
        /** Label shown in the UI (e.g. "Desktop") */
        val name: String,
        /** Identifier sent to the Mac server (e.g. "desktop") */
        val id: String
    )
}
