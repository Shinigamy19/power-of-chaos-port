package com.reaprojects.poc.ui

/**
 * Reads a bust-up scene script (`chrome/<c>/bust_up/<layout>.txt`, the same files the reference loads) into
 * a [CutInScene]. Format: line 1 the base picture and its `XXXYYY` position, lines 2-5 the clip quad
 * (all `null.bmp`), then groups: a `null.bmp<TAB>N` header (N = animation code) followed by that
 * group's frames, each `file<TAB>[<TAB>]XXXYYY`.
 *
 * Every group becomes an animated layer ([PortraitAnimation]): codes 1/2 mouth and eyes, 3/8 sweat,
 * 4 a late frame, 5 sparkle, 6 fade, 7 steps and Joey's hand 10/11.
 */
object PortraitScript {

    private val FRAME = Regex("""^(\S+)\t+(\d{6})""")
    private val HEADER = Regex("""^null\.bmp\t+(\d{1,5})\b""", RegexOption.IGNORE_CASE)

    private class Item(val file: String, val x: Int, val y: Int)

    fun parse(key: String, text: String): CutInScene? {
        val lines = text.replace("\r", "").lines().map { it.substringBefore("//").trimEnd() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return null
        val base = frame(lines[0]) ?: return null
        val layers = mutableListOf(
            CutInLayer(path(base.file), null, base.x, base.y, CutInLayer.Key.FLOOD),
        )
        var i = 5
        while (i < lines.size) {
            val header = HEADER.find(lines[i])
            if (header == null) { i++; continue }
            val fullCode = header.groupValues[1].toInt()
            val frames = mutableListOf<Item>()
            i++
            while (i < lines.size && HEADER.find(lines[i]) == null) {
                frame(lines[i])?.let { frames += it }
                i++
            }
            if (frames.isNotEmpty()) {
                val group = PortraitAnimation.Group(fullCode, frames.map { PortraitAnimation.Frame(path(it.file), it.x, it.y) })
                layers += CutInLayer(group.frames[0].path, null, frames[0].x, frames[0].y, CutInLayer.Key.FLOOD, anim = group)
            }
        }
        return CutInScene(key, layers[0].artPath, layers)
    }

    private fun frame(line: String): Item? {
        val m = FRAME.find(line.replace(Regex("""\t+"""), "\t")) ?: return null
        val coords = m.groupValues[2]
        return Item(m.groupValues[1], coords.substring(0, 3).toInt(), coords.substring(3).toInt())
    }

    /** `reaction/reaction03_1.bmp` -> `bust_up/reaction/reaction03_1` (the loader tries bmp then png). */
    private fun path(file: String) = "bust_up/" + file.substringBeforeLast('.')
}
