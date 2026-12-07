package com.example.ui.apps

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.components.ShellIconButton
import com.example.ui.components.ShellToolbarAction
import com.example.ui.components.ShellWindowToolbar
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import java.net.URLEncoder

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    var addressInput by remember(uiState.browserUrl) { mutableStateOf(uiState.browserUrl) }
    var loadProgress by remember { mutableIntStateOf(100) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedExternalUrl by remember { mutableStateOf(uiState.browserUrl) }
    val tokens = ShellTheme.tokens
    val isDark = uiState.activeProfile.darkTheme

    val firefoxSearchHomeHtml = remember(uiState.activeProfile.username, uiState.networkStatus.transportFr, isDark) {
        val bgCss = if (isDark) "radial-gradient(circle at top, #232732 0%, #17191F 60%, #121418 100%)" else "radial-gradient(circle at top, #F8FAFC 0%, #EEF2F6 100%)"
        val fgCss = if (isDark) "#F3F5F8" else "#15171C"
        val mutedCss = if (isDark) "#9AA3B2" else "#5A6372"
        val cardBg = if (isDark) "#1F232B" else "#FFFFFF"
        val borderCss = if (isDark) "#323844" else "#D5DCE6"
        """
        <!DOCTYPE html>
        <html lang="fr">
        <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1.0" />
        <title>Navigateur Web — Recherche</title>
        <style>
          :root { color-scheme: ${if (isDark) "dark" else "light"}; }
          * { box-sizing: border-box; }
          body {
            font-family: system-ui, -apple-system, sans-serif;
            background: $bgCss;
            color: $fgCss;
            margin: 0;
            padding: 24px 16px;
            min-height: 100vh;
            display: flex;
            flex-direction: column;
            align-items: center;
          }
          .hero {
            width: 100%;
            max-width: 620px;
            margin-top: 20px;
            text-align: center;
          }
          .brand {
            display: inline-flex;
            align-items: center;
            gap: 12px;
            margin-bottom: 20px;
          }
          .brand-title {
            font-size: 26px;
            font-weight: 700;
            letter-spacing: -0.5px;
          }
          .search-box {
            display: flex;
            gap: 8px;
            background: $cardBg;
            border: 1px solid $borderCss;
            border-radius: 12px;
            padding: 6px 8px 6px 14px;
            box-shadow: 0 8px 24px rgba(0, 0, 0, ${if (isDark) "0.35" else "0.08"});
          }
          .search-box:focus-within {
            border-color: #87cf3e;
            box-shadow: 0 0 0 2px rgba(135, 207, 62, 0.25);
          }
          input[type="search"] {
            flex: 1;
            border: none;
            outline: none;
            background: transparent;
            color: $fgCss;
            font-size: 16px;
            min-width: 0;
          }
          button.go {
            background: linear-gradient(135deg, #5ea529, #2ec4b6);
            color: #fff;
            border: none;
            border-radius: 8px;
            padding: 10px 16px;
            font-weight: 600;
            font-size: 14px;
            cursor: pointer;
          }
          .engines {
            display: flex;
            flex-wrap: wrap;
            justify-content: center;
            gap: 8px;
            margin-top: 12px;
          }
          .engine-btn {
            background: $cardBg;
            color: $mutedCss;
            border: 1px solid $borderCss;
            border-radius: 999px;
            padding: 5px 12px;
            font-size: 12px;
            cursor: pointer;
          }
          .engine-btn.active {
            background: rgba(135, 207, 62, 0.18);
            border-color: #87cf3e;
            color: #5ea529;
            font-weight: 600;
          }
          .shortcuts {
            width: 100%;
            max-width: 620px;
            margin-top: 28px;
            display: grid;
            grid-template-columns: repeat(auto-fit, minmax(120px, 1fr));
            gap: 10px;
          }
          .tile {
            display: block;
            background: $cardBg;
            border: 1px solid $borderCss;
            border-radius: 12px;
            padding: 12px 10px;
            text-align: center;
            text-decoration: none;
            color: $fgCss;
            font-size: 13px;
            font-weight: 600;
          }
          .tile span {
            display: block;
            font-size: 11px;
            font-weight: 400;
            color: $mutedCss;
            margin-top: 4px;
          }
          .status {
            margin-top: 24px;
            font-size: 12px;
            color: $mutedCss;
          }
        </style>
        </head>
        <body>
          <div class="hero">
            <div class="brand">
              <svg width="42" height="42" viewBox="0 0 64 64" fill="none" xmlns="http://www.w3.org/2000/svg">
                <defs>
                  <linearGradient id="fx1" x1="10" y1="8" x2="54" y2="56" gradientUnits="userSpaceOnUse">
                    <stop stop-color="#FFBD4F"/>
                    <stop offset="0.5" stop-color="#FF7139"/>
                    <stop offset="1" stop-color="#E61C63"/>
                  </linearGradient>
                  <linearGradient id="fx2" x1="20" y1="16" x2="46" y2="48" gradientUnits="userSpaceOnUse">
                    <stop stop-color="#8A6CFF"/>
                    <stop offset="1" stop-color="#20123A"/>
                  </linearGradient>
                </defs>
                <circle cx="32" cy="32" r="28" fill="url(#fx1)"/>
                <circle cx="33" cy="34" r="16" fill="url(#fx2)"/>
                <path d="M48 18C42 12 31 11 23 17C28 15 35 16 40 21C45 26 47 34 43 41C48 35 52 24 48 18Z" fill="#FFE174"/>
              </svg>
              <span class="brand-title">Navigateur Web</span>
            </div>

            <form class="search-box" onsubmit="return doSearch();">
              <input id="q" type="search" placeholder="Rechercher sur le Web ou saisir une URL..." autofocus />
              <button class="go" type="submit">Rechercher</button>
            </form>

            <div class="engines">
              <button type="button" class="engine-btn active" onclick="setEngine('ddg', this)">DuckDuckGo</button>
              <button type="button" class="engine-btn" onclick="setEngine('google', this)">Google</button>
              <button type="button" class="engine-btn" onclick="setEngine('qwant', this)">Qwant</button>
              <button type="button" class="engine-btn" onclick="setEngine('wiki', this)">Wikipédia FR</button>
            </div>
          </div>

          <div class="shortcuts">
            <a class="tile" href="https://linuxmint.com">Linux Mint<span>Site officiel</span></a>
            <a class="tile" href="https://www.debian.org">Debian ARM64<span>Documentation</span></a>
            <a class="tile" href="https://github.com">GitHub<span>Dépôts Git</span></a>
            <a class="tile" href="https://flathub.org">Flathub<span>Applications</span></a>
          </div>

          <div class="status">
            Session : ${uiState.activeProfile.username}@mint-mobile • Réseau : ${uiState.networkStatus.transportFr}
          </div>

          <script>
            var engine = 'ddg';
            function setEngine(name, btn) {
              engine = name;
              document.querySelectorAll('.engine-btn').forEach(function(b) { b.classList.remove('active'); });
              btn.classList.add('active');
            }
            function doSearch() {
              var raw = document.getElementById('q').value.trim();
              if (!raw) return false;
              if (/^https?:\/\//i.test(raw)) {
                window.location.href = raw;
              } else if (raw.indexOf(' ') === -1 && raw.indexOf('.') !== -1) {
                window.location.href = 'https://' + raw;
              } else {
                var enc = encodeURIComponent(raw);
                if (engine === 'google') window.location.href = 'https://www.google.com/search?q=' + enc;
                else if (engine === 'qwant') window.location.href = 'https://www.qwant.com/?q=' + enc;
                else if (engine === 'wiki') window.location.href = 'https://fr.wikipedia.org/w/index.php?search=' + enc;
                else window.location.href = 'https://duckduckgo.com/?q=' + enc;
              }
              return false;
            }
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        val normalized = when {
            trimmed.isEmpty() || trimmed == "about:home" || trimmed == "about:mint" -> "about:home"
            trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            !trimmed.contains(' ') && (trimmed.contains('.') || trimmed.startsWith("localhost")) -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        addressInput = normalized
        viewModel.navigateBrowser(normalized)
        val wv = webViewRef ?: return
        if (normalized == "about:home") {
            wv.loadDataWithBaseURL("https://about.home/", firefoxSearchHomeHtml, "text/html", "utf-8", null)
        } else {
            wv.loadUrl(normalized)
        }
    }

    androidx.compose.runtime.LaunchedEffect(uiState.browserUrl, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val target = uiState.browserUrl.trim()
        if (target != lastLoadedExternalUrl) {
            lastLoadedExternalUrl = target
            if (target.isEmpty() || target == "about:home" || target == "about:mint") {
                wv.loadDataWithBaseURL("https://about.home/", firefoxSearchHomeHtml, "text/html", "utf-8", null)
            } else {
                wv.loadUrl(target)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ShellWindowToolbar(
            leadingContent = {
                ShellIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Précédent",
                    onClick = { if (webViewRef?.canGoBack() == true) webViewRef?.goBack() },
                    modifier = Modifier.testTag("browser_back_button")
                )
                ShellIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Suivant",
                    onClick = { if (webViewRef?.canGoForward() == true) webViewRef?.goForward() },
                    modifier = Modifier.testTag("browser_forward_button")
                )
            },
            centerContent = {
                OutlinedTextField(
                    value = addressInput,
                    onValueChange = { addressInput = it },
                    singleLine = true,
                    placeholder = { Text("Rechercher ou URL…") },
                    shape = RoundedCornerShape(ShellRadius.sm),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navigateTo(addressInput) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .testTag("browser_url_input")
                )
            },
            actions = listOf(
                ShellToolbarAction(
                    icon = Icons.Rounded.Refresh,
                    label = "Actualiser",
                    onClick = {
                        if (addressInput == "about:home") {
                            webViewRef?.loadDataWithBaseURL("https://about.home/", firefoxSearchHomeHtml, "text/html", "utf-8", null)
                        } else {
                            webViewRef?.reload()
                        }
                    },
                    testTag = "browser_refresh_button",
                    showInCompact = false
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.Home,
                    label = "Accueil Navigateur",
                    onClick = { navigateTo("about:home") },
                    testTag = "browser_home_button",
                    showInCompact = false
                )
            )
        )

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.toolbarSurface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Page de recherche" to "about:home",
                "DuckDuckGo" to "https://duckduckgo.com",
                "Linux Mint" to "https://linuxmint.com",
                "Debian" to "https://www.debian.org",
                "GitHub" to "https://github.com"
            ).forEach { (title, url) ->
                Surface(
                    onClick = { navigateTo(url) },
                    shape = RoundedCornerShape(ShellRadius.xs),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    border = ShellTheme.hairlineBorder()
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)

        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadProgress = newProgress
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (url != null) {
                                if (url.startsWith("https://about.home")) {
                                    addressInput = "about:home"
                                } else if (!url.startsWith("data:") && !url.startsWith("about:")) {
                                    addressInput = url
                                }
                            }
                        }
                    }
                    val initial = uiState.browserUrl.trim()
                    if (initial.isEmpty() || initial == "about:home" || initial == "about:mint") {
                        loadDataWithBaseURL("https://about.home/", firefoxSearchHomeHtml, "text/html", "utf-8", null)
                    } else {
                        loadUrl(initial)
                    }
                    webViewRef = this
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
    }
}
