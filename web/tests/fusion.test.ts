import { describe, it, expect } from 'vitest';
import {
  newDuel, fusionSummon, fusionOptions, activateHandSpell, continuousActive, FusionTable,
  type CardInstance, type Phase,
} from '../src/duel';
import { Game } from '../src/catalog';
import { getDeck } from '../src/content';

// Real master-catalog ids (fusion.cpp / generated content).
const POLY = 1003;              // Polymerization
const METAL_DRAGON = 408;       // fusion monster
const STEEL_OGRE = 556;         // Steel Ogre Grotto #1
const LESSER_DRAGON = 560;      // Lesser Dragon
const TWIN_HEAD_THUNDER = 612;  // <= 424 + 424 (same id twice is real)
const THUNDER_DRAGON = 424;
const BLUE_EYES_ULT = 379;      // <= 0 + 0 + 0 (id 0 IS a card)
const BLUE_EYES = 0;
const FILLER = 9;               // monster that matches no recipe
const CHAIN_ENERGY = 1078;
const TORRENTIAL = 1425;        // OnSummon, not trap-hole-like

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

function snapshot(p: { hand: unknown[]; field: unknown[]; grave: number[]; fusionDeck: number[]; lp: number }) {
  return { hand: p.hand.length, field: p.field.length, grave: [...p.grave], fusionDeck: [...p.fusionDeck], lp: p.lp };
}

/** Duelo en Main1 con mano/campo/mazo de fusión controlados (turnPlayer = Yugi). */
function fusionDuel(opts: { hand?: number[]; field?: number[]; fusion?: number[]; phase?: Phase } = {}) {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand = (opts.hand ?? []).map((id) => handCard(id, Game.Yugi));
  p1.field = (opts.field ?? []).map((id) => fieldCard(id, Game.Yugi));
  p1.fusionDeck = opts.fusion ?? [METAL_DRAGON];
  if (opts.phase) d.phase = opts.phase;
  return { d, p1, p2 };
}

/** Las dos cartas de mano estándar: Steel Ogre (índice 1) + Lesser Dragon (índice 2). */
function handRefs(): { fromField: boolean; index: number }[] {
  return [
    { fromField: false, index: 1 },
    { fromField: false, index: 2 },
  ];
}

