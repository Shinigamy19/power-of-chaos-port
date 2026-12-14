package com.reaprojects.poc.data

import com.reaprojects.poc.engine.EngineBridge
import com.reaprojects.poc.engine.MiniJson
import com.reaprojects.poc.ui.Games
import java.io.File
import java.util.Random

/**
 * One card record from the bundle's catalog.json (fields as emitted by
 * tools/pocextract/packbuild.py: id, name, description, attribute,
 * level, type_code, sub_type, atk, def, set).
 *
 * `description` is the SPANISH text (T11a/L27: decoded from
 * card_descspa.bin; the English original lives in `description_en`,
 * unused here). `name_es` is the SPANISH name (S19.35: from
 * card_namespa.bin; the original Spanish build shows these in every
 * text UI while the card art itself stays English). Defaulted so
 * existing constructors stay source-compatible.
 */
data class CatalogCard(
    val id: Int,
    val name: String,
    val attribute: String,
    val level: Int,
    val typeCode: String,
    val subType: String,
    val atk: Int,
    val def: Int,
    val description: String = "",
    /**
     * S15.6/T76: the 3-bit spell/trap subtype the original stores in bits
     * 17..19 of the card property (`Normal`, `Counter`, `Field`, `Equip`,
     * `Quick`, `Continuous`, `Ritual`). Empty for monsters and for bundles
     * built before the field existed.
     */
    val spellTrapType: String = "",
    /** S19.35: Spanish display name; blank = untranslated (fall back to [name]). */
    val nameEs: String = "",
)

/** The expected content-pack folder is missing on this device. */
class PackMissingException(message: String) : Exception(message)

/**
 * Loads one game's content bundle, trying each root in order (the folder the
 * pipeline emits into `assets-built/<game>`; on-device the same contents are
 * placed in `<external files>/<game>/` or — where scoped storage hides
 * Android/data from adb — in `<internal files>/<game>/` via run-as).
 *
 * Bundle layout (packbuild.py): manifest.json, pools.bin (u16 count + per
 * record u16 id + u8 games mask), catalog.json (flat array of decoded card
 * records), cards/<id>[_mini].bmp|png plus cards/back[_mini].bmp (T11e:
 * the official card back), decks/**/*.ydc - plus the T24 starter
 * `player.ydc` at the pack root (placed from the game's own Deck.ydc;
 * see [Pack.playerDeck]).
 */
class PackRepository(private val roots: List<File>, private val engine: EngineBridge) {

    constructor(root: File, engine: EngineBridge) : this(listOf(root), engine)

    class Pack(
        val game: String,
        val catalog: List<CatalogCard>,
        val poolsBin: ByteArray,
        /** decks/**/*.ydc that the engine's .ydc parser accepts. */
        val deckFiles: List<File>,
        /**
         * T24 (S12.2): the game's own starter deck - `<pack>/player.ydc`,
         * present only when it PARSES as a real 40-60 card deck and every
         * main id is in this game's forward-only pool (the pack's own
         * pools.bin + [Games.bit]). Null = no usable starter shipped, so
         * the caller falls back to a random bundle deck as before.
         */
        val playerDeck: ByteArray? = null,
    )

    fun packDir(game: String): File {
        val found = roots.firstOrNull { root ->
            val dir = File(root, game)
            File(dir, "catalog.json").isFile && File(dir, "pools.bin").isFile
        }
        return if (found != null) File(found, game) else File(roots.first(), game)
    }

    /**
     * The official card-back file of [game]'s bundle (T11e): `cards/back.bmp`
     * (200x290 full) or `cards/back_mini.bmp` (50x72), which packbuild.py
     * emits from each game's own `card_ura.bmp`. `.bmp` first, then `.png`
     * (same extension order as the card-art decoders). When the requested
     * pack ships no back, any OTHER installed pack is scanned before giving
     * up — the three games' backs are byte-identical (sha256-verified in
     * T11e), so that yields correct art rather than none. Null = no pack
     * ships the back (pre-T11e bundle): the screens fall back to their
     * documented procedural back art.
     */
    fun cardBackFile(game: String, mini: Boolean): File? =
        findCardBack(roots, game, mini)

