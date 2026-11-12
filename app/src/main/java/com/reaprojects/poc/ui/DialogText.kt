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
