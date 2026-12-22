extends CanvasLayer
## Capa de puntero exclusiva para pantallas táctiles: reinterpreta toques y arrastres como
## clics de ratón para la interfaz del original. Mientras existe se desactiva la emulación
## de ratón desde el toque (`Input.emulate_mouse_from_touch`, restaurada al salir) porque
## esta capa genera los eventos sintéticos por su cuenta. El modo (`_mode`, guardado en
## Ajustes como `pointer_mode`) decide cómo se abren las acciones: "menu" las muestra al
## tocar y "hold" exige pulsación larga.
var _menu: Panel = preload("res://core/mobile_duel_menu_frame.gd").new()
var _menu_committing := false
var _cancel_panel: Panel = preload("res://core/mobile_duel_menu_frame.gd").new()
var _cancel_button := Button.new()
var _cancel_variant := ""
var _cancel_committing := false
var _left := Button.new()
var _right := Button.new()
var _target := Vector2.ZERO
var _finger := -1
var _previous_emulation := true
var _pressed_button := MOUSE_BUTTON_NONE
var _dispatching := false
var _hold_time := 0.0
var _holding := false
var _attack_cancel_touch := false
var _chain_cancel_touch := false
var _start := Vector2.ZERO
var _generation := 0
var _pile_request := 0
var _action_label := Label.new()
var _actions: Array[int] = []
var _choices: Array[Button] = []
var _right_available := false
var _preparing := false
var _pending_release := false
var _tribute_hint := Label.new()
var _tribute_sprite := TextureRect.new()
var _deck_touch := false
var _drag_starting := false
var _pending_drop := false
var _selected_card := ""
var _touch_card := ""
var _scroll_axis := ""
var _scroll_kind := ""
var _scroll_node: Node
var _scrolling := false
var _scroll_last := Vector2.ZERO
var _scroll_amount := 0.0
## Segundos de pulsación larga, en tiempo real (se corrige por `Engine.time_scale`).
const HOLD_SECONDS := 0.5
## Bit de la acción Atacar dentro de la máscara de acciones (0xa1340a).
const ATTACK_ACTION_MASK := 1 << 2
## Pseudo-acción del menú: cancelar el ataque en curso.
const CANCEL_ATTACK_ACTION := 13
## Elegir la carta señalada cuando el juego pide una (tributo, objetivo, materiales).
const USE_ACTION := 14
## Volver al cuadro Sí/No tras elegir activar trampa, magia rápida o cadena.
const CANCEL_CHAIN_ACTION := 15
## Bit de la consulta de pila de Joey dentro de la máscara de acciones (0xa1340a).
const JOEY_VIEW_PILE_ACTION := 1 << 12
## Espera máxima (ms) a que Joey ofrezca la consulta de pila antes de abandonar.
const JOEY_PILE_TIMEOUT_MS := 2500
## Etiquetas del menú por idioma: índice 0 = título y 1..N = acciones nativas (el índice es
## `cursor_action`, la acción 0-based + 1). Claves: s español, e inglés, f francés, g alemán,
## i italiano, j japonés; si el idioma no está, se usa el inglés.
const MENU_TEXT := {
	"s": ["Acciones", "Invocar", "Voltear", "Atacar", "Activar", "Colocar", "Poner en defensa", "Poner en ataque", "Robar", "Rendirse", "Fusión", "Especial en ataque", "Especial en defensa"],
	"e": ["Actions", "Summon", "Flip", "Attack", "Activate", "Set", "Switch to Defense", "Switch to Attack", "Draw", "Surrender", "Fusion", "Special in Attack", "Special in Defense"],
	"f": ["Actions", "Invoquer", "Retourner", "Attaquer", "Activer", "Poser", "Passer en Défense", "Passer en Attaque", "Piocher", "Abandonner", "Fusion", "Spéciale en Attaque", "Spéciale en Défense"],
	"g": ["Aktionen", "Beschwören", "Aufdecken", "Angreifen", "Aktivieren", "Setzen", "In Verteidigung", "In Angriff", "Ziehen", "Aufgeben", "Fusion", "Spezial in Angriff", "Spezial in Verteidigung"],
	"i": ["Azioni", "Evoca", "Scopri", "Attacca", "Attiva", "Posiziona", "Passa in Difesa", "Passa in Attacco", "Pesca", "Arrenditi", "Fusione", "Speciale in Attacco", "Speciale in Difesa"],
	"j": ["アクション", "召喚", "反転", "攻撃", "発動", "セット", "守備表示に変更", "攻撃表示に変更", "ドロー", "降参", "融合", "攻撃表示で特殊召喚", "守備表示で特殊召喚"],
}
## Texto del botón Usar por idioma (mismas claves que MENU_TEXT).
const USE_TEXT := {
	"s": "Usar", "e": "Use", "f": "Utiliser", "g": "Verwenden", "i": "Usa", "j": "使用",
}
## Texto del botón Cancelar ataque por idioma.
const CANCEL_ATTACK_TEXT := {
	"s": "Cancelar ataque", "e": "Cancel Attack", "f": "Annuler l’attaque",
	"g": "Angriff abbrechen", "i": "Annulla attacco", "j": "攻撃をキャンセル",
}
## Texto del botón Cancelar (cadena) por idioma.
const CANCEL_TEXT := {
	"s": "Cancelar", "e": "Cancel", "f": "Annuler",
	"g": "Abbrechen", "i": "Annulla", "j": "キャンセル",
}

## Convierte un punto del toque a coordenadas de la escena del juego: primero a espacio
## físico (`_physical`) y después deshaciendo la transformación de pantalla del viewport.
func _scene_point(point: Vector2) -> Vector2:
	return Game._screen.get_viewport().get_screen_transform().affine_inverse() * _physical(point)

## Inverso de `_scene_point`: lleva un punto de la escena a coordenadas de esta capa,
## aplicando la transformación de pantalla y deshaciendo la transformación final del árbol.
func _viewport_point(scene_point: Vector2) -> Vector2:
	return get_tree().root.get_final_transform().affine_inverse() * (Game._screen.get_viewport().get_screen_transform() * scene_point)

