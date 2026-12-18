package com.hydromate.mobile.ui.control

import android.app.AlertDialog
import android.view.View
import android.widget.LinearLayout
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

    /** Everything that keeps the tower from dosing by itself, each with what to do. Empty = nothing missing. */
    val dosingMissing: List<Pair<String, String>> get() = buildList {
        val a = actuators
        if (a.isEmpty()) return@buildList
        if (a["dosing_enabled"] == "false") { add("Dosificación desactivada en la torre" to "Su programa la trae apagada; se activa al cargarlo."); return@buildList }
        a["dosing_fault"]?.takeIf { it != "NONE" }?.let { add("Falla de dosificación" to "Revisa botellas, mangueras y válvulas, y bórrala en la torre con DOSE RESET.") }
        if (a["pump"] == "BLOCKED_LOW_LEVEL" || a["dosing_block"] == "LOW_LEVEL") add("Sin agua según el flotador" to "Llena el depósito. Si ya hay agua, revisa que el flotador suba libre y su cable.")
        if (a["pump"] == "PAUSED") add("Bomba en pausa" to "Reanúdala aquí abajo: solo dosifica con el agua circulando.")
        if (a["dosing_auto"] != "true") add("Automática apagada" to "Actívala aquí abajo.")
        calibrationGap("pH", a["ph_calibration"])?.let { add(it) }
        calibrationGap("TDS", a["tds_calibration"])?.let { add(it) }
        when (a["dosing_block"]) {
            "SENSOR_INVALID" -> add("Sin lectura válida de pH o TDS" to "Revisa que las dos sondas estén conectadas y dentro del agua.")
            "SENSOR_STALE" -> add("Lectura atrasada de pH o TDS" to "Si no se quita sola en un minuto, revisa las sondas.")
            "CLOCK_UNSET" -> add("La torre no tiene hora" to "La toma de internet: revisa su Wi-Fi.")
            "DAILY_LIMIT" -> add("Límite de dosis de hoy" to "Vuelve a dosificar mañana.")
        }
    }
    val calibrationMissing get() = listOf("ph_calibration", "tds_calibration").any { actuators[it] == "default" || actuators[it] == "expired" }

    private fun calibrationGap(sensor: String, value: String?) = when (value) {
        "default" -> "$sensor: calibración sin guardar" to "La torre no tiene ninguna guardada. Ajustar el tornillo de la placa no la guarda: falta el paso por USB."
        "expired" -> "$sensor: calibración vencida" to "Toca repetirla: pH cada 14 días y TDS cada 30."
        else -> null
    }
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
            manual.isEmpty() && state.dosingMissing.isNotEmpty() -> "La bomba sigue su ciclo y las luces prenden con poca luz. La dosificación está activada, pero todavía le falta algo: lo ves en «Dosificación»."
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

        val missing = state.dosingMissing
        if (a.isNotEmpty()) {
            section(root, "Dosificación", "Qué necesita la torre para dosificar sola")
            val dosing = card(root, if (missing.isEmpty()) null else color(R.color.warning_soft))
            if (missing.isEmpty()) {
                dosing.addView(text(if (a["dosing_block"] == "IN_RANGE") "pH y TDS en su objetivo" else "Lista para dosificar", 18, true, primary))
                dosing.addView(text(when (a["dosing_block"]) {
                    "IN_RANGE" -> "No hace falta dosificar ahora."
                    "PUMP_NOT_RUNNING" -> "Espera a que la bomba lleve 1 min encendida."
                    "BUSY" -> "Hay una dosis o una mezcla en curso."
                    else -> "Dosifica cuando pH o TDS salen de su objetivo (pH 6.0, 700 ppm)."
                }, 14, tint = muted))
            } else {
                dosing.addView(text(if (missing.size == 1) "Falta 1 cosa" else "Faltan ${missing.size} cosas", 18, true, color(R.color.warning)))
                missing.forEach { (title, fix) ->
                    dosing.addView(text(title, 15, true).apply { setPadding(0, dp(8), 0, 0) })
                    dosing.addView(text(fix, 14, tint = muted))
                }
            }
            if (state.calibrationMissing) {
                dosing.addView(text("Mientras tanto puedes dosificar a mano con «Dosis a mano…»: no necesita calibración, solo agua y la bomba con 1 min encendida.", 14, tint = ink).apply { setPadding(0, dp(10), 0, 0) })
                // RF-30: calibration is saved at the tower by serial; the firmware has no remote calibration.
                dosing.addView(button("Cómo guardar la calibración", {
                    help("Guardar la calibración", "Se hace en la torre, con la computadora por USB (monitor serie a 115200), no desde la app.\n\n" +
                        "pH: sonda en buffer 6.86, esperar 2 min y escribir CAL PH 6.86; enjuagar, buffer 4.00, esperar y CAL PH 4.00; luego CAL PH SAVE. Debe contestar CAL_PH_SAVED. Verificar con 9.18 (CAL CHECK PH 9.18): error ≤ 0.10.\n\n" +
                        "TDS: sonda y termómetro en patrón de 1413 µS/cm, esperar 2 min y escribir CAL TDS 707. Debe contestar CAL_TDS_SAVED. Verificar con el patrón diluido 1:1 (CAL CHECK TDS 353): error ≤ 5 %.\n\n" +
                        "La torre necesita hora (Wi-Fi) para guardar la fecha. Este aviso desaparece solo cuando las dos quedan guardadas.")
                }, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
        }

        section(root, "Órdenes", "La torre aplica cada una solo si sus protecciones lo permiten")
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
        action(actions, "Dosis a mano…", false) {
            val channels = listOf("A" to "Nutriente A", "B" to "Nutriente B", "UP" to "pH Up", "DOWN" to "pH Down")
            AlertDialog.Builder(context).setTitle("Canal").setItems(channels.map { it.second }.toTypedArray()) { _, i ->
                val durations = listOf(500, 1000, 2000)
                AlertDialog.Builder(context).setTitle("Duración del pulso")
                    .setItems(arrayOf("Medio segundo", "1 segundo", "2 segundos")) { _, j ->
                        confirm("Confirmar dosis", "Entra líquido de verdad al depósito: se abre ${channels[i].second} durante ${durations[j]} ms. Espera a que se mezcle y mira pH y TDS antes de repetir.\n\nLa torre la rechaza si falta agua, si la bomba lleva menos de 1 min encendida, si hay otra dosis o mezcla en curso, si hay una falla o si se llegó al límite diario.", "Enviar") {
                            pulse(channels[i].first, durations[j])
                        }
                    }.setNegativeButton("Cancelar", null).show()
            }.setNegativeButton("Cancelar", null).show()
        }
        a["pulses_today"]?.let { actions.addView(text("Pulsos de hoy: ${pulsesText(it)}", 14, tint = muted).apply { setPadding(0, dp(8), 0, 0) }) }

        val notes = card(root)
        disclosure(notes, "cómo funciona", expanded, expand) { detail ->
            detail.addView(text("La app pide la orden al servidor, el servidor se la entrega a la torre y la torre contesta si la aceptó o la rechazó. Si no responde en 30 s la orden queda «sin confirmar».", 14, tint = muted).apply { setPadding(dp(4), dp(10), dp(4), dp(2)) })
            detail.addView(text("Encender la bomba no existe como orden: «reanudar» solo devuelve la decisión a la torre, que la arranca si hay agua. Las fallas de dosificación se borran en el equipo después de revisarlo.", 14, tint = muted).apply { setPadding(dp(4), dp(6), dp(4), dp(2)) })
        }
        root.addView(button("Volver", back, false).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        })
    }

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

}
