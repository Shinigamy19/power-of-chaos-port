package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import android.graphics.Bitmap
import android.os.Handler
import android.widget.ImageView
import android.widget.TextView

/**
 * The original's card change in a detail panel (60 fps recording, L167):
 * the old card narrows and fades out, the new one widens and fades in
 * ([DeckEditorPresenter.flipFrame]), while the name, type label and
 * description type out one after the other ([DeckEditorPresenter.typedLengths]).
 * Both run on one 60 fps clock. Shared by the deck editor and the card list.
 */
class CardFlip(
    private val handler: Handler,
    private val art: ImageView,
    private val name: TextView,
    private val type: TextView,
    private val desc: TextView,
    private val onDone: () -> Unit = {},
) {
    private var tick: Runnable? = null

    /** Flips from [oldArt] (null = no old card: the new one simply grows in) to [newArt]. */
    fun start(oldArt: Bitmap?, newArt: Bitmap?, nameText: String, typeText: String, descText: String) {
        stop()
        art.setImageBitmap(oldArt ?: newArt)
        var shownNew = oldArt == null
        val startMs = GameClock.now()
        val runnable = object : Runnable {
            override fun run() {
                val frame = ((GameClock.now() - startMs) * 60 / 1000).toInt()
                val (showNew, scale) = DeckEditorPresenter.flipFrame(frame)
                if (showNew && !shownNew) {
                    art.setImageBitmap(newArt)
                    shownNew = true
                }
                art.scaleX = scale
                art.alpha = scale
                val (n, t, d) = DeckEditorPresenter.typedLengths(
                    frame, nameText.length, typeText.length, descText.length,
                )
                name.text = nameText.substring(0, n)
                type.text = typeText.substring(0, t)
                desc.text = descText.substring(0, d)
                val done = frame >= DeckEditorPresenter.FLIP_FRAMES && n == nameText.length &&
                    t == typeText.length && d == descText.length
                if (done) {
                    tick = null
                    onDone()
                } else {
                    handler.postDelayed(this, GameClock.delay(16))
                }
            }
        }
        tick = runnable
        runnable.run()
    }

    /** Cancels a running flip and leaves the art at rest. */
    fun stop() {
        tick?.let { handler.removeCallbacks(it) }
        tick = null
        art.scaleX = 1f
        art.alpha = 1f
    }
}
