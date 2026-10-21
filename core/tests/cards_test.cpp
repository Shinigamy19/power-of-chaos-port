#include "poc/duel/cards.hpp"
#include "poc/duel/duel.hpp"
#include "test_support.hpp"

using poc::duel::Attribute;
using poc::duel::CardProps;
using poc::duel::SubType;

// Real card_prop.bin words captured from the Yugi the Destiny data files
// (verified by decoding known cards: Earthbound Spirit 500/2000 Earth Fiend,
// Blue-Eyes Ultimate Dragon 4500/3800 Light Dragon Fusion).
TEST(cards_decode_properties_layout) {
    CardProps spirit = CardProps::decode(0xA83064C8);
    CHECK(spirit.attribute() == Attribute::Earth);
    CHECK_EQ(spirit.level, 4);
    CHECK_EQ(spirit.type_code, 0x03);  // Fiend
    CHECK(spirit.sub_type == SubType::Normal);
    CHECK_EQ(spirit.atk(), 500);
    CHECK_EQ(spirit.def(), 2000);
}

TEST(cards_scale_atk_def_by_ten) {
    CardProps props = CardProps::decode(0x4A71548C);
    CHECK_EQ(props.atk(), 1700);  // Ancient Tool
    CHECK_EQ(props.def(), 1400);
    CHECK(props.attribute() == Attribute::Dark);
    CHECK_EQ(props.type_code, 0x07);  // Machine
}

TEST(cards_fusion_sub_type_and_twelve_stars) {
    // Blue-Eyes Ultimate Dragon: Light, level 12, Dragon, Fusion, 4500/3800.
    CardProps props = CardProps::decode(
        (1u << 29) | (12u << 25) | (0x01u << 20) | (2u << 18) | (450u << 9) | 380u);
    CHECK(props.attribute() == Attribute::Light);
    CHECK_EQ(props.level, 12);
    CHECK(props.sub_type == SubType::Fusion);
    CHECK_EQ(props.atk(), 4500);
    CHECK_EQ(props.def(), 3800);
}

TEST(cards_engine_version_is_reported) {
    // Kept from the scaffold: JNI surfaces this string.
    CHECK(poc::duel::engine_version() != nullptr);
}
