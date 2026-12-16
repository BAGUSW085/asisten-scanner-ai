package com.smartscanning.efi.obd.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class DiscoveredObdDevice(
    val name: String,
    val address: String,
    val isBle: Boolean,
    val isPaired: Boolean,
    val rssi: Int? = null
)

interface ObdTransport {
    val deviceName: String
    val deviceAddress: String
    val transportLabel: String
    val isConnected: Boolean

    suspend fun connect()
    suspend fun sendCommand(command: String, timeoutMs: Long = 2500L): String
    suspend fun disconnect()
}

/**
 * Transport Bluetooth Classic (RFCOMM SPP) untuk ELM327 v1.5 (PIC18F25K80), OBDLink LX/MX, & vLinker Classic.
 */
class BluetoothClassicObdTransport(
    private val device: BluetoothDevice,
    override val deviceName: String,
    override val deviceAddress: String
) : ObdTransport {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    override val transportLabel: String = "Bluetooth Classic (SPP)"
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private val commandMutex = Mutex()

    override val isConnected: Boolean
        get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    override suspend fun connect() = withContext(Dispatchers.IO) {
        disconnect()
        val created = try {
            device.createRfcommSocketToServiceRecord(SPP_UUID)
        } catch (_: Exception) {
            device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
        }
        try {
            created.connect()
        } catch (_: IOException) {
            try { created.close() } catch (_: Exception) {}
            val insecure = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
            insecure.connect()
            socket = insecure
            input = insecure.inputStream
            output = insecure.outputStream
            return@withContext
        }
        socket = created
        input = created.inputStream
        output = created.outputStream
    }

    override suspend fun sendCommand(command: String, timeoutMs: Long): String = commandMutex.withLock {
        withContext(Dispatchers.IO) {
            val inp = input ?: throw IOException("Koneksi Bluetooth Classic belum aktif.")
            val out = output ?: throw IOException("Koneksi Bluetooth Classic belum aktif.")

            // Bersihkan buffer sisa jika ada
            while (inp.available() > 0) {
                inp.read()
            }

            val wire = "${command.trim()}\r".toByteArray(Charsets.US_ASCII)
            out.write(wire)
            out.flush()

            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(256)

            while (System.currentTimeMillis() < deadline) {
                if (inp.available() > 0) {
                    val read = inp.read(buf)
                    if (read > 0) {
                        val chunk = String(buf, 0, read, Charsets.US_ASCII)
                        sb.append(chunk)
                        if (sb.contains(">")) break
                    }
                } else {
                    Thread.sleep(10)
                }
            }
            sb.toString().replace(">", "").trim()
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        try { input?.close() } catch (_: Exception) {}
        try { output?.close() } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        input = null
        output = null
        socket = null
    }
}

/**
 * Transport Bluetooth Low Energy (BLE GATT) untuk Vgate vLinker MC+/BM+/FD, Viecar, Konnwei BLE, dll.
 */
class BluetoothBleObdTransport(
    private val context: Context,
    private val device: BluetoothDevice,
    override val deviceName: String,
    override val deviceAddress: String
) : ObdTransport {

    companion object {
        private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val KNOWN_SERVICE_PREFIXES = listOf("0000fff0", "0000ffe0", "000018f0", "e7810a71", "49535343")
    }

    override val transportLabel: String = "Bluetooth LE (GATT)"
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyChar: BluetoothGattCharacteristic? = null
    private var connectedFlag = false
    private val commandMutex = Mutex()
    private val responseBuffer = StringBuilder()
    private var pendingResponse: CompletableDeferred<String>? = null

    override val isConnected: Boolean
        get() = connectedFlag && writeChar != null && notifyChar != null

    @SuppressLint("MissingPermission")
    override suspend fun connect() = withContext(Dispatchers.IO) {
        disconnect()
        val readyDeferred = CompletableDeferred<Unit>()

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    connectedFlag = true
                    g.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connectedFlag = false
                    if (!readyDeferred.isCompleted) {
                        readyDeferred.completeExceptionally(IOException("Koneksi BLE terputus (status=$status)."))
                    }
                    pendingResponse?.completeExceptionally(IOException("Koneksi BLE terputus."))
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    readyDeferred.completeExceptionally(IOException("Gagal menemukan layanan GATT BLE."))
                    return
                }
                val prioritizedServices = g.services.sortedBy { svc ->
                    val prefix = svc.uuid.toString().lowercase().take(8)
                    val idx = KNOWN_SERVICE_PREFIXES.indexOf(prefix)
                    if (idx >= 0) idx else 99
                }
                for (svc in prioritizedServices) {
                    val w = svc.characteristics.firstOrNull {
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                            (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                    }
                    val n = svc.characteristics.firstOrNull {
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (it.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                    }
                    if (w != null && n != null) {
                        writeChar = w
                        notifyChar = n
                        g.setCharacteristicNotification(n, true)
                        val desc = n.getDescriptor(CCCD_UUID)
                        if (desc != null) {
                            @Suppress("DEPRECATION")
                            desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            @Suppress("DEPRECATION")
                            g.writeDescriptor(desc)
                        }
                        if (!readyDeferred.isCompleted) readyDeferred.complete(Unit)
                        return
                    }
                }
                if (!readyDeferred.isCompleted) {
                    readyDeferred.completeExceptionally(IOException("Karakteristik OBD serial BLE tidak ditemukan pada perangkat ini."))
                }
            }

            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                val data = characteristic.value ?: return
                handleIncomingBytes(data)
            }

            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                handleIncomingBytes(value)
            }
        }

        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        withTimeout(9000L) { readyDeferred.await() }
    }

    private fun handleIncomingBytes(data: ByteArray) {
        val text = String(data, Charsets.US_ASCII)
        synchronized(responseBuffer) {
            responseBuffer.append(text)
            if (responseBuffer.contains(">")) {
                val done = responseBuffer.toString().replace(">", "").trim()
                responseBuffer.clear()
                pendingResponse?.complete(done)
            }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendCommand(command: String, timeoutMs: Long): String = commandMutex.withLock {
        val g = gatt ?: throw IOException("Koneksi BLE belum aktif.")
        val w = writeChar ?: throw IOException("Karakteristik tulis BLE belum siap.")

        val deferred = CompletableDeferred<String>()
        synchronized(responseBuffer) {
            responseBuffer.clear()
            pendingResponse = deferred
        }

        val payload = "${command.trim()}\r".toByteArray(Charsets.US_ASCII)
        @Suppress("DEPRECATION")
        w.value = payload
        @Suppress("DEPRECATION")
        g.writeCharacteristic(w)

        try {
            withTimeout(timeoutMs) { deferred.await() }
        } catch (_: Exception) {
            synchronized(responseBuffer) {
                val partial = responseBuffer.toString().replace(">", "").trim()
                responseBuffer.clear()
                pendingResponse = null
                partial
            }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        connectedFlag = false
        try { gatt?.disconnect() } catch (_: Exception) {}
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null
        writeChar = null
        notifyChar = null
    }
}

/**
 * Pembantu penemuan perangkat Bluetooth Classic (paired) & BLE scan di sekitar bengkel.
 */
class BluetoothScannerHelper(private val context: Context) {

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private var activeBleCallback: ScanCallback? = null

    fun isBluetoothEnabled(): Boolean = adapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun getPairedClassicDevices(): List<DiscoveredObdDevice> {
        val bonded = adapter?.bondedDevices ?: return emptyList()
        return bonded.map { dev ->
            val name = dev.name?.ifBlank { "Perangkat Bluetooth" } ?: "Perangkat Bluetooth"
            val isBle = dev.type == BluetoothDevice.DEVICE_TYPE_LE
            DiscoveredObdDevice(
                name = name,
                address = dev.address,
                isBle = isBle,
                isPaired = true
            )
        }.sortedByDescending { isLikelyObdName(it.name) }
    }

    @SuppressLint("MissingPermission")
    fun startBleScan(onDeviceFound: (DiscoveredObdDevice) -> Unit) {
        stopBleScan()
        val scanner = adapter?.bluetoothLeScanner ?: return
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = dev.name ?: result.scanRecord?.deviceName ?: return
                if (name.isBlank()) return
                onDeviceFound(
                    DiscoveredObdDevice(
                        name = name,
                        address = dev.address,
                        isBle = true,
                        isPaired = dev.bondState == BluetoothDevice.BOND_BONDED,
                        rssi = result.rssi
                    )
                )
            }
        }
        activeBleCallback = cb
        try {
            scanner.startScan(cb)
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        val cb = activeBleCallback ?: return
        activeBleCallback = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun createTransport(deviceInfo: DiscoveredObdDevice): ObdTransport? {
        val dev = adapter?.getRemoteDevice(deviceInfo.address) ?: return null
        return if (deviceInfo.isBle) {
            BluetoothBleObdTransport(context, dev, deviceInfo.name, deviceInfo.address)
        } else {
            BluetoothClassicObdTransport(dev, deviceInfo.name, deviceInfo.address)
        }
    }

    private fun isLikelyObdName(name: String): Boolean {
        val n = name.lowercase()
        return listOf("obd", "elm", "vlink", "vgate", "viecar", "konnwei", "icar", "scan", "car").any { n.contains(it) }
    }
}
