extends Node2D
## Selector de juego: lo unico que no existe en el original. Une los tres juegos en uno
## mostrando el arte y el logo de cada uno; el resto del juego es el original.
##
## La interfaz sigue a power-of-chaos-godot (mismo diseno que GameSelectActivity de
## Android): arte del juego elegido + logo, columna centrada con sombra, placas de juego
## y ENTRAR, herramientas arriba a la derecha y esquina abajo a la izquierda.

## Composicion pensada en 800x600; se centra en la pantalla visible, que en el selector se
## estira al formato del monitor (aspecto EXPAND). El resto del juego sigue en 4:3 (KEEP).
const DESIGN := Vector2(800, 600)
const SLOT := Vector2(225, 150)          # caja en la que se encaja el logo de arriba
const DIM := Color(0.4, 0.4, 0.45)
const GOLD := Color(1.0, 0.82, 0.3)
const GOLD_LIGHT := Color(1.0, 0.95, 0.7)
const OUTLINE := Color(0.35, 0.08, 0.02)

## Tema por juego, igual que GameTheme.of de Android y power-of-chaos-godot.
const THEMES := [
	{"accent": Color("#ffe27a"), "edge": Color("#d4af37"), "top": Color("#603812")},  # yugi
	{"accent": Color("#9af2ff"), "edge": Color("#3fb8d8"), "top": Color("#124060")},  # kaiba
	{"accent": Color("#ffc060"), "edge": Color("#e0662a"), "top": Color("#672416")},  # joey
]
const TEXT_ON_LIT := Color("#1a1004")
const GREY := Color("#77705e")
const COLUMN_WIDTH := 400.0
const COLUMN_TOP := 349.0               # en DESIGN: centra la columna en el recuadro medido del arte
## Proporcion que ocupa el logo pintado de Yugi/Joey en el arte (0.6 de ancho, 0.49 de
## alto, medido de sus texturas 478x296 y 560x310 sobre 800x600): el logo superpuesto de
## Kaiba se escala igual, estirando como el fondo, para no verse chico al lado.
const LOGO_SPAN := Vector2(0.6, 0.49)
const PLATE_HEIGHT := 42.0
## Objetivo tactil minimo de Android (dp). En escritorio no se aplica.
const TOUCH_DP := 48.0
## Margen inferior de la columna cuando el piso tactil la hace mas alta.
const COLUMN_BOTTOM := 31.0
## Halo de la placa elegida: tamano extra, textura y pulso del enfasis.
const GLOW_SIZE := Vector2(110, 52)
const GLOW_TEXTURE_SIZE := Vector2i(192, 96)
const GLOW_MAX_ALPHA := 0.55
const GLOW_PERIOD := 3.0
const LANG_CODES := {"s": "ES", "e": "EN", "g": "DE", "f": "FR", "i": "IT", "j": "JA", "p": "PT"}
## Etiquetas de las placas por idioma (los titulos de los juegos son nombres propios).
const ENTER_TEXT := {"s": "ENTRAR", "e": "ENTER", "g": "EINTRETEN", "f": "ENTRER", "i": "ENTRA", "j": "入る", "p": "ENTRAR"}
const CHOOSE_TEXT := {"s": "ELEGÍ UN JUEGO", "e": "CHOOSE A GAME", "g": "WÄHLE EIN SPIEL", "f": "CHOISIS UN JEU", "i": "SCEGLI UN GIOCO", "j": "ゲームを選ぶ", "p": "ESCOLHA UM JOGO"}

## Musica original del juego elegido, la misma de su pantalla de titulo (referencia:
## Android AudioDirector.onTitle: menu.wav / m_title.wav / m_menu.wav). El tema propio
## del reference ya no se usa.
const MUSIC := {
	"yugi": "yugi/voice/stream/menu.wav",
	"kaiba": "kaiba/voice/stream/m_title.wav",
	"joey": "joey/voice/stream/m_menu.wav",
}
const MUSIC_DB := 0.0
const SILENT_DB := -60.0
const LOOP_FADE := 2.5                    # segundos de fundido al empezar y al acabar la vuelta
const EXIT_FADE := 0.4                    # fundido de salida al elegir juego

var _selected_index := 0
var _was_locked := false                    # ultimo estado del bloqueo de Drive aplicado a las placas
var _music := AudioStreamPlayer.new()
var _controls: Node2D = preload("res://ui/launcher/launcher_controls.gd").new()
var _leaving := false
var _started := false                     # ya sono la primera vuelta
var _looped := false                      # vuelta actual es una repeticion (entra con fundido)
var _time := 0.0
## Halos por color: se generan una sola vez.
var _glows := {}
var _font: Font
var _screen := DESIGN                    # pantalla visible
var _origin := Vector2.ZERO              # esquina de la composicion DESIGN centrada en ella
var import_mode := false
## En la pantalla de importacion los titulos sin instalar tambien se eligen
## (para traer sus archivos); la biblioteca de Android los deja deshabilitados.
var plates_enabled_for_missing := false
## En la vista de importacion el logo se muestra mas chico y arriba: la columna es alta.
var logo_compact := false
var logo_y := 170.0
## Piso tactil en unidades de diseno (0 = sin piso, escritorio). Se fija una sola
## vez en _ready, antes de crear las placas.
var _touch_floor := 0.0
const Tips = preload("res://ui/launcher/tooltip_texts.gd")
const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")
const Mods = preload("res://core/mods.gd")
var _continue_duel := preload("res://ui/launcher/continue_duel.gd").new()
## Registro ordenado de mods instalados (content.cfg) y si la lista de titulos los
## muestra en vez de los tres juegos originales.
var _mods: Array = []
## Perfil resuelto de cada mod (motor, carpeta de datos y base de cartas).
var _mods_profiles: Array = []
var _mods_view := false

# --- interfaz de la referencia -------------------------------------------------------------
var _logo := Sprite2D.new()              # logo del juego elegido, arriba y centrado
var _column := VBoxContainer.new()       # columna centrada con las placas
var _plates: Array[Button] = []
var _enter: Button
var _tools := HBoxContainer.new()        # arriba a la derecha
var _corner := HBoxContainer.new()       # abajo a la izquierda
var _top_left := HBoxContainer.new()     # arriba a la izquierda (Info)
var _tool_settings: Button
var _tool_language: Button
var _tool_sound: Button
var _tool_feedback: Button
var _corner_sync: Button
var _corner_info: Button
## Placa Mods/Base junto a Info: solo existe con mods registrados.
var _mods_plate: Button
var _corner_import: Button
var _exit_button: Button
var _update_button: Button
var _update_bar := ProgressBar.new()
## El historial de la version ya se abrio en esta sesion (una sola vez).
var _notes_opened := false
var _sync_panel: AcceptDialog
## Aviso de datos faltantes (sin contenido no se entra al juego).
var _notice := AcceptDialog.new()
## Controles restilizados por el port (se repinta su estilo con el juego elegido).
var _styled: Array[Control] = []


func _enter_tree() -> void:
	get_tree().root.content_scale_aspect = Window.CONTENT_SCALE_ASPECT_EXPAND


func _exit_tree() -> void:
	_music.stop()
	_music.stream = null


