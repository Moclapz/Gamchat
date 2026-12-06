package com.gamchat.app.tts

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.nio.LongBuffer

/**
 * VITS / MMS-TTS runner for a downloaded TTS pack.
 *
 * Expected pack layout (see docs/MODEL_PACKS.md):
 *   model.onnx      exported VITS model
 *   vocab.json      {"<pad>":0,"<unk>":1, ... ,"a":5, ...}
 *   config.json     optional, {"sampling_rate":16000}
 *
 * The model must accept input_ids (int64 [1, T]) and optionally attention_mask,
 * and return a float waveform ([1, 1, T] or [1, T]).
 *
 * This runner is intentionally conservative: if the pack does not match this
 * contract it returns an empty waveform instead of guessing.
 */
class VitsOnnxTtsEngine(private val dir: File) : AutoCloseable {

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var vocab: Map<String, Long> = emptyMap()
    private var unkId: Long = 1L

    var sampleRate: Int = 16_000
        private set

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load() = withContext(Dispatchers.IO) {
        val modelFile = dir.walkTopDown()
            .firstOrNull { it.isFile && it.extension == "onnx" && it.name.startsWith("model") }
            ?: dir.walkTopDown().firstOrNull { it.isFile && it.extension == "onnx" }
            ?: error("No .onnx model in pack ${dir.name}")

        val vocabFile = File(dir, "vocab.json").takeIf { it.exists() }
            ?: dir.walkTopDown().firstOrNull { it.isFile && it.name == "vocab.json" }
            ?: error("No vocab.json in pack ${dir.name}")

        vocab = parseVocab(vocabFile)
        unkId = vocab["<unk>"] ?: 1L

        File(dir, "config.json").takeIf { it.exists() }?.let { configFile ->
            runCatching {
                val config = json.parseToJsonElement(configFile.readText()).jsonObject
                (config["sampling_rate"] ?: config["sample_rate"])?.let {
                    (it as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull?.let { rate -> sampleRate = rate }
                }
            }
        }

        val environment = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        env = environment
        session = environment.createSession(modelFile.absolutePath, options)
    }

    suspend fun synthesize(text: String): FloatArray = withContext(Dispatchers.IO) {
        val environment = env ?: error("Engine not loaded")
        val ortSession = session ?: error("Engine not loaded")
        if (text.isBlank()) return@withContext FloatArray(0)

        val ids = tokenize(text)
        if (ids.isEmpty()) return@withContext FloatArray(0)

        val tensors = mutableMapOf<String, OnnxTensor>()
        val result = try {
            val inputIds = OnnxTensor.createTensor(
                environment,
                LongBuffer.wrap(ids),
                longArrayOf(1, ids.size.toLong()),
            )
            tensors["input_ids"] = inputIds

            if ("attention_mask" in ortSession.inputNames) {
                val mask = LongArray(ids.size) { 1L }
                tensors["attention_mask"] = OnnxTensor.createTensor(
                    environment,
                    LongBuffer.wrap(mask),
                    longArrayOf(1, mask.size.toLong()),
                )
            }

            ortSession.run(tensors)
        } finally {
            tensors.values.forEach { runCatching { it.close() } }
        }

        try {
            if (result.size() == 0) return@withContext FloatArray(0)
            extractWaveform(result.get(0).value)
        } finally {
            runCatching { result.close() }
        }
    }

    private fun extractWaveform(value: Any?): FloatArray {
        return when (value) {
            is FloatArray -> value
            is Array<*> -> {
                val first = value.firstOrNull()
                when (first) {
                    is FloatArray -> first
                    is Array<*> -> (first.firstOrNull() as? FloatArray) ?: FloatArray(0)
                    else -> FloatArray(0)
                }
            }
            else -> FloatArray(0)
        }
    }

    private fun tokenize(text: String): LongArray {
        val normalized = text.lowercase()
        val out = ArrayList<Long>(normalized.length)
        for (char in normalized) {
            out += vocab[char.toString()] ?: unkId
        }
        return out.toLongArray()
    }

    private fun parseVocab(file: File): Map<String, Long> {
        val root = json.parseToJsonElement(file.readText()).jsonObject
        val map = HashMap<String, Long>(root.size)
        for ((key, value) in root) {
            val id = (value as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull ?: continue
            map[key] = id
        }
        return map
    }

    override fun close() {
        runCatching { session?.close() }
        session = null
        env = null
    }
}
