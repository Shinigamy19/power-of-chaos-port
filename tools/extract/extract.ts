// Power of Chaos — extractor de assets (TypeScript puro).
//
// Lee los Data.dat instalados (KCEJYUGI + LZSS + YPK1), decodifica los BMP
// del juego y escribe PNG + un catalogo generado para el port web.
//
//   node --experimental-strip-types tools/extract/extract.ts [--game yugi|kaiba|joey] [--chrome-only]
//
// Los frames de FX (duel/effect/*, font/damage00, bust_up/*) se extraen con
// extract-fx.ts, que escribe en assets/<game>/fx/ sin tocar content.ts.
//
// Variables de entorno:
//   POC_INSTALL_DIR  raiz de la instalacion (por defecto la ruta habitual).
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { Archive } from './archive.ts';
import { decodeBmp, type Bitmap } from './bmp.ts';
import { loadCatalog, type CardRecord } from './catalog.ts';
import { encodePngIndexed, encodePngRgb, encodePngRgba } from './png.ts';
import { quantizeRgb } from './quantize.ts';
import { parseYdc } from './ydc.ts';
import { decodeYga, bgraToRgba } from './yga.ts';

const DEFAULT_INSTALL = 'C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos';

interface GameConfig {
  key: 'yugi' | 'kaiba' | 'joey';
  installDir: string;
  prefix: string;
  /** Tags de card_pack.bin que activan el pool del juego. */
  activeTags: number;
  title: string;
}

const GAMES: GameConfig[] = [
  {
    key: 'yugi',
    installDir: 'Yugi The Destiny',
    prefix: 'y',
    activeTags: 0b001,
    title: 'y\\title\\title1.bmp',
  },
  {
    key: 'kaiba',
    installDir: 'Kaiba The Revenge',
    prefix: 'k',
    activeTags: 0b011,
    title: 'k\\title\\title_e.bmp',
  },
  {
    key: 'joey',
    installDir: 'Joey The Passion',
    prefix: 'j',
    activeTags: 0b111,
    title: 'j\\title\\title_1_e.bmp',
  },
];

const PHASES = ['dr', 'st', 'm1', 'ba', 'm2', 'en'] as const;

const args = process.argv.slice(2);
const onlyGame = args.includes('--game') ? args[args.indexOf('--game') + 1] : null;
const chromeOnly = args.includes('--chrome-only');

