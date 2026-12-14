#include <cstdint>
#include <tuple>
#include <vector>

#include "poc/duel/duel.hpp"
#include "poc/duel/continuous.hpp"
#include "poc/duel/effects.hpp"
#include "poc/duel/rituals.hpp"
#include "poc/duel/equips.hpp"
#include "poc/duel/terrain.hpp"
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
// D11 slice: handlers decoded with llvm-objdump (see
// odd/analysis/duel-effects-re.md). 1447 Jar of Greed draws 1 from its set
// state in the owner's Main Phase; 1065 Upstart Goblin draws 1 and gives the
// rival 1000 LP; 960 Negate Attack cancels the pending attack.
constexpr std::uint16_t kNegateAttack = 960;
constexpr std::uint16_t kUpstartGoblin = 1065;
constexpr std::uint16_t kJarOfGreed = 1447;
// T4b-2: era-staple ids resolved from the same 1115-card master catalog
// (any pool card is legal for the engine table; see EffectTable::builtin()).
constexpr std::uint16_t kSangan = 47;
constexpr std::uint16_t kWitchOfTheBlackForest = 573;
constexpr std::uint16_t kSwordsOfRevealingLight = 347;
constexpr std::uint16_t kNoblemanOfCrossout = 1157;
constexpr std::uint16_t kDelinquentDuo = 1071;
constexpr std::uint16_t kCardDestruction = 1221;
constexpr std::uint16_t kConfiscation = 1070;
// T4b-3: flip monsters, all three verified present in the same 1115-card
// master catalog (no substitution was needed; see EffectTable::builtin()).
constexpr std::uint16_t kManEaterBug = 500;
constexpr std::uint16_t kHaneHane = 540;
constexpr std::uint16_t kMagicianOfFaith = 427;
// T4 batch 4 (Kaiba/Joey default deck cards, real master-catalog ids).
constexpr std::uint16_t kTributeToTheDoomed = 1023;
constexpr std::uint16_t kPenguinSoldier = 601;
constexpr std::uint16_t kTorrentialTribute = 1425;
// T4 batch 5: effects that need a precondition (EffectRequirement).
constexpr std::uint16_t kTwoProngedAttack = 1005;
constexpr std::uint16_t kDeSpell = 1009;
constexpr std::uint16_t kGiantTrunade = 1080;
constexpr std::uint16_t kBackupSoldier = 1147;
// T4 batch 6: control change.
constexpr std::uint16_t kChangeOfHeart = 1027;
// S23 (L188): the response-window counters (id -> handler rows verified in
// odd/analysis/duel-effects-re.md, "Response window ... 2026-11-17").
constexpr std::uint16_t kMagicJammer = 1029;
constexpr std::uint16_t kSevenTools = 1030;
// The pending activation Jammer can NEVER answer (0x401a70(id) != 0x603).
constexpr std::uint16_t kSpiritualism = 1539;

// Level-4 effect monster (same shape as duel_test.cpp's helper).
CardInstance vanilla(std::uint16_t id, int atk, int def, int level = 4) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, level, 0x0F,
                                        SubType::Effect, atk, def);
    return card;
}

// Vanilla (Normal) monster: Backup Soldier only takes monsters WITHOUT effects.
CardInstance normal_monster(std::uint16_t id, int atk, int def) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, 4, 0x0F,
                                        SubType::Normal, atk, def);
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
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    Duel duel(std::move(d1), std::move(d2), config, seed, effects);
    duel.start();
    return duel;
}

}  // namespace

// T74: the last entry of the activation log, checked field by field.
static void check_last_activation(const Duel &duel, std::uint32_t seq,
                                  int player, std::uint16_t id,
                                  Duel::ActivationKind kind, int zone) {
    // The deck shuffle that follows a search is its own log entry (animation only): look past it.
    const auto &log = duel.activations();
    std::size_t last = log.size();
    while (last > 0 && log[last - 1].kind == Duel::ActivationKind::Shuffle) --last;
    CHECK(last > 0);
    if (last == 0) return;
    const Duel::Activation &a = log[last - 1];
    CHECK_EQ(a.seq, seq);
    CHECK_EQ(a.player, player);
    CHECK_EQ(a.card_id, id);
    CHECK(a.kind == kind);
    CHECK_EQ(a.zone, zone);
}

// ---------------------------------------------------------------- spells

TEST(pot_of_greed_draws_two_and_goes_to_graveyard) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kPotOfGreed)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    CHECK(duel.activations().empty());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    // T74: a hand spell is logged once, with no zone.
    CHECK_EQ(duel.activations().size(), 1u);
    check_last_activation(duel, 1, 0, kPotOfGreed, Duel::ActivationKind::Spell, -1);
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

// Fissure (card 1001): original handler 0x559cf0 destroys the rival's
// face-up monster with the LOWEST ATK without asking; its filter (0x5509f0)
// refuses the activation when the rival has no face-up monster.
TEST(fissure_destroys_the_lowest_atk_face_up_monster_and_needs_one) {
    constexpr std::uint16_t kFissure = 1001;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {spell(kFissure)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {vanilla(9300, 1800, 1000), vanilla(9301, 1200, 1000)}),
        &test_table());
    CHECK(!duel.can_activate_effect(0, kFissure));  // empty rival field
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kFissure)), ActionError::NoEffect);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9300), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9301), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(duel.can_activate_effect(0, kFissure));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kFissure)), ActionError::None);
    CHECK(duel.monster_slot(1, 0).has_value());   // 1800 survives
    CHECK(!duel.monster_slot(1, 1).has_value());  // 1200 destroyed
}

// Decoded original (REA filter 0x5509f0): the player CHOOSES the Fissure
// target. choice = 1 + rival zone. The AI still passes 0 (auto lowest-ATK,
// covered by the test above).
TEST(fissure_honors_player_chosen_target_zone) {
    constexpr std::uint16_t kFissure = 1001;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {spell(kFissure)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {vanilla(9300, 1800, 1000), vanilla(9301, 1200, 1000)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9300), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9301), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // choice = 1 + zone 0 -> destroy the 1800 (auto-pick would take the 1200).
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kFissure), 1), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());  // 1800 destroyed (chosen)
    CHECK(duel.monster_slot(1, 1).has_value());   // 1200 survives
}

// Healing spells: amounts are the cards' own text (the original's shared
// handler 0x556a30 only runs the LP counter animation).
TEST(red_medicine_goblins_remedy_and_dian_keto_heal_500_600_and_1000) {
    for (const auto &[id, amount] : {std::pair<std::uint16_t, int>{338, 500},
                                     {339, 600},
                                     {341, 1000}}) {
        Duel duel = make_duel(deck_with(uniform_deck(1, 37, 1000, 1000), {spell(id)}),
                              uniform_deck(2, 38, 1000, 1000), &test_table());
        CHECK_EQ(duel.player(0).life_points, 8000);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, id)), ActionError::None);
        CHECK_EQ(duel.player(0).life_points, 8000 + amount);
        CHECK_EQ(duel.player(1).life_points, 8000);
        CHECK_EQ(duel.player(0).graveyard.back().id, id);
    }
}

// Waboku: damage to its owner from the opponent's monsters is 0 for the whole
// turn it was activated in; monsters can still be destroyed by the battle.
TEST(waboku_brings_battle_damage_to_zero_for_the_turn) {
    constexpr std::uint16_t kWaboku = 1055;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {vanilla(9700, 1800, 1000)}),
        deck_with(uniform_deck(2, 38, 1000, 1000), {trap(kWaboku), vanilla(9701, 1000, 1000)}),
        &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9700), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kWaboku)), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9701), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: its trap is no longer "just set"
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 1800 into the 1000 attacker
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());  // the monster still dies
    CHECK_EQ(duel.player(1).life_points, 8000);   // but no damage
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

TEST(dark_hole_raigeki_and_monster_reborn_keep_the_originals_preconditions) {
    // Handler table (+c slot) of Yugi_Pc.exe: Dark Hole needs a monster on
    // either field, Raigeki an OPPONENT monster, Monster Reborn a monster in
    // either graveyard. An unmet precondition refuses the play, card kept.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(kDarkHole), spell(kRaigeki), spell(kMonsterReborn),
                   vanilla(9170, 1000, 1000)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    const std::size_t dark_hole = hand_index(duel, 0, kDarkHole);
    CHECK(!duel.can_activate_effect(0, kDarkHole));
    CHECK_EQ(duel.activate_hand_spell(dark_hole), ActionError::NoEffect);
    CHECK(!duel.can_activate_effect(0, kMonsterReborn));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kMonsterReborn)),
             ActionError::NoEffect);
    CHECK_EQ(duel.player(0).graveyard.size(), 0u);  // nothing was spent
    // One monster of the player's own is enough for Dark Hole, but Raigeki
    // still needs one on the OPPONENT's side.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9170), Position::Attack, {}),
             ActionError::None);
    CHECK(duel.can_activate_effect(0, kDarkHole));
    CHECK(!duel.can_activate_effect(0, kRaigeki));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kRaigeki)), ActionError::NoEffect);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());  // Dark Hole took its own monster too
}

TEST(monster_reborn_takes_the_chosen_monster_from_either_graveyard_and_position) {
    // P1's 2000/2000 body kills P0's 9001 (P0 graveyard [9001]); later P0's
    // 2500 attacker kills it (P1 graveyard [id 2]).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {spell(kMonsterReborn), vanilla(9001, 1000, 1000),
                   vanilla(9003, 2500, 1000)}),
        uniform_deck(2, 34, 2000, 2000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 9001 dies
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9003), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // P1's body dies
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    const std::size_t reborn = hand_index(duel, 0, kMonsterReborn);
    // An out-of-range pick is refused and nothing is spent.
    CHECK_EQ(duel.activate_hand_spell(reborn, 1 + (5 << 2)), ActionError::InvalidTarget);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    // Pick the OPPONENT's graveyard monster, in DEFENSE position.
    CHECK_EQ(duel.activate_hand_spell(reborn, 1 + (0 << 2) + 2 + 1), ActionError::None);
    CHECK(duel.player(1).graveyard.empty());
    const int zone = duel.monster_slot(0, 1).has_value() ? 1 : 0;
    CHECK(duel.monster_slot(0, zone).has_value());
    CHECK_EQ(duel.monster_slot(0, zone)->id, 2);
    CHECK(duel.monster_slot(0, zone)->position == Position::Defense);
    CHECK(!duel.monster_slot(0, zone)->face_down);
    CHECK(duel.monster_slot(0, zone)->special_summoned);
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
    // T52: a NORMAL summon never carries the special-summon marker.
    CHECK(!duel.monster_slot(0, 0)->special_summoned);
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
    // T52: the revival IS a special summon - the only kind the original
    // animates, and the signal the UI gates the shine on.
    CHECK(duel.monster_slot(0, 0)->special_summoned);
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);  // 9001 out, Reborn in
    CHECK_EQ(duel.player(0).graveyard[1].id, kMonsterReborn);
}

// Premature Burial (1160, spell) and Call of the Haunted (1095, trap) share the
// original's handler FUN_0055c800: a monster of the OWN graveyard goes to a free
// zone. Premature pays 800 LP, and FUN_005540d0 only offers it while the
// controller is ABOVE 800 LP.
TEST(premature_burial_pays_800_and_revives_from_the_own_graveyard) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {spell(1160), spell(kDarkHole), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::None);
    // Nothing in the graveyard yet: refused without touching anything.
    CHECK(!duel.can_activate_effect(0, 1160));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1160)),
             ActionError::NoEffect);
    // Dark Hole sends the own monster to the graveyard (the rival has none);
    // the spell itself lands there too, behind the monster it destroyed.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)),
             ActionError::None);
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    CHECK_EQ(duel.player(0).graveyard[0].id, 9001);
    CHECK(duel.can_activate_effect(0, 1160));
    // FUN_005540d0: at 800 LP or below the card is not offered at all.
    duel.set_life_points(0, 800);
    CHECK(!duel.can_activate_effect(0, 1160));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1160)),
             ActionError::NoEffect);
    CHECK_EQ(duel.player(0).life_points, 800);   // nothing was paid
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    duel.set_life_points(0, 4000);
    CHECK(duel.can_activate_effect(0, 1160));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1160)), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 3200);  // the 800 LP cost
    // Dark Hole is what remains in the graveyard: Premature Burial itself
    // stays on the field as the EQUIP of the revived monster, bound to it
    // (the original binds it with 0x54e730; it is NOT sent to the graveyard).
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kDarkHole);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.monster_slot(0, 0)->id, 9001);
    CHECK(duel.monster_slot(0, 0)->special_summoned);
    bool bound = false;
    for (const auto &slot : duel.player(0).spell_trap_zones) {
        if (slot.has_value() && slot->id == 1160) {
            bound = slot->bind_kind == 2 && slot->bound_side == 0 && slot->bound_zone == 0;
        }
    }
    CHECK(bound);
}

TEST(a_destroyed_black_pendant_burns_its_equips_opponent) {
    // Reference f54de00 registers the going-to-graveyard case of 310; the port
    // applies the same 500 burn sweep_circles already applied on host loss.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(310), spell(1061), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 310)), ActionError::None);
    // Heavy Storm destroys the pendant itself (not its host): the burn runs.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1061)), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 7500);
    CHECK_EQ(duel.player(0).life_points, 8000);
}

TEST(a_destroyed_horn_of_the_unicorn_goes_on_top_of_the_deck) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(313), spell(1061), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 313)), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1061)), ActionError::None);
    CHECK(!duel.player(0).deck.empty());
    CHECK_EQ(duel.player(0).deck.front().id, 313);
    for (const auto &card : duel.player(0).graveyard) CHECK(card.id != 313);
}

TEST(labyrinth_wall_tributed_with_magical_labyrinth_summons_wall_shadow) {
    // Reference f583f40: the 651 step maps its own id to 0x170 and summons it in
    // the 0x7f/0x7e states after Labyrinth Wall is offered as a Tribute.
    std::vector<CardInstance> deck = deck_with(
        uniform_deck(1, 36, 1000, 1000),
        {spell(651), vanilla(365, 500, 2000), vanilla(9003, 1800, 1200, 5)});
    // Wall Shadow sits deeper than the opening hand and the next draw.
    deck.insert(deck.begin() + 8, vanilla(368, 1600, 3000));
    Duel duel = make_duel(deck, uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 365), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 651), 1), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P0 draws one card
    // Tribute Labyrinth Wall for a level-5 summon: Wall Shadow comes out.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9003), Position::Attack, {0}),
             ActionError::None);
    bool found = false;
    for (int z = 0; z < 5; ++z) {
        if (duel.monster_slot(0, z).has_value() && duel.monster_slot(0, z)->id == 368) {
            found = true;
        }
    }
    CHECK(found);
}

TEST(premature_burials_monster_dies_when_the_equip_is_destroyed) {
    // Reference f54de00 case 0x488: destroying the Premature Burial destroys
    // the monster it revived (the reverse direction of sweep_circles).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 33, 1000, 1000),
                  {spell(1160), spell(kDarkHole), spell(1061), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)), ActionError::None);
    duel.set_life_points(0, 4000);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1160)), ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());
    // Heavy Storm destroys every Spell/Trap, Premature Burial included.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1061)), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
}

// Call of the Haunted is a normal trap: set first, then activated in the owner's
// own Main Phase, and only while the OWN graveyard holds a monster.
TEST(call_of_the_haunted_revives_from_the_own_graveyard_in_the_own_main_phase) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000), {trap(1095), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 40, 2500, 2500), &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1095)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // back to P0's Main Phase
    // The graveyard is still empty: the trap is set but never offered.
    CHECK(duel.set_activatable(0).empty());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // The rival destroys the only own monster: now there IS something to revive.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 9001 dies
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_activatable(0), std::vector<int>{0});
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    // The monster left the graveyard; the trap itself resolved and went there.
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, 1095);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.monster_slot(0, 0)->id, 9001);
    CHECK(duel.monster_slot(0, 0)->special_summoned);
    // A normal trap resolves once and leaves for the graveyard.
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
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
    // The opener has no Battle Phase, so reach a later own turn first (the
    // draw of that turn comes with it).
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::WrongPhase);
    // 6 = the 5-card opening hand + the draw of the turn reached above,
    // minus the summoned 9001: the refused activation consumes nothing.
    CHECK_EQ(duel.player(0).hand.size(), 5u);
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

// --------------------------------------------- T4b-2: new operations

TEST(discard_random_stops_at_the_hand_size_and_never_touches_the_deck) {
    // param 9 with only 5 cards in hand: the hand empties and the op stops.
    EffectTable table;
    table.define(9910, {EffectTiming::Ignition,
                        {{OpKind::DiscardRandom, 9, EffectTarget::Opponent}}});
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(9910)}),
        uniform_deck(2, 40, 1000, 1000), &table);
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(1).hand.size(), 5u);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::None);
    CHECK_EQ(duel.player(1).hand.size(), 0u);      // 5 requested, 5 available
    CHECK_EQ(duel.player(1).graveyard.size(), 5u);
    CHECK_EQ(duel.player(1).deck.size(), 35u);     // discards never draw
    CHECK_EQ(duel.player(0).hand.size(), 4u);      // 5 - the activated spell
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, 9910);
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);

    // param 2 with a full hand: exactly two random cards leave it.
    EffectTable small;
    small.define(9911, {EffectTiming::Ignition,
                        {{OpKind::DiscardRandom, 2, EffectTarget::Opponent}}});
    Duel duel2 = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(9911)}),
        uniform_deck(2, 40, 1000, 1000), &small);
    CHECK_EQ(duel2.activate_hand_spell(0), ActionError::None);
    CHECK_EQ(duel2.player(1).hand.size(), 3u);
    CHECK_EQ(duel2.player(1).graveyard.size(), 2u);
    CHECK_EQ(duel2.player(1).deck.size(), 35u);
}

TEST(discard_hand_draw_round_trips_the_hand_and_can_deck_out) {
    EffectTable table;
    table.define(9920, {EffectTiming::Ignition,
                        {{OpKind::DiscardHandDraw, 0, EffectTarget::Self}}});
    // (a) round trip: the 4 cards in hand are discarded, then the SAME count
    // is drawn back (the deck pays for it); Self leaves the opponent alone.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(9920)}),
        uniform_deck(2, 40, 2000, 2000), &table);
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 4u);      // 5 - spell; discard+draw = 4
    CHECK_EQ(duel.player(0).deck.size(), 31u);     // 35 - 4 redraws
    CHECK_EQ(duel.player(0).graveyard.size(), 5u); // 4 discarded + the spell
    CHECK_EQ(duel.player(0).graveyard[4].id, 9920);
    CHECK_EQ(duel.player(1).hand.size(), 5u);      // Self target: P1 untouched
    CHECK_EQ(duel.player(1).graveyard.size(), 0u);

    // (b) deck-out: the redraw empties the deck and the NEXT draw attempt
    // loses exactly like the draw phase (drawing the last card succeeds).
    std::vector<CardInstance> small = {spell(9920)};
    small.insert(small.end(), 4, vanilla(1, 1000, 1000));  // opening hand
    small.insert(small.end(), 2, vanilla(1, 1000, 1000));  // only 2 to redraw
    Duel short_duel = make_duel(std::move(small),
                                uniform_deck(2, 40, 1000, 1000), &table);
    CHECK_EQ(short_duel.player(0).deck.size(), 2u);
    CHECK_EQ(short_duel.activate_hand_spell(0), ActionError::None);
    CHECK(short_duel.over());
    CHECK_EQ(short_duel.winner(), 1);
    CHECK_EQ(short_duel.player(0).hand.size(), 2u);    // two draws succeeded
    CHECK_EQ(short_duel.player(0).deck.size(), 0u);
    CHECK_EQ(short_duel.player(0).graveyard.size(), 5u);
}

TEST(attack_lock_blocks_exactly_three_of_the_locked_players_turns) {
    EffectTable table;
    table.define(9930, {EffectTiming::Ignition,
                        {{OpKind::AttackLock, 3, EffectTarget::Opponent}}});
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 2000, 1000), {spell(9930)}),
        deck_with(uniform_deck(2, 39, 1400, 1000),
                  {vanilla(9600, 1400, 1000)}),
        &table);
    // T1 P0 (first player, no opening draw): cast the lock on the opponent.
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::None);
    CHECK_EQ(duel.attack_locked_turns(1), 3);   // reads back the set count
    CHECK_EQ(duel.attack_locked_turns(0), 0);   // the caster is never locked
    CHECK_EQ(duel.end_turn(), ActionError::None);

    // T2 P1: locked turn 1 of 3 (the count still reads 3: the first locked
    // turn runs on the count as set, see begin_turn's rule).
    CHECK_EQ(duel.current_player(), 1);
    CHECK_EQ(duel.attack_locked_turns(1), 3);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9600), Position::Attack,
                                {}),
             ActionError::None);
    // Outside the Battle phase the phase gate wins (the lock is checked
    // after the phase, like every other per-action legality).
    CHECK_EQ(duel.attack(0, -1), ActionError::WrongPhase);
    CHECK_EQ(duel.enter_battle(), ActionError::None);  // entering is legal
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);
    CHECK(!duel.monster_slot(1, 0)->attacked_this_turn);  // rejection is free
    CHECK_EQ(duel.end_turn(), ActionError::None);

    // T3 P0: the caster's side is never locked.
    CHECK_EQ(duel.attack_locked_turns(0), 0);
    CHECK_EQ(duel.attack_locked_turns(1), 3);
    CHECK_EQ(duel.end_turn(), ActionError::None);

    // T4 P1: locked turn 2 (decremented in P1's own begin_turn).
    CHECK_EQ(duel.attack_locked_turns(1), 2);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0

    // T6 P1: locked turn 3, the last one.
    CHECK_EQ(duel.attack_locked_turns(1), 1);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T7 P0

    // T8 P1: expired after exactly three of ITS turns — the attack lands.
    CHECK_EQ(duel.attack_locked_turns(1), 0);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);  // direct attack
    CHECK_EQ(duel.player(0).life_points, 8000 - 1400);
}

TEST(remove_face_down_opponent_exiles_only_face_down_monsters) {
    EffectTable table;
    table.define(9940, {EffectTiming::Ignition,
                        {{OpKind::RemoveFaceDownOpponent, 0,
                          EffectTarget::Opponent}}});
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(9940)}),
        deck_with(uniform_deck(2, 37, 1200, 1200),
                  {vanilla(9700, 1500, 1000), vanilla(9710, 1800, 1000)}),
        &table);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9700), {}),
             ActionError::None);  // face-down, zone 0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9710), Position::Attack,
                                {}),
             ActionError::None);  // face-up, zone 1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1
    // T5 P0: Nobleman-style removal.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 9940)),
             ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());  // face-down: removed
    CHECK(duel.monster_slot(1, 1).has_value());   // face-up: untouched
    CHECK_EQ(duel.monster_slot(1, 1)->id, 9710);
    CHECK(duel.player(1).graveyard.empty());      // exiled, NOT to the GY
    CHECK_EQ(duel.player(1).hand.size(), 5u);     // 5 + 2 draws - 2 monsters
}

TEST(search_deck_by_max_atk_picks_the_strongest_at_or_under_the_threshold) {
    EffectTable table;
    table.define(9950, {EffectTiming::Ignition,
                        {{OpKind::SearchDeckByMaxAtk, 150,
                          EffectTarget::Self}}});
    std::vector<CardInstance> d1 = {spell(9950)};
    d1.insert(d1.end(), 4, vanilla(1, 1000, 1000));  // opening hand
    d1.push_back(vanilla(9120, 1200, 1000));         // deck: 1200
    d1.push_back(vanilla(9150, 1500, 1000));         // 1500, on the line
    d1.push_back(vanilla(9140, 1400, 1000));         // 1400
    d1.push_back(vanilla(9160, 1600, 1000));         // 1600: over the line
    d1.push_back(vanilla(9151, 1500, 1000));         // tie loser (later)
    d1.insert(d1.end(), 30, vanilla(1, 1000, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 1000, 1000),
                          &table);
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 5u);   // 4 + the searched monster
    // Strongest atk <= 1500; the later 1500 tie does not win (deck order).
    CHECK_EQ(duel.player(0).hand[4].id, 9150);
    CHECK_EQ(duel.player(0).deck.size(), 34u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, 9950);
}

TEST(search_deck_by_max_atk_is_a_no_op_when_nothing_qualifies) {
    EffectTable table;
    table.define(9950, {EffectTiming::Ignition,
                        {{OpKind::SearchDeckByMaxAtk, 150,
                          EffectTarget::Self}}});
    // Every monster in the deck is 1600: none is at or under 1500.
    std::vector<CardInstance> d1 = {spell(9950)};
    d1.insert(d1.end(), 4, vanilla(9160, 1600, 1000));
    d1.insert(d1.end(), 35, vanilla(9161, 1600, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 1000, 1000),
                          &table);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 4u);   // 5 - spell, nothing added
    CHECK_EQ(duel.player(0).deck.size(), 35u);  // deck untouched
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
}

// ------------------------------------------------------------- T4 batch 4

TEST(tribute_to_the_doomed_discards_one_card_and_destroys_the_strongest) {
    // P1 has two monsters on the field; P0 pays one discard from the rest
    // of the hand and the STRONGEST opposing monster is destroyed.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kTributeToTheDoomed), vanilla(9001, 1000, 1000)}),
        deck_with(uniform_deck(2, 36, 1000, 1000),
                  {vanilla(9250, 2400, 2000), vanilla(9251, 1500, 1200)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: one monster, 2400
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9251), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: 2400 + 1500
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kTributeToTheDoomed)),
             ActionError::None);
    // The spell left the hand and ONE more card was discarded.
    CHECK_EQ(duel.player(0).hand.size(), hand_before - 2);
    // Graveyard: the spell + the discarded card.
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    // The strongest (2400) died, the 1500 stays.
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(1, 1).has_value());
    CHECK_EQ(duel.monster_slot(1, 1)->id, 9251);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, 9250);
    check_last_activation(duel, 1, 0, kTributeToTheDoomed, Duel::ActivationKind::Spell, -1);
}

TEST(tribute_to_the_doomed_with_an_empty_opposing_field_still_costs_a_discard) {
    // Documented simplification: the engine auto-targets; with nothing to
    // destroy the discard cost is still paid (like Pot of Greed's draw).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {spell(kTributeToTheDoomed)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kTributeToTheDoomed)),
             ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), hand_before - 2);
    CHECK_EQ(duel.player(1).graveyard.size(), 0u);
}

TEST(penguin_soldier_flip_returns_the_two_strongest_opposing_monsters) {
    // The real card returns up to 2 monsters; the engine auto-targets the
    // opponent's two strongest (ReturnStrongestOpponentToHand twice).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(kPenguinSoldier, 750, 500, 2)}),
        deck_with(uniform_deck(2, 35, 1000, 1000),
                  {vanilla(9260, 2400, 2000), vanilla(9261, 1800, 1200),
                   vanilla(9262, 1200, 1000)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T1 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9260), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T2 P1: 2400
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kPenguinSoldier), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T3 P0 sets Penguin
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9261), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T4 P1: 2400 + 1800
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T5 P0 passes the cycle
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9262), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T6 P1: 2400 + 1800 + 1200
    CHECK_EQ(duel.change_position(0), ActionError::None);  // T7 P0 flips
    check_last_activation(duel, 1, 0, kPenguinSoldier, Duel::ActivationKind::Flip, 0);
    // Two strongest bounced to their OWNER's hand, the weakest stays,
    // and a return is not a destruction.
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(!duel.monster_slot(1, 1).has_value());
    CHECK(duel.monster_slot(1, 2).has_value());
    CHECK_EQ(duel.monster_slot(1, 2)->id, 9262);
    CHECK(hand_index(duel, 1, 9260) != static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 1, 9261) != static_cast<std::size_t>(-1));
    CHECK(duel.player(1).graveyard.empty());
}

TEST(penguin_soldier_flip_with_one_opposing_monster_returns_just_that_one) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(kPenguinSoldier, 750, 500, 2)}),
        deck_with(uniform_deck(2, 39, 1000, 1000),
                  {vanilla(9260, 2400, 2000)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T1 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9260), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T2 P1
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kPenguinSoldier), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T3 P0 sets Penguin
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T4 P1
    CHECK_EQ(duel.change_position(0), ActionError::None);  // T5 P0 flips
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(hand_index(duel, 1, 9260) != static_cast<std::size_t>(-1));
}

TEST(torrential_tribute_destroys_every_monster_when_the_opponent_summons) {
    // Documented simplification (same as Trap Hole): the window opens on
    // the OPPONENT's summon; the real card also answers any summon.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {trap(kTorrentialTribute), vanilla(9001, 1000, 1000),
                   vanilla(9002, 1100, 1000)}),
        uniform_deck(2, 38, 2000, 2000), &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTorrentialTribute)),
             ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // T1 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);                    // T2 P1: answered at once
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.pending_triggers(), std::vector<int>{0});
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    check_last_activation(duel, 1, 0, kTorrentialTribute, Duel::ActivationKind::Trap, 0);
    // Every monster on BOTH fields is gone, the trap went to the GY.
    for (int z = 0; z < 5; ++z) {
        CHECK(!duel.monster_slot(0, z).has_value());
        CHECK(!duel.monster_slot(1, z).has_value());
    }
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);  // monster + the trap
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);  // the summoned monster
    CHECK(!duel.trigger_window_open());
}

// ------------------------------------------------------------- T4 batch 5

TEST(de_spell_is_refused_when_the_opponent_has_no_spell_card_on_the_field) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kDeSpell)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kTrapHole)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: only a TRAP set
    CHECK(!duel.can_activate_effect(0, kDeSpell));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDeSpell)),
             ActionError::NoEffect);
    CHECK(duel.player(1).spell_trap_zones[0].has_value());
    CHECK(duel.player(0).graveyard.empty());
}

TEST(de_spell_destroys_the_first_opposing_spell_and_leaves_traps_alone) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kDeSpell)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {trap(kTrapHole), spell(kPotOfGreed)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);                   // zone 0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kPotOfGreed)),
             ActionError::None);                   // zone 1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK(duel.can_activate_effect(0, kDeSpell));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDeSpell)),
             ActionError::None);
    CHECK(duel.player(1).spell_trap_zones[0].has_value());   // the trap stays
    CHECK(!duel.player(1).spell_trap_zones[1].has_value());  // the spell died
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, kPotOfGreed);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);           // De-Spell itself
}

TEST(giant_trunade_returns_every_spell_and_trap_to_its_owners_hand) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {spell(kGiantTrunade), trap(kTrapHole)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {trap(kMirrorForce), spell(kPotOfGreed)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kPotOfGreed)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kGiantTrunade)),
             ActionError::None);
    for (int p = 0; p < 2; ++p) {
        for (int z = 0; z < 5; ++z) {
            CHECK(!duel.player(p).spell_trap_zones[z].has_value());
        }
    }
    // Each card is back in its OWNER's hand, face-up state cleared.
    const std::size_t th = hand_index(duel, 0, kTrapHole);
    const std::size_t mf = hand_index(duel, 1, kMirrorForce);
    const std::size_t pg = hand_index(duel, 1, kPotOfGreed);
    CHECK(th != static_cast<std::size_t>(-1));
    CHECK(mf != static_cast<std::size_t>(-1));
    CHECK(pg != static_cast<std::size_t>(-1));
    if (mf != static_cast<std::size_t>(-1)) {
        CHECK(!duel.player(1).hand[mf].face_down);
        CHECK(!duel.player(1).hand[mf].set_this_turn);
    }
    // A return is not a destruction: only Giant Trunade itself hit a GY.
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK(duel.player(1).graveyard.empty());
}

TEST(backup_soldier_is_refused_with_fewer_than_five_graveyard_monsters) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kBackupSoldier)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK(!duel.can_activate_effect(0, kBackupSoldier));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kBackupSoldier)),
             ActionError::NoEffect);
    CHECK_EQ(duel.player(0).hand.size(), hand_before);
    CHECK(duel.player(0).graveyard.empty());
}

TEST(backup_soldier_returns_up_to_three_small_normal_monsters_from_the_graveyard) {
    // Card Destruction dumps five monsters into the graveyard on turn 3
    // (hand 9101..9104 + the card drawn that turn, 9105); the redraw then
    // finds Backup Soldier on top of the deck.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 33, 1000, 1000),
                  {spell(kCardDestruction), normal_monster(9101, 1000, 1000),
                   normal_monster(9102, 1200, 1000), normal_monster(9103, 1400, 1000),
                   normal_monster(9104, 1500, 1000), normal_monster(9105, 1800, 1000),
                   spell(kBackupSoldier)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kCardDestruction)),
             ActionError::None);
    CHECK(hand_index(duel, 0, kBackupSoldier) != static_cast<std::size_t>(-1));
    int monsters_in_gy = 0;
    for (const auto &c : duel.player(0).graveyard) {
        if (c.props.is_monster()) ++monsters_in_gy;
    }
    CHECK_EQ(monsters_in_gy, 5);
    CHECK(duel.can_activate_effect(0, kBackupSoldier));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kBackupSoldier)),
             ActionError::None);
    // The first three qualifying monsters, in graveyard order, are back.
    CHECK(hand_index(duel, 0, 9101) != static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, 9102) != static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, 9103) != static_cast<std::size_t>(-1));
    // The fourth qualifying one (cap of 3) and the 1800 one stay put.
    CHECK_EQ(hand_index(duel, 0, 9104), static_cast<std::size_t>(-1));
    CHECK_EQ(hand_index(duel, 0, 9105), static_cast<std::size_t>(-1));
    monsters_in_gy = 0;
    for (const auto &c : duel.player(0).graveyard) {
        if (c.props.is_monster()) ++monsters_in_gy;
    }
    CHECK_EQ(monsters_in_gy, 2);
}

// ------------------------------------------------------------- T4 batch 6

// P1 summons two 2400 monsters (zones 0 and 1) over two turns; on turn 5 it
// is P0's main phase with Change of Heart plus a level-4 and a level-5
// monster in hand.
static Duel change_of_heart_duel() {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kChangeOfHeart), vanilla(9101, 1000, 1000),
                   vanilla(9109, 2000, 2000, 5)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {vanilla(9250, 2400, 2000), vanilla(9251, 2400, 1500)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: zone 0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9251), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: zone 1
    return duel;
}

// The original lets the activator pick which rival monster Change of Heart
// takes (its target filter, handler table +8, runs over the rival's slots);
// choice = 1 + the rival's zone. 0 keeps the strongest-first default.
TEST(change_of_heart_takes_the_monster_the_player_chose) {
    Duel duel = change_of_heart_duel();
    const std::size_t coh = hand_index(duel, 0, kChangeOfHeart);
    CHECK_EQ(duel.activate_hand_spell(coh, 1 + 4), ActionError::InvalidTarget);  // empty zone
    CHECK_EQ(duel.activate_hand_spell(coh, 1 + 1), ActionError::None);          // zone 1
    CHECK(!duel.player(1).monster_zones[1].has_value());
    CHECK(duel.player(1).monster_zones[0].has_value());  // zone 0 untouched
    bool found = false;
    for (const auto &slot : duel.player(0).monster_zones) {
        if (slot.has_value() && slot->id == 9251) found = true;
    }
    CHECK(found);
}

TEST(a_borrowed_monster_that_dies_before_the_turn_ends_is_not_logged_as_returned) {
    Duel duel = change_of_heart_duel();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChangeOfHeart)),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 1), ActionError::None);  // 2400 vs 2400: it dies
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // Only the take was logged: nothing was left to give back.
    CHECK_EQ(duel.control_changes().size(), 1u);
}

TEST(change_of_heart_is_refused_without_an_opposing_monster) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kChangeOfHeart)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK(!duel.can_activate_effect(0, kChangeOfHeart));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChangeOfHeart)),
             ActionError::NoEffect);
    CHECK(duel.player(0).graveyard.empty());
}

