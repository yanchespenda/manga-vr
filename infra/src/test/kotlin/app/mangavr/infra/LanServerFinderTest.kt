package app.mangavr.infra

import app.mangavr.core.FoundServer
import app.mangavr.core.ServerInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import org.junit.jupiter.api.AfterEach
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LanServerFinderTest {
    private val servers = mutableListOf<MockWebServer>()

    private fun server() = MockWebServer().also { it.start(); servers += it }

    private fun find(vararg addresses: String) = runBlocking { LanServerFinder { addresses.toList() }.find().toList() }

    private fun closedAddress() = "http://127.0.0.1:${ServerSocket(0).use { it.localPort }}"

    @AfterEach
    fun close() = servers.forEach { it.close() }

    @Test
    fun `finds Suwayomi among hosts that do not answer`() {
        val suwayomi = server().apply { answer("AboutServer" to ABOUT) }

        val found = find(closedAddress(), suwayomi.address, closedAddress())

        assertEquals(listOf(FoundServer(suwayomi.address, ServerInfo("Suwayomi-Server", "v2.4.2373"))), found)
        assertNull(suwayomi.takeRequest().headers["Authorization"])
    }

    @Test
    fun `lists a basic auth host without knowing what it is`() {
        val locked = server().apply { enqueue(basicAuthRequired()) }

        assertEquals(listOf(FoundServer(locked.address, info = null)), find(locked.address))
    }

    @Test
    fun `ignores other software on the same port`() {
        val webPage = server().apply { enqueue(MockResponse.Builder().body("<html></html>").build()) }
        val otherGraphQl = server().apply {
            enqueue(json("""{"data":{"aboutServer":{"name":"Something else","version":"1"}}}"""))
        }
        val tokenLogin = server().apply {
            enqueue(MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "Bearer").build())
        }

        assertTrue(find(webPage.address, otherGraphQl.address, tokenLogin.address).isEmpty())
    }

    @Test
    fun `finishes with nothing when no host answers`() {
        assertTrue(find(closedAddress(), closedAddress()).isEmpty())
        assertTrue(find().isEmpty())
    }

    @Test
    fun `reports a server before slow hosts have answered, and stops when cancelled`() {
        val suwayomi = server().apply { answer("AboutServer" to ABOUT) }
        val silent = server().apply { enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build()) }

        val found = runBlocking {
            withTimeout(2.seconds) { LanServerFinder { listOf(silent.address, suwayomi.address) }.find().first() }
        }

        assertEquals(suwayomi.address, found.address)
    }

    @Test
    fun `scans the other hosts of a small subnet`() {
        val hosts = subnetHosts(InetAddress.getByName("192.168.1.130"), prefixLength = 25)

        assertEquals("192.168.1.129", hosts.first())
        assertEquals("192.168.1.254", hosts.last())
        assertEquals(125, hosts.size)
        assertFalse("192.168.1.130" in hosts)
    }

    @Test
    fun `limits a large subnet to the surrounding 24 bits`() {
        val hosts = subnetHosts(InetAddress.getByName("10.20.30.40"), prefixLength = 8)

        assertEquals(253, hosts.size)
        assertTrue(hosts.all { it.startsWith("10.20.30.") })
    }

    @Test
    fun `a subnet without room for other hosts gives nothing to scan`() {
        assertTrue(subnetHosts(InetAddress.getByName("192.168.1.5"), prefixLength = 32).isEmpty())
        assertTrue(subnetHosts(InetAddress.getByName("192.168.1.5"), prefixLength = 31).isEmpty())
    }
}
