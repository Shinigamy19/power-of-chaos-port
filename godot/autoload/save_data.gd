extends Node
## Partida mínima del port: el mismo `system.json` que sincroniza Google Drive.
## El reference guarda además barajas, progreso y arranque nativo (autoload/save_data.gd
## de poc-nuevo); el port solo necesita conservar el archivo y exponerlo a CloudSync.

const FILE_NAME := "system.json"
const VERSION := 2
const Store = preload("res://core/save_store.gd")

signal saved

var data := {}
var persistence_error := ""


func _ready() -> void:
	load_or_create()


func path() -> String:
	return Paths.save_dir.path_join(FILE_NAME)


func load_or_create() -> void:
	var loaded := Store.load_save(path())
	persistence_error = loaded["error"]
	if persistence_error != "":
		push_error(persistence_error)
		data = _new_game()
		return  # No sobrescribir una partida incompatible o que no se pudo preservar.
	var parsed: Variant = loaded["data"]
	if parsed is Dictionary:
		data = parsed
		if not data.has("seen"):
			data["seen"] = {}
		data["version"] = VERSION
	else:
		data = _new_game()
		save()


func save() -> bool:
	var error := Store.write_save(path(), data)
	persistence_error = "" if error == OK else "No se pudo guardar la partida: " + error_string(error)
	if error == OK:
		saved.emit()
	return error == OK


func _new_game() -> Dictionary:
	return {"version": VERSION, "collection": {}, "decks": {}, "stats": {}, "seen": {}}
