package com.reaprojects.poc.data

import java.io.File

/**
 * Translates the port's Spanish copy. Lines the original ships are taken from
 * its own text tables (same row in `dlg_text<lang>`); the port's own lines come
 * from [PortText]. Anything unknown stays in Spanish.
 */
object GameText {

    @Volatile
    private var official: Map<String, String> = emptyMap()

    private val MARKUP = Regex("@\\d?")
    private val SPACES = Regex("\\s+")
    private val SPECIFIER = Regex("%[sd]")

    private fun key(line: String) = SPACES.replace(MARKUP.replace(line, ""), " ").trim()

    /** Reads the pack's tables for the current language. */
    fun load(packDir: File) {
        val language = GameLanguage.current
        official = if (language == GameLanguage.ES) {
            emptyMap()
        } else {
            val spanish = rows(packDir, GameLanguage.ES.table)
            val target = rows(packDir, language.table)
            HashMap<String, String>().also { map ->
                spanish.zip(target).forEach { (from, to) ->
                    if (from.isNotBlank() && to.isNotBlank()) map.putIfAbsent(key(from), to)
                }
            }
        }
    }

    private fun rows(packDir: File, table: String): List<String> {
        val text = File(packDir, "chrome/bin#/dlg_text$table.bin")
        val index = File(packDir, "chrome/bin#/dlg_indx$table.bin")
        if (!text.isFile || !index.isFile) return emptyList()
        val bytes = text.readBytes()
        val offsets = index.readBytes()
        return (0 until offsets.size / 4).map { row ->
            var start = 0
            for (i in 3 downTo 0) start = (start shl 8) or (offsets[row * 4 + i].toInt() and 0xFF)
            if (start < 0 || start >= bytes.size) return@map ""
            var end = start
            while (end < bytes.size && bytes[end] != 0.toByte()) end++
            String(bytes, start, end - start, charset("windows-1252"))
        }
    }

    /** [spanish] in the current language, formatted with [args] when given. */
    fun tr(spanish: String, vararg args: Any?): String {
        val language = GameLanguage.current
        var line = spanish
        if (language != GameLanguage.ES) {
            val found = PortText.of(spanish, language)
                ?: official[key(spanish)]?.let { if ('@' in spanish) it else MARKUP.replace(it, "") }
            // A table row whose placeholders differ would crash the formatting.
            if (found != null && specifiers(found) == specifiers(spanish)) line = found
        }
        return if (args.isEmpty()) line else String.format(line, *args)
    }

    private fun specifiers(line: String) = SPECIFIER.findAll(line).map { it.value }.toList()
}
