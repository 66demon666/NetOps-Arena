package com.warfarellen.netops.arena.ui.game

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Cable
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Queue
import com.warfarellen.netops.arena.game.core.Side
import com.warfarellen.netops.arena.game.core.Signal
import com.warfarellen.netops.arena.game.scheme.Ask
import com.warfarellen.netops.arena.game.scheme.Box
import com.warfarellen.netops.arena.game.scheme.Device
import com.warfarellen.netops.arena.game.scheme.Drawing
import com.warfarellen.netops.arena.game.scheme.Scheme
import com.warfarellen.netops.arena.game.scheme.Wires
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Places of everything on the canvas, in its units. */
internal class Board(val s: Scheme) {
    fun frame(d: Device): Rect = Drawing.size(s, d.id).let { (w, h) -> Rect(d.x, d.y, d.x + maxOf(w, 190f), d.y + maxOf(h, 130f)) }
    fun rect(b: Block): Rect {
        val d = s.device(b.device) ?: return Rect(b.x, b.y, b.x + OUT_W, b.y + OUT_H)
        return Rect(d.x + b.x, d.y + b.y, d.x + b.x + Drawing.W, d.y + b.y + Drawing.height(b.part))
    }
    /** Where a line of blocks begins. */
    fun pin(p: Pin): Offset? {
        val b = s.block(p.block) ?: return null
        val r = rect(b)
        if (b.device == null) return Offset(r.center.x, r.top)
        val (x, y) = Drawing.place(b.part, p.socket)
        return Offset(r.left + x, r.top + y)
    }
    fun side(p: Pin): Side = s.block(p.block)?.part?.socket(p.socket)?.side ?: Side.RIGHT
    /** The place cables come to: people have it at the right, all the others at the left, a device at both sides. */
    fun jack(block: Block, toward: Offset? = null): Pair<Offset, Side> {
        val r = rect(block)
        val d = s.device(block.device)
        if (d != null) { val f = frame(d); val isLeft = toward == null || toward.x < f.left + 20; return Offset(if (isLeft) f.left else f.right, (r.top + 16).coerceAtMost(f.bottom - 10)) to if (isLeft) Side.LEFT else Side.RIGHT }
        return if (block.part == Part.HOME) Offset(r.right, r.center.y) to Side.RIGHT else Offset(r.left, r.center.y) to Side.LEFT
    }
    fun ends(c: Cable): List<Pair<Offset, Side>>? {
        val (a, b) = (s.block(c.a) ?: return null) to (s.block(c.b) ?: return null)
        return listOf(jack(a, jack(b).first), jack(b, jack(a).first))
    }
    val all: Rect by lazy { (s.devices.map(::frame) + s.blocks.filter { it.device == null }.map(::rect)).reduceOrNull { a, b -> Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) } ?: Rect(0f, 0f, 400f, 300f) }

    /** Lines of every device by themselves, then the cables between devices. */
    fun ways(): Map<Int, List<Offset>> {
        fun List<Pair<Float, Float>>.points() = map { Offset(it.first, it.second) }
        fun box(r: Rect) = Box(r.left, r.top, r.right, r.bottom)
        fun ask(id: Int, a: Pair<Offset, Side>, b: Pair<Offset, Side>) = Ask(id, a.first.x, a.first.y, a.second, b.first.x, b.first.y, b.second)
        val inner = s.lines.filter { l -> s.block(l.from.block)?.device.let { it != null && it == s.block(l.to.block)?.device } }.groupBy { s.block(it.from.block)!!.device!! }
        val lines = inner.flatMap { (d, l) -> Wires.lay(s.inside(d).map { box(rect(it)) }, l.mapNotNull { x -> ask(x.id, (pin(x.from) ?: return@mapNotNull null) to side(x.from), (pin(x.to) ?: return@mapNotNull null) to side(x.to)) }, 6f).entries }.associate { it.key to it.value.points() }
        val outer = s.lines.filter { it.id !in lines }
        val boxes = s.devices.map { box(frame(it)) } + s.blocks.filter { it.device == null }.map { box(rect(it)) }
        val cables = Wires.lay(boxes, s.cables.mapNotNull { c -> ends(c)?.let { ask(c.id, it[0], it[1]) } }, 12f).mapValues { it.value.points() }
        // A line to a session begins inside a device, so its frame does not stop it.
        val far = Wires.lay(s.blocks.filter { b -> b.device == null || outer.any { s.block(it.from.block)?.device == b.device || s.block(it.to.block)?.device == b.device } }.map { box(rect(it)) }, outer.mapNotNull { x -> ask(x.id, (pin(x.from) ?: return@mapNotNull null) to side(x.from), (pin(x.to) ?: return@mapNotNull null) to side(x.to)) }, 10f).mapValues { it.value.points() }
        return lines + cables + far
    }

    companion object { const val OUT_W = 132f; const val OUT_H = 74f }
}

