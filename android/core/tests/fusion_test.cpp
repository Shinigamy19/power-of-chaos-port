#include <cstdint>
#include <fstream>
#include <iterator>
#include <optional>
#include <vector>

#include "poc/duel/duel.hpp"
#include "poc/duel/fusion.hpp"
#include "test_support.hpp"

using namespace poc::duel;

namespace {

// Real master-catalog ids (resolved with tools/pocextract, same source the
// effect table uses).
constexpr std::uint16_t kPolymerization = 1003;
constexpr std::uint16_t kMetalDragon = 408;     // Fusion monster
constexpr std::uint16_t kSteelOgre = 556;       // Steel Ogre Grotto #1
constexpr std::uint16_t kLesserDragon = 560;    // Lesser Dragon
constexpr std::uint16_t kBlueEyes = 0;          // id 0 IS a card
constexpr std::uint16_t kBlueEyesUltimate = 379;
constexpr std::uint16_t kTwinHeadedThunder = 612;  // 424 + 424

// The real measured table, shared by every test here so the Duel's
// non-owning pointer stays valid for the whole run.
const FusionTable &table() {
    static const FusionTable instance = FusionTable::builtin();
    return instance;
}

CardInstance monster(std::uint16_t id, int atk, int def, int level = 4) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, level, 0x0F,
                                        SubType::Effect, atk, def);
    return card;
}

CardInstance spell(std::uint16_t id) {
    CardInstance card;
    card.id = id;
    card.props = CardProps::from_values(Attribute::Dark, 0, CardProps::kSpellType,
                                        SubType::Normal, 0, 0);
    return card;
}

std::size_t hand_index(const Duel &duel, int player, std::uint16_t id) {
    const auto &hand = duel.player(player).hand;
    for (std::size_t i = 0; i < hand.size(); ++i) {
        if (hand[i].id == id) return i;
    }
    return static_cast<std::size_t>(-1);
}

// `extras` lead the deck, so an unshuffled opening hand holds them.
// `filler` is the id of the remaining cards, so a test that keeps drawing
// (several turns) can name the card it will draw.
Duel make_duel(std::vector<CardInstance> extras,
               std::vector<CardInstance> fusion_deck = {},
               std::uint16_t filler = 1) {
    std::vector<CardInstance> deck =
        std::vector<CardInstance>(40 - extras.size(), monster(filler, 1000, 1000));
    extras.insert(extras.end(), deck.begin(), deck.end());
    DuelConfig config;
    config.shuffle_decks = false;
    config.first_player_skips_draw = true;  // fixtures assume a 5-card opener hand
    Duel duel(extras, std::vector<CardInstance>(40, monster(2, 1000, 1000)),
              config, 1234);
    duel.set_fusion_table(&table());
    duel.set_fusion_deck(0, std::move(fusion_deck));
    duel.start();
    return duel;
}

// The standard legal setup: Polymerization, Steel Ogre Grotto #1 and Lesser
// Dragon in hand, Metal Dragon in the Fusion Deck.
Duel make_fusion_duel() {
    return make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                      monster(kLesserDragon, 1000, 1000),
                      monster(9, 900, 900), monster(8, 800, 800)},
                     {monster(kMetalDragon, 2800, 2800)});
}

// The standard two-hand request (S21.5: `from_field == false`).
std::vector<Duel::FusionMaterialRef> materials_for(const Duel &duel) {
    return {{false, hand_index(duel, 0, kSteelOgre)},
            {false, hand_index(duel, 0, kLesserDragon)}};
}

}  // namespace

// --- S21.1: the measured table itself -----------------------------------------

TEST(fusion_table_builtin_holds_the_55_measured_recipes) {
    CHECK_EQ(table().size(), 55u);
    std::size_t two = 0;
    std::size_t three = 0;
    for (const FusionRecipe &recipe : table().recipes()) {
        if (recipe.material_count == 2) ++two;
        if (recipe.material_count == 3) ++three;
    }
    CHECK_EQ(two, 52u);
    CHECK_EQ(three, 3u);
}

