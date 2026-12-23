extends Node
## Imports user-owned files into the launcher's portable profile.
signal voice_requested(game: String)
## El registro de mods cambio: el launcher que abrio esta ventana puede releerlo.
signal mods_changed

const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")
const Store = preload("res://core/save_store.gd")
const Mods = preload("res://core/mods.gd")
const REVIEW_SIZE := Vector2i(610, 430)
const FORMATS := {"voice": "Voice.dat", "ydc": ".ydc", "ydr": ".ydr", "save": "system.dat / system.json",
	"background": "PNG / JPEG / WebP", "default_background": ""}
const MAX_IMAGE_BYTES := 32 * 1024 * 1024
const MAX_BACKGROUND_EDGE := 4096
const LANGUAGES := ["s", "e", "g", "f", "i", "j", "p"]
const LABELS := {
	"resources": ["Importar más recursos", "Import more resources", "Weitere Ressourcen importieren", "Importer plus de ressources", "Importa altre risorse", "リソースを追加でインポート", "Importar mais recursos"],
	"game": ["Juego · automático para repeticiones", "Game · auto-detect for replays", "Spiel · Wiederholungen automatisch erkennen", "Jeu · détection des rediffusions", "Gioco · rilevamento automatico dei replay", "ゲーム（リプレイは自動検出）", "Jogo · automático para replays"],
	"game_hint": ["Elige el juego para las voces, las repeticiones o tu overlay.", "Choose a game for voices, replays or your overlay.", "Wähle ein Spiel für Stimmen, Wiederholungen oder dein Overlay.", "Choisis un jeu pour les voix, les rediffusions ou ton overlay.", "Scegli un gioco per voci, replay o il tuo overlay.", "音声、リプレイ、オーバーレイの対象ゲームを選択します。", "Escolha o jogo para as vozes, os replays ou o seu overlay."],
	"replay_game": ["Juego para las repeticiones", "Replay destination", "Spiel für Wiederholungen", "Jeu de la rediffusion", "Gioco del replay", "リプレイのゲーム", "Jogo dos replays"],
	"automatic": ["Auto", "Auto", "Auto", "Auto", "Auto", "自動", "Auto"],
	"voice": ["Importar voces", "Import voices", "Stimmen importieren", "Importer des voix", "Importa voci", "音声をインポート", "Importar vozes"],
	"ydc": ["Importar mazo", "Import deck", "Deck importieren", "Importer un deck", "Importa mazzo", "デッキをインポート", "Importar deck"],
	"ydr": ["Importar repetición", "Import replay", "Wiederholung importieren", "Importer une rediffusion", "Importa replay", "リプレイをインポート", "Importar replay"],
	"save": ["Importar partida", "Import save data", "Spielstand importieren", "Importer une sauvegarde", "Importa salvataggio", "セーブデータをインポート", "Importar partida"],
	"background": ["Importar fondo de duelo", "Import duel background", "Duellhintergrund importieren", "Importer un fond de duel", "Importa sfondo del duello", "デュエル背景をインポート", "Importar fundo de duelo"],
	"default_background": ["Restaurar fondo original", "Restore default background", "Standardhintergrund laden", "Rétablir le fond par défaut", "Ripristina sfondo predefinito", "既定の背景に戻す", "Restaurar fundo original"],
	"background_name": ["el fondo personalizado", "the custom background", "den eigenen Hintergrund", "le fond personnalisé", "lo sfondo personalizzato", "カスタム背景", "o fundo personalizado"],
	"background_applied": ["Fondo aplicado alrededor del tablero en modo Overlay.", "Background applied around the board in Overlay mode.", "Hintergrund im Overlay-Modus um das Spielfeld angewendet.", "Fond appliqué autour du plateau en mode Overlay.", "Sfondo applicato intorno al campo in modalità Overlay.", "オーバーレイモードで盤面の周囲に背景が適用されます。", "Fundo aplicado ao redor do tabuleiro no modo Overlay."],
	"background_restored": ["Fondo original restaurado.", "Default background restored.", "Standardhintergrund wiederhergestellt.", "Fond d’origine rétabli.", "Sfondo predefinito ripristinato.", "既定の背景に戻しました。", "Fundo original restaurado."],
	"choose_replay": ["Elige el juego de esta repetición y vuelve a seleccionar el archivo.", "Choose this replay's game and select the file again.", "Wähle das Spiel und anschließend erneut die Datei.", "Sélectionne le jeu de la rediffusion, puis le fichier.", "Scegli il gioco del replay e seleziona di nuovo il file.", "リプレイのゲームを選んでから、もう一度ファイルを選択してください。", "Escolha o jogo deste replay e selecione o arquivo de novo."],
	"replace": ["¿Reemplazar %s?", "Replace %s?", "%s ersetzen?", "Remplacer %s ?", "Sostituire %s?", "%s を置き換えますか？", "Substituir %s?"],
	"replace_save": ["Se reemplazarán la colección, los mazos activos y el progreso. Se guardará una copia de la partida anterior.", "The collection, active decks and progress will be replaced. A backup of your current save will be kept.", "Sammlung, aktive Decks und Fortschritt werden ersetzt. Der aktuelle Spielstand wird gesichert.", "La collection, les decks actifs et la progression seront remplacés. La sauvegarde actuelle sera conservée.", "La collezione, i mazzi attivi e i progressi verranno sostituiti. Il salvataggio attuale verrà conservato.", "コレクション、使用中のデッキ、進行状況を置き換えます。現在のデータはバックアップされます。", "A coleção, os decks ativos e o progresso serão substituídos. Uma cópia da partida atual será guardada."],
	"continue": ["Reemplazar", "Replace", "Ersetzen", "Remplacer", "Sostituisci", "置き換える", "Substituir"],
	"cancel": ["Cancelar", "Cancel", "Abbrechen", "Annuler", "Annulla", "キャンセル", "Cancelar"],
	"close": ["Cerrar", "Close", "Schließen", "Fermer", "Chiudi", "閉じる", "Fechar"],
	"invalid": ["No se pudo leer o importar %s.", "Could not read or import %s.", "%s konnte nicht gelesen oder importiert werden.", "Impossible de lire ou d’importer %s.", "Impossibile leggere o importare %s.", "%s を読み込めないか、インポートできませんでした。", "Não foi possível ler ou importar %s."],
	"done": ["Importado: %s", "Imported: %s", "Importiert: %s", "Importé : %s", "Importato: %s", "インポート済み: %s", "Importado: %s"],
	"changed": ["Uno de los archivos cambió. Selecciona de nuevo el archivo que quieres importar.", "A file changed. Select the file to import again.", "Eine Datei wurde geändert. Wähle die Importdatei erneut.", "Un fichier a changé. Sélectionne de nouveau le fichier à importer.", "Un file è cambiato. Seleziona di nuovo il file da importare.", "ファイルが変更されました。インポートするファイルを選び直してください。", "Um dos arquivos mudou. Selecione de novo o arquivo que deseja importar."],
	"mods": ["Mods instalados", "Installed mods", "Installierte Mods", "Mods installés", "Mod installati", "インストール済み MOD", "Mods instalados"],
	"mods_hint": ["Se listan en el selector de juegos, en este orden. Cada placa explica si falta convertir la instalación o completar su base de cartas.", "They are listed in the game selector, in this order. Each plate explains whether the install still needs converting or its card database is incomplete.", "Sie erscheinen in dieser Reihenfolge im Spielauswahl. Jede Plakette erklärt, ob die Installation noch konvertiert werden muss oder die Kartendatenbank unvollständig ist.", "Ils apparaissent dans cet ordre dans le sélecteur. Chaque plaque explique si l’installation doit encore être convertie ou si sa base de cartes est incomplète.", "Compaiono in questo ordine nel selettore. Ogni placca spiega se l’installazione va ancora convertita o se il database delle carte è incompleto.", "この順番でゲーム選択に表示されます。各プレートに、インストールの変換が必要か、カードデータベースが不完全かが表示されます。", "Eles aparecem nesta ordem no seletor. Cada placa explica se a instalação ainda precisa ser convertida ou se a base de cartas está incompleta."],
	"mod_add": ["Añadir mod", "Add mod", "Mod hinzufügen", "Ajouter un mod", "Aggiungi mod", "MOD を追加", "Adicionar mod"],
	"mod_remove": ["Quitar", "Remove", "Entfernen", "Retirer", "Rimuovi", "削除", "Remover"],
	"mod_none": ["No hay mods instalados.", "No mods installed yet.", "Noch keine Mods installiert.", "Aucun mod installé.", "Nessun mod installato.", "インストール済みの MOD はありません。", "Nenhum mod instalado."],
	"mod_choose": ["Elige la carpeta del mod", "Choose the mod folder", "Wähle den Mod-Ordner", "Choisis le dossier du mod", "Scegli la cartella del mod", "MOD のフォルダーを選択", "Escolha a pasta do mod"],
	"mod_added": ["Mod añadido: %s", "Mod added: %s", "Mod hinzugefügt: %s", "Mod ajouté : %s", "Mod aggiunto: %s", "MOD を追加しました: %s", "Mod adicionado: %s"],
	"mod_importing": ["Importando mod… %d/%d", "Importing mod… %d/%d", "Mod wird importiert… %d/%d", "Importation du mod… %d/%d", "Importazione mod… %d/%d", "MOD を読み込み中… %d/%d", "Importando mod… %d/%d"],
	"mod_removed": ["Mod quitado: %s", "Mod removed: %s", "Mod entfernt: %s", "Mod retiré : %s", "Mod rimosso: %s", "MOD を削除しました: %s", "Mod removido: %s"],
}

