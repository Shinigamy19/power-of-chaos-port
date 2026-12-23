extends SceneTree
## Tests headless del empaquetado de mods (core/mod_pack.gd): build, inspect y
## montaje del PCK como recurso.
## Uso: godot --headless --path . --script res://tests/mods_pack_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


## Escribe texto o bytes en `path`, creando las carpetas que falten.
func _write(path: String, content: Variant) -> void:
	DirAccess.make_dir_recursive_absolute(path.get_base_dir())
	var file := FileAccess.open(path, FileAccess.WRITE)
	if file == null:
		return
	if content is PackedByteArray:
		file.store_buffer(content)
	else:
		file.store_string(str(content))
	file.close()


## Borra una carpeta de scratch con todo su contenido.
func _remove_tree(path: String) -> void:
	var dir := DirAccess.open(path)
	if dir == null:
		return
	for folder in dir.get_directories():
		_remove_tree(path.path_join(folder))
	for file in dir.get_files():
		DirAccess.remove_absolute(path.path_join(file))
	DirAccess.remove_absolute(path)


func _run() -> void:
	await process_frame
	var pack = load("res://core/mod_pack.gd")
	if pack == null:
		_check("core/mod_pack.gd carga", false)
		print("FAILED (%d)" % _fails)
		quit(1)
		return
	var scratch := OS.get_environment("TEMP").path_join("opencode").path_join("mod-pack-test")
	# Restos de una corrida anterior (un PCK montado queda bloqueado hasta salir).
	_remove_tree(scratch)

	# --- mod de prueba: la misma estructura que deja la conversion ---
	var folder := scratch.path_join("marik")
	_write(folder.path_join("inventory.json"), '{"games": {"joey": {}}}')
	_write(folder.path_join("common/db/cards.json"), "[]")
	_write(folder.path_join("common/bin/card_id.bin"), PackedByteArray([1, 2, 3, 4]))
	_write(folder.path_join("common/bin/card_pack.bin"), PackedByteArray([5, 6, 7, 8]))
	_write(folder.path_join("card/list_card.txt"), "0000.bmp\n")
	var out := scratch.path_join("marik.pck")
	var progress := {}
	var error: String = pack.build(folder, out, "res://mods/marik", progress)
	_check("el PCK del mod se construye", error == "" and FileAccess.file_exists(out), error)
	_check("el avance informa todos los archivos",
			int(progress.get("total", 0)) == 5
			and int(progress.get("done", -1)) == int(progress.get("total", -2)), str(progress))

	# --- inspeccion: raiz unica res://mods/<id>/ con el inventario adentro ---
	var info: Dictionary = pack.inspect(out)
	_check("el PCK del mod se inspecciona", bool(info.get("ok", false)), str(info.get("error", "")))
	_check("la raiz es la carpeta que contiene el inventario",
			str(info.get("root", "")) == "res://mods/marik", str(info.get("root", "")))
	var inventory: Dictionary = info.get("inventory", {})
	_check("el inventario se lee del PCK", inventory.get("games") is Dictionary, str(inventory))
	_check("el PCK declara todos los archivos", int(info.get("files", 0)) == 5,
			str(info.get("files", 0)))

	# --- montaje: es lo que hace Android al instalar el mod ---
	_check("el PCK se monta como recurso", ProjectSettings.load_resource_pack(out, true))
	_check("los archivos del mod se resuelven tras montar",
			FileAccess.file_exists("res://mods/marik/inventory.json"))
	_check("la carpeta del mod se abre tras montar", DirAccess.open("res://mods/marik") != null)

	# --- negativos: un paquete de contenido o un mod sin inventario no pasan ---
	var content := scratch.path_join("content")
	_write(content.path_join("inventory.json"), '{"games": {"joey": {}}}')
	var content_out := scratch.path_join("content.pck")
	error = pack.build(content, content_out, "res://data/x")
	var content_info: Dictionary = pack.inspect(content_out)
	_check("un paquete de contenido no se acepta como mod",
			error == "" and not bool(content_info.get("ok", true)),
			str(content_info.get("error", "")))
	var missing := scratch.path_join("sin-inventario")
	_write(missing.path_join("common/db/cards.json"), "[]")
	var missing_out := scratch.path_join("sin-inventario.pck")
	error = pack.build(missing, missing_out, "res://mods/vacio")
	var missing_info: Dictionary = pack.inspect(missing_out)
	_check("un mod sin inventory.json se rechaza",
			error == "" and not bool(missing_info.get("ok", true)),
			str(missing_info.get("error", "")))

	_remove_tree(scratch)
	print("OK (mod pack tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
