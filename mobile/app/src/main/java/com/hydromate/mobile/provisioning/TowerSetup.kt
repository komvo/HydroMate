package com.hydromate.mobile.provisioning

import android.bluetooth.BluetoothDevice
import android.content.Context
import com.hydromate.mobile.AuthApi
import com.hydromate.mobile.Tower

/**
 * D86: adds a tower to the signed-in account. Every call blocks: run them on a worker thread.
 * 1. [open]: Bluetooth, encrypted session with the tower code, and the tower lists the Wi-Fi it hears
 *    (its radio is 2.4 GHz only, so a 5 GHz network can't be picked by mistake).
 * 2. [finish]: Wi-Fi name and password, wait until it connects; the tower then announces itself to the
 *    server on its own (firmware, POST /api/devices/announce) and the app claims it with the same code.
 * The Bluetooth link stays open between both steps while the person picks the network.
 */
class TowerSetup(private val context: Context, private val server: String, private val production: Boolean, private val token: String) {
    /** A problem the person can act on; its message is written for them. */
    class Failure(message: String) : java.io.IOException(message)

    private var device: BluetoothDevice? = null
    private var code = ""
    private var link: BleLink? = null
    private var session: Sec1Client? = null

    /** Connects, checks the code and returns the networks the tower can hear. */
    fun open(device: BluetoothDevice, deviceId: String, code: String, progress: (String) -> Unit): List<WifiNetwork> {
        close()
        this.device = device; this.code = code
        progress("Conectando con la torre…")
        val link = BleLink.connect(context, device).also { this.link = it }
        try {
            progress("Comprobando el código de la torre…")
            val session = Sec1Client(code)
            val response0 = link.exchange("prov-session", session.command0())
            val response1 = link.exchange("prov-session", session.command1(response0))
            session.finish(response1)
            this.session = session
            progress("La torre está buscando redes Wi-Fi…")
            return scan()
        } catch (error: Exception) {
            close(); throw error
        }
    }

    /** Asks the tower for a fresh list (same open link). */
    fun scan(): List<WifiNetwork> {
        val (link, session) = ready()
        fun ask(request: ByteArray) = session.decrypt(link.exchange("prov-scan", session.encrypt(request)))
        WifiScan.checkStarted(ask(WifiScan.start()))
        var count = 0
        val until = System.currentTimeMillis() + 15_000
        while (true) {
            val (finished, results) = WifiScan.parseStatus(ask(WifiScan.status()))
            if (finished) { count = results; break }
            if (System.currentTimeMillis() > until) break
            Thread.sleep(500)
        }
        val all = mutableListOf<WifiNetwork>()
        var start = 0
        while (start < count) {
            val page = minOf(4, count - start)  // small pages keep each answer inside one Bluetooth read
            all += WifiScan.parseResults(ask(WifiScan.results(start, page)))
            start += page
        }
        return WifiScan.tidy(all)
    }

    fun finish(deviceId: String, ssid: String, password: String, name: String,
               progress: (String) -> Unit, cancelled: () -> Boolean): Tower {
        if (link?.isOpen != true) {
            // The link dropped while the person was typing: open it again with the same code.
            val device = device ?: throw Failure("Vuelve a elegir la torre.")
            open(device, deviceId, code, progress)
        }
        val (link, session) = ready()
        try {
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
        } catch (error: Failure) {
            throw error  // the link stays open: the person can pick another network or fix the password
        } catch (error: Exception) {
            close(); throw error
        }
        close()

        progress("La torre ya tiene Wi-Fi. Agregándola a tu cuenta…")
        val deadline = System.currentTimeMillis() + 120_000
        var serverUnreachable = false
        while (true) {
            if (cancelled()) throw Failure("Cancelado.")
            val claim = try {
                AuthApi.claim(server, token, deviceId, code, name, production).also { serverUnreachable = false }
            } catch (error: java.io.IOException) {
                if (error is com.hydromate.mobile.LoginException) throw Failure(error.message ?: "No se pudo agregar la torre.")
                serverUnreachable = true; null  // no answer from the server: keep trying until the deadline
            } catch (error: com.hydromate.mobile.TelemetryHttpException) {
                serverUnreachable = true; null
            }
            when (claim) {
                is AuthApi.Claim.Done -> return claim.tower
                AuthApi.Claim.BadCode -> throw Failure("El código de la torre no es correcto. Revisa la etiqueta de la torre.")
                AuthApi.Claim.NotAnnounced, null -> if (System.currentTimeMillis() > deadline) throw Failure(
                    if (serverUnreachable) "La torre ya tiene Wi-Fi, pero no pudimos comunicarnos con el servidor de HydroMate. " +
                        "Puede estar en mantenimiento: inténtalo más tarde desde «Agregar torre». No hace falta repetir el Wi-Fi."
                    else "La torre se conectó al Wi-Fi, pero no logra llegar a internet. Revisa que esa red tenga internet " +
                        "y vuelve a intentarlo desde «Agregar torre».")
            }
            Thread.sleep(4000)
        }
    }

    private fun ready(): Pair<BleLink, Sec1Client> {
        val link = link?.takeIf { it.isOpen } ?: throw Failure("Se cortó el Bluetooth con la torre.")
        val session = session ?: throw Failure("Se cortó el Bluetooth con la torre.")
        return link to session
    }

    fun close() {
        link?.close()
        link = null; session = null
    }
}