    fun load(game: String): Pack {
        val dir = packDir(game)
        val catalogFile = File(dir, "catalog.json")
        val poolsFile = File(dir, "pools.bin")
        if (!catalogFile.isFile || !poolsFile.isFile) {
            val candidates = roots.joinToString(" | ") { File(it, game).absolutePath }
            throw PackMissingException(
                GameText.tr(
                    "Faltan los archivos de %s. Cargalos con Sincronizar > Cargar archivos, o copialos en: %s",
                    game,
                    candidates,
                ),
            )
        }
        GameText.load(dir)
        val catalog = CatalogJson.localize(
            CatalogJson.parse(catalogFile.readText(Charsets.UTF_8)),
            File(dir, "text/cards_${GameLanguage.current.code}.json"),
        )
        val poolsBin = poolsFile.readBytes()
        val decksDir = File(dir, "decks")
        val deckFiles = if (decksDir.isDirectory) {
            decksDir.walkTopDown()
                .filter { it.isFile && it.extension.equals("ydc", ignoreCase = true) }
                .filter { file -> isParseableDeck(file.readBytes()) }
                .toList()
        } else {
            emptyList()
        }
        // T24 (S12.2): the pack's starter deck (the game's own Deck.ydc
        // placed at the pack root). Only shipped when legal for THIS
        // game - the KT installer proves why: its Deck.ydc is byte-
        // identical to JT's and 27 of its 42 cards sit outside kaiba's
        // pool, so an unvalidated "starter" could never duel.
        val playerFile = File(dir, "player.ydc")
        val playerDeck = if (playerFile.isFile) {
            val raw = playerFile.readBytes()
            if (isLegalStarter(game, raw, poolsBin)) raw else null
        } else {
            null
        }
        return Pack(game, catalog, poolsBin, deckFiles, playerDeck)
    }

    /**
     * T24: a usable starter = parses, has a full 40-60 card main deck,
     * and every main id is present in [poolsBin] with [Games.bit] set
     * (the same forward-only membership the saved-deck validator uses;
     * the original lets you own more than 3 copies, so the saved-deck
     * 3-copy cap deliberately does NOT apply to the game's own deck).
     */
    private fun isLegalStarter(game: String, raw: ByteArray, poolsBin: ByteArray): Boolean {
        val packed = runCatching { engine.parseYdc(raw) }.getOrElse { return false }
        if (packed.size < 4) return false
        val mainCount = (packed[0].toInt() and 0xFF) or ((packed[1].toInt() and 0xFF) shl 8)
        if (mainCount < 40 || mainCount > 60) return false
        val masks = poolsMasks(poolsBin)
        if (masks.isEmpty()) return false
        val bit = Games.bit(game)
        repeat(mainCount) { i ->
            val at = 2 + 2 * i
            if (at + 1 >= packed.size) return false
            val id = (packed[at].toInt() and 0xFF) or ((packed[at + 1].toInt() and 0xFF) shl 8)
            val mask = masks[id] ?: return false
            if (mask and bit == 0) return false
        }
        return true
    }

    private fun isParseableDeck(raw: ByteArray): Boolean {
        val packed = runCatching { engine.parseYdc(raw) }.getOrElse { return false }
        if (packed.size < 4) return false
        val mainCount = (packed[0].toInt() and 0xFF) or ((packed[1].toInt() and 0xFF) shl 8)
        return mainCount > 0
    }

    /** One opponent deck for a duel: random bundle deck, else the synthetic fallback. */
    fun opponentDeck(pack: Pack, random: Random): ByteArray =
        if (pack.deckFiles.isNotEmpty()) {
            pack.deckFiles[random.nextInt(pack.deckFiles.size)].readBytes()
        } else {
            syntheticDeck(pack.catalog)
        }

