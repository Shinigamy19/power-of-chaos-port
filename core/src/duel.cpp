#include "poc/duel/duel.hpp"

#include <algorithm>

namespace poc::duel {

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
    for (int i = 0; i < 5; ++i) draw_or_lose(0);
    for (int i = 0; i < 5; ++i) draw_or_lose(1);
    if (over_) return;
    begin_turn();
}

void Duel::draw_or_lose(int player) {
    PlayerState &state = players_[player];
    if (state.deck.empty()) {
        over_ = true;
        winner_ = 1 - player;
        return;
    }
    state.hand.push_back(state.deck.front());
    state.deck.erase(state.deck.begin());
}

void Duel::clear_turn_flags(PlayerState &state) {
    state.normal_summoned_this_turn = false;
    for (auto &slot : state.monster_zones) {
        if (!slot.has_value()) continue;
        slot->summoned_this_turn = false;
        slot->position_changed_this_turn = false;
        slot->attacked_this_turn = false;
        slot->set_this_turn = false;
    }
    // Spell/trap timing (T4b): the set-this-turn flag clears on the
    // CONTROLLER's own next turn (same per-player lifecycle as monsters).
    // Consequence (documented simplification): a trap set on turn N becomes
    // activatable only after the controller's next turn begins, one round
    // stricter than the real game's "next game turn".
    for (auto &slot : state.spell_trap_zones) {
        if (!slot.has_value()) continue;
        slot->set_this_turn = false;
    }
}

void Duel::begin_turn() {
    clear_turn_flags(players_[current_]);
    phase_ = Phase::Draw;
    const bool skip = first_turn_ && config_.first_player_skips_draw;
    first_turn_ = false;
    if (!skip) {
        draw_or_lose(current_);
    }
    if (over_) return;
    phase_ = Phase::Standby;
    phase_ = Phase::Main1;
}

ActionError Duel::end_turn() {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Battle && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    phase_ = Phase::End;
    current_ = 1 - current_;
    begin_turn();
    return ActionError::None;
}

ActionError Duel::enter_battle() {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1) return ActionError::WrongPhase;
    phase_ = Phase::Battle;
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

    const int level = card.props.level;
    const std::size_t required = level <= 4 ? 0u : (level <= 6 ? 1u : 2u);
    if (tribute_zones.size() != required) return ActionError::InvalidTributes;
    for (int zone : tribute_zones) {
        if (zone < 0 || zone >= 5 || !state.monster_zones[zone].has_value()) {
            return ActionError::NoMonstersToTribute;
        }
    }

    for (int zone : tribute_zones) {
        state.graveyard.push_back(*state.monster_zones[zone]);
        state.monster_zones[zone].reset();
    }

    int empty_zone = -1;
    for (int z = 0; z < 5; ++z) {
        if (!state.monster_zones[z].has_value()) {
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

    state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
    card.face_down = face_down;
    card.position = face_down ? Position::Defense : position;
    card.summoned_this_turn = true;
    card.set_this_turn = face_down;
    state.monster_zones[empty_zone] = card;
    state.normal_summoned_this_turn = true;
    // T4b: a face-up summon (normal or tribute) opens the opponent's
    // OnSummon window; a face-down set is not a summon for trap purposes.
    if (!face_down) maybe_open_summon_window(current_, empty_zone);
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
    CardInstance placed = state.hand[hand_index];
    state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
    placed.face_down = true;
    placed.position = Position::Defense;
    placed.set_this_turn = true;  // trap timing rule (T4b)
    state.spell_trap_zones[empty_zone] = placed;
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
    auto &slot = state.monster_zones[zone];
    if (!slot.has_value()) return ActionError::InvalidTarget;
    if (slot->face_down) return ActionError::CannotChangeYet;  // flip summon: T4b
    if (slot->summoned_this_turn) return ActionError::CannotChangeYet;
    if (slot->position_changed_this_turn) return ActionError::AlreadyChanged;
    slot->position = slot->position == Position::Attack ? Position::Defense
                                                        : Position::Attack;
    slot->position_changed_this_turn = true;
    return ActionError::None;
}

void Duel::destroy_monster(int player, int zone) {
    PlayerState &state = players_[player];
    state.graveyard.push_back(*state.monster_zones[zone]);
    state.monster_zones[zone].reset();
}

void Duel::check_life_points(int player) {
    if (players_[player].life_points <= 0) {
        over_ = true;
        winner_ = 1 - player;
    }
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
            window_.timing = EffectTiming::OnSummon;
            window_.open = true;
            window_.owner = owner;
            window_.summoned_player = summoned_player;
            window_.summoned_zone = summoned_zone;
            return;
        }
    }
}

