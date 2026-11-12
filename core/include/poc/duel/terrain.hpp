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
// the active field card (0 when the card does not touch that race).
int terrain_delta(std::uint16_t field_card_id, int race);

}  // namespace poc::duel
