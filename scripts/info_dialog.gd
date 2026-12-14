extends AcceptDialog
## Panel Info del selector: a la izquierda los juegos (tutoriales y carpeta del pack por
## juego) y a la derecha el credito (aviso, perfil de GitHub, sitio de contacto y donaciones).

const GOLD := Color("#d4af37")
const GOLD_LIGHT := Color("#ffe9a8")
const BACKGROUND := Color(0.075, 0.05, 0.06)
const TEXT_ON_LIT := Color("#1a1004")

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

const LANGS := ["es", "en", "fr", "de", "it"]
const TABS := {
	"es": ["Juegos", "Creador"], "en": ["Games", "Creator"], "fr": ["Jeux", "Créateur"],
	"de": ["Spiele", "Ersteller"], "it": ["Giochi", "Autore"],
}
const ABOUT := {
	"es": "Proyecto no oficial hecho por fans, sin relación con Konami. No incluye archivos del juego y no se vende nada.",
	"en": "Unofficial fan project, not affiliated with or endorsed by Konami. It ships no game files and nothing is sold.",
	"fr": "Projet de fan non officiel, sans lien avec Konami. Aucun fichier du jeu n'est fourni et rien n'est vendu.",
	"de": "Inoffizielles Fanprojekt ohne Verbindung zu Konami. Es enthält keine Spieldateien und nichts wird verkauft.",
	"it": "Progetto amatoriale non ufficiale, senza legami con Konami. Non include file di gioco e nulla è in vendita.",
}
const DONATE_TEXT := {
	"es": "Si te gusta el port, podés apoyar su desarrollo.",
	"en": "If you enjoy the port you can support its development.",
	"fr": "Si le port te plaît, tu peux soutenir son développement.",
	"de": "Wenn dir der Port gefällt, kannst du seine Entwicklung unterstützen.",
	"it": "Se il port ti piace puoi sostenerne lo sviluppo.",
}
const LABELS := {
	"es": {"tutorials": "tutoriales", "no_pack": "sin pack", "files": "Los archivos van en:", "saves": "Partidas en:", "made_by": "Creado por", "github": "Perfil de GitHub", "donate": "Donar", "close": "Cerrar"},
	"en": {"tutorials": "tutorials", "no_pack": "no pack", "files": "Files go in:", "saves": "Saves in:", "made_by": "Made by", "github": "GitHub profile", "donate": "Donate", "close": "Close"},
	"fr": {"tutorials": "tutoriels", "no_pack": "sans pack", "files": "Les fichiers vont dans :", "saves": "Sauvegardes dans :", "made_by": "Créé par", "github": "Profil GitHub", "donate": "Faire un don", "close": "Fermer"},
	"de": {"tutorials": "Tutorials", "no_pack": "kein Pack", "files": "Dateien liegen in:", "saves": "Spielstände in:", "made_by": "Erstellt von", "github": "GitHub-Profil", "donate": "Spenden", "close": "Schließen"},
	"it": {"tutorials": "tutoriali", "no_pack": "senza pack", "files": "I file vanno in:", "saves": "Salvataggi in:", "made_by": "Creato da", "github": "Profilo GitHub", "donate": "Dona", "close": "Chiudi"},
}

var _frame := PanelContainer.new()
var _columns := HBoxContainer.new()
var _games := VBoxContainer.new()
var _creator := VBoxContainer.new()
var _lang := "en"
var _assets_root := ""
var _counts: Array = []
var _save_root := ""


func _ready() -> void:
	title = "Info"
	dialog_autowrap = true
	min_size = Vector2i(560, 0)
	_style_window()
	var scroll := ScrollContainer.new()
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	scroll.custom_minimum_size = Vector2(540, 330)
	add_child(scroll)
	scroll.add_child(_frame)
	_frame.add_child(_columns)
	_columns.add_theme_constant_override("separation", 16)
	# Juegos a la izquierda (con mas ancho por las rutas) y creador a la derecha.
	_games.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_games.size_flags_stretch_ratio = 1.15
	_creator.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	for column: VBoxContainer in [_games, _creator]:
		column.add_theme_constant_override("separation", 8)
	_columns.add_child(_games)
	_columns.add_child(VSeparator.new())
	_columns.add_child(_creator)
	about_to_popup.connect(_fill)


