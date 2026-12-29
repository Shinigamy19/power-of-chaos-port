extends AcceptDialog
## Ventana de anuncios del hub: muestra un anuncio por vez con su texto ya localizado.
## El launcher la crea, y al cerrarla persiste el id descartado y abre el siguiente.

signal dismissed(id: String)

const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")

var _item: Dictionary = {}
var _title := Label.new()
var _body := RichTextLabel.new()
var _link_regex := RegEx.new()


func _ready() -> void:
	title = _t("Anuncio", "Announcement", "Ankündigung", "Annonce", "Annuncio", "お知らせ", "Anúncio")
	dialog_autowrap = true
	min_size = Vector2i(360, 0)
	max_size = Vector2i(get_tree().root.get_visible_rect().size)
	DialogTheme.apply(self)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 10)
	add_child(box)
	_title.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_title.add_theme_font_size_override("font_size", 20)
	_title.add_theme_color_override("font_color", DialogTheme.accent())
	box.add_child(_title)
	_body.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_body.fit_content = true
	_body.bbcode_enabled = false
	_link_regex.compile("https?://\\S+|www\\.\\S+")
	_body.meta_clicked.connect(_on_link_clicked)
	box.add_child(_body)
	confirmed.connect(_dismiss)
	close_requested.connect(_dismiss)


## Muestra el anuncio (title/body ya resueltos) y rotula el botón si quedan más en cola.
func show_announcement(item: Dictionary, has_next := false) -> void:
	_item = item
	_title.text = str(item.get("title", ""))
	var body := str(item.get("body", ""))
	_render_body(body)
	_body.visible = not body.is_empty()
	get_ok_button().text = _t("Siguiente", "Next", "Weiter", "Suivant", "Avanti", "次へ", "Próximo") if has_next \
			else _t("Aceptar", "OK", "OK", "OK", "OK", "OK", "OK")
	popup_centered()


## Abre el link clickeado en el navegador del sistema.
func _on_link_clicked(meta: Variant) -> void:
	OS.shell_open(str(meta))


## Dibuja el cuerpo con los URLs como metadatos clickeables. Se usa la API
## programática (sin BBCode) para que el texto plano nunca se interprete como tag.
func _render_body(body: String) -> void:
	_body.clear()
	var position := 0
	for m in _link_regex.search_all(body):
		var start := m.get_start()
		if start > position:
			_body.add_text(body.substr(position, start - position))
		var raw := m.get_string()
		var url := raw
		while not url.is_empty() and ".,;:!?)]}".contains(url.right(1)):
			url = url.left(url.length() - 1)
		var href := "https://" + url if url.begins_with("www.") else url
		_body.push_meta(href)
		_body.add_text(url)
		_body.pop()
		if raw.length() > url.length():
			_body.add_text(raw.substr(url.length()))
		position = m.get_end()
	if position < body.length():
		_body.add_text(body.substr(position))


## Cerrar (OK o X) descarta el anuncio una sola vez y libera la ventana siguiente.
func _dismiss() -> void:
	if _item.is_empty():
		return
	var id := str(_item.get("id", ""))
	_item = {}
	hide()
	dismissed.emit(id)


func _t(es: String, en: String, de := "", fr := "", it := "", ja := "", pt := "") -> String:
	match Assets.lang:
		"s": return es
		"g": return de if de != "" else en
		"f": return fr if fr != "" else en
		"i": return it if it != "" else en
		"j": return ja if ja != "" else en
		"p": return pt if pt != "" else en
	return en
