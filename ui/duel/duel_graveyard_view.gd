extends Node2D
## Visor del cementerio en cualquier momento del duelo (propio o del rival):
## panel sobre el tablero atenuado, sin detener al motor. Tocar una pila de
## cementerio (loc 0xe) lo abre desde replay_viewer; se cierra tocando fuera,
## la X, clic derecho o cancelar. Arrastrar scrollea; tocar una carta muestra
## su detalle en el panel del tablero (el mismo _set_preview de la lista
## de seleccion). El contenido se relee de la memoria cada fotograma, asi
## que sigue los cambios mientras el rival sigue jugando detras.

const PANEL := Rect2(168, 78, 464, 444)
const CARD := Vector2(50, 72)
const COLS := 5
const STEP := Vector2(64, 84)
const GRID_TOP := 48.0
const BAR_W := 12.0

var scene: Node
var duel: Duel
var game := "yugi"
var p := 0

var _cards: Array[int] = []            # ids, la mas reciente primero
var _texs: Array[Texture2D] = []
var _offset := 0.0
var _font: Font
var _panel_style: StyleBoxFlat
var _track_style: StyleBoxFlat
var _grab_style: StyleBoxFlat

var _dragging := false
var _drag_y := 0.0
var _drag_off := 0.0
var _press_pos := Vector2.ZERO
var _press_moved := false
var _pointer := Vector2(-100, -100)


func setup(scene_node: Node, the_duel: Duel, game_id: String, player: int) -> void:
	scene = scene_node
	duel = the_duel
	game = game_id
	p = player
	z_index = 60
	_font = NativeFont.letters(Assets.lang)
	_panel_style = StyleBoxFlat.new()
	_panel_style.bg_color = Color(0.05, 0.04, 0.02, 0.96)
	_panel_style.border_color = Color(1.0, 0.82, 0.3, 0.9)
	_panel_style.set_border_width_all(2)
	_panel_style.set_corner_radius_all(10)
	_track_style = StyleBoxFlat.new()
	_track_style.bg_color = Color(0.02, 0.015, 0.02, 0.85)
	_track_style.border_color = Color(1.0, 0.82, 0.3, 0.35)
	_track_style.set_border_width_all(1)
	_track_style.set_corner_radius_all(5)
	_grab_style = StyleBoxFlat.new()
	_grab_style.bg_color = Color(1.0, 0.82, 0.3, 0.9)
	_grab_style.set_corner_radius_all(5)
	_refresh_cards(true)
	queue_redraw()


func _grid_rect() -> Rect2:
	return Rect2(PANEL.position + Vector2(18, GRID_TOP), Vector2(PANEL.size.x - 36 - 18, PANEL.size.y - GRID_TOP - 14))


func _content_h() -> float:
	if _cards.is_empty():
		return 0.0
	var rows := int(ceil(float(_cards.size()) / COLS))
	return rows * STEP.y - (STEP.y - CARD.y)


func _max_off() -> float:
	return maxf(0.0, _content_h() - _grid_rect().size.y)


func _refresh_cards(force := false) -> void:
	if duel == null or duel.m == null:
		return
	var ids := DuelCardTable.pile_cards(duel, p, DuelMem.LOC_GRAVE)
	ids.reverse()  # la cima (mas reciente) primero
	if not force and ids == _cards:
		return
	_cards = ids
	_texs.clear()
	for id in _cards:
		_texs.append(CardDB.card_texture(id, true))
	_offset = clampf(_offset, 0.0, _max_off())


func _process(_delta: float) -> void:
	if duel == null or not is_instance_valid(duel):
		_close()
		return
	_refresh_cards()
	queue_redraw()


func _close() -> void:
	if scene != null and is_instance_valid(scene):
		scene.set("_grave_view", null)
	queue_free()


func _card_at(point: Vector2) -> int:
	var grid := _grid_rect()
	if not grid.has_point(point):
		return -1
	var rel := point - grid.position + Vector2(0, _offset)
	var col := int(rel.x / STEP.x)
	var row := int(rel.y / STEP.y)
	if col < 0 or col >= COLS or row < 0:
		return -1
	var index := row * COLS + col
	if index < 0 or index >= _cards.size():
		return -1
	var origin := grid.position + Vector2(col * STEP.x, row * STEP.y - _offset)
	if not Rect2(origin, CARD).has_point(point):
		return -1
	return index


func _preview(index: int) -> void:
	if index >= 0 and scene != null and is_instance_valid(scene) and scene.has_method("_set_preview"):
		scene._set_preview(_cards[index])


