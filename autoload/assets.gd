extends Node
## Acceso a data/ (fuera de res://, porque los assets de Konami no van en el proyecto).
## - Busqueda sin distinguir mayusculas: los scripts dicen "TITLE1.bmp" y el archivo es
##   "title1.png"; en Android el sistema de archivos si distingue.
## - ".bmp"/".yga" se resuelven al ".png" convertido.
## - "?" es la letra de idioma; si el recurso no existe en ese idioma se usa el ingles.

const LANG_FALLBACK := "e"
const LANGUAGES := {"s": "Español", "e": "English", "g": "Deutsch", "f": "Français", "i": "Italiano", "j": "日本語", "p": "Português"}
# No hay recursos en portugues en los originales: el texto del juego sigue en ingles.
const TEXT_LANGUAGES := {"s": "spa", "e": "eng", "g": "ger", "f": "fra", "i": "ita", "j": "jpn", "p": "por"}
# Rotulos propios del selector; traducciones del port, no recursos del original.
const PORT_LABELS := {
	"s": ["ELIGE JUEGO", "CONFIGURACIÓN", "Música", "Silenciar", "Idioma"],
	"e": ["CHOOSE GAME", "SETTINGS", "Music", "Mute", "Language"],
	"g": ["SPIEL WÄHLEN", "EINSTELLUNGEN", "Musik", "Stumm", "Sprache"],
	"f": ["CHOISIR UN JEU", "PARAMÈTRES", "Musique", "Muet", "Langue"],
	"i": ["SCEGLI GIOCO", "IMPOSTAZIONI", "Musica", "Silenzia", "Lingua"],
	"j": ["ゲームを選択", "設定", "音楽", "ミュート", "言語"],
	"p": ["ESCOLHA O JOGO", "CONFIGURAÇÕES", "Música", "Silenciar", "Idioma"],
}

func port_label(index: int) -> String:
	return str(PORT_LABELS.get(lang, PORT_LABELS[LANG_FALLBACK])[index])


var lang := "s"
var _index := {}        # ruta relativa en minusculas -> ruta absoluta
## Con un mod activo, la biblioteca base de la que se completan los recursos que faltan.
var fallback_dir := ""
var _fallback := {}
var _fallback_root := ""
## Biblioteca de un mod previsualizado en el selector: manda sobre la base, para que el
## fondo y la musica del mod se vean sin entrar a jugarlo.
var preview_dir := ""
var _preview := {}
var _textures := {}     # ruta absoluta -> Texture2D
var _layouts := {}      # ruta absoluta -> Layout
var _missing := {}      # Un aviso por recurso ausente, aunque se solicite cada fotograma.
var _voice_packs := {}
var _card_images := {}  # indice de carta -> nombre del arte (list_card.txt)


func _ready() -> void:
	reindex()


func reindex() -> void:
	_index.clear()
	_textures.clear()
	_layouts.clear()
	_missing.clear()
	_card_images.clear()
	var index_file := Paths.cmdline_value("asset-index")
	if index_file != "" and FileAccess.file_exists(index_file):
		var cached: Variant = JSON.parse_string(FileAccess.get_file_as_string(index_file))
		if cached is Dictionary:
			var root_a := str(cached.get("root", "")).replace("\\", "/").rstrip("/")
			var root_b := Paths.data_dir.replace("\\", "/").rstrip("/")
			if root_a == root_b and cached.get("files") is Dictionary:
				_index = cached["files"]
	if _index.is_empty() and DirAccess.dir_exists_absolute(Paths.data_dir):
		_scan(Paths.data_dir, "")
	# Con un mod activo, lo que el mod no trae se toma de la biblioteca base (su arte).
	_fallback.clear()
	_fallback_root = ""
	if fallback_dir != "" and DirAccess.dir_exists_absolute(fallback_dir):
		_fallback_root = fallback_dir
		_scan_into(fallback_dir, "", _fallback)
	# Un mod elegido en el selector se previsualiza: sus archivos mandan sobre la base.
	_preview.clear()
	if preview_dir != "" and DirAccess.dir_exists_absolute(preview_dir):
		_scan_into(preview_dir, "", _preview)
	_voice_packs.clear()
	var voices: Variant = read_json("voice_manifest.json")
	if voices is Dictionary:
		_voice_packs = voices.get("games", {})


