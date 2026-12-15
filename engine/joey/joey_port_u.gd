class_name JoeyPortU
extends JoeyPortT
## Etapa 4, bloque X: acciones, selectores e invocaciones.
## Fuente: re/out/joey/funcs/005aa180.c..005adec0.c; argumentos de pila cotejados en ASM.
## Extiende JoeyPortT: aqui solo se portan las rutinas de ese rango y el resto lo resuelve la
## cadena base (JoeyPortA..JoeyPortT).

## Accion en curso (u32): bit 0 jugador, bits 1-5 zona, bits 6-13 carga (indice en la mano o
## z * 0x10 + kind segun quien la arme), bits 14-15 cara y posicion (el mismo par que los bits
## 0-1 de las banderas del objeto de zona; ver _ju_ref), bits 16-24 zona de cada tributo,
## bits 25-27 marca de cada tributo y bits 28-30 su origen (mano o campo).
const _JU_ACTION := 0xa55080
## Estado de la accion en curso (u16): bit 0 activa, bits 2-4 codigo de accion, bits 5-11 paso.
const _JU_FLAGS := 0xa5508e

## Solo para la interfaz (no es memoria del original): el tick actual pidió elegir una carta
## del tablero con 5aa440. El adaptador lo pone a false antes de cada tick y lo lee para
## escribir 0xa1340c.
var board_pick_polled := false


## Avanza el paso del guion (bits 5-11 de _JU_FLAGS) en 1; tras 0x7f vuelve a 0.
func _ju_next() -> void:
	var v := m.u16(_JU_FLAGS)
	m.set_u16(_JU_FLAGS, v ^ (((v & 0xffe0) + 0x20 ^ v) & 0xfe0))


## Paso actual del guion: bits 5-11 de _JU_FLAGS (0..0x7f).
func _ju_step() -> int:
	return (m.u16(_JU_FLAGS) >> 5) & 0x7f


## Objeto de zona de la accion en curso: bit 0 de _JU_ACTION = jugador, bits 1-5 = zona.
func _ju_at() -> int:
	var a := m.u32(_JU_ACTION)
	return JoeyMem.zone(a & 1, (a >> 1) & 0x1f)


## Referencia de 16 bits de la accion en curso: bits 0-7 identidad (JoeyMem.ident), bit 8
## jugador, bits 9-12 zona y bits 13-14 cara/posicion. Con `with_face` esos dos bits salen de
## los bits 0-1 de las banderas del objeto de zona; si no, el bit 13 toma el bit 15 de la accion
## y el bit 14 lo anade el llamador.
func _ju_ref(with_face: bool = false) -> int:
	var a := m.u32(_JU_ACTION)
	var e := m.u32(_ju_at())
	var ref := ((a & 1) << 8) | (((a >> 1) & 0xf) << 9) | JoeyMem.ident(e)
	if with_face:
		ref |= (m.u8(_ju_at() + 6) & 3) << 13
	else:
		ref |= ((a >> 15) & 1) << 13
	return ref & 0xffff


## Reempaqueta la seleccion de tributos (`packed`) al campo de tributos de _JU_ACTION (desde el
## bit 16): toma los bits 0-2, 4 y 7 de cada uno de sus tres bytes.
func _ju_tribute(packed: int) -> int:
	var b := (packed >> 8) & 0xff
	var c := (packed >> 16) & 0xff
	return ((((((((c & 0x10) << 1 | b & 0x10) << 1 | packed & 0x10) << 2 | c & 7) << 2 | c & 0x80) << 1 | b & 0x87) << 1 | packed & 0x80) << 2 | packed & 7) << 16


## Paga los tributos marcados en _JU_ACTION: por cada hueco i (bit 25 + i) emite 0x57 con la
## zona (bits 16 + 3i) y el origen (bit 28 + i) en el bit 15 del comando, y despues 577b30 con
## el lado y la zona.
func _ju_pay_tributes() -> void:
	for i in range(3):
		var a := m.u32(_JU_ACTION)
		if a & (0x2000000 << i):
			f5b9170(((a >> (28 + i)) << 15) | 0x57, (a >> (16 + i * 3)) & 7, 0, 0)
	for i in range(3):
		var a := m.u32(_JU_ACTION)
		if a & (0x2000000 << i):
			f577b30((a >> (28 + i)) & 1, (a >> (16 + i * 3)) & 7)


## Joey FUN_005aa180: 1 si la casilla (p, kind, z) cumple el selector `mask` del cursor.
## `kind` es la fila (0 monstruos, 5 magia/trampa, 10 campo, 11 mano) y `z` el indice dentro de
## ella; las filas 12-15 no se pueden elegir. La mitad alta de `mask` (bits 16-31) repite el
## criterio para las casillas del rival (p == (~MODE) & 1).
## Monstruos: bit 4 boca abajo, 5 boca arriba, 6 ataque y 7 defensa.
## Magia/trampa: bit 1 boca abajo y bits 2-3 boca arriba (el 3 solo para trampas, 0x15).
## Campo: bit 1 boca abajo y 2 boca arriba. Mano: bit 0 y z < JoeyMem.P_HAND_N.
func f5aa180(p: int, kind: int, z: int, mask: int) -> int:
	var at := JoeyMem.zone(p, kind + z)
	var card_kind := f4025d0(m.u16(at) & 0xfff) if kind < 10 else mask
	var shift := 16 if p == ((~m.u8(JoeyMem.MODE)) & 1) else 0
	match kind:
		0:
			if mask & (0xf0 << shift) and m.u32(at) & 0xfff:
				var flags := m.u8(at + 6)
				var face := (mask & (0x20 << shift) != 0 and flags & 2 != 0) or (mask & (0x10 << shift) != 0 and flags & 2 == 0)
				var pos := (mask & (0x80 << shift) != 0 and flags & 1 != 0) or (mask & (0x40 << shift) != 0 and flags & 1 == 0)
				return int(face and pos)
		5:
			var selected := mask & (0xe << shift)
			if selected and m.u32(at) & 0xfff:
				if m.u8(at + 6) & 2 == 0:
					return int(mask & (2 << shift) != 0)
				if selected != ((2 << shift) & 0xffff):
					return int(mask & ((8 if card_kind == 0x15 else 4) << shift) != 0)
		10:
			at = JoeyMem.zone(p, 10)
			if m.u32(at) & 0xfff:
				return int(mask & ((4 if m.u16(at + 6) & 2 else 2) << shift) != 0)
		11:
			return int(mask & (1 << shift) != 0 and z < m.u8(JoeyMem.pl(p) + 8))
	return 0


