#pragma once

#include <cstdint>

namespace poc::duel {

// Ritual spells. The original keeps them in a table of 16 words at 0x5aa9f0
// (13 bits ritual monster id, 13 bits ritual spell id, 6 bits minimum level),
// read by the precondition FUN_0056b490: the player must hold the ritual
// monster in hand and the Level Stars of the monsters it can offer as a
// Tribute (field + hand) must reach the level. Eight of the sixteen ids are in
// no card pack (355/359/363/364/708/715/716/717 and their spells), they are
// kept so the table is complete.
struct RitualRule {
    std::uint16_t spell;
    std::uint16_t monster;
    int level;  // total Level Stars to offer
};

// The rule of a ritual spell, or nullptr for any other card.
const RitualRule *find_ritual(std::uint16_t spell_id);

}  // namespace poc::duel
