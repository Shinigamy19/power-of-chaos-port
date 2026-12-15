extends Control
## Engine-only Android builds import the user's private PC-generated asset pack.
## Misma identidad que el selector (placas oscuras con borde dorado, tema del port)
## y selector de idioma propio, porque esta pantalla aparece antes de tener recursos.

const PACK := preload("res://core/android_content_pack.gd")
const TEXTS := preload("res://ui/launcher/import_texts.gd")
const Tips = preload("res://ui/launcher/tooltip_texts.gd")
## Tema y rótulos compartidos con el selector (constantes, sin heredar la pantalla).
const Launcher := preload("res://ui/launcher/launcher.gd")

var _status: Label
var _choose: Button
var _picker: FileDialog
var _worker: Thread
## Idioma de la interfaz: el del port, cambiable desde la placa de arriba.
var _lang := "e"
## true desde el boton Importar .pck de los ajustes: ya hay recursos y se sustituyen; las
## partidas se conservan y la app se reabre para montar el paquete nuevo.
var replace := false
var _back: Button
var _title: Label
var _instructions: Label
var _language: Button


func _text(key: String) -> String:
	return TEXTS.text(key, _lang)


func _ready() -> void:
	set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	_lang = Assets.lang if Assets.LANGUAGES.has(Assets.lang) else TEXTS.device_language()
	var background := ColorRect.new()
	background.color = _theme()["top"].darkened(0.85)
	background.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	add_child(background)
	# Herramientas arriba a la derecha, como el selector.
	var tools := HBoxContainer.new()
	tools.anchor_left = 1.0
	tools.anchor_right = 1.0
	tools.offset_left = -220
	tools.offset_top = 10
	tools.offset_right = -10
	tools.alignment = BoxContainer.ALIGNMENT_END
	add_child(tools)
	_language = _plate_button()
	_language.pressed.connect(_cycle_language)
	tools.add_child(_language)
	var center := CenterContainer.new()
	center.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	# A pantalla completa no debe capturar el toque de los botones de arriba (idioma).
	center.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(center)
	var box := VBoxContainer.new()
	box.custom_minimum_size = Vector2(560, 0)
	box.add_theme_constant_override("separation", 18)
	center.add_child(box)
	_title = Label.new()
	_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_title.add_theme_font_size_override("font_size", 32)
	_title.add_theme_color_override("font_color", _accent())
	box.add_child(_title)
	_instructions = Label.new()
	_instructions.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_instructions.custom_minimum_size = Vector2(560, 170)
	_instructions.add_theme_color_override("font_color", Launcher.GOLD_LIGHT)
	box.add_child(_instructions)
	_choose = _plate_button()
	_choose.custom_minimum_size.y = 60
	_choose.pressed.connect(_select_pack)
	box.add_child(_choose)
	_back = _plate_button()
	_back.pressed.connect(Game.open_launcher)
	box.add_child(_back)
	_status = Label.new()
	_status.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_status.custom_minimum_size = Vector2(560, 60)
	_status.add_theme_color_override("font_color", Launcher.GOLD_LIGHT)
	box.add_child(_status)
	_picker = FileDialog.new()
	_picker.file_mode = FileDialog.FILE_MODE_OPEN_FILE
	_picker.access = FileDialog.ACCESS_FILESYSTEM
	_picker.use_native_dialog = true
	_picker.file_selected.connect(_import_selected)
	_picker.canceled.connect(_selection_cancelled)
	add_child(_picker)
	_refresh_texts()


# --- estética (la misma placa del selector) -------------------------------------------------

func _theme() -> Dictionary:
	return Launcher.THEMES[0]  # sin juego elegido: identidad de la primera portada


func _accent() -> Color:
	return _theme()["accent"]


