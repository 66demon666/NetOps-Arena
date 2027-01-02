package com.warfarellen.netops.arena.ui.game

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warfarellen.netops.arena.game.core.Signal
import com.warfarellen.netops.arena.ui.theme.NetOpsTypography
import com.warfarellen.netops.arena.ui.theme.PlusJakartaSansFontFamily

/** The mono font of the app has no Cyrillic letters, and half of a word in another font looks like a mistake. */
private val GameMono = FontFamily(androidx.compose.ui.text.font.Font(com.warfarellen.netops.arena.R.font.game_mono_medium, FontWeight.Medium), androidx.compose.ui.text.font.Font(com.warfarellen.netops.arena.R.font.game_mono_bold, FontWeight.Bold))

/** How the game looks. AUTO follows the theme of the app. */
enum class GameStyle { AUTO, DRAFT, LIGHT }

/** What the player has chosen for the look of the game. It is not a part of a saved game. */
internal class GamePrefs(context: Context) {
    private val store = context.getSharedPreferences("game", Context.MODE_PRIVATE)
    var style: GameStyle
        get() = GameStyle.entries.firstOrNull { it.name == store.getString("style", null) } ?: GameStyle.AUTO
        set(value) = store.edit().putString("style", value.name).apply()
}

/** Meaning of a colour; the skin has the colour itself. */
internal enum class Tone { PLAIN, SUB, GOOD, WARN, BAD, ACCENT }

/** One of the looks of the game: a blueprint or a light workshop. Shapes differ too, not only colours. */
@Immutable
internal class Skin(
    val isDraft: Boolean, val back: Color, val grid: Color, val bar: Color, val card: Color, val frame: Color, val ink: Color, val sub: Color, val line: Color,
    val traffic: Color, val self: Color, val routes: Color, val copy: Color, val good: Color, val warn: Color, val bad: Color, val accent: Color, val onAccent: Color, val pick: Color, val onPick: Color, val warnCard: Color,
    val water: Color, val green: Color, val road: Color, val house: Color, val rival: Color, val font: FontFamily
) {
    val round: Dp = if (isDraft) 0.dp else 14.dp
    val shape: Shape = RoundedCornerShape(round)
    fun of(t: Tone): Color = when (t) { Tone.PLAIN -> ink; Tone.SUB -> sub; Tone.GOOD -> good; Tone.WARN -> warn; Tone.BAD -> bad; Tone.ACCENT -> if (isDraft) accent else traffic }
    fun of(s: Signal): Color = when (s) { Signal.TRAFFIC -> traffic; Signal.SELF -> self; Signal.ROUTES -> routes; Signal.COPY -> copy }
    /** Cables of a rack by what they are made of: copper, shielded, two kinds of glass. */
    val reels = listOf(traffic, if (isDraft) Color(0xFFAEB9C4) else Color(0xFF86929B), Color(0xFFFF8A3C), Color(0xFFF2C200))
    fun text(size: Int = 12, weight: FontWeight = FontWeight.Medium, color: Color = ink) = TextStyle(fontFamily = font, fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = weight, color = color)
}

internal val Draft = Skin(
    isDraft = true, back = Color(0xFF0F3D73), grid = Color(0xFF1C4F8C), bar = Color(0xFF0B3160), card = Color(0xFF0F3D73), frame = Color(0xFF0C3566), ink = Color(0xFFF4F9FF), sub = Color(0xFFB3CFEE), line = Color(0xFF6F9FD0),
    traffic = Color(0xFFFFFFFF), self = Color(0xFF8EF0E0), routes = Color(0xFFD9BCFF), copy = Color(0xFFFFAB6B), good = Color(0xFFA6F5A0), warn = Color(0xFFFFD54A), bad = Color(0xFFFFB199), accent = Color(0xFFFFD54A), onAccent = Color(0xFF0B2B52),
    pick = Color(0xFFF4F9FF), onPick = Color(0xFF0B2B52), warnCard = Color(0xFF0F3D73), water = Color(0xFF0A2C58), green = Color(0xFF17507F), road = Color(0xFF3F74AE), house = Color(0xFF0C3566), rival = Color(0xFFFFB199), font = GameMono
)
internal val Workshop = Skin(
    isDraft = false, back = Color(0xFFEEF0EA), grid = Color(0xFFD3D8D2), bar = Color(0xFFFFFFFF), card = Color(0xFFFFFFFF), frame = Color(0xFFD5E1EA), ink = Color(0xFF1D2A33), sub = Color(0xFF5B6872), line = Color(0xFFC6CDC6),
    traffic = Color(0xFF1F7AE0), self = Color(0xFF7A4BD0), routes = Color(0xFF00796B), copy = Color(0xFFB4387A), good = Color(0xFF1C7D3C), warn = Color(0xFFB45F00), bad = Color(0xFFC0392B), accent = Color(0xFF1D2A33), onAccent = Color(0xFFFFFFFF),
    pick = Color(0xFFDCEBFD), onPick = Color(0xFF1763B8), warnCard = Color(0xFFFFF6E8), water = Color(0xFFBFDDF2), green = Color(0xFFCFE3C4), road = Color(0xFFFFFFFF), house = Color(0xFFFFFFFF), rival = Color(0xFFC0392B), font = PlusJakartaSansFontFamily
)

