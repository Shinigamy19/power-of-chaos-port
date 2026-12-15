extends SceneTree
## Nivel de presentacion del espejo LAN: dos motores juegan el mismo duelo por un
## transporte de ida y vuelta y cada lado recibe sus eventos en la DuelPresentation real
## (la misma clase que usa normal_duelo.gd), avanzando sus animaciones. Por cada ataque se
## guarda lo que cada lado dibujaria (lado del atacante, lado del objetivo, zonas y
## posiciones) y por cada resultado de batalla las banderas y las cartas que tiemblan, y se
## exige que el invitado sea el espejo exacto del anfitrion: nunca el ataque al mismo bando.
## Uso: godot --headless --path . --script res://tests/lan_presentation_test.gd

const MAX_FRAMES := 60000
const STALL_LIMIT := 3000
const CONFIRM := 0x200

var _fails := 0
# Se cargan en ejecucion (no con preload): los singletons del proyecto (Audio, CardDB)
# solo resuelven cuando el arbol ya existe, como hacen los demas tests con load().
var _presentation_script: GDScript
var _basic_effects: GDScript


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


## Transporte de ida y vuelta en memoria: lo que un lado envia lo recibe el otro.
## `is_host`/`players`/`close` completan la interfaz que usa el motor nativo de Joey.
class Loopback:
	var peer: Loopback
	var closed := false
	var is_host := false
	var sent := 0
	var queue: Array[PackedByteArray] = []

	func send(packet: PackedByteArray) -> bool:
		if closed or peer == null or peer.closed:
			return false
		peer.queue.append(packet.duplicate())
		sent += 1
		return true

	func receive() -> PackedByteArray:
		if queue.is_empty():
			return PackedByteArray()
		return queue.pop_front()

	func active() -> bool:
		return not closed and peer != null and not peer.closed

	func players() -> int:
		return 2 if active() else 0

	func close() -> void:
		closed = true


func _deck(data_dir: String, game: String) -> Dictionary:
	var path := data_dir.path_join("%s/file/starter_deck.json" % game)
	var parsed: Variant = JSON.parse_string(FileAccess.get_file_as_string(path))
	if not parsed is Dictionary:
		return {}
	return {"main": PackedInt32Array(parsed.get("main", [])),
			"side": PackedInt32Array(parsed.get("side", [])),
			"fusion": PackedInt32Array(parsed.get("fusion", []))}


## Entrada automatica: confirmar cada tanto y pasar de fase.
func _policy(click: bool) -> Dictionary:
	var input := {"pressed": 0, "hover": {}, "phase": -1}
	if click:
		input["pressed"] = CONFIRM
		input["phase"] = 5
	return input


## Espejo de una posicion del campo: la geometria es simetrica 180 grados
## (columnas 369..681 suman 1050; filas 352/248 y 460/140 suman 600).
func _mirror_pos(at: Vector2) -> Vector2:
	return Vector2(1050 - at.x, 600 - at.y)


