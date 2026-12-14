package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure list-building and tap rules of the deck editor (S6/S10): the
 * activity only wires these functions to Views.
 */
class DeckEditorPresenterTest {

    private val names = mapOf(1 to "Alpha", 2 to "Beta", 3 to "Gamma")
    private val poolIds = listOf(1, 2, 3)
    private val masks: Map<Int, Int> = buildMap { for (id in 1..45) put(id, 0b111) }
    private val yugiBit = 0b001

    // ------------------------------------------------------------------ rows

    @Test
    fun `rows show owned and deck copies and disable unowned cards`() {
        val rows = DeckEditorPresenter.rows(
            poolIds = poolIds, names = names,
            owned = mapOf(1 to 2), deckCounts = mapOf(1 to 1),
        )
        assertEquals(3, rows.size)
        assertEquals(DeckEditorRow(1, "Alpha", owned = 2, inDeck = 1, enabled = true), rows[0])
        assertEquals(DeckEditorRow(3, "Gamma", owned = 0, inDeck = 0, enabled = false), rows[2])
    }

    @Test
    fun `filter matches names case-insensitively`() {
        val rows = DeckEditorPresenter.rows(
            poolIds = poolIds, names = names,
            owned = mapOf(1 to 1, 2 to 1, 3 to 1),
            deckCounts = emptyMap(),
            query = "bet",
        )
        assertEquals(listOf(2), rows.map { it.id })
    }

    @Test
    fun `owned-only filter hides unowned cards but keeps them visible by default`() {
        val owned = mapOf(1 to 1)
        val default = DeckEditorPresenter.rows(poolIds, names, owned, emptyMap())
        assertEquals(listOf(1, 2, 3), default.map { it.id })  // progression stays visible
        val onlyOwned = DeckEditorPresenter.rows(poolIds, names, owned, emptyMap(), ownedOnly = true)
        assertEquals(listOf(1), onlyOwned.map { it.id })
    }

    // ------------------------------------------------------------------ taps

    @Test
    fun `adding a card increments the deck counts`() {
        val result = DeckEditorPresenter.add(emptyMap(), mapOf(1 to 2), 1)
        assertTrue(result is AddResult.Added)
        assertEquals(mapOf(1 to 1), (result as AddResult.Added).deckCounts)
    }

    @Test
    fun `the three-copy cap rejects with a Spanish message`() {
        val result = DeckEditorPresenter.add(mapOf(1 to 3), mapOf(1 to 5), 1)
        assertTrue(result is AddResult.Rejected)
        val message = (result as AddResult.Rejected).message
        assertTrue("message: $message", message.contains("3"))
    }

    @Test
    fun `owned copies below the cap also reject with the owned count`() {
        val result = DeckEditorPresenter.add(mapOf(1 to 2), mapOf(1 to 2), 1)
        assertTrue(result is AddResult.Rejected)
        val message = (result as AddResult.Rejected).message
        assertTrue("message: $message", message.contains("2"))
        assertTrue("message: $message", message.contains("posees"))
    }

    @Test
    fun `unowned cards cannot be added`() {
        val result = DeckEditorPresenter.add(emptyMap(), emptyMap(), 1)
        assertTrue(result is AddResult.Rejected)
        assertTrue("message: ${(result as AddResult.Rejected).message}", result.message.contains("No posees"))
    }

    @Test
    fun `removing decrements and the last copy drops the card`() {
        assertEquals(mapOf(1 to 1), DeckEditorPresenter.remove(mapOf(1 to 2), 1))
        assertEquals(emptyMap<Int, Int>(), DeckEditorPresenter.remove(mapOf(1 to 1), 1))
        assertEquals("absent id is a no-op", mapOf(2 to 1), DeckEditorPresenter.remove(mapOf(2 to 1), 1))
    }

    // -------------------------------------------------------------- deck list

    @Test
    fun `deck rows group counts by id in deck order`() {
        val deckCounts = linkedMapOf(3 to 1, 1 to 2)
        val rows = DeckEditorPresenter.deckRows(names, deckCounts)
        assertEquals(listOf(DeckCountRow(3, "Gamma", 1), DeckCountRow(1, "Alpha", 2)), rows)
    }

    // ---------------------------------------------------------------- header

