class_name TutorialScript
extends RefCounted
## Modo Tutorial: parser de guiones .ydr, tabla de textos DLG y player de
## presentación. Espejo GDScript de power-of-chaos-web/src/tutorial.ts y
## power-of-chaos-android/.../TutorialScript.kt.
##
## Formato .ydr (REA 2026-11-29, Yugi_Pc.exe; ver tools/decode/replay_trace.py
## del port web): magic 'YGR\0'; records de 8 bytes desde 0xca (si
## u32@0xc6 == 0x105) o 0xcc: (u16 code, u16 ref, u16 param, u16 extra);
## bit 0x8000 de code = lado.

const YDR_MAGIC := [0x59, 0x47, 0x52, 0x00]

## Duración de un tick en ms: el bucle del original corre a 30 fps
## (REA: límite en 0x5aa180 = 0x1e, loop 0x40c140).
const TICK_MS := 1000.0 / 30.0

## Lee los registros de un guion .ydr.
static func parse_ydr(bytes: PackedByteArray) -> Array:
	assert(bytes.size() >= 0xcc, "ydr too short")
	for i in 4:
		assert(bytes[i] == YDR_MAGIC[i], "bad ydr magic")
	var start := 0xca if bytes.decode_u32(0xc6) == 0x105 else 0xcc
	var count := (bytes.size() - start) / 8
	var out := []
	out.resize(count)
	for i in count:
		var at := start + i * 8
		var raw := bytes.decode_u16(at)
		out[i] = {
			"code": raw & 0x7fff,
			"side": 1 if (raw & 0x8000) != 0 else 0,
			"ref": bytes.decode_u16(at + 2),
			"param": bytes.decode_u16(at + 4),
			"extra": bytes.decode_u16(at + 6),
		}
	return out

## Nombre del verbo (log/debug), hex si no está mapeado.
static func verb_name(code: int) -> String:
	match code:
		0xeb: return "BustWait"
		0xec: return "ClearFlags"
		0xed: return "TutorialText"
		0xef: return "MoveTo"
		0xf0: return "StopMove"
		0xf1: return "WaitTicks"
		0xf2: return "PanelState"
		0xf3: return "WaitCondition"
		0x0004: return "EndScript"
	return "?%04x" % code

## Items del menú: los N tutoriales + "Fin".
static func menu_items(count: int) -> PackedStringArray:
	var out := PackedStringArray()
	for i in range(1, count + 1):
		out.append("Tutorial %d" % i)
	out.append("Fin")
	return out


## Tabla de diálogos del original: `dlg_indxspa.bin` son offsets u32 a
## `dlg_textspa.bin` (strings cp1252 terminadas en NUL; L43).
class DlgTable:
	extends RefCounted
	var _text: PackedByteArray
	var _index: PackedByteArray

	func _init(text: PackedByteArray, index: PackedByteArray) -> void:
		_text = text
		_index = index

	func count() -> int:
		return _index.size() / 4

	## Línea `id` (cp1252), "" si el id no existe.
	func line(id: int) -> String:
		if id < 0 or id >= count():
			return ""
		var start := _index.decode_u32(id * 4)
		if start >= _text.size():
			return ""
		var end := start
		while end < _text.size() and _text[end] != 0:
			end += 1
		var out := ""
		for i in range(start, end):
			out += _cp1252_char(_text[i])
		return out

	## Rango especial 0x80-0x9f de cp1252 (el resto es latin-1).
	const CP1252_SPECIAL := {
		0x80: "\u20ac", 0x82: "\u201a", 0x83: "\u0192", 0x84: "\u201e", 0x85: "\u2026",
		0x86: "\u2020", 0x87: "\u2021", 0x88: "\u02c6", 0x89: "\u2030", 0x8a: "\u0160",
		0x8b: "\u2039", 0x8c: "\u0152", 0x8e: "\u017d", 0x91: "\u2018", 0x92: "\u2019",
		0x93: "\u201c", 0x94: "\u201d", 0x95: "\u2022", 0x96: "\u2013", 0x97: "\u2014",
		0x98: "\u02dc", 0x99: "\u2122", 0x9a: "\u0161", 0x9b: "\u203a", 0x9c: "\u0153",
		0x9e: "\u017e", 0x9f: "\u0178",
	}

	static func _cp1252_char(b: int) -> String:
		if CP1252_SPECIAL.has(b):
			return CP1252_SPECIAL[b]
		return String.chr(b)


## Player: ejecuta el guion paso a paso. Texto y bustup esperan `advance()`;
## `tick()` consume las esperas de tiempo. Emite señales para la UI.
class TutorialPlayer:
	extends RefCounted
	signal bust_shown(side: int)
	signal text_shown(id: int, row: int, line: String)
	signal cursor_moved(x: int, y: int, ticks: int, side: int)
	signal cursor_stopped()
	signal cleared()
	signal panel_state(ref: int, param: int)
	signal finished_script()

	var _records: Array
	var _table: DlgTable
	var _index := 0
	var _timer := 0.0
	var _busy := false

	func _init(records: Array, table: DlgTable) -> void:
		_records = records
		_table = table

	func finished() -> bool:
		return _index >= _records.size()

	func waiting_for_input() -> bool:
		return _busy

	## Ejecuta registros hasta el próximo paso que espera.
	func next() -> void:
		while not finished() and not _busy and _timer <= 0.0:
			_run_one()

	func _run_one() -> void:
		var r: Dictionary = _records[_index]
		_index += 1
		match int(r["code"]):
			0xeb:
				bust_shown.emit(1 if int(r["ref"]) == 1 else 0)
				_busy = true
			0xed:
				text_shown.emit(int(r["ref"]), int(r["param"]), _table.line(int(r["ref"])))
				_busy = true
			0xef:
				cursor_moved.emit(int(r["ref"]), int(r["param"]), int(r["extra"]), int(r["side"]))
			0xf0:
				cursor_stopped.emit()
			0xf1:
				_timer = float(r["ref"])
			0xec:
				cleared.emit()
			0xf2:
				panel_state.emit(int(r["ref"]), int(r["param"]))
			0xf3:
				_busy = true
			0x0004:
				finished_script.emit()
				_index = _records.size()

	## Consume ms; al agotar la espera sigue el guion.
	func tick(ms: float) -> void:
		if _busy or finished():
			return
		if _timer > 0.0:
			_timer -= ms / TICK_MS
			if _timer > 0.0:
				return
			_timer = 0.0
		next()

	## Clic del jugador: libera el paso que esperaba.
	func advance() -> void:
		if not _busy:
			return
		_busy = false
		next()
