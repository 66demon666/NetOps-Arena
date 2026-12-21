package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.podcast.PodcastController
import com.example.podcast.PodcastEpisode

/**
 * Returns a function that plays episodes; on Android 13+ it first asks (once) for the notification
 * permission so the player controls show in the shade and on the lock screen. Playback starts either way.
 */
@Composable
fun rememberPodcastStarter(): (List<PodcastEpisode>) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<List<PodcastEpisode>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.let { PodcastController.play(context, it) }
        pending = null
    }
    return { episodes ->
        if (episodes.isNotEmpty()) {
            val needAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (needAsk) {
                pending = episodes
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                PodcastController.play(context, episodes)
            }
        }
    }
}

/** Mini player above the navigation bar; tap to expand speed and the queue. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PodcastMiniPlayer(modifier: Modifier = Modifier) {
    val st by PodcastController.state.collectAsStateWithLifecycle()
    if (!st.isActive) return
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val ep = st.current
    Surface(
        modifier = modifier.fillMaxWidth().testTag("podcast_player"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LinearProgressIndicator(
                progress = { st.episodeProgress },
                modifier = Modifier.fillMaxWidth(),
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(ep?.title.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when (st.voice) {
                            PodcastController.Voice.INITIALISING -> stringResource(R.string.podcast_preparing)
                            PodcastController.Voice.NO_RUSSIAN_VOICE -> stringResource(R.string.podcast_no_voice)
                            PodcastController.Voice.NO_ENGINE -> stringResource(R.string.podcast_no_engine)
                            PodcastController.Voice.READY -> "${ep?.topicTitle.orEmpty()} • ${st.index + 1}/${st.queue.size}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (st.voice == PodcastController.Voice.READY || st.voice == PodcastController.Voice.INITIALISING)
                            MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { PodcastController.previous() }) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.podcast_prev)) }
                IconButton(onClick = { PodcastController.toggle() }, modifier = Modifier.testTag("podcast_toggle")) {
                    Icon(if (st.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (st.isPlaying) R.string.podcast_pause else R.string.podcast_play))
                }
                IconButton(onClick = { PodcastController.next() }) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.podcast_next)) }
                IconButton(onClick = { PodcastController.stop() }) { Icon(Icons.Rounded.Close, stringResource(R.string.podcast_close)) }
            }
            if (st.voice == PodcastController.Voice.NO_RUSSIAN_VOICE || st.voice == PodcastController.Voice.NO_ENGINE) {
                VoiceHelp(st)
            }
            if (expanded) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.8f, 1.0f, 1.2f, 1.5f).forEach { sp ->
                            FilterChip(
                                selected = st.speed == sp,
                                onClick = { PodcastController.setSpeed(sp) },
                                label = { Text(stringResource(R.string.podcast_speed, sp.toString().removeSuffix(".0"))) }
                            )
                        }
                        FilterChip(selected = false, onClick = { PodcastController.replayPart() }, label = { Text(stringResource(R.string.podcast_replay)) }, leadingIcon = { Icon(Icons.Rounded.Replay, null, Modifier.size(16.dp)) })
                    }
                    Text(
                        stringResource(R.string.podcast_queue, (st.queue.size - st.index - 1).coerceAtLeast(0), st.remainingMinutes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    st.queue.forEachIndexed { i, e ->
                        Text(
                            "${i + 1}. ${e.topicTitle}: ${e.title} • ${stringResource(R.string.podcast_minutes, e.minutes)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (i == st.index) FontWeight.Bold else FontWeight.Normal,
                            color = if (i < st.index) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().clickable { PodcastController.jumpTo(i) }.padding(vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Starts the first of [intents] the device can open. */
private fun android.content.Context.startFirst(intents: List<android.content.Intent>) {
    for (i in intents) if (runCatching { startActivity(i) }.isSuccess) return
}

/** What to do when the speech engine has no Russian voice: download it, open settings, or switch engine. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceHelp(st: PodcastController.State) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when {
                st.voice == PodcastController.Voice.NO_ENGINE -> stringResource(R.string.podcast_help_no_engine)
                st.voiceNeedsDownload -> stringResource(R.string.podcast_help_download)
                else -> stringResource(R.string.podcast_help_unsupported, engineLabel(st))
            },
            style = MaterialTheme.typography.bodySmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (st.voiceNeedsDownload) {
                androidx.compose.material3.AssistChip(
                    onClick = { context.startFirst(PodcastController.voiceDataIntents()) },
                    label = { Text(stringResource(R.string.podcast_install_voice)) },
                    modifier = Modifier.testTag("podcast_install_voice")
                )
            }
            androidx.compose.material3.AssistChip(
                onClick = { context.startFirst(PodcastController.ttsSettingsIntents()) },
                label = { Text(stringResource(R.string.podcast_open_tts_settings)) },
                modifier = Modifier.testTag("podcast_tts_settings")
            )
            androidx.compose.material3.AssistChip(
                onClick = { PodcastController.recheck() },
                label = { Text(stringResource(R.string.podcast_recheck)) },
                leadingIcon = { Icon(Icons.Rounded.Replay, null, Modifier.size(16.dp)) },
                modifier = Modifier.testTag("podcast_recheck")
            )
        }
        if (st.engines.size > 1) {
            Text(stringResource(R.string.podcast_engine_pick), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                st.engines.forEach { e ->
                    FilterChip(
                        selected = e.packageName == st.engine,
                        onClick = { PodcastController.useEngine(e.packageName) },
                        label = { Text(e.label) }
                    )
                }
            }
        }
    }
}

private fun engineLabel(st: PodcastController.State): String =
    st.engines.firstOrNull { it.packageName == st.engine }?.label ?: st.engine.ifBlank { "—" }
