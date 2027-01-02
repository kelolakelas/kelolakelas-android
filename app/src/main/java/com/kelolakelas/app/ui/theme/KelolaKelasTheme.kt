package com.kelolakelas.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object KelolaKelasColors {
    val BrandLime = Color(0xFFD9F25B)
    val BrandLimeBorder = Color(0xFFB8C746)
    val ForestInk = Color(0xFF17231F)
    val ForestInkMuted = Color(0xFF24352F)
    val OliveText = Color(0xFF486022)
    val OliveStatus = Color(0xFF6E8C22)

    val LightCanvas = Color(0xFFF8F7F3)
    val LightSurface = Color(0xFFFFFFFF)
    val LightMuted = Color(0xFFF4F6EF)
    val LightActiveTint = Color(0xFFEEF3DD)
    val LightBorder = Color(0xFFDFE3D7)
    val LightSecondaryText = Color(0xFF52615B)

    val DarkCanvas = Color(0xFF0F1613)
    val DarkSurface = Color(0xFF141F1B)
    val DarkActive = Color(0xFF22352B)
    val DarkBorder = Color(0xFF24342D)
    val DarkPrimaryText = Color(0xFFF2F5F1)
    val DarkSecondaryText = Color(0xFFB4C4BC)

    val SuccessBg = Color(0xFFE9F5DF)
    val SuccessText = Color(0xFF356318)
    val WarningBg = Color(0xFFFFF3CA)
    val WarningText = Color(0xFF76520B)
    val DangerBg = Color(0xFFFDE8E7)
    val DangerText = Color(0xFFB42318)
}

private val LightColors = lightColorScheme(
    primary = KelolaKelasColors.ForestInk,
    onPrimary = Color.White,
    primaryContainer = KelolaKelasColors.LightActiveTint,
    onPrimaryContainer = KelolaKelasColors.OliveText,
    secondary = KelolaKelasColors.OliveText,
    onSecondary = Color.White,
    secondaryContainer = KelolaKelasColors.BrandLime,
    onSecondaryContainer = KelolaKelasColors.ForestInk,
    background = KelolaKelasColors.LightCanvas,
    onBackground = KelolaKelasColors.ForestInk,
    surface = KelolaKelasColors.LightSurface,
    onSurface = KelolaKelasColors.ForestInk,
    surfaceVariant = KelolaKelasColors.LightMuted,
    onSurfaceVariant = KelolaKelasColors.LightSecondaryText,
    outline = KelolaKelasColors.LightBorder,
    error = KelolaKelasColors.DangerText,
    onError = Color.White,
    errorContainer = KelolaKelasColors.DangerBg,
    onErrorContainer = KelolaKelasColors.DangerText,
)

private val DarkColors = darkColorScheme(
    primary = KelolaKelasColors.BrandLime,
    onPrimary = KelolaKelasColors.ForestInk,
    primaryContainer = KelolaKelasColors.DarkActive,
    onPrimaryContainer = KelolaKelasColors.BrandLime,
    secondary = KelolaKelasColors.BrandLime,
    onSecondary = KelolaKelasColors.ForestInk,
    background = KelolaKelasColors.DarkCanvas,
    onBackground = KelolaKelasColors.DarkPrimaryText,
    surface = KelolaKelasColors.DarkSurface,
    onSurface = KelolaKelasColors.DarkPrimaryText,
    surfaceVariant = KelolaKelasColors.DarkActive,
    onSurfaceVariant = KelolaKelasColors.DarkSecondaryText,
    outline = KelolaKelasColors.DarkBorder,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF531B16),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun KelolaKelasTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
