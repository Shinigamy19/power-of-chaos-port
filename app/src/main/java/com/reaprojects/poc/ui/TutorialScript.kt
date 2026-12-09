package com.reaprojects.poc.ui

/**
 * Tutorial scripts: the .ydr parser, the DLG text table and the runner that feeds a
 * [TutorialStage].
 *
 * .ydr layout (Yugi_Pc.exe, see power-of-chaos-web/tools/decode/replay_trace.py): magic
 * 'YGR\0'; 8-byte records from 0xca (when u32@0xc6 == 0x105) or 0xcc:
 * (u16 code, u16 a, u16 b, u16 c); bit 0x8000 of the code is the player.
 *
 * The verbs the presentation layer understands (the reference's `duel_decl.gd`, the original
 * 404480..404a10): 0xeb show portrait, 0xec hide portrait, 0xed speech bubble, 0xee close
 * bubble, 0xef open spotlight, 0xf0 close spotlight, 0xf1 wait ticks, 0x100 background, 0x004
 * end. Everything else drives the duel board and is skipped for now.
 */
data class TutorialRecord(
    val code: Int,
    val side: Int,
    val ref: Int,
    val param: Int,
    val extra: Int,
)

private val YDR_MAGIC = byteArrayOf(0x59, 0x47, 0x52, 0x00)

private fun u16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8)

private fun u32(b: ByteArray, at: Int): Int = u16(b, at) or (u16(b, at + 2) shl 16)

/** Reads the records of a .ydr script; throws IllegalArgumentException on a bad or short file. */
fun parseTutorialYdr(bytes: ByteArray): List<TutorialRecord> {
    require(bytes.size >= 0xcc) { "ydr too short" }
    require(YDR_MAGIC.indices.all { bytes[it] == YDR_MAGIC[it] }) { "bad ydr magic" }
    val start = if (u32(bytes, 0xc6) == 0x105) 0xca else 0xcc
    val count = (bytes.size - start) / 8
    val out = ArrayList<TutorialRecord>(count)
    for (i in 0 until count) {
        val at = start + i * 8
        val raw = u16(bytes, at)
        out.add(
            TutorialRecord(
                code = raw and 0x7fff,
                side = if (raw and 0x8000 != 0) 1 else 0,
                ref = u16(bytes, at + 2),
                param = u16(bytes, at + 4),
                extra = u16(bytes, at + 6),
            ),
        )
    }
    return out
}

/** Verb name for logs and debugging; hex when unmapped. */
fun tutorialVerbName(code: Int): String = when (code) {
    0xeb -> "ShowPortrait"
    0xec -> "HidePortrait"
    0xed -> "Bubble"
    0xee -> "CloseBubble"
    0xef -> "OpenSpotlight"
    0xf0 -> "CloseSpotlight"
    0xf1 -> "WaitTicks"
    0x100 -> "Background"
    0x0004 -> "EndScript"
    else -> "?%04x".format(code)
}

/** `dlg_indx*.bin` holds u32 offsets into `dlg_text*.bin` (cp1252 strings ending in NUL). */
class DlgTable(private val text: ByteArray, private val index: ByteArray) {

    val count: Int get() = index.size / 4

    /** Line [id], or "" when the id does not exist. */
    fun line(id: Int): String {
        if (id < 0 || id >= count) return ""
        val start = u32(index, id * 4)
        if (start < 0 || start >= text.size) return ""
        var end = start
        while (end < text.size && text[end] != 0.toByte()) end++
        return String(text, start, end - start, charset("windows-1252"))
    }
}

/**
 * Plays a script one record per native tick, like the reference's lesson loop: a record runs
 * only when the stage is not busy (portrait sliding, text typing, bubble waiting for a
 * click, spotlight growing) and no wait is pending.
 */
class TutorialRunner(
    private val records: List<TutorialRecord>,
    private val table: DlgTable,
    private val stage: TutorialStage,
    private val onBackground: (Int) -> Unit = {},
) {
    private var index = 0
    private var wait = 0

    var finished = false
        private set

    /** One native tick (30 Hz). */
    fun tick() {
        stage.tick()
        if (finished || stage.busy()) return
        if (wait > 0) {
            wait--
            return
        }
        if (index >= records.size) {
            finished = true
            return
        }
        run(records[index++])
    }

    private fun run(r: TutorialRecord) {
        when (r.code) {
            0xeb -> stage.showPortrait(r.ref)
            0xec -> stage.hidePortrait()
            0xed -> stage.showBubble(table.line(r.ref), r.param, manual = r.extra == 0)
            0xee -> stage.closeBubble()
            0xef -> stage.openSpotlight(rectangle = r.side != 0, a = r.ref, b = r.param, c = r.extra)
            0xf0 -> stage.closeSpotlight()
            0xf1 -> wait = r.ref
            0x100 -> onBackground(r.ref)
            0x0004 -> finished = true
            else -> Unit
        }
    }
}

/** Scripts per game (extracted: Yugi 4, Kaiba 6; Joey's original has no tutorial). */
fun tutorialCount(game: String): Int = when (game) {
    "yugi" -> 4
    "kaiba" -> 6
    else -> 0
}
