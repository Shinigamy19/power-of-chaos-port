package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Collection screen (S6/S10): the current game's POOL with owned copy
 * counts and greyed-out locked cards (progression display), a
 * "Colección: NN/POOL" header, plus a toggleable section "Cartas de
 * otros juegos" showing owned cards whose mask LACKS this game's bit —
 * greyed with "No disponible en <juego>": the visible proof of
 * forward-only compatibility. Tapping a row shows name, copies and which
 * games the card IS usable in (derived from the mask bits).
 *
 * List building lives in [CollectionPresenter] (JVM-tested); this class
 * wires Views only.
 */
class CollectionActivity : Activity() {

    private lateinit var repo: PackRepository
    private lateinit var pack: PackRepository.Pack
    private lateinit var collection: CollectionStore
    private lateinit var cardArt: CardArt

    private lateinit var game: String
    private var gameBit = 1
    private var maskById: Map<Int, Int> = emptyMap()
    private var poolIds: List<Int> = emptyList()
    private var names: Map<Int, String> = emptyMap()
    private var owned: Map<Int, Int> = emptyMap()
    private var foreignOn = false

    private lateinit var header: TextView
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        gameBit = Games.bit(game)
        NativeEngine.ensureLoaded()

        collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin"))
            .also { it.load() }
        repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        pack = try {
            repo.load(game)
        } catch (e: PackMissingException) {
            AlertDialog.Builder(this)
                .setTitle("Content pack faltante")
                .setMessage(e.message)
                .setPositiveButton("Salir") { _, _ -> finish() }
                .setCancelable(false)
                .show()
            return
        }

        // Foreign-card masks/names come from the UNION of every installed
        // pack: each pack's pools.bin only holds its own pool.
        val installed = Games.ALL.mapNotNull { (id, _) ->
            runCatching { repo.load(id) }.getOrNull()
        }
        maskById = PackRepository.unionMasks(installed.map { PackRepository.poolsMasks(it.poolsBin) })
        names = installed.flatMap { it.catalog }.associate { it.id to it.name }
        poolIds = PackRepository.poolsMasks(pack.poolsBin).keys.toList()
        owned = collection.copiesById()
        cardArt = CardArt(installed.map { repo.packDir(it.game) })

        buildUi()
        render()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::collection.isInitialized) collection.close()
    }

    // --------------------------------------------------------------- layout

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        header = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(2))
        }
        root.addView(header)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(CheckBox(this@CollectionActivity).apply {
                text = CollectionPresenter.FOREIGN_SECTION
                setOnCheckedChangeListener { _, checked ->
                    foreignOn = checked
                    render()
                }
            })
            addView(Button(this@CollectionActivity).apply {
                text = "Volver"
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(controls)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) })
        setContentView(root)
    }

    // ------------------------------------------------------------- rendering

    private fun render() {
        val poolRows = CollectionPresenter.rows(poolIds, owned, maskById, gameBit, names)
        header.text = CollectionPresenter.headerText(poolIds.size, poolRows.count { it.owned })

        list.removeAllViews()
        for (row in poolRows) list.addView(rowView(row, foreign = false))

        if (foreignOn) {
            val foreignRows = CollectionPresenter.foreignRows(owned, maskById, gameBit, names)
            sectionTitle(
                if (foreignRows.isEmpty()) {
                    "${CollectionPresenter.FOREIGN_SECTION}: ninguna poseída"
                } else {
                    "${CollectionPresenter.FOREIGN_SECTION} (poseídas fuera de ${Games.label(game)})"
                },
            )
            for (row in foreignRows) list.addView(rowView(row, foreign = true))
        }
    }

    private fun sectionTitle(text: String) {
        list.addView(TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(0xFF88CCFF.toInt())
            setPadding(dp(6), dp(10), dp(6), dp(4))
        })
    }

    private fun rowView(row: CollectionRow, foreign: Boolean): View {
        val detail = when {
            foreign -> "No disponible en ${Games.label(game)} · x${row.copies}"
            row.owned -> "x${row.copies}"
            else -> "Bloqueada · gana duelo para desbloquearla"
        }
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(3), dp(6), dp(3))
            alpha = if (row.owned) 1f else 0.45f
            isClickable = true
            setOnClickListener { showCardDialog(row, foreign) }
        }
        cell.addView(ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(52)).apply { rightMargin = dp(8) }
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(cardArt.mini(row.id))
        })
        cell.addView(TextView(this).apply {
            text = "${row.name}\n$detail"
            textSize = 14f
            gravity = Gravity.CENTER_VERTICAL
        })
        return cell
    }

    private fun showCardDialog(row: CollectionRow, foreign: Boolean) {
        val usable = if (row.usableGames.isEmpty()) {
            "Ningún juego conocido"
        } else {
            row.usableGames.joinToString(", ")
        }
        val unavailable = if (foreign) {
            "\nNo disponible en ${Games.label(game)}."
        } else if (!row.availableHere) {
            "\nNo disponible en ${Games.label(game)}."
        } else {
            ""
        }
        val state = if (row.owned) "Poseídas: ${row.copies}" else "Sin poseer"
        AlertDialog.Builder(this)
            .setTitle(row.name)
            .setMessage("$state$unavailable\nDisponible en: $usable")
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_GAME = "game"

        fun start(context: android.content.Context, game: String) {
            context.startActivity(
                Intent(context, CollectionActivity::class.java).putExtra(EXTRA_GAME, game),
            )
        }
    }
}
