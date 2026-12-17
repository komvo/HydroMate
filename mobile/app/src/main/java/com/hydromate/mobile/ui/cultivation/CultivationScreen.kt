package com.hydromate.mobile.ui.cultivation

import android.app.AlertDialog
import android.text.InputType
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.hydromate.mobile.CropProfile
import com.hydromate.mobile.Limits
import com.hydromate.mobile.R
import com.hydromate.mobile.ui.*
import java.util.Locale

/** D87 (RF-16, RF-20, RF-28, RF-29, RF-34): crop profiles and the limits each tower is checked against. */
data class CultivationState(
    val signedIn: Boolean = false,
    val canOperate: Boolean = false,
    val towerName: String = "",
    val limits: Limits? = null,
    val profiles: List<CropProfile>? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val busy: String? = null,
)

class CultivationActions(
    val reload: () -> Unit = {},
    val saveLimits: (Limits) -> Unit = {},
    val activate: (CropProfile) -> Unit = {},
    val clone: (CropProfile) -> Unit = {},
    val save: (CropProfile, Long?) -> Unit = { _, _ -> },
    val delete: (CropProfile) -> Unit = {},
    val openSettings: () -> Unit = {},
)

/** Number without trailing zeros, for ranges such as 5.5 – 6.5 or 560 – 840. */
fun rangeNumber(value: Double?): String = when {
    value == null -> "—"
    value == Math.floor(value) && kotlin.math.abs(value) < 1e6 -> value.toLong().toString()
    else -> String.format(Locale.getDefault(), "%.1f", value)
}

class CultivationScreen(private val ui: Components) {
    private fun n(value: Double?) = rangeNumber(value)

