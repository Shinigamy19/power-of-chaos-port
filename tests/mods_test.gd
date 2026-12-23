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


func _u32(value: int) -> PackedByteArray:
	return PackedByteArray([value & 0xff, (value >> 8) & 0xff, (value >> 16) & 0xff, (value >> 24) & 0xff])


## Arreglo de bytes de ese tamano, todo en cero.
func _blob(size: int) -> PackedByteArray:
	var bytes := PackedByteArray()
	bytes.resize(size)
	return bytes


## Escribe una tabla .bin de u16 little endian.
func _write_u16(path: String, values: Array) -> void:
	var bytes := PackedByteArray()
	for value: int in values:
		bytes.append(value & 0xff)
		bytes.append((value >> 8) & 0xff)
	var file := FileAccess.open(path, FileAccess.WRITE)
	file.store_buffer(bytes)
	file.close()


## Escribe una tabla .bin de u32 little endian.
func _write_u32(path: String, values: Array) -> void:
	var bytes := PackedByteArray()
	for value: int in values:
		bytes.append_array(_u32(value))
	var file := FileAccess.open(path, FileAccess.WRITE)
	file.store_buffer(bytes)
	file.close()


## Borra una carpeta de scratch con todo su contenido.
func _remove_tree(path: String) -> void:
	var dir := DirAccess.open(path)
	if dir == null:
		return
	for folder in dir.get_directories():
		_remove_tree(path.path_join(folder))
	for file in dir.get_files():
		DirAccess.remove_absolute(path.path_join(file))
	DirAccess.remove_absolute(path)


