#include <optional>
#include <vector>

#include "poc/duel/duel.hpp"
#include "test_support.hpp"

using namespace poc::duel;

namespace {

// Level-4 effect monster with the given stats (spell/trap not needed here).
CardInstance vanilla(uint16_t id, int atk, int def, int level = 4) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, level, 0x0F, SubType::Effect,
                                        atk, def);
    return card;
}

std::vector<CardInstance> uniform_deck(uint16_t id, int size, int atk, int def) {
    return std::vector<CardInstance>(size, vanilla(id, atk, def));
}

// Extras are placed at the FRONT of the deck so an unshuffled opening hand
// contains them; the filler deck is the remainder.
std::vector<CardInstance> deck_with(std::vector<CardInstance> deck,
                                    std::vector<CardInstance> extras) {
    extras.insert(extras.end(), deck.begin(), deck.end());
    return extras;
}

std::size_t hand_index(const Duel &duel, int player, uint16_t id) {
    const auto &hand = duel.player(player).hand;
    for (std::size_t i = 0; i < hand.size(); ++i) {
        if (hand[i].id == id) return i;
    }
    return static_cast<std::size_t>(-1);
}

Duel make_duel(std::vector<CardInstance> d1, std::vector<CardInstance> d2,
               uint32_t seed = 1234) {
    DuelConfig config;
    config.shuffle_decks = false;  // deterministic: extras lead the deck
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    Duel duel(std::move(d1), std::move(d2), config, seed);
    duel.start();
    return duel;
}

}  // namespace

TEST(duel_start_deals_five_and_first_player_skips_draw) {
    Duel duel = make_duel(uniform_deck(1, 40, 1000, 1000),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(1).hand.size(), 5u);
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK(duel.phase() == Phase::Main1);
    CHECK_EQ(duel.current_player(), 0);
    CHECK(!duel.over());
}

TEST(duel_second_player_draws_on_their_first_turn) {
    Duel duel = make_duel(uniform_deck(1, 40, 1000, 1000),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.current_player(), 1);
    CHECK_EQ(duel.player(1).hand.size(), 6u);  // 5 + draw
    CHECK_EQ(duel.player(0).hand.size(), 5u);
}

TEST(duel_deck_out_loses_the_duel) {
    Duel duel = make_duel(uniform_deck(1, 5, 1000, 1000),
                          uniform_deck(2, 5, 1000, 1000));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 0);  // player 1 cannot draw
}

TEST(duel_surrender_ends_the_duel_and_the_rival_wins) {
    Duel duel = make_duel(uniform_deck(1, 40, 1000, 1000),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.surrender(0), ActionError::None);
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 1);
    CHECK_EQ(duel.surrender(0), ActionError::DuelOver);
}

TEST(duel_normal_summon_places_monster_and_limits_one_per_turn) {
    Duel duel = make_duel(uniform_deck(1, 38, 1000, 1000),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1), Position::Attack, {}),
             ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1), Position::Attack, {}),
             ActionError::AlreadySummoned);
}

TEST(duel_level_seven_needs_two_tributes) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 8, 1000, 1000),
                                    {vanilla(9001, 3000, 2500, 7),
                                     vanilla(9002, 1000, 1000),
                                     vanilla(9003, 1000, 1000)}),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::InvalidTributes);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9002), Position::Attack, {}),
             ActionError::None);
    // One normal summon per turn: build the two bodies over two more turns.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9003), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    std::size_t tribute_a = static_cast<std::size_t>(-1);
    std::size_t tribute_b = static_cast<std::size_t>(-1);
    for (int z = 0; z < 5; ++z) {
        if (duel.monster_slot(0, z).has_value()) {
            if (tribute_a == static_cast<std::size_t>(-1)) tribute_a = z;
            else if (tribute_b == static_cast<std::size_t>(-1)) tribute_b = z;
        }
    }
    CHECK(tribute_a != static_cast<std::size_t>(-1));
    CHECK(tribute_b != static_cast<std::size_t>(-1));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {static_cast<int>(tribute_a), static_cast<int>(tribute_b)}),
             ActionError::None);
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    bool found = false;
    for (int z = 0; z < 5; ++z) {
        if (duel.monster_slot(0, z).has_value() &&
            duel.monster_slot(0, z)->id == 9001) {
            found = true;
        }
    }
    CHECK(found);
}