## Joey FUN_005aa440: consulta del selector de casillas. Marca board_pick_polled y, si el
## cursor de la interfaz esta listo (f5beed0), evalua f5aa180 con la casilla pendiente
## (0xa55044 jugador, 0xa55048 fila y 0xa5504c indice, los dos ultimos con signo).
func f5aa440(mask: int) -> int:
	board_pick_polled = true
	if f5beed0():
		return f5aa180(m.u32(0xa55044), _s32(m.u32(0xa55048)), _s32(m.u32(0xa5504c)), mask)
	return 0


## Joey FUN_005aa480: llama a f4182d0 y devuelve los bits 0 y 9 de las teclas (0xa54e54).
func f5aa480() -> int:
	f4182d0()
	return m.u32(0xa54e54) & 0x201


## Joey FUN_005aa490: mueve el cursor de casillas con las direcciones 0x10/0x20/0x40/0x80 y
## con los atajos 0x10000 << i, y lo fija al final con f5bdbd0.
## La casilla sale de 0xa55044/48/4c, o de 0xa55050/54/58 (el cursor fijado) si la interfaz
## esta ocupada (f5bee70); `other` (la casilla es del rival) invierte el sentido de las
## direcciones. `kind` es la fila del cursor (0 monstruos, 5 magia/trampa, 10 campo, 11 mano y
## 12-15 las que f5aa180 no puede elegir): las direcciones 0/1 recorren la fila, con vuelta a
## la vecina en los extremos, y 2/3 cambian de fila segun las tablas de kind; f5bf300 elige la
## casilla al entrar y salir de la mano. Marca el bit 0 de 0xa55040.
## Fuera de partida de red (f44b980() == 0) los atajos saltan a la zona [13, 14, 12, 15][i];
## si no, el atajo i mas bajo (f479b30 suma 12) muestra el texto f402560(i + 0x9c4) y lo envia
## con f5bd090(0xf006, ...).
func f5aa490() -> int:
	var p := m.u32(0xa55044)
	var kind := _s32(m.u32(0xa55048))
	var z := _s32(m.u32(0xa5504c))
	var keys := m.u32(0xa54e54)
	if f5bee70():
		p = m.u32(0xa55050)
		kind = _s32(m.u32(0xa55054))
		z = _s32(m.u32(0xa55058))
	var other := p == ((~m.u8(JoeyMem.MODE)) & 1)
	m.set_u32(0xa55040, m.u32(0xa55040) | 1)
	if f44b980() == 0:
		for i in range(4):
			if keys & (0x10000 << i):
				var dest: int = [13, 14, 12, 15][i]
				f5bdbd0(p ^ int(kind == dest), dest, 0)
				return 0
	elif f48dd20(0) == 0 and keys & 0xfff0000:
		var i := 0
		while keys & (0x10000 << i) == 0:
			i += 1
		if f479b30():
			i += 12
		f48dd00(0, f402560(i + 0x9c4))
		var local := m.local(2)
		m.set_u16(local, i)
		f5bd090(0xf006, local, 2)
	var direction := -1
	if keys & 0x20:
		direction = 1 if other else 0
	elif keys & 0x10:
		direction = 0 if other else 1
	elif keys & 0x40:
		direction = 3 if other else 2
	elif keys & 0x80:
		direction = 2 if other else 3
	if direction < 0 or kind not in [0, 5, 10, 11, 12, 13, 14, 15]:
		return 0
	if direction < 2:
		if kind == 11:
			var count := m.u8(JoeyMem.pl(p) + 8)
			if count == 0:
				return 0
			z = (z + 1 if z < count - 1 else 0) if direction == 1 else (z - 1 if z > 0 else count - 1)
		elif kind in [0, 5]:
			if direction == 1:
				if z < 4:
					z += 1
				else:
					kind = 14 if kind == 0 else 13
					z = 0
			elif z > 0:
				z -= 1
			else:
				kind = 10 if kind == 0 else 12
				z = 0
		elif direction == 1:
			kind = {10: 0, 12: 5, 13: 12, 14: 10, 15: 10}[kind]
			z = 0
		else:
			kind = {10: 14, 12: 13, 13: 5, 14: 0, 15: 0}[kind]
			z = 4 if kind in [0, 5] else 0
	elif direction == 3:
		if kind == 11:
			z = f5bf300(p, 11, z, 1 - p, 11)
			p = 1 - p
		elif kind in [5, 12, 13]:
				z = f5bf300(p, kind, z, p, 11)
				kind = 11
		else:
			kind = {0: 5, 10: 12, 14: 13, 15: 14}[kind]
			if kind != 5:
				z = 0
	else:
		if kind == 0:
			p = 1 - p
			z = 4 - z
		elif kind == 5:
			kind = 0
		elif kind == 11:
			z = f5bf300(p, 11, z, p, 5)
			kind = 5
		elif kind in [10, 15]:
			p = 1 - p
			kind = 15 if kind == 10 else 10
			z = 0
		else:
			kind = {12: 10, 13: 14, 14: 15}[kind]
			z = 0
	f5bdbd0(p, kind, z)
	f44ef40(0)
	return 0


## Joey FUN_005aab30: 1 si hay alguna zona de monstruo libre (f56a030) o alguna zona 0-4 que p
## controle (f56a0d0 con mode 0, f56a140 si no) y este desbloqueada (f569e10).
func f5aab30(p: int, mode: int) -> int:
	if _s32(f56a030(p)) >= 0:
		return 1
	for z in range(5):
		if (f56a0d0(p, p, z) if mode == 0 else f56a140(p, p, z)) and f569e10(p, z):
			return 1
	return 0


## Avisa la ayuda `code` (f45e240) si p es el jugador local y devuelve `value`.
func _ju_error(p: int, code: int, value: int = 0) -> int:
	if p == m.u32(JoeyMem.MODE) & 1:
		f45e240(code)
	return value


## Joey FUN_005aab90: mascara de acciones de invocacion normal de `card` para p: 1 invocar y
## 0x10 colocar boca abajo. 0 si la carta no es un monstruo (402690) o 567a00(card); tras el
## bloqueo (56b440), el limite de vida (570a10) y el permiso de 570a70, que avisan con
## _ju_error, el nivel <= 4 exige zona libre (f56a000) y el resto tributos (f56a200) y una
## zona que los acepte (f5aab30). 0x4e2 con una sola carta en la mano se invoca sin tributos
## si hay zona. Los errores conservan la mascara parcial ya calculada.
func f5aab90(p: int, card: int) -> int:
	if card & 0xffff == 0 or f402690(card) == 0:
		return 0
	if f56b440(card & 0xffff, 0xffffffff):
		return _ju_error(p, 0x10)
	if f570a10(p, card & 0xffff) == 0:
		return _ju_error(p, 0x17)
	if f567a00(card):
		return 0
	var normal := 1
	var settable := 0x10
	if f570a70(p) == 0:
		if f5699c0(0x47f):
			settable = 0
		normal = 0
		_ju_error(p, 0x11)
	var result := 0
	if s16(f4022e0(card)) == 0x4e2 and m.u8(JoeyMem.pl(p) + 8) == 1 and f56a000(p):
		result = normal
	var level := f4026c0(card) & 0xffff
	if level <= 4:
		if f56a000(p) == 0:
			return _ju_error(p, 0xb, result)
	else:
		if _s32(f56a200(p, 0xffffffff)) < (1 if level <= 6 else 2):
			return _ju_error(p, 0, result)
		if f5aab30(p, 0) == 0:
			return _ju_error(p, 0xb, result)
	return result | settable | normal