TEST(fusion_table_finds_metal_dragon_in_the_measured_order) {
    const FusionRecipe *recipe = table().find(kMetalDragon, {kSteelOgre, kLesserDragon});
    CHECK(recipe != nullptr);
    if (recipe != nullptr) {
        CHECK_EQ(recipe->result, static_cast<std::uint16_t>(kMetalDragon));
        CHECK_EQ(recipe->material_count, static_cast<std::uint8_t>(2));
    }
}

TEST(fusion_table_matches_the_materials_in_any_order) {
    // A fusion is a SET of ingredients; only the data's listing order is
    // fixed. The UI may present them in whatever order the player picked.
    CHECK(table().find(kMetalDragon, {kLesserDragon, kSteelOgre}) != nullptr);
}

TEST(fusion_table_counts_repeated_materials) {
    // 612 <= 424 + 424: the SAME id twice is a real recipe, so a matcher
    // that compares sets instead of multisets gets this wrong.
    CHECK(table().find(kTwinHeadedThunder, {424, 424}) != nullptr);
    CHECK(table().find(kTwinHeadedThunder, {424}) == nullptr);
    CHECK(table().find(kTwinHeadedThunder, {424, 424, 424}) == nullptr);
}

TEST(fusion_table_needs_three_materials_for_a_triple_recipe) {
    // Blue-Eyes Ultimate Dragon <= three Blue-Eyes White Dragons. Id 0 is a
    // real card, so this is a 3-material recipe and never a "no material"
    // record.
    CHECK(table().find(kBlueEyesUltimate, {kBlueEyes, kBlueEyes, kBlueEyes}) != nullptr);
    CHECK(table().find(kBlueEyesUltimate, {kBlueEyes, kBlueEyes}) == nullptr);
}

TEST(fusion_table_returns_null_for_an_unknown_result_or_mismatch) {
    CHECK(table().find(9999, {kSteelOgre, kLesserDragon}) == nullptr);
    CHECK(table().find(kMetalDragon, {kSteelOgre, kSteelOgre}) == nullptr);
    CHECK(table().find(kMetalDragon, {}) == nullptr);
}

// --- S21.2: the Polymerization special summon ---------------------------------

TEST(fusion_summon_needs_polymerization_in_hand) {
    Duel duel = make_duel({monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800), monster(7, 700, 700)},
                          {monster(kMetalDragon, 2800, 2800)});
    CHECK_EQ(duel.fusion_summon(kMetalDragon, materials_for(duel)),
             ActionError::NoPolymerization);
}

TEST(fusion_summon_needs_the_result_in_the_fusion_deck) {
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {});  // empty Fusion Deck
    CHECK_EQ(duel.fusion_summon(kMetalDragon, materials_for(duel)),
             ActionError::NoFusionTarget);
}

TEST(fusion_summon_is_refused_without_a_table) {
    Duel duel = make_fusion_duel();
    duel.set_fusion_table(nullptr);
    CHECK_EQ(duel.fusion_summon(kMetalDragon, materials_for(duel)),
             ActionError::NoFusionTarget);
}

TEST(fusion_summon_sends_polymerization_and_the_materials_to_the_graveyard) {
    Duel duel = make_fusion_duel();
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.fusion_summon(kMetalDragon, materials_for(duel)), ActionError::None);

    // Three cards left the hand: the spell and both ingredients.
    CHECK_EQ(duel.player(0).hand.size(), hand_before - 3);
    const auto &grave = duel.player(0).graveyard;
    CHECK_EQ(grave.size(), 3u);
    bool spell_in_grave = false;
    int material_cards = 0;
    for (const CardInstance &card : grave) {
        if (card.id == kPolymerization) spell_in_grave = true;
        if (card.id == kSteelOgre || card.id == kLesserDragon) ++material_cards;
    }
    CHECK(spell_in_grave);
    CHECK_EQ(material_cards, 2);
}

