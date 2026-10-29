#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

namespace poc::duel {

// S21.1/S21.2: one fusion recipe. `result` and every material are card ids
// from the Power of Chaos master catalog.
//
// NOTE (measured trap): id 0 is a REAL card - Blue-Eyes White Dragon - not a
// "no material" marker. (379, {0, 0, 0}) is Blue-Eyes Ultimate Dragon from
// THREE Blue-Eyes White Dragons, so material_count decides how many of the
// three slots are meaningful and a zero is never padding.
struct FusionRecipe {
    std::uint16_t result;
    std::uint8_t material_count;  // 2 or 3 (the only widths the data holds)
    std::uint16_t materials[3];
};

// The fusion table measured out of the shipped executable (S21.1, see
// `tools/pocextract/fusion.py`). Materials are a MULTISET: the data lists an
// order (Metal Dragon <= 556 + 560) but a fusion is a set of ingredients, so
// a caller may present them in any order - and (612, {424, 424}) proves the
// same id may appear twice, so counting matters.
class FusionTable {
public:
    // The 55 recipes of the shipped build: 52 two-material and 3
    // three-material. Ids only; the card names live in the catalog.
    static FusionTable builtin();

    void add(const FusionRecipe &recipe);
    std::size_t size() const { return recipes_.size(); }
    const std::vector<FusionRecipe> &recipes() const { return recipes_; }

    // The recipe that turns exactly `materials` into `result`, or nullptr.
    // Order-insensitive, multiplicity-sensitive.
    const FusionRecipe *find(
        std::uint16_t result, const std::vector<std::uint16_t> &materials) const;

private:
    std::vector<FusionRecipe> recipes_;
};

}  // namespace poc::duel
