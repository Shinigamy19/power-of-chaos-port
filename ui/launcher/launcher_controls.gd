extends Node2D
## Botones propios del selector: ajustes y sonido abajo a la izquierda, salir a la derecha.
## Medallones dorados. La
## configuracion: musica, aspecto, FPS y velocidad de simulacion.
## Audio en SaveData; aspecto, FPS y simulacion en LauncherSettings (content.cfg).

signal changed
signal exit_requested
signal update_requested
var update_available := false

const RADIUS := 24.0
const MARGIN := 18.0
const ICON_SIZE := 22.0
const GOLD := Color(1.0, 0.82, 0.3)
const GOLD_LIGHT := Color(1.0, 0.95, 0.7)
const GOLD_DARK := Color(0.42, 0.27, 0.06)
const BRONZE := Color(0.62, 0.43, 0.12)
const STONE := Color(0.07, 0.05, 0.04)
const OUTLINE := Color(0.35, 0.08, 0.02)
const PANEL_SIZE := Vector2(540, 490)
const ROW_TOP := 92.0             # primera fila bajo la cabecera del panel
const ROW_PITCH := 50.0
const CONTROL_X := 220.0          # columna de valores, alineada en todas las filas
const KEY_STEP := 0.05
const OPTION_KEYS := ["aspect", "fps", "speed", "translations"]
const Tips = preload("res://ui/launcher/tooltip_texts.gd")
const TOOLTIP_DELAY := 0.45

# Iconos de linea estilo Feather (viewBox 24), trazo blanco para tintarlos al dibujar.
const SVG_HEAD := "<svg xmlns='http://www.w3.org/2000/svg' width='24' height='24' viewBox='0 0 24 24' fill='none' stroke='#ffffff' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'>"
const SVG_SOUND := SVG_HEAD + "<polygon points='11 5 6 9 2 9 2 15 6 15 11 19 11 5'/><path d='M19.07 4.93a10 10 0 0 1 0 14.14M15.54 8.46a5 5 0 0 1 0 7.07'/></svg>"
const SVG_MUTED := SVG_HEAD + "<polygon points='11 5 6 9 2 9 2 15 6 15 11 19 11 5'/><line x1='23' y1='9' x2='17' y2='15'/><line x1='17' y1='9' x2='23' y2='15'/></svg>"
const SVG_GEAR := SVG_HEAD + "<circle cx='12' cy='12' r='3'/><path d='M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z'/></svg>"
const SVG_CLOSE := SVG_HEAD + "<line x1='18' y1='6' x2='6' y2='18'/><line x1='6' y1='6' x2='18' y2='18'/></svg>"
const SVG_EXIT := SVG_HEAD + "<path d='M18.36 6.64a9 9 0 1 1-12.73 0'/><line x1='12' y1='2' x2='12' y2='12'/></svg>"
const SVG_UPDATE := SVG_HEAD + "<path d='M20 7a9 9 0 1 0 1 9'/><polyline points='20 2 20 8 14 8'/></svg>"
const SVG_CLOUD := SVG_HEAD + "<path d='M18 10h-1.26A8 8 0 1 0 9 20h9a5 5 0 0 0 0-10z'/></svg>"

const DEFAULT_VOLUME := 0.5
var volume := DEFAULT_VOLUME
var muted := false
var pointer_mode := "menu"
var panel_open := false
## Colores del juego elegido; los pone el launcher en _apply para que el panel siga
## la misma estetica que las placas.
var accent := GOLD
var edge := GOLD
var top := Color(0.075, 0.05, 0.06)
## La referencia reemplaza los medallones por placas: el launcher oculta solo el chrome
## (medallones), pero el panel de ajustes y los dialogos siguen funcionando.
var chrome_visible := true

var _icons := {}             # nombre -> {tex, offset} (offset = centrado optico medido)
var _hover := ""             # "sound", "settings", "close", "slider", "mute"
var _dragging := false
var _focused_row := 0
var _time := 0.0
var _tip_key := ""
var _tip_point := Vector2.ZERO
var _tip_at := 0.0
var _tip_text := ""
var _tip_paragraph := TextParagraph.new()
var _font: Font
var _reset_dialog := ConfirmationDialog.new()
var _reset_result := AcceptDialog.new()
var _cloud_dialog: AcceptDialog = preload("res://ui/launcher/cloud_dialog.gd").new()
const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")
var _save_choice := "reset"  # fila Partida: "reset" o "pack" (Importar .pck, solo Android)
var _guard: Control  # escudo a pantalla completa mientras un dialogo esta abierto