TEST(duel_set_monster_is_face_down_defense_and_cannot_attack) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000),
                                    {vanilla(9010, 2000, 1000)}),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9010), {}), ActionError::None);
    const auto &slot = duel.monster_slot(0, 0);
    CHECK(slot.has_value());
    CHECK(slot->face_down);
    CHECK(slot->position == Position::Defense);
    // The opener cannot attack on turn 1 at all, so reach their turn 3.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::CannotAttackFaceDown);
}

TEST(duel_battle_destroys_and_deals_difference_in_attack_position) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2000, 1000),
                                    {vanilla(9020, 2000, 1000)}),
                          deck_with(uniform_deck(2, 37, 1500, 2000),
                                    {vanilla(9030, 1500, 2000)}));
    // Player 1 summons their monster first (their Main1).
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9030), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9020), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());        // destroyed
    CHECK_EQ(duel.player(1).life_points, 8000 - 500);   // 2000 - 1500
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
}

namespace {
// Player 0 holds `mine` in Battle Phase against `theirs` (attack position).
Duel face_off(CardInstance mine, CardInstance theirs) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000), {mine}),
                          deck_with(uniform_deck(2, 39, 1000, 1000), {theirs}));
    duel.end_turn();
    duel.normal_summon(hand_index(duel, 1, theirs.id), Position::Attack, {});
    duel.end_turn();
    duel.normal_summon(hand_index(duel, 0, mine.id), Position::Attack, {});
    duel.enter_battle();
    return duel;
}
}  // namespace

TEST(duel_dark_elf_pays_1000_to_attack) {
    Duel duel = face_off(vanilla(550, 2000, 800), vanilla(9040, 1500, 1000));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 7000);
    CHECK_EQ(duel.player(1).life_points, 7500);
}

TEST(duel_panther_warrior_needs_a_tribute_to_attack) {
    Duel duel = face_off(vanilla(744, 2000, 1600), vanilla(9041, 1500, 1000));
    CHECK_EQ(duel.attack(0, 0), ActionError::AttackLocked);
}

TEST(duel_hayabusa_knight_attacks_twice) {
    Duel duel = face_off(vanilla(1336, 1000, 700), vanilla(9042, 500, 500));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AlreadyAttacked);
    CHECK_EQ(duel.player(1).life_points, 8000 - 500 - 1000);
}

TEST(duel_masked_sorcerer_draws_when_it_deals_damage) {
    Duel duel = face_off(vanilla(219, 1000, 900), vanilla(9043, 500, 500));
    const std::size_t before = duel.player(0).hand.size();
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), before + 1);
}

TEST(duel_steel_scorpion_destroys_its_attacker_on_the_third_end_phase) {
    Duel duel = face_off(vanilla(9044, 1000, 1000), vanilla(393, 250, 300));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    for (int turn = 0; turn < 4; ++turn) duel.end_turn();
    CHECK(duel.monster_slot(0, 0).has_value());
    duel.end_turn();
    CHECK(!duel.monster_slot(0, 0).has_value());
}

TEST(duel_electric_lizard_stops_the_next_attack) {
    Duel duel = face_off(vanilla(9045, 2000, 1000), vanilla(609, 850, 800));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    duel.end_turn();
    duel.end_turn();
    duel.enter_battle();
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);
}

TEST(duel_dimensional_warrior_removes_both_from_play) {
    Duel duel = face_off(vanilla(9046, 2000, 1000), vanilla(255, 1200, 1000));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(duel.player(0).graveyard.empty());
    CHECK(duel.player(1).graveyard.empty());
    CHECK_EQ(duel.player(0).banished.size(), static_cast<std::size_t>(1));
    CHECK_EQ(duel.player(1).banished.size(), static_cast<std::size_t>(1));
}

