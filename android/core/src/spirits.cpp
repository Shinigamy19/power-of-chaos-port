#include "poc/duel/spirits.hpp"

namespace poc::duel {

namespace {
const SpiritRule kSpirits[] = {
    {1517, Attribute::Water},  // Aqua Spirit
    {1519, Attribute::Wind},   // Garuda the Wind Spirit
};
}  // namespace

const SpiritRule *find_spirit(std::uint16_t id) {
    for (const SpiritRule &rule : kSpirits) {
        if (rule.id == id) return &rule;
    }
    return nullptr;
}

}  // namespace poc::duel
