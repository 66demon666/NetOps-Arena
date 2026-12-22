package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.engine.visualization.UnifiedCompetencyVisualizer
import com.warfarellen.netops.arena.engine.visualization.UnifiedPathTraceVisualizer
import com.warfarellen.netops.arena.model.CompetencyProfile
import com.warfarellen.netops.arena.model.DomainMastery
import com.warfarellen.netops.arena.model.TopologyHop
import com.warfarellen.netops.arena.ui.theme.AmberTertiary
import com.warfarellen.netops.arena.ui.theme.CrimsonError
import com.warfarellen.netops.arena.ui.theme.CyanPrimary
import com.warfarellen.netops.arena.ui.theme.EmeraldSecondary
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@Composable
fun CliTerminalBox(
    code: String,
    headerLabel: String = "noc-console ~ ssh",
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF070B12),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E1622))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(CrimsonError)
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(AmberTertiary)
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(EmeraldSecondary)
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
            }
            Text(
                text = code,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFBAE6FD),
                // Wrapped instead of horizontally scrolled: on a portrait phone the whole
                // output is readable without sideways panning.
                softWrap = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            )
        }
    }
}

@Composable
fun TopologyPathDiagram(
    hops: List<TopologyHop>,
    selectable: Boolean = false,
    selectedHopIndex: Int? = null,
    revealedFaultIndex: Int? = null,
    onHopClick: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    UnifiedPathTraceVisualizer(
        hops = hops,
        selectable = selectable,
        selectedHopIndex = selectedHopIndex,
        revealedFaultIndex = revealedFaultIndex,
        onHopClick = onHopClick,
        modifier = modifier
    )
}

@Composable
fun SkillRadarChart(
    masteryList: List<DomainMastery>,
    competencyProfile: CompetencyProfile? = null,
    modifier: Modifier = Modifier
) {
    UnifiedCompetencyVisualizer(
        masteryList = masteryList,
        competencyProfile = competencyProfile,
        modifier = modifier
    )
}