func voice_language(game: String) -> String:
	var pack: Dictionary = _voice_packs.get(game, {})
	var available: Array = pack.get("languages", [])
	if available.has(lang):
		return lang
	return str(pack.get("default", ""))


## Preferencia del port; los originales se instalaban con un idioma fijo.
func set_language(value: String) -> bool:
	if not LANGUAGES.has(value):
		return false
	lang = value
	return true


## Texto corto en el idioma activo: español, inglés o japonés (el resto usa inglés).
func pick(es: String, en: String, ja: String) -> String:
	match lang:
		"s": return es
		"j": return ja
	return en


func system_language(locale: String = OS.get_locale_language()) -> String:
	return {"es": "s", "en": "e", "de": "g", "fr": "f", "it": "i", "ja": "j", "pt": "p"}.get(locale.replace("-", "_").get_slice("_", 0).to_lower(), "e")


func preferred_language() -> String:
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	var value := str(config.get_value("preferences", "language", SaveData.data.get("settings", {}).get("language", system_language())))
	return value if LANGUAGES.has(value) else system_language()


func remember_language(value: String) -> void:
	if not set_language(value):
		return
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	config.set_value("preferences", "language", value)
	config.save(Paths.settings_path())
	if Paths.has_data():
		SaveData.data.get_or_add("settings", {})["language"] = value
		SaveData.save()


func text_language() -> String:
	return TEXT_LANGUAGES.get(lang, "spa")


func dialog_texts() -> Variant:
	var texts: Variant = read_json("common/db/dlg_%s.json" % text_language())
	return texts if texts != null else read_json("common/db/dlg_eng.json")


## Ruta absoluta de un recurso, o "" si no existe.
func resolve(rel_path: String) -> String:
	var rel := rel_path.replace("\\", "/").to_lower()
	var parts := rel.split("/")
	if parts.size() == 4 and parts[1] == "voice" and parts[2] in ["stream", "internal"]:
		var voice := _resolve_voice(parts)
		if voice != "":
			return voice
	for ext in [".bmp", ".yga"]:
		if rel.ends_with(ext):
			rel = rel.trim_suffix(ext) + ".png"
	return _resolve_language(rel) if rel.contains("?") else _lookup(rel)


## Voz localizada (juego/voz/{stream,internal}/archivo): el idioma activo, el del paquete y el
## ingles; despues, los demas idiomas del paquete.
func _resolve_voice(parts: PackedStringArray) -> String:
	var pack: Dictionary = _voice_packs.get(parts[0], {})
	var choices: Array = [lang, pack.get("default", ""), "e"]
	choices.append_array(pack.get("languages", []))
	for language in choices:
		var voice := _lookup("%s/voice/%s/%s/%s" % [parts[0], language, parts[2], parts[3]])
		if voice != "":
			return voice
	return ""


## "?" es la letra de idioma: en portugues, sin traduccion, el arte en espanol es lo mas
## cercano; si tampoco existe se usa el ingles.
func _resolve_language(rel: String) -> String:
	var found: String = _lookup(rel.replace("?", lang))
	if found == "" and lang == "p":
		# No existe una edicion en portugues: el arte en espanol es lo mas cercano.
		found = _lookup(rel.replace("?", "s"))
	if found == "":
		found = _lookup(rel.replace("?", LANG_FALLBACK))
	return found


func _lookup(rel: String) -> String:
	# El mod previsualizado en el selector manda sobre la biblioteca base.
	var path := ""
	if not _preview.is_empty():
		path = _lookup_in(_preview, rel)
	if path == "":
		path = _lookup_in(_index, rel)
	if path == "" and not _fallback.is_empty():
		path = _lookup_in(_fallback, rel)
	return path


