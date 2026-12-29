extends "res://ui/launcher/launcher.gd"
## Importacion local: Python convierte en un hilo; nunca se suben archivos a la red.

## Ancho reservado a los botones de la derecha: la placa no se mueve al mostrarlos.
const SIDE_WIDTH := 168.0
## Instalacion tipica del juego original (la ruta que se sugiere en la pantalla).
const INSTALL_HINT := "C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos"

var _sources := {}
var _voice_sources := {}
var _buttons: Array[Button] = []
var _dialog := FileDialog.new()
var _status := Label.new()
var _python := LineEdit.new()
var _convert := Button.new()
var _apk := Button.new() # Crea el paquete privado de recursos (.pck) para Android.
var _download_apk := Button.new() # El APK público lo compila GitHub Actions.
var _download_apk_armv7 := Button.new()
var _android_armv7_available := false
var _building_apk := false
var _apk_directory := ""
var _back := Button.new()
var _thread := Thread.new()
var _pending_game := ""
var _pending_voice := false
var _pending_yugi_update := false
var _yugi_update := ""
var _target := ""
var _busy := false
var _bundled_importer := false
var _tools_failed := false
var _error_dialog := AcceptDialog.new()
var _error_details := TextEdit.new()
var _error_link := LinkButton.new()
var _resources := Button.new()
var _android := Button.new()
var _android_menu := AcceptDialog.new()
var _resource_import: Node
var _error_log_button: Button
var _error_copy_button: Button
var _error_log_path := ""
var _update_media_buttons := HBoxContainer.new()
var _actions := HBoxContainer.new() # Convertir, Recursos y Android en una fila de la columna
var _status_row := HBoxContainer.new() # Indicador de carga + estado
var _spinner := Spinner.new()
var _hint := Label.new()            # Ruta sugerida de la instalacion original
var _import_view := false           # la referencia separa seleccion e importacion
var _python_wanted := true          # el campo Python existe para esta version
var _all_games := Button.new()      # una carpeta con los 3 juegos, autodetectados
var _pending_all_games := false
var _previous_pythonpath := ""      # PYTHONPATH restaurado al terminar la importacion


const COPY := {
	"s": ["SUBE TUS RECURSOS", "Añade un juego y empieza a jugar", "Sin seleccionar", "Importar más recursos", "Compilar", "Pasa el mouse sobre un juego para comenzar.", "Volver", "Licencias", "Preparando tus juegos… Espera a que termine.", "No se pudo importar. Revisa los archivos y vuelve a intentarlo.", "Seleccionado", "Doblajes adicionales"],
	"e": ["ADD YOUR RESOURCES", "Add a game and start playing", "Not selected", "Import more resources", "Build", "Move over a game to get started.", "Back", "Licenses", "Preparing your games… Please wait.", "Could not import. Check your files and try again.", "Selected", "Additional voice packs"],
	"g": ["RESSOURCEN HINZUFÜGEN", "Füge ein Spiel hinzu und leg los", "Nicht ausgewählt", "Weitere Ressourcen importieren", "Kompilieren", "Bewege die Maus über ein Spiel.", "Zurück", "Lizenzen", "Spiele werden vorbereitet… Bitte warten.", "Import fehlgeschlagen. Prüfe die Dateien und versuche es erneut.", "Ausgewählt", "Zusätzliche Sprachpakete"],
	"f": ["AJOUTE TES RESSOURCES", "Ajoute un jeu et commence à jouer", "Non sélectionné", "Importer plus de ressources", "Compiler", "Passe la souris sur un jeu pour commencer.", "Retour", "Licences", "Préparation des jeux… Patiente un instant.", "Échec de l’importation. Vérifie les fichiers et réessaie.", "Sélectionné", "Doublages supplémentaires"],
	"i": ["AGGIUNGI LE TUE RISORSE", "Aggiungi un gioco e inizia a giocare", "Non selezionato", "Importa altre risorse", "Compila", "Passa il mouse su un gioco per iniziare.", "Indietro", "Licenze", "Preparazione dei giochi… Attendi.", "Importazione non riuscita. Controlla i file e riprova.", "Selezionato", "Doppiaggi aggiuntivi"],
	"j": ["リソースを追加", "ゲームを追加してプレイしましょう", "未選択", "リソースを追加でインポート", "ビルド", "ゲームにカーソルを合わせてください。", "戻る", "ライセンス", "ゲームを準備しています… お待ちください。", "インポートできませんでした。ファイルを確認して再試行してください。", "選択済み", "追加音声"],
	"p": ["ADICIONE SEUS RECURSOS", "Adicione um jogo e comece a jogar", "Não selecionado", "Importar mais recursos", "Compilar", "Passe o mouse sobre um jogo para começar.", "Voltar", "Licenças", "Preparando seus jogos… Aguarde.", "Não foi possível importar. Verifique os arquivos e tente de novo.", "Selecionado", "Dublagens adicionais"],
}
var _subtitle := Label.new()
var _rows: Array[HBoxContainer] = []   # botones de importacion a la derecha de cada placa
var _blocks: Array[HBoxContainer] = [] # placa + botones por juego
var _revealed := {}
const LIBRARY := {"s": "TUS JUEGOS", "e": "YOUR GAMES", "g": "DEINE SPIELE", "f": "TES JEUX", "i": "I TUOI GIOCHI", "j": "マイゲーム", "p": "SEUS JOGOS"}
const LIBRARY_HINT := {"s": "Elige un juego o añade otro", "e": "Choose a game or add another", "g": "Wähle ein Spiel oder füge ein weiteres hinzu", "f": "Choisis un jeu ou ajoute-en un autre", "i": "Scegli un gioco o aggiungine un altro", "j": "ゲームを選ぶか、新しく追加しましょう", "p": "Escolha um jogo ou adicione outro"}
const TEXTS := preload("res://ui/launcher/import_texts.gd")
const STORAGE_ERROR := {"s": "Mueve el launcher a una carpeta donde puedas guardar archivos y vuelve a abrirlo.", "e": "Move the launcher to a folder where you can save files, then reopen it.", "g": "Verschiebe den Launcher in einen beschreibbaren Ordner und öffne ihn erneut.", "f": "Déplace le lanceur dans un dossier accessible en écriture, puis rouvre-le.", "i": "Sposta il launcher in una cartella scrivibile e riaprilo.", "j": "書き込み可能なフォルダーにランチャーを移動して、開き直してください。", "p": "Mova o launcher para uma pasta onde você possa salvar arquivos e abra-o de novo."}


