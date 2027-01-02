package com.warfarellen.netops.arena.game.core

import kotlin.math.PI
import kotlin.math.cos

/** Game time is real time: milliseconds since the midnight before the first day, by the clock of the player. */
object Clock {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY = 24 * HOUR

    fun day(time: Long): Int = Math.floorDiv(time, DAY).toInt() + 1
    fun hour(time: Long): Double = Math.floorMod(time, DAY).toDouble() / HOUR
    fun isNight(time: Long): Boolean = hour(time).let { it < 9 || it >= 21 }
    /** The evening when most subscribers are at home. */
    fun isPeak(time: Long): Boolean = hour(time).let { it >= 19 && it < 23 }
    fun midnight(time: Long): Long = Math.floorDiv(time, DAY) * DAY

    /** The moment [hours] of daytime after [from]: nobody waits for an answer at night. */
    fun due(from: Long, hours: Double): Long {
        var at = from
        var left = (hours * HOUR).toLong()
        while (true) {
            val midnight = midnight(at)
            at = maxOf(at, midnight + 9 * HOUR)
            val today = (midnight + 21 * HOUR - at).coerceAtLeast(0)
            if (left <= today) return at + left
            left -= today
            at = midnight + DAY
        }
    }

    /** How much of their peak people at home use at [hour]: the night is almost empty, the top is at nine in the evening. */
    fun home(hour: Double): Double {
        val past = (hour + 24 - 4.5) % 24
        val wave = 0.5 - 0.5 * cos(PI * if (past < 16.5) past / 16.5 else 1 + (past - 16.5) / 7.5)
        return 0.1 + 0.5 * wave + 0.4 * wave * wave * wave * wave
    }
    /** The same for offices, schools and factories. */
    fun work(hour: Double): Double = when { hour < 7 || hour >= 20 -> 0.05; hour < 9 -> 0.05 + (hour - 7) * 0.4; hour < 17 -> 0.95; else -> (0.95 - (hour - 17) * 0.3).coerceAtLeast(0.05) }
}

/** A chain of random numbers that is saved with the game: the same seed always gives the same game. */
@kotlinx.serialization.Serializable
data class Dice(val seed: Long) {
    /** The next state and the generator of this move. */
    fun roll(): Pair<Dice, kotlin.random.Random> = Dice(seed * 6364136223846793005L + 1442695040888963407L) to kotlin.random.Random(seed xor 0x5DEECE66DL)
}
