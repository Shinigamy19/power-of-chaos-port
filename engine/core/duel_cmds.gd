class_name DuelCmds
extends DuelPortO
## Despachador de comandos (FUN_0053aca0) y manejadores portados fuera de los modulos
## DuelPort*. Cada manejador atiende un opcode (el numero que abre su comentario) con una
## maquina de pasos: step() da el paso actual, next_step() lo avanza y finish() marca el
## comando como terminado. Los manejadores que solo hacen presentacion (animaciones, voces,
## guion de los tutoriales) terminan al momento y dejan un evento para la escena del duelo.
## Al final estan las funciones que leen la entrada de interfaz del original.

## opcode & 0xfff -> [funcion, argumentos]. Generado a partir del switch de 0x53aca0.
## La clave quita el bit 15 (jugador) y los bits altos del opcode; el valor es el nombre de
## la funcion portada que lo atiende y los argumentos extra que dispatch le pasa con callv
## (las entradas sin argumentos llevan []). Varios opcodes comparten manejador (0x15-0x1b
## usan f54b950) y las entradas con argumento reutilizan una funcion con otro valor
## (0x50-0x55 -> f402840). Un opcode ausente de la tabla termina el comando sin hacer nada.
const DISPATCH := {
	0x01: ["f54bab0", []],
	0x02: ["f54bdb0", []],
	0x03: ["f4039b0", []],
	0x04: ["f405230", []],
	0x05: ["f406a30", []],
	0x06: ["f4068c0", []],
	0x07: ["f404430", []],
	0x08: ["f4027e0", []],
	0x09: ["f54c6a0", []],
	0x0a: ["f4030b0", []],
	0x0b: ["f4030f0", []],
	0x10: ["f54c570", []],
	0x11: ["f402fa0", []],
	0x12: ["f4039b0", []],
	0x13: ["f4039b0", []],
	0x14: ["f405190", []],
	0x15: ["f54b950", []],
	0x16: ["f54b950", []],
	0x17: ["f54b950", []],
	0x18: ["f54b950", []],
	0x19: ["f54b950", []],
	0x1a: ["f54b950", []],
	0x1b: ["f54b950", []],
	0x1c: ["f54c440", []],
	0x1d: ["f54c460", []],
	0x1e: ["f407190", []],
	0x1f: ["f4032e0", []],
	0x20: ["f403390", []],
	0x21: ["f403420", []],
	0x30: ["f4039b0", []],
	0x31: ["f402ba0", []],
	0x32: ["f547ca0", []],
	0x33: ["f402ad0", []],
	0x34: ["f402b30", []],
	0x35: ["f547d40", []],
	0x36: ["f547d70", []],
	0x37: ["f547dd0", []],
	0x38: ["f547e50", []],
	0x39: ["f547ec0", []],
	0x3a: ["f547f30", []],
	0x3b: ["f547f50", []],
	0x40: ["f402f20", []],
	0x41: ["f4039b0", []],
	0x42: ["f404270", [1]],
	0x43: ["f404270", [0]],
	0x44: ["f54c2a0", []],
	0x45: ["f54c2d0", []],
	0x46: ["f54c300", []],
	0x47: ["f54c330", []],
	0x48: ["f54c370", []],
	0x49: ["f54c3b0", []],
	0x4a: ["f54c400", []],
	0x4b: ["f54c490", []],
	0x4c: ["f54c530", []],
	0x4d: ["f548bb0", []],
	0x50: ["f402840", [0]],
	0x51: ["f402840", [1]],
	0x52: ["f402840", [2]],
	0x53: ["f402840", [3]],
	0x54: ["f402840", [4]],
	0x55: ["f402840", [5]],
	0x56: ["f402ab0", []],
	0x57: ["f402c00", []],
	0x58: ["f402c30", []],
	0x59: ["f402c90", []],
	0x5a: ["f402cd0", []],
	0x60: ["f406710", []],
	0x61: ["f548e80", []],
	0x62: ["f548fd0", []],
	0x63: ["f5490e0", []],
	0x64: ["f549220", []],
	0x65: ["f549370", []],
	0x66: ["f5493e0", []],
	0x67: ["f549550", []],
	0x68: ["f549660", []],
	0x69: ["f549960", []],
	0x6a: ["f549890", []],
	0x6b: ["f549900", []],
	0x6e: ["f4029d0", []],
	0x6f: ["f405c10", []],
	0x71: ["f405d10", []],
	0x72: ["f405f90", []],
	0x73: ["f4061c0", []],
	0x74: ["f4039b0", []],
	0x75: ["f4029d0", []],
	0x76: ["f4029d0", []],
	0x77: ["f403cb0", []],
	0x78: ["f547fc0", []],
	0x79: ["f4052b0", []],
	0x7a: ["f4054b0", []],
	0x7b: ["f548060", []],
	0x7c: ["f548140", []],
	0x7d: ["f548000", []],
	0x7e: ["f4028d0", []],
	0x7f: ["f4062b0", []],
	0x80: ["f402d30", []],
	0x81: ["f548280", []],
	0x82: ["f5484b0", []],
	0x83: ["f548730", []],
	0x84: ["f406c40", []],
	0x85: ["f548910", []],
	0x86: ["f548b70", []],
	0x87: ["f548c00", []],
	0x88: ["f548c40", []],
	0x89: ["f548d40", []],
	0x8a: ["f548ce0", []],
	0x8b: ["f4034c0", []],
	0x8c: ["f548c90", []],
	0x8d: ["f548db0", []],
	0x8e: ["f548df0", []],
	0x8f: ["f4039b0", []],
	0x90: ["f4039b0", []],
	0x91: ["f4040f0", []],
	0x92: ["f54afa0", []],
	0x93: ["f54b050", []],
	0x94: ["f54b0f0", []],
	0x95: ["f403ea0", []],
	0x96: ["f54b140", []],
	0x97: ["f4035a0", []],
	0x98: ["f54b300", []],
	0x99: ["f54b2b0", []],
	0x9a: ["f54b270", []],
	0x9b: ["f4039b0", []],
	0x9c: ["f4039b0", []],
	0x9d: ["f4039b0", []],
	0x9e: ["f4039b0", []],
	0x9f: ["f4039b0", []],
	0xa0: ["f4039b0", []],
	0xa1: ["f4039b0", []],
	0xa2: ["f548db0", []],
	0xa3: ["f54b350", []],
	0xa4: ["f54b3a0", []],
	0xa5: ["f406d20", []],
	0xa6: ["f54b3e0", []],
	0xa7: ["f54b7c0", []],
	0xa8: ["f54b8c0", []],
	0xa9: ["f54b460", []],
	0xaa: ["f54b500", []],
	0xab: ["f54b610", []],
	0xac: ["f54b710", []],
	0xad: ["f403e00", []],
	0xb0: ["f54af40", []],
	0xb1: ["f406540", []],
	0xb2: ["f4039b0", []],
	0xb5: ["f403180", []],
	0xc0: ["f54a590", []],
	0xc1: ["f54a6c0", []],
	0xc2: ["f54a960", []],
	0xc3: ["f54a810", []],
	0xc4: ["f405750", []],
	0xc5: ["f405950", []],
	0xc7: ["f54ac50", []],
	0xca: ["f54a9c0", []],
	0xcb: ["f54a9f0", []],
	0xcc: ["f54af20", []],
	0xcd: ["f54af30", []],
	0xce: ["f54aa50", []],
	0xcf: ["f54ab60", []],
	0xd0: ["f549bc0", []],
	0xd1: ["f549ca0", []],
	0xd2: ["f549a00", []],
	0xd3: ["f549ea0", []],
	0xd4: ["f549d80", []],
	0xd5: ["f54a070", []],
	0xd6: ["f549f00", []],
	0xd7: ["f54a2c0", []],
	0xd8: ["f54a310", []],
	0xd9: ["f54a350", []],
	0xda: ["f54a4a0", []],
	0xdb: ["f54a4e0", []],
	0xdc: ["f5499a0", []],
	0xdd: ["f549780", []],
	0xde: ["f54a1c0", []],
	0xdf: ["f402a00", []],
	0xe0: ["f406ff0", []],
	0xe1: ["f4070c0", []],
	0xe2: ["f406f30", []],
	0xe3: ["f406f30", []],
	0xe4: ["f406f30", []],
	0xe5: ["f4067f0", []],
	0xe6: ["f404070", []],
	0xe8: ["f402ec0", []],
	0xe9: ["f406450", []],
	0xea: ["f402f70", []],
	0xeb: ["f404480", []],
	0xec: ["f4044e0", []],
	0xed: ["f404530", []],
	0xee: ["f404660", []],
	0xef: ["f4046b0", []],
	0xf0: ["f4047d0", []],
	0xf1: ["f403680", []],
	0xf2: ["f404820", []],
	0xf3: ["f4036c0", []],
	0xf4: ["f403760", []],
	0xf5: ["f404890", []],
	0xf6: ["f403940", []],
	0xf7: ["f4049b0", []],
	0xf8: ["f403a60", []],
	0xf9: ["f403960", []],
	0xfa: ["f4039b0", []],
	0xfb: ["f404a40", []],
	0xfc: ["f4039c0", []],
	0x100: ["f404a10", []],
}

