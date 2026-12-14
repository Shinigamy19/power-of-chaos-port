#include "poc/duel/duel.hpp"
#include "poc/duel/continuous.hpp"
#include "poc/duel/equips.hpp"
#include "poc/duel/rituals.hpp"
#include "poc/duel/spirits.hpp"
#include "poc/duel/terrain.hpp"

#include <algorithm>
#include <functional>

namespace poc::duel {

namespace {

// T4b-5: the SINGLE implementation behind ReturnFirstSpellFromGyToHand
// (Magician of Faith) and ReturnFirstTrapFromGyToHand (Mask of Darkness) -
// the documented kind-discriminated generalization of the T4b-3 op. Takes
// the FIRST card of the requested kind from the FRONT of the graveyard
// (GY order = oldest first) back to hand, exactly one card; the remaining
// GY order is untouched (no shuffle). Returns false (a clean no-op) when
// the graveyard holds no card of that kind.
bool return_first_gy_card_of_kind(PlayerState &state, bool want_trap) {
    auto it = std::find_if(state.graveyard.begin(), state.graveyard.end(),
                           [want_trap](const CardInstance &c) {
                               return want_trap ? c.props.is_trap()
                                                : c.props.is_spell();
                           });
    if (it == state.graveyard.end()) return false;
    state.hand.push_back(*it);
    state.graveyard.erase(it);
    return true;
}

// FUN_00542150: "is this card an Effect Monster?" for Ceasefire's damage count. It answers 0 for
// every non-monster type code (>= 0x15), 1 when FUN_00541950 returns subtype code 1 (SubType
// Effect), and otherwise ORs a five-id whitelist (0x4d9/0x2da/0x32c/0x536/0x5f6 =
// 1241/730/812/1334/1526). See odd/analysis/duel-effects-re.md.
bool ceasefire_effect_monster(const CardInstance &card) {
    if (card.props.sub_type == SubType::Effect) return true;
    switch (card.id) {
        case 730:   // Relinquished
        case 812:
        case 1241:
        case 1334:  // Thousand-Eyes Restrict
        case 1526:
            return true;
        default:
            return false;
    }
}

// Card 1074 "Sastre del inconstante" (Kaiba tutorial 4, L44). EXE row
// 0x5abed8 -> handler FUN_0055c080 at 0x55c080-0x55c17e, filter
// FUN_00550b10: an equip in the activator's OWN S/T zones whose current host
// is face-up, plus at least one DIFFERENT valid host on either field. The
// handler queues actions 0x8a/0x84 to rebind that equip to the chosen monster;
// stats then recompute via the normal equip pipeline. Its exact response
// window (flags +4 & 4 == 0, +0xa & 7 == 2) is UNDECODED, so the port
// approximates it as a hand Ignition. The EXE enumerates equips through its
// own chooser; this port auto-picks the FIRST own equip that has a valid
// different host. Only ONE equip is rebound — deliberately NOT the shared
// rebind_equips() helper, which would move EVERY equip on the old host.
struct EquipMovePlan {
    int st_zone{-1};    // own S/T zone holding the equip
    int old_side{-1};
    int old_zone{-1};
    int new_side{-1};
    int new_zone{-1};
};

bool equip_move_has_other_host(const Duel &duel, int player, const EquipRule &rule,
                               int old_side, int old_zone) {
    for (int rel = 0; rel < 2; ++rel) {
        const int side = rel == 0 ? player : 1 - player;
        for (int z = 0; z < 5; ++z) {
            if (side == old_side && z == old_zone) continue;  // the SAME host is not a move
            const auto &slot = duel.player(side).monster_zones[z];
            if (slot.has_value() && !slot->face_down && equip_accepts(rule, slot->id, effective_props(*slot))) {
                return true;
            }
        }
    }
    return false;
}

bool equip_move_source(const Duel &duel, int player, EquipMovePlan &out) {
    for (int z = 0; z < 5; ++z) {  // zone order = the UI's hand-targets order
        const auto &slot = duel.player(player).spell_trap_zones[z];
        if (!slot.has_value() || slot->bind_kind != 2) continue;
        const int old_side = slot->bound_side;
        const int old_zone = slot->bound_zone;
        if (old_side < 0 || old_side > 1 || old_zone < 0 || old_zone > 4) continue;
        const auto &host = duel.player(old_side).monster_zones[old_zone];
        if (!host.has_value() || host->face_down) continue;
        const EquipRule *rule = find_equip(slot->id);
        if (rule == nullptr || !equip_accepts(*rule, host->id, effective_props(*host))) continue;
        if (!equip_move_has_other_host(duel, player, *rule, old_side, old_zone)) continue;
        out.st_zone = z;
        out.old_side = old_side;
        out.old_zone = old_zone;
        return true;
    }
    return false;
}

bool equip_move_plan(const Duel &duel, int player, int choice, EquipMovePlan &out) {
    if (!equip_move_source(duel, player, out)) return false;
    const std::vector<int> codes = duel.equip_targets(player, 1074);
    const int code = choice == 0 ? (codes.empty() ? -1 : codes.front()) : choice;
    if (std::find(codes.begin(), codes.end(), code) == codes.end()) return false;
    const int rel = (code - 1) / 5;
    out.new_side = rel == 0 ? player : 1 - player;
    out.new_zone = (code - 1) % 5;
    return true;
}

}  // namespace

const char *engine_version() {
    return "poc-core 0.2.0-duel";
}

int starting_life_points() {
    return 8000;
}

Duel::Duel(std::vector<CardInstance> deck_p1, std::vector<CardInstance> deck_p2,
           DuelConfig config, std::uint32_t seed, const EffectTable *effects)
    : config_(config), rng_(seed), effects_(effects) {
    players_[0].deck = std::move(deck_p1);
    players_[1].deck = std::move(deck_p2);
    players_[0].life_points = starting_life_points();
    players_[1].life_points = starting_life_points();
}

void Duel::start() {
    if (config_.shuffle_decks) {
        for (PlayerState &state : players_) {
            std::shuffle(state.deck.begin(), state.deck.end(), rng_);
        }
    }
    // Opening hand: five cards each.
    // The opening deal never wins by itself: a complete Exodia hand wins on
    // the first real draw, like the original's scene (Draw Phase).
    for (int i = 0; i < 5; ++i) draw_or_lose(0, false);
    for (int i = 0; i < 5; ++i) draw_or_lose(1, false);
    if (over_) return;
    // T11b / S11.6: the RPS winner decides who opens. Normalized here so
    // every caller (JNI included) gets the same contract: only 1 selects
    // seat 1.
    current_ = config_.starting_player == 1 ? 1 : 0;
    opening_turn_ = true;
    begin_turn();
}

namespace {
// Catalog ids of the five Forbidden One pieces (identical in every pack).
constexpr std::uint16_t kExodiaPieces[5] = {16, 17, 18, 19, 20};
}  // namespace

bool Duel::holds_all_exodia(int player) const {
    for (const std::uint16_t piece : kExodiaPieces) {
        bool found = false;
        for (const CardInstance &card : players_[player].hand) {
            if (card.id == piece) {
                found = true;
                break;
            }
        }
        if (!found) return false;
    }
    return true;
}

void Duel::draw_or_lose(int player, bool check_exodia) {
    PlayerState &state = players_[player];
    if (state.deck.empty()) {
        over_ = true;
        winner_ = 1 - player;
        return;
    }
    CardInstance drawn = state.deck.front();
    state.deck.erase(state.deck.begin());
    int parasite_zone = -1;
    for (int z = 0; drawn.infesting && z < 5 && parasite_zone < 0; ++z) {
        if (zone_open(player, z)) parasite_zone = z;
    }
    if (parasite_zone >= 0) {
        drawn.infesting = false;
        drawn.face_down = false;
        drawn.position = Position::Defense;
        drawn.special_summoned = true;
        state.monster_zones[parasite_zone] = drawn;
        state.life_points -= 1000;
        check_life_points(player);
    } else {
        state.hand.push_back(drawn);
    }
    // FUN_0054f140: 500 LP per face-up copy of Solemn Wishes (0x519), not a flat 500.
    int wishes = 0;
    for (const auto &slot : state.spell_trap_zones) {
        if (slot.has_value() && !slot->face_down && continuous_kind(slot->id) == Continuous::SolemnWishes) ++wishes;
    }
    if (wishes > 0) {
        state.life_points += 500 * wishes;
        life_points_changed();  // Megamorph: an LP gain may cross the rival's
    }
    if (check_exodia && holds_all_exodia(player)) {
        over_ = true;
        winner_ = player;
        exodia_victory_ = true;
    }
}

void Duel::clear_turn_flags(PlayerState &state) {
    state.normal_summoned_this_turn = false;
    for (auto &slot : state.monster_zones) {
        if (!slot.has_value()) continue;
        slot->summoned_this_turn = false;
        slot->position_changed_this_turn = false;
        slot->attacked_this_turn = false;
        slot->first_strike_spent = false;
        slot->set_this_turn = false;
        slot->flip_summoned_this_turn = false;
        slot->effect_used_this_turn = false;
    }
    // Spell/trap timing: end_turn already cleared the flag of the player
    // whose turn ended (see there); this keeps the older per-player reset as
    // a harmless second pass.
    for (auto &slot : state.spell_trap_zones) {
        if (!slot.has_value()) continue;
        slot->set_this_turn = false;
    }
}

void Duel::strip_temp_bonus(CardInstance &card) {
    if (card.equip_atk != 0) {
        card.props.atk_stored = static_cast<std::uint16_t>(
            std::max(0, static_cast<int>(card.props.atk_stored) - card.equip_atk / 10));
        card.equip_atk = 0;
    }
    if (card.equip_def != 0) {
        card.props.def_stored = static_cast<std::uint16_t>(
            std::max(0, static_cast<int>(card.props.def_stored) - card.equip_def / 10));
        card.equip_def = 0;
    }
    if (card.terrain_atk != 0) {
        card.props.atk_stored = static_cast<std::uint16_t>(
            std::max(0, static_cast<int>(card.props.atk_stored) - card.terrain_atk / 10));
        card.terrain_atk = 0;
    }
    if (card.terrain_def != 0) {
        card.props.def_stored = static_cast<std::uint16_t>(
            std::max(0, static_cast<int>(card.props.def_stored) - card.terrain_def / 10));
        card.terrain_def = 0;
    }
    if (card.temp_atk != 0) {
        card.props.atk_stored = static_cast<std::uint16_t>(
            std::max(0, static_cast<int>(card.props.atk_stored) - card.temp_atk / 10));
        card.temp_atk = 0;
    }
    if (card.temp_def != 0) {
        card.props.def_stored = static_cast<std::uint16_t>(
            std::max(0, static_cast<int>(card.props.def_stored) - card.temp_def / 10));
        card.temp_def = 0;
    }
}

void Duel::maybe_labyrinth_shadow(int side, int zone, std::uint16_t offered_id) {
    // The original checks the offered card's id (365) and the equip's own id
    // (0x28b) inside its state machine (reference f583f40); Wall Shadow 0x170 is
    // looked up in the deck (0x569300) and summoned only with a free zone
    // (0x570b40, 0x56a000). Assumptions: face-up Attack Position and the
    // trigger on ANY tribute of the host (the exact menu action is not
    // captured); a missing Wall Shadow or a full field does nothing.
    if (offered_id != 365) return;
    bool equipped = false;
    for (const auto &slot : players_[side].spell_trap_zones) {
        if (slot.has_value() && !slot->face_down && slot->id == 651 &&
            slot->bind_kind == 2 && slot->bound_side == side && slot->bound_zone == zone) {
            equipped = true;
        }
    }
    if (!equipped) return;
    int free_zone = -1;
    for (int z = 0; z < 5 && free_zone < 0; ++z) {
        if (zone_open(side, z)) free_zone = z;
    }
    if (free_zone < 0) return;
    auto it = std::find_if(players_[side].deck.begin(), players_[side].deck.end(),
                           [](const CardInstance &c) { return c.id == 368; });
    if (it == players_[side].deck.end()) return;
    CardInstance shadow = *it;
    players_[side].deck.erase(it);
    shadow.face_down = false;
    shadow.position = Position::Attack;
    shadow.set_this_turn = false;
    shadow.summoned_this_turn = true;
    shadow.attacked_this_turn = false;
    shadow.position_changed_this_turn = false;
    shadow.special_summoned = true;
    players_[side].monster_zones[free_zone] = shadow;
    shuffle_after_effect(side);
    recompute_terrain();
}

bool Duel::equip_card_destroyed(CardInstance &card, int side) {
    if (card.bind_kind != 2 || card.face_down) return true;
    const int host_side = card.bound_side;
    const int host_zone = card.bound_zone;
    card.bound_side = card.bound_zone = -1;
    card.bind_kind = 0;
    // Premature Burial 1160: the monster it revived dies with the equip
    // (reference f54de00 case 0x488 destroys the bound target).
    if (card.id == 1160 && host_side >= 0 && host_zone >= 0 &&
        players_[host_side].monster_zones[host_zone].has_value()) {
        destroy_monster(host_side, host_zone, false);
    }
    if (card.id == 310) {  // Black Pendant: 500 direct damage to the opponent
        players_[1 - side].life_points -= 500;
        check_life_points(1 - side);
    }
    if (card.id == 313 || card.id == 1042) {  // back on top of the owner's deck
        players_[side].deck.insert(players_[side].deck.begin(), card);
        return false;
    }
    if (card.id == 1548) {  // Ekibyo Drakmord: back to its owner's hand
        players_[side].hand.push_back(card);
        return false;
    }
    return true;
}

void Duel::sweep_circles() {
    bool bound[2][5] = {};
    for (int p = 0; p < 2; ++p) {
        for (auto &slot : players_[p].spell_trap_zones) {
            if (!slot.has_value() || slot->bound_zone < 0 || slot->face_down) continue;
            if (slot->bind_kind == 2) {
                // An equip spell leaves with the monster it was attached to.
                const auto &host = players_[slot->bound_side].monster_zones[slot->bound_zone];
                if (!host.has_value() || host->face_down || host->id == 1351) {  // Gearfried destroys its equips
                    CardInstance gone = *slot;
                    gone.bound_side = gone.bound_zone = -1;
                    gone.bind_kind = 0;
                    slot.reset();
                    const EquipRule *rule = find_equip(gone.id);
                    if (rule != nullptr && rule->leave == EquipLeave::DeckTop) {
                        players_[p].deck.insert(players_[p].deck.begin(), gone);  // front = top
                    } else if (rule != nullptr && rule->leave == EquipLeave::ToOwnerHand) {
                        players_[p].hand.push_back(gone);  // 0x56561c: to the controller's hand
                    } else {
                        players_[p].graveyard.push_back(gone);
                        if (rule != nullptr && rule->leave == EquipLeave::Burn500) {
                            players_[1 - p].life_points -= 500;
                            check_life_points(1 - p);
                        }
                    }
                }
                continue;
            }
            if (slot->id == 1244) {
                // Shadow Spell: bound while the target monster is face-up. It
                // leaves (and the lock/stat drop) when the target leaves the
                // field or flips face-down - the same fate as the original's
                // bound trap. Kept separate from the Spellbinding Circle path
                // because it locks via shadow_locked, not circle_locked.
                auto &target = players_[slot->bound_side].monster_zones[slot->bound_zone];
                if (target.has_value() && !target->face_down) continue;
                if (target.has_value()) target->shadow_locked = false;
                CardInstance gone = *slot;
                gone.bound_side = gone.bound_zone = -1;
                gone.bind_kind = 0;
                players_[p].graveyard.push_back(gone);
                slot.reset();
                continue;
            }
            const auto &target = players_[slot->bound_side].monster_zones[slot->bound_zone];
            if (target.has_value() && target->circle_locked) {
                bound[slot->bound_side][slot->bound_zone] = true;
            } else {
                CardInstance gone = *slot;
                gone.bound_side = gone.bound_zone = -1;
                gone.bind_kind = 0;
                players_[p].graveyard.push_back(gone);
                slot.reset();
            }
        }
    }
    for (int p = 0; p < 2; ++p) {
        for (int z = 0; z < 5; ++z) {
            auto &slot = players_[p].monster_zones[z];
            if (slot.has_value() && slot->circle_locked && !bound[p][z]) {
                slot->circle_locked = false;
            }
        }
    }
    // Snatch Steal (f55be00): a monster whose control equip is gone goes back to its owner.
    for (int p = 0; p < 2; ++p) {
        for (int z = 0; z < 5; ++z) {
            auto &slot = players_[p].monster_zones[z];
            if (!slot.has_value() || !slot->snatched) continue;
            bool held_by_equip = false;
            for (int s = 0; s < 2; ++s) {
                for (const auto &equip : players_[s].spell_trap_zones) {
                    if (equip.has_value() && !equip->face_down && equip->id == 1068 && equip->bound_side == p &&
                        equip->bound_zone == z) {
                        held_by_equip = true;
                    }
                }
            }
            if (held_by_equip) continue;
            CardInstance card = *slot;
            const int owner = card.original_owner >= 0 ? card.original_owner : 1 - p;
            card.snatched = false;
            card.original_owner = -1;
            slot.reset();
            int free_zone = -1;
            for (int h = 0; h < 5 && free_zone < 0; ++h) {
                if (zone_open(owner, h)) free_zone = h;
            }
            if (free_zone >= 0) {
                players_[owner].monster_zones[free_zone] = card;
                rebind_equips(p, z, owner, free_zone);
                log_control_change(p, owner, card.id);
            } else {
                players_[owner].graveyard.push_back(card);
            }
        }
    }
    // A held monster goes to its graveyard when its source leaves the field or turns face-down.
    for (auto it = held_.begin(); it != held_.end();) {
        const auto &source = players_[it->side].monster_zones[it->zone];
        if (source.has_value() && !source->face_down && source->id == it->source_id) {
            ++it;
            continue;
        }
        players_[it->owner].graveyard.push_back(it->card);
        it = held_.erase(it);
    }
    // Monsters that lock another one while they stay face-up.
    bool held[2][5] = {};
    for (int p = 0; p < 2; ++p) {
        for (auto &slot : players_[p].monster_zones) {
            if (!slot.has_value() || slot->lock_zone < 0) continue;
            const auto &target = players_[slot->lock_side].monster_zones[slot->lock_zone];
            if (!slot->face_down && target.has_value() && target->attack_locked) {
                held[slot->lock_side][slot->lock_zone] = true;
            } else {
                slot->lock_side = slot->lock_zone = -1;
            }
        }
    }
    for (int p = 0; p < 2; ++p) {
        for (int z = 0; z < 5; ++z) {
            auto &slot = players_[p].monster_zones[z];
            if (slot.has_value() && slot->attack_locked && !held[p][z]) slot->attack_locked = false;
        }
    }
    recompute_terrain();
}

void Duel::clear_field_marks(CardInstance &card) {
    card.flip_boosted = false;
    card.slayer_debuff = 0;
    card.zombyra_debuff = 0;
    card.first_strike_spent = false;
    card.sting_turns = 0;
    card.stun_turns = 0;
    card.position_lock_turns = 0;
    card.trophies = 0;
    card.doomed_after_battle = false;
    card.fed_this_turn = false;
    card.negation_spent = false;
    card.flipped_up = false;
    card.effect_used_this_turn = false;
    card.attack_locked = false;
    card.shadow_locked = false;
    card.race_override = 0;
    card.attribute_override = 0;
    card.lock_side = card.lock_zone = -1;
}

void Duel::apply_slayer_debuff(int side, int zone) {
    auto &slot = players_[side].monster_zones[zone];
    if (!slot.has_value()) return;
    ++slot->slayer_debuff;
    recompute_terrain();
}

void Duel::apply_zombyra_debuff(int side, int zone) {
    auto &slot = players_[side].monster_zones[zone];
    if (!slot.has_value() || slot->id != 1523) return; // Zombyra the Dark
    ++slot->zombyra_debuff;
    recompute_terrain();
}

const Duel::HeldMonster *Duel::held_of(int side, int zone) const {
    for (const HeldMonster &held : held_) {
        if (held.side == side && held.zone == zone) return &held;
    }
    return nullptr;
}

const CardInstance *Duel::held_monster(int side, int zone) const {
    const HeldMonster *held = held_of(side, zone);
    return held != nullptr ? &held->card : nullptr;
}

bool Duel::relinquished_guard(int side, int zone) {
    const auto &source = players_[side].monster_zones[zone];
    if (!source.has_value() || source->face_down || source->id != 730) return false;
    for (auto it = held_.begin(); it != held_.end(); ++it) {
        if (it->side != side || it->zone != zone || !it->relinquished_style) continue;
        players_[it->owner].graveyard.push_back(it->card);  // the equipped monster dies instead
        held_.erase(it);
        recompute_terrain();  // Relinquished is 0/0 again
        return true;
    }
    return false;
}

bool Duel::restrict_blocks(const CardInstance &card) const {
    int restricts = 0;
    for (const auto &side : players_) {
        for (const auto &slot : side.monster_zones) {
            if (slot.has_value() && !slot->face_down && slot->id == 1334) ++restricts;
        }
    }
    if (!card.face_down && card.id == 1334) --restricts;
    return restricts > 0;
}

// D11 (L101): EQUIP cards that stop their host from attacking. The original
// checks them inside FUN_00571810, right next to the Spellbinding Circle and
// Shadow Spell binds:
//   0x545620(side, zone, 0x58b) -> Mask of the Accursed 1419, any host
//   0x545730(side, zone, 0x60c) -> Ekibyo Drakmord 1548, any host
//   0x545730(side, zone, 0x417) -> Paralyzing Potion 1047, refused only when
//                                   the host race != 7 (Machine)
// All three are Equip Spells bound to the host with bind_kind == 2.
bool Duel::equip_attack_locked(int side, int zone) const {
    const auto &host = players_[side].monster_zones[zone];
    if (!host.has_value()) return false;
    for (int q = 0; q < 2; ++q) {
        for (const auto &row : players_[q].spell_trap_zones) {
            if (!row.has_value() || row->bind_kind != 2 || row->bound_side != side ||
                row->bound_zone != zone || row->face_down) {
                continue;
            }
            if (row->id == 1419 || row->id == 1548) return true;
            if (row->id == 1047 && effective_race(*host) != 7) return true;
        }
    }
    return false;
}

std::vector<std::uint16_t> Duel::rescue_candidates(int player) const {
    std::vector<std::uint16_t> out;
    std::vector<std::uint16_t> grave;
    for (const auto &card : players_[player].graveyard) grave.push_back(card.id);
    for (const std::uint16_t id : battle_dead_[player]) {
        const auto it = std::find(grave.begin(), grave.end(), id);
        if (it == grave.end()) continue;
        grave.erase(it);
        out.push_back(id);
    }
    return out;
}

void Duel::apply_monster_lock(int owner, int side, int zone) {
    if (!players_[side].monster_zones[zone].has_value() || effects_ == nullptr) return;
    for (auto &source : players_[owner].monster_zones) {
        if (!source.has_value() || source->lock_zone >= 0) continue;
        const CardEffect *effect = effects_->find(source->id);
        if (effect == nullptr || effect->ops.empty() ||
            effect->ops.front().kind != OpKind::LockOpponentMonster) {
            continue;
        }
        source->lock_side = side;
        source->lock_zone = zone;
        players_[side].monster_zones[zone]->attack_locked = true;
        return;
    }
}

void Duel::recompute_equips() {
    for (auto &side : players_) {
        for (auto &slot : side.monster_zones) {
            if (!slot.has_value()) continue;
            // Dragonic Attack 1550 rewrites the race in place; the original
            // restores the printed race before every recompute, so the
            // override starts from 0 and is re-derived below. Scroll of
            // Bewitchment 1448 does the same to the attribute (0x546db6).
            slot->race_override = 0;
            slot->attribute_override = 0;
            if (slot->equip_atk != 0) {
                slot->props.atk_stored = static_cast<std::uint16_t>(std::max(
                    0, static_cast<int>(slot->props.atk_stored) - slot->equip_atk / 10));
                slot->equip_atk = 0;
            }
            if (slot->equip_def != 0) {
                slot->props.def_stored = static_cast<std::uint16_t>(std::max(
                    0, static_cast<int>(slot->props.def_stored) - slot->equip_def / 10));
                slot->equip_def = 0;
            }
        }
    }
    // Relinquished / Thousand-Eyes Restrict take the ATK/DEF of the monster they hold (0 when
    // it is face-down); their own printed 0/0 plus that bonus is exactly the copy.
    for (const HeldMonster &held : held_) {
        // D11 (L81): card 1242 uses held_ only as storage; its stat copy is
        // UNDECODED, so it must NOT give its host any ATK/DEF (Relinquished
        // and Thousand-Eyes Restrict still do, relinquished_style = true).
        if (!held.relinquished_style) continue;
        auto &source = players_[held.side].monster_zones[held.zone];
        if (!source.has_value() || source->face_down) continue;
        const int atk = held.card.face_down ? 0 : held.card.props.atk();
        const int def = held.card.face_down ? 0 : held.card.props.def();
        source->props.atk_stored = static_cast<std::uint16_t>(source->props.atk_stored + atk / 10);
        source->props.def_stored = static_cast<std::uint16_t>(source->props.def_stored + def / 10);
        source->equip_atk += atk;
        source->equip_def += def;
    }
    // Slate Warrior (+500 once flipped), Karate Man (ATK doubled once its effect was used) and
    // the -500 a monster keeps for destroying a Slate Warrior family card.
    for (auto &side : players_) {
        for (auto &slot : side.monster_zones) {
            if (!slot.has_value() || slot->face_down) continue;
            int atk = 0;
            int def = 0;
            if (slot->id == 1254 && slot->flip_boosted) atk = def = 500;
            if (slot->id == 1112 && slot->effect_used_this_turn) {
                atk += static_cast<int>(slot->props.atk_stored) * 10 - slot->temp_atk - slot->terrain_atk;
            }
            atk -= 500 * slot->slayer_debuff;
            def -= 500 * slot->slayer_debuff;
            atk -= 200 * slot->zombyra_debuff;
            atk += 200 * slot->trophies;  // Sword Hunter
            if (slot->id == 761) {        // Insect Queen: +200 per face-up Insect
                for (const auto &row : players_) {
                    for (const auto &other : row.monster_zones) {
                        if (other.has_value() && !other->face_down && effective_race(*other) == 10) atk += 200;
                    }
                }
            }
            if (atk == 0 && def == 0) continue;
            const int atk_before = static_cast<int>(slot->props.atk_stored);
            const int def_before = static_cast<int>(slot->props.def_stored);
            const int atk_after = std::max(0, atk_before + atk / 10);
            const int def_after = std::max(0, def_before + def / 10);
            slot->props.atk_stored = static_cast<std::uint16_t>(atk_after);
            slot->props.def_stored = static_cast<std::uint16_t>(def_after);
            slot->equip_atk += (atk_after - atk_before) * 10;
            slot->equip_def += (def_after - def_before) * 10;
        }
    }
    // The equips bound to a monster. A fixed rule adds its measured points; the
    // dynamic ones (their own branch in FUN_00546bd3) are counted from the live
    // field with the side of the PLAYER OWNING THE EQUIP CARD: the original
    // passes the side read out of the equip's own zone to FUN_005431f0 /
    // FUN_00543480, so an equip laid on a rival's monster still counts YOUR
    // monsters and YOUR zones. Megamorph cannot share this pass - it REPLACES
    // the ATK instead of adding to it - so it runs after every fixed equip.
    std::vector<std::array<int, 3>> megamorphs;  // equip side, host side, host zone
    std::vector<std::array<int, 3>> forced_stats;  // Cocoon of Evolution hosts
    // D11 (L53): Maha Vailo 492 gains +500 ATK per Equip Card attached,
    // counting the equip itself. FUN_00546470 case 0x1ec: ATK += equipCount*500
    // (x86 0x547258 IMUL EAX,EAX,0x1f4); the Kaiba tutorial confirms
    // 1550 + Axe 1000 + own 500 = 3050. Count accepted equips per host below.
    int equip_count[2][5] = {};
    for (int equip_side = 0; equip_side < 2; ++equip_side) {
        for (const auto &slot : players_[equip_side].spell_trap_zones) {
            if (!slot.has_value() || slot->bind_kind != 2 || slot->bound_zone < 0) continue;
            const EquipRule *rule = find_equip(slot->id);
            auto &host = players_[slot->bound_side].monster_zones[slot->bound_zone];
            if (rule == nullptr || !host.has_value() || host->face_down) continue;
            if (!equip_accepts(*rule, host->id, effective_props(*host))) continue;
            if (rule->bonus == EquipBonus::Megamorph) {
                megamorphs.push_back({equip_side, slot->bound_side, slot->bound_zone});
                continue;
            }
            if (rule->bonus == EquipBonus::ForcedStats) {
                // Cocoon of Evolution 71: FORCES host stats to 0 ATK / 2000 DEF
                // (FUN_00546eb4 sets [esi+4]=0 and [esi+8]=0x7d0 on the host).
                // Applied after all other equips like Megamorph (it REPLACES).
                forced_stats.push_back({equip_side, slot->bound_side, slot->bound_zone});
                continue;
            }
            ++equip_count[slot->bound_side][slot->bound_zone];
            // D11 (L100) Dragonic Attack 1550 (FUN_00546e57): while bound to a
            // face-up Warrior host the host is TREATED AS Dragon. The original
            // writes the race into the host record; here it is an override that
            // every effective_race()/effective_props() reader picks up.
            if (slot->id == 1550 && host->props.type_code == 15) {
                host->race_override = 1;
            }
            int atk = rule->atk;
            int def = rule->def;
            if (rule->bonus == EquipBonus::PerFaceUpMonster) {
                // United We Stand: FUN_005431f0(side, face_up = 1, ...) x800.
                int face_up = 0;
                for (const auto &other : players_[equip_side].monster_zones) {
                    if (other.has_value() && !other->face_down) ++face_up;
                }
                atk = def = 800 * face_up;
            } else if (rule->bonus == EquipBonus::PerSpellTrapZone) {
                // Mage Power: FUN_00543480(side, 0, 0, 1) counts zones 5..10,
                // the five Spell/Trap Zones plus the Field Zone (the equip
                // itself sits in one of them, so it counts too).
                int zones = players_[equip_side].field_zone.has_value() ? 1 : 0;
                for (const auto &other : players_[equip_side].spell_trap_zones) {
                    if (other.has_value()) ++zones;
                }
                atk = def = 500 * zones;
            } else if (rule->bonus == EquipBonus::PerStandbyPhase) {
                atk = def = 500 * static_cast<int>(slot->standby_count);
            } else if (rule->bonus == EquipBonus::AttributeRewrite) {
                // D11 (L106) Scroll of Bewitchment 1448 (stat case 0x546db6):
                // the host's attribute bits are REWRITTEN to the chosen
                // attribute ((zone_state >> 11) & 7) every stat pass — an
                // idempotent set with no ATK/DEF change. The chosen attribute
                // lives in the equip slot (attribute_choice); the rewrite
                // stays inactive until the activation chooser is ported.
                if (slot->attribute_choice != 0) {
                    host->attribute_override = slot->attribute_choice;
                }
            } else if (rule->bonus == EquipBonus::ChosenStat) {
                // 7 Completed 962 (stat case 0x546c7e): ONLY a Machine host
                // (race 7) gains points; the activation's stored choice picks
                // ATK (1, 0x2bc) or DEF (2). Any other choice value or host
                // race adds nothing, idempotently.
                if (slot->stat_choice == 1 && effective_race(*host) == 7) {
                    atk = 700;
                } else if (slot->stat_choice == 2 && effective_race(*host) == 7) {
                    def = 700;
                }
            }
            const int atk_before = static_cast<int>(host->props.atk_stored);
            const int def_before = static_cast<int>(host->props.def_stored);
            const int atk_after = std::max(0, atk_before + atk / 10);
            const int def_after = std::max(0, def_before + def / 10);
            host->props.atk_stored = static_cast<std::uint16_t>(atk_after);
            host->props.def_stored = static_cast<std::uint16_t>(def_after);
            host->equip_atk += (atk_after - atk_before) * 10;
            host->equip_def += (def_after - def_before) * 10;
        }
    }
    // D11 (L96) Shadow Spell 1244: the bound monster is 700 weaker while the
    // trap stays face-up (the original's stat branch 0x546a83, sub 0x2bc).
    // Idempotent like the equips: the delta is tracked in equip_atk/def so the
    // next recompute undoes it first.
    for (int spell_side = 0; spell_side < 2; ++spell_side) {
        for (const auto &slot : players_[spell_side].spell_trap_zones) {
            if (!slot.has_value() || slot->id != 1244 || slot->bind_kind != 1 ||
                slot->face_down || slot->bound_zone < 0) continue;
            auto &host = players_[slot->bound_side].monster_zones[slot->bound_zone];
            if (!host.has_value() || host->face_down) continue;
            const int atk_before = static_cast<int>(host->props.atk_stored);
            const int def_before = static_cast<int>(host->props.def_stored);
            const int atk_after = std::max(0, atk_before - 70);  // 700 = 70 tenths
            const int def_after = std::max(0, def_before - 70);
            host->props.atk_stored = static_cast<std::uint16_t>(atk_after);
            host->props.def_stored = static_cast<std::uint16_t>(def_after);
            host->equip_atk += (atk_after - atk_before) * 10;
            host->equip_def += (def_after - def_before) * 10;
        }
    }
    // Maha Vailo's own +500-per-equip, applied to the host after all its equips
    // have been added (FUN_00546470 case 0x1ec). ATK only, never DEF.
    for (int side = 0; side < 2; ++side) {
        for (int z = 0; z < 5; ++z) {
            auto &host = players_[side].monster_zones[z];
            if (!host.has_value() || host->face_down || host->id != 492) continue;
            const int extra_tenths = 50 * equip_count[side][z];  // 500 points = 50 tenths
            host->props.atk_stored = static_cast<std::uint16_t>(
                std::max(0, static_cast<int>(host->props.atk_stored) + extra_tenths));
            host->equip_atk += extra_tenths * 10;
        }
    }
    // Megamorph (FUN_00546bf1): the ATK is REPLACED, never increased - double
    // the printed ATK while the equip's owner trails the rival, half of it
    // while ahead, untouched at equal LP. The printed ATK is FUN_00445810
    // (the card's own points, no modifier), so every tracked bonus is taken
    // off the live value first; the result is stored as this equip's delta so
    // the next recompute undoes it like any other equip.
    for (const auto &m : megamorphs) {
        const int equip_side = m[0];
        auto &host = players_[m[1]].monster_zones[m[2]];
        if (!host.has_value() || host->face_down) continue;
        const int own = players_[equip_side].life_points;
        const int rival = players_[1 - equip_side].life_points;
        if (own == rival) continue;  // FUN_00546c4d: equal LP adds nothing
        const int current = static_cast<int>(host->props.atk_stored) * 10;
        const int printed = current - host->equip_atk - host->terrain_atk - host->temp_atk;
        const int target = own < rival ? printed * 2 : (printed + 1) / 2;  // FUN_0053fbd0
        if (target == current) continue;
        const int atk_before = static_cast<int>(host->props.atk_stored);
        const int atk_after = std::max(0, atk_before + (target - current) / 10);
        host->props.atk_stored = static_cast<std::uint16_t>(atk_after);
        host->equip_atk += (atk_after - atk_before) * 10;
    }
    // Cocoon of Evolution 71 (FUN_00546eb4): FORCES the host's stats to
    // 0 ATK / 2000 DEF instead of adding. Applied after Megamorph because
    // it REPLACES the stats entirely.
    for (const auto &fs : forced_stats) {
        auto &host = players_[fs[1]].monster_zones[fs[2]];
        if (!host.has_value() || host->face_down) continue;
        const int atk_before = static_cast<int>(host->props.atk_stored);
        const int def_before = static_cast<int>(host->props.def_stored);
        host->props.atk_stored = 0;       // FUN_00546eb4: [esi+4] = 0
        host->props.def_stored = 200;     // FUN_00546eb4: [esi+8] = 0x7d0 (2000) / 10
        host->equip_atk += (0 - atk_before) * 10;
        host->equip_def += (200 - def_before) * 10;
    }
    // Aqua Chorus: monsters that share a name with another face-up monster on
    // the field (either side) get +500 ATK and DEF.
    if (continuous_active(Continuous::AquaChorus)) {
        for (auto &side : players_) {
            for (auto &slot : side.monster_zones) {
                if (!slot.has_value() || slot->face_down) continue;
                int same = 0;
                for (const auto &other_side : players_) {
                    for (const auto &other : other_side.monster_zones) {
                        if (other.has_value() && !other->face_down && other->id == slot->id) ++same;
                    }
                }
                if (same < 2) continue;
                slot->props.atk_stored = static_cast<std::uint16_t>(slot->props.atk_stored + 50);
                slot->props.def_stored = static_cast<std::uint16_t>(slot->props.def_stored + 50);
                slot->equip_atk += 500;
                slot->equip_def += 500;
            }
        }
    }
    // DNA Surgery 1145: every face-up monster is treated as the chosen Type (last card on the field wins).
    for (const auto &holder : players_) {
        for (const auto &card : holder.spell_trap_zones) {
            if (!card.has_value() || card->face_down || continuous_kind(card->id) != Continuous::DnaSurgery ||
                card->chosen_race == 0) {
                continue;
            }
            for (auto &side : players_) {
                for (auto &slot : side.monster_zones) {
                    if (slot.has_value() && !slot->face_down) slot->race_override = card->chosen_race;
                }
            }
        }
    }
}

void Duel::rebind_equips(int from_side, int from_zone, int to_side, int to_zone) {
    for (auto &side : players_) {
        for (auto &slot : side.spell_trap_zones) {
            if (slot.has_value() && slot->bind_kind == 2 && slot->bound_side == from_side &&
                slot->bound_zone == from_zone) {
                slot->bound_side = to_side;
                slot->bound_zone = to_zone;
            }
        }
    }
}

std::uint16_t Duel::active_field_id() const {
    // The active field card: the last one played if it is still on the board,
    // otherwise whichever side still holds one.
    if (active_field_player_ >= 0 && players_[active_field_player_].field_zone.has_value()) {
        return players_[active_field_player_].field_zone->id;
    }
    for (int p = 0; p < 2; ++p) {
        if (players_[p].field_zone.has_value()) return players_[p].field_zone->id;
    }
    return 0;
}

void Duel::sweep_face_up_board(int race, bool require_equip) {
    // D11 (L91): 0x557f60 (both sides, zones 0..4) + filter 0x550660.
    const std::uint16_t active_field = active_field_id();
    bool lord_of_d = false;
    for (int p = 0; p < 2 && !lord_of_d; ++p) {
        for (const auto &slot : players_[p].monster_zones) {
            // 0x543010 counts FACE-UP copies of the id it is given.
            if (slot.has_value() && !slot->face_down && slot->id == 740) {
                lord_of_d = true;
                break;
            }
        }
    }
    for (int p = 0; p < 2; ++p) {
        for (int z = 0; z < 5; ++z) {
            const auto &slot = players_[p].monster_zones[z];
            if (!slot.has_value() || slot->face_down) continue;
            // 0x54f910: a face-up Dragon is not a legal target while a
            // face-up Lord of D. (740) is on the field.
            if (effective_race(*slot) == 1 && lord_of_d) continue;
            // 0x54f9f0: The Legendary Fisherman 1326 / Deepsea Warrior 1329
            // are unaffected by Spell cards while Umi (333) is the active
            // field card. Every member of this family is a Normal Spell.
            if (active_field == 333 && (slot->id == 1326 || slot->id == 1329)) continue;
            if (!require_equip && effective_race(*slot) != race) continue;
            if (require_equip) {
                bool equipped = false;
                for (int q = 0; q < 2 && !equipped; ++q) {
                    for (const auto &row : players_[q].spell_trap_zones) {
                        if (row.has_value() && row->bind_kind == 2 &&
                            row->bound_side == p && row->bound_zone == z) {
                            equipped = true;
                            break;
                        }
                    }
                }
                if (!equipped) continue;
            }
            destroy_monster(p, z);
        }
    }
}

void Duel::recompute_terrain() {
    const std::uint16_t active = active_field_id();

    for (auto &side : players_) {
        for (auto &slot : side.monster_zones) {
            if (!slot.has_value()) continue;
            // Undo the previous change (cards that carry none are untouched).
            if (slot->terrain_atk != 0) {
                slot->props.atk_stored = static_cast<std::uint16_t>(std::max(
                    0, static_cast<int>(slot->props.atk_stored) - slot->terrain_atk / 10));
                slot->terrain_atk = 0;
            }
            if (slot->terrain_def != 0) {
                slot->props.def_stored = static_cast<std::uint16_t>(std::max(
                    0, static_cast<int>(slot->props.def_stored) - slot->terrain_def / 10));
                slot->terrain_def = 0;
            }
            // Only face-up monsters feel the terrain (the original returns
            // before the terrain step for a face-down card).
            if (active == 0 || slot->face_down) continue;
            const TerrainEffect effect = terrain_effect(
                active, effective_race(*slot), effective_attribute(*slot),
                slot->position == Position::Defense);
            if (effect.atk == 0 && effect.def == 0) continue;
            const int atk_before = static_cast<int>(slot->props.atk_stored);
            const int def_before = static_cast<int>(slot->props.def_stored);
            const int atk_after = std::max(0, atk_before + effect.atk / 10);
            const int def_after = std::max(0, def_before + effect.def / 10);
            slot->props.atk_stored = static_cast<std::uint16_t>(atk_after);
            slot->props.def_stored = static_cast<std::uint16_t>(def_after);
            slot->terrain_atk = (atk_after - atk_before) * 10;
            slot->terrain_def = (def_after - def_before) * 10;
        }
    }
    recompute_equips();
}

bool Duel::continuous_active(Continuous kind) const {
    for (const auto &side : players_) {
        for (const auto &slot : side.spell_trap_zones) {
            if (slot.has_value() && !slot->face_down && continuous_kind(slot->id) == kind) return true;
        }
    }
    return false;
}

bool Duel::continuous_active_for(Continuous kind, int player) const {
    for (const auto &slot : players_[player].spell_trap_zones) {
        if (slot.has_value() && !slot->face_down && continuous_kind(slot->id) == kind) return true;
    }
    return false;
}

bool Duel::zone_blocked(int side, int zone) const {
    return (blocked_zone_mask() & (1u << (side * 5 + zone))) != 0;
}

std::uint16_t Duel::blocked_zone_mask() const {
    std::uint16_t mask = 0;
    for (const auto &side : players_) {
        for (const auto &slot : side.spell_trap_zones) {
            if (slot.has_value() && !slot->face_down && continuous_kind(slot->id) == Continuous::GroundCollapse) {
                mask |= slot->blocked_zones;
            }
        }
    }
    return mask;
}

bool Duel::zone_open(int side, int zone) const {
    return !players_[side].monster_zones[zone].has_value() && !zone_blocked(side, zone);
}

bool Duel::pay_hand_play_cost(int player) {
    if (!continuous_active(Continuous::ChainEnergy)) return true;
    if (players_[player].life_points <= 500) return false;  // cannot pay
    players_[player].life_points -= 500;
    life_points_changed();  // Megamorph: Chain Energy may cross the rival's LP
    return true;
}

bool Duel::attack_blocked_by_continuous(int player, const CardInstance &attacker) const {
    if (continuous_active(Continuous::GravityBind) && attacker.props.level >= 4) return true;
    if (continuous_active(Continuous::MessengerOfPeace) && attacker.props.atk() >= 1500) return true;
    if (continuous_active_for(Continuous::InsectBarrier, 1 - player) && effective_race(attacker) == 10) {
        return true;
    }
    if (continuous_active(Continuous::VengefulBogSpirit) &&
        (attacker.summoned_this_turn || attacker.flip_summoned_this_turn)) {
        return true;
    }
    if (continuous_active(Continuous::DarkDoor) && attacks_this_turn_[player] >= 1) return true;
    if (continuous_active(Continuous::Toll) && players_[player].life_points <= 500) return true;
    // The Regulation of Tribe: monsters of the named Type cannot attack, whoever controls them.
    for (const auto &holder : players_) {
        for (const auto &card : holder.spell_trap_zones) {
            if (card.has_value() && !card->face_down && continuous_kind(card->id) == Continuous::RegulationOfTribe &&
                card->chosen_race != 0 && effective_race(attacker) == card->chosen_race) {
                return true;
            }
        }
    }
    return false;
}

void Duel::standby_effects(int player) {
    // Fairy Box: 500 LP every own Standby Phase, destroyed when they cannot be paid.
    for (auto &slot : players_[player].spell_trap_zones) {
        if (!slot.has_value() || slot->face_down || continuous_kind(slot->id) != Continuous::FairyBox) continue;
        if (players_[player].life_points > 500) {
            players_[player].life_points -= 500;
        } else {
            players_[player].graveyard.push_back(*slot);
            slot.reset();
        }
    }
    // Mirror Wall: 2000 LP every own Standby Phase, destroyed when they cannot be paid.
    for (auto &slot : players_[player].spell_trap_zones) {
        if (!slot.has_value() || slot->face_down || continuous_kind(slot->id) != Continuous::MirrorWall) continue;
        if (players_[player].life_points > 2000) {
            players_[player].life_points -= 2000;
        } else {
            players_[player].graveyard.push_back(*slot);
            slot.reset();
        }
    }
    // The Regulation of Tribe: every own Standby Phase one own monster must be offered as a Tribute
    // (shortcut: the weakest one goes, no prompt) or the card is destroyed.
    for (int s = 0; s < 5; ++s) {
        auto &slot = players_[player].spell_trap_zones[s];
        if (!slot.has_value() || slot->face_down || continuous_kind(slot->id) != Continuous::RegulationOfTribe) continue;
        int weakest = -1;
        for (int z = 0; z < 5; ++z) {
            const auto &m = players_[player].monster_zones[z];
            if (m.has_value() && (weakest < 0 || m->props.atk() < players_[player].monster_zones[weakest]->props.atk())) {
                weakest = z;
            }
        }
        if (weakest >= 0) {
            destroy_monster(player, weakest, false);
        } else {
            players_[player].graveyard.push_back(*slot);
            slot.reset();
        }
    }
    for (const auto &slot : players_[player].monster_zones) {  // Mushroom Man #2
        if (slot.has_value() && !slot->face_down && slot->id == 552) players_[player].life_points -= 300;
    }
    // f5770d0 (0x5770d0): the gains and losses the reference pays at every Standby Phase.
    PlayerState &turn_player = players_[player];
    for (const auto &slot : turn_player.monster_zones) {
        if (!slot.has_value() || slot->face_down) continue;
        const bool attack = slot->position == Position::Attack;
        if ((slot->id == 1437 && attack) || (slot->id == 1438 && !attack)) turn_player.life_points += 1000;  // Spirit of the Breeze / Dancing Fairy
        else if (slot->id == 1441) turn_player.life_points += 800;                                          // Cure Mermaid
    }
    for (const CardInstance &card : turn_player.graveyard) {
        if (card.id == 1446) turn_player.life_points += 200;                                                // Marie the Fallen One
    }
    for (auto it = turn_player.graveyard.begin(); it != turn_player.graveyard.end(); ++it) {
        if (it->id == 474) {  // Sinister Serpent: one copy returns to the hand each own Standby Phase
            turn_player.hand.push_back(*it);
            turn_player.graveyard.erase(it);
            break;
        }
    }
    for (const auto &slot : turn_player.spell_trap_zones) {
        if (slot.has_value() && !slot->face_down && slot->id == 1311) turn_player.life_points -= 500;       // Burning Land, own row
    }
    for (const auto &slot : players_[1 - player].spell_trap_zones) {  // cards in the rival's row
        if (!slot.has_value() || slot->face_down) continue;
        if (slot->id == 1068) turn_player.life_points += 1000;                                              // Snatch Steal
        else if (slot->id == 1093) {                                                                        // The Eye of Truth
            for (const CardInstance &card : turn_player.hand) {
                if (card.props.is_spell()) { turn_player.life_points += 1000; break; }
            }
        } else if (slot->id == 1302 || slot->id == 1311) turn_player.life_points -= 500;                    // Minor Goblin Official / Burning Land
    }
    check_life_points(player);
    // Blast Sphere and Kiseitai ride a monster of the player whose Standby this is.
    for (int s = 0; s < 2; ++s) {
        for (int z = 0; z < 5; ++z) {
            const auto &slot = players_[s].spell_trap_zones[z];
            if (!slot.has_value() || slot->bind_kind != 2 || slot->bound_side != player ||
                slot->bound_zone < 0 || (slot->id != 735 && slot->id != 1170)) {
                continue;
            }
            const int host_zone = slot->bound_zone;
            const auto &host = players_[player].monster_zones[host_zone];
            if (!host.has_value()) continue;
            const int atk = host->props.atk();
            if (slot->id == 1170) {
                players_[s].life_points += atk / 2;
                continue;
            }
            destroy_monster(player, host_zone, false);  // sweeps the sphere too
            players_[player].life_points -= atk;
            check_life_points(player);
        }
    }
    // Messenger of Peace: 100 LP every own Standby Phase, destroyed otherwise.
    for (auto &slot : players_[player].spell_trap_zones) {
        if (!slot.has_value() || slot->face_down ||
            continuous_kind(slot->id) != Continuous::MessengerOfPeace) {
            continue;
        }
        if (players_[player].life_points > 100) {
            players_[player].life_points -= 100;
        } else {
            players_[player].graveyard.push_back(*slot);
            slot.reset();
        }
    }
    // Mask of the Accursed 1419: the per-monster standby walk (0x577236)
    // counts the face-up 1419 equips bound to EACH of the standby player's
    // face-up monsters — the equip may sit in the RIVAL's row (any-host
    // filter 0x54fe6c) — and the HOST'S CONTROLLER loses count*500 through
    // 0x54ef90. There is no LP gate: the loss applies raw.
    int accursed_burn = 0;
    for (int z = 0; z < 5; ++z) {
        const auto &host = players_[player].monster_zones[z];
        if (!host.has_value() || host->face_down) continue;
        int count = 0;
        for (int s = 0; s < 2; ++s) {
            for (const auto &slot : players_[s].spell_trap_zones) {
                if (!slot.has_value() || slot->face_down || slot->id != 1419 ||
                    slot->bind_kind != 2 || slot->bound_side != player ||
                    slot->bound_zone != z) {
                    continue;
                }
                ++count;
            }
        }
        accursed_burn += 500 * count;
    }
    if (accursed_burn > 0) {
        players_[player].life_points -= accursed_burn;
        check_life_points(player);
    }
    // Stim-Pack 1060 / Metalmorph 657: +1 to the per-Standby counter of every
    // PerStandbyPhase equip OWNED by the player whose Standby Phase this is
    // (aux2 0x565580 default path; the counter lives at card+0xa119e2).
    // Ekibyo Drakmord 1548 counts its own Standby Phases the same way (the
    // per-zone walk 0x576810 reads the equip's turn-counter bits).
    for (int s = 0; s < 2; ++s) {
        if (s != player) continue;  // only the owner's Standby Phase counts
        for (auto &slot : players_[s].spell_trap_zones) {
            if (!slot.has_value()) continue;
            const EquipRule *rule = find_equip(slot->id);
            if (rule != nullptr && rule->bonus == EquipBonus::PerStandbyPhase) {
                ++slot->standby_count;
            }
            if (slot->id == 1548) {
                ++slot->standby_count;
            }
        }
    }
    // Ekibyo Drakmord 1548: on the 2nd own Standby Phase after activation the
    // HOST is destroyed (per-zone walk 0x5768f0: 0x54e420) and the equip
    // returns to its owner's hand (leave case 0x56561c). Approximation: the
    // original keeps the counter in the zone record's status bits (2..5),
    // rebuilt wholesale by its record sync; here it is the slot's
    // standby_count, incremented on the owner's Standby only.
    for (auto &slot : players_[player].spell_trap_zones) {
        if (!slot.has_value() || slot->face_down || slot->id != 1548 ||
            slot->bind_kind != 2 || slot->bound_zone < 0) {
            continue;
        }
        auto &host = players_[slot->bound_side].monster_zones[slot->bound_zone];
        if (!host.has_value() || host->face_down) continue;
        if (slot->standby_count < 2) continue;
        // destroy_monster termina en sweep_circles(), que aplica el leave de
        // 1548 (ToOwnerHand: la carta vuelve a la mano del dueño) y RESETEA el
        // slot: no se puede volver a tocar `slot` después (bug previo: deref
        // de optional vacío -> assert en Debug).
        destroy_monster(slot->bound_side, slot->bound_zone, false);
    }
    recompute_equips();
    life_points_changed();  // Megamorph: the standby costs may cross the rival's LP
}

void Duel::thorn_discard(int player, int count) {
    if (count <= 0 || !continuous_active_for(Continuous::MagicThorn, 1 - player)) return;
    players_[player].life_points -= 500 * count;
    check_life_points(player);
}

ActionError Duel::activate_monster_effect(int zone, int choice) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) return ActionError::WrongPhase;
    if (zone < 0 || zone >= 5) return ActionError::InvalidTarget;
    const auto &source = players_[current_].monster_zones[zone];
    const CardEffect *effect = source.has_value() && effects_ != nullptr
                                   ? effects_->find(source->id)
                                   : nullptr;
    if (effect == nullptr || effect->timing != EffectTiming::OnFieldIgnition || source->face_down) {
        return ActionError::NoEffect;
    }
    if (!requirement_met(current_, effect->requirement)) return ActionError::NoEffect;
    int count = 0;
    for (const Operation &op : effect->ops) {
        if (op.kind == OpKind::OfferOwnMonsters) count = op.param;
    }
    const bool rescue = !effect->ops.empty() && effect->ops.front().kind == OpKind::RescueBattleDead;
    const bool equip_rival = !effect->ops.empty() && effect->ops.front().kind == OpKind::EquipRivalMonster;
    const bool coin = !effect->ops.empty() && effect->ops.front().kind == OpKind::CoinEffect;
    if (coin) {
        if (source->effect_used_this_turn) return ActionError::NoEffect;  // once per turn
        if (choice < 0 || choice > 2) return ActionError::InvalidTarget;  // 0 auto, 1 Heads, 2 Tails
    }
    if (!effect->ops.empty() && effect->ops.front().kind == OpKind::DoubleOwnAtk &&
        source->effect_used_this_turn) {
        return ActionError::NoEffect;  // once per turn (flag 0x1000, precondition 0x552610)
    }
    if (equip_rival) {
        // Once per turn, and only while nothing is equipped (precondition 0x5529b0).
        if (source->effect_used_this_turn || held_of(current_, zone) != nullptr) {
            return ActionError::NoEffect;
        }
        if (choice != 0) {
            const int target = choice - 1;
            if (target < 0 || target >= 5 ||
                !players_[1 - current_].monster_zones[target].has_value()) {
                return ActionError::InvalidTarget;
            }
        }
    }
    if (rescue && choice != 0 &&
        static_cast<std::size_t>(choice) > rescue_candidates(current_).size()) {
        return ActionError::InvalidTarget;
    }
    if (choice != 0 && !rescue && !equip_rival && !coin) {
        const std::uint32_t mask = static_cast<std::uint32_t>(choice - 1);
        int present = 0;
        int bits = 0;
        for (int z = 0; z < 5; ++z) {
            if ((mask & (1u << z)) == 0) continue;
            ++bits;
            if (players_[current_].monster_zones[z].has_value()) ++present;
        }
        if ((mask & ~0x1Fu) != 0 || present != count || bits != count) {
            return ActionError::InvalidTarget;
        }
    }
    log_activation(current_, source->id, ActivationKind::Self, -1);
    effect_choice_ = choice;
    effect_zone_ = zone;
    resolve_effect(current_, *effect);
    effect_zone_ = -1;
    effect_choice_ = 0;
    choice_player_ = -1;
    open_next_self_trigger();
    return ActionError::None;
}

