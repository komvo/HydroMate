package com.hydromate.mobile.ui.control

import android.app.AlertDialog
import android.view.View
import android.widget.LinearLayout
import com.hydromate.mobile.Energy
import com.hydromate.mobile.LightState
import com.hydromate.mobile.R
import com.hydromate.mobile.ui.*
import java.time.Instant

/** What the control screen needs: the last reported state and what the user may do (H-13 / D83, D87). */
data class ControlState(
    val signedIn: Boolean = false,
    val canOperate: Boolean = false,
    val roleTitle: String? = null,
    val actuators: Map<String, String> = emptyMap(),
    val reportedAt: Instant? = null,
    val sending: String? = null,
    val lastResult: String? = null,
    val lastAccepted: Boolean? = null,
    val lights: LightState? = null,
    val lightsError: String? = null,
    val energy: Energy? = null,
    val energyError: String? = null,
    val stale: Boolean = false,
    val openAlerts: Int? = null,
) {
    /** RF-33: automatic = the tower decides everything; any override makes it manual. */
    val manualParts: List<String> get() = buildList {
        if (actuators["pump"] == "PAUSED") add("bomba en pausa")
        if (actuators.isNotEmpty() && actuators["dosing_auto"] != "true") add("dosificación automática apagada")
        if (lights?.mode == "ON" || lights?.mode == "OFF") add("luces ${if (lights.mode == "ON") "prendidas" else "apagadas"} a mano")
    }
    val known get() = actuators.isNotEmpty() || lights?.mode != null
}

