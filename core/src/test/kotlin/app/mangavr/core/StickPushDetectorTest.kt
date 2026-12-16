package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StickPushDetectorTest {
    private val detector = StickPushDetector()

    /** Holds the stick from [start] for half a second, with an event every frame. */
    private fun hold(x: Float, y: Float, start: Long) =
        (0L..500L step 14).mapNotNull { detector.onScroll(x, y, start + it) }

    @Test
    fun `reports one push however long the stick is held`() {
        assertEquals(listOf(Push.Left), hold(-0.2f, 0.05f, start = 0))
    }

    @Test
    fun `reports again after the stick is released`() {
        assertEquals(listOf(Push.Right), hold(0.2f, 0f, start = 0))
        assertEquals(listOf(Push.Right), hold(0.2f, 0f, start = 1_000))
    }

    @Test
    fun `tells the four directions apart`() {
        assertEquals(listOf(Push.Down), hold(0.1f, 0.3f, start = 0))
        assertEquals(listOf(Push.Up), hold(0.1f, -0.3f, start = 1_000))
    }

    @Test
    fun `ignores a slight touch`() {
        assertNull(detector.onScroll(0.1f, 0f, 0))
        assertNull(detector.onScroll(0.45f, 0f, 1_000))
    }
}
