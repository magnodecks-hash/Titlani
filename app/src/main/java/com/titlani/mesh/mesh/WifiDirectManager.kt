package com.titlani.mesh.mesh

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Descubrimiento local por Wi-Fi Direct (sin internet, sin router, sin SIM).
 * Complementa Bluetooth LE para detectar telefonos con mayor alcance (~100-150m).
 */
class WifiDirectManager(
    private val context: Context,
    private val onPeersChanged: () -> Unit = {}
) {
    private val manager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private var registered = false

    private val _wifiPeersCount = MutableStateFlow(0)
    val wifiPeersCount: StateFlow<Int> = _wifiPeersCount

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION) {
                val mgr = manager ?: return
                val ch = channel ?: return
                runCatching {
                    mgr.requestPeers(ch) { peerList ->
                        val count = peerList?.deviceList?.size ?: 0
                        _wifiPeersCount.value = count
                        if (count > 0) {
                            onPeersChanged()
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val mgr = manager ?: return
        if (registered) return
        channel = runCatching { mgr.initialize(context, Looper.getMainLooper(), null) }.getOrNull()
        val ch = channel ?: return

        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            registered = true
        }
        discoverPeers()
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers() {
        val mgr = manager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {}
                override fun onFailure(reason: Int) {}
            })
        }
    }

    fun stop() {
        if (registered) {
            runCatching { context.unregisterReceiver(receiver) }
            registered = false
        }
        _wifiPeersCount.value = 0
    }
}
