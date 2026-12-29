extends SceneTree
## Pruebas sin interfaz de los anuncios del hub (autoload/community.gd): contrato de
## Firebase, filtro por app/estado/descartados, idioma y identidad de instalación.
## Uso: godot --headless --path . --script res://tests/announcements_test.gd

var _fails := 0
## Se resuelve en tiempo de ejecución: los autoloads aún no existen al compilar el test.
var _hub: Variant


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _ids(items: Array) -> Array:
	var out := []
	for item: Dictionary in items:
		out.append(str(item.get("id", "")))
	return out


func _by_id(items: Array, id: String) -> Dictionary:
	for item: Dictionary in items:
		if str(item.get("id", "")) == id:
			return item
	return {}


func _run() -> void:
	await process_frame
	_hub = root.get_node("Community")

	# --- contrato de announcements/{id} ---
	var raw := {
		"a1": {"title": "Hola", "body": "Uno", "targetApp": "POC", "active": true, "createdAt": 10},
		"a2": {"title": "Viejo", "body": "Dos", "targetApp": "ALL", "active": false, "createdAt": 20},
		"a3": {"title": "Otro", "body": "Tres", "targetApp": "PLT", "active": true, "createdAt": 30},
		"a4": {"title": "All", "body": "Cuatro", "targetApp": "PLT, POC", "active": true, "createdAt": 40,
				"titleI18n": {"es": "Título ES"}, "bodyI18n": {"es": "Cuerpo ES"}},
		"a5": "invalido",
		"a6": {"title": "   ", "body": "", "targetApp": "POC", "active": true},
	}
	var items: Array = _hub.parse_announcements(raw)
	_check("parse: valida solo las entradas del contrato", items.size() == 4, str(_ids(items)))
	_check("parse: conserva el id de la clave", _by_id(items, "a1").get("title") == "Hola")
	_check("parse: descarta titulos vacios y valores no diccionario", not _ids(items).has("a5") and not _ids(items).has("a6"))
	_check("parse: datos invalidos no rompen", _hub.parse_announcements(null).is_empty() and _hub.parse_announcements([]).is_empty())

	# --- targetApp separado por comas ---
	_check("target: ALL alcanza a todas las apps", _hub.targets_app("ALL"))
	_check("target: la app propia coincide", _hub.targets_app("POC"))
	_check("target: lista con espacios", _hub.targets_app("PLT, POC"))
	_check("target: otra app no coincide", not _hub.targets_app("PLT"))
	_check("target: vacio no coincide", not _hub.targets_app(""))
	_check("target: la app se compara con la propia", not _hub.targets_app("BT"))

	# --- filtro: activos, de la app y no descartados, del mas nuevo al mas viejo ---
	var pending: Array = _hub.filter_announcements(items, [])
	_check("filtro: descarta inactivos", not _ids(pending).has("a2"))
	_check("filtro: descarta los de otra app", not _ids(pending).has("a3"))
	_check("filtro: ordena del mas nuevo al mas viejo", _ids(pending) == ["a4", "a1"], str(_ids(pending)))
	var dismissed: Array = _hub.filter_announcements(items, ["a4"])
	_check("filtro: descarta los ya vistos", _ids(dismissed) == ["a1"], str(_ids(dismissed)))

	# --- texto localizado con caida al texto base ---
	var a4: Dictionary = _by_id(items, "a4")
	_check("i18n: usa el idioma pedido", _hub.localized(a4, "es").get("title") == "Título ES")
	_check("i18n: usa el cuerpo traducido", _hub.localized(a4, "es").get("body") == "Cuerpo ES")
	_check("i18n: cae al texto base", _hub.localized(a4, "ja").get("title") == "All")
	_check("i18n: sin mapa usa el base", _hub.localized(_by_id(items, "a1"), "es").get("title") == "Hola")
	_check("i18n: traduccion vacia cae al base",
			_hub.localized({"title": "Base", "body": "B", "titleI18n": {"es": ""}}, "es").get("title") == "Base")

	# --- idioma del port (una letra) al contrato ISO del hub ---
	_check("idioma: mapa del port al contrato",
			_hub.lang_code("s") == "es" and _hub.lang_code("e") == "en" and _hub.lang_code("j") == "ja"
			and _hub.lang_code("p") == "pt")
	_check("idioma: desconocido usa ingles", _hub.lang_code("x") == "en")

	# --- set de descartados persistido en la ConfigFile ---
	_check("descartados: normaliza el arreglo", _hub.normalize_dismissed(["a", "", "a", 3, "b"]) == ["a", "b"])
	_check("descartados: acepta PackedStringArray", _hub.normalize_dismissed(PackedStringArray(["x", "y"])) == ["x", "y"])
	_check("descartados: valor invalido queda vacio", _hub.normalize_dismissed(null).is_empty())

	# --- identidad de instalacion: UUID v4 generado en GDScript ---
	var uuid: String = _hub.new_uuid()
	var regex := RegEx.create_from_string("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
	_check("uuid: formato v4", regex.search(uuid) != null, uuid)
	_check("uuid: distinto cada vez", _hub.new_uuid() != uuid)

	# --- URL del hub ---
	_check("hub: url del contrato", _hub.hub_url("announcements.json") == _hub.HUB_BASE + "/announcements.json")

	# --- ventana de anuncios: muestra uno, avanza y descarta una sola vez ---
	var dialog: AcceptDialog = load("res://ui/launcher/announcements_dialog.gd").new()
	root.add_child(dialog)
	await process_frame
	var seen := []
	dialog.dismissed.connect(func(id: String) -> void: seen.append(id))
	dialog.show_announcement({"id": "a4", "title": "All", "body": "Cuatro"}, true)
	_check("ventana: muestra el titulo del anuncio", dialog._title.text == "All")
	_check("ventana: muestra el cuerpo del anuncio", dialog._body.get_parsed_text() == "Cuatro")
	_check("ventana: hay boton para cerrar", dialog.get_ok_button().text != "")
	dialog.confirmed.emit()
	_check("ventana: cerrar descarta el anuncio", seen == ["a4"], str(seen))
	dialog.confirmed.emit()
	_check("ventana: no descarta dos veces", seen == ["a4"], str(seen))
	dialog.queue_free()

	print("OK (announcements)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
