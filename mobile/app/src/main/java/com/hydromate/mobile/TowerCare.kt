package com.hydromate.mobile

import java.net.URLEncoder
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

/** D87: lamp state, limits, alerts, crop profiles and estimated energy, as the API returns them. */
data class LightState(val mode: String?, val on: Boolean?, val state: String?, val confirmedAt: Instant?) {
    val modeText get() = when (mode) { "ON" -> "prendidas a mano"; "OFF" -> "apagadas a mano"; "AUTO" -> "automático por luz"; else -> "sin confirmar" }
    val stateText get() = when (state) {
        "DARK" -> "poca luz: prendidas"; "BRIGHT" -> "hay luz: apagadas"; "DAY" -> "horario de día: prendidas"
        "NIGHT" -> "horario de noche: apagadas"; "NO_CLOCK" -> "sin hora: apagadas"
        "FORCED_ON" -> "prendidas a mano"; "FORCED_OFF" -> "apagadas a mano"; else -> "desconocido"
    }
}

data class Limits(
    val phMin: Double, val phMax: Double, val tdsMin: Double, val tdsMax: Double,
    val tempMin: Double, val tempMax: Double, val lightMin: Double?, val lightMax: Double?,
    val offlineMinutes: Int, val isDefault: Boolean, val profileId: Long?, val profileName: String?,
    val lightHours: List<Int> = listOf(8, 18),
) {
    fun toJson(): JSONObject = JSONObject().put("ph_min", phMin).put("ph_max", phMax).put("tds_min", tdsMin).put("tds_max", tdsMax)
        .put("water_temp_min", tempMin).put("water_temp_max", tempMax)
        .put("light_min", lightMin ?: JSONObject.NULL).put("light_max", lightMax ?: JSONObject.NULL)
        .put("offline_minutes", offlineMinutes)

    /** Same rules as the API, so the dialog can say what is wrong before sending. */
    fun problem(): String? = when {
        phMin !in 0.0..14.0 || phMax !in 0.0..14.0 -> "El pH va de 0 a 14."
        phMax <= phMin -> "El pH máximo debe ser mayor que el mínimo."
        tdsMin < 0 || tdsMax > 5000 -> "El TDS va de 0 a 5000 ppm."
        tdsMax <= tdsMin -> "El TDS máximo debe ser mayor que el mínimo."
        tempMin < 0 || tempMax > 50 -> "La temperatura va de 0 a 50 °C."
        tempMax <= tempMin -> "La temperatura máxima debe ser mayor que la mínima."
        lightMin != null && lightMax != null && lightMax <= lightMin -> "La luz máxima debe ser mayor que la mínima."
        offlineMinutes !in 2..1440 -> "El aviso de desconexión va de 2 a 1440 minutos."
        else -> null
    }
}

data class Alert(val id: Long, val type: String, val variable: String?, val title: String, val message: String,
                 val open: Boolean, val openedAt: Instant?, val closedAt: Instant?)

data class AlertList(val openCount: Int, val alerts: List<Alert>)

data class CropProfile(
    val id: Long, val name: String, val crop: String, val notes: String?, val source: String?,
    val phMin: Double, val phMax: Double, val tdsMin: Double, val tdsMax: Double, val tempMin: Double, val tempMax: Double,
    val dliMin: Double?, val dliMax: Double?, val lightHours: Int?, val isPublic: Boolean, val kind: String, val author: String,
) {
    val mine get() = kind == "mine"
    val kindTitle get() = when (kind) { "base" -> "Base HydroMate"; "mine" -> if (isPublic) "Tuyo · público" else "Tuyo · privado"; else -> "Público de $author" }
    fun toJson(): JSONObject = JSONObject().put("name", name).put("crop", crop).put("notes", notes ?: JSONObject.NULL)
        .put("source", source ?: JSONObject.NULL).put("ph_min", phMin).put("ph_max", phMax).put("tds_min", tdsMin)
        .put("tds_max", tdsMax).put("water_temp_min", tempMin).put("water_temp_max", tempMax)
        .put("dli_min", dliMin ?: JSONObject.NULL).put("dli_max", dliMax ?: JSONObject.NULL)
        .put("light_hours", lightHours ?: JSONObject.NULL).put("is_public", isPublic)
    fun problem(): String? = when {
        name.isBlank() || crop.isBlank() -> "Escribe el nombre y el cultivo."
        else -> Limits(phMin, phMax, tdsMin, tdsMax, tempMin, tempMax, null, null, 10, false, null, null).problem()
    }
}