## Manejadores que solo son presentacion (re/scripts/callgraph.py) y 0x404070 (reaccion: solo
## lee los LP para elegir la musica). dispatch no los llama: emite un evento "cmd" con el
## opcode, el jugador y los tres argumentos, y termina el comando; la escena reproduce la
## animacion, la voz o el guion.
const PRESENTATION := [
	"f4027e0", "f4029d0", "f402ab0", "f402ad0", "f402ba0", "f402cd0", "f402f70",
	"f4030b0", "f4030f0", "f4032e0", "f4039b0",
	"f405190", "f405230", "f405c10", "f4061c0", "f4067f0",
	"f406a30", "f406f30", "f406ff0", "f4070c0", "f404070",
]


## FUN_0053aca0: ejecuta el comando en curso (DuelMem.CMD). Primero limpia el bit 0 de
## 0xa161a0; el opcode es cmd_op() & 0xfff (sin el bit 15 del jugador). Sin entrada en
## DISPATCH termina el comando. Si el manejador es de presentacion emite "cmd" y termina; si
## no, lo llama con sus argumentos extra y deja que el propio manejador llame a finish().
func dispatch() -> void:
	m.set_u8(0xa161a0, m.u8(0xa161a0) & 0xfe)
	var op := cmd_op() & 0xfff
	var entry: Array = DISPATCH.get(op, [])
	if entry.is_empty():
		finish()
		return
	var fn: String = entry[0]
	if fn in PRESENTATION:
		present("cmd", {"op": op, "p": cmd_player(), "args": [cmd_a(), cmd_b(), cmd_c()]})
		finish()
		return
	callv(fn, entry[1])