## La identidad del port: ventana oscura con marco dorado (el tema por defecto era gris).
func _style_window() -> void:
	theme = Theme.new()
	var border := StyleBoxFlat.new()
	border.bg_color = BACKGROUND
	border.border_color = GOLD.darkened(0.15)
	border.set_border_width_all(2)
	border.set_corner_radius_all(14)
	border.shadow_color = Color(0, 0, 0, 0.6)
	border.shadow_size = 18
	border.shadow_offset = Vector2(0, 6)
	border.expand_margin_left = 14
	border.expand_margin_right = 14
	border.expand_margin_bottom = 14
	border.expand_margin_top = 52
	theme.set_stylebox("embedded_border", "Window", border)
	theme.set_stylebox("embedded_unfocused_border", "Window", border)
	theme.set_constant("title_height", "Window", 46)
	theme.set_color("title_color", "Window", GOLD)
	theme.set_font_size("title_font_size", "Window", 21)
	theme.set_constant("title_outline_size", "Window", 6)
	theme.set_color("title_outline_modulate", "Window", Color(0.35, 0.08, 0.02))
	transparent_bg = true
	var panel := StyleBoxFlat.new()
	panel.bg_color = BACKGROUND
	panel.border_color = Color(GOLD, 0.22)
	panel.set_border_width_all(1)
	panel.set_corner_radius_all(9)
	panel.set_content_margin_all(18)
	theme.set_stylebox("panel", "AcceptDialog", panel)
	theme.set_constant("buttons_min_width", "AcceptDialog", 128)
	for state in ["normal", "hover", "pressed", "focus", "disabled"]:
		var style := StyleBoxFlat.new()
		style.bg_color = Color(0.11, 0.075, 0.12, 0.96) if state in ["hover", "pressed"] else Color(0.035, 0.025, 0.03)
		style.border_color = Color(GOLD, 0.25) if state == "disabled" else (GOLD if state != "normal" else Color(GOLD, 0.35))
		style.draw_center = state != "focus"
		style.set_border_width_all(2 if state == "focus" else 1)
		style.set_corner_radius_all(7)
		style.content_margin_left = 16
		style.content_margin_right = 16
		style.content_margin_top = 7
		style.content_margin_bottom = 7
		theme.set_stylebox(state, "Button", style)
	theme.set_color("font_color", "Button", GOLD_LIGHT)
	theme.set_color("font_hover_color", "Button", Color.WHITE)
	theme.set_font_size("font_size", "Button", 16)


## Abre el panel con el idioma del port, la carpeta de assets, los tutoriales por juego
## y, si se conoce, la carpeta de partidas.
func open(lang: String, assets_root: String, counts: Array, save_root := "") -> void:
	_lang = lang if TABS.has(lang) else "en"
	_assets_root = assets_root
	_counts = counts
	_save_root = save_root
	popup_centered(Vector2i(600, 460))


func _label(key: String) -> String:
	return str(LABELS[_lang][key])


func _fill() -> void:
	for column: VBoxContainer in [_games, _creator]:
		for child in column.get_children():
			column.remove_child(child)
			child.queue_free()
	_fill_games()
	_fill_creator()
	get_ok_button().text = _label("close")


func _fill_games() -> void:
	_title(_games, TABS[_lang][0])
	for index in _counts.size():
		var game: String = ["yugi", "kaiba", "joey"][index] if index < 3 else str(index)
		var count: int = int(_counts[index])
		var state := "%d %s" % [count, _label("tutorials")] if count > 0 else _label("no_pack")
		_heading(_games, "%s - %s" % [game.capitalize(), state])
		_text(_games, "%s %s" % [_label("files"), _assets_root.path_join(game)])
	if _save_root != "":
		_text(_games, "%s %s" % [_label("saves"), _save_root])


func _fill_creator() -> void:
	_title(_creator, TABS[_lang][1])
	_heading(_creator, "%s Shinigamy19" % _label("made_by"))
	_text(_creator, str(ABOUT[_lang]))
	_link(_creator, _label("github"), AUTHOR_URL)
	_link(_creator, "shinigamy19.tech", CONTACT_URL)
	_heading(_creator, _label("donate"))
	_text(_creator, str(DONATE_TEXT[_lang]))
	for channel in DONATE_CHANNELS:
		_link(_creator, channel[0], channel[1])


## Titulo de cada columna (Juegos / Creador).
func _title(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.add_theme_color_override("font_color", GOLD)
	label.add_theme_font_size_override("font_size", 21)
	box.add_child(label)


func _heading(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	label.add_theme_color_override("font_color", GOLD)
	label.add_theme_font_size_override("font_size", 15)
	box.add_child(label)


func _text(box: VBoxContainer, value: String) -> void:
	var label := Label.new()
	label.text = value
	label.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	label.add_theme_color_override("font_color", GOLD_LIGHT)
	label.add_theme_font_size_override("font_size", 14)
	box.add_child(label)


func _link(box: VBoxContainer, value: String, url: String) -> void:
	var link := LinkButton.new()
	link.text = value
	link.tooltip_text = url
	link.add_theme_color_override("font_color", GOLD_LIGHT)
	link.add_theme_color_override("font_hover_color", Color.WHITE)
	link.add_theme_font_size_override("font_size", 15)
	link.pressed.connect(func() -> void: OS.shell_open(url))
	box.add_child(link)
