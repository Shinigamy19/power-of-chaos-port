extends RefCounted
## Estilo de las ventanas del selector (reiniciar, Google Drive, actualizar, errores),
## con la paleta del juego elegido: fondo oscuro, marco del tema, titulo en acento y
## botones con borde. El launcher actualiza la paleta al cambiar la seleccion.

const GOLD := Color(1.0, 0.82, 0.3)
const GOLD_LIGHT := Color(1.0, 0.95, 0.7)
const OUTLINE := Color(0.35, 0.08, 0.02)
const BACKGROUND := Color(0.075, 0.05, 0.06)
const DANGER := Color(0.20, 0.035, 0.03)
const TITLE_HEIGHT := 46
const CLOSE_SVG := "<svg xmlns='http://www.w3.org/2000/svg' width='24' height='24' viewBox='0 0 24 24' fill='none' stroke='#%s' stroke-width='2.4' stroke-linecap='round'><line x1='18' y1='6' x2='6' y2='18'/><line x1='6' y1='6' x2='18' y2='18'/></svg>"

static var _theme: Theme
static var _theme_key := ""
## Dialogos registrados por apply(): el launcher los consulta para no recibir
## los toques que un dialogo deja pasar a sus controles (ver launcher_controls).
static var _dialogs: Array = []
## accent/edge/top del juego elegido; el launcher la actualiza al cambiar la seleccion.
static var palette := {}


## El launcher pasa el tema del juego seleccionado y todas las ventanas lo toman.
static func set_palette(colors: Dictionary) -> void:
	palette = colors


static func accent() -> Color:
	return palette.get("accent", GOLD_LIGHT)


static func edge() -> Color:
	return palette.get("edge", GOLD)


static func top() -> Color:
	return palette.get("top", BACKGROUND)


## Hay algun dialogo tematico visible (Info se crea al abrir: los caidos se podan).
static func any_visible() -> bool:
	var found := false
	var alive: Array = []
	for dialog in _dialogs:
		if is_instance_valid(dialog):
			alive.append(dialog)
			found = found or dialog.visible
	_dialogs = alive
	return found


## Aplica el tema a una ventana de dialogo. danger: el boton Aceptar destruye algo (rojo).
static func apply(dialog: AcceptDialog, danger := false) -> void:
	if not _dialogs.has(dialog):
		_dialogs.append(dialog)
	dialog.theme = theme()
	# La paleta cambia con el juego elegido: se refresca cada vez que la ventana se abre.
	if not dialog.about_to_popup.is_connected(_refresh_theme.bind(dialog)):
		dialog.about_to_popup.connect(_refresh_theme.bind(dialog))
	# Window no se cierra solo con la X: el pedido de cierre se atiende a mano (en Android
	# el toque puede llegar solo como close_requested).
	if not dialog.close_requested.is_connected(dialog.hide):
		dialog.close_requested.connect(dialog.hide)
	# La X del titulo no recibe touch en Android (godotengine/godot#108300): se atiende
	# el toque dentro de su region a mano.
	if not dialog.window_input.is_connected(_close_from_title):
		dialog.window_input.connect(_close_from_title.bind(dialog))
	# En Android el touch llega a la ventana embebida sin pasar por el adaptador de puntero
	# del launcher: se traduce a raton como en el importador de recursos.
	if Paths.android_platform() and not dialog.window_input.is_connected(_touch_window):
		dialog.window_input.connect(_touch_window.bind(dialog))
	# Sin fondo propio: las esquinas redondeadas del contenido dejan ver el marco, no negro.
	dialog.transparent_bg = true
	dialog.get_ok_button().focus_mode = Control.FOCUS_ALL
	# En Android el boton Aceptar puede recibir el toque sin que la ventana se cierre
	# sola (igual que la X): se cierra a mano, salvo que el dialogo pida seguir abierto.
	if not dialog.get_ok_button().pressed.is_connected(_close_on_ok.bind(dialog)):
		dialog.get_ok_button().pressed.connect(_close_on_ok.bind(dialog))
	if danger:
		for state in ["normal", "hover", "pressed"]:
			var style := _button(state)
			style.bg_color = DANGER.lightened(0.12) if state != "normal" else DANGER
			dialog.get_ok_button().add_theme_stylebox_override(state, style)


