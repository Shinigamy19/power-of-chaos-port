extends SceneTree
## Duelo LAN de dos instancias del motor compartido (Yugi/Kaiba), sin escena:
## el anfitrion y el invitado intercambian paquetes por un transporte de ida y vuelta,
## juegan solos (respuestas automaticas y un clic periodico) y el test vigila:
##   - que la sesion avance y no se cuelgue (bloqueo = ningun comando en N fotogramas),
##   - que ambos lados vean el mismo duelo espejado (LP, manos, zonas y cementerios),
##   - que la animacion de cada ataque (lado del atacante y lado del objetivo, tal como la
##     deriva la presentacion) sea el espejo exacto del otro lado y nunca ataque al mismo bando,
##   - que la partida llegue a un resultado.
## La segunda partida fuerza Change of Heart (0x403) en la mano del anfitrion con un
## monstruo del invitado en el campo: es la carta que el usuario vio romper la partida.
## Se sigue esa carta en cada fotograma y se falla si cambia de lado mas veces que
## MAX_CONTROL_FLIPS (un bucle de control la pasa de un lado al otro sin parar).
## La tercera y la cuarta juegan la fase de batalla (Yugi y Kaiba) con la misma entrada
## que un humano (ficha de fase, atacante y objetivo, saliendo de la batalla cuando no
## queda nada): los ataques que dibuja cada lado tienen que ser espejos y nunca caer en
## el mismo bando.
## Uso: godot --headless --path . --script res://tests/lan_duel_test.gd

const MAX_FRAMES := 60000
const STALL_LIMIT := 3000
const CONFIRM := 0x200
## Cambios de lado permitidos para una carta con Change of Heart: tomar el control y
## devolverlo al terminar el turno son dos; el margen cubre una resolucion partida en pasos.
const MAX_CONTROL_FLIPS := 4

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


## Transporte de ida y vuelta en memoria: lo que un lado envia lo recibe el otro.
class Loopback:
	var peer: Loopback
	var closed := false
	var sent := 0
	var types: Array[int] = []
	var queue: Array[PackedByteArray] = []

	func send(packet: PackedByteArray) -> bool:
		if closed or peer == null or peer.closed:
			return false
		peer.queue.append(packet.duplicate())
		if packet.size() >= 2:
			types.append(packet.decode_u16(0))
		sent += 1
		return true

	func receive() -> PackedByteArray:
		if queue.is_empty():
			return PackedByteArray()
		return queue.pop_front()

	func active() -> bool:
		return not closed and peer != null and not peer.closed


func _deck(data_dir: String, game: String) -> Dictionary:
	var path := data_dir.path_join("%s/file/starter_deck.json" % game)
	var parsed: Variant = JSON.parse_string(FileAccess.get_file_as_string(path))
	if not parsed is Dictionary:
		return {}
	return {"main": PackedInt32Array(parsed.get("main", [])),
			"side": PackedInt32Array(parsed.get("side", [])),
			"fusion": PackedInt32Array(parsed.get("fusion", []))}


func _lp(duel: Duel, p: int) -> int:
	return duel.m.u16(DuelMem.pl(p) + DuelMem.P_LP)


func _count(duel: Duel, p: int, offset: int) -> int:
	return duel.m.u8(DuelMem.pl(p) + offset)


## Estado espejo en un punto quieto: LP, contadores y la carta de cada zona.
## Devuelve "" si el invitado ve exactamente lo mismo que el anfitrion con los jugadores
## invertidos, o la primera diferencia legible.
func _mirror_diff(host: Duel, guest: Duel) -> String:
	for p in 2:
		if _lp(host, p) != _lp(guest, 1 - p):
			return "LP jugador %d: %d vs %d" % [p, _lp(host, p), _lp(guest, 1 - p)]
		for offset in [DuelMem.P_HAND_N, DuelMem.P_DECK_N, DuelMem.P_GRAVE_N]:
			if _count(host, p, offset) != _count(guest, 1 - p, offset):
				return "contador 0x%x jugador %d: %d vs %d" % [offset, p, _count(host, p, offset), _count(guest, 1 - p, offset)]
		for z in 11:
			var a: int = host.m.u16(DuelMem.zone(p, z)) & 0xfff
			var b: int = guest.m.u16(DuelMem.zone(1 - p, z)) & 0xfff
			if a != b:
				return "zona %d jugador %d: 0x%x vs 0x%x" % [z, p, a, b]
	return ""