# --- Envoltorios de emision ---------------------------------------------------------------
# Conservan la firma del original, emiten un comando y devuelven 0.

## FUN_0053aa70: emite el comando con issue (lo encola y lo graba en la repeticion) y
## devuelve 0 como el original.
func f53aa70(op: int, a: int, b: int, c: int) -> int:
	issue(op, a, b, c)
	return 0


## FUN_0053ac40: encola el comando sin grabarlo en la repeticion (enqueue) y devuelve 0.
func f53ac40(op: int, a: int, b: int, c: int) -> int:
	enqueue(op, a, b, c)
	return 0


## FUN_0054c880: emite 0x87 con el bit 15 puesto si `p` no es 0 (el decompilado pierde los
## argumentos; ver el desensamblado).
func f54c880(p: int, a: int, b: int, c: int) -> int:
	issue(_player_bit(p) | 0x87, a, b, c)
	return 0


## FUN_0054eed0: emite 0x72 con el id de la carta: bit 15 si `p` no es 0, `a` =
## f401a70(index), `b` como segundo argumento y `c` a 0.
func f54eed0(p: int, index: int, b: int) -> int:
	issue(_player_bit(p) | 0x72, f401a70(index), b, 0)
	return 0


# --- Manejadores --------------------------------------------------------------------------
# Cada uno atiende el opcode que abre su comentario (0xNN FUN_...). Los que coordinan una
# animacion consultan anim_busy() antes de avanzar o terminar; en el nucleo esa espera
# siempre termina al momento y la escena reproduce los eventos a su ritmo.

## 0x07 FUN_00404430: reaccion. Paso 0: emite "cmd" y avanza. Despues: 4026d0 crea la
## reaccion y vuelve, por eso 403c70 (la espera) se consulta a partir del siguiente paso y
## el comando termina cuando no hay animacion. La escena consume el evento y detiene el
## motor mientras se reproduce.
func f404430() -> int:
	if step() == 0:
		present("cmd", {"op": 0x07, "p": cmd_player(), "args": [cmd_a(), cmd_b(), cmd_c()]})
		next_step()
		return 0
	if not anim_busy():
		finish()
	return 0


## 0xad FUN_00403e00: voz/retrato. Paso 0: emite "cmd" y avanza. Despues espera a que no
## haya animacion y termina. 402680 crea la voz/retrato solo al entrar. El recorrido de
## objetos 1210..1214 equivale a 403c70; a diferencia de 0x07, consulta la espera en la
## misma llamada (no en el paso siguiente).
func f403e00() -> int:
	if step() == 0:
		present("cmd", {"op": 0xad, "p": cmd_player(), "args": [cmd_a(), cmd_b(), cmd_c()]})
		next_step()
	if not anim_busy():
		finish()
	return 0


## 0xe8 FUN_00402ec0: guarda en 0x5aed08/0x5aed0c/0x5aed10 los indices (f401ad0, 16 bits
## bajos) de los materiales `a`, `b` y `c`, que 0xe9 lee para la fusion (43eb90); emite "cmd"
## y termina. No son estado privado de la presentacion: otros comandos tambien usan estas
## globales.
func f402ec0() -> int:
	m.set_u32(0x5aed08, f401ad0(cmd_a()) & 0xffff)
	m.set_u32(0x5aed0c, f401ad0(cmd_b()) & 0xffff)
	m.set_u32(0x5aed10, f401ad0(cmd_c()) & 0xffff)
	present("cmd", {"op": 0xe8, "p": cmd_player(), "args": [cmd_a(), cmd_b(), cmd_c()]})
	finish()
	return 0


## 0xe9 FUN_00406450: fusion de la carta `a` con los materiales de 0xe8. Paso 0: reaccion
## 4026f0 (emite "cmd" con el indice de la carta y los argumentos b/c) y avanza. Paso 1:
## espera 403c70 y, al quedar libre, emite "fusion" (jugador, carta y los tres materiales de
## 0x5aed08/0c/10) y avanza. Despues: objeto 43eb90/405100 y segunda espera (termina cuando
## no hay animacion). Los objetos nativos se representan como eventos para la cola visual.
func f406450() -> int:
	var index := f401ad0(cmd_a())
	match step():
		0:
			present("cmd", {"op": 0xe9, "p": cmd_player(), "args": [f401a70(index), cmd_b(), cmd_c()]})
			next_step()
		1:
			if not anim_busy():
				present("fusion", {"p": cmd_player(), "card": f401a70(index),
						"materials": [f401a70(m.u32(0x5aed08)), f401a70(m.u32(0x5aed0c)), f401a70(m.u32(0x5aed10))]})
				next_step()
		_:
			if not anim_busy():
				finish()
	return 0


