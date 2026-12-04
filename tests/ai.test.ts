import { describe, it, expect, afterEach } from 'vitest';
import {
  newDuel, applyAIAction, setAiLevelProvider, setAiHumanSeat,
  normalSummon, attack, duelResult, continuousActive, atkOf,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

/** Carta en la fila S/T boca abajo, seteada en un turno anterior. */
function stSetCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

/** Trampa continua boca arriba en la fila S/T. */
function stFaceUpCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: true, summoningSick: false, attacked: false, setThisTurn: false };
}

/** Monstruo boca abajo en el campo, seteado en un turno anterior. */
function setMonsterCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

/** Duelo en Main1 con turno de Yugi y manos/campos limpios y controlados. */
function main1Duel() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  d.openingTurn = false; // fixture de turno normal: la IA del turno 1 no entra a Battle (ai.cpp:185)
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand = [];
  p1.field = [];
  p1.st = [];
  p2.hand = [];
  p2.field = [];
  p2.st = [];
  return { d, p1, p2 };
}

/**
 * Turno de Kaiba: invoca `summonedId` y la Trap Hole (1002) seteada de Yugi
 * abre la ventana de respuesta con Yugi como dueño.
 */
function trapHoleWindow(summonedId: number) {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  d.turnPlayer = Game.Kaiba;
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand = [];
  p1.field = [];
  p1.st = [stSetCard(1002, Game.Yugi)];
  p2.hand = [handCard(summonedId, Game.Kaiba)];
  p2.field = [];
  p2.st = [];
  expect(normalSummon(d, Game.Kaiba, summonedId)).toBe(true);
  expect(d.window).toBeDefined();
  return { d, p1, p2 };
}

/** Duelo fijo (sin RNG en el motor de IA) para el smoke determinista. */
function fixedSmokeDuel() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand = [handCard(1010, Game.Yugi), handCard(1056, Game.Yugi), handCard(61, Game.Yugi)];
  p1.deck = [171, 195, 47, 77, 123, 500];
  p1.field = [];
  p1.st = [];
  p2.hand = [handCard(171, Game.Kaiba)];
  p2.deck = [61, 47, 77, 195, 123, 500];
  p2.field = [];
  p2.st = [];
  d.phase = 'Draw';
  d.log.length = 0;
  return d;
}

/** Corre hasta completar `turns` cambios de turno, con tope de pasos. */
function runSmokeTurns(turns: number) {
  const d = fixedSmokeDuel();
  const start = d.turnPlayer;
  let transitions = 0;
  let steps = 0;
  while (transitions < turns && steps < 500 && duelResult(d) === 'ongoing') {
    const before = d.turnPlayer;
    applyAIAction(d, d.turnPlayer);
    steps++;
    if (d.turnPlayer !== before) transitions++;
  }
  return { d, start, steps, transitions, log: [...d.log] };
}

afterEach(() => {
  setAiLevelProvider(() => 5);
  setAiHumanSeat(null);
});

