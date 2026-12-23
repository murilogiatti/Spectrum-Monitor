package com.example.data.hardware

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import com.example.domain.engine.OuiDatabase
import com.example.domain.model.BluetoothCategory
import com.example.domain.model.BluetoothDeviceInfo
import com.example.domain.model.BluetoothTech
import com.example.domain.model.BondStatus
import com.example.domain.model.SignalSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class BluetoothScannerState(
    val devices: List<BluetoothDeviceInfo> = emptyList(),
    val hasBluetoothHardware: Boolean = true,
    val hasBleHardware: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasScanPermission: Boolean = false,
    val hasConnectPermission: Boolean = false,
    val isBleScanning: Boolean = false,
    val isClassicDiscovering: Boolean = false
)

/**
 * Real Bluetooth Classic & Bluetooth Low Energy (BLE) monitor using official Android APIs.
 * - Never fabricates names, manufacturers, or capabilities.
 * - Properly handles rotating/randomized BLE addresses without tracking people.
 * - Never initiates automatic pairing or unauthorized connections.
 */
class BluetoothMonitorManager(context: Context) {

    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _state = MutableStateFlow(BluetoothScannerState())
    val state: StateFlow<BluetoothScannerState> = _state.asStateFlow()

    private val devicesByAddress = linkedMapOf<String, BluetoothDeviceInfo>()
    private val historyMap = mutableMapOf<String, ArrayDeque<SignalSample>>()
    private var receiverRegistered = false

