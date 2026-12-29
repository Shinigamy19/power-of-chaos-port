extends SceneTree
## Pruebas sin interfaz del feedback del hub (autoload/community.gd): validacion del
## formulario, contrato del POST y lista de mis reportes. Nunca toca la red.
## Uso: godot --headless --path . --script res://tests/feedback_test.gd

var _fails := 0
## Se resuelve en tiempo de ejecución: los autoloads aún no existen al compilar el test.
var _hub: Variant


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _run() -> void:
	await process_frame
	_hub = root.get_node("Community")

	# --- validacion: tipo, titulo y descripcion obligatorios, con topes ---
	_check("validacion: bug valido", _hub.validate_feedback("bug", "Titulo", "Descripcion") == "")
	_check("validacion: sugerencia valida", _hub.validate_feedback("suggestion", "T", "D") == "")
	_check("validacion: tipo desconocido", _hub.validate_feedback("otro", "T", "D") == "type")
	_check("validacion: titulo vacio", _hub.validate_feedback("bug", "   ", "D") == "title")
	_check("validacion: descripcion vacia", _hub.validate_feedback("bug", "T", "  ") == "description")
	_check("validacion: titulo largo",
			_hub.validate_feedback("bug", "x".repeat(_hub.TITLE_MAX + 1), "D") == "title_long")
	_check("validacion: descripcion larga",
			_hub.validate_feedback("bug", "T", "x".repeat(_hub.DESCRIPTION_MAX + 1)) == "description_long")
	_check("validacion: el limite exacto se acepta",
			_hub.validate_feedback("bug", "x".repeat(_hub.TITLE_MAX), "x".repeat(_hub.DESCRIPTION_MAX)) == "")

	# --- contrato del POST a feedback/{id} ---
	var payload: Dictionary = _hub.feedback_payload("bug", "  Se rompe  ", "  Al abrir  ", "uuid-1", 1234)
	_check("payload: tipo", payload.get("type") == "bug")
	_check("payload: textos recortados",
			payload.get("title") == "Se rompe" and payload.get("description") == "Al abrir")
	_check("payload: app fija", payload.get("app") == "POC")
	_check("payload: identidad de instalacion", payload.get("userId") == "uuid-1")
	_check("payload: estado pendiente", payload.get("status") == "pending")
	_check("payload: fecha del envio", payload.get("submittedAt") == 1234)
	_check("payload: sin campos de mas", payload.size() == 7, str(payload.keys()))

	# --- mis reportes: solo los de esta instalacion, del mas nuevo al mas viejo ---
	var feed := {
		"f1": {"type": "bug", "title": "Mio", "description": "d", "app": "POC", "userId": "u1",
				"status": "approved", "reply": "Arreglado", "submittedAt": 10},
		"f2": {"type": "suggestion", "title": "Otro", "description": "d", "app": "POC", "userId": "u2",
				"status": "pending", "submittedAt": 30},
		"f3": {"type": "bug", "title": "Mio viejo", "description": "d", "app": "POC", "userId": "u1",
				"status": "pending", "submittedAt": 5},
		"f4": "invalido",
	}
	var mine: Array = _hub.parse_my_reports(feed, "u1")
	_check("mis reportes: solo los mios", mine.size() == 2, str(mine.size()))
	_check("mis reportes: mas nuevos primero",
			mine.size() == 2 and str(mine[0].get("title")) == "Mio"
			and str(mine[1].get("title")) == "Mio viejo")
	_check("mis reportes: conserva estado y respuesta",
			mine.size() == 2 and mine[0].get("status") == "approved" and mine[0].get("reply") == "Arreglado")
	_check("mis reportes: lectura denegada degrada", _hub.parse_my_reports(null, "u1").is_empty())

	# --- ventana de feedback: controles del contrato y validacion sin red ---
	var dialog: AcceptDialog = load("res://ui/launcher/feedback_dialog.gd").new()
	root.add_child(dialog)
	await process_frame
	_check("ventana: ofrece error y sugerencia", dialog._type.item_count == 2)
	_check("ventana: los tipos son los del contrato",
			str(dialog._type.get_item_metadata(0)) == "bug" and str(dialog._type.get_item_metadata(1)) == "suggestion")
	_check("ventana: el titulo respeta el tope", dialog._title.max_length == _hub.TITLE_MAX)
	_check("ventana: el detalle es un campo multilinea editable",
			dialog._description is TextEdit and dialog._description.editable)
	dialog._submit.pressed.emit()
	await process_frame
	_check("ventana: enviar vacio avisa sin salir a la red",
			dialog._status.visible and dialog._status.text != "")

	# --- la region de cierre de la X no debe comerse el desplegable ---
	# Regresion: el tope generoso de la region (title_height * 1.5) entraba sobre el
	# desplegable y pulsar su flecha cerraba toda la ventana.
	dialog.popup_centered()
	await process_frame
	var dialog_theme: GDScript = load("res://ui/launcher/dialog_theme.gd")
	var region: Rect2 = dialog_theme._title_region(dialog)
	var overlap: Rect2 = region.intersection(dialog._type.get_global_rect())
	_check("ventana: la region de la X toca el desplegable", overlap.size != Vector2.ZERO,
			"region=%s tipo=%s" % [region, dialog._type.get_global_rect()])
	if overlap.size != Vector2.ZERO:
		var over := InputEventMouseButton.new()
		over.position = overlap.get_center()
		over.button_index = MOUSE_BUTTON_LEFT
		over.pressed = true
		dialog_theme._close_from_title(over, dialog)
		_check("ventana: pulsar el desplegable no cierra la ventana", dialog.visible)
	# Un punto de la region que no cae sobre ningun boton sigue cerrando (la X).
	var clear := InputEventMouseButton.new()
	clear.position = Vector2(region.end.x - 4.0, region.position.y + 4.0)
	clear.button_index = MOUSE_BUTTON_LEFT
	clear.pressed = true
	dialog_theme._close_from_title(clear, dialog)
	_check("ventana: pulsar la region de la X si cierra", not dialog.visible)

	# Un control que pise la barra de titulo no le gana a la X: en el menu de Android
	# "Crear .pck" cubria el punto de la X y, sin este orden, dejaba de cerrar.
	dialog.popup_centered()
	await process_frame
	var blocker := Button.new()
	dialog.add_child(blocker)
	blocker.position = Vector2(dialog.size.x - 50.0, 8.0)
	blocker.size = Vector2(40.0, 40.0)
	await process_frame
	var x_point := Vector2(dialog.size.x - 34.0, 32.0)
	_check("ventana: hay un control sobre el punto de la X",
			dialog_theme._over_button(dialog, x_point))
	var x_touch := InputEventMouseButton.new()
	x_touch.position = x_point
	x_touch.button_index = MOUSE_BUTTON_LEFT
	x_touch.pressed = true
	dialog_theme._close_from_title(x_touch, dialog)
	_check("ventana: la X cierra aunque un control pise la barra", not dialog.visible)
	blocker.queue_free()
	dialog.visible = false
	dialog.queue_free()

	print("OK (feedback)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)

