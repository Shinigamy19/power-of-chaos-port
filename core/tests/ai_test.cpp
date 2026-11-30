// T5 (S5): PoC-style duel AI. Every decision goes through the PUBLIC Duel
// API only. Thresholds implemented here are documented verbatim in
// ai.hpp; the tests pin them one by one.
#include <cstdint>
#include <optional>
#include <vector>

#include "poc/duel/ai.hpp"
#include "poc/duel/duel.hpp"
#include "poc/duel/effects.hpp"
#include "poc/duel/fusion.hpp"
#include "test_support.hpp"

using namespace poc::duel;

namespace {

// Real Power of Chaos master-catalog ids (see EffectTable::builtin()).
constexpr std::uint16_t kPotOfGreed = 1010;
constexpr std::uint16_t kDarkHole = 335;
constexpr std::uint16_t kRaigeki = 336;
constexpr std::uint16_t kMonsterReborn = 1008;
constexpr std::uint16_t kFusionSage = 1040;  // documented "never activate"
constexpr std::uint16_t kTrapHole = 1002;
constexpr std::uint16_t kMirrorForce = 1056;
// T4b-2: era-staple ids (see EffectTable::builtin()).
constexpr std::uint16_t kSangan = 47;
constexpr std::uint16_t kSwordsOfRevealingLight = 347;
constexpr std::uint16_t kNoblemanOfCrossout = 1157;
constexpr std::uint16_t kDelinquentDuo = 1071;
constexpr std::uint16_t kCardDestruction = 1221;
constexpr std::uint16_t kConfiscation = 1070;
// T4b-3: flip monsters (real ids, see EffectTable::builtin()).
constexpr std::uint16_t kManEaterBug = 500;
constexpr std::uint16_t kHaneHane = 540;
constexpr std::uint16_t kMagicianOfFaith = 427;
// T4b-5: batch 3 (real ids, see EffectTable::builtin()).
constexpr std::uint16_t kMagicCylinder = 1214;
constexpr std::uint16_t kHarpiesFeatherDuster = 671;
constexpr std::uint16_t kMaskOfDarkness = 101;
// S23 (L188): the response-window counters (see duel-effects-re.md).
constexpr std::uint16_t kMagicJammer = 1029;
// S21.3: the fusion ids the measured table pairs up (see fusion_test.cpp).
constexpr std::uint16_t kPolymerization = 1003;
constexpr std::uint16_t kMetalDragon = 408;    // 408 <= 556 + 560
constexpr std::uint16_t kSteelOgre = 556;
constexpr std::uint16_t kLesserDragon = 560;
// Two recipes with DISJOINT materials, for the "strongest result wins" rule:
// 14 <= 141 + 292 and 29 <= 23 + 99 (measured table).
constexpr std::uint16_t kFusionA = 14;
constexpr std::uint16_t kFusionB = 29;
constexpr std::uint16_t kMatA1 = 141;
constexpr std::uint16_t kMatA2 = 292;
constexpr std::uint16_t kMatB1 = 23;
constexpr std::uint16_t kMatB2 = 99;

// Synthetic vanilla helpers (same shape as duel_test/effects_test).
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

int monster_count(const Duel &duel, int player) {
    int count = 0;
    for (int z = 0; z < 5; ++z) {
        if (duel.monster_slot(player, z).has_value()) ++count;
    }
    return count;
}

bool field_has(const Duel &duel, int player, std::uint16_t id) {
    for (int z = 0; z < 5; ++z) {
        const auto &slot = duel.monster_slot(player, z);
        if (slot.has_value() && slot->id == id) return true;
    }
    return false;
}

bool graveyard_has(const Duel &duel, int player, std::uint16_t id) {
    for (const CardInstance &card : duel.player(player).graveyard) {
        if (card.id == id) return true;
    }
    return false;
}

// The builtin table lives for the whole test binary (the Duel keeps a
// non-owning pointer).
const EffectTable &test_table() {
    static const EffectTable table = EffectTable::builtin();
    return table;
}

Duel make_duel(std::vector<CardInstance> d1, std::vector<CardInstance> d2,
               std::uint32_t seed = 1234) {
    DuelConfig config;
    config.shuffle_decks = false;  // deterministic: extras lead the deck
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    Duel duel(std::move(d1), std::move(d2), config, seed, &test_table());
    duel.start();
    return duel;
}

// S21.3: the builtin fusion table outlives every Duel in this binary (the
// Duel keeps a non-owning pointer, exactly like the effect table).
const FusionTable &fusion_table() {
    static const FusionTable table = FusionTable::builtin();
    return table;
}

// A duel whose seat 0 owns a Fusion Deck: the table and the deck are
// installed BEFORE start() so the order under test is the real one.
Duel make_fusion_duel(std::vector<CardInstance> extras,
                      std::vector<CardInstance> fusion_deck) {
    std::vector<CardInstance> deck =
        std::vector<CardInstance>(40 - extras.size(), vanilla(1, 1000, 1000));
    extras.insert(extras.end(), deck.begin(), deck.end());
    DuelConfig config;
    config.shuffle_decks = false;  // deterministic: extras lead the hand
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    Duel duel(extras, uniform_deck(2, 40, 1000, 1000), config, 1234,
              &test_table());
    duel.set_fusion_table(&fusion_table());
    duel.set_fusion_deck(0, std::move(fusion_deck));
    duel.start();
    return duel;
}

}  // namespace

// --------------------------------------------------------- difficulty gates

TEST(ai_level_gates_spell_activation_pot_of_greed) {
    // (a) level 1 never activates spells from hand; level 3 always
    // activates Pot of Greed.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000), {spell(kPotOfGreed)}),
            uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{3, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(graveyard_has(duel, 0, kPotOfGreed));       // activated
        CHECK_EQ(hand_index(duel, 0, kPotOfGreed),
                 static_cast<std::size_t>(-1));           // left the hand
    }
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000), {spell(kPotOfGreed)}),
            uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{1, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(!graveyard_has(duel, 0, kPotOfGreed));      // kept in hand
        CHECK(hand_index(duel, 0, kPotOfGreed) !=
              static_cast<std::size_t>(-1));
        CHECK_EQ(duel.player(0).graveyard.size(), 0u);
    }
}

// Original FUN_00580940 (REA): hand spells are scanned in FIXED priority
// order (Pot 0x3f2 before Dark Hole 0x14f), not hand order. With both
// activable and Dark Hole FIRST in hand, the AI must activate Pot first.
TEST(ai_activates_spells_in_original_priority_order) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1400, 1000),
                  {spell(kDarkHole), spell(kPotOfGreed)}),  // hand order: DH, Pot
        deck_with(uniform_deck(2, 40, 1000, 1000), {vanilla(9400, 1500, 1000)}));
    DuelAI ai(0, AIConfig{5, 42});
    // Force P1's turn and summon a monster so Dark Hole is activable for P0.
    CHECK_EQ(duel.end_turn(), ActionError::None);           // P0 -> P1
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9400), Position::Attack, {}), ActionError::None);
    CHECK(field_has(duel, 1, 9400));
    CHECK_EQ(duel.end_turn(), ActionError::None);           // P1 -> P0
    CHECK_EQ(duel.current_player(), 0);
    const auto act_before = duel.activations().size();
    ai.run_turn(duel);
    // The FIRST AI spell activation is Pot of Greed (1010), not Dark Hole
    // (335), even though Dark Hole was earlier in hand.
    const auto &acts = duel.activations();
    bool first_is_pot = false;
    for (std::size_t i = act_before; i < acts.size(); ++i) {
        if (acts[i].player != 0 || acts[i].kind != Duel::ActivationKind::Spell) continue;
        first_is_pot = (acts[i].card_id == kPotOfGreed);
        break;
    }
    CHECK(first_is_pot);
}

TEST(ai_dark_hole_state100_requires_no_exodia_piece_and_own_sangan_or_witch) {
    // D13: 0x580940 case 100 — Dark Hole only when the AI holds no Exodia
    // piece (ids 16..20) AND controls Sangan 47 or Witch 573 on its field.
    // Positive: own Sangan, rival monster, no Exodia -> Dark Hole played.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000),
                      {spell(kDarkHole), vanilla(47, 1200, 1000)}),  // Sangan en mano de P0
            deck_with(uniform_deck(2, 40, 1000, 1000), {vanilla(9402, 1500, 1000)}));
        DuelAI ai(0, AIConfig{5, 42});
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 47), Position::Attack, {}), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);                 // P0 -> P1
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9402), Position::Attack, {}), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);                 // P1 -> P0
        CHECK_EQ(duel.current_player(), 0);
        ai.run_turn(duel);
        CHECK(graveyard_has(duel, 0, kDarkHole));
        CHECK(!field_has(duel, 1, 9402));
    }
    // Negative: an Exodia piece in hand blocks Dark Hole.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000),
                      {spell(kDarkHole), vanilla(47, 1200, 1000), vanilla(16, 900, 900)}),  // pieza Exodia
            deck_with(uniform_deck(2, 40, 1000, 1000), {vanilla(9402, 1500, 1000)}));
        DuelAI ai(0, AIConfig{5, 42});
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 47), Position::Attack, {}), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9402), Position::Attack, {}), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.current_player(), 0);
        ai.run_turn(duel);
        CHECK(!graveyard_has(duel, 0, kDarkHole));  // sigue en mano
        CHECK(field_has(duel, 1, 9402));
    }
}

TEST(ai_level_gates_trap_setting) {
    // (b) level 2 sets Trap Hole; level 1 keeps it in hand.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000), {trap(kTrapHole)}),
            uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{2, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        const auto &zone = duel.player(0).spell_trap_zones[0];
        CHECK(zone.has_value());
        if (zone.has_value()) {
            CHECK_EQ(zone->id, kTrapHole);
            CHECK(!zone->set_this_turn);  // run_turn ended the turn: usable next turn
            CHECK(zone->face_down);
        }
        CHECK_EQ(hand_index(duel, 0, kTrapHole),
                 static_cast<std::size_t>(-1));  // left the hand
    }
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000), {trap(kTrapHole)}),
            uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{1, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        for (int z = 0; z < 5; ++z) {
            CHECK(!duel.player(0).spell_trap_zones[z].has_value());
        }
        CHECK(hand_index(duel, 0, kTrapHole) !=
              static_cast<std::size_t>(-1));  // still in hand
    }
}

TEST(ai_monster_choice_first_playable_vs_highest_atk) {
    // (c) level 2 summons the FIRST playable monster (800 atk); level 4
    // summons the highest-atk one (2000). Opponent empty -> attack summon.
    std::vector<CardInstance> extras = {vanilla(9100, 800, 600),
                                        vanilla(9200, 2000, 1000)};
    {
        Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1400, 1000),
                                        extras),
                              uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{2, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(field_has(duel, 0, 9100));  // first playable in hand order
        CHECK(!field_has(duel, 0, 9200));
        CHECK(hand_index(duel, 0, 9200) != static_cast<std::size_t>(-1));
    }
    {
        Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1400, 1000),
                                        extras),
                              uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{4, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(field_has(duel, 0, 9200));  // highest atk wins the pick
        CHECK(!field_has(duel, 0, 9100));
        CHECK(hand_index(duel, 0, 9100) != static_cast<std::size_t>(-1));
    }
}

// ----------------------------------------------------------- tribute logic

