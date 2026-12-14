package com.reaprojects.poc.duel

import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.ui.Games
import java.util.Random

/**
 * Feeds [OpponentChooser] with what it needs from the device - the share of
 * the game's own pool the player owns, and whether the player owns cards of
 * an earlier game - and reads the chosen deck from the pack.
 */
object OpponentPicker {

    /** Owned cards of the game's own pool, as the original's integer percentage. */
    fun percent(poolIds: Collection<Int>, owned: Map<Int, Int>): Int {
        if (poolIds.isEmpty()) return 0
        val have = poolIds.count { (owned[it] ?: 0) > 0 }
        return have * 100 / poolIds.size
    }

    /** True when the player owns a card that exists in an earlier game but not in this one's own pool. */
    fun importedOwned(game: String, owned: Map<Int, Int>, masks: Map<Int, Int>): Boolean {
        val own = Games.bit(game)
        val reachable = (1 shl (Games.ordinal(game) + 1)) - 1
        return owned.any { (id, copies) ->
            val mask = masks[id] ?: 0
            copies > 0 && (mask and reachable) != 0 && (mask and own) == 0
        }
    }

    fun pick(
        repo: PackRepository,
        pack: PackRepository.Pack,
        game: String,
        owned: Map<Int, Int>,
        masks: Map<Int, Int>,
        progress: OpponentChooser.Progress,
        fullDeck: Boolean,
        random: Random,
    ): ByteArray {
        val poolIds = PackRepository.poolsMasks(pack.poolsBin).keys
        val name = OpponentChooser.deckName(
            game, percent(poolIds, owned), progress, fullDeck && game == "joey",
            importedOwned(game, owned, masks),
        ) { random.nextInt(it) }
        android.util.Log.i("PoCOpponent", "game=$game progress=$progress deck=$name")
        val file = pack.deckFiles.firstOrNull { it.nameWithoutExtension.equals(name, ignoreCase = true) }
        return file?.readBytes() ?: repo.opponentDeck(pack, random)
    }
}