static func _refresh_theme(dialog: AcceptDialog) -> void:
	dialog.theme = theme()


## Cierra la ventana si el toque/clic cae en la region de la X del titulo. En Android la
## X dibujada no recibe el evento, pero la ventana si lo ve por window_input.
static func _close_from_title(event: InputEvent, dialog: AcceptDialog) -> void:
	if dialog == null or not dialog.visible:
		return
	var pressed: bool = (event is InputEventMouseButton and event.pressed) \
			or (event is InputEventScreenTouch and event.pressed)
	if not pressed:
		return
	var local := _window_local(dialog, event.position)
	if not _title_region(dialog).has_point(local):
		return
	# Bajo la barra de titulo el toque es del contenido: un boton no debe cerrar la
	# ventana (pulsar la flecha del desplegable de Comentarios la cerraba). Dentro de
	# la barra manda la X, aunque un control la pise (menu de Android).
	if local.y >= _title_height(dialog) and _over_button(dialog, local):
		return
	# El toque ya cumplio su funcion: no debe filtrarse al launcher de atras
	# (cae sobre las placas de la esquina o ENTRAR y las activa).
	dialog.set_input_as_handled()
	dialog.hide()


## Cierra la ventana al pulsar Aceptar salvo que el dialogo pida seguir abierto
## (hide_on_ok en false, como el de la actualizacion que muestra el progreso).
static func _close_on_ok(dialog: AcceptDialog) -> void:
	if dialog.dialog_hide_on_ok:
		dialog.hide()


## Alto de la barra de titulo segun el tema de la ventana.
static func _title_height(window: Window) -> float:
	return float(window.get_theme_constant("title_height")) if window.has_theme_constant("title_height") else 36.0


## Region de la X del titulo en coordenadas de la ventana. Margen generoso: la densidad
## cambia el tamano real de la X entre pantallas.
static func _title_region(dialog: Window) -> Rect2:
	var title_height := _title_height(dialog)
	return Rect2(Vector2(dialog.size.x - 72.0, 0.0), Vector2(72.0, maxf(title_height * 1.5, 48.0)))


## Posicion del evento en coordenadas locales de la ventana. window_input la entrega asi
## normalmente, pero segun el emisor puede venir en coordenadas de la raiz (con el
## desplazamiento de la ventana ya sumado) o de la pantalla fisica (con la escala del
## estirado): se prueban las tres y gana la que cae dentro de la ventana.
static func _window_local(window: Window, position: Vector2) -> Vector2:
	var area := Rect2(Vector2.ZERO, Vector2(window.size))
	if area.has_point(position):
		return position
	var window_screen := window.get_screen_transform()
	var root := window.get_tree().root if window.get_tree() != null else null
	var candidates := [window_screen.affine_inverse() * position]
	if root != null:
		candidates.push_front(window_screen.affine_inverse() * (root.get_screen_transform() * position))
	for candidate: Vector2 in candidates:
		if area.has_point(candidate):
			return candidate
	return position


## Botones visibles de la ventana (Aceptar/Cancelar y los propios, en el arbol).
## Los del dialogo son hijos internos: sin get_children(true) no aparecen.
static func _collect_buttons(node: Node, out: Array) -> void:
	for child in node.get_children(true):
		if child is Button and not out.has(child):
			out.append(child)
		_collect_buttons(child, out)


