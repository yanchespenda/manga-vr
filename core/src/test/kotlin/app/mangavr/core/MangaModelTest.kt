package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MangaModelTest {
    @Test
    fun `loads details and chapters`() {
        val model = MangaModel(summary(5), FakeMangaServer(), FakeReadingStore(), "http://server", testScope())

        val ready = assertIs<MangaState.Ready>(model.state.value)

        assertEquals(5, ready.details.id)
        assertEquals(2, ready.next?.id)
    }

    @Test
    fun `can try again after an error`() {
        val server = FakeMangaServer().apply { failure = unreachable() }
        val model = MangaModel(summary(5), server, FakeReadingStore(), "http://server", testScope())
        assertIs<MangaState.Failed>(model.state.value)

        server.failure = null
        model.load()

        assertIs<MangaState.Ready>(model.state.value)
    }

    @Test
    fun `continues with the chapter that was left halfway`() {
        val chapters = listOf(chapter(1, isRead = true), chapter(2, lastPageRead = 4), chapter(3))

        assertEquals(2, chapters.nextToRead()?.id)
    }

    @Test
    fun `continues after the furthest chapter, past skipped ones`() {
        val chapters = listOf(chapter(1), chapter(2, isRead = true), chapter(3))

        assertEquals(3, chapters.nextToRead()?.id)
    }

    @Test
    fun `puts chapters in the order of their numbers`() {
        // As a source left it after it had put the newest chapters up again.
        val numbers = listOf(200.0, 195.0, 201.0, 0.0, 191.0, -1.0, 196.0, 1.0, 1.5)
        val chapters = numbers.mapIndexed { id, number -> chapter(id).copy(number = number) }

        val expected = listOf(0.0, 1.0, 1.5, 191.0, -1.0, 195.0, 196.0, 200.0, 201.0)
        assertEquals(expected, chapters.inReadingOrder().map { it.number })
    }

    @Test
    fun `keeps the order of the source for chapters with the same number, and for those without`() {
        val chapters = listOf(-1.0, -1.0, 1.0, 1.0).mapIndexed { id, number -> chapter(id).copy(number = number) }

        assertEquals(chapters, chapters.inReadingOrder())
    }

    @Test
    fun `starts at the first chapter, and returns to a skipped one at the end`() {
        assertEquals(1, listOf(chapter(1), chapter(2)).nextToRead()?.id)
        assertEquals(1, listOf(chapter(1), chapter(2, isRead = true)).nextToRead()?.id)
    }

    @Test
    fun `has nothing to continue when everything is read`() {
        assertNull(listOf(chapter(1, isRead = true)).nextToRead())
        assertNull(emptyList<Chapter>().nextToRead())
    }

    @Test
    fun `stays out of the library when the server refuses, and says why`() {
        val server = FakeMangaServer().apply { isInLibrary = false }
        var changes = 0
        val model = MangaModel(summary(5), server, FakeReadingStore(), "http://server", testScope()) { changes++ }

        server.failure = unreachable()
        model.toggleInLibrary()

        val refused = assertIs<MangaState.Ready>(model.state.value)
        assertFalse(refused.details.isInLibrary)
        assertIs<ServerException.Unreachable>(refused.libraryError)
        assertEquals(0, changes)

        server.failure = null
        model.toggleInLibrary()

        val added = assertIs<MangaState.Ready>(model.state.value)
        assertTrue(added.details.isInLibrary)
        assertNull(added.libraryError)
        assertEquals(1, changes)
    }
}