var review := AcceptDialog.new()
var picker := FileDialog.new()
var confirm := ConfirmationDialog.new()
var _box := VBoxContainer.new()
## Unico hijo directo de la ventana: apila el scroll y Cerrar (AcceptDialog estira el ultimo).
var _content: VBoxContainer
var _scroll: ScrollContainer
var _close: Button
var _heading := Label.new()
var _game_hint := Label.new()
var _status := Label.new()
var _game := OptionButton.new()
var _replay_choices: Array[Button] = []
var _voice: Button
var _buttons := {}
var _action_titles := {}
var _action_formats := {}
var _voice_games: Array[String] = []
var _selected_kind := ""
var _pending := {}
## true cuando la estructura de la ventana ya se construyo (reabrir solo repinta).
var _built := false
# --- seccion de mods -------------------------------------------------------------------
var mod_picker := FileDialog.new()
## Ruta del registro de mods: la del perfil, salvo que una prueba fije otra.
var registry_path := ""
var _mods_entries: Array = []
var _mods_heading: Label
var _mods_hint: Label
var _mods_list: VBoxContainer
var _mods_add: Button
var _mods_status: Label


func _ready() -> void:
	for window: Window in [review, picker, confirm, mod_picker]:
		add_child(window)
	var backdrop := CanvasLayer.new()
	backdrop.layer = 80
	add_child(backdrop)
	var shade := ColorRect.new()
	shade.color = Color(0.01, 0.0, 0.02, 0.62)
	shade.mouse_filter = Control.MOUSE_FILTER_IGNORE
	shade.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	backdrop.add_child(shade)
	backdrop.hide()
	review.visibility_changed.connect(func() -> void: backdrop.visible = review.visible)
	DialogTheme.apply(review)
	DialogTheme.apply(confirm, true)
	review.wrap_controls = false
	review.borderless = true
	# El contenido va en un ScrollContainer acotado: en pantallas chicas el dialogo
	# entero no entra y las etiquetas con autowrap se estiran.
	_scroll = ScrollContainer.new()
	_scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	_scroll.vertical_scroll_mode = ScrollContainer.SCROLL_MODE_SHOW_ALWAYS
	_scroll.size_flags_vertical = Control.SIZE_EXPAND_FILL
	var screen := get_tree().root.get_visible_rect().size
	# Altura minima moderada: el scroll se queda con el resto del alto disponible
	# (EXPAND_FILL) y Cerrar siempre entra debajo, tambien en pantallas bajas.
	_scroll.custom_minimum_size = Vector2(minf(REVIEW_SIZE.x - 40.0, screen.x - 120.0),
			clampf(screen.y - 300.0, 120.0, 300.0))
	# AcceptDialog estira a todo su contenido el ULTIMO hijo directo: con el scroll y
	# Cerrar sueltos, Cerrar tapaba la lista. Un unico contenedor los apila.
	_content = VBoxContainer.new()
	_content.name = "Content"
	_content.add_theme_constant_override("separation", 8)
	review.add_child(_content)
	_content.add_child(_scroll)
	# Sin expandir, el contenido del scroll queda a su ancho minimo y todo se parte.
	_box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_scroll.add_child(_box)
	# El boton Cerrar de la ventana se superponia al contenido: el cierre vive adentro.
	review.get_ok_button().hide()
	_box.add_theme_constant_override("separation", 8)
	_heading.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_heading.add_theme_font_size_override("font_size", 23)
	_box.add_child(_heading)
	_game.custom_minimum_size.y = 36
	_box.add_child(_game)
	_game_hint.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_game_hint.add_theme_font_size_override("font_size", 13)
	# Recien ahora: lo que se construye se apila debajo del titulo y el selector.
	_style()