TEST(ai_level5_tribute_summons_with_lowest_atk_bodies) {
    // Hand: [1000 atk, 800 atk, 2500/L7 boss, Sage, Sage]; fillers are
    // 0-atk monsters so drawn cards never outrank the scripted picks.
    // T1: summon the 1000 body; T3: summon the 800 body; T5: boss is
    // playable and both bodies are tributed (lowest first).
    Duel duel = make_duel(
        deck_with(uniform_deck(9001, 35, 0, 0),
                  {vanilla(9110, 1000, 1000), vanilla(9120, 800, 800),
                   vanilla(9130, 2500, 2000, 7), spell(kFusionSage),
                   spell(kFusionSage)}),
        deck_with(uniform_deck(9002, 35, 500, 500),
                  {spell(kFusionSage), spell(kFusionSage),
                   spell(kFusionSage), spell(kFusionSage),
                   spell(kFusionSage)}));
    DuelAI ai(0, AIConfig{5, 42});
    DuelAI opp(1, AIConfig{1, 43});  // hand of Sages: never plays anything
    int steps = 0;
    while (!duel.over() && steps < 6) {
        if (duel.current_player() == 0) ai.run_turn(duel);
        else opp.run_turn(duel);
        ++steps;
    }
    CHECK_EQ(ai.errors(), 0);
    CHECK_EQ(opp.errors(), 0);
    // Boss was tribute-summoned face-up attack on P0's THIRD turn.
    CHECK(field_has(duel, 0, 9130));
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    CHECK(graveyard_has(duel, 0, 9110));  // lowest-atk body first
    CHECK(graveyard_has(duel, 0, 9120));  // second-lowest body
}

TEST(ai_never_plays_exodia_pieces_so_it_can_win_by_holding_them) {
    for (int level : {1, 5}) {
        // Hand: four pieces + the 100-atk filler; the pieces would be the
        // strongest/first bodies otherwise (level 1 takes the first playable).
        Duel duel = make_duel(
            deck_with(uniform_deck(9001, 35, 0, 0),
                      {vanilla(16, 900, 900), vanilla(17, 900, 900),
                       vanilla(18, 900, 900), vanilla(19, 900, 900),
                       vanilla(9140, 100, 100)}),
            uniform_deck(9002, 40, 500, 500));
        DuelAI ai(0, AIConfig{level, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK(field_has(duel, 0, 9140));  // the only legal body
        for (std::uint16_t piece = 16; piece <= 19; ++piece) {
            CHECK(!field_has(duel, 0, piece));
        }
        CHECK_EQ(duel.player(0).hand.size(), 4u);  // pieces never left the hand
    }
}

TEST(ai_with_an_exodia_deck_keeps_the_pieces_and_wins_when_the_set_is_complete) {
    // P1 (the AI) opens with three pieces + two bodies, then draws the other
    // two on its next turns. It must play the bodies, never the pieces, and
    // the duel ends the moment the fifth piece is drawn.
    Duel duel = make_duel(
        uniform_deck(9001, 40, 100, 100),
        deck_with(uniform_deck(9002, 33, 500, 500),
                  {vanilla(16, 200, 300), vanilla(17, 200, 300),
                   vanilla(18, 200, 300), vanilla(9150, 500, 500),
                   vanilla(9151, 500, 500), vanilla(19, 200, 300),
                   vanilla(20, 1000, 1000)}));
    DuelAI ai(1, AIConfig{5, 42});
    int rounds = 0;
    while (!duel.over() && rounds < 6) {
        CHECK_EQ(duel.end_turn(), ActionError::None);  // the player passes
        if (duel.over()) break;
        ai.run_turn(duel);
        ++rounds;
    }
    CHECK_EQ(ai.errors(), 0);
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 1);
    CHECK(duel.exodia_victory());
    for (std::uint16_t piece = 16; piece <= 20; ++piece) {
        CHECK(!field_has(duel, 1, piece));  // never played
    }
}

TEST(ai_vs_ai_duels_with_a_shuffled_exodia_deck_stay_legal_and_sometimes_end_by_exodia) {
    int exodia_wins = 0;
    for (std::uint32_t seed = 1; seed <= 80; ++seed) {
        // P1 shuffles five Exodia pieces into 35 bodies; P0 is a plain deck.
        std::vector<CardInstance> d2 = {vanilla(16, 200, 300), vanilla(17, 200, 300),
                                        vanilla(18, 200, 300), vanilla(19, 200, 300),
                                        vanilla(20, 1000, 1000)};
        d2.insert(d2.end(), 35, vanilla(9160, 600, 600));
        DuelConfig config;  // shuffle_decks = true: realistic seeded games
        Duel duel(uniform_deck(9001, 40, 300, 300), std::move(d2), config, seed, &test_table());
        duel.start();
        DuelAI ai0(0, AIConfig{3, seed});
        DuelAI ai1(1, AIConfig{3, seed + 1000});
        int steps = 0;
        while (!duel.over() && steps < 400) {
            if (duel.current_player() == 0) ai0.run_turn(duel);
            else ai1.run_turn(duel);
            ++steps;
        }
        CHECK_EQ(ai0.errors(), 0);
        CHECK_EQ(ai1.errors(), 0);
        CHECK(duel.over());
        if (duel.exodia_victory()) {
            ++exodia_wins;
            CHECK_EQ(duel.winner(), 1);  // only P1 holds the pieces
        }
    }
    CHECK(exodia_wins > 0);
}

TEST(ai_level2_never_tribute_summons) {
    // Same hand: level <= 3 skips tribute monsters entirely; the boss
    // stays in hand with zero errors.
    Duel duel = make_duel(
        deck_with(uniform_deck(9001, 35, 0, 0),
                  {vanilla(9110, 1000, 1000), vanilla(9120, 800, 800),
                   vanilla(9130, 2500, 2000, 7), spell(kFusionSage),
                   spell(kFusionSage)}),
        deck_with(uniform_deck(9002, 35, 500, 500),
                  {spell(kFusionSage), spell(kFusionSage),
                   spell(kFusionSage), spell(kFusionSage),
                   spell(kFusionSage)}));
    DuelAI ai(0, AIConfig{2, 42});
    DuelAI opp(1, AIConfig{1, 43});
    int steps = 0;
    while (!duel.over() && steps < 6) {
        if (duel.current_player() == 0) ai.run_turn(duel);
        else opp.run_turn(duel);
        ++steps;
    }
    CHECK_EQ(ai.errors(), 0);
    CHECK(!field_has(duel, 0, 9130));                       // never summoned
    CHECK(hand_index(duel, 0, 9130) != static_cast<std::size_t>(-1));
    CHECK_EQ(duel.player(0).graveyard.size(), 0u);
}

// ------------------------------------------------- window policy: trap hole

// Plays the fixed setup: T1 P0 passes; T2 P1 sets Trap Hole and summons a
// 1000-atk body; T3/T4 pass (clears Trap Hole's set-this-turn flag); T5 P0
// summons `summon` face-up attack, opening P1's OnSummon window.
Duel duel_with_open_summon_window(CardInstance summon) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1400, 1000), {std::move(summon)}),
        deck_with(uniform_deck(2, 37, 1000, 1000),
                  {trap(kTrapHole), vanilla(9100, 1000, 1000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9100), Position::Attack,
                                {}),
             ActionError::None);
    CHECK(!duel.trigger_window_open());  // own summon, no own window
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: flag clears
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, summon.id),
                                Position::Attack, {}),
             ActionError::None);  // T5 P0 summon opens P1's window
    CHECK(duel.trigger_window_open());
    return duel;
}

TEST(ai_respond_window_level5_activates_trap_hole_vs_strong_summon) {
    // (d) summoned atk 2000 >= 1500 and P1 controls a monster -> activate.
    Duel duel = duel_with_open_summon_window(vanilla(9200, 2000, 1000));
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());            // window closed
    CHECK(!field_has(duel, 0, 9200));              // Trap Hole destroyed it
    CHECK(graveyard_has(duel, 1, kTrapHole));      // trap spent
    CHECK_EQ(monster_count(duel, 0), 0);
}

TEST(ai_respond_window_level5_activates_trap_hole_at_engine_pre_threshold) {
    // Decoded ground truth: Trap Hole's PRE is ATK >= 1000 and the AI
    // always responds once it passes (FUN_0057fb00). ATK exactly 1000 now
    // activates (previously the invented 1500 threshold let it survive).
    Duel duel = duel_with_open_summon_window(vanilla(9210, 1000, 1000));
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(!field_has(duel, 0, 9210));  // Trap Hole destroyed it
    CHECK(graveyard_has(duel, 1, kTrapHole));  // trap spent
}

TEST(ai_respond_window_level1_always_resolves) {
    // (d) the dumb AI resolves even the 2000-atk summon.
    Duel duel = duel_with_open_summon_window(vanilla(9200, 2000, 1000));
    DuelAI ai(1, AIConfig{1, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(field_has(duel, 0, 9200));  // survived the dumb window
    CHECK(!graveyard_has(duel, 1, kTrapHole));
}

// ------------------------------------------------ window policy: mirror force

// T1 P0 passes; T2 P1 sets Mirror Force; T3/T4 pass; T5 P0 summons `summon`
// and attacks directly, opening P1's OnAttackDeclared window.
Duel duel_with_open_attack_window(CardInstance summon, std::uint16_t window_trap = kMirrorForce) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1400, 1000), {std::move(summon)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(window_trap)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, window_trap)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: flag clears
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, summon.id),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);  // window before damage
    CHECK(duel.trigger_window_open());
    return duel;
}

TEST(ai_respond_window_mirror_force_vs_strong_attacker) {
    Duel duel = duel_with_open_attack_window(vanilla(9300, 2400, 2000));
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(!field_has(duel, 0, 9300));              // attacker destroyed
    CHECK(graveyard_has(duel, 1, kMirrorForce));   // trap spent
    CHECK_EQ(duel.player(0).life_points, 8000);    // attack fizzled
    CHECK_EQ(duel.player(1).life_points, 8000);
}

TEST(ai_respond_window_mirror_force_fires_by_sum_comparison_vs_weak_attacker) {
    // D13 case 0x420: the old 1000-ATK heuristic is gone. The attacker side's
    // ATK sum (800) is < 8000 but >= the defender side's (0), so the decoded
    // inner OR still fires — even though the attacker's ATK is only 800.
    Duel duel = duel_with_open_attack_window(vanilla(9310, 800, 600));
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(!field_has(duel, 0, 9310));                 // attacker destroyed
    CHECK(graveyard_has(duel, 1, kMirrorForce));
    CHECK_EQ(duel.player(1).life_points, 8000);       // no battle damage
}

// D13: 0x57f090 case 0x15c. On a direct attack the attacker is by definition
// the rival's strongest, so the decoded equality gate must fire.
TEST(ai_respond_window_spellbinding_circle_vs_strongest_attacker) {
    Duel duel = duel_with_open_attack_window(vanilla(9300, 2400, 2000), 348);
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    // Spellbinding Circle stays FACE-UP and locks the attacker (it does not
    // go to the Graveyard like the one-shot traps).
    const auto &locked = duel.monster_slot(0, 0);
    CHECK(locked.has_value());
    CHECK(locked->circle_locked);
}

// D13: 0x57f090 case 0x3ed. Two own monsters and a rival body are required by
// the engine; the AI gate compares the rival's face-up ATK against our best
// ATK/DEF (not just ATK, which is what max_field_atk would give).
static Duel two_pronged_attack_window(int attacker_atk, int own_atk) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {vanilla(9800, attacker_atk, 1000)}),
        deck_with(uniform_deck(2, 39, 1000, 1000),
                  {vanilla(9801, own_atk, own_atk), vanilla(9802, own_atk, own_atk), trap(1005)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);                      // T1 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9801), Position::Attack, {}),
             ActionError::None);                                        // T2 P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, 1005)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);                      // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9802), Position::Attack, {}),
             ActionError::None);                                        // T4 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9800), Position::Attack, {}),
             ActionError::None);                                        // T5 P0
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // ataca un monstruo, no directo
    CHECK(duel.trigger_window_open());
    return duel;
}

TEST(ai_two_pronged_fires_when_a_face_up_rival_beats_our_best_atk_or_def) {
    Duel duel = two_pronged_attack_window(2400, 1200);
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(graveyard_has(duel, 1, 1005));
    CHECK(!field_has(duel, 1, 9801));
    CHECK(!field_has(duel, 1, 9802));
}

