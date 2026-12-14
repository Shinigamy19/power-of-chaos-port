#include "poc/duel/ai.hpp"
#include "poc/duel/spirits.hpp"
#include "poc/duel/equips.hpp"
#include "poc/duel/rituals.hpp"
#include "poc/duel/terrain.hpp"

#include <algorithm>
#include <cstddef>
#include <utility>
#include <vector>

namespace poc::duel {

namespace {

// Real Power of Chaos master-catalog ids with builtin ignition effects
// (see EffectTable::builtin()).
constexpr std::uint16_t kPotOfGreed = 1010;
constexpr std::uint16_t kDarkHole = 335;
constexpr std::uint16_t kRaigeki = 336;
constexpr std::uint16_t kMonsterReborn = 1008;
constexpr std::uint16_t kPrematureBurial = 1160;
constexpr std::uint16_t kScapegoat = 1902;  // S24: special-summons 4 Sheep Tokens in Defense, then locks the attack
constexpr std::uint16_t kFusionSage = 1040;  // documented gap: never activated
// T4b-2 era staples (real ids).
constexpr std::uint16_t kSwordsOfRevealingLight = 347;
// Hand-knowledge / random-discard effects: NEVER activated (documented
// policy in ai.hpp), listed explicitly so the intent is auditable instead
// of silently falling through to "unknown effect".
constexpr std::uint16_t kConfiscation = 1070;
constexpr std::uint16_t kDelinquentDuo = 1071;
constexpr std::uint16_t kCardDestruction = 1221;
constexpr std::uint16_t kNoblemanOfCrossout = 1157;
// T4b-4 batch 2 (real ids).
constexpr std::uint16_t kHeavyStorm = 1061;           // gated spell
constexpr std::uint16_t kGracefulCharity = 968;
constexpr std::uint16_t kTributeToTheDoomed = 1023;  // T4 batch 4
constexpr std::uint16_t kTwoProngedAttack = 1005;    // T4 batch 5
constexpr std::uint16_t kDeSpell = 1009;
constexpr std::uint16_t kGiantTrunade = 1080;
constexpr std::uint16_t kBackupSoldier = 1147;
constexpr std::uint16_t kReinforcements = 1015;       // D6 trap: +500 ATK of the attacked monster
constexpr std::uint16_t kCastleWalls = 1016;          // D6 trap: +500 DEF of the attacked monster
constexpr std::uint16_t kBlueMedicine = 1006;         // D6: +400 LP
constexpr std::uint16_t kSoulOfThePure = 340;         // D6: +800 LP
constexpr std::uint16_t kSparks = 342;                // D6: burn spells
constexpr std::uint16_t kHinotama = 343;
constexpr std::uint16_t kFinalFlame = 344;
constexpr std::uint16_t kRaimei = 1007;
constexpr std::uint16_t kTremendousFire = 346;
constexpr std::uint16_t kCannonSoldier = 511;         // D6: offers a monster for 500 damage
constexpr std::uint16_t kAmazonArcher = 1432;         // D6: offers 2 monsters for 1200 damage
constexpr std::uint16_t kRemoveTrap = 1004;           // D6: needs a face-up Trap somewhere
constexpr std::uint16_t kFissure = 1001;              // D6: destroys their weakest face-up monster
constexpr std::uint16_t kRedMedicine = 338;           // D6: +500 LP
constexpr std::uint16_t kGoblinsRemedy = 339;         // D6: +600 LP
constexpr std::uint16_t kDianKeto = 341;              // D6: +1000 LP
constexpr std::uint16_t kChangeOfHeart = 1027;       // T4 batch 6
constexpr int kChangeOfHeartMargin = 500;            // theirs must beat ours by this       // gated spell
constexpr std::uint16_t kRingOfDestruction = 939;     // window policy
// T4b-4 targeting effects: NEVER activated (documented policy in ai.hpp).
constexpr std::uint16_t kMysticalSpaceTyphoon = 1079;
constexpr std::uint16_t kForcefulSentry = 1077;
// T4b-5 batch 3 (real ids).
constexpr std::uint16_t kMagicCylinder = 1214;          // window policy
constexpr std::uint16_t kSpellbindingCircle = 348;      // D13 attack-window gate
constexpr std::uint16_t kMirrorForce = 1056;            // D13 case 0x420
constexpr int kInitialLpGate = 8000;                    // DAT_00a12698
constexpr std::uint16_t kHarpiesFeatherDuster = 671;    // gated spell

// Documented policy thresholds (see the ai.hpp class docstring).
constexpr int kMinLevelSetsTraps = 2;         // level >= 2 sets traps
constexpr int kMinLevelUsesSpells = 3;        // level >= 3 activates spells
constexpr int kMinLevelSmartSelection = 4;    // level >= 4 picks highest atk / tributes
constexpr int kMaxLevelAggressiveBattle = 3;  // level <= 3 attacks with everything
constexpr int kMaxLevelDumbWindows = 2;       // level <= 2 always resolves windows
constexpr int kMinLevelCautiousBattle = 7;    // level >= 7 only favorable/direct
constexpr int kWeakMonsterAtk = 1000;         // atk <= this may set defense instead
constexpr int kTrapHoleMinAtk = 1000;         // engine PRE (duel.cpp:1273): ATK >= 1000; original always responds once it passes (FUN_0057fb00 / rea-gap-systems.md)
constexpr int kMirrorForceMinAtk = 1000;      // attacker-side atk that triggers Mirror Force
constexpr int kDominationMargin = 2;          // level 4..6: +2 monsters -> attack anyway
constexpr int kMinLevelSwords = 4;            // T4b-2: Swords gate is level >= 4
constexpr int kMinLevelFlipSummon = 3;        // T4b-3: level >= 3 flip-summons sets
constexpr int kMinLevelHeavyStorm = 6;        // T4b-4: Heavy Storm gate is level >= 6
constexpr int kHeavyStormOppStMin = 3;        // T4b-4: >= 3 enemy spell/traps
constexpr int kGracefulMaxHand = 3;           // T4b-4: <= 3 cards in hand
constexpr int kRingWeakOwnAtk = 1000;         // T4b-4: own strongest atk <= this -> Ring
constexpr int kMinLevelFeatherDuster = 6;     // T4b-5: Feather Duster gate >= 6
constexpr int kFeatherDusterOppStMin = 3;     // T4b-5: >= 3 enemy spell/traps
constexpr int kMinLevelCylinder = 4;          // T4b-5: Cylinder gate is >= 4
constexpr int kCylinderMinDirectAtk = 500;    // T4b-5: direct atk >= this threatens
constexpr int kMinLevelFusion = 3;            // S21.3: same gate as ignition spells

// Original hand-play state machine FUN_00580940 (REA, rea-master-index.md §4):
// spells are tried in FIXED priority order, not hand order. First appearance
// in the decompiled switch: Pot 0x3f2, 0x410, DarkHole 0x14f, Raigeki 0x150,
// 0x3ff, 0x423, CoH 0x403, 0x42c, Reborn 0x3f0, Graceful 0x3c8, Swords 0x15b.
int spell_priority(std::uint16_t id) {
    constexpr std::uint16_t order[] = {
        1010, 0x0410, kDarkHole, kRaigeki, 0x03ff, 0x0423,
        kChangeOfHeart, 0x042c, kMonsterReborn, kGracefulCharity,
        kSwordsOfRevealingLight,
    };
    for (std::size_t i = 0; i < std::size(order); ++i) {
        if (id == order[i]) return static_cast<int>(i);
    }
    return static_cast<int>(std::size(order));  // unknown spells last
}

// The five Forbidden One pieces (catalog ids 16..20) are a win condition,
// never bodies: the AI keeps them in hand (the original's Exodia deck wins
// by holding all five, see Duel::draw_or_lose).
bool is_exodia_piece(const CardInstance &card) {
    return card.id >= 16 && card.id <= 20;
}

int required_tributes(const CardInstance &card) {
    const int level = card.props.level;
    return level <= 4 ? 0 : (level <= 6 ? 1 : 2);
}

int monster_count(const Duel &duel, int side) {
    int count = 0;
    for (int z = 0; z < 5; ++z) {
        if (duel.monster_slot(side, z).has_value()) ++count;
    }
    return count;
}

bool has_free_monster_zone(const Duel &duel, int side) {
    for (int z = 0; z < 5; ++z) {
        if (!duel.monster_slot(side, z).has_value()) return true;
    }
    return false;
}

bool has_free_spell_trap_zone(const Duel &duel, int side) {
    for (int z = 0; z < 5; ++z) {
        if (!duel.player(side).spell_trap_zones[z].has_value()) return true;
    }
    return false;
}

// T4b-4: occupied spell/trap zones of a side (Heavy Storm's gate counts
// the opponent's back row and the AI's own).
int spell_trap_count(const Duel &duel, int side) {
    int count = 0;
    for (int z = 0; z < 5; ++z) {
        if (duel.player(side).spell_trap_zones[z].has_value()) ++count;
    }
    return count;
}

// Strongest atk on a field (the AI reads real values, like the original).
int max_field_atk(const Duel &duel, int side) {
    int best = 0;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = duel.monster_slot(side, z);
        if (slot.has_value()) best = std::max(best, slot->props.atk());
    }
    return best;
}

bool graveyard_has_monster(const Duel &duel, int side) {
    for (const CardInstance &card : duel.player(side).graveyard) {
        if (card.props.is_monster()) return true;
    }
    return false;
}

}  // namespace

