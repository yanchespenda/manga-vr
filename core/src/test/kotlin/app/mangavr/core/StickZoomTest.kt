package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals

class StickZoomTest {
    private val zoom = StickZoom()

    /** What comes out of holding the stick like this for [frames] of 10 milliseconds. */
    private fun hold(isSideways: Boolean, y: Float, frames: Int) = List(frames) { zoom.step(isSideways, y, 0.01f) }

    @Test
    fun `zooms while the stick is held up or down`() {
        assertEquals(1f, hold(isSideways = false, y = 1f, frames = 30).last())
        hold(isSideways = false, y = 0f, frames = 1)
        assertEquals(-1f, hold(isSideways = false, y = -1f, frames = 30).last())
    }

    @Test
    fun `does not zoom for a push to the side that is not straight`() {
        val push = hold(isSideways = false, y = 1f, frames = 5) +
            hold(isSideways = true, y = 1f, frames = 30) +
            hold(isSideways = false, y = 1f, frames = 30)

        assertEquals(setOf(0f), push.toSet())
    }

    @Test
    fun `zooms again once the stick was released after a turn`() {
        hold(isSideways = true, y = 0f, frames = 30)
        hold(isSideways = false, y = 0f, frames = 1)

        assertEquals(1f, hold(isSideways = false, y = 1f, frames = 30).last())
    }
}
