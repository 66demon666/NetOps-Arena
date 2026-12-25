package com.warfarellen.netops.arena.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.podcast.CacheHealth
import com.warfarellen.netops.arena.podcast.SoundOrigin
import com.warfarellen.netops.arena.podcast.VoiceWork
import com.warfarellen.netops.arena.ui.components.Note
import com.warfarellen.netops.arena.ui.components.PlainCard
import kotlinx.coroutines.delay

/** What is happening to a recording, with a clock while only the service knows how far it is. */
@Composable
internal fun workText(work: VoiceWork, quotaWait: Int = 0): String {
    val seconds by produceState(secondsSince(work.startedAtMillis), work.startedAtMillis) {
        while (true) {
            value = secondsSince(work.startedAtMillis)
            delay(1_000)
        }
    }
    val percent = work.share?.let { (it * 100).toInt() }
    return when (work.stage) {
        VoiceWork.Stage.WAITING -> stringResource(R.string.voice_work_waiting)
        VoiceWork.Stage.ASKING -> {
            val usual = work.usualMs?.let { (it / 1000).toInt() } ?: 0
            when {
                quotaWait > 0 -> stringResource(R.string.podcast_quota_wait, quotaWait)
                usual > 0 -> stringResource(R.string.voice_work_asking_usual, seconds, usual)
                else -> stringResource(R.string.voice_work_asking, seconds)
            }
        }
        VoiceWork.Stage.RECEIVING -> withPercent(R.string.voice_work_receiving, percent)
        VoiceWork.Stage.SAVING -> withPercent(R.string.voice_work_saving, percent)
        VoiceWork.Stage.FROM_DRIVE -> withPercent(R.string.voice_work_drive, percent)
    }
}

@Composable
private fun withPercent(text: Int, percent: Int?): String = stringResource(text) + if (percent == null) "…" else ": $percent%"

private fun secondsSince(millis: Long): Int = ((System.currentTimeMillis() - millis) / 1000).toInt().coerceAtLeast(0)

@Composable
internal fun originText(origin: SoundOrigin): String = stringResource(
    when (origin) {
        SoundOrigin.CACHE -> R.string.voice_origin_cache
        SoundOrigin.DRIVE -> R.string.voice_origin_drive
        SoundOrigin.SERVICE -> R.string.voice_origin_service
    }
)

@Composable
internal fun WorkBar(share: Float?, modifier: Modifier = Modifier) {
    if (share == null) LinearProgressIndicator(modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { share }, modifier = modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
}

/** One request that is being carried out: which lessons it reads and how far it is. */
@Composable
internal fun WorkRow(work: VoiceWork, quotaWait: Int) = Column(Modifier.fillMaxWidth().testTag("voice_work"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val titles = work.pieces.map { it.episode.title }.distinct()
    Text(
        if (titles.size == 1) titles.single() else titles.first() + " " + pluralStringResource(R.plurals.voice_work_more, titles.size - 1, titles.size - 1),
        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis
    )
    WorkBar(work.share)
    Note(workText(work, quotaWait))
}

@Composable
internal fun WorkCard(work: List<VoiceWork>, quotaWait: Int) = PlainCard(Modifier.testTag("voice_work_card")) {
    Text(stringResource(R.string.voice_work_title), style = MaterialTheme.typography.titleSmall)
    work.forEach { WorkRow(it, quotaWait) }
}

/** What checking the recordings has found. Nothing is shown while all is well. */
@Composable
internal fun HealthCard(health: CacheHealth) = PlainCard(Modifier.testTag("voice_health")) {
    if (health.total > 0) {
        WorkBar(health.checked.toFloat() / health.total)
        Note(stringResource(R.string.voice_health_checking, health.checked, health.total))
    }
    if (health.broken > 0) Text(stringResource(R.string.voice_health_broken, health.broken), style = MaterialTheme.typography.bodyMedium)
    if (health.recovered > 0) Text(stringResource(R.string.voice_health_recovered, health.recovered), style = MaterialTheme.typography.bodyMedium)
}
