// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cng605568art.browser.settings.BrowserSettings
import io.github.cng605568art.browser.settings.ThemeMode

private val LightNeutral = lightColorScheme(
    primary = Color(0xFFC2550E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE1CF),
    onPrimaryContainer = Color(0xFF3A1700),
    secondary = Color(0xFF4A4D55),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8E9EE),
    onSecondaryContainer = Color(0xFF1A1B1E),
    tertiary = Color(0xFF4A4D55),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF1A1B1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1B1E),
    surfaceVariant = Color(0xFFEEEFF2),
    onSurfaceVariant = Color(0xFF5B5E66),
    surfaceTint = Color(0xFFFFFFFF),
    inverseSurface = Color(0xFF2A2B30),
    inverseOnSurface = Color(0xFFF2F2F4),
    inversePrimary = Color(0xFFFF9A52),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF8C8F96),
    outlineVariant = Color(0xFFE2E3E7),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE5E5E9),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F8),
    surfaceContainer = Color(0xFFF2F2F4),
    surfaceContainerHigh = Color(0xFFECECEF),
    surfaceContainerHighest = Color(0xFFE5E5E9),
)

private val DarkNeutral = darkColorScheme(
    primary = Color(0xFFFF9A52),
    onPrimary = Color(0xFF2B1300),
    primaryContainer = Color(0xFF4A2408),
    onPrimaryContainer = Color(0xFFFFDCC6),
    secondary = Color(0xFFC4C6CC),
    onSecondary = Color(0xFF1E1F23),
    secondaryContainer = Color(0xFF2D2F34),
    onSecondaryContainer = Color(0xFFE3E4E8),
    tertiary = Color(0xFFC4C6CC),
    onTertiary = Color(0xFF1E1F23),
    background = Color(0xFF111214),
    onBackground = Color(0xFFE8E8EA),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE8E8EA),
    surfaceVariant = Color(0xFF26282C),
    onSurfaceVariant = Color(0xFFA1A3A9),
    surfaceTint = Color(0xFF111214),
    inverseSurface = Color(0xFFE8E8EA),
    inverseOnSurface = Color(0xFF1A1B1E),
    inversePrimary = Color(0xFFC2550E),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF2A0000),
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF6A6D74),
    outlineVariant = Color(0xFF2A2C31),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2B30),
    surfaceDim = Color(0xFF111214),
    surfaceContainerLowest = Color(0xFF0B0C0D),
    surfaceContainerLow = Color(0xFF16171A),
    surfaceContainer = Color(0xFF1A1B1E),
    surfaceContainerHigh = Color(0xFF222327),
    surfaceContainerHighest = Color(0xFF2A2B30),
)

/** OLED: every large surface is #000000 so those pixels stay switched off. */
private fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceTint = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0B),
    surfaceContainer = Color(0xFF0F0F11),
    surfaceContainerHigh = Color(0xFF17181A),
    surfaceContainerHighest = Color(0xFF1F2023),
    surfaceVariant = Color(0xFF1A1B1E),
    outlineVariant = Color(0xFF222327),
)

/** Takes only the accent from a Material You scheme; surfaces stay neutral grey. */
private fun ColorScheme.withAccentFrom(dynamic: ColorScheme): ColorScheme = copy(
    primary = dynamic.primary,
    onPrimary = dynamic.onPrimary,
    primaryContainer = dynamic.primaryContainer,
    onPrimaryContainer = dynamic.onPrimaryContainer,
    inversePrimary = dynamic.inversePrimary,
)

private val CompactShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

private val BaseTypography = Typography()

private val DenseTypography = BaseTypography.copy(
    titleLarge = BaseTypography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = BaseTypography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = BaseTypography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
    bodySmall = BaseTypography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = BaseTypography.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = BaseTypography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = BaseTypography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
)

/** Monospace-free, tight style for the address bar text. */
val AddressTextStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)

@Composable
fun isDarkTheme(settings: BrowserSettings): Boolean = when (settings.theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun BrowserTheme(settings: BrowserSettings, content: @Composable () -> Unit) {
    val dark = isDarkTheme(settings)
    val context = LocalContext.current
    var scheme = if (dark) DarkNeutral else LightNeutral
    if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        scheme = scheme.withAccentFrom(if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context))
    }
    if (dark && settings.pureBlackDarkTheme) scheme = scheme.pureBlack()
    MaterialTheme(colorScheme = scheme, typography = DenseTypography, shapes = CompactShapes, content = content)
}