## 0x01 FUN_0054bab0: inicio de turno del jugador `p` (bit 15 del opcode). Ordena el campo
## antes de que empiece el turno:
## - limpia el bit 3 (0x08) de 0xa1194c en ambos jugadores (primero el rival);
## - decrementa el contador de 2 bits de los bits 14-15 de 0xa1194a y 0xa1269e (el u16 +6 de
##   cada jugador) y, si alguno queda a 0, limpia los bits 14-15 de los dos;
## - a las cartas boca arriba con id 0x2da, 0xf, 0x1ac, 0x243, 0x2e6, 0x458 o 0x536 les marca
##   el bit 0x10 de +7 de su zona;
## - a las magias/trampas boca abajo (zonas 5-10) les marca el bit 2 de +0x8f si son del
##   jugador en turno o si no hay ninguna 0x49c boca arriba en el campo;
## - por cada monstruo propio limpia el bit 1 de +7 y, si esta boca arriba, segun su id:
##   emite 0x8b con la zona (0x267), marca 0x1200 en las banderas si falta el bit 0x1000
##   (0x540), o marca 0x10 y emite 0x87 (0x5e9);
## - recorre las entradas u16 de 0xa125f8 + q (tantas como el byte 0xa1194a + q): si el byte
##   bajo es 2 y el alto < 5, sube el byte alto.
## Termina el comando.
func f54bab0() -> int:
	var p := cmd_player()
	_clear_turn_start_marks(p)
	_decay_turn_counters()
	_mark_turn_start_face_up_ids()
	_mark_spell_trap_zone_flags(p)
	_process_turn_monsters(p)
	_raise_banish_counters(p)
	finish()
	return 0


## Limpia el bit 3 de 0xa1194c en los dos jugadores (el rival primero).
func _clear_turn_start_marks(p: int) -> void:
	# `other` es el rival: (-p - 1) & 1 pasa 0 a 1 y 1 a 0.
	var other := (-p - 1) & 1
	for pl: int in [other, p]:
		m.set_u8(0xa1194c + pl * PS, m.u8(0xa1194c + pl * PS) & 0xf7)


## Bits 14-15 de +6 de cada jugador: contador de 2 bits que baja uno si no es 0; si a alguno
## le queda a 0 se limpian los bits altos de los dos.
func _decay_turn_counters() -> void:
	var counter_p := m.u16(0xa1194a)
	if (counter_p >> 14) != 0:
		counter_p = (((counter_p >> 14) - 1) * 0x4000) | (counter_p & 0x3fff)
		m.set_u16(0xa1194a, counter_p)
	var counter_rival := m.u16(0xa1269e)
	if (counter_rival >> 14) != 0:
		counter_rival = (((counter_rival >> 14) - 1) * 0x4000) | (counter_rival & 0x3fff)
		m.set_u16(0xa1269e, counter_rival)
	if (m.u32(0xa1194a) & 0xc000) == 0 or (m.u32(0xa1269e) & 0xc000) == 0:
		m.set_u16(0xa1194a, counter_p & 0x3fff)
		m.set_u16(0xa1269e, counter_rival & 0x3fff)


## A las cartas boca arriba con id 0x2da, 0xf, 0x1ac, 0x243, 0x2e6, 0x458 o 0x536 les marca
## el bit 0x10 de +7 de su zona.
func _mark_turn_start_face_up_ids() -> void:
	for pl in 2:
		for z in 5:
			var zone := DuelMem.zone(pl, z)
			if (m.u8(zone + 6) & 2) == 0:
				continue
			var cid := f401a70(m.u16(zone) & 0xfff)
			if cid in [0x2da, 0xf, 0x1ac, 0x243, 0x2e6, 0x458, 0x536]:
				m.set_u8(zone + 7, m.u8(zone + 7) | 0x10)


## Magias/trampas boca abajo (zonas 5-10): marca el bit 2 de +0x8f si son del jugador en turno
## o si no hay ninguna 0x49c boca arriba en el campo.
func _mark_spell_trap_zone_flags(p: int) -> void:
	for pl in 2:
		# c1/c0: cartas 0x49c boca arriba de cada jugador; deciden el bit 2 de +0x8f.
		var c1 := f542f30(1, 0x49c)
		var c0 := f542f30(0, 0x49c)
		for z in range(5, 11):
			var zone := DuelMem.zone(pl, z)
			if (m.u16(zone) & 0xfff) == 0 or (m.u8(zone + 6) & 2) != 0:
				continue
			var t := ctype(m.u16(zone) & 0xfff)
			if t == 0x15 or (t == 0x16 and (pl == p or c1 + c0 == 0)):
				m.set_u8(zone + 0x8f, m.u8(zone + 0x8f) | 2)


## Monstruos propios: limpia el bit 1 de +7 y trata los ids 0x267, 0x540 y 0x5e9.
func _process_turn_monsters(p: int) -> void:
	for z in 5:
		var zone := DuelMem.zone(p, z)
		var ix := m.u16(zone) & 0xfff
		if ix == 0:
			continue
		m.set_u8(zone + 7, m.u8(zone + 7) & 0xfd)
		if (m.u16(zone + 6) & 2) == 0:
			continue
		var cid := s16(f401a70(ix))
		if cid == 0x267:
			issue(_player_bit(p) | 0x8b, z, 1, 0)
		elif cid == 0x540:
			if (m.u16(zone + 6) & 0x1000) == 0:
				m.set_u16(zone + 6, m.u16(zone + 6) | 0x1200)
		elif cid == 0x5e9:
			m.set_u8(zone + 7, m.u8(zone + 7) | 0x10)
			f54c880(p, ix, (z << 8) | p, 0xb)