    @Test
    fun `header shows count and validity for a valid deck`() {
        val cards = (1..13).flatMap { listOf(it, it, it) } + 14  // 40 cards
        assertEquals("40/40-60 · válido", DeckEditorPresenter.headerText(cards, masks, yugiBit))
    }

    @Test
    fun `header stays compact and the reason moves to the deck list`() {
        // S19.2: the header band is 296..620 at 10px, so a long validation
        // message would be clipped. The reason is returned separately and
        // rendered as the first deck-list row.
        val cards = listOf(1, 1, 1)
        val header = DeckEditorPresenter.headerText(cards, masks, yugiBit)
        assertEquals("3/40-60 · inválido", header)
        assertFalse("an invalid deck must not end with the plain valid marker", header.endsWith("· válido"))
        val detail = DeckEditorPresenter.statusDetail(cards, masks, yugiBit)
        assertTrue("detail: $detail", detail!!.contains("3 cartas"))
    }

    @Test
    fun `a valid deck has no status detail`() {
        val cards = (1..13).flatMap { listOf(it, it, it) } + 14  // 40 cards
        assertEquals(null, DeckEditorPresenter.statusDetail(cards, masks, yugiBit))
    }

    // ------------------------------------------------------- type sections (S11.4)

    private val typeById = mapOf(1 to "Dragon", 2 to "Spell", 3 to "Trap")

    @Test
    fun `sectionOf maps catalog type codes onto the three sections`() {
        assertEquals(DeckSection.MONSTER, DeckEditorPresenter.sectionOf("Dragon"))
        assertEquals(DeckSection.MONSTER, DeckEditorPresenter.sectionOf("Spellcaster"))
        assertEquals(DeckSection.SPELL, DeckEditorPresenter.sectionOf("Spell"))
        assertEquals(DeckSection.TRAP, DeckEditorPresenter.sectionOf("Trap"))
        // Case-insensitive and unknown/null types fall back to monsters.
        assertEquals(DeckSection.SPELL, DeckEditorPresenter.sectionOf("spell"))
        assertEquals(DeckSection.MONSTER, DeckEditorPresenter.sectionOf(null))
        assertEquals(DeckSection.MONSTER, DeckEditorPresenter.sectionOf("???"))
    }

    @Test
    fun `sectionOf sends fusion monsters to their own section`() {
        // S19.6: the 9 Fusion monsters of the yugi pool need their own tab
        // even though their `type_code` is an ordinary monster type.
        assertEquals(DeckSection.FUSION, DeckEditorPresenter.sectionOf("Dragon", "Fusion"))
        assertEquals(DeckSection.FUSION, DeckEditorPresenter.sectionOf("Warrior", "fusion"))
        assertEquals(DeckSection.MONSTER, DeckEditorPresenter.sectionOf("Dragon", "Normal"))
        assertEquals(DeckSection.SPELL, DeckEditorPresenter.sectionOf("Spell", "Normal"))
    }

    @Test
    fun `fusion category rows list only fusion monsters`() {
        val fusionNames = mapOf(1 to "Alpha", 4 to "Metal Dragon")
        val allIds = listOf(1, 2, 3, 4)
        val subTypes = mapOf(4 to "Fusion")
        val owned = mapOf(1 to 1, 2 to 1, 3 to 1, 4 to 1)
        val rows = DeckEditorPresenter.categoryRows(
            DeckCategory.FUSION, allIds, typeById, fusionNames, owned, emptyMap(),
            subTypeById = subTypes,
        )
        assertEquals(listOf(4), rows.map { it.id })
    }

    @Test
    fun `categoryOf maps the original kbtn categories`() {
        // One button per kbtn: f_all/f_nor/f_eff/f_fus/f_mag/f_tra/f_rit.
        assertEquals(DeckCategory.NORMAL, DeckEditorPresenter.categoryOf("Dragon", "Normal"))
        assertEquals(DeckCategory.EFECTO, DeckEditorPresenter.categoryOf("Dragon", "Effect"))
        assertEquals(DeckCategory.FUSION, DeckEditorPresenter.categoryOf("Dragon", "Fusion"))
        assertEquals(DeckCategory.RITUAL, DeckEditorPresenter.categoryOf("Dragon", "Ritual"))
        assertEquals(DeckCategory.MAGIA, DeckEditorPresenter.categoryOf("Spell"))
        assertEquals(DeckCategory.TRAMPA, DeckEditorPresenter.categoryOf("Trap"))
        // Unknown/null types fall back to Normal monsters.
        assertEquals(DeckCategory.NORMAL, DeckEditorPresenter.categoryOf(null, null))
        assertEquals(DeckCategory.NORMAL, DeckEditorPresenter.categoryOf("???"))
    }

