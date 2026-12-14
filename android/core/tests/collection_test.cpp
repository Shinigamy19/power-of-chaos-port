#include "poc/duel/collection.hpp"
#include "test_support.hpp"

#include <cstdint>
#include <random>
#include <set>
#include <vector>

using poc::duel::CardPool;
using poc::duel::Collection;
using poc::duel::Game;
using poc::duel::RewardRules;
using poc::duel::draw_rewards;
using poc::duel::reward_card_count;

namespace {

// Synthetic pool mirroring the real structure at small scale. Masks follow
// the forward-only rule the caller encodes: bit0=Yugi bit1=Kaiba bit2=Joey;
// Yugi-era cards are usable in all three games, Kaiba-only cards in
// Kaiba+Joey, Joey-only cards in Joey alone.
CardPool make_pool() {
    std::vector<CardPool::Entry> entries;
    for (std::uint16_t id = 100; id < 120; ++id)  // 20 shared (Yugi-era)
        entries.push_back({id, 0x07});
    for (std::uint16_t id = 200; id < 210; ++id)  // 10 Kaiba-only
        entries.push_back({id, 0x06});
    for (std::uint16_t id = 300; id < 310; ++id)  // 10 Joey-only
        entries.push_back({id, 0x04});
    return CardPool(std::move(entries));
}

}  // namespace

// ---------------------------------------------------------------- CardPool

TEST(pool_membership_per_game) {
    CardPool pool = make_pool();
    // Yugi-era cards: usable everywhere (forward-only lets them flow ahead).
    CHECK(pool.contains(Game::Yugi, 100));
    CHECK(pool.contains(Game::Kaiba, 100));
    CHECK(pool.contains(Game::Joey, 119));
    // Kaiba-only cards: never in Yugi (backwards compatibility forbidden).
    CHECK(!pool.contains(Game::Yugi, 200));
    CHECK(pool.contains(Game::Kaiba, 200));
    CHECK(pool.contains(Game::Joey, 205));
    // Joey-only cards: never in Yugi or Kaiba.
    CHECK(!pool.contains(Game::Yugi, 300));
    CHECK(!pool.contains(Game::Kaiba, 300));
    CHECK(pool.contains(Game::Joey, 309));
    // Ids outside the pool are in no game.
    CHECK(!pool.contains(Game::Yugi, 9999));
    CHECK(!pool.contains(Game::Joey, 9999));
}

TEST(pool_merges_duplicate_id_entries) {
    CardPool pool({{50, 0x01}, {50, 0x02}, {51, 0x04}});
    CHECK(pool.contains(Game::Yugi, 50));
    CHECK(pool.contains(Game::Kaiba, 50));
    CHECK(!pool.contains(Game::Joey, 50));
    CHECK(pool.all_ids().size() == 2);  // merged, not duplicated
}

// ------------------------------------------------------------- Collection

TEST(collection_add_and_copies) {
    Collection collection;
    CHECK_EQ(collection.copies(1504), 0);  // unowned
    collection.add(1504);                   // Earthbound Spirit
    CHECK_EQ(collection.copies(1504), 1);
    collection.add(1504);
    CHECK_EQ(collection.copies(1504), 2);  // duplicates stack
    collection.add(379);                    // Blue-Eyes Ultimate Dragon
    CHECK_EQ(collection.copies(379), 1);
    CHECK_EQ(collection.copies(1504), 2);  // unrelated id untouched
}

TEST(collection_copy_count_saturates_at_255) {
    Collection collection;
    for (int i = 0; i < 300; ++i) collection.add(7);
    CHECK_EQ(collection.copies(7), 255);  // u8 storage limit
}

TEST(collection_byte_layout_and_round_trip) {
    Collection collection;
    collection.add(10);
    collection.add(10);
    collection.add(4621);
    std::vector<std::uint8_t> bytes = collection.to_bytes();
    // Layout: u8 version, u16 LE entry count, then u16 LE id + u8 copies.
    CHECK_EQ(bytes.size(), 3u + 3u * 2u);
    CHECK_EQ(bytes[0], Collection::kFormatVersion);
    CHECK_EQ(static_cast<int>(bytes[1] | (bytes[2] << 8)), 2);  // 2 entries

    Collection restored = Collection::from_bytes(bytes);
    CHECK_EQ(restored.copies(10), 2);
    CHECK_EQ(restored.copies(4621), 1);
    CHECK_EQ(restored.copies(11), 0);
    // Round trip is stable.
    CHECK(restored.to_bytes() == bytes);
}

TEST(collection_round_trip_empty) {
    Collection empty;
    std::vector<std::uint8_t> bytes = empty.to_bytes();
    CHECK_EQ(bytes.size(), 3u);
    Collection restored = Collection::from_bytes(bytes);
    CHECK_EQ(restored.copies(1), 0);
}

TEST(collection_from_bytes_rejects_bad_input) {
    // Unknown version -> empty collection.
    std::vector<std::uint8_t> bad_version{2, 1, 0, 10, 0, 1};
    CHECK_EQ(Collection::from_bytes(bad_version).copies(10), 0);
    // Truncated entry payload -> empty collection.
    std::vector<std::uint8_t> truncated{1, 2, 0, 10, 0};  // claims 2 entries
    CHECK_EQ(Collection::from_bytes(truncated).copies(10), 0);
    // Completely empty input.
    CHECK_EQ(Collection::from_bytes({}).copies(10), 0);
}

