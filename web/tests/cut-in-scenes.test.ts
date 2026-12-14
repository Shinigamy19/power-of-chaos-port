import { describe, it, expect } from 'vitest';
import { cutInScene, cutInLayerAt, BLINK_MS } from '../src/cut-in-scenes';
import { FxSystem } from '../src/fx';

// Transcripción de Android CutInScene.kt (scene scripts originales CP932).
describe('cut-in layered scenes', () => {
  it('the summon scene stacks six layers with blinking eye/mouth pairs', () => {
    const s = cutInScene('yugi', 'summon');
    expect(s?.layers.length).toBe(6);
    expect(s?.layers[0]).toMatchObject({ asset: 'shoukan/shoukan_0_', x: 0, y: 206 });
    expect(s?.layers[3].alt).toBe('shoukan/shoukan_o3');
    expect(s?.layers[5].asset).toBe('shoukan/shoukan_6a1_s');
  });

  it('rival damage reaction uses the o1 scene with its three layers', () => {
    const s = cutInScene('yugi', 'reaction_o', 0);
    expect(s?.layers.length).toBe(3);
    expect(s?.layers[0]).toMatchObject({ asset: 'reaction/yugi_o1_1', x: 0, y: 100 });
    expect(s?.layers[1].alt).toBe('reaction/yugi_o1_l3');
  });

  it('the blink alternates each layer pair every 170ms', () => {
    expect(BLINK_MS).toBe(170);
    const scene = cutInScene('yugi', 'reaction_o', 0)!;
    expect(cutInLayerAt(scene.layers[1], 0)).toBe('reaction/yugi_o1_l2');
    expect(cutInLayerAt(scene.layers[1], BLINK_MS)).toBe('reaction/yugi_o1_l3');
    expect(cutInLayerAt(scene.layers[1], 2 * BLINK_MS)).toBe('reaction/yugi_o1_l2');
  });

  it('FX emits one draw per layer, sliding in from the right', () => {
    const fx = new FxSystem();
    fx.enqueue({ kind: 'CutIn', side: 1, sceneKey: 'reaction_o', sceneIndex: 0 });
    const first = fx.advance(0);
    expect(first.length).toBe(3);
    expect(first[0].dx).toBe(0);           // full-width layer fades
    expect(first[1].dx).toBeGreaterThan(0); // overlay slides from right
    const settled = fx.advance(400);
    expect(settled[1].dx).toBe(0);
    expect(settled[1].asset).toContain('yugi_o1_');
  });

  it('kaiba/joey keep the single-bust fallback (no layered scene)', () => {
    expect(cutInScene('kaiba', 'reaction_o', 0)).toBeNull();
    expect(cutInScene('joey', 'summon')).toBeNull();
  });
});
