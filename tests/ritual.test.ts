import { describe, it, expect } from 'vitest';
import {
  newDuel, activateHandSpell, normalSummon, setMonster, activateSelfTrigger,
  resolveEffect, findRitual, planRitual,
  type CardInstance, type Phase,
} from '../src/duel';
import { effectTable, OpKind } from '../src/effects';
import { Game } from '../src/catalog';

// Real master-catalog ids (rituals.cpp:8-20 / generated content).
const DANCE = 675;          // Commencement Dance -> Performance of Sword (level 6)
const SWORD = 700;
const WAR_LION = 672;       // War-Lion Ritual -> Super War-Lion (level 7)
const WAR_LION_MON = 355;
const BLACK_ILLUSION = 958; // Black Illusion Ritual -> Relinquished (level 1)
const RELINQUISHED = 730;
const BLUE_EYES = 0;        // level 8
const STEEL_OGRE = 556;     // level 5
const LESSER_DRAGON = 560;  // level 4
const BLACKLAND = 9;        // level 4
const POLY = 1003;          // normal spell (not a ritual)
const POT = 1010;           // Pot of Greed, ignition spell (PRESERVE)
const CHAIN_ENERGY = 1078;
const SONIC_BIRD = 1122;    // SearchDeckByKind param 1 (ritual spell)
const SENJU = 1109;         // SearchDeckByKind param 2 (ritual monster)
const TORRENTIAL = 1425;    // OnSummon, not trap-hole-like

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

/** Trampa seteada boca abajo en la fila S/T. */
function stSetCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

/** Carta continua boca arriba en la fila S/T. */
function stFaceUpCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: true, summoningSick: false, attacked: false, setThisTurn: false };
}

function snapshot(p: { hand: CardInstance[]; field: CardInstance[]; grave: number[]; lp: number }, logLen: number) {
  return {
    hand: p.hand.map((c) => c.id),
    field: p.field.map((c) => c.id),
    grave: [...p.grave],
    lp: p.lp,
    logLen,
  };
}

/** Duelo en Main1 con mano/campo/fila S/T controlados (turnPlayer = Yugi). */
function ritualDuel(opts: { hand?: number[]; field?: number[]; st?: number[]; phase?: Phase } = {}) {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand = (opts.hand ?? []).map((id) => handCard(id, Game.Yugi));
  p1.field = (opts.field ?? []).map((id) => fieldCard(id, Game.Yugi));
  for (const id of opts.st ?? []) p1.st.push(stFaceUpCard(id, Game.Yugi));
  if (opts.phase) d.phase = opts.phase;
  return { d, p1, p2 };
}

describe('find_ritual (rituals.cpp:8-29)', () => {
  it('returns the rule for a known ritual spell, null for anything else', () => {
    const r = findRitual(DANCE);
    expect(r).not.toBeNull();
    expect(r).toEqual({ spell: DANCE, monster: SWORD, level: 6 });
    expect(findRitual(WAR_LION)).toEqual({ spell: WAR_LION, monster: WAR_LION_MON, level: 7 });
    expect(findRitual(BLACK_ILLUSION)).toEqual({ spell: BLACK_ILLUSION, monster: RELINQUISHED, level: 1 });
    // Una magia normal no es un ritual; el MONSTRUO ritual tampoco (la tabla
    // indexa por hechizo).
    expect(findRitual(POLY)).toBeNull();
    expect(findRitual(SWORD)).toBeNull();
    expect(findRitual(9999)).toBeNull();
  });

  it('holds the 16 exe rules (table 0x5aa9f0)', () => {
    // Spot-checks de las esquinas de la tabla: 16 filas literales.
    expect(findRitual(673)).toEqual({ spell: 673, monster: 364, level: 6 });
    expect(findRitual(1416)).toEqual({ spell: 1416, monster: 1411, level: 8 });
    expect(findRitual(720)).toEqual({ spell: 720, monster: 721, level: 8 });
    expect(findRitual(958)).toEqual({ spell: 958, monster: 730, level: 1 });
  });
});