## Todo el color de la ventana sale de la paleta del juego elegido y se refresca al abrir.
## La estructura se construye una sola vez: reabrir no duplica botones ni conexiones.
func _style() -> void:
	if not _built:
		_built = true
		_build()
	_apply_palette()


func _apply_palette() -> void:
	var edge := DialogTheme.edge()
	var accent := DialogTheme.accent()
	review.theme = DialogTheme.theme()
	var frame: StyleBoxFlat = review.theme.get_stylebox("panel", "AcceptDialog").duplicate()
	frame.border_color = edge.darkened(0.15)
	frame.set_border_width_all(2)
	frame.set_corner_radius_all(14)
	frame.set_content_margin_all(22)
	frame.content_margin_bottom = 14
	review.add_theme_stylebox_override("panel", frame)
	_heading.add_theme_color_override("font_color", accent)
	_style_option(_game)
	var menu := _game.get_popup()
	var menu_frame: StyleBoxFlat = frame.duplicate()
	menu_frame.border_color = Color(edge, 0.55)
	menu_frame.set_border_width_all(1)
	menu_frame.set_corner_radius_all(6)
	menu_frame.set_content_margin_all(8)
	menu.add_theme_stylebox_override("panel", menu_frame)
	var hover := StyleBoxFlat.new()
	hover.bg_color = Color(edge, 0.14)
	hover.set_corner_radius_all(4)
	menu.add_theme_stylebox_override("hover", hover)
	menu.add_theme_color_override("font_color", accent)
	menu.add_theme_color_override("font_hover_color", Color.WHITE)
	menu.add_theme_constant_override("v_separation", 8)
	_game_hint.add_theme_color_override("font_color", Color(accent, 0.76))
	for kind in _action_formats:
		_action_formats[kind].add_theme_color_override("font_color", Color(accent, 0.70))
	if _mods_heading != null:
		_mods_heading.add_theme_color_override("font_color", accent)
		_mods_hint.add_theme_color_override("font_color", Color(accent, 0.76))
		_mods_status.add_theme_color_override("font_color", Color(accent, 0.76))


