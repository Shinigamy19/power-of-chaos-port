extends Control
## Port Godot de Power of Chaos: selección de juego con el arte original y el
## mismo diseño que el port de Android (GameSelectActivity): fondo del juego
## seleccionado + logo, columna centrada con sombra, herramientas arriba a la
## derecha y esquina abajo a la izquierda. Después, Modo Tutorial del elegido.
##
## El content pack es el mismo árbol extraído del original que usan los otros
## ports (`assets/<juego>/...`); por defecto se lee el del port web vecino y se
## puede cambiar con la constante ASSETS_ROOT o la variable de entorno
## POC_ASSETS_ROOT.

const ASSETS_ROOT_DEFAULT := "../power-of-chaos-web/assets"
const TOOLS_DIR_DEFAULT := "../power-of-chaos-android/tools"
const TutorialScript := preload("res://scripts/tutorial.gd")
const ImporterScript := preload("res://scripts/importer.gd")
const InfoScript := preload("res://scripts/info_dialog.gd")

const GAME_KEYS := ["yugi", "kaiba", "joey"]
const GAME_NAMES := ["Yugi the Destiny", "Kaiba the Revenge", "Joey the Passion"]
const GOLD := Color("#d4af37")

## Tema por juego, igual que GameTheme.of de Android: acento, borde y placa.
const THEMES := [
	{"accent": "#ffe27a", "edge": "#d4af37", "top": "#603812"}, # yugi
	{"accent": "#9af2ff", "edge": "#3fb8d8", "top": "#124060"}, # kaiba
	{"accent": "#ffc060", "edge": "#e0662a", "top": "#672416"}, # joey
]
const TEXT_ON_LIT := Color("#1a1004")
const GREY := Color("#77705e")

var _assets_root := ASSETS_ROOT_DEFAULT
var _selected := -1 # ninguno elegido al inicio (Android: selected == null)
var _lang_index := 0
var _screen := "select" # select | menu | play
var _player: TutorialScript.TutorialPlayer = null
var _timer := 0.0
var _importer := ImporterScript.new()
var _info: AcceptDialog
var _cloud_dialog: AcceptDialog
var _import_game := 0
var _python_edit: LineEdit = null

var _bg: TextureRect
var _logo: TextureRect
var _column: VBoxContainer
var _menu_box: VBoxContainer
var _tools: HBoxContainer
var _corner: HBoxContainer
var _title: Label
var _text: Label
var _text_panel: PanelContainer
var _bust: TextureRect
var _continue_btn: Button
var _back_btn: Button
var _sound_btn: Button
var _bg_cache := {}

func _ready() -> void:
	if OS.get_environment("POC_ASSETS_ROOT") != "":
		_assets_root = OS.get_environment("POC_ASSETS_ROOT")
	_importer.finished.connect(_on_import_finished)
	_info = InfoScript.new()
	add_child(_info)
	_cloud_dialog = preload("res://scripts/cloud_dialog.gd").new()
	add_child(_cloud_dialog)
	_build_ui()
	_show_select()

# --- construcción de la interfaz (estructura de GameSelectActivity.render) ---

