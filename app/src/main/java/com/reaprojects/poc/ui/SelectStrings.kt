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
    val collection: String,
    val cards: String,
    val filesGoIn: String,
    /** Which won cards each game can use, in [Games.ALL] order. */
    val sharing: List<String>,
) {
    /** The language after this one, wrapping around. */
    fun next(): SelectStrings = ALL[(ALL.indexOf(this) + 1) % ALL.size]

    companion object {
        val ALL = listOf(
            SelectStrings("es", "ENTRAR", "ELEGÍ UN JUEGO", "Opciones", "Sonido ON", "Sonido OFF", "Falta el paquete del juego en", "Colección compartida", "cartas", "Los archivos van en",
                listOf("Ganadas aquí: usables en Kaiba y Joey", "Incluye las cartas de Yugi que ganes", "Incluye cartas de Yugi y Kaiba (Full Deck amplía a todas)")),
            SelectStrings("en", "ENTER", "CHOOSE A GAME", "Options", "Sound ON", "Sound OFF", "Game pack missing in", "Shared collection", "cards", "Files go in",
                listOf("Won here: usable in Kaiba and Joey", "Includes the Yugi cards you win", "Includes Yugi and Kaiba cards (Full Deck unlocks all)")),
            SelectStrings("fr", "ENTRER", "CHOISISSEZ UN JEU", "Options", "Son OUI", "Son NON", "Pack du jeu absent dans", "Collection partagée", "cartes", "Les fichiers vont dans",
                listOf("Gagnées ici : utilisables chez Kaiba et Joey", "Inclut les cartes de Yugi que vous gagnez", "Inclut les cartes de Yugi et Kaiba (Full Deck les ouvre toutes)")),
            SelectStrings("de", "STARTEN", "SPIEL WÄHLEN", "Optionen", "Ton AN", "Ton AUS", "Spielpaket fehlt in", "Gemeinsame Sammlung", "Karten", "Die Dateien gehören in",
                listOf("Hier gewonnen: nutzbar bei Kaiba und Joey", "Enthält deine gewonnenen Yugi-Karten", "Enthält Yugi- und Kaiba-Karten (Full Deck schaltet alle frei)")),
            SelectStrings("it", "ENTRA", "SCEGLI UN GIOCO", "Opzioni", "Audio SÌ", "Audio NO", "Pacchetto di gioco assente in", "Collezione condivisa", "carte", "I file vanno in",
                listOf("Vinte qui: usabili in Kaiba e Joey", "Include le carte di Yugi che vinci", "Include carte di Yugi e Kaiba (Full Deck le sblocca tutte)")),
        )

        /** [code]'s strings; Spanish when unknown or unset. */
        fun of(code: String?): SelectStrings = ALL.firstOrNull { it.code == code } ?: ALL[0]
    }
}