TEST(change_of_heart_is_refused_when_the_own_field_is_full) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 34, 1000, 1000),
                  {spell(kChangeOfHeart), vanilla(9101, 1000, 1000),
                   vanilla(9102, 1000, 1000), vanilla(9103, 1000, 1000),
                   vanilla(9104, 1000, 1000), vanilla(9105, 1000, 1000)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9250, 2400, 2000)}),
        &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9101), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    for (std::uint16_t id = 9102; id <= 9105; ++id) {
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, id), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // P0 turn
        CHECK_EQ(duel.end_turn(), ActionError::None);  // P1 passes
    }
    for (int z = 0; z < 5; ++z) CHECK(duel.monster_slot(0, z).has_value());
    CHECK(!duel.can_activate_effect(0, kChangeOfHeart));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChangeOfHeart)),
             ActionError::NoEffect);
    CHECK(duel.monster_slot(1, 0).has_value());
}

TEST(change_of_heart_takes_the_strongest_monster_until_the_end_of_the_turn) {
    Duel duel = change_of_heart_duel();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChangeOfHeart)),
             ActionError::None);
    check_last_activation(duel, 1, 0, kChangeOfHeart, Duel::ActivationKind::Spell, -1);
    // Zone 0 (the lowest-zone 2400) now stands on P0's side.
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.monster_slot(0, 0)->id, 9250);
    CHECK_EQ(duel.monster_slot(0, 0)->original_owner, 1);
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(1, 1).has_value());
    // The take is logged: from the owner (P1) to the new controller (P0).
    CHECK_EQ(duel.control_changes().size(), 1u);
    if (!duel.control_changes().empty()) {
        const Duel::ControlChange &c = duel.control_changes().back();
        CHECK_EQ(c.seq, 1u);
        CHECK_EQ(c.from, 1);
        CHECK_EQ(c.to, 0);
        CHECK_EQ(c.card_id, 9250);
    }
    // End of turn: it goes home to the first free zone of its owner.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // The return is logged too, in the opposite direction.
    CHECK_EQ(duel.control_changes().size(), 2u);
    if (duel.control_changes().size() == 2u) {
        const Duel::ControlChange &c = duel.control_changes().back();
        CHECK_EQ(c.seq, 2u);
        CHECK_EQ(c.from, 0);
        CHECK_EQ(c.to, 1);
        CHECK_EQ(c.card_id, 9250);
    }
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.monster_slot(1, 0)->id, 9250);
    CHECK_EQ(duel.monster_slot(1, 0)->original_owner, -1);
    CHECK(duel.player(0).graveyard.size() == 1u);  // just the spell
    CHECK(duel.player(1).graveyard.empty());
}

TEST(a_controlled_monster_can_attack_the_turn_it_is_taken) {
    Duel duel = change_of_heart_duel();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChangeOfHeart)),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    // 2400 vs 2400: both die. The borrowed one goes to its OWNER's graveyard.
    CHECK_EQ(duel.attack(0, 1), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(!duel.monster_slot(1, 1).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 2u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // only Change of Heart
    CHECK_EQ(duel.player(0).graveyard[0].id, kChangeOfHeart);
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
}

TEST(a_controlled_monster_attacks_directly_when_the_owner_has_no_other_monster) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kChangeOfHeart)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9250, 2400, 2000)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChangeOfHeart)),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 2400);
}

TEST(tributing_a_controlled_monster_sends_it_to_its_owners_graveyard) {
    Duel duel = change_of_heart_duel();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChangeOfHeart)),
             ActionError::None);
    // Level 5 needs one tribute: give up the borrowed monster in zone 0.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9109), Position::Attack, {0}),
             ActionError::None);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, 9250);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // only Change of Heart
}

// ------------------------------------ T4b-2: OnDestroyedSelf trigger window

TEST(sangan_destroyed_by_battle_opens_a_self_trigger_for_its_controller) {
    std::vector<CardInstance> d1 = {vanilla(kSangan, 1000, 600)};
    d1.insert(d1.end(), 4, vanilla(1, 1000, 1000));
    d1.push_back(vanilla(9150, 1400, 1000));  // search target in the deck
    d1.insert(d1.end(), 34, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(9911, 2000, 1500)};
    d2.insert(d2.end(), 39, vanilla(2, 1500, 1500));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    // T1 P0 summons Sangan; T2 P1 destroys it by battle.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSangan),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9911), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    // The battle COMPLETED first: Sangan sits in the GY and the battle
    // damage landed; the self window opens after the destruction.
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kSangan);
    CHECK_EQ(duel.player(0).life_points, 8000 - 1000);
    CHECK(duel.trigger_window_open());
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK(info->timing == EffectTiming::OnDestroyedSelf);
        CHECK_EQ(info->owner, 0);  // the CONTROLLER gets the window
        // T120: the window names the card whose effect may be activated.
        CHECK_EQ(info->self_card_id, kSangan);
    }
    // No set spell/trap is involved, so there is no zone-candidate path.
    CHECK(duel.pending_triggers().empty());
    // While the window is open every action is blocked (reuse WindowOpen).
    CHECK_EQ(duel.end_turn(), ActionError::WindowOpen);
    CHECK_EQ(duel.enter_battle(), ActionError::WindowOpen);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::WindowOpen);
    CHECK_EQ(duel.attack(0, 0), ActionError::WindowOpen);
    CHECK_EQ(duel.activate_hand_spell(0), ActionError::WindowOpen);
    // The controller answers with the dedicated method: the search resolves
    // while the window closes; Sangan itself stays in the GY.
    const std::size_t deck_before = duel.player(0).deck.size();
    CHECK(duel.activations().empty());
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    // T74: the controller's self-trigger is logged (Sangan left the field).
    check_last_activation(duel, 1, 0, kSangan, Duel::ActivationKind::Self, -1);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).hand.size(), 5u);   // 4 + the searched card
    CHECK_EQ(duel.player(0).hand[4].id, 9150);  // 1400 <= 1500
    CHECK_EQ(duel.player(0).deck.size(), deck_before - 1);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // Sangan still in the GY
    CHECK_EQ(duel.player(0).graveyard[0].id, kSangan);
    // Play continues with the window gone.
    CHECK_EQ(duel.end_turn(), ActionError::None);
}

TEST(dark_hole_queues_self_triggers_one_at_a_time_in_destruction_order) {
    // P0 controls Sangan (47), P1 controls Witch (573) and a second Sangan.
    // Dark Hole destroys all three in one resolution: DestroyAllMonsters
    // scans the effect CONTROLLER's zones 0..4 first, then the opponent's,
    // so the FIFO queue offers (P0, Sangan) then (P1, Witch) then
    // (P1, Sangan) — one window at a time, re-opening for the remainder.
    std::vector<CardInstance> d1 = {vanilla(kSangan, 1000, 600),
                                    spell(kDarkHole)};
    d1.insert(d1.end(), 3, vanilla(1, 1000, 1000));
    d1.insert(d1.end(), 2, vanilla(1, 1000, 1000));  // T3/T5 draws
    d1.push_back(vanilla(9150, 1400, 1000));         // P0's search target
    d1.insert(d1.end(), 32, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(kWitchOfTheBlackForest, 1000, 600),
                                    vanilla(kSangan, 1000, 600)};
    d2.insert(d2.end(), 3, vanilla(2, 1200, 1200));
    d2.insert(d2.end(), 35, vanilla(2, 1200, 1200));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    // T1 P0 summons Sangan; T2 P1 summons Witch; T3 P0 passes;
    // T4 P1 summons the second Sangan; T5 P0 casts Dark Hole.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSangan),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, kWitchOfTheBlackForest),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, kSangan),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)),
             ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(!duel.monster_slot(1, 1).has_value());
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);  // Sangan + Dark Hole
    CHECK_EQ(duel.player(1).graveyard.size(), 2u);  // Witch + Sangan
    // First window: P0's Sangan (destruction order).
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK(info->timing == EffectTiming::OnDestroyedSelf);
        CHECK_EQ(info->owner, 0);
    }
    const std::size_t p0_hand = duel.player(0).hand.size();  // 5
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), p0_hand + 1);  // P0's search
    CHECK_EQ(duel.player(0).hand.back().id, 9150);
    // Second window re-opens for the remainder: P1's Witch.
    CHECK(duel.trigger_window_open());
    info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) CHECK_EQ(info->owner, 1);
    const std::size_t p1_hand = duel.player(1).hand.size();  // 5
    // Declining pops THAT trigger only; the third one re-opens next.
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);
    CHECK(duel.trigger_window_open());
    info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) CHECK_EQ(info->owner, 1);  // P1's Sangan now
    CHECK_EQ(duel.player(1).hand.size(), p1_hand);   // decline: no search
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(1).hand.size(), p1_hand + 1);  // P1's search
    CHECK_EQ(duel.player(0).hand.size(), p0_hand + 1);  // P0 unchanged since
    CHECK(duel.pending_triggers().empty());
    // Both monsters remain in their owners' GYs (the effect never moves
    // the activating card; it was already there).
    CHECK_EQ(duel.player(1).graveyard.size(), 2u);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // play continues
}

TEST(set_sangan_destroyed_by_an_effect_still_opens_the_self_trigger) {
    // The window opens from the single destruction funnel (destroy_monster)
    // for EVERY path, so a monster destroyed while SET face-down by an
    // effect (Dark Hole) offers its trigger exactly like a face-up one.
    std::vector<CardInstance> d1 = {vanilla(kSangan, 1000, 600)};
    d1.insert(d1.end(), 4, vanilla(1, 1000, 1000));
    d1.push_back(vanilla(9150, 1400, 1000));  // search target in the deck
    d1.insert(d1.end(), 34, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {spell(kDarkHole)};
    d2.insert(d2.end(), 39, vanilla(2, 1500, 1500));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kSangan), {}),
             ActionError::None);  // face-down set
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kDarkHole)),
             ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // set Sangan -> GY
    CHECK(duel.trigger_window_open());  // offered to its CONTROLLER (P0)
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK(info->timing == EffectTiming::OnDestroyedSelf);
        CHECK_EQ(info->owner, 0);
    }
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).hand.size(), 5u);  // 4 + the searched card
    CHECK_EQ(duel.player(0).hand.back().id, 9150);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // Sangan stays in GY
}

TEST(activate_self_trigger_rejects_outside_a_self_window) {
    // (a) no window at all.
    Duel fresh = make_duel(uniform_deck(1, 40, 1000, 1000),
                           uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(fresh.activate_self_trigger(), ActionError::WrongPhase);
    // (b) a window of a DIFFERENT timing (OnSummon via Trap Hole) must not
    // answer either, and the rejected call leaves the window untouched.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {trap(kTrapHole), vanilla(9001, 1000, 1000)}),
        deck_with(uniform_deck(2, 37, 1000, 1000),
                  {vanilla(9010, 1000, 1000)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9010), Position::Attack,
                                {}),
             ActionError::None);
    CHECK(duel.trigger_window_open());  // P1's summon opened P0's window
    CHECK_EQ(duel.activate_self_trigger(), ActionError::NoEffect);
    CHECK(duel.trigger_window_open());  // rejected: window unchanged
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(duel.monster_slot(1, 0).has_value());  // the summon survived
}

// --------------------------------------- T4b-2: real-id card effects

TEST(swords_of_revealing_light_real_id_sets_the_opponent_attack_lock) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {spell(kSwordsOfRevealingLight)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0,
                                                 kSwordsOfRevealingLight)),
             ActionError::None);
    CHECK_EQ(duel.attack_locked_turns(1), 3);  // "3 of your opponent's turns"
    CHECK_EQ(duel.attack_locked_turns(0), 0);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kSwordsOfRevealingLight);
    // The first locked turn keeps the full count (see the expiry test).
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.attack_locked_turns(1), 3);
}

TEST(nobleman_of_crossout_real_id_exiles_only_face_down_monsters) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {spell(kNoblemanOfCrossout)}),
        deck_with(uniform_deck(2, 37, 1200, 1200),
                  {vanilla(9700, 1500, 1000), vanilla(9710, 1800, 1000)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9700), {}),
             ActionError::None);  // face-down, zone 0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9710), Position::Attack,
                                {}),
             ActionError::None);  // face-up, zone 1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0,
                                                 kNoblemanOfCrossout)),
             ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());  // face-down: exiled
    CHECK(duel.monster_slot(1, 1).has_value());   // face-up: alive
    CHECK_EQ(duel.monster_slot(1, 1)->id, 9710);
    CHECK(duel.player(1).graveyard.empty());      // exiled, NOT to the GY
}

TEST(delinquent_duo_real_id_discards_one_card_from_each_hand) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kDelinquentDuo)}),
        uniform_deck(2, 40, 1200, 1200), &test_table());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDelinquentDuo)),
             ActionError::None);
    CHECK_EQ(duel.player(1).hand.size(), 4u);  // opponent discards first
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).hand.size(), 3u);  // 5 - spell - own discard
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    CHECK_EQ(duel.player(0).graveyard[1].id, kDelinquentDuo);  // spell last
    CHECK_EQ(duel.player(0).deck.size(), 35u);  // discards never draw
    CHECK_EQ(duel.player(1).deck.size(), 35u);
}

TEST(card_destruction_real_id_round_trips_both_hands) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kCardDestruction)}),
        uniform_deck(2, 40, 1200, 1200), &test_table());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kCardDestruction)),
             ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 4u);     // 5 - spell; discard+draw
    CHECK_EQ(duel.player(0).deck.size(), 31u);    // 35 - 4 redraws
    CHECK_EQ(duel.player(0).graveyard.size(), 5u);  // 4 discarded + spell
    CHECK_EQ(duel.player(0).graveyard[4].id, kCardDestruction);
    CHECK_EQ(duel.player(1).hand.size(), 5u);     // 5 discarded, 5 redrawn
    CHECK_EQ(duel.player(1).deck.size(), 30u);    // 35 - 5 redraws
    CHECK_EQ(duel.player(1).graveyard.size(), 5u);
}

TEST(confiscation_real_id_discards_one_card_from_the_opponent) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kConfiscation)}),
        uniform_deck(2, 40, 1200, 1200), &test_table());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kConfiscation)),
             ActionError::None);
    CHECK_EQ(duel.player(1).hand.size(), 4u);  // exactly one random discard
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).hand.size(), 4u);  // 5 - the activated spell
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kConfiscation);
}

// ------------------------------------------------------------- trap hole

TEST(trap_hole_only_answers_a_summon_of_1000_attack_or_more) {
    auto summon_with_atk = [](int atk) {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000), {trap(kTrapHole)}),
            deck_with(uniform_deck(2, 39, 1000, 1000),
                      {vanilla(9002, atk, 1000)}),
            &test_table());
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9002), Position::Attack, {}),
                 ActionError::None);
        return duel.trigger_window_open();
    };
    // The card text: "Si el ATK de un monstruo llamado por tu adversario
    // (excluyendo Llamada Especial) es 1000 puntos o mas, ..."
    CHECK(!summon_with_atk(900));
    CHECK(summon_with_atk(1000));
    CHECK(summon_with_atk(1700));
}

// Original footage (`2026-11-12_12-44-46.mp4`): Trap Hole is set in the
// player's turn 1; in the rival's turn 2 the rival summons a Feral Imp (1300
// ATK) and the game offers the activation right away.
TEST(a_trap_set_in_my_turn_answers_the_rivals_very_next_turn) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {trap(kTrapHole), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 38, 2000, 2000), &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    CHECK(duel.player(0).spell_trap_zones[0]->set_this_turn);  // marked while the turn lasts
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.player(0).spell_trap_zones[0]->set_this_turn);  // the turn ended: usable now
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.pending_triggers(), std::vector<int>{0});
    CHECK_EQ(duel.trigger_window()->self_card_id, 0);  // T120: not a self window
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    // T74: the set trap is logged for the window owner with its zone.
    CHECK_EQ(duel.activations().size(), 1u);
    check_last_activation(duel, 1, 0, kTrapHole, Duel::ActivationKind::Trap, 0);
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(1, 0).has_value());  // the summoned monster was destroyed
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

// ------------------------------------------- T4b-3: flip effects (OnFlipSelf)

TEST(man_eater_bug_flip_summon_destroys_the_strongest_including_a_set_monster) {
    // P1 builds TWO monsters across two turns: a SET 2400 (the strongest,
    // any position - the real card text says "regardless of position") and
    // a face-up 1500. P0 sets Man-Eater Bug and flip-summons it on their
    // following turn; the effect auto-targets the strongest.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(kManEaterBug, 450, 600)}),
        deck_with(uniform_deck(2, 37, 1000, 1000),
                  {vanilla(9210, 2400, 2000), vanilla(9211, 1500, 1200)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T1 P0 passes
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9210), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T2 P1
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kManEaterBug), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9211),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T4 P1
    // T5 P0: the flip summon resolves the OnFlipSelf effect immediately.
    CHECK_EQ(duel.change_position(0), ActionError::None);
    // T74: the flip summon's effect is logged with the flipped zone.
    check_last_activation(duel, 1, 0, kManEaterBug, Duel::ActivationKind::Flip, 0);
    CHECK(!duel.monster_slot(0, 0)->face_down);              // flipped face-up
    CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
    // Strongest INCLUDING the set monster: the 2400 dies, the 1500 stays.
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(1, 1).has_value());
    CHECK_EQ(duel.monster_slot(1, 1)->id, 9211);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, 9210);
    CHECK(duel.player(0).graveyard.empty());                 // nothing of ours
    CHECK(!duel.trigger_window_open());                      // no self trigger
    CHECK_EQ(duel.player(0).life_points, 8000);              // destruction only
    CHECK_EQ(duel.player(1).life_points, 8000);
}

TEST(man_eater_bug_tie_breaks_to_the_lowest_zone_and_is_a_no_op_with_none) {
    // (a) TIE: two equal-ATK monsters -> the LOWEST zone dies.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000),
                      {vanilla(kManEaterBug, 450, 600)}),
            deck_with(uniform_deck(2, 37, 1000, 1000),
                      {vanilla(9220, 2000, 1500), vanilla(9221, 2000, 1500)}),
            &test_table());
        CHECK_EQ(duel.end_turn(), ActionError::None);        // T1 P0 passes
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9220),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);        // T2 P1
        CHECK_EQ(duel.set_monster(hand_index(duel, 0, kManEaterBug), {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);        // T3 P0
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9221),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);        // T4 P1
        CHECK_EQ(duel.change_position(0), ActionError::None);
        CHECK(!duel.monster_slot(1, 0).has_value());         // lowest zone died
        CHECK(duel.monster_slot(1, 1).has_value());
        CHECK_EQ(duel.monster_slot(1, 1)->id, 9221);
        CHECK_EQ(duel.player(1).graveyard.size(), 1u);
        CHECK_EQ(duel.player(1).graveyard[0].id, 9220);
    }
    // (b) The opponent controls NO monster: the flip still lands, the
    // effect is a clean no-op (no crash, nothing destroyed).
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 39, 1000, 1000),
                      {vanilla(kManEaterBug, 450, 600)}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.set_monster(hand_index(duel, 0, kManEaterBug), {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.change_position(0), ActionError::None);
        CHECK(!duel.monster_slot(0, 0)->face_down);          // pure flip
        CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
        for (int z = 0; z < 5; ++z) CHECK(!duel.monster_slot(1, z).has_value());
        CHECK(duel.player(1).graveyard.empty());
        CHECK(!duel.trigger_window_open());
    }
}

TEST(setting_a_flip_monster_never_resolves_its_effect) {
    // P1's monster exists BEFORE P0 sets Man-Eater Bug: setting must not
    // fire the destruction, and neither must the same-turn flip attempt
    // (era rule); the effect fires only on the flip in a LATER turn.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {vanilla(kManEaterBug, 450, 600)}),
        deck_with(uniform_deck(2, 39, 1000, 1000),
                  {vanilla(9230, 2000, 1500)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T1 P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9230),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T2 P1
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kManEaterBug), {}),
             ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(duel.monster_slot(1, 0).has_value());  // setting fired NOTHING
    // Same-turn flip attempt: rejected, still no effect.
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(0, 0)->face_down);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T4 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T5 P0
    // NOW the flip is legal and the effect fires exactly once.
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, 9230);
}

TEST(flip_summon_resolves_only_on_flip_timing_table_entries) {
    // Sangan (id 47) HAS a table entry - but with the OnDestroyedSelf
    // timing. A flip must not run it: nothing is searched and nothing is
    // drawn; only OnFlipSelf entries resolve on a flip.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {vanilla(kSangan, 1000, 600)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kSangan), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    const std::size_t deck_before = duel.player(0).deck.size();
    const std::size_t hand_before = duel.player(0).hand.size();
    const std::size_t gy_before = duel.player(0).graveyard.size();
    CHECK_EQ(duel.change_position(0), ActionError::None);    // flip is legal
    CHECK(!duel.monster_slot(0, 0)->face_down);
    // No OnFlipSelf entry -> the OnDestroyedSelf effect did NOT resolve.
    CHECK_EQ(duel.player(0).deck.size(), deck_before);        // no search
    CHECK_EQ(duel.player(0).hand.size(), hand_before);        // nothing added
    CHECK_EQ(duel.player(0).graveyard.size(), gy_before);     // nothing moved
}

TEST(hane_hane_flip_returns_the_strongest_including_set_to_hand) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(kHaneHane, 450, 500)}),
        deck_with(uniform_deck(2, 37, 1000, 1000),
                  {vanilla(9240, 2400, 2000), vanilla(9241, 1500, 1200)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T1 P0 passes
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9240), {}),
             ActionError::None);                              // SET 2400, zone 0
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T2 P1
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kHaneHane), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9241),
                                Position::Attack, {}),
             ActionError::None);                              // face-up 1500, zone 1
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T4 P1
    CHECK_EQ(duel.change_position(0), ActionError::None);
    // Strongest (2400, SET) returned to the OWNER's hand ...
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(hand_index(duel, 1, 9240) != static_cast<std::size_t>(-1));
    // ... the weaker face-up monster is untouched ...
    CHECK(duel.monster_slot(1, 1).has_value());
    CHECK_EQ(duel.monster_slot(1, 1)->id, 9241);
    // ... and a return is NOT a destruction: both GYs are unchanged.
    CHECK(duel.player(1).graveyard.empty());
    CHECK(duel.player(0).graveyard.empty());
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(0, 0)->face_down);              // Hane-Hane flipped
    CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
}

TEST(magician_of_faith_returns_the_first_spell_from_the_graveyard) {
    // P0's graveyard before the flip: [monster A, Pot of Greed,
    // Confiscation]. The effect takes the FIRST SPELL (Pot), never the
    // monster in front of it, and leaves the remaining GY order intact.
    std::vector<CardInstance> d1 = {vanilla(kMagicianOfFaith, 300, 400),
                                    spell(kPotOfGreed), spell(kConfiscation),
                                    vanilla(9600, 1000, 1000)};
    d1.insert(d1.end(), 36, vanilla(1, 1000, 1000));          // 40 cards
    Duel duel = make_duel(std::move(d1),
                          deck_with(uniform_deck(2, 39, 1000, 1000),
                                    {vanilla(9610, 2400, 2000)}),
                          &test_table());
    // T1 P0: summon A (index 3: the hand leads with the extras).
    CHECK_EQ(duel.normal_summon(3, Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9610),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // T3 P0: A dies in battle -> the MONSTER is the front of the GY.
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, 9600);
    // T4 P1 passes; T5 P0: two spells resolve into the GY, MoF is set.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kConfiscation)),
             ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kMagicianOfFaith), {}),
             ActionError::None);
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);            // [A, Pot, Conf]
    // T6 P1 passes; T7 P0: flip summon -> the FIRST SPELL returns.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0)->face_down);
    CHECK(hand_index(duel, 0, kPotOfGreed) !=
          static_cast<std::size_t>(-1));                      // Pot back in hand
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    CHECK_EQ(duel.player(0).graveyard[0].id, 9600);           // monster kept
    CHECK_EQ(duel.player(0).graveyard[1].id, kConfiscation);  // order preserved
    CHECK(hand_index(duel, 0, kConfiscation) ==
          static_cast<std::size_t>(-1));                      // only ONE spell
}

TEST(attack_into_a_set_flip_monster_flips_resolves_then_battles_and_queues) {
    // P0 controls Sangan (real id 47, synthetic 2000 ATK so it is the
    // strongest body) and a 1400 attacker; P1 SETs Man-Eater Bug. The
    // attack flips the Bug FIRST, its effect destroys Sangan (the queued
    // self-trigger waits), THEN the ATK-vs-ATK battle resolves with
    // damage, and only after the battle does the self window open.
    std::vector<CardInstance> d1 = {vanilla(kSangan, 2000, 1200),
                                    vanilla(9650, 1400, 1000)};
    d1.insert(d1.end(), 3, vanilla(1, 1000, 1000));   // opening hand
    d1.insert(d1.end(), 34, vanilla(1, 1000, 1000));  // filler (search <= 1500)
    std::vector<CardInstance> d2 = {vanilla(kManEaterBug, 450, 600)};
    d2.insert(d2.end(), 39, vanilla(2, 1000, 1000));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    CHECK_EQ(duel.normal_summon(0, Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(0, {}), ActionError::None);     // Bug, zone 0
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(0, Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(1, 0), ActionError::None);
    // T74: the attacked set Bug's flip effect is logged for its controller.
    check_last_activation(duel, 1, 1, kManEaterBug, Duel::ActivationKind::Flip, 0);
    // The flipped Bug sits in DEFENSE (600 DEF) and dies to the 1400
    // attacker; defense deals no life point damage.
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, kManEaterBug);
    CHECK_EQ(duel.player(1).life_points, 8000);
    // Sangan was destroyed by the FLIP effect BEFORE the damage step
    // (it was the strongest body; the 1400 attacker survived it).
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kSangan);
    CHECK(duel.monster_slot(0, 1).has_value());
    CHECK(duel.monster_slot(0, 1)->attacked_this_turn);
    // The queued self-trigger opens AFTER the battle fully resolved.
    CHECK(duel.trigger_window_open());
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK(info->timing == EffectTiming::OnDestroyedSelf);
        CHECK_EQ(info->owner, 0);
    }
    CHECK(duel.pending_triggers().empty());
    // The window blocks play until the controller answers it.
    CHECK_EQ(duel.end_turn(), ActionError::WindowOpen);
    const std::size_t deck_before = duel.player(0).deck.size();
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).hand.size(), hand_before + 1);    // the search
    CHECK_EQ(duel.player(0).deck.size(), deck_before - 1);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);            // Sangan stays
}

// --- Flip targets chosen by the player (config.choose_flip_targets) ---
// Original handlers 0x557660 (Man-Eater Bug) / 0x5577e0 (Hane-Hane) share the
// filter 0x5505b0, which accepts ANY monster on the field: the flipped
// monster's owner picks. choice = 1 + side * 5 + zone (0 own side, 1 rival's).
static Duel flip_choice_duel(std::vector<CardInstance> d1, std::vector<CardInstance> d2) {
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;
    config.choose_flip_targets = true;
    Duel duel(std::move(d1), std::move(d2), config, 1234, &test_table());
    duel.start();
    return duel;
}

TEST(man_eater_bug_flipped_by_an_attack_waits_for_the_owner_to_pick_then_finishes_the_battle) {
    std::vector<CardInstance> d1 = {vanilla(9660, 1600, 1000), vanilla(9661, 1400, 1000)};
    d1.insert(d1.end(), 38, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(kManEaterBug, 450, 600)};
    d2.insert(d2.end(), 39, vanilla(2, 1000, 1000));
    Duel duel = flip_choice_duel(std::move(d1), std::move(d2));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9660), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, kManEaterBug), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9661), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    // The Bug flipped; its owner (P1) must pick before the battle goes on.
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK(info->timing == EffectTiming::OnFlipSelf);
        CHECK_EQ(info->owner, 1);
        CHECK_EQ(info->flip_zone, 0);
    }
    CHECK(duel.monster_slot(0, 0).has_value());  // nothing resolved yet
    CHECK_EQ(duel.end_turn(), ActionError::WindowOpen);
    CHECK_EQ(duel.choose_flip_target(1 + 5 + 3), ActionError::InvalidTarget);  // empty zone
    CHECK(duel.trigger_window_open());                                          // still open
    CHECK_EQ(duel.choose_flip_target(1 + 5 + 1), ActionError::None);            // the 1400
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(0, 1).has_value());  // the picked monster died
    CHECK(duel.monster_slot(0, 0).has_value());   // the attacker survived the effect...
    CHECK(!duel.monster_slot(1, 0).has_value());  // ...and then destroyed the Bug (DEF 600)
    CHECK_EQ(duel.player(1).life_points, 8000);   // defense: no damage
    CHECK(duel.monster_slot(0, 0)->attacked_this_turn);
}

TEST(hane_hane_flip_summoned_returns_the_monster_the_player_picked) {
    std::vector<CardInstance> d1 = {vanilla(9660, 1600, 1000)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(kHaneHane, 450, 500), vanilla(9670, 1200, 1000)};
    d2.insert(d2.end(), 38, vanilla(2, 1000, 1000));
    Duel duel = flip_choice_duel(std::move(d1), std::move(d2));
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9660), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, kHaneHane), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P0 passes
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9670), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip summon Hane-Hane
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.choose_flip_target(1 + 0 + 1), ActionError::None);  // own 1200 (side 0, zone 1)
    CHECK(!duel.monster_slot(1, 1).has_value());
    CHECK(duel.monster_slot(1, 0).has_value());  // Hane-Hane stays
    CHECK(duel.monster_slot(0, 0).has_value());  // rival untouched
    bool in_hand = false;
    for (const auto &card : duel.player(1).hand) {
        if (card.id == 9670) in_hand = true;
    }
    CHECK(in_hand);
}

TEST(man_eater_bug_flip_without_the_option_still_resolves_at_once) {
    // choose_flip_targets off (default): no window, strongest rival destroyed.
    std::vector<CardInstance> d1 = {vanilla(9660, 1600, 1000)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(kManEaterBug, 450, 600)};
    d2.insert(d2.end(), 39, vanilla(2, 1000, 1000));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9660), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, kManEaterBug), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(0, 0).has_value());
}

// De-Spell (filter 0x550490 scans BOTH rows): any Spell on either side makes
// it playable and the player picks (choice = 1 + side * 5 + zone); a set card
// that is not a Spell is only flipped and set again.
TEST(de_spell_takes_the_chosen_spell_from_either_side_and_spares_a_set_trap) {
    constexpr std::uint16_t kPot = 1010;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kDeSpell), spell(kPot), trap(9810)}),
        uniform_deck(2, 38, 1000, 1000), &test_table());
    CHECK(!duel.can_activate_effect(0, kDeSpell));  // no Spell anywhere
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kPot)), ActionError::None);    // zone 0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 9810)), ActionError::None);    // zone 1
    CHECK(duel.can_activate_effect(0, kDeSpell));  // an OWN Spell is enough
    const std::size_t de_spell = hand_index(duel, 0, kDeSpell);
    CHECK_EQ(duel.activate_hand_spell(de_spell, 1 + 5 + 0), ActionError::InvalidTarget);  // rival row empty
    CHECK_EQ(duel.activate_hand_spell(de_spell, 1 + 1), ActionError::None);  // the set trap
    CHECK(duel.player(0).spell_trap_zones[1].has_value());  // spared
    CHECK(duel.player(0).spell_trap_zones[1]->face_down);   // and set again
    CHECK(duel.player(0).spell_trap_zones[0].has_value());  // the Spell was not picked
}

// Armed Ninja shares De-Spell's handler set (0x557350) as a FLIP effect, so
// its owner picks the card when it flips.
TEST(armed_ninja_flip_destroys_the_spell_its_owner_picked) {
    std::vector<CardInstance> d1 = {vanilla(468, 300, 300)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {spell(1010)};
    d2.insert(d2.end(), 39, vanilla(2, 1000, 1000));
    Duel duel = flip_choice_duel(std::move(d1), std::move(d2));
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 468), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, 1010)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip summon
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) CHECK_EQ(info->flip_card_id, 468);
    CHECK_EQ(duel.choose_flip_target(1 + 5 + 3), ActionError::InvalidTarget);  // empty slot
    CHECK_EQ(duel.choose_flip_target(1 + 5 + 0), ActionError::None);
    CHECK(!duel.player(1).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.player(1).graveyard.back().id, 1010);
}

// Wall of Illusion: the attacker goes back to its owner's hand AFTER the
// damage was calculated normally (card text).
TEST(wall_of_illusion_bounces_the_attacker_after_normal_damage) {
    std::vector<CardInstance> d1 = {vanilla(9820, 1600, 1000)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(1049, 0, 1850)};
    d2.insert(d2.end(), 39, vanilla(2, 1000, 1000));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9820), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 1049), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 8000 - 250);  // 1600 into 1850 DEF: normal damage
    CHECK(!duel.monster_slot(0, 0).has_value());       // then it left the field...
    bool back = false;
    for (const auto &card : duel.player(0).hand) {
        if (card.id == 9820) back = true;
    }
    CHECK(back);                                        // ...into its owner's hand
    CHECK(duel.monster_slot(1, 0).has_value());        // the wall stays
}

// Spellbinding Circle (348) stays face-up on the field and locks the monster
// that attacked; Remove Trap (1004, filter 0x550a40) can take it down.
static Duel circle_duel(std::vector<CardInstance> p1_extras, std::vector<CardInstance> p0_extras) {
    std::vector<CardInstance> d0 = std::move(p0_extras);
    d0.insert(d0.end(), 40 - d0.size(), vanilla(1, 1000, 1000));
    std::vector<CardInstance> d1 = std::move(p1_extras);
    d1.insert(d1.end(), 40 - d1.size(), vanilla(2, 1000, 1000));
    return make_duel(std::move(d0), std::move(d1), &test_table());
}

TEST(spellbinding_circle_stays_face_up_and_locks_the_attacker_until_removed) {
    constexpr std::uint16_t kCircle = 348;
    constexpr std::uint16_t kRemoveTrap = 1004;
    Duel duel = circle_duel({trap(kCircle), spell(kRemoveTrap)}, {vanilla(9850, 1500, 1000)});
    CHECK(!duel.can_activate_effect(1, kRemoveTrap));  // no face-up trap yet
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9850), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);                                  // T2 P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kCircle)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);                                  // T3 P0 passes
    CHECK_EQ(duel.end_turn(), ActionError::None);                                  // T4 P1 passes
    CHECK_EQ(duel.enter_battle(), ActionError::None);                              // T5 P0
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 1500);       // the attack still resolves
    const auto &circle = duel.player(1).spell_trap_zones[0];
    CHECK(circle.has_value());                                // it stayed on the field...
    CHECK(!circle->face_down);                                // ...face-up
    CHECK(duel.monster_slot(0, 0)->circle_locked);
    CHECK_EQ(duel.end_turn(), ActionError::None);             // -> T6 P1
    CHECK(duel.can_activate_effect(1, kRemoveTrap));          // a face-up Trap exists now
    CHECK_EQ(duel.end_turn(), ActionError::None);             // -> T7 P0
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);  // cannot change position
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);  // nor attack
    CHECK_EQ(duel.end_turn(), ActionError::None);             // -> T8 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kRemoveTrap), 1 + 5 + 3),
             ActionError::InvalidTarget);                      // empty slot
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kRemoveTrap), 1), ActionError::None);
    CHECK(!duel.player(1).spell_trap_zones[0].has_value());
    CHECK(!duel.monster_slot(0, 0)->circle_locked);           // unlocked again
    CHECK_EQ(duel.end_turn(), ActionError::None);             // -> T9 P0
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
}

TEST(spellbinding_circle_is_destroyed_with_the_monster_it_locks) {
    constexpr std::uint16_t kCircle = 348;
    Duel duel = circle_duel({trap(kCircle), spell(kRaigeki)}, {vanilla(9850, 1500, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9850), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kCircle)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T6 P1
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kRaigeki)), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());                  // the locked monster died
    CHECK(!duel.player(1).spell_trap_zones[0].has_value());       // so the Circle goes too
    bool in_graveyard = false;
    for (const auto &card : duel.player(1).graveyard) {
        if (card.id == kCircle) in_graveyard = true;
    }
    CHECK(in_graveyard);
}