    @Test
    fun `category rows keep their category while preserving filter semantics`() {
        // id 5: effect monster; id 6: ritual monster (typeCode still a monster type).
        val types = typeById + mapOf(5 to "Warrior", 6 to "Dragon")
        val subs = mapOf(5 to "Effect", 6 to "Ritual")
        val owned = mapOf(1 to 2, 2 to 1, 3 to 1, 5 to 1, 6 to 1)
        val all = DeckEditorPresenter.categoryRows(
            DeckCategory.TODAS, poolIds + listOf(5, 6), types, names, owned, emptyMap(), subTypeById = subs,
        )
        assertEquals(listOf(1, 2, 3, 5, 6), all.map { it.id })
        val normal = DeckEditorPresenter.categoryRows(
            DeckCategory.NORMAL, poolIds + listOf(5, 6), types, names, owned, emptyMap(), subTypeById = subs,
        )
        assertEquals("effect monsters are excluded from Normal", listOf(1), normal.map { it.id })
        val efecto = DeckEditorPresenter.categoryRows(
            DeckCategory.EFECTO, poolIds + listOf(5, 6), types, names, owned, emptyMap(), subTypeById = subs,
        )
        assertEquals(listOf(5), efecto.map { it.id })
        val magia = DeckEditorPresenter.categoryRows(
            DeckCategory.MAGIA, poolIds + listOf(5, 6), types, names, owned, emptyMap(), subTypeById = subs,
        )
        assertEquals(listOf(2), magia.map { it.id })
        val rit = DeckEditorPresenter.categoryRows(
            DeckCategory.RITUAL, poolIds + listOf(5, 6), types, names, owned, emptyMap(), subTypeById = subs,
        )
        assertEquals(listOf(6), rit.map { it.id })
        // The existing query and owned-only filters flow through unchanged.
        val filtered = DeckEditorPresenter.categoryRows(
            DeckCategory.TODAS, poolIds, types, names, owned = emptyMap(), deckCounts = emptyMap(),
            query = "bet", ownedOnly = false,
        )
        assertEquals("unowned rows stay visible when not owned-only", listOf(2), filtered.map { it.id })
        val ownedOnly = DeckEditorPresenter.categoryRows(
            DeckCategory.TODAS, poolIds, types, names, owned = emptyMap(), deckCounts = emptyMap(),
            ownedOnly = true,
        )
        assertTrue("owned-only hides the unowned spell", ownedOnly.isEmpty())
    }

    @Test
    fun `sectioned deck rows group the deck by section in order`() {
        // Deck insertion order is trap-first; sections still come out MONSTER/SPELL/TRAP.
        val deckCounts = linkedMapOf(3 to 2, 2 to 1, 1 to 3)
        val grouped = DeckEditorPresenter.sectionedDeckRows(names, deckCounts, typeById)
        assertEquals(listOf(DeckSection.MONSTER, DeckSection.SPELL, DeckSection.TRAP), grouped.map { it.first })
        assertEquals(listOf(DeckCountRow(1, "Alpha", 3)), grouped[0].second)
        assertEquals(listOf(DeckCountRow(3, "Gamma", 2)), grouped[2].second)
        // A deck missing a section simply omits it (no empty groups).
        val noTraps = DeckEditorPresenter.sectionedDeckRows(names, linkedMapOf(1 to 1), typeById)
        assertEquals(listOf(DeckSection.MONSTER), noTraps.map { it.first })
    }

    @Test
    fun `sectioned deck rows separate the fusion monsters`() {
        val allNames = mapOf(1 to "Alpha", 4 to "Metal Dragon")
        val grouped = DeckEditorPresenter.sectionedDeckRows(
            allNames, linkedMapOf(4 to 1, 1 to 2), typeById,
            subTypeById = mapOf(4 to "Fusion"),
        )
        assertEquals(listOf(DeckSection.MONSTER, DeckSection.FUSION), grouped.map { it.first })
        assertEquals(listOf(DeckCountRow(4, "Metal Dragon", 1)), grouped[1].second)
    }