## Joey FUN_005aae00: 0xc00 si `card` puede invocarse por una via especial y 0 si no. El id
## decide la comprobacion: 0x37/0x38/0x42 -> f5ab1a0, 0x175 -> f5ab280, 0x17a -> zona libre y
## 0x4db, 0x2d6-0x2d8/0x2fe -> con 569cb0, nivel <= 4 exige zona libre y el resto tributos
## (56a290/f5aab30), 0x34d -> f5ab3f0, 0x4e9 -> f5ab580, 0x546 -> con zona libre, que el rival
## supere en mas de uno los monstruos de p, 0x5ea-0x5ef -> f5ab640, 0x5f0 -> zona libre. Antes, el
## bloqueo (56b440, salvo 0x17a) y 570a10/570b40 con sus avisos.
func f5aae00(p: int, card: int) -> int:
	if card & 0xffff == 0 or f402690(card) == 0:
		return 0
	var id := f4022e0(card) & 0xffff
	if id != 0x17a and f56b440(card & 0xffff, 0xffffffff):
		return _ju_error(p, 0x10)
	if f570a10(p, card & 0xffff) == 0:
		return _ju_error(p, 0x17)
	if f570b40(p) == 0:
		return _ju_error(p, 0x11)
	var ok := 0
	match id:
		0x37, 0x38, 0x42: ok = f5ab1a0(p, card & 0xffff)
		0x175: ok = f5ab280(p)
		0x17a: ok = int(f56a000(p) != 0 and f5699c0(0x4db) != 0)
		0x2d6, 0x2d7, 0x2d8, 0x2fe:
			if f569cb0(p):
				var level := f4026c0(card) & 0xffff
				if level <= 4:
					ok = f56a000(p)
				else:
					if _s32(f56a290(p, 0xffffffff)) < (1 if level <= 6 else 2):
						return _ju_error(p, 0)
					ok = f5aab30(p, 1)
				if ok == 0:
					return _ju_error(p, 0xb)
		0x34d: ok = f5ab3f0(p)
		0x4e9: ok = f5ab580(p)
		0x546:
			if f56a000(p):
				ok = int(_s32(f569d50(1 - p)) > _s32(f569d50(p)) + 1)
		0x5ea, 0x5eb, 0x5ec, 0x5ed, 0x5ee, 0x5ef: ok = f5ab640(p, card)
		0x5f0: ok = f56a000(p)
	return 0xc00 if ok else 0


## Joey FUN_005ab1a0: 1 si f579a00 acepta `card` en alguna zona 0-4 de p que este libre o
## desbloqueada (f56a000 o f569e10), o, si p tiene zona libre, en alguna del rival.
func f5ab1a0(p: int, card: int) -> int:
	var local := m.local(20)
	m.set_u16(local, card)
	m.set_u32(local + 2, (p & 1) | 0x16)
	for z in range(5):
		if f579a00(local, (z << 8) | (p & 0xff)):
			if f56a000(p) or f569e10(p, z):
				return 1
	if f56a000(p):
		for z in range(5):
			if f579a00(local, (z << 8) | ((1 - p) & 0xff)):
				return 1
	return 0


## Piezas exigidas por una invocacion (f5ab280, f5ab3f0): 1 si p tiene todos los `ids`, cada
## uno en una zona 0-4 de p que controla (f56a140) o del rival boca arriba, o, con `grave`, en
## el cementerio (f56d2c0). Ademas hace falta alguna zona libre o desbloqueada (f56a000 +
## f569e10) y que no haya 0x58a en juego.
func _ju_parts(p: int, ids: Array, grave: bool) -> int:
	var available := f56a000(p)
	if _s32(f5699c0(0x58a)) > 0:
		return 0
	for id: int in ids:
		var index := f402460(id) & 0xffff
		var found := false
		for z in range(5):
			if m.u32(JoeyMem.zone(p, z)) & 0xfff == index and f56a140(p, p, z):
				found = true
				if f569e10(p, z):
					available += 1
		for z in range(5):
			var at := JoeyMem.zone(1 - p, z)
			if m.u32(at) & 0xfff == index and f56a140(p, 1 - p, z) and m.u8(at + 6) & 2:
				found = true
				break
		if grave:
			if f56d2c0(p, id) == 0 and not found:
				return 0
		elif not found:
			return 0
	return int(available != 0)


## Joey FUN_005ab280: exige las piezas 0x172, 0x173 y 0x174 (_ju_parts sin cementerio).
func f5ab280(p: int) -> int:
	return _ju_parts(p, [0x172, 0x173, 0x174], false)


## Joey FUN_005ab3f0: exige las piezas 0x2e1, 0x2f4 y 800, contando el cementerio (_ju_parts
## con grave).
func f5ab3f0(p: int) -> int:
	return _ju_parts(p, [0x2e1, 0x2f4, 800], true)


## Joey FUN_005ab580: 1 si no hay 0x58a en juego, p tiene mas de un monstruo (f56a290 > 1) y
## hay un 0x582/0x584 boca arriba en alguna zona de monstruo de ambos lados.
func f5ab580(p: int) -> int:
	if _s32(f5699c0(0x58a)) < 1 and _s32(f56a290(p, 0xffffffff)) > 1:
		for q in range(2):
			for z in range(5):
				if f56a140(p, p ^ q, z) and s16(f4022e0(m.u16(JoeyMem.zone(p ^ q, z)) & 0xfff)) in [0x582, 0x584]:
					return 1
	return 0