TEST(fusion_summon_puts_the_monster_in_the_first_free_zone_in_attack) {
    Duel duel = make_fusion_duel();
    CHECK_EQ(duel.fusion_summon(kMetalDragon, materials_for(duel)), ActionError::None);

    const auto &slot = duel.monster_slot(0, 0);
    CHECK(slot.has_value());
    if (slot.has_value()) {
        CHECK_EQ(slot->id, static_cast<std::uint16_t>(kMetalDragon));
        CHECK(!slot->face_down);
        CHECK(slot->position == Position::Attack);
        // The catalog props ride along, so the monster can fight with its
        // real ATK instead of entering as a 0/0 body.
        CHECK_EQ(slot->props.atk(), 2800);
    }
    // It left the Fusion Deck: a fusion deck is a supply, not a copy.
    CHECK_EQ(duel.player(0).fusion_deck.size(), 0u);
}

TEST(fusion_summon_is_a_special_summon_and_keeps_the_normal_summon) {
    // Polymerization is a Special Summon: the turn's normal summon is still
    // available, and the instance carries the special flag the summon
    // animation gates on (PocEvent.MonsterSummoned.special).
    Duel duel = make_fusion_duel();
    CHECK_EQ(duel.fusion_summon(kMetalDragon, materials_for(duel)), ActionError::None);
    const auto &slot = duel.monster_slot(0, 0);
    CHECK(slot.has_value());
    if (slot.has_value()) CHECK(slot->special_summoned);
    CHECK(!duel.player(0).normal_summoned_this_turn);

    const std::size_t filler = hand_index(duel, 0, 9);
    CHECK(filler != static_cast<std::size_t>(-1));
    CHECK_EQ(duel.normal_summon(filler, Position::Attack, {}), ActionError::None);
}

TEST(fusion_summon_needs_materials_that_match_the_recipe) {
    Duel duel = make_fusion_duel();
    // Nothing selected.
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {}), ActionError::InvalidFusionMaterials);
    // One ingredient twice is not the recipe.
    const std::size_t ogre = hand_index(duel, 0, kSteelOgre);
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{false, ogre}, {false, ogre}}),
             ActionError::InvalidFusionMaterials);
    // An index outside the hand is not a material.
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{false, ogre}, {false, 99}}),
             ActionError::HandIndexOutOfRange);
}

TEST(fusion_summon_consumes_one_card_per_ingredient_slot) {
    // Twin-Headed Thunder Dragon <= two copies of 424. Two COPIES are legal
    // (different physical cards); the same INDEX twice is not - the ids
    // would match, so this is only caught by rejecting a repeated index.
    Duel duel = make_duel({spell(kPolymerization), monster(424, 1000, 1000),
                           monster(424, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(kTwinHeadedThunder, 2800, 2100)});
    const std::size_t first = 1;   // the two copies lead the hand after the spell
    const std::size_t second = 2;
    CHECK_EQ(duel.player(0).hand[first].id, static_cast<std::uint16_t>(424));
    CHECK_EQ(duel.player(0).hand[second].id, static_cast<std::uint16_t>(424));

    CHECK_EQ(duel.fusion_summon(kTwinHeadedThunder, {{false, first}, {false, first}}),
             ActionError::InvalidFusionMaterials);
    CHECK_EQ(duel.fusion_summon(kTwinHeadedThunder, {{false, first}, {false, second}}),
             ActionError::None);
    // Both copies left the hand; the spell and the two ingredients are in
    // the graveyard.
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);
    CHECK_EQ(duel.player(0).hand.size(), 2u);
}

TEST(fusion_summon_is_a_main_phase_action) {
    Duel duel = make_fusion_duel();
    // The opener has no Battle Phase: reach a later own turn first.
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.enter_battle(), ActionError::None);
    CHECK_EQ(duel.fusion_summon(kMetalDragon, materials_for(duel)),
             ActionError::WrongPhase);
}

TEST(fusion_summon_rejects_without_consuming_anything) {
    // A rejected fusion must leave the hand, the graveyard, the field and
    // the Fusion Deck exactly as they were.
    Duel duel = make_fusion_duel();
    const std::size_t hand_before = duel.player(0).hand.size();
    CHECK_EQ(duel.fusion_summon(kBlueEyesUltimate, materials_for(duel)),
             ActionError::NoFusionTarget);
    CHECK_EQ(duel.player(0).hand.size(), hand_before);
    CHECK_EQ(duel.player(0).graveyard.size(), 0u);
    CHECK_EQ(duel.player(0).fusion_deck.size(), 1u);
    CHECK(!duel.monster_slot(0, 0).has_value());
}