## ¿Tendría efecto un clic derecho en este punto? En duelo, sobre una carta del jugador 0
## (zonas 0/5 o mano) cuando puede actuar o cancelar una cadena, sin diálogo, lista ni
## selección de objetivo abiertos y con la animación libre. En el editor de mazos, sobre la
## etiqueta de filtro o una carta, siempre que no haya una ventana modal.
func _has_right_action(point: Vector2) -> bool:
	var scene: Node = Game._screen
	if not is_instance_valid(scene): return false
	var script_path: String = scene.get_script().resource_path
	var local := _scene_point(point)
	if PlatformInput._normal_duel_active():
		if scene._duel == null or _target_selection(scene) or (not scene._waiting_for_player() and not _can_cancel_chain(scene)) or scene._visual.busy(): return false
		# Los botones Sí/No y las fases se eligen directamente; el derecho solo alterna las
		# acciones de una carta.
		if not scene._duel.dialog_open.is_empty() or not scene._duel.list_open.is_empty(): return false
		# Zonas aceptadas: 0 y 5 del campo, y 11 (mano, LOC_HAND).
		var hit: Dictionary = scene._hit_card(local)
		return not hit.is_empty() and int(hit.get("p", -1)) == 0 and int(hit.get("loc", -1)) in [0, 5, 11]
	if script_path.ends_with("deck_editor.gd"):
		return scene._modal == null and (scene._button_at(local) == "filter_label" or not scene._hit_at(local).is_empty())
	return false

## Modo de puntero guardado en Ajustes (`pointer_mode`): "menu" (menú al tocar) o "hold"
## (pulsación larga). Por defecto, "menu".
func _mode() -> String:
	return str(SaveData.data.get("launcher", {}).get("pointer_mode", "menu"))

## Mientras se mantiene un toque (sin botón pulsado, sin desplazamiento y fuera de la pila o
## del editor en modo Menú), acumula el tiempo de pulsación y, al llegar a `HOLD_SECONDS`,
## resuelve la pulsación larga: cancelar ataque/cadena si el punto lo permite, ejecutar la
## acción 5 de la carta del duelo si la ofrece, o abrir el menú de clic derecho.
func _process(delta: float) -> void:
	_update_tribute_hint()
	_update_cancel_button()
	if not _holding or _pressed_button != MOUSE_BUTTON_NONE or _scrolling or (_scroll_kind != "" and _scroll_kind != "bag"): return
	if _touch_card == "pile": return
	if _touch_card == "" and _deck_touch and _mode() == "menu": return
	# Los umbrales del gesto usan segundos reales aunque la simulación del juego corra a 2x.
	_hold_time += delta / maxf(Engine.time_scale, 0.001)
	if _hold_time >= HOLD_SECONDS:
		_holding = false
		if _attack_cancel_touch:
			if _can_cancel_attack_at(_target):
				_dispatch_click.call_deferred(MOUSE_BUTTON_RIGHT, _target)
		elif _chain_cancel_touch:
			if _can_cancel_chain_at(_target):
				_dispatch_click.call_deferred(MOUSE_BUTTON_RIGHT, _target)
		elif _touch_card.begins_with("duel:") and (_mode() == "hold" or _selected_card == _touch_card):
			# Con más de dos acciones se abre el menú (ahí está Special Summon en
			# ataque/defensa); con dos se ejecuta la quinta si existe o la segunda.
			if _actions.size() > 2:
				_selected_card = ""
				_show_at(_target)
			elif _actions.size() == 2:
				_execute_action.call_deferred(5 if _actions.has(5) else _actions[1], _target)
		elif _touch_card != "" and _selected_card != _touch_card:
			_finish_card_tap(_target)
		elif _right_available: _dispatch_click.call_deferred(MOUSE_BUTTON_RIGHT, _target)

## Prepara la capa: guarda y desactiva la emulación de ratón desde el toque, y construye el
## aviso de tributos, el menú de acciones y el botón Cancelar de cadena.
func _ready() -> void:
	# Nivel de dibujo de la capa: 100, muy por encima del 1 por defecto de CanvasLayer.
	layer = 100
	_tribute_hint.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_tribute_hint.add_theme_color_override("font_color", Color.WHITE)
	_tribute_hint.add_theme_color_override("font_shadow_color", Color.BLACK)
	_tribute_hint.add_theme_constant_override("shadow_offset_x", 2)
	_tribute_hint.add_theme_constant_override("shadow_offset_y", 2)
	_tribute_hint.add_theme_font_size_override("font_size", 20)
	_tribute_hint.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_tribute_hint.hide()
	add_child(_tribute_hint)
	_tribute_sprite.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_tribute_sprite.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	_tribute_sprite.hide()
	add_child(_tribute_sprite)
	# Se guarda el valor previo y se desactiva la emulación: esta capa traduce los toques.
	_previous_emulation = Input.emulate_mouse_from_touch
	Input.emulate_mouse_from_touch = false
	_menu.size = Vector2(264, 82)
	_menu.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_menu.visible = false
	add_child(_menu)
	_action_label.position = Vector2(4, 2)
	_action_label.size = Vector2(256, 24)
	_action_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_action_label.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_menu.add_child(_action_label)
	_action_label.text = "Acciones"
	_choices.assign([_left, _right])
	for button in _choices:
		button.focus_mode = Control.FOCUS_NONE
		button.mouse_filter = Control.MOUSE_FILTER_IGNORE
		_menu.add_child(button)
	_cancel_panel.size = Vector2(164, 92)
	_cancel_panel.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_cancel_panel.visible = false
	add_child(_cancel_panel)
	_cancel_button.focus_mode = Control.FOCUS_NONE
	_cancel_button.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_cancel_button.add_theme_stylebox_override("normal", StyleBoxEmpty.new())
	_cancel_button.add_theme_font_size_override("font_size", 14)
	_cancel_button.add_theme_color_override("font_color", Color.WHITE)
	_cancel_button.add_theme_color_override("font_outline_color", Color("#141213"))
	_cancel_button.add_theme_constant_override("outline_size", 4)
	_cancel_panel.add_child(_cancel_button)

## Restaura la emulación de ratón desde el toque y suelta el botón que hubiera quedado pulsado.
func _exit_tree() -> void:
	Input.emulate_mouse_from_touch = _previous_emulation
	_release()

## Cancela el gesto en curso: oculta menús y avisos, limpia el estado del toque y sube la
## generación para que las esperas pendientes (`await`) se descarten al reanudarse.
func cancel() -> void:
	_menu_committing = false
	_cancel_committing = false
	_menu.hide()
	_cancel_panel.highlight(null)
	_cancel_panel.hide()
	_tribute_hint.hide()
	_tribute_sprite.hide()
	_selected_card = ""
	_touch_card = ""
	_scroll_kind = ""
	_scrolling = false
	_finger = -1
	_holding = false
	_attack_cancel_touch = false
	_chain_cancel_touch = false
	_preparing = false
	_drag_starting = false
	_generation += 1
	_release()