func _lookup_in(index: Dictionary, rel: String) -> String:
	var path: String = index.get(rel, "")
	# La copia optimizada conserva los nombres WAV en scripts y tablas nativas.
	if path == "" and rel.ends_with(".wav"):
		path = index.get(rel.trim_suffix(".wav") + ".ogg", "")
	if path == "" and rel.ends_with(".png"):
		path = index.get(rel.trim_suffix(".png") + ".webp", "")
	return path


func exists(rel_path: String) -> bool:
	return resolve(rel_path) != ""


func texture(rel_path: String) -> Texture2D:
	var path := resolve(rel_path)
	if path == "":
		if not _missing.has(rel_path):
			_missing[rel_path] = true
			push_warning("Recurso no encontrado: %s" % rel_path)
		return null
	if not _textures.has(path):
		var image := Image.load_from_file(path)
		if image == null:
			push_error("No se pudo cargar %s" % path)
			return null
		# Detecta en C++ si el recurso usa color clave binario (alfa 0/255) para aplicar
		# reconstrucción vectorial de bordes solo donde corresponde (nunca en alfa suave 8-bit).
		var is_keyed := image.detect_alpha() == Image.ALPHA_BIT
		# Equivale a la opcion de importacion fix_alpha_border: evita que el color clave que
		# queda bajo los pixeles transparentes "sangre" al escalar con filtrado.
		image.fix_alpha_edges()
		var tex := ImageTexture.create_from_image(image)
		if is_keyed:
			tex.set_meta("keyed_alpha", true)
		_textures[path] = tex
	return _textures[path]


func layout(rel_txt_path: String) -> Layout:
	var rel := rel_txt_path.trim_suffix(".txt") + ".layout.json"
	var path := resolve(rel)
	if path == "":
		push_error("Script de maquetacion no encontrado: %s" % rel_txt_path)
		return Layout.new()
	if not _layouts.has(path):
		_layouts[path] = Layout.from_json(FileAccess.get_file_as_string(path), rel_txt_path)
	return _layouts[path]


func read_json(rel_path: String) -> Variant:
	var path := resolve(rel_path)
	if path == "":
		return null
	return JSON.parse_string(FileAccess.get_file_as_string(path))


## Arte de cada carta desde card/list_card.txt (indice de carta -> nombre del
## archivo, como se guarda en cards.json). Vacio si el juego no trae la lista.
func card_images() -> Dictionary:
	if not _card_images.is_empty():
		return _card_images
	var path := resolve("card/list_card.txt")
	if path != "":
		_card_images = parse_card_images(FileAccess.get_file_as_string(path))
	return _card_images


## Dos formatos de list_card.txt:
## - original: "//\t0001:[1504] Earthbound Spirit" y el archivo de arte en la linea
##   siguiente; el indice del comentario manda;
## - mod (Marik): "//\tEarthbound Spirit" y "//\t" sin indice; las entradas van en
##   orden de indice de carta, asi que la posicion es el indice (la 0 es la centinela).
static func parse_card_images(text: String) -> Dictionary:
	var out := {}
	var pattern := RegEx.create_from_string("^(\\d+):\\[")
	var next_index := 0
	var pending := -1
	for line: String in text.split("\n"):
		var value := line.strip_edges()
		if value.begins_with("//"):
			var found := pattern.search(value)
			if found != null:
				pending = int(found.get_string(1))
			continue
		if value == "":
			continue
		var index := pending if pending >= 0 else next_index
		out[index] = value
		pending = -1
		next_index = index + 1
	return out


func _scan(abs_dir: String, rel_dir: String) -> void:
	_scan_into(abs_dir, rel_dir, _index)


## Recorre una carpeta y anota sus archivos en el indice indicado.
func _scan_into(abs_dir: String, rel_dir: String, target: Dictionary) -> void:
	var dir := DirAccess.open(abs_dir)
	if dir == null:
		return
	dir.list_dir_begin()
	var name := dir.get_next()
	while name != "":
		var abs_path := abs_dir.path_join(name)
		var rel := name if rel_dir == "" else rel_dir + "/" + name
		if dir.current_is_dir():
			_scan_into(abs_path, rel, target)
		else:
			target[rel.to_lower()] = abs_path
		name = dir.get_next()
