package com.reaprojects.poc.data

import com.reaprojects.poc.engine.EngineBridge
import java.io.File

/**
 * Persists the single shared card collection (S10) as `collection.bin`
 * using the engine's binary format (u8 version + u16 count + u16 id/u8
 * copies pairs — core/include/poc/duel/collection.hpp). One store serves
 * all three game packs.
 */
class CollectionStore(private val engine: EngineBridge, private val file: File) {

    var handle: Long = 0L
        private set

    /** Loads the persisted collection, or creates an empty one. */
    fun load(): Long {
        handle = if (file.isFile) {
            engine.collectionFromBytes(file.readBytes())
        } else {
            engine.collectionCreate()
        }
        return handle
    }

    /** Number of distinct owned cards. */
    fun count(): Int {
        if (handle == 0L) return 0
        val bytes = engine.collectionToBytes(handle)
        return if (bytes.size >= 3) {
            (bytes[1].toInt() and 0xFF) or ((bytes[2].toInt() and 0xFF) shl 8)
        } else {
            0
        }
    }

    /**
     * Owned ids with their copy counts, read from the engine's binary
     * format (u8 version + u16 count + u16 id/u8 copies, ascending id).
     * Malformed payloads yield an empty map rather than garbage counts.
     */
    fun copiesById(): Map<Int, Int> {
        if (handle == 0L) return emptyMap()
        val bytes = engine.collectionToBytes(handle)
        if (bytes.size < 3) return emptyMap()
        val count = (bytes[1].toInt() and 0xFF) or ((bytes[2].toInt() and 0xFF) shl 8)
        if (bytes.size < 3 + 3 * count) return emptyMap()
        val out = LinkedHashMap<Int, Int>(count)
        for (i in 0 until count) {
            val pos = 3 + 3 * i
            val id = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)
            out[id] = bytes[pos + 2].toInt() and 0xFF
        }
        return out
    }

    /** Writes the current collection bytes to disk. */
    fun persist(): ByteArray {
        check(handle != 0L) { "CollectionStore.load() not called" }
        val bytes = engine.collectionToBytes(handle)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return bytes
    }

    fun close() {
        if (handle != 0L) {
            engine.collectionDestroy(handle)
            handle = 0L
        }
    }
}
