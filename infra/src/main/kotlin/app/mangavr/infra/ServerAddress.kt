package app.mangavr.infra

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val DEFAULT_PORT = 4567

/**
 * Turns what the user typed into a base URL without a trailing slash, or null if it cannot be one.
 * A full URL is kept as it is, so reverse proxies work; anything else means http on Suwayomi's default port.
 */
internal fun normalizeAddress(input: String): String? {
    val text = input.trim()
    val hasScheme = "://" in text
    val url = (if (hasScheme) text else "http://$text").toHttpUrlOrNull() ?: return null

    val hasPort = text.substringBefore('/').contains(Regex(":\\d+$"))
    val withPort = if (hasScheme || hasPort) url else url.newBuilder().port(DEFAULT_PORT).build()

    return withPort.newBuilder().query(null).fragment(null).build().toString().trimEnd('/')
}