## Lado, control efectivo y zona de la carta: el control sale de f54c6e0 con la entrada de
## la zona (bit 12) y el bit 1 de Z_CONTROL. Devuelve [-1, -1, -1] si la carta no esta.
func _card_state(duel: Duel, index: int) -> Array[int]:
	for p in 2:
		for z in 5:
			var zone := DuelMem.zone(p, z)
			if (duel.m.u16(zone) & 0xfff) == index:
				var owner: int = ((duel.m.u32(zone) >> 12) & 1) ^ ((duel.m.u8(zone + DuelMem.Z_CONTROL) >> 1) & 1)
				return [p, owner, z]
	return [-1, -1, -1]


## Detalle de la zona que tiene la carta: entrada, control, vinculos y controlador calculado.
func _card_detail(duel: Duel, index: int) -> String:
	for p in 2:
		for z in 5:
			var zone := DuelMem.zone(p, z)
			if (duel.m.u16(zone) & 0xfff) == index:
				var text := "p=%d z=%d entrada=%x control=%x f54c6e0=%d vinculos=%d" % [p, z,
						duel.m.u32(zone), duel.m.u16(zone + DuelMem.Z_CONTROL),
						duel.f54c6e0(p, z, 0), duel.m.u16(zone + DuelMem.Z_LINK_COUNT)]
				for i in duel.m.u16(zone + DuelMem.Z_LINK_COUNT):
					text += " [ref=%x tipo=%x extra=%x]" % [duel.m.u16(zone + DuelMem.Z_LINK_AT + i * 2),
							duel.m.u8(zone + DuelMem.Z_LINK_KIND + i * 2),
							duel.m.u8(zone + DuelMem.Z_LINK_KIND + i * 2 + 1)]
				return text
	return "fuera del campo"


## Entrada automatica: mantiene el hover del cursor y hace clic cada tanto.
## Si el anfitrion lleva Change of Heart en la mano la juega; si no, apunta al monstruo
## rival o pasa turno con la ficha de fin de turno. En `battle` recorre la batalla del
## jugador local como un humano: ficha de fase, atacante y objetivo.
func _policy(duel: Duel, click: bool, target_change_of_heart: bool, battle := false) -> Dictionary:
	var input := {"pressed": 0, "hover": {}, "phase": -1}
	var phase: int = (duel.m.u16(0xa133f2) >> 1) & 7
	var turn: int = duel.m.u16(0xa133f2) & 1
	# Como la interfaz real: solo se manda entrada cuando el motor espera al jugador
	# (turno local, sin comando en curso ni cola pendiente, en estados de juego).
	var waiting: bool = turn == 0 and not duel.is_running() and duel.m.u16(DuelMem.QUEUE_COUNT) == 0 \
			and duel.m.u8(0xa16180) >= 2 and duel.m.u8(0xa16180) < 8
	if battle and waiting:
		if phase == 2:
			# Ficha de fase: 3 entra en batalla si hay atacantes y 5 pasa el turno.
			input["phase"] = 3 if duel.f571d30(0) != 0 else 5
			if click:
				input["pressed"] = CONFIRM
			return input
		if phase == 3:
			return _battle_policy(duel, click)
	var main_phase: bool = phase == 2
	if main_phase and target_change_of_heart:
		for i in _count(duel, 0, DuelMem.P_HAND_N):
			var at: int = duel.f5419b0(0, DuelMem.LOC_HAND, i)
			var id: int = duel.m.u16(at) & 0xfff
			if duel.f401a70(id) == 0x403:
				input["hover"] = {"p": 0, "loc": DuelMem.LOC_HAND, "i": i, "card": id}
				if click:
					input["pressed"] = CONFIRM
				return input
		for z in 5:
			var zone := DuelMem.zone(1, z)
			if (duel.m.u32(zone) & 0xfff) != 0 and (duel.m.u8(zone + 6) & 2) != 0:
				input["hover"] = {"p": 1, "loc": 0, "i": z, "card": duel.m.u16(zone) & 0xfff}
				if click:
					input["pressed"] = CONFIRM
				return input
	if click:
		input["pressed"] = CONFIRM
		input["phase"] = 5
	return input


