extends SceneTree
## Tests headless del puente de cuentas de Android y del formato del token de Drive.
## Uso: godot --headless --path . --script res://tests/cloud_accounts_test.gd
## Las llamadas Java (AccountManager) solo corren en un telefono con la cuenta de Google:
## aqui se prueban el parseo de cuentas, las decisiones de respaldo y el ida y vuelta
## del archivo de token.

const SCOPE_TYPE := "oauth2:https://www.googleapis.com/auth/drive.file"

var _fails := 0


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

	# --- CloudSync: sin Java en escritorio no se usa el flujo de cuentas ---
	_check("CloudSync expone uses_android_accounts", cloud.has_method("uses_android_accounts"))
	if cloud.has_method("uses_android_accounts"):
		_check("en escritorio no usa las cuentas de Android", not cloud.uses_android_accounts())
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

	print("OK (cloud accounts tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
