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

TEST(duel_monster_cannot_attack_twice_or_out_of_battle_phase) {
    Duel duel = make_duel(uniform_deck(1, 38, 2000, 1000),
                          uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::WrongPhase);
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
