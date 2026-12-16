extends Control
## Small shared footer for the library and the import screen.
var _version := Label.new()
var _status := Label.new()
var _github := LinkButton.new()
var _licenses := LinkButton.new()
var _row := HBoxContainer.new()
var _dialog := ConfirmationDialog.new()
var _review := VBoxContainer.new()
var _scroll := ScrollContainer.new()
var _notes := RichTextLabel.new()
var _update_message := Label.new()
var _change_history := LinkButton.new()
var _reviewed_release := ""
var _notes_finger := -1
var _notes_drag_start := 0.0
var _notes_scroll_start := 0
var _font: Font
const RELEASES_URL := Updates.REPOSITORY + "/releases"
const HISTORY_LABELS := {
	"s": "Historial de cambios", "e": "Changelog", "g": "Änderungsverlauf",
	"f": "Historique des modifications", "i": "Cronologia delle modifiche", "j": "変更履歴",
}
const Tips = preload("res://ui/launcher/tooltip_texts.gd")
const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")


func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	_row.add_theme_constant_override("separation", 14)
	_row.add_child(_version)
	_row.add_child(_github)
	_row.add_child(_licenses)
	add_child(_row)
	add_child(_status)
	add_child(_dialog)
	DialogTheme.apply(_dialog)
	for control in [_version, _status, _github, _licenses]:
		control.add_theme_font_size_override("font_size", 12)
		control.add_theme_color_override("font_color", Color(0.85, 0.77, 0.57))
	_github.text = "GitHub ↗"
	_github.pressed.connect(func() -> void: OS.shell_open(Updates.REPOSITORY))
	_licenses.pressed.connect(_open_licenses)
	_setup_review()
	_dialog.confirmed.connect(_confirm)
	_dialog.canceled.connect(func() -> void:
		_reviewed_release = ""
		Updates.cancel())
	Updates.changed.connect(refresh)
	get_viewport().size_changed.connect(_layout)
	refresh()
	Updates.check_once()


## Tipografia del original para el idioma activo (MS Gothic en japones). Se mutan
## las caras de una unica instancia: reemplazarla dispara un error de shaping al
## liberarse la fuente anterior.
func _apply_font() -> void:
	var faces := NativeFont.faces(Assets.lang)
	if _font == null:
		_font = NativeFont.letters(Assets.lang)
		for control in [_version, _status, _github, _licenses, _change_history, _update_message]:
			control.add_theme_font_override("font", _font)
		_notes.add_theme_font_override("normal_font", _font)
		_notes.add_theme_font_override("bold_font", _font)
	elif _font.font_names != faces:
		_font.font_names = faces


func hint() -> String:
	match Updates.state:
		"validating", "checking": return Assets.pick("Buscando actualizaciones…", "Checking for updates…", "アップデートを確認しています…")
		"available": return Assets.pick("Disponible %s · Pulsa actualizar", "%s available · Press update", "%s が利用可能 · 更新を押してください") % Updates.available
		"current": return Assets.pick("Tienes la versión más reciente", "You have the latest version", "最新バージョンです")
		"downloading": return Assets.pick("Descargando y verificando…", "Downloading and verifying…", "ダウンロードと検証中…")
		"installing": return Assets.pick("Actualizando…", "Installing update…", "更新をインストール中…")
		# Android: el sistema confirma la instalación del APK descargado.
		"ready": return Assets.pick("Actualización descargada · Pulsa actualizar para instalar", "Update downloaded · Press update to install", "アップデートをダウンロードしました · 更新を押してインストール")
		"opened": return Assets.pick("Confirma la instalación en Android", "Confirm installation in Android", "Android でインストールを確認してください")
		"manual": return Assets.pick("Actualización con otra firma: consulta el aviso", "Different signing key: see details", "署名が異なるアップデート: 詳細を確認してください")
		"error": return Assets.pick("No se pudo comprobar o completar la actualización", "Could not check or complete the update", "アップデートを確認または完了できませんでした")
	return Assets.pick("Actualizaciones desde GitHub", "Updates from GitHub", "GitHub からのアップデート")


func refresh() -> void:
	_apply_font()
	_version.text = Assets.pick("Versión ", "Version ", "バージョン ") + Updates.current
	_licenses.text = Assets.pick("Licencias", "Licenses", "ライセンス")
	_github.tooltip_text = Tips.text("github", Assets.lang)
	_licenses.tooltip_text = Tips.text("licenses", Assets.lang)
	_status.text = hint()
	_status.tooltip_text = Updates.detail
	if _reviewed_release != "" and (Updates.state != "available" or Updates.available != _reviewed_release):
		_reviewed_release = ""
		_dialog.hide()
	_layout.call_deferred()


func _layout() -> void:
	if not is_inside_tree():
		return
	var screen := get_viewport_rect().size
	_row.size = _row.get_combined_minimum_size()
	_row.position = Vector2((screen.x - _row.size.x) / 2.0, screen.y - 54)
	_status.size = _status.get_minimum_size()
	_status.position = Vector2((screen.x - _status.size.x) / 2.0, screen.y - 31)


func open_update() -> void:
	if not Updates.supported():
		OS.shell_open(RELEASES_URL)
		return
	if Paths.android_platform() and Updates.state in ["ready", "opened"]:
		Updates.download() # Reabre el instalador con el APK ya verificado.
		return
	if Updates.state != "available":
		Updates.check()
		return
	_show_release()


