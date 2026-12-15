import { describe, it, expect } from 'vitest';
import uiSrc from '../src/ui.ts?raw';
import duelSrc from '../src/duel.ts?raw';
import {
  newDuel, attack, cardAtk, cardDef, canAttackNow,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

// T34 — paridad de la pantalla de duelo:
// 1) stats efectivos (base + terreno + equip + temp) en campo, base fuera;
// 2) la oferta de ataque replica EXACTAMENTE las entradas de attack().
// El render en canvas no es unit-testable: se afirma vía el accessor que
// ui.ts consume (drawStats / panel de detalle / condiciones de ataque).

const BASE_ID = 61; // Celtic Guardian (atk 1400 / def 1200, ver duel.test.ts)

function fieldMonster(over: Partial<CardInstance> = {}): CardInstance {
  return {
    id: BASE_ID,
    owner: Game.Yugi,
    zone: 'field',
    position: 'attack',
    faceUp: true,
    summoningSick: false,
    attacked: false,
    ...over,
  };
}

describe('T34 UI parity — duel screen', () => {
  it('cardAtk/cardDef expose effective stats for on-field monsters', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const base = lookupCard(BASE_ID)!;
    expect(base).not.toBeNull();
    const card = fieldMonster({ summoningSick: true });
    p1.field.push(card);

    // Sin bonus: los stats base.
    expect(cardAtk(d, card)).toBe(base.atk);
    expect(cardDef(d, card)).toBe(base.def);

    // +500 temp → base + 500.
    card.tempAtk = 500;
    expect(cardAtk(d, card)).toBe(base.atk + 500);

    // equip (+300) y terreno (+100) se acumulan sobre lo anterior.
    card.equipAtk = 300;
    card.terrainAtk = 100;
    expect(cardAtk(d, card)).toBe(base.atk + 900);

    // DEF con temp +200, equip +50, terreno +25.
    card.tempDef = 200;
    card.equipDef = 50;
    card.terrainDef = 25;
    expect(cardDef(d, card)).toBe(base.def + 275);
  });

  it('cardAtk/cardDef keep base catalog values off the field', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const base = lookupCard(BASE_ID)!;

    // Mano: bonuses colgados no aplican (sin modificadores fuera de campo).
    const inHand = fieldMonster({ zone: 'hand', summoningSick: true, tempAtk: 500, equipAtk: 300 });
    p1.hand.push(inHand);
    expect(cardAtk(d, inHand)).toBe(base.atk);

    // Cementerio: idem.
    const inGrave = fieldMonster({ zone: 'grave', tempDef: 400, terrainDef: 100 });
    expect(cardDef(d, inGrave)).toBe(base.def);
  });

  it('canAttackNow stays in lockstep with attack() (drift guard)', () => {
    // (a) Monstruo invocado EN ESTE TURNO (summoningSick true): el motor lo
    // acepta (duel.cpp:3403 solo mira attacked), así que el predicado TAMBIÉN.
    // Éste es el caso que la UI vieja rechazaba a mano con su gate.
    const a = newDuel(Game.Yugi, Game.Kaiba);
    a.phase = 'Battle';
    a.openingTurn = false;
    const pa = a.players.get(Game.Yugi)!;
    const summoned = fieldMonster({ summoningSick: true });
    pa.field.push(summoned);
    expect(canAttackNow(a, summoned)).toBe(true);
    expect(attack(a, summoned.id)).toBe(true);
    expect(summoned.attacked).toBe(true);

    // (b) Turno 1 (openingTurn): el motor rechaza (duel.cpp:3387) → predicado
    // también. La UI no debe ofrecer el ataque.
    const b = newDuel(Game.Yugi, Game.Kaiba); // openingTurn: true por defecto
    b.phase = 'Battle';
    const pb = b.players.get(Game.Yugi)!;
    const turnOne = fieldMonster();
    pb.field.push(turnOne);
    expect(canAttackNow(b, turnOne)).toBe(false);
    expect(attack(b, turnOne.id)).toBe(false);

    // (c) Ya atacó este turno → ambos rechazan.
    const c = newDuel(Game.Yugi, Game.Kaiba);
    c.phase = 'Battle';
    c.openingTurn = false;
    const pc = c.players.get(Game.Yugi)!;
    const done = fieldMonster({ attacked: true });
    pc.field.push(done);
    expect(canAttackNow(c, done)).toBe(false);
    expect(attack(c, done.id)).toBe(false);
  });

  it('the duel screen consumes the shared accessors (wiring)', () => {
    // El canvas no es unit-testable: se pinea que ui.ts consume el accessor
    // compartido en vez de duplicar la acumulación o el gate de summoningSick.
    const src = uiSrc;
    expect(src).toMatch(/cardAtk\(/);
    expect(src).toMatch(/cardDef\(/);
    expect(src).toMatch(/canAttackNow\(/);
    // Las condiciones viejas de oferta de ataque ya no gatean summoningSick.
    expect(src).not.toMatch(/!attacker\.summoningSick/);
  });

  it('field ATK/DEF use the white duel_fontm sheet, not the cyan/red ones', () => {
    // Android DuelActivity.kt:1338-1350 usa duel_fontm (blanco) para TODOS los
    // dígitos de campo; _b/_r se reservan para valores modificados.
    const drawStats = uiSrc.slice(
      uiSrc.indexOf('function drawStats('),
      uiSrc.indexOf('// Mini sprite 50x72'),
    );
    expect(drawStats).toContain('chrome/font_duel_fontm.png');
    expect(drawStats).not.toContain('chrome/font_duel_fontm_b.png');
    expect(drawStats).not.toContain('chrome/font_duel_fontm_r.png');
  });

  it('detail panel: scrollbar uses only the 16px track, stats use Spanish words', () => {
    // Android FrameMapper.kt:168-184 + DuelActivity.kt:1326-1331: el sheet
    // scroll_bar.bmp es 48x162; las columnas 16..47 son flechas de diálogos
    // y NUNCA van en el panel, sólo la pista de piedra x0..15.
    const panel = uiSrc.slice(
      uiSrc.indexOf('function drawDetailPanel('),
      uiSrc.indexOf('function wrapText('),
    );
    expect(panel).toMatch(/const trackW = Math\.min\(16,/);
    expect(panel).toMatch(/drawImage\(track, 0, 0, trackW,/);
    expect(panel).toContain('ATAQUE');
    expect(panel).toContain('DEFENSA');
  });

  it('LP digits use the same vertical scale as the painted canisters', () => {
    // FrameMapper.kt:186-223 da Y2P=26 / Y1P=563 en el marco 800x600; ui.ts
    // dibuja en 1280x720, así que el top DEBE pasar por SY (antes no, y los
    // dígitos de abajo quedaban dentro del panel de detalle).
    const lp = uiSrc.slice(uiSrc.indexOf('function drawLp('), uiSrc.indexOf('function drawCrystal('));
    expect(lp).toContain('const topS = SY(top)');
  });

  it('CutIn summon art uses the per-game bust (Android CutInArt.summon)', () => {
    // CutInPresenter.kt:527-532: Yugi -> shoukan_1s, Joey -> summon/reaction11,
    // Kaiba -> ninguno (su summon.txt no trae busto). El gradiente shoukan_0
    // no es el retrato del original.
    expect(duelSrc).toContain("bust_up/shoukan/shoukan_1s.png");
    expect(duelSrc).toContain("bust_up/summon/reaction11.png");
    expect(duelSrc).not.toContain("bust_up/shoukan_0_.png");
  });

  it('life orb: liquid behind the crystal alpha mask, water scrolls every 110ms', () => {
    // LifeOrbView.kt:187-220 + 242-264: recorte por alpha<200, textura
    // lp_water desplazada 2px por paso de 110ms (24 pasos), no un degradado.
    const orb = uiSrc.slice(uiSrc.indexOf('function drawCrystal('), uiSrc.indexOf('// Glifos de fuente bitmap'));
    expect(orb).toContain('chrome/life_lp_water.png');
    expect(orb).toContain('crystalMask(crystal)');
    expect(orb).toMatch(/performance\.now\(\) \/ 110/);
  });

  it('detail name baseline clears the art divider at y=362', () => {
    // frameLayout(DETAIL_NAME_TOP=368) es la CAJA en Android; ui.ts usa 368
    // como baseline de fillText, así que los glifos subían a ~355 y cortaban
    // con la línea de detail.bmp en y=362. La baseline debe ir a ~380.
    const panel = uiSrc.slice(
      uiSrc.indexOf('function drawDetailPanel('),
      uiSrc.indexOf('function wrapText('),
    );
    expect(panel).toMatch(/wrapText\(ctx, name, SX\(6\), SY\(38[0-9]\)/);
    // Un nombre de dos líneas (p. ej. Zombyra) no debe pisar la descripción.
    expect(panel).toMatch(/wrapText\(ctx, desc, SX\(6\), SY\(4[2-9][0-9]\)/);
  });

  it('bitmap glyphs sample the sheet at native cell width (7/6), not scaled', () => {
    // font_duel_fontm es 77x10 = 11 celdas de 7px; fonts es 66x8 = 11 de 6.
    // Usar SS(7) como paso de source leía celdas corridas y los números del
    // campo salían ilegibles.
    const helper = uiSrc.slice(
      uiSrc.indexOf('function drawGlyphRow('),
      uiSrc.indexOf('function drawStats('),
    );
    expect(helper).toMatch(/d \* cellW/);
    const stats = uiSrc.slice(
      uiSrc.indexOf('function drawStats('),
      uiSrc.indexOf('// Mini sprite 50x72'),
    );
    expect(stats).toMatch(/drawGlyphRow\(ui, sheet, String\(atk\), cx, top, 7, 10, SS\(7\), SS\(12\)/);
  });

  it('empty piles draw no chassis or shadow, only the count (DuelView.kt:1219-1238)', () => {
    const pile = uiSrc.slice(uiSrc.indexOf('function drawPile('), uiSrc.indexOf('function drawDetailPanel('));
    expect(pile).toMatch(/if \(count > 0\) \{[\s\S]*?if \(shadow\)/);
  });

  it('a tribute summon/set opening the original prompt plays the ikenie cue', () => {
    const impl = uiSrc.slice(
      uiSrc.indexOf('function applyCardAction('),
      uiSrc.indexOf('/** Dibujo del popup'),
    );
    expect(impl).toMatch(/tributesFor\(/);
    expect(impl).toMatch(/playClip\('ikenie'/);
  });

  it('rejected actions play the original unable cue (DuelActivity.onIllegal)', () => {
    const impl = uiSrc.slice(
      uiSrc.indexOf('function applyCardAction('),
      uiSrc.indexOf('/** Dibujo del popup'),
    );
    expect(impl).toMatch(/rejectAction\(ui\)/);
    const reject = uiSrc.slice(
      uiSrc.indexOf('function rejectAction('),
      uiSrc.indexOf('function applyCardAction('),
    );
    expect(reject).toMatch(/playClip\('unable'/);
    const clicks = uiSrc.slice(uiSrc.indexOf('export function handleClick('));
    expect(clicks).toMatch(/if \(!runHumanAction\(ui, \{ kind: 'attack'/);
    expect(clicks).toMatch(/rejectAction\(ui\)/);
  });

  it('the duel cursor is native art chosen from the same actions as the popup', () => {
    // cursor_s.txt: base cursor01 (7,14); action cursors (7,30). The
    // "¡Ataque!" bubble of 06-04-17 t=71.0 is cursor_s_atk on target selection.
    const cur = uiSrc.slice(
      uiSrc.indexOf('function drawDuelCursor('),
      uiSrc.indexOf('// --- Interacción'),
    );
    expect(cur).toMatch(/duelCursorFor\(/);
    expect(cur).toMatch(/cardActions\(duel, human, ctx\)/);
    expect(cur).toMatch(/selectedCardId !== null/);
    expect(cur).toMatch(/phase === 'Battle'/);
    expect(cur).toMatch(/SS\(cur\.hx\)/);
    expect(cur).toMatch(/SS\(cur\.hy\)/);
    expect(uiSrc).toMatch(/canvas\.style\.cursor = 'none'/);
    expect(uiSrc).toMatch(/screen !== 'duel'.*canvas\.style\.cursor = ''/);
  });
});
