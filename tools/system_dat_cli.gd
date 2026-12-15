extends SceneTree
## Command-line wrapper over the system.dat codec (core/system_dat.gd). It decodes an
## original system.dat into a JSON save and encodes that JSON back, reusing the same
## routines as the launcher's save import; there is no second parser.
##
## Usage:
##   godot --headless --path . --script res://tools/system_dat_cli.gd -- decode <system.dat> [--out=save.json]
##   godot --headless --path . --script res://tools/system_dat_cli.gd -- encode <save.json> <system.dat> [--key=<u32>] [--seal]
##
## decode writes the fields SystemDat can map without the card tables (statistics, options
## and the native block) plus the 8-byte header. encode writes the native block and header
## back; it does not project collection or decks, because that needs the imported content
## (the launcher import does it). The header is preserved from the JSON or supplied with
## --key; it is never invented. --seal re-seals an edited block before encoding.

const USAGE := "usage: system_dat_cli.gd -- decode <system.dat> [--out=save.json]\n" \
		+ "       system_dat_cli.gd -- encode <save.json> <system.dat> [--key=<u32>] [--seal]"


func _init() -> void:
	_run.call_deferred()


func _run() -> void:
	var args := OS.get_cmdline_user_args()
	if args.is_empty():
		printerr(USAGE)
		quit(1)
		return
	var command := args[0]
	var positional: Array[String] = []
	var out := ""
	var key := -1
	var seal := false
	for arg in args.slice(1):
		if arg.begins_with("--out="):
			out = arg.trim_prefix("--out=")
		elif arg.begins_with("--key="):
			var value := arg.trim_prefix("--key=")
			if not value.is_valid_int():
				printerr("--key needs a decimal number")
				quit(1)
				return
			key = value.to_int()
		elif arg == "--seal":
			seal = true
		else:
			positional.append(arg)
	var code := 0
	match command:
		"decode":
			code = _decode(positional, out)
		"encode":
			code = _encode(positional, key, seal)
		_:
			printerr("unknown command: %s\n%s" % [command, USAGE])
			code = 1
	quit(code)


func _decode(positional: Array[String], out: String) -> int:
	if positional.is_empty():
		printerr("decode needs a system.dat path\n" + USAGE)
		return 1
	var source := positional[0]
	if not FileAccess.file_exists(source):
		printerr("cannot read " + source)
		return 1
	var raw := FileAccess.get_file_as_bytes(source)
	var head := SystemDat.header(raw)
	var block := SystemDat.decode(raw)
	if head.is_empty() or block.is_empty():
		printerr("not a valid system.dat: " + source)
		return 1
	var save := SystemDat.to_save(block, {})
	save["native_system"]["header"] = Marshalls.raw_to_base64(head)
	var text := JSON.stringify(save, "\t")
	if out == "":
		print(text)
		return 0
	if not _write(out, text):
		printerr("cannot write " + out)
		return 1
	print("wrote " + out)
	return 0


func _encode(positional: Array[String], key: int, seal: bool) -> int:
	if positional.size() < 2:
		printerr("encode needs a save JSON and a destination system.dat path\n" + USAGE)
		return 1
	if not FileAccess.file_exists(positional[0]):
		printerr("cannot read " + positional[0])
		return 1
	var parsed: Variant = JSON.parse_string(FileAccess.get_file_as_string(positional[0]))
	if not parsed is Dictionary:
		printerr("not a JSON save: " + positional[0])
		return 1
	var native: Dictionary = parsed.get("native_system", {})
	var block := Marshalls.base64_to_raw(str(native.get("block", "")))
	if block.size() != SystemDat.BLOCK_SIZE:
		printerr("the JSON has no %d-byte native block" % SystemDat.BLOCK_SIZE)
		return 1
	var head := Marshalls.base64_to_raw(str(native.get("header", "")))
	if key >= 0:
		head.resize(8)
		head[0] = 1
		head.encode_u32(4, key & 0xffffffff)
	if head.size() != 8:
		printerr("the JSON has no 8-byte header; pass --key=<u32> from the original installation")
		return 1
	if seal:
		SystemDat.seal(block)
	var raw := SystemDat.encode(block, head)
	if raw.is_empty():
		printerr("the block or header is invalid (use --seal after editing the block)")
		return 1
	var destination := positional[1]
	if not _write_bytes(destination, raw):
		printerr("cannot write " + destination)
		return 1
	print("wrote " + destination)
	return 0


func _write_bytes(path: String, bytes: PackedByteArray) -> bool:
	var dir := path.get_base_dir()
	if dir != "":
		DirAccess.make_dir_recursive_absolute(dir)
	var file := FileAccess.open(path, FileAccess.WRITE)
	if file == null:
		return false
	file.store_buffer(bytes)
	file.close()
	return true


## Creates the parent directory and checks that the path is writable.
func _write(path: String, text: String) -> bool:
	var dir := path.get_base_dir()
	if dir != "":
		DirAccess.make_dir_recursive_absolute(dir)
	var file := FileAccess.open(path, FileAccess.WRITE)
	if file == null:
		return false
	file.store_string(text)
	file.close()
	return true
