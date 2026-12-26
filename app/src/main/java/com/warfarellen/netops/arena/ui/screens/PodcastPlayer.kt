package com.warfarellen.netops.arena.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.podcast.PodcastController
import com.warfarellen.netops.arena.podcast.PodcastEpisode
import com.warfarellen.netops.arena.podcast.QueueProgress
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.Note
import com.warfarellen.netops.arena.ui.voice.WorkBar
import com.warfarellen.netops.arena.ui.voice.WorkRow
import com.warfarellen.netops.arena.ui.voice.originText
import com.warfarellen.netops.arena.ui.voice.workText
import com.warfarellen.netops.arena.work.AiWorkNotifications
import kotlinx.coroutines.flow.Flow

/** What to read aloud, and which episode to start from. An empty queue means that there is no theory to read. */
data class ListenRequest(val episodes: List<PodcastEpisode>, val startIndex: Int = 0)

/**
 * Plays what the screens ask for. On Android 13+ the first request also asks for notifications, which carry the player's
 * buttons on the lock screen; playing starts whatever the answer is.
 */
@Composable
fun PodcastHost(requests: Flow<ListenRequest>) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(requests) {
        requests.collect { request ->
            if (request.episodes.isEmpty()) {
                Toast.makeText(context, R.string.podcast_empty, Toast.LENGTH_SHORT).show()
                return@collect
            }
            PodcastController.play(context, request.episodes, request.startIndex)
            val prefs = context.getSharedPreferences("netops_ui", Context.MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AiWorkNotifications(context).canPost && !prefs.getBoolean(ASKED, false)) {
                prefs.edit().putBoolean(ASKED, true).apply()
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

private const val ASKED = "podcast_notifications_asked"

/** Headphones in the header of a page with theory. Turns into pause while that page is being read. */
@Composable
fun ListenButton(isThisPage: (PodcastEpisode) -> Boolean, onListen: () -> Unit, tag: String) {
    val st by PodcastController.state.collectAsStateWithLifecycle()
    val isHere = st.current?.let(isThisPage) == true
    IconButton(onClick = { if (isHere) PodcastController.toggle() else onListen() }, modifier = Modifier.testTag(tag)) {
        when {
            isHere && st.isPlaying -> Icon(Icons.Rounded.Pause, stringResource(R.string.podcast_pause))
            else -> Icon(Icons.Rounded.Headphones, stringResource(R.string.podcast_listen_page))
        }
    }
}

/** Player at the bottom of every page; a tap opens the speed and the queue. [insets] keeps it above the system bar. */
@Composable
fun PodcastMiniPlayer(
    st: PodcastController.State, modifier: Modifier = Modifier, insets: Modifier = Modifier,
    /** What of the queue is recorded, and what is being made. */
    progress: QueueProgress = QueueProgress(),
    /** Seconds until the service of the neural voice accepts requests again. */
    quotaWait: Int = 0,
    onOpenVoice: (() -> Unit)? = null
) {
    val episode = st.current ?: return
    val isNeural = st.source == PodcastController.Source.NEURAL
    val current = progress.workFor(st.index, st.part).takeIf { isNeural }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val problem = when (st.voice) {
        PodcastController.Voice.NO_VOICE_FOR_LANGUAGE -> stringResource(R.string.podcast_no_voice, st.engineLabel)
        PodcastController.Voice.NO_ENGINE -> stringResource(R.string.podcast_no_engine)
        PodcastController.Voice.FAILED -> stringResource(R.string.podcast_failed, st.engineLabel)
        else -> null
    }.takeIf { st.source == PodcastController.Source.PHONE } ?: st.neuralProblem
    Surface(
        modifier = modifier.fillMaxWidth().testTag("podcast_player"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(insets) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (st.isPreparing) WorkBar(current?.share)
            else LinearProgressIndicator(progress = { st.episodeProgress }, modifier = Modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(episode.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            problem != null -> problem
                            st.isPreparing && current != null -> workText(current, quotaWait)
                            st.isPreparing && quotaWait > 0 -> stringResource(R.string.podcast_quota_wait, quotaWait)
                            st.isPreparing && isNeural -> stringResource(R.string.podcast_recording)
                            st.isPreparing -> stringResource(R.string.podcast_preparing)
                            else -> {
                                val place = stringResource(R.string.podcast_notification_text, episode.topicTitle, st.index + 1, st.queue.size)
                                // First, because a long title of the topic pushes the end off the line.
                                st.origin?.takeIf { isNeural }?.let { originText(it) + " · " + place } ?: place
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (problem != null) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("podcast_status")
                    )
                }
                IconButton(onClick = PodcastController::previous) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.podcast_prev)) }
                IconButton(onClick = PodcastController::toggle, modifier = Modifier.testTag("podcast_toggle")) {
                    if (st.isPlaying) Icon(Icons.Rounded.Pause, stringResource(R.string.podcast_pause))
                    else Icon(Icons.Rounded.PlayArrow, stringResource(R.string.podcast_play))
                }
                IconButton(onClick = PodcastController::next, enabled = st.index < st.queue.lastIndex) {
                    Icon(Icons.Rounded.SkipNext, stringResource(R.string.podcast_next))
                }
                IconButton(onClick = PodcastController::stop, modifier = Modifier.testTag("podcast_close")) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.podcast_close), Modifier.size(18.dp))
                }
            }
            if (expanded || problem != null) VoiceRow(st, onOpenVoice)
            if (expanded) PlayerDetails(st, progress, quotaWait)
        }
    }
}