func _setup_review() -> void:
	# El alto lo fija la ventana y solo las notas pueden crecer dentro del scroll.
	_dialog.wrap_controls = false
	_dialog.dialog_autowrap = true
	_dialog.dialog_hide_on_ok = false
	_dialog.add_child(_review)
	_review.add_theme_constant_override("separation", 14)
	_review.hide()
	_review.add_child(_scroll)
	_scroll.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	_scroll.vertical_scroll_mode = ScrollContainer.SCROLL_MODE_SHOW_ALWAYS
	_scroll.gui_input.connect(_drag_notes)
	_scroll.add_child(_notes)
	_notes.fit_content = true
	_notes.scroll_active = false
	_notes.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_notes.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_notes.add_theme_color_override("default_color", DialogTheme.GOLD_LIGHT)
	_notes.add_theme_constant_override("line_separation", 5)
	_change_history.uri = RELEASES_URL
	_change_history.size_flags_horizontal = Control.SIZE_SHRINK_BEGIN
	_change_history.custom_minimum_size.y = 32
	_change_history.add_theme_color_override("font_color", DialogTheme.GOLD)
	_review.add_child(_change_history)
	_review.add_child(_update_message)


func _show_release() -> void:
	_reviewed_release = Updates.available
	_change_history.text = HISTORY_LABELS.get(Assets.lang, HISTORY_LABELS["e"])
	_dialog.title = Assets.pick("Actualizar a %s", "Update to %s", "%s に更新") % _reviewed_release
	_dialog.dialog_text = ""
	_dialog.get_ok_button().text = Assets.pick("Actualizar", "Update", "更新")
	_dialog.get_ok_button().show()
	_dialog.get_cancel_button().text = Assets.pick("Cancelar", "Cancel", "キャンセル")
	_update_message.text = (Assets.pick("Android te pedirá confirmar la instalación.", "Android will ask you to confirm installation.", "Android がインストールの確認を求めます。") if Paths.android_platform() else (
		Assets.pick("El juego se reiniciará al instalar la actualización.", "The game will restart to install the update.", "アップデートのインストール時にゲームが再起動します。")))
	var empty_notes := Assets.pick("GitHub no publicó notas para esta versión.", "GitHub did not publish notes for this release.", "GitHub はこのリリースのノートを公開していません。")
	var sections := PackedStringArray()
	for release: Dictionary in Updates.release_history:
		sections.append("## %s\n%s" % [release.tag, release.notes if not release.notes.is_empty() else empty_notes])
	_fill_notes("\n\n".join(sections) if not sections.is_empty() else empty_notes)
	_review.show()
	_dialog.popup_centered_clamped(Vector2i(680, 460), 0.80)
	_notes_finger = -1
	_scroll.scroll_vertical = 0


func _drag_notes(event: InputEvent) -> void:
	# Este modal recibe el toque directamente, sin eventos de ratón emulados.
	if event is InputEventScreenTouch:
		if not event.pressed or event.canceled:
			if event.index == _notes_finger:
				_notes_finger = -1
		elif _notes_finger == -1:
			_notes_finger = event.index
			_notes_drag_start = event.position.y
			_notes_scroll_start = _scroll.scroll_vertical
	elif event is InputEventScreenDrag and event.index == _notes_finger:
		_scroll.scroll_vertical = _notes_scroll_start + roundi(_notes_drag_start - event.position.y)
		_scroll.accept_event()


## Las notas son Markdown. Dibujamos títulos, listas y negrita como texto local.
func _fill_notes(notes: String) -> void:
	_notes.clear()
	var bold := RegEx.create_from_string("\\*\\*([^*]+)\\*\\*")
	for line: String in notes.replace("\r\n", "\n").split("\n"):
		var heading := line.begins_with("#") and line.lstrip("#").begins_with(" ")
		if heading:
			line = line.lstrip("#").strip_edges()
			_notes.push_color(DialogTheme.GOLD)
			_notes.push_bold()
		elif line.begins_with("- ") or line.begins_with("* "):
			line = "• " + line.substr(2)
		var end := 0
		for span in bold.search_all(line):
			_notes.add_text(line.substr(end, span.get_start() - end))
			_notes.push_bold()
			_notes.add_text(span.get_string(1))
			_notes.pop()
			end = span.get_end()
		_notes.add_text(line.substr(end) + "\n")
		if heading:
			_notes.pop()
			_notes.pop()


func _confirm() -> void:
	if _reviewed_release.is_empty() or Updates.state != "available" or Updates.available != _reviewed_release:
		return
	_reviewed_release = ""
	Updates.download()
	if Updates.state != "downloading":
		_dialog.hide()
		return
	_review.hide()
	_dialog.get_ok_button().hide()
	_dialog.dialog_text = hint()
	var previous_size := _dialog.size
	_dialog.size = Vector2i(490, 132)
	_dialog.position += (previous_size - _dialog.size) / 2
	_dialog.get_cancel_button().grab_focus()


func _process(_delta: float) -> void:
	if Updates.state == "downloading":
		var mb: float = Updates._http.get_downloaded_bytes() / 1048576.0
		var fraction: float = Updates.progress()
		_dialog.dialog_text = hint() + (" (%d %%, %.1f MB)" % [roundi(fraction * 100.0), mb] if fraction >= 0.0 else " (%.1f MB)" % mb)
	elif _dialog.visible and not _dialog.get_ok_button().visible:
		_dialog.hide()


func _open_licenses() -> void:
	# Android no lleva las herramientas de escritorio: abre los avisos publicados.
	var directory := "" if Paths.android_platform() else BundledTools.prepare(true)
	OS.shell_open(directory if directory != "" else Updates.REPOSITORY + "/blob/main/THIRD_PARTY_NOTICES.md")
