extends AcceptDialog
## Ventana de informacion del selector, con el contenido del panel Info de Android:
## a la izquierda los juegos (coleccion, catalogo y carpeta del pack por juego) y a la
## derecha el credito (aviso, perfil de GitHub, sitio de contacto y donaciones).

const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")


## La ventana sigue la paleta del juego elegido (DialogTheme la recibe del launcher).
func _edge() -> Color:
	return DialogTheme.edge()


func _accent() -> Color:
	return DialogTheme.accent()

const AUTHOR_URL := "https://github.com/Shinigamy19"
const CONTACT_URL := "https://shinigamy19.tech"
## Canales de donacion del panel Android, en su orden.
const DONATE_CHANNELS := [
	["Cafecito", "https://cafecito.app/shinigamy19"],
	["Mercado Pago", "https://ceneka.net/mp/d/shinigamy19"],
	["PayPal", "https://www.paypal.me/shinigamy19"],
	["Ko-fi", "https://ko-fi.com/shinigamy19"],
	["Patreon", "https://www.patreon.com/shinigamy19"],
]

const TABS := {
	"s": ["Juegos", "Creador"], "e": ["Games", "Creator"], "g": ["Spiele", "Ersteller"],
	"f": ["Jeux", "Créateur"], "i": ["Giochi", "Autore"], "j": ["ゲーム", "クレジット"],
	"p": ["Jogos", "Criador"],
}
const ABOUT := {
	"s": "Proyecto no oficial hecho por fans, sin relación con Konami. No incluye archivos del juego y no se vende nada.",
	"e": "Unofficial fan project, not affiliated with or endorsed by Konami. It ships no game files and nothing is sold.",
	"g": "Inoffizielles Fanprojekt ohne Verbindung zu Konami. Es enthält keine Spieldateien und nichts wird verkauft.",
	"f": "Projet de fan non officiel, sans lien avec Konami. Aucun fichier du jeu n'est fourni et rien n'est vendu.",
	"i": "Progetto amatoriale non ufficiale, senza legami con Konami. Non include file di gioco e nulla è in vendita.",
	"j": "非公式のファンプロジェクトです。コナミとは関係ありません。ゲームファイルは含まれず、販売もされません。",
	"p": "Projeto de fãs não oficial, sem relação com a Konami. Não inclui arquivos do jogo e nada é vendido.",
}
## Qué sale del equipo: anuncios descargados y reportes enviados al hub del desarrollador.
const PRIVACY := {
	"s": "Los anuncios se leen de Firebase. Los reportes de errores, las sugerencias y un identificador anónimo de instalación se envían al Firebase del desarrollador; no se envía ningún otro dato.",
	"e": "Announcements are read from Firebase. Bug reports, suggestions and an anonymous install id are sent to the developer's Firebase project; no other data is sent.",
	"g": "Ankündigungen werden von Firebase gelesen. Fehlerberichte, Vorschläge und eine anonyme Installations-ID werden an das Firebase-Projekt des Entwicklers gesendet; keine weiteren Daten.",
	"f": "Les annonces sont lues depuis Firebase. Les signalements de bugs, les suggestions et un identifiant d'installation anonyme sont envoyés au projet Firebase du développeur ; aucune autre donnée.",
	"i": "Gli annunci vengono letti da Firebase. Segnalazioni di errori, suggerimenti e un identificatore anonimo di installazione vengono inviati al progetto Firebase dello sviluppatore; nessun altro dato.",
	"j": "お知らせは Firebase から読み込みます。不具合の報告、提案、匿名のインストール ID は開発者の Firebase プロジェクトに送信されます。それ以外のデータは送信しません。",
	"p": "Os anúncios são lidos do Firebase. Relatos de erros, sugestões e um identificador anônimo de instalação são enviados ao projeto Firebase do desenvolvedor; nenhum outro dado.",
}
const DONATE_TEXT := {
	"s": "Si te gusta el port, podés apoyar su desarrollo.",
	"e": "If you enjoy the port you can support its development.",
	"g": "Wenn dir der Port gefällt, kannst du seine Entwicklung unterstützen.",
	"f": "Si le port te plaît, tu peux soutenir son développement.",
	"i": "Se il port ti piace puoi sostenerne lo sviluppo.",
	"j": "このポートが気に入ったら、開発を支援できます。",
	"p": "Se você gosta do port, pode apoiar seu desenvolvimento.",
}
const LABELS := {
	"s": {"collection": "Colección", "cards": "cartas", "no_pack": "sin pack", "files": "Los archivos van en:", "made_by": "Creado por", "github": "Perfil de GitHub", "donate": "Donar", "close": "Cerrar", "version": "Versión", "updates": "Actualizaciones desde GitHub", "licenses": "Licencias", "changelog": "Historial de cambios"},
	"e": {"collection": "Collection", "cards": "cards", "no_pack": "no pack", "files": "Files go in:", "made_by": "Made by", "github": "GitHub profile", "donate": "Donate", "close": "Close", "version": "Version", "updates": "Updates from GitHub", "licenses": "Licenses", "changelog": "Changelog"},
	"g": {"collection": "Sammlung", "cards": "Karten", "no_pack": "kein Pack", "files": "Dateien liegen in:", "made_by": "Erstellt von", "github": "GitHub-Profil", "donate": "Spenden", "close": "Schließen", "version": "Version", "updates": "Updates von GitHub", "licenses": "Lizenzen", "changelog": "Änderungsverlauf"},
	"f": {"collection": "Collection", "cards": "cartes", "no_pack": "sans pack", "files": "Les fichiers vont dans :", "made_by": "Créé par", "github": "Profil GitHub", "donate": "Faire un don", "close": "Fermer", "version": "Version", "updates": "Mises à jour depuis GitHub", "licenses": "Licences", "changelog": "Historique des versions"},
	"i": {"collection": "Collezione", "cards": "carte", "no_pack": "senza pack", "files": "I file vanno in:", "made_by": "Creato da", "github": "Profilo GitHub", "donate": "Dona", "close": "Chiudi", "version": "Versione", "updates": "Aggiornamenti da GitHub", "licenses": "Licenze", "changelog": "Cronologia versioni"},
	"j": {"collection": "コレクション", "cards": "枚", "no_pack": "パックなし", "files": "ファイルの場所:", "made_by": "制作:", "github": "GitHub プロフィール", "donate": "支援", "close": "閉じる", "version": "バージョン", "updates": "GitHub からの更新", "licenses": "ライセンス", "changelog": "更新履歴"},
	"p": {"collection": "Coleção", "cards": "cartas", "no_pack": "sem pacote", "files": "Os arquivos vão em:", "made_by": "Criado por", "github": "Perfil do GitHub", "donate": "Doar", "close": "Fechar", "version": "Versão", "updates": "Atualizações do GitHub", "licenses": "Licenças", "changelog": "Histórico de mudanças"},
}
## Notas de la versión desplegadas dentro de Info (se alternan con el enlace).
var _notes: RichTextLabel = null
var _changelog_link: LinkButton = null