## Máquina de estados del táctil: marca los eventos de pantalla como manejados y los traduce
## a clics sintéticos, menús o desplazamiento según la pantalla activa (duelo, editor de
## mazos, lista de cartas). Con un menú abierto también se aceptan clics de ratón.
func _input(event: InputEvent) -> void:
	if event is InputEventScreenDrag:
		get_viewport().set_input_as_handled()
		# Solo el dedo que inició el gesto mueve el puntero.
		if event.index == _finger and _holding:
			# La pila se resuelve al soltar, no con el arrastre.
			if _touch_card == "pile": return
			_target = event.position
			if _scroll_drag(_target): return
			if _drag_starting: return
			# Umbral de 12 px: por debajo sigue siendo un toque, no un arrastre.
			if _pressed_button == MOUSE_BUTTON_NONE and _target.distance_to(_start) > 12:
				# Cancelar ataque/cadena no admite arrastre: se abandona la pulsación.
				if _attack_cancel_touch or _chain_cancel_touch: _holding = false
				else: _begin_drag(_start)
				return
			_move_mouse(_target)
		return
	if event is InputEventScreenTouch:
		get_viewport().set_input_as_handled()
		if event.canceled:
			cancel()
			return
		if not event.pressed:
			if event.index == _finger:
				_finger = -1
				if _scrolling:
					_scrolling = false
					_scroll_kind = ""
					_holding = false
					_selected_card = ""
					return
				_scroll_kind = ""
				if _drag_starting:
					_pending_drop = true
					return
				if _preparing:
					_pending_release = true
					return
				if _holding:
					_holding = false
					if _pressed_button == MOUSE_BUTTON_NONE:
						if _attack_cancel_touch:
							if _mode() == "menu" and _can_cancel_attack_at(_target):
								_actions.assign([CANCEL_ATTACK_ACTION])
								_show_at(_target)
						elif _chain_cancel_touch:
							if _mode() == "menu" and _can_cancel_chain_at(_target):
								_actions.assign([CANCEL_CHAIN_ACTION])
								_show_at(_target)
						elif _touch_card == "pile": _dispatch_click.call_deferred(MOUSE_BUTTON_LEFT, _start, _pile_request)
						elif _touch_card != "": _finish_card_tap(_target)
						elif _deck_touch and _mode() == "menu": _show_at(_target)
						else: _dispatch_click.call_deferred(MOUSE_BUTTON_LEFT, _target)
					else: _release()
			return
		if _dispatching or _preparing or (_finger != -1 and _finger != event.index): return
		# Nuevo token de pila: invalida cualquier consulta pendiente de un toque anterior.
		_pile_request += 1
		_finger = event.index
		# El botón Cancelar de la cadena tiene prioridad sobre el resto de zonas.
		if _cancel_panel.visible and _cancel_panel.get_global_rect().has_point(event.position):
			_trigger_cancel_chain()
			return
		# Con el menú abierto, el toque elige una opción.
		if _menu.visible:
			_choose(event.position)
			return
		if _card_pick_at(event.position):
			# Modo Menú: el toque muestra la carta en el panel y ofrece Usar; tocar fuera no elige.
			_actions.assign([USE_ACTION])
			_touch_card = ""
			_selected_card = ""
			_target = event.position
			_start = _target
			_move_mouse(_target)
			_show_at(_target)
			return
		# Toque nuevo sobre la escena: las acciones se recalculan desde cero.
		_actions.clear()
		# Cancelar ataque tiene prioridad sobre cancelar cadena.
		_attack_cancel_touch = _can_cancel_attack_at(event.position)
		_chain_cancel_touch = not _attack_cancel_touch and _can_cancel_chain_at(event.position)
		_touch_card = "" if _attack_cancel_touch or _chain_cancel_touch else _card_identity(event.position)
		if _touch_card in ["", "pile"]: _selected_card = ""
		# En el editor de mazos: toque sobre una carta si no hay ventana modal.
		_deck_touch = Game._screen.get_script().resource_path.ends_with("deck_editor.gd") and Game._screen._modal == null and not Game._screen._hit_at(_scene_point(event.position)).is_empty()
		# ¿El clic derecho tendría efecto aquí? Se prepara la carta antes de decidir el gesto.
		_right_available = not _attack_cancel_touch and not _chain_cancel_touch and _has_right_action(event.position)
		_target = event.position
		_start = _target
		_hold_time = 0.0
		_pending_release = false
		_pending_drop = false
		# Decide si el gesto empieza en una región desplazable.
		_scroll_candidate(_target)
		_move_mouse(_target)
		if _touch_card == "pile":
			# La pila espera a la suelta para lanzar el clic.
			_holding = true
			return
		if _scroll_kind != "":
			# El desplazamiento se desarrolla durante el arrastre.
			_holding = true
			return
		if _right_available and PlatformInput._normal_duel_active():
			# Antes de decidir el gesto, dar al motor la oportunidad de calcular las acciones.
			_prepare_card(_target)
			return
		_begin_touch(_target)
	elif event is InputEventMouseButton and (_menu.visible or (_cancel_panel.visible and _cancel_panel.get_global_rect().has_point(event.position))):
		get_viewport().set_input_as_handled()
		# Con el menú o el botón Cancelar visibles, el clic izquierdo también elige.
		if event.pressed and event.button_index == MOUSE_BUTTON_LEFT:
			if _cancel_panel.visible and _cancel_panel.get_global_rect().has_point(event.position):
				_trigger_cancel_chain()
			else:
				_choose(event.position)

## Espera 0.10 s a que el motor calcule las acciones de la carta recién señalada, arma la
## lista de acciones rotada para que la del cursor quede primera y decide si el toque abre
## el menú o mantiene el clic.
func _prepare_card(point: Vector2) -> void:
	_preparing = true
	var generation := _generation
	# Dar tiempo a que el motor calcule las acciones de la carta recién señalada.
	await get_tree().create_timer(0.10).timeout
	if generation != _generation: return
	_preparing = false
	# Máscara de acciones disponibles: un bit por acción nativa (0xa1340a).
	var mask: int = Game._screen._duel.m.u16(0xa1340a)
	var can_act := _has_right_action(point)
	# En modo pulsación solo hay menú si la carta ofrece más de una acción.
	_right_available = can_act and mask != 0 and (_mode() == "menu" or (mask & (mask - 1)) != 0)
	_actions.clear()
	var scene: Node = Game._screen
	# Con un único atacante legal, el primer toque ya elige Atacar.
	if can_act and mask == ATTACK_ACTION_MASK and (scene._duel.m.u16(0xa133f2) & 15) == 6 \
			and scene._visual._battle.state == 1 and scene._attackers_available() == 1:
		_touch_card = ""
		_selected_card = ""
		_right_available = false
	if _right_available:
		var d = Game._screen._duel
		var ordered: Array[int] = []
		# Joey tiene 13 ranuras en su tabla nativa de acciones; el resto, 12.
		var action_count := 13 if Game.current_game == "joey" else 12
		for i in action_count:
			var action: int = d.m.u8(0x59df1c + i * 4)
			if action < 12 and mask & (1 << action): ordered.append(action + 1)
		# Rotación: se empieza por la acción actual del cursor (si está en la lista).
		var first := ordered.find(d.cursor_action)
		for i in ordered.size(): _actions.append(ordered[(maxi(0, first) + i) % ordered.size()])
	_begin_touch(point)

