package app.mangavr.core

import kotlin.math.abs
import kotlin.math.exp

/** How fast the speed follows the thumbstick, and how fast a fling dies out, per second. */
private const val FOLLOW = 10f
private const val FRICTION = 4f
private const val STANDSTILL = 0.01f

/** Movement with some weight: it speeds up and slows down instead of starting and stopping at once. */
class Glide {
    private var speed = 0f

    val isMoving: Boolean get() = speed != 0f

    /** The distance to move in the next [seconds]. [wanted] is the speed the user asks for, 0 to let it run out. */
    fun step(seconds: Float, wanted: Float): Float {
        val target = speed + (wanted - speed) * approach(if (wanted == 0f) FRICTION else FOLLOW, seconds)
        speed = if (wanted == 0f && abs(target) < STANDSTILL) 0f else target

        return speed * seconds
    }

    fun fling(speed: Float) {
        this.speed = speed
    }

    /** Covers about [distance] before it stands still. */
    fun travel(distance: Float) = fling(distance * FRICTION)

    fun stop() = fling(0f)
}

/** The part of the way to a target to cover in [seconds], so that the speed does not depend on the frame rate. */
fun approach(rate: Float, seconds: Float): Float = 1 - exp(-rate * seconds)