describe('plan_ritual (duel.cpp:2619-2713)', () => {
  it('accepts a valid setup (spell + ritual monster in hand + enough Level Stars)', () => {
    const { d } = ritualDuel({ hand: [DANCE, SWORD, BLUE_EYES] });
    const rule = findRitual(DANCE)!;
    const res = planRitual(d, Game.Yugi, rule, 0, 0);
    expect(res.ok).toBe(true);
    if (!res.ok) return;
    expect(res.plan.monsterIndex).toBe(1);
    expect(res.plan.handIndices).toEqual([2]); // Blue-Eyes (8) solo ya cubre el 6
    expect(res.plan.fieldZones).toEqual([]);
  });

  it('auto choice 0 offers the FEWEST monsters, highest Level first, dropping what is not needed', () => {
    // Blue-Eyes (8) solo cubre 6: Lesser Dragon (4) NO se gasta aunque alcance.
    const { d } = ritualDuel({ hand: [DANCE, SWORD, BLUE_EYES, LESSER_DRAGON] });
    const res = planRitual(d, Game.Yugi, findRitual(DANCE)!, 0, 0);
    expect(res.ok).toBe(true);
    if (!res.ok) return;
    expect(res.plan.handIndices).toEqual([2]);
    // Dos materiales insuficientes por separado: hay que ofrecer ambos
    // (Steel Ogre 5 + Lesser Dragon 4 = 9 >= 6) y ninguno sobra.
    const both = ritualDuel({ hand: [DANCE, SWORD, STEEL_OGRE, LESSER_DRAGON] });
    const resBoth = planRitual(both.d, Game.Yugi, findRitual(DANCE)!, 0, 0);
    expect(resBoth.ok).toBe(true);
    if (!resBoth.ok) return;
    expect(resBoth.plan.handIndices).toEqual([2, 3]);
    expect(resBoth.plan.fieldZones).toEqual([]);
  });

  it('offers field monsters and hand monsters per the bitmask choice (bit z = own zone, bit 5+i = hand i)', () => {
    const { d } = ritualDuel({ hand: [DANCE, SWORD, LESSER_DRAGON], field: [STEEL_OGRE] });
    const rule = findRitual(DANCE)!;
    // Campo zona 0 (bit 0) + mano índice 2 (bit 7): 5 + 4 = 9 >= 6.
    const res = planRitual(d, Game.Yugi, rule, 0, 1 + (1 | (1 << 7)));
    expect(res.ok).toBe(true);
    if (!res.ok) return;
    expect(res.plan.fieldZones).toEqual([0]);
    expect(res.plan.handIndices).toEqual([2]);
    // Solo la mano (índice 2, bit 7) no llega a 6 → InvalidTarget.
    const weak = planRitual(d, Game.Yugi, rule, 0, 1 + (1 << 7));
    expect(weak).toEqual({ ok: false, error: 'InvalidTarget' });
  });

  it('refuses: ritual monster not in hand or not enough Level Stars → NoEffect (state untouched)', () => {
    // Sin monstruo ritual en la mano.
    const noMon = ritualDuel({ hand: [DANCE, BLUE_EYES] });
    expect(planRitual(noMon.d, Game.Yugi, findRitual(DANCE)!, 0, 0)).toEqual({ ok: false, error: 'NoEffect' });
    // Materiales insuficientes: Lesser Dragon (4) < 6.
    const weak = ritualDuel({ hand: [DANCE, SWORD, LESSER_DRAGON] });
    expect(planRitual(weak.d, Game.Yugi, findRitual(DANCE)!, 0, 0)).toEqual({ ok: false, error: 'NoEffect' });
    expect(snapshot(weak.p1, weak.d.log.length)).toEqual({
      hand: [DANCE, SWORD, LESSER_DRAGON], field: [], grave: [], lp: 8000, logLen: weak.d.log.length,
    });
  });

  it('refuses a bad bitmask: unknown bits (spell/monster/empty zones are not candidates) and a too-small mask → InvalidTarget', () => {
    const { d } = ritualDuel({ hand: [DANCE, SWORD, LESSER_DRAGON], field: [] });
    const rule = findRitual(DANCE)!;
    // Bit 5 = la propia magia ritual: no es candidato.
    expect(planRitual(d, Game.Yugi, rule, 0, 1 + (1 << 5))).toEqual({ ok: false, error: 'InvalidTarget' });
    // Bit 6 = el propio monstruo ritual: no es candidato.
    expect(planRitual(d, Game.Yugi, rule, 0, 1 + (1 << 6))).toEqual({ ok: false, error: 'InvalidTarget' });
    // Bit lejano desconocido.
    expect(planRitual(d, Game.Yugi, rule, 0, 1 + (1 << 20))).toEqual({ ok: false, error: 'InvalidTarget' });
  });

  it('refuses ZoneFull when the field is full and only hand monsters would be offered', () => {
    const { d } = ritualDuel({
      hand: [DANCE, SWORD, BLUE_EYES],
      field: [BLACKLAND, BLACKLAND, BLACKLAND, BLACKLAND, BLACKLAND],
    });
    // Máscara que elige SOLO Blue-Eyes de mano (bit 7): nada se libera y no hay zona.
    expect(planRitual(d, Game.Yugi, findRitual(DANCE)!, 0, 1 + (1 << 7))).toEqual({ ok: false, error: 'ZoneFull' });
    // Con un material de campo SÍ cabe (su zona se libera).
    const ok = planRitual(d, Game.Yugi, findRitual(DANCE)!, 0, 1 + (1 << 0) + (1 << 7));
    expect(ok.ok).toBe(true);
  });
});

