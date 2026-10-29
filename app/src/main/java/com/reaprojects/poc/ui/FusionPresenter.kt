package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.FusionOption

/**
 * S21.2: the Polymerization entry point and its chooser, as pure data so the
 * JVM tests pin it without a device.
 *
 * ## Where this comes from
 *
 * The original's fusion flow could NOT be captured here: the shipped
 * executable ignores every synthetic mouse/keyboard event on this machine
 * (L88), so the chooser's artwork and wording are a DOCUMENTED PORT DECISION,
 * built out of what IS measured:
 *
 * - the interaction idiom already verified from the original - tapping a card
 *   opens a bubble with its legal actions over the card (T35/S13.4, L75);
 * - the recipe table measured out of the executable (S21.1, 55 recipes);
 * - the game's own deck wording ("Fusion Deck", `dlg_textspa.bin`).
 *
 * The labels are therefore "Fusionar" on the spell and one row per legal
 * result in the chooser, and the ENGINE stays the only authority: it lists
 * the options and re-validates the summon.
 */
object FusionPresenter {

    /** Popup id of the item on Polymerization that opens the chooser. */
    const val ACTION_FUSION = "fusion"

    /** Prefix of one chooser row: `fusion:<result>:<i0>,<i1>[,<i2>]`. */
    const val ROW_PREFIX = "fusion:"

    /**
     * Popup for a tapped Polymerization.
     *
     * `Fusionar` replaces `Activar` on purpose: card 1003 has NO entry in the
     * engine's effect table (it is a fusion enabler, not an activatable
     * effect), so `activate_spell` would always answer `NoEffect`. Offering
     * a button that can only fail is worse than not offering it.
     */
    fun forPolymerization(options: List<FusionOption>, canSet: Boolean): List<PopupItem> =
        listOf(
            PopupItem(ACTION_FUSION, "Fusionar", options.isNotEmpty()),
            PopupItem(PopupPresenter.ACTION_SET_ST, "Set", canSet),
        )

    /**
     * One row per legal fusion, labelled with the RESULT's name - the
     * ingredients are the cards the engine already picked, and the bubble
     * caps at [PopupBubblePresenter.MAX_W], so a full "Result <= A + B" line
     * would be clipped.
     */
    fun items(options: List<FusionOption>, nameOf: (Int) -> String): List<PopupItem> =
        options.map { option ->
            PopupItem(
                id = rowId(option),
                label = "Fusionar: ${nameOf(option.result)}",
                enabled = true,
            )
        }

    fun rowId(option: FusionOption): String =
        ROW_PREFIX + option.result + ":" + option.materialIndices.joinToString(",")

    /**
     * Decodes a chooser row id back into (result, hand indices), or null when
     * the id is not one of ours. Malformed ids are rejected instead of
     * guessed: submitting the wrong material set would be an engine
     * rejection at best and a wrong fusion at worst.
     */
    fun parseRow(id: String): Pair<Int, IntArray>? {
        if (!id.startsWith(ROW_PREFIX)) return null
        val parts = id.removePrefix(ROW_PREFIX).split(':')
        if (parts.size != 2) return null
        val result = parts[0].toIntOrNull() ?: return null
        val indices = parts[1].split(',').map { it.toIntOrNull() ?: return null }
        if (indices.size < 2 || indices.size > 3) return null
        if (indices.any { it < 0 }) return null
        return result to indices.toIntArray()
    }
}
