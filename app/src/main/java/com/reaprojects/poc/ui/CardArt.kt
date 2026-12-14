package com.reaprojects.poc.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * Mini/full card art decoder with a per-id cache for the deck editor and
 * collection screen. Searches [packDirs] in order so cards owned from
 * another pack still resolve their art when that pack is installed.
 */
class CardArt(private val packDirs: List<File>) {

    private val cache = HashMap<Pair<Int, Boolean>, Bitmap?>()

    // Half the packs ship only full art; fall back so no card is silently
    // missing in the collection grid, deck editor or grave viewer.
    fun mini(id: Int): Bitmap? = get(id, mini = true) ?: get(id, mini = false)

    fun full(id: Int): Bitmap? = get(id, mini = false) ?: get(id, mini = true)

    @Synchronized
    private fun get(id: Int, mini: Boolean): Bitmap? {
        val key = id to mini
        if (cache.containsKey(key)) return cache[key]
        val base = if (mini) "${id}_mini" else id.toString()
        var found: Bitmap? = null
        for (dir in packDirs) {
            for (ext in arrayOf("webp", "bmp", "png")) {
                val file = File(File(dir, "cards"), "$base.$ext")
                if (file.isFile) {
                    found = BitmapFactory.decodeFile(file.absolutePath)
                    break
                }
            }
            if (found != null) break
        }
        cache[key] = found
        return found
    }
}
