package com.reaprojects.poc.ui

/**
 * The three content packs (S8) and their pool-mask bits (S10:
 * bit0 yugi, bit1 kaiba, bit2 joey — forward-only compatibility).
 */
object Games {

    val ALL: List<Pair<String, String>> = listOf(
        "yugi" to "Yugi the Destiny",
        "kaiba" to "Kaiba the Revenge",
        "joey" to "Joey the Passion",
    )

    fun label(game: String): String = ALL.firstOrNull { it.first == game }?.second ?: game

    /** Ordinal matching the core Game enum (0=Yugi, 1=Kaiba, 2=Joey). */
    fun ordinal(game: String): Int = ALL.indexOfFirst { it.first == game }.coerceAtLeast(0)

    /** Pool-mask bit of the game. */
    fun bit(game: String): Int = 1 shl ordinal(game)

    /**
     * Subfolder of the bundle's `chrome/` tree holding this game's
     * original title/janken art (S11/T11b): y/ (yugi), k/ (kaiba),
     * j/ (joey).
     */
    fun chromeDir(game: String): String = when (game) {
        "kaiba" -> "k"
        "joey" -> "j"
        else -> "y"
    }

    /**
     * RPS "Selecciona tu mano" header art (S11.6/T12), relative to
     * `chrome/<y|k|j>/`. Evidence (bundle `janken/` folders, decoded
     * visually + CP932 `janken.txt`): yugi/joey bake the Spanish header
     * into the 400x100 mid strip `bg_mid_m2_s` (its `_e` twin reads
     * "select your hand"); kaiba ships only the English mid strip but
     * its extension block adds `jya_select2{e,f,g,i,s}.png` with
     * `janken.txt // SELECT YOUR HAND`, and the `_s` PNG (351x50,
     * transparent) reads "Selecciona tu mano". Callers fall back to the
     * literal text header when the art does not resolve.
     */
    fun rpsHeader(game: String): String = when (game) {
        "kaiba" -> "janken/jya_select2s"
        else -> "janken/bg_mid_m2_s"
    }

    // ------------------------------------------- S11.1 title block origins (T15)

    /** Top-left corner of one title-screen block, in 800x600 canvas coords. */
    data class BlockOrigin(val x: Int, val y: Int)

    /**
     * Original top-left coords of the MAIN menu block per game, read
     * from each bundle's packed CP932 `chrome/<y|k|j>/title/title.txt`
     * (line 11, `menu_?_ani0.bmp` + 6-digit XXXYYY coord):
     * - yugi `menu_?_ani0.bmp 227331` -> (227, 331)
     * - kaiba `menu_?_ani0.bmp 227330` -> (227, 330)
     * - joey `menu_?_ani0.bmp 200320` -> (200, 320)
     *
     * These anchors are the layout truth of the original (T15): the x
     * anchor IS the horizontally centered position of each block
     * ((800-347)/2 = 227 for the 347px yugi/kaiba blocks,
     * (800-400)/2 = 200 for joey's 400px block) and the y anchor
     * (320-331) sits in the LOWER half of the canvas — below the title
     * logo, "título arriba y menú abajo" (user, with the original
     * screenshots). The T12 centered column matched this by coincidence
     * for kaiba/joey but placed yugi's block ON TOP of its logo (yugi's
     * logo is baked into the background art with no overlay), which is
     * why the absolute coords pin it.
     */
    fun menuBlockOrigin(game: String): BlockOrigin = when (game) {
        "kaiba" -> BlockOrigin(227, 330)
        "joey" -> BlockOrigin(200, 320)
        else -> BlockOrigin(227, 331)
    }

    /**
     * Original top-left coords of the DUEL-MODE SUBMENU block per game,
     * from the same packed CP932 `title.txt` (line 19):
     * - yugi `menu_?_duel.bmp 227343` -> (227, 343)
     * - kaiba `menu_?_duel.bmp 227330` -> (227, 330)
     * - joey `menu_?_d_ani0.bmp 200320` -> (200, 320) — joey ships no
     *   `_duel` file; its `d_ani0` rest frame carries the same anchor
     *   as its main block.
     */
    fun duelBlockOrigin(game: String): BlockOrigin = when (game) {
        "kaiba" -> BlockOrigin(227, 330)
        "joey" -> BlockOrigin(200, 320)
        else -> BlockOrigin(227, 343)
    }

    // ------------------------------------------- S11.4 deck screen (T11d)

    /**
     * Deck-screen button anchors from the bundled `deck_c/btn_*.txt`
     * configs (6-digit XXXYYY = x then y): yugi export 007059 /
     * import 112059 / back 060553, kaiba 017055 / 107055 / 060553,
     * joey 010059 / 112059 / 061548. Art sizes are read from the
     * loaded bitmaps at runtime (each game ships a different size).
     */
    data class DeckButtons(
        val exportX: Int, val exportY: Int,
        val importX: Int, val importY: Int,
        val backX: Int, val backY: Int,
    )

    fun deckButtons(game: String): DeckButtons = when (game) {
        "kaiba" -> DeckButtons(17, 55, 107, 55, 60, 553)
        "joey" -> DeckButtons(10, 59, 112, 59, 61, 548)
        else -> DeckButtons(7, 59, 112, 59, 60, 553)
    }

    /**
     * Chrome-relative path of the parchment wallpaper. `deck_c/kabegami.txt`
     * leads with `kabegami_c_2` for kaiba and `kabegami_c` for yugi/joey
     * (first entry = bottom layer), so the same order picks the art here.
     */
    fun deckWallpaper(game: String): String = when (game) {
        "kaiba" -> "deck_c/kabegami/kabegami_c_2"
        else -> "deck_c/kabegami/kabegami_c"
    }

