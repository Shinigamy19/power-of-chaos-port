#include "poc/duel/rituals.hpp"

namespace poc::duel {

namespace {

// (spell, monster, level) read from the exe table 0x5aa9f0.
constexpr RitualRule kRituals[] = {
    {672, 355, 7},   {670, 359, 8},  {669, 363, 8},  {673, 364, 6},
    {675, 700, 6},   // Commencement Dance -> Performance of Sword
    {676, 701, 6},   // Hamburger Recipe -> Hungry Burger
    {678, 703, 7},   // Novox's Prayer -> Skull Guardian
    {693, 708, 7},
    {691, 709, 8},   // Turtle Oath -> Crab Turtle
    {696, 715, 7},   {695, 716, 8},  {699, 717, 7},
    {698, 718, 6},   // Revival of Dokurorider -> Dokurorider
    {720, 721, 8},   // Dark Magic Ritual -> Magician of Black Chaos
    {958, 730, 1},   // Black Illusion Ritual -> Relinquished
    {1416, 1411, 8}, // Curse of the Masked Beast -> The Masked Beast
};

}  // namespace

const RitualRule *find_ritual(std::uint16_t spell_id) {
    for (const RitualRule &rule : kRituals) {
        if (rule.spell == spell_id) return &rule;
    }
    return nullptr;
}

}  // namespace poc::duel