## El punto local de la ventana cae sobre algun boton visible. El rect del
## boton se convierte al mismo espacio local (en raiz, el stretch los separa).
static func _over_button(window: Window, local: Vector2) -> bool:
	var buttons: Array = []
	_collect_buttons(window, buttons)
	if window is AcceptDialog:
		for button in [(window as AcceptDialog).get_ok_button()]:
			if not buttons.has(button):
				buttons.append(button)
	if window is ConfirmationDialog:
		var cancel := (window as ConfirmationDialog).get_cancel_button()
		if not buttons.has(cancel):
			buttons.append(cancel)
	for button: Button in buttons:
		if not button.visible or button.disabled:
			continue
		var rect := button.get_global_rect()
		# Las esquinas pasan por el mismo normalizador que el toque: asi el
		# espacio comparado es el mismo reciba la posicion como venga.
		var a: Vector2 = _window_local(window, rect.position)
		var b: Vector2 = _window_local(window, rect.end)
		if Rect2(minf(a.x, b.x), minf(a.y, b.y), absf(b.x - a.x), absf(b.y - a.y)).has_point(local):
			return true
	return false


## Arrastre de scroll en curso por ventana: el toque sostenido fuera de un boton
## mueve el primer ScrollContainer bajo el dedo (el nativo no arrastra en la
## ventana embebida de Android; sin esto las barras visibles no se pueden usar).
static var _drag: Dictionary = {}
## Fuente que maneja el gesto de cada ventana: "touch" o "mouse" sintetico.
static var _gesture: Dictionary = {}


static func _collect_scrolls(node: Node, out: Array) -> void:
	for child in node.get_children(true):
		if child is ScrollContainer:
			out.append(child)
		_collect_scrolls(child, out)


## ScrollContainer visible mas chico que contiene el punto local, o null.
static func _scroll_under(window: Window, local: Vector2) -> ScrollContainer:
	var found: Array = []
	_collect_scrolls(window, found)
	var best: ScrollContainer = null
	var best_area := INF
	for scroll: ScrollContainer in found:
		if not scroll.visible:
			continue
		var rect := scroll.get_global_rect()
		var a: Vector2 = _window_local(window, rect.position)
		var b: Vector2 = _window_local(window, rect.end)
		var local_rect := Rect2(minf(a.x, b.x), minf(a.y, b.y), absf(b.x - a.x), absf(b.y - a.y))
		if local_rect.has_point(local) and local_rect.get_area() < best_area:
			best = scroll
			best_area = local_rect.get_area()
	return best


## Toque sobre un boton todavia sin decidir (tap o arrastre): si el dedo se
## mueve lo bastante, el gesto pasa a scroll del contenedor bajo el dedo; si
## se suelta sobre el boton, recien ahi se sintetiza el clic completo. Asi se
## puede scrollear empezando el arrastre sobre cualquier boton del panel
## (en Importar recursos casi toda la superficie son botones).
static var _pending_tap: Dictionary = {}
const TAP_DRAG_MIN := 12.0


## Sintetiza un clic de raton completo (movimiento, pulsacion y suelta) en el
## punto de la raiz, marcado para que la raiz consuma lo que sobre (si un
## dialogo se oculta a mitad de camino, la liberacion no pulsa lo de atras).
static func _synthesize_tap(root: Viewport, point: Vector2) -> void:
	var motion := InputEventMouseMotion.new()
	motion.position = point
	motion.global_position = point
	motion.set_meta("poc_synth", true)
	root.push_input.call_deferred(motion, true)
	for pressed in [true, false]:
		var click := InputEventMouseButton.new()
		click.position = point
		click.global_position = point
		click.button_index = MOUSE_BUTTON_LEFT
		click.button_mask = MOUSE_BUTTON_MASK_LEFT if pressed else 0
		click.pressed = pressed
		click.set_meta("poc_synth", true)
		root.push_input.call_deferred(click, true)


