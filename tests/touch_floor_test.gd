extends SceneTree
## Piso tactil del launcher: la conversion dp -> unidades de diseno y el re-anclaje
## de la columna cuando el piso la hace mas alta. Simula un dispositivo Android
## forzando el piso, para verificar el layout sin un equipo.
## Uso: godot --headless --path . --script res://tests/touch_floor_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


## Aplica el piso tactil a todos los botones del arbol, como si hubiera estado desde el
## arranque (en la app se aplica en _plate_button, antes de crearlos).
func _floor_buttons(node: Node, floor_height: float) -> void:
	if floor_height <= 0.0:
		return
	for child in node.get_children(true):
		if child is Button:
			child.custom_minimum_size.y = maxf(child.custom_minimum_size.y, floor_height)
		_floor_buttons(child, floor_height)


func _run() -> void:
	await process_frame
	# load en runtime: un preload a nivel de clase compila antes de que existan los autoloads.
	var Launcher: GDScript = load("res://ui/launcher/launcher.gd")

	# --- conversion dp -> unidades de diseno ---
	_check("piso: escritorio (density 0) no fija piso", Launcher.touch_floor(0.0, 1.68) == 0.0)
	_check("piso: escala 0 desactiva el piso", Launcher.touch_floor(2.6, 0.0) == 0.0)
	# 48dp a density 2.625 con escala 1.8 -> 70 unidades exactas.
	_check("piso: density 2.625 / escala 1.8 da 70",
			Launcher.touch_floor(2.625, 1.8) == 70.0,
			str(Launcher.touch_floor(2.625, 1.8)))
	# density 2.5 / escala 1.8 -> 66.67, redondeado hacia arriba.
	_check("piso: redondea hacia arriba", Launcher.touch_floor(2.5, 1.8) == 67.0,
			str(Launcher.touch_floor(2.5, 1.8)))
	# El piso nunca baja la altura base.
	_check("piso: no baja de la altura base",
			maxf(Launcher.PLATE_HEIGHT, Launcher.touch_floor(1.0, 4.0)) == Launcher.PLATE_HEIGHT)

	# --- layout real, sin piso (escritorio) ---
	var screen: Node = load("res://ui/launcher/content_setup.gd").new()
	root.add_child(screen)
	for i in 20:
		await process_frame
	_check("layout: en escritorio no hay piso", screen._touch_floor == 0.0)
	_check("layout: sin piso la columna conserva su tope",
			screen._column_top(Launcher.PLATE_HEIGHT) == Launcher.COLUMN_TOP)

	# --- layout forzado como un Android de 2400x1080 a 420dpi ---
	# 48dp / (420/160) con escala de render 1.8 -> 70 unidades de diseno.
	screen._touch_floor = Launcher.touch_floor(2.625, 1.8)
	# _ready ya creo los botones sin piso: se les aplica ahora, como si hubiera estado
	# desde el arranque, antes de recalcular el layout. get_children solo da hijos
	# directos, asi que hay que bajar todo el arbol.
	_floor_buttons(screen, screen._touch_floor)
	# Viewport de un telefono en horizontal (2400x1080 -> 1333x600 unidades de diseno).
	# El headless arranca en 800x800 y no representa el dispositivo: ahi la columna
	# centrada y la esquina izquierda se pisan, cosa que en el telefono no pasa.
	screen._screen = Vector2(1333, 600)
	screen._origin = ((screen._screen - screen.DESIGN) / 2.0).floor()
	screen._layout_plates()
	screen._layout_corners()
	screen._layout_continue()
	await process_frame
	var plate_height: float = maxf(Launcher.PLATE_HEIGHT, screen._touch_floor)
	var sep: float = float(screen._column.get_theme_constant("separation"))
	var items: float = screen._plates.size() + 1
	var column_height: float = items * plate_height + (items - 1) * sep
	var column_top: float = screen._column.position.y
	var viewport: Vector2 = screen._screen

	_check("android: la placa alcanza el piso", screen._plates[0].size.y == plate_height,
			str(screen._plates[0].size.y))
	_check("android: la columna entra en la pantalla",
			column_top + column_height <= viewport.y + 0.5,
			"top=%s alto=%s pantalla=%s" % [column_top, column_height, viewport.y])
	_check("android: el tope no queda en negativo", column_top >= 0.0, str(column_top))

	# Ni la columna ni los demas controles se pisan entre si ni se salen.
	var rects: Array[Rect2] = []
	var names: Array[String] = []
	for plate: Button in screen._plates:
		rects.append(plate.get_global_rect())
		names.append("plate")
	rects.append(screen._enter.get_global_rect())
	names.append("enter")
	var chrome: Array = [
		["corner_sync", screen._corner_sync], ["tool_settings", screen._tool_settings],
		["exit", screen._exit_button], ["info", screen._corner_info],
		["mods", screen._mods_plate], ["import", screen._corner_import],
	]
	for pair: Array in chrome:
		var control: Control = pair[1]
		# Solo lo visible: los controles de la vista de importacion existen pero no se
		# dibujan en la vista normal, y compararlos daria solapes ficticios.
		if control == null or not control.is_visible_in_tree():
			continue
		rects.append(control.get_global_rect())
		names.append(str(pair[0]))
	var escaped := ""
	for i in rects.size():
		var r := rects[i]
		if r.position.x < -0.5 or r.position.y < -0.5 \
				or r.end.x > viewport.x + 0.5 or r.end.y > viewport.y + 0.5:
			escaped = "%s sale de la pantalla: %s" % [names[i], r]
			break
	_check("android: ningun control se sale de la pantalla", escaped == "", escaped)

	var collision := ""
	for i in rects.size():
		for j in range(i + 1, rects.size()):
			if rects[i].intersects(rects[j]):
				collision = "%s(%s) pisa %s(%s)" % [names[i], rects[i], names[j], rects[j]]
				break
		if collision != "":
			break
	_check("android: ningun control pisa a otro", collision == "", collision)

	# El logo sigue visible por encima de la columna. Es un Sprite2D, no un Control:
	# su rect sale de la transformacion global, no de get_global_rect().
	var logo_bottom: float = (screen._logo.get_global_transform() * screen._logo.get_rect()).end.y
	_check("android: la columna no pisa el logo", column_top >= logo_bottom - 0.5,
			"columna=%s logo_fin=%s" % [column_top, logo_bottom])

	screen.queue_free()
	print("OK (touch floor)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