## Entradas u16 de 0xa125f8 + q: las de byte bajo 2 y contador < 5 suben el contador.
func _raise_banish_counters(p: int) -> void:
	var q := p * PS
	for i in m.u8(0xa1194a + q):
		var at := 0xa125f8 + q + i * 2
		var v := m.u16(at)
		if (v & 0xff) == 2 and (v >> 8) < 5:
			m.set_u16(at, (((v >> 8) + 1) << 8) | 2)


## 0x02 FUN_0054bdb0: fin de turno del jugador `p`. Antes de cerrarlo:
## - si termina la CPU suena su voz 0x1000003b (Yugi_30), sin mirar el modo (FUN_00402710);
## - decrementa el contador de 3 bits (bits 12-14) de 0xa11954 + q;
## - a cada monstruo propio con contador de turnos (bits 6-8 de las banderas) le emite 0x97
##   con el contador menos uno y, si era el ultimo y el bit 0 de 0xa16181 o el de 0xa133f2
##   esta a 0, lo destruye (f54e250);
## - limpia banderas de fin de turno: bits 11-12 de 0xa1194a, bits 0-2 de +2, el bit 5 de
##   0xa1194b, los bits 0-5 de 0xa133ed, los bits 21-22 de cada entrada de las cinco listas
##   (mano, mazo, fusion, cementerio y excluidas) y el bit 4 de +0x8e de cada zona;
## - si el bit 0 de 0xa16181 o el de 0xa133f2 esta a 0, recorre las zonas y destruye
##   (f54e250) las que tienen vinculo 0x522 o 0x5e8, o la 0x458 boca arriba sin el bit
##   0x1000; para el resto emite 0x87 (zona y jugador en (z << 8) | pl) por los vinculos de
##   tipo 4, por cada id de la tabla 0x5aa874, por 0x403 y, para el jugador del comando, por
##   0x4e7 (argumento extra 0xb si es el jugador 1); la 0x2f9 con el bit 3 de su 0xa1194c se
##   retira (0x72) y se emite 0xa5 con la zona de origen y la libre si hay alguna.
func f54bdb0() -> int:
	var p := cmd_player()
	var q := p * PS
	# FUN_00402710: si termina la CPU suena su voz 0x1000003b (Yugi_30), sin mirar el modo.
	if p != 0:
		present("sound", {"id": 0x1000003b})
	_decay_three_bit_counter(q)
	_expire_monster_turns(p, _player_bit(p))
	_clear_end_of_turn_flags(q)
	_settle_end_of_turn_zones()
	finish()
	return 0


## Contador de 3 bits (12-14) de +0x10 del jugador: baja uno sin tocar el resto.
func _decay_three_bit_counter(q: int) -> void:
	var v := m.u16(0xa11954 + q)
	if ((v >> 12) & 7) != 0:
		m.set_u16(0xa11954 + q, _with_field(v, 0x7000, ((v >> 12) - 1) << 12))


## Monstruos propios con contador de turnos (bits 6-8): 0x97 con el valor menos uno y, si era
## el ultimo, se destruye cuando no hay un marcador de fin de turno.
func _expire_monster_turns(p: int, pbit: int) -> void:
	for z in 5:
		var turns := (m.u16(DuelMem.zone(p, z) + 6) & 0x1c0) >> 6
		if turns == 0:
			continue
		issue(pbit | 0x97, z, turns - 1, 0)
		if ((m.u8(0xa16181) & 1) == 0 or (m.u16(0xa133f2) & 1) == 0) and turns - 1 == 0:
			f54e250(p, z, 1)


## Limpia banderas de fin de turno: bits 11-12 de 0xa1194a, bits 0-2 de +2, el bit 5 de
## 0xa1194b, los bits 0-5 de 0xa133ed, los bits 21-22 de cada entrada de las cinco listas
## (mano, mazo, fusion, cementerio y excluidas) y el bit 4 de +0x8e de cada zona.
func _clear_end_of_turn_flags(q: int) -> void:
	for pl in 2:
		var at := 0xa1194a + pl * PS
		m.set_u16(at, m.u16(at) & 0xe7ff)
		m.set_u16(at + 2, m.u16(at + 2) & 0xfff8)
	m.set_u8(0xa1194b + q, m.u8(0xa1194b + q) & 0xdf)
	m.set_u8(0xa133ed, m.u8(0xa133ed) & 0xc0)
	# Listas [contador, tabla] de mano, mazo, fusion, cementerio y excluidas: quita 0x600000.
	for pl in 2:
		var pq := pl * PS
		for list in [[0xa11946, 0xa11fb8], [0xa11947, 0xa120f8], [0xa11949, 0xa12378],
				[0xa11948, 0xa12238], [0xa1194a, 0xa124b8]]:
			for i in m.u8(list[0] + pq):
				var at: int = list[1] + pq + i * 4
				m.set_u32(at, m.u32(at) & 0xff9fffff)
	for pl in 2:
		for z in 5:
			var at := DuelMem.zone(pl, z) + 0x8e
			m.set_u16(at, m.u16(at) & 0xffef)