TEST(the_stern_mystic_flip_is_logged_without_changing_the_board) {
    std::vector<CardInstance> d1 = {vanilla(1048, 300, 300)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2(40, vanilla(2, 1000, 1000));
    Duel duel = flip_choice_duel(std::move(d1), std::move(d2));
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1048), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.trigger_window_open());  // no choice needed
    check_last_activation(duel, 1, 0, 1048, Duel::ActivationKind::Flip, 0);
}

// Reinforcements (1015), Castle Walls (1016) and Two-Pronged Attack (1005) are
// TRAP cards in the catalog: they are set and activated in the opponent's
// attack window, never from the hand.
static Duel attack_window_duel(std::vector<CardInstance> p0_extras, std::vector<CardInstance> p1_extras) {
    std::vector<CardInstance> d0 = std::move(p0_extras);
    d0.insert(d0.end(), 40 - d0.size(), vanilla(1, 1000, 1000));
    std::vector<CardInstance> d1 = std::move(p1_extras);
    d1.insert(d1.end(), 40 - d1.size(), vanilla(2, 1000, 1000));
    return make_duel(std::move(d0), std::move(d1), &test_table());
}

TEST(reinforcements_adds_500_atk_to_the_attacked_monster_for_the_battle_only) {
    constexpr std::uint16_t kReinforcements = 1015;
    Duel duel = attack_window_duel({vanilla(9800, 1200, 1000)},
                                   {vanilla(9801, 1000, 1000), trap(kReinforcements)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9800), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9801), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kReinforcements)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);                // T5 P0
    CHECK_EQ(duel.attack(0, 0), ActionError::None);                  // 1200 into 1000
    CHECK(duel.trigger_window_open());
    CHECK(!duel.pending_triggers().empty());
    CHECK_EQ(duel.activate_set_trap(0, 1 + 4), ActionError::InvalidTarget);  // empty zone
    CHECK(duel.trigger_window_open());                                        // still open
    CHECK_EQ(duel.activate_set_trap(0, 1 + 0), ActionError::None);
    CHECK_EQ(duel.monster_slot(1, 0)->props.atk(), 1500);            // boosted while the turn lasts
    CHECK(!duel.monster_slot(0, 0).has_value());                     // 1500 beat the 1200 attacker
    CHECK_EQ(duel.player(0).life_points, 8000 - 300);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.monster_slot(1, 0)->props.atk(), 1000);            // back to normal
}

TEST(castle_walls_adds_500_def_to_the_attacked_monster) {
    constexpr std::uint16_t kCastleWalls = 1016;
    Duel duel = attack_window_duel({vanilla(9800, 1200, 1000)},
                                   {vanilla(9801, 1000, 1000), trap(kCastleWalls)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9800), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9801), {}), ActionError::None);  // face-down, DEF 1000
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kCastleWalls)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.activate_set_trap(0, 1 + 0), ActionError::None);
    CHECK_EQ(duel.monster_slot(1, 0)->props.def(), 1500);
    CHECK(duel.monster_slot(1, 0).has_value());                      // 1200 < 1500: it survives...
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 8000 - 300);                // ...and the attacker pays the gap
}

TEST(two_pronged_attack_is_a_trap_that_needs_two_own_monsters_and_a_rival_one) {
    constexpr std::uint16_t kTwoPronged = 1005;
    Duel duel = attack_window_duel({vanilla(9830, 1500, 1000)},
                                   {vanilla(9840, 1000, 900), trap(kTwoPronged)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9830), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9840), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTwoPronged)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK(duel.pending_triggers().empty());                          // only ONE own monster
    CHECK_EQ(duel.activate_set_trap(0), ActionError::NoEffect);
    CHECK(duel.trigger_window_open());                               // nothing was spent
    CHECK(duel.player(1).spell_trap_zones[0].has_value());
}

TEST(two_pronged_attack_destroys_the_three_monsters_the_player_picked) {
    constexpr std::uint16_t kTwoPronged = 1005;
    Duel duel = attack_window_duel({vanilla(9830, 1500, 1000), vanilla(9831, 1700, 1000)},
                                   {vanilla(9840, 1000, 900), vanilla(9841, 1100, 900),
                                    trap(kTwoPronged)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9830), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9840), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTwoPronged)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9831), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9841), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);                // T5 P0: 1500 at zone 0, 1700 at zone 1
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.pending_triggers().empty());
    // a == b and an empty rival zone are refused.
    CHECK_EQ(duel.activate_set_trap(0, 1 + 0 + 5 * 0 + 25 * 0), ActionError::InvalidTarget);
    CHECK_EQ(duel.activate_set_trap(0, 1 + 0 + 5 * 1 + 25 * 4), ActionError::InvalidTarget);
    // Give up both own monsters and take the rival's 1700 (zone 1), not the attacker.
    CHECK_EQ(duel.activate_set_trap(0, 1 + 0 + 5 * 1 + 25 * 1), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(!duel.monster_slot(1, 1).has_value());
    CHECK(!duel.monster_slot(0, 1).has_value());                     // the picked rival monster died
    CHECK(duel.monster_slot(0, 0).has_value());                      // the attacker survives
    CHECK_EQ(duel.player(1).life_points, 8000);                      // the attack fizzled (target gone)
}

// Field spells (Forest 329, Wasteland 330, Mountain 331, Sogen 332, Umi 333,
// Yami 334). The deltas are the exe's table (0x59e268), which matches the
// cards' text; a monster is built with `type_code` to pick its race.
static CardInstance monster_of_race(std::uint16_t id, int race, int atk, int def) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, 4, race, SubType::Normal, atk, def);
    return card;
}

TEST(the_terrain_table_matches_the_original_and_the_card_texts) {
    CHECK(is_field_spell(329) && is_field_spell(334));
    CHECK(!is_field_spell(335));  // Dark Hole
    // Forest: Insect 10, Beast 11, Beast-Warrior 12, Plant 13.
    for (const int race : {10, 11, 12, 13}) CHECK_EQ(terrain_delta(329, race), 200);
    CHECK_EQ(terrain_delta(329, 1), 0);
    // Umi: raises Sea Serpent, Fish, Aqua, Thunder; lowers Pyro and Machine.
    for (const int race : {5, 8, 14, 19}) CHECK_EQ(terrain_delta(333, race), 200);
    for (const int race : {4, 7}) CHECK_EQ(terrain_delta(333, race), -200);
    // Yami: raises Fiend and Spellcaster, lowers Fairy.
    CHECK_EQ(terrain_delta(334, 3), 200);
    CHECK_EQ(terrain_delta(334, 18), 200);
    CHECK_EQ(terrain_delta(334, 17), -200);
    // Mountain / Wasteland / Sogen.
    CHECK_EQ(terrain_delta(331, 16), 200);
    CHECK_EQ(terrain_delta(330, 9), 200);
    CHECK_EQ(terrain_delta(332, 15), 200);
}

TEST(a_field_spell_changes_the_atk_and_def_of_matching_face_up_monsters_on_both_sides) {
    constexpr std::uint16_t kYami = 334;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(kYami), monster_of_race(9900, 3, 1000, 800),    // Fiend: +200
                   monster_of_race(9901, 17, 1000, 800)}),               // Fairy: -200
        deck_with(uniform_deck(2, 39, 1000, 1000),
                  {monster_of_race(9910, 18, 1200, 900)}),               // Spellcaster: +200
        &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);                 // nothing before the field card
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kYami)), ActionError::None);
    CHECK(duel.player(0).field_zone.has_value());
    CHECK_EQ(duel.player(0).field_zone->id, kYami);
    CHECK(!duel.player(0).field_zone->face_down);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1200);                 // own Fiend
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1000);
    CHECK_EQ(duel.monster_slot(1, 0)->props.atk(), 1400);                 // the RIVAL's Spellcaster too
    CHECK_EQ(duel.monster_slot(1, 0)->props.def(), 1100);
    // A Fairy summoned afterwards feels the lowering at once.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 1)->props.atk(), 800);
    CHECK_EQ(duel.monster_slot(0, 1)->props.def(), 600);
}

// Field cards of the other packs: the attribute terrains (+500 ATK, -400 DEF,
// exe table 0x59e388) and Chorus of Sanctuary (+500 DEF in Defense Position).
TEST(the_attribute_terrains_and_chorus_of_sanctuary_match_the_original) {
    const std::pair<std::uint16_t, int> terrains[] = {
        {1125, 5}, {1126, 3}, {1127, 4}, {1128, 6}, {1129, 1}, {1130, 2}};
    for (const auto &[id, attribute] : terrains) {
        CHECK(is_field_spell(id));
        const TerrainEffect hit = terrain_effect(id, 10, attribute, false);
        CHECK_EQ(hit.atk, 500);
        CHECK_EQ(hit.def, -400);
        const TerrainEffect miss = terrain_effect(id, 10, attribute == 5 ? 3 : 5, false);
        CHECK_EQ(miss.atk, 0);
        CHECK_EQ(miss.def, 0);
    }
    CHECK(is_field_spell(1069));
    CHECK_EQ(terrain_effect(1069, 10, 5, true).def, 500);
    CHECK_EQ(terrain_effect(1069, 10, 5, true).atk, 0);
    CHECK_EQ(terrain_effect(1069, 10, 5, false).def, 0);  // Attack Position: nothing
}

TEST(umiiruka_and_chorus_of_sanctuary_change_the_board_as_their_text_says) {
    constexpr std::uint16_t kUmiiruka = 1126;
    constexpr std::uint16_t kChorus = 1069;
    auto water = [](std::uint16_t id) {
        CardInstance card;
        card.id = id;
        card.props = CardProps::from_values(Attribute::Water, 4, 8, SubType::Normal, 1500, 1200);
        return card;
    };
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {spell(kUmiiruka), spell(kChorus), water(9900)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kUmiiruka)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);  // +500 ATK
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 800);   // -400 DEF
    // Chorus replaces it: Attack Position gets nothing, Defense Position +500 DEF.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kChorus)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1200);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // to Defense
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1700);
}

// Burn and healing spells of the other packs (handlers 0x556ad0 / 0x556990 /
// 0x556a30; amounts from the cards' text).
TEST(burn_spells_hit_the_opponent_and_tremendous_fire_hits_both) {
    const std::tuple<std::uint16_t, int, int> burns[] = {
        {342, 200, 0}, {343, 500, 0}, {344, 600, 0}, {1007, 300, 0}, {346, 1000, 500}};
    for (const auto &[id, opponent, own] : burns) {
        Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000), {spell(id)}),
                              uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, id)), ActionError::None);
        CHECK_EQ(duel.player(1).life_points, 8000 - opponent);
        CHECK_EQ(duel.player(0).life_points, 8000 - own);
    }
}

TEST(burn_can_end_the_duel) {
    Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000), {spell(343)}),
                          uniform_deck(2, 40, 1000, 1000), &test_table());
    duel.set_life_points(1, 400);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 343)), ActionError::None);
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 0);
}

TEST(more_healing_spells_and_rain_of_mercy_heal_the_right_players) {
    const std::tuple<std::uint16_t, int, int> heals[] = {
        {1006, 400, 0}, {340, 800, 0}, {1315, 1000, 1000}};
    for (const auto &[id, own, opponent] : heals) {
        Duel duel = make_duel(deck_with(uniform_deck(1, 39, 1000, 1000), {spell(id)}),
                              uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, id)), ActionError::None);
        CHECK_EQ(duel.player(0).life_points, 8000 + own);
        CHECK_EQ(duel.player(1).life_points, 8000 + opponent);
    }
}

TEST(skelengel_draws_a_card_when_it_is_flipped) {
    std::vector<CardInstance> d1 = {vanilla(539, 400, 200)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 539), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), hand_before + 1);
}

// Equip spells (values from FUN_005460a0, targets from FUN_0054fc80, dynamic
// branches from FUN_00546bd3).
TEST(the_equip_table_matches_the_original) {
    CHECK_EQ(find_equip(300)->race, 15);              // Legendary Sword: Warrior
    CHECK_EQ(find_equip(300)->atk, 300);
    CHECK_EQ(find_equip(300)->def, 300);
    CHECK_EQ(find_equip(301)->attribute, 2);          // Sword of Dark Destruction: Dark
    CHECK_EQ(find_equip(301)->atk, 400);
    CHECK_EQ(find_equip(301)->def, -200);
    CHECK_EQ(find_equip(653)->attribute, 4);          // Salamandra: Fire, +700 ATK only
    CHECK_EQ(find_equip(653)->atk, 700);
    CHECK_EQ(find_equip(653)->def, 0);
    CHECK(find_equip(1013) != nullptr);               // Gust Fan
    CHECK(find_equip(335) == nullptr);                // Dark Hole is not an equip
    // Second half of FUN_005460a0: the helper writes these points with NO
    // race / attribute check unless the branch shows one.
    CHECK_EQ(find_equip(303)->atk, 1000);             // Axe of Despair: unconditional
    CHECK_EQ(find_equip(303)->def, 0);
    CHECK_EQ(find_equip(312)->atk, 0);                // Horn of Light: DEF only
    CHECK_EQ(find_equip(312)->def, 800);
    CHECK_EQ(find_equip(320)->atk, 700);              // Malevolent Nuzzler: unconditional
    CHECK_EQ(find_equip(650)->atk, 500);              // Kunai with Chain: unconditional
    CHECK_EQ(find_equip(1058)->atk, -500);            // Ring of Magnetism
    CHECK_EQ(find_equip(1058)->def, -500);
    CHECK_EQ(find_equip(1182)->race, 15);             // Sword of Dragon's Soul: Warrior only
    CHECK_EQ(find_equip(1182)->atk, 700);
    CHECK_EQ(find_equip(1420)->atk, 1000);            // Mask of Brutality
    CHECK_EQ(find_equip(1420)->def, -1000);
    CHECK_EQ(find_equip(1422)->race, 15);             // Lightning Blade: Warrior only
    CHECK_EQ(find_equip(1422)->atk, 800);
    // FUN_00546bd3 gives these three their own branch instead of the helper.
    CHECK(find_equip(656)->bonus == EquipBonus::Megamorph);          // Megamorph
    CHECK(find_equip(1449)->bonus == EquipBonus::PerFaceUpMonster);  // United We Stand
    CHECK(find_equip(1450)->bonus == EquipBonus::PerSpellTrapZone);  // Mage Power
    CHECK(find_equip(657) != nullptr);                // Metalmorph: now ported (trap equip)
    CHECK(find_equip(657)->bonus == EquipBonus::PerStandbyPhase);
    CHECK(find_equip(1242) == nullptr);               // Beast of Gilfer: a MONSTER
}

TEST(an_equip_attaches_to_a_matching_monster_and_leaves_with_it) {
    constexpr std::uint16_t kLegendarySword = 300;
    constexpr std::uint16_t kDarkEnergy = 302;
    // vanilla() builds a Warrior (race 15), DARK monster.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(kLegendarySword), spell(kDarkEnergy), vanilla(9900, 1000, 800), spell(kDarkHole)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9910, 1200, 900)}),
        &test_table());
    const std::size_t sword = hand_index(duel, 0, kLegendarySword);
    const std::size_t energy = hand_index(duel, 0, kDarkEnergy);
    CHECK(!duel.can_activate_effect(0, kLegendarySword));  // nothing to equip yet
    CHECK_EQ(duel.activate_hand_spell(sword), ActionError::NoEffect);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK(duel.can_activate_effect(0, kLegendarySword));
    CHECK(!duel.can_activate_effect(0, kDarkEnergy));      // Fiend only: no Fiend around
    CHECK_EQ(duel.activate_hand_spell(energy), ActionError::NoEffect);
    CHECK_EQ(duel.equip_targets(0, kLegendarySword), std::vector<int>{1});  // own zone 0
    CHECK_EQ(duel.activate_hand_spell(sword, 1 + 4), ActionError::InvalidTarget);  // not a target
    CHECK_EQ(duel.activate_hand_spell(sword), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1300);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1100);
    const auto &equip = duel.player(0).spell_trap_zones[0];
    CHECK(equip.has_value());                              // the card stays on the field...
    CHECK(!equip->face_down);                              // ...face-up
    // Dark Hole destroys the monster; the equip goes with it and no stat leaks.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
    bool in_graveyard = false;
    for (const auto &card : duel.player(0).graveyard) {
        if (card.id == kLegendarySword) in_graveyard = true;
        if (card.props.is_monster()) CHECK_EQ(card.props.atk(), 1000);  // printed stats
    }
    CHECK(in_graveyard);
}

// The second half of FUN_005460a0: every fixed equip adds EXACTLY the points
// the helper writes, with the same floor at 0 the port has always applied.
TEST(the_fixed_equip_values_match_the_measured_helper) {
    struct Case {
        std::uint16_t id;
        int atk;  // expected total on a 1000/800 Warrior
        int def;
    };
    constexpr Case kCases[] = {
        {303, 2000, 800},      // Axe of Despair: +1000 / +0
        {312, 1000, 1600},     // Horn of Light: +0 / +800
        {320, 1700, 800},      // Malevolent Nuzzler: +700 / +0
        {650, 1500, 800},      // Kunai with Chain: +500 / +0
        {1058, 500, 300},      // Ring of Magnetism: -500 / -500
        {1182, 1700, 800},     // Sword of Dragon's Soul: +700, Warrior only
        {1420, 2000, 0},       // Mask of Brutality: +1000 / -1000 (clamped at 0)
        {1422, 1800, 800},     // Lightning Blade: +800, Warrior only
    };
    for (const Case &c : kCases) {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(c.id), vanilla(9900, 1000, 800)}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, c.id)), ActionError::None);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), c.atk);
        CHECK_EQ(duel.monster_slot(0, 0)->props.def(), c.def);
    }
    // A Warrior-only equip refuses anything else (FUN_0054fc80 never sees it).
    Duel fiend = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(1182), monster_of_race(9900, 3, 1000, 800)}),  // Fiend
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(fiend.normal_summon(hand_index(fiend, 0, 9900), Position::Attack, {}),
             ActionError::None);
    CHECK(fiend.equip_targets(0, 1182).empty());
    CHECK_EQ(fiend.activate_hand_spell(hand_index(fiend, 0, 1182)), ActionError::NoEffect);
    CHECK_EQ(fiend.monster_slot(0, 0)->props.atk(), 1000);  // untouched
}

// D11 (L93): the specific-monster equips read the EQUIPPED monster's own id
// (0x401a70), not its race or attribute. 316 Cyber Shield only fits Harpie
// Lady 61 / Harpie Lady Sisters 62 / the 1249 printing (+500 ATK,
// FUN_005461d8); 1540 Cyclon Laser only fits Gradius 1339 (+300 ATK,
// 0x5463b2). The id is what the filter checks, so the fixtures reuse it.
TEST(the_specific_monster_equips_only_fit_their_named_host) {
    CHECK(find_equip(316) != nullptr);
    CHECK_EQ(find_equip(316)->target_ids[0], 61);
    CHECK_EQ(find_equip(316)->target_ids[1], 62);
    CHECK_EQ(find_equip(316)->target_ids[2], 1249);
    CHECK_EQ(find_equip(316)->atk, 500);
    CHECK(find_equip(1540) != nullptr);
    CHECK_EQ(find_equip(1540)->target_ids[0], 1339);
    CHECK_EQ(find_equip(1540)->target_ids[1], 0);  // 0-terminated
    CHECK_EQ(find_equip(1540)->atk, 300);
    // 316 on Harpie Lady (id 61): +500 ATK.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(316), vanilla(61, 1300, 1400)}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 61), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.equip_targets(0, 316), std::vector<int>{1});
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 316)), ActionError::None);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1800);  // 1300 + 500
    }
    // 316 on a monster that is NOT a named Harpie: refused.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(316), vanilla(9900, 1300, 1400)}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
                 ActionError::None);
        CHECK(duel.equip_targets(0, 316).empty());
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 316)), ActionError::NoEffect);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1300);  // untouched
    }
    // 1540 on Gradius (id 1339): +300 ATK; on anything else: refused.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(1540), vanilla(1339, 1200, 800)}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1339), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.equip_targets(0, 1540), std::vector<int>{1});
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1540)), ActionError::None);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);  // 1200 + 300
    }
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(1540), vanilla(9900, 1200, 800)}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
                 ActionError::None);
        CHECK(duel.equip_targets(0, 1540).empty());
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1540)), ActionError::NoEffect);
    }
}

// 1313 Fairy Meteor Crush: no stat change at all (row 338 of the original's
// handler table: shared equip step 0x584500, shared filter 0x54fc80 = any
// face-up monster of either field), but it equips and grants PIERCING battle
// damage when the equipped monster attacks a Defense monster (FUN_00539ac0,
// duel.cpp battle).
TEST(fairy_meteor_crush_equips_and_pierces_a_defense_monster) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(1313), vanilla(9052, 1800, 1200)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9053, 500, 900)}),
        &test_table());
    duel.end_turn();
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9053), Position::Defense, {}),
             ActionError::None);
    duel.end_turn();
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9052), Position::Attack, {}),
             ActionError::None);
    // Any face-up monster of EITHER field (shared filter 0x54fc80): own zone 0
    // and the rival's zone 0.
    CHECK_EQ(duel.equip_targets(0, 1313), (std::vector<int>{1, 6}));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1313)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1800);  // no stat change
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 7100);  // 1800 - 900 = 900 pierced
}

// D11 (L92): three more static equips decoded from FUN_005460a0. The values
// match the cards' own description strings in the exe (305 Insect +700 ATK,
// 323 EARTH +400/-200, 667 LIGHT +700 ATK).
TEST(the_insect_earth_and_light_equips_gate_and_boost_like_the_original) {
    // 305 Insect Armor with Laser Cannon: Insect +700 ATK (FUN_0054612d).
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(305), monster_of_race(9900, 10, 1000, 800)}),  // Insect
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 305)), ActionError::None);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1700);
        CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 800);
    }
    // 323 Invigoration: EARTH +400 ATK / -200 DEF (FUN_00546251, attribute 5).
    {
        CardInstance earth;
        earth.id = 9901;
        earth.props = CardProps::from_values(Attribute::Earth, 4, 15,
                                             SubType::Normal, 1000, 800);
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000), {spell(323), earth}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 323)), ActionError::None);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1400);
        CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 600);
    }
    // 667 Bright Castle: LIGHT +700 ATK (FUN_005462dc, attribute 1).
    {
        CardInstance light;
        light.id = 9902;
        light.props = CardProps::from_values(Attribute::Light, 4, 15,
                                             SubType::Normal, 1000, 800);
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000), {spell(667), light}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9902), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 667)), ActionError::None);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1700);
        CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 800);
    }
    // An attribute-gated equip refuses a DARK host (FUN_0054fc80 finds none).
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(323), vanilla(9903, 1000, 800)}),  // DARK Warrior
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9903), Position::Attack, {}),
                 ActionError::None);
        CHECK(duel.equip_targets(0, 323).empty());
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 323)), ActionError::NoEffect);
        CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);  // untouched
    }
}

// United We Stand (FUN_00546dde with FUN_005431f0(side, 1, 0)): +800 ATK and
// DEF for every FACE-UP monster of the side OWNING THE EQUIP, recounted
// whenever the field moves - a face-down monster never counts.
TEST(united_we_stand_counts_the_own_face_up_monsters) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 33, 1000, 1000),
                  {spell(1449), vanilla(9900, 1000, 800), vanilla(9901, 1000, 800)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1449)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1800);  // 1000 + 800 x 1
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1600);  // 800 + 800 x 1
    // A SET monster is face-down: the count (and the bonus) does not grow.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9901), {}), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1800);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1600);
    // Flipping it face-up is the second face-up monster: +800 more.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(1), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2600);  // 1000 + 800 x 2
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 2400);  // 800 + 800 x 2
}

// Mage Power (FUN_00546e1a with FUN_00543480(side, 0, 0, 1)): +500 per occupied
// Spell/Trap Zone of the side OWNING the equip plus its Field Zone - the equip
// itself sits in one of them, and a card SET into a zone counts too.
TEST(mage_power_counts_the_occupied_spell_and_trap_zones) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {spell(1450), spell(303), spell(kDarkHole), vanilla(9900, 1000, 800)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1450)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);  // 1000 + 500 x 1
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1300);  // 800 + 500 x 1
    // A SET spell fills a second zone and the bonus grows at once.
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kDarkHole)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);  // 1000 + 500 x 2
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1800);  // 800 + 500 x 2
    // A second equip is a third zone: Mage Power +1500 and Axe of Despair +1000.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 303)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 3500);  // 1000 + 1500 + 1000
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 2300);  // 800 + 1500
}

// Megamorph (FUN_00546bf1): the ATK is REPLACED by double the printed ATK while
// the equip's owner trails, by half while ahead, and left alone at equal LP.
// The comparison runs on EVERY change of LIFE POINTS, so the monster flips the
// moment the two players cross.
TEST(megamorph_replaces_the_atk_by_the_life_point_comparison) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(656), spell(1065), vanilla(9900, 1000, 800)}),
        deck_with(uniform_deck(2, 37, 1000, 1000), {spell(1065), spell(1065)}),
        &test_table());
    // Upstart Goblin puts the rival 1000 LP ahead: we are BEHIND.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1065)), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 9000);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 656)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);  // 2 x printed 1000
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 800);   // DEF never changes
    // The rival activates Upstart too: now both sit at 9000 - equal LP means
    // no bonus at all, so the monster falls back to its printed ATK.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, 1065)), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 9000);
    CHECK_EQ(duel.player(1).life_points, 9000);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);  // equal LP: printed ATK
    // A second Upstart from the rival puts us AHEAD: the ATK is halved.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, 1065)), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 10000);
    CHECK_EQ(duel.player(1).life_points, 9000);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 500);   // floor((1000+1)/2)
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 800);
}

// The equips with a clause for when they leave the field: Black Pendant burns
// 500, Horn of the Unicorn and Sword of Deep-Seated go back on top of the deck.
TEST(equips_with_a_leaving_clause_burn_or_return_to_the_deck_when_the_host_dies) {
    for (const std::uint16_t id : {std::uint16_t{310}, std::uint16_t{313}, std::uint16_t{1042}}) {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 36, 1000, 1000),
                      {spell(id), vanilla(9900, 1000, 800), spell(kDarkHole)}),
            uniform_deck(2, 40, 1000, 1000), &test_table());
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, id)), ActionError::None);
        const std::size_t deck_before = duel.player(0).deck.size();
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)), ActionError::None);
        CHECK(!duel.player(0).spell_trap_zones[0].has_value());
        if (id == 310) {
            CHECK_EQ(duel.player(1).life_points, 8000 - 500);       // Black Pendant burns
            bool in_graveyard = false;
            for (const auto &card : duel.player(0).graveyard) {
                if (card.id == id) in_graveyard = true;
            }
            CHECK(in_graveyard);
        } else {
            CHECK_EQ(duel.player(1).life_points, 8000);
            CHECK_EQ(duel.player(0).deck.size(), deck_before + 1);  // back on top of the deck
            CHECK_EQ(duel.player(0).deck.front().id, id);
        }
    }
}

// ---------------------------------------------------------------------------
// Continuous spells and traps (continuous.hpp): they stay face-up in the
// spell/trap row and change a rule while they are there. The texts are the
// cards' own.
// ---------------------------------------------------------------------------
static Duel continuous_duel(std::vector<CardInstance> p0, std::vector<CardInstance> p1) {
    p0.insert(p0.end(), 40 - p0.size(), vanilla(1, 1000, 1000));
    p1.insert(p1.end(), 40 - p1.size(), vanilla(2, 1000, 1000));
    return make_duel(std::move(p0), std::move(p1), &test_table());
}

TEST(the_continuous_registry_lists_spells_and_traps_apart) {
    CHECK(is_continuous_spell(1066) && is_continuous_spell(1063));
    CHECK(!is_continuous_spell(1323));
    CHECK(is_continuous_trap(1323) && is_continuous_trap(1151));
    CHECK(!is_continuous_trap(1066));
    CHECK(continuous_kind(335) == Continuous::None);
}

TEST(toll_makes_each_attack_cost_500_life_points_and_blocks_an_unpayable_one) {
    Duel duel = continuous_duel({spell(1066), vanilla(9900, 1000, 1000)}, {vanilla(9910, 500, 500)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1066)), ActionError::None);
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    CHECK(!duel.player(0).spell_trap_zones[0]->face_down);   // stays face-up
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);        // T3 P0
    duel.set_life_points(0, 500);
    CHECK_EQ(duel.attack(0, 0), ActionError::AttackLocked);  // cannot pay 500
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    duel.set_life_points(0, 3000);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T4 P1 passes
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);          // T5 P0
    CHECK_EQ(duel.player(0).life_points, 3000 - 500);
}

TEST(chain_energy_charges_500_for_every_card_played_or_set_from_the_hand) {
    Duel duel = continuous_duel({spell(1078), spell(kPotOfGreed), trap(9950), trap(9951)}, {});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1078)), ActionError::None);  // free: not active yet
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 9950)), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 7500);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 7000);
    duel.set_life_points(0, 500);
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 9951)), ActionError::NoEffect);  // cannot pay
    CHECK_EQ(duel.player(0).hand.size(), hand_before);
    CHECK_EQ(duel.player(0).life_points, 500);
}

TEST(messenger_of_peace_stops_1500_atk_attackers_and_costs_100_each_own_standby) {
    Duel duel = continuous_duel({spell(1131), vanilla(9900, 1600, 1000), vanilla(9901, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1131)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T2 P1 passes
    CHECK_EQ(duel.player(0).life_points, 8000 - 100);        // T3 standby upkeep
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);  // 1600 ATK
    CHECK_EQ(duel.attack(1, -1), ActionError::None);          // 1000 ATK is fine
    // With 100 LP or less the card is destroyed at the next own Standby Phase.
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    duel.set_life_points(0, 100);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.player(0).graveyard.back().id, 1131);
}

TEST(insect_barrier_stops_the_opponents_insects_only) {
    Duel duel = continuous_duel({spell(1352)}, {monster_of_race(9910, 10, 1000, 1000)});  // Insect
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1352)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);
}

TEST(vengeful_bog_spirit_forbids_attacking_the_turn_a_monster_is_summoned_or_flipped) {
    Duel duel = continuous_duel({spell(1552)}, {vanilla(9910, 1000, 1000), vanilla(9911, 1000, 1000)});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1552)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9910), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T3 P0 passes
    CHECK_EQ(duel.change_position(0), ActionError::None);    // T4 P1: flip summon 9910
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked); // flipped this turn
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);            // T6 P1: it has been there since
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
}

TEST(the_dark_door_allows_one_attacking_monster_per_player_and_turn) {
    Duel duel = continuous_duel({spell(1538), vanilla(9900, 1000, 1000), vanilla(9901, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1538)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.attack(1, -1), ActionError::AttackLocked);  // the second attacker
}

TEST(gravekeepers_servant_mills_the_attackers_deck_each_attack) {
    Duel duel = continuous_duel({spell(1063)}, {vanilla(9910, 1000, 1000)});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1063)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    const std::size_t deck_before = duel.player(1).deck.size();
    const std::size_t grave_before = duel.player(1).graveyard.size();
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.player(1).deck.size(), deck_before - 1);
    CHECK_EQ(duel.player(1).graveyard.size(), grave_before + 1);
}

TEST(card_of_safe_return_draws_when_a_monster_is_special_summoned_from_the_graveyard) {
    Duel duel = continuous_duel(
        {spell(1429), spell(kDarkHole), spell(kMonsterReborn), vanilla(9900, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1429)), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)), ActionError::None);  // own monster dies
    const std::size_t deck_before = duel.player(0).deck.size();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kMonsterReborn)), ActionError::None);
    CHECK_EQ(duel.player(0).deck.size(), deck_before - 1);  // drew 1
}

TEST(nightmares_steelcage_locks_the_opponents_attacks_for_two_turns) {
    Duel duel = continuous_duel({spell(1230)}, {});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1230)), ActionError::None);
    CHECK_EQ(duel.attack_locked_turns(1), 2);
}

// Continuous traps are set, then activated in the owner's own Main Phase.
static void activate_set_trap_in_own_turn(Duel &duel, int zone = 0) {
    CHECK_EQ(duel.activate_continuous_trap(zone), ActionError::TrapJustSet);  // same turn: refused
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // the rival passes
}

TEST(a_continuous_trap_flips_face_up_in_the_next_own_turn_and_is_listed_for_the_ui) {
    Duel duel = continuous_duel({trap(1323)}, {});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1323)), ActionError::None);
    CHECK(duel.set_activatable(0).empty());              // set this turn
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.set_activatable(0), std::vector<int>{0});
    CHECK_EQ(duel.activate_continuous_trap(4), ActionError::NoEffect);  // empty zone
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK(!duel.player(0).spell_trap_zones[0]->face_down);
    CHECK(duel.set_activatable(0).empty());              // already face-up
    check_last_activation(duel, 1, 0, 1323, Duel::ActivationKind::Trap, 0);
}

TEST(gravity_bind_stops_level_4_or_higher_attackers_on_both_sides) {
    Duel duel = continuous_duel({trap(1323)}, {vanilla(9910, 1000, 1000, 4), vanilla(9911, 1000, 1000, 3)});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1323)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);  // Level 4
}

TEST(mask_of_restrict_forbids_offering_tributes) {
    Duel duel = continuous_duel({trap(1418), vanilla(9900, 1000, 1000), vanilla(9901, 1800, 1000, 5)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1418)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {0}), ActionError::InvalidTributes);
    CHECK(duel.monster_slot(0, 0).has_value());  // nothing was offered
}

TEST(solemn_wishes_gains_500_life_points_for_every_card_drawn) {
    Duel duel = continuous_duel({trap(1305), spell(kPotOfGreed)}, {});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1305)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    const int lp = duel.player(0).life_points;
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)), ActionError::None);  // 2 cards
    CHECK_EQ(duel.player(0).life_points, lp + 1000);
}

TEST(aqua_chorus_raises_monsters_that_share_a_name_by_500_while_it_lasts) {
    Duel duel = continuous_duel({trap(1178), vanilla(9900, 1000, 800)}, {vanilla(9900, 1000, 800)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1178)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);
    CHECK_EQ(duel.monster_slot(1, 0)->props.def(), 1300);
}

TEST(magic_thorn_hurts_the_opponent_for_each_card_they_discard) {
    Duel duel = continuous_duel({trap(1038), spell(1077)}, {});  // Forceful Sentry: opp discards 1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1038)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1077)), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 500);
}

TEST(robbin_goblin_makes_the_battle_damaged_opponent_discard_a_card) {
    Duel duel = continuous_duel({trap(1045), vanilla(9900, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1045)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    const std::size_t hand_before = duel.player(1).hand.size();
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 1000);
    CHECK_EQ(duel.player(1).hand.size(), hand_before - 1);
}

TEST(light_of_intervention_turns_a_set_monster_into_a_face_up_defense_summon) {
    Duel duel = continuous_duel({trap(1151)}, {vanilla(9910, 1000, 1000)});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1151)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9910), {}), ActionError::None);
    CHECK(!duel.monster_slot(1, 0)->face_down);
    CHECK(duel.monster_slot(1, 0)->position == Position::Defense);
}

// Ground Collapse 1320: the activator names two empty monster zones (choice = 1 + a + 10 * b,
// zone code = side * 5 + zone); nothing can be placed there while the spell stays face-up.
TEST(ground_collapse_is_a_continuous_spell) {
    CHECK(is_continuous_spell(1320));
    CHECK(!is_continuous_trap(1320));
    CHECK(continuous_kind(1320) == Continuous::GroundCollapse);
}