func _init() -> void:
	import_mode = true
	plates_enabled_for_missing = true


func _text(key: String) -> String:
	return TEXTS.text(key, Assets.lang)


func _copy(index: int) -> String:
	return COPY.get(Assets.lang, COPY["e"])[index]


func _heading() -> String:
	return str(LIBRARY[Assets.lang]) if Paths.has_data() else _copy(0)


func _ready() -> void:
	super._ready()
	# La placa Mods sale del selector de juegos (launcher): aca tambien, porque esta
	# pantalla ES el selector de escritorio. La vista de mods deja las placas de los
	# tres juegos intactas: solo alterna que titulos muestra la columna.
	# Las letras sueltas de la pantalla comparten la tipografia del launcher (una sola
	# instancia: al cambiar de idioma se mutan sus caras).
	for control in [_subtitle, _hint, _status, _error_link]:
		control.add_theme_font_override("font", _font)
	_subtitle.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_subtitle.add_theme_color_override("font_color", GOLD_LIGHT.darkened(0.15))
	_subtitle.add_theme_font_size_override("font_size", 17)
	_column.add_child(_subtitle)
	for i in Game.GAMES.size():
		var game: String = Game.GAMES[i]
		# Placa estatica: sus botones de importacion van a la DERECHA (no abajo), asi la
		# columna no se desplaza al elegir un titulo.
		var block := HBoxContainer.new()
		block.add_theme_constant_override("separation", 8)
		_column.add_child(block)
		_blocks.append(block)
		_plates[i].reparent(block)
		var side := HBoxContainer.new()
		side.add_theme_constant_override("separation", 6)
		side.visible = false
		block.add_child(side)
		_rows.append(side)
		for kind in ["ISO", "folder"]:
			var button := Button.new()
			button.name = kind
			_style_control(button)
			button.pressed.connect(_browse.bind(game, kind == "ISO"))
			side.add_child(button)
			_buttons.append(button)
	_python.text = "python"
	_python.placeholder_text = "Python 3.12+ · pocx"
	_style_control(_python)
	_column.add_child(_python)
	_style_control(_all_games)
	_all_games.pressed.connect(_choose_general_folder)
	_column.add_child(_all_games)
	_hint.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_hint.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_hint.add_theme_font_size_override("font_size", 13)
	_hint.add_theme_color_override("font_color", Color(GOLD_LIGHT, 0.6))
	_column.add_child(_hint)
	var bundled := OS.get_executable_path().get_base_dir().path_join("pocx-import.exe")
	if FileAccess.file_exists(BundledTools.MANIFEST):
		# La extracción y verificación se hacen en el hilo de importación, al necesitarlas.
		_bundled_importer = true
	elif not OS.has_feature("editor") and FileAccess.file_exists(bundled):
		_bundled_importer = true
	if _bundled_importer:
		_python.text = bundled
	else:
		# El interprete elegido la ultima vez (p. ej. tras corregir un error).
		var config := ConfigFile.new()
		if config.load(Paths.settings_path()) == OK:
			var saved_python := str(config.get_value("import", "python", ""))
			if saved_python != "" and FileAccess.file_exists(saved_python):
				_python.text = saved_python
	# El campo Python es un escape hatch: se oculta salvo que una importacion falle.
	_python_wanted = false
	_style_control(_convert)
	_convert.disabled = true
	_convert.pressed.connect(_start)
	_actions.add_child(_convert)
	_style_control(_android)
	_android.text = "Android"
	_android.pressed.connect(_open_android)
	_actions.add_child(_android)
	_actions.alignment = BoxContainer.ALIGNMENT_CENTER
	add_child(_android_menu)
	DialogTheme.apply(_android_menu)
	_android_menu.wrap_controls = false
	var android_actions := VBoxContainer.new()
	android_actions.add_theme_constant_override("separation", 12)
	_android_menu.add_child(android_actions)
	android_actions.add_child(_apk)
	android_actions.add_child(_download_apk)
	android_actions.add_child(_download_apk_armv7)
	if FileAccess.file_exists("res://build_info.json"):
		var info: Variant = JSON.parse_string(FileAccess.get_file_as_string("res://build_info.json"))
		_android_armv7_available = info is Dictionary and info.get("android_armv7_available", false) == true
	_apk.pressed.connect(func() -> void:
		_android_menu.hide()
		_start(false, true))
	_download_apk.pressed.connect(_open_apk_download)
	_download_apk_armv7.pressed.connect(_open_apk_download.bind(true))
	_status.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_status.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_status.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_status.add_theme_color_override("font_color", GOLD_LIGHT.darkened(0.2))
	_status.add_theme_font_size_override("font_size", 14)
	_spinner.custom_minimum_size = Vector2(22, 22)
	_spinner.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	_spinner.visible = false
	_status_row.add_theme_constant_override("separation", 8)
	_status_row.alignment = BoxContainer.ALIGNMENT_CENTER
	_status_row.add_child(_spinner)
	_status_row.add_child(_status)
	_column.add_child(_status_row)
	_style_control(_back)
	_back.visible = false
	_back.pressed.connect(_on_back)
	_column.add_child(_back)
	_dialog.access = FileDialog.ACCESS_FILESYSTEM
	_dialog.use_native_dialog = true
	_dialog.file_selected.connect(_selected)
	_dialog.dir_selected.connect(_selected)
	add_child(_dialog)
	_error_details.editable = false
	_error_details.wrap_mode = TextEdit.LINE_WRAPPING_BOUNDARY
	_error_details.custom_minimum_size = Vector2(590, 300)
	_error_details.add_theme_font_size_override("font_size", 14)
	var error_content := VBoxContainer.new()
	_error_dialog.add_child(error_content)
	error_content.add_child(_error_details)
	_error_details.size_flags_vertical = Control.SIZE_EXPAND_FILL
	error_content.add_child(_update_media_buttons)
	for iso: bool in [true, false]:
		var button := Button.new()
		button.name = "ISO" if iso else "Disc"
		button.pressed.connect(_browse_yugi_update.bind(iso))
		_update_media_buttons.add_child(button)
	_error_copy_button = _error_dialog.add_button("Copiar detalles", false, "copy")
	_error_log_button = _error_dialog.add_button("Abrir registro", false, "log")
	_error_dialog.custom_action.connect(func(action: StringName) -> void:
		if action == "copy":
			DisplayServer.clipboard_set(_error_details.text)
		elif action == "log":
			OS.shell_open(_error_log_path))
	add_child(_error_dialog)
	DialogTheme.apply(_error_dialog)
	_error_link.visible = false
	_error_link.pressed.connect(func() -> void: _error_dialog.popup_centered(Vector2i(650, 400)))
	_column.add_child(_error_link)
	_style_control(_resources)
	_actions.add_child(_resources)
	_resource_import = load("res://ui/launcher/resource_import_dialog.gd").new()
	add_child(_resource_import)
	_resources.pressed.connect(_open_resources)
	_resource_import.voice_requested.connect(_browse_voice)
	# El registro de mods cambio en el dialogo: la placa Mods del selector se refresca.
	_resource_import.mods_changed.connect(_reload_mods)

	# La referencia apila todo en una sola columna: cada placa de juego con su fila de
	# importacion y su ruta, y despues las acciones de importacion.
	_column.add_child(_actions)
	for index in [_convert, _resources, _android].size():
		_actions.move_child([_convert, _resources, _android][index], index)
	var order: Array[Node] = [_subtitle, _all_games]
	for i in _rows.size():
		order.append(_blocks[i])
	order.append_array([_enter, _python, _actions, _status_row, _error_link, _back])
	for index in order.size():
		_column.move_child(order[index], index)

	get_tree().root.close_requested.connect(_close)
	_restore_sources()
	_language_updated()
	_layout()
	_show_import_view(not Paths.has_data())
	if Paths.migration_source != "" and not Paths.storage_error:
		_start.call_deferred(true)


