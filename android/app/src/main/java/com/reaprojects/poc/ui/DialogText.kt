package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

/**
 * Texts of the original's framed prompts (footage `2026-11-12_06-02-49.mp4`).
 */
object DialogText {
    // Verbatim from the footage (`2026-11-12_06-02-49.mp4`, `..._06-05-40.mp4`).
    val FUSION_TARGET: String get() =
        tr("Selecciona en la lista el Monstruo de Fusión al que deseas hacer la Llamada Especial.")
    val FUSION_MATERIALS: String get() =
        tr("Selecciona los 2 monstruos que deseas usar como material de Fusión.")
    val REVIVE_TARGET: String get() = tr("Selecciona en la lista la carta que deseas designar como objetivo.")

    /**
     * Prompts read from `2026-11-12_12-44-46.mp4`, `12-45-56` and `12-48-55`
     * (verbatim, the original's own typo in "realizado" included).
     */
    val SUMMON_TRAP_PROMPT: String get() =
        tr("¡Tu adversario realizado una Llamada a un monstruo con éxito! ¿Deseas activar una carta de Juego Rápido, Mágica o de Trampa?")

    /**
     * PLACEHOLDER for the cards whose "Designa ..." text has not been
     * captured yet (Hane-Hane, Armed Ninja, De-Spell, Reinforcements, Castle
     * Walls, Remove Trap, Change of Heart).
     */
    val DESIGNATE_TARGET: String get() = tr("Designa la carta que deseas como objetivo.")
    /** Verbatim dlg_textspa row 0x8a. L58: attribution to card 1074 is UNPROVEN
     *  (the exe's 0x8a is a replay event id, not a dialog id). %s = card name. */
    val EQUIP_MOVE_TARGET: String get() = tr("Designa a un monstruo para cambiar lugares como objetivo para '%s'.")
    val DESIGNATE_TO_DESTROY: String get() = tr("Designa al monstruo que deseas destruir.")
    val DESIGNATE_FIRST_OWN: String get() = tr("Designa al primero de tus monstruos.")
    val DESIGNATE_SECOND_OWN: String get() = tr("Designa al segundo de tus monstruos.")
    /** Verbatim EXE dlg_textspa ids 0x3/0x4/0x5 (tributary choosers). */
    val FIRST_TRIBUTE: String get() = tr("Selecciona el primer monstruo como Tributo.")
    val SECOND_TRIBUTE: String get() = tr("Selecciona el segundo monstruo como Tributo.")
    val ONE_TRIBUTE: String get() = tr("Selecciona un monstruo como Tributo.")
    /** Verbatim EXE dlg_textspa ids 0xe8 and 0xf4. */
    val UPKEEP_LP: String get() = tr("Para mantener a @2%s@0en el Campo se requieren @3%d LP@0. ¿Deseas pagar esta cantidad?")
    val HAND_PICK: String get() = tr("Selecciona una carta desde la mano de tu adversario.")
    /** Verbatim EXE dlg_textspa ids 0x9 and 0x1d. */
    val PAY_LP_LOOK_AT_HAND: String get() = tr("¿Deseas pagar @3500LP@ para ver la mano de tu adversario?")
    val PAY_LP_GENERIC: String get() = tr("¿Deseas pagar @32000LP@0?")
    /** Verbatim EXE dlg_textspa id 0x18: revive-from-graveyard cost prompt. */
    val REVIVE_FROM_GRAVE_LP: String get() = tr("@2%s@0 ha sido enviado al Cementerio. ¿Deseas pagar @2500LP@0 para regresarlo a tu Baraja?")
    /** Verbatim search/list prompts from the EXE dlg_textspa table. */
    val DECK_SEARCH_MONSTER: String get() = tr("Selecciona en la lista un monstruo para agregarlo a tu mano desde tu Baraja.") // 0x16
    val SPECIAL_FROM_DECK_OR_HAND: String get() = tr("Selecciona en la lista el monstruo al que quieres hacer Llamada Especial desde tu Baraja o tu mano.") // 0x19
    val SPECIAL_FROM_FUSION_DECK: String get() = tr("Selecciona en la lista el monstruo al que quieres hacer Llamada Especial desde tu Baraja de Fusión.") // 0x1a
    val TO_GRAVE_FROM_FUSION_DECK: String get() = tr("Selecciona en la lista al monstruo que deseas enviar al Cementerio desde tu Baraja de Fusión.") // 0x1b
    val SPECIAL_FROM_DECK_TO_FIELD: String get() = tr("Selecciona en la lista el monstruo al cual deseas hacer la Llamada Especial desde tu Baraja y colocarlo en el Campo.") // 0x30
    val DECK_SEARCH_CARD: String get() = tr("Selecciona en la lista la carta que deseas agregar de tu Baraja a tu mano.") // 0x33
    val DECK_SEARCH_SPELL: String get() = tr("Selecciona en la lista la carta Mágica que deseas agregar a tu mano desde la Baraja.") // 0x3c
    val EQUIP_HOST_PROMPT: String get() = tr("Selecciona al monstruo que deseas equipar con %s.") // 0x43
    val GRAVE_REMOVE_PROMPT: String get() = tr("Selecciona en la lista la carta que deseas retirar del Cementerio.") // 0x56
    val FUSION_MATERIAL_PROMPT: String get() = tr("Selecciona en la lista el monstruo que deseas agregar a tu mano como monstruo material de Fusión.") // 0x58
    val REMOVED_TO_GRAVE_PROMPT: String get() = tr("Selecciona en la lista la carta fuera de juego que deseas devolver al Cementerio.") // 0x5a
    /** Verbatim phase-button / chain labels from the exe table. */
    val STANDBY_COMPLETE: String get() = tr("¿Completar la @2Standby Phase@0?") // 0xe7
    val ENTER_BATTLE: String get() = tr("Entrar en @3Battle Phase@0") // 0x136
    val CONTINUE_BATTLE: String get() = tr("Continuar Battle Phase") // 0x138
    val CONTINUE_MAIN: String get() = tr("Continuar Main Phase") // 0x139
    val ADVANCE_MAIN2: String get() = tr("Avanzar a la Main Phase 2") // 0x13a
    val CHAIN_RESOLVING: String get() = tr("Cadena: Resolviendo") // 0x3f3
    /** Verbatim special-summon / control-transfer prompts from the exe table. */
    val SPECIAL_SUMMON_PROMPT: String get() = tr("¿Deseas una Llamada Especial @2%s@0 para el Campo?") // 0xd
    val SPECIAL_NEXT_STANDBY_LP: String get() = tr("¿Deseas pagar @31000LP@0 para la Llamada Especial @2%s@0en tu próxima Standby Phase?") // 0x48
    val TRANSFER_CONTROL_LP: String get() = tr("¿Deseas pagar @3500LP@0 y transferir a tu adversario el control de %s?") // 0xe4
    /** Verbatim dlg_textspa row 0xf7 (only proven chooser dlg id; unattributed). */
    val DISPLAY_POSITION_PROMPT: String get() = tr("Selecciona la posición de visualización de la carta.") // 0xf7
    val DESIGNATE_RIVAL_TO_DESTROY: String get() = tr("Designa al monstruo del adversario que deseas destruir.")
    val POSITION: String get() = tr("Selecciona la posición de visualización de la carta.")

    /**
     * "Para Llamar a este monstruo se requiere 1 Tributo. \u00bfDeseas Llamar?" -
     * the singular form is verbatim from the footage; the plural is the
     * natural Spanish agreement (assumption: no two-tribute dialog was filmed).
     */
    fun tribute(count: Int): String =
        if (count == 1) {
            tr("Para Llamar a este monstruo se requiere 1 Tributo. ¿Deseas Llamar?")
        } else {
            tr("Para Llamar a este monstruo se requieren %s Tributos. ¿Deseas Llamar?", count)
        }
}
