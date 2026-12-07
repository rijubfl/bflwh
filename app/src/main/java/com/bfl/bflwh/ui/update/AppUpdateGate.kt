package com.bfl.bflwh.ui.update

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bfl.bflwh.BuildConfig
import com.bfl.bflwh.data.update.AppUpdater
import com.bfl.bflwh.data.update.UpdateInfo
import com.bfl.bflwh.ui.theme.BflButtonYellow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

private sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Ready(val info: UpdateInfo, val apk: File) : UpdateState
    data class Failed(val info: UpdateInfo, val message: String) : UpdateState
}

/** Re-check the server at most this often while the app keeps coming back to the foreground. */
private const val RECHECK_INTERVAL_MS = 60 * 60 * 1000L

/** Checks for a newer APK on launch / resume and walks the user through download + install. */
@Composable
fun AppUpdateGate() {
    if (!AppUpdater.isConfigured) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.None) }
    var lastCheck by remember { mutableStateOf(0L) }
    var dismissedVersion by remember { mutableStateOf(0) }
    var checkJob by remember { mutableStateOf<Job?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    fun tryInstall(info: UpdateInfo, apk: File) {
        if (AppUpdater.canInstall(context)) {
            AppUpdater.install(context, apk)
        } else {
            AppUpdater.openInstallPermissionSettings(context)
        }
        state = UpdateState.Ready(info, apk)
    }

    fun startDownload(info: UpdateInfo) {
        state = UpdateState.Downloading(info, 0f)
        downloadJob = scope.launch {
            try {
                val apk = AppUpdater.download(context, info) { p ->
                    state = UpdateState.Downloading(info, p)
                }
                tryInstall(info, apk)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                state = UpdateState.Failed(info, t.message ?: "Download failed")
            }
        }
    }

    LifecycleResumeEffect(Unit) {
        // After the settings screen / a cancelled install, the dialog's Install button retries.
        if (state is UpdateState.None &&
            SystemClock.elapsedRealtime() - lastCheck > RECHECK_INTERVAL_MS &&
            checkJob?.isActive != true
        ) {
            lastCheck = SystemClock.elapsedRealtime()
            checkJob = scope.launch {
                val info = runCatching { AppUpdater.check() }.getOrNull()
                if (info != null && state is UpdateState.None &&
                    (info.mandatory || info.versionCode != dismissedVersion)
                ) {
                    state = UpdateState.Available(info)
                }
            }
        }
        onPauseOrDispose { }
    }

    val s = state
    if (s is UpdateState.None) return
    val info = when (s) {
        is UpdateState.Available -> s.info
        is UpdateState.Downloading -> s.info
        is UpdateState.Ready -> s.info
        is UpdateState.Failed -> s.info
        UpdateState.None -> return
    }
    val canLater = !info.mandatory && s !is UpdateState.Downloading

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("Update available") },
        text = {
            Column {
                Text("Version ${info.versionName} is available (installed: ${BuildConfig.VERSION_NAME}).")
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(info.notes, style = MaterialTheme.typography.bodySmall)
                }
                when (s) {
                    is UpdateState.Downloading -> {
                        Spacer(Modifier.height(16.dp))
                        if (s.progress < 0f) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                            Text("Downloading… ${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is UpdateState.Ready -> {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (AppUpdater.canInstall(context)) "Downloaded. Tap Install to finish."
                            else "Allow \"Install unknown apps\" for BFL Warehouse, then come back and tap Install.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is UpdateState.Failed -> {
                        Spacer(Modifier.height(8.dp))
                        Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            val colors = ButtonDefaults.buttonColors(containerColor = BflButtonYellow, contentColor = Color.Black)
            when (s) {
                is UpdateState.Available -> Button(onClick = { startDownload(info) }, colors = colors) { Text("Update now") }
                is UpdateState.Failed -> Button(onClick = { startDownload(info) }, colors = colors) { Text("Retry") }
                is UpdateState.Ready -> Button(onClick = { tryInstall(info, s.apk) }, colors = colors) { Text("Install") }
                is UpdateState.Downloading -> TextButton(onClick = {
                    downloadJob?.cancel()
                    state = UpdateState.Available(info)
                }) { Text("Cancel") }
                UpdateState.None -> Unit
            }
        },
        dismissButton = if (canLater) {
            {
                TextButton(onClick = {
                    dismissedVersion = info.versionCode
                    state = UpdateState.None
                }) { Text("Later") }
            }
        } else null,
    )
}
