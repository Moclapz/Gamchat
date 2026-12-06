package com.gamchat.app.data

/**
 * Gambia-first language catalog.
 *
 * `bcp47` is what we pass to Android TTS / SpeechRecognizer.
 * `code` is what we store in settings and what a model pack declares.
 *
 * Voice packs are *not* shipped in the APK. A language becomes fully offline only
 * when a TTS/ASR pack for it is installed from the Models screen.
 */
data class Language(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val bcp47: String,
    val shortLabel: String,
)

object Languages {

    val english = Language("en", "English", "English", "en-GB", "EN")

    val all: List<Language> = listOf(
        english,
        Language("fr", "French", "Français", "fr-FR", "FR"),
        Language("wo", "Wolof", "Wolof", "wo", "WO"),
        Language("mnk", "Mandinka", "Mandinkakan", "mnk", "MNK"),
        Language("ff", "Pulaar", "Pulaar", "ff", "FF"),
        Language("dyo", "Jola-Fonyi", "Joola", "dyo", "DYO"),
        Language("snk", "Soninke", "Sooninkanxanne", "snk", "SNK"),
    )

    fun byCode(code: String): Language = all.firstOrNull { it.code == code } ?: english
}
