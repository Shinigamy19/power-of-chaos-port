extends Node
## Autoload que reporta errores del motor y de los scripts al hub ShiniNotify.
##
## El Logger del motor entrega los errores desde cualquier hilo: acá solo se copian a una
## cola en memoria protegida por Mutex. El hilo principal (en _process) los limpia, los
## deduplica, los guarda en content.cfg (tope MAX_QUEUE) y los envía de a uno por HTTP,
## como máximo MAX_SENDS por arranque. Una entrada se borra solo cuando el POST responde
## bien; si falla, queda para el próximo arranque. El reporte nunca reporta sus propios
## fallos (guard) y nunca bloquea: el envío es asíncrono.

const MAX_QUEUE := 20
const MAX_SENDS := 5
const SECTION := "hub"
const QUEUE_KEY := "error_queue"
const HUB_PATH := "errors.json"
const TIMEOUT := 20
const BODY_LIMIT := 256 * 1024
const TITLE_LIMIT := 160
const TEXT_LIMIT := 4000

var _mutex := Mutex.new()
var _pending: Array = []
var _enabled := false
var _http: HTTPRequest
var _sending := false
var _stop := false
var _sends := 0
var _guard := false
var _sink: ErrorSink


## Puente entre el Logger del motor y este autoload; puede correr en otros hilos.
class ErrorSink extends Logger:
	var reporter: Node

	func _init(target: Node) -> void:
		reporter = target

	## Los mensajes normales (prints) no se reportan: solo los errores.
	func _log_message(_message: String, _error: bool) -> void:
		pass

	func _log_error(function: String, file: String, line: int, code: String, rationale: String,
			_editor_notify: bool, error_type: int, script_backtraces: Array[ScriptBacktrace]) -> void:
		reporter.capture(function, file, line, code, rationale, error_type, script_backtraces)


func _init() -> void:
	_sink = ErrorSink.new(self)
	OS.add_logger(_sink)


func _ready() -> void:
	# En el editor y en las pruebas headless no se reporta nada: evita enviar los
	# errores provocados a propósito por las pruebas y escribir en el content.cfg real.
	_enabled = not Engine.is_editor_hint() and DisplayServer.get_name() != "headless"
	if not _enabled:
		return
	_http = HTTPRequest.new()
	_http.timeout = TIMEOUT
	_http.body_size_limit = BODY_LIMIT
	_http.use_threads = true
	add_child(_http)


func _exit_tree() -> void:
	if _sink != null:
		OS.remove_logger(_sink)
		_sink = null


## Entrada del Logger del motor (puede venir de otro hilo): solo copia a la cola.
func capture(function: String, file: String, line: int, code: String, rationale: String,
		error_type: int, backtraces: Array) -> void:
	if not _enabled or _guard:
		return
	if error_type == 1:  # Logger.ErrorType.ERROR_TYPE_WARNING: una advertencia no es un error.
		return
	if file.replace("\\", "/").ends_with("autoload/error_logger.gd"):
		return
	var message := rationale.strip_edges()
	if message.is_empty():
		message = code.strip_edges()
	var stack := backtrace_text(backtraces)
	if not stack.is_empty():
		message += "\n" + stack
	var location := short_file(file)
	var entry := {
		"title": ("%s: %s" % [function, location] if not function.is_empty() else location).substr(0, TITLE_LIMIT),
		"description": scrub(message).substr(0, TEXT_LIMIT),
		"deviceInfo": device_info(),
		"severity": severity_for(error_type),
		"submittedAt": int(Time.get_unix_time_from_system() * 1000.0),
	}
	_mutex.lock()
	_pending.append(entry)
	_mutex.unlock()


func _process(_delta: float) -> void:
	if not _enabled or _sending:
		return
	_mutex.lock()
	var fresh: Array = _pending
	_pending = []
	_mutex.unlock()
	if not fresh.is_empty():
		_flush(fresh)


## Persiste lo nuevo y envía lo pendiente: el tope de envíos y el corte por error valen
## por arranque, así que una red caída no se reintenta en cada fotograma.
func _flush(fresh: Array) -> void:
	_sending = true
	_guard = true
	var queue := _load_queue()
	for entry: Variant in fresh:
		if entry is Dictionary:
			queue = enqueue(queue, entry)
	_save_queue(queue)
	_guard = false
	while not _stop and _sends < MAX_SENDS and not queue.is_empty():
		var sent: bool = await _post(queue[0])
		if not sent:
			_stop = true
			break
		_sends += 1
		queue.pop_front()
		_guard = true
		_save_queue(queue)
		_guard = false
	_sending = false