func _language_updated() -> void:
	super._language_updated()
	_subtitle.text = str(LIBRARY_HINT[Assets.lang]) if Paths.has_data() else _copy(1)
	_convert.text = _copy(4)
	_convert.tooltip_text = Tips.text("extract", Assets.lang)
	_apk.tooltip_text = _text("apk_tooltip")
	_download_apk.tooltip_text = _text("download_tooltip")
	_download_apk_armv7.tooltip_text = _download_apk.tooltip_text
	_python.tooltip_text = Tips.text("python", Assets.lang)
	_back.tooltip_text = Tips.text("back", Assets.lang)
	_refresh_actions()
	_apk.text = {"s": "Crear .pck", "e": "Create .pck", "g": ".pck erstellen", "f": "Créer le .pck", "i": "Crea .pck", "p": "Criar .pck", "j": ".pckを作成"}.get(Assets.lang, "Create .pck")
	_download_apk.text = {"s": "Descargar APK", "e": "Download APK", "g": "APK herunterladen", "f": "Télécharger l'APK", "i": "Scarica APK", "p": "Baixar APK", "j": "APKをダウンロード"}.get(Assets.lang, "Download APK")
	_download_apk_armv7.text = _download_apk.text + " · ARMv7 (32-bit)"
	if _android_armv7_available:
		_download_apk.text += " · ARM64 (64-bit)"
	_resources.text = _copy(3)
	_resources.tooltip_text = _text("resources_tooltip")
	_android.tooltip_text = _text("android_tooltip")
	_android_menu.title = "Android"
	_android_menu.ok_button_text = _resource_import.text("close") if _resource_import != null else "Close"
	if not _busy:
		_status.text = _copy(5)
	_back.text = _copy(6)
	_all_games.text = _t("Carpeta de los 3 juegos", "All-games folder", "Ordner aller 3 Spiele", "Dossier des 3 jeux", "Cartella dei 3 giochi", "3つのゲームのフォルダ")
	_hint.text = _t("Sugerencia: los archivos del juego están en ", "Hint: the game files are in ", "Tipp: die Spieldateien liegen in ", "Astuce : les fichiers du jeu sont dans ", "Suggerimento: i file del gioco sono in ", "ヒント: ゲームのファイルはここにあります: ") \
			+ INSTALL_HINT.replace("/", "\\")
	for i in _rows.size():
		var game: String = Game.GAMES[i]
		var side: HBoxContainer = _rows[i]
		var iso_button: Button = side.get_node("ISO")
		var folder_button: Button = side.get_node("folder")
		iso_button.text = "ISO"
		folder_button.text = _folder_label()
		iso_button.tooltip_text = Tips.text("iso", Assets.lang) % Game.TITLES[game]
		folder_button.tooltip_text = Tips.text("folder", Assets.lang) % Game.TITLES[game]
		_plates[i].tooltip_text = str(_sources[game]) if _sources.has(game) else "+ " + _copy(2)
	if _tools_failed:
		_status.text = _copy(9)
	if Paths.storage_error:
		_status.text = str(STORAGE_ERROR[Assets.lang])
		_convert.disabled = true
	_layout.call_deferred()