/** What can be held on the canvas. */
internal sealed interface Held {
    data class Line(val from: Pin) : Held
    data class Cord(val from: Int) : Held
    data class Move(val block: Int, val dx: Float, val dy: Float) : Held
    data class MoveDevice(val device: Int, val dx: Float, val dy: Float) : Held
}

/** What the canvas tells the screen. */
internal interface LogicActions {
    fun pick(p: Pick?)
    fun join(a: Pin, b: Pin)
    fun cable(a: Int, b: Int)
    fun move(block: Int, x: Float, y: Float)
    fun moveDevice(device: Int, x: Float, y: Float)
}

/** The network as a drawing: devices with their blocks, people, operators, and the lines between them. */
@Composable
internal fun LogicCanvas(live: Live, camera: Camera, pick: Pick?, toShow: Pick?, onShown: () -> Unit, trouble: Int?, actions: LogicActions, modifier: Modifier = Modifier) {
    val k = skin
    val s = live.game.scheme
    val board = remember(s.devices, s.blocks, s.lines, s.cables) { Board(s) }
    // Ways are looked for aside: on a large network it takes longer than a frame.
    var ways by remember { mutableStateOf(emptyMap<Int, List<Offset>>()) }
    LaunchedEffect(board) { ways = withContext(Dispatchers.Default) { board.ways() } }
    val hand = remember { Hand<Held>() }
    /** A socket or a jack that has been touched and waits for the second one. */
    var armed by remember { mutableStateOf<Held?>(null) }
    val measurer = rememberTextMeasurer(600)
    val phase by rememberInfiniteTransition(label = "flow").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "phase")
    val name = Words.get(R.string.game_canvas)

    fun isNear(): Boolean = camera.k >= NEAR
    fun socketAt(x: Float, y: Float): Pin? {
        if (!isNear()) return null
        val reach = 22f / camera.k
        return s.blocks.asSequence().filter { b -> board.rect(b).inflate(reach).contains(Offset(x, y)) }.flatMap { b -> b.part.sockets.map { Pin(b.id, it.id) } }.map { it to board.pin(it)!! }.map { (p, o) -> p to hypot(o.x - x, o.y - y) }.filter { it.second < minOf(reach, 17f) }.minByOrNull { it.second }?.first
    }
    fun jackAt(x: Float, y: Float): Int? {
        val reach = 26f / camera.k
        return s.blocks.filter { it.part.hasJacks }.flatMap { b -> if (b.device == null) listOf(b.id to board.jack(b).first) else { val f = board.frame(s.device(b.device)!!); val at = board.jack(b).first.y; listOf(b.id to Offset(f.left, at), b.id to Offset(f.right, at)) } }
            .map { (id, o) -> id to hypot(o.x - x, o.y - y) }.filter { it.second < reach }.minByOrNull { it.second }?.first
    }
    /** What a cable falls on: anywhere inside a device will do. */
    fun plugAt(x: Float, y: Float): Int? = jackAt(x, y) ?: s.blocks.firstOrNull { it.device == null && it.part.hasJacks && board.rect(it).inflate(8f).contains(Offset(x, y)) }?.id ?: s.devices.lastOrNull { board.frame(it).contains(Offset(x, y)) }?.let { s.part(it.id, Part.PORTS)?.id }
    fun blockAt(x: Float, y: Float): Block? = s.blocks.lastOrNull { (it.device == null || camera.k >= FAR) && board.rect(it).contains(Offset(x, y)) }
    fun wireAt(x: Float, y: Float): Pick? {
        val reach = 14f / camera.k
        val line = if (isNear()) s.lines.map { it.id to far(ways[it.id].orEmpty(), x, y) }.filter { it.second < reach }.minByOrNull { it.second } else null
        val cable = s.cables.map { it.id to far(ways[it.id].orEmpty(), x, y) }.filter { it.second < reach }.minByOrNull { it.second }
        return if (line != null && line.second <= (cable?.second ?: Float.MAX_VALUE)) Pick(Pick.Kind.LINE, line.first) else cable?.let { Pick(Pick.Kind.CABLE, it.first) }
    }
    fun drop(h: Held, x: Float, y: Float) {
        when (h) {
            is Held.Line -> {
                // The nearest suitable socket of the block under the finger is meant when the finger misses.
                val fit = Drawing.targets(s, h.from)
                val b = blockAt(x, y)
                val to = socketAt(x, y) ?: fit.filter { it.block == b?.id }.minByOrNull { board.pin(it)!!.let { o -> hypot(o.x - x, o.y - y) } }
                if (to != null && to != h.from) actions.join(h.from, to)
            }
            is Held.Cord -> plugAt(x, y)?.takeIf { it != h.from }?.let { actions.cable(h.from, it) }
            is Held.Move -> { val d = s.device(s.block(h.block)?.device); actions.move(h.block, x - h.dx - (d?.x ?: 0f), y - h.dy - (d?.y ?: 0f)) }
            is Held.MoveDevice -> actions.moveDevice(h.device, x - h.dx, y - h.dy)
        }
    }
    val grips = Grips<Held>(
        onTap = { x, y ->
            val a = armed
            val socket = socketAt(x, y)
            val jack = if (socket == null) jackAt(x, y) else null
            armed = null
            when {
                a is Held.Line && (socket != null && socket != a.from || Drawing.targets(s, a.from).any { it.block == blockAt(x, y)?.id }) -> drop(a, x, y)
                a is Held.Cord && plugAt(x, y).let { it != null && it != a.from } -> drop(a, x, y)
                socket != null && a != Held.Line(socket) -> armed = Held.Line(socket)
                jack != null && a != Held.Cord(jack) -> armed = Held.Cord(jack)
                else -> actions.pick(blockAt(x, y)?.let { Pick(Pick.Kind.BLOCK, it.id) } ?: wireAt(x, y) ?: s.devices.lastOrNull { board.frame(it).contains(Offset(x, y)) }?.let { Pick(Pick.Kind.DEVICE, it.id) })
            }
        },
        onDoubleTap = { x, y -> s.devices.lastOrNull { board.frame(it).contains(Offset(x, y)) }?.let { d -> board.frame(d).let { camera.show(it.left, it.top, it.right, it.bottom) } } ?: board.all.let { camera.show(it.left, it.top, it.right, it.bottom, 1f) } },
        pull = { x, y -> socketAt(x, y)?.let { Held.Line(it) } ?: jackAt(x, y)?.let { Held.Cord(it) } },
        lift = { x, y ->
            val b = blockAt(x, y)
            if (b != null) board.rect(b).let { Held.Move(b.id, x - it.left, y - it.top) } else s.devices.lastOrNull { board.frame(it).contains(Offset(x, y)) }?.let { Held.MoveDevice(it.id, x - it.x, y - it.y) }
        },
        onDrop = { h, x, y -> armed = null; drop(h, x, y) }
    )

    // A thing that has come from another tab must be seen at once.
    val count = s.devices.size + s.blocks.count { it.device == null }
    var shown by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(camera.view, toShow, board) {
        if (camera.view.width <= 0f) return@LaunchedEffect
        if (toShow != null) {
            shown = count
            val r = when (toShow.kind) {
                Pick.Kind.DEVICE -> s.device(toShow.id)?.let(board::frame); Pick.Kind.BLOCK -> s.block(toShow.id)?.let { b -> s.device(b.device)?.let(board::frame) ?: board.rect(b).inflate(120f) }
                Pick.Kind.CABLE -> s.cables.firstOrNull { it.id == toShow.id }?.let { c -> board.ends(c)?.let { (a, b) -> Rect(minOf(a.first.x, b.first.x), minOf(a.first.y, b.first.y), maxOf(a.first.x, b.first.x), maxOf(a.first.y, b.first.y)).inflate(60f) } }; else -> null
            }
            if (r != null) camera.show(r.left, r.top, r.right, r.bottom) else if (!camera.isSet) board.all.let { camera.show(it.left, it.top, it.right, it.bottom, 1f) }
            onShown()
        } else if (!camera.isSet || count > shown) { shown = count; board.all.let { camera.show(it.left, it.top, it.right, it.bottom, 1f) } }
    }

    Canvas(modifier.fillMaxSize().testTag("game_canvas").semantics { contentDescription = name }.surface(camera, hand, grips)) {
        if (!camera.isSet) return@Canvas
        ground(k, camera.x * camera.scale, camera.y * camera.scale, 24f * camera.scale * if (camera.k < 0.5f) 2 else 1)
        val held = hand.held ?: armed
        LogicPainter(this, live, board, ways, camera, k, measurer, pick, trouble, phase).paint(held, if (hand.held != null) Offset(hand.x, hand.y) else null)
    }
}

