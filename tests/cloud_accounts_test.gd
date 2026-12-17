extends SceneTree
## Tests headless del puente de cuentas de Android y del formato del token de Drive.
## Uso: godot --headless --path . --script res://tests/cloud_accounts_test.gd
## Las llamadas Java (AccountManager) solo corren en un telefono con la cuenta de Google:
## aqui se prueban el parseo de cuentas, las decisiones de respaldo y el ida y vuelta
## del archivo de token.

const SCOPE_TYPE := "oauth2:https://www.googleapis.com/auth/drive.file"

var _fails := 0


## Puente falso de cuentas: responde peticiones sin Java ni telefono. Cada respuesta
## del arreglo llega por la senal, diferida como el callback real de AccountManager.
class FakeAccounts extends RefCounted:
	signal token_result(token: String, error: String)

	var answers: Array = []
	var requests := 0
	var listed := PackedStringArray()

	func list_accounts() -> PackedStringArray:
		return listed

	func request_token(_account_name: String, _interactive: bool) -> bool:
		requests += 1
		var answer: Dictionary = answers.pop_front() if not answers.is_empty() else {"token": "", "error": "timeout"}
		_answer.call_deferred(str(answer.get("token", "")), str(answer.get("error", "")))
		return true

	func _answer(token: String, error: String) -> void:
		token_result.emit(token, error)


## Plugin falso de autorizacion: mismo contrato que el de Android (authorize,
## cancelAuthorization y la senal authorization_result).
class FakeAuth extends RefCounted:
	signal authorization_result(request: int, token: String, error: String)

	var requests: Array = []
	var answers: Array = []

	func authorize(request: int, _interactive: bool, _rejected: String) -> void:
		requests.append(request)
		var answer: Dictionary = answers.pop_front() if not answers.is_empty() else {"token": "", "error": "timeout"}
		_answer.call_deferred(request, str(answer.get("token", "")), str(answer.get("error", "")))

	func cancelAuthorization(_request: int) -> void:
		pass

	func _answer(request: int, token: String, error: String) -> void:
		authorization_result.emit(request, token, error)


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


## La propiedad existe en el objeto (evita un error de script en RED).
func _has_prop(object: Object, property: String) -> bool:
	if object == null:
		return false
	for entry in object.get_property_list():
		if entry.name == property:
			return true
	return false


## El metodo acepta esa cantidad de argumentos (evita llamar de mas en RED).
func _accepts(object: Object, method: String, count: int) -> bool:
	for entry in object.get_method_list():
		if entry.name == method and entry.args.size() == count:
			return true
	return false


func _constant(script: Script, name: String) -> Variant:
	return script.get_script_constant_map().get(name)


