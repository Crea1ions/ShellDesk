package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.MintAccent

private val MintShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun MintMobileTheme(
    darkTheme: Boolean = true,
    accent: MintAccent = MintAccent.MINT_GREEN,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = accent.primary,
            onPrimary = Color(0xFF0B1406),
            primaryContainer = accent.primaryDark.copy(alpha = 0.24f),
            onPrimaryContainer = accent.primary,
            secondary = accent.primaryDark,
            onSecondary = Color.White,
            secondaryContainer = MintDarkSurfaceElevated,
            onSecondaryContainer = MintDarkOnSurface,
            tertiary = TerminalCyan,
            background = MintDarkBackground,
            onBackground = MintDarkOnSurface,
            surface = MintDarkSurface,
            onSurface = MintDarkOnSurface,
            surfaceVariant = MintDarkSurfaceVariant,
            onSurfaceVariant = MintDarkOnSurfaceMuted,
            surfaceContainerLowest = TerminalBg,
            surfaceContainerLow = MintDarkSurfaceLow,
            surfaceContainer = MintDarkSurface,
            surfaceContainerHigh = MintDarkSurfaceElevated,
            surfaceContainerHighest = MintDarkSurfaceHighest,
            outline = MintDarkOutline,
            outlineVariant = MintDarkOutlineSubtle,
            error = TerminalError,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = accent.primaryDark,
            onPrimary = Color.White,
            primaryContainer = accent.primary.copy(alpha = 0.20f),
            onPrimaryContainer = Color(0xFF142B06),
            secondary = accent.primary,
            onSecondary = Color(0xFF15171C),
            secondaryContainer = MintLightSurfaceVariant,
            onSecondaryContainer = MintLightOnSurface,
            tertiary = Color(0xFF0E7C7B),
            background = MintLightBackground,
            onBackground = MintLightOnSurface,
            surface = MintLightSurface,
            onSurface = MintLightOnSurface,
            surfaceVariant = MintLightSurfaceVariant,
            onSurfaceVariant = MintLightOnSurfaceMuted,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = MintLightSurfaceLow,
            surfaceContainer = MintLightSurface,
            surfaceContainerHigh = MintLightSurfaceElevated,
            surfaceContainerHighest = MintLightSurfaceHighest,
            outline = MintLightOutline,
            outlineVariant = MintLightOutlineSubtle,
            error = Color(0xFFD32F2F),
            onError = Color.White
        )
    }

    val shellTokens = if (darkTheme) {
        ShellThemeTokens(
            isDark = true,
            windowSurface = MintDarkSurface.copy(alpha = 0.91f),
            windowTitleBarActive = MintDarkSurfaceElevated.copy(alpha = 0.94f),
            windowTitleBarInactive = MintDarkSurfaceLow.copy(alpha = 0.92f),
            windowBodyBackground = MintDarkBackground.copy(alpha = 0.95f),
            toolbarSurface = MintDarkSurfaceLow,
            sidebarSurface = MintDarkSurfaceLow.copy(alpha = 0.94f),
            cardSurface = MintDarkSurface,
            cardElevatedSurface = MintDarkSurfaceVariant,
            overlaySurface = MintDarkSurface.copy(alpha = 0.97f),
            hairlineBorder = MintDarkOutlineSubtle,
            activeBorder = MintDarkOutline,
            codeSurface = Color(0xFF14171C),
            codeGutterSurface = Color(0xFF181C22),
            codeChromeSurface = Color(0xFF1E232B),
            codeText = Color(0xFFE2E8F0),
            codeMutedText = Color(0xFF7D8798),
            trafficClose = TrafficLightClose,
            trafficMinimize = TrafficLightMinimize,
            trafficMaximize = TrafficLightMaximize,
            trafficInactive = Color(0xFF4B525E)
        )
    } else {
        ShellThemeTokens(
            isDark = false,
            windowSurface = MintLightSurface.copy(alpha = 0.93f),
            windowTitleBarActive = MintLightSurfaceLow.copy(alpha = 0.96f),
            windowTitleBarInactive = MintLightSurfaceVariant.copy(alpha = 0.85f),
            windowBodyBackground = MintLightBackground.copy(alpha = 0.96f),
            toolbarSurface = MintLightSurfaceLow,
            sidebarSurface = MintLightSurfaceLow.copy(alpha = 0.94f),
            cardSurface = MintLightSurface,
            cardElevatedSurface = MintLightSurfaceVariant,
            overlaySurface = MintLightSurface.copy(alpha = 0.98f),
            hairlineBorder = MintLightOutlineSubtle,
            activeBorder = MintLightOutline,
            codeSurface = Color(0xFFF9FAFC),
            codeGutterSurface = Color(0xFFF1F4F8),
            codeChromeSurface = Color(0xFFE9EEF5),
            codeText = Color(0xFF1B2028),
            codeMutedText = Color(0xFF6B7484),
            trafficClose = TrafficLightClose,
            trafficMinimize = TrafficLightMinimize,
            trafficMaximize = TrafficLightMaximize,
            trafficInactive = Color(0xFFC3CBD6)
        )
    }

    CompositionLocalProvider(LocalShellThemeTokens provides shellTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = MintShapes,
            content = content
        )
    }
}
