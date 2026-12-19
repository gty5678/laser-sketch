package com.example.boschlaser

import com.example.boschlaser.shared.bosch.BoschProtocol as CoreProtocol
import com.example.boschlaser.shared.bosch.MeasurementOperation
import com.example.boschlaser.shared.bosch.MtFrameAssembler as CoreFrameAssembler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Measurement(
    val timestamp: Long,
    val meters: Float,
    val operation: String? = null,
    val accumulatedMeters: Float? = null,
    val raw: ByteArray,
    val id: String = "legacy-$timestamp",
) {
    val millimeters: Float get() = meters * 1000f
    val timeText: String
        get() = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(timestamp))
}

object BoschProtocol {
    const val SERVICE_UUID = CoreProtocol.SERVICE_UUID
    const val CHARACTERISTIC_UUID = CoreProtocol.CHARACTERISTIC_UUID

    val enableMeasurements = longRequest(85, byteArrayOf(1, 0))
    val greenMeasureKey = longRequest(86, byteArrayOf(0))
    val continuousPoll = longRequest(64, byteArrayOf(1))
    val continuousStop = longRequest(64, byteArrayOf(2))

    fun crc8(data: ByteArray, endExclusive: Int = data.size): Int = CoreProtocol.crc8(data, endExclusive)

    fun longRequest(command: Int, data: ByteArray = byteArrayOf()): ByteArray = CoreProtocol.longRequest(command, data)

    fun isCommand17(frame: ByteArray): Boolean = CoreProtocol.isCommand17(frame)

    fun parseLaserState(frame: ByteArray): Boolean? = CoreProtocol.parseLaserState(frame)

    fun parseMeasurement(frame: ByteArray): Measurement? {
        val parsed = CoreProtocol.parseMeasurement(frame) ?: return null
        return Measurement(
            System.currentTimeMillis(), (parsed.millimeters / 1000.0).toFloat(),
            when (parsed.operation) {
                MeasurementOperation.ADD -> "距离加法"
                MeasurementOperation.SUBTRACT -> "距离减法"
                null -> null
            },
            parsed.accumulatedMillimeters?.let { (it / 1000.0).toFloat() }, frame,
        )
    }

    fun parseContinuousMillimeters(frame: ByteArray): Float? = CoreProtocol.parseContinuousMillimeters(frame)?.toFloat()
}

class MtFrameAssembler {
    private val delegate = CoreFrameAssembler()
    fun reset() = delegate.reset()
    fun feed(chunk: ByteArray): List<ByteArray> = delegate.feed(chunk, System.nanoTime() / 1_000_000)
}

fun ByteArray.hex(): String = joinToString(" ") { "%02x".format(it.toInt() and 0xFF) }
