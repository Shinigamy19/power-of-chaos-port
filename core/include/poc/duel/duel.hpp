#pragma once

#include <array>
#include <cstdint>
#include <optional>
#include <random>
#include <string>
#include <vector>

#include "poc/duel/cards.hpp"
#include "poc/duel/continuous.hpp"
#include "poc/duel/rituals.hpp"
#include "poc/duel/effects.hpp"
#include "poc/duel/fusion.hpp"

namespace poc::duel {

// Engine identity string surfaced through JNI.
const char *engine_version();

int starting_life_points();

enum class Phase : std::uint8_t { Draw, Standby, Main1, Battle, Main2, End };

enum class Position : std::uint8_t { Attack, Defense };

// S21.2: Polymerization's id in the master catalog - the spell that turns
// a recipe into a Special Summon.
constexpr std::uint16_t kPolymerizationCardId = 1003;

struct CardInstance {
    std::uint16_t id{0};
    CardProps props{};
    Position position{Position::Attack};
    bool face_down{false};
    bool set_this_turn{false};               // placed face-down this turn
    bool summoned_this_turn{false};          // normal/tribute/set summon this turn
    bool position_changed_this_turn{false};
    bool attacked_this_turn{false};
    // T52 / S15.1: TRUE when this instance reached the field through an
    // EFFECT (SpecialSummonFromGraveyard, e.g. Monster Reborn) instead of a
    // normal/tribute/set summon. The original shows the summon shine ONLY
    // for these (the user's report, L84/L86): the UI reads it through the
    // state JSON and the diff detector turns it into
    // PocEvent.MonsterSummoned(special = true). Permanent for the instance:
    // a summon happens once, so no turn-flag clearing (a destroyed and
    // re-summoned monster is a different instance).
    bool special_summoned{false};
    // T4 batch 6 (Change of Heart): -1 while the card stands on its OWNER's
    // side; otherwise the index of the player who owns it while another
    // player controls it. Whatever sends the card to a graveyard or a hand
    // routes it to this owner, and the turn end gives it back.
    int original_owner{-1};
    // Snatch Steal 1068: this monster is held by the equip, not borrowed for a turn; it goes home
    // when the equip leaves (the reference's control-equip link, f54c930 / f55be00).
    bool snatched{false};
    // Reinforcements / Castle Walls: the temporary bonus currently applied
    // to props (real points, undone when the turn ends or the card leaves
    // the field).
    int temp_atk{0};
    int temp_def{0};
    // Spellbinding Circle: a monster with `circle_locked` cannot attack or
    // change position; the face-up Circle itself records the monster it
    // binds (side and zone of the monster row), -1 on every other card.
    bool circle_locked{false};
    // Ground Collapse 1320: the monster zones it blocks, bit side * 5 + zone (0 on every other card).
    std::uint16_t blocked_zones{0};
    // DNA Surgery 1145 / The Regulation of Tribe 1146: the monster Type its controller named on
    // activation, 1..20 like the catalog's type_code (0 on every other card).
    std::uint8_t chosen_race{0};
    int bound_side{-1};
    int bound_zone{-1};
    // What a face-up spell/trap card bound to a monster is: 1 = Spellbinding
    // Circle, 2 = an equip spell; 0 = not bound.
    int bind_kind{0};
    // Equips: the ATK / DEF the attached equip spells currently add to this
    // monster (real points). Recomputed with the terrain.
    int equip_atk{0};
    int equip_def{0};
    // Stim-Pack 1060 / Metalmorph 657: number of own Standby Phases that
    // passed while this equip stayed on the field (FUN_00546470 default path
    // accumulates 0x1f4 = 500 per Standby). Incremented in standby_effects.
    std::uint8_t standby_count{0};
    // Scroll of Bewitchment 1448: the attribute its controller chose at
    // activation (1 Light .. 6 Wind). The original keeps the choice in bits
    // 11..13 of the S/T zone record's state word (stat case 0x546db6 reads
    // ((zone_state >> 11) & 7)); the activation chooser is not ported yet, so
    // 0 (no choice) means the rewrite stays inactive.
    std::uint8_t attribute_choice{0};
    // 7 Completed 962: the ATK/DEF pick its controller made at activation
    // (1 = ATK, 2 = DEF), read by the stat case 0x546c7e from the same zone
    // state bits. 0 = no choice (no points). Only a Machine host gains.
    std::uint8_t stat_choice{0};
    // Vengeful Bog Spirit: this monster was flip summoned this turn.
    bool flip_summoned_this_turn{false};
    // Field spells: the ATK / DEF the active terrain currently adds to this
    // face-up monster (real points; 0 = none). Undone when the card leaves
    // the field or the terrain changes.
    int terrain_atk{0};
    int terrain_def{0};
    // Dark-Eyes Illusionist / Invitation to a Dark Sleep: `attack_locked` marks
    // the designated monster (it cannot attack, but may still change position);
    // the face-up source records the monster it binds (side and zone), -1 on
    // every other card. `sweep_circles` drops the lock when the source leaves.
    bool attack_locked{false};
    // Shadow Spell 1244: the monster it is bound to cannot attack (but may
    // still change position). A SEPARATE flag from attack_locked so the
    // monster-sourced Dark-Eyes Illusionist sweep never clears it: Shadow
    // Spell's source is a face-up Spell/Trap card, swept in sweep_circles.
    // The original blocks it in FUN_00544100 via 0x545620(side, zone, 0x4dc).
    bool shadow_locked{false};
    int lock_side{-1};
    int lock_zone{-1};
    // Relinquished / Thousand-Eyes Restrict: the once-per-turn effect was used (the original
    // rearms a flag on every face-up copy at each turn start, 0x54bab0).
    bool effect_used_this_turn{false};
    // Slate Warrior: it was flipped (+500 ATK/DEF while face-up).
    bool flip_boosted{false};
    // Slate Warrior / Electromagnetic Bagworm / Rigras Leever: how many times a monster that
    // destroyed one of them in battle lost 500 ATK and DEF (permanent while it stays).
    int slayer_debuff{0};
    // Zombyra the Dark (1523): -200 ATK for each monster destroyed in battle.
    int zombyra_debuff{0};
    // Hayabusa Knight: the first of its two attacks this turn is spent.
    bool first_strike_spent{false};
    // Steel Scorpion: destroyed when this reaches 0 at its controller's End Phase.
    int sting_turns{0};
    // Electric Lizard: 2 after attacking it, 1 during the turn it cannot attack.
    int stun_turns{0};
    // Goblin Attack Force: its position is frozen while this is above 0.
    int position_lock_turns{0};
    // Sword Hunter: monsters taken as equips (+200 ATK each).
    int trophies{0};
    // Dragon beaten by Sword of Dragon's Soul: destroyed when the Battle Phase ends.
    bool doomed_after_battle{false};
    // Insect Queen destroyed a monster: a token arrives at the end of the turn.
    bool fed_this_turn{false};
    // Parasite Paracide travelling inside the rival's deck.
    bool infesting{false};
    // Sanga / Kazejin / Suijin: the ATK negation was already used.
    bool negation_spent{false};
    // The monster was flipped face-up (Spear Cretin's trigger needs it).
    bool flipped_up{false};
    // D11 (L100) Dragonic Attack 1550: while the equip is bound to a
    // face-up Warrior host the host is TREATED AS Dragon. The original
    // rewrites the host record's race field (FUN_00546e57:
    // `and word[host+2], 0xffe1; or 1`), so every race reader sees Dragon.
    // 0 = no override (use the printed race); otherwise the effective race.
    // Recomputed from scratch by recompute_equips, exactly like equip_atk.
    std::uint8_t race_override{0};
    // D11 (L106) Scroll of Bewitchment 1448: while the equip is bound to a
    // face-up host the host is TREATED AS the chosen attribute. The original
    // rewrites the host record's attribute bits in place (stat case 0x546db6:
    // XOR-set ((zone_state >> 11) & 7) << 5 into word[host+2]), so every
    // attribute reader sees the chosen value. 0 = no override (use the
    // printed attribute). Recomputed from scratch, exactly like race_override.
    std::uint8_t attribute_override{0};
};

// The race a race reader must use: the live override (Dragonic Attack) or the
// printed race from the card catalog. Mirrors the original's in-place rewrite
// of the host record without mutating CardProps.
inline std::uint8_t effective_race(const CardInstance &card) {
    return card.race_override != 0 ? card.race_override : card.props.type_code;
}

// The attribute an attribute reader must use: the live override (Scroll of
// Bewitchment 1448) or the printed attribute from the card catalog.
inline std::uint8_t effective_attribute(const CardInstance &card) {
    return card.attribute_override != 0 ? card.attribute_override
                                        : card.props.attribute_raw;
}

// Same, for callers that only hold CardProps (equip_accepts). The overrides
// are copied into the type_code / attribute_raw of the returned value.
inline CardProps effective_props(const CardInstance &card) {
    CardProps props = card.props;
    if (card.race_override != 0) props.type_code = card.race_override;
    if (card.attribute_override != 0) props.attribute_raw = card.attribute_override;
    return props;
}

struct PlayerState {
    int life_points{8000};
    std::vector<CardInstance> deck;  // front = top of deck
    std::vector<CardInstance> hand;
    std::vector<CardInstance> graveyard;
    std::vector<CardInstance> banished;  // removed from play (the original's "excluded" pile)
    std::array<std::optional<CardInstance>, 5> monster_zones;
    std::array<std::optional<CardInstance>, 5> spell_trap_zones;
    // The field zone (slot 10 of the original's board): the active Forest /
    // Wasteland / Mountain / Sogen / Umi / Yami of this player, always
    // face-up. Its effect reaches the monsters of BOTH sides.
    std::optional<CardInstance> field_zone;
    bool normal_summoned_this_turn{false};
    // S19.7: the Fusion Deck, kept apart from `deck` exactly as the game
    // states it (dlg_textspa.bin #465: "las cartas de tu Fusion Deck no
    // cuentan de cara al requisito minimo de 40 cartas de tu Deck").
    // Never shuffled and never drawn by start(); S21.2 reads it.
    // S21.2: CardInstance, not bare ids, because the fused monster ENTERS
    // THE FIELD with these props - an ids-only list would summon a 0/0 body.
    std::vector<CardInstance> fusion_deck;
};

struct DuelConfig {
    // Assumption (documented in the ODD log): the first player skips their
    // opening draw, matching the movie-era Power of Chaos presentation.
    // Kept as a rule flag so evidence can flip it without API changes.
    bool first_player_skips_draw{false};  // original: the opener draws too
    // Deterministic decks for tests and simulations (order = top first).
    bool shuffle_decks{true};
    // T11b / S11.6: the rock-paper-scissors winner decides who opens the
    // duel. 0 (default, previous behavior) = seat 0 starts; 1 = seat 1
    // starts. Any value other than 1 normalizes to seat 0 (documented).
    // The skip-draw rule above applies to whoever STARTS, so with seat 1
    // starting it is seat 1 that skips its opening draw.
    int starting_player{0};
    // Hane-Hane / Man-Eater Bug: the original lets the flipped monster's
    // owner pick ANY monster on the field (handler filter 0x5505b0). With
    // this on, such a flip opens an OnFlipSelf window and waits for
    // choose_flip_target; off (default) keeps the immediate auto-pick of the
    // rival's strongest monster, which the AI and the older tests rely on.
    // D12: Rigras Leever 1256 also opens that window — the answering player
    // picks a card from the OTHER hand (choice = 1 + victim hand index).
    bool choose_flip_targets{false};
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
    // T4b-2 addition (appended; existing values keep their positions).
    AttackLocked,  // the player is under an attack lock (Swords of
                   // Revealing Light): no attacking this turn
    // S21.2 additions (appended; existing values keep their positions).
    NoPolymerization,       // Polymerization (1003) is not in the hand
    InvalidFusionMaterials, // the chosen cards are not the recipe's materials
    NoFusionTarget,         // the result is not in the Fusion Deck (or there
                            // is no Fusion Deck / no fusion table at all)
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
    // True when the duel ended because the winner held all five pieces of
    // Exodia the Forbidden One in hand (the original plays its own scene).
    bool exodia_victory() const { return exodia_victory_; }

