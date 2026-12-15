package com.hydromate.mobile.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.hydromate.mobile.Tower
import com.hydromate.mobile.provisioning.TowerSetup
import com.hydromate.mobile.provisioning.WifiNetwork
import com.hydromate.mobile.provisioning.TowerTalkException
import com.hydromate.mobile.ui.Components
import java.util.concurrent.ExecutorService

/**
 * D86 "Agregar torre": Bluetooth permission → find towers in sign-up mode (PROV_<id>) →
 * tower code + Wi-Fi → TowerSetup (Bluetooth, Wi-Fi, claim) → the tower is in the account.
 */
@SuppressLint("MissingPermission") // every Bluetooth call happens after hasPermissions()
class AddTowerFlow(private val activity: Activity, private val ui: Components, private val executor: ExecutorService,
                   private val server: String, private val production: Boolean, private val token: String,
                   private val added: (Tower) -> Unit) {
    companion object {
        const val PERMISSION_REQUEST = 4201
        private const val ENABLE_REQUEST = 4202
        private const val PREFIX = "PROV_"

        fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private val main = Handler(Looper.getMainLooper())
    private val adapter get() = (activity.getSystemService(BluetoothManager::class.java))?.adapter

    private fun hasPermissions() = permissions().all { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    // Turning the phone recreates the activity and closes these dialogs mid-setup: hold the orientation while the flow is open.
    private var heldOrientation: Int? = null
    private fun hold() {
        if (heldOrientation == null) { heldOrientation = activity.requestedOrientation; activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED }
    }
    private fun release() {
        heldOrientation?.let { activity.requestedOrientation = it }
        heldOrientation = null
    }

    fun start() {
        hold()
        if (adapter == null) { release(); ui.help("Sin Bluetooth", "Este teléfono no tiene Bluetooth de bajo consumo."); return }
        if (!hasPermissions()) { activity.requestPermissions(permissions(), PERMISSION_REQUEST); return }
        if (adapter?.isEnabled != true) {
            AlertDialog.Builder(activity).setTitle("Enciende el Bluetooth")
                .setMessage("Para agregar la torre, el teléfono le pasa el Wi-Fi por Bluetooth.")
                .setPositiveButton("Encender") { _, _ ->
                    activity.startActivityForResult(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE), ENABLE_REQUEST)
                }.setNegativeButton("Cancelar") { _, _ -> release() }.setCancelable(false).show()
            return
        }
        scan()
    }

    /** Called from the activity after the permission dialog. */
    fun onPermissions(granted: Boolean) {
        if (granted) start()
        else release().also { ui.help("Permiso necesario", "Sin el permiso de dispositivos cercanos la app no puede encontrar la torre. Puedes darlo en los Ajustes del teléfono › Apps › HydroMate › Permisos.") }
    }

    fun onActivityResult(requestCode: Int, resultCode: Int) {
        if (requestCode != ENABLE_REQUEST) return
        if (resultCode == Activity.RESULT_OK) scan() else release()
    }

    private fun scan() {
        val scanner = adapter?.bluetoothLeScanner ?: run { release(); ui.help("Bluetooth apagado", "Enciende el Bluetooth y vuelve a intentarlo."); return }
        val found = linkedMapOf<String, BluetoothDevice>()
        val names = ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1, mutableListOf())
        val hint = ui.text("Buscando torres cercanas…\n\nSi no aparece: mantén presionado 3 segundos el botón de la torre.", 14)
            .apply { setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(4)) }
        var dialog: AlertDialog? = null
        var chosen = false
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: return
                if (!name.startsWith(PREFIX) || name in found) return
                main.post {
                    if (name in found) return@post
                    found[name] = result.device
                    names.add(name.removePrefix(PREFIX))
                    hint.text = "Elige tu torre:"
                }
            }
            override fun onScanFailed(errorCode: Int) {
                main.post { dialog?.dismiss(); ui.help("No se pudo buscar", "El Bluetooth del teléfono no pudo buscar torres. Apágalo y enciéndelo, y vuelve a intentarlo.") }
            }
        }
        val stop = Runnable { runCatching { scanner.stopScan(callback) } }
        dialog = AlertDialog.Builder(activity).setTitle("Agregar torre")
            .setView(hint)
            .setAdapter(names) { _, index ->
                stop.run()
                chosen = true
                val name = found.keys.elementAt(index)
                askDetails(found.getValue(name), name.removePrefix(PREFIX))
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { stop.run(); main.removeCallbacks(stop); if (!chosen) release() }
            .show()
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        main.postDelayed({
            stop.run()
            if (found.isEmpty()) hint.text = "No encontramos ninguna torre lista para agregarse.\n\nMantén presionado 3 segundos el botón de la torre y vuelve a buscar."
        }, 20_000)
    }

    private fun field(parent: LinearLayout, label: String, value: String, type: Int): EditText {
        parent.addView(ui.text(label, 13, true).apply { setPadding(0, ui.dp(10), 0, ui.dp(2)) })
        return EditText(activity).apply { inputType = type; setSingleLine(true); setText(value); parent.addView(this) }
    }

    /** Step 1: tower code and name. The Wi-Fi comes next, from the list the tower itself hears. */
    private fun askDetails(device: BluetoothDevice, deviceId: String, code: String = "", name: String = "") {
        val form = ui.column().apply { setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0) }
        form.addView(ui.text("Torre $deviceId", 14))
        val codeField = field(form, "Código de la torre (viene en su etiqueta)", code,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val nameField = field(form, "Nombre de la torre", name.ifEmpty { "Mi torre" }, InputType.TYPE_CLASS_TEXT)
        AlertDialog.Builder(activity).setTitle("Datos de la torre").setView(form)
            .setPositiveButton("Siguiente") { _, _ ->
                val typedCode = codeField.text.toString().trim(); val typedName = nameField.text.toString().trim()
                when {
                    typedCode.length < 8 -> problem("El código de la torre tiene al menos 8 caracteres.") { askDetails(device, deviceId, typedCode, typedName) }
                    typedName.isBlank() -> problem("Ponle un nombre a la torre.") { askDetails(device, deviceId, typedCode, typedName) }
                    else -> connect(TowerSetup(activity, server, production, token), device, deviceId, typedCode, typedName)
                }
            }.setNegativeButton("Cancelar") { _, _ -> release() }.setCancelable(false).show()
    }

    private fun problem(message: String, fix: () -> Unit) {
        AlertDialog.Builder(activity).setTitle("Revisa los datos").setMessage(message)
            .setPositiveButton("Corregir") { _, _ -> fix() }.setCancelable(false).show()
    }

    /** Runs [work] on the executor behind a progress dialog; [done] gets the result on the main thread. */
    private fun <T> busy(title: String, work: (progress: (String) -> Unit, cancelled: () -> Boolean) -> T,
                         done: (Result<T>, cancelled: Boolean) -> Unit) {
        val status = TextView(activity).apply { setPadding(ui.dp(24), ui.dp(16), ui.dp(24), ui.dp(8)); textSize = 15f }
        var cancelled = false
        val progress = AlertDialog.Builder(activity).setTitle(title).setView(status).setCancelable(false)
            .setNegativeButton("Cancelar") { _, _ -> cancelled = true }.show()
        executor.submit {
            val result = runCatching { work({ text -> main.post { status.text = text } }, { cancelled }) }
            main.post {
                if (activity.isDestroyed || activity.isFinishing) return@post
                progress.dismiss()
                done(result, cancelled)
            }
        }
    }

    /** Only messages written for the person reach the screen; system texts (addresses, ports) never do. */
    private fun explain(error: Throwable) = when (error) {
        is TowerTalkException, is TowerSetup.Failure, is com.hydromate.mobile.LoginException ->
            error.message ?: "Algo salió mal. Vuelve a intentarlo."
        is java.io.IOException, is com.hydromate.mobile.TelemetryHttpException ->
            "No pudimos comunicarnos con el servidor de HydroMate. Revisa el internet del teléfono; si sigue igual, inténtalo más tarde."
        else -> "Algo salió mal. Vuelve a intentarlo."
    }

    private fun quit(setup: TowerSetup) {
        executor.submit { setup.close() }
        release()
    }

    /** Step 2: Bluetooth + code check + the tower scans for Wi-Fi. */
    private fun connect(setup: TowerSetup, device: BluetoothDevice, deviceId: String, code: String, name: String) {
        busy("Conectando con la torre", { progress, _ -> setup.open(device, deviceId, code, progress) }) { result, cancelled ->
            result.onSuccess { networks ->
                if (cancelled) quit(setup) else chooseNetwork(setup, device, deviceId, code, name, networks)
            }.onFailure { error ->
                setup.close()
                if (cancelled) { release(); return@onFailure }
                AlertDialog.Builder(activity).setTitle("No se pudo conectar con la torre").setMessage(explain(error))
                    .setPositiveButton("Reintentar") { _, _ -> askDetails(device, deviceId, code, name) }
                    .setNegativeButton("Cerrar") { _, _ -> release() }.setCancelable(false).show()
            }
        }
    }

    /** Step 3: the networks the tower hears (2.4 GHz only: its radio can't see 5 GHz). */
    private fun chooseNetwork(setup: TowerSetup, device: BluetoothDevice, deviceId: String, code: String, name: String,
                              networks: List<WifiNetwork>) {
        val bars = arrayOf("▁", "▁▃", "▁▃▅", "▁▃▅▇", "▁▃▅▇█")
        val labels = networks.map { "${it.ssid}    ${bars[it.bars]}${if (it.open) "  (abierta)" else "  🔒"}" } + "Otra red (escribir el nombre)…"
        val hint = ui.text(if (networks.isEmpty()) "La torre no encontró redes. Acércala al módem o busca de nuevo."
                           else "Redes que la torre alcanza a oír (solo 2.4 GHz):", 14)
            .apply { setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(4)) }
        var picked = false
        AlertDialog.Builder(activity).setTitle("Elige el Wi-Fi").setView(hint)
            .setAdapter(ArrayAdapter(activity, android.R.layout.simple_list_item_1, labels)) { _, index ->
                picked = true
                if (index < networks.size) askPassword(setup, device, deviceId, code, name, networks, networks[index].ssid, networks[index].open)
                else askHidden(setup, device, deviceId, code, name, networks)
            }
            .setNeutralButton("Buscar de nuevo") { _, _ ->
                picked = true
                busy("Buscando redes", { progress, _ -> progress("La torre está buscando redes Wi-Fi…"); setup.scan() }) { result, cancelled ->
                    result.onSuccess { if (cancelled) quit(setup) else chooseNetwork(setup, device, deviceId, code, name, it) }
                        .onFailure { error -> if (cancelled) quit(setup) else lost(setup, device, deviceId, code, name, error) }
                }
            }
            .setNegativeButton("Cancelar") { _, _ -> picked = true; quit(setup) }
            .setOnDismissListener { if (!picked) quit(setup) }
            .setCancelable(false).show()
    }

    /** The link dropped: start again from the code (TowerSetup reconnects on its own when sending the Wi-Fi). */
    private fun lost(setup: TowerSetup, device: BluetoothDevice, deviceId: String, code: String, name: String, error: Throwable) {
        setup.close()
        AlertDialog.Builder(activity).setTitle("Se perdió la torre").setMessage(explain(error))
            .setPositiveButton("Reintentar") { _, _ -> connect(setup, device, deviceId, code, name) }
            .setNegativeButton("Cerrar") { _, _ -> release() }.setCancelable(false).show()
    }

    private fun askHidden(setup: TowerSetup, device: BluetoothDevice, deviceId: String, code: String, name: String, networks: List<WifiNetwork>) {
        val form = ui.column().apply { setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0) }
        form.addView(ui.text("Solo para redes ocultas de 2.4 GHz. Una red de 5 GHz no funciona con la torre.", 13))
        val ssidField = field(form, "Nombre de la red", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        AlertDialog.Builder(activity).setTitle("Otra red").setView(form)
            .setPositiveButton("Siguiente") { _, _ ->
                val ssid = ssidField.text.toString()
                if (ssid.isBlank()) chooseNetwork(setup, device, deviceId, code, name, networks)
                else askPassword(setup, device, deviceId, code, name, networks, ssid, open = false)
            }
            .setNegativeButton("Volver") { _, _ -> chooseNetwork(setup, device, deviceId, code, name, networks) }
            .setCancelable(false).show()
    }

    /** Step 4: password (skipped for open networks), then send it and claim the tower. */
    private fun askPassword(setup: TowerSetup, device: BluetoothDevice, deviceId: String, code: String, name: String,
                            networks: List<WifiNetwork>, ssid: String, open: Boolean) {
        if (open) { finish(setup, device, deviceId, code, name, networks, ssid, ""); return }
        val form = ui.column().apply { setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0) }
        val passwordField = field(form, "Contraseña de «$ssid»", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        AlertDialog.Builder(activity).setTitle("Contraseña del Wi-Fi").setView(form)
            .setPositiveButton("Conectar") { _, _ ->
                val password = passwordField.text.toString()
                if (password.length < 8) problem("Las contraseñas de Wi-Fi tienen al menos 8 caracteres.") {
                    askPassword(setup, device, deviceId, code, name, networks, ssid, open)
                } else finish(setup, device, deviceId, code, name, networks, ssid, password)
            }
            .setNegativeButton("Otra red") { _, _ -> chooseNetwork(setup, device, deviceId, code, name, networks) }
            .setCancelable(false).show()
    }

    private fun finish(setup: TowerSetup, device: BluetoothDevice, deviceId: String, code: String, name: String,
                       networks: List<WifiNetwork>, ssid: String, password: String) {
        busy("Agregando $name", { progress, cancelled -> setup.finish(deviceId, ssid, password, name, progress, cancelled) }) { result, cancelled ->
            result.onSuccess { tower ->
                release()
                ui.help("¡Torre agregada!", "${tower.name} ya está en tu cuenta. Las lecturas aparecen en Inicio en cuanto la torre mande la primera.")
                added(tower)
            }.onFailure { error ->
                if (cancelled) { quit(setup); return@onFailure }
                val stillLinked = error is TowerSetup.Failure
                AlertDialog.Builder(activity).setTitle("No se pudo agregar la torre").setMessage(explain(error))
                    .setPositiveButton(if (stillLinked) "Elegir otra vez" else "Reintentar") { _, _ ->
                        if (stillLinked) chooseNetwork(setup, device, deviceId, code, name, networks)
                        else connect(setup, device, deviceId, code, name)
                    }
                    .setNegativeButton("Cerrar") { _, _ -> quit(setup) }.setCancelable(false).show()
            }
        }
    }
}
