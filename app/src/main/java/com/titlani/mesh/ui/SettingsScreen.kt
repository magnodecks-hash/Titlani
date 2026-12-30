package com.titlani.mesh.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.titlani.mesh.R
import com.titlani.mesh.model.AppLanguage
import com.titlani.mesh.qr.QrGenerator
import com.titlani.mesh.qr.QrScannerDialogContent
import com.titlani.mesh.ui.theme.AmberImportant
import com.titlani.mesh.ui.theme.DangerRed
import com.titlani.mesh.ui.theme.EmeraldOk
import com.titlani.mesh.ui.theme.NeonBlue
import com.titlani.mesh.ui.theme.NeonGlowBg
import com.titlani.mesh.ui.theme.ObsidianBg
import com.titlani.mesh.ui.theme.SlateBorder
import com.titlani.mesh.ui.theme.SlateCard
import com.titlani.mesh.ui.theme.SlateElevated
import com.titlani.mesh.ui.theme.TextPrimary
import com.titlani.mesh.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    state: TitlaniUiState,
    strings: AppStrings,
    viewModel: MainViewModel,
    onOpenBatterySettings: () -> Unit = {}
) {
    val settings = state.settings
    val clipboard = LocalClipboardManager.current
    var showWipeConfirm by remember { mutableStateOf(false) }
    var copiedBackup by remember { mutableStateOf(false) }
    var showAboutDetails by remember { mutableStateOf(false) }
    var showSupportModal by remember { mutableStateOf(false) }
    var showDiscoveryDialog by remember { mutableStateOf(false) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showRestoreQrScanner by remember { mutableStateOf(false) }
    var restoreKeyInput by remember { mutableStateOf("") }
    var restoreError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedBackup) {
        if (copiedBackup) {
            delay(2_200L)
            copiedBackup = false
        }
    }

    val isDiscoverable = state.discoverableRemainingSec > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(strings.settingsTitle, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)

        // 1. Selector de idioma (Español / English)
        SettingsCard(title = strings.languageSectionTitle) {
            Text(strings.languageDesc, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SelectableChipButton(
                    label = "Español",
                    selected = settings.language == AppLanguage.ES,
                    onClick = { viewModel.setLanguage(AppLanguage.ES) },
                    modifier = Modifier.weight(1f)
                )
                SelectableChipButton(
                    label = "English",
                    selected = settings.language == AppLanguage.EN,
                    onClick = { viewModel.setLanguage(AppLanguage.EN) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Red Mesh sin internet (BLE + Puente Clasico Titlani-Lite + Wi-Fi Direct opcional)
        SettingsCard(title = strings.radioSectionTitle) {
            ToggleRow(
                title = strings.repeaterTitle,
                description = strings.repeaterDesc,
                checked = settings.repeaterEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(repeaterEnabled = enabled) } }
            )
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            ToggleRow(
                title = strings.classicBridgeTitle,
                description = strings.classicBridgeDesc,
                checked = settings.classicBridgeEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(classicBridgeEnabled = enabled) } }
            )
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            ToggleRow(
                title = strings.wifiDirectTitle,
                description = strings.wifiDirectDesc,
                checked = settings.wifiDirectEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(wifiDirectEnabled = enabled) } }
            )
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            ToggleRow(
                title = strings.beDiscoverableTitle,
                description = if (isDiscoverable) {
                    strings.discoverableCountdown(state.discoverableRemainingSec)
                } else {
                    strings.beDiscoverableDesc
                },
                checked = isDiscoverable,
                onCheckedChange = { viewModel.setDiscoverable(it) }
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showDiscoveryDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.BluetoothSearching, contentDescription = null, tint = NeonBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.discoverNearbyTitle, color = NeonBlue, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenBatterySettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(strings.batteryUnrestrictedBtn, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            Text(strings.maxHopsTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(strings.maxHopsDesc, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 25, 50).forEach { hops ->
                    SelectableChipButton(
                        label = strings.hopsOption(hops),
                        selected = settings.maxHops == hops,
                        onClick = { viewModel.updateSettings { it.copy(maxHops = hops) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Espacio y entrega (SIN caducidad por tiempo)
        SettingsCard(title = strings.storageSectionTitle) {
            Text(strings.relaySpaceTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(strings.relaySpaceDesc, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20, 50, 100).forEach { mb ->
                    SelectableChipButton(
                        label = "$mb MB",
                        selected = settings.relayStorageMb == mb,
                        onClick = { viewModel.updateSettings { it.copy(relayStorageMb = mb) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = strings.noExpirationBadge,
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldOk,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(EmeraldOk.copy(alpha = 0.12f))
                    .padding(10.dp)
            )
        }

        // 4. Bloqueo de aplicacion (App Lock: PIN 4-8 digitos + temporizador)
        SettingsCard(title = strings.appLockSectionTitle) {
            ToggleRow(
                title = strings.appLockToggleTitle,
                description = strings.appLockToggleDesc,
                checked = settings.appLockEnabled,
                onCheckedChange = { wantEnable ->
                    if (wantEnable) {
                        showPinSetupDialog = true
                    } else {
                        viewModel.disableAppLock()
                    }
                }
            )
            AnimatedVisibility(
                visible = settings.appLockEnabled,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
            ) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showPinSetupDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.appLockChangePinBtn, color = NeonBlue, fontWeight = FontWeight.Bold)
                    }
                    HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
                    Text(strings.appLockTimeoutTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectableChipButton(
                            label = strings.appLockImmediate,
                            selected = settings.appLockTimeoutSec == 0,
                            onClick = { viewModel.updateSettings { it.copy(appLockTimeoutSec = 0) } },
                            modifier = Modifier.weight(1f)
                        )
                        SelectableChipButton(
                            label = strings.appLockSeconds(5),
                            selected = settings.appLockTimeoutSec == 5,
                            onClick = { viewModel.updateSettings { it.copy(appLockTimeoutSec = 5) } },
                            modifier = Modifier.weight(1f)
                        )
                        SelectableChipButton(
                            label = strings.appLockSeconds(10),
                            selected = settings.appLockTimeoutSec == 10,
                            onClick = { viewModel.updateSettings { it.copy(appLockTimeoutSec = 10) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectableChipButton(
                            label = strings.appLockSeconds(30),
                            selected = settings.appLockTimeoutSec == 30,
                            onClick = { viewModel.updateSettings { it.copy(appLockTimeoutSec = 30) } },
                            modifier = Modifier.weight(1f)
                        )
                        SelectableChipButton(
                            label = strings.appLockOneMinute,
                            selected = settings.appLockTimeoutSec == 60,
                            onClick = { viewModel.updateSettings { it.copy(appLockTimeoutSec = 60) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 5. Accesibilidad y notificaciones
        SettingsCard(title = strings.accessibilitySectionTitle) {
            ToggleRow(
                title = strings.soundTitle,
                description = strings.soundDesc,
                checked = settings.soundEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(soundEnabled = enabled) } }
            )
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            ToggleRow(
                title = strings.notifPreviewTitle,
                description = strings.notifPreviewDesc,
                checked = settings.notificationPreview,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(notificationPreview = enabled) } }
            )
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            ToggleRow(
                title = strings.largeTextTitle,
                description = strings.largeTextDesc,
                checked = settings.largeText,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(largeText = enabled) } }
            )
        }

        // 6. Respaldo, restauracion y emergencia
        SettingsCard(title = strings.securitySectionTitle) {
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(state.identity.privateBackupKey))
                    copiedBackup = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (copiedBackup) strings.copied else strings.copyPrivateBackupBtn,
                    color = if (copiedBackup) EmeraldOk else NeonBlue,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    restoreKeyInput = ""
                    restoreError = null
                    showRestoreDialog = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings.restoreIdentityBtn,
                    color = AmberImportant,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { showWipeConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(strings.wipeAllBtn, fontWeight = FontWeight.Bold)
            }
        }

        // 7. Acerca de / About — vista compacta con Leer mas / Cerrar animado + Apoyar este proyecto
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(SlateCard)
                .border(1.2.dp, NeonBlue.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = strings.aboutSectionTitle.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = NeonBlue,
                fontWeight = FontWeight.ExtraBold
            )

            Image(
                painter = painterResource(id = R.drawable.titlani_logo),
                contentDescription = strings.appName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.5.dp, NeonBlue, RoundedCornerShape(18.dp))
            )

            Text(
                text = strings.appName,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = strings.aboutVersionLine,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )

            Text(
                text = strings.aboutDescription,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(strings.pillarEncrypted, strings.pillarAnonymous, strings.pillarOffline).forEach { badge ->
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = NeonBlue,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(NeonGlowBg)
                            .border(1.dp, NeonBlue.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(vertical = 6.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = showAboutDetails,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SlateElevated)
                        .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.aboutTechTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = NeonBlue,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = strings.aboutTechBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
            }

            OutlinedButton(
                onClick = { showAboutDetails = !showAboutDetails },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (showAboutDetails) strings.close else strings.readMore,
                    color = NeonBlue,
                    fontWeight = FontWeight.Bold
                )
            }

            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = strings.createdByLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Text(
                text = strings.creatorName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = NeonBlue
            )

            Spacer(modifier = Modifier.height(2.dp))
            Button(
                onClick = { showSupportModal = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberImportant.copy(alpha = 0.18f),
                    contentColor = AmberImportant
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, AmberImportant.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            ) {
                Text(strings.supportProjectBtn, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            containerColor = SlateCard,
            title = { Text(strings.restoreIdentityTitle, color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.restoreIdentityHint, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    OutlinedButton(
                        onClick = {
                            showRestoreDialog = false
                            showRestoreQrScanner = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = NeonBlue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.scanQrWithCamera, color = NeonBlue, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = restoreKeyInput,
                        onValueChange = {
                            restoreKeyInput = it
                            restoreError = null
                        },
                        label = { Text(strings.restoreIdentityKeyLabel) },
                        maxLines = 3,
                        colors = titlaniTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (restoreError != null) {
                        Text(restoreError!!, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.restoreIdentityFromBackup(restoreKeyInput)) {
                            showRestoreDialog = false
                        } else {
                            restoreError = strings.restoreIdentityInvalid
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(strings.save, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showRestoreDialog = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showRestoreQrScanner) {
        Dialog(onDismissRequest = { showRestoreQrScanner = false }) {
            QrScannerDialogContent(
                title = strings.scanBackupQrTitle,
                hint = strings.scanBackupQrHint,
                permissionRationale = strings.cameraPermissionRationale,
                grantPermissionLabel = strings.grantCameraPermission,
                cancelLabel = strings.cancel,
                onQrScanned = { scanned ->
                    showRestoreQrScanner = false
                    if (!viewModel.restoreIdentityFromBackup(scanned)) {
                        restoreKeyInput = scanned.trim()
                        restoreError = strings.restoreIdentityInvalid
                        showRestoreDialog = true
                    }
                },
                onDismiss = {
                    showRestoreQrScanner = false
                    showRestoreDialog = true
                }
            )
        }
    }

    if (showPinSetupDialog) {
        AppLockSetupDialog(
            strings = strings,
            onPinConfirmed = { pin ->
                viewModel.setAppLockPin(pin)
                showPinSetupDialog = false
            },
            onDismiss = { showPinSetupDialog = false }
        )
    }

    if (showDiscoveryDialog) {
        CameraFreeDiscoveryDialog(
            state = state,
            strings = strings,
            viewModel = viewModel,
            onDismiss = { showDiscoveryDialog = false }
        )
    }

    if (showSupportModal) {
        val btcQr = remember {
            QrGenerator.generateBitmap("bitcoin:$TITLANI_BITCOIN_ADDRESS", 520)
        }
        AlertDialog(
            onDismissRequest = { showSupportModal = false },
            containerColor = SlateCard,
            title = {
                Text(strings.supportModalTitle, color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.supportModalBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (btcQr != null) {
                        Image(
                            bitmap = btcQr.asImageBitmap(),
                            contentDescription = "Bitcoin QR",
                            modifier = Modifier
                                .size(190.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(2.dp, NeonBlue, RoundedCornerShape(14.dp))
                        )
                    }
                    Text(
                        text = strings.bitcoinAddressLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = TITLANI_BITCOIN_ADDRESS,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = NeonBlue,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SlateElevated)
                            .padding(10.dp)
                    )
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(TITLANI_BITCOIN_ADDRESS))
                            viewModel.showToast(strings.bitcoinCopiedToast)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.copyBitcoinBtn, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { showSupportModal = false }) {
                    Text(strings.close, color = TextSecondary)
                }
            }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            containerColor = SlateCard,
            title = { Text(strings.wipeConfirmTitle, color = DangerRed, fontWeight = FontWeight.Bold) },
            text = { Text(strings.wipeConfirmBody, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.wipeEverything()
                        showWipeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) {
                    Text(strings.wipeConfirmAction, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showWipeConfirm = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SlateCard)
            .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = NeonBlue,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = NeonBlue)
        )
    }
}

@Composable
private fun SelectableChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
        color = if (selected) ObsidianBg else TextPrimary,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) NeonBlue else SlateElevated)
            .border(1.dp, if (selected) NeonBlue else SlateBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp)
    )
}
