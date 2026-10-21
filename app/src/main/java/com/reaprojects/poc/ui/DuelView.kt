package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.view.MotionEvent
import com.reaprojects.poc.engine.DuelState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Playable duel field: one GLSurfaceView with a minimal ES 2.0 textured
 * quad batcher — background, the 5+5 card slots per side, face-down card
 * backs, per-card-id texture cache from the bundle Bitmaps (loaded with
 * BitmapFactory, no image libraries), and a yellow selection highlight.
 * All text and buttons live in ordinary Android Views layered ON TOP by
 * [DuelActivity]; this view only draws and resolves field taps.
 *
 * Touch: a tap is mapped to (player, zone, monsterRow) with the same
 * layout bands the renderer draws (see [FieldLayout]).
 */
class DuelView(context: Context, art: (Int) -> Bitmap?) : GLSurfaceView(context) {

    interface SlotTapListener {
        /** player 1 = opponent, 0 = human; monsterRow false = spell/trap row. */
        fun onSlotTap(player: Int, zone: Int, monsterRow: Boolean)
    }

    var slotTapListener: SlotTapListener? = null
    private val duelRenderer = DuelRenderer(art)

    init {
        setEGLContextClientVersion(2)
        setRenderer(duelRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        keepScreenOn = true
    }

    fun update(state: DuelState?, highlights: Set<Int>) = duelRenderer.update(state, highlights)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            duelRenderer.hitTest(event.x, event.y)?.let { (player, zone, monsterRow) ->
                slotTapListener?.onSlotTap(player, zone, monsterRow)
            }
        }
        return true
    }
}

/** Shared slot-grid geometry between the renderer and hit testing. */
object FieldLayout {
    // Row tops as a fraction of view height: opp s/t, opp monsters,
    // my monsters, my s/t (the hand strip overlay covers the very bottom).
    private val ROW_TOP = floatArrayOf(0.06f, 0.30f, 0.54f, 0.78f)
    private const val SLOT_W_FRAC = 0.10f
    private const val COL_PITCH_FRAC = 0.115f
    private const val CARD_ASPECT = 72f / 50f  // mini art is 50x72

    /** Left/top/right/bottom in pixels for one slot, or null for bad input. */
    fun slotRect(player: Int, zone: Int, monsterRow: Boolean, w: Int, h: Int): FloatArray? {
        if (player !in 0..1 || zone !in 0..4) return null
        val row = when {
            player == 1 && !monsterRow -> 0
            player == 1 && monsterRow -> 1
            player == 0 && monsterRow -> 2
            else -> 3
        }
        val slotW = w * SLOT_W_FRAC
        val slotH = slotW * CARD_ASPECT
        val centerX = w * (0.5f + (zone - 2) * COL_PITCH_FRAC)
        val top = h * ROW_TOP[row]
        return floatArrayOf(centerX - slotW / 2, top, centerX + slotW / 2, top + slotH)
    }

    fun hitTest(x: Float, y: Float, w: Int, h: Int): Triple<Int, Int, Boolean>? {
        for (player in intArrayOf(1, 0)) {
            for (monsterRow in booleanArrayOf(true, false)) {
                for (zone in 0..4) {
                    val r = slotRect(player, zone, monsterRow, w, h) ?: continue
                    // Slightly generous vertical band for fat fingers.
                    if (x >= r[0] && x <= r[2] && y >= r[1] - h * 0.02f && y <= r[3] + h * 0.02f) {
                        return Triple(player, zone, monsterRow)
                    }
                }
            }
        }
        return null
    }
}

private class DuelRenderer(private val art: (Int) -> Bitmap?) : GLSurfaceView.Renderer {

    @Volatile
    private var state: DuelState? = null
    @Volatile
    private var highlights: Set<Int> = emptySet()

    private var width = 0
    private var height = 0

    private var program = 0
    private var uTexLoc = 0
    private var uTintLoc = 0
    private var whiteTex = 0
    private var backTex = 0
    private val cardTex = HashMap<Int, Int>()

    private val quad: FloatBuffer = ByteBuffer
        .allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    fun update(state: DuelState?, highlights: Set<Int>) {
        this.state = state
        this.highlights = highlights
    }