## Destruccion y vinculos al cerrar el turno (solo si no hay marcador de fin de turno).
func _settle_end_of_turn_zones() -> void:
	if (m.u8(0xa16181) & 1) != 0 and (m.u16(0xa133f2) & 1) != 0:
		return
	for pl in 2:
		for z in 5:
			var zone := DuelMem.zone(pl, z)
			var ix := m.u16(zone) & 0xfff
			if ix != 0:
				_settle_zone_links(pl, z, zone, ix)


## Cierra una zona al final del turno: la destruye si toca o, si no, emite los comandos de sus
## vinculos y de la retirada de la 0x2f9.
func _settle_zone_links(pl: int, z: int, zone: int, ix: int) -> void:
	# 0x458 boca arriba sin el bit 0x1000, o vinculo 0x522/0x5e8: se destruye.
	var destroy := s16(f401a70(ix)) == 0x458 and (m.u16(zone + 6) & 2) != 0 \
			and (m.u16(zone + 6) & 0x1000) == 0
	if f545620(pl, z, 0x522) != 0:
		destroy = true
	if f545620(pl, z, 0x5e8) != 0 or destroy:
		f54e250(pl, z, 1)
		return
	var where := (z << 8) | pl
	var any4 := false
	for i in m.u16(zone + 0x88):
		if m.u8(zone + 0x48 + i * 2) == 4:
			any4 = true
	if any4:
		f54c880(pl, 0, where, 4)
	# Un 0x87 por cada id de la tabla que tenga vinculo con la zona.
	for i in 12:
		var cid := m.u16(0x5aa874 + i * 2)
		if f545620(pl, z, cid) != 0:
			f54c880(pl, f401ad0(cid), where, 3)
	if f545620(pl, z, 0x403) != 0:
		f54c880(pl, f401ad0(0x403), where, 3)
	if pl == cmd_player() and f545620(pl, z, 0x4e7) != 0:
		f54c880(pl, f401ad0(0x4e7), where, (0xb if pl != 0 else 0) + 3)
	if s16(f401a70(ix)) == 0x2f9 and (m.u8(0xa1194c + pl * PS) & 8) != 0:
		if f543330(pl) > 0:
			var free := f543360(pl)
			f54eed0(pl, ix, z)
			issue(_player_bit(pl) | 0xa5, (z << 8) | (free & 0xff), 0, 0)


## 0x10 FUN_0054c570: reinicia el duelo conservando el mazo principal (0xa120f8, contador
## 0xa11947) y el de fusion (0xa12378, contador 0xa11949) de cada jugador. Los guarda en
## locales, limpia 0x574 bytes de 0xa15c00 y el campo (0x1aac bytes desde 0xa11944, ambos
## jugadores), restaura los mazos, marca los bits 1-3 de 0xa133f2 y pone 8000 LP a los dos.
func f54c570() -> int:
	var save := m.local(0x500)
	var counts := _save_deck_lists(save)
	m.clear(0xa15c00, 0x574)
	m.clear(0xa11944, 0x1aac)
	_restore_deck_lists(save, counts)
	m.set_u8(0xa133f2, m.u8(0xa133f2) | 0xe)
	m.set_u16(0xa11944, 8000)
	m.set_u16(0xa12698, 8000)
	finish()
	return 0


## Guarda los mazos principal y de fusion de cada jugador en `save`: devuelve los contadores
## como [fusion 0, fusion 1, principal 0, principal 1].
func _save_deck_lists(save: int) -> Array[int]:
	var counts: Array[int] = [0, 0, 0, 0]
	for pl in 2:
		counts[pl + 2] = m.u8(0xa11947 + pl * PS)
		m.copy(save + pl * 0x140, 0xa120f8 + pl * PS, 0x140)
		counts[pl] = m.u8(0xa11949 + pl * PS)
		m.copy(save + 0x280 + pl * 0x140, 0xa12378 + pl * PS, 0x140)
	return counts


## Restaura los mazos guardados por _save_deck_lists.
func _restore_deck_lists(save: int, counts: Array[int]) -> void:
	for pl in 2:
		m.set_u8(0xa11947 + pl * PS, counts[pl + 2])
		m.copy(0xa120f8 + pl * PS, save + pl * 0x140, 0x140)
		m.set_u8(0xa11949 + pl * PS, counts[pl])
		m.copy(0xa12378 + pl * PS, save + 0x280 + pl * 0x140, 0x140)


## 0x50-0x55 FUN_00402840: cambio de fase: escribe `phase` en los bits 1-3 de 0xa133f2
## (se guarda phase << 1 y quien lee desplaza a la derecha) y emite "phase". El paso 0
## avanza; despues espera a que no haya animacion y termina.
func f402840(phase: int) -> int:
	if step() == 0:
		next_step()
		m.set_u32(0xa133f2, _with_field(m.u32(0xa133f2), 0xe, phase * 2))
		present("phase", {"p": cmd_player(), "phase": phase})
		return 0
	if not anim_busy():
		finish()
	return 0


## 0x60 FUN_00406710: barajar el mazo del jugador `p` con la semilla del comando (el u32 de
## 0xa14f22, o sea los argumentos a y b). Paso 0: si el mazo esta vacio termina; si no, emite
## "shuffle" y avanza. Paso 1: al quedar libre la animacion siembra el generador
## (rng.srand), baraja (f5426d0(p, 3)) y actualiza la presentacion (f403150); termina.
func f406710() -> int:
	var p := cmd_player()
	# Semilla: los argumentos a y b del comando (u32 en 0xa14f22).
	var seed := m.u32(0xa14f22)
	if step() == 0:
		if m.u8(DuelMem.pl(p) + DuelMem.P_DECK_N) == 0:
			finish()
			return 0
		present("shuffle", {"p": p})
		next_step()
	elif step() == 1:
		if not anim_busy():
			rng.srand(seed)
			f5426d0(p, 3)
			f403150(p)
			finish()
	return 0


