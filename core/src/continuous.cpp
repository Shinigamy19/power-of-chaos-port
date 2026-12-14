#include "poc/duel/continuous.hpp"

namespace poc::duel {

Continuous continuous_kind(std::uint16_t card_id) {
    switch (card_id) {
        case 1066: return Continuous::Toll;
        case 1078: return Continuous::ChainEnergy;
        case 1131: return Continuous::MessengerOfPeace;
        case 1352: return Continuous::InsectBarrier;
        case 1552: return Continuous::VengefulBogSpirit;
        case 1538: return Continuous::DarkDoor;
        case 1429: return Continuous::CardOfSafeReturn;
        case 1063: return Continuous::GravekeepersServant;
        case 1323: return Continuous::GravityBind;
        case 1418: return Continuous::MaskOfRestrict;
        case 1305: return Continuous::SolemnWishes;
        case 1178: return Continuous::AquaChorus;
        case 1038: return Continuous::MagicThorn;
        case 1045: return Continuous::RobbinGoblin;
        case 1151: return Continuous::LightOfIntervention;
        case 1424: return Continuous::FairyBox;
        case 1244: return Continuous::ShadowSpell;
        case 1099: return Continuous::MirrorWall;
        case 1423: return Continuous::TornadoWall;
        case 1320: return Continuous::GroundCollapse;
        case 1145: return Continuous::DnaSurgery;
        case 1146: return Continuous::RegulationOfTribe;
        case 1322: return Continuous::InfiniteDismissal;
        default: return Continuous::None;
    }
}

bool is_continuous_spell(std::uint16_t card_id) {
    const Continuous kind = continuous_kind(card_id);
    return (kind != Continuous::None && kind <= Continuous::GravekeepersServant) ||
           kind == Continuous::GroundCollapse;
}

bool is_continuous_trap(std::uint16_t card_id) {
    const Continuous kind = continuous_kind(card_id);
    return kind > Continuous::GravekeepersServant && kind != Continuous::GroundCollapse;
}

}  // namespace poc::duel
