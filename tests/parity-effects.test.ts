import { describe, it, expect } from 'vitest';
import {
  newDuel, normalSummon, setMonster, setSpellTrap, attack, endTurn,
  enterBattle, changeBattlePosition, activateHandSpell, activateSetTrap,
  resolveTriggerWindow, activateSelfTrigger, pendingTriggers, duelResult, chooseFlipTarget,
  type CardInstance, type DuelState,
} from '../src/duel';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

/**
 * Port de power-of-chaos-android/core/tests/effects_test.cpp (T34/S5).
 * Cada caso conserva su origen (archivo + nombre/TEST). Diferencias de modelo
 * documentadas: el web inicia en fase 'Draw'
 * (Android begin_turn aterriza en Main1, duel.cpp:867-869) y los cuerpos se
 * ajustan al catálogo real (el C++ usa vanillas sintéticas).
 */

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game, extra: Partial<CardInstance> = {}): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false, ...extra };
}

/** El web expone Draw/Standby; Android begin_turn deja Main1 (duel.cpp:869). */
function toMain1(d: DuelState): void {
  d.phase = 'Main1';
}

describe('parity effects (effects_test.cpp)', () => {
  it('fissure destroys the lowest-ATK face-up rival monster and needs one [effects_test.cpp:219]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1001, Game.Yugi)); // Fissure
    // Campo rival vacío → NoEffect, nada cambia (effects_test.cpp:227-229).
    expect(activateHandSpell(d, Game.Yugi, 1001)).toBe(false);
    expect(p1.hand.some((c) => c.id === 1001)).toBe(true);
    expect(p1.grave.length).toBe(0);
    // Rival con dos cuerpos: muere el MÁS DÉBIL (1800 sobrevive en el C++).
    p2.field.push(fieldCard(795, Game.Kaiba)); // Garnecia 2400 (C++: 1800 sintético)
    p2.field.push(fieldCard(539, Game.Kaiba)); // Skelengel 900 (C++: 1200 sintético)
    expect(activateHandSpell(d, Game.Yugi, 1001)).toBe(true);
    expect(p1.hand.some((c) => c.id === 1001)).toBe(false);
    expect(p1.grave).toContain(1001);
    expect(p2.field.some((c) => c.id === 539)).toBe(false); // el más débil murió
    expect(p2.grave).toContain(539);
    expect(p2.field.some((c) => c.id === 795)).toBe(true); // el fuerte sigue
  });

  it('waboku zeroes battle damage for its owner while the monster still dies [effects_test.cpp:260]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(837, Game.Yugi)); // Vorse Raider 1900 (C++: 1800 sintético)
    expect(normalSummon(d, Game.Yugi, 837)).toBe(true);
    endTurn(d); toMain1(d); // turno de Kaiba
    p2.hand.push(handCard(1055, Game.Kaiba), handCard(195, Game.Kaiba)); // Waboku + Arma Knight 1000
    expect(setSpellTrap(d, Game.Kaiba, 1055)).toBe(true);
    expect(normalSummon(d, Game.Kaiba, 195)).toBe(true);
    // Tres pases: la trampa deja de estar "recién seteada" y vuelve el turno de Yugi.
    endTurn(d); toMain1(d);
    endTurn(d); toMain1(d);
    endTurn(d); toMain1(d);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 837, 195)).toBe(true); // 1900 into 1000 → ventana OnAttackDeclared
    expect(d.window?.kind).toBe('attack');
    expect(p1.lp).toBe(8000); // sin daño todavía (pendiente)
    expect(activateSetTrap(d, Game.Kaiba, 1055)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(0); // el monstruo IGUAL muere
    expect(p2.grave).toContain(195);
    expect(p2.lp).toBe(8000); // pero sin daño de vida (battleShield, duel.cpp:811)
    expect(p1.lp).toBe(8000);
    expect(p1.field[0].attacked).toBe(true);
  });

  it('attack lock blocks exactly three of the locked player turns [effects_test.cpp:626]', () => {
    // El C++ usa una magia sintética 9930; el web usa el id real Swords of
    // Revealing Light (347, AttackLock 3 al oponente).
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(347, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 347)).toBe(true);
    expect(d.attackLocks[Game.Kaiba]).toBe(3); // el cast no bloquea al caster
    expect(d.attackLocks[Game.Yugi] ?? 0).toBe(0);

    // T2 Kaiba: primer turno bloqueado — el conteo lee 3 (pendiente consume sin decrementar).
    endTurn(d); toMain1(d);
    expect(d.attackLocks[Game.Kaiba]).toBe(3);
    p2.hand.push(handCard(40, Game.Kaiba)); // Celtic Guardian 1400
    expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
    expect(enterBattle(d)).toBe(true); // entrar a Battle es legal
    expect(attack(d, 40)).toBe(false); // AttackLocked (duel.cpp:3387)
    expect(p2.field[0].attacked).toBe(false); // el rechazo es gratis
    expect(p1.lp).toBe(8000);

    // T3 Yugi (caster): jamás bloqueado.
    endTurn(d); toMain1(d);
    expect(d.attackLocks[Game.Yugi] ?? 0).toBe(0);
    expect(d.attackLocks[Game.Kaiba]).toBe(3);

    // T4 Kaiba: segundo turno bloqueado (decrementado en su propio begin_turn).
    endTurn(d); toMain1(d);
    expect(d.attackLocks[Game.Kaiba]).toBe(2);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 40)).toBe(false);
    endTurn(d); toMain1(d); // T5 Yugi

    // T6 Kaiba: tercer turno bloqueado.
    endTurn(d); toMain1(d);
    expect(d.attackLocks[Game.Kaiba]).toBe(1);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 40)).toBe(false);
    endTurn(d); toMain1(d); // T7 Yugi

    // T8 Kaiba: expiró tras exactamente TRES de SUS turnos — el ataque entra.
    endTurn(d); toMain1(d);
    expect(d.attackLocks[Game.Kaiba]).toBe(0);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 40)).toBe(true); // directo: campo de Yugi vacío
    expect(p1.lp).toBe(8000 - 1400);
  });

  it('tribute to the doomed discards one card and destroys the strongest rival [effects_test.cpp:755]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1023, Game.Yugi)); // Tribute to the Doomed
    p2.field.push(fieldCard(795, Game.Kaiba)); // 2400 (el más fuerte)
    p2.field.push(fieldCard(9, Game.Kaiba)); // 1500 (C++: 1500 sintético)
    const handBefore = p1.hand.length;
    expect(activateHandSpell(d, Game.Yugi, 1023)).toBe(true);
    // Salió de la mano la magia Y UN descarte más (effects_test.cpp:774-776).
    expect(p1.hand.length).toBe(handBefore - 2);
    expect(p1.grave.length).toBe(2); // la magia + el descarte
    expect(p2.field.some((c) => c.id === 795)).toBe(false); // el 2400 murió
    expect(p2.grave).toContain(795);
    expect(p2.field.some((c) => c.id === 9)).toBe(true); // el 1500 queda
    expect(p2.grave.length).toBe(1);
  });

  it('tribute to the doomed with an empty opposing field still costs a discard [effects_test.cpp:788]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1023, Game.Yugi));
    const handBefore = p1.hand.length;
    expect(activateHandSpell(d, Game.Yugi, 1023)).toBe(true);
    expect(p1.hand.length).toBe(handBefore - 2); // descarte igual
    expect(p2.grave.length).toBe(0); // nada que destruir
  });

  it('penguin soldier flip returns the two strongest opposing monsters [effects_test.cpp:802]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(601, Game.Yugi)); // Penguin Soldier 750/500 (kPenguinSoldier)
    expect(setMonster(d, Game.Yugi, 601)).toBe(true);
    // Tres cuerpos rivales directos (el C++ los invoca en turnos distintos).
    p2.field.push(fieldCard(795, Game.Kaiba)); // 2400
    p2.field.push(fieldCard(463, Game.Kaiba)); // 1800
    p2.field.push(fieldCard(9, Game.Kaiba)); // 1500 (C++: 1200 sintético)
    endTurn(d); toMain1(d);
    endTurn(d); toMain1(d); // vuelta de Yugi: el set ya no es del turno
    expect(changeBattlePosition(d, Game.Yugi, 601)).toBe(true); // flip summon
    expect(p1.field[0].faceUp).toBe(true);
    // Los DOS más fuertes vuelven a la mano de SU dueño; el más débil queda.
    expect(p2.field.length).toBe(1);
    expect(p2.field[0].id).toBe(9);
    expect(p2.hand.some((c) => c.id === 795)).toBe(true);
    expect(p2.hand.some((c) => c.id === 463)).toBe(true);
    expect(p2.grave.length).toBe(0); // devolver no es destruir
  });

  it('penguin soldier flip with one opposing monster returns just that one [effects_test.cpp:839]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(601, Game.Yugi));
    expect(setMonster(d, Game.Yugi, 601)).toBe(true);
    p2.field.push(fieldCard(795, Game.Kaiba));
    endTurn(d); toMain1(d);
    endTurn(d); toMain1(d);
    expect(changeBattlePosition(d, Game.Yugi, 601)).toBe(true);
    expect(p2.field.length).toBe(0);
    expect(p2.hand.some((c) => c.id === 795)).toBe(true);
    expect(p2.grave.length).toBe(0);
  });

  it('torrential tribute destroys every monster when the opponent summons [effects_test.cpp:859]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1425, Game.Yugi), handCard(61, Game.Yugi)); // Torrential + Harpie Lady
    expect(setSpellTrap(d, Game.Yugi, 1425)).toBe(true);
    expect(normalSummon(d, Game.Yugi, 61)).toBe(true);
    endTurn(d); toMain1(d); // turno de Kaiba: su invocación abre la ventana
    p2.hand.push(handCard(40, Game.Kaiba));
    expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
    expect(d.window).toBeDefined(); // OnSummon del oponente
    expect(pendingTriggers(d)).toContain(1425);
    expect(activateSetTrap(d, Game.Yugi, 1425)).toBe(true);
    expect(d.window).toBeUndefined();
    // AMBOS campos quedan vacíos: Yugi pierde su monstruo + la trampa, Kaiba el suyo.
    expect(p1.field.length).toBe(0);
    expect(p2.field.length).toBe(0);
    expect(p1.grave.length).toBe(2); // monstruo + trampa
    expect(p1.grave).toContain(61);
    expect(p1.grave).toContain(1425);
    expect(p2.grave.length).toBe(1);
    expect(p2.grave).toContain(40);
  });

  it('de-spell is refused when the opponent has no spell card on the field [effects_test.cpp:890]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1009, Game.Yugi)); // De-Spell
    // Determinista: el mazo real también trae un 1009; si el robo con la mano
    // llena lo manda al cementerio, la aserción de abajo lo confundiría con
    // el rechazo. Quitar esa copia deja el robo inocuo.
    p1.deck = p1.deck.filter((id) => id !== 1009);
    endTurn(d); toMain1(d);
    p2.hand.push(handCard(1002, Game.Kaiba)); // solo una TRAMPA seteada
    expect(setSpellTrap(d, Game.Kaiba, 1002)).toBe(true);
    endTurn(d); toMain1(d); // vuelta de Yugi
    const graveBefore = p1.grave.length;
    expect(activateHandSpell(d, Game.Yugi, 1009)).toBe(false); // NoEffect
    expect(p1.hand.some((c) => c.id === 1009)).toBe(true);
    // La magia NO fue a dar al cementerio (el robo de turno puede haber
    // desbordado la mano al cementerio: eso es ruido del modelo web, no del rechazo).
    expect(p1.grave.length).toBe(graveBefore);
    expect(p1.grave).not.toContain(1009);
    expect(p2.st.length).toBe(1); // la trampa intacta
  });

  it('de-spell destroys the first opposing spell and leaves traps alone [effects_test.cpp:906]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1009, Game.Yugi));
    p1.deck = p1.deck.filter((id) => id !== 1009); // misma aleatoriedad del robo
    endTurn(d); toMain1(d);
    p2.hand.push(handCard(1002, Game.Kaiba), handCard(1010, Game.Kaiba)); // trampa (zona 0) + Olla (zona 1)
    expect(setSpellTrap(d, Game.Kaiba, 1002)).toBe(true);
    expect(setSpellTrap(d, Game.Kaiba, 1010)).toBe(true);
    endTurn(d); toMain1(d);
    expect(activateHandSpell(d, Game.Yugi, 1009)).toBe(true);
    expect(p2.st.length).toBe(1); // la trampa queda
    expect(p2.st[0].id).toBe(1002);
    expect(p2.st[0].faceUp).toBe(false);
    expect(p2.grave).toContain(1010); // la magia murió
    expect(p1.grave).toContain(1009); // De-Spell itself
  });

  it('mirror force declined window lets the attack proceed [effects_test.cpp:1601]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1056, Game.Yugi)); // Mirror Force
    expect(setSpellTrap(d, Game.Yugi, 1056)).toBe(true);
    endTurn(d); toMain1(d);
    p2.field.push(fieldCard(795, Game.Kaiba)); // atacante 2400 (C++: 9010 sintético)
    endTurn(d); toMain1(d);
    endTurn(d); toMain1(d); // vuelve el turno de Kaiba (el set ya no cuenta)
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 795)).toBe(true); // directo: campo de Yugi vacío → ventana
    expect(d.window?.kind).toBe('attack');
    expect(p1.lp).toBe(8000); // sin daño mientras la ventana está abierta
    expect(resolveTriggerWindow(d)).toBe(true); // declinar → el ataque se reanuda
    expect(d.window).toBeUndefined();
    expect(p1.lp).toBe(8000 - 2400); // daño normal T4a
    expect(p2.field[0].attacked).toBe(true);
    expect(attack(d, 795)).toBe(false); // AlreadyAttacked
  });

  it('setting a flip monster never resolves its effect [effects_test.cpp:1747]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    endTurn(d); toMain1(d); // turno de Kaiba
    p2.hand.push(handCard(837, Game.Kaiba)); // 1900 (C++: 9230 2000 sintético)
    expect(normalSummon(d, Game.Kaiba, 837)).toBe(true);
    endTurn(d); toMain1(d); // vuelta de Yugi
    p1.hand.push(handCard(500, Game.Yugi)); // Man-Eater Bug 450/600
    expect(setMonster(d, Game.Yugi, 500)).toBe(true);
    expect(d.window).toBeUndefined(); // setear no dispara NADA
    expect(p2.field.length).toBe(1); // el rival sigue vivo
    // Vuelco del MISMO turno: rechazado (regla de era) y sin efecto.
    expect(changeBattlePosition(d, Game.Yugi, 500)).toBe(false);
    expect(p2.field.length).toBe(1);
    expect(p1.field[0].faceUp).toBe(false);
    endTurn(d); toMain1(d);
    endTurn(d); toMain1(d); // vuelta de Yugi: AHORA el flip es legal
    const graveBefore = p2.grave.length; // el robo de turno puede desbordar la mano al cementerio (modelo web)
    expect(changeBattlePosition(d, Game.Yugi, 500)).toBe(true);
    expect(p2.field.length).toBe(0); // el efecto se resuelve UNA vez
    expect(p2.grave).toContain(837);
    expect(p2.grave.length).toBe(graveBefore + 1); // exactamente el destruido
  });

  it('attack into a set flip monster flips, resolves, then battles and queues [effects_test.cpp:1882]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.deck.push(61); // Harpie Lady 1300: garantiza un candidato <= 1500 para Sangan
    p1.hand.push(handCard(47, Game.Yugi)); // Sangan 1000 (C++: sintético 2000 para ser el más fuerte)
    expect(normalSummon(d, Game.Yugi, 47)).toBe(true);
    endTurn(d); toMain1(d);
    p2.hand.push(handCard(500, Game.Kaiba));
    expect(setMonster(d, Game.Kaiba, 500)).toBe(true); // Bug seteado, boca abajo
    endTurn(d); toMain1(d);
    // Atacante real 750 < Sangan 1000: el vuelco destruye a SANGAN (el más
    // fuerte), no al atacante — como el 1400 sintético del C++.
    p1.hand.push(handCard(601, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 601)).toBe(true);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 601, 500)).toBe(true);
    // El flip abre la ventana (choose_flip_target): respuesta default = auto.
    expect(d.window?.kind).toBe('flip');
    expect(chooseFlipTarget(d, 0)).toBe(true);
    // El Bug volteado queda en Defensa 600 < 750: muere SIN daño de vida
    // (reglas de defensa, duel.cpp:3331-3345).
    expect(p2.field.length).toBe(0);
    expect(p2.grave).toContain(500);
    expect(p2.lp).toBe(8000);
    // Sangan murió con el efecto de vuelco ANTES del paso de daño.
    expect(p1.grave).toContain(47);
    expect(p1.field.length).toBe(1); // el atacante sobrevive
    expect(p1.field[0].id).toBe(601);
    expect(p1.field[0].attacked).toBe(true);
    expect(p1.lp).toBe(8000);
    // La self-trigger encolada abre DESPUÉS de que la batalla terminó.
    expect(d.window?.kind).toBe('self');
    expect(d.window?.owner).toBe(Game.Yugi);
    expect(endTurn(d)).toBe(false); // WindowOpen bloquea el pase
    const deckBefore = p1.deck.length;
    const handBefore = p1.hand.length;
    expect(activateSelfTrigger(d, Game.Yugi)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p1.hand.length).toBe(handBefore + 1);
    expect(p1.deck.length).toBe(deckBefore - 1);
    const added = p1.hand[p1.hand.length - 1];
    const def = lookupCard(added.id)!;
    expect(def.isSpell).toBe(false);
    expect(def.isTrap).toBe(false);
    expect(def.atk).toBeLessThanOrEqual(1500);
    expect(p1.grave).toContain(47); // la búsqueda no saca a Sangan del cementerio
  });

  it('wall of illusion bounces the attacker after normal damage [effects_test.cpp:2072]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(61, Game.Yugi)); // Harpie Lady 1300 (C++: 9820 1600 sintético)
    expect(normalSummon(d, Game.Yugi, 61)).toBe(true);
    endTurn(d); toMain1(d);
    p2.hand.push(handCard(1049, Game.Kaiba)); // Wall of Illusion 1000/1850 (id real)
    expect(setMonster(d, Game.Kaiba, 1049)).toBe(true);
    endTurn(d); toMain1(d);
    expect(enterBattle(d)).toBe(true);
    expect(attack(d, 61, 1049)).toBe(true);
    // 1300 into 1850 DEF: daño normal al ATACANTE…
    expect(p1.lp).toBe(8000 - 550); // 1850-1300 (C++: 8000-250)
    // …y DESPUÉS el atacante vuelve a la mano de SU dueño (duel.cpp:2892-2903).
    expect(p1.field.length).toBe(0);
    expect(p1.hand.some((c) => c.id === 61)).toBe(true);
    expect(p1.grave.length).toBe(0); // no murió: volvió a la mano
    expect(p2.field.length).toBe(1); // el muro se queda en el campo
    expect(p2.field[0].id).toBe(1049);
    expect(p2.lp).toBe(8000);
    expect(duelResult(d)).toBe('ongoing');
  });

  it('dream clown destroys a rival on to-defense and crass clown bounces on to-attack [effects_test.cpp:3110]', () => {
    // Dream Clown (119): Attack → Defense dispara OnToDefenseSelf.
    {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      p1.hand.push(handCard(119, Game.Yugi)); // 1200/900 (id real)
      expect(normalSummon(d, Game.Yugi, 119)).toBe(true);
      endTurn(d); toMain1(d);
      p2.hand.push(handCard(40, Game.Kaiba)); // 1400 (C++: 9910 1000 sintético)
      expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
      endTurn(d); toMain1(d);
      expect(changeBattlePosition(d, Game.Yugi, 119)).toBe(true); // → Defensa
      expect(p1.field[0].position).toBe('defense');
      expect(p2.field.length).toBe(0); // el rival murió al cambio
      expect(p2.grave).toContain(40);
    }
    // Crass Clown (94): a Defensa NO pasa nada; de vuelta a Ataque sí
    // (OnToAttackSelf → devuelve al rival más fuerte a su mano).
    {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      p1.hand.push(handCard(94, Game.Yugi)); // 1350/1400 (id real)
      expect(normalSummon(d, Game.Yugi, 94)).toBe(true);
      endTurn(d); toMain1(d);
      p2.hand.push(handCard(40, Game.Kaiba));
      expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
      endTurn(d); toMain1(d);
      expect(changeBattlePosition(d, Game.Yugi, 94)).toBe(true); // → Defensa
      expect(p1.field[0].position).toBe('defense');
      expect(p2.field.length).toBe(1); // nada pasó: el efecto es de vuelta a Ataque
      expect(p2.grave.length).toBe(0);
      endTurn(d); toMain1(d);
      endTurn(d); toMain1(d); // turno siguiente de Yugi: el cambio ya es legal otra vez
      expect(changeBattlePosition(d, Game.Yugi, 94)).toBe(true); // → Ataque
      expect(p1.field[0].position).toBe('attack');
      expect(p2.field.length).toBe(0); // devuelto a la mano de SU dueño
      expect(p2.hand.some((c) => c.id === 40)).toBe(true);
      expect(p2.grave).not.toContain(40); // no murió: volvió a la mano
    }
  });

  it('skelengel draws a card when it is flipped [effects_test.cpp:2420]', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(539, Game.Yugi)]; // Skelengel 900/400 (id real); mano corta: el robo de vuelco no desborda
    expect(setMonster(d, Game.Yugi, 539)).toBe(true);
    endTurn(d); toMain1(d);
    endTurn(d); toMain1(d);
    const handBefore = p1.hand.length;
    expect(changeBattlePosition(d, Game.Yugi, 539)).toBe(true); // flip summon
    expect(p1.hand.length).toBe(handBefore + 1); // OnFlipSelf: Draw 1
  });
});
