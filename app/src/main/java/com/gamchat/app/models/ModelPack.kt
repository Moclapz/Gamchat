package com.gamchat.app.models

import kotlinx.serialization.Serializable

@Serializable
data class ModelFile(
    val path: String,
    val url: String = "",
    val sha256: String = "",
    val bytes: Long = 0,
)

@Serializable
data class ModelPack(
    val id: String,
    val name: String,
    val type: String, // "tts" | "asr"
    val language: String,
    val version: Int = 1,
    val engine: String = "",
    val sampleRate: Int = 16000,
    val license: String = "",
    val commercialUse: Boolean = false,
    val downloadSizeMb: Int = 0,
    val minRamMb: Int = 0,
    val description: String = "",
    val available: Boolean = true,
    val files: List<ModelFile> = emptyList(),
) {
    val isTts: Boolean get() = type == "tts"
    val isAsr: Boolean get() = type == "asr"
    val publishable: Boolean get() = available && files.isNotEmpty() && files.all { it.url.isNotBlank() }
}

@Serializable
data class InstalledPack(
    val pack: ModelPack,
    val installedAt: Long,
    val bytes: Long,
)

@Serializable
data class CatalogFile(
    val version: Int = 1,
    val packs: List<ModelPack> = emptyList(),
)
