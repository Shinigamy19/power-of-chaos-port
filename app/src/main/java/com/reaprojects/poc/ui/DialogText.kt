package com.reaprojects.poc.ui

/**
 * Texts of the original's framed prompts (footage `2026-11-12_06-02-49.mp4`).
 */
object DialogText {
    // Verbatim from the footage (`2026-11-12_06-02-49.mp4`, `..._06-05-40.mp4`).
    const val FUSION_TARGET =
        "Selecciona en la lista el Monstruo de Fusi\u00f3n al que deseas hacer la Llamada Especial."
    const val FUSION_MATERIALS =
        "Selecciona los 2 monstruos que deseas usar como material de Fusi\u00f3n."
    const val REVIVE_TARGET = "Selecciona en la lista la carta que deseas designar como objetivo."

    /**
     * Prompts read from `2026-11-12_12-44-46.mp4`, `12-45-56` and `12-48-55`
     * (verbatim, the original's own typo in "realizado" included).
     */
    const val SUMMON_TRAP_PROMPT =
        "\u00a1Tu adversario realizado una Llamada a un monstruo con \u00e9xito! " +
            "\u00bfDeseas activar una carta de Juego R\u00e1pido, M\u00e1gica o de Trampa?"

    /**
     * PLACEHOLDER for the cards whose "Designa ..." text has not been
     * captured yet (Hane-Hane, Armed Ninja, De-Spell, Reinforcements, Castle
     * Walls, Remove Trap, Change of Heart).
     */
    const val DESIGNATE_TARGET = "Designa la carta que deseas como objetivo."
    /** Verbatim dlg_textspa row 0x8a. L58: attribution to card 1074 is UNPROVEN
     *  (the exe's 0x8a is a replay event id, not a dialog id). %s = card name. */
    const val EQUIP_MOVE_TARGET = "Designa a un monstruo para cambiar lugares como objetivo para '%s'."
    const val DESIGNATE_TO_DESTROY = "Designa al monstruo que deseas destruir."
    const val DESIGNATE_FIRST_OWN = "Designa al primero de tus monstruos."
    const val DESIGNATE_SECOND_OWN = "Designa al segundo de tus monstruos."
    /** Verbatim EXE dlg_textspa ids 0x3/0x4/0x5 (tributary choosers). */
    const val FIRST_TRIBUTE = "Selecciona el primer monstruo como Tributo."
    const val SECOND_TRIBUTE = "Selecciona el segundo monstruo como Tributo."
    const val ONE_TRIBUTE = "Selecciona un monstruo como Tributo."
    /** Verbatim EXE dlg_textspa ids 0xe8 and 0xf4. */
    const val UPKEEP_LP = "Para mantener a @2%s@0en el Campo se requieren @3%d LP@0. ¿Deseas pagar esta cantidad?"
    const val HAND_PICK = "Selecciona una carta desde la mano de tu adversario."
    /** Verbatim EXE dlg_textspa ids 0x9 and 0x1d. */
    const val PAY_LP_LOOK_AT_HAND = "¿Deseas pagar @3500LP@ para ver la mano de tu adversario?"
    const val PAY_LP_GENERIC = "¿Deseas pagar @32000LP@0?"
    /** Verbatim EXE dlg_textspa id 0x18: revive-from-graveyard cost prompt. */
    const val REVIVE_FROM_GRAVE_LP = "@2%s@0 ha sido enviado al Cementerio. ¿Deseas pagar @2500LP@0 para regresarlo a tu Baraja?"
    /** Verbatim search/list prompts from the EXE dlg_textspa table. */
    const val DECK_SEARCH_MONSTER = "Selecciona en la lista un monstruo para agregarlo a tu mano desde tu Baraja." // 0x16
    const val SPECIAL_FROM_DECK_OR_HAND = "Selecciona en la lista el monstruo al que quieres hacer Llamada Especial desde tu Baraja o tu mano." // 0x19
    const val SPECIAL_FROM_FUSION_DECK = "Selecciona en la lista el monstruo al que quieres hacer Llamada Especial desde tu Baraja de Fusión." // 0x1a
    const val TO_GRAVE_FROM_FUSION_DECK = "Selecciona en la lista al monstruo que deseas enviar al Cementerio desde tu Baraja de Fusión." // 0x1b
    const val SPECIAL_FROM_DECK_TO_FIELD = "Selecciona en la lista el monstruo al cual deseas hacer la Llamada Especial desde tu Baraja y colocarlo en el Campo." // 0x30
    const val DECK_SEARCH_CARD = "Selecciona en la lista la carta que deseas agregar de tu Baraja a tu mano." // 0x33
    const val DECK_SEARCH_SPELL = "Selecciona en la lista la carta Mágica que deseas agregar a tu mano desde la Baraja." // 0x3c
    const val EQUIP_HOST_PROMPT = "Selecciona al monstruo que deseas equipar con %s." // 0x43
    const val GRAVE_REMOVE_PROMPT = "Selecciona en la lista la carta que deseas retirar del Cementerio." // 0x56
    const val FUSION_MATERIAL_PROMPT = "Selecciona en la lista el monstruo que deseas agregar a tu mano como monstruo material de Fusión." // 0x58
    const val REMOVED_TO_GRAVE_PROMPT = "Selecciona en la lista la carta fuera de juego que deseas devolver al Cementerio." // 0x5a
    /** Verbatim phase-button / chain labels from the exe table. */
    const val STANDBY_COMPLETE = "¿Completar la @2Standby Phase@0?" // 0xe7
    const val ENTER_BATTLE = "Entrar en @3Battle Phase@0" // 0x136
    const val CONTINUE_BATTLE = "Continuar Battle Phase" // 0x138
    const val CONTINUE_MAIN = "Continuar Main Phase" // 0x139
    const val ADVANCE_MAIN2 = "Avanzar a la Main Phase 2" // 0x13a
    const val CHAIN_RESOLVING = "Cadena: Resolviendo" // 0x3f3
    /** Verbatim special-summon / control-transfer prompts from the exe table. */
    const val SPECIAL_SUMMON_PROMPT = "¿Deseas una Llamada Especial @2%s@0 para el Campo?" // 0xd
    const val SPECIAL_NEXT_STANDBY_LP = "¿Deseas pagar @31000LP@0 para la Llamada Especial @2%s@0en tu próxima Standby Phase?" // 0x48
    const val TRANSFER_CONTROL_LP = "¿Deseas pagar @3500LP@0 y transferir a tu adversario el control de %s?" // 0xe4
    /** Verbatim dlg_textspa row 0xf7 (only proven chooser dlg id; unattributed). */
    const val DISPLAY_POSITION_PROMPT = "Selecciona la posición de visualización de la carta." // 0xf7
    const val DESIGNATE_RIVAL_TO_DESTROY = "Designa al monstruo del adversario que deseas destruir."
    const val POSITION = "Selecciona la posici\u00f3n de visualizaci\u00f3n de la carta."

    /**
     * "Para Llamar a este monstruo se requiere 1 Tributo. \u00bfDeseas Llamar?" -
     * the singular form is verbatim from the footage; the plural is the
     * natural Spanish agreement (assumption: no two-tribute dialog was filmed).
     */
    fun tribute(count: Int): String =
        if (count == 1) {
            "Para Llamar a este monstruo se requiere 1 Tributo. \u00bfDeseas Llamar?"
        } else {
            "Para Llamar a este monstruo se requieren $count Tributos. \u00bfDeseas Llamar?"
        }
}