func _ready() -> void:
	z_index = 10
	_font = NativeFont.letters(Assets.lang)
	add_child(_reset_dialog)
	add_child(_reset_result)
	_reset_dialog.confirmed.connect(_confirm_reset)
	add_child(_cloud_dialog)
	DialogTheme.apply(_reset_dialog, true)
	DialogTheme.apply(_reset_result)
	DialogTheme.apply(_cloud_dialog)
	CloudSync.changed.connect(_cloud_changed)
	CardTranslations.changed.connect(queue_redraw)
	# Control transparente a pantalla completa sobre el launcher: sin dialogo
	# visible ignora el puntero; con dialogo abierto acepta cada toque o clic
	# que llegue a esta etapa (el resto del toque de un dialogo que se cierra,
	# p. ej. la liberacion sintetica) para que no pulse ENTRAR detras de el.
	_guard = Control.new()
	_guard.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_guard.gui_input.connect(func(event: InputEvent) -> void:
		if event is InputEventMouseButton or event is InputEventScreenTouch:
			_guard.accept_event())
	add_child(_guard)
	get_window().mouse_exited.connect(_clear_tooltip)
	get_viewport().size_changed.connect(_clear_tooltip)
	# Los iconos se rasterizan grandes y se dibujan reducidos: con mipmaps no se ven dentados.
	texture_filter = CanvasItem.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS
	var saved: Dictionary = SaveData.data.get("launcher", {})
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	volume = clampf(float(config.get_value("launcher", "music_volume", saved.get("music_volume", DEFAULT_VOLUME))), 0.0, 1.0)
	muted = bool(config.get_value("launcher", "music_muted", saved.get("music_muted", false)))
	pointer_mode = str(saved.get("pointer_mode", "menu"))
	for pair in [["sound", SVG_SOUND], ["muted", SVG_MUTED], ["gear", SVG_GEAR],
			["close", SVG_CLOSE], ["exit", SVG_EXIT], ["update", SVG_UPDATE], ["cloud", SVG_CLOUD]]:
		_icons[pair[0]] = _rasterize(pair[1])
	_icons["reimport"] = _rasterize(SVG_UPDATE.replace("stroke-width='2'", "stroke-width='3.4'"))


## Volumen efectivo de la musica (0..1).
func level() -> float:
	return 0.0 if muted else volume


## Tipografia del original para el idioma activo (el launcher lo pide al cambiarlo).
## Se mutan las caras de la instancia existente: reemplazarla dispara un error de
## shaping en headless al liberarse la fuente anterior.
func refresh_font() -> void:
	var faces := NativeFont.faces(Assets.lang)
	if _font.font_names != faces:
		_font.font_names = faces
	queue_redraw()


func _process(delta: float) -> void:
	_time += delta
	queue_redraw()
	if _guard != null:
		_guard.size = _screen()
		_guard.mouse_filter = Control.MOUSE_FILTER_STOP if DialogTheme.any_visible() else Control.MOUSE_FILTER_IGNORE


# --- geometria -----------------------------------------------------------------------------

## Pantalla visible: el selector se estira al ancho del monitor (aspecto EXPAND), asi que los
## botones van a las esquinas reales y el panel al centro real.
func _screen() -> Vector2:
	return get_viewport_rect().size


func _sound_center() -> Vector2:
	return _settings_center() + Vector2(RADIUS * 2.0 + 14.0, 0)


func _exit_center() -> Vector2:
	return Vector2(_screen().x - MARGIN - RADIUS, _screen().y - MARGIN - RADIUS)


## Google Drive: medallon propio junto al de salir (antes en el panel de ajustes).
func _cloud_center() -> Vector2:
	return _exit_center() - Vector2(RADIUS * 2.0 + 14.0, 0)


func _update_center() -> Vector2:
	return _cloud_center() - Vector2(RADIUS * 2.0 + 14.0, 0)


func _settings_center() -> Vector2:
	return Vector2(MARGIN + RADIUS, _screen().y - MARGIN - RADIUS)


func _panel_rect() -> Rect2:
	# Con la fila de traducciones (+ tactil en movil) la fila Partida cae en la 6:
	# 92 + 6*50 + 44 = 436 no entra en los 440 anteriores, se usa el tamano completo.
	var panel_size := PANEL_SIZE
	return Rect2((_screen() - panel_size) / 2.0, panel_size)


## El launcher pasa el tema del juego elegido: el panel deja de verse como el reference.
func set_theme_colors(colors: Dictionary) -> void:
	accent = colors["accent"]
	edge = colors["edge"]
	top = colors["top"]
	queue_redraw()


