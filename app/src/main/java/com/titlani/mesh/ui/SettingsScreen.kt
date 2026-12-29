package com.titlani.mesh.ui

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.titlani.mesh.R
import com.titlani.mesh.model.AppLanguage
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

@Composable
fun SettingsScreen(
    state: TitlaniUiState,
    strings: AppStrings,
    viewModel: MainViewModel
) {
    val settings = state.settings
    val clipboard = LocalClipboardManager.current
    var showWipeConfirm by remember { mutableStateOf(false) }
    var copiedBackup by remember { mutableStateOf(false) }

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

        // 2. Red Mesh sin internet
        SettingsCard(title = strings.radioSectionTitle) {
            ToggleRow(
                title = strings.repeaterTitle,
                description = strings.repeaterDesc,
                checked = settings.repeaterEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(repeaterEnabled = enabled) } }
            )
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            ToggleRow(
                title = strings.wifiDirectTitle,
                description = strings.wifiDirectDesc,
                checked = settings.wifiDirectEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(wifiDirectEnabled = enabled) } }
            )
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

        // 4. Accesibilidad (ages 5-80)
        SettingsCard(title = strings.accessibilitySectionTitle) {
            ToggleRow(
                title = strings.soundTitle,
                description = strings.soundDesc,
                checked = settings.soundEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(soundEnabled = enabled) } }
            )
            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = 10.dp))
            ToggleRow(
                title = strings.largeTextTitle,
                description = strings.largeTextDesc,
                checked = settings.largeText,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(largeText = enabled) } }
            )
        }

        // 5. Respaldo y emergencia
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
                    color = NeonBlue,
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

        // 6. Acerca de / About — con logo Titlani y credito a Munchi El Travieso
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

            // 3 pilares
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
        }

        Spacer(modifier = Modifier.height(12.dp))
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
