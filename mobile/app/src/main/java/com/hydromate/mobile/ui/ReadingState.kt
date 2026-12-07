package com.hydromate.mobile.ui

import com.hydromate.mobile.Measurement
import com.hydromate.mobile.TelemetryHttpException
import com.hydromate.mobile.TelemetryState
import com.hydromate.mobile.AcquisitionTimeoutException
import com.hydromate.mobile.AcquisitionUnavailableException
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Duration
import java.time.Instant

enum class Destination(val title: String, val icon: GlassSymbol) {
    HOME("Inicio", GlassSymbol.HOME),
    HISTORY("Historial", GlassSymbol.HISTORY),
    CULTIVATION("Cultivo", GlassSymbol.CULTIVATION),
    CONTROL("Control", GlassSymbol.CONTROL),
    SETTINGS("Más", GlassSymbol.SETTINGS)
}

enum class FailureKind(val title: String, val explanation: String) {
    DEVICE_TIMEOUT("No llegó una medición nueva", "El equipo no confirmó la solicitud a tiempo. Revisa su conexión y vuelve a intentarlo."),
    REQUEST_UNAVAILABLE("Solicitud no disponible", "Esta API o torre todavía no admite solicitudes de lectura. Revisa la versión desplegada."),
    RATE_LIMIT("Espera antes de solicitar otra lectura", "Se alcanzó el límite de solicitudes. Intenta de nuevo en un minuto."),
    TIMEOUT("El servidor está tardando", "La consulta no terminó a tiempo. Puedes volver a intentarlo."),
    NETWORK("No pudimos acceder al servidor", "Revisa el servidor y la conexión USB o Wi-Fi del teléfono."),
    INVALID("No pudimos interpretar las lecturas", "La respuesta está incompleta o no coincide con esta torre. No mostramos valores dudosos."),
    AUTH("Inicia sesión", "Tu sesión no existe o venció. Entra con tu cuenta en Ajustes › Cuenta."),
    ROLE("Tu acceso es de solo lectura", "Puedes ver esta torre, pero pedir lecturas o controlar requiere el rol de operador o propietario."),
    TOWER("Torre no disponible", "Tu cuenta no tiene acceso a esta torre o todavía no tiene telemetría. Elige una torre de tu cuenta en Ajustes."),
    PARAMETERS("Revisa la conexión configurada", "El servidor rechazó los parámetros de consulta."),
    SERVER("El servicio no está disponible", "El servidor respondió con un error. Vuelve a intentarlo más tarde."),
    ADDRESS("Revisa la dirección del servidor", "Introduce una dirección base y una torre válidas en Ajustes.")
}

sealed class ReadingState {
    data object Idle : ReadingState()
    data class Loading(val requested: Boolean = false) : ReadingState()
    data class Empty(val checked: Instant) : ReadingState()
    data class Ready(val values: List<Measurement>, val checked: Instant, val deviceState: TelemetryState? = null) : ReadingState()
    data class Failed(val kind: FailureKind, val detail: String) : ReadingState()
}

fun failure(error: Throwable): ReadingState.Failed {
    val kind = when (error) {
        is AcquisitionTimeoutException -> FailureKind.DEVICE_TIMEOUT
        is AcquisitionUnavailableException -> FailureKind.REQUEST_UNAVAILABLE
        is SocketTimeoutException -> FailureKind.TIMEOUT
        is TelemetryHttpException -> when (error.status) {
            401 -> FailureKind.AUTH
            403 -> FailureKind.ROLE
            404 -> FailureKind.TOWER
            422 -> FailureKind.PARAMETERS
            429 -> FailureKind.RATE_LIMIT
            else -> FailureKind.SERVER
        }
        is IOException -> FailureKind.NETWORK
        else -> FailureKind.INVALID
    }
    return ReadingState.Failed(kind, error.message ?: error.javaClass.simpleName)
}

// This is a user-selected display threshold, never an ESP32 heartbeat or crop limit.
fun isOld(received: Instant, now: Instant, ageMinutes: Int): Boolean =
    ageMinutes > 0 && Duration.between(received, now) >= Duration.ofMinutes(ageMinutes.toLong())

fun relativeTime(instant: Instant, now: Instant = Instant.now()): String {
    val seconds = Duration.between(instant, now).seconds
    return when {
        seconds < 0 -> "fecha adelantada; revisa el reloj del servidor"
        seconds < 60 -> "hace unos segundos"
        seconds < 3600 -> "hace ${seconds / 60} min"
        seconds < 86400 -> "hace ${seconds / 3600} h"
        else -> "hace ${seconds / 86400} días"
    }
}