DuelAI::DuelAI(std::uint16_t player, AIConfig config)
    : seat_(player == 1 ? 1 : 0),  // seats are 0 or 1; anything else -> 0
      config_(config),
      rng_(config.seed) {
    config_.level = std::max(1, std::min(9, config_.level));  // PoC range 1..9
}

void DuelAI::note(ActionError error) {
    if (error != ActionError::None) {
        ++errors_;
        return;
    }
    if (beat_sink_ && beat_duel_ != nullptr) beat_sink_(*beat_duel_);
}

int DuelAI::run_turn(Duel &duel) {
    beat_duel_ = &duel;
    if (duel.over()) return 0;
    if (duel.current_player() != static_cast<int>(seat_) ||
        duel.trigger_window_open()) {
        ++errors_;  // caller precondition: our turn, no open window
        return 0;
    }
    int actions = 0;
    // Re-entrant by design: after an interrupted window the phase may
    // already be Battle, in which case the main-phase block is skipped.
    if (duel.phase() == Phase::Main1) {
        actions += main_phase(duel);
        if (duel.over() || duel.trigger_window_open()) return actions;
        // T4b-2 pre-check: under an attack lock (Swords) the Battle phase
        // is pointless — the engine would reject with AttackLocked — so
        // the turn ends right after Main1 and that error never happens.
        if (duel.attack_locked_turns(static_cast<int>(seat_)) > 0 || duel.opening_turn()) {
            note(duel.end_turn());
            ++actions;
            return actions;
        }
        note(duel.enter_battle());
        ++actions;
        if (duel.over()) return actions;
    }
    if (duel.phase() == Phase::Battle) {
        actions += battle_phase(duel);
        if (duel.over() || duel.trigger_window_open()) return actions;
    }
    note(duel.end_turn());
    ++actions;
    return actions;
}

