# Tools

Headless command-line wrappers around codecs the game already uses. They are Godot
scripts, not separate parsers: run them from the repository root with a Godot 4.x binary
and the project path, so the global classes (`SystemDat`, `Ydr`) resolve.

`--` separates Godot's own arguments from the tool's arguments.

## system.dat

```powershell
# Decode an original system.dat into a JSON save (stdout, or a file with --out).
godot --headless --path . --script res://tools/system_dat_cli.gd -- decode system.dat --out=save.json
# Encode the JSON back into a system.dat.
godot --headless --path . --script res://tools/system_dat_cli.gd -- encode save.json system.dat
```

- `decode` writes the fields `SystemDat.to_save` can map without the card tables
  (statistics, options, the native block) plus the 8-byte header. `collection` and `seen`
  stay empty because mapping card indices needs the imported content; the launcher's save
  import does that.
- `encode` writes the native block and header back. It does not project `collection` or
  `decks` for the same reason.
- The header is preserved from the JSON or supplied with `--key=<u32>` (the value from
  the original installation); it is never invented.
- `--seal` re-seals an edited block before encoding (the block checksum at `0x1184`).

## .ydr replay

```powershell
# Dump a replay as JSON (stdout, or a file with --out).
godot --headless --path . --script res://tools/ydr_cli.gd -- dump replay.ydr --out=replay.json
```

The JSON keeps the parser's fields: header version, deck mark, duel version, local
player (Joey replays), options and first player, seed, both decks (main/fusion/side) and
every command as `[opcode, a, b, c]` with the player bit still in the opcode.

## Exit codes

`0` on success. `1` on a usage error, an invalid input file or an unwritable output path;
the reason is printed on stderr.
