package app.mangavr.core

import kotlin.math.abs

private const val RELEASE_GAP_MILLIS = 200L
private const val THRESHOLD = 0.5f

enum class Push { Left, Right, Up, Down }

/** A held thumbstick arrives as a stream of scroll events. This reports one [Push] until the stick is released. */
class StickPushDetector {
    private var lastEventMillis: Long? = null
    private var sumX = 0f
    private var sumY = 0f
    private var isReported = false

    /** [x] grows to the right and [y] grows downwards. */
    fun onScroll(x: Float, y: Float, timeMillis: Long): Push? {
        val isNewPush = lastEventMillis?.let { timeMillis - it > RELEASE_GAP_MILLIS } ?: true
        lastEventMillis = timeMillis
        if (isNewPush) {
            sumX = 0f
            sumY = 0f
            isReported = false
        }
        sumX += x
        sumY += y
        if (isReported || maxOf(abs(sumX), abs(sumY)) < THRESHOLD) return null
        isReported = true

        return when {
            abs(sumX) > abs(sumY) -> if (sumX > 0) Push.Right else Push.Left
            else -> if (sumY > 0) Push.Down else Push.Up
        }
    }
}
