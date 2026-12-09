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
    val close: String,
) {
    companion object {
        const val AUTHOR = "Shinigamy19"
        const val AUTHOR_URL = "https://github.com/Shinigamy19"

        /** The author's public site, used as the contact channel. */
        const val CONTACT_URL = "https://shinigamy19.tech"

        /** Where the panel sends donations: label to link, in display order. */
        val DONATE_CHANNELS = listOf(
            "Cafecito" to "https://cafecito.app/shinigamy19",
            "Mercado Pago" to "https://ceneka.net/mp/d/shinigamy19",
            "PayPal" to "https://www.paypal.me/shinigamy19",
            "Ko-fi" to "https://ko-fi.com/shinigamy19",
            "Patreon" to "https://www.patreon.com/shinigamy19",
        )

        fun of(code: String): AboutStrings = when (code) {
            "en" -> AboutStrings(
                "Games", "Creator", "Made by",
                "Unofficial fan project, not affiliated with or endorsed by Konami. It ships no game files and nothing is sold.",
                "GitHub profile", "Donate",
                "If you enjoy the port you can support its development.",
                "Close",
            )
            "fr" -> AboutStrings(
                "Jeux", "Créateur", "Créé par",
                "Projet de fan non officiel, sans lien avec Konami. Aucun fichier du jeu n'est fourni et rien n'est vendu.",
                "Profil GitHub", "Faire un don",
                "Si le portage vous plaît, vous pouvez soutenir son développement.",
                "Fermer",
            )
            "de" -> AboutStrings(
                "Spiele", "Ersteller", "Erstellt von",
                "Inoffizielles Fanprojekt ohne Verbindung zu Konami. Es enthält keine Spieldateien und nichts wird verkauft.",
                "GitHub-Profil", "Spenden",
                "Wenn dir der Port gefällt, kannst du seine Entwicklung unterstützen.",
                "Schließen",
            )
            "it" -> AboutStrings(
                "Giochi", "Autore", "Creato da",
                "Progetto amatoriale non ufficiale, senza legami con Konami. Non include file di gioco e nulla è in vendita.",
                "Profilo GitHub", "Dona",
                "Se il port ti piace puoi sostenerne lo sviluppo.",
                "Chiudi",
            )
            else -> AboutStrings(
                "Juegos", "Creador", "Creado por",
                "Proyecto no oficial hecho por fans, sin relación con Konami. No incluye archivos del juego y no se vende nada.",
                "Perfil de GitHub", "Donar",
                "Si te gusta el port, podés apoyar su desarrollo.",
                "Cerrar",
            )
        }
    }
}
