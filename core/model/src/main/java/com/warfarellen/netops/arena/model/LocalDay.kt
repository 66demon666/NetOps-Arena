package com.warfarellen.netops.arena.model

import java.util.TimeZone

private const val DAY_MILLIS = 86_400_000L

/** Days since the epoch in the local calendar (java.time needs API 26, the app supports 24). */
fun localEpochDay(
    nowMillis: Long = System.currentTimeMillis(),
    zone: TimeZone = TimeZone.getDefault()
): Long = Math.floorDiv(nowMillis + zone.getOffset(nowMillis), DAY_MILLIS)