func _mobile_controls() -> bool:
	return OS.has_feature("mobile") or Paths.cmdline_value("mobile-controls") == "true"


func _mode_rect(mode: String) -> Rect2:
	var box := _control_rect(_reset_row() - 1)
	var width := (box.size.x - 8.0) / 2.0
	return Rect2(box.position + Vector2(width + 8.0 if mode == "menu" else 0.0, 0), Vector2(width, box.size.y))


func _reset_row() -> int:
	return 1 + OPTION_KEYS.size() + (1 if _mobile_controls() else 0)


## Android con recursos importados: Importar .pck sustituye el paquete (p. ej. para añadir Kaiba).
func _pack_available() -> bool:
	return Paths.android_platform() and FileAccess.file_exists(Paths.user_content_pack_path())


## Fila Partida: reiniciar; en Android con recursos, a la derecha Importar .pck.
func _save_rect(choice: String) -> Rect2:
	var box := _control_rect(_reset_row())
	if not _pack_available():
		return box if choice == "reset" else Rect2()
	var width := (box.size.x - 8.0) / 2.0
	return Rect2(box.position + Vector2(width + 8.0 if choice == "pack" else 0.0, 0), Vector2(width, box.size.y))


func _close_center() -> Vector2:
	var r := _panel_rect()
	return Vector2(r.end.x - 34, r.position.y + 36)


## Fila completa del panel: 0 = musica, 1..N = selectores.
func _row_rect(row: int) -> Rect2:
	var r := _panel_rect()
	return Rect2(r.position.x + 18, r.position.y + ROW_TOP + row * ROW_PITCH, r.size.x - 36, ROW_PITCH - 6)


## Caja de valor de una fila, con la misma columna y anchura para musica y selectores.
func _control_rect(row: int) -> Rect2:
	var line := _row_rect(row)
	var x := _panel_rect().position.x + CONTROL_X
	return Rect2(x, line.get_center().y - 17, line.end.x - 14 - x, 34)


func _slider_rect() -> Rect2:
	var box := _control_rect(0)
	return Rect2(box.position.x + 14, box.get_center().y - 4, box.size.x - 86, 8)


func _option_rect(row: int) -> Rect2:
	return _control_rect(row + 1)


func _hit(pos: Vector2) -> String:
	if panel_open:
		for choice in ["reset", "pack"]:
			if _save_rect(choice).has_point(pos):
				return choice
		if _mobile_controls():
			for mode in ["hold", "menu"]:
				if _mode_rect(mode).has_point(pos):
					return mode
		if pos.distance_to(_close_center()) <= 16:
			return "close"
		if _slider_rect().grow_individual(8, 12, 8, 12).has_point(pos):
			return "slider"
		for row in OPTION_KEYS.size():
			if _option_rect(row).has_point(pos):
				return OPTION_KEYS[row]
		return "panel" if _panel_rect().has_point(pos) else "outside"
	if not chrome_visible:
		return ""
	return _medallion_hit(pos)


## Medallon bajo `pos`: el de las herramientas o el de salir, o "" si ninguno.
func _medallion_hit(pos: Vector2) -> String:
	for pair in [["sound", _sound_center()], ["settings", _settings_center()],
			["exit", _exit_center()], ["cloud", _cloud_center()]]:
		if pos.distance_to(pair[1] as Vector2) <= RADIUS:
			return pair[0]
	if update_available and pos.distance_to(_update_center()) <= RADIUS:
		return "update"
	return ""


# --- entrada -------------------------------------------------------------------------------

## _input: va antes que el _unhandled_input del selector, que asi no mueve la seleccion
## ni abre un juego mientras se usan estos botones o el panel.
func _input(event: InputEvent) -> void:
	# Con cualquier dialogo tematico abierto (Info, Sincronizar, Drive...) el toque
	# es del dialogo: el que el dialogo deja pasar no debe pulsar las placas de
	# atras (Cerrar cae sobre ENTRAR). Se consume aca, en la raiz del launcher.
	if _dialog_visible() or DialogTheme.any_visible():
		if event is InputEventScreenTouch or event is InputEventMouseButton:
			get_viewport().set_input_as_handled()
		_clear_tooltip()
		return
	if event is InputEventMouseButton or event is InputEventKey or event is InputEventScreenTouch:
		_clear_tooltip()
	var local_pos := Vector2.ZERO
	if event is InputEventMouse:
		local_pos = get_global_transform_with_canvas().affine_inverse() * event.position
		if _input_mouse(event, local_pos):
			return
	if not panel_open:
		return
	_input_panel_keys(event)
	get_viewport().set_input_as_handled()


