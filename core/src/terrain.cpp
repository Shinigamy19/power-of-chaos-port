#include "poc/duel/terrain.hpp"

namespace poc::duel {

namespace {

struct Terrain {
    std::uint16_t id;
    int plus[7];   // races raised by 200 (0 terminated)
    int minus[3];  // races lowered by 200 (0 terminated)
};

// Rows copied from the exe table at 0x59e268 (see terrain.hpp).
constexpr Terrain kTerrains[] = {
    {329, {10, 11, 12, 13, 0}, {0}},           // Forest
    {330, {2, 6, 9, 0}, {0}},                  // Wasteland
    {331, {1, 16, 19, 0}, {0}},                // Mountain
    {332, {12, 15, 0}, {0}},                   // Sogen
    {333, {5, 8, 14, 19, 0}, {4, 7, 0}},       // Umi
    {334, {3, 18, 0}, {17, 0}},                // Yami
};

constexpr int kStep = 200;

// Attribute terrains (table 0x59e388): id -> the attribute it raises.
struct AttributeTerrain {
    std::uint16_t id;
    int attribute;  // CardProps::attribute_raw
};
constexpr AttributeTerrain kAttributeTerrains[] = {
    {1125, 5},  // Gaia Power: Earth
    {1126, 3},  // Umiiruka: Water
    {1127, 4},  // Molten Destruction: Fire
    {1128, 6},  // Rising Air Current: Wind
    {1129, 1},  // Luminous Spark: Light
    {1130, 2},  // Mystic Plasma Zone: Dark
};
constexpr int kChorusOfSanctuary = 1069;

}  // namespace

bool is_field_spell(std::uint16_t card_id) {
    for (const Terrain &terrain : kTerrains) {
        if (terrain.id == card_id) return true;
    }
    for (const AttributeTerrain &terrain : kAttributeTerrains) {
        if (terrain.id == card_id) return true;
    }
    return card_id == kChorusOfSanctuary;
}

TerrainEffect terrain_effect(std::uint16_t field_card_id, int race, int attribute,
                             bool defense_position) {
    TerrainEffect out;
    if (field_card_id == kChorusOfSanctuary) {
        if (defense_position) out.def = 500;
        return out;
    }
    for (const AttributeTerrain &terrain : kAttributeTerrains) {
        if (terrain.id == field_card_id) {
            if (terrain.attribute == attribute) {
                out.atk = 500;
                out.def = -400;
            }
            return out;
        }
    }
    out.atk = out.def = terrain_delta(field_card_id, race);
    return out;
}

int terrain_delta(std::uint16_t field_card_id, int race) {
    for (const Terrain &terrain : kTerrains) {
        if (terrain.id != field_card_id) continue;
        for (const int r : terrain.plus) {
            if (r == 0) break;
            if (r == race) return kStep;
        }
        for (const int r : terrain.minus) {
            if (r == 0) break;
            if (r == race) return -kStep;
        }
        return 0;
    }
    return 0;
}

}  // namespace poc::duel
