#pragma once

#include <cstdint>

namespace poc::duel {

// Card property layout decoded from the Power of Chaos card_prop.bin files
// (32-bit word: attribute 3 | level 4 | type 5 | sub-type 2 | atk 9 | def 9,
// atk/def stored multiplied by 10). Verified against real card data:
// Earthbound Spirit (0xA83064C8) and Blue-Eyes Ultimate Dragon.
enum class Attribute : std::uint8_t {
    Divine = 0,
    Light = 1,
    Dark = 2,
    Water = 3,
    Fire = 4,
    Earth = 5,
    Wind = 6,
};

enum class SubType : std::uint8_t {
    Normal = 0,
    Effect = 1,
    Fusion = 2,
    Ritual = 3,
};

struct CardProps {
    std::uint8_t attribute_raw{0};  // 3 bits; monsters use Attribute values
    std::uint8_t level{0};          // 4 bits
    std::uint8_t type_code{0};      // 5 bits: race 0x01..0x14, 0x15 Trap, 0x16 Spell
    SubType sub_type{SubType::Normal};
    std::uint16_t atk_stored{0};    // 9 bits; real ATK = stored * 10
    std::uint16_t def_stored{0};    // 9 bits; real DEF = stored * 10

    static CardProps decode(std::uint32_t raw);
    static CardProps from_values(Attribute attribute, int level, int type_code,
                                 SubType sub_type, int atk, int def);

    int atk() const { return static_cast<int>(atk_stored) * 10; }
    int def() const { return static_cast<int>(def_stored) * 10; }
    Attribute attribute() const { return static_cast<Attribute>(attribute_raw); }
    bool is_monster() const { return type_code != kTrapType && type_code != kSpellType; }
    bool is_spell() const { return type_code == kSpellType; }
    bool is_trap() const { return type_code == kTrapType; }

    static constexpr std::uint8_t kTrapType = 0x15;
    static constexpr std::uint8_t kSpellType = 0x16;
};

}  // namespace poc::duel