    companion object {

        private val ATTRIBUTE_CODES = mapOf(
            "Divine" to 0, "Light" to 1, "Dark" to 2, "Water" to 3,
            "Fire" to 4, "Earth" to 5, "Wind" to 6,
        )

        // Reverse of tools/pocextract/cards.py TYPE_NAMES (5-bit type code).
        private val TYPE_CODES = mapOf(
            "Dragon" to 1, "Zombie" to 2, "Fiend" to 3, "Pyro" to 4,
            "Sea-Serpent" to 5, "Rock" to 6, "Machine" to 7, "Fish" to 8,
            "Dinosaur" to 9, "Insect" to 10, "Beast" to 11, "Beast-Warrior" to 12,
            "Plant" to 13, "Aqua" to 14, "Warrior" to 15, "Winged-Beast" to 16,
            "Fairy" to 17, "Spellcaster" to 18, "Thunder" to 19, "Reptile" to 20,
            "Trap" to 21, "Spell" to 22, "Divine-Beast" to 24,
        )

        private val SUBTYPE_CODES = mapOf(
            "Normal" to 0, "Effect" to 1, "Fusion" to 2, "Ritual" to 3,
        )

        /**
         * Re-encodes one catalog.json record into the documented u32
         * property word the engine decodes with CardProps::decode:
         * attribute@29..31 | level@25..28 | type@20..24 | sub-type@18..19 |
         * ATK/10@9..17 | DEF/10@0..8.
         *
         * Lossy by design (documented assumption): the 3-bit spell/trap
         * sub-type of bits 17..19 is not present in catalog.json and is
         * emitted as 0 — the engine only keys on the 5-bit type code
         * (21=Trap, 22=Spell). Unknown attribute/type/subtype strings map
         * to 0.
         */
        fun encodePropWord(card: CatalogCard): Int {
            val attribute = ATTRIBUTE_CODES[card.attribute] ?: 0
            val level = card.level.coerceIn(0, 0xF)
            val type = TYPE_CODES[card.typeCode] ?: 0
            val subType = SUBTYPE_CODES[card.subType] ?: 0
            val atk = (card.atk / 10).coerceIn(0, 0x1FF)
            val def = (card.def / 10).coerceIn(0, 0x1FF)
            return (attribute shl 29) or (level shl 25) or (type shl 20) or
                (subType shl 18) or (atk shl 9) or def
        }

        /** Parallel id/propWord arrays for EngineBridge.setCatalog. */
        fun catalogArrays(catalog: List<CatalogCard>): Pair<IntArray, IntArray> {
            val ids = IntArray(catalog.size) { catalog[it].id }
            val props = IntArray(catalog.size) { encodePropWord(catalog[it]) }
            return ids to props
        }

        /**
         * Parses the bundle's pools.bin (u16 count + per record u16 id +
         * u8 games mask) into id -> mask (bit0 yugi, bit1 kaiba, bit2
         * joey). A truncated or malformed payload yields an empty map —
         * never a partial one that could validate a deck by accident.
         */
        fun poolsMasks(poolsBin: ByteArray): Map<Int, Int> {
            if (poolsBin.size < 2) return emptyMap()
            val count = (poolsBin[0].toInt() and 0xFF) or ((poolsBin[1].toInt() and 0xFF) shl 8)
            if (poolsBin.size != 2 + 3 * count) return emptyMap()
            val out = LinkedHashMap<Int, Int>(count)
            for (i in 0 until count) {
                val off = 2 + 3 * i
                val id = (poolsBin[off].toInt() and 0xFF) or
                    ((poolsBin[off + 1].toInt() and 0xFF) shl 8)
                out[id] = poolsBin[off + 2].toInt() and 0xFF
            }
            return out
        }

        /**
         * Locates a bundle's official card-back file (T11e): `cards/back.bmp`
         * (200x290) / `cards/back_mini.bmp` (50x72), emitted by packbuild.py
         * from each game's own `card_ura.bmp`. Probes `.bmp` first, then
         * `.png` — the same extension order as the card-art decoders.
         *
         * With [game] set, that pack's own copies win (roots in order);
         * when it ships none (pre-T11e bundle) or [game] is null, every
         * installed pack is scanned instead — the three games' backs are
         * byte-identical (sha256-verified in T11e), so a caller without
         * pack context (the duel view) still resolves correct art. Null =
         * no pack ships the back; callers fall back to procedural art.
         */
        fun findCardBack(roots: List<File>, game: String?, mini: Boolean): File? {
            // Base name WITHOUT extension: probe appends .bmp then .png
            // (the same extension dance as the card-art decoders).
            val base = if (mini) "back_mini" else "back"
            fun probe(dir: File): File? {
                for (ext in arrayOf("webp", "bmp", "png")) {
                    val candidate = File(File(dir, "cards"), "$base.$ext")
                    if (candidate.isFile) return candidate
                }
                return null
            }
            if (game != null) {
                for (root in roots) probe(File(root, game))?.let { return it }
            }
            for (root in roots) {
                val packs = root.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }
                    ?: continue
                for (dir in packs) probe(dir)?.let { return it }
            }
            return null
        }

