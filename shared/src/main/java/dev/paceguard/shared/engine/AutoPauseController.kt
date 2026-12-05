package dev.paceguard.shared.engine

enum class AutoPauseAction {
    NONE,
    AUTO_PAUSE,
    AUTO_RESUME
}

/**
 * Pure state machine that automatically pauses a run after continuous stoppage
 * once initial movement has started, and resumes immediately when running/stepping resumes.
 */
class AutoPauseController(
    private val stopThresholdMps: Double = 0.5,
    private val resumeThresholdMps: Double = 0.8,
    private val stopHoldMs: Long = 5_000L
) {
    private var hasStartedMoving = false
    private var stopSinceMs: Long? = null

    var isAutoPaused: Boolean = false
        private set

    fun reset() {
        hasStartedMoving = false
        stopSinceMs = null
        isAutoPaused = false
    }

    fun onManualPauseStateChanged(manuallyPaused: Boolean) {
        stopSinceMs = null
        if (!manuallyPaused) {
            isAutoPaused = false
        }
    }

    fun evaluate(
        nowMs: Long,
        enabled: Boolean,
        isManuallyPaused: Boolean,
        speedMps: Double,
        cadenceSpm: Int
    ): AutoPauseAction {
        if (!enabled || isManuallyPaused) {
            stopSinceMs = null
            if (!enabled && isAutoPaused) {
                isAutoPaused = false
                return AutoPauseAction.AUTO_RESUME
            }
            return AutoPauseAction.NONE
        }

        val isMoving = speedMps >= resumeThresholdMps || cadenceSpm >= 60
        if (isMoving) {
            hasStartedMoving = true
            stopSinceMs = null
            if (isAutoPaused) {
                isAutoPaused = false
                return AutoPauseAction.AUTO_RESUME
            }
            return AutoPauseAction.NONE
        }

        if (!hasStartedMoving || isAutoPaused) {
            return AutoPauseAction.NONE
        }

        val isStopped = speedMps < stopThresholdMps && cadenceSpm < 40
        if (!isStopped) {
            stopSinceMs = null
            return AutoPauseAction.NONE
        }

        val start = stopSinceMs
        if (start == null) {
            stopSinceMs = nowMs
            return AutoPauseAction.NONE
        }

        if (nowMs - start >= stopHoldMs) {
            isAutoPaused = true
            stopSinceMs = null
            return AutoPauseAction.AUTO_PAUSE
        }

        return AutoPauseAction.NONE
    }
}