## Raton: movimiento (hover, arrastre y tooltip) y clic izquierdo. Devuelve si lo atendio.
func _input_mouse(event: InputEvent, local_pos: Vector2) -> bool:
	if event is InputEventMouseMotion:
		_mouse_motion(event, local_pos)
		return true
	if event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT:
		_mouse_left(event, local_pos)
		return true
	return false


## Movimiento del raton: hover, arrastre del volumen y tooltip.
func _mouse_motion(event: InputEventMouseMotion, local_pos: Vector2) -> void:
	_hover = _hit(local_pos)
	if event.device != InputEvent.DEVICE_ID_EMULATION and not _dragging and event.button_mask == 0:
		_track_tooltip(local_pos)
	else:
		_clear_tooltip()
	if _dragging:
		_set_volume_from(local_pos.x)
	if panel_open or _hover != "":
		get_viewport().set_input_as_handled()


## Clic izquierdo: suelta el arrastre o ejecuta la accion de lo senalado.
func _mouse_left(event: InputEventMouseButton, local_pos: Vector2) -> void:
	if not event.pressed:
		if _dragging:
			_dragging = false
			_save()
		if panel_open:
			get_viewport().set_input_as_handled()
		return
	var hit := _hit(local_pos)
	match hit:
		"sound":
			_toggle_mute()
		"settings":
			_open_panel(true)
		"exit":
			exit_requested.emit()
		"update":
			update_requested.emit()
		"reset":
			_focused_row = _reset_row()
			_save_choice = "reset"
			_request_reset()
		"cloud":
			open_cloud_dialog()
		"pack":
			_focused_row = _reset_row()
			_save_choice = "pack"
			_import_pack()
		"hold", "menu":
			pointer_mode = hit
			_focused_row = _reset_row() - 1
			_save_pointer_mode()
		"close", "outside":
			_open_panel(false)
		"slider":
			_focused_row = 0
			_dragging = true
			_set_volume_from(local_pos.x)
		"aspect", "fps", "speed", "fast_play", "translations":
			_focused_row = OPTION_KEYS.find(hit) + 1
			_cycle_option(_focused_row - 1, 1)
		"panel":
			pass
		_:
			return
	get_viewport().set_input_as_handled()


## Teclado con el panel abierto: arriba/abajo eligen fila; izquierda/derecha cambian su valor.
func _input_panel_keys(event: InputEvent) -> void:
	if event.is_action_pressed("ui_cancel"):
		_open_panel(false)
	elif event.is_action_pressed("ui_up"):
		_focused_row = wrapi(_focused_row - 1, 0, _reset_row() + 1)
	elif event.is_action_pressed("ui_down"):
		_focused_row = wrapi(_focused_row + 1, 0, _reset_row() + 1)
	elif event.is_action_pressed("ui_left") or event.is_action_pressed("ui_right"):
		var step := -1 if event.is_action_pressed("ui_left") else 1
		if _focused_row == 0:
			_set_volume(volume + KEY_STEP * step)
			_save()
		elif _focused_row < _reset_row():
			_cycle_option(_focused_row - 1, step)
		elif _pack_available():
			_save_choice = "pack" if _save_choice == "reset" else "reset"
	elif event.is_action_pressed("ui_accept"):
		if _focused_row == _reset_row():
			if _save_choice == "pack" and _pack_available():
				_import_pack()
			else:
				_request_reset()
		elif _focused_row >= 1:
			_cycle_option(_focused_row - 1, 1)


func _import_pack() -> void:
	var setup: Control = load("res://ui/launcher/android_content_setup.gd").new()
	setup.replace = true
	Game.goto(setup)


func _request_reset() -> void:
	_reset_dialog.title = Assets.pick("Reiniciar juego", "Reset game", "ゲームをリセット")
	_reset_dialog.dialog_text = Assets.pick("¿Volver al estado inicial?\nSe reiniciarán cartas, barajas, resultados, progreso, repeticiones y ajustes.\nLas tres barajas iniciales quedarán listas. Tus recursos importados se conservan.\nSe guardará una copia de seguridad del estado anterior.",
		"Return to the initial state?\nCards, decks, results, progress, replays and settings will be reset.\nAll three starter decks will be ready. Imported resources are preserved.\nA backup of the previous state will be kept.",
		"初期状態に戻しますか？\nカード、デッキ、戦績、進行状況、リプレイ、設定がリセットされます。\n3つのスターターデッキが使えるようになります。インポートしたリソースは残ります。\n以前の状態のバックアップも保存されます。")
	_reset_dialog.ok_button_text = Assets.pick("Reiniciar", "Reset", "リセット")
	_reset_dialog.cancel_button_text = Assets.pick("Cancelar", "Cancel", "キャンセル")
	_reset_dialog.popup_centered()
	_reset_dialog.get_cancel_button().grab_focus()


