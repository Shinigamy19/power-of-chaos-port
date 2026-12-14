package com.reaprojects.poc.data

/**
 * The language chosen on the game select. [art] is the suffix of the original
 * localized art (`menu_f_ani0`), [table] the one of its text tables
 * (`dlg_textfra.bin`).
 */
enum class GameLanguage(val code: String, val art: String, val table: String) {
    ES("es", "s", "spa"),
    EN("en", "e", "eng"),
    FR("fr", "f", "fra"),
    DE("de", "g", "ger"),
    IT("it", "i", "ita");

    companion object {
        @Volatile
        var current: GameLanguage = ES

        fun of(code: String?): GameLanguage = values().firstOrNull { it.code == code } ?: ES

        private val ART_TOKEN = Regex("([_#])[se](?=[0-9]*(?:_|/|$))")

        /**
         * Art paths to try for [relative], best first. Spanish asks for exactly
         * what the screen names; other languages try their own variant first.
         * `ti_ef_*` letters are effect families, not languages.
         */
        fun artCandidates(relative: String, language: GameLanguage = current): List<String> {
            if (language == ES || "ti_ef_" in relative) return listOf(relative)
            val localized = ART_TOKEN.replace(relative) { it.groupValues[1] + language.art }
            return if (localized == relative) listOf(relative) else listOf(localized, relative)
        }
    }
}
