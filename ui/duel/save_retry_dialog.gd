extends PocDialog
## Aviso de guardado fallido: explica el error y ofrece reintentar la escritura o descartar.
## `closed` (heredada de PocDialog) llega con "retry" o "discard" segun el boton elegido.

const DialogTheme := preload("res://ui/launcher/dialog_theme.gd")
const WIDTH := 360
const HEIGHT := 150
const BUTTON_SIZE := Vector2(120, 26)

var _labels := PackedStringArray()


func _init() -> void:
	super(_panel())
	cancel_id = "discard"
	text_rect = Rect2(24, 22, WIDTH - 48, 70)
	text_color = DialogTheme.accent()
	lines = PackedStringArray(Assets.pick(
			"No se pudo guardar la partida.\nComprueba el espacio libre y los\npermisos de escritura.",
			"Could not save your game.\nCheck free space and write\npermissions.",
			"セーブできませんでした。\n空き容量と書き込み権限を\n確認してください。").split("\n"))
	_labels = PackedStringArray([
			Assets.pick("Reintentar", "Retry", "再試行"),
			Assets.pick("Descartar", "Discard", "破棄")])
	for i in _labels.size():
		add_button(["retry", "discard"][i],
				Vector2(24 + i * (WIDTH - 48 - BUTTON_SIZE.x), HEIGHT - 46), null, null)


## Placa del aviso con los colores del tema, sin depender de los datos instalados.
static func _panel() -> Texture2D:
	var size := Vector2i(WIDTH, HEIGHT)
	var image := Image.create(size.x, size.y, false, Image.FORMAT_RGBA8)
	image.fill(DialogTheme.top().darkened(0.8))
	var border := DialogTheme.edge().darkened(0.15)
	image.fill_rect(Rect2i(0, 0, size.x, 2), border)
	image.fill_rect(Rect2i(0, size.y - 2, size.x, 2), border)
	image.fill_rect(Rect2i(0, 0, 2, size.y), border)
	image.fill_rect(Rect2i(size.x - 2, 0, 2, size.y), border)
	return ImageTexture.create_from_image(image)


## Los botones no traen textura on/push: el area pulsable es la del StyleBox dibujado.
func _hit(screen_pos: Vector2) -> int:
	var local := screen_pos - position
	for i in buttons.size():
		if Rect2(buttons[i]["pos"], BUTTON_SIZE).has_point(local):
			return i
	return -1


func _draw() -> void:
	super._draw()
	for i in buttons.size():
		var hot := i == _pressed or i == _hover or (_hover == -1 and i == _selected)
		var rect := Rect2(buttons[i]["pos"], BUTTON_SIZE)
		draw_style_box(DialogTheme._button("hover" if hot else "normal"), rect)
		draw_string(_font, rect.position + Vector2(0, 17), _labels[i],
				HORIZONTAL_ALIGNMENT_CENTER, rect.size.x, 12, DialogTheme.accent())
