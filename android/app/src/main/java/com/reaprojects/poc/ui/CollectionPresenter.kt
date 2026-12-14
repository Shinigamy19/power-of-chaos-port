package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

/**
 * One row of the collection screen (S10).
 *
 * Pool rows: [availableHere] true (owned or greyed-out/locked). Foreign
 * rows: owned but their mask lacks this game's bit — visible proof of
 * forward-only compatibility (unlocked elsewhere, unusable here).
 */
data class CollectionRow(
    val id: Int,
    val name: String,
    val copies: Int,
    val owned: Boolean,
    val availableHere: Boolean,
    /** Games whose bit the mask carries (empty when the id is unknown). */
    val usableGames: List<String>,
)

/** Pure list-building of the collection screen; the activity wires Views. */
object CollectionPresenter {

    val FOREIGN_SECTION: String get() = tr("Cartas de otros juegos")

    /** Pool section: every card of the current game's pool in order. */
    fun rows(
        poolIds: List<Int>,
        owned: Map<Int, Int>,
        maskById: Map<Int, Int>,
        gameBit: Int,
        names: Map<Int, String>,
    ): List<CollectionRow> = poolIds.map { id ->
        val copies = owned[id] ?: 0
        val mask = maskById[id]
        CollectionRow(
            id = id,
            name = names[id] ?: tr("Carta #%s", id),
            copies = copies,
            owned = copies > 0,
            availableHere = mask != null && (mask and gameBit) != 0,
            usableGames = gameNames(mask ?: 0),
        )
    }

    /**
     * "Cartas de otros juegos": owned cards whose mask LACKS the game's
     * bit (ids unknown to every loaded pack count as lacking — they are
     * shown with an empty usable-games list rather than hidden).
     */
    fun foreignRows(
        owned: Map<Int, Int>,
        maskById: Map<Int, Int>,
        gameBit: Int,
        names: Map<Int, String>,
    ): List<CollectionRow> = owned.entries
        .sortedBy { it.key }
        .mapNotNull { (id, copies) ->
            val mask = maskById[id]
            if (mask != null && (mask and gameBit) != 0) return@mapNotNull null
            CollectionRow(
                id = id,
                name = names[id] ?: tr("Carta #%s", id),
                copies = copies,
                owned = true,
                availableHere = false,
                usableGames = gameNames(mask ?: 0),
            )
        }

    /** Header "Colección: NN/POOL". */
    fun headerText(poolSize: Int, ownedInPool: Int): String = tr("Colección: %s/%s", ownedInPool, poolSize)

    // ------------------------------------------------------ paging + counter (S11.5)

    /** Cards per page: the painted 9x5 list_bg grid (measured, S11Frame). */
    const val PAGE_SIZE = CollectionFrame.PAGE_SIZE

    /** Pages needed for [total] items at [pageSize] per page (1 for empty/degenerate). */
    fun pageCount(total: Int, pageSize: Int): Int =
        if (total <= 0 || pageSize <= 0) 1 else (total + pageSize - 1) / pageSize

    /** One page of [items] in order; out-of-range pages clamp into [0, pages). */
    fun <T> pageSlice(items: List<T>, page: Int, pageSize: Int): List<T> {
        val size = if (pageSize <= 0) 1 else pageSize
        val start = page.coerceIn(0, pageCount(items.size, size) - 1) * size
        return items.subList(start, minOf(start + size, items.size))
    }

    /** "NN / MMM" owned-over-pool counter rendered with the original digit strips. */
    fun counterText(ownedInPool: Int, poolTotal: Int): String = "$ownedInPool/$poolTotal"

    /**
     * L172: the original alternates the counter with the owned percentage
     * (recording: "32/155" <-> "20.6%" about every 2.1 s), one decimal.
     */
    fun percentText(ownedInPool: Int, poolTotal: Int): String {
        val tenths = if (poolTotal <= 0) 0 else (ownedInPool * 1000L + poolTotal / 2) / poolTotal
        return "${tenths / 10}.${tenths % 10}%"
    }

    /** Milliseconds each counter form stays on screen (measured, ~32 frames at 15 fps). */
    const val COUNTER_SWAP_MS = 2100L

