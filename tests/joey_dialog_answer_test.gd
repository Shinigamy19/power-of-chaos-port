extends SceneTree
## La ventana OK de Joey contesta 1 (43f630 deja +0x10 = 1 y 43e280 lo pasa a 5bfcc0):
## efectos como la Flauta del Dragon (587f90) siguen eligiendo carta solo si a558b4 queda
## distinto de 0. El adaptador debe conservar ese valor y el de las demas ventanas.
## Uso: godot --headless --path . --script res://tests/joey_dialog_answer_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _run() -> void:
	await process_frame
	var adapter = load("res://ui/duel/joey_presentation_adapter.gd").new(CardTables.new())
	adapter.dialog_open = {"type": 0}
	_check("la ventana OK contesta 1", adapter._native_answer(0) == 1, str(adapter._native_answer(0)))
	adapter.dialog_open = {"type": 2}
	_check("el menu de opciones conserva la respuesta", adapter._native_answer(0) == 0)
	adapter.dialog_open = {"type": 3}
	_check("la eleccion conserva la respuesta", adapter._native_answer(2) == 2)
	adapter.dialog_open = {}
	_check("sin ventana conserva la respuesta", adapter._native_answer(5) == 5)
	print("OK (joey dialog answer)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