int Duel::resolve_effect(int owner, const CardEffect &effect) {
    int revived_zone = -1;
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
                auto it = std::find_if(
                    state.graveyard.begin(), state.graveyard.end(),
                    [](const CardInstance &c) { return c.props.is_monster(); });
                if (it == state.graveyard.end()) break;  // no monster: no-op
                int zone = -1;
                for (int z = 0; z < 5; ++z) {
                    if (!state.monster_zones[z].has_value()) {
                        zone = z;
                        break;
                    }
                }
                if (zone < 0) break;  // field full: no-op
                CardInstance revived = *it;
                state.graveyard.erase(it);
                revived.face_down = false;
                revived.position = Position::Attack;
                revived.set_this_turn = false;
                revived.summoned_this_turn = true;  // no position change this turn
                revived.position_changed_this_turn = false;
                revived.attacked_this_turn = false;
                state.monster_zones[zone] = revived;
                revived_zone = zone;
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
        }
    }
    return revived_zone;
}

ActionError Duel::activate_hand_spell(std::size_t hand_index) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Main1 && phase_ != Phase::Main2) {
        return ActionError::WrongPhase;
    }
    PlayerState &state = players_[current_];
    if (hand_index >= state.hand.size()) return ActionError::HandIndexOutOfRange;
    const CardInstance card = state.hand[hand_index];
    if (!card.props.is_spell()) return ActionError::InvalidCardType;
    const CardEffect *effect =
        effects_ != nullptr ? effects_->find(card.id) : nullptr;
    if (effect == nullptr || effect->timing != EffectTiming::Ignition) {
        return ActionError::NoEffect;
    }

    state.hand.erase(state.hand.begin() + static_cast<long>(hand_index));
    const int revived_zone = resolve_effect(current_, *effect);
    state.graveyard.push_back(card);  // the used spell goes to its GY
    // A special summon (e.g. Monster Reborn) can open the opponent's
    // OnSummon window after the activation has fully resolved.
    if (revived_zone >= 0) maybe_open_summon_window(current_, revived_zone);
    return ActionError::None;
}

std::vector<int> Duel::pending_triggers() const {
    std::vector<int> zones;
    if (!window_.open || effects_ == nullptr) return zones;
    const PlayerState &state = players_[window_.owner];
    for (int z = 0; z < 5; ++z) {
        const auto &slot = state.spell_trap_zones[z];
        if (!slot.has_value() || !slot->face_down) continue;
        const CardEffect *effect = effects_->find(slot->id);
        if (effect != nullptr && effect->timing == window_.timing) {
            zones.push_back(z);
        }
    }
    return zones;
}

ActionError Duel::activate_set_trap(int zone) {
    if (over_) return ActionError::DuelOver;
    // "Owner-only" is structural: `zone` indexes the window owner's row,
    // so only the owner's cards can be reached. No window -> wrong timing.
    if (!window_.open) return ActionError::WrongPhase;
    if (zone < 0 || zone >= 5) return ActionError::InvalidTarget;
    PlayerState &state = players_[window_.owner];
    auto &slot = state.spell_trap_zones[zone];
    if (!slot.has_value()) return ActionError::InvalidTarget;
    if (slot->set_this_turn) return ActionError::TrapJustSet;
    const CardEffect *effect =
        effects_ != nullptr ? effects_->find(slot->id) : nullptr;
    if (effect == nullptr || effect->timing != window_.timing) {
        return ActionError::NoEffect;  // no entry, or timing mismatch
    }

    CardInstance trap = *slot;
    state.spell_trap_zones[zone].reset();
    resolve_effect(window_.owner, *effect);  // reads window_ summon context
    state.graveyard.push_back(trap);
    const bool was_attack_window =
        window_.open && window_.timing == EffectTiming::OnAttackDeclared;
    const int attack_player = window_.attack_player;
    const int attack_zone = window_.attack_zone;
    const int attack_target = window_.attack_target;
    window_ = TriggerWindow{};  // any activation auto-closes the window
    if (was_attack_window) {
        resume_pending_attack(attack_player, attack_zone, attack_target);
    }
    return ActionError::None;
}