## Juega un duelo LAN con la presentacion real de cada lado y devuelve lo dibujado.
func _play(data_dir: String, base_deck: Dictionary, seed: int, game: String) -> Dictionary:
	if _presentation_script == null:
		_presentation_script = load("res://ui/duel/duel_presentation.gd")
		_basic_effects = load("res://ui/duel/duel_basic_effects.gd")
	if game == "joey":
		return _play_joey(data_dir, base_deck, seed)
	var host := Duel.create(data_dir, game)
	var guest := Duel.create(data_dir, game)
	if host == null or guest == null:
		return {"error": "motor no creado"}
	var t_host := Loopback.new()
	var t_guest := Loopback.new()
	t_host.peer = t_guest
	t_guest.peer = t_host
	host.auto_answer = 0
	guest.auto_answer = 0
	var rival_main: PackedInt32Array = base_deck["main"].duplicate()
	rival_main.reverse()
	var rival := {"main": rival_main, "side": base_deck["side"].duplicate(),
			"fusion": base_deck["fusion"].duplicate()}
	var host_decks: Array[Dictionary] = [base_deck.duplicate(true), rival.duplicate(true)]
	var guest_decks: Array[Dictionary] = [rival.duplicate(true), base_deck.duplicate(true)]
	host.start_network(host_decks, 0, seed, t_host)
	guest.start_network(guest_decks, 1, seed, t_guest)
	var duels := [host, guest]
	# La presentacion real de cada lado, como la crea replay_viewer/normal_duelo.
	var views := [_presentation_script.new(game), _presentation_script.new(game)]
	for i in 2:
		root.add_child(views[i])
		views[i].reset(duels[i])
		views[i].native_field_tick = func(_tick: int) -> void: pass
		# Esta prueba avanza el motor sin esperar animaciones (como el test LAN): se
		# desconecta la consulta de objetos visuales para que la presentacion no retenga
		# el duelo. La derivacion de los eventos es la misma que en la partida real.
		duels[i].card_objects_busy_query = Callable()
		duels[i].card_visual_query = Callable()
	# Lo que cada lado dibujaria, por evento.
	var drawn: Array = [[], []]
	var results: Array = [[], []]
	var event_pos := [0, 0]
	var probes := [false, false]
	var executed := [0, 0]
	var frames := 0
	var stall := 0
	while frames < MAX_FRAMES:
		frames += 1
		var progressed := false
		for i in 2:
			var duel: Duel = duels[i]
			var input := _policy(frames % 8 == 0)
			duel.set_frame_input(int(input["pressed"]), 0, input["hover"], int(input["phase"]))
			duel.frame()
			if duel.executed != executed[i]:
				executed[i] = duel.executed
				progressed = true
			# Los eventos nuevos entran a la presentacion por la misma ruta que usa el
			# juego (enqueue) y se captura lo que dejo derivado.
			for k in range(event_pos[i], duel.events.size()):
				var ev: Dictionary = duel.events[k]
				views[i].enqueue(ev, duel)
				_capture(views[i], ev, duel, drawn[i], results[i])
			event_pos[i] = duel.events.size()
			views[i].advance(1.0 / 30.0)
		var idle: bool = host.dialog_open.is_empty() and guest.dialog_open.is_empty() \
				and not host.is_running() and not guest.is_running() \
				and host.m.u16(DuelMem.QUEUE_COUNT) == 0 and guest.m.u16(DuelMem.QUEUE_COUNT) == 0
		# Secuencia completa de un ataque real (0x32/0x33/0x30/0x31) en cada sentido.
		if idle:
			var sequence := [[0x32, 1, 0, 0], [0x33, 0, 1, 2], [0x30, 0x61, 0x28a, 0], [0x31, 100, 200, 6]]
			if not probes[0] and frames > 200:
				probes[0] = true
				for cmd: Array in sequence:
					host.enqueue(cmd[0], cmd[1], cmd[2], cmd[3])
			elif probes[0] and not probes[1] and frames > 400:
				probes[1] = true
				for cmd: Array in sequence:
					guest.enqueue(cmd[0], cmd[1], cmd[2], cmd[3])
		var outcome: int = (host.m.u16(0xa133f2) & 0x60) >> 5
		if outcome != 0:
			break
		if progressed:
			stall = 0
		else:
			stall += 1
			if stall >= STALL_LIMIT:
				break
	return {"error": "", "frames": frames, "stalled": stall >= STALL_LIMIT, "probes": probes,
			"drawn": drawn, "results": results}


## Guarda lo derivado para un evento: el ataque que se dibuja (p, defensor, zonas,
## posiciones y el jugador del propio comando) o el resultado de batalla (banderas,
## reflexion y cartas que tiemblan).
func _capture(view: Node, ev: Dictionary, duel: Duel, drawn: Array, results: Array) -> void:
	var kind: String = ev.get("kind", "")
	var op: int = int(ev.get("op", 0)) if kind == "cmd" else -1
	if kind == "cmd34" or op in [0x33, 0x34]:
		var attack: Dictionary = _basic_effects._attacks.get(duel.get_instance_id(), {})
		if attack.is_empty():
			return
		drawn.append([int(attack["p"]), int(attack["defender"]), int(attack["source_zone"]),
				int(attack["target_zone"]), attack["from_pos"], attack["to_pos"], int(ev.get("p", 0))])
	elif op == 0x31:
		var entry: Dictionary = {}
		if not view.active.is_empty() and view.active.get("mode", "") == "battle_result":
			entry = view.active
		elif not view.pending.is_empty():
			entry = view.pending[-1]
		if entry.get("mode", "") != "battle_result":
			return
		var shakes: Array = []
		for shake: Dictionary in entry.get("shake_cards", []):
			var pos: Vector2 = shake.get("pos", Vector2.ZERO)
			shakes.append([pos.x, pos.y, int(shake.get("card", 0)), int(shake.get("face", false))])
		results.append([int(entry.get("p", -1)), int(entry.get("defender", -1)),
				int(entry.get("source_zone", -1)), int(entry.get("target_zone", -1)),
				bool(entry.get("reflection", false)), int(ev.get("p", 0)), shakes])


