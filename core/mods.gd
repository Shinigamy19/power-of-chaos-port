extends RefCounted
## Registro de los mods comunitarios instalados: una lista ordenada en el perfil
## portable (content.cfg, seccion [mods]). Nunca se guarda dentro de res://: los
## archivos del mod siguen en su carpeta de origen y solo se anotan su nombre y su ruta.
##
## Formato en disco:
##   [mods]
##   entries=[{"name": "Marik the Darkness", "source": "C:/.../Marik The Darkness"}]
## El orden del arreglo es el orden en que el jugador instalo sus mods.
##
## Cada entrada puede ademas declarar:
##   "base": linaje del motor que la juega (yugi | kaiba | joey). Si falta se detecta.
##   "data": carpeta de datos CONVERTIDA del mod (la que lee el port). Si falta se usa
##           "source": una instalacion original (Data.dat) solo se inspecciona, no se juega.
##   "root": raiz virtual de un mod montado desde un PCK (res://mods/<id>). Si empieza
##           con res://, data_dir la usa tal cual y el paquete se monta con mount().
## Los datos del mod nunca se copian al repositorio: esta clase solo lee cabeceras,
## indices y tamanos de la copia del usuario.

const ModPack = preload("res://core/mod_pack.gd")
const SECTION := "mods"
const KEY := "entries"
## Linajes de motor portados, en el orden de los originales.
const ENGINES := ["yugi", "kaiba", "joey"]
## Letra del mazo del rival dentro de Data.dat -> linaje del motor.
const DECK_ENGINES := {"y": "yugi", "k": "kaiba", "j": "joey"}
const ARCHIVE_MAGIC := "KCEJYUGI"
const ARCHIVE_ENTRY := 0x10C
const ARCHIVE_NAME := 256


## Entrada de un mod: nombre visible y carpeta de origen. `base`, `data` y `root` son
## opcionales y solo se guardan cuando se declaran.
static func entry(name: String, source: String, base := "", data := "", root := "") -> Dictionary:
	var result := {"name": name, "source": source}
	if base in ENGINES:
		result["base"] = base
	if data != "":
		result["data"] = data
	if root != "":
		result["root"] = root
	return result


## Lee el registro en orden. Cada entrada conserva el orden en que se instalo.
static func load_entries(path := "") -> Array:
	var config := ConfigFile.new()
	if config.load(path if path != "" else Paths.settings_path()) != OK:
		return []
	return _sanitize(config.get_value(SECTION, KEY, []))


## Guarda el registro completo (reemplaza la seccion: no quedan entradas viejas).
static func save_entries(entries: Array, path := "") -> bool:
	var config := ConfigFile.new()
	var target := path if path != "" else Paths.settings_path()
	config.load(target)
	config.set_value(SECTION, KEY, _sanitize(entries))
	return config.save(target) == OK


## Agrega al final (el orden del jugador es el orden de instalacion). Un mod con la
## misma carpeta de origen se reemplaza en su posicion, no se duplica.
static func add_entry(entries: Array, name: String, source: String) -> Array:
	var result := _sanitize(entries)
	var index := _source_index(result, source)
	if index >= 0:
		# Conserva la declaracion previa (motor/datos/raiz) al renombrar la misma carpeta.
		result[index] = entry(name, source, str(result[index].get("base", "")),
				str(result[index].get("data", "")), str(result[index].get("root", "")))
	else:
		result.append(entry(name, source))
	return result


## Quita el mod de esa carpeta de origen (si esta registrado).
static func remove_entry(entries: Array, source: String) -> Array:
	var result := _sanitize(entries)
	var index := _source_index(result, source)
	if index >= 0:
		result.remove_at(index)
	return result


## Nombre visible de un mod: el de la carpeta elegida ("Marik The Darkness"). Un PCK
## se muestra sin la extension: la placa dice "Marik", no "Marik.pck".
static func folder_name(source: String) -> String:
	var name := source.replace("\\", "/").trim_suffix("/").get_file()
	return name.get_basename() if name.get_extension().to_lower() == "pck" else name


