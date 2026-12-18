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

enum class Destination(val title: String, val icon: GlassSymbol, val inNavigation: Boolean = true) {
    HOME("Inicio", GlassSymbol.HOME),
    HISTORY("Historial", GlassSymbol.HISTORY),
    CULTIVATION("Cultivo", GlassSymbol.CULTIVATION),
    CONTROL("Control", GlassSymbol.CONTROL),
    SETTINGS("Más", GlassSymbol.SETTINGS),
    // D87: opened from Inicio, Control or a notification; not a tab of its own.
    ALERTS("Alertas", GlassSymbol.CONTROL, false);

    /** The tab beside this one, or null at either end. Alertas counts as Inicio, like in the bar. */
    fun beside(step: Int): Destination? = tabs.getOrNull(tabs.indexOf(if (inNavigation) this else HOME) + step)

    companion object { val tabs = entries.filter { it.inNavigation } }
}

enum class FailureKind(val title: String, val explanation: String) {
    DEVICE_TIMEOUT("No llegó una medición nueva", "La torre no contestó a tiempo. Revisa que esté encendida y con Wi-Fi, y vuelve a intentarlo."),
    REQUEST_UNAVAILABLE("Todavía no disponible", "Esta torre todavía no permite pedir una lectura al momento. Las lecturas siguen llegando solas."),
    RATE_LIMIT("Espera antes de solicitar otra lectura", "Pediste varias lecturas seguidas. Intenta de nuevo en un minuto."),
    TIMEOUT("HydroMate está tardando", "No recibimos respuesta a tiempo. Vuelve a intentarlo en un momento."),
    NETWORK("Sin conexión con HydroMate", "Revisa el internet del teléfono. Si sigue igual, el servicio puede estar en mantenimiento: inténtalo más tarde."),
    INVALID("No pudimos leer los datos", "Llegaron datos incompletos. Para no mostrarte valores dudosos, no los enseñamos."),
    AUTH("Inicia sesión", "Tu sesión terminó. Entra con tu cuenta en Más › Cuenta."),
    ROLE("Tu acceso es de solo lectura", "Puedes ver esta torre, pero solo su dueño puede pedir lecturas o controlarla."),
    TOWER("Torre no disponible", "Esta torre no está en tu cuenta o todavía no manda lecturas. Elige una en Más › Mis torres."),
    PARAMETERS("No pudimos consultar esta torre", "Vuelve a elegirla en Más › Mis torres."),
    SERVER("HydroMate no está disponible", "El servicio tuvo un problema. Vuelve a intentarlo más tarde."),
    ADDRESS("Revisa la conexión", "La dirección del servidor o de la torre no es válida (Más › Modo desarrollador).")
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
