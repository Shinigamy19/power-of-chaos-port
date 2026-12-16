extends AcceptDialog
## Panel de sincronización del selector, como el de Android (GameSelectActivity.showSync):
## cargar los packs del juego en zip, guardar o restaurar el progreso y abrir Google Drive.

signal drive_requested
signal packs_imported

const Transfer = preload("res://ui/launcher/transfer.gd")
const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")

## Idioma del port ("es"/"en"); el resto cae al inglés, como cloud_dialog.
var lang := "en"

var _buttons: Array[Button] = []
var _status := ""
var _pending := ""
var _actions := GridContainer.new()
var _intro := Label.new()
var _status_label := Label.new()
var _picker := FileDialog.new()
var _saver := FileDialog.new()
var _confirm := ConfirmationDialog.new()
var _guide := AcceptDialog.new()

const TEXTS := {
	"es": {
		"intro": "Lleva packs del juego al port y guarda o restaura tu progreso.",
		"packs": "Cargar archivos del juego",
		"how": "Cómo conseguir los archivos",
		"save": "Guardar progreso",
		"restore": "Restaurar progreso",
		"installed": "Instalado",
		"saved": "Progreso guardado",
		"restored": "Progreso restaurado",
		"failed": "No se pudo: el archivo no es válido",
		"overwrite": "Esto reemplaza tu partida actual.",
		"close": "Cerrar",
		"guide": "Necesitás tu propia copia de los juegos originales para PC. Esta app no incluye ni descarga archivos del juego.\n\n1. Instalá el juego original en tu PC.\n2. Instalá Python 3.\n3. En la carpeta tools del proyecto ejecutá:\n   python make_packs.py\n4. Se crean poc-packs/poc-yugi.zip, poc-kaiba.zip y poc-joey.zip.\n5. Acá tocá Sincronizar > Cargar archivos del juego y elegilos.\n\nProgreso: Guardar escribe un zip con tu partida; Restaurar lo vuelve a cargar (por ejemplo desde Drive).",
	},
	"en": {
		"intro": "Bring game packs into the port and save or restore your progress.",
		"packs": "Load game files",
		"how": "How to get the files",
		"save": "Save progress",
		"restore": "Restore progress",
		"installed": "Installed",
		"saved": "Progress saved",
		"restored": "Progress restored",
		"failed": "Failed: that file is not valid",
		"overwrite": "This replaces your current save.",
		"close": "Close",
		"guide": "You need your own copy of the original PC games. This app does not include or download game files.\n\n1. Install the original game on your PC.\n2. Install Python 3.\n3. In the project's tools folder run:\n   python make_packs.py\n4. It creates poc-packs/poc-yugi.zip, poc-kaiba.zip and poc-joey.zip.\n5. Here, tap Sync > Load game files and pick them.\n\nProgress: Save writes a zip with your save; Restore loads it back (from Drive, for example).",
	},
	"pt": {
		"intro": "Leve pacotes do jogo para o port e salve ou restaure seu progresso.",
		"packs": "Carregar arquivos do jogo",
		"how": "Como conseguir os arquivos",
		"save": "Salvar progresso",
		"restore": "Restaurar progresso",
		"installed": "Instalado",
		"saved": "Progresso salvo",
		"restored": "Progresso restaurado",
		"failed": "Não foi possível: o arquivo não é válido",
		"overwrite": "Isto substitui sua partida atual.",
		"close": "Fechar",
		"guide": "Você precisa da sua própria cópia dos jogos originais para PC. Este aplicativo não inclui nem baixa arquivos do jogo.\n\n1. Instale o jogo original no seu PC.\n2. Instale o Python 3.\n3. Na pasta tools do projeto execute:\n   python make_packs.py\n4. São criados poc-packs/poc-yugi.zip, poc-kaiba.zip e poc-joey.zip.\n5. Aqui toque em Sincronizar > Carregar arquivos do jogo e escolha-os.\n\nProgresso: Salvar grava um zip com sua partida; Restaurar o carrega de volta (por exemplo desde o Drive).",
	},
	"ja": {
		"intro": "ゲームのパックを取り込み、進行状況を保存または復元します。",
		"packs": "ゲームのファイルを読み込む",
		"how": "ファイルの入手方法",
		"save": "進行状況を保存",
		"restore": "進行状況を復元",
		"installed": "インストール済み",
		"saved": "進行状況を保存しました",
		"restored": "進行状況を復元しました",
		"failed": "失敗: 無効なファイルです",
		"overwrite": "現在のセーブデータを置き換えます。",
		"close": "閉じる",
		"guide": "オリジナルの PC ゲームのコピーが必要です。このアプリはゲームファイルを含まず、ダウンロードもしません。\n\n1. PC にオリジナルゲームをインストールします。\n2. Python 3 をインストールします。\n3. プロジェクトの tools フォルダで実行:\n   python make_packs.py\n4. poc-packs/poc-yugi.zip、poc-kaiba.zip、poc-joey.zip が作成されます。\n5. ここで「同期 > ゲームのファイルを読み込む」を押して選びます。\n\n進行状況: 保存はセーブデータを zip に書き出し、復元はそれを読み込みます（Drive などから）。",
	},
}


