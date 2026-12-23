extends Node
## Hub compartido ShiniNotify (Firebase RTDB): anuncios, feedback e identidad de
## instalación. Solo REST público: `announcements` se lee sin auth, `feedback` y
## `errors` se escriben sin auth, y la lectura de `feedback` es solo del panel (401),
## así que "mis reportes" degrada en vez de fallar.
##
## Contrato fijado por la app SN (panel) y compartido por los ports:
##   announcements/{id}: { title, body, titleI18n?, bodyI18n?, targetApp, active, createdAt }
##   feedback/{id}: { type, title, description, app, userId, status, submittedAt }
##   errors/{id}: { app, title, description, deviceInfo, severity, status, submittedBy, submittedAt }

const APP_SOURCE := "POC"
const HUB_BASE := "https://shininotify-default-rtdb.firebaseio.com"
const HEADERS := ["User-Agent: PowerOfChaos-Hub/1.0", "Accept: application/json"]
## Sección propia en content.cfg (Paths.settings_path()), compartida con ErrorLogger.
const SECTION := "hub"
const INSTALL_KEY := "install_id"
const DISMISSED_KEY := "dismissed_announcements"
const TITLE_MAX := 120
const DESCRIPTION_MAX := 4000
const FEEDBACK_TYPES := ["bug", "suggestion"]
const TIMEOUT := 20
const BODY_LIMIT := 4 * 1024 * 1024
## Idioma del port (una letra, Assets.lang) al código ISO de los mapas titleI18n y
## bodyI18n del hub (los mismos códigos que usa la app SN al traducir).
const LANG_CODES := {"s": "es", "e": "en", "g": "de", "f": "fr", "i": "it", "j": "ja", "p": "pt"}

var _get_http := HTTPRequest.new()
var _post_http := HTTPRequest.new()
var _get_busy := false
var _install_id := ""


func _ready() -> void:
	# Mismo patrón que CardTranslations: timeout, tope de cuerpo, hilos y el nodo
	# agregado al autoload para que HTTPRequest tenga árbol.
	for http: HTTPRequest in [_get_http, _post_http]:
		http.timeout = TIMEOUT
		http.body_size_limit = BODY_LIMIT
		http.use_threads = true
		add_child(http)


# --- contrato puro (testeable sin red) ------------------------------------------------------

static func hub_url(path: String) -> String:
	return "%s/%s" % [HUB_BASE, path.strip_edges().trim_prefix("/")]


## Código ISO del idioma activo, con inglés como caída.
static func lang_code(lang: String) -> String:
	return str(LANG_CODES.get(lang, "en"))


## UUID v4 generado con bytes aleatorios del motor (instancia única por instalación).
static func new_uuid() -> String:
	var bytes := Crypto.new().generate_random_bytes(16)
	if bytes.size() != 16:
		return ""
	bytes[6] = (bytes[6] & 0x0f) | 0x40  # versión 4
	bytes[8] = (bytes[8] & 0x3f) | 0x80  # variante RFC 4122
	var hex := bytes.hex_encode()
	return "%s-%s-%s-%s-%s" % [hex.substr(0, 8), hex.substr(8, 4), hex.substr(12, 4),
			hex.substr(16, 4), hex.substr(20, 12)]


## Lee announcements.json: descarta entradas que no cumplen el contrato.
static func parse_announcements(data: Variant) -> Array:
	var out := []
	if not data is Dictionary:
		return out
	for id: Variant in data:
		var entry: Variant = data[id]
		if not entry is Dictionary:
			continue
		var title := str(entry.get("title", "")).strip_edges()
		if title.is_empty() or not entry.get("body", "") is String:
			continue
		out.append({
			"id": str(id),
			"title": title,
			"body": str(entry.get("body", "")),
			"titleI18n": _text_map(entry.get("titleI18n")),
			"bodyI18n": _text_map(entry.get("bodyI18n")),
			"targetApp": str(entry.get("targetApp", "")),
			"active": entry.get("active") == true,
			"createdAt": int(entry.get("createdAt", 0)),
		})
	return out