    // ------------------------------------------- S11.5 card list (T11d)

    /**
     * Per-game card-list chrome: anchors read from `list/list_scene.txt`
     * (6-digit XXXYYY) and art paths following each game's naming scheme
     * (yugi/kaiba use `list_name_*`/`back_on_*`; joey uses `*_cardlistmoji2`
     * / `*_back1`). `{l}` is the language suffix - the port renders in
     * Spanish so callers resolve it to "s" first, then plain, then "e".
     * Kaiba's counter strip is `perce_font` (its `list_scene.txt` name),
     * yugi/joey use `get_font`.
     *
     * T16 counter-anchor correction: the "収集率フォント, 表示右上位置"
     * (collection-rate font, display top-right) entries are
     * get_font 761080 (yugi) / perce_font 790050 (kaiba) /
     * get_font 697030 (joey), and the anchor is the counter's
     * TOP-RIGHT corner: right-align the row to x, top edge at y.
     * Kaiba pins the top-edge model — its back art ends at y=48 and
     * the counter starts at y=50 (centering the strip on the anchor
     * would overlap the art). The pre-T16 right edges (786/786/684)
     * were invented and pushed the counter off its anchor; the yugi
     * strip at the true edge 761 spans x677..761 under its back art.
     *
     * `counterSlashColor` matches each game's strip ink (T16 strip
     * probes: yugi get_font digits are tan/orange, kaiba perce_font
     * and joey get_font digits are white) so the matched-text "/" of
     * "N/M" does not clash on the blue/brick chrome; it is now only the
     * fallback. L172: the `get_symbol` / `perce_symbol` strip IS the
     * counter's "/", "." and "%" source: list_scene's `"/.%",2桁ずつで幅`
     * gives the three glyph WIDTHS (yugi 11/5/20, kaiba 6/6/12, joey
     * 13/9/16), which add up to each strip's width exactly (36, 24, 38 px);
     * the earlier reading as anchor coordinates was wrong.
     */
    data class ListChrome(
        val titleX: Int, val titleY: Int,
        val titlePath: String,
        val backX: Int, val backY: Int,
        val backOnPath: String,
        val backOffPath: String,
        val prevX: Int, val prevY: Int,
        val nextX: Int, val nextY: Int,
        val prevPath: String,
        val nextPath: String,
        val pageCurrentX: Int,
        val pageTotalX: Int,
        val pageY: Int,
        val counterRight: Int,
        val counterY: Int,
        val counterPath: String,
        val counterSlashColor: Int,
        val pageFontPath: String,
        val symbolPath: String,
        val symbolWidths: Triple<Int, Int, Int>,
    )

    fun listChrome(game: String): ListChrome = when (game) {
        "kaiba" -> ListChrome(
            titleX = 226, titleY = 9, titlePath = "list/list_name_{l}",
            backX = 738, backY = 6,
            backOnPath = "list/back_on_{l}", backOffPath = "list/back_off_{l}",
            prevX = 483, prevY = 549, nextX = 649, nextY = 549,
            prevPath = "list/pe_yaji_l", nextPath = "list/pe_yaji_r",
            pageCurrentX = 577, pageTotalX = 613, pageY = 559,
            counterRight = 790, counterY = 50,
            counterPath = "list/perce_font", counterSlashColor = 0xFFFFFF,
            pageFontPath = "list/page_font",
            symbolPath = "list/perce_symbol", symbolWidths = Triple(6, 6, 12),
        )
        "joey" -> ListChrome(
            titleX = 205, titleY = 0, titlePath = "list/{l}_cardlistmoji2",
            backX = 692, backY = 0,
            backOnPath = "list/{l}_back1", backOffPath = "list/{l}_back2",
            prevX = 408, prevY = 565, nextX = 549, nextY = 565,
            prevPath = "list/pe_yaji_l", nextPath = "list/pe_yaji_r",
            pageCurrentX = 476, pageTotalX = 530, pageY = 576,
            counterRight = 697, counterY = 30,
            counterPath = "list/get_font", counterSlashColor = 0xFFFFFF,
            pageFontPath = "list/page_font",
            symbolPath = "list/get_symbol", symbolWidths = Triple(13, 9, 16),
        )
        else -> ListChrome(
            titleX = 6, titleY = 7, titlePath = "list/list_name_{l}",
            backX = 695, backY = 7,
            backOnPath = "list/back_on_{l}", backOffPath = "list/back_off_{l}",
            prevX = 368, prevY = 537, nextX = 553, nextY = 537,
            prevPath = "list/pe_yaji_l", nextPath = "list/pe_yaji_r",
            pageCurrentX = 480, pageTotalX = 527, pageY = 561,
            counterRight = 761, counterY = 80,
            counterPath = "list/get_font", counterSlashColor = 0xC8481A,
            pageFontPath = "list/page_font",
            symbolPath = "list/get_symbol", symbolWidths = Triple(11, 5, 20),
        )
    }

    /**
     * Native size of the list Back art in frame px (measured from the BMP
     * headers; identical across language variants, so the frame rect is
     * stable before the bitmap loads).
     */
    fun backArtSize(game: String): Pair<Int, Int> = when (game) {
        "kaiba" -> 55 to 42
        "joey" -> 108 to 93
        else -> 96 to 65
    }
}
