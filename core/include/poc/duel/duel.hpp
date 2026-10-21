#pragma once

#include <array>
#include <cstdint>
#include <optional>
#include <random>
#include <vector>

#include "poc/duel/cards.hpp"

namespace poc::duel {

// Engine identity string surfaced through JNI.
const char *engine_version();

int starting_life_points();

enum class Phase : std::uint8_t { Draw, Standby, Main1, Battle, Main2, End };

enum class Position : std::uint8_t { Attack, Defense };

struct CardInstance {
    std::uint16_t id{0};
    CardProps props{};
    Position position{Position::Attack};
    bool face_down{false};
    bool set_this_turn{false};               // placed face-down this turn
    bool summoned_this_turn{false};          // normal/tribute/set summon this turn
    bool position_changed_this_turn{false};
    bool attacked_this_turn{false};
};

struct PlayerState {
    int life_points{8000};
    std::vector<CardInstance> deck;  // front = top of deck
    std::vector<CardInstance> hand;
    std::vector<CardInstance> graveyard;
    std::array<std::optional<CardInstance>, 5> monster_zones;
    std::array<std::optional<CardInstance>, 5> spell_trap_zones;
    bool normal_summoned_this_turn{false};
};

struct DuelConfig {
    // Assumption (documented in the ODD log): the first player skips their
    // opening draw, matching the movie-era Power of Chaos presentation.
    // Kept as a rule flag so evidence can flip it without API changes.
    bool first_player_skips_draw{true};
    // Deterministic decks for tests and simulations (order = top first).
    bool shuffle_decks{true};
};

enum class ActionError : std::uint8_t {
    None,
    DuelOver,
    WrongPhase,
    NoCardInHand,
    HandIndexOutOfRange,
    InvalidCardType,
    ZoneFull,
    AlreadySummoned,
    InvalidTributes,
    NoMonstersToTribute,
    CannotChangeYet,
    AlreadyChanged,
    CannotAttackFaceDown,
    CannotAttackDefense,
    AlreadyAttacked,
    InvalidTarget,
};

// Era-2003 Power of Chaos duel rules without scripted card effects:
// turn structure, normal/tribute summons, sets, position changes, battle
// damage, deck-out and life-point win conditions. Spell/trap activation and
// effect resolution arrive with the effect engine (T4b).
class Duel {
public:
    Duel(std::vector<CardInstance> deck_p1, std::vector<CardInstance> deck_p2,
         DuelConfig config, std::uint32_t seed);

    // Shuffles both decks, deals five cards each and opens the first turn.
    void start();

    Phase phase() const { return phase_; }
    int current_player() const { return current_; }
    bool over() const { return over_; }
    int winner() const { return winner_; }  // -1 while the duel is running

    const PlayerState &player(int index) const { return players_[index]; }
    const std::optional<CardInstance> &monster_slot(int player, int zone) const {
        return players_[player].monster_zones[zone];
    }

    // Test/simulation hook; the UI will not need it.
    void set_life_points(int player, int life_points);

    ActionError end_turn();
    ActionError enter_battle();
    ActionError normal_summon(std::size_t hand_index, Position position,
                              const std::vector<int> &tribute_zones);
    ActionError set_monster(std::size_t hand_index,
                            const std::vector<int> &tribute_zones);
    ActionError set_spell_trap(std::size_t hand_index);
    ActionError change_position(int zone);
    // opponent_zone == -1 means a direct attack.
    ActionError attack(int my_zone, int opponent_zone);

private:
    void begin_turn();
    void draw_or_lose(int player);
    void clear_turn_flags(PlayerState &state);
    ActionError tribute_summon(std::size_t hand_index, Position position,
                               const std::vector<int> &tribute_zones,
                               bool face_down);
    void destroy_monster(int player, int zone);
    void check_life_points(int player);

    DuelConfig config_;
    PlayerState players_[2];
    int current_{0};
    Phase phase_{Phase::Draw};
    bool first_turn_{true};
    bool over_{false};
    int winner_{-1};
    std::mt19937 rng_;
};

}  // namespace poc::duel