/** The voice in use and the way to choose another one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceRow(st: PodcastController.State, onOpenVoice: (() -> Unit)?) {
    val context = LocalContext.current
    FlowRow(
        Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        val isNeural = st.source == PodcastController.Source.NEURAL
        if (isNeural || st.engineLabel.isNotBlank()) {
            Text(
                if (isNeural) stringResource(R.string.podcast_neural, st.neuralLabel) else stringResource(R.string.podcast_engine, st.engineLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onOpenVoice != null) AssistChip(
            onClick = onOpenVoice, label = { Text(stringResource(R.string.podcast_choose_voice)) },
            leadingIcon = { Icon(Icons.Rounded.RecordVoiceOver, null, Modifier.size(16.dp)) }, modifier = Modifier.testTag("podcast_voice")
        )
        if (st.neuralProblem != null) AssistChip(
            onClick = PodcastController::retryNeural, label = { Text(stringResource(R.string.podcast_retry_neural)) }, modifier = Modifier.testTag("podcast_retry_neural")
        )
        if (!isNeural) AssistChip(
            onClick = { PodcastController.ttsSettingsIntents().firstOrNull { runCatching { context.startActivity(it) }.isSuccess } },
            label = { Text(stringResource(R.string.podcast_open_tts_settings)) },
            leadingIcon = { Icon(Icons.Rounded.Settings, null, Modifier.size(16.dp)) },
            modifier = Modifier.testTag("podcast_tts_settings")
        )
        if (!st.isPlaying && st.voice in setOf(PodcastController.Voice.NO_ENGINE, PodcastController.Voice.FAILED)) {
            AssistChip(onClick = PodcastController::resume, label = { Text(stringResource(R.string.podcast_retry)) }, modifier = Modifier.testTag("podcast_retry"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerDetails(st: PodcastController.State, progress: QueueProgress, quotaWait: Int) {
    val isNeural = st.source == PodcastController.Source.NEURAL
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).testTag("podcast_details")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0.8f, 1f, 1.2f, 1.5f, 2f).forEach { speed ->
                FilterChip(
                    selected = st.speed == speed,
                    onClick = { PodcastController.setSpeed(speed) },
                    label = { Text(stringResource(R.string.podcast_speed, speed.toString().removeSuffix(".0").replace('.', ','))) },
                    modifier = Modifier.testTag("podcast_speed_$speed")
                )
            }
            AssistChip(
                onClick = PodcastController::replayPart,
                label = { Text(stringResource(if (st.source == PodcastController.Source.NEURAL) R.string.podcast_back else R.string.podcast_replay)) },
                leadingIcon = { Icon(Icons.Rounded.Replay, null, Modifier.size(16.dp)) }
            )
        }
        Text(
            stringResource(R.string.podcast_left, st.queue.size - st.index, st.remainingMinutes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isNeural) {
            val parts = st.current?.voiceParts?.size ?: 0
            // With a single piece the line under the title says it all.
            if (parts > 1) st.origin?.let { Note(stringResource(R.string.podcast_part, st.part + 1, parts, originText(it).replaceFirstChar(Char::lowercase))) }
            if (progress.marks.isNotEmpty()) Note(stringResource(R.string.podcast_ready, progress.ready, progress.marks.size))
            progress.work.forEach { work ->
                Spacer(Modifier.height(8.dp))
                WorkRow(work, quotaWait)
            }
        }
        LazyColumn(Modifier.heightIn(max = 180.dp), state = rememberLazyListState(st.index)) {
            itemsIndexed(st.queue) { i, episode ->
                Row(Modifier.fillMaxWidth().clickable { PodcastController.jumpTo(i) }.padding(vertical = 8.dp)) {
                    Text(
                        "${i + 1}. ${episode.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (i == st.index) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            i == st.index -> MaterialTheme.colorScheme.primary
                            i < st.index -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    if (isNeural) {
                        when (progress.marks.getOrNull(i)) {
                            QueueProgress.Mark.READY -> Icon(Icons.Rounded.DownloadDone, stringResource(R.string.voice_on_phone), Modifier.size(16.dp), MaterialTheme.colorScheme.primary)
                            QueueProgress.Mark.ON_DRIVE -> Icon(Icons.Rounded.CloudDone, stringResource(R.string.voice_on_drive), Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                            QueueProgress.Mark.MAKING -> BusySpinner(size = 16.dp)
                            else -> Unit
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        stringResource(R.string.podcast_minutes, episode.minutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
