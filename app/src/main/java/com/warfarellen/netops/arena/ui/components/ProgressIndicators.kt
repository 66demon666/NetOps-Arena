package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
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