func _confirm_reset() -> void:
	var result := SaveData.reset_game()
	if result.error == "":
		LauncherSettings.reload_preferences()
		LauncherSettings.apply_timing()
		Assets.set_language(Assets.preferred_language())
		volume = DEFAULT_VOLUME
		muted = false
		pointer_mode = "menu"
		if is_instance_valid(Game._mobile_pointer):
			Game._mobile_pointer.cancel()
		_dragging = false
		_focused_row = 0
		changed.emit()
	_reset_result.title = Assets.pick("Juego reiniciado", "Game reset", "ゲームをリセットしました") if result.error == "" else Assets.pick("Error al reiniciar", "Reset failed", "リセットエラー")
	_reset_result.dialog_text = (Assets.pick("Estado inicial restaurado.\nCopia de seguridad: ", "Initial state restored.\nBackup: ", "初期状態に戻しました。\nバックアップ: ") + result.backup) if result.error == "" else str(result.error)
	_reset_result.popup_centered()


## Un conflicto surgido al volver al selector se pregunta en cuanto aparece.
func open_cloud_dialog() -> void:
	if not _cloud_dialog.visible:
		_cloud_dialog.popup_centered()


func _cloud_changed() -> void:
	if CloudSync.state == "conflict" and not _cloud_dialog.visible and not _reset_dialog.visible and not _reset_result.visible:
		_cloud_dialog.popup_centered()


func _cycle_option(row: int, step: int) -> void:
	match row:
		0:
			var choices := LauncherSettings.ASPECTS
			LauncherSettings.aspect = choices[wrapi(choices.find(LauncherSettings.aspect) + step, 0, choices.size())]
		1:
			var choices := LauncherSettings.FRAME_RATES
			LauncherSettings.frame_rate = choices[wrapi(choices.find(LauncherSettings.frame_rate) + step, 0, choices.size())]
		2:
			LauncherSettings.simulation_speed = 2.0 if LauncherSettings.simulation_speed == 1.0 else 1.0
		3:
			LauncherSettings.improved_card_texts = not LauncherSettings.improved_card_texts
			if LauncherSettings.improved_card_texts:
				# Sin idioma: el paquete del idioma de texto actual (Assets.text_language()).
				CardTranslations.ensure_pack()
	LauncherSettings.save_preferences()
	queue_redraw()


func _open_panel(open: bool) -> void:
	panel_open = open
	_dragging = false
	_hover = ""
	_clear_tooltip()


func _toggle_mute() -> void:
	muted = not muted
	_save()


func _set_volume_from(x: float) -> void:
	var r := _slider_rect()
	_set_volume((x - r.position.x) / r.size.x)


func _set_volume(v: float) -> void:
	volume = snappedf(clampf(v, 0.0, 1.0), 0.01)
	# Subir el volumen desde el panel quita el silencio, como en cualquier mezclador.
	if volume > 0.0 and muted:
		muted = false
	changed.emit()


func _save() -> void:
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	config.set_value("launcher", "music_volume", volume)
	config.set_value("launcher", "music_muted", muted)
	var error := config.save(Paths.settings_path())
	if error != OK:
		push_error("No se pudo guardar el sonido del launcher: " + error_string(error))
	changed.emit()


func _save_pointer_mode() -> void:
	SaveData.data.get_or_add("launcher", {})["pointer_mode"] = pointer_mode
	if Paths.has_data():
		SaveData.save()
	changed.emit()


# --- dibujo --------------------------------------------------------------------------------

func _draw() -> void:
	if chrome_visible:
		_draw_medallions()
	if panel_open:
		_draw_panel()
	_draw_tooltip()


## Medallones de la esquina inferior: ajustes, sonido, salir, Drive y actualizar.
func _draw_medallions() -> void:
	_medallion(_settings_center(), RADIUS, "gear", _hover == "settings" or panel_open)
	_medallion(_sound_center(), RADIUS, "muted" if muted else "sound", _hover == "sound")
	_medallion(_exit_center(), RADIUS, "exit", _hover == "exit")
	_medallion(_cloud_center(), RADIUS, "cloud", _hover == "cloud")
	draw_circle(_cloud_center() + Vector2(17, -17), 5, _cloud_dot())
	if update_available:
		_medallion(_update_center(), RADIUS, "update", _hover == "update")
		draw_circle(_update_center() + Vector2(17, -17), 5, accent)


