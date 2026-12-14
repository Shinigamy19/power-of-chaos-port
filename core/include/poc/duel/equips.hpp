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
// How the points are computed. `Static` reads them from EquipRule; the other
// three are recomputed from the live state every time Duel::recompute_equips
// runs, exactly like FUN_00546bd3 does in the original (the dispatch there
// sends 656 / 1449 / 1450 to their own branch instead of FUN_005460a0).
enum class EquipBonus : std::uint8_t {
    Static,             // a fixed amount, read from FUN_005460a0
    PerFaceUpMonster,   // United We Stand 1449: +800 per own face-up monster
                        // (FUN_005431f0 with (side, 1, 0), side = the equip's)
    PerSpellTrapZone,   // Mage Power 1450: +500 per occupied Spell/Trap Zone of
                        // the equip's side plus its Field Zone (FUN_00543480)
    Megamorph,          // 656: the host's ATK becomes double / half of its
                        // printed ATK by the LIFE POINTS comparison
                        // (FUN_00546bf1: FUN_00445810, FUN_0053fbd0)
    PerStandbyPhase,    // 657 Metalmorph / 1060 Stim-Pack: a TRAP that equips
                        // and gains +500 (ATK and DEF) for every own Standby
                        // Phase that passed while it stayed on the field
                        // (aux2 0x565580 default path; counter at card+0xa119e2
                        // bits 2..5). Applied in recompute_equips.
    ForcedStats,        // Cocoon of Evolution 71: FORCES the host's stats to
                        // 0 ATK / 2000 DEF instead of adding (FUN_00546eb4
                        // sets [esi+4]=0 and [esi+8]=0x7d0 on the host).
    AttributeRewrite,   // Scroll of Bewitchment 1448: the host's attribute bits
                        // are REWRITTEN to the chosen attribute every stat pass
                        // (stat case 0x546db6: ((zone_state >> 11) & 7) << 5
                        // XOR-set into word[host+2]; idempotent, no ATK/DEF
                        // change). The chosen attribute (1..6) lives in the
                        // equip slot's attribute_choice until the activation
                        // chooser is ported.
    ChosenStat,         // 7 Completed 962: the stat case 0x546c7e gives the
                        // host +700 ATK or DEF (state word bits 11+ hold the
                        // activation's choice: 1 = ATK, 2 = DEF) but ONLY a
                        // Machine host (race 7) gains points. Applied in
                        // recompute_equips from the slot's stat_choice.
    None,               // registered for its non-stat effect only; adds no
                        // points.
};

// Not ported (an OPTIONAL clause when the card goes to the graveyard, or
// special logic): Cocoon of Evolution 71 (its stats are FORCED, not added:
// FUN_00546eb4 sets 0 / 2000 on the host), Magical Labyrinth 651, Germ
// Infection 1046, Paralyzing Potion 1047, Mask of the Accursed 1419, Ekibyo
// Drakmord 1548, Dragonic Attack 1550 (changes the host's RACE). Cyber Shield
// 316 and Cyclon Laser 1540 ARE ported as specific-monster equips
// (target_ids). The PIERCING battle damage the cards' text mentions for 1540
// and Fairy Meteor Crush 1313 does NOT exist in the binary: 1540's stat class
// is the plain static handler (0x546bc0), 1313 has no stat case at all, and
// the battle region holds no presence check for either id (no push 0x521 /
// push 0x604 0x545620-style call, and the only id compares there are family
// RANGES - 0x520 and 0x605..0x608 - for unrelated flags). Nothing to port.
// Beast of Gilfer 1242 is a MONSTER that equips itself from the graveyard, so
// it never reaches this table. Metalmorph 657 / Stim-Pack 1060 ARE ported
// (trap-activated equip + per-Standby-Phase counter).
// What the card does when it is sent from the field to the graveyard because
// the monster it equips left (the cards' own text).
enum class EquipLeave : std::uint8_t {
    None,
    Burn500,      // Black Pendant: 500 points of direct damage to the opponent
    DeckTop,      // Horn of the Unicorn, Sword of Deep-Seated: back on top of the deck
    ReturnControl,  // Snatch Steal 1068: the stolen monster goes back to its owner
    ToOwnerHand,  // Ekibyo Drakmord 1548: back in its owner's hand whenever it
                  // leaves (leave case 0x56561c computes the side opposite of
                  // the host = the equip's controller)
};

struct EquipRule {
    std::uint16_t id;
    int race;       // CardProps::type_code the monster must have, 0 = any
    int attribute;  // CardProps::attribute_raw the monster must have, -1 = any
    int atk;        // points added to ATK (ignored by a dynamic EquipBonus)
    int def;        // points added to DEF (ignored by a dynamic EquipBonus)
    EquipLeave leave{EquipLeave::None};
    EquipBonus bonus{EquipBonus::Static};
    // Specific monster ids this equip may target (0-terminated, up to 3).
    // When target_ids[0] == 0 the filter is race/attribute only. Cyber Shield
    // 316 (FUN_005461d8) and Cyclon Laser 1540 (0x5463b2) read the EQUIPPED
    // monster's own id (0x401a70) instead of its race or attribute: 316 only
    // fits Harpie Lady 61 / Harpie Lady Sisters 62 / the 1249 printing, and
    // 1540 only Gradius 1339. Appended so every positional row above stays
    // valid.
    std::uint16_t target_ids[3]{0, 0, 0};
    // D11 (L101): a race the host must NOT have. Paralyzing Potion 1047 and
    // Germ Infection 1046 are "non Machine" (filter 0x54fffb:
    // `cmp [esp+0x1c], 7; setne`). -1 = no exclusion.
    int exclude_race{-1};
};

// The rule of an equip card, or nullptr when `card_id` is not a ported equip.
const EquipRule *find_equip(std::uint16_t card_id);

// True when the monster (`host_id`, `props`) is a legal target of `rule`. The
// id matters only for the specific-monster equips (target_ids != 0).
bool equip_accepts(const EquipRule &rule, std::uint16_t host_id,
                   const CardProps &props);

}  // namespace poc::duel