int DuelAI::main_phase(Duel &duel) {
    int actions = 0;
    // T4b-3: flip summons run FIRST, at the start of Main1 (a flip effect
    // can open a self-trigger window; the harness answers it and calls
    // run_turn again, which re-enters here only in Main1).
    actions += flip_set_monsters(duel);
    if (duel.over() || duel.trigger_window_open()) return actions;
    actions += set_traps(duel);  // spell/trap setup FIRST, like the originals
    if (duel.over() || duel.trigger_window_open()) return actions;
    actions += activate_spells(duel);
    if (duel.over() || duel.trigger_window_open()) return actions;
    // S21.3: fusion AFTER the spells (draw/search effects change the hand
    // first) and BEFORE the summon (it is a Special Summon, so it never
    // consumes the normal summon the next line spends).
    actions += fusion_summon(duel);
    if (duel.over() || duel.trigger_window_open()) return actions;
    actions += summon_or_set_monster(duel);
    if (duel.over() || duel.trigger_window_open()) return actions;
    // A second pass: equip spells and field cards want the monster that was
    // just summoned (the first pass runs before the summon, like the originals).
    actions += activate_spells(duel);
    if (duel.over() || duel.trigger_window_open()) return actions;
    // Field burn effects (Cannon Soldier, Amazon Archer) only for the kill.
    for (const auto &[zone, count] : duel.monster_activatable(static_cast<int>(seat_))) {
        (void)count;
        const auto &slot = duel.monster_slot(static_cast<int>(seat_), zone);
        if (!slot.has_value()) continue;
        const int burn = slot->id == kCannonSoldier ? 500 : slot->id == kAmazonArcher ? 1200 : 0;
        if (burn > 0 && duel.player(1 - static_cast<int>(seat_)).life_points <= burn) {
            note(duel.activate_monster_effect(zone));
            ++actions;
            break;  // the board changed: one activation per call
        }
    }
    return actions;
}

int DuelAI::flip_set_monsters(Duel &duel) {
    // T4b-3 (see ai.hpp): level <= 2 NEVER flips - observable difficulty
    // gap vs the >= 3 tier. Every flip pre-checks its legality through
    // public reads, so no engine rejection (errors_) can happen here.
    if (config_.level < kMinLevelFlipSummon) return 0;
    int actions = 0;
    for (int z = 0; z < 5; ++z) {
        // A flip effect may have opened a window (its destruction queued a
        // self-trigger): the remaining flips wait for the harness instead
        // of generating a WindowOpen rejection.
        if (duel.over() || duel.trigger_window_open()) break;
        const auto &slot = duel.monster_slot(seat_, z);
        if (!slot.has_value() || !slot->face_down) continue;
        // Era rule: no flip the turn the monster was set. At Main1 the
        // flag has already been cleared by begin_turn, so a face-down
        // body with set_this_turn still true was set THIS turn (defensive
        // guard - covers re-entrant calls before begin_turn clears it).
        if (slot->set_this_turn) continue;
        if (slot->position_changed_this_turn) continue;  // once per turn
        // Only cards that actually carry a flip effect are worth flipping
        // (public pre-check of the duel's table; Sangan-style entries of a
        // different timing do not qualify).
        if (!duel.has_effect(slot->id, EffectTiming::OnFlipSelf)) continue;
        note(duel.change_position(z));  // non-None = logic error -> errors++
        ++actions;
    }
    return actions;
}

int DuelAI::set_traps(Duel &duel) {
    if (config_.level < kMinLevelSetsTraps) return 0;  // level 1: keep them
    int actions = 0;
    while (!duel.over() && has_free_spell_trap_zone(duel, seat_)) {
        // First trap in hand order (hand spells are never set: era 2003
        // has no Quick-Play and set spells do nothing in this engine).
        const auto &hand = duel.player(seat_).hand;
        std::size_t index = hand.size();
        for (std::size_t i = 0; i < hand.size(); ++i) {
            if (hand[i].props.is_trap()) {
                index = i;
                break;
            }
        }
        if (index == hand.size()) break;  // no trap left in hand
        note(duel.set_spell_trap(index));
        ++actions;
    }
    return actions;
}

