package com.titlani.mesh.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titlani.mesh.qr.QrGenerator
import com.titlani.mesh.ui.theme.AmberImportant
import com.titlani.mesh.ui.theme.EmeraldOk
import com.titlani.mesh.ui.theme.NeonBlue
import com.titlani.mesh.ui.theme.ObsidianBg
import com.titlani.mesh.ui.theme.SlateBorder
import com.titlani.mesh.ui.theme.SlateCard
import com.titlani.mesh.ui.theme.SlateElevated
import com.titlani.mesh.ui.theme.TextPrimary
import com.titlani.mesh.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun MyIdScreen(
    state: TitlaniUiState,
    strings: AppStrings,
    viewModel: MainViewModel
) {
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    var nameDraft by remember(state.identity.displayName) { mutableStateOf(state.identity.displayName) }
    var nameJustSaved by remember { mutableStateOf(false) }
    var showPrivateKey by remember { mutableStateOf(false) }
    var copiedDirect by remember { mutableStateOf(false) }
    var copiedPrivate by remember { mutableStateOf(false) }

    LaunchedEffect(nameJustSaved) {
        if (nameJustSaved) {
            delay(2_000L)
            nameJustSaved = false
        }
    }
    LaunchedEffect(copiedDirect) {
        if (copiedDirect) {
            delay(2_200L)
            copiedDirect = false
        }
    }
    LaunchedEffect(copiedPrivate) {
        if (copiedPrivate) {
            delay(2_200L)
            copiedPrivate = false
        }
    }

    val saveBtnColor by animateColorAsState(
        targetValue = if (nameJustSaved) EmeraldOk else NeonBlue,
        animationSpec = tween(durationMillis = 200),
        label = "saveNameBtnColor"
    )
    val copyDirectColor by animateColorAsState(
        targetValue = if (copiedDirect) EmeraldOk else NeonBlue,
        animationSpec = tween(durationMillis = 200),
        label = "copyDirectBtnColor"
    )

    val qrBitmap = remember(state.identity.directKey) {
        QrGenerator.generateBitmap(state.identity.directKey, 560)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(strings.myIdentityTitle, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
        Text(strings.myIdentitySubtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)

        // Nombre visible editable con confirmacion visual inmediata
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SlateCard)
                .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(strings.visibleNameLabel, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(strings.visibleNameHint, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = {
                        nameDraft = it
                        nameJustSaved = false
                    },
                    singleLine = true,
                    colors = titlaniTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        viewModel.updateDisplayName(nameDraft)
                        nameJustSaved = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = saveBtnColor, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (nameJustSaved) strings.savedShort else strings.save,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // QR y Llave directa publica
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SlateCard)
                .border(1.dp, NeonBlue.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(strings.directKeySectionTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(strings.directKeyPrivacyNote, style = MaterialTheme.typography.bodySmall, color = TextSecondary)

            if (qrBitmap != null) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "Direct Key QR",
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(2.dp, NeonBlue, RoundedCornerShape(16.dp))
                )
            }

            Text(
                text = state.identity.shortId,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = NeonBlue
            )

            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(state.identity.directKey))
                    copiedDirect = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = copyDirectColor, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (copiedDirect) strings.copied else strings.copyDirectKey, fontWeight = FontWeight.Bold)
            }
        }

        // Llave privada oculta por defecto
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SlateCard)
                .border(1.dp, AmberImportant.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(strings.privateKeySectionTitle, style = MaterialTheme.typography.titleMedium, color = AmberImportant)
            Text(strings.privateKeyWarning, style = MaterialTheme.typography.bodySmall, color = TextSecondary)

            Text(
                text = if (showPrivateKey) state.identity.privateBackupKey else "••••••••••••••••••••••••••••••••••••••••",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = TextPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SlateElevated)
                    .padding(12.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { showPrivateKey = !showPrivateKey },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        if (showPrivateKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = null,
                        tint = NeonBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (showPrivateKey) strings.hideKey else strings.showKey, color = NeonBlue)
                }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(state.identity.privateBackupKey))
                        copiedPrivate = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (copiedPrivate) strings.copied else strings.copyBackup,
                        color = if (copiedPrivate) EmeraldOk else AmberImportant
                    )
                }
            }
        }

        // Acceso rapido a modo repetidor
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SlateCard)
                .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(strings.quickRepeaterTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(strings.quickRepeaterDesc, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = state.settings.repeaterEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(repeaterEnabled = enabled) } },
                colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = NeonBlue)
            )
        }
    }
}
