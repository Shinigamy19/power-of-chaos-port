#pragma once

#include <cstdint>
#include <unordered_map>
#include <vector>

namespace poc::duel {

// Era-2003 Power of Chaos card effects (T4b). No chain stack: an effect
// resolves immediately and completely when activated; there is no response
// window during resolution. Traps cannot be activated the turn they are set
// and normal spells activate only in a Main Phase.

// When an effect can fire:
// - Ignition: activated manually from hand (normal spells), Main Phase only.
// - OnSummon: a set spell/trap that triggers right after a monster is
//   successfully summoned by the OPPONENT of the card's controller
//   (e.g. Trap Hole). Face-down monster sets do not trigger it.
// - OnAttackDeclared: a set spell/trap that triggers when the OPPONENT
//   declares an attack, BEFORE any damage (e.g. Mirror Force).
enum class EffectTiming : std::uint8_t { Ignition, OnSummon, OnAttackDeclared };

// The small fixed op vocabulary the engine understands. Each op documents
// the EffectTarget it consumes:
// - Draw: Self (controller draws `param` cards) or Opponent (forced draw);
//   the builtin table only uses Self. Deck-out uses the same loss timing as
//   the draw phase: losing happens on the draw attempt that finds an empty
//   deck, so drawing the last card succeeds and the NEXT draw attempt loses.
// - DestroyAllMonsters: Both (every monster on both fields, any position).
// - DestroyOpponentMonsters: Opponent (the effect CONTROLLER's opponent —
//   for Mirror Force the controller is the defender, so this hits the
//   attacker's side). `param` 0 = any position (Raigeki), 1 = attack
//   position only (Mirror Force).
// - DestroySummonedMonster: SummonedMonster (the slot named by the open
//   OnSummon trigger window; no-op if that slot is already empty).
// - SpecialSummonFromGraveyard: GraveyardMonster (controller's OWN
//   graveyard, first monster from the front of the graveyard vector —
//   SIMPLIFICATION vs the original, which lets you pick: the engine takes
//   the first monster found. Summoned face-up attack into the controller's
//   first empty monster zone; no-op if the graveyard has no monster or the
//   field is full).
// - SearchDeckById: Self (controller's own deck). `param` = the card id to
//   find (the builtin Fusion Sage entry uses the real Polymerization id
//   1003); `param` 0 = the first monster on top of the deck. SIMPLIFICATION:
//   the deck is not shuffled after the search (the original shuffles).
enum class OpKind : std::uint8_t {
    Draw,
    DestroyAllMonsters,
    DestroyOpponentMonsters,
    DestroySummonedMonster,
    SpecialSummonFromGraveyard,
    SearchDeckById,
};

// Which side/subject an op applies to. Mapping is documented per op above;
// the enum stays small on purpose (Self/Opponent/Both for side-based ops,
// SummonedMonster/GraveyardMonster for the two subject-based ops).
enum class EffectTarget : std::uint8_t {
    Self,
    Opponent,
    Both,
    SummonedMonster,
    GraveyardMonster,
};

struct Operation {
    OpKind kind{OpKind::Draw};
    std::int16_t param{0};
    EffectTarget target{EffectTarget::Self};
};

struct CardEffect {
    EffectTiming timing{EffectTiming::Ignition};
    std::vector<Operation> ops;
};

// Card-id -> effect registry. A Duel holds a NON-OWNING pointer to one
// table for its whole lifetime: the table must outlive the Duel.
class EffectTable {
public:
    const CardEffect *find(std::uint16_t card_id) const;
    void define(std::uint16_t card_id, CardEffect effect);

    // Starter set keyed by the REAL Power of Chaos catalog ids (resolved
    // with tools/pocextract against the shared 1115-card master catalog):
    // - 1010 Pot of Greed (spell): Draw 2.
    // - 335  Dark Hole (spell): destroy all monsters on both fields.
    // - 336  Raigeki (spell): destroy the opponent's monsters (any pos).
    // - 1008 Monster Reborn (spell): special summon the first monster of
    //        your own graveyard (first-slot simplification, see OpKind).
    // - 1040 Fusion Sage (spell): search your deck for Polymerization
    //        (1003) and add it to your hand. SUBSTITUTION: "Reinforcement
    //        of the Army" is absent from the ENTIRE 1115-card master
    //        catalog (no "add a monster from Deck to hand" spell exists in
    //        it at all); Fusion Sage is the closest real deck-to-hand
    //        search and its param carries a real card id (1003), which is
    //        in the Yugi 155. Fusion Sage itself is in the master catalog
    //        but NOT in the Yugi 155.
    // - 1002 Trap Hole (trap): on summon, destroy the summoned monster.
    // - 1056 Mirror Force (trap): on attack declaration, destroy the
    //        attacker's attack-position monsters (controller = defender).
    static EffectTable builtin();

private:
    std::unordered_map<std::uint16_t, CardEffect> effects_;
};

}  // namespace poc::duel
