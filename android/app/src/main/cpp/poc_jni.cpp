// JNI bridge for the Power of Chaos Android app (spec S6/T6a).
//
// Surface: Java_com_reaprojects_poc_engine_NativeEngine_* (Kotlin side:
// com.reaprojects.poc.engine.NativeEngine, plus the scaffold-level
// nativeVersion kept for MainActivity). All engine entry points return
// opaque jlong handles; 0 means failure. Handles are validated against a
// global registry map (never dereferenced blindly).
//
// -------- stateJson(handle) -> String : full UI snapshot schema --------
// {
//  "phase":"draw"|"standby"|"main1"|"battle"|"main2"|"end",
//  "current":0|1,                      // seat to act
//  "over":bool, "winner":-1|0|1,       // -1 while the duel runs
//  "lp":[p0,p1], "deck":[n,n], "fusion":[n,n],  // S19.7: Fusion Deck sizes,
//                                              // never part of "deck"
//  "fusion_ids":[[ids...],[ids...]],   // S21.2: the Fusion Deck CONTENTS, so
//                                      // the fusion chooser can name the
//                                      // results; the rival's row is empty
//                                      // under stateJsonForSeat's masking
//  "hand":[[ids...],[ids...]],         // row 0 = human player
//  "mon":[[{"id","pos":"atk"|"def","down":bool,"attacked":bool,
//           "changed":bool,"summoned":bool,"special":bool}|null x5],  // null = empty zone;
//                                              row 0 = player; "special" =
//                                              T52: the instance was
//                                              special-summoned by an effect
//   [...]],
//  "st":[[{"id","down":bool}|null x5],[...]],   // spell/trap rows
//  "field":[own_id, rival_id]                   // field zone cards, 0 = empty
//  "gy":[[ids...],[ids...]],
//  "window":{"open":bool,"owner":-1|0|1,
//            "kind":"none"|"summon"|"attack"|"self","card":id|0,
//            "zones":[candidate zones of the window owner's s/t row]},
//            // "self" = T120 destroyed-card trigger; "card" names it
//  "activations":[{"seq":n,"side":0|1,"id":n,          // T74: resolved
//                   "kind":"spell"|"trap"|"flip"|"self", // activations,
//                   "zone":-1..4}],                      // oldest first,
//                                                        // last 32 kept
//  "control_changes":[{"seq":n,"from":0|1,"to":0|1,"id":n}],  // T123: a
//                                                  // monster changed side
//  "can_act":{"summon","set_monster","set_st","activate_spell",
//             "enter_battle","attack","change_pos","end_turn",
//             "attack_locked"}                        // every attack is
//             // refused this turn: Swords/continuous attack lock or the
//             // opener's first turn; the popup greys "Atacar" for it
// }
// can_act is computed for seat 0 (the human) while it is their turn with
// no trigger window open. change_pos is ALSO true for a face-down monster
// that may be FLIP-summoned (not set this turn, not yet changed this turn
// - T4b-3; the engine stays the authority on rejection). Face-down cards
// carry real ids/stats (local single-player data); the UI must not
// display hidden values.
//
// -------- stateJsonForSeat(handle, seat) -> String (LAN, S18/T55) ------
// Same schema rendered from `seat`'s point of view, for a NETWORK peer:
//  - `hand`/`mon`/`st`/`gy`/`lp`/`deck` row 0 is `seat`, row 1 the rival;
//  - `current`, `winner` and `window.owner` are remapped to that view
//    (-1 stays -1);
//  - `can_act` is computed for `seat` (so the peer's client gates its own
//    buttons with the real engine legality);
//  - the RIVAL's hidden identities are MASKED (hand ids and face-down
//    card ids read 0) because those bytes cross the network: counts and
//    face-down flags are public, identities are not. The local
//    single-player view keeps real ids (stateJson above).
// seat must be 0 or 1; any other value returns "{}".
//
// -------- createPvpDuel(seat0Ids, seat1Ids, seed, startingPlayer) ------
// LAN duel (S18): both decks arrive as card-id lists (validated in the
// lobby) and NEITHER seat carries an AI - the native handle has no
// automation, so aiRunTurn/aiRespondWindow/aiStep are no-ops on it. The
// engine's current_player() drives whose action is legal, exactly like
// the single-player duel.
//
// -------- action(handle, kind, a, b) -> int (ActionError ordinal) ------
// kind             a                    b
// "summon"         hand index           bitfield of own tribute zones (bits 0..4)
// "set_monster"    hand index           bitfield of own tribute zones
// "set_st"         hand index           -
// "activate_spell" hand index           -
// "enter_battle"   -                    -
// "enter_main2"    -                    -   (T4b-3: Battle -> Main Phase 2)
// "attack"         own monster zone     target zone, -1 = direct attack
// "change_pos"     own monster zone     -   (T4b-3: a face-down target is
//                                           FLIP-summoned when legal)
// "activate_trap"  window owner's s/t zone  choice (Reinforcements/Castle Walls/Two-Pronged picks)
// "activate_self"  -                    -    (T120: OnDestroyedSelf window)
// "flip_target"    choice               -    (OnFlipSelf window; see Duel::choose_flip_target)
// "activate_set"   own s/t zone         -    (Duel::activate_continuous_trap)
// "activate_monster" own monster zone   choice (Duel::activate_monster_effect)
// "resolve_window" -                    -
// "end_turn"       -                    -
// Returns 0 (ActionErrors::None) on success, the ActionError ordinal
// otherwise (core/include/poc/duel/duel.hpp).
//
// -------- fusionOptions(handle) -> int[] (S21.2/S21.5) -----------------
// Every fusion the CURRENT player can perform right now, packed as fixed
// 8-int records:
//   [result id, material count, src0, index0, src1, index1, src2, index2]
// where `src` is 0 for a HAND material (index = hand slot) and 1 for a FIELD
// material (index = monster zone 0..4). The engine owns the recipe table, so
// the UI never carries a copy of it. Empty when nothing is legal (wrong
// phase, no Polymerization, no matching hand/field material, no zone for the
// result, empty Fusion Deck).
//
// -------- fusionSummon(handle, resultId, materialRefs) -> int -----------
// Performs the Polymerization special summon. `materialRefs` is a flat
// [src0, index0, src1, index1, ...] array with the same 0/1 source codes as
// fusionOptions; the result must be in the Fusion Deck and the refs must be
// the recipe's physical cards (hand and/or the current player's monster
// row). Returns the ActionError ordinal (0 = None). Both calls re-validate
// on the native side; fusionOptions is only a hint.
//
// -------- parseYdc(byte[]) -> byte[] (packed) --------------------------
// u16 LE main-count + main ids (u16 LE) + u16 LE fusion-count + fusion
// ids. Empty output array = parse failure.
//
// -------- setCatalog(int[] ids, int[] props) ---------------------------
// Installs the global id -> CardProps map used by createDuel. props[i] is
// the raw u32 property word (attribute@29..31 | level@25..28 | type@20..24
// | sub-type@18..19 | ATK/10@9..17 | DEF/10@0..8) pre-encoded in Kotlin
// from catalog.json (PackRepository.encodePropWord).
//
// -------- createDuelFromIds(int[] ids, int[] fusionIds, byte[] aiDeckYdc, ...) -> long ---
// Same duel creation as createDuel but with the PLAYER deck given as a
// card-id list (the saved deck path): the ids are packed into the
// synthetic .ydc encoding parse_ydc accepts (byte0=0x01 version + 7 zero
// header bytes + exactly three length-prefixed u16-LE blocks: main =
// player ids, fusion = the player's Fusion Deck ids (S19.7), extra empty)
// and run through the SAME internal creation path. The AI deck stays a
// RAW .ydc image.
//
// Both createDuel* take a trailing `startingPlayer` (T11b/S11.6): the
// rock-paper-scissors winner decides who opens the duel - 0 (default) =
// seat 0 (the human) starts, 1 = seat 1 (the AI) starts. The core
// normalizes any other value to seat 0; the first-turn skip-draw applies
// to whoever starts.
//
// -------- drawRewards(pools, gameOrdinal, count, seed, fullDeck) -------
// fullDeck is the original Joey "Full Deck" option; it forwards to
// core draw_rewards(..., full_deck): false draws from the per-game pool
// (ids whose mask carries the game bit), true widens the draw to the
// union of ALL games' ids in the pool data (S10 documented assumption).
//
// -------- aiStep(handle) -> int : ONE atomic demo step (T9a/S9) -------
// Both seats carry a persistent DuelAI in the handle (constructed by
// createDuel* with the SAME aiLevel for both seats - the demo harness
// plays a mirror match; the interactive human seat never consults the
// seat-0 AI, whose seed differs only to diversify tie-breaking). One
// call performs EXACTLY one of:
//   - if a trigger window is open: respond_window on the OWNING seat's
//     AI (the window is closed when the call returns), else
//   - one run_turn attempt on the CURRENT seat's AI (re-entrant after
//     an interrupted window, like aiRunTurn).
// Contract (mirrored in Kotlin EngineBridge.aiStep):
//    1  = one step performed
//    0  = the duel is already over (nothing done) or the handle is
//         unknown/invalid
//   <0  = negated AI error-count delta (-e = e errors this step)
// Terminates per call; no sleeps, no internal looping.
//
// -------- aiSteps(handle, maxSteps) -> int : batched aiStep -----------
// Performs up to maxSteps atomic steps, stopping early at duel end.
// Returns the count of successful steps performed (0..maxSteps); a
// negative return means an AI error occurred and is the negated error
// count delta of the failing step (steps before the error are not
// reported - use aiStep when the exact failing step matters).

