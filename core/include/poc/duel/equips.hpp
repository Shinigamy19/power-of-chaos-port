#pragma once

#include <cstdint>

#include "poc/duel/cards.hpp"

namespace poc::duel {

// Equip spells with a plain stat change. The rules are read from the original:
// the stat helper FUN_005460a0 holds, per card id, the monster type / attribute
// that must match and the ATK / DEF it adds, and the target filter FUN_0054fc80
// accepts any FACE-UP monster of EITHER field that matches. The values equal
// the cards' own text.
//
// Not ported (an OPTIONAL clause when the card goes to the graveyard, or
// special logic): Axe of Despair 303, Horn of Light 312, Malevolent Nuzzler 320,
// Cocoon of Evolution 71, Magical
// Labyrinth 651, Megamorph 656, Metalmorph 657, 7 Completed 962, Germ Infection
// 1046, Paralyzing Potion 1047, Ring of Magnetism 1058, Stim-Pack 1060, Sword
// of Dragon's Soul 1182, Fairy Meteor Crush 1313, Mask of the Accursed 1419,
// Mask of Brutality 1420, Lightning Blade 1422, United We Stand 1449, Mage
// Power 1450, Cyclon Laser 1540, Ekibyo Drakmord 1548, Dragonic Attack 1550.
// What the card does when it is sent from the field to the graveyard because
// the monster it equips left (the cards' own text).
enum class EquipLeave : std::uint8_t {
    None,
    Burn500,  // Black Pendant: 500 points of direct damage to the opponent
    DeckTop,  // Horn of the Unicorn, Sword of Deep-Seated: back on top of the deck
};

struct EquipRule {
    std::uint16_t id;
    int race;       // CardProps::type_code the monster must have, 0 = any
    int attribute;  // CardProps::attribute_raw the monster must have, -1 = any
    int atk;        // points added to ATK
    int def;        // points added to DEF
    EquipLeave leave{EquipLeave::None};
};

// The rule of an equip card, or nullptr when `card_id` is not a ported equip.
const EquipRule *find_equip(std::uint16_t card_id);

// True when `props` is a legal target of `rule`.
bool equip_accepts(const EquipRule &rule, const CardProps &props);

}  // namespace poc::duel
