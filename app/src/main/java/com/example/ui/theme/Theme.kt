package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.data.JournalThemeMode

private val JournalLightColorScheme = lightColorScheme(
    primary = InkSoft,
    onPrimary = WarmPaper,
    primaryContainer = LinenTint,
    onPrimaryContainer = InkCharcoal,
    secondary = Terracotta,
    onSecondary = PurePaper,
    secondaryContainer = TerracottaSoft,
    onSecondaryContainer = InkCharcoal,
    tertiary = SageSaved,
    onTertiary = PurePaper,
    tertiaryContainer = SageSoft,
    onTertiaryContainer = SageSaved,
    background = WarmPaper,
    onBackground = InkCharcoal,
    surface = PurePaper,
    onSurface = InkCharcoal,
    surfaceVariant = LinenTint,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = PurePaper,
    surfaceContainerLow = WarmPaper,
    surfaceContainer = LinenTint,
    surfaceContainerHigh = LinenDeep,
    surfaceContainerHighest = HairlineLight,
    outline = HairlineLight,
    outlineVariant = LinenDeep,
    error = RustError,
    onError = PurePaper,
    errorContainer = RustSoft,
    onErrorContainer = RustError,
)

private val JournalDarkColorScheme = darkColorScheme(
    primary = CreamInk,
    onPrimary = EspressoBg,
    primaryContainer = EspressoHighest,
    onPrimaryContainer = CreamInk,
    secondary = TerracottaDark,
    onSecondary = EspressoBg,
    secondaryContainer = TerracottaDarkSoft,
    onSecondaryContainer = CreamInk,
    tertiary = SageDark,
    onTertiary = EspressoBg,
    tertiaryContainer = SageDarkSoft,
    onTertiaryContainer = SageDark,
    background = EspressoBg,
    onBackground = CreamInk,
    surface = EspressoSurface,
    onSurface = CreamInk,
    surfaceVariant = EspressoElevated,
    onSurfaceVariant = AshMuted,
    surfaceContainerLowest = EspressoBg,
    surfaceContainerLow = EspressoSurface,
    surfaceContainer = EspressoElevated,
    surfaceContainerHigh = EspressoHighest,
    surfaceContainerHighest = HairlineDark,
    outline = HairlineDark,
    outlineVariant = EspressoHighest,
    error = RustDark,
    onError = EspressoBg,
    errorContainer = RustDarkSoft,
    onErrorContainer = RustDark,
)

val JournalShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MyJournalTheme(
    themeMode: JournalThemeMode = JournalThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        JournalThemeMode.LIGHT -> false
        JournalThemeMode.DARK -> true
        JournalThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) JournalDarkColorScheme else JournalLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = JournalShapes,
        content = content,
    )
}
