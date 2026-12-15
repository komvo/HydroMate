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
import org.json.JSONObject
import com.hydromate.mobile.ui.settings.*
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : Activity() {
    private val executor = Executors.newFixedThreadPool(2)
    private var pending: Future<*>? = null
    private val repository = TelemetryRepository()
    private val requests = RequestFence()
    private var active = false
    private val pollHandler = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            if (active && scenario == 0 && destination in listOf(Destination.HOME, Destination.HISTORY)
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
        configureInsets(frame)
        setContentView(frame)
        frame.requestApplyInsets()
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::goBack)
        render()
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
        pollHandler.removeCallbacks(poll); pollHandler.postDelayed(poll, 2000)
    }

    private fun captureDraft() {
        if (destination == Destination.SETTINGS) settings.draft()?.let { draft = it }
    }
    private fun navigate(next: Destination) {
        captureDraft()
        if (next == Destination.CONTROL && destination != Destination.CONTROL) controlOrigin = destination
        destination = next
        scroll.scrollTo(0, 0); render(); ui.fade(content)
        if (state == ReadingState.Idle && next in listOf(Destination.HOME, Destination.HISTORY)) refreshData()
    }
    private fun goBack() {
        when (destination) {
            Destination.CONTROL -> navigate(controlOrigin)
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
        captureDraft(); invalidateRequest()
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
        if (requestCode == AddTowerFlow.PERMISSION_REQUEST)
            addTowerFlow?.onPermissions(grantResults.isNotEmpty() && grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED })
    }
    private fun signOut() {
        val session = auth.load(config.environment, config.server)
        val server = config.server; val production = config.environment == ConnectionEnvironment.PRODUCTION
        auth.clear(config.environment, config.server)
        invalidateRequest()
        if (session != null) executor.submit { AuthApi.logout(server, session.token, production) }
        state = ReadingState.Failed(FailureKind.AUTH, "Sesión cerrada"); render()
    }
    private fun controlState(): ControlState {
        val session = if (scenario > 0) null else auth.load(config.environment, config.server)
        val tower = session?.tower(config.device)
        val latest = (state as? ReadingState.Ready)?.values?.firstOrNull { it.actuators.isNotEmpty() }
        return ControlState(session != null, tower?.canOperate == true, tower?.roleTitle,
            latest?.actuators ?: emptyMap(), latest?.let { it.captured ?: it.received },
            commandSending, commandResult, commandAccepted)
    }
    private fun sendCommand(label: String, body: JSONObject) {
        val session = auth.load(config.environment, config.server) ?: return
        if (commandSending != null) return
        val server = config.server; val device = config.device
        val production = config.environment == ConnectionEnvironment.PRODUCTION
        commandSending = label; commandResult = null; commandAccepted = null
        if (destination == Destination.CONTROL) render()
        executor.submit {
            val result = runCatching { RemoteControl.send(server, device, session.token, production, body) }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                commandSending = null
                result.onSuccess { outcome ->
                    commandAccepted = outcome.accepted
                    commandResult = "${label.replaceFirstChar { it.uppercase() }}: ${RemoteControl.explain(outcome)}"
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
                { metric = it; navigate(Destination.HISTORY) })
            Destination.HISTORY -> HistoryScreen(ui).render(content, state, metric, { metric = it; render() },
                ::refresh, { navigate(Destination.SETTINGS) })
            Destination.CULTIVATION -> CultivationScreen(ui).render(content)
            Destination.CONTROL -> ControlScreen(ui).render(content, ::goBack, controlExpanded, { controlExpanded = it },
                controlState(),
                { seconds -> sendCommand("pausa de bomba", JSONObject().put("action", "pump_pause").put("seconds", seconds)) },
                { sendCommand("reanudar bomba", JSONObject().put("action", "pump_resume")) },
                { enabled -> sendCommand(if (enabled) "activar automático" else "desactivar automático",
                    JSONObject().put("action", "dosing_auto").put("enabled", enabled)) },
                { channel, ms -> sendCommand("pulso $channel $ms ms",
                    JSONObject().put("action", "dose_pulse").put("channel", channel).put("ms", ms)) })
            Destination.SETTINGS -> settings.render(content, draft, state, ::saveConnection,
                { navigate(Destination.CONTROL) }, appearance, { value ->
                    captureDraft()
                    getSharedPreferences("appearance", MODE_PRIVATE).edit().putString("mode", value).apply()
                    recreate()
                }, scenario, ::selectScenario, connections.saved(), ::selectSavedTower, ::chooseEnvironment,
                auth.load(config.environment, config.server), config.device, ::signIn, ::signOut, ::chooseAccountTower,
                ::register, ::addTower, developer, ::setDeveloper, ::leaveTower)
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