data class EnergyDay(val date: String, val pumpMinutes: Double, val pumpWh: Double)
data class Energy(val days: List<EnergyDay>, val totalWh: Double, val watts: Int, val lightsNote: String)

class CareRejected(message: String) : java.io.IOException(message)

object TowerCare {
    private fun path(device: String, suffix: String): String {
        require(device.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Torre inválida." }
        return "/api/devices/$device/$suffix"
    }

    private fun check(status: Int, json: JSONObject, ok: Set<Int> = setOf(200, 201)) {
        if (status in ok) return
        when (status) {
            403 -> throw CareRejected(json.optString("message").ifBlank { "Tu rol en esta torre es solo de lectura." })
            404 -> throw CareRejected("No encontrado o sin acceso. Si acabas de actualizar, el servidor puede tardar unos minutos.")
            422 -> throw CareRejected(firstError(json) ?: "Revisa los valores.")
            429 -> throw CareRejected("Demasiadas solicitudes. Espera un minuto.")
            else -> throw TelemetryHttpException(status)
        }
    }

    private fun firstError(json: JSONObject): String? = json.optJSONObject("errors")?.let { errors ->
        errors.keys().asSequence().firstOrNull()?.let { errors.optJSONArray(it)?.optString(0) }
    } ?: json.optString("message").ifBlank { null }

    private fun instant(json: JSONObject, key: String): Instant? =
        if (json.isNull(key)) null else runCatching { Instant.parse(json.getString(key)) }.getOrNull()

    private fun optDouble(json: JSONObject, key: String): Double? = if (json.isNull(key) || !json.has(key)) null else json.getDouble(key)

    fun lights(base: String, device: String, token: String, production: Boolean): LightState {
        val (status, json) = AuthApi.call(base, path(device, "lights"), "GET", token, null, production)
        check(status, json)
        return parseLights(json)
    }

    fun parseLights(json: JSONObject) = LightState(json.optString("light_mode").takeIf { !json.isNull("light_mode") && it.isNotEmpty() },
        if (json.isNull("light_on") || !json.has("light_on")) null else json.getBoolean("light_on"),
        json.optString("light").takeIf { !json.isNull("light") && it.isNotEmpty() }, instant(json, "confirmed_at"))

    fun limits(base: String, device: String, token: String, production: Boolean): Limits {
        val (status, json) = AuthApi.call(base, path(device, "limits"), "GET", token, null, production)
        check(status, json)
        return parseLimits(json)
    }

    fun saveLimits(base: String, device: String, token: String, production: Boolean, limits: Limits): Limits {
        val (status, json) = AuthApi.call(base, path(device, "limits"), "PUT", token, limits.toJson().toString(), production)
        check(status, json)
        return parseLimits(json)
    }

    fun activate(base: String, device: String, token: String, production: Boolean, profileId: Long): Limits {
        val (status, json) = AuthApi.call(base, path(device, "crop-profile"), "POST", token,
            JSONObject().put("profile_id", profileId).toString(), production)
        check(status, json)
        return parseLimits(json)
    }

    fun parseLimits(json: JSONObject): Limits {
        val profile = json.optJSONObject("crop_profile")
        val hours = json.optJSONArray("light_check_hours")
        return Limits(json.getDouble("ph_min"), json.getDouble("ph_max"), json.getDouble("tds_min"), json.getDouble("tds_max"),
            json.getDouble("water_temp_min"), json.getDouble("water_temp_max"), optDouble(json, "light_min"), optDouble(json, "light_max"),
            json.optInt("offline_minutes", 10), json.optBoolean("is_default"), profile?.optLong("id"), profile?.optString("name"),
            if (hours != null && hours.length() == 2) listOf(hours.getInt(0), hours.getInt(1)) else listOf(8, 18))
    }

    fun alerts(base: String, device: String, token: String, production: Boolean, status: String = "all"): AlertList {
        val (code, json) = AuthApi.call(base, path(device, "alerts") + "?status=$status&limit=60", "GET", token, null, production)
        check(code, json)
        return parseAlerts(json)
    }

    fun parseAlerts(json: JSONObject): AlertList {
        val items = json.optJSONArray("alerts") ?: JSONArray()
        return AlertList(json.optInt("open_count"), (0 until items.length()).map { i ->
            val a = items.getJSONObject(i)
            Alert(a.getLong("id"), a.getString("type"), a.optString("variable").takeIf { !a.isNull("variable") && it.isNotEmpty() },
                a.optString("title"), a.optString("message"), a.optString("status") == "open", instant(a, "opened_at"), instant(a, "closed_at"))
        })
    }

    fun profiles(base: String, token: String, production: Boolean): List<CropProfile> {
        val (status, json) = AuthApi.callArray(base, "/api/crop-profiles", token, production)
        if (status != 200) throw TelemetryHttpException(status)
        return (0 until json.length()).map { parseProfile(json.getJSONObject(it)) }
    }

    fun parseProfile(p: JSONObject) = CropProfile(p.getLong("id"), p.getString("name"), p.getString("crop"),
        p.optString("notes").takeIf { !p.isNull("notes") && it.isNotEmpty() }, p.optString("source").takeIf { !p.isNull("source") && it.isNotEmpty() },
        p.getDouble("ph_min"), p.getDouble("ph_max"), p.getDouble("tds_min"), p.getDouble("tds_max"),
        p.getDouble("water_temp_min"), p.getDouble("water_temp_max"), optDouble(p, "dli_min"), optDouble(p, "dli_max"),
        if (p.isNull("light_hours")) null else p.optInt("light_hours"), p.optBoolean("is_public"), p.optString("kind"), p.optString("author"))

    fun saveProfile(base: String, token: String, production: Boolean, profile: CropProfile, id: Long?): CropProfile {
        val (status, json) = AuthApi.call(base, if (id == null) "/api/crop-profiles" else "/api/crop-profiles/$id",
            if (id == null) "POST" else "PUT", token, profile.toJson().toString(), production)
        check(status, json)
        return parseProfile(json)
    }

    fun cloneProfile(base: String, token: String, production: Boolean, id: Long): CropProfile {
        val (status, json) = AuthApi.call(base, "/api/crop-profiles/$id/clone", "POST", token, "{}", production)
        check(status, json)
        return parseProfile(json)
    }

    fun deleteProfile(base: String, token: String, production: Boolean, id: Long) {
        val (status, json) = AuthApi.call(base, "/api/crop-profiles/$id", "DELETE", token, null, production)
        check(status, json)
    }

    fun energy(base: String, device: String, token: String, production: Boolean, days: Int = 7): Energy {
        val (status, json) = AuthApi.call(base, path(device, "energy") + "?days=$days", "GET", token, null, production)
        check(status, json)
        return parseEnergy(json)
    }

    fun parseEnergy(json: JSONObject): Energy {
        val days = json.optJSONArray("days") ?: JSONArray()
        return Energy((0 until days.length()).map { i -> days.getJSONObject(i).let {
            EnergyDay(it.getString("date"), it.getDouble("pump_minutes"), it.getDouble("pump_wh")) } },
            json.optDouble("total_wh", 0.0), json.optInt("pump_watts", 25), json.optString("lights"))
    }

    /** Returns whether the server has Firebase configured (it may accept the token and still not send). */
    fun registerPush(base: String, token: String, production: Boolean, fcmToken: String): Boolean {
        val (status, json) = AuthApi.call(base, "/api/push-tokens", "POST", token,
            JSONObject().put("token", fcmToken).put("platform", "android").toString(), production)
        check(status, json)
        return json.optBoolean("server_push_enabled")
    }

    fun unregisterPush(base: String, token: String, production: Boolean, fcmToken: String) {
        val (status, json) = AuthApi.call(base, "/api/push-tokens?token=" + URLEncoder.encode(fcmToken, "UTF-8"), "DELETE", token, null, production)
        check(status, json)
    }
}