int DuelAI::activate_spells(Duel &duel) {
    if (config_.level < kMinLevelUsesSpells) return 0;  // level <= 2: none
    int actions = 0;
    while (!duel.over() && !duel.trigger_window_open()) {
        const auto &hand = duel.player(seat_).hand;
        const int bodies_mine = monster_count(duel, seat_);
        const int bodies_opp = monster_count(duel, 1 - seat_);
        std::size_t index = hand.size();
        int index_choice = 0;
        // Original FUN_00580940 scans hand spells in FIXED priority order.
        std::vector<std::size_t> scan(hand.size());
        for (std::size_t i = 0; i < hand.size(); ++i) scan[i] = i;
        std::stable_sort(scan.begin(), scan.end(), [&](std::size_t a, std::size_t b) {
            return spell_priority(hand[a].id) < spell_priority(hand[b].id);
        });
        for (std::size_t pos = 0; pos < scan.size(); ++pos) {
            const std::size_t i = scan[pos];
            const CardInstance &card = hand[i];
            if (!card.props.is_spell()) continue;
            bool activate = false;
            int choice = 0;
            if (find_ritual(card.id) != nullptr) {
                // Ritual: whenever the engine says it can be done (the
                // tributes are chosen by the engine: fewest, highest Level).
                activate = duel.can_activate_effect(seat_, card.id);
            } else if (const EquipRule *equip = find_equip(card.id)) {
                // Equip spells: the OWN monster that gains the most (strongest
                // first); never worth it on a net loss or onto the rival. The
                // dynamic equips carry no fixed points in the table: United We
                // Stand and Mage Power always add something to our own monster
                // (at least the zone the equip itself occupies), while
                // Megamorph only helps while we trail on LP - ahead it halves
                // the ATK, which is exactly the net loss to refuse.
                bool worth = equip->atk + equip->def > 0;
                if (equip->bonus == EquipBonus::PerFaceUpMonster ||
                    equip->bonus == EquipBonus::PerSpellTrapZone) {
                    worth = true;
                } else if (equip->bonus == EquipBonus::Megamorph) {
                    worth = duel.player(seat_).life_points < duel.player(1 - seat_).life_points;
                }
                if (worth) {
                    int best_atk = -1;
                    for (const int code : duel.equip_targets(seat_, card.id)) {
                        if (code > 5) continue;  // rival side
                        const auto &slot = duel.monster_slot(seat_, code - 1);
                        if (slot.has_value() && slot->props.atk() > best_atk) {
                            best_atk = slot->props.atk();
                            choice = code;
                        }
                    }
                    activate = choice != 0;
                }
            } else if (is_field_spell(card.id)) {
                // Field spells: worth it when the terrain favours our face-up
                // monsters more than the rival's, and it is not already ours.
                int ours = 0;
                int theirs = 0;
                for (int side = 0; side < 2; ++side) {
                    for (const auto &slot : duel.player(side == 0 ? seat_ : 1 - seat_).monster_zones) {
                        if (!slot.has_value() || slot->face_down) continue;
                        const TerrainEffect effect = terrain_effect(
                            card.id, slot->props.type_code, slot->props.attribute_raw,
                            slot->position == Position::Defense);
                        (side == 0 ? ours : theirs) += effect.atk + effect.def;
                    }
                }
                const auto &current = duel.player(seat_).field_zone;
                activate = ours > theirs && !(current.has_value() && current->id == card.id);
            } else switch (card.id) {
                case kPotOfGreed:
                    activate = true;  // always
                    break;
                case kRaigeki:
                    activate = bodies_opp >= 1;
                    break;
                case kDarkHole: {
                    // D13: 0x580940 case 100. Dark Hole is played only when
                    // the AI holds NO Exodia piece (FUN_0057dad0()==0, ids
                    // 16..20 in hand) AND it controls Sangan 47 or Witch
                    // 573 on the field (FUN_005430d0(1,id)>=1).
                    bool exodia_in_hand = false;
                    for (const auto &card : duel.player(seat_).hand) {
                        if (card.id >= 16 && card.id <= 20) exodia_in_hand = true;
                    }
                    bool self_destroyer = false;
                    for (int z = 0; z < 5; ++z) {
                        const auto &slot = duel.monster_slot(seat_, z);
                        if (slot.has_value() &&
                            (slot->id == 47 || slot->id == 573)) self_destroyer = true;
                    }
                    activate = bodies_opp >= 1 && bodies_opp >= bodies_mine &&
                               !exodia_in_hand && self_destroyer;
                    break;
                }
                case kMonsterReborn:
                    activate = graveyard_has_monster(duel, seat_) &&
                               has_free_monster_zone(duel, seat_);
                    break;
                case kPrematureBurial:
                    // D11 (1160): the revival the Reborn rule above already
                    // proves worth playing, plus the card's own gate - the
                    // original only offers it ABOVE 800 LP (FUN_005540d0),
                    // and the AI never pays a cost it cannot afford.
                    activate = duel.player(seat_).life_points > 800 &&
                               graveyard_has_monster(duel, seat_) &&
                               has_free_monster_zone(duel, seat_);
                    break;
                case kSwordsOfRevealingLight:
                    // Level gate (Swords needs >= 4) + only worth locking
                    // when outgunned: the opponent has monsters AND we
                    // control none, or our strongest is weaker.
                    // Web parity (facets:62): do not re-activate while the
                    // rival's Swords still locks attacks
                    // (FUN_00542f30(0,0x15b)==0 in the exe).
                    activate = config_.level >= kMinLevelSwords &&
                               bodies_opp >= 1 &&
                               duel.attack_locked_turns(1 - seat_) == 0 &&
                               (bodies_mine == 0 ||
                                max_field_atk(duel, seat_) <
                                    max_field_atk(duel, 1 - seat_));
                    break;
                case kHeavyStorm:
                    // T4b-4: level >= 6, the opponent controls >= 3
                    // spell/traps AND we control NONE - the real card
                    // wipes OUR set row too, so the AI only fires it
                    // into an empty own back row.
                    activate = config_.level >= kMinLevelHeavyStorm &&
                               spell_trap_count(duel, 1 - seat_) >=
                                   kHeavyStormOppStMin &&
                               spell_trap_count(duel, seat_) == 0;
                    break;
                case kGracefulCharity:
                    // T4b-4: draw 3 + random-discard 2 is worth it only
                    // with a SMALL hand (<= 3 cards at the scan; the
                    // level >= 3 spell gate already applies above).
                    activate =
                        hand.size() <= static_cast<std::size_t>(kGracefulMaxHand);
                    break;
                case kHarpiesFeatherDuster:
                    // T4b-5: level >= 6 and the opponent controls >= 3
                    // spell/traps. Unlike Heavy Storm the real card wipes
                    // only the OPPONENT's row, so an own set card does
                    // NOT veto the gate.
                    activate = config_.level >= kMinLevelFeatherDuster &&
                               spell_trap_count(duel, 1 - seat_) >=
                                   kFeatherDusterOppStMin;
                    break;
                case kTributeToTheDoomed:
                    // T4 batch 4: pays a card to kill their best monster -
                    // only worth it when outgunned and with a card to pay
                    // (the spell itself is already not counted below).
                    activate = bodies_opp >= 1 && hand.size() >= 2 &&
                               max_field_atk(duel, 1 - seat_) >
                                   max_field_atk(duel, seat_);
                    break;
                case kDeSpell: {
                    // T4 batch 5: fires whenever the OPPONENT has a Spell on
                    // the field (the engine requirement now accepts a Spell on
                    // either side, so the AI checks the rival's row itself).
                    bool opponent_spell = false;
                    for (const auto &slot : duel.player(1 - seat_).spell_trap_zones) {
                        if (slot.has_value() && slot->props.is_spell()) opponent_spell = true;
                    }
                    activate = opponent_spell && duel.can_activate_effect(seat_, card.id);
                    break;
                }
                case kRemoveTrap: {
                    // Worth it only against a RIVAL face-up Trap.
                    bool rival_trap = false;
                    for (const auto &slot : duel.player(1 - seat_).spell_trap_zones) {
                        if (slot.has_value() && !slot->face_down && slot->props.is_trap()) {
                            rival_trap = true;
                        }
                    }
                    activate = rival_trap && duel.can_activate_effect(seat_, card.id);
                    break;
                }
                case kFissure:
                    // Handler 0x559cf0: the AI plays it whenever the rival has
                    // a face-up monster (the engine requirement is the gate).
                    activate = duel.can_activate_effect(seat_, card.id);
                    break;
                case kScapegoat:
                    // S24: special-summon 4 Sheep Tokens in Defense + lock the
                    // attack this turn. Engine requirement is the gate
                    // (>= 4 free monster zones).
                    activate = duel.can_activate_effect(seat_, card.id);
                    break;
                case kRedMedicine:
                case kGoblinsRemedy:
                case kDianKeto:
                case kBlueMedicine:
                case kSoulOfThePure: {
                    // Heal only when the whole gain is not wasted.
                    const int gain = card.id == kRedMedicine ? 500
                                     : card.id == kGoblinsRemedy ? 600
                                     : card.id == kBlueMedicine ? 400
                                     : card.id == kSoulOfThePure ? 800 : 1000;
                    activate = duel.player(seat_).life_points + gain <= 8000;
                    break;
                }
                case kSparks:
                case kHinotama:
                case kFinalFlame:
                case kRaimei:
                    activate = true;  // free damage
                    break;
                case kTremendousFire:
                    // Costs 500 of our own life: only with a comfortable margin.
                    activate = duel.player(seat_).life_points > 1500;
                    break;
                case kGiantTrunade:
                    // T4 batch 5: bounce their back row when they hold >= 2
                    // and we hold none (it returns OUR row too).
                    activate = spell_trap_count(duel, 1 - seat_) >= 2 &&
                               spell_trap_count(duel, seat_) == 0;
                    break;
                case kChangeOfHeart:
                    // T4 batch 6: steal their best body when it beats ours
                    // and attack with it this turn (the engine requirement
                    // covers "an opposing monster" and "a free zone").
                    activate = duel.can_activate_effect(seat_, card.id) &&
                               max_field_atk(duel, 1 - seat_) >
                                   max_field_atk(duel, seat_) + kChangeOfHeartMargin;
                    break;
                case kTwoProngedAttack:
                case kBackupSoldier:
                    activate = false;  // costs own monsters / needs targeting: never
                    break;
                case kConfiscation:
                case kDelinquentDuo:
                case kCardDestruction:
                case kNoblemanOfCrossout:
                case kMysticalSpaceTyphoon:
                case kForcefulSentry:
                    activate = false;  // hand-knowledge/targeting: never
                    break;
                case kFusionSage:
                default:
                    activate = false;  // documented gap / unknown effect
                    break;
            }
            if (activate) {
                index = i;
                index_choice = choice;
                break;
            }
        }
        if (index == hand.size()) break;  // nothing worth activating
        const ActionError activated = duel.activate_hand_spell(index, index_choice);
        note(activated);
        // T4 batch 5: a refused activation keeps the card in hand, so the
        // scan would pick it again forever - stop instead.
        if (activated != ActionError::None) break;
        ++actions;
        // Monster Reborn's revival can open the opponent's OnSummon
        // window; the harness answers it and calls run_turn again.
    }
    return actions;
}

