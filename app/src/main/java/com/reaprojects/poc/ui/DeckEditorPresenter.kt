package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.deck.CardLimits
import com.reaprojects.poc.deck.DeckValidator

/** One row of the deck editor's collection pane. */
data class DeckEditorRow(
    val id: Int,
    val name: String,
    val owned: Int,
    val inDeck: Int,
    /** Unowned pool cards stay VISIBLE (S10 progression display) but disabled. */
    val enabled: Boolean,
)

/** One row of the deck editor's deck pane ("name xN"). */
data class DeckCountRow(val id: Int, val name: String, val count: Int)

/**
 * S11.4 type sections plus the S19.6 Fusion section: the original deck
 * screen groups cards by type ("grillas por tipo con contadores") and
 * keeps the Fusion Deck apart. Spell/Trap come from the catalog's
 * `type_code`; Fusion from `sub_type` (a Fusion monster keeps its normal
 * monster type code, so the type alone is not enough).
 */
enum class DeckSection(val label: String) {
    MONSTER("Monstruos"),
    SPELL("Hechizos"),
    TRAP("Trampas"),
    FUSION("Fusión"),
    SIDE("Lateral"),
}

/**
 * S19.10 the original deck screen's seven kbtn category buttons over the
 * single card pool (`kbtn_all/nor/eff/fus/mag/trp/rit` -> All, Normal,
 * Effect, Fusion, Magic, Trap, Ritual). These filter the BROWSE list;
 * deck piles remain [DeckSection] via [sectionOf] for add routing.
 */
enum class DeckCategory(private val spanish: String) {
    TODAS("Todas"),
    NORMAL("Normal"),
    EFECTO("Efecto"),
    FUSION("Fusión"),
    MAGIA("Magia"),
    TRAMPA("Trampa"),
    RITUAL("Ritual");

    val label: String get() = tr(spanish)
}

/**
 * Pool browse sort keys (the original's `filter_small` button row:
 * atk/def/lev/nam/atr/typ). Stats sort descending, text ascending.
 */
enum class PoolSort {
    NONE, ATK, DEF, LEVEL, NAME, ATTRIBUTE, TYPE,
}

/**
 * L167: the expanded trunk's sort button cycles the seven `icon_sort.bmp`
 * modes in strip order (name, ATK, DEF, race, attribute, level, card
 * number); the icon shows the active mode and the mode survives a filter
 * change, as on the original.
 */
enum class TrunkSort(val iconIndex: Int, private val spanish: String) {
    NAME(0, "nombre"),
    ATK(1, "ATK"),
    DEF(2, "DEF"),
    TYPE(3, "tipo"),
    ATTRIBUTE(4, "atributo"),
    LEVEL(5, "nivel"),
    ID(6, "número de carta");

    val label: String get() = tr(spanish)

    fun next(): TrunkSort = values()[(ordinal + 1) % values().size]
}

/** L170: where a dragged card is released. */
enum class DropZone { DECK, TRUNK, NONE }

/** L170: what a drag does (the original adds and removes cards by drag and drop). */
enum class DragAction { ADD, REMOVE, NONE }

/** Outcome of tapping a card in the collection pane. */
sealed class AddResult {
    data class Added(val deckCounts: Map<Int, Int>) : AddResult()
    /** Rejected with the Spanish message the UI shows as a toast. */
    data class Rejected(val message: String) : AddResult()
}

/**
 * Pure list-building and tap rules of the deck editor (S6/S10);
 * [DeckEditorActivity] only wires these functions to Views.
 */
object DeckEditorPresenter {

