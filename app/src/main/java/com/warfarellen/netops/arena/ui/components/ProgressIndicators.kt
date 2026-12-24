package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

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

const val LOADING_PAGE_TAG = "loading_page"

/** A page whose content is still being read. */
@Composable
fun LoadingPage(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).testTag(LOADING_PAGE_TAG), contentAlignment = Alignment.Center) {
        BusySpinner(size = 36.dp)
    }
}

/** A thin line over the page while the next one is being prepared; short waits do not make it blink. */
@Composable
fun OpeningBar(isOpening: Boolean) {
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(isOpening) {
        if (isOpening) delay(OPENING_BAR_DELAY_MS)
        isShown = isOpening
    }
    if (isShown) LinearProgressIndicator(Modifier.fillMaxWidth().statusBarsPadding().testTag(OPENING_BAR_TAG))
}

const val OPENING_BAR_TAG = "opening_bar"
private const val OPENING_BAR_DELAY_MS = 200L