## Joey FUN_005ab640: condiciones de las invocaciones 0x5ea-0x5ef: p debe poder actuar
## (f570b40 y f570bb0), tener zona libre o el campo 0x60f, y tributos suficientes (3 para
## 0x5ea, 2 para 0x5eb y 1 para el resto), contados con el campo 0x60f (f56f6d0 para 0x5ea,
## f56f9e0 igual a 402650 para el resto) o con f599e30.
func f5ab640(p: int, card: int) -> int:
	var field := f5709d0(p, 0x60f)
	if f570b40(p) == 0 or f570bb0(p) == 0:
		return 0
	if f56a000(p) == 0 and field == 0:
		return 0
	var id := s16(f4022e0(card))
	var need := 3 if id == 0x5ea else (2 if id == 0x5eb else 1)
	if field:
		for z in range(5):
			if m.u32(JoeyMem.zone(p, z)) & 0xfff:
				var same := s16(f56f6d0(p, z)) == 3 if id == 0x5ea else s16(f56f9e0(p, z)) == s16(f402650(card))
				if same:
					need -= 1
					if need == 0:
						return 1
		return 0
	return int(need <= _s32(f599e30(p, f4022e0(card), 0)))


## Joey FUN_005ab7a0: 1 si el id de `card` esta en la lista de 0x37, 0x38, 0x42, 0x175,
## 0x2d6-0x2d8, 0x2fe, 0x34d, 0x4b2, 0x4e9, 0x546, 0x5ea-0x5f0; f5ad350 lo usa para pasar al
## paso 3 (0x60) o al 8 (0x100).
func f5ab7a0(card: int) -> int:
	return int((f4022e0(card) & 0xffff) in [0x37, 0x38, 0x42, 0x175, 0x2d6, 0x2d7, 0x2d8, 0x2fe, 0x34d, 0x4b2, 0x4e9, 0x546, 0x5ea, 0x5eb, 0x5ec, 0x5ed, 0x5ee, 0x5ef, 0x5f0])


## Joey FUN_005ab820: despacha la accion en curso (bit 0 de _JU_FLAGS activa, bits 2-4 el
## codigo) a su guion: 1 f5abd00, 2 f5ac870, 3 f5ac990, 4 f5acf10, 5 f5ad210, 6 f5ad350.
## Devuelve 1 mientras el guion no termine. Al terminar limpia el bit 0 y, si la casilla tiene
## carta, emite el evento de presentacion (f598590) con event 5/8 para las acciones 1-2 segun
## el bit 14, 7/6 para la 3 segun 5675f0 y 7 para el resto; antes anuncia el 0x595 de su
## propietario (0xa5508c bit 0x20) y, con la carta boca arriba, aplica los efectos de 0x610 y de los ids
## 0x2d6-0x2d8/0x2fe y 0x2ef. Con el bit 1 de _JU_FLAGS puesto y la accion del mismo lado que
## el bit 0 de MODE envia 0xf05b.
func f5ab820() -> int:
	if m.u16(_JU_FLAGS) & 1 == 0:
		return 0
	var a := m.u32(_JU_ACTION)
	if m.u16(_JU_FLAGS) & 2 == 0 or m.u32(JoeyMem.MODE) & 1 == a & 1:
		var action := (m.u8(_JU_FLAGS) >> 2) & 7
		var done := 1
		match action:
			1: done = f5abd00()
			2: done = f5ac870()
			3: done = f5ac990()
			4: done = f5acf10()
			5: done = f5ad210()
			6: done = f5ad350()
		if done == 0:
			return 1
	elif m.u8(0xa58260) & 0x40 == 0:
		return 1
	m.set_u16(_JU_FLAGS, m.u16(_JU_FLAGS) & 0xfffe)
	a = m.u32(_JU_ACTION)
	var at := _ju_at()
	var entry := m.u32(at)
	if entry & 0xfff:
		var face := m.u8(at + 6) & 2
		var card := entry & 0xfff
		var ref := _ju_ref() | (((a >> 14) & 1) << 14)
		var action := (m.u8(_JU_FLAGS) >> 2) & 7
		var event := 7
		if action in [1, 2]:
			event = 5 if a & 0x4000 else 8
		elif action == 3:
			event = 7 if f5675f0(card) else 6
		if m.u8(0xa5508c) & 0x20:
			var owner := (entry >> 12) & 1
			for z in range(5, 10):
				var e := m.u32(JoeyMem.zone(owner, z))
				if s16(f4022e0(e & 0xfff)) == 0x595:
					if m.u8(0xa55c94) == 0:
						f5ba490(((((event & 0x3f) | (owner << 6)) << 9 | z | 0x20) << 16) | (e & 0xfff), JoeyMem.ident(e), ref)
					else:
						f5b9170(_jq_op(owner, 0x88), z, 1, 0)
		if face:
			if f56c460(a & 1, (a >> 1) & 0x1f) == 0 and f5699c0(0x610):
				f5b9170((a << 15) | 0x1e, 0x610, 1, 0)
				f579990(a & 1, (a >> 1) & 0x1f, 0x12, 1)
			if f56b440(card, JoeyMem.ident(m.u32(_ju_at()))) == 0:
				match f4022e0(card) & 0xffff:
					0x2d6, 0x2d7, 0x2d8, 0x2fe:
						f579990(a & 1, (a >> 1) & 0x1f, 0x12, 1)
					0x2ef:
						f578390(a & 1, f402460(0x2ef), (a >> 1) & 0x1f)
						f59ccf0()
		f598590(m.u16(JoeyMem.TURN) & 1, event, ref)
	if m.u16(_JU_FLAGS) & 2 and m.u32(JoeyMem.MODE) & 1 == m.u32(_JU_ACTION) & 1:
		f5bd050(0xf05b, 0, 0, 0)
	return m.u8(_JU_FLAGS) & 1


