package com.reaprojects.poc.ui

/**
 * Texts of the original's framed prompts (footage `2026-11-12_06-02-49.mp4`).
 */
object DialogText {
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
