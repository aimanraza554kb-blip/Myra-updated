package com.myra.assistant.util

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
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
 * version.json from that same release and compares its build number with
 * the installed one. Downloads run through the system DownloadManager,
 * but progress and the Install action live INSIDE the app (the update
 * dialog polls the download and offers its own Install button) — no
 * reliance on the download notification or a broadcast receiver.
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

    /** Where the update APK lands on disk. */
    fun downloadedApk(context: Context): File = File(
        context.applicationContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
        APK_NAME
    )

    /**
     * Start downloading the latest APK in the background.
     * Returns the DownloadManager id so the UI can poll progress.
     */
    fun downloadUpdate(context: Context): Long {
        val appContext = context.applicationContext
        val target = downloadedApk(appContext)
        if (target.exists()) target.delete()

        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(APK_URL))
            .setTitle("MYRA update")
            .setDescription("Downloading the new version…")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(
                appContext, Environment.DIRECTORY_DOWNLOADS, APK_NAME
            )
            .setMimeType("application/vnd.android.package-archive")
        return dm.enqueue(request)
    }

    /** Snapshot of an in-progress download, or null if the id is unknown. */
    data class DlStatus(val status: Int, val downloaded: Long, val total: Long)

    fun downloadStatus(context: Context, downloadId: Long): DlStatus? = try {
        val dm = context.applicationContext
            .getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { c ->
            if (!c.moveToFirst()) null
            else DlStatus(
                status = c.getInt(
                    c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                ),
                downloaded = c.getLong(
                    c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                ),
                total = c.getLong(
                    c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                )
            )
        }
    } catch (e: Exception) {
        null
    }

    /** Open the system installer for the downloaded APK. */
    fun openInstaller(context: Context) {
        val apk = downloadedApk(context)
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
            // Installer could not open — the dialog keeps its Install
            // button so the user can retry with the app in foreground.
        }
    }
}