## Entrada de la fase de batalla del jugador local, como la de un humano:
## con el subestado 3 (elegir objetivo) se apunta a un monstruo rival; antes
## (elegir atacante) se apunta a un monstruo propio que pueda atacar y se maneja el
## menu de accion: el primer clic lo abre, el clic derecho cicla hasta la accion de
## ataque (2) y el clic izquierdo la ejecuta. Sin nada que hacer se sale con la ficha
## de fin de turno.
func _battle_policy(duel: Duel, click: bool) -> Dictionary:
	var input := {"pressed": 0, "hover": {}, "phase": -1}
	var state: int = duel.m.u8(0xa133f4)
	if state == 3:
		for z in 5:
			var zone := DuelMem.zone(1, z)
			if (duel.m.u32(zone) & 0xfff) != 0 and (duel.m.u8(zone + 6) & 2) != 0:
				input["hover"] = {"p": 1, "loc": 0, "i": z, "card": duel.m.u16(zone) & 0xfff}
				if click:
					input["pressed"] = CONFIRM
				return input
		return input
	for z in 5:
		var zone := DuelMem.zone(0, z)
		if (duel.m.u32(zone) & 0xfff) != 0 and (duel.m.u8(zone + 6) & 1) == 0 \
				and duel.f571810(0, z, 1) != 0:
			input["hover"] = {"p": 0, "loc": 0, "i": z, "card": duel.m.u16(zone) & 0xfff}
			if click:
				var step: int = duel.m.u8(0xa1340c) & 0xff
				var action: int = (duel.m.u32(0xa13408) >> 2) & 0xf
				if step == 0:
					input["pressed"] = CONFIRM
				elif action == 2:
					input["pressed"] = CONFIRM
				else:
					input["pressed"] = 0x100
			return input
	# Nada que atacar: se sale de la batalla (ficha 5 = fin de turno).
	if click and (duel.m.u8(0xa1340c) & 0xff) == 0:
		input["pressed"] = CONFIRM
		input["phase"] = 5
	return input


