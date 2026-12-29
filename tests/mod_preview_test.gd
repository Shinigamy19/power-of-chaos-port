extends SceneTree
## Previsualizacion del mod en el selector: elegirlo en la vista de mods debe traer
## su fondo y su musica (y volver a la biblioteca base al salir de la vista).
## Uso: godot --headless --path . --script res://tests/mod_preview_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _run() -> void:
	await process_frame
	var assets: Node = root.get_node("Assets")
	var mods: GDScript = load("res://core/mods.gd")
	var entries: Array = mods.load_entries()
	_check("hay al menos un mod registrado", not entries.is_empty(), str(entries.size()))
	if entries.is_empty():
		print("FAILED (%d)" % _fails)
		quit(1)
		return

	var mod_dir: String = mods.data_dir(entries[0])
	var screen: Node = load("res://ui/launcher/content_setup.gd").new()
	root.add_child(screen)
	for i in 20:
		await process_frame

	# --- sin mods en vista: la biblioteca base ---
	_check("base: no hay previsualizacion", assets.preview_dir == "", assets.preview_dir)
	_check("base: el fondo resuelve a la biblioteca base",
			assets.resolve("joey/title/TITLE_1_?.bmp").replace("\\", "/").contains("/resources/"),
			assets.resolve("joey/title/TITLE_1_?.bmp"))

	# --- con Marik elegido: fondo y musica del mod ---
	screen._toggle_mods_view()
	await process_frame
	_check("mods: la vista esta activa", screen._mods_view)
	_check("mods: el id elegido es el linaje del mod", screen._selected_id() == "joey",
			screen._selected_id())
	_check("mods: la previsualizacion apunta al mod",
			assets.preview_dir.replace("\\", "/") == mod_dir.replace("\\", "/"),
			"preview=%s mod=%s" % [assets.preview_dir, mod_dir])

	var background: String = assets.resolve("joey/title/TITLE_1_?.bmp")
	_check("mods: el fondo es el del mod",
			background.replace("\\", "/").begins_with(mod_dir.replace("\\", "/")), background)
	var music: String = assets.resolve("joey/voice/stream/m_menu.wav")
	_check("mods: la musica es la del mod",
			music.replace("\\", "/").begins_with(mod_dir.replace("\\", "/")), music)
	_check("mods: hay pista de fondo", screen._track_stream() != null)

	# --- volver a los tres juegos: se deshace ---
	screen._toggle_mods_view()
	await process_frame
	_check("vuelta: se limpia la previsualizacion", assets.preview_dir == "", assets.preview_dir)
	var back: String = assets.resolve("joey/title/TITLE_1_?.bmp")
	_check("vuelta: el fondo vuelve a la base",
			back.replace("\\", "/").contains("/resources/"), back)

	# --- el tratamiento no es propio de Marik: otro mod con otro linaje ---
	var synth_root := "user://synth_mod"
	var synth_abs: String = ProjectSettings.globalize_path(synth_root)
	var maker := DirAccess.open("user://")
	maker.make_dir_recursive("synth_mod/yugi/title")
	var sample := Image.create(2, 2, false, Image.FORMAT_RGBA8)
	sample.fill(Color.RED)
	sample.save_png("user://synth_mod/yugi/title/title2g.png")
	var synth := {"name": "Synth", "base": "yugi", "data": synth_abs}
	screen._set_mods([entries[0], synth])
	screen._toggle_mods_view()
	await process_frame
	_check("sintetico: se listan los dos mods", screen._mods.size() == 2,
			str(screen._mods.size()))

	screen._select_game(1)
	await process_frame
	_check("sintetico: el id elegido es su linaje", screen._selected_id() == "yugi",
			screen._selected_id())
	var synth_bg: String = assets.resolve("yugi/title/title2g.bmp")
	_check("sintetico: el fondo es el suyo", synth_bg.replace("\\", "/").contains("/synth_mod/"),
			synth_bg)

	screen._select_game(0)
	await process_frame
	var back_to_marik: String = assets.resolve("joey/title/TITLE_1_?.bmp")
	_check("sintetico: al volver a Marik cambia su fondo",
			back_to_marik.replace("\\", "/").contains("/marik/"), back_to_marik)

	if maker.dir_exists("synth_mod"):
		maker.remove("synth_mod/yugi/title/title2g.png")
		maker.remove("synth_mod/yugi/title")
		maker.remove("synth_mod/yugi")
		maker.remove("synth_mod")

	screen.queue_free()
	print("OK (mod preview)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
