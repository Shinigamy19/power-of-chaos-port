extends SceneTree
## Pruebas sin interfaz del reporte de errores (autoload/error_logger.gd): limpieza de
## rutas y nombres, clave de deduplicacion, tope de la cola y severidad. Nunca envia.
## Uso: godot --headless --path . --script res://tests/error_logger_test.gd

var _fails := 0
## Se resuelve en tiempo de ejecución: los autoloads aún no existen al compilar el test.
var _errors: Variant


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _run() -> void:
	await process_frame
	_errors = root.get_node("ErrorLogger")

	# --- limpieza: rutas absolutas y nombre de usuario fuera del reporte ---
	var windows: String = _errors.scrub("Fallo en C:\\Users\\ana\\juego\\a.gd:10", "ana")
	_check("scrub: quita la ruta de Windows", not windows.contains("C:\\Users") and not windows.contains("ana"), windows)
	var posix: String = _errors.scrub("Fallo en /home/ana/juego/a.gd:10", "ana")
	_check("scrub: quita la ruta POSIX", not posix.contains("/home/ana") and not posix.contains("ana"), posix)
	_check("scrub: conserva res://", _errors.scrub("res://ui/launcher/launcher.gd:10", "ana") == "res://ui/launcher/launcher.gd:10")
	var name_only: String = _errors.scrub("La usuaria ana no puede abrir", "ana")
	_check("scrub: quita el nombre de usuario", not name_only.contains("ana"), name_only)
	_check("scrub: sin nombre no falla", _errors.scrub("texto", "") == "texto")
	_check("scrub: acepta acentos", _errors.scrub("Error en C:\\Users\\Jose\\ñandú.gd", "Jose") \
			== "Error en <path>")

	# --- cola: deduplicada por mensaje+stack y con tope ---
	var queue: Array = []
	for i in 25:
		queue = _errors.enqueue(queue, {"title": "E%d" % i, "description": "d"})
	_check("cola: tope de 20", queue.size() == _errors.MAX_QUEUE, str(queue.size()))
	_check("cola: conserva los ultimos",
			queue.size() == _errors.MAX_QUEUE and str(queue[-1].get("title")) == "E24"
			and str(queue[0].get("title")) == "E5")
	_check("cola: descarta repetidos", _errors.enqueue(queue, {"title": "E24", "description": "d"}).size() == _errors.MAX_QUEUE)
	_check("cola: clave mensaje+stack",
			_errors.entry_key({"title": "A", "description": "B"}) == _errors.entry_key({"title": "A", "description": "B"})
			and _errors.entry_key({"title": "A", "description": "B"}) != _errors.entry_key({"title": "A", "description": "C"}))

	# --- severidad segun el tipo de error del motor (Logger.ErrorType) ---
	_check("severidad: error de script", _errors.severity_for(2) == "high")
	_check("severidad: advertencia", _errors.severity_for(1) == "low")
	_check("severidad: desconocida no rompe", _errors.severity_for(99) == "medium")

	# --- captura real del Logger del motor (sin dejar que el proceso la persista) ---
	_errors._enabled = true
	push_error("prueba de captura del hub")
	_check("captura: el Logger del motor llega a la cola", _errors._pending.size() == 1, str(_errors._pending.size()))
	_errors._pending.clear()
	_errors._enabled = false

	print("OK (error logger)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