## Traduce el toque de Android sobre la ventana embebida: arrastra el scroll
## bajo el dedo (tambien si el gesto empezo sobre un boton) y sintetiza el
## clic solo cuando el gesto fue un tap sobre un boton. La X del titulo
## queda para _close_from_title y una ventana cerrada no recibe nada.
## Acepta el toque real y el raton sintetico que PlatformInput deriva de el
## (con emulacion del proyecto apagada, Android tambien llega asi): el mismo
## dedo puede llegar traducido dos veces y solo una fuente maneja el gesto.
static func _touch_window(event: InputEvent, window: Window) -> void:
	if window == null:
		return
	var kind := _pointer_kind(event)
	if kind == "":
		return
	var drag_id := window.get_instance_id()
	var owner := str(_gesture.get(drag_id, ""))
	# Un gesto que quedo a medias (la ventana se cerro sin liberar) no debe bloquear el nuevo.
	if owner != "" and not _drag.has(drag_id) and not _pending_tap.has(drag_id):
		_gesture.erase(drag_id)
		owner = ""
	if owner != "" and owner != kind:
		# El mismo dedo ya lo maneja la otra fuente: el clic duplicado del raton
		# se consume para que el boton no reciba pulsacion y liberacion sueltas.
		if kind == "mouse" and event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT:
			window.set_input_as_handled()
		return
	var pressed := _pointer_pressed(event, kind)
	var released := _pointer_released(event, kind)
	var dragging := _pointer_dragging(event, kind)
	var local := _window_local(window, event.position)
	if dragging:
		var entry: Dictionary = _drag.get(drag_id, {})
		if entry.is_empty():
			var cand: Dictionary = _pending_tap.get(drag_id, {})
			if cand.is_empty():
				return
			# Cualquier desplazamiento (vertical u horizontal) deja de ser tap: sin
			# esto un arrastre corto sintetiza el clic al soltar y abre algo sin
			# querer, que es lo que hace casi imposible scrollear en Importar mas
			# recursos.
			if local.distance_to(cand.get("pos", local)) <= TAP_DRAG_MIN:
				return
			var under: ScrollContainer = cand.get("scroll")
			entry = {"scroll": under, "y": cand.get("y", local.y),
					"start": under.scroll_vertical if is_instance_valid(under) else 0}
			_drag[drag_id] = entry
			_pending_tap.erase(drag_id)
		if not is_instance_valid(entry.get("scroll")):
			# Sin contenedor bajo el dedo el gesto se traga igual: no debe abrir nada.
			window.set_input_as_handled()
			return
		entry.scroll.scroll_vertical = entry.start + roundi(float(entry.y) - local.y)
		window.set_input_as_handled()
		return
	if not pressed and not released:
		return
	if not window.visible:
		return
	if _title_region(window).has_point(local):
		return
	var tree := window.get_tree()
	if tree == null:
		return
	var root := tree.root
	var point: Vector2 = root.get_screen_transform().affine_inverse() * (window.get_screen_transform() * local)
	if released and _drag.has(drag_id):
		_drag.erase(drag_id)
		_gesture.erase(drag_id)
		window.set_input_as_handled()
		return
	if released and _pending_tap.has(drag_id):
		_pending_tap.erase(drag_id)
		_gesture.erase(drag_id)
		window.set_input_as_handled()
		if _over_button(window, local):
			_synthesize_tap(root, point)
		return
	if not pressed:
		return
	if _over_button(window, local):
		# Todavia no se sabe si es tap o arrastre: se consume el original (si
		# pasa, pulsa lo del launcher detras al cerrarse) y se decide al soltar
		# o al arrastrar.
		window.set_input_as_handled()
		_gesture[drag_id] = kind
		_pending_tap[drag_id] = {"scroll": _scroll_under(window, local),
				"y": local.y, "pos": local}
		return
	var scroll := _scroll_under(window, local)
	if scroll != null:
		_gesture[drag_id] = kind
		_drag[drag_id] = {"scroll": scroll, "y": local.y, "start": scroll.scroll_vertical}
		window.set_input_as_handled()


