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
import com.hydromate.mobile.provisioning.WrongTowerCodeException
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

    fun start() {
        if (adapter == null) { ui.help("Sin Bluetooth", "Este teléfono no tiene Bluetooth de bajo consumo."); return }
        if (!hasPermissions()) { activity.requestPermissions(permissions(), PERMISSION_REQUEST); return }
        if (adapter?.isEnabled != true) {
            AlertDialog.Builder(activity).setTitle("Enciende el Bluetooth")
                .setMessage("Para agregar la torre, el teléfono le pasa el Wi-Fi por Bluetooth.")
                .setPositiveButton("Encender") { _, _ ->
                    activity.startActivityForResult(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE), ENABLE_REQUEST)
                }.setNegativeButton("Cancelar", null).show()
            return
        }
        scan()
    }

    /** Called from the activity after the permission dialog. */
    fun onPermissions(granted: Boolean) {
        if (granted) start()
        else ui.help("Permiso necesario", "Sin el permiso de dispositivos cercanos la app no puede encontrar la torre. Puedes darlo en Ajustes › Apps › HydroMate › Permisos.")
    }

    fun onActivityResult(requestCode: Int, resultCode: Int) {
        if (requestCode == ENABLE_REQUEST && resultCode == Activity.RESULT_OK) scan()
    }

    private fun scan() {
        val scanner = adapter?.bluetoothLeScanner ?: run { ui.help("Bluetooth apagado", "Enciende el Bluetooth y vuelve a intentarlo."); return }
        val found = linkedMapOf<String, BluetoothDevice>()
        val names = ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1, mutableListOf())
        val hint = ui.text("Buscando torres cercanas…\n\nSi no aparece: mantén el botón BOOT de la torre 3 segundos para abrir el alta.", 14)
            .apply { setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(4)) }
        var dialog: AlertDialog? = null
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
                main.post { dialog?.dismiss(); ui.help("No se pudo buscar", "Error de Bluetooth $errorCode. Apaga y enciende el Bluetooth.") }
            }
        }
        val stop = Runnable { runCatching { scanner.stopScan(callback) } }
        dialog = AlertDialog.Builder(activity).setTitle("Agregar torre")
            .setView(hint)
            .setAdapter(names) { _, index ->
                stop.run()
                val name = found.keys.elementAt(index)
                askDetails(found.getValue(name), name.removePrefix(PREFIX))
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { stop.run(); main.removeCallbacks(stop) }
            .show()
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        main.postDelayed({
            stop.run()
            if (found.isEmpty()) hint.text = "No se encontró ninguna torre en modo alta.\n\nMantén el botón BOOT de la torre 3 segundos (o conéctala sin Wi-Fi configurado) y vuelve a buscar."
        }, 20_000)
    }

    private fun field(parent: LinearLayout, label: String, value: String, type: Int): EditText {
        parent.addView(ui.text(label, 13, true).apply { setPadding(0, ui.dp(10), 0, ui.dp(2)) })
        return EditText(activity).apply { inputType = type; setSingleLine(true); setText(value); parent.addView(this) }
    }

    private fun askDetails(device: BluetoothDevice, deviceId: String, code: String = "", ssid: String = "", name: String = "") {
        val form = ui.column().apply { setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0) }
        form.addView(ui.text("Torre $deviceId", 14))
        val codeField = field(form, "Código de la torre (etiqueta, 8+ caracteres)", code,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val ssidField = field(form, "Wi-Fi de 2.4 GHz (nombre de la red)", ssid, InputType.TYPE_CLASS_TEXT)
        val passwordField = field(form, "Contraseña del Wi-Fi", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val nameField = field(form, "Nombre de la torre", name.ifEmpty { "Mi torre" }, InputType.TYPE_CLASS_TEXT)
        AlertDialog.Builder(activity).setTitle("Datos para la torre").setView(form)
            .setPositiveButton("Agregar") { _, _ ->
                val values = listOf(codeField, ssidField, passwordField, nameField).map { it.text.toString() }
                when {
                    values[0].trim().length < 8 -> retry(device, deviceId, values, "El código de la torre tiene al menos 8 caracteres.")
                    values[1].isBlank() -> retry(device, deviceId, values, "Escribe el nombre de la red Wi-Fi.")
                    values[3].isBlank() -> retry(device, deviceId, values, "Ponle un nombre a la torre.")
                    else -> run(device, deviceId, values[0].trim(), values[1], values[2], values[3].trim())
                }
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun retry(device: BluetoothDevice, deviceId: String, values: List<String>, message: String) {
        AlertDialog.Builder(activity).setTitle("Revisa los datos").setMessage(message)
            .setPositiveButton("Corregir") { _, _ -> askDetails(device, deviceId, values[0], values[1], values[3]) }.show()
    }

    private fun run(device: BluetoothDevice, deviceId: String, code: String, ssid: String, password: String, name: String) {
        val status = TextView(activity).apply { setPadding(ui.dp(24), ui.dp(16), ui.dp(24), ui.dp(8)); textSize = 15f }
        var cancelled = false
        val progress = AlertDialog.Builder(activity).setTitle("Agregando $name").setView(status).setCancelable(false)
            .setNegativeButton("Cancelar") { _, _ -> cancelled = true }.show()
        executor.submit {
            val result = runCatching {
                TowerSetup(activity, server, production, token).run(device, deviceId, code, ssid, password, name,
                    { text -> main.post { status.text = text } }, { cancelled })
            }
            main.post {
                if (activity.isDestroyed || activity.isFinishing) return@post
                progress.dismiss()
                result.onSuccess { tower ->
                    ui.help("¡Torre agregada!", "${tower.name} ya está en tu cuenta. Las lecturas aparecen en Inicio en cuanto la torre mande la primera.")
                    added(tower)
                }.onFailure { error ->
                    if (cancelled) return@onFailure
                    val message = when (error) {
                        is WrongTowerCodeException -> "El código de la torre no es correcto. Revisa la etiqueta (o el comando serie WIFI CODE)."
                        is java.io.IOException -> error.message ?: "Se perdió la conexión."
                        else -> error.message ?: "Algo salió mal."
                    }
                    AlertDialog.Builder(activity).setTitle("No se pudo agregar la torre").setMessage(message)
                        .setPositiveButton("Reintentar") { _, _ -> askDetails(device, deviceId, code, ssid, name) }
                        .setNegativeButton("Cerrar", null).show()
                }
            }
        }
    }
}