    fun hitTest(x: Float, y: Float): Triple<Int, Int, Boolean>? =
        if (width == 0 || height == 0) null else FieldLayout.hitTest(x, y, width, height)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.05f, 0.10f, 0.06f, 1.0f)
        program = buildProgram()
        whiteTex = solidTexture(Color.rgb(38, 66, 42))
        backTex = textureFrom(cardBackBitmap())
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w
        height = h
        GLES20.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)
        // Background field.
        drawQuad(0f, 0f, width.toFloat(), height.toFloat(), whiteTex, tint = 1f)

        val state = state ?: return
        // Opponent spell/trap row then monster row, then mine.
        for (player in intArrayOf(1, 0)) {
            val monRow = state.mon[player]
            val stRow = state.st[player]
            for (zone in 0..4) {
                drawSlot(player, zone, monsterRow = true, monRow[zone]?.let {
                    CardFace(it.id, it.down, it.pos == "def")
                }, highlights)
                drawSlot(player, zone, monsterRow = false, stRow[zone]?.let {
                    CardFace(it.id, it.down, defense = false)
                }, highlights)
            }
        }
    }

    private data class CardFace(val id: Int, val down: Boolean, val defense: Boolean)

    private fun drawSlot(
        player: Int,
        zone: Int,
        monsterRow: Boolean,
        face: CardFace?,
        highlights: Set<Int>,
    ) {
        val rect = FieldLayout.slotRect(player, zone, monsterRow, width, height) ?: return
        if (face == null) {
            // Empty slot hint.
            drawQuad(rect[0], rect[1], rect[2], rect[3], whiteTex, tint = 0.6f)
            return
        }
        val texture = if (face.down) backTex else textureFor(face.id)
        if (monsterRow && face.defense && !face.down) {
            // Defense position: rotate the card 90°, centered on the slot.
            val cx = (rect[0] + rect[2]) / 2
            val cy = (rect[1] + rect[3]) / 2
            val halfH = (rect[2] - rect[0]) / 2
            val halfW = (rect[3] - rect[1]) / 2
            drawQuad(cx - halfW, cy - halfH, cx + halfW, cy + halfH, texture, tint = 1f)
        } else {
            drawQuad(rect[0], rect[1], rect[2], rect[3], texture, tint = 1f)
        }
        if (player == 0 && monsterRow && zone in highlights) {
            drawBorder(rect)
        }
    }

    private fun drawBorder(rect: FloatArray) {
        val border = 6f
        drawQuad(rect[0] - border, rect[1] - border, rect[2] + border, rect[1], whiteTex, tint = 2.4f)
        drawQuad(rect[0] - border, rect[3], rect[2] + border, rect[3] + border, whiteTex, tint = 2.4f)
        drawQuad(rect[0] - border, rect[1], rect[0], rect[3], whiteTex, tint = 2.4f)
        drawQuad(rect[2], rect[1], rect[2] + border, rect[3], whiteTex, tint = 2.4f)
    }

    private fun textureFor(id: Int): Int {
        cardTex[id]?.let { return it }
        val bitmap = art(id) ?: return whiteTex
        val texture = textureFrom(bitmap)
        cardTex[id] = texture
        return texture
    }

    // ------------------------------------------------------- GL plumbing

    private fun drawQuad(l: Float, t: Float, r: Float, b: Float, texture: Int, tint: Float) {
        val x0 = l / width * 2f - 1f
        val x1 = r / width * 2f - 1f
        val y0 = 1f - t / height * 2f
        val y1 = 1f - b / height * 2f
        quad.clear()
        quad.put(floatArrayOf(x0, y0, 0f, 0f))
        quad.put(floatArrayOf(x1, y0, 1f, 0f))
        quad.put(floatArrayOf(x0, y1, 0f, 1f))
        quad.put(floatArrayOf(x1, y1, 1f, 1f))
        quad.position(0)

        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 16, quad.position(2))
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glEnableVertexAttribArray(1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glUniform1i(uTexLoc, 0)
        GLES20.glUniform1f(uTintLoc, tint)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun buildProgram(): Int {
        val vertexShader = compile(
            GLES20.GL_VERTEX_SHADER,
            """
            attribute vec2 aPos;
            attribute vec2 aUV;
            varying vec2 vUV;
            void main() { vUV = aUV; gl_Position = vec4(aPos, 0.0, 1.0); }
            """.trimIndent(),
        )
        val fragmentShader = compile(
            GLES20.GL_FRAGMENT_SHADER,
            """
            precision mediump float;
            varying vec2 vUV;
            uniform sampler2D uTex;
            uniform float uTint;
            void main() {
                vec4 tex = texture2D(uTex, vUV);
                gl_FragColor = vec4(tex.rgb * uTint, tex.a);
            }
            """.trimIndent(),
        )
        val result = GLES20.glCreateProgram()
        GLES20.glAttachShader(result, vertexShader)
        GLES20.glAttachShader(result, fragmentShader)
        GLES20.glBindAttribLocation(result, 0, "aPos")
        GLES20.glBindAttribLocation(result, 1, "aUV")
        GLES20.glLinkProgram(result)
        uTexLoc = GLES20.glGetUniformLocation(result, "uTex")
        uTintLoc = GLES20.glGetUniformLocation(result, "uTint")
        return result
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            android.util.Log.e("PoC", "shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}")
        }
        return shader
    }

    private fun solidTexture(color: Int): Int = textureFrom(
        Bitmap.createBitmap(intArrayOf(color), 1, 1, Bitmap.Config.ARGB_8888),
    )

    private fun textureFrom(bitmap: Bitmap): Int {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        return textures[0]
    }

    private fun cardBackBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(50, 72, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(92, 24, 34))
        val border = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.rgb(212, 175, 55)
        }
        canvas.drawRect(4f, 4f, 45f, 67f, border)
        canvas.drawCircle(25f, 36f, 12f, border)
        return bitmap
    }
}