std::vector<std::pair<int, int>> Duel::monster_activatable(int player) const {
    std::vector<std::pair<int, int>> out;
    if (over_ || window_.open || player != current_ || effects_ == nullptr) return out;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) return out;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = players_[player].monster_zones[z];
        if (!slot.has_value() || slot->face_down) continue;
        const CardEffect *effect = effects_->find(slot->id);
        if (effect == nullptr || effect->timing != EffectTiming::OnFieldIgnition) continue;
        if (!requirement_met(player, effect->requirement)) continue;
        if (!effect->ops.empty() && effect->ops.front().kind == OpKind::EquipRivalMonster &&
            (slot->effect_used_this_turn || held_of(player, z) != nullptr)) {
            continue;
        }
        if (!effect->ops.empty() && effect->ops.front().kind == OpKind::DoubleOwnAtk &&
            slot->effect_used_this_turn) {
            continue;
        }
        if (!effect->ops.empty() && effect->ops.front().kind == OpKind::CoinEffect &&
            slot->effect_used_this_turn) {
            continue;
        }
        int count = 0;
        for (const Operation &op : effect->ops) {
            if (op.kind == OpKind::OfferOwnMonsters) count = op.param;
        }
        out.emplace_back(z, count);
    }
    return out;
}

// D11 (L98): Jinzo 751 or Royal Decree 1033 face-up on either side negates
// all Trap Card activations (0x56a950 predicate, bit 0x40 in 0xa133ec).
// Both share ONE bit, so the original treats them identically.
bool Duel::traps_negated() const {
    constexpr std::uint16_t kJinzo = 751;
    constexpr std::uint16_t kRoyalDecree = 1033;
    for (int side = 0; side < 2; ++side) {
        const auto &p = players_[side];
        for (const auto &slot : p.spell_trap_zones) {
            if (slot.has_value() && !slot->face_down &&
                (slot->id == kJinzo || slot->id == kRoyalDecree)) {
                return true;
            }
        }
    }
    return false;
}

// D11 (L98): Imperial Order 1154 face-up on either side negates all Spell
// Card activations (0x56a9b0 predicate, bit 0x20 in 0xa133ec).
bool Duel::spells_negated() const {
    constexpr std::uint16_t kImperialOrder = 1154;
    for (int side = 0; side < 2; ++side) {
        const auto &p = players_[side];
        for (const auto &slot : p.spell_trap_zones) {
            if (slot.has_value() && !slot->face_down && slot->id == kImperialOrder) {
                return true;
            }
        }
    }
    return false;
}

ActionError Duel::activate_continuous_trap(int zone, int choice) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) return ActionError::WrongPhase;
    if (zone < 0 || zone >= 5) return ActionError::InvalidTarget;
    if (traps_negated()) return ActionError::NoEffect; // D11 (L98): Jinzo/Decree
    auto &slot = players_[current_].spell_trap_zones[zone];
    const bool gamble = slot.has_value() && slot->id == 1303;
    const bool ceasefire = slot.has_value() && slot->id == 1150;
    // A set normal trap with a Main-Phase timing (Jar of Greed): it resolves
    // once and leaves the field, unlike the continuous traps below.
    const CardEffect *main_trap = nullptr;
    if (slot.has_value() && effects_ != nullptr) {
        const CardEffect *effect = effects_->find(slot->id);
        if (effect != nullptr && effect->timing == EffectTiming::OnMainPhaseTrap &&
            requirement_met(current_, effect->requirement)) {
            main_trap = effect;
        }
    }
    if (!slot.has_value() || !slot->face_down ||
        (!is_continuous_trap(slot->id) && !gamble && !ceasefire &&
         main_trap == nullptr)) {
        return ActionError::NoEffect;
    }
    if (slot->set_this_turn) return ActionError::TrapJustSet;
    // S23.1 (L188): the NON-activator may counter this TRAP activation with
    // Seven Tools of the Bandit (1030) before it resolves. set_activatable
    // re-checks exactly the readiness this function would apply below
    // (continuous / Gamble / Ceasefire / main-phase trap + requirement), so
    // an activation that would be refused never opens a window.
    if (!response_skip_open_) {
        const std::vector<int> ready = set_activatable(current_);
        if (std::find(ready.begin(), ready.end(), zone) != ready.end() &&
            open_response_window(ResponsePending::Source::ContinuousTrap,
                                 current_, 0, choice, zone, slot->id, false)) {
            return ActionError::None;
        }
    }
    if (main_trap != nullptr) {
        log_activation(current_, slot->id, ActivationKind::Trap, zone);
        players_[current_].graveyard.push_back(*slot);
        slot.reset();
        resolve_effect(current_, *main_trap);
        recompute_terrain();
        open_next_self_trigger();
        return ActionError::None;
    }
    if (ceasefire) {
        // Ceasefire: flip every face-down monster (Flip effects do not activate), then 500 damage to
        // the opponent for each Effect Monster on the field (FUN_0055deb0 + FUN_005542150).
        // Timing as a Main Phase trap is an assumption.
        if (!ceasefire_ready()) return ActionError::NoEffect;
        log_activation(current_, 1150, ActivationKind::Trap, zone);
        players_[current_].graveyard.push_back(*slot);
        slot.reset();
        flip_face_down_monsters(3, false);
        int effect_monsters = 0;
        for (const auto &side : players_) {
            for (const auto &monster : side.monster_zones) {
                if (monster.has_value() && ceasefire_effect_monster(*monster)) ++effect_monsters;
            }
        }
        players_[1 - current_].life_points -= 500 * effect_monsters;
        check_life_points(1 - current_);
        recompute_terrain();
        open_next_self_trigger();
        return ActionError::None;
    }
    if (gamble) {
        // Gamble: only while the rival holds 6+ cards and we hold 2 or less; toss, call (automatic), then
        // the card goes to the Graveyard.
        if (!gamble_ready(current_)) return ActionError::NoEffect;
        log_activation(current_, 1303, ActivationKind::Trap, zone);
        players_[current_].graveyard.push_back(*slot);
        slot.reset();
        resolve_gamble(current_);
        recompute_terrain();
        open_next_self_trigger();
        return ActionError::None;
    }
    if (slot->id == 1244) {
        // D11 (L96) Shadow Spell: a Continuous Trap that BINDS to a face-up
        // rival monster on activation (0x545620(side, zone, 0x4dc)). The bound
        // monster cannot attack (FUN_00544100) and is 700 weaker (0x546a83).
        // Target: effect_choice_ = 1 + zone picks one; otherwise the strongest
        // face-up rival monster (documented approximation of the chooser).
        const int foe = 1 - current_;
        int target = effect_choice_ > 0 ? effect_choice_ - 1 : -1;
        if (target < 0) {
            int best_atk = -1;
            for (int z = 0; z < 5; ++z) {
                const auto &m = players_[foe].monster_zones[z];
                if (m.has_value() && !m->face_down && m->props.atk() > best_atk) {
                    best_atk = m->props.atk();
                    target = z;
                }
            }
        }
        if (target < 0 || target > 4) return ActionError::NoEffect;
        auto &m = players_[foe].monster_zones[target];
        if (!m.has_value() || m->face_down) return ActionError::NoEffect;
        slot->face_down = false;
        slot->set_this_turn = false;
        slot->bind_kind = 1;
        slot->bound_side = foe;
        slot->bound_zone = target;
        m->shadow_locked = true;
        log_activation(current_, 1244, ActivationKind::Trap, zone);
        effect_choice_ = 0;
        recompute_terrain();
        open_next_self_trigger();
        return ActionError::None;
    }
    if (slot->id == 1145 || slot->id == 1146) {
        // The activator names a monster Type. Auto pick (the AI path): the Type of the first face-up
        // rival monster, then of an own one, else Warrior. shortcut: no smarter pick, add one if the AI
        // needs to play these well.
        int race = choice;
        if (race == 0) {
            race = 15;
            bool found = false;
            for (const int side : {1 - current_, current_}) {
                for (const auto &m : players_[side].monster_zones) {
                    if (found || !m.has_value() || m->face_down) continue;
                    race = effective_race(*m);
                    found = true;
                }
            }
        }
        if (race < 1 || race > 20) return ActionError::InvalidTarget;
        slot->chosen_race = static_cast<std::uint8_t>(race);
    }
    slot->face_down = false;
    slot->set_this_turn = false;
    log_activation(current_, slot->id, ActivationKind::Trap, zone);
    recompute_terrain();  // Aqua Chorus / DNA Surgery change stats and Types at once
    open_next_self_trigger();
    return ActionError::None;
}

std::vector<int> Duel::set_activatable(int player) const {
    std::vector<int> zones;
    if (over_ || window_.open || player != current_) return zones;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) return zones;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = players_[player].spell_trap_zones[z];
        if (!slot.has_value() || !slot->face_down || slot->set_this_turn) continue;
        bool main_trap = false;
        if (effects_ != nullptr) {
            const CardEffect *effect = effects_->find(slot->id);
            main_trap = effect != nullptr &&
                        effect->timing == EffectTiming::OnMainPhaseTrap &&
                        requirement_met(player, effect->requirement);
        }
        if (is_continuous_trap(slot->id) || (slot->id == 1303 && gamble_ready(player)) ||
            (slot->id == 1150 && ceasefire_ready()) || main_trap) {
            zones.push_back(z);
        }
    }
    return zones;
}

