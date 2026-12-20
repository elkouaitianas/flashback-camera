package dev.rullino.roll

/** Shooting style (F-001, F-006). */
enum class RollStyle {
    /** "Usa e getta": film locked for the whole roll, photos hidden until the lab is done. */
    DISPOSABLE,

    /** "Libero": photos at once in the gallery, film changeable at any time. */
    FREE,
}

enum class RollStatus { LOADED, LAB, DEVELOPED }

/** Time "in the lab" after the roll is closed (F-005). */
enum class LabDuration(val millis: Long) {
    IMMEDIATE(0L),
    ONE_HOUR(60L * 60 * 1000),
    ONE_DAY(24L * 60 * 60 * 1000),
}

/** Roll rules, kept free of Android so they can be unit-tested. */
object RollRules {
    /** F-006: 27 exposures. */
    const val CAPACITY = 27

    /** Short roll for testing the lab on the phone (prototype setting). */
    const val TEST_CAPACITY = 3

    /** "Usa e getta" locks the film once the first frame is exposed. */
    fun canChangePreset(style: RollStyle, exposed: Int): Boolean = style == RollStyle.FREE || exposed == 0

    fun isFull(exposed: Int, capacity: Int): Boolean = exposed >= capacity

    /** When a roll closed at [closedAt] comes out of the lab. "Libero" needs no lab. */
    fun readyAt(style: RollStyle, closedAt: Long, duration: LabDuration): Long =
        if (style == RollStyle.FREE) closedAt else closedAt + duration.millis

    /** Milliseconds left in the lab (0 = ready). */
    fun remaining(now: Long, readyAt: Long): Long = (readyAt - now).coerceAtLeast(0L)

    /** Frames hidden from the user: everything shot on a "Usa e getta" roll before development. */
    fun isHidden(style: RollStyle, status: RollStatus): Boolean =
        style == RollStyle.DISPOSABLE && status != RollStatus.DEVELOPED
}
