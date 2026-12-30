package com.titlani.mesh

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.titlani.mesh.mesh.MeshEngine
import com.titlani.mesh.mesh.MeshForegroundService
import com.titlani.mesh.ui.AppLockScreen
import com.titlani.mesh.ui.MainViewModel
import com.titlani.mesh.ui.TitlaniRootScreen
import com.titlani.mesh.ui.stringsFor
import com.titlani.mesh.ui.theme.TitlaniTheme

class MainActivity : ComponentActivity() {

    private var hasMeshPermissions by mutableStateOf(false)
    private var isBluetoothEnabled by mutableStateOf(true)
    private var askedOnceThisSession = false
    private var pendingNotificationTarget by mutableStateOf<Pair<String, String>?>(null)

    private var isAppLocked by mutableStateOf(false)
    private var lastBackgroundedElapsedMs: Long = 0L

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshRadioAndPermissionStatus()
        if (hasMeshPermissions) {
            MeshForegroundService.start(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#131B2E")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#131B2E"))
        )
        super.onCreate(savedInstanceState)

        val app = application as TitlaniApp
        val initialSettings = app.preferencesStore.loadSettings()
        if (initialSettings.appLockEnabled && app.preferencesStore.hasAppLockPin()) {
            isAppLocked = true
        }

        extractNotificationTarget(intent)
        refreshRadioAndPermissionStatus()
        if (!hasMeshPermissions && !askedOnceThisSession) {
            askedOnceThisSession = true
            requestMeshPermissions()
        } else if (hasMeshPermissions) {
            MeshForegroundService.start(this)
        }

        setContent {
            val vm: MainViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(pendingNotificationTarget) {
                val target = pendingNotificationTarget ?: return@LaunchedEffect
                when (target.first) {
                    MeshEngine.EXTRA_TYPE_CONTACT -> vm.openContact(target.second)
                    MeshEngine.EXTRA_TYPE_GROUP -> vm.openGroup(target.second)
                }
                pendingNotificationTarget = null
            }

            TitlaniTheme(largeText = state.settings.largeText) {
                if (isAppLocked && state.settings.appLockEnabled && app.preferencesStore.hasAppLockPin()) {
                    AppLockScreen(
                        expectedLength = app.preferencesStore.getAppLockPinLength(),
                        strings = stringsFor(state.settings.language),
                        onVerifyPin = { pin -> app.preferencesStore.verifyAppLockPin(pin) },
                        onUnlocked = { isAppLocked = false }
                    )
                } else {
                    TitlaniRootScreen(
                        state = state,
                        viewModel = vm,
                        hasMeshPermissions = hasMeshPermissions,
                        isBluetoothEnabled = isBluetoothEnabled,
                        onRequestMeshPermissions = { requestMeshPermissionsOrOpenSettings() },
                        onTurnOnBluetooth = { openBluetoothSettings() },
                        onOpenBatterySettings = { openBatterySettings() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractNotificationTarget(intent)
    }

    override fun onStart() {
        super.onStart()
        val app = application as? TitlaniApp
        app?.bleMeshManager?.setForegroundMode(true)

        if (app != null && lastBackgroundedElapsedMs > 0L) {
            val settings = app.preferencesStore.loadSettings()
            if (settings.appLockEnabled && app.preferencesStore.hasAppLockPin()) {
                val elapsedMs = SystemClock.elapsedRealtime() - lastBackgroundedElapsedMs
                val thresholdMs = settings.appLockTimeoutSec.toLong() * 1_000L
                if (elapsedMs >= thresholdMs) {
                    isAppLocked = true
                }
            }
            lastBackgroundedElapsedMs = 0L
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRadioAndPermissionStatus()
        if (hasMeshPermissions) {
            MeshForegroundService.start(this)
        }
    }

    override fun onStop() {
        super.onStop()
        val app = application as? TitlaniApp
        app?.bleMeshManager?.setForegroundMode(false)
        app?.meshEngine?.activeConversationId = null
        lastBackgroundedElapsedMs = SystemClock.elapsedRealtime()
    }

    private fun extractNotificationTarget(intent: Intent?) {
        val type = intent?.getStringExtra(MeshEngine.EXTRA_OPEN_TYPE) ?: return
        val id = intent.getStringExtra(MeshEngine.EXTRA_OPEN_ID) ?: return
        if (type.isNotEmpty() && id.isNotEmpty()) {
            pendingNotificationTarget = type to id
        }
    }

    private fun requiredMeshPermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
            add(Manifest.permission.POST_NOTIFICATIONS)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun missingMeshPermissions(): List<String> = requiredMeshPermissions().filter { perm ->
        ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED
    }

    private fun refreshRadioAndPermissionStatus() {
        val missingCore = missingMeshPermissions().filter { perm ->
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                (perm != Manifest.permission.POST_NOTIFICATIONS &&
                    perm != Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        hasMeshPermissions = missingCore.isEmpty()

        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
        isBluetoothEnabled = adapter == null || runCatching { adapter.isEnabled }.getOrDefault(false)
    }

    private fun requestMeshPermissions() {
        val needed = missingMeshPermissions()
        if (needed.isEmpty()) {
            refreshRadioAndPermissionStatus()
            MeshForegroundService.start(this)
        } else {
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }

    private fun requestMeshPermissionsOrOpenSettings() {
        val needed = missingMeshPermissions()
        if (needed.isEmpty()) {
            refreshRadioAndPermissionStatus()
            MeshForegroundService.start(this)
            return
        }
        val shouldShowRationale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            needed.any { shouldShowRequestPermissionRationale(it) }
        if (shouldShowRationale || !askedOnceThisSession) {
            askedOnceThisSession = true
            permissionsLauncher.launch(needed.toTypedArray())
        } else {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            runCatching { startActivity(intent) }
        }
    }

    private fun openBluetoothSettings() {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        runCatching { startActivity(intent) }
    }

    private fun openBatterySettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
        }
        runCatching { startActivity(intent) }
    }
}