    @Test
    fun `category counts split the deck by kbtn category with todas as the total`() {
        // S19.11: the left counter strip counts per category; TODAS is the sum.
        // Deck: 3 Normal monsters + 2 Effect + 1 Fusion + 1 Magic + 1 Trap + 1 Ritual.
        val allTypes = mapOf(1 to "Dragon", 2 to "Dragon", 3 to "Trap", 4 to "Dragon", 5 to "Dragon", 6 to "Spell", 7 to "Dragon")
        val allSub = mapOf(2 to "Effect", 4 to "Fusion", 7 to "Ritual")
        val counts = DeckEditorPresenter.categoryCounts(
            mapOf(1 to 3, 2 to 2, 3 to 1, 4 to 1, 6 to 1, 7 to 1),
            allTypes, allSub,
        )
        assertEquals(3, counts[DeckCategory.NORMAL])   // only id 1 (Effect's sub_type wins)
        assertEquals(2, counts[DeckCategory.EFECTO])
        assertEquals(1, counts[DeckCategory.FUSION])
        assertEquals(1, counts[DeckCategory.MAGIA])
        assertEquals(1, counts[DeckCategory.TRAMPA])
        assertEquals(1, counts[DeckCategory.RITUAL])
        assertEquals(9, counts[DeckCategory.TODAS])
        assertEquals(DeckCategory.entries.size, counts.size)  // every key present
        assertTrue(DeckEditorPresenter.categoryCounts(emptyMap(), allTypes, allSub).values.all { it == 0 })
    }

    @Test
    fun `detail rows expand copies in section order with stats, main deck only`() {
        // S19.19: the right detail column = ONE row per unique card of the
        // main deck (copies are NOT duplicated; the row carries the count
        // for the badge), in section order, with ATK/DEF; Fusion/Side
        // panels are excluded (they live on the left).
        val allNames = mapOf(1 to "Alpha", 2 to "Beta", 3 to "Gamma", 4 to "Metal Dragon")
        val allTypes = mapOf(1 to "Dragon", 2 to "Dragon", 3 to "Trap", 4 to "Dragon")
        val rows = DeckEditorPresenter.detailRows(
            allNames, linkedMapOf(3 to 2, 1 to 3, 4 to 1), allTypes,
            subTypeById = mapOf(4 to "Fusion"),
            atkById = mapOf(1 to 2500, 3 to 0),
            defById = mapOf(1 to 2000, 3 to 0),
        )
        // 3 copies of Alpha (monster) + 2 of Gamma (trap) = 2 rows, no Metal Dragon.
        assertEquals(listOf(1, 3), rows.map { it.id })
        assertEquals(DeckEditorPresenter.DetailRow(1, "Alpha", 2500, 2000, 3, -1), rows[0])
        assertEquals(DeckEditorPresenter.DetailRow(3, "Gamma", 0, 0, 2, 128), rows[1])
        assertTrue(DeckEditorPresenter.detailRows(allNames, emptyMap(), allTypes, emptyMap(), emptyMap(), emptyMap()).isEmpty())
    }

