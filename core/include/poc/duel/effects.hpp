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
// T4b-4 timing note: Ring of Destruction (939) is a Normal Trap in the
// real game — activatable at any time in a chain. This engine has NO
// free trap window, so it is registered under OnAttackDeclared (the
// closest battle-flavored era timing: "the opponent attacks -> destroy
// your strongest monster, both players take damage equal to its ATK").
// Documented timing simplification, chosen over an OnSummon registration
// because the burn plays as a battle response.
enum class EffectTiming : std::uint8_t {
    Ignition,
    OnSummon,
    OnAttackDeclared,
    OnDestroyedSelf,  // T4b-2 addition (appended; existing values keep their
                     // positions)
    OnFlipSelf,       // T4b-3 addition (appended; existing values keep their
                     // positions)
    OnAttackedSelf,   // Wall of Illusion: the monster was attacked (resolved
                     // by the battle code once the damage step is over)
    // Monster effects that need no choice from the engine side: they use the
    // same "self" window as OnDestroyedSelf (the controller activates or
    // declines it).
    OnBattleDestroyedSelf,  // "when this card is sent to the Graveyard as a result of battle"
    OnSummonedSelf,         // "when this card is summoned (excluding Special Summon)"
    // Position changes (not a flip): resolved at once, or through the flip
    // window when the owner picks the target (Crass Clown, Dream Clown).
    OnToAttackSelf,         // changed from Defense to Attack Position
    OnToDefenseSelf,        // changed from Attack to Defense Position
    // A monster effect the controller activates from the field in its own
    // Main Phase (Catapult Turtle, Cannon Soldier, Amazon Archer, Hysteric
    // Fairy): Duel::activate_monster_effect.
    OnFieldIgnition,
    // "During each of your opponent's Standby Phases" (Aqua Spirit, Garuda the Wind
    // Spirit): a self window for the controller; see spirits.hpp.
    OnOpponentStandby,
    // A set normal trap activated from its own set state during its owner's
    // Main Phase, with no event window (Jar of Greed, handler 0x55a230: the
    // activation path is Duel::activate_continuous_trap; it resolves once and
    // goes to the Graveyard).
    OnMainPhaseTrap,
    // S23 (L188): the RESPONSE window counters - Magic Jammer (1029) and
    // Seven Tools of the Bandit (1030). Their rows live in this timing; they
    // are activated FROM HAND through Duel::activate_response while a
    // response window answers a pending spell/trap activation (RE:
    // odd/analysis/duel-effects-re.md, "Response window ... 2026-11-17").
    // Appended; existing values keep their positions.
    ResponseWindow,
    // A question asked in the middle of an attack (Kuriboh, Sanga, Dreamsprite,
    // Ancient Lamp), answered through Duel::choose_flip_target.
    BattlePrompt,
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
// T4b-4 additions (appended; existing values keep their positions) — the
// three new machinery ops. Like the T4b-3 flip ops these AUTO-RESOLVE by
// op NAME (the EffectTarget field is recorded but IGNORED; the table
// entries carry the semantically closest value) and they read REAL stats
// even of face-down cards (local single-player data, like the AI):
// - DestroyAllSpellTraps: BOTH sides fixed — every spell/trap card in
//   BOTH players' spell/trap zones moves to its OWNER's graveyard (owner
//   == controller in this engine). The activator's own row dies too (the
//   real Heavy Storm text). Spell/trap destruction NEVER opens a window:
//   self-triggers are a MONSTER-only timing. The activated spell itself
//   is already off the field during resolution (removed from the hand
//   before resolve_effect, pushed to the graveyard after), so it is
//   never destroyed by its own effect.
// - DestroyOwnStrongestAndBurnBoth: the effect CONTROLLER's own monster
//   with the HIGHEST real ATK (any position, ties break to the LOWEST
//   zone) moves to its controller's graveyard through the normal
//   destroy_monster funnel (an OnDestroyedSelf trigger queues normally),
//   then BOTH players lose LP equal to that monster's ATK READ AT
//   RESOLUTION (no ATK/DEF modifiers exist in this engine yet, so this
//   equals the printed stat today; the read happens off the destroyed
//   copy, which keeps the value). No-op when the controller controls no
//   monster: nothing is destroyed and NO burn happens (activating into
//   an empty own field wastes the card — the AI pre-checks this). If the
//   burn ends the duel the controller is checked first, so a simultaneous
//   0/0 ends with the OPPONENT winning (this engine has no draws).
//   Ring of Destruction: registered as an OnAttackDeclared trap (see the
//   timing note on EffectTiming), the closest battle-flavored era window.
// - DestroyRandomSetSpellTrap: the OPPONENT's spell/trap zones holding a
//   FACE-DOWN card: ONE is picked uniformly at random with the Duel's own
//   RNG and moves to its owner's graveyard (NOT the monster destruction
//   funnel — spell/trap cards never trigger). No-op when the opponent
//   controls no set spell/trap. SIMPLIFICATIONS vs the originals: the
//   real Mystical Space Typhoon destroys ANY spell or trap on the field
//   (every spell/trap card in this engine is face-down today — set is
//   the only way to place them — so the set-only scoping is not
//   observable yet; the face_down check is kept for future face-up
//   support); the real Trap Master destroys only TRAP cards (this op
//   does not check the card kind — a set spell can die to it); both
//   originals let the player choose the target, this engine picks at
//   random. Trap Master (OnFlipSelf) + Mystical Space Typhoon (Ignition).
// T4b-5 additions (appended; existing values keep their positions) — the
// pending-attack CANCEL mechanic plus two more auto-resolving ops. Like
// the T4b-3/T4b-4 ops these AUTO-RESOLVE by op NAME (the EffectTarget
// field is recorded but IGNORED) and the two battle ops read the live
// OnAttackDeclared WINDOW CONTEXT (window_.attack_player/attack_zone —
// the same source DestroySummonedMonster uses for its summon context):
// - CancelPendingAttack: marks the STILL-PENDING attack for cancellation.
//   Activate_set_trap sees the flag right after the activation resolves,
//   SKIPS resume_pending_attack entirely (the attack resolves to NOTHING:
//   no damage, no destruction, no target flip) and — PINNED RULE — still
//   marks an intact attacker as having attacked (the attack was declared,
//   the monster spent its attack; a bounced/destroyed attacker keeps the
//   flag moot because it is off the field). The flag is consumed (and
//   cleared) by that same activation's window close; a stray set outside
//   an attack-window activation is cleared defensively when the next
//   attack window opens, so it can never leak into a later attack. The
//   battle phase continues normally afterwards (other monsters may still
//   attack; Main2 and end of turn stay legal). Magic Cylinder.
// - BurnAttackerOwner: the PENDING ATTACKER's controller loses LP equal
//   to the attacking monster's real ATK READ AT RESOLUTION (no ATK/DEF
//   modifiers exist yet, so this equals the printed stat today). No-op
//   outside an attack window or with an empty attacker slot. If the burn
//   ends the duel the usual loss check applies. Magic Cylinder ("inflict
//   damage equal to the attacking monster's ATK to your opponent's Life
//   Points" — from the trap controller's seat, the opponent IS the
//   attacking player).
// - DestroyOpponentSpellTraps: the effect CONTROLLER's OPPONENT's
//   spell/trap row only — every card in it moves to its OWNER's
//   graveyard (owner == controller in this engine) and our own row is
//   never touched (the real Harpie's Feather Duster text). Heavy Storm's
//   both-sides op does NOT substitute. No window opens (spell/trap
//   destruction never triggers). No-op when the opponent's row is empty.
// - ReturnFirstTrapFromGyToHand: the effect CONTROLLER's OWN graveyard,
//   FRONT first (GY order = oldest at the front): exactly ONE TRAP-type
//   card back to hand, the remaining GY order untouched. This is the
//   kind-discriminated twin of ReturnFirstSpellFromGyToHand (Magician of
//   Faith): both share ONE file-local implementation in duel.cpp
//   parameterized by card kind — the existing spell entry and its tests
//   are byte-identical. No-op when the GY holds no trap. Mask of
//   Darkness (OnFlipSelf); SIMPLIFICATION: the original lets you choose
//   among the GY traps.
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
    // T4b-4 additions (appended; existing values keep their positions).
    DestroyAllSpellTraps,
    DestroyOwnStrongestAndBurnBoth,
    DestroyRandomSetSpellTrap,
    // T4b-5 additions (appended; existing values keep their positions).
    CancelPendingAttack,
    BurnAttackerOwner,
    DestroyOpponentSpellTraps,
    ReturnFirstTrapFromGyToHand,
    // T4 batch 5 additions (appended; existing values keep their positions).
    // DestroyOwnWeakestMonsters(param N): the effect controller's N weakest
    //   monsters by real ATK (any position, ties to the LOWEST zone) go to
    //   the graveyard through the normal destroy funnel; fewer than N means
    //   all of them. Two-Pronged Attack; SIMPLIFICATION: the original lets
    //   you choose which monsters to give up.
    DestroyOwnWeakestMonsters,
    // DestroyFirstOpponentSpell: the opponent's first (lowest zone) SPELL
    //   card in the spell/trap row, face-up or face-down, goes to its
    //   graveyard; traps are never touched. De-Spell; SIMPLIFICATION: the
    //   original targets any Spell on either field and, on a face-down
    //   non-spell, flips and re-sets it - the auto-target only picks real
    //   Spells, so that branch cannot happen.
    //   UPDATE (D6): with a player choice (1 + side * 5 + zone, side 0 = the
    //   controller's own row) ANY card of either row can be picked: a Spell
    //   is destroyed, anything else stays (set again, not activated). Without
    //   a choice the first Spell of the opponent's row is taken, else of the
    //   controller's own. Used by De-Spell and by Armed Ninja's flip.
    //   `param` 1 makes it the TRAP version (Reaper of the Cards): Traps are
    //   destroyed, anything else is only flipped and set again.
    DestroyFirstOpponentSpell,
    // ReturnAllSpellTrapsToHand: BOTH spell/trap rows return to their
    //   OWNERS' hands with the face-down/set flags cleared; nothing hits a
    //   graveyard (a return is not a destruction). Giant Trunade.
    ReturnAllSpellTrapsToHand,
    // ReturnGraveyardMonstersToHand(param N): up to N monsters of the
    //   controller's graveyard, in graveyard order, with SubType::Normal
    //   (no effect monsters) and real ATK <= 1500 go back to the hand.
    //   Backup Soldier; the ATK ceiling is fixed by the card text.
    ReturnGraveyardMonstersToHand,
    // T4 batch 6 addition (appended; existing values keep their positions).
    // TakeControlOfStrongestOpponentMonster: the opponent's strongest
    //   monster (real ATK, any position, ties to the LOWEST zone) moves to
    //   the controller's first free zone with CardInstance::original_owner
    //   set and its per-turn flags cleared (it may attack this turn). It
    //   goes home when the controller's turn ends. Change of Heart;
    //   SIMPLIFICATION: the original lets you choose the monster. Needs a
    //   free own zone (EffectRequirement::own_free_monster_zones).
    TakeControlOfStrongestOpponentMonster,
    //   param != 0 restricts the targets to FACE-UP monsters of that type code (Electromagnetic
    //   Bagworm: 7 = Machine, handler 0x5607a0 / filter 0x545c40).
    // DestroyLowestAtkOpponentFaceUp: the opponent's FACE-UP monster with the
    //   LOWEST ATK is destroyed (set monsters never qualify; ties go to the
    //   lowest zone; no-op without one). Fissure (card 1001); the original's
    //   handler 0x559cf0 resolves it with no player choice. Needs
    //   EffectRequirement::opp_face_up_monsters.
    DestroyLowestAtkOpponentFaceUp,
    // GainLife: the controller gains `param` life points (Red Medicine 500,
    //   Goblin's Secret Remedy 600, Dian Keto the Cure Master 1000; amounts
    //   from the cards' own text, the original handler 0x556a30 only drives
    //   the LP counter animation). The target picks the player: Self (default),
    //   Opponent or Both (Rain of Mercy).
    GainLife,
    // ShieldBattleDamageThisTurn: until the controller's next turn begins,
    //   battle damage that would be dealt to the controller is brought to 0
    //   (Waboku: "any damage caused by an opponent's monster is brought to 0
    //   during the turn this card is activated"). Destruction still applies.
    ShieldBattleDamageThisTurn,
    // BoostOwnMonsterAtk / BoostOwnMonsterDef (param = amount): a monster of
    //   the controller gets +param ATK / DEF until the end of the turn
    //   (Reinforcements / Castle Walls, shared handler 0x55a4e0 in the
    //   original). The activator picks it: choice = 1 + own zone; 0 = the
    //   strongest own monster.
    BoostOwnMonsterAtk,
    BoostOwnMonsterDef,
    // ReturnAttackerToHand: Wall of Illusion (timing OnAttackedSelf): the
    //   monster that attacked it goes back to its owner's hand AFTER the
    //   battle damage was calculated normally.
    ReturnAttackerToHand,
    // LockAttackerWhileFaceUp: Spellbinding Circle (348), an attack-window
    //   trap that STAYS face-up on the field: the monster that attacked can
    //   neither attack nor change position while the trap remains, and the
    //   trap goes to the graveyard when that monster leaves the field. The
    //   original's AI activates it on the attack event (0x57f090), so the
    //   selected monster is the attacker.
    LockAttackerWhileFaceUp,
    // DestroyFaceUpTrap: Remove Trap (1004): a face-up Trap card on either
    //   row goes to the graveyard. Chosen: 1 + side * 5 + zone (side 0 = the
    //   controller's own row); default the first rival one, else the own.
    DestroyFaceUpTrap,
    // RevealAllFaceDown: The Stern Mystic (1048): every face-down card is
    //   flipped face-up and set again. No state changes; the flip activation
    //   is still logged so the UI can show it.
    RevealAllFaceDown,
    // DealDamage (param = points): direct damage to the player named by the
    //   target (Opponent / Self / Both). Sparks 200, Hinotama 500, Final
    //   Flame 600, Raimei 300 (handler 0x556ad0, shared by the burn spells);
    //   Tremendous Fire hits both (1000 / 500).
    DealDamage,
    // SpecialSummonFromDeckByAttribute (param = attribute * 1000 + max ATK / 10):
    //   the highest-ATK monster of that attribute with an ATK of at most
    //   max ATK is taken from the controller's Deck and Special Summoned
    //   face-up in Attack Position (Giant Rat EARTH, UFO Turtle FIRE, Shining
    //   Angel LIGHT, Mother Grizzly WATER, Flying Kamakiri #1 WIND, Mystic
    //   Tomato DARK; 1500 ATK). The original lets the player SELECT it; the
    //   port picks the strongest. No shuffle (like SearchDeckByMaxAtk).
    SpecialSummonFromDeckByAttribute,
    // SpecialSummonSameNameFromDeck (param bit 0 = face-down Defense instead of face-up
    //   Attack, bit 1 = only ONE copy instead of every copy): every card of the SAME NAME as the card whose trigger is
    //   resolving is taken from the Deck while zones are free (Giant Germ,
    //   Nimble Momonga).
    SpecialSummonSameNameFromDeck,
    // SearchDeckByKind (param 1 = a Ritual Spell, 2 = a Ritual Monster): the
    //   first match goes from the Deck to the hand (Sonic Bird, Senju of the
    //   Thousand Hands).
    SearchDeckByKind,
    // OfferOwnMonsters (param = how many): the cost of a field ignition effect.
    //   The offered own monsters (any, the source included) go to the
    //   graveyard; `choice` = 1 + a mask of own zones, 0 = the weakest ones.
    //   Their ATK is remembered for DealDamageHalfOfferedAtk.
    OfferOwnMonsters,
    // DealDamageHalfOfferedAtk: Catapult Turtle, half the ATK of the monster
    //   that was offered, to the opponent.
    DealDamageHalfOfferedAtk,
    // LockOpponentMonster: 1 designated monster cannot attack while the source
    //   stays face-up on the field (Dark-Eyes Illusionist on its flip,
    //   Invitation to a Dark Sleep when summoned). The flip's `choice` picks
    //   the monster; otherwise the strongest opponent monster.
    LockOpponentMonster,
    // RescueBattleDead (param 0 = hand, 1 = top of the Deck, 2 = bottom of the
    //   Deck): the source is offered as a Tribute and the last of the
    //   controller's monsters destroyed in battle this turn that is still in
    //   the graveyard goes there (Forgiving Maiden, Lady Panther, Crimson Sentry).
    RescueBattleDead,
    // ChangeRivalPosition: the controller changes the battle position of 1 face-up
    //   monster of the opponent (the turn player); `choice` = 1 + its zone,
    //   otherwise the first face-up one.
    ChangeRivalPosition,
    // EquipRivalMonster: Relinquished / Thousand-Eyes Restrict. Once per turn, while no
    //   monster is equipped, the source takes 1 rival monster (`choice` = 1 + its zone)
    //   as an equip: the source's ATK/DEF become the equipped monster's (0 when it is
    //   face-down; stat routine 0x546470, bind kind 5), see Duel::held_monster.
    EquipRivalMonster,
    // BoostSelfOnFlip: Slate Warrior. The flipped monster gets +500 ATK and DEF while it
    //   stays face-up (stat routine 0x546470 case 0x4e6).
    BoostSelfOnFlip,
    // CoinEffect: a field ignition that tosses coins (once per turn, `choice` 0 = automatic call,
    //   1 = Heads, 2 = Tails; exe actions 0xe0/0xe1, the effect is logged as ActivationKind::Coin).
    //   param 1 = Time Wizard: a right call destroys the opponent's monsters, a wrong one your own and
    //   you lose half of their total ATK; 2 = Goddess of Whim: right doubles this card's ATK for the
    //   turn, wrong halves it; 3 = Barrel Dragon: 3 tosses (no call), 2 Heads destroy a rival monster.
    CoinEffect,
    // FlipAllFaceDownMonsters: every face-down monster is turned face-up. param 1 = Dark-Piercing Light
    //   (the opponent's only; their Flip effects activate, resolved for each monster's controller);
    //   param 2 = Ceasefire (both fields, Flip effects NOT activated, then 500 damage to the
    //   opponent per Effect Monster on the field).
    FlipAllFaceDownMonsters,
    // RevealRivalFaceDown: Seal of the Ancients (after the 1000 LP cost): the controller sees every
    //   face-down card of the opponent and nothing changes (logged as ActivationKind::Reveal).
    RevealRivalFaceDown,
    // DoubleOwnAtk: Karate Man. Once per turn the ATK doubles (0x546470 case 0x458) and the
    //   card is destroyed at the end of the turn (0x54bdb0).
    DoubleOwnAtk,
    // ReviveBothGraveyards: Spear Cretin, once it was flipped and is sent to the Graveyard,
    //   both players Special Summon 1 monster from their own Graveyard (the turn player
    //   first). The original lets each player pick the monster and the position (handler
    //   0x55d7a0, actions 0xe / 0xdf); the port takes the strongest, face-up in Attack.
    ReviveBothGraveyards,
    // DiscardEachOtherHand: Rigras Leever. The controller, then the opponent, each discards
    //   a card from the OTHER's hand, only when the chooser still holds cards (handler
    //   0x560880 checks the chooser's own hand size, then raises action 0x53e830). The
    //   original lets the chooser pick the card; the port discards at random.
    DiscardEachOtherHand,
    // PayLife (param = points): the effect CONTROLLER pays `param` life points as the
    //   cost of the activation, as the FIRST op (Premature Burial 1160 pays 800; its
    //   precondition FUN_005540d0 only offers the card while the controller is ABOVE
    //   800 LP, so the payment can never take the controller below 1).
    PayLife,
    // S24 (Scapegoat 1902): special-summon one Sheep Token (id 1922, 0/0,
    // Defense) into the controller's first empty monster zone, with the
    // effect-shine. Repeated N times in ops for N tokens; the
    // EffectRequirement (own_free_monster_zones >= N) guarantees the zones
    // exist, so each op always places its token. Appended to keep existing
    // enum values stable.
    SpecialSummonToken,
    // Graceful Dice 1203 / Skull Dice 1204: roll one six-sided die, multiply
    // by `param` (100) and add (Self) or subtract (Opponent) that much ATK and
    // DEF to every monster of the named side until end of turn. Appended to
    // keep existing enum values stable.
    RollDiceBoost,
    // D11: Magic-Arm Shield 990 (handler 0x559c20, filter 0x550970, shared
    // attack precondition 0x553710). Takes a FACE-UP monster of the opponent
    // OTHER THAN THE PENDING ATTACKER (the exe's filter rejects the reference
    // word[card+6] = the attacker) into the controller's FIRST EMPTY monster
    // zone (0x543360), as a temporary control change (0x54d570). It never
    // calls 0x54c860: NO bind-kind-5 / equip / stat copy. The taken card keeps
    // original_owner and is returned by return_borrowed_monsters at the end
    // of the controller's turn. SIMPLIFICATION: the original lets the player
    // choose the monster; the port auto-picks the highest-ATK eligible one,
    // ties to the LOWEST zone, and does nothing when no target or free zone
    // exists. Change of Heart keeps TakeControlOfStrongestOpponentMonster
    // (which CAN take the attacker) unchanged. Appended to keep enum values.
    TakeControlOtherOpponentMonster,
    // D11 (L81) — Beast of Gilfer 1242, an explicitly DOCUMENTED APPROXIMATION.
    // The original's row 0x5ac6a0 -> handler state machine 0x560150 moves the
    // CARD ITSELF from its controller's Graveyard into a free Spell/Trap zone
    // as an equip on a face-up monster of EITHER side (filter 0x54fc80,
    // actions 0x08/0xd3/0x77/0x84, bind via 0x54e730). Stat copy, damage
    // reflection and destruction redirection are UNDECODED; the chooser
    // internals (0x57a060/0x579890) are only partial. Card text is NOT used
    // as evidence. The ports have no Graveyard-activation primitive, so this
    // op activates from the HAND through activate_hand_spell. It stores the
    // card in Duel::held_ (Relinquished-style storage) on the strongest face-up
    // monster of either field (auto-pick, low zone wins ties; the original
    // lets the player choose) with relinquished_style = false, so it does NO
    // stat copy, NO damage reflection and NO destruction redirection. A free
    // own S/T zone is a precondition only — the port does not occupy it.
    // Appended to keep every existing enum value stable.
    EquipSelfAsHeldMonster,
    // Card 1074 "Sastre del inconstante" (Kaiba tutorial 4). EXE row 0x5abed8
    // -> handler FUN_0055c080 at 0x55c080-0x55c17e, filter FUN_00550b10: the
    // activator's own equip must have a face-up CURRENT host and a DIFFERENT
    // valid host on either field; actions 0x8a/0x84 rebind that ONE equip and
    // stats recompute through the normal equip pipeline. The exact EXE response
    // window (flags +4 & 4 == 0, +0xa & 7 == 2) is UNDECODED: the port models
    // it as a hand Ignition with the shared 1 + side * 5 + zone chooser, and
    // auto-picks the FIRST own equip with a valid different host (the EXE
    // enumerates equips through its own chooser). EffectTarget::Both only
    // names the side pool; the op reads the picked host from effect_choice_.
    // Appended to keep every existing enum value stable.
    MoveEquipToMonster,
    // Card 1059 "Comparta el dolor" (Share the Pain, Kaiba tutorial 6). EXE row
    // 0x5abd70 -> handler 0x55bac0, precondition 0x5538e0 requires BOTH sides
    // to control a tributable monster; aux1 0x551670 picks the controller's own
    // tribute (0x54ea40 marks it) and the handler asks for the opponent's via
    // 0x53e950(1-side) -> 0x53e760(side,7,0,0) -> UI message 0xf0a1. So ONE
    // monster per side is tributed. DOCUMENTED APPROXIMATION: the ports' human
    // is always the activator and picks one own monster through the existing
    // OfferOwnMonsters primitive (`choice` = 1 + own-zone mask); the opponent's
    // monster is auto-picked (strongest, first zone on ties) because the EXE's
    // kind-0xf0 / state-0xa15fe4 opponent chooser is secondary and unported.
    // Appended to keep every existing enum value stable.
    OfferBothSidesOneMonster,
    // Card 170 "Ojo grande" (Big Eye, Kaiba tutorial 2; parity log L52). EXE
    // handler 0x555d30 is a FLIP state machine that shows the controller's top
    // <=5 deck cards (FUN_0056ba50 case 0xaa reads the 0xa120f8 deck array)
    // and, via FUN_00542a20's events 0x8065/0x806a, places the chosen one ON
    // TOP. `choice` = 1 + index among those top five (core deck front = top);
    // 0 is a no-op because the first card is already on top. Out-of-range
    // choices are a no-op; nothing else changes. The flip trigger itself was
    // not independently located and the replay text-id mapping is unverified
    // (the one documented uncertainty) - the deck-top reorder is proven. The
    // human is always the activator (documented simplification). Appended to
    // keep every existing enum value stable.
    PutDeckCardOnTop,
    // D11 (L90) — Needle Worm 561. EXE handler 0x5578c0: bail when the trigger
    // flags byte[arg+4] & 4 is set; `side = byte[arg+2] & 1`; then
    // 0x54f4c0(1 - side, 5, 1), which sends the OPPONENT's top five deck cards
    // to its graveyard (0x54f4c0 walks the deck arrays at 0xa120f8 with stride
    // 0x355*4 and the per-side count at 0xa11947 + side*0xd54, enqueuing event
    // 0x62). `param` = how many cards, `target` = whose deck. No draw, no
    // Exodia check and no deck-out loss: milling a short deck moves what is
    // there, and the usual draw-out loss still comes from the next failed
    // draw. The EXE's special-case card ids inside 0x54f4c0 (0x412, 0xc6, …)
    // are NOT modelled — documented approximation. Appended to keep every
    // existing enum value stable.
    MillTopDeckCards,
    // D11 (L90) — 4-Starred Ladybug of Doom 1338. EXE handler 0x561500: bail
    // when the trigger flags byte[arg+4] & 4 is set; loop the OPPONENT's side
    // (1 - (word[arg+2] & 1)) over the five zones (stride 0x94): require an
    // occupied cell (word[+0xa1195c] & 0xfff != 0), face-up
    // (byte[+0xa11962] & 2), a type code ((raw >> 20) & 0x1f) outside
    // 0x15..0x18 (spell/trap and the two extra non-monster codes) and LEVEL 4
    // exactly ((raw >> 25) & 0xf == 4). Each match goes through
    // 0x555570(side, zone) -> 0x54e250 destroy (special-casing 0x4d9/0x2f/
    // 0x23d/0x4e9) plus 0x56e3b0, which only plays the animation. The port
    // reuses destroy_monster so OnDestroyedSelf triggers queue normally.
    // Appended to keep every existing enum value stable.
    DestroyOpponentLevel4FaceUp,
    // D11 (L91) — the shared board-wipe family. EXE handler 0x557f60 sweeps
    // side 0 then 1, zones 0..4, and destroys every cell its filter 0x550660
    // accepts through 0x555570 plus the 0x56e3b0 animation. The filter:
    //   - occupied (word[+0xa1195c] & 0xfff != 0) and FACE-UP
    //     (byte[+0xa11962] & 2);
    //   - 0x54f910(side, zone) targetable: a face-up DRAGON (race 1) is not a
    //     legal target while ANY face-up Lord of D. (740) is on the field
    //     (0x543010(0, 0x2e4) or 0x543010(1, 0x2e4) > 0);
    //   - 0x54f9f0(side, zone) not spell-immune: The Legendary Fisherman 1326
    //     and Deepsea Warrior 1329 are unaffected by SPELL cards while Umi
    //     (333) is the active field card (0x543fc0() == 0x14d);
    //   - race (0x545c40) == the constant the card's jump table encodes.
    // `param` = race code (1 Dragon … 19 Thunder). Both sides are swept, and
    // the race constants are: 652 Warrior Elimination 15, 659 Stain Storm 7
    // (Machine), 661 Eradicating Aerosol 10 (Insect), 662 Breath of Light 6
    // (Rock), 663 Eternal Draught 8 (Fish), 1036 Last Day of Witch 18
    // (Spellcaster), 1037 Exile of the Wicked 3 (Fiend). No precondition in
    // the row: the card is playable with nothing to destroy.
    // Appended to keep every existing enum value stable.
    DestroyAllFaceUpOfRace,
    // D11 (L91) — Eternal Rest 655, the one member of the 0x557f60 family that
    // does NOT compare races: filter branch 0x550760 accepts a monster when
    // 0x545510(side, zone, 0, 0) > 0, i.e. it has at least one Equip Card
    // attached. Same both-sides sweep and the same face-up/targetable tests.
    DestroyAllEquippedMonsters,
    // Time Seal 1090: the named side (Opponent = the rival) skips the Draw Phase of its next turn.
    SkipNextDraw,
    // Cyber Jar 1106 (FLIP): destroy every monster, then both sides lift 5 cards off the Deck;
    // monsters of Level 4 or less are Special Summoned face-up in Attack Position, the rest go to the hand.
    CyberJarBlast,
    // Copycat 1246: the summoned monster adopts the printed ATK/DEF of the rival's strongest monster.
    CopyStrongestOpponentStats,
    // Princess of Tsurugi 265 (FLIP): `param` points of direct damage per Spell/Trap card the rival has.
    DamagePerRivalSpellTrap,
    // Mesmeric Control 970: the rival cannot change the position of its monsters during its next turn.
    LockRivalPositions,
    // Shield & Sword 967: every face-up monster's ATK and DEF swap until the temp bonuses clear.
    SwapAtkDefAll,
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

// T4 batch 5: what must hold for a HAND SPELL to be activatable. Every
// field is a minimum (0 = no condition), so the default {} keeps the
// historical "always resolves" behavior of every older entry.
struct EffectRequirement {
    int own_monsters{0};      // monsters on the controller's field
    int opp_monsters{0};      // monsters on the opponent's field
    int opp_spells{0};        // Spell cards (face-up or set) in the opponent's row
    int own_gy_monsters{0};   // monsters in the controller's graveyard
    int own_free_monster_zones{0};  // empty monster zones on the controller's side
    // Read from the original's per-card precondition handlers (`Yugi_Pc.exe`,
    // handler table at 0x5aaa38, `+c` slot; see odd/analysis/duel-effect-facets.md).
    int any_monsters{0};       // monsters on EITHER field (Dark Hole, 0x552390)
    int any_gy_monsters{0};    // monsters in EITHER graveyard (Monster Reborn's target pool)
    std::uint16_t forbid_field_card{0};  // no face-up/set copy of this id on either field (0 = none)
    int opp_face_up_monsters{0};  // face-up monsters on the OPPONENT's field (Fissure, 0x5509f0)
    int any_spells{0};            // Spell cards on EITHER side's row (De-Spell, filter 0x550490)
    int face_up_traps{0};         // face-up Trap cards on EITHER row (Remove Trap, filter 0x550a40)
    int battle_dead_own{0};       // own monsters destroyed in battle this turn and still in the graveyard
    // FUN_00554160 (Seal of the Ancients): the controller's Life Points must reach this figure, and
    // the opponent must control at least this many face-down cards across its 11 zones (5 monsters,
    // 5 Spell/Trap, 1 Field) - non-zero zone id AND (flags & 2) == 0, i.e. not face-up.
    int own_lp_min{0};
    int opp_face_down_cards{0};
    // D11 (L81), appended so every positional aggregate above stays valid.
    // 1242's filter 0x54fc80 needs a face-up monster on EITHER field; the
    // handler also needs a free own Spell/Trap zone (the port checks it but
    // does not place the card there — see OpKind::EquipSelfAsHeldMonster).
    int any_face_up_monsters{0};
    int own_free_spell_trap_zones{0};
    // Card 1074 (FUN_0055c080): at least one own equip bound to a face-up
    // host that has a DIFFERENT valid host on either field. Enumerated by
    // Duel::equip_targets(player, 1074), so it shares ordering and legality
    // with the UI's hand-targets chooser. Appended to keep every field above.
    int own_equip_with_alt_host{0};
};

struct CardEffect {
    EffectTiming timing{EffectTiming::Ignition};
    std::vector<Operation> ops;
    // Checked by Duel::activate_hand_spell BEFORE the card leaves the hand;
    // an unmet requirement is refused with ActionError::NoEffect.
    EffectRequirement requirement{};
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
    // T4b-4 era spells/traps batch 2 — six entries, all resolved with
    // tools/pocextract against the same 1115-card master catalog. ONE
    // planned target card was ABSENT and could not be substituted (see
    // the note at the end); no name->id substitution was needed for the
    // other six:
    // - 1061 Heavy Storm (spell, kaiba pool): Ignition ->
    //        DestroyAllSpellTraps (BOTH rows, faithful to the original -
    //        your own set cards die too).
    // - 939  Ring of Destruction (trap, kaiba pool): OnAttackDeclared ->
    //        DestroyOwnStrongestAndBurnBoth. TIMING SIMPLIFICATION: the
    //        real card is a Normal Trap activatable in any chain; this
    //        engine has no free trap window, so it fires when the
    //        OPPONENT attacks (see the timing note on EffectTiming).
    // - 223  Trap Master (flip monster, yugi pool; 500/1100 real stats):
    //        OnFlipSelf -> DestroyRandomSetSpellTrap (the real text
    //        destroys ONE trap card on the field; see the op's
    //        simplifications).
    // - 1079 Mystical Space Typhoon (spell, in all three pools):
    //        Ignition -> DestroyRandomSetSpellTrap (set-only scoping,
    //        documented on the op; the real card hits any spell/trap).
    // - 968  Graceful Charity (spell, yugi pool): Ignition -> Draw 3,
    //        then discard 2 at RANDOM (the original lets the player
    //        choose the discards; deck-out follows the usual draw
    //        timing).
    // - 1077 The Forceful Sentry (spell, kaiba pool): Ignition -> the
    //        opponent discards 1 random card. Confiscation's GENTLER
    //        TWIN (same engine op DiscardRandom(Opponent, 1); the real
    //        card returns a chosen hand card to the Deck — the
    //        random-discard and no-inspection simplifications of
    //        Confiscation apply here too, so both twins play
    //        identically in this engine).
    // - ABSENT (documented, NOT substituted): "Book of Moon" does NOT
    //        exist in the 1115-card master catalog — verified with
    //        tools/pocextract (name scan 'book'/'moon' plus a
    //        description scan for turn-face-down effects: The Shallow
    //        Grave 1159 summons from the GY in face-down Defense, a
    //        different mechanic; Curse of Fiend 1064 swaps battle
    //        positions; Shadow of Eyes 1325 / Acid Trap Hole 684 /
    //        Bombardment Beetle flip monsters face-UP, the opposite
    //        direction). No card in the catalog turns an EXISTING
    //        monster face-down, so the planned
    //        SetStrongestOpponentFaceDown op would ship with no real
    //        card to carry it: DROPPED rather than dead code.
    // T4b-5 batch 3 — three entries, resolved with tools/pocextract
    // against the same 1115-card master catalog. THREE planned targets
    // did NOT make it (two ABSENT/MISALIGNED premises, one card-class
    // mismatch — all documented loudly at the end; no name->id
    // substitution was needed for the three shipping cards):
    // - 1214 Magic Cylinder (normal trap, in all three pools):
    //        OnAttackDeclared -> CancelPendingAttack +
    //        BurnAttackerOwner (cancel first, then the burn; order is
    //        not load-bearing — the flag is consumed on window close).
    //        The attack is negated (resolves to NOTHING) and the
    //        attacking player burns its own monster's ATK. Era-faithful
    //        to the real card ("Negate the attack ... inflict damage
    //        equal to the attacking monster's ATK").
    // - 101  Mask of Darkness (flip effect monster, in all three pools):
    //        OnFlipSelf -> ReturnFirstTrapFromGyToHand (the kind-
    //        generalized Magician of Faith machinery, shared
    //        implementation).
    // - 671  Harpie's Feather Duster (normal spell, in all three pools):
    //        Ignition -> DestroyOpponentSpellTraps (OPPONENT's row only;
    //        the real card text, and the reason Heavy Storm's both-sides
    //        op could not substitute).
    // - DROPPED, "The Warrior Returning Alive": ABSENT from the 1115-card
    //        master (name scans 'returning' / 'alive' / 'return' over
    //        every catalog name find no such card; the two 'return'
    //        hits are Return of the Doomed 1421 and Card of Safe Return
    //        1429, different effects). The planned
    //        ReturnFirstWarriorFromGyToHand op would ship with no real
    //        carrier: NOT implemented (never dead code).
    // - DROPPED, Wall of Illusion 1049: PRESENT but it is a LEVEL-4
    //        FIEND MONSTER (ATK 1000), NOT a trap. Its real effect
    //        ("The monster attacking this creature is returned to its
    //        owner's hand. Any damage resulting from the attack is
    //        calculated normally.") is a monster "when attacked" trigger
    //        that resolves AFTER damage — it fits NEITHER the
    //        OnAttackDeclared SET-TRAP window (a monster cannot be set
    //        in the spell/trap row, so an entry here would be dead
    //        code) NOR the cancel mechanic (it does not negate the
    //        attack). Implementing it needs a NEW monster timing with
    //        post-damage resolution (follow-up scope), so the planned
    //        ReturnAttackerToHand op is NOT part of this batch.
    // - DROPPED, Fissure 1001: PRESENT, but the real card destroys the
    //        opponent's face-up LOWEST-ATK monster ("Destroys 1
    //        opponent's face-up monster with the lowest ATK"), while the
    //        existing DestroyStrongestOpponentMonster (Man-Eater Bug)
    //        destroys the HIGHEST real ATK REGARDLESS OF POSITION —
    //        MISALIGNED, so the planned reuse would ship a rules-wrong
    //        Fissure. No sanctioned op covers "lowest + face-up only"
    //        (follow-up: a dedicated DestroyLowestAtkOpponentFaceUp op),
    //        so Fissure is NOT part of this batch.
    // Common era-2003 limits kept: no chain/negation (counter traps and
    // spell speed 2 responses are out of scope), immediate resolution.
    static EffectTable builtin();

private:
    std::unordered_map<std::uint16_t, CardEffect> effects_;
};

}  // namespace poc::duel
