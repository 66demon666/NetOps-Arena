package com.warfarellen.netops.arena.ui.components

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

/**
 * NetOps Arena v2 UI kit — phone-portrait first.
 *
 * Layout rules used across screens:
 *  - pages are single column; horizontal gutter [PageGutter] is applied per item so horizontally
 *    scrolling strips ([ChipStrip]) can run edge to edge instead of being clipped by a padded parent;
 *  - at most one level of cards; grouped rows live in a [ListGroup];
 *  - primary actions of a flow sit in a [StickyActionBar] at the bottom, inside thumb reach.
 */
val PageGutter: Dp = 16.dp

fun Modifier.gutter(): Modifier = padding(horizontal = PageGutter)

/** Number of columns for a responsive grid: one on phones, two on wide/tablet layouts. */
@Composable
fun ResponsiveColumns(
    modifier: Modifier = Modifier,
    wideBreakpoint: Dp = 600.dp,
    spacing: Dp = 10.dp,
    items: List<@Composable (Modifier) -> Unit>
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= wideBreakpoint) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    rowItems.forEach { it(Modifier.weight(1f)) }
                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Pinned compact top bar for full-screen flows (labs, editors, sessions). */
@Composable
fun ScreenTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backTag: String? = null,
    backIcon: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack,
    applyStatusBarInsets: Boolean = true,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (applyStatusBarInsets) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                .heightIn(min = 60.dp)
                .padding(start = if (onBack != null) 4.dp else PageGutter, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = if (backTag != null) Modifier.testTag(backTag) else Modifier
                ) {
                    Icon(backIcon, contentDescription = stringResource(R.string.net_ops_kit_nazad))
                }
                Spacer(Modifier.width(2.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (actions != null || LocalAskAi.current != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AskAiButton(compact = actions != null)
                    if (actions != null) actions()
                }
            }
        }
    }
}

/** Opens the assistant over the current page, nothing is sent; null hides the button. */
val LocalAskAi = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/** The one button that opens the assistant with the current page as its context. [compact] is for bars with other actions. */
@Composable
fun AskAiButton(modifier: Modifier = Modifier, compact: Boolean = true) {
    val open = LocalAskAi.current ?: return
    val icon = androidx.compose.material.icons.Icons.Rounded.AutoAwesome
    if (compact) {
        androidx.compose.material3.FilledTonalIconButton(onClick = open, modifier = modifier.testTag("ask_ai_button")) {
            Icon(icon, contentDescription = stringResource(R.string.ask_assistant_here), modifier = Modifier.size(20.dp))
        }
    } else {
        androidx.compose.material3.FilledTonalButton(
            onClick = open,
            modifier = modifier.testTag("ask_ai_button"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(stringResource(R.string.header_ai_label))
        }
    }
}

/** Large title block for tab roots; scrolls away with content to give the list the full height. */
@Composable
fun TabRootHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    /** False on the assistant's own page. */
    showAskAi: Boolean = true,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = PageGutter, end = 4.dp, top = 12.dp, bottom = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                if (!eyebrow.isNullOrBlank()) {
                    Text(
                        text = eyebrow.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.size(2.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showAskAi) AskAiButton(compact = actions != null)
                if (actions != null) actions()
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = PageGutter - 4.dp)
            )
        }
    }
}

/** Section title with an optional text action ("Все", "Изменить"). */
@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    actionLabel: String? = null,
    actionTag: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = if (actionTag != null) Modifier.testTag(actionTag) else Modifier
            ) { Text(actionLabel) }
        }
    }
}

/** Rounded container for a vertical group of [ListRow]s separated by hairlines. */
@Composable
fun ListGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(content = content)
    }
}

@Composable
fun ListDivider(inset: Dp = 68.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = inset),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/** Tinted rounded icon used as the leading element of rows and tiles. */
@Composable
fun IconBadge(
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(accent.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = accent,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

/** Full-width tappable row: icon, title + subtitle, optional badge, chevron. 64dp+ touch target. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    badge: String? = null,
    tag: String? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val rowModifier = modifier
        .fillMaxWidth()
        .then(if (tag != null) Modifier.testTag(tag) else Modifier)
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                IconBadge(icon = icon, accent = accent)
                Spacer(Modifier.width(14.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!badge.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                MonoBadge(text = badge, accent = accent)
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
            if (showChevron && onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(20.dp)
                )
            }
        }
    }
    if (onClick != null) {
        Surface(onClick = onClick, enabled = enabled, modifier = rowModifier, color = Color.Transparent) { body() }
    } else {
        Box(rowModifier) { body() }
    }
}

/** Small monospace pill (XP multiplier, counters, protocol tags). */
@Composable
fun MonoBadge(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    filled: Boolean = false
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = if (filled) accent else accent.copy(alpha = 0.13f)
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (filled) MaterialTheme.colorScheme.surface else accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Wrapping row of chips that stays compact: shows [collapsedLines] lines and a «Показать все» chip that
 * expands the rest (and «Свернуть» to fold it back).
 * The hidden count is not shown: Compose only knows it after layout, not during composition.. Replaces sideways-scrolling chip rows.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(6.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(6.dp),
    collapsedLines: Int = 2,
    content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = verticalArrangement,
        maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
        overflow = androidx.compose.foundation.layout.FlowRowOverflow.expandOrCollapseIndicator(
            expandIndicator = {
                androidx.compose.material3.AssistChip(
                    onClick = { expanded = true },
                    label = { Text(com.warfarellen.netops.arena.ui.text.AppText.get(com.warfarellen.netops.arena.R.string.chip_flow_more)) }
                )
            },
            collapseIndicator = {
                androidx.compose.material3.AssistChip(
                    onClick = { expanded = false },
                    label = { Text(com.warfarellen.netops.arena.ui.text.AppText.get(com.warfarellen.netops.arena.R.string.chip_flow_less)) }
                )
            },
            minRowsToShowCollapse = collapsedLines + 1
        ),
        content = content
    )
}

/** Receiver of [ChipStrip]: keeps the item/items call style of a lazy row. */
object ChipStripScope {
    @Composable
    fun item(content: @Composable () -> Unit) = content()

    @Composable
    fun items(count: Int, content: @Composable (Int) -> Unit) = repeat(count) { content(it) }
}

/**
 * Strip of filters, presets or tool chips. Chips wrap onto the next line instead of scrolling
 * sideways, so every option stays visible however many there are.
 */
@Composable
fun ChipStrip(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    content: @Composable ChipStripScope.() -> Unit
) {
    ChipFlow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PageGutter),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        ChipStripScope.content()
    }
}

