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
           DuelConfig config, std::uint32_t seed)
    : config_(config), rng_(seed) {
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
    if (phase_ != Phase::Main1) return ActionError::WrongPhase;
    phase_ = Phase::Battle;
    return ActionError::None;
}

ActionError Duel::tribute_summon(std::size_t hand_index, Position position,
                                 const std::vector<int> &tribute_zones,
                                 bool face_down) {
    if (over_) return ActionError::DuelOver;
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
    state.spell_trap_zones[empty_zone] = placed;
    return ActionError::None;
}

ActionError Duel::change_position(int zone) {
    if (over_) return ActionError::DuelOver;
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

ActionError Duel::attack(int my_zone, int opponent_zone) {
    if (over_) return ActionError::DuelOver;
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
    attacker_slot->attacked_this_turn = true;

    const int target_player = 1 - current_;
    const int attacker_atk = attacker_slot->props.atk();

    if (opponent_zone == -1) {
        players_[target_player].life_points -= attacker_atk;
        check_life_points(target_player);
        return ActionError::None;
    }
    if (opponent_zone < 0 || opponent_zone >= 5) return ActionError::InvalidTarget;
    PlayerState &target_side = players_[target_player];
    auto &target_slot = target_side.monster_zones[opponent_zone];
    if (!target_slot.has_value()) return ActionError::InvalidTarget;

    const bool target_defense =
        target_slot->face_down || target_slot->position == Position::Defense;
    if (target_defense) {
        const int target_def = target_slot->props.def();
        if (attacker_atk > target_def) {
            destroy_monster(target_player, opponent_zone);
        } else if (attacker_atk < target_def) {
            destroy_monster(current_, my_zone);
            target_side.life_points -= (target_def - attacker_atk);
            check_life_points(current_);
        }
        // Equal: the defender survives and no damage is dealt.
    } else {
        const int target_atk = target_slot->props.atk();
        if (attacker_atk > target_atk) {
            destroy_monster(target_player, opponent_zone);
            target_side.life_points -= (attacker_atk - target_atk);
            check_life_points(target_player);
        } else if (attacker_atk < target_atk) {
            destroy_monster(current_, my_zone);
            attacker_side.life_points -= (target_atk - attacker_atk);
            check_life_points(current_);
        } else {
            destroy_monster(target_player, opponent_zone);
            destroy_monster(current_, my_zone);
        }
    }
    return ActionError::None;
}

void Duel::set_life_points(int player, int life_points) {
    players_[player].life_points = life_points;
    check_life_points(player);
}

}  // namespace poc::duel