// S21.3: fuses from hand. Polymerization is an ignition spell, so the same
// level gate as the other spells applies; the engine's fusion_options() is
// the SAME pre-check fusion_summon re-validates, so no rejection (errors_)
// can come from here. Policy (pinned by ai_test.cpp):
//   - never trade materials for a body that is not STRICTLY stronger than
//     every material (a downgrade wastes cards and a Polymerization);
//   - among the options that pass, take the highest result atk; ties keep
//     Fusion Deck order (deterministic, no RNG).
int DuelAI::fusion_summon(Duel &duel) {
    if (config_.level < kMinLevelFusion) return 0;
    const std::vector<Duel::FusionOption> options = duel.fusion_options();
    if (options.empty()) return 0;
    const PlayerState &me = duel.player(seat_);
    // The Fusion Deck carries the props, so the result's atk needs no
    // catalog lookup (S21.2 stored CardInstance, not ids).
    const auto result_atk = [&me](std::uint16_t id) {
        for (const CardInstance &card : me.fusion_deck) {
            if (card.id == id) return card.props.atk();
        }
        return 0;
    };
    // S21.5: a material may sit in the hand OR on this seat's monster row, so
    // the upgrade test reads the physical card the option names.
    const auto material_atk = [&duel, &me, this](const Duel::FusionMaterialRef &ref) {
        if (ref.from_field) {
            const auto &slot = duel.monster_slot(seat_, static_cast<int>(ref.index));
            return slot.has_value() ? slot->props.atk() : 0;
        }
        return ref.index < me.hand.size() ? me.hand[ref.index].props.atk() : 0;
    };
    std::size_t best = options.size();
    for (std::size_t i = 0; i < options.size(); ++i) {
        const int atk = result_atk(options[i].result);
        bool upgrade = true;
        for (std::uint8_t k = 0; k < options[i].count; ++k) {
            if (atk <= material_atk(options[i].materials[k])) {
                upgrade = false;
                break;
            }
        }
        if (!upgrade) continue;
        if (best == options.size() || atk > result_atk(options[best].result)) {
            best = i;
        }
    }
    if (best == options.size()) return 0;
    const Duel::FusionOption &chosen = options[best];
    const std::vector<Duel::FusionMaterialRef> materials(
        chosen.materials.begin(),
        chosen.materials.begin() + chosen.count);
    note(duel.fusion_summon(chosen.result, materials));
    return 1;  // a Special Summon: the normal summon stays available
}

