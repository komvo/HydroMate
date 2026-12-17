package com.hydromate.mobile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant

/** H-12: one account session per server. Towers and roles come from the API, never typed in. */
data class Tower(val deviceId: String, val name: String, val role: String) {
    val canOperate get() = role == "owner" || role == "operator"
    val roleTitle get() = when (role) { "owner" -> "propietario"; "operator" -> "operador"; else -> "solo lectura" }
}

data class Session(val token: String, val email: String, val name: String, val towers: List<Tower>, val expiresAt: Instant?) {
    fun expired(now: Instant = Instant.now()) = expiresAt != null && !now.isBefore(expiresAt)
    fun tower(deviceId: String) = towers.find { it.deviceId == deviceId }
}

class LoginException(message: String) : java.io.IOException(message)

object AuthApi {
    fun login(base: String, email: String, password: String, production: Boolean, deviceName: String): Session {
        val body = JSONObject().put("email", email.trim()).put("password", password).put("device_name", deviceName.take(64))
        val (status, json) = call(base, "/api/auth/login", "POST", null, body.toString(), production)
        when (status) {
            200 -> return parse(json, json.getString("token"))
            401 -> throw LoginException("Correo o contraseña incorrectos.")
            422 -> throw LoginException("Escribe un correo válido y tu contraseña.")
            429 -> throw LoginException("Demasiados intentos. Espera un minuto.")
            else -> throw TelemetryHttpException(status)
        }
    }

    /** D86: anyone can create an account; it starts without towers until one is claimed. */
    fun register(base: String, name: String, email: String, password: String, production: Boolean, deviceName: String): Session {
        val body = JSONObject().put("name", name.trim()).put("email", email.trim()).put("password", password)
            .put("device_name", deviceName.take(64))
        val (status, json) = call(base, "/api/auth/register", "POST", null, body.toString(), production)
        when (status) {
            200, 201 -> return parse(json, json.getString("token"))
            422 -> throw LoginException(firstError(json) ?: "Revisa nombre, correo y contraseña.")
            429 -> throw LoginException("Demasiados intentos. Espera un minuto.")
            404 -> throw LoginException("El servidor todavía no permite crear cuentas.")
            else -> throw TelemetryHttpException(status)
        }
    }

    /** Current profile (towers and roles) with the same token. */
    fun me(base: String, token: String, production: Boolean): Session {
        val (status, json) = call(base, "/api/me", "GET", token, null, production)
        if (status != 200) throw TelemetryHttpException(status)
        return parse(json, token)  // /me has no expiry: the caller keeps the one from sign-in
    }

    sealed class Claim {
        data class Done(val tower: Tower) : Claim()
        object NotAnnounced : Claim()
        object BadCode : Claim()
    }

    /** D86: the code of the tower (the one typed for Bluetooth) makes this account its owner. */
    fun claim(base: String, token: String, deviceId: String, code: String, name: String, production: Boolean): Claim {
        val body = JSONObject().put("device_id", deviceId).put("code", code).put("name", name.trim().take(64))
        val (status, json) = call(base, "/api/devices/claim", "POST", token, body.toString(), production)
        return when {
            status == 200 -> Claim.Done(Tower(json.getString("device_id"), json.getString("name"), json.getString("role")))
            status == 404 && json.optString("code") == "NOT_ANNOUNCED" -> Claim.NotAnnounced
            status == 422 && json.optString("code") == "BAD_CODE" -> Claim.BadCode
            status == 422 -> throw LoginException(firstError(json) ?: "Datos de la torre inválidos.")
            status == 429 -> throw LoginException("Demasiados intentos. Espera un minuto.")
            else -> throw TelemetryHttpException(status)
        }
    }

