extends SceneTree
## Tests de la sincronizacion con Google Drive portada del reference. Se corren headless:
## godot --headless --path . --script res://tests/test_cloud.gd

var _fails := 0


func _check(name: String, got: Variant, want: Variant) -> void:
	var ok: bool = got == want
	if not ok:
		_fails += 1
	print("[ %s ] %s (got %s, want %s)" % ["OK" if ok else "FAIL", name, str(got), str(want)])


func _init() -> void:
	_run.call_deferred()


func _run() -> void:
	await process_frame
	var paths: Node = root.get_node("Paths")
	var save: Node = root.get_node("SaveData")
	var cloud: Node = root.get_node("CloudSync")
	_check("autoload Paths", paths != null, true)
	_check("autoload CloudSync", cloud != null, true)
	_check("carpeta de partidas", DirAccess.dir_exists_absolute(paths.save_dir), true)
	_check("partida creada", FileAccess.file_exists(save.path()), true)
	var store = load("res://core/save_store.gd")
	_check("partida valida", store.valid(save.data), true)
	_check("Drive con cliente configurado",
			ProjectSettings.get_setting("cloud_sync/client_id", "") != "", true)
	var dialog: AcceptDialog = load("res://scripts/cloud_dialog.gd").new()
	root.add_child(dialog)
	await process_frame
	dialog.lang = "es"
	dialog.popup_centered()
	await process_frame
	_check("la ventana de Drive se abre", dialog.visible, true)
	_check("la ventana explica el estado de Drive",
			dialog.dialog_text.contains("Conectar") or dialog.dialog_text.contains("no está disponible") \
					or dialog.dialog_text.contains("Error") or dialog.dialog_text.contains("Conectado"), true)
	dialog.queue_free()
	await process_frame
	print("OK (cloud tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