    @Test
    fun `sort rows orders by the filter_small key with stable ties`() {
        // S19.13: ATK/DEF/level descend (strongest first), name/attr/type
        // ascend; NONE keeps the pool order.
        val allNames = mapOf(1 to "Beta", 2 to "Alpha", 3 to "Gamma", 4 to "Delta")
        val base = listOf(
            DeckEditorRow(1, "Beta", owned = 1, inDeck = 0, enabled = true),
            DeckEditorRow(2, "Alpha", owned = 1, inDeck = 0, enabled = true),
            DeckEditorRow(3, "Gamma", owned = 1, inDeck = 0, enabled = true),
            DeckEditorRow(4, "Delta", owned = 1, inDeck = 0, enabled = true),
        )
        val atk = mapOf(1 to 1000, 2 to 2500, 3 to 2500, 4 to 500)
        val def = mapOf(1 to 2000, 2 to 1000, 3 to 500, 4 to 3000)
        val level = mapOf(1 to 4, 2 to 7, 3 to 7, 4 to 3)
        val attr = mapOf(1 to "EARTH", 2 to "DARK", 3 to "WATER", 4 to "DARK")
        val type = mapOf(1 to "Warrior", 2 to "Dragon", 3 to "Beast", 4 to "Dragon")
        fun sort(sort: PoolSort) = DeckEditorPresenter.sortRows(base, sort, atk, def, level, attr, type, allNames).map { it.id }
        assertEquals(listOf(1, 2, 3, 4), sort(PoolSort.NONE))                     // pool order
        assertEquals(listOf(2, 3, 1, 4), sort(PoolSort.ATK))                      // 2500 tie keeps pool order
        assertEquals(listOf(4, 1, 2, 3), sort(PoolSort.DEF))                      // strongest def first
        assertEquals(listOf(2, 3, 1, 4), sort(PoolSort.LEVEL))                    // 7 tie keeps pool order
        assertEquals(listOf(2, 1, 4, 3), sort(PoolSort.NAME))                     // Alpha, Beta, Delta, Gamma
        assertEquals(listOf(2, 4, 1, 3), sort(PoolSort.ATTRIBUTE))                // DARK tie keeps pool order
        assertEquals(listOf(3, 2, 4, 1), sort(PoolSort.TYPE))                     // Beast, Dragon tie, Warrior
        assertEquals(listOf(1, 2, 3, 4), base.map { it.id })                      // input list untouched
    }

    @Test
    fun `detail info formats the type label and stats for the left panel`() {
        // S19.15/S19.33: the kaban detail = [TIPO/SUBTIPO] in SPANISH
        // ("[Bezta/Efecto]"-style, e.g. "[Guerrero]"), description from the
        // catalog, ATK/DEF line for monsters.
        val allNames = mapOf(1 to "Alpha", 2 to "Gamma", 3 to "Delta")
        val allTypes = mapOf(1 to "Beast", 2 to "Trap", 3 to "Dragon")
        val allSub = mapOf(1 to "Effect", 2 to "Trap", 3 to "Normal")
        val desc = mapOf(1 to "Volteo: algo.", 2 to "Trampa!", 3 to "Dragon desc.")
        val info = DeckEditorPresenter.detailInfo(
            1, allNames, allTypes, allSub,
            atkById = mapOf(1 to 450), defById = mapOf(1 to 500),
            levelById = mapOf(1 to 4), descById = desc,
        )
        assertEquals("Alpha", info.name)
        assertEquals("[Bestia/Efecto]", info.typeLabel)
        assertEquals(450, info.atk)
        assertEquals(500, info.def)
        assertEquals(4, info.level)
        assertEquals("Volteo: algo.", info.description)
        // Spell/trap: no subtype duplication in the label.
        val trap = DeckEditorPresenter.detailInfo(
            2, allNames, allTypes, allSub,
            atkById = mapOf(2 to 0), defById = mapOf(2 to 0),
            levelById = mapOf(2 to 0), descById = desc,
        )
        assertEquals("[Trampa]", trap.typeLabel)
        // Same-type subtype (Normal) collapses to one label.
        val normal = DeckEditorPresenter.detailInfo(
            3, allNames, allTypes, allSub,
            atkById = mapOf(3 to 1200), defById = mapOf(3 to 800),
            levelById = mapOf(3 to 3), descById = desc,
        )
        assertEquals("[Dragón]", normal.typeLabel)
    }

    // ------------------------------------------------------- paging (S11.4)

    @Test
    fun `page count covers the last partial page and never drops below one`() {
        assertEquals(1, DeckEditorPresenter.pageCount(0, 32))
        assertEquals(1, DeckEditorPresenter.pageCount(32, 32))
        assertEquals(2, DeckEditorPresenter.pageCount(33, 32))
        assertEquals(4, DeckEditorPresenter.pageCount(104, 32))  // monsters of the yugi pool
        assertEquals(1, DeckEditorPresenter.pageCount(5, 0))      // degenerate page size
    }

    @Test
    fun `the pager is shown only when the deck needs more than one page`() {
        // Measured: the original draws no pager under a 40-card deck.
        assertEquals(false, DeckEditorPresenter.showPager(DeckEditorPresenter.pageCount(40, 40)))
        assertEquals(false, DeckEditorPresenter.showPager(DeckEditorPresenter.pageCount(0, 40)))
        assertEquals(true, DeckEditorPresenter.showPager(DeckEditorPresenter.pageCount(41, 40)))
        assertEquals(true, DeckEditorPresenter.showPager(DeckEditorPresenter.pageCount(60, 40)))
    }

