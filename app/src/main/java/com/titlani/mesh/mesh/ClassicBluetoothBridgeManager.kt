package com.titlani.mesh.mesh

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.titlani.mesh.crypto.CryptoEngine
import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.NearbyDiscoverableUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Puente de Bluetooth Clasico (RFCOMM inseguro, sin PIN) para interoperar 100% con
 * Titlani-Lite (Android 4.0 - 4.4.4+) sin afectar BLE ni Wi-Fi Direct.
 *
 * Comparte el mismo MeshRouter, MeshEngine, CryptoEngine y MeshPacketCodec.
 */
class ClassicBluetoothBridgeManager(
    private val context: Context,
    private val router: MeshRouter,
    private val onPacketDecoded: (MeshPacket) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null
    private var periodicJob: Job? = null
    private var receiverRegistered = false

    private val knownDevices = ConcurrentHashMap<String, BluetoothDevice>()
    private val connectedPeers = ConcurrentHashMap<String, Long>()
    private val lastSyncByPeer = ConcurrentHashMap<String, Long>()
    private val discoverableMap = ConcurrentHashMap<String, NearbyDiscoverableUser>()

    private val _nearbyPeerCount = MutableStateFlow(0)
    val nearbyPeerCount: StateFlow<Int> = _nearbyPeerCount

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning

    private val _discoverableUsers = MutableStateFlow<List<NearbyDiscoverableUser>>(emptyList())
    val discoverableUsers: StateFlow<List<NearbyDiscoverableUser>> = _discoverableUsers

    @Volatile
    private var active = false

    @Volatile
    private var discoverable = false

    @Volatile
    private var discoveringNearby = false

    @Volatile
    private var discoverablePayloadProvider: (() -> Pair<String, String>)? = null

    @Volatile
    private var myDirectKeyProvider: (() -> String)? = null

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != BluetoothDevice.ACTION_FOUND) return
            val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            val address = device?.address ?: return
            knownDevices[address] = device

            if (active) {
                val now = System.currentTimeMillis()
                val last = lastSyncByPeer[address] ?: 0L
                if (now - last >= SYNC_COOLDOWN_MS) {
                    lastSyncByPeer[address] = now
                    scope.launch {
                        syncWithDeviceAsClient(device)
                    }
                }
            }
        }
    }

    private fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (active) return
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled || !hasConnectPermission()) return

        active = true
        _isRunning.value = true

        registerFoundReceiver()
        seedBondedDevices(adapter)
        startRfcommServer(adapter)

        periodicJob?.cancel()
        periodicJob = scope.launch {
            while (active) {
                pruneStalePeers()
                pruneStaleDiscoverableUsers()
                seedBondedDevices(adapter)
                if (discoveringNearby || router.getPacketsToSync(1).isNotEmpty()) {
                    syncKnownDevices()
                }
                delay(PERIODIC_SYNC_INTERVAL_MS)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        active = false
        _isRunning.value = false
        acceptJob?.cancel()
        periodicJob?.cancel()
        acceptJob = null
        periodicJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        unregisterFoundReceiver()
        connectedPeers.clear()
        discoverableMap.clear()
        _nearbyPeerCount.value = 0
        _discoverableUsers.value = emptyList()
    }

    fun setDiscoverable(
        enabled: Boolean,
        identityProvider: () -> Pair<String, String>
    ) {
        discoverable = enabled
        discoverablePayloadProvider = if (enabled) identityProvider else null
    }

    @SuppressLint("MissingPermission")
    fun setDiscoveringNearby(enabled: Boolean, myDirectKey: () -> String) {
        discoveringNearby = enabled
        myDirectKeyProvider = myDirectKey
        if (!enabled) {
            discoverableMap.clear()
            _discoverableUsers.value = emptyList()
            return
        }
        val adapter = bluetoothAdapter ?: return
        if (!active || !adapter.isEnabled) return

        seedBondedDevices(adapter)
        if (hasScanPermission()) {
            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                adapter.startDiscovery()
            }
        }
        scope.launch {
            syncKnownDevices(force = true)
        }
    }

    fun triggerImmediateSync() {
        if (!active) return
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled || !hasConnectPermission()) return
        seedBondedDevices(adapter)
        scope.launch {
            syncKnownDevices(force = true)
        }
    }

    @SuppressLint("MissingPermission")
    private fun seedBondedDevices(adapter: BluetoothAdapter) {
        if (!hasConnectPermission()) return
        runCatching {
            adapter.bondedDevices?.forEach { device ->
                val addr = device.address
                if (!addr.isNullOrEmpty()) {
                    knownDevices[addr] = device
                }
            }
        }
    }

    private fun registerFoundReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(discoveryReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(discoveryReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    private fun unregisterFoundReceiver() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(discoveryReceiver) }
        receiverRegistered = false
    }

    @SuppressLint("MissingPermission")
    private fun startRfcommServer(adapter: BluetoothAdapter) {
        acceptJob?.cancel()
        acceptJob = scope.launch {
            val server = runCatching {
                adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, MESH_SERVICE_UUID)
            }.getOrNull() ?: return@launch
            serverSocket = server

            while (active) {
                val clientSocket = runCatching { server.accept() }.getOrNull() ?: break
                scope.launch {
                    handleServerConnection(clientSocket)
                }
            }
        }
    }

    private fun handleServerConnection(socket: BluetoothSocket) {
        val address = runCatching { socket.remoteDevice?.address }.getOrNull() ?: "classic_peer"
        val peerKey = "classic:$address"
        try {
            recordActivePeer(address)
            val input = DataInputStream(BufferedInputStream(socket.inputStream))
            val output = DataOutputStream(BufferedOutputStream(socket.outputStream))

            // 1. Servidor lee frames del cliente hasta 0x04 (FRAME_SYNC_DONE)
            var clientAskedDiscovery = false
            while (true) {
                val frame = ClassicBridgeProtocol.readFrame(input) ?: break
                when (frame.type) {
                    ClassicBridgeProtocol.FRAME_SYNC_DONE -> break
                    ClassicBridgeProtocol.FRAME_PACKET -> handleIncomingPacketBytes(peerKey, frame.payload)
                    ClassicBridgeProtocol.FRAME_DISCOVERY_QUERY -> clientAskedDiscovery = true
                    ClassicBridgeProtocol.FRAME_DISCOVERY_INFO -> handleDiscoveryPayload(address, frame.payload)
                }
            }

            // 2. Servidor envia su propio lote (solo paquetes no enviados aun a este telefono) y cierra con 0x04
            if (discoverable && (clientAskedDiscovery || true)) {
                sendDiscoveryInfoFrame(output)
            }
            val packets = router.getPacketsToSyncForPeer(peerKey, MAX_PACKETS_PER_SYNC)
            val sentIds = ArrayList<String>(packets.size)
            for (pkt in packets) {
                val bytes = MeshPacketCodec.encode(pkt)
                if (bytes.size <= ClassicBridgeProtocol.MAX_PAYLOAD_BYTES) {
                    ClassicBridgeProtocol.writeFrame(output, ClassicBridgeProtocol.FRAME_PACKET, bytes)
                    sentIds.add(pkt.id)
                }
            }
            ClassicBridgeProtocol.writeFrame(output, ClassicBridgeProtocol.FRAME_SYNC_DONE)
            output.flush()
            router.markPacketsSyncedToPeer(peerKey, sentIds)
        } catch (_: Exception) {
            // Desconexion normal o dispositivo fuera de rango
        } finally {
            runCatching { socket.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun syncKnownDevices(force: Boolean = false) {
        if (!active || !hasConnectPermission()) return
        val now = System.currentTimeMillis()
        for ((address, device) in knownDevices) {
            val peerKey = "classic:$address"
            val hasWork = discoveringNearby || discoverable ||
                router.getPacketsToSyncForPeer(peerKey, 1).isNotEmpty()
            if (!hasWork) continue
            val last = lastSyncByPeer[address] ?: 0L
            if (force || now - last >= SYNC_COOLDOWN_MS) {
                lastSyncByPeer[address] = now
                syncWithDeviceAsClient(device)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun syncWithDeviceAsClient(device: BluetoothDevice) {
        val adapter = bluetoothAdapter ?: return
        if (!active || !adapter.isEnabled || !hasConnectPermission()) return
        val address = device.address ?: return
        val peerKey = "classic:$address"

        var socket: BluetoothSocket? = null
        try {
            if (hasScanPermission()) {
                runCatching {
                    if (adapter.isDiscovering) adapter.cancelDiscovery()
                }
            }
            socket = device.createInsecureRfcommSocketToServiceRecord(MESH_SERVICE_UUID)
            socket.connect()
            recordActivePeer(address)

            val output = DataOutputStream(BufferedOutputStream(socket.outputStream))
            val input = DataInputStream(BufferedInputStream(socket.inputStream))

            // 1. Cliente envia su lote: 0x02 (si descubre), 0x03 (si es descubrible), hasta 50 paquetes 0x01, 0x04
            if (discoveringNearby) {
                ClassicBridgeProtocol.writeFrame(output, ClassicBridgeProtocol.FRAME_DISCOVERY_QUERY)
            }
            if (discoverable) {
                sendDiscoveryInfoFrame(output)
            }
            val packets = router.getPacketsToSyncForPeer(peerKey, MAX_PACKETS_PER_SYNC)
            val sentIds = ArrayList<String>(packets.size)
            for (pkt in packets) {
                val bytes = MeshPacketCodec.encode(pkt)
                if (bytes.size <= ClassicBridgeProtocol.MAX_PAYLOAD_BYTES) {
                    ClassicBridgeProtocol.writeFrame(output, ClassicBridgeProtocol.FRAME_PACKET, bytes)
                    sentIds.add(pkt.id)
                }
            }
            ClassicBridgeProtocol.writeFrame(output, ClassicBridgeProtocol.FRAME_SYNC_DONE)
            output.flush()
            router.markPacketsSyncedToPeer(peerKey, sentIds)

            // 2. Cliente lee frames del servidor hasta 0x04
            while (true) {
                val frame = ClassicBridgeProtocol.readFrame(input) ?: break
                when (frame.type) {
                    ClassicBridgeProtocol.FRAME_SYNC_DONE -> break
                    ClassicBridgeProtocol.FRAME_PACKET -> handleIncomingPacketBytes(peerKey, frame.payload)
                    ClassicBridgeProtocol.FRAME_DISCOVERY_INFO -> handleDiscoveryPayload(address, frame.payload)
                }
            }
        } catch (_: Exception) {
            // El dispositivo remoto no tiene Titlani/Titlani-Lite o esta fuera de alcance
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun sendDiscoveryInfoFrame(output: DataOutputStream) {
        val pair = discoverablePayloadProvider?.invoke() ?: return
        val bytes = "${pair.first}\n${pair.second}".toByteArray(StandardCharsets.UTF_8)
        if (bytes.size <= ClassicBridgeProtocol.MAX_PAYLOAD_BYTES) {
            ClassicBridgeProtocol.writeFrame(output, ClassicBridgeProtocol.FRAME_DISCOVERY_INFO, bytes)
        }
    }

    private fun handleIncomingPacketBytes(peerKey: String, payload: ByteArray) {
        val packet = MeshPacketCodec.decode(payload) ?: return
        router.markPacketsSyncedToPeer(peerKey, listOf(packet.id))
        onPacketDecoded(packet)
    }

    private fun handleDiscoveryPayload(address: String, payload: ByteArray) {
        if (!discoveringNearby || payload.isEmpty()) return
        val raw = String(payload, StandardCharsets.UTF_8).trim()
        val lines = raw.split("\n", limit = 2)
        if (lines.size < 2) return
        val name = lines[0].trim().take(32)
        val parsed = CryptoEngine.parseDirectKey(lines[1].trim()) ?: return
        val myKey = myDirectKeyProvider?.invoke()
        if (myKey != null && parsed.directKey == myKey) return

        discoverableMap[parsed.directKey] = NearbyDiscoverableUser(
            displayName = name.ifEmpty { "Titlani" },
            directKey = parsed.directKey,
            address = address,
            lastSeenAt = System.currentTimeMillis()
        )
        _discoverableUsers.value = discoverableMap.values.sortedBy { it.displayName.lowercase() }
    }

    private fun recordActivePeer(address: String) {
        connectedPeers[address] = System.currentTimeMillis()
        _nearbyPeerCount.value = connectedPeers.size
    }

    private fun pruneStalePeers() {
        val cutoff = System.currentTimeMillis() - PEER_STALE_MS
        val it = connectedPeers.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value < cutoff) {
                it.remove()
            }
        }
        _nearbyPeerCount.value = connectedPeers.size
    }

    private fun pruneStaleDiscoverableUsers() {
        if (discoverableMap.isEmpty()) return
        val cutoff = System.currentTimeMillis() - 45_000L
        val it = discoverableMap.entries.iterator()
        var changed = false
        while (it.hasNext()) {
            if (it.next().value.lastSeenAt < cutoff) {
                it.remove()
                changed = true
            }
        }
        if (changed) {
            _discoverableUsers.value = discoverableMap.values.sortedBy { it.displayName.lowercase() }
        }
    }

    companion object {
        val MESH_SERVICE_UUID: UUID = UUID.fromString("7a49544c-414e-492d-4d45-534800000001")
        const val SERVICE_NAME = "TitlaniMesh"
        private const val MAX_PACKETS_PER_SYNC = 50
        private const val SYNC_COOLDOWN_MS = 6_000L
        private const val PERIODIC_SYNC_INTERVAL_MS = 20_000L
        private const val PEER_STALE_MS = 60_000L
    }
}