describe('ritual summon path (duel.cpp:2349-2400)', () => {
  it('succeeds: ritual monster on field, spell + hand materials to grave, log lines', () => {
    const { d, p1 } = ritualDuel({ hand: [DANCE, SWORD, BLUE_EYES] });
    expect(activateHandSpell(d, Game.Yugi, DANCE)).toBe(true);
    // Monstruo invocado: cara arriba, ataque, Invocación Especial.
    expect(p1.field.length).toBe(1);
    const summoned = p1.field[0];
    expect(summoned.id).toBe(SWORD);
    expect(summoned.faceUp).toBe(true);
    expect(summoned.position).toBe('attack');
    expect(summoned.specialSummoned).toBe(true);
    expect(summoned.summonedThisTurn).toBe(true);
    expect(summoned.summonedThisTurn === true && summoned.positionChanged === false).toBe(true);
    // Mano vacía: magia + material consumidos; el monstruo NO va al grave.
    expect(p1.hand.length).toBe(0);
    // Índice descendente: material (índice 2) primero, magia (índice 0) al final.
    expect(p1.grave).toEqual([BLUE_EYES, DANCE]);
    expect(d.log.some((l) => l.includes('activates') && l.includes('Baile de graduación'))).toBe(true);
    expect(d.log.some((l) => l.includes('Ritual Summon'))).toBe(true);
  });

  it('takes materials from field and hand; field material leaves its zone and the summoned monster lands', () => {
    const { d, p1 } = ritualDuel({ hand: [DANCE, SWORD, LESSER_DRAGON], field: [STEEL_OGRE] });
    expect(activateHandSpell(d, Game.Yugi, DANCE)).toBe(true);
    expect(p1.field.length).toBe(1);
    expect(p1.field[0].id).toBe(SWORD);
    // Materiales de campo primero, luego la mano en índice descendente.
    expect(p1.grave).toEqual([STEEL_OGRE, LESSER_DRAGON, DANCE]);
    expect(p1.hand.length).toBe(0);
  });

  it("a controlled (non-owner) field material goes to its owner's grave (duel.cpp:2361-2363)", () => {
    const { d, p1, p2 } = ritualDuel({ hand: [DANCE, SWORD, LESSER_DRAGON] });
    p1.field.push({ ...fieldCard(STEEL_OGRE, Game.Yugi), originalOwner: Game.Kaiba });
    expect(activateHandSpell(d, Game.Yugi, DANCE)).toBe(true);
    expect(p2.grave).toEqual([STEEL_OGRE]);
    expect(p1.grave).toEqual([LESSER_DRAGON, DANCE]);
    expect(p1.field[0].id).toBe(SWORD);
  });

  it('recomputes terrain for the ritual-summoned monster (duel.cpp:3349)', () => {
    // Yami (334) gives Spellcaster +200/+200. Relinquished (730) is a Spellcaster ritual.
    const { d, p1 } = ritualDuel({ hand: [BLACK_ILLUSION, RELINQUISHED, LESSER_DRAGON] });
    p1.fieldZone = {
      id: 334, owner: Game.Yugi, zone: 'fieldZone', position: 'defense',
      faceUp: true, summoningSick: false, attacked: false,
    } as any;
    d.activeFieldPlayer = Game.Yugi;
    expect(activateHandSpell(d, Game.Yugi, BLACK_ILLUSION)).toBe(true);
    const summoned = p1.field[0];
    expect(summoned.id).toBe(RELINQUISHED);
    expect(summoned.terrainAtk).toBe(200);
    expect(summoned.terrainDef).toBe(200);
  });

  it('the bitmask choice selects exactly the offered monsters', () => {
    const { d, p1 } = ritualDuel({ hand: [DANCE, SWORD, LESSER_DRAGON], field: [STEEL_OGRE] });
    // Campo zona 0 (bit 0) + mano índice 2 (bit 7).
    expect(activateHandSpell(d, Game.Yugi, DANCE, 1 + (1 | (1 << 7)))).toBe(true);
    expect(p1.field[0].id).toBe(SWORD);
    expect(p1.grave).toEqual([STEEL_OGRE, LESSER_DRAGON, DANCE]);
  });

  it('pays Chain Energy at the ritual site (duel.cpp:2355, one of the 8 pay sites): -500 LP', () => {
    const { d, p1 } = ritualDuel({ hand: [DANCE, SWORD, BLUE_EYES], st: [CHAIN_ENERGY] });
    expect(activateHandSpell(d, Game.Yugi, DANCE)).toBe(true);
    expect(p1.lp).toBe(7500);
    expect(d.log.some((l) => l.includes('pays 500 LP'))).toBe(true);
  });

  it('Chain Energy with 500 LP or less refuses the ritual summon without touching state', () => {
    const { d, p1 } = ritualDuel({ hand: [DANCE, SWORD, BLUE_EYES], st: [CHAIN_ENERGY] });
    p1.lp = 500;
    const snap = snapshot(p1, d.log.length);
    expect(activateHandSpell(d, Game.Yugi, DANCE)).toBe(false);
    expect(snapshot(p1, d.log.length)).toEqual(snap);
    expect(p1.lp).toBe(500);
  });

  it('refuses without the spell in hand, without the ritual monster, or without enough material — state untouched', () => {
    // Sin la magia ritual en la mano.
    const noSpell = ritualDuel({ hand: [SWORD, BLUE_EYES] });
    const snapA = snapshot(noSpell.p1, noSpell.d.log.length);
    expect(activateHandSpell(noSpell.d, Game.Yugi, DANCE)).toBe(false);
    expect(snapshot(noSpell.p1, noSpell.d.log.length)).toEqual(snapA);
    // Con la magia pero sin el monstruo ritual.
    const noMon = ritualDuel({ hand: [DANCE, BLUE_EYES] });
    const snapB = snapshot(noMon.p1, noMon.d.log.length);
    expect(activateHandSpell(noMon.d, Game.Yugi, DANCE)).toBe(false);
    expect(snapshot(noMon.p1, noMon.d.log.length)).toEqual(snapB);
    // Materiales insuficientes.
    const weak = ritualDuel({ hand: [DANCE, SWORD, LESSER_DRAGON] });
    const snapC = snapshot(weak.p1, weak.d.log.length);
    expect(activateHandSpell(weak.d, Game.Yugi, DANCE)).toBe(false);
    expect(snapshot(weak.p1, weak.d.log.length)).toEqual(snapC);
  });

  it('refuses outside main phases, with a window open, and for a non-turn player', () => {
    const mk = () => ritualDuel({ hand: [DANCE, SWORD, BLUE_EYES] });
    const battle = mk();
    battle.d.phase = 'Battle';
    expect(activateHandSpell(battle.d, Game.Yugi, DANCE)).toBe(false);
    const w = mk();
    w.d.window = { kind: 'summon', player: Game.Kaiba, cardId: SWORD, owner: Game.Kaiba };
    expect(activateHandSpell(w.d, Game.Yugi, DANCE)).toBe(false);
    const opp = mk();
    expect(activateHandSpell(opp.d, Game.Kaiba, DANCE)).toBe(false);
  });

  it("opens the opponent's OnSummon window after the ritual summon (duel.cpp:2397)", () => {
    const { d, p2 } = ritualDuel({ hand: [DANCE, SWORD, BLUE_EYES] });
    p2.st.push(stSetCard(TORRENTIAL, Game.Kaiba));
    expect(activateHandSpell(d, Game.Yugi, DANCE)).toBe(true);
    expect(d.window).toBeDefined();
    expect(d.window!.owner).toBe(Game.Kaiba);
  });

  it('a ritual monster cannot be Normal Summoned (duel.cpp:901-902)', () => {
    // Con un cuerpo en campo la invocación normal SERÍA legal sin el bloqueo
    // (nivel 6 → 1 tributo): el bloqueo es lo que la rechaza.
    const { d, p1 } = ritualDuel({ hand: [SWORD], field: [BLACKLAND] });
    expect(normalSummon(d, Game.Yugi, SWORD)).toBe(false);
    expect(p1.hand.length).toBe(1);
    expect(p1.field.length).toBe(1);
    expect(p1.grave).toEqual([]);
  });

  it('PRESERVE: a normal level-4 monster still Normal Summons (touched code path)', () => {
    const { d, p1 } = ritualDuel({ hand: [BLACKLAND] });
    expect(normalSummon(d, Game.Yugi, BLACKLAND)).toBe(true);
    expect(p1.field[0].id).toBe(BLACKLAND);
  });

  it('PRESERVE: a normal ignition spell still activates through activateHandSpell (touched branch)', () => {
    const { d, p1 } = ritualDuel({ hand: [POT] });
    p1.deck = [BLACKLAND, LESSER_DRAGON];
    expect(activateHandSpell(d, Game.Yugi, POT)).toBe(true);
    expect([...p1.hand.map((c) => c.id)].sort((a, b) => a - b)).toEqual([BLACKLAND, LESSER_DRAGON]);
    expect(p1.grave).toEqual([POT]);
  });
});

