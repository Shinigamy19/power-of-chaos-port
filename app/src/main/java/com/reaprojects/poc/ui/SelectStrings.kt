package com.reaprojects.poc.ui

/** Game-select copy in the five languages the original games ship. */
data class SelectStrings(
    val code: String,
    val enter: String,
    val choose: String,
    val options: String,
    val soundOn: String,
    val soundOff: String,
    val packMissing: String,
) {
    /** The language after this one, wrapping around. */
    fun next(): SelectStrings = ALL[(ALL.indexOf(this) + 1) % ALL.size]

    companion object {
        val ALL = listOf(
            SelectStrings("es", "ENTRAR", "ELEGÍ UN JUEGO", "Opciones", "Sonido ON", "Sonido OFF", "Falta el paquete del juego en"),
            SelectStrings("en", "ENTER", "CHOOSE A GAME", "Options", "Sound ON", "Sound OFF", "Game pack missing in"),
            SelectStrings("fr", "ENTRER", "CHOISISSEZ UN JEU", "Options", "Son OUI", "Son NON", "Pack du jeu absent dans"),
            SelectStrings("de", "STARTEN", "SPIEL WÄHLEN", "Optionen", "Ton AN", "Ton AUS", "Spielpaket fehlt in"),
            SelectStrings("it", "ENTRA", "SCEGLI UN GIOCO", "Opzioni", "Audio SÌ", "Audio NO", "Pacchetto di gioco assente in"),
        )

        /** [code]'s strings; Spanish when unknown or unset. */
        fun of(code: String?): SelectStrings = ALL.firstOrNull { it.code == code } ?: ALL[0]
    }
}
