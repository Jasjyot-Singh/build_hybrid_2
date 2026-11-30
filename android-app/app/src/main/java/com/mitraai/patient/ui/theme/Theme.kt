package com.mitraai.patient.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Light Crisp Medical-Sanctuary Palette (Matching Final 11-Screen Reference UI)
val BgWhite = Color(0xFFFFFFFF)
val BgSoft = Color(0xFFF8FAFC)
val SurfaceGrey = Color(0xFFF2F4F7)
val SurfaceMuted = Color(0xFFE8ECEF)
val SurfaceSoftBlue = Color(0xFFD6E8FA)
val SkyMemoryCard = Color(0xFF7EC4F8)
val CobaltPrimary = Color(0xFF0A56B3)
val AzureSecondary = Color(0xFF1E88E5)
val SosRed = Color(0xFFC81E1E)
val SosSoftPink = Color(0xFFFCE8E8)
val PeachAlert = Color(0xFFFDE8E1)
val PeachText = Color(0xFF9A3412)
val GreenSafe = Color(0xFF15803D)
val GreenSoft = Color(0xFFDCFCE7)
val InkBlack = Color(0xFF111827)
val InkMuted = Color(0xFF4B5563)
val InkLight = Color(0xFF6B7280)
val ViewfinderDark = Color(0xFF2B2D30)
val DividerSubtle = Color(0xFFE5E7EB)

// Compatibility aliases
val NavyBg = BgWhite
val CardBg = SurfaceGrey
val CardElevated = SurfaceSoftBlue
val MitraTeal = CobaltPrimary
val MitraAmber = PeachText
val MitraGreen = GreenSafe
val MitraRed = SosRed
val CreamWhite = InkBlack
val SoftSlate = InkMuted

private val MitraLightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = SurfaceSoftBlue,
    onPrimaryContainer = InkBlack,
    secondary = AzureSecondary,
    onSecondary = Color.White,
    background = BgWhite,
    onBackground = InkBlack,
    surface = SurfaceGrey,
    onSurface = InkBlack,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = InkMuted,
    surfaceContainerHigh = BgWhite,
    outline = InkLight,
    outlineVariant = DividerSubtle,
    error = SosRed,
    errorContainer = SosSoftPink,
    onErrorContainer = SosRed
)

@Composable
fun MitraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MitraLightColorScheme,
        content = content
    )
}