describe('SearchDeckByKind param 1 = ritual spell (duel.cpp:1920-1930)', () => {
  it('Sonic Bird (param 1) adds the first ritual spell from the deck to the hand', () => {
    const { d, p1 } = ritualDuel({});
    p1.deck = [WAR_LION, DANCE, POLY];
    const fx = effectTable.find(SONIC_BIRD)!;
    expect(fx.ops[0].kind).toBe(OpKind.SearchDeckByKind);
    expect(fx.ops[0].param).toBe(1);
    resolveEffect(d, Game.Yugi, fx, 0, { sourceId: SONIC_BIRD });
    // El tope (final del array web) se busca primero y la magia normal se
    // salta; después la resolución baraja el mazo (duel.ts searchKinds), así
    // que el orden restante no está fijado — solo el contenido.
    expect([...p1.deck].sort((a, b) => a - b)).toEqual([WAR_LION, POLY]);
    expect(p1.hand.map((c) => c.id)).toEqual([DANCE]);
    expect(d.log.some((l) => l.includes('adds') && l.includes('from the Deck'))).toBe(true);
  });

  it('param 1 finds nothing when the deck has no ritual spell: state untouched', () => {
    const { d, p1 } = ritualDuel({});
    p1.deck = [POLY, BLUE_EYES];
    const fx = effectTable.find(SONIC_BIRD)!;
    resolveEffect(d, Game.Yugi, fx, 0, { sourceId: SONIC_BIRD });
    // La búsqueda baraja el mazo aunque no encuentre nada: intacto en CONTENIDO.
    expect([...p1.deck].sort((a, b) => a - b)).toEqual([BLUE_EYES, POLY]);
    expect(p1.hand).toEqual([]);
  });

  it('PRESERVE: Senju (param 2) still searches a ritual MONSTER, never a ritual spell', () => {
    const { d, p1 } = ritualDuel({});
    p1.deck = [SWORD, DANCE];
    const fx = effectTable.find(SENJU)!;
    expect(fx.ops[0].kind).toBe(OpKind.SearchDeckByKind);
    expect(fx.ops[0].param).toBe(2);
    resolveEffect(d, Game.Yugi, fx, 0, { sourceId: SENJU });
    // La magia ritual (arriba) NO califica para param 2: se salta al monstruo.
    expect(p1.hand.map((c) => c.id)).toEqual([SWORD]);
    expect(p1.deck).toEqual([DANCE]);
  });
});