## Caso Joey LAN: dos adaptadores nativos reales en sesion de red (el anfitrion es el
## jugador nativo 1 y el invitado el 0; el cable usa indices absolutos) con la presentacion
## real de cada lado. El mismo ataque fisico se emite en los dos motores con sus funciones
## nativas de batalla (413a90 entra en batalla, 413af0 fija la zona atacante, 413b30 el
## defensor y el objetivo), que es lo que corre al recibir el comando por red, y se compara
## lo que cada presentacion dibuja.
func _play_joey(data_dir: String, base_deck: Dictionary, seed: int) -> Dictionary:
	var host = Duel.create(data_dir, "joey")
	var guest = Duel.create(data_dir, "joey")
	if host == null or guest == null:
		return {"error": "motor Joey no creado"}
	var t_host := Loopback.new()
	var t_guest := Loopback.new()
	t_host.peer = t_guest
	t_guest.peer = t_host
	t_host.is_host = true
	t_guest.is_host = false
	var decks: Array[Dictionary] = [base_deck.duplicate(true), base_deck.duplicate(true)]
	host.start_network(decks, 0, seed, t_host)
	guest.start_network(decks, 0, seed, t_guest)
	var duels := [host, guest]
	var views := [_presentation_script.new("joey"), _presentation_script.new("joey")]
	for i in 2:
		root.add_child(views[i])
		views[i].reset(duels[i])
		views[i].native_field_tick = func(_tick: int) -> void: pass
		duels[i].card_visual_query = Callable()
	var drawn: Array = [[], []]
	var results: Array = [[], []]
	var event_pos := [0, 0]
	# Un tramo del duelo real para que la presentacion tenga el estado de batalla vivo.
	var frames := 0
	while frames < 1500:
		frames += 1
		for i in 2:
			var adapter = duels[i]
			var click: bool = frames % 8 == 0
			adapter.set_frame_input(CONFIRM if click else 0, 0, {}, 5 if click else -1)
			adapter.frame()
			for k in range(event_pos[i], adapter.events.size()):
				views[i].enqueue(adapter.events[k], adapter)
				_capture(views[i], adapter.events[k], adapter, drawn[i], results[i])
			event_pos[i] = adapter.events.size()
			views[i].advance(1.0 / 30.0)
	# Ataques en los dos sentidos con las funciones nativas de batalla: primero ataca el
	# jugador nativo 1 (anfitrion) y despues el 0. Los dos motores reciben los mismos
	# indices absolutos, como por el cable.
	for attacker in [1, 0]:
		for i in 2:
			var adapter = duels[i]
			adapter.engine.events.clear()
			adapter._native_event_pos = 0
			adapter.engine.f413a90(attacker)
			adapter.engine.f413af0(0)
			adapter.engine.f413b20()
			adapter.engine.f413b30(1 - attacker, 1)
			adapter.engine.f413ba0(100, 200, 6, 0)
			adapter._collect_native_events()
		for i in 2:
			var adapter = duels[i]
			for k in range(event_pos[i], adapter.events.size()):
				views[i].enqueue(adapter.events[k], adapter)
				_capture(views[i], adapter.events[k], adapter, drawn[i], results[i])
			event_pos[i] = adapter.events.size()
			views[i].advance(1.0 / 30.0)
	return {"error": "", "frames": frames, "stalled": false, "probes": [true, true],
			"drawn": drawn, "results": results,
			"local": [int(duels[0].local_native_player), int(duels[1].local_native_player)]}


