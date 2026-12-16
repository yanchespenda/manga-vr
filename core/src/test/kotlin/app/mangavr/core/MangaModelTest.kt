package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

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
    fun `starts at the first chapter, and returns to a skipped one at the end`() {
        assertEquals(1, listOf(chapter(1), chapter(2)).nextToRead()?.id)
        assertEquals(1, listOf(chapter(1), chapter(2, isRead = true)).nextToRead()?.id)
    }

    @Test
    fun `has nothing to continue when everything is read`() {
        assertNull(listOf(chapter(1, isRead = true)).nextToRead())
        assertNull(emptyList<Chapter>().nextToRead())
    }
}
