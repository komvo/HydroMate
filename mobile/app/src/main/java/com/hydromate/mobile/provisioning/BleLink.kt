package com.hydromate.mobile.provisioning

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Blocking GATT link to a tower in Bluetooth sign-up (ESP provisioning, BLE scheme).
 * Every endpoint is a characteristic named by its 0x2901 descriptor ("prov-session",
 * "prov-config"...): a request is a write and its answer a read of the same characteristic.
 * All calls block: use them from a worker thread, never from the UI thread.
 */
/** A problem talking with the tower over Bluetooth; its message is written for the person. */
open class TowerTalkException(message: String) : java.io.IOException(message)

@SuppressLint("MissingPermission") // the caller asks BLUETOOTH_CONNECT/SCAN before using this class
class BleLink private constructor(private val gatt: BluetoothGatt, private val events: LinkedBlockingQueue<Event>) : AutoCloseable {
    private sealed class Event {
        data class State(val connected: Boolean, val status: Int) : Event()
        data class Done(val status: Int, val value: ByteArray? = null) : Event()
        data class Mtu(val mtu: Int, val status: Int) : Event()
    }

    private val endpoints = mutableMapOf<String, BluetoothGattCharacteristic>()

    companion object {
        private val USER_DESCRIPTION: UUID = UUID.fromString("00002901-0000-1000-8000-00805f9b34fb")
        private const val TIMEOUT_S = 15L

        fun connect(context: Context, device: BluetoothDevice): BleLink {
            val events = LinkedBlockingQueue<Event>()
            val callback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    events.put(Event.State(newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS, status))
                }
                override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) { events.put(Event.Mtu(mtu, status)) }
                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) { events.put(Event.Done(status)) }
                override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                    events.put(Event.Done(status))
                }
                override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                    events.put(Event.Done(status, value))
                }
                @Deprecated("Android 12 and older")
                override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                    @Suppress("DEPRECATION") events.put(Event.Done(status, characteristic.value))
                }
                override fun onDescriptorRead(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int, value: ByteArray) {
                    events.put(Event.Done(status, value))
                }
                @Deprecated("Android 12 and older")
                override fun onDescriptorRead(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                    @Suppress("DEPRECATION") events.put(Event.Done(status, descriptor.value))
                }
            }
            val gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                ?: throw TowerTalkException("No se pudo usar el Bluetooth del teléfono. Apágalo y enciéndelo, y vuelve a intentarlo.")
            val link = BleLink(gatt, events)
            try {
                val state = events.poll(20, TimeUnit.SECONDS) as? Event.State
                if (state?.connected != true) throw TowerTalkException("La torre no contestó. Acerca el teléfono a la torre y revisa que siga encendida.")
                // Bigger packets are only an optimization: some phones never answer the MTU request
                // (the first test waited 15 s for it and gave up). Wait briefly, then go on; Android
                // splits long writes and reads on its own at the default size.
                Thread.sleep(600)  // let the connection-parameter update settle first
                if (gatt.requestMtu(256)) link.awaitMtu()
                if (!gatt.discoverServices()) throw TowerTalkException("La torre no contestó bien. Apaga y enciende la torre, y vuelve a intentarlo.")
                link.await(expectSuccess = true)
                link.mapEndpoints()
                return link
            } catch (error: Exception) {
                link.close(); throw error
            }
        }
    }

    private fun awaitMtu() {
        val until = System.currentTimeMillis() + 3000
        while (true) {
            val left = until - System.currentTimeMillis()
            if (left <= 0) return
            when (val event = events.poll(left, TimeUnit.MILLISECONDS)) {
                null, is Event.Mtu -> return
                is Event.State -> if (!event.connected) throw TowerTalkException("Se cortó la conexión con la torre. Acerca el teléfono y vuelve a intentarlo.")
                is Event.Done -> Unit
            }
        }
    }

    private fun await(expectSuccess: Boolean = false): Event.Done {
        while (true) {
            when (val event = events.poll(TIMEOUT_S, TimeUnit.SECONDS)) {
                null -> throw TowerTalkException("La torre dejó de contestar. Acerca el teléfono y vuelve a intentarlo.")
                is Event.Mtu -> Unit  // a late MTU answer is not the reply being waited for
                is Event.State -> if (!event.connected) throw TowerTalkException("Se cortó la conexión con la torre. Acerca el teléfono y vuelve a intentarlo.")
                is Event.Done -> {
                    if (expectSuccess && event.status != BluetoothGatt.GATT_SUCCESS)
                        throw TowerTalkException("La torre no aceptó la conexión. Apaga y enciende la torre, y vuelve a intentarlo.")
                    return event
                }
            }
        }
    }

    private fun mapEndpoints() {
        for (service in gatt.services) for (characteristic in service.characteristics) {
            val descriptor = characteristic.getDescriptor(USER_DESCRIPTION) ?: continue
            if (!gatt.readDescriptor(descriptor)) continue
            val name = await().value?.toString(Charsets.UTF_8)?.trim('\u0000', ' ') ?: continue
            endpoints[name] = characteristic
        }
        if ("prov-session" !in endpoints || "prov-config" !in endpoints)
            throw TowerTalkException("Ese aparato no es una torre HydroMate lista para agregarse.")
    }

    /** Writes [request] to the endpoint and reads its answer. */
    @Suppress("DEPRECATION")
    fun exchange(endpoint: String, request: ByteArray): ByteArray {
        val characteristic = endpoints[endpoint] ?: throw TowerTalkException("Ese aparato no es una torre HydroMate lista para agregarse.")
        val started = if (Build.VERSION.SDK_INT >= 33)
            gatt.writeCharacteristic(characteristic, request, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        else {
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            characteristic.value = request
            gatt.writeCharacteristic(characteristic)
        }
        if (!started) throw TowerTalkException("La torre dejó de contestar. Acerca el teléfono y vuelve a intentarlo.")
        await(expectSuccess = true)
        if (!gatt.readCharacteristic(characteristic)) throw TowerTalkException("La torre dejó de contestar. Acerca el teléfono y vuelve a intentarlo.")
        return await(expectSuccess = true).value ?: ByteArray(0)
    }

    /** Disconnects and waits (briefly) for the link to drop before freeing it: a clean goodbye for the tower. */
    override fun close() {
        if (closed) return
        closed = true
        runCatching { gatt.disconnect() }
        val until = System.currentTimeMillis() + 2000
        while (true) {
            val left = until - System.currentTimeMillis()
            if (left <= 0) break
            val event = events.poll(left, TimeUnit.MILLISECONDS) ?: break
            if (event is Event.State && !event.connected) break
        }
        runCatching { gatt.close() }
    }

    @Volatile private var closed = false
    val isOpen get() = !closed
}
