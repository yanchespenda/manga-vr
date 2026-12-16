package app.mangavr.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ProgressSaverTest {
    @Test
    fun `skips outdated positions while a request is running, but not that the chapter was finished`() {
        val fake = FakeMangaServer()
        val answer = CompletableDeferred<Unit>()
        val slow = object : MangaServer by fake {
            override suspend fun saveProgress(chapterId: Int, lastPageRead: Int, isFinished: Boolean) {
                answer.await()
                fake.saveProgress(chapterId, lastPageRead, isFinished)
            }
        }
        val saver = ProgressSaver(slow, testScope())

        saver.save(Progress(1, 1, isFinished = false))
        saver.save(Progress(1, 2, isFinished = false))
        saver.save(Progress(1, 3, isFinished = true))
        saver.save(Progress(1, 2, isFinished = false))
        answer.complete(Unit)

        assertEquals(listOf(Progress(1, 1, isFinished = false), Progress(1, 2, isFinished = true)), fake.saved)
    }

    @Test
    fun `keeps trying until the server is back`() = runBlocking {
        val server = FakeMangaServer().apply { failure = unreachable() }
        val saver = ProgressSaver(server, testScope(), retryPause = 20.milliseconds)
        val progress = Progress(1, 4, isFinished = true)

        saver.save(progress)
        assertTrue(saver.isFailing.value)
        server.failure = null
        withTimeout(5.seconds) { saver.isFailing.first { !it } }

        assertEquals(listOf(progress), server.saved)
    }

    @Test
    fun `gives up on what the server refuses, and saves the next position`() {
        val server = FakeMangaServer().apply { failure = ServerException.Failed("no") }
        val saver = ProgressSaver(server, testScope())
        saver.save(Progress(1, 1, isFinished = false))
        assertTrue(saver.isFailing.value)

        server.failure = null
        saver.save(Progress(1, 2, isFinished = false))

        assertFalse(saver.isFailing.value)
        assertEquals(listOf(2), server.saved.map { it.lastPageRead })
    }
}