func _ready() -> void:
	title = "Power of Chaos"
	min_size = Vector2i(320, 0)
	dialog_autowrap = true
	wrap_controls = true  # los botones se acomodan si no entran a lo ancho
	# Nunca mas grande que la ventana real: se abre con el tamano de su contenido.
	max_size = Vector2i(get_tree().root.get_visible_rect().size)
	DialogTheme.apply(self)
	about_to_popup.connect(_refresh)
	# El contenido propio va en una grilla: la fila de botones del diálogo no entra
	# en pantallas chicas (se medía 1174 px en una pantalla de 800).
	# El contenido va en un ScrollContainer acotado: las etiquetas con autowrap
	# reportan su altura mínima a 1 carácter de ancho y sin esto la ventana se estira.
	var scroll := ScrollContainer.new()
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	scroll.vertical_scroll_mode = ScrollContainer.SCROLL_MODE_SHOW_ALWAYS
	scroll.custom_minimum_size = Vector2(500, 200)
	add_child(scroll)
	var body := VBoxContainer.new()
	body.add_theme_constant_override("separation", 10)
	scroll.add_child(body)
	_intro.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	body.add_child(_intro)
	_status_label.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	body.add_child(_status_label)
	_actions.columns = 2
	_actions.add_theme_constant_override("h_separation", 8)
	_actions.add_theme_constant_override("v_separation", 8)
	body.add_child(_actions)
	# Las ventanas hijas van al padre: dentro del diálogo suman su altura mínima.
	_picker.file_mode = FileDialog.FILE_MODE_OPEN_FILE
	_picker.access = FileDialog.ACCESS_FILESYSTEM
	_picker.use_native_dialog = true
	_picker.filters = PackedStringArray(["*.zip ; ZIP"])
	_picker.file_selected.connect(_open_selected)
	get_parent().add_child(_picker)
	_saver.file_mode = FileDialog.FILE_MODE_SAVE_FILE
	_saver.access = FileDialog.ACCESS_FILESYSTEM
	_saver.use_native_dialog = true
	_saver.filters = PackedStringArray(["*.zip ; ZIP"])
	_saver.current_file = "poc-progress.zip"
	_saver.file_selected.connect(_save_selected)
	get_parent().add_child(_saver)
	_confirm.confirmed.connect(_restore)
	get_parent().add_child(_confirm)
	DialogTheme.apply(_confirm, true)
	_guide.dialog_autowrap = true
	_guide.min_size = Vector2i(560, 0)
	get_parent().add_child(_guide)
	DialogTheme.apply(_guide)


func _text(key: String) -> String:
	var table: Dictionary = TEXTS["ja" if lang.begins_with("ja") else ("es" if lang.begins_with("es") else ("pt" if lang.begins_with("pt") else "en"))]
	return str(table.get(key, key))


func _refresh() -> void:
	for button in _buttons:
		_actions.remove_child(button)
		button.queue_free()
	_buttons.clear()
	get_ok_button().text = _text("close")
	_intro.text = _text("intro")
	_status_label.text = _status
	_status_label.visible = _status != ""
	_add(_text("packs"), "packs")
	_add(_text("how"), "how")
	_add(_text("save"), "save")
	_add(_text("restore"), "restore")
	_add("Google Drive", "drive")


func _add(text: String, action: String) -> void:
	var button := Button.new()
	button.text = text
	button.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	button.pressed.connect(_action.bind(action))
	_actions.add_child(button)
	_buttons.append(button)


func _action(action: String) -> void:
	match action:
		"packs":
			_pending = "packs"
			_picker.popup_centered_ratio(0.8)
		"how":
			_guide.title = _text("how")
			_guide.dialog_text = _text("guide")
			_guide.get_ok_button().text = _text("close")
			_guide.popup_centered_clamped(Vector2i(640, 460), 0.92)
		"save":
			_saver.popup_centered_ratio(0.8)
		"restore":
			_confirm.dialog_text = _text("overwrite")
			_confirm.ok_button_text = _text("restore")
			_confirm.popup_centered()
		"drive":
			drive_requested.emit()


func _restore() -> void:
	_pending = "restore"
	_picker.popup_centered_ratio(0.8)


func _open_selected(path: String) -> void:
	if _pending == "packs":
		var installed := Transfer.import_packs(path, Paths.data_dir)
		if installed.is_empty():
			_status = _text("failed")
		else:
			_status = "%s: %s" % [_text("installed"), ", ".join(installed)]
			Assets.reindex()
			CardDB.load_db()
			packs_imported.emit()
	elif _pending == "restore":
		if Transfer.import_progress(path, Paths.save_dir):
			SaveData.load_or_create()
			_status = _text("restored")
		else:
			_status = _text("failed")
	_pending = ""
	_refresh()


func _save_selected(path: String) -> void:
	_status = _text("saved") if Transfer.export_progress(path, Paths.save_dir) else _text("failed")
	_refresh()