## Resuelve el toque ya preparado: mantener para cancelar, carta o editor; pulsar el
## izquierdo si no hay acciones; en modo pulsación mantener el clic; en modo Menú abrir
## el menú de opciones.
func _begin_touch(point: Vector2) -> void:
	if _attack_cancel_touch or _chain_cancel_touch:
		_holding = true
	elif _touch_card != "":
		_holding = true
		if _pending_release:
			_holding = false
			_finish_card_tap(point)
	elif _deck_touch:
		# Esperar movimiento antes de abrir opciones; el arrastre tiene prioridad en ambos modos.
		_holding = true
	elif not _right_available:
		# Sin acciones de carta: el toque es un clic izquierdo normal.
		_holding = true
		_press(MOUSE_BUTTON_LEFT, _target)
		if _pending_release:
			_holding = false
			_release()
	elif _mode() == "hold":
		# Modo pulsación: al soltar sin pulsación larga, clic izquierdo.
		_holding = true
		if _pending_release:
			_holding = false
			_dispatch_click.call_deferred(MOUSE_BUTTON_LEFT, point)
	else: _show_at(point)

## Inicia el arrastre de una carta del editor: pulsa el izquierdo en el origen y espera a
## que el editor la tome antes de mover el ratón al destino.
func _begin_drag(start: Vector2) -> void:
	var generation := _generation
	_drag_starting = true
	_menu.hide()
	_press(MOUSE_BUTTON_LEFT, start)
	# El editor toma la carta al siguiente tick: no mover el ratón al destino antes de agarrarla.
	await get_tree().create_timer(2.0 / NativeClock.HZ).timeout
	if generation != _generation: return
	_drag_starting = false
	_move_mouse(_target)
	if _pending_drop:
		# Se soltó durante la espera: completar la suelta en el destino.
		_holding = false
		_release(_target)


## Muestra el menú de opciones junto al toque: calcula tamaño, columnas y botones según el
## número de acciones (o las dos opciones de clic si no hay) y lo coloca dentro de la
## pantalla; en el duelo lo ancla al borde de la carta señalada.
func _show_at(point: Vector2) -> void:
	_target = point
	# Sin acciones, el menú ofrece "Clic" y "Clic derecho".
	var count := 2 if _actions.is_empty() else _actions.size()
	# El estilo de duelo solo se aplica cuando hay acciones de carta.
	var duel := not _actions.is_empty()
	var columns := mini(count, 2)
	var width := (180 if columns == 1 else 276) if duel else 360
	var top := 49 if duel else 28
	var pad := 17 if duel and Game.current_game == "yugi" else (14 if duel else 4)
	var gap := 6 if duel else 4
	var button_width := (width - 2 * pad - gap * (columns - 1)) / columns
	# Índice 0 = título del menú; el resto son acciones por id 1-based.
	var labels: Array = MENU_TEXT.get(Assets.lang, MENU_TEXT["e"])
	_menu.configure(Game.current_game if duel else "")
	_action_label.text = labels[0] if duel else "Acciones"
	_action_label.position = Vector2(4, 21 if duel else 2)
	_action_label.add_theme_color_override("font_color", _menu.ink())
	_action_label.add_theme_font_size_override("font_size", 16)
	_action_label.add_theme_color_override("font_shadow_color", Color(0, 0, 0, 0.85))
	_action_label.add_theme_constant_override("shadow_offset_y", 1)
	var blank := StyleBoxEmpty.new()
	while _choices.size() < count:
		var extra := Button.new()
		extra.focus_mode = Control.FOCUS_NONE
		extra.mouse_filter = Control.MOUSE_FILTER_IGNORE
		_menu.add_child(extra)
		_choices.append(extra)
	_menu.size = Vector2(width, top + 56 * int(ceil(count / 2.0)) + (21 if duel else 2))
	_action_label.size.x = width - 8
	for i in _choices.size():
		var button := _choices[i]
		button.visible = i < count
		button.position = Vector2(pad + (button_width + gap) * (i % columns), top + 56 * int(i / columns))
		var full_row := duel and columns == 2 and count % 2 == 1 and i == count - 1
		button.size = Vector2(width - 2 * pad if full_row else button_width, 50 if duel else 52)
		button.add_theme_font_size_override("font_size", 14)
		button.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART if duel else TextServer.AUTOWRAP_OFF
		if duel:
			button.add_theme_stylebox_override("normal", blank)
			button.add_theme_color_override("font_color", Color.WHITE)
			button.add_theme_color_override("font_outline_color", Color("#141213"))
			button.add_theme_constant_override("outline_size", 4)
		else:
			button.remove_theme_stylebox_override("normal")
			button.remove_theme_color_override("font_color")
			button.remove_theme_color_override("font_outline_color")
			button.remove_theme_constant_override("outline_size")
		if i < _actions.size():
			var action := _actions[i]
			if action == CANCEL_ATTACK_ACTION: button.text = CANCEL_ATTACK_TEXT.get(Assets.lang, CANCEL_ATTACK_TEXT["e"])
			elif action == CANCEL_CHAIN_ACTION: button.text = CANCEL_TEXT.get(Assets.lang, CANCEL_TEXT["e"])
			elif action == USE_ACTION: button.text = USE_TEXT.get(Assets.lang, USE_TEXT["e"])
			else: button.text = labels[action]
		else:
			button.text = "Clic" if i == 0 else "Clic derecho"
		if _actions.is_empty() and Game._screen.get_script().resource_path.ends_with("deck_editor.gd"):
			# En el editor, el texto cambia según la selección y la zona (filtro o carta).
			button.text = "Seleccionar" if i == 0 else "Soltar selección" if Game._screen._held != 0 else "Ordenar"
			if Game._screen._button_at(_scene_point(point)) == "filter_label": button.text = "Siguiente filtro" if i == 0 else "Filtro anterior"
	var bounds := get_viewport().get_visible_rect()
	var x := clampf(point.x - _menu.size.x * 0.5, bounds.position.x + 4, bounds.end.x - _menu.size.x - 4)
	var above := point.y
	var below := point.y
	if duel:
		var scene: Node = Game._screen
		var hit: Dictionary = scene._hit_card(_scene_point(point))
		if not hit.is_empty():
			var camera: Transform2D = get_tree().root.get_final_transform().affine_inverse() * scene.get_viewport().get_screen_transform()
			var card: Rect2 = hit["rect"]
			above = (camera * card.position).y
			below = (camera * card.end).y
			# Las cartas de la mano se elevan al señalarlas.
			if hit.get("loc", -1) == DuelMem.LOC_HAND: above -= 18
	# Primero encima del punto o de la carta; si no cabe, debajo; siempre dentro de la pantalla.
	var y := above - _menu.size.y - 12
	if y < bounds.position.y + 4: y = below + 12
	y = clampf(y, bounds.position.y + 4, bounds.end.y - _menu.size.y - 4)
	_menu.position = Vector2(x, y)
	_menu.show()
	# La opción elegida selecciona y ejecuta la acción nativa en un solo paso.
	_move_mouse(point)