TEST(duel_mad_sword_beast_pierces_defense) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(1341, 1400, 1200)}),
                          deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9047, 500, 900)}));
    duel.end_turn();
    duel.normal_summon(hand_index(duel, 1, 9047), Position::Defense, {});
    duel.end_turn();
    duel.normal_summon(hand_index(duel, 0, 1341), Position::Attack, {});
    duel.enter_battle();
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 7500);
}

TEST(duel_goblin_attack_force_turns_to_defense_after_attacking) {
    Duel duel = face_off(vanilla(1344, 2300, 0), vanilla(9048, 500, 500));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK(duel.monster_slot(0, 0)->position == Position::Defense);
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);
}

TEST(duel_rocket_warrior_is_unharmed_and_weakens_its_target) {
    Duel duel = face_off(vanilla(1231, 1500, 1300), vanilla(9049, 2000, 500));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.monster_slot(1, 0)->props.atk(), 1500);
}

TEST(duel_red_moon_baby_revives_its_victim_after_battle) {
    Duel duel = face_off(vanilla(1340, 700, 1000), vanilla(9050, 500, 500));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK(duel.monster_slot(0, 1).has_value());
    CHECK_EQ(duel.monster_slot(0, 1)->id, 9050);
}

TEST(duel_blast_sphere_climbs_on_its_attacker_and_explodes) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(9051, 1800, 1000)}),
                          deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(735, 1400, 1400)}));
    duel.end_turn();
    duel.set_monster(hand_index(duel, 1, 735), {});
    duel.end_turn();
    duel.normal_summon(hand_index(duel, 0, 9051), Position::Attack, {});
    duel.enter_battle();
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 8000);
    duel.end_turn();
    duel.end_turn();
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 6200);
}

TEST(duel_kuriboh_stops_the_battle_damage) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(9052, 1800, 1000)}),
                          deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(57, 300, 200)}));
    duel.end_turn();
    duel.end_turn();
    duel.normal_summon(hand_index(duel, 0, 9052), Position::Attack, {});
    duel.enter_battle();
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
}

TEST(duel_sanga_negates_one_attack) {
    Duel duel = face_off(vanilla(9053, 3000, 1000), vanilla(370, 2600, 2200));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(duel.monster_slot(1, 0).has_value());
}

TEST(duel_a_monster_that_attacked_keeps_its_position) {
    Duel duel = face_off(vanilla(9054, 2000, 1000), vanilla(9055, 500, 500));
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);
}

TEST(duel_kuriboh_asks_before_it_is_discarded) {
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;
    config.choose_flip_targets = true;
    Duel duel(deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(9056, 1800, 1000)}),
              deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(57, 300, 200)}), config, 1234);
    duel.start();
    duel.end_turn();
    duel.end_turn();
    duel.normal_summon(hand_index(duel, 0, 9056), Position::Attack, {});
    duel.enter_battle();
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.battle_prompt_choices().size(), 1u);
    CHECK_EQ(duel.choose_flip_target(0), ActionError::None);  // declined
    CHECK_EQ(duel.player(1).life_points, 6200);
    CHECK(duel.player(1).graveyard.empty());
}

TEST(duel_zombyra_loses_200_atk_per_battle_kill) {
    // Card 1523 (Zombyra the Dark, 2100/500): each monster destroyed in battle
    // permanently reduces its ATK by 200 while it stays on the field.
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2100, 500),
                                    {vanilla(1523, 2100, 500)}),
                          deck_with(uniform_deck(2, 37, 1000, 1000),
                                    {vanilla(9031, 1000, 1000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9031), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1523), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1900);
}

TEST(duel_defense_position_destroys_without_player_damage) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2000, 1000),
                                    {vanilla(9020, 2000, 1000)}),
                          deck_with(uniform_deck(2, 37, 1500, 1500),
                                    {vanilla(9030, 1500, 1500)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9030), Position::Defense, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9020), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(1).life_points, 8000);  // no battle damage
}

