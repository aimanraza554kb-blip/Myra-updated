package com.myra.assistant.util

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Cloud updates: every push to the GitHub repo builds the APK in GitHub
 * Actions and publishes it to one fixed release. The app reads the tiny
 * version.json from that same release, compares its build number with
 * the installed one, and can download + open the installer for the new
 * APK — no manual APK hunting ever again.
 */
object UpdateChecker {

    private const val REPO = "aimanraza554kb-blip/Myra-updated"
    private const val VERSION_URL =
        "https://github.com/$REPO/releases/download/latest/version.json"
    private const val APK_URL =
        "https://github.com/$REPO/releases/download/latest/app-debug.apk"
    private const val APK_NAME = "myra-update.apk"

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Build number of the newest cloud build, or null if unreachable. */
    fun latestBuild(): Int? = try {
        val req = Request.Builder().url(VERSION_URL).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null
            else JSONObject(resp.body?.string().orEmpty()).optInt("build", -1)
                .takeIf { it > 0 }
        }
    } catch (e: Exception) {
        null
    }

    /** Build number (versionCode) of the app currently installed. */
    fun installedBuild(context: Context): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        PackageInfoCompat.getLongVersionCode(info).toInt()
    } catch (e: Exception) {
        1
    }

    /**
     * Download the latest APK with the system DownloadManager; when the
     * download finishes, open the package installer automatically.
     */
    fun downloadUpdate(context: Context) {
        val appContext = context.applicationContext
        val target = File(
            appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            APK_NAME
        )
        if (target.exists()) target.delete()

        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(APK_URL))
            .setTitle("MYRA update")
            .setDescription("Naya version download ho raha hai…")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(
                appContext, Environment.DIRECTORY_DOWNLOADS, APK_NAME
            )
            .setMimeType("application/vnd.android.package-archive")
        val downloadId = dm.enqueue(request)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != downloadId) return
                try {
                    appContext.unregisterReceiver(this)
                } catch (e: Exception) {
                    // already unregistered
                }
                openInstaller(appContext, target)
            }
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun openInstaller(context: Context, apk: File) {
        if (!apk.exists()) return
        try {
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", apk
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK
                )
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            // If the installer cannot open, the downloaded APK still sits
            // in the app's Download folder for a manual tap.
        }
    }
}