func _plate_button() -> Button:
	var button := Button.new()
	button.custom_minimum_size.y = 56
	button.add_theme_font_size_override("font_size", 18)
	var colors := _theme()
	for state in ["normal", "hover", "pressed", "disabled"]:
		var style := StyleBoxFlat.new()
		style.bg_color = colors["accent"] if state == "pressed" else (colors["top"] if state != "disabled" else Color(0.12, 0.1, 0.06, 0.7))
		style.border_color = Color.WHITE if state == "pressed" else (colors["edge"] if state != "disabled" else Color(0.47, 0.44, 0.37))
		style.set_border_width_all(2)
		style.set_corner_radius_all(6)
		style.content_margin_left = 14
		style.content_margin_right = 14
		button.add_theme_stylebox_override(state, style)
	button.add_theme_color_override("font_color", colors["accent"])
	button.add_theme_color_override("font_hover_color", Color.WHITE)
	button.add_theme_color_override("font_pressed_color", Color("#1a1004"))
	button.add_theme_color_override("font_disabled_color", Color(0.47, 0.44, 0.37))
	return button


func _refresh_texts() -> void:
	# Caras del original para el idioma elegido en la placa (MS Gothic en japones).
	var font := NativeFont.letters(_lang)
	for control in [_title, _instructions, _status, _choose, _back, _language]:
		control.add_theme_font_override("font", font)
	_title.text = _text("pack_replace_title" if replace else "pack_title")
	_instructions.text = _text("pack_replace_instructions" if replace else "pack_instructions")
	_choose.text = _text("pack_choose")
	_choose.tooltip_text = Tips.text("pack", _lang)
	_back.text = _text("pack_back")
	_back.visible = replace
	_back.disabled = false
	_back.tooltip_text = Tips.text("back", _lang)
	_language.text = Launcher.LANG_CODES.get(_lang, _lang.to_upper())
	_picker.filters = PackedStringArray(["*.pck;" + _text("pack_filter") + ";application/octet-stream"])


## Cicla los idiomas del port y guarda la preferencia (también la usa el juego).
func _cycle_language() -> void:
	var keys := Assets.LANGUAGES.keys()
	_lang = keys[wrapi(keys.find(_lang) + 1, 0, keys.size())]
	Assets.remember_language(_lang)
	_refresh_texts()


# --- instalación del pack -------------------------------------------------------------------

func _select_pack() -> void:
	_picker.popup_file_dialog()


func _selection_cancelled() -> void:
	_status.text = _text("pack_cancelled")


func _import_selected(source: String) -> void:
	if _worker != null:
		return
	_choose.disabled = true
	if _back != null: _back.disabled = true
	_status.text = _text("pack_copying")
	_worker = Thread.new()
	var started := _worker.start(PACK.install_pack.bind(source, Paths.user_content_pack_path(), replace))
	if started != OK:
		_worker = null
		_show_error("copy")
		return
	while _worker.is_alive():
		await get_tree().process_frame
	var result: Variant = _worker.wait_to_finish()
	_worker = null
	if not result is Dictionary or not result.get("ok", false):
		_show_error(str(result.get("error", "copy")) if result is Dictionary else "copy", str(result.get("game", "")) if result is Dictionary else "")
		return
	if replace:
		# El paquete anterior sigue montado en memoria: el nuevo se carga al reabrir la app.
		_status.text = _text("pack_replaced")
		if _back != null: _back.disabled = false
		return
	if not Paths.mount_user_content_pack():
		_show_error("resources")
		return
	Assets.reindex()
	CardDB.load_db()
	Audio.reload_native_tables()
	SaveData.load_or_create()
	_status.text = _text("pack_ready")
	Game.open_launcher()


func _show_error(reason: String, game := "") -> void:
	_choose.disabled = false
	if _back != null: _back.disabled = false
	match reason:
		"engine":
			var title: String = {"yugi": "Yugi", "kaiba": "Kaiba", "joey": "Joey"}.get(game, game)
			_status.text = _text("pack_engine") % title
		"format", "resources":
			_status.text = _text("pack_invalid")
		"installed":
			_status.text = _text("pack_installed")
		_:
			_status.text = _text("pack_copy_failed")


func _exit_tree() -> void:
	if _worker != null and _worker.is_started():
		_worker.wait_to_finish()
