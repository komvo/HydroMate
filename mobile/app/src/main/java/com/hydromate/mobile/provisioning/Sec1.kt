package com.hydromate.mobile.provisioning

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class WrongTowerCodeException : TowerTalkException("El código de la torre no es correcto. Revisa la etiqueta de la torre.")

/**
 * Security 1 of ESP provisioning (the one the firmware opens with WiFiProv, D61):
 * X25519 key exchange, key XOR SHA-256(code), AES-256-CTR with the device random as IV.
 * One CTR stream covers the whole session, in the same order on both sides.
 */
class Sec1Client(code: String, privateKey: ByteArray = X25519.newPrivateKey()) {
    private val privateKey = privateKey.copyOf()
    val publicKey: ByteArray = X25519.publicKey(this.privateKey)
    private val codeHash = MessageDigest.getInstance("SHA-256").digest(code.toByteArray(Charsets.UTF_8))
    private var cipher: Cipher? = null
    private var devicePublicKey: ByteArray? = null

    /** SessionData{sec_ver=1, sec1{msg=Session_Command0, sc0{client_pubkey}}} */
    fun command0(): ByteArray = session(ProtoWriter().varint(1, 0).message(20, ProtoWriter().bytes(1, publicKey)))

    /** Reads SessionResp0 and answers SessionCmd1 with the encrypted device key. */
    fun command1(response0: ByteArray): ByteArray {
        val payload = sec1(response0, expectedType = 1)
        val resp = payload.message(21) ?: throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        if (resp.long(1) != 0L) throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        val devicePub = resp.bytes(2)?.takeIf { it.size == 32 } ?: throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        val random = resp.bytes(3)?.takeIf { it.size == 16 } ?: throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        val key = X25519.scalarMult(privateKey, devicePub)
        for (i in key.indices) key[i] = (key[i].toInt() xor codeHash[i].toInt()).toByte()
        cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(random))
        }
        devicePublicKey = devicePub
        val verify = crypt(devicePub)
        return session(ProtoWriter().varint(1, 2).message(22, ProtoWriter().bytes(2, verify)))
    }

    /** SessionResp1 must hold our public key encrypted with the same key: otherwise the code is wrong. */
    fun finish(response1: ByteArray) {
        val payload = try { sec1(response1, expectedType = 3) } catch (error: Exception) { throw WrongTowerCodeException() }
        val resp = payload.message(23) ?: throw WrongTowerCodeException()
        if (resp.long(1) != 0L) throw WrongTowerCodeException()
        val proof = resp.bytes(3) ?: throw WrongTowerCodeException()
        if (!MessageDigest.isEqual(crypt(proof), publicKey)) throw WrongTowerCodeException()
    }

    fun encrypt(plain: ByteArray): ByteArray = crypt(plain)
    fun decrypt(secret: ByteArray): ByteArray = crypt(secret)

    private fun crypt(data: ByteArray): ByteArray =
        (cipher ?: throw IllegalStateException("Sesión sin establecer.")).update(data) ?: ByteArray(0)

    private fun session(sec1: ProtoWriter) = ProtoWriter().varint(2, 1).message(11, sec1).toByteArray()

    private fun sec1(bytes: ByteArray, expectedType: Long): ProtoMessage {
        val data = ProtoMessage(bytes)
        if (data.long(2) != 1L) throw TowerTalkException("Ese aparato no es una torre HydroMate.")
        val payload = data.message(11) ?: throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        if (payload.long(1) != expectedType) throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        return payload
    }
}

/** Messages of the "prov-config" endpoint (network_config.proto of network_provisioning). */
object WifiConfig {
    enum class State { CONNECTED, CONNECTING, DISCONNECTED, FAILED }
    data class Status(val state: State, val failReason: Int?)

    fun setConfig(ssid: String, password: String): ByteArray = ProtoWriter().varint(1, 2)
        .message(12, ProtoWriter().bytes(1, ssid.toByteArray(Charsets.UTF_8)).bytes(2, password.toByteArray(Charsets.UTF_8)))
        .toByteArray()

    fun applyConfig(): ByteArray = ProtoWriter().varint(1, 4).message(14, ProtoWriter()).toByteArray()

