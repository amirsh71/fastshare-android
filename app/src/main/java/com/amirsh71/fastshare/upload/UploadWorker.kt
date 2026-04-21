package com.amirsh71.fastshare.upload

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.amirsh71.fastshare.R
import com.amirsh71.fastshare.storage.PreferencesManager
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker that uploads one or more files to the Mac server.
 *
 * Input: local file paths copied into the app cache by ShareActivity.
 * After a successful upload the cache file is deleted.
 * Files are streamed via [StreamingRequestBody] — no in-memory loading.
 */
class UploadWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_FILE_PATHS  = "file_paths"   // replaces old KEY_FILE_URIS
        const val KEY_FOLDER_ID   = "folder_id"
        const val KEY_FOLDER_NAME = "folder_name"

        private const val TAG        = "FastShare/Worker"
        private const val CHANNEL_ID = "fastshare_upload"
        private const val NOTIF_ID   = 1001
    }

    private val prefs by lazy { PreferencesManager.getInstance(appContext) }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(0,  TimeUnit.SECONDS)   // no timeout for large uploads
            .readTimeout(60,  TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Authorization", "Bearer ${prefs.authToken}")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    override suspend fun doWork(): Result {
        val filePaths  = inputData.getStringArray(KEY_FILE_PATHS)  ?: run {
            Log.e(TAG, "No file paths in input data — aborting")
            return Result.failure()
        }
        val folderId   = inputData.getString(KEY_FOLDER_ID) ?: run {
            Log.e(TAG, "No folder ID in input data — aborting")
            return Result.failure()
        }
        val folderName = inputData.getString(KEY_FOLDER_NAME) ?: folderId
        val baseUrl    = prefs.macUrl.trimEnd('/')

        Log.d(TAG, "Starting upload of ${filePaths.size} file(s) to folder '$folderId' at $baseUrl")

        var allSucceeded = true
        for (path in filePaths) {
            val success = uploadFile(File(path), folderId, baseUrl)
            if (!success) allSucceeded = false
        }

        showResultNotification(folderName, allSucceeded)
        return if (allSucceeded) Result.success() else Result.failure()
    }

    private fun uploadFile(file: File, folderId: String, baseUrl: String): Boolean {
        if (!file.exists()) {
            Log.e(TAG, "Cache file missing: ${file.absolutePath}")
            return false
        }

        return try {
            val mimeType = "application/octet-stream"

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("destination", folderId)
                .addFormDataPart(
                    "file",
                    file.name.replaceFirst(Regex("^\\d+_"), ""), // strip timestamp prefix
                    StreamingRequestBody(file.inputStream(), mimeType.toMediaTypeOrNull())
                )
                .build()

            val request = Request.Builder()
                .url("$baseUrl/upload")
                .post(body)
                .build()

            Log.d(TAG, "POST $baseUrl/upload  file=${file.name}  size=${file.length()}B")

            val success = client.newCall(request).execute().use { response ->
                Log.d(TAG, "Response: ${response.code} ${response.message}")
                if (!response.isSuccessful) {
                    Log.e(TAG, "Upload failed: HTTP ${response.code}  body=${response.body?.string()}")
                }
                response.isSuccessful
            }

            if (success) {
                file.delete() // clean up cache
                Log.d(TAG, "Cache file deleted: ${file.name}")
            }
            success
        } catch (e: Exception) {
            Log.e(TAG, "Upload exception for ${file.name}: ${e.message}", e)
            false
        }
    }

    // ── Notifications ────────────────────────────────────────────────────────

    private fun showResultNotification(folderName: String, success: Boolean) {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE)
                 as NotificationManager

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Upload Status",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)

        val notif = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_upload_status)
            .setContentTitle(if (success) "Sent to $folderName ✓" else "Upload failed")
            .setContentText(
                if (success) "Your file was transferred successfully."
                else "Could not reach the Mac. Check your network and settings."
            )
            .setAutoCancel(true)
            .build()

        nm.notify(NOTIF_ID, notif)
    }
}
