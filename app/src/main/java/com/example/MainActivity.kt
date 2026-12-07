package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.MintAccent
import com.example.ui.desktop.MintDesktopRoot
import com.example.ui.theme.MintMobileTheme
import com.example.ui.viewmodel.DesktopViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val desktopViewModel: DesktopViewModel = viewModel()
            val uiState by desktopViewModel.uiState.collectAsStateWithLifecycle()
            val accent = MintAccent.entries.firstOrNull {
                it.id == uiState.activeProfile.accentId
            } ?: MintAccent.MINT_GREEN
            val baseDensity = LocalDensity.current
            val effectiveScale = uiState.activeProfile.uiScale.coerceIn(0.75f, 1.35f)

            MintMobileTheme(
                darkTheme = uiState.activeProfile.darkTheme,
                accent = accent
            ) {
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = baseDensity.density * effectiveScale,
                        fontScale = baseDensity.fontScale
                    )
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        if (!uiState.isReady) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            MintDesktopRoot(
                                uiState = uiState,
                                viewModel = desktopViewModel
                            )
                        }
                    }
                }
            }
        }
    }
}
