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
    // Preconditions below come from the original's handler table (+c slot):
    // Dark Hole needs a monster on either field (0x552390), Raigeki an
    // opponent monster (0x5523d0), Monster Reborn a free zone, a monster in
    // either graveyard and no copy of card 1026 (0x402) on either field
    // (0x552f00).
    table.define(335, {EffectTiming::Ignition,       // Dark Hole
                       {{OpKind::DestroyAllMonsters, 0, EffectTarget::Both}},
                       EffectRequirement{0, 0, 0, 0, 0, 1, 0, 0}});
    table.define(336, {EffectTiming::Ignition,       // Raigeki
                       {{OpKind::DestroyOpponentMonsters, 0, EffectTarget::Opponent}},
                       EffectRequirement{0, 1, 0, 0, 0}});
    // Fissure: handler 0x559cf0, filter 0x5509f0 (a face-up rival monster
    // must exist); it takes the lowest-ATK one with no player choice.
    table.define(1001, {EffectTiming::Ignition,      // Fissure
                        {{OpKind::DestroyLowestAtkOpponentFaceUp, 0,
                          EffectTarget::Opponent}},
                        EffectRequirement{0, 0, 0, 0, 0, 0, 0, 0, 1}});
    // Healing spells (handler 0x556a30 is shared by Red Medicine and Dian Keto;
    // the amounts are the cards' own text: 500 / 600 / 1000).
    table.define(338, {EffectTiming::Ignition,       // Red Medicine
                       {{OpKind::GainLife, 500, EffectTarget::Self}}});
    table.define(339, {EffectTiming::Ignition,       // Goblin's Secret Remedy
                       {{OpKind::GainLife, 600, EffectTarget::Self}}});
    table.define(341, {EffectTiming::Ignition,       // Dian Keto the Cure Master
                       {{OpKind::GainLife, 1000, EffectTarget::Self}}});
    // Monsters that bring another one when they die in battle (handler
    // 0x55cfe0, 1500 ATK or less, one attribute each; Earth 5, Fire 4, Light 1,
    // Water 3, Wind 6, Dark 2).
    table.define(1108, {EffectTiming::OnBattleDestroyedSelf,   // Giant Rat
                        {{OpKind::SpecialSummonFromDeckByAttribute, 5 * 1000 + 150, EffectTarget::Self}}});
    table.define(1110, {EffectTiming::OnBattleDestroyedSelf,   // UFO Turtle
                        {{OpKind::SpecialSummonFromDeckByAttribute, 4 * 1000 + 150, EffectTarget::Self}}});
    table.define(1117, {EffectTiming::OnBattleDestroyedSelf,   // Shining Angel
                        {{OpKind::SpecialSummonFromDeckByAttribute, 1 * 1000 + 150, EffectTarget::Self}}});
    table.define(1119, {EffectTiming::OnBattleDestroyedSelf,   // Mother Grizzly
                        {{OpKind::SpecialSummonFromDeckByAttribute, 3 * 1000 + 150, EffectTarget::Self}}});
    table.define(1120, {EffectTiming::OnBattleDestroyedSelf,   // Flying Kamakiri #1
                        {{OpKind::SpecialSummonFromDeckByAttribute, 6 * 1000 + 150, EffectTarget::Self}}});
    table.define(1123, {EffectTiming::OnBattleDestroyedSelf,   // Mystic Tomato
                        {{OpKind::SpecialSummonFromDeckByAttribute, 2 * 1000 + 150, EffectTarget::Self}}});
    // Handler 0x55d3e0: a payoff, then every copy of the same name from the Deck.
    table.define(1114, {EffectTiming::OnBattleDestroyedSelf,   // Giant Germ
                        {{OpKind::DealDamage, 500, EffectTarget::Opponent},
                         {OpKind::SpecialSummonSameNameFromDeck, 0, EffectTarget::Self}}});
    table.define(1115, {EffectTiming::OnBattleDestroyedSelf,   // Nimble Momonga
                        {{OpKind::GainLife, 1000, EffectTarget::Self},
                         {OpKind::SpecialSummonSameNameFromDeck, 1, EffectTarget::Self}}});
    // Position-change clowns (the owner picks the target when the option is on).
    table.define(94, {EffectTiming::OnToAttackSelf,            // Crass Clown
                      {{OpKind::ReturnStrongestOpponentToHand, 0, EffectTarget::Opponent}}});
    table.define(119, {EffectTiming::OnToDefenseSelf,          // Dream Clown
                       {{OpKind::DestroyStrongestOpponentMonster, 0, EffectTarget::Opponent}}});
    // Reaper of the Cards: Armed Ninja's twin for Trap cards.
    table.define(83, {EffectTiming::OnFlipSelf,                // Reaper of the Cards
                      {{OpKind::DestroyFirstOpponentSpell, 1, EffectTarget::Opponent}}});
    // Summon triggers that search the Deck for a ritual card.
    table.define(1109, {EffectTiming::OnSummonedSelf,          // Senju of the Thousand Hands
                        {{OpKind::SearchDeckByKind, 2, EffectTarget::Self}}});
    table.define(1122, {EffectTiming::OnSummonedSelf,          // Sonic Bird
                        {{OpKind::SearchDeckByKind, 1, EffectTarget::Self}}});
    // Monsters whose effect is activated from the field by offering own
    // monsters (the source may offer itself; texts are the cards' own).
    table.define(88, {EffectTiming::OnFieldIgnition,           // Catapult Turtle
                      {{OpKind::OfferOwnMonsters, 1, EffectTarget::Self},
                       {OpKind::DealDamageHalfOfferedAtk, 0, EffectTarget::Opponent}},
                      EffectRequirement{1}});
    table.define(511, {EffectTiming::OnFieldIgnition,          // Cannon Soldier
                       {{OpKind::OfferOwnMonsters, 1, EffectTarget::Self},
                        {OpKind::DealDamage, 500, EffectTarget::Opponent}},
                       EffectRequirement{1}});
    table.define(1432, {EffectTiming::OnFieldIgnition,         // Amazon Archer
                        {{OpKind::OfferOwnMonsters, 2, EffectTarget::Self},
                         {OpKind::DealDamage, 1200, EffectTarget::Opponent}},
                        EffectRequirement{2}});
    table.define(1442, {EffectTiming::OnFieldIgnition,         // Hysteric Fairy
                        {{OpKind::OfferOwnMonsters, 2, EffectTarget::Self},
                         {OpKind::GainLife, 1000, EffectTarget::Self}},
                        EffectRequirement{2}});
    // Card 1059 "Comparta el dolor" (Share the Pain, Kaiba tutorial 6):
    // handler 0x55bac0, precondition 0x5538e0 (BOTH sides must control a
    // tributable monster). A normal Spell activated from the HAND; the human
    // is always the activator and picks one own zone with the existing
    // OfferOwnMonsters-style mask, the opponent's tribute is auto-picked.
    // EffectRequirement{1, 1} = own_monsters >= 1 AND opp_monsters >= 1; every
    // later field keeps its default (no new requirement field was needed).
    table.define(1059, {EffectTiming::Ignition,
                        {{OpKind::OfferBothSidesOneMonster, 1, EffectTarget::Both}},
                        EffectRequirement{1, 1}});
    // Monsters that stop one designated monster from attacking while they stay
    // face-up (the flip one chooses; the summon one picks the strongest).
    table.define(729, {EffectTiming::OnFlipSelf,               // Dark-Eyes Illusionist
                       {{OpKind::LockOpponentMonster, 0, EffectTarget::Opponent}}});
    table.define(1332, {EffectTiming::OnSummonedSelf,          // Invitation to a Dark Sleep
                        {{OpKind::LockOpponentMonster, 0, EffectTarget::Opponent}}});
    // Flip monsters of the small families (handlers 0x55d3b0 and 0x55d3e0).
    table.define(1254, {EffectTiming::OnFlipSelf,              // Slate Warrior
                        {{OpKind::BoostSelfOnFlip, 0, EffectTarget::Self}}});
    table.define(1307, {EffectTiming::OnFlipSelf,              // Bubonic Vermin
                        {{OpKind::SpecialSummonSameNameFromDeck, 3, EffectTarget::Self}}});
    // Flip spells: Dark-Piercing Light flips the rival's monsters and triggers their Flip effects; Seal of the
    // Ancients costs 1000 LP and only shows the rival's face-down cards (Ceasefire, a trap, is in duel.cpp).
    table.define(349, {EffectTiming::Ignition,                 // Dark-Piercing Light
                       {{OpKind::FlipAllFaceDownMonsters, 1, EffectTarget::Opponent}}});
    // FUN_00554160: LP >= 1000 and a face-down rival card in any of its 11 zones.
    {
        EffectRequirement seal_requirement;
        seal_requirement.own_lp_min = 1000;
        seal_requirement.opp_face_down_cards = 1;
        table.define(1183, {EffectTiming::Ignition,            // Seal of the Ancients
                            {{OpKind::DealDamage, 1000, EffectTarget::Self},
                             {OpKind::RevealRivalFaceDown, 0, EffectTarget::Opponent}},
                            seal_requirement});
    }
    // Coin cards (field ignition, once per turn): the call is the activation's `choice`.
    table.define(15, {EffectTiming::OnFieldIgnition,           // Time Wizard
                      {{OpKind::CoinEffect, 1, EffectTarget::Self}}});
    table.define(428, {EffectTiming::OnFieldIgnition,          // Goddess of Whim
                       {{OpKind::CoinEffect, 2, EffectTarget::Self}}});
    table.define(742, {EffectTiming::OnFieldIgnition,          // Barrel Dragon
                       {{OpKind::CoinEffect, 3, EffectTarget::Self}}});
    table.define(1255, {EffectTiming::OnFlipSelf,              // Electromagnetic Bagworm
                        {{OpKind::TakeControlOfStrongestOpponentMonster, 7, EffectTarget::Opponent}}});
    table.define(1256, {EffectTiming::OnFlipSelf,              // Rigras Leever
                        {{OpKind::DiscardEachOtherHand, 0, EffectTarget::Both}}});
    table.define(1116, {EffectTiming::OnDestroyedSelf,         // Spear Cretin (only once flipped)
                        {{OpKind::ReviveBothGraveyards, 0, EffectTarget::Both}}});
    table.define(1112, {EffectTiming::OnFieldIgnition,         // Karate Man
                        {{OpKind::DoubleOwnAtk, 0, EffectTarget::Self}}});
    // Relinquished / Thousand-Eyes Restrict: take a rival monster as an equip (handler
    // 0x5587f0, filter 0x54fc20 = a monster of the opponent, any position).
    {
        EffectRequirement rival_monster;
        rival_monster.opp_monsters = 1;
        table.define(730, {EffectTiming::OnFieldIgnition,      // Relinquished
                           {{OpKind::EquipRivalMonster, 0, EffectTarget::Opponent}},
                           rival_monster});
        table.define(1334, {EffectTiming::OnFieldIgnition,     // Thousand-Eyes Restrict
                            {{OpKind::EquipRivalMonster, 0, EffectTarget::Opponent}},
                            rival_monster});
    }
    // D11 (L81): Beast of Gilfer 1242 — DOCUMENTED APPROXIMATION. The original
    // activates the card from its controller's Graveyard; the ports have no
    // Graveyard-activation primitive, so it activates from the HAND (Ignition)
    // through the existing activate_hand_spell path. No stat copy, damage
    // reflection or destruction redirection (all undecoded); see the op.
    {
        EffectRequirement gilfer_requirement;
        gilfer_requirement.any_face_up_monsters = 1;
        gilfer_requirement.own_free_spell_trap_zones = 1;
        table.define(1242, {EffectTiming::Ignition,            // Beast of Gilfer
                            {{OpKind::EquipSelfAsHeldMonster, 0, EffectTarget::Both}},
                            gilfer_requirement});
    }
    // The Standby Phase effect of the two spirits (their summon is in spirits.hpp).
    table.define(1517, {EffectTiming::OnOpponentStandby,       // Aqua Spirit
                        {{OpKind::ChangeRivalPosition, 0, EffectTarget::Opponent}}});
    table.define(1519, {EffectTiming::OnOpponentStandby,       // Garuda the Wind Spirit
                        {{OpKind::ChangeRivalPosition, 0, EffectTarget::Opponent}}});
    // Rescue monsters: offered from the field, they return the last of your
    // monsters destroyed in battle this turn (hand / top / bottom of the Deck).
    {
        EffectRequirement rescue_requirement;
        rescue_requirement.battle_dead_own = 1;
        table.define(1444, {EffectTiming::OnFieldIgnition,     // The Forgiving Maiden
                            {{OpKind::RescueBattleDead, 0, EffectTarget::Self}},
                            rescue_requirement});
        table.define(1430, {EffectTiming::OnFieldIgnition,     // Lady Panther
                            {{OpKind::RescueBattleDead, 1, EffectTarget::Self}},
                            rescue_requirement});
        table.define(1433, {EffectTiming::OnFieldIgnition,     // Crimson Sentry
                            {{OpKind::RescueBattleDead, 2, EffectTarget::Self}},
                            rescue_requirement});
    }
    // Nightmare's Steelcage: no monster attacks for 2 of the opponent's turns
    // (the same lock as Swords of Revealing Light; its own turns are not locked
    // here, a simplification of "all monsters on the field").
    table.define(1230, {EffectTiming::Ignition,      // Nightmare's Steelcage
                        {{OpKind::AttackLock, 2, EffectTarget::Opponent}}});
    // More healing (shared handlers 0x556990 / 0x556a30; amounts from the text).
    table.define(1006, {EffectTiming::Ignition,      // Blue Medicine
                        {{OpKind::GainLife, 400, EffectTarget::Self}}});
    table.define(340, {EffectTiming::Ignition,       // Soul of the Pure
                       {{OpKind::GainLife, 800, EffectTarget::Self}}});
    table.define(1315, {EffectTiming::Ignition,      // Rain of Mercy
                        {{OpKind::GainLife, 1000, EffectTarget::Both}}});
    // Direct damage (handler 0x556ad0 shared by the burn spells).
    table.define(342, {EffectTiming::Ignition,       // Sparks
                       {{OpKind::DealDamage, 200, EffectTarget::Opponent}}});
    table.define(343, {EffectTiming::Ignition,       // Hinotama
                       {{OpKind::DealDamage, 500, EffectTarget::Opponent}}});
    table.define(344, {EffectTiming::Ignition,       // Final Flame
                       {{OpKind::DealDamage, 600, EffectTarget::Opponent}}});
    table.define(1007, {EffectTiming::Ignition,      // Raimei
                        {{OpKind::DealDamage, 300, EffectTarget::Opponent}}});
    table.define(346, {EffectTiming::Ignition,       // Tremendous Fire
                       {{OpKind::DealDamage, 1000, EffectTarget::Opponent},
                        {OpKind::DealDamage, 500, EffectTarget::Self}}});
    // Skelengel: flip, draw 1 (the text says "you can"; the port always draws).
    table.define(539, {EffectTiming::OnFlipSelf,     // Skelengel
                       {{OpKind::Draw, 1, EffectTarget::Self}}});
    // Waboku: an attack-window trap (the original's handler 0x55b710 shares
    // the Mirror Force AI logic); damage to its owner is 0 this turn.
    table.define(1055, {EffectTiming::OnAttackDeclared,  // Waboku
                        {{OpKind::ShieldBattleDamageThisTurn, 0, EffectTarget::Self}}});
    table.define(1008, {EffectTiming::Ignition,      // Monster Reborn
                        {{OpKind::SpecialSummonFromGraveyard, 0,
                          EffectTarget::GraveyardMonster}},
                        EffectRequirement{0, 0, 0, 0, 1, 0, 1, 1026}});
    // Premature Burial (spell) and Call of the Haunted (trap) share the original's
    // handler FUN_0055c800 and its precondition FUN_00553b80: at least one monster
    // in the OWN graveyard and a free monster zone. Premature adds FUN_005540d0,
    // which only offers the card while the controller is ABOVE 800 LP (the port
    // reads own_lp_min as "at least", so 801) and pays 800 as its cost. Like every
    // other normal trap in the port, Call of the Haunted is set first and activated
    // in the owner's own Main Phase, with the first own graveyard monster taken
    // (the original shows a chooser; see OpKind::SpecialSummonFromGraveyard).
    {
        EffectRequirement premature_requirement;
        premature_requirement.own_gy_monsters = 1;
        premature_requirement.own_free_monster_zones = 1;
        // It stays on the field as an equip, so it needs its own free zone.
        premature_requirement.own_free_spell_trap_zones = 1;
        premature_requirement.own_lp_min = 801;
        table.define(1160, {EffectTiming::Ignition,    // Premature Burial
                            {{OpKind::PayLife, 800, EffectTarget::Self},
                             {OpKind::SpecialSummonFromGraveyard, 0,
                              EffectTarget::GraveyardMonster}},
                            premature_requirement});
        EffectRequirement haunted_requirement;
        haunted_requirement.own_gy_monsters = 1;
        haunted_requirement.own_free_monster_zones = 1;
        table.define(1095, {EffectTiming::OnMainPhaseTrap,  // Call of the Haunted
                            {{OpKind::SpecialSummonFromGraveyard, 0,
                              EffectTarget::GraveyardMonster}},
                            haunted_requirement});
    }
    table.define(1040, {EffectTiming::Ignition,      // Fusion Sage (see effects.hpp)
                        {{OpKind::SearchDeckById, 1003, EffectTarget::Self}}});
    // Traps (set; trigger windows).
    table.define(1002, {EffectTiming::OnSummon,      // Trap Hole
                        {{OpKind::DestroySummonedMonster, 0,
                          EffectTarget::SummonedMonster}}});
    table.define(1056, {EffectTiming::OnAttackDeclared,  // Mirror Force
                        {{OpKind::DestroyOpponentMonsters, 1,
                          EffectTarget::Opponent}}});
    // D11 slice. Upstart Goblin (handler 0x55bcb0): draw 1 for the activator,
    // then the RIVAL gains 1000 LP. Jar of Greed (0x55a230 dispatches by id:
    // the shared draw path runs once for 539/1010/1447 and twice only for
    // 1010 Pot of Greed): a set normal trap activated in the owner's Main
    // Phase that draws 1 and then leaves the field.
    table.define(1065, {EffectTiming::Ignition,      // Upstart Goblin
                        {{OpKind::Draw, 1, EffectTarget::Self},
                         {OpKind::GainLife, 1000, EffectTarget::Opponent}}});
    table.define(1090, {EffectTiming::OnMainPhaseTrap,  // Time Seal
                        {{OpKind::SkipNextDraw, 0, EffectTarget::Opponent}}});
    table.define(1447, {EffectTiming::OnMainPhaseTrap,  // Jar of Greed
                        {{OpKind::Draw, 1, EffectTarget::Self}}});
    // Negate Attack (handler 0x5595f0 under the shared attack precondition
    // 0x553710): only animations, no state change beyond cancelling the
    // pending attack.
    table.define(960, {EffectTiming::OnAttackDeclared,  // Negate Attack
                       {{OpKind::CancelPendingAttack, 0, EffectTarget::Self}}});
    // Magic-Arm Shield 990: the same attack precondition as Negate Attack
    // (0x553710). Its filter 0x550970 rejects the attacking monster, so the
    // target is a face-up rival monster OTHER than the attacker (the port
    // auto-picks the strongest; the original's chooser is a later slice).
    // The handler 0x559c20 moves it into the first free own zone via 0x54d570
    // and never calls 0x54c860, so there is no bind/equip/stat copy; the
    // existing end-of-turn borrowed-monster return applies. The exe requires
    // a free own monster zone (0x543330); the port's EffectRequirement{1}
    // mirrors the neighbouring Reinforcements entry (an own monster must
    // exist to be attacked) and the op itself refuses when no zone is free.
    // Deliberately NOT added to the AI trap whitelist (heuristic gap).
    table.define(990, {EffectTiming::OnAttackDeclared,  // Magic-Arm Shield
                       {{OpKind::TakeControlOtherOpponentMonster, 0,
                         EffectTarget::Opponent}},
                       EffectRequirement{1}});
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
    table.define(1246, {EffectTiming::OnSummonedSelf,  // Copycat
                        {{OpKind::CopyStrongestOpponentStats, 0, EffectTarget::Opponent}}});
    table.define(265, {EffectTiming::OnFlipSelf,  // Princess of Tsurugi
                       {{OpKind::DamagePerRivalSpellTrap, 500, EffectTarget::Opponent}}});
    table.define(970, {EffectTiming::Ignition,  // Mesmeric Control
                       {{OpKind::LockRivalPositions, 0, EffectTarget::Opponent}}});
    table.define(1451, {EffectTiming::Ignition,  // Offerings to the Doomed (auto-picks the strongest rival monster)
                         {{OpKind::DestroyStrongestOpponentMonster, 0, EffectTarget::Opponent},
                          {OpKind::SkipNextDraw, 0, EffectTarget::Self}}});
    table.define(967, {EffectTiming::Ignition,  // Shield & Sword (monsters summoned later are not swapped)
                       {{OpKind::SwapAtkDefAll, 0, EffectTarget::Both}}});
    table.define(1106, {EffectTiming::OnFlipSelf,  // Cyber Jar
                        {{OpKind::CyberJarBlast, 0, EffectTarget::Both}}});
    table.define(590, {EffectTiming::OnFlipSelf,  // Morphing Jar: both discard the hand and draw 5
                       {{OpKind::DiscardHandDraw, 5, EffectTarget::Both}}});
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
    // T4b-4 era spells/traps batch 2 (real master-catalog ids: 1061 /
    // 939 / 223 / 1079 / 968 / 1077 — all six exist in the 1115-card
    // master; the one ABSENT target, "Book of Moon", could not be
    // substituted and is documented in effects.hpp).
    table.define(1061, {EffectTiming::Ignition,  // Heavy Storm
                        {{OpKind::DestroyAllSpellTraps, 0,
                          EffectTarget::Both}}});
    // Ring of Destruction: TIMING SIMPLIFICATION — registered as an
    // OnAttackDeclared trap (this engine has no free trap window; see
    // the timing note on EffectTiming in effects.hpp).
    table.define(939, {EffectTiming::OnAttackDeclared,  // Ring of Destruction
                       {{OpKind::DestroyOwnStrongestAndBurnBoth, 0,
                         EffectTarget::Self}}});
    table.define(223, {EffectTiming::OnFlipSelf,  // Trap Master
                       {{OpKind::DestroyRandomSetSpellTrap, 0,
                         EffectTarget::Opponent}}});
    table.define(1079, {EffectTiming::Ignition,  // Mystical Space Typhoon
                        {{OpKind::DestroyRandomSetSpellTrap, 0,
                          EffectTarget::Opponent}}});
    table.define(968, {EffectTiming::Ignition,  // Graceful Charity
                       {{OpKind::Draw, 3, EffectTarget::Self},
                        {OpKind::DiscardRandom, 2, EffectTarget::Self}}});
    table.define(1077, {EffectTiming::Ignition,  // The Forceful Sentry
                        {{OpKind::DiscardRandom, 1,
                          EffectTarget::Opponent}}});
    // T4b-5 batch 3 (real master-catalog ids: 1214 / 101 / 671 — all
    // three exist in the 1115-card master; the three DROP decisions are
    // documented in effects.hpp: "The Warrior Returning Alive" ABSENT,
    // Wall of Illusion a monster with a post-damage bounce, Fissure's
    // lowest-ATK text misaligned with the strongest-destroy op).
    table.define(1214, {EffectTiming::OnAttackDeclared,  // Magic Cylinder
                        {{OpKind::CancelPendingAttack, 0, EffectTarget::Self},
                         {OpKind::BurnAttackerOwner, 0,
                          EffectTarget::Opponent}}});
    table.define(101, {EffectTiming::OnFlipSelf,  // Mask of Darkness
                       {{OpKind::ReturnFirstTrapFromGyToHand, 0,
                         EffectTarget::Self}}});
    table.define(671, {EffectTiming::Ignition,  // Harpie's Feather Duster
                       {{OpKind::DestroyOpponentSpellTraps, 0,
                         EffectTarget::Opponent}}});
    // T4 batch 4 (Kaiba/Joey default deck; real master-catalog ids 1023 /
    // 601 / 1425). Every op already exists: only the table entries are new.
    // Tribute to the Doomed: the real card lets the player pick the discard
    // and the target; the engine auto-targets (random discard, strongest).
    table.define(1023, {EffectTiming::Ignition,  // Tribute to the Doomed
                        {{OpKind::DiscardRandom, 1, EffectTarget::Self},
                         {OpKind::DestroyStrongestOpponentMonster, 0,
                          EffectTarget::Opponent}}});
    // Penguin Soldier: "return up to 2 monsters" -> the opponent's two
    // strongest (the second op is a no-op on an empty field).
    table.define(601, {EffectTiming::OnFlipSelf,  // Penguin Soldier
                       {{OpKind::ReturnStrongestOpponentToHand, 0,
                         EffectTarget::Opponent},
                        {OpKind::ReturnStrongestOpponentToHand, 0,
                         EffectTarget::Opponent}}});
    // Torrential Tribute: TIMING SIMPLIFICATION like Trap Hole - the window
    // opens on the OPPONENT's normal summon only (the real card answers any
    // summon, including flip and special summons).
    table.define(1425, {EffectTiming::OnSummon,  // Torrential Tribute
                        {{OpKind::DestroyAllMonsters, 0, EffectTarget::Both}}});
    // T4 batch 5 (real master-catalog ids 1005 / 1009 / 1080 / 1147). The
    // first, second and fourth need a precondition: the card refuses to
    // activate (and stays in hand) until it holds.
    // Two-Pronged Attack is a TRAP card (catalog type Trap): it is activated
    // from the field in the opponent's attack window like Mirror Force.
    table.define(1005, {EffectTiming::OnAttackDeclared,  // Two-Pronged Attack
                        {{OpKind::DestroyOwnWeakestMonsters, 2, EffectTarget::Self},
                         {OpKind::DestroyStrongestOpponentMonster, 0,
                          EffectTarget::Opponent}},
                        EffectRequirement{2, 1, 0, 0}});
    // De-Spell: filter 0x550490 scans BOTH rows for a Spell, so the card
    // needs one on either side (any_spells) and the player picks it.
    table.define(1009, {EffectTiming::Ignition,  // De-Spell
                        {{OpKind::DestroyFirstOpponentSpell, 0,
                          EffectTarget::Opponent}},
                        EffectRequirement{0, 0, 0, 0, 0, 0, 0, 0, 0, 1}});
    // Armed Ninja: a flip monster sharing De-Spell's handler set (0x557350).
    table.define(468, {EffectTiming::OnFlipSelf,  // Armed Ninja
                       {{OpKind::DestroyFirstOpponentSpell, 0,
                         EffectTarget::Opponent}}});
    // Reinforcements / Castle Walls: one handler (0x55a4e0); +500 ATK / DEF
    // to a chosen own monster until the end of the turn.
    // Reinforcements / Castle Walls are TRAP cards too: set face-down, then
    // activated when the owner's monster is attacked (the original's AI fires
    // them on that event, 0x57f090).
    table.define(1015, {EffectTiming::OnAttackDeclared,  // Reinforcements
                        {{OpKind::BoostOwnMonsterAtk, 500, EffectTarget::Self}},
                        EffectRequirement{1}});
    table.define(1016, {EffectTiming::OnAttackDeclared,  // Castle Walls
                        {{OpKind::BoostOwnMonsterDef, 500, EffectTarget::Self}},
                        EffectRequirement{1}});
    // Spellbinding Circle: stays face-up and locks the attacker (see the op).
    table.define(348, {EffectTiming::OnAttackDeclared,  // Spellbinding Circle
                       {{OpKind::LockAttackerWhileFaceUp, 0, EffectTarget::Opponent}}});
    // Remove Trap: handler 0x55a000, filter 0x550a40 (a face-up Trap).
    table.define(1004, {EffectTiming::Ignition,  // Remove Trap
                        {{OpKind::DestroyFaceUpTrap, 0, EffectTarget::Both}},
                        EffectRequirement{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1}});
    // The Stern Mystic: reveals every face-down card (information only).
    table.define(1048, {EffectTiming::OnFlipSelf,  // The Stern Mystic
                        {{OpKind::RevealAllFaceDown, 0, EffectTarget::Both}}});
    // Wall of Illusion: the attacker returns to its owner's hand after the
    // damage was calculated normally.
    table.define(1049, {EffectTiming::OnAttackedSelf,  // Wall of Illusion
                        {{OpKind::ReturnAttackerToHand, 0, EffectTarget::Opponent}}});
    table.define(1080, {EffectTiming::Ignition,  // Giant Trunade
                        {{OpKind::ReturnAllSpellTrapsToHand, 0,
                          EffectTarget::Both}}});
    table.define(1147, {EffectTiming::Ignition,  // Backup Soldier
                        {{OpKind::ReturnGraveyardMonstersToHand, 3,
                          EffectTarget::Self}},
                        EffectRequirement{0, 0, 0, 5}});
    // T4 batch 6 (real master-catalog id 1027). Needs an opposing monster
    // and a free zone on the controller's side.
    table.define(1027, {EffectTiming::Ignition,  // Change of Heart
                        {{OpKind::TakeControlOfStrongestOpponentMonster, 0,
                          EffectTarget::Opponent}},
                        EffectRequirement{0, 1, 0, 0, 1}});
    // S23 (L188): the response-window counters. Their rows carry the
    // ResponseWindow timing; the activation itself is NOT an ordinary effect
    // path - Duel::activate_response pays the cost and negates the pending
    // activation while the window is open (handler 0x55aa80, costs
    // 0x5515a0/0x551390, odd/analysis/duel-effects-re.md, "Response window
    // ... 2026-11-17"). 1030 carries PayLife 1000 (the original's effect
    // 0x43) so its cost reuses the existing op; 1029's chosen discard has no
    // op: the original posts UI request 0xf0a1 WITHOUT a card id and the UI
    // picks the card (S23.2).
    table.define(1029, {EffectTiming::ResponseWindow, {}});
    table.define(1030, {EffectTiming::ResponseWindow,
                        {{OpKind::PayLife, 1000, EffectTarget::Self}}});
    // S24 (Scapegoat 1902): special-summon 4 Sheep Tokens (id 1922, 0/0,
    // Defense) into the first 4 free monster zones, then lock the controller
    // out of combat for the turn (handler 0x5603e0 queues effect 0xa5 per
    // token + effect 0x49 = skip-battle). Precondition: >= 4 free monster
    // zones (handler 0x554600). No LP or hand cost.
    table.define(1902, {EffectTiming::Ignition,
                        {{OpKind::SpecialSummonToken, 0, EffectTarget::Self},
                         {OpKind::SpecialSummonToken, 0, EffectTarget::Self},
                         {OpKind::SpecialSummonToken, 0, EffectTarget::Self},
                         {OpKind::SpecialSummonToken, 0, EffectTarget::Self},
                         {OpKind::AttackLock, 1, EffectTarget::Self}},
                        EffectRequirement{0, 0, 0, 0, 4}});
    // Graceful Dice 1203 / Skull Dice 1204 (card text): roll 1d6, multiply by
    // 100 and add/subtract ATK and DEF of every monster of the named side
    // until end of turn. 1203 is a Quickplay Spell (Ignition), 1204 a Normal
    // Trap activated in its owner's Main Phase (OnMainPhaseTrap).
    table.define(1203, {EffectTiming::Ignition,
                        {{OpKind::RollDiceBoost, 100, EffectTarget::Self}}});
    table.define(1204, {EffectTiming::OnMainPhaseTrap,
                        {{OpKind::RollDiceBoost, 100, EffectTarget::Opponent}}});
    // Card 1074 "Sastre del inconstante" (Kaiba tutorial 4, L44). EXE row
    // 0x5abed8 -> FUN_0055c080 (0x55c080-0x55c17e), filter FUN_00550b10:
    // an equip in the activator's S/T zones with a face-up host and a
    // DIFFERENT valid host; actions 0x8a/0x84 rebind that equip. The exact
    // response window is undecoded, so the port activates it from the HAND
    // (Ignition) with the existing hand-targets chooser; see the op in
    // effects.hpp and duel.cpp.
    {
        EffectRequirement move_equip_requirement;
        move_equip_requirement.own_equip_with_alt_host = 1;
        table.define(1074, {EffectTiming::Ignition,
                            {{OpKind::MoveEquipToMonster, 0, EffectTarget::Both}},
                            move_equip_requirement});
    }
    // L65: Metalmorph 657 / Stim-Pack 1060 (trap-activated equips). OnSummon
    // timing so the responder gets a window when the rival summons.
    table.define(657, {EffectTiming::OnSummon, {}});
    table.define(1060, {EffectTiming::OnSummon, {}});
    // Card 170 "Ojo grande" (Kaiba tutorial 2, parity log L52). EXE row
    // 0x5aab88 -> handler 0x555d30: a FLIP state machine that lists the
    // controller's top <=5 deck cards and puts the chosen one on top. No
    // precondition: a short/empty deck just offers fewer choices and the op
    // validates the index against min(5, deck.size()).
    table.define(170, {EffectTiming::OnFlipSelf,
                       {{OpKind::PutDeckCardOnTop, 0, EffectTarget::Self}}});
    // D11 (L90): two FLIP monsters decoded from the live exe. Both need no
    // choice from the engine side, so they resolve inline at the flip.
    // - 561 Needle Worm (handler 0x5578c0): the OPPONENT mills the top five.
    // - 1338 4-Starred Ladybug of Doom (handler 0x561500): destroys every
    //   face-up Level-4 monster on the opponent field.
    table.define(561, {EffectTiming::OnFlipSelf,
                       {{OpKind::MillTopDeckCards, 5, EffectTarget::Opponent}}});
    table.define(1338, {EffectTiming::OnFlipSelf,
                        {{OpKind::DestroyOpponentLevel4FaceUp, 0, EffectTarget::Opponent}}});
    // D11 (L91): the shared board-wipe family (main 0x557f60, filter
    // 0x550660). Every member is a Normal Spell that sweeps BOTH fields for
    // FACE-UP monsters of one race. The row carries no precondition (`+c`
    // slot is 0), so the card can be played with nothing to destroy.
    // Race constants come from the handler's jump table at 0x550808 plus the
    // sub-chain at 0x55081c (see OpKind::DestroyAllFaceUpOfRace).
    table.define(652, {EffectTiming::Ignition,   // Warrior Elimination
                       {{OpKind::DestroyAllFaceUpOfRace, 15, EffectTarget::Both}}});
    table.define(659, {EffectTiming::Ignition,   // Stain Storm (Machine)
                       {{OpKind::DestroyAllFaceUpOfRace, 7, EffectTarget::Both}}});
    table.define(661, {EffectTiming::Ignition,   // Eradicating Aerosol (Insect)
                       {{OpKind::DestroyAllFaceUpOfRace, 10, EffectTarget::Both}}});
    table.define(662, {EffectTiming::Ignition,   // Breath of Light (Rock)
                       {{OpKind::DestroyAllFaceUpOfRace, 6, EffectTarget::Both}}});
    table.define(663, {EffectTiming::Ignition,   // Eternal Draught (Fish/Aqua)
                       {{OpKind::DestroyAllFaceUpOfRace, 8, EffectTarget::Both}}});
    table.define(1036, {EffectTiming::Ignition,  // Last Day of Witch (Spellcaster)
                        {{OpKind::DestroyAllFaceUpOfRace, 18, EffectTarget::Both}}});
    table.define(1037, {EffectTiming::Ignition,  // Exile of the Wicked (Fiend)
                        {{OpKind::DestroyAllFaceUpOfRace, 3, EffectTarget::Both}}});
    // Eternal Rest 655: same sweep, but the filter (0x545510 > 0) accepts a
    // monster with at least one Equip Card attached instead of a race.
    table.define(655, {EffectTiming::Ignition,
                       {{OpKind::DestroyAllEquippedMonsters, 0, EffectTarget::Both}}});
    return table;
}

}  // namespace poc::duel
