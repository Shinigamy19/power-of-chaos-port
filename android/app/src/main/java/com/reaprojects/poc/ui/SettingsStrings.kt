package com.reaprojects.poc.ui

/** Copy of the play settings dialog, in the five languages. */
data class SettingsStrings(
    val title: String,
    val aspect: String,
    val stretched: String,
    val original: String,
    val frameRate: String,
    val screen: String,
    val speed: String,
    val quickPlay: String,
    val on: String,
    val off: String,
) {
    companion object {
        fun of(code: String): SettingsStrings = when (code) {
            "en" -> SettingsStrings("Settings", "Aspect", "Stretched", "Original 4:3", "FPS", "Screen", "Speed", "Quick play", "On", "Off")
            "fr" -> SettingsStrings("Réglages", "Format", "Étiré", "4:3 d'origine", "FPS", "Écran", "Vitesse", "Jeu rapide", "Oui", "Non")
            "de" -> SettingsStrings("Einstellungen", "Format", "Gestreckt", "Original 4:3", "FPS", "Bildschirm", "Tempo", "Schnelles Spiel", "An", "Aus")
            "it" -> SettingsStrings("Impostazioni", "Formato", "Allargato", "4:3 originale", "FPS", "Schermo", "Velocità", "Gioco rapido", "Sì", "No")
            else -> SettingsStrings("Ajustes", "Aspecto", "Estirado", "4:3 original", "FPS", "Pantalla", "Velocidad", "Juego rápido", "Sí", "No")
        }
    }
}
