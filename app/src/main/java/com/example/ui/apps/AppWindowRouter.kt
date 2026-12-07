package com.example.ui.apps

import androidx.compose.runtime.Composable
import com.example.model.DesktopWindow
import com.example.model.MintAppId
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel

@Composable
fun AppWindowContent(
    window: DesktopWindow,
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    when (window.appId) {
        MintAppId.TERMINAL -> TerminalApp(window = window, uiState = uiState, viewModel = viewModel)
        MintAppId.FILES -> FileManagerApp(window = window, uiState = uiState, viewModel = viewModel)
        MintAppId.EDITOR -> TextEditorApp(window = window, uiState = uiState, viewModel = viewModel)
        MintAppId.CODE_IDE -> CodeStudioApp(window = window, uiState = uiState, viewModel = viewModel)
        MintAppId.IMAGE_EDITOR -> ImageEditorApp(window = window, uiState = uiState, viewModel = viewModel)
        MintAppId.OLLAMA_CODEX -> OllamaCodexApp(uiState = uiState, viewModel = viewModel)
        MintAppId.REMOTE_DESKTOP -> RemoteDesktopApp(window = window, uiState = uiState, viewModel = viewModel)
        MintAppId.BROWSER -> BrowserApp(uiState = uiState, viewModel = viewModel)
        MintAppId.SOFTWARE -> SoftwareManagerApp(uiState = uiState, viewModel = viewModel)
        MintAppId.UPDATES -> UpdatesManagerApp(uiState = uiState, viewModel = viewModel)
        MintAppId.MONITOR -> SystemMonitorApp(uiState = uiState, viewModel = viewModel)
        MintAppId.ADMIN -> AdminCenterApp(uiState = uiState, viewModel = viewModel)
        MintAppId.SETTINGS -> SettingsApp(uiState = uiState, viewModel = viewModel)
        MintAppId.USERS -> UsersManagerApp(uiState = uiState, viewModel = viewModel)
        MintAppId.DISPLAY -> DisplayManagerApp(uiState = uiState, viewModel = viewModel)
    }
}