bool Duel::lose_battle_life(int player, int amount) {
    if (battle_damage_shield_[player]) return false;  // Waboku
    if (kuriboh_shield_ == player) return false;
    if (continuous_active_for(Continuous::TornadoWall, player) && active_field_id() == 333) return false;
    players_[player].life_points -= amount;
    // Robbin' Goblin: battle damage makes the damaged player discard at random.
    if (amount > 0 && continuous_active_for(Continuous::RobbinGoblin, 1 - player) &&
        !players_[player].hand.empty()) {
        std::uniform_int_distribution<std::size_t> pick(0, players_[player].hand.size() - 1);
        const std::size_t index = pick(rng_);
        players_[player].graveyard.push_back(players_[player].hand[index]);
        players_[player].hand.erase(players_[player].hand.begin() + static_cast<long>(index));
    }
    return amount > 0;
}

namespace {
bool is_toon_monster(std::uint16_t id) {
    return id == 726 || id == 727 || id == 728 || id == 766;
}
}  // namespace

bool Duel::attack_cost_payable(int player, int zone) const {
    const CardInstance &card = *players_[player].monster_zones[zone];
    const int life = players_[player].life_points;
    if (card.id == 550) return life >= 1000;            // Dark Elf
    if (is_toon_monster(card.id)) return life >= 500;
    if (card.id == 744 || card.id == 761) {             // Panther Warrior, Insect Queen
        for (int z = 0; z < 5; ++z) {
            if (z != zone && players_[player].monster_zones[z].has_value()) return true;
        }
        return false;
    }
    return true;
}

void Duel::pay_attack_cost(int player, int zone) {
    const std::uint16_t id = players_[player].monster_zones[zone]->id;
    if (id == 550) players_[player].life_points -= 1000;
    if (is_toon_monster(id)) players_[player].life_points -= 500;
    if (id == 744 || id == 761) {
        // shortcut: the weakest other monster is tributed, add a chooser when the UI has one.
        int weakest = -1;
        for (int z = 0; z < 5; ++z) {
            const auto &slot = players_[player].monster_zones[z];
            if (z == zone || !slot.has_value()) continue;
            if (weakest < 0 || slot->props.atk() < players_[player].monster_zones[weakest]->props.atk()) {
                weakest = z;
            }
        }
        if (weakest >= 0) destroy_monster(player, weakest);
    }
    check_life_points(player);
}

void Duel::mark_attacked(CardInstance &card) {
    if (card.id == 1336 && !card.first_strike_spent) {  // Hayabusa Knight
        card.first_strike_spent = true;
        return;
    }
    card.attacked_this_turn = true;
}

void Duel::on_battle_damage_dealt(int source_side, std::uint16_t source_id) {
    PlayerState &victim = players_[1 - source_side];
    if (source_id == 113 && !victim.hand.empty()) {  // White Magical Hat
        std::uniform_int_distribution<std::size_t> pick(0, victim.hand.size() - 1);
        const std::size_t index = pick(rng_);
        victim.graveyard.push_back(victim.hand[index]);
        victim.hand.erase(victim.hand.begin() + static_cast<long>(index));
        thorn_discard(1 - source_side, 1);
    }
    if (over_ || victim.life_points <= 0) return;
    if (source_id == 219) draw_or_lose(source_side, true);  // Masked Sorcerer
    if (source_id == 1511) {  // Kycoo: removes two cards of the rival's Graveyard
        // shortcut: the two strongest are taken, add a chooser when the UI has one.
        for (int i = 0; i < 2 && !victim.graveyard.empty(); ++i) {
            auto best = std::max_element(victim.graveyard.begin(), victim.graveyard.end(),
                                         [](const CardInstance &a, const CardInstance &b) {
                                             return a.props.atk_stored < b.props.atk_stored;
                                         });
            victim.graveyard.erase(best);
        }
    }
    if (source_id == 1328) {  // Drill Bug: a Parasite Paracide goes to the top of its deck
        auto &deck = players_[source_side].deck;
        const auto found = std::find_if(deck.begin(), deck.end(),
                                        [](const CardInstance &c) { return c.id == 762; });
        if (found != deck.end()) {
            const CardInstance parasite = *found;
            deck.erase(found);
            std::shuffle(deck.begin(), deck.end(), rng_);
            deck.insert(deck.begin(), parasite);
        }
    }
    if (source_id == 522) {                                 // The Bistro Butcher
        for (int i = 0; i < 2 && !over_; ++i) draw_or_lose(1 - source_side, true);
    }
}

bool Duel::has_equip(int side, int zone, std::uint16_t equip_id) const {
    for (const auto &row : players_) {
        for (const auto &slot : row.spell_trap_zones) {
            if (slot.has_value() && !slot->face_down && slot->id == equip_id && slot->bind_kind == 2 &&
                slot->bound_side == side && slot->bound_zone == zone) {
                return true;
            }
        }
    }
    return false;
}

void Duel::note_battle_kill(int side, int zone, int victim_side, std::uint16_t victim_id) {
    auto &killer = players_[side].monster_zones[zone];
    if (!killer.has_value()) return;
    if (killer->id == 761) killer->fed_this_turn = true;
    if (killer->id == 1327 || killer->id == 1340) {
        battle_kills_.push_back({side, zone, killer->id, victim_side, victim_id});
    }
}

void Duel::end_battle_phase() {
    for (int side = 0; side < 2; ++side) {
        for (int z = 0; z < 5; ++z) {
            auto &slot = players_[side].monster_zones[z];
            if (slot.has_value() && slot->doomed_after_battle) destroy_monster(side, z);
        }
    }
    for (auto &slot : players_[current_].monster_zones) {  // Goblin Attack Force
        if (slot.has_value() && slot->id == 1344 && !slot->face_down && slot->attacked_this_turn) {
            slot->position = Position::Defense;
            slot->position_lock_turns = 2;
        }
    }
    for (const BattleKill &kill : battle_kills_) {
        auto &killer = players_[kill.side].monster_zones[kill.zone];
        if (!killer.has_value() || killer->id != kill.killer_id) continue;
        if (kill.killer_id == 1327) {
            // shortcut: the beaten card stays in its Graveyard instead of moving to the S/T row.
            ++killer->trophies;
            continue;
        }
        // Red-Moon Baby. shortcut: always summons, in attack position; add a prompt later.
        auto &graveyard = players_[kill.victim_side].graveyard;
        int free = -1;
        for (int z = 0; z < 5 && free < 0; ++z) {
            if (zone_open(kill.side, z)) free = z;
        }
        for (std::size_t i = graveyard.size(); free >= 0 && i-- > 0;) {
            if (graveyard[i].id != kill.victim_id) continue;
            CardInstance revived = graveyard[i];
            graveyard.erase(graveyard.begin() + static_cast<long>(i));
            revived.face_down = false;
            revived.position = Position::Attack;
            revived.attacked_this_turn = false;
            revived.summoned_this_turn = true;
            revived.special_summoned = true;
            revived.original_owner = kill.victim_side == kill.side ? -1 : kill.victim_side;
            players_[kill.side].monster_zones[free] = revived;
            break;
        }
    }
    battle_kills_.clear();
    recompute_terrain();
}

void Duel::infest(int side, int zone) {
    auto &slot = players_[side].monster_zones[zone];
    if (!slot.has_value() || slot->id != 762) return;
    CardInstance parasite = *slot;
    slot.reset();
    clear_field_marks(parasite);
    parasite.infesting = true;
    auto &deck = players_[1 - side].deck;
    std::uniform_int_distribution<std::size_t> pick(0, deck.size());
    deck.insert(deck.begin() + static_cast<long>(pick(rng_)), parasite);
    sweep_circles();
}

void Duel::remove_from_play(int side, int zone, std::uint16_t id) {
    auto &slot = players_[side].monster_zones[zone];
    if (slot.has_value() && slot->id == id) {
        players_[side].banished.push_back(*slot);
        slot.reset();
        sweep_circles();
        return;
    }
    auto &graveyard = players_[side].graveyard;
    for (std::size_t i = graveyard.size(); i-- > 0;) {
        if (graveyard[i].id != id) continue;
        players_[side].banished.push_back(graveyard[i]);
        graveyard.erase(graveyard.begin() + static_cast<long>(i));
        return;
    }
}

// Slate Warrior, Electromagnetic Bagworm, Rigras Leever (ids 0x4e6..0x4e8, 0x575065).
static bool is_slate_family(std::uint16_t id) { return id >= 1254 && id <= 1256; }

// Graveyard indices of the monsters a spirit can remove from play (its Attribute).
static std::vector<std::size_t> spirit_pool(const PlayerState &state, const SpiritRule &rule) {
    std::vector<std::size_t> pool;
    for (std::size_t i = 0; i < state.graveyard.size(); ++i) {
        const CardInstance &card = state.graveyard[i];
        if (card.props.is_monster() && card.props.attribute() == rule.attribute) pool.push_back(i);
    }
    return pool;
}

void Duel::begin_turn() {
    if (skip_next_turn_[current_]) {
        // Gamble: this player's turn is skipped, the other one starts.
        skip_next_turn_[current_] = false;
        current_ = 1 - current_;
        begin_turn();
        return;
    }
    if (position_lock_[current_] == 2) position_lock_[current_] = 1;
    else if (position_lock_[current_] == 1) position_lock_[current_] = 0;
    battle_damage_shield_[0] = battle_damage_shield_[1] = false;
    battle_dead_[0].clear();
    battle_dead_[1].clear();
    sweep_circles();
    // T4b-2 attack lock: the LOCKED player's own turn consumes the count.
    // The pending flag marks a lock whose first locked turn has not begun
    // yet — that first begin clears it WITHOUT a decrement, so the full
    // count governs turn 1 and a lock of N blocks exactly N of this
    // player's turns (reads N..1 across those turns; 0 from turn N+1 on).
    if (attack_lock_pending_[current_]) {
        attack_lock_pending_[current_] = false;
    } else if (attack_locked_turns_[current_] > 0) {
        --attack_locked_turns_[current_];
    }
    clear_turn_flags(players_[current_]);
    attacks_this_turn_[current_] = 0;
    phase_ = Phase::Draw;
    const bool skip = (first_turn_ && config_.first_player_skips_draw) || skip_next_draw_[current_];
    skip_next_draw_[current_] = false;
    first_turn_ = false;
    if (!skip) {
        draw_or_lose(current_);
    }
    if (over_) return;
    phase_ = Phase::Standby;
    standby_effects(current_);
    phase_ = Phase::Main1;
    // Aqua Spirit / Garuda: the controller of a face-up spirit may change the battle
    // position of one of the turn player's face-up monsters (once per spirit id).
    if (effects_ != nullptr) {
        bool rival_face_up = false;
        for (const auto &slot : players_[current_].monster_zones) {
            if (slot.has_value() && !slot->face_down) rival_face_up = true;
        }
        const int owner = 1 - current_;
        std::vector<std::uint16_t> queued;
        for (const auto &slot : players_[owner].monster_zones) {
            if (!rival_face_up || !slot.has_value() || slot->face_down) continue;
            const CardEffect *effect = effects_->find(slot->id);
            if (effect == nullptr || effect->timing != EffectTiming::OnOpponentStandby) continue;
            if (std::find(queued.begin(), queued.end(), slot->id) != queued.end()) continue;
            queued.push_back(slot->id);
            self_triggers_.push_back({owner, slot->id});
        }
        open_next_self_trigger();
    }
}

ActionError Duel::surrender(int player) {
    if (over_) return ActionError::DuelOver;
    if (player < 0 || player > 1) return ActionError::InvalidTarget;
    over_ = true;
    winner_ = 1 - player;
    return ActionError::None;
}

ActionError Duel::end_turn() {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Battle && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    if (phase_ == Phase::Battle) end_battle_phase();
    phase_ = Phase::End;
    opening_turn_ = false;  // the opener's no-attack turn is over
    // A trap set during this turn can answer the rival's VERY NEXT turn:
    // verified in the original (`2026-11-12_12-44-46.mp4`: Trap Hole set in
    // the player's turn, the rival summons a Feral Imp on its turn and the
    // game offers the activation). It cannot answer anything before then,
    // because the owner only acts in its own turn.
    for (auto &slot : players_[current_].spell_trap_zones) {
        if (slot.has_value()) slot->set_this_turn = false;
    }
    // Karate Man whose effect was used is destroyed at the end of the turn (0x54bdb0).
    for (int z = 0; z < 5; ++z) {
        const auto &slot = players_[current_].monster_zones[z];
        if (slot.has_value() && !slot->face_down && slot->id == 1112 && slot->effect_used_this_turn) {
            destroy_monster(current_, z);
        }
    }
    for (int z = 0; z < 5; ++z) {  // Electric Lizard and Steel Scorpion count down
        auto &slot = players_[current_].monster_zones[z];
        if (!slot.has_value()) continue;
        if (slot->stun_turns > 0) --slot->stun_turns;
        if (slot->position_lock_turns > 0) --slot->position_lock_turns;
        if (slot->fed_this_turn) {  // Insect Queen's token
            slot->fed_this_turn = false;
            for (auto &free : players_[current_].monster_zones) {
                if (free.has_value()) continue;
                CardInstance token{};
                token.id = 1922;
                token.position = Position::Attack;
                token.special_summoned = true;
                token.props = CardProps::from_values(Attribute::Earth, 1, 10, SubType::Normal, 0, 0);
                token.props.atk_stored = 10;
                token.props.def_stored = 10;
                free = token;
                break;
            }
        }
        if (slot->sting_turns > 0 && --slot->sting_turns == 0) destroy_monster(current_, z);
    }
    // FUN_005761c0: with a face-up Infinite Dismissal (0x52a) on either side, the turn player's
    // face-up Level 3 or lower monsters (Fusions excepted) that were not Special Summoned die.
    if (continuous_active_for(Continuous::InfiniteDismissal, 0) ||
        continuous_active_for(Continuous::InfiniteDismissal, 1)) {
        for (int z = 0; z < 5; ++z) {
            const auto &slot = players_[current_].monster_zones[z];
            if (!slot.has_value() || slot->face_down || slot->special_summoned) continue;
            if (slot->props.sub_type == SubType::Fusion || slot->props.level > 3) continue;
            destroy_monster(current_, z);
        }
    }
    for (auto &side : players_) {  // Reinforcements / Castle Walls end here
        for (auto &slot : side.monster_zones) {
            if (slot.has_value()) strip_temp_bonus(*slot);
        }
    }
    return_borrowed_monsters(current_);  // T4 batch 6: Change of Heart ends
    // Destiny Board (FUN_0053d6c0 + card text): at the end of the opponent's
    // turn, the controller of face-up 1528 places the next Spirit Message
    // I/N/A/L face-up from hand or deck. Four messages win the duel.
    if (!over_) {
        const int controller = 1 - current_;
        PlayerState &p = players_[controller];
        bool board = false;
        bool have[4] = {false, false, false, false};
        for (const auto &slot : p.spell_trap_zones) {
            if (!slot.has_value() || slot->face_down) continue;
            if (slot->id == 1528) board = true;
            for (int k = 0; k < 4; ++k) {
                if (slot->id == 1541 + k) have[k] = true;
            }
        }
        if (board) {
            int next_index = -1;
            for (int k = 0; k < 4; ++k) {
                if (!have[k]) { next_index = k; break; }
            }
            if (next_index >= 0) {
                int free = -1;
                for (int z = 0; z < 5; ++z) {
                    if (!p.spell_trap_zones[z].has_value()) { free = z; break; }
                }
                const int next_id = 1541 + next_index;
                auto hand_it = std::find_if(p.hand.begin(), p.hand.end(),
                                            [next_id](const CardInstance &c) { return c.id == next_id; });
                auto deck_it = p.deck.end();
                if (hand_it == p.hand.end()) {
                    deck_it = std::find_if(p.deck.begin(), p.deck.end(),
                                           [next_id](const CardInstance &c) { return c.id == next_id; });
                }
                if (free >= 0 && (hand_it != p.hand.end() || deck_it != p.deck.end())) {
                    CardInstance placed = hand_it != p.hand.end() ? *hand_it : *deck_it;
                    if (hand_it != p.hand.end()) p.hand.erase(hand_it);
                    else p.deck.erase(deck_it);
                    placed.face_down = false;
                    placed.set_this_turn = false;
                    p.spell_trap_zones[free] = placed;
                    have[next_index] = true;
                    bool all = true;
                    for (bool h : have) if (!h) all = false;
                    if (all) {
                        over_ = true;
                        winner_ = controller;
                    }
                }
            }
        }
    }
    // A Destiny Board win ends the duel here: begin_turn() draws before its
    // own over_ guard, so starting a new turn would deal a spurious card.
    if (over_) return ActionError::None;
    current_ = 1 - current_;
    begin_turn();
    return ActionError::None;
}

void Duel::return_borrowed_monsters(int player) {
    for (int z = 0; z < 5; ++z) {
        auto &slot = players_[player].monster_zones[z];
        if (!slot.has_value() || slot->original_owner < 0 || slot->snatched) continue;
        CardInstance card = *slot;
        const int owner = card.original_owner;
        card.original_owner = -1;
        slot.reset();
        PlayerState &home = players_[owner];
        int free_zone = -1;
        for (int h = 0; h < 5; ++h) {
            if (zone_open(owner, h)) {
                free_zone = h;
                break;
            }
        }
        // No free zone at home: the monster is sent to its owner's graveyard.
        if (free_zone >= 0) {
            home.monster_zones[free_zone] = card;
            rebind_equips(player, z, owner, free_zone);
            log_control_change(player, owner, card.id);
        } else {
            home.graveyard.push_back(card);
        }
    }
}

ActionError Duel::enter_battle() {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1) return ActionError::WrongPhase;
    // The opener has NO Battle Phase at all in the original (user report:
    // "en el primer turno me dejo pasar al battle phase y eso en el original
    // no pasa"). The PHASE itself is refused, not only the attacks - attack()
    // keeps its own opening_turn_ gate as a second net.
    if (opening_turn_) return ActionError::AttackLocked;
    phase_ = Phase::Battle;
    return ActionError::None;
}

ActionError Duel::enter_main2() {
    // T4b-3: Battle -> Main2, legal with ZERO attacks too (era rule).
    // From Main1 (a turn always starts there) and from Main2 itself the
    // Battle-only gate returns WrongPhase; DuelOver/WindowOpen follow the
    // same ordering as enter_battle.
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Battle) return ActionError::WrongPhase;
    end_battle_phase();
    phase_ = Phase::Main2;
    return ActionError::None;
}

ActionError Duel::tribute_summon(std::size_t hand_index, Position position,
                                 const std::vector<int> &tribute_zones,
                                 bool face_down) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    PlayerState &state = players_[current_];
    if (state.normal_summoned_this_turn) return ActionError::AlreadySummoned;
    if (hand_index >= state.hand.size()) return ActionError::HandIndexOutOfRange;

    CardInstance card = state.hand[hand_index];
    if (!card.props.is_monster()) return ActionError::InvalidCardType;
    // A ritual monster can only be Special Summoned with its ritual spell.
    if (card.props.sub_type == SubType::Ritual) return ActionError::InvalidCardType;
    // Aqua Spirit / Garuda can only be Special Summoned (see spirits.hpp).
    if (find_spirit(card.id) != nullptr) return ActionError::InvalidCardType;

    const int level = card.props.level;
    std::size_t required = level <= 4 ? 0u : (level <= 6 ? 1u : 2u);
    if (card.id == 1350) {  // The Fiend Megacyber: no Tributes when the rival has 2+ more monsters
        int own = 0, rival = 0;
        for (const auto &slot : players_[current_].monster_zones) own += slot.has_value() ? 1 : 0;
        for (const auto &slot : players_[1 - current_].monster_zones) rival += slot.has_value() ? 1 : 0;
        if (rival >= own + 2 && tribute_zones.empty()) required = 0;  // paying the nominal Tribute stays legal (AI)
    }
    if (tribute_zones.size() != required) return ActionError::InvalidTributes;
    if (required > 0 && continuous_active(Continuous::MaskOfRestrict)) {
        return ActionError::InvalidTributes;  // nobody can offer a Tribute
    }
    for (int zone : tribute_zones) {
        if (zone < 0 || zone >= 5 || !state.monster_zones[zone].has_value()) {
            return ActionError::NoMonstersToTribute;
        }
    }

    std::vector<std::pair<int, std::uint16_t>> tributed_cards;
    for (int zone : tribute_zones) {
        CardInstance tributed = *state.monster_zones[zone];
        strip_temp_bonus(tributed);
        // T4 batch 6: a controlled monster belongs to its owner's graveyard.
        const int grave_owner =
            tributed.original_owner >= 0 ? tributed.original_owner : current_;
        tributed.original_owner = -1;
        players_[grave_owner].graveyard.push_back(tributed);
        state.monster_zones[zone].reset();
        tributed_cards.emplace_back(zone, tributed.id);
    }

    int empty_zone = -1;
    for (int z = 0; z < 5; ++z) {
        if (zone_open(current_, z)) {
            empty_zone = z;
            break;
        }
    }
    if (empty_zone < 0) {
        // Unreachable when tributes were required (removing a body always
        // frees a zone); reachable only with five zones full and no
        // tributes, so nothing needs restoring here.
        return ActionError::ZoneFull;
    }

    if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
    state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
    // Light of Intervention: a monster cannot be Set face-down; it is played
    // face-up in Defense Position and counts as summoned.
    if (face_down && continuous_active(Continuous::LightOfIntervention)) face_down = false;
    card.face_down = face_down;
    card.position = face_down ? Position::Defense : position;
    card.summoned_this_turn = true;
    card.set_this_turn = face_down;
    state.monster_zones[empty_zone] = card;
    state.normal_summoned_this_turn = true;
    recompute_terrain();  // the new monster feels the terrain before any trap looks at it
    // 651 Magical Labyrinth resolves after the summon it paid for, then the
    // equips of the tributed monsters leave with them.
    for (const auto &tributed_card : tributed_cards) {
        maybe_labyrinth_shadow(current_, tributed_card.first, tributed_card.second);
    }
    sweep_circles();
    // T4b: a face-up summon (normal or tribute) opens the opponent's
    // OnSummon window; a face-down set is not a summon for trap purposes.
    if (!face_down) maybe_open_summon_window(current_, empty_zone);
    // "When this card is summoned (excluding Special Summon)": Sonic Bird,
    // Senju of the Thousand Hands. The controller answers the self window.
    if (!face_down && effects_ != nullptr) {
        const CardEffect *summoned = effects_->find(card.id);
        if (summoned != nullptr && summoned->timing == EffectTiming::OnSummonedSelf) {
            self_triggers_.push_back({current_, card.id});
        }
    }
    open_next_self_trigger();
    return ActionError::None;
}

ActionError Duel::normal_summon(std::size_t hand_index, Position position,
                                const std::vector<int> &tribute_zones) {
    return tribute_summon(hand_index, position, tribute_zones, false);
}

ActionError Duel::set_monster(std::size_t hand_index,
                              const std::vector<int> &tribute_zones) {
    return tribute_summon(hand_index, Position::Defense, tribute_zones, true);
}

ActionError Duel::set_spell_trap(std::size_t hand_index) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    PlayerState &state = players_[current_];
    if (hand_index >= state.hand.size()) return ActionError::HandIndexOutOfRange;
    const CardInstance &card = state.hand[hand_index];
    if (!card.props.is_spell() && !card.props.is_trap()) {
        return ActionError::InvalidCardType;
    }
    int empty_zone = -1;
    for (int z = 0; z < 5; ++z) {
        if (!state.spell_trap_zones[z].has_value()) {
            empty_zone = z;
            break;
        }
    }
    if (empty_zone < 0) return ActionError::ZoneFull;
    if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
    CardInstance placed = state.hand[hand_index];
    state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
    placed.face_down = true;
    placed.position = Position::Defense;
    placed.set_this_turn = true;  // trap timing rule (T4b)
    placed.bind_kind = 0;         // a card back from the field carries no binding
    placed.bound_side = placed.bound_zone = -1;
    state.spell_trap_zones[empty_zone] = placed;
    recompute_terrain();  // Mage Power counts the newly occupied zone
    return ActionError::None;
}

ActionError Duel::change_position(int zone) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    if (zone < 0 || zone >= 5) return ActionError::InvalidTarget;
    PlayerState &state = players_[current_];
    sweep_circles();
    auto &slot = state.monster_zones[zone];
    if (!slot.has_value()) return ActionError::InvalidTarget;
    if (slot->circle_locked || position_lock_[current_] == 1) return ActionError::CannotChangeYet;  // Spellbinding Circle / Mesmeric Control
    if (slot->position_lock_turns > 0) return ActionError::CannotChangeYet;  // Goblin Attack Force
    // FUN_00544100: a monster that attacked this turn keeps its position.
    if (slot->attacked_this_turn || slot->first_strike_spent) return ActionError::CannotChangeYet;
    if (restrict_blocks(*slot)) return ActionError::CannotChangeYet;  // Thousand-Eyes Restrict
    if (slot->face_down) {
        // --- T4b-3: FLIP SUMMON (the face-down branch used to reject
        // with CannotChangeYet). Era-2003 legality: no flip the turn the
        // monster was set, and at most one flip/position change per turn.
        // The once-per-turn check reuses position_changed_this_turn (the
        // same flag every other position change sets - no dedicated flag:
        // a face-down monster can only carry it via an earlier flip, and
        // after a flip it is face-up anyway, so the flag alone makes the
        // flip legal EXACTLY once per turn).
        if (slot->set_this_turn) return ActionError::CannotChangeYet;
        if (slot->position_changed_this_turn) return ActionError::AlreadyChanged;
        slot->face_down = false;
        slot->position = Position::Attack;  // flip summons into attack
        slot->position_changed_this_turn = true;
        slot->flip_summoned_this_turn = true;
        slot->flipped_up = true;
        if (slot->id == 762) {
            infest(current_, zone);
            return ActionError::None;
        }
        recompute_terrain();
        // The OnFlipSelf effect resolves IMMEDIATELY - no response window
        // (documented simplification: effects in this engine never have a
        // chain, era PoC included). Setting a monster never resolves one.
        if (effects_ != nullptr) {
            const CardEffect *effect = effects_->find(slot->id);
            if (effect != nullptr &&
                effect->timing == EffectTiming::OnFlipSelf) {
                log_activation(current_, slot->id, ActivationKind::Flip, zone);
                if (flip_needs_choice(*effect, current_)) {
                    window_ = TriggerWindow{};
                    window_.timing = EffectTiming::OnFlipSelf;
                    window_.open = true;
                    window_.owner = current_;
                    window_.flip_zone = zone;
                    window_.flip_card_id = slot->id;
                    return ActionError::None;  // choose_flip_target resolves it
                }
                effect_zone_ = zone;
                effect_source_id_ = slot->id;
                resolve_effect(current_, *effect);
                effect_zone_ = -1;
                effect_source_id_ = 0;
            }
        }
        // A destroy op inside the flip effect may have queued self-triggers
        // (e.g. the flipped Man-Eater Bug kills the opponent's Sangan):
        // with no other window open they open now, after the action.
        open_next_self_trigger();
        return ActionError::None;
    }
    if (slot->summoned_this_turn) return ActionError::CannotChangeYet;
    if (slot->position_changed_this_turn) return ActionError::AlreadyChanged;
    slot->position = slot->position == Position::Attack ? Position::Defense
                                                        : Position::Attack;
    slot->position_changed_this_turn = true;
    recompute_terrain();  // Chorus of Sanctuary depends on the position
    if (effects_ != nullptr) {
        // Crass Clown (Defense -> Attack) and Dream Clown (Attack -> Defense).
        const CardEffect *effect = effects_->find(slot->id);
        const bool to_attack = slot->position == Position::Attack;
        if (effect != nullptr &&
            ((to_attack && effect->timing == EffectTiming::OnToAttackSelf) ||
             (!to_attack && effect->timing == EffectTiming::OnToDefenseSelf))) {
            log_activation(current_, slot->id, ActivationKind::Flip, zone);
            if (flip_needs_choice(*effect, current_)) {
                window_ = TriggerWindow{};
                window_.timing = EffectTiming::OnFlipSelf;
                window_.open = true;
                window_.owner = current_;
                window_.flip_zone = zone;
                window_.flip_card_id = slot->id;
                return ActionError::None;  // choose_flip_target resolves it
            }
            resolve_effect(current_, *effect);
            open_next_self_trigger();
        }
    }
    return ActionError::None;
}

void Duel::destroy_monster(int player, int zone, bool by_battle) {
    PlayerState &state = players_[player];
    CardInstance destroyed = *state.monster_zones[zone];
    strip_temp_bonus(destroyed);
    const bool was_flipped = destroyed.flipped_up;
    clear_field_marks(destroyed);
    // T4 batch 6: a controlled monster goes to its OWNER's graveyard and its
    // destroyed-trigger belongs to the owner too.
    const int owner = destroyed.original_owner >= 0 ? destroyed.original_owner : player;
    destroyed.original_owner = -1;
    players_[owner].graveyard.push_back(destroyed);
    state.monster_zones[zone].reset();
    if (by_battle) battle_dead_[owner].push_back(destroyed.id);
    // T4b-2: after the move to the GY, a monster with an OnDestroyedSelf
    // table effect queues a self-trigger for its CONTROLLER. The window
    // itself is NOT opened here: destroy_monster also runs inside another
    // window's resolution (Trap Hole, Mirror Force), so the trigger waits
    // in the queue and open_next_self_trigger opens it when the current
    // action finishes (uniform for battle and effect destruction).
    if (effects_ != nullptr) {
        const CardEffect *effect = effects_->find(destroyed.id);
        // Spear Cretin only triggers once it was flipped (0x55d7a0).
        const bool needs_flip = destroyed.id == 1116 && !was_flipped;
        if (effect != nullptr && !needs_flip &&
            (effect->timing == EffectTiming::OnDestroyedSelf ||
             (by_battle && effect->timing == EffectTiming::OnBattleDestroyedSelf))) {
            self_triggers_.push_back({owner, destroyed.id});
        }
    }
    sweep_circles();
}

void Duel::check_life_points(int player) {
    if (players_[player].life_points <= 0) {
        over_ = true;
        winner_ = 1 - player;
    }
    life_points_changed();  // Megamorph re-reads the LP comparison (idempotent)
}

void Duel::life_points_changed() {
    // Megamorph (FUN_00546bf1) reads the LIFE POINTS comparison while the
    // stats are rebuilt, so a change of LP has to rebuild them: the monster
    // it equips flips between double and half of its printed ATK the moment
    // the two players cross. The rebuild undoes and reapplies everything it
    // tracks, so calling it with nothing changed is a no-op.
    recompute_equips();
}

// --- T4b: effects and trigger windows ---

void Duel::maybe_open_summon_window(int summoned_player, int summoned_zone) {
    if (effects_ == nullptr) return;
    const int owner = 1 - summoned_player;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = players_[owner].spell_trap_zones[z];
        if (!slot.has_value() || !slot->face_down) continue;
        const CardEffect *effect = effects_->find(slot->id);
        if (effect != nullptr && effect->timing == EffectTiming::OnSummon) {
            // Trap Hole's own text (shown in the original): it only answers a
            // monster with 1000 ATK or more that was NOT Special Summoned.
            const bool trap_hole_like =
                !effect->ops.empty() &&
                effect->ops.front().kind == OpKind::DestroySummonedMonster;
            if (trap_hole_like) {
                const auto &summoned = players_[summoned_player].monster_zones[summoned_zone];
                if (!summoned.has_value() || summoned->special_summoned ||
                    summoned->props.atk() < 1000) {
                    continue;
                }
            }
            window_.timing = EffectTiming::OnSummon;
            window_.open = true;
            window_.owner = owner;
            window_.summoned_player = summoned_player;
            window_.summoned_zone = summoned_zone;
            return;
        }
    }
}

void Duel::open_next_self_trigger() {
    recompute_terrain();
    // Queue drains only while idle: one window at a time, and never after
    // the duel ended (a self search cannot matter once the game is over).
    if (over_ || window_.open || self_triggers_.empty()) return;
    if (effects_ == nullptr) {
        self_triggers_.clear();  // defensive: no table, no trigger effects
        return;
    }
    window_ = TriggerWindow{};
    window_.timing = EffectTiming::OnDestroyedSelf;
    window_.open = true;
    window_.owner = self_triggers_.front().player;
}