int DuelAI::summon_or_set_monster(Duel &duel) {
    const PlayerState &me = duel.player(seat_);
    if (me.normal_summoned_this_turn) return 0;  // one normal summon per turn
    const int opp = 1 - seat_;
    const int bodies = monster_count(duel, seat_);
    const int free = 5 - bodies;

    // Candidate selection by level (see ai.hpp).
    std::size_t chosen_index = 0;
    bool selected = false;
    if (config_.level < kMinLevelSmartSelection) {
        // level <= 3: the FIRST playable monster; never tribute-summons.
        // T4b-3 pre-check fix: a no-tribute summon still needs a FREE
        // zone - with all five zones full NOTHING is playable, so return
        // instead of asking the engine and collecting its ZoneFull
        // rejection in errors() (the level >= 4 branch below already folds
        // `free > 0` into its playability test).
        if (free == 0) return 0;
        for (std::size_t i = 0; i < me.hand.size(); ++i) {
            const CardInstance &card = me.hand[i];
            if (!card.props.is_monster()) continue;
            if (card.props.sub_type == SubType::Ritual) continue;  // only its ritual spell summons it
            if (find_spirit(card.id) != nullptr) continue;  // Aqua Spirit / Garuda: Special Summon only
            if (is_exodia_piece(card)) continue;
            if (required_tributes(card) > 0) continue;
            chosen_index = i;
            selected = true;
            break;
        }
    } else {
        // level >= 4: highest-atk playable monster; ties broken by RNG.
        int best_atk = -1;
        std::vector<std::size_t> tied;
        for (std::size_t i = 0; i < me.hand.size(); ++i) {
            const CardInstance &card = me.hand[i];
            if (!card.props.is_monster()) continue;
            if (card.props.sub_type == SubType::Ritual) continue;  // only its ritual spell summons it
            if (find_spirit(card.id) != nullptr) continue;  // Aqua Spirit / Garuda: Special Summon only
            if (is_exodia_piece(card)) continue;
            const int needed = required_tributes(card);
            const bool playable = needed == 0 ? free > 0 : bodies >= needed;
            if (!playable) continue;
            const int atk = card.props.atk();
            if (atk > best_atk) {
                best_atk = atk;
                tied.assign(1, i);
            } else if (atk == best_atk) {
                tied.push_back(i);
            }
        }
        if (!tied.empty()) {
            std::uniform_int_distribution<std::size_t> pick(0,
                                                            tied.size() - 1);
            chosen_index = tied[pick(rng_)];
            selected = true;
        }
    }
    if (!selected) return 0;

    const CardInstance card = me.hand[chosen_index];
    const int needed_tributes = required_tributes(card);

    // Tributes: the lowest-atk bodies first (zone order breaks ties).
    std::vector<int> tribute_zones;
    if (needed_tributes > 0) {
        std::vector<std::pair<int, int>> by_atk;  // (atk, zone)
        for (int z = 0; z < 5; ++z) {
            const auto &slot = duel.monster_slot(seat_, z);
            if (slot.has_value()) by_atk.emplace_back(slot->props.atk(), z);
        }
        std::sort(by_atk.begin(), by_atk.end());
        for (int i = 0; i < needed_tributes; ++i) {
            tribute_zones.push_back(by_atk[static_cast<std::size_t>(i)].second);
        }
    }

    // Weak candidate (atk <= 1000, no tributes): set face-down defense
    // instead of a suicide attack summon.
    bool set_face_down = false;
    if (needed_tributes == 0 && card.props.atk() <= kWeakMonsterAtk) {
        if (config_.level < kMinLevelSmartSelection) {
            set_face_down = monster_count(duel, opp) >= 1;  // any monster
        } else {
            // T62: a TIE also favors the set. The old strict '>' made the
            // smart tiers summon a weak body face-up whenever both fields
            // topped at the same ATK (e.g. a mirror of weak flip monsters),
            // so the AI never set - and therefore never flip-summoned - in
            // those matchups. Equal best ATK means attacking into it trades,
            // so the face-down body is the better play. Against an EMPTY
            // field it still summons (setting there wastes the body).
            const int opp_best = max_field_atk(duel, opp);
            const int my_best = max_field_atk(duel, seat_);
            set_face_down = monster_count(duel, opp) >= 1 && opp_best >= my_best;
        }
    }

    const ActionError error =
        set_face_down ? duel.set_monster(chosen_index, tribute_zones)
                      : duel.normal_summon(chosen_index, Position::Attack,
                                           tribute_zones);
    note(error);
    return error == ActionError::None ? 1 : 0;
}

int DuelAI::battle_phase(Duel &duel) {
    int actions = 0;
    const int opp = 1 - seat_;
    bool declined[5] = {false, false, false, false, false};
    // T4b-2 defensive pre-check: a lock can only be set in a Main Phase,
    // so it should never be active here — but re-check it anyway so no
    // AttackLocked rejection can be generated under any circumstance.
    if (duel.attack_locked_turns(static_cast<int>(seat_)) > 0 || duel.opening_turn()) return actions;
    while (!duel.over() && !duel.trigger_window_open()) {
        // Next attacker: face-up, attack position, has not attacked.
        int zone = -1;
        int our_atk = 0;
        for (int z = 0; z < 5; ++z) {
            if (declined[z]) continue;
            const auto &slot = duel.monster_slot(seat_, z);
            if (!slot.has_value()) continue;
            if (slot->face_down || slot->position != Position::Attack) continue;
            if (slot->attacked_this_turn) continue;
            if (slot->circle_locked || slot->attack_locked) continue;
            zone = z;
            our_atk = slot->props.atk();
            break;
        }
        if (zone < 0) break;

        const int opp_count = monster_count(duel, opp);
        const int my_count = monster_count(duel, seat_);
        int target;
        if (opp_count == 0) {
            target = -1;  // direct attack: every level takes it
        } else {
            int favorable = -1;
            int first = -1;
            for (int z = 0; z < 5; ++z) {
                const auto &slot = duel.monster_slot(opp, z);
                if (!slot.has_value()) continue;
                if (first < 0) first = z;
                if (favorable >= 0) continue;
                const int real_stat =
                    (slot->face_down || slot->position == Position::Defense)
                        ? slot->props.def()
                        : slot->props.atk();
                if (our_atk > real_stat) favorable = z;  // strictly favorable
            }
            bool attack;
            if (config_.level <= kMaxLevelAggressiveBattle) {
                attack = true;  // dumb aggression: attack with everything
            } else if (config_.level >= kMinLevelCautiousBattle) {
                attack = favorable >= 0;  // cautious: favorable or direct only
            } else {
                attack = favorable >= 0 ||
                         my_count >= opp_count + kDominationMargin;
            }
            if (!attack) {
                declined[zone] = true;  // try the next monster instead
                continue;
            }
            target = favorable >= 0 ? favorable : first;
        }
        note(duel.attack(zone, target));
        ++actions;
        // An attack can open the defender's OnAttackDeclared window; the
        // harness answers it (resuming or fizzling the attack) and calls
        // run_turn again, which re-enters here in the Battle phase.
        if (duel.over() || duel.trigger_window_open()) return actions;
    }
    return actions;
}