## Marco del contenido: dos placas independientes (juegos y creador), cada una con su scroll.
var _split := GridContainer.new()
var _frames: Array[PanelContainer] = []
var _games := VBoxContainer.new()
var _creator := VBoxContainer.new()


func _ready() -> void:
	title = "Info"
	dialog_autowrap = true
	min_size = Vector2i(320, 0)
	# La ventana se adapta a la pantalla real (responsive): nunca mas ancha que ella.
	var screen := get_tree().root.get_visible_rect().size
	max_size = Vector2i(screen)
	DialogTheme.apply(self)
	_split.add_theme_constant_override("h_separation", 12)
	_split.add_theme_constant_override("v_separation", 12)
	add_child(_split)
	for column: VBoxContainer in [_games, _creator]:
		column.add_theme_constant_override("separation", 8)
		_add_frame(column)
	_layout()
	get_viewport().size_changed.connect(_layout)
	about_to_popup.connect(_fill)
	_fill()


## Dos cuadros con scroll propio y responsive: lado a lado si hay ancho, apilados si no.
## El conjunto usa el espacio disponible de la pantalla, con margenes.
func _layout() -> void:
	var screen := get_tree().root.get_visible_rect().size
	_split.columns = 2 if screen.x >= 640.0 else 1
	_split.custom_minimum_size = Vector2(clampf(screen.x - 120.0, 320.0, 820.0),
			clampf(screen.y - 200.0, 260.0, 640.0))