func _ready() -> void:
	_font = NativeFont.letters(Assets.lang)
	# Antes de crear las placas: su altura depende del piso tactil del dispositivo.
	_touch_floor = _compute_touch_floor()
	add_child(_logo)
	_build_column()
	_build_tools()
	_build_corner()
	_exit_button = _plate_button("", false)
	_exit_button.pressed.connect(_request_exit)
	add_child(_exit_button)
	# Placa de actualizar: solo aparece si el chequeo encontro un release mas nuevo.
	_update_button = _plate_button("", false)
	_update_button.visible = false
	_update_button.pressed.connect(_update_now)
	add_child(_update_button)
	# Barra de progreso de la descarga: la placa sola parece trabada mientras baja.
	_update_bar.visible = false
	_update_bar.show_percentage = false
	var bar_background := StyleBoxFlat.new()
	bar_background.bg_color = Color(0, 0, 0, 0.6)
	bar_background.set_corner_radius_all(4)
	var bar_fill := StyleBoxFlat.new()
	bar_fill.bg_color = GOLD_LIGHT
	bar_fill.set_corner_radius_all(4)
	_update_bar.add_theme_stylebox_override("background", bar_background)
	_update_bar.add_theme_stylebox_override("fill", bar_fill)
	add_child(_update_bar)
	Updates.changed.connect(_refresh_update)
	Updates.changed.connect(_maybe_show_notes)
	# Un mod dejo la biblioteca en su carpeta de datos: al volver al selector se restaura.
	Mods.leave()
	_reload_mods()
	_restore_selected()
	_layout()
	get_viewport().size_changed.connect(_layout)
	_apply()
	add_child(_controls)
	# La referencia reemplaza los medallones por placas: el panel y los dialogos siguen.
	_controls.chrome_visible = false
	_controls.exit_requested.connect(_request_exit)
	# Panel de sincronizacion estilo Android: packs en zip, progreso y Google Drive.
	_sync_panel = preload("res://ui/launcher/sync_panel.gd").new()
	add_child(_sync_panel)
	_sync_panel.drive_requested.connect(_controls.open_cloud_dialog)
	_sync_panel.packs_imported.connect(_on_packs_imported)
	_notice.title = "Power of Chaos"
	DialogTheme.apply(_notice)
	add_child(_notice)
	Audio.stop_music()
	_music.bus = Audio.LAUNCHER_MUSIC_BUS
	_controls.changed.connect(_update_music_mute)
	_update_music_mute()
	_music.finished.connect(_start_music)
	add_child(_music)
	_start_music()
	_controls.changed.connect(_language_updated)
	_continue_duel.sync_required.connect(_controls.open_cloud_dialog)
	add_child(_continue_duel)
	_language_updated()
	_layout()
	# El pie de release ya no ocupa la pantalla, pero las actualizaciones se siguen
	# consultando en silencio (Info enlaza al release de GitHub).
	Updates.check_once()
	_maybe_show_notes()
	# Anuncios del hub despues del chequeo de actualización (una vez por apertura).
	_maybe_show_announcements()


func _build_column() -> void:
	_column.add_theme_constant_override("separation", 8)
	add_child(_column)
	for i in Game.GAMES.size():
		var plate := _plate_button("", false)
		plate.pressed.connect(_press_plate.bind(i))
		_column.add_child(plate)
		_plates.append(plate)
	_enter = _plate_button("", false, false)
	_enter.pressed.connect(func() -> void: _choose(_selected_index))
	_column.add_child(_enter)


func _build_tools() -> void:
	_tools.add_theme_constant_override("separation", 8)
	add_child(_tools)
	_tool_settings = _plate_button("", false)
	_tool_settings.pressed.connect(func() -> void: _controls._open_panel(true))
	_tools.add_child(_tool_settings)
	_tool_language = _plate_button("", false)
	_tool_language.pressed.connect(_cycle_language)
	_tools.add_child(_tool_language)
	_tool_sound = _plate_button("", false)
	_tool_sound.pressed.connect(_toggle_sound)
	_tools.add_child(_tool_sound)


func _build_corner() -> void:
	_corner.add_theme_constant_override("separation", 8)
	add_child(_corner)
	_top_left.add_theme_constant_override("separation", 8)
	_top_left.position = Vector2(10, 10)
	add_child(_top_left)
	# Feedback del hub justo arriba de Sincronizar (columna propia en la esquina).
	var corner_column := VBoxContainer.new()
	corner_column.add_theme_constant_override("separation", 8)
	_corner.add_child(corner_column)
	_tool_feedback = _plate_button("", false)
	_tool_feedback.pressed.connect(_open_feedback)
	corner_column.add_child(_tool_feedback)
	_corner_sync = _plate_button("", false)
	_corner_sync.pressed.connect(_open_sync)
	corner_column.add_child(_corner_sync)
	_corner_info = _plate_button("", false)
	_corner_info.pressed.connect(_open_info)
	_top_left.add_child(_corner_info)
	# Junto a Info: alterna entre la lista de juegos y la de mods instalados.
	_mods_plate = _plate_button("", false)
	# El registro pudo leerse antes de crear la placa: se sincroniza aca.
	_mods_plate.visible = not _mods.is_empty()
	_mods_plate.pressed.connect(_toggle_mods_view)
	_top_left.add_child(_mods_plate)
	_corner_import = _plate_button("", false)
	_corner_import.pressed.connect(_open_import)
	# Mismo alto que Sincronizar: la columna de Comentarios/Sincronizar es mas alta y lo estiraba.
	_corner_import.size_flags_vertical = Control.SIZE_SHRINK_END
	_corner.add_child(_corner_import)


## Sincronizar: panel de Android (packs en zip, progreso y Drive) con el idioma del port.
func _open_sync() -> void:
	_sync_panel.lang = {"s": "es", "j": "ja", "p": "pt"}.get(Assets.lang, "en")
	_sync_panel._refresh()  # mide con su contenido real antes de abrir
	_sync_panel.popup_centered()


## Feedback del hub: el formulario y la lista de mis reportes viven en su ventana.
func _open_feedback() -> void:
	var dialog: AcceptDialog = preload("res://ui/launcher/feedback_dialog.gd").new()
	add_child(dialog)
	dialog.popup_centered()


## Un pack instalado cambia biblioteca, arte y musica.
func _on_packs_imported() -> void:
	_apply()
	_restart_music()


## La placa ISO/carpeta: en la base de escritorio abre el importador del launcher.
func _open_import() -> void:
	Game.goto(load("res://ui/launcher/content_setup.gd").new())


## Texto de la placa de importacion (Android la cambia por el dialogo de recursos).
func _import_label() -> String:
	return _t("Importar / Exportar", "Import / Export", "Importieren / Exportieren",
			"Importer / Exporter", "Importa / Esporta", "インポート / エクスポート", "Importar / Exportar")


# --- mods ---------------------------------------------------------------------------------

## Lee el registro guardado en el perfil y refresca la placa Mods/Base.
func _reload_mods() -> void:
	var entries: Array = Mods.load_entries()
	print("launcher: mods=%d" % entries.size())
	_set_mods(entries)


