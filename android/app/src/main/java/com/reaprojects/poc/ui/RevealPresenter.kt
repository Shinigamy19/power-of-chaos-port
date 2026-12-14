package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

/**
 * Seal of the Ancients (and The Stern Mystic): the controller looks at the rival's face-down cards and
 * nothing changes on the field. The engine logs an activation of kind `reveal`; the cards come from the
 * state (face-down cards carry their real ids for the local player). The wording is the port's own.
 */
object RevealPresenter {
    /** Names of the rival's face-down cards: monsters first, then spells and traps. */
    fun message(monsters: List<String>, spellTraps: List<String>): String? {
        val all = monsters + spellTraps
        if (all.isEmpty()) return null
        return tr("Cartas boca abajo del rival: ") + all.joinToString(", ") + "."
    }
}
