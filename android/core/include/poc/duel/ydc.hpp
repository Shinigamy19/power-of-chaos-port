#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace poc::duel {

// Power of Chaos .ydc deck files (T5). C++ port of the Python reference
// decoder tools/pocextract/ydc.py (T2), which reverse-engineered the
// layout empirically and validated it against 88 real decks shipped by
// the three games (85 CPU/player decks inside Data.dat + the 3 player
// Deck.ydc files). The parsing rules below replicate ydc.py exactly:
//
//   byte  0      version/marker: must be 0x01 (88/88 observed decks)
//   bytes 1..7   header, semantics UNKNOWN (bytes 1..3 take three
//                observed patterns: 00 00 00 / CC CC CC / FC 12 00;
//                bytes 4..7 read as a u32 LE Unix timestamp landing in
//                2003-2004 for 87/88 decks - a strong creation-date
//                candidate, but NOT proven, so it is exposed raw)
//   bytes 8..    exactly three length-prefixed blocks until EOF:
//                u16 count, count * u16 card id (little-endian)
//
// Block semantics, by T2's evidence:
// - main_ids   (block 0): the main deck (40 cards in every yt/kt CPU
//               deck; 40..45 observed in jt - never hardcode 40).
// - fusion_ids (block 1): 179/179 entries across all 88 files decode as
//               fusion-type monsters against the game's card_prop.bin.
// - extra_block (block 2): semantics UNKNOWN - only non-empty in jt
//               files (0..15 ids), mixed monster/spell/trap types. Left
//               as a raw id list rather than guessed. (The task brief
//               guessed blocks might not be length-prefixed; ydc.py
//               proves they ARE, and this port mirrors that.)
//
// Card-id validation against a game's id set (ydc.py's optional
// `valid_ids`) is intentionally NOT ported here: deck-to-pool
// membership belongs to the CardPool layer (S8/S10), not to the parser.
struct ParsedDeck {
    std::array<std::uint8_t, 7> header{};  // bytes 1..7, semantics unknown
    std::uint32_t timestamp_candidate{0};  // bytes 4..7 as LE u32 (unproven)
    std::vector<std::uint16_t> main_ids;   // block 0: main deck card ids
    std::vector<std::uint16_t> fusion_ids; // block 1: fusion monster ids
    std::vector<std::uint16_t> extra_block; // block 2: UNKNOWN semantics
};

// Parses a complete .ydc image. Throws std::runtime_error (the ydc.py
// reference raises ValueError in exactly these cases) when:
// - `data` is null, or the file is shorter than ydc.py's MIN_SIZE of 10
//   bytes (version byte + 7 header bytes + the first block count);
// - the version byte is not 1;
// - a block count or block payload is truncated (this includes a stray
//   trailing odd byte after a complete block stream);
// - the stream does not contain exactly three blocks (fewer: truncated;
//   more: trailing garbage).
ParsedDeck parse_ydc(const std::uint8_t *data, std::size_t size);

}  // namespace poc::duel