# --- motor y datos -------------------------------------------------------------------------

## PCKs ya montados (clave: ruta de origen normalizada). Montar dos veces el mismo
## paquete no hace nada: sus archivos ya estan disponibles bajo res://mods/<id>/.
static var _mounted := {}


## Monta el PCK de un mod una sola vez: sus archivos quedan disponibles bajo la raiz
## virtual de la entrada. Devuelve true si ya estaba montado o si se monto y su
## inventory.json se resuelve; false si el origen no es un PCK o no se puede montar.
static func mount(entry: Dictionary) -> bool:
	var source := str(entry.get("source", "")).strip_edges()
	if source == "":
		return false
	var key := _key(source)
	if _mounted.has(key):
		return true
	if key.get_extension().to_lower() != "pck":
		return false
	if not ProjectSettings.load_resource_pack(source, true):
		return false
	var root := str(entry.get("root", "")).strip_edges()
	if root == "" or not FileAccess.file_exists(root.path_join("inventory.json")):
		return false
	_mounted[key] = root
	return true


## Carpeta de datos que lee el port: la raiz virtual de un PCK montado, la convertida
## declarada o la de origen. Si el zip dejo un nivel extra (marik/marik), la carpeta
## real con los datos se recupera aca.
static func data_dir(entry: Dictionary) -> String:
	var root := str(entry.get("root", "")).strip_edges()
	if root.begins_with("res://"):
		return root
	var data := str(entry.get("data", "")).strip_edges()
	var dir := data if data != "" else str(entry.get("source", "")).strip_edges()
	return mod_root(dir) if dir != "" else ""


## Linaje del motor del mod. La declaracion explicita gana; si falta se detecta por
## los datos convertidos (inventory.json) o por la letra del mazo del rival dentro de
## Data.dat (m/file/deck_j.txt en Marik, que conserva la "j" de Joey).
static func base_of(entry: Dictionary) -> String:
	var declared := str(entry.get("base", ""))
	if declared in ENGINES:
		return declared
	var dir := data_dir(entry)
	var installed := _inventory_engines(dir)
	if installed.size() == 1:
		return installed[0]
	for name: String in _archive_index(dir.path_join("Data.dat")):
		var parts := name.split("/")
		if parts.size() == 3 and parts[1] == "file" and parts[2].begins_with("deck_") \
				and parts[2].ends_with(".txt"):
			var engine: String = DECK_ENGINES.get(parts[2].substr(5, 1), "")
			if engine != "":
				return engine
	return ""


## Estado de la base de cartas del mod, sin copiar sus datos:
##   {"state": "ok"|"missing"|"pack_short", ...}
## CARD_Pack.bin puede terminar en el byte bajo de la ultima carta (Marik: 2229 B
## frente a 2230 B de card_id.bin): el motor lee la palabra igual y el byte que falta
## vale 0, asi que esa tabla sirve. Solo se rechaza si falta mas de un byte.
static func card_status(entry: Dictionary) -> Dictionary:
	var dir := data_dir(entry)
	var bin_dir := dir.path_join("common/bin")
	var id_bytes := -1
	var pack_bytes := -1
	if FileAccess.file_exists(bin_dir.path_join("card_id.bin")):
		id_bytes = FileAccess.get_file_as_bytes(bin_dir.path_join("card_id.bin")).size()
		pack_bytes = FileAccess.get_file_as_bytes(bin_dir.path_join("card_pack.bin")).size()
	else:
		var index := _archive_index(dir.path_join("Data.dat"))
		var prefix := _data_prefix(index)
		# Las tablas compartidas viven en la raiz del archivo (bin#/); algunas
		# instalaciones las guardan bajo el prefijo del juego.
		id_bytes = _entry_size(index, prefix + "/bin#/card_id.bin")
		pack_bytes = _entry_size(index, prefix + "/bin#/card_pack.bin")
		if id_bytes < 0:
			id_bytes = _entry_size(index, "bin#/card_id.bin")
		if pack_bytes < 0:
			pack_bytes = _entry_size(index, "bin#/card_pack.bin")
	if id_bytes < 0 or pack_bytes < 0:
		return {"state": "missing"}
	if pack_bytes < id_bytes - 1:
		return {"state": "pack_short", "cards": id_bytes / 2, "packs": pack_bytes / 2,
				"card_pack_bytes": pack_bytes, "expected_bytes": id_bytes}
	return {"state": "ok", "cards": id_bytes / 2, "card_pack_bytes": pack_bytes,
			"padded": pack_bytes < id_bytes}


