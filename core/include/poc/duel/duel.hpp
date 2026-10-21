#pragma once

#include <array>
#include <cstdint>
#include <optional>
#include <random>
#include <vector>

#include "poc/duel/cards.hpp"
#include "poc/duel/effects.hpp"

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
    // T4b additions (appended; existing values keep their positions).
    NoEffect,      // card has no entry (or no Ignition entry) in the table
    TrapJustSet,   // trap cannot activate the turn it was set
    WindowOpen,    // a trigger window must be resolved first
};

// Era-2003 Power of Chaos duel rules: turn structure, normal/tribute
// summons, sets, position changes, battle damage, deck-out and life-point
// win conditions (T4a), plus immediate-effect spell/trap activation and
// trigger windows without a chain stack (T4b).
class Duel {
public:
    // `effects` is a NON-OWNING pointer that must outlive the Duel; nullptr
    // (the default, so every pre-T4b call site compiles unchanged) means
    // vanilla behavior: no windows ever open and hand spells have no effect.
    Duel(std::vector<CardInstance> deck_p1, std::vector<CardInstance> deck_p2,
         DuelConfig config, std::uint32_t seed,
         const EffectTable *effects = nullptr);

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

    // --- T4b: effects and trigger windows ---
    // Activate a normal spell from hand (Main1/Main2 only). Its Ignition
    // effect resolves immediately; the card then goes to the owner's
    // graveyard. Returns NoEffect when the card has no Ignition entry (or
    // the table is null) and WindowOpen while a trigger window is open.
    ActionError activate_hand_spell(std::size_t hand_index);
    // True while an OnSummon/OnAttackDeclared window is waiting; all turn,
    // phase, summon and attack actions return WindowOpen until it closes.
    bool trigger_window_open() const { return window_.open; }
    // Zones (of the WINDOW OWNER's spell/trap row) holding a face-down card
    // whose effect timing matches the open window. Candidates only: the
    // set-this-turn legality is enforced by activate_set_trap, not filtered
    // here. Empty while no window is open.
    std::vector<int> pending_triggers() const;
    // Activate the set trap in `zone` (indexes the window OWNER's row).
    // Valid only while a window is open; resolves the effect, sends the
    // trap to its owner's graveyard and closes the window. Timing must match
    // the window; traps set this turn are rejected with TrapJustSet.
    ActionError activate_set_trap(int zone);
    // Close the open window with no activation. A pending attack resumes
    // automatically (and resolves or fizzles) in both this path and after
    // an activation.
    ActionError resolve_trigger_window();

    // --- T5: read-only view of the open trigger window (AI + tests) ---
    // `trigger_window_open` and `pending_triggers` expose neither the
    // window KIND (OnSummon vs OnAttackDeclared need different AI
    // responses) nor the summon/attack context (whose monster, which
    // zone), and no existing read can reconstruct them: the summoned
    // monster's zone is not derivable from the field when several
    // monsters are present. Mirrors the private TriggerWindow verbatim;
    // returns nullopt while no window is open. Read-only, no behavior
    // change.
    struct TriggerWindowInfo {
        EffectTiming timing{EffectTiming::Ignition};
        int owner{-1};            // player who may activate
        int summoned_player{-1};  // OnSummon: whose monster was summoned
        int summoned_zone{-1};    // OnSummon: zone of the summoned monster
        int attack_player{-1};    // OnAttackDeclared: attacking player
        int attack_zone{-1};      // OnAttackDeclared: attacker's monster zone
        int attack_target{-1};    // OnAttackDeclared: target zone or -1
    };
    std::optional<TriggerWindowInfo> trigger_window() const;

private:
    // One trigger window at a time (era-2003: no chain stack). For
    // OnAttackDeclared it also carries the still-pending attack.
    struct TriggerWindow {
        EffectTiming timing{EffectTiming::Ignition};
        bool open{false};
        int owner{-1};            // player who may activate
        int summoned_player{-1};  // OnSummon: whose monster was summoned
        int summoned_zone{-1};    // OnSummon: zone of the summoned monster
        int attack_player{-1};    // OnAttackDeclared: attacking player
        int attack_zone{-1};      // OnAttackDeclared: attacker's monster zone
        int attack_target{-1};    // OnAttackDeclared: target zone or -1
    };

    void begin_turn();
    void draw_or_lose(int player);
    void clear_turn_flags(PlayerState &state);
    ActionError tribute_summon(std::size_t hand_index, Position position,
                               const std::vector<int> &tribute_zones,
                               bool face_down);
    void destroy_monster(int player, int zone);
    void check_life_points(int player);
    // T4b helpers.
    // Opens an OnSummon window for `summoned_player`'s opponent if any of
    // their face-down spell/trap zones holds an OnSummon effect.
    void maybe_open_summon_window(int summoned_player, int summoned_zone);
    // Resolves every op of `effect` with `owner` as controller (immediately,
    // no chain). Returns the zone of a monster special summoned by the
    // effect, or -1.
    int resolve_effect(int owner, const CardEffect &effect);
    // Closes the OnAttackDeclared window and resolves the stored attack:
    // the attacker, if it still exists face-up in attack position, is marked
    // as having attacked and damage resolves like T4a; otherwise the attack
    // fizzles silently with no damage. The attack context is passed by the
    // caller because the window state is already cleared on close.
    void resume_pending_attack(int attacker_player, int my_zone,
                               int opponent_zone);
    // T4a battle damage, factored out of attack() so the pending-attack
    // resume shares the exact same rules. Assumes all checks passed.
    void resolve_attack_damage(int attacker, int my_zone, int opponent_zone);

    DuelConfig config_;
    PlayerState players_[2];
    int current_{0};
    Phase phase_{Phase::Draw};
    bool first_turn_{true};
    bool over_{false};
    int winner_{-1};
    std::mt19937 rng_;
    const EffectTable *effects_{nullptr};
    TriggerWindow window_;
};

}  // namespace poc::duel
