extends RefCounted
## Importación zip de packs del juego y respaldo/restauración del progreso, espejo de
## Transfer.kt del port Android: un zip `<juego>/...` se descomprime en staging y cada
## juego completo reemplaza al instalado (renombrando el viejo, nunca borrándolo
## primero); el progreso viaja en su propio zip.

const GAMES := ["yugi", "kaiba", "joey"]
## Archivos de partida que entran en el respaldo (los mismos que restaura).
const SAVE_ENTRIES := ["system.json", "duel-in-progress.bin"]
const MAX_SAVE_ENTRY := 16 << 20


## Descomprime `<juego>/...` de un zip en [root] y devuelve los juegos instalados.
## Un juego reemplaza su carpeta anterior recién cuando se leyó el zip entero.
static func import_packs(zip_path: String, root: String) -> Array[String]:
	var installed: Array[String] = []
	var reader := ZIPReader.new()
	if reader.open(zip_path) != OK:
		return installed
	var staging := root.path_join(".import")
	_remove_tree(staging)
	DirAccess.make_dir_recursive_absolute(staging)
	var base := ProjectSettings.globalize_path(staging).simplify_path() + "/"
	for name in reader.get_files():
		var normalized := str(name).replace("\\", "/")
		if normalized.ends_with("/") or GAMES.find(normalized.get_slice("/", 0)) < 0:
			continue
		var target := staging.path_join(normalized)
		if not ProjectSettings.globalize_path(target).simplify_path().begins_with(base):
			push_error("Entrada insegura en el zip: " + normalized)
			reader.close()
			_remove_tree(staging)
			return installed
		DirAccess.make_dir_recursive_absolute(target.get_base_dir())
		var file := FileAccess.open(target, FileAccess.WRITE)
		if file == null:
			continue
		file.store_buffer(reader.read_file(name))
		file.close()
	reader.close()
	for game in GAMES:
		var unpacked := staging.path_join(game)
		# Mismo criterio que Android: el pack está completo con catálogo y pools.
		if not FileAccess.file_exists(unpacked.path_join("catalog.json")) \
				or not FileAccess.file_exists(unpacked.path_join("pools.bin")):
			continue
		_swap_in(unpacked, root.path_join(game))
		installed.append(game)
	_remove_tree(staging)
	_register_installed(root, installed)
	return installed


## Coloca [fresh] en [installed]: la carpeta vieja se renombra aparte, nunca se borra
## primero (los archivos copiados por adb pertenecen a otro usuario).
static func _swap_in(fresh: String, installed: String) -> void:
	var old := installed.get_base_dir().path_join(".old-%s-%d" % [installed.get_file(), Time.get_ticks_usec()])
	if DirAccess.dir_exists_absolute(installed):
		if DirAccess.rename_absolute(installed, old) != OK:
			push_error("No se pudo apartar " + installed)
			return
	if DirAccess.rename_absolute(fresh, installed) != OK:
		if DirAccess.dir_exists_absolute(old):
			DirAccess.rename_absolute(old, installed)
		push_error("No se pudo instalar " + installed)
		return
	_remove_tree(old)


## La biblioteca del port se lee de inventory.json: los juegos importados se anotan.
static func _register_installed(root: String, games: Array[String]) -> void:
	if games.is_empty():
		return
	var path := root.path_join("inventory.json")
	var inventory: Dictionary = {}
	if FileAccess.file_exists(path):
		var parsed: Variant = JSON.parse_string(FileAccess.get_file_as_string(path).trim_prefix("\ufeff"))
		if parsed is Dictionary:
			inventory = parsed
	var known: Dictionary = inventory.get("games", {})
	for game in games:
		known[game] = known.get(game, {})
	inventory["games"] = known
	var file := FileAccess.open(path, FileAccess.WRITE)
	if file == null:
		return
	file.store_string(JSON.stringify(inventory, "\t"))
	file.close()


## Escribe el progreso (partida y duelo en curso) en un zip.
static func export_progress(zip_path: String, save_dir: String) -> bool:
	var packer := ZIPPacker.new()
	if packer.open(zip_path) != OK:
		return false
	var saved := false
	for name in SAVE_ENTRIES:
		var source := save_dir.path_join(name)
		if not FileAccess.file_exists(source):
			continue
		packer.start_file(name)
		packer.write_file(FileAccess.get_file_as_bytes(source))
		packer.close_file()
		saved = true
	packer.close()
	return saved


## Restaura un zip de progreso sobre [save_dir]. Solo acepta los nombres del
## respaldo y un tamaño acotado; devuelve true si restauró algo.
static func import_progress(zip_path: String, save_dir: String) -> bool:
	var reader := ZIPReader.new()
	if reader.open(zip_path) != OK:
		return false
	var entries := {}
	for name in reader.get_files():
		var normalized := str(name).replace("\\", "/")
		if SAVE_ENTRIES.find(normalized) < 0:
			continue
		var bytes := reader.read_file(name)
		if bytes.size() > MAX_SAVE_ENTRY:
			reader.close()
			return false
		entries[normalized] = bytes
	reader.close()
	if entries.is_empty():
		return false
	DirAccess.make_dir_recursive_absolute(save_dir)
	for name: String in entries:
		var file := FileAccess.open(save_dir.path_join(name), FileAccess.WRITE)
		if file == null:
			return false
		file.store_buffer(entries[name])
		file.close()
	return true


static func _remove_tree(path: String) -> void:
	if not DirAccess.dir_exists_absolute(path):
		return
	var dir := DirAccess.open(path)
	if dir == null:
		return
	for file in dir.get_files():
		DirAccess.remove_absolute(path.path_join(file))
	for folder in dir.get_directories():
		_remove_tree(path.path_join(folder))
	DirAccess.remove_absolute(path)