## Guion de la accion 1 (f5ab820): fase 1 paga los tributos (_ju_pay_tributes) y anuncia
## 0xe6/0xce; fase 2 elige boca arriba (0x6f, paso 3) o boca abajo (paso 10); fases 3-7
## seleccionan tributos con f5ac310(0x20); fase 8 exige la casilla ocupada, anuncia 0x92,
## aplica 59cb10 y los efectos de los ids 0x1f3/0x267/0x455/0x462/0x4d8/0x4de/0x534,
## 0x31c y 0x45e/0x585, y avanza el paso.
func f5abd00() -> int:
	var a := m.u32(_JU_ACTION)
	var phase := _ju_step()
	if phase == 0:
		m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf03f) | 0x20)
		phase = 1
	match phase:
		1:
			if a & 0x4000:
				f5b9170((a << 15) | 0xe6, f4022e0(m.u16(0xa55084)), 0, ((a >> 26) & 1) + ((a >> 25) & 1))
			_ju_pay_tributes()
			a = m.u32(_JU_ACTION)
			f5b9170((a << 15) | 0xce, f4022e0(m.u16(0xa55084)), (((a >> 1) & 0x1f) << 8) | ((a >> 6) & 0xff), (((a >> 15) & 1) << 8) | ((a >> 14) & 1))
			_ju_next()
			return 0
		2:
			if a & 0x4000:
				f5b9170((a << 15) | 0x6f, f4022e0(m.u16(0xa55084)), (a >> 1) & 0x1f, 0)
				m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf07f) | 0x60)
			else:
				m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf15f) | 0x140)
			return 0
		3, 4, 5, 6, 7:
			return f5ac310(0x20)
		8:
			if m.u32(_ju_at()) & 0xfff == 0:
				return 1
			f5b9170((a << 15) | 0x92, (a >> 1) & 0x1f, m.u16(0xa5508c) | (m.u32(_ju_at()) & 0xffff0000), 0)
			f59cb10(a & 1, (a >> 1) & 0x1f)
			a = m.u32(_JU_ACTION)
			var card := m.u16(0xa55084)
			if a & 0x4000 and f56b440(card, JoeyMem.ident(m.u32(_ju_at()))) == 0:
				var ref := _ju_ref()
				var id := f4022e0(card) & 0xffff
				if id in [0x1f3, 0x267, 0x455, 0x462, 0x4d8, 0x4de, 0x534]:
					f5ba490((((a & 0x3e) | (a << 16) | 0x1440) << 15) | card, JoeyMem.ident(m.u32(_ju_at())), ref)
				elif id == 0x31c and a & 0x8000 == 0:
					f575190(a & 1, (a >> 1) & 0x1f, 0, 0, 0)
				elif id in [0x45e, 0x585]:
					f578390(a & 1, card, (a >> 1) & 0x1f)
					f577840(a & 1, (a >> 1) & 0x1f, 0, card)
			_ju_next()
			return 0
	return 1


## Fases 3-7 compartidas por los guiones de f5abd00 (event 0x20), f5ac990 (0x21) y f5ad350
## (0x22); `event` viaja junto al lado y la zona en el bloque local de f57e650.
## Fase 3: fija el lado del turno en 0xa55090 y pasa a la 4; deja el paso 8 si hay mas de una
## activacion (0xa55c80) y devuelve 1 si la casilla esta vacia.
## Fase 4: recorre candidatos (id de la tabla 0x5dd0a4, indice en los bits 7-14 de 0xa55090)
## mientras (0xa55090 & 0x7f80) < 0x100; si f57e650 acepta el candidato lo anuncia con
## f5bcf40 y pasa a la fase 5. Al agotarse cambia de lado.
## Fase 5: espera la respuesta (0xa57822) antes de avanzar.
## Fase 6: anuncia 0x91 y el evento de la casilla (f5ba490).
## Fase 7: espera a f5bbe40 y deja el paso 8 si no hay nada.
func f5ac310(event: int) -> int:
	var ref := _ju_ref(true)
	var phase := _ju_step()
	var work := m.u32(0xa55090)
	if phase == 3:
		if m.u16(0xa55c80) > 1:
			m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf11f) | 0x100)
			return 0
		if m.u32(JoeyMem.zone((ref >> 8) & 1, (ref >> 9) & 0xf)) & 0xfff == 0:
			return 1
		m.set_u16(0xa55c94, m.u16(0xa55c94) & 0x80ff)
		m.set_u16(0xa55090, (work & 0x8000) | (m.u16(JoeyMem.TURN) & 1))
		m.set_u8(0xa57822, 0)
		_ju_next()
		phase = 4
	if phase == 4:
		while m.u32(0xa55090) & 0x7f80 < 0x100:
			work = m.u32(0xa55090)
			var p := work & 0x7f
			var id := m.u16(0x5dd0a4 + (((work & 0xffff) >> 7) & 0xff) * 2)
			if f56aa50(p, id):
				var local := m.local(20)
				m.set_u16(local, f402460(id))
				var zone := f56a9e0(p, id)
				m.set_u16(local + 2, ((((event & 0x3f) << 5) | (zone & 0x1f)) << 1) | (p & 1))
				m.set_u16(local + 4, JoeyMem.ident(m.u32(JoeyMem.zone(work & 1, (zone & 0x1f)))) << 5)
				m.set_u16(local + 16, ref)
				if f57e650(local, 0):
					f5bcf40(p, id)
					_ju_next()
					return 0
			var v := m.u16(0xa55090)
			m.set_u16(0xa55090, v ^ (((v & 0xff80) + 0x80 ^ v) & 0x7f80))
		work = m.u32(0xa55090)
		var toggled := work ^ (((1 - (work & 0x7f)) ^ work) & 0x7f)
		m.set_u32(0xa55090, toggled & 0xffff807f)
		if m.u16(JoeyMem.TURN) & 1 == toggled & 0x7f:
			m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf11f) | 0x100)
		return 0
	match phase:
		5:
			if m.u8(0xa57822) == 0:
				var v := m.u16(0xa55090)
				m.set_u16(0xa55090, v ^ (((v & 0xff80) + 0x80 ^ v) & 0x7f80))
				v = m.u16(_JU_FLAGS)
				m.set_u16(_JU_FLAGS, v ^ (((v & 0xffe0) - 1 ^ v) & 0xfe0))
			else:
				_ju_next()
			return 0
		6:
			var p := work & 0x7f
			var z := f56a9e0(p, m.u16(0x5dd0a4 + (((work & 0xffff) >> 7) & 0xff) * 2))
			f5b9170(_jq_op(p, 0x91), z, 0, 0)
			var e := m.u32(JoeyMem.zone(work & 1, z))
			f5ba490(((((p << 6) | (event & 0x3f)) << 9) | (z & 0x1f)) << 16 | (e & 0xfff), JoeyMem.ident(e), ref)
			_ju_next()
			return 0
		7:
			if f5bbe40() == 0:
				m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf11f) | 0x100)
			return 0
	return 1


## Pregunta la posicion de la carta de la mano: si el jugador a&1 se controla en local
## (MODE bits 1-2), f5ae270 la calcula (bit 14 de la accion como condicion) y la guarda en
## 0xa558b4; si no, muestra la ayuda 0xf7 y la pide con f5bf9a0(6, id | (~a >> 14 & 1) << 16).
func _ju_position_prompt() -> void:
	var a := m.u32(_JU_ACTION)
	if ((m.u32(JoeyMem.MODE) >> 1) >> (a & 1)) & 1:
		m.set_u16(0xa558b4, f5ae270(a & 1, m.u16(0xa55084), (a >> 14) & 1, 0))
	else:
		f5bf800(0xf7)
		f5bf9a0(6, (f4022e0(m.u16(0xa55084)) & 0xffff) | (((~a >> 14) & 1) << 16))
	_ju_next()