// L68b device repro (user report "el sistema de combate esta completamente
// roto"): zone0 attacker (1700) beat the opponent's zone0 (1400) while MY
// zone1 held a second monster (1700/1200). On device the WINNING attacker
// vanished from the field after the battle while the second monster
// survived and the opponent took the correct 300. The existing battle
// tests never assert that a winning attacker SURVIVES, so this pins it.
TEST(repro_winning_attacker_survives_with_second_monster_present) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1000, 1000),
                                    {vanilla(9060, 1700, 1000),
                                     vanilla(9061, 1700, 1200)}),
                          deck_with(uniform_deck(2, 37, 1400, 1200),
                                    {vanilla(9070, 1400, 1200)}));
    // My turn 1: Neo -> zone 0.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9060), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // Opponent turn: Winged Dragon -> zone 0.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9070), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // My turn 2: Ansatsu -> zone 1, then battle: Neo attacks.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9061), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());       // defender destroyed
    CHECK_EQ(duel.player(1).life_points, 8000 - 300);  // 1700 - 1400
    CHECK(duel.monster_slot(0, 0).has_value());        // WINNING attacker survives
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1700);
    CHECK(duel.monster_slot(0, 1).has_value());        // second monster untouched
    CHECK_EQ(duel.monster_slot(0, 1)->props.atk(), 1700);
}

TEST(duel_weaker_attacker_is_destroyed_and_owner_takes_damage) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1000, 1000),
                                    {vanilla(9040, 1000, 1000)}),
                          deck_with(uniform_deck(2, 37, 2400, 2000),
                                    {vanilla(9050, 2400, 2000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9050), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9040), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 8000 - 1400);
}

TEST(duel_equal_attack_destroys_both_without_damage) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1500, 1000),
                                    {vanilla(9060, 1500, 1000)}),
                          deck_with(uniform_deck(2, 37, 1500, 2000),
                                    {vanilla(9070, 1500, 2000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9070), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9060), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
}

TEST(duel_direct_attack_can_win_the_duel) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2000, 1000),
                                    {vanilla(9080, 2000, 1000)}),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9080), Position::Attack, {}),
             ActionError::None);
    duel.set_life_points(1, 1500);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 0);
    CHECK_EQ(duel.player(1).life_points, -500);
}

// Rule (user, verbatim): attacking a defense-position monster with LESS
// attack than its defense costs the attacker's controller the difference
// ("si atacas con un monstruo de 1500 de ATK a uno de 2000 de DEF te haces
// 500 de dano"); nobody is destroyed.
TEST(duel_attacking_a_stronger_defense_monster_hurts_the_attacker_by_the_difference) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1500, 1000),
                                    {vanilla(9083, 1500, 1000)}),
                          deck_with(uniform_deck(2, 37, 1000, 2000),
                                    {vanilla(9084, 1000, 2000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9084), Position::Defense, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9083), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());   // the attacker survives
    CHECK(duel.monster_slot(1, 0).has_value());   // the defender survives
    CHECK_EQ(duel.player(0).life_points, 8000 - 500);
    CHECK_EQ(duel.player(1).life_points, 8000);
}

// Rule (user): the player who OPENS the duel never attacks on that first
// turn (it could hit the life points directly); the second player already
// can on their first turn, and the opener can from their second turn.
TEST(duel_the_opening_player_cannot_attack_on_the_first_turn) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2000, 1000),
                                    {vanilla(9085, 2000, 1000)}),
                          deck_with(uniform_deck(2, 37, 1500, 1500),
                                    {vanilla(9086, 1500, 1500)}));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9085), Position::Attack, {}),
             ActionError::None);
    // The opener never gets a Battle Phase: entering it is refused outright
    // (user report), so the duel stays in Main 1 and the attack gate below
    // is unreachable on this turn.
    CHECK_EQ(duel.enter_battle(), ActionError::AttackLocked);
    CHECK_EQ(duel.attack(0, -1), ActionError::WrongPhase);  // never left Main 1
    CHECK_EQ(duel.player(1).life_points, 8000);
    // The second player's first turn: attacking is allowed.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9086), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    // The opener's second turn: attacking is allowed too.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
}

