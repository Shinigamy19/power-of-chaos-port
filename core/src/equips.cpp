#include "poc/duel/equips.hpp"

namespace poc::duel {

namespace {

constexpr int kAny = 0;
constexpr int kNoAttr = -1;

// Race numbers: 1 Dragon, 2 Zombie, 3 Fiend, 7 Machine, 9 Dinosaur, 10 Insect,
// 11 Beast, 12 Beast-Warrior, 13 Plant, 14 Aqua, 15 Warrior, 16 Winged Beast,
// 17 Fairy, 18 Spellcaster, 19 Thunder. Attributes: 1 Light, 2 Dark, 3 Water,
// 4 Fire, 5 Earth, 6 Wind.
constexpr EquipRule kEquips[] = {
    {300, 15, kNoAttr, 300, 300},   // Legendary Sword
    {301, kAny, 2, 400, -200},      // Sword of Dark Destruction
    {302, 3, kNoAttr, 300, 300},    // Dark Energy
    {303, kAny, kNoAttr, 1000, 0},  // Axe of Despair: unconditional (FUN_00546111)
    {304, 10, kNoAttr, 300, 300},   // Laser Cannon Armor
    {305, 10, kNoAttr, 700, 0},     // Insect Armor with Laser Cannon: Insect +700 ATK (FUN_0054612d)
    {306, kAny, 1, 400, -200},      // Elf's Light
    {307, 11, kNoAttr, 300, 300},   // Beast Fangs
    {308, kAny, 3, 400, -200},      // Steel Shell
    {309, 13, kNoAttr, 300, 300},   // Vile Germs
    {311, 17, kNoAttr, 300, 300},   // Silver Bow and Arrow
    {312, kAny, kNoAttr, 0, 800},   // Horn of Light: DEF only (FUN_005461a0)
    {314, 1, kNoAttr, 300, 300},    // Dragon Treasure
    {315, 19, kNoAttr, 300, 300},   // Electro-Whip
    // Cyber Shield: only Harpie Lady 61 / Harpie Lady Sisters 62 / the 1249
    // printing, +500 ATK (FUN_005461d8 compares the equipped monster's id).
    {316, kAny, kNoAttr, 500, 0, EquipLeave::None, EquipBonus::Static, {61, 62, 1249}},
    {318, 12, kNoAttr, 300, 300},   // Mystical Moon
    {320, kAny, kNoAttr, 700, 0},   // Malevolent Nuzzler: unconditional (FUN_00546393)
    {321, 2, kNoAttr, 300, 300},    // Violet Crystal
    {322, 18, kNoAttr, 300, 300},   // Book of Secret Arts
    {323, kAny, 5, 400, -200},      // Invigoration: EARTH +400/-200 (FUN_00546251)
    {324, 7, kNoAttr, 300, 300},    // Machine Conversion Factory
    {325, 9, kNoAttr, 300, 300},    // Raise Body Heat
    {326, 16, kNoAttr, 300, 300},   // Follow Wind
    {327, 14, kNoAttr, 300, 300},   // Power of Kaishin
    {650, kAny, kNoAttr, 500, 0},   // Kunai with Chain: unconditional (FUN_0054621c)
    {653, kAny, 4, 700, 0},         // Salamandra
    {667, kAny, 1, 700, 0},         // Bright Castle: LIGHT +700 ATK (FUN_005462dc)
    // FUN_00546bd3 sends Megamorph to its own branch instead of FUN_005460a0.
    {656, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::Megamorph},  // Megamorph
    {1012, kAny, 4, 400, -200},     // Burning Spear
    {1013, kAny, 6, 400, -200},     // Gust Fan
    {310, kAny, kNoAttr, 500, 0, EquipLeave::Burn500},    // Black Pendant
    {313, kAny, kNoAttr, 700, 700, EquipLeave::DeckTop},  // Horn of the Unicorn
    {1042, kAny, kNoAttr, 500, 500, EquipLeave::DeckTop}, // Sword of Deep-Seated
    {1058, kAny, kNoAttr, -500, -500},  // Ring of Magnetism (FUN_0054635f)
    {1182, 15, kNoAttr, 700, 0},        // Sword of Dragon's Soul: Warrior (FUN_00546384)
    {1420, kAny, kNoAttr, 1000, -1000}, // Mask of Brutality (FUN_0054639a)
    {1422, 15, kNoAttr, 800, 0},        // Lightning Blade: Warrior (FUN_005463d1)
    // FUN_00546bd3 gives these two their own branch instead of FUN_005460a0.
    {1449, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::PerFaceUpMonster},  // United We Stand
    {1450, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::PerSpellTrapZone},  // Mage Power
{1068, kAny, kNoAttr, 0, 0, EquipLeave::ReturnControl, EquipBonus::None},  // Snatch Steal (control equip, f54c930)
{657, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::PerStandbyPhase},    // Metalmorph (trap equip, +500 per own Standby)
{1060, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::PerStandbyPhase},   // Stim-Pack (trap equip, +500 per own Standby)
// Cocoon of Evolution: FORCES host stats to 0 ATK / 2000 DEF (FUN_00546eb4).
{71, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::ForcedStats},
// Dragonic Attack: Warrior-only, +500/+500 AND the host is treated as Dragon
// (FUN_00546e57 rewrites the host race; see race_override in duel.hpp).
{1550, 15, kNoAttr, 500, 500},
// D11 (L101): the three attack-lock equips (checked by equip_attack_locked
// from FUN_00571810). None of them changes stats; 1047 needs a NON-Machine
// host (filter 0x54fffb), 1419 and 1548 fit any host (filter 0x54fe6c).
// NOT yet ported: 1419's 500 LP burn on the controller's Standby Phase and
// 1548's destroy-at-end-of-the-2nd-turn + return to the owner's hand.
// D11 (L103): Germ Infection 1046 — host gains +100 ATK/DEF per own Standby Phase.
// (FUN_00571906 walks the host's S/T zone and counts face-up Germ Infection
//  equips, applying +100 ATK/DEF per count; see also 1060 Stim-Pack / 657 Metalmorph).
// D11 (L104): Royal Decree 1033 / Imperial Order 1154 — already ported elsewhere.
// 7 Completed 962 — an EQUIP (row 147 of the 0x5aaa38 table: can-activate
// 0x555f40, the shared any-face-up filter 0x54fc80, activation 0x5669d0),
// NOT a trap: the earlier "Royal Trap / FUN_005719d9 choice UI" label was a
// misreading (0x5719d9 is the trap gate checking for 1419 via push 0x58b).
// Its stat case 0x546c7e gives the host +700 ATK or DEF (0x2bc) only while
// the host is Machine (race 7), the ATK/DEF pick coming from the activation's
// choice in the zone state word bits 11+ (1 = ATK, 2 = DEF).
{1047, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::Static, {0, 0, 0}, 7},
{1046, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::PerStandbyPhase, {0, 0, 0}, 0},
{962, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::ChosenStat, {0, 0, 0}, 0},
{1419, kAny, kNoAttr, 0, 0},
{1548, kAny, kNoAttr, 0, 0, EquipLeave::ToOwnerHand},
// D11 (L106): Scroll of Bewitchment 1448 — the stat case 0x546db6 REWRITES
// the host's attribute bits to the chosen attribute every stat pass
// (((zone_state >> 11) & 7) << 5, idempotent, no ATK/DEF change). The chosen
// attribute (1..6) lives in the S/T slot's attribute_choice until the
// activation chooser is ported; 0 = no rewrite.
{1448, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::AttributeRewrite, {0, 0, 0}, 0},
// Cyclon Laser: only Gradius 1339, +300 ATK (0x5463b2 compares the equipped
// monster's id). Its piercing battle damage is applied in duel.cpp.
{1540, kAny, kNoAttr, 300, 0, EquipLeave::None, EquipBonus::Static, {1339}},
// Magical Labyrinth 651: only Labyrinth Wall 365 (Joey filter: host id ==
// 0x16d). No stat change; tributing the host summons Wall Shadow 368 from the
// deck (see Duel::maybe_labyrinth_shadow).
{651, kAny, kNoAttr, 0, 0, EquipLeave::None, EquipBonus::None, {365}},
// Fairy Meteor Crush 1313: row 338 of the original's handler table uses the
// shared equip step and the shared filter (any face-up monster of either
// field) and has NO stat case at all; its whole effect is the piercing battle
// damage applied in duel.cpp (FUN_00539ac0).
{1313, kAny, kNoAttr, 0, 0},
};

}  // namespace

const EquipRule *find_equip(std::uint16_t card_id) {
    for (const EquipRule &rule : kEquips) {
        if (rule.id == card_id) return &rule;
    }
    return nullptr;
}

bool equip_accepts(const EquipRule &rule, std::uint16_t host_id,
                   const CardProps &props) {
    if (!props.is_monster()) return false;
    if (rule.target_ids[0] != 0) {
        // Specific-monster equip (Cyber Shield / Cyclon Laser): the original
        // compares the equipped monster's own id, not its race or attribute.
        bool match = false;
        for (std::uint16_t id : rule.target_ids) {
            if (id == 0) break;
            if (id == host_id) { match = true; break; }
        }
        if (!match) return false;
    }
    if (rule.race != kAny && props.type_code != rule.race) return false;
    if (rule.exclude_race >= 0 && props.type_code == rule.exclude_race) return false;
    if (rule.attribute != kNoAttr && props.attribute_raw != rule.attribute) return false;
    return true;
}

}  // namespace poc::duel