int Duel::resolve_effect(int owner, const CardEffect &effect) {
    int revived_zone = -1;
    // FUN_0054e250: if a Destiny card leaves the field while the Board is
    // active, every other Destiny card of that side goes to the graveyard.
    // Snapshot before/after so no removal path needs instrumenting.
    auto destiny_ids = [](const PlayerState &p) {
        std::vector<std::uint16_t> out;
        for (const auto &slot : p.spell_trap_zones) {
            if (!slot.has_value()) continue;
            const auto id = slot->id;
            if (id == 1528 || (id >= 1541 && id <= 1544)) out.push_back(id);
        }
        return out;
    };
    const auto before0 = destiny_ids(players_[0]);
    const auto before1 = destiny_ids(players_[1]);
    // Shared control-change move (Change of Heart 1027 and Magic-Arm Shield
    // 990): the card keeps its original owner and has its per-turn flags
    // cleared, so it can attack at once. The end-of-turn return belongs to
    // return_borrowed_monsters and is unchanged. No bind/stat copy is made.
    auto take_control_of_monster = [this](int controller, int source_side,
                                          int zone, int free_zone) {
        CardInstance taken = *players_[source_side].monster_zones[zone];
        taken.original_owner = source_side;
        taken.summoned_this_turn = false;
        taken.attacked_this_turn = false;
        taken.position_changed_this_turn = false;
        players_[source_side].monster_zones[zone].reset();
        players_[controller].monster_zones[free_zone] = taken;
        rebind_equips(source_side, zone, controller, free_zone);
        log_control_change(source_side, controller, taken.id);
    };
    // Shared own-tribute move, extracted from the OfferOwnMonsters case below
    // so card 1059's controller side reuses the EXACT same semantics (strip
    // temp bonuses / field marks, graveyard of the original owner) and the two
    // OfferOwnMonsters tests (88/511/1432/1442) keep their previous behavior.
    // It deliberately does NOT queue a self-trigger — matching the existing
    // OfferOwnMonsters cost path; the opponent side uses destroy_monster (which
    // does) per the 0x54ea40 task contract.
    auto offer_tribute = [this](int side, int zone) {
        CardInstance offered = *players_[side].monster_zones[zone];
        strip_temp_bonus(offered);
        clear_field_marks(offered);
        const int grave_owner = offered.original_owner >= 0 ? offered.original_owner : side;
        offered.original_owner = -1;
        players_[grave_owner].graveyard.push_back(offered);
        players_[side].monster_zones[zone].reset();
        maybe_labyrinth_shadow(side, zone, offered.id);  // 651
        sweep_circles();  // the equips of the offered monster leave with it
    };
    for (const Operation &op : effect.ops) {
        if (over_) break;  // deck-out or LP loss mid-effect ends resolution
        switch (op.kind) {
            case OpKind::Draw: {
                const int target =
                    op.target == EffectTarget::Opponent ? 1 - owner : owner;
                for (std::int16_t i = 0; i < op.param && !over_; ++i) {
                    draw_or_lose(target);
                }
                break;
            }
            case OpKind::DestroyAllMonsters: {
                for (int p = 0; p < 2; ++p) {
                    for (int z = 0; z < 5; ++z) {
                        if (players_[p].monster_zones[z].has_value()) {
                            destroy_monster(p, z);
                        }
                    }
                }
                break;
            }
            case OpKind::DestroyOpponentMonsters: {
                const int side = 1 - owner;
                for (int z = 0; z < 5; ++z) {
                    auto &slot = players_[side].monster_zones[z];
                    if (!slot.has_value()) continue;
                    // param 1 = attack position only (Mirror Force);
                    // face-down monsters are stored in Defense, so the
                    // position test also excludes them.
                    if (op.param == 1 && slot->position != Position::Attack) {
                        continue;
                    }
                    destroy_monster(side, z);
                }
                break;
            }
            case OpKind::DestroySummonedMonster: {
                // Window context: the monster named by the OnSummon window.
                const int p = window_.summoned_player;
                const int z = window_.summoned_zone;
                if (p >= 0 && z >= 0 &&
                    players_[p].monster_zones[z].has_value()) {
                    destroy_monster(p, z);
                }
                break;
            }
            case OpKind::SpecialSummonFromGraveyard: {
                PlayerState &state = players_[owner];
                // The activator may pick ANY monster of either graveyard and
                // its position (the original's list + position prompts); the
                // default stays the first own monster in attack position.
                const int code = effect_choice_ - 1;
                const bool chosen = effect_choice_ != 0;
                PlayerState &source =
                    chosen && (code & 2) != 0 ? players_[1 - owner] : state;
                auto it = source.graveyard.end();
                if (chosen) {
                    const std::size_t index = static_cast<std::size_t>(code >> 2);
                    if (index < source.graveyard.size() &&
                        source.graveyard[index].props.is_monster()) {
                        it = source.graveyard.begin() + static_cast<long>(index);
                    }
                } else {
                    it = std::find_if(
                        state.graveyard.begin(), state.graveyard.end(),
                        [](const CardInstance &c) { return c.props.is_monster(); });
                }
                if (it == source.graveyard.end()) break;  // no monster: no-op
                int zone = -1;
                for (int z = 0; z < 5; ++z) {
                    if (zone_open(owner, z)) {
                        zone = z;
                        break;
                    }
                }
                if (zone < 0) break;  // field full: no-op
                CardInstance revived = *it;
                strip_temp_bonus(revived);
                source.graveyard.erase(it);
                revived.face_down = false;
                revived.position = chosen && (code & 1) != 0 ? Position::Defense
                                                             : Position::Attack;
                revived.set_this_turn = false;
                revived.summoned_this_turn = true;  // no position change this turn
                revived.position_changed_this_turn = false;
                revived.attacked_this_turn = false;
                // T52: an effect summon is the ONLY summon the original
                // animates (the shine gates on this flag).
                revived.special_summoned = true;
                state.monster_zones[zone] = revived;
                revived_zone = zone;
                if (continuous_active_for(Continuous::CardOfSafeReturn, owner)) draw_or_lose(owner);
                break;
            }
            case OpKind::SearchDeckById: {
                PlayerState &state = players_[owner];
                // param != 0: first card with that id (any type, so
                // Fusion Sage can find the Polymerization spell);
                // param == 0: the first monster on top of the deck.
                auto it = std::find_if(state.deck.begin(), state.deck.end(),
                                       [&op](const CardInstance &c) {
                                           if (op.param == 0) {
                                               return c.props.is_monster();
                                           }
                                           return c.id == static_cast<std::uint16_t>(
                                                              op.param);
                                       });
                if (it == state.deck.end()) break;  // not found: no-op
                state.hand.push_back(*it);
                state.deck.erase(it);
                break;
            }
            // --- T4b-2: era-staple ops ---
            case OpKind::DiscardRandom: {
                // The named side's controller discards `param` random cards
                // with the Duel's own RNG; stops early if the hand empties.
                auto discard_side = [&](int side) {
                    PlayerState &target = players_[side];
                    for (std::int16_t i = 0; i < op.param &&
                                            !target.hand.empty();
                         ++i) {
                        std::uniform_int_distribution<std::size_t> pick(
                            0, target.hand.size() - 1);
                        const std::size_t index = pick(rng_);
                        target.graveyard.push_back(target.hand[index]);
                        target.hand.erase(target.hand.begin() +
                                          static_cast<long>(index));
                        thorn_discard(side, 1);
                    }
                };
                if (op.target == EffectTarget::Both) {
                    discard_side(owner);
                    discard_side(1 - owner);
                } else {
                    discard_side(op.target == EffectTarget::Opponent
                                     ? 1 - owner
                                     : owner);
                }
                break;
            }
            case OpKind::DiscardHandDraw: {
                // Discard the ENTIRE hand, then draw back the same count
                // (hand size round-trips; deck-out per redraw attempt with
                // the draw-phase timing). With Both the effect controller
                // resolves first, then the opponent — and the opponent side
                // is skipped if the redraw already ended the duel.
                auto round_trip = [&](int side) {
                    PlayerState &target = players_[side];
                    const std::size_t count = target.hand.size();
                    target.graveyard.insert(target.graveyard.end(),
                                            target.hand.begin(),
                                            target.hand.end());
                    target.hand.clear();
                    thorn_discard(side, static_cast<int>(count));
                    // param > 0: a fixed redraw (Morphing Jar draws 5), else the same count.
                    const std::size_t redraw = op.param > 0 ? static_cast<std::size_t>(op.param) : count;
                    for (std::size_t i = 0; i < redraw && !over_; ++i) {
                        draw_or_lose(side);
                    }
                };
                if (op.target == EffectTarget::Both) {
                    round_trip(owner);
                    if (!over_) round_trip(1 - owner);
                } else {
                    round_trip(op.target == EffectTarget::Opponent
                                   ? 1 - owner
                                   : owner);
                }
                break;
            }
            case OpKind::AttackLock: {
                // Locks the named side (Self/Opponent/Both) out of combat
                // for `param` of their own turns; 0 clears the lock.
                auto set_lock = [&](int side) {
                    attack_locked_turns_[side] = op.param;
                    attack_lock_pending_[side] = op.param > 0;
                };
                if (op.target == EffectTarget::Both) {
                    set_lock(owner);
                    set_lock(1 - owner);
                } else {
                    set_lock(op.target == EffectTarget::Opponent
                                 ? 1 - owner
                                 : owner);
                }
                break;
            }
            case OpKind::RemoveFaceDownOpponent: {
                // Exiles the named side's FACE-DOWN monsters: the zone is
                // cleared without touching any graveyard, so no
                // OnDestroyedSelf trigger fires (removal is not a
                // destruction). Face-up monsters are untouched.
                const int side = op.target == EffectTarget::Self
                                     ? owner
                                     : 1 - owner;
                for (auto &slot : players_[side].monster_zones) {
                    if (!slot.has_value() || !slot->face_down) continue;
                    players_[side].banished.push_back(*slot);
                    slot.reset();
                }
                break;
            }
            case OpKind::SearchDeckByMaxAtk: {
                // Strongest monster in the OWN deck with atk <= param * 10;
                // ties keep the FIRST in deck order (strict >); no shuffle
                // after the search (documented, like SearchDeckById).
                PlayerState &state = players_[owner];
                const int threshold = static_cast<int>(op.param) * 10;
                auto best = state.deck.end();
                for (auto it = state.deck.begin(); it != state.deck.end();
                     ++it) {
                    if (!it->props.is_monster()) continue;
                    if (it->props.atk() > threshold) continue;
                    if (best == state.deck.end() ||
                        it->props.atk() > best->props.atk()) {
                        best = it;
                    }
                }
                if (best == state.deck.end()) break;  // nothing qualifies
                state.hand.push_back(*best);
                state.deck.erase(best);
                break;
            }
            // --- T4b-3: flip-effect ops (auto-targeting, see effects.hpp) ---
            case OpKind::DestroyStrongestOpponentMonster: {
                // Opponent of the effect controller; HIGHEST real atk,
                // ANY position (set monsters qualify - the real Man-Eater
                // Bug text says "regardless of position"); strict > keeps
                // the LOWEST zone on ties; no-op with an empty field.
                const int side = 1 - owner;
                int best = -1;
                int best_atk = -1;
                if (effect_choice_ != 0 && choice_two_pronged_) {
                    best = ((effect_choice_ - 1) / 25) % 5;  // Two-Pronged's rival pick
                    if (!players_[side].monster_zones[best].has_value()) best = -1;
                } else if (effect_choice_ != 0) {
                    // Decoded original: player-chosen target via +8 filter;
                    // choice = 1 + rival zone (FUN_00541d10). AI passes 0
                    // and keeps the auto-pick below.
                    best = effect_choice_ - 1;
                    if (best < 0 || best >= 5 || !players_[side].monster_zones[best].has_value()) best = -1;
                } else {
                    for (int z = 0; z < 5; ++z) {
                        const auto &slot = players_[side].monster_zones[z];
                        if (!slot.has_value()) continue;
                        const int atk = slot->props.atk();
                        if (atk > best_atk) {
                            best_atk = atk;
                            best = z;
                        }
                    }
                }
                if (best >= 0) destroy_monster(side, best);  // normal funnel
                break;
            }
            case OpKind::RollDiceBoost: {
                // Graceful/Skull Dice: one six-sided die × param real points,
                // applied as a temporary ATK/DEF bonus to every monster of
                // the named side, undone on turn end / when it leaves field.
                std::uniform_int_distribution<int> die(1, 6);
                // The web port emits a Dice fx with the roll; expose the same
                // value to the UI through the activation log (zone = 1..6).
                const int roll = die(rng_);
                log_activation(owner, 0, ActivationKind::Dice, roll);
                const int delta = roll * op.param;
                const int side = op.target == EffectTarget::Opponent ? 1 - owner : owner;
                const int sign = op.target == EffectTarget::Opponent ? -1 : 1;
                for (auto &slot : players_[side].monster_zones) {
                    if (!slot.has_value()) continue;
                    slot->temp_atk = std::max(-slot->props.atk(), slot->temp_atk + sign * delta);
                    slot->temp_def = std::max(-slot->props.def(), slot->temp_def + sign * delta);
                }
                break;
            }
            case OpKind::PayLife: {
                // The activation cost, paid BEFORE the rest of the effect
                // (Premature Burial: the precondition already proved the
                // controller can pay). check_life_points also rebuilds the
                // stats, because Megamorph reads the LP comparison.
                players_[owner].life_points -= op.param;
                check_life_points(owner);
                break;
            }
            case OpKind::SpecialSummonToken: {
                // Scapegoat (1902): one Sheep Token (id 1922, 0/0) into the
                // first empty monster zone, defense position, as an effect
                // summon (shine). The precondition (own_free_monster_zones
                // >= 4) guarantees the zones exist, so this never fails to
                // place; if the field is full anyway it no-ops (defensive).
                // The token id/race/attribute come from the catalog (verified
                // with pocextract: 1922 = "Sheep Token", type 11, 0/0); the
                // engine has no runtime catalog lookup, so they are hardcoded
                // here (the token's stats never change).
                PlayerState &state = players_[owner];
                int free_zone = -1;
                for (int z = 0; z < 5 && free_zone < 0; ++z) {
                    if (zone_open(owner, z)) free_zone = z;
                }
                if (free_zone < 0) break;
                CardInstance token{};
                token.id = 1922;
                token.position = Position::Defense;
                token.face_down = false;
                token.set_this_turn = false;
                token.summoned_this_turn = true;
                token.position_changed_this_turn = false;
                token.attacked_this_turn = false;
                token.special_summoned = true;
                token.props = CardProps::from_values(
                    Attribute::Earth, 1, 5, SubType::Normal, 0, 0);
                state.monster_zones[free_zone] = token;
                recompute_terrain();
                maybe_open_summon_window(current_, free_zone);
                break;
            }
            case OpKind::GainLife: {
                for (int p2 = 0; p2 < 2; ++p2) {
                    const bool hit = op.target == EffectTarget::Both ||
                                     (op.target == EffectTarget::Opponent ? p2 != owner : p2 == owner);
                    if (hit) players_[p2].life_points += op.param;
                }
                life_points_changed();  // Megamorph: a gain may cross the rival's LP
                break;
            }
            case OpKind::CyberJarBlast: {
                for (int p = 0; p < 2; ++p) {
                    for (int z = 0; z < 5; ++z) {
                        if (players_[p].monster_zones[z].has_value()) destroy_monster(p, z);
                    }
                }
                for (int step = 0; step < 2; ++step) {
                    const int side = step == 0 ? owner : 1 - owner;
                    PlayerState &state = players_[side];
                    for (int n = 0; n < 5 && !state.deck.empty(); ++n) {
                        CardInstance card = state.deck.front();  // front = top
                        state.deck.erase(state.deck.begin());
                        int zone = -1;
                        for (int z = 0; z < 5 && zone < 0; ++z) {
                            if (zone_open(side, z)) zone = z;
                        }
                        if (card.props.is_monster() && card.props.level <= 4 && zone >= 0) {
                            card.face_down = false;
                            card.position = Position::Attack;
                            card.summoned_this_turn = true;
                            card.attacked_this_turn = false;
                            card.special_summoned = true;
                            state.monster_zones[zone] = card;
                        } else {
                            state.hand.push_back(card);
                        }
                    }
                }
                break;
            }
            case OpKind::CopyStrongestOpponentStats: {
                const CardInstance *best = nullptr;
                for (const auto &slot : players_[1 - owner].monster_zones) {
                    if (slot.has_value() && (best == nullptr || slot->props.atk() > best->props.atk())) best = &*slot;
                }
                if (best == nullptr) break;
                for (auto &slot : players_[owner].monster_zones) {
                    if (!slot.has_value() || slot->id != 1246) continue;
                    slot->props.atk_stored = best->props.atk_stored;
                    slot->props.def_stored = best->props.def_stored;
                }
                break;
            }
            case OpKind::DamagePerRivalSpellTrap: {
                int cards = 0;
                for (const auto &slot : players_[1 - owner].spell_trap_zones) cards += slot.has_value() ? 1 : 0;
                if (players_[1 - owner].field_zone.has_value()) ++cards;
                players_[1 - owner].life_points -= op.param * cards;
                check_life_points(1 - owner);
                break;
            }
            case OpKind::LockRivalPositions: {
                position_lock_[1 - owner] = 2;
                break;
            }
            case OpKind::SwapAtkDefAll: {
                for (auto &side : players_) {
                    for (auto &slot : side.monster_zones) {
                        if (!slot.has_value() || slot->face_down) continue;
                        const int atk = slot->props.atk(), def = slot->props.def();
                        slot->props.atk_stored = static_cast<std::uint16_t>(def / 10);
                        slot->props.def_stored = static_cast<std::uint16_t>(atk / 10);
                        slot->temp_atk += def - atk;  // the existing end-of-turn revert undoes it
                        slot->temp_def += atk - def;
                    }
                }
                break;
            }
            case OpKind::SkipNextDraw: {
                skip_next_draw_[op.target == EffectTarget::Opponent ? 1 - owner : owner] = true;
                break;
            }
            case OpKind::DealDamage: {
                for (int p2 = 0; p2 < 2; ++p2) {
                    const bool hit = op.target == EffectTarget::Both ||
                                     (op.target == EffectTarget::Opponent ? p2 != owner : p2 == owner);
                    if (!hit) continue;
                    players_[p2].life_points -= op.param;
                    check_life_points(p2);
                }
                break;
            }
            case OpKind::ShieldBattleDamageThisTurn: {
                battle_damage_shield_[owner] = true;
                break;
            }
            case OpKind::DestroyLowestAtkOpponentFaceUp: {
                // Fissure: face-up only, LOWEST atk, strict < keeps the
                // lowest zone on ties; no-op without a face-up monster.
                const int side = 1 - owner;
                int lowest = -1;
                if (effect_choice_ != 0) {
                    // Decoded original: player-chosen target (filter 0x5509f0);
                    // choice = 1 + rival zone, must be face-up.
                    lowest = effect_choice_ - 1;
                    if (lowest < 0 || lowest >= 5) lowest = -1;
                    else {
                        const auto &slot = players_[side].monster_zones[lowest];
                        if (!slot.has_value() || slot->face_down) lowest = -1;
                    }
                } else {
                    int lowest_atk = 0;
                    for (int z = 0; z < 5; ++z) {
                        const auto &slot = players_[side].monster_zones[z];
                        if (!slot.has_value() || slot->face_down) continue;
                        const int atk = slot->props.atk();
                        if (lowest < 0 || atk < lowest_atk) {
                            lowest_atk = atk;
                            lowest = z;
                        }
                    }
                }
                if (lowest >= 0) destroy_monster(side, lowest);
                break;
            }
            case OpKind::ReturnStrongestOpponentToHand: {
                // Same pick as above (strongest incl. set, ties to the
                // lowest zone); the card goes to its OWNER's hand (owner
                // == controller in this engine) and the zone simply
                // clears - a return is NOT a destruction, so no trigger.
                const int side = 1 - owner;
                int best = -1;
                int best_atk = -1;
                for (int z = 0; z < 5; ++z) {
                    const auto &slot = players_[side].monster_zones[z];
                    if (!slot.has_value()) continue;
                    const int atk = slot->props.atk();
                    if (atk > best_atk) {
                        best_atk = atk;
                        best = z;
                    }
                }
                if (best < 0) break;  // no monster: no-op
                return_monster_to_hand(side, best);
                break;
            }
            case OpKind::ReturnFirstSpellFromGyToHand: {
                // The effect controller's OWN graveyard, first SPELL-type
                // card (shared kind-discriminated implementation, T4b-5).
                return_first_gy_card_of_kind(players_[owner], false);
                break;
            }
            case OpKind::ReturnFirstTrapFromGyToHand: {
                // Same shared implementation, TRAP-type twin (Mask of
                // Darkness); see the helper for the exact semantics.
                return_first_gy_card_of_kind(players_[owner], true);
                break;
            }
            // --- T4b-4: era spell/trap ops (auto-resolving, see effects.hpp)
            case OpKind::TakeControlOfStrongestOpponentMonster: {
                // Strongest opposing monster (any position, lowest zone on
                // ties) to the controller's first free zone, flags cleared
                // so it can attack. No-op without a target or a free zone.
                const int side = 1 - owner;
                int best = -1;
                int best_atk = -1;
                if (effect_choice_ != 0) {
                    // The activator picked the monster (validated in
                    // activate_hand_spell): choice = 1 + opponent zone.
                    const int z = effect_choice_ - 1;
                    if (z >= 0 && z < 5 && players_[side].monster_zones[z].has_value()) {
                        best = z;
                    }
                } else {
                    for (int z = 0; z < 5; ++z) {
                        const auto &slot = players_[side].monster_zones[z];
                        if (!slot.has_value()) continue;
                        // param != 0: only face-up monsters of that type (Bagworm: Machine).
                        if (op.param != 0 && (slot->face_down || effective_race(*slot) != op.param)) continue;
                        const int atk = slot->props.atk();
                        if (atk > best_atk) {
                            best_atk = atk;
                            best = z;
                        }
                    }
                }
                int free_zone = -1;
                for (int z = 0; z < 5; ++z) {
                    if (zone_open(owner, z)) {
                        free_zone = z;
                        break;
                    }
                }
                if (best < 0 || free_zone < 0) break;
                take_control_of_monster(owner, side, best, free_zone);
                break;
            }
            case OpKind::TakeControlOtherOpponentMonster: {
                // D11: Magic-Arm Shield 990. The pending attacker (the zone
                // carried by the OnAttackDeclared window) is ineligible, as
                // are face-down monsters; the strongest remaining rival goes
                // to the controller's first empty zone. The original lets the
                // player choose; this port auto-picks, ties to lowest zone.
                const int side = 1 - owner;
                int skip_zone = -1;
                if (window_.open &&
                    window_.timing == EffectTiming::OnAttackDeclared &&
                    window_.attack_player == side) {
                    skip_zone = window_.attack_zone;
                }
                int best = -1;
                int best_atk = -1;
                for (int z = 0; z < 5; ++z) {
                    const auto &slot = players_[side].monster_zones[z];
                    if (!slot.has_value() || slot->face_down || z == skip_zone) continue;
                    const int atk = slot->props.atk();
                    if (atk > best_atk) {
                        best_atk = atk;
                        best = z;
                    }
                }
                int free_zone = -1;
                for (int z = 0; z < 5; ++z) {
                    if (zone_open(owner, z)) {
                        free_zone = z;
                        break;
                    }
                }
                if (best < 0 || free_zone < 0) break;
                take_control_of_monster(owner, side, best, free_zone);
                break;
            }
            case OpKind::DestroyOwnWeakestMonsters: {
                // T4 batch 5: the controller's N weakest bodies (any
                // position; strict < keeps the LOWEST zone on ties).
                if (effect_choice_ != 0 && choice_two_pronged_) {
                    // Chosen: 1 + a + 5 * b + 25 * c (validated by the caller).
                    const int code = effect_choice_ - 1;
                    const int a = code % 5;
                    const int b = (code / 5) % 5;
                    for (const int z : {a, b}) {
                        if (players_[owner].monster_zones[z].has_value()) {
                            destroy_monster(owner, z);
                        }
                    }
                    break;
                }
                for (int n = 0; n < static_cast<int>(op.param); ++n) {
                    int worst = -1;
                    int worst_atk = 0;
                    for (int z = 0; z < 5; ++z) {
                        const auto &slot = players_[owner].monster_zones[z];
                        if (!slot.has_value()) continue;
                        const int atk = slot->props.atk();
                        if (worst < 0 || atk < worst_atk) {
                            worst_atk = atk;
                            worst = z;
                        }
                    }
                    if (worst < 0) break;  // fewer bodies than asked
                    destroy_monster(owner, worst);  // normal funnel
                }
                break;
            }
            case OpKind::DestroyFirstOpponentSpell: {
                // De-Spell / Armed Ninja. Chosen: 1 + side * 5 + zone (side 0
                // = the controller's own row; validated by the caller). Not
                // chosen: the first Spell of the opponent's row, else of the
                // controller's own. A Spell goes to its graveyard; any other
                // card is flipped and set again, not activated.
                int side = -1;
                int zone = -1;
                if (effect_choice_ != 0) {
                    const int code = effect_choice_ - 1;
                    side = code >= 5 ? 1 - owner : owner;
                    zone = code % 5;
                } else {
                    for (int pass = 0; pass < 2 && zone < 0; ++pass) {
                        const int s2 = pass == 0 ? 1 - owner : owner;
                        for (int z = 0; z < 5; ++z) {
                            const auto &slot = players_[s2].spell_trap_zones[z];
                            if (slot.has_value() && (op.param == 1 ? slot->props.is_trap() : slot->props.is_spell())) {
                                side = s2;
                                zone = z;
                                break;
                            }
                        }
                    }
                }
                if (zone < 0) break;
                auto &slot = players_[side].spell_trap_zones[zone];
                if (!slot.has_value()) break;
                if ((op.param == 1 ? slot->props.is_trap() : slot->props.is_spell())) {
                    CardInstance gone = *slot;
                    slot.reset();
                    if (equip_card_destroyed(gone, side)) {
                        players_[side].graveyard.push_back(gone);
                    }
                    sweep_circles();
                } else {
                    slot->face_down = true;
                }
                break;
            }
            case OpKind::SpecialSummonFromDeckByAttribute:
            case OpKind::SpecialSummonSameNameFromDeck: {
                PlayerState &state = players_[owner];
                // The summon lands face-up in Attack Position (or face-down in
                // Defense for Nimble Momonga) like an effect summon.
                auto place = [&](std::vector<CardInstance>::iterator it, bool face_down) {
                    int zone = -1;
                    for (int z = 0; z < 5; ++z) {
                        if (zone_open(owner, z)) {
                            zone = z;
                            break;
                        }
                    }
                    if (zone < 0) return false;
                    CardInstance card = *it;
                    state.deck.erase(it);
                    card.face_down = face_down;
                    card.position = face_down ? Position::Defense : Position::Attack;
                    card.set_this_turn = face_down;
                    card.summoned_this_turn = true;
                    card.position_changed_this_turn = false;
                    card.attacked_this_turn = false;
                    card.special_summoned = true;
                    state.monster_zones[zone] = card;
                    if (!face_down) revived_zone = zone;
                    return true;
                };
                if (op.kind == OpKind::SpecialSummonFromDeckByAttribute) {
                    const int attribute = op.param / 1000;
                    const int limit = (op.param % 1000) * 10;
                    auto best = state.deck.end();
                    for (auto it = state.deck.begin(); it != state.deck.end(); ++it) {
                        if (!it->props.is_monster() || it->props.attribute_raw != attribute ||
                            it->props.atk() > limit) {
                            continue;
                        }
                        if (best == state.deck.end() || it->props.atk() > best->props.atk()) best = it;
                    }
                    if (best != state.deck.end()) place(best, false);
                } else {
                    while (true) {
                        auto same = std::find_if(state.deck.begin(), state.deck.end(),
                                                 [&](const CardInstance &c) {
                                                     return c.id == effect_source_id_;
                                                 });
                        if (same == state.deck.end() || !place(same, (op.param & 1) != 0)) break;
                        if ((op.param & 2) != 0) break;  // Bubonic Vermin: only 1 copy
                    }
                }
                break;
            }
            case OpKind::OfferOwnMonsters: {
                std::vector<int> zones;
                if (effect_choice_ != 0) {
                    const std::uint32_t mask = static_cast<std::uint32_t>(effect_choice_ - 1);
                    for (int z = 0; z < 5; ++z) {
                        if ((mask & (1u << z)) != 0 && players_[owner].monster_zones[z].has_value()) {
                            zones.push_back(z);
                        }
                    }
                } else {
                    std::vector<int> present;
                    for (int z = 0; z < 5; ++z) {
                        if (players_[owner].monster_zones[z].has_value()) present.push_back(z);
                    }
                    std::stable_sort(present.begin(), present.end(), [&](int a, int b) {
                        return players_[owner].monster_zones[a]->props.atk() <
                               players_[owner].monster_zones[b]->props.atk();
                    });
                    for (int i = 0; i < op.param && i < static_cast<int>(present.size()); ++i) {
                        zones.push_back(present[static_cast<std::size_t>(i)]);
                    }
                }
                last_offered_atk_ = 0;
                for (const int z : zones) {
                    last_offered_atk_ += players_[owner].monster_zones[z]->props.atk();
                    offer_tribute(owner, z);
                }
                sweep_circles();
                break;
            }
            case OpKind::OfferBothSidesOneMonster: {
                // Card 1059 (L47): both sides tribute ONE monster. The port's
                // human is always the activator and picks one own zone with the
                // OfferOwnMonsters-style mask; choice 0 takes the first own
                // monster. The opponent's monster is auto-picked (strongest,
                // first zone on ties) — a documented simplification of the
                // EXE's kind-0xf0 opponent chooser. Both go to the graveyard;
                // the opponent's move reuses destroy_monster so any
                // OnDestroyedSelf trigger queues through the normal funnel.
                const int other = 1 - owner;
                int own_zone = -1;
                if (effect_choice_ != 0) {
                    const std::uint32_t mask = static_cast<std::uint32_t>(effect_choice_ - 1);
                    for (int z = 0; z < 5; ++z) {
                        if ((mask & (1u << z)) != 0 && players_[owner].monster_zones[z].has_value()) {
                            own_zone = z;
                            break;
                        }
                    }
                } else {
                    for (int z = 0; z < 5; ++z) {
                        if (players_[owner].monster_zones[z].has_value()) {
                            own_zone = z;
                            break;
                        }
                    }
                }
                if (own_zone >= 0) offer_tribute(owner, own_zone);
                int opp_zone = -1;
                int best_atk = -1;
                for (int z = 0; z < 5; ++z) {
                    const auto &slot = players_[other].monster_zones[z];
                    if (slot.has_value() && slot->props.atk() > best_atk) {
                        best_atk = slot->props.atk();
                        opp_zone = z;
                    }
                }
                if (opp_zone >= 0) destroy_monster(other, opp_zone);
                sweep_circles();
                break;
            }
            case OpKind::PutDeckCardOnTop: {
                // Card 170 (L52): move one of the controller's top <=5 deck
                // cards to the top (deck.front()). choice = 1 + index among
                // those cards; 0 is a no-op (the first one is already on top).
                // An out-of-range index is a no-op and nothing else changes.
                if (effect_choice_ <= 0) break;
                PlayerState &state = players_[owner];
                const std::size_t index = static_cast<std::size_t>(effect_choice_ - 1);
                if (index >= std::min<std::size_t>(5, state.deck.size())) break;
                CardInstance chosen = state.deck[index];
                state.deck.erase(state.deck.begin() + static_cast<long>(index));
                state.deck.insert(state.deck.begin(), chosen);
                break;
            }
            case OpKind::MillTopDeckCards: {
                // D11 (L90) Needle Worm 561: 0x54f4c0(side, 5, 1) sends the
                // top cards of the named deck to that owner's graveyard. Deck
                // front = top, the same orientation draw_or_lose uses. No
                // draw-out loss here: the next failed draw handles it.
                const int side = op.target == EffectTarget::Self ? owner : 1 - owner;
                PlayerState &state = players_[side];
                for (std::int16_t i = 0; i < op.param && !state.deck.empty(); ++i) {
                    CardInstance milled = state.deck.front();
                    state.deck.erase(state.deck.begin());
                    strip_temp_bonus(milled);
                    clear_field_marks(milled);
                    const int grave_owner = milled.original_owner >= 0 ? milled.original_owner : side;
                    milled.original_owner = -1;
                    players_[grave_owner].graveyard.push_back(milled);
                }
                break;
            }
            case OpKind::DestroyOpponentLevel4FaceUp: {                // D11 (L90) 4-Starred Ladybug of Doom 1338: exactly level 4,
                // face-up, non-spell/trap (0x561500 skips type codes
                // 0x15..0x18), opponent's side only.
                const int side = 1 - owner;
                for (int z = 0; z < 5; ++z) {
                    const auto &slot = players_[side].monster_zones[z];
                    if (!slot.has_value() || slot->face_down) continue;
                    const std::uint8_t type = effective_race(*slot);
                    if (type >= 0x15 && type <= 0x18) continue;
                    if (slot->props.level != 4) continue;
                    destroy_monster(side, z);
                }
                break;
            }
            case OpKind::DestroyAllFaceUpOfRace:
                // D11 (L91): the shared 0x557f60 sweep. `param` = race code;
                // both fields, face-up only, with the 0x550660 filter.
                sweep_face_up_board(op.param, false);
                break;
            case OpKind::DestroyAllEquippedMonsters:
                // D11 (L91): Eternal Rest 655 — the same sweep but the filter
                // asks for an attached Equip Card instead of a race.
                sweep_face_up_board(0, true);
                break;
            case OpKind::LockOpponentMonster: {
                const int side = 1 - owner;
                int best = effect_choice_ != 0 ? effect_choice_ - 1 : -1;
                int best_atk = -1;
                for (int z = 0; z < 5 && best < 0; ++z) {
                    const auto &slot = players_[side].monster_zones[z];
                    if (slot.has_value() && slot->props.atk() > best_atk) {
                        best_atk = slot->props.atk();
                        best = z;
                    }
                }
                if (best >= 0) apply_monster_lock(owner, side, best);
                break;
            }
            case OpKind::DiscardEachOtherHand: {
                // D12: the answering player (choice_player_) names the card of
                // the OTHER hand with `choice = 1 + victimHandIndex`; the other
                // chooser keeps the original's automatic/random pick. This is
                // the same shape as the Jammer hand-discard choice.
                const std::size_t picked = effect_choice_ > 0
                                               ? static_cast<std::size_t>(effect_choice_ - 1)
                                               : 0;
                for (int turn = 0; turn < 2; ++turn) {
                    const int chooser = turn == 0 ? owner : 1 - owner;
                    const int victim = 1 - chooser;
                    PlayerState &target = players_[victim];
                    if (players_[chooser].hand.empty() || target.hand.empty()) continue;
                    std::size_t index;
                    if (effect_choice_ != 0 && chooser == choice_player_ &&
                        picked < target.hand.size()) {
                        index = picked;
                    } else {
                        std::uniform_int_distribution<std::size_t> pick(0, target.hand.size() - 1);
                        index = pick(rng_);
                    }
                    target.graveyard.push_back(target.hand[index]);
                    target.hand.erase(target.hand.begin() + static_cast<long>(index));
                    thorn_discard(victim, 1);
                }
                break;
            }
            case OpKind::ReviveBothGraveyards: {
                // The turn player first, then the other one; each takes a
                // Graveyard monster while a zone is free. D12: only the
                // answering player uses the picked index + position; the
                // other side keeps its strongest/Attack auto-pick.
                const int code = effect_choice_ - 1;
                for (int turn = 0; turn < 2; ++turn) {
                    const int side = turn == 0 ? current_ : 1 - current_;
                    PlayerState &state = players_[side];
                    const bool chosen = effect_choice_ != 0 && side == choice_player_;
                    auto best = state.graveyard.end();
                    if (chosen) {
                        const std::size_t index = static_cast<std::size_t>(code >> 2);
                        if (index < state.graveyard.size() &&
                            state.graveyard[index].props.is_monster()) {
                            best = state.graveyard.begin() + static_cast<long>(index);
                        }
                    } else {
                        for (auto it = state.graveyard.begin(); it != state.graveyard.end(); ++it) {
                            if (!it->props.is_monster()) continue;
                            if (best == state.graveyard.end() || it->props.atk() > best->props.atk()) best = it;
                        }
                    }
                    int zone = -1;
                    for (int z = 0; z < 5 && zone < 0; ++z) {
                        if (zone_open(side, z)) zone = z;
                    }
                    if (best == state.graveyard.end() || zone < 0) continue;
                    CardInstance revived = *best;
                    state.graveyard.erase(best);
                    revived.face_down = false;
                    revived.position = chosen && (code & 1) != 0 ? Position::Defense
                                                                 : Position::Attack;
                    revived.set_this_turn = false;
                    revived.summoned_this_turn = true;
                    revived.position_changed_this_turn = false;
                    revived.attacked_this_turn = false;
                    revived.special_summoned = true;
                    state.monster_zones[zone] = revived;
                }
                recompute_terrain();
                break;
            }
            case OpKind::BoostSelfOnFlip: {
                if (effect_zone_ < 0 || !players_[owner].monster_zones[effect_zone_].has_value()) break;
                players_[owner].monster_zones[effect_zone_]->flip_boosted = true;
                recompute_terrain();
                break;
            }
            case OpKind::DoubleOwnAtk: {
                if (effect_zone_ < 0 || !players_[owner].monster_zones[effect_zone_].has_value()) break;
                players_[owner].monster_zones[effect_zone_]->effect_used_this_turn = true;
                recompute_terrain();
                break;
            }
            case OpKind::EquipRivalMonster: {
                if (effect_zone_ < 0) break;
                auto &source = players_[owner].monster_zones[effect_zone_];
                if (!source.has_value() || source->face_down || source->effect_used_this_turn ||
                    held_of(owner, effect_zone_) != nullptr) {
                    break;
                }
                const int side = 1 - owner;
                int zone = effect_choice_ != 0 ? effect_choice_ - 1 : -1;
                for (int z = 0; z < 5 && zone < 0; ++z) {
                    if (players_[side].monster_zones[z].has_value()) zone = z;
                }
                if (zone < 0 || zone >= 5 || !players_[side].monster_zones[zone].has_value()) break;
                CardInstance taken = *players_[side].monster_zones[zone];
                strip_temp_bonus(taken);
                // Its printed points: undo the equips and the terrain that were on it.
                taken.props.atk_stored = static_cast<std::uint16_t>(std::max(
                    0, static_cast<int>(taken.props.atk_stored) - (taken.equip_atk + taken.terrain_atk) / 10));
                taken.props.def_stored = static_cast<std::uint16_t>(std::max(
                    0, static_cast<int>(taken.props.def_stored) - (taken.equip_def + taken.terrain_def) / 10));
                taken.equip_atk = taken.equip_def = taken.terrain_atk = taken.terrain_def = 0;
                const int taken_owner = taken.original_owner >= 0 ? taken.original_owner : side;
                taken.original_owner = -1;
                players_[side].monster_zones[zone].reset();
                held_.push_back({owner, effect_zone_, source->id, taken_owner, taken});
                source->effect_used_this_turn = true;
                sweep_circles();  // equips of the taken monster leave; stats are recomputed
                break;
            }
            case OpKind::EquipSelfAsHeldMonster: {
                // D11 (L81) APPROXIMATION: the activated card itself is taken
                // from the hand and stored on the strongest FACE-UP monster of
                // EITHER field (own side first; strictly greater ATK wins, so
                // the lowest zone breaks ties). The original lets the player
                // choose; chooser internals 0x57a060/0x579890 are only partial.
                // NO stat copy, NO damage reflection, NO destruction
                // redirection (all undecoded): relinquished_style = false.
                if (pending_held_card_.id == 0) break;  // defensive
                int host_side = -1;
                int host_zone = -1;
                int best_atk = -1;
                for (int side : {owner, 1 - owner}) {
                    for (int z = 0; z < 5; ++z) {
                        const auto &slot = players_[side].monster_zones[z];
                        if (!slot.has_value() || slot->face_down) continue;
                        const int atk = slot->props.atk();
                        if (best_atk < 0 || atk > best_atk) {
                            best_atk = atk;
                            host_side = side;
                            host_zone = z;
                        }
                    }
                }
                if (host_side < 0) break;  // the requirement normally prevents this
                CardInstance held = pending_held_card_;
                pending_held_card_ = CardInstance{};
                clear_field_marks(held);
                held.face_down = false;
                held.original_owner = -1;
                // The free S/T zone is a precondition only; the card lives in
                // held_ and does not occupy a zone in this approximation.
                held_.push_back({host_side, host_zone,
                                 players_[host_side].monster_zones[host_zone]->id,
                                 owner, held, false});
                break;
            }
            case OpKind::MoveEquipToMonster: {
                // FUN_0055c080 (0x55c080-0x55c17e): rebind the auto-picked
                // equip's bound_side/bound_zone to the DIFFERENT host named by
                // effect_choice_, then recompute. Only that one equip moves:
                // rebind_equips() would rebind every equip on the old host.
                EquipMovePlan move;
                if (!equip_move_plan(*this, owner, effect_choice_, move)) break;
                auto &equip = players_[owner].spell_trap_zones[move.st_zone];
                equip->bound_side = move.new_side;
                equip->bound_zone = move.new_zone;
                recompute_equips();
                break;
            }
            case OpKind::CoinEffect: {
                auto &source = players_[owner].monster_zones[effect_zone_ < 0 ? 0 : effect_zone_];
                if (effect_zone_ < 0 || !source.has_value() || source->effect_used_this_turn) break;
                source->effect_used_this_turn = true;
                const std::uint16_t source_id = source->id;
                const int source_zone = effect_zone_;
                if (op.param == 3) {
                    // Barrel Dragon: three tosses, no call; 2 Heads destroy a rival monster.
                    int heads = 0;
                    for (int i = 0; i < 3; ++i) heads += toss_coin(owner, source_id, -1) == 0 ? 1 : 0;
                    if (heads >= 2) {
                        int best = -1;
                        for (int z = 0; z < 5; ++z) {
                            const auto &slot = players_[1 - owner].monster_zones[z];
                            if (slot.has_value() && (best < 0 || slot->props.atk() >
                                                                     players_[1 - owner].monster_zones[best]->props.atk())) {
                                best = z;
                            }
                        }
                        if (best >= 0) destroy_monster(1 - owner, best);
                    }
                    break;
                }
                // Time Wizard / Goddess of Whim: the player calls Heads or Tails.
                int call = effect_choice_ - 1;
                if (call < 0) {
                    std::uniform_int_distribution<int> pick(0, 1);
                    call = pick(rng_);
                }
                const bool right = toss_coin(owner, source_id, call) == call;
                if (op.param == 1) {
                    if (right) {
                        for (int z = 0; z < 5; ++z) {
                            if (players_[1 - owner].monster_zones[z].has_value()) destroy_monster(1 - owner, z);
                        }
                    } else {
                        int total = 0;
                        for (int z = 0; z < 5; ++z) {
                            if (!players_[owner].monster_zones[z].has_value()) continue;
                            total += players_[owner].monster_zones[z]->props.atk();
                            destroy_monster(owner, z);
                        }
                        players_[owner].life_points -= total / 2;
                        check_life_points(owner);
                    }
                } else if (op.param == 2) {
                    auto &whim = players_[owner].monster_zones[source_zone];
                    if (whim.has_value()) {
                        const int atk = whim->props.atk();
                        const int bonus = right ? atk : -(atk / 2);
                        whim->props.atk_stored = static_cast<std::uint16_t>(
                            std::max(0, static_cast<int>(whim->props.atk_stored) + bonus / 10));
                        whim->temp_atk += bonus;  // undone at the end of the turn
                    }
                }
                break;
            }
            case OpKind::ChangeRivalPosition: {
                const int side = 1 - owner;
                int zone = effect_choice_ != 0 ? effect_choice_ - 1 : -1;
                for (int z = 0; z < 5 && zone < 0; ++z) {
                    const auto &slot = players_[side].monster_zones[z];
                    if (slot.has_value() && !slot->face_down) zone = z;
                }
                if (zone < 0 || zone >= 5) break;
                auto &target = players_[side].monster_zones[zone];
                if (!target.has_value() || target->face_down) break;
                target->position = target->position == Position::Attack ? Position::Defense : Position::Attack;
                recompute_terrain();  // Chorus of Sanctuary depends on the position
                break;
            }
            case OpKind::RescueBattleDead: {
                PlayerState &state = players_[owner];
                if (effect_zone_ < 0 || !state.monster_zones[effect_zone_].has_value()) break;
                // The monster to bring back: the one the player picked from the list of
                // those destroyed in battle this turn (0 = the last).
                const std::vector<std::uint16_t> candidates = rescue_candidates(owner);
                if (candidates.empty()) break;
                const std::size_t pick =
                    effect_choice_ != 0 && static_cast<std::size_t>(effect_choice_) <= candidates.size()
                        ? static_cast<std::size_t>(effect_choice_ - 1)
                        : candidates.size() - 1;
                const std::uint16_t wanted = candidates[pick];
                auto grave = std::find_if(state.graveyard.begin(), state.graveyard.end(),
                                          [&](const CardInstance &c) { return c.id == wanted; });
                if (grave == state.graveyard.end()) break;
                CardInstance rescued = *grave;
                state.graveyard.erase(grave);
                // The cost: the source goes to the graveyard.
                CardInstance source = *state.monster_zones[effect_zone_];
                strip_temp_bonus(source);
                const int source_owner = source.original_owner >= 0 ? source.original_owner : owner;
                source.original_owner = -1;
                players_[source_owner].graveyard.push_back(source);
                state.monster_zones[effect_zone_].reset();
                if (op.param == 0) {
                    state.hand.push_back(rescued);
                } else if (op.param == 1) {
                    state.deck.insert(state.deck.begin(), rescued);  // front = top
                } else {
                    state.deck.push_back(rescued);
                }
                sweep_circles();
                break;
            }
            case OpKind::DealDamageHalfOfferedAtk: {
                const int target = 1 - owner;
                players_[target].life_points -= last_offered_atk_ / 2;
                check_life_points(target);
                break;
            }
            case OpKind::SearchDeckByKind: {
                PlayerState &state = players_[owner];
                auto it = std::find_if(state.deck.begin(), state.deck.end(), [&](const CardInstance &c) {
                    if (op.param == 1) return find_ritual(c.id) != nullptr;
                    return c.props.is_monster() && c.props.sub_type == SubType::Ritual;
                });
                if (it == state.deck.end()) break;
                state.hand.push_back(*it);
                state.deck.erase(it);
                break;
            }
            case OpKind::BoostOwnMonsterAtk:
            case OpKind::BoostOwnMonsterDef: {
                int zone = -1;
                if (effect_choice_ != 0) {
                    zone = effect_choice_ - 1;
                } else {
                    int best = -1;
                    for (int z = 0; z < 5; ++z) {
                        const auto &slot = players_[owner].monster_zones[z];
                        if (slot.has_value() && slot->props.atk() > best) {
                            best = slot->props.atk();
                            zone = z;
                        }
                    }
                }
                if (zone < 0 || zone >= 5) break;
                auto &slot = players_[owner].monster_zones[zone];
                if (!slot.has_value()) break;
                if (op.kind == OpKind::BoostOwnMonsterAtk) {
                    slot->props.atk_stored = static_cast<std::uint16_t>(
                        slot->props.atk_stored + op.param / 10);
                    slot->temp_atk += op.param;
                } else {
                    slot->props.def_stored = static_cast<std::uint16_t>(
                        slot->props.def_stored + op.param / 10);
                    slot->temp_def += op.param;
                }
                break;
            }
            case OpKind::ReturnAttackerToHand:
                break;  // resolved by battle_after_flip once damage is done
            case OpKind::LockAttackerWhileFaceUp: {
                const int p = window_.attack_player;
                const int z = window_.attack_zone;
                if (window_.open && p >= 0 && z >= 0 &&
                    players_[p].monster_zones[z].has_value()) {
                    players_[p].monster_zones[z]->circle_locked = true;
                }
                break;
            }
            case OpKind::RevealAllFaceDown:
                break;  // information only: no state change
            case OpKind::RevealRivalFaceDown:
                // Information only: no state change; the UI lists the rival's face-down cards.
                log_activation(owner, 0, ActivationKind::Reveal, -1);
                break;
            case OpKind::FlipAllFaceDownMonsters: {
                if (op.param == 1) {
                    flip_face_down_monsters(1 << (1 - owner), true);
                }
                break;
            }
            case OpKind::DestroyFaceUpTrap: {
                int side = -1;
                int zone = -1;
                if (effect_choice_ != 0) {
                    const int code = effect_choice_ - 1;
                    side = code >= 5 ? 1 - owner : owner;
                    zone = code % 5;
                } else {
                    for (int pass = 0; pass < 2 && zone < 0; ++pass) {
                        const int s2 = pass == 0 ? 1 - owner : owner;
                        for (int z = 0; z < 5; ++z) {
                            const auto &slot = players_[s2].spell_trap_zones[z];
                            if (slot.has_value() && !slot->face_down && slot->props.is_trap()) {
                                side = s2;
                                zone = z;
                                break;
                            }
                        }
                    }
                }
                if (zone < 0) break;
                auto &slot = players_[side].spell_trap_zones[zone];
                if (!slot.has_value() || slot->face_down || !slot->props.is_trap()) break;
                CardInstance gone = *slot;
                slot.reset();
                if (equip_card_destroyed(gone, side)) {
                    players_[side].graveyard.push_back(gone);
                }
                sweep_circles();
                break;
            }
            case OpKind::ReturnAllSpellTrapsToHand: {
                // Both rows go back to their OWNERS' hands, flags cleared.
                for (int p = 0; p < 2; ++p) {
                    for (int z = 0; z < 5; ++z) {
                        auto &slot = players_[p].spell_trap_zones[z];
                        if (!slot.has_value()) continue;
                        CardInstance card = *slot;
                        card.face_down = false;
                        card.set_this_turn = false;
                        // Detached: a returned equip releases its host. The
                        // monster is NOT destroyed - only a DESTROYED equip
                        // runs its going-to-graveyard cases.
                        card.bind_kind = 0;
                        card.bound_side = card.bound_zone = -1;
                        players_[p].hand.push_back(card);
                        slot.reset();
                    }
                }
                sweep_circles();  // Snatch Steal: the stolen monster goes back
                break;
            }
            case OpKind::ReturnGraveyardMonstersToHand: {
                // Up to param Normal monsters with ATK <= 1500, in
                // graveyard order, from the controller's own graveyard.
                PlayerState &state = players_[owner];
                int taken = 0;
                for (auto it = state.graveyard.begin();
                     it != state.graveyard.end() && taken < static_cast<int>(op.param);) {
                    if (it->props.is_monster() &&
                        it->props.sub_type == SubType::Normal &&
                        it->props.atk() <= 1500) {
                        state.hand.push_back(*it);
                        it = state.graveyard.erase(it);
                        ++taken;
                    } else {
                        ++it;
                    }
                }
                break;
            }
            case OpKind::DestroyAllSpellTraps: {
                // BOTH spell/trap rows wiped to their OWNERS' graveyards
                // (owner == controller in this engine; the activator's
                // own set cards die too, the real Heavy Storm text). The
                // activated spell is already off the field (removed from
                // the hand before resolution), so nothing can double-
                // destroy it. Spell/trap destruction NEVER opens a
                // window (self-triggers are MONSTER timing only).
                for (int p = 0; p < 2; ++p) {
                    for (int z = 0; z < 5; ++z) {
                        auto &slot = players_[p].spell_trap_zones[z];
                        if (!slot.has_value()) continue;
                        CardInstance gone = *slot;
                        slot.reset();
                        if (equip_card_destroyed(gone, p)) {
                            players_[p].graveyard.push_back(gone);
                        }
                    }
                }
                sweep_circles();  // a destroyed Snatch Steal releases its monster
                break;
            }
            case OpKind::DestroyOwnStrongestAndBurnBoth: {
                // The effect CONTROLLER's own strongest monster (any
                // position, ties break to the LOWEST zone - same pick as
                // the T4b-3 strongest ops) dies through the normal
                // funnel (OnDestroyedSelf triggers queue normally), then
                // BOTH players lose its REAL atk READ AT RESOLUTION.
                // No-op with an empty own field: nothing is destroyed
                // and NO burn happens (the AI pre-checks this so the
                // no-op never wastes its trap).
                PlayerState &self = players_[owner];
                int best = -1;
                int best_atk = -1;
                for (int z = 0; z < 5; ++z) {
                    const auto &slot = self.monster_zones[z];
                    if (!slot.has_value()) continue;
                    const int atk = slot->props.atk();
                    if (atk > best_atk) {
                        best_atk = atk;
                        best = z;
                    }
                }
                if (best < 0) break;  // no monster: clean no-op
                destroy_monster(owner, best);
                // The burn is one atomic step: both LPs drop, then the
                // loss check runs (controller first - a simultaneous 0
                // ends with the opponent winning: no draws in this
                // engine; documented).
                self.life_points -= best_atk;
                check_life_points(owner);
                if (!over_) {
                    players_[1 - owner].life_points -= best_atk;
                    check_life_points(1 - owner);
                }
                break;
            }
            case OpKind::DestroyRandomSetSpellTrap: {
                // The OPPONENT's spell/trap zones holding a FACE-DOWN
                // card: ONE is picked uniformly at random with the
                // Duel's own RNG and moves to its owner's graveyard.
                // NOT the monster destruction funnel - spell/trap cards
                // never trigger. No-op when nothing is set (the real
                // Mystical Space Typhoon can also hit face-up cards;
                // every st card in this engine is face-down today).
                const int side = 1 - owner;
                std::vector<int> candidates;
                for (int z = 0; z < 5; ++z) {
                    const auto &slot = players_[side].spell_trap_zones[z];
                    if (slot.has_value() && slot->face_down) {
                        candidates.push_back(z);
                    }
                }
                if (candidates.empty()) break;  // nothing set: no-op
                std::uniform_int_distribution<std::size_t> pick(
                    0, candidates.size() - 1);
                auto &slot = players_[side].spell_trap_zones[candidates[pick(rng_)]];
                players_[side].graveyard.push_back(*slot);
                slot.reset();
                break;
            }
            // --- T4b-5: pending-attack cancel + batch-3 ops ---
            case OpKind::CancelPendingAttack: {
                // Marks the STILL-PENDING attack for cancellation;
                // activate_set_trap consumes (and clears) the flag when it
                // closes the attack window, skipping the resume and pinning
                // attacked_this_turn on an intact attacker. Only
                // meaningful during an OnAttackDeclared trap activation
                // (the only resolution in which it is ever set by the
                // builtin table); attack() defensively clears a stray set
                // when the next window opens.
                pending_attack_cancelled_ = true;
                break;
            }
            case OpKind::BurnAttackerOwner: {
                // Magic Cylinder: the PENDING attacker's controller loses
                // LP equal to the attacking monster's real ATK read at
                // resolution. Window context (the same source
                // DestroySummonedMonster uses); no-op outside an attack
                // window or with an empty attacker slot.
                const int p = window_.attack_player;
                const int z = window_.attack_zone;
                if (p < 0 || z < 0 || !players_[p].monster_zones[z].has_value()) {
                    break;
                }
                const int atk = players_[p].monster_zones[z]->props.atk();
                players_[p].life_points -= atk;
                check_life_points(p);
                break;
            }
            case OpKind::DestroyOpponentSpellTraps: {
                // Harpie's Feather Duster: the effect CONTROLLER's
                // OPPONENT's spell/trap row only - every card moves to its
                // OWNER's graveyard and our own row survives (the real card
                // text; Heavy Storm's both-sides op does not substitute).
                // No window (spell/trap destruction never triggers).
                const int side = 1 - owner;
                for (int z = 0; z < 5; ++z) {
                    auto &slot = players_[side].spell_trap_zones[z];
                    if (!slot.has_value()) continue;
                    CardInstance gone = *slot;
                    slot.reset();
                    if (equip_card_destroyed(gone, side)) {
                        players_[side].graveyard.push_back(gone);
                    }
                }
                sweep_circles();
                break;
            }
        }
    }
    // The ops that take cards out of the Deck end with the Deck being shuffled in the original.
    if (!over_) {
        for (const Operation &op : effect.ops) {
            if (op.kind == OpKind::SearchDeckById || op.kind == OpKind::SearchDeckByMaxAtk ||
                op.kind == OpKind::SearchDeckByKind || op.kind == OpKind::SpecialSummonFromDeckByAttribute ||
                op.kind == OpKind::SpecialSummonSameNameFromDeck) {
                shuffle_after_effect(owner);
                break;
            }
        }
    }
    // An effect may have moved MONSTERS around (a revive, a stolen monster, a
    // destruction) or changed the LIFE POINTS, and both feed the dynamic
    // equips: United We Stand and Mage Power count the field, Megamorph the LP.
    // Rebuilding is idempotent, and the ops that changed LP already did it.
    if (!over_) recompute_equips();
    for (int side = 0; side < 2; ++side) {
        const auto &before = side == 0 ? before0 : before1;
        if (before.empty()) continue;
        if (std::find(before.begin(), before.end(), 1528) == before.end()) continue;
        const auto after = destiny_ids(players_[side]);
        if (after.empty() || after.size() >= before.size()) continue;
        for (int z = 0; z < 5; ++z) {
            auto &slot = players_[side].spell_trap_zones[z];
            if (!slot.has_value()) continue;
            const auto id = slot->id;
            if (id != 1528 && (id < 1541 || id > 1544)) continue;
            CardInstance gone = *slot;
            players_[side].graveyard.push_back(gone);
            slot.reset();
        }
    }
    for (const PlayerState &side : players_) {  // a removed Snatch Steal releases the monster it held
        for (const auto &slot : side.monster_zones) {
            if (slot.has_value() && slot->snatched) {
                sweep_circles();
                return revived_zone;
            }
        }
    }
    return revived_zone;
}