// Rule: a direct attack is only legal while the defender controls no
// monster; with one on the field the attacker must pick a monster target.
TEST(duel_direct_attack_is_rejected_while_the_defender_has_a_monster) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2000, 1000),
                                    {vanilla(9081, 2000, 1000)}),
                          deck_with(uniform_deck(2, 37, 1500, 1500),
                                    {vanilla(9082, 1500, 1500)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9082), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9081), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::InvalidTarget);
    CHECK_EQ(duel.player(1).life_points, 8000);
    // The rejected attack burned nothing: the legal target still works.
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
}

TEST(duel_monster_cannot_attack_twice_or_out_of_battle_phase) {
    Duel duel = make_duel(uniform_deck(1, 38, 2000, 1000),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::WrongPhase);
    // The opener cannot attack on turn 1 at all, so reach their turn 3.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AlreadyAttacked);
}

TEST(duel_change_position_once_per_turn_after_the_summon_turn) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2000, 1000),
                                    {vanilla(9090, 2000, 1000)}),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9090), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(duel.monster_slot(0, 0)->position == Position::Defense);
    CHECK_EQ(duel.change_position(0), ActionError::AlreadyChanged);
}

// ------------------------------------------ T4b-3: flip summon (era 2003)

TEST(flip_summon_is_legal_once_and_never_the_turn_the_monster_was_set) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 2000, 1000),
                                    {vanilla(9095, 1800, 1000)}),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9095), {}), ActionError::None);
    CHECK(duel.monster_slot(0, 0)->face_down);
    // Era rule: a monster CANNOT be flip-summoned the turn it was set;
    // the rejected call consumes nothing.
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);
    CHECK(duel.monster_slot(0, 0)->face_down);  // still set
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // Own following turn: flip summon is legal EXACTLY once.
    CHECK(duel.phase() == Phase::Main1);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0)->face_down);                 // face-up now
    CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
    CHECK(duel.monster_slot(0, 0)->position_changed_this_turn); // flipped this turn
    // Second flip (or any position change) in the same turn is rejected.
    CHECK_EQ(duel.change_position(0), ActionError::AlreadyChanged);
    CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
    // The flip consumed the once-per-turn change: the turn after, the
    // face-up monster follows the ordinary change-position rules.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(duel.monster_slot(0, 0)->position == Position::Defense);
}