describe('OnSummonedSelf trigger window (duel.cpp:1063-1071 / effects_test.cpp:3176)', () => {
  it('Sonic Bird normal summoned opens a self window and searching the ritual spell resolves it', () => {
    const { d, p1 } = ritualDuel({ hand: [SONIC_BIRD] });
    p1.deck = [WAR_LION, DANCE, POLY];
    expect(normalSummon(d, Game.Yugi, SONIC_BIRD)).toBe(true);
    // La invocación cara arriba encola el self-trigger y abre la ventana.
    expect(d.window?.kind).toBe('self');
    expect(d.selfTriggers).toEqual([{ player: Game.Yugi, cardId: SONIC_BIRD }]);
    expect(activateSelfTrigger(d, Game.Yugi)).toBe(true);
    expect(p1.hand.map((c) => c.id)).toContain(DANCE);
    expect(d.window).toBeUndefined();
    expect(d.selfTriggers).toEqual([]);
  });

  it('Senju normal summoned searches the ritual MONSTER through the same self window', () => {
    const { d, p1 } = ritualDuel({ hand: [SENJU] });
    p1.deck = [SWORD, DANCE];
    expect(normalSummon(d, Game.Yugi, SENJU)).toBe(true);
    expect(d.window?.kind).toBe('self');
    expect(activateSelfTrigger(d, Game.Yugi)).toBe(true);
    expect(p1.hand.map((c) => c.id)).toContain(SWORD);
  });

  it('a SET Sonic Bird is not a summon: no self-trigger, no window', () => {
    const { d } = ritualDuel({ hand: [SONIC_BIRD] });
    expect(setMonster(d, Game.Yugi, SONIC_BIRD)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(d.selfTriggers).toEqual([]);
  });

  it('Light of Intervention forces the set face-up, so Sonic Bird still triggers (duel.cpp:1050-1071)', () => {
    const { d, p1 } = ritualDuel({ hand: [SONIC_BIRD] });
    p1.deck = [WAR_LION, DANCE, POLY];
    p1.st.push(stFaceUpCard(1151, Game.Yugi)); // Light of Intervention
    expect(setMonster(d, Game.Yugi, SONIC_BIRD)).toBe(true);
    expect(d.window?.kind).toBe('self');
    expect(activateSelfTrigger(d, Game.Yugi)).toBe(true);
    expect(p1.hand.map((c) => c.id)).toContain(DANCE);
  });
});
