extends SceneTree
## Validación de catálogos de CardTranslations por idioma (español, portugués y japonés), de
## las URLs y cachés del paquete descargable y de las entidades del HTML oficial.
## Usa catálogos sintéticos: no requiere los archivos reales de translations/ ni red.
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
	# El japonés solo se acepta si el catálogo declara "jpn".
	_check("japonés acepta el catálogo jpn", not translations.parse_catalog(_catalog("jpn"), "jpn").is_empty())
	_check("japonés rechaza el catálogo spa", translations.parse_catalog(_catalog("spa"), "jpn").is_empty())
	_check("japonés rechaza el catálogo por", translations.parse_catalog(_catalog("por"), "jpn").is_empty())
	_check("español rechaza el catálogo jpn", translations.parse_catalog(_catalog("jpn"), "spa").is_empty())
	# Un idioma sin entrada en la tabla se rechaza.
	_check("idioma desconocido se rechaza", translations.parse_catalog(_catalog("eng"), "eng").is_empty())
	# La URL de origen valida contra la pagina oficial del idioma del catalogo.
	var manifest := {"1": {"cid": 2, "password": "", "english_name": "", "legacy_description_sha256": "", "review_description": true}}
	translations._catalogs = {"spa": manifest, "por": manifest, "jpn": manifest}
	translations._bulk_sources = {}
	var entry := {
		"cid": 2, "password": "", "english_name": "", "legacy_description_sha256": "",
		"name": "Carta", "description": "Texto", "description_verified": true,
		"source_url": translations.source_url(2, "pt"),
		"english_source_url": translations.source_url(2, "en"),
	}
	_check("portugués acepta la URL de origen portuguesa", translations._valid_entry("por", "1", entry))
	entry["source_url"] = translations.source_url(2, "es")
	_check("portugués rechaza la URL de origen española", not translations._valid_entry("por", "1", entry))
	_check("español sigue aceptando la URL española", translations._valid_entry("spa", "1", entry))
	entry["source_url"] = translations.source_url(2, "ja")
	_check("japonés acepta la URL de origen japonesa", translations._valid_entry("jpn", "1", entry))
	entry["source_url"] = translations.source_url(2, "es")
	_check("japonés rechaza la URL de origen española", not translations._valid_entry("jpn", "1", entry))
	# La errata oficial del japones solo se acepta si el catalogo la marca y la entrada
	# declara que no se verifico contra el ingles.
	var errata_manifest := {"1": {"cid": 2, "password": "", "english_name": "", "legacy_description_sha256": "", "review_description": true, "errata_description": true}}
	translations._catalogs = {"spa": manifest, "por": manifest, "jpn": errata_manifest}
	var errata := {
		"cid": 2, "password": "", "english_name": "", "legacy_description_sha256": "",
		"name": "Carta", "description": "Texto vigente", "description_verified": false,
		"errata_description": true,
		"source_url": translations.source_url(2, "ja"),
		"english_source_url": translations.source_url(2, "en"),
	}
	_check("japonés acepta la errata marcada", translations._valid_entry("jpn", "1", errata))
	errata["description_verified"] = true
	_check("la errata no finge estar verificada", not translations._valid_entry("jpn", "1", errata))
	errata["description_verified"] = false
	errata["english_source_url"] = ""
	_check("la errata exige la fuente inglesa", not translations._valid_entry("jpn", "1", errata))
	errata["english_source_url"] = translations.source_url(2, "en")
	errata["source_url"] = translations.source_url(2, "es")
	_check("español no hereda la marca japonesa", not translations._valid_entry("spa", "1", errata))
	errata["source_url"] = translations.source_url(2, "ja")
	errata["errata_description"] = false
	_check("sin marca en la entrada la errata se rechaza", not translations._valid_entry("jpn", "1", errata))
	errata["errata_description"] = true
	translations._catalogs = {"spa": manifest, "por": manifest, "jpn": manifest}
	_check("sin marca en el catálogo la errata se rechaza", not translations._valid_entry("jpn", "1", errata))
	errata["description"] = ""
	translations._catalogs = {"spa": manifest, "por": manifest, "jpn": errata_manifest}
	_check("la marca de errata sin texto se rechaza", not translations._valid_entry("jpn", "1", errata))
	# El paquete descargable sigue al idioma de texto: URL y caché por locale.
	_check("portugués descarga con request_locale=pt", translations.source_url(4007, "pt").ends_with("request_locale=pt"))
	_check("español sigue con request_locale=es", translations.source_url(4007, "es").ends_with("request_locale=es"))
	_check("japonés descarga con request_locale=ja", translations.source_url(4007, "ja").ends_with("request_locale=ja"))
	_check("el paquete portugués guarda cards-por.json", translations.cache_path("por").ends_with("cards-por.json"))
	_check("el paquete español guarda cards-spa.json", translations.cache_path("spa").ends_with("cards-spa.json"))
	_check("el paquete japonés guarda cards-jpn.json", translations.cache_path("jpn").ends_with("cards-jpn.json"))
	_check("un idioma sin catálogo usa el paquete español", translations.pack_language("eng") == "spa")
	_check("el portugués usa su propio paquete", translations.pack_language("por") == "por")
	_check("el japonés usa su propio paquete", translations.pack_language("jpn") == "jpn")
	# Las cadenas de estado del español no cambian; el portugués usa el mismo formato.
	var previous := [translations.status, translations.completed, translations.description_count, translations.total]
	translations.status = "idle"
	translations.completed = 0
	translations.description_count = 0
	translations.total = 0
	_check("estado español sin cambios", translations.status_text(true, "spa") == "Español · fuentes comunitarias (0/0).")
	_check("estado portugués en español", translations.status_text(true, "por") == "Portugués · fuentes comunitarias (0/0).")
	_check("estado portugués en inglés", translations.status_text(false, "por") == "Portuguese · community sources (0/0).")
	_check("estado japonés en español", translations.status_text(true, "jpn") == "Japonés · fuentes comunitarias (0/0).")
	_check("estado japonés en inglés", translations.status_text(false, "jpn") == "Japanese · community sources (0/0).")
	translations.status = previous[0]
	translations.completed = previous[1]
	translations.description_count = previous[2]
	translations.total = previous[3]
	# Decodificación de entidades del HTML oficial: portugués y español.
	var portuguese_html := "<h1 id=\"cardname\">Drag&atilde;o <span>Blue-Eyes White Dragon</span></h1>" \
		+ "<div class=\"item_box_text\"><div class=\"text_linebreak\">n&atilde;o &eacute; poss&iacute;vel: &atilde; &otilde; &ccedil; &ecirc; &ocirc; &aacute; &iacute; &uacute; &oacute; &agrave; &acirc;</div></div>"
	var portuguese: Dictionary = translations.parse_official_html(portuguese_html)
	_check("portugués decodifica el nombre", str(portuguese.get("name", "")) == "Dragão")
	_check("portugués decodifica la descripción", str(portuguese.get("description", "")) == "não é possível: ã õ ç ê ô á í ú ó à â")
	var spanish_html := "<h1 id=\"cardname\">Drag&oacute;n <span>Blue-Eyes White Dragon</span></h1>" \
		+ "<div class=\"item_box_text\"><div class=\"text_linebreak\">&iquest;A&ntilde;o? &iexcl;S&iacute;! &aacute; &eacute; &iacute; &oacute; &uacute; &ntilde;</div></div>"
	var spanish: Dictionary = translations.parse_official_html(spanish_html)
	_check("español decodifica el nombre", str(spanish.get("name", "")) == "Dragón")
	_check("español decodifica la descripción", str(spanish.get("description", "")) == "¿Año? ¡Sí! á é í ó ú ñ")
	# Japones: el sitio marca la cabecera con class y pone la lectura en un span ruby.
	var japanese_html := "<div class=\"cardname\"><div><h1>" \
		+ "<span class=\"ruby\">あおめのしろりゅう</span>青眼の白龍</h1></div></div>" \
		+ "<div class=\"item_box_text\"><div class=\"text_title\">カードテキスト</div>" \
		+ "<div class=\"text_linebreak\">高い攻撃力を誇る伝説のドラゴン。<br>どんな相手でも粉砕する。</div></div>"
	var japanese: Dictionary = translations.parse_official_html(japanese_html)
	_check("japonés toma el nombre del h1", str(japanese.get("name", "")) == "青眼の白龍")
	_check("japonés descarta la lectura ruby", not str(japanese.get("name", "")).contains("あおめ"))
	_check("japonés decodifica la descripción",
			str(japanese.get("description", "")) == "高い攻撃力を誇る伝説のドラゴン。\nどんな相手でも粉砕する。")
	print("OK (card translations)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