func _build_ui() -> void:
	_bg = TextureRect.new()
	_bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	_bg.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	# FIT_XY como el ImageView de Android: el arte 800x600 llena la ventana.
	_bg.stretch_mode = TextureRect.STRETCH_SCALE
	add_child(_bg)

	# Logo superpuesto (solo juegos cuyo fondo no lo trae horneado).
	_logo = TextureRect.new()
	_logo.anchor_left = 0.3
	_logo.anchor_right = 0.7
	_logo.anchor_top = 0.0
	_logo.anchor_bottom = 0.4
	_logo.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_logo.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	_logo.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(_logo)

	# Sombra horizontal detrás de la columna (GradientDrawable LEFT_RIGHT).
	var shade_tex := GradientTexture2D.new()
	shade_tex.fill_from = Vector2(0, 0.5)
	shade_tex.fill_to = Vector2(1, 0.5)
	var gradient := Gradient.new()
	gradient.offsets = PackedFloat32Array([0.0, 0.25, 0.75, 1.0])
	gradient.colors = PackedColorArray([
		Color(0, 0, 0, 0), Color(0.08, 0.05, 0.02, 0.55),
		Color(0.08, 0.05, 0.02, 0.55), Color(0, 0, 0, 0),
	])
	shade_tex.gradient = gradient
	var shade := TextureRect.new()
	shade.texture = shade_tex
	shade.anchor_left = 0.2
	shade.anchor_right = 0.8
	shade.anchor_top = 0.4
	shade.anchor_bottom = 0.9
	shade.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	shade.stretch_mode = TextureRect.STRETCH_SCALE
	shade.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(shade)

	# Columna central: en el port Android arranca en y(280) + el padding y(10).
	_column = VBoxContainer.new()
	_column.anchor_left = 0.3
	_column.anchor_right = 0.7
	_column.anchor_top = 290.0 / 600.0
	_column.offset_bottom = 420
	_column.alignment = BoxContainer.ALIGNMENT_BEGIN
	_column.add_theme_constant_override("separation", 10)
	add_child(_column)

	_menu_box = VBoxContainer.new()
	_menu_box.add_theme_constant_override("separation", 10)
	_column.add_child(_menu_box)

	_title = Label.new()
	_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_title.add_theme_font_size_override("font_size", 24)
	_title.add_theme_color_override("font_color", GOLD)
	_title.visible = false
	_column.add_child(_title)

	_bust = TextureRect.new()
	_bust.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_bust.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	_bust.custom_minimum_size = Vector2(0, 180)
	_column.add_child(_bust)

	_text_panel = PanelContainer.new()
	var panel_style := _plate(false)
	panel_style.bg_color = Color(0.05, 0.03, 0.01, 0.78)
	_text_panel.add_theme_stylebox_override("panel", panel_style)
	_text_panel.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_column.add_child(_text_panel)

	_text = Label.new()
	_text.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_text.add_theme_color_override("font_color", Color(1, 1, 1))
	_text_panel.add_child(_text)

	var row := HBoxContainer.new()
	row.alignment = BoxContainer.ALIGNMENT_CENTER
	_column.add_child(row)
	_continue_btn = _plate_button(_t("Continuar", "Continue"), false)
	_continue_btn.pressed.connect(_on_continue)
	row.add_child(_continue_btn)
	_back_btn = _plate_button(_t("Atrás", "Back"), false)
	_back_btn.pressed.connect(_on_back)
	row.add_child(_back_btn)

	# Herramientas arriba a la derecha y esquina abajo a la izquierda: sus
	# botones los arma cada pantalla (ver _show_select).
	_tools = HBoxContainer.new()
	_tools.anchor_left = 1.0
	_tools.anchor_right = 1.0
	_tools.offset_left = -900 # ancho de sobra: la fila se alinea a la derecha
	_tools.offset_top = 10
	_tools.offset_right = -10
	_tools.alignment = BoxContainer.ALIGNMENT_END
	add_child(_tools)

	_corner = HBoxContainer.new()
	_corner.anchor_top = 1.0
	_corner.anchor_bottom = 1.0
	_corner.anchor_right = 1.0
	_corner.offset_top = -46
	_corner.offset_bottom = -10
	_corner.offset_left = 10
	_corner.alignment = BoxContainer.ALIGNMENT_BEGIN
	_corner.add_theme_constant_override("separation", 8)
	add_child(_corner)

# --- placas y botones (titleButton del web / theme.plate de Android) ---

func _plate(lit: bool, enabled := true) -> StyleBoxFlat:
	var theme: Dictionary = THEMES[max(0, _selected)]
	var sb := StyleBoxFlat.new()
	if lit:
		sb.bg_color = Color(theme["accent"])
	elif enabled:
		sb.bg_color = Color(theme["top"]) # placa oscura (el original degrada a más oscuro)
	else:
		sb.bg_color = Color(0.12, 0.1, 0.06, 0.7)
	sb.border_color = Color.WHITE if lit else (Color(theme["edge"]) if enabled else GREY)
	sb.set_border_width_all(2)
	sb.set_corner_radius_all(6)
	sb.content_margin_left = 14
	sb.content_margin_right = 14
	sb.content_margin_top = 4
	sb.content_margin_bottom = 4
	return sb