func _build() -> void:
	if not Paths.android_platform():
		_box.add_child(_game_hint)
	_game.item_selected.connect(func(_index: int) -> void: _update_voice())
	var actions := GridContainer.new()
	# Una sola columna: en dos, los titulos largos (segun el idioma) se salian de su placa.
	actions.columns = 1
	actions.add_theme_constant_override("h_separation", 12)
	actions.add_theme_constant_override("v_separation", 9)
	if Paths.android_platform():
		_buttons["save"] = _make_action("save")
		_box.add_child(_buttons["save"])
	_box.add_child(actions)
	for kind: String in FORMATS:
		if _buttons.has(kind): continue
		var button := _make_action(kind)
		actions.add_child(button)
		_buttons[kind] = button
	_voice = _buttons["voice"]
	_voice.visible = not Paths.android_platform()
	_voice.pressed.connect(_choose_voice)
	for kind in ["ydc", "ydr", "save", "background"]:
		_buttons[kind].pressed.connect(_choose.bind(kind))
	_buttons["default_background"].pressed.connect(_restore_background)
	if Paths.android_platform():
		_game.hide()
		_box.add_child(_game_hint)
		var choices := HBoxContainer.new()
		choices.add_theme_constant_override("separation", 8)
		_box.add_child(choices)
		var group := ButtonGroup.new()
		for index in Game.GAMES.size() + 1:
			var choice := Button.new()
			choice.toggle_mode = true
			choice.button_group = group
			choice.custom_minimum_size.y = 40
			choice.size_flags_horizontal = Control.SIZE_EXPAND_FILL
			choice.pressed.connect(_game.select.bind(index))
			choice.pressed.connect(_update_voice)
			choices.add_child(choice)
			_replay_choices.append(choice)
	_build_mods()
	_box.add_child(_status)
	_status.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_status.add_theme_font_size_override("font_size", 14)
	_status.hide()
	# Cerrar dentro del contenido: la fila de la ventana quedaba fuera de alcance en pantallas bajas.
	_close = Button.new()
	_close.custom_minimum_size.y = 44
	_close.pressed.connect(func() -> void: review.hide())
	# Debajo del scroll dentro del contenedor: siempre visible y sin taparlo.
	_content.add_child(_close)
	picker.access = FileDialog.ACCESS_FILESYSTEM
	picker.file_mode = FileDialog.FILE_MODE_OPEN_FILE
	picker.use_native_dialog = true
	picker.file_selected.connect(_selected)
	picker.canceled.connect(_return_to_review)
	# La carpeta de un mod se elige entera: registro de nombre + ruta, sin copiar datos.
	# En Android el selector nativo devuelve una URI de contenido (una carpeta no es una
	# ruta de archivos): ahi se importa el zip del mod (se descomprime en el perfil) o el
	# PCK (se copia al perfil y se monta). En escritorio un PCK tambien puede llegar por ruta.
	mod_picker.access = FileDialog.ACCESS_FILESYSTEM
	mod_picker.use_native_dialog = true
	if Paths.android_platform():
		mod_picker.file_mode = FileDialog.FILE_MODE_OPEN_FILE
		mod_picker.filters = PackedStringArray(["*.zip", "*.pck"])
		mod_picker.file_selected.connect(_mod_selected)
	else:
		mod_picker.file_mode = FileDialog.FILE_MODE_OPEN_DIR
		mod_picker.dir_selected.connect(_mod_selected)
	confirm.wrap_controls = false
	confirm.dialog_autowrap = true
	confirm.confirmed.connect(_commit)
	confirm.canceled.connect(func() -> void:
		_pending.clear()
		_return_to_review())


## Seccion de mods: lista ordenada de carpetas registradas con su boton de quitar.
func _build_mods() -> void:
	var section := VBoxContainer.new()
	section.add_theme_constant_override("separation", 6)
	_mods_heading = Label.new()
	_mods_heading.add_theme_font_size_override("font_size", 18)
	section.add_child(_mods_heading)
	_mods_hint = Label.new()
	_mods_hint.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_mods_hint.add_theme_font_size_override("font_size", 13)
	section.add_child(_mods_hint)
	_mods_list = VBoxContainer.new()
	_mods_list.add_theme_constant_override("separation", 4)
	section.add_child(_mods_list)
	_mods_add = Button.new()
	_mods_add.custom_minimum_size.y = 40
	_mods_add.pressed.connect(_choose_mod)
	section.add_child(_mods_add)
	_mods_status = Label.new()
	_mods_status.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_mods_status.add_theme_font_size_override("font_size", 13)
	_mods_status.hide()
	section.add_child(_mods_status)
	_box.add_child(section)


## Ruta del registro de mods en uso: la del perfil portable o la de una prueba.
func _registry_path() -> String:
	return registry_path if registry_path != "" else Paths.settings_path()


func _choose_mod() -> void:
	if Paths.storage_error:
		return
	mod_picker.title = text("mod_choose")
	mod_picker.popup_centered_ratio(0.8)


## Registra la carpeta elegida: el nombre visible es el de la carpeta y se agrega al
## final para respetar el orden en que el jugador instala sus mods. Un PCK elegido
## (posiblemente una URI de contenido de Android) se instala en el perfil y se monta.
func _mod_selected(path: String) -> void:
	var file_name := _document_name(path) if path.begins_with("content://") else path.get_file()
	if file_name.get_extension().to_lower() == "pck":
		await _import_mod_pack(path)
		return
	var source := path.simplify_path()
	if path.begins_with("content://") or source.get_extension().to_lower() == "zip":
		source = await _import_mod_zip(path)
		if source == "":
			_mods_status.text = text("invalid") % path
			_mods_status.show()
			return
	var name := Mods.folder_name(source)
	_mods_entries = Mods.add_entry(_mods_entries, name, source)
	if not Mods.save_entries(_mods_entries, _registry_path()):
		_mods_status.text = text("invalid") % source
		_mods_status.show()
		return
	_mods_status.text = text("mod_added") % name
	_mods_status.show()
	mods_changed.emit()
	_refresh_mods()