## Todo lo que la interfaz necesita de un mod: motor, datos y si se puede jugar.
## `playable` exige datos convertidos con el juego base instalado y base de cartas completa.
static func profile(entry: Dictionary) -> Dictionary:
	var base := base_of(entry)
	var dir := data_dir(entry)
	var converted := FileAccess.file_exists(dir.path_join("inventory.json"))
	var card := card_status(entry)
	var has_base := converted and _inventory_engines(dir).has(base)
	return {"name": str(entry.get("name", "")), "source": str(entry.get("source", "")),
			"root": str(entry.get("root", "")), "base": base, "engine": base, "data_dir": dir,
			"converted": converted, "card": card,
			"playable": base != "" and has_base and str(card.get("state", "")) == "ok"}


## Destino del duelo de un mod jugable: su motor y su carpeta de datos. Vacio si no
## se puede jugar (la placa del selector queda deshabilitada con el motivo).
static func route(entry: Dictionary) -> Dictionary:
	var info := profile(entry)
	if not info.playable:
		return {}
	return {"game": info.base, "data_dir": info.data_dir}


## Carpeta de la biblioteca anterior a entrar a un mod, para devolverla al volver.
static var _return_dir := ""
## Carpeta del ultimo mod al que se entro: el selector la lee al volver para volver
## a esa pestana de mods en vez de caer en los tres juegos.
static var _last_data_dir := ""


## Devuelve y limpia la carpeta del ultimo mod visitado.
static func take_last_data_dir() -> String:
	var value := _last_data_dir
	_last_data_dir = ""
	return value


## Entra a un mod jugable: su carpeta de datos pasa a ser la del port, se
## reindexan los recursos y se recarga la base de cartas. Devuelve la ruta usada,
## o {} si no se puede jugar.
static func enter(entry: Dictionary) -> Dictionary:
	var route := route(entry)
	if route.is_empty():
		return {}
	_return_dir = Paths.data_dir
	Paths.data_dir = str(route.data_dir)
	_last_data_dir = str(route.data_dir)
	# El arte que el mod no trae se completa desde la biblioteca base.
	Assets.fallback_dir = _return_dir
	Assets.reindex()
	CardDB.variant_engine = str(route.game)
	CardDB.load_db()
	return route


## Hay un mod activo: se entro desde el selector de mods y su carpeta es la biblioteca.
static func in_mod() -> bool:
	return _return_dir != ""


## Vuelve a la biblioteca anterior (al abrir el selector otra vez). true si cambio.
static func leave() -> bool:
	if _return_dir == "":
		return false
	Paths.data_dir = _return_dir
	_return_dir = ""
	Assets.fallback_dir = ""
	Assets.reindex()
	CardDB.variant_engine = ""
	CardDB.load_db()
	return true