func _plate_button(label: String, lit: bool, enabled := true, height := 40) -> Button:
	var b := Button.new()
	b.text = label
	b.custom_minimum_size = Vector2(0, height)
	b.add_theme_stylebox_override("normal", _plate(lit, enabled))
	b.add_theme_stylebox_override("hover", _plate(lit, enabled)) # Android no ilumina al pasar el mouse
	b.add_theme_stylebox_override("pressed", _plate(true, enabled))
	b.add_theme_stylebox_override("disabled", _plate(false, false))
	b.add_theme_color_override("font_color", TEXT_ON_LIT if lit else (Color(THEMES[max(0, _selected)]["accent"]) if enabled else GREY))
	b.add_theme_color_override("font_hover_color", TEXT_ON_LIT if lit else Color(THEMES[max(0, _selected)]["accent"]).lightened(0.2))
	b.add_theme_font_size_override("font_size", 17)
	b.disabled = not enabled
	return b

func _background_texture(game: String) -> Texture2D:
	if _bg_cache.has(game):
		return _bg_cache[game]
	var texture: Texture2D = null
	for rel in ["chrome/title_bg.png", "chrome/title.png"]:
		var img := Image.load_from_file("%s/%s/%s" % [_assets_root, game, rel])
		if img != null:
			texture = ImageTexture.create_from_image(img)
			break
	_bg_cache[game] = texture
	return texture

func _logo_texture(game: String) -> Texture2D:
	var img := Image.load_from_file("%s/%s/chrome/title_logo.png" % [_assets_root, game])
	return ImageTexture.create_from_image(img) if img != null else null

func _clear(container: Node) -> void:
	for child in container.get_children():
		# Fuera del árbol YA para que el layout no cuente los viejos este frame;
		# liberación diferida porque se suele llamar desde el pressed de un botón.
		container.remove_child(child)
		child.queue_free()

## Idiomas del original, en su orden de ciclo (SelectStrings.next).
const LANGS := ["es", "en", "fr", "de", "it"]

func _lang() -> String:
	return LANGS[_lang_index]

## Texto por idioma; fr/de/it caen al inglés cuando no hay traducción.
func _t(es: String, en: String, fr := "", de := "", it := "") -> String:
	match _lang():
		"es": return es
		"fr": return fr if fr != "" else en
		"de": return de if de != "" else en
		"it": return it if it != "" else en
	return en

func _show_select() -> void:
	_screen = "select"
	_player = null
	_bust.visible = false
	_text.text = ""
	_title.visible = false
	_continue_btn.visible = false
	_back_btn.visible = false
	_tools.visible = true
	_corner.visible = true
	_clear(_menu_box)
	_clear(_corner)
	_clear(_tools)
	var sync := _plate_button(_t("Sincronizar", "Sync"), false)
	sync.pressed.connect(_open_cloud)
	_corner.add_child(sync)
	var info := _plate_button(_t("Info", "Info"), false)
	info.pressed.connect(_open_info)
	_corner.add_child(info)
	var import := _plate_button(_t("Importar", "Import"), false)
	import.pressed.connect(_show_import)
	_corner.add_child(import)
	var options := _plate_button(_t("Ajustes", "Settings"), false)
	options.pressed.connect(func() -> void: _message(_t("Opciones: todavía no hay ajustes en este port.", "Settings: no options in this port yet.")))
	_tools.add_child(options)
	var lang := _plate_button(_lang().to_upper(), false)
	lang.pressed.connect(_toggle_language)
	_tools.add_child(lang)
	_sound_btn = _plate_button("", false)
	_sound_btn.pressed.connect(_toggle_sound)
	_tools.add_child(_sound_btn)
	for i in GAME_KEYS.size():
		var b := _plate_button(GAME_NAMES[i], _selected == i)
		b.custom_minimum_size = Vector2(0, 44)
		b.pressed.connect(_select_game.bind(i))
		_menu_box.add_child(b)
	var enter := _plate_button(
		_t("ENTRAR", "ENTER", "ENTRER", "EINTRETEN", "ENTRA"),
		false,
		_selected >= 0,
	)
	if _selected < 0:
		enter.text = _t("ELEGÍ UN JUEGO", "CHOOSE A GAME", "CHOISIS UN JEU", "WÄHLE EIN SPIEL", "SCEGLI UN GIOCO")
	enter.custom_minimum_size = Vector2(0, 42)
	enter.pressed.connect(func() -> void: _show_menu(GAME_KEYS[max(0, _selected)]))
	_menu_box.add_child(enter)
	_select_game(_selected)
	_update_sound()

