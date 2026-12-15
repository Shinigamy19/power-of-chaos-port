extends SceneTree
## Tests headless del registro de mods y de la vista Mods/Base del selector.
## Uso: godot --headless --path . --script res://tests/mods_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _sources(entries: Array) -> Array:
	return entries.map(func(item: Dictionary) -> String: return str(item.get("source", "")))


func _run() -> void:
	await process_frame
	var mods = load("res://core/mods.gd")
	var scratch := OS.get_environment("TEMP").path_join("poc-mods-test")
	DirAccess.make_dir_recursive_absolute(scratch)
	var config := scratch.path_join("content.cfg")
	if FileAccess.file_exists(config):
		DirAccess.remove_absolute(config)

	# --- registro: orden de instalacion, sin duplicados y persistido en el perfil ---
	_check("el nombre del mod sale de su carpeta",
			mods.folder_name("C:/mods/Marik The Darkness") == "Marik The Darkness"
			and mods.folder_name("C:\\mods\\Otra Carpeta\\") == "Otra Carpeta",
			mods.folder_name("C:\\mods\\Otra Carpeta\\"))
	var entries: Array = mods.add_entry([], "Mod A", "C:/mods/a")
	entries = mods.add_entry(entries, "Mod B", "C:/mods/b")
	entries = mods.add_entry(entries, "Mod C", "C:/mods/c")
	_check("los mods se agregan al final", _sources(entries) == ["C:/mods/a", "C:/mods/b", "C:/mods/c"],
			str(_sources(entries)))
	_check("guardar el registro funciona", mods.save_entries(entries, config))
	var loaded: Array = mods.load_entries(config)
	_check("el orden sobrevive a guardar y leer",
			_sources(loaded) == ["C:/mods/a", "C:/mods/b", "C:/mods/c"], str(_sources(loaded)))
	_check("los nombres sobreviven a guardar y leer",
			loaded.map(func(item: Dictionary) -> String: return str(item.get("name", ""))) == ["Mod A", "Mod B", "Mod C"])
	entries = mods.add_entry(loaded, "Mod A (nuevo)", "C:/mods/a")
	_check("un mod repetido se reemplaza en su posicion, no se duplica",
			_sources(entries) == ["C:/mods/a", "C:/mods/b", "C:/mods/c"]
			and str(entries[0].get("name", "")) == "Mod A (nuevo)", str(entries))
	entries = mods.add_entry(entries, "Mod A (barras)", "C:\\mods\\a")
	_check("la misma carpeta con otra barra no se duplica",
			entries.size() == 3 and str(entries[0].get("name", "")) == "Mod A (barras)", str(entries))
	entries = mods.remove_entry(entries, "C:\\mods\\a")
	_check("quitar acepta la carpeta con otra barra",
			_sources(entries) == ["C:/mods/b", "C:/mods/c"], str(_sources(entries)))
	entries = mods.remove_entry(entries, "C:/mods/b")
	_check("quitar un mod conserva el orden del resto",
			_sources(entries) == ["C:/mods/c"], str(_sources(entries)))
	mods.save_entries([{"name": "", "source": "C:/x"}, {"name": "Sin ruta", "source": ""}, "basura",
			{"name": "Valido", "source": "C:/valido"}, {"name": "Repetido", "source": "C:/valido"}], config)
	loaded = mods.load_entries(config)
	_check("el registro descarta entradas invalidas y repetidas",
			loaded.size() == 1 and str(loaded[0].get("name", "")) == "Valido", str(loaded))
	# La seccion nueva no puede romper el perfil que ya existe en la maquina.
	var profile: String = root.get_node("Paths").settings_path()
	if FileAccess.file_exists(profile):
		var profile_config := ConfigFile.new()
		_check("el content.cfg del perfil sigue siendo valido", profile_config.load(profile) == OK,
				profile)

	# --- vista Mods/Base del selector ---
	var game := root.get_node("Game")
	var launcher: Node = load("res://ui/launcher/launcher.gd").new()
	root.add_child(launcher)
	for i in 3:
		await process_frame
	launcher._selected_index = 0
	launcher._set_mods([])
	_check("sin mods la placa Mods se oculta", not launcher._mods_plate.visible)
	var synthetic := [
		{"name": "Mod Uno", "source": "C:/mods/uno"},
		{"name": "Mod Dos", "source": "C:/mods/dos"},
	]
	launcher._set_mods(synthetic)
	_check("con mods aparece la placa junto a Info",
			launcher._mods_plate.visible
			and launcher._top_left.get_children().find(launcher._mods_plate)
					== launcher._top_left.get_children().find(launcher._corner_info) + 1)
	_check("la placa empieza diciendo Mods", launcher._mods_plate.text == "Mods", launcher._mods_plate.text)
	_check("con la vista apagada la lista es la de los tres juegos",
			launcher._active_titles() == [game.TITLES["yugi"], game.TITLES["kaiba"], game.TITLES["joey"]],
			str(launcher._active_titles()))
	launcher._toggle_mods_view()
	_check("en la vista de mods la placa dice Base", launcher._mods_plate.text == "Base", launcher._mods_plate.text)
	_check("las placas muestran los mods en su orden",
			launcher._plates[0].text == "Mod Uno" and launcher._plates[1].text == "Mod Dos",
			"%s, %s" % [launcher._plates[0].text, launcher._plates[1].text])
	_check("las placas de mods estan deshabilitadas", launcher._plates[0].disabled and launcher._plates[1].disabled)
	_check("cada placa de mod explica su motivo", launcher._plates[0].tooltip_text != "", launcher._plates[0].tooltip_text)
	_check("no se puede entrar a un mod", launcher._enter.disabled)
	launcher._toggle_mods_view()
	_check("Base devuelve los tres juegos",
			launcher._plates[0].text == game.TITLES["yugi"] and launcher._plates[2].text == game.TITLES["joey"]
			and launcher._plates[0].visible and launcher._plates[1].visible and launcher._plates[2].visible,
			"%s, %s, %s" % [launcher._plates[0].text, launcher._plates[1].text, launcher._plates[2].text])
	_check("la placa vuelve a decir Mods", launcher._mods_plate.text == "Mods", launcher._mods_plate.text)
	# Con mas mods que juegos se crean placas extra; con menos, las sobrantes se ocultan.
	var many := synthetic.duplicate()
	for index in 4:
		many.append({"name": "Mod %d" % (index + 3), "source": "C:/mods/%d" % (index + 3)})
	launcher._set_mods(many)
	launcher._toggle_mods_view()
	_check("con mas mods que juegos hay una placa por mod",
			launcher._plates.size() >= 6 and launcher._plates[5].visible
			and launcher._plates[5].text == "Mod 6", str(launcher._plates.size()))
	launcher._toggle_mods_view()
	launcher._set_mods(synthetic.slice(0, 1))
	launcher._toggle_mods_view()
	_check("con menos mods las placas sobrantes se ocultan",
			launcher._plates[0].visible and not launcher._plates[1].visible)
	launcher._set_mods([])
	_check("al quedarse sin mods la vista vuelve a los juegos",
			not launcher._mods_plate.visible and not launcher._mods_view
			and launcher._plates[0].text == game.TITLES["yugi"])
	launcher.queue_free()
	await process_frame

	# --- seccion de mods del dialogo "Importar mas recursos" ---
	var dialog: Node = load("res://ui/launcher/resource_import_dialog.gd").new()
	root.add_child(dialog)
	await process_frame
	dialog.registry_path = config
	dialog.open([] as Array[String])
	await process_frame
	_check("el dialogo lista el registro guardado", dialog._mods_entries.size() == 1, str(dialog._mods_entries))
	_check("el dialogo tiene la seccion de mods", dialog._mods_list.get_child_count() == 1)
	var folder := scratch.path_join("Marik The Darkness")
	DirAccess.make_dir_recursive_absolute(folder)
	dialog._mod_selected(folder)
	_check("agregar un mod lo registra al final",
			_sources(dialog._mods_entries) == ["C:/valido", folder.simplify_path()],
			str(_sources(dialog._mods_entries)))
	_check("el mod agregado se ve en la lista", dialog._mods_list.get_child_count() == 2)
	_check("el registro quedo guardado",
			_sources(mods.load_entries(config)) == ["C:/valido", folder.simplify_path()],
			str(_sources(mods.load_entries(config))))
	dialog._remove_mod(folder.simplify_path())
	_check("quitar un mod lo saca del registro y de la lista",
			_sources(dialog._mods_entries) == ["C:/valido"] and dialog._mods_list.get_child_count() == 1,
			str(_sources(dialog._mods_entries)))
	dialog.review.hide()
	dialog.queue_free()
	await process_frame

	DirAccess.remove_absolute(config)
	DirAccess.remove_absolute(folder)
	DirAccess.remove_absolute(scratch)
	print("OK (mods tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