## Juega un duelo LAN completo entre dos motores y devuelve las observaciones.
func _play(data_dir: String, base_deck: Dictionary, seed: int, change_of_heart: bool, battle := false, game := "yugi") -> Dictionary:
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
	if change_of_heart:
		# La carta debe estar en el mazo del anfitrion para poder robarla al escenario.
		var main: PackedInt32Array = base_deck["main"]
		main.append(0x403)
		base_deck["main"] = main
	# Mazos distintos por lado para que el espejo no tape un intercambio de jugadores.
	var rival_main: PackedInt32Array = base_deck["main"].duplicate()
	rival_main.reverse()
	var rival := {"main": rival_main, "side": base_deck["side"].duplicate(),
			"fusion": base_deck["fusion"].duplicate()}
	var host_decks: Array[Dictionary] = [base_deck.duplicate(true), rival.duplicate(true)]
	var guest_decks: Array[Dictionary] = [rival.duplicate(true), base_deck.duplicate(true)]
	host.start_network(host_decks, 0, seed, t_host)
	guest.start_network(guest_decks, 1, seed, t_guest)
	if change_of_heart:
		# Mismo duelo visto desde cada lado: el anfitrion lleva CoH en mano y el invitado
		# tiene un monstruo en el campo (para el invitado es su propio jugador 0).
		var h := DuelScenario.new()
		h.hands = [PackedInt32Array([0x403]), PackedInt32Array()]
		h.field = [[], [{"card": _first_monster(base_deck), "zone": 0, "c": 0}]]
		var g := DuelScenario.new()
		g.hands = [PackedInt32Array(), PackedInt32Array([0x403])]
		g.field = [[{"card": _first_monster(base_deck), "zone": 0, "c": 0}], []]
		host.apply_scenario({"hands": h.hands, "field": h.field, "grave": h.grave, "lp": h.lp})
		guest.apply_scenario({"hands": g.hands, "field": g.field, "grave": g.grave, "lp": g.lp})
	if battle:
		# Un monstruo en ataque por lado: el ataque puede ser normal (0x33) o directo.
		var card := _first_monster(base_deck)
		for duel in [host, guest]:
			duel.apply_scenario({"field": [[{"card": card, "zone": 0, "c": 0}],
					[{"card": card, "zone": 0, "c": 0}]]})
	var duels := [host, guest]
	var executed := [0, 0]
	var frames := 0
	var stall := 0
	var diffs: Array[String] = []
	var outcome := 0
	var monster_index := 0
	if change_of_heart:
		monster_index = host.f401ad0(_first_monster(base_deck)) & 0xfff
	var control_swapped := false
	# Seguimiento de la carta de Change of Heart: cada cambio de lado o de control se
	# cuenta; un bucle de control la pasa de un lado al otro en cada resolucion.
	var flips := 0
	var owner_flips := 0
	var side_mismatch := 0
	var last_side := -1
	var last_owner := -1
	var flip_trace: Array[String] = []
	# Ataques vistos por cada lado, como los lee la presentacion:
	# [lado del atacante, lado del objetivo, zona origen, zona destino].
	var attacks: Array = [[], []]
	var anim31: Array = [[], []]
	var attack_player := [-1, -1]
	var event_pos := [0, 0]
	# Sondas: secuencia completa de ataque (0x32/0x33/0x30/0x31) en cada lado y ataque
	# directo real (0x34) con la funcion del motor.
	var probes := [false, false]
	while frames < MAX_FRAMES:
		frames += 1
		var progressed := false
		for i in 2:
			var duel: Duel = duels[i]
			var input: Dictionary = _policy(duel, frames % 8 == 0, change_of_heart and not control_swapped, battle)
			duel.set_frame_input(int(input["pressed"]), 0, input["hover"], int(input["phase"]))
			duel.frame()
			if i == 0 and monster_index != 0:
				for z in 5:
					if (host.m.u16(DuelMem.zone(0, z)) & 0xfff) == monster_index:
						control_swapped = true
			if duel.executed != executed[i]:
				executed[i] = duel.executed
				progressed = true
			# Eventos nuevos: se reconstruye lo que la presentacion dibuja para cada ataque
			# (lado del atacante y lado del objetivo) con la misma logica que
			# duel_presentation.gd/_battle_event y duel_basic_effects._attack. El ultimo
			# valor es el jugador del propio comando, para comprobar que _attack_player no
			# contradice al evento.
			for k in range(event_pos[i], duel.events.size()):
				var ev: Dictionary = duel.events[k]
				var kind: String = ev.get("kind", "")
				var ev_p := int(ev.get("p", 0))
				if kind == "cmd32" or (kind == "phase" and int(ev.get("phase", -1)) == 3):
					attack_player[i] = ev_p
				if kind == "cmd" and int(ev.get("op", 0)) in [0x33, 0x34]:
					var args: Array = ev.get("args", [0, 0, 0])
					var attacker: int = attack_player[i] if attack_player[i] >= 0 else ev_p
					var target := 0
					if int(ev.get("op", 0)) == 0x33:
						target = int(args[2]) - 1 if int(args[2]) > 0 else 1 - ev_p
					else:
						target = 1 - ev_p
					attacks[i].append([attacker, target, int(args[0]), int(args[1]) if int(args[1]) < 5 else -1, ev_p])
				if kind == "cmd34":
					# Ataque directo: la presentacion usa _attack_player para el atacante y
					# el jugador del comando para el objetivo (2 - p).
					var attacker: int = attack_player[i] if attack_player[i] >= 0 else ev_p
					attacks[i].append([attacker, 1 - ev_p, int(ev.get("a", 0)), -1, ev_p])
				# El resto de la secuencia de batalla: 0x31 lleva los danos y las banderas
				# de resultado por lado; se reproduce el calculo de duel_basic_effects
				# (sin ataque guardado antes, la presentacion no dibuja nada).
				if kind == "cmd" and int(ev.get("op", 0)) == 0x31 and not attacks[i].is_empty():
					var args: Array = ev.get("args", [0, 0, 0])
					var atk: Array = attacks[i][-1]
					var flags := [int(args[2]) & 255, (int(args[2]) >> 8) & 255]
					var shakes: Array = []
					for side in 2:
						var z: int = atk[2] if side == atk[0] else atk[3]
						var result: int = flags[side]
						if z < 0 or (result & 6) == 0:
							continue
						shakes.append([atk[1] if side == 1 - atk[0] else side, z])
					anim31[i].append([ev_p, int(args[2]),
							int(atk[3] >= 0 and (flags[1 - atk[0]] & 2) == 0), shakes])
			event_pos[i] = duel.events.size()
		# En reposo (sin comandos en vuelo) los dos lados deben ver lo mismo espejado; mientras
		# un comando espejado viaja, uno lo aplico y el otro todavia no.
		var idle: bool = host.dialog_open.is_empty() and guest.dialog_open.is_empty() \
				and host.list_open.is_empty() and guest.list_open.is_empty() \
				and not host.is_running() and not guest.is_running() \
				and host.m.u16(DuelMem.QUEUE_COUNT) == 0 and guest.m.u16(DuelMem.QUEUE_COUNT) == 0 \
				and t_host.queue.is_empty() and t_guest.queue.is_empty()
		# Sonda de ataque en reposo: se encola la secuencia real de una batalla (abrir
		# batalla 0x32, ataque 0x33, animacion 0x30 y resultado 0x31) primero en el
		# anfitrion y despues en el invitado, para recorrer el espejo en los dos sentidos.
		if idle and not change_of_heart and not battle:
			var sequence := [[0x32, 1, 0, 0], [0x33, 0, 1, 2], [0x30, 0x61, 0x28a, 0], [0x31, 100, 200, 6]]
			if not probes[0] and frames > 200:
				probes[0] = true
				for cmd: Array in sequence:
					host.enqueue(cmd[0], cmd[1], cmd[2], cmd[3])
			elif probes[0] and not probes[1] and frames > 400:
				probes[1] = true
				for cmd: Array in sequence:
					guest.enqueue(cmd[0], cmd[1], cmd[2], cmd[3])
		if monster_index != 0:
			var hs := _card_state(host, monster_index)
			var gs := _card_state(guest, monster_index)
			if hs[0] >= 0 and last_side >= 0 and hs[0] != last_side:
				flips += 1
				if flip_trace.size() < 12:
					flip_trace.append("f%d anfitrion %s || invitado %s" % [frames,
							_card_detail(host, monster_index), _card_detail(guest, monster_index)])
			if hs[0] >= 0:
				last_side = hs[0]
			if idle and hs[0] >= 0 and gs[0] >= 0 and hs[0] != 1 - gs[0]:
				side_mismatch += 1
			if hs[1] >= 0 and last_owner >= 0 and hs[1] != last_owner:
				owner_flips += 1
			if hs[1] >= 0:
				last_owner = hs[1]
		# Con ambos lados quietos (sin ventanas ni comandos en curso), el espejo debe coincidir.
		if idle:
			var diff := _mirror_diff(host, guest)
			if diff != "" and (diffs.is_empty() or diffs[-1] != diff):
				diffs.append("f%d %s" % [frames, diff])
		outcome = (host.m.u16(0xa133f2) & 0x60) >> 5
		if outcome != 0:
			break
		if progressed:
			stall = 0
		else:
			stall += 1
			if stall >= STALL_LIMIT:
				break
	# Cada ataque tiene que ser el mismo visto al reves: el lado del atacante y el del
	# objetivo se invierten, nunca caen los dos en el mismo lado y el atacante derivado de
	# _attack_player coincide con el jugador del propio comando.
	var attack_diff := ""
	if attacks[0].size() != attacks[1].size():
		attack_diff = "cantidad %d vs %d" % [attacks[0].size(), attacks[1].size()]
	else:
		for k in attacks[0].size():
			var h: Array = attacks[0][k]
			var g: Array = attacks[1][k]
			if h[0] != 1 - g[0] or h[1] != 1 - g[1] or h[0] == h[1] \
					or h[0] != h[4] or g[0] != g[4]:
				attack_diff = "ataque %d: anfitrion %s invitado %s" % [k, str(h), str(g)]
				break
	# 0x31: el jugador se invierte, las banderas de resultado cambian de byte y el calculo de
	# cartas que tiemblan (duel_basic_effects, modo battle_result) tiene que dar el espejo.
	# El orden de las cartas no importa (son objetos independientes): se compara el conjunto
	# con los lados del invitado pasados a la vista del anfitrion.
	var anim_diff := ""
	if anim31[0].size() != anim31[1].size():
		anim_diff = "0x31 cantidad %d vs %d" % [anim31[0].size(), anim31[1].size()]
	else:
		for k in anim31[0].size():
			var h: Array = anim31[0][k]
			var g: Array = anim31[1][k]
			var mirror_ok: bool = h[0] == 1 - g[0] and h[1] == (((g[1] & 255) << 8) | (g[1] >> 8)) and h[2] == g[2] \
					and h[3].size() == g[3].size()
			if mirror_ok:
				var hs: Array = h[3].duplicate()
				var gs: Array = []
				for item: Array in g[3]:
					gs.append([1 - item[0], item[1]])
				hs.sort()
				gs.sort()
				mirror_ok = hs == gs
			if not mirror_ok:
				anim_diff = "0x31 %d: anfitrion %s invitado %s" % [k, str(h), str(g)]
				break
	return {"frames": frames, "executed": executed, "packets": [t_host.sent, t_guest.sent],
			"outcome": outcome, "stalled": stall >= STALL_LIMIT, "diffs": diffs,
			"change_of_heart_played": control_swapped, "flips": flips, "owner_flips": owner_flips,
			"side_mismatch": side_mismatch, "flip_trace": flip_trace, "attack_diff": attack_diff,
			"anim_diff": anim_diff, "attacks": attacks, "anim31": anim31,
			"probes": probes, "host": host, "guest": guest}