## Copia el zip elegido (posiblemente una URI de contenido de Android) a la carpeta de
## datos y lo descomprime como mod en un hilo aparte, mostrando el avance.
## Devuelve la carpeta resultante o "".
func _import_mod_zip(path: String) -> String:
	# Leer el contenido (Java en Android) va en el hilo principal; copiar y descomprimir
	# miles de archivos bloquearía la pantalla, así que va en un hilo.
	var bytes := FileAccess.get_file_as_bytes(path)
	if bytes.is_empty():
		return ""
	# En Android la URI termina en el id del documento (msf:...): el nombre real
	# ("marik.zip") lo da el proveedor de contenido.
	var file_name := _document_name(path) if path.begins_with("content://") else path.get_file()
	var name := file_name.get_basename()
	var temp := Paths.storage_dir.path_join("temp").path_join(name + ".zip")
	DirAccess.make_dir_recursive_absolute(temp.get_base_dir())
	var progress := {"done": 0, "total": 0}
	var worker := func() -> String:
		var file := FileAccess.open(temp, FileAccess.WRITE)
		if file == null:
			return ""
		file.store_buffer(bytes)
		file.close()
		var result := Mods.extract_zip(temp, name, Paths.storage_dir, progress)
		DirAccess.remove_absolute(temp)
		return result
	var thread := Thread.new()
	if thread.start(worker) != OK:
		return ""
	_mods_add.disabled = true
	_mods_status.show()
	while thread.is_alive():
		_mods_status.text = text("mod_importing") % [int(progress["done"]), int(progress["total"])]
		await get_tree().process_frame
	var target: String = thread.wait_to_finish()
	print("mod zip: %s failed=%d/%d" % [target, int(progress.get("failed", 0)), int(progress.get("total", 0))])
	_mods_add.disabled = Paths.storage_error
	return target


## Copia el PCK elegido (posiblemente una URI de contenido de Android) al perfil y lo
## valida como mod en un hilo aparte, mostrando el avance. Si sale bien registra la
## entrada con su raiz virtual y la monta; si falla se muestra el motivo del paquete.
## Resultado: {"ok", "root", "target", "error"}.
func _import_mod_pack(path: String) -> Dictionary:
	# Leer el contenido va en el hilo principal; copiar y validar el paquete en un hilo.
	var bytes := FileAccess.get_file_as_bytes(path)
	var file_name := _document_name(path) if path.begins_with("content://") else path.get_file()
	var name := file_name.get_basename()
	var result := {"ok": false, "root": "", "target": "", "error": ""}
	if bytes.is_empty() or name.is_empty():
		_show_mod_error(file_name, "open")
		return result
	var storage := Paths.storage_dir
	var temp := storage.path_join("temp").path_join(name + ".pck")
	DirAccess.make_dir_recursive_absolute(temp.get_base_dir())
	var progress := {"done": 0, "total": 1}
	var worker := func() -> Dictionary:
		var file := FileAccess.open(temp, FileAccess.WRITE)
		if file == null:
			return {"ok": false, "root": "", "target": "", "error": "open"}
		file.store_buffer(bytes)
		file.close()
		progress["done"] = 1
		var installed: Dictionary = Mods.install_pack(temp, name, storage)
		DirAccess.remove_absolute(temp)
		return installed
	var thread := Thread.new()
	if thread.start(worker) != OK:
		_show_mod_error(file_name, "start")
		return result
	_mods_add.disabled = true
	_mods_status.show()
	while thread.is_alive():
		_mods_status.text = text("mod_importing") % [int(progress["done"]), int(progress["total"])]
		await get_tree().process_frame
	result = thread.wait_to_finish()
	_mods_add.disabled = Paths.storage_error
	var target := str(result.get("target", ""))
	var root := str(result.get("root", ""))
	if bool(result.get("ok", false)) and Mods.root_in_use(_mods_entries, root):
		# La raiz virtual ya esta registrada: no se instala dos veces.
		_mods_status.text = text("mod_added") % Mods.folder_name(target)
		_mods_status.show()
		mods_changed.emit()
		_refresh_mods()
		return result
	var entry: Dictionary = Mods.entry(Mods.folder_name(target), target, "", "", root)
	if bool(result.get("ok", false)) and not Mods.mount(entry):
		result["ok"] = false
		result["error"] = "mount"
	if bool(result.get("ok", false)):
		_mods_entries.append(entry)
		if not Mods.save_entries(_mods_entries, _registry_path()):
			result["ok"] = false
			result["error"] = "registry"
	if not bool(result.get("ok", false)):
		_show_mod_error(file_name, str(result.get("error", "")))
		return result
	_mods_status.text = text("mod_added") % str(entry.get("name", ""))
	_mods_status.show()
	mods_changed.emit()
	_refresh_mods()
	return result


## Estado de error de la seccion de mods: el archivo y el motivo que dio el paquete.
func _show_mod_error(file_name: String, error: String) -> void:
	_mods_status.text = text("invalid") % (file_name if error == "" else "%s (%s)" % [file_name, error])
	_mods_status.show()


func _remove_mod(source: String) -> void:
	_mods_entries = Mods.remove_entry(_mods_entries, source)
	if not Mods.save_entries(_mods_entries, _registry_path()):
		_mods_status.text = text("invalid") % source
		_mods_status.show()
		return
	_mods_status.text = text("mod_removed") % Mods.folder_name(source)
	_mods_status.show()
	mods_changed.emit()
	_refresh_mods()


