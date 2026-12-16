package app.mangavr.core

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val INFO = ServerInfo("Suwayomi-Server", "v2")

class ConnectModelTest {
    private val finder = FakeFinder()
    private val connector = FakeConnector { address, login -> ConnectResult.Connected(Server(address, login), INFO) }
    private val connected = mutableListOf<Server>()
    private val model = ConnectModel("", finder, connector, testScope()) { connected += it }
    private val state get() = model.state.value

    @Test
    fun `lists servers one by one while searching`() {
        val answers = MutableSharedFlow<FoundServer>()
        finder.servers = answers
        val first = FoundServer("http://a", INFO)
        val second = FoundServer("http://b", info = null)

        model.search()
        answers.emitNow(first)
        assertEquals(listOf(first), state.found)

        answers.emitNow(second)
        assertEquals(listOf(first, second), state.found)
        assertTrue(state.isSearching)
    }

    @Test
    fun `starts a new search from an empty list`() {
        finder.servers = flowOf(FoundServer("http://a", INFO))

        repeat(2) { model.search() }

        assertEquals(1, state.found.size)
        assertFalse(state.isSearching)
    }

    @Test
    fun `stops searching when the dialog closes`() {
        var isStopped = false
        finder.servers = flow {
            try {
                awaitCancellation()
            } finally {
                isStopped = true
            }
        }

        model.search()
        model.stopSearch()

        assertTrue(isStopped)
        assertFalse(state.isSearching)
    }

    @Test
    fun `treats a broken network as finding nothing`() {
        finder.servers = flow { throw IOException("no network") }

        model.search()

        assertEquals(ConnectState(), state)
    }

    @Test
    fun `connects to a server without a login`() {
        model.connect("http://a")

        assertEquals(listOf(Server("http://a", login = null)), connected)
    }

    @Test
    fun `asks for a login, then says when it is wrong`() {
        connector.answer = { _, _ -> ConnectResult.LoginRequired }

        model.connect("http://a")
        assertEquals("http://a", state.loginFor)
        assertNull(state.problem)

        model.connect("http://a", Login("reader", "wrong"))
        assertEquals("http://a", state.loginFor)
        assertEquals(ConnectProblem.WrongLogin, state.problem)

        model.cancelLogin()
        assertEquals(ConnectState(), state)
    }

    @Test
    fun `explains why a server does not work, and clears it on the next try`() {
        connector.answer = { _, _ -> ConnectResult.Unreachable }
        model.connect("http://a")
        assertEquals(ConnectProblem.Unreachable, state.problem)
        assertNull(state.checking)

        connector.answer = { _, _ -> awaitCancellation() }
        model.connect("http://b")
        assertNull(state.problem)
        assertEquals("http://b", state.checking)
    }
}

private fun MutableSharedFlow<FoundServer>.emitNow(server: FoundServer) =
    runBlocking { emit(server) }
