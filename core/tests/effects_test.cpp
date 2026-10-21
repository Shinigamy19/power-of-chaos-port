#include <cstdint>
#include <vector>

#include "poc/duel/duel.hpp"
#include "poc/duel/effects.hpp"
#include "test_support.hpp"

using namespace poc::duel;

namespace {

// Real Power of Chaos master-catalog ids (resolved with tools/pocextract
// against the shared 1115-card catalog; see EffectTable::builtin()).
constexpr std::uint16_t kPotOfGreed = 1010;
constexpr std::uint16_t kDarkHole = 335;
constexpr std::uint16_t kRaigeki = 336;
constexpr std::uint16_t kMonsterReborn = 1008;
constexpr std::uint16_t kFusionSage = 1040;      // ROTA substitution
constexpr std::uint16_t kPolymerization = 1003;  // Fusion Sage's search target
constexpr std::uint16_t kTrapHole = 1002;
constexpr std::uint16_t kMirrorForce = 1056;

// Level-4 effect monster (same shape as duel_test.cpp's helper).
CardInstance vanilla(std::uint16_t id, int atk, int def, int level = 4) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, level, 0x0F,
                                        SubType::Effect, atk, def);
    return card;
}

CardInstance spell(std::uint16_t id) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, 0,
                                        CardProps::kSpellType, SubType::Normal,
                                        0, 0);
    return card;
}

CardInstance trap(std::uint16_t id) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, 0,
                                        CardProps::kTrapType, SubType::Normal,
                                        0, 0);
    return card;
}

std::vector<CardInstance> uniform_deck(std::uint16_t id, int size, int atk,
                                       int def) {
    return std::vector<CardInstance>(static_cast<std::size_t>(size),
                                     vanilla(id, atk, def));
}

// Extras are placed at the FRONT of the deck so an unshuffled opening hand
// contains them; the filler deck is the remainder.
std::vector<CardInstance> deck_with(std::vector<CardInstance> deck,
                                    std::vector<CardInstance> extras) {
    extras.insert(extras.end(), deck.begin(), deck.end());
    return extras;
}

std::size_t hand_index(const Duel &duel, int player, std::uint16_t id) {
    const auto &hand = duel.player(player).hand;
    for (std::size_t i = 0; i < hand.size(); ++i) {
        if (hand[i].id == id) return i;
    }
    return static_cast<std::size_t>(-1);
}

// The builtin table lives for the whole test binary (the Duel keeps a
// non-owning pointer).
const EffectTable &test_table() {
    static const EffectTable table = EffectTable::builtin();
    return table;
}

Duel make_duel(std::vector<CardInstance> d1, std::vector<CardInstance> d2,
               const EffectTable *effects, std::uint32_t seed = 1234) {
    DuelConfig config;
    config.shuffle_decks = false;  // deterministic: extras lead the deck
    Duel duel(std::move(d1), std::move(d2), config, seed, effects);
    duel.start();
    return duel;
}

}  // namespace

// ---------------------------------------------------------------- spells

TEST(pot_of_greed_draws_two_and_goes_to_graveyard) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kPotOfGreed)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 6u);   // 5 - Pot + 2 draws
    CHECK_EQ(duel.player(0).deck.size(), 33u);  // two cards left the deck
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kPotOfGreed);
}

TEST(pot_of_greed_deck_out_loses_on_the_impossible_draw) {
    // Six-card deck: the opening hand takes five (including Pot), one card
    // remains; the first Pot draw succeeds and the SECOND draw attempt
    // loses exactly like the draw phase.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 5, 1000, 1000), {spell(kPotOfGreed)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.player(0).deck.size(), 1u);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 1);
    CHECK_EQ(duel.player(0).deck.size(), 0u);
}

TEST(dark_hole_clears_monsters_on_both_fields) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kDarkHole), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 38, 1500, 1500), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)),
             ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);  // the destroyed monster
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);  // monster + Dark Hole
}

TEST(raigeki_clears_only_the_opponents_field) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kRaigeki), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 38, 1500, 1500), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kRaigeki)),
             ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());  // our monster survives
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // just Raigeki
}

