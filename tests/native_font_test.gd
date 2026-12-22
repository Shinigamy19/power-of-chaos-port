extends SceneTree
## Tipografia de letras del original (FUN_0051b890): Arial en occidente y MS Gothic en
## japones, la misma regla que ya sigue el port en tutorial_overlay/card_list/deck_editor.
## Uso: godot --headless --path . --script res://tests/native_font_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _run() -> void:
	var west := NativeFont.faces("s")
	var japan := NativeFont.faces("j")
	_check("occidente usa Arial primero", west.size() > 0 and west[0] == "Arial", str(west))
	_check("japones usa MS Gothic primero", japan.size() > 0 and japan[0] == "MS Gothic", str(japan))
	_check("japones no pide Arial", not japan.has("Arial"))
	_check("ambas listas terminan en sans-serif de reserva",
			west[west.size() - 1] == "sans-serif" and japan[japan.size() - 1] == "sans-serif")
	for lang in ["e", "g", "f", "i", "p"]:
		_check("idioma %s sigue en Arial" % lang, NativeFont.faces(lang)[0] == "Arial")
	_check("faces japones coincide con la constante", japan == PackedStringArray(NativeFont.JAPANESE))
	var font := NativeFont.letters("j", 700) as SystemFont
	_check("letters arma la cara japonesa", font != null and font.font_names.size() > 0 and font.font_names[0] == "MS Gothic")
	_check("letters respeta el peso", font != null and font.font_weight == 700)
	var plain := NativeFont.letters("s") as SystemFont
	_check("letters por defecto es normal", plain != null and plain.font_weight == 400)
	var mono := PackedStringArray(["Courier New", "Liberation Mono", "monospace"])
	_check("faces_with_base conserva la base occidental", NativeFont.faces_with_base("s", mono) == mono)
	_check("faces_with_base en japones usa MS Gothic", NativeFont.faces_with_base("j", mono)[0] == "MS Gothic")
	print("OK (native font)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