## Escribe un Data.dat KCEJYUGI sin comprimir (solo cabecera e indice: es lo que lee
## el registro de mods para detectar el motor y el estado de las tablas de cartas).
func _write_archive(path: String, files: Dictionary) -> void:
	var names: Array = files.keys()
	var offset := 12 + names.size() * 0x10C
	var index := PackedByteArray()
	index.append_array("KCEJYUGI".to_ascii_buffer())
	index.append_array(_u32(names.size()))
	var payload := PackedByteArray()
	for name: String in names:
		var bytes: PackedByteArray = files[name]
		var swapped := PackedByteArray()
		for byte in name.to_ascii_buffer():
			swapped.append(((byte << 4) | (byte >> 4)) & 0xff)
		swapped.resize(0x100)
		index.append_array(swapped)
		index.append_array(_u32(offset))
		index.append_array(_u32(bytes.size()))
		index.append_array(_u32(bytes.size()))
		offset += bytes.size()
		payload.append_array(bytes)
	var file := FileAccess.open(path, FileAccess.WRITE)
	file.store_buffer(index + payload)
	file.close()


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

	# --- descriptor del mod: motor base, carpeta de datos y base de cartas ---
	var raw := scratch.path_join("Marik Raw")
	DirAccess.make_dir_recursive_absolute(raw)
	_write_archive(raw.path_join("Data.dat"), {
		"m/file/deck_j.txt": "0\n".to_ascii_buffer(),
		"bin#/card_id.bin": _blob(2230),
		"bin#/card_pack.bin": _blob(2229),
	})
	var raw_entry: Dictionary = mods.entry("Marik The Darkness", raw)
	_check("el motor se detecta por la letra del mazo del rival (j -> Joey)",
			mods.base_of(raw_entry) == "joey", mods.base_of(raw_entry))
	var cards: Dictionary = mods.card_status(raw_entry)
	_check("la base de cartas cruda se mide desde el indice de Data.dat",
			str(cards.get("state", "")) == "ok" and int(cards.get("cards", 0)) == 1115
			and int(cards.get("card_pack_bytes", 0)) == 2229 and bool(cards.get("padded", false)),
			str(cards))
	_check("un mod sin datos convertidos no es jugable",
			not bool(mods.profile(raw_entry).get("playable", true)) and mods.route(raw_entry).is_empty())
	_check("un motor declarado gana sobre la deteccion",
			mods.base_of({"source": raw, "base": "kaiba"}) == "kaiba")
	entries = mods.add_entry([], "Marik The Darkness", raw)
	entries[0]["base"] = "joey"
	entries[0]["data"] = "C:/datos/marik"
	mods.save_entries(entries, config)
	loaded = mods.load_entries(config)
	_check("motor y carpeta de datos sobreviven a guardar y leer",
			str(loaded[0].get("base", "")) == "joey" and str(loaded[0].get("data", "")) == "C:/datos/marik",
			str(loaded))
	# Carpeta convertida: inventory con el juego base y las tablas completas.
	var converted := scratch.path_join("Marik Convertido")
	DirAccess.make_dir_recursive_absolute(converted.path_join("common/bin"))
	var inventory := FileAccess.open(converted.path_join("inventory.json"), FileAccess.WRITE)
	inventory.store_string('{"games": {"joey": {}}}')
	inventory.close()
	for table_name in ["card_id.bin", "card_pack.bin"]:
		var table := FileAccess.open(converted.path_join("common/bin").path_join(table_name), FileAccess.WRITE)
		table.store_buffer(_blob(2230))
		table.close()
	var converted_entry: Dictionary = mods.entry("Marik Convertido", converted)
	_check("el inventario convertido detecta el motor", mods.base_of(converted_entry) == "joey",
			mods.base_of(converted_entry))
	_check("con las tablas completas la base de cartas es usable",
			str(mods.card_status(converted_entry).get("state", "")) == "ok",
			str(mods.card_status(converted_entry)))
	var converted_profile: Dictionary = mods.profile(converted_entry)
	_check("un mod convertido con su motor y sus cartas es jugable",
			bool(converted_profile.get("playable", false)), str(converted_profile))
	var route: Dictionary = mods.route(converted_entry)
	_check("la ruta del duelo usa el motor base y la carpeta del mod",
			str(route.get("game", "")) == "joey" and str(route.get("data_dir", "")) == converted,
			str(route))
	# Entrar cambia la biblioteca; salir la devuelve (el selector no queda en el mod).
	var paths := root.get_node("Paths")
	var library: String = paths.data_dir
	_check("entrar a un mod cambia la carpeta de datos", not mods.enter(converted_entry).is_empty()
			and paths.data_dir == converted, paths.data_dir)
	_check("salir del mod devuelve la biblioteca", mods.leave() and paths.data_dir == library,
			paths.data_dir)
	_check("sin haber entrado, salir no hace nada", not mods.leave())

	# --- mascara ancha de card_pack y tabla corta (variantes de 16 bits) ---
	# El motor lee CARD_Pack.bin como una palabra u16 por carta, sin enmascarar; si el
	# archivo termina en el byte bajo de la ultima, el byte que falta vale 0.
	var tables_dir := scratch.path_join("Tablas")
	DirAccess.make_dir_recursive_absolute(tables_dir.path_join("common/bin"))
	_write_u16(tables_dir.path_join("common/bin/card_id.bin"), [0x111, 0x222, 0x333])
	_write_u16(tables_dir.path_join("common/bin/card_intid.bin"), [0, 1])
	_write_u32(tables_dir.path_join("common/bin/card_prop.bin"), [0, 0x15 << 20])
	var pack_file := FileAccess.open(tables_dir.path_join("common/bin/card_pack.bin"), FileAccess.WRITE)
	pack_file.store_buffer(PackedByteArray([0xf3, 0xff, 0x00, 0x80, 0x07]))
	pack_file.close()
	var tables = load("res://engine/core/card_tables.gd").new()
	_check("las tablas de cartas cargan una carpeta de datos", tables.load_from(tables_dir))
	_check("card_pack corto se completa con 0 y conserva la mascara ancha",
			tables.packs.size() == 3 and tables.packs[0] == 0xfff3 and tables.packs[1] == 0x8000
			and tables.packs[2] == 0x0007, str(tables.packs))
	var short := scratch.path_join("Marik Corto")
	DirAccess.make_dir_recursive_absolute(short)
	_write_archive(short.path_join("Data.dat"), {
		"m/file/deck_j.txt": "0".to_ascii_buffer(),
		"bin#/card_id.bin": _blob(2230),
		"bin#/card_pack.bin": _blob(2228),
	})
	_check("si faltan dos bytes la base de cartas sigue incompleta",
			str(mods.card_status(mods.entry("Marik Corto", short)).get("state", "")) == "pack_short",
			str(mods.card_status(mods.entry("Marik Corto", short))))
	# Base de datos de una variante: la mascara ancha no se trunca y se resuelve con
	# la mascara acumulativa del motor (juego i -> bits 0..i), no con el bit unico.
	var db = load("res://autoload/card_db.gd").new()
	for pack in [0x0007, 0x0008, 0x00f3, 0x8000]:
		db.cards.append({"internal_id": pack, "pack": pack})
	_check("sin variante se mantiene el bit unico por juego",
			db.obtainable_bits("joey") == 4 and db.obtainable_in("joey").size() == 1,
			"%d/%d" % [db.obtainable_bits("joey"), db.obtainable_in("joey").size()])
	db.variant_engine = "joey"
	_check("una variante usa la mascara acumulativa de su motor base",
			db.obtainable_bits("joey") == 7 and db.obtainable_in("joey").size() == 2,
			"%d/%d" % [db.obtainable_bits("joey"), db.obtainable_in("joey").size()])
	_check("la mascara ancha llega entera al filtro", db._filter(0x8000).size() == 1)
	# list_card.txt: el original numera cada entrada; el de Marik no, pero conserva
	# el orden del indice de carta.
	var assets_script = load("res://autoload/assets.gd")
	var original_list := "//\tGenerated by Getallcard.exe\n//\t0000:[0000] Back\ncard_ura.bmp\n\n//\tEarthbound Spirit\n//\t0001:[1504]\nLON055.bmp\n"
	var original_images: Dictionary = assets_script.parse_card_images(original_list)
	_check("list_card original: manda el indice del comentario",
			original_images.get(0) == "card_ura.bmp" and original_images.get(1) == "LON055.bmp",
			str(original_images))
	var mod_list := "//\tGenerated by Getallcard.exe\n//\t\n0000.bmp\n\n//\tEarthbound Spirit\n//\t\n5226.bmp\n\n//\tArmored Starfish\n//\t\n4621.bmp\n"
	var mod_images: Dictionary = assets_script.parse_card_images(mod_list)
	_check("list_card del mod: sin indice, el orden es el indice",
			mod_images.get(0) == "0000.bmp" and mod_images.get(1) == "5226.bmp"
			and mod_images.get(2) == "4621.bmp", str(mod_images))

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
	_check("no se entra a un mod no jugable", not launcher._available(0))
	launcher._choose(0)
	_check("un mod no jugable se explica en vez de entrar",
			launcher._notice.visible and not launcher._leaving)
	launcher._notice.hide()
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
	# Un mod con motor, datos convertidos y cartas se puede elegir; el otro explica su bloqueo.
	launcher._toggle_mods_view()
	launcher._set_mods([raw_entry, converted_entry])
	launcher._toggle_mods_view()
	_check("un mod bloqueado deshabilita su placa y explica el motivo",
			launcher._plates[0].disabled and launcher._plates[0].tooltip_text.contains("Joey")
			and not launcher._plates[0].tooltip_text.contains("card_pack"),
			launcher._plates[0].tooltip_text)
	_check("un mod jugable habilita su placa", not launcher._plates[1].disabled,
			launcher._plates[1].tooltip_text)
	launcher._press_plate(1)
	await process_frame
	_check("con un mod jugable ENTRAR se habilita", not launcher._enter.disabled)
	launcher._toggle_mods_view()
	launcher._set_mods([])
	_check("al quedarse sin mods la vista vuelve a los juegos",
			not launcher._mods_plate.visible and not launcher._mods_view
			and launcher._plates[0].text == game.TITLES["yugi"])
	launcher.queue_free()
	await process_frame

	# --- seccion de mods del dialogo "Importar mas recursos" ---
	# El registro vuelve a su estado conocido: las pruebas del descriptor lo cambiaron.
	mods.save_entries([{"name": "Valido", "source": "C:/valido"}], config)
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

	# --- zip de un mod (Android elige una URI de contenido, no una carpeta) ---
	var zip_path := scratch.path_join("Marik.zip")
	var packer := ZIPPacker.new()
	_check("se puede crear un zip de prueba", packer.open(zip_path) == OK)
	packer.start_file("Marik/inventory.json")
	packer.write_file("{}".to_utf8_buffer())
	packer.close_file()
	packer.start_file("Marik/common/bin/card_id.bin")
	packer.write_file(_blob(4))
	packer.close_file()
	packer.close()
	var storage := scratch.path_join("storage")
	DirAccess.make_dir_recursive_absolute(storage)
	var progress := {}
	var extracted: String = mods.extract_zip(zip_path, "Marik", storage, progress)
	_check("el zip del mod se descomprime en el perfil",
			extracted == storage.path_join("mods").path_join("Marik")
			and FileAccess.file_exists(extracted.path_join("inventory.json")), extracted)
	_check("la importación informa el avance",
			int(progress.get("total", 0)) > 0 and int(progress.get("done", -1)) == int(progress.get("total", -2)),
			str(progress))
	_check("la carpeta raiz del zip se descarta",
			FileAccess.file_exists(extracted.path_join("common/bin/card_id.bin")))
	_check("un zip ilegible no inventa una carpeta",
			mods.extract_zip(scratch.path_join("no-existe.zip"), "X", storage) == "")
	# Un nivel extra dentro del zip: el registro debe apuntar a la carpeta con los datos.
	var nested_zip := scratch.path_join("Extra.zip")
	var nested_packer := ZIPPacker.new()
	nested_packer.open(nested_zip)
	nested_packer.start_file("Extra/Marik/inventory.json")
	nested_packer.write_file("{}".to_utf8_buffer())
	nested_packer.close_file()
	nested_packer.close()
	var nested_out: String = mods.extract_zip(nested_zip, "Extra", storage)
	_check("un nivel extra del zip se recupera",
			nested_out == storage.path_join("mods").path_join("Extra").path_join("Marik")
			and FileAccess.file_exists(nested_out.path_join("inventory.json")), nested_out)

	# --- mod como PCK: raiz virtual en el registro y copia al perfil ---
	# Restos de una corrida anterior (un PCK montado queda bloqueado hasta salir).
	var pck_dir := scratch.path_join("pck")
	_remove_tree(pck_dir)
	var pck_folder := pck_dir.path_join("marik")
	DirAccess.make_dir_recursive_absolute(pck_folder)
	var pck_inventory := FileAccess.open(pck_folder.path_join("inventory.json"), FileAccess.WRITE)
	pck_inventory.store_string('{"games": {"joey": {}}}')
	pck_inventory.close()
	var pck_path := pck_dir.path_join("Marik.pck")
	var pack_script = load("res://core/mod_pack.gd")
	var pck_error: String = pack_script.build(pck_folder, pck_path, "res://mods/marik", {})
	_check("el PCK de prueba se construye", pck_error == "" and FileAccess.file_exists(pck_path), pck_error)
	var pck_entry: Dictionary = mods.entry("Marik PCK", pck_path, "", "", "res://mods/marik")
	mods.save_entries([pck_entry], config)
	var pck_loaded: Array = mods.load_entries(config)
	_check("la raiz del PCK sobrevive a guardar y leer",
			pck_loaded.size() == 1 and str(pck_loaded[0].get("root", "")) == "res://mods/marik",
			str(pck_loaded))
	_check("la placa de un PCK no muestra la extension", mods.folder_name("x/Marik.pck") == "Marik",
			mods.folder_name("x/Marik.pck"))
	_check("la carpeta de datos de un PCK es su raiz virtual",
			mods.data_dir(pck_entry) == "res://mods/marik", mods.data_dir(pck_entry))
	_check("el perfil del mod PCK expone su raiz",
			str(mods.profile(pck_entry).get("root", "")) == "res://mods/marik",
			str(mods.profile(pck_entry)))
	var installed: Dictionary = mods.install_pack(pck_path, "Marik The Darkness", storage)
	var installed_target := storage.path_join("mods").path_join("marik-the-darkness.pck")
	_check("el PCK se copia al perfil con un nombre seguro",
			bool(installed.get("ok", false)) and str(installed.get("target", "")) == installed_target
			and FileAccess.file_exists(installed_target), str(installed))
	_check("la raiz del PCK copiado se informa", str(installed.get("root", "")) == "res://mods/marik",
			str(installed))
	_check("una raiz ya registrada no se repite",
			mods.root_in_use([pck_entry], "res://mods/marik")
			and not mods.root_in_use([pck_entry], "res://mods/otro"))
	# Montar dos veces el mismo origen no vuelve a cargar el paquete.
	_check("el PCK se monta una sola vez", mods.mount(pck_entry) and mods.mount(pck_entry))
	_check("tras montar se resuelven los archivos del mod",
			FileAccess.file_exists("res://mods/marik/inventory.json"))

	DirAccess.remove_absolute(config)
	_remove_tree(scratch)
	print("OK (mods tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)