func _run() -> void:
	await process_frame
	var cloud := root.get_node("CloudSync")
	var paths := root.get_node("Paths")

	# --- android_accounts.gd: cascaron fino, las llamadas Java viven aqui ---
	var file := "res://core/android_accounts.gd"
	_check("existe core/android_accounts.gd", ResourceLoader.exists(file))
	var Accounts: Script = load(file) if ResourceLoader.exists(file) else null
	if Accounts != null:
		_check("el tipo de cuenta es Google", _constant(Accounts, "ACCOUNT_TYPE") == "com.google")
		_check("pide el permiso drive.file", _constant(Accounts, "TOKEN_TYPE") == SCOPE_TYPE,
				str(_constant(Accounts, "TOKEN_TYPE")))
		var helper = Accounts.new()
		_check("en escritorio el puente Java no esta disponible",
				helper.has_method("bridge_available") and not helper.bridge_available())
		if helper.has_method("account_names"):
			var names: PackedStringArray = helper.account_names([
					"yugi@gmail.com", {"name": "kaiba@gmail.com"}, "yugi@gmail.com",
					{"name": "  "}, {}, "  joey@gmail.com  "])
			_check("parsea cuentas de objetos Java, diccionarios y textos",
					names == PackedStringArray(["yugi@gmail.com", "kaiba@gmail.com", "joey@gmail.com"]),
					str(names))
			_check("una lista vacia no inventa cuentas", helper.account_names([]).is_empty())
		else:
			_check("android_accounts expone account_names", false)
		if helper.has_method("link_route"):
			_check("una sola cuenta se usa directo", helper.link_route(true, 1, false) == "accounts")
			_check("varias cuentas se eligen", helper.link_route(true, 3, false) == "choose")
			_check("sin cuentas cae al codigo de dispositivo", helper.link_route(true, 0, true) == "device")
			_check("sin cuentas ni cliente no hay vinculo", helper.link_route(true, 0, false) == "unavailable")
			_check("sin puente Java cae al codigo de dispositivo", helper.link_route(false, 0, true) == "device")
		else:
			_check("android_accounts expone link_route", false)
		if helper.has_method("token_from_bundle"):
			var token: Dictionary = helper.token_from_bundle("ya", true, 7, "x")
			_check("el token manda sobre el resto", token.token == "ya" and token.error == "", str(token))
			_check("un intent pide consentimiento",
					helper.token_from_bundle("", true, 0, "").error == "intent")
			_check("el mensaje de Google manda sobre el codigo",
					helper.token_from_bundle("", false, 7, "Unknown").error == "Unknown")
			_check("el codigo de error se conserva", helper.token_from_bundle("", false, 7, "").error == "error_7")
			_check("sin datos no se inventa un token", helper.token_from_bundle("", false, 0, "").error == "error_0")
		else:
			_check("android_accounts expone token_from_bundle", false)
		var seen := {}
		helper.token_result.connect(func(token: String, error: String) -> void:
			seen.merge({"token": token, "error": error}))
		_check("sin puente Java la peticion avisa en vez de quedarse muda",
				not helper.request_token("yugi@gmail.com", true) and seen.get("error") == "unavailable", str(seen))

	# --- CloudSync: sin Java en escritorio no se usa el flujo de cuentas ---
	_check("CloudSync expone uses_android_accounts", cloud.has_method("uses_android_accounts"))
	if cloud.has_method("uses_android_accounts"):
		_check("en escritorio no usa las cuentas de Android", not cloud.uses_android_accounts())
	_check("CloudSync expone uses_android_auth", cloud.has_method("uses_android_auth"))
	if cloud.has_method("uses_android_auth"):
		_check("en escritorio no usa el plugin de Android", not cloud.uses_android_auth())
	_check("CloudSync expone _android_error", cloud.has_method("_android_error"))
	if cloud.has_method("_android_error"):
		var consent: String = cloud._android_error("consent_required")
		_check("el consentimiento pendiente pide reconectar", consent.contains("Drive"), consent)
		var timeout: String = cloud._android_error("timeout")
		_check("el timeout se explica", timeout != consent and timeout.contains("tiempo"), timeout)
		var status: String = cloud._android_error("status_16")
		_check("un error de Google conserva el codigo", status.contains("status_16"), status)
	_check("CloudSync expone la lista de cuentas", _has_prop(cloud, "android_accounts"))
	if _has_prop(cloud, "android_accounts"):
		_check("al inicio no hay cuentas para elegir", cloud.android_accounts.is_empty())

	# --- CloudSync: formato del token (la segunda linea recuerda la cuenta) ---
	_check("CloudSync expone token_text", cloud.has_method("token_text"))
	_check("CloudSync expone parse_token_text", cloud.has_method("parse_token_text"))
	if cloud.has_method("token_text") and cloud.has_method("parse_token_text"):
		_check("el token de TV no lleva prefijo", cloud.token_text("refresh", "tv") == "refresh")
		_check("el token de escritorio conserva su prefijo",
				cloud.token_text("refresh", "desktop") == "desktop:refresh")
		_check("el token de Android guarda cuenta y permiso",
				cloud.token_text("permiso-1", "android", "yugi@gmail.com") == "android:permiso-1\nyugi@gmail.com")
		var parsed: Dictionary = cloud.parse_token_text("android:permiso-1\nyugi@gmail.com")
		_check("parsea el token de Android con su cuenta",
				parsed.get("client") == "android" and parsed.get("token") == "permiso-1"
				and parsed.get("account_name") == "yugi@gmail.com", str(parsed))
		var legacy: Dictionary = cloud.parse_token_text("android:permiso-viejo")
		_check("un token Android viejo no inventa cuenta",
				legacy.get("client") == "android" and legacy.get("token") == "permiso-viejo"
				and legacy.get("account_name") == "", str(legacy))
		var desktop: Dictionary = cloud.parse_token_text("desktop:refresh-2")
		_check("parsea el token de escritorio",
				desktop.get("client") == "desktop" and desktop.get("token") == "refresh-2", str(desktop))

	# --- CloudSync: consentimiento y reintentos (con un puente falso, sin telefono) ---
	_check("CloudSync expone consent_step", cloud.has_method("consent_step"))
	if cloud.has_method("consent_step"):
		_check("con la pantalla de Google abierta se espera", cloud.consent_step(0, false) == "wait")
		_check("de vuelta se repite la peticion", cloud.consent_step(0, true) == "retry")
		_check("las rondas de consentimiento se agotan", cloud.consent_step(3, true) == "give_up")

	_check("CloudSync expone _android_token", _accepts(cloud, "_android_token", 2))
	if _accepts(cloud, "_android_token", 2):
		var direct := FakeAccounts.new()
		direct.answers = [{"token": "", "error": "consent_shown"}, {"token": "tok-2", "error": ""}]
		cloud._android_accounts = direct
		cloud._resumed = true
		var linked_result: Dictionary = await cloud._android_token("yugi@gmail.com", true)
		_check("tras el consentimiento se repite y llega el token",
				linked_result.get("token") == "tok-2" and direct.requests == 2,
				"%s (%d)" % [linked_result, direct.requests])

		var waiting := FakeAccounts.new()
		waiting.answers = [{"token": "", "error": "consent_shown"}, {"token": "tok-3", "error": ""}]
		cloud._android_accounts = waiting
		cloud._resumed = false
		var resume := create_timer(0.3)
		resume.timeout.connect(func() -> void: cloud._resumed = true)
		var waited: Dictionary = await cloud._android_token("yugi@gmail.com", true)
		_check("espera a volver de la pantalla de consentimiento y repite",
				waited.get("token") == "tok-3" and waiting.requests == 2,
				"%s (%d)" % [waited, waiting.requests])

		var missing := FakeAccounts.new()
		missing.answers = [{"token": "", "error": "account_missing"}]
		cloud._android_accounts = missing
		var failed: Dictionary = await cloud._android_token("yugi@gmail.com", false)
		_check("una cuenta ausente no se reintenta", failed.get("error") == "account_missing"
				and missing.requests == 1, "%s (%d)" % [failed, missing.requests])

		var several := FakeAccounts.new()
		several.listed = PackedStringArray(["yugi@gmail.com", "kaiba@gmail.com"])
		cloud._android_accounts = several
		cloud._android_account_name = ""
		cloud.detail = ""
		var migrated: bool = await cloud._ensure_account_token("")
		_check("con varias cuentas no se migra a ciegas", not migrated and cloud.detail != "", cloud.detail)

		cloud._android_accounts = null
		cloud._android_account_name = ""
		cloud._resumed = true
		cloud.detail = ""

	# --- CloudSync: contrato con el plugin de Android (con un plugin falso) ---
	_check("CloudSync expone _authorize_android", _accepts(cloud, "_authorize_android", 2))
	if _accepts(cloud, "_authorize_android", 2):
		var auth := FakeAuth.new()
		auth.answers = [{"token": "tok-1", "error": ""}]
		cloud._android_auth = auth
		var granted: Dictionary = await cloud._authorize_android(true)
		_check("el plugin entrega su token", granted.get("token") == "tok-1", str(granted))
		_check("la peticion lleva un id", auth.requests.size() == 1 and int(auth.requests[0]) > 0, str(auth.requests))
		var denied := FakeAuth.new()
		denied.answers = [{"token": "", "error": "cancelled"}]
		cloud._android_auth = denied
		var rejected: Dictionary = await cloud._authorize_android(true)
		_check("un consentimiento cancelado se informa", rejected.get("error") == "cancelled", str(rejected))
		cloud._android_auth = null

	# --- CloudSync: ida y vuelta del archivo de token ---
	_check("CloudSync recuerda la cuenta de Google del token", _has_prop(cloud, "_android_account_name"))
	var previous_dir: String = paths.storage_dir
	var temp := OS.get_environment("TEMP").path_join("poc-cloud-accounts-test")
	DirAccess.make_dir_recursive_absolute(temp)
	paths.storage_dir = temp
	cloud._forget_session()
	if _accepts(cloud, "_store_token", 3):
		_check("guarda el token de Android con su cuenta", cloud._store_token("permiso-1", "android", "yugi@gmail.com"))
		cloud.reload()
		_check("relee el token de Android",
				cloud._token_client == "android" and cloud._android_account == "permiso-1",
				"%s/%s" % [cloud._token_client, cloud._android_account])
		_check("relee la cuenta de Google", cloud._android_account_name == "yugi@gmail.com",
				str(cloud._android_account_name))
		_check("la sesion queda vinculada", cloud.linked())
	else:
		_check("_store_token acepta la cuenta de Google", false)
	# Un token Android anterior al puente (solo permiso de Drive) sigue leyendose.
	cloud._forget_session()
	var token_file := FileAccess.open_encrypted_with_pass(cloud._token_path(), FileAccess.WRITE, cloud._token_key())
	token_file.store_string("android:permiso-viejo")
	token_file.close()
	cloud.reload()
	_check("un token Android viejo sigue vinculado",
			cloud._token_client == "android" and cloud._android_account == "permiso-viejo")
	if _has_prop(cloud, "_android_account_name"):
		_check("sin cuenta recordada no se inventa una", cloud._android_account_name == "")
	if _accepts(cloud, "_store_token", 2):
		cloud._forget_session()
		cloud._store_token("refresh-1", "desktop")
		cloud.reload()
		_check("el token de escritorio se mantiene",
				cloud._token_client == "desktop" and cloud._refresh_token == "refresh-1")
	cloud._forget_session()
	paths.storage_dir = previous_dir
	cloud.reload()
	DirAccess.remove_absolute(temp)

	# --- CloudSync: sincronizacion de entrada y jugar sin conexion (como el remake) ---
	_check("CloudSync expone start_launcher_sync", cloud.has_method("start_launcher_sync"))
	_check("CloudSync expone retry_entry_sync", cloud.has_method("retry_entry_sync"))
	_check("CloudSync expone play_offline", cloud.has_method("play_offline") and cloud.has_method("can_play_offline"))
	if cloud.has_method("start_launcher_sync") and cloud.has_method("play_offline"):
		var save_data := root.get_node("SaveData")
		var saved_data: Dictionary = save_data.data
		var saved_error: String = save_data.persistence_error
		var saved_token: String = cloud._refresh_token
		var saved_android: String = cloud._android_account
		var saved_client: String = cloud._token_client
		_check("la entrada espera 12 s", int(cloud._entry_timeout_ms) == 12000, str(cloud._entry_timeout_ms))
		cloud._refresh_token = ""
		cloud._android_account = ""
		cloud._reset_entry_sync()
		cloud.start_launcher_sync()
		_check("sin vincular no arranca la sincronizacion de entrada", not cloud._entry_sync_started)
		cloud._refresh_token = "tok"
		cloud._entry_sync_started = true
		cloud._entry_sync_complete = false
		cloud._set_state("error", "fallo de prueba")
		save_data.data = {"launcher": {}}
		save_data.persistence_error = ""
		_check("con la entrada pendiente se bloquea el juego", cloud.blocks_game_entry())
		_check("con la entrada fallida se puede jugar sin conexion", cloud.can_play_offline())
		cloud.play_offline()
		_check("jugar sin conexion desbloquea el juego",
				cloud.offline_for_session and not cloud.blocks_game_entry())
		cloud._notification(Node.NOTIFICATION_APPLICATION_RESUMED)
		_check("volver de segundo plano no relanza la sincronizacion", not cloud._busy)
		cloud._refresh_token = saved_token
		cloud._android_account = saved_android
		cloud._token_client = saved_client
		cloud._reset_entry_sync()
		cloud._set_state("off")
		save_data.data = saved_data
		save_data.persistence_error = saved_error

	print("OK (cloud accounts tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
