package com.titlani.mesh.mesh

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.titlani.mesh.model.MeshPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Transporte Bluetooth Low Energy (BLE) 100% local de Titlani.
 * Compatible desde Android 5.0 (API 21) hasta Android 15+ (API 35).
 *
 * Incluye fragmentacion ligera de 4 bytes por trozo para que los paquetes cifrados
 * viajen completos aun en telefonos antiguos con MTU de 23 bytes.
 */
class BleMeshManager(
    private val context: Context,
    private val router: MeshRouter,
    private val onPacketDecoded: (MeshPacket) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null
    private var gattServer: BluetoothGattServer? = null

    private val discoveredPeers = ConcurrentHashMap<String, Long>()
    private val lastSyncByPeer = ConcurrentHashMap<String, Long>()
    private val frameCounter = AtomicInteger(1)

    // Ensamblador de fragmentos por dispositivo remoto + frameId
    private data class AssemblyBuffer(
        val totalChunks: Int,
        val chunks: MutableMap<Int, ByteArray> = HashMap(),
        val createdAt: Long = System.currentTimeMillis()
    )

    private val assemblyBuffers = HashMap<String, AssemblyBuffer>()
    private val assemblyLock = Any()

    private val _nearbyPeerCount = MutableStateFlow(0)
    val nearbyPeerCount: StateFlow<Int> = _nearbyPeerCount

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning

    @Volatile
    private var active = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (active) return
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) return

        active = true
        _isRunning.value = true

        runCatching { startGattServer() }
        runCatching { startAdvertising(adapter) }
        runCatching { startScanning(adapter) }

        scope.launch {
            while (active) {
                pruneStalePeers()
                pruneStaleAssemblies()
                delay(PEER_PRUNE_INTERVAL_MS)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        active = false
        _isRunning.value = false
        runCatching { scanner?.stopScan(scanCallback) }
        runCatching { advertiser?.stopAdvertising(advertiseCallback) }
        runCatching { gattServer?.close() }
        scanner = null
        advertiser = null
        gattServer = null
        discoveredPeers.clear()
        _nearbyPeerCount.value = 0
    }

    @SuppressLint("MissingPermission")
    fun triggerImmediateSync() {
        val adapter = bluetoothAdapter ?: return
        if (!active || !adapter.isEnabled) return
        val packets = router.getPacketsToSync(limit = 25)
        if (packets.isEmpty()) return

        for (address in discoveredPeers.keys) {
            runCatching {
                val device = adapter.getRemoteDevice(address)
                syncPacketsToDevice(device, packets)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGattServer() {
        val manager = bluetoothManager ?: return
        val server = manager.openGattServer(context, gattServerCallback) ?: return
        val service = BluetoothGattService(
            MESH_SERVICE_UUID,
            BluetoothGattService.SERVICE_TYPE_PRIMARY
        )
        val rxCharacteristic = BluetoothGattCharacteristic(
            MESH_PACKET_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )
        service.addCharacteristic(rxCharacteristic)
        server.addService(service)
        gattServer = server
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising(adapter: BluetoothAdapter) {
        if (!adapter.isMultipleAdvertisementSupported) return
        val bleAdvertiser = adapter.bluetoothLeAdvertiser ?: return
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(MESH_SERVICE_UUID))
            .build()
        advertiser = bleAdvertiser
        bleAdvertiser.startAdvertising(settings, data, advertiseCallback)
    }

    @SuppressLint("MissingPermission")
    private fun startScanning(adapter: BluetoothAdapter) {
        val bleScanner = adapter.bluetoothLeScanner ?: return
        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(MESH_SERVICE_UUID))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .build()
        scanner = bleScanner
        bleScanner.startScan(listOf(filter), settings, scanCallback)
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartFailure(errorCode: Int) {
            // Algunos telefonos antiguos solo escanean sin anunciar; el cliente sigue funcionando.
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val now = System.currentTimeMillis()
            discoveredPeers[address] = now
            _nearbyPeerCount.value = discoveredPeers.size

            val lastSync = lastSyncByPeer[address] ?: 0L
            if (now - lastSync >= SYNC_COOLDOWN_MS) {
                lastSyncByPeer[address] = now
                val packets = router.getPacketsToSync(limit = 20)
                if (packets.isNotEmpty()) {
                    scope.launch {
                        syncPacketsToDevice(device, packets)
                    }
                }
            }
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            if (responseNeeded) {
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                }
            }
            if (characteristic.uuid == MESH_PACKET_CHAR_UUID && value != null && value.size > 4) {
                handleIncomingChunk(device.address ?: "peer", value)
            }
        }
    }

    private fun handleIncomingChunk(peerKey: String, chunk: ByteArray) {
        val frameId = ((chunk[0].toInt() and 0xFF) shl 8) or (chunk[1].toInt() and 0xFF)
        val index = chunk[2].toInt() and 0xFF
        val total = chunk[3].toInt() and 0xFF
        if (total <= 0 || index >= total) return

        val payloadSlice = chunk.copyOfRange(4, chunk.size)
        val bufferKey = "$peerKey#$frameId"
        var assembledBytes: ByteArray? = null

        synchronized(assemblyLock) {
            val buf = assemblyBuffers.getOrPut(bufferKey) { AssemblyBuffer(totalChunks = total) }
            buf.chunks[index] = payloadSlice
            if (buf.chunks.size == buf.totalChunks) {
                val out = ByteArrayOutputStream()
                var ok = true
                for (i in 0 until buf.totalChunks) {
                    val part = buf.chunks[i]
                    if (part == null) {
                        ok = false
                        break
                    }
                    out.write(part)
                }
                assemblyBuffers.remove(bufferKey)
                if (ok) {
                    assembledBytes = out.toByteArray()
                }
            }
        }

        val complete = assembledBytes ?: return
        val packet = MeshPacketCodec.decode(complete) ?: return
        scope.launch {
            onPacketDecoded(packet)
        }
    }

    @SuppressLint("MissingPermission")
    private fun syncPacketsToDevice(device: BluetoothDevice, packets: List<MeshPacket>) {
        if (!active) return
        val callback = object : BluetoothGattCallback() {
            private var negotiatedChunkSize = 16 // Seguro para MTU minimo de 23 bytes (23 - 3 - 4)

            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        val requested = runCatching { gatt.requestMtu(517) }.getOrDefault(false)
                        if (!requested) {
                            runCatching { gatt.discoverServices() }
                        }
                    } else {
                        runCatching { gatt.discoverServices() }
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    runCatching { gatt.close() }
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                    negotiatedChunkSize = (mtu - 7).coerceIn(16, 480)
                }
                runCatching { gatt.discoverServices() }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    runCatching { gatt.close() }
                    return
                }
                val service = gatt.getService(MESH_SERVICE_UUID)
                val rxChar = service?.getCharacteristic(MESH_PACKET_CHAR_UUID)
                if (rxChar == null) {
                    runCatching { gatt.close() }
                    return
                }

                scope.launch {
                    for (packet in packets) {
                        val encoded = MeshPacketCodec.encode(packet)
                        val chunks = splitIntoChunks(encoded, negotiatedChunkSize)
                        for (chunk in chunks) {
                            writeCharacteristicCompat(gatt, rxChar, chunk)
                            delay(25L)
                        }
                    }
                    delay(80L)
                    runCatching { gatt.disconnect() }
                    runCatching { gatt.close() }
                }
            }
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(context, false, callback)
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        payload: ByteArray
    ) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(
                    characteristic,
                    payload,
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                )
            } else {
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                characteristic.value = payload
                gatt.writeCharacteristic(characteristic)
            }
        }
    }

    private fun splitIntoChunks(data: ByteArray, maxPayloadPerChunk: Int): List<ByteArray> {
        val step = maxPayloadPerChunk.coerceAtLeast(16)
        val total = ((data.size + step - 1) / step).coerceAtLeast(1)
        if (total > 250) return emptyList()
        val frameId = frameCounter.getAndIncrement() and 0xFFFF
        val result = ArrayList<ByteArray>(total)
        for (i in 0 until total) {
            val start = i * step
            val end = minOf(start + step, data.size)
            val chunk = ByteArray(4 + (end - start))
            chunk[0] = ((frameId ushr 8) and 0xFF).toByte()
            chunk[1] = (frameId and 0xFF).toByte()
            chunk[2] = (i and 0xFF).toByte()
            chunk[3] = (total and 0xFF).toByte()
            System.arraycopy(data, start, chunk, 4, end - start)
            result.add(chunk)
        }
        return result
    }

    /**
     * Compatible con Android 5.0+ (API 21): evita Collection.removeIf (API 24+).
     */
    private fun pruneStalePeers() {
        val cutoff = System.currentTimeMillis() - PEER_STALE_MS
        val it = discoveredPeers.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value < cutoff) {
                it.remove()
            }
        }
        _nearbyPeerCount.value = discoveredPeers.size
    }

    private fun pruneStaleAssemblies() {
        val cutoff = System.currentTimeMillis() - 15_000L
        synchronized(assemblyLock) {
            val it = assemblyBuffers.entries.iterator()
            while (it.hasNext()) {
                if (it.next().value.createdAt < cutoff) {
                    it.remove()
                }
            }
        }
    }

    companion object {
        val MESH_SERVICE_UUID: UUID = UUID.fromString("7a49544c-414e-492d-4d45-534800000001")
        val MESH_PACKET_CHAR_UUID: UUID = UUID.fromString("7a49544c-414e-492d-4d45-534800000002")
        private const val PEER_STALE_MS = 45_000L
        private const val PEER_PRUNE_INTERVAL_MS = 10_000L
        private const val SYNC_COOLDOWN_MS = 6_000L
    }
}