## Pantalla de importación (adaptada de content_setup.gd del reference): estado
## por juego, campo de Python y ejecución real del extractor.
func _show_import(index := -1) -> void:
	if index >= 0:
		_import_game = index
	_screen = "import"
	_player = null
	_bust.visible = false
	_text.text = ""
	_title.visible = true
	_title.text = _t("SUBE TUS RECURSOS", "ADD YOUR RESOURCES")
	_continue_btn.visible = false
	_back_btn.visible = true
	_back_btn.text = _t("Atrás", "Back")
	_tools.visible = false
	_corner.visible = false
	_clear(_menu_box)
	var missing := 0
	for i in GAME_KEYS.size():
		var count := _tutorial_count(GAME_KEYS[i])
		if count == 0:
			missing += 1
		var estado := _t("%d tutoriales" % count, "%d tutorials" % count) if count > 0 else _t("sin pack", "no pack")
		var b := _plate_button("%s - %s" % [GAME_NAMES[i], estado], _import_game == i)
		b.pressed.connect(_show_import.bind(i))
		_menu_box.add_child(b)
	_python_edit = LineEdit.new()
	_python_edit.text = "python"
	_python_edit.placeholder_text = "Python 3.12+"
	_python_edit.alignment = HORIZONTAL_ALIGNMENT_CENTER
	_menu_box.add_child(_python_edit)
	var run := _plate_button(_t("Importar más recursos", "Import more resources"), false)
	run.pressed.connect(_import_resources)
	_menu_box.add_child(run)
	if _text.text == "":
		_message(_t(
			"Elegí un juego y tocá Importar. Faltan %d pack(s)." % missing,
			"Pick a game and press Import. %d pack(s) missing." % missing,
		))

func _message(value: String) -> void:
	_text.text = value
	_text_panel.visible = value != ""

## Importa los recursos del juego seleccionado con el extractor del port Android.
func _import_resources() -> void:
	if _importer.running:
		return
	var install := OS.get_environment("POC_INSTALL_DIR")
	if install == "":
		install = ImporterScript.INSTALL_DEFAULT
	var tools := OS.get_environment("POC_TOOLS_DIR")
	if tools == "":
		tools = TOOLS_DIR_DEFAULT
	var python := _python_edit.text.strip_edges() if is_instance_valid(_python_edit) else "python"
	if python == "":
		python = "python"
	_text.text = _t(
		"Importando %s desde:\n%s" % [GAME_KEYS[_import_game], install],
		"Importing %s from:\n%s" % [GAME_KEYS[_import_game], install],
	)
	if not _importer.run(python, tools, install, _assets_root, GAME_KEYS[_import_game]):
		_message(_t("Ya hay una importación en curso.", "An import is already running."))

func _on_import_finished(exit_code: int, output: String) -> void:
	var tail := output.strip_edges()
	if tail.length() > 600:
		tail = tail.substr(tail.length() - 600)
	var msg := ("OK (%d)\n" % exit_code if exit_code == 0 else "ERROR (%d)\n" % exit_code) + tail
	if exit_code == 0:
		_bg_cache.clear()
	if _screen == "import":
		_show_import()
	_message(msg)

func _toggle_language() -> void:
	_lang_index = (_lang_index + 1) % LANGS.size()
	if _screen == "select":
		_show_select()
	elif _screen == "menu":
		_show_menu(GAME_KEYS[max(0, _selected)])

func _select_game(index: int) -> void:
	if index != _selected:
		_selected = index
		_show_select() # reconstruye con el tema del juego elegido, como render() de Android
		return
	var shown := maxi(0, index)
	_bg.texture = _background_texture(GAME_KEYS[shown])
	_logo.texture = _logo_texture(GAME_KEYS[shown]) if shown == 1 else null # Kaiba no lo trae horneado

func _toggle_sound() -> void:
	var bus := AudioServer.get_bus_index("Master")
	AudioServer.set_bus_mute(bus, not AudioServer.is_bus_mute(bus))
	_update_sound()

