#include "poc/duel/collection.hpp"

#include <algorithm>

namespace poc::duel {
namespace {

std::uint8_t game_bit(Game game) {
    return static_cast<std::uint8_t>(1u << static_cast<unsigned>(game));
}

// Little-endian helpers for the persistence layout.
void put_u16(std::vector<std::uint8_t>& out, std::uint16_t value) {
    out.push_back(static_cast<std::uint8_t>(value & 0xFF));
    out.push_back(static_cast<std::uint8_t>((value >> 8) & 0xFF));
}

std::uint16_t get_u16(const std::vector<std::uint8_t>& in, std::size_t pos) {
    return static_cast<std::uint16_t>(in[pos] | (in[pos + 1] << 8));
}

}  // namespace

// ---------------------------------------------------------------- CardPool

CardPool::CardPool(std::vector<Entry> entries) {
    std::sort(entries.begin(), entries.end(),
              [](const Entry& a, const Entry& b) { return a.id < b.id; });
    for (const Entry& entry : entries) {
        if (!entries_.empty() && entries_.back().id == entry.id) {
            entries_.back().games =
                static_cast<std::uint8_t>(entries_.back().games | entry.games);
            continue;
        }
        entries_.push_back(entry);
        ids_.push_back(entry.id);
    }
}

bool CardPool::contains(Game game, std::uint16_t id) const {
    auto it = std::lower_bound(
        entries_.begin(), entries_.end(), id,
        [](const Entry& entry, std::uint16_t key) { return entry.id < key; });
    if (it == entries_.end() || it->id != id) return false;
    return (it->games & game_bit(game)) != 0;
}

// -------------------------------------------------------------- Collection

void Collection::add(std::uint16_t id) {
    auto it = std::lower_bound(
        entries_.begin(), entries_.end(), id,
        [](const std::pair<std::uint16_t, std::uint8_t>& entry,
           std::uint16_t key) { return entry.first < key; });
    if (it != entries_.end() && it->first == id) {
        if (it->second < 255) ++it->second;  // saturate at u8 limit
        return;
    }
    entries_.insert(it, {id, 1});
}

int Collection::copies(std::uint16_t id) const {
    auto it = std::lower_bound(
        entries_.begin(), entries_.end(), id,
        [](const std::pair<std::uint16_t, std::uint8_t>& entry,
           std::uint16_t key) { return entry.first < key; });
    if (it == entries_.end() || it->first != id) return 0;
    return it->second;
}

std::vector<std::uint8_t> Collection::to_bytes() const {
    std::vector<std::uint8_t> out;
    out.reserve(3 + entries_.size() * 3);
    out.push_back(kFormatVersion);
    put_u16(out, static_cast<std::uint16_t>(entries_.size()));
    for (const auto& entry : entries_) {
        put_u16(out, entry.first);
        out.push_back(entry.second);
    }
    return out;
}

Collection Collection::from_bytes(const std::vector<std::uint8_t>& bytes) {
    Collection collection;
    if (bytes.size() < 3) return collection;  // empty or truncated header
    if (bytes[0] != kFormatVersion) return collection;  // unknown version
    std::uint16_t count = get_u16(bytes, 1);
    if (bytes.size() < 3 + static_cast<std::size_t>(count) * 3)
        return collection;  // truncated payload
    collection.entries_.reserve(count);
    for (std::uint16_t i = 0; i < count; ++i) {
        std::size_t pos = 3 + static_cast<std::size_t>(i) * 3;
        collection.entries_.emplace_back(get_u16(bytes, pos), bytes[pos + 2]);
    }
    return collection;
}

// ---------------------------------------------------------------- Rewards

int reward_card_count(const RewardRules& rules, bool match_won) {
    return match_won ? rules.cards_per_match : rules.cards_per_duel;
}

std::vector<std::uint16_t> draw_rewards(Game game, const CardPool& pool,
                                        int count, std::mt19937& rng,
                                        bool full_deck) {
    // Candidate pool: the union of all games' ids when the "Full Deck"
    // option is on, otherwise only the ids whose caller-encoded mask
    // includes this game (forward-only direction lives in that mask).
    std::vector<std::uint16_t> candidates;
    if (full_deck) {
        candidates = pool.all_ids();
    } else {
        candidates.reserve(pool.all_ids().size());
        for (std::uint16_t id : pool.all_ids()) {
            if (pool.contains(game, id)) candidates.push_back(id);
        }
    }

    if (count < 0) count = 0;
    if (static_cast<std::size_t>(count) > candidates.size())
        count = static_cast<int>(candidates.size());

    // Partial Fisher-Yates: pick `count` distinct ids, uniform per card.
    for (int i = 0; i < count; ++i) {
        std::uniform_int_distribution<std::size_t> dist(i, candidates.size() - 1);
        std::swap(candidates[i], candidates[dist(rng)]);
    }
    candidates.resize(static_cast<std::size_t>(count));
    std::sort(candidates.begin(), candidates.end());  // deterministic order
    return candidates;
}

}  // namespace poc::duel