TEST(ai_two_pronged_declines_when_no_rival_monster_beats_our_best_stat) {
    Duel duel = two_pronged_attack_window(900, 1200);
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(!graveyard_has(duel, 1, 1005));   // trampa no gastada
    CHECK(field_has(duel, 1, 9801));
}

// ------------------------------------------------------- battle policy (e)

TEST(ai_battle_level9_declines_unfavorable_attack_level3_makes) {
    // (e) our 1000 vs their 2000 attack-position monster.
    auto setup = [](Duel &duel, std::uint16_t mine_id, std::uint16_t theirs_id) {
        // T1 P0 summons mine; T2 P1 summons theirs; T3 P0 is the AI turn.
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, mine_id),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, theirs_id),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.current_player(), 0);
        CHECK(duel.phase() == Phase::Main1);
    };
    {  // Level 9: only favorable/direct attacks -> skips the crash.
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 37, 0, 0),
                      {vanilla(9400, 1000, 1000), spell(kFusionSage),
                       spell(kFusionSage), spell(kFusionSage),
                       spell(kFusionSage)}),
            deck_with(uniform_deck(2, 37, 1400, 1000),
                      {vanilla(9500, 2000, 1500)}));
        setup(duel, 9400, 9500);
        DuelAI ai(0, AIConfig{9, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(field_has(duel, 0, 9400));  // alive: declined the attack
        CHECK(field_has(duel, 1, 9500));
        CHECK_EQ(duel.player(0).life_points, 8000);
        CHECK_EQ(duel.player(1).life_points, 8000);
    }
    {  // Level 3: aggressive - attacks with everything and loses the body.
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 37, 0, 0),
                      {vanilla(9400, 1000, 1000), spell(kFusionSage),
                       spell(kFusionSage), spell(kFusionSage),
                       spell(kFusionSage)}),
            deck_with(uniform_deck(2, 37, 1400, 1000),
                      {vanilla(9500, 2000, 1500)}));
        setup(duel, 9400, 9500);
        DuelAI ai(0, AIConfig{3, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(!field_has(duel, 0, 9400));  // crashed into 2000
        CHECK_EQ(duel.player(0).life_points, 8000 - 1000);
    }
}

TEST(ai_battle_level4_to6_attacks_with_domination_margin) {
    // Level 5, monsters vs ONE stronger defender (2000): no attack is
    // favorable. With a held domination margin (our count >= theirs + 2)
    // the AI crashes with its attacker; with only +1 it declines all.
    auto craft_board = [](bool third_monster_in_hand) {
        // P0 hand: 9600/9601(/9602 if present) + inert Fusion Sages;
        // T1/T3 summon the bodies; T5 is the AI turn vs P1's lone 2000.
        std::vector<CardInstance> sages(39, spell(kFusionSage));
        std::vector<CardInstance> d1 = deck_with(
            std::move(sages), {vanilla(9600, 1400, 1000),
                               vanilla(9601, 1200, 1000)});
        if (third_monster_in_hand) {
            d1.insert(d1.begin(), vanilla(9602, 1100, 1000));
        }
        Duel duel = make_duel(std::move(d1),
                              deck_with(uniform_deck(2, 38, 1400, 1000),
                                        {vanilla(9500, 2000, 1500)}));
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9600),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9500),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9601),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // P1 passes
        CHECK_EQ(duel.current_player(), 0);
        return duel;
    };
    {  // 3 vs 1: margin held -> the 1400 crashes into 2000 (600 damage);
       // after that loss the count (2 vs 1) no longer clears the margin
       // and the remaining monsters decline.
        Duel duel = craft_board(true);
        DuelAI ai(0, AIConfig{5, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(!field_has(duel, 0, 9600));  // the sacrificed attacker
        CHECK(field_has(duel, 0, 9601));
        CHECK(field_has(duel, 0, 9602));
        CHECK_EQ(monster_count(duel, 0), 2);
        CHECK_EQ(monster_count(duel, 1), 1);
        CHECK_EQ(duel.player(0).life_points, 8000 - 600);
        CHECK_EQ(duel.player(1).life_points, 8000);
    }
    {  // 2 vs 1: no margin -> declines every attack; nothing dies.
        Duel duel = craft_board(false);
        DuelAI ai(0, AIConfig{5, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(monster_count(duel, 0), 2);
        CHECK_EQ(duel.player(0).life_points, 8000);
        CHECK_EQ(duel.player(1).life_points, 8000);
    }
}

// ----------------------------------------------------------- full duels (S5)

std::vector<CardInstance> full_ai_deck(std::uint16_t base_id) {
    std::vector<CardInstance> d;
    for (int i = 0; i < 10; ++i) d.push_back(vanilla(base_id + 0, 1400, 1000));
    for (int i = 0; i < 5; ++i) d.push_back(vanilla(base_id + 1, 2000, 1500));
    for (int i = 0; i < 3; ++i) d.push_back(vanilla(base_id + 2, 2500, 2000, 7));
    for (int i = 0; i < 2; ++i) d.push_back(vanilla(base_id + 3, 800, 1000));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kMirrorForce));
    d.push_back(trap(kMirrorForce));
    d.push_back(spell(kPotOfGreed));
    d.push_back(spell(kPotOfGreed));
    d.push_back(spell(kRaigeki));
    d.push_back(spell(kDarkHole));
    d.push_back(spell(kMonsterReborn));
    for (int i = 0; i < 11; ++i) d.push_back(vanilla(base_id + 4, 1000, 1000));
    return d;  // exactly 40 cards (jt decks reach 40..45; 40 is legal)
}

// The S5 criterion: two AIs drive a seeded duel to a legal conclusion.
// Step cap: 5000 (decks deplete every turn, so a legal duel MUST finish
// long before the cap).
void run_full_duel(int level0, int level1, std::uint32_t seed) {
    DuelConfig config;  // shuffle_decks = true: realistic seeded games
    Duel duel(full_ai_deck(9000), full_ai_deck(9500), config, seed,
              &test_table());
    duel.start();
    DuelAI ai0(0, AIConfig{level0, 42});
    DuelAI ai1(1, AIConfig{level1, 43});
    int steps = 0;
    constexpr int kStepCap = 5000;
    int lp0 = duel.player(0).life_points;
    int lp1 = duel.player(1).life_points;
    while (!duel.over() && steps < kStepCap) {
        if (duel.trigger_window_open()) {
            std::optional<Duel::TriggerWindowInfo> info = duel.trigger_window();
            CHECK(info.has_value());
            if (info.has_value()) {
                CHECK(info->owner == 0 || info->owner == 1);
                if (info->owner == 0) ai0.respond_window(duel);
                else ai1.respond_window(duel);
            }
        } else if (duel.current_player() == 0) {
            ai0.run_turn(duel);
        } else {
            ai1.run_turn(duel);
        }
        // Per-step legality invariants (S4 detects illegalities).
        CHECK(monster_count(duel, 0) <= 5);
        CHECK(monster_count(duel, 1) <= 5);
        CHECK(duel.player(0).spell_trap_zones.size() == 5);
        CHECK(duel.player(1).spell_trap_zones.size() == 5);
        CHECK(duel.player(0).life_points <= lp0);  // LP never increases
        CHECK(duel.player(1).life_points <= lp1);
        lp0 = duel.player(0).life_points;
        lp1 = duel.player(1).life_points;
        const Phase p = duel.phase();
        CHECK(p == Phase::Main1 || p == Phase::Battle || p == Phase::Main2);
        ++steps;
    }
    CHECK(duel.over());                    // reached a result under the cap
    CHECK(steps < kStepCap);
    CHECK(duel.winner() == 0 || duel.winner() == 1);
    CHECK_EQ(ai0.errors(), 0);             // zero rejected operations
    CHECK_EQ(ai1.errors(), 0);
}

TEST(ai_full_duel_level5_vs_level5_terminates_legally) {
    run_full_duel(5, 5, 777);
}

TEST(ai_full_duel_level1_vs_level9_terminates_legally) {
    run_full_duel(1, 9, 778);
}

TEST(ai_config_level_is_clamped_to_poC_range) {
    DuelAI high(0, AIConfig{99, 1});
    DuelAI low(1, AIConfig{-3, 1});
    CHECK_EQ(high.level(), 9);   // observed PoC opponent range is 1..9
    CHECK_EQ(low.level(), 1);
}

// --------------------------------------- T4b-2: attack lock + new spells

TEST(ai_skips_battle_while_attack_locked_and_never_generates_the_rejection) {
    // P1 casts Swords (real id 347) on turn 2, locking P0 for three of
    // P0's turns. The AI must pre-check attack_locked_turns(my_seat),
    // skip the Battle phase entirely and never produce AttackLocked.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1400, 1000), {vanilla(9400, 1400, 1000)}),
        deck_with(uniform_deck(2, 37, 1000, 1000),
                  {spell(kSwordsOfRevealingLight)}));
    // T1 P0 (manual setup): a monster worth attacking with.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9400), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // T2 P1: Swords locks P0.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1,
                                                 kSwordsOfRevealingLight)),
             ActionError::None);
    CHECK_EQ(duel.attack_locked_turns(0), 3);
    CHECK_EQ(duel.end_turn(), ActionError::None);

    DuelAI ai(0, AIConfig{5, 42});
    // T3 P0: locked turn 1 of 3 -> Main1 only, no battle, no damage.
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK_EQ(duel.current_player(), 1);            // turn ended normally
    CHECK_EQ(duel.player(1).life_points, 8000);    // no attack happened
    CHECK(!duel.monster_slot(0, 0)->attacked_this_turn);
    CHECK_EQ(duel.attack_locked_turns(0), 3);      // first locked turn keeps 3
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1 passes

    // T5 P0: locked turn 2 of 3.
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK_EQ(duel.attack_locked_turns(0), 2);      // decremented in P0's begin
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T6 P1 passes

    // T7 P0: locked turn 3 of 3.
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK_EQ(duel.attack_locked_turns(0), 1);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T8 P1 passes

    // T9 P0: expired after exactly three of ITS turns -> the AI attacks.
    CHECK_EQ(duel.attack_locked_turns(0), 0);
    CHECK_EQ(duel.current_player(), 0);
    CHECK(duel.phase() == Phase::Main1);
    CHECK_EQ(monster_count(duel, 0), 4);  // summoned during T3/T5/T7
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    // All FIVE face-up attackers take the direct attack (direct attacks
    // are always taken, any level): one more summon on T9, then 5 x 1400.
    CHECK_EQ(monster_count(duel, 0), 5);
    CHECK_EQ(duel.player(1).life_points, 8000 - 5 * 1400);
    CHECK_EQ(duel.current_player(), 1);  // turn ended normally
    CHECK(duel.monster_slot(0, 0)->attacked_this_turn);  // the attack ran
}

TEST(ai_activates_swords_only_at_level4_against_a_threatening_field) {
    // (a) level 4, opponent controls a monster, we control none -> activate.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 0, 0),
                      {spell(kSwordsOfRevealingLight)}),
            deck_with(uniform_deck(2, 38, 1000, 1000),
                      {vanilla(9500, 1400, 1000)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9500),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
        DuelAI ai(0, AIConfig{4, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(graveyard_has(duel, 0, kSwordsOfRevealingLight));  // used
        CHECK_EQ(duel.attack_locked_turns(1), 3);  // opponent locked
    }
    // (b) level 3: the Swords gate is level >= 4 -> kept in hand.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 0, 0),
                      {spell(kSwordsOfRevealingLight)}),
            deck_with(uniform_deck(2, 38, 1000, 1000),
                      {vanilla(9500, 1400, 1000)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9500),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{3, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, kSwordsOfRevealingLight) !=
              static_cast<std::size_t>(-1));  // still in hand
        CHECK_EQ(duel.attack_locked_turns(1), 0);
    }
}

