package com.example.domain

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.db.RemoteHostEntity
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Properties

data class SshConnectionState(
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val activeHostId: Int? = null,
    val hostLabel: String = "",
    val outputLines: List<String> = emptyList(),
    val vncTunnelLocalPort: Int? = null,
    val codeServerLocalPort: Int? = null,
    val lastError: String? = null
)

class SshSessionManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val keysDir: File = File(context.filesDir, "ssh_keys").apply { mkdirs() }

    private var session: Session? = null
    private var shellChannel: ChannelShell? = null
    private var shellOutput: OutputStream? = null
    private var readerJob: Job? = null

    private val _state = MutableStateFlow(SshConnectionState())
    val state: StateFlow<SshConnectionState> = _state.asStateFlow()

    suspend fun importPrivateKeyFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var name = "id_key_${System.currentTimeMillis()}"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
            }
            val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(keysDir, safeName)
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out) }
            } ?: throw IllegalStateException("Impossible de lire le fichier de clé privée.")
            dest.setReadable(true, true)
            dest.absolutePath
        }
    }

    suspend fun connect(host: RemoteHostEntity): Result<Unit> = withContext(Dispatchers.IO) {
        disconnect()
        _state.update {
            it.copy(
                isConnecting = true,
                isConnected = false,
                activeHostId = host.id,
                hostLabel = "${host.username}@${host.host}:${host.sshPort}",
                outputLines = listOf("Connexion SSH vers ${host.username}@${host.host}:${host.sshPort}..."),
                lastError = null
            )
        }

        try {
            val jsch = JSch()
            if (host.authType == "key" && host.privateKeyPath.isNotBlank()) {
                val keyFile = File(host.privateKeyPath)
                if (!keyFile.exists()) {
                    throw IllegalStateException("Fichier clé privée introuvable : ${host.privateKeyPath}")
                }
                if (host.privateKeyPassphrase.isNotBlank()) {
                    jsch.addIdentity(keyFile.absolutePath, host.privateKeyPassphrase)
                } else {
                    jsch.addIdentity(keyFile.absolutePath)
                }
            }

            val sshSession = jsch.getSession(host.username, host.host.trim(), host.sshPort)
            if (host.authType != "key" && host.password.isNotEmpty()) {
                sshSession.setPassword(host.password)
            }
            val cfg = Properties().apply {
                put("StrictHostKeyChecking", "no")
                put("PreferredAuthentications", if (host.authType == "key") "publickey,keyboard-interactive,password" else "password,keyboard-interactive,publickey")
            }
            sshSession.setConfig(cfg)
            sshSession.connect(12_000)

            val channel = sshSession.openChannel("shell") as ChannelShell
            channel.setPty(true)
            channel.setPtyType("xterm")
            channel.setPtySize(100, 32, 800, 480)
            val input = channel.inputStream
            val out = channel.outputStream
            channel.connect(8_000)

            session = sshSession
            shellChannel = channel
            shellOutput = out

            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = true,
                    outputLines = it.outputLines + "Session SSH établie (PTY xterm)."
                )
            }

            readerJob = scope.launch {
                val buf = ByteArray(4096)
                val lineBuffer = StringBuilder()
                try {
                    while (isActive && channel.isConnected) {
                        val read = input.read(buf)
                        if (read < 0) break
                        if (read > 0) {
                            val chunk = stripAnsi(String(buf, 0, read, Charsets.UTF_8))
                            appendChunk(lineBuffer, chunk)
                        }
                    }
                } catch (_: Throwable) {
                    // Socket closed cleanly
                } finally {
                    if (lineBuffer.isNotEmpty()) {
                        appendOutputLine(lineBuffer.toString())
                    }
                    _state.update { it.copy(isConnected = false, isConnecting = false) }
                }
            }

            Result.success(Unit)
        } catch (t: Throwable) {
            val msg = "SSH échoué : ${t.message ?: t.javaClass.simpleName}"
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = false,
                    lastError = msg,
                    outputLines = it.outputLines + msg
                )
            }
            disconnectInternal(keepLog = true)
            Result.failure(IllegalStateException(msg, t))
        }
    }

    suspend fun sendCommandLine(command: String) = withContext(Dispatchers.IO) {
        val out = shellOutput ?: return@withContext
        runCatching {
            out.write((command + "\n").toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    suspend fun sendControlByte(byteValue: Int) = withContext(Dispatchers.IO) {
        val out = shellOutput ?: return@withContext
        runCatching {
            out.write(byteValue)
            out.flush()
        }
    }

    suspend fun openVncTunnel(remoteVncHost: String, remoteVncPort: Int): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val s = session?.takeIf { it.isConnected }
                ?: throw IllegalStateException("Connectez d'abord une session SSH pour ouvrir le tunnel VNC.")
            _state.value.vncTunnelLocalPort?.let { old -> runCatching { s.delPortForwardingL(old) } }
            val localPort = s.setPortForwardingL("127.0.0.1", 0, remoteVncHost.ifBlank { "127.0.0.1" }, remoteVncPort)
            _state.update {
                it.copy(
                    vncTunnelLocalPort = localPort,
                    outputLines = it.outputLines + "[Tunnel VNC] 127.0.0.1:$localPort -> $remoteVncHost:$remoteVncPort"
                )
            }
            localPort
        }
    }

    suspend fun openCodeServerTunnel(remotePort: Int = 8080): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val s = session?.takeIf { it.isConnected }
                ?: throw IllegalStateException("Connectez d'abord une session SSH pour accéder à code-server.")
            _state.value.codeServerLocalPort?.let { old -> runCatching { s.delPortForwardingL(old) } }
            val localPort = s.setPortForwardingL("127.0.0.1", 0, "127.0.0.1", remotePort)
            _state.update {
                it.copy(
                    codeServerLocalPort = localPort,
                    outputLines = it.outputLines + "[Tunnel code-server] http://127.0.0.1:$localPort -> 127.0.0.1:$remotePort"
                )
            }
            localPort
        }
    }

    fun disconnect() {
        disconnectInternal(keepLog = false)
    }

    private fun disconnectInternal(keepLog: Boolean) {
        readerJob?.cancel()
        readerJob = null
        runCatching { shellOutput?.close() }
        shellOutput = null
        runCatching { shellChannel?.disconnect() }
        shellChannel = null
        runCatching { session?.disconnect() }
        session = null
        _state.update {
            it.copy(
                isConnecting = false,
                isConnected = false,
                vncTunnelLocalPort = null,
                codeServerLocalPort = null,
                outputLines = if (keepLog) it.outputLines else it.outputLines + "Session SSH fermée."
            )
        }
    }

    private fun appendChunk(lineBuffer: StringBuilder, chunk: String) {
        val newLines = mutableListOf<String>()
        for (ch in chunk) {
            when (ch) {
                '\r' -> Unit
                '\n' -> {
                    newLines += lineBuffer.toString()
                    lineBuffer.clear()
                }
                else -> lineBuffer.append(ch)
            }
        }
        if (newLines.isNotEmpty()) {
            _state.update { st ->
                st.copy(outputLines = (st.outputLines + newLines).takeLast(500))
            }
        } else if (lineBuffer.isNotEmpty()) {
            // Update prompt line live if partial prompt arrived without newline
            val partial = lineBuffer.toString()
            if (partial.endsWith("$ ") || partial.endsWith("# ") || partial.endsWith(": ")) {
                lineBuffer.clear()
                appendOutputLine(partial)
            }
        }
    }

    private fun appendOutputLine(line: String) {
        _state.update { st -> st.copy(outputLines = (st.outputLines + line).takeLast(500)) }
    }

    companion object {
        private val ANSI_CSI = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")
        private val ANSI_OSC = Regex("\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)")

        fun stripAnsi(text: String): String =
            text.replace(ANSI_OSC, "").replace(ANSI_CSI, "")
    }
}