int DuelAI::respond_window(Duel &duel) {
    beat_duel_ = &duel;
    const std::optional<Duel::TriggerWindowInfo> info = duel.trigger_window();
    if (!info.has_value() || info->owner != static_cast<int>(seat_)) {
        ++errors_;  // caller precondition: route only our own windows
        return 0;
    }
    int actions = 0;

    // A mid-attack question: the AI always takes the offer.
    if (info->timing == EffectTiming::BattlePrompt) {
        const std::vector<int> choices = duel.battle_prompt_choices();
        note(duel.choose_flip_target(choices.empty() ? 0 : choices.front()));
        return 1;
    }

    // A flip effect that needs a target (Hane-Hane, Man-Eater Bug): the AI
    // takes the engine default, the rival's strongest monster.
    if (info->timing == EffectTiming::OnFlipSelf) {
        note(duel.choose_flip_target(0));
        return 1;
    }

    // T4b-2: OnDestroyedSelf windows (Sangan/Witch) name the trigger
    // themselves — the card is in the GY, there is no zone candidate — and
    // are ALWAYS activated, at EVERY level (the search costs nothing).
    // A successful activation may leave the window open for the NEXT
    // queued trigger; that remainder is answered by the harness's next
    // respond_window call, not by a defensive close.
    if (info->timing == EffectTiming::OnDestroyedSelf) {
        const ActionError error = duel.activate_self_trigger();
        note(error);
        ++actions;
        if (error != ActionError::None && duel.trigger_window_open()) {
            note(duel.resolve_trigger_window());  // defensive close
            ++actions;
        }
        return actions;
    }

    // S23 (L188): response window (Magic Jammer / Seven Tools). The exe
    // calls the same card handler as its decision with NO want-gate in the
    // reachable snippets, so the evidenced behavior is "the AI counters
    // whenever the preconditions hold" - no level gate (odd/analysis/
    // duel-effects-re.md, "AI side": the function containing 0x5787a0 was
    // not read from its entry, so an upstream level/strategic gate cannot
    // be excluded yet - declared debt in S23.4). The window only opens
    // while a counter is held and its precondition passed, so a non-empty
    // candidate list always means "counter". ASSUMPTION (S23.4): the card
    // Jammer discards is picked at random (activate_response(-1)).
    if (info->timing == EffectTiming::ResponseWindow) {
        const std::vector<int> counters = duel.pending_response_cards();
        if (!counters.empty()) {
            const ActionError error = duel.activate_response(
                static_cast<std::size_t>(counters.front()), -1);
            note(error);
            ++actions;
            if (error != ActionError::None && duel.trigger_window_open()) {
                note(duel.resolve_trigger_window());  // defensive close
                ++actions;
            }
        } else {
            // Defensive: a response window with no candidate cannot happen
            // (the window only opens while one is held); decline instead of
            // deadlocking.
            note(duel.resolve_trigger_window());
            ++actions;
        }
        return actions;
    }

    // First activatable candidate whose per-CARD gate passes:
    // pending_triggers already matches the window timing, so only the
    // set-this-turn rule (TrapJustSet) and the card's own heuristic can
    // veto - both pre-checked so the AI never generates engine
    // rejections. T4b-4: the heuristic is evaluated per candidate CARD
    // because an OnAttackDeclared window now mixes Mirror Force, Ring of
    // Destruction and (T4b-5) Magic Cylinder, whose gates differ; with a single card kind
    // per timing the chosen zone is IDENTICAL to the previous
    // first-candidate check (pinned by the unchanged T4b/T4b-2 tests).
    int zone = -1;
    int choice = 0;  // target pick for Reinforcements / Castle Walls
    if (config_.level > kMaxLevelDumbWindows) {
        for (int z : duel.pending_triggers()) {
            const auto &slot = duel.player(seat_).spell_trap_zones[z];
            if (!slot.has_value() || slot->set_this_turn) continue;
            bool gate = false;
            if (info->timing == EffectTiming::OnSummon) {
                const auto &summoned = duel.monster_slot(
                    info->summoned_player, info->summoned_zone);
                const int summoned_atk =
                    summoned.has_value() ? summoned->props.atk() : 0;
                // Original: responds whenever the engine PRE passes
                // (ATK >= 1000); no "no own monster" condition (decoded
                // FUN_0057fb00, cf. web parity fix).
                gate = summoned_atk >= kTrapHoleMinAtk;
            } else if (info->timing == EffectTiming::OnAttackDeclared) {
                if (slot->id == kRingOfDestruction) {
                    // T4b-4 Ring of Destruction policy: the trap
                    // sacrifices OUR own strongest monster and burns
                    // BOTH players, so it fires only when we control a
                    // monster AND (our strongest atk <= 1000 - cheap
                    // symmetric burn - OR the attacker outguns our
                    // strongest - the battle would cost at least as
                    // much). Never with an empty own field: the op
                    // would resolve as a no-op and waste the trap.
                    const int our_strongest = max_field_atk(duel, seat_);
                    const auto &attacker = duel.monster_slot(
                        info->attack_player, info->attack_zone);
                    const int attacker_atk =
                        attacker.has_value() ? attacker->props.atk() : 0;
                    gate = our_strongest > 0 &&
                           (our_strongest <= kRingWeakOwnAtk ||
                            attacker_atk > our_strongest);
                } else if (slot->id == kTwoProngedAttack) {
                    // D13: original 0x57f090 case 0x3ed. Own best = max of
                    // ATK/DEF over our five zones; fire when a face-up rival
                    // monster has ATK strictly above it. The engine's
                    // requirement already checks the two-own/one-rival bodies.
                    int own_best = 0;
                    for (const auto &mine : duel.player(seat_).monster_zones) {
                        if (!mine.has_value()) continue;
                        own_best = std::max(own_best, mine->props.atk());
                        own_best = std::max(own_best, mine->props.def());
                    }
                    gate = false;
                    for (const auto &rival : duel.player(1 - seat_).monster_zones) {
                        if (rival.has_value() && !rival->face_down &&
                            rival->props.atk() > own_best) {
                            gate = true;
                            break;
                        }
                    }
                } else if (slot->id == kSpellbindingCircle) {
                    // D13: 0x57f090 case 0x15c (attack event, global
                    // DAT_00a133f2&1 == 0). Fire when the attacker's ATK
                    // equals the rival side's strongest ATK
                    // (FUN_0057d6f0(0,-1,1,0)) OR we already control an
                    // active Spellbinding Circle (FUN_00542f30(1,0x15c)).
                    const auto &attacker = duel.monster_slot(
                        info->attack_player, info->attack_zone);
                    const int attacker_atk =
                        attacker.has_value() ? attacker->props.atk() : 0;
                    int rival_best = 0;
                    for (const auto &rival : duel.player(1 - seat_).monster_zones) {
                        if (rival.has_value()) {
                            rival_best = std::max(rival_best, rival->props.atk());
                        }
                    }
                    bool own_active = false;
                    for (const auto &mine : duel.player(seat_).spell_trap_zones) {
                        if (mine.has_value() && mine->id == kSpellbindingCircle) {
                            own_active = true;
                        }
                    }
                    gate = (attacker_atk > 0 && attacker_atk == rival_best) || own_active;
                } else if (slot->id == kReinforcements || slot->id == kCastleWalls) {
                    // Original 0x57f090: only when the attacked monster is ours
                    // and the +500 flips the battle (the attacker leads by less
                    // than 500 over the stat that decides it).
                    const auto &attacker =
                        duel.monster_slot(info->attack_player, info->attack_zone);
                    const auto &target = info->attack_target >= 0
                                             ? duel.monster_slot(seat_, info->attack_target)
                                             : std::optional<CardInstance>{};
                    if (attacker.has_value() && target.has_value()) {
                        const bool defending =
                            target->face_down || target->position == Position::Defense;
                        const bool wants_atk = slot->id == kReinforcements;
                        if (wants_atk != defending) {
                            const int stat = wants_atk ? target->props.atk() : target->props.def();
                            const int lead = attacker->props.atk() - stat;
                            gate = lead >= 0 && lead < 500;
                            if (gate) choice = 1 + info->attack_target;
                        }
                    }
                } else if (slot->id == kMagicCylinder) {
                    // T4b-5 Magic Cylinder policy (see ai.hpp): level >= 4
                    // AND the attack is THREATENING - a direct attack with
                    // atk >= 500, or the attacker would WIN its battle
                    // against the target (attacker atk > the target's
                    // real stat with the same pre-flip evaluation the
                    // battle phase uses). A battle WE would win is let
                    // through: resolving it destroys their monster, while
                    // cancelling would spare it.
                    const auto &attacker = duel.monster_slot(
                        info->attack_player, info->attack_zone);
                    const int attacker_atk =
                        attacker.has_value() ? attacker->props.atk() : 0;
                    bool threatening = false;
                    if (info->attack_target < 0) {
                        threatening = attacker_atk >= kCylinderMinDirectAtk;
                    } else {
                        const auto &target = duel.monster_slot(
                            seat_, info->attack_target);
                        if (target.has_value()) {
                            const int real_stat =
                                (target->face_down ||
                                 target->position == Position::Defense)
                                    ? target->props.def()
                                    : target->props.atk();
                            threatening = attacker_atk > real_stat;
                        }
                    }
                    gate = config_.level >= kMinLevelCylinder && threatening;
                } else if (slot->id == kMirrorForce) {
                    // D13: 0x57f090 case 0x420 (shared with Waboku 0x41f).
                    // The decoded inner OR uses only the ATTACKING side's
                    // zone stat, monster counts and ATK sums against 8000.
                    // The outer attacker-vs-defender stat compare cannot be
                    // mapped faithfully (the exe's S4/Z9 fields are not
                    // identified), so it is approximated by the attacker's
                    // own stat >= 0 (always true). Do NOT use 0x5db/1499:
                    // that belongs to cases 0x3c0/0x3ab, not 0x420.
                    const int atk_side = info->attack_player;
                    const auto &striker = duel.monster_slot(atk_side, info->attack_zone);
                    const int striker_atk = striker.has_value() ? striker->props.atk() : 0;
                    int sum_self = 0, sum_opp = 0, cnt_self = 0, cnt_opp = 0;
                    for (int z2 = 0; z2 < 5; ++z2) {
                        const auto &mine = duel.monster_slot(atk_side, z2);
                        const auto &theirs = duel.monster_slot(1 - atk_side, z2);
                        if (mine.has_value()) { ++cnt_self; sum_self += mine->props.atk(); }
                        if (theirs.has_value()) { ++cnt_opp; sum_opp += theirs->props.atk(); }
                    }
                    gate = striker_atk >= kInitialLpGate ||
                           (cnt_opp == 0 && cnt_self > 1) ||
                           sum_self >= kInitialLpGate ||
                           (sum_self < kInitialLpGate && sum_opp <= sum_self);
                    (void)kMirrorForceMinAtk;  // legacy heuristic retired here
                } else {
                    gate = false;
                }
            }
            // Ignition effects never sit in a window (gate stays false).
            if (gate) {
                zone = z;
                break;
            }
        }
    }
    const bool activate = zone >= 0;

    if (activate) {
        const ActionError error = duel.activate_set_trap(zone, choice);
        note(error);
        ++actions;
        // Defensive close ONLY on a failed activation: a successful one
        // can legitimately leave a queued T4b-2 self-trigger window open
        // (answered by the harness's next respond_window call).
        if (error != ActionError::None && duel.trigger_window_open()) {
            note(duel.resolve_trigger_window());
            ++actions;
        }
    } else {
        note(duel.resolve_trigger_window());
        ++actions;
    }
    return actions;
}

}  // namespace poc::duel