func _input(event: InputEvent) -> void:
	if event is InputEventMouseButton:
		var mb := event as InputEventMouseButton
		_pointer = mb.position
		if mb.button_index == MOUSE_BUTTON_WHEEL_DOWN and mb.pressed:
			_offset = clampf(_offset + 60.0, 0.0, _max_off())
		elif mb.button_index == MOUSE_BUTTON_WHEEL_UP and mb.pressed:
			_offset = clampf(_offset - 60.0, 0.0, _max_off())
		elif mb.button_index == MOUSE_BUTTON_RIGHT and mb.pressed:
			_close()
			get_viewport().set_input_as_handled()
			return
		elif mb.button_index == MOUSE_BUTTON_LEFT:
			if mb.pressed:
				_press(mb.position)
			else:
				_release(mb.position)
		get_viewport().set_input_as_handled()
	elif event is InputEventScreenTouch:
		var touch := event as InputEventScreenTouch
		if touch.index != 0:
			return
		_pointer = touch.position
		if touch.pressed:
			_press(touch.position)
		else:
			_release(touch.position)
		get_viewport().set_input_as_handled()
	elif event is InputEventScreenDrag:
		var drag := event as InputEventScreenDrag
		if drag.index != 0:
			return
		_pointer = drag.position
		_drag_to(drag.position)
		get_viewport().set_input_as_handled()
	elif event is InputEventMouseMotion:
		var motion := event as InputEventMouseMotion
		_pointer = motion.position
		if _dragging and (motion.button_mask & MOUSE_BUTTON_MASK_LEFT) != 0:
			_drag_to(motion.position)
		else:
			_preview(_card_at(motion.position))
	elif event is InputEventKey and event.pressed and event.is_action_pressed("ui_cancel"):
		_close()
		get_viewport().set_input_as_handled()


func _press(point: Vector2) -> void:
	_press_pos = point
	_press_moved = false
	var x_rect := Rect2(PANEL.position + Vector2(PANEL.size.x - 34, 8), Vector2(26, 26))
	if x_rect.has_point(point) or not PANEL.has_point(point):
		_close()
		return
	_dragging = true
	_drag_y = point.y
	_drag_off = _offset


func _drag_to(point: Vector2) -> void:
	if not _dragging:
		return
	var dy := point.y - _drag_y
	if absf(dy) > 6.0:
		_press_moved = true
	_offset = clampf(_drag_off - dy, 0.0, _max_off())


func _release(point: Vector2) -> void:
	var was_dragging := _dragging
	_dragging = false
	if was_dragging and not _press_moved and PANEL.has_point(point):
		_preview(_card_at(point))


func _draw() -> void:
	# Tablero de fondo, atenuado: el duelo sigue visible detras del panel.
	draw_rect(Rect2(Vector2.ZERO, Vector2(800, 600)), Color(0, 0, 0, 0.45))
	draw_style_box(_panel_style, PANEL)
	var title := "%s · %d" % [Assets.pick("Tu cementerio", "Your graveyard", "あなたの墓地") if p == 0 else Assets.pick("Cementerio rival", "Rival graveyard", "相手の墓地"), _cards.size()]
	var ascent := _font.get_ascent(17) if _font != null else 17.0
	if _font != null:
		draw_string(_font, PANEL.position + Vector2(16, 14 + ascent), title,
				HORIZONTAL_ALIGNMENT_LEFT, -1, 17, Color(1.0, 0.95, 0.7))
	# X de cierre.
	var xc := PANEL.position + Vector2(PANEL.size.x - 21, 21)
	for dir: Vector2 in [Vector2(1, 1), Vector2(1, -1)]:
		draw_line(xc - dir * 6.0, xc + dir * 6.0, Color(1.0, 0.82, 0.3), 2.0, true)
	var grid := _grid_rect()
	var view := grid
	for index in _cards.size():
		var tex := _texs[index] if index < _texs.size() else null
		if tex == null:
			continue
		var col := index % COLS
		var row := index / COLS
		var origin := grid.position + Vector2(col * STEP.x, row * STEP.y - _offset)
		var dest := Rect2(origin, CARD)
		var shown := dest.intersection(view)
		if shown.size.x <= 0 or shown.size.y <= 0:
			continue
		var src := Rect2((shown.position - dest.position) * (Vector2(tex.get_size()) / CARD), shown.size * (Vector2(tex.get_size()) / CARD))
		draw_texture_rect_region(tex, src, shown)
	_draw_bar(grid)


func _draw_bar(grid: Rect2) -> void:
	var track := Rect2(PANEL.end.x - 18 - BAR_W, grid.position.y, BAR_W, grid.size.y)
	draw_style_box(_track_style, track)
	var content := _content_h()
	if content <= grid.size.y:
		draw_style_box(_grab_style, track)
		return
	var grab_h := maxf(28.0, grid.size.y * grid.size.y / content)
	var grab_y := grid.position.y + (_offset / _max_off()) * (grid.size.y - grab_h)
	draw_style_box(_grab_style, Rect2(track.position.x, grab_y, BAR_W, grab_h))
