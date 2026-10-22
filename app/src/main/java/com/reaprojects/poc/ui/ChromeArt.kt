package com.reaprojects.poc.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * Chrome-art decoder for the ORIGINAL title/janken bitmaps shipped in the
 * content bundles (S11.1/S11.6/T11b). Same caching style as [CardArt]:
 * one loader, bitmaps cached by pack-relative path, nothing recycled
 * aggressively.
 *
 * Paths are relative to the pack's `chrome/<y|k|j>/` tree (see
 * [Games.chromeDir]); both `.bmp` (BitmapFactory-decoded, the original
 * 24bpp art) and `.png` (e.g. kaiba's `titlelogo_e.png`, RGBA) resolve.
 *
 * [loadColorKey] supports the original's green-screen overlays: the
 * art uses pure `#00FF00` as transparency (verified on joey's
 * `joey_logo.bmp`), so those pixels are keyed out to alpha 0.
 */
class ChromeArt(private val packDirs: List<File>, private val charDir: String) {

    private val cache = HashMap<String, Bitmap?>()

    /** Plain art load; null when no pack ships the path. */
    fun load(relative: String): Bitmap? = get(relative, colorKey = false)

    /** Same as [load] but every `#00FF00` pixel becomes transparent. */
    fun loadColorKey(relative: String): Bitmap? = get(relative, colorKey = true)

    @Synchronized
    private fun get(relative: String, colorKey: Boolean): Bitmap? {
        val key = "$relative|$colorKey"
        if (cache.containsKey(key)) return cache[key]
        var found: Bitmap? = null
        outer@ for (dir in packDirs) {
            for (ext in arrayOf("bmp", "png")) {
                val file = File(File(dir, "chrome/$charDir"), "$relative.$ext")
                if (file.isFile) {
                    found = BitmapFactory.decodeFile(file.absolutePath)
                    if (found != null) break@outer
                }
            }
        }
        if (found != null && colorKey) found = chromaGreen(found)
        cache[key] = found
        return found
    }

    companion object {
        /** Pure green, the original's overlay transparency color. */
        const val GREEN_KEY = 0x00FF00

        /** Returns [source] with every exact GREEN_KEY pixel turned transparent. */
        fun chromaGreen(source: Bitmap): Bitmap {
            val width = source.width
            val height = source.height
            val pixels = IntArray(width * height)
            source.getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) {
                // Bitmap pixel format is ARGB: mask keeps RGB, drops alpha.
                if ((pixels[i] and 0x00FFFFFF) == GREEN_KEY) pixels[i] = 0
            }
            val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, width, 0, 0, width, height)
            return out
        }
    }
}
