package com.hydromate.mobile.provisioning

import java.io.ByteArrayOutputStream

/** The few protobuf messages of ESP provisioning, written and read by hand (no dependency). */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(field: Int, value: Long) = apply { tag(field, 0); raw(value) }

    fun bytes(field: Int, value: ByteArray) = apply { tag(field, 2); raw(value.size.toLong()); out.write(value) }

    fun message(field: Int, body: ProtoWriter) = bytes(field, body.toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wire: Int) = raw(((field shl 3) or wire).toLong())

    private fun raw(value: Long) {
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) { out.write(v.toInt()); return }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }
}

/** Fields of one message: varints as Long, length-delimited as ByteArray. */
class ProtoMessage(bytes: ByteArray) {
    private val fields = mutableMapOf<Int, MutableList<Any>>()

    init {
        var i = 0
        fun read(): Long {
            var shift = 0; var result = 0L
            while (true) {
                require(i < bytes.size) { "Mensaje Bluetooth incompleto." }
                val b = bytes[i++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
                require(shift < 64) { "Mensaje Bluetooth inválido." }
            }
        }
        while (i < bytes.size) {
            val key = read()
            val field = (key ushr 3).toInt(); val wire = (key and 7).toInt()
            val value: Any = when (wire) {
                0 -> read()
                2 -> {
                    val length = read().toInt()
                    require(length >= 0 && i + length <= bytes.size) { "Mensaje Bluetooth inválido." }
                    bytes.copyOfRange(i, i + length).also { i += length }
                }
                5 -> { require(i + 4 <= bytes.size); i += 4; 0L }
                1 -> { require(i + 8 <= bytes.size); i += 8; 0L }
                else -> throw IllegalArgumentException("Mensaje Bluetooth inválido.")
            }
            fields.getOrPut(field) { mutableListOf() }.add(value)
        }
    }

    fun long(field: Int, default: Long = 0): Long = fields[field]?.lastOrNull() as? Long ?: default

    fun bytes(field: Int): ByteArray? = fields[field]?.lastOrNull() as? ByteArray

    fun message(field: Int): ProtoMessage? = bytes(field)?.let(::ProtoMessage)

    /** Every occurrence of a repeated message field, in order. */
    fun messages(field: Int): List<ProtoMessage> = fields[field].orEmpty().filterIsInstance<ByteArray>().map(::ProtoMessage)

    fun has(field: Int) = fields.containsKey(field)
}
