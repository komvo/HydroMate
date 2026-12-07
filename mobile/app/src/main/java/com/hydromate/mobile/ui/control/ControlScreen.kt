package com.hydromate.mobile.ui.control

import android.app.AlertDialog
import android.widget.LinearLayout
import com.hydromate.mobile.ui.*
import java.time.Instant

/** What the control screen needs: the last reported state and what the user may do (H-13 / D83). */
data class ControlState(
    val signedIn: Boolean = false,
    val canOperate: Boolean = false,
    val roleTitle: String? = null,
    val actuators: Map<String, String> = emptyMap(),
    val reportedAt: Instant? = null,
    val sending: String? = null,
    val lastResult: String? = null,
    val lastAccepted: Boolean? = null,
)

class ControlScreen(private val ui: Components) {
    fun render(root: LinearLayout, back: () -> Unit, expanded: Boolean, expand: (Boolean) -> Unit,
               state: ControlState = ControlState(),
               pausePump: (Int) -> Unit = {}, resumePump: () -> Unit = {},
               setAuto: (Boolean) -> Unit = {}, pulse: (String, Int) -> Unit = { _, _ -> }) = with(ui) {
        portalHeader(root, "Control", "Órdenes que el ESP32 confirma", GlassSymbol.CONTROL)
        val a = state.actuators
        val panel = card(root)
        if (a.isEmpty()) {
            panel.addView(badge("Sin estado reportado"))
            panel.addView(text("El ESP32 todavía no envía el estado de la bomba y la dosificación en su telemetría.", 15, tint = muted))
        } else {
            panel.addView(badge("Reportado por el ESP32" + (state.reportedAt?.let { " · ${relativeTime(it)}" } ?: "")))
            panel.addView(text("Bomba: ${pumpText(a["pump"])}", 20, true).apply { setPadding(0, dp(8), 0, dp(2)) })
            panel.addView(text("Alarma: ${if (a["alarm"] == "true") "encendida" else "apagada"}", 15, tint = muted))
            panel.addView(text("Dosificación: ${phaseText(a["dosing_phase"], a["dosing_channel"])} · automático " +
                (if (a["dosing_auto"] == "true") "activado" else "desactivado"), 15, tint = muted))
            a["dosing_fault"]?.takeIf { it != "NONE" }?.let {
                panel.addView(text("Falla de dosificación: $it. Se revisa y se borra en el equipo (DOSE RESET), nunca a distancia.", 15, true, color(com.hydromate.mobile.R.color.critical)))
            }
            a["dosing_block"]?.takeIf { it !in listOf("NONE", "BUSY", "IN_RANGE") }?.let {
                panel.addView(text("Dosificación automática detenida por: ${blockText(it)}", 14, tint = muted))
            }
            a["pulses_today"]?.let { panel.addView(text("Pulsos hoy (A, B, pH+, pH−): $it", 14, tint = muted)) }
        }

        section(root, "Acciones", when {
            !state.signedIn -> "Inicia sesión en Ajustes para controlar"
            !state.canOperate -> "Tu rol (${state.roleTitle ?: "sin acceso"}) es de solo lectura"
            else -> "El ESP32 aplica cada orden solo si sus protecciones lo permiten"
        })
        val actions = card(root)
        val enabled = state.signedIn && state.canOperate && state.sending == null
        fun action(label: String, emphasized: Boolean, run: () -> Unit) {
            actions.addView(button(label, run, emphasized).apply { isEnabled = enabled; alpha = if (enabled) 1f else .5f },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        action("Pausar bomba 5 min", true) { pausePump(300) }
        action("Reanudar bomba (decide el nivel)", false) { resumePump() }
        val auto = a["dosing_auto"] == "true"
        action(if (auto) "Desactivar dosificación automática" else "Activar dosificación automática", false) { setAuto(!auto) }
        action("Pulso de prueba de dosificación…", false) {
            val channels = listOf("A" to "Nutriente A", "B" to "Nutriente B", "UP" to "pH Up", "DOWN" to "pH Down")
            AlertDialog.Builder(context).setTitle("Canal").setItems(channels.map { it.second }.toTypedArray()) { _, i ->
                val durations = listOf(500, 1000, 2000)
                AlertDialog.Builder(context).setTitle("Duración del pulso")
                    .setItems(durations.map { "$it ms" }.toTypedArray()) { _, j ->
                        AlertDialog.Builder(context).setTitle("Confirmar pulso")
                            .setMessage("Abrir ${channels[i].second} durante ${durations[j]} ms. El ESP32 lo rechaza si falta agua, la bomba no está circulando, hay otra dosis en curso, una falla o se llegó al límite diario.")
                            .setPositiveButton("Enviar") { _, _ -> pulse(channels[i].first, durations[j]) }
                            .setNegativeButton("Cancelar", null).show()
                    }.setNegativeButton("Cancelar", null).show()
            }.setNegativeButton("Cancelar", null).show()
        }
        state.sending?.let { actions.addView(text("Enviando: $it · esperando confirmación del ESP32…", 14, true, primary).apply { setPadding(0, dp(10), 0, 0) }) }
        state.lastResult?.let {
            actions.addView(text(it, 14, true, if (state.lastAccepted == true) primary else ink).apply {
                setPadding(0, dp(10), 0, 0); accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
            })
        }

        val notes = card(root)
        disclosure(notes, "cómo funciona", expanded, expand) { detail ->
            detail.addView(text("La app pide la orden al servidor, el servidor la entrega al ESP32 por MQTT y el ESP32 responde aceptada o rechazada con su estado. Si no responde en 30 s la orden queda «sin confirmar».", 14, tint = muted).apply { setPadding(dp(4), dp(10), dp(4), dp(2)) })
            detail.addView(text("Encender la bomba no existe como orden: «reanudar» solo devuelve la decisión al ESP32, que la arranca si hay agua. Las fallas de dosificación se borran en el equipo después de revisarlo.", 14, tint = muted).apply { setPadding(dp(4), dp(6), dp(4), dp(2)) })
        }
        root.addView(button("Volver", back, false).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        })
    }

    private fun pumpText(value: String?) = when (value) {
        "RUNNING" -> "recirculando"
        "PAUSED" -> "en pausa remota"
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
