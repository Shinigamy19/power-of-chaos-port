extends RefCounted
## Empaqueta un mod como PCK y lo inspecciona antes de montarlo.
##
## En Android un mod se instala como paquete de recursos, igual que el contenido
## del juego base: todos sus archivos viven bajo una sola raiz res://mods/<id>/
## (id = nombre del mod saneado), conservando la estructura de la carpeta
## (inventory.json, common/db/cards.json, common/bin/card_id.bin, card_pack.bin,
## card/list_card.txt, <game>/...). Se monta con
## ProjectSettings.load_resource_pack(path, true) y Paths.data_dir pasa a apuntar
## a res://mods/<id>.
##
## Un PCK de mod nunca reemplaza codigo de la aplicacion: inspect exige que TODAS
## las entradas cuelguen de la misma raiz res://mods/<id>/ y rechaza un paquete de
## contenido (res://data/...) o un pck/zip anidado.

## Magia de un PCK de Godot ("GDPC" en little endian).
const MAGIC := 0x43504447
const MAX_BYTES := 4 * 1024 * 1024 * 1024
const MAX_FILES := 100000
## Raiz de un mod montado.
const MOD_ROOT := "res://mods/"
## Extensiones que nunca entran a un mod: otro paquete o un zip anidado.
const REJECTED_EXTENSIONS := ["pck", "zip"]


## Arma el PCK `out` con todos los archivos de `folder` colgando de `root`
## (res://mods/<id>), conservando su estructura relativa. `progress` (opcional)
## se actualiza con "done"/"total" para mostrar el avance.
## Devuelve "" si se escribio bien o el motivo del error ("root", "folder",
## "empty", "start", "add", "flush").
static func build(folder: String, out: String, root: String, progress := {}) -> String:
	var base := root.replace("\\", "/").trim_suffix("/")
	if not base.begins_with("res://") or base == "res://":
		return "root"
	if not DirAccess.dir_exists_absolute(folder):
		return "folder"
	var files := _files_in(folder)
	progress["done"] = 0
	progress["total"] = files.size()
	if files.is_empty():
		return "empty"
	var parent := out.get_base_dir()
	if parent != "":
		DirAccess.make_dir_recursive_absolute(parent)
	var packer := PCKPacker.new()
	var error := packer.pck_start(out)
	if error != OK:
		return "start"
	for relative: String in files:
		error = packer.add_file(base.path_join(relative), folder.path_join(relative))
		if error != OK:
			return "add"
		progress["done"] = int(progress["done"]) + 1
	if packer.flush() != OK:
		return "flush"
	return ""


## Abre un PCK de mod sin montarlo: verifica cabecera y entradas, exige una sola
## raiz res://mods/<id>/ que contenga todo y devuelve su inventory.json parseado.
## Resultado: {"ok": bool, "root": String, "files": int, "inventory": Dictionary,
## "error": String}; error vale "open", "format", "resources", "content" o "root".
static func inspect(path: String) -> Dictionary:
	var result := {"ok": false, "root": "", "files": 0, "inventory": {}, "error": ""}
	var file := FileAccess.open(path, FileAccess.READ)
	if file == null:
		result["error"] = "open"
		return result
	var length := file.get_length()
	if length < 100 or length > MAX_BYTES or file.get_32() != MAGIC:
		result["error"] = "format"
		return result
	var version := file.get_32()
	var major := file.get_32()
	var minor := file.get_32()
	file.get_32() # patch
	var flags := file.get_32()
	var base := file.get_64()
	if version not in [2, 3, 4] or major != 4 or minor > int(Engine.get_version_info().minor) \
			or flags & ~2 or base < 0 or base > length:
		result["error"] = "format"
		return result
	if version >= 3:
		var directory := file.get_64()
		if directory < 40 or directory > length - 4:
			result["error"] = "format"
			return result
		file.seek(directory)
	else:
		file.seek(96)
	var count := file.get_32()
	if count < 1 or count > MAX_FILES:
		result["error"] = "format"
		return result
	var entries := {}
	for index: int in range(count):
		if file.get_position() > length - 4:
			result["error"] = "format"
			return result
		var path_length := file.get_32()
		if path_length < 1 or path_length > 2048 or file.get_position() + path_length + 36 > length:
			result["error"] = "format"
			return result
		var path_buffer := file.get_buffer(path_length)
		var terminator := path_buffer.find(0)
		if terminator >= 0:
			path_buffer.resize(terminator)
		var packed_path := path_buffer.get_string_from_utf8()
		if packed_path.begins_with("res://"):
			packed_path = packed_path.substr(6)
		packed_path = "res://" + packed_path
		var offset := file.get_64()
		var size := file.get_64()
		file.get_buffer(16) # MD5 que escribe PCKPacker
		var entry_flags := file.get_32()
		if not packed_path.begins_with("res://") or packed_path != packed_path.simplify_path() \
				or packed_path.contains("\\") \
				or packed_path.get_extension().to_lower() in REJECTED_EXTENSIONS \
				or entries.has(packed_path) or entry_flags != 0 \
				or offset < 0 or size < 0 or base + offset < 0 or base + offset > length - size:
			result["error"] = "format"
			return result
		entries[packed_path] = {"offset": base + offset, "size": size}
	result["files"] = count
	# La raiz es la carpeta que contiene inventory.json; si hay varias, una sola
	# puede contener a las demas (el zip del mod puede dejar un nivel extra).
	var roots: Array[String] = []
	for packed_path: String in entries:
		if packed_path.get_file() == "inventory.json":
			var dir := packed_path.get_base_dir()
			if not roots.has(dir):
				roots.append(dir)
	if roots.is_empty():
		result["error"] = "resources"
		return result
	var root: String = roots[0]
	for candidate: String in roots:
		if candidate.length() < root.length():
			root = candidate
	for candidate: String in roots:
		if candidate != root and not candidate.begins_with(root + "/"):
			result["error"] = "resources"
			return result
	# Un paquete de contenido no es un mod: su raiz es res://data/.
	if root == "res://data" or root.begins_with("res://data/"):
		result["error"] = "content"
		return result
	if not root.begins_with(MOD_ROOT):
		result["error"] = "root"
		return result
	for packed_path: String in entries:
		if not packed_path.begins_with(root + "/"):
			result["error"] = "root"
			return result
	var inventory_entry: Dictionary = entries[root + "/inventory.json"]
	var inventory_size := int(inventory_entry.get("size", 0))
	if inventory_size < 2 or inventory_size > 1024 * 1024:
		result["error"] = "resources"
		return result
	file.seek(int(inventory_entry.get("offset", 0)))
	var inventory: Variant = JSON.parse_string(file.get_buffer(inventory_size).get_string_from_utf8())
	if not inventory is Dictionary:
		result["error"] = "resources"
		return result
	result["ok"] = true
	result["root"] = root
	result["inventory"] = inventory
	return result


## Todos los archivos de una carpeta (recursivo), con rutas relativas y "/".
static func _files_in(folder: String) -> PackedStringArray:
	var files := PackedStringArray()
	for name: String in DirAccess.get_files_at(folder):
		files.append(name)
	for child: String in DirAccess.get_directories_at(folder):
		for name: String in _files_in(folder.path_join(child)):
			files.append(child.path_join(name))
	return files