// T4b-3: attacking a SET monster flips it face-up into ATTACK position and
// the battle then compares ATK vs ATK (era 2003), whatever the target's
// real DEF says. One fresh deterministic duel per battle outcome.
TEST(attack_on_a_face_down_target_flips_it_in_defense_and_applies_the_defense_rules) {
    auto battle = [](int attacker_atk, int target_atk, int target_def,
                     std::uint16_t attacker_id, std::uint16_t target_id) {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 37, attacker_atk, 1000),
                      {vanilla(attacker_id, attacker_atk, 1000)}),
            deck_with(uniform_deck(2, 37, 1000, 1000),
                      {vanilla(target_id, target_atk, target_def)}));
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, attacker_id),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.set_monster(hand_index(duel, 1, target_id), {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.enter_battle(), ActionError::None);
        CHECK_EQ(duel.attack(0, 0), ActionError::None);
        return duel;
    };
    // (a) attacker wins: 2000 vs set 1500/500 -> the set monster flips in
    // DEFENSE and its 500 DEF loses: destroyed, NO life points lost.
    {
        Duel duel = battle(2000, 1500, 500, 9201, 9211);
        CHECK(!duel.monster_slot(1, 0).has_value());      // target destroyed
        CHECK_EQ(duel.player(1).life_points, 8000);        // defense: no damage
        CHECK(duel.monster_slot(0, 0).has_value());        // attacker alive
        CHECK(duel.monster_slot(0, 0)->attacked_this_turn);
        CHECK_EQ(duel.player(0).life_points, 8000);
        CHECK_EQ(duel.player(0).graveyard.size(), 0u);
        CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    }
    // (b) attacker loses: 1000 vs set 2400/2000 -> nobody is destroyed, the
    // attacker's controller pays the DEF gap (1000) and the target stays
    // flipped face-up in DEFENSE.
    {
        Duel duel = battle(1000, 2400, 2000, 9202, 9212);
        CHECK(duel.monster_slot(0, 0).has_value());        // attacker alive
        CHECK_EQ(duel.player(0).life_points, 8000 - 1000);  // 2000 - 1000
        CHECK(duel.monster_slot(1, 0).has_value());        // target survived
        CHECK(!duel.monster_slot(1, 0)->face_down);        // FLIPPED face-up
        CHECK(duel.monster_slot(1, 0)->position == Position::Defense);
        CHECK_EQ(duel.monster_slot(1, 0)->id, 9212);
        CHECK_EQ(duel.player(1).life_points, 8000);
    }
    // (c) ATK equal to DEF: nothing happens (1500 vs set 1000/1500).
    {
        Duel duel = battle(1500, 1000, 1500, 9203, 9213);
        CHECK(duel.monster_slot(0, 0).has_value());
        CHECK(duel.monster_slot(1, 0).has_value());
        CHECK_EQ(duel.player(0).life_points, 8000);
        CHECK_EQ(duel.player(1).life_points, 8000);
        CHECK_EQ(duel.player(0).graveyard.size(), 0u);
        CHECK_EQ(duel.player(1).graveyard.size(), 0u);
    }
    // (d) the target's ATK is irrelevant in defense: 1800 vs set 3000/1000
    // -> destroyed, no damage to anyone.
    {
        Duel duel = battle(1800, 3000, 1000, 9204, 9214);
        CHECK(!duel.monster_slot(1, 0).has_value());
        CHECK_EQ(duel.player(1).life_points, 8000);
        CHECK(duel.monster_slot(0, 0).has_value());
        CHECK_EQ(duel.player(0).life_points, 8000);
    }
}

TEST(drawing_the_fifth_exodia_piece_wins_the_duel_on_the_spot) {
    // P1's opening hand holds four pieces (16..19) plus a filler; its first
    // turn draw is the head (20).
    std::vector<CardInstance> d2 = {vanilla(16, 200, 300), vanilla(17, 200, 300),
                                    vanilla(18, 200, 300), vanilla(19, 200, 300),
                                    vanilla(9300, 100, 100), vanilla(20, 1000, 1000)};
    d2.insert(d2.end(), 34, vanilla(2, 1000, 1000));
    Duel duel = make_duel(uniform_deck(1, 40, 1000, 1000), std::move(d2));
    CHECK(!duel.over());  // the opening deal never wins by itself
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P1 draws the head
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 1);
    CHECK(duel.exodia_victory());
    CHECK_EQ(duel.player(0).life_points, 8000);  // no damage involved
    CHECK_EQ(duel.player(1).life_points, 8000);
}

TEST(four_exodia_pieces_do_not_win_and_a_normal_loss_is_not_an_exodia_victory) {
    std::vector<CardInstance> d2 = {vanilla(16, 200, 300), vanilla(17, 200, 300),
                                    vanilla(18, 200, 300), vanilla(19, 200, 300),
                                    vanilla(9300, 100, 100), vanilla(9301, 100, 100)};
    d2.insert(d2.end(), 34, vanilla(2, 1000, 1000));
    Duel duel = make_duel(uniform_deck(1, 40, 1000, 1000), std::move(d2));
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.over());
    CHECK(!duel.exodia_victory());
    CHECK_EQ(duel.winner(), -1);
}

TEST(the_opening_player_draws_on_the_first_turn_by_default) {
    DuelConfig config;
    config.shuffle_decks = false;
    Duel duel(uniform_deck(1, 40, 1000, 1000), uniform_deck(2, 40, 1000, 1000),
              config, 1234);
    duel.start();
    CHECK_EQ(duel.current_player(), 0);
    CHECK_EQ(duel.player(0).hand.size(), 6u);  // 5 + the opener's draw
    CHECK_EQ(duel.player(0).deck.size(), 34u);
    CHECK_EQ(duel.player(1).hand.size(), 5u);
}

