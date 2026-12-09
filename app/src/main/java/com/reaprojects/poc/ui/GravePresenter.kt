package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

/**
 * S20.1 graveyard viewer panel model, pure Kotlin (JVM-tested by
 * [GravePresenterTest]).
 *
 * ## Ground truth
 *
 * The labels are the game's OWN strings, not invented: `bin/dlg_textspa.bin`
 * entry #327 `"Mi Cementerio:"` and #328 `"Cementerio del adversario:"` - the
 * same table that gave the deck screen its "Mi Baraja de Fusion:".
 *
 * The order is the DUEL ENGINE's (`state.gy[seat]`, the order the cards were
 * dropped into the graveyard); the port never re-sorts it, because the
 * graveyard order is rules-relevant in the original game and re-sorting would
 * silently change it.
 *
 * ## Documented inference
 *
 * The original's graveyard VIEWER was never captured on this machine (the
 * shipped executable ignores every synthetic input here - L88), so the panel
 * FORM is a port decision that reuses the duel screen's own dialog chrome.
 * What is not a guess: the two labels, the order, and the fact that an empty
 * pile still opens its label with an empty list.
 */
object GravePresenter {

    /** `dlg_textspa.bin` #327. */
    val MY_TITLE: String get() = tr("Mi Cementerio:")

    /** `dlg_textspa.bin` #328. */
    val OPP_TITLE: String get() = tr("Cementerio del adversario:")

    /** Player 1 is the opponent, 0 the human - same convention as [DuelFrame]. */
    fun title(seat: Int): String = if (seat == 1) OPP_TITLE else MY_TITLE

    data class Panel(val title: String, val rows: List<String>, val cards: List<Int>)

    /**
     * One row per card in [ids], in the SAME order the engine reported.
     * An id the catalog does not know still gets a row (`#id`) so the panel
     * always lists exactly as many cards as the pile holds.
     *
     * Bug 4: [cards] carries the raw ids in that same engine order so the
     * viewer can render card-art thumbnails. RE of the original's viewer
     * (`Yugi_Pc.exe` 0x42e820, `duel/list/gravelist1.txt`, `list_grave.bmp`)
     * shows rendered card faces, not a plain text list; the port's text-only
     * box was the fidelity gap.
     */
    fun panel(seat: Int, ids: List<Int>, nameOf: (Int) -> String?): Panel =
        Panel(
            title = title(seat),
            rows = ids.map { id -> nameOf(id) ?: "#$id" },
            cards = ids.toList(),
        )

    /** The source-pixel rectangle a cover draw uses. */
    data class Crop(val left: Int, val top: Int, val width: Int, val height: Int)

    /**
     * S20.1: the largest CENTERED source rectangle whose aspect matches the
     * destination. `duel/dialog/back.bmp` is a parchment TEXTURE, not a
     * nine-patch: scaling it 363x208 into a 300x360 box stretches the grain
     * vertically and the panel reads as a flat brown slab. A cover crop draws
     * the source at ONE uniform scale and trims only the excess axis, so the
     * parchment keeps its own grain.
     */
    fun coverCrop(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Crop {
        // Scale that makes the source cover the destination on BOTH axes.
        val scale = maxOf(dstW.toFloat() / srcW, dstH.toFloat() / srcH)
        val width = Math.min(srcW, Math.round(dstW / scale))
        val height = Math.min(srcH, Math.round(dstH / scale))
        return Crop(left = (srcW - width) / 2, top = (srcH - height) / 2, width = width, height = height)
    }
}
