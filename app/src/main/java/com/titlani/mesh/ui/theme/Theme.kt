package com.titlani.mesh.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val ObsidianBg = Color(0xFF0A0E17)
val SlateCard = Color(0xFF131B2E)
val SlateElevated = Color(0xFF1B263F)
val SlateBorder = Color(0xFF243252)
val NeonBlue = Color(0xFF00D4FF)
val NeonBlueSoft = Color(0xFF38BDF8)
val NeonGlowBg = Color(0x1F00D4FF)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val EmeraldOk = Color(0xFF10B981)
val AmberImportant = Color(0xFFF59E0B)
val DangerRed = Color(0xFFF43F5E)

private val TitlaniDarkColors = darkColorScheme(
    primary = NeonBlue,
    onPrimary = ObsidianBg,
    secondary = NeonBlueSoft,
    onSecondary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateCard,
    onSurface = TextPrimary,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondary,
    outline = SlateBorder,
    error = DangerRed,
    onError = Color.White
)

@Composable
fun TitlaniTheme(
    largeText: Boolean = false,
    content: @Composable () -> Unit
) {
    val scale = if (largeText) 1.18f else 1.0f
    val typography = Typography(
        headlineSmall = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = (22f * scale).sp,
            lineHeight = (28f * scale).sp,
            color = TextPrimary
        ),
        titleLarge = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = (20f * scale).sp,
            lineHeight = (26f * scale).sp,
            color = TextPrimary
        ),
        titleMedium = TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = (16f * scale).sp,
            lineHeight = (22f * scale).sp,
            color = TextPrimary
        ),
        bodyLarge = TextStyle(
            fontWeight = FontWeight.Normal,
            fontSize = (15f * scale).sp,
            lineHeight = (22f * scale).sp,
            color = TextPrimary
        ),
        bodyMedium = TextStyle(
            fontWeight = FontWeight.Normal,
            fontSize = (14f * scale).sp,
            lineHeight = (20f * scale).sp,
            color = TextPrimary
        ),
        bodySmall = TextStyle(
            fontWeight = FontWeight.Normal,
            fontSize = (12f * scale).sp,
            lineHeight = (17f * scale).sp,
            color = TextSecondary
        ),
        labelLarge = TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = (14f * scale).sp,
            lineHeight = (18f * scale).sp
        ),
        labelSmall = TextStyle(
            fontWeight = FontWeight.Medium,
            fontSize = (11f * scale).sp,
            lineHeight = (14f * scale).sp
        )
    )

    MaterialTheme(
        colorScheme = TitlaniDarkColors,
        typography = typography,
        content = content
    )
}