## Resuelve el toque dentro del menú: busca el botón visible bajo el punto, marca la elección
## durante 0.075 s y ejecuta la acción o el clic correspondiente. Fuera del menú, solo lo cierra.
func _choose(point: Vector2) -> void:
	if _menu_committing: return
	var chosen := -1
	for i in _choices.size():
		if _choices[i].visible and _choices[i].get_global_rect().has_point(point): chosen = i
	if chosen < 0:
		_menu.hide()
		return
	if chosen < _actions.size():
		var generation := _generation
		_menu_committing = true
		_menu.highlight(_choices[chosen])
		await get_tree().create_timer(0.075, true, false, true).timeout
		if generation != _generation: return
		_menu_committing = false
		_menu.highlight(null)
	_menu.hide()
	if chosen < _actions.size(): _execute_action.call_deferred(_actions[chosen], _target)
	else: _dispatch_click.call_deferred(MOUSE_BUTTON_LEFT if chosen == 0 else MOUSE_BUTTON_RIGHT, _target)

## Ejecuta la acción elegida. Las pseudo-acciones se traducen a clics directos: cancelar
## ataque o cadena (derecho) y usar (izquierdo). Para una acción nativa gira el cursor con
## clics derechos hasta encontrarla y la ejecuta con el izquierdo.
func _execute_action(action: int, point: Vector2) -> void:
	_selected_card = ""
	if action == CANCEL_ATTACK_ACTION:
		if _can_cancel_attack_at(point):
			_dispatch_click(MOUSE_BUTTON_RIGHT, point)
		return
	if action == CANCEL_CHAIN_ACTION:
		if _can_cancel_chain_at(point):
			_dispatch_click(MOUSE_BUTTON_RIGHT, point)
		return
	if action == USE_ACTION:
		_dispatch_click(MOUSE_BUTTON_LEFT, point)
		return
	var generation := _generation
	_dispatching = true
	_move_mouse(point)
	var d = Game._screen._duel
	# Tope: la tabla del motor tiene 12 acciones (13 ranuras en Joey).
	for attempt in 13:
		if generation != _generation: break
		if d.cursor_action == action:
			# El derecho solo selecciona en el original; el izquierdo ejecuta sin otra interacción.
			_press(MOUSE_BUTTON_LEFT, point)
			await get_tree().create_timer(2.0 / NativeClock.HZ).timeout
			_release(point)
			break
		var previous: int = d.cursor_action
		_press(MOUSE_BUTTON_RIGHT, point)
		await get_tree().create_timer(2.0 / NativeClock.HZ).timeout
		_release(point)
		# Espera máxima de 1 s a que el cursor nativo avance.
		var deadline := Time.get_ticks_msec() + 1000
		while generation == _generation and d.cursor_action == previous and Time.get_ticks_msec() < deadline:
			await get_tree().process_frame
		# El cursor no se movió: no insistir.
		if d.cursor_action == previous: break
	_dispatching = false

## Pasa un punto de esta capa a coordenadas físicas de pantalla.
func _physical(point: Vector2) -> Vector2:
	return get_tree().root.get_final_transform() * point

## Emite un movimiento de ratón sintético; la máscara refleja el botón pulsado, si lo hay.
func _move_mouse(point: Vector2) -> void:
	var motion := InputEventMouseMotion.new()
	motion.position = _physical(point)
	motion.global_position = motion.position
	motion.button_mask = MOUSE_BUTTON_MASK_LEFT if _pressed_button == MOUSE_BUTTON_LEFT else MOUSE_BUTTON_MASK_RIGHT if _pressed_button == MOUSE_BUTTON_RIGHT else 0
	Input.parse_input_event(motion)

## Emite un clic completo (pulsación y suelta) sobre el punto. Con `pile_request` >= 0
## espera antes de pulsar; en Joey espera además a que se ofrezca la consulta de pila
## (`JOEY_VIEW_PILE_ACTION`) con un límite de `JOEY_PILE_TIMEOUT_MS`.
func _dispatch_click(button: MouseButton, point: Vector2, pile_request := -1) -> void:
	var generation := _generation
	var joey_pile := pile_request >= 0 and Game.current_game == "joey"
	# La consulta ya no es la vigente: otro toque la reemplazó.
	if joey_pile and pile_request != _pile_request: return
	# En Joey la espera no bloquea nuevos toques; el token de pila los invalida.
	_dispatching = not joey_pile
	_move_mouse(point)
	if pile_request >= 0:
		# Un tick nativo entre el movimiento y el clic.
		await get_tree().create_timer(2.0 / NativeClock.HZ).timeout
		if joey_pile:
			# 5a0010 ofrece la consulta al acabar todos los objetos de la jugada.
			var deadline := Time.get_ticks_msec() + JOEY_PILE_TIMEOUT_MS
			var scene: Node = Game._screen
			if not is_instance_valid(scene) or not PlatformInput._normal_duel_active():
				return
			# En el mazo propio el primer toque ya ofrece Rendirse: no se espera la acción.
			var hit: Dictionary = scene._hit_card(_scene_point(point))
			var own_deck: bool = hit.get("p", -1) == 0 and hit.get("loc", -1) == DuelMem.LOC_DECK
			# Espera a que la jugada termine y Joey ofrezca la pila, sin pasarse del límite.
			while generation == _generation and pile_request == _pile_request:
				scene = Game._screen
				if not is_instance_valid(scene) or not PlatformInput._normal_duel_active():
					return
				if own_deck or (not scene._visual.busy() and scene._waiting_for_player() \
						and (scene._duel.m.u16(0xa1340a) & JOEY_VIEW_PILE_ACTION) != 0):
					break
				# Se agotó la espera: no se pulsa nada.
				if Time.get_ticks_msec() >= deadline: return
				await get_tree().process_frame
			# Descartado por cancelación o por otro toque.
			if generation != _generation or pile_request != _pile_request: return
	else:
		# Un fotograma entre el movimiento y la pulsación.
		await get_tree().process_frame
	if generation != _generation:
		# Cancelado mientras se esperaba.
		_dispatching = false
		return
	_dispatching = true
	_press(button, point)
	await get_tree().process_frame
	_release(point)
	_dispatching = false