## Guarda la posicion elegida (0xa558b4) en el bit 15 de la accion y pone el bit 14 si la
## eleccion es 0.
func _ju_position_answer() -> void:
	var a := m.u32(_JU_ACTION)
	a = (a & 0xffff7fff) | ((m.u8(0xa558b4) & 1) << 15)
	if m.u16(0xa558b4) & 1 == 0:
		a |= 0x4000
	m.set_u32(_JU_ACTION, a)


## Guion de la accion 2 (f5ab820): fase 0 pregunta la posicion, fase 1 la guarda y sigue con
## el guion de la accion 1 (f5abd00).
func f5ac870() -> int:
	var phase := _ju_step()
	if phase == 0:
		_ju_position_prompt()
		return 0
	if phase == 1:
		_ju_position_answer()
	return f5abd00()


## Guion de la accion 3 (f5ab820): fase 0 anuncia 0xe6 y la posicion (0x7f si el bit 0 de las
## banderas de la casilla, 0x80 si no) y la guarda en 0xa55092; fase 1 anuncia 0x6f con el
## resultado de 5675f0; fase 2, con nivel < 3 y 0x2ae en juego, lo anuncia y pide f577840;
## fases 3-7 seleccionan tributos (f5ac310(0x21)); fase 8 exige la casilla ocupada, anuncia
## 0x92, fija el bit 0x11 del estado (f579990), aplica 59cb10 y los efectos de los ids
## 0x1f3/0x267/0x455/0x462/0x4d8/0x4de/0x534 (y 0x5e segun 0xa55092), 0x31c, y si 567620 lo
## marca y f57ee80 lo resuelve anuncia 0xad y f5ba490.
func f5ac990() -> int:
	var a := m.u32(_JU_ACTION)
	var card := m.u16(0xa55084)
	match _ju_step():
		0:
			f5b9170((a << 15) | 0xe6, f4022e0(card), 0, 3)
			if m.u8(_ju_at() + 6) & 1:
				f5b9170((a << 15) | 0x7f, (a >> 1) & 0x1f, 1, 1)
				m.set_u16(0xa55092, (m.u16(0xa55092) & 0xff01) | 1)
			else:
				f5b9170((a << 15) | 0x80, (a >> 1) & 0x1f, 1, 2)
				m.set_u16(0xa55092, m.u16(0xa55092) & 0xff00)
		1:
			var effect := f5675f0(card)
			f5b9170((a << 15) | 0x6f, f4022e0(card), (a >> 1) & 0x1f, int(effect != 0) + 1)
		2:
			if f4026c0(card) & 0xffff < 3 and _s32(f5699c0(0x2ae)) > 0:
				f5b9170((a << 15) | 0x1e, 0x2ae, 1, 0)
				var count := f5699a0(1 - (a & 1), 0x2ae)
				f577840(a & 1, (a >> 1) & 0x1f, int(_s32(count) > 0), card)
				return 1
		3, 4, 5, 6, 7:
			return f5ac310(0x21)
		8:
			if m.u32(_ju_at()) & 0xfff == 0:
				return 1
			f5b9170((a << 15) | 0x92, (a >> 1) & 0x1f, m.u16(0xa5508c), 0)
			f579990(a & 1, (a >> 1) & 0x1f, 0x11, 1)
			f59cb10(a & 1, (a >> 1) & 0x1f)
			var ref := _ju_ref()
			var id := f4022e0(card) & 0xffff
			if id in [0x1f3, 0x267, 0x455, 0x462, 0x4d8, 0x4de, 0x534] or (id == 0x5e and m.u8(0xa55092)):
				f5ba490((((a & 0x3e) | (a << 16) | 0x1840) << 15) | card, ref & 0xff, ref)
			elif id == 0x31c and a & 0x8000 == 0:
				f575190(a & 1, (a >> 1) & 0x1f, 0, 0, 0)
			if f567620(card, 0):
				var packed := (((a & 0x3e) | (a << 16) | 0x1840) << 15) | card
				if f57ee80(packed, ref & 0xff, ref):
					f5b9170((a << 15) | 0xad, f4022e0(card), 0, 0)
					f5ba490(packed, ref & 0xff, ref)
			_ju_next()
			return 0
		_:
			return 1
	_ju_next()
	return 0


## Anuncia el destino del movimiento (0x70): zona (bits 1-5), jugador (bit 0) y la entrada de
## 0xa55088 con su cara y posicion (bits 14-15 de la accion).
func _ju_relocate_command() -> void:
	var a := m.u32(_JU_ACTION)
	f5b9170(0x70, (((a >> 1) & 0x1f) << 8) | (a & 1), JoeyMem.ident(m.u32(0xa55088)), (((a >> 15) & 1) << 8) | ((a >> 14) & 1))


## Cierra el movimiento: 1 si la casilla esta vacia; si no, anuncia 0x92 con la entrada y
## 0xa5508c y, con el bit 14 de la accion, emite f5ba490 para los ids 0x4de/0x5f6. Avanza el
## paso.
func _ju_relocate_finish() -> int:
	var a := m.u32(_JU_ACTION)
	if m.u32(_ju_at()) & 0xfff == 0:
		return 1
	f5b9170((a << 15) | 0x92, (a >> 1) & 0x1f, (m.u32(_ju_at()) & 0xffff0000) | m.u16(0xa5508c), 0)
	if a & 0x4000:
		var ref := _ju_ref()
		if s16(f4022e0(m.u16(0xa55084))) in [0x4de, 0x5f6]:
			f5ba490((((a & 0x3e) | (a << 16) | 0x1c40) << 15) | m.u16(0xa55084), ref & 0xff, ref)
	_ju_next()
	return 0


## Guion de la accion 4 (f5ab820): fase 0 fija el paso en 2; fase 2 anuncia 0xe6 con 4 y
## avanza; fase 3 anuncia el destino (0xa5 para los ids 0x780-0x783, _ju_relocate_command si
## no); fase 4 cierra con _ju_relocate_finish.
func f5acf10() -> int:
	var a := m.u32(_JU_ACTION)
	var phase := _ju_step()
	if phase == 0:
		m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf05f) | 0x40)
		phase = 2
	match phase:
		2:
			if a & 0x4000:
				f5b9170((a << 15) | 0xe6, f4022e0(m.u16(0xa55084)), 0, 4)
			_ju_next()
			return 0
		3:
			var id := f4022e0(m.u16(0xa55084)) & 0xffff
			if id >= 0x780 and (f4022e0(m.u16(0xa55084)) & 0xffff) < 0x784:
				f5b9170((a << 15) | 0xa5, (((((a >> 15) & 1) | (((a >> 1) & 0xff) << 3)) << 1 | ((a >> 14) & 1)) & 0xff) << 8, m.u16(0xa55088), m.u16(0xa5508a))
			else:
				_ju_relocate_command()
			_ju_next()
			return 0
		4:
			return _ju_relocate_finish()
	return 1