## Estado interno relevante en el momento del cuelgue.
func _dump(duel: Duel, name: String) -> void:
	var state: int = duel.m.u8(0xa16180)
	var target: int = duel.m.u32(duel.m.u32(0xa0faf8) + state * 4)
	print("  ", name, ": estado=", state, " destino=0x%06x" % target,
			" sub=", duel.m.u8(0xa133fc), " resp=", duel.m.u16(0xa16178),
			" flags=", "%x" % duel.m.u32(0xa15a44),
			" f2=", "%x" % duel.m.u16(0xa133f2), " fase=", duel.m.u8(0xa13412),
			" cola=", duel.m.u16(DuelMem.QUEUE_COUNT), " bca=", duel.m.u8(0xa15bca),
			" dialogo=", duel.dialog_open.get("type", -1), " lista=", not duel.list_open.is_empty(),
			" ui=", duel.ui_pending.get("kind", ""), " ejecutados=", duel.executed)
	print("    cursor p=", duel.m.u32(0xa161a4), " loc=", duel.m.u32(0xa161a8), " i=", duel.m.u32(0xa161ac),
			" entrada=", "%x" % duel.m.u32(0xa114a8), " panel=", duel.m.u8(0xa13402),
			" obj=", "%x" % duel.m.u8(0xa13408), " caja=", "%x" % duel.m.u32(0xa0fb04))