## targetApp es una lista separada por comas: ALL alcanza a todas las apps.
static func targets_app(target_app: String, app := APP_SOURCE) -> bool:
	for part in target_app.split(","):
		var value := part.strip_edges().to_upper()
		if value == "ALL" or value == app.to_upper():
			return true
	return false


## Anuncios activos, dirigidos a esta app y no descartados, del más nuevo al más viejo.
static func filter_announcements(items: Array, dismissed: Array, app := APP_SOURCE) -> Array:
	var seen := {}
	var out := []
	for item: Variant in items:
		if not item is Dictionary or not bool(item.get("active", false)):
			continue
		var id := str(item.get("id", ""))
		if id.is_empty() or seen.has(id) or dismissed.has(id):
			continue
		if not targets_app(str(item.get("targetApp", "")), app):
			continue
		seen[id] = true
		out.append(item)
	out.sort_custom(func(a: Dictionary, b: Dictionary) -> bool:
		return int(a.get("createdAt", 0)) > int(b.get("createdAt", 0)))
	return out


## Texto del anuncio en el idioma pedido, con el texto base como caída.
static func localized(item: Dictionary, code: String) -> Dictionary:
	var title := str(item.get("title", ""))
	var body := str(item.get("body", ""))
	var title_map: Variant = item.get("titleI18n", {})
	var body_map: Variant = item.get("bodyI18n", {})
	if title_map is Dictionary and not str(title_map.get(code, "")).is_empty():
		title = str(title_map[code])
	if body_map is Dictionary and not str(body_map.get(code, "")).is_empty():
		body = str(body_map[code])
	return {"title": title, "body": body}


## Set de ids descartados guardado en la ConfigFile: solo textos, sin repetidos.
static func normalize_dismissed(value: Variant) -> Array:
	var out: Array = []
	if not value is Array and not value is PackedStringArray:
		return out
	for entry: Variant in value:
		if not entry is String:
			continue
		var id := str(entry).strip_edges()
		if id.is_empty() or out.has(id):
			continue
		out.append(id)
	return out


## Motivo por el que el formulario no se puede enviar, o "" si es válido.
static func validate_feedback(type: String, title: String, description: String) -> String:
	if type not in FEEDBACK_TYPES:
		return "type"
	var clean_title := title.strip_edges()
	if clean_title.is_empty():
		return "title"
	if clean_title.length() > TITLE_MAX:
		return "title_long"
	var clean_description := description.strip_edges()
	if clean_description.is_empty():
		return "description"
	if clean_description.length() > DESCRIPTION_MAX:
		return "description_long"
	return ""


static func feedback_payload(type: String, title: String, description: String,
		user_id: String, submitted_at: int) -> Dictionary:
	return {
		"type": type,
		"title": title.strip_edges(),
		"description": description.strip_edges(),
		"app": APP_SOURCE,
		"userId": user_id,
		"status": "pending",
		"submittedAt": submitted_at,
	}


## Mis reportes dentro de feedback.json (si la lectura fue permitida), del más nuevo
## al más viejo, con el estado y la respuesta del panel.
static func parse_my_reports(data: Variant, user_id: String) -> Array:
	var out := []
	if not data is Dictionary or user_id.is_empty():
		return out
	for id: Variant in data:
		var entry: Variant = data[id]
		if not entry is Dictionary or str(entry.get("userId", "")) != user_id:
			continue
		out.append({
			"id": str(id),
			"type": str(entry.get("type", "")),
			"title": str(entry.get("title", "")),
			"description": str(entry.get("description", "")),
			"status": str(entry.get("status", "")),
			"reply": str(entry.get("reply", "")),
			"submittedAt": int(entry.get("submittedAt", 0)),
		})
	out.sort_custom(func(a: Dictionary, b: Dictionary) -> bool:
		return int(a.get("submittedAt", 0)) > int(b.get("submittedAt", 0)))
	return out


static func now_msec() -> int:
	return int(Time.get_unix_time_from_system() * 1000.0)


static func _text_map(value: Variant) -> Dictionary:
	var out := {}
	if not value is Dictionary:
		return out
	for key: Variant in value:
		var text := str(value[key])
		if not str(key).is_empty() and not text.is_empty():
			out[str(key)] = text
	return out