## Guion de la accion 5 (f5ab820): fase 0 pregunta la posicion, fase 1 la guarda y sigue con
## el guion de la accion 4 (f5acf10).
func f5ad210() -> int:
	var phase := _ju_step()
	if phase == 0:
		_ju_position_prompt()
		return 0
	if phase == 1:
		_ju_position_answer()
		_ju_next()
	return f5acf10()


## Guion de la accion 6 (f5ab820): fase 0 anuncia 0xe6 con 5, paga tributos y avanza; fase 1
## anuncia el destino y pasa al paso 3 (0x60) si el id esta en f5ab7a0 (si no, al 8); fases
## 3-7 seleccionan tributos (f5ac310(0x22)); fase 8 cierra con _ju_relocate_finish.
func f5ad350() -> int:
	var a := m.u32(_JU_ACTION)
	match _ju_step():
		0:
			if a & 0x4000:
				f5b9170((a << 15) | 0xe6, f4022e0(m.u16(0xa55084)), 0, 5)
			_ju_pay_tributes()
			_ju_next()
			return 0
		1:
			_ju_relocate_command()
			if f5ab7a0(m.u16(0xa55084)) == 0:
				m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf11f) | 0x100)
			else:
				m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf07f) | 0x60)
			return 0
		3, 4, 5, 6, 7:
			return f5ac310(0x22)
		8:
			return _ju_relocate_finish()
	return 1


## Deja _JU_FLAGS con el codigo 0 y el paso 0 (bits 0-1 en 3) y limpia 0xa55090 (salvo el
## bit 15) y el byte bajo de 0xa55092.
func f5ad710() -> int:
	m.set_u16(0xa55090, m.u16(0xa55090) & 0x8000)
	m.set_u16(0xa55092, m.u16(0xa55092) & 0xff00)
	m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf01f) | 3)
	return 0


## Arma la accion 1 desde la mano: `hand` (bits 6-13) y `dest` (bits 1-5) sobre la accion
## anterior (conserva sus bits 14-31 salvo los de tributos), con `tributes` en el campo de
## tributos y la cara en el bit 14 (con cara 0 pone el bit 15); 0x47f fuerza el bit 14.
## Guarda la carta de la mano en 0xa55084, deja 0xa5508c en 2 y el paso 1, y llama a f59d040
## y f5ad8c0.
func f5ad740(p: int, hand: int, dest: int, tributes: int, face: int) -> int:
	if _s32(dest) < 0:
		return 0
	var a := (((hand & 0xff) << 5) | (dest & 0x1f)) << 1
	var old := (m.u32(_JU_ACTION) & 0xffffc000) ^ (p & 1)
	a |= (old & 0xffffbfff) | 0x8000 if face == 0 else (old & 0xffff7fff) | 0x4000
	if f5699c0(0x47f):
		a |= 0x4000
	a = (a & 0xf1ffffff) if tributes == 0 else (_ju_tribute(tributes) | (a & 0x8000ffff))
	m.set_u32(_JU_ACTION, a)
	m.set_u16(0xa5508c, 2)
	m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xffe7) | 4)
	m.set_u16(0xa55084, m.u32(0xa56434 + hand * 4 + (p & 1) * 0xd44) & 0xfff)
	f59d040(p)
	f5ad8c0()
	return 0


## Cierra el armado: deja el paso 1 y limpia 0xa55090 (salvo el bit 15) y el byte bajo de
## 0xa55092; marca el bit 0x10 de las banderas del jugador (f579930) si la accion lleva el
## bit 14 o 0xa5508c el bit 4; y si TURN tiene el bit 0x10 y la accion es del rival
## ((~MODE) & 1 == a & 1), pone el bit 1 de _JU_FLAGS, envia 0xf05a y limpia el bit 6 de
## 0xa58260.
func f5ad8c0() -> int:
	m.set_u16(0xa55090, m.u16(0xa55090) & 0x8000)
	m.set_u16(0xa55092, m.u16(0xa55092) & 0xff00)
	m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xf01d) | 1)
	var a := m.u32(_JU_ACTION)
	if a & 0x4000 or m.u8(0xa5508c) & 4:
		f579930(a & 1, 0x10, 1)
	if m.u16(JoeyMem.TURN) & 0x10 and (~m.u8(JoeyMem.MODE)) & 1 == a & 1:
		m.set_u16(_JU_FLAGS, m.u16(_JU_FLAGS) | 2)
		f5bd090(0xf05a, _JU_ACTION, 0x14)
		m.set_u32(0xa58260, m.u32(0xa58260) & 0xffffffbf)
	return 0


## Arma la accion 3 (activar o colocar una carta del tablero): escribe p en el bit 0 y `z` en
## los bits 1-5 y 6-13, deja el bit 14 a 1 y los tributos a 0, conserva de la accion anterior
## los bits 16-24 y 28-31, guarda la carta de la casilla en 0xa55084 y 0xa5508c en 2 (4 si
## 5675f0 la marca toon); paso 3.
func f5ad960(p: int, z: int) -> int:
	p &= 1
	m.set_u16(0xa5508c, 2)
	m.set_u32(_JU_ACTION, ((((0x100 | (z & 0xff)) << 5) | (z & 0x1f)) << 1) | ((m.u32(_JU_ACTION) & 0xf1ff4000) ^ p))
	m.set_u16(0xa55084, m.u32(JoeyMem.zone(p, z)) & 0xfff)
	m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xffef) | 0xc)
	if f5675f0(m.u16(JoeyMem.zone(p, z)) & 0xfff):
		m.set_u16(0xa5508c, 4)
	f5ad8c0()
	return 0


## Arma la accion 4: casilla de destino (f56a030, o `z` si kind es -1) en los bits 1-5, carga
## z * 0x10 + kind en 6-13, `defense` en el bit 15 y `face` en el 14 (0x47f fuerza la cara a 1).
## Guarda la carta de `src` en 0xa55084 y la entrada en 0xa55088, deja el paso 4 y 0xa5508c
## con `flags` (mas 0x20 si kind es 14) y llama a f5ad8c0.
func f5ada20(p: int, src: int, face: int, defense: int, flags: int, kind: int, z: int) -> int:
	var dest := _s32(f56a030(p))
	if dest >= 0:
		if _s32(kind) == -1:
			kind = 0
			dest = z
		var force := f5699c0(0x47f)
		var actual := 1 if force else face
		m.set_u32(_JU_ACTION, ((((z * 0x10 + kind) & 0xff) << 6) ^ (((m.u32(_JU_ACTION) & 0xffffff00) ^ (p & 1)) & 0xf1ff003f | ((dest & 0x1f) << 1))) | ((((defense & 1) << 1) | (actual & 1)) << 14))
		m.set_u16(0xa55084, m.u32(src) & 0xfff)
		f5675c0(0xa55088, src)
		m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xfff3) | 0x10)
		m.set_u16(0xa5508c, flags | 4 | (0x20 if kind == 14 else 0))
		f5ad8c0()
	return 0


