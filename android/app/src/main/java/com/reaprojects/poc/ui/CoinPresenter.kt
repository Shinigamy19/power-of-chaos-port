package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

/**
 * The coin cards (Time Wizard 15, Goddess of Whim 428, Barrel Dragon 742). The engine's `choice` for
 * an activation is 0 = automatic call, 1 = Heads, 2 = Tails; the result of every toss is an activation
 * log entry of kind `coin` whose `zone` is `result + 2 * (call was right)`, result 0 = Heads, 1 = Tails.
 *
 * The labels and the result wording are the port's own (the original's call dialog text was not read);
 * the coin animation of the exe (actions 0xe0 / 0xe1) is not drawn yet.
 */
object CoinPresenter {
    const val ACTION = "coin"

    /** Barrel Dragon tosses three coins with no call; every other coin card reports a call. */
    const val BARREL_DRAGON = 742

    /** Cards whose activation asks the player to call Heads or Tails. */
    val CALL_IDS = setOf(15, 428)

    fun rows(zone: Int): List<PopupItem> = listOf(
        PopupItem("$ACTION:$zone:0", tr("Cara"), true),
        PopupItem("$ACTION:$zone:1", tr("Cruz"), true),
    )

    /** `coin:<zone>:<0 Heads|1 Tails>` -> (zone, call), or null for any other id. */
    fun parse(id: String): Pair<Int, Int>? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != ACTION) return null
        val zone = parts[1].toIntOrNull() ?: return null
        val call = parts[2].toIntOrNull()?.takeIf { it in 0..1 } ?: return null
        return zone to call
    }

    /** The engine's `choice` for a call. */
    fun choice(call: Int) = 1 + call

    private fun face(result: Int) = if (result == 0) tr("Cara") else tr("Cruz")

    /**
     * The message for the tosses of one activation ([zones] are the logged `zone` values in order).
     * With a call the verdict is added; Barrel Dragon (no call) lists the three results.
     */
    fun message(zones: List<Int>, hasCall: Boolean): String {
        val faces = zones.joinToString(", ") { face(it and 1) }
        if (!hasCall || zones.size != 1) return "Resultado: $faces"
        val right = (zones[0] and 2) != 0
        return tr("Salió %s. ", face(zones[0] and 1)) + if (right) tr("¡Acertaste!") else tr("Fallaste.")
    }
}