## Fija la lista de mods (el registro real o entradas sinteticas de prueba).
func _set_mods(entries: Array) -> void:
	_mods = entries
	_mods_profiles = []
	for item: Dictionary in _mods:
		var profile := Mods.profile(item)
		# Diagnostico en logcat (adb logcat -s godot): por que un mod no queda jugable.
		print("mod: %s playable=%s base=%s card=%s dir=%s" % [profile.name, profile.playable,
				profile.base, profile.card.get("state", ""), profile.data_dir])
		_mods_profiles.append(profile)
	if _mods.is_empty() and _mods_view:
		_mods_view = false
	if _mods_plate != null:
		_mods_plate.visible = not _mods.is_empty()
		_mods_plate.text = _mods_toggle_label()
	_sync_plates()


## El mod elegido previsualiza su biblioteca en el selector, para que fondo y musica
## sean los suyos sin entrar a jugarlo. Solo reindica si la carpeta cambio.
func _sync_preview() -> void:
	var dir := ""
	if _mods_view and _selected_index >= 0 and _selected_index < _mods.size():
		dir = Mods.data_dir(_mods[_selected_index])
	if Assets.preview_dir == dir:
		return
	Assets.preview_dir = dir
	Assets.reindex()


## La placa Mods/Base alterna la lista de titulos: los tres juegos o los mods en el
## orden en que el jugador los instalo.
func _toggle_mods_view() -> void:
	if _mods.is_empty():
		return
	_mods_view = not _mods_view
	_selected_index = 0
	if _mods_plate != null:
		_mods_plate.text = _mods_toggle_label()
	_sync_plates()
	_apply()
	_restart_music()


func _mods_toggle_label() -> String:
	if _mods_view:
		return _t("Base", "Base", "Basis", "Base", "Base", "ベース", "Base")
	return _t("Mods", "Mods", "Mods", "Mods", "Mods", "MODS", "Mods")


## Titulos de la lista activa: los tres juegos o los mods en su orden de instalacion.
func _active_titles() -> Array:
	var titles := []
	if _mods_view:
		for item in _mods:
			titles.append(str(item.get("name", "")))
		return titles
	for game in Game.GAMES:
		titles.append(Game.TITLES[game])
	return titles


## Ajusta la cantidad de placas a la lista activa: agrega las que faltan antes de
## ENTRAR y oculta las que sobran (los indices de las existentes no cambian).
func _sync_plates() -> void:
	var titles := _active_titles()
	while _plates.size() < titles.size():
		var index := _plates.size()
		var plate := _plate_button("", false)
		plate.pressed.connect(_press_plate.bind(index))
		_column.add_child(plate)
		_column.move_child(plate, index)
		_plates.append(plate)
	for i in _plates.size():
		_plates[i].visible = i < titles.size()
		_plates[i].text = titles[i] if i < titles.size() else ""
	_refresh_tooltips()
	_layout()


## Motivo por el que un mod listado todavia no se puede jugar, con el detalle exacto:
## motor detectado, estado de la base de cartas y si la carpeta esta convertida.
func _mod_reason(index: int) -> String:
	var profile: Dictionary = _mods_profiles[index] if index >= 0 and index < _mods_profiles.size() else {}
	if profile.is_empty():
		return ""
	var lines: Array[String] = []
	var base := str(profile.get("base", ""))
	if base == "":
		lines.append(_t("Motor no reconocido.", "Engine not recognized.", "Engine nicht erkannt.",
				"Moteur non reconnu.", "Motore non riconosciuto.", "エンジンを認識できません。", "Motor não reconhecido."))
	else:
		lines.append(_t("Motor: %s", "Engine: %s", "Engine: %s", "Moteur : %s", "Motore: %s",
				"エンジン: %s", "Motor: %s") % str(Game.TITLES.get(base, base)))
	var card: Dictionary = profile.get("card", {})
	match str(card.get("state", "missing")):
		"pack_short":
			lines.append(_t("Base de cartas incompleta: card_pack.bin tiene %d B y card_id.bin %d B (%d cartas)."
					% [int(card.get("card_pack_bytes", 0)), int(card.get("expected_bytes", 0)), int(card.get("cards", 0))],
					"Card database incomplete: card_pack.bin is %d B but card_id.bin is %d B (%d cards)."
					% [int(card.get("card_pack_bytes", 0)), int(card.get("expected_bytes", 0)), int(card.get("cards", 0))]))
		"missing":
			lines.append(_t("Sin base de cartas (card_id.bin / card_pack.bin).",
					"No card database (card_id.bin / card_pack.bin)."))
	if not bool(profile.get("converted", false)):
		lines.append(_t("La carpeta es la instalación original: el juego lee datos convertidos.",
				"The folder is the original installation: the game reads converted data."))
	elif base != "" and not bool(profile.get("playable", false)) \
			and str(card.get("state", "")) == "ok":
		lines.append(_t("Faltan los datos de %s en la carpeta convertida." % str(Game.TITLES.get(base, base)),
				"%s data is missing from the converted folder." % str(Game.TITLES.get(base, base))))
	return "\n".join(lines)


# --- placas y botones (titleButton del web / theme.plate de Android) ------------------------

## Tema del juego: las placas toman su acento (referencia: THEMES[max(0, _selected)]).
## En la vista de mods manda el linaje del mod elegido.
func _theme(index: int) -> Dictionary:
	if _mods_view:
		var at := Game.GAMES.find(_selected_mod_base())
		if at >= 0:
			return THEMES[clampi(at, 0, THEMES.size() - 1)]
	return THEMES[clampi(index, 0, THEMES.size() - 1)]


func _plate(lit: bool, enabled := true) -> StyleBoxFlat:
	var colors := _theme(_selected_index)
	var sb := StyleBoxFlat.new()
	if lit:
		sb.bg_color = colors["accent"]
	elif enabled:
		sb.bg_color = colors["top"]  # placa oscura (el original degrada a mas oscuro)
	else:
		sb.bg_color = Color(0.12, 0.1, 0.06, 0.7)
	sb.border_color = Color.WHITE if lit else (colors["edge"] if enabled else GREY)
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
	b.custom_minimum_size = Vector2(0, maxf(height, _touch_floor))
	b.add_theme_font_size_override("font_size", 17)
	b.focus_mode = Control.FOCUS_NONE
	_restyle(b, lit, enabled)
	b.disabled = not enabled
	return b


## Estilo del hover: borde en acento y fondo un poco mas claro (feedback visible).
func _hover_plate(enabled := true) -> StyleBoxFlat:
	var style := _plate(false, enabled)
	if enabled:
		style.bg_color = _theme(_selected_index)["top"].lightened(0.14)
		style.border_color = _theme(_selected_index)["accent"]
	return style


## Aplica la estetica del juego elegido a una placa ya creada (se repite en _apply
## para que TODOS los botones cambien de color con la seleccion).
func _restyle(button: Button, lit: bool, enabled := true) -> void:
	# Tipografia del original para el idioma activo (MS Gothic en japones).
	var colors := _theme(_selected_index)
	button.add_theme_font_override("font", _font)
	button.add_theme_stylebox_override("normal", _plate(lit, enabled))
	button.add_theme_stylebox_override("hover", _plate(lit, enabled) if lit else _hover_plate(enabled))
	button.add_theme_stylebox_override("pressed", _plate(true, enabled))
	button.add_theme_stylebox_override("disabled", _plate(false, false))
	button.add_theme_color_override("font_color", TEXT_ON_LIT if lit else (colors["accent"] if enabled else GREY))
	button.add_theme_color_override("font_hover_color", TEXT_ON_LIT if lit else colors["accent"].lightened(0.2))
	button.add_theme_color_override("font_pressed_color", TEXT_ON_LIT)
	button.add_theme_color_override("font_disabled_color", GREY)
	button.mouse_default_cursor_shape = Control.CURSOR_POINTING_HAND


