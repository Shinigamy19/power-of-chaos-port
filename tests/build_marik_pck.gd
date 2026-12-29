extends SceneTree
## Construye el .pck de un mod a partir de su carpeta de datos, con la raiz
## res://mods/<id> que monta el launcher al arrancar.
##
## Sin argumentos construye el de Marik; cualquier campo se pasa por linea de
## comandos (detras de "--"):
##   --script res://tests/build_marik_pck.gd -- \
##       --folder="C:/.../PoC Data/mods/<id>" \
##       --out="C:/.../artifacts/mods/<id>.pck" \
##       --root="res://mods/<id>"

const DEFAULT_OUT := "C:/Users/erosd/OneDrive/Documentos/GitHub/artifacts/mods/marik.pck"
const DEFAULT_FOLDER := "C:/Users/erosd/OneDrive/Documentos/GitHub/PoC Data/mods/marik"
const DEFAULT_ROOT := "res://mods/marik"


func _init() -> void:
	_run.call_deferred()


## Valor de "--<name>=..." entre los argumentos de usuario, o `fallback`.
func _arg(name: String, fallback: String) -> String:
	var prefix := "--%s=" % name
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with(prefix):
			return arg.substr(prefix.length())
	return fallback


func _run() -> void:
	var folder := _arg("folder", DEFAULT_FOLDER)
	var out := _arg("out", DEFAULT_OUT)
	var root := _arg("root", DEFAULT_ROOT)
	var ModPack: GDScript = load("res://core/mod_pack.gd")
	var progress := {}
	var started := Time.get_ticks_msec()
	var err: String = ModPack.build(folder, out, root, progress)
	print("BUILD err=[", err, "] total=", progress.get("total", 0),
			" done=", progress.get("done", 0), " ms=", Time.get_ticks_msec() - started)
	if err != "":
		quit(1)
		return
	var info: Dictionary = ModPack.inspect(out)
	print("INSPECT ok=", info.get("ok"), " root=", info.get("root"),
			" files=", info.get("files"), " error=", info.get("error"))
	print("INVENTORY ", info.get("inventory", {}))
	quit(0 if bool(info.get("ok")) else 1)