describe('IA completa T28', () => {
  it('activates Trap Hole when the summoned monster has >= 1500 ATK (ai.cpp:766-772)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = trapHoleWindow(77); // Axe Raider 1700
    p1.field = [fieldCard(171, Game.Yugi)]; // cuerpo propio: el gate exige atk >= 1500
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(0);
    expect(p2.grave).toContain(77);
    expect(p1.grave).toContain(1002);
    expect(p1.st.length).toBe(0);
    expect(d.log.some((l) => l.includes('activates'))).toBe(true);
  });

  it('activates Trap Hole at the engine PRE threshold (>=1000) even with our own monster (facets:92-93)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = trapHoleWindow(61); // Harpie Lady 1300: la ventana abre (>= 1000)
    p1.field = [fieldCard(171, Game.Yugi)]; // cuerpo propio: el original responde igual
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(0);
    expect(p2.grave).toContain(61);
    expect(p1.grave).toContain(1002);
    expect(p1.st.length).toBe(0);
    expect(d.log.some((l) => l.includes('activates'))).toBe(true);
  });

  it('difficulty level 1: always declines response windows (kMaxLevelDumbWindows = 2)', () => {
    setAiLevelProvider(() => 1);
    const { d, p1, p2 } = trapHoleWindow(77); // rentable para un nivel >= 3
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(1);
    expect(p1.st.length).toBe(1);
    expect(d.log.some((l) => l.includes('declines to activate'))).toBe(true);
  });

  it('tribute-summons the strongest playable monster, tributing the weakest body (level >= 4)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1 } = main1Duel();
    p1.hand = [handCard(171, Game.Yugi), handCard(463, Game.Yugi)]; // 700 / 1800 (lv5, 1 tributo)
    p1.field = [fieldCard(500, Game.Yugi)]; // cuerpo débil de 450
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.some((c) => c.id === 463)).toBe(false);
    expect(p1.hand.some((c) => c.id === 171)).toBe(true); // el débil queda en mano
    expect(p1.field.some((c) => c.id === 463)).toBe(true);
    expect(p1.grave).toContain(500); // el más débil fue tributado
    expect(p1.field.some((c) => c.id === 500)).toBe(false);
    // una invocación normal por turno: el siguiente tick no vuelve a invocar
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.some((c) => c.id === 171)).toBe(true);
    expect(p1.field.length).toBe(1);
    expect(d.phase).toBe('Battle'); // y la fase avanza
  });

  it('sets a weak monster face-down when the rival outguns it on a nearly full board', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = main1Duel();
    p1.hand = [handCard(47, Game.Yugi)]; // Sangan 1000 (<= kWeakMonsterAtk)
    p1.field = [61, 61, 61, 61].map((id) => fieldCard(id, Game.Yugi)); // 4 cuerpos, mejor 1300
    p2.field = [fieldCard(77, Game.Kaiba)]; // rival 1700 >= 1300 (T62)
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.length).toBe(0);
    expect(p1.field.length).toBe(5);
    const set = p1.field[4];
    expect(set.id).toBe(47);
    expect(set.faceUp).toBe(false);
    expect(set.position).toBe('defense');
  });

  it('sets a trap from hand (kMinLevelSetsTraps = 2)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1 } = main1Duel();
    p1.hand = [handCard(1056, Game.Yugi)]; // Fuerza de espejo
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.length).toBe(0);
    expect(p1.st.length).toBe(1);
    expect(p1.st[0].id).toBe(1056);
    expect(p1.st[0].faceUp).toBe(false);
    expect(d.log.some((l) => l.includes('sets'))).toBe(true);
  });

  it('difficulty level 1: keeps traps in hand and never activates spells', () => {
    setAiLevelProvider(() => 1);
    const { d, p1 } = main1Duel();
    p1.hand = [handCard(1056, Game.Yugi), handCard(1010, Game.Yugi)]; // trampa + Olla
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.length).toBe(2);
    expect(p1.st.length).toBe(0);
    expect(p1.grave.length).toBe(0);
    expect(d.phase).toBe('Battle'); // sin nada que hacer avanza la fase
  });

  it('does not replay Swords while the opponent\'s Swords is still locking attacks (facets:62)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = main1Duel();
    p1.hand = [handCard(347, Game.Yugi)]; // Swords of Revealing Light
    p2.field.push(fieldCard(61, Game.Kaiba)); // rival tiene monstruo (condición base se cumple)
    d.attackLocks[Game.Kaiba] = 2; // Swords del rival activa -> FUN_00542f30(0,0x15b)!=0
    applyAIAction(d, Game.Yugi);
    expect(p1.grave).not.toContain(347); // NO activó sus Espadas
    expect(p1.hand.some((c) => c.id === 347)).toBe(true);
  });

  it('activates Pot of Greed from hand (kMinLevelUsesSpells = 3)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1 } = main1Duel();
    p1.hand = [handCard(1010, Game.Yugi)];
    applyAIAction(d, Game.Yugi);
    expect(p1.grave).toContain(1010);
    expect(p1.hand.length).toBe(2); // roba 2
    expect(d.log.some((l) => l.includes('activates'))).toBe(true);
  });

  it('heals only when the whole gain fits under the starting LP (ai.cpp:428)', () => {
    setAiLevelProvider(() => 5);
    const a = main1Duel();
    a.p1.lp = 8000; // ya al tope: la cura se desperdiciaría
    a.p1.hand = [handCard(338, Game.Yugi)]; // Red Medicine +500
    applyAIAction(a.d, Game.Yugi);
    expect(a.p1.hand.length).toBe(1);
    expect(a.p1.grave.length).toBe(0);
    expect(a.d.phase).toBe('Battle');

    const b = main1Duel();
    b.p1.lp = 7500;
    b.p1.hand = [handCard(338, Game.Yugi)];
    applyAIAction(b.d, Game.Yugi);
    expect(b.p1.lp).toBe(8000);
    expect(b.p1.grave).toContain(338);
  });

  it('activates Hinotama for the kill when the burn finishes the rival', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = main1Duel();
    p1.hand = [handCard(343, Game.Yugi)];
    p2.lp = 300;
    applyAIAction(d, Game.Yugi);
    expect(p2.lp).toBe(-200); // core does not clamp LP (duel.cpp:2126)
    expect(duelResult(d)).toBe(Game.Yugi);
    expect(p1.grave).toContain(343);
  });

  it('burn-for-kill: Cannon Soldier offers a monster when the rival is in range (ai.cpp:219-230)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = main1Duel();
    p1.field = [fieldCard(500, Game.Yugi), fieldCard(511, Game.Yugi)]; // débil + Soldado de cañón
    p2.lp = 500;
    applyAIAction(d, Game.Yugi);
    expect(p2.lp).toBe(0);
    expect(duelResult(d)).toBe(Game.Yugi);
    expect(p1.grave).toContain(500); // el más débil fue ofrecido
    expect(p1.field.some((c) => c.id === 511)).toBe(true);
  });

  it('fuses from hand when the result strictly beats every material (kMinLevelFusion = 3)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1 } = main1Duel();
    p1.hand = [handCard(1003, Game.Yugi), handCard(556, Game.Yugi), handCard(560, Game.Yugi)];
    p1.fusionDeck = [408]; // Dragón de metal 1850 > 1400 y > 1200
    applyAIAction(d, Game.Yugi);
    expect(p1.field.some((c) => c.id === 408)).toBe(true);
    expect(p1.hand.length).toBe(0);
    expect(p1.grave).toContain(1003);
    expect(p1.grave).toContain(556);
    expect(p1.grave).toContain(560);
    expect(p1.fusionDeck.length).toBe(0);
  });

  it('equips onto the own monster from hand (ai.cpp:302-316)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1 } = main1Duel();
    p1.hand = [handCard(313, Game.Yugi)]; // Cuerno del unicornio +700/+700
    p1.field = [fieldCard(171, Game.Yugi)];
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.length).toBe(0);
    expect(p1.st.length).toBe(1);
    expect(p1.st[0].id).toBe(313);
    expect(p1.st[0].faceUp).toBe(true);
    expect(atkOf(p1.field[0])).toBe(1400); // 700 impresos + 700 de equip
  });

  it('ritual-summons when planRitual validates (ai.cpp:298-301)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1 } = main1Duel();
    p1.hand = [
      handCard(672, Game.Yugi), // Ritual de guerra - león
      handCard(355, Game.Yugi), // Super War-Lion (el monstruo ritual)
      handCard(463, Game.Yugi), // tributo lv5
      handCard(171, Game.Yugi), // tributo lv3
    ];
    applyAIAction(d, Game.Yugi);
    expect(p1.field.some((c) => c.id === 355)).toBe(true);
    expect(p1.hand.length).toBe(0);
    expect(p1.grave).toContain(672);
    expect(p1.grave).toContain(463);
    expect(p1.grave).toContain(171);
  });

  it('flip-summons a set flip-effect monster at level >= 3; level <= 2 leaves it face-down', () => {
    setAiLevelProvider(() => 5);
    const a = main1Duel();
    a.p1.field = [setMonsterCard(500, Game.Yugi)]; // Man-Eater Bug seteado el turno pasado
    a.p2.field = [fieldCard(77, Game.Kaiba)]; // objetivo de su efecto
    applyAIAction(a.d, Game.Yugi);
    expect(a.p1.field[0].faceUp).toBe(true);
    expect(a.p1.field[0].position).toBe('attack');
    expect(a.p2.field.length).toBe(0);
    expect(a.p2.grave).toContain(77);
    expect(a.d.window).toBeUndefined();

    setAiLevelProvider(() => 2);
    const b = main1Duel();
    b.p1.field = [setMonsterCard(500, Game.Yugi)];
    b.p2.field = [fieldCard(77, Game.Kaiba)];
    applyAIAction(b.d, Game.Yugi);
    expect(b.p1.field[0].faceUp).toBe(false); // kMinLevelFlipSummon = 3
    expect(b.p2.field.length).toBe(1);
    expect(b.d.phase).toBe('Battle');
  });

  it('activates a set continuous trap when its kind is not active (task extension); level 1 skips', () => {
    setAiLevelProvider(() => 5);
    const a = main1Duel();
    a.p1.st = [stSetCard(1323, Game.Yugi)]; // Línea de gravedad seteada el turno pasado
    applyAIAction(a.d, Game.Yugi);
    expect(continuousActive(a.d, 'GravityBind')).toBe(true);
    expect(a.p1.st[0].faceUp).toBe(true);

    setAiLevelProvider(() => 1);
    const b = main1Duel();
    b.p1.st = [stSetCard(1323, Game.Yugi)];
    applyAIAction(b.d, Game.Yugi);
    expect(continuousActive(b.d, 'GravityBind')).toBe(false);
    expect(b.p1.st[0].faceUp).toBe(false);
  });

  it('battle: attacks directly when the rival field is empty', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(77, Game.Yugi)]; // 1700, listo para atacar
    p2.hand = [];
    p2.field = [];
    applyAIAction(d, Game.Yugi);
    expect(p2.lp).toBe(8000 - 1700);
    expect(p1.field[0].attacked).toBe(true);
    expect(d.log.some((l) => l.includes('attacks directly'))).toBe(true);
  });

  it('GravityBind blocks level >= 4 attackers while a level 3 attacker still attacks', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(77, Game.Yugi), fieldCard(171, Game.Yugi)]; // lv4 bloqueado / lv3 no
    p1.st = [stFaceUpCard(1323, Game.Yugi)]; // Línea de gravedad activa
    p2.hand = [];
    p2.field = [];
    applyAIAction(d, Game.Yugi);
    expect(p2.lp).toBe(8000 - 700); // solo el lv3 ataca
    expect(p1.field[0].attacked).toBe(false);
    expect(p1.field[1].attacked).toBe(true);
    applyAIAction(d, Game.Yugi);
    expect(d.turnPlayer).toBe(Game.Kaiba); // sin atacantes legales: fin de turno
  });

  it('battle difficulty tiers: level <= 3 attacks into a stronger monster; level >= 7 declines', () => {
    // nivel 3: agresión tonta (ai.cpp:694-695)
    setAiLevelProvider(() => 3);
    const a = newDuel(Game.Yugi, Game.Kaiba);
    a.phase = 'Battle';
    a.openingTurn = false; // fixture Battle forzado (duel.cpp:3387)
    const a1 = a.players.get(Game.Yugi)!;
    const a2 = a.players.get(Game.Kaiba)!;
    a1.hand = [];
    a1.field = [fieldCard(171, Game.Yugi)]; // 700
    a2.hand = [];
    a2.field = [fieldCard(77, Game.Kaiba)]; // 1700: desfavorable
    applyAIAction(a, Game.Yugi);
    expect(a1.field.length).toBe(0); // destruido en el intercambio
    expect(a1.lp).toBe(8000 - 1000);

    // nivel 7: solo favorable/directo (ai.cpp:696-697)
    setAiLevelProvider(() => 7);
    const b = newDuel(Game.Yugi, Game.Kaiba);
    b.phase = 'Battle';
    b.openingTurn = false; // fixture Battle forzado (duel.cpp:3387)
    const b1 = b.players.get(Game.Yugi)!;
    const b2 = b.players.get(Game.Kaiba)!;
    b1.hand = [];
    b1.field = [fieldCard(171, Game.Yugi)];
    b2.hand = [];
    b2.field = [fieldCard(77, Game.Kaiba)];
    applyAIAction(b, Game.Yugi);
    expect(b1.field.length).toBe(1);
    expect(b1.field[0].attacked).toBe(false);
    expect(b1.lp).toBe(8000);
    expect(b.turnPlayer).toBe(Game.Kaiba); // y termina el turno sin atacar
  });

  it('activates Mirror Force from an attack window when the attacker side threatens (ai.cpp:842-854)', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    d.turnPlayer = Game.Kaiba; // Kaiba ataca
    const p1 = d.players.get(Game.Yugi)!; // dueño de la ventana (defensor)
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi)]; // defensor
    p1.st = [stSetCard(1056, Game.Yugi)]; // Fuerza de espejo seteada
    p2.hand = [];
    p2.field = [fieldCard(77, Game.Kaiba)]; // atacante 1700
    expect(attack(d, 77, 61)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p2.field.length).toBe(0); // el atacante fue destruido
    expect(p1.grave).toContain(1056);
    expect(p2.lp).toBe(8000); // sin daño de batalla
  });

  it('difficulty level <= 3: summons the first no-tribute monster and never tributes', () => {
    setAiLevelProvider(() => 3);
    const { d, p1 } = main1Duel();
    p1.hand = [handCard(123, Game.Yugi), handCard(171, Game.Yugi)]; // 123 PRIMERO (lv5 con tributo)
    p1.field = [fieldCard(61, Game.Yugi)]; // cuerpo disponible por si tributara
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.some((c) => c.id === 123)).toBe(true); // jamás tributa en nivel <= 3
    expect(p1.field.some((c) => c.id === 171)).toBe(true); // la primera sin tributo
    expect(p1.grave.length).toBe(0); // nada fue tributado
  });

  it('self windows always activate, even at level 1 (ai.cpp:739-748)', () => {
    setAiLevelProvider(() => 1);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(47, Game.Yugi)]; // Sangan (OnDestroyedSelf)
    p2.hand = [];
    p2.field = [fieldCard(77, Game.Kaiba)]; // 1700 destruye a Sangan 1000
    expect(attack(d, 77, 47)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba); // el dueño (Yugi) responde
    expect(d.window).toBeUndefined();
    expect(d.log.some((l) => l.includes('activates'))).toBe(true);
  });

  it('activates Mirror Force when the attacker side has no monsters left after its own attack (0x57f090 case 0x420)', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi)];
    p1.st = [stSetCard(1056, Game.Yugi)];
    p2.hand = [];
    p2.field = [fieldCard(77, Game.Kaiba)];
    expect(attack(d, 77, 61)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p1.grave).toContain(1056);
  });

  it('fires Mirror Force by the sum comparison even with two rival bodies', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi)];
    p1.st = [stSetCard(1056, Game.Yugi)];
    p2.hand = [];
    p2.field = [fieldCard(77, Game.Kaiba), fieldCard(47, Game.Kaiba)];
    expect(attack(d, 77, 61)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    // sum_self (attacker side) 2700 < 8000, sum_opp 1300 <= sum_self →
    // the decoded inner OR fires (0x57f090.c:206-209).
    expect(p1.grave).toContain(1056);
  });

  it('activates Spellbinding Circle when the attacker is the rival strongest (0x57f090 case 0x15c)', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi)];
    p1.st = [stSetCard(348, Game.Yugi)];
    p2.hand = [];
    p2.field = [fieldCard(77, Game.Kaiba)]; // atacante = el más fuerte rival
    expect(attack(d, 77, 61)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p1.st.some((c) => c.id === 348 && c.faceUp)).toBe(true); // queda boca arriba
  });

  it('declines Spellbinding Circle when the attacker is not the rival strongest', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi)];
    p1.st = [stSetCard(348, Game.Yugi)];
    p2.hand = [];
    p2.field = [fieldCard(47, Game.Kaiba), fieldCard(77, Game.Kaiba)];
    expect(attack(d, 47, 61)).toBe(true); // 1000 < rivalBest 1700
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    expect(p1.st.some((c) => c.id === 348)).toBe(true);
  });

  it('activates Two-Pronged when the rival beats my best ATK/DEF (0x57f090 case 0x3ed)', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi), fieldCard(63, Game.Yugi)];
    p1.st = [stSetCard(1005, Game.Yugi)];
    p2.hand = [];
    p2.field = [fieldCard(77, Game.Kaiba)]; // 1700 > best own stat
    expect(attack(d, 77, 61)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(p1.grave).toContain(1005);
    expect(p1.field.length).toBe(0); // dos propios sacrificados
  });

  it('declines Two-Pronged when no face-up rival monster beats my best stat', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi), fieldCard(63, Game.Yugi)];
    p1.st = [stSetCard(1005, Game.Yugi)];
    p2.hand = [];
    p2.field = [fieldCard(47, Game.Kaiba)]; // 1000 <= best own stat
    expect(attack(d, 47, 61)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    expect(p1.st.some((c) => c.id === 1005)).toBe(true); // no activada
    expect(p1.field.length).toBe(2);
  });

  it('activates Reinforcements when +500 flips the battle, with choice = 1 + zone (ai.cpp:793-812)', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    d.turnPlayer = Game.Kaiba; // Kaiba ataca
    const p1 = d.players.get(Game.Yugi)!; // dueño de la ventana (defensor)
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [fieldCard(61, Game.Yugi)]; // 1300: el objetivo
    p1.st = [stSetCard(1015, Game.Yugi)]; // Reinforcements seteada
    p2.hand = [];
    p2.field = [fieldCard(77, Game.Kaiba)]; // 1700 → lead = 400 ∈ [0, 500)
    expect(attack(d, 77, 61)).toBe(true);
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(atkOf(p1.field[0])).toBe(1800); // 1300 + 500
    expect(p1.grave).toContain(1015);
    expect(p2.grave).toContain(77); // 1700 < 1800: el atacante pierde
    expect(p2.lp).toBe(8000 - 100);
  });

  it('bounded deterministic full-turn smoke: two complete turns, no infinite loop', () => {
    setAiLevelProvider(() => 5);
    const r1 = runSmokeTurns(2);
    expect(r1.transitions).toBe(2);
    expect(r1.steps).toBeLessThan(500);
    expect(r1.d.turnPlayer).toBe(r1.start); // volvió al jugador que empezó
    const r2 = runSmokeTurns(2);
    expect(r2.steps).toBe(r1.steps);
    expect(r2.log).toEqual(r1.log); // mismo estado → mismas acciones
  });

  it('never touches a human-owned window (T30 contract)', () => {
    setAiLevelProvider(() => 5);
    setAiHumanSeat(Game.Yugi);
    const { d, p1, p2 } = trapHoleWindow(77); // ventana dueña de Yugi (el humano)
    const logLen = d.log.length;
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeDefined(); // intacta
    expect(d.log.length).toBe(logLen); // sin acciones nuevas
    expect(p1.st.length).toBe(1); // la trampa no se gasta
    expect(p2.field.length).toBe(1); // el invocado sobrevive
  });

  it('PRESERVE: advances Draw → Standby → Main1 without a window (old default branch)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    // begin_turn ya aterrizó en Main1; se fuerza Draw para probar el avance de applyAIAction.
    d.phase = 'Draw';
    applyAIAction(d, d.turnPlayer);
    expect(d.phase).toBe('Standby');
    expect(d.window).toBeUndefined();
    applyAIAction(d, d.turnPlayer);
    expect(d.phase).toBe('Main1');
    expect(d.window).toBeUndefined();
  });

  it('gates Dark Hole on no Exodia piece in hand and Sangan/Witch on field (0x580940 case 100)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = main1Duel();
    p2.field.push(fieldCard(61, Game.Kaiba)); // rival >= own (ambos 1)
    p1.hand = [handCard(335, Game.Yugi)];
    p1.field = [fieldCard(47, Game.Yugi)]; // Sangan propio
    applyAIAction(d, Game.Yugi);
    expect(p1.grave).toContain(335); // se activó
    expect(p2.field.length).toBe(0);
  });

  it('does not play Dark Hole while holding an Exodia piece (0x580940 case 100)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = main1Duel();
    p2.field.push(fieldCard(61, Game.Kaiba));
    p1.hand = [handCard(335, Game.Yugi), handCard(16, Game.Yugi)];
    p1.field = [fieldCard(47, Game.Yugi)];
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.some((c) => c.id === 335)).toBe(true); // sigue en mano
    expect(p2.field.length).toBe(1);
  });

  it('activates spells in the original priority order, not hand order (REA FUN_00580940)', () => {
    setAiLevelProvider(() => 5);
    const { d, p1, p2 } = main1Duel();
    p2.field.push(fieldCard(61, Game.Kaiba)); // monstruo rival -> Dark Hole y Pot ambos activables
    // Mano en orden INVERSO a la prioridad del original (Pot 0x3f2 antes que Dark Hole 0x14f).
    p1.hand = [handCard(335, Game.Yugi), handCard(1010, Game.Yugi)];
    applyAIAction(d, Game.Yugi);
    // El original prueba Pot of Greed PRIMERO -> roba 2, Dark Hole queda en mano.
    expect(p1.grave).toContain(1010);
    expect(p1.hand.some((c) => c.id === 335)).toBe(true);
    expect(p1.hand.length).toBe(3); // 2 iniciales -1 Pot +2 robados = 3; Dark Hole sigue en mano
  });
});