func _style_control(control: Control) -> void:
	if not _styled.has(control):
		_styled.append(control)
	_restyle_control(control)


## El estilo de los controles importados tambien sigue al juego elegido.
func _restyle_control(control: Control) -> void:
	control.add_theme_font_override("font", _font)
	control.add_theme_color_override("font_color", GOLD_LIGHT)
	control.add_theme_font_size_override("font_size", 14)
	control.add_theme_color_override("font_hover_color", Color.WHITE)
	control.add_theme_color_override("font_disabled_color", Color(GOLD_LIGHT, 0.35))
	for state in ["normal", "hover", "pressed", "focus", "disabled"]:
		var style := _plate(state in ["hover", "pressed"], state not in ["disabled"])
		if state == "hover":
			style = _hover_plate()
		style.draw_center = state != "focus"
		control.add_theme_stylebox_override(state, style)


func _t(es: String, en: String, de := "", fr := "", it := "", ja := "", pt := "") -> String:
	match Assets.lang:
		"s": return es
		"g": return de if de != "" else en
		"f": return fr if fr != "" else en
		"i": return it if it != "" else en
		"j": return ja if ja != "" else en
		"p": return pt if pt != "" else en
	return en


func _folder_label() -> String:
	return {"s": "Carpeta", "e": "Folder", "g": "Ordner", "f": "Dossier", "i": "Cartella", "p": "Pasta", "j": "フォルダー"}.get(Assets.lang, "Folder")


# --- disposicion ---------------------------------------------------------------------------

## Recoloca todo al cambiar el tamano visible (ventana redimensionada o maximizada).
func _layout() -> void:
	_screen = get_viewport_rect().size
	_origin = ((_screen - DESIGN) / 2.0).floor()
	_layout_plates()
	_layout_corners()
	_layout_continue()
	queue_redraw()


## Columna central: ancho comun de las placas, posicion vertical del diseno y logo.
func _layout_plates() -> void:
	var column_width := minf(COLUMN_WIDTH, _screen.x - 32.0)
	var plate_height := maxf(PLATE_HEIGHT, _touch_floor)
	for plate in _plates:
		plate.custom_minimum_size = Vector2(column_width, plate_height)
	_enter.custom_minimum_size = Vector2(column_width, plate_height)
	_column.position = Vector2((_screen.x - column_width) / 2.0,
			_origin.y + _column_top(plate_height))
	_column.size = Vector2(column_width, 0)
	# Logo arriba, centrado: su escala depende de la pantalla y de la textura.
	var center_y := logo_y * 0.62 if logo_compact else logo_y
	_logo.position = Vector2(_screen.x / 2.0, _origin.y + center_y)
	_fit_logo()


## Tope vertical de la columna. Con piso tactil la columna crece, asi que se
## ancla por abajo para no salirse del diseno ni pisar el logo.
func _column_top(plate_height: float) -> float:
	if _touch_floor <= 0.0:
		return COLUMN_TOP
	var sep := float(_column.get_theme_constant("separation"))
	var items := _plates.size() + 1
	var column_height := items * plate_height + (items - 1) * sep
	return minf(COLUMN_TOP, _screen.y - COLUMN_BOTTOM - column_height)


## Piso tactil del dispositivo en unidades de diseno: la altura que hace falta
## para que una placa alcance TOUCH_DP px fisicos. En escritorio devuelve 0.
func _compute_touch_floor() -> float:
	if not Paths.android_platform():
		return 0.0
	var viewport := get_viewport_rect().size
	if viewport.x <= 0.0 or viewport.y <= 0.0:
		return 0.0
	var window := get_tree().root
	var scale := minf(float(window.size.x) / viewport.x, float(window.size.y) / viewport.y)
	var density := float(DisplayServer.screen_get_dpi()) / 160.0
	return touch_floor(density, scale)


## Conversion dp -> unidades de diseno. `density` es dpi/160 y `scale` los px
## fisicos por unidad de diseno; un 0 en cualquiera de los dos desactiva el piso.
static func touch_floor(density: float, scale: float) -> float:
	if density <= 0.0 or scale <= 0.0:
		return 0.0
	return ceilf(TOUCH_DP * density / scale)


## Herramientas arriba a la derecha, esquina abajo a la izquierda y placa de salir abajo.
func _layout_corners() -> void:
	_tools.position = Vector2(_screen.x - 10.0 - _tools.get_combined_minimum_size().x, 10.0)
	_corner.position = Vector2(10.0, _screen.y - 10.0 - _corner.get_combined_minimum_size().y)
	var exit_size := _exit_button.get_combined_minimum_size()
	_exit_button.size = exit_size
	_exit_button.position = Vector2(_screen.x - 10.0 - exit_size.x, _screen.y - 10.0 - exit_size.y)
	# A la izquierda de Salir, solo cuando hay actualizacion.
	var update_size := _update_button.get_combined_minimum_size()
	_update_button.size = update_size
	_update_button.position = Vector2(_exit_button.position.x - 10.0 - update_size.x, _screen.y - 10.0 - update_size.y)
	_update_bar.size = Vector2(update_size.x, 8.0)
	_update_bar.position = Vector2(_update_button.position.x, _update_button.position.y - 16.0)


## Boton de continuar partida, centrado bajo el logo.
func _layout_continue() -> void:
	_continue_duel.size = Vector2(264, 58)
	_continue_duel.position = Vector2((_screen.x - _continue_duel.size.x) / 2.0, _origin.y + (6 if import_mode else 190))


func _start_music() -> void:
	if _leaving:
		return
	_looped = _started
	_started = true
	_music.stream = _track_stream()
	if _music.stream == null:
		return  # sin pack no hay musica original (Android tampoco la tiene).
	_music.volume_db = SILENT_DB if _looped else _volume_db(1.0)
	_music.play()


## Pista original del juego elegido desde el pack instalado (sin pista en la vista de mods).
func _track_stream() -> AudioStream:
	var game := _selected_id()
	if not MUSIC.has(game):
		return null
	var path := Assets.resolve(MUSIC[game])
	return Audio._load(path) if path != "" else null


## Cambia la pista con la seleccion, como playMusic(game) del selector de Android.
func _restart_music() -> void:
	if _leaving:
		return
	_music.stop()
	_started = false
	_looped = false
	_start_music()


## Nivel del fundido (0..1) por el volumen y el silencio elegidos en los botones.
func _volume_db(fade: float) -> float:
	var linear: float = fade * _controls.level()
	return maxf(linear_to_db(maxf(linear, 0.00001)), SILENT_DB) + MUSIC_DB