    @Test
    fun `trunk rows show ATK and DEF digits for monsters only`() {
        // Measured: the original's trunk rows print `500 / 1100` next to the mini.
        assertEquals("500" to "1100", DeckEditorPresenter.rowStats(DeckEditorPresenter.DetailRow(1, "A", 500, 1100)))
        assertEquals("0" to "2000", DeckEditorPresenter.rowStats(DeckEditorPresenter.DetailRow(2, "B", 0, 2000)))
        assertEquals(null, DeckEditorPresenter.rowStats(DeckEditorPresenter.DetailRow(3, "Spell", 0, 0)))
    }

    @Test
    fun `attribute icons follow the icon_zokusei strip order`() {
        // icon_zokusei.bmp reads: light, dark, water, FIRE, EARTH, wind, gap, spell, trap, divine.
        assertEquals(48, DeckEditorPresenter.detailIconX("Fire", "Pyro"))
        assertEquals(64, DeckEditorPresenter.detailIconX("Earth", "Warrior"))  // Amo de trampa
        assertEquals(80, DeckEditorPresenter.detailIconX("Wind", "Winged-Beast"))
        assertEquals(112, DeckEditorPresenter.detailIconX("", "Spell"))
        assertEquals(128, DeckEditorPresenter.detailIconX("", "Trap"))
    }

    @Test
    fun `expanded trunk rows pick the race icon in icon_syuzoku order`() {
        // icon_syuzoku.bmp: twenty 16px race icons in the catalog's type-code order.
        assertEquals(0, DeckEditorPresenter.syuzokuIconX("Dragon"))
        assertEquals(14 * 16, DeckEditorPresenter.syuzokuIconX("Warrior"))  // Amo de trampa: sword
        assertEquals(17 * 16, DeckEditorPresenter.syuzokuIconX("Spellcaster"))
        assertEquals(19 * 16, DeckEditorPresenter.syuzokuIconX("Reptile"))
        assertEquals(-1, DeckEditorPresenter.syuzokuIconX("Spell"))
    }

    @Test
    fun `spell and trap rows add their subtype icon except for normal ones`() {
        assertEquals(32, DeckEditorPresenter.mahouwanaIconX("Equip"))  // Espada de la destruccion
        assertEquals(16, DeckEditorPresenter.mahouwanaIconX("Field"))
        assertEquals(64, DeckEditorPresenter.mahouwanaIconX("Quick"))
        assertEquals(-1, DeckEditorPresenter.mahouwanaIconX("Normal"))
        assertEquals(-1, DeckEditorPresenter.mahouwanaIconX(""))
    }

    @Test
    fun `the trunk filter keeps one card kind and TODAS keeps everything`() {
        assertEquals(true, DeckEditorPresenter.matchesKind(DeckCategory.TODAS, "Spell", "Normal"))
        assertEquals(true, DeckEditorPresenter.matchesKind(DeckCategory.MAGIA, "Spell", "Normal"))
        assertEquals(false, DeckEditorPresenter.matchesKind(DeckCategory.NORMAL, "Warrior", "Effect"))
        assertEquals(true, DeckEditorPresenter.matchesKind(DeckCategory.EFECTO, "Warrior", "Effect"))
    }

    @Test
    fun `the trunk scrolls in whole rows so rows always sit on the background slots`() {
        // User recording of the original: rows never stop between slots.
        assertEquals(0, DeckEditorPresenter.snapTrunkScroll(start = 0, dragDy = -20f, pitch = 56, maxScroll = 560))
        assertEquals(56, DeckEditorPresenter.snapTrunkScroll(start = 0, dragDy = -30f, pitch = 56, maxScroll = 560))
        assertEquals(112, DeckEditorPresenter.snapTrunkScroll(start = 56, dragDy = -60f, pitch = 56, maxScroll = 560))
        assertEquals(0, DeckEditorPresenter.snapTrunkScroll(start = 56, dragDy = 200f, pitch = 56, maxScroll = 560))
        assertEquals(560, DeckEditorPresenter.snapTrunkScroll(start = 504, dragDy = -900f, pitch = 56, maxScroll = 560))
        // A max that is not a row multiple clamps to the last whole row.
        assertEquals(504, DeckEditorPresenter.snapTrunkScroll(start = 504, dragDy = -900f, pitch = 56, maxScroll = 530))
    }

