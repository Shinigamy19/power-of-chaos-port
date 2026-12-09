package com.reaprojects.poc.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

/** One line of a tutorial layout file: art path without extension plus its digit field. */
data class TutorialLayoutEntry(val resource: String, val digits: String)

/**
 * The tutorial `*.txt` layouts: `art/path.ext <tabs> XXXYYY // comment`. Entries are the
 * non-blank lines in order; the digits are `x` then `y` in three digits each, or a plain value
 * (the speech bubble's height thresholds).
 */
class TutorialLayout(private val entries: List<TutorialLayoutEntry>) {

    val size: Int get() = entries.size

    /** Art path without extension; `?` is the language letter (`s`, `e`, `f`, `g`, `i`). */
    fun resource(index: Int, languageLetter: String): String =
        entries[index].resource.replace("?", languageLetter)

    fun x(index: Int): Int = entries[index].digits.padStart(6, '0').substring(0, 3).toInt()

    fun y(index: Int): Int = entries[index].digits.padStart(6, '0').substring(3).toInt()

    fun value(index: Int): Int = entries[index].digits.toIntOrNull() ?: 0

    companion object {
        fun parse(bytes: ByteArray): TutorialLayout {
            val entries = String(bytes, Charsets.ISO_8859_1).lineSequence().mapNotNull { raw ->
                val line = raw.substringBefore("//").trim()
                if (line.isEmpty()) return@mapNotNull null
                val parts = line.split(Regex("\\s+"))
                TutorialLayoutEntry(parts[0].substringBeforeLast('.'), parts.getOrElse(1) { "" })
            }.toList()
            return TutorialLayout(entries)
        }
    }
}

/** A text page: plain characters plus the bold and colour runs the original markup asked for. */
class TutorialText(val plain: String, val bold: List<IntRange>, val colors: List<Pair<IntRange, Int>>)

/** Pure helpers shared by the stage and its view. */
object TutorialMath {

    /** Speech bubble anchor (x, y) and tail (-1 none) per `position`, from 467fd0/468470. */
    val POSITIONS = arrayOf(
        intArrayOf(260, 500, -1), intArrayOf(260, 100, -1), intArrayOf(16, 500, -1),
        intArrayOf(16, 100, -1), intArrayOf(260, 500, 4), intArrayOf(260, 100, 5),
        intArrayOf(16, 500, 6), intArrayOf(16, 100, 7), intArrayOf(260, 100, 4),
    )

    val MOUTH = intArrayOf(0, 1, 1, 2, 2, 2, 1, 1)
    val ARROW = intArrayOf(0, 0, 0, 1, 2, 3, 4, 5, 5, 5, 5, 5)
    val BLINK = intArrayOf(1, 2, 2, 1)

    /** 5325a0: `cos(i * pi / 256) * 65536` truncated, 512 steps per turn. */
    fun cosFx(angle: Int): Int = (cos((angle and 511) * PI / 256.0) * 65536.0).toInt()

    /** The portrait slides in from the near screen edge; [counter] runs 0..256. */
    fun portraitX(x: Int, width: Int, counter: Int, side: Int): Int {
        val distance = if (x + width / 2 < 400) x + width else 800 - x
        val shift = ((65536 - cosFx(counter / 2 - 128)).toLong() * distance / 65536).toInt()
        return x + if (side == 0) -shift else shift
    }

    /** 0 = small, 1 = medium, 2 = large bubble for a text of [height] pixels. */
    fun bubbleIndex(height: Int, medium: Int, large: Int): Int =
        (if (height > medium) 1 else 0) + (if (height > large) 1 else 0)

    /** Splits a dialog line into pages (`<HR>`), dropping the `@n` voice markers. */
    fun pages(raw: String): List<String> {
        val parts = raw.split(Regex("(?i)<HR>")).map { it.replace(Regex("@[0-9]"), "") }
        return parts.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
    }

    /** Parses one page: `<BR>` is a line break, `<B>` bold, `<FONT color=#rrggbb>` colour. */
    fun parse(page: String): TutorialText {
        val text = page.replace("\r", "")
        val out = StringBuilder()
        val bold = ArrayList<IntRange>()
        val colors = ArrayList<Pair<IntRange, Int>>()
        var boldStart = -1
        var colorStart = -1
        var color = 0
        var i = 0
        while (i < text.length) {
            if (text[i] != '<') {
                out.append(text[i++])
                continue
            }
            val end = text.indexOf('>', i)
            if (end < 0) {
                out.append(text.substring(i))
                break
            }
            val tag = text.substring(i + 1, end).trim()
            when {
                tag.equals("BR", true) -> out.append('\n')
                tag.equals("B", true) -> boldStart = out.length
                tag.equals("/B", true) -> if (boldStart >= 0 && out.length > boldStart) {
                    bold.add(boldStart until out.length)
                    boldStart = -1
                }
                tag.startsWith("FONT", true) -> {
                    val hex = Regex("(?i)color=[\"']?#([0-9a-f]{6})").find(tag)?.groupValues?.get(1)
                    if (hex != null) {
                        colorStart = out.length
                        color = 0xFF000000.toInt() or hex.toInt(16)
                    }
                }
                tag.equals("/FONT", true) -> if (colorStart >= 0 && out.length > colorStart) {
                    colors.add((colorStart until out.length) to color)
                    colorStart = -1
                }
            }
            i = end + 1
        }
        val raw = out.toString()
        val trimmed = raw.trim()
        val lead = raw.length - raw.trimStart().length
        fun shift(r: IntRange) = (r.first - lead).coerceAtLeast(0)..(r.last - lead).coerceAtMost(trimmed.length - 1)
        return TutorialText(
            trimmed,
            bold.map(::shift),
            colors.map { (r, c) -> shift(r) to c },
        )
    }
}