func _choose(index: int) -> void:
	# En la vista de mods el indice es un mod, no un juego: decide el launcher.
	if _mods_view:
		super._choose(index)
		return
	if _busy or Paths.storage_error:
		return
	if not Paths.has_game(Game.GAMES[index]):
		# Traer los archivos de ese titulo: ISO o carpeta a la derecha de la placa.
		_toggle_side(index)
		return
	if _import_view:
		_selected_index = index
		_apply()
		_toggle_side(index)  # reimportar desde la misma placa
		return
	super._choose(index)


## Ademas de elegir, la placa muestra los botones de importacion a su derecha.
func _press_plate(index: int) -> void:
	super._press_plate(index)
	# Las filas ISO/carpeta son de los tres juegos: en la vista de mods no aplican.
	if _mods_view:
		return
	if not Paths.has_game(Game.GAMES[index]) or _import_view:
		_toggle_side(index)


## Alternar a mods cierra la vista de importacion y esconde las filas laterales:
## esas filas se arman por indice de juego y las placas de mods cambian el indice.
func _toggle_mods_view() -> void:
	if _import_view:
		_show_import_view(false)
	super._toggle_mods_view()
	for i in _rows.size():
		_revealed[i] = false
		_rows[i].visible = false
	_layout()


func _has_pending() -> bool:
	if not _sources.is_empty():
		return true
	for game: String in _voice_sources:
		if Paths.has_game(game):
			return true
	return false