## Redibuja la lista en su orden actual (al abrir, agregar o quitar un mod).
func _refresh_mods() -> void:
	if not _built:
		return
	_mods_heading.text = text("mods")
	_mods_hint.text = text("mods_hint")
	_mods_add.text = text("mod_add")
	_mods_add.disabled = Paths.storage_error
	for child in _mods_list.get_children():
		# Fuera del arbol ya: reabrir en el mismo frame no duplica la lista.
		_mods_list.remove_child(child)
		child.queue_free()
	if _mods_entries.is_empty():
		var empty := Label.new()
		empty.text = text("mod_none")
		empty.add_theme_font_size_override("font_size", 13)
		_mods_list.add_child(empty)
		return
	for item in _mods_entries:
		var row := HBoxContainer.new()
		row.add_theme_constant_override("separation", 8)
		var label := Label.new()
		label.text = str(item.get("name", "")).uri_decode()
		label.tooltip_text = str(item.get("source", ""))
		label.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		label.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
		row.add_child(label)
		var remove := Button.new()
		remove.text = text("mod_remove")
		remove.tooltip_text = str(item.get("source", ""))
		remove.disabled = Paths.storage_error
		remove.pressed.connect(_remove_mod.bind(str(item.get("source", ""))))
		row.add_child(remove)
		_mods_list.add_child(row)


## OptionButton con la identidad del port: placa oscura, borde dorado y flecha dorada.
func _style_option(option: OptionButton) -> void:
	for state in ["normal", "hover", "pressed", "focus"]:
		var style := StyleBoxFlat.new()
		style.bg_color = Color(0.11, 0.075, 0.12, 0.96) if state in ["hover", "pressed"] else Color(0.035, 0.025, 0.03)
		style.border_color = DialogTheme.edge() if state != "normal" else Color(DialogTheme.edge(), 0.35)
		style.draw_center = state != "focus"
		style.set_border_width_all(2 if state == "focus" else 1)
		style.set_corner_radius_all(6)
		style.content_margin_left = 14
		style.content_margin_right = 10
		option.add_theme_stylebox_override(state, style)
	option.add_theme_color_override("font_color", DialogTheme.accent())
	option.add_theme_color_override("font_hover_color", Color.WHITE)
	option.add_theme_color_override("font_pressed_color", Color.WHITE)
	option.add_theme_font_size_override("font_size", 16)
	option.add_theme_icon_override("arrow", _arrow_icon(DialogTheme.edge()))


const ARROW_SVG := "<svg xmlns='http://www.w3.org/2000/svg' width='24' height='24' viewBox='0 0 24 24' fill='none' stroke='#%s' stroke-width='2.4' stroke-linecap='round' stroke-linejoin='round'><polyline points='6 9 12 15 18 9'/></svg>"


static func _arrow_icon(color: Color) -> ImageTexture:
	var image := Image.new()
	image.load_svg_from_string(ARROW_SVG % color.to_html(false), 0.9)
	return ImageTexture.create_from_image(image)


func _make_action(kind: String) -> Button:
	var button := Button.new()
	button.custom_minimum_size.y = 60
	button.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	var inset := MarginContainer.new()
	inset.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	inset.add_theme_constant_override("margin_left", 16)
	inset.add_theme_constant_override("margin_right", 12)
	inset.mouse_filter = Control.MOUSE_FILTER_IGNORE
	button.add_child(inset)
	var labels := VBoxContainer.new()
	labels.alignment = BoxContainer.ALIGNMENT_CENTER
	labels.mouse_filter = Control.MOUSE_FILTER_IGNORE
	inset.add_child(labels)
	var title := Label.new()
	title.add_theme_font_size_override("font_size", 16)
	labels.add_child(title)
	_action_titles[kind] = title
	var format := Label.new()
	format.text = FORMATS[kind]
	format.visible = not format.text.is_empty()
	format.add_theme_font_size_override("font_size", 13)
	_action_formats[kind] = format
	labels.add_child(format)
	return button


func text(key: String) -> String:
	var index := LANGUAGES.find(Assets.lang)
	return LABELS[key][index if index >= 0 else 1]


func open(voice_games: Array[String]) -> void:
	_voice_games = voice_games
	_style()
	_game.clear()
	_game.add_item(text("game"))
	_game_hint.text = text("replay_game" if Paths.android_platform() else "game_hint")
	for game in Game.GAMES:
		_game.add_item(Game.TITLES[game])
	_game.select(0)
	if not _replay_choices.is_empty():
		_replay_choices[0].text = text("automatic")
		_replay_choices[0].set_pressed_no_signal(true)
		for index in Game.GAMES.size():
			_replay_choices[index + 1].text = str(Game.GAMES[index]).capitalize()
	review.title = text("resources")
	_heading.text = review.title
	_close.text = text("close")
	for kind in _buttons:
		var title := text(kind)
		_action_titles[kind].text = title
		_buttons[kind].accessibility_name = title
		_buttons[kind].accessibility_description = FORMATS[kind]
		_buttons[kind].disabled = Paths.storage_error or (kind not in ["background", "default_background"] and not Paths.has_data())
		_buttons[kind].modulate.a = 0.48 if _buttons[kind].disabled else 1.0
	_mods_entries = Mods.load_entries(_registry_path())
	_mods_status.hide()
	_refresh_mods()
	_update_voice()
	_status.text = ""
	_show_review()


func _game_id() -> String:
	return Game.GAMES[_game.selected - 1] if _game.selected > 0 else ""


func _update_voice() -> void:
	_voice.disabled = not _voice_games.has(_game_id())
	_voice.modulate.a = 0.48 if _voice.disabled else 1.0
	_refresh_restore()


