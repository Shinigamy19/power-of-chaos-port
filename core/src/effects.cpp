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
    // T4b-2 era staples (real master-catalog ids; substitutions: none —
    // all seven cards exist in the 1115-card catalog, see effects.hpp).
    // Effect monsters: self-destruction triggers (answered through
    // Duel::activate_self_trigger, not from hand).
    table.define(47, {EffectTiming::OnDestroyedSelf,  // Sangan
                      {{OpKind::SearchDeckByMaxAtk, 150, EffectTarget::Self}}});
    table.define(573, {EffectTiming::OnDestroyedSelf,  // Witch of the Black Forest
                       {{OpKind::SearchDeckByMaxAtk, 150,
                         EffectTarget::Self}}});
    // Spells (Ignition, activated from hand).
    table.define(347, {EffectTiming::Ignition,  // Swords of Revealing Light
                       {{OpKind::AttackLock, 3, EffectTarget::Opponent}}});
    table.define(1157, {EffectTiming::Ignition,  // Nobleman of Crossout
                        {{OpKind::RemoveFaceDownOpponent, 0,
                          EffectTarget::Opponent}}});
    table.define(1071, {EffectTiming::Ignition,  // Delinquent Duo (order per
                                            // the original: opponent first)
                        {{OpKind::DiscardRandom, 1, EffectTarget::Opponent},
                         {OpKind::DiscardRandom, 1, EffectTarget::Self}}});
    table.define(1221, {EffectTiming::Ignition,  // Card Destruction
                        {{OpKind::DiscardHandDraw, 0, EffectTarget::Both}}});
    table.define(1070, {EffectTiming::Ignition,  // Confiscation
                        {{OpKind::DiscardRandom, 1, EffectTarget::Opponent}}});
    // T4b-3 flip monsters (real master-catalog ids: 500 / 540 / 427 — all
    // three exist in the 1115-card master, NO substitution; see effects.hpp
    // for the auto-target op rules).
    table.define(500, {EffectTiming::OnFlipSelf,  // Man-Eater Bug
                       {{OpKind::DestroyStrongestOpponentMonster, 0,
                         EffectTarget::Opponent}}});
    table.define(540, {EffectTiming::OnFlipSelf,  // Hane-Hane
                       {{OpKind::ReturnStrongestOpponentToHand, 0,
                         EffectTarget::Opponent}}});
    table.define(427, {EffectTiming::OnFlipSelf,  // Magician of Faith
                       {{OpKind::ReturnFirstSpellFromGyToHand, 0,
                         EffectTarget::Self}}});
    return table;
}

}  // namespace poc::duel
