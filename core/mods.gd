extends RefCounted
## Registro de los mods comunitarios instalados: una lista ordenada en el perfil
## portable (content.cfg, seccion [mods]). Nunca se guarda dentro de res://: los
## archivos del mod siguen en su carpeta de origen y solo se anotan su nombre y su ruta.
##
## Formato en disco:
##   [mods]
##   entries=[{"name": "Marik the Darkness", "source": "C:/.../Marik The Darkness"}]
## El orden del arreglo es el orden en que el jugador instalo sus mods.

const SECTION := "mods"
const KEY := "entries"


## Entrada de un mod: nombre visible y carpeta de origen.
static func entry(name: String, source: String) -> Dictionary:
	return {"name": name, "source": source}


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
		result[index] = entry(name, source)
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


## Nombre visible de un mod: el de la carpeta elegida ("Marik The Darkness").
static func folder_name(source: String) -> String:
	return source.replace("\\", "/").trim_suffix("/").get_file()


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
		result.append(entry(name, source))
	return result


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
