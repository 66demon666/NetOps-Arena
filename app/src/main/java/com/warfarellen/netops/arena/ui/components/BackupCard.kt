package com.warfarellen.netops.arena.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.AppBackup
import com.warfarellen.netops.arena.data.InvalidBackupException
import com.warfarellen.netops.arena.data.NewerBackupException
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Settings card that saves all data to a file and loads it back (see [AppBackup]). */
@Composable
fun BackupCard() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busyText by remember { mutableStateOf<Int?>(null) }
    var resultText by remember { mutableStateOf<Int?>(null) }
    var toLoad by remember { mutableStateOf<Uri?>(null) }
    var loaded by remember { mutableStateOf(false) }

    fun run(busy: Int, failed: Int, action: suspend (AppBackup) -> Unit) {
        busyText = busy
        resultText = null
        scope.launch {
            try {
                action(AppBackup(context, NetOpsDatabase.getInstance(context), AiConfigStore(context)))
            } catch (e: CancellationException) {
                throw e
            } catch (_: InvalidBackupException) {
                resultText = R.string.backup_invalid
            } catch (_: NewerBackupException) {
                resultText = R.string.backup_newer
            } catch (e: Exception) {
                android.util.Log.e("BackupCard", "Backup operation failed", e)
                resultText = failed
            } finally {
                busyText = null
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) run(R.string.backup_saving, R.string.backup_save_failed) { backup ->
            backup.export(checkNotNull(context.contentResolver.openOutputStream(uri, "wt")))
            resultText = R.string.backup_saved
        }
    }
    val loadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> toLoad = uri }

    BlueprintCollapsibleCard(
        title = stringResource(R.string.backup_title),
        subtitle = stringResource(R.string.backup_subtitle),
        icon = Icons.Rounded.Storage,
        testTag = "profile_backup_collapsible"
    ) {
        Text(
            stringResource(R.string.backup_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { saveLauncher.launch("netops-arena-${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())}.zip") },
            enabled = busyText == null,
            modifier = Modifier.fillMaxWidth().testTag("backup_save")
        ) { Text(stringResource(R.string.backup_save)) }
        OutlinedButton(
            // Some file managers report a zip under another type, so every file can be picked and is checked on load.
            onClick = { loadLauncher.launch(arrayOf("*/*")) },
            enabled = busyText == null,
            modifier = Modifier.fillMaxWidth().testTag("backup_load")
        ) { Text(stringResource(R.string.backup_load)) }
        if (busyText != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        (busyText ?: resultText)?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
    }

    toLoad?.let { uri ->
        AlertDialog(
            onDismissRequest = { toLoad = null },
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = { Text(stringResource(R.string.backup_confirm_text)) },
            confirmButton = {
                Button(onClick = {
                    toLoad = null
                    run(R.string.backup_loading, R.string.backup_load_failed) { backup ->
                        backup.import(checkNotNull(context.contentResolver.openInputStream(uri)))
                        loaded = true
                    }
                }) { Text(stringResource(R.string.backup_confirm)) }
            },
            dismissButton = { TextButton(onClick = { toLoad = null }) { Text(stringResource(R.string.backup_cancel)) } }
        )
    }

    if (loaded) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.backup_done_title)) },
            text = { Text(stringResource(R.string.backup_done_text)) },
            confirmButton = { Button(onClick = { restartApp(context) }) { Text(stringResource(R.string.backup_restart)) } }
        )
    }
}

/** A fresh process is the simplest way to drop everything the ViewModel remembers from the old data. */
private fun restartApp(context: Context) {
    val component = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)?.component)
    context.startActivity(Intent.makeRestartActivityTask(component))
    Runtime.getRuntime().exit(0)
}
