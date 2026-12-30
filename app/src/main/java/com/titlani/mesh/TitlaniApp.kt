package com.titlani.mesh

import android.app.Application
import com.titlani.mesh.data.PreferencesStore
import com.titlani.mesh.data.TitlaniDatabase
import com.titlani.mesh.mesh.BleMeshManager
import com.titlani.mesh.mesh.ClassicBluetoothBridgeManager
import com.titlani.mesh.mesh.MeshEngine
import com.titlani.mesh.mesh.MeshRouter
import com.titlani.mesh.mesh.WifiDirectManager

/**
 * Punto de entrada de la aplicacion Titlani (v1.0.3).
 * Mantiene vivos el almacenamiento local, el enrutador DTN persistente,
 * el motor en segundo plano, BLE, Wi-Fi Direct y el puente Bluetooth Clasico para Titlani-Lite.
 */
class TitlaniApp : Application() {

    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var database: TitlaniDatabase
        private set
    lateinit var meshRouter: MeshRouter
        private set
    lateinit var bleMeshManager: BleMeshManager
        private set
    lateinit var classicBridgeManager: ClassicBluetoothBridgeManager
        private set
    lateinit var wifiDirectManager: WifiDirectManager
        private set
    lateinit var meshEngine: MeshEngine
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesStore = PreferencesStore(this)
        database = TitlaniDatabase(this)

        val settings = preferencesStore.loadSettings()
        meshRouter = MeshRouter(
            maxRelayBytes = settings.relayStorageMb.toLong() * 1024L * 1024L,
            onPersistPacket = { packet, isPending ->
                runCatching { database.saveQueuedPacket(packet, isPending) }
            },
            onDeletePersistedPacket = { packetId ->
                runCatching { database.deleteQueuedPacket(packetId) }
            },
            onClearPersistedQueue = {
                runCatching { database.clearQueuedPackets() }
            }
        ).apply {
            repeaterEnabled = settings.repeaterEnabled
        }

        // Restaurar cola de reenvio y pendientes guardados en SQLite (sobrevive reinicios)
        runCatching {
            val (relayPackets, pendingPackets) = database.loadQueuedPackets()
            meshRouter.restorePersistedQueue(relayPackets, pendingPackets)
        }

        bleMeshManager = BleMeshManager(
            context = this,
            router = meshRouter,
            onPacketDecoded = { packet ->
                meshEngine.handleIncomingPacket(packet)
            }
        )

        classicBridgeManager = ClassicBluetoothBridgeManager(
            context = this,
            router = meshRouter,
            onPacketDecoded = { packet ->
                meshEngine.handleIncomingPacket(packet)
            }
        )

        meshEngine = MeshEngine(
            context = this,
            prefs = preferencesStore,
            db = database,
            router = meshRouter,
            triggerSync = { triggerAllRadiosSync() }
        )

        wifiDirectManager = WifiDirectManager(
            context = this,
            onPeersChanged = {
                triggerAllRadiosSync()
            }
        )
    }

    fun triggerAllRadiosSync() {
        bleMeshManager.triggerImmediateSync()
        if (preferencesStore.loadSettings().classicBridgeEnabled) {
            classicBridgeManager.triggerImmediateSync()
        }
    }

    fun startMeshRadios() {
        val settings = preferencesStore.loadSettings()
        meshRouter.repeaterEnabled = settings.repeaterEnabled
        meshRouter.updateRelaySpaceLimitBytes(settings.relayStorageMb.toLong() * 1024L * 1024L)
        bleMeshManager.start()
        if (settings.classicBridgeEnabled) {
            classicBridgeManager.start()
        } else {
            classicBridgeManager.stop()
        }
        if (settings.wifiDirectEnabled) {
            wifiDirectManager.start()
        } else {
            wifiDirectManager.stop()
        }
    }

    fun stopMeshRadios() {
        bleMeshManager.stop()
        classicBridgeManager.stop()
        wifiDirectManager.stop()
    }
}