// --- S21.5: materials from the hand AND the field (measured in the video) ----

TEST(fusion_summon_uses_one_field_monster_and_one_hand_card) {
    // The recording (L101): Steel Ogre Grotto #1 summoned, Lesser Dragon still
    // in the hand, Polymerization activated from the hand. The fusion must be
    // legal without summoning the second ingredient.
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(kMetalDragon, 2800, 2800)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSteelOgre), Position::Attack, {}),
             ActionError::None);
    const std::size_t dragon = hand_index(duel, 0, kLesserDragon);
    CHECK(dragon != static_cast<std::size_t>(-1));
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{true, 0}, {false, dragon}}),
             ActionError::None);
    // The freed zone holds the result; the hand card left the hand.
    CHECK_EQ(duel.monster_slot(0, 0)->id, static_cast<std::uint16_t>(kMetalDragon));
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);  // spell + ogre + dragon
    CHECK_EQ(duel.player(0).hand.size(), 2u);       // the two fillers stayed
}

TEST(fusion_summon_takes_both_materials_from_the_field) {
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(kMetalDragon, 2800, 2800)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSteelOgre), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.end_turn(), ActionError::None);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kLesserDragon), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{true, 0}, {true, 1}}), ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->id, static_cast<std::uint16_t>(kMetalDragon));
    CHECK(!duel.monster_slot(0, 1).has_value());
    CHECK_EQ(duel.player(0).graveyard.size(), 3u);
}

TEST(fusion_summon_on_a_full_field_is_legal_when_a_material_is_on_the_field) {
    // Five bodies: the field is full, but the field material vacates its zone.
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(9, 900, 900)},
                          {monster(kMetalDragon, 2800, 2800)}, 9);
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSteelOgre), Position::Attack, {}),
             ActionError::None);
    for (int i = 0; i < 4; ++i) {
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.end_turn(), ActionError::None);
        CHECK_EQ(duel.normal_summon(hand_index(duel, 0, 9), Position::Attack, {}),
                 ActionError::None);
    }
    for (int zone = 0; zone < 5; ++zone) CHECK(duel.monster_slot(0, zone).has_value());
    const std::size_t dragon = hand_index(duel, 0, kLesserDragon);
    CHECK(dragon != static_cast<std::size_t>(-1));
    // Hand-only would be ZoneFull; the field Ogre frees zone 0.
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{true, 0}, {false, dragon}}),
             ActionError::None);
    CHECK_EQ(duel.monster_slot(0, 0)->id, static_cast<std::uint16_t>(kMetalDragon));
}

TEST(fusion_summon_rejects_a_field_ref_to_an_empty_zone) {
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(kMetalDragon, 2800, 2800)});
    const std::size_t dragon = hand_index(duel, 0, kLesserDragon);
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{true, 4}, {false, dragon}}),
             ActionError::InvalidFusionMaterials);
}

TEST(fusion_summon_rejects_the_same_field_zone_twice) {
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(kMetalDragon, 2800, 2800)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSteelOgre), Position::Attack, {}),
             ActionError::None);
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{true, 0}, {true, 0}}),
             ActionError::InvalidFusionMaterials);
}

TEST(fusion_summon_accepts_a_face_down_field_monster) {
    // The engine treats a set body as a legal material (real-era rule: a
    // face-down monster can be fused). Documented as an assumption because
    // the recording only shows a face-up one.
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(kMetalDragon, 2800, 2800)});
    CHECK_EQ(duel.set_monster(hand_index(duel, 0, kSteelOgre), {}), ActionError::None);
    CHECK(duel.monster_slot(0, 0)->face_down);
    const std::size_t dragon = hand_index(duel, 0, kLesserDragon);
    CHECK_EQ(duel.fusion_summon(kMetalDragon, {{true, 0}, {false, dragon}}),
             ActionError::None);
    CHECK(!duel.monster_slot(0, 0)->face_down);
    CHECK_EQ(duel.monster_slot(0, 0)->id, static_cast<std::uint16_t>(kMetalDragon));
}

