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

}  // namespace

bool is_field_spell(std::uint16_t card_id) {
    for (const Terrain &terrain : kTerrains) {
        if (terrain.id == card_id) return true;
    }
    return false;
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