# --- identidad y preferencias (ConfigFile) --------------------------------------------------

## Id anónimo de esta instalación: se genera una vez y queda en [hub] install_id.
func install_id() -> String:
	if not _install_id.is_empty():
		return _install_id
	var config := _config()
	var stored := str(config.get_value(SECTION, INSTALL_KEY, ""))
	if stored.is_empty():
		stored = new_uuid()
		config.set_value(SECTION, INSTALL_KEY, stored)
		_save(config)
	_install_id = stored
	return _install_id


func dismissed_announcements() -> Array:
	return normalize_dismissed(_config().get_value(SECTION, DISMISSED_KEY, []))


## Persiste el id para no volver a mostrarlo en el próximo arranque.
func dismiss_announcement(id: String) -> void:
	if id.is_empty():
		return
	var config := _config()
	var ids := normalize_dismissed(config.get_value(SECTION, DISMISSED_KEY, []))
	if ids.has(id):
		return
	ids.append(id)
	config.set_value(SECTION, DISMISSED_KEY, ids)
	_save(config)


func _config() -> ConfigFile:
	var config := ConfigFile.new()
	config.load(Paths.settings_path())
	return config


func _save(config: ConfigFile) -> void:
	var error := config.save(Paths.settings_path())
	if error != OK:
		push_warning("Hub settings could not be saved: %s" % error_string(error))


# --- red (REST del hub) ---------------------------------------------------------------------

## GET de un nodo público. Devuelve {ok, data}: ok distingue una respuesta válida de
## una red caída, para que un nodo vacío (null) no se confunda con un error.
func _get_json(path: String) -> Dictionary:
	if _get_busy:
		return {"ok": false, "data": null}
	_get_busy = true
	var result := {"ok": false, "data": null}
	if _get_http.request(hub_url(path), HEADERS) == OK:
		var response: Array = await _get_http.request_completed
		if int(response[0]) == HTTPRequest.RESULT_SUCCESS and int(response[1]) == 200:
			result = {"ok": true, "data": JSON.parse_string((response[3] as PackedByteArray).get_string_from_utf8())}
	_get_busy = false
	return result


func _post_json(path: String, payload: Dictionary) -> bool:
	var headers := HEADERS.duplicate()
	headers.append("Content-Type: application/json")
	var body := JSON.stringify(payload).to_utf8_buffer()
	if _post_http.request_raw(hub_url(path), PackedStringArray(headers), HTTPClient.METHOD_POST, body) != OK:
		return false
	var response: Array = await _post_http.request_completed
	return int(response[0]) == HTTPRequest.RESULT_SUCCESS and int(response[1]) in [200, 201]


## Anuncios del hub ya validados (sin filtrar: ver filter_announcements).
func fetch_announcements() -> Array:
	var response: Dictionary = await _get_json("announcements.json")
	return parse_announcements(response.get("data") if response.get("ok", false) else null)


## Anuncios que corresponden mostrar ahora (activos, de esta app, no descartados).
func pending_announcements() -> Array:
	var items: Array = await fetch_announcements()
	return filter_announcements(items, dismissed_announcements())


## POST a feedback.json. Devuelve {ok, error}: error es la clave de validación o "network".
func submit_feedback(type: String, title: String, description: String) -> Dictionary:
	var problem := validate_feedback(type, title, description)
	if not problem.is_empty():
		return {"ok": false, "error": problem}
	var sent: bool = await _post_json("feedback.json",
			feedback_payload(type, title, description, install_id(), now_msec()))
	return {"ok": sent, "error": "" if sent else "network"}


## Mis reportes: la lectura de feedback es solo del panel (401), así que ok=false
## deja la ventana en un estado neutro en vez de fallar.
func fetch_my_reports() -> Dictionary:
	var response: Dictionary = await _get_json("feedback.json")
	if not response.get("ok", false):
		return {"ok": false, "reports": []}
	return {"ok": true, "reports": parse_my_reports(response.get("data"), install_id())}
