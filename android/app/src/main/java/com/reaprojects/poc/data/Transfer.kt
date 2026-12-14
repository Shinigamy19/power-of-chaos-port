package com.reaprojects.poc.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Zip import of game packs and zip backup/restore of the player's progress. */
object Transfer {

    private val GAMES = listOf("yugi", "kaiba", "joey")
    private const val PROGRESS_ENTRY = "progress.txt"
    private val PROGRESS_KEY = Regex("(last|streak|stage)_(yugi|kaiba|joey)")
    private val SAVE_FILE = Regex("collection\\.bin|decks/(yugi|kaiba|joey)\\.json")
    private const val MAX_SAVE_ENTRY = 1 shl 20

    /**
     * Unpacks `<game>/...` entries into [root] and returns the games installed.
     * A game replaces its old folder only after the whole zip was read.
     */
    fun importPacks(input: InputStream, root: File): List<String> {
        val staging = File(root, ".import")
        staging.deleteRecursively()
        try {
            val base = staging.canonicalPath + File.separator
            ZipInputStream(input).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    val name = entry.name.replace('\\', '/')
                    if (entry.isDirectory || name.substringBefore('/') !in GAMES) return@forEach
                    val target = File(staging, name)
                    if (!target.canonicalPath.startsWith(base)) throw IOException("Unsafe entry: $name")
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
            return GAMES.filter { game ->
                val unpacked = File(staging, game)
                if (!File(unpacked, "catalog.json").isFile || !File(unpacked, "pools.bin").isFile) return@filter false
                swapIn(unpacked, File(root, game))
                true
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    /**
     * Puts [fresh] at [installed]. The old folder is renamed aside, never deleted
     * first: files copied over adb belong to another user and may not be deletable.
     */
    private fun swapIn(fresh: File, installed: File) {
        val old = File(installed.parentFile, ".old-${installed.name}-${System.nanoTime()}")
        if (installed.exists() && !installed.renameTo(old)) throw IOException("Could not replace ${installed.name}")
        if (!fresh.renameTo(installed)) {
            old.renameTo(installed)
            throw IOException("Could not install ${installed.name}")
        }
        old.deleteRecursively()
    }

    /** Writes the collection, the decks and the rival [progress] counters. */
    fun exportProgress(output: OutputStream, filesDir: File, progress: Map<String, Int>) {
        ZipOutputStream(output).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add(PROGRESS_ENTRY, progress.entries.joinToString("\n") { "${it.key}=${it.value}" }.toByteArray())
            (listOf("collection.bin") + GAMES.map { "decks/$it.json" }).forEach { name ->
                val file = File(filesDir, name)
                if (file.isFile) add(name, file.readBytes())
            }
        }
    }

    /**
     * Restores a backup over [filesDir] and returns its rival counters, or null
     * (nothing touched) when the zip is not a progress backup.
     */
    fun importProgress(input: InputStream, filesDir: File): Map<String, Int>? {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                val name = entry.name
                if (name != PROGRESS_ENTRY && !SAVE_FILE.matches(name)) return@forEach
                val buffer = ByteArray(MAX_SAVE_ENTRY + 1)
                var size = 0
                while (size < buffer.size) {
                    val read = zip.read(buffer, size, buffer.size - size)
                    if (read < 0) break
                    size += read
                }
                if (size > MAX_SAVE_ENTRY) throw IOException("Entry too large: $name")
                entries[name] = buffer.copyOf(size)
            }
        }
        val counters = entries.remove(PROGRESS_ENTRY) ?: return null
        File(filesDir, "decks").deleteRecursively()
        entries.forEach { (name, bytes) ->
            File(filesDir, name).apply { parentFile?.mkdirs() }.writeBytes(bytes)
        }
        return String(counters).lines().mapNotNull { line ->
            val key = line.substringBefore('=')
            val value = line.substringAfter('=', "").toIntOrNull()
            if (PROGRESS_KEY.matches(key) && value != null) key to value else null
        }.toMap()
    }
}
