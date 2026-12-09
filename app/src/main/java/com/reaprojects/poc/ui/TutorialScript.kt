package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

/**
 * Modo Tutorial: parser de los guiones .ydr y player de presentación.
 *
 * Port independiente del player del original (mismo modelo que
 * power-of-chaos-web/src/tutorial.ts). Formato .ydr (REA 2026-11-29,
 * Yugi_Pc.exe; ver power-of-chaos-web/tools/decode/replay_trace.py):
 * magic 'YGR\0'; records de 8 bytes desde 0xca (si u32@0xc6 == 0x105) o
 * 0xcc: (u16 code, u16 ref, u16 param, u16 extra); bit 0x8000 de code = lado.
 *
 * Verbos del dispatcher FUN_0053aca0 (L42, L62): 0xeb bustup, 0xed texto
 * por id, 0xec clear, 0xef mover cursor, 0xf0 stop, 0xf1 espera ticks,
 * 0xf2 estado de panel, 0xf3 espera condición, 0x0004 fin.
 */
data class TutorialRecord(
    val code: Int,
    val side: Int,
    val ref: Int,
    val param: Int,
    val extra: Int,
)

/** Magic 'YGR\0'. */
private val YDR_MAGIC = byteArrayOf(0x59, 0x47, 0x52, 0x00)

private fun u16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8)

private fun u32(b: ByteArray, at: Int): Int =
    u16(b, at) or (u16(b, at + 2) shl 16)

/**
 * Lee los registros de un guion .ydr. Lanza IllegalArgumentException si el
 * magic no coincide o el archivo está truncado.
 */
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

/** Nombre del verbo (log/debug), '?' hex si no está mapeado. */
fun tutorialVerbName(code: Int): String = when (code) {
    0xeb -> "BustWait"
    0xec -> "ClearFlags"
    0xed -> "TutorialText"
    0xef -> "MoveTo"
    0xf0 -> "StopMove"
    0xf1 -> "WaitTicks"
    0xf2 -> "PanelState"
    0xf3 -> "WaitCondition"
    0x0004 -> "EndScript"
    else -> "?%04x".format(code)
}

/**
 * Tabla de diálogos del original: `dlg_indxspa.bin` son offsets u32 a
 * `dlg_textspa.bin` (strings cp1252 terminadas en NUL; L43).
 */
class DlgTable(private val text: ByteArray, private val index: ByteArray) {

    val count: Int get() = index.size / 4

    private fun offset(i: Int): Int = u32(index, i * 4)

    /** Línea `id` (cp1252), "" si el id no existe. */
    fun line(id: Int): String {
        if (id < 0 || id >= count) return ""
        val start = offset(id)
        if (start >= text.size) return ""
        var end = start
        while (end < text.size && text[end] != 0.toByte()) end++
        return String(text, start, end - start, charset("windows-1252"))
    }
}

/** Interfaz que la actividad consume para presentar cada paso. */
interface TutorialPresenter {
    fun showBust(side: Int)
    fun showText(id: Int, row: Int, line: String)
    fun moveCursor(x: Int, y: Int, ticks: Int, side: Int)
    fun stopCursor()
    fun clear()
    fun panel(ref: Int, param: Int)
    fun finish()
}

/**
 * Player: ejecuta el guion paso a paso. Texto y bustup esperan [advance]
 * (clic del jugador); [tick] consume las esperas de tiempo.
 */
class TutorialPlayer(
    private val records: List<TutorialRecord>,
    private val table: DlgTable,
    private val presenter: TutorialPresenter,
) {
    private var index = 0
    private var timer = 0.0
    private var busy = false

    companion object {
        /** ms por tick: el bucle del original corre a 30 fps (REA: límite en
         *  0x5aa180 = 0x1e, loop 0x40c140), así que 1 tick = 1000/30 ms. */
        const val TICK_MS = 1000.0 / 30.0
    }

    val finished: Boolean get() = index >= records.size
    val waitingForInput: Boolean get() = busy

    /** Ejecuta registros hasta el próximo paso que espera. */
    fun next() {
        while (!finished && !busy && timer <= 0) runOne()
    }

    private fun runOne() {
        val r = records[index]
        index++
        when (r.code) {
            0xeb -> { presenter.showBust(if (r.ref == 1) 1 else 0); busy = true }
            0xed -> { presenter.showText(r.ref, r.param, table.line(r.ref)); busy = true }
            0xef -> presenter.moveCursor(r.ref, r.param, r.extra, r.side)
            0xf0 -> presenter.stopCursor()
            0xf1 -> timer = r.ref.toDouble()
            0xec -> presenter.clear()
            0xf2 -> presenter.panel(r.ref, r.param)
            0xf3 -> busy = true
            0x0004 -> { presenter.finish(); index = records.size }
            else -> Unit
        }
    }

    /** Consume ms; al agotar la espera sigue el guion. */
    fun tick(ms: Double) {
        if (busy || finished) return
        if (timer > 0) {
            timer -= ms / TICK_MS
            if (timer > 0) return
            timer = 0.0
        }
        next()
    }

    /** Clic del jugador: libera el paso que esperaba. */
    fun advance() {
        if (!busy) return
        busy = false
        next()
    }
}

/** Cantidad de guiones por juego (extraídos: Yugi 4, Kaiba 6, Joey 0). */
fun tutorialCount(game: String): Int = when (game) {
    "yugi" -> 4
    "kaiba" -> 6
    else -> 0
}

/** Items del menú: los N tutoriales + "Fin". */
fun tutorialMenuItems(count: Int): List<String> =
    (1..count).map { "Tutorial $it" } + tr("Fin")