#include <jni.h>

#include <array>
#include <cstdint>
#include <memory>
#include <mutex>
#include <random>
#include <string>
#include <unordered_map>
#include <vector>

#include "poc/duel.hpp"
#include "poc/duel/ai.hpp"
#include "poc/duel/cards.hpp"
#include "poc/duel/collection.hpp"
#include "poc/duel/duel.hpp"
#include "poc/duel/effects.hpp"
#include "poc/duel/spirits.hpp"
#include "poc/duel/ydc.hpp"

namespace {

using poc::duel::ActionError;
using poc::duel::AIConfig;
using poc::duel::CardInstance;
using poc::duel::CardPool;
using poc::duel::CardProps;
using poc::duel::Collection;
using poc::duel::Duel;
using poc::duel::DuelAI;
using poc::duel::DuelConfig;
using poc::duel::EffectTable;
using poc::duel::FusionTable;
using poc::duel::Game;
using poc::duel::ParsedDeck;
using poc::duel::Phase;
using poc::duel::PlayerState;
using poc::duel::Position;

// ------------------------------------------------------------- globals

std::mutex g_lock;

// Global id -> CardProps catalog installed by setCatalog; used by
// createDuel to fill CardInstance::props for arbitrary deck ids.
std::unordered_map<std::uint16_t, CardProps> g_catalog;

// Owned per-duel bundle: the EffectTable must outlive the Duel, and
// both seats ride along with a persistent AI so the demo harness
// (aiStep, T9a/S9) can drive a complete AI-vs-AI duel; the interactive
// path keeps using the seat-1 AI only (aiRunTurn/aiRespondWindow).
struct DuelHandle {
    std::shared_ptr<EffectTable> effects;
    // S21.2: the fusion recipes (the Duel keeps a non-owning pointer, so
    // this must outlive it - same contract as `effects`).
    std::shared_ptr<FusionTable> fusion;
    std::unique_ptr<Duel> duel;
    std::array<std::unique_ptr<DuelAI>, 2> ais;  // index = seat 0|1
};

std::unordered_map<jlong, std::unique_ptr<DuelHandle>> g_duels;
std::unordered_map<jlong, std::unique_ptr<CardPool>> g_pools;
std::unordered_map<jlong, std::unique_ptr<Collection>> g_collections;
jlong g_next_handle = 1;

template <typename Map, typename Value>
jlong store(Map &map, Value value) {
    std::lock_guard<std::mutex> guard(g_lock);
    const jlong handle = g_next_handle++;
    map.emplace(handle, std::move(value));
    return handle;
}

// --------------------------------------------------------- small utils

std::vector<std::uint8_t> to_bytes(JNIEnv *env, jbyteArray array) {
    std::vector<std::uint8_t> out;
    if (array == nullptr) return out;
    const jsize len = env->GetArrayLength(array);
    out.resize(static_cast<std::size_t>(len));
    if (len > 0) {
        env->GetByteArrayRegion(array, 0, len, reinterpret_cast<jbyte *>(out.data()));
    }
    return out;
}

const char *phase_name(Phase phase) {
    switch (phase) {
        case Phase::Draw: return "draw";
        case Phase::Standby: return "standby";
        case Phase::Main1: return "main1";
        case Phase::Battle: return "battle";
        case Phase::Main2: return "main2";
        case Phase::End: return "end";
    }
    return "unknown";
}

// Era-2003 tribute requirements (mirror of the Duel rules).
int tributes_for(int level) {
    return level <= 4 ? 0 : (level <= 6 ? 1 : 2);
}

int count_monsters(const PlayerState &state) {
    int count = 0;
    for (const auto &slot : state.monster_zones) {
        if (slot.has_value()) ++count;
    }
    return count;
}

bool free_monster_zone(const PlayerState &state) {
    return count_monsters(state) < 5;
}

bool free_st_zone(const PlayerState &state) {
    for (const auto &slot : state.spell_trap_zones) {
        if (!slot.has_value()) return true;
    }
    return false;
}

// Per-seat legality flags mirroring the Duel checks; the engine stays the
// authority and a mismatch surfaces as a toast, never a crash. `seat` is
// the VIEWER (0 = local single player, 1 = the LAN peer's view).
struct CanAct {
    bool summon = false;
    bool set_monster = false;
    bool set_st = false;
    bool activate_spell = false;
    bool enter_battle = false;
    bool attack = false;
    bool change_pos = false;
    bool end_turn = false;
    bool attack_locked = false;
};

CanAct compute_can_act(const Duel &duel, int seat) {
    CanAct out;
    if (duel.over() || duel.trigger_window_open() || duel.current_player() != seat) {
        return out;
    }
    const Phase phase = duel.phase();
    const bool main_phase = phase == Phase::Main1 || phase == Phase::Main2;
    const PlayerState &me = duel.player(seat);

    bool feasible_monster = false;
    bool hand_st = false;
    bool hand_spell = false;
    for (const CardInstance &card : me.hand) {
        if (card.props.is_monster()) {
            if (card.props.sub_type == poc::duel::SubType::Ritual) continue;  // ritual spell only
            if (poc::duel::find_spirit(card.id) != nullptr) {
                hand_spell = true;  // activated from the hand, never normal summoned
                continue;
            }
            int needed = tributes_for(card.props.level);
            if (card.id == 1350 && count_monsters(duel.player(1 - seat)) >= count_monsters(me) + 2) needed = 0;
            const bool feasible =
                needed == 0 ? free_monster_zone(me) : count_monsters(me) >= needed;
            if (feasible) feasible_monster = true;
        } else if (card.props.is_spell()) {
            hand_spell = true;
        } else {
            hand_st = true;  // settable spell/trap
        }
    }

    bool has_face_up_attacker = false;
    bool has_changeable = false;
    for (const auto &slot : me.monster_zones) {
        if (!slot.has_value()) continue;
        if (slot->face_down) {
            // T4b-3: a face-down monster is FLIP-summonable through
            // change_pos iff it was not set this turn (era rule) and has
            // not been flipped/changed this turn. This mirrors the engine
            // gates only to enable the button; the engine stays the
            // authority and any mismatch surfaces as a toast.
            if (!slot->set_this_turn && !slot->position_changed_this_turn) {
                has_changeable = true;
            }
            continue;
        }
        if (slot->position == Position::Attack && !slot->attacked_this_turn) {
            has_face_up_attacker = true;
        }
        if (!slot->summoned_this_turn && !slot->position_changed_this_turn) {
            has_changeable = true;
        }
    }

    out.summon = main_phase && !me.normal_summoned_this_turn && feasible_monster;
    out.set_monster = out.summon;
    out.set_st = main_phase && hand_st && free_st_zone(me);
    out.activate_spell = main_phase && hand_spell;
    out.enter_battle = phase == Phase::Main1;
    out.attack = phase == Phase::Battle && has_face_up_attacker;
    // The two gates of Duel::attack that are TURN-global, not per monster:
    // the Swords-style attack lock and the opener's first turn. The UI must
    // not offer an attack the engine answers with AttackLocked.
    out.attack_locked = duel.attack_locked_turns(seat) > 0 || duel.opening_turn();
    out.change_pos = main_phase && has_changeable;
    out.end_turn = main_phase || phase == Phase::Battle;
    return out;
}

std::vector<CardInstance> deck_from_ids(
    const std::unordered_map<std::uint16_t, CardProps> &catalog,
    const std::vector<std::uint16_t> &ids) {
    std::vector<CardInstance> deck;
    deck.reserve(ids.size());
    for (std::uint16_t id : ids) {
        CardInstance card;
        card.id = id;
        const auto it = catalog.find(id);
        card.props = it != catalog.end() ? it->second : CardProps{};
        deck.push_back(card);
    }
    return deck;
}

void append_u16_le(std::vector<std::uint8_t> &out, std::uint16_t value) {
    out.push_back(static_cast<std::uint8_t>(value & 0xFF));
    out.push_back(static_cast<std::uint8_t>((value >> 8) & 0xFF));
}

// Shared duel creation path for createDuel (raw .ydc decks) and
// createDuelFromIds (synthetic player deck packed from ids): parses both
// deck images, builds the Duel + seat-1 AI and starts it. Returns 0 on
// any parse/construction failure.
jlong start_duel(const std::vector<std::uint8_t> &player_raw,
                 const std::vector<std::uint8_t> &ai_raw, jint ai_level,
                 jlong seed, jint starting_player, bool shuffle) {
    try {
        const ParsedDeck player_parsed =
            poc::duel::parse_ydc(player_raw.data(), player_raw.size());
        const ParsedDeck ai_parsed = poc::duel::parse_ydc(ai_raw.data(), ai_raw.size());

        std::unordered_map<std::uint16_t, CardProps> catalog_copy;
        {
            std::lock_guard<std::mutex> catalog_guard(g_lock);
            catalog_copy = g_catalog;
        }
        auto handle = std::make_unique<DuelHandle>();
        handle->effects = std::make_shared<EffectTable>(EffectTable::builtin());
        handle->fusion = std::make_shared<FusionTable>(FusionTable::builtin());
        DuelConfig config;
        // S21.3: shuffle is ON for every real duel; the `no_shuffle` debug
        // extra turns it off so a verification run gets a DETERMINISTIC
        // opening hand (the first five deck ids), which is the only way to
        // prove a fusion on a device without waiting for a lucky draw.
        config.shuffle_decks = shuffle;
        // T11b/S11.6: RPS winner decides who opens; the core normalizes
        // anything other than 1 to seat 0.
        config.starting_player = static_cast<int>(starting_player);
        // Hane-Hane / Man-Eater Bug: the flip owner picks the target.
        config.choose_flip_targets = true;
        handle->duel = std::make_unique<Duel>(
            deck_from_ids(catalog_copy, player_parsed.main_ids),
            deck_from_ids(catalog_copy, ai_parsed.main_ids),
            config, static_cast<std::uint32_t>(seed), handle->effects.get());
        // S21.2: the recipes are engine data, not deck data.
        handle->duel->set_fusion_table(handle->fusion.get());
        // S19.7: the Fusion Deck is separate from the main deck - it rides
        // in the .ydc as block 1 and never counts toward 40..60. Its cards
        // carry CATALOG props (S21.2): the fused monster enters the field as
        // one of them, so ids alone would summon a 0/0 body.
        handle->duel->set_fusion_deck(0, deck_from_ids(catalog_copy, player_parsed.fusion_ids));
        handle->duel->set_fusion_deck(1, deck_from_ids(catalog_copy, ai_parsed.fusion_ids));
        AIConfig ai_config;
        ai_config.level = static_cast<int>(ai_level);
        ai_config.seed = static_cast<std::uint32_t>(seed) ^ 0x9E3779B9u;
        handle->ais[1] = std::make_unique<DuelAI>(1, ai_config);
        // Demo harness (T9a/S9): seat 0 also gets a persistent AI so
        // aiStep can play a complete duel with BOTH seats automated.
        // Same level for both seats (a mirror match - documented); only
        // the tie-breaking seed differs between the seats.
        AIConfig seat0_config = ai_config;
        seat0_config.seed = static_cast<std::uint32_t>(seed) ^ 0x85EBCA6Bu;
        handle->ais[0] = std::make_unique<DuelAI>(0, seat0_config);
        handle->duel->start();
        return store(g_duels, std::move(handle));
    } catch (...) {
        return 0;
    }
}

// One atomic demo step (T9a/S9), called with g_lock held: exactly one
// window response or one turn attempt. Contract (also on the export
// and in Kotlin EngineBridge.aiStep): 1 = one step performed, 0 = duel
// already over, <0 = negated AI error-count delta (-e = e errors).
jint ai_step_locked(DuelHandle &bundle) {
    Duel &duel = *bundle.duel;
    if (duel.over()) return 0;
    jint before = 0;
    jint after = 0;
    const auto window = duel.trigger_window();
    if (window.has_value()) {
        const int owner = window->owner;
        if (owner < 0 || owner > 1) return -1;  // corrupt window: report, never index OOB
        DuelAI *ai_ptr = bundle.ais[static_cast<std::size_t>(owner)].get();
        if (ai_ptr == nullptr) return 0;  // PvP handle: no automation at all
        DuelAI &ai = *ai_ptr;
        before = ai.errors();
        ai.respond_window(duel);
        after = ai.errors();
    } else {
        const int seat = duel.current_player();
        if (seat < 0 || seat > 1) return -1;
        DuelAI *ai_ptr = bundle.ais[static_cast<std::size_t>(seat)].get();
        if (ai_ptr == nullptr) return 0;  // PvP handle: no automation at all
        DuelAI &ai = *ai_ptr;
        before = ai.errors();
        ai.run_turn(duel);
        after = ai.errors();
    }
    const jint delta = after - before;
    return delta == 0 ? 1 : -delta;
}

}  // namespace

