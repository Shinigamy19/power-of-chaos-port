extends Node
## D28: adaptador portable. Emite la entrada de raton/teclado de las escenas;
## no modifica comandos, memoria ni reglas del motor.
const DEADZONE := 0.2
const CURSOR_SPEED := 480.0
## Ventana en ms para descartar la flecha cruda que Android manda junto al D-pad.
const DPAD_DEDUP_MS := 80
const NativeInput := preload("res://core/duel_input.gd")
const DPAD_KEYS := {JOY_BUTTON_DPAD_UP: KEY_UP, JOY_BUTTON_DPAD_DOWN: KEY_DOWN,
	JOY_BUTTON_DPAD_LEFT: KEY_LEFT, JOY_BUTTON_DPAD_RIGHT: KEY_RIGHT}
## Layout estilo Xbox: B/Start vuelven, X cambia la acción de carta. A confirma (o hace
## clic si se usó el cursor analógico) e Y es el clic derecho / menú de fase.
const BUTTON_KEYS := {JOY_BUTTON_B: KEY_ESCAPE, JOY_BUTTON_X: KEY_TAB, JOY_BUTTON_START: KEY_ESCAPE}

class Pointer:
	extends Node2D
	## Cruz estilo D-pad de Game Boy: brazos oscuros con brillo arriba y pivote central.
	func _draw() -> void:
		var arm := 12.0
		var half := 8.0
		var dark := Color(0.13, 0.13, 0.16, 0.82)
		var edge := Color(0.0, 0.0, 0.0, 0.55)
		var light := Color(1, 1, 1, 0.22)
		draw_rect(Rect2(-arm, -half, arm * 2, half * 2), dark)
		draw_rect(Rect2(-half, -arm, half * 2, arm * 2), dark)
		draw_rect(Rect2(-arm, -half, arm * 2, 1.6), light)
		draw_rect(Rect2(-half, -arm, half * 2, 1.6), light)
		draw_rect(Rect2(-arm, half - 1.0, arm * 2, 1.0), edge)
		draw_rect(Rect2(-half, arm - 1.0, half * 2, 1.0), edge)
		draw_circle(Vector2.ZERO, 3.4, Color(0.08, 0.08, 0.10, 0.9))
		draw_circle(Vector2.ZERO, 2.1, Color(0.42, 0.42, 0.48, 0.95))

var cursor := Vector2(400, 300)
var _axis := Vector2.ZERO
var _buttons := 0
var _primary_touch := -1
var _secondary_touch := -1
var _pointer := Pointer.new()
var _layer := CanvasLayer.new()
var _controller := -1
var _keys := {}
var _dispatching_touch := false
var _android_back_queued := false
## El cursor analógico se usó desde el último botón: A hace clic en vez de confirmar.
var _using_cursor := false
var _a_uses_mouse := false
## Última pulsación del D-pad por flecha: Android puede mandar la misma flecha dos veces.
var _dpad_key_times := {}


func mouse_pressed(button: MouseButton) -> bool:
	return bool(_buttons & (1 << (button - 1))) or Input.is_mouse_button_pressed(button)


func key_pressed(code: Key) -> bool:
	return _keys.has(code) or Input.is_key_pressed(code)


func _ready() -> void:
	if Paths.android_platform():
		get_tree().quit_on_go_back = false
	_layer.layer = 100
	add_child(_layer)
	_layer.add_child(_pointer)
	_pointer.hide()
	Input.joy_connection_changed.connect(_joy_connection_changed)


func _joy_connection_changed(device: int, connected: bool) -> void:
	if not connected and device == _controller:
		_axis = Vector2.ZERO
		_using_cursor = false
		_a_uses_mouse = false
		_dpad_key_times.clear()
		for button in [MOUSE_BUTTON_LEFT, MOUSE_BUTTON_RIGHT]:
			if _buttons & (1 << (button - 1)):
				_mouse_button(button, false)
		for key in _keys.keys():
			var event := InputEventKey.new()
			event.keycode = key
			event.pressed = false
			_dispatch(event)
		_keys.clear()
		_pointer.hide()
		_controller = -1