class ControlScreen(private val ui: Components) {
    fun render(root: LinearLayout, back: () -> Unit, expanded: Boolean, expand: (Boolean) -> Unit,
               state: ControlState = ControlState(),
               pausePump: (Int) -> Unit = {}, resumePump: () -> Unit = {},
               setAuto: (Boolean) -> Unit = {}, pulse: (String, Int) -> Unit = { _, _ -> },
               setLight: (String) -> Unit = {}, allAutomatic: () -> Unit = {}, openAlerts: () -> Unit = {},
               openSettings: () -> Unit = {}) = with(ui) {
        portalHeader(root, "Control", "Órdenes que la torre confirma", GlassSymbol.CONTROL)
        val a = state.actuators
        val enabled = state.signedIn && state.canOperate && state.sending == null
        fun confirm(title: String, message: String, ok: String, run: () -> Unit) {
            AlertDialog.Builder(context).setTitle(title).setMessage(message)
                .setPositiveButton(ok) { _, _ -> run() }.setNegativeButton("Cancelar", null).show()
        }
        fun action(parent: LinearLayout, label: String, emphasized: Boolean, description: String? = null, run: () -> Unit) {
            parent.addView(button(label, run, emphasized).apply {
                isEnabled = enabled; alpha = if (enabled) 1f else .5f
                description?.let { contentDescription = it }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        // System status first: what the tower last reported and when.
        val panel = card(root, if (state.stale) color(R.color.warning_soft) else null)
        if (a.isEmpty()) {
            panel.addView(badge("Sin estado reportado"))
            panel.addView(text("La torre todavía no envía el estado de la bomba y la dosificación. Revisa que esté encendida y con Wi-Fi.", 15, tint = muted))
        } else {
            panel.addView(badge((if (state.stale) "Sin datos recientes · " else "Reportado por la torre · ") +
                (state.reportedAt?.let { relativeTime(it) } ?: "sin hora")))
            panel.addView(text("Bomba: ${pumpText(a["pump"])}", 20, true).apply { setPadding(0, dp(8), 0, dp(2)) })
            if (a["pump"] == "CYCLE_OFF") panel.addView(text("Es normal: recircula 2 min y descansa 1 min.", 14, tint = muted))
            panel.addView(text("Alarma: ${if (a["alarm"] == "true") "encendida" else "apagada"}", 15, tint = muted))
            panel.addView(text("Dosificación: ${phaseText(a["dosing_phase"], a["dosing_channel"])} · automática " +
                (if (a["dosing_auto"] == "true") "activada" else "desactivada"), 15, tint = muted))
            a["dosing_fault"]?.takeIf { it != "NONE" }?.let {
                panel.addView(text("Falla de dosificación: ${faultText(it)}. Se revisa y se borra en el equipo (DOSE RESET), nunca a distancia.", 15, true, color(R.color.critical)))
            }
            a["dosing_block"]?.takeIf { it !in listOf("NONE", "BUSY", "IN_RANGE") }?.let {
                panel.addView(text("Dosificación automática detenida por: ${blockText(it)}", 14, tint = muted))
            }
        }
        state.openAlerts?.takeIf { it > 0 }?.let { count ->
            panel.addView(button(if (count == 1) "Ver 1 alerta abierta" else "Ver $count alertas abiertas", openAlerts, false),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
        if (!state.signedIn || !state.canOperate) {
            panel.addView(text(if (!state.signedIn) "Inicia sesión en «Más» para dar órdenes." else
                "Tu rol (${state.roleTitle ?: "sin acceso"}) es de solo lectura: puedes ver el estado, no dar órdenes.", 14, true, primary)
                .apply { setPadding(0, dp(10), 0, 0) })
            if (!state.signedIn) panel.addView(button("Iniciar sesión", openSettings, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        state.sending?.let { panel.addView(text("Enviando: $it · esperando confirmación de la torre…", 14, true, primary).apply {
            setPadding(0, dp(10), 0, 0); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }) }
        state.lastResult?.let {
            panel.addView(text(it, 14, true, if (state.lastAccepted == true) primary else color(R.color.warning)).apply {
                setPadding(0, dp(10), 0, 0); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            })
        }

        // RF-33: automatic or manual, always with the level protection stated.
        section(root, "Modo", "Automático: la torre decide. Manual: tú tomas algo del control.")
        val mode = card(root)
        val manual = state.manualParts
        mode.addView(text(when {
            !state.known -> "Modo: sin confirmar"
            manual.isEmpty() -> "Modo automático"
            else -> "Modo manual"
        }, 20, true, if (manual.isEmpty()) primary else color(R.color.warning)))
        mode.addView(text(when {
            !state.known -> "Todavía no hay estado reportado de la bomba ni de las luces."
            manual.isEmpty() -> "La bomba sigue su ciclo, la dosificación corrige pH y TDS y las luces prenden con poca luz."
            else -> "A mano: ${manual.joinToString(", ")}."
        }, 14, tint = muted))
        mode.addView(text("Siempre activo: sin agua la torre apaga la bomba y no dosifica, aunque estés en manual.", 14, true, ink).apply {
            setPadding(0, dp(6), 0, 0)
        })
        if (manual.isNotEmpty()) action(mode, "Volver a automático", true) {
            confirm("Volver a automático", "Se enviarán 3 órdenes, una tras otra: reanudar la bomba (arranca solo si hay agua), activar la dosificación automática y poner las luces en automático por luz.", "Enviar") { allAutomatic() }
        } else if (state.known) action(mode, "Pasar a manual", false) {
            confirm("Pasar a manual", "Se apagará la dosificación automática. Después puedes pausar la bomba y prender o apagar las luces desde esta pantalla. Las protecciones de nivel siguen activas.", "Apagar dosificación") { setAuto(false) }
        }

        // RF-24 / RF-06: lamps. Telemetry does not carry them; the state comes from the last answer.
        section(root, "Luces", "En automático prenden cuando el sensor marca poca luz")
        val lamps = card(root)
        val lights = state.lights
        lamps.addView(text(when {
            lights?.mode == null -> "Estado de las luces: sin confirmar"
            lights.on == true -> "Luces prendidas"
            lights.on == false -> "Luces apagadas"
            else -> "Luces: ${lights.stateText}"
        }, 18, true))
        lamps.addView(text(if (lights?.confirmedAt != null) "Modo ${lights.modeText} · confirmado ${relativeTime(lights.confirmedAt)} (${date(lights.confirmedAt)})"
            else "La torre informa el estado de las luces al responder una orden. Envía una para conocerlo.", 14, tint = muted))
        state.lightsError?.let { lamps.addView(text(it, 13, tint = color(R.color.warning))) }
        action(lamps, "Prender luces", lights?.mode != "ON", "Prender luces a mano") { setLight("on") }
        action(lamps, "Apagar luces", false, "Apagar luces a mano") { setLight("off") }
        action(lamps, "Automático (por luz)", lights?.mode == "ON" || lights?.mode == "OFF", "Luces en automático según el sensor de luz") { setLight("auto") }

        section(root, "Bomba y dosificación", "La torre aplica cada orden solo si sus protecciones lo permiten")
        val actions = card(root)
        action(actions, "Pausar bomba 5 min", false) {
            confirm("Pausar la bomba", "La bomba se detiene 5 minutos y luego vuelve sola a su ciclo. Las raíces quedan sin recirculación durante ese tiempo.", "Pausar") { pausePump(300) }
        }
        action(actions, "Reanudar bomba (decide el nivel)", false) {
            confirm("Reanudar la bomba", "La torre arranca la bomba solo si detecta agua suficiente.", "Reanudar") { resumePump() }
        }
        val auto = a["dosing_auto"] == "true"
        action(actions, if (auto) "Desactivar dosificación automática" else "Activar dosificación automática", false) {
            confirm(if (auto) "Desactivar dosificación" else "Activar dosificación",
                if (auto) "La torre dejará de corregir pH y nutrientes por su cuenta." else
                    "La torre corregirá pH y nutrientes hacia sus objetivos (pH 6.0, 700 ppm). Necesita sensores calibrados y agua suficiente.",
                if (auto) "Desactivar" else "Activar") { setAuto(!auto) }
        }
        action(actions, "Pulso de prueba de dosificación…", false) {
            val channels = listOf("A" to "Nutriente A", "B" to "Nutriente B", "UP" to "pH Up", "DOWN" to "pH Down")
            AlertDialog.Builder(context).setTitle("Canal").setItems(channels.map { it.second }.toTypedArray()) { _, i ->
                val durations = listOf(500, 1000, 2000)
                AlertDialog.Builder(context).setTitle("Duración del pulso")
                    .setItems(arrayOf("Medio segundo", "1 segundo", "2 segundos")) { _, j ->
                        confirm("Confirmar pulso", "Abrir ${channels[i].second} durante ${durations[j]} ms. La torre lo rechaza si falta agua, la bomba no está circulando, hay otra dosis en curso, una falla o se llegó al límite diario.", "Enviar") {
                            pulse(channels[i].first, durations[j])
                        }
                    }.setNegativeButton("Cancelar", null).show()
            }.setNegativeButton("Cancelar", null).show()
        }
        a["pulses_today"]?.let { actions.addView(text("Pulsos de hoy: ${pulsesText(it)}", 14, tint = muted).apply { setPadding(0, dp(8), 0, 0) }) }

        // RF-30: calibration is done at the tower by serial; the app only shows its state.
        section(root, "Calibración de sensores")
        val calibration = card(root)
        if (a["ph_calibration"] == null) calibration.addView(text("La torre todavía no informa su calibración.", 14, tint = muted))
        else {
            calibration.addView(text("pH: ${calibrationText(a["ph_calibration"])}", 16, true, calibrationTone(a["ph_calibration"])))
            calibration.addView(text("TDS: ${calibrationText(a["tds_calibration"])}", 16, true, calibrationTone(a["tds_calibration"])))
            calibration.addView(text("Sin calibración vigente de los dos la torre no dosifica en automático. pH vence a los 14 días y TDS a los 30.", 14, tint = muted))
        }
        calibration.addView(button("Cómo calibrar", {
            help("Cómo calibrar", "Se hace en la torre, con la computadora por USB (monitor serie a 115200), no desde la app.\n\n" +
                "pH: sonda en buffer 6.86, esperar 2 min y escribir CAL PH 6.86; enjuagar, buffer 4.00 y CAL PH 4.00; luego CAL PH SAVE. Verificar con 9.18 (CAL CHECK PH 9.18): error ≤ 0.10.\n\n" +
                "TDS: sonda y termómetro en patrón de 1413 µS/cm, esperar 2 min y escribir CAL TDS 707. Verificar con el patrón diluido 1:1 (CAL CHECK TDS 353): error ≤ 5 %.\n\n" +
                "Guía completa: docs/CALIBRACION.md del proyecto.")
        }, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // RF-26: estimated, never measured.
        section(root, "Consumo estimado", "Estimado con la potencia nominal; no es una medición")
        val power = card(root)
        val energy = state.energy
        when {
            energy != null -> {
                val today = energy.days.lastOrNull()
                power.addView(metric(String.format(java.util.Locale.getDefault(), "%.0f", energy.totalWh), "Wh en ${energy.days.size} días", 28))
                today?.let { power.addView(text("Hoy: bomba ${it.pumpMinutes.toInt()} min ≈ ${String.format(java.util.Locale.getDefault(), "%.1f", it.pumpWh)} Wh", 15)) }
                power.addView(badge("Estimado: bomba ${energy.watts} W × tiempo encendida"))
                power.addView(text("Luces: ${energy.lightsNote.removePrefix("Sin estimar: ").ifBlank { "sin estimar" }}", 13, tint = muted))
            }
            state.energyError != null -> power.addView(text("No se pudo calcular: ${state.energyError}", 14, tint = muted))
            else -> power.addView(text("Calculando…", 14, tint = muted))
        }

        val notes = card(root)
        disclosure(notes, "cómo funciona", expanded, expand) { detail ->
            detail.addView(text("La app pide la orden al servidor, el servidor se la entrega a la torre y la torre contesta si la aceptó o la rechazó. Si no responde en 30 s la orden queda «sin confirmar».", 14, tint = muted).apply { setPadding(dp(4), dp(10), dp(4), dp(2)) })
            detail.addView(text("Encender la bomba no existe como orden: «reanudar» solo devuelve la decisión a la torre, que la arranca si hay agua. Las fallas de dosificación se borran en el equipo después de revisarlo.", 14, tint = muted).apply { setPadding(dp(4), dp(6), dp(4), dp(2)) })
        }
        root.addView(button("Volver", back, false).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        })
    }

    private fun calibrationText(value: String?) = when (value) {
        "current" -> "vigente"; "expired" -> "vencida, recalibrar"; "default" -> "sin calibrar"; else -> "desconocida"
    }

    private fun calibrationTone(value: String?) = if (value == "current") ui.primary else ui.color(R.color.warning)

    private fun pulsesText(raw: String): String {
        val values = raw.trim('[', ']').split(',').map { it.trim() }
        val names = listOf("A", "B", "pH+", "pH−")
        return if (values.size == 4) values.mapIndexed { i, v -> "${names[i]} $v" }.joinToString(", ") else raw
    }

    private fun faultText(value: String) = when (value) {
        "INTERRUPTED_AT_BOOT" -> "una dosis se cortó por un reinicio"
        "STORAGE" -> "no se pudo guardar el diario de dosis"
        "NO_RESPONSE_PH" -> "el pH no respondió a la dosis"
        "NO_RESPONSE_TDS" -> "el TDS no respondió a la dosis"
        "WRONG_DIRECTION" -> "la lectura se movió al lado contrario"
        else -> value
    }

    private fun pumpText(value: String?) = when (value) {
        "RUNNING" -> "recirculando"
        "PAUSED" -> "en pausa a mano"
        "BLOCKED_LOW_LEVEL" -> "detenida por nivel bajo"
        "WAITING_RESTART" -> "esperando para arrancar"
        "CYCLE_OFF" -> "en descanso del ciclo"
        else -> "desconocido"
    }

    private fun phaseText(phase: String?, channel: String?) = when (phase) {
        "IDLE" -> "en reposo"
        "OPENING", "OPEN" -> "dosificando ${channel ?: ""}".trim()
        "CLOSING" -> "cerrando válvula"
        "AB_GAP" -> "esperando para nutriente B"
        "MIXING" -> "mezclando"
        else -> "desconocido"
    }

    private fun blockText(block: String) = when (block) {
        "AUTO_DISABLED" -> "automático desactivado"
        "LOW_LEVEL" -> "nivel bajo"
        "PUMP_NOT_RUNNING" -> "bomba sin circular"
        "PH_NOT_CALIBRATED" -> "pH sin calibración vigente"
        "TDS_NOT_CALIBRATED" -> "TDS sin calibración vigente"
        "SENSOR_INVALID" -> "sensor inválido"
        "SENSOR_STALE" -> "lectura atrasada"
        "CLOCK_UNSET" -> "equipo sin hora"
        "DAILY_LIMIT" -> "límite diario"
        "FAULT_LATCHED" -> "falla enclavada"
        else -> block
    }
}
