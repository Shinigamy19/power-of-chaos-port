#include "poc/duel/cards.hpp"

namespace poc::duel {

CardProps CardProps::decode(std::uint32_t raw) {
    CardProps props;
    props.attribute_raw = static_cast<std::uint8_t>((raw >> 29) & 0x7);
    props.level = static_cast<std::uint8_t>((raw >> 25) & 0xF);
    props.type_code = static_cast<std::uint8_t>((raw >> 20) & 0x1F);
    props.sub_type = static_cast<SubType>((raw >> 18) & 0x3);
    props.atk_stored = static_cast<std::uint16_t>((raw >> 9) & 0x1FF);
    props.def_stored = static_cast<std::uint16_t>(raw & 0x1FF);
    return props;
}

CardProps CardProps::from_values(Attribute attribute, int level, int type_code,
                                 SubType sub_type, int atk, int def) {
    CardProps props;
    props.attribute_raw = static_cast<std::uint8_t>(attribute);
    props.level = static_cast<std::uint8_t>(level);
    props.type_code = static_cast<std::uint8_t>(type_code);
    props.sub_type = sub_type;
    props.atk_stored = static_cast<std::uint16_t>(atk / 10);
    props.def_stored = static_cast<std::uint16_t>(def / 10);
    return props;
}

}  // namespace poc::duel
