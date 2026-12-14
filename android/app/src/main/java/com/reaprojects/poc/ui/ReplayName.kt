package com.reaprojects.poc.ui

/**
 * The name typed in the original's "GUARDAR" window (footage
 * `2026-11-12_06-36-37.mp4`: answering SI to the replay prompt opens a
 * window with the saved replays, a name field and GUARDAR / CANCELAR).
 * The replay list reads `replay_*.txt`, so the typed name is kept inside
 * that pattern.
 */
object ReplayName {
    const val PREFIX = "replay_"
    const val SUFFIX = ".txt"
    const val MAX_LENGTH = 24

    /** What the field accepts: letters, digits, space, `_` and `-`. */
    fun clean(input: String): String =
        input.filter { it.isLetterOrDigit() || it == ' ' || it == '_' || it == '-' }
            .trim()
            .take(MAX_LENGTH)
            .replace(' ', '_')

    /** `replay_<name>.txt`, or `replay_<fallback>.txt` when the name is blank. */
    fun fileName(input: String, fallback: String): String {
        val name = clean(input).ifEmpty { clean(fallback) }
        return PREFIX + name + SUFFIX
    }

    /** [fileName] made unique against [existing] by appending `_2`, `_3`... */
    fun unique(existing: Set<String>, fileName: String): String {
        if (fileName !in existing) return fileName
        val base = fileName.removeSuffix(SUFFIX)
        var n = 2
        while ("${base}_$n$SUFFIX" in existing) n++
        return "${base}_$n$SUFFIX"
    }

    /** The label shown in the window's list: the file name without prefix and suffix. */
    fun label(fileName: String): String =
        fileName.removePrefix(PREFIX).removeSuffix(SUFFIX).replace('_', ' ')
}
