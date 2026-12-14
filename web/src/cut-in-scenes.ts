// Escenas de cut-in por capas, transcritas de los scene scripts originales
// (Android CutInScene.kt, chrome/<c>/bust_up/*.txt, CP932; coords XXXYYY en
// el marco 800x600). El original NO muestra un solo busto: apila capas con
// pares ojos/boca que alternan cada 170ms. Módulo puro, sin DOM.

export interface CutInLayer {
  /** Ruta bajo bust_up/ relativa a fx/ (sin extensión .png). */
  asset: string;
  /** Capa alternativa del par parpadeante. */
  alt?: string;
  x: number;
  y: number;
}

export interface CutInScene {
  key: string;
  primary: string;
  layers: CutInLayer[];
}

export const BLINK_MS = 170;

const L = (asset: string, x: number, y: number, alt?: string): CutInLayer => ({ asset, x, y, alt });

// Los nombres de capa siguen el slug del extractor (# → _ y sufijo de idioma s).
const SUMMON_GENERIC_LINES = ['shoukan/shoukan_6a1_s', 'shoukan/shoukan_6a2_s', 'shoukan/shoukan_6a3_s'];

const dPool: CutInScene[] = [
  { key: 'yugi/reaction_d1', primary: 'reaction/yugi_d1_1', layers: [
    L('reaction/yugi_d1_1', 0, 100), L('reaction/yugi_d1_l2', 372, 115, 'reaction/yugi_d1_l3'),
    L('reaction/yugi_d1_r2', 534, 146, 'reaction/yugi_d1_r3'),
  ] },
  { key: 'yugi/reaction_d2', primary: 'reaction/yugi_d2_1', layers: [
    L('reaction/yugi_d2_1', 250, 0), L('reaction/yugi_d2_m2', 174, 211, 'reaction/yugi_d2_m3'),
    L('reaction/yugi_d2_k2', 167, 323, 'reaction/yugi_d2_k3'),
  ] },
  { key: 'yugi/reaction_d3', primary: 'reaction/yugi_d3_1', layers: [
    L('reaction/yugi_d3_1', 600, 0), L('reaction/yugi_d3_m2', 51, 240, 'reaction/yugi_d3_m3'),
  ] },
];

const oPool: CutInScene[] = [
  { key: 'yugi/reaction_o1', primary: 'reaction/yugi_o1_1', layers: [
    L('reaction/yugi_o1_1', 0, 100), L('reaction/yugi_o1_l2', 389, 117, 'reaction/yugi_o1_l3'),
    L('reaction/yugi_o1_r2', 571, 91, 'reaction/yugi_o1_r3'),
  ] },
  { key: 'yugi/reaction_o2', primary: 'reaction/yugi_o2_1', layers: [
    L('reaction/yugi_o2_1', 400, 0), L('reaction/yugi_o2_m2', 31, 311, 'reaction/yugi_o2_m3'),
  ] },
  { key: 'yugi/reaction_o3', primary: 'reaction/yugi_o3_1', layers: [
    L('reaction/yugi_o3_1', 230, 0), L('reaction/yugi_o3_m2', 41, 189, 'reaction/yugi_o3_m3'),
  ] },
  { key: 'yugi/reaction_o4', primary: 'reaction/yugi_o4_1', layers: [
    L('reaction/yugi_o4_1', 0, 16), L('reaction/yugi_o4_m2', 294, 226, 'reaction/yugi_o4_m3'),
    L('reaction/yugi_o4_k2', 365, 338, 'reaction/yugi_o4_k3'),
  ] },
];

/** Escena de invocación con la frase de habla indicada (por tributos o ciclo). */
export function summonScene(speechIndex = 0, tributes = 0): CutInScene | null {
  const speech = tributes >= 2 ? 'shoukan/shoukan_6b1_s'
    : tributes === 1 ? 'shoukan/shoukan_6b2_s'
      : SUMMON_GENERIC_LINES[speechIndex % SUMMON_GENERIC_LINES.length];
  return {
    key: 'yugi/shoukan',
    primary: 'shoukan/shoukan_o1',
    layers: [
      L('shoukan/shoukan_0_', 0, 206),
      L('shoukan/shoukan_o1_', 56, 42),
      L('shoukan/shoukan_1s', 53, 246),
      L('shoukan/shoukan_o2', 120, 198, 'shoukan/shoukan_o3'),
      L('shoukan/shoukan_o4', 160, 248, 'shoukan/shoukan_o5'),
      L(speech, 354, 30),
    ],
  };
}

/** Escena según tipo de cut-in y bando (0 jugador, 1 rival). */
export function cutInScene(
  game: string,
  kind: 'summon' | 'reaction_o' | 'reaction_d' | 'activate',
  index = 0,
): CutInScene | null {
  if (game !== 'yugi') return null; // kaiba/joey: fallback de busto único
  if (kind === 'summon') return summonScene(index);
  if (kind === 'activate') return {
    key: 'yugi/gofu', primary: 'gofu/gofu__00', layers: [
      L('gofu/gofu__00', 0, 0),
      L('gofu/eye_l_0', 176, 240, 'gofu/eye_l_1'),
      L('gofu/eye_r_0', 240, 193, 'gofu/eye_r_1'),
      L('gofu/m_0', 244, 280, 'gofu/m_1'),
      L('gofu/gofu__s01', 85, 349),
      L('gofu/gofu__s02', 213, 474),
      L('gofu/fuki_1a_s', 372, 0, 'gofu/fuki_1b_s'),
    ],
  };
  const pool = kind === 'reaction_d' ? dPool : oPool;
  return pool[Math.abs(index) % pool.length];
}

/** Capa visible en un instante dado del timeline (parpadeo de 170ms). */
export function cutInLayerAt(layer: CutInLayer, ageMs: number): string {
  if (!layer.alt) return layer.asset;
  return Math.floor(ageMs / BLINK_MS) % 2 === 0 ? layer.asset : layer.alt;
}
