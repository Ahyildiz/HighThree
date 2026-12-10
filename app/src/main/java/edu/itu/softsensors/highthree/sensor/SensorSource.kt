package edu.itu.softsensors.highthree.sensor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** One reading from a wearable (e.g. the textile glove's five flex channels). */
data class SensorReading(val timestampMs: Long, val channels: Map<String, Float>)

/**
 * A future glove / BLE source. Camera joint angles will be paired with these readings to auto-calibrate
 * the glove (camera angle = ground truth, sensor value = input). No BLE code yet.
 */
interface SensorSource {
    val name: String
    val connected: Boolean
    val readings: Flow<SensorReading>
}

/** Default: no wearable attached. */
object NoSensor : SensorSource {
    override val name = "No sensor"
    override val connected = false
    override val readings: Flow<SensorReading> = emptyFlow()
}
