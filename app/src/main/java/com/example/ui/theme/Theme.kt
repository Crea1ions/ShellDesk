package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.MintAccent

private val MintShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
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
            primaryContainer = accent.primaryDark.copy(alpha = 0.26f),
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
            primaryContainer = accent.primary.copy(alpha = 0.22f),
            onPrimaryContainer = Color(0xFF142B06),
            secondary = accent.primary,
            onSecondary = Color(0xFF16181D),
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = MintShapes,
        content = content
    )
}