TEST(ai_never_activates_swords_without_an_outgunned_board) {
    // (a) we control the STRONGER monster -> no lock needed, keep it.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 37, 1400, 1000),
                      {spell(kSwordsOfRevealingLight),
                       vanilla(9600, 2000, 1500)}),
            deck_with(uniform_deck(2, 38, 1000, 1000),
                      {vanilla(9500, 1400, 1000)}));
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9600),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9500),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{9, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, kSwordsOfRevealingLight) !=
              static_cast<std::size_t>(-1));  // 2000 > 1400: kept
        CHECK_EQ(duel.attack_locked_turns(1), 0);
    }
    // (b) the opponent controls NO monster -> nothing to lock, keep it.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000),
                      {spell(kSwordsOfRevealingLight)}),
            uniform_deck(2, 40, 1000, 1000));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{9, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, kSwordsOfRevealingLight) !=
              static_cast<std::size_t>(-1));
        CHECK_EQ(duel.attack_locked_turns(1), 0);
    }
}

TEST(ai_never_activates_random_or_hand_knowledge_spells) {
    // Confiscation, Delinquent Duo, Card Destruction and Nobleman of
    // Crossout are NEVER activated at any level: they rely on hand
    // knowledge / random discards (documented policy). Nobleman even sees
    // a legal face-down target on the board here.
    std::vector<CardInstance> d1 = {spell(kConfiscation), spell(kDelinquentDuo),
                                    spell(kCardDestruction),
                                    spell(kNoblemanOfCrossout),
                                    vanilla(9400, 1400, 1000)};
    d1.insert(d1.end(), 35, vanilla(1, 1400, 1000));
    Duel duel = make_duel(
        std::move(d1),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {vanilla(9500, 1000, 1000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9500), {}),
             ActionError::None);  // face-down: a legal Nobleman target
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    DuelAI ai(0, AIConfig{9, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    // All four spells are still in hand; none was activated.
    CHECK(hand_index(duel, 0, kConfiscation) != static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, kDelinquentDuo) != static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, kCardDestruction) != static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, kNoblemanOfCrossout) !=
          static_cast<std::size_t>(-1));
    CHECK_EQ(duel.player(0).graveyard.size(), 0u);
    CHECK_EQ(duel.attack_locked_turns(1), 0);
}

TEST(ai_respond_window_always_takes_the_self_trigger_search_at_any_level) {
    // Sangan (real id 47) destroyed by battle: the AI owns the
    // OnDestroyedSelf window and ALWAYS takes the free search - level 1,
    // the "dumb" tier, included.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1400, 1000),
                  {vanilla(kSangan, 1000, 600)}),
        deck_with(uniform_deck(2, 37, 1500, 1500), {vanilla(9500, 2000, 1500)}));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSangan),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9500), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // Sangan destroyed
    CHECK(duel.trigger_window_open());
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK(info->timing == EffectTiming::OnDestroyedSelf);
        CHECK_EQ(info->owner, 0);
    }
    DuelAI ai(0, AIConfig{1, 42});
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());  // answered in one call
    CHECK_EQ(duel.player(0).hand.size(), hand_before + 1);  // the search
    CHECK(graveyard_has(duel, 0, kSangan));  // Sangan stays in the GY
}

// ------------------------------------------------ T4b-3: AI flip policy

