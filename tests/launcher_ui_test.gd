extends SceneTree
## Tests headless de la interfaz del launcher adaptada a power-of-chaos-godot.
## Uso: godot --headless --path . --script res://tests/launcher_ui_test.gd

var _fails := 0
var _godot_ui_consts := {}


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool, detail := "") -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s%s" % ["OK" if ok else "FAIL", name, "" if detail == "" else " (" + detail + ")"])


## La propiedad existe y se reporta como check (así el RED no corta el test).
func _check_prop(name: String, object: Object, property: String) -> bool:
	var ok := _has_prop(object, property)
	_check(name, ok)
	return ok


## La constante existe en el script del objeto.
func _has_const(object: Object, constant: String) -> bool:
	return object != null and object.get_script() != null \
			and object.get_script().get_script_constant_map().has(constant)


## Una propiedad existe en el objeto (evita un error de script en RED).
func _has_prop(object: Object, property: String) -> bool:
	if object == null:
		return false
	for entry in object.get_property_list():
		if entry.name == property:
			return true
	return false


func _press(button: Object) -> void:
	if button != null and button.has_signal("pressed"):
		button.emit_signal("pressed")


func _run() -> void:
	await process_frame
	var game := root.get_node("Game")
	var launcher: Node = load("res://ui/launcher/launcher.gd").new()
	root.add_child(launcher)
	for i in 3:
		await process_frame

	# --- placas de juego y ENTRAR (columna centrada de la referencia) ---
	if _check_prop("launcher expone _plates", launcher, "_plates"):
		_check("3 placas de juego", launcher._plates.size() == 3, str(launcher._plates.size()))
		for i in launcher._plates.size():
			_check("placa %d con el título del juego" % i,
					launcher._plates[i].text == game.TITLES[game.GAMES[i]],
					launcher._plates[i].text)
	_check("launcher expone _enter como Button", _has_prop(launcher, "_enter") and launcher._enter is Button)
	_check("launcher expone _tools y _corner", _has_prop(launcher, "_tools") and _has_prop(launcher, "_corner"))

	# --- tema por juego: la placa seleccionada se ilumina con su acento ---
	if _check_prop("launcher expone _theme(index)", launcher, "_selected_index") \
			and _has_const(launcher, "THEMES") and launcher.has_method("_select_game"):
		launcher._select_game(1)
		await process_frame
		_check("la selección en la placa 1", launcher._selected_index == 1, str(launcher._selected_index))
		_check("sin arte el fondo usa el color del tema",
				launcher._fallback_background()[0] == launcher.THEMES[1]["top"].darkened(0.85),
				str(launcher._fallback_background()[0]))
		var accent: Color = launcher.THEMES[1]["accent"]
		var lit: StyleBoxFlat = launcher._plates[1].get_theme_stylebox("normal")
		var dark: StyleBoxFlat = launcher._plates[0].get_theme_stylebox("normal")
		_check("la placa elegida usa el acento de su tema", lit.bg_color == accent, str(lit.bg_color))
		_check("las otras placas quedan oscuras", dark.bg_color != accent, str(dark.bg_color))
		var tool: StyleBoxFlat = launcher._tool_settings.get_theme_stylebox("normal")
		_check("las herramientas siguen el tema del juego", tool.bg_color == launcher.THEMES[1]["top"], str(tool.bg_color))
		_check("el borde de las herramientas usa el color del tema", tool.border_color == launcher.THEMES[1]["edge"], str(tool.border_color))
		var corner_style: StyleBoxFlat = launcher._corner_info.get_theme_stylebox("normal")
		_check("la esquina sigue el tema del juego", corner_style.bg_color == launcher.THEMES[1]["top"], str(corner_style.bg_color))
		var exit_style: StyleBoxFlat = launcher._exit_button.get_theme_stylebox("normal")
		_check("salir sigue el tema del juego", exit_style.bg_color == launcher.THEMES[1]["top"], str(exit_style.bg_color))
		_check("el panel de ajustes sigue el tema del juego",
				launcher._controls.accent == launcher.THEMES[1]["accent"], str(launcher._controls.accent))
		var dialog_palette = load("res://ui/launcher/dialog_theme.gd")
		_check("las ventanas siguen el tema del juego",
				dialog_palette.edge() == launcher.THEMES[1]["edge"], str(dialog_palette.edge()))

	# --- sonido: la placa de sonido conmuta el silencio del launcher ---
	if _check_prop("launcher expone _tool_sound", launcher, "_tool_sound"):
		var was_muted: bool = launcher._controls.muted
		var label_rest: String = launcher._tool_sound.text
		_press(launcher._tool_sound)
		_check("la placa de sonido conmuta el silencio", launcher._controls.muted != was_muted)
		_check("la etiqueta de sonido cambia al conmutar", launcher._tool_sound.text != label_rest)
		_press(launcher._tool_sound)
		_check("el silencio vuelve a su valor", launcher._controls.muted == was_muted)
		_check("la etiqueta de sonido vuelve", launcher._tool_sound.text == label_rest)

	# --- actualizar: la placa solo existe si hay un release nuevo ---
	if _check_prop("launcher expone _update_button", launcher, "_update_button"):
		_check("la placa de actualizar está oculta sin actualización", not launcher._update_button.visible)

	# --- idioma: la placa de idioma cicla el idioma del port ---
	var assets := root.get_node("Assets")
	var old_lang: String = assets.lang
	if _check_prop("launcher expone _tool_language", launcher, "_tool_language"):
		_press(launcher._tool_language)
		_check("la placa de idioma cambia el idioma", assets.lang != old_lang, old_lang + " -> " + assets.lang)
		assets.set_language(old_lang)
		assets.remember_language(old_lang)  # el test no deja cambiada tu preferencia
	# Con cada idioma los grupos se recolocan: nada sale de pantalla ni se pisa.
	var viewport_size: Vector2 = launcher.get_viewport_rect().size
	for lang in assets.LANGUAGES.keys():
		assets.set_language(lang)
		launcher._language_updated()
		var tools_rect := Rect2(launcher._tools.position, launcher._tools.get_combined_minimum_size())
		var corner_rect := Rect2(launcher._corner.position, launcher._corner.get_combined_minimum_size())
		var exit_rect := Rect2(launcher._exit_button.position, launcher._exit_button.size)
		_check("idioma %s: herramientas dentro de pantalla" % lang,
				tools_rect.position.x >= 0.0 and tools_rect.end.x <= viewport_size.x, str(tools_rect))
		_check("idioma %s: esquina dentro de pantalla" % lang,
				corner_rect.position.x >= 0.0 and corner_rect.end.x <= viewport_size.x and corner_rect.end.y <= viewport_size.y, str(corner_rect))
		_check("idioma %s: salir no se pisa con la esquina" % lang, not corner_rect.intersects(exit_rect), str(exit_rect))
	assets.set_language(old_lang)
	assets.remember_language(old_lang)
	launcher._language_updated()

	# --- identidad del selector: sin siluetas en las placas, halo, titulo y subtitulo ---
	if _check_prop("launcher expone _plates", launcher, "_plates"):
		_check("las placas de juego no llevan silueta",
				launcher._plates.all(func(plate: Button) -> bool: return plate.icon == null),
				str(launcher._plates[0].icon))
	var has_pulse: bool = launcher.has_method("_pulse_alpha")
	_check("launcher expone _pulse_alpha", has_pulse)
	if has_pulse:
		var lowest := 1.0
		var highest := 0.0
		for step in 60:
			var value: float = launcher._pulse_alpha(step * 0.05)
			lowest = minf(lowest, value)
			highest = maxf(highest, value)
		_check("el pulso del halo queda entre 0.35 y 0.6",
				lowest >= 0.349 and highest <= 0.601, "%.3f..%.3f" % [lowest, highest])
		_check("el pulso del halo se repite cada ciclo",
				is_equal_approx(launcher._pulse_alpha(0.0), launcher._pulse_alpha(launcher.GLOW_PERIOD)))
		_check("el halo se genera una vez por color",
				launcher._glow_texture(Color.WHITE) is ImageTexture \
				and launcher._glow_texture(Color.WHITE) == launcher._glow_texture(Color.WHITE))
	# Sin titulo ni subtitulo dibujados: con los archivos cargados el fondo del
	# juego ya identifica la seleccion, el texto flotante sobraba.
	_check("sin titulo ni subtitulo dibujados sobre las placas",
			not launcher.has_method("_heading_text") and not launcher.has_method("_draw_heading")
			and not launcher.has_method("_subtitle_text") and not launcher.has_method("_draw_subtitle"))

	# --- ajustes: la placa de ajustes abre el panel existente ---
	if _check_prop("launcher expone _controls", launcher, "_controls") and _has_prop(launcher, "_tool_settings"):
		launcher._controls._open_panel(false)
		_press(launcher._tool_settings)
		_check("la placa de ajustes abre el panel", launcher._controls.panel_open)
		launcher._controls._open_panel(false)

	# --- ajustes: filas propias del port (sin juego rapido ni idioma, con traducciones) ---
	if _has_prop(launcher, "_controls"):
		var option_keys: Array = launcher._controls.get_script().get_script_constant_map()["OPTION_KEYS"]
		_check("los ajustes ofrecen traducciones y ya no juego rápido",
				option_keys.has("translations") and not option_keys.has("fast_play"))
		_check("los ajustes ya no ofrecen idioma", not option_keys.has("language"))
		_check("la fila Partida sigue a los selectores",
				launcher._controls._reset_row() == 1 + option_keys.size(),
				str(launcher._controls._reset_row()))
		# Conmutar la fila de traducciones cambia la preferencia guardada; se restaura
		# al instante (sin await intermedio) para no descargar el paquete en el test:
		# ensure_pack revisa el flag entre descargas y se detiene al verlo apagado.
		var launcher_settings = root.get_node("LauncherSettings")
		var texts_before: bool = launcher_settings.improved_card_texts
		launcher._controls._cycle_option(3, 1)
		_check("conmutar traducciones cambia improved_card_texts",
				launcher_settings.improved_card_texts != texts_before)
		launcher_settings.improved_card_texts = texts_before
		launcher_settings.save_preferences()

	# --- sincronización: panel de Android, que a su vez abre Google Drive ---
	if _has_prop(launcher, "_corner_sync") and _has_prop(launcher, "_sync_panel"):
		_check("Info arriba a la izquierda", launcher._top_left.get_children().has(launcher._corner_info))
		_press(launcher._corner_sync)
		await process_frame
		_check("la placa de sincronización abre el panel de sincronización",
				launcher._sync_panel.visible)
		_check("el panel de sincronización se adapta al ancho", launcher._sync_panel.wrap_controls)
		_check("el panel de sincronización entra en pantalla",
				launcher._sync_panel.get_contents_minimum_size().x <= root.get_visible_rect().size.x \
				and launcher._sync_panel.get_contents_minimum_size().y <= root.get_visible_rect().size.y,
				"%s de %s" % [launcher._sync_panel.get_contents_minimum_size(), root.get_visible_rect().size])
		var sync_scrolls: Array = launcher._sync_panel.find_children("*", "ScrollContainer", true, false)
		_check("la barra del panel de sincronización se ve siempre",
				sync_scrolls.size() == 1
				and sync_scrolls[0].vertical_scroll_mode == ScrollContainer.SCROLL_MODE_SHOW_ALWAYS,
				str(sync_scrolls.size()))
		launcher._sync_panel.drive_requested.emit()
		await process_frame
		_check("el panel de sincronización abre Google Drive",
				launcher._controls._cloud_dialog.visible)
		# Sin credenciales la ventana explica qué falta y dónde completarlo, no un genérico.
		if launcher._controls._cloud_dialog.visible:
			var cloud_text: String = launcher._controls._cloud_dialog.dialog_text
			if not root.get_node("CloudSync").available():
				_check("la ventana de Drive dice qué falta",
						cloud_text.contains("cloud.cfg") or cloud_text.contains("Android"),
						cloud_text)
		launcher._controls._cloud_dialog.hide()
		launcher._sync_panel.hide()
		# Bloqueo visual: mientras Drive vincula/sincroniza las placas quedan apagadas.
		var cloud_state_before: String = root.get_node("CloudSync").state
		var plates_before: bool = launcher.plates_enabled_for_missing
		launcher.plates_enabled_for_missing = true
		root.get_node("CloudSync").state = "linking"
		launcher._apply()
		var todas_apagadas := true
		for plate in launcher._plates:
			todas_apagadas = todas_apagadas and plate.disabled
		_check("las placas se apagan mientras Drive vincula", todas_apagadas)
		root.get_node("CloudSync").state = cloud_state_before
		launcher._apply()
		_check("las placas vuelven al terminar el bloqueo",
				not launcher._plates[launcher._selected_index].disabled)
		launcher.plates_enabled_for_missing = plates_before
		launcher._apply()

	# --- Info: ventana aparte con el panel de Android ---
	_check("el pie de release ya no está en el launcher", not _has_prop(launcher, "_release_footer"))
	if _check_prop("launcher expone _corner_info", launcher, "_corner_info"):
		_press(launcher._corner_info)
		await process_frame
		var info_open := false
		for child in launcher.get_children():
			if child is AcceptDialog and child.visible:
				info_open = true
				_check("el panel de Info usa nuestra estética", child.theme != null \
						and child._frames.size() == 2 \
						and child._frames.all(func(frame: PanelContainer) -> bool: return frame.has_theme_stylebox_override("panel")))
				_check("el panel de Info entra en pantalla",
						child.get_contents_minimum_size().x <= root.get_visible_rect().size.x,
						str(child.get_contents_minimum_size()))
				# Barras visibles siempre y escudo del launcher mientras esta abierto:
				# sin esto el toque de cierre se filtraba a ENTRAR detras del dialogo.
				var barras_siempre := true
				for frame in child._frames:
					var marco_scroll = frame.get_child(0)
					barras_siempre = barras_siempre and marco_scroll is ScrollContainer \
							and marco_scroll.vertical_scroll_mode == ScrollContainer.SCROLL_MODE_SHOW_ALWAYS
				_check("las barras de Info se ven siempre", barras_siempre)
				var changelog: LinkButton = null
				for link: LinkButton in child._creator.find_children("*", "LinkButton", true, false):
					if link.text == child._label("changelog"):
						changelog = link
				_check("Info ofrece el historial de cambios", changelog != null)
				var updates := root.get_node("Updates")
				var impl: Node = updates.impl
				var saved_history: Array = impl.release_history.duplicate()
				var saved_notes: String = impl.release_notes
				var fake_history: Array[Dictionary] = [{"tag": "v0.2.0", "notes": "- prueba de notas del historial"}]
				impl.release_history = fake_history
				impl.release_notes = ""
				if changelog != null:
					changelog.pressed.emit()
					_check("el historial se despliega dentro de Info", child._notes != null)
					_check("las notas salen del historial aunque no haya version nueva",
							child._notes != null and child._notes.get_parsed_text().contains("prueba de notas del historial"),
							child._notes.get_parsed_text() if child._notes != null else "sin notas")
					changelog.pressed.emit()
					_check("el historial se vuelve a plegar", child._notes == null)
				updates.impl.release_history = saved_history
				updates.impl.release_notes = saved_notes
				_check("hay notas para mostrar con solo el historial",
						launcher.notes_available("", [{"tag": "v0.2.0", "notes": "x"}])
						and launcher.notes_available("nota", [])
						and not launcher.notes_available("", []))
				_check("las notas se abren una vez por version",
						launcher.notes_pending("v0.1.0-alpha.99", "v0.1.0-alpha.100", true)
						and not launcher.notes_pending("v0.1.0-alpha.100", "v0.1.0-alpha.100", true)
						and not launcher.notes_pending("", "v0.1.0-alpha.100", false))
				# Apertura automatica: Info tiene que quedar con las notas desplegadas.
				child.hide()
				await process_frame
				launcher._open_info(true)
				await process_frame
				var auto: AcceptDialog = null
				for node in launcher.get_children():
					if node is AcceptDialog and node.visible and node != child:
						auto = node
				_check("Info abre con el historial desplegado",
						auto != null and auto._notes != null)
				if auto != null:
					auto.queue_free()
				await process_frame
				_check("el escudo del launcher corta los toques con Info abierto",
						launcher._controls._guard.mouse_filter == Control.MOUSE_FILTER_STOP,
						str(launcher._controls._guard.mouse_filter))
				# Cerrar con el toque de Android: el adaptador de DialogTheme traduce el
				# toque a raton sobre la ventana embebida (sin emulacion del proyecto).
				var dialog_theme = load("res://ui/launcher/dialog_theme.gd")
				var creator_scroll: ScrollContainer = child._frames[1].get_child(0)
				_check("el arrastre encuentra el scroll bajo el dedo",
						dialog_theme._scroll_under(child,
							dialog_theme._window_local(child, creator_scroll.get_global_rect().get_center())) == creator_scroll)
				var touch := InputEventScreenTouch.new()
				touch.index = 0
				touch.pressed = true
				touch.position = child.get_ok_button().get_global_rect().get_center()
				dialog_theme._touch_window(touch, child)
				await process_frame
				await process_frame
				touch = touch.duplicate()
				touch.pressed = false
				dialog_theme._touch_window(touch, child)
				await process_frame
				await process_frame
				_check("el botón Cerrar de Info responde al toque", not child.visible)
				await process_frame
				await process_frame
				_check("el escudo se baja al cerrar Info",
						launcher._controls._guard.mouse_filter == Control.MOUSE_FILTER_IGNORE)
				# Sin emulacion del proyecto, Android entrega el toque como raton sintetico
				# (PlatformInput): el arrastre tambien debe desplazar y no pulsar el boton.
				child.popup_centered()
				await process_frame
				var info_scroll: ScrollContainer = child._frames[1].get_child(0)
				var spot := Vector2(-1, -1)
				var area := info_scroll.get_global_rect()
				for fy in [0.15, 0.35, 0.55, 0.75, 0.9]:
					for fx in [0.1, 0.35, 0.6, 0.85]:
						var p: Vector2 = area.position + area.size * Vector2(fx, fy)
						if not dialog_theme._over_button(child, dialog_theme._window_local(child, p)):
							spot = p
							break
					if spot.x >= 0:
						break
				if spot.x >= 0:
					var press := InputEventMouseButton.new()
					press.button_index = MOUSE_BUTTON_LEFT
					press.pressed = true
					press.position = spot
					press.set_meta("platform_touch", true)
					dialog_theme._touch_window(press, child)
					var drag := InputEventMouseMotion.new()
					drag.position = spot - Vector2(0, 40)
					drag.button_mask = MOUSE_BUTTON_MASK_LEFT
					drag.set_meta("platform_touch", true)
					dialog_theme._touch_window(drag, child)
					_check("el arrastre del raton sintetico pasa a scroll",
							dialog_theme._drag.has(child.get_instance_id()))
					var release := press.duplicate()
					release.pressed = false
					release.position = drag.position
					dialog_theme._touch_window(release, child)
					_check("al soltar se limpia el gesto sintetico",
							not dialog_theme._drag.has(child.get_instance_id())
							and not dialog_theme._pending_tap.has(child.get_instance_id()))
				child.hide()
				await process_frame
				# La X del titulo: el toque puede llegar con el desplazamiento de la
				# ventana ya sumado y aun asi debe reconocerse.
				child.popup_centered()
				await process_frame
				var x_touch := InputEventScreenTouch.new()
				x_touch.index = 0
				x_touch.pressed = true
				x_touch.position = Vector2(child.position) + Vector2(child.size.x - 34, 32)
				dialog_theme._close_from_title(x_touch, child)
				_check("la X del título de Info cierra la ventana", not child.visible)
				child.queue_free()
		_check("Info abre una ventana aparte", info_open)

	# --- salir: existe una placa conectada (no se pulsa) ---
	if _check_prop("launcher expone _exit_button", launcher, "_exit_button"):
		_check("la placa de salir tiene acción", not launcher._exit_button.pressed.get_connections().is_empty())
	_check("las placas muestran información al pasar el mouse",
			launcher._plates[0].tooltip_text != "" and launcher._tool_settings.tooltip_text != "")
	_check("las placas cambian al pasar el mouse",
			launcher._tool_settings.get_theme_stylebox("hover").border_color \
					!= launcher._tool_settings.get_theme_stylebox("normal").border_color)
	_check("la placa de la esquina se llama Importar/Exportar",
			not launcher._corner_import.text.begins_with("ISO"), launcher._corner_import.text)

	# --- musica: la original de cada juego (como Android), no el tema del reference ---
	_check("la musica del selector es la original de cada juego",
			_has_const(launcher, "MUSIC") and launcher.MUSIC is Dictionary \
			and launcher.MUSIC.get("yugi") == "yugi/voice/stream/menu.wav"
			and launcher.MUSIC.get("kaiba") == "kaiba/voice/stream/m_title.wav"
			and launcher.MUSIC.get("joey") == "joey/voice/stream/m_menu.wav",
			str(launcher.get("MUSIC")))

	# --- geometría: columna centrada y sin desbordes (referencia: 0.3..0.7) ---
	var screen: Vector2 = launcher._screen
	var column: Rect2 = Rect2(launcher._column.position, launcher._column.size)
	var left := column.position.x
	var right := screen.x - (column.position.x + column.size.x)
	_check("la columna está centrada", absf(left - right) < 2.0, "%s vs %s" % [left, right])
	_check("la columna no desborda la pantalla", column.position.x >= 0.0 and column.end.x <= screen.x,
			str(column))
	_check("la columna cabe a lo alto", column.end.y <= screen.y - 40.0, str(column))
	_check("sin la sombra detras de la columna", not _has_prop(launcher, "_shade"))
	var tools: Rect2 = Rect2(launcher._tools.position, launcher._tools.get_combined_minimum_size())
	_check("las herramientas quedan arriba a la derecha",
			tools.end.x <= screen.x and tools.position.y < 60.0, str(tools))
	var corner: Rect2 = Rect2(launcher._corner.position, launcher._corner.get_combined_minimum_size())
	_check("la esquina queda abajo a la izquierda",
			corner.position.x < 60.0 and corner.end.y <= screen.y, str(corner))
	var exit_rect: Rect2 = launcher._exit_button.get_global_rect()
	_check("salir queda abajo a la derecha",
			exit_rect.end.x <= screen.x and exit_rect.end.y <= screen.y, str(exit_rect))

	# --- la placa solo elige; ENTRAR abre el juego elegido ---
	var launcher_paths := root.get_node("Paths")
	var previous_dir: String = launcher_paths.data_dir
	var enter_dir := OS.get_environment("TEMP").path_join("poc-enter-test")
	DirAccess.make_dir_recursive_absolute(enter_dir)
	var enter_file := FileAccess.open(enter_dir.path_join("inventory.json"), FileAccess.WRITE)
	enter_file.store_string('{"games": {"yugi": {}, "kaiba": {}, "joey": {}}}')
	enter_file.close()
	launcher_paths.data_dir = enter_dir
	assets.reindex()
	launcher._continue_duel._saved = {}
	launcher._continue_duel.refresh()
	_press(launcher._plates[1])
	await process_frame
	_check("la placa no abre el juego", not launcher._leaving)
	_check("la placa elige el juego", launcher._selected_index == 1, str(launcher._selected_index))
	_press(launcher._enter)
	await process_frame
	_check("sin contenido ENTRAR avisa en vez de entrar",
			launcher._notice.visible and not launcher._leaving)
	launcher._notice.hide()
	launcher_paths.data_dir = previous_dir
	assets.reindex()
	DirAccess.remove_absolute(enter_dir.path_join("inventory.json"))

	# --- el detalle técnico de los errores también usa nuestra estética ---
	var dialog_theme = load("res://ui/launcher/dialog_theme.gd")
	_check("el tema de diálogos estiliza el detalle del error",
			dialog_theme.theme().has_stylebox("read_only", "TextEdit") \
			and dialog_theme.theme().has_stylebox("grabber", "VScrollBar"))

	launcher.queue_free()
	await process_frame

	# --- content_setup: la pantalla de importacion vive en la misma columna ---
	var setup: Node = load("res://ui/launcher/content_setup.gd").new()
	root.add_child(setup)
	for i in 3:
		await process_frame
	_check("content_setup: campo Python en la columna", setup._python.get_parent() == setup._column)
	_check("content_setup: acciones en la columna", setup._actions.get_parent() == setup._column)
	_check("content_setup: bloques de juego en la columna", setup._blocks[0].get_parent() == setup._column)
	_check("content_setup: boton volver en la columna", setup._back.get_parent() == setup._column)
	_check("content_setup: enlace de error en la columna", setup._error_link.get_parent() == setup._column)
	_check("el panel de Sincronizar usa nuestra estética", setup._sync_panel.theme != null)
	setup._show_import_view(false)
	_check("content_setup: la biblioteca oculta la importacion",
			not setup._actions.visible and setup._enter.visible)
	setup._show_import_view(true)
	_check("content_setup: la importacion oculta ENTRAR y muestra las acciones",
			setup._actions.visible and not setup._enter.visible)
	_check("content_setup: el campo Python sigue su disponibilidad",
			setup._python.visible == setup._python_wanted)
	_check("content_setup: el campo Python se oculta por defecto", not setup._python.visible)
	var resource_dialog = setup._resource_import
	_check("el diálogo de recursos sigue nuestra estética",
			resource_dialog._game.has_theme_stylebox_override("normal") \
			and resource_dialog._game.has_theme_icon_override("arrow"))
	_check("el contenido del diálogo de recursos es desplazable",
			resource_dialog._box.get_parent() is ScrollContainer \
			and resource_dialog._box.get_parent().vertical_scroll_mode == ScrollContainer.SCROLL_MODE_SHOW_ALWAYS)
	_check("el título del diálogo de recursos va arriba",
			resource_dialog._box.get_child(0) == resource_dialog._heading)
	_check("content_setup: el indicador de carga no se muestra sin importar", not setup._spinner.visible)
	_check("content_setup: el estado ocupa la fila",
			setup._status.size_flags_horizontal == Control.SIZE_EXPAND_FILL)
	_check("content_setup: sugiere dónde están los archivos del juego",
			setup._hint.text.contains("Konami"), setup._hint.text)
	setup._on_back()
	_check("content_setup: volver regresa a la biblioteca", not setup._import_view)
	# Al cambiar el juego, las ventanas abiertas despues toman su paleta (no la del arranque).
	setup._select_game(1)
	setup._sync_panel.popup_centered()
	await process_frame
	var sync_border: StyleBoxFlat = setup._sync_panel.theme.get_stylebox("embedded_border", "Window")
	_check("el panel de Sincronizar toma el tema del juego elegido",
			sync_border.border_color == setup.THEMES[1]["edge"].darkened(0.15), str(sync_border.border_color))
	setup._sync_panel._action("how")
	await process_frame
	var theme_script = load("res://ui/launcher/dialog_theme.gd")
	_check("la guía de Sincronizar usa nuestro tema",
			setup._sync_panel._guide.theme == theme_script.theme())
	setup._sync_panel._guide.hide()
	setup._sync_panel._action("restore")
	await process_frame
	_check("el confirmar de restaurar usa nuestro tema",
			setup._sync_panel._confirm.theme == theme_script.theme())
	setup._sync_panel._confirm.hide()
	# El Aceptar puede no cerrar la ventana sola en Android: el tema la cierra a mano
	# respetando a los diálogos que piden seguir abiertos (hide_on_ok en false).
	var ok_button: Button = setup._sync_panel.get_ok_button()
	ok_button.pressed.emit()
	_check("el Aceptar de Sincronizar cierra el panel", not setup._sync_panel.visible)
	setup._sync_panel.popup_centered()
	setup._sync_panel.dialog_hide_on_ok = false
	dialog_theme._close_on_ok(setup._sync_panel)
	_check("el cierre manual del Aceptar respeta hide_on_ok", setup._sync_panel.visible)
	setup._sync_panel.dialog_hide_on_ok = true
	dialog_theme._close_on_ok(setup._sync_panel)
	_check("el cierre manual del Aceptar cierra el panel", not setup._sync_panel.visible)
	setup._sync_panel.hide()
	setup._resource_import.open([] as Array[String])
	await process_frame
	var option_style: StyleBoxFlat = setup._resource_import._game.get_theme_stylebox("normal")
	var palette_script = load("res://ui/launcher/dialog_theme.gd")
	_check("el diálogo de recursos se abre con la paleta elegida",
			option_style.border_color == Color(palette_script.edge(), 0.35), str(option_style.border_color))
	# Reabrir no debe reconstruir el contenido (antes se duplicaban botones y conexiones).
	var dialog_children: int = resource_dialog._box.get_child_count()
	resource_dialog.open([] as Array[String])
	await process_frame
	var grids := 0
	for child in resource_dialog._box.get_children():
		if child is GridContainer: grids += 1
	_check("el diálogo de recursos no duplica su contenido al reabrir",
			resource_dialog._box.get_child_count() == dialog_children,
			"%d -> %d" % [dialog_children, resource_dialog._box.get_child_count()])
	_check("el diálogo de recursos tiene una sola grilla de acciones", grids == 1, str(grids))
	# Con la ventana ya abierta en su tamano real, Cerrar no puede tapar la lista.
	resource_dialog.review.size = Vector2i(610, 430)
	await process_frame
	var scroll_rect: Rect2 = resource_dialog._scroll.get_global_rect()
	var close_rect: Rect2 = resource_dialog._close.get_global_rect()
	_check("Cerrar no tapa el contenido del diálogo de recursos",
			not close_rect.intersects(scroll_rect), "%s vs %s" % [close_rect, scroll_rect])
	_check("la lista y Cerrar entran en la ventana",
			resource_dialog.review.get_visible_rect().encloses(close_rect)
			and resource_dialog.review.get_visible_rect().encloses(scroll_rect),
			"%s en %s" % [close_rect, resource_dialog.review.get_visible_rect()])
	_check("la lista del diálogo de recursos conserva alto",
			resource_dialog._scroll.size.y >= 120.0, str(resource_dialog._scroll.size))
	resource_dialog.review.hide()
	setup._open_info()
	await process_frame
	for child in setup.get_children():
		if child is AcceptDialog and child.get("_frame") != null and child.visible:
			_check("el panel de Info sigue la paleta del juego",
					child._frame.get_theme_stylebox("panel").border_color == Color(palette_script.edge(), 0.22),
					str(child._frame.get_theme_stylebox("panel").border_color))
			child.queue_free()
	await process_frame
	await process_frame
	_check("content_setup: en la biblioteca las placas son largas",
			setup._plates[0].custom_minimum_size.x == setup._column.size.x,
			"%s de %s" % [setup._plates[0].custom_minimum_size.x, setup._column.size.x])
	# Sin biblioteca, un titulo sin instalar sigue siendo elegible y ofrece ISO o carpeta.
	var library_paths := root.get_node("Paths")
	var previous_data: String = library_paths.data_dir
	library_paths.data_dir = OS.get_environment("TEMP").path_join("poc-empty-data")
	DirAccess.make_dir_recursive_absolute(library_paths.data_dir)
	setup._show_import_view(false)
	_check("content_setup: un título sin instalar sigue elegible",
			not setup._plates[0].disabled \
			and setup._hit(setup._plates[0].get_global_rect().get_center()) == 0)
	_press(setup._plates[0])
	await process_frame
	var side: Control = setup._rows[0]
	_check("content_setup: elegir el título muestra ISO/carpeta a la derecha", side.visible)
	var iso: Button = side.get_node("ISO")
	_check("content_setup: el botón ISO acepta el click",
			iso.mouse_filter == Control.MOUSE_FILTER_STOP and not iso.disabled)
	_check("content_setup: ISO y carpeta siempre visibles",
			iso.visible and side.get_node("folder").visible)
	var plate_width: float = setup._plates[0].custom_minimum_size.x
	_press(setup._plates[0])
	await process_frame
	_check("content_setup: volver a elegir el título lo oculta", not side.visible)
	_check("content_setup: la placa no cambia de tamaño", setup._plates[0].custom_minimum_size.x == plate_width)
	library_paths.data_dir = previous_data
	DirAccess.remove_absolute(OS.get_environment("TEMP").path_join("poc-empty-data"))
	# Carpeta general: detecta cada juego por el nombre de su subcarpeta.
	var general := OS.get_environment("TEMP").path_join("poc-general-test")
	for folder in ["Yugi The Destiny", "Kaiba The Revenge", "joy the pasion"]:
		DirAccess.make_dir_recursive_absolute(general.path_join(folder))
	setup._sources.clear()
	setup._detect_games(general)
	_check("content_setup: detecta los 3 juegos en la carpeta general",
			setup._sources.size() == 3, str(setup._sources.keys()))
	_check("content_setup: detecta Joey con su nombre real",
			str(setup._sources.get("joey", "")).ends_with("joy the pasion"),
			str(setup._sources.get("joey", "")))
	for folder in ["Yugi The Destiny", "Kaiba The Revenge", "joy the pasion"]:
		DirAccess.remove_absolute(general.path_join(folder))
	DirAccess.remove_absolute(general)
	# Las herramientas del importador (paquete pocx) se resuelven por POC_TOOLS_DIR.
	var previous_tools := OS.get_environment("POC_TOOLS_DIR")
	OS.set_environment("POC_TOOLS_DIR", general)
	_check("content_setup: respeta POC_TOOLS_DIR", setup._tools_dir() == general, setup._tools_dir())
	OS.set_environment("POC_TOOLS_DIR", previous_tools)
	_check("content_setup: botón de carpeta general", _has_prop(setup, "_all_games"))
	# Las carpetas elegidas sobreviven a reabrir el launcher.
	var persist_dir := OS.get_environment("TEMP").path_join("poc-source-test")
	DirAccess.make_dir_recursive_absolute(persist_dir)
	var saved_config := ConfigFile.new()
	var settings_path: String = root.get_node("Paths").settings_path()
	saved_config.load(settings_path)
	var previous_game: Variant = saved_config.get_value("launcher", "game", null)
	setup._sources["yugi"] = persist_dir
	setup._persist_sources()
	setup._press_plate(2)
	var reopened: Node = load("res://ui/launcher/content_setup.gd").new()
	root.add_child(reopened)
	await process_frame
	_check("content_setup: recuerda la carpeta elegida al reabrir",
			str(reopened._sources.get("yugi", "")) == persist_dir, str(reopened._sources.get("yugi", "")))
	_check("content_setup: recuerda el juego elegido al reabrir",
			reopened._selected_index == 2, str(reopened._selected_index))
	reopened._sources.clear()
	reopened._persist_sources()
	# Restaura la preferencia real del usuario.
	var restore_config := ConfigFile.new()
	restore_config.load(settings_path)
	if previous_game == null:
		restore_config.erase_section_key("launcher", "game")
	else:
		restore_config.set_value("launcher", "game", previous_game)
	restore_config.save(settings_path)
	reopened.queue_free()
	DirAccess.remove_absolute(persist_dir)
	setup.queue_free()
	await process_frame

	# --- la variante Android hereda la misma interfaz con su biblioteca ---
	var android_launcher: Node = load("res://ui/launcher/launcher_android.gd").new()
	root.add_child(android_launcher)
	for i in 3:
		await process_frame
	_check("Android: hereda las placas", android_launcher._plates.size() == 3)
	_check("Android: ofrece todos los idiomas de la interfaz, portugués incluido",
			android_launcher._language_keys() == assets.LANGUAGES.keys() \
			and android_launcher._language_keys().has("p"))
	var dir := OS.get_environment("TEMP").path_join("poc-android-test-inventory")
	DirAccess.make_dir_recursive_absolute(dir)
	var file := FileAccess.open(dir.path_join("inventory.json"), FileAccess.WRITE)
	file.store_string('{"games": {"yugi": {}}}')
	file.close()
	var paths := root.get_node("Paths")
	var previous: String = paths.data_dir
	paths.data_dir = dir
	_check("Android: disponible desde el inventario",
			android_launcher._available(0) and not android_launcher._available(1))
	# Un BOM de un editor externo no rompe la biblioteca.
	var bom_file := FileAccess.open(dir.path_join("inventory.json"), FileAccess.WRITE)
	bom_file.store_string("\ufeff{\"games\": {\"yugi\": {}}}")
	bom_file.close()
	_check("Android: tolera un inventario con BOM", android_launcher._available(0))
	paths.data_dir = previous
	DirAccess.remove_absolute(dir.path_join("inventory.json"))
	android_launcher.queue_free()
	await process_frame

	# --- pantalla de instalacion del pack (APK sin contenido) ---
	var pack_screen: Control = load("res://ui/launcher/android_content_setup.gd").new()
	root.add_child(pack_screen)
	await process_frame
	_check("instalador del pack con selector de idioma", pack_screen._language is Button)
	var pack_previous_lang: String = assets.lang
	var pack_lang: String = pack_screen._lang
	_press(pack_screen._language)
	_check("el instalador cambia de idioma", pack_screen._lang != pack_lang, pack_lang + " -> " + pack_screen._lang)
	# El toque real debe llegar al boton: el contenedor centrado a pantalla completa no lo tapa.
	var pack_size: Vector2i = root.size
	root.size = Vector2i(1920, 1080)
	await process_frame
	var pack_point: Vector2 = pack_screen._language.get_global_rect().get_center()
	var pack_lang_before: String = pack_screen._lang
	for pressed in [true, false]:
		var click := InputEventMouseButton.new()
		click.button_index = MOUSE_BUTTON_LEFT
		click.pressed = pressed
		click.position = pack_point
		click.global_position = pack_point
		root.push_input(click, true)
		await process_frame
	_check("el toque real cambia el idioma del instalador",
			pack_screen._lang != pack_lang_before, pack_lang_before + " -> " + pack_screen._lang)
	root.size = pack_size
	await process_frame
	_check("instalador con placas propias", pack_screen._choose.has_theme_stylebox_override("normal"))
	assets.set_language(pack_previous_lang)
	assets.remember_language(pack_previous_lang)
	pack_screen.queue_free()
	await process_frame

	# --- ajustes: el aspecto predeterminado es "Estirado" ---
	var settings_script = load("res://autoload/launcher_settings.gd")
	var settings = settings_script.new()
	_check("el aspecto predeterminado es estirado", settings.aspect == "stretch", settings.aspect)
	settings.free()

	# --- los márgenes del duelo ya no usan el arte del reference ---
	var margins = load("res://ui/duel/duel_margins.gd")
	_check("los márgenes del duelo no usan arte del reference",
			not margins.get_script_constant_map().has("BACKGROUNDS"))
	for title in ["yugi", "kaiba", "joey"]:
		_check("el margen de %s rellena con el campo del juego original" % title,
				margins.game_background(title) == "%s/duel/field/fie_normal.png" % title)
	# --- overlay propio por juego (Importar mas recursos) ---
	var storage := root.get_node("Paths")
	_check("el overlay global vive en la raiz del perfil", storage.duel_background_path() == storage.duel_overlay_path())
	_check("cada juego tiene su propio archivo de overlay",
			storage.duel_overlay_path("yugi").get_file() == "yugi.webp"
			and storage.duel_overlay_path("yugi").get_base_dir().get_file() == "overlays"
			and storage.duel_overlay_path("yugi") != storage.duel_overlay_path("kaiba"))

	# --- textos cortos: español, inglés y japonés ---
	var previous_lang: String = assets.lang
	for pair in [["s", "Reiniciar"], ["e", "Reset"], ["j", "リセット"], ["g", "Reset"], ["p", "Reset"]]:
		assets.lang = pair[0]
		var picked: String = assets.pick("Reiniciar", "Reset", "リセット")
		_check("pick en %s" % pair[0], picked == pair[1], picked)
	assets.lang = previous_lang

	# El selector de Android usa el perfil del mod en la vista de mods, no el inventario.
	var android_mod_launcher = load("res://ui/launcher/launcher_android.gd").new()
	android_mod_launcher._mods_view = true
	android_mod_launcher._mods_profiles = [{"playable": true}, {"playable": false}]
	_check("en Android un mod jugable se puede abrir", android_mod_launcher._available(0))
	_check("en Android un mod no jugable no se abre", not android_mod_launcher._available(1))
	android_mod_launcher.free()

	print("OK (launcher ui tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