    /**
     * L172: x offset and width of '/', '.' or '%' in a list symbol strip
     * (`get_symbol` / `perce_symbol`). list_scene gives the three widths
     * (`"/.%",2桁ずつで幅`); they add up to each strip's width in all three
     * packs (yugi 11+5+20=36, kaiba 6+6+12=24, joey 13+9+16=38).
     */
    fun symbolSpan(ch: Char, widths: Triple<Int, Int, Int>): Pair<Int, Int>? = when (ch) {
        '/' -> 0 to widths.first
        '.' -> widths.first to widths.second
        '%' -> widths.first + widths.second to widths.third
        else -> null
    }

    /** L172: the detail box's stats line, numbers padded to 4 like the original ("ATK/ 500 DEF/1100"). */
    fun statsLine(atk: Int, def: Int): String = "ATK/%4d DEF/%4d".format(atk, def)

    // ------------------------------------------------------ digit strips (T16)

    /**
     * Width of ONE digit cell of a 10-glyph digit strip. Every strip in
     * the three packs divides evenly (`page_font` 150/180/120,
     * `get_font` 120/140, `perce_font` 80), and the T16 PIL column
     * probe verified that every glyph's ink stays inside its uniform
     * `width/10` cell — including kaiba's "irregular" `page_font`
     * (ink runs 1-17/22-31/.../163-179 of 180 are irregular INK inside
     * regular 18px cells). The per-game span tables pinned in
     * CollectionPresenterTest are exactly what this slicing reproduces.
     */
    fun digitCellWidth(stripWidth: Int): Int = stripWidth / 10

    /**
     * Top edge of a digit strip whose anchor y is its vertical CENTER
     * (`page_font` anchors). The painted page boxes only fit the strips
     * under this model: yugi's box interior is y553-571 (a 19px strip
     * top-anchored at 561 hung 9px below the box) and joey's hazard
     * plate interior is y560-588 (21px at top-576 spilled below);
     * kaiba ships no box and cannot contradict. The counter anchors use
     * the TOP-edge model instead (see [Games.ListChrome]) — kaiba's
     * back art ends at y=48 and its counter starts at y=50.
     */
    fun digitTop(anchorY: Int, stripHeight: Int): Int = anchorY - stripHeight / 2

    /**
     * Chroma key of a digit/symbol strip, decided by MAJORITY of its
     * corner samples (T16): the strips ship on flat chroma backgrounds
     * that differ per game — yugi page/get and kaiba perce on `#00FF00`
     * green, kaiba page_font on `#FF0000` red (the "9" glyph ink
     * touches one corner, 3-of-4 agreement must still key), joey
     * page_font on `#E40000`, joey get_font on `#8DD4FF` light blue.
     * Pre-T16 everything went through a hardcoded green key, so the
     * red/blue strips rendered as solid plates over the painted chrome.
     * Returns null when no chroma sample is present (a strip with real
     * baked corners) or when two chroma colors split evenly -> the
     * caller keeps the strip plain. Input is
     * [ChromeArt.cornerSamples] output (ARGB; only the low 24 RGB bits
     * compare).
     */
    fun stripKey(corners: IntArray): Int? {
        if (corners.isEmpty()) return null
        val counts = HashMap<Int, Int>()
        var chromaSamples = 0
        for (sample in corners) {
            val rgb = sample and 0x00FFFFFF
            if (rgb !in STRIP_CHROMA) continue
            counts[rgb] = (counts[rgb] ?: 0) + 1
            chromaSamples++
        }
        if (chromaSamples == 0) return null
        val best = counts.entries.maxByOrNull { it.value } ?: return null
        return if (best.value * 2 > chromaSamples) best.key else null
    }

    /**
     * The chroma palette measured on the six digit strips (T16 corner
     * probe): `#00FF00` green (yugi page/get, kaiba perce), `#FF0000`
     * red (kaiba page), `#E40000` red (joey page) and `#8DD4FF` light
     * blue (joey get). T16b: only these colors compete for the key, so
     * glyph ink touching the corner blocks cannot outvote the plate -
     * kaiba's `perce_font` yields 8 green + 8 white-ink samples and
     * must still key green.
     */
    private val STRIP_CHROMA = setOf(0x00FF00, 0xFF00FF, 0xFF0000, 0xE40000, 0x8DD4FF)

    /** Full game names for the mask's set bits, in game order. */
    fun gameNames(mask: Int): List<String> =
        Games.ALL.filterIndexed { index, _ -> (mask and (1 shl index)) != 0 }.map { it.second }
}