## Emite una pulsación sintética del botón indicado, con su máscara y la marca
## `platform_touch` que identifica el evento como generado por esta capa.
func _press(button: MouseButton, point: Vector2) -> void:
	_pressed_button = button
	var press := InputEventMouseButton.new()
	press.position = _physical(point)
	press.global_position = press.position
	press.button_index = button
	press.button_mask = MOUSE_BUTTON_MASK_LEFT if button == MOUSE_BUTTON_LEFT else MOUSE_BUTTON_MASK_RIGHT
	press.pressed = true
	press.set_meta("platform_touch", true)
	Input.parse_input_event(press)

## Suelta el botón pulsado (si hay alguno) en el punto indicado y limpia el estado.
func _release(point: Vector2 = _target) -> void:
	if _pressed_button == MOUSE_BUTTON_NONE: return
	var release := InputEventMouseButton.new()
	release.position = _physical(point)
	release.global_position = release.position
	release.button_index = _pressed_button
	release.pressed = false
	release.set_meta("platform_touch", true)
	Input.parse_input_event(release)
	_pressed_button = MOUSE_BUTTON_NONE


## Solo regiones desplazables: el resto conserva clic, opciones y arrastre. Decide si el
## toque empieza en una región desplazable y de qué tipo, guardando el nodo que responde.
## Tipos: "bar" (barra de scroll), "bag" (bolsa), "files" (lista de archivos), "pages"
## (páginas de cartas), "text" (texto), "list" (lista del duelo) y "control" (ScrollContainer
## genérico).
func _scroll_candidate(point: Vector2) -> void:
	_scroll_kind = ""
	_scroll_node = null
	_scrolling = false
	_scroll_amount = 0.0
	_scroll_axis = ""
	# Último punto local, para medir el delta del arrastre.
	_scroll_last = _scene_point(point)
	var scene: Node = Game._screen
	var path: String = scene.get_script().resource_path
	var local := _scroll_last
	if path.ends_with("deck_editor.gd"):
		if is_instance_valid(scene._modal):
			# Las ventanas modales capturan el desplazamiento y no dejan pasar al resto.
			if scene._modal.get_script().resource_path.ends_with("deck_warning_dialog.gd"):
				var body: Control = scene._modal._body.get_parent()
				if body.get_global_rect().has_point(local):
					_scroll_kind = "bar"
					_scroll_node = scene._modal._scroll
			elif scene._modal.get_script().resource_path.ends_with("deck_file_dialog.gd") and scene._modal._list_rect.has_point(local - scene._modal.position):
				_scroll_kind = "files"
				_scroll_node = scene._modal
			return
		# Región del detalle (x < 224, y >= 370): desplaza su barra.
		if local.x < 224 and local.y >= 370 and is_instance_valid(scene._detail_scroll):
			_scroll_kind = "bar"
			_scroll_node = scene._detail_scroll
		elif not scene._swap and scene._zone_at(local) == scene.BAG and scene._button_at(local) == "":
			# Sobre la bolsa y fuera de un botón: recorrer sus filas.
			_scroll_kind = "bag"
			_scroll_node = scene
	elif path.ends_with("card_list.gd"):
		# Lista de cartas: texto, páginas por slot o páginas por rejilla.
		if scene._text_clip.get_rect().has_point(local):
			if scene.has_method("_scroll_text"):
				_scroll_kind = "text"
				_scroll_node = scene
			else:
				_scroll_kind = "bar"
				_scroll_node = scene._scroll
		elif scene.has_method("_hit_slot"):
			if scene._hit_slot(local) != -1:
				_scroll_kind = "pages"
				_scroll_node = scene
		elif scene._hit(Vector2i(local)) >= 0 and scene._hit(Vector2i(local)) < scene.PER_PAGE:
			_scroll_kind = "pages"
			_scroll_node = scene
	elif PlatformInput._normal_duel_active() and is_instance_valid(scene._list_window):
		# Lista del duelo con desplazamiento.
		var list: Node = scene._list_window
		if list.has_scroll and Rect2(Vector2(list.center) - Vector2(list.size) / 2, Vector2(list.size)).has_point(local):
			_scroll_kind = "list"
			_scroll_node = list
	if _scroll_kind == "":
		# Si nada coincidió, buscar un ScrollContainer visible bajo el punto.
		_scroll_node = _scroll_control(scene, local)
		if _scroll_node != null: _scroll_kind = "control"

## Busca en profundidad el primer ScrollContainer visible que contiene el punto; los hijos
## se revisan antes que el nodo actual, así gana el contenedor más interno.
func _scroll_control(node: Node, point: Vector2) -> Node:
	for child in node.get_children():
		var found := _scroll_control(child, point)
		if found != null: return found
	if node is ScrollContainer and node.is_visible_in_tree() and node.get_global_rect().has_point(point): return node
	return null