TEST(ai_flip_summons_from_level3_only_and_never_the_turn_it_was_set) {
    auto craft = [] {
        return make_duel(
            deck_with(uniform_deck(1, 37, 1400, 1000),
                      {vanilla(kManEaterBug, 450, 600)}),
            uniform_deck(2, 40, 1000, 1000));
    };
    // (a) level 3: set on a PREVIOUS turn -> flip-summoned at the start
    // of Main1 (the monster ends the turn face-up in attack position).
    {
        Duel duel = craft();
        CHECK_EQ(duel.set_monster(0, {}), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{3, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(duel.monster_slot(0, 0).has_value());
        CHECK(!duel.monster_slot(0, 0)->face_down);
        CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
        CHECK_EQ(duel.monster_slot(0, 0)->id, kManEaterBug);
    }
    // (b) level 1 (the <= 2 tier): NEVER flips - observable difficulty
    // gap vs level 3: the monster stays set for the whole turn.
    {
        Duel duel = craft();
        CHECK_EQ(duel.set_monster(0, {}), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{1, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(duel.monster_slot(0, 0).has_value());
        CHECK(duel.monster_slot(0, 0)->face_down);  // still set
    }
    // (c) level 3 but the monster was set THIS turn: the AI pre-checks
    // set_this_turn (the engine would reject with CannotChangeYet, and
    // errors() must stay 0 - no rejection is ever generated).
    {
        Duel duel = craft();
        CHECK_EQ(duel.set_monster(0, {}), ActionError::None);
        DuelAI ai(0, AIConfig{3, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(duel.monster_slot(0, 0)->face_down);  // not flipped
    }
}

TEST(ai_never_flip_summons_a_card_without_an_on_flip_self_entry) {
    // Sangan (id 47) HAS a table entry - but with the OnDestroyedSelf
    // timing: only OnFlipSelf entries are worth a flip summon, so a
    // level-3 AI leaves its set Sangan alone.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1400, 1000),
                  {vanilla(kSangan, 1000, 600)}),
        uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.set_monster(0, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    DuelAI ai(0, AIConfig{3, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(duel.monster_slot(0, 0)->face_down);  // no OnFlipSelf entry
}

TEST(ai_level2_with_a_full_field_pre_checks_the_zone_instead_of_zone_full) {
    // Five manual bodies fill every monster zone; the level-2 AI still
    // holds monsters in hand. The level <= 3 candidate branch must
    // pre-check the FREE zone (like the level >= 4 branch already does)
    // instead of asking the engine and collecting a ZoneFull rejection -
    // errors() has to stay 0 under every board the AI can reach.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 30, 1000, 1000),
                  {vanilla(9701, 1400, 1000), vanilla(9702, 1400, 1000),
                   vanilla(9703, 1400, 1000), vanilla(9704, 1400, 1000),
                   vanilla(9705, 1400, 1000), vanilla(9706, 1400, 1000),
                   vanilla(9707, 1400, 1000)}),
        uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.normal_summon(0, Position::Attack, {}), ActionError::None);
    for (int i = 0; i < 4; ++i) {  // one more body per own turn
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(0, Position::Attack, {}), ActionError::None);
    }
    CHECK_EQ(monster_count(duel, 0), 5);  // field completely full

    // One more turn cycle: the summon budget is free again and the field
    // is still full, so the AI's ONLY remaining move would be a summon.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    const std::size_t hand_before = duel.player(0).hand.size();
    DuelAI ai(0, AIConfig{2, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);                // RED: ZoneFull used to leak here
    CHECK_EQ(monster_count(duel, 0), 5);     // still five bodies
    CHECK_EQ(duel.player(0).hand.size(), hand_before);  // nothing summonable
}

// T4b-3: same shape as full_ai_deck, but the eleven weak filler slots are
// REAL flip monsters (450/450/300 ATK -> both AIs set them face-down, the
// engine flips them when they are attacked, and a level >= 3 AI flip-
// summons its own at Main1 start).
// T4b-3: 40-card decks crafted so flips are OBSERVABLE in a full game
// (the flip observation samples END-OF-STEP state: a monster that flips
// AND dies inside the same AI turn is invisible to it):
// - EVERY monster is a real flip card (Man-Eater Bug / Hane-Hane /
//   Magician of Faith: real ids, real OnFlipSelf table entries, synthetic
//   stats like everywhere else in these tests). All are weak (atk <=
//   1000), so both AIs set them face-down, and because they ALL carry an
//   OnFlipSelf entry a level >= 3 AI flip-summons its own at Main1 start
//   (the AI pre-check would skip a body without an entry).
// - the real DEFs (600/500/400) vs 450-atk attackers make most attacks
//   into a set body UNFAVORABLE for levels >= 4, so the set usually
//   reaches the OWNER'S next turn, where it gets flip-summoned - and a
//   flip-summoned monster ends the owner's turn face-up in attack
//   position, which is exactly what the end-of-step sampler sees.
// - no beaters and no board wipes: the games end through battle churn or
//   deck-out; the 4 traps keep trigger windows live.
std::vector<CardInstance> flip_full_deck(std::uint16_t base_id) {
    std::vector<CardInstance> d;
    for (int i = 0; i < 12; ++i) d.push_back(vanilla(kManEaterBug, 450, 600));
    for (int i = 0; i < 12; ++i) d.push_back(vanilla(kHaneHane, 450, 500));
    for (int i = 0; i < 9; ++i) d.push_back(vanilla(kMagicianOfFaith, 300, 400));
    // Three NON-flip bodies per deck (deck-distinct ids): the AI's
    // has_effect pre-check must leave THESE set bodies face-down.
    for (int i = 0; i < 3; ++i) d.push_back(vanilla(base_id + 5, 450, 600));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kMirrorForce));
    d.push_back(trap(kMirrorForce));
    return d;  // exactly 40 cards
}

// The S5 invariants over a deck that actually exercises flip monsters,
// PLUS two T4b-3 pins: the phase NEVER becomes Main2 (the AI never calls
// enter_main2 - it ends its turn right after Battle), and at least one
// face-down -> face-up flip really happened along the way.
void run_full_duel_with_flip_monsters(int level0, int level1,
                                      std::uint32_t seed) {
    DuelConfig config;  // shuffle_decks = true: realistic seeded games
    Duel duel(flip_full_deck(9000), flip_full_deck(9500), config, seed,
              &test_table());
    duel.start();
    DuelAI ai0(0, AIConfig{level0, 42});
    DuelAI ai1(1, AIConfig{level1, 43});
    int steps = 0;
    constexpr int kStepCap = 5000;
    int lp0 = duel.player(0).life_points;
    int lp1 = duel.player(1).life_points;
    bool was_down[2][5] = {};
    std::uint16_t was_id[2][5] = {};
    int observed_flips = 0;
    while (!duel.over() && steps < kStepCap) {
        if (duel.trigger_window_open()) {
            std::optional<Duel::TriggerWindowInfo> info = duel.trigger_window();
            CHECK(info.has_value());
            if (info.has_value()) {
                CHECK(info->owner == 0 || info->owner == 1);
                if (info->owner == 0) ai0.respond_window(duel);
                else ai1.respond_window(duel);
            }
        } else if (duel.current_player() == 0) {
            ai0.run_turn(duel);
        } else {
            ai1.run_turn(duel);
        }
        CHECK(monster_count(duel, 0) <= 5);
        CHECK(monster_count(duel, 1) <= 5);
        CHECK(duel.player(0).life_points <= lp0);  // LP never increases
        CHECK(duel.player(1).life_points <= lp1);
        lp0 = duel.player(0).life_points;
        lp1 = duel.player(1).life_points;
        const Phase p = duel.phase();
        // Main2 is REJECTED here on purpose: only a human can enter it
        // (documented AI policy - the AI ends its turn after Battle).
        // Draw appears ONLY as the deck-out end state: begin_turn's draw
        // attempt that empties the deck leaves the phase on Draw with the
        // duel already over (era-2003 loss timing).
        CHECK(p == Phase::Main1 || p == Phase::Battle ||
              (duel.over() && p == Phase::Draw));
        // Flip observation: a slot that was face-down last step now shows
        // the same id face-up (engine attack flip or AI flip summon).
        for (int side = 0; side < 2; ++side) {
            for (int z = 0; z < 5; ++z) {
                const auto &slot = duel.monster_slot(side, z);
                if (slot.has_value()) {
                    if (!slot->face_down && was_down[side][z] &&
                        was_id[side][z] == slot->id) {
                        ++observed_flips;
                    }
                    was_down[side][z] = slot->face_down;
                    was_id[side][z] = slot->id;
                } else {
                    was_down[side][z] = false;
                    was_id[side][z] = 0;
                }
            }
        }
        ++steps;
    }
    CHECK(duel.over());                    // reached a result under the cap
    CHECK(steps < kStepCap);
    CHECK(duel.winner() == 0 || duel.winner() == 1);
    CHECK_EQ(ai0.errors(), 0);             // zero rejected operations
    CHECK_EQ(ai1.errors(), 0);
    CHECK(observed_flips > 0);             // flips were really exercised
}

TEST(ai_full_duel_with_flip_monsters_stays_legal_and_never_enters_main2) {
    run_full_duel_with_flip_monsters(5, 5, 901);
    run_full_duel_with_flip_monsters(1, 9, 902);
}

TEST(ai_sets_face_down_when_the_best_atk_ties) {
    // T62: with the SAME best ATK on both fields the smart tiers must SET the
    // weak body. The old strict '>' rule summoned it face-up, so the AI never
    // set (and therefore never flip-summoned) in mirror-ish matchups; that is
    // exactly what made the flip simulation above stop observing flips.
    // EVERY card is a weak 450 body: the level-5 tier picks the highest-ATK
    // playable monster, so a 1200 filler in hand would be summoned face-up
    // and the set rule under test would never be consulted.
    std::vector<CardInstance> d0 = deck_with(
        uniform_deck(8000, 30, 450, 600),
        {vanilla(9000, 450, 600), vanilla(9001, 450, 600),
         vanilla(9002, 450, 600), vanilla(9003, 450, 600),
         vanilla(9004, 450, 600)});
    std::vector<CardInstance> d1 = deck_with(
        uniform_deck(8500, 30, 450, 600),
        {vanilla(9500, 450, 600), vanilla(9501, 450, 600),
         vanilla(9502, 450, 600), vanilla(9503, 450, 600),
         vanilla(9504, 450, 600)});
    Duel duel = make_duel(std::move(d0), std::move(d1));

    // Equal face-up bodies: 450 vs 450.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9000), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9500), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);

    DuelAI ai(0, AIConfig{5, 77});
    ai.run_turn(duel);
    CHECK_EQ(ai.errors(), 0);
    int face_down = 0;
    int face_up = 0;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = duel.monster_slot(0, z);
        if (!slot.has_value()) continue;
        if (slot->face_down) ++face_down;
        else ++face_up;
    }
    // The new body was SET (a face-up summon would have left no face-down
    // body once the even battle traded or was declined).
    CHECK_EQ(face_down, 1);
    CHECK(face_up <= 1);
}

// ------------------------------------------------- T4b-4: batch-2 AI policy

constexpr std::uint16_t kHeavyStorm = 1061;
constexpr std::uint16_t kGracefulCharity = 968;
constexpr std::uint16_t kRingOfDestruction = 939;
constexpr std::uint16_t kMysticalSpaceTyphoon = 1079;
constexpr std::uint16_t kForcefulSentry = 1077;
constexpr std::uint16_t kTrapMaster = 223;

// ---------------------------------------------------- Heavy Storm (1061)

TEST(ai_activates_heavy_storm_at_level6_with_three_enemy_spell_traps) {
    // Gate: level >= 6 AND the opponent controls >= 3 spell/traps AND we
    // control NONE (the real card wipes our row too, so the AI only
    // fires it into an empty own back row).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1400, 1000),
                  {spell(kHeavyStorm), vanilla(9400, 1400, 1000)}),
        deck_with(uniform_deck(2, 35, 1000, 1000),
                  {trap(kTrapHole), trap(kTrapHole), trap(kMirrorForce)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: three set st
    DuelAI ai(0, AIConfig{6, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(graveyard_has(duel, 0, kHeavyStorm));  // activated
    for (int z = 0; z < 5; ++z) {
        CHECK(!duel.player(1).spell_trap_zones[z].has_value());  // wiped
    }
    CHECK_EQ(duel.player(1).graveyard.size(), 3u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // just the spell
    CHECK_EQ(hand_index(duel, 0, kHeavyStorm),
             static_cast<std::size_t>(-1));  // left the hand
}

TEST(ai_keeps_heavy_storm_below_level6_or_with_too_few_enemy_spell_traps) {
    // (a) level 5: the >= 6 gate fails -> kept in hand (enemy row is full).
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 38, 1400, 1000), {spell(kHeavyStorm)}),
            deck_with(uniform_deck(2, 35, 1000, 1000),
                      {trap(kTrapHole), trap(kTrapHole), trap(kMirrorForce)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
        DuelAI ai(0, AIConfig{5, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, kHeavyStorm) != static_cast<std::size_t>(-1));
        CHECK_EQ(duel.player(1).graveyard.size(), 0u);  // row intact
        CHECK_EQ(duel.player(0).graveyard.size(), 0u);
    }
    // (b) level 6 but only TWO enemy spell/traps: the >= 3 count fails.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 38, 1400, 1000), {spell(kHeavyStorm)}),
            deck_with(uniform_deck(2, 36, 1000, 1000),
                      {trap(kTrapHole), trap(kMirrorForce)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{6, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, kHeavyStorm) != static_cast<std::size_t>(-1));
        CHECK_EQ(duel.player(1).graveyard.size(), 0u);
    }
    // (c) level 6, three enemy spell/traps - but the AI controls one of
    // its own (it sets the Trap Hole from hand first): never fires into
    // its own back row. The DECK holds only inert spells, so no monster
    // can ever be drawn/summoned (and no Trap Hole window for the
    // opponent ever opens).
    {
        std::vector<CardInstance> d1 = {spell(kHeavyStorm), trap(kTrapHole),
                                        spell(kFusionSage), spell(kFusionSage),
                                        spell(kFusionSage)};
        d1.insert(d1.end(), 34, spell(kFusionSage));
        Duel duel = make_duel(
            std::move(d1),
            deck_with(uniform_deck(2, 35, 1000, 1000),
                      {trap(kTrapHole), trap(kTrapHole), trap(kMirrorForce)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{6, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, kHeavyStorm) != static_cast<std::size_t>(-1));
        CHECK(duel.player(0).spell_trap_zones[0].has_value());  // own trap
        CHECK_EQ(duel.player(0).spell_trap_zones[0]->id, kTrapHole);
        CHECK_EQ(duel.player(1).graveyard.size(), 0u);  // enemy row intact
        CHECK(!duel.trigger_window_open());
    }
}

// ------------------------------------------------ Graceful Charity (968)

TEST(ai_activates_graceful_charity_only_with_three_or_fewer_cards_in_hand) {
    // The gate reads the hand AT THE SCAN (after the turn's draw). AIs
    // never activate discard effects themselves, so the ONLY way the
    // hand shrinks below the opening five is OPPONENT pressure - here
    // the manual P1 strips two cards with Delinquent Duo and
    // Confiscation on T2. Graceful Charity sits on TOP of the deck so
    // the T3 draw brings it into the already-shrunk hand (the RANDOM T2
    // discards can never eat it): hand 5 - 1 summon - 2 discards
    // + 1 draw = 3 <= 3 -> the AI activates it (draw 3, random discard
    // 2) in the same Main Phase.
    {
        std::vector<CardInstance> d1;
        d1.insert(d1.end(), 5, vanilla(1, 1000, 1000));  // opening hand
        d1.push_back(spell(kGracefulCharity));           // the T3 draw
        d1.insert(d1.end(), 34, vanilla(1, 1000, 1000));
        Duel duel = make_duel(
            std::move(d1),
            deck_with(uniform_deck(2, 37, 1200, 1200),
                      {spell(kDelinquentDuo), spell(kConfiscation)}));
        CHECK_EQ(duel.player(0).hand.size(), 5u);
        CHECK_EQ(duel.player(0).deck.size(), 35u);
        DuelAI ai(0, AIConfig{3, 42});
        CHECK(ai.run_turn(duel) > 0);  // T1: summons, no GC in hand yet
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(duel.player(0).hand.size(), 4u);  // 5 - the summoned body
        // T2 P1: strip two filler cards from P0's hand (GC is still in
        // the deck, so the random picks cannot touch it).
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kDelinquentDuo)),
                 ActionError::None);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kConfiscation)),
                 ActionError::None);
        CHECK_EQ(duel.player(0).hand.size(), 2u);  // 4 - 2 discards
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0: draw brings GC
        CHECK_EQ(hand_index(duel, 0, kGracefulCharity) !=
                     static_cast<std::size_t>(-1),
                 true);  // the drawn card really is Graceful
        CHECK(ai.run_turn(duel) > 0);  // hand 3 <= 3 -> activates
        CHECK_EQ(ai.errors(), 0);
        CHECK(graveyard_has(duel, 0, kGracefulCharity));  // activated at 3
        CHECK(hand_index(duel, 0, kGracefulCharity) ==
              static_cast<std::size_t>(-1));  // left the hand
        // 35 - 1 T3 draw - 3 Graceful draws = 31 (T1 skipped its draw).
        CHECK_EQ(duel.player(0).deck.size(), 31u);
    }
    // (b) A full hand at the scan (> 3): the gate fails, Graceful is
    // kept (the deck is exactly 40 so the deal leaves 35 cards).
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1400, 1000),
                      {spell(kGracefulCharity)}),
            uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{3, 42});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, kGracefulCharity) !=
              static_cast<std::size_t>(-1));  // still in hand
        CHECK_EQ(duel.player(0).deck.size(), 35u);  // no draws happened
        CHECK_EQ(duel.player(0).graveyard.size(), 0u);
    }
}

// -------------------------------------------- targeting spells: NEVER (2)

TEST(ai_never_activates_mst_or_forceful_sentry) {
    // Mystical Space Typhoon and The Forceful Sentry are NEVER activated
    // at any level (targeting / hand-knowledge heuristics are out of
    // scope, the same documented policy as Confiscation et al.). MST
    // even sees two legal set targets on the board here. The hand holds
    // no monsters, so the turn is a clean pass with no windows.
    std::vector<CardInstance> d1 = {spell(kMysticalSpaceTyphoon),
                                    spell(kForcefulSentry),
                                    spell(kFusionSage), spell(kFusionSage),
                                    spell(kFusionSage)};
    d1.insert(d1.end(), 35, spell(kFusionSage));
    Duel duel = make_duel(
        std::move(d1),
        deck_with(uniform_deck(2, 37, 1000, 1000),
                  {trap(kTrapHole), trap(kMirrorForce)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    DuelAI ai(0, AIConfig{9, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(hand_index(duel, 0, kMysticalSpaceTyphoon) !=
          static_cast<std::size_t>(-1));  // both still in hand
    CHECK(hand_index(duel, 0, kForcefulSentry) !=
          static_cast<std::size_t>(-1));
    CHECK_EQ(duel.player(0).graveyard.size(), 0u);  // nothing activated
    CHECK_EQ(duel.player(1).graveyard.size(), 0u);
    CHECK(!duel.trigger_window_open());
}

// --------------------------------- Ring of Destruction window policy (939)

TEST(ai_ring_activates_when_its_own_strongest_is_weak) {
    // Policy [T4b-4]: at level >= 3 the AI answers its own
    // OnAttackDeclared window with Ring of Destruction iff it controls a
    // monster AND (its strongest atk <= 1000 - cheap symmetric burn - OR
    // the attacker is stronger than its strongest). Here: a set 900 body
    // (real stat read, face-down included) vs a 2000 attacker -> fires;
    // the 900 is sacrificed, BOTH players burn 900, the attack fizzles.
    // Inert spell filler: the 900 body must be P1's ONLY monster
    // (monster fillers would outrank it at level >= 4).
    std::vector<CardInstance> d2 = {trap(kRingOfDestruction),
                                    vanilla(9350, 900, 800)};
    d2.insert(d2.end(), 37, spell(kFusionSage));
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {vanilla(9400, 2000, 1500)}),
        std::move(d2));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9400), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
    DuelAI ai(1, AIConfig{5, 43});
    CHECK(ai.run_turn(duel) > 0);  // sets Ring, sets the 900 face-down
    CHECK_EQ(ai.errors(), 0);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
    CHECK(ai.run_turn(duel) > 0);  // T4 P1: nothing left to do (ends T4)
    CHECK_EQ(ai.errors(), 0);
    // T5 P0: the set-this-turn flag cleared at T4 begin - attack now.
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // window before damage
    CHECK(duel.trigger_window_open());
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(1, 0).has_value());  // own strongest sacrificed
    CHECK(graveyard_has(duel, 1, kRingOfDestruction));
    CHECK_EQ(duel.player(0).life_points, 8000 - 900);  // symmetric burn
    CHECK_EQ(duel.player(1).life_points, 8000 - 900);
    CHECK(duel.monster_slot(0, 0).has_value());  // attack fizzled (no battle)
    CHECK(duel.monster_slot(0, 0)->attacked_this_turn);
}

TEST(ai_ring_declines_when_its_own_strongest_outguns_the_attacker) {
    // Our 2000 face-up body is worth keeping: the attacker (1400 after
    // the flip summon) is weaker, so the gate fails - the window
    // resolves WITHOUT activation, Ring stays set and the battle runs
    // its normal course (the 1400 crashes into the 2000).
    // Inert spell filler: the 2000 body must be P1's ONLY monster.
    std::vector<CardInstance> d2 = {trap(kRingOfDestruction),
                                    vanilla(9360, 2000, 1500)};
    d2.insert(d2.end(), 37, spell(kFusionSage));
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {vanilla(9410, 1400, 2500)}),
        std::move(d2));
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9410), {}),
             ActionError::None);  // our hidden attacker (2500 def)
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
    DuelAI ai(1, AIConfig{5, 43});
    CHECK(ai.run_turn(duel) > 0);  // sets Ring, summons the 2000 in attack
    CHECK_EQ(ai.errors(), 0);
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(1, 0)->position == Position::Attack);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
    CHECK(ai.run_turn(duel) > 0);  // T4 P1: 2000 vs a 2500-def set body
    CHECK_EQ(ai.errors(), 0);      //  -> declines every attack (pre-flip)
    // T5 P0 (run_turn already ended T4; the set flag cleared at T4
    // begin): flip-summon our hidden attacker and crash it into the 2000.
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip summon
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 1400 into 2000
    CHECK(duel.trigger_window_open());
    CHECK_EQ(ai.respond_window(duel), 1);  // gate fails: resolve, no Ring
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(duel.player(1).spell_trap_zones[0].has_value());  // Ring survives
    CHECK_EQ(duel.player(1).spell_trap_zones[0]->id, kRingOfDestruction);
    CHECK_EQ(duel.player(1).graveyard.size(), 0u);
    CHECK_EQ(duel.player(0).life_points,
             8000 - 600);  // battle loss (2000 - 1400), NOT a Ring burn
    CHECK(!duel.monster_slot(0, 0).has_value());  // the attacker died in battle
    CHECK_EQ(duel.player(1).life_points, 8000);   // 1400 < 2000: no burn
}