bool Duel::ceasefire_ready() const {
    // FUN_00554010 (the Ceasefire activation precondition in Yugi_Pc.exe) returns 1 only when a
    // monster on either side is FACE-DOWN: it needs a non-zero zone id AND (flags & 2) == 0, where
    // bit 2 of the zone flags marks FACE-UP (see FUN_005431f0), so a cleared bit is face-down. A
    // field of only face-up monsters cannot activate Ceasefire.
    for (const auto &side : players_) {
        for (const auto &slot : side.monster_zones) {
            if (slot.has_value() && slot->face_down) return true;
        }
    }
    return false;
}

void Duel::flip_face_down_monsters(int sides, bool trigger_effects) {
    for (int side = 0; side < 2; ++side) {
        if ((sides & (1 << side)) == 0) continue;
        for (int z = 0; z < 5; ++z) {
            auto &slot = players_[side].monster_zones[z];
            if (!slot.has_value() || !slot->face_down) continue;
            slot->face_down = false;
            slot->flipped_up = true;
            recompute_terrain();
            if (!trigger_effects || effects_ == nullptr) continue;
            const CardEffect *effect = effects_->find(slot->id);
            if (effect == nullptr || effect->timing != EffectTiming::OnFlipSelf) continue;
            log_activation(side, slot->id, ActivationKind::Flip, z);
            effect_zone_ = z;
            effect_source_id_ = slot->id;
            resolve_effect(side, *effect);
            effect_zone_ = -1;
            effect_source_id_ = 0;
        }
    }
}

bool Duel::gamble_ready(int player) const {
    return players_[1 - player].hand.size() >= 6 && players_[player].hand.size() <= 2;
}

void Duel::resolve_gamble(int player) {
    std::uniform_int_distribution<int> pick(0, 1);
    const int call = pick(rng_);
    if (toss_coin(player, 1303, call) == call) {
        while (players_[player].hand.size() < 5 && !over_) draw_or_lose(player);  // draw until 5 cards
    } else {
        skip_next_turn_[player] = true;  // skip your next turn
    }
}

int Duel::toss_coin(int owner, std::uint16_t source_id, int call) {
    int result;
    if (!forced_coins_.empty()) {
        result = forced_coins_.front() & 1;
        forced_coins_.erase(forced_coins_.begin());
    } else {
        std::uniform_int_distribution<int> pick(0, 1);
        result = pick(rng_);
    }
    // zone = result (0 Heads, 1 Tails) + 2 when the call was right (call < 0: no call, Barrel Dragon).
    log_activation(owner, source_id, ActivationKind::Coin, result + ((call >= 0 && call == result) ? 2 : 0));
    return result;
}

void Duel::shuffle_after_effect(int player) {
    PlayerState &state = players_[player];
    if (state.deck.size() < 2) return;
    if (config_.shuffle_decks) std::shuffle(state.deck.begin(), state.deck.end(), rng_);
    log_activation(player, 0, ActivationKind::Shuffle, -1);
}

