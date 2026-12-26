package gt.lavaliente.app.data

import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.Offline
import gt.lavaliente.app.data.net.Refused
import gt.lavaliente.app.data.net.SessionOver
import gt.lavaliente.app.data.net.TokenStore
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.net.str
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ApiTest {
    private class Tokens(override var access: String?, override var refresh: String?, override var expiresAt: Long) : TokenStore {
        override fun clear() {
            access = null
            refresh = null
            expiresAt = 0
        }
    }

    private val server = MockWebServer()
    private val renewals = AtomicInteger()
    private val later = System.currentTimeMillis() + 600_000

    /** El token que el servidor acepta; renovar entrega `nuevo`. */
    @Volatile private var accepted = "bueno"
    @Volatile private var renewStatus = 200

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.target.endsWith("/auth/refresh")) {
                    renewals.incrementAndGet()
                    Thread.sleep(60)
                    accepted = "nuevo"
                    return MockResponse(renewStatus, body = """{"access_token":"nuevo","refresh_token":"r2","expires_in":600}""")
                }
                if (request.headers["Authorization"] != "Bearer $accepted") return MockResponse(401, body = """{"detail":"Invalid token"}""")
                return when {
                    request.target.contains("vacio") -> MockResponse(204)
                    request.target.contains("malo") -> MockResponse(422, body = """{"detail":[{"loc":["body","amount"],"msg":"must be positive"}]}""")
                    else -> MockResponse(200, body = """{"ok":"si","target":"${request.target}"}""")
                }
            }
        }
        server.start()
    }

    @After
    fun stop() = server.close()

    private fun api(tokens: Tokens) = Api(server.url("/").toString().trimEnd('/'), tokens)

    @Test
    fun `muchas llamadas con la sesion vencida renuevan una sola vez`() = runBlocking {
        val tokens = Tokens("viejo", "r1", 0)
        val api = api(tokens)
        val answers = List(8) { async { api.getObject("orders") } }.awaitAll()
        assertTrue(answers.all { it.str("ok") == "si" })
        assertEquals(1, renewals.get())
        assertEquals("r2", tokens.refresh)
    }

    @Test
    fun `un token que el servidor ya no reconoce se renueva y se repite`() = runBlocking {
        val api = api(Tokens("viejo", "r1", later))
        assertEquals("si", api.post("orders", jsonOf("a" to 1)).let { (it as kotlinx.serialization.json.JsonObject).str("ok") })
        assertEquals(1, renewals.get())
    }

    @Test
    fun `si no se puede renovar se pide la contrasena una vez`() = runBlocking {
        renewStatus = 401
        val tokens = Tokens("viejo", "r1", 0)
        val api = api(tokens)
        var told = 0
        api.onSessionOver = { told++ }
        try {
            api.get("orders")
            fail("debió terminar la sesión")
        } catch (_: SessionOver) {
        }
        assertEquals(1, told)
        assertNull(tokens.refresh)
    }

    @Test
    fun `un servidor caido al renovar no cierra la sesion`() = runBlocking {
        renewStatus = 503
        val tokens = Tokens("viejo", "r1", 0)
        try {
            api(tokens).get("orders")
            fail("debió fallar")
        } catch (error: Refused) {
            assertEquals(503, error.status)
        }
        assertEquals("r1", tokens.refresh)
    }

    @Test
    fun `sin red es sin red`() = runBlocking {
        val api = api(Tokens("bueno", "r1", later))
        server.close()
        try {
            api.get("orders")
            fail("debió decir que no hay red")
        } catch (_: Offline) {
        }
    }

    @Test
    fun `los parametros vacios no viajan y los errores de campo se leen`() = runBlocking {
        val api = api(Tokens("bueno", "r1", later))
        assertEquals("/api/v1/orders?day=2026-12-23", api.getObject("orders", "day" to "2026-12-23", "status" to null).str("target"))
        api.delete("vacio")
        try {
            api.get("malo")
            fail("debió rechazar")
        } catch (error: Refused) {
            assertEquals("amount: must be positive", error.detail)
        }
    }
}