internal val LocalSkin = staticCompositionLocalOf { Draft }
internal val skin: Skin @Composable get() = LocalSkin.current

/** Gives the whole game one look, the common components of the app included. */
@Composable
internal fun GameTheme(style: GameStyle, isAppDark: Boolean, content: @Composable () -> Unit) {
    val s = when (style) { GameStyle.AUTO -> if (isAppDark) Draft else Workshop; GameStyle.DRAFT -> Draft; GameStyle.LIGHT -> Workshop }
    val base = if (s.isDraft) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = if (s.isDraft) s.accent else s.traffic, onPrimary = if (s.isDraft) s.onAccent else Color.White, primaryContainer = s.pick, onPrimaryContainer = s.onPick, secondary = s.self, onSecondary = s.onAccent, secondaryContainer = s.pick, onSecondaryContainer = s.onPick,
        tertiary = s.warn, onTertiary = s.onAccent, error = s.bad, onError = if (s.isDraft) s.onAccent else Color.White, errorContainer = s.warnCard, onErrorContainer = s.bad, background = s.back, onBackground = s.ink, surface = s.bar, onSurface = s.ink, surfaceVariant = s.frame, onSurfaceVariant = s.sub,
        surfaceContainerLowest = s.card, surfaceContainerLow = s.card, surfaceContainer = s.card, surfaceContainerHigh = s.card, surfaceContainerHighest = s.frame, outline = s.line, outlineVariant = s.line
    )
    val t = NetOpsTypography
    fun TextStyle.own() = copy(fontFamily = s.font, letterSpacing = 0.sp)
    val type = t.copy(
        displaySmall = t.displaySmall.own(), headlineLarge = t.headlineLarge.own(), headlineMedium = t.headlineMedium.own(), headlineSmall = t.headlineSmall.own(), titleLarge = t.titleLarge.own(), titleMedium = t.titleMedium.own(), titleSmall = t.titleSmall.own(),
        bodyLarge = t.bodyLarge.own(), bodyMedium = t.bodyMedium.own(), bodySmall = t.bodySmall.own(), labelLarge = t.labelLarge.own(), labelMedium = t.labelMedium.own(), labelSmall = t.labelSmall.own()
    )
    val r = RoundedCornerShape(s.round)
    MaterialTheme(colors, if (s.isDraft) Shapes(r, r, r, r, r) else MaterialTheme.shapes, type) { CompositionLocalProvider(LocalSkin provides s, LocalContentColor provides s.ink, content = content) }
}

// ---------- components ----------

/** A card of the game. [tone] colours its edge when something needs attention. */
@Composable
internal fun Panel(modifier: Modifier = Modifier, tone: Tone? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val s = skin
    val edge = tone?.let { s.of(it) }
    Column(
        modifier.fillMaxWidth().then(if (s.isDraft) Modifier else Modifier.shadow(2.dp, s.shape)).clip(s.shape).background(if (tone == Tone.WARN || tone == Tone.BAD) s.warnCard else s.card)
            .border(if (edge != null) 1.5.dp else 1.dp, edge ?: if (s.isDraft) s.line else Color.Transparent, s.shape).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content
    )
}

internal enum class PushKind { MAIN, QUIET, BAD }