ActionError Duel::activate_hand_spell(std::size_t hand_index, int choice, int option) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    if (spells_negated()) return ActionError::NoEffect; // D11 (L98): Imperial Order
    PlayerState &state = players_[current_];
    if (hand_index >= state.hand.size()) return ActionError::HandIndexOutOfRange;
    const CardInstance card = state.hand[hand_index];
    if (const SpiritRule *spirit = find_spirit(card.id)) {
        // Special Summon by removing from play 1 monster of the spirit's Attribute from the
        // own Graveyard (`choice` = 1 + its position among those, 0 = the first).
        const std::vector<std::size_t> pool = spirit_pool(state, *spirit);
        if (pool.empty()) return ActionError::NoEffect;
        int free_zone = -1;
        for (int z = 0; z < 5 && free_zone < 0; ++z) {
            if (zone_open(current_, z)) free_zone = z;
        }
        if (free_zone < 0) return ActionError::ZoneFull;
        if (choice < 0 || static_cast<std::size_t>(choice) > pool.size()) return ActionError::InvalidTarget;
        const std::size_t removed = pool[choice == 0 ? 0 : static_cast<std::size_t>(choice - 1)];
        if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
        log_activation(current_, card.id, ActivationKind::Spell, -1);
        state.banished.push_back(state.graveyard[removed]);
        state.graveyard.erase(state.graveyard.begin() + static_cast<long>(removed));  // removed from play
        state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
        CardInstance placed = card;
        placed.face_down = false;
        placed.position = Position::Attack;
        placed.set_this_turn = false;
        placed.summoned_this_turn = true;
        placed.position_changed_this_turn = false;
        placed.attacked_this_turn = false;
        placed.special_summoned = true;  // the shine of an effect summon
        state.monster_zones[free_zone] = placed;
        recompute_terrain();
        maybe_open_summon_window(current_, free_zone);
        open_next_self_trigger();
        return ActionError::None;
    }
    // D11 (L81): Beast of Gilfer 1242 is a MONSTER whose Ignition effect is
    // activated from the HAND — the ports have no Graveyard-activation
    // primitive (the original activates it from its controller's Graveyard).
    // This reuses the existing hand "activate" action and its cost/requirement
    // gates; it does NOT add a new UI action. The exact hand instance is saved
    // because the engine has no runtime catalog lookup to rebuild its props.
    const CardEffect *hand_effect = effects_ != nullptr ? effects_->find(card.id) : nullptr;
    if (hand_effect != nullptr && hand_effect->timing == EffectTiming::Ignition &&
        !hand_effect->ops.empty() &&
        hand_effect->ops.front().kind == OpKind::EquipSelfAsHeldMonster) {
        if (!requirement_met(current_, hand_effect->requirement)) return ActionError::NoEffect;
        if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
        pending_held_card_ = card;
        state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
        log_activation(current_, card.id, ActivationKind::Spell, -1);
        effect_choice_ = 0;
        effect_zone_ = -1;
        choice_player_ = -1;
        resolve_effect(current_, *hand_effect);
        if (pending_held_card_.id != 0) {
            // Defensive: no legal host survived the requirement check; the
            // card is wasted exactly like a spell whose effect finds no target.
            state.graveyard.push_back(pending_held_card_);
            pending_held_card_ = CardInstance{};
        }
        open_next_self_trigger();
        return ActionError::None;
    }
    // A MONSTER that the original's equip pipeline accepts (Cocoon of
    // Evolution 71: row 7 uses the shared equip step and filter) is played
    // from the hand as an Equip, so it may continue to the equip branch below.
    // Traps never take this path (they are Set first: activate_set_trap).
    const bool monster_equip =
        card.props.is_monster() && find_equip(card.id) != nullptr;
    if (!card.props.is_spell() && !monster_equip) return ActionError::InvalidCardType;
    // S23.1 (L188): the NON-activator may counter this SPELL activation with
    // Magic Jammer (1029) before it resolves. The port resolves synchronously
    // below, so the response window is the interruption point: opening it
    // defers the whole activation (a decline re-runs it, an acceptance
    // negates it). Reaching this line means the spirit special-summon branch
    // did not apply, so the pending card really is a SPELL (type 0x16).
    if (!response_skip_open_ && hand_spell_pending_ok(hand_index) &&
        open_response_window(ResponsePending::Source::HandSpell, current_,
                             hand_index, choice, -1, card.id, true)) {
        return ActionError::None;
    }
    if (is_field_spell(card.id)) {
        // A field spell goes face-up into the player's field zone; a card
        // already there is replaced (it goes to the graveyard). Its effect
        // is the terrain step of the stat routine, not a table entry.
        if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
        state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
        log_activation(current_, card.id, ActivationKind::Spell, -1);
        if (state.field_zone.has_value()) state.graveyard.push_back(*state.field_zone);
        CardInstance placed = card;
        placed.face_down = false;
        placed.set_this_turn = false;
        state.field_zone = placed;
        active_field_player_ = current_;
        recompute_terrain();
        open_next_self_trigger();
        return ActionError::None;
    }
    if (find_equip(card.id) != nullptr) {
        // An equip spell goes face-up into a free spell/trap zone, bound to
        // the monster it equips (any face-up monster of either field that
        // matches its type or attribute; see equips.hpp).
        const std::vector<int> targets = equip_targets(current_, card.id);
        if (targets.empty()) return ActionError::NoEffect;
        int code = choice;
        if (code == 0) {
            code = targets.front();  // own monsters come first
        } else if (std::find(targets.begin(), targets.end(), code) == targets.end()) {
            return ActionError::InvalidTarget;
        }
        int free_zone = -1;
        for (int z = 0; z < 5; ++z) {
            if (!state.spell_trap_zones[z].has_value()) {
                free_zone = z;
                break;
            }
        }
        if (free_zone < 0) return ActionError::ZoneFull;
        const int rel = (code - 1) / 5;
        const int host_side = rel == 0 ? current_ : 1 - current_;
        const int host_zone = (code - 1) % 5;
        if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
        state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
        log_activation(current_, card.id, ActivationKind::Spell, -1);
        CardInstance placed = card;
        placed.face_down = false;
        placed.set_this_turn = false;
        placed.bind_kind = 2;
        placed.bound_side = host_side;
        placed.bound_zone = host_zone;
        if (card.id == 1068) {
            // The monster crosses to the activator's first free zone and stays while the equip does.
            int dest = -1;
            for (int z = 0; z < 5 && dest < 0; ++z) {
                if (zone_open(current_, z)) dest = z;
            }
            CardInstance taken = *players_[host_side].monster_zones[host_zone];
            taken.original_owner = host_side;  // its graveyard is the real owner's
            taken.snatched = true;
            taken.summoned_this_turn = false;
            taken.attacked_this_turn = false;
            taken.position_changed_this_turn = false;
            players_[host_side].monster_zones[host_zone].reset();
            players_[current_].monster_zones[dest] = taken;
            rebind_equips(host_side, host_zone, current_, dest);
            log_control_change(host_side, current_, taken.id);
            placed.bound_side = current_;
            placed.bound_zone = dest;
        }
        // D11: 1448/962 carry their prompt's choice in `option`; an out-of-
        // range value (or the 0 default) keeps the rewrite/bonus inactive.
        if (card.id == 1448) {
            placed.attribute_choice =
                option >= 1 && option <= 6 ? static_cast<std::uint8_t>(option) : 0;
        } else if (card.id == 962) {
            placed.stat_choice =
                option == 1 || option == 2 ? static_cast<std::uint8_t>(option) : 0;
        }
        state.spell_trap_zones[free_zone] = placed;
        const auto &equipped_host = players_[placed.bound_side].monster_zones[placed.bound_zone];
        if (equipped_host.has_value() && equipped_host->id == 1351) sweep_circles();  // Gearfried destroys it at once
        recompute_terrain();  // also applies the equip
        open_next_self_trigger();
        return ActionError::None;
    }
    if (const RitualRule *ritual = find_ritual(card.id)) {
        // Ritual spell: offer monsters (field or hand) whose Level Stars reach
        // the level, Special Summon the ritual monster from the hand.
        RitualPlan plan;
        ActionError error = ActionError::None;
        if (!plan_ritual(current_, *ritual, hand_index, choice, plan, error)) return error;
        if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
        log_activation(current_, card.id, ActivationKind::Spell, -1);
        // Offered field monsters go to the graveyard.
        for (const int zone : plan.field_zones) {
            CardInstance offered = *state.monster_zones[zone];
            strip_temp_bonus(offered);
            const int grave_owner = offered.original_owner >= 0 ? offered.original_owner : current_;
            offered.original_owner = -1;
            players_[grave_owner].graveyard.push_back(offered);
            state.monster_zones[zone].reset();
        }
        sweep_circles();
        // The hand: the spell, the ritual monster and the offered hand cards.
        CardInstance ritual_monster = state.hand[plan.monster_index];
        std::vector<std::size_t> leaving = plan.hand_indices;
        leaving.push_back(plan.monster_index);
        leaving.push_back(hand_index);
        std::sort(leaving.begin(), leaving.end(), std::greater<std::size_t>());
        for (const std::size_t index : leaving) {
            if (index == hand_index) {
                state.graveyard.push_back(state.hand[index]);  // the ritual spell
            } else if (index != plan.monster_index) {
                state.graveyard.push_back(state.hand[index]);  // an offered hand monster
            }
            state.hand.erase(state.hand.begin() + static_cast<long>(index));
        }
        int zone = -1;
        for (int z = 0; z < 5; ++z) {
            if (zone_open(current_, z)) {
                zone = z;
                break;
            }
        }
        ritual_monster.face_down = false;
        ritual_monster.position = Position::Attack;
        ritual_monster.set_this_turn = false;
        ritual_monster.summoned_this_turn = true;
        ritual_monster.position_changed_this_turn = false;
        ritual_monster.attacked_this_turn = false;
        ritual_monster.special_summoned = true;  // the shine of an effect summon
        state.monster_zones[zone] = ritual_monster;
        recompute_terrain();
        maybe_open_summon_window(current_, zone);
        open_next_self_trigger();
        return ActionError::None;
    }
    if (is_continuous_spell(card.id)) {
        // A continuous spell lands face-up in a free spell/trap zone at once.
        int free_zone = -1;
        for (int z = 0; z < 5; ++z) {
            if (!state.spell_trap_zones[z].has_value()) {
                free_zone = z;
                break;
            }
        }
        if (free_zone < 0) return ActionError::ZoneFull;
        std::uint16_t blocked = 0;
        if (continuous_kind(card.id) == Continuous::GroundCollapse) {
            // choice = 1 + a + 10 * b names two different empty monster zones (side * 5 + zone);
            // 0 lets the engine pick: the rival's first two, then its own.
            int a = -1;
            int b = -1;
            if (choice == 0) {
                for (int pass = 0; pass < 2; ++pass) {
                    const int side = pass == 0 ? 1 - current_ : current_;
                    for (int z = 0; z < 5; ++z) {
                        if (!zone_open(side, z)) continue;
                        (a < 0 ? a : b) = side * 5 + z;
                        if (b >= 0) break;
                    }
                    if (b >= 0) break;
                }
                if (b < 0) return ActionError::NoEffect;
            } else if (choice < 0 || choice > 100) {
                return ActionError::InvalidTarget;
            } else {
                a = (choice - 1) % 10;
                b = (choice - 1) / 10;
            }
            if (a == b || !zone_open(a / 5, a % 5) || !zone_open(b / 5, b % 5)) return ActionError::InvalidTarget;
            blocked = static_cast<std::uint16_t>((1u << a) | (1u << b));
        }
        if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
        state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
        log_activation(current_, card.id, ActivationKind::Spell, -1);
        CardInstance placed = card;
        placed.face_down = false;
        placed.set_this_turn = false;
        placed.blocked_zones = blocked;
        placed.bind_kind = 0;
        placed.bound_side = placed.bound_zone = -1;
        state.spell_trap_zones[free_zone] = placed;
        recompute_terrain();
        open_next_self_trigger();
        return ActionError::None;
    }
    const CardEffect *effect =
        effects_ != nullptr ? effects_->find(card.id) : nullptr;
    if (effect == nullptr || effect->timing != EffectTiming::Ignition) {
        return ActionError::NoEffect;
    }
    // T4 batch 5: an unmet precondition refuses the activation and the card
    // stays in the hand (no cost paid, nothing logged).
    if (!requirement_met(current_, effect->requirement)) {
        return ActionError::NoEffect;
    }

    const bool revives = !effect->ops.empty() &&
                         effect->ops.front().kind == OpKind::SpecialSummonFromGraveyard;
    if (revives && choice != 0) {
        const int code = choice - 1;
        const int side = (code & 2) != 0 ? 1 - current_ : current_;
        const std::size_t index = static_cast<std::size_t>(code >> 2);
        const auto &grave = players_[side].graveyard;
        if (index >= grave.size() || !grave[index].props.is_monster()) {
            return ActionError::InvalidTarget;
        }
    }

    const bool takes_control =
        !effect->ops.empty() &&
        effect->ops.front().kind == OpKind::TakeControlOfStrongestOpponentMonster;
    if (takes_control && choice != 0) {
        const int zone = choice - 1;
        if (zone < 0 || zone >= 5 ||
            !players_[1 - current_].monster_zones[zone].has_value()) {
            return ActionError::InvalidTarget;
        }
    }

    const OpKind first_kind =
        effect->ops.empty() ? OpKind::Draw : effect->ops.front().kind;
    const bool boosts = first_kind == OpKind::BoostOwnMonsterAtk ||
                        first_kind == OpKind::BoostOwnMonsterDef;
    const bool picks_spell = first_kind == OpKind::DestroyFirstOpponentSpell;
    const bool picks_trap = first_kind == OpKind::DestroyFaceUpTrap;
    const bool two_pronged = first_kind == OpKind::DestroyOwnWeakestMonsters;
    // Decoded original (+8 filter): Fissure and Man-Eater Bug let the player
    // pick the rival monster zone (choice = 1 + zone).
    const bool picks_monster = first_kind == OpKind::DestroyLowestAtkOpponentFaceUp ||
                               first_kind == OpKind::DestroyStrongestOpponentMonster;
    // Card 1074: validate against the SAME enumerated chooser BEFORE the hand
    // and cost are spent, so a same-host / empty-zone pick changes nothing.
    const bool moves_equip = first_kind == OpKind::MoveEquipToMonster;
    if (moves_equip && choice != 0) {
        EquipMovePlan move;
        if (!equip_move_plan(*this, current_, choice, move)) return ActionError::InvalidTarget;
    }
    // Card 1059 (L47): the human names ONE own tribute zone with the existing
    // OfferOwnMonsters-style mask (choice = 1 + a single zone bit). Refuse an
    // empty zone, two bits or stray bits BEFORE the card or cost is spent.
    const bool tributes_both = first_kind == OpKind::OfferBothSidesOneMonster;
    if (tributes_both && choice != 0) {
        const std::uint32_t mask = static_cast<std::uint32_t>(choice - 1);
        int bits = 0;
        int present = 0;
        for (int z = 0; z < 5; ++z) {
            if ((mask & (1u << z)) == 0) continue;
            ++bits;
            if (players_[current_].monster_zones[z].has_value()) ++present;
        }
        if ((mask & ~0x1Fu) != 0 || bits != 1 || present != 1) return ActionError::InvalidTarget;
    }
    if (picks_monster && choice != 0) {
        const int zone = choice - 1;
        if (zone < 0 || zone >= 5 ||
            !players_[1 - current_].monster_zones[zone].has_value()) {
            return ActionError::InvalidTarget;
        }
    }
    if (choice != 0) {
        const int code = choice - 1;
        if (boosts) {
            if (code < 0 || code >= 5 ||
                !players_[current_].monster_zones[code].has_value()) {
                return ActionError::InvalidTarget;
            }
        } else if (picks_spell) {
            if (code < 0 || code >= 10) return ActionError::InvalidTarget;
            const int side = code >= 5 ? 1 - current_ : current_;
            if (!players_[side].spell_trap_zones[code % 5].has_value()) {
                return ActionError::InvalidTarget;
            }
        } else if (picks_trap) {
            if (code < 0 || code >= 10) return ActionError::InvalidTarget;
            const int side = code >= 5 ? 1 - current_ : current_;
            const auto &slot = players_[side].spell_trap_zones[code % 5];
            if (!slot.has_value() || slot->face_down || !slot->props.is_trap()) {
                return ActionError::InvalidTarget;
            }
        } else if (two_pronged) {
            const int a = code % 5;
            const int b = (code / 5) % 5;
            const int c = code / 25;
            if (code < 0 || code >= 125 || a == b ||
                !players_[current_].monster_zones[a].has_value() ||
                !players_[current_].monster_zones[b].has_value() ||
                !players_[1 - current_].monster_zones[c].has_value()) {
                return ActionError::InvalidTarget;
            }
        }
    }

    if (!pay_hand_play_cost(current_)) return ActionError::NoEffect;  // Chain Energy
    state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
    log_activation(current_, card.id, ActivationKind::Spell, -1);
    effect_choice_ = (revives || takes_control || boosts || picks_spell || picks_trap ||
                      two_pronged || picks_monster || moves_equip || tributes_both)
                         ? choice
                         : 0;
    choice_two_pronged_ = two_pronged;
    const int revived_zone = resolve_effect(current_, *effect);
    effect_choice_ = 0;
    choice_player_ = -1;
    choice_two_pronged_ = false;
    // Premature Burial 1160 keeps itself on the field as the EQUIP that holds
    // the monster it revived (the original binds with 0x54e730; the reference's
    // f54de00 destroys the monster when the equip is destroyed).
    bool kept_as_equip = false;
    if (card.id == 1160 && revived_zone >= 0) {
        for (int z = 0; z < 5 && !kept_as_equip; ++z) {
            if (state.spell_trap_zones[z].has_value()) continue;
            CardInstance placed = card;
            placed.face_down = false;
            placed.set_this_turn = false;
            placed.bind_kind = 2;
            placed.bound_side = current_;
            placed.bound_zone = revived_zone;
            state.spell_trap_zones[z] = placed;
            kept_as_equip = true;
        }
    }
    if (!kept_as_equip) state.graveyard.push_back(card);  // the used spell goes to its GY
    // A special summon (e.g. Monster Reborn) can open the opponent's
    // OnSummon window after the activation has fully resolved.
    if (revived_zone >= 0) maybe_open_summon_window(current_, revived_zone);
    // T4b-2: a destroy effect (e.g. Dark Hole) queued self-triggers during
    // resolution; with no other window open they open now. When both could
    // apply (unreachable with the builtin table: no card destroys AND
    // revives) the OnSummon window opens first and the queued self-trigger
    // follows when it closes.
    open_next_self_trigger();
    return ActionError::None;
}

bool Duel::requirement_met(int player, const EffectRequirement &req) const {
    const int other = 1 - player;
    auto count_monsters = [&](int side) {
        int n = 0;
        for (const auto &slot : players_[side].monster_zones) {
            if (slot.has_value()) ++n;
        }
        return n;
    };
    if (count_monsters(player) < req.own_monsters) return false;
    if (count_monsters(other) < req.opp_monsters) return false;
    if (req.opp_spells > 0) {
        int spells = 0;
        for (const auto &slot : players_[other].spell_trap_zones) {
            if (slot.has_value() && slot->props.is_spell()) ++spells;
        }
        if (spells < req.opp_spells) return false;
    }
    if (req.own_free_monster_zones > 0 &&
        5 - count_monsters(player) < req.own_free_monster_zones) {
        return false;
    }
    if (req.own_gy_monsters > 0) {
        int gy = 0;
        for (const auto &card : players_[player].graveyard) {
            if (card.props.is_monster()) ++gy;
        }
        if (gy < req.own_gy_monsters) return false;
    }
    if (req.any_monsters > 0 &&
        count_monsters(player) + count_monsters(other) < req.any_monsters) {
        return false;
    }
    if (req.battle_dead_own > 0 &&
        static_cast<int>(rescue_candidates(player).size()) < req.battle_dead_own) {
        return false;
    }
    if (req.any_gy_monsters > 0) {
        int gy = 0;
        for (int side = 0; side < 2; ++side) {
            for (const auto &card : players_[side].graveyard) {
                if (card.props.is_monster()) ++gy;
            }
        }
        if (gy < req.any_gy_monsters) return false;
    }
    if (req.any_spells > 0) {
        int spells = 0;
        for (const auto &side : players_) {
            for (const auto &slot : side.spell_trap_zones) {
                if (slot.has_value() && slot->props.is_spell()) ++spells;
            }
        }
        if (spells < req.any_spells) return false;
    }
    if (req.face_up_traps > 0) {
        int traps = 0;
        for (const auto &side : players_) {
            for (const auto &slot : side.spell_trap_zones) {
                if (slot.has_value() && !slot->face_down && slot->props.is_trap()) ++traps;
            }
        }
        if (traps < req.face_up_traps) return false;
    }
    if (req.opp_face_up_monsters > 0) {
        int up = 0;
        for (const auto &slot : players_[other].monster_zones) {
            if (slot.has_value() && !slot->face_down) ++up;
        }
        if (up < req.opp_face_up_monsters) return false;
    }
    // D11 (L81), card 1242: filter 0x54fc80 needs a face-up monster on EITHER
    // field and the handler needs a free own Spell/Trap zone (checked only —
    // the approximation does not place the card in that zone).
    if (req.any_face_up_monsters > 0) {
        int up = 0;
        for (int side = 0; side < 2; ++side) {
            for (const auto &slot : players_[side].monster_zones) {
                if (slot.has_value() && !slot->face_down) ++up;
            }
        }
        if (up < req.any_face_up_monsters) return false;
    }
    if (req.own_free_spell_trap_zones > 0) {
        int free = 0;
        for (const auto &slot : players_[player].spell_trap_zones) {
            if (!slot.has_value()) ++free;
        }
        if (free < req.own_free_spell_trap_zones) return false;
    }
    if (req.own_lp_min > 0 && players_[player].life_points < req.own_lp_min) return false;
    if (req.opp_face_down_cards > 0) {
        const PlayerState &rival = players_[other];
        int down = 0;
        for (const auto &slot : rival.monster_zones) {
            if (slot.has_value() && slot->face_down) ++down;
        }
        for (const auto &slot : rival.spell_trap_zones) {
            if (slot.has_value() && slot->face_down) ++down;
        }
        if (rival.field_zone.has_value() && rival.field_zone->face_down) ++down;
        if (down < req.opp_face_down_cards) return false;
    }
    if (req.forbid_field_card != 0) {
        for (int side = 0; side < 2; ++side) {
            for (const auto &slot : players_[side].monster_zones) {
                if (slot.has_value() && slot->id == req.forbid_field_card) return false;
            }
            for (const auto &slot : players_[side].spell_trap_zones) {
                if (slot.has_value() && slot->id == req.forbid_field_card) return false;
            }
        }
    }
    // Card 1074: the same enumeration the player's chooser uses, so "Activar"
    // is not offered when no equip has a different host (FUN_0055c080).
    if (req.own_equip_with_alt_host > 0 && equip_targets(player, 1074).empty()) return false;
    return true;
}

bool Duel::plan_ritual(int player, const RitualRule &rule, std::size_t spell_index, int choice,
                       RitualPlan &plan, ActionError &error) const {
    const PlayerState &state = players_[player];
    constexpr std::size_t kNone = static_cast<std::size_t>(-1);
    std::size_t monster_index = kNone;
    for (std::size_t i = 0; i < state.hand.size(); ++i) {
        if (i != spell_index && state.hand[i].id == rule.monster) {
            monster_index = i;
            break;
        }
    }
    if (monster_index == kNone) {
        error = ActionError::NoEffect;  // the ritual monster is not in the hand
        return false;
    }
    struct Candidate {
        bool field;
        std::size_t index;
        int level;
    };
    std::vector<Candidate> candidates;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = state.monster_zones[z];
        if (slot.has_value()) candidates.push_back({true, static_cast<std::size_t>(z), slot->props.level});
    }
    for (std::size_t i = 0; i < state.hand.size(); ++i) {
        if (i != monster_index && i != spell_index && state.hand[i].props.is_monster()) {
            candidates.push_back({false, i, state.hand[i].props.level});
        }
    }
    auto bit = [](const Candidate &c) {
        return std::uint32_t{1} << (c.field ? c.index : 5 + c.index);
    };
    std::vector<Candidate> chosen;
    if (choice != 0) {
        const std::uint32_t mask = static_cast<std::uint32_t>(choice - 1);
        std::uint32_t known = 0;
        int total = 0;
        for (const Candidate &c : candidates) {
            known |= bit(c);
            if ((mask & bit(c)) != 0) {
                chosen.push_back(c);
                total += c.level;
            }
        }
        if ((mask & ~known) != 0 || total < rule.level) {
            error = ActionError::InvalidTarget;
            return false;
        }
    } else {
        std::vector<Candidate> sorted = candidates;
        std::stable_sort(sorted.begin(), sorted.end(),
                         [](const Candidate &a, const Candidate &b) { return a.level > b.level; });
        int total = 0;
        for (const Candidate &c : sorted) {
            if (total >= rule.level) break;
            chosen.push_back(c);
            total += c.level;
        }
        if (total < rule.level) {
            error = ActionError::NoEffect;  // not enough Level Stars
            return false;
        }
        // Drop what is not needed (lowest level first).
        for (std::size_t i = chosen.size(); i-- > 0;) {
            if (total - chosen[i].level >= rule.level) {
                total -= chosen[i].level;
                chosen.erase(chosen.begin() + static_cast<long>(i));
            }
        }
    }
    // A free zone must exist once the offered field monsters are gone.
    int offered_field = 0;
    for (const Candidate &c : chosen) {
        if (c.field) ++offered_field;
    }
    int free_zones = 0;
    for (const auto &slot : state.monster_zones) {
        if (!slot.has_value()) ++free_zones;
    }
    if (free_zones + offered_field == 0) {
        error = ActionError::ZoneFull;
        return false;
    }
    plan = RitualPlan{};
    plan.monster_index = monster_index;
    for (const Candidate &c : chosen) {
        if (c.field) {
            plan.field_zones.push_back(static_cast<int>(c.index));
        } else {
            plan.hand_indices.push_back(c.index);
        }
    }
    return true;
}

std::vector<int> Duel::equip_targets(int player, std::uint16_t card_id) const {
    std::vector<int> codes;
    // Card 1074 is NOT itself an equip: its "targets" are the DIFFERENT valid
    // hosts of the auto-picked equip (FUN_0055c080's chooser). Reusing this
    // entry point gives both the requirement and Android's hand-targets field
    // pick the exact same codes (own monsters first, 1 + side * 5 + zone).
    if (card_id == 1074) {
        EquipMovePlan move;
        if (!equip_move_source(*this, player, move)) return codes;
        const auto &equip = players_[player].spell_trap_zones[move.st_zone];
        const EquipRule *move_rule = find_equip(equip->id);
        if (move_rule == nullptr) return codes;
        for (int rel = 0; rel < 2; ++rel) {
            const int side = rel == 0 ? player : 1 - player;
            for (int z = 0; z < 5; ++z) {
                if (side == move.old_side && z == move.old_zone) continue;
                const auto &slot = players_[side].monster_zones[z];
                if (slot.has_value() && !slot->face_down && equip_accepts(*move_rule, slot->id, effective_props(*slot))) {
                    codes.push_back(1 + rel * 5 + z);
                }
            }
        }
        return codes;
    }
    const EquipRule *rule = find_equip(card_id);
    if (rule == nullptr) return codes;
    // Snatch Steal (f550xxx filter `(effect + 2 & 1) != p`): a face-up RIVAL monster, and a free zone to hold it.
    bool own_room = true;
    if (card_id == 1068) {
        own_room = false;
        for (int z = 0; z < 5; ++z) own_room = own_room || zone_open(player, z);
    }
    for (int rel = 0; rel < 2; ++rel) {
        if (card_id == 1068 && (rel == 0 || !own_room)) continue;
        const int side = rel == 0 ? player : 1 - player;
        for (int z = 0; z < 5; ++z) {
            const auto &slot = players_[side].monster_zones[z];
            if (slot.has_value() && !slot->face_down && equip_accepts(*rule, slot->id, effective_props(*slot))) {
                codes.push_back(1 + rel * 5 + z);
            }
        }
    }
    return codes;
}

bool Duel::can_activate_effect(int player, std::uint16_t card_id) const {
    if (const SpiritRule *spirit = find_spirit(card_id)) {
        if (spirit_pool(players_[player], *spirit).empty()) return false;
        for (const auto &slot : players_[player].monster_zones) {
            if (!slot.has_value()) return true;
        }
        return false;
    }
    if (const RitualRule *ritual = find_ritual(card_id)) {
        RitualPlan plan;
        ActionError error = ActionError::None;
        // The spell is in the hand, so look for it only to skip its own index.
        std::size_t spell_index = static_cast<std::size_t>(-1);
        for (std::size_t i = 0; i < players_[player].hand.size(); ++i) {
            if (players_[player].hand[i].id == card_id) {
                spell_index = i;
                break;
            }
        }
        return plan_ritual(player, *ritual, spell_index, 0, plan, error);
    }
    if (find_equip(card_id) != nullptr) return !equip_targets(player, card_id).empty();
    if (is_continuous_spell(card_id)) {
        bool free_slot = false;
        for (const auto &slot : players_[player].spell_trap_zones) {
            if (!slot.has_value()) free_slot = true;
        }
        if (continuous_kind(card_id) == Continuous::GroundCollapse) {
            int open = 0;  // it needs two empty, unblocked monster zones to choose
            for (int side = 0; side < 2; ++side) {
                for (int z = 0; z < 5; ++z) open += zone_open(side, z) ? 1 : 0;
            }
            return free_slot && open >= 2;
        }
        return free_slot;
    }
    if (effects_ == nullptr) return true;
    const CardEffect *effect = effects_->find(card_id);
    if (effect == nullptr) return true;
    // S23: a PLAIN card resolves only through an Ignition entry -
    // activate_hand_spell refuses every other timing with NoEffect, so an
    // "Activar" offered for a ResponseWindow row (1029/1030) would always
    // be rejected. (Branch cards - spirits, rituals, equips, placed spells -
    // never reach this lookup.)
    return effect->timing == EffectTiming::Ignition &&
           requirement_met(player, effect->requirement);
}

std::vector<int> Duel::pending_triggers() const {
    std::vector<int> zones;
    if (!window_.open || effects_ == nullptr) return zones;
    const PlayerState &state = players_[window_.owner];
    for (int z = 0; z < 5; ++z) {
        const auto &slot = state.spell_trap_zones[z];
        if (!slot.has_value() || !slot->face_down) continue;
        const CardEffect *effect = effects_->find(slot->id);
        if (effect != nullptr && effect->timing == window_.timing &&
            requirement_met(window_.owner, effect->requirement)) {
            zones.push_back(z);
        }
    }
    return zones;
}

// --------------------------------------------------- S23 (L188): response window
// Magic Jammer (1029) / Seven Tools of the Bandit (1030). Every rule below
// traces to odd/analysis/duel-effects-re.md, "Response window for Magic
// Jammer (1029) / Seven Tools of the Bandit (1030) - 2026-11-17":
// id -> handler rows 1029 = [0x55aa80 | pre 0x553490 | cost 0x5515a0],
// 1030 = [0x55aa80 | pre 0x553520 | cost 0x551390]; pending type 0x16 =
// SPELL, 0x15 = TRAP (confirmed against the port's own cards.py).
constexpr std::uint16_t kMagicJammer = 1029;
constexpr std::uint16_t kSevenTools = 1030;
// The pending activation Jammer can never answer (0x401a70(id) != 0x603).
constexpr std::uint16_t kSpiritualism = 1539;

bool Duel::hand_spell_pending_ok(std::size_t hand_index) const {
    const PlayerState &state = players_[current_];
    if (hand_index >= state.hand.size()) return false;
    const CardInstance &card = state.hand[hand_index];
    // Only a SPELL activation is pending for Jammer (type 0x16). The spirit
    // special-summon branch runs earlier in activate_hand_spell and never
    // reaches the response check; this re-check is defensive.
    if (!card.props.is_spell()) return false;
    // Chain Energy refuses the whole activation (pay_hand_play_cost), so it
    // must not open a window either.
    if (continuous_active(Continuous::ChainEnergy) && state.life_points <= 500) {
        return false;
    }
    // Reuse the public precondition query for the branch gates (equip /
    // ritual / continuous targets, EffectRequirement)...
    if (!can_activate_effect(current_, card.id)) return false;
    // ...plus the one case it intentionally does not cover: a PLAIN spell
    // needs a table entry with Ignition timing (activate_hand_spell returns
    // NoEffect without it; can_activate_effect returns true for unknown
    // cards on purpose - it drives the UI grey-out).
    const bool placed = is_field_spell(card.id) || find_equip(card.id) != nullptr ||
                        find_ritual(card.id) != nullptr || is_continuous_spell(card.id);
    if (!placed) {
        const CardEffect *effect = effects_ != nullptr ? effects_->find(card.id) : nullptr;
        if (effect == nullptr || effect->timing != EffectTiming::Ignition) return false;
    }
    // ASSUMPTION (documented): per-choice target codes (equip pick, revive
    // slot, boost zone) are validated by the branch itself when the deferred
    // activation resumes. The window opens on the card-level gates - the RE
    // calls its own first check "pending record non-null" and never
    // re-validates the activator's targets in the response preconditions
    // (duel-effects-re.md, "Preconditions").
    return true;
}

bool Duel::open_response_window(ResponsePending::Source source, int activator,
                                std::size_t hand_index, int choice, int zone,
                                std::uint16_t pending_id, bool pending_is_spell) {
    // One window at a time: never stack a response on another response.
    if (window_.open && window_.timing == EffectTiming::ResponseWindow) return false;
    const int responder = 1 - activator;  // the original: the responder is
                                          // ALWAYS the non-activator
    const PlayerState &other = players_[responder];
    // REA 2026-11-30 (L64): counter scanned in SET S/T zones.
    const std::uint16_t wanted = pending_is_spell ? kMagicJammer : kSevenTools;
    bool holds = false;
    for (const auto &slot : other.spell_trap_zones) {
        if (slot.has_value() && slot->id == wanted && slot->face_down &&
            !slot->set_this_turn) {
            holds = true;
            break;
        }
    }
    if (!holds) return false;
    const CardEffect *counter = effects_ != nullptr ? effects_->find(wanted) : nullptr;
    if (counter == nullptr || counter->timing != EffectTiming::ResponseWindow) return false;
    if (pending_is_spell) {
        // 0x553490: >= 1 card to discard via 0x5521a0(side, 1) - holding the
        // Jammer already guarantees >= 1 card. The Anti-Spell Fragrance 1180
        // variant (">= 1 NON-spell card") is skipped: ASF itself is not
        // ported (no 1180 anywhere in the engine), declared assumption.
        // And the pending is never Spiritualism (0x401a70(id) != 0x603).
        if (pending_id == kSpiritualism) return false;
    } else {
        // 0x553520: responder LP > 1000 STRICTLY, validated BEFORE the
        // window opens (the same pattern as the port's Premature gate).
        if (other.life_points <= 1000) return false;
    }
    ResponsePending pending;
    pending.active = true;
    pending.source = source;
    pending.activator = activator;
    pending.hand_index = hand_index;
    pending.choice = choice;
    pending.zone = zone;
    pending.pending_id = pending_id;
    pending.pending_is_spell = pending_is_spell;
    // A set-trap activation interrupts an OUTER window (OnSummon /
    // OnAttackDeclared...): save it so decline and negation can restore it.
    pending.has_saved_window = window_.open;
    pending.saved_window = window_;
    response_pending_ = pending;
    window_ = TriggerWindow{};
    window_.open = true;
    window_.timing = EffectTiming::ResponseWindow;
    window_.owner = responder;  // the non-activator answers
    return true;
}

std::vector<int> Duel::pending_response_cards() const {
    std::vector<int> out;
    if (!window_.open || window_.timing != EffectTiming::ResponseWindow ||
        !response_pending_.active) {
        return out;
    }
    const std::uint16_t wanted =
        response_pending_.pending_is_spell ? kMagicJammer : kSevenTools;
    const PlayerState &state = players_[window_.owner];
    for (std::size_t i = 0; i < state.spell_trap_zones.size(); ++i) {
        const auto &slot = state.spell_trap_zones[i];
        if (slot.has_value() && slot->id == wanted && slot->face_down &&
            !slot->set_this_turn) {
            out.push_back(static_cast<int>(i));
        }
    }
    return out;
}

