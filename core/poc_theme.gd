extends RefCounted
## Identidad visual del port (oscuro/dorado) aplicada a los controles del árbol.
## Se usa desde las pantallas del reference que adaptamos: tutorial e importación.

const GOLD := Color("#d4af37")
const INK := Color("#241700")
const DIM := Color("#8a7a45")

static func plate(lit := false, enabled := true) -> StyleBoxFlat:
	var sb := StyleBoxFlat.new()
	if lit:
		sb.bg_color = GOLD
	elif enabled:
		sb.bg_color = Color(0.07, 0.045, 0.02, 0.85)
	else:
		sb.bg_color = Color(0.12, 0.1, 0.06, 0.7)
	sb.border_color = GOLD if enabled else DIM
	sb.set_border_width_all(2)
	sb.set_corner_radius_all(4)
	sb.content_margin_left = 10
	sb.content_margin_right = 10
	sb.content_margin_top = 4
	sb.content_margin_bottom = 4
	return sb

static func _style_button(b: Button) -> void:
	b.add_theme_stylebox_override("normal", plate(false))
	b.add_theme_stylebox_override("hover", plate(true))
	b.add_theme_stylebox_override("pressed", plate(true))
	b.add_theme_stylebox_override("disabled", plate(false, false))
	b.add_theme_color_override("font_color", GOLD)
	b.add_theme_color_override("font_hover_color", INK)
	b.add_theme_color_override("font_pressed_color", INK)
	b.add_theme_color_override("font_disabled_color", DIM)

static func _style_line_edit(e: LineEdit) -> void:
	var sb := plate(false)
	e.add_theme_stylebox_override("normal", sb)
	e.add_theme_stylebox_override("focus", plate(true))
	e.add_theme_color_override("font_color", GOLD)
	e.add_theme_color_override("font_placeholder_color", DIM)
	e.add_theme_color_override("caret_color", GOLD)

static func _style_rich_text(t: RichTextLabel) -> void:
	var sb := plate(false)
	sb.bg_color = Color(0.05, 0.03, 0.01, 0.8)
	t.add_theme_stylebox_override("normal", sb)
	t.add_theme_color_override("default_color", Color(1, 1, 1))
	t.add_theme_color_override("font_shadow_color", Color(0, 0, 0, 0.6))

## Aplica el estilo a todos los controles del subárbol (no destructivo: solo overrides).
static func apply(root: Node) -> void:
	for child in root.get_children():
		if child is Button:
			_style_button(child)
		elif child is LineEdit:
			_style_line_edit(child)
		elif child is RichTextLabel:
			_style_rich_text(child)
		apply(child)
