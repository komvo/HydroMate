package com.hydromate.mobile

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** H-13 / D83: command round trip as the app sees it, and actuator state parsing. */
class RemoteControlTest {
    private val id = "12345678-1234-1234-1234-123456789abc"

    private fun serve(answer: (polls: Int) -> JSONObject, create: Int = 202, check: (String, String?) -> Unit = { _, _ -> }): HttpServer {
        var polls = 0
        return HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/") { exchange ->
                val path = exchange.requestURI.path
                val auth = exchange.requestHeaders.getFirst("Authorization")
                assertEquals("Bearer tok", auth)
                val (code, body) = if (exchange.requestMethod == "POST") {
                    check(path, exchange.requestBody.bufferedReader().readText())
                    create to JSONObject().put("id", id).put("status", "pending").put("reason", JSONObject.NULL).toString()
                } else { polls++; 200 to answer(polls).toString() }
                val bytes = body.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
    }

    private fun status(status: String, reason: String? = null) = JSONObject().put("id", id).put("status", status)
        .put("reason", reason ?: JSONObject.NULL).put("result", JSONObject().put("pump", "PAUSED"))

    @Test fun commandWaitsForTheDeviceAnswerAndCarriesItsState() {
        val api = serve({ polls -> if (polls < 2) status("sent") else status("accepted", "APPLIED") }) { path, body ->
            assertEquals("/api/devices/hydromate-01/commands", path)
            assertEquals("pump_pause", JSONObject(body!!).getString("action"))
        }
        try {
            val outcome = RemoteControl.send("http://127.0.0.1:${api.address.port}", "hydromate-01", "tok", false,
                JSONObject().put("action", "pump_pause").put("seconds", 300), pollMs = 5)
            assertTrue(outcome.accepted)
            assertEquals("PAUSED", outcome.result["pump"])
            assertEquals("El ESP32 aplicó la orden.", RemoteControl.explain(outcome))
        } finally { api.stop(0) }
    }

    @Test fun deviceRejectionAndUnconfirmedAreExplained() {
        val api = serve({ status("rejected", "LOW_LEVEL") })
        try {
            val outcome = RemoteControl.send("http://127.0.0.1:${api.address.port}", "hydromate-01", "tok", false,
                JSONObject().put("action", "dose_pulse").put("channel", "A").put("ms", 500), pollMs = 5)
            assertFalse(outcome.accepted)
            assertEquals("El ESP32 la rechazó: nivel de agua bajo.", RemoteControl.explain(outcome))
        } finally { api.stop(0) }
        assertTrue(RemoteControl.explain(CommandOutcome(id, "unconfirmed", null, emptyMap())).contains("no respondió"))
    }

    @Test fun viewerRoleIsReportedWithoutPolling() {
        val api = serve({ fail("must not poll"); status("sent") }, create = 403)
        try {
            val error = assertThrows(CommandRejectedByApi::class.java) {
                RemoteControl.send("http://127.0.0.1:${api.address.port}", "hydromate-01", "tok", false,
                    JSONObject().put("action", "pump_resume"), pollMs = 5)
            }
            assertEquals("Tu rol en esta torre es solo de lectura.", error.message)
        } finally { api.stop(0) }
    }

    @Test fun actuatorStateIsReadFromTelemetryAndJunkIsDropped() {
        val row = JSONObject().put("device_id", "hydromate-01").put("message_version", 3).put("sequence", 9)
            .put("created_at", Instant.now().toString()).put("captured_at", Instant.now().toString())
            .put("temperature_c", 24.0).put("ph", 6.2).put("tds_ppm", 500.0).put("light_lux", 150.0)
            .put("water_present", true).put("ec_us_cm", JSONObject.NULL)
            .put("sources", JSONObject().put("temperature_c", "real").put("ph", "real").put("tds_ppm", "real")
                .put("light_lux", "real").put("water_present", "real").put("ec_us_cm", "unavailable"))
            .put("actuators", JSONObject().put("pump", "PAUSED").put("alarm", false).put("dosing_phase", "IDLE")
                .put("dosing_block", "<script>").put("pulses_today", JSONArray().put(0).put(1).put(0).put(2)))
        val value = Telemetry.parse(JSONArray().put(row).toString(), "hydromate-01", true).single()
        assertEquals("PAUSED", value.actuators["pump"])
        assertEquals("false", value.actuators["alarm"])
        assertEquals("0,1,0,2", value.actuators["pulses_today"])
        assertNull(value.actuators["dosing_block"])
    }
}