    // The last attack the engine accepted for resolution: who attacked from which zone
    // and which monster zone it named (-1 = direct). `seq` grows with each one, so a
    // presenter can tell a new attack from the previous one without diffing the board.
    struct LastAttack {
        int seq{0};
        int attacker{-1};
        int from{-1};
        int to{-1};
    };
    const LastAttack &last_attack() const { return last_attack_; }

    const PlayerState &player(int index) const { return players_[index]; }
    const std::optional<CardInstance> &monster_slot(int player, int zone) const {
        return players_[player].monster_zones[zone];
    }
    // Ground Collapse 1320: a monster zone no card can use while the spell stays face-up.
    bool zone_blocked(int side, int zone) const;
    // Every blocked zone, bit side * 5 + zone.
    std::uint16_t blocked_zone_mask() const;

    // Test/simulation hook; the UI will not need it.
    void set_life_points(int player, int life_points);
    // Test/simulation hook: place an already face-up S/T card in a zone, for
    // engines whose activation path does not cover a card (e.g. Destiny
    // Board's Spirit Messages, which are not in the continuous registry).
    void set_spell_trap_face_up(int player, int zone, CardInstance card);
    // Test/simulation hook: resolve an EffectTable row directly, for rules
    // (e.g. Destiny Board cleanup) that have no convenient activation path.
    int apply_effect_for_test(int owner, const CardEffect &effect);
    // Test/simulation hook (and the future activation chooser's entry point):
    // stores the attribute a Scroll of Bewitchment 1448 activation chose
    // (1..6). The stat case 0x546db6 reads the choice from the equip's zone
    // state every stat pass; 0 clears the rewrite.
    void set_equip_attribute_choice(int player, int zone, std::uint8_t attribute);
    // Same hook for 7 Completed 962: the ATK/DEF pick (1 = ATK, 2 = DEF)
    // read by the stat case 0x546c7e; 0 clears it.
    void set_equip_stat_choice(int player, int zone, std::uint8_t choice);