TEST(ai_ring_declines_with_an_empty_own_field) {
    // No monster of ours: the op would resolve as a NO-OP and waste the
    // trap, so the AI never activates it - the direct attack lands.
    // Inert spell filler: P1 must control NO monster at all.
    std::vector<CardInstance> d2 = {trap(kRingOfDestruction)};
    d2.insert(d2.end(), 39, spell(kFusionSage));
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {vanilla(9400, 1400, 1000)}),
        std::move(d2));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9400), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI): sets Ring
    DuelAI ai(1, AIConfig{5, 43});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK_EQ(monster_count(duel, 1), 0);  // nothing was summoned
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
    CHECK(ai.run_turn(duel) > 0);  // T4 P1: no attackers either (ends T4)
    CHECK_EQ(ai.errors(), 0);
    // T5 P0 attacks directly (the set flag cleared at T4 begin).
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);  // direct attack
    CHECK(duel.trigger_window_open());
    CHECK_EQ(ai.respond_window(duel), 1);  // empty field: resolve, no Ring
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK(duel.player(1).spell_trap_zones[0].has_value());  // Ring survives
    CHECK_EQ(duel.player(1).life_points, 8000 - 1400);      // direct landed
    CHECK_EQ(duel.player(0).life_points, 8000);             // no burn
}

// ------------------------------------------------ full duels (batch 2)

// 40-card decks that put EVERY batch-2 card into play: six Trap Masters
// (real flip id 223 - the AIs set them and flip-summon them at level >= 3,
// destroying random set spell/traps of the opponent), two Ring of
// Destruction traps (the AI window policy above), and one each of Heavy
// Storm / Graceful Charity / Mystical Space Typhoon / The Forceful Sentry
// (the spells: Heavy Storm and Graceful activate through their gates, MST
// and Sentry ride in hand as documented), plus the classic engine staples.
std::vector<CardInstance> batch2_full_deck(std::uint16_t base_id) {
    std::vector<CardInstance> d;
    for (int i = 0; i < 8; ++i) d.push_back(vanilla(base_id + 0, 1400, 1000));
    for (int i = 0; i < 4; ++i) d.push_back(vanilla(base_id + 1, 2000, 1500));
    for (int i = 0; i < 2; ++i) d.push_back(vanilla(base_id + 2, 2500, 2000, 7));
    for (int i = 0; i < 6; ++i) d.push_back(vanilla(kTrapMaster, 500, 1100));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kMirrorForce));
    d.push_back(trap(kMirrorForce));
    d.push_back(trap(kRingOfDestruction));
    d.push_back(trap(kRingOfDestruction));
    d.push_back(spell(kHeavyStorm));
    d.push_back(spell(kGracefulCharity));
    d.push_back(spell(kMysticalSpaceTyphoon));
    d.push_back(spell(kForcefulSentry));
    d.push_back(spell(kPotOfGreed));
    d.push_back(spell(kRaigeki));
    d.push_back(spell(kDarkHole));
    for (int i = 0; i < 7; ++i) d.push_back(vanilla(base_id + 4, 1000, 1000));
    return d;  // exactly 40 cards
}

// Same S5 invariants as run_full_duel; the phase check allows Draw ONLY
// as the deck-out end state (a held spell or trap in hand accelerates
// deck depletion vs the classic decks).
void run_full_duel_batch2(int level0, int level1, std::uint32_t seed) {
    DuelConfig config;  // shuffle_decks = true: realistic seeded games
    Duel duel(batch2_full_deck(9000), batch2_full_deck(9500), config, seed,
              &test_table());
    duel.start();
    DuelAI ai0(0, AIConfig{level0, 42});
    DuelAI ai1(1, AIConfig{level1, 43});
    int steps = 0;
    constexpr int kStepCap = 5000;
    int lp0 = duel.player(0).life_points;
    int lp1 = duel.player(1).life_points;
    while (!duel.over() && steps < kStepCap) {
        if (duel.trigger_window_open()) {
            std::optional<Duel::TriggerWindowInfo> info = duel.trigger_window();
            CHECK(info.has_value());
            if (info.has_value()) {
                CHECK(info->owner == 0 || info->owner == 1);
                if (info->owner == 0) ai0.respond_window(duel);
                else ai1.respond_window(duel);
            }
        } else if (duel.current_player() == 0) {
            ai0.run_turn(duel);
        } else {
            ai1.run_turn(duel);
        }
        CHECK(monster_count(duel, 0) <= 5);
        CHECK(monster_count(duel, 1) <= 5);
        CHECK(duel.player(0).life_points <= lp0);  // LP never increases
        CHECK(duel.player(1).life_points <= lp1);
        lp0 = duel.player(0).life_points;
        lp1 = duel.player(1).life_points;
        const Phase p = duel.phase();
        CHECK(p == Phase::Main1 || p == Phase::Battle ||
              (duel.over() && p == Phase::Draw));
        ++steps;
    }
    CHECK(duel.over());                    // reached a result under the cap
    CHECK(steps < kStepCap);
    CHECK(duel.winner() == 0 || duel.winner() == 1);
    CHECK_EQ(ai0.errors(), 0);             // zero rejected operations
    CHECK_EQ(ai1.errors(), 0);
}

TEST(ai_full_duel_with_batch2_cards_stays_legal_and_completes) {
    // (6, 4): seat 0 reaches the Heavy Storm gate (level >= 6) and both
    // seats run the Ring window policy (level >= 3).
    run_full_duel_batch2(6, 4, 903);
    run_full_duel_batch2(5, 5, 904);
}

// ------------------------------- Magic Cylinder window policy (1214) [T4b-5]

TEST(ai_magic_cylinder_activates_at_level4_vs_a_threatening_attack) {
    // Policy [T4b-5]: level >= 4 AND the attack is THREATENING - the
    // attacking monster would win its battle against our target (the same
    // pre-flip real-stat evaluation the battle phase uses). Here the AI's
    // 900/800 body is set face-down (800 def < 2000) and the 2000 attacks
    // it: the window resolves with Magic Cylinder - the attack is negated
    // (our body survives) and the ATTACKER burns its own 2000.
    // Inert spell filler: the 900 body must be P1's ONLY monster.
    std::vector<CardInstance> d2 = {trap(kMagicCylinder),
                                    vanilla(9370, 900, 800)};
    d2.insert(d2.end(), 37, spell(kFusionSage));
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {vanilla(9400, 2000, 1500)}),
        std::move(d2));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9400), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
    DuelAI ai(1, AIConfig{5, 43});
    CHECK(ai.run_turn(duel) > 0);  // sets Cylinder, sets the 900 face-down
    CHECK_EQ(ai.errors(), 0);
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(1, 0)->face_down);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
    CHECK(ai.run_turn(duel) > 0);  // T4 P1: nothing left to do (ends T4)
    CHECK_EQ(ai.errors(), 0);
    // T5 P0: run_turn already ended T4; the set flag cleared at T4 begin.
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // window before damage
    CHECK(duel.trigger_window_open());
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 8000 - 2000);  // attacker burned
    CHECK_EQ(duel.player(1).life_points, 8000);         // no battle damage
    CHECK(duel.monster_slot(1, 0).has_value());         // our body survived
    CHECK(duel.monster_slot(0, 0)->attacked_this_turn); // attack spent
    CHECK(graveyard_has(duel, 1, kMagicCylinder));
}

TEST(ai_magic_cylinder_declines_below_level4_or_a_won_battle) {
    // (a) level 3: the >= 4 gate fails - the window resolves WITHOUT
    // activation and the battle runs its normal course (the engine flips
    // the set 900 into ATK and the 2000 wins).
    {
        std::vector<CardInstance> d2 = {trap(kMagicCylinder),
                                        vanilla(9370, 900, 800)};
        d2.insert(d2.end(), 37, spell(kFusionSage));
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 35, 1000, 1000),
                      {vanilla(9400, 2000, 1500)}),
            std::move(d2));
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9400),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
        DuelAI ai(1, AIConfig{3, 43});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
        CHECK(ai.run_turn(duel) > 0);                  // T4 P1 (ends T4)
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(duel.enter_battle(), ActionError::None);  // T5 P0
        CHECK_EQ(duel.attack(0, 0), ActionError::None);
        CHECK(duel.trigger_window_open());
        CHECK_EQ(ai.respond_window(duel), 1);  // gate fails: resolve
        CHECK_EQ(ai.errors(), 0);
        CHECK(!duel.trigger_window_open());
        CHECK(duel.player(1).spell_trap_zones[0].has_value());  // Cylinder
        CHECK_EQ(duel.player(1).spell_trap_zones[0]->id, kMagicCylinder);
        CHECK_EQ(duel.player(0).life_points, 8000);  // battle ran instead
        CHECK_EQ(duel.player(1).life_points, 8000);  // defense: no damage
        CHECK(!duel.monster_slot(1, 0).has_value());  // our body died
        CHECK_EQ(duel.player(1).graveyard.size(), 1u);
        CHECK_EQ(duel.player(1).graveyard[0].id, 9370);
        CHECK(duel.monster_slot(0, 0)->attacked_this_turn);
    }
    // (b) level 5 but the AI's target would WIN the battle (2500 def vs a
    // 2000 attacker, pre-flip evaluation): not threatening - decline and
    // keep the trap set. (The engine then flips the body in DEFENSE: its
    // 2500 DEF holds and the attacker's controller pays the gap.)
    {
        std::vector<CardInstance> d2 = {trap(kMagicCylinder),
                                        vanilla(9380, 1000, 2500)};
        d2.insert(d2.end(), 37, spell(kFusionSage));
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 35, 1000, 1000),
                      {vanilla(9400, 2000, 1500)}),
            std::move(d2));
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9400),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
        DuelAI ai(1, AIConfig{5, 43});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
        CHECK(ai.run_turn(duel) > 0);                  // T4 P1 (ends T4)
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(duel.enter_battle(), ActionError::None);  // T5 P0
        CHECK_EQ(duel.attack(0, 0), ActionError::None);
        CHECK(duel.trigger_window_open());
        CHECK_EQ(ai.respond_window(duel), 1);  // won battle: resolve
        CHECK_EQ(ai.errors(), 0);
        CHECK(!duel.trigger_window_open());
        CHECK(duel.player(1).spell_trap_zones[0].has_value());  // Cylinder
        CHECK_EQ(duel.player(1).spell_trap_zones[0]->id, kMagicCylinder);
        CHECK_EQ(duel.player(0).life_points, 8000 - 500);  // 2500 - 2000
        CHECK_EQ(duel.player(1).life_points, 8000);
        CHECK(duel.monster_slot(1, 0).has_value());  // flipped body survived
    }
}