func _card_revealed(index: int) -> bool:
	return _revealed.get(index, false)


## La referencia separa seleccion e importacion; el port las unifica en una pantalla: la
## misma columna muestra la biblioteca o las acciones de importacion.
func _show_import_view(open: bool) -> void:
	_import_view = open
	_subtitle.visible = open
	_all_games.visible = open
	_hint.visible = open
	# El logo sigue visible al importar, compacto y arriba.
	logo_compact = open
	_logo.visible = true
	_fit_logo()
	_layout()
	_enter.visible = not open
	_python.visible = open and _python_wanted
	_actions.visible = open
	_status.visible = open
	_back.visible = open
	if not open:
		for i in _rows.size():
			_revealed[i] = false
			_rows[i].visible = false
	_language_updated()


## Placas estáticas: en la importación el ancho reserva el espacio de los botones
## laterales; en la biblioteca van a ancho completo, como al inicio.
func _layout() -> void:
	super._layout()
	var width := _column.size.x
	if _import_view:
		width = maxf(120.0, _column.size.x - SIDE_WIDTH - 8.0)
	for plate in _plates:
		plate.custom_minimum_size.x = width


## Muestra u oculta los botones de importacion a la derecha de una placa (uno a la vez).
func _toggle_side(index: int) -> void:
	var was_open: bool = _revealed.get(index, false)
	for i in _rows.size():
		_revealed[i] = i == index and not was_open
		_rows[i].visible = _revealed[i]


## En la vista de importacion, tocar una placa elige el juego a importar; en la de
## biblioteca abre el juego (comportamiento de siempre).
func _open_import() -> void:
	_show_import_view(true)


func _on_back() -> void:
	_show_import_view(false)


func _browse(game: String, iso: bool) -> void:
	if _busy or _leaving or _tools_failed or Paths.storage_error:
		return
	_pending_game = game
	_pending_voice = false
	_pending_yugi_update = false
	_browse_media(Game.TITLES[game], iso)


## Una sola carpeta con los tres juegos (p. ej. la instalacion de Power of Chaos):
## cada juego se detecta por el nombre de su subcarpeta.
func _choose_general_folder() -> void:
	if _busy or _tools_failed or Paths.storage_error:
		return
	_pending_all_games = true
	_pending_voice = false
	_pending_yugi_update = false
	_dialog.file_mode = FileDialog.FILE_MODE_OPEN_DIR
	_dialog.filters = PackedStringArray()
	_dialog.title = "Power of Chaos"
	_dialog.popup_centered_ratio(0.8)


## Nombres reales de las carpetas de cada juego (varian mayusculas y grafia: "joy the pasion").
const GAME_FOLDER_TOKENS := {"yugi": ["yugi"], "kaiba": ["kaiba"], "joey": ["joey", "joy"]}


## Llena la fuente de cada juego detectado dentro de la carpeta elegida.
func _detect_games(root: String) -> void:
	var found := {}
	for folder in DirAccess.get_directories_at(root):
		var lower := folder.to_lower()
		for game in GAME_FOLDER_TOKENS:
			if found.has(game):
				continue
			for token: String in GAME_FOLDER_TOKENS[game]:
				if lower.contains(token):
					found[game] = root.path_join(folder)
					break
	# Tambien vale elegir directamente la carpeta de un solo juego.
	for game in GAME_FOLDER_TOKENS:
		if found.has(game):
			continue
		for token: String in GAME_FOLDER_TOKENS[game]:
			if root.get_file().to_lower().contains(token):
				found[game] = root
				break
	for game: String in found:
		_sources[game] = found[game]
		_plates[Game.GAMES.find(game)].tooltip_text = found[game]
	_persist_sources()
	_status.text = "%s: %s" % [_copy(10), _sources.size()]
	_refresh_actions()


## Carpeta que contiene el paquete `pocx` del importador. Orden: POC_TOOLS_DIR,
## --tools=, `tools` junto al proyecto y `tools` en un proyecto hermano.
func _tools_dir() -> String:
	var override := OS.get_environment("POC_TOOLS_DIR")
	if override == "":
		override = Paths.cmdline_value("tools")
	if override != "":
		return override
	var base := ProjectSettings.globalize_path("res://").simplify_path()
	var candidates: Array[String] = [base.path_join("tools"), base.get_base_dir().path_join("tools")]
	for sibling in DirAccess.get_directories_at(base.get_base_dir()):
		candidates.append(base.get_base_dir().path_join(sibling).path_join("tools"))
	for candidate in candidates:
		if DirAccess.dir_exists_absolute(candidate.path_join("pocx")):
			return candidate
	return ""


