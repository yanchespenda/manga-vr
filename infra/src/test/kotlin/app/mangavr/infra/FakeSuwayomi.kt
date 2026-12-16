package app.mangavr.infra

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest

internal const val ABOUT = """{"data":{"aboutServer":{"name":"Suwayomi-Server","version":"v2.4.2373"}}}"""

internal val MockWebServer.address: String get() = url("/").toString().trimEnd('/')

internal fun json(body: String): MockResponse =
    MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()

internal fun basicAuthRequired(): MockResponse =
    MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "Basic").build()

/** Answers each GraphQL operation by name; anything else gets a 404. */
internal fun MockWebServer.answer(vararg operations: Pair<String, String>) {
    val answers = operations.toMap()
    dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val body = request.body?.utf8().orEmpty()
            val operation = Regex("\"operationName\":\"(\\w+)\"").find(body)?.groupValues?.get(1)

            return answers[operation]?.let(::json) ?: MockResponse.Builder().code(404).build()
        }
    }
}