const installRoot = process.env.POC_INSTALL_DIR ?? DEFAULT_INSTALL;
const projectRoot = join(dirname(new URL(import.meta.url).pathname.replace(/^\//, '')), '..', '..');
const assetsRoot = join(projectRoot, 'assets');
const generatedPath = join(projectRoot, 'src', 'generated', 'content.ts');

function ensureDir(path: string): void {
  mkdirSync(path, { recursive: true });
}

function writeAsset(relativePath: string, bytes: Uint8Array): void {
  const target = join(assetsRoot, relativePath);
  ensureDir(dirname(target));
  writeFileSync(target, bytes);
}

/**
 * Los sprites del juego usan chroma-key (color de referencia en la esquina
 * superior izquierda): verde puro (0,255,0) en fases/marcos/mazo/cementerio
 * y rojo puro (255,0,0) en el strip de digitos LP. El negro nunca es la
 * referencia (las fotos opacas lo tienen de fondo).
 */
function keyColorOf(bitmap: Bitmap): [number, number, number] | null {
  const r = bitmap.rgb[0];
  const g = bitmap.rgb[1];
  const b = bitmap.rgb[2];
  if (r === 0 && g === 255 && b === 0) return [0, 255, 0];
  if (r === 255 && g === 0 && b === 0) return [255, 0, 0];
  // Matte verde estándar de las fuentes bitmap (duel/font/*).
  if (r === 141 && g === 179 && b === 40) return [141, 179, 40];
  return null;
}

/** Convierte un BMP a PNG indexado (paleta de 256 colores). */
function toIndexedPng(bitmap: Bitmap): Uint8Array {
  const pixelCount = bitmap.width * bitmap.height;
  const quantized = quantizeRgb(bitmap.rgb, pixelCount, 256);
  return encodePngIndexed(bitmap.width, bitmap.height, quantized.palette, quantized.indices);
}

/** Convierte un BMP a PNG truecolor con el chroma-key detectado como transparente. */
function toRgbaPng(bitmap: Bitmap): Uint8Array {
  const pixelCount = bitmap.width * bitmap.height;
  const rgba = new Uint8Array(pixelCount * 4);
  const key = keyColorOf(bitmap);
  for (let i = 0; i < pixelCount; i++) {
    const r = bitmap.rgb[i * 3];
    const g = bitmap.rgb[i * 3 + 1];
    const b = bitmap.rgb[i * 3 + 2];
    rgba[i * 4] = r;
    rgba[i * 4 + 1] = g;
    rgba[i * 4 + 2] = b;
    rgba[i * 4 + 3] = key !== null && r === key[0] && g === key[1] && b === key[2] ? 0 : 255;
  }
  return encodePngRgba(bitmap.width, bitmap.height, rgba);
}

interface ExtractionStats {
  files: number;
  bytes: number;
}

function extractCardArt(
  archive: Archive,
  game: GameConfig,
  artFiles: string[],
  stats: ExtractionStats,
): void {
  for (const art of artFiles) {
    const full = archive.has(`card\\${art}`) ? archive.read(`card\\${art}`) : null;
    if (!full) continue;
    const bitmap = decodeBmp(full);
    const png = toIndexedPng(bitmap);
    writeAsset(`${game.key}/cards/${art.replace(/\.bmp$/i, '')}.png`, png);
    stats.files++;
    stats.bytes += png.length;

    const miniName = `mini\\${art}`;
    if (archive.has(miniName)) {
      const mini = decodeBmp(archive.read(miniName));
      const miniPng = toIndexedPng(mini);
      writeAsset(`${game.key}/mini/${art.replace(/\.bmp$/i, '')}.png`, miniPng);
      stats.files++;
      stats.bytes += miniPng.length;
    }
  }
}

function extractChrome(archive: Archive, game: GameConfig, stats: ExtractionStats): void {
  const p = game.prefix;

  // Fondo del campo (varios, el original elige uno por duelo).
  for (const name of archive.find(`${p}\\duel\\field\\fie_`)) {
    if (!name.toLowerCase().endsWith('.bmp')) continue;
    const bitmap = decodeBmp(archive.read(name));
    if (bitmap.width !== 570 || bitmap.height !== 600) continue;
    const png = encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb);
    const out = name.split('\\').pop()!.replace(/\.bmp$/i, '');
    writeAsset(`${game.key}/chrome/field_${out}.png`, png);
    stats.files++;
    stats.bytes += png.length;
  }

  // Pantalla de titulo.
  if (archive.has(game.title)) {
    const bitmap = decodeBmp(archive.read(game.title));
    const png = encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb);
    writeAsset(`${game.key}/chrome/title.png`, png);
    stats.files++;
    stats.bytes += png.length;
  }

  // Menú por juego (TitleActivity): fondo título + logo + bloques de menú.
  // Yugi uses the RETAIL title (title2g, byte-identical to title2f), not title2e,
  // the Shonen Jump promo edition with a "SHONEN JUMP'S" caption: measured against
  // the installed original through the GDI hook (logo strip delta 0.00 vs 18.75).
  const titleBg = { yugi: `${p}\\title\\title2g.bmp`, kaiba: `${p}\\title\\title_e.bmp`, joey: `${p}\\title\\title_1_e.bmp` }[game.key];
  if (archive.has(titleBg)) {
    const bitmap = decodeBmp(archive.read(titleBg));
    writeAsset(`${game.key}/chrome/title_bg.png`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
    stats.files++;
  }
  // Logo overlay: kaiba titlelogo_e (RGBA; en Data.dat es .yga), joey joey_logo (green key).
  if (archive.has(`${p}\\title\\titlelogo_e.png`)) {
    writeAsset(`${game.key}/chrome/title_logo.png`, archive.read(`${p}\\title\\titlelogo_e.png`));
    stats.files++;
  } else if (archive.has(`${p}\\title\\titlelogo_e.yga`)) {
    const yga = decodeYga(archive.read(`${p}\\title\\titlelogo_e.yga`));
    writeAsset(`${game.key}/chrome/title_logo.png`, encodePngRgba(yga.width, yga.height, bgraToRgba(yga.bgra)));
    stats.files++;
  } else if (archive.has(`${p}\\title\\titlelogo_a.yga`)) {
    const yga = decodeYga(archive.read(`${p}\\title\\titlelogo_a.yga`));
    writeAsset(`${game.key}/chrome/title_logo.png`, encodePngRgba(yga.width, yga.height, bgraToRgba(yga.bgra)));
    stats.files++;
  }
  if (archive.has(`${p}\\title\\joey_logo.bmp`)) {
    const bitmap = decodeBmp(archive.read(`${p}\\title\\joey_logo.bmp`));
    writeAsset(`${game.key}/chrome/title_logo.png`, toRgbaPng(bitmap));
    stats.files++;
  }
  // Bloques de menú opacos (etiquetas billetes en la propia imagen).
  const menuBlocks: [string, string][] = [
    [`${p}\\title\\menu_s_ani0.bmp`, 'menu_main.png'],
    [`${p}\\title\\menu_s_ani1.bmp`, 'menu_main_press.png'],
    [`${p}\\title\\menu_s_duel.bmp`, 'menu_duel.png'],
    [`${p}\\title\\menu_s_d_ani0.bmp`, 'menu_duel_joey.png'],
    [`${p}\\title\\menu_s_d_ani1.bmp`, 'menu_duel_press.png'],
  ];
  for (const [srcName, outName] of menuBlocks) {
    if (!archive.has(srcName)) continue;
    const bitmap = decodeBmp(archive.read(srcName));
    writeAsset(`${game.key}/chrome/${outName}`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
    stats.files++;
  }

  // Sprites de nombre de fase (e_<fase>_<b|r>.bmp).
  for (const phase of PHASES) {
    for (const side of ['b', 'r']) {
      const name = `${p}\\duel\\phase_name\\e_${phase}_${side}.bmp`;
      if (!archive.has(name)) continue;
      const bitmap = decodeBmp(archive.read(name));
      const png = toRgbaPng(bitmap);
      writeAsset(`${game.key}/chrome/phase_${phase}_${side}.png`, png);
      stats.files++;
      stats.bytes += png.length;
    }
  }

  // Botones de fase: yugi/joey usan pha_<estilo>_<fase>.bmp, kaiba ph_<estilo>_<fase>.bmp.
  for (const style of ['s', 'b', 'r']) {
    for (const phase of PHASES) {
      for (const prefix of ['pha', 'ph']) {
        const name = `${p}\\duel\\phase\\${prefix}_${style}_${phase}.bmp`;
        if (!archive.has(name)) continue;
        const bitmap = decodeBmp(archive.read(name));
        const png = toRgbaPng(bitmap);
        writeAsset(`${game.key}/chrome/phasebtn_${style}_${phase}.png`, png);
        stats.files++;
        stats.bytes += png.length;
      }
    }
  }
  if (archive.has(`${p}\\duel\\phase\\ph_mask.bmp`)) {
    const bitmap = decodeBmp(archive.read(`${p}\\duel\\phase\\ph_mask.bmp`));
    writeAsset(`${game.key}/chrome/phasebtn_mask.png`, toRgbaPng(bitmap));
    stats.files++;
  }

  // Panel de vida / LP.
  for (const name of archive.find(`${p}\\duel\\life\\`)) {
    if (!name.toLowerCase().endsWith('.bmp')) continue;
    const base = name.split('\\').pop()!;
    const bitmap = decodeBmp(archive.read(name));
    const png = toRgbaPng(bitmap);
    writeAsset(`${game.key}/chrome/life_${base.replace(/\.bmp$/i, '')}.png`, png);
    stats.files++;
    stats.bytes += png.length;
  }

  // Marcos de carta, mazo y cementerio.
  for (const name of archive.find(`${p}\\duel\\card\\`)) {
    if (!name.toLowerCase().endsWith('.bmp')) continue;
    const base = name.split('\\').pop()!;
    const bitmap = decodeBmp(archive.read(name));
    const png = toRgbaPng(bitmap);
    writeAsset(`${game.key}/chrome/card_${base.replace(/\.bmp$/i, '').replace('#', '')}.png`, png);
    stats.files++;
    stats.bytes += png.length;
  }

  // Sombra del mazo sobre matte blanco (la trae card/deck_shadow.bmp).
  // El bucle genérico la deja opaca; se re-escribe con key blanco.
  if (archive.has(`${p}\\duel\\card\\deck_shadow.bmp`)) {
    const bitmap = decodeBmp(archive.read(`${p}\\duel\\card\\deck_shadow.bmp`));
    const pixelCount = bitmap.width * bitmap.height;
    const rgba = new Uint8Array(pixelCount * 4);
    for (let i = 0; i < pixelCount; i++) {
      const r = bitmap.rgb[i * 3];
      const g = bitmap.rgb[i * 3 + 1];
      const b = bitmap.rgb[i * 3 + 2];
      rgba[i * 4] = r;
      rgba[i * 4 + 1] = g;
      rgba[i * 4 + 2] = b;
      rgba[i * 4 + 3] = r === 255 && g === 255 && b === 255 ? 0 : 255;
    }
    writeAsset(`${game.key}/chrome/card_deck_shadow.png`, encodePngRgba(bitmap.width, bitmap.height, rgba));
    stats.files++;
  }

  // Panel de detalle izquierdo (230x600): marco + canisters + orbe.
  if (archive.has(`${p}\\duel\\detail\\detail.bmp`)) {
    const bitmap = decodeBmp(archive.read(`${p}\\duel\\detail\\detail.bmp`));
    writeAsset(`${game.key}/chrome/detail.png`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
    stats.files++;
  }

  // Scrollbar del panel: columnas x0..15 track de piedra sobre matte negro.
  if (archive.has(`${p}\\duel\\detail\\scroll_bar.bmp`)) {
    const bitmap = decodeBmp(archive.read(`${p}\\duel\\detail\\scroll_bar.bmp`));
    const pixelCount = bitmap.width * bitmap.height;
    const rgba = new Uint8Array(pixelCount * 4);
    for (let i = 0; i < pixelCount; i++) {
      const r = bitmap.rgb[i * 3];
      const g = bitmap.rgb[i * 3 + 1];
      const b = bitmap.rgb[i * 3 + 2];
      rgba[i * 4] = r;
      rgba[i * 4 + 1] = g;
      rgba[i * 4 + 2] = b;
      rgba[i * 4 + 3] = r === 0 && g === 0 && b === 0 ? 0 : 255;
    }
    writeAsset(`${game.key}/chrome/detail_scroll.png`, encodePngRgba(bitmap.width, bitmap.height, rgba));
    stats.files++;
  }

  // Divisor de stats del panel (line.bmp 177x1 blanco puro).
  if (archive.has(`${p}\\duel\\detail\\line.bmp`)) {
    const bitmap = decodeBmp(archive.read(`${p}\\duel\\detail\\line.bmp`));
    writeAsset(`${game.key}/chrome/detail_line.png`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
    stats.files++;
  }

  // Fuentes bitmap de stats/conteos (matte verde 141,179,40).
  for (const name of archive.find(`${p}\\duel\\font\\`)) {
    if (!name.toLowerCase().endsWith('.bmp')) continue;
    const base = name.split('\\').pop()!;
    if (!/fontm|fonts/.test(base)) continue; // damage00 es 4bpp; no lo usamos
    try {
      const bitmap = decodeBmp(archive.read(name));
      writeAsset(`${game.key}/chrome/font_${base.replace(/\.bmp$/i, '')}.png`, toRgbaPng(bitmap));
      stats.files++;
    } catch (err) {
      console.log(`  aviso: font ${base} omitida (${err instanceof Error ? err.message : err})`);
    }
  }

  // Cristal de LP y agua (opacos; el agua se dibuja recortada bajo el cristal).
  for (const name of [`${p}\\duel\\life\\lp_crystal.bmp`, `${p}\\duel\\life\\lp_water.bmp`]) {
    if (!archive.has(name)) continue;
    const base = name.split('\\').pop()!;
    const bitmap = decodeBmp(archive.read(name));
    writeAsset(`${game.key}/chrome/life_${base.replace(/\.bmp$/i, '')}.png`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
    stats.files++;
  }

  // Cristal con alfa (formato .yga) o en PNG plano.
  if (archive.has(`${p}\\duel\\life\\lp_crystal.png`)) {
    writeAsset(`${game.key}/chrome/life_lp_crystal.png`, archive.read(`${p}\\duel\\life\\lp_crystal.png`));
    stats.files++;
  }
  if (archive.has(`${p}\\duel\\life\\lp_crystal.yga`)) {
    const img = decodeYga(archive.read(`${p}\\duel\\life\\lp_crystal.yga`));
    writeAsset(`${game.key}/chrome/life_lp_crystal.png`, encodePngRgba(img.width, img.height, bgraToRgba(img.bgra)));
    stats.files++;
  }

  // Dorso oficial de carta (card_ura.bmp es placeholder de arte y el BACK).
  if (archive.has('card\\card_ura.bmp')) {
    const bitmap = decodeBmp(archive.read('card\\card_ura.bmp'));
    writeAsset(`${game.key}/cards/back.png`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
    stats.files++;
    if (archive.has('mini\\card_ura.bmp')) {
      const mini = decodeBmp(archive.read('mini\\card_ura.bmp'));
      writeAsset(`${game.key}/mini/back.png`, encodePngRgb(mini.width, mini.height, mini.rgb));
      stats.files++;
    }
  }
}

// ---------------------------------------------------------------------------
// Chrome del constructor de deck ({p}\deck_c) — paridad con DeckEditorActivity
// + ChromeArt: mismo keying por asset (plain / verde exacto / auto-key por
// esquinas 2x2) más los composites que Android calcula en runtime y aquí se
// hornean (slot oval del baúl, flechas de swap con blendArrow, cropMatte de
// los diálogos, celdas 16x16 de icon_zokusei).
// ---------------------------------------------------------------------------

const DECK_GREEN_KEY: readonly [number, number, number] = [0, 255, 0];
/** Matte de Joey en kaban.bmp (el mismo de las tiras de iconos). */
const DECK_ICON_MATTE: readonly [number, number, number] = [85, 255, 0];
const DECK_MAGENTA_KEY: readonly [number, number, number] = [255, 0, 255];
/** Matte medido de icon_zokusei (esquinas 85,255,0 en los tres juegos). */
const DECK_ZOKUSEI_KEY: readonly [number, number, number] = [85, 255, 0];

function subBitmap(bitmap: Bitmap, x: number, y: number, w: number, h: number): Bitmap {
  const rgb = new Uint8Array(w * h * 3);
  for (let row = 0; row < h; row++) {
    for (let col = 0; col < w; col++) {
      const src = ((y + row) * bitmap.width + (x + col)) * 3;
      const dst = (row * w + col) * 3;
      rgb[dst] = bitmap.rgb[src];
      rgb[dst + 1] = bitmap.rgb[src + 1];
      rgb[dst + 2] = bitmap.rgb[src + 2];
    }
  }
  return { width: w, height: h, rgb };
}

function pngPlain(bitmap: Bitmap): Uint8Array {
  return encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb);
}

/** Chroma key exacto, sin tolerancia (ChromeArt.chromaKey). */
function pngKeyed(bitmap: Bitmap, key: readonly [number, number, number]): Uint8Array {
  const pixelCount = bitmap.width * bitmap.height;
  const rgba = new Uint8Array(pixelCount * 4);
  for (let i = 0; i < pixelCount; i++) {
    const r = bitmap.rgb[i * 3];
    const g = bitmap.rgb[i * 3 + 1];
    const b = bitmap.rgb[i * 3 + 2];
    rgba[i * 4] = r;
    rgba[i * 4 + 1] = g;
    rgba[i * 4 + 2] = b;
    rgba[i * 4 + 3] = r === key[0] && g === key[1] && b === key[2] ? 0 : 255;
  }
  return encodePngRgba(bitmap.width, bitmap.height, rgba);
}

/**
 * ChromeArt.loadAutoKeyed: bloques 2x2 en las cuatro esquinas. Verde o
 * magenta EXACTO presente en algunas esquinas (las demás no vetan) → esa
 * es la clave; ambas presentes o ninguna → plain.
 */
function autoKeyOf(bitmap: Bitmap): readonly [number, number, number] | null {
  let green = false;
  let magenta = false;
  const w = bitmap.width;
  const h = bitmap.height;
  const corners: Array<[number, number]> = [
    [0, 0],
    [w - 2, 0],
    [0, h - 2],
    [w - 2, h - 2],
  ];
  for (const [cx, cy] of corners) {
    for (let dy = 0; dy < 2; dy++) {
      for (let dx = 0; dx < 2; dx++) {
        const i = ((cy + dy) * w + (cx + dx)) * 3;
        const r = bitmap.rgb[i];
        const g = bitmap.rgb[i + 1];
        const b = bitmap.rgb[i + 2];
        if (r === DECK_GREEN_KEY[0] && g === DECK_GREEN_KEY[1] && b === DECK_GREEN_KEY[2]) green = true;
        if (r === DECK_MAGENTA_KEY[0] && g === DECK_MAGENTA_KEY[1] && b === DECK_MAGENTA_KEY[2]) magenta = true;
      }
    }
  }
  if (green && !magenta) return DECK_GREEN_KEY;
  if (magenta && !green) return DECK_MAGENTA_KEY;
  return null;
}

/** DeckEditorActivity.cropMatte: recorta el matte de los bordes laterales. */
function cropMatte(bitmap: Bitmap): Bitmap {
  if (bitmap.width <= 4) return bitmap;
  return subBitmap(bitmap, 2, 0, bitmap.width - 4, bitmap.height);
}

/**
 * DeckEditorActivity.blendArrow: alfa derivado de luminosidad/color,
 * compuesto sobre el pergamino opaco 0xFFEAD5A8 (salida opaca).
 */
function blendArrowPng(bitmap: Bitmap): Uint8Array {
  const w = bitmap.width;
  const h = bitmap.height;
  const rgb = new Uint8Array(w * h * 3);
  for (let i = 0; i < w * h; i++) {
    const r = bitmap.rgb[i * 3];
    const g = bitmap.rgb[i * 3 + 1];
    const b = bitmap.rgb[i * 3 + 2];
    const lum = 0.299 * r + 0.587 * g + 0.114 * b;
    const dark = Math.min(1, Math.max(0, (200 - lum) / 60));
    const magenta = Math.min(1, Math.max(0, (r - g - 45) / 60));
    const a = lum > 232 ? 0 : Math.max(dark, magenta);
    rgb[i * 3] = Math.round(a * r + (1 - a) * 0xea);
    rgb[i * 3 + 1] = Math.round(a * g + (1 - a) * 0xd5);
    rgb[i * 3 + 2] = Math.round(a * b + (1 - a) * 0xa8);
  }
  return encodePngRgb(w, h, rgb);
}

function extractDeckChrome(archive: Archive, game: GameConfig, stats: ExtractionStats): void {
  const base = `${game.prefix}\\deck_c`;
  const read = (rel: string): Bitmap | null => {
    const name = `${base}\\${rel}`;
    if (!archive.has(name)) return null;
    return decodeBmp(archive.read(name));
  };
  const emit = (file: string, png: Uint8Array): void => {
    writeAsset(`${game.key}/chrome/${file}`, png);
    stats.files++;
    stats.bytes += png.length;
  };

  // Pergamino: kabegami_c_2 en kaiba, kabegami_c en el resto (Games.deckWallpaper).
  const wallpaper = game.key === 'kaiba'
    ? read('kabegami\\kabegami_c_2.bmp') ?? read('kabegami\\kabegami_c.bmp')
    : read('kabegami\\kabegami_c.bmp');
  if (wallpaper) emit('deck_wallpaper.png', pngPlain(wallpaper));

  // Panel izquierdo pintado (kabegami_l, español primero: _s → plain → _e).
  const left =
    read('kabegami\\kabegami_l_s.bmp') ??
    read('kabegami\\kabegami_l.bmp') ??
    read('kabegami\\kabegami_l_e.bmp');
  if (left) emit('deck_left.png', pngPlain(left));

  // Columna izquierda: kaban + slot oval + flechas de swap + borde derecho.
  const kaban = read('kabegami\\kaban.bmp');
  if (kaban) {
    emit('deck_kaban.png', pngKeyed(kaban, DECK_ICON_MATTE));
    if (kaban.height >= 92) emit('deck_kaban_slot.png', pngKeyed(subBitmap(kaban, 29, 35, 94, 57), DECK_ICON_MATTE));
    if (kaban.width >= 38 && kaban.height >= 32) {
      emit('deck_swap_arrows.png', blendArrowPng(subBitmap(kaban, 4, 4, 34, 28)));
    }
  }
  const right = read('kabegami\\right.bmp');
  if (right) emit('deck_right.png', pngKeyed(right, DECK_GREEN_KEY));

  // Scrollbar: clave verde exacta (bar_long nunca se dibuja; paridad).
  for (const [file, rel] of [
    ['deck_bar_up.png', 'kabegami\\bar_up.bmp'],
    ['deck_bar_down.png', 'kabegami\\bar_down.bmp'],
    ['deck_bar_long.png', 'kabegami\\bar_long.bmp'],
    ['deck_kaban_bar.png', 'kabegami\\kaban_bar.bmp'],
  ] as const) {
    const bm = read(rel);
    if (bm) emit(file, pngKeyed(bm, DECK_GREEN_KEY));
  }

  // Gemas de atributo: celdas 16x16 con el matte (85,255,0) transparente.
  const zokusei = read('icon\\icon_zokusei.bmp');
  if (zokusei) {
    for (let i = 0; i * 16 + 16 <= zokusei.width && i < 10; i++) {
      emit(`deck_zokusei_${i}.png`, pngKeyed(subBitmap(zokusei, i * 16, 0, 16, 16), DECK_ZOKUSEI_KEY));
    }
  }

  // Botones EXPORTAR/IMPORTAR/ATRÁS idle+push: auto-key por esquinas.
  for (const [name, idle, push] of [
    ['export', 'deck_export_idle.png', 'deck_export_push.png'],
    ['import', 'deck_import_idle.png', 'deck_import_push.png'],
    ['back', 'deck_back_idle.png', 'deck_back_push.png'],
  ] as const) {
    for (const [suffix, file] of [
      ['_1_s', idle],
      ['_2_s', push],
    ] as const) {
      const bm =
        read(`kabegami\\${name}${suffix}.bmp`) ??
        read(`kabegami\\${name}${suffix.replace('_s', '')}.bmp`) ??
        read(`kabegami\\${name}${suffix.replace('_s', '_e')}.bmp`);
      if (bm) {
        const key = autoKeyOf(bm);
        emit(file, key ? pngKeyed(bm, key) : pngPlain(bm));
      }
    }
  }

  // Diálogos: w_success/w_warning plain + cropMatte; arte OK solo yugi.
  const success =
    read('export\\w_success_s.bmp') ?? read('export\\w_success.bmp') ?? read('export\\w_success_e.bmp');
  if (success) emit('deck_w_success.png', pngKeyed(cropMatte(success), DECK_GREEN_KEY));
  const warning =
    read('warning\\w_warning_s.bmp') ?? read('warning\\w_warning.bmp') ?? read('warning\\w_warning_e.bmp');
  if (warning) emit('deck_w_warning.png', pngKeyed(cropMatte(warning), DECK_GREEN_KEY));
  const okIdle = read('export\\success_o_1.bmp');
  if (okIdle) emit('deck_ok_idle.png', pngPlain(okIdle));
  const okPush = read('export\\success_o_2.bmp');
  if (okPush) emit('deck_ok_push.png', pngPlain(okPush));
}

interface GeneratedDeck {
  name: string;
  main: number[];
  fusion: number[];
}

function extractDecks(
  archive: Archive,
  game: GameConfig,
  installRoot: string,
): { player: { main: number[]; fusion: number[] }; cpu: GeneratedDeck[] } {
  const playerPath = join(installRoot, game.installDir, 'Deck.ydc');
  const playerRaw = readFileSync(playerPath);
  const player = parseYdc(new Uint8Array(playerRaw));

  const cpu: GeneratedDeck[] = [];
  for (const name of archive.names()) {
    if (!name.toLowerCase().endsWith('.ydc')) continue;
    if (!name.toLowerCase().startsWith(`${game.prefix}\\file\\`)) continue;
    const deck = parseYdc(archive.read(name));
    cpu.push({
      name: name.split('\\').pop()!.replace(/\.ydc$/i, ''),
      main: deck.main,
      fusion: deck.fusion,
    });
  }
  cpu.sort((a, b) => a.name.localeCompare(b.name));

  return {
    player: { main: player.main, fusion: player.fusion },
    cpu,
  };
}

/**
 * Modo Tutorial: guiones .ydr, menú, bustups, ventanas de diálogo y las tablas
 * de texto DLG (español, el idioma del port) al content pack.
 * Evidencia: L42/L62 (verbos del dispatcher), L43 (dlg_text/indx), manifiestos
 * tutorial/menu.txt, bustup_l.txt, back.txt.
 */
function extractTutorial(archive: Archive, game: GameConfig, stats: ExtractionStats): void {
  const p = game.prefix;
  // Guiones: y\file\tutorialN.ydr (Kaiba tiene 6, Yugi 4).
  for (const name of archive.find(`${p}\\file\\tutorial`)) {
    if (!name.toLowerCase().endsWith('.ydr')) continue;
    const out = name.split('\\').pop()!.replace(/\.ydr$/i, '');
    writeAsset(`${game.key}/tutorial/${out}.ydr`, archive.read(name));
    stats.files++;
  }
  // Menú en español (menu_s): fondo, 4 items idle/selected y END.
  for (const name of archive.find(`${p}\\tutorial\\menu_s\\`)) {
    if (!name.toLowerCase().endsWith('.bmp')) continue;
    const bitmap = decodeBmp(archive.read(name));
    const out = name.split('\\').pop()!.replace(/^t_/, '').replace(/\.bmp$/i, '');
    writeAsset(`${game.key}/tutorial/menu_${out}.png`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
    stats.files++;
  }
  // Bustups (retratos, bocas, null) y ventanas de diálogo (fuki).
  for (const name of archive.find(`${p}\\tutorial\\bustup\\`)) {
    const lower = name.toLowerCase();
    const base = name.split('\\').pop()!;
    if (lower.endsWith('.bmp')) {
      const bitmap = decodeBmp(archive.read(name));
      writeAsset(`${game.key}/tutorial/bustup_${base.replace(/\.bmp$/i, '')}.png`, pngKeyed(bitmap, DECK_GREEN_KEY));
      stats.files++;
    } else if (lower.endsWith('.yga')) {
      const yga = decodeYga(archive.read(name));
      writeAsset(`${game.key}/tutorial/bustup_${base.replace(/\.yga$/i, '')}.png`, encodePngRgba(yga.width, yga.height, bgraToRgba(yga.bgra)));
      stats.files++;
    }
  }
  for (const name of archive.find(`${p}\\tutorial\\fuki\\`)) {
    const lower = name.toLowerCase();
    const base = name.split('\\').pop()!;
    if (lower.endsWith('.bmp')) {
      const bitmap = decodeBmp(archive.read(name));
      writeAsset(`${game.key}/tutorial/fuki_${base.replace(/\.bmp$/i, '')}.png`, encodePngRgb(bitmap.width, bitmap.height, bitmap.rgb));
      stats.files++;
    } else if (lower.endsWith('.yga')) {
      const yga = decodeYga(archive.read(name));
      writeAsset(`${game.key}/tutorial/fuki_${base.replace(/\.yga$/i, '')}.png`, encodePngRgba(yga.width, yga.height, bgraToRgba(yga.bgra)));
      stats.files++;
    }
  }
  // Tablas de texto DLG en español (L43): indx = offsets u32, text = cp1252.
  for (const [src, out] of [
    [`bin#\\dlg_textspa.bin`, 'dlg_text.bin'],
    [`bin#\\dlg_indxspa.bin`, 'dlg_indx.bin'],
  ] as const) {
    if (!archive.has(src)) continue;
    writeAsset(`${game.key}/tutorial/${out}`, archive.read(src));
    stats.files++;
  }
}

function formatIds(ids: number[]): string {
  return `[${ids.join(',')}]`;
}

interface GameOutput {
  key: GameConfig['key'];
  cards: CardRecord[];
  artById: Record<number, string>;
  player: { main: number[]; fusion: number[] };
  cpu: GeneratedDeck[];
}

const outputs: GameOutput[] = [];
const stats: ExtractionStats = { files: 0, bytes: 0 };

for (const game of GAMES) {
  if (onlyGame && onlyGame !== game.key) continue;

  const dataPath = join(installRoot, game.installDir, 'Data.dat');
  console.log(`\n=== ${game.key} (${dataPath})`);
  const archive = Archive.fromFile(dataPath);
  const catalog = loadCatalog(archive);
  console.log(`  registros: ${catalog.length}`);

  const pool = catalog.filter((card) => (card.pack & game.activeTags) !== 0);
  console.log(`  pool del juego: ${pool.length}`);

  const artFiles = [...new Set(pool.map((card) => card.art))];
  console.log(`  archivos de arte unicos: ${artFiles.length}`);

  if (!chromeOnly) {
    extractCardArt(archive, game, artFiles, stats);
  }
  extractChrome(archive, game, stats);
  extractDeckChrome(archive, game, stats);

  extractTutorial(archive, game, stats);

  const decks = extractDecks(archive, game, installRoot);
  console.log(`  mazo del jugador: ${decks.player.main.length} cartas`);
  console.log(`  mazos CPU: ${decks.cpu.length}`);

  const artById: Record<number, string> = {};
  for (const card of pool) artById[card.id] = card.art;

  outputs.push({
    key: game.key,
    cards: catalog,
    artById,
    player: decks.player,
    cpu: decks.cpu,
  });
}

// ---------------------------------------------------------------- catalogo

const allCards = outputs[0]?.cards ?? [];
const globalById = new Map<number, CardRecord>();
for (const card of allCards) globalById.set(card.id, card);

function cardLine(card: CardRecord): string {
  const name = JSON.stringify(card.nameEs || card.name);
  const nameEn = JSON.stringify(card.name);
  const desc = JSON.stringify(card.descriptionEs || card.description);
  const descEn = JSON.stringify(card.description);
  return `  { id: ${card.id}, name: ${name}, nameEn: ${nameEn}, attribute: ${card.attribute}, attributeName: ${JSON.stringify(card.attributeName)}, level: ${card.level}, type: ${JSON.stringify(card.typeName)}, subtype: ${JSON.stringify(card.subtype)}, atk: ${card.atk}, def: ${card.def}, isSpell: ${card.isSpell}, isTrap: ${card.isTrap}, description: ${desc}, descriptionEn: ${descEn} },`;
}

const lines: string[] = [];
lines.push('// GENERATED FILE - do not edit by hand.');
lines.push('// Source: tools/extract/extract.ts reading the installed Data.dat archives.');
lines.push('// Card ids, names, stats and art mapping come from bin#/card_*.bin + card/list_card.txt.');
lines.push('');
lines.push('export interface GeneratedCard {');
lines.push('  id: number;');
lines.push('  name: string;');
lines.push('  nameEn: string;');
lines.push('  attribute: number;');
lines.push('  attributeName: string;');
lines.push('  level: number;');
lines.push('  type: string;');
lines.push('  subtype: string;');
lines.push('  atk: number;');
lines.push('  def: number;');
lines.push('  isSpell: boolean;');
lines.push('  isTrap: boolean;');
lines.push('  description: string;');
lines.push('  descriptionEn: string;');
lines.push('}');
lines.push('');
lines.push('export type GameKey = \'yugi\' | \'kaiba\' | \'joey\';');
lines.push('');
lines.push('export const CARDS: GeneratedCard[] = [');
for (const card of allCards) lines.push(cardLine(card));
lines.push('];');
lines.push('');

for (const output of outputs) {
  const poolIds = Object.keys(output.artById)
    .map((id) => Number(id))
    .sort((a, b) => a - b);
  lines.push(`export const POOL_${output.key.toUpperCase()}: number[] = ${formatIds(poolIds)};`);
}
lines.push('');

lines.push('export const ART_BY_GAME: Record<GameKey, Record<number, string>> = {');
for (const output of outputs) {
  const entries = Object.entries(output.artById)
    .sort((a, b) => Number(a[0]) - Number(b[0]))
    .map(([id, art]) => `${id}: ${JSON.stringify(art.replace(/\.bmp$/i, ''))}`)
    .join(', ');
  lines.push(`  ${output.key}: { ${entries} },`);
}
lines.push('};');
lines.push('');

lines.push('export interface DeckData { main: number[]; fusion: number[]; }');
lines.push('');
lines.push('export const PLAYER_DECKS: Record<GameKey, DeckData> = {');
for (const output of outputs) {
  lines.push(
    `  ${output.key}: { main: ${formatIds(output.player.main)}, fusion: ${formatIds(output.player.fusion)} },`,
  );
}
lines.push('};');
lines.push('');

lines.push('export const CPU_DECKS: Record<GameKey, { name: string; main: number[]; fusion: number[] }[]> = {');
for (const output of outputs) {
  const decks = output.cpu
    .map(
      (deck) =>
        `{ name: ${JSON.stringify(deck.name)}, main: ${formatIds(deck.main)}, fusion: ${formatIds(deck.fusion)} }`,
    )
    .join(', ');
  lines.push(`  ${output.key}: [${decks}],`);
}
lines.push('};');
lines.push('');

ensureDir(dirname(generatedPath));
writeFileSync(generatedPath, lines.join('\n'));
console.log(`\nCatalogo generado: ${generatedPath}`);
console.log(`Assets: ${stats.files} archivos, ${(stats.bytes / 1024 / 1024).toFixed(1)} MB`);