func _browse_media(title: String, iso: bool) -> void:
	_dialog.file_mode = FileDialog.FILE_MODE_OPEN_FILE if iso else FileDialog.FILE_MODE_OPEN_DIR
	_dialog.filters = PackedStringArray(["*.iso ; ISO"]) if iso else PackedStringArray()
	_dialog.title = title
	if not iso and DirAccess.dir_exists_absolute(INSTALL_HINT):
		# Arranca en la instalacion tipica del original si existe.
		_dialog.current_dir = INSTALL_HINT
	_dialog.popup_centered_ratio(0.8)


func _browse_yugi_update(iso: bool) -> void:
	_error_dialog.hide()
	_pending_yugi_update = true
	_pending_voice = false
	_browse_media(_text("stage_yugi_update") + " · " + Game.TITLES["kaiba"], iso)


## A dub belongs to a game that is prepared or selected in this same import.
func _voice_games() -> Array[String]:
	var games: Array[String] = []
	for game: String in Game.GAMES:
		if Paths.has_game(game) or _sources.has(game):
			games.append(game)
	return games


func _refresh_actions() -> void:
	_convert.visible = not _sources.is_empty()
	_convert.disabled = _busy or _tools_failed or Paths.storage_error or _sources.is_empty()
	_resources.disabled = _busy or Paths.storage_error or (not Paths.has_data() and _sources.is_empty())
	_android.disabled = _busy
	_apk.disabled = _busy or _tools_failed or Paths.storage_error or (not _has_pending() and not Paths.has_data())
	_download_apk.disabled = _busy
	_download_apk_armv7.disabled = _busy
	_download_apk_armv7.visible = _android_armv7_available


func _open_android() -> void:
	_refresh_actions()
	_android_menu.popup_centered_clamped(Vector2i(375, 222 if _android_armv7_available else 180), 0.85)


func _open_resources() -> void:
	var games: Array[String] = [] if _tools_failed else _voice_games()
	_resource_import.open(games)


func _browse_voice(game: String) -> void:
	_pending_game = game
	_pending_voice = true
	_pending_yugi_update = false
	_dialog.file_mode = FileDialog.FILE_MODE_OPEN_FILE
	_dialog.filters = PackedStringArray(["*.dat ; Voice.dat"])
	_dialog.title = "%s · %s" % [Game.TITLES[game], _copy(11)]
	_dialog.popup_centered_ratio(0.8)


func _selected(path: String) -> void:
	if _pending_all_games:
		_pending_all_games = false
		_detect_games(path)
		return
	if _pending_yugi_update:
		_pending_yugi_update = false
		_yugi_update = path
		_start(false, _building_apk)
		return
	if _pending_voice:
		var packs: Array = _voice_sources.get_or_add(_pending_game, [])
		if not packs.has(path):
			packs.append(path)
		_status.text = "%s · %s: %s" % [Game.TITLES[_pending_game], _copy(11), packs.size()]
		_refresh_actions()
		if _sources.is_empty():
			_start.call_deferred()
		return
	if _pending_game == "yugi":
		_yugi_update = ""
	_sources[_pending_game] = path
	_persist_sources()
	_plates[Game.GAMES.find(_pending_game)].tooltip_text = path
	_status.text = "%s: %s" % [_copy(10), _sources.size()]
	_refresh_actions()
	_layout()


## Guarda el interprete usado para la proxima apertura (no si va el importador empaquetado).
func _remember_python() -> void:
	var executable := _python.text.strip_edges()
	if _bundled_importer or executable == "":
		return
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	config.set_value("import", "python", executable)
	config.save(Paths.settings_path())


## Recuerda las carpetas elegidas entre aperturas del launcher ([import] en content.cfg).
func _persist_sources() -> void:
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	for game in Game.GAMES:
		if _sources.has(game):
			config.set_value("import", game, str(_sources[game]))
		elif config.has_section_key("import", game):
			config.erase_section_key("import", game)
	config.save(Paths.settings_path())


## Restaura las carpetas de origen guardadas (si siguen existiendo).
func _restore_sources() -> void:
	var config := ConfigFile.new()
	if config.load(Paths.settings_path()) != OK:
		return
	for game in Game.GAMES:
		var path := str(config.get_value("import", game, ""))
		if path != "" and (DirAccess.dir_exists_absolute(path) or FileAccess.file_exists(path)):
			_sources[game] = path


