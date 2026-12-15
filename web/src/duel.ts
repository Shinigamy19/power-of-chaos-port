// Power of Chaos â€” motor de duelo TypeScript puro (era 2003).
// ReimplementaciÃ³n independiente del port Android (poc_core C++). Sin WASM, sin reutilizar C++.
// Superficie: power-of-chaos-web/src/duel.ts â€” disjunta de power-of-chaos-android/.
import { Game } from './catalog.js';
import { getDeck, lookupCard, getCardName, getCardDef } from './content.js';
import { effectTable, EffectTiming, OpKind, EffectTarget, CardEffect, EffectRequirement } from './effects.js';
import { isFieldSpell, terrainDelta, terrainEffect } from './terrain.js';
import type { FxEvent } from './fx.js';
import { damageSceneIndex, damageVoice, opponentVoice, rivalActivationVoice } from './cut-in-voice.js';
import { actionLine, fusionLine } from './replay.js';
import { setFxStarRadius } from './set-fx.js';
import { DESTINY_BOARD_ID, hasDestinyWin, isDestinyId, nextSpiritMessage } from './destiny-board.js';
import { revealMessage } from './reveal.js';

// T37: las tablas de terreno se portan desde terrain.cpp en su propio
// archivo, pero el test las importa desde acÃ¡ (el contrato pÃºblico del motor).
export { isFieldSpell, terrainDelta, terrainEffect };

export const PHASES = ['Draw', 'Standby', 'Main1', 'Battle', 'Main2', 'End'] as const;
export type Phase = (typeof PHASES)[number];

export const MAX_HAND = 6;
export const MAX_FIELD = 5;
export const MAX_ST = 5;
// LP inicial del original: FUN_0054c570 escribe 8000 a ambos globals de LP
// (DAT_00a11944 / DAT_00a12698); el port Android usa 8000 (duel.cpp:58-60).
export const START_LP = 8000;

export interface CardInstance {
  id: number;
  owner: Game;
  zone: 'hand' | 'deck' | 'grave' | 'field' | 'removed';
  position: 'attack' | 'defense';
  faceUp: boolean;
  summoningSick: boolean; // no puede atacar ni cambiar de posiciÃ³n este turno
  attacked: boolean;      // ya atacÃ³ este turno
  tempAtk?: number;       // bonus temporal de ATK (Reinforcements, etc.)
  /** PenalizaciÃ³n permanente de ATK mientras la carta siga en campo (Zombyra). */
  atkPenalty?: number;
  tempDef?: number;       // bonus temporal de DEF
  setThisTurn?: boolean;  // seteado este turno (no puede voltearse)
  positionChanged?: boolean; // ya cambiÃ³ de posiciÃ³n este turno (mÃ¡x 1)
  effectUsed?: boolean;   // ya usÃ³ su efecto de campo este turno
  originalOwner?: Game;   // dueÃ±o original (control robado, Change of Heart)
  specialSummoned?: boolean; // InvocaciÃ³n Especial (Trap Hole no le responde)
  /** Invocado este turno, normal o especial (duel.cpp:931/1254/1740/2261/2368/3531). */
  summonedThisTurn?: boolean;
  /** Flip-summon este turno (duel.cpp:1020); Vengeful Bog Spirit lo bloquea. */
  flipSummonedThisTurn?: boolean;
  /** Bonus de ATK que los equips atados a este monstruo aportan (T24). */
  equipAtk?: number;
  /** Bonus de DEF que los equips atados a este monstruo aportan (T24). */
  equipDef?: number;
  /**
   * Attack-locked (Dark-Eyes Illusionist, duel.cpp:334/242-253): no puede
   * atacar mientras una fuente face-up lo mantenga (apply_monster_lock).
   */
  attackLocked?: boolean;
  /**
   * D11 (L96) Shadow Spell 1244: el monstruo atado no puede atacar (pero SÃ
   * cambiar de posiciÃ³n). Flag SEPARADO de attackLocked para que el sweep de
   * Dark-Eyes no lo limpie: su fuente es una trampa en la fila S/T.
   */
  shadowLocked?: boolean;
  /**
   * Fuente del attack-lock (lock_side/lock_zone, duel.cpp:323-337): el
   * monstruo que impide atacar a `lockTarget` mientras estÃ© boca arriba.
   */
  lockTarget?: CardInstance;
  /**
   * Circle-locked (Spellbinding Circle, duel.cpp:1994/3305): no puede
   * atacar NI cambiar de posiciÃ³n mientras la trampa atada estÃ© en el campo.
   */
  circleLocked?: boolean;
  /**
   * Trampa atada (bind_kind 1, duel.cpp:2863-2868): `undefined` = no es una
   * Spellbinding Circle, `null` = su objetivo ya no estÃ¡ (prÃ³ximo sweep la
   * envÃ­a al cementerio), objeto = monstruo bloqueado que la mantiene viva.
   */
  circleBound?: CardInstance | null;
  /**
   * D11 (L96) Shadow Spell 1244: el monstruo al que estÃ¡ atada (bind_kind 1,
   * 0x545620 con 0x4dc). Referencia al objeto, como circleBound; el sweep la
   * envÃ­a al cementerio cuando el objetivo sale del campo o se voltea.
   */
  shadowBound?: CardInstance;
  /**
   * Delta de terreno activo (terrain_atk/terrain_def, recompute_terrain
   * duel.cpp:513-537): lo aplica recomputeTerrain a los monstruos BOCARRIA
   * de ambos lados y lo deshace antes de recalcular; atkOf/defOf lo suman.
   */
  terrainAtk?: number;
  terrainDef?: number;
  /**
   * apply_slayer_debuff (duel.cpp:270-275): âˆ’500 ATK y DEF por cada
   * familiar Slate (1254..1256) que este monstruo destruyÃ³ en batalla;
   * permanece en el campo y lo re-aplica recomputeEquips en cada barrido.
   */
  slayerDebuff?: number;
  /**
   * Stim-Pack 1060 / Metalmorph 657: number of own Standby Phases that passed
   * while this equip stayed on the field. Incremented in standbyEffects.
   */
  standbyCount?: number;
  /**
   * D11 (L100) Dragonic Attack 1550: mientras el equip estÃ© atado a un
   * huÃ©sped Warrior cara arriba, el huÃ©sped se TRATA COMO Dragon. El original
   * reescribe el campo de raza del registro del huÃ©sped (FUN_00546e57:
   * `and word[host+2], 0xffe1; or 1`); acÃ¡ es un override que leen todos los
   * lectores de raza vÃ­a raceOf(). 0/ausente = raza impresa del catÃ¡logo.
   * recomputeEquips lo reinicia y lo vuelve a derivar, igual que equipAtk.
   */
  raceOverride?: number;
  /**
   * D11 (L106) Scroll of Bewitchment 1448: mientras el equip estÃ¡ atado a un
   * huÃ©sped cara arriba, el huÃ©sped se TRATA COMO el atributo elegido. El
   * original reescribe en el acto los bits de atributo del registro del
   * huÃ©sped (caso de stats 0x546db6: XOR de ((zone_state >> 11) & 7) << 5 en
   * word[host+2]); acÃ¡ es un override que leen los lectores de atributo vÃ­a
   * attributeOf(). 0/ausente = atributo impreso del catÃ¡logo.
   * recomputeEquips lo reinicia y lo vuelve a derivar, igual que raceOverride.
   */
  attrOverride?: number;
  /**
   * Solo en la carta de equip 1448 en la fila S/T: el atributo que su
   * controlador eligiÃ³ al activarla (1 Light .. 6 Wind). El original guarda
   * la elecciÃ³n en los bits 11..13 de la palabra de estado de la zona S/T
   * (el caso de stats 0x546db6 la lee de ahÃ­); el elegidor de activaciÃ³n no
   * estÃ¡ portado aÃºn, asÃ­ que ausente = reescritura inactiva.
   */
  attrChoice?: number;
  /**
   * Solo en la carta de equip 962 (7 Completed) en la fila S/T: la elecciÃ³n
   * ATK/DEF de su controlador al activarla (1 = ATK, 2 = DEF), leÃ­da por el
   * caso de stats 0x546c7e de los mismos bits de estado de zona. Ausente = sin
   * puntos. SÃ³lo un huÃ©sped Machine gana.
   */
  statChoice?: number;
  /**
   * Solo en cartas de equip en la fila S/T: el monstruo al que estÃ¡ atada
   * (bind_kind == 2, duel.cpp:63-67). Referencia al objeto del portador:
   * sobrevive splice/control (rebind_equips duel.cpp:412 queda implÃ­cito) y
   * el portador "ausente" se detecta por zone !== 'field'.
   */
  boundHost?: CardInstance;


  /**
   * D11: param del equip-from-trap (EquipFromTrap op.param):
   * 0=657 permanent, 1=1060 standby counter, 2=1550 race rewrite, 3=1313 no stat,
   * 4=1540 Gradius only, 5=71 force 0/2000, 6=1242 GY equip.
   * Usado por recomputeEquips para aplicar el efecto correcto.
   */
  equipParam?: number;}

export interface Player {
  game: Game;
  lp: number;
  deck: number[];        // ids, tope del mazo al final
  hand: CardInstance[];
  field: CardInstance[]; // mÃ¡x MAX_FIELD (fila de monstruos)
  st: CardInstance[];    // fila de magia/trampa (mÃ¡x MAX_ST)
  grave: number[];
  /**
   * Mazo de fusiÃ³n (ids): NO forma parte del mazo principal â€” ni se baraja
   * ni se roba (duel.hpp:203-205). Los resultados de las fusiones salen de
   * acÃ¡; lo instala set_fusion_deck en la creaciÃ³n del duelo (duel.cpp:3347,
   * poc_jni.cpp:425-426 desde los fusion_ids del mazo).
   */
  fusionDeck: number[];
  /**
   * Zona de campo del jugador (field_zone, duel.cpp:2404-2408): la carta de
   * campo activa de ESTE lado, cara arriba; la anterior sale al cementerio.
   */
  fieldZone?: CardInstance;
  /**
   * Una invocaciÃ³n normal (o set) ya se usÃ³ este turno
   * (normal_summoned_this_turn, duel.cpp:981/1038): el segundo intento del
   * MISMO turno se rechaza sin mutar nada; se limpia al pasar la mano
   * (clear_turn_flags, duel.cpp:131).
   */
  normalSummonedThisTurn?: boolean;
}

/**
 * Relinquished / Thousand-Eyes Restrict sosteniendo un monstruo rival
 * (duel.cpp HeldMonster: side/zone/source_id/owner/card). El web guarda la
 * FUENTE como referencia al objeto: los Ã­ndices del array compacto se
 * corren con splice, la identidad no.
 */
export interface HeldMonster {
  source: CardInstance; // el monstruo sostenedor en el campo
  owner: Game;          // dueÃ±o original del monstruo tomado (held_.owner)
  card: CardInstance;   // el monstruo tomado (fuera del campo)
  /** true (defecto) = Relinquished/TER: copia stats, guarda destrucciÃ³n y
   *  refleja daÃ±o. D11/1242 usa el MISMO almacenamiento pero NINGUNA de esas
   *  tres mecÃ¡nicas (sin decodificar), por eso lleva false. */
  relinquishedStyle?: boolean;
}

/** Ventana de respuesta abierta (T23).`trap` = contra-ventana anidada (Seven Tools). */
export interface DuelWindow {
  kind: 'summon' | 'attack' | 'self' | 'spell' | 'trap' | 'flip' | 'response';
  player: Game;
  cardId: number;
  owner: Game;
  targetId?: number;
  tactical?: boolean;
  open: boolean;
}

/** Códigos de error de acción (paridad con core::ActionError, duel.cpp:89-106). */
export enum ActionError {
  None = 0,
  DuelOver = 1,
  WrongPhase = 2,
  InvalidTarget = 3,
  NoEffect = 4,
  WindowOpen = 5,
  HandIndexOutOfRange = 6,
  ZoneFull = 7,
  NotEnoughLP = 8,
  InvalidCardType = 9,
}

export interface DuelState {
  turnPlayer: Game;
  phase: Phase;
  step: number;
  players: Map<Game, Player>;
  fieldCard?: number;    // id de carta de campo activa (opcional, S11)
  /**
   * true = aÃºn no terminÃ³ el primer turno del que ABRIO el duelo
   * (opening_turn_, duel.cpp:87 seteado en el arranque / 898 limpiado en el
   * primer end_turn).
   */
  openingTurn: boolean;
  /** Ãšltimo jugador en jugar una carta de campo (active_field_player_, duel.cpp:2409). */
  activeFieldPlayer?: Game;
  deckOut?: Game;        // jugador que no pudo robar (pierde)
  log: string[];         // historial de acciones para verificaciÃ³n
  /** Turnos restantes de bloqueo de ataque por jugador (Swords, Steelcage). */
  attackLocks: Record<number, number>;
  /** true = el primer turno bloqueado aÃºn no empezÃ³ (sin decremento, ver Android begin_turn). */
  attackLockPending: Record<number, boolean>;
  /** true = el jugador no recibe daÃ±o de batalla este turno (Waboku). */
  battleShield: Record<number, boolean>;
  /**
   * Ventana de respuesta abierta (T23): UNA a la vez, sin chain (era 2003,
   * duelo.cpp:514-516). Mientras existe, toda acciÃ³n ordinaria se rechaza
   * (ActionError::WindowOpen); solo activateSetTrap/activateSelfTrigger/
   * resolveTriggerWindow la responden.
   */
  window?: DuelWindow;
  /** Ventanas padre apiladas mientras se resuelve una contra-ventana (Seven Tools). */
  windowStack?: DuelWindow[];
  /** Ataques ya declarados este turno por jugador (duel.cpp attacks_this_turn_, The Dark Door). */
  attacksThisTurn: Record<number, number>;
  /** Cola FIFO de self-triggers pendientes (OnDestroyedSelf, duel.cpp:1109). */
  selfTriggers: { player: Game; cardId: number }[];
  /** Monstruos sostenidos por Relinquished/TER (T24, duel.cpp held_). */
  held: HeldMonster[];
  /**
   * Ganador fijo del duelo (winner_ del reference, duel.cpp:1161-1166):
   * lo setea check_life_points al llegar a 0 y la victoria por Exodia en el
   * robo (duel.cpp:120-124). Sin draws en este motor.
   */
  winner?: Game;
  /** Ids destruidos EN BATALLA este turno por jugador (battle_dead_, duel.cpp:787-788/1141). */
  battleDead: Record<number, number[]>;
  /** Gamble: el jugador pierde su prÃ³ximo turno (skip_next_turn_, duel.cpp:779-784). */
  skipNextTurn: Record<number, boolean>;
  /** Cola de resultados de moneda forzados (force_coin_results, duel.hpp:464). */
  forcedCoins?: number[];
  /** Player-facing messages (Android's original-dialog texts); the UI drains them like fxEvents. */
  notices?: string[];
  /** Coin tosses to animate (the exe's coin effect); consumed by the UI in order. */
  coinFx?: CoinToss[];
  /** Ataque pendiente cancelado por trampa (Magic Cylinder, T23). */
  pendingAttackCancelled?: boolean;
  /** Batalla en espera de que el dueÃ±o del flip elija objetivo (choose_flip_target). */
  pendingFlip?: { attackerPlayer: Game; attackerId: number; targetId: number; attackerAtk: number };
  /**
   * Hechizo pendiente de resoluciÃ³n mientras una contra-magia (Magic Jammer)
   * tiene abierta su ventana de respuesta. REA: handler 0x55aa80, pending type 0x16.
   * Guarda al jugador, id y choice para reanudar si se declina (como attack).
   */
  pendingSpell?: { player: Game; cardId: number; choice: number };
  /** Trampa activada pendiente mientras una contra-ventana (Seven Tools) decide. */
  pendingTrap?: { player: Game; cardId: number; choice: number; effect: CardEffect; card: CardInstance };
  /**
   *  /**
   * Ventana RESPONSE pendiente (REA S23): una activación (hechizo mano / trampa continua / trampa seteada)
   * espera a que el no-activador responda con Magic Jammer (vs hechizo) o Seven Tools (vs trampa).
   * Una a la vez, sin chain. Si se declina, la activación prosigue con `response_skip_open_`.
   */
  responsePending?: {
    active: boolean;
    source: 'handSpell' | 'continuousTrap' | 'setTrap';
    activator: Game;
    handIndex: number;
    choice: number;
    zone: number;
    pendingId: number;
    pendingIsSpell: boolean;
    hasSavedWindow: boolean;
    savedWindow?: DuelWindow;
  };
  /** Guarda exactamente UNA response window por activación (REA: response_skip_open_). */
  responseSkipOpen?: boolean;

 /**
   * T31: sink aditivo de eventos FX. Campo opcional para no romper el
   * contrato de DuelState: se inicializa perezosamente en fxPush. El UI lo
   * drena por índice (fxConsumed) y alimenta FxSystem.enqueue.
   */
  fxEvents?: FxEvent[];
  /**
   * T32: sink aditivo del log de acciones del replay. Campo opcional para no
   * romper el contrato de DuelState; se inicializa en newDuel y se llena en
   * los caminos de Ã©xito de cada acciÃ³n con `kind a b` / `fusion_summon`.
   * Paridad con Duel::actionLog_ del core (sin re-drive: solo se guarda texto).
   */
  replayActions?: string[];
  /**
   * D15: PRNG determinista del duelo (paridad con core `rng_`, duel.hpp:878).
   * Cuando existe, reemplaza a Math.random en TODO el motor: mismo seed ->
   * misma secuencia (barajados, monedas, dados, descartes al azar), asi un
   * replay guardado con su seed reproduce el duelo. Ausente = Math.random.
   */
  rng?: () => number;
  /**
   * Jugador que se rindió (surrender): el duelo termina pero NO cuenta como
   * victoria ni derrota en el progreso.
   */
  surrendered?: Game;
}

/** Tope del sink: evita crecimiento ilimitado sin correr el Ã­ndice consumido. */
const FX_EVENT_CAP = 512;

/** Tope del log de replay (paridad con la polÃ­tica de cola acotada del FX). */
const REPLAY_ACTION_CAP = 2048;

/**
 * T31 helper Ãºnico de escritura del sink. InicializaciÃ³n perezosa (el campo es
 * opcional) y append FIFO: el orden de emisiÃ³n es el orden de los log.push y el
 * UI consume por Ã­ndice estable. Sin dedupe: FxSystem aplica las polÃ­ticas de
 * cola (single/perZone/cutIn) aguas abajo.
 */
function fxPush(state: DuelState, ev: FxEvent): void {
  if (!state.fxEvents) state.fxEvents = [];
  if (state.fxEvents.length >= FX_EVENT_CAP) return;
  state.fxEvents.push(ev);
}

/**
 * T32 helper Ãºnico de escritura del sink de replay. InicializaciÃ³n perezosa
 * (el campo es opcional) y append FIFO, igual que fxPush. Recibe la lÃ­nea ya
 * formateada (actionLine / fusionLine) para que el formato viva en replay.ts.
 */
function replayRecord(state: DuelState, line: string): void {
  if (!state.replayActions) state.replayActions = [];
  if (state.replayActions.length >= REPLAY_ACTION_CAP) return;
  state.replayActions.push(line);
}

/**
 * Asiento 0 = primer jugador del duelo (el humano en el web), 1 = rival.
 * newDuel(game1, opponent) inserta al humano primero, asÃ­ que este mapeo
 * coincide con la convenciÃ³n side 0/1 de fx.ts.
 */
function fxSide(state: DuelState, game: Game): number {
  const keys = [...state.players.keys()];
  const idx = keys.indexOf(game);
  return idx <= 0 ? 0 : 1;
}

/** Tributos requeridos para invocar un monstruo por nivel. */
export function tributesFor(level: number): number {
  if (level >= 7) return 2;
  if (level >= 5) return 1;
  return 0;
}

export function gameName(game: Game): string {
  return game === Game.Yugi ? 'Yugi' : game === Game.Kaiba ? 'Kaiba' : 'Joey';
}

export function newPlayer(game: Game, deckIds: number[], fusionIds: number[] = [], rng?: () => number): Player {
  // El original baraja el mazo antes del duelo (Fisher-Yates). El mazo de
  // fusiÃ³n NO se baraja (duel.hpp:203-205).
  const deck = shuffleDeck([...deckIds], rng);
  return {
    game,
    lp: START_LP,
    deck,
    hand: [],
    field: [],
    st: [],
    grave: [],
    fusionDeck: [...fusionIds],
  };
}

/** Baraja in-place con Fisher-Yates (el RNG del motor). */
export function shuffleDeck(deck: number[], rng?: () => number): number[] {
  const random = rng ?? Math.random;
  for (let i = deck.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [deck[i], deck[j]] = [deck[j], deck[i]];
  }
  return deck;
}

/**
 * D15: RNG del original (el rand() del CRT de MSVC), REA-verificado en
 * Yugi_Pc.exe 0x585d62-0x585d81: `x = x*0x343fd + 0x269ec3` (32 bits) y
 * retorno `(x >> 16) & 0x7fff`. Mismo seed -> misma secuencia que el juego
 * original: un replay guardado con su seed reproduce barajados, monedas,
 * dados y descartes al azar. Devuelve [0,1) para los call sites existentes
 * (mapeo de distribucion uniforme aproximado: el original usa el entero).
 */
/** Generador del duelo: se llama como función y expone su estado de 32 bits (para checkpoints). */
export interface DuelRng {
  (): number;
  readonly state: number;
}

export function makeRng(seed: number): DuelRng {
  let holdrand = seed >>> 0;
  const next = (() => {
    holdrand = (Math.imul(holdrand, 0x343fd) + 0x269ec3) >>> 0;
    return ((holdrand >>> 16) & 0x7fff) / 0x8000;
  }) as DuelRng;
  Object.defineProperty(next, 'state', { get: () => holdrand });
  return next;
}

/** D15: el RNG del estado (seed del replay) o Math.random si no hay. */
function rand(state: DuelState): number {
  return state.rng ? state.rng() : Math.random();
}

/**
 * duel.cpp:873-882 (begin_turn): Draw -> robar carta -> Standby -> efectos ->
 * Main1 se procesa dentro del motor ANTES de devolver el control al jugador.
 * El humano nunca controla Draw/Standby: solo ve el banner. Por eso ambos
 * ports aterrizan en Main1, con invocar/setear disponibles desde el inicio.
 * `skipDraw` refleja `config_.first_player_skips_draw` del primer turno.
 */
export function beginTurn(state: DuelState, game: Game, skipDraw: boolean): void {
  state.phase = 'Draw';
  state.step = 0;
  if (!skipDraw) drawCards(state, game, 1);
  if (state.winner !== undefined) return;
  state.phase = 'Standby';
  standbyEffects(state, game);
  state.phase = 'Main1';
  queueOpponentStandbyTriggers(state);
  resetAiMemo(state);
}

/** One seat of an explicit-deck start: who plays and with which deck. */
export interface DuelSeatDeck {
  game: Game;
  deck: { main: number[]; fusion: number[] };
}

export function newDuel(
  game1: Game,
  game2: Game,
  first?: Game,
  rivalDeck?: { main: number[]; fusion: number[] } | null,
  seed?: number,
): DuelState {
  return newDuelFromDecks(
    [{ game: game1, deck: getDeck(game1) }, { game: game2, deck: rivalDeck ?? getDeck(game2) }],
    first ?? game1,
    seed,
  );
}

/**
 * Starts a duel from two explicit decks, in seat order: seats[0] enters the
 * players map first (side 0 of the fx events), exactly like game1 in newDuel.
 * Both peers of an online duel call this with the same seats, opening player
 * and seed, so they get identical states without depending on the local saved
 * decks. `newDuel` is this function with the decks resolved from local storage.
 */
export function newDuelFromDecks(
  seats: readonly [DuelSeatDeck, DuelSeatDeck],
  first?: Game,
  seed?: number,
): DuelState {
  const [seat1, seat2] = seats;
  const game1 = seat1.game;
  const game2 = seat2.game;
  // D15: seed opcional (replay). Sin seed el duelo sigue usando Math.random.
  const rng = seed !== undefined ? makeRng(seed) : undefined;
  const p1 = newPlayer(game1, seat1.deck.main, seat1.deck.fusion, rng);
  const p2 = newPlayer(game2, seat2.deck.main, seat2.deck.fusion, rng);
  const players = new Map<Game, Player>([
    [game1, p1],
    [game2, p2],
  ]);
  const firstPlayer = first ?? game1;
  const state: DuelState = {
    turnPlayer: firstPlayer,
    phase: 'Draw',
    step: 0,
    players,
    openingTurn: true, // opening_turn_ (duel.cpp:87): el turno del que abre
    log: [],
    attackLocks: {},
    attackLockPending: {},
    battleShield: {},
    attacksThisTurn: {},
    selfTriggers: [],
    held: [],
    battleDead: {},
    skipNextTurn: {},
    fxEvents: [],
    replayActions: [],
    rng,
  };
  // El reparto inicial NUNCA gana por Exodia (duel.cpp:78-81): la mano
  // completa se declara en el primer robo real (Draw Phase).
  drawCards(state, game1, 5, false);
  drawCards(state, game2, 5, false);
  state.log.push(`Duel started. ${gameName(firstPlayer)} goes first.`);
  // duel.cpp:873-882: el primer turno processa Draw/Standby y aterriza en Main1.
  beginTurn(state, firstPlayer, true);
  return state;
}

function playerOf(state: DuelState, game: Game): Player | undefined {
  return state.players.get(game);
}

function opponentOf(state: DuelState, game: Game): Player | undefined {
  for (const [key, player] of state.players) {
    if (key !== game) return player;
  }
  return undefined;
}

/** kExodiaPieces (duel.cpp:93): las cinco piezas del Prohibido. */
const EXODIA_PIECES_LIST = [16, 17, 18, 19, 20];

/** holds_all_exodia (duel.cpp:96-108): Â¿la mano tiene las cinco piezas? */
function holdsAllExodia(p: Player): boolean {
  for (const piece of EXODIA_PIECES_LIST) {
    if (!p.hand.some((c) => c.id === piece)) return false;
  }
  return true;
}

/**
 * draw_or_lose (duel.cpp:110-125): roba y, salvo en el reparto inicial
 * (checkExodia = false, duel.cpp:78-81), declara la victoria por Exodia
 * cuando la mano completa las cinco piezas (over_ + winner_ + exodia_victory_).
 */
export function drawCards(state: DuelState, game: Game, count: number, checkExodia = true): void {
  const p = playerOf(state, game);
  if (!p) return;
  for (let i = 0; i < count; i++) {
    if (state.winner !== undefined) return; // el duelo ya terminÃ³ (over_)
    if (p.deck.length === 0) {
      // No puede robar: deck-out, pierde (regla original).
      state.deckOut = game;
      state.log.push(`${gameName(game)} has no cards left to draw and loses.`);
      fxPush(state, { kind: 'Victory', side: fxSide(state, otherGame(state, game)) });
      return;
    }
    const id = p.deck.pop()!;
    // Solemn Wishes (duel.cpp:119-122): +500 LP en CADA robo del lado que
    // la controla cara arriba. Corre tras el robo y antes del lÃ­mite de mano
    // (la referencia siempre empuja a la mano, asÃ­ que el robo ocurriÃ³).
    if (continuousActiveFor(state, Continuous.SolemnWishes, game)) {
      p.lp += 500;
      state.log.push(`${gameName(game)} gains 500 LP from Solemn Wishes. LP: ${p.lp}.`);
    }
    if (p.hand.length < MAX_HAND) {
      p.hand.push({ id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
      state.log.push(`${gameName(game)} draws card ${getCardName(id)}. Hand: ${p.hand.length}/${MAX_HAND}.`);
      if (checkExodia && holdsAllExodia(p)) {
        state.winner = game;
        state.log.push(`${gameName(game)} holds all five pieces of Exodia and wins the Duel.`);
        fxPush(state, { kind: 'Exodia', side: fxSide(state, game) });
        fxPush(state, { kind: 'Victory', side: fxSide(state, game) });
        return;
      }
    } else {
      p.grave.push(id);
      state.log.push(`${gameName(game)} draws card ${getCardName(id)} but hand is full; sent to Grave.`);
    }
  }
}

export function normalSummon(state: DuelState, game: Game, cardId: number, position: 'attack' | 'defense' = 'attack', tributeZones: number[] = []): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:872)
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false; // WrongPhase (duel.cpp:982-983)
  if (state.turnPlayer !== game) return false; // players_[current_] (duel.cpp:985)
  const p = playerOf(state, game);
  if (!p) return false;
  // T36 (duel.cpp:980): una invocaciÃ³n normal por turno â€” el segundo
  // intento se rechaza ANTES de tocar mano, campo o Life Points.
  if (p.normalSummonedThisTurn) return false;
  // La invocaciÃ³n normal es solo para monstruos (KIND_SUMMON del engine).
  const def = lookupCard(cardId);
  if (def && (def.isSpell || def.isTrap)) return false;
  // Un monstruo ritual solo se invoca Especial con su magia ritual
  // (duel.cpp:901-902, "A ritual monster can only be Special Summoned with
  // its ritual spell").
  if (def && !def.isSpell && !def.isTrap && def.subtype === 'Ritual') return false;
  // Aqua Spirit / Garuda solo se invocan Especial (duel.cpp:930-931,
  // find_spirit en spirits.cpp:12): rechazo ANTES de pagar Chain Energy.
  if (SPIRIT_ATTRIBUTES[cardId] !== undefined) return false;
  const idx = p.hand.findIndex(c => c.id === cardId && c.zone === 'hand');
  if (idx === -1) return false;
  const tributes = tributesFor(def ? def.level : 4);
  // Si no se especifican zonas de tributo pero se necesitan, usar los primeros N
  // monstruos (comportamiento legacy para compatibilidad con tests).
  let resolvedZones = tributeZones;
  if (tributes > 0 && resolvedZones.length === 0) {
    resolvedZones = Array.from({ length: tributes }, (_, i) => i);
  }
  // Mask of Restrict (duel.cpp:994-996): si el nivel exige Tributo y la
  // mÃ¡scara estÃ¡ cara arriba en cualquier lado, nadie puede ofrecer uno â€”
  // rechazo ANTES de mutar mano, campo o Life Points.
  if (tributes > 0 && continuousActive(state, Continuous.MaskOfRestrict)) return false;
  // Validar tributos.
  if (tributes > 0) {
    if (resolvedZones.length !== tributes) return false;
    const uniqueZones = new Set(resolvedZones);
    if (uniqueZones.size !== resolvedZones.length) return false;
    for (const zone of resolvedZones) {
      if (zone < 0 || zone >= p.field.length || !p.field[zone]) return false;
    }
  } else {
    if (p.field.length >= MAX_FIELD) return false;
  }
  // Verificar espacio en campo.
  if (p.field.length - tributes + 1 > MAX_FIELD) return false;
  if (p.field.length < tributes) return false;

  // Chain Energy (duel.cpp:924): pago ANTES de mutar cualquier estado â€” un
  // rechazo deja la mano y los tributos intactos (la referencia paga despuÃ©s
  // de los tributos, duel.cpp:899-924; ver notas de T25).
  if (!payHandPlayCost(state, game)) return false;

  const card = p.hand.splice(idx, 1)[0];
  // Tributos: monstruos propios al cementerio (en orden inverso para no
  // invalidar Ã­ndices al borrar).
  const sortedZones = [...resolvedZones].sort((a, b) => b - a);
  if (sortedZones.length > 0) {
    fxPush(state, { kind: 'Tribute', side: fxSide(state, game), zones: [...resolvedZones] });
  }
  for (const zone of sortedZones) {
    const tribute = p.field[zone];
    if (tribute) {
      tribute.zone = 'grave';
      p.grave.push(tribute.id);
      p.field.splice(zone, 1);
      state.log.push(`${gameName(game)} tributes ${getCardName(tribute.id)}.`);
    }
  }
  card.zone = 'field';
  card.position = position;
  card.faceUp = true;
  card.summoningSick = true;
  card.attacked = false;
  card.summonedThisTurn = true; // duel.cpp:931
  p.field.push(card);
  p.normalSummonedThisTurn = true; // normal_summoned_this_turn (duel.cpp:1038)
  recomputeTerrain(state); // el nuevo monstruo siente el terreno (duel.cpp:1039)
  state.log.push(`${gameName(game)} Normal Summons card ${getCardName(cardId)} in ${position === 'attack' ? 'Attack' : 'Defense'} Position.`);
  fxPush(state, { kind: 'Summon', side: fxSide(state, game), zone: p.field.length - 1, cardId });
  // ReacciÃ³n o-series a la entrada de un monstruo fuerte (handlers 0x402090 /
  // 0x4023d0, Android CutInPresenter.kt:216-222): ATK >= 2000 en invocaciÃ³n
  // NORMAL. El bando humano usa o4; el rival usa o3 salvo en las invocaciones
  // signature, que tienen su propia escena `summon`.
  const humanSide = state.players.keys().next().value as Game | undefined;
  if (humanSide === Game.Yugi && getCardProps(cardId).atk >= STRONG_ATK) {
    const side = fxSide(state, game);
    const index = side === 0 ? 3 : (SIGNATURE_SUMMONS.has(cardId) ? -1 : 2);
    if (index >= 0) {
      const cycle = (state.fxEvents ?? []).filter(
        (e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o' && e.side === side,
      ).length;
      fxPush(state, { kind: 'CutIn', side, cardId, sceneKey: 'reaction_o', sceneIndex: index, voice: opponentVoice(index, cycle) });
    }
  }
  // T44 (CutInPresenter.kt:223-227): las invocaciones del bando humano no
  // animan; las del rival levantan la escena `summon` sÃ³lo en las 9 cartas
  // signature (la banda diagonal de animations.md:194-195).
  if (humanSide === Game.Yugi && game !== humanSide && SIGNATURE_SUMMONS.has(cardId)) {
    fxPush(state, { kind: 'CutIn', side: fxSide(state, game), cardId, sceneKey: 'summon', sceneIndex: 0 });
  }
  replayRecord(state, actionLine('summon', cardId, resolvedZones.reduce((m, z) => m | (1 << z), 0)));
  // T4b (duel.cpp:936-947): una invocaciÃ³n cara arriba abre la ventana
  // OnSummon del OPONENTE; la seteada boca abajo no es invocaciÃ³n para las
  // trampas. DespuÃ©s se drenan los self-triggers encolados.
  maybeOpenSummonWindow(state, game, card);
  // T4b (duel.cpp:1063-1071): una invocaciÃ³n cara arriba de Sonic Bird /
  // Senju encola su self-trigger (SearchDeckByKind) para su controlador; la
  // seteada boca abajo NO es invocaciÃ³n y no dispara.
  const summonFx = effectTable.find(card.id);
  if (summonFx && summonFx.timing === EffectTiming.OnSummonedSelf) {
    state.selfTriggers.push({ player: game, cardId: card.id });
  }
  openNextSelfTrigger(state);
  return true;
}

/** Coloca una magia/trampa boca abajo en su fila (KIND_SET_ST del engine). */
export function setSpellTrap(state: DuelState, game: Game, cardId: number): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:963)
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false; // WrongPhase (duel.cpp:1073-1074)
  if (state.turnPlayer !== game) return false; // players_[current_] (duel.cpp:1076)
  const p = playerOf(state, game);
  if (!p) return false;
  const def = lookupCard(cardId);
  if (!def || (!def.isSpell && !def.isTrap)) return false;
  const idx = p.hand.findIndex(c => c.id === cardId && c.zone === 'hand');
  if (idx === -1) return false;
  if (p.st.length >= MAX_ST) return false;
  // Chain Energy (duel.cpp:981): el set tambiÃ©n paga el costo de jugar de la mano.
  if (!payHandPlayCost(state, game)) return false;
  const card = p.hand.splice(idx, 1)[0];
  card.zone = 'field';
  card.position = 'defense';
  card.faceUp = false;
  card.summoningSick = true;
  card.attacked = false;
  card.setThisTurn = true;
  card.boundHost = undefined; // setear reutiliza la carta sin binding (duel.cpp:987-988)
  card.circleBound = undefined; // una trampa re-seteada no conserva el atado de cÃ­rculo
  p.st.push(card);
  state.log.push(`${gameName(game)} sets ${getCardName(cardId)} in the Spell/Trap row.`);
  fxPush(state, { kind: 'Set', side: fxSide(state, game), zone: p.st.length - 1, cardId, starRadius: setFxStarRadius(rand(state)) });
  replayRecord(state, actionLine('set_st', cardId, 0));
  return true;
}

export function setMonster(state: DuelState, game: Game, cardId: number, tributeZones: number[] = []): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:956-958 â†’ tribute_summon)
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false; // WrongPhase (duel.cpp:982-983)
  if (state.turnPlayer !== game) return false; // players_[current_] (duel.cpp:985)
  const p = playerOf(state, game);
  if (!p) return false;
  // T36 (duel.cpp:980/1002-1005): set comparte el flag de invocaciÃ³n â€” un
  // set en el mismo turno tambiÃ©n se rechaza sin mutar nada.
  if (p.normalSummonedThisTurn) return false;
  const def = lookupCard(cardId);
  if (def && (def.isSpell || def.isTrap)) return false;
  // Los espÃ­ritus tampoco se setean (comparten tribute_summon, duel.cpp:930-931).
  if (SPIRIT_ATTRIBUTES[cardId] !== undefined) return false;
  const idx = p.hand.findIndex(c => c.id === cardId && c.zone === 'hand');
  if (idx === -1) return false;
  const tributes = tributesFor(def ? def.level : 4);
  let resolvedZones = tributeZones;
  if (tributes > 0 && resolvedZones.length === 0) {
    resolvedZones = Array.from({ length: tributes }, (_, i) => i);
  }
  // Mask of Restrict (duel.cpp:994-996): set comparte tribute_summon â€” sin
  // Tributo no hay mÃ¡scara que bloquear; con Ã©l, el rechazo no muta nada.
  if (tributes > 0 && continuousActive(state, Continuous.MaskOfRestrict)) return false;
  if (tributes > 0) {
    if (resolvedZones.length !== tributes) return false;
    const uniqueZones = new Set(resolvedZones);
    if (uniqueZones.size !== resolvedZones.length) return false;
    for (const zone of resolvedZones) {
      if (zone < 0 || zone >= p.field.length || !p.field[zone]) return false;
    }
  }
  if (p.field.length - tributes + 1 > MAX_FIELD) return false;
  if (p.field.length < tributes) return false;

  // Chain Energy (duel.cpp:924): pago antes de mutar (ver normalSummon).
  if (!payHandPlayCost(state, game)) return false;

  const card = p.hand.splice(idx, 1)[0];
  const sortedZones = [...resolvedZones].sort((a, b) => b - a);
  if (sortedZones.length > 0) {
    fxPush(state, { kind: 'Tribute', side: fxSide(state, game), zones: [...resolvedZones] });
  }
  for (const zone of sortedZones) {
    const tribute = p.field[zone];
    if (tribute) {
      tribute.zone = 'grave';
      p.grave.push(tribute.id);
      p.field.splice(zone, 1);
      state.log.push(`${gameName(game)} tributes ${getCardName(tribute.id)}.`);
    }
  }
  card.zone = 'field';
  card.position = 'defense';
  // Light of Intervention (duel.cpp:1030-1036): nadie setea BOCARRIA â€” la
  // carta sale cara arriba en Defensa y CUENTA como invocaciÃ³n (set_this_turn
  // solo para el set real), con la ventana OnSummon que abre un summon cara
  // arriba (duel.cpp:1042).
  const faceDown = !continuousActive(state, Continuous.LightOfIntervention);
  card.faceUp = !faceDown;
  card.summoningSick = true;
  card.attacked = false;
  card.setThisTurn = faceDown;
  card.summonedThisTurn = true; // duel.cpp:931/1035 (set tambiÃ©n)
  p.field.push(card);
  p.normalSummonedThisTurn = true; // normal_summoned_this_turn (duel.cpp:1038)
  recomputeTerrain(state); // el set siente el terreno (duel.cpp:1039)
  state.log.push(faceDown
    ? `${gameName(game)} Sets a monster in Defense Position (face-down).`
    : `${gameName(game)} Sets a monster in Defense Position (face-up by Light of Intervention).`);
  fxPush(state, { kind: 'Set', side: fxSide(state, game), zone: p.field.length - 1, cardId, starRadius: setFxStarRadius(rand(state)) });
  replayRecord(state, actionLine('set_monster', cardId, resolvedZones.reduce((m, z) => m | (1 << z), 0)));
  if (!faceDown) {
    maybeOpenSummonWindow(state, game, card); // duel.cpp:1042
    // Light of Intervention (duel.cpp:1050-1071): un set forzado cara arriba
    // CUENTA como invocaciÃ³n â€” Sonic Bird / Senju encolan su self-trigger.
    const summonFx = effectTable.find(card.id);
    if (summonFx && summonFx.timing === EffectTiming.OnSummonedSelf) {
      state.selfTriggers.push({ player: game, cardId: card.id });
    }
    openNextSelfTrigger(state);
  }
  return true;
}

function getCardProps(id: number): { atk: number; def: number; level: number; attribute: number } {
  // Stats reales del catálogo generado (bin#/card_*.bin vía src/content.ts).
  const card = lookupCard(id);
  if (card) return { atk: card.atk, def: card.def, level: card.level, attribute: card.attribute ?? 0 };
  return { atk: 1000, def: 1000, level: 4, attribute: 0 };
}

export function atkOf(card: CardInstance): number {
  return Math.max(0, getCardProps(card.id).atk + (card.tempAtk ?? 0) + (card.equipAtk ?? 0) + (card.terrainAtk ?? 0) + (card.atkPenalty ?? 0));
}

export function defOf(card: CardInstance): number {
  return Math.max(0, getCardProps(card.id).def + (card.tempDef ?? 0) + (card.equipDef ?? 0) + (card.terrainDef ?? 0));
}

/**
 * D11 (L100): la raza que debe usar cualquier lector de raza â€” el override
 * vivo (Dragonic Attack 1550) o la raza impresa del catÃ¡logo. Espejo del
 * rewrite in-place del original (effective_race, duel.hpp) sin mutar el
 * catÃ¡logo.
 */
export function raceOf(card: CardInstance): number {
  return card.raceOverride ?? (getCardDef(card.id)?.typeCode ?? 0);
}

/**
 * Stats efectivos para la UI (T34): en el campo suma los bonus vigentes
 * (temp/equip/terreno vÃ­a atkOf/defOf); fuera del campo (mano, cementerio,
 * â€¦) solo el stat base del catÃ¡logo â€” ningÃºn modificador aplica off-field.
 * `state` verifica la pertenencia real a una fila de monstruos por identidad,
 * no solo el flag `zone`.
 */
export function cardAtk(state: DuelState, card: CardInstance): number {
  return onMonsterRow(state, card) ? atkOf(card) : getCardProps(card.id).atk;
}

export function cardDef(state: DuelState, card: CardInstance): number {
  return onMonsterRow(state, card) ? defOf(card) : getCardProps(card.id).def;
}

function onMonsterRow(state: DuelState, card: CardInstance): boolean {
  if (card.zone !== 'field') return false;
  for (const p of state.players.values()) {
    if (p.field.includes(card)) return true;
  }
  return false;
}

// ------------------------------------------------- motor de efectos (T22)

function otherGame(state: DuelState, game: Game): Game {
  for (const key of state.players.keys()) if (key !== game) return key;
  return game;
}

function isMonsterId(id: number): boolean {
  const def = lookupCard(id);
  return def !== null && !def.isSpell && !def.isTrap;
}

function isSpellId(id: number): boolean {
  const def = lookupCard(id);
  return def !== null && def.isSpell;
}

function isTrapId(id: number): boolean {
  const def = lookupCard(id);
  return def !== null && def.isTrap;
}

function duelOver(state: DuelState): boolean {
  return duelResult(state) !== 'ongoing';
}

/**
 * check_life_points (duel.cpp:1161-1166): con LP <= 0 el duelo termina y
 * GANA EL OTRO jugador â€” este motor no tiene empates ("a simultaneous 0 ends
 * with the opponent winning: no draws in this engine", duel.cpp:2116-2119).
 * `state.winner` guarda el Ãºltimo check, igual que winner_ (los checks con
 * guarda `if (!over_)` solo corren mientras no haya ganador).
 */
function checkLifePoints(state: DuelState, game: Game): void {
  const p = playerOf(state, game);
  if (p && p.lp <= 0) {
    const winner = otherGame(state, game);
    const firstWin = state.winner === undefined;
    state.winner = winner;
    if (firstWin) fxPush(state, { kind: 'Victory', side: fxSide(state, winner) });
  }
}

/**
 * toss_coin (duel.cpp:2261-2273): 0 = Cara, 1 = Cruz. Los resultados
 * forzados (force_coin_results, duel.hpp:464) se consumen primero; el log
 * anota el resultado y si la llamada acertÃ³ (zone = result + 2 cuando
 * call >= 0 y coincide, duel.cpp:2270-2271).
 */
/** One coin toss for the coin effect: where it starts and what each coin landed on. */
export interface CoinToss {
  game: Game;
  /** Monster zone of the card that tossed. */
  zone: number;
  /** One entry per coin, true = Heads. */
  faces: boolean[];
  /** The call (true = Heads); Barrel Dragon has none, its good outcome is Heads. */
  calledHeads: boolean;
}

/** CoinPresenter.message wording: one toss with a call gets a verdict, otherwise the faces are listed. */
export function coinNotice(results: number[], call: number): string {
  const face = (r: number) => (r === 0 ? 'Cara' : 'Cruz');
  if (call < 0 || results.length !== 1) return `Resultado: ${results.map(face).join(', ')}`;
  return `Salió ${face(results[0])}. ${results[0] === call ? '¡Acertaste!' : 'Fallaste.'}`;
}

function tossCoin(state: DuelState, owner: Game, sourceId: number, call: number): number {
  const forced = state.forcedCoins;
  const result = forced && forced.length > 0 ? (forced.shift()! & 1) : Math.floor(rand(state) * 2);
  const right = call >= 0 && call === result;
  state.log.push(
    `${gameName(owner)} tosses a coin for ${getCardName(sourceId)}: ${result === 0 ? 'Heads' : 'Tails'}` +
      (call >= 0 ? (right ? ' â€” the call was right.' : ' â€” the call was wrong.') : '.'),
  );
  return result;
}

/** force_coin_results (duel.hpp:464): API de prueba para outcomes de moneda. */
export function forceCoinResults(state: DuelState, results: number[]): void {
  state.forcedCoins = [...results];
}

/** Destruye el monstruo de la zona (Ã­ndice) y lo manda al cementerio. */
export function destroyMonster(state: DuelState, game: Game, index: number, byBattle = false): boolean {
  const p = playerOf(state, game);
  if (!p || index < 0 || index >= p.field.length) return false;
  const card = p.field[index];
  p.field.splice(index, 1);
  card.zone = 'grave';
  // T4 batch 6 (duel.cpp:1663-1667): a controlled monster goes to its OWNER's
  // graveyard, not the controller's.
  const graveOwner = playerOf(state, card.originalOwner ?? game) ?? p;
  graveOwner.grave.push(card.id);
  state.log.push(`${gameName(game)}'s ${getCardName(card.id)} is destroyed.`);
  fxPush(state, { kind: 'Destroy', side: fxSide(state, game), zone: index, cardId: card.id });
  // T4b-2 (duel.cpp:1096-1111): al morir en el campo, un monstruo con
  // efecto OnDestroyedSelf encola un trigger para SU CONTROLADOR. La
  // ventana NO se abre aquÃ­ (destroy_monster tambiÃ©n corre dentro de la
  // resoluciÃ³n de otra ventana, p. ej. Trap Hole): openNextSelfTrigger la
  // abre cuando la acciÃ³n actual termina, uniforme para batalla y efecto.
  const owner = card.originalOwner ?? game;
  // battle_dead_ (duel.cpp:1141): lo destruido EN BATALLA entra en la lista
  // de rescate de SU dueÃ±o hasta el prÃ³ximo cambio de turno.
  if (byBattle) (state.battleDead[owner] ??= []).push(card.id);
  const fx = effectTable.find(card.id);
  // Spear Cretin (1116) solo dispara una vez que fue volteado (duel.cpp:1105).
  const needsFlip = card.id === 1116 && !card.faceUp;
  if (fx && !needsFlip &&
      (fx.timing === EffectTiming.OnDestroyedSelf ||
       (byBattle && fx.timing === EffectTiming.OnBattleDestroyedSelf))) {
    state.selfTriggers.push({ player: owner, cardId: card.id });
  }
  // sweep_circles tras cada destrucciÃ³n (duel.cpp:1112): los equips del
  // portador muerto salen con su EquipLeave y stats se recalculan.
  sweepEquips(state);
  return true;
}

/** Devuelve el monstruo de la zona a la mano de su dueÃ±o (no es destrucciÃ³n). */
function returnMonsterToHand(state: DuelState, game: Game, index: number): boolean {
  const p = playerOf(state, game);
  if (!p || index < 0 || index >= p.field.length) return false;
  const card = p.field[index];
  p.field.splice(index, 1);
  const owner = playerOf(state, card.originalOwner ?? game) ?? p;
  card.zone = 'hand';
  card.faceUp = true;
  card.tempAtk = 0;
  card.tempDef = 0;
  card.equipAtk = 0; // un monstruo fuera del campo no conserva bonus (T24)
  card.equipDef = 0;
  card.terrainAtk = 0; // strip_temp_bonus + clear_field_marks (duel.cpp:150-181/261-268)
  card.terrainDef = 0;
  card.slayerDebuff = 0;
  card.originalOwner = undefined;
  // clear_field_marks (duel.cpp:258-265): fuera del campo no arrastra locks.
  card.attackLocked = false;
  card.shadowLocked = false;
  card.raceOverride = undefined;
  card.lockTarget = undefined;
  card.circleLocked = false;
  owner.hand.push(card);
  state.log.push(`${getCardName(card.id)} returns to ${gameName(owner.game)}'s hand.`);
  // sweep_circles tras el rebote (duel.cpp:3114): sus equips salen con Ã©l.
  sweepEquips(state);
  return true;
}

/** D11 (L91): el barrido compartido 0x557f60. Recorre ambos lados y destruye
 *  todo monstruo BOCA ARRIBA cuya raza coincide con `race` (o, con
 *  `requireEquip`, el que lleva al menos un Equip Card). Respeta el filtro
 *  0x550660: un Lord of D. (740) boca arriba protege a los Dragones, y The
 *  Legendary Fisherman 1326 / Deepsea Warrior 1329 son inmunes a Hechizos
 *  mientras Umi (333) es el campo activo. */
function sweepFaceUpBoard(state: DuelState, race: number, requireEquip: boolean): void {
  // Campo activo: el Ãºltimo jugado si sigue en juego, si no el que quede.
  let activeField = 0;
  const af = state.activeFieldPlayer !== undefined ? playerOf(state, state.activeFieldPlayer) : undefined;
  if (af && af.fieldZone) {
    activeField = af.fieldZone.id;
  } else {
    for (const p of state.players.values()) {
      if (p.fieldZone) { activeField = p.fieldZone.id; break; }
    }
  }
  // 0x543010: Â¿hay un Lord of D. (740) boca arriba en cualquier campo?
  let lordOfD = false;
  for (const p of state.players.values()) {
    if (p.field.some((c) => c.faceUp && c.id === 740)) { lordOfD = true; break; }
  }
  // Hosts con al menos un Equip Card atado (bind_kind == 2 / boundHost).
  const equipped = new Set<CardInstance>();
  for (const p of state.players.values()) {
    for (const c of p.st) if (c.boundHost) equipped.add(c.boundHost);
  }
  for (const [game, p] of state.players) {
    for (let z = p.field.length - 1; z >= 0; z--) {
      const card = p.field[z];
      if (!card.faceUp) continue;
      const typeCode = raceOf(card);
      // 0x54f910: un DragÃ³n boca arriba no es objetivo legal con Lord of D.
      if (typeCode === 1 && lordOfD) continue;
      // 0x54f9f0: 1326 / 1329 no son afectados por Hechizos con Umi activa.
      if (activeField === 333 && (card.id === 1326 || card.id === 1329)) continue;
      if (!requireEquip && typeCode !== race) continue;
      if (requireEquip && !equipped.has(card)) continue;
      destroyMonster(state, game, z);
    }
  }
}

/** Ãndice del monstruo con mayor ATK real (empates â†’ zona mÃ¡s baja). */
function strongestIndex(p: Player): number {
  let best = -1;
  let bestAtk = -1;
  for (let z = 0; z < p.field.length; z++) {
    const atk = atkOf(p.field[z]);
    if (atk > bestAtk) { bestAtk = atk; best = z; }
  }
  return best;
}

/** Ãndice del monstruo boca arriba con menor ATK (empates â†’ zona mÃ¡s baja). */
function lowestFaceUpIndex(p: Player): number {
  let best = -1;
  let bestAtk = 0;
  for (let z = 0; z < p.field.length; z++) {
    if (!p.field[z].faceUp) continue;
    const atk = getCardProps(p.field[z].id).atk;
    if (best < 0 || atk < bestAtk) { bestAtk = atk; best = z; }
  }
  return best;
}

/** Ãndice del monstruo con menor ATK (empates â†’ zona mÃ¡s baja). */
function weakestIndex(p: Player): number {
  let best = -1;
  let bestAtk = 0;
  for (let z = 0; z < p.field.length; z++) {
    const atk = getCardProps(p.field[z].id).atk;
    if (best < 0 || atk < bestAtk) { bestAtk = atk; best = z; }
  }
  return best;
}

/** Primera zona libre del campo (o -1). */
function freeZone(p: Player): number {
  return p.field.length < MAX_FIELD ? p.field.length : -1;
}

/**
 * Cambio de control compartido (Change of Heart 1027 / Magic-Arm Shield 990):
 * la carta conserva su dueÃ±o original y se le limpian los flags de turno para
 * que pueda atacar de inmediato. La devoluciÃ³n la hace returnBorrowedMonsters.
 * Sin bind/equip ni copia de stats (el original 990 nunca llama a 0x54c860).
 */
function takeControlOfMonster(state: DuelState, controller: Game, source: Game, zone: number): void {
  const oppP = playerOf(state, source)!;
  const ownP = playerOf(state, controller)!;
  const card = oppP.field.splice(zone, 1)[0];
  card.originalOwner = source;
  card.owner = controller;
  card.summoningSick = false;
  card.summonedThisTurn = false; // duel.cpp:1527
  card.attacked = false;
  ownP.field.push(card);
  // Los equips atados siguen al objeto (rebind_equips duel.cpp:412
  // implÃ­cito: la referencia no depende de Ã­ndice ni de lado). En cambio
  // held_ en Android estÃ¡ keyed por (lado, zona): mover la FUENTE invalida
  // su sostenido en el prÃ³ximo sweep, asÃ­ que se entierra al cambiar control.
  for (let i = state.held.length - 1; i >= 0; i--) {
    if (state.held[i].source !== card) continue;
    const held = state.held.splice(i, 1)[0];
    held.card.zone = 'grave';
    const gp = playerOf(state, held.owner);
    if (gp) gp.grave.push(held.card.id);
    state.log.push(`The held ${getCardName(held.card.id)} is sent to the Graveyard.`);
  }
  state.log.push(`${gameName(controller)} takes control of ${getCardName(card.id)}.`);
}

/**
 * rescue_candidates (duel.cpp:310-321): los ids destruidos EN BATALLA este
 * turno por `game` que aÃºn estÃ¡n en SU cementerio (cada ocurrencia consume
 * una copia; rescatados â†’ ya no son candidato).
 */
export function rescueCandidates(state: DuelState, game: Game): number[] {
  const p = playerOf(state, game);
  if (!p) return [];
  const out: number[] = [];
  const grave = [...p.grave];
  for (const id of state.battleDead[game] ?? []) {
    const i = grave.indexOf(id);
    if (i < 0) continue;
    grave.splice(i, 1);
    out.push(id);
  }
  return out;
}

/** Verifica la precondiciÃ³n de una magia activable desde la mano. */
export function requirementMet(state: DuelState, owner: Game, req?: EffectRequirement): boolean {
  if (!req) return true;
  const own = playerOf(state, owner);
  const opp = playerOf(state, otherGame(state, owner));
  if (!own || !opp) return false;
  const ownGyMonsters = own.grave.filter(isMonsterId).length;
  const oppGyMonsters = opp.grave.filter(isMonsterId).length;
  if ((req.ownMonsters ?? 0) > own.field.length) return false;
  if ((req.oppMonsters ?? 0) > opp.field.length) return false;
  if ((req.oppSpells ?? 0) > opp.st.filter((c) => isSpellId(c.id)).length) return false;
  if ((req.ownGyMonsters ?? 0) > ownGyMonsters) return false;
  if ((req.ownFreeMonsterZones ?? 0) > MAX_FIELD - own.field.length) return false;
  if (req.ownLpMin !== undefined && own.lp < req.ownLpMin) return false;
  if ((req.anyMonsters ?? 0) > own.field.length + opp.field.length) return false;
  // Ceasefire (FUN_00554010): al menos un monstruo boca abajo en cualquier lado.
  if ((req.anyFaceDownMonsters ?? 0) >
      own.field.filter((c) => !c.faceUp).length + opp.field.filter((c) => !c.faceUp).length) return false;
  if ((req.anyGyMonsters ?? 0) > ownGyMonsters + oppGyMonsters) return false;
  if (req.forbidFieldCard) {
    const onField = (p: Player) =>
      p.field.some((c) => c.id === req.forbidFieldCard) || p.st.some((c) => c.id === req.forbidFieldCard);
    if (onField(own) || onField(opp)) return false;
  }
  if ((req.oppFaceUpMonsters ?? 0) > opp.field.filter((c) => c.faceUp).length) return false;
  // D11 (L81), carta 1242: filtro 0x54fc80 = monstruo boca arriba en CUALQUIER
  // campo, y zona S/T libre propia (sÃ³lo se comprueba, no se ocupa).
  if ((req.anyFaceUpMonsters ?? 0) >
      own.field.filter((c) => c.faceUp).length + opp.field.filter((c) => c.faceUp).length) return false;
  if ((req.ownFreeSpellTrapZones ?? 0) > MAX_ST - own.st.length) return false;
  if ((req.anySpells ?? 0) > own.st.filter((c) => isSpellId(c.id)).length + opp.st.filter((c) => isSpellId(c.id)).length) return false;
  if ((req.faceUpTraps ?? 0) > own.st.filter((c) => c.faceUp && isTrapId(c.id)).length + opp.st.filter((c) => c.faceUp && isTrapId(c.id)).length) return false;
  // battle_dead_own (duel.cpp:2582-2585): al menos N candidatos reales.
  if ((req.battleDeadOwn ?? 0) > rescueCandidates(state, owner).length) return false;
  // Carta 1074: la MISMA enumeraciÃ³n que ve el elegidor, asÃ­ que "Activar"
  // no se ofrece cuando ningÃºn equip tiene un huÃ©sped diferente (FUN_0055c080).
  if ((req.ownEquipWithAltHost ?? 0) > 0 && equipTargets(state, owner, 1074).length === 0) return false;
  return true;
}

export interface TargetChoice {
  /** Valor de `choice` a pasar a activateHandSpell (1 + zona, o 1 + lado*5 + zona). */
  choice: number;
  /** Texto para la fila del popup de selecciÃ³n. */
  label: string;
}

/**
 * Enumera los targets legales que el jugador puede elegir para el efecto de
 * una carta (filtros +8 del original, duel-effect-facets.md). Devuelve [] para
 * efectos sin selecciÃ³n. La codificaciÃ³n de `choice` es la que entienden los
 * ops de resolveEffect: 1+zona (monstruos) o 1+lado*5+zona (S/T).
 */
export function targetChoices(state: DuelState, owner: Game, cardId: number): TargetChoice[] {
  // Las magias de equip NO viven en la EffectTable: el motor lista los huÃ©spedes
  // legales con equipTargets() (Android onActivateClicked / handTargets).
  if (findEquip(cardId) !== null) {
    return equipTargets(state, owner, cardId).map((code) => {
      const rel = Math.floor((code - 1) / 5);
      const zone = (code - 1) % 5;
      const side = rel === 0 ? owner : otherGame(state, owner);
      const p = playerOf(state, side);
      const name = p?.field[zone] ? getCardName(p.field[zone].id) : `#${code}`;
      return { choice: code, label: `${rel === 0 ? 'Propia' : 'Rival'}: ${name} (zona ${zone + 1})` };
    });
  }
  // Man-Eater Bug 500 / Hane-Hane 540 (filtro 0x5505b0): el dueÃ±o del flip
  // puede nombrar CUALQUIER monstruo en campo, propio o rival; code < 5 es
  // propio y >= 5 rival (choose_flip_target, duel.cpp:3486).
  if (cardId === 500 || cardId === 540) {
    const out: TargetChoice[] = [];
    for (const [rel, side] of [owner, otherGame(state, owner)].entries()) {
      const p = playerOf(state, side);
      if (!p) continue;
      for (let z = 0; z < p.field.length; z++) {
        const show = rel === 0 || p.field[z].faceUp;
        const name = show ? getCardName(p.field[z].id) : '?';
        out.push({ choice: 1 + rel * 5 + z, label: `${rel === 0 ? 'Propia' : 'Rival'}: ${name} (zona ${z + 1})` });
      }
    }
    return out;
  }
  const effect = effectTable.find(cardId);
  if (!effect) return [];
  const oppGame = otherGame(state, owner);
  const out: TargetChoice[] = [];
  for (const o of effect.ops) {
    switch (o.kind) {
      // Carta 1074: el elegidor es el MISMO hand-targets que los equips;
      // equipTargets(state, owner, 1074) ya excluye el huÃ©sped actual.
      case OpKind.MoveEquipToMonster: {
        // The card's exact prompt is UNDECODED (L58/L61): the 0x8a seen in the
        // handler is a replay EVENT id, not a dlg_textspa id, and the real
        // chooser dialog is driven by an unrelated UI state machine. Keep a
        // neutral label identical to Android instead of asserting a string
        // the binary does not attribute to card 1074.
        for (const code of equipTargets(state, owner, cardId)) {
          const rel = Math.floor((code - 1) / 5);
          const zone = (code - 1) % 5;
          const side = rel === 0 ? owner : otherGame(state, owner);
          const p = playerOf(state, side);
          const name = p?.field[zone] ? getCardName(p.field[zone].id) : `#${code}`;
          out.push({ choice: code, label: `Mover a ${rel === 0 ? 'Propia' : 'Rival'}: ${name} (zona ${zone + 1})` });
        }
        break;
      }
      case OpKind.OfferBothSidesOneMonster: {
        // Card 1059: the human picks ONE own monster with the SAME shape as
        // OfferOwnMonsters (choice = 1 + own-zone bit). The opponent's monster
        // is auto-picked by resolveEffect, so it is not offered here.
        const p = playerOf(state, owner)!;
        for (let z = 0; z < p.field.length; z++) {
          out.push({ choice: 1 + (1 << z), label: `Propia: ${getCardName(p.field[z].id)} (zona ${z + 1})` });
        }
        break;
      }
      case OpKind.PutDeckCardOnTop: {
        // Card 170 (L52): reuse the small anonymous chooser. The deck cards are
        // face-down to the player, so labels name POSITIONS from the top, never
        // card ids/names. choice = 1 + index (0 = top = web deck's last slot).
        const p = playerOf(state, owner)!;
        for (let i = 0; i < Math.min(5, p.deck.length); i++) {
          out.push({ choice: 1 + i, label: `Carta superior ${i + 1}` });
        }
        break;
      }
      case OpKind.EquipRivalMonster:
      case OpKind.DestroyStrongestOpponentMonster:
      case OpKind.ReturnStrongestOpponentToHand:
      case OpKind.TakeControlOfStrongestOpponentMonster: {
        const p = playerOf(state, oppGame)!;
        for (let z = 0; z < p.field.length; z++) {
          out.push({ choice: 1 + z, label: `${getCardName(p.field[z].id)} (zona ${z + 1})` });
        }
        break;
      }
      case OpKind.DestroyLowestAtkOpponentFaceUp: {
        const p = playerOf(state, oppGame)!;
        for (let z = 0; z < p.field.length; z++) {
          if (p.field[z].faceUp) out.push({ choice: 1 + z, label: `${getCardName(p.field[z].id)} (zona ${z + 1})` });
        }
        break;
      }
      case OpKind.DestroyFirstOpponentSpell: {
        const wantTrap = o.param === 1;
        for (const [side, g] of [[1, oppGame], [0, owner]] as const) {
          const p = playerOf(state, g)!;
          for (let z = 0; z < p.st.length; z++) {
            const c = p.st[z];
            if (wantTrap ? isTrapId(c.id) : isSpellId(c.id)) {
              out.push({ choice: 1 + side * 5 + z, label: `${side === 1 ? 'Rival' : 'Propia'}: ${getCardName(c.id)}` });
            }
          }
        }
        break;
      }
      case OpKind.DestroyFaceUpTrap: {
        for (const [side, g] of [[1, oppGame], [0, owner]] as const) {
          const p = playerOf(state, g)!;
          for (let z = 0; z < p.st.length; z++) {
            const c = p.st[z];
            if (c.faceUp && isTrapId(c.id)) {
              out.push({ choice: 1 + side * 5 + z, label: `${side === 1 ? 'Rival' : 'Propia'}: ${getCardName(c.id)}` });
            }
          }
        }
        break;
      }
    }
  }
  return out;
}

export interface EffectRun {
  /** ElecciÃ³n del jugador (codificaciÃ³n por op, ver effects.hpp). */
  choice?: number;
  /** Id de la carta cuyo efecto resuelve (SpecialSummonSameNameFromDeck). */
  sourceId?: number;
  /** Ãndice de la carta fuente en el campo del controller (ops de campo). */
  sourceIndex?: number;
  /** D12/Spear Cretin: jugador que respondiÃ³ la ventana (elige su propio GY). */
  pickPlayer?: Game;
  /**choice del flip usa bit de lado (core choose_flip_target): <5 propio, >=5 rival. */
  flipChoice?: boolean;
  /** D11 (L81): la carta de la mano que OpKind.EquipSelfAsHeldMonster guarda
   *  en `held` (no hay lookup de catÃ¡logo para reconstruir su instancia). */
  heldCard?: CardInstance;

  /** Zona S/T de la trampa activada (para equip-from-trap). */
  zone?: number;
}

/**
 * Resuelve una lista de ops de forma inmediata y completa (sin chain, igual
 * que el engine era-2003). Devuelve la zona de invocaciÃ³n especial o -1.
 */
export function resolveEffect(state: DuelState, owner: Game, effect: CardEffect, choice = 0, run: EffectRun = {}): number {
  const oppGame = otherGame(state, owner);
  let revivedZone = -1;
  // Un solo cue `Reborn` por resoluciÃ³n que invoca por efecto (Scapegoat
  // invoca 4 tokens en 4 ops: una sola seÃ±al, no cuatro). Se arma cuando una
  // carta llega al campo y se emite al final, sin tocar revivedZone (que es el
  // valor de retorno del motor y decide ventanas de invocaciÃ³n).
  let summonCue: { game: Game; zone: number; cardId: number } | null = null;
  let lastOfferedAtk = 0;
  // FUN_0054e250: si una carta de Destiny sale del campo con la Junta activa,
  // las demÃ¡s tambiÃ©n van al cementerio. Se compara antes/despuÃ©s de los ops
  // para no tener que interceptar cada ruta de borrado de S/T.
  const destinyBefore = new Map<Game, number[]>();
  for (const g of [owner, oppGame]) {
    const pl = playerOf(state, g);
    destinyBefore.set(g, pl ? pl.st.map((c) => c.id).filter(isDestinyId) : []);
  }
  const choiceCode = choice - 1; // 0 = sin elecciÃ³n
  // choose_flip_target (duel.cpp:3486): code < 5 = lado del flippeado, >= 5 rival.
  const flipTarget = (): { game: Game; zone: number } => choiceCode >= 5
    ? { game: oppGame, zone: choiceCode % 5 }
    : { game: owner, zone: choiceCode };

  for (const o of effect.ops) {
    if (duelOver(state)) break; // deck-out o LP 0 a mitad del efecto
    switch (o.kind) {
      case OpKind.Draw: {
        const target = o.target === EffectTarget.Opponent ? oppGame : owner;
        drawCards(state, target, o.param);
        break;
      }
      case OpKind.DestroyAllMonsters: {
        for (const g of [owner, oppGame]) {
          const p = playerOf(state, g)!;
          for (let z = p.field.length - 1; z >= 0; z--) destroyMonster(state, g, z);
        }
        break;
      }
      case OpKind.DestroyOpponentMonsters: {
        const p = playerOf(state, oppGame)!;
        for (let z = p.field.length - 1; z >= 0; z--) {
          // param 1 = solo posiciÃ³n de ataque (Mirror Force); los boca abajo
          // estÃ¡n en defensa, asÃ­ que el test de posiciÃ³n tambiÃ©n los excluye.
          if (o.param === 1 && p.field[z].position !== 'attack') continue;
          destroyMonster(state, oppGame, z);
        }
        break;
      }
      case OpKind.DestroySummonedMonster: {
        // Contexto de ventana: el monstruo nombrado por la ventana OnSummon.
        const w = state.window;
        if (w && w.kind === 'summon') {
          const p = playerOf(state, w.player);
          if (p) {
            const idx = p.field.findIndex((c) => c.id === w.cardId);
            if (idx >= 0) destroyMonster(state, w.player, idx);
          }
        }
        break;
      }
      case OpKind.SpecialSummonToken: {
        // Scapegoat (duel.cpp:1573-1594): Sheep Token 1922 en la primera zona
        // libre, en Defensa, como invocaciÃ³n por efecto. El requirement ya
        // garantiza 4 zonas; si el campo se llenÃ³, no-op defensivo.
        const p = playerOf(state, owner)!;
        const zone = freeZone(p);
        if (zone < 0) break;
        p.field.push({
          id: 1922, owner, zone: 'field', position: 'defense', faceUp: true,
          summoningSick: false, attacked: false, specialSummoned: true,
          summonedThisTurn: true,
        });
        const token = p.field[p.field.length - 1];
        if (summonCue === null) summonCue = { game: owner, zone, cardId: 1922 };
        maybeOpenSummonWindow(state, owner, token);
        recomputeTerrain(state); // duel.cpp:2098
        break;
      }
      case OpKind.SpecialSummonFromGraveyard: {
        const p = playerOf(state, owner)!;
        // ElecciÃ³n: code = choice-1; bit 2 = cementerio rival; bits 2+ =
        // Ã­ndice; bit 0 = defensa. Sin elecciÃ³n: el primer monstruo propio.
        const chosen = choice !== 0;
        const fromOpp = chosen && (choiceCode & 2) !== 0;
        const source = playerOf(state, fromOpp ? oppGame : owner)!;
        let index = -1;
        if (chosen) {
          const i = choiceCode >> 2;
          if (i < source.grave.length && isMonsterId(source.grave[i])) index = i;
        } else {
          index = source.grave.findIndex(isMonsterId);
        }
        if (index < 0) break; // sin monstruo: no-op
        const zone = freeZone(p);
        if (zone < 0) break; // campo lleno: no-op
        const id = source.grave.splice(index, 1)[0];
        const card: CardInstance = {
          id, owner, zone: 'field',
          position: chosen && (choiceCode & 1) !== 0 ? 'defense' : 'attack',
          faceUp: true, summoningSick: false, attacked: false, specialSummoned: true,
          summonedThisTurn: true, // duel.cpp:1254
        };
        p.field.push(card);
        revivedZone = zone;
        if (summonCue === null) summonCue = { game: owner, zone, cardId: id };
        state.log.push(`${gameName(owner)} Special Summons ${getCardName(id)} from the Graveyard.`);
        // Card of Safe Return (duel.cpp:1377): la resurrecciÃ³n desde el
        // cementerio roba 1 carta al controller de la carta continua.
        if (continuousActiveFor(state, Continuous.CardOfSafeReturn, owner)) {
          drawCards(state, owner, 1);
        }
        break;
      }
      case OpKind.SearchDeckById: {
        const p = playerOf(state, owner)!;
        // param != 0: primera carta con ese id; param == 0: el primer
        // monstruo desde el tope del mazo (el tope es el final del array).
        let found = -1;
        for (let i = p.deck.length - 1; i >= 0; i--) {
          if (o.param === 0 ? isMonsterId(p.deck[i]) : p.deck[i] === o.param) { found = i; break; }
        }
        if (found < 0) break; // no estÃ¡: no-op
        const id = p.deck.splice(found, 1)[0];
        p.hand.push({ id, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
        state.log.push(`${gameName(owner)} adds ${getCardName(id)} from the Deck to the hand.`);
        break;
      }
      case OpKind.DiscardRandom: {
        const discardSide = (g: Game) => {
          const p = playerOf(state, g)!;
          for (let i = 0; i < o.param && p.hand.length > 0; i++) {
            const idx = Math.floor(rand(state) * p.hand.length);
            const card = p.hand.splice(idx, 1)[0];
            card.zone = 'grave';
            p.grave.push(card.id);
            state.log.push(`${gameName(g)} discards ${getCardName(card.id)}.`);
            thornDiscard(state, g, 1); // Magic Thorn por carta (duel.cpp:1413)
          }
        };
        if (o.target === EffectTarget.Both) { discardSide(owner); discardSide(oppGame); }
        else discardSide(o.target === EffectTarget.Opponent ? oppGame : owner);
        break;
      }
      case OpKind.DiscardHandDraw: {
        // Descarta TODA la mano y roba de vuelta la misma cantidad.
        const roundTrip = (g: Game) => {
          const p = playerOf(state, g)!;
          const count = p.hand.length;
          for (const card of p.hand) { card.zone = 'grave'; p.grave.push(card.id); }
          p.hand = [];
          thornDiscard(state, g, count); // Magic Thorn por la mano completa (duel.cpp:1439)
          drawCards(state, g, count);
        };
        if (o.target === EffectTarget.Both) {
          roundTrip(owner);
          if (!duelOver(state)) roundTrip(oppGame);
        } else {
          roundTrip(o.target === EffectTarget.Opponent ? oppGame : owner);
        }
        break;
      }
      case OpKind.AttackLock: {
        // Bloquea al lado nombrado por `param` de SUS propios turnos; 0 limpia.
        const setLock = (g: Game) => {
          state.attackLocks[g] = o.param;
          state.attackLockPending[g] = o.param > 0;
        };
        if (o.target === EffectTarget.Both) { setLock(owner); setLock(oppGame); }
        else setLock(o.target === EffectTarget.Opponent ? oppGame : owner);
        state.log.push(`${gameName(owner)}'s effect locks attacking for ${o.param} turn(s).`);
        break;
      }
      case OpKind.RemoveFaceDownOpponent: {
        // Exilia los monstruos BOCABAJO del lado nombrado: la zona se limpia
        // sin tocar cementerio (no es destrucciÃ³n, no dispara triggers).
        const g = o.target === EffectTarget.Self ? owner : oppGame;
        const p = playerOf(state, g)!;
        p.field = p.field.filter((c) => !c.faceUp);
        break;
      }
      case OpKind.SearchDeckByMaxAtk: {
        // Monstruo mÃ¡s fuerte DEL MAZO PROPIO con ATK <= param*10; empates
        // conservan el primero en orden del mazo (estricto >).
        const p = playerOf(state, owner)!;
        const threshold = o.param * 10;
        let best = -1;
        let bestAtk = -1;
        for (let i = p.deck.length - 1; i >= 0; i--) {
          const id = p.deck[i];
          if (!isMonsterId(id)) continue;
          const atk = lookupCard(id)?.atk ?? 0;
          if (atk > threshold) continue;
          if (best < 0 || atk > bestAtk) { bestAtk = atk; best = i; }
        }
        if (best < 0) break; // nada califica
        const id = p.deck.splice(best, 1)[0];
        p.hand.push({ id, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
        state.log.push(`${gameName(owner)} adds ${getCardName(id)} from the Deck to the hand.`);
        break;
      }
      case OpKind.DestroyStrongestOpponentMonster: {
        // MAYOR ATK real de cualquier posiciÃ³n (los set cuentan); empates â†’
        // zona mÃ¡s baja; no-op con campo vacÃ­o. Con choice del jugador se
        // respeta la zona elegida; los flips permiten cualquiera de los dos lados.
        let side = oppGame;
        let best = -1;
        if (choice !== 0) {
          const t = run.flipChoice ? flipTarget() : { game: oppGame, zone: choiceCode };
          const p = playerOf(state, t.game)!;
          side = t.game;
          if (t.zone >= 0 && t.zone < p.field.length) best = t.zone;
        } else {
          // Core (duel.cpp:2021-2042): strongest by PRINTED ATK, ties to lowest zone.
          const oppP = playerOf(state, oppGame)!;
          let bestAtk = -1;
          for (let z = 0; z < oppP.field.length; z++) {
            const atk = getCardProps(oppP.field[z].id).atk;
            if (atk > bestAtk) { bestAtk = atk; best = z; }
          }
          if (oppP.field.length === 0) best = -1;
        }
        if (best >= 0) destroyMonster(state, side, best);
        break;
      }
      case OpKind.RollDiceBoost: {
        // Graceful/Skull Dice: 1d6 Ã— param sobre ATK y DEF de todos los
        // monstruos del bando nombrado, hasta el fin del turno (tempAtk/Def
        // se limpian en endTurn). Los monstruos invocados despuÃ©s no se ven
        // afectados: no tenÃ­an el bonus al resolver.
        const roll = 1 + Math.floor(rand(state) * 6);
        const delta = roll * o.param;
        const g = o.target === EffectTarget.Opponent ? oppGame : owner;
        const target = playerOf(state, g);
        state.log.push(`${gameName(owner)} rolls a ${roll} on a die.`);
        fxPush(state, { kind: 'Dice', side: fxSide(state, owner), amount: roll });
        if (target) {
          for (const card of target.field) {
            card.tempAtk = Math.max(-getCardProps(card.id).atk, (card.tempAtk ?? 0)
              + (o.target === EffectTarget.Opponent ? -delta : delta));
            card.tempDef = Math.max(-getCardProps(card.id).def, (card.tempDef ?? 0)
              + (o.target === EffectTarget.Opponent ? -delta : delta));
          }
        }
        break;
      }
      case OpKind.PayLife: {
        // Coste pagado ANTES del resto del efecto (duel.cpp:1564-1571).
        playerOf(state, owner)!.lp -= o.param;
        checkLifePoints(state, owner);
        break;
      }
      case OpKind.GainLife: {
        for (const g of [owner, oppGame]) {
          const hit = o.target === EffectTarget.Both || (o.target === EffectTarget.Opponent ? g === oppGame : g === owner);
          if (hit) playerOf(state, g)!.lp += o.param;
        }
        break;
      }
      case OpKind.DealDamage: {
        for (const g of [owner, oppGame]) {
          const hit = o.target === EffectTarget.Both || (o.target === EffectTarget.Opponent ? g === oppGame : g === owner);
          if (!hit) continue;
          const p = playerOf(state, g)!;
          p.lp -= o.param;
          state.log.push(`${gameName(g)} takes ${o.param} damage. LP: ${p.lp}.`);
          checkLifePoints(state, g); // duel.cpp:1470-1477
        }
        break;
      }
      case OpKind.ShieldBattleDamageThisTurn: {
        state.battleShield[owner] = true;
        break;
      }
      case OpKind.DestroyLowestAtkOpponentFaceUp: {
        // Fissure: solo boca arriba, MENOR ATK; empates â†’ zona mÃ¡s baja.
        // Con choice se respeta la zona elegida, que debe estar boca arriba.
        const p = playerOf(state, oppGame)!;
        const lowest = choice !== 0
          ? (choiceCode >= 0 && choiceCode < p.field.length && p.field[choiceCode].faceUp ? choiceCode : -1)
          : lowestFaceUpIndex(p);
        if (lowest >= 0) destroyMonster(state, oppGame, lowest);
        break;
      }
      case OpKind.ReturnStrongestOpponentToHand: {
        // Hane-Hane: con choice se respeta la zona elegida (filtro 0x5505b0),
        // que en un flip puede ser de cualquier lado.
        let side = oppGame;
        let best = -1;
        if (choice !== 0) {
          const t = run.flipChoice ? flipTarget() : { game: oppGame, zone: choiceCode };
          const p = playerOf(state, t.game)!;
          side = t.game;
          if (t.zone >= 0 && t.zone < p.field.length) best = t.zone;
        } else {
          // Core (duel.cpp:2164-2178): strongest by PRINTED ATK, ties to lowest zone.
          const oppP = playerOf(state, oppGame)!;
          let bestAtk = -1;
          for (let z = 0; z < oppP.field.length; z++) {
            const atk = getCardProps(oppP.field[z].id).atk;
            if (atk > bestAtk) { bestAtk = atk; best = z; }
          }
          if (oppP.field.length === 0) best = -1;
        }
        if (best >= 0) returnMonsterToHand(state, side, best);
        break;
      }
      case OpKind.ReturnFirstSpellFromGyToHand:
      case OpKind.ReturnFirstTrapFromGyToHand: {
        // Cementerio PROPIO, primera carta del tipo (GY = mÃ¡s viejo al frente).
        const wantTrap = o.kind === OpKind.ReturnFirstTrapFromGyToHand;
        const p = playerOf(state, owner)!;
        const idx = p.grave.findIndex((id) => (wantTrap ? isTrapId(id) : isSpellId(id)));
        if (idx < 0) break;
        const id = p.grave.splice(idx, 1)[0];
        p.hand.push({ id, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
        state.log.push(`${gameName(owner)} returns ${getCardName(id)} from the Graveyard to the hand.`);
        break;
      }
      case OpKind.TakeControlOfStrongestOpponentMonster: {
        // El monstruo rival mÃ¡s fuerte pasa a la primera zona libre propia.
        const oppP = playerOf(state, oppGame)!;
        const ownP = playerOf(state, owner)!;
        let best = -1;
        if (choice !== 0) {
          const z = choiceCode;
          if (z >= 0 && z < oppP.field.length) best = z;
        } else {
          let bestAtk = -1;
          for (let z = 0; z < oppP.field.length; z++) {
            const card = oppP.field[z];
            // Core (duel.cpp:2198-2218): param != 0 filters face-up + race match.
            if (o.param !== 0) {
              if (!card.faceUp) continue;
              const race = raceOf(card);
              if (race !== o.param) continue;
            }
            const atk = getCardProps(card.id).atk;
            if (atk > bestAtk) { bestAtk = atk; best = z; }
          }
        }
        const zone = freeZone(ownP);
        if (best < 0 || zone < 0) break;
        takeControlOfMonster(state, owner, oppGame, best);
        break;
      }
      case OpKind.TakeControlOtherOpponentMonster: {
        // D11: Magic-Arm Shield 990. La ventana de ataque guarda al atacante
        // como `w.cardId` de `w.player` (no hay Ã­ndice de zona en el web): esa
        // carta NO puede elegirse, igual que los boca abajo. El mÃ¡s fuerte de
        // los demÃ¡s pasa a la primera zona libre propia; empate = zona mÃ¡s
        // baja. Sin zona libre o sin candidato no hace nada.
        const oppP = playerOf(state, oppGame)!;
        const ownP = playerOf(state, owner)!;
        const w = state.window;
        let skipZone = -1;
        if (w && w.kind === 'attack' && w.player === oppGame) {
          skipZone = playerOf(state, w.player)?.field.findIndex(
            (c) => c.id === w.cardId && c.faceUp && c.position === 'attack') ?? -1;
        }
        let best = -1;
        let bestAtk = -1;
        for (let z = 0; z < oppP.field.length; z++) {
          const card = oppP.field[z];
          if (!card.faceUp || z === skipZone) continue;
          const atk = getCardProps(card.id).atk;
          if (atk > bestAtk) { bestAtk = atk; best = z; }
        }
        if (best < 0 || freeZone(ownP) < 0) break;
        takeControlOfMonster(state, owner, oppGame, best);
        break;
      }
      case OpKind.DestroyOwnWeakestMonsters: {
        // Los N monstruos mÃ¡s dÃ©biles del controller al cementerio.
        const p = playerOf(state, owner)!;
        for (let n = 0; n < o.param; n++) {
          const worst = weakestIndex(p);
          if (worst < 0) break;
          destroyMonster(state, owner, worst);
        }
        break;
      }
      case OpKind.DestroyFirstOpponentSpell: {
        // De-Spell / Armed Ninja / Reaper. param 1 = versiÃ³n Trampa.
        // ElecciÃ³n: 1 + lado*5 + zona (lado 0 = fila propia). Sin elecciÃ³n:
        // la primera Spell de la fila rival, si no de la propia.
        const wantTrap = o.param === 1;
        let side: Game | null = null;
        let zone = -1;
        if (choice !== 0) {
          side = choiceCode >= 5 ? oppGame : owner;
          zone = choiceCode % 5;
        } else {
          for (const g of [oppGame, owner]) {
            const p = playerOf(state, g)!;
            const idx = p.st.findIndex((c) => (wantTrap ? isTrapId(c.id) : isSpellId(c.id)));
            if (idx >= 0) { side = g; zone = idx; break; }
          }
        }
        if (side === null || zone < 0) break;
        const p = playerOf(state, side)!;
        if (zone >= p.st.length) break;
        const card = p.st[zone];
        if (wantTrap ? isTrapId(card.id) : isSpellId(card.id)) {
          p.st.splice(zone, 1);
          card.zone = 'grave';
          p.grave.push(card.id);
          state.log.push(`${getCardName(card.id)} is destroyed.`);
        } else {
          card.faceUp = false; // se voltea y setea de nuevo, no se activa
        }
        break;
      }
      case OpKind.SpecialSummonFromDeckByAttribute:
      case OpKind.SpecialSummonSameNameFromDeck: {
        const p = playerOf(state, owner)!;
        const place = (deckIndex: number, faceDown: boolean): boolean => {
          const zone = freeZone(p);
          if (zone < 0) return false;
          const id = p.deck.splice(deckIndex, 1)[0];
          p.field.push({
            id, owner, zone: 'field',
            position: faceDown ? 'defense' : 'attack',
            faceUp: !faceDown, summoningSick: false, attacked: false, specialSummoned: true,
            summonedThisTurn: true, // duel.cpp:1623
          });
          if (!faceDown) revivedZone = zone;
          if (summonCue === null) summonCue = { game: owner, zone, cardId: id };
          state.log.push(`${gameName(owner)} Special Summons ${getCardName(id)}${faceDown ? ' face-down' : ''}.`);
          return true;
        };
        if (o.kind === OpKind.SpecialSummonFromDeckByAttribute) {
          const attribute = Math.floor(o.param / 1000);
          const limit = (o.param % 1000) * 10;
          let best = -1;
          let bestAtk = -1;
          for (let i = 0; i < p.deck.length; i++) {
            const def = lookupCard(p.deck[i]);
            if (!def || def.isSpell || def.isTrap) continue;
            if (def.attribute !== attribute || def.atk > limit) continue;
            if (best < 0 || def.atk > bestAtk) { bestAtk = def.atk; best = i; }
          }
          if (best >= 0) place(best, false);
        } else {
          // Mismo nombre que la carta fuente del trigger.
          const sourceId = run.sourceId;
          if (sourceId === undefined) break;
          for (;;) {
            const found = p.deck.lastIndexOf(sourceId);
            if (found < 0 || !place(found, (o.param & 1) !== 0)) break;
            if ((o.param & 2) !== 0) break; // una sola copia
          }
        }
        break;
      }
      case OpKind.OfferOwnMonsters: {
        // Costo de un efecto de campo: ofrece los N mas debiles (o la mascara
        // de choice) al cementerio; recuerda su ATK para el op de damage.
        // Parity (duel.cpp:2390-2406 + offer_tribute lambda): el tributo usa
        // offer_tribute (NO destroy_monster): no encola self-trigger, strip
        // temp bonuses/field marks, envia al cementerio del dueno original,
        // y el ATK ofrecido es el IMPRESO (no temp/equip/terrain). sweep_circles
        // se llama una sola vez al final.
        const p = playerOf(state, owner)!;
        const zones: number[] = [];
        if (choice !== 0) {
          for (let z = 0; z < p.field.length; z++) {
            if ((choiceCode & (1 << z)) !== 0) zones.push(z);
          }
        } else {
          const present = [...p.field.keys()].sort((a, b) => getCardProps(p.field[a].id).atk - getCardProps(p.field[b].id).atk);
          for (let i = 0; i < o.param && i < present.length; i++) zones.push(present[i]);
        }
        lastOfferedAtk = 0;
        for (const z of [...zones].sort((a, b) => b - a)) {
          if (z >= p.field.length) continue;
          const card = p.field[z];
          // offer_tribute semantics (duel.cpp offer_tribute lambda):
          lastOfferedAtk += getCardProps(card.id).atk;
          // strip temp bonuses + clear field marks
          card.tempAtk = 0;
          card.tempDef = 0;
          card.terrainAtk = 0;
          card.terrainDef = 0;
          card.equipAtk = 0;
          card.equipDef = 0;
          card.attackLocked = false;
          card.shadowLocked = false;
          card.circleLocked = false;
          card.raceOverride = undefined;
          card.lockTarget = undefined;
          // send to original owner's graveyard
          const graveOwner = playerOf(state, card.originalOwner ?? owner) ?? p;
          p.field.splice(z, 1);
          card.zone = 'grave';
          card.originalOwner = undefined;
          graveOwner.grave.push(card.id);
          state.log.push(`${gameName(owner)} offers ${getCardName(card.id)} as Tribute.`);
        }
        sweepEquips(state);
        break;
      }
      case OpKind.OfferBothSidesOneMonster: {
        // Card 1059 (L47): both sides tribute one monster. The port's human is
        // always the activator and picks one own zone with the existing
        // OfferOwnMonsters mask (choice = 1 + own-zone bit; 0 = first legal).
        // The opponent's monster is auto-picked (strongest, first zone on ties)
        // â€” a documented simplification of the EXE's kind-0xf0 chooser.
        // destroyMonster is the existing path: field -> GY + selfTriggers.
        const ownP = playerOf(state, owner)!;
        const oppP = playerOf(state, oppGame)!;
        let ownZone = -1;
        if (choice !== 0) {
          for (let z = 0; z < ownP.field.length; z++) {
            if ((choiceCode & (1 << z)) !== 0) { ownZone = z; break; }
          }
        } else {
          if (ownP.field.length > 0) ownZone = 0;
        }
        if (ownZone >= 0 && ownZone < ownP.field.length) {
          // offer_tribute semantics (duel.cpp offer_tribute lambda):
          const card = ownP.field[ownZone];
          card.tempAtk = 0; card.tempDef = 0; card.terrainAtk = 0; card.terrainDef = 0;
          card.equipAtk = 0; card.equipDef = 0; card.attackLocked = false;
          card.shadowLocked = false; card.circleLocked = false;
          card.raceOverride = undefined; card.lockTarget = undefined;
          const graveOwner = playerOf(state, card.originalOwner ?? owner) ?? ownP;
          ownP.field.splice(ownZone, 1);
          card.zone = 'grave'; card.originalOwner = undefined;
          graveOwner.grave.push(card.id);
          state.log.push(`${gameName(owner)} offers ${getCardName(card.id)} as Tribute.`);
        }
        let oppZone = 0;
        let bestAtk = -1;
        for (let z = 0; z < oppP.field.length; z++) {
          const a = getCardProps(oppP.field[z].id).atk;
          if (a > bestAtk) { bestAtk = a; oppZone = z; }
        }
        if (oppP.field.length > 0) destroyMonster(state, oppGame, oppZone);
        sweepEquips(state);
        break;
      }
      case OpKind.MillTopDeckCards: {
        // D11 (L90) Needle Worm 561: 0x54f4c0(side, 5, 1) manda las cartas
        // superiores del mazo nombrado a su cementerio. En el mazo web la cima
        // es el FINAL del array (drawCards usa pop). Sin derrota por deck-out:
        // el prÃ³ximo robo fallido la produce.
        const target = o.target === EffectTarget.Self ? owner : oppGame;
        const p = playerOf(state, target)!;
        for (let i = 0; i < o.param && p.deck.length > 0; i++) {
          const milled = p.deck.pop()!;
          p.grave.push(milled);
          state.log.push(`${gameName(target)} sends the top card of the Deck to the Graveyard.`);
        }
        break;
      }
      case OpKind.DestroyOpponentLevel4FaceUp: {
        // D11 (L90) 4-Starred Ladybug of Doom 1338: exactamente Nivel 4, boca
        // arriba, no magia/trampa (0x561500 salta los type codes 0x15..0x18),
        // sÃ³lo el campo rival.
        const oppP = playerOf(state, oppGame)!;
        for (let z = oppP.field.length - 1; z >= 0; z--) {
          const card = oppP.field[z];
          if (!card.faceUp) continue;
          const def = lookupCard(card.id);
          if (def && (def.isSpell || def.isTrap)) continue;
          if ((def?.level ?? 4) !== 4) continue;
          destroyMonster(state, oppGame, z);
        }
        break;
      }
      case OpKind.DestroyAllFaceUpOfRace:
        // D11 (L91): 0x557f60. `param` = raza; ambos campos, sÃ³lo boca arriba.
        sweepFaceUpBoard(state, o.param, false);
        break;
      case OpKind.DestroyAllEquippedMonsters:
        // D11 (L91): Eternal Rest 655 â€” mismo barrido pero pide Equip Card.
        sweepFaceUpBoard(state, 0, true);
        break;
      case OpKind.PutDeckCardOnTop: {
        // Card 170 (L52): move one of the controller's top <=5 deck cards to
        // the TOP. Web deck top = END of the array (drawCards uses pop), so
        // choice = 1 + index counts from p.deck[length-1]. Choice 0 is a no-op
        // (the first card is already on top); an out-of-range index is a no-op.
        // Nothing else changes and the draw order of the rest is preserved.
        if (choice !== 0) {
          const p = playerOf(state, owner)!;
          const index = choiceCode;
          const limit = Math.min(5, p.deck.length);
          if (index >= 0 && index < limit) {
            const id = p.deck.splice(p.deck.length - 1 - index, 1)[0];
            p.deck.push(id); // cima = final del array web
          }
        }
        break;
      }
      case OpKind.DealDamageHalfOfferedAtk: {
        const p = playerOf(state, oppGame)!;
        p.lp -= Math.floor(lastOfferedAtk / 2);
        state.log.push(`${gameName(oppGame)} takes ${Math.floor(lastOfferedAtk / 2)} damage. LP: ${p.lp}.`);
        checkLifePoints(state, oppGame); // duel.cpp:1944
        break;
      }
      case OpKind.LockOpponentMonster: {
        // apply_monster_lock (duel.cpp:1737-1749/323-337): choice = 1 + zona
        // rival; sin elecciÃ³n, el rival de mayor ATK. La fuente es el primer
        // monstruo propio cuya primera op es LockOpponentMonster y que aÃºn no
        // sostiene un lock; el objetivo queda attack_locked mientras la fuente
        // siga boca arriba (lo levanta el sweep).
        const oppP = playerOf(state, oppGame)!;
        const zone = choice !== 0 ? choiceCode : strongestIndex(oppP);
        if (zone < 0 || zone >= oppP.field.length) break;
        applyMonsterLock(state, owner, oppP.field[zone]);
        break;
      }
      case OpKind.RescueBattleDead: {
        // duel.cpp:1907-1939: rescatar UN candidato (choice = 1 + Ã­ndice, 0 =
        // el Ãºltimo) y pagar con la FUENTE al cementerio de su dueÃ±o.
        const idx = run.sourceIndex ?? -1;
        const p = playerOf(state, owner)!;
        if (idx < 0 || idx >= p.field.length) break;
        const candidates = rescueCandidates(state, owner);
        if (candidates.length === 0) break;
        const pick = choice !== 0 && choice <= candidates.length ? choice - 1 : candidates.length - 1;
        const wanted = candidates[pick];
        const gi = p.grave.indexOf(wanted);
        if (gi < 0) break;
        const rescuedId = p.grave.splice(gi, 1)[0];
        const source = p.field[idx];
        const sourceOwner = playerOf(state, source.originalOwner ?? owner) ?? p;
        p.field.splice(idx, 1);
        sourceOwner.grave.push(source.id); // costo: la fuente al cementerio
        state.log.push(`${gameName(owner)} offers ${getCardName(source.id)} as Tribute to rescue ${getCardName(rescuedId)}.`);
        if (o.param === 0) {
          p.hand.push({ id: rescuedId, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
          state.log.push(`${getCardName(rescuedId)} returns to ${gameName(owner)}'s hand.`);
        } else if (o.param === 1) {
          p.deck.push(rescuedId); // tope = final del array web (duel.cpp:1934)
          state.log.push(`${getCardName(rescuedId)} returns to the top of ${gameName(owner)}'s Deck.`);
        } else {
          p.deck.unshift(rescuedId); // fondo = inicio del array (duel.cpp:1936)
          state.log.push(`${getCardName(rescuedId)} returns to the bottom of ${gameName(owner)}'s Deck.`);
        }
        sweepEquips(state); // duel.cpp:1938
        break;
      }
      case OpKind.ChangeRivalPosition: {
        // Cambia la posiciÃ³n del primer monstruo rival boca arriba (o el de
        // la zona elegida).
        const p = playerOf(state, oppGame)!;
        let zone = choice !== 0 ? choiceCode : -1;
        if (zone < 0 || zone >= p.field.length || !p.field[zone].faceUp) {
          zone = p.field.findIndex((c) => c.faceUp);
        }
        if (zone < 0) break;
        const card = p.field[zone];
        card.position = card.position === 'attack' ? 'defense' : 'attack';
        state.log.push(`${gameName(oppGame)} changes battle position of ${getCardName(card.id)} to ${card.position}.`);
        recomputeTerrain(state); // duel.cpp:2755
        break;
      }
      case OpKind.EquipRivalMonster: {
        // Relinquished/TER (duel.cpp:1761-1788): toman un monstruo rival como
        // equip sostenido. La fuente debe estar boca arriba, sin usar su
        // efecto y sin sostener nada; choice = 1 + zona rival, 0 = primera
        // zona ocupada (compacta). El sostenido vive en state.held: fuera del
        // campo, con su dueÃ±o original â€” sus equips salen con Ã©l (duel.cpp:1787).
        const idx = run.sourceIndex ?? -1;
        const srcP = playerOf(state, owner);
        if (!srcP || idx < 0 || idx >= srcP.field.length) break;
        const source = srcP.field[idx];
        if (!source.faceUp || source.effectUsed) break;
        if (state.held.some((e) => e.source === source)) break;
        const oppP = playerOf(state, oppGame);
        if (!oppP || oppP.field.length === 0) break;
        const zone = choice !== 0 ? choiceCode : 0; // 0 = primera zona (array compacto)
        if (zone < 0 || zone >= oppP.field.length) break;
        const taken = oppP.field.splice(zone, 1)[0];
        const takenOwner = taken.originalOwner ?? oppGame;
        taken.originalOwner = undefined; // held_.owner guarda el dueÃ±o (duel.cpp:1782-1785)
        taken.zone = 'removed'; // fuera del campo: solo vive en state.held
        state.held.push({ source, owner: takenOwner, card: taken, relinquishedStyle: source.id === 730 });
        source.effectUsed = true;
        state.log.push(
          `${gameName(owner)}'s ${getCardName(source.id)} takes ${getCardName(taken.id)} as held equip.`,
        );
        // Los equips del monstruo tomado salen con Ã©l y stats se recalculan
        // (duel.cpp:1787 sweep_circles â†’ recompute_terrain â†’ recompute_equips).
        // SimplificaciÃ³n vs Android: los stats IMPRESOS salen de catÃ¡logo en
        // cada lectura, asÃ­ que no hace falta strip_temp_bonus+undo de
        // equip/terrain sobre taken (duel.cpp:1775-1781).
        sweepEquips(state);
        break;
      }
      case OpKind.EquipSelfAsHeldMonster: {
        // D11 (L81) APROXIMACIÃ“N: la carta activada se guarda en `held` sobre
        // el monstruo BOCARRIBA mÃ¡s fuerte de AMBOS campos (propio primero; el
        // de menor zona gana los empates). El original deja elegir al jugador;
        // los internos del elegidor 0x57a060/0x579890 estÃ¡n sÃ³lo parcialmente
        // decodificados. SIN copia de stats, SIN reflejo y SIN redirecciÃ³n
        // (todo sin decodificar): relinquishedStyle = false. La zona S/T libre
        // es sÃ³lo precondiciÃ³n, no se ocupa.
        const card = run.heldCard;
        if (!card) break;
        let host: CardInstance | undefined;
        let best = -1;
        for (const side of [owner, oppGame]) {
          const pl = playerOf(state, side);
          if (!pl) continue;
          for (const c of pl.field) {
            if (!c.faceUp) continue;
            const atk = getCardProps(c.id).atk;
            if (best < 0 || atk > best) { best = atk; host = c; }
          }
        }
        if (!host) break; // la precondiciÃ³n normalmente lo impide
        card.zone = 'removed'; // fuera del campo: sÃ³lo vive en state.held
        card.faceUp = true;
        card.originalOwner = undefined; // held.owner guarda al activador
        state.held.push({ source: host, owner, card, relinquishedStyle: false });
        state.log.push(
          `${gameName(owner)}'s ${getCardName(card.id)} is held as an equip on ${getCardName(host.id)} (approximation: no stat copy).`,
        );
        // Reutiliza el barrido compartido de held/equips (sweep_circles).
        sweepEquips(state);
        break;
      }
      case OpKind.MoveEquipToMonster: {
        // FUN_0055c080: reata boundHost del equip auto-elegido al huÃ©sped
        // DIFERENTE que nombra `choice`, y recalcula equipAtk/equipDef. SÃ³lo
        // se mueve ESE equip: no se usa un rebind masivo de todos los equips
        // del huÃ©sped anterior. choice = 1 + lado*5 + zona (lado 0 = propio).
        const move = findEquipToMove(state, owner);
        if (!move) break;
        const codes = equipTargets(state, owner, 1074);
        const code = choice === 0 ? codes[0] : choice;
        if (code === undefined || !codes.includes(code)) break;
        const rel = Math.floor((code - 1) / 5);
        const side = rel === 0 ? owner : otherGame(state, owner);
        const zone = (code - 1) % 5;
        const host = playerOf(state, side)?.field[zone];
        if (!host || host === move.oldHost) break;
        move.card.boundHost = host;
        recomputeEquips(state);
        state.log.push(
          `${gameName(owner)} moves ${getCardName(move.card.id)} to ${getCardName(host.id)}.`,
        );
        break;
      }
      case OpKind.BoostSelfOnFlip: {
        // Slate Warrior: +500 ATK/DEF mientras estÃ© boca arriba (bonus
        // temporal; se limpia al fin del turno como los demÃ¡s).
        const p = playerOf(state, owner)!;
        const idx = run.sourceIndex ?? -1;
        if (idx >= 0 && idx < p.field.length) {
          p.field[idx].tempAtk = (p.field[idx].tempAtk ?? 0) + 500;
          p.field[idx].tempDef = (p.field[idx].tempDef ?? 0) + 500;
          recomputeTerrain(state); // duel.cpp:2604
        }
        break;
      }
      case OpKind.DoubleOwnAtk: {
        // Karate Man: dobla su ATK una vez por turno (la destrucciÃ³n al fin
        // del turno es follow-up T29).
        const p = playerOf(state, owner)!;
        const idx = run.sourceIndex ?? -1;
        if (idx >= 0 && idx < p.field.length && !p.field[idx].effectUsed) {
          p.field[idx].effectUsed = true;
          p.field[idx].tempAtk = (p.field[idx].tempAtk ?? 0) + atkOf(p.field[idx]);
          recomputeTerrain(state); // duel.cpp:2608
        }
        break;
      }
      case OpKind.CoinEffect: {
        // duel.cpp:1836-1892: cartas de moneda, una vez por turno. La
        // llamada es el choice de la activaciÃ³n (0 = auto/aleatoria,
        // 1 = Cara, 2 = Cruz; ai.cpp/activate_monster_effect duel.cpp:579).
        const srcP = playerOf(state, owner);
        const idx = run.sourceIndex ?? -1;
        if (!srcP || idx < 0 || idx >= srcP.field.length) break;
        const source = srcP.field[idx];
        if (source.effectUsed) break;
        source.effectUsed = true; // duel.cpp:1838-1839
        const sourceId = source.id;
        if (o.param === 3) {
          // Barrel Dragon: tres lanzamientos SIN llamada; 2 Caras destruyen
          // el monstruo rival mÃ¡s fuerte (empates â†’ zona mÃ¡s baja, duel.cpp:1842-1857).
          let heads = 0;
          const tosses: number[] = [];
          for (let i = 0; i < 3; i++) {
            const r = tossCoin(state, owner, sourceId, -1);
            tosses.push(r);
            if (r === 0) heads++;
          }
          (state.coinFx ??= []).push({ game: owner, zone: idx, faces: tosses.map((r) => r === 0), calledHeads: true });
          (state.notices ??= []).push(coinNotice(tosses, -1));
          if (heads >= 2) {
            const oppP = playerOf(state, oppGame)!;
            // Core (duel.cpp:1842-1857): strongest by PRINTED ATK.
            let best = -1; let bestAtk = -1;
            for (let z = 0; z < oppP.field.length; z++) {
              const atk = getCardProps(oppP.field[z].id).atk;
              if (atk > bestAtk) { bestAtk = atk; best = z; }
            }
            if (best >= 0) destroyMonster(state, oppGame, best);
          }
          break;
        }
        // Time Wizard / Goddess of Whim: el jugador elige la llamada.
        let call = choice - 1;
        if (call < 0) call = Math.floor(rand(state) * 2); // auto (duel.cpp:1861-1864)
        const toss = tossCoin(state, owner, sourceId, call);
        const right = toss === call;
        (state.coinFx ??= []).push({ game: owner, zone: idx, faces: [toss === 0], calledHeads: call === 0 });
        (state.notices ??= []).push(coinNotice([toss], call));
        if (o.param === 1) {
          if (right) {
            // Acierto: mueren TODOS los monstruos rivales (duel.cpp:1867-1870).
            const oppP = playerOf(state, oppGame)!;
            for (let z = oppP.field.length - 1; z >= 0; z--) destroyMonster(state, oppGame, z);
          } else {
            // Fallo: mueren los propios y se pierde la mitad de su ATK total
            // (divisiÃ³n entera, duel.cpp:1872-1879).
            const total = srcP.field.reduce((n, c) => n + atkOf(c), 0);
            for (let z = srcP.field.length - 1; z >= 0; z--) destroyMonster(state, owner, z);
            srcP.lp -= Math.floor(total / 2);
            state.log.push(`${gameName(owner)} loses ${Math.floor(total / 2)} Life Points. LP: ${srcP.lp}.`);
            checkLifePoints(state, owner); // duel.cpp:1879
          }
        } else if (o.param === 2) {
          // Goddess of Whim: +ATK al acertar, âˆ’ATK/2 al fallar, hasta el fin
          // del turno (tempAtk se limpia en endTurn, duel.cpp:1881-1890).
          const atk = atkOf(source);
          const bonus = right ? atk : -Math.floor(atk / 2);
          source.tempAtk = (source.tempAtk ?? 0) + bonus;
          state.log.push(
            `${getCardName(sourceId)} ${right ? 'gains' : 'loses'} ${Math.abs(bonus)} ATK${right ? '' : ' (halved)'}.`,
          );
        }
        break;
      }
      case OpKind.FlipAllFaceDownMonsters: {
        // param 1 = Dark-Piercing Light: voltea los monstruos rivales y
        // dispara sus efectos Flip (resoluciÃ³n inmediata, como el resto).
        if (o.param === 1) {
          const p = playerOf(state, oppGame)!;
          for (let z = p.field.length - 1; z >= 0; z--) {
            const card = p.field[z];
            if (card.faceUp) continue;
            card.faceUp = true;
            card.position = 'attack';
            const fx = effectTable.find(card.id);
            if (fx && fx.timing === EffectTiming.OnFlipSelf) {
              resolveEffect(state, oppGame, fx, 0, { sourceId: card.id, sourceIndex: z });
            }
          }
          state.log.push(`${gameName(owner)} flips the opponent's face-down monsters face-up.`);
        }
        break;
      }
      case OpKind.Ceasefire: {
        // REA 0x55deb0 / reference duel.cpp:760-779: flip TODOS los boca abajo
        // SIN activar efectos Flip, luego 500 LP al rival por monstruo de efecto.
        const effectMonster = (c: CardInstance): boolean => {
          const d = lookupCard(c.id);
          if (d?.subtype === 'Effect') return true;
          return [730, 812, 1241, 1334, 1526].includes(c.id); // whitelist del reference
        };
        for (const g of [owner, oppGame]) {
          const p = playerOf(state, g)!;
          for (const c of p.field) {
            if (!c.faceUp) {
              c.faceUp = true; // sin OnFlipSelf (los Flip NO se activan)
              state.log.push(`${getCardName(c.id)} is flipped face-up by Ceasefire.`);
            }
          }
        }
        let count = 0;
        for (const g of [owner, oppGame]) count += playerOf(state, g)!.field.filter(effectMonster).length;
        const victim = playerOf(state, oppGame)!;
        victim.lp -= 500 * count; // sin clamp (igual que el engine, duel.cpp:775)
        state.log.push(`Ceasefire: ${count} Effect Monster(s), ${gameName(oppGame)} loses ${500 * count} LP.`);
        checkLifePoints(state, oppGame);
        recomputeTerrain(state);
        break;
      }
      case OpKind.RevealRivalFaceDown: {
        // Seal of the Ancients (RevealPresenter): named dialog, no field change.
        const rival = playerOf(state, oppGame)!;
        const monsters = rival.field.filter((c) => !c.faceUp).map((c) => getCardName(c.id));
        const spellTraps = rival.st.filter((c) => !c.faceUp).map((c) => getCardName(c.id));
        const text = revealMessage(monsters, spellTraps);
        if (text) (state.notices ??= []).push(text);
        const names = monsters.concat(spellTraps);
        state.log.push(`${gameName(owner)} reveals the face-down cards${names.length ? `: ${names.join(', ')}` : ''}.`);
        break;
      }
      case OpKind.RevealAllFaceDown: {
        // The Stern Mystic: only information, no field change.
        state.log.push(`${gameName(owner)} reveals the face-down cards.`);
        break;
      }
      case OpKind.ReviveBothGraveyards: {
        // El jugador del turno primero y luego el otro.
        // D12: INFERRED SIMPLIFICATION â€” in this PC port the answering player
        // is the human, so their pick (own GY index + position) applies to
        // THAT side only; the other side is automated like the original's CPU
        // (strongest monster in Attack), as before.
        const pickGame = run.pickPlayer ?? owner;
        const chosenSide = choice !== 0;
        for (const g of [state.turnPlayer, otherGame(state, state.turnPlayer)]) {
          const p = playerOf(state, g)!;
          const chosen = chosenSide && g === pickGame;
          let best = -1;
          let bestAtk = -1;
          if (chosen) {
            const i = choiceCode >> 2;
            if (i >= 0 && i < p.grave.length && isMonsterId(p.grave[i])) best = i;
          } else {
            for (let i = 0; i < p.grave.length; i++) {
              if (!isMonsterId(p.grave[i])) continue;
              const atk = lookupCard(p.grave[i])?.atk ?? 0;
              if (best < 0 || atk > bestAtk) { bestAtk = atk; best = i; }
            }
          }
          if (best < 0 || freeZone(p) < 0) continue;
          const id = p.grave.splice(best, 1)[0];
          const position = chosen && (choiceCode & 1) !== 0 ? 'defense' : 'attack';
          const zone = p.field.length;
          p.field.push({ id, owner: g, zone: 'field', position, faceUp: true, summoningSick: false, attacked: false, specialSummoned: true, summonedThisTurn: true });
          if (summonCue === null) summonCue = { game: g, zone, cardId: id };
          state.log.push(`${gameName(g)} Special Summons ${getCardName(id)} from the Graveyard.`);
        }
        recomputeTerrain(state); // duel.cpp:2596
        break;
      }
      case OpKind.DiscardEachOtherHand: {
        // D12: Rigras Leever. El jugador que responde (pickPlayer) elige del
        // OTRO mano con choice = 1 + Ã­ndice; el otro lado sigue descartando
        // al azar, igual que el original. Misma forma que el descarte de Jammer.
        const pickGame = run.pickPlayer ?? owner;
        const chosen = choice !== 0;
        for (const chooser of [owner, oppGame]) {
          const victim = otherGame(state, chooser);
          const cp = playerOf(state, chooser)!;
          const vp = playerOf(state, victim)!;
          if (cp.hand.length === 0 || vp.hand.length === 0) continue;
          let idx: number;
          if (chosen && chooser === pickGame && choiceCode >= 0 && choiceCode < vp.hand.length) {
            idx = choiceCode;
          } else {
            idx = Math.floor(rand(state) * vp.hand.length);
          }
          const card = vp.hand.splice(idx, 1)[0];
          card.zone = 'grave';
          vp.grave.push(card.id);
          state.log.push(`${gameName(victim)} discards ${getCardName(card.id)}.`);
          thornDiscard(state, victim, 1); // Magic Thorn (duel.cpp:1831)
        }
        break;
      }
      case OpKind.SearchDeckByKind: {
        // param 1 = magia Ritual (Sonic Bird 1122, find_ritual T27);
        // param 2 = monstruo Ritual (Senju 1109). El tope del mazo web es el
        // FINAL del array, como el front del original (duel.cpp:1907), y la
        // referencia baraja desde ese extremo (duel.cpp:1922).
        const p = playerOf(state, owner)!;
        if (o.param !== 1 && o.param !== 2) break;
        let found = -1;
        for (let i = p.deck.length - 1; i >= 0; i--) {
          const id = p.deck[i];
          if (o.param === 1) {
            if (findRitual(id) !== null) { found = i; break; }
            continue;
          }
          const def = lookupCard(id);
          if (def && !def.isSpell && !def.isTrap && def.subtype === 'Ritual') { found = i; break; }
        }
        if (found < 0) break;
        const id = p.deck.splice(found, 1)[0];
        p.hand.push({ id, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
        state.log.push(`${gameName(owner)} adds ${getCardName(id)} from the Deck to the hand.`);
        break;
      }
      case OpKind.BoostOwnMonsterAtk:
      case OpKind.BoostOwnMonsterDef: {
        // +param ATK/DEF hasta el fin del turno; choice = 1 + zona propia,
        // 0 = el mÃ¡s fuerte.
        const p = playerOf(state, owner)!;
        const zone = choice !== 0 ? choiceCode : (() => {
          // Core (duel.cpp:2814-2829): strongest by PRINTED ATK.
          let best = -1; let bestAtk = -1;
          for (let z = 0; z < p.field.length; z++) {
            const atk = getCardProps(p.field[z].id).atk;
            if (atk > bestAtk) { bestAtk = atk; best = z; }
          }
          return best;
        })();
        if (zone < 0 || zone >= p.field.length) break;
        if (o.kind === OpKind.BoostOwnMonsterAtk) p.field[zone].tempAtk = (p.field[zone].tempAtk ?? 0) + o.param;
        else p.field[zone].tempDef = (p.field[zone].tempDef ?? 0) + o.param;
        state.log.push(`${getCardName(p.field[zone].id)} gains ${o.param} ${o.kind === OpKind.BoostOwnMonsterAtk ? 'ATK' : 'DEF'}.`);
        break;
      }
      case OpKind.ReturnAttackerToHand: {
        // Resuelto por el cÃ³digo de batalla despuÃ©s del daÃ±o (T23).
        break;
      }
      case OpKind.LockAttackerWhileFaceUp: {
        // Spellbinding Circle (duel.cpp:1989-1997): bloquea al ATACANTE que
        // nombrÃ³ la ventana de ataque; la trampa queda atada en activateSetTrap.
        const w = state.window;
        if (w && w.kind === 'attack') {
          const ap = playerOf(state, w.player);
          const attacker = ap?.field.find((c) => c.id === w.cardId && c.zone === 'field');
          if (attacker) attacker.circleLocked = true;
        }
        break;
      }
      case OpKind.DestroyFaceUpTrap: {
        // Trampa BOCARRIBA de cualquier fila; choice = 1 + lado*5 + zona.
        let side: Game | null = null;
        let zone = -1;
        if (choice !== 0) {
          side = choiceCode >= 5 ? oppGame : owner;
          zone = choiceCode % 5;
        } else {
          for (const g of [oppGame, owner]) {
            const p = playerOf(state, g)!;
            const idx = p.st.findIndex((c) => c.faceUp && isTrapId(c.id));
            if (idx >= 0) { side = g; zone = idx; break; }
          }
        }
        if (side === null) break;
        const p = playerOf(state, side)!;
        if (zone >= p.st.length) break;
        const card = p.st[zone];
        if (card.faceUp && isTrapId(card.id)) {
          p.st.splice(zone, 1);
          card.zone = 'grave';
          card.circleBound = undefined; // sale con sus atados (duel.cpp:2034-2035)
          p.grave.push(card.id);
          state.log.push(`${getCardName(card.id)} is destroyed.`);
          sweepEquips(state); // duel.cpp:2038: una Circle destruida libera a su objetivo
        }
        break;
      }
      case OpKind.CancelPendingAttack: {
        // Marca el ataque pendiente para cancelar (Magic Cylinder); T23 lo
        // consume al cerrar la ventana.
        state.pendingAttackCancelled = true;
        break;
      }
      case OpKind.BurnAttackerOwner: {
        // El controller del ATACANTE pendiente pierde LP igual a su ATK.
        const w = state.window;
        if (w && w.kind === 'attack') {
          const p = playerOf(state, w.player);
          if (p) {
            const idx = p.field.findIndex((c) => c.id === w.cardId);
            if (idx >= 0) {
              const atk = atkOf(p.field[idx]);
              p.lp -= atk;
              state.log.push(`${gameName(w.player)} takes ${atk} damage. LP: ${p.lp}.`);
              checkLifePoints(state, w.player); // duel.cpp:2177-2178
            }
          }
        }
        break;
      }
      case OpKind.DestroyOpponentSpellTraps: {
        // Solo la fila del RIVAL (Harpie's Feather Duster).
        const p = playerOf(state, oppGame)!;
        for (let z = p.st.length - 1; z >= 0; z--) {
          const card = p.st.splice(z, 1)[0];
          card.zone = 'grave';
          p.grave.push(card.id);
        }
        state.log.push(`${gameName(oppGame)}'s spell/trap row is destroyed.`);
        break;
      }
      case OpKind.ReturnAllSpellTrapsToHand: {
        // Ambas filas vuelven a las manos de sus dueÃ±os, flags limpios.
        for (const g of [owner, oppGame]) {
          const p = playerOf(state, g)!;
          for (const card of p.st) {
            card.zone = 'hand';
            card.faceUp = true;
            card.boundHost = undefined;
            card.circleBound = undefined; // los atados no viajan a la mano (duel.cpp:1033-1034)
            p.hand.push(card);
          }
          p.st = [];
        }
        sweepEquips(state); // una Circle devuelta libera a su objetivo
        break;
      }
      case OpKind.ReturnGraveyardMonstersToHand: {
        // Hasta param monstruos Normales con ATK <= 1500 del cementerio propio.
        const p = playerOf(state, owner)!;
        let taken = 0;
        for (let i = 0; i < p.grave.length && taken < o.param; ) {
          const def = lookupCard(p.grave[i]);
          if (def && !def.isSpell && !def.isTrap && def.subtype === 'Normal' && def.atk <= 1500) {
            const id = p.grave.splice(i, 1)[0];
            p.hand.push({ id, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
            taken++;
          } else i++;
        }
        break;
      }
      case OpKind.DestroyAllSpellTraps: {
        // AMBAS filas al cementerio de sus dueÃ±os (Heavy Storm: las propias
        // tambiÃ©n mueren). La magia activada ya saliÃ³ de la mano antes de
        // resolver, asÃ­ que no se destruye a sÃ­ misma.
        for (const g of [owner, oppGame]) {
          const p = playerOf(state, g)!;
          for (let z = p.st.length - 1; z >= 0; z--) {
            const card = p.st.splice(z, 1)[0];
            card.zone = 'grave';
            card.circleBound = undefined; // sale con sus atados
            p.grave.push(card.id);
          }
        }
        state.log.push(`All spell/trap cards are destroyed.`);
        sweepEquips(state); // una Circle destruida libera a su objetivo
        break;
      }
      case OpKind.DestroyOwnStrongestAndBurnBoth: {
        // El monstruo mÃ¡s fuerte PROPIO muere por el embudo normal y ambos
        // pierden LP igual a su ATK leÃ­do al resolver. Campo propio vacÃ­o:
        // no-op limpio (nada muere y no hay burn).
        const p = playerOf(state, owner)!;
        // Core (duel.cpp:2949-2972): strongest by PRINTED ATK, burn = printed ATK.
        let best = -1;
        let bestAtk = -1;
        for (let z = 0; z < p.field.length; z++) {
          const atk = getCardProps(p.field[z].id).atk;
          if (atk > bestAtk) { bestAtk = atk; best = z; }
        }
        if (best < 0) break;
        const atk = bestAtk;
        destroyMonster(state, owner, best);
        p.lp -= atk;
        checkLifePoints(state, owner); // duel.cpp:2120-2121: dueÃ±o primero
        if (!duelOver(state)) {
          const oppP = playerOf(state, oppGame)!;
          oppP.lp -= atk;
          state.log.push(`Both players take ${atk} damage.`);
          checkLifePoints(state, oppGame); // duel.cpp:2122-2124
        }
        break;
      }
      case OpKind.DestroyRandomSetSpellTrap: {
        // Una trampa/magia BOCABAJO al azar de la fila rival al cementerio.
        const p = playerOf(state, oppGame)!;
        const candidates: number[] = [];
        for (let z = 0; z < p.st.length; z++) if (!p.st[z].faceUp) candidates.push(z);
        if (candidates.length === 0) break;
        const pick = candidates[Math.floor(rand(state) * candidates.length)];
        const card = p.st.splice(pick, 1)[0];
        card.zone = 'grave';
        p.grave.push(card.id);
        state.log.push(`${getCardName(card.id)} is destroyed.`);
        break;
      }
      // D11: EquipFromTrap (1060 Stim-Pack, 657 Metalmorph, 1550 Dragonic Attack,
      // 1313 Fairy Meteor Crush, 1540 Cyclon Laser, 71 Cocoon of Evolution, 1242 Beast of Gilfer).
      // param: 0=657 permanent, 1=1060 standby counter, 2=1550 race rewrite, 3=1313 no change,
      // 4=1540 Gradius only, 5=71 force 0/2000, 6=1242 GY equip.
      // REA: handler 0x555f40, pre 0x54fc80, resolve 0x565580/0x560150.
      case OpKind.EquipFromTrap: {
        const equipParam = o.param;
        const p = playerOf(state, owner);
        const opp = playerOf(state, oppGame);
        if (!p || !opp) break;
        // El target viene en choice (1 + side*5 + zone), same as EquipRivalMonster.
        const code = (choice > 0 ? choice - 1 : 0);
        const side = Math.floor(code / 5);
        const zone = code % 5;
        const hostSide = side === 0 ? owner : oppGame;
        const hostOwner = playerOf(state, hostSide);
        const host = hostOwner?.field[zone];
        if (!host || !host.faceUp) break;
        // Verificar accept del equip segun param.
        let accept = false;
        const equipId = run.sourceId ?? 0;
        if (equipParam === 4) {
          // Cyclon Laser 1540: solo Gradius 1339
          accept = host.id === 1339;
        } else if (equipParam === 6) {
          // Beast of Gilfer 1242: equipa al mas fuerte (race/atributo filtro en precondicion)
          accept = true; // precondicion ya validada
        } else {
          // 657/1060/1550/1313/71: filtro raza/atributo estandar
          const eqRule = findEquip(equipId);
          accept = eqRule ? equipAccepts(eqRule, host) : true;
        }
        if (!accept) break;
        // Encontrar zona S/T libre del ACTIVADOR (owner de la trampa).
        let freeZone = -1;
        for (let z = 0; z < p.st.length; z++) if (!p.st[z]) { freeZone = z; break; }
        if (freeZone === -1) break;
        // Mover la trampa de su zona a la zona S/T libre, boca arriba, bindeada al host.
        const trapZone = run.zone ?? -1;
        if (trapZone < 0 || trapZone >= p.st.length) break;
        const trapCard = p.st[trapZone];
        if (!trapCard || trapCard.faceUp) break;
        p.st.splice(trapZone, 1);
        trapCard.faceUp = true;
        trapCard.setThisTurn = false;
        trapCard.boundHost = host;
        trapCard.standbyCount = equipParam === 1 ? 1 : 0; // 1060 = 1 counter, otros = 0
        trapCard.equipParam = equipParam; // guardar param para resolveEquip
        p.st[freeZone] = trapCard;
        state.log.push(`${gameName(owner)} activates ${getCardName(trapCard.id)}.`);
        fxPush(state, { kind: 'Activate', side: fxSide(state, owner), cardId: trapCard.id });
        replayRecord(state, actionLine('activate_set', trapZone, choice));
        recomputeEquips(state);
        break;
      }
      // D11: FlipAttributeXor (1448 Scroll of Bewitchment). Handler 0x5620d0.
      // XORs target's attribute with 0x1f (all 5 bits). Instant, no equip.
      case OpKind.FlipAttributeXor: {
        const p = playerOf(state, owner);
        const opp = playerOf(state, oppGame);
        if (!p || !opp) break;
        const code = (choice > 0 ? choice - 1 : 0);
        const side = Math.floor(code / 5);
        const zone = code % 5;
        const hostSide = side === 0 ? owner : oppGame;
        const hostOwner = playerOf(state, hostSide);
        const host = hostOwner?.field[zone];
        if (!host || !host.faceUp) break;
        // XOR attribute with 0x1f (bits 0-4 = all attributes)
        const newAttr = ((getCardProps(host.id).attribute ?? 0) ^ 0x1f);
        // Store attribute override for host (used by recomputeEquips/attrOf)
        host.attrOverride = newAttr;
        state.log.push(`${gameName(owner)} activates Scroll of Bewitchment on ${getCardName(host.id)}.`);
        fxPush(state, { kind: 'Activate', side: fxSide(state, owner), cardId: 1448 });
        // La carta va al cementerio (no equip)
        const sourceId = run.sourceId ?? 1448;
        const act = playerOf(state, owner)!;
        const srcIdx = act.st.findIndex(c => c.id === sourceId);
        if (srcIdx >= 0) {
          const card = act.st.splice(srcIdx, 1)[0];
          card.zone = 'grave';
          act.grave.push(card.id);
        }
        break;
      }
      // D11: SpecialSummonSheepTokens (1902 Scapegoat). Handler 0x5603e0 / resolve 0x554600.
      // param = number of tokens to summon (4). Tokens are id 1922 (Sheep), Defense position.
      // Uses freeZone + push like SpecialSummonToken to keep field array compact.
      case OpKind.SpecialSummonSheepTokens: {
        const count = o.param;
        const p = playerOf(state, owner);
        if (!p) break;
        let summoned = 0;
        for (let i = 0; i < count; i++) {
          const zone = freeZone(p);
          if (zone < 0) break;
          const token: CardInstance = {
            id: 1922, // Sheep token
            owner,
            zone: 'field',
            position: 'defense',
            faceUp: true,
            summoningSick: true,
            attacked: false,
          };
          p.field.push(token);
          summoned++;
          if (summonCue === null) summonCue = { game: owner, zone, cardId: 1922 };
        }
        if (summoned > 0) {
          state.log.push(`${gameName(owner)} activates Scapegoat.`);
          fxPush(state, { kind: 'Activate', side: fxSide(state, owner), cardId: 1902 });
          replayRecord(state, actionLine('activate_spell', 1902, 0));
          recomputeTerrain(state);
        }
        break;
      }
    }
  }

  // Las ops que sacan cartas del mazo terminan barajÃ¡ndolo (el original).
  if (!duelOver(state)) {
    const searchKinds: OpKind[] = [OpKind.SearchDeckById, OpKind.SearchDeckByMaxAtk, OpKind.SearchDeckByKind,
      OpKind.SpecialSummonFromDeckByAttribute, OpKind.SpecialSummonSameNameFromDeck];
    if (effect.ops.some((o) => searchKinds.includes(o.kind))) {
      shuffleDeck(playerOf(state, owner)!.deck, state.rng);
      fxPush(state, { kind: 'Shuffle', side: fxSide(state, owner) });
    }
  }
  for (const g of [owner, oppGame]) {
    const before = destinyBefore.get(g) ?? [];
    if (before.length === 0 || !before.includes(DESTINY_BOARD_ID)) continue;
    const pl = playerOf(state, g);
    if (!pl) continue;
    const remaining = pl.st.map((c) => c.id).filter(isDestinyId);
    if (remaining.length === 0 || remaining.length >= before.length) continue;
    for (let z = pl.st.length - 1; z >= 0; z--) {
      if (!isDestinyId(pl.st[z].id)) continue;
      const card = pl.st.splice(z, 1)[0];
      card.zone = 'grave';
      pl.grave.push(card.id);
    }
    state.log.push(`${gameName(g)}'s Destiny Board collapses â€” all Spirit Messages are sent to the Graveyard.`);
  }
  if (summonCue !== null) {
    fxPush(state, { kind: 'Reborn', side: fxSide(state, summonCue.game), zone: summonCue.zone, cardId: summonCue.cardId });
  }
  return revivedZone;
}

// ----------------------------------- cartas de equipamiento (T24)

/**
 * QuÃ© pasa cuando la carta de equip sale del campo junto a su portador
 * (equips.hpp:25-29): Burn500 quema 500 LP al RIVAL del controller del
 * equip; DeckTop la devuelve al tope del mazo de su controller.
 */
export type EquipLeave = 'None' | 'Burn500' | 'DeckTop' | 'ToOwnerHand';

/** Regla de una carta de equip (equips.hpp:31-38). */
export interface EquipRule {
  id: number;
  race: number;      // typeCode del monstruo objetivo, 0 = cualquiera
  attribute: number; // attribute del objetivo, -1 = cualquiera
  atk: number;       // puntos que aporta al ATK del portador
  def: number;       // puntos que aporta al DEF del portador
  leave: EquipLeave;
  /** Ids de monstruo especÃ­ficos que acepta (0/ausente = filtro raza/atributo).
   *  Cyber Shield 316 (FUN_005461d8) y Cyclon Laser 1540 (0x5463b2) leen el id
   *  del propio monstruo equipado. */
  targetIds?: number[];
  /** D11 (L101): una raza que el huÃ©sped NO debe tener (Paralyzing Potion
   *  1047 y Germ Infection 1046 son "non Machine", filtro 0x54fffb:
   *  `cmp [esp+0x1c], 7; setne`). Ausente = sin exclusiÃ³n. */
  excludeRace?: number;
}

/**
 * kEquips[] (equips.cpp:14-39): las 24 reglas portadas al pie de la letra â€”
 * ids y montos son la spec. Race: 1 Dragon, 2 Zombie, 3 Fiend, 7 Machine,
 * 9 Dinosaur, 10 Insect, 11 Beast, 12 Beast-Warrior, 13 Plant, 14 Aqua,
 * 15 Warrior, 16 Winged Beast, 17 Fairy, 18 Spellcaster, 19 Thunder
 * (equips.cpp:10-11). Attributes: 1 Light, 2 Dark, 3 Water, 4 Fire, 6 Wind
 * (equips.cpp:12-13).
 */
export const EQUIP_RULES: readonly EquipRule[] = [
  { id: 300, race: 15, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Legendary Sword
  { id: 301, race: 0, attribute: 2, atk: 400, def: -200, leave: 'None' },     // Sword of Dark Destruction
  { id: 302, race: 3, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Dark Energy
  // D11 (L44): Axe of Despair 303, unconditional +1000 ATK. The core already
  // has it (equips.cpp:18, FUN_00546111); the old web exclusion left 1074's
  // tutorial combo (Sastre del inconstante) unable to move this equip.
  { id: 303, race: 0, attribute: -1, atk: 1000, def: 0, leave: 'None' },      // Axe of Despair
  { id: 304, race: 10, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Laser Cannon Armor
  { id: 305, race: 10, attribute: -1, atk: 700, def: 0, leave: 'None' },      // Insect Armor with Laser Cannon: Insect +700 ATK (FUN_0054612d)
  { id: 306, race: 0, attribute: 1, atk: 400, def: -200, leave: 'None' },     // Elf's Light
  { id: 307, race: 11, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Beast Fangs
  { id: 308, race: 0, attribute: 3, atk: 400, def: -200, leave: 'None' },     // Steel Shell
  { id: 309, race: 13, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Vile Germs
  { id: 311, race: 17, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Silver Bow and Arrow
  { id: 314, race: 1, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Dragon Treasure
  { id: 315, race: 19, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Electro-Whip
  // Cyber Shield: sÃ³lo Harpie Lady 61 / Harpie Lady Sisters 62 / la 1249,
  // +500 ATK (FUN_005461d8 compara el id del monstruo equipado).
  { id: 316, race: 0, attribute: -1, atk: 500, def: 0, leave: 'None', targetIds: [61, 62, 1249] },
  { id: 318, race: 12, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Mystical Moon
  { id: 321, race: 2, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Violet Crystal
  { id: 322, race: 18, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Book of Secret Arts
  { id: 323, race: 0, attribute: 5, atk: 400, def: -200, leave: 'None' },      // Invigoration: EARTH +400/-200 (FUN_00546251)
  { id: 324, race: 7, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Machine Conversion Factory
  { id: 325, race: 9, attribute: -1, atk: 300, def: 300, leave: 'None' },     // Raise Body Heat
  { id: 326, race: 16, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Follow Wind
  { id: 327, race: 14, attribute: -1, atk: 300, def: 300, leave: 'None' },    // Power of Kaishin
  { id: 653, race: 0, attribute: 4, atk: 700, def: 0, leave: 'None' },        // Salamandra
  { id: 667, race: 0, attribute: 1, atk: 700, def: 0, leave: 'None' },        // Bright Castle: LIGHT +700 ATK (FUN_005462dc)
  { id: 1012, race: 0, attribute: 4, atk: 400, def: -200, leave: 'None' },    // Burning Spear
  { id: 1013, race: 0, attribute: 6, atk: 400, def: -200, leave: 'None' },    // Gust Fan
  { id: 310, race: 0, attribute: -1, atk: 500, def: 0, leave: 'Burn500' },    // Black Pendant
  { id: 313, race: 0, attribute: -1, atk: 700, def: 700, leave: 'DeckTop' },  // Horn of the Unicorn
  { id: 1042, race: 0, attribute: -1, atk: 500, def: 500, leave: 'DeckTop' }, // Sword of Deep-Seated
  { id: 657, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },          // Metalmorph (trap equip, +500 per own Standby)
  { id: 1060, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },         // Stim-Pack (trap equip, +500 per own Standby)
  // Cyclon Laser: sÃ³lo Gradius 1339, +300 ATK (0x5463b2). El PIERCING que el
  // texto menciona NO existe en el binario (su clase de stats es el handler
  // estÃ¡tico 0x546bc0 y la regiÃ³n de batalla no chequea presencia de 1540).
  { id: 1540, race: 0, attribute: -1, atk: 300, def: 0, leave: 'None', targetIds: [1339] },
  // D11 (L98): Cocoon of Evolution 71 FORCES host stats to 0 ATK / 2000 DEF
  // instead of adding (FUN_00546eb4 sets [esi+4]=0 and [esi+8]=0x7d0).
  { id: 71, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },
  // D11 (L100): Dragonic Attack 1550, Warrior-only, +500/+500 AND the host is
  // treated as Dragon (FUN_00546e57: `and word[host+2],0xffe1; or 1`).
  { id: 1550, race: 15, attribute: -1, atk: 500, def: 500, leave: 'None' },
  // D11 (L101): los tres equips de bloqueo de ataque (equipAttackLocked, desde
  // FUN_00571810). Ninguno cambia stats; 1047 exige huÃ©sped NO Machine
  // (filtro 0x54fffb), 1419 y 1548 aceptan cualquier huÃ©sped (0x54fe6c).
  // SIN portar aÃºn: el burn de 1419 y la destrucciÃ³n + devoluciÃ³n de 1548.
  { id: 1047, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None', excludeRace: 7 },
  { id: 1046, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },  // Germ Infection: +100 ATK/DEF per Standby Phase
  { id: 1419, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },
  // Ekibyo Drakmord 1548: vuelve a la mano de su DUEÃ‘O al salir por cualquier
  // motivo (caso de leave 0x56561c), destruye al huÃ©sped en la 2da Standby
  // propia (walker 0x576810: contador de bits 2..5 â†’ 0x54e420).
  { id: 1548, race: 0, attribute: -1, atk: 0, def: 0, leave: 'ToOwnerHand' },
  // D11 (L106): Scroll of Bewitchment 1448, cualquier monstruo cara arriba de
  // cualquier campo (filtro 0x54fc80). Sin cambio de stats: el caso de stats
  // 0x546db6 REESCRIBE los bits de atributo del huÃ©sped con el atributo
  // elegido (((zone_state >> 11) & 7) << 5, idempotente). La elecciÃ³n vive en
  // attrChoice del equip hasta portar el elegidor de activaciÃ³n.
  { id: 1448, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },
  // 7 Completed 962: EQUIP (fila 147 de la tabla 0x5aaa38: filtro compartido
  // 0x54fc80 = cualquier monstruo cara arriba), NO una trampa. El caso de
  // stats 0x546c7e da +700 ATK o DEF (0x2bc) sÃ³lo a un huÃ©sped Machine
  // (raza 7); la elecciÃ³n (1 = ATK, 2 = DEF) vive en statChoice hasta portar
  // el elegidor de activaciÃ³n.
  { id: 962, race: 0, attribute: -1, atk: 0, def: 0, leave: 'None' },
];

/** find_equip (equips.cpp:43-48): la regla del id, o null si no estÃ¡ portada. */
export function findEquip(cardId: number): EquipRule | null {
  for (const rule of EQUIP_RULES) if (rule.id === cardId) return rule;
  return null;
}

/**
 * El atributo que todo lector debe usar: el override vivo (Scroll of
 * Bewitchment 1448, caso de stats 0x546db6) o el impreso del catÃ¡logo.
 * Espeja effective_attribute del core (duel.hpp).
 */
export function attributeOf(card: CardInstance): number {
  const def = getCardDef(card.id);
  const printed = def ? def.attribute : 0;
  return card.attrOverride ?? printed;
}

/** equip_accepts (equips.cpp:50-55): true cuando el monstruo califica. */
function equipAccepts(rule: EquipRule, host: CardInstance): boolean {
  const def = getCardDef(host.id);
  if (!def) return false;
  if (def.typeCode === 0x15 || def.typeCode === 0x16) return false; // is_monster()
  // Specific-monster equip (Cyber Shield / Cyclon Laser): el original compara
  // el id del propio monstruo (0x401a70), no su raza ni su atributo.
  if (rule.targetIds && rule.targetIds.length > 0 && !rule.targetIds.includes(host.id)) return false;
  if (rule.race !== 0 && raceOf(host) !== rule.race) return false;
  if (rule.excludeRace !== undefined && raceOf(host) === rule.excludeRace) return false;
  if (rule.attribute !== -1 && attributeOf(host) !== rule.attribute) return false;
  return true;
}

// Carta 1074 "Sastre del inconstante" (tutorial 4 de Kaiba, L44). Fila
// 0x5abed8 -> handler FUN_0055c080 (0x55c080-0x55c17e), filtro FUN_00550b10:
// un equip en la fila S/T propia con huÃ©sped actual BOCARRIBA y un huÃ©sped
// DIFERENTE vÃ¡lido en cualquier campo; las acciones 0x8a/0x84 reatan ESE
// equip y los stats se recalculan por recomputeEquips. La ventana de respuesta
// exacta del EXE (+4 & 4 == 0, +0xa & 7 == 2) estÃ¡ SIN decodificar: el port la
// aproxima como Ignition desde la mano. El EXE enumera equips con su propio
// elegidor; acÃ¡ se auto-elige el PRIMER equip propio con huÃ©sped diferente
// vÃ¡lido. boundHost es la referencia directa al monstruo (bind_kind 2), asÃ­
// que el huÃ©sped "actual" se compara por identidad de objeto.
interface EquipMove {
  card: CardInstance;
  rule: EquipRule;
  oldHost: CardInstance;
}

function findEquipToMove(state: DuelState, game: Game): EquipMove | null {
  const p = playerOf(state, game);
  if (!p) return null;
  for (const card of p.st) {
    const host = card.boundHost;
    if (!host || host.zone !== 'field' || !host.faceUp) continue;
    const rule = findEquip(card.id);
    if (!rule || !equipAccepts(rule, host)) continue;
    let different = false;
    for (const side of [game, otherGame(state, game)]) {
      const owner = playerOf(state, side);
      if (!owner || different) continue;
      for (const slot of owner.field) {
        if (slot === host) continue;
        if (slot.faceUp && equipAccepts(rule, slot)) { different = true; break; }
      }
    }
    if (!different) continue;
    return { card, rule, oldHost: host };
  }
  return null;
}

/**
 * equipTargets (duel.cpp:2679-2693): cÃ³digos 1 + lado*5 + zona del ARRAY
 * COMPACTO del web (lado 0 = campo propio, 1 = rival; Android usa zonas
 * fijas con huecos). Solo monstruos boca arriba que califican, propios
 * primero: choice 0 en la activaciÃ³n toma targets[0] (duel.cpp:2296-2297).
 */
export function equipTargets(state: DuelState, game: Game, cardId: number): number[] {
  // La carta 1074 NO es un equip: sus "targets" son los huÃ©spedes DIFERENTES
  // del equip auto-elegido (el elegidor de FUN_0055c080). Reutilizar esta
  // entrada da a la precondiciÃ³n y al hand-targets de Android los MISMOS
  // cÃ³digos (propios primero, 1 + lado*5 + zona).
  if (cardId === 1074) {
    const move = findEquipToMove(state, game);
    if (!move) return [];
    const codes: number[] = [];
    for (let rel = 0; rel < 2; rel++) {
      const side = rel === 0 ? game : otherGame(state, game);
      const p = playerOf(state, side);
      if (!p) continue;
      for (let z = 0; z < p.field.length; z++) {
        const slot = p.field[z];
        if (slot === move.oldHost) continue;
        if (slot.faceUp && equipAccepts(move.rule, slot)) codes.push(1 + rel * 5 + z);
      }
    }
    return codes;
  }
  const rule = findEquip(cardId);
  if (!rule) return [];
  const codes: number[] = [];
  for (let rel = 0; rel < 2; rel++) {
    const side = rel === 0 ? game : otherGame(state, game);
    const p = playerOf(state, side);
    if (!p) continue;
    for (let z = 0; z < p.field.length; z++) {
      const slot = p.field[z];
      if (slot.faceUp && equipAccepts(rule, slot)) codes.push(1 + rel * 5 + z);
    }
  }
  return codes;
}

/**
 * recompute_equips (duel.cpp:321-410; sin terrain/Chorus/AquaChorus que son
 * T25): recalcula desde cero equipAtk/equipDef de CADA monstruo del campo
 * (lo sostenido + los equips atados que califican). El web guarda el bonus
 * APARTE del stat base (atkOf/defOf lo suman), asÃ­ que no necesita el
 * undo/redo en tenths de atk_stored del original: mismo resultado observable.
 */
function recomputeEquips(state: DuelState): void {
  for (const p of state.players.values()) {
    for (const c of p.field) {
      if (!c) continue; // skip empty slots
      c.equipAtk = 0;
      c.equipDef = 0;
      // D11 (L100): Dragonic Attack reescribe la raza en el original; el
      // rewrite se deriva de nuevo en cada barrido, igual que equipAtk.
      // D11 (L106): Scroll of Bewitchment hace lo propio con el atributo
      // (0x546db6).
      c.raceOverride = undefined;
      c.attrOverride = undefined;
    }
  }
  // Relinquished/TER copian el stat IMPRESO del sostenido; 0 si estÃ¡ boca
  // abajo; la fuente debe estar boca arriba en el campo (duel.cpp:337-348).
  for (const held of state.held) {
    // D11 (L81): 1242 usa `held` sÃ³lo como almacenamiento; su copia de stats
    // estÃ¡ SIN decodificar, asÃ­ que NO da bonus (Relinquished/TER sÃ­).
    if (held.relinquishedStyle === false) continue;
    const source = held.source;
    if (source.zone !== 'field' || !source.faceUp) continue;
    const bonusAtk = held.card.faceUp ? getCardProps(held.card.id).atk : 0;
    const bonusDef = held.card.faceUp ? getCardProps(held.card.id).def : 0;
    source.equipAtk = (source.equipAtk ?? 0) + bonusAtk;
    source.equipDef = (source.equipDef ?? 0) + bonusDef;
  }
  // Equips atados en las filas S/T (duel.cpp:373-389): portador presente y
  // boca arriba, y calificado por tipo/atributo.
  // D11 (L53): cuenta los equips aceptados por host para el efecto propio de
  // Maha Vailo 492 (+500 ATK por equipo, FUN_00546470 case 0x1ec).
  const equipCount = new Map<CardInstance, number>();
  for (const p of state.players.values()) {
    for (const card of p.st) {
      const host = card.boundHost;
      if (!host) continue;
      const rule = findEquip(card.id);
      if (!rule || host.zone !== 'field' || !host.faceUp) continue;
      if (!equipAccepts(rule, host)) continue;
      host.equipAtk = (host.equipAtk ?? 0) + rule.atk;
      host.equipDef = (host.equipDef ?? 0) + rule.def;
      // D11 (L100) Dragonic Attack 1550 (FUN_00546e57): mientras estÃ© atado a
      // un huÃ©sped Warrior cara arriba, el huÃ©sped se TRATA COMO Dragon.
      if (card.id === 1550 && getCardDef(host.id)?.typeCode === 15) {
        host.raceOverride = 1;
      }
      // D11 (L106) Scroll of Bewitchment 1448 (caso de stats 0x546db6):
      // mientras estÃ© atado a un huÃ©sped cara arriba, el huÃ©sped se TRATA
      // COMO el atributo elegido (idempotente, sin cambio de stats).
      if (card.id === 1448 && (card.attrChoice ?? 0) !== 0) {
        host.attrOverride = card.attrChoice;
      }
      // 7 Completed 962 (caso de stats 0x546c7e): sÃ³lo un huÃ©sped Machine
      // (raza 7) gana puntos; la elecciÃ³n guardada elige ATK (1) o DEF (2),
      // +700 cada uno, idempotente.
      if (card.id === 962 && (card.statChoice === 1 || card.statChoice === 2)) {
        if (raceOf(host) === 7) {
          if (card.statChoice === 1) host.equipAtk = (host.equipAtk ?? 0) + 700;
          else host.equipDef = (host.equipDef ?? 0) + 700;
        }
      }
      equipCount.set(host, (equipCount.get(host) ?? 0) + 1);
    }
  }
  for (const [host, count] of equipCount) {
    if (host.id === 492 && host.faceUp) {
      host.equipAtk = (host.equipAtk ?? 0) + 500 * count; // ATK only, never DEF
    }
  }
  for (const p of state.players.values()) {
    for (const card of p.st) {
      const host = card.boundHost;
      if (!host || host.zone !== 'field' || !host.faceUp) continue;
      // D11: EquipFromTrap cards (657, 1060, 1550, 1313, 1540, 71, 1242 trap path)
      // handled by equipParam. 657/1060 also have standby counter.
      if (card.id === 657 || card.id === 1060) {
        const bonus = 500 * (card.standbyCount ?? 0);
        host.equipAtk = (host.equipAtk ?? 0) + bonus;
        host.equipDef = (host.equipDef ?? 0) + bonus;
      } else if (card.equipParam !== undefined) {
        // 1550 (param 2): race rewrite to Dragon handled in main equip loop above
        // 1313 (param 3): no stat change - skip
        // 1540 (param 4): Gradius only - equipAccepts already filters
        // 71 (param 5): force 0/2000 handled later
        // 1242 trap path (param 6): no stat copy, just held storage
        continue;
      }
    }
  }
  // D11 (L96) Shadow Spell 1244: el monstruo atado es 700 mÃ¡s dÃ©bil mientras
  // la trampa sigue boca arriba (0x546a83, sub 0x2bc).
  for (const p of state.players.values()) {
    for (const card of p.st) {
      if (card.id !== 1244 || !card.faceUp) continue;
      const host = card.shadowBound;
      if (!host || host.zone !== 'field' || !host.faceUp) continue;
      host.equipAtk = (host.equipAtk ?? 0) - 700;
      host.equipDef = (host.equipDef ?? 0) - 700;
    }
  }
  // apply_slayer_debuff (duel.cpp:370-393): el âˆ’500 ATK/DEF por cada
  // familiar Slate que este monstruo destruyÃ³ mientras siga BOCARRIA en el
  // campo â€” vive en el contador, asÃ­ que cada recompute lo vuelve a aplicar.
  for (const p of state.players.values()) {
    for (const c of p.field) {
      if (!c.faceUp) continue;
      const stacks = c.slayerDebuff ?? 0;
      if (stacks === 0) continue;
      c.equipAtk = (c.equipAtk ?? 0) - 500 * stacks;
      c.equipDef = (c.equipDef ?? 0) - 500 * stacks;
    }
  }
  // D11 (L98): Cocoon of Evolution 71 FORCES the host's stats to 0 ATK /
  // 2000 DEF instead of adding (FUN_00546eb4 sets [esi+4]=0 and [esi+8]=0x7d0).
  // Applied after all other equips because it REPLACES the stats entirely.
  for (const p of state.players.values()) {
    for (const card of p.st) {
      if (card.id !== 71 || !card.faceUp) continue;
      const host = card.boundHost;
      if (!host || host.zone !== 'field' || !host.faceUp) continue;
      // Force stats: the delta is tracked so the next recompute undoes it.
      const atkBefore = getCardProps(host.id).atk + (host.tempAtk ?? 0) + (host.equipAtk ?? 0) + (host.terrainAtk ?? 0) + (host.atkPenalty ?? 0);
      const defBefore = getCardProps(host.id).def + (host.tempDef ?? 0) + (host.equipDef ?? 0) + (host.terrainDef ?? 0);
      host.equipAtk = (host.equipAtk ?? 0) + (0 - atkBefore);
      host.equipDef = (host.equipDef ?? 0) + (2000 - defBefore);
    }
  }
  // Aqua Chorus (duel.cpp:464-483): monstruos con nombre DUPLICADO (cara
  // arriba, en cualquier lado) ganan +500 ATK y DEF mientras la trampa
  // permanezca activa.
  if (continuousActive(state, Continuous.AquaChorus)) {
    const copies = new Map<number, number>();
    for (const p of state.players.values()) {
      for (const c of p.field) if (c.faceUp) copies.set(c.id, (copies.get(c.id) ?? 0) + 1);
    }
    for (const p of state.players.values()) {
      for (const c of p.field) {
        if (!c.faceUp || (copies.get(c.id) ?? 0) < 2) continue;
        c.equipAtk = (c.equipAtk ?? 0) + 500;
        c.equipDef = (c.equipDef ?? 0) + 500;
      }
    }
  }
}

/**
 * recompute_terrain (duel.cpp:498-541): la carta de campo ACTIVA aplica su
 * delta a todos los monstruos BOCARRIA de AMOS lados. El delta anterior se
 * deshace primero (terrainAtk/terrainDef a 0) y los boca abajo no lo sienten
 * (duel.cpp:513-525). La carta activa es la del Ãºltimo jugador en jugarla si
 * aÃºn estÃ¡ en su zona; si no, la que encuentre primero (duel.cpp:501-508).
 * Termina con recomputeEquips (duel.cpp:540), igual que la referencia.
 */
function recomputeTerrain(state: DuelState): void {
  let active = 0;
  const af = state.activeFieldPlayer !== undefined ? playerOf(state, state.activeFieldPlayer) : undefined;
  if (af && af.fieldZone) {
    active = af.fieldZone.id;
  } else {
    for (const p of state.players.values()) {
      if (p.fieldZone) { active = p.fieldZone.id; break; }
    }
  }
  for (const p of state.players.values()) {
    for (const c of p.field) {
      if (!c) continue; // skip empty slots
      // Deshacer el delta previo (cards sin terreno quedan intactas).
      c.terrainAtk = 0;
      c.terrainDef = 0;
      // Solo los boca arriba sienten el terreno (duel.cpp:523-525).
      if (active === 0 || !c.faceUp) continue;
      const def = getCardDef(c.id);
      if (!def) continue;
      const effect = terrainEffect(active, raceOf(c), attributeOf(c), c.position === 'defense');
      if (effect.atk === 0 && effect.def === 0) continue;
      c.terrainAtk = effect.atk;
      c.terrainDef = effect.def;
    }
  }
  recomputeEquips(state); // duel.cpp:540
}

/**
 * sweep_circles (duel.cpp:180-256): equips + held + cÃ­rculos + locks. Un
 * equip sale cuando su portador desaparece o queda boca abajo (duel.cpp:184-204)
 * y aplica su EquipLeave; una Spellbinding Circle atada sale cuando su objetivo
 * ya no estÃ¡ bloqueado (duel.cpp:206-215); el circle_locked se limpia si nadie
 * la sostiene (duel.cpp:218-225); un lock de monstruo vive mientras la fuente
 * estÃ© boca arriba y su objetivo bloqueado (duel.cpp:236-254). Termina con
 * recompute (duel.cpp:255).
 */
function sweepEquips(state: DuelState): void {
  for (const [game, p] of state.players) {
    for (let i = p.st.length - 1; i >= 0; i--) {
      const card = p.st[i];
      if (!card.boundHost || !card.faceUp) continue; // bind_kind != 2 / boca abajo (duel.cpp:166)
      const host = card.boundHost;
      if (host.zone === 'field' && host.faceUp) continue; // sigue atado a su portador
      p.st.splice(i, 1);
      card.boundHost = undefined;
      const rule = findEquip(card.id);
      if (rule && rule.leave === 'DeckTop') {
        card.zone = 'deck';
        p.deck.push(card.id); // el tope del mazo web es el FINAL (drawCards usa pop)
        state.log.push(`${getCardName(card.id)} returns to the top of ${gameName(game)}'s Deck.`);
      } else if (rule && rule.leave === 'ToOwnerHand') {
        // Ekibyo Drakmord 1548 (0x56561c): a la mano de su controlador.
        card.zone = 'hand';
        card.summoningSick = true;
        p.hand.push(card);
        state.log.push(`${getCardName(card.id)} returns to ${gameName(game)}'s hand.`);
      } else {
        card.zone = 'grave';
        p.grave.push(card.id);
        state.log.push(`${getCardName(card.id)} is sent to the Graveyard.`);
        if (rule && rule.leave === 'Burn500') {
          const opp = opponentOf(state, game)!;
          opp.lp -= 500;
          state.log.push(`${gameName(opp.game)} takes 500 damage. LP: ${opp.lp}.`);
          checkLifePoints(state, opp.game); // duel.cpp:200
        }
      }
    }
  }
  // Spellbinding Circle atada (bind_kind 1): sale con su objetivo (duel.cpp:206-215).
  const circleBound = new Set<CardInstance>();
  for (const [game, p] of state.players) {
    for (let i = p.st.length - 1; i >= 0; i--) {
      const card = p.st[i];
      if (card.circleBound === undefined) continue; // no es una Circle
      const target = card.circleBound;
      if (target && target.zone === 'field' && target.circleLocked) {
        circleBound.add(target);
        continue; // sigue atada a su objetivo bloqueado
      }
      p.st.splice(i, 1);
      card.circleBound = undefined;
      card.zone = 'grave';
      p.grave.push(card.id);
      state.log.push(`${getCardName(card.id)} is sent to the Graveyard.`);
    }
  }
  for (const p of state.players.values()) {
    for (const c of p.field) {
      if (c.circleLocked && !circleBound.has(c)) c.circleLocked = false; // duel.cpp:218-225
    }
  }
  // D11 (L96) Shadow Spell atada: sale con su objetivo (igual que la Circle,
  // pero bloquea con shadowLocked, no con circleLocked).
  for (const [game, p] of state.players) {
    for (let i = p.st.length - 1; i >= 0; i--) {
      const card = p.st[i];
      if (card.id !== 1244 || card.shadowBound === undefined) continue;
      const target = card.shadowBound;
      if (target && target.zone === 'field' && target.faceUp) continue; // sigue atada
      if (target) target.shadowLocked = false;
      p.st.splice(i, 1);
      card.shadowBound = undefined;
      card.zone = 'grave';
      p.grave.push(card.id);
      state.log.push(`${getCardName(card.id)} is sent to the Graveyard.`);
    }
  }
  for (let i = state.held.length - 1; i >= 0; i--) {
    const held = state.held[i];
    const source = held.source;
    if (source.zone === 'field' && source.faceUp) continue;
    state.held.splice(i, 1);
    held.card.zone = 'grave';
    const gp = playerOf(state, held.owner);
    if (gp) gp.grave.push(held.card.id);
    state.log.push(`The held ${getCardName(held.card.id)} is sent to the Graveyard.`);
  }
  // Monstruos que bloquean a otro mientras estÃ©n boca arriba (duel.cpp:236-254).
  const lockedBySource = new Set<CardInstance>();
  for (const p of state.players.values()) {
    for (const source of p.field) {
      const target = source.lockTarget;
      if (target === undefined) continue;
      if (!source.faceUp || target.zone !== 'field' || !target.attackLocked) {
        source.lockTarget = undefined;
        continue;
      }
      lockedBySource.add(target);
    }
  }
  for (const p of state.players.values()) {
    for (const c of p.field) {
      if (c.attackLocked && !lockedBySource.has(c)) c.attackLocked = false;
    }
  }
  recomputeTerrain(state); // sweep_circles termina en recompute_terrain (duel.cpp:258)
}

/**
 * apply_monster_lock (duel.cpp:323-337): el primer monstruo `owner` cuya
 * primera op es LockOpponentMonster y que aÃºn no sostiene un lock pasa a
 * mantener `target.attack_locked` mientras estÃ© en el campo.
 */
function applyMonsterLock(state: DuelState, owner: Game, target: CardInstance): void {
  const p = playerOf(state, owner);
  if (!p) return;
  for (const source of p.field) {
    if (source.lockTarget !== undefined) continue;
    const fx = effectTable.find(source.id);
    if (!fx || fx.ops.length === 0 || fx.ops[0].kind !== OpKind.LockOpponentMonster) continue;
    source.lockTarget = target;
    target.attackLocked = true;
    state.log.push(`${getCardName(source.id)} prevents ${getCardName(target.id)} from attacking while it is face-up.`);
    return;
  }
}

/** held_monster (duel.hpp:465-466): el monstruo que la fuente sostiene, o null. */
export function heldMonster(state: DuelState, source: CardInstance): CardInstance | null {
  const held = state.held.find((e) => e.source === source);
  return held ? held.card : null;
}

/**
 * relinquished_guard (duel.cpp:268-279): mientras Relinquished (730) sostiene
 * un monstruo, la destrucciÃ³n le pasa al SOSTENIDO (al cementerio de SU dueÃ±o)
 * y Relinquished vuelve a 0/0. Devuelve true si bloqueÃ³ la destrucciÃ³n.
 */
function relinquishedGuard(state: DuelState, holder: CardInstance): boolean {
  if (!holder.faceUp || holder.id !== 730) return false;
  // D11 (L81): un hold de 1242 no redirige la destrucciÃ³n (sin decodificar).
  const idx = state.held.findIndex((e) => e.source === holder && e.relinquishedStyle !== false);
  if (idx < 0) return false;
  const held = state.held.splice(idx, 1)[0];
  held.card.zone = 'grave';
  const gp = playerOf(state, held.owner);
  if (gp) gp.grave.push(held.card.id);
  state.log.push(`The held ${getCardName(held.card.id)} is destroyed instead.`);
  recomputeEquips(state); // Relinquished 0/0 de nuevo (duel.cpp:275)
  return true;
}

/** restrict_blocks (duel.cpp:281-289): Thousand-Eyes Restrict boca arriba. */
function restrictBlocks(state: DuelState, card: CardInstance): boolean {
  let count = 0;
  for (const p of state.players.values()) {
    for (const c of p.field) if (c.faceUp && c.id === 1334) count++;
  }
  if (card.faceUp && card.id === 1334) count--;
  return count > 0;
}

/**
 * D11 (L101): EQUIP cards that stop their host from attacking. The original
 * checks them inside FUN_00571810, right next to the Spellbinding Circle and
 * Shadow Spell binds:
 *   0x545620(side, zone, 0x58b) -> Mask of the Accursed 1419, any host
 *   0x545730(side, zone, 0x60c) -> Ekibyo Drakmord 1548, any host
 *   0x545730(side, zone, 0x417) -> Paralyzing Potion 1047, refused only when
 *                                   the host race != 7 (Machine)
 * All three are Equip Spells bound to the host (bind_kind 2 / boundHost).
 */
export function equipAttackLocked(state: DuelState, host: CardInstance): boolean {
  if (host.zone !== 'field') return false;
  for (const p of state.players.values()) {
    for (const card of p.st) {
      if (card.boundHost !== host || !card.faceUp) continue;
      if (card.id === 1419 || card.id === 1548) return true;
      if (card.id === 1047 && raceOf(host) !== 7) return true;
    }
  }
  return false;
}

/**
 * Activa una magia normal desde la mano (KIND_ACTIVATE_HAND del engine):
 * solo Main Phase, solo en tu turno, con la precondiciÃ³n cumplida. La carta
 * sale de la mano antes de resolver y va al cementerio despuÃ©s.
 */
// ------------------------------------------ efectos continuos (T25)

/**
 * continuous.hpp:15-35 â€” mismo orden del enum C++: los spells van primero
 * hasta GravekeepersServant, despuÃ©s los traps (continuous.cpp:27-35 usa
 * `kind <= GravekeepersServant` para el corte).
 */
export const Continuous = {
  None: 'None',
  Toll: 'Toll',
  ChainEnergy: 'ChainEnergy',
  MessengerOfPeace: 'MessengerOfPeace',
  InsectBarrier: 'InsectBarrier',
  VengefulBogSpirit: 'VengefulBogSpirit',
  DarkDoor: 'DarkDoor',
  CardOfSafeReturn: 'CardOfSafeReturn',
  GravekeepersServant: 'GravekeepersServant',
  GravityBind: 'GravityBind',
  MaskOfRestrict: 'MaskOfRestrict',
  SolemnWishes: 'SolemnWishes',
  AquaChorus: 'AquaChorus',
  MagicThorn: 'MagicThorn',
  RobbinGoblin: 'RobbinGoblin',
  LightOfIntervention: 'LightOfIntervention',
  FairyBox: 'FairyBox',
  ShadowSpell: 'ShadowSpell',
} as const;
export type ContinuousKind = (typeof Continuous)[keyof typeof Continuous];

/** continuous.cpp:5-25 â€” tabla literal de ids (los ids SON la spec). */
const CONTINUOUS_KIND: Record<number, ContinuousKind> = {
  1066: 'Toll',
  1078: 'ChainEnergy',
  1131: 'MessengerOfPeace',
  1352: 'InsectBarrier',
  1552: 'VengefulBogSpirit',
  1538: 'DarkDoor',
  1429: 'CardOfSafeReturn',
  1063: 'GravekeepersServant',
  1323: 'GravityBind',
  1418: 'MaskOfRestrict',
  1305: 'SolemnWishes',
  1178: 'AquaChorus',
  1038: 'MagicThorn',
  1045: 'RobbinGoblin',
  1151: 'LightOfIntervention',
  1424: 'FairyBox',
  1244: 'ShadowSpell',
};

/** Spells del enum: los kinds hasta GravekeepersServant (continuous.cpp:27-30). */
const CONTINUOUS_SPELLS = new Set<ContinuousKind>([
  'Toll', 'ChainEnergy', 'MessengerOfPeace', 'InsectBarrier',
  'VengefulBogSpirit', 'DarkDoor', 'CardOfSafeReturn', 'GravekeepersServant',
]);

export function continuousKind(id: number): ContinuousKind {
  return CONTINUOUS_KIND[id] ?? Continuous.None;
}

/** continuous.cpp:27-30: magia continua (se activa desde la mano, cara arriba). */
export function isContinuousSpell(id: number): boolean {
  const kind = continuousKind(id);
  return kind !== Continuous.None && CONTINUOUS_SPELLS.has(kind);
}

/** continuous.cpp:32-35: trampa continua (se setea y se activa en Main propia). */
export function isContinuousTrap(id: number): boolean {
  const kind = continuousKind(id);
  return kind !== Continuous.None && !CONTINUOUS_SPELLS.has(kind);
}

/**
 * duel.cpp:469-476: hay una carta cara arriba de `kind` en la fila S/T de
 * CUALQUIER lado. Solo la fila S/T (el field zone y los held no cuentan).
 */
export function continuousActive(state: DuelState, kind: ContinuousKind): boolean {
  for (const p of state.players.values()) {
    for (const card of p.st) {
      if (card.faceUp && continuousKind(card.id) === kind) return true;
    }
  }
  return false;
}

/** duel.cpp:478-483: variante del lado de `game`. */
export function continuousActiveFor(state: DuelState, kind: ContinuousKind, game: Game): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  return p.st.some((card) => card.faceUp && continuousKind(card.id) === kind);
}

/**
 * thorn_discard (duel.cpp:609-613): Magic Thorn (1038) cuesta 500 LP por
 * cada carta que un efecto hace descartar â€” la controla el RIVAL del que
 * descarta (continuous_active_for(MagicThorn, 1 - player)), y el que
 * descarta es quien paga.
 */
function thornDiscard(state: DuelState, player: Game, count: number): void {
  if (count <= 0 || !continuousActiveFor(state, Continuous.MagicThorn, otherGame(state, player))) return;
  const p = playerOf(state, player);
  if (!p) return;
  p.lp -= 500 * count;
  state.log.push(`${gameName(player)} pays ${500 * count} LP to Magic Thorn. LP: ${p.lp}.`);
  checkLifePoints(state, player); // duel.cpp:612
}

/**
 * duel.cpp:485-490 â€” Chain Energy (1078): jugar o setear una carta de la
 * mano cuesta 500 LP mientras estÃ© activa; con 500 LP o menos el jugador NO
 * puede pagar y la acciÃ³n se rechaza sin tocar nada (lp <= 500 â†’ false).
 */
function payHandPlayCost(state: DuelState, game: Game): boolean {
  if (!continuousActive(state, Continuous.ChainEnergy)) return true;
  const p = playerOf(state, game);
  if (!p || p.lp <= 500) return false;
  p.lp -= 500;
  state.log.push(`${gameName(game)} pays 500 LP to play a card (Chain Energy). LP: ${p.lp}.`);
  return true;
}

/**
 * duel.cpp:492-505 â€” continuos que RECHAZAN el ataque del `player`: Gravity
 * Bind (nivel >= 4), Messenger of Peace (ATK >= 1500), Insect Barrier (los
 * insectos del RIVAL, activa en `1 - player`), Vengeful Bog Spirit (invocado
 * o flip-summoned este turno), The Dark Door (un ataque por turno) y Toll
 * (atacar con 500 LP o menos).
 */
function attackBlockedByContinuous(state: DuelState, game: Game, attacker: CardInstance): boolean {
  const props = getCardProps(attacker.id);
  if (continuousActive(state, Continuous.GravityBind) && props.level >= 4) return true;
  if (continuousActive(state, Continuous.MessengerOfPeace) && getCardProps(attacker.id).atk >= 1500) return true;
  if (continuousActiveFor(state, Continuous.InsectBarrier, otherGame(state, game)) &&
      raceOf(attacker) === 10) {
    return true;
  }
  if (continuousActive(state, Continuous.VengefulBogSpirit) &&
      (attacker.summonedThisTurn || attacker.flipSummonedThisTurn)) {
    return true;
  }
  if (continuousActive(state, Continuous.DarkDoor) && (state.attacksThisTurn[game] ?? 0) >= 1) return true;
  if (continuousActive(state, Continuous.Toll) && (playerOf(state, game)?.lp ?? 0) <= 500) return true;
  return false;
}

/**
 * duel.cpp:507-531 â€” costos de mantenimiento en la Standby Phase PROPIA:
 * Fairy Box resta 500 LP (y se destruye si no puede, lp > 500), Messenger of
 * Peace resta 100 LP (idem lp > 100). Solo cartas cara arriba de la fila S/T
 * del jugador del turno.
 */
function standbyEffects(state: DuelState, game: Game): void {
  const p = playerOf(state, game);
  if (!p) return;
  for (const card of [...p.st]) {
    if (!card.faceUp || continuousKind(card.id) !== Continuous.FairyBox) continue;
    if (p.lp > 500) {
      p.lp -= 500;
      state.log.push(`${gameName(game)} pays 500 LP for Fairy Box. LP: ${p.lp}.`);
    } else {
      const idx = p.st.indexOf(card);
      if (idx >= 0) p.st.splice(idx, 1);
      card.zone = 'grave';
      p.grave.push(card.id);
      state.log.push(`Fairy Box is destroyed: ${gameName(game)} cannot pay its cost.`);
    }
  }
  // Stim-Pack 1060 / Metalmorph 657 / Germ Infection 1046: +1 per own Standby Phase.
  for (const card of p.st) {
    if (card.id === 657 || card.id === 1060 || card.id === 1046) {
      card.standbyCount = (card.standbyCount ?? 0) + 1;
    }
  }
  // D11 (L101): 1419 Mask of the Accursed â€” decoded walk 0x577236: por CADA
  // monstruo boca arriba del jugador de Standby se cuentan los 1419
  // equipados a Ã©l (el equip puede vivir en la fila del RIVAL, filtro
  // any-host 0x54fe6c) y el CONTROLADOR DEL HUÃ‰SPED pierde countÃ—500 por
  // 0x54ef90. SIN gate de LP: la pÃ©rdida es cruda.
  let accursedBurn = 0;
  for (const host of p.field) {
    if (!host.faceUp) continue;
    let count = 0;
    for (const q of state.players.values()) {
      for (const card of q.st) {
        if (card.id === 1419 && card.faceUp && card.boundHost === host) count++;
      }
    }
    accursedBurn += 500 * count;
  }
  if (accursedBurn > 0) {
    p.lp -= accursedBurn;
    state.log.push(`${gameName(game)} takes ${accursedBurn} LP damage for Mask of the Accursed. LP: ${p.lp}.`);
    checkLifePoints(state, game);
  }
  // Ekibyo Drakmord 1548: cuenta sus propias Standby Phases (walker
  // 0x576810 lee los bits de contador del equip) y en la 2da destruye al
  // huÃ©sped (0x54e420); el equip vuelve a la mano del dueÃ±o por su leave.
  for (const card of p.st) {
    if (card.id === 1548 && card.faceUp) {
      card.standbyCount = (card.standbyCount ?? 0) + 1;
    }
  }
  for (let i = p.st.length - 1; i >= 0; i--) {
    const card = p.st[i];
    if (card.id !== 1548 || !card.faceUp) continue;
    const host = card.boundHost;
    if (!host || host.zone !== 'field' || !host.faceUp) continue;
    if ((card.standbyCount ?? 0) < 2) continue;
    const hostIdx = host.owner === game ? p.field.indexOf(host) : playerOf(state, host.owner)!.field.indexOf(host);
    destroyMonster(state, host.owner, hostIdx, false);
    state.log.push(`Ekibyo Drakmord destroys ${getCardName(host.id)}.`);
    // El equip vuelve a la mano del dueÃ±o (leave 0x56561c) sin pasar por el sweep.
    p.st.splice(i, 1);
    card.boundHost = undefined;
    card.zone = 'hand';
    card.summoningSick = true;
    p.hand.push(card);
    state.log.push(`${getCardName(card.id)} returns to ${gameName(game)}'s hand.`);
  }
  for (const card of [...p.st]) {
    if (!card.faceUp || continuousKind(card.id) !== Continuous.MessengerOfPeace) continue;
    if (p.lp > 100) {
      p.lp -= 100;
      state.log.push(`${gameName(game)} pays 100 LP for Messenger of Peace. LP: ${p.lp}.`);
    } else {
      const idx = p.st.indexOf(card);
      if (idx >= 0) p.st.splice(idx, 1);
      card.zone = 'grave';
      p.grave.push(card.id);
      state.log.push(`Messenger of Peace is destroyed: ${gameName(game)} cannot pay its cost.`);
    }
  }
}

/**
 * duel.cpp:766-784 â€” al entrar en Main1 tras la Standby, los espÃ­ritus
 * (Aqua Spirit 1517 / Garuda 1519) DEL LADO NO-TURNADO con un monstruo
 * rival boca arriba encolan su self-trigger OnOpponentStandby (una vez por
 * id) y se abre la ventana para su controlador.
 */
function queueOpponentStandbyTriggers(state: DuelState): void {
  const turnP = playerOf(state, state.turnPlayer);
  const owner = opponentOf(state, state.turnPlayer);
  if (!turnP || !owner) return;
  const rivalFaceUp = turnP.field.some((c) => c.faceUp); // duel.cpp:769-772
  const queued: number[] = [];
  for (const slot of owner.field) {
    if (!rivalFaceUp || !slot.faceUp) continue;
    const fx = effectTable.find(slot.id);
    if (!fx || fx.timing !== EffectTiming.OnOpponentStandby) continue;
    if (queued.includes(slot.id)) continue; // dedup por id (duel.cpp:779)
    queued.push(slot.id);
    state.selfTriggers.push({ player: owner.game, cardId: slot.id });
  }
  openNextSelfTrigger(state); // duel.cpp:783
}

/**
 * D11 (L98): Jinzo 751 or Royal Decree 1033 face-up on either side negates
 * all Trap Card activations (0x56a950 predicate, bit 0x40 in 0xa133ec).
 * Both share ONE bit, so the original treats them identically.
 */
function trapsNegated(state: DuelState): boolean {
  const kJinzo = 751;
  const kRoyalDecree = 1033;
  for (const p of state.players.values()) {
    for (const c of p.field) {
      if (c.faceUp && (c.id === kJinzo || c.id === kRoyalDecree)) return true;
    }
  }
  return false;
}

/**
 * D11 (L98): Imperial Order 1154 face-up on either side negates all Spell
 * Card activations (0x56a9b0 predicate, bit 0x20 in 0xa133ec).
 */
function spellsNegated(state: DuelState): boolean {
  const kImperialOrder = 1154;
  for (const p of state.players.values()) {
    for (const c of p.field) {
      if (c.faceUp && c.id === kImperialOrder) return true;
    }
  }
  return false;
}

/**
 * activate_continuous_trap (duel.cpp:638-727): la trampa CONTINUA seteada
 * se voltea cara arriba en la Main Phase del DUEÃ‘O, sin EffectTable â€” su
 * efecto es la regla que continuous_active lee (duel.cpp:683-687). La rama
 * Gamble (1303) no es continua: se consume y resuelve una moneda
 * (duel.cpp:710-721); Ceasefire (1150) queda fuera de T29.
 */
export function activateContinuousTrap(state: DuelState, game: Game, cardId: number): boolean {
  if (duelOver(state)) return false;
  if (state.window) return false; // WindowOpen (duel.cpp:640)
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false; // WrongPhase (duel.cpp:641)
  if (state.turnPlayer !== game) return false; // players_[current_] (duel.cpp:643)
  if (trapsNegated(state)) return false; // D11 (L98): Jinzo/Decree negates traps
  const p = playerOf(state, game);
  if (!p) return false;
  const idx = p.st.findIndex((c) => c.id === cardId && !c.faceUp);
  if (idx === -1) return false;
  const card = p.st[idx];
  if (card.setThisTurn) return false; // TrapJustSet (duel.cpp:650)
  if (card.id === 1303) {
    // Gamble (duel.cpp:710-721): lista solo con rival en 6+ y nosotros en
    // 2 o menos; la trampa se consume y la moneda decide (resolve_gamble).
    if (!gambleReady(state, game)) return false; // NoEffect (duel.cpp:713)
    p.st.splice(idx, 1);
    card.zone = 'grave';
    p.grave.push(card.id);
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    replayRecord(state, actionLine('activate_set', idx, 0));
    resolveGamble(state, game);
    openNextSelfTrigger(state); // duel.cpp:719
    return true;
  }
  // Main-phase normal traps (core duel.cpp:731-740, 760-765): una trampa
  // seteada con OnMainPhaseTrap se activa manualmente, resuelve UNA vez y
  // sale del campo (a diferencia de las continuas, que quedan boca arriba).
  const mainFx = effectTable.find(cardId);
  if (mainFx && mainFx.timing === EffectTiming.OnMainPhaseTrap
      && requirementMet(state, game, mainFx.requirement)) {
    p.st.splice(idx, 1);
    card.zone = 'grave';
    p.grave.push(card.id);
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    // Skull Dice 1204: el fx del dado ya aporta dice.wav (Android reemplaza
    // magic_active), asÃ­ que el Activate no debe sonar tambiÃ©n.
    fxPush(state, { kind: 'Activate', side: fxSide(state, game), cardId, silent: cardId === 1204 });
    replayRecord(state, actionLine('activate_set', idx, 0));
    resolveEffect(state, game, mainFx, 0, { sourceId: cardId });
    pushActivationReaction(state, game, cardId, true);
    openNextSelfTrigger(state);
    return true;
  }
  if (card.id === 1244) {
    // D11 (L96) Shadow Spell: trampa continua que se ATA a un monstruo rival
    // boca arriba (0x545620 con 0x4dc). No puede atacar (FUN_00544100) y es
    // 700 mÃ¡s dÃ©bil (0x546a83). Objetivo: el mÃ¡s fuerte del rival
    // (aproximaciÃ³n documentada del chooser, como en el core).
    const foe = otherGame(state, game);
    const opp = playerOf(state, foe);
    let target = -1;
    let bestAtk = -1;
    if (opp) {
      for (let z = 0; z < opp.field.length; z++) {
        const m = opp.field[z];
        if (m.faceUp && atkOf(m) > bestAtk) { bestAtk = atkOf(m); target = z; }
      }
    }
    if (!opp || target < 0) return false; // NoEffect: nada que atar
    const m = opp.field[target];
    card.faceUp = true;
    card.setThisTurn = false;
    card.shadowBound = m;
    m.shadowLocked = true;
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    fxPush(state, { kind: 'Activate', side: fxSide(state, game), cardId });
    replayRecord(state, actionLine('activate_set', idx, 0));
    recomputeTerrain(state);
    pushActivationReaction(state, game, cardId, true);
    openNextSelfTrigger(state);
    return true;
  }
  if (!isContinuousTrap(card.id)) return false; // NoEffect (duel.cpp:646-648)
  card.faceUp = true;
  card.setThisTurn = false;
  state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
  fxPush(state, { kind: 'Activate', side: fxSide(state, game), cardId });
  replayRecord(state, actionLine('activate_set', idx, 0));
  recomputeTerrain(state); // ref: recompute_terrain (duel.cpp:686)
  pushActivationReaction(state, game, cardId, true);
  openNextSelfTrigger(state); // duel.cpp:687
  return true;
}

/** gamble_ready (duel.cpp:2247-2249): rival con 6+ cartas y nosotros con <= 2. */
function gambleReady(state: DuelState, game: Game): boolean {
  const p = playerOf(state, game);
  const opp = opponentOf(state, game);
  if (!p || !opp) return false;
  return opp.hand.length >= 6 && p.hand.length <= 2;
}

/**
 * resolve_gamble (duel.cpp:2251-2259): llamada automÃ¡tica (la mitad del
 * RNG); acierto â†’ roba hasta 5 cartas, falto â†’ pierde su prÃ³ximo turno
 * (skip_next_turn_, consumido en endTurn/duel.cpp:779-784).
 */
function resolveGamble(state: DuelState, game: Game): void {
  const p = playerOf(state, game);
  if (!p) return;
  const call = Math.floor(rand(state) * 2); // llamada automÃ¡tica
  if (tossCoin(state, game, 1303, call) === call) {
    while (p.hand.length < 5 && !duelOver(state)) drawCards(state, game, 1);
    state.log.push(`${gameName(game)} called it right and draws until 5 cards.`);
  } else {
    state.skipNextTurn[game] = true;
    state.log.push(`${gameName(game)} called it wrong and will skip its next turn.`);
  }
}

// ----------------------------------------- invocaciÃ³n ritual (T27)

/**
 * rituals.cpp:8-20 â€” la tabla de rituales (hechizo, monstruo, nivel) leÃ­da
 * del exe en 0x5aa9f0. `level` es el total mÃ­nimo de Estrellas de Nivel que
 * deben ofrecerse como Tributo (campo o mano).
 */
export interface RitualRule {
  spell: number;
  monster: number;
  level: number;
}

const RITUAL_RULES: readonly RitualRule[] = [
  { spell: 672, monster: 355, level: 7 },
  { spell: 670, monster: 359, level: 8 },
  { spell: 669, monster: 363, level: 8 },
  { spell: 673, monster: 364, level: 6 },
  { spell: 675, monster: 700, level: 6 }, // Commencement Dance -> Performance of Sword
  { spell: 676, monster: 701, level: 6 }, // Hamburger Recipe -> Hungry Burger
  { spell: 678, monster: 703, level: 7 }, // Novox's Prayer -> Skull Guardian
  { spell: 693, monster: 708, level: 7 },
  { spell: 691, monster: 709, level: 8 }, // Turtle Oath -> Crab Turtle
  { spell: 696, monster: 715, level: 7 },
  { spell: 695, monster: 716, level: 8 },
  { spell: 699, monster: 717, level: 7 },
  { spell: 698, monster: 718, level: 6 }, // Revival of Dokurorider -> Dokurorider
  { spell: 720, monster: 721, level: 8 }, // Dark Magic Ritual -> Magician of Black Chaos
  { spell: 958, monster: 730, level: 1 }, // Black Illusion Ritual -> Relinquished
  { spell: 1416, monster: 1411, level: 8 }, // Curse of the Masked Beast -> The Masked Beast
];

/** find_ritual (rituals.cpp:24-29): la regla de UN hechizo ritual, o null. */
export function findRitual(spellId: number): RitualRule | null {
  for (const rule of RITUAL_RULES) {
    if (rule.spell === spellId) return rule;
  }
  return null;
}

/** plan_ritual (duel.hpp:660-665): lo que una invocaciÃ³n ritual consumirÃ­a. */
export interface RitualPlan {
  monsterIndex: number;  // el monstruo ritual en la mano
  fieldZones: number[];  // monstruos propios del campo ofrecidos
  handIndices: number[]; // monstruos de la mano ofrecidos
}

export type RitualPlanResult =
  | { ok: true; plan: RitualPlan }
  | { ok: false; error: 'NoEffect' | 'InvalidTarget' | 'ZoneFull' };

/**
 * plan_ritual (duel.cpp:2619-2713): valida y arma el plan de una invocaciÃ³n
 * ritual con la magia en `spellIndex` de la mano. `choice` 0 deja que el
 * motor elija los Tributos (los MÃS pocos, Nivel mÃ¡s alto primero, y descarta
 * los que sobren); si no, 1 + mÃ¡scara de bits: bit z = zona propia de campo z,
 * bit 5 + i = carta i de la mano (la mano ANTES de que la magia salga).
 * Rechazos: NoEffect (el monstruo ritual no estÃ¡ en la mano / no alcanzan las
 * Estrellas), InvalidTarget (mÃ¡scara mala) o ZoneFull (sin zona libre).
 */
export function planRitual(
  state: DuelState,
  game: Game,
  rule: RitualRule,
  spellIndex: number,
  choice: number,
): RitualPlanResult {
  const p = playerOf(state, game);
  if (!p) return { ok: false, error: 'NoEffect' };
  const monsterIndex = p.hand.findIndex((c, i) => i !== spellIndex && c.id === rule.monster);
  if (monsterIndex === -1) return { ok: false, error: 'NoEffect' }; // duel.cpp:2630-2633
  interface Candidate {
    field: boolean;
    index: number;
    level: number;
  }
  const candidates: Candidate[] = [];
  for (let z = 0; z < p.field.length; z++) {
    candidates.push({ field: true, index: z, level: getCardProps(p.field[z].id).level });
  }
  for (let i = 0; i < p.hand.length; i++) {
    if (i === monsterIndex || i === spellIndex) continue;
    const def = lookupCard(p.hand[i].id);
    if (def && !def.isSpell && !def.isTrap) {
      candidates.push({ field: false, index: i, level: getCardProps(p.hand[i].id).level });
    }
  }
  const bit = (c: Candidate) => 1 << (c.field ? c.index : 5 + c.index);
  const chosen: Candidate[] = [];
  if (choice !== 0) {
    const mask = choice - 1;
    let known = 0;
    let total = 0;
    for (const c of candidates) {
      known |= bit(c);
      if ((mask & bit(c)) !== 0) {
        chosen.push(c);
        total += c.level;
      }
    }
    if ((mask & ~known) !== 0 || total < rule.level) {
      return { ok: false, error: 'InvalidTarget' }; // duel.cpp:2664-2667
    }
  } else {
    // El motor elige: orden estable por Nivel descendente, toma los mÃ­nimos
    // que lleguen al total, y descarta lo que sobra empezando por el de
    // Nivel mÃ¡s bajo (duel.cpp:2668-2689).
    const sorted = [...candidates].sort((a, b) => b.level - a.level);
    let total = 0;
    for (const c of sorted) {
      if (total >= rule.level) break;
      chosen.push(c);
      total += c.level;
    }
    if (total < rule.level) return { ok: false, error: 'NoEffect' }; // duel.cpp:2678-2681
    for (let i = chosen.length - 1; i >= 0; i--) {
      if (total - chosen[i].level >= rule.level) {
        total -= chosen[i].level;
        chosen.splice(i, 1);
      }
    }
  }
  // Una zona debe quedar libre DESPUÃ‰S de que los ofrecidos de campo salgan
  // (duel.cpp:2690-2702); el campo web es compacto, asÃ­ que la "primera zona
  // libre" es min(liberadas) o el final (misma fÃ³rmula que la fusiÃ³n).
  const offeredField = chosen.filter((c) => c.field).length;
  if (MAX_FIELD - p.field.length + offeredField === 0) {
    return { ok: false, error: 'ZoneFull' };
  }
  const plan: RitualPlan = { monsterIndex, fieldZones: [], handIndices: [] };
  for (const c of chosen) {
    if (c.field) plan.fieldZones.push(c.index);
    else plan.handIndices.push(c.index);
  }
  return { ok: true, plan };
}

export function activateHandSpell(
  state: DuelState, game: Game, cardId: number, choice = 0, option = 0,
): boolean {
  if (duelOver(state)) return false;
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false;
  if (state.turnPlayer !== game) return false;
  if (state.window) return false; // WindowOpen: una ventana bloquea acciones
  if (spellsNegated(state)) return false; // D11 (L98): Imperial Order negates spells
  const p = playerOf(state, game);
  if (!p) return false;
  const def = lookupCard(cardId);
  const idx = p.hand.findIndex((c) => c.id === cardId);
  if (idx === -1) return false;
  // EspÃ­ritus (duel.cpp:2291-2318): SE INVOCAN ESPECIAL desde la mano
  // retirando del juego 1 monstruo del Atributo propio del cementerio
  // (choice = 1 + su posiciÃ³n, 0 = el primero), pagando Chain Energy.
  const spiritAttribute = SPIRIT_ATTRIBUTES[cardId];
  if (spiritAttribute !== undefined) {
    const pool: number[] = [];
    for (let i = 0; i < p.grave.length; i++) {
      const d = lookupCard(p.grave[i]);
      if (d && !d.isSpell && !d.isTrap && d.attribute === spiritAttribute) pool.push(i);
    }
    if (pool.length === 0) return false; // NoEffect (duel.cpp:2295)
    if (p.field.length >= MAX_FIELD) return false; // ZoneFull (duel.cpp:2296-2300)
    if (choice < 0 || choice > pool.length) return false; // InvalidTarget (duel.cpp:2301)
    const removed = pool[choice === 0 ? 0 : choice - 1];
    if (!payHandPlayCost(state, game)) return false; // Chain Energy (duel.cpp:2303)
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    p.grave.splice(removed, 1); // removido del juego (duel.cpp:2305)
    const card = p.hand.splice(idx, 1)[0];
    card.zone = 'field';
    card.position = 'attack';
    card.faceUp = true;
    card.setThisTurn = false;
    card.summoningSick = false;
    card.attacked = false;
    card.positionChanged = false;
    card.summonedThisTurn = true;
    card.specialSummoned = true; // el brillo de una invocaciÃ³n por efecto
    p.field.push(card);
    recomputeTerrain(state); // recompute_terrain (duel.cpp:3194)
    fxPush(state, { kind: 'Reborn', side: fxSide(state, game), zone: p.field.length - 1, cardId });
    state.log.push(`${gameName(game)} Special Summons ${getCardName(cardId)} by removing a monster from play.`);
    replayRecord(state, actionLine('activate_spell', cardId, choice));
    maybeOpenSummonWindow(state, game, card); // duel.cpp:2317
    openNextSelfTrigger(state); // duel.cpp:2318
    return true;
  }
  // D11 (L81): Beast of Gilfer 1242 es un MONSTRUO con efecto Ignition que se
  // activa desde la MANO (los ports no pueden activar desde el Cementerio, que
  // es lo que hace el original). Reutiliza la acciÃ³n "Activar" existente: no
  // aÃ±ade una acciÃ³n de UI nueva. PrecondiciÃ³n y coste se comprueban ANTES de
  // gastar la mano, igual que las magias Ignition.
  const handFx = effectTable.find(cardId);
  if (handFx && handFx.timing === EffectTiming.Ignition &&
      handFx.ops[0]?.kind === OpKind.EquipSelfAsHeldMonster) {
    if (!requirementMet(state, game, handFx.requirement)) return false;
    if (!payHandPlayCost(state, game)) return false; // Chain Energy
    const card = p.hand.splice(idx, 1)[0];
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    replayRecord(state, actionLine('activate_spell', cardId, choice));
    resolveEffect(state, game, handFx, 0, { heldCard: card });
    if (card.zone !== 'removed') {
      // Defensivo: sin huÃ©sped legal, la carta se malgasta como una magia.
      card.zone = 'grave';
      p.grave.push(card.id);
    }
    openNextSelfTrigger(state);
    return true;
  }
  if (!def || !def.isSpell) return false;
  // Carta de campo (duel.cpp:2397-2412): la activaciÃ³n la manda BOCARRIA a
  // la zona de campo del jugador; la carta que estuviera ahÃ­ sale al
  // cementerio, se registra el lado activo y el terreno se recalcula en
  // AMOS lados. Paga Chain Energy ANTES de gastar la mano (duel.cpp:2401).
  if (isFieldSpell(cardId)) {
    if (!payHandPlayCost(state, game)) return false; // lp <= 500: rechazo sin mutar
    const card = p.hand.splice(idx, 1)[0];
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    const prev = p.fieldZone;
    if (prev) {
      prev.zone = 'grave';
      p.grave.push(prev.id); // la anterior carta de campo va al cementerio (duel.cpp:2404)
      state.log.push(`${getCardName(prev.id)} is sent to the Graveyard.`);
    }
    card.zone = 'field';
    card.faceUp = true;
    card.setThisTurn = false;
    card.summoningSick = false;
    p.fieldZone = card;
    state.fieldCard = cardId;
    state.activeFieldPlayer = game; // active_field_player_ (duel.cpp:2409)
    recomputeTerrain(state); // duel.cpp:2410
    openNextSelfTrigger(state); // duel.cpp:2411
    return true;
  }
  // Carta de equip (T24): kEquips NO vive en la EffectTable; va a la fila S/T
  // boca arriba ATADA al objetivo â€” activate_hand_spell del original,
  // duel.cpp:2289-2324.
  if (findEquip(cardId) !== null) {
    const targets = equipTargets(state, game, cardId);
    if (targets.length === 0) return false; // NoEffect: nadie califica
    const code = choice === 0 ? targets[0] : choice; // 0 = primer objetivo (propios primero)
    if (!targets.includes(code)) return false; // InvalidTarget (duel.cpp:2298-2300)
    if (p.st.length >= MAX_ST) return false; // ZoneFull, ANTES de gastar la mano
    const rel = Math.floor((code - 1) / 5);
    const hostSide = rel === 0 ? game : otherGame(state, game);
    const hostZone = (code - 1) % 5;
    const host = playerOf(state, hostSide)?.field[hostZone];
    if (!host) return false; // defensivo: el objetivo ya no estÃ¡
    // Chain Energy (duel.cpp:2312): el equip tambiÃ©n paga.
    if (!payHandPlayCost(state, game)) return false;
    const card = p.hand.splice(idx, 1)[0];
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    card.zone = 'field';
    card.faceUp = true;
    card.setThisTurn = false;
    card.summoningSick = false;
    card.boundHost = host; // bind_kind = 2 (duel.cpp:2318-2320)
    // D11: 1448/962 llevan la elecciÃ³n del prompt en `option` (1448: atributo
    // 1..6; 962: 1 = ATK, 2 = DEF). Un valor fuera de rango (o el default 0)
    // deja la reescritura/bonus inactiva, como el estado pre-prompt original.
    if (card.id === 1448) {
      card.attrChoice = option >= 1 && option <= 6 ? option : undefined;
    } else if (card.id === 962) {
      card.statChoice = option === 1 || option === 2 ? option : undefined;
    }
    p.st.push(card);
    recomputeTerrain(state); // tambiÃ©n aplica el equip (duel.cpp:2322)
    openNextSelfTrigger(state);
    return true;
  }
  // Ritual (duel.cpp:2349-2400): el plan se arma ANTES de pagar; la magia y
  // los ofrecidos van al cementerio y el monstruo ritual de la mano se invoca
  // Especial boca arriba en Ataque.
  const ritual = findRitual(cardId);
  if (ritual) {
    const res = planRitual(state, game, ritual, idx, choice);
    if (!res.ok) return false; // NoEffect / InvalidTarget / ZoneFull (duel.cpp:2354)
    const plan = res.plan;
    // Chain Energy (duel.cpp:2355): es uno de los 8 call sites de
    // pay_hand_play_cost y el rechazo (lp <= 500) no toca nada.
    if (!payHandPlayCost(state, game)) return false;
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    // Materiales de campo â†’ cementerio de SU dueÃ±o (duel.cpp:2357-2365).
    for (const z of plan.fieldZones) {
      const mat = p.field[z];
      const graveOwner = playerOf(state, mat.originalOwner ?? game) ?? p;
      mat.zone = 'grave';
      graveOwner.grave.push(mat.id);
    }
    for (const z of [...plan.fieldZones].sort((a, b) => b - a)) p.field.splice(z, 1);
    sweepEquips(state); // sweep_circles tras salir los ofrecidos (duel.cpp:2366)
    // Mano: el hechizo, los ofrecidos y el monstruo ritual (el monstruo NO va
    // al cementerio, se invoca), todo en Ã­ndice DESCENDENTE para que cada
    // splice no desplace a los demÃ¡s (duel.cpp:2367-2380).
    const summoned = p.hand[plan.monsterIndex];
    const leaving = [...plan.handIndices, plan.monsterIndex, idx].sort((a, b) => b - a);
    for (const i of leaving) {
      const leavingCard = p.hand[i];
      if (i !== plan.monsterIndex) {
        leavingCard.zone = 'grave';
        p.grave.push(leavingCard.id);
      }
      p.hand.splice(i, 1);
    }
    // InvocaciÃ³n: cara arriba, Ataque, InvocaciÃ³n Especial con los flags de
    // turno limpios (duel.cpp:2388-2395).
    summoned.zone = 'field';
    summoned.position = 'attack';
    summoned.faceUp = true;
    summoned.summoningSick = false;
    summoned.attacked = false;
    summoned.setThisTurn = false;
    summoned.positionChanged = false;
    summoned.summonedThisTurn = true;
    summoned.specialSummoned = true; // el brillo de una invocaciÃ³n por efecto
    const insertAt = plan.fieldZones.length > 0 ? Math.min(...plan.fieldZones) : p.field.length;
    p.field.splice(insertAt, 0, summoned);
    recomputeTerrain(state); // recompute_terrain (duel.cpp:3349)
    fxPush(state, { kind: 'Reborn', side: fxSide(state, game), zone: insertAt, cardId: summoned.id });
    state.log.push(`${gameName(game)} Special Summons ${getCardName(ritual.monster)} by Ritual Summon.`);
    replayRecord(state, actionLine('activate_spell', cardId, choice));
    maybeOpenSummonWindow(state, game, summoned); // duel.cpp:2397
    openNextSelfTrigger(state); // duel.cpp:2398
    return true;
  }
  // Magia continua (duel.cpp:2378-2400): entra BOCARRIA en la fila S/T al
  // activarse (Chain Energy, Toll, Messenger of Peace, Dark Door, Gravekeeper's
  // Servant, Card of Safe Return e Insect Barrier â€” continuous.cpp:11-18).
  if (isContinuousSpell(cardId)) {
    if (p.st.length >= MAX_ST) return false; // ZoneFull ANTES de pagar (duel.cpp:2387)
    if (!payHandPlayCost(state, game)) return false; // Chain Energy (duel.cpp:2388)
    const card = p.hand.splice(idx, 1)[0];
    state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
    card.zone = 'field';
    card.faceUp = true;
    card.setThisTurn = false;
    card.summoningSick = false;
    card.boundHost = undefined; // sin binding (duel.cpp:2394-2395)
    p.st.push(card);
    recomputeTerrain(state); // ref: recompute_terrain (duel.cpp:2397)
    replayRecord(state, actionLine('activate_spell', cardId, choice));
    openNextSelfTrigger(state); // duel.cpp:2398
    return true;
  }
  const effect = effectTable.find(cardId);
  if (!effect || effect.timing !== EffectTiming.Ignition) return false;
  if (!requirementMet(state, game, effect.requirement)) return false;
  // Carta 1074: valida el huÃ©sped elegido ANTES de pagar/sacar de la mano,
  // igual que el core (duel.cpp:activate_hand_spell). choice 0 toma el primero.
  const firstKind = effect.ops.length > 0 ? effect.ops[0].kind : OpKind.Draw;
  if (firstKind === OpKind.MoveEquipToMonster && choice !== 0 &&
      !equipTargets(state, game, cardId).includes(choice)) return false;
  // Card 1059 (L47): the human names ONE own tribute zone with the existing
  // OfferOwnMonsters-style mask (choice = 1 + a single own-zone bit). Refuse an
  // empty zone, two bits or stray bits BEFORE paying or leaving the hand.
  if (firstKind === OpKind.OfferBothSidesOneMonster && choice !== 0) {
    const mask = choice - 1;
    let bits = 0;
    let present = 0;
    for (let z = 0; z < MAX_FIELD; z++) {
      if ((mask & (1 << z)) === 0) continue;
      bits++;
      if (z < p.field.length) present++;
    }
    if ((mask & ~0x1f) !== 0 || bits !== 1 || present !== 1) return false;
  }
  // Chain Energy (duel.cpp:2475): la magia normal tambiÃ©n paga al activarse,
  // ANTES de la ventana de contra-magia (el coste ya estÃ¡ pagado igual se niegue).
  if (!payHandPlayCost(state, game)) return false;
  const card = p.hand.splice(idx, 1)[0];
  state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
  // Graceful Dice 1203: Android reemplaza magic_active por dice.wav en el
  // evento de activaciÃ³n; el fx RollDiceBoost ya emite el clip del dado.
  fxPush(state, { kind: 'Activate', side: fxSide(state, game), cardId, silent: cardId === 1203 });
  // Swords of Revealing Light 347 (exe handler 0x401ca0): el original levanta
  // la escena `activate` por regla de carta, para CUALQUIER bando que la active
  // (CutInPresenter.kt:175-194). SÃ³lo Yugi trae el arte gofu de esa escena.
  const human = state.players.keys().next().value as Game | undefined;
  if (human === Game.Yugi) {
    if (cardId === kSwordsOfRevealingLight) {
      fxPush(state, { kind: 'CutIn', side: fxSide(state, game), cardId, sceneKey: 'activate' });
    } else if (game === human) {
      pushActivationReaction(state, game, cardId, false);
    }
    // La activaciÃ³n PROPIA del rival suena una voz por carta (handler 0x401e00,
    // CutInPresenter.kt:200-209): sin escena, duraciÃ³n 0, no bloquea cut-ins.
    if (game !== human) {
      const voice = rivalActivationVoice(cardId, false);
      if (voice) fxPush(state, { kind: 'CutIn', side: fxSide(state, game), cardId, voiceOnly: true, voice });
    }
  }
  replayRecord(state, actionLine('activate_spell', cardId, choice));
  card.zone = 'grave';
  p.grave.push(card.id);
  // Contra-magia (REA 0x55aa80): si el rival puede negar, la resoluciÃ³n se
  // DIFIERE hasta que cierre la ventana; si no, resuelve ya (comportamiento
  // histÃ³rico, sin cambios para los 95 call sites sin contra).
  if (counterForSpell(state, otherGame(state, game), cardId) !== null) {
    maybeOpenSpellWindow(state, game, cardId, choice);
    return true;
  }
  finishPendingSpell(state, game, cardId, choice, effect);
  return true;
}

/** Resuelve el efecto de una magia normal ya activada (o la reanuda al declinar). */
function finishPendingSpell(state: DuelState, game: Game, cardId: number, choice: number, effect: CardEffect): void {
  resolveEffect(state, game, effect, choice, { sourceId: cardId });
  // La resoluciÃ³n pudo destruir monstruos con efecto (Dark Hole â†’ Sangan):
  // los self-triggers encolados se abren al terminar la acciÃ³n (duel.cpp:1050).
  openNextSelfTrigger(state);
}

/**
 * activate_monster_effect (duel.cpp:539-605): efecto de monstruo activado
 * desde el campo (timing OnFieldIgnition) en Main Phase del propio turno,
 * solo boca arriba y con la precondiciÃ³n cumplida. Precondiciones por op:
 * EquipRivalMonster una vez por turno y solo sin sostener nada (duel.cpp:567-578),
 * DoubleOwnAtk/Coin una vez por turno (duel.cpp:559-566), OfferOwnMonsters
 * valida la mÃ¡scara de choice (duel.cpp:584-596). `choice` llega Ã­ntegro al
 * op (effect_choice_, duel.cpp:598); el sourceIndex nombra la fuente como en
 * BoostSelfOnFlip/DoubleOwnAtk (su efecto es de UNA op, el Ã­ndice no se corre).
 */
export function activateMonsterEffect(state: DuelState, game: Game, cardId: number, choice = 0): boolean {
  if (duelOver(state)) return false;
  if (state.window) return false; // WindowOpen (duel.cpp:541)
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false; // WrongPhase
  if (state.turnPlayer !== game) return false; // solo el jugador del turno (current_)
  const p = playerOf(state, game);
  if (!p) return false;
  const idx = p.field.findIndex((c) => c.id === cardId && c.faceUp);
  if (idx === -1) return false; // sin fuente o boca abajo (duel.cpp:548-550)
  const source = p.field[idx];
  const fx = effectTable.find(cardId);
  if (!fx || fx.timing !== EffectTiming.OnFieldIgnition) return false;
  if (!requirementMet(state, game, fx.requirement)) return false;
  const firstKind = fx.ops.length > 0 ? fx.ops[0].kind : OpKind.Draw;
  if (firstKind === OpKind.EquipRivalMonster) {
    if (source.effectUsed) return false; // una vez por turno (duel.cpp:569)
    if (state.held.some((e) => e.source === source)) return false; // ya sostiene
    if (choice !== 0) {
      const oppP = opponentOf(state, game);
      const target = choice - 1;
      if (!oppP || target < 0 || target >= oppP.field.length) return false; // InvalidTarget
    }
  } else if (firstKind === OpKind.DoubleOwnAtk || firstKind === OpKind.CoinEffect) {
    if (source.effectUsed) return false; // una vez por turno (duel.cpp:559-566)
    if (firstKind === OpKind.CoinEffect && (choice < 0 || choice > 2)) return false;
  } else if (firstKind === OpKind.RescueBattleDead && choice !== 0) {
    // choice = 1 + Ã­ndice del candidato; fuera de rango â†’ InvalidTarget
    // sin consumir nada (duel.cpp:598-601).
    if (choice > rescueCandidates(state, game).length) return false;
  } else if (firstKind === OpKind.OfferOwnMonsters && choice !== 0) {
    // MÃ¡scara: bits exactos de los N ofrecidos, todos presentes (duel.cpp:584-596).
    const mask = choice - 1;
    const count = fx.ops.reduce((n, o) => (o.kind === OpKind.OfferOwnMonsters ? o.param : n), 0);
    let bits = 0;
    let present = 0;
    for (let z = 0; z < MAX_FIELD; z++) {
      if ((mask & (1 << z)) === 0) continue;
      bits++;
      if (z < p.field.length) present++;
    }
    if ((mask & ~0x1f) !== 0 || bits !== count || present !== count) return false;
  }
  state.log.push(`${gameName(game)} activates ${getCardName(cardId)}'s effect.`);
  fxPush(state, { kind: 'Activate', side: fxSide(state, game), cardId });
  replayRecord(state, actionLine('activate_monster', idx, choice));
  resolveEffect(state, game, fx, choice, { sourceId: cardId, sourceIndex: idx });
  openNextSelfTrigger(state);
  return true;
}

// ----------------------------------------- ventanas de respuesta (T23)

/** Timing que una ventana de cada kind espera en las trampas seteadas. */
function windowTiming(kind: DuelWindow['kind']): EffectTiming {
  if (kind === 'summon') return EffectTiming.OnSummon;
  if (kind === 'attack') return EffectTiming.OnAttackDeclared;
  if (kind === 'spell') return EffectTiming.OnSpellActivation;
  if (kind === 'trap') return EffectTiming.OnTrapActivation;
  if (kind === 'flip') return EffectTiming.OnFlipSelf;
  return EffectTiming.OnDestroyedSelf;
}

/**
 * maybe_open_summon_window (duel.cpp:1124-1152): tras una invocaciÃ³n cara
 * arriba, la trampa seteada del OPONENTE con timing OnSummon abre la
 * ventana. Trap Hole-like (primera op DestroySummonedMonster) solo
 * responde a ATK >= 1000 y a monstruos que NO son InvocaciÃ³n Especial.
 */
function maybeOpenSummonWindow(state: DuelState, summonedPlayer: Game, summoned: CardInstance): void {
  const owner = otherGame(state, summonedPlayer);
  const p = playerOf(state, owner);
  if (!p) return;
  for (const card of p.st) {
    if (card.faceUp) continue; // solo cartas seteadas boca abajo
    const fx = effectTable.find(card.id);
    if (!fx || fx.timing !== EffectTiming.OnSummon) continue;
    const trapHoleLike = fx.ops.length > 0 && fx.ops[0].kind === OpKind.DestroySummonedMonster;
    if (trapHoleLike && (summoned.specialSummoned || getCardProps(summoned.id).atk < 1000)) continue;
    state.window = { kind: 'summon', player: summonedPlayer, cardId: summoned.id, owner, open: true };
    state.log.push(`Response window opens: ${gameName(owner)} may respond to the summon of ${getCardName(summoned.id)}.`);
    return;
  }
}

/**
 * maybe_open_spell_window: contra-magia (REA 0x55aa80/0x553490). Tras la
 * activaciÃ³n de un hechizo, el rival que tenga un Magic Jammer 1029 seteado
 * boca abajo (set en turno anterior) y una carta no-hechizo para descartar
 * abre una ventana `spell`. Se abre SOLO si hay contra real, para no
 * perturbar los 95 call sites de activateHandSpell sin contra-magia.
 * El hechizo queda pendiente: se resuelve al declinar o se niega si responde.
 */
const kMagicJammer = 1029;
/** Cuenta monstruos de efecto en AMBOS campos (REA FUN_00542150 / whitelist del
 *  reference duel.cpp:38). Usado por Ceasefire y por el gate del dispatcher. */
function effectMonsterCount(state: DuelState): number {
  const isEffect = (c: CardInstance): boolean => {
    const d = lookupCard(c.id);
    if (d?.subtype === 'Effect') return true;
    return [730, 812, 1241, 1334, 1526].includes(c.id);
  };
  let n = 0;
  for (const g of [Game.Yugi, Game.Kaiba]) {
    const p = playerOf(state, g);
    if (p) n += p.field.filter(isEffect).length;
  }
  return n;
}

interface SpellResponse { id: number; tactical: boolean }
/** Contramagia seteada y legal que puede responder a `spellId` (REA 0x57fb00/0x55aa80).
 *  Contramagias dedicadas (1019->Dark Hole, 1022->Raigeki) tienen prioridad sobre
 *  el Jammer genÃ©rico (1029 = cualquier hechizo, con coste de descarte). */
function counterForSpell(state: DuelState, responder: Game, spellId: number): SpellResponse | null {
  const p = playerOf(state, responder);
  if (!p) return null;
  const set = p.st.filter((c) => !c.faceUp && !c.setThisTurn);
  // 1) negantes dedicadas por id de hechizo (sin coste) -> prioridad
  for (const id of [1019, 1022, 1062]) {
    const fx = effectTable.find(id);
    if (fx?.counterSpell && fx.countersSpellId === spellId && set.some((c) => c.id === id)) {
      return { id, tactical: false };
    }
  }
  // 2) respuesta TÃCTICA no-negante (Ceasefire 1150 vs Swords 347, REA 0x15b):
  //    gate LP propio < (monstruos de efecto) * 500.
  for (const id of [1150]) {
    const fx = effectTable.find(id);
    if (fx?.tacticalSpellId === spellId && set.some((c) => c.id === id) && fx.requirement &&
        requirementMet(state, responder, fx.requirement) && p.lp < effectMonsterCount(state) * 500) {
      return { id, tactical: true };
    }
  }
  // 3) genÃ©rica Magic Jammer (coste: 1 no-hechizo, 0x5521a0(side,1))
  if (set.some((c) => c.id === kMagicJammer) &&
      p.hand.some((c) => { const d = lookupCard(c.id); return !d || !d.isSpell; })) {
    return { id: kMagicJammer, tactical: false };
  }
  return null;
}

function maybeOpenSpellWindow(state: DuelState, spellPlayer: Game, spellId: number, choice: number): void {
  if (state.window) return;
  const owner = otherGame(state, spellPlayer);
  const response = counterForSpell(state, owner, spellId);
  if (response === null) return;
  state.pendingSpell = { player: spellPlayer, cardId: spellId, choice };
  state.window = { kind: 'spell', player: spellPlayer, cardId: spellId, owner, tactical: response.tactical, open: true };
  state.log.push(`Response window opens: ${gameName(owner)} may ${response.tactical ? 'respond to' : 'counter'} ${getCardName(spellId)} with ${getCardName(response.id)}.`);
}

/**
 * open_next_self_trigger (duel.cpp:1154-1167): la cola drena solo en
 * reposo â€” una ventana a la vez y nunca con el duelo terminado.
 */
function openNextSelfTrigger(state: DuelState): void {
  recomputeTerrain(state); // recompute_terrain (duel.cpp:1739)
  if (duelOver(state) || state.window || state.selfTriggers.length === 0) return;
  const trigger = state.selfTriggers[0];
  state.window = { kind: 'self', player: trigger.player, cardId: trigger.cardId, owner: trigger.player, open: true };
  state.log.push(`Response window opens: ${gameName(trigger.player)} may activate the effect of ${getCardName(trigger.cardId)}.`);
}

/**
 * pending_triggers (duel.cpp:2729-2743): ids de las cartas seteadas del
 * DUEÃ‘O de la ventana cuyo timing coincide. Candidatos Ãºnicamente: la
 * legalidad de setThisTurn la valida activateSetTrap, no se filtra acÃ¡.
 */
export function pendingTriggers(state: DuelState): number[] {
  const w = state.window;
  if (!w) return [];
  const p = playerOf(state, w.owner);
  if (!p) return [];
  const timing = windowTiming(w.kind);
  const ids: number[] = [];
  for (const card of p.st) {
    if (card.faceUp) continue;
    const fx = effectTable.find(card.id);
    if (fx && fx.timing === timing && requirementMet(state, w.owner, fx.requirement)) ids.push(card.id);
  }
  return ids;
}

/** trigger_window (duel.cpp:2920-2936): vista de solo lectura de la ventana abierta. */
export function triggerWindow(state: DuelState): DuelState['window'] {
  return state.window;
}

/**
 * RESPONSE WINDOW (REA S23, duel.cpp:3865-4227): el no-activador puede
 * responder con Magic Jammer (vs hechizo pendiente) o Seven Tools (vs trampa
 * pendiente) antes de que la activación resuelva. Una a la vez, sin chain.
 * Returns true si se abrió la ventana, false si no hay counter válido.
 */
export function openResponseWindow(
  state: DuelState,
  source: 'handSpell' | 'continuousTrap' | 'setTrap',
  activator: Game,
  handIndex: number = 0,
  choice: number = 0,
  zone: number = -1,
  pendingId: number,
  pendingIsSpell: boolean
): boolean {
  if (duelOver(state)) return false;
  if (state.window?.kind === 'response' && state.window.open) return false;
  if (state.responseSkipOpen) {
    state.responseSkipOpen = false;
    return false;
  }

  const responder = otherGame(state, activator);
  const other = playerOf(state, responder);
  if (!other) return false;

  const wanted = pendingIsSpell ? 1029 : 1030;
  let holds = false;
  for (const slot of other.st) {
    if (slot.id === (pendingIsSpell ? 1029 : 1030) && !slot.faceUp && !slot.setThisTurn) {
      holds = true;
      break;
    }
  }
  if (!holds) return false;
  const counterFx = effectTable.find(pendingIsSpell ? 1029 : 1030);
  if (!counterFx || counterFx.timing !== EffectTiming.ResponseWindow) return false;

  if (pendingIsSpell) {
    if (pendingId === 1039) return false;
  } else {
    if (other.lp <= 1000) return false;
  }

  const hasSavedWindow = !!state.window && state.window.open;
  const savedWindow = hasSavedWindow ? state.window : undefined;

  state.responsePending = {
    active: true,
    source,
    activator,
    handIndex,
    choice,
    zone,
    pendingId,
    pendingIsSpell,
    hasSavedWindow,
    savedWindow,
  };
  state.responseSkipOpen = false;

  state.window = {
    kind: 'response',
    player: responder,
    cardId: 0,
    owner: responder,
    open: true,
  };
  state.log.push("Response window opens: " + gameName(responder) + " may respond with " + (pendingIsSpell ? "Magic Jammer" : "Seven Tools") + ".");
  return true;
}

export function pendingResponseCards(state: DuelState): number[] {
  const w = state.window;
  if (!w || w.kind !== 'response' || !w.open || !state.responsePending?.active) return [];
  const rp = state.responsePending!;
  const wanted = rp.pendingIsSpell ? 1029 : 1030;
  const zones: number[] = [];
  const p = playerOf(state, w.owner);
  if (!p) return [];
  for (let i = 0; i < p.st.length; i++) {
    const slot = p.st[i];
    if (slot.id === (rp.pendingIsSpell ? 1029 : 1030) && !slot.faceUp && !slot.setThisTurn) {
      zones.push(i);
    }
  }
  return zones;
}

export function resumePendingActivation(state: DuelState): ActionError {
  if (duelOver(state) || !state.responsePending?.active) return ActionError.NoEffect;
  const rp = state.responsePending!;
  state.responsePending.active = false;
  state.responseSkipOpen = true;

  let error = ActionError.None;
  if (rp.source === 'handSpell') {
    error = activateHandSpell(state, rp.activator, rp.pendingId, rp.choice) ? ActionError.None : ActionError.NoEffect;
  } else if (rp.source === 'continuousTrap') {
    error = activateContinuousTrap(state, rp.activator, rp.zone) ? ActionError.None : ActionError.NoEffect;
  } else if (rp.source === 'setTrap') {
    if (rp.hasSavedWindow && rp.savedWindow) {
      state.window = rp.savedWindow;
    }
    error = activateSetTrap(state, rp.activator, rp.zone, rp.choice) ? ActionError.None : ActionError.NoEffect;
  }
  state.responsePending.active = false;
  return error;
}

export function activateResponse(
  state: DuelState,
  responder: Game,
  counterZone: number,
  discardIndex: number = -1
): ActionError {
  if (duelOver(state)) return ActionError.DuelOver;
  if (!state.window || state.window.kind !== 'response' || !state.window.open) {
    return ActionError.WrongPhase;
  }
  const rp = state.responsePending;
  if (!rp?.active) return ActionError.NoEffect;

  const p = playerOf(state, responder);
  if (!p || counterZone < 0 || counterZone >= p.st.length) return ActionError.InvalidTarget;
  const counterSlot = p.st[counterZone];
  if (!counterSlot) return ActionError.InvalidTarget;

  const counterId = counterSlot.id;
  const vsSpell = rp.pendingIsSpell;
  const wanted = vsSpell ? 1029 : 1030;
  const counterFx = effectTable.find(counterId);
  if (counterId !== wanted || counterSlot.faceUp || counterSlot.setThisTurn ||
      !counterFx || counterFx.timing !== EffectTiming.ResponseWindow) {
    return ActionError.NoEffect;
  }

  if (vsSpell) {
    if (p.hand.length === 0 || rp.pendingId === 1039) return ActionError.NoEffect;
  } else if (p.lp <= 1000) {
    return ActionError.NoEffect;
  }

  const pending = { ...rp };
  state.responsePending = { active: false, source: 'handSpell', activator: pending.activator, handIndex: 0, choice: 0, zone: -1, pendingId: 0, pendingIsSpell: false, hasSavedWindow: false, savedWindow: undefined };
  state.window = { kind: 'response', player: pending.activator, cardId: 0, owner: pending.activator, open: true };

  if (vsSpell) {
    let discardIdx = discardIndex;
    if (discardIdx < -1 || (discardIdx >= 0 && discardIdx >= p.hand.length)) {
      return ActionError.HandIndexOutOfRange;
    }
    if (discardIdx < 0) discardIdx = Math.floor(rand(state) * p.hand.length);
    const discard = p.hand.splice(discardIdx, 1)[0];
    discard.zone = 'grave';
    p.grave.push(discard.id);
    state.log.push(gameName(responder) + " discards " + getCardName(discard.id) + " for Magic Jammer.");
    thornDiscard(state, responder, 1);
  } else {
    const sevenToolsFx = effectTable.find(1030);
    if (sevenToolsFx) resolveEffect(state, responder, sevenToolsFx, 0);
  }

  const counter = p.st.splice(counterZone, 1)[0];
  counter.zone = 'grave';
  p.grave.push(counter.id);

  if (rp.zone >= 0) {
    const act = playerOf(state, rp.activator)!;
    if (rp.zone < act.st.length) {
      const negated = act.st.splice(rp.zone, 1)[0];
      negated.zone = 'grave';
      act.grave.push(negated.id);
    }
    state.log.push(gameName(rp.activator) + " activates " + getCardName(rp.pendingId) + " (negated).");
  } else {
    const act = playerOf(state, rp.activator)!;
    if (rp.handIndex < act.hand.length) {
      const negated = act.hand.splice(rp.handIndex, 1)[0];
      negated.zone = 'grave';
      act.grave.push(negated.id);
    }
    state.log.push(gameName(rp.activator) + " activates " + getCardName(rp.pendingId) + " (negated).");
  }

  state.log.push(gameName(responder) + " activates " + getCardName(counter.id) + " (response).");

  if (rp.hasSavedWindow && rp.savedWindow) {
    state.window = rp.savedWindow;
  } else {
    openNextSelfTrigger(state);
  }
  state.responsePending = undefined;
  return ActionError.None;
}




/**
 * resume_pending_attack (duel.cpp:3023-3042): el ataque declarado se
 * marca como gastado si el atacante sigue intacto y el daÃ±o se resuelve;
 * sin retarget (era 2003): objetivo perdido = el ataque se desvanece.
 */
function resumePendingAttack(state: DuelState, attackerPlayer: Game, attackerId: number, targetId?: number): void {
  if (duelOver(state)) return;
  const p = playerOf(state, attackerPlayer);
  if (!p) return;
  const attacker = p.field.find(c => c.id === attackerId && c.zone === 'field' && c.faceUp && c.position === 'attack');
  if (!attacker) return; // destruido o cambiado: fizzles (fuera de campo)
  attacker.attacked = true; // el ataque se declarÃ³: gastÃ³ su ataque (PIN, duel.hpp:424-430)
  resolveAttackDamage(state, attackerPlayer, attackerId, targetId);
  openNextSelfTrigger(state);
}

/**
 * activate_set_trap (duel.cpp:2745-2842): activa una trampa seteada del
 * DUEÃ‘O de la ventana abierta. La carta sale de la fila antes de resolver
 * y entra al cementerio DESPUÃ‰S; resuelve con el contexto de la ventana y
 * cierra la ventana. En una ventana de ataque, CancelPendingAttack
 * (Magic Cylinder) cancela el ataque pendiente: sin daÃ±o, pero un
 * atacante intacto igual gastÃ³ su ataque (PIN, effects.hpp:195-206).
 */
export function activateSetTrap(state: DuelState, game: Game, cardId: number, choice = 0): boolean {
  if (duelOver(state)) return false;
  const w = state.window;
  if (!w) return false;                 // sin ventana: momento invÃ¡lido
  if (w.owner !== game) return false;   // solo el DUEÃ‘O alcanza su fila (duel.cpp:2747-2749)
  const p = playerOf(state, game);
  if (!p) return false;
  const idx = p.st.findIndex(c => c.id === cardId);
  if (idx === -1) return false;
  const card = p.st[idx];
  if (card.setThisTurn) return false;   // TrapJustSet (duel.cpp:2754)
  // Stim-Pack 1060 / Metalmorph 657: trap-activated equip. Flip face-up, bind
  // to a host, stay on the field (no graveyard, no resolve_effect).
  const eqRule = findEquip(cardId);
  if (eqRule && (cardId === 657 || cardId === 1060)) {
    const targets = equipTargets(state, game, cardId);
    if (targets.length === 0) return false;
    let code = choice;
    if (code === 0) code = targets[0];
    else if (!targets.includes(code)) return false;
    const rel = Math.floor((code - 1) / 5);
    const hostSide = rel === 0 ? game : otherGame(state, game);
    const hostZone = (code - 1) % 5;
    const hostOwner = playerOf(state, hostSide);
    const host = hostOwner?.field[hostZone];
    if (!host || !host.faceUp || !equipAccepts(eqRule, host)) return false;
    card.faceUp = true;
    card.setThisTurn = false;
    card.boundHost = host;
    card.standbyCount = 0;
    recomputeEquips(state);
    return true;
  }
  const fx = effectTable.find(cardId);
  // En una ventana spell tÃ¡ctica, la trampa responde aunque su timing normal
  // sea otro (Ceasefire 1150 = OnAttackDeclared, REA 0x15b no-negante).
  const timingOk = fx && (fx.timing === windowTiming(w.kind) ||
    (w.kind === 'spell' && w.tactical === true && fx.tacticalSpellId !== undefined));
  if (!timingOk || !fx) return false; // sin entrada o timing distinto
  if (!requirementMet(state, game, fx.requirement)) return false;
  // ElecciÃ³n invÃ¡lida para los ops que eligen zona: rechazo con la ventana
  // aÃºn abierta (duel.cpp:2765-2788).
  const firstKind = fx.ops.length > 0 ? fx.ops[0].kind : OpKind.Draw;
  const boosts = firstKind === OpKind.BoostOwnMonsterAtk || firstKind === OpKind.BoostOwnMonsterDef;
  const twoPronged = firstKind === OpKind.DestroyOwnWeakestMonsters;
  if (choice !== 0 && (boosts || twoPronged)) {
    const code = choice - 1;
    if (boosts) {
      if (code < 0 || code >= p.field.length || !p.field[code]) return false;
    } else {
      const a = code % 5;
      const b = Math.floor(code / 5) % 5;
      const c = Math.floor(code / 25);
      const opp = opponentOf(state, game);
      if (code < 0 || code >= 125 || a === b || !p.field[a] || !p.field[b] || !opp || !opp.field[c]) return false;
    }
  }
  // La carta sale de la fila ANTES de resolver (no puede destruirse a sÃ­
  // misma); Spellbinding Circle es PERSISTENTE y vuelve atada al atacante
  // (duel.cpp:2853-2868), el resto va al cementerio despuÃ©s (duel.cpp:2870).
  const persistent = firstKind === OpKind.LockAttackerWhileFaceUp;
  p.st.splice(idx, 1);
  state.log.push(`${gameName(game)} activates ${getCardName(cardId)}.`);
  replayRecord(state, actionLine('activate_trap', idx, choice));
  // Contra-magia (REA 0x55aa80): Magic Jammer niega el hechizo pendiente.
  // El hechizo ya fue al cementerio al activarse; NO se resuelve. Coste:
  // descartar 1 carta NO-hechizo de la mano (0x5521a0(side,1), choice=1+zona).
  let chainUnwoundSpell = false;
  if (cardId === 1030 && w.kind === 'trap' && state.pendingTrap) {
    // Seven Tools: paga 1000 LP (LP ya > 1000 verificado) y NIEGA la trampa
    // pendiente, que NO resuelve. El rival configura el bloqueo de la trampa.
    p.lp -= 1000;
    state.log.push(`${gameName(game)} pays 1000 LP for Seven Tools.`);
    state.log.push(`The activation of ${getCardName(state.pendingTrap.cardId)} is negated.`);
    checkLifePoints(state, game);
    // Cadena: si el counter negado era el Magic Jammer, el hechizo original
    // queda desnegado y resuelve al cerrar la ventana.
    chainUnwoundSpell = state.pendingTrap.cardId === kMagicJammer && state.pendingSpell !== undefined;
    // La trampa negada sale al cementerio de su dueño (el early return del
    // bloque anidado la dejaba fuera de la fila y sin cementerio).
    state.pendingTrap.card.zone = 'grave';
    playerOf(state, state.pendingTrap.player)!.grave.push(state.pendingTrap.cardId);
    state.pendingTrap = undefined; // trampa negada: no resuelve
  } else if (fx.tacticalSpellId !== undefined && state.pendingSpell) {
    // Respuesta TÃCTICA: la trampa hace su efecto (Ceasefire) pero NO niega
    // el hechizo; pendingSpell se deja y se resuelve al cerrar la ventana.
    state.log.push(`${getCardName(cardId)} responds to ${getCardName(state.pendingSpell.cardId)} without negating it.`);
  } else if (fx.counterSpell && state.pendingSpell) {
    // NegaciÃ³n: el hechizo NO resuelve. Solo Magic Jammer 1029 descarta
    // (FUN_005515a0: id 0x405 -> 1; dedicados 1019/1022 -> sin coste).
    if (cardId === kMagicJammer) {
      const code = choice > 0 ? choice - 1 : 0;
      const discard = p.hand[code];
      const discardable = discard && (() => { const d = lookupCard(discard.id); return !d || !d.isSpell; })();
      if (!discardable) return false; // coste invÃ¡lido: la activaciÃ³n se rechaza
      p.hand.splice(code, 1);
      discard.zone = 'grave';
      p.grave.push(discard.id);
      state.log.push(`${gameName(game)} discards ${getCardName(discard.id)} for ${getCardName(cardId)}.`);
    }
    // La negaci��n NO se aplica ac����: si el rival puede responder con Seven Tools,
    // la cadena decide (sistema de cadenas). Sin respuesta se niega abajo.
  }
  // Contra-trampa anidada (Seven Tools 1030, REA 0x553520): si el rival tiene
  // Seven Tools seteado y LP > 1000, se abre una contra-ventana `trap` y la
  // resoluciÃ³n de ESTA trampa se difiere hasta que la contra-ventana cierre.
  const rival = otherGame(state, game);
  const rivalP = playerOf(state, rival)!;
  const sevenTools = rivalP.st.find((c) => c.id === 1030 && !c.faceUp && !c.setThisTurn);
  if (cardId !== 1030 && sevenTools && rivalP.lp > 1000 && w.kind !== 'trap') {
    state.pendingTrap = { player: game, cardId, choice, effect: fx, card };
    (state.windowStack ??= []).push({ ...w });
    state.window = { kind: 'trap', player: game, cardId, owner: rival, open: true };
    state.log.push(`Response window opens: ${gameName(rival)} may counter ${getCardName(cardId)} with Seven Tools.`);
    return true;
  }
  // Nadie pudo responder al counter: su negaci��n se aplica ya (conducta hist��rica).
  // Solo para counters de la ventana de HECHIZO: Seven Tools (ventana trap) no
  // niega el hechizo pendiente; su resoluci��n va por pendingTrap.
  if (fx.counterSpell && state.pendingSpell && w.kind === 'spell') {
    state.log.push(`The activation of ${getCardName(state.pendingSpell.cardId)} is negated.`);
    state.pendingSpell = undefined; // hechizo negado: no se reanuda
  }
  resolveEffect(state, game, fx, choice, { sourceId: cardId }); // lee el contexto de la ventana
  if (persistent) {
    const w2 = state.window;
    const bound = w2 && w2.kind === 'attack'
      ? playerOf(state, w2.player)?.field.find((c) => c.id === w2.cardId && c.zone === 'field') ?? null
      : null;
    card.zone = 'field';
    card.faceUp = true; // queda BOCARRIA (duel.cpp:2865)
    card.setThisTurn = false;
    card.circleBound = bound; // bind_kind = 1 atada al objetivo (duel.cpp:2866-2868)
    p.st.push(card);
  } else {
    card.zone = 'grave';
    p.grave.push(cardId);
  }
  // Cierre + resume (duel.cpp:2809-2841).
  const wasAttackWindow = w.kind === 'attack';
  const wasTacticalSpell = w.kind === 'spell' && w.tactical === true;
  const wasTrapWindow = w.kind === 'trap';
  const attackPlayer = w.player;
  const attackCardId = w.cardId;
  const attackTarget = w.targetId;
  state.window = undefined; // toda activaciÃ³n cierra su ventana
  if (wasTacticalSpell && state.pendingSpell) {
    // El hechizo NO fue negado: resuelve ahora (Swords aplica su AttackLock).
    const ps = state.pendingSpell;
    state.pendingSpell = undefined;
    const spellFx = effectTable.find(ps.cardId);
    if (spellFx) finishPendingSpell(state, ps.player, ps.cardId, ps.choice, spellFx);
  }
  if (wasAttackWindow) {
    const cancelled = state.pendingAttackCancelled === true;
    state.pendingAttackCancelled = false; // consumido por ESTA activaciÃ³n
    if (cancelled) {
      // Ataque cancelado: resuelve en NADA (sin daÃ±o, sin destrucciÃ³n),
      // pero un atacante intacto gastÃ³ su ataque (duel.cpp:2826-2832).
      const attackerSide = playerOf(state, attackPlayer);
      const attacker = attackerSide?.field.find(c => c.id === attackCardId && c.faceUp && c.position === 'attack');
      if (attacker) attacker.attacked = true;
      state.log.push(`The attack of ${getCardName(attackCardId)} is cancelled.`);
    } else {
      resumePendingAttack(state, attackPlayer, attackCardId, attackTarget);
    }
  }
  if (wasTrapWindow) {
    // Contra-ventana cerrada: reanudar la ventana PADRE apilada.
    const parent = state.windowStack?.pop();
    state.window = parent;
    if (!parent && state.pendingTrap) {
      const pt = state.pendingTrap;
      state.pendingTrap = undefined;
      resolveEffect(state, pt.player, pt.effect, pt.choice, { sourceId: pt.cardId });
      pt.card.zone = 'grave';
      playerOf(state, pt.player)!.grave.push(pt.cardId);
    }
  }
  // Cadena resuelta a favor del hechizo: el Jammer fue negado, as�� que el
  // hechizo original resuelve ahora y su ventana se cierra.
  if (chainUnwoundSpell && state.pendingSpell) {
    const ps = state.pendingSpell;
    state.pendingSpell = undefined;
    state.window = undefined;
    const spellFx = effectTable.find(ps.cardId);
    if (spellFx) finishPendingSpell(state, ps.player, ps.cardId, ps.choice, spellFx);
  }
  // La resoluciÃ³n pudo encolar self-triggers (duel.cpp:2837-2840).
  openNextSelfTrigger(state);
  return true;
}

/**
 * resolve_trigger_window (duel.cpp:2844-2865): cierra la ventana sin
 * activar. Un ataque pendiente se reanuda (y resuelve o se desvanece);
 * en una ventana OnDestroyedSelf, declinar descarta ESE trigger de la
 * cola (los restantes reabren enseguida, FIFO).
 */
export function resolveTriggerWindow(state: DuelState): boolean {
  if (duelOver(state)) return false;
  const w = state.window;
  if (!w) return false;
  const wasSelf = w.kind === 'self';
  const wasAttack = w.kind === 'attack';
  const wasSpell = w.kind === 'spell';
  const wasTrap = w.kind === 'trap';
  const contextPlayer = w.player;
  const contextCardId = w.cardId;
  const owner = w.owner;
  const attackTarget = w.targetId;
  state.window = undefined;
  if (wasSelf && state.selfTriggers.length > 0) state.selfTriggers.shift();
  state.log.push(`${gameName(owner)} declines to activate.`);
  replayRecord(state, actionLine('resolve_window', 0, 0));
  if (wasAttack) {
    state.pendingAttackCancelled = false; // higiene: solo una activaciÃ³n puede cancelar
    resumePendingAttack(state, contextPlayer, contextCardId, attackTarget);
  }
  if (wasSpell && state.pendingSpell) {
    // Sin contra-magia: el hechizo pendiente resuelve con normalidad.
    const ps = state.pendingSpell;
    state.pendingSpell = undefined;
    const fx = effectTable.find(ps.cardId);
    if (fx) finishPendingSpell(state, ps.player, ps.cardId, ps.choice, fx);
  }
  if (wasTrap) {
    // Seven Tools declinado: la trampa pendiente NO fue negada -> resuelve,
    // y se reanuda la ventana padre (si la hay).
    const pt = state.pendingTrap;
    state.pendingTrap = undefined;
    if (pt) {
      resolveEffect(state, pt.player, pt.effect, pt.choice, { sourceId: pt.cardId });
      pt.card.zone = 'grave';
      playerOf(state, pt.player)!.grave.push(pt.cardId);
    }
    state.window = state.windowStack?.pop() ?? undefined;
    // Cadena: el Jammer declinado niega el hechizo pendiente y su ventana
    // restaurada ya no tiene nada que esperar.
    if (pt && pt.cardId === kMagicJammer && state.pendingSpell) {
      state.log.push(`The activation of ${getCardName(state.pendingSpell.cardId)} is negated.`);
      state.pendingSpell = undefined;
      state.window = undefined;
    }
  }
  openNextSelfTrigger(state);
  return true;
}

/**
 * activate_self_trigger (duel.cpp:2867-2918): resuelve el trigger en cola
 * de la ventana abierta para su controlador (OnDestroyedSelf / OnSummonedSelf
 * / OnOpponentStandby), lo saca de la cola y cierra la ventana; si quedan
 * mÃ¡s, la ventana reabre de inmediato (FIFO).
 */
export function activateSelfTrigger(state: DuelState, game: Game, choice = 0): boolean {
  if (duelOver(state)) return false;
  const w = state.window;
  if (!w) return false; // sin ventana: momento invÃ¡lido
  if (w.kind !== 'self') return false; // timing distinto (duel.cpp:2873)
  if (w.owner !== game) return false; // solo el dueÃ±o de la ventana
  const trigger = state.selfTriggers[0];
  if (!trigger) return false; // defensivo: sin trigger en cola
  const fx = effectTable.find(trigger.cardId);
  if (!fx || (fx.timing !== EffectTiming.OnDestroyedSelf &&
              fx.timing !== EffectTiming.OnBattleDestroyedSelf &&
              fx.timing !== EffectTiming.OnSummonedSelf &&
              fx.timing !== EffectTiming.OnOpponentStandby)) {
    return false; // entrada ausente (duel.cpp:2886)
  }
  // ElecciÃ³n para los ops que nombran un monstruo rival (duel.cpp:2893-2905):
  // 0 = auto; con elecciÃ³n la zona debe existir y, para
  // ChangeRivalPosition, el objetivo debe estar BOCARRIA. InvÃ¡lida â†’ se
  // rechaza con la ventana AÃšN ABIERTA. Otros ops fuerzan choice = 0.
  const firstKind = fx.ops.length > 0 ? fx.ops[0].kind : OpKind.GainLife;
  if (choice !== 0 && firstKind === OpKind.ReviveBothGraveyards) {
    // Spear Cretin 1116: the original asks BOTH players (turn player first)
    // for a Graveyard monster and its position. INFERRED SIMPLIFICATION of
    // this PC port: the answering player is the human, so only their pick is
    // carried; the other side keeps the original's automatic CPU revival.
    // Reuses Monster Reborn's encoding with the own-side bit forced to 0.
    const code = choice - 1;
    const index = code >> 2;
    const me = playerOf(state, trigger.player);
    const grave = me?.grave ?? [];
    if ((code & 2) !== 0 || !me || freeZone(me) < 0 ||
        index < 0 || index >= grave.length || !isMonsterId(grave[index])) {
      return false; // InvalidTarget: la ventana queda abierta
    }
  } else if (choice !== 0 &&
             (firstKind === OpKind.LockOpponentMonster || firstKind === OpKind.ChangeRivalPosition)) {
    const zone = choice - 1;
    const target = opponentOf(state, trigger.player)?.field[zone];
    if (zone < 0 || zone >= MAX_FIELD || !target ||
        (firstKind === OpKind.ChangeRivalPosition && !target.faceUp)) {
      return false; // InvalidTarget: la ventana queda abierta
    }
  } else {
    choice = 0;
  }
  state.log.push(`${gameName(game)} activates ${getCardName(trigger.cardId)}'s effect.`);
  replayRecord(state, actionLine('activate_self', 0, choice));
  resolveEffect(state, trigger.player, fx, choice, { sourceId: trigger.cardId, pickPlayer: game });
  state.selfTriggers.shift();
  state.window = undefined;
  // Varias destrucciones en una acciÃ³n: reabre para el siguiente (FIFO).
  openNextSelfTrigger(state);
  return true;
}

/**
 * Â¿`attack(state, card.id, â€¦)` aceptarÃ­a declarar un ataque AHORA? (T34)
 * Espejo EXACTO de las comprobaciones de entrada de attack() â€” misma
 * ventana, fase, locks, opening_turn, barrido y bloqueos, en el mismo
 * orden â€” para que la UI ofrezca el ataque exactamente cuando el motor lo
 * acepta. NO incluye la validaciÃ³n de objetivo (depende del targetId y la
 * decide cada call site de la UI: monstruo rival elegido vs fila vacÃ­a
 * para el directo). tests/ui-parity.test.ts pinea predicado â‡” attack().
 */
export function canAttackNow(state: DuelState, card: CardInstance): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:3227)
  const p = playerOf(state, state.turnPlayer);
  const opp = opponentOf(state, state.turnPlayer);
  if (!p || !opp || state.phase !== 'Battle') return false;
  if ((state.attackLocks[state.turnPlayer] ?? 0) > 0) return false;
  if (state.openingTurn) return false; // duel.cpp:3387
  // ResoluciÃ³n por id en el campo del turno, igual que attack().
  const attacker = p.field.find((c) => c.id === card.id && c.zone === 'field' && c.faceUp);
  // Sin gate de summoningSick: el motor permite atacar el turno de la
  // invocaciÃ³n (duel.cpp:3403 solo mira attacked_this_turn).
  if (!attacker || attacker.attacked || attacker.position !== 'attack') return false;
  sweepEquips(state); // mismos helpers y mismo orden que attack()
  if (attacker.circleLocked || attacker.attackLocked || attacker.shadowLocked) return false;
  if (equipAttackLocked(state, attacker)) return false; // D11 (L101) 1047/1419/1548
  if (restrictBlocks(state, attacker)) return false;
  if (attackBlockedByContinuous(state, state.turnPlayer, attacker)) return false;
  return true;
}

export function attack(state: DuelState, attackerId: number, targetId?: number): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:3227)
  const p = playerOf(state, state.turnPlayer);
  const opp = opponentOf(state, state.turnPlayer);
  if (!p || !opp || state.phase !== 'Battle') return false;
  // Attack lock (Swords of Revealing Light, Nightmare's Steelcage).
  if ((state.attackLocks[state.turnPlayer] ?? 0) > 0) return false;
  // El que abre el duelo jamÃ¡s ataca en su primer turno (duel.cpp:3387);
  // segunda red ademÃ¡s del gate de fase de enterBattle (duel.cpp:960).
  if (state.openingTurn) return false;

  const attacker = p.field.find((c: CardInstance) => c.id === attackerId && c.zone === 'field' && c.faceUp);
  // Sin gate de summoningSick: en la referencia un monstruo SÃ puede atacar
  // el turno en que se invoca (duel.cpp:3403 solo mira attacked_this_turn).
  if (!attacker || attacker.attacked || attacker.position !== 'attack') return false;

  // sweep antes del ataque (duel.cpp:3238/3301): stats frescos, locks y
  // cÃ­rculos al dÃ­a (los locks cuyas fuentes salieron ya se levantaron).
  sweepEquips(state);
  // Spellbinding Circle (duel.cpp:3305) y Dark-Eyes Illusionist (duel.cpp:3306):
  // el rechazo no gasta el ataque ni la ventana.
  if (attacker.circleLocked || attacker.attackLocked || attacker.shadowLocked) return false;
  if (equipAttackLocked(state, attacker)) return false; // D11 (L101) 1047/1419/1548
  if (restrictBlocks(state, attacker)) return false; // Thousand-Eyes Restrict (duel.cpp:3244)

  // Validar el objetivo ANTES de abrir ventana: un ataque invÃ¡lido no
  // puede abrir ventana ni gastar el ataque (duel.cpp:3251-3267).
  if (targetId !== undefined) {
    if (!opp.field.find(c => c.id === targetId && c.zone === 'field')) return false;
  } else if (opp.field.length > 0) {
    return false; // ataque directo solo contra fila vacÃ­a
  }

  // Continuos: Gravity Bind, Messenger of Peace, Insect Barrier, Vengeful
  // Bog Spirit, The Dark Door y Toll rechazan el ataque (duel.cpp:3269-3271);
  // reciÃ©n pasada la barrera se cuenta el ataque (duel.cpp:3272).
  if (attackBlockedByContinuous(state, state.turnPlayer, attacker)) return false;
  state.attacksThisTurn[state.turnPlayer] = (state.attacksThisTurn[state.turnPlayer] ?? 0) + 1;
  replayRecord(state, actionLine('attack', attackerId, targetId ?? 0));

  // Continuos que actÃºan AL DECLARAR el ataque, en el orden de la referencia
  // (duel.cpp:3411-3437): Toll cobra el peaje al atacanteâ€¦
  if (continuousActive(state, Continuous.Toll)) {
    p.lp -= 500;
    state.log.push(`${gameName(state.turnPlayer)} pays 500 LP to attack while Toll is face-up. LP: ${p.lp}.`);
  }
  // â€¦Fairy Box (1424) del DEFENSOR lanza una moneda: acierto â†’ el atacante
  // queda en 0 ATK para la batalla (tempAtk lo revierte el barrido de fin
  // de turno, duel.cpp:3424-3432)â€¦
  if (continuousActiveFor(state, Continuous.FairyBox, opp.game)) {
    const call = Math.floor(rand(state) * 2);
    if (tossCoin(state, opp.game, 1424, call) === call) {
      const zeroed = getCardProps(attacker.id).atk;
      attacker.tempAtk = (attacker.tempAtk ?? 0) - zeroed;
      state.log.push(`${getCardName(attackerId)} has its ATK reduced to 0 by Fairy Box.`);
    }
  }
  // â€¦y Gravekeeper's Servant (1063) del DEFENSOR hace moler al ATACANTE una
  // carta de su mazo (el tope web es el final del array, duel.cpp:3433-3437).
  if (continuousActiveFor(state, Continuous.GravekeepersServant, opp.game) && p.deck.length > 0) {
    const milled = p.deck.pop()!;
    p.grave.push(milled);
    state.log.push(`${gameName(state.turnPlayer)} mills ${getCardName(milled)} to the Graveyard (Gravekeeper's Servant).`);
  }

  // Ventana de respuesta del DEFENSOR (duel.cpp:3301-3327): una trampa
  // seteada con OnAttackDeclared interrumpe antes de cualquier daÃ±o. El
  // ataque queda PENDIENTE: sin daÃ±o y sin marcar al atacante hasta que
  // la ventana se cierre.
  for (const card of opp.st) {
    if (card.faceUp) continue;
    const fx = effectTable.find(card.id);
    if (fx && fx.timing === EffectTiming.OnAttackDeclared) {
      state.pendingAttackCancelled = false; // reset defensivo (duel.cpp:3315)
      state.window = { kind: 'attack', player: state.turnPlayer, cardId: attackerId, owner: opp.game, targetId, open: true };
      state.log.push(`Response window opens: ${gameName(opp.game)} may respond to the attack of ${getCardName(attackerId)}.`);
      return true;
    }
  }

  attacker.attacked = true;
  resolveAttackDamage(state, state.turnPlayer, attackerId, targetId);
  openNextSelfTrigger(state);
  return true;
}

/**
 * lose_battle_life (duel.cpp:810-821): el lado que recibe el daÃ±o de
 * batalla paga; Robbin' Goblin (1045) controlada por el RIVAL del que paga
 * hace descartar una carta al azar mientras haya daÃ±o y mano (duel.cpp:813-820).
 */
function loseBattleLife(state: DuelState, player: Game, amount: number): void {
  if (state.battleShield[player]) return; // Waboku (duel.cpp:811)
  const p = playerOf(state, player);
  if (!p) return;
  p.lp -= amount; // sin clamp: duel.cpp:812 resta directo (el test C++ pinea -500)
  if (amount > 0 &&
      continuousActiveFor(state, Continuous.RobbinGoblin, otherGame(state, player)) &&
      p.hand.length > 0) {
    const idx = Math.floor(rand(state) * p.hand.length);
    const card = p.hand.splice(idx, 1)[0];
    card.zone = 'grave';
    p.grave.push(card.id);
    state.log.push(`${gameName(player)} discards ${getCardName(card.id)} (Robbin' Goblin).`);
  }
}

/** is_slate_family (duel.cpp:824): Slate Warrior, Electromagnetic Bagworm, Rigras Leever. */
function isSlateFamily(id: number): boolean {
  return id >= 1254 && id <= 1256;
}

/**
 * apply_slayer_debuff (duel.cpp:270-275): destruir un familiar Slate en
 * batalla resta 500 ATK y DEF al que lo destruyÃ³; el contador vive en la
 * carta y recomputeEquips lo re-aplica en cada barrido (duel.cpp:381-382),
 * asÃ­ que el debuff es permanente mientras siga en el campo.
 */
function applySlayerDebuff(state: DuelState, card: CardInstance): void {
  card.slayerDebuff = (card.slayerDebuff ?? 0) + 1;
  state.log.push(`${getCardName(card.id)} loses 500 ATK and DEF for destroying a Slate monster.`);
  recomputeTerrain(state); // duel.cpp:274
}

/** Zombyra the Dark (1523): -200 ATK permanente por monstruo destruido en batalla. */
function applyZombyraDebuff(state: DuelState, attacker: CardInstance): void {
  if (attacker.id !== 1523) return;
  attacker.atkPenalty = (attacker.atkPenalty ?? 0) - 200;
  state.log.push(`${getCardName(attacker.id)} loses 200 ATK for destroying a monster.`);
}

/**
 * resolve_attack_damage (duel.cpp:3044+): cuerpo de la batalla, sin marcar
 * el ataque (lo marcan los callers: attack o resumePendingAttack). Las
 * destrucciones pasan por destroyMonster para encolar self-triggers.
 */
function resolveAttackDamage(
  state: DuelState, attackerPlayer: Game, attackerId: number, targetId?: number,
  skipFlip = false, attackerGoneAtStart = false, declaredAtkOverride?: number,
): void {
  const p = playerOf(state, attackerPlayer);
  const opp = opponentOf(state, attackerPlayer);
  if (!p || !opp) return;
  const attacker = p.field.find(c => c.id === attackerId && c.zone === 'field' && c.faceUp);
  // En la reanudaciÃ³n post-flip el atacante puede haber salido del campo: el
  // core igual aplica el resultado (attacker_gone, duel.cpp:3699).
  if (!attacker && !attackerGoneAtStart) return;
  if (attacker && attacker.position !== 'attack' && !attackerGoneAtStart) return;
  const declaredAtk = declaredAtkOverride ?? atkOf(attacker!);
  fxPush(state, { kind: 'Battle', side: fxSide(state, attackerPlayer), cardId: attackerId, zone: attacker ? p.field.indexOf(attacker) : -1, toZone: targetId === undefined ? undefined : opp.field.findIndex(c => c.id === targetId), amount: declaredAtk });
  if (targetId !== undefined) {
    const target = opp.field.find(c => c.id === targetId && c.zone === 'field');
    if (!target) return; // objetivo desapareciÃ³: sin retarget (era 2003)
    // Volteo previo (duel.cpp:3218-3223): atacar a un monstruo seteado lo
    // voltea BOCOARRIBO en DEFENSA antes de comparar stats y resuelve su
    // OnFlipSelf al instante (sin ventana), como un flip summon. La batalla
    // que sigue aplica las reglas de defensa (ATK vs DEF).
    const targetWasFaceDown = !target.faceUp;
    if (targetWasFaceDown) {
      target.faceUp = true;
      target.position = 'defense';
      fxPush(state, { kind: 'Flip', side: fxSide(state, opp.game), zone: opp.field.indexOf(target), cardId: target.id });
      fxPush(state, { kind: 'CardFlip', side: fxSide(state, opp.game), zone: opp.field.indexOf(target), cardId: target.id, faceUp: true });
      recomputeTerrain(state); // su DEF cuenta el terreno (duel.cpp:3223)
      // Era-2003: el efecto Flip resuelve al instante, antes del daÃ±o. Puede
      // devolver/destruir al atacante: si saliÃ³ del campo la batalla termina
      // sin daÃ±o (ya gastÃ³ su ataque).
      const fx = effectTable.find(target.id);
      if (fx && fx.timing === EffectTiming.OnFlipSelf) {
        // flip_needs_choice (core duel.cpp:3748-3765): el mismo conjunto de
        // operative effects que abren ventana en el port Android (antes el
        // web sÃ³lo cubrÃ­a dos de los cinco).
        const op = fx.ops.length === 1 ? fx.ops[0] : null;
        let needsChoice = false;
        if (op?.kind === OpKind.TakeControlOfStrongestOpponentMonster) {
          // Electromagnetic Bagworm: only when a face-up Machine of that race
          // exists in the rival's field (core checks type_code == op.param).
          needsChoice = opp.field.some((c) => c.faceUp
            && raceOf(c) === op.param);
        } else if (op?.kind === OpKind.DiscardEachOtherHand) {
          // D12: Rigras Leever â€” the answering player picks from the OTHER
          // hand; open only when both hands hold a card (core's op gate).
          const victim = playerOf(state, otherGame(state, opp.game));
          needsChoice = !!opp && opp.hand.length > 0 && !!victim && victim.hand.length > 0;
        } else if (op?.kind === OpKind.PutDeckCardOnTop) {
          // Card 170 (L52): pick one of the flipped controller's top <=5 deck
          // cards (choice = 1 + index). Open the window only with a non-empty
          // deck, mirroring the core's flip_needs_choice gate.
          needsChoice = opp.deck.length > 0;
        } else if (op) {
          needsChoice = op.kind === OpKind.DestroyStrongestOpponentMonster ||
            op.kind === OpKind.ReturnStrongestOpponentToHand ||
            op.kind === OpKind.LockOpponentMonster ||
            op.kind === OpKind.DestroyFirstOpponentSpell;
        }
        if (!skipFlip && needsChoice && targetId !== undefined) {
          state.pendingFlip = { attackerPlayer, attackerId, targetId, attackerAtk: declaredAtk };
          state.window = { kind: 'flip', player: opp.game, cardId: target.id, owner: opp.game, targetId, open: true };
          state.log.push(`Flip window opens: ${gameName(opp.game)} may choose the target of ${getCardName(target.id)}.`);
          return; // la batalla continÃºa en choose_flip_target
        }
        const tIdx = opp.field.indexOf(target);
        resolveEffect(state, opp.game, fx, 0, { sourceId: target.id, sourceIndex: tIdx >= 0 ? tIdx : undefined, flipChoice: true });
        // attacker_gone (core duel.cpp:3699): si el flip sacÃ³ al atacante, el
        // monstruo volteado IGUAL recibe el resultado de la batalla.
        if (!attacker || !p.field.includes(attacker)) {
          state.log.push(`${gameName(attackerPlayer)}'s attacker left the field; the flipped monster still resolves the battle.`);
        }
      }
      if (!opp.field.includes(target)) return; // objetivo perdido: fizzles
    }
    // Wall of Illusion (duel.cpp:2892-2903, battle_after_flip): se calcula
    // con el defensor ANTES del daÃ±o y se cumple DESPUÃ‰S, si el atacante
    // sigue en el campo y el duelo no terminÃ³. Un ataque directo nunca
    // llega acÃ¡ (targetId definido).
    const wallFx = effectTable.find(target.id);
    const wall = !!wallFx && wallFx.timing === EffectTiming.OnAttackedSelf &&
      wallFx.ops.length > 0 && wallFx.ops[0].kind === OpKind.ReturnAttackerToHand;
    // Mirror Wall 1099 NO se porta a propÃ³sito: el binario no implementa su
    // efecto. Su fila en la tabla de handlers 0x5aaa38 (fila 238) solo tiene
    // el stub no-op compartido (0x56e530: xor ax,ax; ret, tambiÃ©n en 55/1093),
    // el dispatch de stats FUN_00546bd3 no tiene caso 0x44b, FUN_00546470 no
    // contiene ninguna forma de halving y FUN_0057e440 lee el ATK del atacante
    // directo del getter 0x547c60 sin paso de halving. Un intento previo
    // inventÃ³ un halving keyed al id del monstruo defensor (1099 es una
    // trampa, nunca un monstruo) y fue revertido.
    if (target.position === 'defense') {
      // Rama defensa (duel.cpp:3331-3345): gana â†’ destruye SIN daÃ±o de vida;
      // empata â†’ nadie muere ni paga; pierde â†’ el dueÃ±o del ATACANTE paga la
      // diferencia y el atacante NO se destruye.
      const aAtk = declaredAtk; // capturado antes del flip (attacker_gone)
      const dDef = defOf(target);
      const attackerGone = attackerGoneAtStart || !attacker || !p.field.includes(attacker);
      if (aAtk > dDef) {
        // relinquished_guard: el sostenido muere en vez de Relinquished (duel.cpp:3335).
        const slayed = isSlateFamily(target.id); // duel.cpp:3334
        const guarded = relinquishedGuard(state, target);
        if (!guarded) {
          destroyMonster(state, opp.game, opp.field.indexOf(target), true); // batalla (duel.cpp:3336)
          if (slayed && !attackerGone) applySlayerDebuff(state, attacker); // duel.cpp:3337
          if (!attackerGone) applyZombyraDebuff(state, attacker);
        }
        // Fairy Meteor Crush 1313 / Cyclon Laser 1540 PIERCING NO estÃ¡
        // portado: el read point no estÃ¡ localizado en el binario. Un intento
        // previo keyeaba el chequeo al id del monstruo DEFENSOR (1313/1540 son
        // equips, nunca monstruos de campo), asÃ­ que nunca disparaba, y los
        // dos puertos ni siquiera coincidÃ­an en quiÃ©n pagaba (core: defensor,
        // web: atacante). Se eliminÃ³.
        state.log.push(
          guarded
            ? `${gameName(attackerPlayer)}'s ${attackerId} is blocked by the held monster.`
            : `${gameName(attackerPlayer)}'s ${attackerId} destroys ${targetId} (Defense).${targetWasFaceDown ? ' (flipped)' : ''}`,
        );
      } else if (aAtk < dDef && !attackerGone) {
        // DECODED from Yugi_Pc.exe FUN_0057e440 (0x57e4f8-0x57e4fc):
        // DEF>ATK in Defence -> attacker pays DEF-ATK, no 0x808
        // damage-to-defender flag. core duel.cpp:3716: no damage when the
        // flip already removed the attacker.
        const damage = dDef - aAtk;
        loseBattleLife(state, p.game, damage);
        checkLifePoints(state, p.game); // duel.cpp:3342-3343
        state.log.push(`${gameName(attackerPlayer)}'s ${attackerId} attacks ${targetId} (Defense) but is not destroyed; inflicts ${damage} damage to ${gameName(attackerPlayer)}.`);
        fxPush(state, { kind: 'LpRoll', side: fxSide(state, p.game), amount: damage });
        pushDamageCutIn(state, fxSide(state, p.game), damage);
      } else {
        // Empate (duel.cpp:3345): el defensor sobrevive y no hay daÃ±o.
        state.log.push(`${gameName(attackerPlayer)}'s ${attackerId} attacks ${targetId} (Defense) but neither monster is destroyed.`);
      }
    } else {
      // Ataque a monstruo en ataque (el seteado ya quedÃ³ volteado en Defensa).
      const aAtk = declaredAtk;
      const dAtk = atkOf(target);
      if (aAtk > dAtk) {
        // Relinquished con sostenido: reflejo = el controller del ATACANTE
        // tambiÃ©n paga la diferencia (duel.cpp:3199-3210). Se calcula ANTES
        // del guard, que entierra al sostenido.
        const reflects = target.id === 730 &&
          state.held.some((e) => e.source === target && e.relinquishedStyle !== false);
        const slayed = isSlateFamily(target.id); // duel.cpp:3339
        const guarded = relinquishedGuard(state, target); // el sostenido muere en su lugar
        if (!guarded) {
          destroyMonster(state, opp.game, opp.field.indexOf(target), true); // batalla (duel.cpp:3266)
          if (slayed && attacker) applySlayerDebuff(state, attacker); // duel.cpp:3342
          if (attacker) applyZombyraDebuff(state, attacker);
        }
        const damage = aAtk - dAtk;
        loseBattleLife(state, opp.game, damage);
        if (reflects) {
          const ap = playerOf(state, attackerPlayer)!;
          ap.lp -= damage;
          state.log.push(`${gameName(attackerPlayer)} takes ${damage} damage from the held monster. LP: ${ap.lp}.`);
          checkLifePoints(state, attackerPlayer); // duel.cpp:3271-3272 (primero el atacante)
        }
        checkLifePoints(state, opp.game); // duel.cpp:3274: el ÃšLTIMO chequeo manda en un 0 simultÃ¡neo
        state.log.push(
          guarded
            ? `${gameName(attackerPlayer)}'s ${attackerId} destroys the held monster and inflicts ${damage} damage.${targetWasFaceDown ? ' (flipped)' : ''}`
            : `${gameName(attackerPlayer)}'s ${attackerId} destroys ${targetId} and inflicts ${damage} damage.${targetWasFaceDown ? ' (flipped)' : ''}`,
        );
        fxPush(state, { kind: 'LpRoll', side: fxSide(state, opp.game), amount: damage });
        pushDamageCutIn(state, fxSide(state, opp.game), damage);
      } else if (aAtk === dAtk) {
        destroyMonster(state, p.game, p.field.indexOf(attacker!), true);
        destroyMonster(state, opp.game, opp.field.indexOf(target), true);
        state.log.push(`${gameName(attackerPlayer)}'s ${attackerId} and ${targetId} are both destroyed.`);
      } else {
        const damage = dAtk - aAtk;
        const slayed = isSlateFamily(attacker!.id); // duel.cpp:3351
        loseBattleLife(state, p.game, damage);
        destroyMonster(state, p.game, p.field.indexOf(attacker!), true); // batalla (duel.cpp:3277)
        if (slayed) applySlayerDebuff(state, target); // duel.cpp:3353
        checkLifePoints(state, p.game); // duel.cpp:3279-3280
        state.log.push(`${gameName(attackerPlayer)}'s ${attackerId} is destroyed by ${targetId}; ${gameName(attackerPlayer)} takes ${damage} damage.`);
        fxPush(state, { kind: 'LpRoll', side: fxSide(state, p.game), amount: damage });
        pushDamageCutIn(state, fxSide(state, p.game), damage);
      }
    }
    // Wall of Illusion se cumple despuÃ©s del daÃ±o (duel.cpp:2901-2903).
    if (wall && duelResult(state) === 'ongoing' && attacker && p.field.includes(attacker)) {
      returnMonsterToHand(state, attackerPlayer, p.field.indexOf(attacker));
    }
  } else {
    // Ataque directo (sin monstruos en campo del oponente); la fila se
    // validÃ³ ya en attack(), aquÃ­ es un guard defensivo en el resume.
    if (opp.field.length > 0) return;
    const damage = declaredAtk;
    loseBattleLife(state, opp.game, damage);
    checkLifePoints(state, opp.game); // duel.cpp:3114-3115
    state.log.push(`${gameName(attackerPlayer)}'s ${attackerId} attacks directly for ${damage} damage.`);
    fxPush(state, { kind: 'LpRoll', side: fxSide(state, opp.game), amount: damage, direct: true });
    pushDamageCutIn(state, fxSide(state, opp.game), damage);
  }
}

export function changeBattlePosition(state: DuelState, game: Game, cardId: number, choice = 0): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:995)
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false;
  if (state.turnPlayer !== game) return false;
  const p = playerOf(state, game);
  if (!p) return false;
  const card = p.field.find(c => c.id === cardId && c.zone === 'field');
  if (!card || card.summoningSick || card.attacked) return false;
  if (card.setThisTurn) return false; // no se voltea el turno en que se seteÃ³
  if (card.positionChanged) return false; // mÃ¡x un cambio de posiciÃ³n por turno
  if (card.circleLocked) return false; // Spellbinding Circle (duel.cpp:1050)
  // sweep antes del cambio (duel.cpp:1001) y gate de Thousand-Eyes Restrict
  // (duel.cpp:1005); la propia TER no se bloquea a sÃ­ misma.
  sweepEquips(state);
  if (restrictBlocks(state, card)) return false;
  const wasFaceDown = !card.faceUp;
  if (card.position === 'attack') {
    card.position = 'defense';
  } else {
    card.position = 'attack';
  }
  card.faceUp = true; // cambiar de posiciÃ³n voltea boca arriba
  card.positionChanged = true;
  if (wasFaceDown) card.flipSummonedThisTurn = true; // flip summon (duel.cpp:1020)
  recomputeTerrain(state); // Chorus/terreno dependen de la posiciÃ³n (duel.cpp:1127/1163)
  state.log.push(`${gameName(game)} changes battle position of ${cardId} to ${card.position}.`);
  replayRecord(state, actionLine('change_pos', cardId, 0));
  // Flip summon: el efecto Flip resuelve al instante (sin ventana de respuesta).
  if (wasFaceDown) {
    const fx = effectTable.find(card.id);
    if (fx && fx.timing === EffectTiming.OnFlipSelf) {
      const idx = p.field.indexOf(card);
      resolveEffect(state, game, fx, choice, { sourceId: card.id, sourceIndex: idx >= 0 ? idx : undefined, flipChoice: true });
    }
  } else {
    // Cambio de posiciÃ³n de un YA VOLTEADO (duel.cpp:1176-1197): Crass Clown
    // (Defensa â†’ Ataque, OnToAttackSelf) y Dream Clown (Ataque â†’ Defensa,
    // OnToDefenseSelf) resuelven al instante, como un flip.
    const fx = effectTable.find(card.id);
    const toAttack = card.position === 'attack';
    if (fx && ((toAttack && fx.timing === EffectTiming.OnToAttackSelf) ||
               (!toAttack && fx.timing === EffectTiming.OnToDefenseSelf))) {
      const idx = p.field.indexOf(card);
      resolveEffect(state, game, fx, 0, { sourceId: card.id, sourceIndex: idx >= 0 ? idx : undefined });
    }
  }
  // El efecto Flip pudo destruir monstruos con trigger (Man-Eater Bug â†’
  // Sangan): los self-triggers encolados se abren al terminar (duel.cpp:1050).
  openNextSelfTrigger(state);
  return true;
}

/**
 * choose_flip_target (core duel.cpp:3466): responde la ventana de flip abierta
 * con choice = 1 + side*5 + zone (bit de lado del flippeado), resuelve el
 * efecto y reanuda la batalla que estaba en espera.
 * D12: Rigras Leever usa choice = 1 + Ã­ndice en la mano del OTRO; la respuesta
 * la da el dueÃ±o del monstruo volteado (pickPlayer) y el otro lado va al azar.
 */
export function chooseFlipTarget(state: DuelState, choice: number): boolean {
  const w = state.window;
  const pending = state.pendingFlip;
  if (!w || w.kind !== 'flip' || !pending) return false;
  const owner = w.owner;
  const fx = effectTable.find(w.cardId);
  if (!fx || fx.timing !== EffectTiming.OnFlipSelf) return false;
  const code = choice === 0 ? -1 : choice - 1;
  const handPick = fx.ops.length === 1 && fx.ops[0].kind === OpKind.DiscardEachOtherHand;
  const deckPick = fx.ops.length === 1 && fx.ops[0].kind === OpKind.PutDeckCardOnTop;
  if (choice !== 0 && handPick) {
    // El dueÃ±o del flip elige de la mano contraria; un Ã­ndice fuera de rango
    // NO consume la ventana (igual que el core).
    const victim = playerOf(state, otherGame(state, owner));
    if (!victim || code < 0 || code >= victim.hand.length) return false;
  } else if (choice !== 0 && deckPick) {
    // Card 170 (L52): choice = 1 + index among the top <=5 deck cards, not a
    // monster-zone code. An out-of-range pick keeps the window open (core).
    const p = playerOf(state, owner);
    if (!p || code < 0 || code >= Math.min(5, p.deck.length)) return false;
  } else if (choice !== 0) {
    const side = code >= 5 ? otherGame(state, owner) : owner;
    const zone = code % 5;
    const p = playerOf(state, side);
    // Armed Ninja / Reaper target an S/T zone, so validate against both rows.
    if (!p || zone < 0 || zone >= Math.max(p.field.length, p.st.length)) return false;
  }
  const flipper = playerOf(state, owner);
  const fIdx = flipper ? flipper.field.findIndex((c) => c.id === w.cardId) : -1;
  resolveEffect(state, owner, fx, choice, { sourceId: w.cardId, sourceIndex: fIdx >= 0 ? fIdx : undefined, flipChoice: true, pickPlayer: owner });
  state.window = undefined;
  state.pendingFlip = undefined;
  if (!duelOver(state)) {
    const attackerStillThere = playerOf(state, pending.attackerPlayer)?.field.some((c) => c.id === pending.attackerId) ?? false;
    resolveAttackDamage(state, pending.attackerPlayer, pending.attackerId, pending.targetId, true, !attackerStillThere, pending.attackerAtk);
  }
  openNextSelfTrigger(state);
  return true;
}

/**
 * return_borrowed_monsters (duel.cpp:867-890): al fin del turno del
 * controller, los monstruos robados (Change of Heart, duel.cpp:861) vuelven
 * a SU dueÃ±o â€” a la primera zona libre o al cementerio si no queda lugar.
 * Los equips/held siguen al objeto (rebind por identidad, T24).
 */
function returnBorrowedMonsters(state: DuelState, controller: Game): void {
  const p = playerOf(state, controller);
  if (!p) return;
  for (let z = p.field.length - 1; z >= 0; z--) {
    const card = p.field[z];
    const original = card.originalOwner;
    if (original === undefined) continue;
    p.field.splice(z, 1);
    card.originalOwner = undefined;
    card.owner = original;
    const home = playerOf(state, original);
    if (!home) continue;
    if (home.field.length < MAX_FIELD) {
      home.field.push(card);
      state.log.push(`${gameName(original)} regains control of ${getCardName(card.id)}.`);
    } else {
      card.zone = 'grave';
      home.grave.push(card.id);
      state.log.push(`${getCardName(card.id)} returns to ${gameName(original)}'s Graveyard (no free Zone).`);
    }
  }
}

/**
 * Junta de Destiny (FUN_0053d6c0 + texto de carta): al terminar el turno del
 * rival, quien controla la Junta coloca el siguiente Mensaje I/N/A/L boca
 * arriba desde su mano o mazo. Con los cuatro en campo gana el duelo.
 */
function destinyEndStep(state: DuelState, game: Game): void {
  const p = playerOf(state, game);
  if (!p || !p.st.some((c) => c.id === DESTINY_BOARD_ID && c.faceUp)) return;
  const next = nextSpiritMessage(p.st.map((c) => c.id));
  if (next === null || p.st.length >= MAX_ST) return;
  const handIndex = p.hand.findIndex((c) => c.id === next);
  const fromHand = handIndex >= 0;
  const deckIndex = fromHand ? -1 : p.deck.findIndex((id) => id === next);
  if (!fromHand && deckIndex < 0) return;
  if (fromHand) p.hand.splice(handIndex, 1);
  else p.deck.splice(deckIndex, 1);
  p.st.push({
    id: next, owner: game, zone: 'field', position: 'defense', faceUp: true,
    summoningSick: false, attacked: false,
  });
  state.log.push(`${gameName(game)} places Spirit Message ${getCardName(next)} face-up (Destiny Board).`);
  if (hasDestinyWin(p.st.map((c) => c.id))) {
    state.winner = game;
    state.log.push(`${gameName(game)} assembles I-N-A-L and wins the Duel.`);
    // FUN_004068c0 aplica vija a cada zona de Destiny en campo (animations.md:418).
    fxPush(state, {
      kind: 'Vija', side: fxSide(state, game),
      zones: p.st.map((c, i) => (isDestinyId(c.id) ? i : -1)).filter((i) => i >= 0),
    });
    fxPush(state, { kind: 'Victory', side: fxSide(state, game) });
  }
}

/**
 * Rendirse (DuelActivity.askSurrender): el duelo termina sin contar como
 * victoria ni derrota. El rival queda como ganador para cerrar la escena, y
 * `surrendered` marca al jugador para que no se registren estadísticas.
 */
export function surrender(state: DuelState, game: Game): void {
  if (state.winner !== undefined || state.surrendered !== undefined) return;
  state.surrendered = game;
  state.winner = [...state.players.keys()].find((g) => g !== game) ?? game;
  state.log.push(`${gameName(game)} surrenders.`);
}

export function endTurn(state: DuelState): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:789)
  // End is accepted for the web phase-advance flow (nextPhase at End -> endTurn);
  // core end_turn only receives Main1/Battle/Main2 because it sets End internally.
  if (state.phase !== 'Main1' && state.phase !== 'Battle' && state.phase !== 'Main2' && state.phase !== 'End') return false; // WrongPhase (duel.cpp:1304)
  const nextPlayer = opponentOf(state, state.turnPlayer);
  if (!nextPlayer) return false;
  const next = nextPlayer.game;
  const p = playerOf(state, state.turnPlayer)!;
  const np = playerOf(state, next)!;
  // opening_turn_ (duel.cpp:898): el turno de apertura termina con el primer
  // endTurn â€” el booleano queda en false para siempre.
  state.openingTurn = false;
  // clear_turn_flags (duel.cpp:130-131 â†’ begin_turn:858): cada jugador
  // recupera su invocaciÃ³n normal al empezar su turno; el web resetea ambos
  // lados al pasar la mano, igual que el resto de flags de turno.
  p.normalSummonedThisTurn = false;
  np.normalSummonedThisTurn = false;
  // Gamble (duel.cpp:779-784): con el turno del rival salteado, el que
  // empieza es el jugador ACTUAL (el begin_turn del salteado ni corre).
  const skipped = state.skipNextTurn[next] === true;
  if (skipped) {
    state.skipNextTurn[next] = false;
    state.log.push(`${gameName(next)}'s next turn is skipped (Gamble).`);
  }
  const beginning = skipped ? state.turnPlayer : next;
  // Karate Man (duel.cpp:849-855): cuyo efecto se usÃ³, muere al fin del turno
  // ANTES de limpiar los flags (necesita effectUsed todavÃ­a).
  for (let z = p.field.length - 1; z >= 0; z--) {
    const c = p.field[z];
    if (!c.faceUp || c.id !== 1112 || !c.effectUsed) continue;
    destroyMonster(state, state.turnPlayer, z);
  }
  // battle_dead_ (duel.cpp:787-788): las muertes de batalla del turno se
  // olvidan en el inicio de cualquier turno.
  state.battleDead = {};
  // Resetea estado de turno para ambos jugadores: el actual termina el suyo,
  // el entrante recupera capacidad de ataque y pierde los bonus temporales.
  for (const c of [...p.field, ...np.field]) {
    c.summoningSick = false;
    c.attacked = false;
    c.tempAtk = 0;
    c.tempDef = 0;
    c.setThisTurn = false;
    c.positionChanged = false;
    c.effectUsed = false;
    c.summonedThisTurn = false;
    c.flipSummonedThisTurn = false;
  }
  // Las trampas seteadas este turno responden reciÃ©n desde el turno del
  // RIVAL siguiente (duel.cpp:800-802 limpia la fila S/T del jugador que
  // termina; web ya resetea ambos lados en monstruos, se hace igual acÃ¡).
  for (const card of [...p.st, ...np.st]) {
    card.setThisTurn = false;
  }
  // Destiny Board: el jugador que NO termina el turno es quien ve terminar
  // el turno de su rival y coloca el siguiente mensaje.
  if (duelResult(state) === 'ongoing') destinyEndStep(state, next);
  // Una victoria por Destiny Board termina el duelo acÃ¡: beginTurn roba ANTES
  // de su guard de winner, asÃ­ que iniciar el turno siguiente darÃ­a una carta
  // espuria al rival (igual que en core, duel.cpp end_turn).
  if (duelResult(state) !== 'ongoing') {
    replayRecord(state, actionLine('end_turn', 0, 0));
    return true;
  }
  // Escudo de daÃ±o de batalla (Waboku): dura "durante el turno en que se
  // activÃ³" â€” se limpia en el primer cambio de turno posterior (igual que
  // battle_damage_shield_ en Android begin_turn, que limpia ambos lados).
  state.battleShield = {};
  // Conteo de ataques por turno (duel.cpp:755 attacks_this_turn_[current_] = 0
  // en begin_turn): cada contador solo se lee en el turno de su dueÃ±o, asÃ­
  // limpiar ambos al pasar la mano es equivalente.
  state.attacksThisTurn = {};
  // Attack lock: el turno del jugador BLOQUEADO consume el conteo; el primer
  // turno bloqueado lo limpia SIN decrementar (pending), asÃ­ un lock de N
  // bloquea exactamente N turnos suyos. Con un Gamble salteado, el turno que
  // empieza es el del jugador actual (duel.cpp:779-784 â†’ 795-799).
  if (state.attackLockPending[beginning]) {
    state.attackLockPending[beginning] = false;
  } else if ((state.attackLocks[beginning] ?? 0) > 0) {
    state.attackLocks[beginning] -= 1;
  }
  // Change of Heart termina: los robados vuelven a su dueÃ±o (duel.cpp:861).
  returnBorrowedMonsters(state, state.turnPlayer);
  // sweep_circles al fin del turno (duel.cpp:743): equips/held/locks pendientes
  // se resuelven antes de pasar la mano.
  sweepEquips(state);
  state.turnPlayer = beginning;
  // duel.cpp:873-882: Draw/Standby son automÃ¡ticos; el humano recibe Main1.
  beginTurn(state, beginning, false);
  state.log.push(`Turn passes to ${gameName(beginning)}. Draw phase.`);
  fxPush(state, { kind: 'TurnBanner', side: fxSide(state, beginning), text: gameName(beginning) });
  replayRecord(state, actionLine('end_turn', 0, 0));
  return true;
}

export function enterBattle(state: DuelState): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:850)
  if (state.phase !== 'Main1') return false; // WrongPhase (duel.cpp:1419)
  // El opener NO tiene Battle Phase en el turno 1 (duel.cpp:955-961): se
  // rechaza LA FASE, no solo los ataques â€” attack() conserva su propio
  // opening_turn_ como segunda red (duel.cpp:3387).
  if (state.openingTurn) return false;
  const prevPhase = PHASES.indexOf(state.phase);
  state.phase = 'Battle';
  state.step = 0;
  state.log.push(`Phase: Battle.`);
  fxPush(state, { kind: 'PhaseBanner', side: fxSide(state, state.turnPlayer), phase: PHASES.indexOf('Battle'), prevPhase, text: 'Battle' });
  return true;
}

export function enterMain2(state: DuelState): boolean {
  if (state.window) return false; // WindowOpen (duel.cpp:862)
  if (state.phase !== 'Battle') return false;
  const prevPhase = PHASES.indexOf(state.phase);
  state.phase = 'Main2';
  state.step = 0;
  state.log.push(`Phase: Main2.`);
  fxPush(state, { kind: 'PhaseBanner', side: fxSide(state, state.turnPlayer), phase: PHASES.indexOf('Main2'), prevPhase, text: 'Main2' });
  return true;
}

export function nextPhase(state: DuelState): boolean {
  if (state.window) return false; // WindowOpen: una ventana bloquea el avance de fase
  const idx = PHASES.indexOf(state.phase);
  if (idx === PHASES.length - 1) {
    return endTurn(state);
  }
  const next = PHASES[idx + 1];
  // duel.cpp:955-961: en el turno de apertura no hay Battle ni Main2. La
  // pÃ­ldora y el control de fin de turno pasan por acÃ¡ ademÃ¡s de enterBattle.
  if (state.openingTurn && (next === 'Battle' || next === 'Main2')) return false;
  const prevPhase = PHASES.indexOf(state.phase);
  state.phase = next;
  state.step = 0;
  state.log.push(`Phase: ${state.phase}.`);
  if (state.phase === 'Battle') replayRecord(state, actionLine('enter_battle', 0, 0));
  if (state.phase === 'Main2') replayRecord(state, actionLine('enter_main2', 0, 0));
  fxPush(state, { kind: 'PhaseBanner', side: fxSide(state, state.turnPlayer), phase: idx + 1, prevPhase, text: state.phase });
  // Standby Phase (duel.cpp:763-764): costos de mantenimiento mientras la
  // fase es Standby.
  if (state.phase === 'Standby') standbyEffects(state, state.turnPlayer);
  // Main1 tras la Standby (duel.cpp:765-784): self-triggers OnOpponentStandby.
  if (state.phase === 'Main1' && PHASES[idx] === 'Standby') queueOpponentStandbyTriggers(state);
  return true;
}

// ------------------------------------------- invocaciÃ³n por fusiÃ³n (T26)

/** kPolymerizationCardId (duel.hpp:29). */
export const POLYMERIZATION_ID = 1003;

/**
 * Una receta de fusiÃ³n: `materials` (2 o 3 ids del catÃ¡logo maestro) producen
 * `result` (fusion.hpp:16-20). `material_count` implÃ­cito = materials.length
 * (solo esos anchos sostiene la data).
 */
export interface FusionRecipe {
  result: number;
  materials: number[];
}

// Las 55 recetas medidas del ejecutable (S21.1, fusion.cpp:14-77): 52 de dos
// materiales (tabla A) y 3 de tres (tabla B). Ids nomÃ¡s; los nombres viven en
// el catÃ¡logo. TRANSCRIPCIÃ“N LITERAL de fusion.cpp â€” nunca editado a mano.
// OJO: id 0 ES una carta (Blue-Eyes White Dragon): {379, [0,0,0]} es la
// receta de TRES Blue-Eyes, no un registro vacÃ­o.
const BUILTIN_FUSION_RECIPES: readonly (readonly [number, ...number[]])[] = [
  // Tabla A: 52 recetas de dos materiales.
  [14, 141, 292],
  [29, 23, 99],
  [36, 37, 38],
  [42, 159, 160],
  [68, 3, 15],
  [85, 4, 200],
  [91, 25, 90],
  [114, 1, 103],
  [132, 146, 209],
  [167, 156, 199],
  [188, 207, 281],
  [214, 23, 243],
  [216, 21, 81],
  [222, 386, 646],
  [229, 188, 250],
  [271, 12, 100],
  [293, 171, 295],
  [369, 411, 511],
  [384, 94, 119],
  [388, 235, 279],
  // El ancla medida: Metal Dragon <= Steel Ogre Grotto #1 + Lesser Dragon.
  [408, 556, 560],
  [426, 6, 602],
  [436, 438, 542],
  [457, 395, 536],
  [464, 537, 635],
  [466, 124, 465],
  [470, 148, 559],
  [472, 150, 290],
  [481, 569, 643],
  [486, 64, 566],
  [494, 573, 611],
  [507, 31, 416],
  [508, 31, 80],
  [520, 145, 580],
  [530, 73, 432],
  [532, 51, 479],
  [544, 9, 35],
  [563, 35, 96],
  [571, 634, 648],
  [593, 5, 619],
  // El MISMO id dos veces es una receta real, no un typo: por eso el matcher
  // cuenta materiales en vez de comparar conjuntos.
  [612, 424, 424],
  [616, 429, 549],
  [617, 233, 298],
  [638, 274, 444],
  [706, 161, 174],
  [712, 81, 711],
  [812, 3, 760],
  [1241, 746, 1240],
  [1334, 730, 1333],
  [1404, 1403, 1402],
  [1445, 1444, 1446],
  [1526, 1523, 1525],
  // Tabla B: 3 recetas de tres materiales.
  [379, 0, 0, 0],
  [441, 392, 602, 625],
  [564, 473, 625, 645],
];

/**
 * FusionTable (fusion.hpp/cpp): las 55 recetas medidas del build shipped.
 * `find` es un MULTICONJUNTO: orden-insensible, multiplicidad-sensible â€” cada
 * id elegido consume un slot de la receta, asÃ­ (612, [424,424]) cashea y
 * (612, [424]) no (fusion.cpp:86-114).
 */
export class FusionTable {
  private readonly list: FusionRecipe[] = [];

  /** Las 55 recetas del build shipped (fusion.cpp:116-120). */
  static builtin(): FusionTable {
    const table = new FusionTable();
    for (const row of BUILTIN_FUSION_RECIPES) {
      table.add({ result: row[0], materials: row.slice(1) });
    }
    return table;
  }

  add(recipe: FusionRecipe): void {
    this.list.push(recipe);
  }

  size(): number {
    return this.list.length;
  }

  recipes(): readonly FusionRecipe[] {
    return this.list;
  }

  /** La receta que convierte exactamente `materials` en `result`, o null. */
  find(result: number, materials: number[]): FusionRecipe | null {
    for (const recipe of this.list) {
      if (recipe.result !== result) continue;
      if (recipe.materials.length !== materials.length) continue;
      // Multiconjunto: cada id del pedido consume un slot de la receta.
      const slots = [...recipe.materials];
      let matched = true;
      for (const id of materials) {
        const at = slots.indexOf(id);
        if (at === -1) {
          matched = false;
          break;
        }
        slots.splice(at, 1);
      }
      if (matched) return recipe;
    }
    return null;
  }
}

export const fusionTable = FusionTable.builtin();

/**
 * Un ingrediente de fusiÃ³n: `fromField=false` apunta a un slot de la mano
 * (Ã­ndice), `fromField=true` a la fila de monstruos (zona 0..4)
 * (duel.hpp:214-223). Los materiales pueden venir de la mano Y del campo â€”
 * no tienen que estar invocados.
 */
export interface FusionMaterialRef {
  fromField: boolean;
  index: number;
}

/** Una fusiÃ³n que el jugador actual puede hacer YA (duel.hpp:251-255). */
export interface FusionOption {
  result: number;
  count: number;
  materials: FusionMaterialRef[];
}

/**
 * fusion_options (duel.cpp:3384-3452): todas las fusiones legales del
 * jugador actual, en orden del mazo de fusiÃ³n. VacÃ­o si el duelo terminÃ³,
 * hay ventana abierta, no es Main1/Main2, no hay Polymerization en la mano,
 * o ningÃºn resultado del mazo de fusiÃ³n puede pagarse con una zona libre.
 * Los ingredientes se toman de la mano PRIMERO (polÃ­tica S21.5: no se gasta
 * un cuerpo comprometido en el campo salvo que sea el Ãºnico); una fila por
 * candidato del mazo de fusiÃ³n.
 */
export function fusionOptions(state: DuelState, game: Game): FusionOption[] {
  const options: FusionOption[] = [];
  if (duelOver(state) || state.window) return options;
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return options;
  if (state.turnPlayer !== game) return options; // players_[current_] implÃ­cito
  const p = playerOf(state, game);
  if (!p) return options;
  if (!p.hand.some((c) => c.id === POLYMERIZATION_ID)) return options;

  const freeZones = MAX_FIELD - p.field.length;
  for (const candidate of p.fusionDeck) {
    for (const recipe of fusionTable.recipes()) {
      if (recipe.result !== candidate) continue;
      const usedHand = new Set<number>();
      const usedZone = new Set<number>();
      const refs: FusionMaterialRef[] = [];
      let fieldMaterials = 0;
      let ok = true;
      for (const needed of recipe.materials) {
        // Copia de mano primero (duel.cpp:3400-3404).
        let picked = -1;
        for (let i = 0; i < p.hand.length; i++) {
          if (usedHand.has(i) || p.hand[i].id !== needed) continue;
          picked = i;
          break;
        }
        if (picked >= 0) {
          usedHand.add(picked);
          refs.push({ fromField: false, index: picked });
          continue;
        }
        let zone = -1;
        for (let z = 0; z < p.field.length; z++) {
          if (usedZone.has(z) || p.field[z].id !== needed) continue;
          zone = z;
          break;
        }
        if (zone < 0) {
          ok = false;
          break;
        }
        usedZone.add(zone);
        refs.push({ fromField: true, index: zone });
        fieldMaterials++;
      }
      // El resultado necesita una zona: la que ya estaba libre o la que los
      // materiales de campo vacÃ­an (duel.cpp:3443-3446).
      if (!ok || freeZones + fieldMaterials < 1) continue;
      options.push({ result: candidate, count: recipe.materials.length, materials: refs });
      break; // una fila por candidato del mazo de fusiÃ³n (duel.cpp:3448)
    }
  }
  return options;
}

/**
 * fusion_summon (duel.cpp:3456-3579): la invocaciÃ³n especial de
 * Polymerization con materiales de la mano y/o la fila de monstruos. Un
 * rechazo NO consume nada. En Ã©xito: Polymerization y todos los materiales
 * van al cementerio (los de campo salen de su zona), el resultado sale del
 * mazo de fusiÃ³n y entra CARA ARRIBA en ATAQUE como InvocaciÃ³n Especial â€”
 * la invocaciÃ³n normal del turno sobrevive â€” en la primera zona libre, y se
 * abre la ventana OnSummon del rival. NO paga Chain Energy: los 8 call sites
 * de pay_hand_play_cost (duel.cpp:943/1000/2276/2299/2335/2355/2411/2498)
 * no incluyen la fusiÃ³n.
 */
/** CutInArt.summon (CutInPresenter.kt:527-532): busto de invocaciÃ³n por juego. */
/**
 * El rival reacciona a la activaciÃ³n del humano con o1 (magia) u o2 (trampa)
 * mÃ¡s su voz (handlers 0x401ca0 / 0x401e00, CutInPresenter.kt:175-215).
 * Swords 347 queda fuera: tiene su propia escena `activate`.
 */
function pushActivationReaction(state: DuelState, game: Game, cardId: number, trap: boolean): void {
  const human = state.players.keys().next().value as Game | undefined;
  if (human !== Game.Yugi || game !== human || cardId === kSwordsOfRevealingLight) return;
  const side = fxSide(state, game);
  const index = trap ? 1 : 0;
  const cycle = (state.fxEvents ?? []).filter(
    (e) => e.kind === 'CutIn' && e.sceneKey === 'reaction_o' && e.side === side,
  ).length;
  fxPush(state, { kind: 'CutIn', side, cardId, sceneKey: 'reaction_o', sceneIndex: index, voice: opponentVoice(index, cycle) });
}

/** CutInPresenter.SIGNATURE_SUMMONS (Android): monstruos con escena `summon`. */
const SIGNATURE_SUMMONS = new Set([21, 34, 36, 38, 721, 759, 808, 1210, 2034]);
/** ATK a partir del cual el original reacciona a una invocaciÃ³n (0x7d0). */
const STRONG_ATK = 2000;

const SUMMON_CUTIN_ART: Partial<Record<Game, string>> = {
  [Game.Yugi]: 'bust_up/shoukan/shoukan_1s.png',
  [Game.Joey]: 'bust_up/summon/reaction11.png',
  // Kaiba: summon.txt no trae busto; el original omite el cut-in.
};

/** CutInArt.reaction (CutInPresenter.kt:535-540) + tamaÃ±o nativo del busto. */
const REACTION_CUTIN_ART: Partial<Record<Game, readonly [string, number, number][]>> = {
  [Game.Yugi]: [
    ['bust_up/reaction/yugi_d1_1.png', 800, 398],
    ['bust_up/reaction/yugi_o1_1.png', 800, 292],
  ],
  [Game.Kaiba]: [
    ['bust_up/reaction/reaction01_1.png', 703, 330],
    ['bust_up/reaction/reaction02_1.png', 276, 583],
  ],
  [Game.Joey]: [
    ['bust_up/reaction/reaction01.png', 504, 240],
    ['bust_up/reaction/reaction02.png', 336, 547],
  ],
};

/**
 * ReacciÃ³n al daÃ±o de batalla. El footage (animations.md:216-224, 06-06-53)
 * fija que el d-series del handler 0x4024c0 responde al daÃ±o del RIVAL: con
 * `originalDamageRules` (Android CutInPresenter.kt:229-237, activo en Yugi)
 * el daÃ±o al humano NO muestra cut-in, y el del rival elige escena/voz por
 * daÃ±o y LP restante. Kaiba/Joey conservan el busto legacy de un solo layer.
 */
function pushDamageCutIn(state: DuelState, side: number, amount: number): void {
  const games = [...state.players.keys()];
  const human = games[0] as Game | undefined;
  const spec = human !== undefined ? REACTION_CUTIN_ART[human]?.[side === 1 ? 1 : 0] : undefined;
  if (!spec) return;
  const cycle = (state.fxEvents ?? []).filter((e) => e.kind === 'CutIn').length;
  if (human === Game.Yugi) {
    if (side !== 1) return; // daÃ±o al humano: sin cut-in (regla del original)
    const loser = games[side] as Game | undefined;
    const lifeAfter = loser !== undefined ? playerOf(state, loser)?.lp ?? null : null;
    const sceneIndex = damageSceneIndex(amount, lifeAfter, cycle);
    if (sceneIndex === null) return;
    fxPush(state, {
      kind: 'CutIn', side, amount,
      voice: damageVoice(sceneIndex, amount, cycle),
      sceneKey: 'reaction_d', sceneIndex,
    });
    return;
  }
  // Kaiba/Joey: busto legacy encajado en la regiÃ³n (300,60,500x465),
  // anclado abajo (CutInOverlay.layoutBust:318-328), sin voz.
  const [art, w, h] = spec;
  const scale = Math.min(500 / w, 465 / h);
  const dw = w * scale, dh = h * scale;
  const cx = 300 + (500 - dw) / 2 + dw / 2;
  const cy = 60 + 465 - dh / 2;
  fxPush(state, { kind: 'CutIn', side, amount, art, cutX: cx, cutY: cy, cutW: dw, cutH: dh });
}

export function fusionSummon(
  state: DuelState,
  game: Game,
  resultId: number,
  materials: FusionMaterialRef[],
): boolean {
  if (duelOver(state)) return false; // DuelOver
  if (state.window) return false; // WindowOpen (duel.cpp:3459)
  if (state.turnPlayer !== game) return false; // players_[current_] implÃ­cito
  if (state.phase !== 'Main1' && state.phase !== 'Main2') return false; // WrongPhase
  const p = playerOf(state, game);
  if (!p) return false;

  // Cada ref debe nombrar una carta fÃ­sica distinta de ESTE jugador: los ids
  // no bastan, dos copias de un mismo id son cartas distintas (duel.cpp:3465-3493).
  const handSlots: number[] = [];
  const fieldZones: number[] = [];
  for (const ref of materials) {
    if (ref.fromField) {
      if (ref.index < 0 || ref.index >= p.field.length) return false;
      if (fieldZones.includes(ref.index)) return false;
      fieldZones.push(ref.index);
    } else {
      if (ref.index < 0 || ref.index >= p.hand.length) return false;
      if (handSlots.includes(ref.index)) return false;
      handSlots.push(ref.index);
    }
  }

  // Polymerization debe estar en la mano; quÃ© copia se gasta no es parte del
  // pedido (duel.cpp:3495-3501).
  const spellIdx = p.hand.findIndex((c) => c.id === POLYMERIZATION_ID);
  if (spellIdx === -1) return false;

  // El resultado debe salir del mazo de fusiÃ³n: nunca se inventa (duel.cpp:3503-3510).
  const fusionIdx = p.fusionDeck.indexOf(resultId);
  if (fusionIdx === -1) return false;

  // La receta debe casar con el multiconjunto de ids elegidos (duel.cpp:3512-3520).
  const ids = materials.map((r) => (r.fromField ? p.field[r.index].id : p.hand[r.index].id));
  if (fusionTable.find(resultId, ids) === null) return false;

  // Una zona debe quedar libre DESPUÃ‰S de que los materiales de campo salgan:
  // un campo lleno sigue siendo legal si un ingrediente estÃ¡ en Ã©l
  // (duel.cpp:3522-3534). El campo web es compacto (sin huecos), asÃ­ que la
  // "primera zona libre" es la mÃ¡s baja de las que los materiales dejan, o el
  // final si no hay materiales de campo.
  if (p.field.length - fieldZones.length >= MAX_FIELD) return false;
  const insertAt = fieldZones.length > 0 ? Math.min(...fieldZones) : p.field.length;

  // --- Ã‰xito: todo lo que sigue muta (duel.cpp:3536-3578) ---
  // Ids de los materiales ANTES de moverlos al cementerio (para el FX visual).
  const materialIds = materials.map((m) =>
    m.fromField ? (p.field[m.index]?.id ?? 0) : (p.hand[m.index]?.id ?? 0));
  p.fusionDeck.splice(fusionIdx, 1);

  // Materiales de campo â†’ cementerio de SU dueÃ±o (duel.cpp:3542-3553); los
  // ids se empujan en el orden de los refs y el splice va en orden
  // descendente para que borrar no desplace Ã­ndices.
  for (const z of fieldZones) {
    const mat = p.field[z];
    const graveOwner = playerOf(state, mat.originalOwner ?? game) ?? p;
    mat.zone = 'grave';
    graveOwner.grave.push(mat.id);
  }
  for (const z of [...fieldZones].sort((a, b) => b - a)) p.field.splice(z, 1);

  // Mano: el hechizo + los materiales de mano, en Ã­ndice DESCENDENTE para
  // que cada erase no desplace a los demÃ¡s (duel.cpp:3554-3562).
  const doomed = [...handSlots, spellIdx].sort((a, b) => b - a);
  for (const idx of doomed) {
    const card = p.hand[idx];
    card.zone = 'grave';
    p.grave.push(card.id);
    p.hand.splice(idx, 1);
  }

  // Resultado: cara arriba, ataque, InvocaciÃ³n Especial (la invocaciÃ³n
  // normal del turno sobrevive) â€” duel.cpp:3564-3573. summoningSick=false
  // como toda especial web (duel.ts:582/995): puede atacar este turno
  // (attacked=false en la referencia).
  const summoned: CardInstance = {
    id: resultId,
    owner: game,
    zone: 'field',
    position: 'attack',
    faceUp: true,
    summoningSick: false,
    attacked: false,
    setThisTurn: false,
    positionChanged: false,
    summonedThisTurn: true, // no cambia de posiciÃ³n este turno (duel.cpp:3567)
    specialSummoned: true,
  };
  p.field.splice(insertAt, 0, summoned);
  state.log.push(`${gameName(game)} Special Summons ${getCardName(resultId)} by Fusion Summon.`);
  // DuelActivity.startFusionFx suena fusion1 al arrancar la animaciÃ³n; el
  // SpecialSummon de abajo suena fusion2 al materializarse el resultado.
  fxPush(state, { kind: 'Fusion', side: fxSide(state, game), cardId: resultId });
  fxPush(state, { kind: 'FusionFx', side: fxSide(state, game), cardId: resultId, materials: materialIds });
  fxPush(state, { kind: 'SpecialSummon', side: fxSide(state, game), zone: insertAt, cardId: resultId });
  if (game === Game.Yugi) {
    fxPush(state, { kind: 'CutIn', side: fxSide(state, game), cardId: resultId, sceneKey: 'summon', sceneIndex: 0 });
  }
  replayRecord(state, fusionLine(resultId, materials));
  const cutInArt = SUMMON_CUTIN_ART[game];
  if (cutInArt) fxPush(state, { kind: 'CutIn', side: fxSide(state, game), cardId: resultId, art: cutInArt });
  // Una invocaciÃ³n especial sigue abriendo la ventana OnSummon del rival
  // (duel.cpp:3575-3577).
  maybeOpenSummonWindow(state, game, summoned);
  return true;
}

export function duelResult(state: DuelState): 'ongoing' | Game | 'draw' {
  // winner_ del reference (duel.cpp:1161-1166): lo fija check_life_points
  // (LP <= 0 â†’ gana el otro) y la victoria por Exodia en el robo. Este
  // motor NO tiene empates ("no draws in this engine", duel.cpp:2118).
  if (state.winner !== undefined) return state.winner;
  const players = [...state.players.values()];
  if (players.length !== 2) return 'ongoing';
  const p1 = players[0];
  const p2 = players[1];
  // Fallback para estados armados a mano (sin pase por check_life_points):
  // un solo lado en 0 pierde; ambos en 0 solo puede ser un setup manual.
  if (p1.lp <= 0 && p2.lp <= 0) return 'draw';
  if (p1.lp <= 0) return p2.game;
  if (p2.lp <= 0) return p1.game;
  // Deck-out: el que no pudo robar pierde.
  if (state.deckOut !== undefined) {
    const other = players.find(p => p.game !== state.deckOut);
    if (other) return other.game;
  }
  return 'ongoing';
}

// ------------------------------------------- IA completa (T28)

/** Nivel 1..9: ajusta quÃ© tan codiciosa juega la IA (5 = la de siempre). */
let aiLevelFor: ((game: Game) => number) | null = null;
export function setAiLevelProvider(provider: (game: Game) => number): void {
  aiLevelFor = provider;
}

/** Asiento del humano (T30): la IA jamÃ¡s responde SUS ventanas. null = sin humano. */
let aiHumanSeat: Game | null = null;
export function setAiHumanSeat(seat: Game | null): void {
  aiHumanSeat = seat;
}

// --- Umbrales de dificultad, literales de ai.cpp:66-87 ---
const kMinLevelSetsTraps = 2; // nivel >= 2 setea trampas
const kMinLevelUsesSpells = 3; // nivel >= 3 activa magias de mano
const kMinLevelContinuousTraps = kMinLevelUsesSpells; // extensiÃ³n de la tarea: ai.cpp NUNCA llama activate_continuous_trap
const kMinLevelSmartSelection = 4; // nivel >= 4 elige el de mayor ATK / tributa
const kMaxLevelAggressiveBattle = 3; // nivel <= 3 ataca con todo
const kMaxLevelDumbWindows = 2; // nivel <= 2 siempre resuelve ventanas
const kMinLevelCautiousBattle = 7; // nivel >= 7 solo favorable/directo
const kWeakMonsterAtk = 1000;
const kTrapHoleMinAtk = 1000; // PRE del motor (duel.cpp:999) = ATK >= 1000; la IA responde siempre que abra ventana (facets:92-93)
const kMirrorForceMinAtk = 1000;
const kDominationMargin = 2;
const kMinLevelSwords = 4;
const kMinLevelFlipSummon = 3;
const kMinLevelHeavyStorm = 6;
const kHeavyStormOppStMin = 3;
const kGracefulMaxHand = 3;
const kRingWeakOwnAtk = 1000;
const kMinLevelFeatherDuster = 6;
const kFeatherDusterOppStMin = 3;
const kMinLevelCylinder = 4;
const kCylinderMinDirectAtk = 500;
const kMinLevelFusion = 3;
const kChangeOfHeartMargin = 500;

// --- Ids del catÃ¡logo usados por la polÃ­tica (ai.cpp:18-64) ---
const kPotOfGreed = 1010;
const kDarkHole = 335;
const kRaigeki = 336;
const kMonsterReborn = 1008;
const kSwordsOfRevealingLight = 347;
const kConfiscation = 1070;
const kDelinquentDuo = 1071;
const kCardDestruction = 1221;
const kNoblemanOfCrossout = 1157;
const kHeavyStorm = 1061;
const kGracefulCharity = 968;
const kTributeToTheDoomed = 1023;
const kTwoProngedAttack = 1005;
const kDeSpell = 1009;
const kGiantTrunade = 1080;
const kBackupSoldier = 1147;
const kReinforcements = 1015;
const kCastleWalls = 1016;
const kBlueMedicine = 1006;
const kSoulOfThePure = 340;
const kSparks = 342;
const kHinotama = 343;
const kFinalFlame = 344;
const kRaimei = 1007;
const kTremendousFire = 346;
const kCannonSoldier = 511;
const kAmazonArcher = 1432;
const kRemoveTrap = 1004;
const kFissure = 1001;
const kRedMedicine = 338;
const kGoblinsRemedy = 339;
const kDianKeto = 341;
const kChangeOfHeart = 1027;
const kRingOfDestruction = 939;
const kSpellbindingCircle = 348; // D13 attack-window gate (0x57f090 case 0x15c)
const kInitialLpGate = 8000; // D13 DAT_00a12698
const kMysticalSpaceTyphoon = 1079;
const kForcefulSentry = 1077;
const kMagicCylinder = 1214;
const kHarpiesFeatherDuster = 671;

// Piezas de Exodia (ai.cpp:92-94) y espÃ­ritus (spirits.cpp:6-9, find_spirit):
// nunca se invocan normal; el mapa da el Atributo que su invocaciÃ³n Especial
// debe remover del cementerio (Attribute::Water = 3, Wind = 6, cards.hpp:15-18).
const EXODIA_PIECES = new Set([16, 17, 18, 19, 20]);
const SPIRIT_ATTRIBUTES: Record<number, number> = { 1517: 3, 1519: 6 };

function aiLevel(game: Game): number {
  return Math.max(1, Math.min(9, Math.round(aiLevelFor ? aiLevelFor(game) : 5)));
}

/** Memo por turno: acciones rechazadas, invocaciÃ³n normal y fusiÃ³n usadas. */
interface AiTurnMemo {
  owner: Game;
  failed: Set<string>;
  summoned: boolean;
  fused: boolean;
}

const aiMemos = new WeakMap<DuelState, AiTurnMemo>();

function aiMemo(state: DuelState): AiTurnMemo {
  let memo = aiMemos.get(state);
  // begin_turn (duel.cpp:873) ya resetea el memo; el cambio de asiento y Draw
  // se conservan como red para estados construidos a mano por los tests.
  if (!memo || memo.owner !== state.turnPlayer || state.phase === 'Draw') {
    memo = { owner: state.turnPlayer, failed: new Set(), summoned: false, fused: false };
    aiMemos.set(state, memo);
  }
  return memo;
}

/** El memo de IA es por turno: se limpia en begin_turn (duel.cpp:873). */
function resetAiMemo(state: DuelState): void {
  aiMemos.set(state, { owner: state.turnPlayer, failed: new Set(), summoned: false, fused: false });
}

/** max_field_atk (ai.cpp:134-141): mayor ATK real de un campo (0 si vacÃ­o). */
function aiMaxFieldAtk(p: Player): number {
  let best = 0;
  for (const c of p.field) best = Math.max(best, atkOf(c));
  return best;
}

/**
 * applyAIAction (T28): UNA decisiÃ³n por tick â€” main.ts la llama cada 1200 ms
 * y los tests la llaman en bucle acotado. Primero responde una ventana abierta
 * (como su DUEÃ‘O, ai.cpp:718); despuÃ©s dispara un solo paso de la fase actual.
 */
export function applyAIAction(state: DuelState, game: Game): void {
  if (duelResult(state) !== 'ongoing') return;
  const memo = aiMemo(state); // reset del memo al entrar en Draw
  if (state.window) {
    // T30: una ventana DUEÃ‘A del humano espera su prompt; la IA no la toca.
    if (aiHumanSeat !== null && state.window.owner === aiHumanSeat) return;
    // Responde el DUEÃ‘O con SU nivel (ai_test.cpp:662-663 enruta por owner).
    aiRespondWindow(state, state.window.owner);
    memo.fused = false; // la re-entra por ventana re-habilita fusiÃ³n (ai.hpp:104-106)
    return;
  }
  if (state.turnPlayer !== game) return; // precondition de run_turn (ai.cpp:165-168)
  switch (state.phase) {
    case 'Draw':
    case 'Standby':
      nextPhase(state);
      return;
    case 'Main1':
      aiMainPhase(state, game);
      return;
    case 'Battle':
      aiBattlePhase(state, game);
      return;
    case 'Main2':
    case 'End':
      nextPhase(state); // la IA nunca entra en Main2 (ai.cpp:192); si estÃ¡, avanza
      return;
  }
}

/**
 * main_phase (ai.cpp:197-232): orden real del reference â€” flip â†’ set_traps â†’
 * activate_spells â†’ fusion â†’ summon_or_set â†’ (2Âº pase de magias: el prÃ³ximo
 * tick re-evalÃºa desde arriba) â†’ burn para rematar. Cada paso devuelve true
 * solo si el motor aplicÃ³ UNA acciÃ³n; si ningÃºn paso actÃºa, se avanza la fase
 * (o termina el turno bajo attack lock, ai.cpp:179-183).
 */
function aiMainPhase(state: DuelState, game: Game): void {
  const memo = aiMemo(state);
  const level = aiLevel(game);
  if (level >= kMinLevelFlipSummon && aiFlipStep(state, game, memo)) return;
  if (level >= kMinLevelSetsTraps && aiSetTrapsStep(state, game, memo)) return;
  if (level >= kMinLevelContinuousTraps && aiContinuousTrapsStep(state, game, memo)) return;
  if (level >= kMinLevelUsesSpells && aiActivateSpellsStep(state, game, memo)) return;
  if (level >= kMinLevelFusion && aiFusionStep(state, game, memo)) return;
  if (aiSummonOrSetStep(state, game, memo)) return;
  if (aiBurnStep(state, game, memo)) return;
  // Nada que hacer: attack lock o turno de apertura â†’ el turno termina sin
  // batalla (ai.cpp:184-188: attack_locked_turns > 0 || opening_turn â†’
  // end_turn; la IA nunca entra a Battle en el turno 1).
  if ((state.attackLocks[game] ?? 0) > 0 || state.openingTurn) {
    endTurn(state);
    return;
  }
  nextPhase(state); // Main1 â†’ Battle
}

/** flip_set_monsters (ai.cpp:234-261): voltea UN set con efecto Flip por tick. */
function aiFlipStep(state: DuelState, game: Game, memo: AiTurnMemo): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  const seen = new Set<number>();
  for (const card of p.field) {
    if (seen.has(card.id)) continue;
    seen.add(card.id); // addressing por id (T23): solo la primera copia es direccionable
    if (card.faceUp) continue;
    if (card.setThisTurn) continue; // regla de era: no se voltea el turno en que se seteÃ³ (ai.cpp:251)
    if (card.positionChanged) continue; // mÃ¡x un cambio de posiciÃ³n por turno (ai.cpp:252)
    if (memo.failed.has(`flip:${card.id}`)) continue;
    // Solo cartas que realmente traen efecto Flip (ai.cpp:256).
    const fx = effectTable.find(card.id);
    if (!fx || fx.timing !== EffectTiming.OnFlipSelf) continue;
    if (changeBattlePosition(state, game, card.id)) return true;
    memo.failed.add(`flip:${card.id}`); // p.ej. bloqueo de Thousand-Eyes
  }
  return false;
}

/** set_traps (ai.cpp:263-282): setea UNA trampa de la mano por tick. */
function aiSetTrapsStep(state: DuelState, game: Game, memo: AiTurnMemo): boolean {
  const p = playerOf(state, game);
  if (!p || p.st.length >= MAX_ST) return false;
  for (const card of p.hand) {
    if (memo.failed.has(`set:${card.id}`)) continue;
    const def = lookupCard(card.id);
    if (!def || !def.isTrap) continue; // las magias nunca se setean (ai.cpp:267-276)
    if (setSpellTrap(state, game, card.id)) return true;
    memo.failed.add(`set:${card.id}`); // p.ej. Chain Energy sin LP
  }
  return false;
}

/**
 * Trampas continuas (extensiÃ³n que pide la tarea; ai.cpp NUNCA llama
 * activate_continuous_trap): activa una seteada cuyo kind aÃºn no estÃ¡ activo.
 */
function aiContinuousTrapsStep(state: DuelState, game: Game, memo: AiTurnMemo): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  for (const card of p.st) {
    if (card.faceUp) continue; // ya activa
    if (card.setThisTurn) continue; // TrapJustSet (duel.cpp:650)
    if (!isContinuousTrap(card.id)) continue;
    const kind = continuousKind(card.id);
    if (kind === Continuous.None) continue;
    if (continuousActive(state, kind)) continue; // el kind ya estÃ¡ activo en cualquier lado
    if (memo.failed.has(`ct:${card.id}`)) continue;
    if (activateContinuousTrap(state, game, card.id)) return true;
    memo.failed.add(`ct:${card.id}`);
  }
  return false;
}

interface SpellDecision {
  activate: boolean;
  choice: number;
}

/**
 * PolÃ­tica de magias de mano (ai.cpp:298-470): ritual â†’ equip â†’ campo â†’
 * switch por id. `default` nunca activa (magias continuas y efectos
 * desconocidos quedan fuera, igual que en el reference).
 */
function aiSpellPolicy(state: DuelState, game: Game, cardId: number, level: number): SpellDecision {
  const p = playerOf(state, game);
  const opp = opponentOf(state, game);
  if (!p || !opp) return { activate: false, choice: 0 };
  const def = lookupCard(cardId);
  if (!def || !def.isSpell) return { activate: false, choice: 0 };
  const reqMet = () => requirementMet(state, game, effectTable.find(cardId)?.requirement);

  // Ritual: cuando el motor lo permite (ai.cpp:301 can_activate_effect).
  const ritual = findRitual(cardId);
  if (ritual) {
    const idx = p.hand.findIndex((c) => c.id === cardId);
    return { activate: planRitual(state, game, ritual, idx, 0).ok, choice: 0 };
  }
  // Equip: el MONSTRUO PROPIO que mÃ¡s gana; jamÃ¡s al rival (ai.cpp:302-316).
  const equip = findEquip(cardId);
  if (equip) {
    if (equip.atk + equip.def <= 0) return { activate: false, choice: 0 };
    let bestAtk = -1;
    let choice = 0;
    for (const code of equipTargets(state, game, cardId)) {
      if (code > 5) continue; // lado rival (ai.cpp:308)
      const host = p.field[code - 1];
      if (host && atkOf(host) > bestAtk) {
        bestAtk = atkOf(host);
        choice = code;
      }
    }
    return { activate: choice !== 0, choice };
  }
  // Magias de campo (ai.cpp:317-332): vale la pena si el terreno favorece
  // mÃ¡s a nuestros monstruos cara arriba que a los del rival, y no es ya el
  // nuestro. (El stub anterior cayÃ³ con T29 cuando terrain estaba sin portar.)
  if (isFieldSpell(cardId)) {
    let ours = 0;
    let theirs = 0;
    const terrainSum = (side: Player): number => {
      let sum = 0;
      for (const m of side.field) {
        if (!m.faceUp) continue;
        const md = getCardDef(m.id);
        if (!md) continue;
        const e = terrainEffect(cardId, md.typeCode, md.attribute, m.position === 'defense');
        sum += e.atk + e.def;
      }
      return sum;
    };
    ours = terrainSum(p);
    theirs = terrainSum(opp);
    const current = p.fieldZone?.id;
    return { activate: ours > theirs && current !== cardId, choice: 0 };
  }

  switch (cardId) {
    case kPotOfGreed:
      return { activate: true, choice: 0 }; // siempre (ai.cpp:335)
    case kRaigeki:
      return { activate: opp.field.length >= 1, choice: 0 };
    case kDarkHole: {
      // D13: 0x580940 case 100. No Exodia piece in hand (FUN_0057dad0()==0)
      // and Sangan 47 or Witch 573 on our field (FUN_005430d0(1,id)>=1).
      const exodiaInHand = p.hand.some((c) => c.id >= 16 && c.id <= 20);
      const selfDestroyer = p.field.some((c) => c.id === 47 || c.id === 573);
      return {
        activate: opp.field.length >= 1 && opp.field.length >= p.field.length &&
          !exodiaInHand && selfDestroyer,
        choice: 0,
      };
    }
    case kMonsterReborn:
      return { activate: p.grave.some(isMonsterId) && p.field.length < MAX_FIELD, choice: 0 };
    case kSwordsOfRevealingLight:
      return {
        // state 2 (facets:62): no re-activar mientras las Espadas del rival
        // siguen bloqueando ataques (FUN_00542f30(0,0x15b)==0 en el exe).
        activate: level >= kMinLevelSwords && opp.field.length >= 1 &&
          (state.attackLocks[opp.game] ?? 0) === 0 &&
          (p.field.length === 0 || aiMaxFieldAtk(p) < aiMaxFieldAtk(opp)),
        choice: 0,
      };
    case kHeavyStorm:
      return {
        activate: level >= kMinLevelHeavyStorm && opp.st.length >= kHeavyStormOppStMin && p.st.length === 0,
        choice: 0,
      };
    case kGracefulCharity:
      return { activate: p.hand.length <= kGracefulMaxHand, choice: 0 };
    case kHarpiesFeatherDuster:
      return {
        activate: level >= kMinLevelFeatherDuster && opp.st.length >= kFeatherDusterOppStMin,
        choice: 0,
      };
    case kTributeToTheDoomed:
      return {
        activate: opp.field.length >= 1 && p.hand.length >= 2 && aiMaxFieldAtk(opp) > aiMaxFieldAtk(p),
        choice: 0,
      };
    case kDeSpell:
      return { activate: opp.st.some((c) => isSpellId(c.id)) && reqMet(), choice: 0 };
    case kRemoveTrap:
      return { activate: opp.st.some((c) => c.faceUp && isTrapId(c.id)) && reqMet(), choice: 0 };
    case kFissure:
      return { activate: reqMet(), choice: 0 }; // gate = requirement del motor (ai.cpp:416)
    case kRedMedicine:
    case kGoblinsRemedy:
    case kDianKeto:
    case kBlueMedicine:
    case kSoulOfThePure: {
      // Techo = LP inicial (ai.cpp:428 usa 8000 = START_LP del android).
      const gain = cardId === kRedMedicine ? 500
        : cardId === kGoblinsRemedy ? 600
        : cardId === kBlueMedicine ? 400
        : cardId === kSoulOfThePure ? 800
        : 1000;
      return { activate: p.lp + gain <= START_LP, choice: 0 };
    }
    case kSparks:
    case kHinotama:
    case kFinalFlame:
    case kRaimei:
      return { activate: true, choice: 0 }; // daÃ±o gratis (ai.cpp:431-436)
    case kTremendousFire:
      return { activate: p.lp > 1500, choice: 0 };
    case kGiantTrunade:
      return { activate: opp.st.length >= 2 && p.st.length === 0, choice: 0 };
    case kChangeOfHeart:
      return {
        activate: reqMet() && aiMaxFieldAtk(opp) > aiMaxFieldAtk(p) + kChangeOfHeartMargin,
        choice: 0,
      };
    // Nunca (ai.cpp:455-470): cuestan monstruos propios / knowledge de mano.
    case kTwoProngedAttack:
    case kBackupSoldier:
    case kConfiscation:
    case kDelinquentDuo:
    case kCardDestruction:
    case kNoblemanOfCrossout:
    case kMysticalSpaceTyphoon:
    case kForcefulSentry:
      return { activate: false, choice: 0 };
    default:
      return { activate: false, choice: 0 }; // efecto desconocido (ai.cpp:467-469)
  }
}

/** activate_spells (ai.cpp:284-489): activa UNA magia rentable de la mano por tick. */
/**
 * Orden de prioridad de FUN_00580940 (REA, primera apariciÃ³n en el
 * pseudocÃ³digo): el original prueba las magias en ESTE orden, no en orden de
 * mano. Los ids fuera de la lista van al final (mismo orden relativo de mano).
 */
const AI_SPELL_PRIORITY: readonly number[] = [
  0x3f2, 0x410, 0x14f, 0x150, 0x3ff, 0x423, 0x403, 0x42c,
  0x3f0, 0x3c8, 0x4c5, 0x290, 0x413, 0x15b,
];
function aiSpellRank(id: number): number {
  const i = AI_SPELL_PRIORITY.indexOf(id);
  return i < 0 ? AI_SPELL_PRIORITY.length : i;
}

function aiActivateSpellsStep(state: DuelState, game: Game, memo: AiTurnMemo): boolean {
  const p = playerOf(state, game);
  if (!p) return false;
  const level = aiLevel(game);
  const ordered = p.hand.slice().sort((a, b) => aiSpellRank(a.id) - aiSpellRank(b.id));
  for (const card of ordered) {
    if (memo.failed.has(`spell:${card.id}`)) continue;
    const decision = aiSpellPolicy(state, game, card.id, level);
    if (!decision.activate) continue;
    if (activateHandSpell(state, game, card.id, decision.choice)) return true;
    memo.failed.add(`spell:${card.id}`); // rechazo del motor: no se repite
    break; // un rechazo corta el escaneo de este tick (ai.cpp:483)
  }
  return false;
}

/** fusion_summon (ai.cpp:499-543): una fusiÃ³n por pase, upgrade estricto, mayor ATK. */
function aiFusionStep(state: DuelState, game: Game, memo: AiTurnMemo): boolean {
  if (memo.fused) return false; // una por pase; la ventana la re-habilita (ai.hpp:104-106)
  const p = playerOf(state, game);
  if (!p) return false;
  const options = fusionOptions(state, game);
  if (options.length === 0) return false;
  let best = -1;
  let bestAtk = -1;
  for (let i = 0; i < options.length; i++) {
    const opt = options[i];
    const resultAtk = getCardProps(opt.result).atk;
    // Upgrade ESTRICTO: el resultado debe ser mÃ¡s fuerte que CADA material
    // (ai.cpp:524-530); entre los que pasan gana el mayor ATK y los empates
    // conservan el orden del Fusion Deck (sin RNG: determinista).
    let upgrade = true;
    for (const ref of opt.materials) {
      const mat = ref.fromField ? p.field[ref.index] : p.hand[ref.index];
      if (!mat || resultAtk <= atkOf(mat)) {
        upgrade = false;
        break;
      }
    }
    if (!upgrade) continue;
    if (best === -1 || resultAtk > bestAtk) {
      best = i;
      bestAtk = resultAtk;
    }
  }
  if (best === -1) return false;
  const chosen = options[best];
  if (memo.failed.has(`fusion:${chosen.result}`)) return false;
  if (fusionSummon(state, game, chosen.result, chosen.materials)) {
    memo.fused = true;
    return true;
  }
  memo.failed.add(`fusion:${chosen.result}`);
  return false;
}

/** summon_or_set_monster (ai.cpp:545-647): UNA invocaciÃ³n normal/set por turno. */
function aiSummonOrSetStep(state: DuelState, game: Game, memo: AiTurnMemo): boolean {
  if (memo.summoned) return false; // una por turno (ademÃ¡s garantiza normal_summoned_this_turn)
  const level = aiLevel(game);
  const p = playerOf(state, game);
  const opp = opponentOf(state, game);
  if (!p || !opp) return false;
  const bodies = p.field.length;
  const free = MAX_FIELD - bodies;
  const candidate = (c: CardInstance) => {
    const def = lookupCard(c.id);
    if (!def || def.isSpell || def.isTrap) return null;
    if (def.subtype === 'Ritual') return null; // solo su magia lo invoca (ai.cpp:566)
    if (SPIRIT_ATTRIBUTES[c.id] !== undefined || EXODIA_PIECES.has(c.id)) return null;
    if (memo.failed.has(`summon:${c.id}`)) return null;
    return def;
  };
  let chosen: CardInstance | null = null;
  if (level < kMinLevelSmartSelection) {
    // nivel <= 3: la PRIMERA jugable sin tributo; nunca tributa (ai.cpp:555-573).
    if (free > 0) {
      for (const c of p.hand) {
        const def = candidate(c);
        if (def && tributesFor(def.level) === 0) {
          chosen = c;
          break;
        }
      }
    }
  } else {
    // nivel >= 4: la de MAYOR ATK jugable; el empate se queda con la primera
    // de la mano (ai.cpp:596-598 usa RNG entre empatadas; acÃ¡ es determinista).
    let bestAtk = -1;
    for (const c of p.hand) {
      const def = candidate(c);
      if (!def) continue;
      const needed = tributesFor(def.level);
      const playable = needed === 0 ? free > 0 : bodies >= needed;
      if (!playable) continue;
      const atk = atkOf(c);
      if (atk > bestAtk) {
        bestAtk = atk;
        chosen = c;
      }
    }
  }
  if (!chosen) return false;
  const def = lookupCard(chosen.id)!;
  const needed = tributesFor(def.level);
  // Tributos: los cuerpos mÃ¡s dÃ©biles primero, empate por zona (ai.cpp:607-619).
  const zones: number[] = [];
  if (needed > 0) {
    const byAtk = p.field.map((c, i) => ({ i, atk: atkOf(c) }));
    byAtk.sort((a, b) => a.atk - b.atk || a.i - b.i);
    for (let k = 0; k < needed; k++) zones.push(byAtk[k].i);
  }
  // Cuerpo dÃ©bil (ATK <= 1000, sin tributo): set boca abajo en vez de summon
  // suicida (ai.cpp:621-639; T62: un empate tambiÃ©n setea).
  let setFaceDown = false;
  if (needed === 0 && atkOf(chosen) <= kWeakMonsterAtk) {
    if (level < kMinLevelSmartSelection) {
      setFaceDown = opp.field.length >= 1;
    } else {
      setFaceDown = opp.field.length >= 1 && aiMaxFieldAtk(opp) >= aiMaxFieldAtk(p);
    }
  }
  const ok = setFaceDown
    ? setMonster(state, game, chosen.id, zones)
    : normalSummon(state, game, chosen.id, 'attack', zones);
  if (!ok) {
    memo.failed.add(`summon:${chosen.id}`);
    return false;
  }
  memo.summoned = true;
  return true;
}

/** burn para rematar (ai.cpp:219-230): Cannon Soldier / Amazon Archer. */
function aiBurnStep(state: DuelState, game: Game, memo: AiTurnMemo): boolean {
  const p = playerOf(state, game);
  const opp = opponentOf(state, game);
  if (!p || !opp) return false;
  for (const card of p.field) {
    if (!card.faceUp) continue;
    const fx = effectTable.find(card.id);
    if (!fx || fx.timing !== EffectTiming.OnFieldIgnition) continue;
    const burn = card.id === kCannonSoldier ? 500 : card.id === kAmazonArcher ? 1200 : 0;
    if (burn <= 0 || opp.lp > burn) continue; // solo para rematar (ai.cpp:225)
    if (memo.failed.has(`burn:${card.id}`)) continue;
    if (activateMonsterEffect(state, game, card.id, 0)) return true;
    memo.failed.add(`burn:${card.id}`);
    return false; // un intento por tick (ai.cpp:228 rompe el loop)
  }
  return false;
}

/**
 * battle_phase (ai.cpp:649-716): UN ataque por tick; sin atacantes legales el
 * turno termina directo, sin Main2 (ai.cpp:192). El pre-check de
 * attackBlockedByContinuous lo pide la tarea (el loop de ai.cpp:657-714 no lo
 * tiene y re-elegirÃ­a un atacante bloqueado).
 */
function aiBattlePhase(state: DuelState, game: Game): void {
  const memo = aiMemo(state);
  const level = aiLevel(game);
  const p = playerOf(state, game);
  const opp = opponentOf(state, game);
  if (!p || !opp) {
    endTurn(state);
    return;
  }
  if ((state.attackLocks[game] ?? 0) > 0 || state.openingTurn) {
    endTurn(state); // pre-check de lock/turno de apertura (ai.cpp:656/683)
    return;
  }
  const seen = new Set<number>();
  for (const attacker of p.field) {
    if (seen.has(attacker.id)) continue;
    seen.add(attacker.id); // addressing por id: solo la primera copia
    if (!attacker.faceUp || attacker.position !== 'attack') continue;
    // Sin gate de summoningSick: ai.cpp:693-695 solo mira face/posiciÃ³n/attacked
    if (attacker.attacked) continue;
    if (memo.failed.has(`atk:${attacker.id}`)) continue;
    // El motor resuelve al PRIMERO cara arriba con ese id: hay que serlo.
    if (p.field.find((c) => c.id === attacker.id && c.faceUp) !== attacker) continue;
    if (attackBlockedByContinuous(state, game, attacker)) continue; // GravityBind etc.
    const ourAtk = atkOf(attacker);
    // Objetivos: solo la primera copia de cada id (asÃ­ el lookup por id del
    // motor resuelve la carta evaluada).
    const targets: CardInstance[] = [];
    const seenT = new Set<number>();
    for (const t of opp.field) {
      if (seenT.has(t.id)) continue;
      seenT.add(t.id);
      targets.push(t);
    }
    if (targets.length === 0) {
      if (attack(state, attacker.id)) return; // directo: lo toma cualquier nivel (ai.cpp:677-678)
      memo.failed.add(`atk:${attacker.id}`);
      continue;
    }
    // Favorable: ATK propio > stat real (def/boca abajo lee DEF PRE-vuelco,
    // ai.hpp:137-142); si no, el primer monstruo rival.
    let favorable: CardInstance | null = null;
    let first: CardInstance | null = null;
    for (const t of targets) {
      if (!first) first = t;
      if (!favorable) {
        const realStat = (!t.faceUp || t.position === 'defense') ? defOf(t) : atkOf(t);
        if (ourAtk > realStat) favorable = t;
      }
    }
    let shouldAttack: boolean;
    if (level <= kMaxLevelAggressiveBattle) {
      shouldAttack = true; // agresiÃ³n tonta (ai.cpp:694-695)
    } else if (level >= kMinLevelCautiousBattle) {
      shouldAttack = favorable !== null; // prudente (ai.cpp:696-697)
    } else {
      shouldAttack = favorable !== null ||
        p.field.length >= opp.field.length + kDominationMargin; // 4..6 (ai.cpp:699-700)
    }
    if (!shouldAttack) continue; // declinado: se prueba el siguiente (ai.cpp:702-705)
    const targetId = (favorable ?? first)!.id;
    if (attack(state, attacker.id, targetId)) return;
    memo.failed.add(`atk:${attacker.id}`); // rechazo del motor: no se repite
  }
  endTurn(state); // sin atacantes: fin de turno, nunca Main2 (ai.cpp:192)
}

/**
 * respond_window (ai.cpp:718-881): responde la ventana ABIERTA como su
 * DUEÃ‘O (con el nivel del dueÃ±o). Exactamente una activaciÃ³n o un cierre.
 */
function aiRespondWindow(state: DuelState, owner: Game): void {
  const w = state.window;
  if (!w) return;
  const p = playerOf(state, owner);
  if (!p) {
    resolveTriggerWindow(state);
    return;
  }
  const level = aiLevel(owner);
  // Self-triggers (Sangan/Witch/espÃ­ritus): SIEMPRE se activan, en todo
  // nivel (ai.cpp:739-748); choice 0 = auto (duel.cpp:2893-2905).
  if (w.kind === 'self') {
    if (!activateSelfTrigger(state, owner, 0)) resolveTriggerWindow(state);
    return;
  }
  // Flip por batalla: el original responde con el default (rival mÃ¡s fuerte).
  if (w.kind === 'flip') {
    if (!chooseFlipTarget(state, 0)) resolveTriggerWindow(state);
    return;
  }
  // Nivel <= 2: ventanas tontas â€” siempre declinar (ai.cpp:761).
  if (level <= kMaxLevelDumbWindows) {
    resolveTriggerWindow(state);
    return;
  }
  let chosen: number | null = null;
  let choice = 0;
  for (const id of pendingTriggers(state)) {
    const card = p.st.find((c) => c.id === id);
    if (!card || card.faceUp || card.setThisTurn) continue; // TrapJustSet (ai.cpp:764)
    let gate = false;
    if (w.kind === 'summon') {
      // OnSummon: el original responde siempre que el PRE del motor pase
      // (ATK >= 1000, duel.cpp:999), sin exigir "sin cuerpo propio".
      // El gate de 1500/ai.cpp:766 era una heurÃ­stica del port, no del exe.
      const summonedAtk = getCardProps(w.cardId).atk;
      gate = summonedAtk >= kTrapHoleMinAtk;
    } else if (w.kind === 'trap') {
      // Contra-trampa anidada: Seven Tools 1030 responde si LP > 1000
      // (REA 0x553520: pending type TRAP + responder LP > 1000).
      if (id === 1030 && p.lp > 1000) gate = true;
    } else if (w.kind === 'spell') {
      // Contra-magia: siempre responder con Magic Jammer (original 0x57fb00
      // Dark Hole->0x3fb, Raigeki->0x3fe). El gate de mano ya pasÃ³ en
      // canCounterSpell; choice = 1 + zona del no-hechizo a descartar.
      if (id === kMagicJammer) {
        gate = true;
        const z = p.hand.findIndex((c) => { const d = lookupCard(c.id); return !d || !d.isSpell; });
        choice = z + 1; // 0 = por defecto, 1+zona = descarte elegido
      }
    } else {
      // OnAttackDeclared: gate POR CARTA (ai.cpp:773-854).
      const attackerP = playerOf(state, w.player);
      const attacker = attackerP?.field.find((c) => c.id === w.cardId && c.faceUp);
      const attackerAtk = attacker ? atkOf(attacker) : getCardProps(w.cardId).atk;
      if (id === kRingOfDestruction) {
        // Sacrifica nuestro mÃ¡s fuerte: solo con cuerpo propio y si el
        // intercambio conviene (ai.cpp:774-790).
        const ourStrongest = aiMaxFieldAtk(p);
        gate = ourStrongest > 0 && (ourStrongest <= kRingWeakOwnAtk || attackerAtk > ourStrongest);
      } else if (id === kTwoProngedAttack) {
        // D13 (0x57f090 case 0x3ed): own best is the max of ATK/DEF over
        // our five monster zones; fire when a FACE-UP rival monster has
        // ATK strictly above it. The engine requirement already demands
        // two own monsters and one rival body.
        const ownBest = p.field.reduce(
          (best, c) => Math.max(best, atkOf(c), defOf(c)), 0);
        const rival = opponentOf(state, owner);
        gate = rival !== undefined && rival.field.some(
          (c: CardInstance) => c.faceUp && atkOf(c) > ownBest);
      } else if (id === kSpellbindingCircle) {
        // D13: 0x57f090 case 0x15c. Fire when the attacker's ATK equals the
        // rival side's strongest ATK (FUN_0057d6f0(0,-1,1,0)) or the AI
        // already controls an active Spellbinding Circle (FUN_00542f30).
        const rivalSide = opponentOf(state, owner);
        const rivalBest = rivalSide?.field.reduce(
          (best: number, c: CardInstance) => Math.max(best, atkOf(c)), 0) ?? 0;
        const ownActive = p.st.some(
          (c: CardInstance) => c.id === kSpellbindingCircle && c.faceUp);
        gate = (attackerAtk > 0 && attackerAtk === rivalBest) || ownActive;
      } else if (id === kReinforcements || id === kCastleWalls) {
        // Solo si el objetivo ES nuestro y el +500 voltea la batalla
        // (lead en [0, 500)), ai.cpp:793-812.
        if (w.targetId !== undefined) {
          const tIdx = p.field.findIndex((c) => c.id === w.targetId);
          if (tIdx >= 0) {
            const target = p.field[tIdx];
            const defending = !target.faceUp || target.position === 'defense';
            const wantsAtk = id === kReinforcements;
            if (wantsAtk !== defending) {
              const stat = wantsAtk ? atkOf(target) : defOf(target);
              const lead = attackerAtk - stat;
              gate = lead >= 0 && lead < 500;
              if (gate) choice = 1 + tIdx; // choice = 1 + zona (duel.cpp:2765-2771)
            }
          }
        }
      } else if (id === kMagicCylinder) {
        // Nivel >= 4 y el ataque es AMENAZANTE (ai.cpp:813-841).
        if (level >= kMinLevelCylinder) {
          if (w.targetId === undefined) {
            gate = attackerAtk >= kCylinderMinDirectAtk;
          } else {
            const target = p.field.find((c) => c.id === w.targetId);
            if (target) {
              const realStat = (!target.faceUp || target.position === 'defense') ? defOf(target) : atkOf(target);
              gate = attackerAtk > realStat;
            }
          }
        }
      } else {
        // D13: 0x57f090 case 0x420 (Mirror Force 1056 / Waboku 1055).
        // Decoded inner OR over the ATTACKING side: its zone stat >= 8000,
        // OR the other side has no monsters while this side has >= 2,
        // OR this side's ATK sum >= 8000, OR (sum < 8000 and the rival's
        // sum is not greater). No 1499 threshold â€” that is case 0x3c0.
        if (w.player === undefined || attackerP === undefined) {
          gate = false;
        } else {
          const side = w.player;
          const other = opponentOf(state, side);
          const striker = attackerP.field.find((c) => c.id === w.cardId);
          const strikerAtk = striker ? atkOf(striker) : 0;
          const selfSum = attackerP.field.reduce((s, c) => s + atkOf(c), 0);
          const oppSum = other ? other.field.reduce((s, c) => s + atkOf(c), 0) : 0;
          const selfCount = attackerP.field.length;
          const oppCount = other?.field.length ?? 0;
          gate = strikerAtk >= kInitialLpGate ||
                 (oppCount === 0 && selfCount > 1) ||
                 selfSum >= kInitialLpGate ||
                 (selfSum < kInitialLpGate && oppSum <= selfSum);
        }
        void kMirrorForceMinAtk; // legacy heuristic retired here
      }
    }
    if (gate) {
      chosen = id; // primera candidata cuyo gate pasa (ai.cpp:857-860)
      break;
    }
  }
  if (chosen !== null && activateSetTrap(state, owner, chosen, choice)) return;
  // Sin gate, o rechazo del motor: cierre defensivo (ai.cpp:872-878).
  resolveTriggerWindow(state);
}
