package com.hydromate.mobile.ui.settings

import android.app.AlertDialog
import android.text.InputType
import android.view.View
import android.widget.*
import com.hydromate.mobile.PreviewSupport
import com.hydromate.mobile.R
import com.hydromate.mobile.Telemetry
import com.hydromate.mobile.ConnectionEnvironment
import com.hydromate.mobile.BuildConfig
import com.hydromate.mobile.Session
import com.hydromate.mobile.Tower
import com.hydromate.mobile.ui.*
import com.hydromate.mobile.ui.history.Metric

data class ConnectionSettings(val server: String, val device: String, val name: String, val ageMinutes: Int,
    val environment: ConnectionEnvironment = ConnectionEnvironment.DEVELOPMENT) {
    fun draft() = ConnectionDraft(server, device, name, ageMinutes.toString(), environment)
}
data class ConnectionDraft(val server: String, val device: String, val name: String, val age: String,
    val environment: ConnectionEnvironment = ConnectionEnvironment.DEVELOPMENT) {
    fun validated(): ConnectionSettings {
        val url = server.trim().trimEnd('/')
        val tower = device.trim()
        Telemetry.endpoint(url, tower, environment == ConnectionEnvironment.PRODUCTION)
        require(name.trim().isNotEmpty() && name.trim().length <= 64) { "El nombre debe tener entre 1 y 64 caracteres." }
        val minutes = age.toIntOrNull()
        require(minutes != null && minutes in 0..10080) { "La referencia debe ser un entero entre 0 y 10080 minutos." }
        return ConnectionSettings(url, tower, name.trim(), minutes, environment)
    }
}

class SettingsScreen(private val ui: Components) {
    private var server: EditText? = null
    private var device: EditText? = null
    private var name: EditText? = null
    private var age: EditText? = null
    private var diagnostic: LinearLayout? = null
    private var connectionStatus: TextView? = null
    private var environment = ConnectionEnvironment.DEVELOPMENT
    var advanced = false
    var diagnostics = false

    fun draft(): ConnectionDraft? = server?.let {
        ConnectionDraft(it.text.toString(), device!!.text.toString(), name!!.text.toString(), age!!.text.toString(), environment)
    }

