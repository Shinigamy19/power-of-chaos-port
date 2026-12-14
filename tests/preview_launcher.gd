extends SceneTree
## Vista previa del launcher: guarda un PNG de la pantalla y sale.
## Uso: godot --path . --script res://tests/preview_launcher.gd -- --out=C:/ruta/preview.png --scene=res://scenes/launcher/launcher.gd
## `--scene` elige qué pantalla se instancia (por defecto el selector de escritorio).


func _init() -> void:
	_run.call_deferred()


func _run() -> void:
	await process_frame
	var out := "preview.png"
	var scene_path := "res://scenes/launcher/launcher.gd"
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with("--out="):
			out = arg.substr("--out=".length())
		elif arg.begins_with("--scene="):
			scene_path = arg.substr("--scene=".length())
	var scene: Node = load(scene_path).new()
	root.add_child(scene)
	# Varios fotogramas para que el tema diferido y el layout se asienten.
	for i in 15:
		await process_frame
	if "--panel" in OS.get_cmdline_user_args() and scene.get("_controls") != null:
		scene._controls._open_panel(true)
		for i in 3:
			await process_frame
	await RenderingServer.frame_post_draw
	var image := root.get_texture().get_image()
	var error := image.save_png(out)
	print("preview: ", out, " ", image.get_size(), " error=", error)
	scene.queue_free()
	await process_frame
	quit(0)