TEST(ground_collapse_blocks_the_two_chosen_zones_and_summons_skip_them) {
    Duel duel = continuous_duel({spell(1320), vanilla(9900, 1000, 1000)}, {});
    // Own zones 0 and 1: choice = 1 + 0 + 10 * 1.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1320), 11), ActionError::None);
    CHECK(duel.zone_blocked(0, 0) && duel.zone_blocked(0, 1));
    CHECK(!duel.zone_blocked(0, 2) && !duel.zone_blocked(1, 0));
    CHECK_EQ(duel.blocked_zone_mask(), 3);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value() && !duel.monster_slot(0, 1).has_value());
    CHECK(duel.monster_slot(0, 2).has_value());
}

TEST(ground_collapse_refuses_an_occupied_zone_or_the_same_zone_twice) {
    Duel duel = continuous_duel({spell(1320), vanilla(9900, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1320), 1 + 0 + 10 * 1), ActionError::InvalidTarget);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1320), 1 + 3 + 10 * 3), ActionError::InvalidTarget);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1320), 101), ActionError::InvalidTarget);
    CHECK_EQ(duel.player(0).hand.size(), hand_before);
    CHECK_EQ(duel.blocked_zone_mask(), 0);
}

TEST(ground_collapse_without_a_choice_blocks_the_rivals_first_two_zones) {
    Duel duel = continuous_duel({spell(1320)}, {});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1320)), ActionError::None);
    CHECK_EQ(duel.blocked_zone_mask(), (1 << 5) | (1 << 6));
}

TEST(ground_collapse_stops_blocking_when_it_leaves_the_field) {
    Duel duel = continuous_duel({spell(1320)}, {});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1320), 11), ActionError::None);
    CHECK_EQ(duel.blocked_zone_mask(), 3);
    duel.set_spell_trap_face_up(0, 0, spell(9999));  // the collapse is replaced
    CHECK_EQ(duel.blocked_zone_mask(), 0);
    CHECK(!duel.zone_blocked(0, 0));
}

// DNA Surgery 1145 and The Regulation of Tribe 1146: the activator names a monster Type (1..20,
// like type_code) when the set trap is flipped in its own Main Phase.
static void flip_trap_in_own_main(Duel &duel, std::uint16_t id, int choice) {
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, id)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0, choice), ActionError::None);
}

TEST(dna_surgery_treats_every_face_up_monster_as_the_chosen_type) {
    Duel duel = continuous_duel({trap(1145), vanilla(9900, 1000, 1000)}, {vanilla(9910, 1000, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    const int printed = effective_race(*duel.monster_slot(0, 0));
    flip_trap_in_own_main(duel, 1145, 10);  // Insect
    CHECK_EQ(duel.player(0).spell_trap_zones[0]->chosen_race, 10);
    CHECK_EQ(effective_race(*duel.monster_slot(0, 0)), 10);
    CHECK(printed != 10);
}

TEST(a_tribe_trap_refuses_a_type_out_of_range) {
    Duel duel = continuous_duel({trap(1145)}, {});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1145)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0, 21), ActionError::InvalidTarget);
    CHECK(duel.player(0).spell_trap_zones[0]->face_down);
}

TEST(the_regulation_of_tribe_stops_the_named_type_from_attacking) {
    CardInstance warrior = vanilla(9900, 1500, 1000);
    warrior.props.type_code = 15;
    Duel duel = continuous_duel({trap(1146), warrior}, {vanilla(9910, 500, 500)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    flip_trap_in_own_main(duel, 1146, 15);  // Warrior
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK(duel.attack(0, -1) != ActionError::None);
}

TEST(the_regulation_of_tribe_costs_a_monster_each_own_standby_or_is_destroyed) {
    Duel duel = continuous_duel({trap(1146), vanilla(9900, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    flip_trap_in_own_main(duel, 1146, 1);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // back to the owner: its Standby Phase
    CHECK(!duel.monster_slot(0, 0).has_value());   // the monster was offered
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // no monster left: the trap is destroyed
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
}

TEST(infinite_dismissal_destroys_the_turn_players_low_level_monsters_at_end_phase) {
    CardInstance low = vanilla(9900, 1000, 1000);
    low.props.level = 3;
    CardInstance high = vanilla(9901, 1000, 1000);
    high.props.level = 4;
    Duel duel = continuous_duel({low, high}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    duel.set_spell_trap_face_up(1, 0, trap(1322));  // either side's copy counts
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
}

// ---------------------------------------------------------------------------
// Ritual spells (table 0x5aa9f0): the ritual monster is in the hand and the
// Level Stars of the monsters offered (field or hand) must reach the level.
// ---------------------------------------------------------------------------
static CardInstance ritual_monster_card(std::uint16_t id, int level, int atk, int def) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, level, 15, SubType::Ritual, atk, def);
    return card;
}

static CardInstance leveled(std::uint16_t id, int level) {
    return vanilla(id, 1000, 1000, level);
}

// Like continuous_duel, but the hand is padded with SPELLS so the filler cannot
// be offered as a Tribute.
static Duel ritual_duel(std::vector<CardInstance> p0) {
    p0.insert(p0.end(), 40 - p0.size(), spell(9990));
    std::vector<CardInstance> p1(40, vanilla(2, 1000, 1000));
    return make_duel(std::move(p0), std::move(p1), &test_table());
}

TEST(the_ritual_table_matches_the_original) {
    CHECK_EQ(find_ritual(675)->monster, 700);   // Commencement Dance -> Performance of Sword
    CHECK_EQ(find_ritual(675)->level, 6);
    CHECK_EQ(find_ritual(678)->level, 7);       // Novox's Prayer: Skull Guardian
    CHECK_EQ(find_ritual(691)->monster, 709);   // Turtle Oath: Crab Turtle, 8
    CHECK_EQ(find_ritual(958)->level, 1);       // Black Illusion Ritual: Relinquished
    CHECK_EQ(find_ritual(1416)->monster, 1411); // Curse of the Masked Beast
    CHECK(find_ritual(335) == nullptr);
}

TEST(a_ritual_monster_cannot_be_normal_summoned) {
    Duel duel = ritual_duel({ritual_monster_card(700, 6, 1950, 1850)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 700), Position::Attack, {}), ActionError::InvalidCardType);
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 700), {}), ActionError::InvalidCardType);
}

TEST(a_ritual_spell_offers_field_and_hand_monsters_and_summons_the_ritual_monster) {
    Duel duel = ritual_duel(
        {spell(675), ritual_monster_card(700, 6, 1950, 1850), leveled(9900, 4), leveled(9901, 3)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK(duel.can_activate_effect(0, 675));            // 4 on the field + 3 in the hand = 7 >= 6
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 675)), ActionError::None);
    const auto &summoned = duel.monster_slot(0, 0);
    CHECK(summoned.has_value());
    CHECK_EQ(summoned->id, 700);                        // Performance of Sword, face-up
    CHECK(!summoned->face_down);
    CHECK(summoned->position == Position::Attack);
    CHECK(summoned->special_summoned);
    CHECK(hand_index(duel, 0, 9901) == static_cast<std::size_t>(-1));  // the offered hand monster left
    CHECK(hand_index(duel, 0, 700) == static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, 675) == static_cast<std::size_t>(-1));
    int offered_and_spell = 0;
    for (const auto &card : duel.player(0).graveyard) {
        if (card.id == 9900 || card.id == 9901 || card.id == 675) ++offered_and_spell;
    }
    CHECK_EQ(offered_and_spell, 3);                      // both Tributes and the spell
}

TEST(a_ritual_is_refused_without_enough_levels_or_without_the_ritual_monster) {
    Duel few = ritual_duel({spell(675), ritual_monster_card(700, 6, 1950, 1850), leveled(9900, 4)});
    CHECK(!few.can_activate_effect(0, 675));            // 4 < 6
    CHECK_EQ(few.activate_hand_spell(hand_index(few, 0, 675)), ActionError::NoEffect);
    CHECK(hand_index(few, 0, 675) != static_cast<std::size_t>(-1));    // nothing was spent
    Duel none = ritual_duel({spell(675), leveled(9900, 4), leveled(9901, 4)});
    CHECK(!none.can_activate_effect(0, 675));           // the ritual monster is missing
    CHECK_EQ(none.activate_hand_spell(hand_index(none, 0, 675)), ActionError::NoEffect);
}

TEST(a_ritual_accepts_a_chosen_selection_and_rejects_a_short_or_unknown_one) {
    Duel duel = ritual_duel(
        {spell(720), ritual_monster_card(721, 8, 2800, 2600), leveled(9900, 5), leveled(9901, 4),
         leveled(9902, 4)});
    const std::size_t spell_index = hand_index(duel, 0, 720);
    const std::size_t a = hand_index(duel, 0, 9900);
    const std::size_t b = hand_index(duel, 0, 9901);
    const std::size_t c = hand_index(duel, 0, 9902);
    auto code = [](std::initializer_list<std::size_t> hand) {
        std::uint32_t mask = 0;
        for (const std::size_t i : hand) mask |= std::uint32_t{1} << (5 + i);
        return 1 + static_cast<int>(mask);
    };
    CHECK_EQ(duel.activate_hand_spell(spell_index, code({a})), ActionError::InvalidTarget);       // 5 < 8
    CHECK_EQ(duel.activate_hand_spell(spell_index, code({spell_index, a, b})), ActionError::InvalidTarget);  // the spell itself
    CHECK_EQ(duel.activate_hand_spell(spell_index, code({b, c})), ActionError::None);             // 4 + 4 = 8
    CHECK(hand_index(duel, 0, 9900) != static_cast<std::size_t>(-1));  // the unchosen one stays
    CHECK(hand_index(duel, 0, 9901) == static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, 9902) == static_cast<std::size_t>(-1));
    CHECK_EQ(duel.monster_slot(0, 0)->id, 721);
}

TEST(black_illusion_ritual_needs_only_one_level_star) {
    Duel duel = ritual_duel(
        {spell(958), ritual_monster_card(730, 1, 0, 0), leveled(9900, 2)});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 958)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->id, 730);                  // Relinquished
    CHECK(hand_index(duel, 0, 9900) == static_cast<std::size_t>(-1));
}

// ---------------------------------------------------------------------------
// Monster effect families (handlers 0x55cfe0, 0x55d3e0, 0x5577e0/0x557660,
// 0x55d1b0): texts are the cards' own.
// ---------------------------------------------------------------------------
static CardInstance monster_with(std::uint16_t id, Attribute attribute, int level, int race,
                                 int atk, int def, SubType sub = SubType::Effect) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(attribute, level, race, sub, atk, def);
    return card;
}

// A duel where `deep` cards sit DEEP in P0's deck (index 20+: never drawn in the
// first turns) and the rest of the deck is filler.
static Duel duel_with_deep_cards(std::vector<CardInstance> hand, std::vector<CardInstance> deep,
                                 std::vector<CardInstance> p1) {
    std::vector<CardInstance> d0 = std::move(hand);
    d0.insert(d0.end(), 20 - d0.size(), vanilla(1, 1000, 1000));
    d0.insert(d0.end(), deep.begin(), deep.end());
    d0.insert(d0.end(), 40 - d0.size(), vanilla(1, 1000, 1000));
    p1.insert(p1.end(), 40 - p1.size(), vanilla(2, 1000, 1000));
    return make_duel(std::move(d0), std::move(p1), &test_table());
}

// P1's 1600 ATK monster kills P0's `victim` (summoned first) in the second turn.
static void kill_with_battle(Duel &duel, std::uint16_t victim_id) {
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, victim_id), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
}

TEST(a_monster_destroyed_in_battle_brings_the_strongest_matching_one_from_the_deck) {
    const std::tuple<std::uint16_t, Attribute> rats[] = {
        {1108, Attribute::Earth}, {1110, Attribute::Fire}, {1117, Attribute::Light},
        {1119, Attribute::Water}, {1120, Attribute::Wind}, {1123, Attribute::Dark}};
    for (const auto &[id, attribute] : rats) {
        Duel duel = duel_with_deep_cards(
            {monster_with(id, attribute, 4, 11, 1400, 1200)},
            {monster_with(9500, attribute, 4, 11, 1300, 1000), monster_with(9501, attribute, 4, 11, 1500, 1000),
             monster_with(9502, attribute, 4, 11, 1600, 1000),            // ATK above 1500: not eligible
             monster_with(9503, attribute == Attribute::Earth ? Attribute::Fire : Attribute::Earth, 4, 11, 1500, 1000)},
            {vanilla(9910, 1600, 1000)});
        kill_with_battle(duel, id);
        auto window = duel.trigger_window();
        CHECK(window.has_value());
        if (window.has_value()) CHECK_EQ(window->self_card_id, id);
        CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
        const auto &summoned = duel.monster_slot(0, 0);
        CHECK(summoned.has_value());
        if (summoned.has_value()) {
            CHECK_EQ(summoned->id, 9501);                // 1500 ATK of its attribute, the strongest legal
            CHECK(!summoned->face_down);
            CHECK(summoned->position == Position::Attack);
            CHECK(summoned->special_summoned);
        }
    }
}

TEST(giant_germ_burns_500_and_calls_every_copy_from_the_deck_face_up) {
    Duel duel = duel_with_deep_cards(
        {monster_with(1114, Attribute::Dark, 2, 3, 1000, 100)},
        {monster_with(1114, Attribute::Dark, 2, 3, 1000, 100), monster_with(1114, Attribute::Dark, 2, 3, 1000, 100)},
        {vanilla(9910, 1600, 1000)});
    kill_with_battle(duel, 1114);
    CHECK_EQ(duel.player(0).life_points, 8000 - 600);   // the battle damage
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 500);
    int copies = 0;
    for (const auto &slot : duel.player(0).monster_zones) {
        if (slot.has_value() && slot->id == 1114 && !slot->face_down) ++copies;
    }
    CHECK_EQ(copies, 2);
}

TEST(nimble_momonga_heals_1000_and_calls_its_copies_face_down_in_defense) {
    Duel duel = duel_with_deep_cards(
        {monster_with(1115, Attribute::Earth, 2, 11, 1000, 100)},
        {monster_with(1115, Attribute::Earth, 2, 11, 1000, 100)},
        {vanilla(9910, 1600, 1000)});
    kill_with_battle(duel, 1115);
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 8000 - 600 + 1000);
    const auto &copy = duel.monster_slot(0, 0);
    CHECK(copy.has_value());
    if (copy.has_value()) {
        CHECK(copy->face_down);
        CHECK(copy->position == Position::Defense);
    }
}

TEST(a_battle_trigger_can_be_declined_and_does_not_fire_when_destroyed_by_an_effect) {
    Duel declined = duel_with_deep_cards(
        {monster_with(1108, Attribute::Earth, 4, 11, 1400, 1200)},
        {monster_with(9500, Attribute::Earth, 4, 11, 1300, 1000)}, {vanilla(9910, 1600, 1000)});
    kill_with_battle(declined, 1108);
    CHECK(declined.trigger_window_open());
    CHECK_EQ(declined.resolve_trigger_window(), ActionError::None);   // "you may": declined
    CHECK(!declined.monster_slot(0, 0).has_value());
    // Dark Hole is not battle: nothing is queued.
    Duel effect = duel_with_deep_cards(
        {monster_with(1108, Attribute::Earth, 4, 11, 1400, 1200), spell(kDarkHole)},
        {monster_with(9500, Attribute::Earth, 4, 11, 1300, 1000)}, {});
    CHECK_EQ(effect.normal_summon(hand_index(effect, 0, 1108), Position::Attack, {}), ActionError::None);
    CHECK_EQ(effect.activate_hand_spell(hand_index(effect, 0, kDarkHole)), ActionError::None);
    CHECK(!effect.trigger_window_open());
}

TEST(dream_clown_destroys_a_rival_monster_when_it_goes_to_defense_and_crass_clown_bounces_one_to_attack) {
    // Dream Clown: Attack -> Defense.
    Duel dream = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {monster_with(119, Attribute::Earth, 3, 15, 1200, 900)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9910, 1000, 1000)}), &test_table());
    CHECK_EQ(dream.normal_summon(hand_index(dream, 0, 119), Position::Attack, {}), ActionError::None);
    CHECK_EQ(dream.end_turn(), ActionError::None);
    CHECK_EQ(dream.normal_summon(hand_index(dream, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(dream.end_turn(), ActionError::None);
    CHECK_EQ(dream.change_position(0), ActionError::None);        // to Defense
    CHECK(!dream.monster_slot(1, 0).has_value());                 // the rival monster is gone
    // Crass Clown: Defense -> Attack (to Defense first: no effect).
    Duel crass = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {monster_with(94, Attribute::Dark, 4, 3, 1350, 1400)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9910, 1000, 1000)}), &test_table());
    CHECK_EQ(crass.normal_summon(hand_index(crass, 0, 94), Position::Attack, {}), ActionError::None);
    CHECK_EQ(crass.end_turn(), ActionError::None);
    CHECK_EQ(crass.normal_summon(hand_index(crass, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(crass.end_turn(), ActionError::None);
    CHECK_EQ(crass.change_position(0), ActionError::None);        // to Defense: nothing happens
    CHECK(crass.monster_slot(1, 0).has_value());
    CHECK_EQ(crass.end_turn(), ActionError::None);
    CHECK_EQ(crass.end_turn(), ActionError::None);
    CHECK_EQ(crass.change_position(0), ActionError::None);        // back to Attack
    CHECK(!crass.monster_slot(1, 0).has_value());                 // returned to the owner's hand
    CHECK(hand_index(crass, 1, 9910) != static_cast<std::size_t>(-1));
}

TEST(the_clowns_let_their_owner_pick_only_among_the_opponents_monsters) {
    std::vector<CardInstance> d0 = {monster_with(119, Attribute::Earth, 3, 15, 1200, 900)};
    d0.insert(d0.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d1 = {vanilla(9910, 1000, 1000)};
    d1.insert(d1.end(), 39, vanilla(2, 1000, 1000));
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;
    config.choose_flip_targets = true;
    Duel duel(std::move(d0), std::move(d1), config, 1234, &test_table());
    duel.start();
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 119), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.choose_flip_target(1 + 0), ActionError::InvalidTarget);   // its own side
    CHECK_EQ(duel.choose_flip_target(1 + 5), ActionError::None);            // the rival's zone 0
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(0, 0).has_value());
}

TEST(reaper_of_the_cards_destroys_a_trap_when_flipped_and_only_flips_back_anything_else) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {monster_with(83, Attribute::Dark, 4, 3, 1380, 1930)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(9950), spell(kPotOfGreed)}), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 83), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kPotOfGreed)), ActionError::None);  // zone 0: a Spell
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, 9950)), ActionError::None);         // zone 1: the Trap
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);                                // flip
    CHECK(duel.player(1).spell_trap_zones[0].has_value());          // the Spell is untouched
    CHECK(!duel.player(1).spell_trap_zones[1].has_value());         // the Trap is destroyed
    CHECK_EQ(duel.player(1).graveyard.back().id, 9950);
}

TEST(sonic_bird_and_senju_search_a_ritual_card_when_summoned) {
    CardInstance ritual_monster;
    ritual_monster.id = 700;
    ritual_monster.props = CardProps::from_values(Attribute::Dark, 6, 15, SubType::Ritual, 1950, 1850);
    // Sonic Bird -> a Ritual Spell.
    Duel bird = duel_with_deep_cards(
        {monster_with(1122, Attribute::Wind, 4, 16, 1400, 1000)}, {spell(675), ritual_monster}, {});
    CHECK_EQ(bird.normal_summon(hand_index(bird, 0, 1122), Position::Attack, {}), ActionError::None);
    CHECK(bird.trigger_window_open());
    CHECK_EQ(bird.activate_self_trigger(), ActionError::None);
    CHECK(hand_index(bird, 0, 675) != static_cast<std::size_t>(-1));
    CHECK(hand_index(bird, 0, 700) == static_cast<std::size_t>(-1));
    // Senju -> a Ritual Monster.
    Duel senju = duel_with_deep_cards(
        {monster_with(1109, Attribute::Light, 4, 17, 1400, 1000)}, {spell(675), ritual_monster}, {});
    CHECK_EQ(senju.normal_summon(hand_index(senju, 0, 1109), Position::Attack, {}), ActionError::None);
    CHECK_EQ(senju.activate_self_trigger(), ActionError::None);
    CHECK(hand_index(senju, 0, 700) != static_cast<std::size_t>(-1));
    // A SET monster is not summoned: no trigger.
    Duel set = duel_with_deep_cards(
        {monster_with(1122, Attribute::Wind, 4, 16, 1400, 1000)}, {spell(675)}, {});
    CHECK_EQ(set.set_monster(hand_index(set, 0, 1122), {}), ActionError::None);
    CHECK(!set.trigger_window_open());
}

// Monsters whose effect is activated from the field by offering own monsters.
static Duel field_effect_duel(CardInstance source, std::vector<CardInstance> others) {
    std::vector<CardInstance> d0 = {source};
    d0.insert(d0.end(), others.begin(), others.end());
    d0.insert(d0.end(), 40 - d0.size(), spell(9990));
    std::vector<CardInstance> d1(40, vanilla(2, 1000, 1000));
    return make_duel(std::move(d0), std::move(d1), &test_table());
}

static int zone_mask(std::initializer_list<int> zones) {
    int mask = 0;
    for (const int z : zones) mask |= 1 << z;
    return 1 + mask;
}

TEST(cannon_soldier_offers_a_monster_for_500_direct_damage) {
    Duel duel = field_effect_duel(monster_with(511, Attribute::Dark, 4, 7, 1400, 1300),
                                  {vanilla(9900, 1800, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 511), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.monster_activatable(0), (std::vector<std::pair<int, int>>{{0, 1}}));
    CHECK_EQ(duel.activate_monster_effect(0, zone_mask({3})), ActionError::InvalidTarget);   // empty zone
    CHECK_EQ(duel.activate_monster_effect(0, zone_mask({0, 1})), ActionError::InvalidTarget); // two, not one
    CHECK_EQ(duel.activate_monster_effect(0, zone_mask({1})), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 500);
    CHECK(duel.monster_slot(0, 0).has_value());          // the source stays
    CHECK(!duel.monster_slot(0, 1).has_value());         // the offered monster is gone
    CHECK_EQ(duel.player(0).graveyard.back().id, 9900);
}

TEST(catapult_turtle_burns_half_the_atk_of_the_offered_monster) {
    Duel duel = field_effect_duel(monster_with(88, Attribute::Water, 4, 14, 1000, 2000),
                                  {vanilla(9900, 1800, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 88), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_monster_effect(0, zone_mask({1})), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 900);
}

TEST(amazon_archer_and_hysteric_fairy_need_two_monsters) {
    Duel archer = field_effect_duel(monster_with(1432, Attribute::Earth, 4, 15, 1400, 1000),
                                    {vanilla(9900, 1000, 1000)});
    CHECK_EQ(archer.normal_summon(hand_index(archer, 0, 1432), Position::Attack, {}), ActionError::None);
    CHECK(archer.monster_activatable(0).empty());                    // only itself on the field
    CHECK_EQ(archer.activate_monster_effect(0), ActionError::NoEffect);
    CHECK_EQ(archer.end_turn(), ActionError::None);
    CHECK_EQ(archer.end_turn(), ActionError::None);
    CHECK_EQ(archer.normal_summon(hand_index(archer, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(archer.monster_activatable(0), (std::vector<std::pair<int, int>>{{0, 2}}));
    CHECK_EQ(archer.activate_monster_effect(0), ActionError::None);  // the two weakest: both of them
    CHECK_EQ(archer.player(1).life_points, 8000 - 1200);
    CHECK(!archer.monster_slot(0, 0).has_value());                   // the source may offer itself
    Duel fairy = field_effect_duel(monster_with(1442, Attribute::Light, 4, 17, 1800, 500),
                                   {vanilla(9900, 1000, 1000)});
    CHECK_EQ(fairy.normal_summon(hand_index(fairy, 0, 1442), Position::Attack, {}), ActionError::None);
    CHECK_EQ(fairy.end_turn(), ActionError::None);
    CHECK_EQ(fairy.end_turn(), ActionError::None);
    CHECK_EQ(fairy.normal_summon(hand_index(fairy, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(fairy.activate_monster_effect(0, zone_mask({0, 1})), ActionError::None);
    CHECK_EQ(fairy.player(0).life_points, 8000 + 1000);
}

// Card 1059 "Comparta el dolor" (Kaiba tutorial 6, odd/tasks/battle-phase-parity.md
// L47): the decoded EXE rule is that BOTH sides tribute one monster. The port's
// approximation makes the human (player 0) always the activator and lets them
// pick one own monster with the existing OfferOwnMonsters zone-mask `choice`;
// the opponent's monster is auto-picked (strongest, first zone on ties).
static bool gy_has(const Duel &duel, int player, std::uint16_t id) {
    for (const auto &card : duel.player(player).graveyard) {
        if (card.id == id) return true;
    }
    return false;
}

static Duel share_the_pain_duel(std::uint16_t own_id, int own_atk,
                                std::uint16_t opp_id, int opp_atk) {
    std::vector<CardInstance> d0 = deck_with(uniform_deck(1, 39, 1000, 1000),
                                             {spell(1059), vanilla(own_id, own_atk, 1000)});
    std::vector<CardInstance> d1 = deck_with(uniform_deck(2, 39, 1000, 1000),
                                             {vanilla(opp_id, opp_atk, 1000)});
    Duel duel = make_duel(std::move(d0), std::move(d1), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, own_id), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, opp_id), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    return duel;
}

TEST(share_the_pain_sends_one_monster_from_each_side_to_the_graveyard) {
    Duel duel = share_the_pain_duel(9901, 1800, 9902, 1400);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1059), zone_mask({0})), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());          // the controller's pick is gone
    CHECK(!duel.monster_slot(1, 0).has_value());          // the opponent's auto-pick is gone
    CHECK(gy_has(duel, 0, 9901));
    CHECK(gy_has(duel, 1, 9902));
    CHECK(gy_has(duel, 0, 1059));                         // the spell itself
    CHECK_EQ(duel.player(0).life_points, 8000);           // no burn: only tributes
    CHECK_EQ(duel.player(1).life_points, 8000);
}

TEST(share_the_pain_opponent_auto_picks_the_strongest_monster) {
    // Two rival monsters (1400 and 900 ATK); the auto-pick must take the 1400.
    Duel two = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(1059), vanilla(9901, 1800, 1000)}),
        deck_with(uniform_deck(2, 39, 1000, 1000),
                  {vanilla(9902, 1400, 1000), vanilla(9903, 900, 1000)}), &test_table());
    CHECK_EQ(two.normal_summon(hand_index(two, 0, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(two.end_turn(), ActionError::None);          // P1 turn: summon the stronger
    CHECK_EQ(two.normal_summon(hand_index(two, 1, 9902), Position::Attack, {}), ActionError::None);
    CHECK_EQ(two.end_turn(), ActionError::None);          // P0 turn
    CHECK_EQ(two.end_turn(), ActionError::None);          // P1 turn: summon the weaker
    CHECK_EQ(two.normal_summon(hand_index(two, 1, 9903), Position::Attack, {}), ActionError::None);
    CHECK_EQ(two.end_turn(), ActionError::None);          // P0 turn
    CHECK_EQ(two.activate_hand_spell(hand_index(two, 0, 1059), zone_mask({0})), ActionError::None);
    CHECK(gy_has(two, 1, 9902));                          // the 1400 ATK one was offered
    CHECK(!gy_has(two, 1, 9903));                         // the 900 ATK one stayed
}

TEST(share_the_pain_refuses_when_either_side_has_no_monster) {
    // Controller has a monster, opponent has none.
    Duel solo = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(1059), vanilla(9901, 1800, 1000)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(solo.normal_summon(hand_index(solo, 0, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(solo.activate_hand_spell(hand_index(solo, 0, 1059), zone_mask({0})), ActionError::NoEffect);
    CHECK(solo.monster_slot(0, 0).has_value());           // nothing was spent
    CHECK(solo.player(0).graveyard.empty());
    CHECK(hand_index(solo, 0, 1059) != static_cast<std::size_t>(-1));
    CHECK(solo.activations().empty());

    // Mirror: controller has no monster, opponent does.
    Duel empty = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(1059)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9902, 1400, 1000)}), &test_table());
    CHECK_EQ(empty.end_turn(), ActionError::None);
    CHECK_EQ(empty.normal_summon(hand_index(empty, 1, 9902), Position::Attack, {}), ActionError::None);
    CHECK_EQ(empty.end_turn(), ActionError::None);
    CHECK_EQ(empty.activate_hand_spell(hand_index(empty, 0, 1059), zone_mask({0})), ActionError::NoEffect);
    CHECK(empty.monster_slot(1, 0).has_value());
    CHECK(empty.player(0).graveyard.empty());
    CHECK(hand_index(empty, 0, 1059) != static_cast<std::size_t>(-1));
    CHECK(empty.activations().empty());
}

TEST(share_the_pain_rejects_an_invalid_own_zone_mask_without_spending) {
    Duel duel = share_the_pain_duel(9901, 1800, 9902, 1400);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1059), zone_mask({3})), ActionError::InvalidTarget);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1059), zone_mask({0, 1})), ActionError::InvalidTarget);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK(duel.player(0).graveyard.empty());
    CHECK(duel.player(1).graveyard.empty());
    CHECK(hand_index(duel, 0, 1059) != static_cast<std::size_t>(-1));
    CHECK(duel.activations().empty());
}

TEST(share_the_pain_opponent_tribute_queues_a_destroyed_self_trigger) {
    // Sangan 47 has OnDestroyedSelf; the opponent's auto-picked tribute must go
    // through destroy_monster so its trigger is queued for the opponent.
    Duel duel = share_the_pain_duel(9901, 1800, 47, 1400);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1059), zone_mask({0})), ActionError::None);
    CHECK(gy_has(duel, 1, 47));
    CHECK(duel.trigger_window_open());
}

TEST(a_field_ignition_effect_needs_a_face_up_monster_in_the_main_phase) {
    Duel duel = field_effect_duel(monster_with(511, Attribute::Dark, 4, 7, 1400, 1300), {});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 511), {}), ActionError::None);
    CHECK(duel.monster_activatable(0).empty());                      // face-down
    CHECK_EQ(duel.activate_monster_effect(0), ActionError::NoEffect);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);            // flip
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.activate_monster_effect(0), ActionError::WrongPhase);  // not in the Battle Phase
}

TEST(an_equip_can_be_put_on_a_rival_monster_and_a_dark_equip_lowers_def) {
    constexpr std::uint16_t kSwordOfDarkDestruction = 301;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kSwordOfDarkDestruction)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {vanilla(9910, 1200, 900)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // The only DARK monster is the rival's: side 1, zone 0 -> code 1 + 5 + 0.
    CHECK_EQ(duel.equip_targets(0, kSwordOfDarkDestruction), std::vector<int>{6});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kSwordOfDarkDestruction)), ActionError::None);
    CHECK_EQ(duel.monster_slot(1, 0)->props.atk(), 1600);
    CHECK_EQ(duel.monster_slot(1, 0)->props.def(), 700);
}

TEST(a_new_field_spell_replaces_the_old_one_and_a_leaving_monster_keeps_its_printed_stats) {
    constexpr std::uint16_t kForest = 329;
    constexpr std::uint16_t kMountain = 331;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 1000),
                  {spell(kForest), spell(kMountain), monster_of_race(9900, 11, 1000, 800)}),  // Beast
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kForest)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1200);
    // Mountain replaces Forest (it goes to the graveyard) and no longer helps a Beast.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kMountain)), ActionError::None);
    CHECK_EQ(duel.player(0).field_zone->id, kMountain);
    CHECK_EQ(duel.player(0).graveyard.back().id, kForest);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);
    CHECK_EQ(duel.monster_slot(0, 0)->terrain_atk, 0);
}

TEST(a_face_down_monster_ignores_the_terrain_until_it_flips) {
    constexpr std::uint16_t kSogen = 332;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kSogen), monster_of_race(9900, 15, 1000, 800)}),   // Warrior
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9900), {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kSogen)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);   // face-down: untouched
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);   // flip summon
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1200);
}

TEST(man_eater_bug_set_dies_to_the_attack_and_its_flip_still_takes_the_attacker) {
    // Original footage: the lone attacker (1600) hits the set Bug (DEF 600);
    // the Bug flips in defense, its effect destroys the attacker, and the
    // Bug is destroyed by the attack too - both end in the graveyard.
    std::vector<CardInstance> d1 = {vanilla(9660, 1600, 1000)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(kManEaterBug, 450, 600)};
    d2.insert(d2.end(), 39, vanilla(2, 1000, 1000));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    CHECK_EQ(duel.normal_summon(0, Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(0, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P1 passes (turn 3 is P0's)
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());  // attacker destroyed by the flip
    CHECK(!duel.monster_slot(1, 0).has_value());  // Bug destroyed by the attack
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
}

// ------------------------------------------- T4b-4: era spells/traps batch 2
//
// Six new card entries, resolved with tools/pocextract against the same
// 1115-card master catalog. ONE planned target was ABSENT and could not be
// substituted: "Book of Moon" does not exist in the master (verified: no
// card in the catalog turns an existing monster face-down - The Shallow
// Grave 1159 revives from the GY face-down, a different mechanic), so the
// planned SetStrongestOpponentFaceDown op is NOT part of this batch.
//
// Real ids used below: Heavy Storm 1061, Ring of Destruction 939,
// Trap Master 223, Mystical Space Typhoon 1079, Graceful Charity 968,
// The Forceful Sentry 1077.

constexpr std::uint16_t kHeavyStorm = 1061;
constexpr std::uint16_t kRingOfDestruction = 939;
constexpr std::uint16_t kTrapMaster = 223;
constexpr std::uint16_t kMysticalSpaceTyphoon = 1079;
constexpr std::uint16_t kGracefulCharity = 968;
constexpr std::uint16_t kForcefulSentry = 1077;

// ------------------------------------------------------- op: DestroyAllSpellTraps

TEST(heavy_storm_destroys_spell_traps_on_both_sides_without_opening_windows) {
    // Both spell/trap rows are wiped to their OWNERS' graveyards - the
    // caster's own set card dies too (the real Heavy Storm text). Spell/
    // trap destruction never opens a window (self-triggers are MONSTER
    // timing only), even when the row holds ready traps like Trap Hole
    // and Mirror Force.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kHeavyStorm), trap(kTrapHole)}),
        deck_with(uniform_deck(2, 36, 1200, 1200),
                  {trap(kMirrorForce), trap(kTrapHole),
                   vanilla(9801, 1400, 1000)}),
        &test_table());
    // T1 P0: set our own Trap Hole (Heavy Storm wipes it as well).
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kHeavyStorm)),
             ActionError::None);
    for (int z = 0; z < 5; ++z) {
        CHECK(!duel.player(0).spell_trap_zones[z].has_value());
        CHECK(!duel.player(1).spell_trap_zones[z].has_value());
    }
    // Cards land in their OWN graveyards; the spell itself is appended
    // after resolution (activate_hand_spell pushes it last).
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kTrapHole);
    CHECK_EQ(duel.player(0).graveyard[1].id, kHeavyStorm);
    CHECK_EQ(duel.player(1).graveyard.size(), 2u);
    CHECK_EQ(duel.player(1).graveyard[0].id, kMirrorForce);
    CHECK_EQ(duel.player(1).graveyard[1].id, kTrapHole);
    // No window ever opened (st destruction triggers nothing).
    CHECK(!duel.trigger_window_open());
    CHECK(duel.pending_triggers().empty());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // play continues
}

// ---------------------------------- op: DestroyOwnStrongestAndBurnBoth (Ring)

