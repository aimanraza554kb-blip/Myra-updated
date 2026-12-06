package com.myra.assistant.ui.components

import android.app.DownloadManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myra.assistant.util.UpdateChecker
import kotlinx.coroutines.delay

private sealed interface Phase {
    data object Ready : Phase
    data class Downloading(val fraction: Float) : Phase
    data object Done : Phase
    data object Failed : Phase
}

/**
 * In-app update flow: Download → live progress → Install button, all
 * inside the app. When the download finishes, the installer is opened
 * automatically once, and the Install button stays as a fallback.
 */
@Composable
fun UpdateDialog(latestBuild: Int, onDismiss: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    var phase by remember { mutableStateOf<Phase>(Phase.Ready) }
    var downloadId by remember { mutableStateOf(-1L) }

    // Poll the download while it runs.
    LaunchedEffect(downloadId) {
        if (downloadId < 0) return@LaunchedEffect
        while (true) {
            val st = UpdateChecker.downloadStatus(appContext, downloadId)
            when (st?.status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    phase = Phase.Done
                    UpdateChecker.openInstaller(appContext)
                    break
                }
                DownloadManager.STATUS_FAILED -> {
                    phase = Phase.Failed
                    break
                }
                DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED,
                DownloadManager.STATUS_PENDING -> {
                    val frac = if (st != null && st.total > 0) {
                        (st.downloaded.toFloat() / st.total.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    phase = Phase.Downloading(frac)
                }
                else -> {
                    phase = Phase.Failed
                    break
                }
            }
            delay(700)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (phase) {
                    Phase.Ready -> "New version available 🎉"
                    is Phase.Downloading -> "Downloading update…"
                    Phase.Done -> "Download complete ✅"
                    Phase.Failed -> "Download failed"
                }
            )
        },
        text = {
            Column {
                Text(
                    when (phase) {
                        Phase.Ready ->
                            "MYRA build $latestBuild is ready. It will download right here in the app — then just tap Install."
                        is Phase.Downloading ->
                            "Please keep the app open while the new version downloads."
                        Phase.Done ->
                            "The installer should open on its own. If it didn't, tap Install below."
                        Phase.Failed ->
                            "The download didn't finish. Check your connection and try again."
                    }
                )
                if (phase is Phase.Downloading) {
                    Spacer(Modifier.height(14.dp))
                    val frac = (phase as Phase.Downloading).fraction
                    if (frac > 0f) {
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("${(frac * 100).toInt()}%")
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            when (phase) {
                Phase.Ready, Phase.Failed -> TextButton(onClick = {
                    phase = Phase.Downloading(0f)
                    downloadId = UpdateChecker.downloadUpdate(appContext)
                }) { Text(if (phase == Phase.Failed) "Retry" else "Update now") }
                Phase.Done -> TextButton(onClick = {
                    UpdateChecker.openInstaller(appContext)
                }) { Text("Install") }
                is Phase.Downloading -> TextButton(onClick = {}) { Text("Downloading…") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (phase == Phase.Done) "Later" else "Cancel")
            }
        }
    )
}
