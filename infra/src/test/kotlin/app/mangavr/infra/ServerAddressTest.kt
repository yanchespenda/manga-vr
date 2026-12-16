package app.mangavr.infra

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerAddressTest {
    @Test
    fun `an address without a scheme means http on the default port`() {
        assertEquals("http://192.168.1.10:4567", normalizeAddress(" 192.168.1.10 "))
        assertEquals("http://manga.lan:4567/suwayomi", normalizeAddress("manga.lan/suwayomi/"))
    }

    @Test
    fun `a typed port is kept, even port 80`() {
        assertEquals("http://192.168.1.10:8080", normalizeAddress("192.168.1.10:8080"))
        assertEquals("http://192.168.1.10", normalizeAddress("192.168.1.10:80"))
    }

    @Test
    fun `a full URL is kept without the default port`() {
        assertEquals("https://manga.example.com", normalizeAddress("https://manga.example.com/"))
        assertEquals("http://manga.example.com/suwayomi", normalizeAddress("http://manga.example.com/suwayomi"))
    }

    @Test
    fun `text that cannot be an address is rejected`() {
        assertNull(normalizeAddress(""))
        assertNull(normalizeAddress("not an address"))
        assertNull(normalizeAddress("ftp://192.168.1.10"))
    }
}
