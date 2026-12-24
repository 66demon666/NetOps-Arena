package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R

/** The player's ratings of generations and which generation made which item. */
@Immutable
data class AiRatings(
    /** By the id of the generation. */
    val scores: Map<String, Int> = emptyMap(),
    /** The generation by the id of what it made. */
    val runs: Map<String, String> = emptyMap(),
    val onRate: (runId: String, score: Int) -> Unit = { _, _ -> }
) {
    /** The one generation that made all of [itemIds]; null when there were several or none. */
    fun runOf(itemIds: List<String>): String? = itemIds.mapTo(HashSet()) { runs[it] }.singleOrNull()

    companion object {
        /** Ids of results that have no table of their own. */
        fun chat(messageId: Long) = "chat:$messageId"
        fun review(key: String) = "review:$key"
    }
}

/** Provided once for the whole app, so a page with a generated thing only has to name it. */
val LocalAiRatings = compositionLocalOf { AiRatings() }

/** "How good is it?" for the generation that made [itemIds]. Shows nothing for things the app or the player made. */
@Composable
fun RateResult(vararg itemIds: String, modifier: Modifier = Modifier) {
    LocalAiRatings.current.runOf(itemIds.toList())?.let { RateGeneration(it, modifier) }
}

/** A small button that opens the scale from 1 to 10; a given rating can be changed. */
@Composable
fun RateGeneration(runId: String, modifier: Modifier = Modifier) {
    val ratings = LocalAiRatings.current
    val score = ratings.scores[runId]
    var open by rememberSaveable(runId) { mutableStateOf(false) }
    Column(modifier) {
        TextButton(onClick = { open = !open }, modifier = Modifier.testTag("rate_$runId")) {
            Icon(if (score == null) Icons.Rounded.StarOutline else Icons.Rounded.Star, contentDescription = null, Modifier.size(18.dp))
            Text(" " + if (score == null) stringResource(R.string.ai_rate) else stringResource(R.string.ai_rate_given, score))
        }
        if (open) {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                (1..10).forEach { n ->
                    ScoreCell(n, isChosen = n == score, Modifier.weight(1f).testTag("rate_${runId}_$n")) {
                        ratings.onRate(runId, n)
                        open = false
                    }
                }
            }
            Note(stringResource(R.string.ai_rate_scale))
        }
    }
}

@Composable
private fun ScoreCell(n: Int, isChosen: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.height(48.dp).clip(RoundedCornerShape(8.dp))
        .background(if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
        .selectable(isChosen, role = Role.RadioButton, onClick = onClick),
    contentAlignment = Alignment.Center
) {
    Text(
        n.toString(), style = MaterialTheme.typography.labelLarge, maxLines = 1,
        color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    )
}