## Placa con filete propio y su ScrollContainer vertical independiente.
func _add_frame(box: VBoxContainer) -> void:
	var frame := PanelContainer.new()
	frame.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	frame.size_flags_vertical = Control.SIZE_EXPAND_FILL
	var scroll := ScrollContainer.new()
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	scroll.vertical_scroll_mode = ScrollContainer.SCROLL_MODE_SHOW_ALWAYS
	scroll.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	scroll.size_flags_vertical = Control.SIZE_EXPAND_FILL
	frame.add_child(scroll)
	# Sin esto el contenido del scroll queda a su ancho minimo (1 caracter con
	# autowrap) y todo el texto se parte en columnas de una palabra.
	box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	scroll.add_child(box)
	_split.add_child(frame)
	_frames.append(frame)


func _lang() -> String:
	return Assets.lang if TABS.has(Assets.lang) else "e"


func _label(key: String) -> String:
	return str(LABELS[_lang()][key])


## Se reconstruye al abrir: la coleccion y el pack cambian con el uso.
func _fill() -> void:
	_notes = null
	_changelog_link = null
	for frame: PanelContainer in _frames:
		frame.add_theme_stylebox_override("panel", _content_style())  # la paleta cambia con el juego elegido
	for column: VBoxContainer in [_games, _creator]:
		for child in column.get_children():
			column.remove_child(child)
			child.queue_free()
	_fill_games()
	_fill_creator()
	get_ok_button().text = _label("close")


## Placa oscura con el filete del tema, como el panel de ajustes.
func _content_style() -> StyleBoxFlat:
	var content := StyleBoxFlat.new()
	content.bg_color = Color(0.035, 0.025, 0.02, 0.85)
	content.border_color = Color(_edge(), 0.22)
	content.set_border_width_all(1)
	content.set_corner_radius_all(8)
	content.set_content_margin_all(16)
	return content


func _fill_games() -> void:
	_title(_games, TABS[_lang()][0])
	var collection: Dictionary = SaveData.data.get("collection", {})
	var owned := 0
	for key in collection:
		owned += int(collection[key])
	_heading(_games, "%s: %d %s" % [_label("collection"), owned, _label("cards")])
	for game in Game.GAMES:
		# Cada juego es un bloque: titulo y ruta juntos, bloques separados entre si.
		var block := VBoxContainer.new()
		block.add_theme_constant_override("separation", 2)
		_games.add_child(block)
		if Paths.has_game(game):
			var pool := CardDB.obtainable_in(game).size()
			_heading(block, "%s - %d %s" % [Game.TITLES[game], pool, _label("cards")])
			_path(block, "%s %s" % [_label("files"), ProjectSettings.globalize_path(Paths.data_dir.path_join(game))])
		else:
			_heading(block, "%s - %s" % [Game.TITLES[game], _label("no_pack")])


func _fill_creator() -> void:
	_title(_creator, TABS[_lang()][1])
	_heading(_creator, "%s Shinigamy19" % _label("made_by"))
	_text(_creator, str(ABOUT[_lang()]))
	_text(_creator, str(PRIVACY[_lang()]))
	_heading(_creator, "%s %s" % [_label("version"), Updates.current])
	_link(_creator, _label("updates"), Updates.REPOSITORY + "/releases")
	_changelog_link = _action_link(_creator, _label("changelog"), _toggle_notes)
	_action_link(_creator, _label("licenses"), _open_licenses)
	_link(_creator, _label("github"), AUTHOR_URL)
	_link(_creator, "shinigamy19.tech", CONTACT_URL)
	_title(_creator, _label("donate"))
	_text(_creator, str(DONATE_TEXT[_lang()]))
	for channel in DONATE_CHANNELS:
		_link(_creator, channel[0], channel[1])


