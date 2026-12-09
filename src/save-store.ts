/**
 * Guardado portable del original (reference `save_store.gd`): conserva la
 * generación anterior y comprueba cada reemplazo. Acá el acceso a disco se
 * abstrae en [SaveIO] para poder correr sobre localStorage (web) o memoria
 * (tests) con la MISMA lógica de respaldo y preservación.
 */

export type SaveData = Record<string, unknown>;

/** Resultado de una operación, equivalente a los Error de Godot que usa el original. */
export type SaveStatus = 'ok' | 'invalid' | 'cant-open' | 'corrupt';

/** Acceso de texto por ruta/clave; el original usa el filesystem. */
export interface SaveIO {
  exists(path: string): boolean;
  read(path: string): string | null;
  write(path: string, content: string): SaveStatus;
  copy(from: string, to: string): SaveStatus;
  rename(from: string, to: string): SaveStatus;
  /** sha256 del contenido (identidad de archivo). */
  digest(path: string): string;
  makeDir(path: string): SaveStatus;
}

export function supportedVersion(version: unknown): boolean {
  return typeof version === 'number' && Number.isInteger(version) && (version === 1 || version === 2);
}

export function valid(value: unknown): value is SaveData {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) return false;
  const save = value as SaveData;
  if (!supportedVersion(save.version)) return false;
  for (const key of ['collection', 'decks', 'stats']) {
    const v = save[key];
    if (typeof v !== 'object' || v === null || Array.isArray(v)) return false;
  }
  const draft = save.deck_drafts ?? {};
  if (typeof draft !== 'object' || draft === null || Array.isArray(draft)) return false;
  for (const decks of [save.decks as object, draft as object]) {
    for (const deck of Object.values(decks)) {
      if (typeof deck !== 'object' || deck === null || Array.isArray(deck)) return false;
      for (const zone of ['main', 'fusion', 'side']) {
        if (!Array.isArray((deck as SaveData)[zone])) return false;
      }
    }
  }
  for (const row of Object.values(save.stats as object)) {
    if (typeof row !== 'object' || row === null || Array.isArray(row)) return false;
  }
  return !('seen' in save) || (typeof save.seen === 'object' && save.seen !== null && !Array.isArray(save.seen));
}

export function read(io: SaveIO, path: string): unknown {
  if (!io.exists(path)) return null;
  const text = io.read(path);
  if (text === null) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

export function loadSave(io: SaveIO, path: string): { data: SaveData | null; error: string; recovered: boolean } {
  const current = read(io, path);
  if (valid(current)) return { data: current, error: '', recovered: false };
  // Una versión posterior puede contener progreso que una versión antigua no entiende.
  for (const candidate of [path, `${path}.bak`]) {
    const value = read(io, candidate);
    if (typeof value === 'object' && value !== null && 'version' in value && !supportedVersion((value as SaveData).version)) {
      return { data: null, error: `Version de partida no compatible: ${candidate}`, recovered: false };
    }
    if (io.exists(candidate) && !valid(value)) {
      const status = preserve(io, candidate);
      if (status !== 'ok') return { data: null, error: `No se pudo conservar ${candidate}: ${status}`, recovered: false };
    }
  }
  const backup = read(io, `${path}.bak`);
  return { data: valid(backup) ? backup : null, error: '', recovered: valid(backup) };
}

/** La copia dañada permanece disponible para recuperación manual, sin sobrescribir otra. */
export function preserve(io: SaveIO, path: string): SaveStatus {
  const digest = io.digest(path);
  if (digest === '') return 'cant-open';
  let target = `${path}.damaged`;
  let suffix = 0;
  while (io.exists(target)) {
    if (io.digest(target) === digest) return 'ok';
    suffix += 1;
    target = `${path}.damaged.${suffix}`;
  }
  const status = io.copy(path, target);
  if (status !== 'ok') return status;
  return io.digest(target) === digest ? 'ok' : 'corrupt';
}

export function writeSave(io: SaveIO, path: string, value: SaveData): SaveStatus {
  if (!valid(value)) return 'invalid';
  const dir = path.slice(0, Math.max(0, path.lastIndexOf('/')));
  if (dir) {
    const made = io.makeDir(dir);
    if (made !== 'ok') return made;
  }
  // También proteger daños aparecidos mientras el programa estaba abierto.
  for (const candidate of [path, `${path}.bak`]) {
    if (!io.exists(candidate) || valid(read(io, candidate))) continue;
    const onDisk = read(io, candidate);
    if (typeof onDisk === 'object' && onDisk !== null && 'version' in onDisk && !supportedVersion((onDisk as SaveData).version)) {
      return 'invalid';
    }
    const status = preserve(io, candidate);
    if (status !== 'ok') return status;
  }
  const temporary = `${path}.tmp`;
  const serialized = JSON.stringify(value, null, '\t');
  const written = io.write(temporary, serialized);
  if (written !== 'ok') return written;
  // Verificar lo realmente escrito antes de tocar la partida y su respaldo.
  if (io.read(temporary) !== serialized || !valid(read(io, temporary))) return 'corrupt';
  if (valid(read(io, path))) {
    const backupTmp = `${path}.bak.tmp`;
    const digest = io.digest(path);
    if (digest === '') return 'cant-open';
    let status = io.copy(path, backupTmp);
    if (status === 'ok' && io.digest(backupTmp) !== digest) status = 'corrupt';
    if (status === 'ok') status = io.rename(backupTmp, `${path}.bak`);
    if (status !== 'ok') return status;
  }
  // El original nunca se borra antes del reemplazo; ante error sigue en su sitio.
  return io.rename(temporary, path);
}
