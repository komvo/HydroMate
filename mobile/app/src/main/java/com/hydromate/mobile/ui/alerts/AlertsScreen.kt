package com.hydromate.mobile.ui.alerts

import android.view.View
import android.widget.LinearLayout
import com.hydromate.mobile.Alert
import com.hydromate.mobile.AlertList
import com.hydromate.mobile.R
import com.hydromate.mobile.ui.*

/** D87 (RF-13, RF-29): what needs attention in the tower, open first, with date and time. */
data class AlertsState(
    val signedIn: Boolean = false,
    val towerName: String = "",
    val list: AlertList? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val openOnly: Boolean = false,
    val pushText: String = "",
)

class AlertsScreen(private val ui: Components) {
    fun render(root: LinearLayout, state: AlertsState, back: () -> Unit, reload: () -> Unit,
               setOpenOnly: (Boolean) -> Unit, openSettings: () -> Unit) = with(ui) {
        portalHeader(root, "Alertas", state.towerName.ifBlank { "Tu torre" }, GlassSymbol.CONTROL)
        val summary = card(root, if ((state.list?.openCount ?: 0) > 0) color(R.color.warning_soft) else null)
        when {
            !state.signedIn -> {
                summary.addView(text("Inicia sesión para ver las alertas de tu torre.", 15))
                summary.addView(button("Ir a iniciar sesión", openSettings), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            }
            state.list == null && state.loading -> summary.addView(text("Cargando alertas…", 15, true).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
            state.list == null && state.error != null -> {
                summary.addView(text("No se pudieron cargar las alertas", 16, true, color(R.color.warning)))
                summary.addView(text(state.error, 14, tint = muted))
                summary.addView(button("Reintentar", reload), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            }
            else -> {
                val open = state.list?.openCount ?: 0
                summary.addView(text(if (open == 0) "Todo en orden" else if (open == 1) "1 alerta abierta" else "$open alertas abiertas",
                    20, true, if (open == 0) primary else color(R.color.warning)).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
                summary.addView(text(if (open == 0) "Ninguna variable fuera de rango, sensor inválido, nivel bajo, falla ni desconexión."
                    else "Una alerta se cierra sola cuando la torre vuelve a reportar el valor normal.", 14, tint = muted))
                if (state.loading) summary.addView(text("Actualizando…", 13, tint = muted))
                state.error?.let { summary.addView(text("No se pudo actualizar: $it", 13, tint = color(R.color.warning))) }
            }
        }
        if (state.signedIn) {
            summary.addView(text(state.pushText, 13, tint = muted).apply { setPadding(dp(4), dp(8), 0, 0) })
            segmented(summary, listOf("Todas", "Solo abiertas"), if (state.openOnly) 1 else 0, 2,
                { i, active -> (if (i == 0) "Ver todas" else "Ver solo abiertas") + if (active) ", seleccionado" else "" }) { setOpenOnly(it == 1) }
            actions(summary, button("Actualizar", reload, false))
        }

        val items = state.list?.alerts.orEmpty().filter { !state.openOnly || it.open }
        if (state.list != null) {
            section(root, if (state.openOnly) "Abiertas" else "Historial de alertas", "Más recientes primero")
            if (items.isEmpty()) {
                card(root).addView(text(if (state.openOnly) "No hay alertas abiertas." else "Esta torre todavía no tiene alertas.", 15, tint = muted))
            } else {
                val list = group(root)
                items.forEach { alert -> row(list, alert) }
            }
        }
        root.addView(button("Volver", back, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }

    private fun row(parent: LinearLayout, alert: Alert) = with(ui) {
        if (parent.childCount > 0) divider(parent)
        val line = column().apply { setPadding(0, dp(12), 0, dp(12)); minimumHeight = dp(56) }
        line.addView(badge(if (alert.open) "Abierta" else "Cerrada", if (alert.open) color(R.color.on_prominent) else ink,
            if (alert.open) color(R.color.warning) else color(R.color.water_soft)))
        line.addView(text(alert.title, 16, true))
        if (alert.message.isNotBlank()) line.addView(text(alert.message, 14, tint = muted))
        val opened = alert.openedAt?.let { "Desde ${date(it)}" }
        val closed = alert.closedAt?.let { "cerrada ${date(it)}" }
        line.addView(text(listOfNotNull(opened, closed).joinToString(" · "), 13, tint = muted))
        line.isFocusable = true
        line.contentDescription = listOfNotNull(if (alert.open) "Alerta abierta" else "Alerta cerrada", alert.title, alert.message, opened, closed).joinToString(". ")
        parent.addView(line, LinearLayout.LayoutParams(-1, -2))
    }
}