## Igual que f5ada20 sin `defense`: arma la accion 5 (bit 14 = cara, forzada con 0x47f) y
## deja el paso 5.
func f5adb10(p: int, src: int, face: int, flags: int, kind: int, z: int) -> int:
	var dest := _s32(f56a030(p))
	if dest >= 0:
		if _s32(kind) == -1:
			kind = 0
			dest = z
		var force := f5699c0(0x47f)
		var actual := 1 if force else face
		m.set_u32(_JU_ACTION, ((((z * 0x10 + kind) & 0xff) << 6) ^ (((m.u32(_JU_ACTION) & 0xffffff00) ^ (p & 1)) & 0xf1ff003f | ((dest & 0x1f) << 1))) | ((actual & 1) << 14))
		m.set_u16(0xa55084, m.u32(src) & 0xfff)
		f5675c0(0xa55088, src)
		m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xfff7) | 0x14)
		m.set_u16(0xa5508c, flags | 4 | (0x20 if kind == 14 else 0))
		f5ad8c0()
	return 0


## Arma la accion 6 desde la mano: `hand` y `dest` en los bits 1-13, el bit 14 fijo y el 15 si
## defense es 0, con `tributes` en el campo de tributos. Guarda la carta de la mano en
## 0xa55084 y su entrada en 0xa55088, deja 0xa5508c en 5 y el paso 6, y llama a f59d040 y
## f5ad8c0.
func f5adbf0(p: int, hand: int, dest: int, tributes: int, defense: int) -> int:
	if _s32(dest) < 0:
		return 0
	var packed := (((((0x200 if defense == 0 else 0) | (hand & 0xff) | 0x100) << 5) | (dest & 0x1f)) << 1)
	var a := (m.u32(_JU_ACTION) & 0xffff4000) ^ (p & 1)
	if tributes == 0:
		a = packed | (a & 0xf1ffffff)
	else:
		a = _ju_tribute(tributes) | packed | (a & 0x8000ffff)
	m.set_u32(_JU_ACTION, a)
	var src := 0xa56434 + hand * 4 + (p & 1) * 0xd44
	m.set_u16(0xa55084, m.u32(src) & 0xfff)
	f5675c0(0xa55088, src)
	m.set_u16(_JU_FLAGS, (m.u16(_JU_FLAGS) & 0xfffb) | 0x18)
	m.set_u16(0xa5508c, 5)
	f59d040(p)
	f5ad8c0()
	return 0


## Estadisticas de la carta de (p, z) en `out` (f56dd30), con el bit 1 de las banderas puesto
## mientras se calculan si estaba boca abajo y restaurado despues.
func f5add60(p: int, z: int, out: int) -> int:
	var at := JoeyMem.zone(p, z) + 6
	var hidden := m.u16(at) & 2 == 0
	if hidden:
		m.set_u16(at, m.u16(at) | 2)
	f56dd30(p, z, out)
	if hidden:
		m.set_u16(at, m.u16(at) & 0xfffd)
	return 0


## Como f5add60, pero si la carta esta boca abajo escribe una estimacion fija: ATK y DEF en
## `out+4`/`out+8` (1000 si el nivel es <= 4, 1900 si no) y 0 en `out`/`out+2`.
func f5addc0(p: int, z: int, out: int) -> int:
	var at := JoeyMem.zone(p, z)
	if m.u8(at + 6) & 2 == 0:
		var stat := 1000 if (f4026c0(m.u16(at) & 0xfff) & 0xffff) <= 4 else 1900
		m.set_u32(out + 4, stat)
		m.set_u32(out + 8, stat)
		m.set_u16(out + 2, 0)
		m.set_u16(out, 0)
	else:
		f56dd30(p, z, out)
	return 0


## Mejor ATK estimado entre los monstruos de p que pueden atacar (salvo la zona `excluded`):
## _jc_can_attack llena `local` con las estadisticas y, para las cartas boca abajo, se
## sustituyen por la estimacion de f5addc0. -1 si no hay ninguno.
func f5ade40(p: int, excluded: int) -> int:
	var maximum := -1
	var local := m.local(12)
	for z in range(5):
		var zone := JoeyMem.zone(p, z)
		if z == excluded or (m.u32(zone) & 0xfff) == 0 or _jc_can_attack(p, z, 1, local) == 0:
			continue
		# Solo una carta oculta necesita la estimación de la IA en lugar del ATK efectivo.
		if (m.u8(zone + JoeyMem.Z_FLAGS) & 2) == 0:
			f5addc0(p, z, local)
		maximum = maxi(maximum, _s32(m.u32(local + 4)))
	return maximum


## Joey FUN_005adec0: 1 si la carta de (p, z) es intocable: ids 0x4db/0x2df/0x492 boca abajo,
## 0x59e boca arriba sin monstruos rivales y con mas de uno propio, 0x5e6 boca abajo (pasa a 0
## si algun monstruo enemigo tiene el bit 8 del estado y ninguno propio) o 567620 boca abajo.
## Si no, evalua f5ae0a0 con su ATK y DEF efectivos (f5add60).
func f5adec0(p: int, z: int) -> int:
	var at := JoeyMem.zone(p, z)
	var entry := m.u32(at)
	var id := f4022e0(entry & 0xfff) & 0xffff
	var hidden := m.u8(at + 6) & 2 == 0
	if id in [0x4db, 0x2df, 0x492] and hidden:
		return 1
	if id == 0x59e and not hidden and f569d50(1 - p) == 0 and _s32(f569d50(p)) > 1:
		return 1
	if id == 0x5e6 and hidden:
		# Campo +0x8c de los cinco monstruos, con stride de jugador 0xd44.
		var enemy := false
		for i in range(5):
			var ptr := 0xa55e00 + ((-p - 1) & 1) * 0xd44 + i * 0x90
			if m.u32(ptr - 0x8c) & 0xfff and m.u8(ptr) & 8:
				enemy = true
		if enemy:
			var own := false
			for i in range(5):
				var ptr := 0xa55e00 + (p & 1) * 0xd44 + i * 0x90
				if m.u32(ptr - 0x8c) & 0xfff and m.u8(ptr) & 8:
					own = true
			if not own:
				return 0
	if f567620(entry & 0xfff, 0xffffffff) and hidden:
		return 1
	var local := m.local(12)
	f5add60(p, z, local)
	return f5ae0a0(p, m.u32(local + 4), m.u32(local + 8))