// -------------------------------------------------------- Reward algorithm

TEST(reward_count_duel_vs_match) {
    RewardRules rules;  // defaults: 1 per duel, 3 per best-of-3 match
    CHECK_EQ(reward_card_count(rules, /*match_won=*/false), 1);
    CHECK_EQ(reward_card_count(rules, /*match_won=*/true), 3);
    RewardRules custom{2, 6};
    CHECK_EQ(reward_card_count(custom, false), 2);
    CHECK_EQ(reward_card_count(custom, true), 6);
}

TEST(reward_single_duel_draws_one_card) {
    CardPool pool = make_pool();
    Collection collection;
    std::mt19937 rng(1234);
    std::vector<std::uint16_t> reward =
        draw_rewards(Game::Yugi, pool, reward_card_count(RewardRules{}, false), rng);
    CHECK_EQ(reward.size(), 1u);
    CHECK(pool.contains(Game::Yugi, reward[0]));
}

TEST(reward_match_set_has_three_distinct_pool_cards) {
    CardPool pool = make_pool();
    Collection collection;
    std::mt19937 rng(42);
    for (int i = 0; i < 200; ++i) {
        std::vector<std::uint16_t> reward =
            draw_rewards(Game::Kaiba, pool, reward_card_count(RewardRules{}, true), rng);
        CHECK_EQ(reward.size(), 3u);
        std::set<std::uint16_t> unique(reward.begin(), reward.end());
        CHECK_EQ(unique.size(), 3u);  // no duplicates within one reward set
        for (std::uint16_t id : reward) CHECK(pool.contains(Game::Kaiba, id));
    }
}

TEST(reward_uniform_over_active_pool) {
    // Every id of the active pool must be observed over enough seeded draws
    // (uniformity smoke, deterministic seed).
    std::vector<CardPool::Entry> entries;
    for (std::uint16_t id = 1; id <= 10; ++id) entries.push_back({id, 0x07});
    CardPool pool(std::move(entries));
    Collection collection;
    std::mt19937 rng(20261021);
    std::set<std::uint16_t> observed;
    for (int i = 0; i < 500; ++i) {
        std::vector<std::uint16_t> reward = draw_rewards(Game::Yugi, pool, 1, rng);
        observed.insert(reward.begin(), reward.end());
    }
    CHECK_EQ(observed.size(), 10u);  // all 10 pool ids drawn at least once
}

TEST(reward_yugi_and_kaiba_never_draw_joey_only_ids) {
    CardPool pool = make_pool();
    Collection collection;
    std::mt19937 rng(777);
    for (int i = 0; i < 500; ++i) {
        for (std::uint16_t id : draw_rewards(Game::Yugi, pool, 3, rng)) {
            CHECK(id < 200);  // neither Kaiba-only nor Joey-only ids
        }
        for (std::uint16_t id : draw_rewards(Game::Kaiba, pool, 3, rng)) {
            CHECK(id < 300);  // Joey-only ids stay out of Kaiba rewards
        }
    }
}

TEST(reward_full_deck_widens_joey_pool_to_union) {
    // Kaiba-only ids are NOT flagged for Joey here, simulating a card outside
    // Joey's default reward pool; Full Deck must widen to the full union.
    std::vector<CardPool::Entry> entries;
    for (std::uint16_t id = 100; id < 110; ++id) entries.push_back({id, 0x07});
    for (std::uint16_t id = 200; id < 205; ++id) entries.push_back({id, 0x02});
    for (std::uint16_t id = 300; id < 305; ++id) entries.push_back({id, 0x04});
    CardPool pool(std::move(entries));
    Collection collection;
    std::mt19937 rng(99);

    bool saw_widened_default = false;
    bool saw_kaiba_only_full_deck = false;
    for (int i = 0; i < 500; ++i) {
        for (std::uint16_t id : draw_rewards(Game::Joey, pool, 1, rng)) {
            if (id >= 200 && id < 300) saw_widened_default = true;
        }
        for (std::uint16_t id : draw_rewards(Game::Joey, pool, 1, rng, /*full_deck=*/true)) {
            if (id >= 200 && id < 300) saw_kaiba_only_full_deck = true;
        }
    }
    CHECK(!saw_widened_default);           // default Joey pool stays narrow
    CHECK(saw_kaiba_only_full_deck);       // union includes Kaiba-only ids
}

TEST(reward_caps_at_pool_size_and_handles_empty) {
    std::vector<CardPool::Entry> entries;
    for (std::uint16_t id = 1; id <= 5; ++id) entries.push_back({id, 0x07});
    CardPool pool(std::move(entries));
    Collection collection;
    std::mt19937 rng(5);
    std::vector<std::uint16_t> reward = draw_rewards(Game::Yugi, pool, 10, rng);
    CHECK_EQ(reward.size(), 5u);  // capped: all 5 distinct ids, no repeats
    std::set<std::uint16_t> unique(reward.begin(), reward.end());
    CHECK_EQ(unique.size(), 5u);

    CardPool empty_pool({});
    CHECK(draw_rewards(Game::Yugi, empty_pool, 3, rng).empty());
}
