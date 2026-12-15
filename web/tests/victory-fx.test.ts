import { describe, it, expect } from 'vitest';
import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { VictoryFxTimeline as T, victoryFrame, victoryBubble, VictoryPhase } from '../src/victory-fx';
import { hasRealContent } from './fixtures/real-content';

// Android VictoryFxPresenter / footage 04-22-09.
describe('victory sequence timeline', () => {
  it('holds LETTERING 4.67s then waits for the replay answer', () => {
    expect(victoryFrame(0, false).phase).toBe(VictoryPhase.LETTERING);
    expect(victoryFrame(4669, false).phase).toBe(VictoryPhase.LETTERING);
    expect(victoryFrame(4670, false).phase).toBe(VictoryPhase.REPLAY);
  });

  it('after the answer runs BURST -> PRIZE -> WIPE -> VICTORY -> VANISH -> DONE', () => {
    expect(victoryFrame(0, true).phase).toBe(VictoryPhase.BURST);
    expect(victoryFrame(T.BURST_MS, true).phase).toBe(VictoryPhase.PRIZE);
    expect(victoryFrame(T.BURST_MS + T.PRIZE_MS, true).phase).toBe(VictoryPhase.WIPE);
    expect(victoryFrame(T.BURST_MS + T.PRIZE_MS + T.WIPE_MS, true).phase).toBe(VictoryPhase.VICTORY);
    const vanish = T.BURST_MS + T.PRIZE_MS + T.WIPE_MS + T.VICTORY_MS;
    expect(victoryFrame(vanish, true).phase).toBe(VictoryPhase.VANISH);
    expect(victoryFrame(vanish + T.VANISH_MS, true).phase).toBe(VictoryPhase.DONE);
  });

  it('cycles the bust mouth 0->1->2->1 every 67ms during the victory screen', () => {
    expect(T.mouthState(0)).toBe(0);
    expect(T.mouthState(T.TALK_DELAY_MS + T.MOUTH_STEP_MS)).toBe(1);
    expect(T.mouthState(T.TALK_DELAY_MS + 2 * T.MOUTH_STEP_MS)).toBe(2);
    expect(T.mouthState(T.TALK_DELAY_MS + 3 * T.MOUTH_STEP_MS)).toBe(1);
    expect(T.mouthState(T.TALK_DELAY_MS + 4 * T.MOUTH_STEP_MS)).toBe(0);
    expect(T.mouthState(T.TALK_DELAY_MS + T.TALK_MS)).toBe(0);
  });

  it('returns to the menu automatically at DONE (no prompt)', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/vf\.phase === VictoryPhase\.DONE\) leaveDuelToMenu\(ui\)/);
    expect(ui).toMatch(/function leaveDuelToMenu\(/);
  });

  it('SÍ asks for the replay name like the original save window', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/prompt\('Nombre del replay:'/);
    expect(ui).toMatch(/saveNamedReplay\(ui, typed\.trim\(\)\)/);
    expect(ui).toMatch(/makeReplayFileName\(name\)/);
  });

  it('the replay prompt uses the original art and button rects', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/w_replay_q\.png/);
    expect(ui).toMatch(/SX\(314\), SY\(440\), SS\(75\), SS\(19\)/);
    expect(ui).toMatch(/SX\(409\), SY\(440\), SS\(77\), SS\(19\)/);
  });

  it('the VICTORY screen layers the bust, eyes and mouth at measured rects', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/win00_\.png/);
    expect(ui).toMatch(/SX\(220\), SY\(180\), SX\(108\), SY\(40\)/);
    expect(ui).toMatch(/SX\(256\), SY\(232\), SX\(24\), SY\(24\)/);
    expect(ui).toMatch(/win_e_1/);
  });

  it('the VICTORY screen uses the native 03s overlay, bubble and mouth mapping', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    const start = ui.indexOf('if (vf.phase === P.VICTORY) {');
    const end = ui.indexOf('\n    }', start);
    const block = ui.slice(start, end);
    // DuelActivity adds the layers in `bust_up/win.txt` order: bust, eyes,
    // letter, bubble, mouth (background is drawn before the branch).
    const bust = block.indexOf('win00_.png');
    const eyes = block.indexOf('win_e_1.png');
    const letter = block.indexOf('03s.png');
    const bubble = block.indexOf('SX(346), SY(35)');
    const mouth = block.indexOf('win_m_${mouth - 1}.png');
    expect(bust).toBeGreaterThan(-1);
    expect(eyes).toBeGreaterThan(bust);
    expect(letter).toBeGreaterThan(eyes);
    expect(bubble).toBeGreaterThan(letter);
    expect(mouth).toBeGreaterThan(bubble);
    expect(block).toMatch(/ctx\.drawImage\(letter, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT\)/);
    // El empate usa draw_f00 con fallback a draw_f02 (Kaiba).
    expect(block).toMatch(/draw_f02_s\.png/);
  });

  // The bubble art lives in the extracted asset bundles: needs npm run extract.
  it.skipIf(!hasRealContent)('resolves the CPU bubble to a real asset through the fx/ bundle prefix [needs extracted assets]', () => {
    const assets = join(process.cwd(), 'assets');
    for (const [winner, file] of [[0, 'lose_f00_s.png'], [1, 'win_f00_s.png'], [-1, 'draw_f00_s.png']] as const) {
      expect(existsSync(join(assets, 'yugi', 'fx', victoryBubble(winner, 0)))).toBe(true);
      expect(file).toMatch(/_s\.png$/);
    }
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/getImage\(ui, game, `fx\/\$\{victoryBubble\(/);
  });

  it('preloads the draw bubble lines including the Kaiba fallback', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/draw_f00_s\.png/);
    expect(ui).toMatch(/draw_f02_s\.png/);
  });

  it('LETTERING and REPLAY dim the field without the victory wall', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    const start = ui.indexOf('if (vf.phase === P.LETTERING) {');
    const end = ui.indexOf('} else if (vf.phase === P.VANISH)', start);
    const block = ui.slice(start, end);
    // DuelActivity: victoryDim = 0x59000000 (alpha 89/255), victoryBg GONE.
    expect(block).toMatch(/rgba\(0,0,0,0\.349\)/);
    expect(block).toMatch(/vf\.phase === P\.REPLAY/);
    expect(block).not.toMatch(/drawImage\(background/);
  });

  it('the PRIZE phase flips the reward card and shows NUEVO', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/vf\.phase === P\.PRIZE/);
    expect(ui).toMatch(/you_get_s1\.png/);
    expect(ui).toMatch(/card_new_s\.png/);
    expect(ui).toMatch(/vf\.progress >= 0\.45/);
  });

  it('the CPU bubble comes from the opponent point of view', () => {
    // Cuando el jugador gana (0), el CPU dice una línea de "lose".
    expect(victoryBubble(0, 1)).toBe('bust_up/win/lose_f01_s.png');
    expect(victoryBubble(1, 2)).toBe('bust_up/win/win_f02_s.png');
    expect(victoryBubble(-1, 5)).toBe('bust_up/win/draw_f00_s.png');
  });

  it('the slat wipe uses 16px pitch with 0.5 stagger', () => {
    expect(T.SLAT_PITCH).toBe(16);
    expect(T.slatCount()).toBe(600 / 16 + 1);
    // Cada fila i arranca en (i/count)*stagger y crece hasta pitch*local.
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/\(i \/ count\) \* stag/);
    expect(ui).toMatch(/\(vf\.progress - start\) \/ \(1 - stag\)/);
    expect(ui).toMatch(/SY\(pitch \* local\)/);
  });
});