/**
 * State of the lesson overlay: portrait, speech bubble with typed pages, and the spotlight.
 * The numbers follow the reference's `tutorial_overlay.gd` / `tutorial_spotlight.gd`
 * (the original 468070..468d00 and 464490), advanced one native tick at a time.
 */
class TutorialStage(
    /** Pixel height of [text] laid out in the bubble; the view supplies the real font. */
    private val measure: (TutorialText) -> Int = { 0 },
    private val mediumHeight: Int = 116,
    private val largeHeight: Int = 142,
    private val random: Random = Random.Default,
) {
    var portraitVisible = false
        private set
    var side = 0
        private set
    var counter = 0
        private set

    /** Only the menu's help portrait keeps its mouth shut. */
    var talking = true

    var bubbleVisible = false
        private set
    var manual = false
        private set
    var position = 0
        private set
    var bubbleIndex = 0
        private set
    var bubbleX = 0
        private set
    var bubbleY = 0
        private set
    var bubbleTail = -1
        private set
    var pages: List<String> = emptyList()
        private set
    var page = 0
        private set
    var current = TutorialText("", emptyList(), emptyList())
        private set
    var typed = 0
        private set

    var ticks = 0
        private set
    var blink = 99
        private set
    var arrowTick = 0
        private set

    var spotlight = false
        private set
    var spotlightRectangle = false
        private set
    var spotlightCounter = 0
        private set
    var spotCenterX = 400
        private set
    var spotCenterY = 300
        private set
    var spotHalfX = 400
        private set
    var spotHalfY = 300
        private set

    fun showPortrait(side: Int) {
        portraitVisible = true
        this.side = side
    }

    fun hidePortrait() {
        portraitVisible = false
    }

    /** [at] and [tail] override the position table, as the menus do for their help bubble. */
    fun showBubble(raw: String, position: Int, manual: Boolean, at: Pair<Int, Int>? = null, tail: Int? = null) {
        this.position = position.coerceIn(0, 8)
        val slot = TutorialMath.POSITIONS[this.position]
        bubbleX = at?.first ?: slot[0]
        bubbleY = at?.second ?: slot[1]
        bubbleTail = tail ?: slot[2]
        this.manual = manual
        pages = TutorialMath.pages(raw)
        page = 0
        bubbleVisible = true
        showPage()
    }

    fun closeBubble() {
        bubbleVisible = false
        manual = false
    }

    private fun showPage() {
        current = TutorialMath.parse(pages[page])
        typed = 0
        bubbleIndex = TutorialMath.bubbleIndex(measure(current), mediumHeight, largeHeight)
    }

    val textDone: Boolean get() = typed >= current.plain.length

    /** True while the script must wait: sliding, typing, a click owed, or a spotlight moving. */
    fun busy(): Boolean = counter != (if (portraitVisible) 256 else 0) ||
        (bubbleVisible && (!textDone || manual || page + 1 < pages.size)) ||
        spotlightCounter != (if (spotlight) 256 else 0)

    /** Click or Enter: 467fd0 only reacts once the page has finished typing. */
    fun accept() {
        if (!bubbleVisible || !textDone) return
        if (page + 1 < pages.size) {
            page++
            showPage()
        } else if (manual) {
            closeBubble()
        }
    }

    fun openSpotlight(rectangle: Boolean, a: Int, b: Int, c: Int) {
        spotlightRectangle = rectangle
        spotlight = true
        if (rectangle) {
            val left = a / 10
            val top = a % 10 * 100 + b / 100
            val right = c / 1000 + b % 100 * 10
            val bottom = c % 1000
            spotHalfX = (right - left) / 2
            spotHalfY = (bottom - top) / 2
            spotCenterX = left + spotHalfX
            spotCenterY = top + spotHalfY
        } else {
            spotCenterX = a
            spotCenterY = b
            spotHalfX = c
            spotHalfY = c
        }
    }

    fun closeSpotlight() {
        spotlight = false
    }

    /** Spotlight centre at the current growth step (400,300 when closed, full screen). */
    fun spotCenter(): Pair<Int, Int> = Pair(
        ((spotCenterX - 400) * spotlightCounter + 102400) / 256,
        ((spotCenterY - 300) * spotlightCounter + 76800) / 256,
    )

    /** Half sizes of the lit area (rectangle) or its radius in x (circle). */
    fun spotHalf(): Pair<Int, Int> {
        val fullX = if (spotlightRectangle) 400 else 500
        val fullY = if (spotlightRectangle) 300 else 500
        return Pair(
            ((spotHalfX - fullX) * spotlightCounter * 2 + fullX * 512) / 256 / 2,
            ((spotHalfY - fullY) * spotlightCounter * 2 + fullY * 512) / 256 / 2,
        )
    }

    /** Circle diameter: 1000 wide open down to `2 * c` once the spotlight has closed in. */
    fun spotDiameter(): Int = ((spotHalfX - 500) * spotlightCounter * 2 + 256000) / 256

    /** One native tick (30 Hz). */
    fun tick() {
        counter = if (portraitVisible) minOf(counter + 16, 256) else maxOf(counter - 16, 0)
        ticks = (ticks + 1) and 255
        blink++
        if (random.nextInt(64) == 0) blink = 0
        arrowTick = (arrowTick + 1) % 36
        if (bubbleVisible) typed = minOf(typed + 4, current.plain.length)
        if (spotlight && spotlightCounter != 256) {
            spotlightCounter = minOf(256, spotlightCounter + if (spotlightCounter == 0) 16 else 32)
        } else if (!spotlight && spotlightCounter != 0) {
            spotlightCounter = maxOf(0, spotlightCounter - if (spotlightCounter == 256) 16 else 32)
        }
    }
}
