package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.i18n.AppLang
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.stringsFor

private val LightColorScheme = lightColorScheme(
    primary = DeepNavy,
    onPrimary = Color.White,
    primaryContainer = IndustrialBlueSoft,
    onPrimaryContainer = DeepNavy,
    secondary = IndustrialBlue,
    onSecondary = Color.White,
    secondaryContainer = ElectricCyanSoft,
    onSecondaryContainer = DeepNavy,
    tertiary = ElectricCyan,
    onTertiary = DeepNavy,
    background = WarmWhite,
    onBackground = MainText,
    surface = SurfaceWhite,
    onSurface = MainText,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = SecondaryText,
    outline = BorderSlate,
    outlineVariant = BorderStrong,
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorRedSoft,
    onErrorContainer = ErrorRed
)

private val DarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = DeepNavy,
    primaryContainer = DarkSurfaceVariant,
    onPrimaryContainer = DarkMainText,
    secondary = IndustrialBlue,
    onSecondary = Color.White,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = ElectricCyan,
    tertiary = ElectricCyan,
    onTertiary = DeepNavy,
    background = DarkBackground,
    onBackground = DarkMainText,
    surface = DarkSurface,
    onSurface = DarkMainText,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkSecondaryText,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = ErrorRed,
    onError = Color.White
)

val LocalAppLang = staticCompositionLocalOf { AppLang.FA }
val LocalAppStrings = staticCompositionLocalOf { stringsFor(AppLang.FA) }

@Composable
fun AutoWireTheme(
    lang: AppLang = AppLang.FA,
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val layoutDirection = if (lang == AppLang.FA) LayoutDirection.Rtl else LayoutDirection.Ltr
    val typography = buildAppTypography(isPersian = lang == AppLang.FA)
    val strings = stringsFor(lang)

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalAppLang provides lang,
        LocalAppStrings provides strings
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = AppShapes,
            content = content
        )
    }
}
