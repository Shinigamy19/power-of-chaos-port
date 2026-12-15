extends SceneTree
## Command-line wrapper over the .ydr replay parser (engine/core/ydr.gd). It dumps a replay
## as JSON for reading or diffing; it does not reimplement the format.
##
## Usage:
##   godot --headless --path . --script res://tools/ydr_cli.gd -- dump <replay.ydr> [--out=replay.json]
##
## Without --out the JSON goes to stdout. Commands are printed as [opcode, a, b, c] with the
## player bit still in the opcode, exactly as the parser keeps them.

const USAGE := "usage: ydr_cli.gd -- dump <replay.ydr> [--out=replay.json]"


func _init() -> void:
	_run.call_deferred()


func _run() -> void:
	var args := OS.get_cmdline_user_args()
	if args.is_empty() or args[0] != "dump":
		printerr(USAGE)
		quit(1)
		return
	var source := ""
	var out := ""
	for arg in args.slice(1):
		if arg.begins_with("--out="):
			out = arg.trim_prefix("--out=")
		elif source == "":
			source = arg
	if source == "":
		printerr("dump needs a .ydr path\n" + USAGE)
		quit(1)
		return
	if not FileAccess.file_exists(source):
		printerr("cannot read " + source)
		quit(1)
		return
	var replay := Ydr.load_file(source)
	if replay == null:
		printerr("not a valid .ydr replay: " + source)
		quit(1)
		return
	var text := JSON.stringify(_dump(replay), "\t")
	if out == "":
		print(text)
		quit(0)
		return
	var dir := out.get_base_dir()
	if dir != "":
		DirAccess.make_dir_recursive_absolute(dir)
	var file := FileAccess.open(out, FileAccess.WRITE)
	if file == null:
		printerr("cannot write " + out)
		quit(1)
		return
	file.store_string(text)
	file.close()
	print("wrote " + out)
	quit(0)


func _dump(replay: Ydr) -> Dictionary:
	var decks: Array = []
	for deck in replay.decks:
		decks.append({
			"main": Array(deck.get("main", PackedInt32Array())),
			"fusion": Array(deck.get("fusion", PackedInt32Array())),
			"side": Array(deck.get("side", PackedInt32Array())),
		})
	var commands: Array = []
	for command in replay.commands:
		commands.append(Array(command))
	return {
		"format": "ydr",
		"version": replay.version,
		"deck_mark": replay.deck_mark,
		"duel_version": replay.duel_version,
		"local_player": replay.local_player,
		"legacy_missing_local_player": replay.legacy_missing_local_player,
		"options": replay.options,
		"first_player": replay.first_player,
		"seed": replay.seed,
		"decks": decks,
		"command_count": replay.commands.size(),
		"commands": commands,
	}
