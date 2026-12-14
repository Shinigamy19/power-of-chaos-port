extends Node
## Rutas mínimas del port. El reference resuelve además contenido, packs privados y
## migraciones (autoload/paths.gd de poc-nuevo); acá alcanza con una carpeta de
## usuario escribible para las partidas y Google Drive.

var storage_dir := ProjectSettings.globalize_path("user://")
var save_dir := ""
var data_dir := ""
var storage_error := false


func _ready() -> void:
	save_dir = storage_dir.path_join("saves")
	data_dir = storage_dir
	DirAccess.make_dir_recursive_absolute(save_dir)
	storage_error = not _is_writable(storage_dir)


## La plataforma Android (también simulable con --platform=android, como el reference).
func android_platform() -> bool:
	return OS.has_feature("android") or cmdline_value("platform") == "android"


## Valor de un argumento --nombre=valor pasado después de `--`.
func cmdline_value(name: String) -> String:
	var prefix := "--%s=" % name
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with(prefix):
			return arg.substr(prefix.length())
	return ""


func _is_writable(dir: String) -> bool:
	var probe := dir.path_join(".write-probe")
	var file := FileAccess.open(probe, FileAccess.WRITE)
	if file == null:
		return false
	file.store_string("1")
	file.close()
	DirAccess.remove_absolute(probe)
	return true
