package com.datazone.tooth.domain

/** Persist both deadlines. Elapsed time survives clock changes within a boot. */
data class Attempts(
    val failures: Int = 0,
    val untilWall: Long = 0,
    val untilElapsed: Long = 0,
    val boot: Int = -1,
) {
    fun remainingMillis(now: DeviceTime): Long = when {
        failures < 5 -> 0L
        boot == now.boot && boot >= 0 -> untilElapsed - now.elapsed
        else -> untilWall - now.wall
    }.coerceIn(0L, 900_000L)

    fun failed(now: DeviceTime): Attempts {
        val count = (failures + 1).coerceAtMost(10)
        val delay = if (count < 5) 0 else (30_000L shl (count - 5)).coerceAtMost(900_000L)
        return Attempts(count, now.wall + delay, now.elapsed + delay, now.boot)
    }
}

data class DeviceTime(val wall: Long, val elapsed: Long, val boot: Int)

class IdleTimer(startMillis: Long) {
    private var lastInput = startMillis
    fun remaining(now: Long, minutes: Int): Long =
        (minutes * 60_000L - (now - lastInput)).coerceAtLeast(0L)

    /** Late input must never revive an expired session. */
    fun touch(now: Long, minutes: Int): Boolean {
        if (remaining(now, minutes) == 0L) return false
        lastInput = now
        return true
    }
}