    // S19.7: installs `player`'s Fusion Deck (card instances). It is NOT part
    // of the main deck: start() neither shuffles nor draws it, and it is
    // reported separately by the UI snapshot.
    void set_fusion_deck(int player, std::vector<CardInstance> cards);

    // S21.2: the fusion recipes (non-owning, exactly like `effects`): the
    // table must outlive the Duel. nullptr (the default) means no fusion is
    // ever legal, so pure-vanilla call sites keep compiling and behaving.
    void set_fusion_table(const FusionTable *table) { fusion_ = table; }

    // --- S21.2/S21.5: Polymerization special summon ---
    // One fusion ingredient, addressed either in the CURRENT player's hand
    // (`from_field == false`, `index` = hand slot) or on that player's monster
    // row (`from_field == true`, `index` = zone 0..4). Measured in the fusion
    // video (L101): the original accepts a field monster AND a hand card in
    // the same fusion, and the user confirmed two hand cards also work - the
    // materials never have to be summoned.
    struct FusionMaterialRef {
        bool from_field{false};
        std::size_t index{0};
    };

    // Fuses `materials` into `result_id`, which must sit in the current
    // player's Fusion Deck.
    //
    // Legality, in this order - a rejected call consumes NOTHING (the hand,
    // both graveyards, the field and the Fusion Deck are unchanged):
    //   DuelOver -> WindowOpen -> WrongPhase (Main1/Main2 only)
    //   -> HandIndexOutOfRange (a HAND ref outside the hand)
    //   -> InvalidFusionMaterials (a FIELD ref to an empty zone, a repeated
    //      physical card, or ids that are not a recipe's multiset)
    //   -> NoPolymerization (no card 1003 in the hand)
    //   -> NoFusionTarget (no table, or `result_id` not in the Fusion Deck)
    //   -> ZoneFull (no zone available even after the field materials leave;
    //      hand-only materials on a full field are the case)
    //
    // On success Polymerization and every material go to the graveyard (a
    // field material leaves its zone), the result leaves the Fusion Deck and
    // enters the FIRST free zone after the materials are gone, face-up in
    // ATTACK position with the special-summon flag (it is a Special Summon:
    // the turn's normal summon is NOT consumed).
    ActionError fusion_summon(std::uint16_t result_id,
                              const std::vector<FusionMaterialRef> &materials);

    // S21.2/S21.5: one fusion the current player can perform RIGHT NOW: the
    // result and the physical cards that would pay for it (the first copy of
    // each ingredient, hand copies first, then field monsters; a third entry
    // is meaningful only when count == 3).
    struct FusionOption {
        std::uint16_t result{0};
        std::uint8_t count{0};
        std::array<FusionMaterialRef, 3> materials{};
    };
    // Every legal fusion for the current player, in Fusion Deck order.
    // Empty when there is no table, the phase is not Main1/Main2, no
    // Polymerization is in hand, no zone could hold the result, or no recipe
    // matches. The UI lists these; fusion_summon re-validates everything.
    std::vector<FusionOption> fusion_options() const;

    ActionError end_turn();
    // The player gives up: the duel ends at once and the rival wins (no life-point loss).
    ActionError surrender(int player);

    // S22.1: replay capture. The JNI dispatcher records every accepted
    // action here; replay_log() serialises it as newline-joined lines of
    // "kind a b" (a/b are the raw params the caller passed).
    void record_action(const std::string &line);
    const std::vector<std::string> &action_log() const { return actionLog_; }
    std::string replay_log() const;

    // T74: every resolved card activation (both seats, AI included), in
    // resolution order, so the UI can play one activation FX per entry
    // even when a whole AI turn runs inside a single native call. `seq`
    // grows monotonically; only the last kMaxActivations entries are kept.
    enum class ActivationKind : std::uint8_t { Spell, Trap, Flip, Self, Shuffle, Coin, Reveal, Dice };
    struct Activation {
        std::uint32_t seq{0};
        int player{-1};
        std::uint16_t card_id{0};
        ActivationKind kind{ActivationKind::Spell};
        int zone{-1};  // field zone of the card, -1 = hand spell / GY trigger
    };
    static constexpr std::size_t kMaxActivations = 32;
    const std::vector<Activation> &activations() const { return activations_; }

