package com.example.domain

import android.graphics.Bitmap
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
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.DESKeySpec

data class VncClientState(
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val desktopName: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val frameRevision: Long = 0L,
    val statusText: String = "Déconnecté",
    val lastError: String? = null
)

class VncRfbClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()

    private var socket: Socket? = null
    private var output: DataOutputStream? = null
    private var readerJob: Job? = null

    private var pixelBuffer: IntArray = IntArray(0)
    @Volatile
    var currentBitmap: Bitmap? = null
        private set

    private val _state = MutableStateFlow(VncClientState())
    val state: StateFlow<VncClientState> = _state.asStateFlow()

    suspend fun connect(host: String, port: Int, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        disconnect()
        _state.update {
            it.copy(
                isConnecting = true,
                isConnected = false,
                statusText = "Connexion RFB à $host:$port...",
                lastError = null
            )
        }

        try {
            val sock = Socket()
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(host, port), 8_000)
            val dis = DataInputStream(BufferedInputStream(sock.getInputStream()))
            val dos = DataOutputStream(sock.getOutputStream())

            // 1. ProtocolVersion handshake
            val verBytes = ByteArray(12)
            dis.readFully(verBytes)
            val serverVer = String(verBytes, Charsets.US_ASCII)
            if (!serverVer.startsWith("RFB ")) {
                throw IllegalStateException("Serveur VNC invalide ($serverVer)")
            }
            val isV33 = serverVer.startsWith("RFB 003.003")
            val clientVer = if (isV33) "RFB 003.003\n" else "RFB 003.008\n"
            dos.write(clientVer.toByteArray(Charsets.US_ASCII))
            dos.flush()

            // 2. Security handshake
            val chosenSec: Int
            if (isV33) {
                chosenSec = dis.readInt()
                if (chosenSec == 0) {
                    val reason = readString32(dis)
                    throw IllegalStateException("Refus VNC : $reason")
                }
            } else {
                val count = dis.readUnsignedByte()
                if (count == 0) {
                    val reason = readString32(dis)
                    throw IllegalStateException("Refus VNC : $reason")
                }
                val types = ByteArray(count)
                dis.readFully(types)
                val available = types.map { it.toInt() and 0xFF }
                chosenSec = when {
                    1 in available && password.isEmpty() -> 1
                    2 in available -> 2
                    1 in available -> 1
                    else -> throw IllegalStateException("Type de sécurité VNC non supporté : $available")
                }
                dos.writeByte(chosenSec)
                dos.flush()
            }

            if (chosenSec == 2) {
                val challenge = ByteArray(16)
                dis.readFully(challenge)
                val encrypted = encryptVncChallenge(challenge, password)
                dos.write(encrypted)
                dos.flush()
            } else if (chosenSec != 1) {
                throw IllegalStateException("Sécurité VNC $chosenSec non supportée")
            }

            if (!isV33 || chosenSec == 2) {
                val secResult = dis.readInt()
                if (secResult != 0) {
                    val reason = runCatching { readString32(dis) }.getOrDefault("Mot de passe VNC refusé")
                    throw IllegalStateException("Authentification VNC échouée : $reason")
                }
            }

            // 3. ClientInit (shared = 1)
            dos.writeByte(1)
            dos.flush()

            // 4. ServerInit
            val fbWidth = dis.readUnsignedShort().coerceIn(64, 4096)
            val fbHeight = dis.readUnsignedShort().coerceIn(64, 4096)
            val pfBytes = ByteArray(16)
            dis.readFully(pfBytes)
            val desktopName = readString32(dis).ifBlank { "$host:$port" }

            // 5. SetPixelFormat -> 32bpp little-endian ARGB (B, G, R, X on wire)
            sendSetPixelFormat32Bpp(dos)
            // 6. SetEncodings -> Raw (0), CopyRect (1)
            sendSetEncodings(dos, intArrayOf(0, 1))

            pixelBuffer = IntArray(fbWidth * fbHeight)
            currentBitmap = Bitmap.createBitmap(fbWidth, fbHeight, Bitmap.Config.ARGB_8888)
            socket = sock
            output = dos

            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = true,
                    desktopName = desktopName,
                    width = fbWidth,
                    height = fbHeight,
                    statusText = "$desktopName (${fbWidth}×${fbHeight})"
                )
            }

            // Request full initial frame
            sendFramebufferUpdateRequest(dos, incremental = false, 0, 0, fbWidth, fbHeight)

            readerJob = scope.launch {
                try {
                    while (isActive && sock.isConnected && !sock.isClosed) {
                        val msgType = dis.readUnsignedByte()
                        when (msgType) {
                            0 -> { // FramebufferUpdate
                                dis.readUnsignedByte() // padding
                                val numRects = dis.readUnsignedShort()
                                for (r in 0 until numRects) {
                                    val rx = dis.readUnsignedShort()
                                    val ry = dis.readUnsignedShort()
                                    val rw = dis.readUnsignedShort()
                                    val rh = dis.readUnsignedShort()
                                    val enc = dis.readInt()
                                    when (enc) {
                                        0 -> readRawRect(dis, rx, ry, rw, rh, fbWidth, fbHeight)
                                        1 -> readCopyRect(dis, rx, ry, rw, rh, fbWidth, fbHeight)
                                        else -> throw IllegalStateException("Encodage VNC inattendu : $enc")
                                    }
                                }
                                currentBitmap?.setPixels(pixelBuffer, 0, fbWidth, 0, 0, fbWidth, fbHeight)
                                _state.update { st -> st.copy(frameRevision = st.frameRevision + 1L) }
                                sendFramebufferUpdateRequest(dos, incremental = true, 0, 0, fbWidth, fbHeight)
                            }
                            1 -> { // SetColourMapEntries
                                dis.readUnsignedByte()
                                dis.readUnsignedShort()
                                val numColors = dis.readUnsignedShort()
                                dis.skipBytes(numColors * 6)
                            }
                            2 -> Unit // Bell
                            3 -> { // ServerCutText
                                dis.readUnsignedByte()
                                dis.readUnsignedShort()
                                val len = dis.readInt().coerceAtLeast(0)
                                dis.skipBytes(len)
                            }
                            else -> throw IllegalStateException("Message RFB inconnu : $msgType")
                        }
                    }
                } catch (t: Throwable) {
                    if (_state.value.isConnected) {
                        _state.update {
                            it.copy(
                                isConnected = false,
                                isConnecting = false,
                                statusText = "Session VNC terminée",
                                lastError = t.message
                            )
                        }
                    }
                }
            }

            Result.success(Unit)
        } catch (t: Throwable) {
            val msg = t.message ?: t.javaClass.simpleName
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = false,
                    statusText = "Erreur VNC",
                    lastError = msg
                )
            }
            disconnectInternal()
            Result.failure(IllegalStateException(msg, t))
        }
    }

    private fun readRawRect(
        dis: DataInputStream,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        fbWidth: Int,
        fbHeight: Int
    ) {
        val raw = ByteArray(w * h * 4)
        dis.readFully(raw)
        var offset = 0
        for (row in 0 until h) {
            val dstY = y + row
            if (dstY in 0 until fbHeight) {
                val rowBase = dstY * fbWidth
                for (col in 0 until w) {
                    val dstX = x + col
                    if (dstX in 0 until fbWidth) {
                        val b = raw[offset].toInt() and 0xFF
                        val g = raw[offset + 1].toInt() and 0xFF
                        val r = raw[offset + 2].toInt() and 0xFF
                        pixelBuffer[rowBase + dstX] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    offset += 4
                }
            } else {
                offset += w * 4
            }
        }
    }

    private fun readCopyRect(
        dis: DataInputStream,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        fbWidth: Int,
        fbHeight: Int
    ) {
        val srcX = dis.readUnsignedShort()
        val srcY = dis.readUnsignedShort()
        val rowRange = if (y > srcY) (h - 1 downTo 0) else (0 until h)
        for (row in rowRange) {
            val sy = srcY + row
            val dy = y + row
            if (sy in 0 until fbHeight && dy in 0 until fbHeight) {
                val copyW = minOf(w, fbWidth - srcX, fbWidth - x).coerceAtLeast(0)
                if (copyW > 0) {
                    System.arraycopy(pixelBuffer, sy * fbWidth + srcX, pixelBuffer, dy * fbWidth + x, copyW)
                }
            }
        }
    }

    suspend fun sendPointerEvent(buttonMask: Int, x: Int, y: Int) = withContext(Dispatchers.IO) {
        val dos = output ?: return@withContext
        val st = _state.value
        val clampedX = x.coerceIn(0, (st.width - 1).coerceAtLeast(0))
        val clampedY = y.coerceIn(0, (st.height - 1).coerceAtLeast(0))
        runCatching {
            synchronized(writeLock) {
                dos.writeByte(5)
                dos.writeByte(buttonMask)
                dos.writeShort(clampedX)
                dos.writeShort(clampedY)
                dos.flush()
            }
        }
    }

    suspend fun sendKeyEvent(keysym: Int, down: Boolean) = withContext(Dispatchers.IO) {
        val dos = output ?: return@withContext
        runCatching {
            synchronized(writeLock) {
                dos.writeByte(4)
                dos.writeByte(if (down) 1 else 0)
                dos.writeShort(0)
                dos.writeInt(keysym)
                dos.flush()
            }
        }
    }

    suspend fun tapKey(keysym: Int) {
        sendKeyEvent(keysym, true)
        sendKeyEvent(keysym, false)
    }

    suspend fun sendText(text: String) {
        for (ch in text) {
            val sym = when (ch) {
                '\n', '\r' -> 0xFF0D
                '\t' -> 0xFF09
                else -> ch.code
            }
            tapKey(sym)
        }
    }

    fun disconnect() {
        disconnectInternal()
        _state.update { it.copy(isConnecting = false, isConnected = false, statusText = "Déconnecté") }
    }

    private fun disconnectInternal() {
        readerJob?.cancel()
        readerJob = null
        runCatching { output?.close() }
        output = null
        runCatching { socket?.close() }
        socket = null
    }

    private fun sendSetPixelFormat32Bpp(dos: DataOutputStream) {
        synchronized(writeLock) {
            dos.writeByte(0) // msgType
            dos.writeByte(0); dos.writeByte(0); dos.writeByte(0)
            dos.writeByte(32) // bpp
            dos.writeByte(24) // depth
            dos.writeByte(0) // little endian
            dos.writeByte(1) // true color
            dos.writeShort(255) // red max
            dos.writeShort(255) // green max
            dos.writeShort(255) // blue max
            dos.writeByte(16) // red shift
            dos.writeByte(8) // green shift
            dos.writeByte(0) // blue shift
            dos.writeByte(0); dos.writeByte(0); dos.writeByte(0)
            dos.flush()
        }
    }

    private fun sendSetEncodings(dos: DataOutputStream, encodings: IntArray) {
        synchronized(writeLock) {
            dos.writeByte(2)
            dos.writeByte(0)
            dos.writeShort(encodings.size)
            encodings.forEach { dos.writeInt(it) }
            dos.flush()
        }
    }

    private fun sendFramebufferUpdateRequest(
        dos: DataOutputStream,
        incremental: Boolean,
        x: Int,
        y: Int,
        w: Int,
        h: Int
    ) {
        synchronized(writeLock) {
            dos.writeByte(3)
            dos.writeByte(if (incremental) 1 else 0)
            dos.writeShort(x)
            dos.writeShort(y)
            dos.writeShort(w)
            dos.writeShort(h)
            dos.flush()
        }
    }

    private fun readString32(dis: DataInputStream): String {
        val len = dis.readInt().coerceIn(0, 8192)
        val bytes = ByteArray(len)
        dis.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    companion object {
        fun reverseByteBits(b: Byte): Byte {
            var v = b.toInt() and 0xFF
            var rev = 0
            for (i in 0 until 8) {
                rev = (rev shl 1) or (v and 1)
                v = v ushr 1
            }
            return rev.toByte()
        }

        fun encryptVncChallenge(challenge16: ByteArray, password: String): ByteArray {
            val rawKey = ByteArray(8)
            val passBytes = password.toByteArray(Charsets.ISO_8859_1)
            for (i in 0 until minOf(8, passBytes.size)) {
                rawKey[i] = reverseByteBits(passBytes[i])
            }
            val keySpec = DESKeySpec(rawKey)
            val key = SecretKeyFactory.getInstance("DES").generateSecret(keySpec)
            val cipher = Cipher.getInstance("DES/ECB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            return cipher.doFinal(challenge16.copyOf(16))
        }
    }
}