func _notification(what: int) -> void:
	if what == NOTIFICATION_WM_GO_BACK_REQUEST and Paths.android_platform() and not _android_back_queued:
		_android_back_queued = true
		_android_back.call_deferred()
	elif what == NOTIFICATION_APPLICATION_FOCUS_OUT and is_inside_tree():
		_primary_touch = -1
		_secondary_touch = -1
		_joy_connection_changed(_controller, false)


func _android_back() -> void:
	_key(KEY_ESCAPE, true, true)
	_key(KEY_ESCAPE, false, true)
	_android_back_queued = false


func _input(event: InputEvent) -> void:
	if (event is InputEventScreenTouch or event is InputEventScreenDrag) and is_instance_valid(Game._mobile_pointer):
		return
	# En Android el D-pad puede llegar como botón de joystick y como flecha cruda a la vez:
	# se descarta la flecha duplicada (las teclas del juego llevan platform_key y no caen acá).
	if event is InputEventKey and not event.get_meta("platform_key", false) \
			and event.keycode in DPAD_KEYS.values() \
			and (_keys.has(event.keycode)
				or Time.get_ticks_msec() - int(_dpad_key_times.get(event.keycode, -10000)) < DPAD_DEDUP_MS):
		get_viewport().set_input_as_handled()
		return
	if event is InputEventMouseMotion and event.device != InputEvent.DEVICE_ID_EMULATION:
		_pointer.hide()
		_using_cursor = false
		cursor = _touch_position(event.position)
	if event is InputEventScreenTouch or event is InputEventScreenDrag \
			or event is InputEventJoypadButton or event is InputEventJoypadMotion:
		get_viewport().set_input_as_handled()
		consume(event)


## Separado de _input para comprobar eventos sinteticos sin hardware fisico.
func consume(event: InputEvent) -> void:
	_dispatching_touch = event is InputEventScreenTouch or event is InputEventScreenDrag
	if event is InputEventScreenTouch:
		if event.pressed:
			if _primary_touch < 0:
				_primary_touch = event.index
				cursor = _touch_position(event.position)
				_motion()
				_mouse_button(MOUSE_BUTTON_LEFT, true)
			elif _secondary_touch < 0:
				_secondary_touch = event.index
				_mouse_button(MOUSE_BUTTON_LEFT, false)
				_mouse_button(MOUSE_BUTTON_RIGHT, true)
		elif event.index == _primary_touch:
			cursor = _touch_position(event.position)
			_motion()
			_mouse_button(MOUSE_BUTTON_LEFT, false)
			_primary_touch = -1
		elif event.index == _secondary_touch:
			_mouse_button(MOUSE_BUTTON_RIGHT, false)
			_secondary_touch = -1
	elif event is InputEventScreenDrag and event.index == _primary_touch:
		cursor = _touch_position(event.position)
		_motion()
	elif event is InputEventJoypadMotion:
		_controller = event.device
		if event.axis == JOY_AXIS_LEFT_X: _axis.x = event.axis_value
		if event.axis == JOY_AXIS_LEFT_Y: _axis.y = event.axis_value
	elif event is InputEventJoypadButton:
		_controller = event.device
		if event.button_index in DPAD_KEYS:
			_using_cursor = false
			_pointer.hide()
			_key(DPAD_KEYS[event.button_index], event.pressed)
		elif event.button_index in BUTTON_KEYS:
			_key(BUTTON_KEYS[event.button_index], event.pressed)
		elif event.button_index == JOY_BUTTON_A:
			if event.pressed:
				_a_uses_mouse = _using_cursor
			if _a_uses_mouse:
				_motion()
				_mouse_button(MOUSE_BUTTON_LEFT, event.pressed)
				if not event.pressed:
					_a_uses_mouse = false
			else:
				_key(KEY_ENTER, event.pressed)
		elif event.button_index == JOY_BUTTON_Y:
			_motion()
			_mouse_button(MOUSE_BUTTON_RIGHT, event.pressed)
		elif event.pressed and event.button_index in [JOY_BUTTON_LEFT_SHOULDER, JOY_BUTTON_RIGHT_SHOULDER]:
			var wheel := MOUSE_BUTTON_WHEEL_UP if event.button_index == JOY_BUTTON_LEFT_SHOULDER else MOUSE_BUTTON_WHEEL_DOWN
			_mouse_button(wheel, true)
			_mouse_button(wheel, false)
	_dispatching_touch = false