        /**
         * T11e back-size rule: true when the mini back (50x72 native) can
         * fill a draw slot of [slotWidth] x [slotHeight] frame px WITHOUT
         * upscaling (fit-center scale <= 1) — piles (50x72) and the
         * opponent hand (67x60, height-limited to 0.83) use it. Larger
         * slots like the field zones (77.4x96) would scale the mini 1.33x
         * into blur, so they get the full 200x290 back instead.
         */
        fun preferMiniBack(slotWidth: Float, slotHeight: Float): Boolean {
            val fitCenterScale = minOf(
                slotWidth / BACK_MINI_WIDTH,
                slotHeight / BACK_MINI_HEIGHT,
            )
            return fitCenterScale <= 1f
        }

        /** Native size (frame px) of the official mini card back (T11e). */
        const val BACK_MINI_WIDTH = 50f
        const val BACK_MINI_HEIGHT = 72f

        /**
         * Merges mask maps from several packs (same id: masks OR-ed).
         * Used by the collection screen: one pack's pools.bin only holds
         * that pack's pool, so foreign-card masks come from the union of
         * the available packs.
         */
        fun unionMasks(maps: List<Map<Int, Int>>): Map<Int, Int> {
            val out = LinkedHashMap<Int, Int>()
            for (map in maps) {
                for ((id, mask) in map) out[id] = (out[id] ?: 0) or mask
            }
            return out
        }

        /**
         * Fallback 40-card deck when a bundle ships no parseable deck: the
         * catalog's highest-ATK monsters first, cycling (documented T6a
         * simplification).
         */
        fun syntheticDeck(catalog: List<CatalogCard>): ByteArray {
            val monsters = catalog
                .filter { TYPE_CODES[it.typeCode] != null && it.typeCode != "Spell" && it.typeCode != "Trap" }
                .sortedWith(compareByDescending<CatalogCard> { it.atk }.thenBy { it.id })
            require(monsters.isNotEmpty()) { "catalog has no monsters for a fallback deck" }
            val ids = IntArray(40) { monsters[it % monsters.size].id }
            return ydcBytes(ids)
        }

        /** Builds a minimal valid .ydc (version 1, 7 header zeros, 3 blocks). */
        fun ydcBytes(mainIds: IntArray): ByteArray {
            val out = ByteArray(8 + 2 + 2 * mainIds.size + 2 + 2)
            out[0] = 1
            var p = 8
            out[p++] = (mainIds.size and 0xFF).toByte()
            out[p++] = ((mainIds.size shr 8) and 0xFF).toByte()
            for (id in mainIds) {
                out[p++] = (id and 0xFF).toByte()
                out[p++] = ((id shr 8) and 0xFF).toByte()
            }
            return out
        }
    }
}

/** Parses the bundle's catalog.json (flat array of card records). */
object CatalogJson {

    /** Names and descriptions in the language of [texts]; unchanged when the pack has none. */
    fun localize(catalog: List<CatalogCard>, texts: File): List<CatalogCard> {
        if (!texts.isFile) return catalog
        val byId = MiniJson.parse(texts.readText(Charsets.UTF_8)) as? Map<*, *> ?: return catalog
        return catalog.map { card ->
            val entry = byId[card.id.toString()] as? List<*> ?: return@map card
            val name = entry.getOrNull(0) as? String ?: return@map card
            val description = (entry.getOrNull(1) as? String).orEmpty().ifBlank { card.description }
            card.copy(name = name, nameEs = name, description = description)
        }
    }


    fun parse(text: String): List<CatalogCard> {
        val array = MiniJson.parse(text) as? List<*>
            ?: throw IllegalArgumentException("catalog.json: root is not an array")
        return array.map { element ->
            val obj = element as? Map<*, *>
                ?: throw IllegalArgumentException("catalog.json: entry is not an object")
            fun int(key: String): Int = (obj[key] as? Number)?.toInt()
                ?: throw IllegalArgumentException("catalog.json: missing numeric '$key'")
            fun str(key: String): String = obj[key] as? String
                ?: throw IllegalArgumentException("catalog.json: missing string '$key'")
            CatalogCard(
                id = int("id"),
                name = str("name"),
                attribute = str("attribute"),
                level = int("level"),
                typeCode = str("type_code"),
                subType = str("sub_type"),
                atk = int("atk"),
                def = int("def"),
                // S11.7/T11a: `description` is Spanish; tolerate older
                // bundles that shipped without it.
                description = obj["description"] as? String ?: "",
                // S15.6/T76: older bundles have no spell_trap_type.
                spellTrapType = obj["spell_trap_type"] as? String ?: "",
                // S19.35: older bundles have no name_es (fall back to English).
                nameEs = obj["name_es"] as? String ?: "",
            )
        }
    }
}
