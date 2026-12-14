#include "poc/duel/ydc.hpp"

#include <stdexcept>
#include <string>

namespace poc::duel {

namespace {

constexpr std::size_t kMinSize = 10;  // ydc.py MIN_SIZE
constexpr int kBlockCount = 3;        // ydc.py BLOCK_COUNT

std::uint16_t read_u16_le(const std::uint8_t *data, std::size_t pos) {
    return static_cast<std::uint16_t>(
        static_cast<std::uint16_t>(data[pos]) |
        (static_cast<std::uint16_t>(data[pos + 1]) << 8));
}

}  // namespace

ParsedDeck parse_ydc(const std::uint8_t *data, std::size_t size) {
    // Mirrors ydc.py's ValueError conditions one for one.
    if (data == nullptr || size < kMinSize) {
        throw std::runtime_error("truncated .ydc header: " +
                                 std::to_string(size) + " bytes");
    }
    const std::uint8_t version = data[0];
    if (version != 1) {
        throw std::runtime_error(
            "unsupported .ydc version " + std::to_string(version) +
            ": expected 1 (observed in 88/88 decks)");
    }

    std::vector<std::vector<std::uint16_t>> blocks;
    std::size_t pos = 8;
    while (pos < size) {
        if (pos + 2 > size) {
            throw std::runtime_error("truncated .ydc block count at offset " +
                                     std::to_string(pos));
        }
        const std::uint16_t count = read_u16_le(data, pos);
        pos += 2;
        if (pos + 2u * count > size) {
            throw std::runtime_error(
                "truncated .ydc block: count=" + std::to_string(count) +
                " needs " + std::to_string(2u * count) + " bytes, " +
                std::to_string(size - pos) + " available");
        }
        std::vector<std::uint16_t> ids;
        ids.reserve(count);
        for (std::uint16_t i = 0; i < count; ++i) {
            ids.push_back(read_u16_le(data, pos));
            pos += 2;
        }
        blocks.push_back(std::move(ids));
    }

    if (static_cast<int>(blocks.size()) != kBlockCount) {
        throw std::runtime_error(".ydc must contain " +
                                 std::to_string(kBlockCount) +
                                 " blocks, found " +
                                 std::to_string(blocks.size()));
    }

    ParsedDeck deck;
    for (int i = 0; i < 7; ++i) deck.header[i] = data[1 + i];
    // Bytes 4..7 as a u32 LE "creation timestamp" candidate. NOT
    // interpreted (the game is closed-source; ydc.py calls the
    // semantics unproven) - exposed raw for callers.
    deck.timestamp_candidate =
        static_cast<std::uint32_t>(data[4]) |
        (static_cast<std::uint32_t>(data[5]) << 8) |
        (static_cast<std::uint32_t>(data[6]) << 16) |
        (static_cast<std::uint32_t>(data[7]) << 24);
    deck.main_ids = std::move(blocks[0]);
    deck.fusion_ids = std::move(blocks[1]);
    deck.extra_block = std::move(blocks[2]);
    return deck;
}

}  // namespace poc::duel