/** Compact metric cell: big value, small label. */
@Composable
fun MetricCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(modifier = modifier.padding(vertical = 4.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Inline note/banner for hints, warnings and statuses. */
@Composable
fun InfoNote(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
            } else {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = accent.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
        ) { content() }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = accent.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
        ) { content() }
    }
}

/** Bottom action area pinned above the navigation bar; keeps primary actions in thumb reach. */
@Composable
fun StickyActionBar(
    modifier: Modifier = Modifier,
    applyNavigationBarInsets: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (applyNavigationBarInsets) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
                    .padding(horizontal = PageGutter, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

/** Plain card with consistent styling (one level only). */
@Composable
fun PlainCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val border = BorderStroke(1.dp, accent?.copy(alpha = 0.45f) ?: MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = border
        ) { Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = border
        ) { Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
    }
}

/** Difficulty picker shared by launchers: full-width segmented control (AUTO / L1 / L2 / L3). */
@Composable
fun DifficultySelector(
    selected: com.warfarellen.netops.arena.model.QuizDifficulty,
    onSelect: (com.warfarellen.netops.arena.model.QuizDifficulty) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "diff"
) {
    val entries = com.warfarellen.netops.arena.model.QuizDifficulty.entries
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        entries.forEachIndexed { idx, diff ->
            SegmentedButton(
                selected = selected == diff,
                onClick = { onSelect(diff) },
                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(idx, entries.size),
                colors = androidx.compose.material3.SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    activeContentColor = MaterialTheme.colorScheme.primary,
                    activeBorderColor = MaterialTheme.colorScheme.outline,
                    inactiveContainerColor = Color.Transparent,
                    inactiveBorderColor = MaterialTheme.colorScheme.outline
                ),
                icon = {},
                label = {
                    Text(
                        text = diff.badge,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                },
                modifier = Modifier.testTag("${tagPrefix}_${diff.name}")
            )
        }
    }
}

/**
 * Drop-in replacement for AlertDialog's (title/text/confirm/dismiss) shape rendered as a modal bottom
 * sheet: on a portrait phone long forms get the full width, the keyboard pushes the sheet up and the
 * buttons stay at the bottom in thumb reach.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LauncherSheet(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PageGutter)
                .padding(bottom = 16.dp)
                .imePadding()
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.titleLarge
            ) { title() }
            Spacer(Modifier.size(12.dp))
            Box(modifier = Modifier.weight(1f, fill = false)) { text() }
            Spacer(Modifier.size(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dismissButton != null) dismissButton()
                confirmButton()
            }
        }
    }
}

/** Small prompt dialog for "generate/improve with AI" on any content item. */
@Composable
fun AiInstructionDialog(
    title: String,
    placeholder: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var text by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    LauncherSheet(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.net_ops_kit_ii_vernet_obekt_togo),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(placeholder) },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_instruction_input")
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                onClick = { onSubmit(text) },
                modifier = Modifier.testTag("ai_instruction_submit")
            ) { Text(stringResource(R.string.manual_anatomy_embed_section_sgenerirovat)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) } }
    )
}


/**
 * One compact button that opens a menu, replacing rows of filter chips.
 * [options] are menu labels; [tags] optionally gives a test tag per option.
 */
@Composable
fun FilterDropdown(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tags: List<String?> = emptyList(),
    tag: String? = null
) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box(modifier) {
        androidx.compose.material3.OutlinedButton(
            onClick = { open = true },
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier
        ) {
            Text(
                text = if (selectedIndex in options.indices) "$label: ${options[selectedIndex]}" else label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Rounded.ArrowDropDown,
                contentDescription = null
            )
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(o) },
                    onClick = { open = false; onSelect(i) },
                    modifier = tags.getOrNull(i)?.let { Modifier.testTag(it) } ?: Modifier
                )
            }
        }
    }
}
