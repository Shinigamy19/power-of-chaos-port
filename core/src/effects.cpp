#include "poc/duel/effects.hpp"

namespace poc::duel {

const CardEffect *EffectTable::find(std::uint16_t card_id) const {
    auto it = effects_.find(card_id);
    return it == effects_.end() ? nullptr : &it->second;
}

void EffectTable::define(std::uint16_t card_id, CardEffect effect) {
    effects_[card_id] = std::move(effect);
}

EffectTable EffectTable::builtin() {
    EffectTable table;
    // Spells (Ignition, activated from hand).
    table.define(1010, {EffectTiming::Ignition,      // Pot of Greed
                        {{OpKind::Draw, 2, EffectTarget::Self}}});
    table.define(335, {EffectTiming::Ignition,       // Dark Hole
                       {{OpKind::DestroyAllMonsters, 0, EffectTarget::Both}}});
    table.define(336, {EffectTiming::Ignition,       // Raigeki
                       {{OpKind::DestroyOpponentMonsters, 0, EffectTarget::Opponent}}});
    table.define(1008, {EffectTiming::Ignition,      // Monster Reborn
                        {{OpKind::SpecialSummonFromGraveyard, 0,
                          EffectTarget::GraveyardMonster}}});
    table.define(1040, {EffectTiming::Ignition,      // Fusion Sage (see effects.hpp)
                        {{OpKind::SearchDeckById, 1003, EffectTarget::Self}}});
    // Traps (set; trigger windows).
    table.define(1002, {EffectTiming::OnSummon,      // Trap Hole
                        {{OpKind::DestroySummonedMonster, 0,
                          EffectTarget::SummonedMonster}}});
    table.define(1056, {EffectTiming::OnAttackDeclared,  // Mirror Force
                        {{OpKind::DestroyOpponentMonsters, 1,
                          EffectTarget::Opponent}}});
    return table;
}

}  // namespace poc::duel