## Volumen segun la posicion en la vuelta: sube al empezar y baja antes del final. Se
## interpola en lineal (no en dB) para que el fundido se oiga uniforme.
func _update_music() -> void:
	if _leaving or not _music.playing:
		return
	var pos := _music.get_playback_position()
	var length := _music.stream.get_length() if _music.stream != null else 0.0
	# La primera vuelta entra de golpe al abrir el launcher; las siguientes, con fundido.
	var fade_in := LOOP_FADE if _looped else 0.0
	var level := clampf((length - pos) / LOOP_FADE, 0.0, 1.0)
	if fade_in > 0.0:
		level = minf(level, pos / fade_in)
	_music.volume_db = _volume_db(level)


func _update_music_mute() -> void:
	Audio.set_launcher_music_muted(_controls.level() == 0.0)


# --- acciones ------------------------------------------------------------------------------

## Idiomas que ofrece la placa (los de la interfaz; Android y escritorio los mismos).
func _language_keys() -> Array:
	return Assets.LANGUAGES.keys()


func _cycle_language(step := 1) -> void:
	var keys := _language_keys()
	var index := keys.find(Assets.lang)
	Assets.remember_language(keys[wrapi(index + step, 0, keys.size())])
	_language_updated()


func _language_updated() -> void:
	if not Assets.LANGUAGES.has(Assets.lang):
		Assets.set_language(Assets.LANG_FALLBACK)
	_refresh_font()
	_refresh_texts()
	_refresh_tooltips()
	_continue_duel.refresh()
	_apply()
	# Los textos nuevos cambian el tamano minimo de los grupos de botones: sin
	# recolocar, la fila de herramientas desborda su posicion vieja.
	_layout()
	queue_redraw()


## Misma instancia de fuente: se le cambian las caras en vez de reemplazarla, que en
## headless dispara un error de shaping al soltar la anterior.
func _refresh_font() -> void:
	var faces := NativeFont.faces(Assets.lang)
	if _font.font_names != faces:
		_font.font_names = faces
	_controls.refresh_font()


## Textos de las placas que dependen del idioma (y del estado de actualizacion).
func _refresh_texts() -> void:
	_tool_language.text = LANG_CODES.get(Assets.lang, str(Assets.lang).to_upper())
	_tool_language.tooltip_text = Tips.text("language", Assets.lang)
	_tool_settings.text = _t("Ajustes", "Settings", "Einstellungen", "Réglages", "Impostazioni", "設定", "Configurações")
	_tool_feedback.text = _t("Comentarios", "Feedback", "Feedback", "Retours", "Feedback", "ご意見", "Feedback")
	_update_sound()
	_refresh_update()
	_corner_sync.text = _t("Sincronizar", "Sync", "Synchronisieren", "Synchroniser", "Sincronizza", "同期", "Sincronizar")
	_corner_info.text = _t("Info", "Info", "Info", "Infos", "Info", "情報", "Info")
	if _mods_plate != null:
		_mods_plate.text = _mods_toggle_label()
		_mods_plate.tooltip_text = _t("Mods instalados", "Installed mods", "Installierte Mods",
				"Mods installés", "Mod installati", "インストール済み MOD", "Mods instalados")
	_corner_import.text = _import_label()
	_corner_import.tooltip_text = Tips.text("import", Assets.lang)
	_exit_button.text = _t("Salir", "Exit", "Beenden", "Quitter", "Esci", "終了", "Sair")


## Cada placa explica qué hace al pasar el mouse (hover con información).
func _refresh_tooltips() -> void:
	for i in _plates.size():
		if _mods_view:
			_plates[i].tooltip_text = _mod_reason(i) if i < _mods.size() else ""
		elif i < Game.GAMES.size():
			_plates[i].tooltip_text = Game.TITLES[Game.GAMES[i]]
	_enter.tooltip_text = _t("Abrir el juego elegido", "Open the chosen game", "Gewähltes Spiel öffnen",
			"Ouvrir le jeu choisi", "Apri il gioco scelto", "選んだゲームを開く", "Abrir o jogo escolhido")
	_tool_settings.tooltip_text = Tips.text("settings", Assets.lang)
	_tool_feedback.tooltip_text = _t("Reportar un error o dejar una sugerencia",
			"Report a bug or leave a suggestion", "Fehler melden oder etwas vorschlagen",
			"Signaler un bug ou suggérer une idée", "Segnala un errore o proponi qualcosa",
			"不具合の報告や提案", "Relatar um erro ou deixar uma sugestão")
	_tool_language.tooltip_text = Tips.text("language", Assets.lang)
	_tool_sound.tooltip_text = Tips.text("mute" if not _controls.muted else "unmute", Assets.lang)
	_corner_sync.tooltip_text = Tips.text("cloud", Assets.lang)
	_corner_info.tooltip_text = _t("Información y créditos", "Info and credits", "Info und Danksagung",
			"Infos et crédits", "Info e crediti", "情報とクレジット", "Informações e créditos")
	_corner_import.tooltip_text = Tips.text("import", Assets.lang)
	_exit_button.tooltip_text = Tips.text("exit", Assets.lang)


func _toggle_sound() -> void:
	_controls._toggle_mute()
	# El estado mostrado es el del control, no el bus: el mute va al bus de la musica.
	_update_sound()
	_tool_sound.tooltip_text = Tips.text("mute" if not _controls.muted else "unmute", Assets.lang)


func _update_sound() -> void:
	var muted: bool = _controls.muted
	_tool_sound.text = _t("Sonido", "Sound", "Ton", "Son", "Audio", "サウンド", "Som") + " " \
			+ Assets.pick("ON" if not muted else "OFF", "ON" if not muted else "OFF", "オン" if not muted else "オフ")


## La placa de actualizar existe cuando hay un release mas nuevo publicado: si se puede
## instalar sola descarga el paquete; si la firma no coincide ("manual"), abre los releases.
func _refresh_update() -> void:
	var manual: bool = Updates.state == "manual"
	_update_button.visible = Updates.available != "" or manual
	_update_bar.visible = Updates.state == "downloading"
	_update_button.text = _t("Actualizar", "Update", "Aktualisieren", "Mettre à jour", "Aggiorna", "更新", "Atualizar") \
			+ (" " + Updates.available if Updates.available != "" else (" · GitHub" if manual else ""))
	_update_button.tooltip_text = Updates.detail if manual and Updates.detail != "" else Updates.REPOSITORY + "/releases"
	_layout()


## Descarga el APK/EXE publicado y abre el instalador del sistema, o abre los releases
## cuando la instalacion automatica no es posible (otra firma, version distinta).
func _update_now() -> void:
	if Updates.available != "":
		Updates.download()
	else:
		OS.shell_open(Updates.REPOSITORY + "/releases")


## Actualizaciones: el pie ya no ocupa la pantalla; Info enlaza al release de GitHub.
func _request_update() -> void:
	if not _leaving:
		OS.shell_open(Updates.REPOSITORY + "/releases")


## La placa solo elige el juego; ENTRAR lo abre (como el selector de Android).
## Las subclases pueden ampliarlo (content_setup muestra sus botones de importacion).
func _press_plate(index: int) -> void:
	_select_game(index)
	_remember_selected()


## Recuerda el juego elegido entre aperturas (solo acciones explicitas, no el hover).
## La vista de mods no se guarda: al reabrir siempre se arranca en los tres juegos.
func _remember_selected() -> void:
	if _mods_view:
		return
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	config.set_value("launcher", "game", Game.GAMES[clampi(_selected_index, 0, Game.GAMES.size() - 1)])
	config.save(Paths.settings_path())


