extends SceneTree
## Corre un tutorial REAL del content pack a través del player del port Godot y
## lista lo que la UI mostraría (guion + textos DLG del usuario).
##   godot --headless --path . --script res://tests/preview_tutorial.gd -- yugi 1

const TutorialScript := preload("res://scripts/tutorial.gd")
const ASSETS_ROOT_DEFAULT := "../power-of-chaos-web/assets"

func _initialize() -> void:
	var assets_root := ASSETS_ROOT_DEFAULT
	if OS.get_environment("POC_ASSETS_ROOT") != "":
		assets_root = OS.get_environment("POC_ASSETS_ROOT")
	var args := OS.get_cmdline_user_args()
	var game: String = args[0] if args.size() > 0 else "yugi"
	var n: String = args[1] if args.size() > 1 else "1"
	var dir := "%s/%s/tutorial" % [assets_root, game]

	var ydr := FileAccess.get_file_as_bytes("%s/tutorial%s.ydr" % [dir, n])
	var text_bin := FileAccess.get_file_as_bytes("%s/dlg_text.bin" % dir)
	var index_bin := FileAccess.get_file_as_bytes("%s/dlg_indx.bin" % dir)
	if ydr.is_empty() or text_bin.is_empty() or index_bin.is_empty():
		print("missing tutorial assets in ", dir)
		quit(1)
		return

	var records := TutorialScript.parse_ydr(ydr)
	var table := TutorialScript.DlgTable.new(text_bin, index_bin)
	var player := TutorialScript.TutorialPlayer.new(records, table)
	player.bust_shown.connect(func(side: int) -> void: print("[bustup %d]" % side))
	player.text_shown.connect(func(id: int, row: int, line: String) -> void:
		print("[texto 0x%x fila %d] %s" % [id, row, line]))
	player.cursor_moved.connect(func(x: int, y: int, ticks: int, side: int) -> void:
		print("[cursor -> (%d,%d) en %d ticks, lado %d]" % [x, y, ticks, side]))
	player.cursor_stopped.connect(func() -> void: print("[cursor stop]"))
	player.cleared.connect(func() -> void: print("[clear]"))
	player.finished_script.connect(func() -> void: print("[fin del guion]"))

	print("=== %s tutorial%s: %d registros ===" % [game, n, records.size()])
	for i in 5000:
		if player.finished():
			break
		player.next()
		if player.waiting_for_input():
			player.advance()
		else:
			player.tick(TutorialScript.TICK_MS * 100.0)
	quit(0)
