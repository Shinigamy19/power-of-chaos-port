// Visor del cementerio (Android GravePresenter / S20.1). Puro, sin DOM.
// Los títulos son los strings del propio juego (dlg_textspa.bin #327/#328);
// el orden es el del engine (state.gy), que es relevante para las reglas.

export const GRAVE_TITLES = {
  own: 'Mi Cementerio:',
  opponent: 'Cementerio del adversario:',
} as const;

export function graveTitle(own: boolean): string {
  return own ? GRAVE_TITLES.own : GRAVE_TITLES.opponent;
}

/**
 * Text rows of the original's generic list viewer (FUN_0042e2c0). REA: ATK
 * (`y-3`) and DEF (`y+27`) are drawn as PLAIN decimal digits — there is no
 * "ATK"/"DEF" prefix — and the level bits only gate/decode those values; the
 * level itself is never drawn (the middle symbol is a fixed glyph whose
 * identity lives in `duel/font/number.txt`, so it is UNDECODED). Per the
 * user's correction the port puts the card NAME on the TOP row, with the
 * plain ATK and DEF digits on the two rows below it.
 */
export function listRowText(name: string, atk: number, def: number): [string, string, string] {
  // Display order per the user: name on top, ATK then DEF below it. The
  // "ATK "/"DEF " labels are a port readability decision requested later by
  // the user; the original's own digits carry no prefix (see the note above).
  return [name, `ATK ${atk}`, `DEF ${def}`];
}

export interface GravePanel {
  title: string;
  rows: string[];
  cards: number[];
  /** First visible row (Android's ScrollView offset). */
  scroll: number;
  /** Side 0 = own grave (blue list_grave0), 1 = rival (pink list_grave1). */
  own: boolean;
}

/** Una fila por carta, en el mismo orden del engine; id desconocido → #id. */
export function gravePanel(ids: number[], nameOf: (id: number) => string | null, own: boolean): GravePanel {
  return {
    title: graveTitle(own),
    rows: ids.map((id) => nameOf(id) ?? `#${id}`),
    cards: ids.slice(),
    scroll: 0,
    own,
  };
}
