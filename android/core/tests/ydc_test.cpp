// T5 (.ydc deck parser): synthetic fixtures mirroring the format proven by
// T2's tools/pocextract/ydc.py against 88 real decks ("synthetic, layout
// mirrors T2's proven format"). The C++ port must replicate ydc.py's
// parsing rules exactly: 8-byte header (byte 0 must be 1), then exactly
// three length-prefixed blocks (u16 LE count + count * u16 LE ids) until
// EOF; malformed input raises (ydc.py: ValueError, port: std::runtime_error).
#include <array>
#include <cstdint>
#include <stdexcept>
#include <vector>

#include "poc/duel/ydc.hpp"
#include "test_support.hpp"

using namespace poc::duel;

namespace {

std::vector<std::uint8_t> make_ydc(
    std::uint8_t version,
    const std::vector<std::uint8_t> &header7,
    const std::vector<std::vector<std::uint16_t>> &blocks) {
    std::vector<std::uint8_t> data;
    data.push_back(version);
    data.insert(data.end(), header7.begin(), header7.end());
    for (const auto &block : blocks) {
        data.push_back(static_cast<std::uint8_t>(block.size() & 0xFF));
        data.push_back(static_cast<std::uint8_t>((block.size() >> 8) & 0xFF));
        for (std::uint16_t id : block) {
            data.push_back(static_cast<std::uint8_t>(id & 0xFF));
            data.push_back(static_cast<std::uint8_t>((id >> 8) & 0xFF));
        }
    }
    return data;
}

std::vector<std::uint16_t> range_ids(std::uint16_t first, int count) {
    std::vector<std::uint16_t> ids;
    for (int i = 0; i < count; ++i) {
        ids.push_back(static_cast<std::uint16_t>(first + i));
    }
    return ids;
}

bool rejects(const std::vector<std::uint8_t> &data) {
    try {
        parse_ydc(data.data(), data.size());
        return false;
    } catch (const std::runtime_error &) {
        return true;
    } catch (...) {
        return false;  // must be std::runtime_error, nothing else
    }
}

// Mirrors the three real header patterns observed in 88/88 decks
// (ydc.py docstring: bytes 1..3 take `00 00 00`, `CC CC CC`, `FC 12 00`;
// bytes 4..7 read as a u32 LE timestamp candidate).
const std::vector<std::uint8_t> kHeader = {0xFC, 0x12, 0x00,
                                           0xA0, 0x7B, 0x1F, 0x3C};

}  // namespace

TEST(ydc_parses_header_and_three_length_prefixed_blocks) {
    std::vector<std::uint16_t> main40 = range_ids(1000, 40);
    std::vector<std::uint8_t> data =
        make_ydc(1, kHeader, {main40, {2001, 2002}, {}});
    ParsedDeck deck = parse_ydc(data.data(), data.size());
    CHECK(deck.header ==
          (std::array<std::uint8_t, 7>{0xFC, 0x12, 0x00, 0xA0, 0x7B, 0x1F,
                                       0x3C}));
    CHECK_EQ(deck.timestamp_candidate, 0x3C1F7BA0u);  // bytes 4..7, LE
    CHECK(deck.main_ids == main40);                   // block 0 round-trips
    CHECK_EQ(deck.main_ids.size(), 40u);              // jt decks reach 40..45
    CHECK_EQ(deck.fusion_ids.size(), 2u);             // block 1: fusions
    CHECK_EQ(deck.fusion_ids[0], 2001);
    CHECK_EQ(deck.fusion_ids[1], 2002);
    CHECK(deck.extra_block.empty());  // block 2: empty in yt/kt decks
}

TEST(ydc_parses_non_empty_extra_block_and_variable_main_size) {
    // jt-style: main decks up to 45 cards and a non-empty block 2 whose
    // semantics stay UNKNOWN (ydc.py: 0..15 ids, mixed types).
    std::vector<std::uint16_t> main45 = range_ids(100, 45);
    std::vector<std::uint8_t> data =
        make_ydc(1, kHeader, {main45, {3001}, {4001, 4002, 4003}});
    ParsedDeck deck = parse_ydc(data.data(), data.size());
    CHECK(deck.main_ids == main45);
    CHECK_EQ(deck.main_ids.size(), 45u);
    CHECK_EQ(deck.fusion_ids.size(), 1u);
    CHECK_EQ(deck.fusion_ids[0], 3001);
    CHECK_EQ(deck.extra_block.size(), 3u);  // raw ids, semantics unexposed
    CHECK_EQ(deck.extra_block[0], 4001);
    CHECK_EQ(deck.extra_block[2], 4003);
}

TEST(ydc_rejects_truncated_header) {
    std::vector<std::uint8_t> data =
        make_ydc(1, kHeader, {range_ids(1, 40), {}, {}});
    data.resize(9);  // ydc.py MIN_SIZE is 10
    CHECK(rejects(data));
    std::vector<std::uint8_t> tiny(5, 0x01);
    CHECK(rejects(tiny));
}

TEST(ydc_rejects_version_other_than_one) {
    std::vector<std::uint8_t> data =
        make_ydc(2, kHeader, {range_ids(1, 40), {}, {}});
    CHECK(rejects(data));
}

TEST(ydc_rejects_truncated_final_u16_and_block_overruns) {
    std::vector<std::uint8_t> odd =
        make_ydc(1, kHeader, {range_ids(1, 40), {}, {}});
    odd.push_back(0x07);  // stray trailing byte: odd stream end
    CHECK(rejects(odd));
    // Block count claims 40 ids but the payload stops one u16 short.
    std::vector<std::uint8_t> short_block =
        make_ydc(1, kHeader, {range_ids(1, 40), {}, {}});
    short_block.resize(short_block.size() - 2);
    CHECK(rejects(short_block));
    // Count wildly larger than the remaining buffer.
    std::vector<std::uint8_t> overrun = {1, 0xFC, 0x12, 0x00, 0, 0, 0, 0};
    overrun.push_back(0xE8);  // count = 1000 (LE 0x03E8)
    overrun.push_back(0x03);
    overrun.push_back(0x01);  // one id only
    overrun.push_back(0x00);
    CHECK(rejects(overrun));
}

TEST(ydc_rejects_wrong_block_count) {
    std::vector<std::uint8_t> two_blocks =
        make_ydc(1, kHeader, {range_ids(1, 40), {2001}, {}});
    two_blocks.resize(two_blocks.size() - 2);  // drop the empty block 2
    CHECK(rejects(two_blocks));
    std::vector<std::uint8_t> four_blocks = make_ydc(
        1, kHeader, {range_ids(1, 40), {2001}, {4001}, {5001}});
    CHECK(rejects(four_blocks));
}