    @Test
    fun `a drop lands in the trunk right of its column and in the deck between the panels`() {
        // Collapsed trunk starts at fx 687, expanded at 587; the left panel ends at fx 220.
        assertEquals(DropZone.TRUNK, DeckEditorPresenter.dropZone(700f, 300f, trunkLeft = 687f))
        assertEquals(DropZone.DECK, DeckEditorPresenter.dropZone(400f, 100f, trunkLeft = 687f))
        assertEquals(DropZone.DECK, DeckEditorPresenter.dropZone(640f, 300f, trunkLeft = 687f))
        assertEquals(DropZone.TRUNK, DeckEditorPresenter.dropZone(640f, 300f, trunkLeft = 587f))
        assertEquals(DropZone.NONE, DeckEditorPresenter.dropZone(100f, 300f, trunkLeft = 687f))
    }

    @Test
    fun `dragging trunk to deck adds and deck to trunk removes, like the original`() {
        assertEquals(DragAction.ADD, DeckEditorPresenter.dragAction(from = DropZone.TRUNK, to = DropZone.DECK))
        assertEquals(DragAction.REMOVE, DeckEditorPresenter.dragAction(from = DropZone.DECK, to = DropZone.TRUNK))
        assertEquals(DragAction.NONE, DeckEditorPresenter.dragAction(from = DropZone.DECK, to = DropZone.DECK))
        assertEquals(DragAction.NONE, DeckEditorPresenter.dragAction(from = DropZone.TRUNK, to = DropZone.TRUNK))
        assertEquals(DragAction.NONE, DeckEditorPresenter.dragAction(from = DropZone.TRUNK, to = DropZone.NONE))
    }

    @Test
    fun `the trunk lists only owned cards usable in this game`() {
        // S10(b) forward-only: a Yugi card (0b111) shows in every game, a
        // Kaiba-only card (0b110) never in Yugi, a Joey-only card (0b100) only in Joey.
        val masks = mapOf(1 to 0b111, 2 to 0b110, 3 to 0b100, 4 to 0b111)
        val owned = mapOf(1 to 2, 2 to 1, 3 to 1)  // 4 is not owned
        val pool = listOf(1, 2, 3, 4)
        assertEquals(listOf(1), DeckEditorPresenter.trunkIds(pool, owned, masks, gameBit = 0b001))
        assertEquals(listOf(1, 2), DeckEditorPresenter.trunkIds(pool, owned, masks, gameBit = 0b010))
        assertEquals(listOf(1, 2, 3), DeckEditorPresenter.trunkIds(pool, owned, masks, gameBit = 0b100))
    }

    @Test
    fun `trunk minis fade while the card is in the deck and turn opaque once it is out`() {
        // Measured on the user's recording: Agujero de trampa in the deck = 0.43
        // opacity; dragged out of the deck (40 -> 39) = opaque; back in = 0.43.
        assertEquals(0.43f, DeckEditorPresenter.trunkMiniAlpha(owned = 1, inDeck = 1))
        assertEquals(1f, DeckEditorPresenter.trunkMiniAlpha(owned = 1, inDeck = 0))
        // Assumption (not recorded): copies still free keep the mini opaque.
        assertEquals(1f, DeckEditorPresenter.trunkMiniAlpha(owned = 3, inDeck = 1))
        assertEquals(0.43f, DeckEditorPresenter.trunkMiniAlpha(owned = 3, inDeck = 3))
    }

