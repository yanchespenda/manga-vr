package app.mangavr.core

import kotlin.math.abs

private const val RELEASE_GAP_MILLIS = 200L
private const val THRESHOLD = 0.5f

enum class Push { Left, Right, Up, Down }

/** How long the stick has to be up or down before that counts. Turning a page is over by then. */
private const val ZOOM_DELAY_SECONDS = 0.15f

/**
 * Zooming with a thumbstick that also turns the page. A push to the side is rarely quite straight, and must not zoom
 * the page it turns to.
 */
class StickZoom {
    private var heldSeconds = 0f
    private var isTurning = false

    /** [y] is 1 while the stick is up and -1 while it is down. Returns the same once it is meant as a zoom, or 0. */
    fun step(isSideways: Boolean, y: Float, seconds: Float): Float {
        val isReleased = !isSideways && y == 0f
        isTurning = !isReleased && (isTurning || isSideways)
        heldSeconds = if (isReleased || isTurning) 0f else heldSeconds + seconds

        return if (heldSeconds > ZOOM_DELAY_SECONDS) y else 0f
    }
}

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