// ====================================================== JNI exports ===

extern "C" JNIEXPORT jstring JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_nativeVersion(JNIEnv *env, jobject /* this */) {
    return env->NewStringUTF(poc::duel::engine_version());
}

extern "C" JNIEXPORT void JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_setCatalog(JNIEnv *env, jobject /* this */,
                                                        jintArray ids, jintArray props) {
    if (ids == nullptr || props == nullptr) return;
    const jsize count = env->GetArrayLength(ids);
    if (count != env->GetArrayLength(props) || count <= 0) return;
    std::vector<jint> id_buf(static_cast<std::size_t>(count));
    std::vector<jint> prop_buf(static_cast<std::size_t>(count));
    env->GetIntArrayRegion(ids, 0, count, id_buf.data());
    env->GetIntArrayRegion(props, 0, count, prop_buf.data());
    std::lock_guard<std::mutex> guard(g_lock);
    for (jsize i = 0; i < count; ++i) {
        if (id_buf[i] < 0 || id_buf[i] > 0xFFFF) continue;
        g_catalog[static_cast<std::uint16_t>(id_buf[i])] =
            CardProps::decode(static_cast<std::uint32_t>(prop_buf[i]));
    }
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_createDuel(JNIEnv *env, jobject /* this */,
                                                        jbyteArray player_deck,
                                                        jbyteArray ai_deck, jint ai_level,
                                                        jlong seed,
                                                        jint starting_player) {
    return start_duel(to_bytes(env, player_deck), to_bytes(env, ai_deck), ai_level, seed,
                      starting_player, /*shuffle=*/true);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_createDuelFromIds(JNIEnv *env, jobject /* this */,
                                                               jintArray player_ids,
                                                               jintArray player_fusion_ids,
                                                               jbyteArray ai_deck,
                                                               jint ai_level, jlong seed,
                                                               jint starting_player,
                                                               jboolean shuffle) {
    if (player_ids == nullptr) return 0;
    const jsize count = env->GetArrayLength(player_ids);
    if (count <= 0) return 0;
    std::vector<jint> ids(static_cast<std::size_t>(count));
    env->GetIntArrayRegion(player_ids, 0, count, ids.data());

    // S19.7: the player's Fusion Deck (block 1). A null array means none.
    std::vector<jint> fusion_ids;
    if (player_fusion_ids != nullptr) {
        const jsize fusion_count = env->GetArrayLength(player_fusion_ids);
        if (fusion_count > 0) {
            fusion_ids.resize(static_cast<std::size_t>(fusion_count));
            env->GetIntArrayRegion(player_fusion_ids, 0, fusion_count, fusion_ids.data());
        }
    }

    // Synthetic .ydc the parser accepts (ydc.hpp / PackRepository.ydcBytes):
    // version byte 1, 7 unknown header bytes as zero, then exactly three
    // length-prefixed u16-LE blocks ending at EOF.
    std::vector<std::uint8_t> synthetic;
    synthetic.reserve(18 + 2 * (static_cast<std::size_t>(count) + fusion_ids.size()));
    synthetic.push_back(0x01);
    synthetic.resize(8, 0);
    append_u16_le(synthetic, static_cast<std::uint16_t>(count));  // main block
    for (jint id : ids) {
        if (id < 0 || id > 0xFFFF) return 0;
        append_u16_le(synthetic, static_cast<std::uint16_t>(id));
    }
    append_u16_le(synthetic, static_cast<std::uint16_t>(fusion_ids.size()));  // fusion block
    for (jint id : fusion_ids) {
        if (id < 0 || id > 0xFFFF) return 0;
        append_u16_le(synthetic, static_cast<std::uint16_t>(id));
    }
    append_u16_le(synthetic, 0);  // extra block (empty)
    return start_duel(
        synthetic, to_bytes(env, ai_deck), ai_level, seed, starting_player,
        shuffle == JNI_TRUE);
}

// LAN duel (S18/T55): both seats are human and both decks arrive as
// validated id lists. No AI is constructed, so aiStep/aiRunTurn/
// aiRespondWindow answer 0 on this handle (guarded in their exports).
extern "C" JNIEXPORT jlong JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_createPvpDuel(JNIEnv *env, jobject /* this */,
                                                           jintArray seat0_ids,
                                                           jintArray seat1_ids, jlong seed,
                                                           jint starting_player) {
    if (seat0_ids == nullptr || seat1_ids == nullptr) return 0;
    const jsize count0 = env->GetArrayLength(seat0_ids);
    const jsize count1 = env->GetArrayLength(seat1_ids);
    if (count0 <= 0 || count1 <= 0) return 0;

    std::vector<jint> raw0(static_cast<std::size_t>(count0));
    std::vector<jint> raw1(static_cast<std::size_t>(count1));
    env->GetIntArrayRegion(seat0_ids, 0, count0, raw0.data());
    env->GetIntArrayRegion(seat1_ids, 0, count1, raw1.data());

    std::vector<std::uint16_t> ids0;
    std::vector<std::uint16_t> ids1;
    ids0.reserve(static_cast<std::size_t>(count0));
    ids1.reserve(static_cast<std::size_t>(count1));
    for (jint id : raw0) {
        if (id < 0 || id > 0xFFFF) return 0;
        ids0.push_back(static_cast<std::uint16_t>(id));
    }
    for (jint id : raw1) {
        if (id < 0 || id > 0xFFFF) return 0;
        ids1.push_back(static_cast<std::uint16_t>(id));
    }

    try {
        std::unordered_map<std::uint16_t, CardProps> catalog_copy;
        {
            std::lock_guard<std::mutex> catalog_guard(g_lock);
            catalog_copy = g_catalog;
        }
        auto handle = std::make_unique<DuelHandle>();
        handle->effects = std::make_shared<EffectTable>(EffectTable::builtin());
        handle->fusion = std::make_shared<FusionTable>(FusionTable::builtin());
        DuelConfig config;
        config.shuffle_decks = true;
        config.starting_player = static_cast<int>(starting_player);
        config.choose_flip_targets = true;  // the flip owner picks the target
        handle->duel = std::make_unique<Duel>(
            deck_from_ids(catalog_copy, ids0), deck_from_ids(catalog_copy, ids1), config,
            static_cast<std::uint32_t>(seed), handle->effects.get());
        // S21.2: same table; a LAN seat simply has no Fusion Deck ids yet.
        handle->duel->set_fusion_table(handle->fusion.get());
        handle->duel->start();
        return store(g_duels, std::move(handle));
    } catch (...) {
        return 0;
    }
}

// Appends ONE UI snapshot to `json`. `viewer` is the seat that will read
// it: row 0 of every pair is the viewer's own state, row 1 the rival's;
// `current`/`winner`/`window.owner` are remapped to that view. With
// `hide_opponent_hidden` the RIVAL's hidden identities (hand ids and
// face-down card ids) are written as 0 - see the stateJsonForSeat notes
// in the header block. viewer 0 + hide=false is the historical
// single-player output, byte for byte.
void append_state_json(std::string &json, const Duel &duel, int viewer,
                       bool hide_opponent_hidden) {
    const int other = 1 - viewer;

    json += "{\"phase\":\"";
    json += phase_name(duel.phase());
    json += "\",\"current\":";
    json += std::to_string(duel.current_player() == viewer ? 0 : 1);
    json += ",\"over\":";
    json += duel.over() ? "true" : "false";
    json += ",\"winner\":";
    json += std::to_string(duel.winner() < 0 ? -1 : (duel.winner() == viewer ? 0 : 1));
    json += ",\"exodia\":";
    json += duel.exodia_victory() ? "true" : "false";
    {
        // [seq, attacker's seat in this view (0 = me), from zone, named zone (-1 = direct)]
        const auto &la = duel.last_attack();
        json += ",\"last_attack\":[" + std::to_string(la.seq) + "," +
                std::to_string(la.attacker < 0 ? -1 : (la.attacker == viewer ? 0 : 1)) + "," +
                std::to_string(la.from) + "," + std::to_string(la.to) + "]";
    }

    json += ",\"lp\":[" + std::to_string(duel.player(viewer).life_points) + "," +
            std::to_string(duel.player(other).life_points) + "]";
    json += ",\"deck\":[" + std::to_string(duel.player(viewer).deck.size()) + "," +
            std::to_string(duel.player(other).deck.size()) + "]";
    // S19.7: Fusion Deck sizes (this side first), never part of "deck".
    json += ",\"fusion\":[" +
            std::to_string(duel.player(viewer).fusion_deck.size()) + "," +
            std::to_string(duel.player(other).fusion_deck.size()) + "]";

    // S21.2: the Fusion Deck CONTENTS, so the chooser can name the results.
    // The rival's row is masked like every other hidden identity.
    for (int p = 0; p < 2; ++p) {
        json += p == 0 ? ",\"fusion_ids\":[" : ",";
        json += "[";
        const int seat = p == 0 ? viewer : other;
        const bool mask = p == 1 && hide_opponent_hidden;
        const PlayerState &player = duel.player(seat);
        for (std::size_t i = 0; i < player.fusion_deck.size(); ++i) {
            if (i > 0) json += ",";
            json += std::to_string(mask ? 0 : player.fusion_deck[i].id);
        }
        json += "]";
        if (p == 1) json += "]";
    }

    for (int p = 0; p < 2; ++p) {
        json += p == 0 ? ",\"hand\":[" : ",";
        json += "[";
        const int seat = p == 0 ? viewer : other;
        const bool mask = p == 1 && hide_opponent_hidden;
        const PlayerState &player = duel.player(seat);
        for (std::size_t i = 0; i < player.hand.size(); ++i) {
            if (i > 0) json += ",";
            json += std::to_string(mask ? 0 : player.hand[i].id);
        }
        json += "]";
        if (p == 1) json += "]";
    }

    for (int p = 0; p < 2; ++p) {
        json += p == 0 ? ",\"mon\":[" : ",";
        json += "[";
        const int seat = p == 0 ? viewer : other;
        const bool mask = p == 1 && hide_opponent_hidden;
        const PlayerState &player = duel.player(seat);
        for (int z = 0; z < 5; ++z) {
            if (z > 0) json += ",";
            const auto &slot = player.monster_zones[z];
            if (!slot.has_value()) {
                json += "null";
                continue;
            }
            json += "{\"id\":" + std::to_string(mask && slot->face_down ? 0 : slot->id) +
                    ",\"pos\":\"" + (slot->position == Position::Attack ? "atk" : "def") +
                    "\",\"down\":" + (slot->face_down ? "true" : "false") +
                    ",\"attacked\":" + (slot->attacked_this_turn ? "true" : "false") +
                    ",\"changed\":" + (slot->position_changed_this_turn ? "true" : "false") +
                    // Bug 1: per-monster position-change legality (summoned this turn cannot change).
                    ",\"summoned\":" + (slot->summoned_this_turn ? "true" : "false") +
                    // T52: effect summon (the only one the original animates).
                    ",\"special\":" + (slot->special_summoned ? "true" : "false") +
                    "}";
        }
        json += "]";
        if (p == 1) json += "]";
    }

    for (int p = 0; p < 2; ++p) {
        json += p == 0 ? ",\"st\":[" : ",";
        json += "[";
        const int seat = p == 0 ? viewer : other;
        const bool mask = p == 1 && hide_opponent_hidden;
        const PlayerState &player = duel.player(seat);
        for (int z = 0; z < 5; ++z) {
            if (z > 0) json += ",";
            const auto &slot = player.spell_trap_zones[z];
            if (!slot.has_value()) {
                json += "null";
                continue;
            }
            json += "{\"id\":" + std::to_string(mask && slot->face_down ? 0 : slot->id) +
                    ",\"down\":" + (slot->face_down ? "true" : "false") +
                    // The Type a face-up DNA Surgery / Regulation of Tribe names (0 = none).
                    ",\"race\":" + std::to_string(slot->face_down ? 0 : slot->chosen_race) + "}";
        }
        json += "]";
        if (p == 1) json += "]";
    }

    // The field zone of each side (the active Forest/Mountain/... card), 0 = empty.
    json += ",\"field\":[";
    for (int p = 0; p < 2; ++p) {
        if (p > 0) json += ",";
        const auto &field = duel.player(p == 0 ? viewer : other).field_zone;
        json += std::to_string(field.has_value() ? field->id : 0);
    }
    json += "]";

    // Ground Collapse: the blocked monster zones as 5-bit masks, [mine, rival].
    {
        const int blocked = duel.blocked_zone_mask();
        json += ",\"blocked\":[" + std::to_string((blocked >> (viewer * 5)) & 31) + "," +
                std::to_string((blocked >> (other * 5)) & 31) + "]";
    }

    for (int p = 0; p < 2; ++p) {
        json += p == 0 ? ",\"gy\":[" : ",";
        json += "[";
        const PlayerState &player = duel.player(p == 0 ? viewer : other);
        for (std::size_t i = 0; i < player.graveyard.size(); ++i) {
            if (i > 0) json += ",";
            json += std::to_string(player.graveyard[i].id);
        }
        json += "]";
        if (p == 1) json += "]";
    }

    // Removed-from-play pile ids, [mine, rival] (the face-down ones come through like the
    // graveyard's: the original shows only the pile, never its contents).
    for (int p = 0; p < 2; ++p) {
        json += p == 0 ? ",\"ex\":[[" : ",[";
        const PlayerState &player = duel.player(p == 0 ? viewer : other);
        for (std::size_t i = 0; i < player.banished.size(); ++i) {
            if (i > 0) json += ",";
            json += std::to_string(player.banished[i].id);
        }
        json += "]";
        if (p == 1) json += "]";
    }

    json += ",\"window\":{";
    const auto window = duel.trigger_window();
    if (window.has_value()) {
        const char *kind = "none";
        switch (window->timing) {
            case poc::duel::EffectTiming::OnSummon: kind = "summon"; break;
            case poc::duel::EffectTiming::OnAttackDeclared: kind = "attack"; break;
            // T120: a destroyed-card trigger (Sangan, Witch) has no s/t zone
            // to pick; the window names the card instead.
            case poc::duel::EffectTiming::OnDestroyedSelf: kind = "self"; break;
            // A flip effect waiting for its owner to pick the target.
            case poc::duel::EffectTiming::OnFlipSelf: kind = "flip"; break;
            // A question in the middle of an attack; "zones" holds the accepted answers.
            case poc::duel::EffectTiming::BattlePrompt: kind = "battle"; break;
            // S23: the response window (Magic Jammer / Seven Tools) - its
            // candidates are HAND cards, serialized below as hand indices.
            case poc::duel::EffectTiming::ResponseWindow: kind = "response"; break;
            default: break;
        }
        json += "\"open\":true,\"owner\":" + std::to_string(window->owner == viewer ? 0 : 1) +
                ",\"kind\":\"" + kind + "\",\"card\":" +
                std::to_string(window->timing == poc::duel::EffectTiming::OnFlipSelf ||
                                       window->timing == poc::duel::EffectTiming::BattlePrompt
                                   ? window->flip_card_id
                                   : window->self_card_id);
        if (window->timing == poc::duel::EffectTiming::ResponseWindow) {
            // S23: the responder's candidates as HAND indices plus their
            // card ids (never set zones - a response is answered from the
            // hand). The ids follow the hand row's masking rule: the OTHER
            // seat sees 0s (LAN parity; single-player never reads them,
            // the popup only shows for the window's own owner).
            const std::vector<int> counters = duel.pending_response_cards();
            const auto &hand = duel.player(window->owner).hand;
            json += ",\"zones\":[";
            for (std::size_t i = 0; i < counters.size(); ++i) {
                if (i > 0) json += ",";
                json += std::to_string(counters[i]);
            }
            json += "],\"cards\":[";
            for (std::size_t i = 0; i < counters.size(); ++i) {
                if (i > 0) json += ",";
                const int index = counters[i];
                const bool visible = window->owner == viewer && index >= 0 &&
                                     index < static_cast<int>(hand.size());
                json += std::to_string(visible
                                           ? hand[static_cast<std::size_t>(index)].id
                                           : 0);
            }
            json += "]}";
        } else if (window->timing == poc::duel::EffectTiming::BattlePrompt) {
            json += ",\"zones\":[";
            const std::vector<int> choices = duel.battle_prompt_choices();
            for (std::size_t i = 0; i < choices.size(); ++i) {
                if (i > 0) json += ",";
                json += std::to_string(choices[i]);
            }
            json += "]}";
        } else {
            json += ",\"zones\":[";
            // A trap set this turn is a candidate for the engine but cannot be
            // activated yet (TrapJustSet): do not offer it, or the player gets a
            // window it cannot answer. With no zone left the host closes it.
            bool first_zone = true;
            for (const int zone : duel.pending_triggers()) {
                const auto &slot = duel.player(window->owner).spell_trap_zones[zone];
                if (slot.has_value() && slot->set_this_turn) continue;
                if (!first_zone) json += ",";
                first_zone = false;
                json += std::to_string(zone);
            }
            json += "]}";
        }
    } else {
        json += "\"open\":false,\"owner\":-1,\"kind\":\"none\",\"zones\":[]}";
    }

    // T74: resolved activations, oldest first (see Duel::activations()).
    // Activated cards are face-up by then, so ids need no masking.
    json += ",\"activations\":[";
    const auto &activations = duel.activations();
    for (std::size_t i = 0; i < activations.size(); ++i) {
        const auto &a = activations[i];
        const char *kind = "spell";
        switch (a.kind) {
            case Duel::ActivationKind::Trap: kind = "trap"; break;
            case Duel::ActivationKind::Flip: kind = "flip"; break;
            case Duel::ActivationKind::Self: kind = "self"; break;
            case Duel::ActivationKind::Shuffle: kind = "shuffle"; break;
            case Duel::ActivationKind::Coin: kind = "coin"; break;
            case Duel::ActivationKind::Reveal: kind = "reveal"; break;
            case Duel::ActivationKind::Dice: kind = "dice"; break;
            default: break;
        }
        if (i > 0) json += ",";
        json += "{\"seq\":" + std::to_string(a.seq) +
                ",\"side\":" + std::to_string(a.player == viewer ? 0 : 1) +
                ",\"id\":" + std::to_string(a.card_id) +
                ",\"kind\":\"" + kind + "\",\"zone\":" + std::to_string(a.zone) + "}";
    }
    json += "]";

    // T123: control changes (Change of Heart take and return), oldest first.
    json += ",\"control_changes\":[";
    const auto &changes = duel.control_changes();
    for (std::size_t i = 0; i < changes.size(); ++i) {
        const auto &c = changes[i];
        if (i > 0) json += ",";
        json += "{\"seq\":" + std::to_string(c.seq) +
                ",\"from\":" + std::to_string(c.from == viewer ? 0 : 1) +
                ",\"to\":" + std::to_string(c.to == viewer ? 0 : 1) +
                ",\"id\":" + std::to_string(c.card_id) + "}";
    }
    json += "]";

    const CanAct can = compute_can_act(duel, viewer);
    json += ",\"can_act\":{\"summon\":" + std::string(can.summon ? "true" : "false") +
            ",\"set_monster\":" + (can.set_monster ? "true" : "false") +
            ",\"set_st\":" + (can.set_st ? "true" : "false") +
            ",\"activate_spell\":" + (can.activate_spell ? "true" : "false") +
            ",\"enter_battle\":" + (can.enter_battle ? "true" : "false") +
            ",\"attack\":" + (can.attack ? "true" : "false") +
            ",\"change_pos\":" + (can.change_pos ? "true" : "false") +
            ",\"end_turn\":" + (can.end_turn ? "true" : "false") +
            ",\"attack_locked\":" + (can.attack_locked ? "true" : "false");
    // Per hand card: does the original's activation precondition hold right
    // now (Dark Hole needs a monster, Raigeki an opponent monster...)? The UI
    // greys "Activar" for the ones that do not.
    json += ",\"hand_activatable\":[";
    bool first_card = true;
    for (const auto &card : duel.player(viewer).hand) {
        if (!first_card) json += ",";
        first_card = false;
        json += duel.can_activate_effect(viewer, card.id) ? "true" : "false";
    }
    json += "]";
    // Per hand card: the legal targets of an equip spell (1 + side * 5 + zone,
    // side 0 = the viewer's field), [] for any other card. The UI turns them
    // into a field pick and answers with the chosen code.
    json += ",\"hand_targets\":[";
    bool first_target_card = true;
    for (const auto &card : duel.player(viewer).hand) {
        if (!first_target_card) json += ",";
        first_target_card = false;
        json += "[";
        const std::vector<int> codes = duel.equip_targets(viewer, card.id);
        for (std::size_t i = 0; i < codes.size(); ++i) {
            if (i > 0) json += ",";
            json += std::to_string(codes[i]);
        }
        json += "]";
    }
    json += "]";
    // Own set continuous traps that can be activated right now (Gravity Bind...).
    json += ",\"set_activatable\":[";
    const std::vector<int> set_zones = duel.set_activatable(viewer);
    for (std::size_t i = 0; i < set_zones.size(); ++i) {
        if (i > 0) json += ",";
        json += std::to_string(set_zones[i]);
    }
    json += "]";
    // Own monsters whose effect can be activated now: [[zone, monsters to offer], ...].
    json += ",\"monster_activatable\":[";
    const auto monster_zones = duel.monster_activatable(viewer);
    for (std::size_t i = 0; i < monster_zones.size(); ++i) {
        if (i > 0) json += ",";
        json += "[" + std::to_string(monster_zones[i].first) + "," +
                std::to_string(monster_zones[i].second) + "]";
    }
    json += "]";
    // Per hand card: [level to offer, ritual monster id] for a ritual spell, [] otherwise.
    json += ",\"hand_ritual\":[";
    bool first_ritual_card = true;
    for (const auto &card : duel.player(viewer).hand) {
        if (!first_ritual_card) json += ",";
        first_ritual_card = false;
        const poc::duel::RitualRule *ritual = poc::duel::find_ritual(card.id);
        json += ritual != nullptr
                    ? "[" + std::to_string(ritual->level) + "," + std::to_string(ritual->monster) + "]"
                    : "[]";
    }
    json += "]";
    // Monsters destroyed in battle this turn that a rescue monster may bring back.
    json += ",\"rescue_pool\":[";
    const std::vector<std::uint16_t> rescue_pool = duel.rescue_candidates(viewer);
    for (std::size_t i = 0; i < rescue_pool.size(); ++i) {
        if (i > 0) json += ",";
        json += std::to_string(rescue_pool[i]);
    }
    json += "]}}";
}

// Historical single-player entry point (S6/T6a): seat-0 view, real ids.
extern "C" JNIEXPORT jstring JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_stateJson(JNIEnv *env, jobject /* this */,
                                                       jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) {
        return env->NewStringUTF("{}");
    }
    std::string json;
    json.reserve(1024);
    append_state_json(json, *it->second->duel, 0, false);
    return env->NewStringUTF(json.c_str());
}

// LAN peer view (S18/T55): rows from `seat`'s side, rival hidden ids masked.
extern "C" JNIEXPORT jstring JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_stateJsonForSeat(JNIEnv *env, jobject /* this */,
                                                              jlong handle, jint seat) {
    if (seat != 0 && seat != 1) {
        return env->NewStringUTF("{}");
    }
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) {
        return env->NewStringUTF("{}");
    }
    std::string json;
    json.reserve(1024);
    append_state_json(json, *it->second->duel, static_cast<int>(seat), true);
    return env->NewStringUTF(json.c_str());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_action(JNIEnv *env, jobject /* this */,
                                                    jlong handle, jstring kind, jint a,
                                                    jint b) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return static_cast<jint>(ActionError::DuelOver);
    Duel &duel = *it->second->duel;

    if (kind == nullptr) return static_cast<jint>(ActionError::InvalidTarget);
    const char *kind_chars = env->GetStringUTFChars(kind, nullptr);
    const std::string k = kind_chars != nullptr ? kind_chars : "";
    if (kind_chars != nullptr) env->ReleaseStringUTFChars(kind, kind_chars);

    std::vector<int> tributes;
    for (int z = 0; z < 5; ++z) {
        if ((b >> z) & 1) tributes.push_back(z);
    }

    ActionError error = ActionError::None;
    if (k == "summon") {
        error = duel.normal_summon(static_cast<std::size_t>(a), Position::Attack, tributes);
    } else if (k == "set_monster") {
        error = duel.set_monster(static_cast<std::size_t>(a), tributes);
    } else if (k == "set_st") {
        error = duel.set_spell_trap(static_cast<std::size_t>(a));
    } else if (k == "activate_spell") {
        const unsigned int packed = static_cast<unsigned int>(static_cast<int>(b));
        const int choice = static_cast<int>(packed & 0xFFFFu);
        const int option = static_cast<int>((packed >> 16) & 0xFFFFu);
        error = duel.activate_hand_spell(static_cast<std::size_t>(a), choice, option);
    } else if (k == "enter_battle") {
        error = duel.enter_battle();
    } else if (k == "enter_main2") {
        // T4b-3: Battle -> Main Phase 2 (legal from Battle only, even
        // with zero attacks; era-2003).
        error = duel.enter_main2();
    } else if (k == "attack") {
        error = duel.attack(a, b);
    } else if (k == "change_pos") {
        error = duel.change_position(a);
    } else if (k == "activate_trap") {
        error = duel.activate_set_trap(a, static_cast<int>(b));
    } else if (k == "activate_self") {
        // T120: the window owner activates the queued destroyed-card effect.
        error = duel.activate_self_trigger(static_cast<int>(b));  // b = chosen target (summon locks)
    } else if (k == "activate_response") {
        // S23: answer the response window with the counter at hand slot `a`;
        // `b` is Magic Jammer's chosen discard (-1 = random, the AI path;
        // Seven Tools ignores it and pays 1000 LP).
        error = duel.activate_response(static_cast<std::size_t>(a), static_cast<int>(b));
    } else if (k == "activate_monster") {
        // A face-up monster's field effect (a = own zone, b = 1 + mask of the monsters offered).
        error = duel.activate_monster_effect(a, static_cast<int>(b));
    } else if (k == "activate_set") {
        // A set continuous trap flipped face-up in the owner's Main Phase.
        error = duel.activate_continuous_trap(a, static_cast<int>(b));  // b = the Type DNA Surgery names
    } else if (k == "flip_target") {
        // 1 + side * 5 + zone (side 0 = the window owner's field), 0 = default.
        error = duel.choose_flip_target(a);
    } else if (k == "resolve_window") {
        error = duel.resolve_trigger_window();
    } else if (k == "end_turn") {
        error = duel.end_turn();
    } else if (k == "surrender") {
        error = duel.surrender(a);
    } else {
        return static_cast<jint>(ActionError::InvalidTarget);
    }
    if (error == ActionError::None) {
        duel.record_action(k + " " + std::to_string(a) + " " + std::to_string(b));
    }
    return static_cast<jint>(error);
}

