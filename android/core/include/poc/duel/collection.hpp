#pragma once

#include <cstdint>
#include <random>
#include <utility>
#include <vector>

namespace poc::duel {

// The three Power of Chaos games share ONE card collection (the original
// stores a single system.dat in the "Power of Chaos Common" folder). Card
// ids are stable across all three games: they come from a shared master
// catalog of 1115 records (e.g. 1504 = Earthbound Spirit,
// 379 = Blue-Eyes Ultimate Dragon).
enum class Game : std::uint8_t { Yugi = 0, Kaiba = 1, Joey = 2 };

// Per-game usable-card membership over the shared master catalog.
//
// Forward-only compatibility ("Cards are not backwards compatible"):
// cards introduced in Yugi are usable in Kaiba and Joey; Kaiba-only cards
// are NOT usable in Yugi; Joey-only cards are NOT usable in Yugi or Kaiba.
// That direction is encoded by the CALLER in the games bitmask of each
// entry — the data layer (S8) builds it from each game's card_pack.bin,
// e.g. a Yugi card gets mask 0b111, a Kaiba-only card 0b110, a Joey-only
// card 0b100. CardPool itself only answers membership; it does not enforce
// the direction. This is what makes "unlock in Yugi, instantly usable in
// Kaiba/Joey" work: the id is in those games' masks from the start, and
// the single shared Collection decides whether the player owns it.
class CardPool {
public:
    struct Entry {
        std::uint16_t id;
        std::uint8_t games;  // bit0=Yugi, bit1=Kaiba, bit2=Joey
    };

    // Entries may be given in any order; duplicate ids are merged (their
    // game masks are OR-ed together), so all_ids() stays deduplicated.
    explicit CardPool(std::vector<Entry> entries);

    bool contains(Game game, std::uint16_t id) const;

    // Union of every id in the pool data regardless of game membership —
    // used for the "Full Deck" reward widening.
    const std::vector<std::uint16_t>& all_ids() const { return ids_; }

private:
    std::vector<Entry> entries_;  // sorted by id, ids unique
    std::vector<std::uint16_t> ids_;  // same order as entries_
};

// The single shared card collection, keyed by card id with copy counts.
// One Collection instance serves all three game packs.
//
// Binary persistence layout (little-endian), written to system.dat:
//   byte 0      : u8  format version (kFormatVersion, currently 1)
//   bytes 1..2  : u16 entry count N
//   bytes 3..   : N entries of 3 bytes each: u16 id, then u8 copies
// Entries are stored in ascending id order. from_bytes() rejects an
// unknown version, a truncated payload, or empty input by returning an
// empty collection.
class Collection {
public:
    static constexpr std::uint8_t kFormatVersion = 1;

    // Adds one copy; the count saturates at 255 (u8 storage limit).
    void add(std::uint16_t id);
    int copies(std::uint16_t id) const;

    std::vector<std::uint8_t> to_bytes() const;
    static Collection from_bytes(const std::vector<std::uint8_t>& bytes);

private:
    std::vector<std::pair<std::uint16_t, std::uint8_t>> entries_;  // sorted by id
};

// Reward rules verified from Yugipedia's "Card Reward Algorithm": a duel
// won awards 1 card, a best-of-3 match won awards 3 cards.
struct RewardRules {
    int cards_per_duel = 1;
    int cards_per_match = 3;
};

// Number of cards awarded for a won duel vs a won best-of-3 match.
int reward_card_count(const RewardRules& rules, bool match_won);

// Draws `count` DISTINCT card ids uniformly at random from the active
// reward pool of `game` (equal chance per card, no duplicates within one
// reward set). Across separate reward sets the same id may repeat, and a
// card the player already owns may be awarded again — Collection ownership
// does not restrict rewards (all pool ids are winnable).
//
// If full_deck is true, the draw pool widens to the union of ALL games'
// ids in the pool data (all_ids()). In the original this is the "Full
// Deck" option of Joey; per S10 we implement the widening as the spec's
// recorded ASSUMPTION that it also expands the reward pool (documented
// only for the default 350-card pool in the original; to be validated
// against the original game before S9).
//
// count is capped at the pool size; an empty pool yields an empty result.
std::vector<std::uint16_t> draw_rewards(Game game, const CardPool& pool,
                                        int count, std::mt19937& rng,
                                        bool full_deck = false);

}  // namespace poc::duel
