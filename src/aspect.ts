/**
 * Modo de ventana original (4:3), como el "Original" del reference: el canvas
 * conserva la relación 4:3 del juego y el resto de la ventana lleva un fondo
 * decorativo del juego activo en vez de negro.
 */

const KEY = 'poc.originalAspect';

type Readable = Pick<Storage, 'getItem'>;
type Writable = Pick<Storage, 'setItem'>;

/** Preferencia guardada (localStorage por defecto). Falla cerrado: false. */
export function loadOriginalAspect(storage: Readable | undefined = globalThis.localStorage): boolean {
  try {
    return storage?.getItem(KEY) === '1';
  } catch {
    return false;
  }
}

export function saveOriginalAspect(value: boolean, storage: Writable | undefined = globalThis.localStorage): void {
  try {
    storage?.setItem(KEY, value ? '1' : '0');
  } catch {
    // almacenamiento no disponible: la preferencia dura la sesión
  }
}

/**
 * Estilo inline del canvas para el modo. Con `original` se fija el mayor 4:3
 * que entra en la ventana (ancho Y alto, porque el canvas intrínseco es 16:9
 * y `height: auto` lo mantendría); sin él se limpia el inline y manda el CSS.
 */
export function canvasInlineStyle(
  original: boolean,
  vw: number,
  vh: number,
): { width: string; height: string; maxHeight: string } {
  if (!original) return { width: '', height: '', maxHeight: '' };
  const width = Math.min(vw, (vh * 4) / 3);
  return { width: `${width}px`, height: `${(width * 3) / 4}px`, maxHeight: '' };
}
