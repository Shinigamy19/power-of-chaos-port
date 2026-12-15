extends RefCounted
## Puente delgado a android.accounts.AccountManager para vincular Drive con la cuenta de
## Google que ya esta abierta en el telefono, sin plugin nativo. Solo las llamadas Java
## viven aqui: el parseo de cuentas y las decisiones son funciones puras que las pruebas
## headless si pueden ejecutar (las Java solo corren en un telefono).
##
## Mantenimiento (Google Cloud Console): debe existir un cliente OAuth de tipo "Android"
## con el paquete de la app (com.shinigamy19.poc) y la huella SHA-1 del certificado que
## firma el APK; depuracion y release son clientes distintos. Ese cliente debe vivir en el
## mismo proyecto que el de escritorio: con drive.file la app solo ve los archivos que creó,
## y compartir proyecto es lo que deja pasar la partida entre PC y teléfono. Si la pantalla
## de consentimiento está en modo prueba, la cuenta del jugador debe figurar entre los
## usuarios de prueba. Sin ese cliente Google rechaza la autorización de la cuenta del
## teléfono. El permiso GET_ACCOUNTS ya no muestra cuentas en Android 8+: el usuario las
## concede desde el selector del sistema (AccountManager.newChooseAccountIntent), que es
## lo que abre request_account_access().
##
## El token se pide con el tipo "oauth2:<permiso>" y se entrega por la interfaz
## AccountManagerCallback, implementada desde GDScript con create_sam_callback.
## El callback llega en el hilo principal, asi que se puede tocar GDScript sin riesgo.
## Si Google pide consentimiento devuelve un Intent: se abre su pantalla y CloudSync
## repite la peticion al volver (GDScript no recibe onActivityResult).

signal token_result(token: String, error: String)

const ACCOUNT_TYPE := "com.google"
const SCOPE := "https://www.googleapis.com/auth/drive.file"
const TOKEN_TYPE := "oauth2:" + SCOPE
const KEY_AUTHTOKEN := "authtoken"
const KEY_INTENT := "intent"
const KEY_ERROR_CODE := "errorCode"
const KEY_ERROR_MESSAGE := "errorMessage"

var _java: Object
var _runtime: Object
var _manager_class: Object
var _manager: Object
var _callback: Object
## La cuenta Java se mantiene referenciada mientras la peticion esta en curso.
var _pending_account: Object
## La peticion interactiva puede abrir la pantalla de consentimiento de Google.
var _interactive := false


## El puente Java solo existe en Android (y este build lo trae, como el importador).
static func bridge_available() -> bool:
	return OS.has_feature("android") and Engine.has_singleton("JavaClassWrapper") \
			and Engine.has_singleton("AndroidRuntime")


func available() -> bool:
	if not bridge_available():
		return false
	if _java == null:
		_java = Engine.get_singleton("JavaClassWrapper")
		_runtime = Engine.get_singleton("AndroidRuntime")
	return _java != null and _runtime != null


func _manager_instance() -> Object:
	if _manager == null and available():
		_manager_class = _java.wrap("android.accounts.AccountManager")
		if _manager_class != null:
			# getSystemService evita el choque de nombres con Object.get() del puente.
			var context: Variant = _runtime.getApplicationContext() if _runtime != null else null
			if context != null:
				_manager = context.getSystemService("account")
	return _manager


## Olvida la ultima excepcion del puente: no debe decidir el resultado de esta peticion.
func _clear_exception() -> void:
	if _java != null and _java.has_method("clear_exception"):
		_java.clear_exception()


func _fail(error: String) -> void:
	token_result.emit("", error)


## Nombres de las cuentas Google visibles para la app. Puede quedar vacio hasta que el
## usuario conceda acceso desde el selector del sistema.
func list_accounts() -> PackedStringArray:
	var manager := _manager_instance()
	if manager == null:
		return PackedStringArray()
	_clear_exception()
	var accounts: Variant = manager.getAccountsByType(ACCOUNT_TYPE)
	return account_names(accounts if accounts is Array else [])


func find_account(account_name: String) -> Object:
	var manager := _manager_instance()
	if manager == null:
		return null
	_clear_exception()
	var accounts: Variant = manager.getAccountsByType(ACCOUNT_TYPE)
	for entry: Variant in accounts if accounts is Array else []:
		if entry is Object and str(entry.get("name")) == account_name:
			return entry
	return null


## Abre el selector de cuentas del sistema. Al elegir, Android deja esa cuenta visible
## para la app: es la via que reemplaza al permiso GET_ACCOUNTS desde Android 8.
func request_account_access() -> bool:
	var manager := _manager_instance()
	var activity: Variant = _runtime.getActivity() if _runtime != null else null
	if manager == null or activity == null:
		return false
	_clear_exception()
	var intent: Variant = _manager_class.newChooseAccountIntent(null, null,
			PackedStringArray([ACCOUNT_TYPE]), true, null, null, null, null)
	if intent == null:
		return false
	activity.startActivity(intent)
	return _java.get_exception() == null


