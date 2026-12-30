package com.zenkai.recorder.rec.engine

/**
 * Adaptive soft thermal controller: proactively trims video bitrate before the device reaches
 * severe heat so long 120/144/185 Hz sessions keep recording without hard stops, and smoothly
 * restores full bitrate once the device cools down. Frame rate and resolution remain untouched.
 */
class Heat {
    enum class Severity { NONE, WARM, HOT }

    /** Smooth 6-step bitrate curve from 100% down to 40%. */
    private val shares = doubleArrayOf(1.00, 0.88, 0.76, 0.64, 0.52, 0.40)

    var level: Int = 0
        private set
    private var changed = Long.MIN_VALUE / 2
    private var coolSince = -1L

    /** Fraction of the target bitrate to apply now (0.40 .. 1.00). */
    val share: Double get() = shares[level.coerceIn(0, shares.lastIndex)]

    /** True whenever bitrate is currently stepped down below 100%. */
    val isThrottled: Boolean get() = level > 0

    val severity: Severity
        get() = when {
            level >= 3 -> Severity.HOT
            level >= 1 -> Severity.WARM
            else -> Severity.NONE
        }

    /**
     * Called once per second.
     * [status] is Android PowerManager thermal status (2 = moderate, 3 = severe, 4 = critical);
     * [room] is `getThermalHeadroom(10)` (0.85+ = warming up, 0.95+ = severe, NaN = unavailable).
     * Returns true whenever [share] changed and the encoder bitrate should be updated.
     */
    fun look(nowMs: Long, status: Int, room: Float): Boolean {
        val severe = status >= 3 || (!room.isNaN() && room >= 0.95f)
        val moderate = !severe && (status == 2 || (!room.isNaN() && room >= 0.85f))
        val cool = status <= 1 && (room.isNaN() || room < 0.78f)

        if (!cool) coolSince = -1L else if (coolSince < 0L) coolSince = nowMs

        if (severe && level < shares.lastIndex && nowMs - changed >= 15_000L) {
            level++
            changed = nowMs
            return true
        }
        if (moderate && level < 2 && nowMs - changed >= 20_000L) {
            level++
            changed = nowMs
            return true
        }
        if (cool && level > 0 && nowMs - coolSince >= 45_000L && nowMs - changed >= 30_000L) {
            level--
            changed = nowMs
            return true
        }
        return false
    }
}
