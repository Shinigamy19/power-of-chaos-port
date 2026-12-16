extends SceneTree
## Visor de cementerio (duel_graveyard_view.gd): lee la pila de la memoria del
## motor en orden inverso (la cima primero), scrollea con arrastre y se cierra
## tocando fuera. Se siembran entradas en la memoria del duelo real, sin
## jugarlo. Uso: godot --headless --path . --script res://tests/graveyard_view_test.gd

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


func _deck(data_dir: String, game: String) -> Dictionary:
	var path := data_dir.path_join("%s/file/starter_deck.json" % game)
	var parsed: Variant = JSON.parse_string(FileAccess.get_file_as_string(path))
	if not parsed is Dictionary:
		return {}
	return {"main": PackedInt32Array(parsed.get("main", [])),
			"side": PackedInt32Array(parsed.get("side", [])),
			"fusion": PackedInt32Array(parsed.get("fusion", []))}


func _seed_grave(duel: Duel, p: int, ids: Array[int]) -> void:
	duel.m.set_u8(DuelMem.pl(p) + DuelMem.P_GRAVE_N, ids.size())
	for slot in ids.size():
		duel.m.set_u16(DuelMem.pl(p) + DuelMem.P_GRAVE + slot * 4, duel.cards.index_of(ids[slot]))


func _run() -> void:
	await process_frame
	var paths := root.get_node("Paths")
	var base := _deck(paths.data_dir, "yugi")
	_check("mazo original disponible", base.get("main", PackedInt32Array()).size() >= 40)
	if base.is_empty():
		_finish()
		return
	var duel := Duel.create(paths.data_dir, "yugi")
	_check("motor de duelo creado", duel != null)
	if duel == null:
		_finish()
		return
	duel.start_normal([base, base], 0, 424242)
	_check("cementerio vacio al empezar", DuelCardTable.pile_cards(duel, 0, DuelMem.LOC_GRAVE).is_empty())

	var ids: Array[int] = [base.main[0], base.main[1], base.main[2]]
	_seed_grave(duel, 0, ids)
	_check("pile_cards lee la memoria en orden de slots",
			DuelCardTable.pile_cards(duel, 0, DuelMem.LOC_GRAVE) == ids,
			str(DuelCardTable.pile_cards(duel, 0, DuelMem.LOC_GRAVE)))
	_check("el cementerio rival no se contamina",
			DuelCardTable.pile_cards(duel, 1, DuelMem.LOC_GRAVE).is_empty())

	var view = load("res://ui/duel/duel_graveyard_view.gd").new()
	root.add_child(view)
	view.setup(null, duel, "yugi", 0)
	await process_frame
	_check("el visor muestra la cima primero", view._cards == [ids[2], ids[1], ids[0]], str(view._cards))
	var grid: Rect2 = view._grid_rect()
	_check("el toque en la primera celda encuentra esa carta", view._card_at(grid.position + Vector2(4, 4)) == 0)
	_check("fuera del panel no hay carta", view._card_at(Vector2(10, 10)) == -1)

	var many: Array[int] = []
	for i in 30:
		many.append(ids[i % ids.size()])
	_seed_grave(duel, 0, many)
	view._refresh_cards(true)
	_check("con 30 cartas el contenido desborda", view._max_off() > 0.0, str(view._max_off()))
	view._offset = 99999.0
	view._refresh_cards(true)
	_check("el scroll se acota al contenido", is_equal_approx(view._offset, view._max_off()))

	view._offset = 0.0
	view._press(grid.get_center())
	view._drag_to(grid.get_center() + Vector2(0, -120))
	_check("arrastrar hacia arriba scrollea", view._offset > 0.0, str(view._offset))
	view._release(grid.get_center() + Vector2(0, -120))
	view._press(Vector2(10, 10))
	await process_frame
	await process_frame
	_check("tocar fuera del panel cierra el visor", not is_instance_valid(view))
	_finish()


func _finish() -> void:
	print("OK (graveyard view)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
