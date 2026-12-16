package app.mangavr.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FRAME = 1 / 72f

class GlideTest {
    private val glide = Glide()

    @Test
    fun `speeds up to the wanted speed and slows down again`() {
        val start = List(72) { glide.step(FRAME, wanted = 1f) }
        assertTrue(start.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(FRAME, start.last(), FRAME / 100)

        val end = List(144) { glide.step(FRAME, wanted = 0f) }
        assertTrue(end.zipWithNext().all { (a, b) -> b <= a })
        assertFalse(glide.isMoving)
    }

    @Test
    fun `travels the given distance, whatever the frame rate`() {
        listOf(FRAME, FRAME / 2).forEach { frame ->
            glide.travel(1.2f)
            var distance = 0f
            while (glide.isMoving) distance += glide.step(frame, wanted = 0f)

            assertTrue(abs(distance - 1.2f) < 0.05f, "$distance")
        }
    }
}
