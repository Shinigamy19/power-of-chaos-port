import { describe, it, expect } from 'vitest';
import {
  newDuel, normalSummon, setMonster, setSpellTrap, attack, endTurn,
  enterBattle, enterMain2, changeBattlePosition, activateHandSpell, duelResult, atkOf,
  type CardInstance, type DuelState,
} from '../src/duel';
import { Game } from '../src/catalog';

/**
 * Port de power-of-chaos-android/core/tests/duel_test.cpp (T34/S5).
 * Cada caso conserva su origen (archivo + nombre/TEST). Diferencias de modelo
 * documentadas: el web inicia en fase 'Draw'
 * (Android begin_turn aterriza en Main1, duel.cpp:867-869) y los cuerpos se
 * ajustan al catálogo real (el C++ usa vanillas sintéticas).
 */

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

/** Monstruo en campo boca arriba sin sickness (fixture directa). */
function fieldCard(id: number, game: Game, extra: Partial<CardInstance> = {}): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false, ...extra };
}

/** El web expone Draw/Standby; Android begin_turn deja Main1 (duel.cpp:869). */
function toMain1(d: DuelState): void {
  d.phase = 'Main1';
}

/** El opener no entra a Battle en el turno 1 (duel.cpp:960): dos endTurn y vuelta. */
function pastOpeningTurn(d: DuelState): void {
  endTurn(d); toMain1(d);
  endTurn(d); toMain1(d);
}