TEST(fusion_options_offers_a_fusion_whose_material_is_on_the_field) {
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(kMetalDragon, 2800, 2800)});
    CHECK_EQ(duel.normal_summon(hand_index(duel, 0, kSteelOgre), Position::Attack, {}),
             ActionError::None);
    const std::vector<Duel::FusionOption> options = duel.fusion_options();
    CHECK_EQ(options.size(), 1u);
    if (options.size() == 1) {
        CHECK_EQ(options[0].result, static_cast<std::uint16_t>(kMetalDragon));
        // Slot 0 of the recipe is Steel Ogre Grotto #1 (only on the field);
        // slot 1 is Lesser Dragon (still in hand).
        CHECK(options[0].materials[0].from_field);
        CHECK_EQ(options[0].materials[0].index, static_cast<std::size_t>(0));
        CHECK(!options[0].materials[1].from_field);
        CHECK_EQ(duel.player(0).hand[options[0].materials[1].index].id,
                 static_cast<std::uint16_t>(kLesserDragon));
        CHECK_EQ(duel.fusion_summon(
                     options[0].result,
                     {options[0].materials[0], options[0].materials[1]}),
                 ActionError::None);
    }
}
// --- S21.2: fusion_options, the query the selection UI lists ----------------

TEST(fusion_options_lists_the_recipe_and_the_hand_cards_that_pay_for_it) {
    Duel duel = make_fusion_duel();
    const std::vector<Duel::FusionOption> options = duel.fusion_options();
    CHECK_EQ(options.size(), 1u);
    if (options.size() == 1) {
        CHECK_EQ(options[0].result, static_cast<std::uint16_t>(kMetalDragon));
        CHECK_EQ(options[0].count, static_cast<std::uint8_t>(2));
        // The refs point at Steel Ogre Grotto #1 and Lesser Dragon in hand.
        CHECK(!options[0].materials[0].from_field);
        CHECK(!options[0].materials[1].from_field);
        CHECK_EQ(duel.player(0).hand[options[0].materials[0].index].id,
                 static_cast<std::uint16_t>(kSteelOgre));
        CHECK_EQ(duel.player(0).hand[options[0].materials[1].index].id,
                 static_cast<std::uint16_t>(kLesserDragon));
        // The answer is directly usable: the same request must be accepted.
        CHECK_EQ(duel.fusion_summon(
                     options[0].result,
                     {options[0].materials[0], options[0].materials[1]}),
                 ActionError::None);
    }
}

TEST(fusion_options_needs_polymerization_and_a_matching_hand) {
    // No spell in hand: no option even with the ingredients and the Fusion
    // Deck ready.
    Duel duel = make_duel({monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800), monster(7, 700, 700)},
                          {monster(kMetalDragon, 2800, 2800)});
    CHECK(duel.fusion_options().empty());

    // Spell and result present, one ingredient missing.
    Duel partial = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                              monster(9, 900, 900), monster(8, 800, 800),
                              monster(7, 700, 700)},
                             {monster(kMetalDragon, 2800, 2800)});
    CHECK(partial.fusion_options().empty());
}

TEST(fusion_options_is_empty_outside_the_main_phases_and_with_a_full_field) {
    Duel battle = make_fusion_duel();
    // The opener has no Battle Phase: reach a later own turn first.
    CHECK_EQ(battle.end_turn(), ActionError::None);
    CHECK_EQ(battle.end_turn(), ActionError::None);
    CHECK_EQ(battle.enter_battle(), ActionError::None);
    CHECK(battle.fusion_options().empty());

    // Five monsters already on the field: the fusion could not be summoned,
    // so listing it would be a lie. The filler id is 9 so every draw hands
    // the player another body to summon.
    Duel full = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(9, 900, 900)},
                          {monster(kMetalDragon, 2800, 2800)}, 9);
    for (int zone = 0; zone < 5; ++zone) {
        CHECK_EQ(full.normal_summon(hand_index(full, 0, 9), Position::Attack, {}),
                 ActionError::None);
        if (zone < 4) {
            // Each seat plays a turn, so the player gets the next one back.
            CHECK_EQ(full.end_turn(), ActionError::None);
            CHECK_EQ(full.end_turn(), ActionError::None);
        }
    }
    for (int zone = 0; zone < 5; ++zone) CHECK(full.monster_slot(0, zone).has_value());
    CHECK(full.fusion_options().empty());
    // The engine agrees: the fusion is refused for lack of a zone, and
    // nothing is consumed.
    CHECK_EQ(full.fusion_summon(kMetalDragon, materials_for(full)), ActionError::ZoneFull);
    CHECK_EQ(full.player(0).graveyard.size(), 0u);
}

