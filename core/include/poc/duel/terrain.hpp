#pragma once

#include <cstdint>

namespace poc::duel {

// Field spells ("conjuros de campo"): Forest, Wasteland, Mountain, Sogen, Umi
// and Yami. The values are read from `Yugi_Pc.exe`: the stat routine
// FUN_00546470 adds one `int16` per (terrain, monster type) from the table at
// 0x59e268 (6 terrains x 24 types, VA, file offset 0x19E268) to BOTH the ATK
// and the DEF of every face-up monster on either field; the terrain card id
// is mapped to its index by FUN_00542ce0 (0x149..0x14e -> 1..6). The values
// match the cards' own text.
//
// `race` is CardProps::type_code (1 Dragon, 2 Zombie, 3 Fiend, 4 Pyro,
// 5 Sea Serpent, 6 Rock, 7 Machine, 8 Fish, 9 Dinosaur, 10 Insect, 11 Beast,
// 12 Beast-Warrior, 13 Plant, 14 Aqua, 15 Warrior, 16 Winged Beast, 17 Fairy,
// 18 Spellcaster, 19 Thunder, 20 Reptile).
bool is_field_spell(std::uint16_t card_id);

// Points added to ATK and DEF of a monster of `race` while `field_card_id` is
// the active field card (0 when the card does not touch that race). Only the
// six race terrains above; see terrain_effect for the attribute ones.
int terrain_delta(std::uint16_t field_card_id, int race);

// What the active field card does to one monster, ATK and DEF apart.
struct TerrainEffect {
    int atk{0};
    int def{0};
};

// All field cards of the original: the six race terrains (+-200 to both), the
// six ATTRIBUTE terrains (+500 ATK, -400 DEF: Gaia Power 1125 Earth,
// Umiiruka 1126 Water, Molten Destruction 1127 Fire, Rising Air Current 1128
// Wind, Luminous Spark 1129 Light, Mystic Plasma Zone 1130 Dark; table
// 0x59e388 of the exe, indexes 8..13 of FUN_00542ce0) and Chorus of
// Sanctuary 1069 (+500 DEF to Defense Position monsters, index 7).
// `attribute` is CardProps::attribute_raw.
TerrainEffect terrain_effect(std::uint16_t field_card_id, int race, int attribute,
                             bool defense_position);

}  // namespace poc::duel