func _dialog_visible() -> bool:
	return _reset_dialog.visible or _reset_result.visible or _cloud_dialog.visible


func _clear_tooltip() -> void:
	_tip_key = ""


func _track_tooltip(point: Vector2) -> void:
	var key := _hover
	if key == "panel":
		# Los rótulos explican el mismo ajuste sin ampliar su área de clic.
		key = ""
		for row in OPTION_KEYS.size() + 1:
			if _row_rect(row).has_point(point):
				key = "slider" if row == 0 else OPTION_KEYS[row - 1]
				break
	elif key == "outside":
		key = ""
	if key != _tip_key:
		_tip_key = key
		_tip_at = _time
	_tip_point = point


func _tooltip_text() -> String:
	if _tip_key.is_empty() or _time - _tip_at < TOOLTIP_DELAY or _dialog_visible():
		return ""
	match _tip_key:
		"sound": return Tips.text("unmute" if muted else "mute", Assets.lang)
		"update": return Tips.text("update", Assets.lang) % Updates.available if update_available else ""
	return Tips.text(_tip_key, Assets.lang)


func _draw_tooltip() -> void:
	var text := _tooltip_text()
	if text.is_empty():
		return
	if text != _tip_text:
		_tip_text = text
		_tip_paragraph.clear()
		_tip_paragraph.width = minf(290, ceilf(_font.get_string_size(text, HORIZONTAL_ALIGNMENT_LEFT, -1, 15).x))
		_tip_paragraph.add_string(text, _font, 15)
	var size := _tip_paragraph.get_size().ceil() + Vector2(20, 14)
	var point := _tip_point + Vector2(14, 20)
	var screen := _screen()
	if point.y + size.y > screen.y - 8:
		point.y = _tip_point.y - size.y - 12
	point = point.clamp(Vector2(8, 8), (screen - size - Vector2(8, 8)).max(Vector2(8, 8)))
	_round_rect(Rect2(point, size), Color(0.04, 0.03, 0.05, 0.98), 6, Color(edge, 0.55))
	_tip_paragraph.draw(get_canvas_item(), (point + Vector2(10, 7)).round(), accent)


## Punto de estado de Drive: gris sin vincular, verde al dia, oro trabajando, rojo error o conflicto.
func _cloud_dot() -> Color:
	return {"off": Color(0.45, 0.42, 0.38), "idle": Color(0.35, 0.8, 0.4), "syncing": edge,
		"linking": edge}.get(CloudSync.state, Color(0.9, 0.3, 0.25))


## Medallon dorado: sombra, aro de oro con bisel y brillo superior, fondo de piedra oscura.
func _medallion(c: Vector2, r: float, icon: String, hot: bool) -> void:
	var s := r * (1.08 if hot else 1.0)
	if hot:
		for k in 4:
			draw_circle(c, s + 10 - k * 2.5, Color(edge, 0.06 + k * 0.04), true, -1.0, true)
	draw_circle(c + Vector2(1.5, 2.5), s + 0.5, Color(0, 0, 0, 0.5), true, -1.0, true)
	draw_circle(c, s, edge.darkened(0.6), true, -1.0, true)
	draw_circle(c, s - 1.5, edge if hot else edge.darkened(0.2), true, -1.0, true)
	draw_circle(c, s - 4.5, edge.darkened(0.6), true, -1.0, true)
	draw_circle(c, s - 6.0, STONE, true, -1.0, true)
	draw_arc(c, s - 3.0, PI * 1.15, PI * 1.85, 16, Color(accent, 0.85), 1.5, true)
	draw_arc(c, s - 8.5, PI * 0.15, PI * 0.85, 16, Color(edge, 0.18), 3.0, true)
	draw_icon_on(self, icon, c, ICON_SIZE * (1.08 if hot else 1.0), accent if hot else edge)


func draw_icon_on(surface: CanvasItem, name: String, center: Vector2, size: float, color: Color) -> void:
	var icon: Dictionary = _icons[name]
	var tex: Texture2D = icon["tex"]
	var k := size / tex.get_width()
	var rect := Rect2(center - tex.get_size() * k / 2.0 + icon["offset"] * size, tex.get_size() * k)
	surface.draw_texture_rect(tex, rect, false, color)