    /** Takes the tower out of this account; 404 means it was already gone, which is fine. */
    fun leave(base: String, token: String, deviceId: String, production: Boolean) {
        require(deviceId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Torre inválida." }
        val (status, _) = call(base, "/api/devices/$deviceId/membership", "DELETE", token, null, production)
        if (status != 204 && status != 404) throw TelemetryHttpException(status)
    }

    internal fun firstError(json: JSONObject): String? {
        val errors = json.optJSONObject("errors") ?: return json.optString("message").ifBlank { null }
        val key = errors.keys().asSequence().firstOrNull() ?: return null
        return errors.optJSONArray(key)?.optString(0)?.ifBlank { null }
    }

    /** Best effort: the token is forgotten locally even if the server cannot be reached. */
    fun logout(base: String, token: String, production: Boolean) {
        runCatching { call(base, "/api/auth/logout", "POST", token, "{}", production) }
    }

    fun parse(json: JSONObject, token: String): Session {
        require(token.isNotBlank() && token.length <= 200) { "Token inválido." }
        val user = json.getJSONObject("user")
        val list = json.optJSONArray("devices") ?: JSONArray()
        val towers = (0 until list.length()).map { i ->
            val item = list.getJSONObject(i)
            val role = item.getString("role")
            require(role in listOf("owner", "operator", "viewer")) { "Rol desconocido." }
            Tower(item.getString("device_id"), item.getString("name"), role)
        }
        val expires = if (json.isNull("expires_at") || !json.has("expires_at")) null else Instant.parse(json.getString("expires_at"))
        return Session(token, user.getString("email"), user.getString("name"), towers, expires)
    }

    internal fun call(base: String, path: String, method: String, token: String?, body: String?, production: Boolean): Pair<Int, JSONObject> {
        val (status, text) = raw(base, path, method, token, body, production)
        return status to (runCatching { JSONObject(text) }.getOrDefault(JSONObject()))
    }

    /** D87: GET of an endpoint that answers a JSON array (crop profiles). */
    internal fun callArray(base: String, path: String, token: String?, production: Boolean): Pair<Int, JSONArray> {
        val (status, text) = raw(base, path, "GET", token, null, production)
        return status to (runCatching { JSONArray(text) }.getOrDefault(JSONArray()))
    }

    private fun raw(base: String, target: String, method: String, token: String?, body: String?, production: Boolean): Pair<Int, String> {
        val root = URI(base.trim().trimEnd('/'))
        require(root.scheme in listOf("http", "https") && !root.host.isNullOrBlank()) { "Dirección del servidor inválida." }
        require(!production || root.scheme == "https") { "Producción requiere HTTPS." }
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").ifEmpty { null }
        val connection = URI(root.scheme, null, root.host, root.port, path, query, null).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8000; connection.readTimeout = 8000
            connection.instanceFollowRedirects = false; connection.useCaches = false
            connection.requestMethod = method
            connection.setRequestProperty("Accept", "application/json")
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val out = StringBuilder(); val buffer = CharArray(4096)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    require(out.length + count <= 200_000) { "Respuesta demasiado grande." }
                    out.append(buffer, 0, count)
                }
                out.toString()
            }.orEmpty()
            return status to text
        } finally { connection.disconnect() }
    }
}

/** Token kept in app-private storage; android:allowBackup="false" keeps it out of backups. */
class AuthStore(context: Context) {
    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)

    private fun key(environment: ConnectionEnvironment, server: String) = java.security.MessageDigest.getInstance("SHA-256")
        .digest("$environment\n${server.trim().trimEnd('/')}".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun load(environment: ConnectionEnvironment, server: String): Session? {
        val raw = prefs.getString(key(environment, server), null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            AuthApi.parse(json, json.getString("token"))
        }.getOrNull()?.takeUnless { it.expired() }
    }

    fun save(environment: ConnectionEnvironment, server: String, session: Session) {
        val towers = JSONArray()
        session.towers.forEach { towers.put(JSONObject().put("device_id", it.deviceId).put("name", it.name).put("role", it.role)) }
        val json = JSONObject().put("token", session.token).put("devices", towers)
            .put("user", JSONObject().put("email", session.email).put("name", session.name))
            .put("expires_at", session.expiresAt?.toString() ?: JSONObject.NULL)
        prefs.edit().putString(key(environment, server), json.toString()).apply()
    }

    fun clear(environment: ConnectionEnvironment, server: String) {
        prefs.edit().remove(key(environment, server)).apply()
    }
}
