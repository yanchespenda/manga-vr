package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RoomTest {
    @Test
    fun `changes the page in steps, within limits`() {
        val room = RoomSettings()

        assertEquals(120, room.resize(2).heightCm)
        assertEquals(60, room.resize(-99).heightCm)
        assertEquals(300, room.move(99).distanceCm)
        assertEquals(-10, room.tilt(-2).tiltDegrees)
        assertEquals(45, room.tilt(99).tiltDegrees)
    }

    @Test
    fun `zooms in on the spot that is pointed at`() {
        assertEquals(Zoom(2f, 0.25f, 0.25f), Zoom().by(2f, 0.5f, 0.5f))
        assertEquals(Zoom(2f, 0.5f, 0f), Zoom().by(2f, 1f, 0f))
    }

    @Test
    fun `zooms out to the whole page and never further`() {
        assertEquals(Zoom(), Zoom(2f, 0.5f, 0.5f).by(0.1f, 0.2f, 0.8f))
        assertEquals(4f, Zoom().by(100f, 0.5f, 0.5f).scale)
    }

    @Test
    fun `drags the page without leaving it`() {
        assertEquals(Zoom(2f, 0.125f, 0.25f), Zoom(2f, 0.25f, 0.25f).drag(0.25f, 0f))
        assertEquals(Zoom(2f, 0.5f, 0f), Zoom(2f, 0.25f, 0.25f).drag(-5f, 5f))
        assertEquals(Zoom(), Zoom().drag(0.3f, 0.3f))
    }
}