## Restaura el juego elegido la ultima vez.
func _restore_selected() -> void:
	var config := ConfigFile.new()
	if config.load(Paths.settings_path()) != OK:
		return
	var index := Game.GAMES.find(str(config.get_value("launcher", "game", Game.GAMES[0])))
	_selected_index = clampi(index, 0, Game.GAMES.size() - 1)


## Cambia el juego elegido (mouse, teclado o placas), repinta la estetica y pasa la
## musica original de ese juego.
func _select_game(index: int) -> void:
	if index == _selected_index:
		return
	_selected_index = index
	_apply()
	_restart_music()


func _choose(index: int) -> void:
	if _mods_view:
		# Un mod jugable entra por el motor de su juego base; si no, se explica el motivo.
		if _available(index) and not _leaving:
			_open_game(index)
		else:
			_notice.title = _title_of(index)
			_notice.dialog_text = _mod_reason(index)
			_notice.popup_centered()
		return
	if not _available(index):
		Game.open_launcher()
		return
	if _leaving:
		return
	_continue_duel.choose_game(_open_game.bind(index))


## El juego tiene datos cargados: no alcanza con estar en el inventario.
func _has_content(index: int) -> bool:
	if _mods_view:
		return _mod_playable(index)
	var game: String = Game.GAMES[index]
	for relative in ["catalog.json", "duel/field/fie_normal.png"]:
		if Assets.exists(game + "/" + relative):
			return true
	return false


func _open_game(index: int) -> void:
	var mod: Dictionary = _mods[index] if _mods_view and index >= 0 and index < _mods.size() else {}
	var title_id: String = str(Mods.route(mod).get("game", "")) if not mod.is_empty() \
			else (Game.GAMES[index] if index >= 0 and index < Game.GAMES.size() else "")
	if not _has_content(index):
		# Nada cargado: se avisa en vez de entrar a una pantalla en negro.
		_show_missing_notice(index)
		return
	_leaving = true
	_continue_duel.disabled = true
	_controls.set_process_input(false)
	_fade_out_to_game(title_id, mod)


## Aviso de datos faltantes para el titulo de la placa `index`.
func _show_missing_notice(index: int) -> void:
	_notice.dialog_text = _t(
		"Faltan los datos de %s: importalos (ISO, carpeta o recursos) antes de jugar." % _title_of(index),
		"Missing %s data: import it (ISO, folder or resources) before playing." % _title_of(index),
		"Fehlen die Daten von %s: importiere sie vor dem Spielen." % _title_of(index),
		"Il manque les données de %s : importe-les avant de jouer." % _title_of(index),
		"Servono i dati di %s: importali prima di giocare." % _title_of(index),
		"%s のデータがありません。プレイ前にインポートしてください。" % _title_of(index),
		"Faltam os dados de %s: importe-os (ISO, pasta ou recursos) antes de jogar." % _title_of(index))
	_notice.popup_centered()


## Fundido a negro (sobre todo el arbol), cambio de biblioteca si es un mod y apertura del
## titulo. La capa negra sobrevive al launcher: el cambio de formato ocurre bajo negro.
func _fade_out_to_game(title_id: String, mod: Dictionary) -> void:
	var cover := CanvasLayer.new()
	cover.layer = 100
	var black := ColorRect.new()
	black.color = Color.BLACK
	black.modulate.a = 0.0
	black.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	cover.add_child(black)
	get_tree().root.add_child(cover)
	var tween := create_tween()
	tween.set_parallel(true)
	tween.tween_property(_music, "volume_db", SILENT_DB, EXIT_FADE)
	tween.tween_property(black, "modulate:a", 1.0, EXIT_FADE)
	tween.chain().tween_callback(func() -> void:
		# Un mod cambia la biblioteca por su carpeta de datos antes de abrir el
		# flujo de su motor base (Joey para Marik).
		var started := Time.get_ticks_msec()
		if not mod.is_empty():
			Mods.enter(mod)
			print("launcher: mod enter ms=", Time.get_ticks_msec() - started)
			started = Time.get_ticks_msec()
		Game.open_title(title_id, "", cover)
		print("launcher: open_title ms=", Time.get_ticks_msec() - started))


## Nombre visible de la placa activa (juego original o mod).
func _title_of(index: int) -> String:
	if _mods_view:
		return str(_mods[index].get("name", "")) if index >= 0 and index < _mods.size() else ""
	return Game.TITLES[Game.GAMES[index]] if index >= 0 and index < Game.GAMES.size() else ""


func _request_exit() -> void:
	get_tree().quit()


## Info: ventana aparte con el panel de Android (juegos y credito).
## notes: abre con el historial de cambios desplegado (al entrar tras una actualizacion).
func _open_info(notes := false) -> void:
	var dialog: AcceptDialog = preload("res://ui/launcher/info_dialog.gd").new()
	add_child(dialog)
	dialog._fill()  # mide con su contenido real antes de abrir
	dialog.popup_centered()  # tamano = contenido, limitado por max_size
	# Despues del popup: about_to_popup vuelve a llamar a _fill() y borraria las notas.
	if notes:
		dialog._show_notes()
		dialog.reset_size()


## Las notas de la version se muestran una vez por version, apenas llegan del chequeo.
## El historial llega siempre (aunque ya estes al dia); release_notes solo si hay algo nuevo.
func _maybe_show_notes() -> void:
	if _notes_opened or _leaving or _mods_view:
		return
	if not notes_pending(_notes_seen_version(), Updates.current,
			notes_available(Updates.release_notes, Updates.release_history)):
		return
	_notes_opened = true
	_save_notes_seen(Updates.current)
	_open_info(true)


## Hay algo que mostrar: notas de una version nueva o el historial de releases.
static func notes_available(notes: String, history: Array) -> bool:
	return notes != "" or not history.is_empty()


## Hay algo que mostrar: hay notas y esta version todavia no las mostro.
static func notes_pending(stored: String, current: String, has_notes: bool) -> bool:
	return has_notes and stored != current


func _notes_seen_version() -> String:
	var config := ConfigFile.new()
	if config.load(Paths.settings_path()) != OK:
		return ""
	return str(config.get_value("updates", "notes_version", ""))


func _save_notes_seen(version: String) -> void:
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	config.set_value("updates", "notes_version", version)
	config.save(Paths.settings_path())


## Anuncios del hub: uno por vez, despues del chequeo de actualizacion y sin tapar otra
## ventana abierta (el historial de la version, por ejemplo). Toda falla es silenciosa.
func _maybe_show_announcements() -> void:
	if DisplayServer.get_name() == "headless" or _leaving:
		return
	var pending: Array = await Community.pending_announcements()
	if pending.is_empty() or _leaving:
		return
	var waited := 0.0
	while DialogTheme.any_visible() and waited < 20.0:
		await get_tree().create_timer(0.5).timeout
		waited += 0.5
	_show_next_announcement(pending)


