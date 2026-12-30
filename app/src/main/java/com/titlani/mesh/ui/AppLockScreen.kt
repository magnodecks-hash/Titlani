package com.titlani.mesh.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titlani.mesh.R
import com.titlani.mesh.ui.theme.AmberImportant
import com.titlani.mesh.ui.theme.DangerRed
import com.titlani.mesh.ui.theme.NeonBlue
import com.titlani.mesh.ui.theme.ObsidianBg
import com.titlani.mesh.ui.theme.SlateBorder
import com.titlani.mesh.ui.theme.SlateCard
import com.titlani.mesh.ui.theme.SlateElevated
import com.titlani.mesh.ui.theme.TextPrimary
import com.titlani.mesh.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * Pantalla completa de bloqueo numerico (PIN de 4 a 8 digitos) para Titlani.
 * Incluye sacudida ligera en los puntos si el PIN es incorrecto.
 */
@Composable
fun AppLockScreen(
    expectedLength: Int,
    strings: AppStrings,
    onVerifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit
) {
    var entered by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            val pattern = listOf(-14f, 14f, -10f, 10f, -5f, 0f)
            for (target in pattern) {
                shakeOffset.animateTo(target, animationSpec = tween(durationMillis = 36))
            }
        }
    }

    fun triggerWrongPin() {
        showError = true
        entered = ""
        shakeTrigger++
    }

    fun submitDigit(d: String) {
        if (entered.length >= 8) return
        val next = entered + d
        entered = next
        showError = false
        if (next.length == expectedLength) {
            if (onVerifyPin(next)) {
                onUnlocked()
            } else {
                triggerWrongPin()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 24.dp)
        ) {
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
                text = strings.appLockLockedTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = strings.appLockEnterPinHint,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            val dotCount = expectedLength.coerceIn(4, 8)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
            ) {
                for (i in 0 until dotCount) {
                    val filled = i < entered.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) NeonBlue else SlateElevated)
                            .border(
                                1.5.dp,
                                if (showError) DangerRed else if (filled) NeonBlue else SlateBorder,
                                CircleShape
                            )
                    )
                }
            }

            if (showError) {
                Text(
                    text = strings.appLockWrongPin,
                    style = MaterialTheme.typography.bodySmall,
                    color = DangerRed,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Spacer(modifier = Modifier.height(18.dp))
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 16.dp)
        ) {
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("C", "0", "⌫")
            )
            for (row in rows) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (key in row) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .background(if (key == "C" || key == "⌫") SlateCard else SlateElevated)
                                .border(
                                    1.2.dp,
                                    if (key == "C" || key == "⌫") SlateBorder else NeonBlue.copy(alpha = 0.45f),
                                    CircleShape
                                )
                                .clickable {
                                    when (key) {
                                        "C" -> {
                                            entered = ""
                                            showError = false
                                        }
                                        "⌫" -> {
                                            if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                            showError = false
                                        }
                                        else -> submitDigit(key)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = key,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (key == "C" || key == "⌫") NeonBlue else TextPrimary
                            )
                        }
                    }
                }
            }

            if (entered.length >= 4) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = {
                        if (onVerifyPin(entered)) {
                            onUnlocked()
                        } else {
                            triggerWrongPin()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.appLockUnlockBtn, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

/**
 * Dialogo para crear o cambiar el PIN de 4 a 8 digitos con doble confirmacion y aviso de respaldo.
 */
@Composable
fun AppLockSetupDialog(
    strings: AppStrings,
    onPinConfirmed: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pinFirst by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        title = {
            Text(strings.appLockSetupTitle, color = TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.appLockSetupHint, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Text(
                    text = strings.appLockForgotWarning,
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberImportant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AmberImportant.copy(alpha = 0.12f))
                        .padding(8.dp)
                )
                OutlinedTextField(
                    value = pinFirst,
                    onValueChange = { raw ->
                        pinFirst = raw.filter { it in '0'..'9' }.take(8)
                        errorMsg = null
                    },
                    label = { Text(strings.appLockNewPinLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = titlaniTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pinConfirm,
                    onValueChange = { raw ->
                        pinConfirm = raw.filter { it in '0'..'9' }.take(8)
                        errorMsg = null
                    },
                    label = { Text(strings.appLockConfirmPinLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = titlaniTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, color = DangerRed, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pinFirst.length !in 4..8 -> errorMsg = strings.appLockPinLengthError
                        pinFirst != pinConfirm -> errorMsg = strings.appLockPinMismatchError
                        else -> onPinConfirmed(pinFirst)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
            ) {
                Text(strings.save, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(strings.cancel, color = TextSecondary)
            }
        }
    )
}