describe('fusion summon T26', () => {
  it('FusionTable.builtin holds the 55 measured recipes (52 two-material + 3 three-material)', () => {
    // fusion.cpp:14-77 — los 55 ids SON la spec (tabla A + tabla B).
    const table = FusionTable.builtin();
    expect(table.size()).toBe(55);
    const two = table.recipes().filter((r) => r.materials.length === 2).length;
    const three = table.recipes().filter((r) => r.materials.length === 3).length;
    expect(two).toBe(52);
    expect(three).toBe(3);
  });

  it('find matches the recipe multiset: order-insensitive, multiplicity-sensitive, null for unknown', () => {
    const table = FusionTable.builtin();
    const r = table.find(METAL_DRAGON, [STEEL_OGRE, LESSER_DRAGON]);
    expect(r).not.toBeNull();
    expect(r!.result).toBe(METAL_DRAGON);
    expect(r!.materials).toEqual([STEEL_OGRE, LESSER_DRAGON]);
    // Una fusión es un conjunto: el orden de los ingredientes no importa.
    expect(table.find(METAL_DRAGON, [LESSER_DRAGON, STEEL_OGRE])).not.toBeNull();
    expect(table.find(METAL_DRAGON, [STEEL_OGRE, STEEL_OGRE])).toBeNull();
    expect(table.find(METAL_DRAGON, [])).toBeNull();
    expect(table.find(9999, [STEEL_OGRE, LESSER_DRAGON])).toBeNull();
    // 612 <= 424 + 424: el MISMO id dos veces es una receta real (fusion.cpp:60).
    expect(table.find(TWIN_HEAD_THUNDER, [THUNDER_DRAGON, THUNDER_DRAGON])).not.toBeNull();
    expect(table.find(TWIN_HEAD_THUNDER, [THUNDER_DRAGON])).toBeNull();
    expect(table.find(TWIN_HEAD_THUNDER, [THUNDER_DRAGON, THUNDER_DRAGON, THUNDER_DRAGON])).toBeNull();
    // Id 0 es una carta real: 379 <= tres Blue-Eyes (fusion.cpp:75).
    expect(table.find(BLUE_EYES_ULT, [BLUE_EYES, BLUE_EYES, BLUE_EYES])!.materials.length).toBe(3);
    expect(table.find(BLUE_EYES_ULT, [BLUE_EYES, BLUE_EYES])).toBeNull();
  });

  it("newDuel installs each player's fusion deck from the deck data (set_fusion_deck, duel.cpp:3347)", () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    expect(d.players.get(Game.Yugi)!.fusionDeck).toEqual(getDeck(Game.Yugi).fusion);
    expect(d.players.get(Game.Kaiba)!.fusionDeck).toEqual(getDeck(Game.Kaiba).fusion);
    // Comportamiento previo preservado: el mazo principal reparte 5 cartas.
    expect(d.players.get(Game.Yugi)!.hand.length).toBe(5);
  });

  it('fusion_options lists a performable fusion with Polymerization and both materials in hand', () => {
    const { d } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    const options = fusionOptions(d, Game.Yugi);
    expect(options.length).toBe(1);
    expect(options[0].result).toBe(METAL_DRAGON);
    expect(options[0].count).toBe(2);
    // Los refs apuntan a las cartas de mano que pagarían la receta.
    expect(options[0].materials).toEqual([
      { fromField: false, index: 1 },
      { fromField: false, index: 2 },
    ]);
  });

  it('fusion_options omits the fusion when a material is missing, Polymerization is absent, or the result is not in the fusion deck', () => {
    const noPoly = fusionDuel({ hand: [STEEL_OGRE, LESSER_DRAGON] });
    expect(fusionOptions(noPoly.d, Game.Yugi)).toEqual([]);
    const noMat = fusionDuel({ hand: [POLY, STEEL_OGRE] });
    expect(fusionOptions(noMat.d, Game.Yugi)).toEqual([]);
    const noTarget = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON], fusion: [] });
    expect(fusionOptions(noTarget.d, Game.Yugi)).toEqual([]);
  });

  it('fusion_options is empty outside Main1/Main2, while a window is open, or for a non-turn player', () => {
    const battle = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON], phase: 'Battle' });
    expect(fusionOptions(battle.d, Game.Yugi)).toEqual([]);
    const w = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    w.d.window = { kind: 'summon', player: Game.Kaiba, cardId: METAL_DRAGON, owner: Game.Kaiba };
    expect(fusionOptions(w.d, Game.Yugi)).toEqual([]);
    const opp = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    expect(fusionOptions(opp.d, Game.Kaiba)).toEqual([]);
  });

  it('fusion_options prefers hand copies and needs a free zone (full field: hand-only empty, field material listed)', () => {
    // Política S21.5: copia de mano primero — el cuerpo en el campo no se gasta.
    const pref = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON], field: [STEEL_OGRE] });
    const o = fusionOptions(pref.d, Game.Yugi)[0];
    expect(o.materials[0]).toEqual({ fromField: false, index: 1 });
    // Campo lleno + materiales solo de mano → ninguna zona libre → vacío.
    const full = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON], field: [FILLER, FILLER, FILLER, FILLER, FILLER] });
    expect(fusionOptions(full.d, Game.Yugi)).toEqual([]);
    // Campo lleno pero UN cuerpo ES el material → su zona se libera → listado.
    const fullMat = fusionDuel({ hand: [POLY, LESSER_DRAGON], field: [STEEL_OGRE, FILLER, FILLER, FILLER, FILLER] });
    const o2 = fusionOptions(fullMat.d, Game.Yugi);
    expect(o2.length).toBe(1);
    expect(o2[0].materials[0]).toEqual({ fromField: true, index: 0 });
    expect(o2[0].materials[1]).toEqual({ fromField: false, index: 1 });
  });

  it('fusion_options returns one row per fusion deck candidate, in fusion deck order', () => {
    const { d } = fusionDuel({
      hand: [POLY, STEEL_OGRE, LESSER_DRAGON, THUNDER_DRAGON, THUNDER_DRAGON],
      fusion: [METAL_DRAGON, TWIN_HEAD_THUNDER],
    });
    const opts = fusionOptions(d, Game.Yugi);
    expect(opts.map((o) => o.result)).toEqual([METAL_DRAGON, TWIN_HEAD_THUNDER]);
    expect(opts[1].count).toBe(2);
  });

  it('emits the vortex FX carrying the consumed material ids', () => {
    const { d } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    expect(fusionSummon(d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(true);
    const fx = (d.fxEvents ?? []).find((e) => e.kind === 'FusionFx');
    expect(fx).toBeDefined();
    expect(fx!.materials).toEqual([STEEL_OGRE, LESSER_DRAGON]);
  });

  it('emits the original two fusion cues in order: fusion1 at start, fusion2 at the result', () => {
    const { d } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    expect(fusionSummon(d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(true);
    const kinds = (d.fxEvents ?? []).map((e) => e.kind);
    const start = kinds.indexOf('Fusion');
    const result = kinds.indexOf('SpecialSummon');
    expect(start).toBeGreaterThanOrEqual(0);
    expect(result).toBeGreaterThan(start);
  });

  it('fusion_summon succeeds: result on field, materials + Polymerization to grave, fusion deck spent, log line', () => {
    const { d, p1 } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    const ok = fusionSummon(d, Game.Yugi, METAL_DRAGON, handRefs());
    expect(ok).toBe(true);
    // Resultado: cara arriba, ataque, invocación especial, primera zona libre.
    expect(p1.field.length).toBe(1);
    const summoned = p1.field[0];
    expect(summoned.id).toBe(METAL_DRAGON);
    expect(summoned.faceUp).toBe(true);
    expect(summoned.position).toBe('attack');
    expect(summoned.specialSummoned).toBe(true);
    expect(summoned.summonedThisTurn).toBe(true);
    // Tres cartas salieron de la mano: el hechizo + los dos ingredientes.
    expect(p1.hand.length).toBe(0);
    // Borrado en índice descendente (duel.cpp:3522-3530).
    expect(p1.grave).toEqual([LESSER_DRAGON, STEEL_OGRE, POLY]);
    // El mazo de fusión es un suministro, no una copia.
    expect(p1.fusionDeck).toEqual([]);
    expect(d.log.some((l) => l.includes('Fusion Summon'))).toBe(true);
  });

  it('fusion_summon takes materials from hand and field; the field material leaves and the result takes the freed zone', () => {
    const { d, p1 } = fusionDuel({ hand: [POLY, LESSER_DRAGON], field: [STEEL_OGRE] });
    const ok = fusionSummon(d, Game.Yugi, METAL_DRAGON, [
      { fromField: true, index: 0 },
      { fromField: false, index: 1 },
    ]);
    expect(ok).toBe(true);
    expect(p1.field.length).toBe(1);
    expect(p1.field[0].id).toBe(METAL_DRAGON);
    expect(p1.hand.length).toBe(0);
    // Materiales de campo primero (orden de los refs), luego la mano en índice descendente.
    expect(p1.grave).toEqual([STEEL_OGRE, LESSER_DRAGON, POLY]);
    expect(p1.fusionDeck).toEqual([]);
  });

  it("a controlled (non-owner) field material goes to its owner's grave (duel.cpp:3515-3516)", () => {
    const { d, p1, p2 } = fusionDuel({ hand: [POLY, LESSER_DRAGON] });
    p1.field.push({ ...fieldCard(STEEL_OGRE, Game.Yugi), originalOwner: Game.Kaiba });
    const ok = fusionSummon(d, Game.Yugi, METAL_DRAGON, [
      { fromField: true, index: 0 },
      { fromField: false, index: 1 },
    ]);
    expect(ok).toBe(true);
    expect(p2.grave).toEqual([STEEL_OGRE]);
    expect(p1.grave).toEqual([LESSER_DRAGON, POLY]);
  });

  it('fusion_summon handles a three-material recipe (Blue-Eyes Ultimate <= three Blue-Eyes, id 0 is a real card)', () => {
    const { d, p1 } = fusionDuel({ hand: [POLY, BLUE_EYES, BLUE_EYES, BLUE_EYES], fusion: [BLUE_EYES_ULT] });
    const opt = fusionOptions(d, Game.Yugi)[0];
    expect(opt.count).toBe(3);
    expect(fusionSummon(d, Game.Yugi, BLUE_EYES_ULT, opt.materials)).toBe(true);
    expect(p1.field[0].id).toBe(BLUE_EYES_ULT);
    expect(p1.hand.length).toBe(0);
    expect(p1.grave.length).toBe(4);
    expect(p1.fusionDeck).toEqual([]);
  });

  it('fusion_summon refuses without Polymerization, with missing materials, or without the result — state untouched', () => {
    // Sin Polymerization (refs válidos: solo falta el hechizo).
    const a = fusionDuel({ hand: [STEEL_OGRE, LESSER_DRAGON] });
    const snapA = snapshot(a.p1);
    expect(fusionSummon(a.d, Game.Yugi, METAL_DRAGON, [
      { fromField: false, index: 0 },
      { fromField: false, index: 1 },
    ])).toBe(false);
    expect(snapshot(a.p1)).toEqual(snapA);
    // Sin materiales (lista vacía tampoco es una receta).
    const e = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    const snapE = snapshot(e.p1);
    expect(fusionSummon(e.d, Game.Yugi, METAL_DRAGON, [])).toBe(false);
    expect(snapshot(e.p1)).toEqual(snapE);
    // Los materiales no coinciden con la receta.
    const b = fusionDuel({ hand: [POLY, STEEL_OGRE, FILLER] });
    const snapB = snapshot(b.p1);
    expect(fusionSummon(b.d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(false);
    expect(snapshot(b.p1)).toEqual(snapB);
    // El resultado no está en el mazo de fusión.
    const c = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON], fusion: [] });
    const snapC = snapshot(c.p1);
    expect(fusionSummon(c.d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(false);
    expect(snapshot(c.p1)).toEqual(snapC);
  });

  it('fusion_summon refuses outside main phases, with a window open, for a non-turn player, and on a full field with hand-only materials', () => {
    const mk = () => fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    const battle = mk();
    battle.d.phase = 'Battle';
    expect(fusionSummon(battle.d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(false);
    const w = mk();
    w.d.window = { kind: 'summon', player: Game.Kaiba, cardId: METAL_DRAGON, owner: Game.Kaiba };
    expect(fusionSummon(w.d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(false);
    const opp = mk();
    expect(fusionSummon(opp.d, Game.Kaiba, METAL_DRAGON, handRefs())).toBe(false);
    // Campo lleno + materiales solo de mano → ZoneFull, nada se consume.
    const full = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON], field: [FILLER, FILLER, FILLER, FILLER, FILLER] });
    const snap = snapshot(full.p1);
    expect(fusionSummon(full.d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(false);
    expect(snapshot(full.p1)).toEqual(snap);
    // Campo lleno PERO un material está en el campo → su zona se libera → legal.
    const fullMat = fusionDuel({ hand: [POLY, LESSER_DRAGON], field: [STEEL_OGRE, FILLER, FILLER, FILLER, FILLER] });
    expect(fusionSummon(fullMat.d, Game.Yugi, METAL_DRAGON, [
      { fromField: true, index: 0 },
      { fromField: false, index: 1 },
    ])).toBe(true);
    expect(fullMat.p1.field.length).toBe(5);
    expect(fullMat.p1.field[0].id).toBe(METAL_DRAGON);
  });

  it('fusion_summon rejects the same physical card twice (dup hand index / dup field zone / out of range)', () => {
    const h = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    expect(fusionSummon(h.d, Game.Yugi, METAL_DRAGON, [
      { fromField: false, index: 1 },
      { fromField: false, index: 1 },
    ])).toBe(false);
    expect(h.p1.hand.length).toBe(3); // intacto
    const f = fusionDuel({ hand: [POLY, LESSER_DRAGON], field: [STEEL_OGRE] });
    expect(fusionSummon(f.d, Game.Yugi, METAL_DRAGON, [
      { fromField: true, index: 0 },
      { fromField: true, index: 0 },
    ])).toBe(false);
    expect(f.p1.field.length).toBe(1);
    const o = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    expect(fusionSummon(o.d, Game.Yugi, METAL_DRAGON, [
      { fromField: false, index: 1 },
      { fromField: false, index: 99 },
    ])).toBe(false);
    const e = fusionDuel({ hand: [POLY, LESSER_DRAGON], field: [] });
    expect(fusionSummon(e.d, Game.Yugi, METAL_DRAGON, [
      { fromField: true, index: 0 },
      { fromField: false, index: 1 },
    ])).toBe(false);
  });

  it('fusion does not pay Chain Energy (not one of the 8 pay_hand_play_cost sites) — LP unchanged even at 500', () => {
    const { d, p1 } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    p1.st.push(stFaceUpCard(CHAIN_ENERGY, Game.Yugi));
    expect(continuousActive(d, 'ChainEnergy')).toBe(true);
    p1.lp = 500; // un pago rechazaría la acción; la fusión no paga.
    expect(fusionSummon(d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(true);
    expect(p1.lp).toBe(500);
  });

  it('Polymerization is not activated as a normal spell; fusionSummon is the action that consumes it', () => {
    const { d, p1 } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    expect(activateHandSpell(d, Game.Yugi, POLY)).toBe(false);
    expect(p1.hand.length).toBe(3); // intacto
    expect(fusionSummon(d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(true);
    expect(p1.grave).toContain(POLY);
  });

  it("fusion_summon opens the opponent's OnSummon window (duel.cpp:3545)", () => {
    const { d, p2 } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    p2.st.push(stSetCard(TORRENTIAL, Game.Kaiba)); // OnSummon, no trap-hole-like
    expect(fusionSummon(d, Game.Yugi, METAL_DRAGON, handRefs())).toBe(true);
    expect(d.window).toBeDefined();
    expect(d.window!.owner).toBe(Game.Kaiba);
  });

  it('an option returned by fusion_options is directly usable by fusion_summon', () => {
    const { d, p1 } = fusionDuel({ hand: [POLY, STEEL_OGRE, LESSER_DRAGON] });
    const opt = fusionOptions(d, Game.Yugi)[0];
    expect(fusionSummon(d, Game.Yugi, opt.result, opt.materials)).toBe(true);
    expect(p1.field[0].id).toBe(METAL_DRAGON);
    expect(p1.fusionDeck).toEqual([]);
  });
});
