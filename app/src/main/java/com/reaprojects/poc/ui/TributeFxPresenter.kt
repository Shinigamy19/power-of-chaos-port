package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.random.Random

/**
 * S24: the tribute sacrifice flash (`duel/effect/sacrifice.txt`): card_pika_h
 * + eff_set_y + eff_star0/1_y over every offered tribute zone. FUN_004650d0
 * uses the same cos-table envelope and (rand & 0x1f)+0x10 star radius as
 * SetFxPresenter, so the decoded Set model is reused for the flash/stars.
 */
class TributeFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
    private val random: Random = Random.Default,
) {
    private val inner = SetFxPresenter(clock, random)
    private var zones: List<Int> = emptyList()
    private var side = 0

    data class Fx(val side: Int, val zones: List<Int>, val frames: List<SetFxPresenter.Fx>) {
        val active: Boolean get() = frames.isNotEmpty()
    }

    /** Arms one flash per offered monster zone (0..4); 1..2 tributes. */
    fun onTribute(side: Int, offered: List<Int>) {
        val valid = offered.filter { it in 0..4 }.distinct()
        zones = valid
        this.side = side
        if (valid.isNotEmpty()) inner.onSet(side, valid[0], monster = true)
    }

    /** One SetFxPresenter frame per offered zone, all sharing the envelope. */
    fun frame(): Fx? {
        val base = inner.frame() ?: return null
        return Fx(side, zones, zones.map { zone ->
            SetFxPresenter.Fx(base.side, zone, base.monster,
                              base.flashSize, base.flashAlpha, base.stars)
        })
    }

    /** Ms until the next Set tick (the shared envelope), null when idle. */
    fun dueInMs(): Long? = inner.dueInMs()

    fun cancel() {
        inner.cancel()
        zones = emptyList()
    }
}
