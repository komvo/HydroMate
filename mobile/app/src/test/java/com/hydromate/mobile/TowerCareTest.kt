package com.hydromate.mobile

import com.hydromate.mobile.ui.Destination
import com.hydromate.mobile.ui.control.ControlState
import com.hydromate.mobile.ui.cultivation.rangeNumber
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** D87: lamp state, limits, alerts, profiles and push registration as the app sees them. */
class TowerCareTest {
    private data class Seen(val method: String, val path: String, val query: String?, val body: String, val auth: String?)

    private fun serve(routes: Map<String, Pair<Int, String>>, seen: MutableList<Seen>): HttpServer =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/") { exchange ->
                val key = "${exchange.requestMethod} ${exchange.requestURI.path}"
                seen += Seen(exchange.requestMethod, exchange.requestURI.path, exchange.requestURI.query,
                    exchange.requestBody.bufferedReader().readText(), exchange.requestHeaders.getFirst("Authorization"))
                val (code, body) = routes[key] ?: (404 to "{}")
                val bytes = body.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }

    private val limitsJson = JSONObject().put("device_id", "hydromate-01").put("ph_min", 5.5).put("ph_max", 6.5)
        .put("tds_min", 560).put("tds_max", 840).put("water_temp_min", 18).put("water_temp_max", 24)
        .put("light_min", JSONObject.NULL).put("light_max", JSONObject.NULL).put("offline_minutes", 10).put("is_default", false)
        .put("crop_profile", JSONObject().put("id", 3).put("name", "Lechuga")).put("light_check_hours", JSONArray().put(8).put(18))

    @Test fun limits_are_read_saved_and_checked_before_sending() {
        val seen = mutableListOf<Seen>()
        val server = serve(mapOf("GET /api/devices/hydromate-01/limits" to (200 to limitsJson.toString()),
            "PUT /api/devices/hydromate-01/limits" to (200 to limitsJson.put("ph_max", 6.2).toString())), seen)
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val limits = TowerCare.limits(base, "hydromate-01", "tok", false)
            assertEquals("Lechuga", limits.profileName)
            assertNull(limits.lightMin)
            assertEquals(listOf(8, 18), limits.lightHours)
            assertNull(limits.problem())
            assertEquals("El pH máximo debe ser mayor que el mínimo.", limits.copy(phMax = 5.0).problem())
            assertEquals("La luz máxima debe ser mayor que la mínima.", limits.copy(lightMin = 900.0, lightMax = 100.0).problem())
            val saved = TowerCare.saveLimits(base, "hydromate-01", "tok", false, limits.copy(phMax = 6.2))
            assertEquals(6.2, saved.phMax, 0.0)
            val body = JSONObject(seen.last().body)
            assertTrue(body.isNull("light_min"))
            assertEquals(6.2, body.getDouble("ph_max"), 0.0)
            assertTrue(seen.all { it.auth == "Bearer tok" })
        } finally { server.stop(0) }
    }

    @Test fun alerts_keep_query_parameters_and_role_errors_are_plain_language() {
        val seen = mutableListOf<Seen>()
        val alerts = JSONObject().put("open_count", 1).put("alerts", JSONArray()
            .put(JSONObject().put("id", 7).put("type", "low_level").put("variable", JSONObject.NULL).put("title", "Nivel de agua bajo: bomba detenida")
                .put("message", "Rellena el depósito.").put("status", "open").put("opened_at", "2026-12-17T18:00:00Z").put("closed_at", JSONObject.NULL)))
        val server = serve(mapOf("GET /api/devices/hydromate-01/alerts" to (200 to alerts.toString()),
            "PUT /api/devices/hydromate-01/limits" to (403 to JSONObject().put("message", "Tu rol en esta torre es solo de lectura.").toString())), seen)
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val list = TowerCare.alerts(base, "hydromate-01", "tok", false, "open")
            assertEquals("status=open&limit=60", seen.last().query)
            assertEquals(1, list.openCount)
            assertTrue(list.alerts[0].open)
            assertNull(list.alerts[0].variable)
            assertEquals(java.time.Instant.parse("2026-12-17T18:00:00Z"), list.alerts[0].openedAt)
            val error = assertThrows(CareRejected::class.java) {
                TowerCare.saveLimits(base, "hydromate-01", "tok", false, TowerCare.parseLimits(limitsJson))
            }
            assertEquals("Tu rol en esta torre es solo de lectura.", error.message)
        } finally { server.stop(0) }
    }

    @Test fun profiles_list_clone_and_push_registration() {
        val seen = mutableListOf<Seen>()
        val profile = JSONObject().put("id", 3).put("name", "Lechuga").put("crop", "lechuga").put("notes", JSONObject.NULL)
            .put("source", "University of Kentucky").put("ph_min", 5.5).put("ph_max", 6.5).put("tds_min", 560).put("tds_max", 840)
            .put("water_temp_min", 18).put("water_temp_max", 24).put("dli_min", 12).put("dli_max", 17).put("light_hours", 16)
            .put("is_public", true).put("kind", "base").put("author", "HydroMate")
        val server = serve(mapOf("GET /api/crop-profiles" to (200 to JSONArray().put(profile).toString()),
            "POST /api/crop-profiles/3/clone" to (201 to JSONObject(profile.toString()).put("id", 9).put("kind", "mine").put("is_public", false).toString()),
            "POST /api/push-tokens" to (200 to JSONObject().put("registered", true).put("server_push_enabled", false).toString()),
            "DELETE /api/push-tokens" to (200 to JSONObject().put("deleted", 1).toString())), seen)
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val list = TowerCare.profiles(base, "tok", false)
            assertEquals("Base HydroMate", list[0].kindTitle)
            assertEquals(12.0, list[0].dliMin!!, 0.0)
            assertNull(list[0].notes)
            val copy = TowerCare.cloneProfile(base, "tok", false, 3)
            assertTrue(copy.mine)
            assertEquals("Tuyo · privado", copy.kindTitle)
            assertEquals("Escribe el nombre y el cultivo.", copy.copy(name = " ").problem())
            assertFalse(TowerCare.registerPush(base, "tok", false, "fcm-token-123:APA91"))
            assertEquals("fcm-token-123:APA91", JSONObject(seen.last().body).getString("token"))
            TowerCare.unregisterPush(base, "tok", false, "fcm-token-123:APA91")
            assertEquals("DELETE", seen.last().method)
            assertTrue(seen.last().query!!.contains("token=fcm-token-123"))
        } finally { server.stop(0) }
    }

    @Test fun lamp_answer_is_parsed() {
        val lights = TowerCare.parseLights(JSONObject().put("light", "DARK").put("light_on", true).put("light_mode", "AUTO")
            .put("confirmed_at", "2026-12-17T18:05:00Z"))
        assertEquals("automático por luz", lights.modeText)
        assertEquals("poca luz: prendidas", lights.stateText)
        assertEquals(true, lights.on)
        val unknown = TowerCare.parseLights(JSONObject().put("light", JSONObject.NULL).put("light_on", JSONObject.NULL)
            .put("light_mode", JSONObject.NULL).put("confirmed_at", JSONObject.NULL))
        assertNull(unknown.mode); assertNull(unknown.on); assertNull(unknown.confirmedAt)
    }

    @Test fun control_says_what_keeps_the_tower_from_dosing() {
        val base = mapOf("pump" to "RUNNING", "dosing_auto" to "true", "dosing_block" to "PH_NOT_CALIBRATED", "dosing_fault" to "NONE",
            "ph_calibration" to "default", "tds_calibration" to "default")
        val state = ControlState(actuators = base)
        assertEquals(listOf("pH: calibración sin guardar", "TDS: calibración sin guardar"), state.dosingMissing.map { it.first })
        assertTrue(state.calibrationMissing)
        // The block only names the first reason; the rest must show too.
        val dry = ControlState(actuators = base + mapOf("pump" to "BLOCKED_LOW_LEVEL", "dosing_block" to "LOW_LEVEL", "dosing_auto" to "false"))
        assertEquals(4, dry.dosingMissing.size)
        val ready = ControlState(actuators = base + mapOf("ph_calibration" to "current", "tds_calibration" to "current", "dosing_block" to "PUMP_NOT_RUNNING"))
        assertTrue(ready.dosingMissing.isEmpty()); assertFalse(ready.calibrationMissing)
        assertTrue(ControlState().dosingMissing.isEmpty())
    }

    @Test fun swipe_moves_one_tab_and_stops_at_the_ends() {
        assertEquals(Destination.HISTORY, Destination.HOME.beside(1))
        assertEquals(Destination.CONTROL, Destination.SETTINGS.beside(-1))
        assertNull(Destination.HOME.beside(-1)); assertNull(Destination.SETTINGS.beside(1))
        assertEquals(Destination.HISTORY, Destination.ALERTS.beside(1))
    }

    @Test fun automatic_or_manual_mode_follows_the_reported_state() {
        val auto = ControlState(actuators = mapOf("pump" to "CYCLE_OFF", "dosing_auto" to "true"), lights = LightState("AUTO", false, "BRIGHT", null))
        assertTrue(auto.known)
        assertTrue(auto.manualParts.isEmpty()) // CYCLE_OFF is the normal 2/1 min rest, not manual
        val manual = ControlState(actuators = mapOf("pump" to "PAUSED", "dosing_auto" to "false"), lights = LightState("ON", true, "FORCED_ON", null))
        assertEquals(listOf("bomba en pausa", "dosificación automática apagada", "luces prendidas a mano"), manual.manualParts)
        assertFalse(ControlState().known)
        assertEquals("5.5", rangeNumber(5.5).replace(',', '.'))
        assertEquals("840", rangeNumber(840.0))
        assertEquals("—", rangeNumber(null))
    }
}
