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
import android.os.Handler
import android.os.Looper
import com.reaprojects.poc.audio.AudioDirector
import com.reaprojects.poc.audio.SoundBank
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
import com.reaprojects.poc.net.RelayDirectory
import com.reaprojects.poc.net.RelaySocket
import java.util.concurrent.atomic.AtomicBoolean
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

    @Volatile
    private var relaySocket: RelaySocket? = null
    private val hostClaimed = AtomicBoolean(false)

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
        localName = getSharedPreferences(PREFS_LAN, MODE_PRIVATE).getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_NAME
        plan.notice?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        // The original's screen needs the Joey pack's `lan_duel` art; without it the plain lobby stays.
        if (!showArtScreen()) buildUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        discovering = false
        ui.removeCallbacksAndMessages(null)
        music?.releaseSoon()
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

    private fun setControlsEnabled(enabled: Boolean) {
        if (::hostButton.isInitialized) hostButton.isEnabled = enabled
        if (::joinButton.isInitialized) joinButton.isEnabled = enabled
        if (::ipField.isInitialized) ipField.isEnabled = enabled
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
            artView?.model?.reverse()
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

        hostClaimed.set(false)
        busy = true
        setControlsEnabled(false)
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
                    // A relay guest already got in: closing the server cut this accept short.
                    if (hostClaimed.get()) return@runOnUiThread
                    val reason = outcome.exceptionOrNull()?.message ?: tr("Error desconocido.")
                    resetLobby()
                    updateStatus(tr("No se pudo iniciar: %s", reason))
                    artView?.model?.reverse()
                    if (!isFinishing) {
                        AlertDialog.Builder(this)
                            .setTitle(tr("Duelo LAN"))
                            .setMessage(reason)
                            .setPositiveButton(tr("Cerrar"), null)
                            .showThemed(this, game)
                    }
                    return@runOnUiThread
                }
                completeHost(deal, viaRelay = false)
            }
        }
        startRelayHost(hostClaimed) { completeHost(it, viaRelay = true) }
    }

    /** The first guest in, by TCP or through a relay room, takes the duel; the other way in is closed. */
    private fun completeHost(deal: LanHandoff.Deal, viaRelay: Boolean) {
        runOnUiThread {
            if (!hostClaimed.compareAndSet(false, true)) {
                deal.close()
                return@runOnUiThread
            }
            handedOff = true
            runCatching { responder?.close() }
            responder = null
            runCatching { server?.close() }
            server = null
            if (!viaRelay) runCatching { relaySocket?.close() }
            relaySocket = null
            LanHandoff.put(deal)
            DuelActivity.startLan(this, game, LanRole.HOST)
            finish()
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
        joinHost(host, LanDefaults.DUEL_PORT)
    }

    private fun joinHost(host: String, port: Int, code: String? = null) {
        busy = true
        setControlsEnabled(false)
        updateStatus(tr("Conectando a %s:%s…", host, port))
        thread(name = "lan-join-lobby") {
            val outcome = runCatching {
                if (code != null) {
                    // A room on a relay server: same handshake, over its WebSocket.
                    val socket = RelaySocket.open(host, port, "guest", game, localName, code)
                    try {
                        LanLobby.negotiateGuest(socket, game, localName, localDeckIds)
                    } catch (e: Exception) {
                        socket.close()
                        throw e
                    }
                } else {
                    LanLobby.join(
                        host = host,
                        port = port,
                        game = game,
                        localName = localName,
                        localDeck = localDeckIds,
                    )
                }
            }
            runOnUiThread {
                val deal = outcome.getOrNull()
                if (deal == null) {
                    val reason = outcome.exceptionOrNull()?.message ?: tr("Error desconocido.")
                    resetLobby()
                    updateStatus(reason)
                    artView?.model?.resume()
                    AlertDialog.Builder(this)
                        .setTitle(tr("No se pudo conectar"))
                        .setMessage(reason)
                        .setPositiveButton(tr("Cerrar"), null)
                        .showThemed(this, game)
                    return@runOnUiThread
                }
                handedOff = true
                if (code == null) {
                    getSharedPreferences(PREFS_LAN, MODE_PRIVATE).edit().putString(KEY_LAST_HOST, host).apply()
                }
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

    // ------------------------------------------------------ the original's screen

    private var artView: LanConnectView? = null
    private var music: AudioDirector? = null
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val view = artView ?: return
            view.step()
            if (view.model.state == 5 && !busy) startRole(view)
            ui.postDelayed(this, 1000L / 30)
        }
    }

    @Volatile
    private var discovering = false

    private fun showArtScreen(): Boolean {
        val joey = repo.packDir("joey")
        val layout = File(joey, "chrome/j/lan_duel/connect.txt").takeIf { it.isFile } ?: return false
        val art = LanConnectArt.load(ChromeArt(listOf(joey), Games.chromeDir("joey")), layout.readBytes()) ?: return false
        val view = LanConnectView(this, art)
        view.name = localName
        view.listener = object : LanConnectView.Listener {
            override fun onEditName() = editName(view)
            override fun onNameConfirmed(name: String) {
                localName = name.take(LanConnectView.MAX_NAME)
                getSharedPreferences(PREFS_LAN, MODE_PRIVATE).edit().putString(KEY_NAME, localName).apply()
                music?.ui("decide")  // lan_connect.gd _sound("decide")
                view.model.confirmName()
            }
            override fun onRole(host: Boolean) {
                music?.ui("decide")
                view.model.pick(host)
            }
            override fun onSession(info: LanHostInfo) {
                if (busy) return
                music?.ui("decide")
                view.model.waiting()
                stopDiscovery()
                joinHost(info.address, info.port, info.code)
            }
            override fun onManualAddress() = askAddress(view)
        }
        artView = view
        setContentView(view)
        music = runCatching {
            AudioDirector(SoundBank(File(joey, "audio/joey"), "joey")).also { it.onLanMenu() }
        }.getOrNull()
        ui.post(tick)
        return true
    }

    private fun editName(view: LanConnectView) {
        val field = EditText(this).apply {
            setText(view.name)
            setSelection(text.length)
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(LanConnectView.MAX_NAME))
        }
        AlertDialog.Builder(this)
            .setView(field)
            .setPositiveButton(tr("Aceptar")) { _, _ -> view.name = field.text.toString().trim() }
            .setNegativeButton(tr("Cancelar"), null)
            .showThemed(this, game)
    }

    /** Broadcasts are often dropped (hotspots, VPNs): a long press on the empty list types the IP. */
    private fun askAddress(view: LanConnectView) {
        val field = EditText(this).apply {
            hint = "192.168.0.10"
            setSingleLine()
            setText(getSharedPreferences(PREFS_LAN, MODE_PRIVATE).getString(KEY_LAST_HOST, ""))
        }
        AlertDialog.Builder(this)
            .setTitle(tr("IP del anfitrión o código de sala"))
            .setView(field)
            .setPositiveButton(tr("Unirse")) { _, _ ->
                val host = field.text.toString().trim()
                if (host.isNotEmpty() && !busy) {
                    view.model.waiting()
                    stopDiscovery()
                    if (ROOM_CODE.matches(host)) {
                        // A typed room code: join it on the saved room server.
                        thread(name = "lan-room-code") {
                            val server = relayServers().firstOrNull()
                            runOnUiThread {
                                if (server != null) {
                                    joinHost(server.first, server.second, host.uppercase())
                                } else {
                                    view.model.resume()
                                    updateStatus(tr("Guarda primero un servidor de salas."))
                                }
                            }
                        }
                    } else {
                        joinHost(host, LanDefaults.DUEL_PORT)
                    }
                }
            }
            .setNeutralButton(tr("Servidor de salas")) { _, _ ->
                // Saves a relay server (`ip` or `ip:port`); its rooms then show up in the list.
                getSharedPreferences(PREFS_LAN, MODE_PRIVATE).edit()
                    .putString(KEY_RELAY, field.text.toString().trim()).apply()
            }
            .setNegativeButton(tr("Cancelar"), null)
            .showThemed(this, game)
    }

    /** State 5: the shutter is down, start the chosen role. */
    private fun startRole(view: LanConnectView) {
        val host = view.model.choice == 1
        view.model.started(host)
        if (host) beginHost() else startDiscovery(view)
    }

    /** `Lan.browse`: probes every 0.5 s; a session not heard for 3 s leaves the list. */
    private fun startDiscovery(view: LanConnectView) {
        discovering = true
        thread(name = "lan-discovery-live") {
            val seen = LinkedHashMap<String, Pair<LanHostInfo, Long>>()
            while (discovering) {
                val now = System.currentTimeMillis()
                DiscoveryScanner.scan(timeoutMs = 500).forEach { seen["${it.address}:${it.port}"] = it to now }
                relayServers().forEach { (address, port) ->
                    RelayDirectory.rooms(address, port, game).forEach { seen["$address:$port/${it.code}"] = it to now }
                }
                seen.values.removeAll { now - it.second >= SESSION_TIMEOUT_MS }
                val list = seen.values.map { it.first }.sortedBy { it.address }
                runOnUiThread { if (discovering) view.sessions = list }
            }
        }
    }

    /** Relay servers to look at: the one saved by the player plus whatever answers the LAN probe. */
    private fun relayServers(): Set<Pair<String, Int>> {
        val servers = LinkedHashSet<Pair<String, Int>>()
        getSharedPreferences(PREFS_LAN, MODE_PRIVATE).getString(KEY_RELAY, null)?.takeIf { it.isNotBlank() }?.let {
            val host = it.substringBefore(':')
            val port = it.substringAfter(':', "").toIntOrNull() ?: RelaySocket.DEFAULT_PORT
            servers += host to port
        }
        servers += RelayDirectory.probe()
        return servers
    }

    /** Hosting also opens a room on a relay when one is around, so browser and Godot guests can find it. */
    private fun startRelayHost(claimed: AtomicBoolean, finish: (LanHandoff.Deal) -> Unit) {
        val masks = PackRepository.poolsMasks(pack.poolsBin)
        val gameBit = Games.bit(game)
        val seed = System.nanoTime()
        val startingPlayer = Random().nextInt(2)
        thread(name = "lan-relay-host") {
            var socket: RelaySocket? = null
            try {
                val (address, port) = relayServers().firstOrNull() ?: return@thread
                socket = RelaySocket.open(address, port, "host", game, localName)
                relaySocket = socket
                socket.awaitPeer(RELAY_WAIT_MS)
                val deal = LanLobby.negotiateHost(
                    socket, game, localName, localDeckIds, seed, startingPlayer,
                ) { peerDeck ->
                    val validation = DeckValidator.validate(peerDeck, masks, gameBit)
                    if (validation.ok) null else validation.message
                }
                finish(deal)
            } catch (e: Exception) {
                // Another way in may have won already; a relay that fails just stays out of the way.
                if (!claimed.get()) runCatching { socket?.close() }
            }
        }
    }

    private fun stopDiscovery() {
        discovering = false
        artView?.sessions = emptyList()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = artView
        if (view == null) {
            super.onBackPressed()
            return
        }
        music?.ui("return")  // lan_connect.gd: every way back asks for return.wav
        when (view.model.state) {
            1, 3 -> finish()
            6, 7 -> {
                stopDiscovery()
                resetLobby()
                view.model.reverse()
            }
        }
    }

    private fun resetLobby() {
        busy = false
        setControlsEnabled(true)
        runCatching { responder?.close() }
        responder = null
        runCatching { server?.close() }
        server = null
        runCatching { relaySocket?.close() }
        relaySocket = null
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
        const val KEY_NAME = "name"
        const val KEY_RELAY = "relay"
        private const val RELAY_WAIT_MS = 10 * 60 * 1000
        private const val SESSION_TIMEOUT_MS = 3_000L

        /** Name offered the first time; the player edits it on the LAN screen and the choice is kept. */
        const val DEFAULT_NAME = "Shinigamy19"
        private val ROOM_CODE = Regex("[A-Za-z]{4}")

        fun start(context: Context, game: String) {
            context.startActivity(Intent(context, LanLobbyActivity::class.java).putExtra(EXTRA_GAME, game))
        }
    }
}
