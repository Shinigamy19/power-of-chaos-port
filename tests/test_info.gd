extends SceneTree
## Tests del panel Info. Se corren headless:
## godot --headless --path . --script res://tests/test_info.gd
const Info := preload("res://scripts/info_dialog.gd")

var _fails := 0


func _check(name: String, got: Variant, want: Variant) -> void:
	var ok: bool = got == want
	if not ok:
		_fails += 1
	print("[ %s ] %s (got %s, want %s)" % ["OK" if ok else "FAIL", name, str(got), str(want)])


func _texts(node: Node, out: Array) -> Array:
	for child in node.get_children():
		if child is Label or child is LinkButton:
			out.append(child.text)
		_texts(child, out)
	return out


func _init() -> void:
	_run.call_deferred()


func _run() -> void:
	await process_frame
	var dialog: AcceptDialog = Info.new()
	root.add_child(dialog)
	dialog.open("es", "C:/assets", [3, 0, 0], "C:/saves")
	await process_frame
	_check("titulo de juegos", dialog._games.get_child(0).text, "Juegos")
	_check("titulo de credito", dialog._creator.get_child(0).text, "Creador")
	var games: Array = _texts(dialog._games, [])
	_check("juego con tutoriales", games.has("Yugi - 3 tutoriales"), true)
	_check("juego sin pack", games.has("Kaiba - sin pack"), true)
	_check("carpeta del pack", games.has("Los archivos van en: C:/assets/yugi"), true)
	_check("carpeta de partidas", games.has("Partidas en: C:/saves"), true)
	var creator: Array = _texts(dialog._creator, [])
	_check("perfil de GitHub", creator.has("Perfil de GitHub"), true)
	_check("canales de donacion", creator.filter(func(t: String) -> bool: return t in ["Cafecito", "PayPal", "Ko-fi"]).size(), 3)
	dialog.open("en", "C:/assets", [1, 2, 3])
	await process_frame
	_check("idioma ingles", dialog._games.get_child(0).text, "Games")
	_check("boton cerrar traducido", dialog.get_ok_button().text, "Close")
	_check("el panel usa la identidad del port",
			dialog.theme != null and dialog.theme.has_stylebox("panel", "AcceptDialog"), true)
	dialog.queue_free()
	await process_frame
	print("OK (info tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