## Titulo de cada columna (Juegos / Creador).
func _title(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.add_theme_color_override("font_color", _edge())
	label.add_theme_font_size_override("font_size", 21)
	box.add_child(label)


func _heading(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	label.add_theme_color_override("font_color", _accent())
	label.add_theme_font_size_override("font_size", 15)
	box.add_child(label)


func _text(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	label.add_theme_color_override("font_color", _accent())
	label.add_theme_font_size_override("font_size", 14)
	box.add_child(label)


## Ruta completa en varias lineas (se corta en cualquier punto) para aprovechar el ancho.
func _path(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.tooltip_text = value
	label.autowrap_mode = TextServer.AUTOWRAP_ARBITRARY
	label.add_theme_color_override("font_color", _accent())
	label.add_theme_font_size_override("font_size", 13)
	box.add_child(label)


func _link(box: VBoxContainer, value: String, url: String) -> void:
	var link := LinkButton.new()
	link.text = value
	link.tooltip_text = url
	link.add_theme_color_override("font_color", _accent())
	link.add_theme_color_override("font_hover_color", Color.WHITE)
	link.add_theme_font_size_override("font_size", 15)
	link.pressed.connect(func() -> void: OS.shell_open(url))
	box.add_child(link)


func _action_link(box: VBoxContainer, value: String, action: Callable) -> LinkButton:
	var link := LinkButton.new()
	link.text = value
	link.add_theme_color_override("font_color", _accent())
	link.add_theme_color_override("font_hover_color", Color.WHITE)
	link.add_theme_font_size_override("font_size", 15)
	link.pressed.connect(action)
	box.add_child(link)
	return link


## Muestra u oculta las notas de las últimas versiones dentro de Info (sin salir a GitHub).
func _show_notes() -> void:
	if _notes == null:
		_toggle_notes()


func _toggle_notes() -> void:
	if _notes != null:
		_creator.remove_child(_notes)
		_notes.queue_free()
		_notes = null
		return
	_notes = RichTextLabel.new()
	_notes.fit_content = true
	_notes.scroll_active = false
	_notes.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_notes.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_notes.add_theme_font_size_override("normal_font_size", 13)
	_notes.add_theme_color_override("default_color", _accent())
	_notes.add_theme_constant_override("line_separation", 3)
	_creator.add_child(_notes)
	if _changelog_link != null:
		_creator.move_child(_notes, _changelog_link.get_index() + 1)
	_fill_notes(_release_notes_text())


## Notas de la versión actual y las anteriores que trajo el chequeo de GitHub.
func _release_notes_text() -> String:
	var empty := Assets.pick("GitHub no publicó notas para esta versión.",
			"GitHub did not publish notes for this release.",
			"GitHub はこのリリースのノートを公開していません。")
	var sections := PackedStringArray()
	for release: Dictionary in Updates.release_history:
		var notes := str(release.get("notes", ""))
		sections.append("%s\n%s" % [str(release.get("tag", "")), notes if not notes.is_empty() else empty])
	if sections.is_empty() and Updates.release_notes != "":
		sections.append("%s\n%s" % [Updates.current, Updates.release_notes])
	return "\n\n".join(sections) if not sections.is_empty() else empty


## Markdown mínimo de las notas: títulos, viñetas y negrita (como el pie de release).
func _fill_notes(value: String) -> void:
	_notes.clear()
	var bold := RegEx.create_from_string("\\*\\*([^*]+)\\*\\*")
	for line: String in value.replace("\r\n", "\n").split("\n"):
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


## Las mismas licencias que mostraba el pie de release del launcher.
func _open_licenses() -> void:
	# Android no lleva las herramientas de escritorio: abre los avisos publicados.
	var directory := "" if Paths.android_platform() else BundledTools.prepare(true)
	OS.shell_open(directory if directory != "" else Updates.REPOSITORY + "/blob/main/THIRD_PARTY_NOTICES.md")
