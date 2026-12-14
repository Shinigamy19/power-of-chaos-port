extends SceneTree
## Tests del traspaso zip de packs y progreso (espejo de Transfer.kt del port Android).
## Uso: godot --headless --path . --script res://tests/transfer_test.gd

const Transfer = preload("res://scenes/launcher/transfer.gd")

var _fails := 0
var _temp := ""


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _write(path: String, bytes: PackedByteArray) -> void:
	DirAccess.make_dir_recursive_absolute(path.get_base_dir())
	var file := FileAccess.open(path, FileAccess.WRITE)
	file.store_buffer(bytes)
	file.close()


func _zip(path: String, entries: Array) -> void:
	var packer := ZIPPacker.new()
	packer.open(path)
	for entry in entries:
		packer.start_file(entry[0])
		packer.write_file(str(entry[1]).to_utf8_buffer())
		packer.close_file()
	packer.close()


func _remove(path: String) -> void:
	if not DirAccess.dir_exists_absolute(path):
		return
	var dir := DirAccess.open(path)
	for file in dir.get_files():
		DirAccess.remove_absolute(path.path_join(file))
	for folder in dir.get_directories():
		_remove(path.path_join(folder))
	DirAccess.remove_absolute(path)


func _run() -> void:
	await process_frame
	_temp = OS.get_environment("TEMP").path_join("poc-transfer-test")
	_remove(_temp)
	DirAccess.make_dir_recursive_absolute(_temp)

	# --- importacion de packs (zip <juego>/...) ---
	var packs := _temp.path_join("packs.zip")
	_zip(packs, [
		["yugi/catalog.json", "{}"], ["yugi/pools.bin", "YY"], ["yugi/cards/1.bin", "uno"],
		["kaiba/catalog.json", "{}"], ["kaiba/pools.bin", "KK"], ["../evil.txt", "malo"],
		["otro/x.bin", "nada"],
	])
	var root_dir := _temp.path_join("data")
	DirAccess.make_dir_recursive_absolute(root_dir)
	var installed: Array = Transfer.import_packs(packs, root_dir)
	_check("instala yugi y kaiba",
			installed.size() == 2 and installed[0] == "yugi" and installed[1] == "kaiba", str(installed))
	_check("descomprime los archivos", FileAccess.file_exists(root_dir.path_join("yugi/cards/1.bin")))
	_check("no escribe entradas inseguras", not FileAccess.file_exists(_temp.path_join("evil.txt")))
	_check("no instala juegos desconocidos", not DirAccess.dir_exists_absolute(root_dir.path_join("otro")))
	_check("no deja staging", not DirAccess.dir_exists_absolute(root_dir.path_join(".import")))
	var inventory: Variant = JSON.parse_string(FileAccess.get_file_as_string(root_dir.path_join("inventory.json")))
	_check("anota la biblioteca",
			inventory is Dictionary and inventory.get("games", {}).has("yugi") \
					and inventory.get("games", {}).has("kaiba"))
	# Reimportar reemplaza el pack entero.
	var replacement := _temp.path_join("replace.zip")
	_zip(replacement, [["yugi/catalog.json", "{}"], ["yugi/pools.bin", "NUEVO"]])
	Transfer.import_packs(replacement, root_dir)
	_check("reemplaza el pack instalado",
			FileAccess.get_file_as_string(root_dir.path_join("yugi/pools.bin")) == "NUEVO")
	_check("el contenido viejo no queda", not DirAccess.dir_exists_absolute(root_dir.path_join("yugi/cards")))
	var leftovers := Array(DirAccess.get_directories_at(root_dir)).filter(
			func(name: String) -> bool: return name.begins_with(".old-"))
	_check("no deja copias viejas", leftovers.is_empty(), str(leftovers))
	# Un zip sin pack completo (falta pools.bin) no instala nada.
	var incomplete := _temp.path_join("incomplete.zip")
	_zip(incomplete, [["yugi/catalog.json", "{}"]])
	_check("rechaza un pack incompleto",
			Transfer.import_packs(incomplete, root_dir.path_join("empty")).is_empty())

	# --- progreso (zip de respaldo) ---
	var save_dir := _temp.path_join("saves")
	_write(save_dir.path_join("system.json"), "{\"version\": 2}".to_utf8_buffer())
	_write(save_dir.path_join("duel-in-progress.bin"), "duelo".to_utf8_buffer())
	var backup := _temp.path_join("progress.zip")
	_check("exporta el progreso", Transfer.export_progress(backup, save_dir))
	var restored := _temp.path_join("restored")
	DirAccess.make_dir_recursive_absolute(restored)
	_check("restaura el progreso", Transfer.import_progress(backup, restored))
	_check("la partida vuelve igual",
			FileAccess.get_file_as_string(restored.path_join("system.json")) == "{\"version\": 2}")
	_check("el duelo en curso vuelve igual",
			FileAccess.get_file_as_string(restored.path_join("duel-in-progress.bin")) == "duelo")
	# Un zip ajeno no restaura nada.
	var alien := _temp.path_join("alien.zip")
	_zip(alien, [["otro.txt", "x"]])
	_check("rechaza un zip que no es respaldo", not Transfer.import_progress(alien, restored))

	_remove(_temp)
	print("OK (transfer tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