// S21.2: the legal fusions for the current player, packed as fixed 5-int
// records [result, count, i0, i1, i2].
extern "C" JNIEXPORT jintArray JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_fusionOptions(JNIEnv *env, jobject /* this */,
                                                           jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return env->NewIntArray(0);
    const std::vector<Duel::FusionOption> options = it->second->duel->fusion_options();
    std::vector<jint> flat;
    flat.reserve(options.size() * 8);
    for (const Duel::FusionOption &option : options) {
        flat.push_back(static_cast<jint>(option.result));
        flat.push_back(static_cast<jint>(option.count));
        for (int slot = 0; slot < 3; ++slot) {
            const Duel::FusionMaterialRef &ref = option.materials[slot];
            flat.push_back(ref.from_field ? 1 : 0);
            flat.push_back(static_cast<jint>(ref.index));
        }
    }
    jintArray result = env->NewIntArray(static_cast<jsize>(flat.size()));
    if (result != nullptr && !flat.empty()) {
        env->SetIntArrayRegion(result, 0, static_cast<jsize>(flat.size()), flat.data());
    }
    return result;
}

// S21.2: the Polymerization special summon. `hand_indices` are the material
// hand indices; the native side re-validates everything.
extern "C" JNIEXPORT jint JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_fusionSummon(JNIEnv *env, jobject /* this */,
                                                          jlong handle, jint result_id,
                                                          jintArray hand_indices) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return static_cast<jint>(ActionError::DuelOver);
    std::vector<Duel::FusionMaterialRef> refs;
    if (hand_indices != nullptr) {
        const jsize count = env->GetArrayLength(hand_indices);
        std::vector<jint> raw(static_cast<std::size_t>(count));
        if (count > 0) env->GetIntArrayRegion(hand_indices, 0, count, raw.data());
        if (count % 2 != 0) return static_cast<jint>(ActionError::InvalidFusionMaterials);
        refs.reserve(static_cast<std::size_t>(count / 2));
        for (jsize i = 0; i + 1 < count; i += 2) {
            Duel::FusionMaterialRef ref;
            ref.from_field = raw[static_cast<std::size_t>(i)] != 0;
            const jint index = raw[static_cast<std::size_t>(i + 1)];
            if (index < 0) return static_cast<jint>(ActionError::InvalidFusionMaterials);
            ref.index = static_cast<std::size_t>(index);
            refs.push_back(ref);
        }
    }
    ActionError err = it->second->duel->fusion_summon(static_cast<std::uint16_t>(result_id), refs);
    if (err == ActionError::None) {
        std::string line = "fusion_summon " + std::to_string(result_id);
        for (const auto &r : refs) line += " " + std::to_string(r.from_field ? 1 : 0) + ":" + std::to_string(r.index);
        it->second->duel->record_action(line);
    }
    return static_cast<jint>(err);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_aiRunTurn(JNIEnv *env, jobject /* this */,
                                                       jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return 0;
    DuelHandle &bundle = *it->second;
    if (!bundle.ais[1]) return 0;  // PvP handle: the rival is a human
    const int before = bundle.ais[1]->errors();
    bundle.ais[1]->run_turn(*bundle.duel);
    return bundle.ais[1]->errors() - before;
}