## El boton de restaurar actua sobre el overlay del juego elegido (o el global).
func _refresh_restore() -> void:
	if not _buttons.has("default_background"): return
	var restore: Button = _buttons["default_background"]
	restore.disabled = Paths.storage_error or not FileAccess.file_exists(Paths.duel_overlay_path(_game_id()))
	restore.modulate.a = 0.48 if restore.disabled else 1.0


func _choose_voice() -> void:
	review.hide()
	call_deferred("emit_signal", "voice_requested", _game_id())


func _choose(kind: String) -> void:
	_selected_kind = kind
	picker.title = text(kind)
	picker.filters = PackedStringArray(["*.dat, *.json ; system.dat / system.json"] if kind == "save" else ["*.%s ; %s" % [kind, kind.to_upper()]])
	if kind == "background":
		picker.clear_filters()
		picker.add_filter("*.png,*.jpg,*.jpeg,*.webp", FORMATS[kind], "image/png,image/jpeg,image/webp")
	review.hide()
	if OS.has_feature("android"):
		# Binary save/deck formats can be reported as different MIME types by document providers.
		if kind != "background": picker.clear_filters()
		picker.popup_file_dialog.call_deferred()
	else:
		picker.popup_centered_ratio.call_deferred(0.8)


func _return_to_review() -> void:
	_show_review.call_deferred()


func _show_review() -> void:
	_refresh_restore()
	_status.visible = not _status.text.is_empty()
	var dialog_size := REVIEW_SIZE
	if _status.visible:
		dialog_size.y += 50
	review.popup_centered_clamped(dialog_size, 0.9)
	# El foco en un boton del fondo arrastraba el scroll: se muestra desde arriba.
	_scroll.set_deferred("scroll_vertical", 0)


func _selected(path: String) -> void:
	picker.hide()
	var name := _document_name(path)
	var plan := _prepare(_selected_kind, path, _game_id(), name)
	if plan.is_empty():
		_status.text = text("invalid") % name
		_return_to_review()
		return
	if plan.get("needs_game", false):
		_status.text = text("choose_replay")
		_return_to_review()
		return
	_pending = plan
	if plan.exists:
		confirm.title = text("continue")
		confirm.dialog_text = text("replace") % _destination_label(plan)
		if _selected_kind == "save": confirm.dialog_text += "\n" + text("replace_save")
		confirm.ok_button_text = text("continue")
		confirm.cancel_button_text = text("cancel")
		confirm.popup_centered.call_deferred(Vector2i(550, 172))
		confirm.get_cancel_button().grab_focus.call_deferred()
	else:
		_commit()


func _destination_label(plan: Dictionary) -> String:
	if plan.kind == "background":
		return text("background_name") if not plan.has("game") \
				else "%s · %s" % [Game.TITLES[plan.game], text("background_name")]
	return plan.target.get_file() if not plan.has("game") else "%s · %s" % [Game.TITLES[plan.game], plan.target.get_file()]


func _document_name(path: String) -> String:
	if path.begins_with("content://") and Engine.has_singleton("AndroidRuntime"):
		var runtime := Engine.get_singleton("AndroidRuntime")
		var java := Engine.get_singleton("JavaClassWrapper")
		var uri_class: Object = java.wrap("android.net.Uri")
		var uri: Object = uri_class.parse(path)
		var resolver: Object = runtime.getApplicationContext().getContentResolver()
		var signal_class: Object = java.wrap("android.os.CancellationSignal")
		# The Java bridge requires typed filters, even when the query has none.
		var cursor: Object = resolver.query(uri, PackedStringArray(["_display_name"]),
			"", PackedStringArray(), "", signal_class.CancellationSignal())
		if cursor != null:
			var name: String = str(cursor.getString(0)) if cursor.moveToFirst() and not cursor.isNull(0) else ""
			cursor.close()
			if not name.is_empty(): return name.replace("\\", "/").get_file()
	return path.get_file().uri_decode().replace("\\", "/").get_file() if path.begins_with("content://") else path.get_file()


func _prepare(kind: String, path: String, selected_game: String, name := "") -> Dictionary:
	var target := ""
	var plan := {"kind": kind, "source": path}
	if name.is_empty(): name = path.get_file()
	var filename := name.get_basename()
	var extension := name.get_extension().to_lower()
	match kind:
		"background":
			plan["raw"] = _background_bytes(path)
			if plan.raw.is_empty(): return {}
			# Con un juego elegido el overlay es suyo; en automatico, el global.
			if Game.GAMES.has(selected_game): plan["game"] = selected_game
			target = Paths.duel_overlay_path(selected_game if Game.GAMES.has(selected_game) else "")
		"ydc":
			if extension != "ydc": return {}
			var deck := Ydc.load(path)
			if deck.is_empty() or deck.main.size() > 80 or deck.fusion.size() > 15 or deck.side.size() > 15: return {}
			plan["deck"] = deck
			target = Paths.save_dir.path_join("decks").path_join(filename + ".ydc")
		"ydr":
			if extension != "ydr": return {}
			var raw := FileAccess.get_file_as_bytes(path)
			var replay: RefCounted = load("res://engine/core/ydr.gd").parse(raw)
			if replay == null: return {}
			var game: String = {100: "yugi", 200: "kaiba"}.get(replay.duel_version, "")
			if replay.duel_version >= 1000: game = "joey"
			# Older Joey replays can share Yugi's version; a manual choice takes priority.
			if Game.GAMES.has(selected_game): game = selected_game
			if game.is_empty(): return {"needs_game": true}
			plan["raw"] = raw
			plan["game"] = game
			target = Paths.save_dir.path_join("replays").path_join(game).path_join(filename + ".ydr")
		"save":
			plan["source_digest"] = FileAccess.get_sha256(path)
			if plan.source_digest.is_empty(): return {}
			if path.begins_with("content://") and extension not in ["dat", "json"]:
				extension = "dat" if not SystemDat.decode(FileAccess.get_file_as_bytes(path)).is_empty() else "json"
			match extension:
				"dat":
					if SystemDat.decode(FileAccess.get_file_as_bytes(path)).is_empty(): return {}
				"json":
					if not Store.valid(Store.read(path)): return {}
				_: return {}
			plan["save_format"] = extension
			target = SaveData.path()
		_: return {}
	var source_path := path.simplify_path()
	var target_path := target.simplify_path()
	if OS.get_name() == "Windows":
		source_path = source_path.to_lower()
		target_path = target_path.to_lower()
	if source_path == target_path or DirAccess.dir_exists_absolute(target):
		return {}
	plan["target"] = target
	plan["exists"] = FileAccess.file_exists(target)
	plan["digest"] = FileAccess.get_sha256(target) if plan.exists else ""
	if plan.exists and plan.digest.is_empty(): return {}
	return plan


