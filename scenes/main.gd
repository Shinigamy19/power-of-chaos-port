extends Control
## Entrada del port Godot: menú del Modo Tutorial + reproducción.
##
## El content pack es el mismo árbol extraído del original que usan los otros
## ports (`assets/<juego>/...`); por defecto se lee el del port web vecino y se
## puede cambiar con la constante ASSETS_ROOT o la variable de entorno
## POC_ASSETS_ROOT.

const ASSETS_ROOT_DEFAULT := "../power-of-chaos-web/assets"
const TutorialScript := preload("res://scripts/tutorial.gd")

var _assets_root := ASSETS_ROOT_DEFAULT
var _player: TutorialScript.TutorialPlayer = null
var _timer := 0.0

var _menu_box: VBoxContainer
var _title: Label
var _text: Label
var _bust: TextureRect
var _continue_btn: Button

func _ready() -> void:
	if OS.get_environment("POC_ASSETS_ROOT") != "":
		_assets_root = OS.get_environment("POC_ASSETS_ROOT")
	_build_ui()
	_show_menu()

func _build_ui() -> void:
	var bg := ColorRect.new()
	bg.color = Color(0.05, 0.04, 0.02)
	bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(bg)

	var margin := MarginContainer.new()
	margin.set_anchors_preset(Control.PRESET_FULL_RECT)
	margin.add_theme_constant_override("margin_left", 24)
	margin.add_theme_constant_override("margin_top", 16)
	add_child(margin)

	var column := VBoxContainer.new()
	margin.add_child(column)

	_title = Label.new()
	_title.add_theme_font_size_override("font_size", 26)
	column.add_child(_title)

	_menu_box = VBoxContainer.new()
	column.add_child(_menu_box)

	_bust = TextureRect.new()
	_bust.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_bust.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	_bust.custom_minimum_size = Vector2(0, 220)
	column.add_child(_bust)

	_text = Label.new()
	_text.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_text.size_flags_vertical = Control.SIZE_EXPAND_FILL
	column.add_child(_text)

	var row := HBoxContainer.new()
	column.add_child(row)
	_continue_btn = Button.new()
	_continue_btn.text = "Continuar"
	_continue_btn.pressed.connect(_on_continue)
	row.add_child(_continue_btn)
	var back := Button.new()
	back.text = "Atrás"
	back.pressed.connect(_show_menu)
	row.add_child(back)

func _game_dir(game: String) -> String:
	return "%s/%s/tutorial" % [_assets_root, game]

func _tutorial_count(game: String) -> int:
	var n := 0
	while FileAccess.file_exists("%s/tutorial%d.ydr" % [_game_dir(game), n + 1]):
		n += 1
	return n

func _show_menu() -> void:
	_player = null
	_bust.texture = null
	_text.text = ""
	_continue_btn.disabled = true
	_title.text = "Power of Chaos - Godot"
	for child in _menu_box.get_children():
		child.queue_free()
	for game in ["yugi", "kaiba", "joey"]:
		var count := _tutorial_count(game)
		var header := Label.new()
		header.text = "%s (%d tutoriales)" % [game.capitalize(), count]
		_menu_box.add_child(header)
		for n in range(1, count + 1):
			var b := Button.new()
			b.text = "Tutorial %d" % n
			b.pressed.connect(_start_tutorial.bind(game, n))
			_menu_box.add_child(b)

func _start_tutorial(game: String, n: int) -> void:
	var dir := _game_dir(game)
	var ydr := FileAccess.get_file_as_bytes("%s/tutorial%d.ydr" % [dir, n])
	var text_bin := FileAccess.get_file_as_bytes("%s/dlg_text.bin" % dir)
	var index_bin := FileAccess.get_file_as_bytes("%s/dlg_indx.bin" % dir)
	if ydr.is_empty() or text_bin.is_empty() or index_bin.is_empty():
		_text.text = "Falta el guion del tutorial en el content pack."
		return
	for child in _menu_box.get_children():
		child.queue_free()
	_title.text = "Tutorial %d - %s" % [n, game.capitalize()]
	var table := TutorialScript.DlgTable.new(text_bin, index_bin)
	_player = TutorialScript.TutorialPlayer.new(TutorialScript.parse_ydr(ydr), table)
	_player.bust_shown.connect(_on_bust)
	_player.text_shown.connect(_on_text)
	_player.cleared.connect(_on_clear)
	_player.finished_script.connect(_on_finish)
	_continue_btn.disabled = false
	_player.next()

func _on_bust(side: int) -> void:
	var game := "yugi"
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
