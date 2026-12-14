extends SceneTree
## Oráculo para reestructurar el motor sin cambiar comportamiento: juega un duelo
## determinista (semilla fija, respuestas automáticas y clics periódicos) y emite una
## huella de toda la memoria del motor cada N fotogramas.
##
## Uso:
##   godot --headless --path . --script res://tests/duel_trace.gd -- --out=antes.txt
##   ... refactor ...
##   godot --headless --path . --script res://tests/duel_trace.gd -- --out=despues.txt
##   comparar antes.txt y despues.txt: si son iguales, la reestructuración preservó el
##   comportamiento exacto (misma memoria, mismos comandos, mismas decisiones).
##
## Opciones (--clave=valor): out (archivo de salida; vacío imprime), frames (6000),
## every (16: huella cada tantos fotogramas), seed (424242), game (yugi).

const DEFAULTS := {"out": "", "frames": 6000, "every": 16, "seed": 424242, "game": "yugi"}

var _options := {}


func _init() -> void:
	_run.call_deferred()


func _opt(key: String) -> String:
	if _options.is_empty():
		_options = DEFAULTS.duplicate()
		for arg in OS.get_cmdline_user_args():
			if arg.begins_with("--") and arg.contains("="):
				var parts := arg.substr(2).split("=", true, 1)
				_options[parts[0]] = parts[1]
	return str(_options.get(key, DEFAULTS.get(key, "")))


func _deck(data_dir: String, game: String) -> Dictionary:
	var parsed: Variant = JSON.parse_string(
			FileAccess.get_file_as_string(data_dir.path_join("%s/file/starter_deck.json" % game)))
	if not parsed is Dictionary:
		return {}
	return {"main": PackedInt32Array(parsed.get("main", [])),
			"side": PackedInt32Array(parsed.get("side", [])),
			"fusion": PackedInt32Array(parsed.get("fusion", []))}


func _run() -> void:
	await process_frame
	var paths := root.get_node("Paths")
	var game := _opt("game")
	var deck := _deck(paths.data_dir, game)
	if deck.is_empty():
		printerr("Sin mazo original para ", game)
		quit(1)
		return
	var duel := Duel.create(paths.data_dir, game)
	if duel == null:
		printerr("No se pudo crear el motor")
		quit(1)
		return
	duel.auto_answer = 0
	var decks: Array[Dictionary] = [deck.duplicate(true), deck.duplicate(true)]
	duel.start_normal(decks, 0, int(_opt("seed")))
	# La escena lee `m`, pero en Joey el estado real vive en el motor nativo del adaptador
	# (JoeyMem, con la misma interfaz de bytes pero otra clase: sin anotar de tipo).
	var mem = duel.engine.m if duel is JoeyPresentationAdapter else duel.m
	var shared: bool = not (duel is JoeyPresentationAdapter)
	var lines := PackedStringArray()
	var every := maxi(1, int(_opt("every")))
	var limit := int(_opt("frames"))
	for frame in limit:
		# La misma política que el harness LAN: confirmar de vez en cuando.
		var pressed: int = 0x200 if frame % 8 == 0 else 0
		duel.set_frame_input(pressed, 0, {}, 5 if pressed != 0 else -1)
		duel.frame()
		if frame % every == 0:
			lines.append("%d %d %s" % [frame, duel.executed, str(hash(mem.bytes))])
		if shared and (mem.u16(0xa133f2) & 0x60) >> 5 != 0:
			lines.append("resultado %d ejecutados %d" % [(mem.u16(0xa133f2) & 0x60) >> 5, duel.executed])
			break
	var out := _opt("out")
	if out == "":
		for line in lines:
			print(line)
	else:
		var file := FileAccess.open(out, FileAccess.WRITE)
		if file == null:
			printerr("No se pudo escribir ", out)
			quit(1)
			return
		file.store_string("\n".join(lines) + "\n")
		file.close()
		print("trace: ", out, " (", lines.size(), " lineas)")
	quit(0)
