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
// - OnDestroyedSelf (T4b-2): a MONSTER effect that offers itself after the
//   monster was destroyed (battle or card effect) and moved to its
//   CONTROLLER's graveyard (e.g. Sangan, Witch of the Black Forest). The
//   activating card is already in the GY, so it is NOT answered through
//   activate_set_trap but through Duel::activate_self_trigger; the window
//   blocks every action exactly like the others (WindowOpen).
// - OnFlipSelf (T4b-3): a FLIP MONSTER effect that resolves when the
//   monster is flip-summoned (Duel::change_position on a face-down) or
//   FLIPPED BY AN ATTACK (the era-2003 flip-on-attack in
//   Duel::resolve_attack_damage). It NEVER fires when the monster is set
//   face-down. Like every effect here it resolves IMMEDIATELY with no
//   response window (documented simplification: no chain in era PoC
//   either); a destruction it causes queues self-triggers through the
//   normal funnel, drained after the triggering action returns.
enum class EffectTiming : std::uint8_t {
    Ignition,
    OnSummon,
    OnAttackDeclared,
    OnDestroyedSelf,  // T4b-2 addition (appended; existing values keep their
                     // positions)
    OnFlipSelf,       // T4b-3 addition (appended; existing values keep their
                     // positions)
};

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
// T4b-2 additions (appended; existing values keep their positions):
// - DiscardRandom: Self or Opponent — that side's controller discards
//   `param` cards from hand, chosen uniformly at random with the Duel's
//   own RNG, each card going straight to its owner's graveyard; stops
//   early if the hand empties first. SIMPLIFICATION: the original lets a
//   player choose the discard (Confiscation even reveals the hand first —
//   no hand inspection exists here); the engine always discards at random.
// - DiscardHandDraw: Both (also accepts Self/Opponent) — each targeted side
//   discards its ENTIRE hand to the graveyard and then draws back exactly
//   the count it had, so the hand size round-trips; deck-out applies per
//   redraw attempt with the usual draw-phase timing. With Both the effect
//   CONTROLLER resolves first, then the opponent (and the opponent side is
//   skipped if the redraw already ended the duel). Card Destruction.
// - AttackLock: Self or Opponent — the named side may not attack for
//   `param` of THAT player's own turns (0 clears the lock). See the
//   attack-lock rule documented on Duel::begin_turn for the exact
//   decrement timing; Swords of Revealing Light uses Opponent / 3.
// - RemoveFaceDownOpponent: Opponent — the opponent's FACE-DOWN monsters
//   are removed from the duel entirely (zone cleared, NOT sent to any
//   graveyard, so no destruction trigger fires). Face-up monsters are
//   untouched. Nobleman of Crossout.
// - SearchDeckByMaxAtk: Self — `param` is the ATK threshold in units of 10
//   (150 = 1500): add the monster with the HIGHEST atk that is at or under
//   the threshold from the controller's OWN deck to hand. Ties are broken
//   by deck order (first found wins); no-op when nothing qualifies.
//   SIMPLIFICATION: no shuffle after the search, like SearchDeckById. This
//   is the effect offered through the OnDestroyedSelf timing (Sangan,
//   Witch of the Black Forest).
// T4b-3 additions (appended; existing values keep their positions) — the
// three FLIP effects. All three AUTO-TARGET (era originals let the player
// choose; this engine has no picker, the same documented simplification as
// Monster Reborn), all three IGNORE the EffectTarget field (the side is
// fixed by the op name), and all read REAL stats even of face-down cards
// (local single-player data, like the AI):
// - DestroyStrongestOpponentMonster: Opponent side fixed — destroy the
//   opponent's monster with the HIGHEST real ATK, REGARDLESS OF POSITION
//   (the real Man-Eater Bug text says "regardless of position", so set
//   monsters qualify); ties break to the LOWEST zone index; no-op when the
//   opponent controls no monster. Destruction goes through destroy_monster,
//   so OnDestroyedSelf triggers queue normally. SIMPLIFICATION: the
//   original lets you pick ANY monster on the field (including your own);
//   the engine always takes the opponent's strongest.
// - ReturnStrongestOpponentToHand: Opponent side fixed — return the
//   opponent's monster with the HIGHEST real ATK (any position, ties to
//   the lowest zone; the real Hane-Hane text also says "regardless of
//   position") from the field to its OWNER's hand — this engine keeps
//   owner == controller, so it lands in the opponent's hand. NOT a
//   destruction: no graveyard move, no trigger, zone just clears. No-op
//   when the opponent controls no monster. SIMPLIFICATION: the original
//   lets you choose any monster on the field.
// - ReturnFirstSpellFromGyToHand: Self side fixed — take the FIRST
//   spell-type card (GY order, front = oldest) from the controller's OWN
//   graveyard back to hand (the real Magician of Faith effect). Exactly
//   one card; the remaining GY order is untouched (no shuffle — GYs are
//   never shuffled anyway); no-op when the GY holds no spell.
//   SIMPLIFICATION: the original lets you choose among the GY spells.
enum class OpKind : std::uint8_t {
    Draw,
    DestroyAllMonsters,
    DestroyOpponentMonsters,
    DestroySummonedMonster,
    SpecialSummonFromGraveyard,
    SearchDeckById,
    // T4b-2 additions (appended; existing values keep their positions).
    DiscardRandom,
    DiscardHandDraw,
    AttackLock,
    RemoveFaceDownOpponent,
    SearchDeckByMaxAtk,
    // T4b-3 additions (appended; existing values keep their positions).
    DestroyStrongestOpponentMonster,
    ReturnStrongestOpponentToHand,
    ReturnFirstSpellFromGyToHand,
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
    // T4b-2 era staples — ALL seven target cards exist in the 1115-card
    // master catalog, so NO name->id substitution was needed (any pool
    // card is legal for the engine table; pools listed for reference):
    // - 47   Sangan (effect monster): OnDestroyedSelf -> search your deck
    //        for the strongest monster with ATK <= 1500 (kaiba/joey pool).
    //        SIMPLIFICATION vs the original: Sangan SPECIAL SUMMONS that
    //        monster; this engine adds it to the hand instead (there is no
    //        deck special-summon op yet), matching Witch of the Black Forest.
    // - 573  Witch of the Black Forest (effect monster): same
    //        OnDestroyedSelf search <= 1500 (kaiba/joey pool).
    // - 347  Swords of Revealing Light (spell): Ignition -> AttackLock on
    //        the OPPONENT for 3 of their turns (yugi pool). SIMPLIFICATION:
    //        the original also flips all opponent face-down monsters and
    //        reveals them for 3 turns; only the attack lock is implemented
    //        (and there is no face-down reveal state yet).
    // - 1157 Nobleman of Crossout (spell): Ignition -> remove the
    //        opponent's face-down monsters from the duel (kaiba/joey pool).
    //        SIMPLIFICATION: the original banishes only ONE face-down
    //        monster AND, when the removed card is a Normal Monster, also
    //        removes copies from the opponent's deck; here every face-down
    //        monster is removed and decks are never searched.
    // - 1071 Delinquent Duo (spell): Ignition -> opponent discards 1
    //        random card, then you discard 1 (kaiba/joey pool); random
    //        discards + no "you choose" detail, see DiscardRandom.
    // - 1221 Card Destruction (spell): Ignition -> BOTH players discard
    //        their entire hand and draw the same count (yugi pool).
    // - 1070 Confiscation (spell): Ignition -> opponent discards 1 random
    //        card (kaiba pool). SIMPLIFICATION: the original reveals the
    //        opponent's hand and lets the caster CHOOSE the discard; the
    //        engine discards at random with no hand inspection (the same
    //        random-discard simplification applies to Delinquent Duo).
    // T4b-3 flip monsters — ALL three verified present in the same
    // 1115-card master catalog (resolved with tools/pocextract; NO
    // substitution was needed, pools listed for reference):
    // - 500  Man-Eater Bug (effect monster, in the pool of ALL three
    //        games): OnFlipSelf
    //        -> destroy the opponent's strongest monster REGARDLESS OF
    //        POSITION (the real card text says so; ties break to the
    //        lowest zone; no-op with an empty opposing field).
    // - 540  Hane-Hane (effect monster, also in all three pools):
    //        OnFlipSelf ->
    //        return the opponent's strongest monster (also any position,
    //        per its own card text) to its owner's hand. NOT a
    //        destruction (no trigger fires).
    // - 427  Magician of Faith (effect monster, kaiba/joey pool — absent
    //        from Yugi's 155):
    //        OnFlipSelf -> return the FIRST spell-type card from your own
    //        graveyard to hand (exactly one card; GY order untouched).
    // Flip effects resolve INLINE (no response window, documented
    // simplification) both on flip summon and when the monster is flipped
    // by an attack; setting a monster never resolves one.
    // Common era-2003 limits kept: no chain/negation (counter traps and
    // spell speed 2 responses are out of scope), immediate resolution.
    static EffectTable builtin();

private:
    std::unordered_map<std::uint16_t, CardEffect> effects_;
};

}  // namespace poc::duel