## Aplica el arrastre como desplazamiento cuando el gesto cae en una región desplazable.
## Ignora movimientos menores de 12 px, elige eje (x para páginas y listas) y acumula el
## resto fraccionario para convertir píxeles en pasos completos.
func _scroll_drag(point: Vector2) -> bool:
	if _scroll_kind == "" or not is_instance_valid(_scroll_node): return false
	var local := _scene_point(point)
	var distance := local - _scene_point(_start)
	var horizontal := _scroll_kind in ["pages", "list"]
	if not _scrolling:
		# Umbral inicial: aún es un toque, no un arrastre.
		if distance.length() < 12: return true
		# En bolsa, gesto vertical recorre la lista; horizontal arrastra la carta.
		if _scroll_kind == "bag" and absf(distance.x) > absf(distance.y):
			_scroll_kind = ""
			return false
		_scrolling = true
		_selected_card = ""
		# Páginas y listas usan x solo si el arrastre es más horizontal.
		_scroll_axis = "x" if horizontal and absf(distance.x) > absf(distance.y) else "y"
		_menu.hide()
		_release()
	var delta := _scroll_last - local
	_scroll_last = local
	match _scroll_kind:
		"bar", "control":
			# Barra de scroll o ScrollContainer: desplazamiento vertical continuo.
			_scroll_amount += delta.y
			var pixels := int(_scroll_amount)
			# Se conserva la fracción para no perder píxeles entre eventos.
			_scroll_amount -= pixels
			if _scroll_kind == "bar": _scroll_node.set_value(_scroll_node.value + pixels)
			else: _scroll_node.scroll_vertical += pixels
		# Texto: el nodo sabe desplazarse.
		"text": _scroll_node._scroll_text(delta.y)
		_:
			_scroll_amount += delta.x if _scroll_axis == "x" else delta.y
			# Una página cada 80 px; una fila cada 32 px.
			var pitch := 80.0 if _scroll_kind == "pages" else 32.0
			while absf(_scroll_amount) >= pitch:
				var step := 1 if _scroll_amount > 0 else -1
				_scroll_amount -= step * pitch
				if _scroll_kind == "pages":
					# Páginas: _turn_page si existe; si no, cambiar de página con límites.
					if _scroll_node.has_method("_turn_page"): _scroll_node._turn_page(step)
					else:
						var page := clampi(_scroll_node._page + step, 0, maxi(0, _scroll_node._pages - 1))
						if page != _scroll_node._page: _scroll_node._set_page(page, step > 0)
				elif _scroll_kind == "bag": _scroll_node._trunk_scroll = clampi(_scroll_node._trunk_scroll + step, 0, maxi(0, _scroll_node._view.size() - _scroll_node.TRUNK_ROWS))
				elif _scroll_kind == "files":
					# Archivos: fila de scroll con límites y redibujado.
					_scroll_node._scroll = clampi(_scroll_node._scroll + step, 0, maxi(0, _scroll_node._files.size() - _scroll_node._visible_rows()))
					_scroll_node.queue_redraw()
				else:
					# Lista del duelo: fila actual con límites y redibujado.
					_scroll_node.row = clampi(_scroll_node.row + step, _scroll_node.row_min, _scroll_node.row_max)
					_scroll_node.queue_redraw()
	return true


## Identifica la carta bajo el punto para el estado del toque: "deck:<key>" en el editor y
## "duel:<p>:<loc>:<i>:<id>" en el duelo; "pile" para las pilas (loc >= 12) y "" si no hay
## carta o está oculta.
func _card_identity(point: Vector2) -> String:
	var scene: Node = Game._screen
	var path: String = scene.get_script().resource_path
	var at := _scene_point(point)
	if path.ends_with("deck_editor.gd") and scene._modal == null:
		var hit: Dictionary = scene._hit_at(at)
		if not hit.is_empty(): return "deck:%s" % hit["key"]
	# Solo fuera de diálogos, listas y selección de objetivo.
	if PlatformInput._normal_duel_active() and scene._duel != null and scene._duel.dialog_open.is_empty() and scene._duel.list_open.is_empty() and not _target_selection(scene):
		var hit: Dictionary = scene._hit_card(at)
		if not hit.is_empty():
			# 0-10 son zonas del campo y 11 la mano; >= 12 son pilas.
			if int(hit["loc"]) >= 12: return "pile"
			# Carta oculta del rival en la batalla: se devuelve vacío.
			if scene._visual._battle.state == 3 and hit["p"] == 1 and hit["loc"] == 0 and not hit["known"]:
				return ""
			return "duel:%s:%s:%s:%s" % [hit["p"], hit["loc"], hit["i"], hit["id"]]
	return ""

## Resuelve el toque corto sobre una carta: en modo Menú abre el menú si hay acciones; si la
## carta no estaba seleccionada, la selecciona (y en el editor muestra su detalle); si ya lo
## estaba, ejecuta su acción principal (la 1 si existe) o un clic izquierdo.
func _finish_card_tap(point: Vector2) -> void:
	if _touch_card.begins_with("duel:") and _right_available and not _actions.is_empty() and _mode() == "menu":
		_selected_card = ""
		_show_at(point)
		return
	if _selected_card != _touch_card:
		_selected_card = _touch_card
		var scene: Node = Game._screen
		if _deck_touch:
			var hit: Dictionary = scene._hit_at(_scene_point(point))
			if not hit.is_empty(): scene._show_detail(CardDB.by_id(scene._key_id(hit["key"])))
		return
	if _touch_card.begins_with("duel:") and not _actions.is_empty():
		_execute_action.call_deferred(1 if _actions.has(1) else _actions[0], point)
	else: _dispatch_click.call_deferred(MOUSE_BUTTON_LEFT, point)



## Modo Menú y el juego pide elegir una carta del tablero o de la mano: tributos, objetivos de
## una acción ya elegida (_target_selection) o las ventanas de descarte/materiales (tipos 8/9).
## Solo valen cartas de zonas 0-11 (campo o mano); las pilas no se eligen.
func _card_pick_at(point: Vector2) -> bool:
	if _mode() != "menu" or not PlatformInput._normal_duel_active(): return false
	var scene: Node = Game._screen
	if scene._duel == null or not scene._duel.list_open.is_empty(): return false
	var dialog: Dictionary = scene._duel.dialog_open
	if dialog.is_empty():
		if not _target_selection(scene) or not scene._waiting_for_player() or scene._visual.busy(): return false
		# El objetivo del ataque se elige con un toque; mantener o retocar el atacante lo cancela.
		if int(scene._visual._battle.get("state", 0)) == 3: return false
	# Solo las ventanas 8/9 y con el cuadro en _t == 0.
	elif int(dialog.get("type", -1)) not in [8, 9] or not is_instance_valid(scene._dialog_box) or scene._dialog_box._t != 0:
		return false
	var hit: Dictionary = scene._hit_card(_scene_point(point))
	return not hit.is_empty() and int(hit.get("loc", 99)) < 12


## El motor está pidiendo materiales o sacrificios: bit 1 de 0xa13408 activo.
func _material_selection(scene: Node) -> bool:
	if scene._duel == null: return false
	var action: int = scene._duel.m.u32(0xa13408)
	return (action & 2) != 0