## Fuente del puntero: "touch" real o "mouse" sintetico derivado del toque.
static func _pointer_kind(event: InputEvent) -> String:
	if event is InputEventScreenTouch or event is InputEventScreenDrag:
		return "touch"
	if event is InputEventMouse and bool(event.get_meta("platform_touch", false)):
		return "mouse"
	return ""


static func _pointer_pressed(event: InputEvent, kind: String) -> bool:
	if kind == "touch":
		return event is InputEventScreenTouch and event.index == 0 and event.pressed
	return event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT and event.pressed


static func _pointer_released(event: InputEvent, kind: String) -> bool:
	if kind == "touch":
		return event is InputEventScreenTouch and event.index == 0 and not event.pressed
	return event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT and not event.pressed


static func _pointer_dragging(event: InputEvent, kind: String) -> bool:
	if kind == "touch":
		return event is InputEventScreenDrag and event.index == 0
	return event is InputEventMouseMotion and (event.button_mask & MOUSE_BUTTON_MASK_LEFT) != 0


static func theme() -> Theme:
	# El idioma entra en la clave: al pasar a japones cambia la tipografia, no solo la paleta.
	var key := edge().to_html() + accent().to_html() + Assets.lang
	if _theme != null and _theme_key == key:
		return _theme
	_theme_key = key
	var gold := edge()
	var light := accent()
	var background := top().darkened(0.8)
	_theme = Theme.new()
	# Caras del original segun el idioma (MS Gothic en japones, Arial en occidente).
	_theme.default_font = NativeFont.letters(Assets.lang)
	_theme.default_font_size = 17
	# Marco de la ventana incrustada: el margen superior deja sitio a la barra de titulo.
	var border := StyleBoxFlat.new()
	border.bg_color = background
	border.border_color = gold.darkened(0.15)
	border.set_border_width_all(2)
	border.set_corner_radius_all(14)
	border.shadow_color = Color(0, 0, 0, 0.6)
	border.shadow_size = 18
	border.shadow_offset = Vector2(0, 6)
	border.expand_margin_left = 14
	border.expand_margin_right = 14
	border.expand_margin_bottom = 14
	border.expand_margin_top = TITLE_HEIGHT + 6
	border.anti_aliasing = true
	_theme.set_stylebox("embedded_border", "Window", border)
	_theme.set_stylebox("embedded_unfocused_border", "Window", border)
	_theme.set_constant("title_height", "Window", TITLE_HEIGHT)
	_theme.set_color("title_color", "Window", light)
	_theme.set_font_size("title_font_size", "Window", 21)
	_theme.set_constant("title_outline_size", "Window", 6)
	_theme.set_color("title_outline_modulate", "Window", OUTLINE)
	_theme.set_icon("close", "Window", _close_icon(gold))
	_theme.set_icon("close_pressed", "Window", _close_icon(light))
	_theme.set_constant("close_h_offset", "Window", 22)
	_theme.set_constant("close_v_offset", "Window", 32)
	# Contenido: filete del tema tenue, como el marco interior del panel de ajustes.
	var panel := StyleBoxFlat.new()
	panel.bg_color = background
	panel.border_color = Color(gold, 0.22)
	panel.set_border_width_all(1)
	panel.set_corner_radius_all(9)
	panel.set_content_margin_all(18)
	panel.content_margin_bottom = 14
	panel.anti_aliasing = true
	_theme.set_stylebox("panel", "AcceptDialog", panel)
	_theme.set_constant("buttons_separation", "AcceptDialog", 16)
	_theme.set_constant("buttons_min_width", "AcceptDialog", 128)
	var mobile := OS.has_feature("mobile") or Paths.cmdline_value("mobile-controls") == "true"
	_theme.set_constant("buttons_min_height", "AcceptDialog", 48 if mobile else 38)
	_theme.set_color("font_color", "Label", light)
	_theme.set_color("font_outline_color", "Label", Color(0, 0, 0, 0.7))
	_theme.set_constant("outline_size", "Label", 3)
	_theme.set_constant("line_spacing", "Label", 4)
	for state in ["normal", "hover", "pressed", "focus", "disabled"]:
		_theme.set_stylebox(state, "Button", _button(state))
	_theme.set_color("font_color", "Button", light)
	_theme.set_color("font_hover_color", "Button", Color.WHITE)
	_theme.set_color("font_pressed_color", "Button", Color.WHITE)
	_theme.set_color("font_focus_color", "Button", Color.WHITE)
	_theme.set_color("font_disabled_color", "Button", Color(light, 0.35))
	_theme.set_font_size("font_size", "Button", 16)
	# El detalle tecnico de los errores (TextEdit de solo lectura) con nuestra placa.
	var text := StyleBoxFlat.new()
	text.bg_color = Color(0.035, 0.025, 0.03, 0.9)
	text.border_color = Color(gold, 0.25)
	text.set_border_width_all(1)
	text.set_corner_radius_all(6)
	text.set_content_margin_all(10)
	for state in ["normal", "focus", "read_only"]:
		_theme.set_stylebox(state, "TextEdit", text)
	_theme.set_color("font_color", "TextEdit", light)
	_theme.set_color("font_readonly_color", "TextEdit", light)
	_theme.set_color("font_placeholder_color", "TextEdit", Color(light, 0.4))
	_theme.set_color("caret_color", "TextEdit", gold)
	_theme.set_color("selection_color", "TextEdit", Color(gold, 0.25))
	_theme.set_font_size("font_size", "TextEdit", 14)
	# Barras de desplazamiento visibles del tema, no las grises finas por defecto:
	# con AUTO en Android apenas se ven hasta arrastrar, asi que el agarre nace
	# grande y con contraste (el SHOW_ALWAYS va en cada ScrollContainer).
	for scroll in ["VScrollBar", "HScrollBar"]:
		_theme.set_constant("minimum_grabber_size", scroll, 64)
		var track := StyleBoxFlat.new()
		track.bg_color = Color(0.02, 0.015, 0.02, 0.85)
		track.border_color = Color(gold, 0.35)
		track.set_border_width_all(1)
		track.set_corner_radius_all(4)
		_theme.set_stylebox("scroll", scroll, track)
		var grabber := StyleBoxFlat.new()
		grabber.bg_color = Color(gold, 0.9)
		grabber.set_corner_radius_all(4)
		_theme.set_stylebox("grabber", scroll, grabber)
		var hot := StyleBoxFlat.new()
		hot.bg_color = gold
		hot.set_corner_radius_all(4)
		_theme.set_stylebox("grabber_highlight", scroll, hot)
		_theme.set_stylebox("grabber_pressed", scroll, hot)
	return _theme


static func _button(state: String) -> StyleBoxFlat:
	var gold := edge()
	var style := StyleBoxFlat.new()
	style.bg_color = Color(0.11, 0.075, 0.12, 0.96) if state in ["hover", "pressed"] else Color(0.035, 0.025, 0.03)
	style.border_color = Color(gold, 0.25) if state == "disabled" else (Color(gold, 0.35) if state == "normal" else gold)
	style.draw_center = state != "focus"
	style.set_border_width_all(2 if state == "focus" else 1)
	style.set_corner_radius_all(7)
	style.anti_aliasing = true
	style.content_margin_left = 16
	style.content_margin_right = 16
	style.content_margin_top = 7
	style.content_margin_bottom = 7
	return style


static func _close_icon(color: Color) -> ImageTexture:
	var image := Image.new()
	image.load_svg_from_string(CLOSE_SVG % color.to_html(false), 0.9)
	return ImageTexture.create_from_image(image)
