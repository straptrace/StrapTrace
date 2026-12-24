package io.github.straptrace.app.core

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

const val SAMPLE_RATE_HZ = 130
const val PERIOD_NS = 1_000_000_000L / SAMPLE_RATE_HZ

/** Samples from one sensor packet. */
class EcgBatch(
    /** The sensor's own clock. */
    val sensorNs: LongArray,
    val microvolts: IntArray,
    /** The phone's monotonic clock when the packet arrived. */
    val receivedAtMs: Long,
    /** First packet of a new stream, so the sensor clock may not continue from the previous one. */
    val streamStart: Boolean = false,
)

enum class ConnectionState(val label: String) {
    NOT_CONNECTED("Not connected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    CONNECTION_LOST("Connection lost"),
}

/** Why there is no connection, with what to try. Signal problems are separate; see [Quality]. */
enum class SensorProblem(val title: String, val steps: List<String>) {
    BLUETOOTH_OFF("Bluetooth is off", listOf("Turn on Bluetooth so your phone can reach the strap.")),
    NOT_FOUND(
        "We couldn't find your strap",
        listOf(
            "Put the strap on. It only switches on against your skin.",
            "Wet the pads on the back of the strap.",
            "Hold your phone close to your chest.",
            "Close other fitness apps. One may be using the strap.",
        ),
    ),
    COULD_NOT_CONNECT(
        "Found your strap, but couldn't connect",
        listOf(
            "Close other fitness apps. One may be using the strap.",
            "Unclip the sensor from the strap, then clip it back on.",
        ),
    ),
    FAILED("Something went wrong", listOf("Turn Bluetooth off and on again.", "Then try once more.")),
}

data class SensorStatus(
    val connection: ConnectionState = ConnectionState.NOT_CONNECTED,
    val deviceName: String? = null,
    val batteryPercent: Int? = null,
    val heartRate: Int? = null,
    /** Null when the sensor does not report skin contact. */
    val skinContact: Boolean? = null,
    val problem: SensorProblem? = null,
)

interface EcgSource {
    val status: StateFlow<SensorStatus>
    val ecg: SharedFlow<EcgBatch>
    fun connect()
    fun disconnect()
}
