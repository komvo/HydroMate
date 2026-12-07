package com.hydromate.mobile

import com.hydromate.mobile.provisioning.*
import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

class ProvisioningCryptoTest {

    @Test fun x25519MatchesRfc7748Vectors() {
        assertEquals("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552",
            X25519.scalarMult(hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"),
                hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")).hex())
        val alice = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val bob = hex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        assertEquals("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a", X25519.publicKey(alice).hex())
        assertEquals("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f", X25519.publicKey(bob).hex())
        assertEquals("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742",
            X25519.scalarMult(alice, X25519.publicKey(bob)).hex())
    }

    @Test fun protoRoundTripsVarintsBytesAndNestedMessages() {
        val bytes = ProtoWriter().varint(1, 300).bytes(2, "hola".toByteArray()).message(11, ProtoWriter().varint(1, 0)).toByteArray()
        val message = ProtoMessage(bytes)
        assertEquals(300L, message.long(1))
        assertEquals("hola", String(message.bytes(2)!!))
        assertTrue(message.message(11)!!.has(1))
    }

    /** The tower side of security 1, as esp-idf protocomm does it, to check the whole handshake. */
    private class FakeTower(code: String) {
        val private = hex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        val public = X25519.publicKey(private)
        val random = ByteArray(16) { it.toByte() }
        val codeHash: ByteArray = MessageDigest.getInstance("SHA-256").digest(code.toByteArray())
        lateinit var cipher: Cipher
        lateinit var clientPub: ByteArray

        fun answer0(cmd0: ByteArray): ByteArray {
            clientPub = ProtoMessage(cmd0).message(11)!!.message(20)!!.bytes(1)!!
            val key = X25519.scalarMult(private, clientPub)
            for (i in key.indices) key[i] = (key[i].toInt() xor codeHash[i].toInt()).toByte()
            cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(random)) }
            val resp = ProtoWriter().varint(1, 0).bytes(2, public).bytes(3, random)
            return ProtoWriter().varint(2, 1).message(11, ProtoWriter().varint(1, 1).message(21, resp)).toByteArray()
        }

        fun answer1(cmd1: ByteArray): ByteArray {
            val verify = ProtoMessage(cmd1).message(11)!!.message(22)!!.bytes(2)!!
            val ok = cipher.update(verify).contentEquals(public)
            val resp = if (ok) ProtoWriter().varint(1, 0).bytes(3, cipher.update(clientPub)) else ProtoWriter().varint(1, 6)
            return ProtoWriter().varint(2, 1).message(11, ProtoWriter().varint(1, 3).message(23, resp)).toByteArray()
        }
    }

    @Test fun sec1HandshakeAndEncryptedWifiConfigWithTheRightCode() {
        val tower = FakeTower("ABCD2345")
        val client = Sec1Client("ABCD2345")
        client.finish(tower.answer1(client.command1(tower.answer0(client.command0()))))
        val request = client.encrypt(WifiConfig.setConfig("MiCasa", "clave-wifi"))
        val config = ProtoMessage(tower.cipher.update(request)).message(12)!!
        assertEquals("MiCasa", String(config.bytes(1)!!))
        assertEquals("clave-wifi", String(config.bytes(2)!!))
        val status = ProtoWriter().varint(1, 1).message(11, ProtoWriter().varint(1, 0).varint(2, 0)).toByteArray()
        assertEquals(WifiConfig.State.CONNECTED, WifiConfig.parseStatus(client.decrypt(tower.cipher.update(status))).state)
    }

    @Test(expected = WrongTowerCodeException::class)
    fun sec1WithAWrongCodeFails() {
        val tower = FakeTower("ABCD2345")
        val client = Sec1Client("OTRO-CODIGO")
        client.finish(tower.answer1(client.command1(tower.answer0(client.command0()))))
    }

    @Test fun wifiStatusExplainsFailures() {
        val failed = ProtoWriter().varint(1, 1).message(11, ProtoWriter().varint(1, 0).varint(2, 3).varint(10, 0)).toByteArray()
        val status = WifiConfig.parseStatus(failed)
        assertEquals(WifiConfig.State.FAILED, status.state)
        assertEquals("La contraseña del Wi-Fi no es correcta.", WifiConfig.explain(status.failReason))
    }

    private fun entry(ssid: String, rssi: Int, auth: Int, channel: Int) = ProtoWriter()
        .bytes(1, ssid.toByteArray()).varint(2, channel.toLong()).varint(3, rssi.toLong()).bytes(4, ByteArray(6)).varint(5, auth.toLong())

    @Test fun wifiScanRequestsAndResultsFollowWifiScanProto() {
        // CmdScanStart: msg=0, cmd_scan_start(10){blocking=1, passive=0, group_channels=4, period_ms=120}
        assertEquals("0800520808011000180420" + "78", WifiScan.start().hex())
        assertEquals("08026200", WifiScan.status().hex())
        val status = ProtoWriter().varint(1, 3).varint(2, 0).message(13, ProtoWriter().varint(1, 1).varint(2, 3)).toByteArray()
        assertEquals(true to 3, WifiScan.parseStatus(status))
        // Negative RSSI travels as a 10-byte varint (int32 in proto3).
        val results = ProtoWriter().varint(1, 5).varint(2, 0).message(15, ProtoWriter()
            .message(1, entry("Casa", -71, 3, 6)).message(1, entry("Casa", -48, 3, 11))
            .message(1, entry("", -40, 3, 1)).message(1, entry("Cafe", -60, 0, 1))).toByteArray()
        val tidy = WifiScan.tidy(WifiScan.parseResults(results))
        assertEquals(listOf("Casa", "Cafe"), tidy.map { it.ssid })
        assertEquals(-48, tidy[0].rssi)
        assertEquals(4, tidy[0].bars)
        assertTrue(tidy[1].open)
        assertFalse(tidy[0].open)
    }
}