func _draw_panel() -> void:
	draw_rect(Rect2(Vector2.ZERO, _screen()), Color(0.01, 0.0, 0.02, 0.72))
	var r := _panel_rect()
	_draw_panel_frame(r)
	_draw_panel_rows(r)
	if _mobile_controls():
		_draw_touch_controls(r)
	_draw_save_rows(r)


## Marco plano (como el resto del selector: sin sombra ni doble marco del reference) y
## cabecera con el titulo y el boton de cerrar.
func _draw_panel_frame(r: Rect2) -> void:
	var frame := StyleBoxFlat.new()
	frame.bg_color = top.darkened(0.8)
	frame.border_color = edge
	frame.set_border_width_all(2)
	frame.set_corner_radius_all(8)
	draw_style_box(frame, r)
	# Cabecera: titulo liso y cerrar como placa cuadrada.
	var title := Assets.port_label(1)
	var title_width := _font.get_string_size(title, HORIZONTAL_ALIGNMENT_LEFT, -1, 22).x
	_label_mid(title, Vector2(r.get_center().x - title_width / 2.0, r.position.y + 34), 22, accent)
	var close_center := _close_center()
	var close_box := Rect2(close_center - Vector2(16, 16), Vector2(32, 32))
	_round_rect(close_box, Color(0.03, 0.02, 0.02), 6, accent if _hover == "close" else Color(edge, 0.4))
	var arm := 6.0
	for dir: Vector2 in [Vector2(1, 1), Vector2(1, -1)]:
		draw_line(close_center - dir * arm, close_center + dir * arm, accent, 2.0, true)


## Filas de musica y selectores (aspecto, FPS, simulacion y traducciones).
func _draw_panel_rows(r: Rect2) -> void:
	var names := [Assets.port_label(2)]
	names.append_array([Assets.pick("Aspecto", "Aspect", "アスペクト"), "FPS", Assets.pick("Simulación", "Simulation", "シミュレーション"), Assets.pick("Traducciones", "Translations", "翻訳")])
	var aspects := [Assets.pick("Estirado", "Stretched", "引き伸ばし"), Assets.pick("Original sin fondo", "Original, no background", "元の比率（背景なし）"), Assets.pick("Con overlay", "With overlay", "オーバーレイ")]
	var translations_value := Assets.pick("Originales", "Original", "オリジナル")
	if LauncherSettings.improved_card_texts:
		if CardTranslations.busy:
			translations_value = "%d/%d" % [CardTranslations.completed, CardTranslations.total]
		else:
			var pack := CardTranslations.pack_language()
			var site := str(CardTranslations.LOCALES[pack].site).to_upper()
			translations_value = Assets.pick("Mejoradas (%s)", "Enhanced (%s)", "改良 (%s)") % site
	var values := [str(aspects[LauncherSettings.ASPECTS.find(LauncherSettings.aspect)]),
		("Display (%d Hz)" % LauncherSettings.display_fps()) if LauncherSettings.frame_rate == 0 else str(LauncherSettings.frame_rate),
		"Normal" if LauncherSettings.simulation_speed == 1.0 else "2×",
		translations_value]
	var keys := ["slider"] + OPTION_KEYS
	for row in 1 + OPTION_KEYS.size():
		var line := _row_rect(row)
		var hot: bool = _focused_row == row or _hover == keys[row] or (row == 0 and _dragging)
		if _focused_row == row:
			_round_rect(line, Color(accent, 0.10), 6)
		_label_mid(names[row], Vector2(r.position.x + 36, line.get_center().y), 17, accent)
		var box := _control_rect(row)
		_round_rect(box, Color(0.03, 0.02, 0.02), 6, edge if hot else Color(edge, 0.4))
		if row == 0:
			_draw_slider()
		else:
			_draw_selector(box, values[row - 1], hot)


## Fila de control tactil (solo movil): mantener pulsado o menu.
func _draw_touch_controls(r: Rect2) -> void:
	_label_mid(Assets.pick("Control táctil", "Touch controls", "タッチ操作"), Vector2(r.position.x + 36, _control_rect(_reset_row() - 1).get_center().y), 17, accent)
	for mode in ["hold", "menu"]:
		var box := _mode_rect(mode)
		var selected: bool = pointer_mode == mode
		_round_rect(box, Color(accent, 0.16) if selected else Color(0.03, 0.02, 0.02), 6, edge if selected else Color(edge, 0.4))
		var label := Assets.pick("Mantener", "Hold", "長押し") if mode == "hold" else Assets.pick("Menú", "Menu", "メニュー")
		var width := _font.get_string_size(label, HORIZONTAL_ALIGNMENT_LEFT, -1, 16).x
		_label_mid(label, box.get_center() - Vector2(width / 2.0, 0), 16, accent if selected else edge)