    @Test
    fun `the trunk sort button cycles the seven icon_sort modes in strip order`() {
        assertEquals(TrunkSort.ATK, TrunkSort.NAME.next())
        assertEquals(TrunkSort.ID, TrunkSort.LEVEL.next())
        assertEquals(TrunkSort.NAME, TrunkSort.ID.next())
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), TrunkSort.values().map { it.iconIndex })
    }

    @Test
    fun `the trunk sorts by the selected mode with ties by name`() {
        val names = mapOf(1 to "Beta", 2 to "Alfa", 3 to "Gamma")
        val atk = mapOf(1 to 1000, 2 to 1000, 3 to 2500)
        val def = mapOf(1 to 300, 2 to 900, 3 to 100)
        val level = mapOf(1 to 4, 2 to 7, 3 to 4)
        val attr = mapOf(1 to "Dark", 2 to "Light", 3 to "Earth")
        val type = mapOf(1 to "Warrior", 2 to "Spellcaster", 3 to "Dragon")
        fun sorted(mode: TrunkSort) =
            DeckEditorPresenter.sortTrunk(listOf(3, 1, 2), mode, names, atk, def, level, attr, type)
        assertEquals(listOf(2, 1, 3), sorted(TrunkSort.NAME))
        assertEquals(listOf(3, 2, 1), sorted(TrunkSort.ATK))       // 2500, then 1000 ties by name
        assertEquals(listOf(2, 1, 3), sorted(TrunkSort.DEF))
        assertEquals(listOf(3, 1, 2), sorted(TrunkSort.TYPE))      // Dragon, Warrior(15), Spellcaster(18)
        assertEquals(listOf(2, 1, 3), sorted(TrunkSort.ATTRIBUTE)) // Light, Dark, Earth (strip order)
        assertEquals(listOf(2, 1, 3), sorted(TrunkSort.LEVEL))
        assertEquals(listOf(1, 2, 3), sorted(TrunkSort.ID))
    }

    @Test
    fun `the card flip shrinks the old card then grows the new one in 30 frames at 30 fps`() {
        // Measured at 60 fps on the original: the old card narrows and fades
        // to nothing in ~15 frames, the new one widens back in ~15, redrawn
        // every 2 frames.
        assertEquals(false to 1f, DeckEditorPresenter.flipFrame(0))
        assertEquals(DeckEditorPresenter.flipFrame(4), DeckEditorPresenter.flipFrame(5))  // 30 fps steps
        val (newAt8, scale8) = DeckEditorPresenter.flipFrame(8)
        assertEquals(false, newAt8)
        assertTrue(scale8 in 0.3f..0.6f)
        assertEquals(true, DeckEditorPresenter.flipFrame(16).first)
        assertTrue(DeckEditorPresenter.flipFrame(16).second < 0.3f)
        assertEquals(true to 1f, DeckEditorPresenter.flipFrame(DeckEditorPresenter.FLIP_FRAMES))
        assertEquals(true to 1f, DeckEditorPresenter.flipFrame(99))
    }

    @Test
    fun `the card text types out name then type then description`() {
        val name = "Neo el Magic Swordsman"      // 22 chars: ~7 frames on the original
        val type = "[Lanzador de Conjuros]"       // then ~6 frames
        val desc = "x".repeat(90)                 // then ~2 chars per frame
        assertEquals(Triple(0, 0, 0), DeckEditorPresenter.typedLengths(0, name.length, type.length, desc.length))
        val early = DeckEditorPresenter.typedLengths(4, name.length, type.length, desc.length)
        assertTrue(early.first in 1 until name.length)
        assertEquals(0, early.second)
        val mid = DeckEditorPresenter.typedLengths(14, name.length, type.length, desc.length)
        assertEquals(name.length, mid.first)
        assertEquals(type.length, mid.second)
        assertTrue(mid.third < desc.length)
        assertEquals(
            Triple(name.length, type.length, desc.length),
            DeckEditorPresenter.typedLengths(200, name.length, type.length, desc.length),
        )
    }

    @Test
    fun `page slice returns the requested page in order and clamps out-of-range pages`() {
        val items = (1..70).toList()
        assertEquals((1..32).toList(), DeckEditorPresenter.pageSlice(items, 0, 32))
        assertEquals((33..64).toList(), DeckEditorPresenter.pageSlice(items, 1, 32))
        assertEquals((65..70).toList(), DeckEditorPresenter.pageSlice(items, 2, 32))  // partial last page
        assertEquals((65..70).toList(), DeckEditorPresenter.pageSlice(items, 99, 32)) // clamp past the end
        assertEquals((1..32).toList(), DeckEditorPresenter.pageSlice(items, -5, 32))  // clamp below zero
        assertTrue(DeckEditorPresenter.pageSlice(items, 0, 32).none { it in 33..70 })
        assertTrue(DeckEditorPresenter.pageSlice(emptyList<Int>(), 0, 32).isEmpty())
    }
}