func _commit() -> void:
	var plan := _pending
	_pending = {}
	if plan.is_empty(): return
	var target: String = plan.target
	if (FileAccess.file_exists(target) != plan.exists
			or (plan.exists and FileAccess.get_sha256(target) != plan.digest)
			or (plan.has("source_digest") and FileAccess.get_sha256(plan.source) != plan.source_digest)):
		_status.text = text("changed")
		_return_to_review()
		return
	var imported := false
	if not Paths.storage_error:
		imported = _replace_save(plan) if plan.kind == "save" else _write_file(plan)
	_status.text = text("done") % _destination_label(plan) if imported else text("invalid") % target.get_file()
	if imported and plan.kind == "background":
		LauncherSettings.aspect = "overlay"
		LauncherSettings.save_preferences()
		_status.text = text("background_applied")
	_return_to_review()


func _restore_background() -> void:
	var target := Paths.duel_overlay_path(_game_id())
	var restored := not Paths.storage_error and DirAccess.remove_absolute(target) == OK
	_status.text = text("background_restored") if restored else text("invalid") % target.get_file()
	_show_review()


func _background_bytes(path: String) -> PackedByteArray:
	# Decode from bytes so Android providers can return extensionless content URIs.
	var file := FileAccess.open(path, FileAccess.READ)
	if file == null: return PackedByteArray()
	var bytes := file.get_buffer(mini(file.get_length(), MAX_IMAGE_BYTES + 1))
	file.close()
	if bytes.size() < 12 or bytes.size() > MAX_IMAGE_BYTES: return PackedByteArray()
	var image := Image.new()
	var error := ERR_FILE_UNRECOGNIZED
	if bytes[0] == 0x89 and bytes.slice(1, 4).get_string_from_ascii() == "PNG":
		error = image.load_png_from_buffer(bytes)
	elif bytes[0] == 0xff and bytes[1] == 0xd8:
		error = image.load_jpg_from_buffer(bytes)
	elif bytes.slice(0, 4).get_string_from_ascii() == "RIFF" and bytes.slice(8, 12).get_string_from_ascii() == "WEBP":
		error = image.load_webp_from_buffer(bytes)
	if error != OK or image.is_empty(): return PackedByteArray()
	var size := image.get_size()
	var edge := maxi(size.x, size.y)
	if edge > MAX_BACKGROUND_EDGE:
		var fitted := Vector2i((Vector2(size) * MAX_BACKGROUND_EDGE / edge).round())
		image.resize(maxi(1, fitted.x), maxi(1, fitted.y), Image.INTERPOLATE_LANCZOS)
	return image.save_webp_to_buffer()


func _replace_save(plan: Dictionary) -> bool:
	var target: String = plan.target
	if plan.exists:
		var backup := target.get_base_dir().path_join("system.before-import-%s.json" % Time.get_ticks_usec())
		if FileAccess.file_exists(backup) or DirAccess.copy_absolute(target, backup) != OK:
			return false
		if FileAccess.get_sha256(backup) != plan.digest:
			DirAccess.remove_absolute(backup)
			return false
	var source: String = plan.source
	return SaveData.import_system_dat(source, true) if plan.save_format == "dat" else SaveData.import_portable_save(source)


func _write_file(plan: Dictionary) -> bool:
	var target: String = plan.target
	if DirAccess.make_dir_recursive_absolute(target.get_base_dir()) != OK: return false
	var staging := target + ".import-%s" % Time.get_ticks_usec()
	var written := false
	if plan.kind == "ydc":
		var header := SaveData.deck_file_header(true)
		if header.is_empty(): return false
		written = Ydc.save(staging, plan.deck, header) and Ydc.load(staging) == plan.deck and Ydc.header(staging) == header
	else:
		var file := FileAccess.open(staging, FileAccess.WRITE)
		if file != null:
			file.store_buffer(plan.raw)
			file.flush()
			written = file.get_error() == OK
			file.close()
	if written and DirAccess.rename_absolute(staging, target) == OK:
		return true
	if FileAccess.file_exists(staging): DirAccess.remove_absolute(staging)
	return false
