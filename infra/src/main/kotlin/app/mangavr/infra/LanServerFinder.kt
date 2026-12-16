package app.mangavr.infra

import app.mangavr.core.FoundServer
import app.mangavr.core.Server
import app.mangavr.core.ServerFinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

private const val PARALLEL_PROBES = 64
private const val CONNECT_TIMEOUT_SECONDS = 1L
private const val READ_TIMEOUT_SECONDS = 3L
private const val SMALLEST_PREFIX = 24
private const val IPV4_BITS = 32

/**
 * Suwayomi does not announce itself, so this asks every host on the headset's own private subnet, on the default port.
 * It never sends a login.
 */
class LanServerFinder internal constructor(private val addresses: () -> List<String>) : ServerFinder {

    constructor() : this({ lanHosts().map { "http://$it:$DEFAULT_PORT" } })

    private val http = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    override fun find(): Flow<FoundServer> =
        channelFlow {
            val permits = Semaphore(PARALLEL_PROBES)
            addresses().forEach { address ->
                launch {
                    when (val probe = permits.withPermit { probe(Server(address, login = null), http) }) {
                        is Probe.Suwayomi -> send(FoundServer(address, probe.info))
                        Probe.LoginRequired -> send(FoundServer(address, info = null))
                        Probe.NotSuwayomi, Probe.Unreachable -> Unit
                    }
                }
            }
        }.flowOn(Dispatchers.IO)
}

private fun lanHosts(): List<String> {
    val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
    val own = interfaces
        .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
        .flatMap { it.interfaceAddresses }
        .firstOrNull { it.address is Inet4Address && it.address.isSiteLocalAddress }
        ?: return emptyList()

    return subnetHosts(own.address, own.networkPrefixLength.toInt())
}

/** The other hosts in the subnet of [own], limited to the /24 around it when the subnet is larger. */
internal fun subnetHosts(own: InetAddress, prefixLength: Int): List<String> {
    val hostBits = IPV4_BITS - prefixLength.coerceAtLeast(SMALLEST_PREFIX)
    val size = 1 shl hostBits
    val bytes = own.address.map { it.toInt() and 0xFF }
    val ownHost = bytes.last() % size
    val first = bytes.last() - ownHost
    val network = bytes.dropLast(1).joinToString(".")

    // The first and last addresses are the network and broadcast addresses.
    return (1 until size - 1)
        .filter { it != ownHost }
        .map { "$network.${first + it}" }
}