## Pide el token OAuth de una cuenta. El resultado llega por token_result.
## interactive abre la pantalla de consentimiento de Google (necesita la Activity);
## en segundo plano nunca se muestra UI: si hiciera falta, devuelve consent_required.
func request_token(account_name: String, interactive := true) -> bool:
	if not available():
		_fail("unavailable")
		return false
	var account := find_account(account_name) if account_name != "" else null
	if account == null:
		_fail("account_missing")
		return false
	if _callback == null:
		var receive := func(future: Object) -> void: _on_future(future)
		_callback = _java.create_sam_callback("android.accounts.AccountManagerCallback", receive)
		if _callback == null:
			_fail("unavailable")
			return false
	var manager := _manager_instance()
	if manager == null:
		_fail("unavailable")
		return false
	_pending_account = account
	_interactive = interactive
	_clear_exception()
	if interactive:
		var activity: Variant = _runtime.getActivity()
		if activity != null:
			# La variante con Activity es la unica que puede mostrar la pantalla de Google.
			manager.getAuthToken(account, TOKEN_TYPE, null, activity, _callback, null)
			return true
	# Sin Activity: la variante booleana (false) nunca abre UI por su cuenta.
	manager.getAuthToken(account, TOKEN_TYPE, null, false, _callback, null)
	return true


## Olvida el token en AccountManager para que la proxima peticion emita uno nuevo.
func invalidate(token: String) -> void:
	var manager := _manager_instance()
	if manager != null and token != "":
		_clear_exception()
		manager.invalidateAuthToken(ACCOUNT_TYPE, token)


## Callback de AccountManager (hilo principal). future.getResult() trae el Bundle con
## "authtoken", el Intent de consentimiento o el error.
func _on_future(future: Object) -> void:
	if future == null:
		_fail("exception")
		return
	var bundle: Variant = future.getResult()
	var exception: Object = _java.get_exception()
	if exception != null:
		_clear_exception()
		_pending_account = null
		var text := str(exception.toString()).to_lower()
		_fail("cancelled" if text.contains("cancel") else "exception")
		return
	if not bundle is Object:
		_pending_account = null
		_fail("exception")
		return
	# getParcelable/getString en vez de get: el puente resuelve antes el Object.get() de Godot.
	var intent: Variant = bundle.getParcelable(KEY_INTENT)
	var token_value: Variant = bundle.getString(KEY_AUTHTOKEN)
	var message_value: Variant = bundle.getString(KEY_ERROR_MESSAGE)
	var outcome := token_from_bundle(token_value if token_value is String else "",
			intent != null, int(bundle.getInt(KEY_ERROR_CODE)),
			message_value if message_value is String else "")
	if outcome.error == "intent":
		var activity: Variant = _runtime.getActivity() if _interactive and _runtime != null else null
		if activity != null:
			# Google pide aceptar el acceso: se abre su pantalla y CloudSync repite la
			# peticion al volver a la app.
			activity.startActivity(intent)
			_interactive = false
			token_result.emit("", "consent_shown")
			return
		_pending_account = null
		_fail("consent_required")
		return
	_pending_account = null
	token_result.emit(str(outcome.token), str(outcome.error))


## Bundle de AccountManager -> {token, error}. "intent" significa que Google pide
## consentimiento antes de entregar el token; el resto se conserva para explicarlo.
static func token_from_bundle(token: String, has_intent: bool, error_code := 0, error_message := "") -> Dictionary:
	if token != "":
		return {"token": token, "error": ""}
	if has_intent:
		return {"token": "", "error": "intent"}
	if error_message != "":
		return {"token": "", "error": error_message}
	if error_code != 0:
		return {"token": "", "error": "error_%d" % error_code}
	return {"token": "", "error": "error_0"}


## Nombres unicos de una lista de cuentas. Acepta JavaObjects (campo Account.name),
## diccionarios {"name": ...} o textos, para poder probarlo headless.
static func account_names(entries: Array) -> PackedStringArray:
	var names := PackedStringArray()
	for entry: Variant in entries:
		var value := ""
		if entry is String:
			value = entry
		elif entry is Dictionary:
			value = str(entry.get("name", ""))
		elif entry is Object:
			var name: Variant = entry.get("name")
			value = name if name is String else ""
		value = value.strip_edges()
		if value != "" and not names.has(value):
			names.append(value)
	return names


## Que hacer al vincular en Android: usar la unica cuenta, pedir que elija,
## seguir con el codigo de dispositivo o no ofrecer nada.
static func link_route(bridge: bool, account_count: int, device_code: bool) -> String:
	if bridge:
		if account_count == 1:
			return "accounts"
		if account_count > 1:
			return "choose"
	return "device" if device_code else "unavailable"