## Descomprime un mod en la carpeta de datos del perfil y devuelve la carpeta lista para
## registrar ("" si el zip no se puede leer). En Android el mod elegido llega como URI de
## contenido, que no es una ruta de archivos: se copia el zip y se descomprime aca.
## progress (opcional) se actualiza con "done"/"total" para mostrar el avance.
static func extract_zip(zip_path: String, name: String, storage: String, progress := {}) -> String:
	var zip := ZIPReader.new()
	if zip.open(zip_path) != OK:
		return ""
	var files: PackedStringArray = zip.get_files()
	progress["done"] = 0
	progress["total"] = files.size()
	progress["failed"] = 0
	# ZIPReader devuelve las rutas con el separador de la plataforma ("\" en Windows).
	var path_of := func(raw: String) -> String: return raw.replace("\\", "/")
	# Si todo el contenido vive bajo una unica carpeta, se descarta ese nivel.
	var base := ""
	if not files.is_empty():
		var first: String = path_of.call(files[0]).split("/")[0]
		var common := true
		for raw: String in files:
			if path_of.call(raw).split("/")[0] != first:
				common = false
				break
		if common:
			base = first + "/"
	var target := storage.path_join("mods").path_join(name)
	DirAccess.make_dir_recursive_absolute(target)
	for raw: String in files:
		var entry: String = path_of.call(raw)
		if entry.ends_with("/"):
			progress["done"] = int(progress["done"]) + 1
			continue
		var rel := entry.trim_prefix(base)
		# Nunca salir de la carpeta del mod con rutas del zip.
		if rel == "" or rel.begins_with("/") or rel.contains(".."):
			progress["done"] = int(progress["done"]) + 1
			continue
		var dest := target.path_join(rel)
		DirAccess.make_dir_recursive_absolute(dest.get_base_dir())
		var file := FileAccess.open(dest, FileAccess.WRITE)
		if file != null:
			file.store_buffer(zip.read_file(raw))
			file.close()
		else:
			progress["failed"] = int(progress["failed"]) + 1
		progress["done"] = int(progress["done"]) + 1
	zip.close()
	return mod_root(target)


## Copia un PCK de mod al perfil (storage/mods/<nombre seguro>.pck) y lo valida sin
## montarlo. El nombre se sanea a minusculas con letras, digitos, "-" y "_".
## Resultado: {"ok", "root", "target", "error"}. La raiz que devuelve puede estar en
## uso por otra entrada del registro: el llamador lo evita con root_in_use().
static func install_pack(source: String, name: String, storage: String) -> Dictionary:
	var result := {"ok": false, "root": "", "target": "", "error": ""}
	var safe := _safe_name(name)
	if safe == "":
		result["error"] = "name"
		return result
	var target := storage.path_join("mods").path_join(safe + ".pck")
	result["target"] = target
	var bytes := FileAccess.get_file_as_bytes(source)
	if bytes.is_empty():
		result["error"] = "open"
		return result
	DirAccess.make_dir_recursive_absolute(target.get_base_dir())
	var output := FileAccess.open(target, FileAccess.WRITE)
	if output == null:
		result["error"] = "write"
		return result
	output.store_buffer(bytes)
	output.close()
	var info := ModPack.inspect(target)
	if not bool(info.get("ok", false)):
		result["error"] = str(info.get("error", "format"))
		return result
	result["ok"] = true
	result["root"] = str(info.get("root", ""))
	return result


## Una raiz virtual ya la usa otra entrada del registro: no se instala dos veces.
static func root_in_use(entries: Array, root: String) -> bool:
	var key := _key(root)
	if key == "":
		return false
	for item: Dictionary in _sanitize(entries):
		if _key(str(item.get("root", ""))) == key:
			return true
	return false


## Carpeta real del mod dentro del destino: un zip puede traer un nivel extra
## (marik/marik/...), y el registro tiene que apuntar a la que tiene los datos.
static func mod_root(target: String) -> String:
	if is_mod_dir(target):
		return target
	var children := DirAccess.get_directories_at(target)
	if children.size() == 1:
		var child := target.path_join(children[0])
		if is_mod_dir(child):
			return child
	return target


## La carpeta tiene datos de un mod: inventario convertido, archivo original o tablas.
static func is_mod_dir(dir: String) -> bool:
	return FileAccess.file_exists(dir.path_join("inventory.json")) \
			or FileAccess.file_exists(dir.path_join("Data.dat")) \
			or DirAccess.dir_exists_absolute(dir.path_join("common"))


# --- interno ------------------------------------------------------------------------------

