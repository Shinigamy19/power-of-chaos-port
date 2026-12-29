extends AcceptDialog
## Ventana de anuncios del hub: muestra un anuncio por vez con su texto ya localizado.
## El launcher la crea, y al cerrarla persiste el id descartado y abre el siguiente.

signal dismissed(id: String)

const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")

var _item: Dictionary = {}
var _title := Label.new()
var _body := Label.new()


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
	box.add_child(_body)
	confirmed.connect(_dismiss)
	close_requested.connect(_dismiss)


## Muestra el anuncio (title/body ya resueltos) y rotula el botón si quedan más en cola.
func show_announcement(item: Dictionary, has_next := false) -> void:
	_item = item
	_title.text = str(item.get("title", ""))
	_body.text = str(item.get("body", ""))
	_body.visible = not _body.text.is_empty()
	get_ok_button().text = _t("Siguiente", "Next", "Weiter", "Suivant", "Avanti", "次へ", "Próximo") if has_next \
			else _t("Aceptar", "OK", "OK", "OK", "OK", "OK", "OK")
	popup_centered()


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