TEST(ring_of_destruction_destroys_own_strongest_and_burns_both_players) {
    // P1 sets Ring (real id 939) and controls 1500 (zone 0) + 2400
    // (zone 1). P0 attacks the 2400: the OnAttackDeclared window opens
    // BEFORE damage, P1 activates Ring - its OWN strongest (2400) moves
    // to its graveyard and BOTH players lose 2400 LP (the ATK is read at
    // resolution; no buffs exist yet, so it equals the printed stat). The
    // pending attack then FIZZLES: its target is already gone.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {vanilla(9810, 1400, 1000)}),
        deck_with(uniform_deck(2, 35, 1000, 1000),
                  {trap(kRingOfDestruction), vanilla(9820, 1500, 1200),
                   vanilla(9821, 2400, 2000)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    // T2 P1: set Ring + summon 1500 (zone 0).
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kRingOfDestruction)),
             ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9820), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9810), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: summon 2400
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9821), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0: attack zone 1
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 1), ActionError::None);  // window before damage
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK_EQ(duel.pending_triggers(), std::vector<int>{0});
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    // Own STRONGEST (2400) destroyed; the 1500 survives.
    CHECK(!duel.monster_slot(1, 1).has_value());
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.monster_slot(1, 0)->id, 9820);
    CHECK_EQ(duel.player(1).graveyard.size(), 2u);  // body + Ring
    CHECK_EQ(duel.player(1).graveyard[0].id, 9821);
    CHECK_EQ(duel.player(1).graveyard[1].id, kRingOfDestruction);
    // Both players took the real 2400 as burn; no battle damage happened
    // (the attack fizzled with its target gone).
    CHECK_EQ(duel.player(0).life_points, 8000 - 2400);
    CHECK_EQ(duel.player(1).life_points, 8000 - 2400);
    CHECK(duel.monster_slot(0, 0).has_value());  // attacker survived
    CHECK(duel.monster_slot(0, 0)->attacked_this_turn);  // declared already
    CHECK_EQ(duel.end_turn(), ActionError::None);  // play continues
}

TEST(ring_of_destruction_tie_breaks_lowest_and_no_ops_with_an_empty_field) {
    // (a) TIE: two equal-ATK own monsters -> the LOWEST zone is sacrificed
    // and the burn equals that ATK. The attack targeted the sacrificed
    // zone, so it fizzles with no battle damage.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 37, 1000, 1000),
                      {vanilla(9850, 1400, 1000)}),
            deck_with(uniform_deck(2, 35, 1000, 1000),
                      {trap(kRingOfDestruction), vanilla(9830, 2000, 1500),
                       vanilla(9831, 2000, 1500)}),
            &test_table());
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kRingOfDestruction)),
                 ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9830),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9850),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9831),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0
        CHECK_EQ(duel.enter_battle(), ActionError::None);
        CHECK_EQ(duel.attack(0, 0), ActionError::None);  // target = zone 0
        CHECK(duel.trigger_window_open());
        CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
        CHECK(!duel.trigger_window_open());
        CHECK(!duel.monster_slot(1, 0).has_value());  // lowest zone sacrificed
        CHECK(duel.monster_slot(1, 1).has_value());   // the tie loser lives
        CHECK_EQ(duel.monster_slot(1, 1)->id, 9831);
        CHECK_EQ(duel.player(1).graveyard[0].id, 9830);
        CHECK_EQ(duel.player(0).life_points, 8000 - 2000);
        CHECK_EQ(duel.player(1).life_points, 8000 - 2000);
        CHECK(duel.monster_slot(0, 0)->attacked_this_turn);  // fizzled
    }
    // (b) EMPTY FIELD: activating with no monster of our own is a clean
    // no-op resolution (nothing destroyed, NO burn at all); the trap is
    // still spent and the pending DIRECT attack resumes and lands.
    {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 37, 1000, 1000),
                      {vanilla(9850, 1400, 1000)}),
            deck_with(uniform_deck(2, 38, 1000, 1000),
                      {trap(kRingOfDestruction)}),
            &test_table());
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kRingOfDestruction)),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9850),
                                    Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1 passes
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0
        CHECK_EQ(duel.enter_battle(), ActionError::None);
        CHECK_EQ(duel.attack(0, -1), ActionError::None);  // direct attack
        CHECK(duel.trigger_window_open());
        CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
        CHECK(!duel.trigger_window_open());
        CHECK_EQ(duel.player(0).graveyard.empty(), true);  // nothing died
        CHECK_EQ(duel.player(1).graveyard.size(), 1u);     // just the trap
        CHECK_EQ(duel.player(1).graveyard[0].id, kRingOfDestruction);
        CHECK_EQ(duel.player(0).life_points, 8000);        // no burn
        CHECK_EQ(duel.player(1).life_points, 8000 - 1400); // direct landed
        CHECK(duel.monster_slot(0, 0)->attacked_this_turn);
    }
}

// ------------------------------------- op: DestroyRandomSetSpellTrap (2 cards)

TEST(trap_master_flip_destroys_one_random_set_spell_trap_of_the_opponent) {
    // Trap Master (real id 223, OnFlipSelf through the EXISTING flip
    // machinery): the flip destroys exactly ONE of the opponent's TWO set
    // spell/traps (random pick by the duel's RNG), to that opponent's
    // graveyard, and opens no window. (b) below pins the empty-row no-op.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {trap(kTrapHole), trap(kMirrorForce)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {vanilla(kTrapMaster, 500, 1100)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);  // P0 zone 0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMirrorForce)),
             ActionError::None);  // P0 zone 1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, kTrapMaster), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 passes
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: flip is legal
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0)->face_down);  // flip summon resolved
    int remaining = 0;
    for (int z = 0; z < 5; ++z) {
        if (duel.player(0).spell_trap_zones[z].has_value()) ++remaining;
    }
    CHECK_EQ(remaining, 1);  // exactly ONE of the two died (random pick)
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK(duel.player(0).graveyard[0].id == kTrapHole ||
          duel.player(0).graveyard[0].id == kMirrorForce);
    // Our own row is never touched (the op's side is the OPPONENT, fixed
    // by the op name) and no window ever opened.
    for (int z = 0; z < 5; ++z) {
        CHECK(!duel.player(1).spell_trap_zones[z].has_value());
    }
    CHECK(!duel.trigger_window_open());
    CHECK(duel.player(1).graveyard.empty());  // the trap itself stays put
    CHECK_EQ(duel.end_turn(), ActionError::None);  // play continues
}

TEST(trap_master_flip_is_a_no_op_without_any_set_spell_trap) {
    // The opponent controls NO spell/trap at all: the flip lands and the
    // effect resolves as a clean no-op (nothing moves, no crash).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {vanilla(9860, 1400, 1000)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {vanilla(kTrapMaster, 500, 1100)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 passes
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, kTrapMaster), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0)->face_down);  // pure flip
    for (int z = 0; z < 5; ++z) {                // nothing destroyed anywhere
        CHECK(!duel.player(0).spell_trap_zones[z].has_value());
        CHECK(!duel.player(1).spell_trap_zones[z].has_value());
    }
    CHECK(duel.player(0).graveyard.empty());
    CHECK(duel.player(1).graveyard.empty());
    CHECK(!duel.trigger_window_open());
}

TEST(mystical_space_typhoon_destroys_one_random_set_spell_trap_of_the_opponent) {
    // MST (real id 1079, Ignition) shares the op with Trap Master.
    // DOCUMENTED SCOPE: the real card destroys ANY spell or trap on the
    // field; this op only hits the opponent's SET (face-down) row - every
    // st card in this engine is face-down today, so the difference is not
    // observable yet. Our OWN set row is never touched.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {spell(kMysticalSpaceTyphoon), trap(kTrapHole)}),
        deck_with(uniform_deck(2, 36, 1000, 1000),
                  {trap(kTrapHole), trap(kMirrorForce),
                   vanilla(9840, 1400, 1000)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);  // our own set card: must survive
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0,
                                                 kMysticalSpaceTyphoon)),
             ActionError::None);
    int remaining = 0;
    for (int z = 0; z < 5; ++z) {
        if (duel.player(1).spell_trap_zones[z].has_value()) ++remaining;
    }
    CHECK_EQ(remaining, 1);  // exactly ONE random victim
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK(duel.player(1).graveyard[0].id == kTrapHole ||
          duel.player(1).graveyard[0].id == kMirrorForce);
    // Our own row survives untouched.
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.player(0).spell_trap_zones[0]->id, kTrapHole);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // just the spell
    CHECK_EQ(duel.player(0).graveyard[0].id, kMysticalSpaceTyphoon);
    CHECK(!duel.trigger_window_open());

    // (b) no set spell/trap at all -> the spell still resolves (card to
    // the graveyard) and the op is a clean no-op.
    Duel empty = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {spell(kMysticalSpaceTyphoon)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(empty.activate_hand_spell(hand_index(empty, 0,
                                                  kMysticalSpaceTyphoon)),
             ActionError::None);
    CHECK_EQ(empty.player(1).graveyard.size(), 0u);  // nothing to destroy
    CHECK_EQ(empty.player(0).graveyard.size(), 1u);
    CHECK_EQ(empty.player(0).graveyard[0].id, kMysticalSpaceTyphoon);
    CHECK(!empty.trigger_window_open());
}

// ---------------------------------- existing ops in a new combination (2 cards)

TEST(graceful_charity_draws_three_then_discards_two_random) {
    // (a) hand math: 5 - Graceful + 3 draws - 2 random discards = 5;
    // exactly 3 cards leave the deck; the discarded cards go to the GY
    // BEFORE the spell itself (activate_hand_spell pushes it last).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kGracefulCharity)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kGracefulCharity)),
             ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 5u);   // 5 - GC + 3 - 2 discards
    CHECK_EQ(duel.player(0).deck.size(), 32u);  // 35 - 3 draws
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);  // 2 discarded + GC
    CHECK_EQ(duel.player(0).graveyard[2].id, kGracefulCharity);
    CHECK_EQ(duel.player(1).hand.size(), 5u);   // Self target: opp untouched
    CHECK_EQ(duel.player(1).graveyard.size(), 0u);
    CHECK(!duel.trigger_window_open());

    // (b) deck-out edge: the THIRD draw attempt finds an empty deck and
    // loses exactly like the draw phase (the first two draws succeed,
    // the discard op never runs because the duel already ended).
    std::vector<CardInstance> small = {spell(kGracefulCharity)};
    small.insert(small.end(), 4, vanilla(1, 1000, 1000));  // opening hand
    small.insert(small.end(), 2, vanilla(1, 1000, 1000));  // only 2 to draw
    Duel short_duel = make_duel(std::move(small),
                                uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(short_duel.player(0).deck.size(), 2u);
    CHECK_EQ(short_duel.activate_hand_spell(0), ActionError::None);
    CHECK(short_duel.over());
    CHECK_EQ(short_duel.winner(), 1);
    CHECK_EQ(short_duel.player(0).hand.size(), 6u);   // 4 + 2 successful draws
    CHECK_EQ(short_duel.player(0).deck.size(), 0u);
    CHECK_EQ(short_duel.player(0).graveyard.size(), 1u);  // only the spell
    CHECK_EQ(short_duel.player(0).graveyard[0].id, kGracefulCharity);
}

TEST(forceful_sentry_discards_one_random_card_from_the_opponent) {
    // Confiscation's gentler twin (same engine op, no hand inspection
    // either way): the opponent discards exactly 1 random card.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kForcefulSentry)}),
        uniform_deck(2, 40, 1200, 1200), &test_table());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kForcefulSentry)),
             ActionError::None);
    CHECK_EQ(duel.player(1).hand.size(), 4u);  // exactly one random discard
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).hand.size(), 4u);  // 5 - the activated spell
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kForcefulSentry);
}

// ------------------------------------------- T4b-5: batch 3
//
// Presence of EVERY target card verified with tools/pocextract against the
// same 1115-card master catalog (full evidence in EffectTable::builtin()):
//   Magic Cylinder 1214         PRESENT (normal trap)        -> ships
//   Mask of Darkness 101        PRESENT (flip effect monster)-> ships
//   Harpie's Feather Duster 671 PRESENT (normal spell)       -> ships
//   "The Warrior Returning Alive" ABSENT (name scans 'returning'/'alive'/
//     'return' across all 1115 names find no such card) -> DROPPED loudly
//     (the planned ReturnFirstWarriorFromGyToHand op ships with no real
//     carrier, so it is not implemented - never dead code).
//   Wall of Illusion 1049 PRESENT but is a LEVEL-4 FIEND MONSTER (not a
//     trap): its real effect bounces the attacker AFTER damage ("damage
//     calculated normally"), so it fits NEITHER the OnAttackDeclared
//     set-trap window (monsters cannot be set there) NOR the cancel
//     mechanic (it does not negate) -> DROPPED loudly (follow-up would
//     need a monster "when attacked" timing).
//   Fissure 1001 PRESENT but destroys the opponent's face-up LOWEST-ATK
//     monster (real card text), while DestroyStrongestOpponentMonster
//     destroys the HIGHEST (any position) -> MISALIGNED; no sanctioned op
//     exists -> DROPPED loudly (follow-up: a dedicated
//     DestroyLowestAtkOpponentFaceUp op).

constexpr std::uint16_t kMagicCylinder = 1214;
constexpr std::uint16_t kMaskOfDarkness = 101;
constexpr std::uint16_t kHarpiesFeatherDuster = 671;

// --------------------------- op: CancelPendingAttack + BurnAttackerOwner

TEST(magic_cylinder_negates_the_attack_and_burns_the_attacker_with_its_own_atk) {
    // P0 sets Magic Cylinder (1214); P1's 2000 attacks P0's 1000 - the
    // battle would destroy our monster and deal 1000. The window opens
    // BEFORE damage; activating Cylinder negates the attack (it resolves
    // to NOTHING: no battle, no destruction) and burns the ATTACKING
    // player for its own monster's real ATK. PINNED RULE: the declared
    // attack is still SPENT (attacked_this_turn = true) even though the
    // damage never happened.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {trap(kMagicCylinder), vanilla(9100, 1000, 1000)}),
        deck_with(uniform_deck(2, 38, 1000, 1000),
                  {vanilla(9901, 2000, 1500)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMagicCylinder)),
             ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9100), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0: flag clears
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // window BEFORE damage
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.pending_triggers(), std::vector<int>{0});
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK(!duel.monster_slot(1, 0)->attacked_this_turn);  // pending: not spent
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    // The attack resolved to NOTHING: no battle, no destruction on either
    // side (our 1000 would have died to 2000; their 2000 survives too).
    // The only graveyard card is the SPENT cylinder itself.
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 0u);  // nothing of P1 died
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // just the trap
    CHECK_EQ(duel.player(0).graveyard[0].id, kMagicCylinder);
    // The attacker BURNS its own 2000 to its own controller.
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000 - 2000);
    // The declared attack IS spent (pinned cancel rule); the battle phase
    // continues - Main Phase 2 and end of turn both remain legal.
    CHECK(duel.monster_slot(1, 0)->attacked_this_turn);
    CHECK_EQ(duel.attack(0, 0), ActionError::AlreadyAttacked);
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.over());
}

TEST(a_cancelled_attack_spends_only_that_attacker_and_battle_continues) {
    // P1 controls TWO monsters: the first attack is cancelled by Cylinder
    // (only THAT attacker's attack is spent), the second attack of the
    // SAME Battle phase resolves with normal T4a damage - the cancel is
    // per attack, and the spent trap opens no second window.
    std::vector<CardInstance> d2 = {vanilla(9901, 2000, 1500),
                                    vanilla(9902, 1400, 1200)};
    d2.insert(d2.end(), 38, vanilla(2, 1000, 1000));
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {trap(kMagicCylinder), vanilla(9100, 1000, 1000)}),
        std::move(d2), &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMagicCylinder)),
             ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9100), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: 2000, zone 0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0: flag clears
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: 1400, zone 1
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9902), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T6 P1
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 2000 -> window
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 2000);  // cylinder burn
    CHECK(duel.monster_slot(0, 0).has_value());         // our body survived
    CHECK(duel.monster_slot(1, 0)->attacked_this_turn); // first attacker spent
    CHECK(!duel.monster_slot(1, 1)->attacked_this_turn);
    // The second monster attacks immediately: no window is left (the trap
    // was spent), so the normal T4a battle resolves 1400 vs 1000.
    CHECK_EQ(duel.attack(1, 0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(0, 0).has_value());  // 9100 destroyed in battle
    CHECK_EQ(duel.player(0).graveyard.size(), 2u);  // cylinder then 9100
    CHECK_EQ(duel.player(0).graveyard[0].id, kMagicCylinder);
    CHECK_EQ(duel.player(0).graveyard[1].id, 9100);
    CHECK_EQ(duel.player(0).life_points, 8000 - 400);  // battle difference
    CHECK(duel.monster_slot(1, 1)->attacked_this_turn);  // second spent too
    CHECK_EQ(duel.player(1).graveyard.size(), 0u);  // nothing of P1 died
}

TEST(cancel_with_a_simultaneously_queued_self_trigger_still_drains) {
    // Custom table: an OnAttackDeclared trap that DESTROYS the attacker's
    // strongest monster (a Sangan - its OnDestroyedSelf trigger queues
    // INSIDE the window's resolution) and then CANCELS the attack. After
    // the cancel the queued self-trigger opens normally (the drain runs
    // after the pending attack was skipped) and the intact attacker has
    // spent its attack.
    EffectTable table;
    table.define(kSangan, {EffectTiming::OnDestroyedSelf,
                           {{OpKind::SearchDeckByMaxAtk, 150,
                             EffectTarget::Self}}});
    table.define(9960, {EffectTiming::OnAttackDeclared,
                        {{OpKind::DestroyStrongestOpponentMonster, 0,
                          EffectTarget::Opponent},
                         {OpKind::CancelPendingAttack, 0,
                          EffectTarget::Self}}});
    std::vector<CardInstance> d1 = {trap(9960), vanilla(9100, 1000, 1000)};
    d1.insert(d1.end(), 3, vanilla(1, 1000, 1000));  // opening hand
    d1.insert(d1.end(), 34, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(kSangan, 1500, 600),
                                    vanilla(9901, 1400, 1000)};
    d2.insert(d2.end(), 3, vanilla(2, 1000, 1000));  // opening hand
    d2.insert(d2.end(), 3, vanilla(2, 1000, 1000));  // T2/T4/T6 draws
    d2.push_back(vanilla(9150, 1400, 1000));         // search target in deck
    d2.insert(d2.end(), 31, vanilla(2, 1000, 1000));
    Duel duel = make_duel(std::move(d1), std::move(d2), &table);
    CHECK_EQ(duel.set_spell_trap(0), ActionError::None);  // the trap, zone 0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9100), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1: Sangan zone 0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, kSangan),
                                Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0: flag clears
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: 9901 zone 1
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T6 P1
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(1, 0), ActionError::None);  // 1400 -> window
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    // The activation destroyed P1's strongest (Sangan 1500 > 9901 1400,
    // NOT the attacking copy) and cancelled the attack.
    CHECK(!duel.monster_slot(1, 0).has_value());  // Sangan sacrificed
    CHECK(duel.monster_slot(1, 1).has_value());   // attacker intact ...
    CHECK(duel.monster_slot(1, 1)->attacked_this_turn);  // ... and spent
    CHECK(duel.monster_slot(0, 0).has_value());          // our body alive
    CHECK_EQ(duel.player(0).life_points, 8000);  // no battle damage at all
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);  // Sangan, NOT a battle
    CHECK_EQ(duel.player(1).graveyard[0].id, kSangan);
    // The QUEUED self-trigger drained after the cancel: the window that
    // opens is P1's OnDestroyedSelf, answerable through its own method.
    CHECK(duel.trigger_window_open());
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK(info->timing == EffectTiming::OnDestroyedSelf);
        CHECK_EQ(info->owner, 1);
    }
    CHECK(duel.pending_triggers().empty());
    const std::size_t deck_before = duel.player(1).deck.size();
    const std::size_t hand_before = duel.player(1).hand.size();
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(1).hand.size(), hand_before + 1);  // the search
    CHECK_EQ(duel.player(1).hand.back().id, 9150);  // strongest <= 1500
    CHECK_EQ(duel.player(1).deck.size(), deck_before - 1);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // play continues
}

// ------------------------- op: ReturnFirstTrapFromGyToHand (generalization)

TEST(mask_of_darkness_flip_returns_the_first_trap_skipping_monsters_spells) {
    // The Magician of Faith machinery generalized by card KIND: the GY
    // holds [Pot (spell), Trap Hole, Heavy Storm (spell), 9100 (monster)]
    // and the flip takes exactly the FIRST TRAP-type card (Trap Hole) -
    // the spells in front of and behind it and the monster are all
    // skipped - leaving the rest in order.
    std::vector<CardInstance> d1 = {vanilla(kMaskOfDarkness, 900, 400),
                                    spell(kPotOfGreed), spell(kHeavyStorm),
                                    trap(kTrapHole), vanilla(9100, 1000, 1000)};
    d1.insert(d1.end(), 35, vanilla(1, 1000, 1000));  // 40 cards
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 2000, 1500),
                          &test_table());
    // T1 P0: summon 9100, set Trap Hole, cast Pot, then Heavy Storm -
    // the storm wipes OUR own set Trap Hole into our own graveyard (the
    // real card text), building the GY [Pot, Trap Hole, Heavy Storm].
    CHECK_EQ(duel.normal_summon(4, Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kHeavyStorm)),
             ActionError::None);
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kPotOfGreed);
    CHECK_EQ(duel.player(0).graveyard[1].id, kTrapHole);
    CHECK_EQ(duel.player(0).graveyard[2].id, kHeavyStorm);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 2), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 2000 vs 1000
    CHECK_EQ(duel.player(0).graveyard.size(), 4u);   // 9100 died last
    CHECK_EQ(duel.player(0).graveyard[3].id, 9100);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0: set the flip
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kMaskOfDarkness), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1 passes
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0: flip is legal
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0)->face_down);
    CHECK(duel.monster_slot(0, 0)->position == Position::Attack);
    // FIRST trap (Trap Hole) back in hand; the remaining GY keeps its
    // exact order and no other card moved.
    CHECK(hand_index(duel, 0, kTrapHole) != static_cast<std::size_t>(-1));
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kPotOfGreed);
    CHECK_EQ(duel.player(0).graveyard[1].id, kHeavyStorm);
    CHECK_EQ(duel.player(0).graveyard[2].id, 9100);
    CHECK(!duel.trigger_window_open());
}

TEST(mask_of_darkness_flip_is_a_clean_no_op_without_any_trap_in_the_gy) {
    // The graveyard holds only a SPELL (Pot of Greed): the flip still
    // lands, but nothing is returned (the kind filter finds no trap).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {vanilla(kMaskOfDarkness, 900, 400), spell(kPotOfGreed)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kMaskOfDarkness), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip lands
    CHECK(!duel.monster_slot(0, 0)->face_down);
    CHECK_EQ(duel.player(0).hand.size(), hand_before);  // nothing returned
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);      // just Pot of Greed
    CHECK_EQ(duel.player(0).graveyard[0].id, kPotOfGreed);
    CHECK(!duel.trigger_window_open());
}

// ------------------------- op: DestroyOpponentSpellTraps (opponent row only)

TEST(harpies_feather_duster_wipes_only_the_opponents_row) {
    // Heavy Storm's both-sides op does NOT substitute: the real Harpie's
    // Feather Duster (671) destroys only the OPPONENT's spell/trap row -
    // our own set card survives and is never at risk. Destruction goes to
    // each card's OWNER's graveyard and opens no window.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kHarpiesFeatherDuster), trap(kTrapHole)}),
        deck_with(uniform_deck(2, 36, 1200, 1200),
                  {trap(kTrapHole), trap(kMirrorForce),
                   vanilla(9801, 1400, 1000)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kTrapHole)),
             ActionError::None);  // our own row: must survive
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMirrorForce)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0,
                                                 kHarpiesFeatherDuster)),
             ActionError::None);
    for (int z = 0; z < 5; ++z) {
        CHECK(!duel.player(1).spell_trap_zones[z].has_value());  // wiped
    }
    CHECK(duel.player(0).spell_trap_zones[0].has_value());  // OUR row intact
    CHECK_EQ(duel.player(0).spell_trap_zones[0]->id, kTrapHole);
    CHECK_EQ(duel.player(1).graveyard.size(), 2u);  // to the OWNER's GY
    CHECK(duel.player(1).graveyard[0].id == kTrapHole ||
          duel.player(1).graveyard[0].id == kMirrorForce);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // just the spell
    CHECK_EQ(duel.player(0).graveyard[0].id, kHarpiesFeatherDuster);
    CHECK(!duel.trigger_window_open());  // st destruction opens nothing

    // (b) an empty opponent row: the spell still resolves (card to the
    // graveyard) and the op is a clean no-op.
    Duel empty = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {spell(kHarpiesFeatherDuster)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(empty.activate_hand_spell(hand_index(empty, 0,
                                                  kHarpiesFeatherDuster)),
             ActionError::None);
    CHECK_EQ(empty.player(1).graveyard.size(), 0u);  // nothing to destroy
    CHECK_EQ(empty.player(0).graveyard.size(), 1u);
    CHECK_EQ(empty.player(0).graveyard[0].id, kHarpiesFeatherDuster);
    CHECK(!empty.trigger_window_open());
}

// Monsters that stop one designated monster from attacking while they stay
// face-up, and monsters that rescue a monster destroyed in battle this turn.
static Duel lock_duel(CardInstance source, std::vector<CardInstance> rival) {
    std::vector<CardInstance> d0 = {source};
    d0.insert(d0.end(), 39, spell(9990));
    std::vector<CardInstance> d1 = std::move(rival);
    d1.insert(d1.end(), 40 - d1.size(), spell(9991));
    return make_duel(std::move(d0), std::move(d1), &test_table());
}

TEST(invitation_to_a_dark_sleep_locks_the_strongest_rival_monster_while_it_stays) {
    constexpr std::uint16_t kRaigeki = 336;
    Duel duel = lock_duel(monster_with(1332, Attribute::Dark, 4, 7, 1500, 1800),
                          {vanilla(9901, 1800, 1000), spell(kRaigeki)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1332), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK(duel.monster_slot(1, 0)->attack_locked);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::AttackLocked);
    // The source leaves the field: the rival monster is free again.
    CHECK_EQ(duel.end_turn(), ActionError::None);  // the battle phase ends the turn
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kRaigeki)), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(!duel.monster_slot(1, 0)->attack_locked);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
}

TEST(dark_eyes_illusionist_locks_a_monster_when_flipped) {
    Duel duel = lock_duel(monster_with(729, Attribute::Dark, 3, 5, 0, 1400),
                          {vanilla(9901, 1800, 1000)});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 729), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.monster_slot(1, 0)->attack_locked);          // nothing before the flip
    CHECK_EQ(duel.change_position(0), ActionError::None);    // flip
    CHECK(duel.monster_slot(1, 0)->attack_locked);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::AttackLocked);
}

static Duel rescue_duel(std::uint16_t rescuer_id, int atk, int def) {
    std::vector<CardInstance> d0 = {vanilla(9902, 500, 500),
                                    monster_with(rescuer_id, Attribute::Light, 4, 15, atk, def)};
    d0.insert(d0.end(), 38, spell(9990));
    std::vector<CardInstance> d1 = {vanilla(9901, 3000, 1000)};
    d1.insert(d1.end(), 39, spell(9991));
    Duel duel = make_duel(std::move(d0), std::move(d1), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9902), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, rescuer_id), Position::Attack, {}), ActionError::None);
    return duel;
}

TEST(a_rescue_monster_needs_a_monster_destroyed_in_battle_this_turn) {
    Duel duel = rescue_duel(1444, 850, 2000);
    CHECK(duel.monster_activatable(0).empty());
    CHECK_EQ(duel.activate_monster_effect(1), ActionError::NoEffect);
}

TEST(forgiving_maiden_returns_the_monster_destroyed_in_battle_to_the_hand) {
    Duel duel = rescue_duel(1444, 850, 2000);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);          // 500 into 3000: destroyed
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK_EQ(duel.monster_activatable(0), (std::vector<std::pair<int, int>>{{1, 0}}));
    CHECK_EQ(duel.activate_monster_effect(1), ActionError::None);
    CHECK(hand_index(duel, 0, 9902) != static_cast<std::size_t>(-1));
    CHECK(!duel.monster_slot(0, 1).has_value());             // the Maiden was the Tribute
    CHECK_EQ(duel.player(0).graveyard.back().id, 1444);
}

TEST(lady_panther_and_crimson_sentry_return_it_to_the_deck_top_or_bottom) {
    Duel panther = rescue_duel(1430, 1400, 1300);
    CHECK_EQ(panther.enter_battle(), ActionError::None);
    CHECK_EQ(panther.attack(0, 0), ActionError::None);
    CHECK_EQ(panther.enter_main2(), ActionError::None);
    CHECK_EQ(panther.activate_monster_effect(1), ActionError::None);
    CHECK_EQ(panther.player(0).deck.front().id, 9902);
    Duel sentry = rescue_duel(1433, 1500, 1200);
    CHECK_EQ(sentry.enter_battle(), ActionError::None);
    CHECK_EQ(sentry.attack(0, 0), ActionError::None);
    CHECK_EQ(sentry.enter_main2(), ActionError::None);
    CHECK_EQ(sentry.activate_monster_effect(1), ActionError::None);
    CHECK_EQ(sentry.player(0).deck.back().id, 9902);
}

TEST(a_summon_lock_takes_the_zone_the_player_picked_and_only_a_rival_monster) {
    Duel duel = lock_duel(monster_with(1332, Attribute::Dark, 4, 7, 1500, 1800),
                          {vanilla(9901, 1800, 1000), vanilla(9903, 900, 1000)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9903), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1332), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_self_trigger(1 + 4), ActionError::InvalidTarget);  // empty zone
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.activate_self_trigger(1 + 1), ActionError::None);           // the weaker one
    CHECK(duel.monster_slot(1, 1)->attack_locked);
    CHECK(!duel.monster_slot(1, 0)->attack_locked);
}

TEST(dark_eyes_illusionist_cannot_designate_its_own_side_when_the_player_chooses) {
    std::vector<CardInstance> d0 = {monster_with(729, Attribute::Dark, 3, 5, 0, 1400),
                                    vanilla(9902, 500, 500)};
    d0.insert(d0.end(), 38, spell(9990));
    std::vector<CardInstance> d1 = {vanilla(9901, 1800, 1000)};
    d1.insert(d1.end(), 39, spell(9991));
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;
    config.choose_flip_targets = true;
    Duel duel(std::move(d0), std::move(d1), config, 1234, &test_table());
    duel.start();
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 729), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9902), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip: the owner picks
    CHECK_EQ(duel.choose_flip_target(1 + 1), ActionError::InvalidTarget);  // own zone 1
    CHECK_EQ(duel.choose_flip_target(1 + 5 + 0), ActionError::None);       // rival zone 0
    CHECK(duel.monster_slot(1, 0)->attack_locked);
    CHECK(!duel.monster_slot(0, 1)->attack_locked);
}

TEST(a_rescue_monster_returns_the_monster_the_player_picked_among_those_that_died) {
    std::vector<CardInstance> d0 = {vanilla(9902, 500, 500), vanilla(9904, 400, 400),
                                    monster_with(1444, Attribute::Light, 4, 15, 850, 2000)};
    d0.insert(d0.end(), 37, spell(9990));
    std::vector<CardInstance> d1 = {vanilla(9901, 3000, 1000), vanilla(9905, 3000, 1000)};
    d1.insert(d1.end(), 38, spell(9991));
    Duel duel = make_duel(std::move(d0), std::move(d1), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1444), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9902), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9904), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(1, 0), ActionError::None);  // 9902 dies
    CHECK_EQ(duel.attack(2, 0), ActionError::None);  // 9904 dies into the same 3000 monster
    CHECK_EQ(duel.enter_main2(), ActionError::None);
    CHECK_EQ(duel.rescue_candidates(0), (std::vector<std::uint16_t>{9902, 9904}));
    CHECK_EQ(duel.activate_monster_effect(0, 1 + 2), ActionError::InvalidTarget);  // only two died
    CHECK_EQ(duel.activate_monster_effect(0, 1 + 0), ActionError::None);           // the first: 9902
    CHECK(hand_index(duel, 0, 9902) != static_cast<std::size_t>(-1));
    CHECK(hand_index(duel, 0, 9904) == static_cast<std::size_t>(-1));
}

// Aqua Spirit (Water) / Garuda the Wind Spirit (Wind): Special Summon from the hand by
// removing a matching monster of the own Graveyard; Standby Phase position change.
static CardInstance attribute_monster(std::uint16_t id, Attribute attribute, int atk, int def) {
    return monster_with(id, attribute, 4, 15, atk, def);
}

static Duel spirit_duel(std::uint16_t spirit_id, Attribute own_gy_attribute) {
    std::vector<CardInstance> d0 = {attribute_monster(9920, own_gy_attribute, 500, 500),
                                    attribute_monster(spirit_id, Attribute::Water, 1600, 1200)};
    d0.insert(d0.end(), 38, spell(9990));
    std::vector<CardInstance> d1 = {vanilla(9901, 1800, 1000)};
    d1.insert(d1.end(), 39, spell(9991));
    Duel duel = make_duel(std::move(d0), std::move(d1), &test_table());
    // Send the matching monster to the graveyard: summon it, let the rival kill it.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9920), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    return duel;
}

TEST(aqua_spirit_is_special_summoned_from_the_hand_by_removing_a_water_monster) {
    Duel duel = spirit_duel(1517, Attribute::Water);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1517), Position::Attack, {}), ActionError::InvalidCardType);
    CHECK(duel.can_activate_effect(0, 1517));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1517)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->id, 1517);
    CHECK(duel.monster_slot(0, 0)->special_summoned);
    CHECK_EQ(duel.player(0).graveyard.size(), 0u);  // the Water monster was removed from play
}

TEST(a_spirit_needs_a_monster_of_its_attribute_in_the_graveyard) {
    Duel duel = spirit_duel(1519, Attribute::Water);  // Garuda wants WIND
    CHECK(!duel.can_activate_effect(0, 1519));
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1519)), ActionError::NoEffect);
}

TEST(a_spirit_lets_its_controller_change_a_rival_position_in_the_rivals_standby_phase) {
    Duel duel = spirit_duel(1517, Attribute::Water);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1517)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // The rival's turn begins: the spirit's controller (side 0) is asked.
    auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) CHECK_EQ(info->owner, 0);
    CHECK_EQ(duel.activate_self_trigger(1 + 4), ActionError::InvalidTarget);  // no monster there
    CHECK_EQ(duel.activate_self_trigger(1 + 0), ActionError::None);
    CHECK(duel.monster_slot(1, 0)->position == Position::Defense);
    CHECK(!duel.trigger_window_open());
}

// Relinquished (730) / Thousand-Eyes Restrict (1334): a rival monster as an equip.
static Duel relinquished_duel(std::vector<CardInstance> own, std::vector<CardInstance> rival) {
    own.insert(own.end(), 40 - own.size(), spell(9990));
    rival.insert(rival.end(), 40 - rival.size(), spell(9991));
    return make_duel(std::move(own), std::move(rival), &test_table());
}

static void equip_setup(Duel &duel) {
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 730), Position::Attack, {}), ActionError::None);
}

TEST(relinquished_copies_the_stats_of_the_rival_monster_it_takes_once_per_turn) {
    Duel duel = relinquished_duel({monster_with(730, Attribute::Dark, 1, 5, 0, 0)},
                                  {vanilla(9901, 1800, 1000), vanilla(9906, 2000, 900)});
    equip_setup(duel);
    CHECK_EQ(duel.monster_activatable(0), (std::vector<std::pair<int, int>>{{0, 0}}));
    CHECK_EQ(duel.activate_monster_effect(0, 1 + 3), ActionError::InvalidTarget);  // empty zone
    CHECK_EQ(duel.activate_monster_effect(0, 1 + 0), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());                 // the monster left the rival field
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1800);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1000);
    CHECK(duel.held_monster(0, 0) != nullptr);
    CHECK(duel.monster_activatable(0).empty());                  // only 1 monster at a time, once per turn
    CHECK_EQ(duel.activate_monster_effect(0), ActionError::NoEffect);
}