## Abre el anuncio siguiente; al cerrarlo persiste su id y sigue con el resto.
func _show_next_announcement(items: Array) -> void:
	if items.is_empty() or _leaving:
		return
	var dialog: AcceptDialog = preload("res://ui/launcher/announcements_dialog.gd").new()
	add_child(dialog)
	dialog.dismissed.connect(_on_announcement_dismissed.bind(dialog, items))
	dialog.show_announcement(Community.localized(items[0], Community.lang_code(Assets.lang)), items.size() > 1)


func _on_announcement_dismissed(id: String, dialog: AcceptDialog, items: Array) -> void:
	Community.dismiss_announcement(id)
	dialog.queue_free()
	_show_next_announcement(items.slice(1))


func _process(delta: float) -> void:
	_time += delta
	_update_music()
	_fit_column()
	# El bloqueo de Drive apaga las placas al entrar y las rehabilita al salir.
	var locked_now := _sync_locked()
	if locked_now != _was_locked:
		_was_locked = locked_now
		_apply_plates(_active_titles(), locked_now)
		queue_redraw()
	# El halo de la placa elegida respira con _time.
	if not _leaving and not _mods_view:
		queue_redraw()
	if _update_bar.visible:
		var fraction := Updates.progress()
		if fraction >= 0.0:
			_update_bar.value = fraction * 100.0


## La columna crece con su contenido (filas de importacion que se revelan).
func _fit_column() -> void:
	var minimum := _column.get_combined_minimum_size()
	if _column.size.y != minimum.y:
		_column.size.y = minimum.y
		queue_redraw()
	# Si no entra a la altura de diseño, la columna sube: nunca se sale de la pantalla.
	var top := maxf(8.0, _screen.y - minimum.y - 30.0)
	var column_y := minf(_origin.y + COLUMN_TOP, top)
	if _column.position.y != column_y:
		_column.position.y = column_y
		queue_redraw()


func _sync_locked() -> bool:
	return not import_mode and CloudSync.blocks_game_entry()


## Id del juego elegido en la lista de los tres originales. En la vista de mods es el
## linaje del mod elegido, para que fondo, musica y tema sean los suyos.
func _selected_id() -> String:
	if Game.GAMES.is_empty():
		return ""
	if _mods_view:
		return _selected_mod_base()
	return Game.GAMES[clampi(_selected_index, 0, Game.GAMES.size() - 1)]


## Linaje (yugi | kaiba | joey) del mod seleccionado, o "" si no hay perfil.
func _selected_mod_base() -> String:
	if _selected_index < 0 or _selected_index >= _mods_profiles.size():
		return ""
	return str(_mods_profiles[_selected_index].get("base", ""))


## El juego se puede jugar (biblioteca de escritorio; Android lo sobrescribe con
## el inventario del paquete privado). Un mod solo cuando su perfil resuelve motor,
## datos convertidos y base de cartas.
func _available(index: int) -> bool:
	if _mods_view:
		return _mod_playable(index)
	if index < 0 or index >= Game.GAMES.size():
		return false
	return Paths.has_game(Game.GAMES[index])


## Un mod del registro tiene todo para jugarse (motor, datos y cartas).
func _mod_playable(index: int) -> bool:
	return index >= 0 and index < _mods_profiles.size() and bool(_mods_profiles[index].get("playable", false))


## Un titulo se puede elegir si esta instalado o si la pantalla ofrece importarlo.
func _clickable(index: int) -> bool:
	if _mods_view:
		return _available(index)
	return _available(index) or plates_enabled_for_missing


## Estados visuales de las placas (por juego y por disponibilidad).
func _apply() -> void:
	# Primero: el fondo, el tema y la musica de _apply dependen de la biblioteca vista.
	_sync_preview()
	var locked := _sync_locked()
	# El panel de ajustes usa el mismo tema que las placas del juego elegido.
	_controls.set_theme_colors(_theme(_selected_index))
	# Y todas las ventanas del selector (errores, Drive, Sincronizar) tambien.
	DialogTheme.set_palette(_theme(_selected_index))
	_continue_duel.refresh_theme()
	# Kaiba es el unico arte sin el nombre pintado; Yugi y Joey ya lo traen en el fondo.
	# La vista de mods no tiene arte propio: cada placa explica por que no se puede jugar.
	var titles := _active_titles()
	_logo.texture = _smooth(TitleArt.logo_texture(_selected_id())) if _selected_id() == "kaiba" else null
	_fit_logo()
	_was_locked = locked
	_apply_plates(titles, locked)
	_apply_enter()
	# Todas las demas placas (herramientas, esquina, salir) siguen al juego elegido.
	for button in [_tool_settings, _tool_language, _tool_sound, _tool_feedback, _corner_sync, _corner_info, _mods_plate, _corner_import, _exit_button, _update_button]:
		_restyle(button, false)
	_apply_download_bar()
	for control in _styled:
		_restyle_control(control)
	if not _leaving:
		_continue_duel.modulate.a = 0.45 if locked else 1.0
	queue_redraw()  # el fondo y el arte dependen del juego elegido


## Repinta las placas de la lista activa con el tema y el estado de cada titulo.
## Con el bloqueo de Drive (vinculando/sincronizando/conflicto) quedan apagadas.
func _apply_plates(titles: Array, locked := false) -> void:
	for i in _plates.size():
		var plate := _plates[i]
		var available := _available(i)
		var lit := i == _selected_index and not _mods_view and not locked
		plate.text = titles[i] if i < titles.size() else ""
		plate.icon = null
		plate.add_theme_stylebox_override("normal", _plate(lit, available))
		plate.add_theme_stylebox_override("hover", _plate(lit, available))
		plate.add_theme_stylebox_override("pressed", _plate(true, available))
		plate.add_theme_stylebox_override("disabled", _plate(false, false))
		plate.add_theme_color_override("font_color", TEXT_ON_LIT if lit else (_theme(_selected_index)["accent"] if available and not locked else GREY))
		plate.add_theme_color_override("font_hover_color", TEXT_ON_LIT if lit else _theme(_selected_index)["accent"].lightened(0.2))
		plate.disabled = locked or not _clickable(i)


## Placa ENTRAR: habilitada solo si el juego elegido se puede abrir.
func _apply_enter() -> void:
	var can_open := _available(_selected_index)
	print("enter: mods=%s index=%d profiles=%d available=%s" % [_mods_view, _selected_index, _mods_profiles.size(), can_open])
	# En la vista de mods queda habilitada aunque no sea jugable: al pulsarla explica el motivo.
	_enter.disabled = not can_open and not _mods_view
	_enter.add_theme_stylebox_override("normal", _plate(false, can_open))
	_enter.add_theme_stylebox_override("hover", _plate(false, can_open))
	_enter.add_theme_stylebox_override("pressed", _plate(true, can_open))
	_enter.add_theme_color_override("font_color", _theme(_selected_index)["accent"] if can_open else GREY)
	_enter.text = str(ENTER_TEXT.get(Assets.lang, ENTER_TEXT["e"])) if can_open else str(CHOOSE_TEXT.get(Assets.lang, CHOOSE_TEXT["e"]))


## La barra de la descarga tambien toma el acento del juego elegido.
func _apply_download_bar() -> void:
	var bar_fill: StyleBoxFlat = _update_bar.get_theme_stylebox("fill")
	if bar_fill != null:
		bar_fill.bg_color = _theme(_selected_index)["accent"]