## Fila de datos de partida: reiniciar y, en Android con recursos, importar .pck.
func _draw_save_rows(r: Rect2) -> void:
	var reset_box := _save_rect("reset")
	var reset_hot := _hover == "reset" or (_focused_row == _reset_row() and _save_choice == "reset")
	_label_mid(Assets.pick("Partida", "Save data", "セーブデータ"), Vector2(r.position.x + 36, reset_box.get_center().y), 17, accent)
	_round_rect(reset_box, Color(0.03, 0.02, 0.02), 6, edge if reset_hot else Color(edge, 0.4))
	var reset_label := Assets.pick("Reiniciar…", "Reset…", "リセット…")
	_label_mid(reset_label, reset_box.get_center() - Vector2(_font.get_string_size(reset_label, HORIZONTAL_ALIGNMENT_LEFT, -1, 16).x / 2.0, 0), 16, accent)
	if _pack_available():
		var pack_box := _save_rect("pack")
		var pack_hot := _hover == "pack" or (_focused_row == _reset_row() and _save_choice == "pack")
		_round_rect(pack_box, Color(0.03, 0.02, 0.02), 6, edge if pack_hot else Color(edge, 0.4))
		var pack_label := Assets.pick("Importar .pck…", "Import .pck…", ".pck をインポート…")
		_label_mid(pack_label, pack_box.get_center() - Vector2(_font.get_string_size(pack_label, HORIZONTAL_ALIGNMENT_LEFT, -1, 16).x / 2.0, 0), 16, accent)


## Selector: solo el valor (placa plana; sin los chevrones del reference).
func _draw_selector(box: Rect2, value: String, hot: bool) -> void:
	var width := _font.get_string_size(value, HORIZONTAL_ALIGNMENT_LEFT, -1, 16).x
	_label_mid(value, Vector2(box.get_center().x - width / 2.0, box.get_center().y), 16, Color.WHITE if hot else accent)


func _draw_slider() -> void:
	var t := _slider_rect()
	var on := not muted
	_round_rect(t, Color(0.0, 0.0, 0.0, 0.6), 4, Color(edge, 0.4))
	if volume > 0.0:
		_round_rect(Rect2(t.position, Vector2(maxf(t.size.x * volume, 8.0), t.size.y)), edge if on else Color(0.4, 0.35, 0.3), 4)
	var knob := Vector2(t.position.x + t.size.x * volume, t.get_center().y)
	var hot := _hover == "slider" or _dragging
	draw_circle(knob, 8.0 if hot else 7.0, accent if hot else edge, true, -1.0, true)
	var text := "%d%%" % roundi(volume * 100)
	var width := _font.get_string_size(text, HORIZONTAL_ALIGNMENT_LEFT, -1, 16).x
	_label_mid(text, Vector2(_control_rect(0).end.x - 16 - width, t.get_center().y), 16, accent)


## Texto centrado verticalmente en `left_mid.y` (por altura de letra, no por linea base).
func _label_mid(text: String, left_mid: Vector2, size: int, color: Color) -> void:
	draw_string(_font, Vector2(left_mid.x, left_mid.y + _baseline(size)), text, HORIZONTAL_ALIGNMENT_LEFT, -1, size, color)


func _baseline(size: int) -> float:
	return (_font.get_ascent(size) - _font.get_descent(size)) / 2.0


func _round_rect(rect: Rect2, fill: Color, radius: int, border := Color.TRANSPARENT) -> void:
	var box := StyleBoxFlat.new()
	box.bg_color = fill
	box.set_corner_radius_all(radius)
	if border.a > 0.0:
		box.border_color = border
		box.set_border_width_all(1)
	draw_style_box(box, rect)


## Rasteriza el SVG a 4x y mide su centroide de alfa: `offset` (en fracciones del tamano)
## desplaza el icono para que su centro visual, no su caja, quede en el centro del medallon.
static func _rasterize(svg: String) -> Dictionary:
	var image := Image.new()
	image.load_svg_from_string(svg, 4.0)
	var sum := Vector2.ZERO
	var total := 0.0
	for y in image.get_height():
		for x in image.get_width():
			var a := image.get_pixel(x, y).a
			if a > 0.0:
				sum += Vector2(x + 0.5, y + 0.5) * a
				total += a
	var size := Vector2(image.get_size())
	var centroid := sum / total if total > 0.0 else size / 2.0
	return {"tex": ImageTexture.create_from_image(image), "offset": (size / 2.0 - centroid) / size.x}
