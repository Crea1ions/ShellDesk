package com.example.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Responsive window classification passed down to every application window.
 */
enum class ShellWindowSizeClass {
    COMPACT,   // < 420.dp
    MEDIUM,    // 420.dp .. 639.dp
    EXPANDED   // >= 640.dp
}

data class ShellWindowMetrics(
    val windowId: String = "",
    val widthDp: Float = 540f,
    val heightDp: Float = 420f,
    val isMaximized: Boolean = false,
    val isFocused: Boolean = true
) {
    val sizeClass: ShellWindowSizeClass
        get() = when {
            widthDp < 420f -> ShellWindowSizeClass.COMPACT
            widthDp < 640f -> ShellWindowSizeClass.MEDIUM
            else -> ShellWindowSizeClass.EXPANDED
        }

    val isCompact: Boolean get() = sizeClass == ShellWindowSizeClass.COMPACT
    val isCompactOrMedium: Boolean get() = sizeClass != ShellWindowSizeClass.EXPANDED
    val isTightHeight: Boolean get() = heightDp < 280f
}

val LocalShellWindowMetrics = compositionLocalOf { ShellWindowMetrics() }

object ShellSpacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 22.dp

    @Composable
    fun adaptiveContentPadding(): Dp {
        val metrics = LocalShellWindowMetrics.current
        return if (metrics.isCompact) 10.dp else 14.dp
    }

    @Composable
    fun adaptiveItemSpacing(): Dp {
        val metrics = LocalShellWindowMetrics.current
        return if (metrics.isCompact) 8.dp else 10.dp
    }
}

object ShellRadius {
    val xs: Dp = 6.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val window: Dp = 16.dp
    val pill: Dp = 999.dp
}

object ShellElevation {
    val none: Dp = 0.dp
    val subtle: Dp = 2.dp
    val card: Dp = 4.dp
    val windowInactive: Dp = 8.dp
    val windowActive: Dp = 22.dp
    val overlay: Dp = 24.dp
}

object ShellMotion {
    const val fastMs: Int = 140
    const val normalMs: Int = 220
    const val slowMs: Int = 320

    fun <T> snappySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> smoothTween() = tween<T>(durationMillis = normalMs)
}

/**
 * Semantic desktop surface & chrome tokens inspired by macOS & modern Linux desktops.
 */
data class ShellThemeTokens(
    val isDark: Boolean,
    val windowSurface: Color,
    val windowTitleBarActive: Color,
    val windowTitleBarInactive: Color,
    val windowBodyBackground: Color,
    val toolbarSurface: Color,
    val sidebarSurface: Color,
    val cardSurface: Color,
    val cardElevatedSurface: Color,
    val overlaySurface: Color,
    val hairlineBorder: Color,
    val activeBorder: Color,
    val codeSurface: Color,
    val codeGutterSurface: Color,
    val codeChromeSurface: Color,
    val codeText: Color,
    val codeMutedText: Color,
    val trafficClose: Color,
    val trafficMinimize: Color,
    val trafficMaximize: Color,
    val trafficInactive: Color
)

val LocalShellThemeTokens = compositionLocalOf {
    ShellThemeTokens(
        isDark = true,
        windowSurface = MintDarkSurface,
        windowTitleBarActive = MintDarkSurfaceElevated,
        windowTitleBarInactive = MintDarkSurfaceLow,
        windowBodyBackground = MintDarkBackground,
        toolbarSurface = MintDarkSurfaceLow,
        sidebarSurface = MintDarkSurfaceLow,
        cardSurface = MintDarkSurface,
        cardElevatedSurface = MintDarkSurfaceVariant,
        overlaySurface = MintDarkSurface,
        hairlineBorder = MintDarkOutlineSubtle,
        activeBorder = MintDarkOutline,
        codeSurface = Color(0xFF14171C),
        codeGutterSurface = Color(0xFF181B21),
        codeChromeSurface = Color(0xFF1E222A),
        codeText = Color(0xFFE2E8F0),
        codeMutedText = Color(0xFF7D8798),
        trafficClose = Color(0xFFFF5F57),
        trafficMinimize = Color(0xFFFEBC2E),
        trafficMaximize = Color(0xFF28C840),
        trafficInactive = Color(0xFF4B525E)
    )
}

object ShellTheme {
    val tokens: ShellThemeTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalShellThemeTokens.current

    @Composable
    fun hairlineBorder(alpha: Float = 1f): BorderStroke {
        return BorderStroke(0.75.dp, tokens.hairlineBorder.copy(alpha = alpha))
    }

    @Composable
    fun accentBorder(alpha: Float = 0.42f): BorderStroke {
        return BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = alpha))
    }
}
