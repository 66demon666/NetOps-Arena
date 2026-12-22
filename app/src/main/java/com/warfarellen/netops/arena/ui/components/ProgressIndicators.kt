package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

const val BUSY_SPINNER_TAG = "busy_spinner"

/** The one spinner for buttons and rows that wait for a result (AI request, network check). */
@Composable
fun BusySpinner(modifier: Modifier = Modifier, size: Dp = 18.dp, color: Color = MaterialTheme.colorScheme.primary) {
    CircularProgressIndicator(
        modifier = modifier.size(size).testTag(BUSY_SPINNER_TAG),
        color = color,
        strokeWidth = 2.dp
    )
}

/**
 * Leading element of a button that starts a long request: [icon] normally, a spinner while [busy].
 * Includes the gap before the label.
 */
@Composable
fun BusyButtonIcon(busy: Boolean, icon: ImageVector? = null, size: Dp = 18.dp) {
    if (busy) BusySpinner(size = size)
    else if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(size))
    if (busy || icon != null) Spacer(Modifier.width(8.dp))
}

/** Floating "AI is working" pill for requests whose button is no longer on screen. Lets touches through. */
@Composable
fun BusyPill(text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(99.dp)
    Row(
        modifier = modifier
            .widthIn(max = 420.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("busy_pill"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BusySpinner(size = 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