ActionError Duel::resolve_trigger_window() {
    if (over_) return ActionError::DuelOver;
    if (!window_.open) return ActionError::WrongPhase;
    const bool was_attack_window =
        window_.timing == EffectTiming::OnAttackDeclared;
    const int attack_player = window_.attack_player;
    const int attack_zone = window_.attack_zone;
    const int attack_target = window_.attack_target;
    window_ = TriggerWindow{};  // close with no activation
    if (was_attack_window) {
        resume_pending_attack(attack_player, attack_zone, attack_target);
    }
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
    return info;
}

void Duel::resume_pending_attack(int attacker_player, int my_zone,
                                 int opponent_zone) {
    if (over_) return;

    PlayerState &attacker_side = players_[attacker_player];
    auto &slot = attacker_side.monster_zones[my_zone];
    const bool attacker_intact = slot.has_value() && !slot->face_down &&
                                 slot->position == Position::Attack;
    // The attack was declared, so an intact attacker has used its attack
    // even though the window delayed the damage (documented choice).
    if (attacker_intact) slot->attacked_this_turn = true;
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

    if (opponent_zone == -1) {
        players_[target_player].life_points -= attacker_atk;
        check_life_points(target_player);
        return;
    }
    PlayerState &target_side = players_[target_player];
    auto &target_slot = target_side.monster_zones[opponent_zone];

    const bool target_defense =
        target_slot->face_down || target_slot->position == Position::Defense;
    if (target_defense) {
        const int target_def = target_slot->props.def();
        if (attacker_atk > target_def) {
            destroy_monster(target_player, opponent_zone);
        } else if (attacker_atk < target_def) {
            destroy_monster(attacker, my_zone);
            target_side.life_points -= (target_def - attacker_atk);
            check_life_points(attacker);
        }
        // Equal: the defender survives and no damage is dealt.
    } else {
        const int target_atk = target_slot->props.atk();
        if (attacker_atk > target_atk) {
            destroy_monster(target_player, opponent_zone);
            target_side.life_points -= (attacker_atk - target_atk);
            check_life_points(target_player);
        } else if (attacker_atk < target_atk) {
            destroy_monster(attacker, my_zone);
            attacker_side.life_points -= (target_atk - attacker_atk);
            check_life_points(attacker);
        } else {
            destroy_monster(target_player, opponent_zone);
            destroy_monster(attacker, my_zone);
        }
    }
}

ActionError Duel::attack(int my_zone, int opponent_zone) {
    if (over_) return ActionError::DuelOver;
    if (window_.open) return ActionError::WindowOpen;
    if (phase_ != Phase::Battle) return ActionError::WrongPhase;
    if (my_zone < 0 || my_zone >= 5) return ActionError::InvalidTarget;

    PlayerState &attacker_side = players_[current_];
    auto &attacker_slot = attacker_side.monster_zones[my_zone];
    if (!attacker_slot.has_value()) return ActionError::InvalidTarget;
    if (attacker_slot->face_down) return ActionError::CannotAttackFaceDown;
    if (attacker_slot->position == Position::Defense) {
        return ActionError::CannotAttackDefense;
    }
    if (attacker_slot->attacked_this_turn) return ActionError::AlreadyAttacked;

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

    // T4b: a set spell/trap of the DEFENDER with an OnAttackDeclared effect
    // interrupts the attack before any damage.
    if (effects_ != nullptr) {
        for (int z = 0; z < 5; ++z) {
            const auto &slot = players_[target_player].spell_trap_zones[z];
            if (!slot.has_value() || !slot->face_down) continue;
            const CardEffect *effect = effects_->find(slot->id);
            if (effect != nullptr &&
                effect->timing == EffectTiming::OnAttackDeclared) {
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

    attacker_slot->attacked_this_turn = true;
    resolve_attack_damage(current_, my_zone, opponent_zone);
    return ActionError::None;
}

void Duel::set_life_points(int player, int life_points) {
    players_[player].life_points = life_points;
    check_life_points(player);
}

}  // namespace poc::duel
