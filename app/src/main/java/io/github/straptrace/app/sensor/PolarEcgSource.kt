package io.github.straptrace.app.sensor

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.polar.androidcommunications.api.ble.model.DisInfo
import com.polar.sdk.api.PolarBleApi
import com.polar.sdk.api.PolarBleApiCallback
import com.polar.sdk.api.PolarBleApiDefaultImpl
import com.polar.sdk.api.PolarBleDisconnectInfo
import com.polar.sdk.api.model.EcgSample
import com.polar.sdk.api.model.PolarDeviceInfo
import com.polar.sdk.api.model.PolarHealthThermometerData
import io.github.straptrace.app.core.ConnectionState
import io.github.straptrace.app.core.EcgBatch
import io.github.straptrace.app.core.EcgSource
import io.github.straptrace.app.core.SensorProblem
import io.github.straptrace.app.core.SensorStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The Polar H10 through the Polar BLE SDK. All state is confined to [scope], which must be on the main thread. */
class PolarEcgSource(private val context: Context, private val scope: CoroutineScope) : EcgSource {
    private val _status = MutableStateFlow(SensorStatus())
    override val status = _status.asStateFlow()

    private val _ecg = MutableSharedFlow<EcgBatch>(extraBufferCapacity = 64)
    override val ecg = _ecg.asSharedFlow()

    private var deviceId: String? = null
    private var connectJob: Job? = null
    private var closingJob: Job? = null
    private var ecgJob: Job? = null
    private var heartRateJob: Job? = null

    // Created on first use, after the Bluetooth permissions have been granted.
    private val api: PolarBleApi by lazy {
        PolarBleApiDefaultImpl.defaultImplementation(
            context.applicationContext,
            setOf(
                PolarBleApi.PolarBleSdkFeature.FEATURE_HR,
                PolarBleApi.PolarBleSdkFeature.FEATURE_POLAR_ONLINE_STREAMING,
                PolarBleApi.PolarBleSdkFeature.FEATURE_BATTERY_INFO,
            ),
        ).also {
            it.setApiCallback(callback)
            it.setAutomaticReconnection(true)
        }
    }

    override fun connect() {
        val state = _status.value.connection
        if (state == ConnectionState.CONNECTING || state == ConnectionState.CONNECTED) return
        val bluetooth = context.getSystemService(BluetoothManager::class.java).adapter
        if (bluetooth == null || !bluetooth.isEnabled) {
            _status.value = SensorStatus(problem = SensorProblem.BLUETOOTH_OFF)
            return
        }
        // Stop any pending automatic reconnection before searching again.
        if (deviceId != null) disconnect()
        _status.value = SensorStatus(ConnectionState.CONNECTING)
        connectJob = scope.launch {
            try {
                closingJob?.join()
                val found = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                    api.searchForDevice().first { it.name.startsWith("Polar H10") }
                }
                if (found == null) {
                    fail(SensorProblem.NOT_FOUND)
                    return@launch
                }
                deviceId = found.deviceId
                _status.update { it.copy(deviceName = found.name) }
                api.connectToDevice(found.deviceId)
                delay(CONNECT_TIMEOUT_MS)
                if (_status.value.connection == ConnectionState.CONNECTING) {
                    disconnect()
                    fail(SensorProblem.COULD_NOT_CONNECT)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Connect failed", e)
                fail(SensorProblem.FAILED)
            }
        }
    }

    override fun disconnect() {
        connectJob?.cancel()
        val id = deviceId
        deviceId = null
        _status.value = SensorStatus()
        if (id == null) return
        val ecgStream = ecgJob
        heartRateJob?.cancel()
        closingJob = scope.launch {
            // The H10 stays awake if the link drops while it is still streaming.
            ecgStream?.cancelAndJoin()
            delay(STOP_COMMAND_MS)
            try {
                api.disconnectFromDevice(id)
            } catch (e: Exception) {
                Log.w(TAG, "Disconnect failed", e)
            }
        }
    }

    private fun fail(problem: SensorProblem) {
        _status.value = SensorStatus(problem = problem)
    }