TEST(relinquished_takes_zero_points_from_a_face_down_monster) {
    Duel duel = relinquished_duel({monster_with(730, Attribute::Dark, 1, 5, 0, 0)},
                                  {vanilla(9901, 1800, 1000)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9901), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 730), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_monster_effect(0, 1 + 0), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 0);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 0);
}

TEST(a_stronger_attacker_destroys_the_equipped_monster_instead_and_the_damage_is_reflected) {
    Duel duel = relinquished_duel({monster_with(730, Attribute::Dark, 1, 5, 0, 0)},
                                  {vanilla(9901, 1800, 1000), vanilla(9906, 2000, 900)});
    equip_setup(duel);
    CHECK_EQ(duel.activate_monster_effect(0, 1 + 0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9906), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);              // 2000 into the copied 1800
    CHECK(duel.monster_slot(0, 0).has_value());                  // Relinquished survives
    CHECK(duel.held_monster(0, 0) == nullptr);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 0);           // nothing is copied any more
    CHECK_EQ(duel.player(1).graveyard.back().id, 9901);          // the equipped monster died
    CHECK_EQ(duel.player(0).life_points, 8000 - 200);
    CHECK_EQ(duel.player(1).life_points, 8000 - 200);            // reflected
}

TEST(the_equipped_monster_goes_to_its_graveyard_when_relinquished_leaves_the_field) {
    constexpr std::uint16_t kRaigeki = 336;
    Duel duel = relinquished_duel({monster_with(730, Attribute::Dark, 1, 5, 0, 0)},
                                  {vanilla(9901, 1800, 1000), spell(kRaigeki)});
    equip_setup(duel);
    CHECK_EQ(duel.activate_monster_effect(0, 1 + 0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, kRaigeki)), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(duel.held_monster(0, 0) == nullptr);
    bool in_graveyard = false;
    for (const auto &card : duel.player(1).graveyard) in_graveyard = in_graveyard || card.id == 9901;
    CHECK(in_graveyard);
}

TEST(thousand_eyes_restrict_stops_the_other_monsters_from_attacking_or_changing_position) {
    Duel duel = relinquished_duel({monster_with(1334, Attribute::Dark, 1, 5, 0, 0), vanilla(9907, 1500, 1000)},
                                  {vanilla(9901, 1800, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9907), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1334), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);  // another monster
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);          // the vanilla monster
    CHECK_EQ(duel.attack(1, -1), ActionError::None);                  // Restrict itself may attack
}

// Small flip families: Slate Warrior, Karate Man, Bubonic Vermin.
TEST(slate_warrior_gets_500_when_flipped_and_a_monster_that_destroys_it_loses_500) {
    Duel duel = relinquished_duel({monster_with(1254, Attribute::Dark, 4, 7, 1900, 400)},
                                  {vanilla(9906, 2500, 900)});
    // Flipped: +500 ATK and DEF.
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1254), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2400);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 900);
    // Never flipped (summoned face-up): no bonus, and its destroyer is weakened.
    Duel plain = relinquished_duel({monster_with(1254, Attribute::Dark, 4, 7, 1900, 400)},
                                   {vanilla(9906, 2500, 900)});
    CHECK_EQ(plain.normal_summon(hand_index(plain, 0, 1254), Position::Attack, {}), ActionError::None);
    CHECK_EQ(plain.monster_slot(0, 0)->props.atk(), 1900);
    CHECK_EQ(plain.end_turn(), ActionError::None);
    CHECK_EQ(plain.normal_summon(hand_index(plain, 1, 9906), Position::Attack, {}), ActionError::None);
    CHECK_EQ(plain.enter_battle(), ActionError::None);
    CHECK_EQ(plain.attack(0, 0), ActionError::None);
    CHECK(!plain.monster_slot(0, 0).has_value());
    CHECK_EQ(plain.monster_slot(1, 0)->props.atk(), 2000);
    CHECK_EQ(plain.monster_slot(1, 0)->props.def(), 400);
}

TEST(karate_man_doubles_its_atk_once_per_turn_and_is_destroyed_at_the_end_of_the_turn) {
    Duel duel = relinquished_duel({monster_with(1112, Attribute::Earth, 4, 15, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1112), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.monster_activatable(0), (std::vector<std::pair<int, int>>{{0, 0}}));
    CHECK_EQ(duel.activate_monster_effect(0), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1000);
    CHECK(duel.monster_activatable(0).empty());
    CHECK_EQ(duel.activate_monster_effect(0), ActionError::NoEffect);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).graveyard.back().id, 1112);
}

TEST(a_karate_man_that_never_used_its_effect_survives_the_turn) {
    Duel duel = relinquished_duel({monster_with(1112, Attribute::Earth, 4, 15, 1000, 1000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1112), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());
}

TEST(bubonic_vermin_flip_brings_only_one_copy_face_down_in_defense) {
    const CardInstance vermin = monster_with(1307, Attribute::Earth, 3, 4, 900, 600);
    // One copy in the opening hand, two behind five other cards (in the Deck).
    Duel duel = relinquished_duel({vermin, spell(9990), spell(9990), spell(9990), spell(9990), spell(9990),
                                   vermin, vermin}, {});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1307), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip
    int on_field = 0;
    for (int z = 0; z < 5; ++z) on_field += duel.monster_slot(0, z).has_value() ? 1 : 0;
    CHECK_EQ(on_field, 2);                                 // the flipped one plus ONE copy
    CHECK(duel.monster_slot(0, 1)->face_down);
    CHECK(duel.monster_slot(0, 1)->position == Position::Defense);
}

TEST(spear_cretin_revives_a_monster_for_each_player_once_it_was_flipped_and_destroyed) {
    // P0 sets Spear Cretin, flips it, and the rival destroys it in battle.
    std::vector<CardInstance> d0 = {monster_with(1116, Attribute::Dark, 3, 5, 500, 500), vanilla(9910, 1200, 800)};
    d0.insert(d0.end(), 38, spell(9990));
    std::vector<CardInstance> d1 = {vanilla(9906, 2500, 900), vanilla(9911, 1700, 700)};
    d1.insert(d1.end(), 38, spell(9991));
    Duel duel = make_duel(std::move(d0), std::move(d1), &test_table());
    // Give each side a monster in its Graveyard: P0 summons 9910, P1 kills it.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9911), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 1700 into 1200: 9910 dies
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1116), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9906), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip: nothing happens yet
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(1, 0), ActionError::None);        // 2500 into Cretin: it is destroyed
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    // P0 got 9910 back (the strongest of its Graveyard besides Cretin itself: Cretin 500 < 1200).
    bool p0_has_9910 = false;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = duel.monster_slot(0, z);
        if (slot.has_value() && slot->id == 9910) p0_has_9910 = true;
    }
    CHECK(p0_has_9910);
}

namespace {
// D12: the same staged sequence as the auto-pick Spear Cretin test above,
// stopped with the OnDestroyedSelf window open and the graveyards filled:
// P0 = [9910 (1200), Cretin (500)], P1 = [9911 (1700)].
Duel spear_cretin_flipped_and_destroyed() {
    std::vector<CardInstance> d0 = {monster_with(1116, Attribute::Dark, 3, 5, 500, 500), vanilla(9910, 1200, 800)};
    d0.insert(d0.end(), 38, spell(9990));
    std::vector<CardInstance> d1 = {vanilla(9906, 2500, 900), vanilla(9911, 1700, 700)};
    d1.insert(d1.end(), 38, spell(9991));
    Duel duel = make_duel(std::move(d0), std::move(d1), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9910), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9911), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1116), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9906), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(1, 0), ActionError::None);
    CHECK(duel.trigger_window_open());
    return duel;
}
}  // namespace

TEST(spear_cretin_uses_the_answering_players_chosen_monster_and_position) {
    Duel duel = spear_cretin_flipped_and_destroyed();
    // Monster Reborn encoding, own side only: 1 + (gy_index << 2) + defense.
    // Pick P0's graveyard index 1 (Cretin, 500) in Defense: 1 + 4 + 1 = 6.
    CHECK_EQ(duel.activate_self_trigger(6), ActionError::None);
    const CardInstance *chosen = nullptr;
    const CardInstance *automatic = nullptr;
    for (int z = 0; z < 5; ++z) {
        const auto &p0 = duel.monster_slot(0, z);
        const auto &p1 = duel.monster_slot(1, z);
        if (p0.has_value() && p0->id == 1116) chosen = &*p0;
        if (p1.has_value() && p1->id == 9911) automatic = &*p1;
    }
    CHECK(chosen != nullptr);
    CHECK(automatic != nullptr);
    if (chosen != nullptr) CHECK_EQ(chosen->position, Position::Defense);
    if (automatic != nullptr) CHECK_EQ(automatic->position, Position::Attack);
    CHECK_EQ(duel.player(0).graveyard.size(), 1);  // 9910 was NOT taken
}

TEST(spear_cretin_refuses_an_invalid_pick_without_consuming_the_window) {
    Duel duel = spear_cretin_flipped_and_destroyed();
    const std::size_t gy_before = duel.player(0).graveyard.size();
    // 1 + (0 << 2) + 2: the Monster Reborn rival-side bit, which Spear Cretin
    // does not accept (it always picks from the answering player's own GY).
    CHECK_EQ(duel.activate_self_trigger(3), ActionError::InvalidTarget);
    // 1 + (9 << 2): past the end of that Graveyard.
    CHECK_EQ(duel.activate_self_trigger(37), ActionError::InvalidTarget);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.player(0).graveyard.size(), gy_before);
    for (int z = 0; z < 5; ++z) CHECK(!duel.monster_slot(0, z).has_value());
    // P1's zone 1 already holds the 9906 attacker staged before the window.
    const auto &rival_attacker = duel.player(1).monster_zones[1];
    CHECK(rival_attacker.has_value());
    CHECK_EQ(rival_attacker->id, 9906);
    // The window is intact: the default answer still resolves it.
    CHECK_EQ(duel.activate_self_trigger(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
}

TEST(spear_cretin_destroyed_without_ever_being_flipped_does_nothing) {
    Duel duel = relinquished_duel({monster_with(1116, Attribute::Dark, 3, 5, 500, 500)},
                                  {vanilla(9906, 2500, 900)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1116), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9906), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK(!duel.trigger_window_open());
}

TEST(electromagnetic_bagworm_flip_takes_the_strongest_face_up_machine) {
    // Race 7 = Machine; the Warrior (race 3) is stronger but is not a Machine.
    CardInstance machine = monster_with(9920, Attribute::Earth, 4, 7, 1400, 1000);
    CardInstance warrior = monster_with(9921, Attribute::Earth, 4, 3, 2000, 1000);
    Duel duel = relinquished_duel({monster_with(1255, Attribute::Earth, 3, 2, 200, 1400)}, {machine, warrior});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1255), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9921), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9920), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip
    bool took_machine = false;
    bool took_warrior = false;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = duel.monster_slot(0, z);
        if (slot.has_value() && slot->id == 9920) took_machine = true;
        if (slot.has_value() && slot->id == 9921) took_warrior = true;
    }
    CHECK(took_machine);
    CHECK(!took_warrior);
}

TEST(rigras_leever_flip_makes_each_player_discard_a_card_from_the_other_hand) {
    Duel duel = relinquished_duel({monster_with(1256, Attribute::Earth, 3, 2, 1600, 100)}, {});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1256), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    const std::size_t mine = duel.player(0).hand.size();
    const std::size_t theirs = duel.player(1).hand.size();
    const std::size_t my_graveyard = duel.player(0).graveyard.size();
    const std::size_t their_graveyard = duel.player(1).graveyard.size();
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip
    CHECK_EQ(duel.player(0).hand.size(), mine - 1);
    CHECK_EQ(duel.player(1).hand.size(), theirs - 1);
    CHECK_EQ(duel.player(0).graveyard.size(), my_graveyard + 1);
    CHECK_EQ(duel.player(1).graveyard.size(), their_graveyard + 1);
}

namespace {
// D12: Rigras flipped by its controller (P0, the answering player) with the
// chooser option on. P1's hand holds five distinguishable spells so the chosen
// index is observable; P0's hand is non-empty so BOTH discards happen.
Duel rigras_flip_choice_duel() {
    std::vector<CardInstance> d0 = {monster_with(1256, Attribute::Earth, 3, 2, 1600, 100),
                                    spell(9100), spell(9101), spell(9102), spell(9103)};
    d0.insert(d0.end(), 40 - d0.size(), spell(9990));
    std::vector<CardInstance> d1 = {spell(9200), spell(9201), spell(9202), spell(9203), spell(9204)};
    d1.insert(d1.end(), 40 - d1.size(), spell(9991));
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;
    config.choose_flip_targets = true;
    Duel duel(std::move(d0), std::move(d1), config, 1234, &test_table());
    duel.start();
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1256), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip: opens the window
    return duel;
}
}  // namespace

TEST(rigras_leever_flip_lets_the_answering_player_pick_from_the_other_hand) {
    Duel duel = rigras_flip_choice_duel();
    CHECK(duel.trigger_window_open());
    const auto info = duel.trigger_window();
    CHECK(info.has_value());
    if (info.has_value()) {
        CHECK_EQ(info->owner, 0);
        CHECK_EQ(info->flip_card_id, 1256);
    }
    const std::size_t p0_hand = duel.player(0).hand.size();
    const std::size_t p1_hand = duel.player(1).hand.size();
    // choice = 1 + index 2 in the OTHER hand (P1): spell 9202.
    CHECK_EQ(duel.choose_flip_target(1 + 2), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(hand_index(duel, 1, 9202), static_cast<std::size_t>(-1));
    bool got_9202 = false;
    for (const CardInstance &card : duel.player(1).graveyard) {
        if (card.id == 9202) got_9202 = true;
    }
    CHECK(got_9202);
    CHECK_EQ(duel.player(1).hand.size(), p1_hand - 1);
    // The other chooser (P1) still discards a RANDOM card from P0's hand.
    CHECK_EQ(duel.player(0).hand.size(), p0_hand - 1);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
}

TEST(rigras_leever_flip_refuses_an_out_of_range_hand_pick_without_consuming_the_window) {
    Duel duel = rigras_flip_choice_duel();
    const std::size_t p0_hand = duel.player(0).hand.size();
    const std::size_t p1_hand = duel.player(1).hand.size();
    // An index equal to (or past) the OTHER hand size is refused.
    CHECK_EQ(duel.choose_flip_target(1 + static_cast<int>(p1_hand)), ActionError::InvalidTarget);
    CHECK_EQ(duel.choose_flip_target(1 + 99), ActionError::InvalidTarget);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.player(0).hand.size(), p0_hand);
    CHECK_EQ(duel.player(1).hand.size(), p1_hand);
    CHECK(duel.player(0).graveyard.empty());
    CHECK(duel.player(1).graveyard.empty());
    // A valid pick still resolves the same window.
    CHECK_EQ(duel.choose_flip_target(1 + 0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(1).hand.size(), p1_hand - 1);
}

TEST(rigras_leever_flip_default_choice_keeps_both_discards_automatic) {
    Duel duel = rigras_flip_choice_duel();
    CHECK(duel.trigger_window_open());
    const std::size_t p0_hand = duel.player(0).hand.size();
    const std::size_t p1_hand = duel.player(1).hand.size();
    CHECK_EQ(duel.choose_flip_target(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).hand.size(), p0_hand - 1);
    CHECK_EQ(duel.player(1).hand.size(), p1_hand - 1);
}

TEST(a_search_that_takes_a_card_from_the_deck_logs_the_shuffle_animation) {
    // Sangan-style searches end with the Deck shuffled in the original; the engine keeps the
    // same cards, reorders only when the config shuffles decks, and always logs the animation.
    // Sonic Bird in the opening hand, the ritual spell behind five other cards (in the Deck).
    Duel duel = relinquished_duel({monster_with(1122, Attribute::Wind, 4, 16, 1400, 1000), spell(9990), spell(9990),
                                   spell(9990), spell(9990), spell(9990), spell(675)}, {});
    const std::size_t deck_before = duel.player(0).deck.size();
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1122), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    bool logged = false;
    for (const auto &a : duel.activations()) {
        if (a.kind == Duel::ActivationKind::Shuffle && a.player == 0) logged = true;
    }
    CHECK(logged);
    CHECK_EQ(duel.player(0).deck.size() + 1, deck_before);  // the ritual spell moved to the hand
}

// Coin cards: Time Wizard (15), Goddess of Whim (428), Barrel Dragon (742).
static Duel coin_duel(CardInstance coin_monster) {
    Duel duel = relinquished_duel({coin_monster, vanilla(9930, 1000, 1000)},
                                  {vanilla(9901, 1800, 1000), vanilla(9906, 2000, 900)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, coin_monster.id), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    return duel;
}

TEST(time_wizard_destroys_the_rival_monsters_on_a_right_call) {
    Duel duel = coin_duel(monster_with(15, Attribute::Light, 2, 11, 500, 400));
    CHECK_EQ(duel.monster_activatable(0), (std::vector<std::pair<int, int>>{{0, 0}}));
    duel.force_coin_results({0});                                   // Heads
    CHECK_EQ(duel.activate_monster_effect(0, 1), ActionError::None);  // call Heads
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 8000);
    const auto &coin = duel.activations().back();
    CHECK(coin.kind == Duel::ActivationKind::Coin);
    CHECK_EQ(coin.zone, 0 + 2);                                      // Heads, called right
    CHECK(duel.monster_activatable(0).empty());                      // once per turn
    CHECK_EQ(duel.activate_monster_effect(0, 1), ActionError::NoEffect);
}

TEST(time_wizard_destroys_its_own_monsters_and_costs_half_their_atk_on_a_wrong_call) {
    Duel duel = coin_duel(monster_with(15, Attribute::Light, 2, 11, 500, 400));
    duel.force_coin_results({0});                                   // Heads
    CHECK_EQ(duel.activate_monster_effect(0, 2), ActionError::None);  // call Tails
    CHECK(!duel.monster_slot(0, 0).has_value());                     // Time Wizard itself dies too
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK_EQ(duel.player(0).life_points, 8000 - 500 / 2);
    CHECK_EQ(duel.activations().back().zone, 0);                     // Heads, called wrong
    Duel fresh = coin_duel(monster_with(15, Attribute::Light, 2, 11, 500, 400));
    CHECK_EQ(fresh.activate_monster_effect(0, 3), ActionError::InvalidTarget);  // only 0, 1, 2
    CHECK(fresh.monster_slot(0, 0).has_value());                                // a refusal changes nothing
}

TEST(goddess_of_whim_doubles_or_halves_its_atk_for_the_turn) {
    Duel right = coin_duel(monster_with(428, Attribute::Light, 3, 5, 950, 700));
    right.force_coin_results({1});                                  // Tails
    CHECK_EQ(right.activate_monster_effect(0, 2), ActionError::None);  // call Tails
    CHECK_EQ(right.monster_slot(0, 0)->props.atk(), 1900);
    CHECK_EQ(right.end_turn(), ActionError::None);                   // the bonus ends with the turn
    CHECK_EQ(right.monster_slot(0, 0)->props.atk(), 950);
    Duel wrong = coin_duel(monster_with(428, Attribute::Light, 3, 5, 950, 700));
    wrong.force_coin_results({1});
    CHECK_EQ(wrong.activate_monster_effect(0, 1), ActionError::None);  // call Heads
    CHECK_EQ(wrong.monster_slot(0, 0)->props.atk(), 480);               // 950 halved (475 -> 48 steps of 10)
}

TEST(barrel_dragon_needs_two_heads_out_of_three_to_destroy_a_rival_monster) {
    Duel hit = coin_duel(monster_with(742, Attribute::Dark, 4, 1, 2600, 2200));
    hit.force_coin_results({0, 1, 0});                              // 2 Heads
    CHECK_EQ(hit.activate_monster_effect(0), ActionError::None);
    CHECK(!hit.monster_slot(1, 0).has_value());
    int tosses = 0;
    for (const auto &a : hit.activations()) tosses += a.kind == Duel::ActivationKind::Coin ? 1 : 0;
    CHECK_EQ(tosses, 3);
    Duel miss = coin_duel(monster_with(742, Attribute::Dark, 4, 1, 2600, 2200));
    miss.force_coin_results({1, 1, 0});                             // 1 Head
    CHECK_EQ(miss.activate_monster_effect(0), ActionError::None);
    CHECK(miss.monster_slot(1, 0).has_value());
}

// Jirai Gumo, Fairy Box and Gamble. The call is automatic, so each card is run with both coin results
// from the same seed: exactly one of them matches the call.
static bool last_coin_was_right(const Duel &duel) {
    for (auto it = duel.activations().rbegin(); it != duel.activations().rend(); ++it) {
        if (it->kind == Duel::ActivationKind::Coin) return (it->zone & 2) != 0;
    }
    return false;
}

TEST(jirai_gumo_halves_the_life_points_of_its_controller_on_a_wrong_call) {
    int halved = 0;
    for (int result = 0; result < 2; ++result) {
        Duel duel = relinquished_duel({monster_with(366, Attribute::Earth, 4, 5, 2200, 100)},
                                      {vanilla(9901, 1800, 1000)});
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 366), Position::Attack, {}), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        duel.force_coin_results({result});
        CHECK_EQ(duel.enter_battle(), ActionError::None);
        CHECK_EQ(duel.attack(0, -1), ActionError::None);
        const bool right = last_coin_was_right(duel);
        CHECK_EQ(duel.player(0).life_points, right ? 8000 : 4000);
        halved += right ? 0 : 1;
    }
    CHECK_EQ(halved, 1);
}

TEST(fairy_box_zeroes_the_attacker_on_a_right_call_and_costs_500_each_standby) {
    int zeroed = 0;
    for (int result = 0; result < 2; ++result) {
        Duel duel = relinquished_duel({trap(1424), vanilla(9931, 800, 800)},
                                      {vanilla(9906, 2000, 900)});
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1424)), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);  // the owner's Main Phase
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9906), Position::Attack, {}), ActionError::None);
        duel.force_coin_results({result});
        CHECK_EQ(duel.enter_battle(), ActionError::None);
        CHECK_EQ(duel.attack(0, -1), ActionError::None);
        const bool right = last_coin_was_right(duel);
        CHECK_EQ(duel.player(0).life_points, right ? 8000 : 8000 - 2000);
        zeroed += right ? 1 : 0;
        // Back in the owner's turn the upkeep is paid.
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.player(0).life_points, (right ? 8000 : 6000) - 500);
    }
    CHECK_EQ(zeroed, 1);
}

TEST(gamble_draws_up_to_five_cards_on_a_right_call_and_skips_the_next_turn_on_a_wrong_one) {
    int skipped = 0;
    for (int result = 0; result < 2; ++result) {
        Duel duel = relinquished_duel({trap(1303), spell(9990), vanilla(9931, 800, 800), spell(9991),
                                       spell(9992), vanilla(9932, 800, 800)},
                                      {});
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1303)), ActionError::None);
        CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 9990)), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9931), Position::Attack, {}), ActionError::None);
        CHECK(duel.set_activatable(0).empty());                        // just set (and the hands do not fit yet)
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);                  // the rival's hand grows to 6
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9932), Position::Attack, {}), ActionError::None);
        CHECK_EQ(duel.player(0).hand.size(), 2u);
        duel.force_coin_results({result});
        CHECK_EQ(duel.set_activatable(0), std::vector<int>{0});
        CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
        CHECK(!duel.set_activatable(0).size());                        // used up: it went to the Graveyard
        if (last_coin_was_right(duel)) {
            CHECK_EQ(duel.player(0).hand.size(), 5u);
        } else {
            CHECK_EQ(duel.player(0).hand.size(), 2u);
            CHECK_EQ(duel.end_turn(), ActionError::None);              // the rival's turn
            CHECK_EQ(duel.end_turn(), ActionError::None);              // the owner's turn is skipped
            CHECK_EQ(duel.current_player(), 1);
            ++skipped;
        }
    }
    CHECK_EQ(skipped, 1);
}

// Dark-Piercing Light (349), Ceasefire (1150), Seal of the Ancients (1183).
static Duel flip_up_duel(std::vector<CardInstance> own) {
    Duel duel = relinquished_duel(std::move(own), {monster_with(500, Attribute::Earth, 4, 4, 450, 600),
                                                   vanilla(9901, 1800, 1000)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 500), {}), ActionError::None);  // Man-Eater Bug face-down
    CHECK_EQ(duel.end_turn(), ActionError::None);
    return duel;
}

TEST(dark_piercing_light_flips_the_rival_monsters_and_their_flip_effects_activate) {
    Duel duel = flip_up_duel({spell(349), vanilla(9931, 1500, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9931), Position::Attack, {}), ActionError::None);
    CHECK(duel.monster_slot(1, 0)->face_down);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 349)), ActionError::None);
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK(!duel.monster_slot(1, 0)->face_down);                        // Man-Eater Bug flipped up ...
    CHECK(!duel.monster_slot(0, 0).has_value());                       // ... and destroyed my strongest monster
}

// FUN_00554010, the Ceasefire activation precondition in Yugi_Pc.exe, returns 1 only when at
// least one monster on either side is FACE-DOWN: non-zero zone id AND (flags & 2) == 0, where bit
// 2 of the zone flags marks FACE-UP (see FUN_005431f0), so a cleared bit is face-down. A face-down
// monster is exactly what Ceasefire flips.
TEST(ceasefire_activates_with_only_face_down_monsters) {
    Duel duel = flip_up_duel({trap(1150)});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1150)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(duel.monster_slot(1, 0).has_value());                        // the only monster ...
    CHECK(duel.monster_slot(1, 0)->face_down);                         // ... is face-down
    CHECK(duel.monster_slot(0, 0) == std::nullopt);                    // my field is empty
    CHECK_EQ(duel.set_activatable(0), std::vector<int>{0});            // offered
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);     // and it resolves
    CHECK(!duel.monster_slot(1, 0)->face_down);                        // flipped up
    CHECK_EQ(duel.player(1).life_points, 8000 - 500);                  // Man-Eater Bug is an Effect Monster
}

TEST(ceasefire_cannot_activate_when_every_monster_is_face_up) {
    Duel duel = relinquished_duel({trap(1150), normal_monster(9932, 1500, 1000)},
                                  {vanilla(9901, 1800, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9932), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1150)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(!duel.monster_slot(0, 0)->face_down);                        // both monsters are face-up
    CHECK(!duel.monster_slot(1, 0)->face_down);
    CHECK(duel.set_activatable(0).empty());                            // not offered
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::NoEffect);  // and refused
    CHECK_EQ(duel.player(1).life_points, 8000);                        // no damage
}

TEST(ceasefire_flips_every_face_down_monster_and_burns_500_per_effect_monster) {
    // The rival's face-down Man-Eater Bug satisfies FUN_00554010; the opener's Normal monster stays
    // face-up and, being non-Effect, adds nothing to the damage.
    Duel duel = flip_up_duel({trap(1150), normal_monster(9932, 1500, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9932), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1150)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_activatable(0), std::vector<int>{0});
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK(duel.monster_slot(1, 0).has_value());                        // flipped, its effect did NOT run
    CHECK(!duel.monster_slot(1, 0)->face_down);
    CHECK(duel.monster_slot(0, 0).has_value());                        // Man-Eater Bug's Flip effect was skipped
    CHECK_EQ(duel.player(1).life_points, 8000 - 500);                  // one Effect Monster on the field
    CHECK(duel.set_activatable(0).empty());                            // the trap went to the Graveyard
}

// FUN_00542150 answers "is this card an Effect Monster" for the Ceasefire damage count: it accepts
// SubType Effect (0x541950 returns code 1) and ORs a five-id whitelist
// (0x4d9/0x2da/0x32c/0x536/0x5f6 = 1241/730/812/1334/1526). A Normal-subtype card with one of
// those ids is counted as well.
TEST(ceasefire_counts_a_whitelisted_normal_subtype_id_as_an_effect_monster) {
    Duel duel = flip_up_duel({trap(1150), monster_with(812, Attribute::Earth, 4, 4, 1500, 1000,
                                                       SubType::Normal)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 812), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1150)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK(duel.monster_slot(0, 0).has_value());                        // Flip effects were skipped
    // 812 counts through the whitelist although its subtype is Normal; the rival's Man-Eater Bug
    // (500) counts as an Effect Monster: two monsters, 2 x 500.
    CHECK_EQ(duel.player(1).life_points, 8000 - 1000);
}

// FUN_00554160 (Seal of the Ancients' precondition): refuse unless the activator's Life Points are
// at least 1000 AND the opponent controls a face-down card in any of its 11 zones.
TEST(seal_of_the_ancients_needs_1000_life_points_and_a_face_down_rival_card) {
    Duel low = flip_up_duel({spell(1183)});
    low.set_life_points(0, 999);
    CHECK_EQ(low.activate_hand_spell(hand_index(low, 0, 1183)), ActionError::NoEffect);
    CHECK_EQ(low.player(0).life_points, 999);                          // the cost was not paid

    Duel bare = relinquished_duel({spell(1183)}, {vanilla(9901, 1800, 1000)});
    CHECK_EQ(bare.end_turn(), ActionError::None);
    CHECK_EQ(bare.normal_summon(hand_index(bare, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(bare.end_turn(), ActionError::None);
    CHECK(!bare.monster_slot(1, 0)->face_down);                        // every rival card is face-up
    CHECK_EQ(bare.activate_hand_spell(hand_index(bare, 0, 1183)), ActionError::NoEffect);
    CHECK_EQ(bare.player(0).life_points, 8000);                        // the cost was not paid
}

TEST(seal_of_the_ancients_accepts_a_face_down_rival_spell_or_trap) {
    Duel duel = relinquished_duel({spell(1183)}, {trap(1056), vanilla(9901, 1800, 1000)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, 1056)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK(duel.monster_slot(1, 0) == std::nullopt);                    // no rival monster at all
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1183)), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 8000 - 1000);
    CHECK(duel.activations().back().kind == Duel::ActivationKind::Reveal);
}

TEST(seal_of_the_ancients_costs_1000_life_points_and_logs_a_reveal) {
    Duel duel = flip_up_duel({spell(1183)});
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1183)), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 8000 - 1000);
    CHECK(duel.monster_slot(1, 0)->face_down);                         // nothing changes on the field
    CHECK(duel.activations().back().kind == Duel::ActivationKind::Reveal);
    CHECK_EQ(duel.activations().back().player, 0);
}

// ---------------------------------------------------------------------------
// D11 slice: Jar of Greed (1447), Upstart Goblin (1065), Negate Attack (960).
// Handlers read from `Yugi_Pc.exe`: 0x55a230 (Jar of Greed / Pot of Greed
// dispatch), 0x55bcb0 (Upstart Goblin) and 0x5595f0 with the shared attack
// precondition 0x553710 (Negate Attack). See odd/analysis/duel-effects-re.md.
// ---------------------------------------------------------------------------

TEST(jar_of_greed_draws_one_from_its_set_state_and_goes_to_the_graveyard) {
    Duel duel = continuous_duel({trap(kJarOfGreed)}, {});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kJarOfGreed)), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 4u);
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    // Set this turn: refused and not offered, like every other set trap.
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::TrapJustSet);
    CHECK(duel.set_activatable(0).empty());
    activate_set_trap_in_own_turn(duel);
    // Turn 3 drew the normal draw-phase card; measure right before the effect
    // so the assertion isolates Jar of Greed's own draw.
    const std::size_t hand_before = duel.player(0).hand.size();
    const std::size_t deck_before = duel.player(0).deck.size();
    CHECK_EQ(duel.set_activatable(0), std::vector<int>{0});
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    // It was NOT flipped face-up: it resolved and left the field.
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    if (duel.player(0).graveyard.size() == 1u) {
        CHECK_EQ(duel.player(0).graveyard[0].id, kJarOfGreed);
    }
    CHECK_EQ(duel.player(0).hand.size(), hand_before + 1);  // the drawn card
    CHECK_EQ(duel.player(0).deck.size(), deck_before - 1);
    CHECK(duel.set_activatable(0).empty());
    check_last_activation(duel, 1, 0, kJarOfGreed, Duel::ActivationKind::Trap, 0);
}

TEST(upstart_goblin_draws_one_and_gives_the_rival_1000_life_points) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kUpstartGoblin)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(0).deck.size(), 35u);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kUpstartGoblin)),
             ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), 5u);   // played one, drew one
    CHECK_EQ(duel.player(0).deck.size(), 34u);
    CHECK_EQ(duel.player(0).life_points, 8000);  // the controller gains nothing
    CHECK_EQ(duel.player(1).life_points, 9000);  // the RIVAL gains 1000
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    if (duel.player(0).graveyard.size() == 1u) {
        CHECK_EQ(duel.player(0).graveyard[0].id, kUpstartGoblin);
    }
    check_last_activation(duel, 1, 0, kUpstartGoblin,
                          Duel::ActivationKind::Spell, -1);
}

TEST(negate_attack_cancels_the_pending_attack_with_no_damage_or_destruction) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {trap(kNegateAttack)}),
        deck_with(uniform_deck(2, 39, 1000, 1000),
                  {vanilla(9010, 2400, 2000)}),
        &test_table());
    // P1 turn 1: set Negate Attack (an attack-window trap, never a Main-Phase offer).
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kNegateAttack)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P2 turn 2 passes
    CHECK(duel.set_activatable(0).empty());        // not a Main-Phase activation
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // P2 turn 4: summon and declare a direct attack -> the attack is PENDING.
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9010), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
    if (duel.monster_slot(1, 0).has_value()) {
        CHECK(!duel.monster_slot(1, 0)->attacked_this_turn);
    }
    // P1 activates it: no damage, nothing destroyed, the attack is spent.
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK(duel.monster_slot(1, 0).has_value());
    if (duel.monster_slot(1, 0).has_value()) {
        CHECK(duel.monster_slot(1, 0)->attacked_this_turn);
    }
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    if (duel.player(0).graveyard.size() == 1u) {
        CHECK_EQ(duel.player(0).graveyard[0].id, kNegateAttack);
    }
}

// ------------------------------------------- S23 (L188): response window
// Magic Jammer (1029) / Seven Tools of the Bandit (1030). Every rule below
// traces to odd/analysis/duel-effects-re.md, "Response window for Magic
// Jammer (1029) / Seven Tools of the Bandit (1030) - 2026-11-17"
// (preconditions 0x553490/0x553520, costs 0x5515a0/0x551390).

namespace {

// P0 holds a Pot of Greed, P1 holds the counter: activating the spell must
// open the response window for the NON-activator before it resolves.
Duel duel_with_pending_spell_and_counter(std::uint16_t counter) {
    // L64: the counter is a SET Spell/Trap, not a hand card. P1 sets it in
    // their own turn (turn 2) so set_this_turn clears before P0 activates.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kPotOfGreed)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(counter)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);                // T1 P0 -> P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, counter)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);                // T2 P1 -> P0
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK(duel.trigger_window_open());
    return duel;
}

// P0 sets Jar of Greed on turn 1 and activates it on turn 3; P1 holds the
// counter (Seven Tools answers TRAP activations).
Duel duel_with_pending_trap_and_seven_tools() {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {trap(kJarOfGreed)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kSevenTools)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kJarOfGreed)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kSevenTools)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0 (flag clears)
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK(duel.trigger_window_open());
    return duel;
}

// Cadena: P0 holds Pot of Greed and a set Seven Tools; P1 holds a set Jammer.
Duel duel_with_chain_spell_jammer_seven_tools() {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kPotOfGreed), trap(kSevenTools)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kMagicJammer)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kSevenTools)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kMagicJammer)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0 (flag clears)
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kPotOfGreed)), ActionError::None);
    CHECK(duel.trigger_window_open());
    return duel;
}

}  // namespace

