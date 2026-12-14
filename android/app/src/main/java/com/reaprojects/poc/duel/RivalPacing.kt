package com.reaprojects.poc.duel

import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.engine.DuelState

/**
 * Pacing of the RIVAL's turn, copied from the original. The exe has no AI "think" delay: every action
 * keeps a queue stalled until its effect is idle, so the turn length is the sum of effect lifetimes at
 * 30 Hz (decoded in `odd/analysis/animations.md`, "Turn skeleton and action lifetimes in the exe"):
 * turn plate 64 + 16 ticks, phase banner 16 ticks (Battle 24), card move 8, set about 36, normal summon
 * about 35, position change about 14, attack declare 24 + result 64 (32 direct). The engine plays the
 * whole turn in one call and hands back one snapshot per action ([plan] turns them into published
 * states and holds).
 */
object RivalPacing {
    /** A state to publish and how long to wait after publishing it. */
    data class Step(val state: DuelState, val holdMs: Long)

    const val TURN_INIT_MS = 150L
    const val TURN_PLATE_MS = 2670L
    const val DRAW_CARD_MS = 550L
    const val PHASE_MS = 550L
    const val STANDBY_EXTRA_MS = 100L
    const val AI_OVERHEAD_MS = 250L
    const val COMMAND_OVERHEAD_MS = 100L
    const val SET_MS = 1200L
    const val SUMMON_MS = 1670L
    const val ACTIVATE_MS = 570L
    const val POSITION_MS = 470L
    const val ATTACK_DECLARE_MS = 830L
    const val BATTLE_VS_MONSTER_MS = 2130L
    const val BATTLE_DIRECT_MS = 1070L
    const val LP_CHANGE_MS = 400L
    const val BATTLE_BANNER_MS = 800L
    const val OTHER_ACTION_MS = 500L
    const val MAIN2_MS = 550L
    const val END_BANNER_MS = 550L
    const val END_HANDLING_MS = 300L

    /**
     * The states to publish, in order, before the turn's final state (which the caller publishes itself,
     * so a window the AI opened or the hand-back to the player is not shown early). [start] is the state
     * the rival's turn began in and [beats] the engine's per-action snapshots, the last being the final
     * state. Empty when the engine reported nothing. [opening] is true on the first call of a turn: only
     * then the Draw, Standby and Main 1 banners play (a call that resumes after a window starts mid-turn).
     */
    fun plan(start: DuelState, beats: List<DuelState>, opening: Boolean = true): List<Step> {
        if (beats.isEmpty()) return emptyList()
        val steps = ArrayList<Step>()
        var previous = start
        if (opening) {
            // Draw banner (with the turn plate), the draw itself, Standby, then Main Phase 1.
            steps += Step(start.copy(phase = "draw"), TURN_INIT_MS + TURN_PLATE_MS + DRAW_CARD_MS)
            steps += Step(start.copy(phase = "standby"), PHASE_MS + STANDBY_EXTRA_MS)
            steps += Step(start.copy(phase = "main1"), PHASE_MS + AI_OVERHEAD_MS)
            previous = start.copy(phase = "main1")
        }
        for (index in 0 until beats.size - 1) {
            val next = beats[index]
            steps += Step(next, holdAfter(previous, next))
            previous = next
        }
        val last = beats.last()
        if (last.current != previous.current && !last.over) {
            // The turn ended: Main 2 time and the End Phase banner before handing control back.
            steps += Step(previous.copy(phase = "end"), MAIN2_MS + END_BANNER_MS + END_HANDLING_MS)
        }
        // Otherwise a window opened or the duel ended: the caller publishes that final state itself.
        return steps
    }

    /** How long the action that took the field from [prev] to [next] keeps the presentation busy. */
    fun holdAfter(prev: DuelState, next: DuelState): Long {
        if (next.phase == "battle" && prev.phase != "battle") return BATTLE_BANNER_MS + COMMAND_OVERHEAD_MS
        val rival = 1
        val lpChanged = prev.lp != next.lp
        val attacked = (0..4).any { z ->
            val before = prev.mon.getOrNull(rival)?.getOrNull(z)
            val after = next.mon.getOrNull(rival)?.getOrNull(z)
            after != null && after.attacked && !(before?.attacked ?: false)
        }
        if (attacked) {
            val playerHadMonster = prev.mon.getOrNull(0).orEmpty().any { it != null }
            val result = if (playerHadMonster) BATTLE_VS_MONSTER_MS else BATTLE_DIRECT_MS
            return ATTACK_DECLARE_MS + result + (if (lpChanged) LP_CHANGE_MS else 0L) + COMMAND_OVERHEAD_MS
        }
        val monstersBefore = prev.mon.getOrNull(rival).orEmpty().filterNotNull()
        val monstersAfter = next.mon.getOrNull(rival).orEmpty().filterNotNull()
        if (monstersAfter.size > monstersBefore.size) {
            val placedFaceDown = monstersAfter.count { it.down } > monstersBefore.count { it.down }
            return (if (placedFaceDown) SET_MS else SUMMON_MS) + COMMAND_OVERHEAD_MS
        }
        val backBefore = prev.st.getOrNull(rival).orEmpty().filterNotNull()
        val backAfter = next.st.getOrNull(rival).orEmpty().filterNotNull()
        val setFaceDown = backAfter.count { it.down } > backBefore.count { it.down }
        if (setFaceDown) return SET_MS + COMMAND_OVERHEAD_MS
        if (next.activations.size > prev.activations.size || next.activations.lastOrNull()?.seq != prev.activations.lastOrNull()?.seq) {
            return ACTIVATE_MS + COMMAND_OVERHEAD_MS + (if (lpChanged) LP_CHANGE_MS else 0L)
        }
        val positionChanged = (0..4).any { z ->
            val before = prev.mon.getOrNull(rival)?.getOrNull(z)
            val after = next.mon.getOrNull(rival)?.getOrNull(z)
            before != null && after != null && before.pos != after.pos
        }
        if (positionChanged) return POSITION_MS + COMMAND_OVERHEAD_MS
        return OTHER_ACTION_MS + COMMAND_OVERHEAD_MS
    }

    /** Real-time pause on the controller thread; an interrupt (screen closed) just ends the wait. */
    fun sleep(ms: Long) {
        try {
            Thread.sleep(GameClock.delay(ms))
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