func _start(migrate := false, build_apk := false) -> void:
	if _busy or _tools_failed or Paths.storage_error or (not migrate and not _has_pending() and not (build_apk and Paths.has_data())):
		return
	_building_apk = build_apk
	_error_dialog.hide()
	_error_link.hide()
	_status.tooltip_text = ""
	_apk_directory = ProjectSettings.globalize_path("res://").path_join("..").simplify_path() if OS.has_feature("editor") else OS.get_executable_path().get_base_dir()
	var launcher_override := Paths.cmdline_value("launcher-dir")
	if launcher_override != "":
		_apk_directory = launcher_override
	_target = Paths.resources_path()
	var args := PackedStringArray() if _bundled_importer else PackedStringArray(["-m", "pocx.import_games"])
	args.append_array(PackedStringArray(["--out", _apk_directory if build_apk else _target, "--lang", Assets.lang]))
	if build_apk:
		args.append("--create-apk")
	if FileAccess.file_exists(_target.path_join("inventory.json")):
		args.append("--replace")
	if Paths.has_data():
		args.append_array(PackedStringArray(["--base", Paths.data_dir]))
	for game in _sources:
		if Paths.has_game(game):
			args.append_array(PackedStringArray(["--reimport", game]))
		args.append("--" + game)
		args.append(str(_sources[game]))
	if _yugi_update != "" and _sources.has("yugi"):
		args.append_array(PackedStringArray(["--yugi-update", _yugi_update]))
	for game in _voice_sources:
		# A dub needs its game: already prepared or selected in this same import.
		if not Paths.has_game(game) and not _sources.has(game):
			continue
		for voice_path in _voice_sources[game]:
			args.append("--voice")
			args.append(game + "=" + str(voice_path))
	_busy = true
	set_process(true)
	get_tree().auto_accept_quit = false
	for button in _buttons:
		button.disabled = true
	_refresh_actions()
	_back.disabled = true
	_python.editable = false
	_status.text = _text("apk_preparing") if build_apk else _copy(8)
	_tool_language.disabled = true
	var output_log := Paths.storage_dir.path_join("converter-output.log")
	args.append_array(PackedStringArray(["--output-log", output_log]))
	var executable := _python.text.strip_edges()
	_remember_python()
	# El paquete pocx vive en la carpeta de herramientas: el proceso hijo la recibe
	# por PYTHONPATH (OS.execute no tiene working dir).
	_previous_pythonpath = OS.get_environment("PYTHONPATH")
	var tools := _tools_dir() if not _bundled_importer else ""
	if tools != "":
		var separator := ";" if OS.get_name() == "Windows" else ":"
		OS.set_environment("PYTHONPATH", tools + (separator + _previous_pythonpath if _previous_pythonpath != "" else ""))
	var error := _thread.start(func() -> Dictionary:
		var importer := executable
		if FileAccess.file_exists(BundledTools.MANIFEST):
			importer = BundledTools.prepare()
			if importer == "":
				return {"code": -1, "output": "No se pudieron preparar las herramientas de importación."}
		if FileAccess.file_exists(output_log) and DirAccess.remove_absolute(output_log) != OK:
			return {"code": -1, "output": "No se pudo preparar el registro de conversión. / Could not prepare conversion log."}
		var output: Array = []
		var code := OS.execute(importer, args, output, true)
		var text := FileAccess.get_file_as_string(output_log) if FileAccess.file_exists(output_log) else "\n".join(output)
		return {"code": code, "output": text})
	if error != OK:
		_finish({"code": -1, "output": "No se pudo iniciar el hilo de importación."})


func _process(_delta: float) -> void:
	super._process(_delta)
	# Indicador de carga mientras se preparan los juegos.
	_spinner.visible = _busy
	if _busy:
		_spinner.color = _theme(_selected_index)["accent"]
	# La fila lateral sigue al titulo elegido; el panel de ajustes abierto manda.
	for i in _rows.size():
		_rows[i].visible = _revealed.get(i, false) and not _controls.panel_open
	if _busy and _thread.is_started() and not _thread.is_alive():
		_finish(_thread.wait_to_finish())
	elif _busy and _building_apk:
		var progress := _apk_directory.path_join("PoC Data/android/progress.json")
		if FileAccess.file_exists(progress):
			var parser := JSON.new()
			if parser.parse(FileAccess.get_file_as_string(progress)) == OK and parser.data is Dictionary:
				_status.text = str(parser.data.get("message", _status.text))


func _finish(result: Dictionary) -> void:
	_busy = false
	OS.set_environment("PYTHONPATH", _previous_pythonpath)
	_tool_language.disabled = false
	get_tree().auto_accept_quit = true
	for button in _buttons:
		button.disabled = false
	_refresh_actions()
	_back.disabled = false
	_python.editable = true
	if int(result["code"]) != 0:
		_show_import_error(result)
		return
	if _building_apk:
		_status.text = _text("apk_ready")
		_status.tooltip_text = str(result["output"])
		if DisplayServer.get_name() != "headless":
			OS.shell_open(_apk_directory.path_join("PoC Data/android/pck"))
		return
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	config.set_value("content", "data", "resources")
	var error := config.save(Paths.settings_path())
	if error != OK:
		var reason := _text("settings_failed") + error_string(error)
		_show_import_error({"code": error, "output": "POC_IMPORT_ERROR " + JSON.stringify({"stage": "write", "source": Paths.settings_path(), "reason": reason})})
		return
	Paths.data_dir = _target
	Paths.migration_source = ""
	Assets.reindex()
	CardDB.load_db()
	Audio.reload_native_tables()
	SaveData.load_or_create()
	Assets.remember_language(Assets.lang)
	# Lo importado ya vive en el pack: las fuentes elegidas no se arrastran.
	_sources.clear()
	_persist_sources()
	Game.open_launcher()


