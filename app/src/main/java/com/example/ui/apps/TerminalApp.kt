package com.example.ui.apps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.runtime.ShellIdentity
import com.example.model.DesktopWindow
import com.example.model.TerminalLineType
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.TerminalBg
import com.example.ui.theme.TerminalCyan
import com.example.ui.theme.TerminalError
import com.example.ui.theme.TerminalText
import com.example.ui.theme.TerminalWarning
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import kotlinx.coroutines.launch

@Composable
fun TerminalApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel,
    window: DesktopWindow? = null
) {
    val windowId = window?.id
    val termState = if (windowId != null) uiState.terminalStateFor(windowId) else uiState.terminalStateFor("default")

    var inputField by remember { mutableStateOf(TextFieldValue("")) }
    var historyCursor by remember { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val lastLineId = termState.lines.lastOrNull()?.id
    LaunchedEffect(lastLineId, termState.lines.size) {
        if (termState.lines.isNotEmpty()) {
            listState.scrollToItem(termState.lines.lastIndex)
        }
    }

    val shortCwd = remember(termState.cwd, uiState.terminalPhysicalHome) {
        abbreviateCwd(termState.cwd, uiState.terminalPhysicalHome)
    }

    fun setInputAtEnd(text: String) {
        inputField = TextFieldValue(text = text, selection = TextRange(text.length))
    }

    fun insertAtCursor(snippet: String) {
        val cur = inputField
        val start = cur.selection.start.coerceIn(0, cur.text.length)
        val end = cur.selection.end.coerceIn(0, cur.text.length)
        val minIdx = minOf(start, end)
        val maxIdx = maxOf(start, end)
        val updated = cur.text.substring(0, minIdx) + snippet + cur.text.substring(maxIdx)
        val nextCursor = minIdx + snippet.length
        inputField = TextFieldValue(text = updated, selection = TextRange(nextCursor))
    }

    fun submitCurrent() {
        val cmd = inputField.text
        inputField = TextFieldValue("")
        historyCursor = -1
        viewModel.runTerminalCommand(cmd, windowId = windowId)
    }

    fun historyUp() {
        val hist = uiState.terminalHistory
        if (hist.isNotEmpty()) {
            val nextIdx = if (historyCursor == -1) hist.lastIndex else (historyCursor - 1).coerceAtLeast(0)
            historyCursor = nextIdx
            setInputAtEnd(hist[nextIdx])
        }
    }

    fun historyDown() {
        val hist = uiState.terminalHistory
        if (hist.isNotEmpty() && historyCursor != -1) {
            if (historyCursor >= hist.lastIndex) {
                historyCursor = -1
                setInputAtEnd("")
            } else {
                historyCursor += 1
                setInputAtEnd(hist[historyCursor])
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBg)
    ) {
        val isTightHeight = maxHeight < 230.dp
        val showTopStrip = !isTightHeight || termState.isBusy || termState.exitCode != 0

        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: running status / exit code + quick commands (tucked automatically on tight IME height)
            if (showTopStrip) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (termState.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            onClick = { viewModel.interruptTerminalCommand(windowId = windowId) },
                            shape = RoundedCornerShape(6.dp),
                            color = TerminalError.copy(alpha = 0.22f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Stop,
                                    contentDescription = "Interrompre (^C)",
                                    tint = TerminalError,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    "^C Arrêter",
                                    style = TextStyle(
                                        fontFamily = MintMonoFontFamily,
                                        fontSize = 11.sp,
                                        color = TerminalError
                                    )
                                )
                            }
                        }
                    } else if (termState.exitCode != 0) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = TerminalError.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "exit ${termState.exitCode}",
                                style = TextStyle(
                                    fontFamily = MintMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = TerminalError
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (!isTightHeight) {
                        listOf(
                            "uname -a",
                            "ls -la",
                            "ps -A",
                            "df -h",
                            "apt update",
                            "apt search curl",
                            "dpkg -l",
                            "sh ~/Scripts/sysinfo.sh"
                        ).forEach { quick ->
                            Surface(
                                onClick = { viewModel.runTerminalCommand(quick, windowId = windowId) },
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = quick,
                                    style = TextStyle(
                                        fontFamily = MintMonoFontFamily,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    ),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = TerminalText.copy(alpha = 0.12f))
            }

            // Live streaming terminal output (tap anywhere to focus prompt)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }
            ) {
                SelectionContainer(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(termState.lines, key = { it.id }) { line ->
                            val color = when (line.type) {
                                TerminalLineType.PROMPT -> MaterialTheme.colorScheme.primary
                                TerminalLineType.HIGHLIGHT -> MaterialTheme.colorScheme.primary
                                TerminalLineType.INFO -> TerminalCyan
                                TerminalLineType.ERROR -> TerminalError
                                TerminalLineType.OUTPUT -> TerminalText
                            }
                            Text(
                                text = line.text,
                                style = TextStyle(
                                    fontFamily = MintMonoFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = if (line.type == TerminalLineType.PROMPT) FontWeight.SemiBold else FontWeight.Normal,
                                    color = color
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Sleek virtual extra keys bar (Tab, ^C, History Up/Down, symbols)
            if (uiState.activeProfile.showVirtualKeys) {
                HorizontalDivider(color = TerminalText.copy(alpha = 0.12f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TerminalBg)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VirtualKeyChip("TAB", highlight = true) {
                        scope.launch {
                            val completed = viewModel.autocompleteTerminal(inputField.text, windowId = windowId)
                            setInputAtEnd(completed)
                            focusRequester.requestFocus()
                        }
                    }
                    VirtualKeyChip("^C", isDanger = true) {
                        viewModel.interruptTerminalCommand(windowId = windowId)
                    }
                    VirtualKeyChip("↑") {
                        historyUp()
                        focusRequester.requestFocus()
                    }
                    VirtualKeyChip("↓") {
                        historyDown()
                        focusRequester.requestFocus()
                    }
                    listOf("~/", "/", "|", "-", ">", "&&", ";").forEach { sym ->
                        VirtualKeyChip(sym) {
                            insertAtCursor(sym)
                            focusRequester.requestFocus()
                        }
                    }
                    VirtualKeyChip("CLR") {
                        viewModel.runTerminalCommand("clear", windowId = windowId)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))

            // Active prompt / stdin input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalBg)
                    .padding(start = 10.dp, end = 16.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (termState.isBusy) "stdin> " else ShellIdentity.prompt(uiState.activeProfile.username, shortCwd),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MintMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (termState.isBusy) TerminalWarning else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.widthIn(max = 138.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        },
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (inputField.text.isEmpty()) {
                        Text(
                            text = if (termState.isBusy) "Entrée stdin..." else "Commande Linux / apt...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFamily = MintMonoFontFamily,
                                fontSize = 12.sp,
                                color = TerminalText.copy(alpha = 0.42f)
                            )
                        )
                    }
                    BasicTextField(
                        value = inputField,
                        onValueChange = { next ->
                            inputField = next
                            historyCursor = -1
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = TextStyle(
                            fontFamily = MintMonoFontFamily,
                            fontSize = 12.sp,
                            color = TerminalText
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Send
                        ),
                        keyboardActions = KeyboardActions(onSend = { submitCurrent() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    keyEvent.isCtrlPressed && keyEvent.key == Key.C -> {
                                        viewModel.interruptTerminalCommand(windowId = windowId)
                                        true
                                    }
                                    keyEvent.isCtrlPressed && keyEvent.key == Key.L -> {
                                        viewModel.runTerminalCommand("clear", windowId = windowId)
                                        true
                                    }
                                    keyEvent.key == Key.DirectionUp -> {
                                        historyUp()
                                        true
                                    }
                                    keyEvent.key == Key.DirectionDown -> {
                                        historyDown()
                                        true
                                    }
                                    keyEvent.key == Key.Tab -> {
                                        scope.launch {
                                            val completed = viewModel.autocompleteTerminal(inputField.text, windowId = windowId)
                                            setInputAtEnd(completed)
                                        }
                                        true
                                    }
                                    keyEvent.key == Key.Enter -> {
                                        submitCurrent()
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .testTag("terminal_input")
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    onClick = { submitCurrent() },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("terminal_send_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Exécuter",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun abbreviateCwd(cwd: String, physicalHome: String): String {
    val home = physicalHome.trimEnd('/')
    val mintRoot = if (home.contains("/home/")) home.substringBeforeLast("/home/") else ""
    val normalized = when {
        home.isNotEmpty() && cwd == home -> "~"
        home.isNotEmpty() && cwd.startsWith("$home/") -> "~" + cwd.removePrefix(home)
        mintRoot.isNotEmpty() && cwd == mintRoot -> "/"
        mintRoot.isNotEmpty() && cwd.startsWith("$mintRoot/") -> cwd.removePrefix(mintRoot)
        else -> cwd
    }
    if (normalized.length <= 18) return normalized
    val parts = normalized.split('/').filter { it.isNotEmpty() }
    return if (parts.size >= 2) ".../${parts.takeLast(2).joinToString("/")}" else normalized
}

@Composable
private fun VirtualKeyChip(
    label: String,
    highlight: Boolean = false,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = when {
        isDanger -> TerminalError.copy(alpha = 0.18f)
        highlight -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        else -> TerminalText.copy(alpha = 0.08f)
    }
    val textColor = when {
        isDanger -> TerminalError
        highlight -> MaterialTheme.colorScheme.primary
        else -> TerminalText
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        border = BorderStroke(1.dp, TerminalText.copy(alpha = 0.14f)),
        modifier = Modifier
            .height(30.dp)
            .widthIn(min = 34.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 9.dp)
        ) {
            Text(
                text = label,
                maxLines = 1,
                style = TextStyle(
                    fontFamily = MintMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor
                )
            )
        }
    }
}
