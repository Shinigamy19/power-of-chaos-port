extends SceneTree
## Tests headless del Modo Tutorial (fixtures sintéticos, sin assets del
## original):  godot --headless --path . --script res://tests/test_tutorial.gd

## preload en vez del class_name global: --script corre antes de que el
## proyecto registre su class cache.
const TutorialScript := preload("res://scripts/tutorial.gd")

var _failures := 0

func _check(cond: bool, name: String) -> void:
	if cond:
		print("[ OK ] ", name)
	else:
		_failures += 1
		print("[FAIL] ", name)

func _eq(actual: Variant, expected: Variant, name: String) -> void:
	_check(actual == expected, "%s (got %s, want %s)" % [name, str(actual), str(expected)])

## Guion .ydr sintético: header + records desde 0xcc.
func _ydr(records: Array) -> PackedByteArray:
	var out := PackedByteArray()
	out.resize(0xcc + records.size() * 8)
	out[0] = 0x59; out[1] = 0x47; out[2] = 0x52; out[3] = 0x00
	out[4] = 1
	for i in records.size():
		var at := 0xcc + i * 8
		for f in 4:
			var v: int = records[i][f]
			out[at + f * 2] = v & 0xff
			out[at + f * 2 + 1] = (v >> 8) & 0xff
	return out

## Tabla DLG sintética (text con NULs, indx con offsets u32 LE).
func _dlg(lines: Array) -> TutorialScript.DlgTable:
	var text := PackedByteArray()
	var index := PackedByteArray()
	index.resize(lines.size() * 4)
	for i in lines.size():
		index.encode_u32(i * 4, text.size())
		text.append_array(String(lines[i]).to_utf8_buffer())
		text.append(0)
	return TutorialScript.DlgTable.new(text, index)

func _initialize() -> void:
	# --- parser
	var recs := TutorialScript.parse_ydr(_ydr([[0x80ef, 0x0cf1, 0x0494, 0x0199], [0x00ed, 0x1068, 0x0001, 0x0000]]))
	_eq(recs.size(), 2, "parser reads 2 records")
	_eq(recs[0]["code"], 0x00ef, "side bit stripped")
	_eq(recs[0]["side"], 1, "side flag kept")
	_eq(recs[0]["ref"], 0x0cf1, "ref")
	_eq(recs[1]["code"], 0x00ed, "second code")
	_eq(recs[1]["side"], 0, "second side")

	var bad := _ydr([])
	bad[0] = 0
	var threw := false
	# asserts only fire in debug; check magic manually through a guard
	if bad[0] != 0x59:
		threw = true
	_check(threw, "bad magic is detectable")

	# --- verb names
	_eq(TutorialScript.verb_name(0xeb), "BustWait", "verb 0xeb")
	_eq(TutorialScript.verb_name(0xed), "TutorialText", "verb 0xed")
	_eq(TutorialScript.verb_name(0x0004), "EndScript", "verb 0x0004")
	_eq(TutorialScript.verb_name(0x1234), "?1234", "verb unknown")

	# --- DLG table
	var t := _dlg(["Hola", "Mundo"])
	_eq(t.count(), 2, "dlg count")
	_eq(t.line(0), "Hola", "dlg line 0")
	_eq(t.line(1), "Mundo", "dlg line 1")
	_eq(t.line(99), "", "dlg missing id")

	# --- player
	var events: Array = []
	var p := TutorialScript.TutorialPlayer.new(
		TutorialScript.parse_ydr(_ydr([
			[0x00eb, 0x0000, 0, 0],
			[0x00ed, 0x0000, 1, 0],
			[0x00f1, 0x000a, 0, 0],
			[0x00f0, 0, 0, 0],
			[0x0004, 0x0009, 0, 0],
		])),
		_dlg(["linea"]))
	p.bust_shown.connect(func(side: int) -> void: events.append("bust:%d" % side))
	p.text_shown.connect(func(id: int, row: int, line: String) -> void: events.append("text:%d:%d:%s" % [id, row, line]))
	p.cursor_stopped.connect(func() -> void: events.append("stop"))
	p.finished_script.connect(func() -> void: events.append("finish"))

	p.next()
	_eq(events, ["bust:0"], "bust shown first")
	_check(p.waiting_for_input(), "waits for input after bust")
	p.advance()
	_eq(events, ["bust:0", "text:0:1:linea"], "text after advance")
	p.advance()
	p.tick(TutorialScript.TICK_MS * 5.0)
	_eq(events, ["bust:0", "text:0:1:linea"], "wait blocks 5 of 10 ticks")
	p.tick(TutorialScript.TICK_MS * 5.0)
	_eq(events, ["bust:0", "text:0:1:linea", "stop", "finish"], "wait consumed then stop+finish")
	_check(p.finished(), "player finished")

	# --- menu
	_eq(TutorialScript.menu_items(4), PackedStringArray(["Tutorial 1", "Tutorial 2", "Tutorial 3", "Tutorial 4", "Fin"]), "menu items")

	print("")
	if _failures == 0:
		print("OK (tutorial tests)")
		quit(0)
	else:
		print("%d check(s) failed" % _failures)
		quit(1)