    private fun startEcg(id: String) {
        if (ecgJob?.isActive == true) return
        ecgJob = scope.launch {
            while (true) {
                try {
                    val settings = api.requestStreamSettings(id, PolarBleApi.PolarDeviceDataType.ECG)
                    var streamStart = true
                    api.startEcgStreaming(id, settings.maxSettings()).collect { data ->
                        val samples = data.samples.filterIsInstance<EcgSample>()
                        if (samples.isEmpty()) return@collect
                        _ecg.emit(
                            EcgBatch(
                                sensorNs = LongArray(samples.size) { samples[it].timeStamp },
                                microvolts = IntArray(samples.size) { samples[it].voltage },
                                receivedAtMs = SystemClock.elapsedRealtime(),
                                streamStart = streamStart,
                            )
                        )
                        streamStart = false
                    }
                } catch (e: CancellationException) {
                    // The SDK can also report a stream closed by the sensor this way.
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "ECG stream closed", e)
                } catch (e: Exception) {
                    Log.w(TAG, "ECG stream failed", e)
                }
                delay(RETRY_MS)
            }
        }
    }

    private fun startHeartRate(id: String) {
        if (heartRateJob?.isActive == true) return
        heartRateJob = scope.launch {
            try {
                api.startHrStreaming(id).collect { data ->
                    val sample = data.samples.lastOrNull() ?: return@collect
                    _status.update {
                        it.copy(
                            heartRate = sample.hr.takeIf { bpm -> bpm > 0 },
                            skinContact = if (sample.contactStatusSupported) sample.contactStatus else null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Heart rate stream failed", e)
            }
        }
    }

    private val callback = object : PolarBleApiCallback() {
        // The SDK may call back on any thread.
        private fun onMain(block: () -> Unit) {
            scope.launch { block() }
        }

        private fun ifCurrent(id: String, block: () -> Unit) = onMain { if (id == deviceId) block() }

        override fun blePowerStateChanged(powered: Boolean) = onMain {
            _status.update {
                it.copy(problem = if (powered) null else SensorProblem.BLUETOOTH_OFF)
            }
        }

        override fun deviceConnected(polarDeviceInfo: PolarDeviceInfo) = ifCurrent(polarDeviceInfo.deviceId) {
            _status.update {
                it.copy(connection = ConnectionState.CONNECTED, deviceName = polarDeviceInfo.name, problem = null)
            }
        }

        // While reconnecting, "Connection lost" stays until the link is really back.
        override fun deviceConnecting(polarDeviceInfo: PolarDeviceInfo) = Unit

        override fun deviceDisconnected(polarDeviceInfo: PolarDeviceInfo, info: PolarBleDisconnectInfo) =
            ifCurrent(polarDeviceInfo.deviceId) {
                ecgJob?.cancel()
                heartRateJob?.cancel()
                _status.update {
                    it.copy(connection = ConnectionState.CONNECTION_LOST, heartRate = null, skinContact = null)
                }
            }

        override fun bleSdkFeatureReady(identifier: String, feature: PolarBleApi.PolarBleSdkFeature) =
            ifCurrent(identifier) {
                when (feature) {
                    PolarBleApi.PolarBleSdkFeature.FEATURE_POLAR_ONLINE_STREAMING -> startEcg(identifier)
                    PolarBleApi.PolarBleSdkFeature.FEATURE_HR -> startHeartRate(identifier)
                    else -> Unit
                }
            }

        override fun batteryLevelReceived(identifier: String, level: Int) = ifCurrent(identifier) {
            _status.update { it.copy(batteryPercent = level) }
        }

        // The SDK leaves these two without a default implementation.
        override fun disInformationReceived(identifier: String, disInfo: DisInfo) = Unit

        override fun htsNotificationReceived(identifier: String, data: PolarHealthThermometerData) = Unit
    }

    private companion object {
        const val TAG = "PolarEcgSource"
        const val SEARCH_TIMEOUT_MS = 20_000L
        const val CONNECT_TIMEOUT_MS = 20_000L
        const val STOP_COMMAND_MS = 500L
        const val RETRY_MS = 2_000L
    }
}
