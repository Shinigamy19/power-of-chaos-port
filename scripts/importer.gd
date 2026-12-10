extends RefCounted
## Importación de recursos del original, reutilizando el extractor que ya
## tenemos (pocextract del port Android). El reference hace lo mismo con su pantalla
## propia; acá el comando se arma puro (testeable) y la ejecución va en un hilo.

## Instalación por defecto del juego original.
const INSTALL_DEFAULT := "C:/Program Files (x86)/Konami/Yu-Gi-Oh! Power of Chaos"

## Carpeta del juego dentro de la instalación (el nombre real del original).
const GAME_FOLDERS := {
	"yugi": "Yugi The Destiny",
	"kaiba": "Kaiba The Revenge",
	"joey": "Joey The Passion",
}

## Arma el comando de extracción: build-pack del pocextract sobre la instalación.
## `tools_dir` es la carpeta que contiene el paquete `pocextract`; OS.execute no
## tiene working dir, así que se envuelve en el shell con `cd`.
static func build_command(
	python: String,
	tools_dir: String,
	install_root: String,
	out_root: String,
	game: String,
) -> PackedStringArray:
	var folder: String = GAME_FOLDERS.get(game, GAME_FOLDERS["yugi"])
	var base := install_root.rstrip("/") + "/" + folder
	var inner := "%s -m pocextract build-pack --game %s --data-dir \"%s/Data.dat\" --voice \"%s/Voice.dat\" -o \"%s/%s\"" % [
		python, game, base, base, out_root.rstrip("/"), game,
	]
	if OS.get_name() == "Windows":
		return PackedStringArray(["cmd.exe", "/c", "cd /d \"%s\" && %s" % [tools_dir, inner]])
	return PackedStringArray(["/bin/sh", "-c", "cd '%s' && %s" % [tools_dir, inner]])

## Ejecuta el comando en un hilo y avisa por señal con (exit_code, output).
signal finished(exit_code: int, output: String)

var running := false

func run(python: String, tools_dir: String, install_root: String, out_root: String, game: String) -> bool:
	if running:
		return false
	var command := build_command(python, tools_dir, install_root, out_root, game)
	running = true
	var thread := Thread.new()
	thread.start(func() -> void:
		var output := []
		var code := OS.execute(command[0], Array(command.slice(1)), output, true)
		running = false
		# La señal se emite diferida: el handler toca la UI en el hilo principal.
		call_deferred("emit_signal", &"finished", code, "\n".join(output))
	)
	return true
