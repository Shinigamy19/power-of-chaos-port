package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.GameText.tr
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.deck.DeckBytes
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.engine.NativeEngine
import com.reaprojects.poc.net.DiscoveryResponder
import com.reaprojects.poc.net.DiscoveryScanner
import com.reaprojects.poc.net.LanAddress
import com.reaprojects.poc.net.LanDefaults
import com.reaprojects.poc.net.LanHandoff
import com.reaprojects.poc.net.LanHostInfo
import com.reaprojects.poc.net.LanLobby
import com.reaprojects.poc.net.LanLobbyException
import com.reaprojects.poc.net.LanRole
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.Random
import kotlin.concurrent.thread

/**
 * LAN lobby (S18/T55): the two-phone entry that the original's
 * "Duelo LAN entre 2 jugadores" row always promised.
 *
 * One device HOSTS (it will own the native duel), the other JOINS with the
 * host's IP. Both need the same game's content pack; both bring their own
 * validated deck. The lobby does ONLY the negotiation (game match, deck
 * legality, starting player) and then hands the open socket to
 * [DuelActivity], which renders the duel with the same 800x600 screen as
 * the single-player mode.
 *
 * Discovery is a convenience: the host answers UDP probes so the guest can
 * pick it from a list; typing the IP always works (hotspots/VPNs often
 * drop broadcasts).
 */
class LanLobbyActivity : PortActivity() {

    private lateinit var repo: PackRepository
    private lateinit var pack: PackRepository.Pack
    private lateinit var game: String
    private lateinit var localDeckIds: IntArray
    private lateinit var localName: String

    private lateinit var status: TextView
    private lateinit var hostButton: Button
    private lateinit var joinButton: Button
    private lateinit var ipField: EditText

    private var server: ServerSocket? = null
    private var responder: DiscoveryResponder? = null
    private var busy = false