// ------------------------------------------------ T4b-3: Main Phase 2

TEST(enter_main2_is_legal_only_from_battle_and_the_turn_ends_from_main2) {
    // P0 hand: two monsters + one spell, so every Main2 action gate can
    // be exercised in the new phase.
    CardInstance spell_card;
    spell_card.id = 9303;
    spell_card.props = CardProps::from_values(Attribute::Dark, 0,
                                              CardProps::kSpellType,
                                              SubType::Normal, 0, 0);
    std::vector<CardInstance> d1 = {vanilla(9301, 1500, 1000),
                                    vanilla(9302, 1400, 1000), spell_card};
    d1.insert(d1.end(), 35, vanilla(1, 1000, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 1000, 1000));

    // The opener has no Battle Phase (enter_battle refuses it), so reach a
    // later turn of the same player before the Main2 sequence; the extra
    // draw comes with that turn.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);

    // Rejected in Main1.
    CHECK_EQ(duel.enter_main2(), ActionError::WrongPhase);
    CHECK(duel.phase() == Phase::Main1);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    // Era rule: Main Phase 2 opens from Battle even with ZERO attacks.
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK(duel.phase() == Phase::Main2);
    // Rejected again once already inside Main2.
    CHECK_EQ(duel.enter_main2(), ActionError::WrongPhase);
    CHECK(duel.phase() == Phase::Main2);

    // The existing Main1 action gates accept Main2 (pinned here because
    // Main2 was previously unreachable): spell activation first (this duel
    // runs without an effect table, so the activation passes the PHASE
    // gate and stops at NoEffect - a WrongPhase would mean Main2 is
    // rejected; the failed activation keeps the hand intact), then a
    // normal summon. Monster set is pinned in the flip-in-Main2 test
    // (only one normal summon/set per turn).
    CHECK_EQ(duel.activate_hand_spell(2), ActionError::NoEffect);
    // 6 = the 5-card opening hand + the draw of the turn reached above,
    // minus the summoned 9001: the rejected activation frees nothing.
    CHECK_EQ(duel.player(0).hand.size(), 6u);
    CHECK_EQ(duel.normal_summon(0, Position::Attack, {}), ActionError::None);
    // end_turn from Main2 works and hands over to the opponent's Main1.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.current_player(), 1);
    CHECK(duel.phase() == Phase::Main1);
    // The OPPONENT cannot enter Main2 either: same single Battle-only gate
    // (their turn always starts in Main1).
    CHECK_EQ(duel.enter_main2(), ActionError::WrongPhase);
    CHECK(duel.phase() == Phase::Main1);
    // ...but from their own Battle phase it is legal for them too.
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK(duel.phase() == Phase::Main2);
    CHECK_EQ(duel.current_player(), 1);
}

TEST(flip_summon_is_also_legal_in_main_phase_2) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1600, 1000),
                                    {vanilla(9310, 1600, 1000)}),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9310), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    // The flip summon gate is Main1 OR Main2 (and the monster was not set
    // this turn), so it lands here exactly like in Main1.
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0)->face_down);
    CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
    // set_monster accepts Main2 as well (its summon budget is untouched:
    // the flip summon above is not a normal summon).
    CHECK_EQ(duel.set_monster(1, {}), ActionError::None);
    CHECK(duel.monster_slot(0, 1).has_value());
    CHECK(duel.monster_slot(0, 1)->face_down);
}

// --- T11b / S11.6: the RPS winner decides who starts the duel. ---

TEST(duel_starting_player_seat_one_opens_the_duel_and_skips_their_draw) {
    DuelConfig config;
    config.shuffle_decks = false;  // deterministic
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    config.starting_player = 1;
    Duel duel(uniform_deck(1, 40, 1000, 1000),
              uniform_deck(2, 40, 1000, 1000), config, 1234);
    duel.start();
    CHECK_EQ(duel.current_player(), 1);
    CHECK(duel.phase() == Phase::Main1);
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    // The first-turn skip-draw rule applies to whoever STARTS (seat 1 now):
    // seat 1 keeps its opening hand of five.
    CHECK_EQ(duel.player(1).hand.size(), 5u);
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK(!duel.over());
    // The first_turn_ flag was consumed by the starting seat, so seat 0
    // DRAWS on its first (now second of the duel) turn.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.current_player(), 0);
    CHECK_EQ(duel.player(0).hand.size(), 6u);  // 5 + draw
    CHECK_EQ(duel.player(1).hand.size(), 5u);
}

