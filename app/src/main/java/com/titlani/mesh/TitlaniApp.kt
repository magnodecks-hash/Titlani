package com.titlani.mesh

import android.app.Application
import com.titlani.mesh.data.PreferencesStore
import com.titlani.mesh.data.TitlaniDatabase
import com.titlani.mesh.mesh.BleMeshManager
import com.titlani.mesh.mesh.MeshRouter
import com.titlani.mesh.mesh.WifiDirectManager
import com.titlani.mesh.model.MeshPacket
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Punto de entrada de la aplicacion Titlani.
 * Mantiene una sola instancia del almacenamiento local, enrutador DTN y radios offline.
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
    lateinit var wifiDirectManager: WifiDirectManager
        private set

    private val _incomingPackets = MutableSharedFlow<MeshPacket>(extraBufferCapacity = 128)
    val incomingPackets: SharedFlow<MeshPacket> = _incomingPackets

    override fun onCreate() {
        super.onCreate()
        preferencesStore = PreferencesStore(this)
        database = TitlaniDatabase(this)

        val settings = preferencesStore.loadSettings()
        meshRouter = MeshRouter(
            maxRelayBytes = settings.relayStorageMb.toLong() * 1024L * 1024L
        ).apply {
            repeaterEnabled = settings.repeaterEnabled
        }

        bleMeshManager = BleMeshManager(
            context = this,
            router = meshRouter,
            onPacketDecoded = { packet ->
                _incomingPackets.tryEmit(packet)
            }
        )

        wifiDirectManager = WifiDirectManager(
            context = this,
            onPeersChanged = {
                bleMeshManager.triggerImmediateSync()
            }
        )
    }

    fun startMeshRadios() {
        val settings = preferencesStore.loadSettings()
        meshRouter.repeaterEnabled = settings.repeaterEnabled
        meshRouter.updateRelaySpaceLimitBytes(settings.relayStorageMb.toLong() * 1024L * 1024L)
        bleMeshManager.start()
        if (settings.wifiDirectEnabled) {
            wifiDirectManager.start()
        } else {
            wifiDirectManager.stop()
        }
    }

    fun stopMeshRadios() {
        bleMeshManager.stop()
        wifiDirectManager.stop()
    }
}