TEST(fusion_options_lists_one_row_per_fusion_deck_candidate) {
    // Two candidates in the Fusion Deck, only one of which the hand can pay
    // for: the list reports exactly the payable one.
    Duel duel = make_duel({spell(kPolymerization), monster(kSteelOgre, 1000, 1000),
                           monster(kLesserDragon, 1000, 1000), monster(9, 900, 900),
                           monster(8, 800, 800)},
                          {monster(36, 2100, 2100), monster(kMetalDragon, 2800, 2800)});
    const std::vector<Duel::FusionOption> options = duel.fusion_options();
    CHECK_EQ(options.size(), 1u);
    if (options.size() == 1) CHECK_EQ(options[0].result, static_cast<std::uint16_t>(kMetalDragon));
}

// --- S21.1 cross-check: the baked table against the shipped bytes -----------
//
// The 55 recipes live in `src/fusion.cpp` as constants so the app works
// without the executable, and a transcription slip there would be silent.
// This test re-derives the table from the INSTALLED executable and compares
// (S21.1 offsets, the same ones `tools/pocextract/fusion.py` uses). It skips
// when the user's copy is not installed: Konami assets are never committed.
TEST(fusion_builtin_matches_the_installed_executable) {
    const char *kPath =
        "C:\\Program Files (x86)\\Konami\\Yu-Gi-Oh! Power of Chaos\\Yugi The "
        "Destiny\\Yugi_Pc.exe";
    std::ifstream in(kPath, std::ios::binary);
    if (!in) {
        std::printf("SKIP fusion_builtin_matches_the_installed_executable: not installed\n");
        return;
    }
    const std::vector<unsigned char> blob((std::istreambuf_iterator<char>(in)),
                                          std::istreambuf_iterator<char>());
    // Table A: 1 747 088, 6-byte records, terminator 999,999,999.
    // Table B: next 16-byte boundary, 8-byte records, terminator 999 x4.
    const std::size_t table_a = 1'747'088;
    const std::size_t table_align = 16;
    auto u16_at = [&blob](std::size_t offset) {
        return static_cast<std::uint16_t>(blob[offset] | (blob[offset + 1] << 8));
    };
    std::vector<FusionRecipe> measured;
    std::size_t cursor = table_a;
    for (;;) {
        const std::uint16_t result = u16_at(cursor);
        const std::uint16_t m1 = u16_at(cursor + 2);
        const std::uint16_t m2 = u16_at(cursor + 4);
        cursor += 6;
        if (result == 999 && m1 == 999 && m2 == 999) break;
        measured.push_back({result, 2, {m1, m2, 0}});
    }
    cursor = (cursor + table_align - 1) / table_align * table_align;
    for (;;) {
        const std::uint16_t result = u16_at(cursor);
        const std::uint16_t m1 = u16_at(cursor + 2);
        const std::uint16_t m2 = u16_at(cursor + 4);
        const std::uint16_t m3 = u16_at(cursor + 6);
        cursor += 8;
        if (result == 999 && m1 == 999 && m2 == 999 && m3 == 999) break;
        measured.push_back({result, 3, {m1, m2, m3}});
    }

    CHECK_EQ(measured.size(), 55u);
    CHECK_EQ(table().size(), measured.size());
    // Every measured record must be in the baked table, in the SAME order,
    // with its material count and ids.
    const std::vector<FusionRecipe> &baked = table().recipes();
    for (std::size_t i = 0; i < measured.size() && i < baked.size(); ++i) {
        CHECK_EQ(baked[i].result, measured[i].result);
        CHECK_EQ(baked[i].material_count, measured[i].material_count);
        for (int slot = 0; slot < 3; ++slot) {
            CHECK_EQ(baked[i].materials[slot], measured[i].materials[slot]);
        }
    }
}