func _target() -> Viewport:
	if is_instance_valid(Game._screen) and Game._screen.is_inside_tree():
		return Game._screen.get_viewport()
	return get_viewport()


## Transformacion de la pantalla del duelo cuando va en overlay; identidad si no.
func _duel_transform() -> Transform2D:
	if is_instance_valid(Game._screen_host) and Game._screen_host.has_method("duel_transform"):
		return Game._screen_host.duel_transform()
	return Transform2D.IDENTITY


func _touch_position(position: Vector2) -> Vector2:
	return _duel_transform().affine_inverse() * position


func _process(delta: float) -> void:
	if _axis.length() > DEADZONE:
		_using_cursor = true
		var speed := (_axis.length() - DEADZONE) / (1.0 - DEADZONE)
		cursor += _axis.normalized() * minf(speed, 1.0) * CURSOR_SPEED * delta
		var area := _target().get_visible_rect()
		cursor = cursor.clamp(area.position, area.end - Vector2.ONE)
		_motion()
		_pointer.show()
	_pointer.position = _duel_transform() * cursor


func _dispatch(event: InputEvent) -> void:
	if _dispatching_touch: event.set_meta("platform_touch", true)
	if event is InputEventMouse: event.device = InputEvent.DEVICE_ID_EMULATION
	var viewport := _target()
	if viewport != get_viewport(): Game._input(event)
	viewport.push_input(event, true)


func _motion() -> void:
	var event := InputEventMouseMotion.new()
	event.position = cursor
	event.global_position = cursor
	event.button_mask = _buttons
	_dispatch(event)


func _mouse_button(button: MouseButton, pressed: bool) -> void:
	var mask := 1 << (button - 1)
	if button in [MOUSE_BUTTON_LEFT, MOUSE_BUTTON_RIGHT]:
		if pressed: _buttons |= mask
		else: _buttons &= ~mask
	var event := InputEventMouseButton.new()
	event.position = cursor
	event.global_position = cursor
	event.button_index = button
	event.button_mask = _buttons
	event.pressed = pressed
	_dispatch(event)


func _normal_duel_active() -> bool:
	if not is_instance_valid(Game._screen): return false
	var scene_script: Script = Game._screen.get_script()
	while scene_script != null:
		if scene_script.resource_path.ends_with("normal_duel.gd"): return true
		scene_script = scene_script.get_base_script()
	return false


func _key(code: Key, pressed: bool, android_back := false) -> void:
	# Se anota la flecha cruda antes del remapeo del duelo: el dedupe del D-pad la compara.
	if pressed and code in DPAD_KEYS.values():
		_dpad_key_times[code] = Time.get_ticks_msec()
	# Respeta reasignaciones del duelo; el resto de menus conserva sus ui_*.
	if _normal_duel_active():
		var slot: int = {KEY_UP: 1, KEY_DOWN: 2, KEY_LEFT: 3, KEY_RIGHT: 4, KEY_ENTER: 6,
			KEY_TAB: 19 if Game.current_game == "joey" else 11,
			KEY_ESCAPE: NativeInput.cancel_slot(Game.current_game)}.get(code, -1)
		var keys: Array = NativeInput.options(Game.current_game).get("keys", {}).get(str(slot), [code])
		if keys.is_empty(): return
		code = int(keys[0]) as Key
	var event := InputEventKey.new()
	event.keycode = code
	event.pressed = pressed
	event.set_meta("platform_key", true)
	if android_back: event.set_meta("android_back", true)
	if pressed: _keys[code] = true
	else: _keys.erase(code)
	_dispatch(event)
