package com.example.domain

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.data.db.LocalLlmModelDao
import com.example.data.db.LocalLlmModelEntity
import com.example.data.runtime.RealAptEngine
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class DeviceRamInfo(
    val totalMb: Long,
    val availableMb: Long,
    val lowMemory: Boolean
)

data class LocalLlmStatus(
    val loadedModelId: String? = null,
    val loadedModelName: String? = null,
    val isDownloadingId: String? = null,
    val downloadProgress: Float = 0f,
    val downloadBytesText: String = "",
    val isGenerating: Boolean = false,
    val lastTokensPerSec: Float? = null,
    val lastError: String? = null
)

data class LocalGenerationResult(
    val text: String,
    val tokensGenerated: Int,
    val tokensPerSecond: Float,
    val promptEvalTimeMs: Long,
    val generateTimeMs: Long
)

class LocalLlmEngine(
    private val context: Context,
    private val modelDao: LocalLlmModelDao
) {
    private val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }
    private val jniMutex = Mutex()
    private var loadedHandle: LlamaModel? = null
    @Volatile
    private var activeDownloadCall: Call? = null

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _status = MutableStateFlow(LocalLlmStatus())
    val status: StateFlow<LocalLlmStatus> = _status.asStateFlow()

    fun readDeviceRamInfo(): DeviceRamInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        return DeviceRamInfo(
            totalMb = (info.totalMem / (1024L * 1024L)).coerceAtLeast(512L),
            availableMb = (info.availMem / (1024L * 1024L)).coerceAtLeast(128L),
            lowMemory = info.lowMemory
        )
    }

    fun isModelLoaded(): Boolean = loadedHandle?.isLoaded == true

    suspend fun downloadModel(model: LocalLlmModelEntity): Result<LocalLlmModelEntity> = withContext(Dispatchers.IO) {
        if (model.downloadUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("URL de téléchargement absente."))
        }
        val destFile = File(modelsDir, model.fileName)
        val partFile = File(modelsDir, "${model.fileName}.part")

        _status.update {
            it.copy(
                isDownloadingId = model.id,
                downloadProgress = 0f,
                downloadBytesText = "Connexion à Hugging Face...",
                lastError = null
            )
        }

        try {
            val req = Request.Builder()
                .url(model.downloadUrl)
                .header("User-Agent", "ShellDesk-Android/2.0")
                .build()
            val call = httpClient.newCall(req)
            activeDownloadCall = call

            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Erreur HTTP ${resp.code} ${resp.message}")
                }
                val body = resp.body ?: throw IllegalStateException("Réponse vide du serveur")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: model.expectedSizeBytes
                var downloaded = 0L
                val buf = ByteArray(64 * 1024)
                var lastUiUpdateMs = 0L

                FileOutputStream(partFile).use { fos ->
                    body.byteStream().use { input ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            fos.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdateMs >= 180L) {
                                lastUiUpdateMs = now
                                val pct = if (totalBytes > 0L) (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                                val text = "${RealAptEngine.formatBytes(downloaded)} / ${RealAptEngine.formatBytes(totalBytes)}"
                                _status.update {
                                    it.copy(downloadProgress = pct, downloadBytesText = text)
                                }
                            }
                        }
                    }
                }
            }

            if (!isValidGgufFile(partFile)) {
                partFile.delete()
                throw IllegalStateException("Fichier téléchargé invalide (en-tête GGUF absent).")
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }

            val updated = model.copy(
                localFilePath = destFile.absolutePath,
                downloadedBytes = destFile.length(),
                expectedSizeBytes = destFile.length(),
                isDownloaded = true
            )
            modelDao.upsert(updated)
            _status.update {
                it.copy(isDownloadingId = null, downloadProgress = 1f, downloadBytesText = "", lastError = null)
            }
            Result.success(updated)
        } catch (t: Throwable) {
            partFile.delete()
            val msg = if (t is CancellationException) "Téléchargement annulé" else (t.message ?: "Échec du téléchargement")
            _status.update {
                it.copy(isDownloadingId = null, downloadProgress = 0f, downloadBytesText = "", lastError = msg)
            }
            Result.failure(IllegalStateException(msg, t))
        } finally {
            activeDownloadCall = null
        }
    }

    fun cancelDownload() {
        runCatching { activeDownloadCall?.cancel() }
        _status.update { it.copy(isDownloadingId = null, downloadProgress = 0f, downloadBytesText = "") }
    }

    suspend fun importGgufFromUri(uri: Uri): Result<LocalLlmModelEntity> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var displayName = "modele_local_${System.currentTimeMillis()}.gguf"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val raw = cursor.getString(idx)
                        if (!raw.isNullOrBlank()) displayName = raw
                    }
                }
            }

            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .let { if (it.endsWith(".gguf", ignoreCase = true)) it else "$it.gguf" }
            val destFile = File(modelsDir, safeName)

            resolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(4)
                val headRead = input.read(header)
                if (headRead < 4 || !isValidGgufHeader(header)) {
                    throw IllegalArgumentException("Le fichier sélectionné n'est pas un modèle GGUF valide (magie GGUF absente).")
                }
                FileOutputStream(destFile).use { fos ->
                    fos.write(header, 0, headRead)
                    input.copyTo(fos, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("Impossible d'ouvrir le fichier sélectionné.")

            val entity = LocalLlmModelEntity(
                id = "custom_${safeName.lowercase()}",
                displayName = safeName.removeSuffix(".gguf"),
                family = if (safeName.contains("lfm", ignoreCase = true)) "LFM" else "GGUF Local",
                quantization = Regex("(Q\\d+_[A-Z0-9_]+)", RegexOption.IGNORE_CASE).find(safeName)?.value?.uppercase() ?: "GGUF",
                fileName = safeName,
                localFilePath = destFile.absolutePath,
                expectedSizeBytes = destFile.length(),
                downloadedBytes = destFile.length(),
                minRamMb = 2560L,
                isDownloaded = true,
                isPreset = false
            )
            modelDao.upsert(entity)
            Result.success(entity)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun deleteModel(model: LocalLlmModelEntity) = withContext(Dispatchers.IO) {
        if (_status.value.loadedModelId == model.id) {
            unloadModel()
        }
        if (model.localFilePath.isNotBlank()) {
            runCatching { File(model.localFilePath).delete() }
        }
        if (model.isPreset) {
            modelDao.upsert(model.copy(isDownloaded = false, downloadedBytes = 0L, localFilePath = ""))
        } else {
            modelDao.deleteById(model.id)
        }
    }

    suspend fun loadModel(model: LocalLlmModelEntity): Result<String> = withContext(Dispatchers.IO) {
        if (!isArm64Supported()) {
            val msg = "Inférence GGUF native (libllama_jni.so) requiert un appareil arm64-v8a. Sur cet émulateur (${Build.SUPPORTED_ABIS.joinToString()}), utilisez l'onglet API Ollama / OpenAI."
            _status.update { it.copy(lastError = msg) }
            return@withContext Result.failure(UnsupportedOperationException(msg))
        }
        val file = File(model.localFilePath)
        if (!model.isDownloaded || !file.exists() || !isValidGgufFile(file)) {
            return@withContext Result.failure(IllegalStateException("Fichier GGUF manquant ou invalide."))
        }
        val ram = readDeviceRamInfo()
        if (ram.availableMb < 750L) {
            val msg = "RAM disponible trop faible (${ram.availableMb} Mo). Fermez des apps avant de charger ${model.displayName}."
            _status.update { it.copy(lastError = msg) }
            return@withContext Result.failure(IllegalStateException(msg))
        }

        jniMutex.withLock {
            try {
                loadedHandle?.let { existing ->
                    runCatching { Llama.releaseModel(existing) }
                    loadedHandle = null
                }
                val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 6)
                val config = LlamaConfig(
                    contextSize = 2048,
                    threads = threads,
                    gpuLayers = 0,
                    temperature = 0.35f,
                    topP = 0.9f,
                    topK = 40,
                    seed = -1
                )
                val handle = Llama.loadModel(file.absolutePath, config)
                loadedHandle = handle
                _status.update {
                    it.copy(
                        loadedModelId = model.id,
                        loadedModelName = model.displayName,
                        lastError = null
                    )
                }
                Result.success("${model.displayName} chargé ($threads threads, RAM libre ${ram.availableMb} Mo)")
            } catch (t: Throwable) {
                val msg = "Échec chargement GGUF : ${t.message ?: t.javaClass.simpleName}"
                _status.update { it.copy(loadedModelId = null, loadedModelName = null, lastError = msg) }
                Result.failure(IllegalStateException(msg, t))
            }
        }
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        jniMutex.withLock {
            loadedHandle?.let { runCatching { Llama.releaseModel(it) } }
            loadedHandle = null
            _status.update { it.copy(loadedModelId = null, loadedModelName = null) }
        }
    }

    suspend fun generateChat(
        prompt: String,
        systemPrompt: String = "Tu es l'assistant technique local de ShellDesk. Réponds en français de façon claire, structurée et concise.",
        maxTokens: Int = 512
    ): Result<LocalGenerationResult> = withContext(Dispatchers.IO) {
        jniMutex.withLock {
            val handle = loadedHandle
                ?: return@withContext Result.failure(IllegalStateException("Aucun modèle GGUF chargé en mémoire."))
            _status.update { it.copy(isGenerating = true, lastError = null) }
            try {
                val res = Llama.complete(
                    model = handle,
                    prompt = prompt,
                    systemPrompt = systemPrompt,
                    maxTokens = maxTokens
                )
                val out = LocalGenerationResult(
                    text = res.text.trim(),
                    tokensGenerated = res.tokensGenerated,
                    tokensPerSecond = res.tokensPerSecond,
                    promptEvalTimeMs = res.promptEvalTimeMs,
                    generateTimeMs = res.generateTimeMs
                )
                _status.update {
                    it.copy(isGenerating = false, lastTokensPerSec = res.tokensPerSecond, lastError = null)
                }
                Result.success(out)
            } catch (t: Throwable) {
                val msg = "Erreur inférence locale : ${t.message ?: t.javaClass.simpleName}"
                _status.update { it.copy(isGenerating = false, lastError = msg) }
                Result.failure(IllegalStateException(msg, t))
            }
        }
    }

    companion object {
        fun isValidGgufHeader(bytes: ByteArray): Boolean =
            bytes.size >= 4 &&
                bytes[0] == 'G'.code.toByte() &&
                bytes[1] == 'G'.code.toByte() &&
                bytes[2] == 'U'.code.toByte() &&
                bytes[3] == 'F'.code.toByte()

        fun isValidGgufFile(file: File): Boolean {
            if (!file.exists() || !file.isFile || file.length() < 64L) return false
            val header = ByteArray(4)
            val n = runCatching { FileInputStream(file).use { it.read(header) } }.getOrDefault(0)
            return n == 4 && isValidGgufHeader(header)
        }

        fun isArm64Supported(): Boolean =
            Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }
    }
}