func _show_import_error(result: Dictionary) -> void:
	var output := str(result.get("output", ""))
	var failure := {}
	for line: String in output.split("\n"):
		var marker := line.find("POC_IMPORT_ERROR ")
		if marker >= 0:
			var parser := JSON.new()
			if parser.parse(line.substr(marker + 17).strip_edges()) == OK and parser.data is Dictionary:
				failure = parser.data
	var title := _text("title_apk_failed" if _building_apk else "title_import_failed")
	var game := str(failure.get("game", "")) if failure.get("game") != null else ""
	var game_label := game.capitalize() if game in Game.GAMES else ""
	var stage_key := "stage_" + str(failure.get("stage", ""))
	var stage := _text(stage_key if TEXTS.TEXT.has(stage_key) else "stage_process")
	var heading := title + (" · " + game_label if game_label != "" else "")
	var reason := str(failure.get("reason", ""))
	if reason == "":
		reason = _text("process_failed") % str(result.get("code", -1))
	var source := str(failure.get("source", "")) if failure.get("source") != null else ""
	_error_log_path = Paths.storage_dir.path_join("apk-last-error.log" if _building_apk else "import-last-error.log")
	var log_file := FileAccess.open(_error_log_path, FileAccess.WRITE)
	var saved := log_file != null
	if saved:
		log_file.store_string(output)
		log_file.close()
	var detail := heading + "\n" + stage + "\n\n" + reason
	if source != "":
		detail += "\n\n" + _text("source_label") + source
	var diagnostics := str(failure.get("diagnostics", ""))
	if diagnostics == "":
		diagnostics = output
	if diagnostics != "":
		detail += "\n\n" + _text("details_label") + "\n" + diagnostics
	detail += "\n\n" + _text("log_label") + _error_log_path
	if not saved:
		detail += "\n" + _text("log_not_saved")
	_error_details.text = detail
	_error_dialog.title = heading
	_error_dialog.get_ok_button().text = _text("close")
	_error_copy_button.text = _text("copy_details")
	_error_log_button.text = _text("open_log")
	_error_log_button.disabled = not saved
	_update_media_buttons.visible = stage_key == "stage_yugi_update" and _sources.has("yugi")
	_update_media_buttons.get_node("ISO").text = _text("kaiba_update_iso")
	_update_media_buttons.get_node("Disc").text = _text("kaiba_update_disc")
	_status.text = heading + " · " + stage
	_status.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
	_status.tooltip_text = detail
	_error_link.text = _text("view_error")
	_error_link.show()
	_layout()
	_error_dialog.popup_centered_clamped(Vector2i(650, 400), 0.92)
	# Si el proceso fallo, deja corregir el interprete de Python.
	_python_wanted = not _bundled_importer and not _tools_failed
	_python.visible = _import_view and _python_wanted


func _close() -> void:
	if _busy:
		if not _building_apk:
			_status.text = _copy(8)


func _apk_download_url(armv7: bool) -> String:
	# Release de esta misma versión: su APK acepta el formato del .pck que crea este launcher.
	var asset := "PowerOfChaos-Android-ARMv7.apk" if armv7 else "PowerOfChaos-Android.apk"
	return Updates.REPOSITORY + "/releases/download/%s/%s" % [Updates.current, asset]


func _open_apk_download(armv7 := false) -> void:
	OS.shell_open(_apk_download_url(armv7))


func _open_licenses() -> void:
	var directory := BundledTools.prepare(true)
	if directory != "":
		OS.shell_open(directory)
	else:
		_status.text = _copy(9)


func _request_exit() -> void:
	if _busy:
		_close()
	else:
		super._request_exit()


func _request_update() -> void:
	if not _busy:
		super._request_update()


func _exit_tree() -> void:
	super._exit_tree()
	if _thread.is_started():
		_thread.wait_to_finish()
	get_tree().auto_accept_quit = true


## Indicador de carga: un arco girando mientras se preparan los juegos.
class Spinner extends Control:
	var angle := 0.0
	var color := Color.WHITE

	func _process(delta: float) -> void:
		if not visible:
			return
		angle += delta * 4.0
		queue_redraw()

	func _draw() -> void:
		var center := size / 2.0
		var radius := minf(size.x, size.y) / 2.0 - 2.0
		draw_arc(center, radius, angle, angle + PI * 1.4, 24, color, 3.0, true)
