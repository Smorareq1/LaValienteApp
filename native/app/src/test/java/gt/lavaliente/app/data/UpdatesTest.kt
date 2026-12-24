package gt.lavaliente.app.data

import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.Offline
import gt.lavaliente.app.data.net.Refused
import gt.lavaliente.app.data.net.TokenStore
import gt.lavaliente.app.data.net.parseObject
import gt.lavaliente.app.data.net.str
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream

class UpdatesTest {
    private object NoTokens : TokenStore {
        override var access: String? = null
        override var refresh: String? = null
        override var expiresAt: Long = 0
        override fun clear() = Unit
    }

    private val server = MockWebServer()
    private val answer = """
        {"package":"gt.lavaliente.app","version_code":201,"version_name":"2.0.1","notes":null,
         "size":13000000,"sha256":"abc","published_at":"2026-12-24T18:00:00Z"}
    """.trimIndent()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun api() = Api(server.url("/").toString().trimEnd('/'), NoTokens)

    @Test
    fun `solo se ofrece la misma app y mas nueva`() {
        val release = Release.of(parseObject(answer))!!
        assertEquals("2.0.1", release.name)
        assertNull(release.notes)
        assertTrue(release.isFor("gt.lavaliente.app", 200))
        assertFalse(release.isFor("gt.lavaliente.app", 201))
        assertFalse(release.isFor("gt.lavaliente.app", 202))
        assertFalse(release.isFor("gt.lavaliente.app.dev", 200))
    }

    @Test
    fun `una respuesta incompleta no ofrece nada`() {
        assertNull(Release.of(parseObject("""{"package":"gt.lavaliente.app","version_code":201}""")))
    }

    @Test
    fun `se pregunta y se baja sin haber entrado`() = runBlocking {
        val apk = ByteArray(300_000) { (it % 251).toByte() }
        server.enqueue(MockResponse(200, body = answer))
        server.enqueue(MockResponse.Builder().code(200).body(Buffer().write(apk)).build())
        val latest = api().getOpen("app/releases/latest", "package" to "gt.lavaliente.app")
        assertEquals("2.0.1", latest.str("version_name"))

        val out = ByteArrayOutputStream()
        val steps = mutableListOf<Long>()
        api().download("app/releases/latest/apk", "package" to "gt.lavaliente.app", into = out) { steps += it }
        assertArrayEquals(apk, out.toByteArray())
        assertEquals(apk.size.toLong(), steps.last())
        assertEquals(steps.sorted(), steps)

        for (path in listOf("latest", "latest/apk")) {
            val asked = server.takeRequest()
            assertEquals("/api/v1/app/releases/$path?package=gt.lavaliente.app", asked.target)
            assertNull(asked.headers["Authorization"])
        }
    }

    @Test
    fun `una descarga cortada no pasa por buena`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(200).setHeader("Content-Length", "500").chunkedBody("poco", 4).setHeader("Content-Length", "500").removeHeader("Transfer-Encoding").build())
        server.enqueue(MockResponse(404, body = """{"detail":"No release has been published for that app."}"""))
        val api = api()
        val impatient = Api(server.url("/").toString().trimEnd('/'), NoTokens, api.http.newBuilder().readTimeout(java.time.Duration.ofMillis(400)).build())
        try {
            impatient.download("app/releases/latest/apk", into = ByteArrayOutputStream()) {}
            fail("se dio por completa")
        } catch (_: Offline) {
        }
        try {
            impatient.download("app/releases/latest/apk", into = ByteArrayOutputStream()) {}
            fail("no había nada que bajar")
        } catch (refused: Refused) {
            assertEquals(404, refused.status)
        }
    }
}