    fun render(root: LinearLayout, config: ConnectionDraft, state: ReadingState, save: () -> Unit,
               equipment: () -> Unit, appearance: String, changeAppearance: (String) -> Unit,
               scenario: Int, changeScenario: (Int) -> Unit, saved: List<ConnectionSettings>,
               chooseTower: (ConnectionSettings) -> Unit,
               chooseEnvironment: (ConnectionEnvironment) -> Unit = {},
               session: Session? = null, currentDevice: String = "",
               login: (String, String) -> Unit = { _, _ -> }, logout: () -> Unit = {},
               chooseAccountTower: (Tower) -> Unit = {},
               register: (String, String, String) -> Unit = { _, _, _ -> }, addTower: () -> Unit = {},
               developer: Boolean = true, setDeveloper: (Boolean) -> Unit = {}, leaveTower: (Tower) -> Unit = {},
               pushStatus: String? = null, enablePush: () -> Unit = {}, openAlerts: () -> Unit = {}) = with(ui) {
        environment = config.environment
        portalHeader(root, "Tu HydroMate", "Centro de conexión y preferencias", GlassSymbol.SETTINGS)
        fun field(parent: LinearLayout, title: String, value: String, id: Int,
                  type: Int = InputType.TYPE_CLASS_TEXT): EditText {
            val label = text(title, 13, true, muted).apply { labelFor = id; setPadding(dp(4), dp(10), 0, dp(4)) }
            parent.addView(label)
            return EditText(context).apply {
                this.id = id; inputType = type; setSingleLine(true); setText(value); setTextColor(ink)
                contentDescription = title; minHeight = dp(52)
                background = glass(GlassStyle.FIELD, 16)
                backgroundTintList = null
                setPadding(dp(14), dp(10), dp(14), dp(10))
                parent.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }
        // H-12: the API only answers with a user token and only for that user's towers.
        section(root, "Cuenta")
        val account = card(root)
        if (session == null) {
            account.addView(text("Inicia sesión para ver tus torres, o crea tu cuenta y agrega la tuya.", 14, tint = muted))
            val email = field(account, "Correo", "", 110, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            val password = field(account, "Contraseña", "", 111, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            account.addView(button("Iniciar sesión", { login(email.text.toString(), password.text.toString()) }),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            // D86: self-service account; the towers come later with "Agregar torre".
            account.addView(button("Crear cuenta", {
                val form = column().apply { setPadding(dp(24), dp(8), dp(24), 0) }
                fun input(label: String, value: String, type: Int) = EditText(context).apply {
                    form.addView(text(label, 13, true).apply { setPadding(0, dp(10), 0, dp(2)) })
                    inputType = type; setSingleLine(true); setText(value); form.addView(this)
                }
                val newName = input("Tu nombre", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
                val newEmail = input("Correo", email.text.toString(), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
                val newPassword = input("Contraseña (10+ caracteres)", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
                AlertDialog.Builder(context).setTitle("Crear cuenta").setView(form)
                    .setPositiveButton("Crear") { _, _ ->
                        register(newName.text.toString(), newEmail.text.toString(), newPassword.text.toString())
                    }.setNegativeButton("Cancelar", null).show()
            }, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        } else {
            account.addView(text(session.name, 20, true))
            account.addView(text(session.email, 14, tint = muted))
            val current = session.tower(currentDevice)
            account.addView(text(if (current == null) "La torre configurada no pertenece a tu cuenta."
                else "${current.name} · ${current.roleTitle}", 14, true, primary).apply { setPadding(0, dp(8), 0, 0) })
            account.addView(button("Agregar torre", addTower), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            if (session.towers.isEmpty()) account.addView(text("Todavía no tienes torres: agrega la tuya con su código y tu Wi-Fi.", 14, tint = muted)
                .apply { setPadding(0, dp(8), 0, 0) })
            else account.addView(button("Mis torres (${session.towers.size})", {
                AlertDialog.Builder(context).setTitle("Torres de tu cuenta")
                    .setItems(session.towers.map { "${it.name} · ${it.roleTitle}" }.toTypedArray()) { _, index ->
                        val picked = session.towers[index]
                        AlertDialog.Builder(context).setTitle(picked.name)
                            .setItems(arrayOf("Ver esta torre", "Quitar de mi cuenta")) { _, action ->
                                if (action == 0) chooseAccountTower(picked)
                                else AlertDialog.Builder(context).setTitle("¿Quitar «${picked.name}»?")
                                    .setMessage("Dejarás de verla en tu cuenta. La torre y sus lecturas no se borran: " +
                                        "puedes volver a agregarla cuando quieras con «Agregar torre» y su código.")
                                    .setPositiveButton("Quitar") { _, _ -> leaveTower(picked) }
                                    .setNegativeButton("Cancelar", null).show()
                            }.setNegativeButton("Cancelar", null).show()
                    }
                    .setNegativeButton("Cancelar", null).show()
            }, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            account.addView(button("Cerrar sesión", logout, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        // D87 (RF-21): alerts as phone notifications.
        if (session != null) {
            section(root, "Notificaciones", "Avisos de alertas de tus torres en este teléfono")
            val push = card(root)
            push.addView(text(pushStatus ?: "Revisando…", 14).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
            actions(push, button("Activar notificaciones", enablePush, false), button("Ver alertas", openAlerts, false))
        }
        section(root, "Torre")
        val tower = card(root)
        if (developer) name = field(tower, "Nombre en este teléfono", config.name, 101)
        else { name = null; server = null; device = null; age = null; diagnostic = null }
        tower.addView(button("Equipo y control", equipment, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(if (developer) 12 else 0) })
        if (saved.size > 1) tower.addView(button("Elegir torre guardada", {
            AlertDialog.Builder(context).setTitle("Torres en este teléfono")
                .setItems(saved.map { "${it.name} · ${it.device}" }.toTypedArray()) { _, index -> chooseTower(saved[index]) }
                .setNegativeButton("Cancelar", null).show()
        }, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        if (!developer) {
            // Everyone else sees only whether HydroMate answers; addresses and diagnostics stay in developer mode.
            section(root, "Estado")
            val status = card(root)
            connectionStatus = text("", 15, true, primary).also { status.addView(it) }
            updateState(state, scenario > 0)
        } else {
        section(root, "Conexión · modo desarrollador")
        val connection = card(root)
        connection.addView(button("Entorno: ${config.environment.title}", {
            val environments = if (BuildConfig.DEBUG) ConnectionEnvironment.entries else listOf(ConnectionEnvironment.PRODUCTION)
            AlertDialog.Builder(context).setTitle("Seleccionar conexión")
                .setItems(environments.map { it.title }.toTypedArray()) { _, index -> chooseEnvironment(environments[index]) }
                .setNegativeButton("Cancelar", null).show()
        }, false))
        connection.addView(text(if (config.environment == ConnectionEnvironment.PRODUCTION)
            "HTTPS obligatorio. Solo telemetría con origen real o sensor no disponible; no hay datos demo ni fallback local."
            else "Banco local por USB o red privada. La dirección de producción se guarda por separado.", 14, tint = muted).apply { setPadding(dp(4), dp(10), dp(4), dp(2)) })
        connectionStatus = text("", 14, true, primary).also { it.setPadding(dp(4), dp(2), dp(4), dp(4)); connection.addView(it) }
        disclosure(connection, "conexión avanzada", advanced, { advanced = it }) { form ->
            device = field(form, "Identificador de torre (device_id)", config.device, 102)
            server = field(form, "Servidor · dirección base sin /api", config.server, 103,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
            age = field(form, "Lectura antigua · referencia en minutos", config.age, 104, InputType.TYPE_CLASS_NUMBER)
            form.addView(text("0 desactiva la referencia. Es una ayuda visual, no un indicador de conexión de la torre.", 14, tint = muted))
            disclosure(form, "guía USB, emulador y Wi-Fi") { guide ->
                guide.addView(text("USB: 127.0.0.1:8000 con el enlace ADB preparado en la PC.\nEmulador Android: 10.0.2.2:8000.\nWi-Fi: requiere un servidor accesible en esa red.\nHTTP solo en debug; release requiere HTTPS.", 14, tint = muted))
            }
        }
        connection.addView(button(if (scenario > 0) "Guardar conexión real" else "Guardar y probar conexión", save),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        disclosure(connection, "diagnóstico", diagnostics, { diagnostics = it }) { detail -> diagnostic = detail }
        connection.addView(button("Salir del modo desarrollador", { setDeveloper(false) }, false),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        updateState(state, scenario > 0)
        }

        val hasEc = (state as? ReadingState.Ready)?.values?.firstOrNull()?.ecUsCm != null
        section(root, "Entender HydroMate")
        val learn = group(root)
        listRow(learn, GlassSymbol.IRRIGATION, "Cómo llegan tus datos", "De la torre a este teléfono") {
            help("Cómo llegan tus datos", "1. La torre mide pH, temperatura, TDS, luz y nivel de agua.\n\n" +
                "2. Envía cada lectura cifrada al servidor de HydroMate cuando hay un cambio significativo y, como respaldo, cada 30 s.\n\n" +
                "3. El servidor la guarda. Mientras ves Inicio o Historial, esta app consulta las últimas lecturas cada 2 s.\n\n" +
                "Solicitar medición (botón ⟳ o deslizar hacia abajo) pide al equipo una lectura nueva. Si no responde a tiempo, la app lo indica y conserva las lecturas anteriores.\n\n" +
                "La hora mostrada es la de recepción en el servidor. Una respuesta del servidor no confirma por sí sola que el equipo esté conectado.")
        }
        listRow(learn, GlassSymbol.CHEMISTRY, "Qué mide cada sensor", "pH, temperatura, TDS, luz y agua") {
            help("Qué mide cada sensor", Metric.entries.filter { it != Metric.EC || hasEc }
                .joinToString("\n\n") { "${it.title}: ${it.about}" } +
                "\n\nAgua: un flotador indica si hay agua en el depósito (lecturas v2 o superiores); los registros v1 muestran un porcentaje relativo." +
                "\n\nLos rangos de cada variable se ven y se cambian en Cultivo; si una lectura sale de ellos, aparece una alerta.")
        }
        section(root, "Apariencia")
        val design = card(root)
        design.addView(text("Jardín líquido", 20, true))
        design.addView(text("Cristal translúcido sobre hojas y agua. Elige el jardín claro o la apariencia de tu teléfono.", 14, tint = muted))
        segmented(design, listOf("Jardín claro", "Sistema"), if (appearance == "aero") 0 else 1, if (largeText) 1 else 2,
            { index, active -> "${if (index == 0) "Usar Jardín claro" else "Seguir tema del sistema"}${if (active) ", seleccionado" else ""}" }) { index ->
            val value = if (index == 0) "aero" else "system"
            if (value != appearance) changeAppearance(value)
        }
        design.addView(text("Movimiento breve al navegar; se respeta la desactivación de animaciones de Android.", 14, tint = muted).apply { setPadding(0, dp(10), 0, 0) })

        if (developer && PreviewSupport.options.isNotEmpty() && config.environment == ConnectionEnvironment.DEVELOPMENT) {
            section(root, "Demostración · solo debug")
            val demo = card(root)
            demo.addView(text("Escenarios locales sin conexión al equipo. No se activan al fallar el servidor.", 14, tint = muted))
            demo.addView(button(if (scenario > 0) "Escenario: ${PreviewSupport.options[scenario]}" else "Elegir demostración", {
                AlertDialog.Builder(context).setTitle("Demostración · datos simulados")
                    .setSingleChoiceItems(PreviewSupport.options.toTypedArray(), scenario) { dialog, which ->
                        dialog.dismiss(); changeScenario(which)
                    }.setNegativeButton("Cancelar", null).show()
            }, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            if (scenario > 0) demo.addView(button("Salir de la demostración", { changeScenario(0) }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        // Seven taps on the version open developer mode, as in Android's own settings.
        var taps = 0
        root.addView(text("HydroMate ${BuildConfig.VERSION_NAME}", 13, tint = backdropMuted).apply {
            gravity = android.view.Gravity.CENTER; setPadding(0, dp(16), 0, dp(12))
            setOnClickListener { if (!developer && ++taps >= 7) { taps = 0; setDeveloper(true) } }
        })
    }

    fun updateState(state: ReadingState, demonstration: Boolean) = with(ui) {
        connectionStatus?.text = if (demonstration) "Fuente de demostración · sin consultar servidor" else when (state) {
            is ReadingState.Ready, is ReadingState.Empty -> "Conectado a HydroMate"
            is ReadingState.Loading -> if (state.requested) "Esperando una lectura nueva de la torre…" else "Comprobando la conexión…"
            is ReadingState.Failed -> state.kind.title
            else -> "Conexión sin comprobar"
        }
        diagnostic?.let { detail ->
            detail.removeAllViews()
            detail.addView(text("Comunicación ESP32 y sensores físicos: no verificados.", 14, tint = muted))
            when (state) {
                is ReadingState.Ready -> {
                    detail.addView(text("${if (demonstration) "Consulta simulada" else "Última consulta"} · ${date(state.checked)}", 14))
                    state.values.firstOrNull()?.let {
                        detail.addView(text("Recibido · ${date(it.received)}\nSecuencia · ${it.sequence}\nTorre · ${it.device}", 14, tint = muted))
                    }
                }
                is ReadingState.Empty -> detail.addView(text("Consulta · ${date(state.checked)}\nSin registros; no confirma existencia de la torre.", 14, tint = muted))
                is ReadingState.Failed -> {
                    detail.addView(text(state.kind.explanation, 14))
                    detail.addView(text("Detalle · ${state.detail}", 14, tint = muted))
                }
                else -> Unit
            }
        }
    }
}
