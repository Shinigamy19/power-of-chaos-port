extends SceneTree
## Tests del importador (comando puro). Se corren headless:
## godot --headless --path . --script res://tests/test_importer.gd
const Importer := preload("res://scripts/importer.gd")

var _fails := 0

func _check(name: String, got: Variant, want: Variant) -> void:
	var ok: bool = got == want
	if not ok:
		_fails += 1
	print("[ %s ] %s (got %s, want %s)" % ["OK" if ok else "FAIL", name, str(got), str(want)])

func _init() -> void:
	var cmd := Importer.build_command("python", "tools", "C:/Konami/", "assets", "kaiba")
	var line := " ".join(cmd)
	_check("shell", cmd[0], "cmd.exe" if OS.get_name() == "Windows" else "/bin/sh")
	_check("cd a tools", line.contains("tools"), true)
	_check("módulo", line.contains("-m pocextract build-pack"), true)
	_check("juego", line.contains("--game kaiba"), true)
	_check("data", line.contains("C:/Konami/Kaiba The Revenge/Data.dat"), true)
	_check("voice", line.contains("C:/Konami/Kaiba The Revenge/Voice.dat"), true)
	_check("salida", line.contains("-o \"assets/kaiba\""), true)
	var joey := " ".join(Importer.build_command("python", "t", "D:/PoC", "out", "joey"))
	_check("joey", joey.contains("D:/PoC/Joey The Passion/Data.dat"), true)
	print("OK (importer tests)" if _fails == 0 else "FAILED (%d)" % _fails)
	quit(0 if _fails == 0 else 1)
