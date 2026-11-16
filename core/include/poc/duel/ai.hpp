#pragma once

#include <cstdint>
#include <functional>
#include <random>

#include "poc/duel/duel.hpp"

namespace poc::duel {

// PoC-style opponent AI (T5/S5). Era-2003 heuristics modeled on the
// original Power of Chaos opponents, driven ENTIRELY through the public
// Duel API. Difficulty comes from the opponent level (the originals
// scale the CPU opponent 1..9 with wins/losses), clamped to [1, 9].
//
// Deterministic: every decision is a pure function of the observable
// duel state, the level and the internal RNG (seeded by AIConfig),
// which only breaks ties between equally-atk'd monsters.
//
// ---- Implemented policy (every threshold pinned by ai_test.cpp) ----
//
// MAIN PHASE (order: FLIP set monsters -> set traps -> activate spells
// -> fuse -> summon/set a monster; interrupted early whenever a trigger
// window opens or the duel ends, and re-entrant afterwards; only one
// summon per turn):
//
// Flip summons [T4b-3]: at the START of Main1 a level >= 3 AI flip-
// summons each of its OWN face-down monsters that (a) was set on a
// PREVIOUS turn (a same-turn set is pre-checked away - era rule: no flip
// the turn it was set - so no CannotChangeYet can ever be generated) and
// (b) carries an OnFlipSelf entry in the duel's effect table
// (Duel::has_effect public pre-check: a set Sangan or any vanilla body is
// never flipped). Level <= 2 NEVER flips: the dumb AI leaves its set
// bodies face-down (observable difficulty gap vs the >= 3 tier).
// Trap Master (223) [T4b-4] rides this policy UNCHANGED: its OnFlipSelf
// entry (destroy one random set spell/trap of the opponent) makes it
// flip-worthy automatically - free removal, no extra gate needed.
// Mask of Darkness (101) [T4b-5] rides the SAME policy unchanged (its
// costless OnFlipSelf returns the first graveyard trap to hand - free
// recursion, no extra gate needed).
// The AI never calls enter_main2 [T4b-3]: it ends its turn right after
// the Battle phase; Main Phase 2 is a human-facing feature.
//
// Trap setting: level >= 2 sets every trap in hand (the builtin
// table's only traps, Trap Hole and Mirror Force, are both worth
// setting); level 1 keeps traps in hand. Spells are NEVER set (no
// Quick-Play exists in era 2003 and set spells do nothing here).
//
// Ignition spells from hand: gated by level >= 3 (level <= 2 never
// activates spells). Conditions, in hand order, re-scanned after each
// activation:
//   - Pot of Greed (1010):       always activate.
//   - Raigeki (336):              iff the opponent controls >= 1 monster.
//   - Dark Hole (335):            iff opponent monsters >= 1 AND
//                                 opponent monsters >= our monsters.
//   - Monster Reborn (1008):      iff our graveyard has a monster AND
//                                 we have a free monster zone.
//   - Fusion Sage (1040):         NEVER (a search effect the engine does not
//                                 implement; Polymerization itself is played
//                                 through the fusion policy below).
//   - Swords of Revealing Light (347) [T4b-2]: additionally gated at
//                                 level >= 4, and only when the opponent
//                                 controls >= 1 monster AND we control
//                                 none, or our strongest monster is
//                                 weaker than theirs (outgunned: locking
//                                 is worth 3 turns only then).
//   - Confiscation (1070), Delinquent Duo (1071), Card Destruction
//     (1221), Nobleman of Crossout (1157) [T4b-2]: NEVER activate, any
//                                 level (hand-knowledge / random-discard
//                                 effects are bad heuristics for now;
//                                 documented policy).
//   - Heavy Storm (1061) [T4b-4]: additionally gated at level >= 6, and
//                                 only when the opponent controls >= 3
//                                 spell/traps AND we control NONE (the
//                                 real card wipes OUR set row too).
//   - Graceful Charity (968) [T4b-4]: activate iff we hold <= 3 cards
//                                 in hand at the scan (draw 3, random
//                                 discard 2: only worth it small-handed;
//                                 the generic level >= 3 gate applies).
//   - Harpie's Feather Duster (671) [T4b-5]: additionally gated at
//                                 level >= 6, and only when the opponent
//                                 controls >= 3 spell/traps. Unlike
//                                 Heavy Storm the real card leaves OUR
//                                 row alone, so an own set card does NOT
//                                 veto the activation.
//   - Mystical Space Typhoon (1079), The Forceful Sentry (1077)
//     [T4b-4]: NEVER activate, any level (targeting / hand-knowledge
//                                 heuristics are out of scope, the same
//                                 documented policy as Confiscation).
//                                 Fissure (1001) never appears here: it
//                                 is ABSENT from the engine table [T4b-5,
//                                 misaligned lowest-ATK text - see
//                                 effects.hpp], so it falls into the
//                                 "unknown effect: never" default.
//   - any other spell:            never (unknown effect).
//
// Fusion [S21.3]: after the spells and before the summon, the AI fuses
// from hand when it holds Polymerization (1003) and the recipe's materials
// AND the result sits in its Fusion Deck - i.e. exactly what the engine's
// fusion_options() reports. Gated at level >= 3 (Polymerization is an
// ignition spell, the same gate as the rest). Two policy rules, both
// pinned by ai_test.cpp: the result must be STRICTLY stronger than every
// material (never trade two cards and a Polymerization for a weaker body),
// and among the legal options the HIGHEST result atk wins (ties keep
// Fusion Deck order - no RNG, so the choice is reproducible). At most one
// fusion per main-phase pass; a second Polymerization in hand fuses only
// after an intervening trigger window re-enters the phase.
//
// Monster summon/set: one normal summon per turn, monster zones must
// have space (tribute-summoning on a full field is not attempted).
// Candidate selection:
//   - level <= 3: the FIRST monster in hand order that needs no
//     tributes (level <= 4); tribute monsters are skipped entirely.
//     With ALL five zones full nothing is playable either - pre-checked
//     [T4b-3] so the engine's ZoneFull rejection is never generated.
//   - level >= 4: the playable monster with the HIGHEST atk, where
//     "playable" = it needs no tributes (with a free zone) or it needs
//     tributes and we control enough monsters (5-6 stars: 1, 7+: 2).
//     Ties broken by the internal RNG.
// Tributes: lowest-atk monsters first (level >= 4 only; level <= 3
// never tribute-summons). Face-down defense instead of an attack
// summon when the chosen monster is WEAK (atk <= 1000) and needs no
// tributes, and:
//   - level <= 3: the opponent controls ANY monster, or
//   - level >= 4: the opponent controls a monster with atk higher
//     than our strongest on-field monster (0 when we have none).
// A tribute candidate is always summoned face-up attack (documented
// simplification).
//
// BATTLE PHASE: skipped ENTIRELY (no enter_battle, straight to end_turn)
// whenever attack_locked_turns(my_seat) > 0 [T4b-2]: the engine would
// reject every attack with AttackLocked, so the AI pre-checks the public
// getter and never generates that rejection. Otherwise: iterate our
// face-up attack-position monsters that have
// not attacked. A target is FAVORABLE when our atk is strictly greater
// than the target's real stat (its atk if face-up attack, its def if
// defense or face-down - the AI reads real values, like the original).
// T4b-3 note: the ENGINE flips a set target face-up before damage and
// the battle then compares ATK vs ATK, while this evaluation still reads
// the PRE-FLIP DEF - the AI decides BEFORE the flip (era-faithful: a set
// card is hidden, the original reads its defense too), so a "favorable
// vs def" attack on a set monster can still crash into a higher real ATK
// afterwards. No AI change was made for that reason.
// Direct attacks (opponent has no monsters) are always taken, any
// level. Otherwise, per attacking monster:
//   - level <= 3: always attack (aggressive, dumb).
//   - level 4..6: attack iff some target is favorable, OR we control
//     >= 2 more monsters than the opponent (domination margin); the
//     target picked is the favorable one, else the first enemy monster.
//   - level >= 7: attack iff some target is favorable (direct only
//     otherwise).
//
// TRIGGER WINDOWS (respond_window; called only for windows this AI
// owns; exactly one of activate/resolve runs and the window is closed
// on return):
//   - OnDestroyedSelf (Sangan/Witch) [T4b-2]: ALWAYS activate, at EVERY
//     level including 1 (the search costs nothing). The activation
//     returns with the window still open when more self-triggers were
//     queued behind this one — the harness calls respond_window again
//     for the remainder.
//   - level <= 2: always resolve without activating (dumb AI).
//   - level >= 3, OnSummon (Trap Hole): activate iff the summoned
//     monster's atk >= 1500 OR we control no monster.
//   - level >= 3, OnAttackDeclared (Mirror Force): activate iff at
//     least one face-up attack-position monster on the ATTACKER's side
//     has atk >= 1000.
//   - level >= 3, OnAttackDeclared (Ring of Destruction, 939) [T4b-4]:
//     the candidate gate is evaluated PER CARD (an attack window can
//     hold both traps; the first candidate whose gate passes fires):
//     activate Ring iff we control a monster AND (our strongest atk
//     <= 1000 - cheap symmetric burn - OR the attacking monster's atk
//     exceeds our strongest - the battle would cost at least as much).
//     With an empty own field Ring is NEVER activated (the op would
//     resolve as a no-op and waste the trap).
//   - level >= 4, OnAttackDeclared (Magic Cylinder, 1214) [T4b-5]:
//     same per-card evaluation. Activate iff the attack is THREATENING:
//     a direct attack whose attacker has atk >= 500, OR the attacking
//     monster would WIN its battle against the target (attacker atk >
//     the target's real stat, the same PRE-FLIP evaluation the battle
//     phase uses - def for a defense/set body, atk otherwise). Rationale
//     pinned: cancelling a battle WE would win would spare their monster
//     (resolving the battle destroys it), while a threatening attack is
//     negated and their monster burns its own atk to them. Level <= 3
//     NEVER activates it (dumb AI).
//   - a candidate set this turn is never activated (TrapJustSet
//     legality is pre-checked, so the AI never generates engine
//     rejections).
struct AIConfig {
    int level{1};            // PoC opponent level; clamped to [1, 9]
    std::uint32_t seed{42};  // ties between equal-atk candidates
};

class DuelAI {
public:
    // `player` is the seat this AI drives (0 or 1).
    DuelAI(std::uint16_t player, AIConfig config);

