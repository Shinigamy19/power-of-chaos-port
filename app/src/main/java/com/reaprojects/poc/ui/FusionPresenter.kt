package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.engine.FusionOption

/**
 * S21.2/S21.5: the Polymerization entry point and its chooser, as pure data so
 * the JVM tests pin it without a device.
 *
 * ## Where this comes from
 *
 * The measured fusion recording (L101) shows the original's flow: activate
 * Polymerization, pick the fusion RESULT from the Fusion Deck list, then pick
 * the 2 materials; the materials can be in the hand, on the field, or mixed
 * (the recording fuses Steel Ogre Grotto #1 on the field with Lesser Dragon in
 * hand) and the user confirmed two hand cards also work.
 *
 * The port keeps the original's popup idiom (tap the card, bubble with its
 * legal actions, T35/S13.4) and lists one row per legal result. The MATERIALS
 * are picked by the engine (hand copies first, then field monsters) instead of
 * by the player: that is the one deliberate simplification left in this flow,
 * recorded as such in the ODD. The engine stays the only authority - it lists
 * the options and re-validates the summon.
 */
object FusionPresenter {

    /** Popup id of the item on Polymerization that opens the chooser. */
    const val ACTION_FUSION = "fusion"

    /**
     * Prefix of one chooser row:
     * `fusion:<result>:<h|f><index>[:<h|f><index>[:<h|f><index>]]`, where `h`
     * is a hand slot and `f` a monster zone (S21.5).
     */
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
            PopupItem(ACTION_FUSION, tr("Fusionar"), options.isNotEmpty()),
            PopupItem(PopupPresenter.ACTION_SET_ST, tr("Set"), canSet),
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
        ROW_PREFIX + option.result + ":" +
            option.materials.joinToString(":") {
                (if (it.fromField) "f" else "h") + it.index
            }

    /**
     * Decodes a chooser row id back into `(result, flat refs)`, or null when
     * the id is not one of ours. `flat refs` is the `[src, index, ...]` array
     * `EngineBridge.fusionSummon` expects (S21.5). Malformed ids are rejected
     * instead of guessed: submitting the wrong material set would be an
     * engine rejection at best and a wrong fusion at worst.
     */
    fun parseRow(id: String): Pair<Int, IntArray>? {
        if (!id.startsWith(ROW_PREFIX)) return null
        val parts = id.removePrefix(ROW_PREFIX).split(':')
        if (parts.size < 3 || parts.size > 4) return null
        val result = parts[0].toIntOrNull() ?: return null
        val materials = parts.drop(1)
        val refs = IntArray(materials.size * 2)
        materials.forEachIndexed { slot, text ->
            if (text.length < 2) return null
            val src = text[0]
            if (src != 'h' && src != 'f') return null
            val index = text.substring(1).toIntOrNull() ?: return null
            if (index < 0) return null
            refs[2 * slot] = if (src == 'f') 1 else 0
            refs[2 * slot + 1] = index
        }
        return result to refs
    }
}