describe('parity duel (duel_test.cpp)', () => {
  it('set monster is face-down defense and cannot attack [duel_test.cpp:132]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    toMain1(d);
    p1.hand = [handCard(63, Game.Yugi)]; // Tiger Axe 1300/1100 (C++: vanilla sintética 2000/1000)
    expect(setMonster(d, Game.Yugi, 63)).toBe(true);
    expect(p1.field[0].faceUp).toBe(false);
    expect(p1.field[0].position).toBe('defense');
    // Alcanzar el turno 3 del opener: en el turno 1 no hay Battle (duel.cpp:960).
    pastOpeningTurn(d);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 63)).toBe(false); // CannotAttackFaceDown: el atacante está boca abajo
    expect(p1.field[0].faceUp).toBe(false); // el rechazo no lo volteó
    expect(p1.field[0].attacked).toBe(false);
  });

  it('battle destroys and deals difference in attack position [duel_test.cpp:148]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // C++: P0 pasa el turno 1, P1 invoca 1500, P0 invoca 2000 y ataca.
    toMain1(d);
    endTurn(d); toMain1(d); // turno de Kaiba
    p2.hand = [handCard(61, Game.Kaiba)]; // Harpie Lady 1300 (C++: 1500 sintético)
    expect(normalSummon(d, Game.Kaiba, 61)).toBe(true);
    endTurn(d); toMain1(d); // vuelta de Yugi
    p1.hand = [handCard(837, Game.Yugi)]; // Vorse Raider 1900 (C++: 2000 sintético)
    expect(normalSummon(d, Game.Yugi, 837)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 837, 61)).toBe(true);
    expect(p2.field.length).toBe(0); // destruido
    expect(p2.lp).toBe(8000 - 600); // 1900-1300 (C++: 8000-500)
    expect(p2.grave).toContain(61);
    expect(p1.field.length).toBe(1);
    expect(p1.field[0].attacked).toBe(true);
    expect(atkOf(p1.field[0])).toBe(1900);
  });

  it('defense position destroys without player damage [duel_test.cpp:167]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    endTurn(d); toMain1(d);
    p2.hand = [handCard(63, Game.Kaiba)]; // 1300/1100 en Defensa
    expect(normalSummon(d, Game.Kaiba, 63, 'defense')).toBe(true);
    endTurn(d); toMain1(d);
    p1.hand = [handCard(837, Game.Yugi)]; // 1900
    expect(normalSummon(d, Game.Yugi, 837)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 837, 63)).toBe(true);
    expect(p2.field.length).toBe(0); // destruido
    expect(p2.lp).toBe(8000); // SIN daño de vida en la rama defensa (duel.cpp:3333)
    expect(p2.grave).toContain(63);
    expect(p1.field.length).toBe(1);
    expect(p1.lp).toBe(8000);
  });

  // Yugi tutorial 2 (dlg_textspa id 0x108d, odd/tasks/battle-phase-parity.md
  // L43) and EXE FUN_0057e440 (L37): ATK 1550 into a face-up DEF 2000 monster
  // deals DEF-ATK = 450 to the ATTACKER's LP and destroys neither monster.
  it('DEF greater than ATK damages the attacker and destroys nobody (tutorial 0x108d)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    pastOpeningTurn(d); // the opener may not enter Battle on turn 1
    p2.field.push(fieldCard(795, Game.Kaiba, { position: 'defense', faceUp: true })); // 2400 DEF synthetic
    // Attacker with printed ATK 1550 (Barón del adicto espada 1051, tutorial).
    p1.field.push(fieldCard(1051, Game.Yugi));
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 1051, 795)).toBe(true);
    // Garnecia DEF 2000 - Baron ATK 1550 = 450 damage to the attacker
    // (matches the tutorial's 0x108d exactly: 2000-1550 = 450).
    expect(p1.lp).toBe(8000 - 450);
    expect(p2.lp).toBe(8000);
    expect(p1.field[0].id).toBe(1051); // attacker survives
    expect(p2.field[0].id).toBe(795);  // defender survives
  });

  it('winning attacker survives with a second monster present [duel_test.cpp:190]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    p1.hand = [handCard(77, Game.Yugi)]; // Axe Raider 1700 (C++: Neo 1700 sintético)
    expect(normalSummon(d, Game.Yugi, 77)).toBe(true);
    endTurn(d); toMain1(d);
    p2.hand = [handCard(40, Game.Kaiba)]; // Celtic Guardian 1400
    expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
    endTurn(d); toMain1(d);
    // Ansatsu (C++ sintético 1700): lv5 → fixture directa (sin tributo).
    p1.field.push(fieldCard(123, Game.Yugi));
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 77, 40)).toBe(true);
    expect(p2.field.length).toBe(0); // defensor destruido
    expect(p2.lp).toBe(8000 - 300); // 1700-1400
    expect(p2.grave).toContain(40);
    expect(p1.field.length).toBe(2); // ganador + second intact
    expect(atkOf(p1.field[0])).toBe(1700);
    expect(atkOf(p1.field[1])).toBe(1700);
    expect(p1.field[0].attacked).toBe(true);
    expect(p1.field[1].attacked).toBe(false);
  });

  it('weaker attacker is destroyed and owner takes damage [duel_test.cpp:217]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    p2.field.push(fieldCard(795, Game.Kaiba)); // Garnecia 2400 (C++: 2400 sintético, lv7 → fixture directa)
    pastOpeningTurn(d);
    p1.hand = [handCard(195, Game.Yugi)]; // Arma Knight 1000
    expect(normalSummon(d, Game.Yugi, 195)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 195, 795)).toBe(true);
    expect(p1.field.length).toBe(0); // atacante destruido
    expect(p1.lp).toBe(8000 - 1400); // 2400-1000
    expect(p1.grave).toContain(195);
    expect(p2.field.length).toBe(1); // defensor intacto
    expect(p2.lp).toBe(8000);
  });

  it('equal attack destroys both without damage [duel_test.cpp:234]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    p2.field.push(fieldCard(50, Game.Kaiba)); // Armored Lizard 1500/1200
    pastOpeningTurn(d);
    p1.hand = [handCard(9, Game.Yugi)]; // Blackland Fire Dragon 1500/800
    expect(normalSummon(d, Game.Yugi, 9)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 9, 50)).toBe(true);
    expect(p1.field.length).toBe(0); // ambos destruidos
    expect(p2.field.length).toBe(0);
    expect(p1.lp).toBe(8000); // sin daño
    expect(p2.lp).toBe(8000);
    expect(p1.grave).toContain(9);
    expect(p2.grave).toContain(50);
  });

  it('emits the original reaction cut-in for the side that took battle damage', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    toMain1(d);
    pastOpeningTurn(d);
    p1.field.push(fieldCard(38, Game.Yugi));
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 38)).toBe(true);
    const cut = (d.fxEvents ?? []).find((e) => e.kind === 'CutIn');
    expect(cut).toBeDefined();
    // animations.md:216-224 (footage 06-06-53): el d-series responde al daño
    // del RIVAL. 2000 de daño con 6000 LP → d3 (ciclo 0), voz 0x41.
    expect(cut!.side).toBe(1);
    expect(cut!.sceneKey).toBe('reaction_d');
    expect(cut!.sceneIndex).toBe(2);
    expect(cut!.amount).toBe(2000);
    expect(cut!.voice).toBe('yugi_36');
  });

  it('marks the LpRoll of a direct attack so the extra attack cue can layer on the damage', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    toMain1(d);
    pastOpeningTurn(d);
    p1.field.push(fieldCard(38, Game.Yugi));
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 38)).toBe(true);
    const rolls = (d.fxEvents ?? []).filter((e) => e.kind === 'LpRoll');
    expect(rolls.length).toBeGreaterThan(0);
    expect(rolls[rolls.length - 1].direct).toBe(true);
  });

  it('direct attack can win the duel [duel_test.cpp:253]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    pastOpeningTurn(d);
    p1.field.push(fieldCard(38, Game.Yugi)); // Maldición de Dragon 2000 (C++: 2000 sintético)
    p2.lp = 1500; // set_life_points(1, 1500) del C++ (duel_test.cpp:261)
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 38)).toBe(true); // directo: campo de Kaiba vacío
    expect(duelResult(d)).toBe(Game.Yugi);
    expect(p2.lp).toBe(-500); // 1500-2000 SIN clamp (duel.cpp:812; C++ pin: -500)
  });

  it('attacking a stronger defense monster hurts the attacker by the difference [duel_test.cpp:273]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    // 500/2000 en Defensa (C++: 1000/2000 sintético).
    p2.field.push(fieldCard(1504, Game.Kaiba, { position: 'defense' }));
    pastOpeningTurn(d);
    p1.hand = [handCard(9, Game.Yugi)]; // 1500
    expect(normalSummon(d, Game.Yugi, 9)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 9, 1504)).toBe(true);
    expect(p1.field.length).toBe(1); // atacante sobrevive
    expect(p2.field.length).toBe(1); // defensor sobrevive
    expect(p1.lp).toBe(8000 - 500); // 2000-1500
    expect(p2.lp).toBe(8000);
  });

  it('the opening player cannot attack on the first turn [duel_test.cpp:295]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    p1.hand = [handCard(837, Game.Yugi)];
    expect(normalSummon(d, Game.Yugi, 837)).toBe(true);
    expect(enterBattle(d)).toBe(false); // AttackLocked: turno de apertura (duel.cpp:960)
    expect(d.phase).toBe('Main1'); // nunca salió de Main1
    expect(attack(d, 837)).toBe(false); // WrongPhase (duel.cpp:3380)
    expect(p2.lp).toBe(8000);
    // Segunda red (duel.cpp:3387): attack() rechaza en el turno de apertura aunque
    // la fase sea Battle (fixture fuerza la fase para aislar ese gate).
    d.phase = 'Battle';
    expect(attack(d, 837)).toBe(false); // AttackLocked: opening_turn_
    expect(p2.lp).toBe(8000);
    d.phase = 'Main1';
    // El segundo jugador YA puede atacar en su primer turno (duel_test.cpp:308-313).
    endTurn(d); toMain1(d);
    p2.hand = [handCard(40, Game.Kaiba)];
    expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 40, 837)).toBe(true); // invoca y ataca en el mismo turno
    expect(p2.field.length).toBe(0); // 1400 < 1900: el atacante muere
    expect(p2.lp).toBe(8000 - 500); // paga 1900-1400
    // El turno 2 del opener: atacar directo es legal (duel_test.cpp:315-317).
    endTurn(d); toMain1(d);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 837)).toBe(true); // directo: campo rival vacío
    expect(p1.field[0].attacked).toBe(true);
    expect(p2.lp).toBe(8000 - 500 - 1900);
  });

  it('direct attack is rejected while the defender has a monster [duel_test.cpp:322]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    p2.field.push(fieldCard(40, Game.Kaiba)); // defensor presente
    pastOpeningTurn(d);
    p1.hand = [handCard(837, Game.Yugi)];
    expect(normalSummon(d, Game.Yugi, 837)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 837)).toBe(false); // InvalidTarget: solo directo con fila vacía (duel.cpp:3415-3418)
    expect(p2.lp).toBe(8000);
    expect(p1.field[0].attacked).toBe(false); // el rechazo no gastó el ataque
    expect(attack(d, 837, 40)).toBe(true); // el objetivo legal sigue funcionando
    expect(p1.field[0].attacked).toBe(true);
  });

  it('monster cannot attack twice or out of the battle phase [duel_test.cpp:340]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    toMain1(d);
    p1.hand = [handCard(837, Game.Yugi)];
    expect(normalSummon(d, Game.Yugi, 837)).toBe(true);
    expect(attack(d, 837)).toBe(false); // WrongPhase: no está en Battle
    pastOpeningTurn(d);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 837)).toBe(true); // directo: campo de Kaiba vacío
    expect(attack(d, 837)).toBe(false); // AlreadyAttacked
    expect(p1.field[0].attacked).toBe(true);
    expect(p2.lp).toBe(8000 - 1900);
  });

  it('change position once per turn after the summon turn [duel_test.cpp:354]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    toMain1(d);
    p1.hand = [handCard(837, Game.Yugi)];
    expect(normalSummon(d, Game.Yugi, 837)).toBe(true);
    expect(changeBattlePosition(d, Game.Yugi, 837)).toBe(false); // CannotChangeYet: recién invocado
    pastOpeningTurn(d);
    expect(changeBattlePosition(d, Game.Yugi, 837)).toBe(true); // → Defensa
    expect(p1.field[0].position).toBe('defense');
    expect(changeBattlePosition(d, Game.Yugi, 837)).toBe(false); // AlreadyChanged
    expect(p1.field[0].position).toBe('defense'); // el rechazo no lo movió
  });

  it('flip summon is legal once and never the turn the monster was set [duel_test.cpp:370]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    toMain1(d);
    p1.hand = [handCard(63, Game.Yugi)];
    expect(setMonster(d, Game.Yugi, 63)).toBe(true);
    expect(p1.field[0].faceUp).toBe(false);
    expect(changeBattlePosition(d, Game.Yugi, 63)).toBe(false); // CannotChangeYet: seteado este turno
    expect(p1.field[0].faceUp).toBe(false); // sigue boca abajo
    pastOpeningTurn(d);
    expect(d.phase).toBe('Main1');
    expect(changeBattlePosition(d, Game.Yugi, 63)).toBe(true); // flip summon
    expect(p1.field[0].faceUp).toBe(true);
    expect(p1.field[0].position).toBe('attack');
    expect(p1.field[0].positionChanged).toBe(true); // position_changed_this_turn
    expect(changeBattlePosition(d, Game.Yugi, 63)).toBe(false); // AlreadyChanged
    expect(p1.field[0].position).toBe('attack');
    pastOpeningTurn(d);
    expect(changeBattlePosition(d, Game.Yugi, 63)).toBe(true); // ahora sí → Defensa
    expect(p1.field[0].position).toBe('defense');
  });

  it('attack on a face-down target flips it in defense and applies the defense rules [duel_test.cpp:402]', () => {
    // Una batalla fresca por sub-caso (como el lambda battle() del C++).
    const battle = (attackerId: number, targetId: number) => {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      toMain1(d);
      p1.hand = [handCard(attackerId, Game.Yugi)];
      expect(normalSummon(d, Game.Yugi, attackerId)).toBe(true);
      endTurn(d); toMain1(d);
      p2.hand = [handCard(targetId, Game.Kaiba)];
      expect(setMonster(d, Game.Kaiba, targetId)).toBe(true);
      endTurn(d); toMain1(d);
      expect(enterBattle(d)).toBe(true);
      expect(attack(d, attackerId, targetId)).toBe(true);
      return { d, p1, p2 };
    };

    // (a) atacante gana: 1900 vs set (1300/1400) → DEF 1400 < 1900 → destruido, SIN daño.
    {
      const { p1, p2 } = battle(837, 63);
      expect(p2.field.length).toBe(0);
      expect(p2.lp).toBe(8000);
      expect(p2.grave).toContain(63);
      expect(p1.field.length).toBe(1);
      expect(p1.field[0].attacked).toBe(true);
      expect(p1.lp).toBe(8000);
      expect(p1.grave.length).toBe(0);
    }
    // (b) atacante pierde: 1000 vs set (500/2000) → DEF 2000 > 1000 → nadie muere,
    // el dueño del atacante paga 1000 y el objetivo queda BOCARRIA en Defensa.
    {
      const { p1, p2 } = battle(195, 1504);
      expect(p1.field.length).toBe(1); // atacante sobrevive
      expect(p2.field.length).toBe(1); // defensor sobrevive
      expect(p1.lp).toBe(8000 - 1000); // 2000-1000
      expect(p2.lp).toBe(8000);
      expect(p2.field[0].faceUp).toBe(true); // volteado
      expect(p2.field[0].position).toBe('defense');
      expect(p2.field[0].id).toBe(1504);
      expect(p1.grave.length).toBe(0);
      expect(p2.grave.length).toBe(0);
    }
    // (c) ATK == DEF: 1500 vs set (1200/1500) → nada sucede.
    {
      const { p1, p2 } = battle(9, 45);
      expect(p1.field.length).toBe(1);
      expect(p2.field.length).toBe(1);
      expect(p1.lp).toBe(8000);
      expect(p2.lp).toBe(8000);
      expect(p1.grave.length).toBe(0);
      expect(p2.grave.length).toBe(0);
    }
    // (d) el ATK del objetivo es irrelevante: 1800 vs set (1900/1200) → DEF 1200
    // < 1800 → destruido, SIN daño (si se comparara ATK, el atacante moriría).
    {
      const { p1, p2 } = battle(446, 837);
      expect(p2.field.length).toBe(0);
      expect(p2.grave).toContain(837);
      expect(p2.lp).toBe(8000);
      expect(p1.field.length).toBe(1);
      expect(p1.lp).toBe(8000);
      expect(p1.grave.length).toBe(0);
    }
  });

  it('enter_main2 is legal only from battle and the turn ends from main2 [duel_test.cpp:510]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    toMain1(d);
    p1.hand = [handCard(77, Game.Yugi), handCard(45, Game.Yugi), handCard(1010, Game.Yugi)]; // 2 monstruos + magia
    pastOpeningTurn(d); // el opener no tiene Battle en el turno 1 (como el C++)
    // Rechazado desde Main1.
    expect(enterMain2(d)).toBe(false);
    expect(d.phase).toBe('Main1');
    // Battle → Main2 con CERO ataques (regla de era).
    expect(enterBattle(d)).toBe(true);
    expect(enterMain2(d)).toBe(true);
    expect(d.phase).toBe('Main2');
    expect(enterMain2(d)).toBe(false); // ya dentro de Main2
    expect(d.phase).toBe('Main2');
    // Las acciones de Main1 aceptan Main2: la activación pasa la gate de fase
    // (C++ pin: activate_hand_spell → NoEffect con la mano intacta; web usa Pot
    // para demostrar positivamente que Main2 acepta activaciones de mano).
    expect(activateHandSpell(d, Game.Yugi, 1010)).toBe(true);
    expect(p1.grave).toContain(1010);
    expect(normalSummon(d, Game.Yugi, 77)).toBe(true); // invocación normal en Main2
    // end_turn desde Main2 entrega el turno.
    expect(endTurn(d)).toBe(true);
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(d.phase).toBe('Main1'); // duel.cpp:873-882: begin_turn aterriza en Main1
    toMain1(d);
    expect(enterMain2(d)).toBe(false); // oponente en Main1
    expect(enterBattle(d)).toBe(true);
    expect(enterMain2(d)).toBe(true);
    expect(d.turnPlayer).toBe(Game.Kaiba);
  });

  it('flip summon is also legal in main phase 2 [duel_test.cpp:567]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    toMain1(d);
    p1.hand = [handCard(63, Game.Yugi), handCard(9, Game.Yugi)];
    expect(setMonster(d, Game.Yugi, 63)).toBe(true);
    pastOpeningTurn(d);
    expect(enterBattle(d)).toBe(true);
    expect(enterMain2(d)).toBe(true);
    expect(changeBattlePosition(d, Game.Yugi, 63)).toBe(true); // flip summon en Main2
    expect(p1.field[0].faceUp).toBe(true);
    expect(p1.field[0].position).toBe('attack');
    // set en Main2: el flip no gastó el presupuesto de invocación normal.
    expect(setMonster(d, Game.Yugi, 9)).toBe(true);
    expect(p1.field.length).toBe(2);
    expect(p1.field[1].faceUp).toBe(false);
  });

  it('starting player seat one opens the duel and skips their draw [duel_test.cpp:590]', () => {
    // config.starting_player = 1 + first_player_skips_draw = true → web:
    // newDuel(..., first) coloca al segundo asiento primero y ambos robos iniciales son 5.
    const d = newDuel(Game.Yugi, Game.Kaiba, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(d.phase).toBe('Main1'); // duel.cpp:873-882: begin_turn aterriza en Main1
    expect(p1.hand.length).toBe(5);
    expect(p2.hand.length).toBe(5); // el que abre no roba (first_player_skips_draw)
    expect(p1.lp).toBe(8000);
    expect(p2.lp).toBe(8000);
    expect(duelResult(d)).toBe('ongoing');
    expect(endTurn(d)).toBe(true);
    expect(d.turnPlayer).toBe(Game.Yugi);
    expect(p1.hand.length).toBe(6); // 5 + el robo del turno
    expect(p2.hand.length).toBe(5);
  });

  // duel.cpp:982-985 (tribute_summon) y duel.cpp:1073-1076 (set_spell_trap):
  // WrongPhase fuera de Main1/Main2 y solo el jugador del turno. La suite C++
  // NO tiene un TEST para estos gates (reportado en T34); se pinea aquí por
  // paridad de fuente.
  it('normalSummon/setMonster/setSpellTrap refuse wrong phase and out-of-turn play [duel.cpp:982/1073]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [handCard(63, Game.Yugi), handCard(1002, Game.Yugi), handCard(1055, Game.Yugi)];
    p2.hand = [handCard(40, Game.Kaiba), handCard(1055, Game.Kaiba)];
    // Draw es una fase del motor, no del jugador: se fuerza para probar WrongPhase.
    d.phase = 'Draw';
    expect(normalSummon(d, Game.Yugi, 63)).toBe(false);
    expect(setMonster(d, Game.Yugi, 63)).toBe(false);
    expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(false);
    // Fase Battle: rechazado.
    d.phase = 'Battle';
    expect(normalSummon(d, Game.Yugi, 63)).toBe(false);
    expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(false);
    // Main1 pero turno ajeno: rechazado (players_[current_], duel.cpp:985).
    d.phase = 'Main1';
    expect(normalSummon(d, Game.Kaiba, 40)).toBe(false);
    expect(setMonster(d, Game.Kaiba, 40)).toBe(false);
    expect(setSpellTrap(d, Game.Kaiba, 1055)).toBe(false);
    // Main1 y turno propio: aceptado.
    expect(normalSummon(d, Game.Yugi, 63)).toBe(true);
    expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(true);
    // Main2 también acepta (gate Main1|Main2, duel.cpp:982).
    d.phase = 'Main2';
    expect(setSpellTrap(d, Game.Yugi, 1055)).toBe(true);
    expect(p1.hand.length).toBe(0); // 63 invocado, 1002 y 1055 seteados
    expect(p2.hand.length).toBe(2); // nada salió de la mano de Kaiba
  });
});