func _post(entry: Dictionary) -> bool:
	if _http == null:
		return false
	_guard = true
	var payload := {
		"app": Community.APP_SOURCE,
		"title": str(entry.get("title", "")),
		"description": str(entry.get("description", "")),
		"deviceInfo": str(entry.get("deviceInfo", "")),
		"severity": str(entry.get("severity", "medium")),
		"status": "approved",
		"submittedBy": Community.install_id(),
		"submittedAt": int(entry.get("submittedAt", 0)),
	}
	var body := JSON.stringify(payload).to_utf8_buffer()
	var error := _http.request_raw(Community.hub_url(HUB_PATH),
			PackedStringArray(["Content-Type: application/json", "Accept: application/json"]),
			HTTPClient.METHOD_POST, body)
	_guard = false
	if error != OK:
		return false
	var response: Array = await _http.request_completed
	return int(response[0]) == HTTPRequest.RESULT_SUCCESS and int(response[1]) in [200, 201]


func _load_queue() -> Array:
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	var value: Variant = config.get_value(SECTION, QUEUE_KEY, [])
	var queue := []
	if value is Array:
		for entry: Variant in value:
			if entry is Dictionary and entry.has("title") and entry.has("description"):
				queue.append(entry)
	return queue


func _save_queue(queue: Array) -> void:
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	config.set_value(SECTION, QUEUE_KEY, queue)
	config.save(Paths.settings_path())


# --- contrato puro (testeable sin red) ------------------------------------------------------

## Quita rutas absolutas y el nombre de usuario del texto antes de salir del equipo.
## Los res:// se conservan: son relativos al proyecto y ayudan a ubicar el error.
static func scrub(text: String, user_name := "") -> String:
	var clean := text
	for pattern in ["\\b[A-Za-z]:[\\\\/][^\\s\"'()\\[\\]]*",
			"(?:/home|/Users|/root|/tmp|/var|/opt|/mnt|/media)/[^\\s\"'()\\[\\]]*",
			"~[\\\\/][^\\s\"'()\\[\\]]*"]:
		clean = _replace(clean, pattern, "<path>")
	var name := user_name.strip_edges()
	if name.length() >= 3:
		clean = _replace(clean, "(?i)\\Q%s\\E" % name, "<user>")
	return clean


static func _replace(text: String, pattern: String, replacement: String) -> String:
	var regex := RegEx.new()
	if regex.compile(pattern) != OK:
		return text
	return regex.sub(text, replacement, true)


## Nombre corto del archivo: res:// queda relativo al proyecto; una ruta absoluta, solo
## su último tramo (nunca el nombre de usuario).
static func short_file(file: String) -> String:
	var path := file.replace("\\", "/")
	if path.begins_with("res://"):
		return path.trim_prefix("res://")
	return path.get_file()


## Plataforma y versión del motor: contexto técnico del reporte, sin datos personales.
static func device_info() -> String:
	return "%s %s · Godot %s" % [OS.get_name(), OS.get_version(), Engine.get_version_info().string]


## Texto del stack que acompaña al error (vacío en builds de release por defecto).
static func backtrace_text(backtraces: Array) -> String:
	var lines := PackedStringArray()
	for backtrace: Variant in backtraces:
		if not backtrace is ScriptBacktrace:
			continue
		for index in backtrace.get_frame_count():
			lines.append("  at %s (%s:%d)" % [backtrace.get_frame_function(index),
					backtrace.get_frame_file(index), backtrace.get_frame_line(index)])
	return "\n".join(lines)


## Severidad del panel (low/medium/high/critical) según Logger.ErrorType:
## 0 error, 1 advertencia, 2 script, 3 shader.
static func severity_for(error_type: int) -> String:
	match error_type:
		1:
			return "low"
		2:
			return "high"
		3:
			return "medium"
		_:
			return "medium"


## Clave de deduplicación: mensaje + stack (título y detalle ya limpios).
static func entry_key(entry: Dictionary) -> String:
	return "%s\n%s" % [str(entry.get("title", "")), str(entry.get("description", ""))]


## Agrega sin repetir (misma clave) y recorta la cola a MAX_QUEUE, descartando lo viejo.
static func enqueue(queue: Array, entry: Dictionary) -> Array:
	var key := entry_key(entry)
	for existing: Variant in queue:
		if existing is Dictionary and entry_key(existing) == key:
			return queue
	var next := queue.duplicate()
	next.append(entry)
	while next.size() > MAX_QUEUE:
		next.pop_front()
	return next