    fun getStatus(): ByteArray = ProtoWriter().varint(1, 0).message(10, ProtoWriter()).toByteArray()

    /** RespSetWifiConfig (13) / RespApplyWifiConfig (15): status 0 = Success. */
    fun checkAck(bytes: ByteArray, expectedType: Long, field: Int) {
        val message = ProtoMessage(bytes)
        if (message.long(1) != expectedType) throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        val status = message.message(field)?.long(1) ?: 0L
        if (status != 0L) throw TowerTalkException("La torre no aceptó esa red. Elige la red otra vez y revisa la contraseña.")
    }

    fun parseStatus(bytes: ByteArray): Status {
        val message = ProtoMessage(bytes)
        if (message.long(1) != 1L) throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        val resp = message.message(11) ?: throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        val state = State.entries.getOrElse(resp.long(2).toInt()) { State.DISCONNECTED }
        return Status(state, if (resp.has(10)) resp.long(10).toInt() else null)
    }

    /** WifiConnectFailedReason: 0 = AuthError, 1 = NetworkNotFound. */
    fun explain(reason: Int?): String = when (reason) {
        0 -> "La contraseña del Wi-Fi no es correcta."
        1 -> "La torre no encontró esa red. Debe ser de 2.4 GHz y estar cerca."
        else -> "La torre no pudo conectarse a esa red."
    }
}

/** A network the tower itself can hear (the ESP32 radio only does 2.4 GHz, so 5 GHz never shows up). */
data class WifiNetwork(val ssid: String, val rssi: Int, val auth: Int, val channel: Int) {
    val open get() = auth == 0
    /** 0..4 bars for the list. */
    val bars get() = when { rssi >= -55 -> 4; rssi >= -65 -> 3; rssi >= -75 -> 2; rssi >= -85 -> 1; else -> 0 }
}

/** Messages of the "prov-scan" endpoint (wifi_scan.proto of wifi_provisioning). */
object WifiScan {
    /** CmdScanStart: blocking, active scan, 4 channels per group with 120 ms gaps so Bluetooth keeps breathing. */
    fun start(): ByteArray = ProtoWriter().varint(1, 0)
        .message(10, ProtoWriter().varint(1, 1).varint(2, 0).varint(3, 4).varint(4, 120)).toByteArray()

    fun status(): ByteArray = ProtoWriter().varint(1, 2).message(12, ProtoWriter()).toByteArray()

    fun results(start: Int, count: Int): ByteArray = ProtoWriter().varint(1, 4)
        .message(14, ProtoWriter().varint(1, start.toLong()).varint(2, count.toLong())).toByteArray()

    private fun check(bytes: ByteArray, expectedType: Long): ProtoMessage {
        val message = ProtoMessage(bytes)
        if (message.long(1) != expectedType) throw TowerTalkException("La torre contestó algo inesperado. Apaga y enciende la torre, y vuelve a intentarlo.")
        if (message.long(2) != 0L) throw TowerTalkException("La torre no pudo buscar redes. Toca «Buscar de nuevo».")
        return message
    }

    fun checkStarted(bytes: ByteArray) { check(bytes, 1) }

    /** RespScanStatus: (finished, result count). */
    fun parseStatus(bytes: ByteArray): Pair<Boolean, Int> {
        val resp = check(bytes, 3).message(13) ?: return false to 0
        return (resp.long(1) != 0L) to resp.long(2).toInt()
    }

    fun parseResults(bytes: ByteArray): List<WifiNetwork> =
        (check(bytes, 5).message(15)?.messages(1) ?: emptyList()).map {
            WifiNetwork(it.bytes(1)?.toString(Charsets.UTF_8)?.trimEnd('\u0000') ?: "", it.long(3).toInt(), it.long(5).toInt(), it.long(2).toInt())
        }

    /** One entry per name, strongest signal first; hidden networks (no name) are left out. */
    fun tidy(all: List<WifiNetwork>): List<WifiNetwork> = all.filter { it.ssid.isNotBlank() }
        .groupBy { it.ssid }.map { (_, same) -> same.maxBy { it.rssi } }.sortedByDescending { it.rssi }
}