    fun render(root: LinearLayout, state: CultivationState = CultivationState(), act: CultivationActions = CultivationActions()) = with(ui) {
        portalHeader(root, "Cultivo", "Perfiles y rangos de tu torre", GlassSymbol.CULTIVATION)
        if (!state.signedIn) {
            val empty = card(root)
            empty.addView(text("Inicia sesión para ver los perfiles de cultivo y los rangos de tu torre.", 15))
            empty.addView(button("Ir a iniciar sesión", act.openSettings), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            return@with
        }
        val active = card(root, color(R.color.glass))
        val limits = state.limits
        when {
            limits == null && state.loading -> active.addView(text("Cargando rangos…", 15, true))
            limits == null -> {
                active.addView(text("No se pudieron cargar los rangos", 16, true, color(R.color.warning)))
                state.error?.let { active.addView(text(it, 14, tint = muted)) }
                active.addView(button("Reintentar", act.reload), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            }
            else -> {
                active.addView(badge(limits.profileName?.let { "Perfil activo" } ?: if (limits.isDefault) "Rangos predeterminados" else "Rangos propios", fill = color(R.color.lime)))
                active.addView(text(limits.profileName ?: state.towerName.ifBlank { "Tu torre" }, 22, true, primary))
                active.addView(text("Rangos para las alertas de ${state.towerName.ifBlank { "esta torre" }}:", 14, tint = muted))
                rangeLine(active, "pH", "${n(limits.phMin)} – ${n(limits.phMax)}")
                rangeLine(active, "TDS", "${n(limits.tdsMin)} – ${n(limits.tdsMax)} ppm")
                rangeLine(active, "Temperatura del agua", "${n(limits.tempMin)} – ${n(limits.tempMax)} °C")
                rangeLine(active, "Luz (de ${limits.lightHours[0]} a ${limits.lightHours[1]} h)",
                    if (limits.lightMin == null && limits.lightMax == null) "sin revisar" else "${n(limits.lightMin)} – ${n(limits.lightMax)} lx")
                rangeLine(active, "Aviso sin conexión", "${limits.offlineMinutes} min")
                if (state.canOperate) active.addView(button("Cambiar rangos", { editLimits(limits, act.saveLimits) }, false).apply {
                    isEnabled = state.busy == null }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
                else active.addView(text("Tu rol es de solo lectura: puedes ver los rangos, no cambiarlos.", 14, true, primary))
            }
        }
        state.busy?.let { active.addView(text("$it…", 14, true, primary).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }) }
        if (limits != null) state.error?.let { active.addView(text(it, 14, true, color(R.color.warning)).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }) }

        val note = card(root, color(R.color.warning_soft))
        note.addView(text("Importante", 15, true, color(R.color.warning)))
        note.addView(text("Activar un perfil cambia los rangos de las alertas. La dosificación de la torre todavía apunta a pH 6.0 y 700 ppm: cambiar esos objetivos necesita una actualización del firmware.", 14))

        section(root, "Perfiles", "Toca uno para ver sus rangos, su fuente y qué puedes hacer")
        val profiles = state.profiles
        if (profiles == null) {
            card(root).addView(text(if (state.loading) "Cargando perfiles…" else state.error ?: "Sin perfiles.", 14, tint = muted))
        } else {
            listOf("base" to "Base de HydroMate", "mine" to "Tus perfiles", "public" to "Compartidos por otros").forEach { (kind, title) ->
                val items = profiles.filter { it.kind == kind }
                if (items.isEmpty() && kind != "mine") return@forEach
                root.addView(onBackdrop(text(title, 15, true, backdropInk)).apply { setPadding(dp(4), dp(14), 0, 0) })
                if (items.isEmpty()) { card(root).addView(text("Todavía no tienes perfiles propios. Duplica uno base o crea uno nuevo.", 14, tint = muted)); return@forEach }
                val list = group(root)
                items.forEach { p ->
                    val activeMark = if (p.id == limits?.profileId) " · activo" else ""
                    listRow(list, null, p.name + activeMark, "pH ${n(p.phMin)}–${n(p.phMax)} · ${n(p.tdsMin)}–${n(p.tdsMax)} ppm · ${n(p.tempMin)}–${n(p.tempMax)} °C") {
                        details(p, state, act)
                    }
                }
            }
        }
        root.addView(button("Nuevo perfil", { editProfile(null, act) }, true).apply { isEnabled = state.busy == null },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }

    private fun rangeLine(parent: LinearLayout, label: String, value: String) = with(ui) {
        val stacked = largeText
        val line = (if (stacked) column() else row()).apply { setPadding(0, dp(4), 0, dp(4)); isFocusable = true; contentDescription = "$label: $value" }
        line.addView(text(label, 15, tint = muted).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            if (stacked) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(text(value, 15, true).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            if (!stacked) textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        }, if (stacked) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))
        parent.addView(line)
    }

    private fun details(p: CropProfile, state: CultivationState, act: CultivationActions) = with(ui) {
        val body = buildString {
            append(p.kindTitle).append("\n\n")
            append("pH: ${n(p.phMin)} – ${n(p.phMax)}\n")
            append("TDS: ${n(p.tdsMin)} – ${n(p.tdsMax)} ppm\n")
            append("Temperatura del agua: ${n(p.tempMin)} – ${n(p.tempMax)} °C\n")
            append("Luz: ").append(if (p.dliMin != null) "DLI ${n(p.dliMin)}–${n(p.dliMax)} mol/m²/día" else "DLI no establecido")
            p.lightHours?.let { append(", $it h de luz") }
            append("\n")
            p.notes?.let { append("\n").append(it).append("\n") }
            p.source?.let { append("\nFuente: ").append(it) }
            append("\n\nLa torre mide lux, no DLI: la luz del perfil es una guía, no un límite de alerta.")
        }
        val options = buildList<Pair<String, () -> Unit>> {
            if (state.canOperate) add("Activar en ${state.towerName.ifBlank { "esta torre" }}" to { confirmActivate(p, state, act) })
            add((if (p.mine) "Duplicar" else "Clonar a mis perfiles") to { act.clone(p) })
            if (p.mine) {
                add("Editar" to { editProfile(p, act) })
                add("Eliminar" to {
                    AlertDialog.Builder(context).setTitle("Eliminar «${p.name}»").setMessage("Se borra el perfil. Las torres que lo usaban conservan sus rangos actuales.")
                        .setPositiveButton("Eliminar") { _, _ -> act.delete(p) }.setNegativeButton("Cancelar", null).show()
                })
            }
        }
        val dialog = AlertDialog.Builder(context).setTitle(p.name).setMessage(body).setNegativeButton("Cerrar", null)
        dialog.setPositiveButton(options[0].first) { _, _ -> options[0].second() }
        if (options.size == 2) dialog.setNeutralButton(options[1].first) { _, _ -> options[1].second() }
        if (options.size > 2) dialog.setNeutralButton("Más acciones") { _, _ ->
            AlertDialog.Builder(context).setTitle(p.name).setItems(options.drop(1).map { it.first }.toTypedArray()) { _, i -> options[i + 1].second() }
                .setNegativeButton("Cancelar", null).show()
        }
        dialog.show()
    }

    private fun confirmActivate(p: CropProfile, state: CultivationState, act: CultivationActions) {
        AlertDialog.Builder(ui.context).setTitle("Activar «${p.name}»")
            .setMessage("Los rangos de alertas de ${state.towerName.ifBlank { "la torre" }} pasan a pH ${n(p.phMin)}–${n(p.phMax)}, TDS ${n(p.tdsMin)}–${n(p.tdsMax)} ppm y ${n(p.tempMin)}–${n(p.tempMax)} °C. La dosificación del firmware no cambia.")
            .setPositiveButton("Activar") { _, _ -> act.activate(p) }.setNegativeButton("Cancelar", null).show()
    }

    private class Form(val ui: Components) {
        val layout = ui.column().apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0) }
        var nextId = 7100
        fun field(label: String, value: String, numeric: Boolean = true, hint: String? = null): EditText {
            val id = nextId++
            layout.addView(ui.text(label, 13, true, ui.muted).apply { labelFor = id; setPadding(ui.dp(2), ui.dp(8), 0, ui.dp(2)) })
            return EditText(ui.context).apply {
                this.id = id; setSingleLine(true); setText(value); minHeight = ui.dp(48)
                hint?.let { this.hint = it }
                inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                this@Form.layout.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }
        fun wrap() = ScrollView(ui.context).apply { addView(layout) }
    }

