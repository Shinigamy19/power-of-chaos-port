extends AcceptDialog
## Ventana de informacion del selector, con el contenido del panel Info de Android:
## pestana de juegos (coleccion, catalogo y carpeta del pack por juego) y pestana de
## credito (aviso, perfil de GitHub, sitio de contacto y donaciones).

const TEXT_ON_LIT := Color("#1a1004")
const DialogTheme = preload("res://scenes/launcher/dialog_theme.gd")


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
}
const ABOUT := {
	"s": "Proyecto no oficial hecho por fans, sin relación con Konami. No incluye archivos del juego y no se vende nada.",
	"e": "Unofficial fan project, not affiliated with or endorsed by Konami. It ships no game files and nothing is sold.",
	"g": "Inoffizielles Fanprojekt ohne Verbindung zu Konami. Es enthält keine Spieldateien und nichts wird verkauft.",
	"f": "Projet de fan non officiel, sans lien avec Konami. Aucun fichier du jeu n'est fourni et rien n'est vendu.",
	"i": "Progetto amatoriale non ufficiale, senza legami con Konami. Non include file di gioco e nulla è in vendita.",
	"j": "非公式のファンプロジェクトです。コナミとは関係ありません。ゲームファイルは含まれず、販売もされません。",
}
const DONATE_TEXT := {
	"s": "Si te gusta el port, podés apoyar su desarrollo.",
	"e": "If you enjoy the port you can support its development.",
	"g": "Wenn dir der Port gefällt, kannst du seine Entwicklung unterstützen.",
	"f": "Si le port te plaît, tu peux soutenir son développement.",
	"i": "Se il port ti piace puoi sostenerne lo sviluppo.",
	"j": "このポートが気に入ったら、開発を支援できます。",
}
const LABELS := {
	"s": {"collection": "Colección", "cards": "cartas", "no_pack": "sin pack", "files": "Los archivos van en:", "made_by": "Creado por", "github": "Perfil de GitHub", "donate": "Donar", "close": "Cerrar", "version": "Versión", "updates": "Actualizaciones desde GitHub", "licenses": "Licencias"},
	"e": {"collection": "Collection", "cards": "cards", "no_pack": "no pack", "files": "Files go in:", "made_by": "Made by", "github": "GitHub profile", "donate": "Donate", "close": "Close", "version": "Version", "updates": "Updates from GitHub", "licenses": "Licenses"},
	"g": {"collection": "Sammlung", "cards": "Karten", "no_pack": "kein Pack", "files": "Dateien liegen in:", "made_by": "Erstellt von", "github": "GitHub-Profil", "donate": "Spenden", "close": "Schließen", "version": "Version", "updates": "Updates von GitHub", "licenses": "Lizenzen"},
	"f": {"collection": "Collection", "cards": "cartes", "no_pack": "sans pack", "files": "Les fichiers vont dans :", "made_by": "Créé par", "github": "Profil GitHub", "donate": "Faire un don", "close": "Fermer", "version": "Version", "updates": "Mises à jour depuis GitHub", "licenses": "Licences"},
	"i": {"collection": "Collezione", "cards": "carte", "no_pack": "senza pack", "files": "I file vanno in:", "made_by": "Creato da", "github": "Profilo GitHub", "donate": "Dona", "close": "Chiudi", "version": "Versione", "updates": "Aggiornamenti da GitHub", "licenses": "Licenze"},
	"j": {"collection": "コレクション", "cards": "枚", "no_pack": "パックなし", "files": "ファイルの場所:", "made_by": "制作:", "github": "GitHub プロフィール", "donate": "支援", "close": "閉じる", "version": "バージョン", "updates": "GitHub からの更新", "licenses": "ライセンス"},
}

var _tabs := TabContainer.new()


func _ready() -> void:
	title = "Info"
	dialog_autowrap = true
	min_size = Vector2i(320, 0)
	# La ventana se adapta a la pantalla real (responsive): nunca mas ancha que ella.
	var screen := get_tree().root.get_visible_rect().size
	max_size = Vector2i(screen)
	DialogTheme.apply(self)
	_style_tabs()
	# El contenido va en un ScrollContainer acotado: las etiquetas con autowrap
	# reportan su altura mínima a 1 carácter de ancho y sin esto la ventana crece
	# a miles de píxeles.
	var scroll := ScrollContainer.new()
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	scroll.custom_minimum_size = Vector2(minf(540.0, screen.x - 160.0), minf(screen.y - 220.0, 420.0))
	add_child(scroll)
	scroll.add_child(_tabs)
	about_to_popup.connect(_fill)
	_fill()


