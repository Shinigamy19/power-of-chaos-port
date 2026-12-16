// Interfaz de usuario TypeScript puro sobre canvas virtual 800×600 (resolución nativa original).
// Renderiza con los assets reales extraídos de Data.dat (PNG en assets/<game>/...).
// Si un asset no cargó, dibuja un fallback vectorial para que el duelo siga jugable.
// Superficie disjunta de Android.
import {
  DuelState, newDuel, PHASES, nextPhase, endTurn, enterBattle, enterMain2, attack, cardAtk, cardDef, canAttackNow,
  normalSummon, setMonster, setSpellTrap, surrender,
  changeBattlePosition, duelResult, pendingTriggers, resolveTriggerWindow,
  activateSetTrap, activateSelfTrigger, chooseFlipTarget,
  activateHandSpell, activateMonsterEffect, activateContinuousTrap,
  fusionOptions, fusionSummon, findEquip, equipTargets, findRitual, planRitual, targetChoices, rescueCandidates,
  isContinuousSpell, isContinuousTrap, Continuous, continuousActive,
  tributesFor, requirementMet, POLYMERIZATION_ID, MAX_FIELD, MAX_ST,
  type CardInstance, type Player, type FusionMaterialRef,
} from './duel.js';
import { effectTable, EffectTiming, OpKind } from './effects.js';
import { isFieldSpell } from './terrain.js';
import {
  newTutorialState, renderTutorial, tickTutorial, handleTutorialClick,
  handleTutorialKey, confirmTutorialSelection, type TutorialUiState,
} from './tutorial-ui.js';
import { handPickRows, handPickIndexAt, handPickChoice } from './hand-pick.js';
import {
  LAN_BACK, LAN_BROWSE, LAN_CANCEL, LAN_GAME_LEFT, LAN_GAME_RIGHT, LAN_HANDS, LAN_HOST, LAN_LEAVE,
  LAN_NAME, LAN_PANEL, LAN_RECONNECT, LAN_REFRESH, LAN_RELAY, LAN_REMATCH, LAN_REMATCH_ACCEPT,
  LAN_REMATCH_DECLINE, LAN_RESULT_BACK, LAN_ROOM_ROWS, lanHandRect, lanRoomRow, type LanRect,
} from './lan-layout.js';
import { OnlineLobby } from './lobby.js';
import { type OnlineSession, type DuelAction, type DuelStartConfig } from './online-session.js';

/** S9: exe terrain table (terrain.cpp:15-21) -> the shipped field art. */
const FIELD_ART: Readonly<Record<number, string>> = {
  329: 'chrome/field_fie_mori.png',
  330: 'chrome/field_fie_kouya.png',
  331: 'chrome/field_fie_yama.png',
  332: 'chrome/field_fie_sougen.png',
  333: 'chrome/field_fie_umi.png',
  334: 'chrome/field_fie_yami.png',
};
import { Game } from './catalog.js';
import { getCardArtAsset, getCardName, getCardDescription, lookupCard, gameKey, allCards, loadSavedDeck, loadOptions, saveOptions, saveDeck, loadCollection, addToCollection, getRewardPool, type GameOptions, poolMaskById, gameBit, editorMaps, type EditorMaps, loadWorkingDeck, loadCollectionMap, saveCollectionMap, topUpCollection, saveWorkingDeck, decodeImportedDeck, encodeExportDeck, starterDeck, deckPlanNotice, getLastDeckNotice, getCpuDecks, loadOpponentProgress, saveOpponentProgress } from './content.js';
import { canvasInlineStyle, loadOriginalAspect, saveOriginalAspect } from './aspect.js';
import { drawMod } from './ui-random.js';
import { afterDuel, deckName, NEW_PROGRESS } from './opponent-chooser.js';
import { TRUNK, trunkScroll, trunkThumbTop, trunkRowAt, trunkRowTop, trunkTopZoneItem, trunkMaxFirst } from './trunk.js';
import { FxSystem, DUEL_FX_ASSETS, type FxDraw, type FxAnchor } from './fx.js';
import { duelCursorFor } from './cursor.js';
import { affectIcon, affectAlpha } from './affect-icons.js';
import { duelStartDim, duelStartAlpha, duelStartScale } from './duel-start.js';
import { victoryFrame, victoryBubble, VictoryFxTimeline, VictoryPhase } from './victory-fx.js';
import { ritualPickChoice, ritualPickTotal, type RitualCandidate } from './ritual-pick.js';
import { reviveCode, reviveMaxScroll, revivePageStart, reviveThumbX, REVIVE_LIST, type ReviveTarget } from './revive-pick.js';
import { offerChoice } from './offer-pick.js';
import { twoProngedChoice } from './two-pronged.js';
import { selfTargetChoice } from './self-target.js';
import { gravePanel, listRowText, type GravePanel } from './grave-viewer.js';
import {
  allListAssets, frameOrigin, graveFrame, graveScroll, selectFrame, selectScroll,
  type FrameArt, type ScrollArt,
} from './list-assets.js';
import { flipPrompt } from './flip-prompt.js';
import { DIALOG, twoProngedPrompt, tributePrompt } from './dialog-text.js';
import { collectionFooter, deckMagnifierFooter } from './collection-card.js';
import { bubbleLayout } from './popup-bubble.js';
import { toggleFusionPick, fusionPickReady, fusionPickHint } from './fusion-pick.js';
import { dealState } from './deal.js';
import { TurnBannerPresenter, TURN } from './turn-banner.js';
import { AudioPlayer } from './audio.js';
import { coinFrame, coinTicks, COIN_TICK_MS, COIN_SOUND_TICK, type CoinOp } from './coin-fx.js';
import { createStartScene, nextLine, sceneLayers, elapsedMs, shouldAdvance, TALK_PERIOD_MS, type StartScene } from './start.js';
import { SCENE_WIPE_STEP, SCENE_WIPE_TICKS, wipeKeptSpan } from './scene-wipe.js';
import { RpsCarousel, backgroundTiles, HAND_BASE, HAND_SLOTS, EYE_SLOTS, AI_REVEAL, PLAYER_REVEAL, REVEAL_PANEL, WIN_BANNER, FIRST_CHOICE, SECOND_CHOICE, beltFrame, labelSlot, handsTop, choiceRect, choiceWalls, type Hand } from './rps.js';
import { DeckEditorPresenter, DeckValidator, DeckStore, DeckBytes, browserStorage, type DeckCategory, type DeckModel, type DetailRow, type LoadResult } from './deck.js';
import {
  type ReplayStorage, type ReplayEntry, type ReplayData,
  serializeReplay, listReplays, loadReplay, saveReplay, replayLabel,
  makeReplayFileName, uniqueReplayName,
} from './replay.js';

const SURFACE_WIDTH = 1280;
const SURFACE_HEIGHT = 720;
// Full-bleed 16:9 (L38 Android): posiciones con sx=1.6/sy=1.2,
// tamaños de sprites/texto con escala uniforme sy=1.2 (sin deformar).
const SC_X = 1.6;
const SC_Y = 1.2;
const kMonsterRebornId = 1008; // RevivePresenter.MONSTER_REBORN_ID
const kSpearCretinId = 1116; // D12: OnDestroyedSelf -> ReviveBothGraveyards
const kRigrasLeeverId = 1256; // D12: OnFlipSelf -> DiscardEachOtherHand (pick from the OTHER hand)
// PickPresenter.BOOST_IDS: Reinforcements / Castle Walls (choice = 1 + zona propia).
const BOOST_TRAP_IDS = new Set([1015, 1016]);
const TWO_PRONGED_ID = 1005; // PickPresenter.TWO_PRONGED_ID
// Android activateSelfWindow: Aqua Spirit / Garuda / Invitation to a Dark Sleep.
const SELF_TARGET_IDS = new Set([1517, 1519, 1332]);
const SX = (v: number) => v * SC_X;
const SY = (v: number) => v * SC_Y;
const SS = (v: number) => v * SC_Y;

// --- Layout medido del original 800x600 (DuelFrame del port Android) ------
// detail.bmp 230x600 en (0,0) + fie_normal.bmp 570x600 en (230,0).
const PHASE_CODES = ['dr', 'st', 'm1', 'ba', 'm2', 'en'] as const;
const ZONE_X0 = 330;
const ZONE_W = 77.4;
const ZONE_H = 96;
const OPP_ST_TOP = 87;
const OPP_MON_TOP = 189;
const MY_MON_TOP = 307;
const MY_ST_TOP = 406;
const MINI_W = 50;
const MINI_H = 72;
const HAND_W = 93;
const HAND_H = 135;
const HAND_TOP = 529;
const HAND_CENTRE = 523.5;
const HAND_MAX_PITCH = 111;
const HAND_SPAN = 505;
const OPP_HAND_X0 = 273;
const OPP_HAND_Y = 1;
const OPP_HAND_W = 93;
const OPP_HAND_H = 72;
const OPP_HAND_PITCH = 103;
const PILL_LEFT = 207;
const PILL_TOP = 49;
const PILL_STEP = 82;
const PILL_W = 40;
const PILL_H = 90;
/** How long a notice stays up (the original dialog waits for a tap; the port times out). */
const NOTICE_MS = 2200;
const BANNER_CX = 407;
const BANNER_CY = 290;
// PhaseBannerPresenter.kt:17-18 — centro medido en 4 capturas del original
// (caja asentada x393..656 / y278..320 en 800x600). Distinto del centro de FX.
const PHASE_BANNER_CX = 525;
const PHASE_BANNER_CY = 300;
const LP_DIGIT_W = 22;
const LP_DIGIT_H = 30;
const LP_RIGHT = 222;
const LP_TOP_OPP = 26;
const LP_TOP_ME = 563;
const CRYSTAL_OPP = { x: 28, y: 13, w: 48, h: 43 };
const CRYSTAL_ME = { x: 28, y: 549, w: 48, h: 43 };
const END_CONTROLS = { x: 636, y: 504, w: 160, h: 38 };
const PILE_OPP_DECK = { x: 257, y: 96 };
const PILE_OPP_GY = { x: 735, y: 104 };
const PILE_MY_DECK = { x: 743, y: 416 };
const PILE_MY_GY = { x: 265, y: 424 };
const PILE_CHASSIS_W = 60;
const PILE_CHASSIS_H = 82;
const PILE_PAGES_W = 10;
const DETAIL_CARD = { x: 5, y: 66, w: 200, h: 290 };
const DETAIL_SCROLL = { x: 186, y: 357, w: 21, h: 166 };
const DETAIL_DIVIDER = { x: 7, y: 512, w: 177, h: 1 };
const HAND_LIFT = 60;
const HAND_RAIL = '#5CDCE8';

/** Slots de hit en pantalla: el slot se estira con el campo (sx/sy). */
function slotRect(frame: { x: number; y: number; w: number; h: number }): { x: number; y: number; w: number; h: number } {
  return { x: SX(frame.x), y: SY(frame.y), w: SX(frame.w), h: SY(frame.h) };
}
/** Rect de sprite con escala uniforme: ancla en pantalla, tamaño ×sy. */
function spriteRect(frame: { x: number; y: number; w: number; h: number }): { x: number; y: number; w: number; h: number } {
  return { x: SX(frame.x), y: SY(frame.y), w: SS(frame.w), h: SS(frame.h) };
}

// Botones del título (compartidos por render e hit-test), centrados en 640:
// con x=280/w=320 → SX(x)+SS(w)/2 = 448+192 = 640; ídem ENTRAR con 287.5.
const TITLE_BTN = { x: 280, w: 320, h: 44 } as const;
const TITLE_GAMES = [
  { id: Game.Yugi, name: 'Yugi the Destiny', y: 290 },
  { id: Game.Kaiba, name: 'Kaiba the Revenge', y: 345 },
  { id: Game.Joey, name: 'Joey the Passion', y: 400 },
] as const;
const TITLE_DUELAR = { x: 287.5, w: 300, y: 462, h: 42 } as const;
/** Botones de utilidad del select (esquina superior derecha, px de pantalla). */
const SELECT_TOOLS = [
  { x: 888, y: 14, w: 120, h: 30 }, // Opciones
  { x: 1016, y: 14, w: 120, h: 30 }, // Sonido
  { x: 1144, y: 14, w: 120, h: 30 }, // Sincronizar
] as const;

export interface UI {
  canvas: HTMLCanvasElement;
  ctx: CanvasRenderingContext2D;
  screen: 'select' | 'menu' | 'duelSub' | 'start' | 'rps' | 'duel' | 'options' | 'deck' | 'collection' | 'tournament' | 'replay' | 'tutorial' | 'lan';
  duel: DuelState | null;
  selectedCardId: number | null;
  /** Índice en la mano de la carta seleccionada (con ids repetidos decide cuál se levanta). */
  selectedHandIndex: number | null;
  /** Posición del puntero en píxeles del canvas; null si nunca se movió. */
  pointerX: number | null;
  pointerY: number | null;
  hoveredCardId: number | null;
  inspectedId: number | null;
  inspectedOwner: Game | null;
  /** Zona de la carta inspeccionada: 'field' ⇒ el panel muestra stats efectivos (T34). */
  inspectedZone: 'hand' | 'field' | 'st' | 'other' | null;
  /** S12: cards won this session that still wear the original's NUEVO stamp. */
  newCards: Set<number>;
  selectedGame: Game | null;
  hoveredGame: Game | null;
  hoveredDuelar: boolean;
  images: Map<string, HTMLImageElement>;
  duelGame: Game | null; // juego del jugador (selector de assets)
  /** Juego cuyo menú se muestra ('menu'/'duelSub'/'rps'). */
  menuGame: Game | null;
  /** Mensaje "Próximamente" honesto visible sobre el menú. */
  soonMsg: string | null;
  /** Glow de press sobre una fila del bloque de menú (timestamp ms). */
  pressGlow: { submenu: boolean; row: number; until: number } | null;
  /** Elegida y rival en el RPS-lite (-1 = sin tirar aún). */
  rpsChoice: number;
  rpsCpu: number;
  rpsPhase: 'choose' | 'pickHold' | 'reveal' | 'turn' | 'done';
  /** Timestamp de entrada a la fase RPS actual (para los timers del original). */
  rpsAt: number;
  /** Resultado del RPS y quien empieza el duelo (startingPlayer del original). */
  rpsHumanWins: boolean;
  rpsFirstPlayer: Game | undefined;
  rpsCarousel: RpsCarousel;
  /** Tile bajo el cursor/dedo: mano iluminada con `_2` (RpsActivity.kt:332-336). */
  rpsHeldSlot: number;
  /** Ojo del rival iluminado con `_2` al elegir (RpsActivity.kt:353-357,414). */
  rpsLitEye: number;
  /** Si el ganador eligió ir primero (turn-order del original). */
  rpsChoiceFirst: boolean;
  /** 0 = esperando tap; si no, instante en que la IA elige "primero". */
  rpsAutoAt: number;
  /** Timestamp de la transición blinds al entrar al duelo (520ms, REA). */
  blindsAt: number;
  /** Cartas ya sonadas del reparto inicial (un card_move por carta asentada). */
  dealSounded: number;
  /** Última suma de LP vista, para sonar `life_up` cuando aumenta. */
  lpSumSeen: number;
  /** Última fase dibujada y cuándo cambió — banner con duración (PhaseBannerPresenter). */
  lastDuelPhase: string;
  /** Último toque en el mazo propio (doble toque = rendirse, como Android). */
  lastDeckTapAt: number;
  phaseBannerAt: number;
  /** Rótulo de cambio de turno + banda azul (TurnBannerPresenter). */
  turnBanner: TurnBannerPresenter;
  rpsMsg: string;
  /** Estado del editor de deck exacto S4 (DeckEditorActivity). */
  deckCounts: Map<number, number>;
  fusionCounts: Map<number, number>;
  sideCounts: Map<number, number>;
  deckCategory: DeckCategory;
  deckSideMode: boolean;
  deckPage: number;
  deckAttr: string | null;
  deckAbc: boolean;
  deckSelected: number | null;
  deckDetail: number | null;
  /** Vista ampliada de la carta del panel (DeckEditorActivity.showBigCard). */
  deckBig: number | null;
  deckCollapsed: boolean;
  deckToast: string | null;
  deckToastUntil: number;
  /** First visible trunk item (whole rows; see trunk.ts). */
  deckFirst: number;
  deckDescScroll: number;
  deckDialog: {
    kind: 'success' | 'warning' | 'crossgame';
    title?: string;
    message: string;
    withForce: boolean;
    onOk?: () => void;
    onForce?: () => void;
    onDiscard?: () => void;
  } | null;
  deckInitGame: number | null;
  deckDrag: { x0: number; id: number; dragging: boolean } | null;
  deckSwipe: { x0: number; y0: number; swiped: boolean } | null;
  deckLastTap: { id: number; at: number } | null;
  deckLoaded: DeckModel | null;
  /** Estado de la colección: página. */
  collPage: number;
  /** Vista ampliada de una carta de la colección (CardMagnifier). */
  collBig: number | null;
  /** Torneo: oponentes (índices en getCpuDecks) y ronda actual. */
  tournamentOpponents: number[];
  tournamentRound: number;
  tournamentWins: number;
  tournamentActive: boolean;
  /** Recompensa ya otorgada para el duelo abierto. */
  awarded: boolean;
  /** result ya registrado en OpponentChooser para este duelo (una sola vez). */
  outcomeRecorded: boolean;
  /** Secuencia de victoria del original (fases + respuesta al prompt de replay). */
  victory: { startAt: number; replayAt: number | null; answered: boolean } | null;
  /** Ventana de invocación cuya confirmación SÍ/NO está pendiente (una por ventana). */
  summonPromptFor: DuelState['window'] | null;
  /** Ventana de invocación ya respondida con SÍ (no volver a preguntar). */
  summonPromptDoneFor: DuelState['window'] | null;
  /** Mazo rival elegido para el duelo actual (OpponentChooser del original). */
  chosenOpponentDeck: { main: number[]; fusion: number[] } | null;
  /** Popup de acciones de carta abierto (T38): filas con rects ya calculados. */
  cardPopup: CardPopupState | null;
  /** Selector de tributos de ritual: magia + candidatos ya elegidos. */
  ritualPick: {
    spellId: number;
    spellIndex: number;
    level: number;
    candidates: RitualCandidate[];
    picked: [boolean, number][];
  } | null;
  /** Selector de resurrección de Monster Reborn (RevivePresenter). */
  revivePick: {
    cardId: number;
    targets: ReviveTarget[];
    pending: { index: number; side: number } | null; // null = objetivo, sino posición
    scroll?: number; // primera fila visible del visor genérico (count-5); 0 por defecto
    // D12: 'selfTrigger' = Spear Cretin's own graveyard chooser; its answer
    // goes through activateSelfTrigger while the self window stays open.
    // Monster Reborn keeps the default 'spell' flow unchanged.
    mode?: 'spell' | 'selfTrigger';
  } | null;
  /** Selector de monstruos propios a ofrecer (pickOfferedMonsters). */
  offerPick: { cardId: number; need: number; picked: number[] } | null;
  /**
   * Selector de opción del prompt de activación (1448: atributo 1..6;
   * 962: ATK/DEF). Espeja el prompt que el original muestra al activar.
   */
  optionPick: { cardId: number; choice: number } | null;
  /** Selección de objetivo para Reinforcements/Castle Walls (BOOST_IDS). */
  boostPick: { cardId: number } | null;
  /** Ataque dos puntas (1005): 3 zonas, propia / propia / rival. */
  twoProngedPick: { trapId: number; step: 0 | 1 | 2; a: number; b: number } | null;
  /** Objetivo rival de un trigger propio (Aqua Spirit / Garuda / Invitación). */
  selfTargetPick: { cardId: number } | null;
  /** Visor del cementerio (GravePresenter): panel en engine order. */
  graveViewer: GravePanel | null;
  /** Ventana de flip por batalla: objetivo elegido por el dueño del monstruo. */
  flipPick: { cardId: number } | null;
  /** D12: Rigras Leever — selector de una carta boca abajo de la mano rival. */
  handPick: { cardId: number } | null;
  /** Confirmación SÍ/NO previa a invocar con tributos (SÓLO invocar). */
  tributeConfirm: { cardId: number; need: number } | null;
  /** Selección de zonas propias a ofrecer como tributo. */
  tributePick: { cardId: number; kind: 'summon' | 'set'; need: number; picked: number[] } | null;
  /** Selección manual de materiales de fusión (FusionSelectionPresenter). */
  fusionPick: { resultId: number; need: number; chosen: FusionMaterialRef[]; confirm: boolean } | null;
  /** T31: motor de FX reloj; main.ts lo alimenta con fxEvents y advance(dt). */
  fx: FxSystem;
  /** T31: operaciones data-only del frame actual, resueltas a píxeles por drawFx. */
  fxDraws: FxDraw[];
  /** T31: índice de fxEvents ya enviados a fx (drain incremental en main.ts). */
  fxConsumed: number;
  /** Index into duel.notices already shown, and the message on screen. */
  noticeConsumed: number;
  /** Index into duel.coinFx already started, and the toss on screen (the exe's coin effect). */
  coinConsumed: number;
  coin: { start: number; from: { x: number; y: number }; faces: boolean[]; calledHeads: boolean; sounds: number } | null;
  notice: { text: string; at: number } | null;
  /** T33: escena de discurso previa al RPS (null fuera de esa pantalla). */
  start: StartScene | null;
  /** T3: reproductor de audio (wavs del original); la primera interacción lo desbloquea. */
  audio: AudioPlayer;
  /** T32: visor de repeticiones (solo lectura del log, sin re-drive). */
  replayList: ReplayEntry[];
  replayIndex: number;
  replayDetail: { name: string; text: string } | null;
  replayScroll: number;
  /** Semilla y primer jugador del duelo actual, para la cabecera del replay. */
  replaySeed: number;
  replayStartingPlayer: number;
  /** Ya se guardó el replay del duelo actual (evita duplicados por frame). */
  replayAutoSaved: boolean;
  /** Modo Tutorial (menú + reproducción de guiones); null hasta entrar. */
  tutorial: TutorialUiState | null;
  /** Online lobby (null until the LAN entry opens it). */
  lan: OnlineLobby | null;
  /** Which lobby text field receives keys, if any. */
  lanFocus: 'name' | 'relay' | null;
}

export function createUI(canvas: HTMLCanvasElement): UI {
  canvas.width = SURFACE_WIDTH;
  canvas.height = SURFACE_HEIGHT;
  const ctx = canvas.getContext('2d')!;
  const ui: UI = {
    canvas, ctx, screen: 'select', duel: null,
    selectedCardId: null, selectedHandIndex: null, pointerX: null, pointerY: null,
    hoveredCardId: null, selectedGame: null, hoveredGame: null, hoveredDuelar: false,
    inspectedId: null, inspectedOwner: null, inspectedZone: null,
    images: new Map(), duelGame: null,
    menuGame: null, soonMsg: null, pressGlow: null,
    rpsChoice: -1, rpsCpu: -1, rpsPhase: 'choose', rpsAt: 0, rpsHumanWins: false, rpsFirstPlayer: undefined, rpsMsg: '', blindsAt: 0, dealSounded: 0, lpSumSeen: 0, lastDuelPhase: '', lastDeckTapAt: 0, phaseBannerAt: 0, turnBanner: new TurnBannerPresenter(), rpsCarousel: new RpsCarousel(), rpsHeldSlot: -1, rpsLitEye: -1, rpsChoiceFirst: true, rpsAutoAt: 0, newCards: new Set<number>(),
    deckCounts: new Map(), fusionCounts: new Map(), sideCounts: new Map(),
    deckCategory: 'TODAS', deckSideMode: false, deckPage: 0,
    deckAttr: null, deckAbc: true, deckSelected: null, deckDetail: null, deckBig: null,
    deckCollapsed: true, deckToast: null, deckToastUntil: 0, deckFirst: 0, deckDescScroll: 0,
    deckDialog: null, deckInitGame: null, deckDrag: null, deckSwipe: null,
    deckLastTap: null, deckLoaded: null,
    collPage: 0,
    collBig: null,
    tournamentOpponents: [],
    tournamentRound: 0,
    tournamentWins: 0,
    tournamentActive: false,
    awarded: false,
    outcomeRecorded: false,
    victory: null,
    summonPromptFor: null,
    summonPromptDoneFor: null,
    chosenOpponentDeck: null,
    cardPopup: null,
    ritualPick: null,
    revivePick: null,
    offerPick: null,
    optionPick: null,
    boostPick: null,
    twoProngedPick: null,
    selfTargetPick: null,
    graveViewer: null,
    flipPick: null,
    handPick: null,
    tributeConfirm: null,
    tributePick: null,
    fusionPick: null,
    fx: new FxSystem(),
    fxDraws: [],
    fxConsumed: 0,
    noticeConsumed: 0,
    coinConsumed: 0,
    coin: null,
    notice: null,
    start: null,
    audio: new AudioPlayer(),
    replayList: [],
    replayIndex: 0,
    replayDetail: null,
    replayScroll: 0,
    replaySeed: 0,
    replayStartingPlayer: 0,
    replayAutoSaved: false,
    tutorial: null,
    lan: null,
    lanFocus: null,
  };
  preloadImages(ui);
  return ui;
}

// --- Carga de imágenes ------------------------------------------------------

function assetPath(key: string, rel: string): string {
  return `assets/${key}/${rel}`;
}

function loadImage(ui: UI, path: string): void {
  if (ui.images.has(path)) return;
  const img = new Image();
  img.src = path;
  ui.images.set(path, img);
}

/** Precarga las capas del discurso del rival para que no aparezca vacío:
 *  fxImage las carga lazy y el auto-advance dura 7.4s (T33). */
function preloadStartAssets(ui: UI, game: Game): void {
  for (let line = 0; line < 3; line++) {
    for (let step = 0; step < 24; step++) {
      for (const layer of sceneLayers(game, line, step * TALK_PERIOD_MS, step)) {
        loadImage(ui, assetPath(gameKey(game), `fx/${layer.asset}`));
      }
    }
  }
}

function preloadImages(ui: UI): void {
  for (const key of ['yugi', 'kaiba', 'joey']) {
    loadImage(ui, assetPath(key, 'chrome/title.png'));
    loadImage(ui, assetPath(key, 'chrome/title_bg.png'));
    loadImage(ui, assetPath(key, 'chrome/title_logo.png'));
    loadImage(ui, assetPath(key, 'chrome/menu_main.png'));
    loadImage(ui, assetPath(key, 'chrome/menu_main_press.png'));
    loadImage(ui, assetPath(key, 'chrome/menu_duel.png'));
    loadImage(ui, assetPath(key, 'chrome/menu_duel_joey.png'));
    loadImage(ui, assetPath(key, 'chrome/menu_duel_press.png'));
    loadImage(ui, assetPath(key, 'chrome/field_fie_normal.png'));
  for (const rel of Object.values(FIELD_ART)) loadImage(ui, assetPath(key, rel));
    loadImage(ui, assetPath(key, 'chrome/detail.png'));
    loadImage(ui, assetPath(key, 'chrome/detail_line.png'));
    loadImage(ui, assetPath(key, 'chrome/detail_scroll.png'));
    loadImage(ui, assetPath(key, 'chrome/life_lp_crystal.png'));
    loadImage(ui, assetPath(key, 'chrome/life_lp_water.png'));
    loadImage(ui, assetPath(key, 'chrome/font_duel_fontm.png'));
    loadImage(ui, assetPath(key, 'chrome/font_duel_fonts.png'));
    loadImage(ui, assetPath(key, 'chrome/card_deck_shadow.png'));
    loadImage(ui, assetPath(key, 'cards/back.png'));
    loadImage(ui, assetPath(key, 'mini/back.png'));
    loadImage(ui, assetPath(key, 'chrome/life_lp_123.png'));
    loadImage(ui, assetPath(key, 'chrome/card_deck.png'));
    loadImage(ui, assetPath(key, 'chrome/card_grave.png'));
    loadImage(ui, assetPath(key, 'chrome/card_card_wakul.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_wallpaper.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_left.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_kaban.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_kaban_slot.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_swap_arrows.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_right.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_bar_up.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_bar_down.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_kaban_bar.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_export_idle.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_export_push.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_import_idle.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_import_push.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_back_idle.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_back_push.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_w_success.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_w_warning.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_ok_idle.png'));
    loadImage(ui, assetPath(key, 'chrome/deck_ok_push.png'));
    for (let zi = 0; zi < 10; zi++) {
      loadImage(ui, assetPath(key, `chrome/deck_zokusei_${zi}.png`));
    }
    for (const code of PHASE_CODES) {
      loadImage(ui, assetPath(key, `chrome/phase_${code}_b.png`));
      loadImage(ui, assetPath(key, `chrome/phase_${code}_r.png`));
      // Kaiba no trae phasebtn_s_* (usa b/r panorámicos).
      if (key !== 'kaiba') loadImage(ui, assetPath(key, `chrome/phasebtn_s_${code}.png`));
      loadImage(ui, assetPath(key, `chrome/phasebtn_b_${code}.png`));
      loadImage(ui, assetPath(key, `chrome/phasebtn_r_${code}.png`));
    }
    // Los sprites de efecto se piden lazy en el primer FX; precargarlos evita
    // que el primer summon/ataque muestre el rectángulo de fallback.
    for (const rel of DUEL_FX_ASSETS) loadImage(ui, assetPath(key, `fx/${rel}`));
    // Las cinco piezas de Exodia usan arte de carta real (bajo cards/).
    for (const id of [20, 18, 16, 17, 19]) {
      const a = getCardArtAsset(Game.Yugi, id);
      if (a) loadImage(ui, assetPath(gameKey(a.game), `cards/${a.art}.png`));
    }
    // Arte de la secuencia de fin de duelo (bust_up/win del original).
    for (const pre of ['win', 'lose', 'draw']) {
      for (const suf of ['04_', '03s']) loadImage(ui, assetPath(key, `fx/bust_up/win/${pre}${suf}.png`));
    }
    // Busto y ojos de la pantalla de victoria + frames de boca.
    for (const rel of ['win00_', 'win_e_1', 'win_m_0', 'win_m_1']) {
      loadImage(ui, assetPath(key, `fx/bust_up/win/${rel}.png`));
    }
    // Líneas de diálogo del CPU (el original las muestra en VICTORY).
    for (const owner of ['win', 'lose']) {
      for (let i = 0; i < 3; i++) loadImage(ui, assetPath(key, `fx/bust_up/win/${owner}_f0${i}_s.png`));
    }
    // El empate tiene una línea (draw_f00); draw_f02 es el fallback de Kaiba.
    for (const rel of ['draw_f00_s.png', 'draw_f02_s.png']) {
      loadImage(ui, assetPath(key, `fx/bust_up/win/${rel}`));
    }
    // Pantalla de recompensa (duel/get del original).
    for (const rel of ['you_get_s1', 'card_new_s']) loadImage(ui, assetPath(key, `fx/get/${rel}.png`));
    // Listas del duelo: cada juego nombra distinto sus marcos y su scroll
    // (scripts duel/list/*); precargamos todas las variantes conocidas.
    for (const rel of allListAssets()) loadImage(ui, assetPath(key, rel));
    // Lettering de fin de duelo (duel/effect/duel_*_s del original).
    for (const pre of ['win', 'lose', 'draw']) loadImage(ui, assetPath(key, `fx/effect/duel_${pre}_s.png`));
    // Ventana del prompt de replay (deck_c/replay_s del original).
    loadImage(ui, assetPath(key, 'fx/replay/replay_s/w_replay_q.png'));
  }
}

function ensureCardImage(ui: UI, game: Game, cardId: number): HTMLImageElement | null {
  const asset = getCardArtAsset(game, cardId);
  if (!asset) return null;
  const path = assetPath(gameKey(asset.game), `cards/${asset.art}.png`);
  loadImage(ui, path);
  return ui.images.get(path) ?? null;
}

function ensureMiniImage(ui: UI, game: Game, cardId: number): HTMLImageElement | null {
  const asset = getCardArtAsset(game, cardId);
  if (!asset) return null;
  const path = assetPath(gameKey(asset.game), `mini/${asset.art}.png`);
  loadImage(ui, path);
  return ui.images.get(path) ?? null;
}

function getImage(ui: UI, game: Game, rel: string): HTMLImageElement | null {
  const img = ui.images.get(assetPath(gameKey(game), rel));
  return img && img.complete && img.naturalWidth > 0 ? img : null;
}

// --- Utilidades de dibujo ---------------------------------------------------

function drawRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, color: string | CanvasGradient, filled = true, lineWidth = 2) {
  ctx.beginPath();
  ctx.rect(x, y, w, h);
  if (filled) { ctx.fillStyle = color; ctx.fill(); }
  else { ctx.strokeStyle = color; ctx.lineWidth = lineWidth; ctx.stroke(); }
  ctx.closePath();
}

function drawText(ctx: CanvasRenderingContext2D, text: string, x: number, y: number, color = '#000', size = 16, font = 'monospace') {
  ctx.fillStyle = color;
  ctx.font = `${size}px ${font}`;
  ctx.fillText(text, x, y);
}

function inRect(x: number, y: number, rx: number, ry: number, rw: number, rh: number): boolean {
  return x >= rx && x <= rx + rw && y >= ry && y <= ry + rh;
}

/** Slot de zona en pantalla (hitbox + marco: se estira con el campo). */
function zoneRect(player: number, zone: number, monsterRow: boolean): { x: number; y: number; w: number; h: number } {
  const top = player === 1 ? (monsterRow ? OPP_MON_TOP : OPP_ST_TOP) : (monsterRow ? MY_MON_TOP : MY_ST_TOP);
  const left = ZONE_X0 + zone * ZONE_W;
  return slotRect({ x: left, y: top, w: ZONE_W, h: ZONE_H });
}

function zoneCardRect(slot: { x: number; y: number; w: number; h: number }, withStats: boolean, rotated: boolean): { x: number; y: number; w: number; h: number } {
  const bottom = slot.y + slot.h - (withStats ? 16 : 6) * SC_Y;
  const cx = slot.x + slot.w / 2;
  if (rotated) {
    // Centred on the upright sprite centre (as the original and the Android port do).
    const cy = bottom - SS(MINI_H / 2);
    return { x: cx - SS(MINI_H / 2), y: cy - SS(MINI_W / 2), w: SS(MINI_H), h: SS(MINI_W) };
  }
  return { x: cx - SS(MINI_W / 2), y: bottom - SS(MINI_H), w: SS(MINI_W), h: SS(MINI_H) };
}

function handPitch(count: number): number {
  const n = Math.max(1, Math.min(count, 12));
  if (n <= 1) return 103;
  const span = Math.min((n - 1) * HAND_MAX_PITCH + HAND_W, HAND_SPAN);
  return (span - HAND_W) / (n - 1);
}

function handRowLeft(count: number): number {
  const n = Math.max(1, Math.min(count, 12));
  const span = (n - 1) * handPitch(n) + HAND_W;
  return Math.max(230, Math.min(HAND_CENTRE - span / 2, 794 - span));
}

function handRect(i: number, count: number): { x: number; y: number; w: number; h: number } {
  return { x: SX(handRowLeft(count) + handPitch(count) * i), y: SY(HAND_TOP), w: SS(HAND_W), h: SS(HAND_H) };
}

function oppHandRect(i: number): { x: number; y: number; w: number; h: number } {
  return { x: SX(OPP_HAND_X0 + OPP_HAND_PITCH * i), y: SY(OPP_HAND_Y), w: SS(OPP_HAND_W), h: SS(OPP_HAND_H) };
}

function drawCardImage(
  ui: UI, owner: Game, cardId: number, x: number, y: number, w: number, h: number,
  faceUp: boolean, selected: boolean, hovered: boolean,
): void {
  const { ctx } = ui;
  const back = getImage(ui, owner, 'cards/back.png');
  ctx.save();
  if (selected) { ctx.shadowColor = '#ffd700'; ctx.shadowBlur = 10; }
  else if (hovered) { ctx.shadowColor = '#dda0dd'; ctx.shadowBlur = 6; }
  if (faceUp) {
    const img = ensureCardImage(ui, owner, cardId);
    if (img && img.complete && img.naturalWidth > 0) {
      ctx.drawImage(img, x, y, w, h);
    } else {
      drawRect(ctx, x, y, w, h, '#f5f5f5', true);
      drawRect(ctx, x, y, w, h, '#000', false, 2);
      drawText(ctx, getCardName(cardId).slice(0, 12), x + 4, y + 16, '#000', 10);
      drawText(ctx, `#${cardId}`, x + 4, y + h - 6, '#000', 10);
    }
  } else if (back) {
    ctx.drawImage(back, x, y, w, h);
  } else {
    drawRect(ctx, x, y, w, h, '#2b2b4a', true);
    drawRect(ctx, x, y, w, h, '#d4af37', false, 2);
    drawText(ctx, '?', x + w / 2 - 6, y + h / 2 + 7, '#fff', 24);
  }
  ctx.restore();
  if (selected) { ctx.strokeStyle = '#ffd700'; ctx.lineWidth = 3; ctx.strokeRect(x, y, w, h); }
  else if (hovered) { ctx.strokeStyle = '#dda0dd'; ctx.lineWidth = 2; ctx.strokeRect(x, y, w, h); }
}

// Dígitos LP con life_lp_123.png (10 glifos 22x30, alineados a X=222).
// Under la full-bleed, los dígitos son hijos del detail.bg → se estiran
// con sx/sy (igual que los canisters pintados).
function drawLp(ui: UI, game: Game, lp: number, top: number): void {
  const { ctx } = ui;
  // `top` viene en el marco 800x600 (FrameMapper.kt:222-223: 26 / 563) y el
  // canvas es 1280x720: sin SY los dígitos de abajo caían dentro del panel.
  const topS = SY(top);
  const clamped = Math.max(0, Math.min(99999, lp));
  const text = String(clamped);
  const img = getImage(ui, game, 'chrome/life_lp_123.png');
  if (!img) {
    drawText(ctx, text, SX(LP_RIGHT - 5 * LP_DIGIT_W), topS + SS(22), '#0f0', SS(20));
    return;
  }
  const cellW = img.naturalWidth / 10;
  const first = 5 - text.length;
  for (let k = 0; k < text.length; k++) {
    const d = text.charCodeAt(k) - 48;
    const slot = first + k;
    const left = SX(LP_RIGHT - 5 * LP_DIGIT_W + slot * LP_DIGIT_W);
    ctx.drawImage(img, d * cellW, 0, cellW, img.naturalHeight, left, topS, SX(LP_DIGIT_W), SY(LP_DIGIT_H));
  }
}

/** Recorte del interior del cristal (alpha<200), en pixeles del bitmap 48x43. */
const crystalMasks = new Map<HTMLImageElement, Path2D>();

function crystalMask(img: HTMLImageElement): Path2D {
  const cached = crystalMasks.get(img);
  if (cached) return cached;
  const c = document.createElement('canvas');
  c.width = img.naturalWidth;
  c.height = img.naturalHeight;
  const g = c.getContext('2d')!;
  g.drawImage(img, 0, 0);
  const px = g.getImageData(0, 0, c.width, c.height).data;
  const path = new Path2D();
  for (let y = 0; y < c.height; y++) {
    let start = -1;
    for (let x = 0; x < c.width; x++) {
      const translucent = px[(y * c.width + x) * 4 + 3] < 200;
      if (translucent && start < 0) start = x;
      if (!translucent && start >= 0) { path.rect(start, y, x - start, 1); start = -1; }
    }
    if (start >= 0) path.rect(start, y, c.width - start, 1);
  }
  crystalMasks.set(img, path);
  return path;
}

/**
 * LifeOrbView.kt:187-220 — el líquido se dibuja DETRÁS del cristal, recortado
 * por el interior de su alpha, y la textura lp_water se desplaza 2px cada
 * 110ms (24 pasos). El borde de salida sale de la propia arte (fila 16), no
 * de un gradiente con corte duro.
 */
function drawCrystal(ui: UI, game: Game, lp: number, rect: { x: number; y: number; w: number; h: number }): void {
  const { ctx } = ui;
  const r = slotRect(rect);
  const crystal = getImage(ui, game, 'chrome/life_lp_crystal.png') ?? getImage(ui, Game.Yugi, 'chrome/life_lp_crystal.png');
  const water = getImage(ui, game, 'chrome/life_lp_water.png') ?? getImage(ui, Game.Yugi, 'chrome/life_lp_water.png');
  if (!crystal) return;
  if (water) {
    const cw = crystal.naturalWidth, ch = crystal.naturalHeight;
    ctx.save();
    ctx.translate(r.x, r.y);
    ctx.scale(r.w / cw, r.h / ch);
    ctx.clip(crystalMask(crystal));
    ctx.setTransform(1, 0, 0, 1, 0, 0); // el clip queda en espacio de pantalla
    const innerTop = r.y + r.h * (2 / ch);
    const innerH = r.h * (36 / ch);
    const bottom = innerTop + innerH;
    const frac = Math.max(0, Math.min(1, lp / 8000));
    const surface = bottom - innerH * frac;
    if (surface < r.y + r.h) {
      const phase = Math.floor(performance.now() / 110) % 24;
      const x0 = (phase * 2) % water.naturalWidth;
      // El hole del cristal es totalmente transparente (A=0) y detail.png
      // pinta oscuro detrás; con el 0.6 de Android el orbe sale azul noche.
      // El original se ve azul vivo, así que el agua se compone opaca.
      ctx.globalAlpha = 1;
      ctx.drawImage(water, x0, 16, water.naturalWidth - x0, 64,
        r.x, surface, r.w, r.y + r.h - surface);
      ctx.globalAlpha = 1;
    }
    ctx.restore();
  }
  ctx.drawImage(crystal, r.x, r.y, r.w, r.h);
}

// Glifos de fuente bitmap (7x10 estirados a 7x12) con fallback de texto.
function drawGlyphRow(ui: UI, sheet: HTMLImageElement | null, str: string, cx: number, top: number, cellW: number, sheetH: number, drawW: number, drawH: number, startX: number): void {
  const { ctx } = ui;
  if (!sheet) {
    drawText(ctx, str, cx + startX, top + drawH, '#fff', 12);
    return;
  }
  for (let i = 0; i < str.length; i++) {
    const d = str.charCodeAt(i) - 48;
    if (d < 0 || d > 9) continue;
    // cellW es el ancho NATIVO de la celda en el sheet (7 para fontm, 6 para
    // fonts); drawW es el ancho ya escalado al canvas 1280x720.
    ctx.drawImage(sheet, d * cellW, 0, cellW, sheetH, startX + i * drawW, top, drawW, drawH);
  }
}

function drawStats(ui: UI, game: Game, slot: { x: number; y: number; w: number; h: number }, atk: number, def: number): void {
  const { ctx } = ui;
  const cx = slot.x + slot.w / 2;
  const top = slot.y + slot.h - 11 * SC_Y;
  // Android DuelActivity.kt:1338-1350: TODOS los dígitos de campo salen de
  // duel_fontm (blanco, 11 glifos: 0..9 y '/'). Las hojas _b (celeste) y _r
  // (rojo) se reservan para valores MODIFICADOS, que el engine aún no expone.
  const sheet = getImage(ui, game, 'chrome/font_duel_fontm.png');
  if (!sheet) {
    ctx.fillStyle = '#fff';
    ctx.font = `bold ${SS(12)}px monospace`;
    ctx.shadowColor = '#000';
    ctx.shadowBlur = 2;
    const line = `${atk} / ${def}`;
    ctx.fillText(line, cx - ctx.measureText(line).width / 2, top + SS(11));
    ctx.shadowBlur = 0;
    return;
  }
  drawGlyphRow(ui, sheet, String(atk), cx, top, 7, 10, SS(7), SS(12), cx - SS(35));
  // La barra es el glifo 10 de la misma hoja (FrameMapper.kt:392-394).
  ctx.drawImage(sheet, 10 * 7, 0, 7, 10, cx - SS(3), top, SS(7), SS(12));
  drawGlyphRow(ui, sheet, String(def), cx, top, 7, 10, SS(7), SS(12), cx + SS(3));
}

// Mini sprite 50x72 en zona (defensa rotada 90°), dorsal anclado abajo.
function drawMiniCard(ui: UI, game: Game, cardId: number, slot: { x: number; y: number; w: number; h: number }, faceUp: boolean, rotated: boolean, selected: boolean, withStats: boolean = faceUp): void {
  const { ctx } = ui;
  const rect = zoneCardRect(slot, withStats, rotated);
  const miniBack = getImage(ui, game, 'mini/back.png');
  const img = faceUp ? ensureMiniImage(ui, game, cardId) : miniBack;
  const bmp = img && img.complete && img.naturalWidth > 0 ? img : null;
  ctx.save();
  if (selected) { ctx.shadowColor = '#ffe050'; ctx.shadowBlur = 8; }
  if (bmp) {
    if (rotated) {
      ctx.translate(rect.x + rect.w / 2, rect.y + rect.h / 2);
      ctx.rotate(Math.PI / 2);
      const w = bmp.naturalWidth;
      const h = bmp.naturalHeight;
      const scale = Math.min(72 / h, 50 / w);
      ctx.drawImage(bmp, -w * scale / 2, -h * scale / 2, w * scale, h * scale);
    } else {
      ctx.drawImage(bmp, rect.x, rect.y, rect.w, rect.h);
    }
  } else {
    drawRect(ctx, rect.x, rect.y, rect.w, rect.h, faceUp ? '#f5f5f5' : '#2b2b4a', true);
    drawRect(ctx, rect.x, rect.y, rect.w, rect.h, '#000', false, 1);
    if (faceUp) drawText(ctx, getCardName(cardId).slice(0, 8), rect.x + 2, rect.y + 12, '#000', 7);
  }
  ctx.restore();
  if (selected) { ctx.strokeStyle = '#ffe050'; ctx.lineWidth = 3; ctx.strokeRect(rect.x, rect.y, rect.w, rect.h); }
}

function phaseIndex(phase: string): number {
  const idx = PHASES.indexOf(phase as (typeof PHASES)[number]);
  return idx >= 0 ? idx : 0;
}

// Píldoras medidas (phase.txt): x=207, y=49 paso 82, celda 40x90.
// Columna x=40 = fase actual (blanqueada), fila según turno (azul/roja).
// Son elementos de escala uniforme: tamaño ×sy, posiciones ×(sx,sy).
function drawPhaseSpine(ui: UI, game: Game, phase: string, turnPlayer: Game): void {
  const { ctx } = ui;
  const current = phaseIndex(phase);
  const labels = ['DP', 'SP', 'MP1', 'BP', 'MP2', 'EP'];
  const ownTurn = turnPlayer === (ui.duelGame ?? turnPlayer);
  for (let i = 0; i < 6; i++) {
    const y = SY(PILL_TOP + PILL_STEP * i);
    const x = SX(PILL_LEFT);
    const active = i === current;
    const sheet = getImage(ui, game, `chrome/phasebtn_s_${PHASE_CODES[i]}.png`);
    if (sheet) {
      const sx = active ? 40 : 0;
      const sy = ownTurn ? 0 : 90;
      ctx.drawImage(sheet, sx, sy, 40, 90, x, y, SS(40), SS(90));
    } else {
      drawRect(ctx, x, y, SS(40), SS(90), active ? '#ffd700' : '#3a2a1a', true);
      drawRect(ctx, x, y, SS(40), SS(90), '#d4af37', false, 2);
      drawText(ctx, labels[i], x + SS(6), y + SS(54), active ? '#000' : '#ffd700', SS(13));
    }
  }
}

function drawPhaseBanner(ui: UI, game: Game, phase: string, ownTurn: boolean, alpha: number): void {
  if (alpha <= 0) return;
  const code = PHASE_CODES[Math.min(5, phaseIndex(phase))];
  const banner = getImage(ui, game, `chrome/phase_${code}_${ownTurn ? 'b' : 'r'}.png`);
  if (banner) {
    const w = SS(banner.naturalWidth);
    const h = SS(banner.naturalHeight);
    ui.ctx.save();
    ui.ctx.globalAlpha = alpha;
    ui.ctx.drawImage(banner, SX(PHASE_BANNER_CX) - w / 2, SY(PHASE_BANNER_CY) - h / 2, w, h);
    ui.ctx.restore();
  }
}

/** Rótulo de cambio de turno + banda azul (DuelActivity.kt:845-867). */
function drawTurnBanner(ui: UI): void {
  const flash = ui.turnBanner.flashTick();
  if (flash) {
    const hex = `#${flash.color.toString(16).padStart(6, '0')}`;
    ui.ctx.save();
    ui.ctx.globalAlpha = Math.max(0, Math.min(1, flash.alpha));
    ui.ctx.fillStyle = hex;
    ui.ctx.fillRect(SX(150), SY(180), SX(650), SY(240));
    ui.ctx.restore();
  }
  const word = ui.turnBanner.bannerTick();
  if (word) {
    const hex = `#${word.color.toString(16).padStart(6, '0')}`;
    ui.ctx.save();
    ui.ctx.globalAlpha = Math.max(0, Math.min(1, word.alpha));
    centerText(ui.ctx, TURN.WORDMARK, SX(475), SY(366), hex, SS(34), true);
    ui.ctx.restore();
  }
}

// --- FX de duelo (T31) -------------------------------------------------------

/** Resuelve un ancla semántica del motor FX a un punto de pantalla 1280×720. */
function fxAnchorScreen(a: FxAnchor): { x: number; y: number } {
  switch (a.kind) {
    case 'center':
      return { x: SX(BANNER_CX), y: SY(BANNER_CY) };
    case 'point':
      return { x: SX(a.x), y: SY(a.y) };
    case 'lp':
      return { x: SX(LP_RIGHT), y: SY(a.side === 1 ? LP_TOP_OPP : LP_TOP_ME) };
    case 'zone': {
      const r = zoneRect(a.side === 1 ? 1 : 0, Math.max(0, Math.min(4, a.zone)), (a.row ?? 'monster') === 'monster');
      return { x: r.x + r.w / 2, y: r.y + r.h / 2 };
    }
  }
}

/** Sprite FX: carga bajo demanda; si falta el arte devuelve null para fallback. */
function fxImage(ui: UI, game: Game, rel: string): HTMLImageElement | null {
  const path = assetPath(gameKey(game), `fx/${rel}`);
  loadImage(ui, path);
  return getImage(ui, game, `fx/${rel}`);
}

// --- Coin toss effect (coin-fx.ts, decoded from the exe's draw routine) -----------------------------

const COIN_SHEETS: Readonly<Record<'rot' | 'sha' | 'rip' | 'kir', { file: string; frame: number }>> = {
  rot: { file: 'coin_rotate', frame: 40 },
  sha: { file: 'coin_sha', frame: 42 },
  rip: { file: 'coin_ripple', frame: 64 },
  kir: { file: 'coin_kirari', frame: 14 },
};
const coinMasks = new Map<string, HTMLCanvasElement>();

/** coin_mask.bmp is a blue disc on black: its blue channel becomes the alpha of the glint's clip. */
function coinMask(ui: UI, game: Game): HTMLCanvasElement | null {
  const key = gameKey(game);
  const cached = coinMasks.get(key);
  if (cached) return cached;
  const img = fxImage(ui, game, 'effect/coin_mask.png');
  if (!img || !img.complete || img.naturalWidth === 0) return null;
  const c = document.createElement('canvas');
  c.width = img.naturalWidth;
  c.height = img.naturalHeight;
  const g = c.getContext('2d');
  if (!g) return null;
  g.drawImage(img, 0, 0);
  const px = g.getImageData(0, 0, c.width, c.height);
  for (let i = 0; i < px.data.length; i += 4) px.data[i + 3] = px.data[i + 2] > 128 ? 255 : 0;
  g.putImageData(px, 0, 0);
  coinMasks.set(key, c);
  return c;
}

/** The coin on screen: every blit of the current tick, over the field and under the result message. */
function drawCoin(ui: UI, game: Game): void {
  const coin = ui.coin;
  if (!coin) return;
  const tick = Math.floor((performance.now() - coin.start) / COIN_TICK_MS);
  const ops = coinFrame(tick, coin.from, { x: BANNER_CX, y: BANNER_CY }, coin.faces, coin.calledHeads);
  const { ctx } = ui;
  for (const op of ops) {
    ctx.save();
    ctx.globalAlpha = Math.max(0, Math.min(1, op.alpha));
    drawCoinOp(ui, game, op);
    ctx.restore();
  }
}

function drawCoinOp(ui: UI, game: Game, op: CoinOp): void {
  const { ctx } = ui;
  const dx = SX(op.x);
  const dy = SY(op.y);
  const dw = SS(op.w);
  const dh = SS(op.h);
  if (op.sprite === 'glint') {
    // coin_ref (a diagonal white band) slides across the coin, clipped to the coin disc and added to it.
    const ref = fxImage(ui, game, 'effect/coin_ref.png');
    const mask = coinMask(ui, game);
    if (!ref || !mask) return;
    const buf = document.createElement('canvas');
    buf.width = op.w;
    buf.height = op.h;
    const g = buf.getContext('2d');
    if (!g) return;
    g.drawImage(ref, op.frame, 0);
    g.globalCompositeOperation = 'destination-in';
    g.drawImage(mask, 0, 0);
    ctx.globalCompositeOperation = 'lighter';
    ctx.drawImage(buf, dx, dy, dw, dh);
    return;
  }
  const sheet = COIN_SHEETS[op.sprite];
  const img = fxImage(ui, game, `effect/${sheet.file}.png`);
  if (!img) return;
  const sw = op.sprite === 'rip' ? img.naturalWidth : sheet.frame;
  ctx.drawImage(img, op.frame * sw, 0, sw, img.naturalHeight, dx, dy, dw, dh);
}

/**
 * Dibuja las operaciones data-only del frame actual dentro de una banda de z.
 * renderDuel llama cuatro veces (campo, banner, LP, victoria) para conservar el
 * orden de capas del original sin duplicar operaciones: cada op cae en una sola
 * banda. Cada FxDraw se resuelve a píxeles aquí (el motor FX es puro, sin
 * canvas). Si falta una imagen, deja un rectángulo de color en su lugar para
 * que el duelo nunca crashee ni quede vacío.
 */
function drawFx(ui: UI, duel: DuelState, zMin: number, zMax: number): void {
  if (ui.fxDraws.length === 0) return;
  const { ctx } = ui;
  const game = ui.duelGame ?? duel.turnPlayer;
  for (const op of ui.fxDraws) {
    if (op.z < zMin || op.z >= zMax) continue;
    const anchor = fxAnchorScreen(op.anchor);
    const cx = anchor.x + SS(op.dx);
    const cy = anchor.y + SS(op.dy);
    const w = SS(op.w);
    const h = SS(op.h);
    ctx.save();
    ctx.globalAlpha = Math.max(0, Math.min(1, op.alpha));
    if (op.rotation) {
      ctx.translate(cx, cy);
      ctx.rotate(op.rotation);
      ctx.translate(-cx, -cy);
    }
    if (op.op === 'sprite') {
      // @card: resuelve el arte real de la carta por id (Exodia).
      const cardArt = op.asset === '@card' && op.cardId !== undefined
        ? getCardArtAsset(game, op.cardId) : null;
      const img = op.asset === '@card'
        ? (cardArt ? (loadImage(ui, assetPath(gameKey(cardArt.game), `cards/${cardArt.art}.png`)),
          getImage(ui, cardArt.game, `cards/${cardArt.art}.png`)) : null)
        : op.asset ? fxImage(ui, game, op.asset) : null;
      if (img) {
        if (op.revealH !== undefined && op.revealH < 1) {
          // Wipe arriba-abajo: se recorta la parte aún no revelada.
          ctx.save();
          ctx.beginPath();
          ctx.rect(cx - w / 2, cy - h / 2, w, h * op.revealH);
          ctx.clip();
          ctx.drawImage(img, cx - w / 2, cy - h / 2, w, h);
          ctx.restore();
        } else if (op.srcY !== undefined) {
          // Región vertical de origen (scroll del arcoíris): se dibuja la ventana
          // (0, srcY, ancho nativo, srcH) escalada al destino.
          const srcH = op.srcH ?? op.h;
          ctx.drawImage(img, 0, op.srcY, img.naturalWidth, srcH, cx - w / 2, cy - h / 2, w, h);
        } else if (op.frame !== undefined && op.sheetW) {
          // Lámina horizontal (dados): un frame de la imagen original.
          ctx.drawImage(img, op.frame * op.sheetW, 0, op.sheetW, img.naturalHeight,
            cx - w / 2, cy - h / 2, w, h);
        } else if (op.w === 0 && op.h === 0) {
          // Capas de cut-in: tamaño nativo, ancladas por su esquina superior.
          ctx.drawImage(img, cx, cy);
        } else {
          ctx.drawImage(img, cx - w / 2, cy - h / 2, w, h);
        }
      }
      else drawRect(ctx, cx - w / 2, cy - h / 2, w, h, op.color ?? '#3E3EFF', true);
    } else if (op.op === 'rect') {
      drawRect(ctx, cx - w / 2, cy - h / 2, w, h, op.color ?? 'rgba(62,62,255,0.5)', true);
    } else {
      centerText(ctx, op.text ?? '', cx, cy, op.color ?? '#ffffff', SS(18), true);
    }
    ctx.restore();
  }
}

// --- Escena de discurso previa al RPS (T33) ---------------------------------

/** Compone las capas del script del original en el frame virtual 800x600. */
function renderStart(ui: UI): void {
  const scene = ui.start;
  if (!scene) return;
  // Fondo inmediato mientras cargan las capas (evita pantalla negra).
  const bg = fxImage(ui, scene.game, 'janken/bg_mid_l.png');
  if (bg) ui.ctx.drawImage(bg, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  else drawRect(ui.ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#1a1410');
  const ms = elapsedMs(scene, performance.now());
  for (const layer of sceneLayers(scene.game, scene.line, ms, scene.talkStep)) {
    const img = fxImage(ui, scene.game, layer.asset);
    if (!img) continue;
    ui.ctx.drawImage(img, SX(layer.x), SY(layer.y), SX(layer.w), SY(layer.h));
  }
}

function advanceToRps(ui: UI): void {
  // Precarga del janken para que las manos/fondo aparezcan sin parpadeo.
  const g = ui.menuGame ?? Game.Yugi;
  for (const a of ['bg_top_l.png', 'bg_mid_l.png', 'bg_bot_l.png',
                   'jya_gu_1.png', 'jya_pa_1.png', 'jya_cyo_1.png',
                   'jya_gu_4.png', 'jya_gu_5.png', 'jya_pa_4.png', 'jya_pa_5.png',
                   'jya_cyo_4.png', 'jya_cyo_5.png', 'jya_eye_1.png', 'jya_win_s.png',
                   'bg_mid_m2_s.png', 'jya_select2s.png',
                   'start_first_s1.png', 'start_first_s2.png',
                   'start_second_s1.png', 'start_second_s2.png']) {
    loadImage(ui, assetPath(gameKey(g), `fx/janken/${a}`));
  }
  ui.start = null;
  ui.rpsChoice = -1;
  ui.rpsCpu = -1;
  ui.rpsPhase = 'choose';
  ui.rpsAt = performance.now();
  ui.rpsMsg = '';
  ui.rpsCarousel = new RpsCarousel();
  ui.rpsHeldSlot = -1;
  ui.rpsLitEye = -1;
  ui.rpsChoiceFirst = true;
  ui.audio.playJanken('j_bm', gameKey(g), true); // música de fondo del janken (REA JankenSound.kt)
  ui.screen = 'rps';
}

/** Tap: pasa a la siguiente línea; tras la última entrega al RPS. */
function advanceStartLine(ui: UI): void {
  const scene = ui.start;
  if (!scene) return;
  const next = nextLine(scene.line);
  if (next === null) advanceToRps(ui);
  else scene.line = next;
}

/** Habla cada 260 ms y auto-avanza a los 7400 ms; lo llama main.ts. */
export function tickStart(ui: UI, now: number): void {
  const scene = ui.start;
  if (scene === null || ui.screen !== 'start') return;
  scene.talkStep = Math.floor(elapsedMs(scene, now) / TALK_PERIOD_MS);
  if (shouldAdvance(scene, now)) advanceToRps(ui);
}

// --- Render -----------------------------------------------------------------

let wipeFrom: HTMLCanvasElement | null = null;
let wipeAt = 0;

/** El canvas aún tiene la pantalla anterior: se copia antes de redibujar. */
function holdWipeSource(ui: UI): void {
  if (ui.blindsAt === wipeAt || typeof document === 'undefined' || !ui.canvas?.width) return;
  wipeAt = ui.blindsAt;
  wipeFrom = document.createElement('canvas');
  wipeFrom.width = ui.canvas.width;
  wipeFrom.height = ui.canvas.height;
  wipeFrom.getContext('2d')?.drawImage(ui.canvas, 0, 0);
}

function drawSceneWipe(ctx: CanvasRenderingContext2D, ms: number): void {
  if (!wipeFrom) return;
  const progress = Math.floor(ms / 33) * SCENE_WIPE_STEP;
  const kx = wipeFrom.width / SURFACE_WIDTH, ky = wipeFrom.height / SURFACE_HEIGHT;
  for (let y = 0; y < 600; y++) {
    const [x, w] = wipeKeptSpan(y, progress);
    if (w <= 0) continue;
    ctx.drawImage(wipeFrom, SX(x) * kx, SY(y) * ky, SX(w) * kx, SY(1) * ky, SX(x), SY(y), SX(w), SY(1));
  }
}

export function render(ui: UI): void {
  const { ctx, screen, duel } = ui;
  holdWipeSource(ui);
  if (screen !== 'duel') ui.canvas.style.cursor = '';
  ctx.clearRect(0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);

  if (screen === 'select') {
    renderSelect(ui);
    return;
  }
  if (screen === 'menu' || screen === 'duelSub') {
    renderMenu(ui, screen === 'duelSub');
    if (ui.soonMsg) drawSoon(ui, ui.soonMsg);
    return;
  }
  if (screen === 'start') {
    renderStart(ui);
    return;
  }
  if (screen === 'rps') {
    renderRps(ui);
    return;
  }
  if (screen === 'lan') {
    renderLan(ui);
    return;
  }
  if (screen === 'options') {
    renderOptions(ui);
    return;
  }
  if (screen === 'deck') {
    renderDeckEditor(ui);
    return;
  }
  if (screen === 'collection') {
    renderCollection(ui);
    return;
  }
  if (screen === 'tournament') {
    renderTournament(ui);
    return;
  }
  if (screen === 'replay') {
    renderReplay(ui);
    return;
  }
  if (screen === 'tutorial' && ui.tutorial) {
    tickTutorial(ui.tutorial, performance.now());
    // El tutorial corre sobre el tablero real (como el original).
    renderTutorial(ui.tutorial, ctx, ui.images, () => {
      if (ui.tutorial?.duel) renderDuel(ui, ui.tutorial.duel);
    });
    return;
  }
  if (!duel) return;
  renderDuel(ui, duel);
}

function centerText(ctx: CanvasRenderingContext2D, text: string, cx: number, y: number, color: string, size: number, bold = false) {
  ctx.fillStyle = color;
  ctx.font = `${bold ? 'bold ' : ''}${size}px monospace`;
  ctx.fillText(text, cx - ctx.measureText(text).width / 2, y);
}

// Placa tipo menú del original: relleno bronce translúcido, doble filete dorado.
function titleButton(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, label: string, state: 'idle' | 'hover' | 'selected' | 'disabled') {
  const cx = x + w / 2;
  if (state === 'selected') {
    const grad = ctx.createLinearGradient(x, y, x, y + h);
    grad.addColorStop(0, '#f5d76e');
    grad.addColorStop(0.5, '#d4af37');
    grad.addColorStop(1, '#a87f1a');
    drawRect(ctx, x, y, w, h, grad);
    drawRect(ctx, x, y, w, h, '#fff2b8', false, 2);
    centerText(ctx, label, cx, y + h / 2 + 6, '#241700', 17, true);
    return;
  }
  drawRect(ctx, x, y, w, h, state === 'hover' ? 'rgba(52,34,14,0.92)' : 'rgba(18,10,4,0.82)', true);
  drawRect(ctx, x, y, w, h, state === 'disabled' ? '#6b5a2a' : '#d4af37', false, state === 'hover' ? 3 : 2);
  drawRect(ctx, x + 3, y + 3, w - 6, h - 6, state === 'disabled' ? '#6b5a2a' : 'rgba(212,175,55,0.35)', false, 1);
  centerText(ctx, label, cx, y + h / 2 + 6, state === 'disabled' ? '#8a7a45' : '#ffd700', 16, state === 'hover');
}

function renderSelect(ui: UI): void {
  const { ctx } = ui;
  const game = ui.selectedGame ?? Game.Yugi;
  const title = getImage(ui, game, 'chrome/title_bg.png') ?? getImage(ui, game, 'chrome/title.png');
  if (title) {
    ctx.drawImage(title, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  } else {
    drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#2b1a10');
    drawRect(ctx, 0, 0, SURFACE_WIDTH, 60, '#1a0f08', true);
    drawRect(ctx, 0, SURFACE_HEIGHT - 60, SURFACE_WIDTH, 60, '#1a0f08', true);
    centerText(ctx, 'YU-GI-OH! POWER OF CHAOS', SURFACE_WIDTH / 2, SS(170), '#ffd700', SS(34), true);
  }
  // Logo overlay: solo Kaiba lo necesita (el fondo title_e viene sin
  // texto; Yugi/Joey lo traen horneado y el overlay duplicaba).
  const selectLogo = game === Game.Kaiba ? getImage(ui, game, 'chrome/title_logo.png') : null;
  if (selectLogo) {
    const w = Math.min(selectLogo.naturalWidth * SC_X, 512);
    ctx.drawImage(selectLogo, 640 - w / 2, 10, w, (w * selectLogo.naturalHeight) / selectLogo.naturalWidth);
  }

  // Vuelco oscuro detrás de la columna de botones para contraste con el arte,
  // centrado en 640 (antes SX(x-30) con SS lo dejaba desplazado).
  const shadeW = SS(TITLE_BTN.w + 60);
  const shadeX = SURFACE_WIDTH / 2 - shadeW / 2;
  const shade = ctx.createLinearGradient(shadeX, 0, shadeX + shadeW, 0);
  shade.addColorStop(0, 'rgba(0,0,0,0)');
  shade.addColorStop(0.25, 'rgba(10,5,0,0.55)');
  shade.addColorStop(0.75, 'rgba(10,5,0,0.55)');
  shade.addColorStop(1, 'rgba(0,0,0,0)');
  drawRect(ctx, shadeX, SY(250), shadeW, SS(260), shade);

  for (const g of TITLE_GAMES) {
    const state = ui.selectedGame === g.id ? 'selected' : ui.hoveredGame === g.id ? 'hover' : 'idle';
    titleButton(ctx, SX(TITLE_BTN.x), SY(g.y), SS(TITLE_BTN.w), SS(TITLE_BTN.h), g.name, state);
  }
  const duelar = ui.selectedGame === null ? 'disabled' : ui.hoveredDuelar ? 'hover' : 'idle';
  titleButton(ctx, SX(TITLE_DUELAR.x), SY(TITLE_DUELAR.y), SS(TITLE_DUELAR.w), SS(TITLE_DUELAR.h), ui.selectedGame !== null ? 'ENTRAR' : 'ELEGÍ UN JUEGO', duelar);
  // Utilidades de la esquina (fusión con el reference sin copiarlo): opciones,
  // sonido y sincronización, en el estilo de botón que ya usamos.
  titleButton(ctx, SELECT_TOOLS[0].x, SELECT_TOOLS[0].y, SELECT_TOOLS[0].w, SELECT_TOOLS[0].h, 'Opciones', 'idle');
  titleButton(ctx, SELECT_TOOLS[1].x, SELECT_TOOLS[1].y, SELECT_TOOLS[1].w, SELECT_TOOLS[1].h, ui.audio.muted ? 'Sonido OFF' : 'Sonido ON', 'idle');
  titleButton(ctx, SELECT_TOOLS[2].x, SELECT_TOOLS[2].y, SELECT_TOOLS[2].w, SELECT_TOOLS[2].h, 'Sincronizar', 'idle');
  if (ui.soonMsg) drawSoon(ui, ui.soonMsg);
}

// --- Menú por juego (TitleActivity: título + bloque menu_s_ani0 + glow) ---
interface MenuRow { top: number; bottom: number; }
interface GlowRect { left: number; top: number; right: number; bottom: number; }

const MENU_BOUNDS: Record<string, number[]> = {
  yugi: [0, 0.2802, 0.4333, 0.5802, 0.7354, 1],
  kaiba: [0, 0.2458, 0.4125, 0.5792, 0.7458, 1],
  joey: [0, 0.207, 0.394, 0.587, 0.783, 1],
};
const DUEL_BOUNDS_YUGI_KAIBA: Record<number, MenuRow> = {
  [0]: { top: 0, bottom: 0.3356 },
  [1]: { top: 0.3356, bottom: 0.5116 },
  [2]: { top: 0.5116, bottom: 0.662 },
  [3]: { top: 0.662, bottom: 1 },
};
const DUEL_ROWS_YUGI = [DUEL_BOUNDS_YUGI_KAIBA[0], DUEL_BOUNDS_YUGI_KAIBA[1], DUEL_BOUNDS_YUGI_KAIBA[2], DUEL_BOUNDS_YUGI_KAIBA[3]];
const DUEL_ROWS_KAIBA: MenuRow[] = [
  { top: 0, bottom: 0.3 },
  { top: 0.3, bottom: 0.5 },
  { top: 0.5, bottom: 0.6833 },
  { top: 0.6833, bottom: 1 },
];
const DUEL_ROWS_JOEY: MenuRow[] = [
  { top: 0, bottom: 0.186 },
  { top: 0.186, bottom: 0.4 },
  { top: 0.578, bottom: 0.784 },
  { top: 0.784, bottom: 1 },
];
const MENU_GLOW: Record<string, GlowRect> = {
  yugi: { left: 0.0144, top: 0.1125, right: 0.9885, bottom: 0.8833 },
  kaiba: { left: -0.0086, top: 0.0833, right: 1.0086, bottom: 0.9083 },
  joey: { left: 0, top: 0, right: 1, bottom: 1 },
};
const DUEL_GLOW: Record<string, GlowRect> = {
  yugi: { left: 0, top: 0.162, right: 1, bottom: 0.8472 },
  kaiba: { left: -0.0086, top: 0.0833, right: 1.0086, bottom: 0.9083 },
  joey: { left: 0, top: 0, right: 1, bottom: 1 },
};
const MENU_ORIGINS: Record<string, { x: number; y: number }> = {
  yugi: { x: 227, y: 331 },
  kaiba: { x: 227, y: 330 },
  joey: { x: 200, y: 320 },
};
const DUEL_ORIGINS: Record<string, { x: number; y: number }> = {
  yugi: { x: 227, y: 343 },
  kaiba: { x: 227, y: 330 },
  joey: { x: 200, y: 320 },
};
const MENU_ENTRIES = ['Modo Duelo', 'Construcción de Deck', 'Lista de Cartas', 'Opciones', 'Salir'];
const DUEL_ENTRIES: Record<string, string[]> = {
  yugi: ['Duelo Individual', 'Torneo', 'Modo Repetición', 'Tutorial'],
  kaiba: ['Duelo Individual', 'Torneo', 'Modo Repetición', 'Tutorial'],
  joey: ['Duelo Individual', 'Torneo', 'Modo Repetición', 'Duelo LAN entre 2 jugadores'],
};

function menuRowsFor(key: string, submenu: boolean): MenuRow[] {
  if (!submenu) {
    const b = MENU_BOUNDS[key] ?? MENU_BOUNDS.yugi;
    return [0, 1, 2, 3, 4].map((i) => ({ top: b[i], bottom: b[i + 1] }));
  }
  if (key === 'joey') return DUEL_ROWS_JOEY;
  if (key === 'kaiba') return DUEL_ROWS_KAIBA;
  return DUEL_ROWS_YUGI;
}

// Colocación del bloque (placeBlock de Android, post-fix T15). El bloque va en
// el cuadrado title.txt 227,330 + 347x240 mapeado con escala POR EJE
// (x*W/800, y*H/600, width*W/800, height*H/600), SIN cap de altura. El cap
// previo encogía el bloque fuera del cuadrado en vistas no-4:3 y dejaba los
// textos horneados ("Modo Duelo", ...) alargados y desplazados - el bug
// reportado. Equivalente a TitlePresenter.canvasRect (TitleActivity.kt:445).
function menuBlockPlacement(block: HTMLImageElement, origin: { x: number; y: number }): { x: number; y: number; w: number; h: number } {
  return {
    x: SX(origin.x),
    y: SY(origin.y),
    w: SX(block.naturalWidth),
    h: SY(block.naturalHeight),
  };
}

function renderMenu(ui: UI, submenu: boolean): void {
  const { ctx } = ui;
  const game = ui.menuGame ?? Game.Yugi;
  const key = gameKey(game);
  const bg = getImage(ui, game, 'chrome/title_bg.png') ?? getImage(ui, game, 'chrome/title.png');
  if (bg) ctx.drawImage(bg, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  else drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#1a1410');
  // Logo overlay: solo Kaiba (su fondo no trae el texto; Yugi/Joey sí lo hornean).
  const logo = game === Game.Kaiba ? getImage(ui, game, 'chrome/title_logo.png') : null;
  if (logo) {
    const w = Math.min(logo.naturalWidth * SC_X / 1, 512);
    ctx.drawImage(logo, 640 - w / 2, 10, w, w * logo.naturalHeight / logo.naturalWidth);
  }

  const blockRel = submenu
    ? (key === 'joey' ? 'chrome/menu_duel_joey.png' : 'chrome/menu_duel.png')
    : 'chrome/menu_main.png';
  const block = getImage(ui, game, blockRel);
  const press = getImage(ui, game, 'chrome/menu_main_press.png') ?? getImage(ui, game, 'chrome/menu_duel_press.png');
  const glowRect = submenu ? (DUEL_GLOW[key] ?? DUEL_GLOW.yugi) : (MENU_GLOW[key] ?? MENU_GLOW.yugi);
  const origin = submenu ? (DUEL_ORIGINS[key] ?? DUEL_ORIGINS.yugi) : (MENU_ORIGINS[key] ?? MENU_ORIGINS.yugi);
  const rows = menuRowsFor(key, submenu);

  if (block) {
    const place = menuBlockPlacement(block, origin);
    const { w: W, h: H, x: bx, y: by } = place;
    ctx.drawImage(block, bx, by, W, H);
    // Glow de press: recorte de la fila sobre el ani1, igual que el original.
    const glow = ui.pressGlow;
    if (glow && glow.submenu === submenu && glow.row < rows.length && performance.now() < glow.until && press) {
      const row = rows[glow.row];
      const span = Math.max(1e-6, glowRect.bottom - glowRect.top);
      const s0 = Math.max(0, Math.min(1, (row.top - glowRect.top) / span));
      const s1 = Math.max(s0, Math.min(1, (row.bottom - glowRect.top) / span));
      const gw = press.naturalWidth;
      const gh = press.naturalHeight;
      ctx.drawImage(
        press,
        0, s0 * gh, gw, (s1 - s0) * gh,
        bx + glowRect.left * W, by + row.top * H,
        (glowRect.right - glowRect.left) * W, (row.bottom - row.top) * H,
      );
    }
  } else {
    // Fallback: columna de botones de texto en el ancla.
    const labels = submenu ? (DUEL_ENTRIES[key] ?? DUEL_ENTRIES.yugi) : MENU_ENTRIES;
    const bx = SX(origin.x);
    const by = SY(origin.y);
    labels.forEach((label, i) => {
      const y = by + i * 52 * SC_Y;
      const state = ui.pressGlow && ui.pressGlow.submenu === submenu && ui.pressGlow.row === i && performance.now() < ui.pressGlow.until ? 'selected' : 'idle';
      titleButton(ctx, bx, y, SS(240), SS(48), label, state);
    });
  }
  drawText(ctx, submenu ? 'Volvé con Escape' : 'Elige un modo', SS(12), SS(20), 'rgba(255,255,255,0.7)', SS(12));
}

function drawSoon(ui: UI, msg: string): void {
  const { ctx } = ui;
  drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, 'rgba(0,0,0,0.65)', true);
  drawRect(ctx, 200, 210, 400, 160, '#241a10', true);
  drawRect(ctx, 200, 210, 400, 160, '#d4af37', false, 3);
  centerText(ctx, 'Próximamente', 400, 250, '#ffd700', 20);
  ctx.fillStyle = '#fff';
  ctx.font = '12px monospace';
  wrapText(ctx, msg, 220, 275, 360, 16, 4);
  centerText(ctx, 'Clic o espacio para cerrar', 400, 355, '#d4af37', 12);
}

// --- RPS-lite (Piedra, papel o tijera; el ganador empieza) ---
const RPS_NAMES = ['Piedra', 'Papel', 'Tijera'];
const RPS_BTNS = [
  { x: 400, y: 230, w: 90, h: 44 },
  { x: 505, y: 230, w: 90, h: 44 },
  { x: 610, y: 230, w: 90, h: 44 },
];

// Dibuja un tile del frame virtual (rect left/top/right/bottom) con SX/SY.
function drawRpsTile(ctx: CanvasRenderingContext2D, img: HTMLImageElement, r: { left: number; top: number; right: number; bottom: number }): void {
  ctx.drawImage(img, SX(r.left), SY(r.top), SX(r.right - r.left), SY(r.bottom - r.top));
}

function renderRps(ui: UI): void {
  const { ctx } = ui;
  const game = ui.menuGame ?? Game.Yugi;
  const gk = gameKey(game);
  const now = performance.now();

  // Fondo: 22 tiles del reference (RpsFrame.backgroundTiles), no franjas estiradas.
  const tiles = backgroundTiles(gk);
  const drawTiles = (front: boolean) => {
    for (const tile of tiles) {
      if (!!tile.front !== front) continue;
      const path = tile.belt ? `janken/belt${beltFrame(ui.rpsCarousel.position, tile.belt)}` : tile.path;
      const img = fxImage(ui, game, `${path}.png`);
      if (img) drawRpsTile(ctx, img, tile.r);
    }
  };
  drawTiles(false);

  const drawFit = (rel: string, r: { left: number; top: number; right: number; bottom: number }) => {
    const img = fxImage(ui, game, rel);
    if (img) ctx.drawImage(img, SX(r.left), SY(r.top), SX(r.right - r.left), SY(r.bottom - r.top));
  };
  const handRel = (h: Hand, frame: number) => `janken/${HAND_BASE[h]}${frame}.png`;

  // RpsActivity.kt:328-346: manos con _1 normal / _2 bajo el dedo / _3 elegida;
  // ojos QUIETOS en _1 y solo uno se ilumina con _2 al elegir (lightRandomEye).
  const drawPickRows = (picked: number, held: number, blinking: boolean) => {
    const shift = ui.rpsCarousel.shift;
    for (let s = -1; s < 5; s++) {
      const hand = ui.rpsCarousel.handAt(s);
      const slot = HAND_SLOTS[0];
      const x = s * 200 - shift;
      const level = s === picked ? 3 : s === held ? 2 : 1;
      const top = handsTop(gk);
      drawFit(handRel(hand, level), { left: x, top, right: x + 200, bottom: top + slot.bottom - slot.top });
    }
    // RpsActivity.kt:98-105: EYE_LOOP [1,1,2,3,2] cada 280ms en TODOS los ojos
    // del pick. El ojo iluminado por lightRandomEye (pickHold) NO parpadea.
    const blink = [1, 1, 2, 3, 2][Math.floor(now / 280) % 5];
    for (let s = -1; s < 5; s++) {
      const slot = EYE_SLOTS[0];
      const x = s * 200 + shift;
      const eye = s === ui.rpsLitEye ? 2 : blinking ? blink : 1;
      drawFit(`janken/jya_eye_${eye}.png`, { left: x, top: slot.top, right: x + 190, bottom: slot.bottom });
    }
  };
  const drawPickLabel = () => {
    // Header "Selecciona tu mano" (yugi/joey horneado; kaiba PNG transparente).
    if (gk === 'kaiba') drawFit('janken/jya_select2s.png', labelSlot(gk));
    else drawFit('janken/bg_mid_m2_s.png', labelSlot(gk));
  };

  if (ui.rpsPhase === 'choose') {
    drawPickLabel();
    drawPickRows(-1, ui.rpsHeldSlot, true);
    if (ui.rpsMsg) centerText(ctx, ui.rpsMsg, SX(400), SY(335), '#ffe9a8', SS(18), true);
  } else if (ui.rpsPhase === 'pickHold') {
    // RpsActivity.kt:409-415: PICK_HOLD_MS=800 con la mano _3 y un ojo encendido
    // antes de que el centro se vuelva negro y entren los lanzamientos.
    drawPickLabel();
    drawPickRows(ui.rpsChoice, -1, false);
  } else if (ui.rpsPhase === 'reveal') {
    const t = now - ui.rpsAt;
    // rpsAt ya arranca DESPUÉS del pickHold de 800ms (RpsActivity.kt:648,415):
    // no se descuenta ese hold otra vez o el reveal aparece con el doble de retardo.
    // Panel negro con fade PANEL_FADE_MS=250, cortado al area medida.
    ctx.fillStyle = `rgba(0,0,0,${Math.min(1, Math.max(0, t / 250)) * 0.95})`;
    ctx.fillRect(SX(REVEAL_PANEL.left), SY(REVEAL_PANEL.top), SX(REVEAL_PANEL.right - REVEAL_PANEL.left), SY(REVEAL_PANEL.bottom - REVEAL_PANEL.top));
    // THROW_MS=600 con startDelay PANEL_FADE_MS (RpsActivity.kt:436-444).
    const slide = Math.max(0, Math.min(1, (t - 250) / 600));
    const ease = 1 - (1 - slide) * (1 - slide);
    const travel = 260;
    const pHand = handIndexToHand(ui.rpsChoice);
    const cHand = handIndexToHand(ui.rpsCpu);
    // Jugador: sube desde abajo; rival: cuelga desde arriba rotado 180°.
    const py = PLAYER_REVEAL.top + travel * (1 - ease);
    drawFit(handRel(pHand, 4), { left: PLAYER_REVEAL.left, top: py, right: PLAYER_REVEAL.right, bottom: py + (PLAYER_REVEAL.bottom - PLAYER_REVEAL.top) });
    const ay = AI_REVEAL.top - travel * (1 - ease);
    ctx.save();
    ctx.translate(SX((AI_REVEAL.left + AI_REVEAL.right) / 2), SY((ay + AI_REVEAL.bottom) / 2));
    ctx.rotate(Math.PI);
    const aw = SX(AI_REVEAL.right - AI_REVEAL.left), ah = SY(AI_REVEAL.bottom - AI_REVEAL.top);
    const aiImg = fxImage(ui, game, handRel(cHand, 5));
    if (aiImg) ctx.drawImage(aiImg, -aw / 2, -ah / 2, aw, ah);
    ctx.restore();
    if (t >= 250 + 600) {
      // RpsActivity.kt:446-464: el banner aparece con fade de PANEL_FADE_MS.
      const bannerAlpha = Math.min(1, (t - 250 - 600) / 250);
      ctx.save();
      ctx.globalAlpha = bannerAlpha;
      if (ui.rpsHumanWins) drawFit('janken/jya_win_s.png', WIN_BANNER);
      else centerText(ctx, 'PERDISTE', SX(400), SY(275), '#ffd700', SS(26), true);
      ctx.restore();
    }
  } else if (ui.rpsPhase === 'turn' || ui.rpsPhase === 'done') {
    // RpsActivity.kt:508-540: ambas placas entran deslizando desde ±260 en
    // PLATE_MS=400; al elegir, la otra se desvanece (PLATE_FADE_MS=400) y la
    // elegida se asienta en el centro (CHOSEN_CENTRE_Y=200) 400ms después.
    const PLATE_MS = 400, PLATE_FADE_MS = 400, PLATE_TRAVEL = 260, CHOSEN_CENTRE_Y = 200;
    const easeOut = (v: number) => 1 - (1 - v) * (1 - v);
    const clamp01 = (v: number) => Math.max(0, Math.min(1, v));
    const drawPlate = (rel: string, r: { left: number; top: number; right: number; bottom: number }, offsetY: number, alpha: number) => {
      const img = fxImage(ui, game, rel);
      if (!img || alpha <= 0) return;
      ctx.save();
      ctx.globalAlpha = clamp01(alpha);
      ctx.translate(0, SY(offsetY));
      ctx.drawImage(img, SX(r.left), SY(r.top), SX(r.right - r.left), SY(r.bottom - r.top));
      ctx.restore();
    };
    for (const wall of choiceWalls(gk)) drawFit(`${wall.path}.png`, wall.r);
    const belt = gk === 'joey' ? fxImage(ui, game, 'janken/belt1.png') : null;
    if (belt) {
      for (const x of [200, 550]) for (const y of [50, 350]) {
        ctx.save();
        ctx.translate(SX(x + 50), SY(y));
        ctx.rotate(Math.PI / 2);
        ctx.drawImage(belt, 0, 0, SY(200), SX(50));
        ctx.restore();
      }
    }
    const t = now - ui.rpsAt;
    if (ui.rpsPhase === 'turn') {
      const travel = PLATE_TRAVEL * (1 - easeOut(clamp01(t / PLATE_MS)));
      drawPlate('janken/start_first_s1.png', choiceRect(gk, true), -travel, 1);
      drawPlate('janken/start_second_s1.png', choiceRect(gk, false), travel, 1);
    } else {
      const chooseFirst = ui.rpsChoiceFirst;
      const chosen = choiceRect(gk, chooseFirst);
      const other = choiceRect(gk, !chooseFirst);
      drawPlate(chooseFirst ? 'janken/start_second_s1.png' : 'janken/start_first_s1.png', other, 0, 1 - clamp01(t / PLATE_FADE_MS));
      const settle = easeOut(clamp01((t - PLATE_FADE_MS) / PLATE_MS));
      drawPlate(chooseFirst ? 'janken/start_first_s1.png' : 'janken/start_second_s1.png', chosen, (CHOSEN_CENTRE_Y - chosen.top) * settle, 1);
    }
  }
  drawTiles(true);
}

function handIndexToHand(i: number): Hand {
  return (['ROCK', 'PAPER', 'SCISSORS'] as const)[((i % 3) + 3) % 3];
}
function handIndex(h: Hand): number {
  return ['ROCK', 'PAPER', 'SCISSORS'].indexOf(h);
}

// Opciones (Opciones del original: dificultad 1-9, Full Deck, mute).
const OPT_LEVEL_BTN: Record<number, { x: number; y: number; w: number; h: number }> = {
  [-1]: { x: 290, y: 300, w: 50, h: 40 },
  1: { x: 350, y: 300, w: 50, h: 40 },
};
const OPT_FULL = { x: 290, y: 380, w: 220, h: 40 };
const OPT_BACK = { x: 250, y: 470, w: 300, h: 42 };

/**
 * Aplica el modo de ventana original (4:3): canvas con relación 4:3 del juego
 * y fondo decorativo del juego activo en el resto de la ventana (no negro).
 * Sin efecto fuera del navegador.
 */
export function applyAspectMode(ui: UI): void {
  if (typeof document === 'undefined') return;
  const original = loadOriginalAspect();
  const style = canvasInlineStyle(original, window.innerWidth, window.innerHeight);
  ui.canvas.style.width = style.width;
  ui.canvas.style.height = style.height;
  ui.canvas.style.maxHeight = style.maxHeight;
  if (original) {
    const game = ui.menuGame ?? ui.selectedGame ?? Game.Yugi;
    const img = getImage(ui, game, 'chrome/title_bg.png') ?? getImage(ui, game, 'chrome/title.png');
    document.body.style.background = img
      ? `#1a1410 url(${img.src}) center / cover no-repeat`
      : '#1a1410';
  } else {
    document.body.style.background = '#000';
  }
}

function renderOptions(ui: UI): void {
  const { ctx } = ui;
  const game = ui.menuGame ?? Game.Yugi;
  const key = gameKey(game);
  const bg = getImage(ui, game, 'chrome/title_bg.png') ?? getImage(ui, game, 'chrome/title.png');
  if (bg) ctx.drawImage(bg, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  else drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#1a1410');
  const options = loadOptions();
  const opt = options[key];
  centerText(ctx, 'OPCIONES', 640, SS(110), '#ffd700', SS(26), true);
  centerText(ctx, `Dificultad IA: ${opt.level}`, 640, SS(250), '#fff', SS(17));
  titleButton(ctx, SX(290), SY(290), SS(60), SS(44), '◄', 'idle');
  titleButton(ctx, SX(450), SY(290), SS(60), SS(44), '►', 'idle');
  centerText(ctx, String(opt.level), SX(425), SS(322), '#ffd700', SS(20), true);
  const fullLabel = `Full Deck (cartas de los 3 juegos): ${opt.fullDeck ? 'SÍ' : 'NO'}`;
  titleButton(ctx, SX(290), SY(380), SS(220), SS(40), fullLabel, 'idle');
  titleButton(ctx, SX(560), SY(380), SS(180), SS(40), `Ventana original 4:3: ${loadOriginalAspect() ? 'SÍ' : 'NO'}`, 'idle');
  if (key !== 'joey') centerText(ctx, 'Full Deck es opción de Joey en el original', 640, SS(430), '#aaa', SS(11));
  drawText(ctx, `Silenciar sonido (M): ${ui.audio.muted ? 'SILENCIADO' : 'ACTIVO'}`, SX(240), SY(455), '#888', SS(11));
  titleButton(ctx, SX(250), SY(495), SS(300), SS(42), 'VOLVER', 'idle');
}

// ===== Modo Repetición (T32): visor de log, sin re-drive ====================
// Equivalente al ReplayActivity del Android: lista replay_*.txt y muestra el
// texto grabado. El web guarda automáticamente al terminar un duelo.

/** localStorage implementa la interfaz ReplayStorage que espera replay.ts. */
function replayStorage(): ReplayStorage | undefined {
  return typeof localStorage === 'undefined' ? undefined : localStorage;
}

/**estampa yyyyMMdd_HHmmss, igual al fallback de DuelActivity.saveReplayFile.*/
function replayStamp(): string {
  const d = new Date();
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}_${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`;
}

/** Abre el visor cargando la lista desde storage (lo más reciente primero). */
function openReplayViewer(ui: UI): void {
  ui.replayList = listReplays(replayStorage());
  ui.replayIndex = 0;
  ui.replayDetail = null;
  ui.replayScroll = 0;
  ui.screen = 'replay';
}

function openSelectedReplay(ui: UI): void {
  if (ui.replayIndex < 0 || ui.replayIndex >= ui.replayList.length) return;
  const name = ui.replayList[ui.replayIndex].name;
  const text = loadReplay(replayStorage(), name);
  if (text === null) return;
  ui.replayDetail = { name, text };
  ui.replayScroll = 0;
}

/** Se llama cada frame; guarda UNA vez el replay cuando el duelo termina. */
/** Guarda el replay con el nombre elegido en la ventana del original. */
function saveNamedReplay(ui: UI, name: string): void {
  const duel = ui.duel;
  if (!duel || ui.duelGame === null) return;
  const human = ui.duelGame;
  const opponent = human === Game.Yugi ? Game.Kaiba : human === Game.Kaiba ? Game.Joey : Game.Yugi;
  const winner = duelResult(duel);
  const data: ReplayData = {
    game: gameKey(human),
    winner: winner === 'draw' ? -1 : winner === human ? 0 : 1,
    seed: ui.replaySeed,
    startingPlayer: ui.replayStartingPlayer,
    actions: duel.replayActions ?? [],
  };
  const storage = replayStorage();
  const existing = listReplays(storage).map((e) => e.name);
  const fileName = uniqueReplayName(existing, makeReplayFileName(name));
  saveReplay(storage, fileName, serializeReplay(data));
}

export function maybeAutoSaveReplay(ui: UI): void {
  const duel = ui.duel;
  if (!duel || ui.replayAutoSaved || ui.screen !== 'duel') return;
  // El original espera la respuesta SÍ/NO en la fase REPLAY antes de guardar.
  if (ui.victory && !ui.victory.answered) return;
  const result = duelResult(duel);
  if (result === 'ongoing' || ui.duelGame === null) return;
  const human = ui.duelGame;
  const opponent = human === Game.Yugi ? Game.Kaiba : human === Game.Kaiba ? Game.Joey : Game.Yugi;
  const winner = result === 'draw' ? -1 : result === human ? 0 : 1;
  const data: ReplayData = {
    game: gameKey(human),
    winner,
    seed: ui.replaySeed,
    startingPlayer: ui.replayStartingPlayer,
    actions: duel.replayActions ?? [],
  };
  const storage = replayStorage();
  const existing = listReplays(storage).map((e) => e.name);
  const fileName = uniqueReplayName(existing, makeReplayFileName(replayStamp()));
  saveReplay(storage, fileName, serializeReplay(data));
  ui.replayAutoSaved = true;
}

const REPLAY_LIST = { x: 170, y0: 150, w: 460, h: 34, pitch: 38, max: 9 } as const;
const REPLAY_LIST_OPEN = { x: 230, y: 530, w: 160, h: 42 } as const;
const REPLAY_LIST_BACK = { x: 410, y: 530, w: 160, h: 42 } as const;
const REPLAY_DETAIL = { x: 100, y: 152, w: 520, h: 360, lineH: 19 } as const;
const REPLAY_SCROLL_UP = { x: 640, y: 152, w: 48, h: 40 } as const;
const REPLAY_SCROLL_DOWN = { x: 640, y: 472, w: 48, h: 40 } as const;
const REPLAY_DETAIL_BACK = { x: 480, y: 540, w: 240, h: 42 } as const;

function replayVisibleLines(): number {
  return Math.floor(REPLAY_DETAIL.h / REPLAY_DETAIL.lineH);
}

function renderReplay(ui: UI): void {
  const { ctx } = ui;
  const game = ui.menuGame ?? Game.Yugi;
  const bg = getImage(ui, game, 'chrome/title_bg.png') ?? getImage(ui, game, 'chrome/title.png');
  if (bg) ctx.drawImage(bg, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  else drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#1a1410');

  if (ui.replayDetail) {
    centerText(ctx, replayLabel(ui.replayDetail.name), 640, SS(100), '#ffd700', SS(24), true);
    drawRect(ctx, SX(REPLAY_DETAIL.x), SY(REPLAY_DETAIL.y), SS(REPLAY_DETAIL.w), SS(REPLAY_DETAIL.h), 'rgba(10,8,4,0.9)', true);
    drawRect(ctx, SX(REPLAY_DETAIL.x), SY(REPLAY_DETAIL.y), SS(REPLAY_DETAIL.w), SS(REPLAY_DETAIL.h), '#d4af37', false, 2);
    const lines = ui.replayDetail.text.split(/\r?\n/);
    const visible = replayVisibleLines();
    ctx.font = `${SS(12)}px monospace`;
    ctx.fillStyle = '#fff';
    for (let i = 0; i < visible && ui.replayScroll + i < lines.length; i++) {
      ctx.fillText(lines[ui.replayScroll + i], SX(REPLAY_DETAIL.x + 8), SY(REPLAY_DETAIL.y + 15 + i * REPLAY_DETAIL.lineH));
    }
    const maxScroll = Math.max(0, lines.length - visible);
    titleButton(ctx, SX(REPLAY_SCROLL_UP.x), SY(REPLAY_SCROLL_UP.y), SS(REPLAY_SCROLL_UP.w), SS(REPLAY_SCROLL_UP.h), '▲', ui.replayScroll > 0 ? 'idle' : 'disabled');
    titleButton(ctx, SX(REPLAY_SCROLL_DOWN.x), SY(REPLAY_SCROLL_DOWN.y), SS(REPLAY_SCROLL_DOWN.w), SS(REPLAY_SCROLL_DOWN.h), '▼', ui.replayScroll < maxScroll ? 'idle' : 'disabled');
    titleButton(ctx, SX(REPLAY_DETAIL_BACK.x), SY(REPLAY_DETAIL_BACK.y), SS(REPLAY_DETAIL_BACK.w), SS(REPLAY_DETAIL_BACK.h), 'VOLVER', 'idle');
    return;
  }

  centerText(ctx, 'MODO REPETICIÓN', 640, SS(95), '#ffd700', SS(26), true);
  centerText(ctx, `${ui.replayList.length} grabación(es)`, 640, SS(125), '#ccc', SS(13));
  if (ui.replayList.length === 0) {
    centerText(ctx, 'No hay grabaciones guardadas.', 640, SS(300), '#fff', SS(16));
    centerText(ctx, 'Termina un duelo y se guardará una automáticamente.', 640, SS(330), '#aaa', SS(12));
  } else {
    const count = Math.min(REPLAY_LIST.max, ui.replayList.length);
    for (let i = 0; i < count; i++) {
      const state = i === ui.replayIndex ? 'selected' : 'idle';
      titleButton(ctx, SX(REPLAY_LIST.x), SY(REPLAY_LIST.y0 + i * REPLAY_LIST.pitch), SS(REPLAY_LIST.w), SS(REPLAY_LIST.h), replayLabel(ui.replayList[i].name), state);
    }
    if (ui.replayList.length > REPLAY_LIST.max) {
      centerText(ctx, `... y ${ui.replayList.length - REPLAY_LIST.max} más`, 640, SS(REPLAY_LIST.y0 + REPLAY_LIST.max * REPLAY_LIST.pitch + 2), '#aaa', SS(11));
    }
  }
  titleButton(ctx, SX(REPLAY_LIST_OPEN.x), SY(REPLAY_LIST_OPEN.y), SS(REPLAY_LIST_OPEN.w), SS(REPLAY_LIST_OPEN.h), 'ABRIR', ui.replayList.length > 0 ? 'idle' : 'disabled');
  titleButton(ctx, SX(REPLAY_LIST_BACK.x), SY(REPLAY_LIST_BACK.y), SS(REPLAY_LIST_BACK.w), SS(REPLAY_LIST_BACK.h), 'VOLVER', 'idle');
}

function handleReplayClick(ui: UI, x: number, y: number): void {
  if (ui.replayDetail) {
    if (inRect(x, y, SX(REPLAY_DETAIL_BACK.x), SY(REPLAY_DETAIL_BACK.y), SS(REPLAY_DETAIL_BACK.w), SS(REPLAY_DETAIL_BACK.h))) {
      ui.replayDetail = null;
      ui.replayScroll = 0;
      return;
    }
    const maxScroll = Math.max(0, ui.replayDetail.text.split(/\r?\n/).length - replayVisibleLines());
    if (inRect(x, y, SX(REPLAY_SCROLL_UP.x), SY(REPLAY_SCROLL_UP.y), SS(REPLAY_SCROLL_UP.w), SS(REPLAY_SCROLL_UP.h))) {
      ui.replayScroll = Math.max(0, ui.replayScroll - 6);
    } else if (inRect(x, y, SX(REPLAY_SCROLL_DOWN.x), SY(REPLAY_SCROLL_DOWN.y), SS(REPLAY_SCROLL_DOWN.w), SS(REPLAY_SCROLL_DOWN.h))) {
      ui.replayScroll = Math.min(maxScroll, ui.replayScroll + 6);
    }
    return;
  }
  const count = Math.min(REPLAY_LIST.max, ui.replayList.length);
  for (let i = 0; i < count; i++) {
    if (inRect(x, y, SX(REPLAY_LIST.x), SY(REPLAY_LIST.y0 + i * REPLAY_LIST.pitch), SS(REPLAY_LIST.w), SS(REPLAY_LIST.h))) {
      ui.replayIndex = i;
      openSelectedReplay(ui);
      return;
    }
  }
  if (inRect(x, y, SX(REPLAY_LIST_OPEN.x), SY(REPLAY_LIST_OPEN.y), SS(REPLAY_LIST_OPEN.w), SS(REPLAY_LIST_OPEN.h))) {
    openSelectedReplay(ui);
  } else if (inRect(x, y, SX(REPLAY_LIST_BACK.x), SY(REPLAY_LIST_BACK.y), SS(REPLAY_LIST_BACK.w), SS(REPLAY_LIST_BACK.h))) {
    ui.screen = 'duelSub';
  }
}

// ===== Constructor de deck: paridad con el original (S11Frame) ==============
// Geometría del frame 800x600 (medida del original). Posiciones SX/SY, tamaños SS.
const DECK_GRID = { x0: 266, y0: 26, cols: 10, rows: 4, tileW: 39, tileH: 68, pitchX: 39, pitchY: 95 } as const;
const DECK_PAGE_SIZE = 40;
const DECK_COUNTER = { x0: 222, x1: 256, y0: 53, pitch: 47, h: 47, plateTop: 22, plateH: 25 } as const;
const DECK_TOTAL = { x0: 222, y0: 331, x1: 256, y1: 378 } as const;
const DECK_TOTAL_PLATE = { x0: 222, y0: 354, x1: 256, y1: 379 } as const;
const DECK_SIDE = { x0: 222, y0: 460, x1: 256, y1: 485 } as const;
const DECK_FUSION = { x0: 222, y0: 566, x1: 256, y1: 591 } as const;
const DECK_FUSION_MINI = { x0: 264, y0: 543, x1: 306, y1: 600 } as const;
const DECK_LATERAL = { x0: 688, y0: 4, x1: 722, y1: 32 } as const;
const DECK_PAGER = {
  prev: { x0: 266, y0: 406, x1: 304, y1: 434 },
  label: { x0: 308, y0: 406, x1: 408, y1: 434 },
  next: { x0: 412, y0: 406, x1: 450, y1: 434 },
} as const;
const DECK_GEMS = { x0: 660, y0: 34, x1: 769, y1: 58 } as const;
const DECK_TRUNK = {
  box: TRUNK.box,
  panel: { x0: 680, y0: 0, x1: 800, y1: 600 },
  track: { x0: 776, y0: 63, x1: 792, y1: 568 },
  up: { x0: 776, y0: 49, x1: 792, y1: 63 },
  down: { x0: 776, y0: 568, x1: 792, y1: 582 },
  rowH: 54, rowPitch: 56, rowW: 79,
} as const;
const DECK_LEFT = {
  art: { x0: 0, y0: 0, x1: 217, y1: 600 },
  vortex: { x0: 18, y0: 98, x1: 202, y1: 378 },
  brown: { x0: 18, y0: 386, x1: 202, y1: 540 },
  clip: { x0: 18, y0: 98, x1: 202, y1: 540 },
  title: { x0: 18, y0: 8, x1: 219, y1: 54 },
  wallpaper: { x0: 217, y0: 0, x1: 691, y1: 600 },
} as const;
const DECK_DIALOG = {
  success: { x0: 207, y0: 256, x1: 593, y1: 344 },
  successOk: { x0: 362, y0: 312, x1: 437, y1: 332 },
  warning: { x0: 53, y0: 45, x1: 397, y1: 237 },
  warningMsg: { x0: 78, y0: 100, x1: 353, y1: 195 },
  warningOk: { x0: 188, y0: 203, x1: 263, y1: 223 },
  warningForce: { x0: 278, y0: 203, x1: 353, y1: 223 },
} as const;
// EXPORTAR/IMPORTAR/ATRÁS (Games.deckButtons): 95x28 / 95x28 / 95x39.
const DECK_BUTTONS: Record<string, { ex: number; ey: number; ix: number; iy: number; bx: number; by: number }> = {
  yugi: { ex: 7, ey: 59, ix: 112, iy: 59, bx: 60, by: 553 },
  kaiba: { ex: 17, ey: 55, ix: 107, iy: 55, bx: 60, by: 553 },
  joey: { ex: 10, ey: 59, ix: 112, iy: 59, bx: 61, by: 548 },
};
// Gemas de atributo (S11Frame.attrGems): TODOS + seis orbes + ABC.
const DECK_GEM_LIST: Array<[string | null, string]> = [
  [null, '#B8B0A0'],
  ['Dark', '#6A2D91'],
  ['Light', '#FFD24A'],
  ['Earth', '#B8860B'],
  ['Water', '#3A7BD5'],
  ['Fire', '#D5483A'],
  ['Wind', '#4CAF50'],
];
const DECK_GAME_LABELS: Record<string, string> = {
  yugi: 'Yugi the Destiny',
  kaiba: 'Kaiba the Revenge',
  joey: 'Joey the Passion',
};
const DECK_CATS: DeckCategory[] = ['NORMAL', 'EFECTO', 'MAGIA', 'TRAMPA', 'RITUAL'];

interface DeckRect { x: number; y: number; w: number; h: number }

function deckRect(r: { x0: number; y0: number; x1: number; y1: number }): DeckRect {
  return { x: SX(r.x0), y: SY(r.y0), w: SX(r.x1 - r.x0), h: SY(r.y1 - r.y0) };
}

function deckGame(ui: UI): Game {
  return ui.menuGame ?? Game.Yugi;
}

/** Contadores que el browser muestra/agrega (mazo vs lateral vs fusión). */
function deckBrowserCounts(ui: UI): Map<number, number> {
  if (ui.deckSideMode) return ui.sideCounts;
  if (ui.deckCategory === 'FUSION') return ui.fusionCounts;
  return ui.deckCounts;
}

function deckOrdered(ui: UI): number[] {
  const out: number[] = [];
  for (const [id, count] of deckBrowserCounts(ui)) {
    for (let i = 0; i < count; i++) out.push(id);
  }
  return out;
}

/** Rejilla central: el mazo actual (sin fusión, que tiene su propia pila). */
function deckMainOrdered(ui: UI, maps: EditorMaps): number[] {
  const ordered = deckOrdered(ui);
  if (ui.deckSideMode) return ordered;
  return ordered.filter((id) => DeckEditorPresenter.sectionOf(maps.typeById.get(id), maps.subTypeById.get(id)) !== 'FUSION');
}

function deckShowDetail(ui: UI): number | null {
  return ui.deckDetail ?? ui.deckSelected;
}

function deckSum(counts: Map<number, number>): number {
  let sum = 0;
  for (const n of counts.values()) sum += n;
  return sum;
}

function drawFitCenter(ctx: CanvasRenderingContext2D, img: HTMLImageElement, r: DeckRect): void {
  const scale = Math.min(r.w / img.naturalWidth, r.h / img.naturalHeight);
  const w = img.naturalWidth * scale;
  const h = img.naturalHeight * scale;
  ctx.drawImage(img, r.x + (r.w - w) / 2, r.y + (r.h - h) / 2, w, h);
}

/** Init de entrada al constructor (equivalente a onCreate de DeckEditorActivity). */
function deckEntryInit(ui: UI, game: Game): void {
  if (ui.deckInitGame === game) return;
  ui.deckInitGame = game;
  const working = loadWorkingDeck(game);
  ui.deckCounts = working.deckCounts;
  ui.fusionCounts = working.fusionCounts;
  ui.sideCounts = working.sideCounts;
  ui.deckLoaded = working.loadedDeck;
  ui.deckCategory = 'TODAS';
  ui.deckSideMode = false;
  ui.deckPage = 0;
  ui.deckAttr = null;
  ui.deckAbc = true;
  ui.deckSelected = null;
  ui.deckDetail = null;
  ui.deckCollapsed = true;
  ui.deckFirst = 0;
  ui.deckLastTap = null;
  ui.deckDrag = null;
  ui.deckSwipe = null;
  ui.deckDialog = null;
  topUpCollection(ui.deckCounts, ui.fusionCounts, ui.sideCounts);
  deckMaybeCrossGame(ui, game);
}

/** S10: avisa si el mazo cargado pertenece a otro juego. */
function deckMaybeCrossGame(ui: UI, game: Game): void {
  const deck = ui.deckLoaded;
  if (!deck) return;
  const key = gameKey(game);
  if (deck.game === key) return;
  const masks = poolMaskById();
  const bit = gameBit(game);
  const validation = DeckValidator.validate(deck.cards, masks, bit);
  const sideValidation = DeckValidator.validateSide(deck.side, masks, bit);
  const from = DECK_GAME_LABELS[deck.game] ?? deck.game;
  const here = DECK_GAME_LABELS[key] ?? key;
  let message = `Este mazo está guardado para ${from}.`;
  if (validation.ok && sideValidation.ok) {
    message += `\n\nTodas sus cartas son legales en ${here}, así que se cargá tal cual.`;
  } else {
    message += `\n\nEs ilegal en ${here}:`;
    if (!validation.ok) message += `\n\n${validation.message}`;
    if (!sideValidation.ok) message += `\n\n${sideValidation.message}`;
  }
  ui.deckDialog = {
    kind: 'crossgame',
    title: 'Mazo de otro juego',
    message,
    withForce: false,
    onOk: () => { ui.deckDialog = null; },
    onDiscard: () => {
      ui.deckCounts = new Map();
      ui.fusionCounts = new Map();
      ui.sideCounts = new Map();
      ui.deckLoaded = null;
      ui.deckDialog = null;
    },
  };
}

function renderDeckEditor(ui: UI): void {
  const { ctx } = ui;
  const game = deckGame(ui);
  const key = gameKey(game);
  const maps = editorMaps(game);
  deckEntryInit(ui, game);

  const leftArt = getImage(ui, game, 'chrome/deck_left.png');
  const wallpaper = getImage(ui, game, 'chrome/deck_wallpaper.png');

  // 1. Pergamino base + papel tapiz + columna izquierda (kabegami_l).
  drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#EAD5A8', true);
  if (wallpaper) {
    const r = deckRect(DECK_LEFT.wallpaper);
    ctx.drawImage(wallpaper, r.x, r.y, r.w, r.h);
  }
  if (leftArt) {
    const r = deckRect(DECK_LEFT.art);
    ctx.drawImage(leftArt, r.x, r.y, r.w, r.h);
  } else {
    const r = deckRect(DECK_LEFT.art);
    drawRect(ctx, r.x, r.y, r.w, r.h, '#D8A858', true);
  }
  // 2. Vortex (dorso) siempre visible.
  const back = getImage(ui, game, 'cards/back.png');
  if (back) {
    const r = deckRect(DECK_LEFT.vortex);
    ctx.drawImage(back, r.x, r.y, r.w, r.h);
  }
  // 3. Fallbacks si no cargó el arte izquierdo.
  if (!leftArt) {
    const r = deckRect(DECK_LEFT.brown);
    drawRect(ctx, r.x, r.y, r.w, r.h, '#5C3A1E', true);
    renderDeckTitleFallback(ui);
  }
  // 4. Detalle de carta (panel izquierdo).
  const showDetail = deckShowDetail(ui);
  if (showDetail !== null) renderDeckDetail(ui, game, maps, showDetail);
  // 5. Rejilla del mazo + pager.
  renderDeckGrid(ui, game, maps);
  renderDeckPager(ui, maps);
  // 6. Contadores + lateral + gemas.
  renderDeckCounters(ui, maps);
  renderDeckLateral(ui, game);
  renderDeckGems(ui, game);
  // 7. Botones EXPORTAR/IMPORTAR/ATRÁS (solo fallback; el arte los trae).
  if (!leftArt) renderDeckNavFallback(ui, game);
  // 8. Baúl + franja derecha.
  renderDeckTrunk(ui, game, maps);
  renderDeckRightStrip(ui, game);
  // 9. Diálogo + toast.
  renderDeckDialog(ui, game);
  renderDeckToast(ui);
  if (ui.deckBig !== null) {
    const owned = loadCollection()[ui.deckBig] ?? 0;
    const inDeck = (ui.deckCounts.get(ui.deckBig) ?? 0) + (ui.fusionCounts.get(ui.deckBig) ?? 0)
      + (ui.sideCounts.get(ui.deckBig) ?? 0);
    drawBigCard(ui, game, ui.deckBig, deckMagnifierFooter(owned, inDeck));
  }
}

function renderDeckTitleFallback(ui: UI): void {
  const { ctx } = ui;
  const r = deckRect(DECK_LEFT.title);
  drawRect(ctx, r.x, r.y, r.w, r.h, '#3A3400', true);
  drawRect(ctx, r.x, r.y, r.w, r.h, '#C8A040', false, 2);
  ctx.save();
  ctx.fillStyle = '#EDD988';
  ctx.font = `bold ${SS(17)}px serif`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('Construcción de Deck', r.x + r.w / 2, r.y + r.h / 2);
  ctx.restore();
}

function deckButton(ui: UI, x: number, y: number, w: number, h: number, label: string, size = 10): void {
  const { ctx } = ui;
  const r = { x: SX(x), y: SY(y), w: SX(w), h: SY(h) };
  drawRect(ctx, r.x, r.y, r.w, r.h, '#E8C89A5C', true);
  drawRect(ctx, r.x, r.y, r.w, r.h, '#6B3A12', false, 2);
  ctx.save();
  ctx.fillStyle = '#3A1004';
  ctx.font = `bold ${SS(size)}px monospace`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(label, r.x + r.w / 2, r.y + r.h / 2);
  ctx.restore();
}

function renderDeckNavFallback(ui: UI, game: Game): void {
  const b = DECK_BUTTONS[gameKey(game)] ?? DECK_BUTTONS.yugi;
  deckButton(ui, b.ex, b.ey, 95, 28, 'EXPORTAR');
  deckButton(ui, b.ix, b.iy, 95, 28, 'IMPORTAR');
  deckButton(ui, b.bx, b.by, 95, 39, 'ATRÁS');
}

function renderDeckGrid(ui: UI, game: Game, maps: EditorMaps): void {
  const { ctx } = ui;
  const mainOrdered = deckMainOrdered(ui, maps);
  const pages = DeckEditorPresenter.pageCount(mainOrdered.length, DECK_PAGE_SIZE);
  if (ui.deckPage >= pages) ui.deckPage = pages - 1;
  const grid = deckRect({
    x0: DECK_GRID.x0,
    y0: DECK_GRID.y0,
    x1: DECK_GRID.x0 + DECK_GRID.cols * DECK_GRID.pitchX,
    y1: DECK_GRID.y0 + DECK_GRID.rows * DECK_GRID.pitchY,
  });
  if (mainOrdered.length === 0) {
    ctx.save();
    ctx.fillStyle = '#5A1E08';
    ctx.font = `${SS(12)}px monospace`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    const msg = ui.deckSideMode ? 'Mazo lateral vacío.' : 'El mazo está vacío: toca una carta del bañl para agregarla.';
    ctx.fillText(msg, grid.x + grid.w / 2, grid.y + grid.h / 2);
    ctx.restore();
    return;
  }
  const pageCards = DeckEditorPresenter.pageSlice(mainOrdered, ui.deckPage, DECK_PAGE_SIZE);
  for (let index = 0; index < pageCards.length; index++) {
    const col = index % DECK_GRID.cols;
    const row = Math.floor(index / DECK_GRID.cols);
    const x0 = DECK_GRID.x0 + col * DECK_GRID.pitchX;
    const y0 = DECK_GRID.y0 + row * DECK_GRID.pitchY;
    const r = deckRect({ x0, y0, x1: x0 + DECK_GRID.tileW, y1: y0 + DECK_GRID.tileH });
    const id = pageCards[index];
    const full = ensureCardImage(ui, game, id);
    const mini = ensureMiniImage(ui, game, id);
    const img = full && full.complete && full.naturalWidth > 0 ? full : mini;
    if (img && img.complete && img.naturalWidth > 0) ctx.drawImage(img, r.x, r.y, r.w, r.h);
    else drawRect(ctx, r.x, r.y, r.w, r.h, '#16100A', true);
    // S12: NUEVO stamp (shipped duel/get/card_new_s, 139x45) on new cards.
    if (ui.newCards.has(id)) {
      const nuevo = getImage(ui, game, 'fx/get/card_new_s.png');
      if (nuevo && nuevo.complete && nuevo.naturalWidth > 0) {
        const h = r.w * 45 / 139;
        ctx.drawImage(nuevo, r.x, r.y + r.h - h, r.w, h);
      }
    }
  }
}

function renderDeckPager(ui: UI, maps: EditorMaps): void {
  const { ctx } = ui;
  const mainOrdered = deckMainOrdered(ui, maps);
  const pages = DeckEditorPresenter.pageCount(mainOrdered.length, DECK_PAGE_SIZE);
  const label = `${ui.deckPage + 1} / ${pages}`;
  const prev = DECK_PAGER.prev;
  const next = DECK_PAGER.next;
  const lab = DECK_PAGER.label;
  deckButton(ui, prev.x0, prev.y0, prev.x1 - prev.x0, prev.y1 - prev.y0, '▲', 20);
  deckButton(ui, next.x0, next.y0, next.x1 - next.x0, next.y1 - next.y0, '▼', 20);
  const r = deckRect(lab);
  drawRect(ctx, r.x, r.y, r.w, r.h, '#F0F1DCB0', true);
  drawRect(ctx, r.x, r.y, r.w, r.h, '#8A6234', false, 1);
  ctx.save();
  ctx.fillStyle = '#3A1004';
  ctx.font = `bold ${SS(10)}px monospace`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(label, r.x + r.w / 2, r.y + r.h / 2);
  ctx.restore();
}

function deckCountText(ui: UI, text: string, r: DeckRect, size: number): void {
  const { ctx } = ui;
  ctx.save();
  ctx.fillStyle = '#FFFFFF';
  ctx.font = `bold ${SS(size)}px monospace`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.shadowColor = '#000000';
  ctx.shadowBlur = 2;
  ctx.shadowOffsetX = 1;
  ctx.shadowOffsetY = 1;
  ctx.fillText(text, r.x + r.w / 2, r.y + r.h / 2);
  ctx.restore();
}

function renderDeckCounters(ui: UI, maps: EditorMaps): void {
  const { ctx } = ui;
  const counts = DeckEditorPresenter.categoryCounts(ui.deckCounts, maps.typeById, maps.subTypeById);
  for (let i = 0; i < DECK_CATS.length; i++) {
    const cat = DECK_CATS[i];
    const plate = deckRect({
      x0: DECK_COUNTER.x0,
      y0: DECK_COUNTER.y0 + i * DECK_COUNTER.pitch + DECK_COUNTER.plateTop,
      x1: DECK_COUNTER.x1,
      y1: DECK_COUNTER.y0 + i * DECK_COUNTER.pitch + DECK_COUNTER.plateTop + DECK_COUNTER.plateH,
    });
    deckCountText(ui, String(counts.get(cat) ?? 0), plate, 16);
  }
  deckCountText(ui, String(counts.get('TODAS') ?? 0), deckRect(DECK_TOTAL_PLATE), 18);
  deckCountText(ui, String(deckSum(ui.sideCounts)), deckRect(DECK_SIDE), 14);
  deckCountText(ui, String(deckSum(ui.fusionCounts)), deckRect(DECK_FUSION), 14);
  const fusionIds = [...ui.fusionCounts.keys()];
  if (fusionIds.length > 0) {
    const mini = ensureMiniImage(ui, deckGame(ui), fusionIds[0]);
    if (mini && mini.complete && mini.naturalWidth > 0) {
      drawFitCenter(ctx, mini, deckRect(DECK_FUSION_MINI));
    }
  }
}

function renderDeckLateral(ui: UI, game: Game): void {
  const { ctx } = ui;
  const r = deckRect(DECK_LATERAL);
  const arrows = getImage(ui, game, 'chrome/deck_swap_arrows.png');
  if (arrows) {
    ctx.drawImage(arrows, r.x, r.y, r.w, r.h);
    return;
  }
  drawRect(ctx, r.x, r.y, r.w, r.h, ui.deckSideMode ? '#F0B87830' : '#E8C89A5C', true);
  drawRect(ctx, r.x, r.y, r.w, r.h, '#6B3A12', false, 2);
  ctx.save();
  ctx.fillStyle = '#3A1004';
  ctx.font = `bold ${SS(9)}px monospace`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('Lateral', r.x + r.w / 2, r.y + r.h / 2);
  ctx.restore();
}

function renderDeckGems(ui: UI, game: Game): void {
  const { ctx } = ui;
  const orb = 11;
  const gap = 1.5;
  const abcW = 20;
  const total = orb * 7 + gap * 6 + gap + abcW;
  const x0 = DECK_GEMS.x0 + (DECK_GEMS.x1 - DECK_GEMS.x0 - total) / 2;
  const top = DECK_GEMS.y0 + (DECK_GEMS.y1 - DECK_GEMS.y0 - orb) / 2;
  for (let i = 0; i < DECK_GEM_LIST.length; i++) {
    const [attr, color] = DECK_GEM_LIST[i];
    const left = x0 + i * (orb + gap);
    const r = deckRect({ x0: left, y0: top, x1: left + orb, y1: top + orb });
    const active = ui.deckAttr === attr;
    ctx.save();
    ctx.beginPath();
    ctx.arc(r.x + r.w / 2, r.y + r.h / 2, r.w / 2, 0, Math.PI * 2);
    ctx.fillStyle = color;
    ctx.fill();
    ctx.lineWidth = SS(active ? 3 : 1);
    ctx.strokeStyle = active ? '#FFD24A' : 'rgba(0,0,0,0.35)';
    ctx.stroke();
    ctx.restore();
  }
  const abcLeft = x0 + 7 * (orb + gap);
  const abcTop = DECK_GEMS.y0 + (DECK_GEMS.y1 - DECK_GEMS.y0 - 20) / 2;
  const r = deckRect({ x0: abcLeft, y0: abcTop, x1: abcLeft + abcW, y1: abcTop + 20 });
  drawRect(ctx, r.x, r.y, r.w, r.h, '#3A3A3A', true);
  drawRect(ctx, r.x, r.y, r.w, r.h, ui.deckAbc ? '#FFD24A' : 'rgba(0,0,0,0.35)', false, ui.deckAbc ? 2 : 1);
  ctx.save();
  ctx.fillStyle = '#FFD24A';
  ctx.font = `bold ${SS(9)}px serif`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('ABC', r.x + r.w / 2, r.y + r.h / 2);
  ctx.restore();
}

function wrapLines(ctx: CanvasRenderingContext2D, text: string, maxW: number): string[] {
  const words = text.split(' ');
  const lines: string[] = [];
  let line = '';
  for (const word of words) {
    const test = line ? `${line} ${word}` : word;
    if (ctx.measureText(test).width > maxW && line) {
      lines.push(line);
      line = word;
    } else {
      line = test;
    }
  }
  if (line) lines.push(line);
  return lines;
}

/** Panel izquierdo de detalle (S19.33): arte + nombre + tipo + descripción + stats. */
function renderDeckDetail(ui: UI, game: Game, maps: EditorMaps, id: number): void {
  const { ctx } = ui;
  const clip = deckRect(DECK_LEFT.clip);
  const info = DeckEditorPresenter.detailInfo(id, maps.names, maps.typeById, maps.subTypeById, maps.atkById, maps.defById, maps.levelById, maps.descById);
  const pad = SX(4);
  // ✕ (cierra detalle y selección).
  ctx.save();
  ctx.fillStyle = '#FFD24A';
  ctx.font = `${SS(13)}px monospace`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('✕', clip.x + clip.w - pad - SX(10), clip.y + SY(2) + SS(7));
  ctx.restore();
  // Arte (FIT_CENTER, h280).
  const art = { x: clip.x, y: clip.y + SY(18), w: clip.w, h: SY(280) };
  const full = ensureCardImage(ui, game, id);
  if (full && full.complete && full.naturalWidth > 0) drawFitCenter(ctx, full, art);
  else {
    drawRect(ctx, art.x, art.y, art.w, art.h, '#2b2b4a', true);
    ctx.save();
    ctx.fillStyle = '#FFD24A';
    ctx.font = `bold ${SS(16)}px monospace`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(info.name.slice(0, 20), art.x + art.w / 2, art.y + art.h / 2);
    ctx.restore();
  }
  // Lupa (CardMagnifier.icon): abre la vista ampliada de esta carta.
  const lensX = art.x + art.w - SS(30), lensY = art.y + art.h - SS(30);
  ctx.save();
  ctx.fillStyle = 'rgba(244,228,190,0.9)';
  ctx.beginPath(); ctx.arc(lensX + SS(13), lensY + SS(13), SS(13), 0, Math.PI * 2); ctx.fill();
  ctx.strokeStyle = '#6B3A1A'; ctx.lineWidth = 2; ctx.stroke();
  ctx.strokeStyle = '#2A1408'; ctx.lineWidth = 3;
  ctx.beginPath(); ctx.arc(lensX + SS(11), lensY + SS(11), SS(5), 0, Math.PI * 2); ctx.stroke();
  ctx.beginPath(); ctx.moveTo(lensX + SS(15), lensY + SS(15)); ctx.lineTo(lensX + SS(21), lensY + SS(21)); ctx.stroke();
  ctx.restore();
  // Nombre (17px serif bold gold, 1 línea).
  ctx.save();
  ctx.fillStyle = '#FFD24A';
  ctx.font = `bold ${SS(17)}px serif`;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText(info.name, clip.x + pad, clip.y + SY(306));
  ctx.restore();
  // Tipo (13px serif verde).
  ctx.save();
  ctx.fillStyle = '#33D933';
  ctx.font = `${SS(13)}px serif`;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText(info.typeLabel, clip.x + pad, clip.y + SY(328));
  ctx.restore();
  // Descripción (13px serif blanca) + mini-scrollbar.
  const desc = { x: clip.x + pad, y: clip.y + SY(344), w: clip.w - SX(16) - pad * 2, h: SY(75) };
  const lineH = SS(16);
  ctx.save();
  ctx.font = `${SS(13)}px serif`;
  const lines = wrapLines(ctx, info.description, desc.w);
  const contentH = Math.max(1, lines.length * lineH);
  ctx.beginPath();
  ctx.rect(desc.x, desc.y, desc.w, desc.h);
  ctx.clip();
  ctx.fillStyle = '#FFFFFF';
  ctx.textAlign = 'left';
  ctx.textBaseline = 'top';
  for (let i = 0; i < lines.length; i++) {
    ctx.fillText(lines[i], desc.x, desc.y + i * lineH - ui.deckDescScroll);
  }
  ctx.restore();
  // Mini-scrollbar (16x75): ▲ / track / thumb / ▼.
  const strip = { x: clip.x + clip.w - SX(16), y: desc.y, w: SX(16), h: desc.h };
  ctx.save();
  ctx.fillStyle = '#FFD24A';
  ctx.font = `bold ${SS(10)}px serif`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('▲', strip.x + strip.w / 2, strip.y + SS(7));
  ctx.fillText('▼', strip.x + strip.w / 2, strip.y + strip.h - SS(7));
  ctx.restore();
  const track = { x: strip.x, y: strip.y + SY(14), w: strip.w, h: strip.h - SY(28) };
  drawRect(ctx, track.x, track.y, track.w, track.h, 'rgba(0,0,0,0.35)', true);
  const maxScroll = Math.max(1, contentH - desc.h);
  const ratio = Math.min(1, Math.max(0, ui.deckDescScroll / maxScroll));
  if (contentH > desc.h) {
    const thumbH = SS(15);
    const thumbY = track.y + ratio * (track.h - thumbH);
    drawRect(ctx, strip.x + SX(1), thumbY, SX(13), thumbH, '#C8A040', true);
  }
  // Stats (15px serif bold gold) al fondo.
  if (info.atk > 0 || info.def > 0) {
    ctx.save();
    ctx.fillStyle = '#FFD24A';
    ctx.font = `bold ${SS(15)}px serif`;
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    ctx.fillText(`ATK/${info.atk}  DEF/${info.def}`, clip.x + pad, clip.y + clip.h - SY(14));
    ctx.restore();
  }
}

/** Filas del baúl: poseídas > 0, filtro por gema, ABC o ATK/DEF. */
function deckTrunkRows(ui: UI, maps: EditorMaps): DetailRow[] {
  const owned = loadCollectionMap();
  let ids = maps.poolIds.filter((id) => (owned.get(id) ?? 0) > 0);
  if (ui.deckAttr !== null) ids = ids.filter((id) => maps.attrById.get(id) === ui.deckAttr);
  const sorted = [...ids];
  if (ui.deckAbc) {
    sorted.sort((a, b) => (maps.names.get(a) ?? '').localeCompare(maps.names.get(b) ?? ''));
  } else {
    sorted.sort((a, b) => (maps.atkById.get(b) ?? 0) - (maps.atkById.get(a) ?? 0) || (maps.defById.get(a) ?? 0) - (maps.defById.get(b) ?? 0));
  }
  return sorted.map((id) => ({
    id,
    name: maps.names.get(id) ?? `Carta #${id}`,
    atk: maps.atkById.get(id) ?? 0,
    def: maps.defById.get(id) ?? 0,
    count: owned.get(id) ?? 0,
    iconX: DeckEditorPresenter.detailIconX(maps.attrById.get(id) ?? '', maps.typeById.get(id) ?? ''),
  }));
}

function deckRowText(ui: UI, text: string, x: number, y: number, w: number, h: number, size: number, color = '#6B0F0F'): void {
  const { ctx } = ui;
  ctx.save();
  ctx.fillStyle = color;
  ctx.font = `bold ${SS(size)}px monospace`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  if (text.includes('\n')) {
    const parts = text.split('\n');
    ctx.fillText(parts[0], x + w / 2, y + h / 2 - SS(size) / 2);
    ctx.fillText(parts[1], x + w / 2, y + h / 2 + SS(size) / 2);
  } else {
    ctx.fillText(text, x + w / 2, y + h / 2);
  }
  ctx.restore();
}

function renderDeckTrunkRow(ui: UI, game: Game, row: DetailRow, x: number, y: number, selected: boolean): void {
  const { ctx } = ui;
  const w = SX(DECK_TRUNK.rowW);
  const h = SS(DECK_TRUNK.rowH);
  if (selected) {
    drawRect(ctx, x, y, w, h, 'rgba(255,210,74,0.19)', true);
    drawRect(ctx, x, y, w, h, '#FFD24A', false, 2);
  }
  // Mini (FIT_CENTER, alfa 0.5).
  const mini = ensureMiniImage(ui, game, row.id);
  const miniR = { x: x + SX(2), y: y + SS(ui.deckCollapsed ? 2 : 4), w: SX(34), h: SS(ui.deckCollapsed ? 50 : 46) };
  if (mini && mini.complete && mini.naturalWidth > 0) {
    ctx.save();
    ctx.globalAlpha = 0.5;
    drawFitCenter(ctx, mini, miniR);
    ctx.restore();
  }
  if (ui.deckCollapsed) {
    if (row.atk > 0 || row.def > 0) {
      deckRowText(ui, String(row.atk), x + SX(38), y + SS(3), SX(24), SS(18), 14);
      deckRowText(ui, String(row.def), x + SX(38), y + SS(26), SX(24), SS(18), 14);
    }
  } else {
    ctx.save();
    ctx.fillStyle = '#6B0F0F';
    ctx.font = `bold ${SS(8)}px serif`;
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    ctx.fillText(row.name, x + SX(38), y + SS(15));
    ctx.restore();
    if (row.atk > 0 || row.def > 0) {
      deckRowText(ui, `${row.atk}\n${row.def}`, x + SX(38), y + SS(24), SX(30), SS(26), 12);
    }
    if (row.iconX >= 0) {
      const icon = getImage(ui, game, `chrome/deck_zokusei_${Math.round(row.iconX / 16)}.png`);
      if (icon) ctx.drawImage(icon, x + SX(56), y + SS(32), SX(16), SX(16));
    }
    if (row.count > 1) {
      deckRowText(ui, String(row.count), x + SX(66), y + SS(30), SX(9), SS(16), 10, '#FFFFFF');
    }
  }
}

function renderDeckTrunk(ui: UI, game: Game, maps: EditorMaps): void {
  const { ctx } = ui;
  // kaban.bmp (189x600) blitted 1:1 and FIXED at (680,0), measured on the
  // original: the column is identical in every scroll state, so rows only
  // ever sit on its 56px grid (trunk.ts).
  const trunkBg = getImage(ui, game, 'chrome/deck_kaban.png');
  if (trunkBg) {
    const r = deckRect({ x0: TRUNK.kabanX, y0: 0, x1: TRUNK.kabanX + 189, y1: 600 });
    const clipR = deckRect(DECK_TRUNK.panel);
    ctx.save();
    ctx.beginPath();
    ctx.rect(clipR.x, clipR.y, clipR.w, clipR.h);
    ctx.clip();
    ctx.drawImage(trunkBg, r.x, r.y, r.w, r.h);
    ctx.restore();
  } else {
    const panel = deckRect(DECK_TRUNK.panel);
    drawRect(ctx, panel.x, panel.y, panel.w, panel.h, '#E8D0A0', true);
    drawRect(ctx, panel.x, panel.y, panel.w, panel.h, '#8A6234', false, 1);
  }
  const box = deckRect(DECK_TRUNK.box);
  const rows = deckTrunkRows(ui, maps);
  if (ui.deckFirst > trunkMaxFirst(rows.length)) ui.deckFirst = trunkMaxFirst(rows.length);
  renderDeckTrunkTopZone(ui, game, rows);
  ctx.save();
  ctx.beginPath();
  ctx.rect(box.x, box.y, box.w, box.h);
  ctx.clip();
  if (rows.length === 0) {
    ctx.save();
    ctx.fillStyle = '#5A1E08';
    ctx.font = `${SS(9)}px monospace`;
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    ctx.fillText('Sin cartas', box.x + SX(6), box.y + SS(27));
    ctx.restore();
  } else {
    for (let slot = 0; slot < TRUNK.rows; slot++) {
      const i = ui.deckFirst + slot;
      if (i >= rows.length) break;
      renderDeckTrunkRow(ui, game, rows[i], box.x, SY(trunkRowTop(slot)), ui.deckSelected === rows[i].id);
    }
  }
  ctx.restore();
}

/**
 * Top zone above the rows (fy 32..88): the original draws the item at
 * first-1 (mini at alpha 0.5 + dark red ATK/DEF digits right-aligned at
 * fx 758). At first = 0 it shows a face-down placeholder cropped from its
 * own capture, which is not extracted here, so the zone stays empty.
 */
function renderDeckTrunkTopZone(ui: UI, game: Game, rows: DetailRow[]): void {
  const idx = trunkTopZoneItem(ui.deckFirst);
  if (idx < 0 || idx >= rows.length) return;
  const { ctx } = ui;
  const row = rows[idx];
  const mini = ensureMiniImage(ui, game, row.id);
  if (mini && mini.complete && mini.naturalWidth > 0) {
    ctx.save();
    ctx.globalAlpha = 0.5;
    drawFitCenter(ctx, mini, deckRect(TRUNK.topMini));
    ctx.restore();
  }
  if (row.atk > 0 || row.def > 0) {
    ctx.save();
    ctx.fillStyle = '#6B0F0F';
    ctx.font = `bold ${SS(11)}px serif`;
    ctx.textAlign = 'right';
    ctx.textBaseline = 'middle';
    const atk = deckRect(TRUNK.topAtk);
    const def = deckRect(TRUNK.topDef);
    ctx.fillText(String(row.atk), atk.x + atk.w, atk.y + atk.h / 2);
    ctx.fillText(String(row.def), def.x + def.w, def.y + def.h / 2);
    ctx.restore();
  }
}

function renderDeckRightStrip(ui: UI, game: Game): void {
  const { ctx } = ui;
  const r = deckRect({ x0: 769, y0: 0, x1: 800, y1: 600 });
  const strip = getImage(ui, game, 'chrome/deck_right.png');
  if (strip) ctx.drawImage(strip, r.x, r.y, r.w, r.h);
  else drawRect(ctx, r.x, r.y, r.w, r.h, '#2850A0', true);
  // Thumb (kaban_bar 18x68) en el track.
  const track = deckRect(DECK_TRUNK.track);
  const thumbH = SS(68);
  const thumbY = SY(trunkThumbTop(ui.deckFirst));
  const thumb = getImage(ui, game, 'chrome/deck_kaban_bar.png');
  if (thumb) ctx.drawImage(thumb, track.x - SX(1), thumbY, SX(18), thumbH);
  // Flechas del track (bar_up / bar_down).
  const up = getImage(ui, game, 'chrome/deck_bar_up.png');
  const down = getImage(ui, game, 'chrome/deck_bar_down.png');
  const upR = deckRect(DECK_TRUNK.up);
  const downR = deckRect(DECK_TRUNK.down);
  if (up) ctx.drawImage(up, upR.x, upR.y, upR.w, upR.h);
  else deckButton(ui, DECK_TRUNK.up.x0, DECK_TRUNK.up.y0, 16, 14, '▲', 10);
  if (down) ctx.drawImage(down, downR.x, downR.y, downR.w, downR.h);
  else deckButton(ui, DECK_TRUNK.down.x0, DECK_TRUNK.down.y0, 16, 14, '▼', 10);
}

function renderDeckDialog(ui: UI, game: Game): void {
  const { ctx } = ui;
  const dlg = ui.deckDialog;
  if (!dlg) return;
  if (dlg.kind === 'success') {
    const r = deckRect(DECK_DIALOG.success);
    const art = getImage(ui, game, 'chrome/deck_w_success.png');
    if (art) ctx.drawImage(art, r.x, r.y, r.w, r.h);
    else {
      drawRect(ctx, r.x, r.y, r.w, r.h, '#F0F1DCB0', true);
      drawRect(ctx, r.x, r.y, r.w, r.h, '#8A6234', false, 2);
    }
    const ok = deckRect(DECK_DIALOG.successOk);
    const okArt = getImage(ui, game, 'chrome/deck_ok_idle.png');
    if (okArt) ctx.drawImage(okArt, ok.x, ok.y, ok.w, ok.h);
    else deckButton(ui, DECK_DIALOG.successOk.x0, DECK_DIALOG.successOk.y0, 75, 20, 'OK', 10);
    return;
  }
  // warning / crossgame
  const r = deckRect(DECK_DIALOG.warning);
  const art = getImage(ui, game, 'chrome/deck_w_warning.png');
  if (art) ctx.drawImage(art, r.x, r.y, r.w, r.h);
  else {
    drawRect(ctx, r.x, r.y, r.w, r.h, '#F0F1DCB0', true);
    drawRect(ctx, r.x, r.y, r.w, r.h, '#8A6234', false, 2);
  }
  // Título (solo el diálogo cross-game, que es un AlertDialog nativo).
  const textTop = deckRect(DECK_DIALOG.warningMsg).y;
  if (dlg.kind === 'crossgame' && dlg.title) {
    ctx.save();
    ctx.fillStyle = '#FFFFFF';
    ctx.font = `bold ${SS(12)}px monospace`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(dlg.title, r.x + r.w / 2, r.y + SY(24));
    ctx.restore();
  }
  // Mensaje (11px blanca, pad4, scrollable).
  const msg = deckRect(DECK_DIALOG.warningMsg);
  ctx.save();
  ctx.font = `${SS(11)}px monospace`;
  const lines = wrapLines(ctx, dlg.message, msg.w - SX(8));
  ctx.fillStyle = '#FFFFFF';
  ctx.textAlign = 'left';
  ctx.textBaseline = 'top';
  const maxLines = Math.floor(msg.h / SS(14));
  for (let i = 0; i < Math.min(lines.length, maxLines); i++) {
    ctx.fillText(lines[i], msg.x + SX(4), textTop + i * SS(14));
  }
  ctx.restore();
  // Botones: cross-game → "Usar mazo" / "Descartar mazo"; warning → OK / "Guardar igual".
  const ok = deckRect(DECK_DIALOG.warningOk);
  const okArt = getImage(ui, game, 'chrome/deck_ok_idle.png');
  if (dlg.kind === 'crossgame') {
    deckButton(ui, DECK_DIALOG.warningOk.x0, DECK_DIALOG.warningOk.y0, 75, 20, 'Usar mazo', 10);
  } else if (okArt) {
    ctx.drawImage(okArt, ok.x, ok.y, ok.w, ok.h);
  } else {
    deckButton(ui, DECK_DIALOG.warningOk.x0, DECK_DIALOG.warningOk.y0, 75, 20, 'OK', 10);
  }
  if (dlg.onDiscard) {
    deckButton(ui, DECK_DIALOG.warningForce.x0, DECK_DIALOG.warningForce.y0, 75, 20, 'Descartar mazo', 10);
  } else if (dlg.withForce) {
    deckButton(ui, DECK_DIALOG.warningForce.x0, DECK_DIALOG.warningForce.y0, 75, 20, 'Guardar igual', 10);
  }
}

function renderDeckToast(ui: UI): void {
  const { ctx } = ui;
  if (!ui.deckToast || Date.now() >= ui.deckToastUntil) return;
  const text = ui.deckToast;
  ctx.save();
  ctx.font = `bold ${SS(12)}px monospace`;
  const w = ctx.measureText(text).width + SX(16);
  const h = SY(26);
  const x = (SURFACE_WIDTH - w) / 2;
  const y = SURFACE_HEIGHT - SY(40);
  drawRect(ctx, x, y, w, h, 'rgba(20,10,4,0.9)', true);
  drawRect(ctx, x, y, w, h, '#C8A040', false, 1);
  ctx.fillStyle = '#FFD24A';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(text, SURFACE_WIDTH / 2, y + h / 2);
  ctx.restore();
}

function countIdsLocal(ids: number[]): Map<number, number> {
  const m = new Map<number, number>();
  for (const id of ids) m.set(id, (m.get(id) ?? 0) + 1);
  return m;
}

function expandCounts(map: Map<number, number>): number[] {
  const out: number[] = [];
  for (const [id, n] of map) for (let i = 0; i < n; i++) out.push(id);
  return out;
}

/** Suma una copia a la pila correspondiente (mazo / lateral / fusión). */
function deckAddToDeck(ui: UI, game: Game, id: number): void {
  const maps = editorMaps(game);
  const owned = loadCollectionMap();
  const result = DeckEditorPresenter.add(deckBrowserCounts(ui), owned, id);
  if (result.kind === 'rejected') {
    ui.deckToast = result.message;
    ui.deckToastUntil = Date.now() + 2000;
    return;
  }
  ui.deckSelected = null;
  ui.deckLastTap = null;
  if (ui.deckSideMode) ui.sideCounts = result.deckCounts;
  else if (DeckEditorPresenter.sectionOf(maps.typeById.get(id), maps.subTypeById.get(id)) === 'FUSION') ui.fusionCounts = result.deckCounts;
  else ui.deckCounts = result.deckCounts;
}

/** Quita una copia de la pila correspondiente (drag a la derecha en un tile). */
function deckRemoveFromDeck(ui: UI, game: Game, id: number): void {
  const maps = editorMaps(game);
  if (ui.deckSideMode) ui.sideCounts = DeckEditorPresenter.remove(ui.sideCounts, id);
  else if (DeckEditorPresenter.sectionOf(maps.typeById.get(id), maps.subTypeById.get(id)) === 'FUSION') ui.fusionCounts = DeckEditorPresenter.remove(ui.fusionCounts, id);
  else ui.deckCounts = DeckEditorPresenter.remove(ui.deckCounts, id);
}

/** ATRÁS: valida y guarda en silencio si es válido; vuelve al menú igual. */
function deckFinishSaving(ui: UI, game: Game): void {
  saveWorkingDeck(game, expandCounts(ui.deckCounts), expandCounts(ui.fusionCounts), expandCounts(ui.sideCounts));
  ui.deckInitGame = null;
  ui.screen = 'menu';
}

function deckExport(ui: UI, game: Game): void {
  try {
    const bytes = encodeExportDeck(expandCounts(ui.deckCounts), expandCounts(ui.fusionCounts));
    const blob = new Blob([bytes.slice()], { type: 'application/octet-stream' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${gameKey(game)}.ydc`;
    a.click();
    URL.revokeObjectURL(url);
    ui.deckDialog = { kind: 'success', message: '', withForce: false, onOk: () => { ui.deckDialog = null; } };
  } catch (e) {
    ui.deckToast = `No se pudo exportar: ${e instanceof Error ? e.message : String(e)}`;
    ui.deckToastUntil = Date.now() + 2000;
  }
}

function deckImport(ui: UI, game: Game): void {
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = '.ydc,application/octet-stream';
  input.onchange = () => {
    const file = input.files?.[0];
    if (!file) return;
    file.arrayBuffer().then((buf) => {
      try {
        const decoded = decodeImportedDeck(new Uint8Array(buf));
        if (!decoded) {
          ui.deckDialog = {
            kind: 'warning',
            message: 'Archivo no válido: no se pudo leer el mazo.',
            withForce: false,
            onOk: () => { ui.deckDialog = null; },
          };
          return;
        }
        ui.deckCounts = countIdsLocal(decoded.main);
        ui.fusionCounts = countIdsLocal(decoded.fusion);
        ui.sideCounts = new Map();
        ui.deckLoaded = null;
        ui.deckDialog = { kind: 'success', message: '', withForce: false, onOk: () => { ui.deckDialog = null; } };
      } catch (e) {
        ui.deckToast = `No se pudo importar: ${e instanceof Error ? e.message : String(e)}`;
        ui.deckToastUntil = Date.now() + 2000;
      }
    });
  };
  input.click();
}

function deckChangePage(ui: UI, maps: EditorMaps, delta: number): void {
  const pages = DeckEditorPresenter.pageCount(deckMainOrdered(ui, maps).length, DECK_PAGE_SIZE);
  const next = Math.max(0, Math.min(pages - 1, ui.deckPage + delta));
  if (next !== ui.deckPage) ui.deckPage = next;
}

function deckScrollTrunk(ui: UI, maps: EditorMaps, deltaRows: number): void {
  ui.deckFirst = trunkScroll(ui.deckFirst, deckTrunkRows(ui, maps).length, deltaRows);
}

function handleDeckClick(ui: UI, x: number, y: number): void {
  const game = deckGame(ui);
  const key = gameKey(game);
  const maps = editorMaps(game);

  // 1. Diálogo (bloquea todo lo demás).
  if (ui.deckDialog) {
    const dlg = ui.deckDialog;
    const ok = deckRect(dlg.kind === 'success' ? DECK_DIALOG.successOk : DECK_DIALOG.warningOk);
    if (inRect(x, y, ok.x, ok.y, ok.w, ok.h)) {
      const cb = dlg.onOk;
      ui.deckDialog = null;
      cb?.();
      return;
    }
    const second = deckRect(DECK_DIALOG.warningForce);
    if (dlg.onDiscard && inRect(x, y, second.x, second.y, second.w, second.h)) {
      const cb = dlg.onDiscard;
      ui.deckDialog = null;
      cb?.();
      return;
    }
    if (dlg.withForce && inRect(x, y, second.x, second.y, second.w, second.h)) {
      const cb = dlg.onForce;
      ui.deckDialog = null;
      cb?.();
    }
    return;
  }

  // Vista ampliada: cualquier clic la cierra.
  if (ui.deckBig !== null) { ui.deckBig = null; return; }

  // 2. Detalle izquierdo: ✕ y lupa sobre el arte.
  if (deckShowDetail(ui) !== null) {
    const clip = deckRect(DECK_LEFT.clip);
    const art = { x: clip.x, y: clip.y + SY(18), w: clip.w, h: SY(280) };
    const lens = { x: art.x + art.w - SS(30), y: art.y + art.h - SS(30), w: SS(26), h: SS(26) };
    if (inRect(x, y, lens.x, lens.y, lens.w, lens.h)) {
      ui.deckBig = deckShowDetail(ui);
      return;
    }
    const close = { x: clip.x + clip.w - SX(6) - SX(20), y: clip.y + SY(2), w: SX(20), h: SY(14) };
    if (inRect(x, y, close.x, close.y, close.w, close.h)) {
      ui.deckDetail = null;
      ui.deckSelected = null;
      return;
    }
  }

  // 3. EXPORTAR / IMPORTAR / ATRÁS.
  const b = DECK_BUTTONS[key] ?? DECK_BUTTONS.yugi;
  if (inRect(x, y, SX(b.ex), SY(b.ey), SX(95), SY(28))) { deckExport(ui, game); return; }
  if (inRect(x, y, SX(b.ix), SY(b.iy), SX(95), SY(28))) { deckImport(ui, game); return; }
  if (inRect(x, y, SX(b.bx), SY(b.by), SX(95), SY(39))) { deckFinishSaving(ui, game); return; }

  // 4. Contadores de categoría (5 cápsulas) + total.
  for (let i = 0; i < DECK_CATS.length; i++) {
    const r = deckRect({
      x0: DECK_COUNTER.x0,
      y0: DECK_COUNTER.y0 + i * DECK_COUNTER.pitch,
      x1: DECK_COUNTER.x1,
      y1: DECK_COUNTER.y0 + i * DECK_COUNTER.pitch + DECK_COUNTER.h,
    });
    if (inRect(x, y, r.x, r.y, r.w, r.h)) {
      if (ui.deckCategory !== DECK_CATS[i] || ui.deckSideMode) {
        ui.deckCategory = DECK_CATS[i];
        ui.deckSideMode = false;
        ui.deckPage = 0;
      }
      return;
    }
  }
  const total = deckRect(DECK_TOTAL);
  if (inRect(x, y, total.x, total.y, total.w, total.h)) {
    if (ui.deckCategory !== 'TODAS' || ui.deckSideMode) {
      ui.deckCategory = 'TODAS';
      ui.deckSideMode = false;
      ui.deckPage = 0;
    }
    return;
  }

  // 5. Contador lateral.
  const side = deckRect(DECK_SIDE);
  if (inRect(x, y, side.x, side.y, side.w, side.h)) {
    if (!ui.deckSideMode) {
      ui.deckSideMode = true;
      ui.deckPage = 0;
    }
    return;
  }

  // 6. Lateral (toggle del baúl).
  const lateral = deckRect(DECK_LATERAL);
  if (inRect(x, y, lateral.x, lateral.y, lateral.w, lateral.h)) {
    ui.deckCollapsed = !ui.deckCollapsed;
    return;
  }

  // 7. Gemas de atributo + ABC.
  const orb = 11;
  const gap = 1.5;
  const abcW = 20;
  const totalW = orb * 7 + gap * 6 + gap + abcW;
  const gx0 = DECK_GEMS.x0 + (DECK_GEMS.x1 - DECK_GEMS.x0 - totalW) / 2;
  const gtop = DECK_GEMS.y0 + (DECK_GEMS.y1 - DECK_GEMS.y0 - orb) / 2;
  for (let i = 0; i < DECK_GEM_LIST.length; i++) {
    const left = gx0 + i * (orb + gap);
    const r = deckRect({ x0: left, y0: gtop, x1: left + orb, y1: gtop + orb });
    if (inRect(x, y, r.x, r.y, r.w, r.h)) {
      ui.deckAttr = DECK_GEM_LIST[i][0];
      ui.deckFirst = 0;
      return;
    }
  }
  const abcLeft = gx0 + 7 * (orb + gap);
  const abcTop = DECK_GEMS.y0 + (DECK_GEMS.y1 - DECK_GEMS.y0 - 20) / 2;
  const abcR = deckRect({ x0: abcLeft, y0: abcTop, x1: abcLeft + abcW, y1: abcTop + 20 });
  if (inRect(x, y, abcR.x, abcR.y, abcR.w, abcR.h)) {
    ui.deckAbc = !ui.deckAbc;
    ui.deckFirst = 0;
    return;
  }

  // 8. Pager.
  const prev = DECK_PAGER.prev;
  const next = DECK_PAGER.next;
  if (inRect(x, y, SX(prev.x0), SY(prev.y0), SX(prev.x1 - prev.x0), SY(prev.y1 - prev.y0))) { deckChangePage(ui, maps, -1); return; }
  if (inRect(x, y, SX(next.x0), SY(next.y0), SX(next.x1 - next.x0), SY(next.y1 - next.y0))) { deckChangePage(ui, maps, 1); return; }

  // 9. Flechas del track del baúl.
  const up = DECK_TRUNK.up;
  const down = DECK_TRUNK.down;
  if (inRect(x, y, SX(up.x0), SY(up.y0), SX(up.x1 - up.x0), SY(up.y1 - up.y0))) { deckScrollTrunk(ui, maps, -TRUNK.arrowStep); return; }
  if (inRect(x, y, SX(down.x0), SY(down.y0), SX(down.x1 - down.x0), SY(down.y1 - down.y0))) { deckScrollTrunk(ui, maps, TRUNK.arrowStep); return; }

  // 10. Filas del baúl.
  const box = deckRect(DECK_TRUNK.box);
  if (inRect(x, y, box.x, box.y, box.w, box.h)) {
    const rows = deckTrunkRows(ui, maps);
    const idx = trunkRowAt(y / SC_Y, ui.deckFirst, rows.length);
    if (idx >= 0) {
      const row = rows[idx];
      const now = Date.now();
      if (ui.deckLastTap && now - ui.deckLastTap.at < 300) {
        ui.deckLastTap = null;
        deckAddToDeck(ui, game, row.id);
      } else {
        ui.deckLastTap = { id: row.id, at: now };
        ui.deckSelected = row.id;
      }
      return;
    }
  }

  // 11. Rejilla del mazo: tap → detalle.
  const mainOrdered = deckMainOrdered(ui, maps);
  const pages = DeckEditorPresenter.pageCount(mainOrdered.length, DECK_PAGE_SIZE);
  if (ui.deckPage >= pages) ui.deckPage = pages - 1;
  const pageCards = DeckEditorPresenter.pageSlice(mainOrdered, ui.deckPage, DECK_PAGE_SIZE);
  for (let index = 0; index < pageCards.length; index++) {
    const col = index % DECK_GRID.cols;
    const row = Math.floor(index / DECK_GRID.cols);
    const x0 = DECK_GRID.x0 + col * DECK_GRID.pitchX;
    const y0 = DECK_GRID.y0 + row * DECK_GRID.pitchY;
    const r = deckRect({ x0, y0, x1: x0 + DECK_GRID.tileW, y1: y0 + DECK_GRID.tileH });
    if (inRect(x, y, r.x, r.y, r.w, r.h)) {
      ui.deckDetail = pageCards[index];
      ui.newCards.delete(pageCards[index]);
      return;
    }
  }
}

/** Long-press (contextmenu): fila del baúl → detalle. */
export function handleDeckLongPress(ui: UI, x: number, y: number): void {
  const maps = editorMaps(deckGame(ui));
  const box = deckRect(DECK_TRUNK.box);
  if (!inRect(x, y, box.x, box.y, box.w, box.h)) return;
  const rows = deckTrunkRows(ui, maps);
  const idx = trunkRowAt(y / SC_Y, ui.deckFirst, rows.length);
  if (idx < 0) return;
  ui.deckDetail = rows[idx].id;
  ui.deckSelected = null;
}

/** Tile del mazo bajo el puntero (para el drag-to-remove). */
function deckTileIdAt(ui: UI, x: number, y: number): number | null {
  const maps = editorMaps(deckGame(ui));
  const mainOrdered = deckMainOrdered(ui, maps);
  const pages = DeckEditorPresenter.pageCount(mainOrdered.length, DECK_PAGE_SIZE);
  if (ui.deckPage >= pages) ui.deckPage = pages - 1;
  const pageCards = DeckEditorPresenter.pageSlice(mainOrdered, ui.deckPage, DECK_PAGE_SIZE);
  for (let index = 0; index < pageCards.length; index++) {
    const col = index % DECK_GRID.cols;
    const row = Math.floor(index / DECK_GRID.cols);
    const x0 = DECK_GRID.x0 + col * DECK_GRID.pitchX;
    const y0 = DECK_GRID.y0 + row * DECK_GRID.pitchY;
    const r = deckRect({ x0, y0, x1: x0 + DECK_GRID.tileW, y1: y0 + DECK_GRID.tileH });
    if (inRect(x, y, r.x, r.y, r.w, r.h)) return pageCards[index];
  }
  return null;
}

/** Gestos del constructor: drag-to-remove en tiles, swipe de página fuera de ellos. */
export function deckGestureDown(ui: UI, x: number, y: number): void {
  if (ui.screen !== 'deck') return;
  if (ui.deckDialog) { ui.deckDrag = null; ui.deckSwipe = null; return; }
  const id = deckTileIdAt(ui, x, y);
  if (id !== null) {
    ui.deckDrag = { x0: x, id, dragging: false };
    ui.deckSwipe = null;
  } else {
    ui.deckDrag = null;
    ui.deckSwipe = { x0: x, y0: y, swiped: false };
  }
}

export function deckGestureMove(ui: UI, x: number, y: number): void {
  if (ui.screen !== 'deck') return;
  if (ui.deckDrag) {
    if (x - ui.deckDrag.x0 > SX(23)) ui.deckDrag.dragging = true;
  } else if (ui.deckSwipe) {
    const dx = x - ui.deckSwipe.x0;
    const dy = y - ui.deckSwipe.y0;
    if (Math.abs(dx) > 8 && Math.abs(dx) > Math.abs(dy)) ui.deckSwipe.swiped = true;
  }
}

export function deckGestureUp(ui: UI, x: number, y: number): boolean {
  if (ui.screen !== 'deck') return false;
  if (ui.deckDrag) {
    const consumed = ui.deckDrag.dragging;
    if (consumed) deckRemoveFromDeck(ui, deckGame(ui), ui.deckDrag.id);
    ui.deckDrag = null;
    ui.deckSwipe = null;
    return consumed;
  }
  if (ui.deckSwipe) {
    const consumed = ui.deckSwipe.swiped;
    if (consumed) {
      const dx = x - ui.deckSwipe.x0;
      deckChangePage(ui, editorMaps(deckGame(ui)), dx < 0 ? 1 : -1);
    }
    ui.deckSwipe = null;
    ui.deckDrag = null;
    return consumed;
  }
  return false;
}

/** Rueda: scroll del baúl cuando el puntero está sobre él. */
export function deckWheel(ui: UI, x: number, y: number, deltaY: number): void {
  if (ui.screen !== 'deck') return;
  const box = deckRect(DECK_TRUNK.box);
  if (!inRect(x, y, box.x, box.y, box.w, box.h)) return;
  if (ui.deckDialog) return;
  deckScrollTrunk(ui, editorMaps(deckGame(ui)), deltaY > 0 ? TRUNK.wheelStep : -TRUNK.wheelStep);
}

function renderTournament(ui: UI): void {
  const { ctx } = ui;
  const game = ui.menuGame ?? Game.Yugi;
  const key = gameKey(game);
  const bg = getImage(ui, game, 'chrome/title_bg.png') ?? getImage(ui, game, 'chrome/title.png');
  if (bg) ctx.drawImage(bg, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  else drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#1a1410');
  centerText(ctx, 'TORNEO', 640, SS(50), '#ffd700', SS(26), true);
  // Lista de oponentes.
  if (ui.tournamentOpponents.length === 0) {
    centerText(ctx, 'Toca INICIAR para comenzar el torneo (4 rondas).', 640, SS(120), '#fff', SS(14));
  } else {
    for (let i = 0; i < ui.tournamentOpponents.length; i++) {
      const g = ui.tournamentOpponents[i] as Game;
      const name = g === Game.Yugi ? 'Yugi the Destiny' : g === Game.Kaiba ? 'Kaiba the Revenge' : 'Joey the Passion';
      const y = SS(100 + i * 40);
      const done = i < ui.tournamentRound;
      const current = i === ui.tournamentRound && ui.tournamentActive;
      const color = done ? '#8f8' : current ? '#ffd700' : '#fff';
      drawText(ctx, `${i + 1}. ${name}`, SX(200), y, color, SS(14));
      if (done) drawText(ctx, '✔', SX(580), y, '#8f8', SS(14));
    }
  }
  // Estado.
  if (ui.tournamentActive) {
    centerText(ctx, `Ronda ${ui.tournamentRound + 1}/${ui.tournamentOpponents.length}  Ganadas: ${ui.tournamentWins}`, 640, SS(280), '#fff', SS(14));
  }
  if (ui.tournamentOpponents.length > 0 && ui.tournamentRound >= ui.tournamentOpponents.length) {
    centerText(ctx, ui.tournamentWins === ui.tournamentOpponents.length ? '¡TORNEO GANADO!' : 'TORNEO PERDIDO', 640, SS(320), ui.tournamentWins === ui.tournamentOpponents.length ? '#8f8' : '#f55', SS(20), true);
  }
  // Botones.
  titleButton(ctx, SX(240), SY(400), SS(140), SS(40), 'INICIAR', 'idle');
  titleButton(ctx, SX(400), SY(400), SS(140), SS(40), 'VOLVER', 'idle');
}

function renderCollection(ui: UI): void {
  const { ctx } = ui;
  const game = ui.menuGame ?? Game.Yugi;
  const bg = getImage(ui, game, 'chrome/title_bg.png') ?? getImage(ui, game, 'chrome/title.png');
  if (bg) ctx.drawImage(bg, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  else drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#1a1410');
  const collection = loadCollection();
  const owned = Object.values(collection).reduce((a, b) => a + b, 0);
  centerText(ctx, 'LISTA DE CARTAS', 640, SS(40), '#ffd700', SS(22), true);
  centerText(ctx, `Cartas obtenidas: ${owned}`, 640, SS(64), '#fff', SS(13));
  drawRect(ctx, SX(60), SY(80), SX(680), SY(440), 'rgba(10,6,2,0.85)', true);
  drawRect(ctx, SX(60), SY(80), SX(680), SY(440), '#d4af37', false, 2);
  const perPage = 12;
  const all = allCards();
  const pages = Math.max(1, Math.ceil(all.length / perPage));
  if (ui.collPage >= pages) ui.collPage = pages - 1;
  const pageCards = all.slice(ui.collPage * perPage, ui.collPage * perPage + perPage);
  pageCards.forEach((c, i) => {
    const col = i % 2;
    const row = Math.floor(i / 2);
    const x = SX(84 + col * 330);
    const y = SY(100 + row * 72);
    const count = collection[c.id] ?? 0;
    const mini = ensureMiniImage(ui, game, c.id);
    if (mini && mini.complete && mini.naturalWidth > 0) {
      ctx.save();
      if (count === 0) ctx.globalAlpha = 0.35;
      ctx.drawImage(mini, x, y, SS(36), SS(52));
      ctx.restore();
    }
    if (count > 0 && ui.newCards.has(c.id)) {
      const nuevo = getImage(ui, game, 'fx/get/card_new_s.png');
      if (nuevo && nuevo.complete && nuevo.naturalWidth > 0) {
        ctx.drawImage(nuevo, x, y + SS(52) - SS(36 * 45 / 139), SS(36), SS(36 * 45 / 139));
      }
    }
    drawText(ctx, c.name.slice(0, 22), x + SX(44), y + SS(22), count > 0 ? '#fff' : '#777', SS(12));
    drawText(ctx, count > 0 ? `x${count}` : 'no obtenida', x + SX(44), y + SS(40), '#ccc', SS(11));
  });
  titleButton(ctx, SX(200), SY(532), SS(110), SS(38), '◄', 'idle');
  centerText(ctx, `${ui.collPage + 1}/${pages}`, SX(400), SY(558), '#fff', SS(12));
  titleButton(ctx, SX(490), SY(532), SS(110), SS(38), '►', 'idle');
  if (ui.collBig !== null) {
    drawBigCard(ui, game, ui.collBig,
      collectionFooter(collection[ui.collBig] ?? 0, poolMaskById().get(ui.collBig) ?? 0, game));
  }
}

/** Vista ampliada de una carta (Android CardMagnifier / CollectionActivity). */
function drawBigCard(ui: UI, game: Game, id: number, footer: string): void {
  const { ctx } = ui;
  const def = lookupCard(id);
  if (!def) return;
  drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, 'rgba(8,6,4,0.92)', true);
  const card = ensureCardImage(ui, game, id);
  if (card && card.complete && card.naturalWidth > 0) {
    ctx.drawImage(card, SX(70), SY(90), SX(260), SY(378));
  }
  const x = SX(360), w = SX(420);
  drawRect(ctx, x, SY(90), w, SY(380), 'rgba(20,16,10,0.95)', true);
  drawRect(ctx, x, SY(90), w, SY(380), '#d4af37', false, 3);
  drawText(ctx, def.name, x + SS(12), SY(120), '#ffd700', SS(17));
  drawText(ctx, `[${def.type}${def.subtype && def.subtype !== 'Normal' ? `/${def.subtype}` : ''}]`,
    x + SS(12), SY(150), '#eee', SS(13));
  if (!def.isSpell && !def.isTrap) {
    drawText(ctx, `Nv ${def.level}  ATK ${def.atk}  DEF ${def.def}`, x + SS(12), SY(176), '#eee', SS(13));
  }
  ctx.fillStyle = '#ddd';
  wrapText(ctx, getCardDescription(id), x + SS(12), SY(210), w - SS(24), SS(14));
  drawText(ctx, footer, x + SS(12), SY(410), '#9aa7bd', SS(11));
  titleButton(ctx, SX(500), SY(500), SS(120), SS(38), 'VOLVER', 'idle');
}

// Pila compuesta (chasis 60x82): sombra + páginas + repisa + dorso.
// Sprite de escala uniforme: tamaño ×sy, ancla ×(sx,sy).
function drawPile(ui: UI, game: Game, slot: { x: number; y: number }, kind: 'deck' | 'grave', mirrored: boolean, count: number): void {
  const { ctx } = ui;
  const src = getImage(ui, game, kind === 'deck' ? 'chrome/card_deck.png' : 'chrome/card_grave.png');
  const shadow = getImage(ui, game, 'chrome/card_deck_shadow.png');
  const back = getImage(ui, game, 'mini/back.png');
  const sx = SX(slot.x);
  const sy = SY(slot.y);
  const W = SS(PILE_CHASSIS_W);
  const H = SS(PILE_CHASSIS_H);
  const pagesW = SS(PILE_PAGES_W);
  const chassisLeft = mirrored ? sx : sx - pagesW;
  ctx.save();
  if (mirrored) {
    ctx.translate(chassisLeft + W / 2, 0);
    ctx.scale(-1, 1);
    ctx.translate(-(chassisLeft + W / 2), 0);
  }
  if (count > 0) {
    // DuelView.kt:1219-1238: una pila vacía NO dibuja chasis ni sombra,
    // solamente el contador. La sombra suelta era la "L" sobre el mármol.
    if (shadow) ctx.drawImage(shadow, chassisLeft, sy, W, H);
    if (src) {
      ctx.drawImage(src, 0, 0, PILE_PAGES_W, PILE_CHASSIS_H, chassisLeft, sy, pagesW, H);
      ctx.drawImage(src, 10, 72, 50, 10, chassisLeft + pagesW, sy + SS(72), SS(50), SS(10));
    }
    if (back) ctx.drawImage(back, chassisLeft + pagesW, sy, SS(MINI_W), SS(MINI_H));
  }
  ctx.restore();
  // Conteo con glifos duel_fonts (6x8), tops en slot.bottom + 7.
  const sheet = getImage(ui, game, 'chrome/font_duel_fonts.png');
  const countTop = sy + SS(MINI_H) + SS(7);
  const centre = chassisLeft + W / 2;
  drawGlyphRow(ui, sheet, String(count), centre, countTop, 6, 8, SS(6), SS(8), centre - (String(count).length * SS(6)) / 2);
}

function drawDetailPanel(ui: UI, playerGame: Game, cardId: number | null, owner: Game | null): void {
  const { ctx } = ui;
  if (cardId === null) return;
  const cardGame = castGame(owner, playerGame);
  // El panel se estira con su fondo detail.bmp (sx/sy), como Android.
  const dc = { x: SX(DETAIL_CARD.x), y: SY(DETAIL_CARD.y), w: SX(DETAIL_CARD.w), h: SY(DETAIL_CARD.h) };
  const full = ensureCardImage(ui, cardGame, cardId);
  if (full && full.complete && full.naturalWidth > 0) {
    ctx.drawImage(full, dc.x, dc.y, dc.w, dc.h);
  } else {
    drawRect(ctx, dc.x, dc.y, dc.w, dc.h, '#2b2b4a', true);
    drawText(ctx, getCardName(cardId).slice(0, 20), dc.x + SS(10), dc.y + dc.h / 2, '#ffd700', SS(16));
  }
  const def = lookupCardLocal(cardId);
  const name = getCardName(cardId);
  // Ningún texto del panel puede salirse del recuadro (FrameMapper.kt:148-166).
  ctx.save();
  ctx.beginPath();
  ctx.rect(SX(0), SY(360), SX(184), SY(164));
  ctx.clip();
  ctx.fillStyle = '#ffff00';
  ctx.font = `${SS(13)}px monospace`;
  ctx.shadowColor = '#000';
  ctx.shadowBlur = 3;
  // 368 es el TOP de la caja en Android (DETAIL_NAME_TOP); acá es baseline,
  // así que bajamos la altura de una línea para no cortar con detail.bmp
  // (su línea divisoria está en y≈362).
  wrapText(ctx, name, SX(6), SY(382), SX(176), SS(18));
  ctx.restore();
  if (def) {
    // Descripción del catálogo (español S11.7), hasta 5 líneas.
    const desc = getCardDescription(cardId);
    ctx.save();
    ctx.font = `${SS(11)}px monospace`;
    ctx.fillStyle = '#fff';
    ctx.shadowColor = '#000';
    ctx.shadowBlur = 2;
    // Los nombres largos ocupan dos líneas (baseline 382 + 18); arrancar la
    // descripción en 406 las hacía solaparse. 424 deja el hueco necesario.
    if (desc) wrapText(ctx, desc, SX(6), SY(424), SX(176), SS(16), 5);
    else {
      const attr = def.attributeName || '';
      const sub = def.isSpell ? 'Magia' : def.isTrap ? 'Trampa' : `${def.type} · ${def.subtype}`;
      wrapText(ctx, def.isSpell || def.isTrap ? sub : `Lv${def.level} ${attr} ${sub}`, SX(6), SY(424), SX(176), SS(16));
    }
    ctx.restore();
    if (!def.isSpell && !def.isTrap) {
      const divider = getImage(ui, playerGame, 'chrome/detail_line.png');
      if (divider) ctx.drawImage(divider, SX(DETAIL_DIVIDER.x), SY(DETAIL_DIVIDER.y), SX(DETAIL_DIVIDER.w), SY(DETAIL_DIVIDER.h));
      else { ctx.fillStyle = '#fff'; ctx.fillRect(SX(DETAIL_DIVIDER.x), SY(DETAIL_DIVIDER.y), SX(DETAIL_DIVIDER.w), SY(1)); }
      ctx.save();
      ctx.fillStyle = '#fff';
      ctx.font = `${SS(11)}px monospace`;
      ctx.shadowColor = '#000';
      ctx.shadowBlur = 2;
      // T34: en campo, stats efectivos (base + terreno + equip + temp);
      // fuera del campo siguen los valores base del catálogo.
      let atk = def.atk;
      let dfn = def.def;
      if (ui.inspectedZone === 'field' && ui.duel !== null && owner !== null) {
        const fieldCard = ui.duel.players.get(owner)?.field.find((c) => c.id === cardId);
        if (fieldCard) {
          atk = cardAtk(ui.duel, fieldCard);
          dfn = cardDef(ui.duel, fieldCard);
        }
      }
      // DetailPresenter.kt:37 — el original dice ATAQUE/DEFENSA, no ATK/DEF.
      const stats = `ATAQUE ${atk} DEFENSA ${dfn}`;
      ctx.textAlign = 'right';
      ctx.fillText(stats, SX(179), SY(526));
      ctx.textAlign = 'left';
      ctx.restore();
    }
  }
  ctx.restore(); // fin del clip del panel
  const track = getImage(ui, playerGame, 'chrome/detail_scroll.png');
  if (track) {
    // DuelActivity.kt:886-891 + FrameMapper.kt:168-184: el sheet es 48x162
    // pero las columnas 16..47 son flechas de card-list; el panel sólo blitea
    // la pista de piedra x0..15 estirada al slot de 21x166.
    const trackW = Math.min(16, track.naturalWidth);
    ctx.drawImage(track, 0, 0, trackW, track.naturalHeight,
      SX(DETAIL_SCROLL.x), SY(DETAIL_SCROLL.y), SX(DETAIL_SCROLL.w), SY(DETAIL_SCROLL.h));
  }
}

function wrapText(ctx: CanvasRenderingContext2D, text: string, x: number, y: number, maxW: number, lineH: number, maxLines = 2): void {
  const words = text.split(' ');
  let line = '';
  let rowY = y;
  let lines = 0;
  for (const word of words) {
    const test = line ? `${line} ${word}` : word;
    if (ctx.measureText(test).width > maxW && line) {
      ctx.fillText(line, x, rowY);
      lines++;
      rowY += lineH;
      line = word;
      if (lines >= maxLines) return;
    } else {
      line = test;
    }
  }
  if (line && lines < maxLines) ctx.fillText(line, x, rowY);
}

function lookupCardLocal(id: number): { atk: number; def: number; level: number; attributeName: string; type: string; subtype: string; isSpell: boolean; isTrap: boolean } | null {
  return lookupCard(id);
}

function castGame(owner: Game | null, fallback: Game): Game {
  return owner ?? fallback;
}

// --- Ventanas de respuesta (T30) --------------------------------------------
// Driver de UI de las ventanas del motor (T23): el navegador nunca queda
// bloqueado por una ventana abierta. La lógica de decisión es pura y está
// exportada para tests (tests/window-ui.test.ts).

/** Caja del prompt en el marco 800×600 (sobre el campo, sin tapar fila S/T). */
const WINDOW_PROMPT = { x: 330, y: 224, w: 420, h: 156 };
/** Desplazamiento de las filas dentro de la caja (título + línea de contexto). */
const WINDOW_PROMPT_ROWS_TOP = 50;
const WINDOW_PROMPT_PAD = 8;

/** Decisión de ventana: activar una carta id, activar el trigger propio, o declinar. */
export type WindowDecision = `activate:${number}` | `chooseBoost:${number}` | `chooseTwoPronged:${number}` | `chooseSelfTarget:${number}` | `chooseFlipTarget:${number}` | `chooseHandTarget:${number}` | `discard:${number}@${number}` | 'activateSelf' | 'decline' | 'ignore';

export interface WindowPromptRow {
  label: string;
  rect: { x: number; y: number; w: number; h: number };
  decision: WindowDecision;
}

/** Caja del prompt ya escalada a la superficie 1280×720. */
function windowPromptBox(): { x: number; y: number; w: number; h: number } {
  return { x: SX(WINDOW_PROMPT.x), y: SY(WINDOW_PROMPT.y), w: SX(WINDOW_PROMPT.w), h: SY(WINDOW_PROMPT.h) };
}

/**
 * Filas del popup de acciones (paridad con PopupPresenter.forWindow /
 * forSelfWindow de Android): una fila "Activar: <nombre>" por candidata
 * elegible (o por el trigger propio) + "Omitir". Vacío si la ventana no es
 * del humano: no hay nada que el humano pueda activar.
 */
export function windowPromptRows(duel: DuelState | null, human: Game | null): WindowPromptRow[] {
  const w = duel?.window;
  if (!duel || !w || human === null || w.owner !== human) return [];
  const box = windowPromptBox();
  const labels: { label: string; decision: WindowDecision }[] = [];
  if (w.kind === 'self') {
    const trigger = duel.selfTriggers[0];
    labels.push({ label: `Activar: ${getCardName(trigger?.cardId ?? w.cardId)}`, decision: 'activateSelf' });
  } else if (w.kind === 'spell') {
    const me = duel.players.get(human);
    const eligible = [...new Set(pendingTriggers(duel))];
    // Contramagia: contra dedicada = activar directo; Jammer 1029 = elegir
    // qué carta NO-hechizo descartar (REA: UI message 0xf0a1, picker humano).
    const usesJammer = eligible.filter((id) => id === 1029).length > 0 &&
      !eligible.some((id) => id === 1019 || id === 1022 || id === 1062 || id === 1150);
    if (usesJammer && me) {
      for (let z = 0; z < me.hand.length; z++) {
        const def = lookupCard(me.hand[z].id);
        if (def && def.isSpell) continue;
        labels.push({ label: `Descartar: ${getCardName(me.hand[z].id)}`, decision: `discard:${me.hand[z].id}@${z}` });
      }
    } else {
      for (const id of eligible) labels.push({ label: `Activar: ${getCardName(id)}`, decision: `activate:${id}` });
    }
    if (labels.length === 0) labels.push({ label: 'Sin cartas elegibles', decision: 'decline' });
  } else if (w.kind === 'flip' && w.cardId === kRigrasLeeverId) {
    // D12: el flip de Rigras no apunta a una zona del campo sino a una carta
    // boca abajo de la mano contraria; abre el selector de mano.
    labels.push({ label: 'Elegir carta de la mano rival', decision: `chooseHandTarget:${kRigrasLeeverId}` });
  } else {
    const eligible = [...new Set(pendingTriggers(duel))];
    if (eligible.length === 0) labels.push({ label: 'Sin cartas elegibles', decision: 'decline' });
    for (const id of eligible) labels.push({ label: `Activar: ${getCardName(id)}`, decision: `activate:${id}` });
  }
  labels.push({ label: 'Omitir', decision: 'decline' });
  const top = box.y + SS(WINDOW_PROMPT_ROWS_TOP);
  const rowH = (box.y + box.h - SS(WINDOW_PROMPT_PAD) - top) / labels.length;
  return labels.map((l, i) => ({
    label: l.label,
    decision: l.decision,
    rect: {
      x: box.x + SS(WINDOW_PROMPT_PAD),
      y: top + i * rowH,
      w: box.w - SS(WINDOW_PROMPT_PAD) * 2,
      h: rowH,
    },
  }));
}

/**
 * (T30→T28) El auto-decline de render se retiró: una ventana ajena al humano
 * la responde LA IA en su tick (respond_window vía applyAIAction, main.ts
 * aiLoop) — el render nunca cierra ventanas. Sin humano identificado el clic
 * sigue declinando como red de seguridad.
 */

/**
 * Mapea un clic + estado de ventana a la decisión del prompt:
 * - 'activate:<id>': fila S/T propia con una carta candidata, o fila "Activar" (el motor valida);
 * - 'activateSelf': área afirmativa de un trigger propio;
 * - 'decline': cualquier otro clic del prompt del humano;
 * - 'ignore': ventana ajena al humano → la traga sin cerrarla (la responde la IA);
 * - null: sin ventana abierta → la entrada normal procede.
 */
export function windowClickDecision(duel: DuelState | null, human: Game | null, x: number, y: number): WindowDecision | null {
  const w = duel?.window;
  if (!duel || !w) return null;
  if (duelResult(duel) !== 'ongoing') return null; // duelo terminado: manda el overlay
  if (human === null) return 'decline'; // sin humano: red de seguridad, nunca softlock
  if (w.owner !== human) return 'ignore'; // ventana de la IA: respond_window en su tick
  // Filas del prompt ("Activar: …" / "Omitir").
  for (const row of windowPromptRows(duel, human)) {
    if (inRect(x, y, row.rect.x, row.rect.y, row.rect.w, row.rect.h)) return row.decision;
  }
  // Fila S/T propia: clic en una carta candidata de la ventana → esa carta.
  if (w.kind === 'spell') {
    const eligible = pendingTriggers(duel);
    const me = duel.players.get(human);
    const usesJammer = eligible.includes(1029);
    if (me && usesJammer) {
      // Clic en una carta de la mano = se descarta para el Jammer (REA 0xf0a1).
      for (let z = 0; z < me.hand.length; z++) {
        const def = lookupCard(me.hand[z].id);
        if (def && def.isSpell) continue;
        const slot = handRect(z, me.hand.length);
        if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) return `discard:${me.hand[z].id}@${z}`;
      }
    }
  }
  if (w.kind === 'summon' || w.kind === 'attack' || w.kind === 'spell') {
    const eligible = pendingTriggers(duel);
    const me = duel.players.get(human);
    if (me) {
      for (let zone = 0; zone < 5; zone++) {
        const card = me.st[zone];
        if (!card || card.faceUp || !eligible.includes(card.id)) continue;
        const slot = zoneRect(0, zone, false);
        if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
          // Boost traps need the monster zone (Android PickPresenter.BOOST_IDS).
          if (BOOST_TRAP_IDS.has(card.id)) return `chooseBoost:${card.id}`;
          if (card.id === TWO_PRONGED_ID) return `chooseTwoPronged:${card.id}`;
          return `activate:${card.id}`;
        }
      }
    }
  }
  // Trigger propio que designa un monstruo rival (Aqua Spirit / Garuda /
  // Invitation): clic en una zona rival boca arriba abre el selector.
  if (w.kind === 'self' && SELF_TARGET_IDS.has(w.cardId)) {
    const opp = [...duel.players.values()].find((p) => p.game !== human);
    if (opp) {
      for (let zone = 0; zone < 5; zone++) {
        const card = opp.field[zone];
        if (!card || !card.faceUp) continue;
        const slot = zoneRect(1, zone, true);
        if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) return `chooseSelfTarget:${w.cardId}`;
      }
    }
  }
  // Flip por batalla: el dueño del monstruo volteado elige CUALQUIER monstruo
  // en campo (ambos lados), igual que el FieldPick del original.
  if (w.kind === 'flip') {
    for (const player of duel.players.values()) {
      const side = player.game === human ? 0 : 1;
      for (let zone = 0; zone < 5; zone++) {
        const card = player.field[zone];
        if (!card) continue;
        const slot = zoneRect(side, zone, true);
        if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) return `chooseFlipTarget:${w.cardId}`;
      }
    }
  }
  return 'decline';
}

/**
 * Teclas con ventana abierta: Escape declina; cualquier otra tecla se bloquea
 * (sin selección ni avance de fase contradictorios). Sin ventana → null: la
 * tecla maneja el duelo normal.
 */
export function windowKeyAction(duel: DuelState | null, human: Game | null, key: string): 'decline' | 'block' | null {
  const w = duel?.window;
  if (!duel || !w) return null;
  if (duelResult(duel) !== 'ongoing') return null; // terminado: Escape sigue saliendo
  if (human === null) return 'block';
  // Ventana de la IA: ninguna tecla (ni Escape) la cierra; la responde su tick.
  if (w.owner !== human) return 'block';
  return key === 'Escape' ? 'decline' : 'block';
}

/** The LAN session driving the current duel, if any. */
function onlineSession(ui: UI): OnlineSession | null {
  return ui.lan?.session ?? null;
}

/** Runs a human action locally, or relays it through the session in an online duel. */
function runHumanAction(ui: UI, action: DuelAction, local: () => boolean): boolean {
  const session = onlineSession(ui);
  return session ? session.submit(action) : local();
}

/** Ejecuta la decisión del prompt por el camino del motor. */
function applyWindowDecision(ui: UI, decision: WindowDecision): void {
  const duel = ui.duel;
  const human = ui.duelGame;
  if (!duel || human === null) return;
  if (decision === 'ignore') return; // ventana de la IA: no tocar, la responde su tick
  if (decision === 'decline') { runHumanAction(ui, { kind: 'resolveWindow' }, () => resolveTriggerWindow(duel)); return; }
  if (decision === 'activateSelf') {
    const trigger = duel.selfTriggers[0];
    // D12: Spear Cretin opens the two-step graveyard/position chooser for the
    // answering player; the self window stays open until the final answer.
    if (trigger?.cardId === kSpearCretinId) {
      openRevivePick(ui, duel, human, trigger.cardId, 'selfTrigger');
      return;
    }
    runHumanAction(ui, { kind: 'selfTrigger' }, () => activateSelfTrigger(duel, human));
    return;
  }
  // 'discard:<id>@<zona>': Jammer 1029; choice = 1+zona del no-hechizo a descartar.
  if (decision.startsWith('discard:')) {
    const zone = Number(decision.slice(decision.indexOf('@') + 1));
    runHumanAction(ui, { kind: 'activateSet', cardId: 1029, choice: zone + 1 }, () => activateSetTrap(duel, human, 1029, zone + 1));
    return;
  }
  // Boost trap: abre el selector de zona (la ventana sigue abierta).
  if (decision.startsWith('chooseBoost:')) {
    ui.boostPick = { cardId: Number(decision.slice('chooseBoost:'.length)) };
    return;
  }
  // Ataque dos puntas: selector de 3 zonas (propia, propia, rival).
  if (decision.startsWith('chooseTwoPronged:')) {
    ui.twoProngedPick = { trapId: Number(decision.slice('chooseTwoPronged:'.length)), step: 0, a: -1, b: -1 };
    return;
  }
  // Trigger propio con objetivo rival: selector de zona (la ventana sigue abierta).
  if (decision.startsWith('chooseSelfTarget:')) {
    ui.selfTargetPick = { cardId: Number(decision.slice('chooseSelfTarget:'.length)) };
    return;
  }
  if (decision.startsWith('chooseFlipTarget:')) {
    ui.flipPick = { cardId: Number(decision.slice('chooseFlipTarget:'.length)) };
    return;
  }
  // D12: Rigras abre el selector de la mano contraria (la ventana sigue abierta).
  if (decision.startsWith('chooseHandTarget:')) {
    ui.handPick = { cardId: Number(decision.slice('chooseHandTarget:'.length)) };
    return;
  }
  // 'activate:<id>': el motor valida dueño/timing/setThisTurn; si rechaza, el
  // clic se ignora y la ventana sigue esperando.
  const cardId = Number(decision.slice('activate:'.length));
  runHumanAction(ui, { kind: 'activateSet', cardId }, () => activateSetTrap(duel, human, cardId));
}

/** Prompt de ventana sobre el duelo (título + contexto + filas Activar/Omitir). */
function drawWindowPrompt(ui: UI, duel: DuelState, human: Game): void {
  const { ctx } = ui;
  const w = duel.window!;
  const box = windowPromptBox();
  drawRect(ctx, box.x, box.y, box.w, box.h, 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, box.x, box.y, box.w, box.h, '#d4af37', false, 3);
  centerText(ctx, 'VENTANA DE RESPUESTA', box.x + box.w / 2, box.y + SS(18), '#ffd700', SS(15), true);
  if (ui.summonPromptFor === w) {
    ctx.fillStyle = '#eee';
    wrapText(ctx, DIALOG.summonTrapPrompt, box.x + SS(12), box.y + SS(38), box.w - SS(24), SS(12));
    centerText(ctx, 'SÍ', box.x + box.w / 4, box.y + box.h - SS(22), '#7f8', SS(16), true);
    centerText(ctx, 'NO', box.x + box.w * 3 / 4, box.y + box.h - SS(22), '#f88', SS(16), true);
    return;
  }
  const context = w.kind === 'summon'
    ? DIALOG.summonTrapPrompt
    : w.kind === 'attack'
      ? `¿Responder al ataque de ${getCardName(w.cardId)}?`
      : w.kind === 'spell'
        ? `¿Responder a la magia ${getCardName(w.cardId)}?`
        : `Efecto listo para activar: ${getCardName(w.cardId)}`;
  centerText(ctx, context, box.x + box.w / 2, box.y + SS(38), '#eee', SS(12));
  const rows = windowPromptRows(duel, human);
  const size = rows.length > 4 ? SS(11) : SS(13);
  for (const row of rows) {
    const affirmative = row.decision !== 'decline';
    centerText(
      ctx, row.label,
      row.rect.x + row.rect.w / 2, row.rect.y + row.rect.h / 2 + SS(4),
      affirmative ? '#ffd700' : '#f66', size, affirmative,
    );
  }
}

/** Confirmación SÍ/NO de una ventana de invocación (DuelActivity showWindowPopup). */
function handleSummonPromptClick(ui: UI, x: number, y: number): boolean {
  if (!ui.summonPromptFor) return false;
  const duel = ui.duel;
  if (!duel || !duel.window) { ui.summonPromptFor = null; return true; }
  const box = windowPromptBox();
  const cy = box.y + box.h - SS(22);
  const siX = box.x + box.w / 4, noX = box.x + box.w * 3 / 4;
  if (inRect(x, y, siX - SS(40), cy - SS(14), SS(80), SS(28))) {
    ui.summonPromptDoneFor = duel.window; // SÍ: ahora sí se muestra la lista
    ui.summonPromptFor = null;
    return true;
  }
  if (inRect(x, y, noX - SS(40), cy - SS(14), SS(80), SS(28))) {
    ui.summonPromptFor = null;
    runHumanAction(ui, { kind: 'resolveWindow' }, () => resolveTriggerWindow(duel)); // NO
    return true;
  }
  return true; // el cuadro exige respuesta: otros clics no hacen nada
}

// --- Acciones del humano por carta (T38) ------------------------------------
// Paridad con PopupPresenter/FusionPresenter de Android: el clic en una carta
// propia abre un popup con las acciones que el motor ACEPTARÍA AHORA (filtro
// barato de precondiciones; el motor re-valida al despachar y un rechazo
// cierra el popup en silencio). Etiquetas verbatim del reference:
// PopupPresenter.kt:39-90 (set de acciones y orden), DuelActivity.kt:2140-2178
// (mano), :2112-2131 (monstruo propio), :2103-2111 (continua seteada).

/** Dónde está la carta que recibió el clic. */
export type CardPopupContext =
  | { kind: 'hand'; cardId: number }
  | { kind: 'field'; zone: number }
  | { kind: 'setST'; zone: number }
  | { kind: 'directAttack'; cardId: number }
  | { kind: 'surrender' };

/** Despacho de una fila del popup a una función del motor. */
export type CardAction =
  | { type: 'summon'; cardId: number }
  | { type: 'setMonster'; cardId: number }
  | { type: 'activate'; cardId: number }
  | { type: 'activateAt'; cardId: number; choice: number }
  | { type: 'setST'; cardId: number }
  | { type: 'effect'; cardId: number }
  | { type: 'effectAt'; cardId: number; choice: number }
  | { type: 'changePos'; cardId: number }
  | { type: 'changePosAt'; cardId: number; choice: number }
  | { type: 'activateSet'; cardId: number }
  | { type: 'fusion'; resultId: number; materials: FusionMaterialRef[] }
  | { type: 'attack'; cardId: number }
  | { type: 'attackDirect'; cardId: number }
  | { type: 'surrender' }
  | { type: 'cancel' };

export interface CardActionRow { label: string; action: CardAction }
export interface CardPopupRow extends CardActionRow {
  rect: { x: number; y: number; w: number; h: number };
}
export interface CardPopupBubble {
  label: string;
  enabled: boolean;
  rect: { x: number; y: number; w: number; h: number };
  chain: Array<{ x: number; y: number; w: number; h: number }>;
}
export interface CardPopupState {
  box: { x: number; y: number; w: number; h: number };
  rows: CardPopupRow[];
  bubbles: CardPopupBubble[];
}

/** Espíritus (duel.ts:3608 — SPIRIT_ATTRIBUTES no está exportado): 1517 Water, 1519 Wind. */
const SPIRIT_ATTRS: Record<number, number> = { 1517: 3, 1519: 6 };
/** Coin cards that ask for a call: Time Wizard 15, Goddess of Whim 428. */
const COIN_CALL_IDS = new Set([15, 428]);
/** Gamble (duel.ts:2089-2099): 1303 se activa solo con el reparto de manos del reference. */
const GAMBLE_ID = 1303;

/** Chain Energy (duel.ts:1978-1985): mano cara arriba cuesta 500 LP; ≤500 → rechazo. */
function chainEnergyBlocks(duel: DuelState, p: Player): boolean {
  return continuousActive(duel, Continuous.ChainEnergy) && p.lp <= 500;
}

function otherPlayer(duel: DuelState, human: Game): Player | undefined {
  return [...duel.players.values()].find((pl) => pl.game !== human);
}

/**
 * normalSummon/setMonster aceptarían `cardId` AHORA (duel.ts:320-493): flag
 * T36, monstruo no-ritual no-espíritu, tributos disponibles sin Mask of
 * Restrict, zona libre y costo de mano pagable. Sin fase/turno/ventana: esos
 * gates los pone cardActions (el motor no los chequea en estas dos rutas).
 */
function normalSummonAllowedNow(duel: DuelState, p: Player, cardId: number): boolean {
  if (p.normalSummonedThisTurn) return false; // T36 (duel.ts:326/433)
  const def = lookupCard(cardId);
  if (!def || def.isSpell || def.isTrap) return false;
  // Ritual: solo su magia lo invoca (PopupPresenter.kt:50-53 deshabilita
  // Invocar/Set; duel.ts:333 lo rechaza en normalSummon, setMonster no — el
  // filtro aplica la paridad del reference en ambos).
  if (def.subtype === 'Ritual') return false;
  if (SPIRIT_ATTRS[cardId] !== undefined) return false; // duel.ts:336/437
  if (chainEnergyBlocks(duel, p)) return false;
  const tributes = tributesFor(def.level);
  if (tributes > 0) {
    if (p.field.length < tributes) return false;
    if (continuousActive(duel, Continuous.MaskOfRestrict)) return false; // duel.ts:349
  } else if (p.field.length >= MAX_FIELD) return false;
  return p.field.length - tributes + 1 <= MAX_FIELD;
}

/** changeBattlePosition aceptaría a `card` (duel.ts:2987-3001). */
function changePosAllowedNow(card: CardInstance): boolean {
  if (card.summoningSick || card.attacked) return false; // duel.ts:2994
  if (card.setThisTurn || card.positionChanged) return false;
  if (card.circleLocked) return false;
  // restrictBlocks (TER, duel.ts:3001) no está exportado: si el motor rechaza,
  // el despacho cierra el popup en silencio (deviación documentada).
  return true;
}

/** activateMonsterEffect aceptaría a `card` con choice 0 (duel.ts:2466-2512). */
function monsterEffectAllowedNow(duel: DuelState, human: Game, card: CardInstance): boolean {
  if (!card.faceUp) return false; // duel.ts:2473
  const fx = effectTable.find(card.id);
  if (!fx || fx.timing !== EffectTiming.OnFieldIgnition) return false;
  if (!requirementMet(duel, human, fx.requirement)) return false;
  const firstKind = fx.ops.length > 0 ? fx.ops[0].kind : OpKind.Draw;
  if (firstKind === OpKind.EquipRivalMonster) {
    if (card.effectUsed) return false; // una vez por turno (duel.ts:2481)
    if (duel.held.some((e) => e.source === card)) return false; // ya sostiene
  } else if (firstKind === OpKind.DoubleOwnAtk || firstKind === OpKind.CoinEffect) {
    if (card.effectUsed) return false; // duel.ts:2489
  }
  // Rescue/OfferOwnMonsters/coin con choice 0 pasan sin chequeo extra.
  return true;
}

/** activateContinuousTrap aceptaría la seteada `card` (duel.ts:2078-2107). */
function setContinuousAllowedNow(duel: DuelState, human: Game, card: CardInstance, p: Player): boolean {
  if (card.faceUp || card.setThisTurn) return false; // TrapJustSet (duel.ts:2088)
  if (card.id === GAMBLE_ID) {
    const opp = otherPlayer(duel, human);
    return opp !== undefined && opp.hand.length >= 6 && p.hand.length <= 2; // duel.ts:2111-2115
  }
  // Main-phase traps (Call of the Haunted 1095 / Jar of Greed 1447): el core
  // duel.cpp:733-744 las acepta con su requirement cumplido.
  const fx = effectTable.find(card.id);
  if (fx && fx.timing === EffectTiming.OnMainPhaseTrap && requirementMet(duel, human, fx.requirement)) return true;
  return isContinuousTrap(card.id);
}

/**
 * activateHandSpell aceptaría `cardId` con choice 0 (duel.ts:2273-2454):
 * espíritu con atributo en el cementerio, equip con objetivo, ritual con plan
 * automático, carta de campo, continua con espacio, o magia de ignición con
 * precondición cumplida.
 */
function handActivatableNow(duel: DuelState, human: Game, cardId: number, p: Player): boolean {
  const def = lookupCard(cardId);
  if (!def) return false;
  if (chainEnergyBlocks(duel, p)) return false; // los 8 pay sites incluyen la activación
  const idx = p.hand.findIndex((c) => c.id === cardId);
  if (idx === -1) return false;
  const spiritAttr = SPIRIT_ATTRS[cardId];
  if (spiritAttr !== undefined) {
    if (p.field.length >= MAX_FIELD) return false; // duel.ts:2294
    return p.grave.some((id) => {
      const d = lookupCard(id);
      return d !== null && !d.isSpell && !d.isTrap && d.attribute === spiritAttr;
    });
  }
  // D11 (L82): Beast of Gilfer 1242 is a MONSTER with an Ignition effect
  // activated from the hand (approximation — the original activates it from
  // the Graveyard, which the ports do not model).
  if (cardId === 1242) {
    const fx = effectTable.find(cardId);
    return fx?.timing === EffectTiming.Ignition && requirementMet(duel, human, fx.requirement);
  }
  if (!def.isSpell) return false; // los monstruos no se activan desde mano (excepto espíritus)
  if (isFieldSpell(cardId)) return true;
  if (findEquip(cardId) !== null) {
    return p.st.length < MAX_ST && equipTargets(duel, human, cardId).length > 0; // duel.ts:2345-2350
  }
  const ritual = findRitual(cardId);
  if (ritual) return planRitual(duel, human, ritual, idx, 0).ok; // choice 0 = auto (duel.ts:2375)
  if (isContinuousSpell(cardId)) return p.st.length < MAX_ST; // duel.ts:2426
  const fx = effectTable.find(cardId);
  return fx !== null && fx.timing === EffectTiming.Ignition && requirementMet(duel, human, fx.requirement);
}

/**
 * Acciones legales de una carta del humano AHORA (PopupPresenter.kt:39-90).
 * Gates globales: duelo en curso, SIN ventana (T30 manda), turno propio y
 * Main1/Main2 — fuera de eso no hay popup y mantiene el flujo previo (la
 * selección de atacante en Batalla, T4). Vacío = no abrir popup, en vez de
 * las filas disabled que Android muestra y descarta.
 */
export function cardActions(duel: DuelState | null, human: Game | null, ctx: CardPopupContext): CardActionRow[] {
  if (!duel || human === null) return [];
  if (duelResult(duel) !== 'ongoing') return [];
  if (ctx.kind === 'surrender') {
    // DuelActivity.askSurrender: disponible en tu duelo, sin importar turno
    // ni ventana abierta. openCardPopup agrega el Cancelar.
    return [{ label: 'Rendirse', action: { type: 'surrender' } }];
  }
  if (duel.window) return []; // WindowOpen: solo el prompt T30 responde
  if (duel.turnPlayer !== human) return [];
  // En Batalla solo el popup del monstruo propio tiene acciones (Atacar); la
  // mano y las S/T no (DuelActivity: armAttackMode / forOwnMonster).
  if (duel.phase !== 'Main1' && duel.phase !== 'Main2' && ctx.kind !== 'field' && ctx.kind !== 'directAttack') return [];
  if (ctx.kind === 'directAttack') {
    // Popup "Directo" sobre el atacante cuando el rival no tiene monstruos
    // (DuelActivity.armAttackMode, L67c de paridad).
    return [{ label: 'Directo', action: { type: 'attackDirect', cardId: ctx.cardId } }];
  }
  const p = duel.players.get(human);
  if (!p) return [];
  const rows: CardActionRow[] = [];
  const setStOk = p.st.length < MAX_ST && !chainEnergyBlocks(duel, p);
  if (ctx.kind === 'hand') {
    const def = lookupCard(ctx.cardId);
    if (!def || !p.hand.some((c) => c.id === ctx.cardId)) return [];
    if (def.isTrap) {
      // PopupPresenter.kt:62-64: trampa en mano → solo Set.
      if (setStOk) rows.push({ label: 'Set', action: { type: 'setST', cardId: ctx.cardId } });
      return rows;
    }
    if (def.isSpell && ctx.cardId === POLYMERIZATION_ID) {
      // FusionPresenter.kt:44-48 aplanado: una fila por resultado legal con
      // los materiales que el motor ya eligió (hand-first, S21.5) + Set;
      // jamás "Activar" (1003 no tiene efecto, FusionPresenter.kt:39-42).
      for (const opt of fusionOptions(duel, human)) {
        rows.push({ label: getCardName(opt.result), action: { type: 'fusion', resultId: opt.result, materials: opt.materials } });
      }
      if (setStOk) rows.push({ label: 'Set', action: { type: 'setST', cardId: ctx.cardId } });
      return rows;
    }
    if (!def.isSpell) {
      // D11 (L82): Beast of Gilfer also offers "Activar" when its Ignition
      // precondition holds (PopupPresenter's 1242 branch on Android).
      if (ctx.cardId === 1242 && handActivatableNow(duel, human, ctx.cardId, p)) {
        rows.push({ label: 'Activar', action: { type: 'activate', cardId: ctx.cardId } });
      }
      // PopupPresenter.kt:54-57: monstruo → Invocar + Set (ambos caen con el
      // flag de una invocación por turno, T36).
      if (normalSummonAllowedNow(duel, p, ctx.cardId)) {
        rows.push({ label: 'Invocar', action: { type: 'summon', cardId: ctx.cardId } });
        rows.push({ label: 'Set', action: { type: 'setMonster', cardId: ctx.cardId } });
      }
      return rows;
    }
    // PopupPresenter.kt:58-61: magia → Activar (si el motor la aceptaría) + Set.
    // Filtros +8 del original: si el efecto tiene targets elegibles por el
    // jugador, una fila por target (choice), si no la fila única "Activar".
    if (handActivatableNow(duel, human, ctx.cardId, p)) {
      const targets = targetChoices(duel, human, ctx.cardId);
      if (targets.length > 0) {
        for (const t of targets) {
          rows.push({ label: `Activar: ${t.label}`, action: { type: 'activateAt', cardId: ctx.cardId, choice: t.choice } });
        }
      } else {
        rows.push({ label: 'Activar', action: { type: 'activate', cardId: ctx.cardId } });
      }
    }
    if (setStOk) rows.push({ label: 'Set', action: { type: 'setST', cardId: ctx.cardId } });
    return rows;
  }
  if (ctx.kind === 'field') {
    const card = p.field[ctx.zone];
    if (!card) return [];
    // Android forOwnMonster (PopupPresenter.kt:130-139): Atacar primero.
    if (duel.phase === 'Battle' && canAttackNow(duel, card)) {
      rows.push({ label: 'Atacar', action: { type: 'attack', cardId: card.id } });
    }
    // PopupPresenter.kt:75-85 sin la fila "Atacar": el popup propio solo
    // existe en Main1/Main2 (la entrada a Batalla sigue siendo la píldora y
    // en Batalla manda la selección de atacante de siempre).
    if (changePosAllowedNow(card)) {
      // Monstruo boca abajo con Flip effect y targets elegibles (filtros +8):
      // una fila por target, para que el jugador elija al voltear. Card 170
      // "Ojo grande" (L52) reutiliza ESTA misma ruta: targetChoices devuelve
      // 1..min(5, mazo) con etiquetas anónimas y `changePosAt` llega a
      // changeBattlePosition(..., choice). Sin UI nueva.
      const flipTargets = !card.faceUp ? targetChoices(duel, human, card.id) : [];
      if (flipTargets.length > 0) {
        for (const t of flipTargets) {
          rows.push({ label: `Cambiar: ${t.label}`, action: { type: 'changePosAt', cardId: card.id, choice: t.choice } });
        }
      } else {
        rows.push({ label: 'Cambiar', action: { type: 'changePos', cardId: card.id } });
      }
    }
    if (monsterEffectAllowedNow(duel, human, card)) {
      if (COIN_CALL_IDS.has(card.id)) {
        // Time Wizard / Goddess of Whim: the player calls the coin (choice 1 Heads, 2 Tails),
        // as Android's CoinPresenter does; Barrel Dragon tosses with no call.
        rows.push({ label: 'Activar: Cara', action: { type: 'effectAt', cardId: card.id, choice: 1 } });
        rows.push({ label: 'Activar: Cruz', action: { type: 'effectAt', cardId: card.id, choice: 2 } });
      } else {
        // Rescue (RescuePickPresenter): el original lista los monstruos
        // destruidos en batalla este turno y choice = 1 + índice del pool.
        const fxDef = effectTable.find(card.id);
        // Relinquished / Thousand-Eyes Restrict: el original deja designar el
        // monstruo rival a equipar (PickPresenter.EQUIP_RIVAL_IDS).
        const equip = fxDef?.ops[0]?.kind === OpKind.EquipRivalMonster
          ? targetChoices(duel, human, card.id) : [];
        const rescue = fxDef?.ops[0]?.kind === OpKind.RescueBattleDead
          ? rescueCandidates(duel, human) : [];
        if (equip.length > 0) {
          for (const t of equip) {
            rows.push({ label: `Activar: ${t.label}`, action: { type: 'effectAt', cardId: card.id, choice: t.choice } });
          }
        } else if (rescue.length > 0) {
          rescue.forEach((id, i) => {
            rows.push({ label: `Activar: ${getCardName(id)}`, action: { type: 'effectAt', cardId: card.id, choice: 1 + i } });
          });
        } else {
          rows.push({ label: 'Activar', action: { type: 'effect', cardId: card.id } });
        }
      }
    }
    return rows;
  }
  // Fila S/T propia fuera de ventana: solo la continua seteada se activa ya
  // (DuelActivity.kt:2103-2111); el resto vive en el prompt T30.
  const st = p.st[ctx.zone];
  if (!st) return [];
  if (setContinuousAllowedNow(duel, human, st, p)) {
    rows.push({ label: 'Activar', action: { type: 'activateSet', cardId: st.id } });
  }
  return rows;
}

/**
 * Popup para una carta: filas de `cardActions` + "Cancelar" (el reference
 * cierra tocando fuera; la fila hace lo mismo a un clic). null = sin acciones
 * = no abrir nada (el flujo previo de la carta sigue intacto).
 */
export function openCardPopup(
  duel: DuelState | null,
  human: Game | null,
  ctx: CardPopupContext,
  anchor: { x: number; y: number; w: number; h: number },
): CardPopupState | null {
  const actions = cardActions(duel, human, ctx);
  if (actions.length === 0) return null;
  const all: CardActionRow[] = [...actions, { label: 'Cancelar', action: { type: 'cancel' } }];
  // PopupBubblePresenter.kt:58-87: una burbuja por acción apilada sobre el
  // ancla. El layout puro trabaja en el marco 800x600; convertimos al lienzo.
  const frameAnchor = { x: anchor.x / SC_X, y: anchor.y / SC_Y, w: anchor.w / SC_X, h: anchor.h / SC_Y };
  const laidOut = bubbleLayout(
    all.map((r) => ({ label: r.label, enabled: r.action.type !== 'cancel' })),
    frameAnchor,
  );
  const toScreen = (r: { x: number; y: number; w: number; h: number }) => ({
    x: SX(r.x), y: SY(r.y), w: SX(r.w), h: SY(r.h),
  });
  const bubbles: CardPopupBubble[] = laidOut.map((b) => ({
    label: b.label, enabled: b.enabled, rect: toScreen(b.rect), chain: b.chain.map(toScreen),
  }));
  const rows: CardPopupRow[] = all.map((row, i) => ({ ...row, rect: bubbles[i].rect }));
  const xs = rows.map((r) => r.rect.x);
  const ys = rows.map((r) => r.rect.y);
  const left = Math.min(...xs), top = Math.min(...ys);
  const box = {
    x: left, y: top,
    w: Math.max(...rows.map((r) => r.rect.x + r.rect.w)) - left,
    h: Math.max(...rows.map((r) => r.rect.y + r.rect.h)) - top,
  };
  return { box, rows, bubbles };
}

/** Fila bajo el clic → su acción; fuera del popup → null (el llamador cierra). */
export function cardClickDecision(popup: CardPopupState | null, x: number, y: number): CardAction | null {
  if (!popup) return null;
  for (const row of popup.rows) {
    if (inRect(x, y, row.rect.x, row.rect.y, row.rect.w, row.rect.h)) return row.action;
  }
  return null;
}

/** Despacha la fila por el motor; un rechazo cierra el popup sin ruido extra. */
/** DuelActivity.onIllegal: el motor rechaza la acción → unable.wav. */
function rejectAction(ui: UI): void {
  const human = ui.duelGame ?? ui.duel?.turnPlayer;
  if (human !== null && human !== undefined) ui.audio.playClip('unable', gameKey(human));
}

/** Abre el selector de tributos del original para una magia ritual. */
function openRitualPick(ui: UI, duel: DuelState, human: Game, spellId: number): void {
  const p = duel.players.get(human);
  const rule = findRitual(spellId);
  if (!p || !rule) return;
  const spellIndex = p.hand.findIndex((c) => c.id === spellId);
  const monsterIndex = p.hand.findIndex((c, i) => i !== spellIndex && c.id === rule.monster);
  if (spellIndex < 0 || monsterIndex < 0) return;
  const candidates: RitualCandidate[] = [];
  for (let z = 0; z < p.field.length; z++) {
    const def = lookupCard(p.field[z].id);
    candidates.push({ field: true, index: z, level: def?.level ?? 0, name: getCardName(p.field[z].id) });
  }
  for (let i = 0; i < p.hand.length; i++) {
    if (i === monsterIndex || i === spellIndex) continue;
    const def = lookupCard(p.hand[i].id);
    if (def && !def.isSpell && !def.isTrap) {
      candidates.push({ field: false, index: i, level: def.level ?? 0, name: getCardName(p.hand[i].id) });
    }
  }
  ui.ritualPick = { spellId, spellIndex, level: rule.level, candidates, picked: [] };
}

/** Candidatos aún no elegidos (RitualPickPresenter.rows). */
function ritualPickRows(rp: NonNullable<UI['ritualPick']>): RitualCandidate[] {
  return rp.candidates.filter((c) =>
    !rp.picked.some(([f, i]) => f === c.field && i === c.index));
}

/** Procesa un clic en el selector de tributos; devuelve true si lo consumió. */
function handleRitualPickClick(ui: UI, x: number, y: number): boolean {
  const rp = ui.ritualPick;
  if (!rp) return false;
  const rows = ritualPickRows(rp);
  const box = ritualPickBox(rows.length);
  if (!inRect(x, y, box.x, box.y, box.w, box.h)) {
    ui.ritualPick = null; // clic fuera = cancelar (como el popup de Android)
    return true;
  }
  const rh = SS(20);
  for (let i = 0; i < rows.length; i++) {
    const ry = box.y + SS(26) + i * rh;
    if (inRect(x, y, box.x + SS(6), ry, box.w - SS(12), rh - SS(2))) {
      const c = rows[i];
      rp.picked.push([c.field, c.index]);
      if (ritualPickTotal(rp.candidates, rp.picked) >= rp.level) confirmRitualPick(ui);
      return true;
    }
  }
  return true; // clic dentro del cuadro pero fuera de una fila: no hacer nada
}

/** Rect de la ventana del selector de tributos. */
function ritualPickBox(rowCount: number): { x: number; y: number; w: number; h: number } {
  const w = SX(480), h = SY(80 + rowCount * 20);
  return { x: SX(280), y: SY(220 + (8 - Math.min(rowCount, 8)) * 10), w, h };
}

/** Dibuja el selector de tributos del original (Nivel gathered/level). */
function drawRitualPick(ui: UI): void {
  const rp = ui.ritualPick;
  if (!rp) return;
  const { ctx } = ui;
  const rows = ritualPickRows(rp);
  const box = ritualPickBox(rows.length);
  const gathered = ritualPickTotal(rp.candidates, rp.picked);
  drawRect(ctx, box.x, box.y, box.w, box.h, 'rgba(20,16,10,0.96)', true);
  drawRect(ctx, box.x, box.y, box.w, box.h, '#d4af37', false, 3);
  centerText(ctx, `Designa la carta que deseas como objetivo. (Nivel ${gathered}/${rp.level})`,
    box.x + box.w / 2, box.y + SS(16), '#ffd700', SS(11), true);
  const rh = SS(20);
  for (let i = 0; i < rows.length; i++) {
    const c = rows[i];
    const ry = box.y + SS(24) + i * rh;
    const where = c.field ? 'campo' : 'mano';
    drawRect(ctx, box.x + SS(6), ry, box.w - SS(12), rh - SS(2), 'rgba(60,48,20,0.8)', true);
    drawText(ctx, `${c.name} (Nv ${c.level}, ${where})`, box.x + SS(12), ry + rh - SS(6), '#ffe9a8', SS(11));
  }
}

/** Cierra el selector y activa la ritual con la máscara de tributos elegida. */
function confirmRitualPick(ui: UI): void {
  const duel = ui.duel;
  const rp = ui.ritualPick;
  const human = ui.duelGame;
  if (!duel || !rp || human === null) return;
  const chosen: RitualCandidate[] = rp.candidates.filter((c) =>
    rp.picked.some(([f, i]) => f === c.field && i === c.index));
  const choice = ritualPickChoice(chosen);
  ui.ritualPick = null;
  runHumanAction(ui, { kind: 'activate', cardId: rp.spellId, choice }, () => activateHandSpell(duel, human, rp.spellId, choice));
}

/** Abre el selector de resurrección de Monster Reborn (RevivePresenter). */
function openRevivePick(
  ui: UI, duel: DuelState, human: Game, cardId: number,
  mode: 'spell' | 'selfTrigger' = 'spell',
): void {
  const p = duel.players.get(human);
  const opp = otherPlayer(duel, human);
  if (!p || !opp) return;
  const targets: ReviveTarget[] = [];
  // Spear Cretin only offers the answering player's OWN Graveyard (side bit 0).
  for (const side of [0, 1]) {
    if (mode === 'selfTrigger' && side !== 0) continue;
    const src = side === 0 ? p : opp;
    src.grave.forEach((id, index) => {
      const def = lookupCard(id);
      if (def && !def.isSpell && !def.isTrap) {
        targets.push({ index, side, id, name: getCardName(id) });
      }
    });
  }
  ui.revivePick = { cardId, targets, pending: null, scroll: 0, mode };
}

/** Rect del marco del visor genérico. El origen se deriva del centro
 *  decodificado (525,300) y del tamaño nativo de cada PNG; el offset exacto
 *  del exe (+0x2c/+0x30) sigue sin decodificar. La segunda fase reutiliza el
 *  MISMO marco, por eso rowCount no cambia el rect. */
function revivePickBox(frame: FrameArt): { x: number; y: number; w: number; h: number } {
  const o = frameOrigin(frame);
  return { x: SX(o.x), y: SY(o.y), w: SX(frame.w), h: SY(frame.h) };
}

/** Índice de la celda del grid bajo (x,y), o -1 si está fuera. */
function reviveCellAt(x: number, y: number, rowCount: number): number {
  const visible = Math.min(REVIVE_LIST.perPage, rowCount);
  if (visible <= 0) return -1;
  const cx = SX(REVIVE_LIST.thumb.x0 - REVIVE_LIST.thumb.w / 2);
  const cw = SS(REVIVE_LIST.thumb.pitch);
  const cy = SY(REVIVE_LIST.thumb.y - REVIVE_LIST.thumb.h / 2);
  const ch = SS(REVIVE_LIST.thumb.h + 16);
  if (!inRect(x, y, cx, cy, cw * visible, ch)) return -1;
  const i = Math.floor((x - cx) / cw);
  return i >= 0 && i < visible ? i : -1;
}

/** Celda resaltada bajo el puntero (el cursor del visor original). */
function reviveHoveredCell(ui: UI, rowCount: number): number {
  if (ui.pointerX === null || ui.pointerY === null) return -1;
  return reviveCellAt(ui.pointerX, ui.pointerY, rowCount);
}

/** Las dos filas del prompt de posición, dentro del MISMO marco. */
function revivePositionRow(frame: FrameArt, i: number): { x: number; y: number; w: number; h: number } {
  const o = frameOrigin(frame);
  return {
    x: SX(o.x + 20), y: SY(o.y + 70 + i * 34),
    w: SX(frame.w - 40), h: SY(30),
  };
}

/** Casilla del scroll del visor genérico (barra + caja). */
function reviveScrollRect(frame: FrameArt, art: ScrollArt): { x: number; y: number; w: number; h: number } {
  const o = frameOrigin(frame);
  return {
    x: SX(o.x + 20), y: SY(o.y + frame.h - 22),
    w: SX(art.w), h: SY(art.h),
  };
}

/** Marco y scroll del juego/lado activo del selector Monster Reborn. */
function reviveArt(ui: UI): { frame: FrameArt; scroll: ScrollArt } {
  const key = gameKey(ui.duelGame ?? Game.Yugi);
  const rp = ui.revivePick!;
  const side = rp.pending?.side ?? rp.targets[0]?.side ?? 0;
  return { frame: selectFrame(key, side), scroll: selectScroll(key, side) };
}

/** Procesa un clic en el selector de resurrección; devuelve true si lo consumió. */
function handleRevivePickClick(ui: UI, x: number, y: number): boolean {
  const rp = ui.revivePick;
  if (!rp) return false;
  let labels: string[];
  if (rp.pending) {
    labels = ['Posición de ataque', 'Posición de defensa'];
  } else {
    labels = rp.targets.map((t) => `${t.name} (${t.side === 0 ? 'tuyo' : 'rival'})`);
  }
  const art = reviveArt(ui);
  const box = revivePickBox(art.frame);
  if (!inRect(x, y, box.x, box.y, box.w, box.h)) {
    ui.revivePick = null; // clic fuera = cancelar
    return true;
  }
  if (rp.pending) {
    for (let i = 0; i < 2; i++) {
      const r = revivePositionRow(art.frame, i);
      if (inRect(x, y, r.x, r.y, r.w, r.h)) {
        const choice = reviveCode(rp.pending.index, rp.pending.side, i === 1);
        const duel = ui.duel, human = ui.duelGame, cardId = rp.cardId;
        const selfTrigger = rp.mode === 'selfTrigger';
        ui.revivePick = null;
        if (duel && human !== null) {
          if (selfTrigger) runHumanAction(ui, { kind: 'selfTrigger', choice }, () => activateSelfTrigger(duel, human, choice));
          else runHumanAction(ui, { kind: 'activate', cardId, choice }, () => activateHandSpell(duel, human, cardId, choice));
        }
        break;
      }
    }
    return true;
  }
  // La barra del visor desplaza de a una carta, como en el cementerio.
  const sb = reviveScrollRect(art.frame, art.scroll);
  const scroll = rp.scroll ?? 0;
  const max = reviveMaxScroll(rp.targets.length);
  if (max > 0 && inRect(x, y, sb.x, sb.y, sb.w, sb.h)) {
    const boxX = sb.x + (sb.w - SS(16)) * (scroll / max);
    rp.scroll = Math.max(0, Math.min(max, scroll + (x < boxX ? -1 : 1)));
    return true;
  }
  const start = revivePageStart(scroll, rp.targets.length);
  const cell = reviveCellAt(x, y, rp.targets.length - start);
  if (cell >= 0) {
    const t = rp.targets[start + cell];
    rp.pending = { index: t.index, side: t.side };
  }
  return true; // dentro del cuadro, fuera de una fila
}

/** Dibuja el selector de resurrección con el visor genérico del original. */
function drawRevivePick(ui: UI): void {
  const rp = ui.revivePick;
  if (!rp) return;
  const { ctx } = ui;
  const game = ui.duelGame ?? Game.Yugi;
  const labels = rp.pending
    ? ['Posición de ataque', 'Posición de defensa']
    : rp.targets.map((t) => `${t.name} (${t.side === 0 ? 'tuyo' : 'rival'})`);
  const art = reviveArt(ui);
  const box = revivePickBox(art.frame);
  const frame = getImage(ui, game, art.frame.file);
  if (frame && frame.complete && frame.naturalWidth > 0) ctx.drawImage(frame, box.x, box.y, box.w, box.h);
  else { drawRect(ctx, box.x, box.y, box.w, box.h, 'rgba(20,16,10,0.96)', true); drawRect(ctx, box.x, box.y, box.w, box.h, '#d4af37', false, 3); }
  // sele_box no viene en todos los packs (falta en yugi): rectángulo de fallback.
  const sele = art.scroll.box ? getImage(ui, game, art.scroll.box) : null;
  const highlight = (hx: number, hy: number, hw: number, hh: number): void => {
    if (sele && sele.complete && sele.naturalWidth > 0) ctx.drawImage(sele, hx, hy, hw, hh);
    else drawRect(ctx, hx, hy, hw, hh, 'rgba(92,220,232,0.28)', false, 3);
  };
  centerText(ctx, rp.pending ? DIALOG.position : DIALOG.reviveTarget,
    box.x + box.w / 2, box.y + SS(16), '#ffd700', SS(11), true);
  if (rp.pending) {
    for (let i = 0; i < 2; i++) {
      const r = revivePositionRow(art.frame, i);
      drawRect(ctx, r.x, r.y, r.w, r.h, 'rgba(60,48,20,0.8)', true);
      drawText(ctx, labels[i], r.x + SS(8), r.y + r.h - SS(7), '#ffe9a8', SS(11));
      if (ui.pointerX !== null && ui.pointerY !== null && inRect(ui.pointerX, ui.pointerY, r.x, r.y, r.w, r.h)) {
        highlight(r.x, r.y, r.w, r.h);
      }
    }
    return;
  }
  const start = revivePageStart(rp.scroll ?? 0, rp.targets.length);
  const hovered = reviveHoveredCell(ui, rp.targets.length - start);
  for (let i = 0; i < REVIVE_LIST.perPage && start + i < rp.targets.length; i++) {
    const t = rp.targets[start + i];
    const cx = SX(reviveThumbX(i)), cy = SY(REVIVE_LIST.thumb.y);
    const img = ensureCardImage(ui, game, t.id);
    if (img && img.complete && img.naturalWidth > 0) ctx.drawImage(img, cx - SS(20), cy - SS(29), SS(40), SS(58));
    const stats = lookupCardLocal(t.id);
    if (stats) {
      // Mismo reparto que el visor de cementerio (FUN_0042e2c0): ATK y DEF
      // son dígitos sin prefijo; el nombre va arriba y ATK/DEF abajo.
      const [nameText, atkText, defText] = listRowText(t.name, stats.atk, stats.def);
      centerText(ctx, nameText, cx, cy - SS(36), '#ffe9a8', SS(8));
      centerText(ctx, atkText, cx, cy + SS(37), '#ffe9a8', SS(9));
      centerText(ctx, defText, cx, cy + SS(48), '#ffe9a8', SS(9));
    } else {
      centerText(ctx, t.name, cx, cy + SS(37), '#ffe9a8', SS(8));
    }
    if (i === hovered) highlight(cx - SS(22), cy - SS(31), SS(44), SS(62));
  }
  if (rp.targets.length > REVIVE_LIST.perPage) {
    const sb = reviveScrollRect(art.frame, art.scroll);
    const bar = art.scroll.bar ? getImage(ui, game, art.scroll.bar) : null;
    const box = art.scroll.box ? getImage(ui, game, art.scroll.box) : null;
    if (bar && bar.complete && bar.naturalWidth > 0) ctx.drawImage(bar, sb.x, sb.y, sb.w, sb.h);
    const max = reviveMaxScroll(rp.targets.length);
    const px = sb.x + (sb.w - SS(art.scroll.boxW)) * (start / max);
    if (box && box.complete && box.naturalWidth > 0) ctx.drawImage(box, px, sb.y, SS(art.scroll.boxW), sb.h);
    else drawRect(ctx, px, sb.y, SS(art.scroll.boxW), sb.h, '#d4af37', true);
  }
}

/** Abre el selector de monstruos propios a ofrecer (pickOfferedMonsters). */
function openOfferPick(ui: UI, cardId: number, need: number): void {
  ui.offerPick = { cardId, need, picked: [] };
}

/**
 * Opciones del prompt de activación: Scroll of Bewitchment 1448 elige el
 * atributo reescrito (1 Luz .. 6 Viento) y 7 Completed 962 el stat +700
 * (1 = ATK, 2 = DEF). Los valores son los que lee el caso de stats del EXE
 * (bits 11..13 de la palabra de estado de zona).
 */
function activationOptions(cardId: number): Array<{ label: string; value: number }> {
  if (cardId === 1448) {
    return [
      { label: 'Luz', value: 1 },
      { label: 'Oscuridad', value: 2 },
      { label: 'Agua', value: 3 },
      { label: 'Fuego', value: 4 },
      { label: 'Tierra', value: 5 },
      { label: 'Viento', value: 6 },
    ];
  }
  if (cardId === 962) {
    return [
      { label: 'ATK +700', value: 1 },
      { label: 'DEF +700', value: 2 },
    ];
  }
  return [];
}

/** Rectángulo del botón i del selector de opciones (layout determinista). */
function optionRect(i: number): { x: number; y: number; w: number; h: number } {
  return { x: SX(390), y: SY(226) + i * SY(44), w: SX(220), h: SY(36) };
}

function openOptionPick(ui: UI, cardId: number, choice = 0): void {
  ui.optionPick = { cardId, choice };
}

/** Clic en una opción del prompt; true si lo consumió. */
function handleOptionPickClick(ui: UI, x: number, y: number): boolean {
  const op = ui.optionPick;
  if (!op) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.optionPick = null; return true; }
  const options = activationOptions(op.cardId);
  for (let i = 0; i < options.length; i++) {
    const r = optionRect(i);
    if (inRect(x, y, r.x, r.y, r.w, r.h)) {
      ui.optionPick = null;
      if (!runHumanAction(ui, { kind: 'activate', cardId: op.cardId, choice: op.choice, option: options[i].value },
        () => activateHandSpell(duel, human, op.cardId, op.choice, options[i].value))) rejectAction(ui);
      return true;
    }
  }
  ui.optionPick = null; // clic fuera = cancelar
  return true;
}

/** Cartel + botones del selector de opción de activación. */
function drawOptionPick(ui: UI): void {
  const op = ui.optionPick;
  if (!op) return;
  const { ctx } = ui;
  const options = activationOptions(op.cardId);
  drawRect(ctx, SX(360), SY(184), SX(280), SY(64) + options.length * SY(44), 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, SX(360), SY(184), SX(280), SY(64) + options.length * SY(44), '#d4af37', false, 3);
  centerText(ctx, `${getCardName(op.cardId)}: elige`, SX(500), SY(206), '#ffd700', SS(14), true);
  options.forEach((o, i) => {
    const r = optionRect(i);
    drawRect(ctx, r.x, r.y, r.w, r.h, 'rgba(60,48,20,0.9)', true, 2);
    centerText(ctx, o.label, r.x + r.w / 2, r.y + r.h / 2, '#ffe9a8', SS(13), true);
  });
}

/** Clic en el campo propio mientras se ofrecen monstruos; true si lo consumió. */
function handleOfferPickClick(ui: UI, x: number, y: number): boolean {
  const op = ui.offerPick;
  if (!op) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.offerPick = null; return true; }
  const p = duel.players.get(human);
  if (!p) { ui.offerPick = null; return true; }
  for (let z = 0; z < p.field.length; z++) {
    if (op.picked.includes(z)) continue;
    const slot = zoneRect(0, z, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      op.picked.push(z);
      if (op.picked.length >= op.need) {
        const cardId = op.cardId, choice = offerChoice(op.picked);
        ui.offerPick = null;
        runHumanAction(ui, { kind: 'effect', cardId, choice }, () => activateMonsterEffect(duel, human, cardId, choice));
      }
      return true;
    }
  }
  ui.offerPick = null; // clic fuera = cancelar
  return true;
}

/** Realce de las zonas elegidas y contador del selector de ofrendas. */
function drawOfferPick(ui: UI): void {
  const op = ui.offerPick;
  if (!op) return;
  const { ctx } = ui;
  const human = ui.duelGame ?? 0;
  const p = ui.duel?.players.get(human);
  if (!p) return;
  op.picked.forEach((z) => {
    const slot = zoneRect(0, z, true);
    drawRect(ctx, slot.x, slot.y, slot.w, slot.h, 'rgba(212,175,55,0.45)', false, 3);
  });
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), '#d4af37', false, 3);
  centerText(ctx, `Designa ${op.need} monstruo(s): ${op.picked.length}/${op.need}`,
    SX(500), SY(324), '#ffd700', SS(14), true);
}

/** Clic en el campo propio para elegir el objetivo del boost; true si lo consumió. */
function handleBoostPickClick(ui: UI, x: number, y: number): boolean {
  const bp = ui.boostPick;
  if (!bp) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.boostPick = null; return true; }
  const p = duel.players.get(human);
  if (!p) { ui.boostPick = null; return true; }
  for (let z = 0; z < p.field.length; z++) {
    const slot = zoneRect(0, z, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      const cardId = bp.cardId;
      ui.boostPick = null;
      if (!runHumanAction(ui, { kind: 'activateSet', cardId, choice: 1 + z }, () => activateSetTrap(duel, human, cardId, 1 + z))) rejectAction(ui);
      return true;
    }
  }
  return true; // clic fuera: mantiene el selector (la ventana sigue esperando)
}

/** Realce del objetivo del boost sobre el campo propio. */
function drawBoostPick(ui: UI): void {
  const bp = ui.boostPick;
  if (!bp) return;
  const { ctx } = ui;
  const human = ui.duelGame ?? 0;
  const p = ui.duel?.players.get(human);
  if (!p) return;
  for (let z = 0; z < p.field.length; z++) {
    const slot = zoneRect(0, z, true);
    drawRect(ctx, slot.x, slot.y, slot.w, slot.h, 'rgba(212,175,55,0.35)', false, 2);
  }
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), '#d4af37', false, 3);
  centerText(ctx, `Elige un monstruo para ${getCardName(bp.cardId)}`,
    SX(500), SY(324), '#ffd700', SS(13), true);
}

/** Clic en el campo para Ataque dos puntas: propia, propia (distinta), rival. */
function handleTwoProngedPickClick(ui: UI, x: number, y: number): boolean {
  const tp = ui.twoProngedPick;
  if (!tp) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.twoProngedPick = null; return true; }
  const me = duel.players.get(human);
  const opp = [...duel.players.values()].find((p) => p.game !== human);
  if (!me || !opp) { ui.twoProngedPick = null; return true; }
  const side = tp.step === 2 ? opp : me;
  for (let z = 0; z < side.field.length; z++) {
    if (tp.step === 1 && z === tp.a) continue; // la segunda propia debe ser distinta
    const slot = zoneRect(tp.step === 2 ? 1 : 0, z, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      if (tp.step === 0) { tp.a = z; tp.step = 1; }
      else if (tp.step === 1) { tp.b = z; tp.step = 2; }
      else {
        const trapId = tp.trapId;
        const choice = twoProngedChoice(tp.a, tp.b, z);
        ui.twoProngedPick = null;
        if (!runHumanAction(ui, { kind: 'activateSet', cardId: trapId, choice }, () => activateSetTrap(duel, human, trapId, choice))) rejectAction(ui);
      }
      return true;
    }
  }
  return true; // clic fuera: mantiene el selector (cancelable = false en el original)
}

/** Cartel del paso actual del selector de Ataque dos puntas. */
function drawTwoProngedPick(ui: UI): void {
  const tp = ui.twoProngedPick;
  if (!tp) return;
  const { ctx } = ui;
  const human = ui.duelGame ?? 0;
  const me = ui.duel?.players.get(human);
  if (!me) return;
  if (tp.step === 0 || tp.step === 1) {
    for (let z = 0; z < me.field.length; z++) {
      if (tp.step === 1 && z === tp.a) continue;
      const slot = zoneRect(0, z, true);
      drawRect(ctx, slot.x, slot.y, slot.w, slot.h, 'rgba(212,175,55,0.35)', false, 2);
    }
  } else {
    const opp = [...(ui.duel?.players.values() ?? [])].find((p) => p.game !== human);
    for (let z = 0; z < (opp?.field.length ?? 0); z++) {
      const slot = zoneRect(1, z, true);
      drawRect(ctx, slot.x, slot.y, slot.w, slot.h, 'rgba(212,175,55,0.35)', false, 2);
    }
  }
  const label = twoProngedPrompt(tp.step);
  drawRect(ctx, SX(280), SY(300), SX(440), SY(40), 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, SX(280), SY(300), SX(440), SY(40), '#d4af37', false, 3);
  centerText(ctx, label, SX(500), SY(324), '#ffd700', SS(13), true);
}

/** Clic en el campo rival para el objetivo del trigger propio; true si lo consumió. */
function handleSelfTargetClick(ui: UI, x: number, y: number): boolean {
  const sp = ui.selfTargetPick;
  if (!sp) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.selfTargetPick = null; return true; }
  const opp = [...duel.players.values()].find((p) => p.game !== human);
  if (!opp) { ui.selfTargetPick = null; return true; }
  for (let z = 0; z < opp.field.length; z++) {
    if (!opp.field[z].faceUp) continue;
    const slot = zoneRect(1, z, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      const cardId = sp.cardId, choice = selfTargetChoice(z);
      ui.selfTargetPick = null;
      if (!runHumanAction(ui, { kind: 'selfTrigger', choice }, () => activateSelfTrigger(duel, human, choice))) rejectAction(ui);
      return true;
    }
  }
  return true; // clic fuera de los candidatos: mantiene la ventana
}

/** Realce de los monstruos rivales elegibles como objetivo del trigger. */
function drawSelfTargetPick(ui: UI): void {
  const sp = ui.selfTargetPick;
  if (!sp) return;
  const { ctx } = ui;
  const human = ui.duelGame ?? 0;
  const opp = [...(ui.duel?.players.values() ?? [])].find((p) => p.game !== human);
  if (!opp) return;
  for (let z = 0; z < opp.field.length; z++) {
    if (!opp.field[z].faceUp) continue;
    const slot = zoneRect(1, z, true);
    drawRect(ctx, slot.x, slot.y, slot.w, slot.h, 'rgba(212,175,55,0.35)', false, 2);
  }
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), '#d4af37', false, 3);
  centerText(ctx, `Designa un monstruo rival para ${getCardName(sp.cardId)}`,
    SX(500), SY(324), '#ffd700', SS(13), true);
}

/** Panel del cementerio del original: marco `list_grave0/1`, 5 cartas por
 *  fila (64 px entre centros, x 397/461/525/589/653, y 300) y barra de
 *  scroll `scroll_bar`/`scroll_box`. Coordenadas del marco inferidas del
 *  centro 525,300 del ctor y del tamaño nativo 421x186 del PNG — el offset
 *  exacto del marco sigue sin decodificar (REA: +0x2c/+0x30 resource-driven). */
function drawGraveViewer(ui: UI): void {
  const gv = ui.graveViewer;
  if (!gv) return;
  const { ctx } = ui;
  const game = ui.duelGame ?? Game.Yugi;
  const key = gameKey(game);
  const side = gv.own ? 0 : 1;
  const art = graveFrame(key, side), scroll = graveScroll(key, side), o = frameOrigin(art);
  const fx = SX(o.x), fy = SY(o.y), fw = SX(art.w), fh = SY(art.h);
  const frame = getImage(ui, game, art.file);
  if (frame && frame.complete && frame.naturalWidth > 0) ctx.drawImage(frame, fx, fy, fw, fh);
  else { drawRect(ctx, fx, fy, fw, fh, 'rgba(28,22,14,0.97)', true); drawRect(ctx, fx, fy, fw, fh, '#d4af37', false, 3); }
  const start = Math.max(0, Math.min(gv.scroll, gv.cards.length - 5));
  for (let i = 0; i < 5 && start + i < gv.cards.length; i++) {
    const id = gv.cards[start + i];
    const cx = SX(397 + i * 64), cy = SY(300);
    const img = ensureCardImage(ui, game, id);
    if (img && img.complete && img.naturalWidth > 0) {
      ctx.drawImage(img, cx - SS(20), cy - SS(29), SS(40), SS(58));
    }
    const stats = lookupCardLocal(id);
    if (stats) {
      // REA 0x42e2c0: plain ATK digits above, plain DEF digits below; the
      // level is never drawn. The card name goes on the top row by the
      // user's correction (the original's fixed glyph is UNDECODED).
      const [nameText, atkText, defText] = listRowText(gv.rows[start + i], stats.atk, stats.def);
      centerText(ctx, nameText, cx, cy - SS(36), '#ffe9a8', SS(8));
      centerText(ctx, atkText, cx, cy + SS(37), '#ffe9a8', SS(9));
      centerText(ctx, defText, cx, cy + SS(48), '#ffe9a8', SS(9));
    }
  }
  if (gv.cards.length > 5) {
    const bar = scroll.bar ? getImage(ui, game, scroll.bar) : null;
    const box = scroll.box ? getImage(ui, game, scroll.box) : null;
    const bx = SX(o.x + 20), by = SY(o.y + art.h - 26), bw = SX(scroll.w), bh = SY(scroll.h);
    if (bar && bar.complete && bar.naturalWidth > 0) ctx.drawImage(bar, bx, by, bw, bh);
    const max = gv.cards.length - 5;
    const px = bx + (bw - SS(scroll.boxW)) * (start / max);
    if (box && box.complete && box.naturalWidth > 0) ctx.drawImage(box, px, by, SS(scroll.boxW), bh);
    else drawRect(ctx, px, by, SS(scroll.boxW), bh, '#d4af37', true);
  }
}

/** Rueda sobre los visores de lista (cementerio y selector genérico): el
 *  original desplaza de a una carta y para en count-5. */
export function graveWheel(ui: UI, x: number, y: number, delta: number): boolean {
  const gv = ui.graveViewer;
  if (!gv) {
    const rp = ui.revivePick;
    if (!rp || rp.pending) return false;
    const b = revivePickBox(reviveArt(ui).frame);
    if (!inRect(x, y, b.x, b.y, b.w, b.h)) return false;
    const max = reviveMaxScroll(rp.targets.length);
    rp.scroll = Math.max(0, Math.min(max, (rp.scroll ?? 0) + (delta > 0 ? 1 : -1)));
    return true;
  }
  const gart = graveFrame(gameKey(ui.duelGame ?? Game.Yugi), gv.own ? 0 : 1);
  const go = frameOrigin(gart);
  const px = SX(go.x), py = SY(go.y), pw = SX(gart.w), ph = SY(gart.h);
  if (!inRect(x, y, px, py, pw, ph)) return false;
  const max = Math.max(0, gv.cards.length - 5);
  gv.scroll = Math.max(0, Math.min(max, gv.scroll + (delta > 0 ? 1 : -1)));
  return true;
}

/** Clic en el campo para la ventana de flip: cualquier monstruo, ambos lados. */
function handleFlipPickClick(ui: UI, x: number, y: number): boolean {
  const fp = ui.flipPick;
  if (!fp) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.flipPick = null; return true; }
  for (const player of duel.players.values()) {
    const side = player.game === human ? 0 : 1;
    for (let z = 0; z < player.field.length; z++) {
      const slot = zoneRect(side, z, true);
      if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
        const cardId = fp.cardId;
        const choice = 1 + side * 5 + z;
        ui.flipPick = null;
        if (!runHumanAction(ui, { kind: 'flipTarget', choice }, () => chooseFlipTarget(duel, choice))) rejectAction(ui);
        return true;
      }
    }
  }
  // Armed Ninja / Reaper of the Cards designate an S/T zone instead.
  for (const player of duel.players.values()) {
    const side = player.game === human ? 0 : 1;
    for (let z = 0; z < player.st.length; z++) {
      const slot = zoneRect(side, z, false);
      if (!inRect(x, y, slot.x, slot.y, slot.w, slot.h)) continue;
      const choice = 1 + side * 5 + z;
      ui.flipPick = null;
      if (!runHumanAction(ui, { kind: 'flipTarget', choice }, () => chooseFlipTarget(duel, choice))) rejectAction(ui);
      return true;
    }
  }
  return true; // cancelable=false: no cerrar la ventana
}

/** Realce de los candidatos de la ventana de flip. */
function drawFlipPick(ui: UI): void {
  const fp = ui.flipPick;
  if (!fp) return;
  const { ctx } = ui;
  for (const player of ui.duel?.players.values() ?? []) {
    for (let z = 0; z < player.field.length; z++) {
      const slot = zoneRect(player.game === (ui.duelGame ?? 0) ? 0 : 1, z, true);
      drawRect(ctx, slot.x, slot.y, slot.w, slot.h, 'rgba(212,175,55,0.35)', false, 2);
    }
  }
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), '#d4af37', false, 3);
  centerText(ctx, flipPrompt(fp.cardId), SX(500), SY(324), '#ffd700', SS(13), true);
}

// D12: selector de la mano contraria de Rigras Leever. Coordenadas del marco 800x600.
const HAND_PICK_BOX = { x: 110, y: 216, w: 580, h: 128 };
const HAND_PICK_TITLE_Y = 204;
function handPickBox() {
  return { x: SX(HAND_PICK_BOX.x), y: SY(HAND_PICK_BOX.y), w: SX(HAND_PICK_BOX.w), h: SY(HAND_PICK_BOX.h) };
}

/** Fila de cartas boca abajo de la mano rival (sin identidades). */
function drawHandPick(ui: UI): void {
  const hp = ui.handPick;
  if (!hp) return;
  const duel = ui.duel;
  const human = ui.duelGame;
  if (!duel || human === null) return;
  const { ctx } = ui;
  const victim = [...duel.players.values()].find((p) => p.game !== human);
  const box = handPickBox();
  drawRect(ctx, box.x, box.y, box.w, box.h, 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, box.x, box.y, box.w, box.h, '#d4af37', false, 3);
  centerText(ctx, 'Elige una carta de la mano rival', box.x + box.w / 2, SY(HAND_PICK_TITLE_Y), '#ffd700', SS(14), true);
  for (const row of handPickRows(victim?.hand.length ?? 0, box)) {
    drawRect(ctx, row.rect.x, row.rect.y, row.rect.w, row.rect.h, 'rgba(90,74,52,0.85)', true);
    drawRect(ctx, row.rect.x, row.rect.y, row.rect.w, row.rect.h, '#9b8a6a', false, 1);
    centerText(ctx, row.label, row.rect.x + row.rect.w / 2, row.rect.y + row.rect.h / 2 + SS(4), '#eee', SS(12));
  }
}

/** Toca una fila y responde la ventana de flip con choice = 1 + índice. */
function handleHandPickClick(ui: UI, x: number, y: number): boolean {
  const hp = ui.handPick;
  if (!hp) return false;
  const duel = ui.duel;
  const human = ui.duelGame;
  if (!duel || human === null) { ui.handPick = null; return true; }
  const victim = [...duel.players.values()].find((p) => p.game !== human);
  const rows = handPickRows(victim?.hand.length ?? 0, handPickBox());
  const index = handPickIndexAt(rows, x, y);
  if (index >= 0) {
    ui.handPick = null;
    const choice = handPickChoice(index);
    if (!runHumanAction(ui, { kind: 'flipTarget', choice }, () => chooseFlipTarget(duel, choice))) rejectAction(ui);
  }
  return true; // cancelable=false: la ventana sigue abierta si se toca fuera
}

/** Pasa de la confirmación al selector de zonas propias. */
function openTributePick(ui: UI, cardId: number, kind: 'summon' | 'set', need: number): void {
  ui.tributeConfirm = null;
  ui.tributePick = { cardId, kind, need, picked: [] };
}

/** Responde al cuadro SÍ/NO de la invocación con tributos. */
function handleTributeConfirmClick(ui: UI, x: number, y: number): boolean {
  const tc = ui.tributeConfirm;
  if (!tc) return false;
  if (inRect(x, y, SX(314), SY(440), SS(75), SS(19))) {
    openTributePick(ui, tc.cardId, 'summon', tc.need);
    return true;
  }
  if (inRect(x, y, SX(409), SY(440), SS(77), SS(19))) {
    ui.tributeConfirm = null; // NO: cancelar sin invocar
    return true;
  }
  return true;
}

/** Clic en una zona propia para ofrecerla como tributo. */
function handleTributePickClick(ui: UI, x: number, y: number): boolean {
  const tp = ui.tributePick;
  if (!tp) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.tributePick = null; return true; }
  const p = duel.players.get(human);
  if (!p) { ui.tributePick = null; return true; }
  for (let z = 0; z < p.field.length; z++) {
    if (tp.picked.includes(z)) continue;
    const slot = zoneRect(0, z, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      tp.picked.push(z);
      if (tp.picked.length >= tp.need) {
        const cardId = tp.cardId, kind = tp.kind, picked = tp.picked;
        ui.tributePick = null;
        const ok = runHumanAction(
          ui,
          kind === 'summon' ? { kind: 'summon', cardId, tributeZones: picked } : { kind: 'setMonster', cardId, tributeZones: picked },
          () => (kind === 'summon' ? normalSummon(duel, human, cardId, 'attack', picked) : setMonster(duel, human, cardId, picked)),
        );
        if (!ok) rejectAction(ui);
      }
      return true;
    }
  }
  return true; // clic fuera: no cancelar (el original permite re-tap)
}

/** Dibuja la confirmación o el contador de tributos con realce de zonas. */
function drawTributeFlow(ui: UI): void {
  const { ctx } = ui;
  const tc = ui.tributeConfirm;
  if (tc) {
    drawRect(ctx, SX(240), SY(300), SX(320), SY(160), 'rgba(20,16,10,0.96)', true);
    drawRect(ctx, SX(240), SY(300), SX(320), SY(160), '#d4af37', false, 3);
    centerText(ctx, tributePrompt(tc.need), SX(400), SY(350), '#ffd700', SS(13), true);
    centerText(ctx, getCardName(tc.cardId), SX(400), SY(390), '#eee', SS(12), true);
    centerText(ctx, 'SÍ', SX(351), SY(449), '#7f8', SS(16), true);
    centerText(ctx, 'NO', SX(447), SY(449), '#f88', SS(16), true);
    return;
  }
  const tp = ui.tributePick;
  if (!tp) return;
  const human = ui.duelGame ?? 0;
  const p = ui.duel?.players.get(human);
  if (!p) return;
  tp.picked.forEach((z) => {
    const slot = zoneRect(0, z, true);
    drawRect(ctx, slot.x, slot.y, slot.w, slot.h, 'rgba(212,175,55,0.45)', false, 3);
  });
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), 'rgba(20,16,10,0.94)', true);
  drawRect(ctx, SX(300), SY(300), SX(400), SY(40), '#d4af37', false, 3);
  centerText(ctx, `Tributos: ${tp.picked.length}/${tp.need}`, SX(500), SY(324), '#ffd700', SS(14), true);
}

/** Clic en mano/campo propios para alternar materiales de fusión. */
function handleFusionPickClick(ui: UI, x: number, y: number): boolean {
  const fp = ui.fusionPick;
  if (!fp) return false;
  const duel = ui.duel, human = ui.duelGame;
  if (!duel || human === null) { ui.fusionPick = null; return true; }
  const me = duel.players.get(human);
  if (!me) { ui.fusionPick = null; return true; }
  if (fp.confirm) {
    if (inRect(x, y, SX(314), SY(440), SS(75), SS(19))) {
      const resultId = fp.resultId, chosen = fp.chosen;
      ui.fusionPick = null;
      if (!runHumanAction(ui, { kind: 'fusion', resultId, materials: chosen }, () => fusionSummon(duel, human, resultId, chosen))) rejectAction(ui);
    } else if (inRect(x, y, SX(409), SY(440), SS(77), SS(19))) {
      ui.fusionPick = null; // Cancelar
    }
    return true;
  }
  for (let i = 0; i < me.hand.length; i++) {
    const r = handRect(i, me.hand.length);
    if (inRect(x, y, r.x, r.y, r.w, r.h)) {
      fp.chosen = toggleFusionPick(fp.chosen, { fromField: false, index: i }, fp.need);
      if (fusionPickReady(fp.chosen, fp.need)) fp.confirm = true;
      return true;
    }
  }
  for (let z = 0; z < me.field.length; z++) {
    const slot = zoneRect(0, z, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      fp.chosen = toggleFusionPick(fp.chosen, { fromField: true, index: z }, fp.need);
      if (fusionPickReady(fp.chosen, fp.need)) fp.confirm = true;
      return true;
    }
  }
  return true;
}

/** Dibuja el prompt de materiales y el resaltado de las cartas elegidas. */
function drawFusionPick(ui: UI): void {
  const fp = ui.fusionPick;
  if (!fp) return;
  const { ctx } = ui;
  const human = ui.duelGame ?? 0;
  const p = ui.duel?.players.get(human);
  if (!p) return;
  for (const ref of fp.chosen) {
    const r = ref.fromField ? zoneRect(0, ref.index, true) : handRect(ref.index, p.hand.length);
    drawRect(ctx, r.x, r.y, r.w, r.h, 'rgba(212,175,55,0.45)', false, 3);
  }
  drawRect(ctx, SX(230), SY(230), SX(540), SY(160), 'rgba(20,16,10,0.97)', true);
  drawRect(ctx, SX(230), SY(230), SX(540), SY(160), '#d4af37', false, 3);
  ctx.fillStyle = '#ffd700';
  wrapText(ctx, DIALOG.fusionMaterials, SX(250), SY(260), SX(500), SS(14));
  centerText(ctx, `${getCardName(fp.resultId)} — ${fusionPickHint(fp.need, fp.chosen.length)}`,
    SX(500), SY(320), '#eee', SS(12), true);
  if (fp.confirm) {
    centerText(ctx, 'Fusionar', SX(351), SY(449), '#7f8', SS(16), true);
    centerText(ctx, 'Cancelar', SX(447), SY(449), '#f88', SS(16), true);
  }
}

function applyCardAction(ui: UI, action: CardAction): void {
  const duel = ui.duel;
  const human = ui.duelGame;
  ui.cardPopup = null;
  ui.selectedCardId = null;
  ui.selectedHandIndex = null;
  if (!duel || human === null || duelResult(duel) !== 'ongoing') return;
  let ok = true;
  switch (action.type) {
    case 'cancel': break;
    case 'summon': {
      // DuelActivity.onSummonClicked: ikenie + confirmación SÍ/NO antes de
      // pasar a elegir los tributos. Set NO confirma (onSetMonsterClicked).
      const def = lookupCard(action.cardId);
      const need = def && !def.isSpell && !def.isTrap ? tributesFor(def.level) : 0;
      if (need > 0) {
        ui.audio.playClip('ikenie', gameKey(human));
        ui.tributeConfirm = { cardId: action.cardId, need };
        ok = true; break;
      }
      ok = runHumanAction(ui, { kind: 'summon', cardId: action.cardId }, () => normalSummon(duel, human, action.cardId)); break;
    }
    case 'setMonster': {
      const def = lookupCard(action.cardId);
      const need = def && !def.isSpell && !def.isTrap ? tributesFor(def.level) : 0;
      if (need > 0) {
        ui.audio.playClip('ikenie', gameKey(human));
        openTributePick(ui, action.cardId, 'set', need);
        ok = true; break;
      }
      ok = runHumanAction(ui, { kind: 'setMonster', cardId: action.cardId }, () => setMonster(duel, human, action.cardId)); break;
    }
    case 'activate': {
      // Ritual: el original deja elegir los tributos (RitualPickPresenter).
      if (findRitual(action.cardId)) {
        openRitualPick(ui, duel, human, action.cardId); ok = true; break;
      }
      // Monster Reborn: el original pregunta objetivo (ambos cementerios) y posición.
      if (action.cardId === kMonsterRebornId) {
        openRevivePick(ui, duel, human, action.cardId); ok = true; break;
      }
      // D11: 1448/962 abren el selector de opción del prompt original
      // (atributo reescrito / ATK-DEF) antes de activar.
      if (action.cardId === 1448 || action.cardId === 962) {
        openOptionPick(ui, action.cardId); ok = true; break;
      }
      ok = runHumanAction(ui, { kind: 'activate', cardId: action.cardId, choice: 0 }, () => activateHandSpell(duel, human, action.cardId, 0)); break; // choice 0 = equip primero
    }
    // target elegido (filtros +8). Card 1059 reuses this exact path: cardActions
    // lists one `activateAt` row per own zone via targetChoices (the same
    // OfferOwnMonsters shape, choice = 1 + own-zone bit); no new UI framework.
    case 'activateAt':
      if (action.cardId === 1448 || action.cardId === 962) {
        openOptionPick(ui, action.cardId, action.choice); ok = true; break;
      }
      ok = runHumanAction(ui, { kind: 'activate', cardId: action.cardId, choice: action.choice }, () => activateHandSpell(duel, human, action.cardId, action.choice)); break;
    case 'setST':
      ok = runHumanAction(ui, { kind: 'setST', cardId: action.cardId }, () => setSpellTrap(duel, human, action.cardId)); break;
    case 'effect': {
      // El original deja designar qué monstruos propios se ofrecen
      // (pickOfferedMonsters): choice = 1 + máscara de zonas.
      const fxDef = effectTable.find(action.cardId);
      const offer = fxDef?.ops.find((o) => o.kind === OpKind.OfferOwnMonsters);
      if (offer && offer.param > 0) {
        openOfferPick(ui, action.cardId, offer.param); ok = true; break;
      }
      ok = runHumanAction(ui, { kind: 'effect', cardId: action.cardId, choice: 0 }, () => activateMonsterEffect(duel, human, action.cardId, 0)); break;
    }
    case 'effectAt':
      ok = runHumanAction(ui, { kind: 'effect', cardId: action.cardId, choice: action.choice }, () => activateMonsterEffect(duel, human, action.cardId, action.choice)); break;
    case 'changePos':
      ok = runHumanAction(ui, { kind: 'changePos', cardId: action.cardId }, () => changeBattlePosition(duel, human, action.cardId)); break;
    case 'changePosAt': // flip target elegido
      ok = runHumanAction(ui, { kind: 'changePos', cardId: action.cardId, choice: action.choice }, () => changeBattlePosition(duel, human, action.cardId, action.choice)); break;
    case 'activateSet':
      ok = runHumanAction(ui, { kind: 'activateContinuous', cardId: action.cardId }, () => activateContinuousTrap(duel, human, action.cardId)); break;
    case 'fusion': {
      // El original pre-rellena con la sugerencia del motor pero deja elegir
      // las copias físicas (mano/campo) y confirma "Fusionar"/"Cancelar".
      ui.fusionPick = { resultId: action.resultId, need: action.materials.length, chosen: action.materials.map((m) => ({ ...m })), confirm: false };
      ok = true; break;
    }
    case 'attack': {
      // Arma al atacante; si el rival no tiene monstruos, el popup Directo
      // aparece sobre su zona (DuelActivity.armAttackMode).
      const p = duel.players.get(human);
      if (!p) { ok = false; break; }
      ui.selectedCardId = action.cardId;
      const zone = p.field.findIndex((c) => c && c.id === action.cardId);
      const opp = [...duel.players.values()].find((q) => q !== p);
      if (opp && opp.field.every((c) => !c)) {
        const popup = openCardPopup(duel, human, { kind: 'directAttack', cardId: action.cardId }, zoneRect(0, Math.max(0, zone), true));
        if (popup) ui.cardPopup = popup;
      }
      ok = true; break;
    }
    case 'attackDirect':
      ok = runHumanAction(ui, { kind: 'attack', cardId: action.cardId }, () => attack(duel, action.cardId));
      ui.selectedCardId = null; break;
    case 'surrender':
      runHumanAction(ui, { kind: 'surrender' }, () => { surrender(duel, human); return true; });
      ok = true; break;
  }
  if (!ok) rejectAction(ui);
}

/** Dibujo del popup: backdrop del prompt T30 + filas Activar/Set/Cancelar. */
function drawCardPopup(ui: UI, popup: CardPopupState): void {
  const { ctx } = ui;
  if (popup.rows.some((r) => r.action.type === 'fusion')) {
    ctx.save();
    ctx.fillStyle = '#ffd700';
    ctx.font = `bold ${SS(12)}px serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(DIALOG.fusionTarget, popup.box.x + popup.box.w / 2, popup.box.y - SS(10));
    ctx.restore();
  }
  // Burbujas de cómic (PopupBubblePresenter / DuelView.kt:918-952): elipse
  // blanca con borde negro, texto negro en negrita y cadena de óvalos
  // descendente hacia la carta. Se dibuja la cadena primero (detrás).
  for (const bubble of popup.bubbles) {
    ctx.save();
    ctx.fillStyle = '#fff';
    ctx.strokeStyle = '#111';
    ctx.lineWidth = 1;
    for (const o of bubble.chain) {
      ctx.beginPath();
      ctx.ellipse(o.x + o.w / 2, o.y + o.h / 2, o.w / 2, o.h / 2, 0, 0, Math.PI * 2);
      ctx.fill(); ctx.stroke();
    }
    const r = bubble.rect;
    ctx.beginPath();
    ctx.ellipse(r.x + r.w / 2, r.y + r.h / 2, r.w / 2, r.h / 2, 0, 0, Math.PI * 2);
    ctx.fill(); ctx.stroke();
    ctx.fillStyle = bubble.enabled ? '#000' : '#666';
    ctx.font = `bold ${SS(13)}px serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    let text = bubble.label;
    while (text.length > 1 && ctx.measureText(`${text}…`).width > r.w - SS(8)) {
      text = text.slice(0, -1);
    }
    if (text !== bubble.label) text = `${text}…`;
    ctx.fillText(text, r.x + r.w / 2, r.y + r.h / 2);
    ctx.restore();
  }
}

/**
 * Reparto inicial: rival primero, luego el jugador (DealTimeline.kt). Devuelve
 * null cuando ya asentó, así que el render normal sigue intacto fuera del reparto.
 */
function dealView(ui: UI, now: number, rivalCards: number, ownCards: number) {
  return dealState(ui.blindsAt, now, rivalCards, ownCards);
}

/** Total de cartas asentadas en el reparto, para sonar un card_move por carta. */
export function dealLandedTotal(ui: UI, duel: DuelState, now: number): number {
  const playerGame = ui.duelGame ?? duel.turnPlayer;
  const players = [...duel.players.values()];
  const me = duel.players.get(playerGame) ?? players[0];
  const opp = players.find((p) => p !== me) ?? players[0];
  const rival = Math.min(opp?.hand.length ?? 0, 12);
  const own = Math.min(me?.hand.length ?? 0, 12);
  const d = dealView(ui, now, rival, own);
  return d ? Math.min(d.oppLanded + d.ownLanded, rival + own) : rival + own;
}

/** S1: true mientras el reparto inicial sigue en curso (null = ya terminó). */
export function dealRunning(ui: UI, duel: DuelState, now: number): boolean {
  const playerGame = ui.duelGame ?? duel.turnPlayer;
  const players = [...duel.players.values()];
  const me = duel.players.get(playerGame) ?? players[0];
  const opp = players.find((p) => p !== me) ?? players[0];
  return dealView(ui, now, Math.min(opp?.hand.length ?? 0, 12),
                  Math.min(me?.hand.length ?? 0, 12)) !== null;
}

/** Sale del duelo al menú (el original lo hace solo al terminar la secuencia). */
function leaveDuelToMenu(ui: UI): void {
  ui.screen = ui.menuGame !== null ? 'menu' : 'select';
  ui.duel = null;
  ui.duelGame = null;
  ui.selectedCardId = null;
  ui.cardPopup = null;
  ui.ritualPick = null;
  ui.revivePick = null;
  ui.offerPick = null;
  ui.boostPick = null;
  ui.twoProngedPick = null;
  ui.selfTargetPick = null;
  ui.flipPick = null;
  ui.handPick = null;
  ui.tributeConfirm = null;
  ui.tributePick = null;
  ui.fusionPick = null;
  ui.graveViewer = null;
  ui.victory = null;
  ui.summonPromptFor = null;
  ui.summonPromptDoneFor = null;
}

/** Dibuja la secuencia de fin de duelo con el arte nativo del original. */
function drawVictorySequence(ui: UI, result: Game | 'draw' | 'ongoing', vf: { phase: VictoryPhase; progress: number }): void {
  const { ctx } = ui;
  const game = ui.duelGame ?? Game.Yugi;
  const winner = result === 'draw' ? -1 : result === game ? 0 : 1;
  const prefix = winner === 0 ? 'win' : winner === 1 ? 'lose' : 'draw';
  // DuelActivity.startVictorySequence: el lettering es duel/effect/duel_*_s,
  // NO el bust_up/win/*03s (ese es el cartel sobre la pantalla de victoria).
  const lettering = getImage(ui, game, `fx/effect/duel_${prefix}_s.png`);
  const background = getImage(ui, game, `fx/bust_up/win/${prefix}04_.png`);
  const P = VictoryPhase;
  if (vf.phase === P.LETTERING) {
    // DuelActivity: victoryBg GONE y victoryDim = 0x59000000 sobre el campo;
    // el lettering queda a plena luz y la pared no aparece hasta el WIPE.
    ctx.fillStyle = 'rgba(0,0,0,0.349)';
    ctx.fillRect(0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
    if (lettering) {
      ctx.save();
      ctx.globalAlpha = Math.min(1, vf.progress * 4);
      ctx.drawImage(lettering, SX(400 - lettering.width / 2), SY(300 - lettering.height / 2),
        SX(lettering.width), SY(lettering.height));
      ctx.restore();
    }
  } else if (vf.phase === P.REPLAY) {
    ctx.fillStyle = 'rgba(0,0,0,0.349)';
    ctx.fillRect(0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  } else if (vf.phase === P.VANISH) {
    ctx.fillStyle = `rgba(0,0,0,${vf.progress.toFixed(3)})`;
    ctx.fillRect(0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
  } else if (vf.phase === P.PRIZE) {
    // Du get/you_get_s1 + carta de recompensa con flip a mitad de fase
    // (DuelActivity.showPrize: flip = 1-|2p-1|, NUEVO desde p>=0.45).
    const caption = getImage(ui, game, 'fx/get/you_get_s1.png');
    if (caption) ctx.drawImage(caption, SX(134), SY(140), SX(532), SY(77));
    const reward = ui.inspectedId;
    const art = reward !== null && reward !== undefined ? getCardArtAsset(game, reward) : null;
    const card = art ? getImage(ui, art.game, `cards/${art.art}.png`) : null;
    if (card) {
      const flip = Math.max(0.05, vf.phase === P.PRIZE
        ? Math.abs(vf.progress < 0.5 ? 1 - vf.progress * 2 : (vf.progress - 0.5) * 2) : 1);
      ctx.save();
      ctx.translate(SX(400), SY(400));
      ctx.scale(flip, 1);
      ctx.drawImage(card, -SX(99), -SY(144), SX(198), SY(288));
      ctx.restore();
    }
    if (vf.progress >= 0.45) {
      const nuevo = getImage(ui, game, 'fx/get/card_new_s.png');
      if (nuevo) ctx.drawImage(nuevo, SX(329), SY(379), SX(139), SY(45));
    }
  } else if (vf.phase >= P.BURST && vf.phase <= P.VICTORY) {
    if (background) ctx.drawImage(background, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
    if (vf.phase === P.WIPE) {
      // VictoryWipeView: barras negras de 16px que crecen de arriba abajo,
      // con stagger progresivo por fila (no columnas alternas).
      const count = VictoryFxTimeline.slatCount();
      const pitch = VictoryFxTimeline.SLAT_PITCH;
      const stag = VictoryFxTimeline.SLAT_STAGGER;
      ctx.fillStyle = '#000';
      for (let i = 0; i < count; i++) {
        const start = (i / count) * stag;
        const local = Math.max(0, Math.min(1, (vf.progress - start) / (1 - stag)));
        if (local <= 0) continue;
        ctx.fillRect(0, SY(i * pitch), SURFACE_WIDTH, SY(pitch * local));
      }
    }
    if (vf.phase === P.VICTORY) {
      // DuelActivity añade las capas en orden `bust_up/win.txt`: fondo,
      // busto, ojos, cartel 03s, globo y boca (el fondo ya va dibujado).
      const bust = getImage(ui, game, 'fx/bust_up/win/win00_.png');
      if (bust) ctx.drawImage(bust, 0, 0, SX(504), SY(600));
      const eyes = getImage(ui, game, 'fx/bust_up/win/win_e_1.png');
      if (eyes) ctx.drawImage(eyes, SX(220), SY(180), SX(108), SY(40));
      // VictoryArt.letter: RGBA a pantalla completa (alpha <= 105), NO el
      // lettering de transición duel_*_s.
      const letter = getImage(ui, game, `fx/bust_up/win/${prefix}03s.png`);
      if (letter) ctx.drawImage(letter, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
      // Línea del CPU en (346,35) a tamaño nativo 417x224; en empate
      // draw_f00 no siempre está y el original cae a draw_f02.
      const bubble = getImage(ui, game, `fx/${victoryBubble(winner, ui.replaySeed % 3)}`)
        ?? (winner === -1 ? getImage(ui, game, 'fx/bust_up/win/draw_f02_s.png') : null);
      if (bubble) ctx.drawImage(bubble, SX(346), SY(35), SX(417), SY(224));
      // victoryMouthArt: 0 = sin boca, 1 = win_m_0, 2 = win_m_1.
      const mouth = VictoryFxTimeline.mouthState(vf.progress * VictoryFxTimeline.VICTORY_MS);
      if (mouth > 0) {
        const frame = getImage(ui, game, `fx/bust_up/win/win_m_${mouth - 1}.png`);
        if (frame) ctx.drawImage(frame, SX(256), SY(232), SX(24), SY(24));
      }
    }
  }
}

/** Prompt SÍ/NO de guardado de replay: arte del original (w_replay_q). */
function drawReplayPrompt(ui: UI): void {
  const { ctx } = ui;
  const game = ui.duelGame ?? Game.Yugi;
  const art = getImage(ui, game, 'fx/replay/replay_s/w_replay_q.png');
  if (art) {
    ctx.drawImage(art, SX(207), SY(384), SX(386), SY(88));
    return;
  }
  // Fallback si falta el arte (mismo layout que DuelActivity).
  drawRect(ctx, SX(207), SY(384), SX(386), SY(88), 'rgba(10,6,2,0.92)', true);
  drawRect(ctx, SX(207), SY(384), SX(386), SY(88), '#d4af37', false, 3);
  centerText(ctx, '¿Guardar replay?', SX(400), SY(410), '#ffd700', SS(14), true);
}

function renderDuel(ui: UI, duel: DuelState): void {
  // T28/T30: el render YA NO cierra ventanas ajenas al humano — las responde
  // respond_window en el tick de IA (main.ts aiLoop), igual que en el original.
  const { ctx } = ui;
  const playerGame = ui.duelGame ?? duel.turnPlayer;
  const players = [...duel.players.values()];
  const me = duel.players.get(playerGame) ?? players[0];
  const opp = players.find((p) => p !== me) ?? players[0];
  const oppGame = opp?.game ?? playerGame;
  const ownTurn = duel.turnPlayer === playerGame;
  const rivalCards = Math.min(opp?.hand.length ?? 0, 12);
  const ownCards = Math.min(me?.hand.length ?? 0, 12);
  const deal = dealView(ui, performance.now(), rivalCards, ownCards);

  // Fondos originales full-bleed: panel + campo con sx/sy.
  const detail = getImage(ui, playerGame, 'chrome/detail.png');
  if (detail) ctx.drawImage(detail, 0, 0, SX(230), SURFACE_HEIGHT);
  else { drawRect(ctx, 0, 0, SX(230), SURFACE_HEIGHT, '#181008', true); drawRect(ctx, 0, 0, SX(230), SURFACE_HEIGHT, '#d4af37', false, 2); }
  const field = getImage(ui, playerGame, FIELD_ART[duel.fieldCard ?? 0] ?? 'chrome/field_fie_normal.png');
  if (field) ctx.drawImage(field, SX(230), 0, SURFACE_WIDTH - SX(230), SURFACE_HEIGHT);
  else {
    drawRect(ctx, SX(230), 0, SURFACE_WIDTH - SX(230), SURFACE_HEIGHT, '#8b6b4f', true);
    ctx.strokeStyle = '#5a4a3a';
    ctx.lineWidth = 2;
    ctx.beginPath();
    for (let x = SX(230); x < SURFACE_WIDTH; x += 40) { ctx.moveTo(x, 0); ctx.lineTo(x, SURFACE_HEIGHT); }
    ctx.stroke();
  }

  // LP: canisters + cristal. El original carga UN solo lp_123 / lp_crystal
  // por juego (DuelActivity.kt:1314-1319, LifeViews.kt:98-116) y lo usa en
  // AMBAS barras. Usar oppGame aquí pintaba los dígitos de Kaiba en el juego
  // de Yugi; el rival aporta el VALOR de LP, no el estilo del glifo.
  drawCrystal(ui, playerGame, opp?.lp ?? 4000, CRYSTAL_OPP);
  drawCrystal(ui, playerGame, me.lp, CRYSTAL_ME);
  drawLp(ui, playerGame, opp?.lp ?? 4000, LP_TOP_OPP);
  drawLp(ui, playerGame, me.lp, LP_TOP_ME);
  // T31: LP roll sobre los cristales (z 22).
  drawFx(ui, duel, 22, 30);

  // Fases + banner. El original muestra el banner de fase solo PHASE_BANNER_MS
  // (1500ms, PhaseBannerPresenter.kt:37) y luego lo desvanece; antes quedaba
  // pegado en el centro del campo para siempre.
  drawPhaseSpine(ui, playerGame, duel.phase, duel.turnPlayer);
  if (duel.phase !== ui.lastDuelPhase) {
    ui.lastDuelPhase = duel.phase;
    ui.phaseBannerAt = performance.now();
  }
  const bannerAlpha = Math.max(0, 1 - (performance.now() - ui.phaseBannerAt) / 1500);
  drawPhaseBanner(ui, playerGame, duel.phase, ownTurn, bannerAlpha);
  // T31: banners de fase/turno tras el spine (z 19..21).
  drawFx(ui, duel, 19, 22);
  drawTurnBanner(ui);

  // Hint contextual: enseña a avanzar de fase y a colocar cartas (UX del port).
  if (!duel.window && !ui.cardPopup && ownTurn && duelResult(duel) === 'ongoing') {
    let hint = '';
    if (duel.phase === 'Draw' || duel.phase === 'Standby') {
      hint = 'Tu turno: tocá la píldora de fase o "FIN DE TURNO" para avanzar a Main';
    } else if (duel.phase === 'Main1' || duel.phase === 'Main2') {
      hint = 'Main Phase: tocá una carta de tu mano → "Invocar" o "Set"';
    }
    if (hint) drawText(ctx, hint, SX(240), SY(20), '#ffe9a8', SS(12));
  }

  // Mano rival (dorsos cortados arriba, mitad inferior visible).
  const oppBack = getImage(ui, oppGame, 'cards/back.png');
  const drawOppBack = (r: { x: number; y: number; w: number; h: number }): void => {
    ctx.save();
    ctx.beginPath();
    ctx.rect(r.x, r.y, r.w, r.h);
    ctx.clip();
    if (oppBack) {
      const h = r.w * oppBack.naturalHeight / oppBack.naturalWidth;
      ctx.drawImage(oppBack, r.x, r.y + r.h - h, r.w, h);
    } else {
      drawRect(ctx, r.x, r.y, r.w, r.h, '#2b2b4a', true);
    }
    ctx.restore();
  };
  const oppLanded = deal ? Math.min(deal.oppLanded, rivalCards) : rivalCards;
  for (let i = 0; i < oppLanded; i++) drawOppBack(oppHandRect(i));
  // Reparto: la carta en vuelo cae desde arriba (DuelView.kt:475-479).
  if (deal && deal.oppFlight >= 0 && deal.oppLanded < rivalCards) {
    const r = oppHandRect(deal.oppLanded);
    const lift = (1 - deal.oppFlight) * (r.h + SS(40));
    drawOppBack({ ...r, y: r.y - lift });
  }

  // Pilas diagonales con conteos.
  drawPile(ui, playerGame, PILE_OPP_DECK, 'deck', true, opp?.deck.length ?? 0);
  drawPile(ui, playerGame, PILE_OPP_GY, 'grave', true, opp?.grave.length ?? 0);
  drawPile(ui, playerGame, PILE_MY_DECK, 'deck', false, me.deck.length);
  drawPile(ui, playerGame, PILE_MY_GY, 'grave', false, me.grave.length);

  // Zonas: fila rival primero.
  const rows: { player: number; monsterRow: boolean; list: CardInstance[] }[] = [
    { player: 1, monsterRow: false, list: opp.st },
    { player: 1, monsterRow: true, list: opp.field },
    { player: 0, monsterRow: true, list: me.field },
    { player: 0, monsterRow: false, list: me.st },
  ];
  for (const row of rows) {
    const ownerGame = row.player === 1 ? oppGame : playerGame;
    for (let zone = 0; zone < 5; zone++) {
      const card = row.list[zone];
      if (!card) continue;
      const slot = zoneRect(row.player, zone, row.monsterRow);
      const rotated = card.position === 'defense';
      const selected = row.player === 0 && ui.selectedCardId === card.id;
      // Face-down monsters show ATK/DEF to their owner only (zone flags in the exe).
      const withStats = row.monsterRow && (card.faceUp || row.player === 0);
      drawMiniCard(ui, ownerGame, card.id, slot, card.faceUp, rotated, selected, row.monsterRow ? withStats : card.faceUp);
      // affect.txt: las S/T boca arriba de tipo Equip/Continuous/Field
      // muestran un icono que late con la tabla coseno del original.
      if (!row.monsterRow && card.faceUp) {
        const def = lookupCardLocal(card.id);
        const icon = def ? affectIcon(def.subtype) : null;
        if (icon) {
          const img = fxImage(ui, ownerGame, icon);
          if (img) {
            ctx.save();
            ctx.globalAlpha = affectAlpha(performance.now());
            ctx.drawImage(img, slot.x + slot.w / 2 - SS(25), slot.y + slot.h / 2 - SS(25), SS(50), SS(50));
            ctx.restore();
          }
        }
      }
      if (withStats) {
        // T34: stats efectivos en campo (base + terreno + equip + temp),
        // vía el accessor compartido con el motor — no el catálogo crudo.
        // El guard de existencia preserva el viejo comportamiento para ids
        // desconocidos del catálogo (sin dibujar).
        const stats = lookupCardLocal(card.id);
        // Igual que los LP: el original usa la fuente del juego seleccionado
        // para TODOS los stats en campo (ChromeArt carga una sola fuente).
        if (stats) drawStats(ui, playerGame, slot, cardAtk(duel, card), cardDef(duel, card));
      }
      // Reference `_render_battle` (FUN_0040ced0): on the turn player's side every monster that can
      // still attack carries atk_icon at its zone centre, native size, alpha 0xa0; the rival's
      // swords are turned 180 degrees (rotation p << 8 of 512 units).
      const attacking = ui.fx.battlingZone;
      if (row.monsterRow && row.player === duel.turnPlayer && duel.phase === 'Battle'
          && !(attacking && attacking.side === row.player && attacking.zone === zone)
          && canAttackNow(duel, card)) {
        const sword = fxImage(ui, playerGame, 'effect/atk_icon.png');
        if (sword) {
          ctx.save();
          ctx.globalAlpha = 0xa0 / 256;
          ctx.translate(slot.x + slot.w / 2, slot.y + slot.h / 2);
          if (row.player === 1) ctx.rotate(Math.PI);
          ctx.drawImage(sword, -SS(35) / 2, -SS(71) / 2, SS(35), SS(71));
          ctx.restore();
        }
      }
    }
  }
  // T31: batalla/destrucción/invocación/cut-in sobre las zonas (z < 19).
  drawFx(ui, duel, -Infinity, 19);

  // Detalle del panel (selección / inspeccionada).
  const inspected = ui.inspectedId ?? ui.selectedCardId;
  drawDetailPanel(ui, playerGame, inspected, ui.inspectedOwner);

  // Mano propia: fila inferior centrada, levantada al seleccionar. Con ids
  // repetidos se levanta UNA sola: la del índice seleccionado si sigue siendo
  // válido, si no la primera coincidencia.
  const count = me.hand.length;
  const indexed = ui.selectedHandIndex !== null && me.hand[ui.selectedHandIndex]?.id === ui.selectedCardId;
  let lifted = false;
  me.hand.forEach((c, i) => {
    const r = handRect(i, count);
    const selected = ui.selectedCardId === c.id && (indexed ? i === ui.selectedHandIndex : !lifted);
    if (selected) lifted = true;
    let y = selected ? r.y - SS(HAND_LIFT) : r.y;
    // Reparto: las cartas esperan ocultas y la que va en vuelo sube desde abajo
    // (DuelActivity.kt:421-434).
    if (deal) {
      if (i >= deal.ownLanded) {
        if (i !== deal.ownLanded || deal.ownFlight < 0) return;
        // La mano está recortada por el borde inferior: el vuelo debe cubrir
        // sólo lo que falta para que la carta entre, no su altura completa
        // (si no, aparece de golpe en los últimos 80ms como en Android SIN
        // recorte; acá el canvas sí recorta la fila).
        y = r.y + (1 - deal.ownFlight) * (SURFACE_HEIGHT - r.y);
      }
    }
    drawCardImage(ui, playerGame, c.id, r.x, y, r.w, r.h, true, selected, ui.hoveredCardId === c.id);
    if (selected) { ctx.strokeStyle = HAND_RAIL; ctx.lineWidth = 3; ctx.strokeRect(r.x, y, r.w, r.h); }
  });

  // Controles de fin de turno (inferencia documentada del original).
  const ec = slotRect(END_CONTROLS);
  drawRect(ctx, ec.x, ec.y, ec.w, ec.h, 'rgba(18,10,4,0.85)', true);
  drawRect(ctx, ec.x, ec.y, ec.w, ec.h, '#d4af37', false, 2);
  centerText(ctx, 'FIN DE TURNO', ec.x + ec.w / 2, ec.y + ec.h / 2 + SS(5), '#ffd700', SS(13), true);

  // Última acción sobre el borde superior de la mano.
  const last = duel.log[duel.log.length - 1];
  if (last) {
    ctx.fillStyle = 'rgba(0,0,0,0.65)';
    ctx.fillRect(SX(230), SY(505), SX(560), SS(18));
    drawText(ctx, last.slice(0, 92), SX(233), SY(518), '#eee', SS(10));
  }

  // Popup de acciones del humano (T38): sobre el tablero, bajo el prompt de
  // ventana (T30) y nunca con una ventana abierta.
  if (ui.cardPopup && !duel.window && duelResult(duel) === 'ongoing') {
    drawCardPopup(ui, ui.cardPopup);
  }
  if (ui.graveViewer && duelResult(duel) === 'ongoing') {
    drawGraveViewer(ui);
  }
  if ((ui.tributeConfirm || ui.tributePick) && duelResult(duel) === 'ongoing') {
    drawTributeFlow(ui);
  }
  if (ui.fusionPick && duelResult(duel) === 'ongoing') drawFusionPick(ui);
  // Selector de tributos de ritual (RitualPickPresenter), sobre el popup.
  if (ui.ritualPick && !duel.window && duelResult(duel) === 'ongoing') {
    drawRitualPick(ui);
  }
  if (ui.revivePick && (ui.revivePick.mode === 'selfTrigger' || !duel.window)
      && duelResult(duel) === 'ongoing') {
    drawRevivePick(ui);
  }
  if (ui.offerPick && !duel.window && duelResult(duel) === 'ongoing') {
    drawOfferPick(ui);
  }
  if (ui.optionPick && !duel.window && duelResult(duel) === 'ongoing') {
    drawOptionPick(ui);
  }

  // Coin toss effect (the exe's coin effect), above the field and under the result message.
  drawCoin(ui, ui.duelGame ?? duel.turnPlayer);

  // Player-facing notice (coin result): a centred message box for NOTICE_MS.
  if (ui.notice) {
    if (performance.now() - ui.notice.at > NOTICE_MS) ui.notice = null;
    else {
      drawRect(ctx, SX(200), SY(250), SX(400), SY(100), 'rgba(26,26,58,0.95)', true);
      drawRect(ctx, SX(200), SY(250), SX(400), SY(100), '#d4af37', false, 3);
      centerText(ctx, ui.notice.text, SX(400), SY(306), '#ffd700', SS(20), true);
    }
  }

  // Prompt de ventana del humano (T30): encima del tablero, bajo el overlay
  // de resultado. Las líneas "window open/activate/decline" ya las escribe el
  // motor en duel.log (T23): este prompt no duplica el registro.
  if (duelResult(duel) === 'ongoing' && duel.window && ui.duelGame !== null && duel.window.owner === ui.duelGame) {
    const w = duel.window;
    // DuelActivity.showWindowPopup: la ventana de invocación pregunta SÍ/NO
    // una sola vez antes de mostrar la lista de trampas.
    if (w.kind === 'summon' && ui.duelGame !== null && ui.summonPromptFor !== duel.window
        && ui.summonPromptDoneFor !== duel.window) {
      ui.summonPromptFor = duel.window;
    }
    if (!w) ui.summonPromptDoneFor = null;
    drawWindowPrompt(ui, duel, ui.duelGame);
    if (ui.boostPick) drawBoostPick(ui);
    if (ui.twoProngedPick) drawTwoProngedPick(ui);
    if (ui.selfTargetPick) drawSelfTargetPick(ui);
  }
  // La ventana de flip pertenece al dueño del monstruo volteado (aquí el rival),
  // así que su selector se dibuja aunque no se muestre el prompt del humano.
  if (ui.flipPick && duelResult(duel) === 'ongoing') drawFlipPick(ui);
  if (ui.handPick && duelResult(duel) === 'ongoing') drawHandPick(ui);

  // Secuencia de victoria del original: LETTERING 4.67s → REPLAY (espera
  // SÍ/NO) → BURST/PRIZE/WIPE/VICTORY/VANISH. Armada al terminar el duelo.
  const result = duelResult(duel);
  if (result !== 'ongoing') {
    const now = performance.now();
    if (!ui.victory) ui.victory = { startAt: now, replayAt: null, answered: false };
    const vf = victoryFrame(
      ui.victory.answered && ui.victory.replayAt !== null
        ? now - ui.victory.replayAt
        : now - ui.victory.startAt,
      ui.victory.answered,
    );
    drawVictorySequence(ui, result, vf);
    if (vf.phase === VictoryPhase.REPLAY) drawReplayPrompt(ui);
    // El original regresa al menú solo al terminar (fase DONE), sin prompt.
    if (vf.phase === VictoryPhase.DONE) leaveDuelToMenu(ui);
  }

  // Resultado (texto accesible) — se oculta mientras corre la secuencia nativa.
  const victoryRunning = result !== 'ongoing' && ui.victory !== null;
  if (result !== 'ongoing' && !victoryRunning) {
    const winner = result === 'draw' ? 'EMPATE' : result === playerGame ? '¡GANÁS!' : 'PIERDES';
    drawRect(ctx, SX(200), SY(200), SX(400), SY(200), 'rgba(26,26,58,0.95)', true);
    drawRect(ctx, SX(200), SY(200), SX(400), SY(200), '#d4af37', false, 3);
    centerText(ctx, 'RESULTADO', SX(400), SY(240), '#ffd700', SS(24), true);
    centerText(ctx, winner, SX(400), SY(280), result === 'draw' ? '#d4af37' : result === playerGame ? '#0f0' : '#f66', SS(32), true);
    drawRect(ctx, SX(250), SY(330), SX(300), SY(44), '#3a2a1a', true);
    drawRect(ctx, SX(250), SY(330), SX(300), SY(44), '#d4af37', false, 2);
    centerText(ctx, 'ESPACIO para volver al menú', SX(400), SY(360), '#d4af37', SS(14));
  }
  // T31: secuencia de victoria sobre el overlay de resultado (z >= 30).
  drawFx(ui, duel, 30, Infinity);

  // Barrido de escena del original (0x525bf0) del janken al tablero, sobre todo.
  const blindsMs = performance.now() - ui.blindsAt;
  if (ui.blindsAt > 0 && blindsMs < SCENE_WIPE_TICKS * 33) drawSceneWipe(ctx, blindsMs);
  // Beat "COMENZAR DUELO" (DuelStartOverlay): oscurece y muestra el lettering
  // con zoom 1.4→1.0 tras el blinds, medido desde el mismo blindsAt.
  if (ui.blindsAt > 0 && blindsMs < 2650) {
    const dim = duelStartDim(blindsMs);
    if (dim > 0) {
      ctx.fillStyle = `rgba(0,0,0,${dim.toFixed(3)})`;
      ctx.fillRect(0, 0, SURFACE_WIDTH, SURFACE_HEIGHT);
    }
    const alpha = duelStartAlpha(blindsMs);
    const lettering = getImage(ui, playerGame, 'fx/effect/duel_start_s.png');
    if (alpha > 0 && lettering) {
      const scale = duelStartScale(blindsMs);
      const w = SS(486) * scale, h = SS(115) * scale;
      ctx.save();
      ctx.globalAlpha = alpha;
      ctx.drawImage(lettering, SX(400) - w / 2, SY(300) - h / 2, w, h);
      ctx.restore();
    }
  }
  drawDuelCursor(ui, duel);
}

/**
 * El cursor del duelo es arte del original (cursor_s.txt), no CSS: el globo
 * "¡Ataque!" de 06-04-17 t=71.0 es cursor_?_atk (攻撃, hotspot 7/30), y los
 * demás estados (summon/set/act/flip/fusion/...) se eligen con las MISMAS
 * filas que cardActions() calcula para el popup. Base cursor01, hotspot 7/14.
 */
function drawDuelCursor(ui: UI, duel: DuelState): void {
  const human = ui.duelGame ?? duel.turnPlayer;
  const attacking = ui.selectedCardId !== null && duel.phase === 'Battle'
    && duelResult(duel) === 'ongoing';
  let actions: { type: string }[] = [];
  let faceUp = true;
  let position: 'attack' | 'defense' = 'attack';
  if (!attacking && duelResult(duel) === 'ongoing' && duel.turnPlayer === human
      && (duel.phase === 'Main1' || duel.phase === 'Main2')) {
    const p = duel.players.get(human);
    const hid = ui.hoveredCardId ?? ui.inspectedId;
    let ctx: CardPopupContext | null = null;
    if (p && hid !== null) {
      if (p.hand.some((c) => c.id === hid)) ctx = { kind: 'hand', cardId: hid };
      else if (ui.inspectedZone === 'field') {
        const zone = p.field.findIndex((c) => c.id === hid);
        if (zone >= 0) {
          ctx = { kind: 'field', zone };
          faceUp = p.field[zone].faceUp;
          position = p.field[zone].position;
        }
      } else if (ui.inspectedZone === 'st') {
        const zone = p.st.findIndex((c) => c.id === hid);
        if (zone >= 0) ctx = { kind: 'setST', zone };
      }
    }
    if (ctx) actions = cardActions(duel, human, ctx).map((r) => r.action);
  }
  const cur = duelCursorFor({ attacking, actions, faceUp, position });
  if (ui.pointerX === null || ui.pointerY === null) {
    ui.canvas.style.cursor = '';
    return;
  }
  const img = fxImage(ui, human, cur.asset);
  if (!img) {
    ui.canvas.style.cursor = '';
    return;
  }
  ui.canvas.style.cursor = 'none';
  ui.ctx.drawImage(img, ui.pointerX - SS(cur.hx), ui.pointerY - SS(cur.hy), SS(cur.w), SS(cur.h));
}

// --- Interacción ------------------------------------------------------------

export function handleHover(ui: UI, x: number, y: number): void {
  ui.pointerX = x;
  ui.pointerY = y;
  if (ui.screen === 'select') {
    ui.hoveredGame = null;
    ui.hoveredDuelar = inRect(x, y, SX(TITLE_DUELAR.x), SY(TITLE_DUELAR.y), SS(TITLE_DUELAR.w), SS(TITLE_DUELAR.h));
    for (const g of TITLE_GAMES) {
      if (inRect(x, y, SX(TITLE_BTN.x), SY(g.y), SS(TITLE_BTN.w), SS(TITLE_BTN.h))) {
        ui.hoveredGame = g.id;
        return;
      }
    }
    return;
  }
  // RPS (RpsActivity.kt:359-372): el tile bajo el cursor se ilumina con `_2`
  // y el carrusel baja a HELD=15px/s mientras se mantiene el hover.
  if (ui.screen === 'rps' && ui.rpsPhase === 'choose') {
    const vy = y / 1.2; // SY inverso
    let held = -1;
    if (vy >= 360 && vy <= 560) {
      const s = Math.floor((x / 1.6 + ui.rpsCarousel.shift) / 200);
      if (s >= -1 && s < 5) held = s;
    }
    if (held !== ui.rpsHeldSlot) {
      ui.rpsHeldSlot = held;
      ui.rpsCarousel.hold(held >= 0);
    }
    return;
  }
  // Previa del panel de detalle al hover sobre mano y zonas.
  const duel = ui.duel;
  if (!duel) return;
  // T30: con una ventana abierta el hover no cambia resaltado ni inspección
  // (evita feedback contradictorio mientras el prompt pide una respuesta).
  if (duel.window) return;
  const playerGame = ui.duelGame ?? duel.turnPlayer;
  const me = duel.players.get(playerGame)!;
  const opp = [...duel.players.values()].find((p) => p !== me)!;
  const deal = dealView(ui, performance.now(), Math.min(opp.hand.length, 12), Math.min(me.hand.length, 12));
  const count = me.hand.length;
  for (let i = 0; i < count; i++) {
    if (deal && i >= deal.ownLanded) continue;
    const r = handRect(i, count);
    if (inRect(x, y, r.x, r.y - SS(HAND_LIFT), r.w, r.h + SS(HAND_LIFT))) {
      ui.inspectedId = me.hand[i].id;
      ui.inspectedOwner = playerGame;
      ui.inspectedZone = 'hand';
      ui.hoveredCardId = me.hand[i].id;
      return;
    }
  }
  const rows: { list: { id: number; position: string }[]; monsterRow: boolean; player: number; owner: Game }[] = [
    { list: opp.st, monsterRow: false, player: 1, owner: opp.game },
    { list: opp.field, monsterRow: true, player: 1, owner: opp.game },
    { list: me.field, monsterRow: true, player: 0, owner: playerGame },
    { list: me.st, monsterRow: false, player: 0, owner: playerGame },
  ];
  for (const row of rows) {
    for (let zone = 0; zone < 5; zone++) {
      const card = row.list[zone];
      if (!card) continue;
      const slot = zoneRect(row.player, zone, row.monsterRow);
      if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
        ui.inspectedId = card.id;
        ui.inspectedOwner = row.owner;
        ui.inspectedZone = row.monsterRow ? 'field' : 'st';
        return;
      }
    }
  }
}

// Hit-test de una fila del bloque de menú: devuelve la fila o -1.
function menuRowAt(ui: UI, x: number, y: number, submenu: boolean): number {
  const game = ui.menuGame ?? Game.Yugi;
  const key = gameKey(game);
  const blockRel = submenu
    ? (key === 'joey' ? 'chrome/menu_duel_joey.png' : 'chrome/menu_duel.png')
    : 'chrome/menu_main.png';
  const block = getImage(ui, game, blockRel);
  const origin = submenu ? (DUEL_ORIGINS[key] ?? DUEL_ORIGINS.yugi) : (MENU_ORIGINS[key] ?? MENU_ORIGINS.yugi);
  const rows = menuRowsFor(key, submenu);
  if (block) {
    // Mismo cap que el render: ancho×sx, alto con tope al fondo.
    const place = menuBlockPlacement(block, origin);
    const { w: W, h: H, x: bx, y: by } = place;
    if (!inRect(x, y, bx, by, W, H)) return -1;
    for (let i = 0; i < rows.length; i++) {
      if (inRect(x, y, bx, by + rows[i].top * H, W, (rows[i].bottom - rows[i].top) * H)) {
        return i;
      }
    }
    return -1;
  }
  // Fallback de botones de texto.
  const bx = SX(origin.x);
  const by = SY(origin.y);
  for (let i = 0; i < rows.length; i++) {
    if (inRect(x, y, bx, by + i * 52 * SC_Y, SS(240), SS(48))) return i;
  }
  return -1;
}

function pressRow(ui: UI, submenu: boolean, row: number, fire: () => void): void {
  ui.pressGlow = { submenu, row, until: performance.now() + 140 };
  setTimeout(fire, 150);
}

const SOON_TEXT: Record<string, string> = {
  'Torneo': 'El modo Torneo aún no está implementado en este port: falta el llavero de torneo.',
  'Modo Repetición': 'El modo Repetición aún no está implementado en este port: falta la grabación y reproducción de duelos.',
  'Tutorial': 'El modo Tutorial aún no está implementado en este port: falta el guion de tutorial del original.',
  'Construcción de Deck': 'El constructor de deck aún no está implementado en este port web.',
  'Lista de Cartas': 'La lista de cartas aún no está implementada en este port web.',
  'Opciones': 'Las opciones aún no están implementadas en este port web.',
};

export function handleClick(ui: UI, x: number, y: number): void {
  // Prompt de replay de la secuencia de victoria (fase REPLAY del original).
  if (ui.screen === 'duel' && ui.victory && !ui.victory.answered
      && performance.now() - ui.victory.startAt >= VictoryFxTimeline.LETTERING_MS) {
    if (inRect(x, y, SX(314), SY(440), SS(75), SS(19))) {
      ui.victory.answered = true;
      ui.victory.replayAt = performance.now();
      if (ui.duel && ui.duelGame !== null) {
        // SÍ: el original abre una ventana para escribir el nombre del replay.
        const typed = typeof prompt === 'function' ? prompt('Nombre del replay:', '') : '';
        if (typed !== null && typed.trim() !== '') {
          saveNamedReplay(ui, typed.trim());
        }
        ui.replayAutoSaved = true; // ya se guardó (o se canceló) por esta respuesta
      }
      return;
    }
    if (inRect(x, y, SX(409), SY(440), SS(77), SS(19))) {
      ui.victory.answered = true;
      ui.victory.replayAt = performance.now();
      ui.replayAutoSaved = true; // NO guardar
      return;
    }
  }
  if (ui.screen === 'start') {
    advanceStartLine(ui);
    return;
  }
  if (ui.screen === 'replay') {
    handleReplayClick(ui, x, y);
    return;
  }
  if (ui.screen === 'tutorial' && ui.tutorial) {
    const consumed = handleTutorialClick(ui.tutorial, x, y);
    // Clic en un item ya seleccionado = confirmar (arranca el guion o sale con END).
    if (consumed && !ui.tutorial.play && !confirmTutorialSelection(ui.tutorial)) {
      ui.screen = 'duelSub';
      ui.tutorial = null;
    }
    return;
  }
  if (ui.screen === 'select') {
    if (ui.soonMsg) { ui.soonMsg = null; return; }
    for (const g of TITLE_GAMES) {
      if (inRect(x, y, SX(TITLE_BTN.x), SY(g.y), SS(TITLE_BTN.w), SS(TITLE_BTN.h))) {
        ui.selectedGame = g.id;
        return;
      }
    }
    if (ui.selectedGame !== null && inRect(x, y, SX(TITLE_DUELAR.x), SY(TITLE_DUELAR.y), SS(TITLE_DUELAR.w), SS(TITLE_DUELAR.h))) {
      // ENTRAR → menú del juego (no directo al duelo).
      ui.menuGame = ui.selectedGame;
      ui.screen = 'menu';
      ui.soonMsg = null;
      return;
    }
    // Botones de utilidad de la esquina.
    if (inRect(x, y, SELECT_TOOLS[0].x, SELECT_TOOLS[0].y, SELECT_TOOLS[0].w, SELECT_TOOLS[0].h)) {
      ui.menuGame = ui.selectedGame ?? ui.menuGame ?? Game.Yugi;
      ui.screen = 'options';
      return;
    }
    if (inRect(x, y, SELECT_TOOLS[1].x, SELECT_TOOLS[1].y, SELECT_TOOLS[1].w, SELECT_TOOLS[1].h)) {
      ui.audio.setMuted(!ui.audio.muted);
      return;
    }
    if (inRect(x, y, SELECT_TOOLS[2].x, SELECT_TOOLS[2].y, SELECT_TOOLS[2].w, SELECT_TOOLS[2].h)) {
      ui.soonMsg = 'Sincronización en la nube: pendiente (T5 de reference-adoption).';
      return;
    }
    return;
  }

  if (ui.screen === 'menu' || ui.screen === 'duelSub') {
    const submenu = ui.screen === 'duelSub';
    if (ui.soonMsg) { ui.soonMsg = null; return; }
    const row = menuRowAt(ui, x, y, submenu);
    if (row < 0) return;
    if (!submenu) {
      pressRow(ui, false, row, () => {
        if (row === 0) { ui.screen = 'duelSub'; }
        else if (row === 1) {
          ui.screen = 'deck';
        }
        else if (row === 2) {
          ui.collPage = 0;
          ui.screen = 'collection';
        }
        else if (row === 3) { ui.screen = 'options'; }
        else if (row === 4) { ui.screen = 'select'; ui.menuGame = null; }
      });
    } else {
      const labels = DUEL_ENTRIES[gameKey(ui.menuGame ?? Game.Yugi)] ?? DUEL_ENTRIES.yugi;
      pressRow(ui, true, row, () => {
        const label = labels[row];
        if (label === 'Duelo Individual') {
          // T33: el discurso del rival precede al RPS, como en el original.
          preloadStartAssets(ui, ui.menuGame ?? Game.Yugi);
          ui.start = createStartScene(ui.menuGame ?? Game.Yugi, performance.now(), (n) => drawMod(n));
          ui.screen = 'start';
        } else if (label === 'Torneo') {
          ui.tournamentOpponents = [];
          ui.tournamentRound = 0;
          ui.tournamentWins = 0;
          ui.tournamentActive = false;
          ui.screen = 'tournament';
        } else if (label === 'Modo Repetición') {
          openReplayViewer(ui);
        } else if (label === 'Duelo LAN entre 2 jugadores') {
          openLanLobby(ui);
        } else if (label === 'Tutorial') {
          ui.tutorial = newTutorialState(ui.menuGame ?? Game.Yugi);
          ui.duelGame = ui.menuGame ?? Game.Yugi; // perspectiva del tablero de fondo
          ui.screen = 'tutorial';
        } else {
          ui.soonMsg = SOON_TEXT[label] ?? 'Próximamente';
        }
      });
    }
    return;
  }

  if (ui.screen === 'lan') {
    handleLanClick(ui, x, y);
    return;
  }

  if (ui.screen === 'rps') {
    // pickHold/reveal son animaciones del original: el centro aún no acepta tap.
    if (ui.rpsPhase === 'done' || ui.rpsPhase === 'pickHold' || ui.rpsPhase === 'reveal') return;
    if (ui.rpsPhase === 'turn' && ui.rpsHumanWins) {
      // El ganador elige primero/segundo (RpsPresenter.startingPlayer).
      const firstRect = FIRST_CHOICE, secondRect = SECOND_CHOICE;
      if (inRect(x, y, SX(firstRect.left), SY(firstRect.top), SX(firstRect.right - firstRect.left), SY(firstRect.bottom - firstRect.top))) {
        ui.rpsChoiceFirst = true; ui.rpsPhase = 'done'; ui.rpsAt = performance.now(); ui.rpsAutoAt = 0; return;
      }
      if (inRect(x, y, SX(secondRect.left), SY(secondRect.top), SX(secondRect.right - secondRect.left), SY(secondRect.bottom - secondRect.top))) {
        ui.rpsChoiceFirst = false; ui.rpsPhase = 'done'; ui.rpsAt = performance.now(); ui.rpsAutoAt = 0; return;
      }
      return;
    }
    if (ui.rpsPhase === 'choose') {
      // Fila de manos abajo (y 360..560): el tile tocado da la mano del carrusel.
      const vy = y / 1.2; // SY inverso
      if (vy >= 360 && vy <= 560) {
        const shift = ui.rpsCarousel.shift;
        for (let s = -1; s < 5; s++) {
          const tx = SX(s * 200 - shift);
          if (x >= tx && x <= tx + SX(200)) {
            const hand = ui.rpsCarousel.handAt(s);
            const idx = handIndex(hand);
            playRps(ui, idx);
            return;
          }
        }
      }
    }
    return;
  }

  if (ui.screen === 'options') {
    const game = ui.menuGame!;
    const options = loadOptions();
    const opt = options[gameKey(game)];
    if (inRect(x, y, SX(290), SY(290), SS(60), SS(44))) {
      opt.level = Math.max(1, opt.level - 1);
      saveOptions(options);
      return;
    }
    if (inRect(x, y, SX(450), SY(290), SS(60), SS(44))) {
      opt.level = Math.min(9, opt.level + 1);
      saveOptions(options);
      return;
    }
    if (inRect(x, y, SX(290), SY(380), SS(220), SS(40))) {
      opt.fullDeck = !opt.fullDeck;
      saveOptions(options);
      return;
    }
    if (inRect(x, y, SX(560), SY(380), SS(180), SS(40))) {
      saveOriginalAspect(!loadOriginalAspect());
      applyAspectMode(ui);
      return;
    }
    if (inRect(x, y, SX(250), SY(495), SS(300), SS(42))) {

      ui.screen = 'menu';
      return;
    }
    return;
  }

  if (ui.screen === 'deck') {
    handleDeckClick(ui, x, y);
    return;
  }

  if (ui.screen === 'collection') {
    if (ui.collBig !== null) {
      ui.collBig = null; // cualquier clic cierra la vista ampliada
      return;
    }
    const all = allCards();
    const perPage = 12;
    const pages = Math.max(1, Math.ceil(all.length / perPage));
    const pageCards = all.slice(ui.collPage * perPage, ui.collPage * perPage + perPage);
    for (let i = 0; i < pageCards.length; i++) {
      const col = i % 2, row = Math.floor(i / 2);
      const rx = SX(84 + col * 330), ry = SY(100 + row * 72);
      if (inRect(x, y, rx, ry, SS(36), SS(52))) {
        ui.collBig = pageCards[i].id;
        ui.newCards.delete(pageCards[i].id);
        return;
      }
    }
    if (inRect(x, y, SX(200), SY(532), SS(110), SS(38))) {
      ui.collPage = Math.max(0, ui.collPage - 1);
      return;
    }
    if (inRect(x, y, SX(490), SY(532), SS(110), SS(38))) {
      ui.collPage = Math.min(pages - 1, ui.collPage + 1);
      return;
    }
    // Volver con un clic fuera de las flechas sobre el fondo.
    ui.screen = 'menu';
    return;
  }

  if (ui.screen === 'tournament') {
    const game = ui.menuGame ?? Game.Yugi;
    // INICIAR torneo: 4 oponentes de juegos distintos.
    if (inRect(x, y, SX(240), SY(400), SS(140), SS(40))) {
      const opps = game === Game.Yugi ? [Game.Kaiba, Game.Joey, Game.Kaiba, Game.Joey]
        : game === Game.Kaiba ? [Game.Yugi, Game.Joey, Game.Yugi, Game.Joey]
        : [Game.Yugi, Game.Kaiba, Game.Yugi, Game.Kaiba];
      ui.tournamentOpponents = opps;
      ui.tournamentRound = 0;
      ui.tournamentWins = 0;
      ui.tournamentActive = true;
      // Iniciar primer duelo directamente (sin RPS).
      const opp = opps[0];
      ui.duelGame = game;
      ui.duel = newDuel(game, opp, game, null, freshDuelSeed(ui));
      resetDuelFx(ui);
      ui.blindsAt = performance.now();
      ui.dealSounded = 0;
      ui.selectedCardId = null;
      ui.cardPopup = null;
      ui.screen = 'duel';
      return;
    }
    // VOLVER.
    if (inRect(x, y, SX(400), SY(400), SS(140), SS(40))) {
      ui.screen = 'menu';
      return;
    }
    return;
  }

  const duel = ui.duel!;
  if (duelResult(duel) !== 'ongoing') {
    const result = duelResult(duel);
    const humanWon = result === (ui.duelGame ?? duel.turnPlayer);
    if (ui.tournamentActive) {
      if (humanWon) {
        ui.tournamentWins++;
        ui.tournamentRound++;
        if (ui.tournamentRound >= ui.tournamentOpponents.length) {
          ui.tournamentActive = false;
          ui.screen = 'tournament';
        } else {
          // Siguiente ronda: duelo directo (sin RPS).
          const game = ui.menuGame ?? Game.Yugi;
          const opp = ui.tournamentOpponents[ui.tournamentRound] as Game;
          ui.duelGame = game;
          ui.duel = newDuel(game, opp, game, null, freshDuelSeed(ui));
          resetDuelFx(ui);
          ui.blindsAt = performance.now();
          ui.dealSounded = 0;
          ui.selectedCardId = null;
          ui.screen = 'duel';
        }
      } else {
        ui.tournamentActive = false;
        ui.screen = 'tournament';
      }
    } else {
      ui.screen = ui.menuGame !== null ? 'menu' : 'select';
    }
    ui.duel = null;
    ui.duelGame = null;
    ui.selectedCardId = null;
    ui.cardPopup = null;
    return;
  }

  // T30: con una ventana abierta el clic va al prompt (activar/declinar) y
  // nunca ejecuta acciones normales ni cambia selección.
  // Selector de objetivo del boost: va ANTES del prompt T30 (la ventana sigue abierta).
  if (ui.boostPick && handleBoostPickClick(ui, x, y)) return;
  if (ui.twoProngedPick && handleTwoProngedPickClick(ui, x, y)) return;
  if (ui.selfTargetPick && handleSelfTargetClick(ui, x, y)) return;
  if (ui.flipPick && handleFlipPickClick(ui, x, y)) return;
  if (ui.handPick && handleHandPickClick(ui, x, y)) return;
  if (ui.tributeConfirm && handleTributeConfirmClick(ui, x, y)) return;
  if (ui.tributePick && handleTributePickClick(ui, x, y)) return;
  if (ui.fusionPick && handleFusionPickClick(ui, x, y)) return;
  // D12: el selector de Spear Cretin vive CON la ventana abierta; va antes
  // del prompt T30 para que un clic en una fila no decline la ventana.
  if (ui.revivePick?.mode === 'selfTrigger' && handleRevivePickClick(ui, x, y)) return;
  // Visor de cementerio: clic en la pila propia o del rival abre el panel.
  if (ui.graveViewer) { ui.graveViewer = null; return; }
  // T38: popup de acciones de carta abierto: una fila decide; un clic fuera
  // lo cierra y la entrada sigue normal (DuelActivity dismissPopup + re-tap).
  // Va ANTES de las pilas del tablero: las burbujas del popup se superponen
  // con el cementerio propio y el clic debe ganarlo la fila visible.
  if (ui.cardPopup) {
    const cardAction = cardClickDecision(ui.cardPopup, x, y);
    if (cardAction) {
      applyCardAction(ui, cardAction);
      return;
    }
    ui.cardPopup = null;
  }
  // Mazo propio: doble toque abre el confirm de rendirse (DuelActivity.askSurrender,
  // doble tap en el mazo). Un solo toque solo arma el primero.
  const deckSlot = { x: SX(PILE_MY_DECK.x), y: SY(PILE_MY_DECK.y), w: SX(PILE_CHASSIS_W), h: SY(PILE_CHASSIS_H) };
  if (inRect(x, y, deckSlot.x, deckSlot.y, deckSlot.w, deckSlot.h)) {
    const now = performance.now();
    if (now - ui.lastDeckTapAt < 400) {
      ui.lastDeckTapAt = 0;
      ui.cardPopup = openCardPopup(duel, ui.duelGame ?? duel.turnPlayer, { kind: 'surrender' }, deckSlot);
    } else {
      ui.lastDeckTapAt = now;
    }
    return;
  }
  const gyOwn = { x: SX(PILE_MY_GY.x), y: SY(PILE_MY_GY.y), w: SX(PILE_CHASSIS_W), h: SY(PILE_CHASSIS_H) };
  const gyOpp = { x: SX(PILE_OPP_GY.x), y: SY(PILE_OPP_GY.y), w: SX(PILE_CHASSIS_W), h: SY(PILE_CHASSIS_H) };
  const gyMe = duel.players.get(ui.duelGame ?? duel.turnPlayer);
  const gyOppPlayer = [...duel.players.values()].find((p) => p !== gyMe);
  const nameOf = (id: number) => (lookupCard(id) ? getCardName(id) : null);
  if (gyMe && inRect(x, y, gyOwn.x, gyOwn.y, gyOwn.w, gyOwn.h)) {
    ui.graveViewer = gravePanel(gyMe.grave, nameOf, true);
    return;
  }
  if (gyOppPlayer && inRect(x, y, gyOpp.x, gyOpp.y, gyOpp.w, gyOpp.h)) {
    ui.graveViewer = gravePanel(gyOppPlayer.grave, nameOf, false);
    return;
  }
  if (ui.summonPromptFor && handleSummonPromptClick(ui, x, y)) return;
  const windowDecision = windowClickDecision(duel, ui.duelGame, x, y);
  if (windowDecision !== null) {
    ui.cardPopup = null; // T30 manda: el popup de carta se descarta
    applyWindowDecision(ui, windowDecision);
    return;
  }

  // Selector de tributos de ritual (RitualPickPresenter): cada fila agrega un
  // tributo; al llegar al nivel se activa. Clic fuera cancela.
  if (ui.ritualPick && handleRitualPickClick(ui, x, y)) return;
  // Selector de resurrección de Monster Reborn (RevivePresenter).
  if (ui.revivePick && handleRevivePickClick(ui, x, y)) return;
  // Selector de ofrendas: clic en zonas propias hasta completar el coste.
  if (ui.offerPick && handleOfferPickClick(ui, x, y)) return;
  // Selector de opción de activación (1448/962): clic en un botón de opción.
  if (ui.optionPick && handleOptionPickClick(ui, x, y)) return;

  const playerGame = ui.duelGame ?? duel.turnPlayer;
  const me = duel.players.get(playerGame)!;
  const opp = [...duel.players.values()].find((p) => p !== me)!;
  const deal = dealView(ui, performance.now(), Math.min(opp.hand.length, 12), Math.min(me.hand.length, 12));

  // Columna de píldoras = control de fase del original (DuelActivity.kt:1954-1979).
  // Draw/Standby/Main1 son automáticos e ignoran el tap; Battle/Main2/End
  // sólamente ejecutan su acción, sin saltos fase por fase ni retrocesos.
  for (let i = 0; i < 6; i++) {
    if (inRect(x, y, SX(PILL_LEFT), SY(PILL_TOP + PILL_STEP * i), SS(40), SS(90))) {
      if (duel.turnPlayer !== playerGame) return; // turno propio nada más
      const phase = PHASES[i];
      if (phase === 'Battle') runHumanAction(ui, { kind: 'enterBattle' }, () => enterBattle(duel));
      else if (phase === 'Main2') {
        if (duel.phase === 'Battle') runHumanAction(ui, { kind: 'enterMain2' }, () => enterMain2(duel));
      } else if (phase === 'End') runHumanAction(ui, { kind: 'endTurn' }, () => endTurn(duel));
      ui.selectedCardId = null;
      return;
    }
  }

  // Controles de fin de turno: el original pasa la mano directamente (el par
  // Principal 2 / Fin de turno era invención del port).
  {
    const ec = slotRect(END_CONTROLS);
    if (inRect(x, y, ec.x, ec.y, ec.w, ec.h)) {
      runHumanAction(ui, { kind: 'endTurn' }, () => endTurn(duel));
      ui.selectedCardId = null;
      return;
    }
  }

  // Mano (T38): clic en carta propia → popup con sus acciones legales; sin
  // acciones disponibles (Batalla, turno ajeno…) corre el flujo T4 de siempre
  // (selección; segundo clic invoca en Main1).
  const count = me.hand.length;
  for (let i = 0; i < count; i++) {
    // Cartas aún no asentadas: INVISIBLE en el original, no reciben taps.
    if (deal && i >= deal.ownLanded) continue;
    const card = me.hand[i];
    const r = handRect(i, count);
    const lifted = ui.selectedCardId === card.id;
    if (inRect(x, y, r.x, lifted ? r.y - SS(HAND_LIFT) : r.y, r.w, r.h + (lifted ? SS(HAND_LIFT) : 0))) {
      ui.inspectedId = card.id;
      ui.inspectedOwner = playerGame;
      ui.inspectedZone = 'hand';
      const popup = openCardPopup(duel, playerGame, { kind: 'hand', cardId: card.id }, { x: r.x, y: r.y - SS(HAND_LIFT), w: r.w, h: r.h });
      if (popup) {
        ui.cardPopup = popup;
        ui.selectedCardId = card.id; // levantada + detalle, como la selección previa
        ui.selectedHandIndex = i;
        return;
      }
      if (ui.selectedCardId === card.id) {
        if (duel.phase === 'Main1') {
          const def = lookupCard(card.id);
          if (def && (def.isSpell || def.isTrap)) runHumanAction(ui, { kind: 'setST', cardId: card.id }, () => setSpellTrap(duel, playerGame, card.id));
          else runHumanAction(ui, { kind: 'summon', cardId: card.id }, () => normalSummon(duel, playerGame, card.id));
        }
        ui.selectedCardId = null;
        ui.selectedHandIndex = null;
      } else {
        ui.selectedCardId = card.id;
        ui.selectedHandIndex = i;
      }
      return;
    }
  }

  // Fila S/T propia: popup solo para la continua seteada activable ya (T38);
  // el resto queda en inspección y, con ventana abierta, manda el flujo T30.
  for (let zone = 0; zone < 5; zone++) {
    const card = me.st[zone];
    if (!card) continue;
    const slot = zoneRect(0, zone, false);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      ui.inspectedId = card.id;
      ui.inspectedOwner = playerGame;
      ui.inspectedZone = 'st';
      const popup = openCardPopup(duel, playerGame, { kind: 'setST', zone }, slot);
      if (popup) {
        ui.cardPopup = popup;
        return;
      }
      return;
    }
  }

  // Monstruo propio (T38): en Main1/Main2 con turno propio → popup
  // (Cambiar/Efecto); sin acciones (o en Batalla) corre el flujo previo:
  // seleccionar atacante (o cambiar posición en Battle).
  for (let zone = 0; zone < 5; zone++) {
    const card = me.field[zone];
    if (!card) continue;
    const slot = zoneRect(0, zone, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      ui.inspectedId = card.id;
      ui.inspectedOwner = playerGame;
      ui.inspectedZone = 'field';
      const popup = openCardPopup(duel, playerGame, { kind: 'field', zone }, slot);
      if (popup) {
        ui.cardPopup = popup;
        ui.selectedCardId = card.id;
        return;
      }
      if (duel.phase === 'Battle' && ui.selectedCardId === card.id) {
        if (!runHumanAction(ui, { kind: 'changePos', cardId: card.id }, () => changeBattlePosition(duel, playerGame, card.id))) rejectAction(ui);
        ui.selectedCardId = null;
        return;
      }
      ui.selectedCardId = card.id;
      return;
    }
  }

  // Rival: fila S/T (inspección) y monstruos (objetivo de ataque).
  for (let zone = 0; zone < 5; zone++) {
    const stCard = opp.st[zone];
    if (stCard) {
      const slot = zoneRect(1, zone, false);
      if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
        ui.inspectedId = stCard.id;
        ui.inspectedOwner = opp.game;
        ui.inspectedZone = 'st';
        return;
      }
    }
    const target = opp.field[zone];
    if (!target) continue;
    const slot = zoneRect(1, zone, true);
    if (inRect(x, y, slot.x, slot.y, slot.w, slot.h)) {
      ui.inspectedId = target.id;
      ui.inspectedOwner = opp.game;
      ui.inspectedZone = 'field';
      if (ui.selectedCardId !== null && duel.phase === 'Battle') {
        const attacker = me.field.find((c) => c.id === ui.selectedCardId);
        // T34: la UI ofrece el ataque exactamente cuando attack() lo
        // acepta — sin gate propio de summoningSick (el motor permite
        // atacar el turno de la invocación) y con openingTurn reflejado.
        if (attacker && canAttackNow(duel, attacker)) {
          if (!runHumanAction(ui, { kind: 'attack', cardId: attacker.id, targetId: target.id }, () => attack(duel, attacker.id, target.id))) rejectAction(ui);
          ui.selectedCardId = null;
        } else if (attacker) rejectAction(ui); // no legal: el original avisa (unable)
      }
      return;
    }
  }
  // Ataque directo sin monstruos rivales.
  if (ui.selectedCardId !== null && duel.phase === 'Battle' && opp.field.length === 0) {
    const attacker = me.field.find((c) => c.id === ui.selectedCardId);
    // Mismo predicado que el ataque con objetivo (ver arriba).
    if (attacker && canAttackNow(duel, attacker)) {
      if (!runHumanAction(ui, { kind: 'attack', cardId: attacker.id }, () => attack(duel, attacker.id))) rejectAction(ui);
      ui.selectedCardId = null;
      return;
    }
    if (attacker) rejectAction(ui); // no legal: el original avisa (unable)
  }

  ui.selectedCardId = null;
}

// RPS-lite: piedra(0) > tijera(2) > papel(1) > piedra(0).
function playRps(ui: UI, choice: number): void {
  // Game.Yugi === 0: una comprobación de truthiness (`!ui.menuGame`) dejaba
  // muerta la tirada para Yugi. Se compara contra null explícitamente.
  if (ui.menuGame === null) return;
  const cpu = drawMod(3); // MT de interfaz del original (ui_random.gd)
  ui.rpsChoice = choice;
  ui.rpsCpu = cpu;
  if (choice === cpu) {
    ui.rpsPhase = 'choose';
    ui.rpsCarousel.resume(); // empate: re-prompt con carrusel reanudado (REA)
    ui.rpsHeldSlot = -1; // pickedTile = -1 (RpsActivity.kt:405)
    ui.rpsLitEye = -1;
    ui.rpsMsg = '¡Empate! Elige de nuevo.';
    return;
  }
  ui.rpsCarousel.stop(); // mano elegida: el carrusel se detiene (REA)
  const beats: [number, number][] = [[0, 2], [2, 1], [1, 0]];
  const humanWins = beats.some(([a, b]) => a === choice && b === cpu);
  const game: Game = ui.menuGame as Game;
  const opponent: Game = game === Game.Yugi ? Game.Kaiba : game === Game.Kaiba ? Game.Joey : Game.Yugi;
  ui.rpsHumanWins = humanWins;
  ui.rpsFirstPlayer = humanWins ? game : opponent;
  // RpsActivity.kt:409-415: PICK_HOLD_MS=800 con la mano _3 y UN ojo encendido
  // antes del reveal (showReveal), que es donde suena el resultado.
  ui.rpsPhase = 'pickHold';
  ui.rpsAt = performance.now();
  ui.rpsAutoAt = 0;
  ui.rpsMsg = humanWins ? 'GANAS' : 'PERDISTE';
  ui.rpsHeldSlot = -1;
  ui.rpsLitEye = drawMod(4); // lightRandomEye (RpsActivity.kt:353) por el MT de interfaz
  const gk = gameKey(game);
  ui.audio.playJanken('j_get', gk); // sonido de tirada (JankenSound.PICK)
}

/** Avanza el RPS por las fases del original (REA del reference Android):
 *  PICK carrusel -> REVEAL 800+250+600ms -> TURN (ganador elige) -> DONE 1900ms -> duelo. */
export function tickRps(ui: UI, now: number, dtMs = 16): void {
  if (ui.screen !== 'rps') return;
  if (ui.rpsPhase === 'choose') {
    ui.rpsCarousel.step(dtMs / 1000); // carrusel de manos/ojos (RpsCarousel.kt)
    return;
  }
  if (ui.rpsPhase === 'pickHold') {
    // PICK_HOLD_MS=800 (RpsActivity.kt:648): mano _3 + ojo encendido quietos.
    if (now - ui.rpsAt >= 800) {
      ui.rpsPhase = 'reveal';
      ui.rpsAt = now;
      const game = ui.menuGame as Game;
      ui.audio.playJanken(ui.rpsHumanWins ? 'j_win' : 'j_lose', gameKey(game));
    }
    return;
  }
  const t = now - ui.rpsAt;
  if (ui.rpsPhase === 'done') {
    // ADVANCE_DELAY_MS 1900: transición al duelo con el startingPlayer elegido.
    if (t >= 1900) {
      const game = ui.menuGame as Game;
      const opp: Game = game === Game.Yugi ? Game.Kaiba : game === Game.Kaiba ? Game.Joey : Game.Yugi;
      const first = ui.rpsChoiceFirst ? game : opp;
      ui.audio.stopJankenLoop();
      ui.screen = 'duel';
      startDuel(ui, game, first);
    }
    return;
  }
  // RpsActivity.kt:446-465: panel(250)+tiros(600) terminan a los 850ms, pero
  // showChoice se postea a los CHOICE_DELAY_MS=2300 desde showReveal.
  if (ui.rpsPhase === 'reveal' && t >= 2300) {
    ui.rpsPhase = 'turn';
    ui.rpsAt = now;
    ui.rpsAutoAt = 0;
    // Si gana la IA, marca "primero" y decide sola tras AI_CHOICE_DELAY_MS.
    if (!ui.rpsHumanWins) {
      ui.rpsChoiceFirst = true;
      ui.rpsAutoAt = now + 1200;
    }
  } else if (ui.rpsPhase === 'turn' && ui.rpsAutoAt > 0 && now >= ui.rpsAutoAt) {
    ui.rpsPhase = 'done';
    ui.rpsAt = now;
    ui.rpsAutoAt = 0;
  }
  // Si gana el humano NO hay timeout: espera su tap (RpsActivity.kt:511-512).
}

// --- Online lobby screen (the LAN entry) -------------------------------------
// The canvas side of lobby.ts: it draws the lobby phase and forwards clicks
// and keys. The lobby owns the connection; lan-layout.ts owns the layout.

const LAN_GAMES: Game[] = [Game.Yugi, Game.Kaiba, Game.Joey];
const LAN_GAME_NAMES = ['Yugi', 'Kaiba', 'Joey'];

/** Relay of the web app: the local machine on the relay's default port. */
function lanRelayBase(): string {
  if (typeof location === 'undefined') return 'http://localhost:47830';
  const scheme = location.protocol === 'https:' ? 'https' : 'http';
  return `${scheme}://${location.hostname || 'localhost'}:47830`;
}

function lanDuelistName(game: Game): string {
  const index = LAN_GAMES.indexOf(game);
  return index >= 0 ? LAN_GAME_NAMES[index] : 'Yugi';
}

function lanHandName(hand: Hand): string {
  return hand === 'ROCK' ? 'Piedra' : hand === 'PAPER' ? 'Papel' : 'Tijera';
}

function openLanLobby(ui: UI): void {
  ui.lan?.close();
  ui.lan = new OnlineLobby({
    relayBase: lanRelayBase(),
    name: '',
    game: ui.menuGame ?? Game.Yugi,
    handlers: {
      onDuel: ({ state, game, config }) => beginOnlineDuel(ui, state, game, config),
      // Show the reason in the lobby unless the duel already reached its end.
      onStopped: () => {
        if (!ui.duel || duelResult(ui.duel) === 'ongoing') ui.screen = 'lan';
      },
    },
  });
  ui.lanFocus = 'name';
  ui.screen = 'lan';
}

function closeLanLobby(ui: UI): void {
  ui.lan?.close();
  ui.lan = null;
  ui.lanFocus = null;
  ui.duel = null;
  ui.duelGame = null;
  ui.selectedCardId = null;
  ui.cardPopup = null;
  ui.screen = ui.menuGame !== null ? 'duelSub' : 'select';
}

/** Opens the board of an online duel once both peers agree on the state. */
function beginOnlineDuel(ui: UI, state: DuelState, game: Game, config: DuelStartConfig): void {
  ui.duelGame = game;
  ui.duel = state;
  ui.blindsAt = performance.now();
  ui.dealSounded = 0;
  ui.lpSumSeen = [...state.players.values()].reduce((sum, player) => sum + player.lp, 0);
  resetDuelFx(ui);
  ui.selectedCardId = null;
  ui.selectedHandIndex = null;
  ui.cardPopup = null;
  ui.ritualPick = null;
  ui.revivePick = null;
  ui.offerPick = null;
  ui.optionPick = null;
  ui.boostPick = null;
  ui.twoProngedPick = null;
  ui.selfTargetPick = null;
  ui.flipPick = null;
  ui.handPick = null;
  ui.tributeConfirm = null;
  ui.tributePick = null;
  ui.fusionPick = null;
  ui.graveViewer = null;
  ui.hoveredCardId = null;
  ui.awarded = false;
  ui.outcomeRecorded = false;
  ui.victory = null;
  ui.summonPromptFor = null;
  ui.summonPromptDoneFor = null;
  ui.replayAutoSaved = false;
  ui.replaySeed = config.seed;
  ui.replayStartingPlayer = config.first === (ui.lan?.localSeat ?? 'host') ? 0 : 1;
  const firstCard = state.players.get(game)?.hand[0];
  ui.inspectedId = firstCard ? firstCard.id : null;
  ui.inspectedOwner = firstCard ? game : null;
  ui.inspectedZone = firstCard ? 'hand' : null;
  ui.screen = 'duel';
}

function lanPixels(rect: LanRect): { x: number; y: number; w: number; h: number } {
  return { x: SX(rect.x), y: SY(rect.y), w: SX(rect.w), h: SY(rect.h) };
}

function lanHit(x: number, y: number, rect: LanRect): boolean {
  const r = lanPixels(rect);
  return inRect(x, y, r.x, r.y, r.w, r.h);
}

function lanButton(ctx: CanvasRenderingContext2D, rect: LanRect, label: string, state: 'idle' | 'hover' | 'selected' | 'disabled' = 'idle'): void {
  const r = lanPixels(rect);
  titleButton(ctx, r.x, r.y, r.w, r.h, label, state);
}

function lanField(ctx: CanvasRenderingContext2D, rect: LanRect, label: string, value: string, focused: boolean): void {
  const r = lanPixels(rect);
  drawRect(ctx, r.x, r.y, r.w, r.h, focused ? '#3b2d12' : '#241a0c', true);
  drawRect(ctx, r.x, r.y, r.w, r.h, focused ? '#ffd700' : '#8a6d2f', false, 2);
  const align = ctx.textAlign;
  const baseline = ctx.textBaseline;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.font = `${SS(13)}px monospace`;
  ctx.fillStyle = '#b9a26a';
  ctx.fillText(label, r.x + SS(10), r.y + r.h / 2);
  ctx.fillStyle = '#ffffff';
  ctx.fillText(value + (focused ? '_' : ''), r.x + SS(96), r.y + r.h / 2);
  ctx.textAlign = align;
  ctx.textBaseline = baseline;
}

function lanRoomAt(x: number, y: number, count: number): number {
  for (let index = 0; index < Math.min(count, LAN_ROOM_ROWS); index++) {
    if (lanHit(x, y, lanRoomRow(index))) return index;
  }
  return -1;
}

function renderLan(ui: UI): void {
  const lobby = ui.lan;
  if (!lobby) return;
  const { ctx } = ui;
  drawRect(ctx, 0, 0, SURFACE_WIDTH, SURFACE_HEIGHT, '#0d0904', true);
  const panel = lanPixels(LAN_PANEL);
  drawRect(ctx, panel.x, panel.y, panel.w, panel.h, 'rgba(22,17,10,0.96)', true);
  drawRect(ctx, panel.x, panel.y, panel.w, panel.h, '#d4af37', false, 3);
  centerText(ctx, 'DUELO EN RED', SX(400), SY(58), '#ffd700', SS(22), true);
  lanButton(ctx, LAN_BACK, 'Volver');

  if (lobby.phase === 'connect' || lobby.phase === 'browsing') {
    lanField(ctx, LAN_NAME, 'Nombre', lobby.name, ui.lanFocus === 'name');
    lanField(ctx, LAN_RELAY, 'Relay', lobby.relayBase, ui.lanFocus === 'relay');
    lanButton(ctx, LAN_GAME_LEFT, '<');
    centerText(ctx, `Duelista: ${lanDuelistName(lobby.game)}`, SX(300), SY(190), '#f0e0b0', SS(14), true);
    lanButton(ctx, LAN_GAME_RIGHT, '>');
    centerText(ctx, `Mazo: ${lobby.selectedDeck().main.length} cartas`, SX(300), SY(212), '#b9a26a', SS(12));
    lanButton(ctx, LAN_HOST, 'ANFITRIÓN');
    lanButton(ctx, LAN_BROWSE, 'BUSCAR');
    if (lobby.phase === 'browsing') {
      lanButton(ctx, LAN_REFRESH, 'ACTUALIZAR');
      if (lobby.rooms.length === 0) centerText(ctx, 'No hay salas abiertas.', SX(400), SY(360), '#b9a26a', SS(14));
      lobby.rooms.slice(0, LAN_ROOM_ROWS).forEach((room, index) => {
        const row = lanPixels(lanRoomRow(index));
        drawRect(ctx, row.x, row.y, row.w, row.h, 'rgba(60,45,18,0.6)', true);
        centerText(ctx, `${room.code}   ${room.name ?? ''}`, row.x + row.w / 2, row.y + row.h * 0.7, '#f0e0b0', SS(13));
      });
    }
  } else if (lobby.phase === 'waiting') {
    centerText(ctx, lobby.roomCode ? `Sala ${lobby.roomCode}` : 'Conectando con el relay...', SX(400), SY(140), '#f0e0b0', SS(16), true);
    if (lobby.roomCode !== null && lobby.localSeat === 'host') {
      centerText(ctx, 'Compartí el código con tu rival.', SX(400), SY(176), '#b9a26a', SS(13));
    }
    centerText(ctx, 'Esperando rival...', SX(400), SY(220), '#ffd700', SS(15));
    lanButton(ctx, LAN_CANCEL, 'Cancelar');
  } else if (lobby.phase === 'janken') {
    centerText(ctx, `Rival: ${lobby.peerName || 'invitado'}`, SX(400), SY(120), '#f0e0b0', SS(15), true);
    centerText(ctx, `Janken para ver quién empieza (ronda ${lobby.jankenRound})`, SX(400), SY(156), '#b9a26a', SS(13));
    if (lobby.lastJanken) {
      const { own, peer, result } = lobby.lastJanken;
      const text = result === 'tie'
        ? `Empate: ${lanHandName(own)} contra ${lanHandName(peer)}`
        : `${lanHandName(own)} contra ${lanHandName(peer)}: ${result === 'win' ? '¡ganaste!' : 'ganó tu rival'}`;
      centerText(ctx, text, SX(400), SY(192), '#ffd700', SS(14));
    }
    if (lobby.jankenOwn === null) {
      centerText(ctx, 'Elegí tu mano:', SX(400), SY(312), '#f0e0b0', SS(14));
      for (const option of LAN_HANDS) {
        lanButton(ctx, lanHandRect(option.x), option.label);
      }
    } else {
      centerText(ctx, `Esperando la mano del rival (${lanHandName(lobby.jankenOwn)})...`, SX(400), SY(370), '#b9a26a', SS(14));
    }
  } else if (lobby.phase === 'duel') {
    renderLanResult(ui, lobby);
  } else if (lobby.phase === 'ended') {
    centerText(ctx, lobby.error ?? 'La conexión terminó.', SX(400), SY(240), '#ff8080', SS(14), true);
    lanButton(ctx, LAN_RECONNECT, 'RECONECTAR');
    lanButton(ctx, LAN_LEAVE, 'SALIR');
  }
  if (lobby.error && lobby.phase !== 'ended') {
    centerText(ctx, lobby.error, SX(400), SY(524), '#ff8080', SS(12));
  }
}

/** The duel is over but the room is still open: rematch or leave. */
function renderLanResult(ui: UI, lobby: OnlineLobby): void {
  const { ctx } = ui;
  const result = lobby.result;
  const text = result === null
    ? 'Duelo en curso...'
    : result === 'draw'
      ? 'Empate.'
      : result === lobby.game ? '¡Ganaste el duelo!' : 'Perdiste el duelo.';
  centerText(ctx, text, SX(400), SY(150), '#ffd700', SS(18), true);
  if (lobby.rematchWanted) {
    centerText(ctx, 'Tu rival quiere la revancha.', SX(400), SY(216), '#f0e0b0', SS(14));
    lanButton(ctx, LAN_REMATCH_ACCEPT, 'ACEPTAR');
    lanButton(ctx, LAN_REMATCH_DECLINE, 'RECHAZAR');
  } else if (lobby.rematchRequested) {
    centerText(ctx, 'Esperando la respuesta del rival...', SX(400), SY(216), '#b9a26a', SS(14));
  } else {
    lanButton(ctx, LAN_REMATCH, 'REVANCHA');
  }
  if (lobby.rematchDeclined) centerText(ctx, 'El rival rechazó la revancha.', SX(400), SY(280), '#ff8080', SS(13));
  lanButton(ctx, LAN_RESULT_BACK, 'SALIR');
}

function handleLanClick(ui: UI, x: number, y: number): void {
  const lobby = ui.lan;
  if (!lobby) return;
  if (lanHit(x, y, LAN_BACK)) { closeLanLobby(ui); return; }
  if (lobby.phase === 'connect' || lobby.phase === 'browsing') {
    if (lanHit(x, y, LAN_NAME)) { ui.lanFocus = 'name'; return; }
    if (lanHit(x, y, LAN_RELAY)) { ui.lanFocus = 'relay'; return; }
    const pick = LAN_GAMES.indexOf(lobby.game);
    if (lanHit(x, y, LAN_GAME_LEFT)) { lobby.pickGame(LAN_GAMES[(pick + LAN_GAMES.length - 1) % LAN_GAMES.length]); return; }
    if (lanHit(x, y, LAN_GAME_RIGHT)) { lobby.pickGame(LAN_GAMES[(pick + 1) % LAN_GAMES.length]); return; }
    if (lanHit(x, y, LAN_HOST)) { ui.lanFocus = null; lobby.host(); return; }
    if (lanHit(x, y, LAN_BROWSE)) { ui.lanFocus = null; void lobby.browse(); return; }
    if (lobby.phase === 'browsing') {
      if (lanHit(x, y, LAN_REFRESH)) { void lobby.browse(); return; }
      const index = lanRoomAt(x, y, lobby.rooms.length);
      if (index >= 0) lobby.join(lobby.rooms[index].code);
    }
    return;
  }
  if (lobby.phase === 'waiting') {
    if (lanHit(x, y, LAN_CANCEL)) lobby.cancel();
    return;
  }
  if (lobby.phase === 'janken') {
    if (lobby.jankenOwn !== null) return;
    for (const option of LAN_HANDS) {
      if (lanHit(x, y, lanHandRect(option.x))) lobby.pickHand(option.hand);
    }
    return;
  }
  if (lobby.phase === 'duel') {
    if (lobby.rematchWanted) {
      if (lanHit(x, y, LAN_REMATCH_ACCEPT)) lobby.acceptRematch();
      else if (lanHit(x, y, LAN_REMATCH_DECLINE)) lobby.declineRematch();
    } else if (!lobby.rematchRequested && lanHit(x, y, LAN_REMATCH)) {
      lobby.rematch();
    }
    if (lanHit(x, y, LAN_RESULT_BACK)) closeLanLobby(ui);
    return;
  }
  if (lobby.phase === 'ended') {
    if (lanHit(x, y, LAN_RECONNECT)) lobby.reconnect();
    else if (lanHit(x, y, LAN_LEAVE)) closeLanLobby(ui);
  }
}

function handleLanKey(ui: UI, key: string): void {
  const lobby = ui.lan;
  if (!lobby) return;
  if (ui.lanFocus !== null) {
    if (key === 'Escape' || key === 'Enter') { ui.lanFocus = null; return; }
    if (key === 'Tab') { ui.lanFocus = ui.lanFocus === 'name' ? 'relay' : 'name'; return; }
    if (key === 'Backspace') {
      if (ui.lanFocus === 'name') lobby.setName(lobby.name.slice(0, -1));
      else lobby.setRelayBase(lobby.relayBase.slice(0, -1));
      return;
    }
    if (key.length === 1 && key >= ' ') {
      if (ui.lanFocus === 'name') lobby.setName(lobby.name + key);
      else lobby.setRelayBase(lobby.relayBase + key);
    }
    return;
  }
  if (key === 'Escape') closeLanLobby(ui);
}

/** Reinicia timelines y sink consumido al crear un duelo nuevo. */
/**
 * D15: nuevo seed por duelo. Se guarda en la cabecera del replay para que
 * el duelo se pueda reproducir (barajados, monedas, dados, descartes).
 */
function freshDuelSeed(ui: UI): number {
  ui.replaySeed = Math.floor(Math.random() * 0x100000000) >>> 0;
  return ui.replaySeed;
}

function resetDuelFx(ui: UI): void {
  ui.fx.reset();
  ui.turnBanner.cancel();
  ui.fxDraws = [];
  ui.fxConsumed = 0;
  ui.noticeConsumed = 0;
  ui.notice = null;
  ui.coinConsumed = 0;
  ui.coin = null;
}

export function startDuel(ui: UI, gameId: Game, first?: Game): void {
  // Oponente: el siguiente juego del ciclo (Yugi→Kaiba→Joey→Yugi).
  const opponent: Game = gameId === Game.Yugi ? Game.Kaiba : gameId === Game.Kaiba ? Game.Joey : Game.Yugi;
  // OpponentChooser: el original sube la dificultad eligiendo un mazo de CPU
  // más fuerte por racha/colección (Yugi/Kaiba) o stage (Joey), no subiendo IA.
  const key = gameKey(gameId);
  const opts = loadOptions()[key as keyof ReturnType<typeof loadOptions>];
  const prog = loadOpponentProgress()[key] ?? NEW_PROGRESS;
  const owned = Object.keys(loadCollection()).length;
  const pct = Math.min(100, Math.round((owned / Math.max(1, getRewardPool(gameId).length)) * 100));
  const name = deckName(key, pct, prog, opts?.fullDeck ?? false, false, (n) => Math.floor(Math.random() * n));
  ui.chosenOpponentDeck = getCpuDecks(gameId).find((d) => d.name === name)
    ?? getCpuDecks(gameId)[0] ?? null;
  ui.duelGame = gameId;
  ui.duel = newDuel(gameId, opponent, first, ui.chosenOpponentDeck, freshDuelSeed(ui));
  ui.blindsAt = performance.now(); // transición blinds del janken -> tablero (REA 520ms)
  ui.dealSounded = 0;
  ui.lpSumSeen = [...ui.duel.players.values()].reduce((sum, p) => sum + p.lp, 0);
  resetDuelFx(ui);
  ui.screen = 'duel';
  ui.selectedCardId = null;
  ui.cardPopup = null;
  ui.ritualPick = null;
  ui.revivePick = null;
  ui.offerPick = null;
  ui.boostPick = null;
  ui.twoProngedPick = null;
  ui.selfTargetPick = null;
  ui.flipPick = null;
  ui.handPick = null;
  ui.tributeConfirm = null;
  ui.tributePick = null;
  ui.fusionPick = null;
  ui.graveViewer = null;
  ui.hoveredCardId = null;
  ui.awarded = false;
  ui.outcomeRecorded = false;
  ui.victory = null;
  ui.summonPromptFor = null;
  ui.summonPromptDoneFor = null;
  // T32: cada duelo nuevo arranca sin replay guardado y con la cabecera
  // lista para el ganador del RPS (first ?? gameId ocupa el asiento 0).
  ui.replayAutoSaved = false;
  ui.replayStartingPlayer = (first ?? gameId) === gameId ? 0 : 1;
  // La primera carta de la mano llena el panel, como en el original.
  const firstCard = ui.duel.players.get(gameId)?.hand[0];
  ui.inspectedId = firstCard ? firstCard.id : null;
  ui.inspectedOwner = firstCard ? gameId : null;
  ui.inspectedZone = firstCard ? 'hand' : null;
}

/** Al terminar el duelo (victoria), suma una carta del pool a la colección. */
/** Starts the next queued coin toss and plays its sound when the coin leaves the card; call once per frame. */
function tickCoin(ui: UI, now: number): void {
  const coin = ui.coin;
  if (coin) {
    const tick = Math.floor((now - coin.start) / COIN_TICK_MS);
    // Reference `_play_coin_sounds`: coin.wav once per coin, at ticks 16, 32 and 48.
    if (coin.sounds < coin.faces.length && tick >= COIN_SOUND_TICK * (coin.sounds + 1) && ui.duelGame !== null) {
      coin.sounds++;
      ui.audio.playClip('coin', gameKey(ui.duelGame));
    }
    if (tick < coinTicks(coin.faces.length)) return;
    ui.coin = null;
  }
  const list = ui.duel?.coinFx;
  if (!list || ui.coinConsumed >= list.length) return;
  const toss = list[ui.coinConsumed++];
  const side = toss.game === ui.duelGame ? 0 : 1;
  const row = side === 1 ? OPP_MON_TOP : MY_MON_TOP;
  ui.coin = {
    start: now,
    from: { x: ZONE_X0 + toss.zone * ZONE_W + ZONE_W / 2, y: row + ZONE_H / 2 },
    faces: toss.faces,
    calledHeads: toss.calledHeads,
    sounds: 0,
  };
}

/** Shows the next unseen duel notice; call once per frame. */
export function tickNotices(ui: UI, now: number): void {
  tickCoin(ui, now);
  const list = ui.duel?.notices;
  if (!list || ui.noticeConsumed >= list.length || ui.coin) return; // the message waits for the coin to land
  ui.notice = { text: list[list.length - 1], at: now };
  ui.noticeConsumed = list.length;
}

/** Registra el resultado del duelo una sola vez para la próxima elección de mazo. */
export function recordDuelOutcome(ui: UI): void {
  const duel = ui.duel;
  if (!duel || ui.outcomeRecorded || ui.screen !== 'duel' || ui.duelGame === null) return;
  if (duel.surrendered !== undefined) return; // rendirse no cuenta como victoria ni derrota
  const result = duelResult(duel);
  if (result === 'ongoing') return;
  ui.outcomeRecorded = true;
  const key = gameKey(ui.duelGame);
  const all = loadOpponentProgress();
  const cur = all[key] ?? NEW_PROGRESS;
  all[key] = afterDuel(key, cur, result === ui.duelGame,
    loadOptions()[key as keyof ReturnType<typeof loadOptions>]?.fullDeck ?? false);
  saveOpponentProgress(all);
}

export function maybeAwardReward(ui: UI): void {
  const duel = ui.duel;
  if (!duel || ui.awarded || ui.screen !== 'duel') return;
  if (duel.surrendered !== undefined) return; // sin premio al rendirse
  const result = duelResult(duel);
  if (result === 'ongoing' || result === 'draw' || ui.duelGame === null) return;
  if (result !== ui.duelGame) return;
  const pool = getRewardPool(ui.duelGame);
  if (pool.length === 0) return;
  const rewardId = pool[drawMod(pool.length)]; // premios: MT de interfaz del original
  addToCollection(rewardId);
  ui.newCards.add(rewardId);
  ui.audio.playReward(gameKey(ui.duelGame)); // SoundBank.rewardJingle (j_get/m_get)
  ui.awarded = true;
  ui.inspectedId = rewardId;
  ui.inspectedOwner = ui.duelGame;
  ui.inspectedZone = 'other'; // carta de recompensa: fuera del duelo ⇒ stats base
  duel.log.push(`You won a reward card: ${getCardName(rewardId)}.`);
}

export function handleKey(ui: UI, key: string): void {
  // M: silenciar/activar audio del original (global, T3).
  if (key === 'm' || key === 'M') { ui.audio.setMuted(!ui.audio.muted); return; }
  if (ui.screen === 'start') {
    if (key === ' ' || key === 'Enter' || key === 'Escape') advanceStartLine(ui);
    return;
  }
  if (ui.screen === 'tutorial' && ui.tutorial) {
    const consumed = handleTutorialKey(ui.tutorial, key);
    if (consumed) {
      if (key === 'Enter' || key === ' ') {
        if (!ui.tutorial.play && !confirmTutorialSelection(ui.tutorial)) {
          ui.screen = 'duelSub';
          ui.tutorial = null;
        }
      }
      return;
    }
    if (key === 'Escape') {
      ui.screen = 'duelSub';
      ui.tutorial = null;
      return;
    }
  }
  if (ui.screen === 'replay') {
    if (ui.replayDetail) {
      const lines = ui.replayDetail.text.split(/\r?\n/);
      const maxScroll = Math.max(0, lines.length - replayVisibleLines());
      if (key === 'Escape') { ui.replayDetail = null; ui.replayScroll = 0; }
      else if (key === 'ArrowUp') ui.replayScroll = Math.max(0, ui.replayScroll - 1);
      else if (key === 'ArrowDown') ui.replayScroll = Math.min(maxScroll, ui.replayScroll + 1);
    } else {
      const last = Math.max(0, ui.replayList.length - 1);
      if (key === 'Escape') ui.screen = 'duelSub';
      else if (key === 'ArrowUp') ui.replayIndex = Math.max(0, ui.replayIndex - 1);
      else if (key === 'ArrowDown') ui.replayIndex = Math.min(last, ui.replayIndex + 1);
      else if (key === ' ' || key === 'Enter') openSelectedReplay(ui);
    }
    return;
  }
  if (ui.screen === 'select') {
    if (key === ' ' && ui.selectedGame !== null) {
      ui.menuGame = ui.selectedGame;
      ui.screen = 'menu';
    }
    return;
  }
  if (ui.screen === 'menu' || ui.screen === 'duelSub') {
    if (ui.soonMsg && (key === ' ' || key === 'Escape')) {
      ui.soonMsg = null;
      return;
    }
    // Sin soonMsg: Escape en el submenú vuelve al bloque principal.
    if (key === 'Escape' && ui.screen === 'duelSub') {
      ui.screen = 'menu';
      return;
    }
    return;
  }
  if (ui.screen === 'lan') {
    handleLanKey(ui, key);
    return;
  }
  if (ui.screen === 'rps') {
    if (key === 'Escape') {
      ui.audio.stopJankenLoop(); // si no, j_bm sigue sonando en el menú
      ui.screen = 'duelSub';
      ui.rpsPhase = 'choose';
      ui.rpsMsg = '';
      ui.rpsAutoAt = 0;
    }
    return;
  }
  if (ui.screen === 'deck') {
    if (key === 'Escape') deckFinishSaving(ui, deckGame(ui));
    return;
  }
  if (ui.screen === 'options' || ui.screen === 'collection') {
    if (key === 'Escape') ui.screen = 'menu';
    return;
  }
  // T30: con una ventana abierta, Escape declina la ventana (sigue en el
  // duelo) y el resto de las teclas queda bloqueado; sin ventana, la tecla
  // maneja el duelo normal de siempre.
  if (ui.screen === 'duel') {
    // El selector de boost vive con la ventana abierta: Escape lo cierra sin
    // declinar la ventana (T30 no debe ver esta tecla).
    if (ui.revivePick?.mode === 'selfTrigger' && key === 'Escape') { ui.revivePick = null; return; }
    if (ui.boostPick && key === 'Escape') { ui.boostPick = null; return; }
    if (ui.twoProngedPick && key === 'Escape') { ui.twoProngedPick = null; return; }
    if (ui.selfTargetPick && key === 'Escape') { ui.selfTargetPick = null; return; }
    if (ui.flipPick && key === 'Escape') { ui.flipPick = null; return; }
    if (ui.handPick && key === 'Escape') { ui.handPick = null; return; }
    if (ui.tributeConfirm && key === 'Escape') { ui.tributeConfirm = null; return; }
    if (ui.tributePick && key === 'Escape') { ui.tributePick = null; return; }
    if (ui.fusionPick && key === 'Escape') { ui.fusionPick = null; return; }
    const keyAction = windowKeyAction(ui.duel, ui.duelGame, key);
    if (keyAction !== null) ui.cardPopup = null; // T30 manda sobre el popup
    if (keyAction === 'decline') { runHumanAction(ui, { kind: 'resolveWindow' }, () => resolveTriggerWindow(ui.duel!)); return; }
    if (keyAction === 'block') return;
    // Selectores de ritual/resurrección: Escape cancela, sin salir del duelo.
    if (ui.ritualPick) { ui.ritualPick = null; return; }
    if (ui.revivePick) { ui.revivePick = null; return; }
    if (ui.offerPick) { ui.offerPick = null; return; }
    if (ui.boostPick) { ui.boostPick = null; return; }
    if (ui.twoProngedPick) { ui.twoProngedPick = null; return; }
    if (ui.selfTargetPick) { ui.selfTargetPick = null; return; }
    if (ui.flipPick) { ui.flipPick = null; return; }
    if (ui.handPick) { ui.handPick = null; return; }
    if (ui.tributeConfirm) { ui.tributeConfirm = null; return; }
    if (ui.tributePick) { ui.tributePick = null; return; }
    if (ui.fusionPick) { ui.fusionPick = null; return; }
    if (ui.graveViewer) { ui.graveViewer = null; return; }
    // T38: con el popup de acciones abierto cualquier tecla lo cierra (modal:
    // Escape no sale del duelo hasta cerrarlo).
    if (ui.cardPopup) { ui.cardPopup = null; return; }
  }
  if (key === 'Escape') {
    // Leaving an online duel also leaves its room.
    ui.lan?.close();
    ui.lan = null;
    ui.lanFocus = null;
    ui.screen = ui.menuGame !== null ? 'menu' : 'select';
    ui.duel = null;
    ui.duelGame = null;
    ui.selectedCardId = null;
    ui.cardPopup = null;
    return;
  }
  if (key === ' ') {
    const duel = ui.duel!;
    if (duelResult(duel) !== 'ongoing') {
      if (ui.lan?.session) {
        // Online: back to the lobby, which offers a rematch.
        ui.screen = 'lan';
        return;
      }
      const result = duelResult(duel);
      const humanWon = result === (ui.duelGame ?? duel.turnPlayer);
      if (ui.tournamentActive) {
        if (humanWon) {
          ui.tournamentWins++;
          ui.tournamentRound++;
          if (ui.tournamentRound >= ui.tournamentOpponents.length) {
            ui.tournamentActive = false;
            ui.screen = 'tournament';
          } else {
            const game = ui.menuGame ?? Game.Yugi;
            const opp = ui.tournamentOpponents[ui.tournamentRound] as Game;
            ui.duelGame = game;
            ui.duel = newDuel(game, opp, game, null, freshDuelSeed(ui));
            resetDuelFx(ui);
            ui.blindsAt = performance.now();
            ui.dealSounded = 0;
            ui.selectedCardId = null;
            ui.cardPopup = null;
            ui.screen = 'duel';
          }
        } else {
          ui.tournamentActive = false;
          ui.screen = 'tournament';
        }
      } else {
        ui.screen = ui.menuGame !== null ? 'menu' : 'select';
      }
      // The online room ends with the duel.
      if (ui.lan) { ui.lan.close(); ui.lan = null; ui.lanFocus = null; }
      ui.duel = null;
      ui.duelGame = null;
      ui.selectedCardId = null;
      ui.cardPopup = null;
      return;
    }
    runHumanAction(ui, { kind: 'nextPhase' }, () => nextPhase(duel));
  }
  if (key.toLowerCase() === 's' && ui.selectedCardId !== null && ui.duel !== null) {
    // Tecla S: setear la carta de la mano seleccionada (defensa boca abajo).
    const cardId = ui.selectedCardId;
    runHumanAction(ui, { kind: 'setMonster', cardId }, () => setMonster(ui.duel!, ui.duelGame ?? ui.duel!.turnPlayer, cardId));
    ui.selectedCardId = null;
  }
}
