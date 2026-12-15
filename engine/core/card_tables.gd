class_name CardTables
extends RefCounted
## Tablas de cartas tal como las consulta el motor del duelo (data/common/bin).
##
## El motor guarda en memoria el INDICE de la carta (12 bits) y lo traduce cuando hace falta:
##   id_of(indice)     = CARD_ID.bin[indice]   (FUN_00401a70; 0xffff si se sale de la tabla)
##   index_of(id)      = CARD_IntID.bin[id % 2000] + (id >= 2000)   (FUN_00401ad0)
##   prop(indice)      = CARD_Prop.bin[indice]  (FUN_00401a20)
## Los .ydc, los .ydr y los argumentos de los comandos usan el id ("internal_id" en cards.json).
##
## Campos de prop: bits 0-8 DEF/10, 9-17 ATK/10, 18-19 clase de monstruo, 20-24 tipo
## (21 = trampa, 22 = magia, < 21 monstruo), 25-28 nivel, 29-31 atributo.
##
## CARD_Pack.bin es UNA PALABRA DE 16 BITS por carta: el motor la lee entera
## (FUN_004024e0: `*(u16 *)(tabla + indice * 2)`, sin enmascarar) y decide con una
## mascara acumulativa por juego (FUN_00540430): juego i -> bits 0..i. Los tres
## originales solo usan los bits 0..2 (1 Yugi, 2 Kaiba, 4 Joey); una variante puede
## traer bits mas altos y esta tabla los conserva tal cual.

const MAX_INDEX := 0x45b

var ids := PackedInt32Array()
var int_ids := PackedInt32Array()
var props := PackedInt64Array()
var packs := PackedInt32Array()


func load_from(data_dir: String) -> bool:
	var bin_dir := data_dir.path_join("common/bin")
	var id_list := _load_u16(bin_dir.path_join("card_id.bin"))
	var int_id_list := _load_u16(bin_dir.path_join("card_intid.bin"))
	var prop_list := _load_u32(bin_dir.path_join("card_prop.bin"))
	# card_pack puede terminar en el byte bajo de la ultima carta: el motor lee la
	# palabra igual y el byte que falta vale 0, asi que se rellena hasta card_id.
	var pack_list := _load_u16(bin_dir.path_join("card_pack.bin"), id_list.size())
	if id_list.is_empty() or int_id_list.is_empty() or prop_list.is_empty() or pack_list.is_empty():
		return false
	ids = id_list
	int_ids = int_id_list
	props = prop_list
	packs = pack_list
	return true


## Lee un .bin de u16 como enteros (vacio si el archivo no existe). Con `count` se
## rellena con 0 hasta esa cantidad de palabras: una tabla que termina a mitad de la
## ultima entrada se completa con el byte que falta en 0 (el motor no valida el fin).
func _load_u16(path: String, count := 0) -> PackedInt32Array:
	var raw := FileAccess.get_file_as_bytes(path)
	var out := PackedInt32Array()
	if raw.is_empty():
		return out
	var words := (raw.size() + 1) / 2
	out.resize(maxi(words, count))
	for i in words:
		var high := (raw[i * 2 + 1] << 8) if i * 2 + 1 < raw.size() else 0
		out[i] = raw[i * 2] | high
	return out


## Lee un .bin de u32 como enteros de 64 bits (PackedInt64Array los guarda sin signo).
func _load_u32(path: String) -> PackedInt64Array:
	var raw := FileAccess.get_file_as_bytes(path)
	var out := PackedInt64Array()
	out.resize(raw.size() / 4)
	for i in out.size():
		out[i] = raw.decode_u32(i * 4)
	return out


## FUN_00401a70
func id_of(index: int) -> int:
	index &= 0xffff
	if index > MAX_INDEX or index >= ids.size():
		return 0xffff
	return ids[index]


## FUN_00401ad0
func index_of(card_id: int) -> int:
	card_id &= 0xffff
	if card_id > 3999:
		return 0
	return int_ids[card_id % 2000] + (1 if card_id > 1999 else 0)


## FUN_00401a20
func prop(index: int) -> int:
	index &= 0x7ff
	return props[index] if index < props.size() else 0


## Tipo (bits 20-24): < 21 monstruo, 21 trampa, 22 magia.
func type_of(index: int) -> int:
	return (prop(index) >> 20) & 0x1f