    private val classicReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val rssiShort = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                    val rssi = if (rssiShort != Short.MIN_VALUE) rssiShort.toInt() else null
                    if (device != null) {
                        ingestClassicDevice(device, rssi)
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _state.value = _state.value.copy(isClassicDiscovering = true)
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _state.value = _state.value.copy(isClassicDiscovering = false)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    updateHardwareAndPermissions()
                }
            }
        }
    }

    private val bleScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            ingestBleResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { ingestBleResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            _state.value = _state.value.copy(isBleScanning = false)
        }
    }

    fun register() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(classicReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(classicReceiver, filter)
            }
            receiverRegistered = true
        }
        updateHardwareAndPermissions()
    }

    fun unregister() {
        stopBleScan()
        stopClassicDiscovery()
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(classicReceiver) }
            receiverRegistered = false
        }
    }

    fun updateHardwareAndPermissions() {
        val hasBt = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
        val hasBle = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val hasScan = PermissionHelper.hasBluetoothScanPermission(appContext)
        val hasConnect = PermissionHelper.hasBluetoothConnectPermission(appContext)
        val enabled = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

        _state.value = _state.value.copy(
            hasBluetoothHardware = hasBt && bluetoothAdapter != null,
            hasBleHardware = hasBle,
            isBluetoothEnabled = enabled,
            hasScanPermission = hasScan,
            hasConnectPermission = hasConnect
        )
    }

    @SuppressLint("MissingPermission")
    fun startBleScan(): Boolean {
        updateHardwareAndPermissions()
        val s = _state.value
        if (!s.hasBluetoothHardware || !s.hasBleHardware || !s.isBluetoothEnabled || !s.hasScanPermission) {
            return false
        }
        val scanner: BluetoothLeScanner = bluetoothAdapter?.bluetoothLeScanner ?: return false
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .build()
        return runCatching {
            scanner.startScan(null, settings, bleScanCallback)
            _state.value = _state.value.copy(isBleScanning = true)
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        if (!_state.value.isBleScanning) return
        if (PermissionHelper.hasBluetoothScanPermission(appContext)) {
            runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(bleScanCallback) }
        }
        _state.value = _state.value.copy(isBleScanning = false)
    }

    @SuppressLint("MissingPermission")
    fun startClassicDiscovery(): Boolean {
        updateHardwareAndPermissions()
        val s = _state.value
        if (!s.hasBluetoothHardware || !s.isBluetoothEnabled || !s.hasScanPermission) {
            return false
        }
        val adapter = bluetoothAdapter ?: return false
        // Also populate currently bonded devices' metadata (read-only) if BLUETOOTH_CONNECT is granted
        if (s.hasConnectPermission) {
            runCatching {
                adapter.bondedDevices?.forEach { bonded ->
                    ingestClassicDevice(bonded, rssiDbm = null)
                }
            }
        }
        return runCatching {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            val started = adapter.startDiscovery()
            _state.value = _state.value.copy(isClassicDiscovering = started)
            started
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun stopClassicDiscovery() {
        if (PermissionHelper.hasBluetoothScanPermission(appContext)) {
            runCatching {
                if (bluetoothAdapter?.isDiscovering == true) {
                    bluetoothAdapter?.cancelDiscovery()
                }
            }
        }
        _state.value = _state.value.copy(isClassicDiscovering = false)
    }

    @SuppressLint("MissingPermission")
    private fun ingestBleResult(result: ScanResult) {
        val device = result.device ?: return
        val address = device.address?.uppercase(Locale.US) ?: return
        val now = System.currentTimeMillis()
        val canConnect = PermissionHelper.hasBluetoothConnectPermission(appContext)
        val record = result.scanRecord

        val advertisedName = record?.deviceName?.takeIf { it.isNotBlank() }
        val deviceName = advertisedName ?: if (canConnect) runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } else null

        val serviceUuids = record?.serviceUuids?.map { it.uuid.toString().uppercase(Locale.US) }.orEmpty()
        val companyIds = mutableListOf<Int>()
        val advParts = mutableListOf<String>()

        record?.manufacturerSpecificData?.let { sparse ->
            for (i in 0 until sparse.size()) {
                val id = sparse.keyAt(i)
                val payload = sparse.valueAt(i)
                companyIds += id
                val company = OuiDatabase.lookupBluetoothCompanyId(id)
                val hex = payload?.take(12)?.joinToString(" ") { "%02X".format(it) }.orEmpty()
                val label = company ?: "0x%04X".format(id)
                advParts += "Mfr($label): $hex"
            }
        }
        record?.serviceData?.forEach { (parcelUuid, bytes) ->
            val shortUuid = parcelUuid.uuid.toString().substring(4, 8).uppercase(Locale.US)
            val hex = bytes.take(10).joinToString(" ") { "%02X".format(it) }
            advParts += "Svc(0x$shortUuid): $hex"
        }

        val txPower: Int? = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && result.txPower != ScanResult.TX_POWER_NOT_PRESENT -> result.txPower
            record != null && record.txPowerLevel != Int.MIN_VALUE -> record.txPowerLevel
            else -> null
        }

        val tech = mapDeviceType(if (canConnect) runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_LE) else BluetoothDevice.DEVICE_TYPE_LE, defaultBle = true)
        val btClass = if (canConnect) runCatching { device.bluetoothClass }.getOrNull() else null
        val bondStatus = readBondStatus(device, canConnect)
        val addrType = OuiDatabase.classifyBluetoothAddress(address, isBle = true)
        val isRandom = addrType != com.example.domain.model.BluetoothAddressType.PUBLIC &&
            addrType != com.example.domain.model.BluetoothAddressType.UNKNOWN

        val manufacturer = OuiDatabase.lookupBluetoothManufacturer(address, companyIds, isBle = true)
        val category = classifyCategory(btClass, serviceUuids, companyIds, record?.bytes)
        val typeLabel = btClass?.let { describeBluetoothClass(it) }

        val history = historyMap.getOrPut(address) { ArrayDeque() }
        if (history.isEmpty() || now - history.last().timestampMs >= 2000L || history.last().rssiDbm != result.rssi) {
            history.addLast(SignalSample(now, result.rssi))
            while (history.size > 60) history.removeFirst()
        }

        val existing = devicesByAddress[address]
        val mergedTech = if (existing != null && existing.technology == BluetoothTech.CLASSIC) BluetoothTech.DUAL else tech

        devicesByAddress[address] = BluetoothDeviceInfo(
            address = address,
            addressType = addrType,
            isRandomizedAddress = isRandom,
            name = deviceName ?: existing?.name,
            deviceTypeLabel = typeLabel ?: existing?.deviceTypeLabel,
            manufacturer = manufacturer ?: existing?.manufacturer,
            category = if (category != BluetoothCategory.UNKNOWN) category else (existing?.category ?: BluetoothCategory.UNKNOWN),
            rssiDbm = result.rssi,
            txPowerDbm = txPower ?: existing?.txPowerDbm,
            technology = mergedTech,
            serviceUuids = (existing?.serviceUuids.orEmpty() + serviceUuids).distinct(),
            advertisingDataSummary = advParts.takeIf { it.isNotEmpty() }?.joinToString(" • ") ?: existing?.advertisingDataSummary,
            bondStatus = bondStatus,
            firstSeenMs = existing?.firstSeenMs ?: now,
            lastSeenMs = now,
            rssiHistory = history.toList()
        )
        publishDevices()
    }

    @SuppressLint("MissingPermission")
    private fun ingestClassicDevice(device: BluetoothDevice, rssiDbm: Int?) {
        val address = device.address?.uppercase(Locale.US) ?: return
        val now = System.currentTimeMillis()
        val canConnect = PermissionHelper.hasBluetoothConnectPermission(appContext)
        val name = if (canConnect) runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } else null
        val btClass = if (canConnect) runCatching { device.bluetoothClass }.getOrNull() else null
        val rawType = if (canConnect) runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_CLASSIC) else BluetoothDevice.DEVICE_TYPE_CLASSIC
        val tech = mapDeviceType(rawType, defaultBle = false)
        val bondStatus = readBondStatus(device, canConnect)
        val addrType = OuiDatabase.classifyBluetoothAddress(address, isBle = false)
        val isRandom = addrType != com.example.domain.model.BluetoothAddressType.PUBLIC &&
            addrType != com.example.domain.model.BluetoothAddressType.UNKNOWN

        val manufacturer = OuiDatabase.lookupBluetoothManufacturer(address, emptyList(), isBle = false)
        val uuids = if (canConnect) {
            runCatching { device.uuids?.map { it.uuid.toString().uppercase(Locale.US) }.orEmpty() }.getOrDefault(emptyList())
        } else emptyList()
        val category = classifyCategory(btClass, uuids, emptyList(), null)

        val history = historyMap.getOrPut(address) { ArrayDeque() }
        if (rssiDbm != null) {
            if (history.isEmpty() || now - history.last().timestampMs >= 2000L || history.last().rssiDbm != rssiDbm) {
                history.addLast(SignalSample(now, rssiDbm))
                while (history.size > 60) history.removeFirst()
            }
        }

        val existing = devicesByAddress[address]
        val mergedTech = if (existing != null && existing.technology == BluetoothTech.BLE) BluetoothTech.DUAL else tech

        devicesByAddress[address] = BluetoothDeviceInfo(
            address = address,
            addressType = addrType,
            isRandomizedAddress = isRandom,
            name = name ?: existing?.name,
            deviceTypeLabel = btClass?.let { describeBluetoothClass(it) } ?: existing?.deviceTypeLabel,
            manufacturer = manufacturer ?: existing?.manufacturer,
            category = if (category != BluetoothCategory.UNKNOWN) category else (existing?.category ?: BluetoothCategory.UNKNOWN),
            rssiDbm = rssiDbm ?: existing?.rssiDbm,
            txPowerDbm = existing?.txPowerDbm,
            technology = mergedTech,
            serviceUuids = (existing?.serviceUuids.orEmpty() + uuids).distinct(),
            advertisingDataSummary = existing?.advertisingDataSummary,
            bondStatus = bondStatus,
            firstSeenMs = existing?.firstSeenMs ?: now,
            lastSeenMs = now,
            rssiHistory = history.toList()
        )
        publishDevices()
    }

    private fun publishDevices() {
        val sorted = devicesByAddress.values.sortedWith(
            compareByDescending<BluetoothDeviceInfo> { it.rssiDbm ?: Int.MIN_VALUE }
                .thenByDescending { it.lastSeenMs }
        )
        _state.value = _state.value.copy(devices = sorted)
    }

    private fun mapDeviceType(type: Int, defaultBle: Boolean): BluetoothTech {
        return when (type) {
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> BluetoothTech.CLASSIC
            BluetoothDevice.DEVICE_TYPE_LE -> BluetoothTech.BLE
            BluetoothDevice.DEVICE_TYPE_DUAL -> BluetoothTech.DUAL
            else -> if (defaultBle) BluetoothTech.BLE else BluetoothTech.UNKNOWN
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBondStatus(device: BluetoothDevice, canConnect: Boolean): BondStatus {
        if (!canConnect) return BondStatus.UNAVAILABLE
        return when (runCatching { device.bondState }.getOrNull()) {
            BluetoothDevice.BOND_BONDED -> BondStatus.BONDED
            BluetoothDevice.BOND_BONDING -> BondStatus.BONDING
            BluetoothDevice.BOND_NONE -> BondStatus.NONE
            else -> BondStatus.UNAVAILABLE
        }
    }

    companion object {
        /**
         * Classifies category purely from official BluetoothClass, advertised GATT UUIDs, or beacon framing.
         * Never guesses from invented rules when no real metadata is provided.
         */
        fun classifyCategory(
            btClass: BluetoothClass?,
            serviceUuids: List<String>,
            companyIds: List<Int>,
            rawAdvBytes: ByteArray?
        ): BluetoothCategory {
            if (btClass != null) {
                when (btClass.deviceClass) {
                    BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
                    BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
                    BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
                    BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
                    BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
                    BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> return BluetoothCategory.HEADPHONES

                    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
                    BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX -> return BluetoothCategory.TV

                    BluetoothClass.Device.PHONE_SMART,
                    BluetoothClass.Device.PHONE_CELLULAR -> return BluetoothCategory.SMARTPHONE

                    BluetoothClass.Device.WEARABLE_WRIST_WATCH -> return BluetoothCategory.SMARTWATCH

                    BluetoothClass.Device.COMPUTER_LAPTOP,
                    BluetoothClass.Device.COMPUTER_DESKTOP,
                    BluetoothClass.Device.COMPUTER_HANDHELD_PC_PDA,
                    BluetoothClass.Device.COMPUTER_SERVER -> return BluetoothCategory.COMPUTER

                    BluetoothClass.Device.TOY_CONTROLLER -> return BluetoothCategory.GAMEPAD
                }
                when (btClass.majorDeviceClass) {
                    BluetoothClass.Device.Major.PHONE -> return BluetoothCategory.SMARTPHONE
                    BluetoothClass.Device.Major.COMPUTER -> return BluetoothCategory.COMPUTER
                    BluetoothClass.Device.Major.AUDIO_VIDEO -> return BluetoothCategory.HEADPHONES
                    BluetoothClass.Device.Major.WEARABLE -> return BluetoothCategory.SMARTWATCH
                    BluetoothClass.Device.Major.PERIPHERAL -> {
                        // Minor bits for joystick/gamepad in BT Assigned Numbers
                        val minor = btClass.deviceClass and 0x00FC
                        if (minor == 0x0004 || minor == 0x0008) return BluetoothCategory.GAMEPAD
                    }
                    BluetoothClass.Device.Major.HEALTH -> return BluetoothCategory.IOT
                }
            }

            // Check standard GATT Service UUIDs (16-bit prefix inside base UUID 0000XXXX-0000-1000-8000-00805F9B34FB)
            val shortUuids = serviceUuids.mapNotNull { uuid ->
                if (uuid.length >= 8) uuid.substring(4, 8).uppercase(Locale.US) else null
            }.toSet()

            if ("FEAA" in shortUuids) return BluetoothCategory.BEACON // Eddystone Beacon
            if ("180D" in shortUuids || "1814" in shortUuids) return BluetoothCategory.SMARTWATCH // Heart Rate / Running
            if ("1812" in shortUuids) return BluetoothCategory.GAMEPAD // HID over GATT
            if ("184E" in shortUuids || "184F" in shortUuids || "1853" in shortUuids) return BluetoothCategory.HEADPHONES // LE Audio
            if ("181A" in shortUuids || "181C" in shortUuids || "FFF0" in shortUuids) return BluetoothCategory.IOT // Environmental / IoT

            // Detect standard iBeacon framing (Apple 0x004C with 0x02 0x15 header in raw adv payload)
            if (rawAdvBytes != null && rawAdvBytes.size >= 9) {
                for (i in 0..(rawAdvBytes.size - 5)) {
                    if (rawAdvBytes[i] == 0x4C.toByte() &&
                        rawAdvBytes[i + 1] == 0x00.toByte() &&
                        rawAdvBytes[i + 2] == 0x02.toByte() &&
                        rawAdvBytes[i + 3] == 0x15.toByte()
                    ) {
                        return BluetoothCategory.BEACON
                    }
                }
            }

            // Known Beacon / IoT silicon makers only if beacon UUID/company explicitly known
            if (0x015D in companyIds) return BluetoothCategory.BEACON // Estimote
            if (0x0499 in companyIds || 0x060F in companyIds) return BluetoothCategory.IOT // Ruuvi / Philips Hue

            return BluetoothCategory.UNKNOWN
        }

        fun describeBluetoothClass(btClass: BluetoothClass): String? {
            return when (btClass.majorDeviceClass) {
                BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio/Video (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.COMPUTER -> "Computer (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.PHONE -> "Phone (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.PERIPHERAL -> "Peripheral (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.WEARABLE -> "Wearable (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.IMAGING -> "Imaging (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.HEALTH -> "Health (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.NETWORKING -> "Networking (0x%X)".format(btClass.deviceClass)
                BluetoothClass.Device.Major.TOY -> "Toy/Controller (0x%X)".format(btClass.deviceClass)
                else -> null
            }
        }
    }
}