/** Below [FAR] a device is a closed box, from [NEAR] on its sockets can be taken, from [CLOSE] on blocks show what is in them. */
internal const val FAR = 0.3f
internal const val NEAR = 0.75f
internal const val CLOSE = 1.35f

/** Draws one picture of the canvas. */
private class LogicPainter(
    private val d: DrawScope, private val live: Live, private val board: Board, private val ways: Map<Int, List<Offset>>, private val camera: Camera, private val k: Skin, private val m: TextMeasurer, private val pick: Pick?, private val trouble: Int?, private val phase: Float
) {
    private val g = live.game
    private val s = g.scheme
    private val look = live.look
    private val u = camera.scale
    private val dp = d.density
    private fun Rect.toView() = Rect(camera.toView(left, top), camera.toView(right, bottom))
    private fun Offset.toView() = camera.toView(x, y)
    private fun isSeen(r: Rect) = r.right > 0 && r.bottom > 0 && r.left < d.size.width && r.top < d.size.height
    private val small = k.text(12, FontWeight.SemiBold)
    private val bold = k.text(13, FontWeight.Bold)
    private var held: Held? = null

    fun paint(held: Held?, finger: Offset?) {
        this.held = held
        s.devices.forEach { device(it) }
        s.cables.forEach { cable(it) }
        s.lines.forEach { l -> line(l.id, l.from) }
        if (camera.k >= FAR) s.blocks.filter { it.device != null }.forEach { inner(it) }
        s.blocks.filter { it.device == null }.forEach { outer(it) }
        jacks()
        if (held is Held.Line) targets(held.from)
        if (finger != null) follow(held, finger)
    }

    private fun box(r: Rect, fill: Color, edge: Color?, thick: Float = 1.5f, round: Float = 12f, isMarked: Boolean = false) = with(d) {
        val c = CornerRadius(if (k.isDraft) 0f else (round * dp).coerceAtMost(r.height / 4))
        if (!k.isDraft) drawRoundRect(Color(0x22102030), r.topLeft + Offset(0f, 2 * dp), r.size, c)
        drawRoundRect(fill, r.topLeft, r.size, c)
        if (edge != null) drawRoundRect(edge, r.topLeft, r.size, c, style = Stroke(thick * dp))
        if (isMarked) drawRoundRect(k.of(Tone.ACCENT), r.topLeft - Offset(4 * dp, 4 * dp), Size(r.width + 8 * dp, r.height + 8 * dp), c, style = Stroke(2f * dp))
        if (k.isDraft && r.width > 60 * dp) listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight).forEach { o -> drawLine(k.line, o - Offset(4 * dp, 0f), o + Offset(4 * dp, 0f), dp); drawLine(k.line, o - Offset(0f, 4 * dp), o + Offset(0f, 4 * dp), dp) }
    }

    private fun device(x: Device) = with(d) {
        val r = board.frame(x).toView()
        if (!isSeen(r)) return@with
        val isDead = g.plant.ofDevice(x.id)?.isBroken == true
        val isLacking = Drawing.lacks(s, x.id).isNotEmpty()
        val isRouter = s.part(x.id, Part.ROUTES) != null
        val edge = if (isDead) k.bad else if (isLacking) k.warn else if (k.isDraft) k.ink else null
        val tint = if (k.isDraft) k.frame else if (isRouter) Color(0xFFE2DAEC) else k.frame
        box(r, tint, edge, if (k.isDraft) 2f else 1.5f, 18f, pick == Pick(Pick.Kind.DEVICE, x.id))
        val isOpen = camera.k >= FAR
        val head = if (isOpen) Drawing.HEAD * u else 22 * dp
        val color = if (k.isDraft) k.ink else if (isRouter) k.self else k.traffic
        val side = Words.of(x)
        val free = s.freePorts(x.id); val total = s.totalPorts(x.id)
        val ports = Words.get(R.string.game_ports_used, total - free, total)
        val y = r.top + ((head - 17 * dp) / 2).coerceAtLeast(3 * dp)
        if (isOpen && camera.k < 0.7f) {
            // The bar is too thin for a name here, so the name stands over the frame.
            label(m, side, bold.copy(color = color), r.left, r.top - 19 * dp, maxOf(r.width, 130 * dp), 1)
        } else if (isOpen) {
            val w = label(m, side, bold.copy(color = color), r.left + 10 * dp, y, if (r.width > 250 * dp) r.width * 0.56f else r.width - 20 * dp)
            if (r.width > 250 * dp) label(m, ports, small.copy(color = if (free == 0) k.warn else k.sub), r.left + 16 * dp + w, y + dp, r.width - w - 26 * dp, 2)
            if (k.isDraft) drawLine(k.ink, Offset(r.left, r.top + head), Offset(r.right, r.top + head), dp)
        } else {
            label(m, side, bold.copy(color = color), r.left + 8 * dp, r.top + 8 * dp, r.width - 16 * dp, 1)
            label(m, ports, small.copy(color = if (free == 0) k.warn else k.sub), r.left + 8 * dp, r.top + 26 * dp, r.width - 16 * dp, 1)
            val busy = s.cablesOf(s.part(x.id, Part.PORTS)?.id ?: 0).maxOfOrNull { load(it) } ?: 0.0
            if (r.height > 62 * dp) gauge(Offset(r.left + 12 * dp, r.top + 48 * dp), Size(r.width - 24 * dp, 7 * dp), busy, k.of(toneOf(busy)), k)
        }
        if (isOpen && s.inside(x.id).size == 1) label(m, Words.get(R.string.game_device_empty), small.copy(color = k.warn), r.left, r.bottom + 5 * dp, maxOf(r.width, 170 * dp), 1)
    }

    private fun load(c: Cable): Double = listOf(c.a, c.b).mapNotNull { b -> s.block(b)?.device?.let { s.part(it, Part.MMU)?.id } ?: b }.mapNotNull { look.report.ports[it to c.id]?.load }.maxOrNull() ?: look.report.cables[c.id]?.let { maxOf(it.first, it.second) / (c.speed * c.lanes) } ?: 0.0

    private fun inner(b: Block) = with(d) {
        val h = held as? Held.Move
        val r = board.rect(b).toView()
        if (!isSeen(r) || h?.block == b.id) return@with
        val state = BlockWords.state(live, b)
        val isWaiting = Drawing.lacks(s, b.device!!).any { it.block == b.id }
        val edge = when { isWaiting -> k.warn; state.tone == Tone.BAD -> k.bad; state.tone == Tone.WARN -> k.warn; else -> if (k.isDraft) k.ink else null }
        box(r, if (isWaiting) k.warnCard else k.card, edge, 1.5f, 12f, pick == Pick(Pick.Kind.BLOCK, b.id) || trouble == b.id)
        if (camera.k < 0.58f) { if (r.width >= 36 * dp && r.height >= 15 * dp) label(m, Words.of(b.part), small, r.left + 2 * dp, r.top + (r.height - 16 * dp) / 2, r.width - 4 * dp, 1); return@with }
        val width = r.width - 10 * dp
        val lines = if (camera.k >= CLOSE) BlockWords.details(live, b) else emptyList()
        if (camera.k >= CLOSE) {
            label(m, Words.of(b.part), bold, r.left + 9 * dp, r.top + 6 * dp, r.width * 0.55f)
            label(m, state.text, small.copy(color = k.of(state.tone)), r.left + r.width * 0.45f, r.top + 7 * dp, r.width * 0.55f - 9 * dp, 2)
            if (b.part == Part.MMU || b.part == Part.SCHEDULER) queues(b, Rect(r.left + 9 * dp, r.top + 26 * dp, r.right - 9 * dp, r.bottom - 5 * dp))
            else clipRect(r.left, r.top, r.right, r.bottom) { lines.take(((r.height - 26 * dp) / (15 * dp)).toInt()).forEachIndexed { i, (text, tone) -> label(m, text, small.copy(color = k.of(tone)), r.left + 9 * dp, r.top + (25 + i * 15) * dp, r.width - 18 * dp) } }
        } else {
            val top = r.top + (r.height - 34 * dp).coerceAtLeast(0f) / 2
            val isTall = r.height >= 34 * dp
            label(m, Words.of(b.part), bold, r.left + 5 * dp, if (isTall) top else r.top + (r.height - 17 * dp) / 2, width, 1)
            if (isTall) label(m, if (isWaiting) Words.get(R.string.game_waits) else state.text, small.copy(color = if (isWaiting) k.warn else k.of(state.tone)), r.left + 5 * dp, top + 17 * dp, width, 1)
        }
    }

    /** The memory of a device the way packets see it: every port with its three queues. */
    private fun queues(b: Block, r: Rect) = with(d) {
        val mmu = s.part(b.device ?: return@with, Part.MMU)?.id ?: return@with
        val ports = look.report.ports.filterKeys { it.first == mmu }.entries.sortedByDescending { it.value.load }.take((r.width / (26 * dp)).toInt().coerceIn(1, 8))
        if (ports.isEmpty()) { label(m, Words.get(R.string.game_queues_empty), small.copy(color = k.sub), r.left, r.top, r.width); return@with }
        val w = minOf(r.width / ports.size, 44 * dp)
        ports.forEachIndexed { i, (_, p) ->
            val x = r.left + i * w
            Queue.entries.forEach { q ->
                val bar = (w - 8 * dp) / 3
                val want = p.wants[q.ordinal] / p.capacity.coerceAtLeast(1.0)
                val lost = if (p.wants[q.ordinal] <= 0) 0.0 else 1 - p.passes[q.ordinal] / p.wants[q.ordinal]
                val at = Offset(x + q.ordinal * bar, r.top); val size = Size(bar - 2 * dp, r.height)
                drawRect(if (k.isDraft) k.bar else k.grid, at, size)
                val h = (size.height * want.coerceIn(0.0, 1.0)).toFloat().let { if (want > 0) maxOf(it, 3 * dp) else 0f }
                drawRect(if (lost > 0.03) k.bad else listOf(k.self, k.traffic, k.good)[q.ordinal], Offset(at.x, at.y + size.height - h), Size(size.width, h))
            }
        }
    }

    private fun outer(b: Block) = with(d) {
        if ((held as? Held.Move)?.block == b.id) return@with
        val r = board.rect(b).toView()
        if (!isSeen(r)) return@with
        val state = BlockWords.state(live, b)
        val isBad = state.tone == Tone.WARN || state.tone == Tone.BAD
        box(r, if (isBad) k.warnCard else k.card, if (isBad) k.of(state.tone) else if (k.isDraft) k.ink else null, 1.5f, 14f, pick == Pick(Pick.Kind.BLOCK, b.id) || trouble == b.id)
        val color = if (isBad) k.of(state.tone) else if (k.isDraft) k.ink else k.traffic
        val size = minOf(20 * dp, r.height * 0.4f)
        val name = Words.of(g, b)
        // From afar the name does not fit into the box, so it stands under it.
        if (camera.k < 0.7f) { sign(b, Offset(r.center.x - size / 2, r.center.y - size / 2), size, color); if (camera.k >= FAR) label(m, name, small, r.center.x - 48 * dp, r.bottom + 3 * dp, 96 * dp, 1); return@with }
        sign(b, Offset(r.left + 9 * dp, r.top + 9 * dp), size, color)
        val x = r.left + 15 * dp + size
        if (r.height < 44 * dp) { label(m, name, small, x, r.top + 6 * dp, r.right - x - 5 * dp); return@with }
        label(m, name, if (camera.k < 0.9f) small else bold, x, r.top + 10 * dp, r.right - x - 6 * dp)
        label(m, state.text, small.copy(color = k.of(state.tone)), r.left + 9 * dp, r.bottom - 21 * dp, r.width - 14 * dp)
        if (camera.k >= CLOSE) BlockWords.details(live, b).take(1).forEach { (text, tone) -> label(m, text, small.copy(color = k.of(tone)), r.left + 9 * dp, r.bottom - 38 * dp, r.width - 14 * dp) }
    }

    private fun sign(b: Block, at: Offset, size: Float, color: Color) = with(d) {
        when (b.part) {
            Part.HOME -> house(g.city.building(b.ref)?.kind ?: Kind.HOUSE, at, size, color, 1.8f * dp)
            Part.NEIGHBOUR -> globe(at, size, color, 1.6f * dp)
            Part.CACHE -> { drawRect(color, at, Size(size, size), style = Stroke(1.8f * dp)); (1..2).forEach { drawLine(color, at + Offset(0f, size * it / 3), at + Offset(size, size * it / 3), 1.4f * dp) } }
            else -> { drawCircle(color, size * 0.35f, at + Offset(size * 0.4f, size * 0.4f), style = Stroke(1.8f * dp)); drawLine(color, at + Offset(size * 0.66f, size * 0.66f), at + Offset(size, size), 2 * dp) }
        }
    }

    private fun cable(c: Cable) = with(d) {
        val points = (ways[c.id]?.takeIf { it.size > 1 } ?: simple(c) ?: return@with).map { it.toView() }
        val lay = g.plant.lay(c.id)
        val isOff = lay != null && (!lay.isReady || lay.isTorn)
        val isPicked = pick == Pick(Pick.Kind.CABLE, c.id)
        val load = load(c)
        val color = if (isOff) k.sub else if (load > 0.97 || lay?.isFound == true && lay.loss > 0) k.bad else if (load > 0.85) k.warn else k.traffic
        val path = bent(points, if (k.isDraft) 0f else 8 * dp)
        val thick = (2.2f + minOf(c.lanes, 48) / 16f) * dp * if (isPicked) 1.6f else 1f
        wire(path, color, k, thick, isOff, if (!isOff && (look.report.cables[c.id]?.let { it.first + it.second } ?: 0.0) > 0.01) phase else null)
        if (lay?.isTorn == true) points[points.size / 2].let { o -> drawLine(k.bad, o - Offset(7 * dp, 7 * dp), o + Offset(7 * dp, 7 * dp), 3 * dp); drawLine(k.bad, o + Offset(-7 * dp, 7 * dp), o + Offset(7 * dp, -7 * dp), 3 * dp) }
    }
    private fun simple(c: Cable): List<Offset>? = board.ends(c)?.let { (a, b) -> Wires.simple(Ask(0, a.first.x, a.first.y, a.second, b.first.x, b.first.y, b.second), 12f).map { Offset(it.first, it.second) } }

    private fun line(id: Int, from: Pin) = with(d) {
        val isInner = s.block(from.block)?.device != null
        if (isInner && camera.k < FAR) return@with
        val l = s.lines.first { it.id == id }
        val points = ways[id]?.takeIf { it.size > 1 } ?: run { val a = board.pin(l.from) ?: return@with; val b = board.pin(l.to) ?: return@with; Wires.simple(Ask(0, a.x, a.y, board.side(l.from), b.x, b.y, board.side(l.to)), 8f).map { Offset(it.first, it.second) } }
        val signal = s.block(from.block)?.part?.socket(from.socket)?.signal ?: Signal.TRAFFIC
        val thick = (if (signal == Signal.TRAFFIC) 2f else 1.7f) * dp * if (pick == Pick(Pick.Kind.LINE, id)) 2f else 1f
        wire(bent(points.map { it.toView() }, if (k.isDraft) 0f else 6 * dp), k.of(signal), k, thick, signal != Signal.TRAFFIC)
    }

    private fun socket(at: Offset, color: Color, isLit: Boolean = false, isBig: Boolean = false) = with(d) {
        val r = (if (isBig) 6.5f else 4.5f) * dp * if (isLit) 1.5f else 1f
        if (k.isDraft) { drawRect(if (isLit) color else k.back, at - Offset(r, r), Size(r * 2, r * 2)); drawRect(color, at - Offset(r, r), Size(r * 2, r * 2), style = Stroke(1.8f * dp)) }
        else { drawCircle(if (isLit) color else Color.White, r, at); drawCircle(color, r, at, style = Stroke(2.6f * dp)) }
    }

    private fun jacks() = with(d) {
        if (camera.k >= 0.58f) s.blocks.forEach { b ->
            if ((held as? Held.Move)?.block == b.id || !isSeen(board.rect(b).toView().inflate(20f))) return@forEach
            b.part.sockets.forEach { x ->
                val pin = Pin(b.id, x.id)
                val isOpen = b.device != null && Drawing.lacks(s, b.device!!).any { it.block == b.id && it.socket == x.id }
                val at = board.pin(pin)!!.toView()
                if (x.id == "session" && b.device == null && s.blocks.none { it.part == Part.BGP }) return@forEach
                socket(at, if (isOpen) k.bad else k.of(x.signal), held == Held.Line(pin))
                if (camera.k >= 2f) { val t = small.copy(color = k.sub); when (x.side) { Side.LEFT -> label(m, Words.socket(x.id), t, at.x + 9 * dp, at.y - 8 * dp, 70 * dp); Side.RIGHT -> label(m, Words.socket(x.id), t, at.x - 79 * dp, at.y - 8 * dp, 70 * dp, 2); Side.TOP -> label(m, Words.socket(x.id), t, at.x - 40 * dp, at.y - 22 * dp, 80 * dp, 1); Side.BOTTOM -> label(m, Words.socket(x.id), t, at.x - 40 * dp, at.y + 7 * dp, 80 * dp, 1) } }
            }
        }
        val isCord = held is Held.Cord
        s.blocks.filter { it.part.hasJacks }.forEach { b ->
            val isFrom = (held as? Held.Cord)?.from == b.id
            val color = if (isCord && !isFrom) k.of(Tone.ACCENT) else k.traffic
            val dev = s.device(b.device)
            if (dev == null) socket(board.jack(b).first.toView(), color, isFrom || isCord, true)
            else board.frame(dev).let { f -> val y = board.jack(b).first.y; socket(Offset(f.left, y).toView(), color, isFrom || isCord && s.freePorts(dev.id) > 0, true); socket(Offset(f.right, y).toView(), color, isFrom || isCord && s.freePorts(dev.id) > 0, true) }
        }
    }

    /** Every socket the line can go to lights up. */
    private fun targets(from: Pin) = Drawing.targets(s, from).forEach { p -> board.pin(p)?.let { socket(it.toView(), k.of(Tone.ACCENT), true) } }

    private fun follow(h: Held?, finger: Offset) = with(d) {
        val to = finger.toView()
        fun ghost(r: Rect) { val v = r.toView(); drawRoundRect(k.of(Tone.ACCENT).copy(alpha = 0.18f), v.topLeft, v.size, CornerRadius(if (k.isDraft) 0f else 12 * dp)); drawRoundRect(k.of(Tone.ACCENT), v.topLeft, v.size, CornerRadius(if (k.isDraft) 0f else 12 * dp), style = Stroke(2 * dp)) }
        when (h) {
            is Held.Line -> { val a = board.pin(h.from) ?: return@with; val side = board.side(h.from); val p = Wires.simple(Ask(0, a.x, a.y, side, finger.x, finger.y, opposite(side)), 8f); wire(bent(p.map { Offset(it.first, it.second).toView() }, 0f), k.of(Tone.ACCENT), k, 2.4f * dp); drawCircle(k.of(Tone.ACCENT), 7 * dp, to) }
            is Held.Cord -> { val b = s.block(h.from) ?: return@with; val (a, side) = board.jack(b, finger); val p = Wires.simple(Ask(0, a.x, a.y, side, finger.x, finger.y, opposite(side)), 12f); wire(bent(p.map { Offset(it.first, it.second).toView() }, 0f), k.of(Tone.ACCENT), k, 3.4f * dp); drawCircle(k.of(Tone.ACCENT), 8 * dp, to) }
            is Held.Move -> s.block(h.block)?.let { board.rect(it) }?.let { ghost(Rect(Offset(finger.x - h.dx, finger.y - h.dy), it.size)) }
            is Held.MoveDevice -> s.device(h.device)?.let(board::frame)?.let { ghost(Rect(Offset(finger.x - h.dx, finger.y - h.dy), it.size)) }
            null -> Unit
        }
    }
    private fun opposite(s: Side) = when (s) { Side.LEFT -> Side.RIGHT; Side.RIGHT -> Side.LEFT; Side.TOP -> Side.BOTTOM; Side.BOTTOM -> Side.TOP }
}