func _run() -> void:
	await process_frame
	var paths := root.get_node("Paths")
	for game in ["yugi", "kaiba", "joey"]:
		var base_deck := _deck(paths.data_dir, game)
		_check(game + ": mazo original disponible", base_deck.get("main", PackedInt32Array()).size() >= 40,
				"%d cartas" % base_deck.get("main", PackedInt32Array()).size())
		if base_deck.is_empty():
			continue
		var r := _play(paths.data_dir, base_deck, 424242, game)
		if r["error"] != "":
			_check(game + ": " + r["error"], false)
			continue
		print("  presentacion LAN ", game, ": fotogramas=", r["frames"], " bloqueo=", r["stalled"],
				" sondas=", r["probes"], " dibujados=", [r["drawn"][0].size(), r["drawn"][1].size()],
				" resultados=", [r["results"][0].size(), r["results"][1].size()])
		_check(game + ": presentacion LAN sin bloqueo", not r["stalled"], "fotogramas " + str(r["frames"]))
		# En Joey la sonda es un ataque emitido por las funciones nativas; en Yugi/Kaiba,
		# dos secuencias encoladas (una por sentido).
		var minimum := 1 if game == "joey" else 2
		_check(game + ": la sonda se dibujo en los dos lados",
				r["drawn"][0].size() >= minimum and r["drawn"][1].size() >= minimum,
				str([r["drawn"][0], r["drawn"][1]]))
		var attack_diff := _attack_diff(r["drawn"][0], r["drawn"][1])
		_check(game + ": ataque espejado y nunca al mismo bando", attack_diff == "", attack_diff)
		_check(game + ": el resultado de batalla se dibujo en los dos lados",
				r["results"][0].size() >= 1 and r["results"][1].size() >= 1,
				str([r["results"][0], r["results"][1]]))
		var result_diff := _result_diff(r["results"][0], r["results"][1])
		_check(game + ": resultado de batalla espejado", result_diff == "", result_diff)
	_finish()


## Compara lo dibujado por cada lado: lado del atacante y del objetivo invertidos entre
## lados, nunca iguales entre si, y posiciones exactamente espejadas.
func _attack_diff(host: Array, guest: Array) -> String:
	if host.size() != guest.size():
		return "cantidad %d vs %d" % [host.size(), guest.size()]
	for k in host.size():
		var h: Array = host[k]
		var g: Array = guest[k]
		if h[0] != 1 - g[0] or h[1] != 1 - g[1]:
			return "ataque %d: lados anfitrion %d/%d invitado %d/%d" % [k, h[0], h[1], g[0], g[1]]
		if h[0] == h[1]:
			return "ataque %d al mismo bando (%d)" % [k, h[0]]
		if h[2] != g[2] or h[3] != g[3]:
			return "ataque %d zonas anfitrion %d/%d invitado %d/%d" % [k, h[2], h[3], g[2], g[3]]
		if _mirror_pos(h[4]) != g[4] or _mirror_pos(h[5]) != g[5]:
			return "ataque %d posiciones anfitrion %s/%s invitado %s/%s" % [k, h[4], h[5], g[4], g[5]]
		if h[0] != h[6] or g[0] != g[6]:
			return "ataque %d: _attack_player no coincide con el comando (%d vs %d / %d vs %d)" % [
					k, h[0], h[6], g[0], g[6]]
	return ""


## Compara los resultados de batalla: jugador y defensor invertidos, mismas zonas y
## reflexion, y las cartas que tiemblan espejadas.
func _result_diff(host: Array, guest: Array) -> String:
	if host.size() != guest.size():
		return "cantidad %d vs %d" % [host.size(), guest.size()]
	for k in host.size():
		var h: Array = host[k]
		var g: Array = guest[k]
		if h[0] != 1 - g[0] or h[1] != 1 - g[1] or h[2] != g[2] or h[3] != g[3] or h[4] != g[4] \
				or h[5] != 1 - g[5]:
			return "resultado %d: anfitrion %s invitado %s" % [k, str(h), str(g)]
		if h[6].size() != g[6].size():
			return "resultado %d: %d cartas vs %d" % [k, h[6].size(), g[6].size()]
		for n in h[6].size():
			if _mirror_pos(Vector2(h[6][n][0], h[6][n][1])) != Vector2(g[6][n][0], g[6][n][1]) \
					or h[6][n][2] != g[6][n][2] or h[6][n][3] != g[6][n][3]:
				return "resultado %d carta %d: anfitrion %s invitado %s" % [k, n, str(h[6][n]), str(g[6][n])]
	return ""


func _finish() -> void:
	print("OK (lan presentation)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