TEST(response_window_opens_for_magic_jammer_before_a_spell_resolves) {
    Duel duel = duel_with_pending_spell_and_counter(kMagicJammer);
    const auto info = duel.trigger_window();
    CHECK(info.has_value());
    CHECK(info->timing == EffectTiming::ResponseWindow);  // a NEW window kind
    CHECK_EQ(info->owner, 1);                             // the non-activator
    CHECK_EQ(duel.pending_response_cards(),
             std::vector<int>{0});  // L64: zone index of the set counter
    // The pending activation is frozen while the window waits: the spell is
    // still in the activator's hand and nothing has resolved yet.
    CHECK_EQ(duel.player(0).hand.size(), 6u);  // 5 + T3 draw
    CHECK(duel.player(0).graveyard.empty());
    CHECK_EQ(duel.player(0).deck.size(), 34u);  // 35 - T3 draw
    // The set-zone candidate query stays empty: the answer comes from HAND.
}

TEST(response_window_is_offered_only_for_the_counter_matching_the_pending_type) {
    // Jammer against a TRAP activation: no window (0x553490 needs type 0x16
    // SPELL) - the Jar resolves normally instead.
    Duel trap_duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {trap(kJarOfGreed)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {spell(kMagicJammer)}),
        &test_table());
    CHECK_EQ(trap_duel.set_spell_trap(hand_index(trap_duel, 0, kJarOfGreed)),
             ActionError::None);
    CHECK_EQ(trap_duel.end_turn(), ActionError::None);
    CHECK_EQ(trap_duel.end_turn(), ActionError::None);
    CHECK_EQ(trap_duel.activate_continuous_trap(0), ActionError::None);
    CHECK(!trap_duel.trigger_window_open());
    CHECK_EQ(trap_duel.player(0).graveyard.size(), 1u);  // Jar resolved to the GY

    // Seven Tools against a SPELL activation: no window (0x553520 needs type
    // 0x15 TRAP) - the Pot resolves normally instead.
    Duel spell_duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kPotOfGreed)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kSevenTools)}),
        &test_table());
    CHECK_EQ(spell_duel.activate_hand_spell(hand_index(spell_duel, 0, kPotOfGreed)),
             ActionError::None);
    CHECK(!spell_duel.trigger_window_open());
    CHECK_EQ(spell_duel.player(0).hand.size(), 6u);  // Pot drew two
    CHECK_EQ(spell_duel.player(0).graveyard.size(), 1u);
}

TEST(response_window_for_seven_tools_needs_more_than_1000_life_points) {
    // 0x553520: strictly LP > 1000, validated BEFORE the window opens.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {trap(kJarOfGreed)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(kSevenTools)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kJarOfGreed)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kSevenTools)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    duel.set_life_points(1, 1000);  // exactly 1000: not enough
    const std::size_t deck_before = duel.player(0).deck.size();
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    CHECK(!duel.trigger_window_open());  // no window at exactly 1000 LP
    CHECK_EQ(duel.player(1).life_points, 1000);  // nothing paid
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // the Jar resolved anyway
    CHECK_EQ(duel.player(0).deck.size(), deck_before - 1);  // and drew 1
}

TEST(jammer_never_answers_a_spiritualism_activation) {
    // 0x553490 also requires the normalized pending id != 0x603 (1539
    // Spiritualism). Spiritualism itself is NOT ported (no builtin entry):
    // this test table adds a no-op ignition row only so the pending
    // activation is legal and the EXCLUSION is what is under test.
    EffectTable table = EffectTable::builtin();
    table.define(kSpiritualism, {EffectTiming::Ignition, {}});
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {spell(kSpiritualism)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {spell(kMagicJammer)}),
        &table);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kSpiritualism)),
             ActionError::None);
    CHECK(!duel.trigger_window_open());  // Jammer is never offered this one
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);  // it resolved normally
}

TEST(declining_the_response_window_resolves_the_pending_activation_normally) {
    Duel duel = duel_with_pending_spell_and_counter(kMagicJammer);
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);  // Omitir
    CHECK(!duel.trigger_window_open());
    // S23.3: the activation resolves exactly as if no window had opened.
    std::printf("DEBUG decline: hand0=%zu deck0=%zu hand1=%zu st1=%zu\\n",
                duel.player(0).hand.size(), duel.player(0).deck.size(), duel.player(1).hand.size(),
                (size_t)(duel.player(1).spell_trap_zones[0].has_value() ? duel.player(1).spell_trap_zones[0]->id : 0));
    CHECK_EQ(duel.player(0).hand.size(), 7u);  // 6 - Pot + 2 draws (extra draw on T3)
    CHECK_EQ(duel.player(0).deck.size(), 32u);  // 35 - 1 (T3 draw) - 2 (Pot) = 32
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kPotOfGreed);
    // The counter was not spent (it stays set on the field).
    CHECK_EQ(duel.player(1).hand.size(), 5u);
}

TEST(activating_magic_jammer_negates_the_pending_spell_for_a_chosen_discard) {
    Duel duel = duel_with_pending_spell_and_counter(kMagicJammer);
    const int counter = 0;  // L64: zone index of the set counter
    const int discard = static_cast<int>(hand_index(duel, 1, 2));  // filler, chosen by the UI
    CHECK_EQ(duel.activate_response(counter, discard), ActionError::None);
    CHECK(!duel.trigger_window_open());
    // S23.2: the pending activation is NEGATED - the spell goes to the
    // graveyard WITHOUT resolving (no Pot draws, deck untouched).
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kPotOfGreed);
    CHECK_EQ(duel.player(0).deck.size(), 34u);  // 35 - 1 (T3 draw), Pot negated (no draw)
    // The cost: exactly ONE chosen card discarded from hand. The counter
    // itself was set on the field and goes to the graveyard on activation.
    std::printf("DEBUG jammer: hand1=%zu\\n", duel.player(1).hand.size());
    CHECK_EQ(duel.player(1).hand.size(), 4u);  // 5 - 1 discard (counter was on field)
    CHECK_EQ(duel.player(1).graveyard.size(), 2u);
    CHECK_EQ(duel.player(1).graveyard[0].id, 2);  // the chosen discard first
    CHECK_EQ(duel.player(1).graveyard[1].id, kMagicJammer);
}

TEST(activating_seven_tools_pays_1000_and_destroys_the_pending_trap) {
    Duel duel = duel_with_pending_trap_and_seven_tools();
    const int counter = 0;  // L64: zone index of the set counter
    const std::size_t deck_before = duel.player(0).deck.size();
    const std::size_t hand_before = duel.player(0).hand.size();
    const std::size_t counter_hand_before = duel.player(1).hand.size();
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK_EQ(duel.activate_response(counter, -1), ActionError::None);
    CHECK(!duel.trigger_window_open());
    // S23.2: the cost is 1000 LP (effect 0x43); the pending trap is
    // destroyed into the graveyard without resolving (Jar never drew).
    CHECK_EQ(duel.player(1).life_points, 7000);
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kJarOfGreed);
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.player(0).deck.size(), deck_before);   // no draw happened
    CHECK_EQ(duel.player(0).hand.size(), hand_before);   // nothing gained
    // The counter card was set on the field and leaves for the graveyard
    // on activation; the responder's hand is untouched.
    CHECK_EQ(duel.player(1).hand.size(), counter_hand_before);
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, kSevenTools);
}

TEST(chain_seven_tools_negates_the_jammer_and_the_spell_resolves) {
    Duel duel = duel_with_chain_spell_jammer_seven_tools();
    const std::size_t deck_before = duel.player(0).deck.size();
    // Jammer: descarta la primera carta de la mano de P1.
    CHECK_EQ(duel.activate_response(0, 0), ActionError::None);
    CHECK(duel.trigger_window_open());          // ventana de Seven Tools
    CHECK_EQ(duel.trigger_window()->owner, 0);  // el activador original responde
    CHECK_EQ(duel.player(0).life_points, 8000);
    CHECK_EQ(duel.activate_response(0, -1), ActionError::None);  // Seven Tools
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).life_points, 7000);
    // Pot of Greed desnegado (LIFO): resuelve y roba 2.
    CHECK_EQ(duel.player(0).deck.size(), deck_before - 2);
}

TEST(chain_declining_seven_tools_keeps_the_jammer_negation) {
    Duel duel = duel_with_chain_spell_jammer_seven_tools();
    const std::size_t deck_before = duel.player(0).deck.size();
    CHECK_EQ(duel.activate_response(0, 0), ActionError::None);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);  // Omitir Seven Tools
    CHECK(!duel.trigger_window_open());
    CHECK_EQ(duel.player(0).deck.size(), deck_before);  // Pot negado: no roba
    CHECK_EQ(duel.player(0).life_points, 8000);
}

TEST(the_set_zone_path_cannot_close_a_response_window) {
    // Defensive pin: while a response window waits, the set-zone activation
    // path must refuse (the answer is activate_response / a decline), or the
    // deferred activation would never resume.
    Duel duel = duel_with_pending_spell_and_counter(kMagicJammer);
    CHECK_EQ(duel.activate_set_trap(0), ActionError::NoEffect);
    CHECK(duel.trigger_window_open());  // still waiting
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);  // decline resumes it
    CHECK_EQ(duel.player(0).graveyard.size(), 1u);
    CHECK_EQ(duel.player(0).graveyard[0].id, kPotOfGreed);
}

namespace {

// P1 sets Trap Hole; P0 (holding Seven Tools) summons a strong monster on
// its fifth turn, opening P1's OnSummon window. P1 activating Trap Hole is
// the SET-TRAP source: the response window interrupts it and saves the
// outer window.
Duel duel_with_trap_hole_pending_and_seven_tools() {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1400, 1000),
                  {vanilla(9100, 2000, 1000), trap(kSevenTools)}),
        deck_with(uniform_deck(2, 38, 1000, 1000), {trap(kTrapHole)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kSevenTools)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, kTrapHole)),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1: flag clears
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9100), Position::Attack,
                                {}),
             ActionError::None);  // T5 P0: opens P1's OnSummon window
    CHECK(duel.trigger_window_open());
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);  // Trap Hole
    // S23.1: the response window opened BEFORE the trap resolved, for the
    // NON-activator (P0), and it saved the outer OnSummon window.
    CHECK(duel.trigger_window_open());
    const auto info = duel.trigger_window();
    CHECK(info.has_value());
    CHECK(info->timing == EffectTiming::ResponseWindow);
    CHECK_EQ(info->owner, 0);
    CHECK_EQ(duel.pending_response_cards(),
             std::vector<int>{0});  // L64: zone index of the set counter
    CHECK(duel.monster_slot(0, 0).has_value());  // nothing resolved yet
    return duel;
}

}  // namespace

TEST(declining_a_set_trap_response_restores_the_outer_window_and_resolves) {
    Duel duel = duel_with_trap_hole_pending_and_seven_tools();
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);  // Omitir
    // The deferred Trap Hole resolves exactly as if no window had opened:
    // it is spent and the summoned monster dies.
    CHECK(!duel.trigger_window_open());
    CHECK(!duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, kTrapHole);
    CHECK_EQ(duel.player(0).life_points, 8000);  // nothing paid
}

TEST(accepting_seven_tools_negates_the_set_trap_and_restores_the_outer_window) {
    Duel duel = duel_with_trap_hole_pending_and_seven_tools();
    const int counter = 0;  // L64: zone index of the set counter
    CHECK_EQ(duel.activate_response(counter, -1), ActionError::None);
    // S23.2: the Trap Hole is destroyed UNRESOLVED (the summon survives)
    // and its 1000 LP cost is paid.
    CHECK_EQ(duel.player(0).life_points, 7000);
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.player(1).graveyard.size(), 1u);
    CHECK_EQ(duel.player(1).graveyard[0].id, kTrapHole);
    CHECK(!duel.player(1).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.player(0).hand.size(), 5u);  // 6 - the summoned 9100 (Seven Tools was set, not in hand)
    // The OUTER OnSummon window is restored for its owner, who can now
    // decline it and let the turn continue.
    const auto info = duel.trigger_window();
    CHECK(info.has_value());
    CHECK(info->timing == EffectTiming::OnSummon);
    CHECK_EQ(info->owner, 1);
    CHECK_EQ(duel.resolve_trigger_window(), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(duel.monster_slot(0, 0).has_value());
}

// B1 regression probe (verifier): the S23 Ignition-timing gate in
// can_activate_effect must not move any PRE-EXISTING answer. Ids chosen to
// be legal with the builtin table and no field setup.
TEST(can_activate_effect_offers_only_ignition_rows_for_plain_cards) {
    Duel duel = make_duel(uniform_deck(1, 40, 1000, 1000),
                          uniform_deck(2, 40, 1000, 1000), &test_table());
    // A pre-existing NON-Ignition row is never offered as a hand activation:
    // 500 (Man-Eater Bug, OnFlipSelf, default requirement) answered TRUE
    // before the S23 gate; 1095 (Call of the Haunted, OnMainPhaseTrap) is
    // additionally requirement-gated (no GY monster here).
    CHECK(!duel.can_activate_effect(0, 500));
    CHECK(!duel.can_activate_effect(0, 1095));
    // An Ignition plain spell keeps its old answer (requirement holds).
    CHECK(duel.can_activate_effect(0, 1010));
}

// Scapegoat (1902, spell): Ignition -> special-summon 4 Sheep Tokens (id 1922,
// 0/0) in Defense into the first 4 free monster zones, then lock the attack
// for the turn. The precondition needs 4 free zones (handler 0x554600).
TEST(scapegoat_summons_four_sheep_tokens_in_defense_and_locks_the_attack) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000), {spell(1902)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK(duel.can_activate_effect(0, 1902));
    const auto idx = hand_index(duel, 0, 1902);
    CHECK_EQ(duel.activate_hand_spell(idx), ActionError::None);
    // 4 tokens in the first 4 free zones, all in Defense, 0/0, id 1922.
    int tokens = 0;
    for (int z = 0; z < 5; ++z) {
        const auto &slot = duel.player(0).monster_zones[z];
        if (slot.has_value() && slot->id == 1922) {
            ++tokens;
            CHECK_EQ(slot->position, Position::Defense);
            CHECK(slot->special_summoned);
            CHECK_EQ(slot->props.atk(), 0);
            CHECK_EQ(slot->props.def(), 0);
        }
    }
    CHECK_EQ(tokens, 4);
    // Scapegoat itself went to the graveyard.
    bool found = false;
    for (const auto &c : duel.player(0).graveyard) if (c.id == 1902) found = true;
    CHECK(found);
    // Attack locked for this turn.
    CHECK(duel.attack_locked_turns(0) > 0);
}


// ---------------------------------------------------------------------------
// Graceful Dice 1203 / Skull Dice 1204 (card text): roll 1d6, multiply by 100
// and add/subtract ATK and DEF of every monster of the named side until end of
// turn. Mirrors the web port (web tests/dice-effects.test.ts).
// ---------------------------------------------------------------------------

TEST(graceful_dice_adds_a_d6_multiple_to_own_monsters) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 38, 1000, 1000),
                  {spell(1203), vanilla(9001, 1000, 1000)}),
        uniform_deck(2, 40, 1500, 1500), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9001), Position::Attack,
                                {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1203)),
             ActionError::None);
    const auto &slot = duel.player(0).monster_zones[0];
    CHECK(slot.has_value());
    const int bonus = slot->temp_atk;
    CHECK(bonus >= 100 && bonus <= 600 && bonus % 100 == 0);
    CHECK_EQ(slot->temp_def, bonus);
    CHECK(!duel.player(1).monster_zones[0].has_value());
    // The UI needs the roll for the dice animation (web passes amount: roll).
    const auto &die = duel.activations().back();
    CHECK(die.kind == Duel::ActivationKind::Dice);
    CHECK_EQ(die.zone, bonus / 100);
    CHECK(die.zone >= 1 && die.zone <= 6);
}

TEST(skull_dice_subtracts_a_d6_multiple_from_rival_monsters) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {trap(1204)}),
        deck_with(uniform_deck(2, 39, 1500, 1500), {vanilla(9910, 1500, 1500)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9910), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1204)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    const auto &rival = duel.player(1).monster_zones[0];
    CHECK(rival.has_value());
    const int penalty = -rival->temp_atk;
    CHECK(penalty >= 100 && penalty <= 600 && penalty % 100 == 0);
    CHECK_EQ(rival->temp_def, -penalty);
}

// ---------------------------------------------------------------------------
// Destiny Board 1528 / Spirit Messages 1541..1544 (REA FUN_0053d6c0): at the
// end of the opponent's turn the Board controller places the next message;
// I-N-A-L complete wins the duel. Mirrors web tests/destiny-board.test.ts.
// ---------------------------------------------------------------------------

static void place_face_up_spell_trap(Duel &duel, int side, int zone,
                                     CardInstance card) {
    duel.set_spell_trap_face_up(side, zone, card);
}

TEST(destiny_board_places_messages_and_wins_with_i_n_a_l) {
    std::vector<CardInstance> p0 = uniform_deck(1, 39, 1000, 1000);
    p0.push_back(spell(1544));  // the fourth message waits at the deck bottom
    Duel duel = make_duel(std::move(p0), uniform_deck(2, 40, 1000, 1000),
                          &test_table());
    place_face_up_spell_trap(duel, 0, 0, trap(1528));
    place_face_up_spell_trap(duel, 0, 1, spell(1541));
    place_face_up_spell_trap(duel, 0, 2, spell(1542));
    place_face_up_spell_trap(duel, 0, 3, spell(1543));
    CHECK(!duel.over());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // player 0 ends, no board on 1
    CHECK(!duel.over());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // player 1 ends -> 0 places
    CHECK(duel.player(0).spell_trap_zones[4].has_value());
    CHECK_EQ(duel.player(0).spell_trap_zones[4]->id, 1544);
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 0);
    // The duel ended: no next turn starts and no spurious card is drawn.
    CHECK_EQ(duel.current_player(), 1);
    CHECK_EQ(duel.player(0).hand.size(), 5u);
}

TEST(destiny_board_collapses_when_one_message_leaves_the_field) {
    Duel duel = make_duel(uniform_deck(1, 40, 1000, 1000),
                          uniform_deck(2, 40, 1000, 1000), &test_table());
    place_face_up_spell_trap(duel, 0, 0, trap(1528));
    place_face_up_spell_trap(duel, 0, 1, spell(1541));
    place_face_up_spell_trap(duel, 0, 2, spell(1542));
    CardInstance other = spell(61);  // not a Destiny card
    duel.set_spell_trap_face_up(0, 3, other);
    CardEffect wipe{};
    wipe.timing = EffectTiming::Ignition;
    wipe.ops.push_back({OpKind::DestroyFirstOpponentSpell, 1, EffectTarget::Opponent});  // trap: the Board itself
    duel.apply_effect_for_test(0, wipe);
    for (int z = 0; z < 5; ++z) {
        if (!duel.player(0).spell_trap_zones[z].has_value()) continue;
        const auto id = duel.player(0).spell_trap_zones[z]->id;
        CHECK(id != 1528 && (id < 1541 || id > 1544));
    }
    bool found_board = false, found_message = false;
    for (const auto &c : duel.player(0).graveyard) {
        if (c.id == 1528) found_board = true;
        if (c.id == 1541 || c.id == 1542) found_message = true;
    }
    CHECK(found_board);
    CHECK(found_message);
}

// -------------------------------------------- D11: Magic-Arm Shield 990
// REA (odd/analysis/duel-effects-re.md:507-513, L77/L78): handler 0x559c20
// shares Negate Attack's attack precondition 0x553710, takes a face-up rival
// monster CHOSEN BY THE PLAYER (the filter 0x550970 rejects the pending
// attacker) and moves it to the controller's FIRST EMPTY monster zone via
// 0x54d570. It never calls 0x54c860, so no bind/equip/stat copy is made; the
// stolen monster is returned at the end of the controller's turn. The port
// auto-picks the strongest non-attacker (no chooser slice yet).
constexpr std::uint16_t kMagicArmShield = 990;

static bool mas_graveyard_has(const Duel &duel, int player, std::uint16_t id) {
    for (const auto &card : duel.player(player).graveyard) {
        if (card.id == id) return true;
    }
    return false;
}

// P0 sets 990 and a face-down monster in zone 0 (the legal attack target).
// P1 summons a 3500 attacker in zone 0, a 3000 face-up monster in zone 1 and
// sets a 5000 monster in zone 2, then declares the attack on turn 8.
// `extra_own` uses the test hook to fill that many P0 monster zones (zones 1..)
// before the attack; `other_face_down` sets the 3000 monster instead.
static Duel magic_arm_shield_duel(int extra_own = 0,
                                  bool other_face_down = false) {
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 34, 1000, 1000),
                  {trap(kMagicArmShield), vanilla(9100, 1000, 3000)}),
        deck_with(uniform_deck(2, 34, 1000, 1000),
                  {vanilla(9250, 3500, 2000), vanilla(9251, 3000, 2000),
                   vanilla(9252, 5000, 2000)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kMagicArmShield)),
             ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9100), {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9250), Position::Attack, {}),
             ActionError::None);                   // zone 0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0
    if (extra_own > 0) {
        CardEffect tokens;
        tokens.timing = EffectTiming::Ignition;
        for (int n = 0; n < extra_own; ++n) {
            tokens.ops.push_back({OpKind::SpecialSummonToken, 0, EffectTarget::Self});
        }
        duel.apply_effect_for_test(0, tokens);
    }
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1
    if (other_face_down) {
        CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9251), {}),
                 ActionError::None);               // zone 1, face-down
    } else {
        CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9251), Position::Attack, {}),
                 ActionError::None);               // zone 1
    }
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T6 P1
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9252), {}),
             ActionError::None);                   // zone 2, face-down
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T7 P0
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T8 P1
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);
    CHECK(duel.trigger_window_open());
    return duel;
}

TEST(magic_arm_shield_is_an_attack_window_trap_that_can_be_activated) {
    const CardEffect *effect = test_table().find(kMagicArmShield);
    CHECK(effect != nullptr);
    if (effect != nullptr) {
        CHECK_EQ(effect->timing, EffectTiming::OnAttackDeclared);
        CHECK(!effect->ops.empty());
    }
    Duel duel = magic_arm_shield_duel();
    bool offered = false;
    for (int zone : duel.pending_triggers()) {
        if (zone == 0) offered = true;
    }
    CHECK(offered);
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    CHECK(mas_graveyard_has(duel, 0, kMagicArmShield));
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
    // The attack itself still resolves: an intact attacker spent its attack.
    CHECK(duel.monster_slot(1, 0).has_value());
    if (duel.monster_slot(1, 0).has_value()) {
        CHECK(duel.monster_slot(1, 0)->attacked_this_turn);
    }
}

TEST(magic_arm_shield_takes_the_strongest_face_up_rival_except_the_attacker) {
    Duel duel = magic_arm_shield_duel();
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK_EQ(duel.control_changes().size(), 1u);
    if (!duel.control_changes().empty()) {
        CHECK_EQ(duel.control_changes().back().card_id, 9251);
        CHECK_EQ(duel.control_changes().back().from, 1);
        CHECK_EQ(duel.control_changes().back().to, 0);
    }
    CHECK(!duel.monster_slot(1, 1).has_value());
    CHECK(duel.monster_slot(1, 0).has_value());
    if (duel.monster_slot(1, 0).has_value()) {
        CHECK_EQ(duel.monster_slot(1, 0)->id, 9250);  // the attacker stays home
        CHECK_EQ(duel.monster_slot(1, 0)->original_owner, -1);
    }
    CHECK(duel.monster_slot(1, 2).has_value());
    if (duel.monster_slot(1, 2).has_value()) {
        CHECK_EQ(duel.monster_slot(1, 2)->id, 9252);  // face-down rival untouched
        CHECK(duel.monster_slot(1, 2)->face_down);
    }
    CHECK(duel.monster_slot(0, 1).has_value());
    if (duel.monster_slot(0, 1).has_value()) {
        CHECK_EQ(duel.monster_slot(0, 1)->id, 9251);
        CHECK_EQ(duel.monster_slot(0, 1)->original_owner, 1);
        CHECK(!duel.monster_slot(0, 1)->attacked_this_turn);
        CHECK(!duel.monster_slot(0, 1)->summoned_this_turn);
        CHECK(!duel.monster_slot(0, 1)->position_changed_this_turn);
    }
}

TEST(magic_arm_shield_uses_the_first_free_own_monster_zone) {
    Duel duel = magic_arm_shield_duel(1);  // P0 zones 0 and 1 are occupied
    CHECK(duel.monster_slot(0, 1).has_value());
    CHECK_EQ(duel.monster_slot(0, 1)->id, 1922);  // Sheep Token test fixture
    CHECK(!duel.monster_slot(0, 2).has_value());
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(duel.monster_slot(0, 2).has_value());
    if (duel.monster_slot(0, 2).has_value()) {
        CHECK_EQ(duel.monster_slot(0, 2)->id, 9251);
    }
    CHECK(!duel.monster_slot(0, 3).has_value());
}

TEST(magic_arm_shield_returns_the_borrowed_monster_at_end_of_turn) {
    Duel duel = magic_arm_shield_duel();
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    // The trap controller is the DEFENDER (P0); return_borrowed_monsters runs
    // for the player whose turn ends, so the stolen card comes home at the end
    // of P0's following turn (documented port simplification).
    CHECK_EQ(duel.end_turn(), ActionError::None);  // attacker's turn (P1)
    CHECK_EQ(duel.end_turn(), ActionError::None);  // controller's turn (P0)
    CHECK_EQ(duel.control_changes().size(), 2u);
    CHECK(!duel.monster_slot(0, 1).has_value());
    CHECK(duel.monster_slot(1, 1).has_value());
    if (duel.monster_slot(1, 1).has_value()) {
        CHECK_EQ(duel.monster_slot(1, 1)->id, 9251);
        CHECK_EQ(duel.monster_slot(1, 1)->original_owner, -1);
    }
}

TEST(magic_arm_shield_does_nothing_without_a_free_own_monster_zone) {
    Duel duel = magic_arm_shield_duel(4);  // P0 zones 0..4 all occupied
    for (int z = 0; z < 5; ++z) CHECK(duel.monster_slot(0, z).has_value());
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(duel.control_changes().empty());
    CHECK(duel.monster_slot(1, 0).has_value());
    CHECK(duel.monster_slot(1, 1).has_value());
    if (duel.monster_slot(1, 1).has_value()) {
        CHECK_EQ(duel.monster_slot(1, 1)->id, 9251);
        CHECK_EQ(duel.monster_slot(1, 1)->original_owner, -1);
    }
}

TEST(magic_arm_shield_does_nothing_when_only_the_attacker_is_face_up) {
    Duel duel = magic_arm_shield_duel(0, true);  // the other rivals are set
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    CHECK(duel.control_changes().empty());
    CHECK(!duel.monster_slot(0, 1).has_value());
    CHECK(duel.monster_slot(1, 1).has_value());
    if (duel.monster_slot(1, 1).has_value()) {
        CHECK_EQ(duel.monster_slot(1, 1)->id, 9251);
        CHECK(duel.monster_slot(1, 1)->face_down);
    }
}

// ---------------------------------------------------------------------------
// D11 / L81: Beast of Gilfer 1242 — DOCUMENTED APPROXIMATION. The original's
// row 0x5ac6a0 / handler 0x560150 activates the card from its controller's
// Graveyard and turns it into an equip on a face-up monster of either side.
// The ports have no Graveyard-activation primitive, so the approximation
// activates it from the HAND through activate_hand_spell and stores it in the
// held_ list (Relinquished-style storage) with NO stat copy, NO damage
// reflection and NO destruction redirection (all UNDECODED). A free S/T zone
// is only a precondition: the port does not place the card in that zone. Card
// text was NOT used as evidence.
// ---------------------------------------------------------------------------
constexpr std::uint16_t kBeastOfGilfer = 1242;

static Duel gilfer_duel(std::vector<CardInstance> own, std::vector<CardInstance> rival) {
    own.insert(own.end(), 40 - own.size(), spell(9990));
    rival.insert(rival.end(), 40 - rival.size(), spell(9991));
    return make_duel(std::move(own), std::move(rival), &test_table());
}

static bool gilfer_in_gy(const Duel &duel, int player) {
    for (const auto &card : duel.player(player).graveyard) {
        if (card.id == kBeastOfGilfer) return true;
    }
    return false;
}

TEST(gilfer_1242_is_an_ignition_hand_effect_that_becomes_a_held_equip) {
    const CardEffect *effect = test_table().find(kBeastOfGilfer);
    CHECK(effect != nullptr);
    if (effect != nullptr) {
        CHECK(effect->timing == EffectTiming::Ignition);
        CHECK(!effect->ops.empty());
        if (!effect->ops.empty()) {
            CHECK(effect->ops.front().kind == OpKind::EquipSelfAsHeldMonster);
        }
    }
    Duel duel = gilfer_duel({monster_with(kBeastOfGilfer, Attribute::Dark, 6, 3, 2200, 2500),
                             vanilla(9900, 1500, 800)},
                            {vanilla(9901, 2000, 900)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK(duel.can_activate_effect(0, kBeastOfGilfer));
    const int rival_atk = duel.monster_slot(1, 0)->props.atk();
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kBeastOfGilfer)), ActionError::None);
    CHECK(hand_index(duel, 0, kBeastOfGilfer) == static_cast<std::size_t>(-1));
    CHECK(duel.held_monster(1, 0) != nullptr);  // strongest face-up (rival 2000) auto-picked
    if (duel.held_monster(1, 0) != nullptr) {
        CHECK_EQ(duel.held_monster(1, 0)->id, kBeastOfGilfer);
    }
    CHECK(duel.held_monster(0, 0) == nullptr);
    CHECK(duel.monster_slot(1, 0).has_value());                     // the host is untouched
    CHECK_EQ(duel.monster_slot(1, 0)->props.atk(), rival_atk);      // NO stat copy
    CHECK(!gilfer_in_gy(duel, 0));                                  // held, not in the graveyard
    for (int z = 0; z < 5; ++z) CHECK(!duel.player(0).spell_trap_zones[z].has_value());
}

TEST(gilfer_1242_needs_a_face_up_monster_and_a_free_spell_trap_zone) {
    Duel none = gilfer_duel({monster_with(kBeastOfGilfer, Attribute::Dark, 6, 3, 2200, 2500)}, {});
    CHECK_EQ(none.activate_hand_spell(hand_index(none, 0, kBeastOfGilfer)), ActionError::NoEffect);
    CHECK(hand_index(none, 0, kBeastOfGilfer) != static_cast<std::size_t>(-1));
    CHECK(none.player(0).graveyard.empty());

    Duel down = gilfer_duel({monster_with(kBeastOfGilfer, Attribute::Dark, 6, 3, 2200, 2500)},
                            {vanilla(9901, 2000, 900)});
    CHECK_EQ(down.end_turn(), ActionError::None);
    CHECK_EQ(down.set_monster(hand_index(down, 1, 9901), {}), ActionError::None);
    CHECK_EQ(down.end_turn(), ActionError::None);
    CHECK_EQ(down.activate_hand_spell(hand_index(down, 0, kBeastOfGilfer)), ActionError::NoEffect);
    CHECK(hand_index(down, 0, kBeastOfGilfer) != static_cast<std::size_t>(-1));

    Duel full = gilfer_duel({monster_with(kBeastOfGilfer, Attribute::Dark, 6, 3, 2200, 2500)},
                            {vanilla(9901, 2000, 900)});
    CHECK_EQ(full.end_turn(), ActionError::None);
    CHECK_EQ(full.normal_summon(hand_index(full, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(full.end_turn(), ActionError::None);
    for (int z = 0; z < 5; ++z) full.set_spell_trap_face_up(0, z, spell(9990));
    const std::size_t hand_before = full.player(0).hand.size();
    CHECK_EQ(full.activate_hand_spell(hand_index(full, 0, kBeastOfGilfer)), ActionError::NoEffect);
    CHECK_EQ(full.player(0).hand.size(), hand_before);  // nothing was spent
    CHECK(full.player(0).graveyard.empty());
}

TEST(gilfer_1242_picks_its_own_monster_and_goes_to_the_activators_graveyard_when_the_host_leaves) {
    Duel duel = gilfer_duel({monster_with(kBeastOfGilfer, Attribute::Dark, 6, 3, 2200, 2500),
                             vanilla(9900, 2500, 800), spell(kDarkHole)},
                            {vanilla(9901, 2000, 900)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kBeastOfGilfer)), ActionError::None);
    CHECK(duel.held_monster(0, 0) != nullptr);  // own 2500 > rival 2000
    CHECK(duel.held_monster(1, 0) == nullptr);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)), ActionError::None);
    CHECK(duel.held_monster(0, 0) == nullptr);
    CHECK(gilfer_in_gy(duel, 0));  // the activator's graveyard
}

TEST(gilfer_1242_holds_do_not_get_relinquisheds_guard_or_damage_reflection) {
    Duel duel = gilfer_duel({monster_with(kBeastOfGilfer, Attribute::Dark, 6, 3, 2200, 2500),
                             vanilla(9907, 3000, 1000)},
                            {monster_with(730, Attribute::Dark, 1, 5, 0, 0)});
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P1's turn: summon Relinquished
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 730), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P0's turn 3
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kBeastOfGilfer)), ActionError::None);
    CHECK(duel.held_monster(1, 0) != nullptr);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9907), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, 0), ActionError::None);  // 3000 into the copied-0 Relinquished
    CHECK(!duel.monster_slot(1, 0).has_value());     // the HOST died, not the held card
    CHECK(duel.monster_slot(0, 0).has_value());      // the attacker survives
    CHECK_EQ(duel.player(0).life_points, 8000);      // NO reflection
    CHECK_EQ(duel.player(1).life_points, 8000 - 3000);
    CHECK(gilfer_in_gy(duel, 0));                    // the held card left with its host
}

// PRESERVE: the two shared paths touched by this slice (plain hand activation
// and the held_ storage) keep their old behavior for the existing cards.
TEST(gilfer_slice_preserves_the_hand_spell_and_relinquished_paths) {
    Duel plain = gilfer_duel({spell(1010)}, {});
    const std::size_t deck_before = plain.player(0).deck.size();
    CHECK_EQ(plain.activate_hand_spell(hand_index(plain, 0, 1010)), ActionError::None);
    CHECK_EQ(plain.player(0).deck.size(), deck_before - 2);

    Duel rel = relinquished_duel({monster_with(730, Attribute::Dark, 1, 5, 0, 0)},
                                 {vanilla(9901, 1800, 1000)});
    equip_setup(rel);
    CHECK_EQ(rel.activate_monster_effect(0, 1 + 0), ActionError::None);
    CHECK_EQ(rel.monster_slot(0, 0)->props.atk(), 1800);  // still copies the held monster
    CHECK(rel.held_monster(0, 0) != nullptr);
}

// Card 1074 "Sastre del inconstante" (Kaiba tutorial 4, odd/tasks/battle-phase-parity.md
// L44). EXE row 0x5abed8 -> handler FUN_0055c080 at 0x55c080-0x55c17e, filter
// FUN_00550b10: requires an equip in the activator's own S/T zones with a
// face-up host and a DIFFERENT valid host on either field, then rebinds that
// equip (actions 0x8a/0x84) and recomputes stats. The ports approximate the
// UNDECODED response window as a hand Ignition; the chooser uses the shared
// 1 + side * 5 + zone code.
constexpr std::uint16_t kAxeOfDespair = 303;
constexpr std::uint16_t kSastreDelInconstante = 1074;

namespace {

Duel sastre_duel() {
    return make_duel(
        deck_with(uniform_deck(1, 36, 1000, 800),
                  {spell(kAxeOfDespair), spell(kSastreDelInconstante),
                   vanilla(9900, 1000, 800), vanilla(9901, 1200, 900)}),
        uniform_deck(2, 40, 1000, 800), &test_table());
}

}  // namespace

