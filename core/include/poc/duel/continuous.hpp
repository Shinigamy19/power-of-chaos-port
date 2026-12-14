#pragma once

#include <cstdint>

namespace poc::duel {

// Continuous spell / trap cards: they stay FACE-UP in a spell/trap zone and
// change a rule while they are there. The rules are the cards' own text (the
// original scatters them through the engine and only the shared "place on the
// field" handler 0x56e530 is common).
//
// Continuous SPELLS are activated from the hand (they land face-up at once);
// continuous TRAPS are set and then activated during the owner's own Main
// Phase (assumption: the original's timing for them is not captured yet).
enum class Continuous : std::uint8_t {
    None,
    // spells
    Toll,                 // 1066: attacking costs 500 LP per monster (both players)
    ChainEnergy,          // 1078: playing or setting a card from the hand costs 500 LP
    MessengerOfPeace,     // 1131: 100 LP per own Standby Phase; ATK >= 1500 cannot attack
    InsectBarrier,        // 1352: the opponent's Insect-Type monsters cannot attack
    VengefulBogSpirit,    // 1552: no attack the turn a monster is summoned or flipped
    DarkDoor,             // 1538: one attacking monster per player per Battle Phase
    CardOfSafeReturn,     // 1429: draw 1 when a monster is Special Summoned from the Graveyard
    GravekeepersServant,  // 1063: the attacking player sends the top card of the Deck to the GY
    // traps
    GravityBind,          // 1323: Level 4 or higher monsters cannot attack
    MaskOfRestrict,       // 1418: nobody can offer a Tribute
    SolemnWishes,         // 1305: +500 LP for every card drawn
    AquaChorus,           // 1178: same-name monsters on the field get +500 ATK / DEF
    MagicThorn,           // 1038: 500 damage per card the opponent discards
    RobbinGoblin,         // 1045: battle damage makes the opponent discard a random card
    LightOfIntervention,  // 1151: monsters cannot be Set face-down
    FairyBox,             // 1424: each rival attack tosses a coin; a right call makes its ATK 0; 500 LP per own Standby
    // D11 (L96): 1244 Shadow Spell. A Continuous Trap that BINDS to a face-up
    // monster on activation (the original's bind helper 0x545620 with 0x4dc):
    // the bound monster cannot attack (FUN_00544100) and is 700 weaker
    // (0x546a83). Appended so every existing value keeps its number.
    ShadowSpell,
    MirrorWall,   // 1099: the rival's attackers fight with half ATK; 2000 LP per own Standby
    TornadoWall,  // 1423: no battle damage to its controller while Umi is the field
    // A spell, kept last so every value above keeps its number (see is_continuous_spell).
    GroundCollapse,  // 1320: two empty monster zones chosen on activation cannot be used
    // Traps again: the activator names a monster Type (CardInstance::chosen_race, 1..20).
    DnaSurgery,         // 1145: every face-up monster is treated as the chosen Type
    RegulationOfTribe,  // 1146: monsters of the chosen Type cannot attack; 1 Tribute per own Standby
    InfiniteDismissal,  // 1322: End Phase destroys the turn player's Level 3 or lower (non-Special) monsters
};

Continuous continuous_kind(std::uint16_t card_id);

// Spells in the list above (activated from the hand).
bool is_continuous_spell(std::uint16_t card_id);

// Traps in the list above (set, then activated in the owner's Main Phase).
bool is_continuous_trap(std::uint16_t card_id);

}  // namespace poc::duel
