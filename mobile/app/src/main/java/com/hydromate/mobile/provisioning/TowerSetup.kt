package com.hydromate.mobile.provisioning

import android.bluetooth.BluetoothDevice
import android.content.Context
import com.hydromate.mobile.AuthApi
import com.hydromate.mobile.Tower

/**
 * D86: adds a tower to the signed-in account in one go (run on a worker thread):
 * 1. Bluetooth: encrypted session with the tower code, Wi-Fi name and password, wait until it connects.
 * 2. The tower announces itself to the server on its own (firmware, POST /api/devices/announce).
 * 3. The app claims it with the same code: this account becomes its owner.
 */
class TowerSetup(private val context: Context, private val server: String, private val production: Boolean, private val token: String) {
    class Failure(message: String) : java.io.IOException(message)

    fun run(device: BluetoothDevice, deviceId: String, code: String, ssid: String, password: String, name: String,
            progress: (String) -> Unit, cancelled: () -> Boolean): Tower {
        progress("Conectando por Bluetooth con $deviceId…")
        BleLink.connect(context, device).use { link ->
            progress("Comprobando el código de la torre…")
            val session = Sec1Client(code)
            val response0 = link.exchange("prov-session", session.command0())
            val response1 = link.exchange("prov-session", session.command1(response0))
            session.finish(response1)

            progress("Enviando el Wi-Fi «$ssid»…")
            WifiConfig.checkAck(session.decrypt(link.exchange("prov-config", session.encrypt(WifiConfig.setConfig(ssid, password)))), 3, 13)
            WifiConfig.checkAck(session.decrypt(link.exchange("prov-config", session.encrypt(WifiConfig.applyConfig()))), 5, 15)

            progress("La torre se está conectando al Wi-Fi…")
            val deadline = System.currentTimeMillis() + 45_000
            while (true) {
                if (cancelled()) throw Failure("Cancelado.")
                val status = try {
                    WifiConfig.parseStatus(session.decrypt(link.exchange("prov-config", session.encrypt(WifiConfig.getStatus()))))
                } catch (error: java.io.IOException) {
                    // The firmware frees Bluetooth right after a successful connection (it keeps
                    // it open after a failure). The claim below confirms the tower reached the server.
                    break
                }
                when (status.state) {
                    WifiConfig.State.CONNECTED -> break
                    WifiConfig.State.FAILED -> throw Failure(WifiConfig.explain(status.failReason))
                    else -> if (System.currentTimeMillis() > deadline) throw Failure("La torre no logró conectarse al Wi-Fi a tiempo.")
                }
                Thread.sleep(1500)
            }
        }

        progress("La torre se está registrando en el servidor…")
        val deadline = System.currentTimeMillis() + 120_000
        while (true) {
            if (cancelled()) throw Failure("Cancelado.")
            when (val claim = AuthApi.claim(server, token, deviceId, code, name, production)) {
                is AuthApi.Claim.Done -> return claim.tower
                AuthApi.Claim.BadCode -> throw Failure("El servidor no aceptó el código de la torre.")
                AuthApi.Claim.NotAnnounced -> if (System.currentTimeMillis() > deadline)
                    throw Failure("La torre tiene Wi-Fi pero no llegó al servidor. Revisa que esa red tenga Internet y vuelve a intentarlo desde «Agregar torre».")
            }
            Thread.sleep(4000)
        }
    }
}
