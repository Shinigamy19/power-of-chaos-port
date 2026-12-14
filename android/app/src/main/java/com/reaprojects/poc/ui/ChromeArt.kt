package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameLanguage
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
 *
 * [loadAutoKeyed] (T13) picks the key per asset instead of hardcoding
 * green: it samples the four corners (2x2 pixels each) and keys out the
 * ONE key color all key-colored corner samples agree on - `#00FF00` green
 * (joey/yugi deck buttons) or `#FF00FF` magenta (kaiba list arrows).
 * A corner baked with real background instead of a key (kaiba's
 * `pe_yaji_*` ship one list-background corner) does NOT veto the key;
 * only zero key samples or BOTH key colors present leave the bitmap
 * plain. The decision lives in the pure [detectKeyColor].
 */
class ChromeArt(private val packDirs: List<File>, private val charDir: String) {

    private val cache = HashMap<String, Bitmap?>()

    /** A script file shipped beside the art (CP932 text), or null. */
    fun readText(relative: String): String? {
        for (dir in packDirs) {
            val file = File(File(dir, "chrome/$charDir"), relative)
            if (file.isFile) return String(file.readBytes(), charset("windows-31j"))
        }
        return null
    }

    /** Plain art load; null when no pack ships the path. */
    fun load(relative: String): Bitmap? = get(relative, null)

    /** Same as [load] but every `#00FF00` pixel becomes transparent. */
    fun loadColorKey(relative: String): Bitmap? = get(relative, GREEN_KEY)

    /**
     * T25: explicit chroma key for art whose matte is NOT one of the two
     * canonical keys - Joey's pre-duel bust `bust_up/start/reaction16`
     * sits on a palette green `(0, 255, 6)` (54% of its pixels, measured)
     * instead of exact `#00FF00`, so the corner-sampling auto key would
     * (correctly) leave it plain and show the matte box. The caller
     * passes the measured key; no global detection rule changes.
     */
    fun loadKeyed(relative: String, keyColor: Int): Bitmap? = get(relative, keyColor)

    /**
     * T20: art shipped on a pure `#FF0000` matte - `duel/life/lp_123.bmp`,
     * the ten 22x30 life-point glyphs. The glyph pixels themselves are
     * white/cream with a dark brown shadow (no red anywhere), so an exact
     * match keys the matte cleanly.
     */
    fun loadRedKeyed(relative: String): Bitmap? = get(relative, RED_KEY)

    /**
     * Auto-keyed art load (T13): decode as [load], sample the four corners
     * (2x2 each) via [cornerSamples], and decide with [detectKeyColor].
     * When a key color is detected the keyed copy comes from the regular
     * color-key path (cached per path+color); when detection is null the
     * PLAIN bitmap is returned unchanged - same instance, no copy.
     */
    fun loadAutoKeyed(relative: String): Bitmap? {
        val plain = load(relative) ?: return null
        val width = plain.width
        val height = plain.height
        val pixels = IntArray(width * height)
        plain.getPixels(pixels, 0, width, 0, 0, width, height)
        val key = detectKeyColor(cornerSamples(pixels, width, height)) ?: return plain
        return get(relative, key)
    }

    /**
     * Windows whose matte differs per game (green on Joey/Kaiba, purple on
     * Yugi): the key is whatever [cornerKey] finds, else the art stays plain.
     */
    fun loadCornerKeyed(relative: String): Bitmap? {
        val plain = load(relative) ?: return null
        val pixels = IntArray(plain.width * plain.height)
        plain.getPixels(pixels, 0, plain.width, 0, 0, plain.width, plain.height)
        return cornerKey(pixels, plain.width, plain.height)?.let { get(relative, it) } ?: plain
    }

    /**
     * T19: art shipped on a black matte (the RPS throw cut-outs). The
     * border-connected dark region becomes transparent via [floodKey],
     * so the hand survives with its own dark outline intact.
     */
    fun loadFloodKeyed(relative: String, threshold: Int = FLOOD_THRESHOLD): Bitmap? {
        val cacheKey = "$relative|flood:$threshold"
        if (cache.containsKey(cacheKey)) return cache[cacheKey]
        val plain = load(relative)
        val keyed = plain?.let { floodKey(it, threshold) }
        cache[cacheKey] = keyed
        return keyed
    }

