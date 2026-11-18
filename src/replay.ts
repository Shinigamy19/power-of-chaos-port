// Power of Chaos — replay save/view (T32).
// Port del formato de archivo del Android (DuelActivity.saveReplayFile y
// ReplayActivity) al navegador: una cabecera auto-descriptiva seguida del log
// de acciones `kind a b`. Igual que el port Android, NO re-drive el duelo: se
// guarda el texto y se muestra. Superficie disjunta de power-of-chaos-android/.

/** Subconjunto de Storage que necesitamos (localStorage del navegador lo cumple). */
export interface ReplayStorage {
  readonly length: number;
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
  removeItem(key: string): void;
  key(index: number): string | null;
}

/** Material de fusión tal como lo registra el JNI (fromField=1 → campo). */
export interface ReplayMaterialRef {
  fromField: boolean;
  index: number;
}

/** Contenido lógico de un archivo de replay. */
export interface ReplayData {
  game: string;
  winner: number;      // -1 empate, 0 asiento 0, 1 asiento 1
  seed: number;
  startingPlayer: number; // 0 | 1
  actions: string[];
}

/** Entrada persistida en localStorage. */
export interface ReplayEntry {
  name: string;
  text: string;
  savedAt: number;
}

export const REPLAY_KEY_PREFIX = 'poc.replay.';
const REPLAY_HEADER = 'PoC replay v1';

/** `kind a b`, con dos enteros — exacto a Duel::record_action del core. */
export function actionLine(kind: string, a: number, b: number): string {
  return `${kind} ${a} ${b}`;
}

/** `fusion_summon <id> <fromField>:<idx>...` — exacto al JNI (poc_jni.cpp:1090). */
export function fusionLine(resultId: number, materials: ReplayMaterialRef[]): string {
  let line = `fusion_summon ${resultId}`;
  for (const m of materials) line += ` ${m.fromField ? 1 : 0}:${m.index}`;
  return line;
}

/** Cabecera + `actions=` + una línea por acción, cada una terminada en \n. */
export function serializeReplay(data: ReplayData): string {
  let out = REPLAY_HEADER + '\n';
  out += `game=${data.game}\n`;
  out += `winner=${data.winner}\n`;
  out += `seed=${data.seed}\n`;
  out += `starting_player=${data.startingPlayer === 0 ? 0 : 1}\n`;
  out += 'actions=\n';
  for (const action of data.actions) out += `${action}\n`;
  return out;
}

/** Parsea un archivo de replay. Devuelve null si la cabecera no es la esperada. */
export function parseReplay(text: string): ReplayData | null {
  const lines = String(text).split(/\r?\n/);
  if (lines.length === 0 || lines[0].trim() !== REPLAY_HEADER) return null;
  let game = '';
  let winner = -1;
  let seed = 0;
  let startingPlayer = 0;
  let inActions = false;
  const actions: string[] = [];
  for (let i = 1; i < lines.length; i++) {
    const t = lines[i].trim();
    if (t === 'actions=') { inActions = true; continue; }
    if (inActions) {
      if (t) actions.push(t);
      continue;
    }
    if (t.startsWith('game=')) game = t.slice('game='.length);
    else if (t.startsWith('winner=')) winner = intOr(t.slice('winner='.length), winner);
    else if (t.startsWith('seed=')) seed = intOr(t.slice('seed='.length), seed);
    else if (t.startsWith('starting_player=')) startingPlayer = intOr(t.slice('starting_player='.length), startingPlayer);
  }
  return { game, winner, seed, startingPlayer: startingPlayer === 0 ? 0 : 1, actions };
}

function intOr(s: string, fallback: number): number {
  const n = Number.parseInt(s, 10);
  return Number.isFinite(n) ? n : fallback;
}

/** ReplayName.clean: letras/dígitos/espacio/_/-, trim, tope 24, espacio→_. */
export function sanitizeReplayName(input: string): string {
  return input
    .replace(/[^\p{L}\p{N} _-]/gu, '')
    .trim()
    .slice(0, 24)
    .replace(/ /g, '_');
}

/** `replay_<name>.txt`. */
export function makeReplayFileName(input: string): string {
  return `replay_${sanitizeReplayName(input)}.txt`;
}

/** ReplayName.unique: añade _2, _3... hasta no colisionar con `existing`. */
export function uniqueReplayName(existing: string[], fileName: string): string {
  if (!existing.includes(fileName)) return fileName;
  const base = fileName.endsWith('.txt') ? fileName.slice(0, -4) : fileName;
  let n = 2;
  while (existing.includes(`${base}_${n}.txt`)) n++;
  return `${base}_${n}.txt`;
}

/** Etiqueta legible del nombre de archivo. */
export function replayLabel(fileName: string): string {
  let name = fileName;
  if (name.startsWith('replay_')) name = name.slice('replay_'.length);
  if (name.endsWith('.txt')) name = name.slice(0, -4);
  return name.replace(/_/g, ' ');
}

/** Guarda un replay. Devuelve null cuando no hay storage disponible. */
export function saveReplay(
  storage: ReplayStorage | undefined,
  name: string,
  text: string,
  clock: () => number = Date.now,
): ReplayEntry | null {
  if (!storage) return null;
  const entry: ReplayEntry = { name, text, savedAt: clock() };
  try {
    storage.setItem(REPLAY_KEY_PREFIX + name, JSON.stringify(entry));
    return entry;
  } catch {
    return null;
  }
}

/** Lista los replays guardados, más reciente primero. */
export function listReplays(storage: ReplayStorage | undefined): ReplayEntry[] {
  if (!storage) return [];
  const out: ReplayEntry[] = [];
  try {
    for (let i = 0; i < storage.length; i++) {
      const key = storage.key(i);
      if (!key || !key.startsWith(REPLAY_KEY_PREFIX)) continue;
      const raw = storage.getItem(key);
      if (!raw) continue;
      const parsed = JSON.parse(raw) as ReplayEntry;
      if (parsed && typeof parsed.name === 'string' && typeof parsed.text === 'string') out.push(parsed);
    }
  } catch {
    return [];
  }
  return out.sort((a, b) => (b.savedAt ?? 0) - (a.savedAt ?? 0));
}

/** Carga el texto de un replay por nombre, o null si no existe. */
export function loadReplay(storage: ReplayStorage | undefined, name: string): string | null {
  if (!storage) return null;
  try {
    const raw = storage.getItem(REPLAY_KEY_PREFIX + name);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as ReplayEntry;
    return typeof parsed.text === 'string' ? parsed.text : null;
  } catch {
    return null;
  }
}
