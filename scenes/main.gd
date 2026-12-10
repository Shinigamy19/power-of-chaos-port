extends Control
## Port Godot de Power of Chaos: selección de juego con el arte original
## (como el port de Android) y después el Modo Tutorial del juego elegido.
##
## El content pack es el mismo árbol extraído del original que usan los otros
## ports (`assets/<juego>/...`); por defecto se lee el del port web vecino y se
## puede cambiar con la constante ASSETS_ROOT o la variable de entorno
## POC_ASSETS_ROOT.

const ASSETS_ROOT_DEFAULT := "../power-of-chaos-web/assets"
const TutorialScript := preload("res://scripts/tutorial.gd")

const GAME_KEYS := ["yugi", "kaiba", "joey"]
const GAME_NAMES := ["Yugi the Destiny", "Kaiba the Revenge", "Joey the Passion"]

var _assets_root := ASSETS_ROOT_DEFAULT
var _selected := 0
var _screen := "select" # select | menu | play
var _player: TutorialScript.TutorialPlayer = null
var _timer := 0.0

var _bg: TextureRect
var _column: VBoxContainer
var _menu_box: VBoxContainer
var _title: Label
var _text: Label
var _bust: TextureRect
var _continue_btn: Button
var _back_btn: Button
var _bg_cache := {}

func _ready() -> void:
	if OS.get_environment("POC_ASSETS_ROOT") != "":
		_assets_root = OS.get_environment("POC_ASSETS_ROOT")
	_build_ui()
	_show_select()

func _build_ui() -> void:
	_bg = TextureRect.new()
	_bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	_bg.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_bg.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_COVERED
	add_child(_bg)

	var margin := MarginContainer.new()
	margin.set_anchors_preset(Control.PRESET_FULL_RECT)
	margin.add_theme_constant_override("margin_left", 24)
	margin.add_theme_constant_override("margin_top", 16)
	margin.add_theme_constant_override("margin_bottom", 16)
	add_child(margin)

	var center := CenterContainer.new()
	margin.add_child(center)

	_column = VBoxContainer.new()
	_column.custom_minimum_size = Vector2(420, 0)
	_column.add_theme_constant_override("separation", 10)
	center.add_child(_column)

	_title = Label.new()
	_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_title.add_theme_font_size_override("font_size", 26)
	_title.add_theme_color_override("font_color", Color(1, 0.84, 0))
	_column.add_child(_title)

	_menu_box = VBoxContainer.new()
	_menu_box.add_theme_constant_override("separation", 6)
	_column.add_child(_menu_box)

	_bust = TextureRect.new()
	_bust.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_bust.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	_bust.custom_minimum_size = Vector2(0, 200)
	_column.add_child(_bust)

	_text = Label.new()
	_text.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_text.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_text.add_theme_color_override("font_color", Color(1, 1, 1))
	_column.add_child(_text)

	var row := HBoxContainer.new()
	row.alignment = BoxContainer.ALIGNMENT_CENTER
	_column.add_child(row)
	_continue_btn = Button.new()
	_continue_btn.text = "Continuar"
	_continue_btn.pressed.connect(_on_continue)
	row.add_child(_continue_btn)
	_back_btn = Button.new()
	_back_btn.text = "Atrás"
	_back_btn.pressed.connect(_on_back)
	row.add_child(_back_btn)

## Fondo del juego: title_bg original (o title como respaldo).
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

func _clear_menu() -> void:
	for child in _menu_box.get_children():
		child.queue_free()

func _show_select() -> void:
	_screen = "select"
	_player = null
	_bust.texture = null
	_text.text = ""
	_continue_btn.disabled = true
	_back_btn.visible = false
	_title.text = "Power of Chaos"
	_clear_menu()
	for i in GAME_KEYS.size():
		var b := Button.new()
		b.text = GAME_NAMES[i]
		b.pressed.connect(_select_game.bind(i))
		_menu_box.add_child(b)
	var enter := Button.new()
	enter.text = "ENTRAR"
	enter.pressed.connect(func() -> void: _show_menu(GAME_KEYS[_selected]))
	_menu_box.add_child(enter)
	_select_game(_selected)

func _select_game(index: int) -> void:
	_selected = index
	_bg.texture = _background_texture(GAME_KEYS[index])

func _game_dir(game: String) -> String:
	return "%s/%s/tutorial" % [_assets_root, game]

func _tutorial_count(game: String) -> int:
	var n := 0
	while FileAccess.file_exists("%s/tutorial%d.ydr" % [_game_dir(game), n + 1]):
		n += 1
	return n

func _show_menu(game: String) -> void:
	_screen = "menu"
	_player = null
	_bust.texture = null
	_text.text = ""
	_continue_btn.disabled = true
	_back_btn.visible = true
	_title.text = "Modo Tutorial - %s" % game.capitalize()
	_clear_menu()
	var count := _tutorial_count(game)
	if count == 0:
		var empty := Label.new()
		empty.text = "El content pack no tiene guiones de tutorial para este juego."
		_menu_box.add_child(empty)
		return
	for n in range(1, count + 1):
		var b := Button.new()
		b.text = "Tutorial %d" % n
		b.pressed.connect(_start_tutorial.bind(game, n))
		_menu_box.add_child(b)

func _start_tutorial(game: String, n: int) -> void:
	_screen = "play"
	var dir := _game_dir(game)
	var ydr := FileAccess.get_file_as_bytes("%s/tutorial%d.ydr" % [dir, n])
	var text_bin := FileAccess.get_file_as_bytes("%s/dlg_text.bin" % dir)
	var index_bin := FileAccess.get_file_as_bytes("%s/dlg_indx.bin" % dir)
	if ydr.is_empty() or text_bin.is_empty() or index_bin.is_empty():
		_text.text = "Falta el guion del tutorial en el content pack."
		return
	_clear_menu()
	_title.text = "Tutorial %d - %s" % [n, game.capitalize()]
	var table := TutorialScript.DlgTable.new(text_bin, index_bin)
	_player = TutorialScript.TutorialPlayer.new(TutorialScript.parse_ydr(ydr), table)
	_player.bust_shown.connect(_on_bust.bind(game))
	_player.text_shown.connect(_on_text)
	_player.cleared.connect(_on_clear)
	_player.finished_script.connect(_on_finish)
	_continue_btn.disabled = false
	_player.next()

func _on_back() -> void:
	if _screen == "play":
		_show_menu(GAME_KEYS[_selected])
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
	if _player == null or _player.finished():
		return
	_timer += delta * 1000.0
	while _timer >= TutorialScript.TICK_MS:
		_timer -= TutorialScript.TICK_MS
		_player.tick(TutorialScript.TICK_MS)