    /** True once a deal was parked for DuelActivity: never close it here. */
    private var handedOff = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: Games.ALL.first().first
        NativeEngine.ensureLoaded()
        repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        pack = try {
            repo.load(game)
        } catch (e: PackMissingException) {
            AlertDialog.Builder(this)
                .setTitle(tr("Content pack faltante"))
                .setMessage(e.message)
                .setPositiveButton(tr("Salir")) { _, _ -> finish() }
                .setCancelable(false)
                .showThemed(this, game)
            return
        }
        val masks = PackRepository.poolsMasks(pack.poolsBin)
        val plan = DeckValidator.plan(
            DeckStore.forApp(filesDir).load(game),
            game,
            masks,
            Games.bit(game),
        )
        val random = Random()
        val resolved = DeckBytes.resolve(NativeEngine, plan, pack.playerDeck) {
            repo.opponentDeck(pack, random)
        }
        if (resolved == null) {
            AlertDialog.Builder(this)
                .setTitle(tr("Mazo no disponible"))
                .setMessage(tr("No se pudo leer tu mazo ni el del juego. Revisá el content pack."))
                .setPositiveButton(tr("Salir")) { _, _ -> finish() }
                .setCancelable(false)
                .showThemed(this, game)
            return
        }
        localDeckIds = resolved
        localName = (Build.MODEL ?: "Android").replace('_', ' ').ifBlank { "Android" }
        plan.notice?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        buildUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { server?.close() }
        runCatching { responder?.close() }
        server = null
        responder = null
        if (!handedOff) LanHandoff.clear()
    }

    // ---------------------------------------------------------- layout

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 12, 16))
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        root.addView(TextView(this).apply {
            text = tr("Duelo LAN · %s", Games.label(game))
            setTextColor(Color.rgb(232, 214, 160))
            textSize = 24f
        })
        root.addView(TextView(this).apply {
            text = tr("Tu dispositivo: %s · mazo de %s cartas", localName, localDeckIds.size)
            setTextColor(Color.rgb(180, 180, 190))
            textSize = 14f
            setPadding(0, dp(4), 0, dp(12))
        })

        val columns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        columns.addView(hostPanel(), weight(1f))
        columns.addView(View(this), LinearLayout.LayoutParams(dp(16), 1))
        columns.addView(joinPanel(), weight(1f))
        root.addView(columns, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

        status = TextView(this).apply {
            setTextColor(Color.rgb(150, 200, 235))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(status)

        setContentView(root)
        updateStatus(tr("Elegí hospedar o unirte. Los dos equipos deben estar en la misma red Wi-Fi."))
    }

    private fun hostPanel(): View = panel().apply {
        addView(panelTitle(tr("HOSPEDAR")))
        addView(panelBody(hostAddressText()))
        hostButton = primaryButton(tr("Crear duelo LAN")) { beginHost() }
        addView(hostButton)
    }

    private fun joinPanel(): View = panel().apply {
        addView(panelTitle(tr("UNIRSE")))
        addView(panelBody(tr("Escribí la IP del anfitrión (la ves en su pantalla).")))
        ipField = EditText(this@LanLobbyActivity).apply {
            hint = "192.168.0.10"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine()
            // Remembers the last host (or a deep-link/debug extra): the most
            // common case is re-joining the same phone after a disconnect.
            setText(
                intent.getStringExtra(EXTRA_HOST)
                    ?: getSharedPreferences(PREFS_LAN, MODE_PRIVATE).getString(KEY_LAST_HOST, ""),
            )
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(120, 120, 130))
            textSize = 16f
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        addView(ipField)
        val row = LinearLayout(this@LanLobbyActivity).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(secondaryButton(tr("Buscar")) { beginDiscovery() }, weight(1f))
        row.addView(View(this@LanLobbyActivity), LinearLayout.LayoutParams(dp(8), 1))
        joinButton = secondaryButton(tr("Unirse")) { beginJoin() }
        row.addView(joinButton, weight(1f))
        addView(row)
    }

    private fun panel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.rgb(24, 24, 30))
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun panelTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.rgb(232, 214, 160))
        textSize = 18f
        setPadding(0, 0, 0, dp(8))
    }

    private fun panelBody(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.rgb(180, 180, 190))
        textSize = 13f
        setPadding(0, 0, 0, dp(10))
    }

    private fun primaryButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 16f
        setOnClickListener { if (!busy) action() }
        setPadding(0, dp(8), 0, dp(8))
    }

    private fun secondaryButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 14f
        setOnClickListener { if (!busy) action() }
    }

    private fun weight(value: Float) = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, value)

    private fun hostAddressText(): String {
        val ip = LanAddress.primary()
        return if (ip == null) {
            tr("Sin Wi-Fi/Ethernet detectado. Igual podés intentarlo: el invitado deberá usar la IP de este equipo.\nPuerto %s.", LanDefaults.DUEL_PORT)
        } else {
            tr("Tu IP: %s\nPuerto: %s\nEl invitado debe escribirla con \"Unirse\".", ip, LanDefaults.DUEL_PORT)
        }
    }

    private fun updateStatus(text: String) {
        if (::status.isInitialized) status.text = text
    }

    // ----------------------------------------------------------- host

    private fun beginHost() {
        if (busy) return
        val socket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(LanDefaults.DUEL_PORT))
                soTimeout = 0
            }
        } catch (e: Exception) {
            AlertDialog.Builder(this)
                .setTitle(tr("No se pudo hospedar"))
                .setMessage(
                    tr("El puerto %s está ocupado o no se puede abrir (%s). Cerrá otra instancia del juego e intentá de nuevo.", LanDefaults.DUEL_PORT, e.message),
                )
                .setPositiveButton(tr("Cerrar"), null)
                .showThemed(this, game)
            return
        }
        server = socket
        responder = runCatching {
            DiscoveryResponder(
                discoveryPort = LanDefaults.DISCOVERY_PORT,
                game = game,
                name = localName,
                duelPort = LanDefaults.DUEL_PORT,
            ).also { it.start() }
        }.getOrNull()

        busy = true
        hostButton.isEnabled = false
        joinButton.isEnabled = false
        ipField.isEnabled = false
        updateStatus(tr("Esperando al rival en %s:%s…", LanAddress.primary() ?: tr("esta red"), LanDefaults.DUEL_PORT))
        val masks = PackRepository.poolsMasks(pack.poolsBin)
        val gameBit = Games.bit(game)
        val seed = System.nanoTime()
        val startingPlayer = Random().nextInt(2)

        thread(name = "lan-host-lobby") {
            val outcome = runCatching {
                LanLobby.host(
                    server = socket,
                    game = game,
                    localName = localName,
                    localDeck = localDeckIds,
                    seed = seed,
                    startingPlayer = startingPlayer,
                    validatePeerDeck = { peerDeck ->
                        val validation = DeckValidator.validate(peerDeck, masks, gameBit)
                        if (validation.ok) null else validation.message
                    },
                )
            }
            runOnUiThread {
                val deal = outcome.getOrNull()
                if (deal == null) {
                    val reason = outcome.exceptionOrNull()?.message ?: tr("Error desconocido.")
                    resetLobby()
                    updateStatus(tr("No se pudo iniciar: %s", reason))
                    if (!isFinishing) {
                        AlertDialog.Builder(this)
                            .setTitle(tr("Duelo LAN"))
                            .setMessage(reason)
                            .setPositiveButton(tr("Cerrar"), null)
                            .showThemed(this, game)
                    }
                    return@runOnUiThread
                }
                handedOff = true
                runCatching { responder?.close() }
                responder = null
                runCatching { socket.close() }
                server = null
                LanHandoff.put(deal)
                DuelActivity.startLan(this, game, LanRole.HOST)
                finish()
            }
        }
    }

    // ----------------------------------------------------------- join

    private fun beginJoin() {
        if (busy) return
        val host = ipField.text.toString().trim()
        if (host.isEmpty()) {
            Toast.makeText(this, tr("Escribí la IP del anfitrión."), Toast.LENGTH_SHORT).show()
            return
        }
        busy = true
        hostButton.isEnabled = false
        joinButton.isEnabled = false
        ipField.isEnabled = false
        updateStatus(tr("Conectando a %s:%s…", host, LanDefaults.DUEL_PORT))
        thread(name = "lan-join-lobby") {
            val outcome = runCatching {
                LanLobby.join(
                    host = host,
                    port = LanDefaults.DUEL_PORT,
                    game = game,
                    localName = localName,
                    localDeck = localDeckIds,
                )
            }
            runOnUiThread {
                val deal = outcome.getOrNull()
                if (deal == null) {
                    val reason = outcome.exceptionOrNull()?.message ?: tr("Error desconocido.")
                    resetLobby()
                    updateStatus(reason)
                    AlertDialog.Builder(this)
                        .setTitle(tr("No se pudo conectar"))
                        .setMessage(reason)
                        .setPositiveButton(tr("Cerrar"), null)
                        .showThemed(this, game)
                    return@runOnUiThread
                }
                handedOff = true
                getSharedPreferences(PREFS_LAN, MODE_PRIVATE).edit()
                    .putString(KEY_LAST_HOST, host)
                    .apply()
                LanHandoff.put(deal)
                DuelActivity.startLan(this, game, LanRole.GUEST)
                finish()
            }
        }
    }

    // ------------------------------------------------------ discovery

    private fun beginDiscovery() {
        if (busy) return
        updateStatus(tr("Buscando anfitriones en la red…"))
        thread(name = "lan-discovery-scan") {
            val found = DiscoveryScanner.scan()
            runOnUiThread {
                if (found.isEmpty()) {
                    updateStatus(tr("No encontré anfitriones. Escribí la IP a mano."))
                    return@runOnUiThread
                }
                updateStatus(tr("%s anfitrión(es) encontrados.", found.size))
                showHostPicker(found)
            }
        }
    }

    private fun showHostPicker(hosts: List<LanHostInfo>) {
        val labels = hosts.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(tr("Elegí el anfitrión"))
            .setItems(labels) { _, which ->
                ipField.setText(hosts[which].address)
            }
            .setNegativeButton(tr("Cancelar"), null)
            .showThemed(this, game)
    }

    private fun resetLobby() {
        busy = false
        hostButton.isEnabled = true
        joinButton.isEnabled = true
        ipField.isEnabled = true
        runCatching { responder?.close() }
        responder = null
        runCatching { server?.close() }
        server = null
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
        const val EXTRA_GAME = "game"

        /** Optional prefill for the host IP (deep link / device harness). */
        const val EXTRA_HOST = "host"

        /** Last successfully used host, remembered across launches. */
        const val PREFS_LAN = "poc_lan"
        const val KEY_LAST_HOST = "last_host"

        fun start(context: Context, game: String) {
            context.startActivity(Intent(context, LanLobbyActivity::class.java).putExtra(EXTRA_GAME, game))
        }
    }
}