// --------------------- Harpie's Feather Duster spell gate (671) [T4b-5]

TEST(ai_activates_harpies_feather_duster_at_level6_with_three_enemy_st) {
    // Gate: level >= 6 AND the opponent controls >= 3 spell/traps. Unlike
    // Heavy Storm the real card leaves OUR row alone, so an own set card
    // does NOT veto the gate - and survives the wipe. The AI also sets
    // its own Trap Hole first (set_traps runs before activate_spells).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {trap(kTrapHole), trap(kTrapHole), trap(kMirrorForce)}),
        deck_with(uniform_deck(2, 37, 1400, 1000),
                  {spell(kHarpiesFeatherDuster), trap(kTrapHole)}));
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);  // T1 P0: three set spell/traps
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
    DuelAI ai(1, AIConfig{6, 43});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(graveyard_has(duel, 1, kHarpiesFeatherDuster));  // activated
    CHECK(hand_index(duel, 1, kHarpiesFeatherDuster) ==
          static_cast<std::size_t>(-1));                   // left the hand
    for (int z = 0; z < 5; ++z) {
        CHECK(!duel.player(0).spell_trap_zones[z].has_value());  // wiped
    }
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);
    CHECK(duel.player(1).spell_trap_zones[0].has_value());  // OUR row lived
    CHECK_EQ(duel.player(1).spell_trap_zones[0]->id, kTrapHole);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);  // just the spell
}

TEST(ai_keeps_harpies_feather_duster_below_level6_or_with_few_enemy_st) {
    // (a) level 5: the >= 6 gate fails -> kept in hand (enemy row full).
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 35, 1000, 1000),
                      {trap(kTrapHole), trap(kTrapHole), trap(kMirrorForce)}),
            deck_with(uniform_deck(2, 38, 1400, 1000),
                      {spell(kHarpiesFeatherDuster)}));
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
                 ActionError::None);  // T1 P0: three set spell/traps
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMirrorForce)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
        DuelAI ai(1, AIConfig{5, 43});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 1, kHarpiesFeatherDuster) !=
              static_cast<std::size_t>(-1));  // kept
        CHECK_EQ(duel.player(0).graveyard.size(), 0u);  // row intact
        CHECK_EQ(duel.player(1).graveyard.size(), 0u);
    }
    // (b) level 6 but only TWO enemy spell/traps: the count gate fails.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 37, 1000, 1000),
                      {trap(kTrapHole), trap(kMirrorForce)}),
            deck_with(uniform_deck(2, 38, 1400, 1000),
                      {spell(kHarpiesFeatherDuster)}));
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
                 ActionError::None);  // T1 P0: two set spell/traps
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMirrorForce)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 (AI)
        DuelAI ai(1, AIConfig{6, 43});
        CHECK(ai.run_turn(duel) > 0);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 1, kHarpiesFeatherDuster) !=
              static_cast<std::size_t>(-1));  // kept
        CHECK_EQ(duel.player(0).graveyard.size(), 0u);  // row intact
    }
}

// ------------------------------------------------ full duels (batch 3)

// 40-card decks that put EVERY batch-3 card into play: five Mask of
// Darkness flips (real id 101 - the AIs set them and flip-summon them at
// level >= 3, returning the first graveyard trap when one is there), four
// Magic Cylinder traps (the window policy above), two Harpie's Feather
// Dusters (the spell gate above) plus the classic engine staples.
std::vector<CardInstance> batch3_full_deck(std::uint16_t base_id) {
    std::vector<CardInstance> d;
    for (int i = 0; i < 6; ++i) d.push_back(vanilla(base_id + 0, 1400, 1000));
    for (int i = 0; i < 4; ++i) d.push_back(vanilla(base_id + 1, 2000, 1500));
    for (int i = 0; i < 2; ++i) d.push_back(vanilla(base_id + 2, 2500, 2000, 7));
    for (int i = 0; i < 5; ++i) d.push_back(vanilla(kMaskOfDarkness, 900, 400));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kTrapHole));
    d.push_back(trap(kMirrorForce));
    d.push_back(trap(kMirrorForce));
    for (int i = 0; i < 4; ++i) d.push_back(trap(kMagicCylinder));
    d.push_back(spell(kHarpiesFeatherDuster));
    d.push_back(spell(kHarpiesFeatherDuster));
    d.push_back(spell(kPotOfGreed));
    d.push_back(spell(kRaigeki));
    d.push_back(spell(kDarkHole));
    for (int i = 0; i < 4; ++i) d.push_back(vanilla(base_id + 4, 1000, 1000));
    return d;  // exactly 40 cards
}

// Same S5 invariants as run_full_duel_batch2 (see its harness above).
void run_full_duel_batch3(int level0, int level1, std::uint32_t seed) {
    DuelConfig config;  // shuffle_decks = true: realistic seeded games
    Duel duel(batch3_full_deck(9000), batch3_full_deck(9500), config, seed,
              &test_table());
    duel.start();
    DuelAI ai0(0, AIConfig{level0, 42});
    DuelAI ai1(1, AIConfig{level1, 43});
    int steps = 0;
    constexpr int kStepCap = 5000;
    int lp0 = duel.player(0).life_points;
    int lp1 = duel.player(1).life_points;
    while (!duel.over() && steps < kStepCap) {
        if (duel.trigger_window_open()) {
            std::optional<Duel::TriggerWindowInfo> info = duel.trigger_window();
            CHECK(info.has_value());
            if (info.has_value()) {
                CHECK(info->owner == 0 || info->owner == 1);
                if (info->owner == 0) ai0.respond_window(duel);
                else ai1.respond_window(duel);
            }
        } else if (duel.current_player() == 0) {
            ai0.run_turn(duel);
        } else {
            ai1.run_turn(duel);
        }
        CHECK(monster_count(duel, 0) <= 5);
        CHECK(monster_count(duel, 1) <= 5);
        CHECK(duel.player(0).life_points <= lp0);  // LP never increases
        CHECK(duel.player(1).life_points <= lp1);
        lp0 = duel.player(0).life_points;
        lp1 = duel.player(1).life_points;
        const Phase p = duel.phase();
        CHECK(p == Phase::Main1 || p == Phase::Battle ||
              (duel.over() && p == Phase::Draw));
        ++steps;
    }
    CHECK(duel.over());                    // reached a result under the cap
    CHECK(steps < kStepCap);
    CHECK(duel.winner() == 0 || duel.winner() == 1);
    CHECK_EQ(ai0.errors(), 0);             // zero rejected operations
    CHECK_EQ(ai1.errors(), 0);
}

TEST(ai_full_duel_with_batch3_cards_stays_legal_and_completes) {
    // (6, 4): both seats reach the Magic Cylinder window gate (level >= 4)
    // and seat 0 reaches the Feather Duster gate (level >= 6); the flips
    // run at level >= 3 on both sides.
    run_full_duel_batch3(6, 4, 913);
    run_full_duel_batch3(5, 5, 914);
}

// ------------------------------------------------------ S21.3: AI fusion

