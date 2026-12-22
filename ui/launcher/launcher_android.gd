extends "res://ui/launcher/launcher.gd"
## Selector en Android: la misma interfaz que el de escritorio (referencia
## power-of-chaos-godot) pero la biblioteca sale del inventario del paquete privado y la
## importacion abre el dialogo de recursos en vez del ISO/carpeta del PC.

var _resource_import: Node


func _ready() -> void:
	super._ready()
	_resource_import = load("res://ui/launcher/resource_import_dialog.gd").new()
	add_child(_resource_import)
	_corner_import.disabled = Paths.storage_error
	_language_updated()


## La biblioteca instalada segun el inventario del paquete de contenido. En la vista
## de mods manda el perfil del mod (motor, datos convertidos y base de cartas).
func _available(index: int) -> bool:
	if _mods_view:
		return _mod_playable(index)
	if index < 0 or index >= Game.GAMES.size():
		return false
	var path := Paths.data_dir.path_join("inventory.json")
	if not FileAccess.file_exists(path):
		return false
	var inventory: Variant = JSON.parse_string(FileAccess.get_file_as_string(path).trim_prefix("\ufeff"))
	return inventory is Dictionary and inventory.get("games", {}).has(Game.GAMES[index])


func _language_updated() -> void:
	if Assets.lang not in _language_keys():
		Assets.set_language(Assets.LANG_FALLBACK)
	super._language_updated()


func _import_label() -> String:
	return _resource_import.text("resources") if _resource_import != null \
			else _t("Recursos", "Resources", "Ressourcen", "Ressources", "Risorse", "リソース")


func _open_import() -> void:
	if Paths.storage_error:
		return
	_resource_import.open([] as Array[String])