ActionError Duel::resume_pending_activation(const ResponsePending &pending) {
    // Exactly ONE response window per activation: the re-entry must not
    // offer a second one.
    response_skip_open_ = true;
    ActionError error = ActionError::None;
    switch (pending.source) {
        case ResponsePending::Source::HandSpell:
            error = activate_hand_spell(pending.hand_index, pending.choice);
            break;
        case ResponsePending::Source::ContinuousTrap:
            error = activate_continuous_trap(pending.zone, pending.choice);
            break;
        case ResponsePending::Source::SetTrap:
            window_ = pending.saved_window;  // the outer window resumes first
            error = activate_set_trap(pending.zone, pending.choice);
            break;
    }
    response_skip_open_ = false;
    return error;
}

void Duel::negate_pending_activation(const ResponsePending &pending, int responder,
                                    std::uint16_t counter_id, bool vs_spell) {
    // La activación pendiente SE loguea: ocurrió (el original la anuncia
    // antes de que el counter responda).
    if (pending.zone >= 0) {
        log_activation(pending.activator, pending.pending_id, ActivationKind::Trap,
                       pending.zone);
    } else {
        log_activation(pending.activator, pending.pending_id, ActivationKind::Spell, -1);
    }
    PlayerState &activator_side = players_[pending.activator];
    if (pending.source == ResponsePending::Source::HandSpell) {
        if (pending.hand_index < activator_side.hand.size()) {
            activator_side.graveyard.push_back(
                activator_side.hand[pending.hand_index]);
            activator_side.hand.erase(activator_side.hand.begin() +
                                      static_cast<long>(pending.hand_index));
        }
    } else if (pending.zone >= 0 && pending.zone < 5) {
        auto &slot = activator_side.spell_trap_zones[pending.zone];
        if (slot.has_value()) {
            activator_side.graveyard.push_back(*slot);
            slot.reset();
        }
    }
    log_activation(responder, counter_id,
                   vs_spell ? ActivationKind::Spell : ActivationKind::Trap, -1);
}

ActionError Duel::activate_response(std::size_t counter_index, int discard_index) {
    if (over_) return ActionError::DuelOver;
    // Same contract as activate_set_trap: no response window -> wrong timing.
    if (!window_.open || window_.timing != EffectTiming::ResponseWindow) {
        return ActionError::WrongPhase;
    }
    if (!response_pending_.active) return ActionError::NoEffect;  // defensive
    const int responder = window_.owner;
    PlayerState &other = players_[responder];
    if (counter_index >= other.spell_trap_zones.size()) return ActionError::InvalidTarget;
    auto &counter_slot = other.spell_trap_zones[counter_index];
    if (!counter_slot.has_value()) return ActionError::InvalidTarget;
    const std::uint16_t counter_id = counter_slot->id;
    const bool vs_spell = response_pending_.pending_is_spell;
    const std::uint16_t wanted = vs_spell ? kMagicJammer : kSevenTools;
    const CardEffect *effect = effects_ != nullptr ? effects_->find(counter_id) : nullptr;
    if (counter_id != wanted || !counter_slot->face_down || counter_slot->set_this_turn ||
        effect == nullptr || effect->timing != EffectTiming::ResponseWindow) {
        return ActionError::NoEffect;  // that set card cannot answer this pending
    }
    // Re-check the opening preconditions (every mutating action was refused
    // while the window waited, so the state is frozen - defensive only).
    if (vs_spell) {
        if (other.hand.empty() || response_pending_.pending_id == kSpiritualism) {
            return ActionError::NoEffect;
        }
    } else if (other.life_points <= 1000) {
        return ActionError::NoEffect;
    }

    const ResponsePending pending = response_pending_;
    // --- S23.2: the cost ---
    if (vs_spell) {
        // Jammer discards ONE card (0x5515a0, id 1029 -> edi = 1). The human
        // names it (discard_index, the original's request 0xf0a1 carries NO
        // card id - the selection is the UI's); -1 = random, the AI path
        // (ASSUMPTION S23.4: the exe's AI auto-pick was never traced, so the
        // engine picks uniformly from its own RNG, like DiscardRandom).
        if (discard_index < -1 ||
            (discard_index >= 0 &&
             static_cast<std::size_t>(discard_index) >= other.hand.size())) {
            return ActionError::HandIndexOutOfRange;
        }
        std::size_t discard;
        if (discard_index >= 0) {
            discard = static_cast<std::size_t>(discard_index);
        } else {
            std::uniform_int_distribution<std::size_t> pick(0, other.hand.size() - 1);
            discard = pick(rng_);
        }
        // The cost card reaches the graveyard first (0xf0a1 precedes the
        // negation effects 0xb0/0xb1). The counter itself is on the FIELD.
        other.graveyard.push_back(other.hand[discard]);
        other.hand.erase(other.hand.begin() + static_cast<long>(discard));
        thorn_discard(responder, 1);  // a discard costs the same as every other one
    } else {
        // Seven Tools pays 1000 LP through the table's PayLife op (effect
        // 0x43); the LP precondition proved the responder can pay.
        resolve_effect(responder, *effect);
    }
    // The counter is spent from its SET zone (L64).
    other.graveyard.push_back(*counter_slot);
    counter_slot.reset();
    // Cadena: si el counter puede ser contraatacado (Seven Tools del otro
    // lado), la negación espera y se abre una ventana sobre el counter.
    if (counter_id == kMagicJammer && !chain_outer_valid_) {
        const PlayerState &orig = players_[1 - responder];
        bool holds = false;
        for (const auto &slot : orig.spell_trap_zones) {
            if (slot.has_value() && slot->id == kSevenTools && slot->face_down &&
                !slot->set_this_turn) {
                holds = true;
                break;
            }
        }
        if (holds && orig.life_points > 1000) {
            chain_outer_pending_ = pending;
            chain_outer_valid_ = true;
            ResponsePending counter_pending;
            counter_pending.active = true;
            counter_pending.activator = responder;
            counter_pending.pending_id = kMagicJammer;
            counter_pending.pending_is_spell = false;
            response_pending_ = counter_pending;
            window_ = TriggerWindow{};
            window_.open = true;
            window_.timing = EffectTiming::ResponseWindow;
            window_.owner = 1 - responder;
            return ActionError::None;
        }
    }
    // Seven Tools niega el Magic Jammer: la activación externa se reanuda.
    if (chain_outer_valid_ && counter_id == kSevenTools) {
        const ResponsePending outer = chain_outer_pending_;
        chain_outer_valid_ = false;
        chain_outer_pending_ = ResponsePending{};
        log_activation(responder, counter_id, ActivationKind::Trap, -1);
        window_ = TriggerWindow{};
        response_pending_ = ResponsePending{};
        resume_pending_activation(outer);
        return ActionError::None;
    }
    // --- S23.2: la activación pendiente se NIEGA: su efecto no resuelve y su
    // carta termina en el cementerio (hechizo enviado / trampa destruida).
    negate_pending_activation(pending, responder, counter_id, vs_spell);
    // --- close; a set-trap source restores the outer window it interrupted,
    // otherwise drain any self-trigger queued while the window waited. ---
    window_ = TriggerWindow{};
    response_pending_ = ResponsePending{};
    if (pending.has_saved_window) {
        window_ = pending.saved_window;
    } else {
        open_next_self_trigger();
    }
    return ActionError::None;
}

ActionError Duel::activate_set_trap(int zone, int choice) {
    if (over_) return ActionError::DuelOver;
    // "Owner-only" is structural: `zone` indexes the window owner's row,
    // so only the owner's cards can be reached. No window -> wrong timing.
    if (!window_.open) return ActionError::WrongPhase;
    // S23: a response window is answered from HAND through activate_response
    // (or declined through resolve_trigger_window); the set-zone path must
    // not close it, or the deferred activation would never resume.
    if (window_.timing == EffectTiming::ResponseWindow) {
        return ActionError::NoEffect;
    }
    if (zone < 0 || zone >= 5) return ActionError::InvalidTarget;
    PlayerState &state = players_[window_.owner];
    auto &slot = state.spell_trap_zones[zone];
    if (!slot.has_value()) return ActionError::InvalidTarget;
    if (slot->set_this_turn) return ActionError::TrapJustSet;
    // L65: trap-activated equips (Metalmorph 657 / Stim-Pack 1060). They
    // flip face-up, bind to a host monster and stay on the field (no
    // graveyard, no resolve_effect). Target selection mirrors the hand-spell
    // equip path (duel.cpp:2913-2949).
    if (find_equip(slot->id) != nullptr) {
        const std::vector<int> targets = equip_targets(window_.owner, slot->id);
        if (targets.empty()) return ActionError::NoEffect;
        int code = choice;
        if (code == 0) {
            code = targets.front();
        } else if (std::find(targets.begin(), targets.end(), code) == targets.end()) {
            return ActionError::InvalidTarget;
        }
        const int rel = (code - 1) / 5;
        const int host_side = rel == 0 ? window_.owner : 1 - window_.owner;
        const int host_zone = (code - 1) % 5;
        auto &host = players_[host_side].monster_zones[host_zone];
        if (!host.has_value() || host->face_down) return ActionError::NoEffect;
        const EquipRule *rule = find_equip(slot->id);
        if (rule == nullptr || !equip_accepts(*rule, host->id, effective_props(*host))) return ActionError::NoEffect;
        slot->face_down = false;
        slot->set_this_turn = false;
        slot->bind_kind = 2;
        slot->bound_side = host_side;
        slot->bound_zone = host_zone;
        slot->standby_count = 0;
        log_activation(window_.owner, slot->id, ActivationKind::Trap, zone);
        recompute_equips();
        const bool was_attack_window =
            window_.open && window_.timing == EffectTiming::OnAttackDeclared;
        const int attack_player = window_.attack_player;
        const int attack_zone = window_.attack_zone;
        const int attack_target = window_.attack_target;
        window_ = TriggerWindow{};
        if (was_attack_window) {
            // keep parity with the normal trap path's attack-window handling
        }
        (void)attack_player; (void)attack_zone; (void)attack_target;
        return ActionError::None;
    }
    const CardEffect *effect =
        effects_ != nullptr ? effects_->find(slot->id) : nullptr;
    if (effect == nullptr || effect->timing != window_.timing) {
        return ActionError::NoEffect;  // no entry, or timing mismatch
    }
    // Preconditions of trap effects (Two-Pronged Attack needs two own
    // monsters and a rival one): refused before anything is spent.
    if (!requirement_met(window_.owner, effect->requirement)) {
        return ActionError::NoEffect;
    }
    const OpKind first_kind = effect->ops.empty() ? OpKind::Draw : effect->ops.front().kind;
    const bool boosts = first_kind == OpKind::BoostOwnMonsterAtk ||
                        first_kind == OpKind::BoostOwnMonsterDef;
    const bool two_pronged = first_kind == OpKind::DestroyOwnWeakestMonsters;
    if (choice != 0 && (boosts || two_pronged)) {
        const int owner_side = window_.owner;
        const int code = choice - 1;
        if (boosts) {
            if (code < 0 || code >= 5 ||
                !players_[owner_side].monster_zones[code].has_value()) {
                return ActionError::InvalidTarget;
            }
        } else {
            const int a = code % 5;
            const int b = (code / 5) % 5;
            const int c = code / 25;
            if (code < 0 || code >= 125 || a == b ||
                !players_[owner_side].monster_zones[a].has_value() ||
                !players_[owner_side].monster_zones[b].has_value() ||
                !players_[1 - owner_side].monster_zones[c].has_value()) {
                return ActionError::InvalidTarget;
            }
        }
    }

    // S23.1 (L188): the NON-activator may counter this TRAP activation with
    // Seven Tools of the Bandit (1030) before it resolves. The outer window
    // (this one) is saved by open_response_window and restored on decline
    // and on negation, so its event keeps waiting for its owner's answer.
    if (!response_skip_open_ && slot->props.is_trap() &&
        open_response_window(ResponsePending::Source::SetTrap, window_.owner,
                             0, 0, zone, slot->id, false)) {
        return ActionError::None;
    }

    const bool persistent =
        !effect->ops.empty() && effect->ops.front().kind == OpKind::LockAttackerWhileFaceUp;
    CardInstance trap = *slot;
    if (!persistent) state.spell_trap_zones[zone].reset();
    log_activation(window_.owner, trap.id, ActivationKind::Trap, zone);
    effect_choice_ = (boosts || two_pronged) ? choice : 0;
    choice_two_pronged_ = two_pronged;
    resolve_effect(window_.owner, *effect);  // reads window_ summon context
    effect_choice_ = 0;
    choice_player_ = -1;
    choice_two_pronged_ = false;
    if (persistent) {
        // Spellbinding Circle stays face-up, bound to the attacker it locked.
        slot->face_down = false;
        slot->bound_side = window_.attack_player;
        slot->bound_zone = window_.attack_zone;
        slot->bind_kind = 1;
    } else {
        state.graveyard.push_back(trap);
    }
    const bool was_attack_window =
        window_.open && window_.timing == EffectTiming::OnAttackDeclared;
    const int attack_player = window_.attack_player;
    const int attack_zone = window_.attack_zone;
    const int attack_target = window_.attack_target;
    window_ = TriggerWindow{};  // any activation auto-closes the window
    if (was_attack_window) {
        // T4b-5: the activation may have CANCELLED the pending attack (the
        // CancelPendingAttack op, Magic Cylinder). A cancelled attack
        // resolves to NOTHING - no resume, no damage, no destruction - but
        // an intact attacker still SPENT its attack: the same
        // attacked_this_turn pin resume_pending_attack applies, applied
        // here (a bounced/destroyed attacker is off the field, so the flag
        // cannot and need not be set). Without a cancel everything resumes
        // exactly like before.
        const bool cancelled = pending_attack_cancelled_;
        pending_attack_cancelled_ = false;
        if (cancelled) {
            PlayerState &attacker_side = players_[attack_player];
            auto &attacker_slot = attacker_side.monster_zones[attack_zone];
            if (attacker_slot.has_value() && !attacker_slot->face_down &&
                (attacker_slot->position == Position::Attack || attacker_slot->id == 796)) {
                mark_attacked(*attacker_slot);
            }
        } else {
            resume_pending_attack(attack_player, attack_zone, attack_target);
        }
    }
    // T4b-2: the trap's destruction may have queued self-triggers (they
    // waited while this window was open); a pending attack resumes first,
    // then the queue drains.
    open_next_self_trigger();
    return ActionError::None;
}

ActionError Duel::resolve_trigger_window() {
    if (over_) return ActionError::DuelOver;
    if (!window_.open) return ActionError::WrongPhase;
    // S23.3 (L188): declining the response window resumes the deferred
    // activation - it resolves exactly as if the window had never opened.
    // No timeout exists anywhere in the port: the decline is caller-driven,
    // like every other window (RE: "No timeout site found").
    if (window_.timing == EffectTiming::ResponseWindow) {
        const ResponsePending pending = response_pending_;
        response_pending_ = ResponsePending{};
        window_ = TriggerWindow{};
        if (chain_outer_valid_) {
            // Seven Tools declinado: el Jammer niega la activación externa.
            const ResponsePending outer = chain_outer_pending_;
            chain_outer_valid_ = false;
            chain_outer_pending_ = ResponsePending{};
            negate_pending_activation(outer, pending.activator, kMagicJammer,
                                      outer.pending_is_spell);
            if (outer.has_saved_window) {
                window_ = outer.saved_window;
            } else {
                open_next_self_trigger();
            }
            return ActionError::None;
        }
        return resume_pending_activation(pending);
    }
    const bool was_attack_window =
        window_.timing == EffectTiming::OnAttackDeclared;
    // T4b-2: declining an OnDestroyedSelf window discards THAT queued
    // trigger (the remainder, if any, re-opens right after).
    const bool was_self_window =
        window_.timing == EffectTiming::OnDestroyedSelf;
    const int attack_player = window_.attack_player;
    const int attack_zone = window_.attack_zone;
    const int attack_target = window_.attack_target;
    window_ = TriggerWindow{};  // close with no activation
    if (was_self_window && !self_triggers_.empty()) {
        self_triggers_.erase(self_triggers_.begin());
    }
    if (was_attack_window) {
        resume_pending_attack(attack_player, attack_zone, attack_target);
    }
    open_next_self_trigger();  // T4b-2: remaining queued triggers
    return ActionError::None;
}

ActionError Duel::activate_self_trigger(int choice) {
    if (over_) return ActionError::DuelOver;
    // No window -> wrong timing (same contract as activate_set_trap).
    if (!window_.open) return ActionError::WrongPhase;
    // A window of a different timing must not answer through this method
    // (same NoEffect contract as activate_set_trap's timing mismatch).
    if (window_.timing != EffectTiming::OnDestroyedSelf) {
        return ActionError::NoEffect;
    }
    if (self_triggers_.empty() || effects_ == nullptr) {
        return ActionError::NoEffect;  // defensive: no queued trigger
    }
    const SelfTrigger trigger = self_triggers_.front();
    const CardEffect *effect = effects_->find(trigger.id);
    if (effect == nullptr ||
        (effect->timing != EffectTiming::OnDestroyedSelf &&
         effect->timing != EffectTiming::OnBattleDestroyedSelf &&
         effect->timing != EffectTiming::OnSummonedSelf &&
         effect->timing != EffectTiming::OnOpponentStandby)) {
        return ActionError::NoEffect;  // defensive: entry vanished
    }
    // The destroyed card sits in `trigger.player`'s GY and the window has
    // blocked every action since it was queued, so it cannot have left.
    // Effects of this timing run AFTER the destruction completed.
    // Original handler 0x558750 (filter 0x54fc20): the designated monster is one
    // of the OPPONENT's, picked by the player; 0 keeps the automatic pick.
    const OpKind first_op = effect->ops.empty() ? OpKind::GainLife : effect->ops.front().kind;
    if (choice != 0 && first_op == OpKind::ReviveBothGraveyards) {
        // Spear Cretin 1116 (handler 0x55d7a0): the original asks BOTH players
        // (turn player first) to pick a Graveyard monster and its position.
        // INFERRED SIMPLIFICATION of this PC port: the answering player is the
        // human, so only THEIR pick is carried; the other side is automated
        // exactly like the original's CPU side (strongest in Attack).
        // Reuses Monster Reborn's encoding 1 + (index << 2) + (side << 1) +
        // defense, with side forced to 0 by the own-graveyard chooser.
        const int code = choice - 1;
        const std::size_t index = code < 0 ? static_cast<std::size_t>(-1)
                                           : static_cast<std::size_t>(code >> 2);
        const auto &grave = players_[trigger.player].graveyard;
        int free = -1;
        for (int z = 0; z < 5 && free < 0; ++z) {
            if (zone_open(trigger.player, z)) free = z;
        }
        if ((code & 2) != 0 || free < 0 || index >= grave.size() ||
            !grave[index].props.is_monster()) {
            return ActionError::InvalidTarget;  // the window stays open
        }
    } else if (choice != 0 &&
               (first_op == OpKind::LockOpponentMonster || first_op == OpKind::ChangeRivalPosition)) {
        const int zone = choice - 1;
        const auto &target =
            players_[1 - trigger.player].monster_zones[zone < 0 || zone >= 5 ? 0 : zone];
        // Aqua Spirit / Garuda change the position of a FACE-UP monster.
        if (zone < 0 || zone >= 5 || !target.has_value() ||
            (first_op == OpKind::ChangeRivalPosition && target->face_down)) {
            return ActionError::InvalidTarget;  // the window stays open
        }
    } else {
        choice = 0;
    }
    log_activation(trigger.player, trigger.id, ActivationKind::Self, -1);
    effect_source_id_ = trigger.id;
    effect_choice_ = choice;
    choice_player_ = trigger.player;
    resolve_effect(trigger.player, *effect);
    effect_choice_ = 0;
    choice_player_ = -1;
    effect_source_id_ = 0;
    self_triggers_.erase(self_triggers_.begin());
    window_ = TriggerWindow{};
    // Several monsters destroyed in one action: the window re-opens
    // immediately for the NEXT queued trigger (FIFO destruction order).
    open_next_self_trigger();
    return ActionError::None;
}

std::optional<Duel::TriggerWindowInfo> Duel::trigger_window() const {
    if (!window_.open) return std::nullopt;
    TriggerWindowInfo info;
    info.timing = window_.timing;
    info.owner = window_.owner;
    info.summoned_player = window_.summoned_player;
    info.summoned_zone = window_.summoned_zone;
    info.attack_player = window_.attack_player;
    info.attack_zone = window_.attack_zone;
    info.attack_target = window_.attack_target;
    info.flip_zone = window_.flip_zone;
    info.flip_card_id = window_.flip_card_id;
    if (window_.timing == EffectTiming::OnDestroyedSelf && !self_triggers_.empty()) {
        info.self_card_id = self_triggers_.front().id;
    }
    return info;
}

ActionError Duel::choose_flip_target(int choice) {
    if (over_) return ActionError::DuelOver;
    if (window_.open && window_.timing == EffectTiming::BattlePrompt) {
        if (choice != 0 && std::find(prompt_choices_.begin(), prompt_choices_.end(), choice) ==
                               prompt_choices_.end()) {
            return ActionError::InvalidTarget;
        }
        const TriggerWindow asked = window_;
        window_ = TriggerWindow{};
        const auto &attacking = players_[asked.attack_player].monster_zones[asked.attack_zone];
        if (attacking.has_value()) {
            apply_battle_prompt(asked.flip_card_id, choice, asked.attack_player, asked.attack_zone,
                                asked.attack_target, asked.flip_attacker_atk, asked.flip_in_battle);
        }
        open_next_self_trigger();
        return ActionError::None;
    }
    if (!window_.open || window_.timing != EffectTiming::OnFlipSelf) {
        return ActionError::WrongPhase;
    }
    const int owner = window_.owner;
    const int flip_zone = window_.flip_zone;
    const auto &flipped = players_[owner].monster_zones[flip_zone];
    const CardEffect *effect = flipped.has_value() && effects_ != nullptr
                                   ? effects_->find(flipped->id)
                                   : nullptr;
    if (effect == nullptr || !flip_needs_choice(*effect, owner)) {
        // Defensive: the flipped monster vanished; just close the window.
        window_ = TriggerWindow{};
        return ActionError::NoEffect;
    }
    const bool spell_pick = effect->ops.front().kind == OpKind::DestroyFirstOpponentSpell;
    // D12: Rigras Leever names a card of the OTHER hand; choice = 1 + index
    // (the Jammer hand-discard shape), NOT a monster/zone code.
    const bool hand_pick = effect->ops.front().kind == OpKind::DiscardEachOtherHand;
    // Card 170 (L52): choice = 1 + index among the top <=5 deck cards, NOT a
    // monster-zone code. Validate against the deck so a valid pick never falls
    // into the zone-based branch below; an invalid pick leaves the window open.
    const bool deck_pick = effect->ops.front().kind == OpKind::PutDeckCardOnTop;
    int side = 1 - owner;
    int zone = -1;
    if (choice != 0 && hand_pick) {
        const std::size_t index = static_cast<std::size_t>(choice - 1);
        // The answering player is the flip window owner; the victim is the
        // other hand. An invalid pick leaves the window open.
        if (index >= players_[1 - owner].hand.size()) return ActionError::InvalidTarget;
    } else if (choice != 0 && deck_pick) {
        const std::size_t index = static_cast<std::size_t>(choice - 1);
        if (index >= std::min<std::size_t>(5, players_[owner].deck.size())) {
            return ActionError::InvalidTarget;
        }
    } else if (choice != 0) {
        const int code = choice - 1;
        side = code >= 5 ? 1 - owner : owner;
        zone = code % 5;
        // Crass Clown / Dream Clown name "1 monster on your opponent's side".
        if (code >= 0 && code < 10 && side == owner &&
            (effect->timing == EffectTiming::OnToAttackSelf ||
             effect->timing == EffectTiming::OnToDefenseSelf)) {
            return ActionError::InvalidTarget;
        }
        // Dark-Eyes Illusionist (filter 0x54fc20): only the opponent's monsters.
        if (effect->ops.front().kind == OpKind::LockOpponentMonster && side == owner) {
            return ActionError::InvalidTarget;
        }
        // Electromagnetic Bagworm (0x5607a0): a FACE-UP Machine of the opponent.
        if (effect->ops.front().kind == OpKind::TakeControlOfStrongestOpponentMonster) {
            const auto &target = players_[side].monster_zones[code >= 0 && code < 10 ? zone : 0];
            if (side == owner || !target.has_value() || target->face_down ||
                effective_race(*target) != effect->ops.front().param) {
                return ActionError::InvalidTarget;
            }
        }
        const bool present =
            code >= 0 && code < 10 &&
            (spell_pick ? players_[side].spell_trap_zones[zone].has_value()
                        : players_[side].monster_zones[zone].has_value());
        if (!present) return ActionError::InvalidTarget;  // window stays open
    }
    const bool in_battle = window_.flip_in_battle;
    const int attacker = window_.attack_player;
    const int my_zone = window_.attack_zone;
    const int opponent_zone = window_.attack_target;
    const int attacker_atk = window_.flip_attacker_atk;
    window_ = TriggerWindow{};
    if (choice == 0) {
        resolve_effect(owner, *effect);
    } else if (hand_pick) {
        effect_choice_ = choice;
        choice_player_ = owner;  // answered by this side; the other stays random
        resolve_effect(owner, *effect);
        effect_choice_ = 0;
        choice_player_ = -1;
    } else if (spell_pick) {
        effect_choice_ = choice;
        resolve_effect(owner, *effect);
        effect_choice_ = 0;
        choice_player_ = -1;
    } else if (deck_pick) {
        // Card 170: resolve through the shared op so the deck-top move (and
        // its own index validation) runs with the picked choice.
        effect_choice_ = choice;
        resolve_effect(owner, *effect);
        effect_choice_ = 0;
        choice_player_ = -1;
    } else if (effect->ops.front().kind == OpKind::DestroyStrongestOpponentMonster) {
        destroy_monster(side, zone);
    } else if (effect->ops.front().kind == OpKind::LockOpponentMonster) {
        apply_monster_lock(owner, side, zone);
    } else if (effect->ops.front().kind == OpKind::TakeControlOfStrongestOpponentMonster) {
        effect_choice_ = 1 + zone;  // the take-control op reads the picked rival zone
        resolve_effect(owner, *effect);
        effect_choice_ = 0;
        choice_player_ = -1;
    } else {
        return_monster_to_hand(side, zone);
    }
    if (in_battle) {
        battle_after_flip(attacker, my_zone, opponent_zone, attacker_atk, true);
    }
    open_next_self_trigger();
    return ActionError::None;
}

bool Duel::has_effect(std::uint16_t id, EffectTiming timing) const {
    // T4b-3 read-only query (see duel.hpp): vanilla Duels (no table) never
    // report an effect, so the AI's flip pre-check stays conservative.
    if (effects_ == nullptr) return false;
    const CardEffect *effect = effects_->find(id);
    return effect != nullptr && effect->timing == timing;
}

void Duel::resume_pending_attack(int attacker_player, int my_zone,
                                 int opponent_zone) {
    if (over_) return;

    PlayerState &attacker_side = players_[attacker_player];
    auto &slot = attacker_side.monster_zones[my_zone];
    const bool attacker_intact = slot.has_value() && !slot->face_down &&
                                 (slot->position == Position::Attack || slot->id == 796);
    // The attack was declared, so an intact attacker has used its attack
    // even though the window delayed the damage (documented choice).
    if (attacker_intact) mark_attacked(*slot);
    if (!attacker_intact) return;  // attacker destroyed/changed: fizzles
    if (opponent_zone >= 0 &&
        !players_[1 - attacker_player]
             .monster_zones[opponent_zone]
             .has_value()) {
        return;  // target gone: fizzles silently (no retargeting in era 2003)
    }
    resolve_attack_damage(attacker_player, my_zone, opponent_zone);
}

void Duel::resolve_attack_damage(int attacker, int my_zone, int opponent_zone) {
    PlayerState &attacker_side = players_[attacker];
    auto &attacker_slot = attacker_side.monster_zones[my_zone];
    const int target_player = 1 - attacker;
    const int attacker_atk = attacker_slot->props.atk();

    prompts_asked_.clear();
    if (opponent_zone == -1) {
        continue_battle(attacker, my_zone, -1, attacker_atk, false);
        return;
    }
    PlayerState &target_side = players_[target_player];
    auto &target_slot = target_side.monster_zones[opponent_zone];

    // Flip-on-attack (verified against the original's footage): attacking a
    // SET monster flips it face-up in DEFENSE position BEFORE any stat
    // comparison and resolves its OnFlipSelf effect right away (same inline
    // resolution as a flip summon, no window). The battle below then
    // applies the defense rules (ATK vs DEF). (A direct attack never reaches
    // this branch; resume_pending_attack shares this path by design, so an
    // attack delayed by a trigger window flips the target at damage time.)
    bool flipped = false;
    // Blast Sphere / Kiseitai: attacked while set, they climb onto the attacker; no battle.
    if (target_slot->face_down && (target_slot->id == 735 || target_slot->id == 1170)) {
        for (auto &free : target_side.spell_trap_zones) {
            if (free.has_value()) continue;
            CardInstance rider = *target_slot;
            rider.face_down = false;
            rider.bind_kind = 2;
            rider.bound_side = attacker;
            rider.bound_zone = my_zone;
            free = rider;
            target_slot.reset();
            return;
        }
    }
    if (target_slot->face_down) {
        flipped = true;
        target_slot->face_down = false;
        target_slot->flipped_up = true;
        target_slot->position = Position::Defense;
        recompute_terrain();  // its DEF counts the terrain in the battle that follows
        if (effects_ != nullptr) {
            const CardEffect *flip = effects_->find(target_slot->id);
            if (flip != nullptr && flip->timing == EffectTiming::OnFlipSelf) {
                log_activation(target_player, target_slot->id, ActivationKind::Flip,
                               opponent_zone);
                if (flip_needs_choice(*flip, target_player)) {
                    // The flipped monster's owner picks the victim first; the
                    // battle finishes from choose_flip_target.
                    window_ = TriggerWindow{};
                    window_.timing = EffectTiming::OnFlipSelf;
                    window_.open = true;
                    window_.owner = target_player;
                    window_.flip_zone = opponent_zone;
                    window_.flip_in_battle = true;
                    window_.flip_card_id = target_slot->id;
                    window_.attack_player = attacker;
                    window_.attack_zone = my_zone;
                    window_.attack_target = opponent_zone;
                    window_.flip_attacker_atk = attacker_atk;
                    return;
                }
                effect_zone_ = opponent_zone;
                effect_source_id_ = target_slot->id;
                resolve_effect(target_player, *flip);
                effect_zone_ = -1;
                effect_source_id_ = 0;
            }
        }
    }
    continue_battle(attacker, my_zone, opponent_zone, attacker_atk, flipped);
}

std::uint16_t Duel::next_battle_prompt(int attacker, int my_zone, int opponent_zone, bool flipped,
                                       int attacker_atk, std::vector<int> &choices) const {
    const int defender = 1 - attacker;
    const auto asked = [this](std::uint16_t card) {
        return std::find(prompts_asked_.begin(), prompts_asked_.end(), card) != prompts_asked_.end();
    };
    int incoming = attacker_atk;
    choices.clear();
    if (opponent_zone >= 0) {
        const auto &target = players_[defender].monster_zones[opponent_zone];
        if (!target.has_value()) return 0;
        incoming = target->position == Position::Attack ? attacker_atk - target->props.atk() : 0;
        if (target->id == 1522 && !asked(1522)) {  // Dreamsprite: another monster takes the hit
            for (int z = 0; z < 5; ++z) {
                if (z != opponent_zone && players_[defender].monster_zones[z].has_value()) choices.push_back(1 + z);
            }
            if (!choices.empty()) return 1522;
        }
        if (target->id == 1243 && flipped && !asked(1243)) {  // Ancient Lamp
            for (int z = 0; z < 5; ++z) {
                if (z != my_zone && players_[attacker].monster_zones[z].has_value()) choices.push_back(6 + z);
            }
            if (!choices.empty()) return 1243;
        }
        if (target->id >= 370 && target->id <= 372 && !target->negation_spent && !asked(target->id)) {
            choices.push_back(1);
            return target->id;
        }
    }
    if (incoming > 0 && !asked(57)) {  // Kuriboh (1901 is its second printing)
        for (const CardInstance &card : players_[defender].hand) {
            if (card.id != 57 && card.id != 1901) continue;
            choices.push_back(1);
            return 57;
        }
    }
    return 0;
}