func _first_monster(_deck: Dictionary) -> int:
	var probe := DuelScenario.new()
	var id := probe.resolve("Celtic Guardian")
	if id >= 0:
		return id
	for card in _deck.get("main", PackedInt32Array()):
		return card
	return 0


func _run() -> void:
	await process_frame
	var paths := root.get_node("Paths")
	var data_dir: String = paths.data_dir
	var base_deck := _deck(data_dir, "yugi")
	_check("mazo original disponible", base_deck.get("main", PackedInt32Array()).size() >= 40,
			"%d cartas" % base_deck.get("main", PackedInt32Array()).size())
	if base_deck.is_empty():
		_finish()
		return
	for case in [{"name": "duelo LAN normal", "coh": false, "seed": 424242},
			{"name": "duelo LAN con Change of Heart", "coh": true, "seed": 424242},
			{"name": "duelo LAN con batalla", "coh": false, "seed": 424242, "battle": true},
			{"name": "duelo LAN con batalla (Kaiba)", "coh": false, "seed": 424242, "battle": true, "game": "kaiba"}]:
		var r := _play(data_dir, base_deck, int(case["seed"]), bool(case["coh"]),
				bool(case.get("battle", false)), str(case.get("game", "yugi")))
		if r.has("error"):
			_check(case["name"] + ": " + r["error"], false)
			continue
		print("  ", case["name"], ": fotogramas=", r["frames"], " ejecutados=", r["executed"],
				" paquetes=", r["packets"], " resultado=", r["outcome"], " bloqueo=", r["stalled"],
				" CoH jugado=", r["change_of_heart_played"], " cambios de lado=", r["flips"],
				" cambios de control=", r["owner_flips"], " desacuerdos de lado=", r["side_mismatch"])
		for line in r["flip_trace"]:
			print("    ", line)
		if not r["diffs"].is_empty():
			print("    primera diferencia: ", r["diffs"][0])
		if r["attack_diff"] != "":
			print("    ataque distinto: ", r["attack_diff"], " anfitrion=", r["attacks"][0], " invitado=", r["attacks"][1])
		_check(case["name"] + ": intercambio paquetes ida y vuelta", r["packets"][0] > 0 and r["packets"][1] > 0)
		_check(case["name"] + ": ambos lados ejecutaron comandos", r["executed"][0] > 0 and r["executed"][1] > 0, str(r["executed"]))
		_check(case["name"] + ": sin bloqueo", not r["stalled"], "fotogramas " + str(r["frames"]))
		_check(case["name"] + ": sin desincronizacion", r["diffs"].is_empty(), "%d diferencias" % r["diffs"].size())
		_check(case["name"] + ": ataques espejados", r["attack_diff"] == "", r["attack_diff"])
		_check(case["name"] + ": animacion de batalla espejada", r["anim_diff"] == "", r["anim_diff"])
		if not case["coh"] and not case.get("battle", false):
			_check(case["name"] + ": sonda de ataque entregada", r["probes"][0] and r["probes"][1] \
					and r["attacks"][0].size() >= 2 and r["attacks"][1].size() >= 2, str(r["attacks"]))
		if case.get("battle", false):
			_check(case["name"] + ": hubo ataques de verdad", r["attacks"][0].size() >= 1,
					str(r["attacks"]))
		_check(case["name"] + ": llego a un resultado", r["outcome"] != 0, "resultado " + str(r["outcome"]))
		if r["stalled"]:
			_dump(r["host"], "anfitrion")
			_dump(r["guest"], "invitado")
		if case["coh"]:
			_check(case["name"] + ": la carta se jugó", r["change_of_heart_played"])
			_check(case["name"] + ": sin bucle de control", r["flips"] <= MAX_CONTROL_FLIPS,
					"%d cambios de lado" % r["flips"])
			_check(case["name"] + ": ambos lados ven el mismo control", r["side_mismatch"] == 0,
					"%d fotogramas en desacuerdo" % r["side_mismatch"])
	_finish()


func _finish() -> void:
	print("OK (lan duel)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