    // T123: every move of a monster between players (Change of Heart taking
    // it, and the end-of-turn return), in order, so the UI can tell a
    // control change from a real summon plus a real destruction. `from` and
    // `to` are player indices; only the last kMaxActivations are kept. A
    // borrowed monster that dies or cannot go home is NOT logged (that is a
    // destruction, which the state diff already reports).
    struct ControlChange {
        std::uint32_t seq{0};
        int from{-1};
        int to{-1};
        std::uint16_t card_id{0};
    };
    const std::vector<ControlChange> &control_changes() const { return controlChanges_; }
    // T4 batch 5: whether [player] could activate the hand spell [card_id]
    // right now as far as its EffectRequirement goes (true for a card with
    // no entry or no requirement). The AI reads this before choosing.
    bool can_activate_effect(int player, std::uint16_t card_id) const;
    ActionError enter_battle();
    // --- T4b-3: Main Phase 2 (era 2003) ---
    // Legal ONLY from the Battle phase - even when zero attacks were
    // declared this turn (era rule) - and only while the duel runs with
    // no trigger window open (same gates as enter_battle). Sets the phase
    // to Main2; every Main-phase action (normal_summon/set_monster/
    // set_spell_trap/activate_hand_spell/change_position) and end_turn
    // already accept Main2 (pinned by duel_test). The AI never calls this
    // (documented in ai.hpp); it is a human-facing transition.
    ActionError enter_main2();
    ActionError normal_summon(std::size_t hand_index, Position position,
                              const std::vector<int> &tribute_zones);
    ActionError set_monster(std::size_t hand_index,
                            const std::vector<int> &tribute_zones);
    ActionError set_spell_trap(std::size_t hand_index);
    // Position change of the CURRENT player's monster in `zone` (Main1/
    // Main2 only). Face-up monsters follow the era-2003 rules: illegal on
    // the summon turn (CannotChangeYet) and once per turn (AlreadyChanged).
    // T4b-3 FLIP SUMMON: on a FACE-DOWN monster this is the flip action.
    // Legal iff (a) the monster was NOT set this turn (era rule: no flip
    // the turn it was set - CannotChangeYet otherwise) and (b) it was not
    // already flipped/changed this turn (AlreadyChanged; the flag is the
    // same position_changed_this_turn every other position change uses -
    // no dedicated flag). A successful flip goes face-down -> face-up in
    // ATTACK position, marks the once-per-turn flag and resolves the
    // monster's OnFlipSelf effect IMMEDIATELY (no response window: flip
    // effects resolve inline like every other effect in this engine -
    // documented simplification, era PoC had no chain either); queued
    // self-triggers open when the action returns, through the usual
    // queue drain. Setting a monster never resolves an effect.
    ActionError change_position(int zone);
    // opponent_zone == -1 means a direct attack.
    // T4b-2: returns AttackLocked (checked after the phase gate, before any
    // zone/monster legality) while the CURRENT player's attack lock is
    // active; a rejected attack consumes nothing (no `attacked` flag, no
    // trigger window, no damage).
    ActionError attack(int my_zone, int opponent_zone);

    // --- T4b-2: attack lock (Swords of Revealing Light) ---
    // Number of `player`'s REMAINING turns in which that player may not
    // attack; 0 = unlocked. The lock is set by the AttackLock op. RULE: the
    // count is consumed at the start of the LOCKED player's own turn in
    // begin_turn, but the first locked turn after the set runs on the count
    // as set (a pending flag absorbs that first begin), so a lock of N
    // reads N, N-1, ... 1 across exactly N of the locked player's turns and
    // reaches 0 when their (N+1)-th turn begins. attack() rejects with
    // AttackLocked while the value is > 0. Set during the OPPONENT's turn
    // this blocks exactly the opponent's next N turns, matching the card.
    // Re-activating a lock while one is active replaces it with a fresh
    // count. No JNI/UI exposure in this slice: the player sees the plain
    // "Acción no válida" toast for an AttackLocked rejection.
    int attack_locked_turns(int player) const {
        return attack_locked_turns_[player];
    }

    // True during the opener's very first turn: attack() rejects with
    // AttackLocked for the player to move (the second player's first turn
    // is free). The AI pre-checks it like an attack lock.
    bool opening_turn() const { return opening_turn_; }

    // --- T4b: effects and trigger windows ---
    // Activate a normal spell from hand (Main1/Main2 only). Its Ignition
    // effect resolves immediately; the card then goes to the owner's
    // graveyard. Returns NoEffect when the card has no Ignition entry (or
    // the table is null) and WindowOpen while a trigger window is open.
    // Targeted spells (D6): Change of Heart choice = 1 + rival zone;
    // Reinforcements / Castle Walls choice = 1 + own zone; De-Spell choice =
    // 1 + side * 5 + zone of a spell/trap row card; Two-Pronged Attack
    // choice = 1 + a + 5 * b + 25 * c (own zones a != b, rival zone c).
    // `choice` carries the activator's target for spells that pick one
    // (Monster Reborn): 0 = the engine default (first monster of the
    // activator's own graveyard, attack position); otherwise
    // 1 + (gy_index << 2) + (opponent_graveyard << 1) + defense_position.
    // An invalid choice is refused with InvalidTarget before anything is
    // spent. Other spells ignore it.
    // `option` carries the activation choice the original's prompt gathers:
    // Scroll of Bewitchment 1448 picks the rewritten attribute (1..6) and
    // 7 Completed 962 the +700 stat (1 = ATK, 2 = DEF). 0 (the default)
    // leaves those rewrites inactive — the state the original only reaches
    // through its zone-state bits after the choice prompt.
    ActionError activate_hand_spell(std::size_t hand_index, int choice = 0, int option = 0);

    // Field ignition monster effects (Catapult Turtle, Cannon Soldier, Amazon
    // Archer, Hysteric Fairy): the face-up monster in own zone `zone` pays its
    // cost in the current player's Main Phase. `choice` 0 offers the weakest
    // monsters; otherwise 1 + a mask of own zones (exactly as many as the card
    // asks). NoEffect when the card has none / cannot pay, InvalidTarget for a
    // bad choice.
    ActionError activate_monster_effect(int zone, int choice = 0);
    // (zone, monsters to offer) of the own monsters that can activate right now.
    std::vector<std::pair<int, int>> monster_activatable(int player) const;
    // Continuous TRAPS (Gravity Bind...): flips the set card in `zone` of the
    // current player face-up during its own Main Phase. A card set this turn
    // is refused with TrapJustSet.
    // `choice` is the Type (1..20) DNA Surgery / The Regulation of Tribe name; 0 lets the engine pick.
    ActionError activate_continuous_trap(int zone, int choice = 0);
    // D11 (L98): Jinzo 751 or Royal Decree 1033 face-up on either side negates
    // all Trap Card activations (0x56a950 predicate, bit 0x40 in 0xa133ec).
    // Both share ONE bit, so the original treats them identically.
    bool traps_negated() const;
    // D11 (L98): Imperial Order 1154 face-up on either side negates all Spell
    // Card activations (0x56a9b0 predicate, bit 0x20 in 0xa133ec).
    bool spells_negated() const;
    // Own spell/trap zones holding a set continuous trap that can be
    // activated right now (the UI offers "Activar" on them).
    std::vector<int> set_activatable(int player) const;