// Pacing: plays the same turn as aiRunTurn but returns one state snapshot (the stateJson schema, seat-0
// view) per engine action the AI applied, in order, the last one being the state the turn ended in.
// null for a handle without a seat-1 AI. The engine does not wait: the host replays the snapshots.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_aiRunTurnBeatsNative(JNIEnv *env, jobject /* this */,
                                                                  jlong handle) {
    std::vector<std::string> beats;
    {
        std::lock_guard<std::mutex> guard(g_lock);
        const auto it = g_duels.find(handle);
        if (it == g_duels.end()) return nullptr;
        DuelHandle &bundle = *it->second;
        if (!bundle.ais[1]) return nullptr;  // PvP handle: the rival is a human
        bundle.ais[1]->set_beat_sink([&beats](const Duel &duel) {
            std::string json;
            json.reserve(1024);
            append_state_json(json, duel, 0, false);
            beats.push_back(std::move(json));
        });
        bundle.ais[1]->run_turn(*bundle.duel);
        bundle.ais[1]->set_beat_sink(nullptr);
    }
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray out = env->NewObjectArray(static_cast<jsize>(beats.size()), string_class, nullptr);
    for (std::size_t i = 0; i < beats.size(); ++i) {
        jstring text = env->NewStringUTF(beats[i].c_str());
        env->SetObjectArrayElement(out, static_cast<jsize>(i), text);
        env->DeleteLocalRef(text);
    }
    return out;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_aiRespondWindow(JNIEnv *env, jobject /* this */,
                                                             jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return 0;
    DuelHandle &bundle = *it->second;
    if (!bundle.ais[1]) return 0;  // PvP handle: the rival is a human
    const int before = bundle.ais[1]->errors();
    bundle.ais[1]->respond_window(*bundle.duel);
    return bundle.ais[1]->errors() - before;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_aiStep(JNIEnv *env, jobject /* this */,
                                                    jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return 0;  // unknown handle: same as "nothing to do"
    return ai_step_locked(*it->second);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_aiSteps(JNIEnv *env, jobject /* this */,
                                                     jlong handle, jint max_steps) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return 0;
    jint total = 0;
    for (jint i = 0; i < max_steps; ++i) {
        const jint result = ai_step_locked(*it->second);
        if (result == 1) {
            ++total;
            continue;
        }
        if (result == 0) return total;  // duel over: early stop
        return result;                  // <0 AI error: negated error count
    }
    return total;
}

extern "C" JNIEXPORT void JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_destroyDuel(JNIEnv * /* env */, jobject /* this */,
                                                         jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    g_duels.erase(handle);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_poolsFromBytes(JNIEnv *env, jobject /* this */,
                                                            jbyteArray pools_bin) {
    const auto bytes = to_bytes(env, pools_bin);
    if (bytes.size() < 2) return 0;
    const std::size_t count =
        static_cast<std::size_t>(bytes[0]) | (static_cast<std::size_t>(bytes[1]) << 8);
    if (bytes.size() != 2 + 3 * count) return 0;
    std::vector<CardPool::Entry> entries;
    entries.reserve(count);
    for (std::size_t i = 0; i < count; ++i) {
        const std::size_t off = 2 + 3 * i;
        CardPool::Entry entry;
        entry.id = static_cast<std::uint16_t>(bytes[off]) |
                   (static_cast<std::uint16_t>(bytes[off + 1]) << 8);
        entry.games = bytes[off + 2];
        entries.push_back(entry);
    }
    return store(g_pools, std::make_unique<CardPool>(std::move(entries)));
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_drawRewards(JNIEnv *env, jobject /* this */,
                                                         jlong pools, jint game_ordinal,
                                                         jint count, jlong seed,
                                                         jboolean full_deck) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_pools.find(pools);
    jintArray result = env->NewIntArray(0);
    if (it == g_pools.end() || game_ordinal < 0 || game_ordinal > 2 || count <= 0) {
        return result;
    }
    std::mt19937 rng(static_cast<std::uint32_t>(seed));
    const std::vector<std::uint16_t> cards = poc::duel::draw_rewards(
        static_cast<Game>(game_ordinal), *it->second, count, rng,
        full_deck != JNI_FALSE);
    result = env->NewIntArray(static_cast<jsize>(cards.size()));
    std::vector<jint> buffer(cards.size());
    for (std::size_t i = 0; i < cards.size(); ++i) buffer[i] = cards[i];
    env->SetIntArrayRegion(result, 0, static_cast<jsize>(cards.size()), buffer.data());
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_destroyPools(JNIEnv * /* env */, jobject /* this */,
                                                          jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    g_pools.erase(handle);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_collectionCreate(JNIEnv *env, jobject /* this */) {
    return store(g_collections, std::make_unique<Collection>());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_collectionFromBytes(JNIEnv *env, jobject /* this */,
                                                                 jbyteArray bytes) {
    const auto data = to_bytes(env, bytes);
    return store(g_collections,
                 std::make_unique<Collection>(Collection::from_bytes(data)));
}

extern "C" JNIEXPORT void JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_collectionAdd(JNIEnv *env, jobject /* this */,
                                                           jlong handle, jint id) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_collections.find(handle);
    if (it == g_collections.end() || id < 0 || id > 0xFFFF) return;
    it->second->add(static_cast<std::uint16_t>(id));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_collectionToBytes(JNIEnv *env, jobject /* this */,
                                                               jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    std::vector<std::uint8_t> bytes;
    const auto it = g_collections.find(handle);
    if (it != g_collections.end()) bytes = it->second->to_bytes();
    jbyteArray result = env->NewByteArray(static_cast<jsize>(bytes.size()));
    if (!bytes.empty()) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(bytes.size()),
                                reinterpret_cast<const jbyte *>(bytes.data()));
    }
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_collectionDestroy(JNIEnv * /* env */,
                                                               jobject /* this */,
                                                               jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    g_collections.erase(handle);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_parseYdc(JNIEnv *env, jobject /* this */,
                                                      jbyteArray bytes) {
    std::vector<std::uint8_t> packed;
    const auto data = to_bytes(env, bytes);
    try {
        const ParsedDeck deck = poc::duel::parse_ydc(data.data(), data.size());
        packed.reserve(4 + 2 * (deck.main_ids.size() + deck.fusion_ids.size()));
        append_u16_le(packed, static_cast<std::uint16_t>(deck.main_ids.size()));
        for (std::uint16_t id : deck.main_ids) append_u16_le(packed, id);
        append_u16_le(packed, static_cast<std::uint16_t>(deck.fusion_ids.size()));
        for (std::uint16_t id : deck.fusion_ids) append_u16_le(packed, id);
    } catch (...) {
        packed.clear();
    }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(packed.size()));
    if (!packed.empty()) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(packed.size()),
                                reinterpret_cast<const jbyte *>(packed.data()));
    }
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_reaprojects_poc_engine_NativeEngine_replayLog(JNIEnv *env, jobject /* this */,
                                                        jlong handle) {
    std::lock_guard<std::mutex> guard(g_lock);
    const auto it = g_duels.find(handle);
    if (it == g_duels.end()) return env->NewStringUTF("");
    return env->NewStringUTF(it->second->duel->replay_log().c_str());
}
