package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.engine.DuelState
import kotlin.math.cos

/**
 * S15.6/T77: the affect icons (`duel/effect/affect.txt`: `ico_equip`,
 * `ico_conti`, `ico_field`). DECODED from `Yugi_Pc.exe` (L107/L110):
 *
 * - the renderer `0x408360` runs every frame and, for every face-up card
 *   whose type matches, blits the icon over the card through `0x4082f0`;
 * - that blit animates the icon's alpha with the shared cosine table:
 *   `alpha = (cosTable[(counter - 0x80) & 0x1ff] >> 8) * 7 / 8` where the
 *   counter advances +8 per frame, so the pulse loops every 64 frames;
 * - the icon kind comes from the card's spell/trap subtype (T76 now ships
 *   it in the catalog): `Equip` -> ico_equip, `Continuous` -> ico_conti,
 *   `Field` -> ico_field.
 *
 * DECLARED SIMPLIFICATION: the original draws the icon at the card's zone
 * position (the blit receives the card rect); the port centres the 50x50 art
 * on the card's sprite box, which is the placement the decoded arguments
 * describe (no per-corner offsets were recovered).
 */
class AffectIconPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    enum class Icon { EQUIP, CONTINUOUS, FIELD }

    /** One icon to draw: the face-up S/T card at [zone] of [side]. */
    data class Mark(val side: Int, val zone: Int, val icon: Icon)

    /**
     * Every face-up spell/trap with an affect subtype on the board.
     * [typeOf] returns the catalog's `spell_trap_type` for a card id
     * (empty for monsters and for bundles built before T76).
     */
    fun marks(state: DuelState, typeOf: (Int) -> String): List<Mark> {
        val marks = mutableListOf<Mark>()
        for (side in 0..1) {
            val row = state.st.getOrElse(side) { emptyList() }
            for (zone in row.indices) {
                val card = row[zone] ?: continue
                if (card.down) continue
                val icon = when (typeOf(card.id)) {
                    "Equip" -> Icon.EQUIP
                    "Continuous" -> Icon.CONTINUOUS
                    "Field" -> Icon.FIELD
                    else -> continue
                }
                marks += Mark(side, zone, icon)
            }
        }
        return marks
    }

    /**
     * The pulse alpha for the current frame, 0..7/8: the counter advances 8
     * per 30 fps frame and is sampled through the cosine table.
     */
    fun alpha(): Float {
        val frames = clock() / FRAME_MS
        val counter = (frames * STEP) and 0xff
        val index = (counter - 0x80) and 0x1ff
        val cosine = cos(index * 2.0 * Math.PI / 512.0).toFloat()
        return (cosine.coerceAtLeast(0f) * 7f) / 8f
    }

    companion object {
        const val FRAME_MS = 33L

        /** `counter += 8` per frame in the original's update 0x407f80. */
        const val STEP = 8
    }
}