    // Plays a full turn when the engine is in Main1 (re-entrant after an
    // interrupted window: battle-only work and end_turn). Sequence:
    // main-phase decisions (flips first, see the policy above), enter_battle, battle
    // decisions, end_turn - always reaching end_turn unless the duel ends
    // or a window opens (the harness answers the window, then calls
    // run_turn again), EXCEPT under an active attack lock [T4b-2], where
    // the Battle phase is skipped altogether (pre-check of
    // attack_locked_turns). The AI NEVER calls enter_main2 [T4b-3]: after
    // Battle it ends its turn (Main Phase 2 is a human-facing feature).
    // Returns the count of successfully applied engine actions; any
    // ActionError != None is a policy bug, counted in errors().
    int run_turn(Duel &duel);

    // Answers an open trigger window owned by this AI: exactly one of
    // activate_set_trap / resolve_trigger_window runs and the window is
    // closed when the call returns. Returns the action count.
    int respond_window(Duel &duel);

    // Count of rejected operations (engine errors or violated
    // preconditions). Must stay 0: every policy decision pre-checks its
    // legality through public reads.
    int errors() const { return errors_; }

    // The effective level (post-clamp) - exposed for tests/UI.
    int level() const { return config_.level; }

    // Pacing hook: when set, it is called after EVERY engine action the AI applies successfully
    // (summon, set, activation, attack, phase change, end of turn), with the duel as it stands right
    // after that action. A host uses it to snapshot the turn action by action and replay it with the
    // original's pauses; the engine itself never waits.
    using BeatSink = std::function<void(const Duel &)>;
    void set_beat_sink(BeatSink sink) { beat_sink_ = std::move(sink); }

private:
    int main_phase(Duel &duel);
    // T4b-3: flip-summons our own legal set monsters with OnFlipSelf
    // entries at the start of Main1 (level-gated, pre-checked - see the
    // class policy above). Returns the action count.
    int flip_set_monsters(Duel &duel);
    int battle_phase(Duel &duel);
    int set_traps(Duel &duel);
    int activate_spells(Duel &duel);
    // S21.3: fuses from hand through Duel::fusion_options()/fusion_summon
    // under the policy documented above (level gate, strict upgrade, best
    // result atk). Returns the action count.
    int fusion_summon(Duel &duel);
    int summon_or_set_monster(Duel &duel);
    void note(ActionError error);  // increments errors_ on != None

    std::uint16_t seat_;
    AIConfig config_;
    std::mt19937 rng_;
    int errors_{0};
    BeatSink beat_sink_;
    const Duel *beat_duel_{nullptr};  // the duel of the running run_turn / respond_window call
};

}  // namespace poc::duel
