extends SceneTree
## Validación de catálogos de CardTranslations por idioma (español y portugués).
## Usa catálogos sintéticos: no requiere los archivos reales de translations/.
## Uso: godot --headless --path . --script res://tests/card_translations_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


## Catálogo sintético: solo importa lo que valida parse_catalog.
func _catalog(locale: String) -> Dictionary:
	return {"format": 1, "locale": locale, "cards": {"1": {"cid": 2}}}


func _run() -> void:
	await process_frame
	# Se resuelve en tiempo de ejecución: los autoloads aún no existen al compilar el test.
	var translations: Variant = root.get_node("CardTranslations")
	# El español sigue aceptando su catálogo y rechazando otro idioma.
	_check("español acepta el catálogo spa", not translations.parse_catalog(_catalog("spa"), "spa").is_empty())
	_check("español rechaza el catálogo por", translations.parse_catalog(_catalog("por"), "spa").is_empty())
	# El portugués solo se acepta si el catálogo declara "por".
	_check("portugués acepta el catálogo por", not translations.parse_catalog(_catalog("por"), "por").is_empty())
	_check("portugués rechaza el catálogo spa", translations.parse_catalog(_catalog("spa"), "por").is_empty())
	# Un idioma sin entrada en la tabla se rechaza.
	_check("idioma desconocido se rechaza", translations.parse_catalog(_catalog("eng"), "eng").is_empty())
	print("OK (card translations)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
