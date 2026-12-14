#include "poc/duel/fusion.hpp"

namespace poc::duel {

namespace {

// The 55 recipes measured out of the shipped executable (S21.1). Generated
// from `python -m pocextract fusion <Yugi_Pc.exe>` - never transcribed by
// hand - and cross-checked by `tests/fusion_test.cpp` against the installed
// executable when the machine has it.
//
// Layout mirrors the data: the 52 two-material records first (the file's
// table A), then the 3 three-material records (table B). Ids only.
constexpr FusionRecipe kBuiltinRecipes[] = {
    // Table A: 52 two-material recipes.
    {14, 2, {141, 292, 0}},
    {29, 2, {23, 99, 0}},
    {36, 2, {37, 38, 0}},
    {42, 2, {159, 160, 0}},
    {68, 2, {3, 15, 0}},
    {85, 2, {4, 200, 0}},
    {91, 2, {25, 90, 0}},
    {114, 2, {1, 103, 0}},
    {132, 2, {146, 209, 0}},
    {167, 2, {156, 199, 0}},
    {188, 2, {207, 281, 0}},
    {214, 2, {23, 243, 0}},
    {216, 2, {21, 81, 0}},
    {222, 2, {386, 646, 0}},
    {229, 2, {188, 250, 0}},
    {271, 2, {12, 100, 0}},
    {293, 2, {171, 295, 0}},
    {369, 2, {411, 511, 0}},
    {384, 2, {94, 119, 0}},
    {388, 2, {235, 279, 0}},
    // The measured anchor: Metal Dragon <= Steel Ogre Grotto #1 + Lesser
    // Dragon, the only occurrence of that triple in the whole executable.
    {408, 2, {556, 560, 0}},
    {426, 2, {6, 602, 0}},
    {436, 2, {438, 542, 0}},
    {457, 2, {395, 536, 0}},
    {464, 2, {537, 635, 0}},
    {466, 2, {124, 465, 0}},
    {470, 2, {148, 559, 0}},
    {472, 2, {150, 290, 0}},
    {481, 2, {569, 643, 0}},
    {486, 2, {64, 566, 0}},
    {494, 2, {573, 611, 0}},
    {507, 2, {31, 416, 0}},
    {508, 2, {31, 80, 0}},
    {520, 2, {145, 580, 0}},
    {530, 2, {73, 432, 0}},
    {532, 2, {51, 479, 0}},
    {544, 2, {9, 35, 0}},
    {563, 2, {35, 96, 0}},
    {571, 2, {634, 648, 0}},
    {593, 2, {5, 619, 0}},
    // The SAME id twice is a real recipe, not a typo: this is why the
    // matcher counts materials instead of comparing sets.
    {612, 2, {424, 424, 0}},
    {616, 2, {429, 549, 0}},
    {617, 2, {233, 298, 0}},
    {638, 2, {274, 444, 0}},
    {706, 2, {161, 174, 0}},
    {712, 2, {81, 711, 0}},
    {812, 2, {3, 760, 0}},
    {1241, 2, {746, 1240, 0}},
    {1334, 2, {730, 1333, 0}},
    {1404, 2, {1403, 1402, 0}},
    {1445, 2, {1444, 1446, 0}},
    {1526, 2, {1523, 1525, 0}},
    // Table B: 3 three-material recipes. Id 0 is a REAL card (Blue-Eyes
    // White Dragon), so the first record is Blue-Eyes Ultimate Dragon from
    // three of them - not an empty record.
    {379, 3, {0, 0, 0}},
    {441, 3, {392, 602, 625}},
    {564, 3, {473, 625, 645}},
};

constexpr std::uint16_t kUsed = 0xFFFF;  // never a real card id

}  // namespace

void FusionTable::add(const FusionRecipe &recipe) { recipes_.push_back(recipe); }

const FusionRecipe *FusionTable::find(
    std::uint16_t result, const std::vector<std::uint16_t> &materials) const {
    for (const FusionRecipe &recipe : recipes_) {
        if (recipe.result != result) continue;
        if (recipe.material_count != materials.size()) continue;
        // Multiset match: every chosen id consumes one recipe slot. Two
        // copies of a material must come from two chosen cards, and (424,
        // 424) shows the same id may fill both slots.
        std::uint16_t slots[3] = {0, 0, 0};
        for (std::size_t i = 0; i < materials.size(); ++i) slots[i] = recipe.materials[i];
        bool matched = true;
        for (const std::uint16_t id : materials) {
            bool consumed = false;
            for (std::size_t slot = 0; slot < materials.size(); ++slot) {
                if (slots[slot] == id) {
                    slots[slot] = kUsed;
                    consumed = true;
                    break;
                }
            }
            if (!consumed) {
                matched = false;
                break;
            }
        }
        if (matched) return &recipe;
    }
    return nullptr;
}

FusionTable FusionTable::builtin() {
    FusionTable table;
    for (const FusionRecipe &recipe : kBuiltinRecipes) table.add(recipe);
    return table;
}

}  // namespace poc::duel
