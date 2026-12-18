package dev.rullino.roll

/**
 * State of the loaded roll. P4.1 only shows the counter; shooting, development and the lab
 * wait (F-005, F-006) arrive in P4.3–P4.4.
 */
data class RollState(val capacity: Int = DEFAULT_CAPACITY, val exposed: Int = 0) {
    init {
        require(capacity > 0) { "capacity must be positive" }
        require(exposed in 0..capacity) { "exposed out of range" }
    }

    val remaining: Int get() = capacity - exposed
    val isFinished: Boolean get() = exposed == capacity

    fun expose(): RollState {
        check(!isFinished) { "roll finished" }
        return copy(exposed = exposed + 1)
    }

    companion object {
        /** F-006: 27 exposures, like a disposable camera. */
        const val DEFAULT_CAPACITY = 27
    }
}