    /**
     * Left pane rows: the current game's pool in the given order, filtered
     * by a case-insensitive name query and (optionally) owned-only.
     */
    fun rows(
        poolIds: List<Int>,
        names: Map<Int, String>,
        owned: Map<Int, Int>,
        deckCounts: Map<Int, Int>,
        query: String = "",
        ownedOnly: Boolean = false,
    ): List<DeckEditorRow> {
        val needle = query.trim()
        return poolIds.mapNotNull { id ->
            val ownedCopies = owned[id] ?: 0
            if (ownedOnly && ownedCopies == 0) return@mapNotNull null
            if (needle.isNotEmpty() &&
                !names[id].orEmpty().contains(needle, ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            DeckEditorRow(
                id = id,
                name = names[id] ?: tr("Carta #%s", id),
                owned = ownedCopies,
                inDeck = deckCounts[id] ?: 0,
                enabled = ownedCopies > 0,
            )
        }
    }

    /**
     * Adds one copy of [id], enforcing the owned count and the card's copy
     * limit (3, or the original's own limit list, [CardLimits]) with Spanish
     * messages for the toasts.
     */
    fun add(deckCounts: Map<Int, Int>, owned: Map<Int, Int>, id: Int): AddResult {
        val current = deckCounts[id] ?: 0
        val ownedCopies = owned[id] ?: 0
        return when {
            ownedCopies == 0 -> AddResult.Rejected(tr("No posees esta carta."))
            current >= CardLimits.maxCopies(id) ->
                AddResult.Rejected(
                    tr("Máximo %s copia(s) de esta carta en el mazo.", CardLimits.maxCopies(id)),
                )
            current >= ownedCopies ->
                AddResult.Rejected(tr("Solo posees %s copia(s) de esta carta.", ownedCopies))
            else -> AddResult.Added(deckCounts + (id to current + 1))
        }
    }

    /** Removes one copy; the count reaching zero drops the card. */
    fun remove(deckCounts: Map<Int, Int>, id: Int): Map<Int, Int> {
        val current = deckCounts[id] ?: return deckCounts
        return if (current <= 1) deckCounts - id else deckCounts + (id to current - 1)
    }

    /** Right pane rows in deck insertion order. */
    fun deckRows(names: Map<Int, String>, deckCounts: Map<Int, Int>): List<DeckCountRow> =
        deckCounts.map { (id, count) ->
            DeckCountRow(id, names[id] ?: tr("Carta #%s", id), count)
        }

    // ------------------------------------------------------- type sections (S11.4)

    /**
     * Catalog `type_code`/`sub_type` -> section. A `sub_type` of "Fusion"
     * wins over the type code (S19.6), because a Fusion monster carries an
     * ordinary monster type; "Spell"/"Trap" (exact, any case) select those
     * sections; every other type code (Dragon, Spellcaster, ...) is a
     * monster, so unknown/null types fall back to monsters.
     */
    fun sectionOf(typeCode: String?, subType: String? = null): DeckSection = when {
        subType.equals(DeckValidator.FUSION_SUB_TYPE, ignoreCase = true) -> DeckSection.FUSION
        typeCode.equals("Spell", ignoreCase = true) -> DeckSection.SPELL
        typeCode.equals("Trap", ignoreCase = true) -> DeckSection.TRAP
        else -> DeckSection.MONSTER
    }

    /**
     * Catalog `type_code`/`sub_type` -> kbtn category (S19.10). Ritual and
     * Fusion come from `sub_type` first (a Ritual/Fusion monster keeps a
     * normal monster type code); "Spell"/"Trap" type codes select Magic
     * and Trap ("Magic" is the original's label for spells); an "Effect"
     * sub_type is its own button; every other card is a Normal monster.
     */
    fun categoryOf(typeCode: String?, subType: String? = null): DeckCategory = when {
        subType.equals(DeckValidator.FUSION_SUB_TYPE, ignoreCase = true) -> DeckCategory.FUSION
        subType.equals("Ritual", ignoreCase = true) -> DeckCategory.RITUAL
        typeCode.equals("Spell", ignoreCase = true) -> DeckCategory.MAGIA
        typeCode.equals("Trap", ignoreCase = true) -> DeckCategory.TRAMPA
        subType.equals("Effect", ignoreCase = true) -> DeckCategory.EFECTO
        else -> DeckCategory.NORMAL
    }

    /**
     * One kbtn category's browse rows (S19.10). Delegates to [rows] first so
     * the query / owned-only filter rules stay single-sourced, then keeps the
     * category's ids (pool order preserved). TODAS keeps everything.
     */
    fun categoryRows(
        category: DeckCategory,
        poolIds: List<Int>,
        typeById: Map<Int, String>,
        names: Map<Int, String>,
        owned: Map<Int, Int>,
        deckCounts: Map<Int, Int>,
        query: String = "",
        ownedOnly: Boolean = false,
        subTypeById: Map<Int, String> = emptyMap(),
    ): List<DeckEditorRow> {
        val base = rows(
            poolIds = poolIds, names = names, owned = owned, deckCounts = deckCounts,
            query = query, ownedOnly = ownedOnly,
        )
        if (category == DeckCategory.TODAS) return base
        return base.filter { categoryOf(typeById[it.id], subTypeById[it.id]) == category }
    }

    /**
     * Per-category card counts in [deckCounts] (S19.11, for the original's
     * left counter strip: its icons ARE the category filters).
     *
     * Every [DeckCategory] key is present (0 when a category is empty);
     * TODAS sums every card. Fusion/Ritual come from `sub_type` via
     * [categoryOf], so they never leak into Normal.
     */
    fun categoryCounts(
        deckCounts: Map<Int, Int>,
        typeById: Map<Int, String>,
        subTypeById: Map<Int, String> = emptyMap(),
    ): Map<DeckCategory, Int> {
        val counts = DeckCategory.entries.associateWith { 0 }.toMutableMap()
        for ((id, count) in deckCounts) {
            val category = categoryOf(typeById[id], subTypeById[id])
            counts[category] = (counts[category] ?: 0) + count
            counts[DeckCategory.TODAS] = (counts[DeckCategory.TODAS] ?: 0) + count
        }
        return counts
    }

    /** Deck rows grouped by section in section order (empty sections omitted). */
    fun sectionedDeckRows(
        names: Map<Int, String>,
        deckCounts: Map<Int, Int>,
        typeById: Map<Int, String>,
        subTypeById: Map<Int, String> = emptyMap(),
    ): List<Pair<DeckSection, List<DeckCountRow>>> {
        val rows = deckRows(names, deckCounts)
        return DeckSection.entries
            .map { section ->
                section to rows.filter {
                    sectionOf(typeById[it.id], subTypeById[it.id]) == section
                }
            }
            .filter { it.second.isNotEmpty() }
    }

    /**
     * Left-panel card detail (S19.15): the original shows the selected
     * card's name/art/type/description/ATK-DEF in the kaban panel (idle =
     * card-back art). One row per... one card per view.
     *
     * S19.33: the original's brown info panel matches this style — name in
     * yellow title case ("Ansatsu"), type in green Spanish ("[Guerrero]",
     * no level suffix; the level stars live on the card art itself),
     * description in white, ATK/DEF in yellow at the bottom.
     */
    data class DetailInfo(
        val id: Int,
        val name: String,
        /** `[TIPO]` or `[TIPO/SUBTIPO]` in SPANISH (e.g. "[Guerrero]"). */
        val typeLabel: String,
        val description: String,
        val atk: Int,
        val def: Int,
        val level: Int,
    )

    /** English card-type code -> Spanish label as the original renders it. */
    private val SPANISH_TYPE get() = mapOf(
        "Warrior" to tr("Guerrero"),
        "Spellcaster" to tr("Lanzador de Conjuros"),
        "Dragon" to tr("Dragón"),
        "Machine" to tr("Máquina"),
        "Fiend" to tr("Demonio"),
        "Insect" to tr("Insecto"),
        "Beast" to tr("Bestia"),
        "Beast-Warrior" to "Bestia-Guerrero",
        "Winged-Beast" to tr("Bestia Alada"),
        "Zombie" to tr("Zombi"),
        "Fish" to tr("Pez"),
        "Fairy" to tr("Hada"),
        "Plant" to tr("Planta"),
        "Dinosaur" to tr("Dinosaurio"),
        "Rock" to tr("Roca"),
        "Aqua" to tr("Acuático"),
        "Pyro" to tr("Piro"),
        "Sea-Serpent" to tr("Serpiente Marina"),
        "Thunder" to tr("Trueno"),
        "Reptile" to tr("Reptil"),
        "Spell" to tr("Magia"),
        "Trap" to tr("Trampa"),
    )

    private val SPANISH_SUBTYPE get() = mapOf(
        "Effect" to tr("Efecto"),
        "Fusion" to tr("Fusión"),
        "Normal" to "Normal",
    )

    fun detailInfo(
        id: Int,
        names: Map<Int, String>,
        typeById: Map<Int, String>,
        subTypeById: Map<Int, String>,
        atkById: Map<Int, Int>,
        defById: Map<Int, Int>,
        levelById: Map<Int, Int>,
        descById: Map<Int, String>,
    ): DetailInfo {
        val typeCode = typeById[id] ?: ""
        val subType = subTypeById[id] ?: ""
        val isSpellTrap = typeCode.equals("Spell", ignoreCase = true) || typeCode.equals("Trap", ignoreCase = true)
        // Vanilla monsters carry subType "Normal" (redundant in a label).
        val typeEs = SPANISH_TYPE[typeCode] ?: typeCode
        val subEs = SPANISH_SUBTYPE[subType] ?: subType
        // Vanilla monsters carry subType "Normal" (redundant in a label).
        val redundantSub = subType.isEmpty() || subType.equals("Normal", ignoreCase = true) ||
            subType.equals(typeCode, ignoreCase = true)
        val typeLabel = if (!isSpellTrap && !redundantSub) {
            "[$typeEs/$subEs]"
        } else {
            "[$typeEs]"
        }
        return DetailInfo(
            id = id,
            name = names[id] ?: tr("Carta #%s", id),
            typeLabel = typeLabel,
            description = descById[id] ?: "",
            atk = atkById[id] ?: 0,
            def = defById[id] ?: 0,
            level = levelById[id] ?: 0,
        )
    }

    /**
     * One right-column detail row (S19.12): ONE row per unique card of
     * the main deck (copies are NOT duplicated as rows - the row carries
     * [count] and the view draws the badge, like the original). ATK/DEF
     * for monsters and nothing for spells/traps. Order = the left deck
     * list's [sectionedDeckRows] order, main sections only (Fusion/Side
     * live in their own panels).
     */
    data class DetailRow(
        val id: Int,
        val name: String,
        val atk: Int,
        val def: Int,
        val count: Int = 1,
        /** X offset in `icon_zokusei` 16x16 strip (-1 = none). */
        val iconX: Int = -1,
    )

    /**
     * S19.25: `icon_zokusei.bmp` (160x16) is six 16px attribute icons at
     * x0,16,32,48,64,80 (Light/Dark/Water/Fire/Earth/Wind, read off the
     * strip's kanji 光闇水炎地風) + a green gap
     * + Spell/Trap/Divine at x112,128,144.
     */
    fun detailIconX(attr: String, type: String): Int = when (attr) {
        "Light" -> 0
        "Dark" -> 16
        "Water" -> 32
        "Fire" -> 48
        "Earth" -> 64
        "Wind" -> 80
        "Divine" -> 144
        else -> when (type) {
            "Spell" -> 112
            "Trap" -> 128
            else -> -1
        }
    }

    fun detailRows(
        names: Map<Int, String>,
        deckCounts: Map<Int, Int>,
        typeById: Map<Int, String>,
        subTypeById: Map<Int, String>,
        atkById: Map<Int, Int>,
        defById: Map<Int, Int>,
        attrById: Map<Int, String> = emptyMap(),
    ): List<DetailRow> =
        sectionedDeckRows(names, deckCounts, typeById, subTypeById)
            .filter { it.first in setOf(DeckSection.MONSTER, DeckSection.SPELL, DeckSection.TRAP) }
            .flatMap { (_, rows) ->
                rows.map {
                    DetailRow(
                        it.id, it.name, atkById[it.id] ?: 0, defById[it.id] ?: 0, it.count,
                        detailIconX(attrById[it.id] ?: "", typeById[it.id] ?: ""),
                    )
                }
            }

    /**
     * Sorts browse rows by the selected filter_small key (S19.13). Stats
     * (ATK/DEF/level) sort descending (strongest first); name/attribute/
     * type ascending. Kotlin's sortedBy is stable, so ties keep the pool's
     * original order. NONE keeps pool order.
     */
    fun sortRows(
        rows: List<DeckEditorRow>,
        sort: PoolSort,
        atkById: Map<Int, Int>,
        defById: Map<Int, Int>,
        levelById: Map<Int, Int>,
        attrById: Map<Int, String>,
        typeById: Map<Int, String>,
        names: Map<Int, String>,
    ): List<DeckEditorRow> = when (sort) {
        PoolSort.NONE -> rows
        PoolSort.ATK -> rows.sortedByDescending { atkById[it.id] ?: 0 }
        PoolSort.DEF -> rows.sortedByDescending { defById[it.id] ?: 0 }
        PoolSort.LEVEL -> rows.sortedByDescending { levelById[it.id] ?: 0 }
        PoolSort.NAME -> rows.sortedBy { names[it.id] ?: "" }
        PoolSort.ATTRIBUTE -> rows.sortedBy { attrById[it.id] ?: "" }
        PoolSort.TYPE -> rows.sortedBy { typeById[it.id] ?: "" }
    }

    // ------------------------------------------------------------ paging (S11.4)

    /** Pages needed for [total] items at [pageSize] per page (1 for empty/degenerate). */
    fun pageCount(total: Int, pageSize: Int): Int =
        if (total <= 0 || pageSize <= 0) 1 else (total + pageSize - 1) / pageSize

    /** The Spanish name of the monster Type with code [race] (1..20), as the deck editor shows it. */
    fun raceLabel(race: Int): String = RACES.getOrNull(race - 1)?.let { SPANISH_TYPE[it] ?: it } ?: ""

    /** `icon_syuzoku.bmp` race order (the catalog's 5-bit type codes 1..20). */
    private val RACES = listOf(
        "Dragon", "Zombie", "Fiend", "Pyro", "Sea-Serpent", "Rock", "Machine", "Fish",
        "Dinosaur", "Insect", "Beast", "Beast-Warrior", "Plant", "Aqua", "Warrior",
        "Winged-Beast", "Fairy", "Spellcaster", "Thunder", "Reptile",
    )

    /** X of the race's 16px icon in `icon_syuzoku.bmp`; -1 for non-monsters. */
    fun syuzokuIconX(typeCode: String): Int = RACES.indexOf(typeCode).let { if (it < 0) -1 else it * 16 }

    /**
     * X of a spell/trap subtype's 16px icon in `icon_mahouwana.bmp` (six
     * icons, matched by symbol: counter, field, equip, continuous, quick,
     * ritual); -1 for normal spells/traps, which show no extra icon.
     */
    fun mahouwanaIconX(spellTrapType: String): Int = when (spellTrapType) {
        "Counter" -> 0
        "Field" -> 16
        "Equip" -> 32
        "Continuous" -> 48
        "Quick" -> 64
        "Ritual" -> 80
        else -> -1
    }

    /** `icon_zokusei.bmp` attribute order (光闇水炎地風). */
    private val ATTRIBUTES = listOf("Light", "Dark", "Water", "Fire", "Earth", "Wind")

    /**
     * L167: orders the trunk by [mode]. Stats and level run strongest first;
     * race and attribute follow their icon strips (cards without one go
     * last); card number is the catalog id. Ties fall back to the name.
     */
    fun sortTrunk(
        ids: List<Int>,
        mode: TrunkSort,
        names: Map<Int, String>,
        atkById: Map<Int, Int>,
        defById: Map<Int, Int>,
        levelById: Map<Int, Int>,
        attrById: Map<Int, String>,
        typeById: Map<Int, String>,
    ): List<Int> {
        fun rank(list: List<String>, value: String?) = list.indexOf(value).let { if (it < 0) Int.MAX_VALUE else it }
        val byName = compareBy<Int> { names[it] ?: "" }
        val primary: Comparator<Int> = when (mode) {
            TrunkSort.NAME -> byName
            TrunkSort.ATK -> compareByDescending { atkById[it] ?: 0 }
            TrunkSort.DEF -> compareByDescending { defById[it] ?: 0 }
            TrunkSort.TYPE -> compareBy { rank(RACES, typeById[it]) }
            TrunkSort.ATTRIBUTE -> compareBy { rank(ATTRIBUTES, attrById[it]) }
            TrunkSort.LEVEL -> compareByDescending { levelById[it] ?: 0 }
            TrunkSort.ID -> compareBy { it }
        }
        return ids.sortedWith(primary.then(byName))
    }

    /**
     * L169: the trunk lists the cards the player OWNS that this game can use.
     * The collection is shared by the three games (S10), so it also holds
     * the other games' starters and rewards; S10(b) forward-only
     * compatibility keeps Kaiba-only cards out of Yugi and Joey-only cards
     * out of Yugi and Kaiba, through each card's game bitmask.
     */
    fun trunkIds(poolIds: List<Int>, owned: Map<Int, Int>, maskById: Map<Int, Int>, gameBit: Int): List<Int> =
        poolIds.filter { (owned[it] ?: 0) > 0 && ((maskById[it] ?: 0) and gameBit) != 0 }

    /**
     * L171: the trunk scroll after a finger drag of [dragDy] px from [start]:
     * rounded to whole rows of [pitch] px, so the rows always sit on the
     * kaban background's slots like the original (user recording), and
     * clamped to the last whole row at or before [maxScroll].
     */
    fun snapTrunkScroll(start: Int, dragDy: Float, pitch: Int, maxScroll: Int): Int {
        val lastRow = (maxScroll.coerceAtLeast(0) / pitch) * pitch
        val rows = Math.round((start - dragDy) / pitch)
        return (rows * pitch).coerceIn(0, lastRow)
    }

    /** Right edge of the left panel (frame px); drops left of it land nowhere. */
    const val LEFT_PANEL_RIGHT = 220f

    /**
     * L170: the zone under a released drag, in frame coordinates. Everything
     * right of [trunkLeft] is the trunk (its left edge moves when the trunk
     * expands); the area between the left panel and the trunk is the deck.
     */
    fun dropZone(fx: Float, fy: Float, trunkLeft: Float): DropZone = when {
        fy < 0f || fy > 600f -> DropZone.NONE
        fx >= trunkLeft -> DropZone.TRUNK
        fx >= LEFT_PANEL_RIGHT -> DropZone.DECK
        else -> DropZone.NONE
    }

    /** L170: trunk -> deck adds a copy, deck -> trunk removes one; anything else does nothing. */
    fun dragAction(from: DropZone, to: DropZone): DragAction = when {
        from == DropZone.TRUNK && to == DropZone.DECK -> DragAction.ADD
        from == DropZone.DECK && to == DropZone.TRUNK -> DragAction.REMOVE
        else -> DragAction.NONE
    }

    /** Opacity of a trunk mini whose copies are all used by the deck (measured, L168). */
    const val TRUNK_MINI_USED_ALPHA = 0.43f

    /**
     * L168: a trunk row's mini is faded while the deck uses the card and
     * opaque once it leaves the deck (measured on the user's recording).
     * Assumption: with spare copies (owned > in deck) the mini stays opaque.
     */
    fun trunkMiniAlpha(owned: Int, inDeck: Int): Float =
        if (inDeck > 0 && inDeck >= owned) TRUNK_MINI_USED_ALPHA else 1f

    /** The expanded trunk's card-kind filter (`filter_mini.bmp`, L165). */
    fun matchesKind(kind: DeckCategory, typeCode: String?, subType: String?): Boolean =
        kind == DeckCategory.TODAS || categoryOf(typeCode, subType) == kind

    /** The original draws no pager when the deck fits one page (40 cards). */
    fun showPager(pages: Int): Boolean = pages > 1

    /**
     * ATK/DEF digits of a trunk row (dark red, right of the mini, like the
     * original's `500 / 1100`); null for spells and traps (no stats).
     */
    fun rowStats(row: DetailRow): Pair<String, String>? =
        if (row.atk > 0 || row.def > 0) row.atk.toString() to row.def.toString() else null

    /** Length of the card flip in 60 fps frames (measured on the original). */
    const val FLIP_FRAMES = 30

    /**
     * The left panel's card flip at 60 fps [frame] (measured on the original
     * with a 60 fps recording): the old card narrows and fades to nothing in
     * the first half, the new card widens and fades back in the second, the
     * picture redrawn every 2 frames. Returns (show the new card, horizontal
     * scale = opacity).
     */
    fun flipFrame(frame: Int): Pair<Boolean, Float> {
        val step = (frame.coerceIn(0, FLIP_FRAMES) / 2) * 2
        val half = FLIP_FRAMES / 2
        return if (step <= half) {
            false to 1f - step.toFloat() / half
        } else {
            true to (step - half).toFloat() / half
        }
    }

    private const val NAME_CHARS_PER_FRAME = 3
    private const val TYPE_CHARS_PER_FRAME = 4
    private const val DESC_CHARS_PER_FRAME = 2

    /**
     * Characters of the name, type label and description shown at 60 fps
     * [frame]: the original types them one after the other (name in ~7
     * frames, type in ~6, then the description at ~2 characters a frame).
     */
    fun typedLengths(frame: Int, nameLen: Int, typeLen: Int, descLen: Int): Triple<Int, Int, Int> {
        fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b
        val f = frame.coerceAtLeast(0)
        val name = minOf(nameLen, f * NAME_CHARS_PER_FRAME)
        val typeStart = ceilDiv(nameLen, NAME_CHARS_PER_FRAME)
        val type = (minOf(typeLen, (f - typeStart) * TYPE_CHARS_PER_FRAME)).coerceAtLeast(0)
        val descStart = typeStart + ceilDiv(typeLen, TYPE_CHARS_PER_FRAME)
        val desc = (minOf(descLen, (f - descStart) * DESC_CHARS_PER_FRAME)).coerceAtLeast(0)
        return Triple(name, type, desc)
    }

    /** One page of [items] in order; out-of-range pages clamp into [0, pages). */
    fun <T> pageSlice(items: List<T>, page: Int, pageSize: Int): List<T> {
        val size = if (pageSize <= 0) 1 else pageSize
        val start = page.coerceIn(0, pageCount(items.size, size) - 1) * size
        return items.subList(start, minOf(start + size, items.size))
    }

    /**
     * Deck validity line rendered at the top of the deck list (S19.11: the
     * original has no header status band): `NN/40-60 · válido` or
     * `NN/40-60 · inválido`. The full reason travels separately through
     * [statusDetail] as the next list row when the deck is illegal.
     */
    fun headerText(cards: List<Int>, poolMaskById: Map<Int, Int>, gameBit: Int): String {
        val validation = DeckValidator.validate(cards, poolMaskById, gameBit)
        val state = if (validation.ok) "válido" else "inválido"
        return "${cards.size}/${DeckValidator.MIN_CARDS}-${DeckValidator.MAX_CARDS} · $state"
    }

    /** Full validation message for the deck list, or null when the deck is legal. */
    fun statusDetail(cards: List<Int>, poolMaskById: Map<Int, Int>, gameBit: Int): String? {
        val validation = DeckValidator.validate(cards, poolMaskById, gameBit)
        return if (validation.ok) null else validation.message
    }
}
