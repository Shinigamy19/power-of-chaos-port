import { describe, it, expect } from 'vitest';
import {
  actionLine, fusionLine, serializeReplay, parseReplay,
  sanitizeReplayName, makeReplayFileName, uniqueReplayName, replayLabel,
  saveReplay, listReplays, loadReplay, REPLAY_KEY_PREFIX,
  type ReplayMaterialRef, type ReplayStorage,
} from '../src/replay';

// T32 — replay save/view (paridad con ReplayActivity.kt + DuelActivity.saveReplayFile).
// El formato de archivo es el del port Android: cabecera auto-descriptiva y
// luego el log de acciones `kind a b` (sin re-drive; se guarda y se muestra).

function fakeStorage(): ReplayStorage {
  const m = new Map<string, string>();
  return {
    get length() { return m.size; },
    getItem: (k) => m.has(k) ? m.get(k)! : null,
    setItem: (k, v) => { m.set(k, String(v)); },
    removeItem: (k) => { m.delete(k); },
    key: (i) => [...m.keys()][i] ?? null,
  };
}

describe('T32 replay — formato de línea de acción', () => {
  it('actionLine genera "kind a b" con dos enteros', () => {
    expect(actionLine('summon', 7, 0)).toBe('summon 7 0');
    expect(actionLine('attack', 12, 3)).toBe('attack 12 3');
    expect(actionLine('end_turn', 0, 0)).toBe('end_turn 0 0');
  });

  it('fusionLine genera "fusion_summon <id> <f>:<idx>..."', () => {
    const mats: ReplayMaterialRef[] = [
      { fromField: false, index: 2 },
      { fromField: true, index: 0 },
    ];
    expect(fusionLine(698, mats)).toBe('fusion_summon 698 0:2 1:0');
    expect(fusionLine(698, [])).toBe('fusion_summon 698');
  });
});

describe('T32 replay — serialización del archivo', () => {
  it('serializa la cabecera exacta del original', () => {
    const text = serializeReplay({
      game: 'yugi', winner: 0, seed: 12345, startingPlayer: 1,
      actions: ['summon 7 0', 'attack 12 3'],
    });
    expect(text).toBe(
      'PoC replay v1\n' +
      'game=yugi\n' +
      'winner=0\n' +
      'seed=12345\n' +
      'starting_player=1\n' +
      'actions=\n' +
      'summon 7 0\n' +
      'attack 12 3\n',
    );
  });

  it('normaliza starting_player a 0/1 y tolera lista vacía', () => {
    const text = serializeReplay({
      game: 'kaiba', winner: -1, seed: 0, startingPlayer: 9, actions: [],
    });
    expect(text).toBe(
      'PoC replay v1\ngame=kaiba\nwinner=-1\nseed=0\nstarting_player=1\nactions=\n',
    );
  });
});

describe('T32 replay — parseo', () => {
  it('round-trip exacto serialize -> parse', () => {
    const data = {
      game: 'joey', winner: 1, seed: 987654, startingPlayer: 0,
      actions: ['set_monster 3 0', 'activate_spell 1 0', 'fusion_summon 698 0:2 1:0'],
    };
    expect(parseReplay(serializeReplay(data))).toEqual(data);
  });

  it('rechaza texto sin la cabecera PoC replay v1', () => {
    expect(parseReplay('game=yugi\nactions=\nsummon 1 0\n')).toBeNull();
    expect(parseReplay('')).toBeNull();
  });

  it('ignora líneas antes de actions= y preserva el orden de las acciones', () => {
    const text = 'PoC replay v1\ngame=yugi\nextra=ignored\nactions=\n\nattack 1 2\nend_turn 0 0\n';
    const parsed = parseReplay(text);
    expect(parsed).not.toBeNull();
    expect(parsed!.actions).toEqual(['attack 1 2', 'end_turn 0 0']);
    expect(parsed!.game).toBe('yugi');
  });
});

describe('T32 replay — nombres (paridad con ReplayName.kt)', () => {
  it('sanitizeReplayName filtra, recorta y usa guion bajo', () => {
    expect(sanitizeReplayName('  Mi Replay-1  ')).toBe('Mi_Replay-1');
    expect(sanitizeReplayName('a/b;c')).toBe('abc');
    expect(sanitizeReplayName('x'.repeat(40)).length).toBe(24);
  });

  it('makeReplayFileName respeta prefijo y sufijo', () => {
    expect(makeReplayFileName('Mi_Replay')).toBe('replay_Mi_Replay.txt');
    expect(makeReplayFileName('')).toBe('replay_.txt');
  });

  it('uniqueReplayName añade _2, _3... contra existentes', () => {
    expect(uniqueReplayName([], 'replay_x.txt')).toBe('replay_x.txt');
    expect(uniqueReplayName(['replay_x.txt'], 'replay_x.txt')).toBe('replay_x_2.txt');
    expect(uniqueReplayName(['replay_x.txt', 'replay_x_2.txt'], 'replay_x.txt')).toBe('replay_x_3.txt');
  });

  it('replayLabel quita prefijo/sufijo y muestra el nombre legible', () => {
    expect(replayLabel('replay_Mi_Replay.txt')).toBe('Mi Replay');
  });
});

describe('T32 replay — persistencia localStorage', () => {
  it('guarda, lista (más reciente primero) y carga por nombre', () => {
    const st = fakeStorage();
    let t = 1000;
    const a = saveReplay(st, 'replay_a.txt', 'PoC replay v1\n', () => t++);
    const b = saveReplay(st, 'replay_b.txt', 'PoC replay v1\n', () => t++);
    expect(a).not.toBeNull();
    expect(b).not.toBeNull();
    expect(st.getItem(REPLAY_KEY_PREFIX + 'replay_a.txt')).not.toBeNull();
    expect(listReplays(st).map((e) => e.name)).toEqual(['replay_b.txt', 'replay_a.txt']);
    expect(loadReplay(st, 'replay_a.txt')).toBe('PoC replay v1\n');
  });

  it('loadReplay devuelve null para un nombre inexistente', () => {
    expect(loadReplay(fakeStorage(), 'replay_nope.txt')).toBeNull();
  });

  it('sin storage disponible degrada a memoria sin lanzar', () => {
    expect(saveReplay(undefined, 'replay_x.txt', 'x')).toBeNull();
    expect(listReplays(undefined)).toEqual([]);
    expect(loadReplay(undefined, 'replay_x.txt')).toBeNull();
  });
});
