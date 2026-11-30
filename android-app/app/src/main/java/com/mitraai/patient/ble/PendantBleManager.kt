package com.mitraai.patient.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.charset.StandardCharsets
import java.util.UUID

object MitraBleUuids {
    // 128-bit standard base for Mitra Pendant GATT Service (0xFF00 - 0xFF05)
    val SERVICE_UUID: UUID = UUID.fromString("0000ff00-0000-1000-8000-00805f9b34fb")
    val CHAR_BUTTON_SOS_UUID: UUID = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb")
    val CHAR_VOICE_QUERY_UUID: UUID = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb")
    val CHAR_SNAPSHOT_UUID: UUID = UUID.fromString("0000ff03-0000-1000-8000-00805f9b34fb")
    val CHAR_LED_CONTROL_UUID: UUID = UUID.fromString("0000ff04-0000-1000-8000-00805f9b34fb")
    val CHAR_TELEMETRY_UUID: UUID = UUID.fromString("0000ff05-0000-1000-8000-00805f9b34fb")
    val CHAR_AUDIO_OUT_UUID: UUID = UUID.fromString("0000ff06-0000-1000-8000-00805f9b34fb")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

enum class PendantLedState(val codeByte: Byte, val label: String) {
    OFF(0x00, "OFF (Idle)"),
    WHITE_LISTENING(0x01, "WHITE (Listening)"),
    AMBER_CAMERA(0x02, "AMBER (Privacy Camera)"),
    CYAN_THINKING(0x03, "CYAN (On-Device AI)"),
    RED_SOS(0x04, "RED (85 dB SOS)")
}

data class BleDiscoveredDevice(
    val name: String,
    val address: String,
    val rssi: Int
)

data class BleTelemetryPacket(
    val room: String,
    val batteryPercent: Int,
    val accelMagnitudeG: Double,
    val doorLingerMinutes: Int
)

data class BleConnectionState(
    val bluetoothEnabled: Boolean = false,
    val isScanning: Boolean = false,
    val isConnected: Boolean = false,
    val connectedDeviceName: String? = null,
    val connectedAddress: String? = null,
    val ledState: PendantLedState = PendantLedState.OFF,
    val packetsReceived: Int = 0,
    val packetsSent: Int = 0,
    val lastHardwareMicTranscript: String = "",
    val lastSentAudioNote: String = "",
    val discoveredDevices: List<BleDiscoveredDevice> = emptyList(),
    val lastStatusNote: String = "Simulator ready (scan to pair physical ESP32/BLE pendant)"
)

class PendantBleManager(
    private val context: Context,
    private val onButtonTap: () -> Unit,
    private val onHardwareSos: (Double) -> Unit,
    private val onHardwareVoiceText: (String) -> Unit,
    private val onTelemetryPacket: (BleTelemetryPacket) -> Unit
) {
    private val _state = MutableStateFlow(BleConnectionState())
    val state: StateFlow<BleConnectionState> = _state.asStateFlow()

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter
    private val mainHandler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var ledCharacteristic: BluetoothGattCharacteristic? = null
    private var audioOutCharacteristic: BluetoothGattCharacteristic? = null

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = device.name ?: result.scanRecord?.deviceName ?: "BLE Device"
            val item = BleDiscoveredDevice(name = name, address = device.address, rssi = result.rssi)
            _state.update { s ->
                val merged = (s.discoveredDevices.filterNot { it.address == item.address } + item)
                    .sortedByDescending { it.rssi }
                s.copy(discoveredDevices = merged)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _state.update { it.copy(isScanning = false, lastStatusNote = "BLE scan error code: $errorCode") }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                _state.update {
                    it.copy(
                        isConnected = true,
                        connectedDeviceName = gatt.device.name ?: "Mitra Pendant",
                        connectedAddress = gatt.device.address,
                        lastStatusNote = "BLE GATT connected — discovering services..."
                    )
                }
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                ledCharacteristic = null
                _state.update {
                    it.copy(
                        isConnected = false,
                        connectedDeviceName = null,
                        connectedAddress = null,
                        lastStatusNote = "BLE pendant disconnected (status=$status)"
                    )
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val service = gatt.getService(MitraBleUuids.SERVICE_UUID)
            if (service == null) {
                _state.update { it.copy(lastStatusNote = "Connected (standard GATT; Mitra UUID 0xFF00 not found on device)") }
                return
            }
            ledCharacteristic = service.getCharacteristic(MitraBleUuids.CHAR_LED_CONTROL_UUID)
            audioOutCharacteristic = service.getCharacteristic(MitraBleUuids.CHAR_AUDIO_OUT_UUID)
            listOf(
                MitraBleUuids.CHAR_BUTTON_SOS_UUID,
                MitraBleUuids.CHAR_VOICE_QUERY_UUID,
                MitraBleUuids.CHAR_SNAPSHOT_UUID,
                MitraBleUuids.CHAR_TELEMETRY_UUID
            ).forEach { uuid ->
                service.getCharacteristic(uuid)?.let { ch -> enableNotifications(gatt, ch) }
            }
            _state.update { it.copy(lastStatusNote = "Mitra Pendant GATT 0xFF00–0xFF06 bi-directional stream active") }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            handleCharacteristicPayload(characteristic.uuid, characteristic.value ?: ByteArray(0))
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleCharacteristicPayload(characteristic.uuid, value)
        }
    }

    private fun handleCharacteristicPayload(uuid: UUID, bytes: ByteArray) {
        val text = String(bytes, StandardCharsets.UTF_8).trim()
        _state.update { it.copy(packetsReceived = it.packetsReceived + 1) }

        when (uuid) {
            MitraBleUuids.CHAR_BUTTON_SOS_UUID -> {
                when (parseButtonEvent(bytes)) {
                    "SOS_HOLD" -> onHardwareSos(0.0)
                    "TAP_QUERY" -> onButtonTap()
                }
            }
            MitraBleUuids.CHAR_VOICE_QUERY_UUID -> {
                if (text.isNotEmpty()) {
                    _state.update { it.copy(lastHardwareMicTranscript = text) }
                    onHardwareVoiceText(text)
                }
            }
            MitraBleUuids.CHAR_TELEMETRY_UUID -> {
                parseTelemetryPacket(text)?.let { pkt ->
                    if (pkt.accelMagnitudeG >= 3.5) {
                        onHardwareSos(pkt.accelMagnitudeG)
                    } else {
                        onTelemetryPacket(pkt)
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableNotifications(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic) {
        gatt.setCharacteristicNotification(ch, true)
        val desc = ch.getDescriptor(MitraBleUuids.CCCD_UUID) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            @Suppress("DEPRECATION")
            desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(desc)
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _state.update {
                it.copy(
                    bluetoothEnabled = false,
                    isScanning = false,
                    lastStatusNote = "Bluetooth is off or unavailable on this emulator; Simulator remains active."
                )
            }
            return
        }
        val scanner = btAdapter.bluetoothLeScanner ?: return
        _state.update { it.copy(bluetoothEnabled = true, isScanning = true, discoveredDevices = emptyList(), lastStatusNote = "Scanning nearby BLE pendants...") }
        try {
            scanner.startScan(scanCallback)
            mainHandler.postDelayed({ stopScan() }, 10_000L)
        } catch (e: SecurityException) {
            _state.update { it.copy(isScanning = false, lastStatusNote = "Grant Bluetooth Scan permission to discover hardware.") }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        _state.update { it.copy(isScanning = false) }
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(address: String) {
        stopScan()
        val device = adapter?.getRemoteDevice(address) ?: return
        _state.update { it.copy(lastStatusNote = "Connecting GATT to $address...") }
        try {
            gatt?.close()
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            _state.update { it.copy(lastStatusNote = "Bluetooth Connect permission required.") }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendLedCommand(led: PendantLedState) {
        _state.update { it.copy(ledState = led) }
        val g = gatt ?: return
        val ch = ledCharacteristic ?: return
        try {
            val payload = byteArrayOf(led.codeByte)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(ch, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            } else {
                @Suppress("DEPRECATION")
                ch.value = payload
                @Suppress("DEPRECATION")
                g.writeCharacteristic(ch)
            }
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun sendVoiceToHardware(replyText: String) {
        val clipped = replyText.take(180)
        _state.update { it.copy(packetsSent = it.packetsSent + 1, lastSentAudioNote = clipped) }
        val g = gatt ?: return
        val ch = audioOutCharacteristic ?: return
        try {
            val payload = clipped.toByteArray(StandardCharsets.UTF_8)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(ch, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            } else {
                @Suppress("DEPRECATION")
                ch.value = payload
                @Suppress("DEPRECATION")
                g.writeCharacteristic(ch)
            }
        } catch (_: Exception) {
        }
    }

    fun simulateHardwareConnected(deviceName: String = "Mitra Pendant MITRA-HW-884", address: String = "D4:8A:FC:88:40:01") {
        _state.update {
            it.copy(
                isConnected = true,
                connectedDeviceName = deviceName,
                connectedAddress = address,
                lastStatusNote = "Connected ($deviceName) • Bi-directional Mic/Speaker + Camera Ready"
            )
        }
    }

    fun receiveSimulatedHardwareMic(spokenText: String) {
        if (spokenText.isBlank()) return
        _state.update { it.copy(packetsReceived = it.packetsReceived + 1, lastHardwareMicTranscript = spokenText) }
        onHardwareVoiceText(spokenText)
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        ledCharacteristic = null
        audioOutCharacteristic = null
        _state.update { it.copy(isConnected = false, connectedDeviceName = null, connectedAddress = null) }
    }

    companion object {
        fun parseButtonEvent(bytes: ByteArray): String {
            if (bytes.isEmpty()) return "UNKNOWN"
            if (bytes.size == 1) {
                return when (bytes[0].toInt()) {
                    0x01 -> "TAP_QUERY"
                    0x02 -> "SOS_HOLD"
                    else -> "UNKNOWN"
                }
            }
            val s = String(bytes, StandardCharsets.UTF_8).uppercase()
            return when {
                s.contains("SOS") -> "SOS_HOLD"
                s.contains("TAP") -> "TAP_QUERY"
                else -> "UNKNOWN"
            }
        }

        // Format from ESP32 firmware: "Living Room|88|1.02|0"
        fun parseTelemetryPacket(raw: String): BleTelemetryPacket? {
            val parts = raw.split("|")
            if (parts.size < 4) return null
            return try {
                BleTelemetryPacket(
                    room = parts[0].trim(),
                    batteryPercent = parts[1].trim().toInt(),
                    accelMagnitudeG = parts[2].trim().toDouble(),
                    doorLingerMinutes = parts[3].trim().toInt()
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