TEST(monster_reborn_revives_first_graveyard_monster_in_attack_position) {
    // GY accumulates 9001 then 9002; the revival must take the FRONT of the
    // graveyard (9001) — the documented first-slot simplification.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {spell(kMonsterReborn), vanilla(9001, 1000, 1000),
                   vanilla(9002, 1000, 1000)}),
        uniform_deck(2, 34, 2000, 2000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 9001 dies (2000 > 1000)
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9002), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 9002 dies too
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);   // [9001, 9002]
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kMonsterReborn)),
             ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.monster_slot(0, 0)->id, 9001);  // FRONT of the graveyard
    CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
    CHECK(!duel.monster_slot(0, 0)->face_down);
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);  // 9001 out, Reborn in
    CHECK_EQ(duel.player(0).graveyard[1].id, kMonsterReborn);
}

TEST(fusion_sage_searches_deck_by_real_card_id) {
    // Deck layout: [Sage, filler x4] = opening hand, then Polymerization on
    // top of the remaining deck.
    std::vector<CardInstance> d1 = {spell(kFusionSage)};
    d1.insert(d1.end(), 4, vanilla(1, 1000, 1000));
    d1.push_back(spell(kPolymerization));
    d1.insert(d1.end(), 34, vanilla(1, 1000, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 1000, 1000),
                          &test_table());
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::None);  // Sage first
    CHECK_EQ(duel.player(0).deck.size(), 34u);
    CHECK_EQ(duel.player(0).hand.size(), 5u);  // 5 - Sage + Polymerization
    CHECK_EQ(duel.player(0).hand[4].id, kPolymerization);
    CHECK_EQ(duel.player(0).graveyard[0].id, kFusionSage);
}

TEST(search_deck_by_id_param_zero_takes_first_monster) {
    EffectTable table;
    table.define(9900, {EffectTiming::Ignition,
                        {{OpKind::SearchDeckById, 0, EffectTarget::Self}}});
    std::vector<CardInstance> d1 = {spell(9900)};
    d1.insert(d1.end(), 4, vanilla(1, 1000, 1000));
    d1.push_back(vanilla(9002, 1200, 800));  // first monster in the deck
    d1.insert(d1.end(), 34, vanilla(1, 1000, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 1000, 1000),
                          &table);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::None);
    CHECK_EQ(duel.player(0).hand[4].id, 9002);
    CHECK_EQ(duel.player(0).deck.size(), 34u);
}

TEST(normal_spell_rejected_outside_main_phases_and_for_vanilla_cards) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {spell(kPotOfGreed), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::WrongPhase);
    CHECK_EQ(duel.player(0).hand.size(), 4u);  // 5 - the summoned 9001
    // A spell with no table entry returns NoEffect and changes nothing.
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P2 turn
    CHECK_EQ(duel.end_turn(), ActionError::None);  // back to P1 Main1
    Duel vanilla_duel =
        make_duel(deck_with(uniform_deck(1, 39, 1000, 1000),
                            {spell(kPotOfGreed)}),
                  uniform_deck(2, 40, 1000, 1000), nullptr);
    CHECK_EQ(vanilla_duel.activate_hand_spell(hand_index(vanilla_duel, 0,
                                                         kPotOfGreed)),
             ActionError::NoEffect);
    CHECK_EQ(vanilla_duel.player(0).hand.size(), 5u);
    CHECK_EQ(vanilla_duel.player(0).graveyard.size(), 0u);
    // Monsters are not spells; a bad index is out of range.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1)),
             ActionError::InvalidCardType);
    CHECK_EQ(duel.activate_hand_spell(99), ActionError::HandIndexOutOfRange);
}

// ------------------------------------------------------------- trap hole

TEST(trap_hole_window_lifecycle_just_set_then_legal_next_cycle) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {trap(kTrapHole), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 38, 2000, 2000), &test_table());
    // P1 turn 1: set Trap Hole and summon our own monster — a player's own
    // summon never opens a window for them (the owner would be the opponent,
    // who has nothing set).
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    CHECK(duel.player(0).spell_trap_zones[0]->set_this_turn);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK(!duel.trigger_window_open());
    // P2 turn 2: their summon opens P1's window, but the trap was set during
    // P1's still-current turn cycle -> TrapJustSet; resolve cleanly instead.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.pending_triggers(), std::vector<int>{0});
    CHECK_EQ(duel.activate_set_trap(0), ActionError::TrapJustSet);
    CHECK(duel.trigger_window_open());  // failed activation keeps it open
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(duel.pending_triggers().empty());
    CHECK(duel.monster_slot(1, 0).has_value());  // the summon survived
    // P1 turn 3 passes; P2 turn 4 summons again: now the trap is legal.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.pending_triggers(), std::vector<int>{0});
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    // The turn-4 summon lands in zone 1 (zone 0 holds the turn-2 survivor).
    CHECK(duel.monster_slot(1, 0).has_value());   // turn-2 monster survived
    CHECK(!duel.monster_slot(1, 1).has_value());  // summoned monster destroyed
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kTrapHole);
}