@Composable
internal fun Push(text: String, modifier: Modifier = Modifier, kind: PushKind = PushKind.MAIN, isEnabled: Boolean = true, onClick: () -> Unit) {
    val s = skin
    val (back, ink) = when (kind) { PushKind.MAIN -> s.accent to s.onAccent; PushKind.QUIET -> s.card to s.ink; PushKind.BAD -> s.bad to if (s.isDraft) s.onAccent else Color.White }
    Box(
        modifier.heightIn(min = 48.dp).clip(s.shape).background(if (isEnabled) back else s.frame).then(if (kind == PushKind.QUIET) Modifier.border(1.dp, s.line, s.shape) else Modifier)
            .clickable(isEnabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), Alignment.Center
    ) { Text(text, style = s.text(14, FontWeight.Bold, if (isEnabled) ink else s.sub), textAlign = TextAlign.Center) }
}

/** One of several, the chosen one is filled. */
@Composable
internal fun Pill(text: String, isOn: Boolean, modifier: Modifier = Modifier, isEnabled: Boolean = true, size: Int = 13, onClick: () -> Unit) {
    val s = skin
    Box(
        modifier.heightIn(min = 48.dp).clip(s.shape).background(if (isOn) s.pick else s.card).border(1.dp, if (isOn) s.onPick.copy(alpha = 0.5f) else s.line, s.shape).semantics { selected = isOn }
            .clickable(isEnabled, role = Role.Button, onClick = onClick).padding(PaddingValues(horizontal = 12.dp, vertical = 8.dp)), Alignment.Center
    ) { Text(text, style = s.text(size, if (isOn) FontWeight.Bold else FontWeight.Medium, if (isOn) s.onPick else if (isEnabled) s.ink else s.sub), textAlign = TextAlign.Center) }
}

@Composable internal fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = skin.text(16, FontWeight.Bold))
@Composable internal fun Body(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.PLAIN) = Text(text, modifier, style = skin.text(14, color = skin.of(tone)))
@Composable internal fun Small(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.SUB) = Text(text, modifier, style = skin.text(12, color = skin.of(tone)))

/** A name at the left and its value at the right. */
@Composable
internal fun Fact(name: String, value: String, tone: Tone = Tone.PLAIN, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), style = skin.text(14)); Text(value, style = skin.text(14, FontWeight.Bold, skin.of(tone)), textAlign = TextAlign.End)
}

/** How full something is. Over the edge it is red. */
@Composable
internal fun Gauge(part: Double, modifier: Modifier = Modifier, tone: Tone = toneOf(part)) {
    val s = skin
    val color = s.of(tone)
    Canvas(modifier.fillMaxWidth().height(10.dp)) { gauge(Offset.Zero, size, part, color, s) }
}
internal fun toneOf(part: Double): Tone = when { part > 0.97 -> Tone.BAD; part > 0.8 -> Tone.WARN; else -> Tone.GOOD }

internal fun DrawScope.gauge(at: Offset, size: Size, part: Double, color: Color, s: Skin) {
    val r = androidx.compose.ui.geometry.CornerRadius(if (s.isDraft) 0f else size.height / 2)
    drawRoundRect(if (s.isDraft) s.bar else s.grid, at, size, r)
    val w = size.width * part.coerceIn(0.0, 1.0).toFloat()
    if (w > 0) drawRoundRect(color, at, Size(w, size.height), r)
    if (s.isDraft) drawRect(s.line, at, size, style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
}

/** The ground everything of the game lies on: squared paper or a dotted table. */
internal fun Modifier.ground(s: Skin): Modifier = background(s.back).drawBehind { ground(s, 0f, 0f, 20.dp.toPx()) }
internal fun DrawScope.ground(s: Skin, dx: Float, dy: Float, step: Float) {
    var x = -((dx % step + step) % step)
    if (s.isDraft) {
        while (x < size.width) { drawLine(s.grid, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
        var y = -((dy % step + step) % step)
        while (y < size.height) { drawLine(s.grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
    } else {
        val dots = ArrayList<Offset>()
        while (x < size.width) { var y = -((dy % step + step) % step); while (y < size.height) { dots += Offset(x, y); y += step }; x += step }
        drawPoints(dots, androidx.compose.ui.graphics.PointMode.Points, s.grid, 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

/** A row that opens something. */
@Composable
internal fun LinkRow(title: String, sub: String? = null, value: String? = null, tone: Tone = Tone.SUB, modifier: Modifier = Modifier, onClick: () -> Unit) = Panel(modifier, onClick = onClick) {
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = skin.text(15, FontWeight.Bold)); if (sub != null) Small(sub) }
        if (value != null) Text(value, style = skin.text(14, FontWeight.Bold, skin.of(tone)), textAlign = TextAlign.End)
        Text("›", style = skin.text(18, color = skin.sub))
    }
}

@Composable internal fun Buttons(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically, content)
