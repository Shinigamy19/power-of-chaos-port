extends RefCounted
## Puente delgado a android.accounts.AccountManager para vincular Drive con la cuenta de
## Google que ya esta abierta en el telefono, sin plugin nativo. Solo las llamadas Java
## viven aqui: el parseo de cuentas y las decisiones son funciones puras que las pruebas
## headless si pueden ejecutar (las Java solo corren en un telefono).
##
## Mantenimiento (Google Cloud Console): debe existir un cliente OAuth de tipo "Android"
## con el paquete de la app (com.shinigamy19.poc) y la huella SHA-1 del certificado que
## firma el APK; depuracion y release son clientes distintos. Sin ese cliente Google
## rechaza la autorizacion de la cuenta del telefono. El permiso GET_ACCOUNTS ya no
## muestra cuentas en Android 8+: el usuario las concede desde el selector del sistema
## (AccountManager.newChooseAccountIntent), que es lo que abre request_account_access().
##
## El token se pide con el tipo "oauth2:<permiso>" y se entrega por la interfaz
## AccountManagerCallback, implementada desde GDScript con create_sam_callback (Godot 4.8).
## El callback llega en el hilo principal, asi que se puede tocar GDScript sin riesgo.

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
			_manager = _runtime.getApplicationContext().getSystemService("account")
	return _manager


## Nombres de las cuentas Google visibles para la app. Puede quedar vacio hasta que el
## usuario conceda acceso desde el selector del sistema.
func list_accounts() -> PackedStringArray:
	var manager := _manager_instance()
	if manager == null:
		return PackedStringArray()
	var accounts: Variant = manager.getAccountsByType(ACCOUNT_TYPE)
	return account_names(accounts if accounts is Array else [])


func find_account(account_name: String) -> Object:
	var manager := _manager_instance()
	if manager == null:
		return null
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
	if not available() or account_name == "":
		return false
	var account := find_account(account_name)
	if account == null:
		return false
	if _callback == null:
		var receive := func(future: Object) -> void: _on_future(future)
		_callback = _java.create_sam_callback("android.accounts.AccountManagerCallback", receive)
		if _callback == null:
			return false
	_pending_account = account
	var activity: Variant = _runtime.getActivity() if interactive else null
	_manager_instance().getAuthToken(account, TOKEN_TYPE, null, activity, _callback, null)
	return true


## Olvida el token en AccountManager para que la proxima peticion emita uno nuevo.
func invalidate(token: String) -> void:
	var manager := _manager_instance()
	if manager != null and token != "":
		manager.invalidateAuthToken(ACCOUNT_TYPE, token)


## Callback de AccountManager (hilo principal). future.getResult() trae el Bundle con
## "authtoken" o el Intent de consentimiento.
func _on_future(future: Object) -> void:
	var bundle: Variant = future.getResult() if future != null else null
	var exception: Object = _java.get_exception()
	if exception != null:
		var text := str(exception.toString()).to_lower()
		token_result.emit("", "cancelled" if text.contains("cancel") else "exception")
		return
	if not bundle is Object:
		token_result.emit("", "exception")
		return
	# getParcelable en vez de get: el puente resuelve antes el Object.get() de Godot.
	var intent: Variant = bundle.getParcelable(KEY_INTENT)
	if intent != null:
		token_result.emit("", "consent_required")
		return
	var token_value: Variant = bundle.getString(KEY_AUTHTOKEN)
	var token: String = token_value if token_value is String else ""
	if token == "":
		var message_value: Variant = bundle.getString(KEY_ERROR_MESSAGE)
		var message: String = message_value if message_value is String else ""
		token_result.emit("", message if message != "" else "error_%d" % int(bundle.getInt(KEY_ERROR_CODE)))
		return
	_pending_account = null
	token_result.emit(token, "")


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