## 0x61 FUN_00548e80: robar cartas para el jugador `p`; el contador es el argumento b
## (0xa14f24). Paso 0: avanza y, si el mazo esta vacio, marca la derrota (bit 0 de
## 0xa1194b) y termina. Paso 1: mueve la carta de arriba del mazo a MOVING_CARD, roba
## (f542960) y emite el movimiento del mazo a la ultima posicion de la mano. Paso 2:
## descuenta el contador y, si quedan cartas, retrocede al paso 1; si no, termina.
func f548e80() -> int:
	var p := cmd_player()
	var q := p * PS
	var s := step()
	if s == 0:
		next_step()
		if m.u8(0xa11947 + q) != 0:
			return 0
		m.set_u8(0xa1194b + q, m.u8(0xa1194b + q) | 1)
	elif s == 1:
		f541cb0(DuelMem.MOVING_CARD, 0xa120f8 + q)
		f542960(p)
		var index := m.u16(DuelMem.MOVING_CARD) & 0xfff
		var to := animation_location(p, DuelMem.LOC_HAND, m.u8(DuelMem.pl(p) + DuelMem.P_HAND_N) - 1)
		present_card_motion(3, index, animation_location(p, DuelMem.LOC_DECK), to,
			"draw", {"p": p, "card": f401a70(index)})
		next_step()
		return 0
	elif s == 2:
		# Descuenta el contador; si no queda a 0, vuelve al paso 1 (resta uno al paso).
		m.set_u16(0xa14f24, m.u16(0xa14f24) - 1)
		if m.u16(0xa14f24) != 0:
			var st := m.u32(DuelMem.CMD_STATE) & 0xf01fffff
			m.set_u32(DuelMem.CMD_STATE, st ^ (((st - 1) ^ st) & 0x7f))
			return 0
	finish()
	return 0


## Pasa la carta de la mano `hand_i` del jugador `p` a MOVING_CARD: comprueba que la
## entrada es la que dice el comando, la copia y la marca como movida en la mano.
func _take_from_hand(p: int, hand_i: int) -> void:
	var slot := DuelMem.pl(p) + DuelMem.P_HAND + hand_i * 4
	expect_card(cmd_a(), m.u32(slot), "mano[%d]" % hand_i)
	f541cb0(DuelMem.MOVING_CARD, slot)
	m.set_u32(slot, m.u32(slot) & 0xfffff000)


## 0xc4 FUN_00405750: colocar o invocar un monstruo desde la mano. `a` es el indice de la
## carta y `b` codifica: bits 0-3 zona de monstruo, bits 4-7 posicion en la mano, bit 8
## colocar boca abajo (si no, invocar boca arriba) y bit 9 posicion de batalla (1 = defensa).
## Pasos: 1 mueve la carta de la mano a la zona; 2 avisa "hand_set" si se coloca; 3 espera la
## animacion; 4 asienta el estado (f544e00, f5422b0) y termina.
func f405750() -> int:
	var p := cmd_player()
	var b := cmd_b()
	var bit8 := (b >> 8) & 1
	var z := b & 0xf
	var hand_i := (b & 0xff) >> 4
	var bit9 := (b >> 9) & 1
	match step():
		0:
			next_step()
		1:
			_take_from_hand(p, hand_i)
			present_card_motion(3, f401ad0(cmd_a()), animation_location(p, DuelMem.LOC_HAND, hand_i, bit8 << 1),
				animation_field_location(p, z, bit9 | (bit8 << 1)), "hand_to_monster",
				{"p": p, "card": cmd_a(), "zone": z, "b": b})
			next_step()
		2:
			if bit8 == 0 and card_objects_busy_query.is_valid():
				present("hand_set", {"p": p, "card": cmd_a(), "zone": z, "flags": bit9, "monster": true})
			next_step()
		3:
			if not anim_busy():
				next_step()
		4:
			# f5422b0: bit 9 a la posicion (bit 0) y bit 8 a boca arriba (bit 1).
			f544e00(p)
			f5422b0(p, z, DuelMem.MOVING_CARD, bit9, bit8)
			finish()
		_:
			finish()
	return 0


