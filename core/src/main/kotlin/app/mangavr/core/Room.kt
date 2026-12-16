package app.mangavr.core

enum class Background { Dark, Passthrough }

private const val LENGTH_STEP_CM = 10
private const val TILT_STEP_DEGREES = 5
private val HEIGHTS_CM = 60..250
private val DISTANCES_CM = 80..300
private val TILTS_DEGREES = -45..45

/** How the page hangs in the reading room. A positive [tiltDegrees] leans its top away from the reader. */
data class RoomSettings(
    val heightCm: Int = 100,
    val distanceCm: Int = 110,
    val tiltDegrees: Int = 0,
    val background: Background = Background.Dark,
) {
    fun resize(steps: Int) = copy(heightCm = (heightCm + steps * LENGTH_STEP_CM).coerceIn(HEIGHTS_CM))

    fun move(steps: Int) = copy(distanceCm = (distanceCm + steps * LENGTH_STEP_CM).coerceIn(DISTANCES_CM))

    fun tilt(steps: Int) = copy(tiltDegrees = (tiltDegrees + steps * TILT_STEP_DEGREES).coerceIn(TILTS_DEGREES))
}

private const val MAX_ZOOM = 4f

/** The part of the page in view. [left] and [top] are fractions of the page, and so is what is visible: 1 / [scale]. */
data class Zoom(val scale: Float = 1f, val left: Float = 0f, val top: Float = 0f) {
    /** Keeps the spot at [x], [y] of the view, as fractions from its top left, where it is. */
    fun by(factor: Float, x: Float, y: Float): Zoom {
        val target = (scale * factor).coerceIn(1f, MAX_ZOOM)
        val shrink = 1 / scale - 1 / target

        return placed(target, left + x * shrink, top + y * shrink)
    }

    /** Moves the page along with a drag of [x], [y], as fractions of the view. */
    fun drag(x: Float, y: Float): Zoom = placed(scale, left - x / scale, top - y / scale)

    private fun placed(scale: Float, left: Float, top: Float): Zoom {
        val furthest = 1 - 1 / scale

        return Zoom(scale, left.coerceIn(0f, furthest), top.coerceIn(0f, furthest))
    }
}