func _update_sound() -> void:
	var muted := AudioServer.is_bus_mute(AudioServer.get_bus_index("Master"))
	_sound_btn.text = "Sonido OFF" if muted else "Sonido ON"

func _game_dir(game: String) -> String:
	return "%s/%s/tutorial" % [_assets_root, game]


## Info: panel con pestanas como el de Android (juegos y credito).
func _open_info() -> void:
	var counts := []
	for game in GAME_KEYS:
		counts.append(_tutorial_count(game))
	_info.open(_lang(), _assets_root, counts, Paths.save_dir)


## Sincronizacion: la ventana de Google Drive que ya resuelve el reference.
func _open_cloud() -> void:
	_cloud_dialog.lang = _lang()
	_cloud_dialog.popup_centered()

func _tutorial_count(game: String) -> int:
	var n := 0
	while FileAccess.file_exists("%s/tutorial%d.ydr" % [_game_dir(game), n + 1]):
		n += 1
	return n

func _show_menu(game: String) -> void:
	_screen = "menu"
	_player = null
	_bust.visible = false
	_bust.texture = null
	_text.text = ""
	_title.visible = true
	_title.text = _t("Modo Tutorial", "Tutorial Mode") + " - %s" % game.capitalize()
	_continue_btn.visible = false
	_back_btn.visible = true
	_continue_btn.text = _t("Continuar", "Continue")
	_back_btn.text = _t("Atrás", "Back")
	_tools.visible = false
	_corner.visible = false
	_clear(_menu_box)
	var count := _tutorial_count(game)
	if count == 0:
		var empty := Label.new()
		empty.text = "El content pack no tiene guiones de tutorial para este juego."
		empty.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		_menu_box.add_child(empty)
		return
	for n in range(1, count + 1):
		var b := _plate_button("Tutorial %d" % n, false)
		b.pressed.connect(_start_tutorial.bind(game, n))
		_menu_box.add_child(b)

func _start_tutorial(game: String, n: int) -> void:
	_screen = "play"
	_bust.visible = true
	var dir := _game_dir(game)
	var ydr := FileAccess.get_file_as_bytes("%s/tutorial%d.ydr" % [dir, n])
	var text_bin := FileAccess.get_file_as_bytes("%s/dlg_text.bin" % dir)
	var index_bin := FileAccess.get_file_as_bytes("%s/dlg_indx.bin" % dir)
	if ydr.is_empty() or text_bin.is_empty() or index_bin.is_empty():
		_text.text = "Falta el guion del tutorial en el content pack."
		return
	_clear(_menu_box)
	_title.text = "Tutorial %d - %s" % [n, game.capitalize()]
	var table := TutorialScript.DlgTable.new(text_bin, index_bin)
	_player = TutorialScript.TutorialPlayer.new(TutorialScript.parse_ydr(ydr), table)
	_player.bust_shown.connect(_on_bust.bind(game))
	_player.text_shown.connect(_on_text)
	_player.cleared.connect(_on_clear)
	_player.finished_script.connect(_on_finish)
	_continue_btn.visible = true
	_continue_btn.disabled = false
	_player.next()

func _on_back() -> void:
	if _screen == "play":
		_show_menu(GAME_KEYS[max(0, _selected)])
	else:
		_show_select()
func _on_bust(side: int, game: String) -> void:
	var rel := "bustup/yugi_t_l01.bmp" if side == 0 else "bustup/yugi_t_r01.bmp"
	var path := "%s/%s/tutorial/%s" % [_assets_root, game, rel]
	var img := Image.load_from_file(path)
	_bust.texture = ImageTexture.create_from_image(img) if img != null else null

func _on_text(_id: int, _row: int, line: String) -> void:
	_text.text = line.replace("<HR>", "\n\n")

func _on_clear() -> void:
	_bust.texture = null
	_text.text = ""

func _on_finish() -> void:
	_text.text += "\n\n[Fin del tutorial]"
	_continue_btn.disabled = true

func _on_continue() -> void:
	if _player != null:
		_player.advance()

func _process(delta: float) -> void:
	_text_panel.visible = _text.text != ""
	if _player == null or _player.finished():
		return
	_timer += delta * 1000.0
	while _timer >= TutorialScript.TICK_MS:
		_timer -= TutorialScript.TICK_MS
		_player.tick(TutorialScript.TICK_MS)
