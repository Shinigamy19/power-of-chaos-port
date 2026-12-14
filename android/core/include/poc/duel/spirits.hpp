#pragma once

#include "poc/duel/cards.hpp"

#include <cstdint>

namespace poc::duel {

// Aqua Spirit (1517) and Garuda the Wind Spirit (1519). The original gives them
// one table row each (handler 0x562920, no target filter, no precondition): the
// card is activated from the hand and Special Summoned by removing from play 1
// monster of the matching Attribute from the own Graveyard (the handler raises
// the removal action 0xa3, then summons). Their second effect (the opponent's
// Standby Phase) is not in the table: the phase state machine at 0x5776b4 asks
// the controller of a face-up spirit, when the turn player has a face-up
// monster, whether to change the battle position of 1 of that player's face-up
// monsters (0x543010 counts the face-up spirit, 0x5431f0(turn, 1, 0) the
// face-up monsters).
struct SpiritRule {
    std::uint16_t id;
    Attribute attribute;  // the Graveyard monster that must be removed from play
};

// The rule of a spirit, or nullptr for any other card.
const SpiritRule *find_spirit(std::uint16_t id);

}  // namespace poc::duel
