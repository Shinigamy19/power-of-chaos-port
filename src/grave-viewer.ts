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
