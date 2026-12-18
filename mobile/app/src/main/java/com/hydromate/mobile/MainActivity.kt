package com.hydromate.mobile

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import com.hydromate.mobile.ui.*
import com.hydromate.mobile.ui.dashboard.DashboardScreen
import com.hydromate.mobile.ui.history.HistoryScreen
import com.hydromate.mobile.ui.history.Metric
import com.hydromate.mobile.ui.cultivation.CultivationScreen
import com.hydromate.mobile.ui.control.ControlScreen
import com.hydromate.mobile.ui.control.ControlState
import com.hydromate.mobile.ui.alerts.AlertsScreen
import com.hydromate.mobile.ui.alerts.AlertsState
import com.hydromate.mobile.ui.cultivation.CultivationActions
import com.hydromate.mobile.ui.cultivation.CultivationState
import org.json.JSONObject
import com.hydromate.mobile.ui.settings.*
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : Activity() {
    companion object {
        private const val PUSH_PERMISSION = 7301
        private const val NO_TOWER = "Tu cuenta todavía no tiene torres. Agrega la tuya en «Más › Agregar torre»."
    }
    private val executor = Executors.newFixedThreadPool(2)
    private var pending: Future<*>? = null
    private val repository = TelemetryRepository()
    private val requests = RequestFence()
    private var active = false
    private val pollHandler = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            if (active && scenario == 0 && destination in listOf(Destination.HOME, Destination.HISTORY, Destination.CONTROL)
                && (state is ReadingState.Ready || state is ReadingState.Empty) && pending?.isDone != false) {
                refreshData(requestNew = false, background = true)
            }
            if (active) pollHandler.postDelayed(this, 2000)
        }
    }
    private var state: ReadingState = ReadingState.Idle
    private var destination = Destination.HOME
    private var controlOrigin = Destination.HOME
    private var controlExpanded = false
    // H-13 / D83: the command being sent and the last device answer shown on the control screen.
    private var commandSending: String? = null
    private var commandResult: String? = null
    private var commandAccepted: Boolean? = null
    // D87: per-tower data of Control, Cultivo and Alertas; cleared when the tower changes.
    private var careDevice: String? = null
    private var limits: Limits? = null
    private var profiles: List<CropProfile>? = null
    private var alertList: AlertList? = null
    private var lights: LightState? = null
    private val careErrors = mutableMapOf<String, String>()
    private val careLoading = mutableSetOf<String>()
    private var careBusy: String? = null
    private var alertsOpenOnly = false
    private var alertsOrigin = Destination.HOME
    private var alertsCheckedAt = 0L
    private var pushStatus: String? = null
    private var metric = Metric.PH
    private var scenario = 0
    private var appearance = "aero"
    private var developer = false
    private lateinit var connections: ConnectionStore
    private lateinit var auth: AuthStore
    private lateinit var config: ConnectionSettings
    private lateinit var draft: ConnectionDraft
    private lateinit var ui: Components
    private lateinit var content: LinearLayout
    private lateinit var navigation: AeroBottomNavigation
    private lateinit var provenance: LinearLayout
    private lateinit var scroll: RefreshScrollView
    private lateinit var settings: SettingsScreen

    override fun attachBaseContext(newBase: Context) {
        val mode = newBase.getSharedPreferences("appearance", MODE_PRIVATE).getString("mode", "aero")
        val configured = Configuration(newBase.resources.configuration)
        if (mode == "aero") configured.uiMode = (configured.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        super.attachBaseContext(newBase.createConfigurationContext(configured))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Components(this)
        settings = SettingsScreen(ui)
        appearance = getSharedPreferences("appearance", MODE_PRIVATE).getString("mode", "aero")!!
        // The previous app followed the system without a saved preference.
        getSharedPreferences("appearance", MODE_PRIVATE).edit().putString("previous_default", "system").apply()
        connections = ConnectionStore(this)
        auth = AuthStore(this)
        config = connections.current()
        // Server addresses, local bench and diagnostics are for developers: everyone else uses production.
        developer = getSharedPreferences("developer", MODE_PRIVATE).getBoolean("enabled", false)
        if (!developer && config.environment != ConnectionEnvironment.PRODUCTION) config = connections.profile(ConnectionEnvironment.PRODUCTION)
        connections.save(config)
        draft = ConnectionDraft(savedInstanceState?.getString("draft_server") ?: config.server,
            savedInstanceState?.getString("draft_device") ?: config.device,
            savedInstanceState?.getString("draft_name") ?: config.name,
            savedInstanceState?.getString("draft_age_text") ?: config.ageMinutes.toString(), config.environment)
        destination = Destination.entries.find { it.name == savedInstanceState?.getString("destination_name") } ?: Destination.HOME
        controlOrigin = Destination.entries.find { it.name == savedInstanceState?.getString("control_origin") } ?: Destination.HOME
        controlExpanded = savedInstanceState?.getBoolean("control_expanded") ?: false
        settings.advanced = savedInstanceState?.getBoolean("advanced") ?: false
        settings.diagnostics = savedInstanceState?.getBoolean("diagnostics") ?: false
        metric = Metric.entries.getOrElse(savedInstanceState?.getInt("metric") ?: 0) { Metric.PH }
        scenario = (savedInstanceState?.getInt("scenario") ?: 0).takeIf { it in PreviewSupport.options.indices } ?: 0
        if (config.environment == ConnectionEnvironment.PRODUCTION) scenario = 0
        state = PreviewSupport.load(scenario) ?: ReadingState.Idle
        if (scenario == 0) savedInstanceState?.getString("failure_kind")?.let { kind ->
            FailureKind.entries.find { it.name == kind }?.let {
                state = ReadingState.Failed(it, savedInstanceState.getString("failure_detail").orEmpty())
            }
        }
        val frame = GlassScaffold(ui)
        provenance = frame.provenance
        scroll = frame.scroll
        content = frame.content
        navigation = frame.navigation
        scroll.onSwipe = ::swipe
        configureInsets(frame)
        setContentView(frame)
        frame.requestApplyInsets()
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::goBack)
        Push.createChannel(this)
        if (opensAlerts(intent)) destination = Destination.ALERTS
        render()
    }

    private fun opensAlerts(intent: android.content.Intent?) =
        intent?.getBooleanExtra(Push.EXTRA_OPEN_ALERTS, false) == true || intent?.extras?.containsKey("alert_id") == true

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (opensAlerts(intent)) navigate(Destination.ALERTS)
    }

    @Suppress("DEPRECATION")
    private fun configureInsets(frame: View) {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        }
        else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            (if (ui.night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        frame.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val lightBars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                frame.windowInsetsController?.setSystemBarsAppearance(if (ui.night) 0 else lightBars, lightBars)
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                frame.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                navigation.visibility = if (insets.isVisible(WindowInsets.Type.ime())) View.GONE else View.VISIBLE
            } else frame.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
    }

    override fun onStart() {
        super.onStart(); active = true
        if (state == ReadingState.Idle) refreshData()
        else presentState()
        loadCareFor(destination)
        syncPush()
        pollHandler.removeCallbacks(poll); pollHandler.postDelayed(poll, 2000)
    }

    private fun captureDraft() {
        if (destination == Destination.SETTINGS) settings.draft()?.let { draft = it }
    }
    /** Finger drag over the content: the next or previous tab. */
    private fun swipe(step: Int) {
        // A drag inside a field being edited moves its text; it must not lose what was typed.
        if (currentFocus is android.widget.EditText) return
        val next = destination.beside(step) ?: return
        navigate(next); ui.slide(content, step)
    }
    private fun navigate(next: Destination) {
        captureDraft()
        if (next == Destination.CONTROL && destination != Destination.CONTROL) controlOrigin = destination
        if (next == Destination.ALERTS && destination != Destination.ALERTS) alertsOrigin = destination
        destination = next
        scroll.scrollTo(0, 0); render(); ui.fade(content)
        if (state == ReadingState.Idle && next in listOf(Destination.HOME, Destination.HISTORY)) refreshData()
        loadCareFor(next)
    }
    private fun goBack() {
        when (destination) {
            Destination.CONTROL -> navigate(controlOrigin)
            Destination.ALERTS -> navigate(if (alertsOrigin == Destination.ALERTS) Destination.HOME else alertsOrigin)
            Destination.HOME -> finish()
            else -> navigate(Destination.HOME)
        }
    }
    @Deprecated("Compatibility callback below Android 13")
    override fun onBackPressed() = goBack()
    private fun invalidateRequest() {
        requests.invalidate(); pending?.cancel(true); pending = null
    }
    private fun saveConnection() {
        captureDraft()
        val validated = try { draft.validated() } catch (error: IllegalArgumentException) {
            ui.help("Revisa la configuración", error.message.orEmpty()); return
        }
        invalidateRequest(); config = validated; connections.save(config)
        if (config.environment == ConnectionEnvironment.PRODUCTION) scenario = 0
        state = if (scenario > 0) PreviewSupport.load(scenario)!! else ReadingState.Idle
        if (scenario == 0) refreshData() else settings.updateState(state, true)
    }
    private fun selectSavedTower(value: ConnectionSettings) {
        captureDraft(); invalidateRequest(); clearCare()
        config = value; draft = value.draft(); connections.save(value)
        if (config.environment == ConnectionEnvironment.PRODUCTION) scenario = 0
        state = if (scenario > 0) PreviewSupport.load(scenario)!! else ReadingState.Idle
        render()
        if (scenario == 0) refreshData()
    }
    private fun selectScenario(value: Int) {
        captureDraft(); invalidateRequest(); scenario = if (config.environment == ConnectionEnvironment.PRODUCTION) 0 else value
        state = PreviewSupport.load(scenario) ?: ReadingState.Idle
        render()
        if (scenario == 0) refreshData()
    }
    private fun chooseEnvironment(value: ConnectionEnvironment) {
        captureDraft(); invalidateRequest()
        config = connections.profile(value); draft = config.draft(); connections.save(config)
        if (value == ConnectionEnvironment.PRODUCTION) scenario = 0
        state = ReadingState.Idle; render()
    }
    private fun signIn(email: String, password: String) {
        captureDraft()
        val server = config.server; val environment = config.environment
        val production = environment == ConnectionEnvironment.PRODUCTION
        val label = "HydroMate Android · ${Build.MODEL}"
        executor.submit {
            val result = runCatching { AuthApi.login(server, email, password, production, label) }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                result.onFailure { error ->
                    val message = if (error is LoginException) error.message.orEmpty() else failure(error).kind.explanation
                    ui.help("No se pudo iniciar sesión", message); return@runOnUiThread
                }
                val session = result.getOrThrow()
                if (config.server != server || config.environment != environment) return@runOnUiThread
                auth.save(environment, server, session)
                syncPush()
                val tower = session.tower(config.device) ?: session.towers.firstOrNull()
                if (tower != null && tower.deviceId != config.device) chooseAccountTower(tower)
                else { state = ReadingState.Idle; render(); refreshData() }
            }
        }
    }
    // D86: self-service account, then towers with "Agregar torre".
    private fun register(name: String, email: String, password: String) {
        captureDraft()
        val server = config.server; val environment = config.environment
        val production = environment == ConnectionEnvironment.PRODUCTION
        val label = "HydroMate Android · ${Build.MODEL}"
        executor.submit {
            val result = runCatching { AuthApi.register(server, name, email, password, production, label) }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                result.onFailure { error ->
                    val message = if (error is LoginException) error.message.orEmpty() else failure(error).kind.explanation
                    ui.help("No se pudo crear la cuenta", message); return@runOnUiThread
                }
                if (config.server != server || config.environment != environment) return@runOnUiThread
                auth.save(environment, server, result.getOrThrow())
                render()
                ui.help("Cuenta creada", "Ahora agrega tu torre con «Agregar torre»: necesitas su código y tu Wi-Fi de 2.4 GHz.")
            }
        }
    }
    private var addTowerFlow: AddTowerFlow? = null
    private fun addTower() {
        val session = auth.load(config.environment, config.server) ?: return
        val server = config.server; val environment = config.environment
        val production = environment == ConnectionEnvironment.PRODUCTION
        addTowerFlow = AddTowerFlow(this, ui, executor, server, production, session.token) { tower ->
            // Refresh the towers of the account (keeping the sign-in expiry), then show the new one.
            executor.submit {
                val fresh = runCatching { AuthApi.me(server, session.token, production) }.getOrNull()
                runOnUiThread {
                    if (isDestroyed || isFinishing || config.server != server || config.environment != environment) return@runOnUiThread
                    val updated = (fresh ?: session.copy(towers = session.towers + tower)).copy(expiresAt = session.expiresAt)
                    auth.save(environment, server, updated)
                    chooseAccountTower(updated.tower(tower.deviceId) ?: tower)
                }
            }
        }.also { it.start() }
    }
    @Deprecated("Activity result API needs AndroidX; this app uses the platform Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        addTowerFlow?.onActivityResult(requestCode, resultCode)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PUSH_PERMISSION) { syncPush(ask = false); render(); return }
        if (requestCode == AddTowerFlow.PERMISSION_REQUEST)
            addTowerFlow?.onPermissions(grantResults.isNotEmpty() && grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED })
    }
    private fun signOut() {
        val session = auth.load(config.environment, config.server)
        val server = config.server; val production = config.environment == ConnectionEnvironment.PRODUCTION
        auth.clear(config.environment, config.server)
        invalidateRequest()
        val phoneToken = Push.saved(this)
        Push.remember(this, phoneToken, null)
        if (session != null) executor.submit {
            // D87: this phone stops receiving alerts (the server also drops it with the session).
            if (phoneToken != null) runCatching { TowerCare.unregisterPush(server, session.token, production, phoneToken) }
            AuthApi.logout(server, session.token, production)
        }
        clearCare(); pushStatus = null
        state = ReadingState.Failed(FailureKind.AUTH, "Sesión cerrada"); render()
    }
    private fun controlState(): ControlState {
        val session = if (scenario > 0) null else auth.load(config.environment, config.server)
        val tower = session?.tower(config.device)
        val latest = (state as? ReadingState.Ready)?.values?.firstOrNull { it.actuators.isNotEmpty() }
        return ControlState(session != null, tower?.canOperate == true, tower?.roleTitle,
            latest?.actuators ?: emptyMap(), latest?.let { it.captured ?: it.received },
            commandSending, commandResult, commandAccepted, lights, careErrors["lights"],
            (state as? ReadingState.Ready)?.deviceState == TelemetryState.STALE, alertList?.openCount)
    }
    private fun sendCommand(label: String, body: JSONObject) = sendCommands(listOf(label to body))

    /** D87: one or more orders, one after another; stops at the first one the tower does not accept. */
    private fun sendCommands(steps: List<Pair<String, JSONObject>>) {
        val session = auth.load(config.environment, config.server) ?: return
        if (commandSending != null || steps.isEmpty()) return
        val server = config.server; val device = config.device
        val production = config.environment == ConnectionEnvironment.PRODUCTION
        val label = if (steps.size == 1) steps[0].first else "volver a automático"
        commandSending = label; commandResult = null; commandAccepted = null
        if (destination == Destination.CONTROL) render()
        executor.submit {
            val result = runCatching {
                var last: CommandOutcome? = null
                for ((index, step) in steps.withIndex()) {
                    if (steps.size > 1) runOnUiThread { commandSending = "${step.first} (${index + 1} de ${steps.size})"; if (destination == Destination.CONTROL) render() }
                    val outcome = RemoteControl.send(server, device, session.token, production, step.second)
                    last = outcome
                    // Every hm-control-1 answer carries the lamp state (firmware 17/12).
                    if (outcome.result.containsKey("light_mode")) runOnUiThread {
                        if (config.device == device) lights = LightState(outcome.result["light_mode"], outcome.result["light_on"]?.toBooleanStrictOrNull(), outcome.result["light"], Instant.now())
                    }
                    if (!outcome.accepted) break
                }
                last!!
            }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                commandSending = null
                result.onSuccess { outcome ->
                    commandAccepted = outcome.accepted
                    commandResult = "${label.replaceFirstChar { it.uppercase() }}: ${RemoteControl.explain(outcome)}"
                    if (config.device == device) loadLights()
                }.onFailure { error ->
                    commandAccepted = false
                    commandResult = if (error is CommandRejectedByApi) error.message else failure(error).kind.explanation
                    if ((error as? TelemetryHttpException)?.status == 401) auth.clear(config.environment, config.server)
                }
                if (destination == Destination.CONTROL) render()
                // The ESP32 sends a telemetry event after the change; read it to show the new state.
                if (config.server == server && config.device == device) refreshData(background = true)
            }
        }
    }
    private fun chooseAccountTower(tower: Tower) = selectSavedTower(config.copy(device = tower.deviceId, name = tower.name))
    private fun setDeveloper(enabled: Boolean) {
        developer = enabled
        getSharedPreferences("developer", MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
        if (!enabled && config.environment != ConnectionEnvironment.PRODUCTION) chooseEnvironment(ConnectionEnvironment.PRODUCTION)
        else render()
        android.widget.Toast.makeText(this, if (enabled) "Modo desarrollador activado" else "Modo desarrollador desactivado",
            android.widget.Toast.LENGTH_SHORT).show()
    }
    /** Removes the tower from this account only: its history stays and its code adds it back. */
    private fun leaveTower(tower: Tower) {
        val session = auth.load(config.environment, config.server) ?: return
        val server = config.server; val environment = config.environment
        val production = environment == ConnectionEnvironment.PRODUCTION
        executor.submit {
            val result = runCatching { AuthApi.leave(server, session.token, tower.deviceId, production) }
            runOnUiThread {
                if (isDestroyed || isFinishing || config.server != server || config.environment != environment) return@runOnUiThread
                result.onFailure { error ->
                    ui.help("No se pudo quitar la torre", failure(error).kind.explanation); return@runOnUiThread
                }
                val updated = session.copy(towers = session.towers.filter { it.deviceId != tower.deviceId })
                auth.save(environment, server, updated)
                val next = updated.towers.firstOrNull()
                if (config.device == tower.deviceId && next != null) chooseAccountTower(next)
                else { if (config.device == tower.deviceId) invalidateRequest(); render() }
                ui.help("Torre quitada", "${tower.name} ya no está en tu cuenta. Para volver a agregarla usa «Agregar torre» con su código.")
            }
        }
    }
    // ---- D87: limits, alerts, profiles, lamps, energy and push -------------------------------

    private fun clearCare() {
        careDevice = null; limits = null; profiles = null; alertList = null; lights = null
        careErrors.clear(); careLoading.clear(); careBusy = null; alertsCheckedAt = 0
    }

    private fun loadCareFor(target: Destination) {
        if (scenario > 0) return
        when (target) {
            Destination.HOME -> { loadAlerts(throttled = true); if (limits == null) loadLimits() }
            Destination.CONTROL -> { loadLights(); loadAlerts(throttled = true) }
            Destination.CULTIVATION -> { loadLimits(); loadProfiles() }
            Destination.ALERTS -> loadAlerts()
            else -> Unit
        }
    }

    /** Runs one API call for the current tower and shows the result only if the tower did not change. */
    private fun <T> care(key: String, work: (server: String, device: String, token: String, production: Boolean) -> T, done: (T) -> Unit) {
        val session = auth.load(config.environment, config.server) ?: return
        if (scenario > 0 || key in careLoading) return
        if (session.towers.isEmpty()) { careErrors[key] = NO_TOWER; return }
        if (careDevice != requestIdentity()) { clearCare(); careDevice = requestIdentity() }
        val identity = requestIdentity(); val server = config.server; val device = config.device
        val production = config.environment == ConnectionEnvironment.PRODUCTION
        careLoading += key
        executor.submit {
            val result = runCatching { work(server, device, session.token, production) }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                careLoading -= key
                if (identity != requestIdentity()) return@runOnUiThread
                result.onSuccess { careErrors.remove(key); done(it) }.onFailure { error ->
                    if ((error as? TelemetryHttpException)?.status == 401) auth.clear(config.environment, config.server)
                    careErrors[key] = if (error is CareRejected) error.message.orEmpty() else failure(error).kind.explanation
                }
                if (destination != Destination.SETTINGS) render()
            }
        }
    }

    private fun loadLights() = care("lights", TowerCare::lights) { lights = it }
    private fun loadLimits() = care("limits", TowerCare::limits) { limits = it }
    private fun loadProfiles() = care("profiles", { s, _, t, p -> TowerCare.profiles(s, t, p) }) { profiles = it }
    private fun loadAlerts(throttled: Boolean = false) {
        if (throttled && System.currentTimeMillis() - alertsCheckedAt < 30_000 && alertList != null) return
        alertsCheckedAt = System.currentTimeMillis()
        care("alerts", { s, d, t, p -> TowerCare.alerts(s, d, t, p) }) { alertList = it }
    }

    /** Limits or profile changes: shows progress, then reloads both lists. */
    private fun careChange(label: String, work: (String, String, String, Boolean) -> Unit, success: String) {
        if (careBusy != null) return
        careBusy = label; render()
        care("change", { s, d, t, p -> work(s, d, t, p) }) {
            android.widget.Toast.makeText(this, success, android.widget.Toast.LENGTH_SHORT).show()
        }
        // The busy label clears when the change answers (care() re-renders); reload what it touched.
        pollHandler.postDelayed(object : Runnable {
            override fun run() {
                if ("change" in careLoading) { pollHandler.postDelayed(this, 300); return }
                careBusy = null
                careErrors["change"]?.let { careErrors["limits"] = it; careErrors.remove("change") }
                loadLimits(); loadProfiles()
            }
        }, 300)
    }

    private fun cultivationActions() = CultivationActions(
        reload = { loadLimits(); loadProfiles() },
        saveLimits = { l -> careChange("Guardando rangos", { s, d, t, p -> TowerCare.saveLimits(s, d, t, p, l) }, "Rangos guardados") },
        activate = { profile -> careChange("Activando ${profile.name}", { s, d, t, p -> TowerCare.activate(s, d, t, p, profile.id) }, "Perfil ${profile.name} activo") },
        clone = { profile -> careChange("Copiando ${profile.name}", { s, _, t, p -> TowerCare.cloneProfile(s, t, p, profile.id) }, "Copia creada en tus perfiles") },
        save = { profile, id -> careChange("Guardando ${profile.name}", { s, _, t, p -> TowerCare.saveProfile(s, t, p, profile, id) }, "Perfil guardado") },
        delete = { profile -> careChange("Eliminando ${profile.name}", { s, _, t, p -> TowerCare.deleteProfile(s, t, p, profile.id) }, "Perfil eliminado") },
        openSettings = { navigate(Destination.SETTINGS) },
    )

    /** RF-21: registers this phone's FCM token for the signed-in account, once per account and server. */
    private fun syncPush(ask: Boolean = false) {
        val session = auth.load(config.environment, config.server)
        if (session == null) { pushStatus = null; return }
        if (!Push.configured) {
            pushStatus = "Esta versión de la app no trae Firebase, así que no puede recibir notificaciones. Las alertas siguen en la pantalla Alertas."
            return
        }
        if (!Push.permitted(this)) {
            if (ask && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), PUSH_PERMISSION)
            pushStatus = "Notificaciones desactivadas en este teléfono. Toca «Activar notificaciones» para recibir las alertas."
            return
        }
        val account = "${config.server}|${session.email}"
        val server = config.server; val production = config.environment == ConnectionEnvironment.PRODUCTION
        Push.token { fcm, error ->
            if (fcm == null) { runOnUiThread { pushStatus = "No se pudo obtener el registro de Firebase: ${error?.message ?: "sin detalle"}"; if (destination == Destination.SETTINGS) render() }; return@token }
            if (!ask && Push.saved(this) == fcm && Push.registeredFor(this) == account) {
                runOnUiThread { pushStatus = pushStatus ?: "Notificaciones activas en este teléfono."; if (destination == Destination.SETTINGS) render() }
                return@token
            }
            executor.submit {
                val result = runCatching { TowerCare.registerPush(server, session.token, production, fcm) }
                runOnUiThread {
                    result.onSuccess { serverReady ->
                        Push.remember(this, fcm, account)
                        pushStatus = if (serverReady) "Notificaciones activas en este teléfono." else
                            "Teléfono registrado, pero el servidor todavía no tiene Firebase configurado: las alertas se ven en la app."
                    }.onFailure { pushStatus = "No se pudo registrar este teléfono: " + (if (it is CareRejected) it.message else failure(it).kind.explanation) }
                    if (destination == Destination.SETTINGS) render()
                }
            }
        }
    }

    private fun requestIdentity() = "${config.environment}\n${config.server}\n${config.device}"
    private fun refresh() = refreshData(requestNew = true)
    private fun refreshData(requestNew: Boolean = false, background: Boolean = false) {
        if (!active || (state is ReadingState.Loading && scenario == 0)) return
        if (scenario > 0) {
            state = PreviewSupport.load(scenario)!!; presentState(); return
        }
        val endpoint = try { Telemetry.endpoint(config.server, config.device, config.environment == ConnectionEnvironment.PRODUCTION) }
        catch (error: IllegalArgumentException) {
            state = ReadingState.Failed(FailureKind.ADDRESS, error.message.orEmpty()); presentState(); return
        }
        if (!background) {
            invalidateRequest()
            state = ReadingState.Loading(requestNew); presentState()
        }
        // H-12: without a session there is nothing to ask; the API would answer 401.
        val token = auth.load(config.environment, config.server)?.token
        if (token == null) {
            state = ReadingState.Failed(FailureKind.AUTH, "Sin sesión en ${config.server}"); presentState(); return
        }
        val ticket = requests.begin(requestIdentity())
        val requestedDevice = config.device
        val production = config.environment == ConnectionEnvironment.PRODUCTION
        pending = executor.submit {
            val result = runCatching {
                if (requestNew) repository.requestFreshSnapshot(endpoint, requestedDevice, production, token = token)
                else repository.loadSnapshot(endpoint, requestedDevice, production, token)
            }
            runOnUiThread {
                if (!active || isDestroyed || isFinishing || scenario != 0 || !requests.accepts(ticket, requestIdentity())) return@runOnUiThread
                // A rejected token (expired or revoked on the server) ends the local session too.
                if ((result.exceptionOrNull() as? TelemetryHttpException)?.status == 401) auth.clear(config.environment, config.server)
                val previous = state
                state = result.fold(onSuccess = { snapshot ->
                    if (snapshot.readings.isEmpty()) ReadingState.Empty(Instant.now()) else ReadingState.Ready(snapshot.readings, Instant.now(), snapshot.deviceState)
                }, onFailure = ::failure)
                val old = previous as? ReadingState.Ready
                val updated = state as? ReadingState.Ready
                if (!background || old == null || updated == null || old.values != updated.values || old.deviceState != updated.deviceState)
                    presentState()
                if (destination == Destination.HOME || destination == Destination.CONTROL) loadAlerts(throttled = true)
            }
        }
    }
    private fun presentState() {
        // Network results must not replace an active EditText or dismiss its keyboard.
        if (destination == Destination.SETTINGS) {
            settings.updateState(state, scenario > 0); renderProvenance()
        } else render()
    }
    private fun renderProvenance() {
        provenance.removeAllViews()
        val message = when {
            scenario > 0 -> "Demostración · datos simulados"
            config.device.startsWith("test-") || (state as? ReadingState.Ready)?.values?.any { it.synthetic } == true -> "Datos de prueba · ${config.device}"
            (state as? ReadingState.Ready)?.values?.any { it.sources.values.any { source -> source == "simulated" } } == true -> "Contiene variables simuladas · ${config.device}"
            else -> null
        }
        provenance.visibility = if (message == null) View.GONE else View.VISIBLE
        if (message != null) provenance.addView(ui.badge(message).apply {
            gravity = Gravity.CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, LinearLayout.LayoutParams(-1, -2))
    }
    private fun render() {
        content.removeAllViews(); renderProvenance()
        scroll.onRefresh = if (destination in listOf(Destination.HOME, Destination.HISTORY)) ({ refresh() }) else null
        when (destination) {
            Destination.HOME -> DashboardScreen(ui).render(content, state,
                if (scenario > 0) "Torre de demostración" else config.name,
                PreviewSupport.referenceAge(scenario, config.ageMinutes),
                ::refresh, { navigate(Destination.SETTINGS) }, { navigate(Destination.CULTIVATION) }, { navigate(Destination.CONTROL) },
                { metric = it; navigate(Destination.HISTORY) }, limits?.profileName, alertList?.openCount, { navigate(Destination.ALERTS) })
            Destination.HISTORY -> HistoryScreen(ui).render(content, state, metric, { metric = it; render() },
                ::refresh, { navigate(Destination.SETTINGS) })
            Destination.CULTIVATION -> {
                val tower = auth.load(config.environment, config.server)?.tower(config.device)
                CultivationScreen(ui).render(content, CultivationState(auth.load(config.environment, config.server) != null,
                    tower?.canOperate == true, config.name, limits, profiles, "limits" in careLoading || "profiles" in careLoading,
                    careErrors["limits"] ?: careErrors["profiles"], careBusy), cultivationActions())
            }
            Destination.ALERTS -> AlertsScreen(ui).render(content, AlertsState(auth.load(config.environment, config.server) != null,
                config.name, alertList, "alerts" in careLoading, careErrors["alerts"], alertsOpenOnly,
                pushStatus ?: if (Push.configured) "Notificaciones: revisa «Más › Notificaciones»." else "Este teléfono no recibe notificaciones push: revisa las alertas aquí."),
                ::goBack, { loadAlerts() }, { alertsOpenOnly = it; render() }, { navigate(Destination.SETTINGS) })
            Destination.CONTROL -> ControlScreen(ui).render(content, ::goBack, controlExpanded, { controlExpanded = it },
                controlState(),
                { seconds -> sendCommand("pausa de bomba", JSONObject().put("action", "pump_pause").put("seconds", seconds)) },
                { sendCommand("reanudar bomba", JSONObject().put("action", "pump_resume")) },
                { enabled -> sendCommand(if (enabled) "activar automático" else "desactivar automático",
                    JSONObject().put("action", "dosing_auto").put("enabled", enabled)) },
                { channel, ms -> sendCommand("pulso $channel $ms ms",
                    JSONObject().put("action", "dose_pulse").put("channel", channel).put("ms", ms)) },
                { mode -> sendCommand(when (mode) { "on" -> "prender luces"; "off" -> "apagar luces"; else -> "luces en automático" },
                    JSONObject().put("action", "light").put("mode", mode)) },
                { sendCommands(listOf("reanudar bomba" to JSONObject().put("action", "pump_resume"),
                    "activar dosificación automática" to JSONObject().put("action", "dosing_auto").put("enabled", true),
                    "luces en automático" to JSONObject().put("action", "light").put("mode", "auto"))) },
                { navigate(Destination.ALERTS) }, { navigate(Destination.SETTINGS) })
            Destination.SETTINGS -> settings.render(content, draft, state, ::saveConnection,
                { navigate(Destination.CONTROL) }, appearance, { value ->
                    captureDraft()
                    getSharedPreferences("appearance", MODE_PRIVATE).edit().putString("mode", value).apply()
                    recreate()
                }, scenario, ::selectScenario, connections.saved(), ::selectSavedTower, ::chooseEnvironment,
                auth.load(config.environment, config.server), config.device, ::signIn, ::signOut, ::chooseAccountTower,
                ::register, ::addTower, developer, ::setDeveloper, ::leaveTower,
                pushStatus, { syncPush(ask = true) }, { navigate(Destination.ALERTS) })
        }
        navigation.show(destination, ::navigate)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        captureDraft()
        outState.putString("draft_server", draft.server); outState.putString("draft_device", draft.device)
        outState.putString("draft_name", draft.name); outState.putString("draft_age_text", draft.age)
        outState.putString("destination_name", destination.name); outState.putString("control_origin", controlOrigin.name)
        outState.putBoolean("control_expanded", controlExpanded)
        outState.putBoolean("advanced", settings.advanced); outState.putBoolean("diagnostics", settings.diagnostics)
        outState.putInt("metric", metric.ordinal); outState.putInt("scenario", scenario)
        (state as? ReadingState.Failed)?.let {
            outState.putString("failure_kind", it.kind.name); outState.putString("failure_detail", it.detail)
        }
        super.onSaveInstanceState(outState)
    }
    override fun onStop() {
        pollHandler.removeCallbacks(poll)
        captureDraft(); active = false; invalidateRequest()
        if (state is ReadingState.Loading && scenario == 0) state = ReadingState.Idle
        super.onStop()
    }
    override fun onDestroy() {
        executor.shutdownNow(); super.onDestroy()
    }
}