std::vector<int> Duel::battle_prompt_choices() const {
    if (!window_.open || window_.timing != EffectTiming::BattlePrompt) return {};
    return prompt_choices_;
}

void Duel::continue_battle(int attacker, int my_zone, int opponent_zone, int attacker_atk, bool flipped) {
    std::vector<int> choices;
    const std::uint16_t card = next_battle_prompt(attacker, my_zone, opponent_zone, flipped, attacker_atk, choices);
    if (card != 0) {
        prompts_asked_.push_back(card);
        if (!config_.choose_flip_targets) {  // nobody to ask: take the first offer, as the CPU does
            apply_battle_prompt(card, choices.front(), attacker, my_zone, opponent_zone, attacker_atk, flipped);
            return;
        }
        window_ = TriggerWindow{};
        window_.timing = EffectTiming::BattlePrompt;
        window_.open = true;
        window_.owner = 1 - attacker;
        window_.attack_player = attacker;
        window_.attack_zone = my_zone;
        window_.attack_target = opponent_zone;
        window_.flip_card_id = card;
        window_.flip_in_battle = flipped;
        window_.flip_attacker_atk = attacker_atk;
        prompt_choices_ = choices;
        return;
    }
    if (opponent_zone == -1) {
        const int target_player = 1 - attacker;
        const int direct = continuous_active_for(Continuous::MirrorWall, target_player)
                               ? attacker_atk / 2 : attacker_atk;
        if (lose_battle_life(target_player, direct)) {
            on_battle_damage_dealt(attacker, players_[attacker].monster_zones[my_zone]->id);
        }
        check_life_points(target_player);
    } else {
        battle_after_flip(attacker, my_zone, opponent_zone, attacker_atk, flipped);
    }
    kuriboh_shield_ = -1;
}

void Duel::apply_battle_prompt(std::uint16_t card, int choice, int attacker, int my_zone,
                               int opponent_zone, int attacker_atk, bool flipped) {
    const int defender = 1 - attacker;
    if (card == 1522) {  // mandatory: a declined pick falls back to the first monster
        const int zone = choice > 0 ? choice - 1 : prompt_choices_.empty() ? -1 : prompt_choices_.front() - 1;
        if (zone >= 0) opponent_zone = zone;
        auto &target = players_[defender].monster_zones[opponent_zone];
        flipped = false;
        if (target.has_value() && target->face_down) {
            target->face_down = false;
            target->flipped_up = true;
            flipped = true;
            recompute_terrain();
        }
    } else if (card == 1243 && choice > 0) {
        clash_own_monsters(attacker, my_zone, (choice - 1) % 5, attacker_atk);
        return;
    } else if (card >= 370 && card <= 372 && choice > 0) {
        players_[defender].monster_zones[opponent_zone]->negation_spent = true;
        attacker_atk = 0;
    } else if (card == 57 && choice > 0) {
        auto &hand = players_[defender].hand;
        const auto found = std::find_if(hand.begin(), hand.end(),
                                        [](const CardInstance &c) { return c.id == 57 || c.id == 1901; });
        if (found != hand.end()) {
            players_[defender].graveyard.push_back(*found);
            hand.erase(found);
            kuriboh_shield_ = defender;
        }
    }
    continue_battle(attacker, my_zone, opponent_zone, attacker_atk, flipped);
}

void Duel::clash_own_monsters(int side, int zone, int other_zone, int attacker_atk) {
    const auto &other = players_[side].monster_zones[other_zone];
    if (!other.has_value()) return;
    const bool defense = other->face_down || other->position == Position::Defense;
    const int stat = defense ? other->props.def() : other->props.atk();
    if (attacker_atk >= stat && !(defense && attacker_atk == stat)) destroy_monster(side, other_zone, true);
    if (!defense && attacker_atk <= stat) destroy_monster(side, zone, true);
    if (!defense || stat > attacker_atk) lose_battle_life(side, std::abs(attacker_atk - stat));
    check_life_points(side);
}

void Duel::return_monster_to_hand(int side, int zone) {
    PlayerState &target = players_[side];
    CardInstance bounced = *target.monster_zones[zone];
    strip_temp_bonus(bounced);
    clear_field_marks(bounced);
    // T4 batch 6: a controlled monster returns to its OWNER's hand.
    const int hand_owner = bounced.original_owner >= 0 ? bounced.original_owner : side;
    bounced.original_owner = -1;
    players_[hand_owner].hand.push_back(bounced);
    target.monster_zones[zone].reset();
    sweep_circles();
}

bool Duel::flip_needs_choice(const CardEffect &effect, int owner) const {
    if (!config_.choose_flip_targets || effect.ops.size() != 1) return false;
    const OpKind kind = effect.ops.front().kind;
    if (kind == OpKind::TakeControlOfStrongestOpponentMonster) {
        // Electromagnetic Bagworm: the owner picks a face-up Machine of the rival, if any.
        if (owner < 0) return true;
        for (const auto &slot : players_[1 - owner].monster_zones) {
            if (slot.has_value() && !slot->face_down && effective_race(*slot) == effect.ops.front().param) {
                return true;
            }
        }
        return false;
    }
    if (kind == OpKind::DiscardEachOtherHand) {
        // D12: Rigras Leever (handler 0x560880) asks the answering player to
        // pick from the OTHER hand. Open the window only when BOTH hands hold
        // a card (the op's own gate), so a valid pick always discards one.
        if (owner < 0) return true;
        return !players_[owner].hand.empty() && !players_[1 - owner].hand.empty();
    }
    if (kind == OpKind::PutDeckCardOnTop) {
        // Card 170 (L52): open the chooser while the controller has a deck
        // card to pick; choice 0 (first card already on top) is always legal.
        return owner < 0 || !players_[owner].deck.empty();
    }
    return kind == OpKind::DestroyStrongestOpponentMonster ||
           kind == OpKind::ReturnStrongestOpponentToHand ||
           kind == OpKind::LockOpponentMonster ||  // Dark-Eyes Illusionist
           kind == OpKind::DestroyFirstOpponentSpell;  // Armed Ninja
}

void Duel::battle_after_flip(int attacker, int my_zone, int opponent_zone,
                             int attacker_atk, bool flipped) {
    // Wall of Illusion (OnAttackedSelf, first op ReturnAttackerToHand): the
    // attacker goes back to its owner's hand once the damage was calculated
    // normally.
    bool wall = false;
    const auto &defender = players_[1 - attacker].monster_zones[opponent_zone];
    if (defender.has_value() && effects_ != nullptr) {
        const CardEffect *effect = effects_->find(defender->id);
        wall = effect != nullptr && effect->timing == EffectTiming::OnAttackedSelf &&
               !effect->ops.empty() &&
               effect->ops.front().kind == OpKind::ReturnAttackerToHand;
    }
    const auto &attacking = players_[attacker].monster_zones[my_zone];
    const std::uint16_t attacker_id = attacking.has_value() ? attacking->id : 0;
    const std::uint8_t attacker_race = attacking.has_value() ? effective_race(*attacking) : 0;
    const std::uint16_t defender_id = defender.has_value() ? defender->id : 0;
    const bool defended = defender.has_value() && defender->position == Position::Defense;
    // Read before the battle: the equip leaves with a destroyed host.
    const bool attacker_soul = has_equip(attacker, my_zone, 1182);
    const bool defender_soul = has_equip(1 - attacker, opponent_zone, 1182);
    const std::uint8_t defender_race = defender.has_value() ? effective_race(*defender) : 0;
    battle_after_flip_core(attacker, my_zone, opponent_zone, attacker_atk, flipped);
    if (over_) return;
    {
        auto &mine = players_[attacker].monster_zones[my_zone];
        auto &theirs = players_[1 - attacker].monster_zones[opponent_zone];
        const bool mine_alive = mine.has_value() && mine->id == attacker_id;
        const bool theirs_alive = theirs.has_value() && theirs->id == defender_id;
        if (mine_alive && !theirs_alive) note_battle_kill(attacker, my_zone, 1 - attacker, defender_id);
        if (theirs_alive && !mine_alive) note_battle_kill(1 - attacker, opponent_zone, attacker, attacker_id);
        // Sword of Dragon's Soul: the Dragon it fought dies when the Battle Phase ends.
        if (attacker_soul && theirs_alive && defender_race == 1) theirs->doomed_after_battle = true;
        if (defender_soul && mine_alive && attacker_race == 1) mine->doomed_after_battle = true;
        if (attacker_id == 1231 && theirs_alive) {  // Rocket Warrior: -500 ATK this turn
            const int drop = std::min(500, theirs->props.atk());
            theirs->props.atk_stored = static_cast<std::uint16_t>(theirs->props.atk_stored - drop / 10);
            theirs->temp_atk -= drop;
        }
        if (flipped && theirs_alive && defender_id == 762) infest(1 - attacker, opponent_zone);
    }
    auto &survivor = players_[attacker].monster_zones[my_zone];
    if (survivor.has_value() && survivor->id == attacker_id) {
        if (defender_id == 393 && attacker_race != 7 && survivor->sting_turns == 0) {
            survivor->sting_turns = 3;  // Steel Scorpion, non-Machine attacker
        }
        if (defender_id == 609 && attacker_race != 2) survivor->stun_turns = 2;  // Electric Lizard
    }
    auto &held_ground = players_[1 - attacker].monster_zones[opponent_zone];
    if (defender_id == 1201 && defended && held_ground.has_value() && held_ground->id == 1201) {
        held_ground->position = Position::Attack;  // Big Shield Gardna
        recompute_terrain();
    }
    if (attacker_id == 255 || defender_id == 255) {  // Dimensional Warrior
        remove_from_play(attacker, my_zone, attacker_id);
        remove_from_play(1 - attacker, opponent_zone, defender_id);
    }
    if (wall && !over_ && players_[attacker].monster_zones[my_zone].has_value()) {
        return_monster_to_hand(attacker, my_zone);
    }
}

void Duel::battle_after_flip_core(int attacker, int my_zone, int opponent_zone,
                                  int attacker_atk, bool flipped) {
    PlayerState &attacker_side = players_[attacker];
    const int target_player = 1 - attacker;
    PlayerState &target_side = players_[target_player];
    auto &target_slot = target_side.monster_zones[opponent_zone];
    bool attacker_gone = false;
    if (flipped) {
        // The flip effect may remove a combatant (Man-Eater Bug destroys
        // the attacker, Hane-Hane returns it to the hand). A missing target
        // fizzles the battle; a missing attacker does not stop the flipped
        // monster from taking the hit (attacker_gone, below). Any self-trigger
        // the effect queued drains when the caller's action finishes
        // (open_next_self_trigger, unchanged funnel).
        if (over_) return;
        if (!target_slot.has_value()) return;
        // Original: the battle result still applies to the flipped monster
        // even when its effect removed the attacker (Man-Eater Bug dies to
        // the attack AND takes the attacker with it).
        attacker_gone = !attacker_side.monster_zones[my_zone].has_value();
    }

    const bool target_defense =
        target_slot->face_down || target_slot->position == Position::Defense;
    const std::uint16_t target_id = target_slot->id;
    std::uint16_t attacker_id = 0;
    int target_bonus = 0;
    bool pierces = false;
    bool rocket = false;
    if (continuous_active_for(Continuous::MirrorWall, target_player)) attacker_atk /= 2;
    if (!attacker_gone) {
        const CardInstance &attacking = *attacker_side.monster_zones[my_zone];
        attacker_id = attacking.id;
        pierces = attacking.id == 1341 ||  // Mad Sword Beast
                  has_equip(attacker, my_zone, 1313) || has_equip(attacker, my_zone, 1540);
        rocket = attacking.id == 1231;     // Rocket Warrior: unharmed on its own attack
        if (attacking.id == 477 &&         // Insect Soldiers of the Sky vs WIND
            effective_attribute(*target_slot) == static_cast<std::uint8_t>(Attribute::Wind)) {
            attacker_atk += 1000;
        }
        if (has_equip(attacker, my_zone, 657)) attacker_atk += target_slot->props.atk() / 2;  // Metalmorph
        // Kinetic Soldier: +2000 ATK/DEF while battling a Warrior.
        if (attacking.id == 1253 && effective_race(*target_slot) == 15) attacker_atk += 2000;
        if (target_id == 1253 && effective_race(attacking) == 15) target_bonus = 2000;
    }
    if (target_defense) {
        // Mirror Wall 1099: ATK halving - when defender has Mirror Wall equipped,
        // the attacker's ATK is halved for battle damage comparison.
        // Mirror Wall 1099 is NOT ported on purpose: the binary implements no
        // effect for it. Its row in the 0x5aaa38 handler table (row 238) holds
        // only the shared no-op can-activate stub (0x56e530: xor ax,ax; ret,
        // also used by cards 55/1093), the stat dispatch FUN_00546bd3 has no
        // 0x44b case, FUN_00546470 holds no halving form, and the battle
        // damage head FUN_0057e440 reads the attacker ATK straight from the
        // 0x547c60 getter with no halving step. An earlier attempt invented a
        // halving keyed on the defender monster's id (1099 is a trap and can
        // never be a monster) and was reverted.
        const int target_def = target_slot->props.def() + target_bonus;
        if (attacker_atk > target_def) {
            // Piercing (FUN_00539ac0): the excess reaches the defender's Life Points.
            if (pierces && lose_battle_life(target_player, attacker_atk - target_def)) {
                on_battle_damage_dealt(attacker, attacker_id);
                check_life_points(target_player);
            }
            const bool slayed = is_slate_family(target_slot->id);
            if (!relinquished_guard(target_player, opponent_zone)) {
                destroy_monster(target_player, opponent_zone, true);
                if (slayed) apply_slayer_debuff(attacker, my_zone);
                apply_zombyra_debuff(attacker, my_zone);
            }
        } else if (attacker_atk < target_def && !attacker_gone && !rocket) {
            // Nobody is destroyed: the ATTACKER's controller pays the gap.
            // DECODED from Yugi_Pc.exe FUN_0057e440 (0x57e4f8-0x57e4fc):
            // DEF>ATK in Defence -> subtract DEF-ATK from the attacker's
            // side, with no 0x808 damage-to-defender flag. This matches
            // the 1500-into-2000 = 500 rule; the earlier label as a
            // "user rule" is now binary-backed.
            if (lose_battle_life(attacker, target_def - attacker_atk)) {
                on_battle_damage_dealt(target_player, target_id);
            }
            check_life_points(attacker);
        }
        // Equal: the defender survives and no damage is dealt.
    } else {
        const int target_atk = target_slot->props.atk() + target_bonus;
        if (attacker_atk > target_atk) {
            // Relinquished holding a monster: that monster dies instead and the damage is also
            // inflicted on the attacker's controller (text; the exe routine was not read).
            const HeldMonster *held = held_of(target_player, opponent_zone);
            // D11 (L81): only a Relinquished-style hold reflects; a card 1242
            // hold is storage only (its reflection clause is undecoded).
            const bool reflects = held != nullptr && held->relinquished_style &&
                                  target_slot->id == 730;
            const bool slayed = is_slate_family(target_slot->id);
            if (!relinquished_guard(target_player, opponent_zone)) {
                destroy_monster(target_player, opponent_zone, true);
                if (slayed) apply_slayer_debuff(attacker, my_zone);
                apply_zombyra_debuff(attacker, my_zone);
            }
            if (lose_battle_life(target_player, attacker_atk - target_atk)) {
                on_battle_damage_dealt(attacker, attacker_id);
            }
            if (reflects) {
                players_[attacker].life_points -= attacker_atk - target_atk;
                check_life_points(attacker);
            }
            check_life_points(target_player);
        } else if (attacker_atk < target_atk && !rocket) {
            const bool slayed = is_slate_family(attacker_side.monster_zones[my_zone]->id);
            destroy_monster(attacker, my_zone, true);
            if (slayed) apply_slayer_debuff(target_player, opponent_zone);
            if (lose_battle_life(attacker, target_atk - attacker_atk)) {
                on_battle_damage_dealt(target_player, target_id);
            }
            check_life_points(attacker);
        } else if (attacker_atk == target_atk && attacker_atk != 0) {
            // FUN_00539ac0 (reference f539ac0): a 0 vs 0 clash destroys nothing.
            destroy_monster(target_player, opponent_zone, true);
            if (!rocket) destroy_monster(attacker, my_zone, true);
        }
    }
}

ActionError Duel::attack(int my_zone, int opponent_zone) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Battle) return ActionError::WrongPhase;
    // T4b-2: attack lock (Swords). Checked after the phase gate, before
    // any zone/monster legality; a rejection consumes nothing (no
    // `attacked` flag, no defender window, no damage).
    if (attack_locked_turns_[current_] > 0) return ActionError::AttackLocked;
    // The player who opens the duel never attacks on that first turn (it
    // could hit the life points directly); the second player already can.
    if (opening_turn_) return ActionError::AttackLocked;
    if (my_zone < 0 || my_zone >= 5) return ActionError::InvalidTarget;

    sweep_circles();
    PlayerState &attacker_side = players_[current_];
    auto &attacker_slot = attacker_side.monster_zones[my_zone];
    if (!attacker_slot.has_value()) return ActionError::InvalidTarget;
    if (attacker_slot->circle_locked) return ActionError::AttackLocked;  // Spellbinding Circle
    if (attacker_slot->attack_locked) return ActionError::AttackLocked;  // Dark-Eyes Illusionist
    if (attacker_slot->shadow_locked) return ActionError::AttackLocked;   // Shadow Spell 1244
    if (equip_attack_locked(current_, my_zone)) return ActionError::AttackLocked;  // D11 (L101) 1047/1419/1548
    if (restrict_blocks(*attacker_slot)) return ActionError::AttackLocked;  // Thousand-Eyes Restrict
    if (attacker_slot->face_down) return ActionError::CannotAttackFaceDown;
    if (attacker_slot->position == Position::Defense && attacker_slot->id != 796) {  // Total Defense Shogun
        return ActionError::CannotAttackDefense;
    }
    if (attacker_slot->attacked_this_turn) return ActionError::AlreadyAttacked;
    if (attacker_slot->stun_turns == 1) return ActionError::AttackLocked;  // Electric Lizard
    if (!attack_cost_payable(current_, my_zone)) return ActionError::AttackLocked;
    // Zombyra the Dark cannot attack the Life Points directly.
    if (attacker_slot->id == 1523 && opponent_zone == -1) return ActionError::AttackLocked;

    // Validate the target up front so an invalid attack can neither open a
    // trigger window nor (T4a deviation, deliberate) burn the attack.
    if (opponent_zone < -1 || opponent_zone >= 5) {
        return ActionError::InvalidTarget;
    }
    const int target_player = 1 - current_;
    if (opponent_zone >= 0 &&
        !players_[target_player].monster_zones[opponent_zone].has_value()) {
        return ActionError::InvalidTarget;
    }
    // A direct attack is only legal against an empty monster row: with any
    // defender on the field the attacker must name a monster.
    if (opponent_zone == -1) {
        for (const auto &defender : players_[target_player].monster_zones) {
            if (defender.has_value()) return ActionError::InvalidTarget;
        }
    }

    last_attack_ = {last_attack_.seq + 1, current_, my_zone, opponent_zone};

    // Continuous cards: Gravity Bind, Messenger of Peace, Insect Barrier,
    // Vengeful Bog Spirit, The Dark Door and Toll restrict the attack...
    if (attack_blocked_by_continuous(current_, *attacker_slot)) return ActionError::AttackLocked;
    ++attacks_this_turn_[current_];
    pay_attack_cost(current_, my_zone);
    if (over_) return ActionError::None;
    // ...Toll charges it and Gravekeeper's Servant mills the attacker's deck.
    if (continuous_active(Continuous::Toll)) players_[current_].life_points -= 500;
    // Jirai Gumo: "when you attack with this card, toss a coin and call it": a wrong call halves
    // the attacker's Life Points before the attack (the call is automatic in the port).
    if (attacker_slot->id == 366) {
        std::uniform_int_distribution<int> pick(0, 1);
        const int call = pick(rng_);
        if (toss_coin(current_, 366, call) != call) {
            players_[current_].life_points -= players_[current_].life_points / 2;
            check_life_points(current_);
        }
    }
    // Fairy Box: each attack of the rival tosses a coin; a right call makes the attacker's ATK 0.
    if (continuous_active_for(Continuous::FairyBox, target_player)) {
        std::uniform_int_distribution<int> pick(0, 1);
        const int call = pick(rng_);
        if (toss_coin(target_player, 1424, call) == call) {
            const int atk = attacker_slot->props.atk();
            attacker_slot->props.atk_stored = 0;
            attacker_slot->temp_atk -= atk;  // restored by the end-of-turn strip
        }
    }
    if (continuous_active_for(Continuous::GravekeepersServant, target_player) &&
        !players_[current_].deck.empty()) {
        players_[current_].graveyard.push_back(players_[current_].deck.front());
        players_[current_].deck.erase(players_[current_].deck.begin());
    }

    // T4b: a set spell/trap of the DEFENDER with an OnAttackDeclared effect
    // interrupts the attack before any damage.
    if (effects_ != nullptr) {
        for (int z = 0; z < 5; ++z) {
            const auto &slot = players_[target_player].spell_trap_zones[z];
            if (!slot.has_value() || !slot->face_down) continue;
            const CardEffect *effect = effects_->find(slot->id);
            if (effect != nullptr &&
                effect->timing == EffectTiming::OnAttackDeclared) {
                // T4b-5 defensive reset: the cancel marker is consumed by
                // the activation that sets it; clearing it here makes a
                // stray set (a CancelPendingAttack op in a NON-attack
                // window's effect) structurally unable to cancel a future
                // attack.
                pending_attack_cancelled_ = false;
                window_.timing = EffectTiming::OnAttackDeclared;
                window_.open = true;
                window_.owner = target_player;
                window_.attack_player = current_;
                window_.attack_zone = my_zone;
                window_.attack_target = opponent_zone;
                // No damage yet and the attacker is NOT yet marked: the
                // attack is pending until the window closes.
                return ActionError::None;
            }
        }
    }

    mark_attacked(*attacker_slot);
    resolve_attack_damage(current_, my_zone, opponent_zone);
    // T4b-2: the destruction this battle caused may have queued self
    // triggers (the defender's/attacker's Sangan style effects); with no
    // other window open they open now — after the damage fully resolved.
    open_next_self_trigger();
    return ActionError::None;
}

void Duel::set_equip_attribute_choice(int player, int zone, std::uint8_t attribute) {
    auto &slot = players_[player].spell_trap_zones[zone];
    if (!slot.has_value() || slot->id != 1448) return;
    slot->attribute_choice = attribute <= 6 ? attribute : 0;
    recompute_equips();
}

void Duel::set_equip_stat_choice(int player, int zone, std::uint8_t choice) {
    auto &slot = players_[player].spell_trap_zones[zone];
    if (!slot.has_value() || slot->id != 962) return;
    slot->stat_choice = (choice == 1 || choice == 2) ? choice : 0;
    recompute_equips();
}

void Duel::set_life_points(int player, int life_points) {
    players_[player].life_points = life_points;
    check_life_points(player);
}

int Duel::apply_effect_for_test(int owner, const CardEffect &effect) {
    return resolve_effect(owner, effect);
}

void Duel::set_spell_trap_face_up(int player, int zone, CardInstance card) {
    if (player < 0 || player > 1 || zone < 0 || zone >= 5) return;
    card.face_down = false;
    card.set_this_turn = false;
    players_[player].spell_trap_zones[zone] = std::move(card);
}

void Duel::set_fusion_deck(int player, std::vector<CardInstance> cards) {
    if (player < 0 || player > 1) return;
    players_[static_cast<std::size_t>(player)].fusion_deck = std::move(cards);
}

std::vector<Duel::FusionOption> Duel::fusion_options() const {
    std::vector<FusionOption> options;
    if (fusion_ == nullptr || over_ || window_.open) return options;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) return options;
    const PlayerState &state = players_[current_];

    const bool has_spell = std::any_of(
        state.hand.begin(), state.hand.end(), [](const CardInstance &card) {
            return card.id == kPolymerizationCardId;
        });
    if (!has_spell) return options;

    int free_zones = 0;
    for (const auto &slot : state.monster_zones) free_zones += slot.has_value() ? 0 : 1;

    for (const CardInstance &candidate : state.fusion_deck) {
        // The ingredients are interchangeable, so taking the first unused
        // physical copy of each required id is enough to answer "is this
        // possible, and with which cards?". Hand copies are preferred so a
        // fusion never eats a body the player already committed to the field
        // unless the field copy is the only one (S21.5 policy, documented).
        for (const FusionRecipe &candidate_recipe : fusion_->recipes()) {
            if (candidate_recipe.result != candidate.id) continue;
            std::vector<bool> used_hand(state.hand.size(), false);
            std::array<bool, 5> used_zone{false, false, false, false, false};
            FusionOption option;
            option.result = candidate.id;
            option.count = candidate_recipe.material_count;
            int field_materials = 0;
            bool ok = true;
            for (std::size_t slot = 0; slot < candidate_recipe.material_count; ++slot) {
                const std::uint16_t needed = candidate_recipe.materials[slot];
                std::size_t hand_pick = state.hand.size();
                for (std::size_t i = 0; i < state.hand.size(); ++i) {
                    if (used_hand[i] || state.hand[i].id != needed) continue;
                    hand_pick = i;
                    break;
                }
                if (hand_pick != state.hand.size()) {
                    used_hand[hand_pick] = true;
                    option.materials[slot] = FusionMaterialRef{false, hand_pick};
                    continue;
                }
                int zone_pick = -1;
                for (int z = 0; z < 5; ++z) {
                    if (used_zone[static_cast<std::size_t>(z)]) continue;
                    const auto &slot_card = state.monster_zones[static_cast<std::size_t>(z)];
                    if (!slot_card.has_value() || slot_card->id != needed) continue;
                    zone_pick = z;
                    break;
                }
                if (zone_pick < 0) {
                    ok = false;
                    break;
                }
                used_zone[static_cast<std::size_t>(zone_pick)] = true;
                option.materials[slot] = FusionMaterialRef{true, static_cast<std::size_t>(zone_pick)};
                ++field_materials;
            }
            // The result needs a zone: either one that was already free, or
            // one the field materials vacate (S21.5). Another recipe for the
            // same result is only tried when this one cannot be paid for.
            if (!ok || free_zones + field_materials < 1) continue;
            options.push_back(option);
            break;
        }
    }
    return options;
}

// S21.2/S21.5: the Polymerization special summon with materials taken from
// the hand and/or the current player's monster row.
ActionError Duel::fusion_summon(std::uint16_t result_id,
                                const std::vector<FusionMaterialRef> &materials) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    PlayerState &state = players_[current_];

    // Every chosen ref must name a physical card of THIS player, and no card
    // can fill two ingredient slots (ids alone would not catch that: two
    // copies of one card look identical).
    std::vector<std::size_t> hand_slots;
    std::vector<int> field_zones;
    for (const FusionMaterialRef &ref : materials) {
        if (ref.from_field) {
            if (ref.index >= state.monster_zones.size()) {
                return ActionError::InvalidFusionMaterials;
            }
            if (!state.monster_zones[ref.index].has_value()) {
                return ActionError::InvalidFusionMaterials;
            }
            if (std::find(field_zones.begin(), field_zones.end(),
                          static_cast<int>(ref.index)) != field_zones.end()) {
                return ActionError::InvalidFusionMaterials;
            }
            field_zones.push_back(static_cast<int>(ref.index));
        } else {
            if (ref.index >= state.hand.size()) {
                return ActionError::HandIndexOutOfRange;
            }
            if (std::find(hand_slots.begin(), hand_slots.end(), ref.index) !=
                hand_slots.end()) {
                return ActionError::InvalidFusionMaterials;
            }
            hand_slots.push_back(ref.index);
        }
    }

    // Polymerization must be in the hand. The player only picks ingredients,
    // so which copy of the spell is consumed is not part of the request.
    const auto spell = std::find_if(state.hand.begin(), state.hand.end(),
                                    [](const CardInstance &card) {
                                        return card.id == kPolymerizationCardId;
                                    });
    if (spell == state.hand.end()) return ActionError::NoPolymerization;

    // The result must sit in the Fusion Deck: a Fusion monster is summoned
    // FROM there, never invented.
    const auto target = std::find_if(
        state.fusion_deck.begin(), state.fusion_deck.end(),
        [result_id](const CardInstance &card) { return card.id == result_id; });
    if (fusion_ == nullptr || target == state.fusion_deck.end()) {
        return ActionError::NoFusionTarget;
    }

    std::vector<std::uint16_t> ids;
    ids.reserve(materials.size());
    for (const FusionMaterialRef &ref : materials) {
        ids.push_back(ref.from_field ? state.monster_zones[ref.index]->id
                                     : state.hand[ref.index].id);
    }
    if (fusion_->find(result_id, ids) == nullptr) {
        return ActionError::InvalidFusionMaterials;
    }

    // A zone must be free AFTER the field materials leave (S21.5): a full
    // field is still legal when one of the ingredients is on it. The result
    // takes the FIRST zone that is free once the materials are gone, which is
    // exactly the field-material zone when that is the lowest one.
    int zone = -1;
    for (int z = 0; z < 5; ++z) {
        const bool freed = std::find(field_zones.begin(), field_zones.end(), z) != field_zones.end();
        if (!state.monster_zones[static_cast<std::size_t>(z)].has_value() || freed) {
            zone = z;
            break;
        }
    }
    if (zone < 0) return ActionError::ZoneFull;

    CardInstance summoned = *target;
    state.fusion_deck.erase(target);

    // Field materials leave their zones first (their cards go to the GY),
    // then the hand batch (spell + hand materials) is removed by index in
    // DESCENDING order so earlier erases never shift later ones.
    for (const int field_zone : field_zones) {
        auto &slot = state.monster_zones[static_cast<std::size_t>(field_zone)];
        if (slot.has_value()) {
            // T4 batch 6: a controlled monster belongs to its owner's graveyard.
            CardInstance material = *slot;
            const int grave_owner =
                material.original_owner >= 0 ? material.original_owner : current_;
            material.original_owner = -1;
            players_[grave_owner].graveyard.push_back(material);
        }
        slot.reset();
    }
    std::vector<std::size_t> doomed;
    doomed.reserve(hand_slots.size() + 1);
    doomed.push_back(static_cast<std::size_t>(spell - state.hand.begin()));
    doomed.insert(doomed.end(), hand_slots.begin(), hand_slots.end());
    std::sort(doomed.begin(), doomed.end(), std::greater<std::size_t>());
    for (const std::size_t index : doomed) {
        state.graveyard.push_back(state.hand[index]);
        state.hand.erase(state.hand.begin() + static_cast<long>(index));
    }

    summoned.face_down = false;
    summoned.position = Position::Attack;
    summoned.set_this_turn = false;
    summoned.summoned_this_turn = true;  // no position change this turn
    summoned.position_changed_this_turn = false;
    summoned.attacked_this_turn = false;
    // A fusion IS a Special Summon, so the turn's normal summon survives;
    // the flag also drives the summon effect the original shows for special
    // summons (PocEvent.MonsterSummoned.special).
    summoned.special_summoned = true;
    state.monster_zones[static_cast<std::size_t>(zone)] = summoned;
    // A special summon is still a summon: the opponent's OnSummon window
    // opens exactly as it does for a normal one.
    maybe_open_summon_window(current_, zone);
    return ActionError::None;
}
void Duel::record_action(const std::string &line) { actionLog_.push_back(line); }

void Duel::log_control_change(int from, int to, std::uint16_t card_id) {
    controlChanges_.push_back(ControlChange{next_control_seq_++, from, to, card_id});
    if (controlChanges_.size() > kMaxActivations) {
        controlChanges_.erase(controlChanges_.begin());
    }
}

void Duel::log_activation(int player, std::uint16_t card_id, ActivationKind kind, int zone) {
    activations_.push_back(Activation{next_activation_seq_++, player, card_id, kind, zone});
    if (activations_.size() > kMaxActivations) activations_.erase(activations_.begin());
}

std::string Duel::replay_log() const {
    std::string out;
    for (const auto &l : actionLog_) { out += l; out += '\n'; }
    return out;
}
}  // namespace poc::duel