    // Ritual spells (Commencement Dance...): `choice` 0 lets the engine offer
    // the Tributes (the fewest it needs, highest Levels first); otherwise
    // 1 + a bit mask of the monsters to offer: bit z = own monster zone z,
    // bit 5 + i = hand card i (the hand as it is BEFORE the spell leaves it).
    // The ritual monster comes from the hand and is Special Summoned face-up
    // in Attack Position. Refused with NoEffect (no ritual monster in hand or
    // not enough Level Stars), InvalidTarget (a bad choice) or ZoneFull.

    // Equip spells (Legendary Sword...): the legal targets for `card_id` as
    // seen by `player`, encoded 1 + side * 5 + zone (side 0 = `player`'s own
    // field, 1 = the rival's). Only face-up monsters that match the card's
    // type or attribute qualify; empty for a card that is not a ported equip
    // (or when no monster qualifies). Pass the same code as `choice` to
    // activate_hand_spell; 0 picks the first own target, else the first rival.
    std::vector<int> equip_targets(int player, std::uint16_t card_id) const;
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
    // T4b-5: activating from an OnAttackDeclared window may CANCEL the
    // pending attack (an effect carrying the CancelPendingAttack op, e.g.
    // Magic Cylinder): the attack then resolves to NOTHING — resume is
    // skipped, no damage and no destruction happen — while an intact
    // attacker is still marked attacked_this_turn (the attack was
    // declared; PINNED). Without a cancel the pending attack resumes
    // exactly as before.
    // `choice` carries the activator's pick for the traps that select
    // targets (Reinforcements / Castle Walls: 1 + own zone; Two-Pronged
    // Attack: 1 + a + 5 * b + 25 * c). 0 = the engine default. An invalid
    // pick is refused with InvalidTarget and the window stays open.
    ActionError activate_set_trap(int zone, int choice = 0);
    // Close the open window with no activation. A pending attack resumes
    // automatically (and resolves or fizzles) in both this path and after
    // an activation.
    ActionError resolve_trigger_window();

    // --- T4b-2: OnDestroyedSelf windows (Sangan / Witch of the Black
    // Forest) ---
    // Answer the OPEN OnDestroyedSelf window: resolves the queued trigger's
    // effect for its controller (the destroyed card itself stays in the
    // graveyard — it is already there), pops that trigger and closes the
    // window. If more monsters were destroyed in the same action, the
    // window IMMEDIATELY re-opens for the next queued trigger (FIFO order:
    // the order the monsters were destroyed, see destroy_monster), so
    // several simultaneous triggers are processed one at a time. Declining
    // works through resolve_trigger_window (pops that trigger only).
    // Precondition: only the WINDOW OWNER may call this (like
    // respond_window, the caller routes its own windows; the method takes
    // no zone/player argument because the window names the single eligible
    // trigger). Returns NoEffect when no such window is open, and
    // WrongPhase when no window is open at all.
    // `choice` (0 = automatic) names the target of a summon trigger that needs one:
    // Invitation to a Dark Sleep takes 1 + the rival's monster zone.
    ActionError activate_self_trigger(int choice = 0);

    // --- S23 (L188): response window (Magic Jammer 1029 / Seven Tools 1030) ---
    // Hand indices of the OPEN response window's owner that can counter the
    // pending activation (the preconditions were checked when the window
    // opened; every mutating action is refused while it waits). Empty while
    // no response window is open. Read-only.
    std::vector<int> pending_response_cards() const;
    // Answer the OPEN response window with the counter at hand slot
    // `counter_index` (the window owner's own hand): pays Magic Jammer's
    // chosen discard (`discard_index` names the hand card that pays; -1 =
    // random, the AI path per S23.4) or Seven Tools' 1000 LP, sends the
    // counter AND the pending activation's card to their graveyards WITHOUT
    // resolving the pending effect (S23.2), then closes the window (a
    // set-trap source restores the outer window it interrupted). WrongPhase
    // when no response window is open; NoEffect when `counter_index` does
    // not hold a counter matching the pending type.
    ActionError activate_response(std::size_t counter_index, int discard_index = -1);
    // Rescue monsters: ids of the monsters destroyed in battle this turn that are
    // still in `player`'s graveyard, oldest first; `activate_monster_effect`'s
    // choice 1 + i names one of them (0 = the last).
    std::vector<std::uint16_t> rescue_candidates(int player) const;
    // Verification hook: the next coin tosses give these results (0 = Heads, 1 = Tails).
    void force_coin_results(const std::vector<int> &results) { forced_coins_ = results; }
    // The rival monster the source in (side, zone) holds as an equip, or nullptr.
    const CardInstance *held_monster(int side, int zone) const;

    // Answer the OPEN OnFlipSelf window (config.choose_flip_targets): the
    // window owner names the monster the flip effect hits. `choice` is
    // 1 + side * 5 + zone with side 0 = the owner's own field and 1 = the
    // rival's (any face state, the flipped monster itself included); 0 takes
    // the engine default (the rival's strongest). An empty or out-of-range
    // pick is refused with InvalidTarget and the window stays open. After
    // resolving, a battle that was waiting on the flip finishes.
    // D12: Rigras Leever 1256 uses a DIFFERENT encoding — `choice =
    // 1 + victimHandIndex` names a card of the OTHER hand, answered by the
    // window owner (choice_player_); the other side keeps its random pick.
    ActionError choose_flip_target(int choice);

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
        // T120: OnDestroyedSelf: the card whose effect may be activated
        // (front of the self-trigger queue); 0 for every other timing.
        std::uint16_t self_card_id{0};
        // OnFlipSelf: zone of the flipped monster on the OWNER's field.
        int flip_zone{-1};
        // OnFlipSelf: id of the flipped monster (the UI picks its list by it).
        std::uint16_t flip_card_id{0};
    };
    std::optional<TriggerWindowInfo> trigger_window() const;
    // Answers accepted by the open BattlePrompt: 1 for yes, or 1 + side * 5 + zone for a
    // monster (side 0 = the prompt owner). 0 always declines. Empty without a prompt.
    std::vector<int> battle_prompt_choices() const;

