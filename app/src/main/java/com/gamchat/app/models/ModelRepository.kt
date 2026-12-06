package com.gamchat.app.models

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Downloads and verifies model packs.
 *
 * A pack is a JSON manifest (ModelPack) + files. Every file is written to a temp
 * name, SHA-256 checked, then renamed. If a file has no checksum it is rejected
 * unless the manifest says so explicitly (we do not allow silent unverified packs).
 */
class ModelRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val client = OkHttpClient.Builder().build()

    private val modelsDir = File(appContext.filesDir, "models").apply { mkdirs() }
    private val installedFile = File(modelsDir, "installed.json")

    private val _catalog = MutableStateFlow<List<ModelPack>>(emptyList())
    private val _installed = MutableStateFlow<List<InstalledPack>>(emptyList())
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    val catalog: StateFlow<List<ModelPack>> = _catalog.asStateFlow()
    val installed: StateFlow<List<InstalledPack>> = _installed.asStateFlow()
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    init {
        _catalog.value = readCatalog()
        _installed.value = readInstalled()
    }

    fun isInstalled(packId: String): Boolean = _installed.value.any { it.pack.id == packId }

    fun packDir(pack: ModelPack): File = File(modelsDir, pack.id)

    fun installedPack(packId: String): InstalledPack? =
        _installed.value.firstOrNull { it.pack.id == packId }

    fun ttsPackFor(languageCode: String): InstalledPack? =
        _installed.value.firstOrNull { it.pack.isTts && it.pack.language == languageCode }

    suspend fun install(pack: ModelPack): Result<InstalledPack> = withContext(Dispatchers.IO) {
        try {
            require(pack.available) { "This pack is not published yet." }
            require(pack.files.isNotEmpty()) { "This pack has no published files yet." }
            require(pack.files.all { it.url.isNotBlank() }) { "This pack has no download URLs yet." }

            val dir = packDir(pack)
            dir.mkdirs()

            val totalBytes = pack.files.sumOf { it.bytes }.coerceAtLeast(1L)
            var completed = 0L

            for (file in pack.files) {
                require(file.sha256.isNotBlank()) { "Missing SHA-256 for ${file.path}" }
                val target = File(dir, file.path)
                target.parentFile?.mkdirs()
                val temp = File(target.parentFile, "${target.name}.part")
                download(file, temp) { read ->
                    val fraction = ((completed + read).toDouble() / totalBytes).toFloat()
                    _progress.value = _progress.value + (pack.id to fraction.coerceIn(0f, 1f))
                }
                val actual = sha256(temp)
                if (!actual.equals(file.sha256, ignoreCase = true)) {
                    temp.delete()
                    error("Checksum mismatch for ${file.path}")
                }
                if (!temp.renameTo(target)) {
                    temp.delete()
                    error("Could not move ${file.path} into place")
                }
                completed += maxOf(file.bytes, target.length())
            }

            val installed = InstalledPack(
                pack = pack,
                installedAt = System.currentTimeMillis(),
                bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
            )
            val next = _installed.value.filterNot { it.pack.id == pack.id } + installed
            _installed.value = next
            writeInstalled(next)
            _progress.value = _progress.value - pack.id
            Result.success(installed)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            _progress.value = _progress.value - pack.id
            throw cancelled
        } catch (t: Throwable) {
            _progress.value = _progress.value - pack.id
            Result.failure(t)
        }
    }

    suspend fun installFromManifestUrl(url: String): Result<InstalledPack> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val body = response.body?.string() ?: error("Empty manifest")
                val pack = json.decodeFromString(ModelPack.serializer(), body)
                install(pack).getOrThrow()
            }
        }
    }

    fun delete(packId: String) {
        scope.launch {
            runCatching { File(modelsDir, packId).deleteRecursively() }
            val next = _installed.value.filterNot { it.pack.id == packId }
            _installed.value = next
            writeInstalled(next)
        }
    }

    private fun download(file: ModelFile, target: File, onProgress: (Long) -> Unit) {
        val request = Request.Builder().url(file.url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} for ${file.path}")
            val body = response.body ?: error("Empty body for ${file.path}")
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    copyWithProgress(input, output, onProgress)
                }
            }
        }
    }

    private fun copyWithProgress(input: InputStream, output: java.io.OutputStream, onProgress: (Long) -> Unit) {
        val buffer = ByteArray(64 * 1024)
        var readTotal = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            readTotal += read
            onProgress(readTotal)
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readCatalog(): List<ModelPack> {
        return runCatching {
            val text = appContext.assets.open("model_catalog.json").bufferedReader().use { it.readText() }
            json.decodeFromString(CatalogFile.serializer(), text).packs
        }.getOrDefault(emptyList())
    }

    private fun readInstalled(): List<InstalledPack> {
        return runCatching {
            if (!installedFile.exists()) return emptyList()
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(InstalledPack.serializer()), installedFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun writeInstalled(packs: List<InstalledPack>) {
        runCatching {
            installedFile.writeText(
                json.encodeToString(kotlinx.serialization.builtins.ListSerializer(InstalledPack.serializer()), packs),
            )
        }
    }
}
