package com.hydromate.mobile

import org.json.JSONObject

/** H-13 / D83: hm-control-1 from the app. The API relays; the ESP32 decides and answers. */
data class CommandOutcome(val id: String, val status: String, val reason: String?, val result: Map<String, String>) {
    val accepted get() = status == "accepted"
    val final get() = status in listOf("accepted", "rejected", "expired", "unconfirmed")
}

class CommandRejectedByApi(message: String) : java.io.IOException(message)

object RemoteControl {
    /** Sends one command and waits for the device answer, the expiry, or the timeout. */
    fun send(base: String, device: String, token: String, production: Boolean, body: JSONObject,
             timeoutMs: Long = 40_000, pollMs: Long = 700): CommandOutcome {
        require(device.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Torre inválida." }
        val (status, created) = AuthApi.call(base, "/api/devices/$device/commands", "POST", token, body.toString(), production)
        when (status) {
            202 -> Unit
            403 -> throw CommandRejectedByApi("Tu rol en esta torre es solo de lectura.")
            404 -> throw CommandRejectedByApi("Tu cuenta no tiene acceso a esta torre.")
            409 -> throw CommandRejectedByApi("Ya hay una orden en curso. Espera su respuesta.")
            422 -> throw CommandRejectedByApi("La orden no es válida.")
            429 -> throw CommandRejectedByApi("Demasiadas órdenes. Espera un minuto.")
            else -> throw TelemetryHttpException(status)
        }
        val id = created.getString("id")
        require(java.util.UUID.fromString(id).toString() == id.lowercase()) { "Identificador de orden inválido." }
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        var last = parse(created)
        while (!last.final && System.nanoTime() < deadline) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            Thread.sleep(pollMs)
            val (code, json) = AuthApi.call(base, "/api/commands/$id", "GET", token, null, production)
            if (code != 200) throw TelemetryHttpException(code)
            last = parse(json)
            require(last.id == id) { "Respuesta de otra orden." }
        }
        return last
    }

    fun parse(json: JSONObject): CommandOutcome {
        val result = json.optJSONObject("result")
        val values = result?.let { r -> r.keys().asSequence().associateWith { r.opt(it).toString() } } ?: emptyMap()
        return CommandOutcome(json.getString("id"), json.getString("status"),
            if (json.isNull("reason")) null else json.optString("reason"), values)
    }

    /** Plain-language explanation of the ESP32 answer. */
    fun explain(outcome: CommandOutcome): String = when (outcome.status) {
        "accepted" -> when (outcome.reason) {
            "STARTED" -> "La torre abrió la válvula; la cierra solo al terminar el pulso."
            "LOW_LEVEL" -> "Aceptada, pero la bomba ya estaba detenida por nivel bajo."
            else -> "La torre aplicó la orden."
        }
        "rejected" -> "La torre la rechazó: " + reasonText(outcome.reason)
        "expired" -> "No llegó a la torre a tiempo, así que no se aplicó. Revisa que la torre tenga Wi-Fi."
        "unconfirmed" -> "Se envió, pero la torre no respondió a tiempo. Revisa el estado reportado antes de repetirla."
        else -> "Esperando respuesta de la torre…"
    }

    fun reasonText(reason: String?): String = when (reason) {
        "LOW_LEVEL" -> "nivel de agua bajo."
        "PUMP_NOT_RUNNING" -> "la bomba no lleva el tiempo mínimo encendida."
        "FAULT_LATCHED" -> "hay una falla de dosificación que se revisa en el equipo."
        "DAILY_LIMIT" -> "se alcanzó el límite diario de ese canal."
        "BUSY" -> "hay otra dosis o mezcla en curso."
        "CLOCK_UNSET" -> "el equipo no tiene hora (NTP)."
        "EXPIRED" -> "la orden llegó vencida."
        "REMOTE_DISABLED" -> "el control remoto está desactivado en el firmware."
        "DOSING_DISABLED" -> "la dosificación está desactivada en el firmware."
        "PUMP_DISABLED" -> "la bomba está desactivada en el firmware."
        "HALTED" -> "el equipo está detenido por un error; revisa el monitor serie."
        "SAFETY_TIMEOUT" -> "la tarea de seguridad no confirmó a tiempo."
        "INVALID" -> "orden no válida."
        else -> reason ?: "sin motivo."
    }
}