    // --- T4b-3: read-only effect-table query (AI + tests) ---
    // True iff the DUEL's effect table defines an entry for `id` whose
    // timing is exactly `timing` (false for a vanilla Duel with no table).
    // Needed because the table itself is private and the AI must know
    // which of ITS face-down monsters carry an OnFlipSelf entry before
    // flip-summoning them (ai.cpp pre-checks legality through public
    // reads only - no engine rejection is ever generated).
    bool has_effect(std::uint16_t id, EffectTiming timing) const;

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
        int flip_zone{-1};        // OnFlipSelf: the flipped monster's zone (owner's field)
    std::uint16_t flip_card_id{0};  // OnFlipSelf: the flipped monster's id
        bool flip_in_battle{false};  // OnFlipSelf: a battle waits to finish
        int flip_attacker_atk{0};    // OnFlipSelf: the attacker's ATK when it struck
    };

    // S23 (L188): the activation a response window is holding BACK. The
    // window opens between "the activation is validated" and "it resolves"
    // (the port resolves synchronously inside the activate_* calls, so the
    // window is the interruption point); a decline re-runs that activation,
    // an acceptance negates it (RE: odd/analysis/duel-effects-re.md,
    // "Response window ... 2026-11-17").
    struct ResponsePending {
        enum class Source : std::uint8_t {
            HandSpell,       // Duel::activate_hand_spell (deferred at the hand index)
            ContinuousTrap,  // Duel::activate_continuous_trap (the zone below)
            SetTrap,         // Duel::activate_set_trap (interrupts an outer window)
        };
        bool active{false};
        Source source{Source::HandSpell};
        int activator{-1};           // whose activation is pending
        std::size_t hand_index{0};   // HandSpell: the pending spell's hand slot
        int choice{0};               // HandSpell: its target choice
        int zone{-1};                // trap sources: the pending trap's zone (-1 = hand spell)
        std::uint16_t pending_id{0}; // the pending card (1539 Spiritualism is excluded by id)
        bool pending_is_spell{false};// true = Jammer's window, false = Seven Tools'
        TriggerWindow saved_window{};// SetTrap: the outer window to restore on decline/negation
        bool has_saved_window{false};
    };
    ResponsePending response_pending_;
    // Set only while a decline re-enters its activation: exactly ONE response
    // window may ever be offered per activation.
    bool response_skip_open_{false};
    // Cadena (chain): cuando un counter (Magic Jammer) puede ser a su vez
    // contraatacado (Seven Tools), la activación externa espera acá en vez
    // de negarse de inmediato; resolución LIFO como el original.
    ResponsePending chain_outer_pending_{};
    bool chain_outer_valid_{false};
    // S23.1: opens the response window for `1 - activator` when that player
    // holds a counter whose precondition passes (Jammer vs SPELL pending +
    // Spiritualism exclusion; Seven Tools vs TRAP pending + LP > 1000, all
    // validated BEFORE the window opens). Returns false when nothing may
    // answer - the activation then proceeds exactly as before.
    bool open_response_window(ResponsePending::Source source, int activator,
                              std::size_t hand_index, int choice, int zone,
                              std::uint16_t pending_id, bool pending_is_spell);
    // S23.1: true when the pending hand spell would really commit (its card
    // is a SPELL and every branch precondition of activate_hand_spell holds).
    bool hand_spell_pending_ok(std::size_t hand_index) const;
    // S23.3 (decline): closes the response window and re-runs the deferred
    // activation with the one-shot open guard, so it resolves normally.
    ActionError resume_pending_activation(const ResponsePending &pending);
    // Niega una activación pendiente: su carta al cementerio de su dueño y
    // los logs de activación del pendiente y del counter. Sin tocar ventanas.
    void negate_pending_activation(const ResponsePending &pending, int responder,
                                   std::uint16_t counter_id, bool vs_spell);

    // True when `effect` is a flip effect whose target the player picks
    // (a single Destroy/Return-strongest op) and the config enables it.
    bool flip_needs_choice(const CardEffect &effect, int owner = -1) const;
    // Returns the monster in (side, zone) to its OWNER's hand and clears the
    // zone (not a destruction: no trigger). Shared by the auto and chosen
    // Return-to-hand flip effects.
    void return_monster_to_hand(int side, int zone);
    // The battle against `opponent_zone` after the defender (if it was set)
    // has flipped and its flip effect has resolved or been skipped.
    void battle_after_flip(int attacker, int my_zone, int opponent_zone,
                           int attacker_atk, bool flipped);

    void begin_turn();
    void draw_or_lose(int player, bool check_exodia = true);
    bool holds_all_exodia(int player) const;
    void clear_turn_flags(PlayerState &state);
    ActionError tribute_summon(std::size_t hand_index, Position position,
                               const std::vector<int> &tribute_zones,
                               bool face_down);
    // T4b-2: the SINGLE funnel where a monster is destroyed (battle damage
    // AND every destroy effect path route through here), so OnDestroyedSelf
    // triggers behave uniformly for both: the card moves to its
    // controller's GY first, then its trigger (if the table defines one)
    // is QUEUED for the controller. Tribute costs do NOT come through here
    // (tribute_summon moves its cost inline): tributing is not a
    // destruction, so it never opens a self window — documented scope of
    // the "destroyed" timing.
    // `by_battle`: the monster dies as a result of battle (it arms the
    // OnBattleDestroyedSelf effects: Giant Rat, Giant Germ...).
    void destroy_monster(int player, int zone, bool by_battle = false);
    // Card whose self trigger is resolving (the "same name" of Giant Germ).
    std::uint16_t effect_source_id_{0};
    int last_offered_atk_{0};  // ATK of the monster offered for Catapult Turtle
    int effect_zone_{-1};      // zone of the monster whose field effect is resolving
    // Ids of each side's monsters destroyed in battle during the current turn
    // (the pool of the rescue monsters); cleared when a turn begins.
    std::vector<std::uint16_t> battle_dead_[2];
    // The next coin results (0 = Heads, 1 = Tails) taken before the random stream; for tests and the
    // verification hooks, empty in a normal duel.
    std::vector<int> forced_coins_;
    // Gamble: the player whose NEXT turn is skipped (consumed by begin_turn).
    bool skip_next_turn_[2] = {false, false};
    std::uint8_t position_lock_[2] = {0, 0};  // Mesmeric Control: 2 = armed, 1 = active this turn
    bool skip_next_draw_[2] = {false, false};  // Time Seal: the next Draw Phase of that side is skipped
    // Gamble's activation condition: the rival holds 6 or more cards, the owner 2 or less.
    bool gamble_ready(int player) const;
    // Ceasefire: any monster on the field.
    bool ceasefire_ready() const;
    // Turns the face-down monsters face-up; `sides` bit 0 = player 0, bit 1 = player 1.
    void flip_face_down_monsters(int sides, bool trigger_effects);
    void resolve_gamble(int player);
    int toss_coin(int owner, std::uint16_t source_id, int call);
    void apply_monster_lock(int owner, int side, int zone);
    // "The Deck is then shuffled" (exe action 0x60, handler 0x406710): the deck is shuffled when the
    // config allows it and the shuffle animation is logged for the UI (ActivationKind::Shuffle).
    void shuffle_after_effect(int player);
    // Relinquished / Thousand-Eyes Restrict: the rival monster a source holds as an equip.
    struct HeldMonster {
        int side;                 // side of the source
        int zone;                 // zone of the source
        std::uint16_t source_id;  // the source card (a different card in the zone drops the hold)
        int owner;                // whose graveyard the held monster belongs to
        CardInstance card;
        // True for Relinquished / Thousand-Eyes Restrict: stats are copied,
        // destruction is redirected and damage is reflected. D11 card 1242
        // uses the SAME held_ storage but NONE of those three undecoded
        // mechanics, so its entry carries false (default keeps old callers).
        bool relinquished_style{true};
    };
    std::vector<HeldMonster> held_;
    const HeldMonster *held_of(int side, int zone) const;
    // D11 (L81): the hand card carried into resolve_effect by
    // OpKind::EquipSelfAsHeldMonster. The engine has no runtime catalog lookup
    // to rebuild its props, so the exact instance is saved before the hand
    // slot is erased and consumed (id reset to 0) by the op.
    CardInstance pending_held_card_{};
    // Relinquished: a battle that would destroy it destroys the equipped monster instead.
    bool relinquished_guard(int side, int zone);
    // A card leaving the field forgets its field-only marks.
    static void clear_field_marks(CardInstance &card);
    // Slate Warrior family: the monster that destroyed one in battle loses 500 ATK/DEF.
    void apply_slayer_debuff(int side, int zone);
    void apply_zombyra_debuff(int side, int zone);
    // Thousand-Eyes Restrict: no OTHER monster can attack or change position.
    bool restrict_blocks(const CardInstance &card) const;
    // D11 (L101): EQUIP cards that stop their host from attacking
    // (Paralyzing Potion 1047 / Mask of the Accursed 1419 / Ekibyo Drakmord
    // 1548). Checked by FUN_00571810 next to the Circle / Shadow Spell binds.
    bool equip_attack_locked(int side, int zone) const;
    // Cards that demand something before attacking (FUN_00571810 / FUN_00572b00).
    bool attack_cost_payable(int player, int zone) const;
    void pay_attack_cost(int player, int zone);
    // Spends one attack of a monster (Hayabusa Knight has two).
    static void mark_attacked(CardInstance &card);
    // Effects of the card that just inflicted battle damage on the opponent.
    void on_battle_damage_dealt(int source_side, std::uint16_t source_id);
    // Dimensional Warrior: removed from play, whether it survived the battle or not.
    void remove_from_play(int side, int zone, std::uint16_t id);
    bool has_equip(int side, int zone, std::uint16_t equip_id) const;
    // A destruction that its destroyer cashes in when the Battle Phase ends.
    void note_battle_kill(int side, int zone, int victim_side, std::uint16_t victim_id);
    void end_battle_phase();
    // Parasite Paracide's flip: it moves into the rival's deck.
    void infest(int side, int zone);
    struct BattleKill {
        int side;
        int zone;
        std::uint16_t killer_id;
        int victim_side;
        std::uint16_t victim_id;
    };
    std::vector<BattleKill> battle_kills_;
    // The card that has something to ask about this attack, 0 when none is left.
    std::uint16_t next_battle_prompt(int attacker, int my_zone, int opponent_zone, bool flipped,
                                     int attacker_atk, std::vector<int> &choices) const;
    // Asks every pending question, then resolves the damage.
    void continue_battle(int attacker, int my_zone, int opponent_zone, int attacker_atk, bool flipped);
    void apply_battle_prompt(std::uint16_t card, int choice, int attacker, int my_zone,
                             int opponent_zone, int attacker_atk, bool flipped);
    void clash_own_monsters(int side, int zone, int other_zone, int attacker_atk);
    std::vector<std::uint16_t> prompts_asked_;
    std::vector<int> prompt_choices_;
    int kuriboh_shield_{-1};
    void check_life_points(int player);
    // Megamorph (FUN_00546bf1) compares the two LIFE POINTS every time the
    // stats are rebuilt: any change of LP rebuilds them, because the monster
    // it equips flips between double and half of its printed ATK the moment
    // the two players cross.
    void life_points_changed();
    // T4b helpers.
    // Opens an OnSummon window for `summoned_player`'s opponent if any of
    // their face-down spell/trap zones holds an OnSummon effect.
    void maybe_open_summon_window(int summoned_player, int summoned_zone);
    // T4b-2: one queued OnDestroyedSelf trigger (the destroyed monster's
    // controller + card id; the card itself sits in that player's GY).
    struct SelfTrigger {
        int player{-1};
        std::uint16_t id{0};
    };
    // Opens the window for the FRONT queued self-trigger if the duel is
    // running and no window is open. Every action that can queue triggers
    // (through destroy_monster) calls this when it finishes, so a trigger
    // queued INSIDE another window's resolution waits its turn instead of
    // clobbering the open window; once no window is open the queue drains
    // one entry per answered window.
    void open_next_self_trigger();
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
    bool opening_turn_{false};  // the opener's first turn: no attacks
    bool over_{false};
    int winner_{-1};
    bool exodia_victory_{false};
    LastAttack last_attack_{};
    int effect_choice_{0};  // see activate_hand_spell
    // D12 (Spear Cretin 1116): which player answered a self window with a
    // non-zero choice. The port treats that player as the human and applies
    // the pick to THAT side only; the other side (the original's CPU) keeps
    // the automatic strongest/Attack revival. Reset together with
    // effect_choice_ after every resolution.
    int choice_player_{-1};
    // Waboku: battle damage to this player is 0 until the turn changes.
    bool battle_damage_shield_[2]{false, false};
    // Two-Pronged Attack: effect_choice_ carries its three picks.
    bool choice_two_pronged_{false};
    // Undo a Reinforcements/Castle Walls bonus before the card moves.
    static void strip_temp_bonus(CardInstance &card);
    // Sends Circles whose monster left the field to the graveyard and
    // unlocks monsters whose Circle is gone; also refreshes the terrain.
    void sweep_circles();
    // A bound equip card is DESTROYED by an effect (not because its host
    // left the field). Runs the original's per-id cases (reference duel_port_e
    // f54de00, "efectos al ir al cementerio"): Premature Burial 1160 destroys
    // the monster it revived, Black Pendant 310 burns 500, Horn of the
    // Unicorn 313 / Sword of Deep-Seated 1042 go on top of the deck and
    // Ekibyo Drakmord 1548 returns to its owner's hand. The caller removed
    // the card from its zone already; returns true when it still goes to the
    // graveyard (the caller places it), false when this helper placed it.
    bool equip_card_destroyed(CardInstance &card, int side);
    // 651 Magical Labyrinth: Labyrinth Wall 365 offered as a Tribute while this
    // equip is bound to it Special Summons Wall Shadow 368 from the deck
    // (reference f583f40: wanted = 0x170, states 0x80/0x7f/0x7e). Called after
    // the tributed zone was emptied and before the equip sweep.
    void maybe_labyrinth_shadow(int side, int zone, std::uint16_t offered_id);
    // Applies (or removes) the active field card's ATK / DEF change on every
    // face-up monster of both sides. Idempotent.
    void recompute_terrain();
    // Points the bound equip spells add to the monsters (called by the above).
    void recompute_equips();
    // D11 (L91): the shared board wipe at 0x557f60. Sweeps both sides, zones
    // 0..4, and destroys every FACE-UP monster that `race` matches (or, with
    // require_equip, every monster carrying at least one Equip Card). Honours
    // the original filter 0x550660: a face-up Dragon is skipped while any
    // face-up Lord of D. (740) is on the field (0x54f910), and The Legendary
    // Fisherman 1326 / Deepsea Warrior 1329 are skipped while Umi (333) is the
    // active field card (0x54f9f0). `race` is ignored when require_equip is set.
    void sweep_face_up_board(int race, bool require_equip);
    // The card id of the active field card (0 = none), the same choice
    // recompute_terrain makes.
    std::uint16_t active_field_id() const;
    // What a ritual summon would consume, or why it cannot happen.
    struct RitualPlan {
        std::size_t monster_index{0};            // the ritual monster in the hand
        std::vector<int> field_zones;            // own monsters offered
        std::vector<std::size_t> hand_indices;   // hand monsters offered
    };
    bool plan_ritual(int player, const RitualRule &rule, std::size_t spell_index, int choice,
                     RitualPlan &plan, ActionError &error) const;
    // Continuous cards (see continuous.hpp).
    bool continuous_active(Continuous kind) const;                 // face-up on either side
    // A monster zone that is empty and not blocked by a face-up Ground Collapse.
    bool zone_open(int side, int zone) const;
    bool continuous_active_for(Continuous kind, int player) const;  // face-up on `player`'s side
    // Chain Energy: charges the cost of playing/setting a card from the hand;
    // false when the player cannot pay (nothing is spent).
    bool pay_hand_play_cost(int player);
    // Toll, Gravity Bind, Messenger of Peace, Insect Barrier, Vengeful Bog
    // Spirit and The Dark Door.
    bool attack_blocked_by_continuous(int player, const CardInstance &attacker) const;
    // Standby Phase effects of the player whose turn begins (Messenger of Peace).
    void standby_effects(int player);
    // Magic Thorn: 500 damage per card `player` just discarded.
    void thorn_discard(int player, int count);
    int attacks_this_turn_[2]{0, 0};  // The Dark Door
    // A monster moved from (from_side, from_zone) to (to_side, to_zone): the
    // equip spells bound to it follow it.
    void rebind_equips(int from_side, int from_zone, int to_side, int to_zone);
    // Side whose field card was played last: it decides which terrain is
    // active when both players hold one (-1 = none yet).
    int active_field_player_{-1};
    void battle_after_flip_core(int attacker, int my_zone, int opponent_zone,
                                int attacker_atk, bool flipped);
    bool lose_battle_life(int player, int amount);  // false when prevented
    std::mt19937 rng_;
    const EffectTable *effects_{nullptr};
    // S21.2: the fusion recipes (non-owning, same contract as effects_).
    const FusionTable *fusion_{nullptr};
    TriggerWindow window_;
    // T4b-5: pending-attack CANCEL marker (see activate_set_trap and the
    // CancelPendingAttack op). Set ONLY while an OnAttackDeclared trap's
    // effect resolves (op CancelPendingAttack) and consumed (read + CLEARED)
    // by that same activation's window close in activate_set_trap, which
    // then skips resume_pending_attack and marks an intact attacker as
    // having attacked. Defensive invariant: attack() clears the flag when
    // it OPENS an attack window, so a stray set outside an attack-window
    // resolution can never leak into a later attack.
    bool pending_attack_cancelled_{false};
    // T4b-2: attack lock (see the public getter for the full rule).
    // attack_locked_turns_[p] = p's remaining attack-less turns (> 0 =
    // locked); attack_lock_pending_[p] marks a lock whose first locked
    // turn has not begun yet (that begin_turn clears the flag WITHOUT
    // consuming a count, which is what makes a lock of N block exactly N
    // of p's turns while every decrement still happens in p's own
    // begin_turn).
    int attack_locked_turns_[2]{0, 0};
    bool attack_lock_pending_[2]{false, false};
    // T4b-2: OnDestroyedSelf triggers queued in destruction order; the
    // FRONT entry is the trigger of the currently open self window (while
    // the queue is non-empty and no other window is open — every queuing
    // action drains through open_next_self_trigger before returning).
    std::vector<SelfTrigger> self_triggers_;
    // S22.1: replay capture.
    std::vector<std::string> actionLog_;
    // T4 batch 6: gives every monster [player] borrowed back to its owner.
    void return_borrowed_monsters(int player);
    // T4 batch 5: see can_activate_effect().
    bool requirement_met(int player, const EffectRequirement &req) const;
    // T123: control-change log (see control_changes()).
    void log_control_change(int from, int to, std::uint16_t card_id);
    std::vector<ControlChange> controlChanges_;
    std::uint32_t next_control_seq_{1};
    // T74: activation log (see activations()).
    void log_activation(int player, std::uint16_t card_id, ActivationKind kind, int zone);
    std::vector<Activation> activations_;
    std::uint32_t next_activation_seq_{1};
};

}  // namespace poc::duel