TEST(duel_starting_player_values_other_than_seat_one_start_seat_zero) {
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    config.starting_player = 5;  // normalized: only 1 selects seat 1
    Duel duel(uniform_deck(1, 40, 1000, 1000),
              uniform_deck(2, 40, 1000, 1000), config, 1234);
    duel.start();
    CHECK_EQ(duel.current_player(), 0);
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(1).hand.size(), 5u);
}

// --- S19.7: the Fusion Deck is a separate pile from the main deck. ---

TEST(fusion_deck_stays_out_of_the_main_deck_and_survives_start) {
    DuelConfig config;
    config.shuffle_decks = true;  // the main deck must not carry it anyway
    Duel duel(uniform_deck(1, 40, 1000, 1000),
              uniform_deck(2, 40, 1000, 1000), config, 1234);
    // Order matters: the Fusion Deck is installed before the duel starts, so
    // start() is the risk being pinned here (it shuffles and draws).
    duel.set_fusion_deck(0, {vanilla(408, 2800, 2800), vanilla(409, 0, 0),
                            vanilla(410, 0, 0)});
    duel.start();

    // Nothing was drawn out of it and it was not shuffled into the deck:
    // 40 main cards minus the opening hand of five and the opener's draw.
    CHECK_EQ(duel.player(0).deck.size(), 34u);
    CHECK_EQ(duel.player(0).hand.size(), 6u);
    CHECK_EQ(duel.player(0).fusion_deck.size(), 3u);
    CHECK_EQ(duel.player(0).fusion_deck[0].id, static_cast<uint16_t>(408));
    CHECK_EQ(duel.player(0).fusion_deck[1].id, static_cast<uint16_t>(409));
    CHECK_EQ(duel.player(0).fusion_deck[2].id, static_cast<uint16_t>(410));

    // Seat 1 keeps its own, empty by default (no starter seeds it here).
    CHECK_EQ(duel.player(1).fusion_deck.size(), 0u);

    // A full duel turn cycle never pulls from the Fusion Deck: after both
    // seats play a turn the pile is byte-for-byte what was installed.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(0).fusion_deck.size(), 3u);
    CHECK_EQ(duel.player(0).fusion_deck[0].id, static_cast<uint16_t>(408));
}

TEST(fusion_deck_is_installed_per_seat) {
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    Duel duel(uniform_deck(1, 40, 1000, 1000),
              uniform_deck(2, 40, 1000, 1000), config, 1234);
    duel.set_fusion_deck(0, {vanilla(408, 2800, 2800)});
    duel.set_fusion_deck(1, {vanilla(411, 0, 0), vanilla(412, 0, 0)});
    duel.start();
    CHECK_EQ(duel.player(0).fusion_deck.size(), 1u);
    CHECK_EQ(duel.player(1).fusion_deck.size(), 2u);
    CHECK_EQ(duel.player(1).fusion_deck[0].id, static_cast<uint16_t>(411));
}

TEST(fusion_deck_rejects_an_out_of_range_seat) {
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    Duel duel(uniform_deck(1, 40, 1000, 1000),
              uniform_deck(2, 40, 1000, 1000), config, 1234);
    // A seat index outside 0..1 is ignored instead of writing out of bounds
    // (the id comes from the JNI bridge).
    duel.set_fusion_deck(-1, {vanilla(408, 2800, 2800)});
    duel.set_fusion_deck(2, {vanilla(409, 0, 0)});
    CHECK_EQ(duel.player(0).fusion_deck.size(), 0u);
    CHECK_EQ(duel.player(1).fusion_deck.size(), 0u);
}