## El fondo se estira a la ventana: el logo lo acompana con la proporcion medida de
## los logos pintados (LOGO_SPAN), recalculada al cambiar de juego o de tamano.
func _fit_logo() -> void:
	if _logo.texture == null:
		_logo.scale = Vector2.ONE
		return
	var factor := 0.62 if logo_compact else 1.0
	var size := _logo.texture.get_size()
	_logo.scale = Vector2(_screen.x * LOGO_SPAN.x * factor / size.x, _screen.y * LOGO_SPAN.y * factor / size.y)


## Copia con mipmaps: los logos se dibujan reducidos y sin ellos se ven dentados.
func _smooth(texture: Texture2D) -> Texture2D:
	if texture == null:
		return null
	var image := texture.get_image()
	image.generate_mipmaps()
	return ImageTexture.create_from_image(image)


## Fondo de respaldo cuando el pack no tiene arte: el color del tema del juego
## elegido, no el degradado azul del reference.
func _fallback_background() -> Array[Color]:
	var shade: Color = _theme(_selected_index)["top"]
	return [shade.darkened(0.85), shade.darkened(0.7)]


func _draw() -> void:
	var art := TitleArt.background_texture(_selected_id())
	if art != null:
		# Fondo del titulo del juego elegido, como el port Android.
		draw_texture_rect(art, Rect2(Vector2.ZERO, _screen), false)
	else:
		var colors := _fallback_background()
		draw_polygon(PackedVector2Array([Vector2.ZERO, Vector2(_screen.x, 0), _screen, Vector2(0, _screen.y)]),
				PackedColorArray([colors[0], colors[0], colors[1], colors[1]]))
	_draw_column_backdrop()
	_draw_selection_glow()
	if _sync_locked():
		_draw_sync_banner()


## Recuadro oscuro detras de la columna: sobre el arte los textos se perdian.
func _draw_column_backdrop() -> void:
	if _column.size.y <= 0.0:
		return
	var colors := _theme(_selected_index)
	var style := StyleBoxFlat.new()
	style.bg_color = Color(colors["top"].darkened(0.85), 0.72)
	style.border_color = Color(colors["edge"], 0.28)
	style.set_border_width_all(1)
	style.set_corner_radius_all(12)
	draw_style_box(style, Rect2(_column.position - Vector2(18, 16), _column.size + Vector2(36, 32)))


# --- halo de la placa elegida -----------------------------------------------------------------

## Halo radial detras de la placa elegida: el enfasis de la seleccion. Late con _time
## en vez de escalar la placa, que borronearia su texto.
func _draw_selection_glow() -> void:
	if _mods_view or _leaving or _sync_locked() or _selected_index < 0 or _selected_index >= _plates.size():
		return
	var plate: Button = _plates[_selected_index]
	if not plate.visible or plate.size.y <= 0.0:
		return
	var rect := plate.get_global_rect()
	var size := rect.size + GLOW_SIZE
	var texture := _glow_texture(_theme(_selected_index)["accent"])
	draw_texture_rect(texture, Rect2(rect.get_center() - size / 2.0, size), false,
			Color(1, 1, 1, _pulse_alpha(_time)))


## Pulso del halo entre 0.35 y 0.6, un ciclo cada GLOW_PERIOD segundos.
func _pulse_alpha(t: float) -> float:
	return 0.475 + 0.125 * sin(t * TAU / GLOW_PERIOD)


## Halo radial de un color, generado una vez y guardado: caida cuadratica desde el
## centro para que el borde no tenga un corte visible.
func _glow_texture(color: Color) -> Texture2D:
	var key := color.to_html()
	if _glows.has(key):
		return _glows[key]
	var image := Image.create(GLOW_TEXTURE_SIZE.x, GLOW_TEXTURE_SIZE.y, false, Image.FORMAT_RGBA8)
	image.fill(Color(0, 0, 0, 0))
	var center := Vector2(GLOW_TEXTURE_SIZE.x, GLOW_TEXTURE_SIZE.y) / 2.0
	for y in GLOW_TEXTURE_SIZE.y:
		for x in GLOW_TEXTURE_SIZE.x:
			var distance := ((Vector2(x + 0.5, y + 0.5) - center) / center).length()
			if distance >= 1.0:
				continue
			var falloff := (1.0 - distance) * (1.0 - distance)
			image.set_pixel(x, y, Color(color, falloff * GLOW_MAX_ALPHA))
	var texture := ImageTexture.create_from_image(image)
	_glows[key] = texture
	return texture


func _sync_banner_text() -> String:
	var dots := ".".repeat(int(fmod(_time * 2.5, 3.0)) + 1)
	match CloudSync.state:
		"syncing":
			return Assets.pick("Sincronizando con Google Drive", "Syncing with Google Drive", "Google Drive と同期中") + dots
		"conflict":
			return Assets.pick("Conflicto de partida en Drive", "Drive save conflict", "Drive のセーブが競合")
		"error":
			return Assets.pick("Sin conexión con Drive · Pulsa el icono de nube", "Drive sync error · Click the cloud icon", "Drive に接続できません · クラウドアイコンを押してください")
		"linking":
			return Assets.pick("Vinculando con Google Drive", "Linking Google Drive", "Google Drive と連携中") + dots
		_:
			return Assets.pick("Sincronizando", "Syncing", "同期中") + dots


func _draw_sync_banner() -> void:
	var label := _sync_banner_text()
	var font_size := 17
	var text_size := _font.get_string_size(label, HORIZONTAL_ALIGNMENT_LEFT, -1, font_size)
	var pad := Vector2(22, 10)
	var box_size := Vector2(text_size.x + pad.x * 2.0, text_size.y + pad.y * 2.0)
	var center_y := _origin.y + (475.0 if _continue_duel.visible else 520.0)
	var rect := Rect2(Vector2((_screen.x - box_size.x) / 2.0, center_y - box_size.y / 2.0), box_size)
	draw_rect(rect, Color(0.06, 0.045, 0.09, 0.94), true)
	draw_rect(rect, GOLD, false, 1.5)
	var text_y := rect.position.y + (box_size.y + _font.get_ascent(font_size) - _font.get_descent(font_size)) / 2.0
	draw_string(_font, Vector2(rect.position.x + pad.x, text_y), label,
			HORIZONTAL_ALIGNMENT_LEFT, -1, font_size, GOLD_LIGHT)


func _unhandled_input(event: InputEvent) -> void:
	if _sync_locked() and CloudSync.state == "syncing":
		return
	if event.is_action_pressed("ui_left"):
		_move(-1)
	elif event.is_action_pressed("ui_right"):
		_move(1)
	elif event.is_action_pressed("ui_accept"):
		_choose(_selected_index)
	elif event is InputEventMouseMotion:
		var hit := _hit(event.position)
		if hit != -1:
			_select_game(hit)


func _move(step: int) -> void:
	if _mods_view:
		return
	for unused in _plates.size():
		_selected_index = wrapi(_selected_index + step, 0, _plates.size())
		if _clickable(_selected_index):
			break
	_apply()
	_remember_selected()


## Cada juego responde en toda su placa, no solo sobre los pixeles del logo.
func _hit(screen_pos: Vector2) -> int:
	for i in _plates.size():
		if _clickable(i) and _plates[i].get_global_rect().has_point(screen_pos):
			return i
	return -1
