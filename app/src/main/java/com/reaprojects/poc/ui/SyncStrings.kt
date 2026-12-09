package com.reaprojects.poc.ui

/** Copy of the sync panel, in the same five languages as [SelectStrings]. */
data class SyncStrings(
    val sync: String,
    val loadFiles: String,
    val howTo: String,
    val save: String,
    val restore: String,
    val working: String,
    val installed: String,
    val saved: String,
    val restored: String,
    val failed: String,
    val overwrite: String,
    val guide: String,
) {
    companion object {
        private const val COMMAND = "python make_packs.py"

        private val BY_CODE = mapOf(
            "es" to SyncStrings(
                "Sincronizar", "Cargar archivos del juego", "Cómo conseguir los archivos",
                "Guardar progreso (Drive)", "Restaurar progreso", "Trabajando…", "Instalado",
                "Progreso guardado", "Progreso restaurado", "No se pudo: el archivo no es válido",
                "Esto reemplaza tu colección, mazos y racha actuales.",
                "Necesitás tu propia copia de los juegos originales para PC. Esta app no incluye ni descarga archivos del juego.\n\n" +
                    "1. Instalá el juego original en tu PC.\n" +
                    "2. Instalá Python 3 y bajá este proyecto.\n" +
                    "3. En la carpeta power-of-chaos-android/tools ejecutá:\n   $COMMAND\n" +
                    "   (si instalaste en otra ruta: $COMMAND --install \"RUTA\")\n" +
                    "4. Se crean poc-packs/poc-yugi.zip, poc-kaiba.zip y poc-joey.zip.\n" +
                    "5. Pasalos al teléfono (cable USB o Drive).\n" +
                    "6. Acá tocá Sincronizar > Cargar archivos del juego y elegilos.\n\n" +
                    "Progreso: en Guardar elegí Drive en el selector; en otro teléfono usá Restaurar.",
            ),
            "en" to SyncStrings(
                "Sync", "Load game files", "How to get the files",
                "Save progress (Drive)", "Restore progress", "Working…", "Installed",
                "Progress saved", "Progress restored", "Failed: that file is not valid",
                "This replaces your current collection, decks and streak.",
                "You need your own copy of the original PC games. This app does not include or download game files.\n\n" +
                    "1. Install the original game on your PC.\n" +
                    "2. Install Python 3 and download this project.\n" +
                    "3. In power-of-chaos-android/tools run:\n   $COMMAND\n" +
                    "   (installed elsewhere: $COMMAND --install \"PATH\")\n" +
                    "4. It creates poc-packs/poc-yugi.zip, poc-kaiba.zip and poc-joey.zip.\n" +
                    "5. Copy them to the phone (USB cable or Drive).\n" +
                    "6. Here, tap Sync > Load game files and pick them.\n\n" +
                    "Progress: when saving, choose Drive in the file picker; on another phone use Restore.",
            ),
            "fr" to SyncStrings(
                "Synchroniser", "Charger les fichiers du jeu", "Comment obtenir les fichiers",
                "Sauvegarder la progression (Drive)", "Restaurer la progression", "En cours…", "Installé",
                "Progression sauvegardée", "Progression restaurée", "Échec : fichier non valide",
                "Ceci remplace votre collection, vos decks et votre série actuels.",
                "Il vous faut votre propre copie des jeux PC originaux. L'application n'inclut ni ne télécharge aucun fichier du jeu.\n\n" +
                    "1. Installez le jeu original sur votre PC.\n" +
                    "2. Installez Python 3 et téléchargez ce projet.\n" +
                    "3. Dans power-of-chaos-android/tools lancez :\n   $COMMAND\n" +
                    "   (installé ailleurs : $COMMAND --install \"CHEMIN\")\n" +
                    "4. Cela crée poc-packs/poc-yugi.zip, poc-kaiba.zip et poc-joey.zip.\n" +
                    "5. Copiez-les sur le téléphone (câble USB ou Drive).\n" +
                    "6. Ici, touchez Synchroniser > Charger les fichiers du jeu.\n\n" +
                    "Progression : choisissez Drive à la sauvegarde ; sur un autre téléphone, Restaurer.",
            ),
            "de" to SyncStrings(
                "Synchronisieren", "Spieldateien laden", "So bekommst du die Dateien",
                "Fortschritt sichern (Drive)", "Fortschritt wiederherstellen", "Läuft…", "Installiert",
                "Fortschritt gesichert", "Fortschritt wiederhergestellt", "Fehlgeschlagen: ungültige Datei",
                "Das ersetzt deine aktuelle Sammlung, Decks und Siegesserie.",
                "Du brauchst deine eigene Kopie der originalen PC-Spiele. Die App enthält keine Spieldateien und lädt keine herunter.\n\n" +
                    "1. Installiere das Originalspiel auf deinem PC.\n" +
                    "2. Installiere Python 3 und lade dieses Projekt herunter.\n" +
                    "3. Führe in power-of-chaos-android/tools aus:\n   $COMMAND\n" +
                    "   (anderer Ort: $COMMAND --install \"PFAD\")\n" +
                    "4. Es entstehen poc-packs/poc-yugi.zip, poc-kaiba.zip und poc-joey.zip.\n" +
                    "5. Kopiere sie aufs Handy (USB-Kabel oder Drive).\n" +
                    "6. Hier: Synchronisieren > Spieldateien laden.\n\n" +
                    "Fortschritt: beim Sichern Drive wählen; auf einem anderen Handy Wiederherstellen.",
            ),
            "it" to SyncStrings(
                "Sincronizza", "Carica i file del gioco", "Come ottenere i file",
                "Salva i progressi (Drive)", "Ripristina i progressi", "In corso…", "Installato",
                "Progressi salvati", "Progressi ripristinati", "Errore: file non valido",
                "Sostituisce la collezione, i deck e la serie attuali.",
                "Ti serve la tua copia dei giochi originali per PC. L'app non include né scarica file di gioco.\n\n" +
                    "1. Installa il gioco originale sul PC.\n" +
                    "2. Installa Python 3 e scarica questo progetto.\n" +
                    "3. In power-of-chaos-android/tools esegui:\n   $COMMAND\n" +
                    "   (installato altrove: $COMMAND --install \"PERCORSO\")\n" +
                    "4. Crea poc-packs/poc-yugi.zip, poc-kaiba.zip e poc-joey.zip.\n" +
                    "5. Copiali sul telefono (cavo USB o Drive).\n" +
                    "6. Qui tocca Sincronizza > Carica i file del gioco.\n\n" +
                    "Progressi: salvando scegli Drive; su un altro telefono usa Ripristina.",
            ),
        )

        fun of(code: String): SyncStrings = BY_CODE.getValue(code)
    }
}