## 0xc5 FUN_00405950: activar o colocar una magia/trampa desde la mano. `a` es el id de la
## carta y `b` codifica: bits 0-3 zona (si es > 4 se le resta 5), bits 4-7 posicion en la
## mano y bit 8: 1 activar, 0 colocar boca abajo. Las magias de campo (tipo 0x16, subtipo 2)
## van a la zona 10 y el resto a 5 + z. Pasos: 0 reaccion/voz segun c y bit 8; 1 mueve la
## carta de la mano a la zona; 2 avisa "hand_set"/"reaction_flip"; 3 espera; 4 asienta
## (f544e00, f5423a0) y termina.
func f405950() -> int:
	var p := cmd_player()
	var b := cmd_b()
	var index := f401ad0(cmd_a())
	var z := b & 0xf
	var bit8 := (b >> 8) & 1
	var hand_i := (b & 0xff) >> 4
	if z > 4:
		z -= 5
	var field_spell := ctype(index) == 0x16 and csub(index) == 2
	if field_spell: z = 0
	var field_zone := 10 if field_spell else z + 5
	match step():
		0:
			# Con c == 0: colocarla (bit 8 a 0) -> FUN_00402660 -> FUN_004022f0, voz 0x1000003a
			# (Yugi_29) si es la CPU; activarla -> FUN_00402610, reaccion a la carta. Ninguna en
			# el modo 6 (FUN_004373e0).
			if cmd_c() == 0:
				if bit8 == 0:
					if game_mode != 6 and p != 0:
						present("voice", {"id": 0x1000003a})
				else:
					f402610(p, f401a70(index), {"cmd_c5": true})
			next_step()
		1:
			if not anim_busy():
				_take_from_hand(p, hand_i)
				# zona del campo (0-10): magia/trampa = 5 + z, magia de campo = 10
				present_card_motion(3, index, animation_location(p, DuelMem.LOC_HAND, hand_i, bit8 << 1),
					animation_field_location(p, field_zone, bit8 << 1), "hand_to_spell",
					{"p": p, "card": cmd_a(), "zone": field_zone, "b": b})
				next_step()
		2:
			# Al activarla (bit 8) con c == 0: FUN_00402630, bust-up de reaccion (no en modo 6).
			if bit8 == 0 and card_objects_busy_query.is_valid():
				present("hand_set", {"p": p, "card": cmd_a(), "zone": field_zone, "flags": 0, "monster": false})
			elif bit8 != 0 and cmd_c() == 0 and game_mode != 6:
				present("reaction_flip", {"p": p, "card": f401a70(index)})
				if rules_game == "yugi" and game_mode == 5 and p == 0 and ctype(index) == 0x16:
					present("spell_reaction_voice_wait")
			next_step()
		3:
			if not anim_busy():
				next_step()
		4:
			f544e00(p)
			f5423a0(p, z, DuelMem.MOVING_CARD, bit8)
			finish()
		_:
			finish()
	return 0


## 0xf9 FUN_00403960: salto del guion de los tutoriales: 0xfa hace de etiqueta y `a` es su
## identificador. Rebobina la repeticion (_incoming_pos = 0) y avanza la lectura hasta el
## comando 0xfa con el mismo argumento; si no lo encuentra deja la posicion en 0. No mueve el
## comando en curso: solo cambia por donde sigue leyendo la repeticion. (FUN_004360e0/f0/d0,
## FUN_00435ff0 son el iterador de la repeticion).
func f403960() -> int:
	var target := cmd_a()
	_incoming_pos = 0
	while _incoming_pos < _incoming.size():
		_incoming_pos += 1
		if _incoming_pos >= _incoming.size():
			break
		var c := _incoming[_incoming_pos]
		if c[0] == 0xfa and c[1] == target:
			finish()
			return 0
	_incoming_pos = 0
	finish()
	return 0


## 0xf7 FUN_004049b0: guion de tutorial; pide elegir con el cursor (mascara b << 16 | a en el
## objeto de seleccion de la interfaz) y espera a que la interfaz responda, que deja la
## eleccion en 0xa16178 (FUN_00540d80). Sin interfaz se responde con auto_answer. El paso 0
## guarda la mascara y emite "pick_zone"; despues, con auto_answer != -1 contesta
## scripted_answer() y limpia la mascara, y si no, termina cuando la mascara vuelve a 0 (la
## escena la limpia al elegir).
func f4049b0() -> int:
	if step() == 0:
		next_step()
		tutorial_pick_mask = (cmd_b() << 16) + cmd_a()
		present("pick_zone", {"mask": tutorial_pick_mask})
		return 0
	if auto_answer != -1:
		f540d80(scripted_answer())
		tutorial_pick_mask = 0
		finish()
	elif tutorial_pick_mask == 0:
		finish()
	return 0


# --- Entrada de interfaz del original ---------------------------------------------------------
# Estas funciones leen objetos de la interfaz (carta visual bajo el cursor, raton, panel de
# fases) y escriben la accion del cursor. La escena los describe con set_frame_input() antes
# de cada fotograma.

## FUN_005407b0: campo +0x10 de la carta visual bajo el cursor (0 si no hay): devuelve
## ui_hover_card.
func f5407b0() -> int:
	return ui_hover_card


## FUN_005407e0: byte +5 del estado de entrada: hay un objeto bajo el cursor (1 o 0 desde
## ui_hover_object).
func f5407e0() -> int:
	return 1 if ui_hover_object else 0


## FUN_00540b90: el cursor muestra la accion `action` (guarda accion + 1 en cursor_action;
## 0 = ninguna).
func f540b90(action: int) -> int:
	cursor_action = action + 1
	return 0


## FUN_00540bb0: cursor normal, sin accion (cursor_action = 0).
func f540bb0() -> int:
	cursor_action = 0
	return 0


## FUN_0040fe20: marca DAT_005af70c (onda de clic del cursor); solo presentacion, devuelve 0.
func f40fe20() -> int:
	return 0


## FUN_00460f80: ficha del panel de fases bajo el cursor (0-5) o -1: devuelve ui_phase_hover.
func f460f80() -> int:
	return ui_phase_hover