## Sacrificios o el objetivo de una acción ya elegida, como el monstruo a equipar: el toque es
## un clic izquierdo directo. 0x53a1a0 deja 0xa1340c en 0/1 mientras se elige la acción de la
## carta y lo sube a 2 al ejecutarla; vuelve a 0 en reposo (el paso 0xa1340d se conserva).
## Seleccionar primero y ejecutar "Activar" pulsaba el derecho, que cancela y vuelve a
## preguntar (issue 4).
func _target_selection(scene: Node) -> bool:
	if scene._duel == null: return false
	return _material_selection(scene) or scene._duel.m.u8(0xa1340c) >= 2


## Se puede cancelar el ataque tocando al atacante: batalla activa, `battle.p` 0 y la carta
## tocada es su monstruo en la zona `battle.zone`.
func _can_cancel_attack_at(point: Vector2) -> bool:
	if not PlatformInput._normal_duel_active(): return false
	var scene: Node = Game._screen
	if scene._duel == null or not scene._duel.dialog_open.is_empty() or not scene._duel.list_open.is_empty(): return false
	var battle: Dictionary = scene._visual._battle
	if battle.state != 3 or battle.p != 0: return false
	var hit: Dictionary = scene._hit_card(_scene_point(point))
	return not hit.is_empty() and hit.p == 0 and hit.loc == 0 and hit.i == battle.zone


## Hay una cadena esperando respuesta y se puede cancelar: duelo activo y no terminado, sin
## diálogo, sin animación en curso y con `chain_prompt_selecting()` activo.
func _can_cancel_chain(scene: Node) -> bool:
	return is_instance_valid(scene) and PlatformInput._normal_duel_active() and scene._duel != null \
		and not scene._finished and not scene._visual.busy() and scene._dialog_box == null \
		and scene._duel.chain_prompt_selecting()


## Cancelar la cadena tocando fuera de cualquier carta.
func _can_cancel_chain_at(point: Vector2) -> bool:
	var scene: Node = Game._screen
	return _can_cancel_chain(scene) and scene._hit_card(_scene_point(point)).is_empty()


## Ejecuta el botón Cancelar de la cadena: lo marca 0.075 s y después pulsa el derecho en
## (4,4) del viewport.
func _trigger_cancel_chain() -> void:
	if _cancel_committing or _menu_committing: return
	_menu.hide()
	var generation := _generation
	_cancel_committing = true
	_cancel_panel.highlight(_cancel_button)
	await get_tree().create_timer(0.075, true, false, true).timeout
	# Cancelado durante el destello.
	if generation != _generation: return
	_cancel_committing = false
	_cancel_panel.highlight(null)
	_cancel_panel.hide()
	if _can_cancel_chain(Game._screen):
		_dispatch_click.call_deferred(MOUSE_BUTTON_RIGHT, _viewport_point(Vector2(4, 4)))


## Muestra el botón Cancelar mientras se pueda cancelar la cadena y lo coloca en la esquina
## superior derecha; lo oculta en cuanto deja de aplicar.
func _update_cancel_button() -> void:
	var scene: Node = Game._screen
	if not _can_cancel_chain(scene):
		if not _cancel_committing:
			_cancel_panel.highlight(null)
			_cancel_panel.hide()
		return
	# El marco se reconfigura cuando cambia el juego activo.
	if _cancel_variant != scene.game:
		_cancel_variant = scene.game
		_cancel_panel.configure(_cancel_variant)
	var pad := 17 if scene.game == "yugi" else 14
	_cancel_panel.size = Vector2(164, 92)
	_cancel_button.position = Vector2(pad, 21)
	_cancel_button.size = Vector2(_cancel_panel.size.x - 2 * pad, 50)
	_cancel_button.text = CANCEL_TEXT.get(Assets.lang, CANCEL_TEXT["e"])
	var bounds := get_viewport().get_visible_rect()
	_cancel_panel.position = Vector2(bounds.end.x - _cancel_panel.size.x - 10, bounds.position.y + 8)
	_cancel_panel.show()

## Aviso de tributos: si el juego pide sacrificios para un monstruo de la mano local de nivel
## > 4, muestra el mensaje del diálogo original y, hasta nivel 6, la ayuda gráfica.
func _update_tribute_hint() -> void:
	_tribute_hint.hide()
	_tribute_sprite.hide()
	var scene: Node = Game._screen
	if not is_instance_valid(scene) or not PlatformInput._normal_duel_active() or scene._duel == null: return
	var d = scene._duel
	var action: int = d.m.u32(0xa13408)
	if not _material_selection(scene) or ((action >> 2) & 15) not in [0, 4] or not d.dialog_open.is_empty(): return
	# Colocar o activar magia/trampa también usa el paso 2 del selector compartido.
	# El aviso es para un monstruo de la mano local que requiere sacrificios.
	if d.m.u8(0xa1340f) != (DuelMem.LOC_HAND << 1) or (d.m.u16(0xa133f2) & 1) != 0: return
	var card_index: int = d.m.u16(0xa13404)
	# El índice 0 no se procesa.
	if card_index == 0: return
	# Nivel del monstruo; los de nivel 4 o menos no requieren tributos.
	var level: int = d.f4457d0(card_index)
	if level <= 4: return
	# Paso actual de la selección de tributos.
	var state: int = d.m.u8(0xa1340d)
	if state not in [2, 3, 4, 5, 10, 11]: return
	# dlgs 3/4 piden el primer y segundo tributo. El 5 pide el único
	# (estados 2/3 -> 3, 4/5 -> 4, 10/11 -> 5).
	var message := 5 if state in [10, 11] else (3 if state in [2, 3] else 4)
	_tribute_hint.text = scene._dialog_text({"msg": message}, false)
	var bounds := get_viewport().get_visible_rect()
	_tribute_hint.position = bounds.position + Vector2(4, 8)
	_tribute_hint.size = Vector2(bounds.size.x - 8, 36)
	# Niveles 5 y 6 muestran además la ayuda gráfica.
	if level <= 6:
		var texture := Assets.texture("%s/duel/help/help01_?.yga" % scene.game)
		if texture != null:
			_tribute_sprite.texture = texture
			_tribute_sprite.position = _tribute_hint.position
			_tribute_sprite.size = Vector2(_tribute_hint.size.x, texture.get_height())
			_tribute_sprite.show()
			_tribute_hint.position.y += _tribute_sprite.size.y
	_tribute_hint.visible = not _tribute_hint.text.is_empty()