## Pestañas estilo placa: la elegida dorada con texto oscuro y las demás oscuras.
func _style_tabs() -> void:
	_tabs.add_theme_stylebox_override("tab_selected", _tab_style(true))
	_tabs.add_theme_stylebox_override("tab_hovered", _tab_style(true))
	_tabs.add_theme_stylebox_override("tab_unselected", _tab_style(false))
	_tabs.add_theme_stylebox_override("tab_disabled", _tab_style(false))
	var content := StyleBoxFlat.new()
	content.bg_color = Color(0.035, 0.025, 0.02, 0.85)
	content.border_color = Color(_edge(), 0.22)
	content.set_border_width_all(1)
	content.set_corner_radius_all(8)
	content.set_content_margin_all(16)
	_tabs.add_theme_stylebox_override("panel", content)
	_tabs.add_theme_color_override("font_selected_color", TEXT_ON_LIT)
	_tabs.add_theme_color_override("font_unselected_color", _accent())
	_tabs.add_theme_color_override("font_hovered_color", TEXT_ON_LIT)
	_tabs.add_theme_font_size_override("font_size", 17)


func _tab_style(lit: bool) -> StyleBoxFlat:
	var style := StyleBoxFlat.new()
	style.bg_color = _edge() if lit else Color(0.05, 0.035, 0.03, 0.9)
	style.border_color = _edge() if lit else Color(_edge(), 0.4)
	style.set_border_width_all(1)
	style.set_corner_radius_all(6)
	style.content_margin_left = 18
	style.content_margin_right = 18
	style.content_margin_top = 6
	style.content_margin_bottom = 6
	return style


func _lang() -> String:
	return Assets.lang if TABS.has(Assets.lang) else "e"


func _label(key: String) -> String:
	return str(LABELS[_lang()][key])


## Se reconstruye al abrir: la coleccion y el pack cambian con el uso.
func _fill() -> void:
	_style_tabs()  # la paleta cambia con el juego elegido
	for child in _tabs.get_children():
		_tabs.remove_child(child)
		child.queue_free()
	_tabs.add_child(_games_tab())
	_tabs.add_child(_creator_tab())
	for index in _tabs.get_tab_count():
		_tabs.set_tab_title(index, TABS[_lang()][index])
	get_ok_button().text = _label("close")


func _games_tab() -> Control:
	var box := VBoxContainer.new()
	box.name = "Games"
	box.add_theme_constant_override("separation", 10)
	var collection: Dictionary = SaveData.data.get("collection", {})
	var owned := 0
	for key in collection:
		owned += int(collection[key])
	_heading(box, "%s: %d %s" % [_label("collection"), owned, _label("cards")])
	for game in Game.GAMES:
		if Paths.has_game(game):
			var pool := CardDB.obtainable_in(game).size()
			_heading(box, "%s - %d %s" % [Game.TITLES[game], pool, _label("cards")])
			_path(box, "%s %s" % [_label("files"), ProjectSettings.globalize_path(Paths.data_dir.path_join(game))])
		else:
			_heading(box, "%s - %s" % [Game.TITLES[game], _label("no_pack")])
	return _tab_margin(box)


func _creator_tab() -> Control:
	var box := VBoxContainer.new()
	box.name = "Creator"
	box.add_theme_constant_override("separation", 8)
	_heading(box, "%s Shinigamy19" % _label("made_by"))
	_text(box, str(ABOUT[_lang()]))
	_heading(box, "%s %s" % [_label("version"), Updates.current])
	_link(box, _label("updates"), Updates.REPOSITORY + "/releases")
	_action_link(box, _label("licenses"), _open_licenses)
	_link(box, _label("github"), AUTHOR_URL)
	_link(box, "shinigamy19.tech", CONTACT_URL)
	_heading(box, _label("donate"))
	_text(box, str(DONATE_TEXT[_lang()]))
	for channel in DONATE_CHANNELS:
		_link(box, channel[0], channel[1])
	return _tab_margin(box)


## Margen interno de cada pestaña: separa el contenido del marco del panel.
func _tab_margin(box: Control) -> MarginContainer:
	var margin := MarginContainer.new()
	for side in ["left", "right", "top", "bottom"]:
		margin.add_theme_constant_override("margin_" + side, 10)
	margin.add_child(box)
	return margin


func _heading(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.add_theme_color_override("font_color", _accent())
	label.add_theme_font_size_override("font_size", 17)
	box.add_child(label)


func _text(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	label.add_theme_color_override("font_color", _accent())
	label.add_theme_font_size_override("font_size", 14)
	box.add_child(label)


## Ruta en una linea con puntos suspensivos; la completa queda en el tooltip.
func _path(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.tooltip_text = value
	label.clip_text = true
	label.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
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


func _action_link(box: VBoxContainer, value: String, action: Callable) -> void:
	var link := LinkButton.new()
	link.text = value
	link.add_theme_color_override("font_color", _accent())
	link.add_theme_color_override("font_hover_color", Color.WHITE)
	link.add_theme_font_size_override("font_size", 15)
	link.pressed.connect(action)
	box.add_child(link)


## Las mismas licencias que mostraba el pie de release del launcher.
func _open_licenses() -> void:
	# Android no lleva las herramientas de escritorio: abre los avisos publicados.
	var directory := "" if Paths.android_platform() else BundledTools.prepare(true)
	OS.shell_open(directory if directory != "" else Updates.REPOSITORY + "/blob/main/THIRD_PARTY_NOTICES.md")