TEST(ai_fuses_polymerization_into_the_measured_recipe) {
    // Polymerization + both materials in hand, Metal Dragon in the Fusion
    // Deck: the AI spends the spell and the two bodies for the bigger one.
    Duel duel = make_fusion_duel(
        {spell(kPolymerization), vanilla(kSteelOgre, 1400, 1200),
         vanilla(kLesserDragon, 1200, 1000)},
        {vanilla(kMetalDragon, 2500, 2100)});
    DuelAI ai(0, AIConfig{3, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(field_has(duel, 0, kMetalDragon));      // the fused body entered
    CHECK(graveyard_has(duel, 0, kPolymerization));
    CHECK(graveyard_has(duel, 0, kSteelOgre));
    CHECK(graveyard_has(duel, 0, kLesserDragon));
}

TEST(ai_level_gates_fusion_like_the_other_spells) {
    // Level 2 never activates spells, so it never fuses either: the hand
    // keeps Polymerization, the materials and the Fusion Deck entry.
    Duel duel = make_fusion_duel(
        {spell(kPolymerization), vanilla(kSteelOgre, 1400, 1200),
         vanilla(kLesserDragon, 1200, 1000)},
        {vanilla(kMetalDragon, 2500, 2100)});
    DuelAI ai(0, AIConfig{2, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!field_has(duel, 0, kMetalDragon));
    CHECK(hand_index(duel, 0, kPolymerization) != static_cast<std::size_t>(-1));
    CHECK(!graveyard_has(duel, 0, kSteelOgre));
}

TEST(ai_never_fuses_into_a_body_weaker_than_its_materials) {
    // Metal Dragon at 1300 would be a downgrade against a 1400 material:
    // two hand cards and a Polymerization are not worth a weaker body.
    Duel duel = make_fusion_duel(
        {spell(kPolymerization), vanilla(kSteelOgre, 1400, 1200),
         vanilla(kLesserDragon, 1200, 1000)},
        {vanilla(kMetalDragon, 1300, 2100)});
    DuelAI ai(0, AIConfig{3, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!field_has(duel, 0, kMetalDragon));
    CHECK(hand_index(duel, 0, kPolymerization) != static_cast<std::size_t>(-1));
}

TEST(ai_picks_the_strongest_legal_fusion) {
    // Two legal recipes with disjoint materials: 29 (2500) beats 14 (1800),
    // whichever order the Fusion Deck lists them in.
    Duel duel = make_fusion_duel(
        {spell(kPolymerization), vanilla(kMatA1, 500, 500),
         vanilla(kMatA2, 500, 500), vanilla(kMatB1, 500, 500),
         vanilla(kMatB2, 500, 500)},
        {vanilla(kFusionA, 1800, 1500), vanilla(kFusionB, 2500, 2000)});
    DuelAI ai(0, AIConfig{3, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(field_has(duel, 0, kFusionB));   // 2500 wins
    CHECK(!field_has(duel, 0, kFusionA));
}

TEST(ai_keeps_its_normal_summon_after_fusing) {
    // A fusion is a Special Summon: the same turn still gets one normal
    // summon, so the AI ends the Main Phase with TWO bodies.
    Duel duel = make_fusion_duel(
        {spell(kPolymerization), vanilla(kSteelOgre, 1400, 1200),
         vanilla(kLesserDragon, 1200, 1000), vanilla(9, 900, 900),
         vanilla(8, 800, 800)},
        {vanilla(kMetalDragon, 2500, 2100)});
    DuelAI ai(0, AIConfig{3, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(field_has(duel, 0, kMetalDragon));
    CHECK_EQ(monster_count(duel, 0), 2);
}

TEST(ai_without_polymerization_never_fuses) {
    // The materials and the Fusion Deck entry alone are not enough: the
    // engine's options list needs Polymerization in hand.
    Duel duel = make_fusion_duel(
        {vanilla(kSteelOgre, 1400, 1200), vanilla(kLesserDragon, 1200, 1000)},
        {vanilla(kMetalDragon, 2500, 2100)});
    DuelAI ai(0, AIConfig{3, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!field_has(duel, 0, kMetalDragon));
    CHECK(!graveyard_has(duel, 0, kSteelOgre));
}

TEST(ai_with_an_empty_fusion_deck_never_fuses) {
    // Same hand, but the result is not in the Fusion Deck: S21.2 refuses,
    // and the AI must not even try (fusion_options is empty).
    Duel duel = make_fusion_duel(
        {spell(kPolymerization), vanilla(kSteelOgre, 1400, 1200),
         vanilla(kLesserDragon, 1200, 1000)},
        {});
    DuelAI ai(0, AIConfig{3, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(hand_index(duel, 0, kPolymerization) != static_cast<std::size_t>(-1));
    CHECK(!graveyard_has(duel, 0, kSteelOgre));
}

// -------------------------------------------------------- T4 batch 4/5 AI

constexpr std::uint16_t kTributeToTheDoomed = 1023;
constexpr std::uint16_t kDeSpell = 1009;
constexpr std::uint16_t kGiantTrunade = 1080;
constexpr std::uint16_t kChangeOfHeart = 1027;

TEST(ai_activates_tribute_to_the_doomed_when_outgunned_and_able_to_pay) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000), {spell(kTributeToTheDoomed)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9250, 2400, 2000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: a 2400 monster
    DuelAI ai(0, AIConfig{5, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(graveyard_has(duel, 0, kTributeToTheDoomed));  // activated
    CHECK_EQ(monster_count(duel, 1), 0);                 // the 2400 died
    CHECK_EQ(hand_index(duel, 0, kTributeToTheDoomed),
             static_cast<std::size_t>(-1));
}

TEST(ai_keeps_tribute_to_the_doomed_when_the_opponent_has_no_monster) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000), {spell(kTributeToTheDoomed)}),
        uniform_deck(2, 40, 1000, 1000));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 passes
    DuelAI ai(0, AIConfig{5, 42});
    ai.run_turn(duel);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!graveyard_has(duel, 0, kTributeToTheDoomed));
    CHECK(hand_index(duel, 0, kTributeToTheDoomed) != static_cast<std::size_t>(-1));
}

TEST(ai_uses_cannon_soldier_only_for_the_kill) {
    CardInstance cannon;
    cannon.id = 511;
    cannon.props = CardProps::from_values(Attribute::Dark, 4, 7, SubType::Effect, 1400, 1300);
    // Opponent far from dead: the effect is not used.
    {
        std::vector<CardInstance> d0 = {cannon};
        d0.insert(d0.end(), 39, spell(9990));
        Duel duel = make_duel(std::move(d0), uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(duel.player(1).life_points, 8000);
    }
    // 500 life points left: it offers itself and wins.
    {
        std::vector<CardInstance> d0 = {cannon};
        d0.insert(d0.end(), 39, spell(9990));
        Duel duel = make_duel(std::move(d0), uniform_deck(2, 40, 1000, 1000));
        duel.set_life_points(1, 500);
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK(duel.over());
        CHECK_EQ(duel.winner(), 0);
    }
}

TEST(ai_performs_a_ritual_summon_when_it_can_and_never_normal_summons_the_ritual_monster) {
    CardInstance ritual;
    ritual.id = 700;
    ritual.props = CardProps::from_values(Attribute::Dark, 6, 15, SubType::Ritual, 1950, 1850);
    std::vector<CardInstance> d0 = {spell(675), ritual, vanilla(9900, 1000, 1000, 4),
                                    vanilla(9901, 1000, 1000, 3)};
    d0.insert(d0.end(), 36, spell(9990));  // spell fillers: no stray Tributes in the hand
    Duel duel = make_duel(std::move(d0), uniform_deck(2, 40, 1000, 1000));
    DuelAI ai(0, AIConfig{5, 42});
    ai.run_turn(duel);
    CHECK_EQ(ai.errors(), 0);
    bool ritual_on_field = false;
    for (const auto &slot : duel.player(0).monster_zones) {
        if (slot.has_value() && slot->id == 700) ritual_on_field = true;
    }
    CHECK(ritual_on_field);
}

TEST(ai_equips_its_own_matching_monster_and_never_a_net_loss) {
    // Legendary Sword (+300/+300 for Warriors) on the AI's own Warrior.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 38, 1000, 1000),
                      {spell(300), vanilla(9900, 1500, 1000)}),
            uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK_EQ(hand_index(duel, 0, 300), static_cast<std::size_t>(-1));  // left the hand
        bool equipped = false;
        for (const auto &slot : duel.player(0).monster_zones) {
            if (slot.has_value() && slot->id == 9900 && slot->props.atk() == 1800) equipped = true;
        }
        CHECK(equipped);
    }
    // Sword of Dark Destruction raises ATK 400 and lowers DEF 200: net gain, played.
    // A card with no legal own target stays in hand and the AI does not loop.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000), {spell(302)}),   // Dark Energy: Fiend only
            uniform_deck(2, 40, 1000, 1000));
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK(hand_index(duel, 0, 302) != static_cast<std::size_t>(-1));
    }
}

TEST(ai_activates_de_spell_only_when_the_opponent_has_a_spell_on_the_field) {
    // (a) a set Spell: activated.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kDeSpell)}),
            deck_with(uniform_deck(2, 39, 1000, 1000), {spell(kPotOfGreed)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kPotOfGreed)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK(graveyard_has(duel, 0, kDeSpell));
        CHECK(graveyard_has(duel, 1, kPotOfGreed));
    }
    // (b) only a set Trap: the card stays in hand (and the AI does not loop).
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kDeSpell)}),
            deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kTrapHole)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK(!graveyard_has(duel, 0, kDeSpell));
        CHECK(hand_index(duel, 0, kDeSpell) != static_cast<std::size_t>(-1));
    }
}

TEST(ai_activates_giant_trunade_into_two_enemy_st_with_an_empty_own_row) {
    // (a) two enemy spell/traps and none of ours: activated.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kGiantTrunade)}),
            deck_with(uniform_deck(2, 38, 1000, 1000),
                      {trap(kTrapHole), trap(kMirrorForce)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK(graveyard_has(duel, 0, kGiantTrunade));
        for (int z = 0; z < 5; ++z) {
            CHECK(!duel.player(1).spell_trap_zones[z].has_value());
        }
        CHECK(hand_index(duel, 1, kTrapHole) != static_cast<std::size_t>(-1));
    }
    // (b) a single enemy spell/trap: not worth it, kept.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kGiantTrunade)}),
            deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kTrapHole)}));
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        DuelAI ai(0, AIConfig{5, 42});
        ai.run_turn(duel);
        CHECK_EQ(ai.errors(), 0);
        CHECK(!graveyard_has(duel, 0, kGiantTrunade));
    }
}

TEST(ai_takes_control_of_a_stronger_monster_with_change_of_heart_and_attacks) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kChangeOfHeart)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9250, 2400, 2000)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: one 2400 monster
    DuelAI ai(0, AIConfig{5, 42});
    CHECK(ai.run_turn(duel) > 0);
    CHECK_EQ(ai.errors(), 0);
    CHECK(graveyard_has(duel, 0, kChangeOfHeart));
    // The stolen 2400 hit the empty field directly...
    CHECK(duel.player(1).life_points <= 8000 - 2400);
    // ...and went home at the end of the AI's turn.
    CHECK(field_has(duel, 1, 9250));
}

TEST(ai_keeps_change_of_heart_when_it_is_not_outgunned) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kChangeOfHeart)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9250, 400, 400)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: a weak monster
    DuelAI ai(0, AIConfig{5, 42});
    ai.run_turn(duel);
    CHECK_EQ(ai.errors(), 0);
    // A 400 monster is not worth the card when the AI can summon a 1000.
    CHECK(!graveyard_has(duel, 0, kChangeOfHeart));
}

// Pacing hook: one beat per applied action, the last one being the end of the turn.
TEST(ai_beat_sink_fires_once_per_applied_action_and_ends_with_the_turn_change) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1400, 1000), {vanilla(9100, 800, 600)}),
                          uniform_deck(2, 40, 1000, 1000));
    DuelAI ai(0, AIConfig{2, 42});
    int beats = 0;
    int last_current = -1;
    ai.set_beat_sink([&](const Duel &d) {
        ++beats;
        last_current = d.current_player();
    });
    const int actions = ai.run_turn(duel);
    CHECK_EQ(ai.errors(), 0);
    CHECK(beats >= 2);              // at least the summon/set and the end of the turn
    CHECK_EQ(beats, actions);       // every counted action beats exactly once
    CHECK_EQ(last_current, 1);      // the final beat is the turn handed to the other seat
}

TEST(ai_without_a_beat_sink_plays_the_same_turn) {
    Duel with = make_duel(deck_with(uniform_deck(1, 37, 1400, 1000), {vanilla(9100, 800, 600)}),
                          uniform_deck(2, 40, 1000, 1000));
    Duel without = make_duel(deck_with(uniform_deck(1, 37, 1400, 1000), {vanilla(9100, 800, 600)}),
                             uniform_deck(2, 40, 1000, 1000));
    DuelAI a(0, AIConfig{2, 42});
    DuelAI b(0, AIConfig{2, 42});
    a.set_beat_sink([](const Duel &) {});
    CHECK_EQ(a.run_turn(with), b.run_turn(without));
    CHECK_EQ(field_has(with, 0, 9100), field_has(without, 0, 9100));
}

// ------------------------------------------- S23 (L188): response window
// The AI counters whenever the preconditions hold - the exe calls the same
// handler as its decision with no want-gate in the reachable snippets
// (odd/analysis/duel-effects-re.md, "AI side", 2026-11-17). The discarded
// cost card is an ASSUMPTION (S23.4): RE never traced an AI auto-pick, so
// the engine picks it at random (discard_index -1).

TEST(ai_respond_window_counters_a_spell_with_magic_jammer) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kPotOfGreed)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kMagicJammer)}));
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMagicJammer)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.trigger_window()->owner, 1);
    DuelAI ai(1, AIConfig{5, 42});
    CHECK_EQ(ai.respond_window(duel), 1);
    CHECK_EQ(ai.errors(), 0);
    CHECK(!duel.trigger_window_open());  // answered in one call
    // The Pot was negated: to the graveyard with NO draws (deck untouched).
    CHECK(graveyard_has(duel, 0, kPotOfGreed));
    CHECK_EQ(duel.player(0).deck.size(), 34u);  // 35 - 1 (T3 draw), Pot negated
    // The AI paid Jammer's cost: the counter left its hand and ONE card was
    // discarded. The discard pick is random (S23.4), so it may legally BE
    // the Jammer itself - pin the observable effect: every card left the
    // hand, the counter is in the graveyard, and exactly one discard cost
    // was paid (hand + GY still account for the whole opening hand).
    CHECK(graveyard_has(duel, 1, kMagicJammer));
    CHECK_EQ(duel.player(1).hand.size() + duel.player(1).graveyard.size(), 6u);  // 4 + 2 (Jammer + discard)
    CHECK(duel.player(1).hand.size() == 3u || duel.player(1).hand.size() == 4u);
}

TEST(ai_spell_activation_without_a_counter_never_opens_a_window) {
    // S23.1: the window exists ONLY when the non-activator holds a counter
    // whose precondition passes; otherwise the activation resolves at once.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kPotOfGreed)}),
        uniform_deck(2, 40, 1000, 1000));  // no Magic Jammer in hand
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).hand.size(), 6u);  // Pot drew two right away
    CHECK_EQ(duel.player(0).deck.size(), 33u);
}
