extends SceneTree
## El versionado de project.godot se replica en los README y en el preset Android:
## este test falla si alguno queda atras. Lo corre el CI como cualquier *_test.gd.

var _fails := 0


func _init() -> void:
	_run.call_deferred()


func _check(name: String, ok: bool) -> void:
	if not ok:
		_fails += 1
	print("[ %s ] %s" % ["OK" if ok else "FAIL", name])


func _run() -> void:
	await process_frame
	var config := ConfigFile.new()
	if config.load("res://project.godot") != OK:
		print("FAILED (1)")
		quit(1)
		return
	var version := str(config.get_value("application", "config/version", ""))
	_check("project.godot declara la version", version != "")
	for name: String in DirAccess.get_files_at("res://"):
		if name.begins_with("README") and name.ends_with(".md"):
			_check("%s muestra %s" % [name, version],
					FileAccess.get_file_as_string("res://" + name).contains(version))
	var presets := FileAccess.get_file_as_string("res://export_presets.cfg")
	_check("el preset Android usa %s" % version, presets.contains("version/name=\"%s\"" % version))
	if "-" in version:
		var code := int(version.get_slice("-", 1).get_slice(".", 1))
		_check("el version code coincide (%d)" % code, presets.contains("version/code=%d" % code))
	print("OK (version sync)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(1 if _fails > 0 else 0)