## Solo entradas validas y en orden: nombre y carpeta no vacios, sin rutas repetidas.
static func _sanitize(entries: Variant) -> Array:
	var result := []
	if not entries is Array:
		return result
	for item: Variant in entries:
		if not item is Dictionary:
			continue
		var name := str(item.get("name", "")).strip_edges()
		var source := str(item.get("source", "")).strip_edges()
		if name == "" or source == "" or _source_index(result, source) >= 0:
			continue
		result.append(entry(name, source, str(item.get("base", "")), str(item.get("data", "")),
				str(item.get("root", ""))))
	return result


## Nombre seguro de archivo dentro del perfil: minusculas y solo letras, digitos, "-"
## y "_". Lo que no entra en ese alfabeto separa palabras ("Marik The Darkness" ->
## "marik-the-darkness").
static func _safe_name(name: String) -> String:
	var safe := ""
	for character in name.to_lower():
		if character in "abcdefghijklmnopqrstuvwxyz0123456789_-":
			safe += character
		elif not safe.is_empty() and not safe.ends_with("-"):
			safe += "-"
	return safe.trim_suffix("-")


## Clave de comparacion de carpetas: los separadores y la barra final no cambian
## la identidad de un mod (Windows escribe \ y / indistintamente).
static func _key(source: String) -> String:
	return source.replace("\\", "/").trim_suffix("/")


## Posicion de la entrada con esa carpeta de origen (-1 si no esta).
static func _source_index(entries: Array, source: String) -> int:
	var key := _key(source)
	for index in entries.size():
		if _key(str(entries[index].get("source", ""))) == key:
			return index
	return -1


## Juegos que declara instalados un inventory.json (los del port y cualquier otro).
static func _inventory_engines(dir: String) -> Array:
	var engines := []
	var path := dir.path_join("inventory.json")
	if not FileAccess.file_exists(path):
		return engines
	var data: Variant = JSON.parse_string(FileAccess.get_file_as_string(path).trim_prefix("\ufeff"))
	if not data is Dictionary:
		return engines
	var games: Variant = data.get("games", {})
	if not games is Dictionary:
		return engines
	for game: String in games:
		if game in ENGINES:
			engines.append(game)
	return engines


## Indice de un archivo KCEJYUGI (Data.dat) sin descomprimir nada: nombre en
## minusculas -> {"offset", "size", "stored"}. Los nombres van con los nibbles
## cambiados de lugar.
static func _archive_index(path: String) -> Dictionary:
	var index := {}
	var file := FileAccess.open(path, FileAccess.READ)
	if file == null or file.get_length() < 12:
		return index
	if file.get_buffer(8).get_string_from_ascii() != ARCHIVE_MAGIC:
		return index
	var count := file.get_32()
	if 12 + count * ARCHIVE_ENTRY > file.get_length():
		return index
	for i in count:
		var raw := file.get_buffer(ARCHIVE_NAME)
		var name := PackedByteArray()
		for byte in raw:
			if byte == 0:
				break
			name.append(((byte << 4) | (byte >> 4)) & 0xff)
		var offset := file.get_32()
		var size := file.get_32()
		var stored := file.get_32()
		index[name.get_string_from_ascii().replace("\\", "/").to_lower()] = {
			"offset": offset, "size": size, "stored": stored}
	return index


## Prefijo interno de la instalacion (la "m" de Marik, "j" de Joey...): la carpeta
## del mazo del rival.
static func _data_prefix(index: Dictionary) -> String:
	for name: String in index:
		var parts := name.split("/")
		if parts.size() == 3 and parts[1] == "file" and parts[2].begins_with("deck_"):
			return parts[0]
	for name: String in index:
		var first := name.split("/")[0]
		if first != "bin#" and first != "card" and first != "mini" and first != "cursor":
			return first
	return ""


## Tamano descomprimido de una entrada del indice (-1 si no esta).
static func _entry_size(index: Dictionary, name: String) -> int:
	return int(index.get(name.to_lower(), {}).get("size", -1))