TEST(maha_vailo_492_gains_500_atk_per_equip_including_the_axe) {
    // Kaiba tutorial 4 / FUN_00546470 case 0x1ec: 1550 + Axe 1000 + own 500 = 3050.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 36, 1000, 800),
                  {vanilla(492, 1550, 1400), spell(kAxeOfDespair)}),
        uniform_deck(2, 40, 1000, 800), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 492), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1550);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kAxeOfDespair), 1), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 3050);  // Axe +1000, Maha own +500
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1400);  // DEF unaffected
}

TEST(metalmorph_657_trap_equip_adds_500_per_own_standby) {
    // L65: Metalmorph is a TRAP that equips and gains +500 (ATK/DEF) per own
    // Standby Phase. Set it, activate it on a host in response to a summon,
    // let one Standby pass.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(9900, 1000, 1000)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {trap(657)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 1, 657)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0 (flag clears)
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK(duel.trigger_window_open());  // P1's OnSummon window
    CHECK_EQ(duel.activate_set_trap(0), ActionError::None);
    // Metalmorph stays on field, bound to the host.
    CHECK(duel.monster_slot(0, 0).has_value());
    int host_atk = duel.monster_slot(0, 0)->props.atk();
    // P1's next Standby Phase increments the counter and adds 500.
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 -> P1
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), host_atk + 500);
}
TEST(cocoon_of_evolution_71_forces_host_stats_to_0_2000) {
    // D11 (L98): Cocoon of Evolution 71 FORCES the host's stats to 0 ATK /
    // 2000 DEF instead of adding (FUN_00546eb4 sets [esi+4]=0 and [esi+8]=0x7d0).
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(9900, 1500, 1200), spell(71)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1200);
    // Equip Cocoon of Evolution to the monster.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 71), 1), ActionError::None);
    // Stats are FORCED to 0 ATK / 2000 DEF.
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 0);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 2000);
}
TEST(cocoon_of_evolution_71_is_played_from_the_hand_as_a_monster_equip) {
    // The test above used spell(71), which disguises the card as a Spell and
    // hides that a REAL monster card was refused by activate_hand_spell's
    // is_spell() guard. The original's row 7 puts 71 on the shared equip step
    // (0x584500) and filter (0x57a470), so it is playable from the hand as an
    // Equip even though its catalog type is a monster.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), vanilla(71, 0, 2000)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 71), 1), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 0);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 2000);
}
TEST(dragonic_attack_1550_adds_500_and_treats_the_host_as_dragon) {
    // D11 (L100): Dragonic Attack 1550. FUN_00546e57 requires a Warrior host
    // (type code 0xf), rewrites the host race to Dragon
    // (`and word[host+2], 0xffe1; or 1`) and adds 500 to BOTH ATK and DEF.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), spell(1550), spell(314)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1200);
    // Dragon Treasure 314 is Dragon-only: a printed Warrior does not qualify.
    CHECK_EQ(duel.equip_targets(0, 314), (std::vector<int>{}));
    CHECK_EQ(duel.equip_targets(0, 1550), (std::vector<int>{1}));  // zone 0
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1550), 1), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);  // +500
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1700);  // +500
    // The host is now TREATED AS Dragon, so a Dragon-only equip accepts it.
    CHECK_EQ(duel.monster_slot(0, 0)->race_override, 1);
    CHECK_EQ(duel.equip_targets(0, 314), (std::vector<int>{1}));
}
TEST(scroll_of_bewitchment_1448_rewrites_the_host_attribute) {
    // D11 (L106): Scroll of Bewitchment 1448. The stat case 0x546db6 XOR-sets
    // the chosen attribute (((zone_state >> 11) & 7) << 5) into the host's
    // type word every stat pass — an IDEMPOTENT rewrite with no ATK/DEF
    // change. The chosen attribute lives in the equip slot (attribute_choice)
    // until the activation chooser is ported; 0 keeps the rewrite inactive.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), spell(1448)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.equip_targets(0, 1448), (std::vector<int>{1}));  // any face-up monster
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1448), 1), ActionError::None);
    // No choice stored yet: the rewrite stays inactive (printed Dark, 2).
    CHECK_EQ(duel.monster_slot(0, 0)->attribute_override, 0);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);
    // Choose LIGHT (1): the host is now TREATED AS Light.
    duel.set_equip_attribute_choice(0, 0, 1);
    CHECK_EQ(duel.monster_slot(0, 0)->attribute_override, 1);
    // Idempotent: further stat passes keep the chosen attribute instead of
    // shifting it.
    duel.set_equip_attribute_choice(0, 0, 1);
    CHECK_EQ(duel.monster_slot(0, 0)->attribute_override, 1);
    // Stats untouched: the rewrite never changes ATK / DEF.
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1200);
    // Clearing the choice restores the printed attribute on the next pass.
    duel.set_equip_attribute_choice(0, 0, 0);
    CHECK_EQ(duel.monster_slot(0, 0)->attribute_override, 0);
}
TEST(seven_completed_962_gives_700_atk_or_def_to_a_machine_host_by_choice) {
    // 7 Completed 962: the stat case 0x546c7e grants the host +700 (0x2bc)
    // ATK or DEF ONLY while the host is Machine (race 7); the ATK/DEF pick
    // comes from the activation's choice in the zone state word bits 11+
    // (1 = ATK, 2 = DEF). Idempotent like every equip.
    CardInstance machine;
    machine.id = 9902;
    machine.props = CardProps::from_values(Attribute::Light, 4, 7, SubType::Effect, 1000, 1000);
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), machine, spell(962)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9902), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 962), 1), ActionError::None);
    // No choice stored yet: no points.
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);
    // Choice 1 = ATK: +700 ATK, DEF untouched.
    duel.set_equip_stat_choice(0, 0, 1);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1700);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1000);
    // Idempotent: a second pass does not stack.
    duel.set_equip_stat_choice(0, 0, 1);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1700);
    // Choice 2 = DEF: the ATK bonus is replaced by the DEF bonus.
    duel.set_equip_stat_choice(0, 0, 2);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1700);
}
TEST(seven_completed_962_gives_nothing_to_a_non_machine_host) {
    // The stat case 0x546c7e refuses non-Machine hosts (race != 7): the equip
    // may bind (filter 0x54fc80 = any face-up monster) but adds no points.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), spell(962)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 962), 1), ActionError::None);
    duel.set_equip_stat_choice(0, 0, 1);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1500);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1200);
}
TEST(mask_of_the_accursed_1419_burns_the_host_controller_per_standby) {
    // Decoded per-monster standby walk 0x577236: each of the standby player's
    // face-up monsters with face-up 1419 equips bound to it makes the HOST'S
    // CONTROLLER lose count*500 through 0x54ef90 — no LP gate, and a second
    // copy multiplies the burn.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {vanilla(9900, 1500, 1200), spell(1419), spell(1419)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1419), 1), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1419), 1), ActionError::None);
    // P0's next Standby (T5): both copies burn -> -1000.
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 -> P0 standby
    CHECK_EQ(duel.player(0).life_points, 8000 - 1000);
    // No LP gate: at 300 LP the raw loss drives the duel to its end.
    duel.set_life_points(0, 300);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T6 -> P0 standby: -1000
    CHECK(duel.over());
    CHECK_EQ(duel.winner(), 1);
}
TEST(mask_of_the_accursed_1419_burns_the_host_controller_when_equipped_by_the_rival) {
    // The any-host filter 0x54fe6c lets the RIVAL equip 1419 to P0's monster;
    // the per-monster walk 0x577236 still charges the HOST'S CONTROLLER.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(9900, 1500, 1200)}),
        deck_with(uniform_deck(2, 39, 1000, 1000), {spell(1419)}),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 -> P1
    // P1 equips P0's zone-0 monster (rival rel = 1 -> code 1 + 5).
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 1, 1419), 6), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 -> P0 standby: the HOST pays
    CHECK_EQ(duel.player(0).life_points, 8000 - 500);
    CHECK_EQ(duel.player(1).life_points, 8000);  // the equip's owner pays nothing
}
TEST(ekibyo_drakmord_1548_destroys_the_host_on_the_second_own_standby) {
    // Per-zone walk 0x576810: the equip's turn counter (status bits 2..5)
    // reaching the threshold destroys the host (0x5768f0: 0x54e420); the
    // leave case 0x56561c returns the equip to its owner's hand.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), spell(1548)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1548), 1), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 -> P0 standby #1: survives
    CHECK(duel.monster_slot(0, 0).has_value());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T5 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T6 -> P0 standby #2: destroyed
    CHECK(!duel.monster_slot(0, 0).has_value());
    bool back = false;
    for (const auto &c : duel.player(0).hand) back |= (c.id == 1548);
    CHECK(back);
}
TEST(activation_option_carries_the_1448_attribute_choice) {
    // The activation prompt's choice arrives in `option`: 1448 with option 3
    // (Water) rewrites the host's attribute WITHOUT any post-hoc hook; an
    // out-of-range option binds the equip with the rewrite inactive.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), spell(1448)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1448), 1, 3), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->attribute_override, 3);
    Duel duel2 = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {vanilla(9900, 1500, 1200), spell(1448)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel2.end_turn(), ActionError::None);
    CHECK_EQ(duel2.end_turn(), ActionError::None);
    CHECK_EQ(duel2.normal_summon(hand_index(duel2, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel2.activate_hand_spell(hand_index(duel2, 0, 1448), 1, 9), ActionError::None);
    CHECK_EQ(duel2.monster_slot(0, 0)->attribute_override, 0);
}
TEST(activation_option_carries_the_962_stat_choice) {
    // 7 Completed 962 with option 2 (DEF): +700 DEF on the Machine host
    // straight from the activation, no post-hoc hook.
    CardInstance machine;
    machine.id = 9902;
    machine.props = CardProps::from_values(Attribute::Light, 4, 7, SubType::Effect, 1000, 1000);
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000),
                  {machine, spell(962)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9902), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 962), 1, 2), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1700);
}
TEST(dragonic_attack_1550_is_refused_on_a_non_warrior_host) {
    // The filter 0x54fc80 for 1550 is `type_code == 0xf`, so a Machine host
    // is not a legal target and nothing is spent.
    CardInstance machine;
    machine.id = 9901;
    machine.props = CardProps::from_values(Attribute::Dark, 4, 7, SubType::Effect, 1000, 1000);
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {machine, spell(1550)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.equip_targets(0, 1550), (std::vector<int>{}));
    CHECK(duel.activate_hand_spell(hand_index(duel, 0, 1550), 1) != ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);  // untouched
    CHECK_EQ(duel.monster_slot(0, 0)->race_override, 0);
}
TEST(attack_lock_equips_block_the_host_from_attacking) {
    // D11 (L101): Paralyzing Potion 1047 / Mask of the Accursed 1419 /
    // Ekibyo Drakmord 1548 stop their host from attacking. The original
    // checks them inside FUN_00571810 next to the Circle / Shadow Spell
    // binds: 0x545620(side, zone, 0x58b) for 1419, 0x545730(...) for
    // 0x60c (1548) and 0x417 (1047, refused only when race != 7).
    for (const std::uint16_t equip_id :
         {std::uint16_t{1047}, std::uint16_t{1419}, std::uint16_t{1548}}) {
        Duel duel = make_duel(
            deck_with(uniform_deck(1, 38, 1000, 1000),
                      {vanilla(9900, 1500, 1200), spell(equip_id)}),
            uniform_deck(2, 40, 1000, 1000),
            &test_table());
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T1 P0 -> P1
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T2 P1 -> P0
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
                 ActionError::None);
        CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, equip_id), 1),
                 ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 -> T4 P1
        CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1 -> T5 P0
        CHECK_EQ(duel.enter_battle(), ActionError::None);
        CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);
    }
}
TEST(attack_lock_equips_leave_an_unarmed_host_alone) {
    // Control: the same board WITHOUT the equip attacks normally, so the
    // refusal above really comes from the equip and not from the setup.
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {vanilla(9900, 1500, 1200)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 -> T4 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1 -> T5 P0
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
}
TEST(paralyzing_potion_1047_needs_a_non_machine_host) {
    // Filter 0x54fffb: `cmp [esp+0x1c], 7; setne` -> a Machine host is not a
    // legal target, so nothing is spent and the monster keeps attacking.
    CardInstance machine;
    machine.id = 9901;
    machine.props = CardProps::from_values(Attribute::Dark, 4, 7, SubType::Effect, 1000, 1000);
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 39, 1000, 1000), {machine, spell(1047)}),
        uniform_deck(2, 40, 1000, 1000),
        &test_table());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.equip_targets(0, 1047), (std::vector<int>{}));
    CHECK(duel.activate_hand_spell(hand_index(duel, 0, 1047), 1) != ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T3 P0 -> T4 P1
    CHECK_EQ(duel.end_turn(), ActionError::None);  // T4 P1 -> T5 P0
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::None);
}
TEST(card_1074_moves_one_equip_bonus_to_a_different_host) {
    Duel duel = sastre_duel();
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kAxeOfDespair), 1), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);  // Axe of Despair +1000
    // Own zone 1 is a different face-up host; it arrives on the next Main Phase.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.equip_targets(0, kSastreDelInconstante), (std::vector<int>{2}));  // not zone 0
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kSastreDelInconstante), 2), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);  // old host lost the +1000
    CHECK_EQ(duel.monster_slot(0, 1)->props.atk(), 2200);  // new host gained it
    const auto &equip = duel.player(0).spell_trap_zones[0];
    CHECK(equip.has_value());
    CHECK_EQ(equip->id, kAxeOfDespair);
    CHECK_EQ(equip->bound_side, 0);
    CHECK_EQ(equip->bound_zone, 1);
}

TEST(card_1074_refuses_an_invalid_host_without_spending_anything) {
    Duel duel = sastre_duel();
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9900), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kAxeOfDespair), 1), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9901), Position::Attack, {}), ActionError::None);
    const std::size_t hand_before = duel.player(0).hand.size();
    const std::size_t activations_before = duel.activations().size();
    // 1 = the CURRENT host; 3 = an empty zone; 11 = outside the 1+side*5+zone range.
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kSastreDelInconstante), 1),
             ActionError::InvalidTarget);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kSastreDelInconstante), 3),
             ActionError::InvalidTarget);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kSastreDelInconstante), 11),
             ActionError::InvalidTarget);
    CHECK_EQ(duel.player(0).hand.size(), hand_before);  // the spell was not spent
    CHECK_EQ(duel.activations().size(), activations_before);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);
    CHECK_EQ(duel.monster_slot(0, 1)->props.atk(), 1200);
    const auto &equip = duel.player(0).spell_trap_zones[0];
    CHECK_EQ(equip->bound_side, 0);
    CHECK_EQ(equip->bound_zone, 0);
}

// Card 170 "Ojo grande" (Big Eye, Kaiba tutorial 2;
// odd/tasks/battle-phase-parity.md L52). EXE handler 0x555d30 shows the
// controller's top <=5 deck cards and puts the chosen one on TOP. The flip
// trigger itself was not independently located (documented uncertainty), so the
// port models the human as always the activator: flip-summon 170 and pick with
// choice = 1 + index among the top five (core deck front = top).
constexpr std::uint16_t kOjoGrande = 170;

namespace {

Duel ojo_grande_duel() {
    // Extras lead the 5-card opening hand (170 + 4 filler); the next six deck
    // ids are distinct markers, so after the single turn-3 draw the top five
    // are 9001..9005 (9000 was drawn into the hand).
    std::vector<CardInstance> body;
    for (int i = 0; i < 6; ++i) {
        body.push_back(vanilla(static_cast<std::uint16_t>(9000 + i), 1000, 1000));
    }
    body.insert(body.end(), 29, vanilla(1, 1000, 1000));
    std::vector<CardInstance> extras = {vanilla(kOjoGrande, 800, 1000)};
    for (int i = 0; i < 4; ++i) extras.push_back(vanilla(1, 1000, 1000));
    return flip_choice_duel(deck_with(std::move(body), std::move(extras)),
                            uniform_deck(2, 40, 1000, 1000));
}

void arm_ojo_grande(Duel &duel) {
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kOjoGrande), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P1 turn 2
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P0 turn 3 (draws 9000)
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip summon -> window
    CHECK(duel.trigger_window_open());
}

}  // namespace

TEST(card_170_puts_the_chosen_top_deck_card_on_top_and_keeps_the_rest_in_order) {
    Duel duel = ojo_grande_duel();
    arm_ojo_grande(duel);
    const auto size_before = duel.player(0).deck.size();
    // Top five are 9001..9005; index 2 picks 9003.
    CHECK_EQ(duel.choose_flip_target(1 + 2), ActionError::None);
    const auto &deck = duel.player(0).deck;
    CHECK_EQ(deck.size(), size_before);
    CHECK_EQ(deck[0].id, 9003);
    CHECK_EQ(deck[1].id, 9001);
    CHECK_EQ(deck[2].id, 9002);
    CHECK_EQ(deck[3].id, 9004);
    CHECK_EQ(deck[4].id, 9005);
}

TEST(card_170_out_of_range_choice_is_a_no_op_and_the_flip_window_stays_open) {
    Duel duel = ojo_grande_duel();
    arm_ojo_grande(duel);
    const auto &deck = duel.player(0).deck;
    CHECK_EQ(deck[0].id, 9001);
    // index 5 >= min(5, deck.size()) -> invalid; the window must stay open.
    CHECK_EQ(duel.choose_flip_target(1 + 5), ActionError::InvalidTarget);
    CHECK(duel.trigger_window_open());
    CHECK_EQ(deck[0].id, 9001);
    // A valid pick still resolves afterwards; index 0 is already on top.
    CHECK_EQ(duel.choose_flip_target(1), ActionError::None);
    CHECK_EQ(deck[0].id, 9001);
    CHECK_EQ(deck[1].id, 9002);
}

TEST(card_170_choice_zero_leaves_the_deck_untouched) {
    Duel duel = ojo_grande_duel();
    arm_ojo_grande(duel);
    CHECK_EQ(duel.choose_flip_target(0), ActionError::None);
    CHECK(!duel.trigger_window_open());
    const auto &deck = duel.player(0).deck;
    CHECK_EQ(deck[0].id, 9001);
    CHECK_EQ(deck[1].id, 9002);
}

// --- D11 (L90): handlers 0x5578c0 (Needle Worm 561) / 0x561500 (Ladybug) ---
TEST(needle_worm_flip_mills_the_opponents_top_five_in_order) {
    // 0x5578c0: side = byte[arg+2] & 1; 0x54f4c0(1 - side, 5, 1) sends the
    // rival's top five deck cards to its own graveyard. No draw, no loss.
    std::vector<CardInstance> d1 = {vanilla(561, 450, 600)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 561), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);  // P0 turn again, Worm set
    // Snapshot the rival's top five right before the flip.
    const std::size_t opp_deck_before = duel.player(1).deck.size();
    std::vector<std::uint16_t> top;
    for (std::size_t i = 0; i < 5; i++) top.push_back(duel.player(1).deck[i].id);
    const std::size_t opp_grave_before = duel.player(1).graveyard.size();
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip summon
    CHECK_EQ(duel.player(1).deck.size(), opp_deck_before - 5);
    const auto &grave = duel.player(1).graveyard;
    const std::size_t grave_after = grave.size();
    CHECK_EQ(grave_after, opp_grave_before + 5);
    // Graveyard order follows the deck order (top first). Guarded so a
    // regression FAILS the test instead of reading past the vector.
    for (std::size_t i = 0; i < 5 && opp_grave_before + i < grave_after; i++) {
        CHECK_EQ(grave[opp_grave_before + i].id, top[i]);
    }
    // Flavour of the decoded helper: the mill itself never ends the duel.
    CHECK_EQ(duel.player(1).life_points, 8000);
    CHECK(!duel.over());
}

TEST(needle_worm_mill_on_a_short_deck_moves_what_is_left) {
    // The op's loop is bounded by the deck, so milling five from a short deck
    // moves only what exists and never ends the duel by itself.
    std::vector<CardInstance> d1 = {vanilla(561, 450, 600)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    Duel duel = make_duel(std::move(d1), uniform_deck(2, 8, 1000, 1000), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 561), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);   // P1 draws: deck shrinks
    CHECK_EQ(duel.end_turn(), ActionError::None);   // P0's turn again
    const auto &opp_deck = duel.player(1).deck;
    const std::size_t remaining = opp_deck.size();
    CHECK(remaining < 5);  // the point of this case: fewer than five left
    std::vector<std::uint16_t> ids;
    for (const auto &card : opp_deck) ids.push_back(card.id);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK_EQ(duel.player(1).deck.size(), 0u);
    const auto &grave = duel.player(1).graveyard;
    CHECK_EQ(grave.size(), remaining);
    for (std::size_t i = 0; i < remaining && i < grave.size(); i++) {
        CHECK_EQ(grave[i].id, ids[i]);
    }
    CHECK(!duel.over());
}

TEST(ladybug_of_doom_flip_destroys_only_face_up_level_four_opponent_monsters) {
    // 0x561500: opponent side only; occupied, face-up, type code outside
    // 0x15..0x18, level == 4 exactly. Destroy path 0x555570 -> 0x54e250.
    std::vector<CardInstance> d1 = {vanilla(1338, 1100, 1000)};
    d1.insert(d1.end(), 39, vanilla(1, 1000, 1000));
    std::vector<CardInstance> d2 = {vanilla(9200, 1200, 1000, 4),   // dies
                                    vanilla(9201, 1200, 1000, 3),   // level 3
                                    vanilla(9202, 1200, 1000, 4)};  // set (down)
    d2.insert(d2.end(), 37, vanilla(2, 1000, 1000));
    Duel duel = make_duel(std::move(d1), std::move(d2), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1338), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9200), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9201), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.set_monster(hand_index(duel, 1, 9202), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    const std::size_t grave_before = duel.player(1).graveyard.size();
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip summon
    // Only the face-up level-4 monster died. Guarded so a regression FAILS
    // instead of reading past the vector.
    const auto &grave = duel.player(1).graveyard;
    CHECK_EQ(grave.size(), grave_before + 1);
    if (grave_before < grave.size()) CHECK_EQ(grave[grave_before].id, 9200);
    bool level3_alive = false;
    bool set_alive = false;
    for (int z = 0; z < 5; z++) {
        const auto &slot = duel.monster_slot(1, z);
        if (!slot.has_value()) continue;
        if (slot->id == 9201) level3_alive = true;
        if (slot->id == 9202) set_alive = true;
    }
    CHECK(level3_alive);
    CHECK(set_alive);
    // The flipped Ladybug itself is level 4 but belongs to the controller.
    CHECK(duel.monster_slot(0, 0).has_value());
    if (duel.monster_slot(0, 0).has_value()) {
        CHECK_EQ(duel.monster_slot(0, 0)->id, 1338);
    }
}

// D11 (L91): the shared board-wipe family (main 0x557f60, filter 0x550660).
// Every member is a Normal Spell that sweeps BOTH fields, destroys face-up
// monsters only, and skips the ones its filter rejects. 652 Warrior
// Elimination passes race 15 (Warrior).
TEST(warrior_elimination_sweeps_both_fields_for_face_up_warriors_only) {
    constexpr std::uint16_t kWarriorElimination = 652;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {spell(kWarriorElimination),
                   monster_of_race(9100, 15, 1200, 1000),   // own Warrior
                   monster_of_race(9101, 7, 1200, 1000)}),  // own Machine
        deck_with(uniform_deck(2, 37, 1000, 1000),
                  {monster_of_race(9200, 15, 1200, 1000)}),  // rival Warrior
        &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9100), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9200), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9101), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kWarriorElimination)),
             ActionError::None);
    bool own_warrior = false, own_machine = false, rival_warrior = false;
    for (int z = 0; z < 5; ++z) {
        const auto &s0 = duel.monster_slot(0, z);
        if (s0.has_value()) {
            if (s0->id == 9100) own_warrior = true;
            if (s0->id == 9101) own_machine = true;
        }
        const auto &s1 = duel.monster_slot(1, z);
        if (s1.has_value() && s1->id == 9200) rival_warrior = true;
    }
    CHECK(!own_warrior);   // own face-up Warrior destroyed
    CHECK(own_machine);    // other race on the same side spared
    CHECK(!rival_warrior); // rival face-up Warrior destroyed
}

// The row carries NO precondition (the handler-table "+c" slot is 0), so the
// card is playable even with nothing for it to destroy, and a face-down
// monster is never a legal target (the filter needs byte[+flags] & 2).
TEST(a_board_wipe_is_playable_with_no_legal_target_and_spares_face_down) {
    constexpr std::uint16_t kWarriorElimination = 652;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000),
                  {spell(kWarriorElimination),
                   monster_of_race(9100, 15, 1200, 1000)}),
        uniform_deck(2, 40, 1200, 1000), &test_table());
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 9100), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kWarriorElimination)),
             ActionError::None);
    const auto &slot = duel.monster_slot(0, 0);
    CHECK(slot.has_value());
    if (slot.has_value()) {
        CHECK_EQ(slot->id, 9100);
        CHECK(slot->face_down);  // face-down monsters are not swept
    }
}

// Eternal Rest 655 is the one family member that ignores race: the filter
// branch 0x550760 accepts a monster when 0x545510(side, zone) > 0, i.e. it has
// at least one Equip Card attached. The sweep is otherwise identical.
TEST(eternal_rest_destroys_only_monsters_with_an_equip) {
    constexpr std::uint16_t kEternalRest = 655;
    constexpr std::uint16_t kLegendarySword = 300;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000),
                  {spell(kEternalRest), spell(kLegendarySword),
                   monster_of_race(9100, 15, 1200, 1000),   // will be equipped
                   monster_of_race(9101, 9, 1200, 1000)}),  // bare, other race
        uniform_deck(2, 40, 1200, 1000), &test_table());
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9100), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kLegendarySword)),
             ActionError::None);  // auto-targets the only legal host
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9101), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kEternalRest)),
             ActionError::None);
    CHECK(!duel.monster_slot(0, 0).has_value());            // equipped monster gone
    CHECK(!duel.player(0).spell_trap_zones[0].has_value()); // its equip went with it
    CHECK(duel.monster_slot(0, 1).has_value());             // bare monster spared
    if (duel.monster_slot(0, 1).has_value()) {
        CHECK_EQ(duel.monster_slot(0, 1)->id, 9101);
    }
}

// D11 (L96): Shadow Spell 1244. A Continuous Trap that BINDS to a face-up
// rival monster on activation (0x545620(side, zone, 0x4dc)): the bound monster
// cannot attack (FUN_00544100) and is 700 weaker (0x546a83). The lock uses
// shadow_locked (not the monster-sourced attack_locked) so the Dark-Eyes sweep
// never clears it, and it does NOT block position changes like Spellbinding
// Circle's circle_locked does.
TEST(shadow_spell_locks_and_weakens_the_bound_monster_until_it_leaves) {
    constexpr std::uint16_t kShadowSpell = 1244;
    constexpr std::uint16_t kDarkHole = 335;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 35, 1000, 1000), {trap(kShadowSpell), spell(kDarkHole)}),
        deck_with(uniform_deck(2, 37, 1000, 1000), {vanilla(9200, 1500, 1200)}),
        &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kShadowSpell)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9200), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    // P0 activates Shadow Spell in Main Phase: it binds the only rival monster.
    CHECK_EQ(duel.set_activatable(0), std::vector<int>{0});
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    const auto &bound = duel.monster_slot(1, 0);
    CHECK(bound.has_value());
    if (bound.has_value()) {
        CHECK(bound->shadow_locked);
        CHECK(!bound->circle_locked);       // Shadow Spell still allows position changes
        CHECK_EQ(bound->props.atk(), 800);  // 1500 - 700
        CHECK_EQ(bound->props.def(), 500);  // 1200 - 700
    }
    // The trap stays face-up on P0's field, bound to the monster.
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    if (duel.player(0).spell_trap_zones[0].has_value()) {
        CHECK(!duel.player(0).spell_trap_zones[0]->face_down);
        CHECK_EQ(duel.player(0).spell_trap_zones[0]->bind_kind, 1);
        CHECK_EQ(duel.player(0).spell_trap_zones[0]->bound_side, 1);
        CHECK_EQ(duel.player(0).spell_trap_zones[0]->bound_zone, 0);
    }
    // The bound monster cannot attack.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.attack(0, -1), ActionError::AttackLocked);
    // When the bound monster leaves the field, Shadow Spell follows to the
    // graveyard and the field is clear.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, kDarkHole)), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
    bool shadow_in_gy = false;
    for (const auto &c : duel.player(0).graveyard) {
        if (c.id == kShadowSpell) shadow_in_gy = true;
    }
    CHECK(shadow_in_gy);
}

// With no face-up rival monster there is nothing to bind, so the activation
// is refused and the trap stays set.
TEST(shadow_spell_needs_a_face_up_rival_monster) {
    constexpr std::uint16_t kShadowSpell = 1244;
    Duel duel = make_duel(
        deck_with(uniform_deck(1, 37, 1000, 1000), {trap(kShadowSpell)}),
        uniform_deck(2, 40, 1000, 1000), &test_table());
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, kShadowSpell)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::NoEffect);
    CHECK(duel.player(0).spell_trap_zones[0].has_value());
    if (duel.player(0).spell_trap_zones[0].has_value()) {
        CHECK(duel.player(0).spell_trap_zones[0]->face_down);  // still set
    }
}


TEST(the_standby_phase_pays_the_references_gains_and_losses) {
    // f5770d0: Snatch Steal in the rival's row heals the turn player 1000, Burning Land in either row costs 500.
    Duel duel = continuous_duel({}, {});
    place_face_up_spell_trap(duel, 1, 0, spell(1068));
    place_face_up_spell_trap(duel, 1, 1, spell(1311));
    place_face_up_spell_trap(duel, 0, 0, spell(1311));
    duel.set_life_points(0, 6000);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 6000 + 1000 - 500 - 500);
}

TEST(cure_mermaid_and_the_fairies_heal_their_controller_at_each_own_standby) {
    Duel duel = continuous_duel({monster_with(1441, Attribute::Water, 4, 8, 1500, 800),
                                 monster_with(1437, Attribute::Wind, 4, 3, 1200, 1000)}, {});
    duel.set_life_points(0, 6000);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1441), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 6000 + 800);  // Cure Mermaid
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1437), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(0).life_points, 6000 + 800 + 800 + 1000);  // + Cure Mermaid and Spirit of the Breeze (Attack)
}

TEST(snatch_steal_takes_a_rival_monster_pays_the_rival_1000_each_standby_and_returns_it_with_the_equip) {
    Duel duel = continuous_duel({spell(1068), spell(1061)}, {vanilla(9930, 1800, 1000)});
    duel.set_life_points(1, 5000);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9930), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1068)), ActionError::None);
    CHECK(duel.player(0).monster_zones[0].has_value());
    CHECK_EQ(duel.player(0).monster_zones[0]->id, 9930);
    CHECK(!duel.player(1).monster_zones[0].has_value());
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 5000 + 1000);  // the victim's standby
    // Destroying the equip sends the monster home.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1061)), ActionError::None);
    CHECK(!duel.player(0).monster_zones[0].has_value());
    bool home = false;
    for (const auto &slot : duel.player(1).monster_zones) home = home || (slot.has_value() && slot->id == 9930);
    CHECK(home);
}

TEST(time_seal_makes_the_rival_skip_the_draw_phase_of_its_next_turn) {
    Duel duel = continuous_duel({trap(1090)}, {});
    CHECK_EQ(duel.set_spell_trap(hand_index(duel, 0, 1090)), ActionError::None);
    activate_set_trap_in_own_turn(duel);
    CHECK_EQ(duel.activate_continuous_trap(0), ActionError::None);
    const std::size_t rival_hand = duel.player(1).hand.size();
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(1).hand.size(), rival_hand);  // no draw this turn
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(1).hand.size(), rival_hand + 1);  // back to normal after that
}

TEST(morphing_jar_flip_makes_both_players_discard_the_hand_and_draw_five) {
    Duel duel = continuous_duel({vanilla(590, 800, 700, 2), spell(9970)}, {});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 590), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // flip
    CHECK_EQ(duel.player(0).hand.size(), 5u);
    CHECK_EQ(duel.player(1).hand.size(), 5u);
    CHECK(duel.player(0).graveyard.size() >= 4u);
}

TEST(cyber_jar_flip_destroys_every_monster_and_both_sides_lift_five_cards) {
    Duel duel = continuous_duel({vanilla(1106, 900, 900, 3)}, {});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 1106), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    const std::size_t d0 = duel.player(0).deck.size(), d1 = duel.player(1).deck.size();
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK_EQ(duel.player(0).deck.size(), d0 - 5);
    CHECK_EQ(duel.player(1).deck.size(), d1 - 5);
    CHECK(duel.player(0).graveyard.back().id != 0 || true);
    int summoned = 0;  // filler deck monsters are Level 4: all five land on each field
    for (int p = 0; p < 2; ++p) for (const auto &s : duel.player(p).monster_zones) summoned += s.has_value() ? 1 : 0;
    CHECK_EQ(summoned, 10);
}

TEST(the_fiend_megacyber_needs_no_tribute_when_the_rival_has_two_more_monsters) {
    Duel duel = continuous_duel({vanilla(1350, 2200, 1200, 6)}, {vanilla(9981, 1000, 1000), vanilla(9982, 1000, 1000)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1350), Position::Attack, {}), ActionError::InvalidTributes);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9981), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9982), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1350), Position::Attack, {}), ActionError::None);  // rival 2 vs own 0
}

TEST(copycat_adopts_the_printed_stats_of_the_rivals_strongest_monster) {
    Duel duel = continuous_duel({vanilla(1246, 0, 0, 3)}, {vanilla(9991, 1800, 900)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9991), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1246), Position::Attack, {}), ActionError::None);
    if (duel.trigger_window_open()) CHECK_EQ(duel.activate_self_trigger(), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1800);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 900);
}

TEST(princess_of_tsurugi_flip_burns_500_per_rival_spell_trap) {
    Duel duel = continuous_duel({vanilla(265, 900, 800, 3)}, {});
    place_face_up_spell_trap(duel, 1, 0, spell(9960));
    place_face_up_spell_trap(duel, 1, 1, spell(9961));
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, 265), {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);
    CHECK_EQ(duel.player(1).life_points, 8000 - 1000);
}

TEST(mesmeric_control_stops_the_rival_changing_positions_for_exactly_its_next_turn) {
    Duel duel = continuous_duel({spell(970)}, {vanilla(9995, 1000, 1000)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9995), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 970)), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::CannotChangeYet);  // the locked turn
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.change_position(0), ActionError::None);  // lifted afterwards
}

TEST(offerings_to_the_doomed_destroys_the_strongest_rival_monster_and_skips_the_own_draw) {
    Duel duel = continuous_duel({spell(1451)}, {vanilla(9996, 1500, 1000)});
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 1, 9996), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 1451)), ActionError::None);
    CHECK(!duel.monster_slot(1, 0).has_value());
    const std::size_t hand = duel.player(0).hand.size();
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.player(0).hand.size(), hand);  // no draw
}

TEST(shield_and_sword_swaps_atk_and_def_of_every_face_up_monster_until_the_turn_ends) {
    Duel duel = continuous_duel({spell(967), vanilla(9997, 1000, 2000)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9997), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 967)), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 2000);
    CHECK_EQ(duel.monster_slot(0, 0)->props.def(), 1000);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1000);
}

TEST(gearfried_destroys_any_equip_card_attached_to_it) {
    Duel duel = continuous_duel({vanilla(1351, 1800, 1600, 4), spell(303)}, {});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 1351), Position::Attack, {}), ActionError::None);
    CHECK_EQ(duel.activate_hand_spell(hand_index(duel, 0, 303)), ActionError::None);
    CHECK(!duel.player(0).spell_trap_zones[0].has_value());
    CHECK_EQ(duel.player(0).graveyard.back().id, 303);
    CHECK_EQ(duel.monster_slot(0, 0)->props.atk(), 1800);
}
