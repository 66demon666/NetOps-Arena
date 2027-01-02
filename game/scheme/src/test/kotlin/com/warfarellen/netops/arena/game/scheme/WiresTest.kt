package com.warfarellen.netops.arena.game.scheme

import com.warfarellen.netops.arena.game.core.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WiresTest {
    private fun isStraight(p: List<Pair<Float, Float>>) = p.zipWithNext().all { (a, b) -> a.first == b.first || a.second == b.second }

    @Test fun `a wire goes around what stands in its way and ends in its sockets`() {
        val wall = Box(100f, 0f, 160f, 200f)
        val p = Wires.lay(listOf(wall), listOf(Ask(1, 50f, 93f, Side.RIGHT, 214f, 107f, Side.LEFT)), 10f).getValue(1)
        assertEquals(50f to 93f, p.first()); assertEquals(214f to 107f, p.last())
        assertTrue("$p", isStraight(p))
        assertTrue("$p", p.zipWithNext().none { (a, b) -> minOf(a.first, b.first) < 160 && maxOf(a.first, b.first) > 100 && minOf(a.second, b.second) < 200 && maxOf(a.second, b.second) > 0 })
    }

    @Test fun `all wires of the usual schemes have right angles and do not cross blocks`() = Model.entries.forEach { m ->
        val s = Drawing.apply(Drawing.device(Scheme(), 1, m, 0f, 0f), 1, Drawing.usual(m), generateSequence(10) { it + 1 }.iterator())
        fun at(block: Int, socket: String) = s.block(block)!!.let { b -> Drawing.place(b.part, socket).let { (x, y) -> b.x + x to b.y + y } }
        val asks = s.lines.map { l -> val a = at(l.from.block, l.from.socket); val b = at(l.to.block, l.to.socket); Ask(l.id, a.first, a.second, s.block(l.from.block)!!.part.socket(l.from.socket)!!.side, b.first, b.second, s.block(l.to.block)!!.part.socket(l.to.socket)!!.side) }
        val ways = Wires.lay(s.blocks.map { Box(it.x, it.y, it.x + Drawing.W, it.y + Drawing.height(it.part)) }, asks, 6f)
        ways.forEach { (id, p) ->
            assertTrue("$m $id $p", isStraight(p) && p.size >= 2)
            s.blocks.forEach { b -> p.zipWithNext().forEach { (u, v) -> assertTrue("$m ${s.lines.first { it.id == id }} crosses ${b.part}: $p", !(minOf(u.first, v.first) < b.x + Drawing.W - 1 && maxOf(u.first, v.first) > b.x + 1 && minOf(u.second, v.second) < b.y + Drawing.height(b.part) - 1 && maxOf(u.second, v.second) > b.y + 1)) } }
        }
    }
}
