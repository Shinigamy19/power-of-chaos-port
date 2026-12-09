package com.reaprojects.poc.ui

/** The creator tab of the Info panel, in the five languages. */
data class AboutStrings(
    val games: String,
    val creator: String,
    val madeBy: String,
    val notice: String,
    val github: String,
    val donate: String,
    val donateText: String,
    val donateSoon: String,
    val close: String,
) {
    companion object {
        const val AUTHOR = "Shinigamy19"
        const val AUTHOR_URL = "https://github.com/Shinigamy19"

        /** Empty until there is a real link: the panel then shows no donate button. */
        const val DONATE_URL = ""

        fun of(code: String): AboutStrings = when (code) {
            "en" -> AboutStrings(
                "Games", "Creator", "Made by",
                "Unofficial fan project, not affiliated with or endorsed by Konami. It ships no game files and nothing is sold.",
                "GitHub profile", "Donate",
                "If you enjoy the port you can support its development.",
                "Donation link coming soon.", "Close",
            )
            "fr" -> AboutStrings(
                "Jeux", "Créateur", "Créé par",
                "Projet de fan non officiel, sans lien avec Konami. Aucun fichier du jeu n'est fourni et rien n'est vendu.",
                "Profil GitHub", "Faire un don",
                "Si le portage vous plaît, vous pouvez soutenir son développement.",
                "Lien de don bientôt disponible.", "Fermer",
            )
            "de" -> AboutStrings(
                "Spiele", "Ersteller", "Erstellt von",
                "Inoffizielles Fanprojekt ohne Verbindung zu Konami. Es enthält keine Spieldateien und nichts wird verkauft.",
                "GitHub-Profil", "Spenden",
                "Wenn dir der Port gefällt, kannst du seine Entwicklung unterstützen.",
                "Spendenlink folgt bald.", "Schließen",
            )
            "it" -> AboutStrings(
                "Giochi", "Autore", "Creato da",
                "Progetto amatoriale non ufficiale, senza legami con Konami. Non include file di gioco e nulla è in vendita.",
                "Profilo GitHub", "Dona",
                "Se il port ti piace puoi sostenerne lo sviluppo.",
                "Link per le donazioni in arrivo.", "Chiudi",
            )
            else -> AboutStrings(
                "Juegos", "Creador", "Creado por",
                "Proyecto no oficial hecho por fans, sin relación con Konami. No incluye archivos del juego y no se vende nada.",
                "Perfil de GitHub", "Donar",
                "Si te gusta el port, podés apoyar su desarrollo.",
                "El enlace de donaciones llega pronto.", "Cerrar",
            )
        }
    }
}