    @Synchronized
    private fun get(relative: String, keyColor: Int?): Bitmap? {
        val cacheKey = "$relative|$keyColor"
        if (cache.containsKey(cacheKey)) return cache[cacheKey]
        var found: Bitmap? = null
        outer@ for (name in GameLanguage.artCandidates(relative)) {
            for (dir in packDirs) {
                for (ext in arrayOf("webp", "bmp", "png")) {
                    val file = File(File(dir, "chrome/$charDir"), "$name.$ext")
                    if (file.isFile) {
                        found = decodeFileSafely(file)
                        if (found != null) break@outer
                    }
                }
            }
        }
        if (found != null && keyColor != null) found = chromaKey(found, keyColor)
        cache[cacheKey] = found
        return found
    }

    /** Decode a BMP/PNG file, falling back to RGB_565 and downsampling when the
     *  default ARGB_8888 decode fails (large wallpapers/panels on some devices). */
    private fun decodeFileSafely(file: File): Bitmap? {
        return try {
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inMutable = false
                },
            )
        } catch (_: Exception) {
            null
        } ?: run {
            // Second attempt: downsample 2x to stay under any per-allocation limit.
            try {
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                        inSampleSize = 2
                        inMutable = false
                    },
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    companion object {
        /** Pure green, joey/yugi's overlay transparency color. */
        const val GREEN_KEY = 0x00FF00

        /** Pure magenta, kaiba's per-game overlay transparency color. */
        const val MAGENTA_KEY = 0xFF00FF

        /** Pure red, the matte behind `duel/life/lp_123.bmp`'s glyphs. */
        const val RED_KEY = 0xFF0000

        /**
         * T19: darkest channel ceiling for the black-matte flood key. Every
         * RPS cut-out's background sits at or below 40 and the hand's
         * outline is far brighter, so 40 separates them cleanly.
         */
        const val FLOOD_THRESHOLD = 40

        /**
         * Pure decision behind [loadAutoKeyed]: [corners] holds the sampled
         * corner pixels (ARGB; only the low 24 RGB bits are compared, alpha
         * is ignored). Returns the ONE key color every key-colored sample
         * agrees on; null when no sample is a key color (plain passthrough)
         * or when both known keys appear (corners disagree).
         */
        fun detectKeyColor(corners: IntArray): Int? {
            var key: Int? = null
            for (sample in corners) {
                val rgb = sample and 0x00FFFFFF
                if (rgb != GREEN_KEY && rgb != MAGENTA_KEY) continue
                if (key == null) key = rgb else if (key != rgb) return null
            }
            return key
        }

        /**
         * The top-left colour when it is saturated (a matte, not paint) and
         * covers at least 3% of the border; null for opaque art.
         */
        fun cornerKey(pixels: IntArray, width: Int, height: Int): Int? {
            val corner = pixels[0] and 0x00FFFFFF
            val channels = intArrayOf(corner shr 16, (corner shr 8) and 0xFF, corner and 0xFF)
            if (channels.max() < 150 || channels.max() - channels.min() < 120) return null
            var hits = 0
            for (x in 0 until width) for (y in intArrayOf(0, height - 1)) {
                if ((pixels[y * width + x] and 0x00FFFFFF) == corner) hits++
            }
            for (y in 0 until height) for (x in intArrayOf(0, width - 1)) {
                if ((pixels[y * width + x] and 0x00FFFFFF) == corner) hits++
            }
            return if (hits * 100 >= 3 * 2 * (width + height)) corner else null
        }

        /**
         * Pure sampling: the 2x2 block of each of the four corners of a
         * row-major ARGB buffer, in TL, TR, BL, BR order (4 * cw * ch
         * values; blocks shrink to the image on 1-pixel-wide/tall art).
         */
        fun cornerSamples(pixels: IntArray, width: Int, height: Int): IntArray {
            val cw = minOf(2, width)
            val ch = minOf(2, height)
            val xs = intArrayOf(0, width - cw, 0, width - cw)
            val ys = intArrayOf(0, 0, height - ch, height - ch)
            val out = IntArray(4 * cw * ch)
            var at = 0
            for (corner in 0 until 4) {
                for (dy in 0 until ch) {
                    val row = (ys[corner] + dy) * width + xs[corner]
                    for (dx in 0 until cw) out[at++] = pixels[row + dx]
                }
            }
            return out
        }

        /** Returns [source] with every exact [keyColor] RGB pixel transparent. */
        fun chromaKey(source: Bitmap, keyColor: Int): Bitmap {
            val width = source.width
            val height = source.height
            val pixels = IntArray(width * height)
            source.getPixels(pixels, 0, width, 0, 0, width, height)
            val keyed = keyPixels(pixels, keyColor)
            val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            out.setPixels(keyed, 0, width, 0, 0, width, height)
            return out
        }

        /** Returns [source] with every exact GREEN_KEY pixel turned transparent. */
        fun chromaGreen(source: Bitmap): Bitmap = chromaKey(source, GREEN_KEY)

        /**
         * T19: transparent-background key for art shipped on a BLACK
         * matte instead of a chroma color - the RPS throw cut-outs
         * (`jya_*_4`/`jya_*_5`) draw the hand over a near-black gradient
         * whose exact value varies, so neither an exact match nor a
         * corner average works. [floodMask] marks the dark region
         * CONNECTED to the border; everything else (the hand) survives.
         */
        fun floodKey(source: Bitmap, threshold: Int): Bitmap {
            val width = source.width
            val height = source.height
            val pixels = IntArray(width * height)
            source.getPixels(pixels, 0, width, 0, 0, width, height)
            val mask = floodMask(pixels, width, height, threshold)
            val out = IntArray(pixels.size) { i -> if (mask[i]) 0 else pixels[i] }
            val keyed = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            keyed.setPixels(out, 0, width, 0, 0, width, height)
            return keyed
        }

        /**
         * Pure mask behind [floodKey]: true for every pixel whose brightest
         * channel is at most [threshold] AND that is 4-connected to the
         * image border through such pixels. Interior dark pixels (the
         * hand's outline, shadows inside the silhouette) stay opaque.
         */
        fun floodMask(pixels: IntArray, width: Int, height: Int, threshold: Int): BooleanArray {
            val dark = BooleanArray(pixels.size) { i ->
                val p = pixels[i]
                val maxChannel = maxOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
                maxChannel <= threshold
            }
            val mask = BooleanArray(pixels.size)
            val stack = IntArray(pixels.size)
            var top = 0
            fun push(index: Int) {
                if (dark[index] && !mask[index]) {
                    mask[index] = true
                    stack[top++] = index
                }
            }
            for (x in 0 until width) {
                push(x)
                push((height - 1) * width + x)
            }
            for (y in 0 until height) {
                push(y * width)
                push(y * width + width - 1)
            }
            while (top > 0) {
                val index = stack[--top]
                val x = index % width
                val y = index / width
                if (x > 0) push(index - 1)
                if (x < width - 1) push(index + 1)
                if (y > 0) push(index - width)
                if (y < height - 1) push(index + width)
            }
            return mask
        }

        private fun round565(rgb: Int): Int {
            fun ch(v: Int, bits: Int) = (v shr (8 - bits)).let { (it shl (8 - bits)) or (it shr (2 * bits - 8)) }
            return (ch(rgb shr 16 and 255, 5) shl 16) or (ch(rgb shr 8 and 255, 6) shl 8) or ch(rgb and 255, 5)
        }

        /**
         * Pure transform used by [chromaKey]: a COPY of [pixels] with every
         * pixel whose RGB equals [keyColor] set to 0 (transparent); the
         * input array is never mutated and non-key pixels are preserved
         * bit for bit.
         */
        fun keyPixels(pixels: IntArray, keyColor: Int): IntArray {
            // T43 (S14.6): mask the KEY too, not only the pixel - callers
            // may pass 32-bit colors (Color.WHITE = 0xFFFFFFFF), which
            // never matched the 24-bit pixel mask and left white mattes
            // unkeyed (the deck pile's white wedge through the chassis'
            // green hole).
            val key = keyColor and 0x00FFFFFF
            // RGB_565 decoding rounds the matte (Joey's 0,255,6 becomes 0,255,0), so accept both.
            val rounded = round565(key)
            return IntArray(pixels.size) { i ->
                // Bitmap pixel format is ARGB: mask keeps RGB, drops alpha.
                val rgb = pixels[i] and 0x00FFFFFF
                if (rgb == key || rgb == rounded) 0 else pixels[i]
            }
        }
    }
}