    private fun num(e: EditText): Double? = e.text.toString().trim().replace(',', '.').toDoubleOrNull()

    /** Shows the dialog and keeps it open while a value is wrong, saying which one. */
    private fun dialog(title: String, form: Form, ok: String, submit: () -> String?) {
        val error = ui.text("", 14, true, ui.color(R.color.critical)).apply { visibility = View.GONE; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE }
        form.layout.addView(error)
        val d = AlertDialog.Builder(ui.context).setTitle(title).setView(form.wrap())
            .setPositiveButton(ok, null).setNegativeButton("Cancelar", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val problem = submit()
                if (problem == null) d.dismiss() else { error.text = problem; error.visibility = View.VISIBLE }
            }
        }
        d.show()
    }

    private fun editLimits(current: Limits, save: (Limits) -> Unit) {
        val f = Form(ui)
        val phMin = f.field("pH mínimo", n(current.phMin)); val phMax = f.field("pH máximo", n(current.phMax))
        val tdsMin = f.field("TDS mínimo (ppm)", n(current.tdsMin)); val tdsMax = f.field("TDS máximo (ppm)", n(current.tdsMax))
        val tMin = f.field("Temperatura mínima del agua (°C)", n(current.tempMin)); val tMax = f.field("Temperatura máxima del agua (°C)", n(current.tempMax))
        val lMin = f.field("Luz mínima de día (lx, opcional)", current.lightMin?.let { n(it) } ?: "", hint = "vacío = no revisar")
        val lMax = f.field("Luz máxima de día (lx, opcional)", current.lightMax?.let { n(it) } ?: "", hint = "vacío = no revisar")
        val off = f.field("Avisar sin conexión después de (min)", current.offlineMinutes.toString())
        dialog("Rangos de alertas", f, "Guardar") {
            val values = listOf(phMin, phMax, tdsMin, tdsMax, tMin, tMax).map { num(it) }
            if (values.any { it == null }) return@dialog "Llena pH, TDS y temperatura con números."
            val lightMin = if (lMin.text.isBlank()) null else num(lMin) ?: return@dialog "La luz mínima debe ser un número o quedar vacía."
            val lightMax = if (lMax.text.isBlank()) null else num(lMax) ?: return@dialog "La luz máxima debe ser un número o quedar vacía."
            val minutes = off.text.toString().trim().toIntOrNull() ?: return@dialog "Los minutos sin conexión deben ser un número entero."
            val limits = current.copy(phMin = values[0]!!, phMax = values[1]!!, tdsMin = values[2]!!, tdsMax = values[3]!!,
                tempMin = values[4]!!, tempMax = values[5]!!, lightMin = lightMin, lightMax = lightMax, offlineMinutes = minutes)
            limits.problem() ?: run { save(limits); null }
        }
    }

    private fun editProfile(current: CropProfile?, act: CultivationActions) {
        val f = Form(ui)
        val name = f.field("Nombre", current?.name ?: "", numeric = false)
        val crop = f.field("Cultivo (por ejemplo, lechuga)", current?.crop ?: "", numeric = false)
        val phMin = f.field("pH mínimo", current?.let { n(it.phMin) } ?: "5.5"); val phMax = f.field("pH máximo", current?.let { n(it.phMax) } ?: "6.5")
        val tdsMin = f.field("TDS mínimo (ppm)", current?.let { n(it.tdsMin) } ?: "560"); val tdsMax = f.field("TDS máximo (ppm)", current?.let { n(it.tdsMax) } ?: "840")
        val tMin = f.field("Temperatura mínima del agua (°C)", current?.let { n(it.tempMin) } ?: "18")
        val tMax = f.field("Temperatura máxima del agua (°C)", current?.let { n(it.tempMax) } ?: "24")
        val hours = f.field("Horas de luz al día (opcional)", current?.lightHours?.toString() ?: "")
        val notes = f.field("Notas (opcional)", current?.notes ?: "", numeric = false)
        val source = f.field("Fuente de los rangos (opcional)", current?.source ?: "", numeric = false)
        val public = CheckBox(ui.context).apply {
            text = "Compartir: otros usuarios pueden verlo y clonarlo (nunca cambiarlo)"; isChecked = current?.isPublic ?: false
            minHeight = ui.dp(48); setTextColor(ui.ink)
        }
        f.layout.addView(public)
        dialog(if (current == null) "Nuevo perfil" else "Editar perfil", f, "Guardar") {
            val values = listOf(phMin, phMax, tdsMin, tdsMax, tMin, tMax).map { num(it) }
            if (values.any { it == null }) return@dialog "Llena pH, TDS y temperatura con números."
            val h = if (hours.text.isBlank()) null else hours.text.toString().trim().toIntOrNull()?.takeIf { it in 0..24 }
                ?: return@dialog "Las horas de luz van de 0 a 24."
            val profile = CropProfile(current?.id ?: 0, name.text.toString().trim(), crop.text.toString().trim(),
                notes.text.toString().trim().ifEmpty { null }, source.text.toString().trim().ifEmpty { null },
                values[0]!!, values[1]!!, values[2]!!, values[3]!!, values[4]!!, values[5]!!,
                current?.dliMin, current?.dliMax, h, public.isChecked, "mine", "Tú")
            profile.problem() ?: run { act.save(profile, current?.id); null }
        }
    }
}
