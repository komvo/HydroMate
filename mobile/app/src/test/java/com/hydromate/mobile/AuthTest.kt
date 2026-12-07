package com.hydromate.mobile

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** H-12: login against a local fake API and bearer token on every telemetry request. */
class AuthTest {
    private fun server(handler: (method: String, path: String, auth: String?, body: String) -> Pair<Int, String>): HttpServer =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/") { exchange ->
                val (code, body) = handler(exchange.requestMethod, exchange.requestURI.path,
                    exchange.requestHeaders.getFirst("Authorization"), exchange.requestBody.bufferedReader().readText())
                val bytes = body.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }

    private fun profile(token: String) = JSONObject().put("token", token).put("expires_at", "2030-01-01T00:00:00.000000Z")
        .put("user", JSONObject().put("id", 1).put("name", "Ana").put("email", "ana@example.com"))
        .put("devices", JSONArray().put(JSONObject().put("device_id", "hydromate-01").put("name", "Torre principal").put("role", "viewer")))

    @Test fun loginReturnsTowersAndRolesAndWrongPasswordHasAClearMessage() {
        val api = server { method, path, _, body ->
            assertEquals("POST", method); assertEquals("/api/auth/login", path)
            val request = JSONObject(body)
            assertEquals("Pixel", request.getString("device_name"))
            if (request.getString("password") == "correcta") 200 to profile("7|abc").toString()
            else 401 to JSONObject().put("message", "Correo o contraseña incorrectos.").toString()
        }
        try {
            val base = "http://127.0.0.1:${api.address.port}"
            val session = AuthApi.login(base, " ana@example.com ", "correcta", false, "Pixel")
            assertEquals("7|abc", session.token)
            assertEquals(Instant.parse("2030-01-01T00:00:00Z"), session.expiresAt)
            val tower = session.tower("hydromate-01")!!
            assertEquals("viewer", tower.role); assertFalse(tower.canOperate)
            assertNull(session.tower("otra"))
            val error = assertThrows(LoginException::class.java) { AuthApi.login(base, "ana@example.com", "mala", false, "Pixel") }
            assertEquals("Correo o contraseña incorrectos.", error.message)
        } finally { api.stop(0) }
    }

    @Test fun productionLoginRefusesPlainHttp() {
        assertThrows(IllegalArgumentException::class.java) { AuthApi.login("http://example.com", "a@b.c", "x", true, "Pixel") }
    }

    @Test fun telemetryRequestsCarryTheBearerTokenAndUnauthorizedIsReported() {
        val row = JSONObject().put("device_id", "hydromate-01").put("message_version", 3).put("sequence", 1)
            .put("created_at", Instant.now().toString()).put("captured_at", Instant.now().toString())
            .put("temperature_c", 24.0).put("ph", 6.2).put("tds_ppm", 500.0).put("light_lux", 150.0)
            .put("water_present", true).put("ec_us_cm", JSONObject.NULL)
            .put("sources", JSONObject().put("temperature_c", "real").put("ph", "real").put("tds_ppm", "real")
                .put("light_lux", "real").put("water_present", "real").put("ec_us_cm", "unavailable"))
        val api = server { _, _, auth, _ ->
            if (auth == "Bearer 7|abc") 200 to JSONArray().put(row).toString() else 401 to "{\"message\":\"Unauthenticated.\"}"
        }
        try {
            val endpoint = Telemetry.endpoint("http://127.0.0.1:${api.address.port}", "hydromate-01")
            assertEquals(1, TelemetryRepository().loadSnapshot(endpoint, "hydromate-01", token = "7|abc").readings.size)
            val error = assertThrows(TelemetryHttpException::class.java) { TelemetryRepository().loadSnapshot(endpoint, "hydromate-01") }
            assertEquals(401, error.status)
            assertEquals(com.hydromate.mobile.ui.FailureKind.AUTH, com.hydromate.mobile.ui.failure(error).kind)
        } finally { api.stop(0) }
    }
}