TEST(window_blocks_turn_phase_and_summon_actions) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {trap(kTrapHole)}),
        uniform_deck(2, 38, 2000, 2000), &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK(duel.trigger_window_open());
    // The summoning player is stuck until the window is resolved.
    CHECK_EQ(duel.end_turn(), ActionError::WindowOpen);
    CHECK_EQ(duel.enter_battle(), ActionError::WindowOpen);
    CHECK_EQ(duel.attack(0, 0), ActionError::WindowOpen);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::WindowOpen);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, 2)), ActionError::WindowOpen);
    CHECK_EQ(duel.change_position(0), ActionError::WindowOpen);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::WindowOpen);
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
}

// --------------------------------------------------------- mirror force

TEST(mirror_force_activation_fizzles_the_attack_without_damage) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {trap(kMirrorForce)}),
        deck_with(uniform_deck(2, 36, 2400, 2000),
                  {vanilla(9010, 2400, 2000), vanilla(9011, 1000, 1000)}),
        &test_table());
    // P1 turn 1: set Mirror Force (no window: setting is not summoning).
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMirrorForce)),
             ActionError::None);
    CHECK(!duel.trigger_window_open());
    // P2 turn 2: set a defense monster; P2's summon opens no P1 window
    // (Mirror Force is OnAttackDeclared, not OnSummon).
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9011), {}), ActionError::None);
    CHECK(!duel.trigger_window_open());
    // P1 turn 3 passes (clears Mirror Force's set-this-turn flag).
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // P2 turn 4: summon 9010 (zone 1; zone 0 holds the set 9011) and
    // declare a direct attack -> window BEFORE damage; the attack is
    // pending, no LP change, attacker not consumed.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9010), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(1, -1), ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK(duel.monster_slot(1, 1).has_value());
    CHECK(!duel.monster_slot(1, 1)->attacked_this_turn);
    // P1 activates Mirror Force: destroys the attacker's ATTACK-position
    // monsters (owner = defender -> "opponent" = attacker's side); the
    // face-down defense monster survives; the attack fizzles with no LP
    // change on either side.
    CHECK_EQ(duel.pending_triggers(), std::vector<int>{0});
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(1, 1).has_value());  // attacker destroyed
    CHECK(duel.monster_slot(1, 0).has_value());   // defense monster survives
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kMirrorForce);
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
}

TEST(mirror_force_declined_window_lets_the_attack_proceed) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {trap(kMirrorForce)}),
        deck_with(uniform_deck(2, 37, 2400, 2000),
                  {vanilla(9010, 2400, 2000)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9010), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P1 turn 3: flag clears
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 8000);  // no damage yet
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);
    // The pending attack resumes with normal T4a damage.
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 8000 - 2400);
    CHECK(duel.monster_slot(1, 0)->attacked_this_turn);
    CHECK_EQ(duel.attack(0, -1), ActionError::AlreadyAttacked);
}

// ----------------------------------------------------------- regression

TEST(vanilla_duel_never_opens_windows_and_keeps_t4a_behavior) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 2000, 1000),
                  {vanilla(9001, 2000, 1000), spell(kPotOfGreed)}),
        deck_with(uniform_deck(2, 38, 1000, 1000), {trap(kMirrorForce)}),
        nullptr);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(duel.pending_triggers().empty());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // P2 sets a real Mirror Force id but the vanilla Duel has no table.
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
             ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);  // immediate, no window
    CHECK_EQ(duel.player(1).life_points, 8000 - 2000);
    // No table -> spells have no effect either.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::NoEffect);
    CHECK_EQ(duel.player(0).hand.size(), 6u);  // 4 + turn-3 draw + turn-5 draw
}
