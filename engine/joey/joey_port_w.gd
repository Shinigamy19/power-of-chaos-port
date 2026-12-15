class_name JoeyPortW
extends JoeyPortV
## Cadena Joey: formato nativo de entradas y maquina de activacion/resolucion.
##
## Nombres: f<direccion> es FUN_00<direccion> de Joey_Pc.exe; _jw_* son las auxiliares
## propias de este bloque.
##
## Entrada nativa (20 bytes, la arma f5ba310): +0 u16 indice; +2 u16 referencia (bit 0
## propietario, bits 1-5 zona, bits 6-14 contexto; _jw_candidate deja 6-11 a 0); +4 u16
## identidad << 5 (bits 5-12; los bits 0-4 son banderas del paso); +16 u32 dato extra.
##
## Dos listas usan ese formato: la de activacion (cadena) en 0xa558c0, contada por u16 en
## 0xa55c84 (bit 16: hay activacion en curso), y la de resolucion en 0xa55b40, contada por
## u16 en 0xa55c80 (el u32 lleva el contador tambien en la mitad alta cuando
## _jw_filter_finish marca que hay entradas).
##
## Peticion en curso: 0xa57802 indice de carta; 0xa57804 banderas (bit 0 eleccion valida,
## bit 1 confirmada, bit 2 pendiente de f5b8c00, bits 3-6 tipo de accion); 0xa57806 mascara
## de acciones; 0xa57808 paso (byte bajo); 0xa57809 paso compartido con f59df40 y
## f59fd60; 0xa5780a bit 8 propietario y bits 9+ tipo; 0xa5780c zona o indice de mano;
## 0xa5780d zona donde f5796c0 coloco la carta; 0xa5780e identidad; 0xa57810 peticion
## interactiva (bit 0 atendida, bit 1 pendiente, bit 2 lado, bits 3-8 tipo, bits 9+
## subfase, bits 16-31 argumento); 0xa57812 16 bytes de argumentos en linea y 0xa57814 su
## segundo u16 (el "extra").
##
## Maquinas: 0xa55ce8 (activacion; fase en los bits 0-4, bit 13 activacion pedida, bit 14
## terminada), 0xa55c86 (filtro) y 0xa55c88 (resolucion), con la fase en los bits 1-7.
## _jw_step suma unidades de una mascara y _jw_state escribe con mascara y valor. La cola de
## avisos esta en 0xa55c94 (bits 8-14 contador, bit 15 retenida; byte bajo, contador de
## avisos retenidos), con el tipo en 0xa55c96 y los datos en 0xa55ca8.

## Baja la bandera 0x2 (peticion pendiente) de 0xa57804: f5b8c00 cierra la ventana (bit 2)
## solo cuando este bit queda a 0.
func _jw_clear_window() -> void:
	m.set_u16(0xa57804, m.u16(0xa57804) & 0xfffd)

## Cierra la ventana: _jw_clear_window y reinicia el paso 0xa57809, compartido con el
## selector de invocacion f59df40 y con la activacion pendiente (f59fd60, f5b8c60 caso 8).
func _jw_end_window() -> void:
	_jw_clear_window()
	m.set_u8(0xa57809, 0)

## Coloca en el tablero la carta de la peticion: f5ad960 arma la accion 3 (activar o
## colocar una carta del tablero) para su propietario (bit 8 de 0xa5780a) y su zona
## (0xa5780c), cierra la ventana y devuelve 0.
func f59fd30() -> int:
	f5ad960((m.u16(0xa5780a) >> 8) & 1, m.u8(0xa5780c))
	_jw_clear_window()
	return 0

## Activa la carta en varios pasos (0xa57809):
## - Paso 0: f5796c0 juega la carta de la mano (0xa5780c) de su propietario con `active`
##   como tercer argumento y guarda en 0xa5780d la zona que devuelve.
## - Paso 1: solo espera; el codigo comun incrementa el paso.
## - Paso 2 o mas: si `active` no es 0, arma la entrada con el propietario (bit 31), la
##   zona de 0xa5780d (bits 16-20) y el indice (bits 0-11), y la encola en la cadena
##   (f5ba6b0, con `effect`), en el efecto simple con efecto (f5ba4d0) o sin el
##   (f5ba860). Despues cierra la ventana.
## `chain` elige el camino de cadena y `effect` es el descriptor que lo acompana.
## Devuelve siempre 0.
func f59fd60(active: int, chain: int, effect: int) -> int:
	var step := m.u8(0xa57809)
	if step < 2:
		if step == 0:
			m.set_u8(0xa5780d, f5796c0((m.u16(0xa5780a) >> 8) & 1, m.u8(0xa5780c), active))
		m.set_u8(0xa57809, m.u8(0xa57809) + 1)
		return 0
	if active != 0:
		var entry := (((m.u16(0xa5780a) >> 8) << 23) | (m.u32(0xa5780c) & 0x1f00)) << 8 | m.u16(0xa57802)
		if chain != 0:
			f5ba6b0(entry, m.u8(0xa5780e), effect, 1)
		elif effect != 0:
			f5ba4d0(entry, m.u8(0xa5780e), 1)
		else:
			f5ba860(entry, m.u8(0xa5780e))
	_jw_clear_window()
	return 0

## Si el tipo de accion de la ventana es 5 o 6, pide cambiar de posicion la carta de
## (propietario, zona) con f575210(..., 0, 0, 1): cara 0, sin comprobar y con aviso.
## Despues cierra la ventana. Devuelve 0.
func f59ff00(kind: int) -> int:
	if kind & 0xffff > 4 and kind & 0xffff < 7:
		f575210((m.u16(0xa5780a) >> 8) & 1, m.u8(0xa5780c), 0, 0, 1)
	_jw_clear_window()
	return 0

## Busca la entrada de tipo `c` para el jugador `b` (f59ff90) y, si existe, la encola
## como efecto simple con argumento y extra 0 (f5ba490); cierra la ventana. `a` no se usa.
func f59ff50(a: int, b: int, c: int) -> int:
	var entry := f59ff90(a, b, c)
	if entry != 0:
		f5ba490(entry, 0, 0)
	_jw_clear_window()
	return 0

## Entrada de la tabla 0x5efa44 para el tipo `kind`: el contador u16 esta en 0x5efa64 y
## cada fila ocupa 6 bytes (u16 id de carta, u16 tipo). Con el indice (f402460 del id),
## `p` en el bit 31 y la ubicacion 0x5f0000, f57ee80 decide si vale; devuelve la
## entrada de 32 bits o 0. `_unused` no se usa.
func f59ff90(_unused: int, p: int, kind: int) -> int:
	for i in range(_s32(m.u32(0x5efa64))):
		var at := 0x5efa44 + i * 6
		if kind == m.u16(at + 2):
			var entry := (f402460(m.u16(at)) & 0xffff) | (p << 31) | 0x5f0000
			if f57ee80(entry, 0, 0) != 0:
				return entry & 0xffffffff
	return 0

## Validez de activacion del tipo `kind` para el jugador p: 0x1000 si vale, 0 si no.
## - Tipos 14 y 15: siempre 0x1000.
## - Tipo 13: 0 si f547ce0 es 0; si no, sigue como el 12.
## - Tipo 12: 0 si p es el rival ((~MODE) & 1) y f547ce0 es 0; si no, 0x1000.
## - Resto: 0.
func f5a0010(p: int, kind: int) -> int:
	match kind:
		0xe, 0xf: return 0x1000
		0xd:
			if f547ce0() == 0:
				return 0
		0xc: pass
		_: return 0
	if p == (~m.u8(JoeyMem.MODE)) & 1 and f547ce0() == 0:
		return 0
	return 0x1000

## 8 si f59ff90 encuentra entrada para (jugador `b`, tipo `c`), 0 si no: es el valor que
## suman f5baa00 y f5975c0 para los tipos 12-15. `a` no se usa.
func f5a0070(a: int, b: int, c: int) -> int:
	return 8 if f59ff90(a, b, c) != 0 else 0

# --- Atencion de la ventana (5b8c00) ---
## Atiende la ventana pendiente: devuelve 0 si 0xa57804 no tiene el bit 2. Ejecuta el paso
## de f5b8c60 y, si ese dejo el bit 1 a 0, cierra la ventana (bit 2) y, cuando el byte bajo
## de TURN tiene 0xe == 4 y la accion no es la 12 (0x78 != 0x60), avisa 0x13 con
## f579930(jugador del turno, 0x13, 1). Devuelve 1 si proceso la ventana.
func f5b8c00() -> int:
	if m.u16(0xa57804) & 4 == 0:
		return 0
	f5b8c60()
	if m.u16(0xa57804) & 2 == 0:
		m.set_u16(0xa57804, m.u16(0xa57804) & 0xfffb)
		if m.u8(JoeyMem.TURN) & 0xe == 4 and m.u8(0xa57804) & 0x78 != 0x60:
			f579930(m.u8(JoeyMem.TURN) & 1, 0x13, 1)
	return 1

## Paso de la ventana: lee propietario y tipo de 0xa5780a, carta de 0xa57802, zona de
## 0xa5780c y argumento de 0xa5780e, y ejecuta el caso (0xa57804 >> 3) & 15:
## 0: f59df40(1, 0, 1) invoca boca arriba avisando.
## 1: con tipo 0, f59fd30 coloca la carta del tablero; otro tipo solo cierra la ventana.
## 2: cierra la ventana, pasa la zona a los bits 8-10 de BATTLE y fija el paso 2 en
##    PHASE_STEP (0xa577fc).
## 3: segun el tipo: 0 encola la activacion de la zona (bit 31 propietario, bit 24 si no
##    es del jugador del turno, zona en 16-20, bit 21); 5 y 10 la de la zona z + tipo
##    (cara en el bit 21, bit 23 si no es del turno, jugador en el 30) y avisa 0x91 si
##    esta boca abajo; 11 juega la carta de la mano (f59fd60; la 0x47 marca la bandera
##    0x11, la 0x1a8 retiene los avisos, aplica f59d040, descarta la carta de la mano
##    con f575a10 y encola con 0x4e0000 de ubicacion); 13 y 14 f59ff50.
## 4: con tipo 11, si la carta es magia/trampa (tipo > 0x14) f59fd60(0, 0, 0); si no
##    f59df40(0, 0, 1) la coloca boca abajo avisando.
## 5 y 6: con tipo 0, f59ff00.
## 7: cierra la ventana y suma 0x100 a 0xa577fe.
## 8: el paso 0 muestra el mensaje 6 (f5bf800/f5bf9a0) y pasa a 1; el paso 1, si
##    0xa558b4 no es 0, avisa 0x40 con el jugador de 0xa5780a; despues cierra la ventana.
## 10: f59df40(1, 1, 0).
## 11: f59df40(0, 1, 0).
## 12: prepara la ventana de la accion 12 (f41cea0 y f40c940) y la presenta (f44ef40(1)).
## Los casos que no retornan antes terminan en _jw_end_window.
func f5b8c60() -> int:
	var p := (m.u16(0xa5780a) >> 8) & 1
	var kind := m.u16(0xa5780a) >> 9
	var card := m.u16(0xa57802)
	var z := m.u8(0xa5780c)
	var arg := m.u8(0xa5780e)
	match (m.u16(0xa57804) >> 3) & 15:
		0:
			f59df40(1, 0, 1)
			return 0
		1:
			if kind == 0:
				f59fd30()
				return 0
		2:
			_jw_end_window()
			m.set_u16(0xa57840, (m.u16(0xa57840) & 0xf8ff) | ((z & 7) << 8))
			m.set_u32(0xa577fc, (m.u32(0xa577fc) & 0xffffff02) | 2)
			return 0
		3:
			match kind:
				0:
					f5ba860(((((m.u16(0xa5780a) >> 8) ^ m.u16(JoeyMem.TURN)) & 1) << 24) | ((m.u16(0xa5780a) >> 8) << 31) | ((z & 31) << 16) | card | 0x200000, arg)
				5, 10:
					var slot := z + kind
					var face := int(m.u8(JoeyMem.zone(p, slot) + 6) & 2 != 0)
					if face == 0:
						f5b9170(_jq_op(p, 0x91), slot, 0, 0)
					f5ba860((((((int(p != m.u8(JoeyMem.TURN) & 1) | (p << 7)) << 3) | face) << 5) | (slot & 31)) << 16 | card, arg)
				11:
					if f4025d0(card) & 0xffff > 20:
						f59fd60(1, 0, 0)
						return 0
					var id := s16(f4022e0(card))
					if id == 0x47:
						f579930(p, 0x11, 1)
						f59fd60(1, 0, 0)
						return 0
					if id == 0x1a8:
						m.set_u8(0xa55c95, m.u8(0xa55c95) | 0x80)
						f59d040(p)
						f575a10(p, z)
						f5ba860((p << 31) | card | 0x4e0000, arg)
				13, 14: f59ff50(0, p, kind)
		4:
			if kind == 11:
				if f4025d0(card) & 0xffff > 20:
					f59fd60(0, 0, 0)
				else:
					f59df40(0, 0, 1)
				return 0
		5, 6:
			if kind == 0:
				f59ff00((m.u16(0xa57804) >> 3) & 15)
				return 0
		7:
			_jw_end_window()
			m.set_u16(0xa577fe, m.u16(0xa577fe) + 0x100)
			return 0
		8:
			if m.u8(0xa57809) == 0:
				f5bf800(6)
				f5bf9a0(1, 0)
				m.set_u8(0xa57809, m.u8(0xa57809) + 1)
				return 0
			if m.u8(0xa57809) != 1:
				return 0
			if m.u16(0xa558b4) != 0:
				f5b9170((m.u16(0xa5780a) & 0xff00) << 7 | 0x40, 1, 0, 0)
		10:
			f59df40(1, 1, 0)
			return 0
		11:
			f59df40(0, 1, 0)
			return 0
		12:
			f41cea0(p, kind)
			f40c940(p, kind - 11, 0xffffffff, kind)
			f44ef40(1)
	_jw_end_window()
	return 0

# --- Anuncio y marcas de la lista ---
## Anuncia la lista de entradas de 20 bytes en `at` (contador u16 en at + 0x140) con
## f5b9170. Con `top` 0 recorre todas desde la primera con opcode 0x0a, zona
## (ref >> 1) & 31 y posicion i + 1; con `top` distinto de 0 anuncia solo la ultima
## (referencia en at - 0x12 + contador * 20) con opcode 0x0b y posicion contador. El bit 0
## de la referencia pasa al bit 15 del opcode.
func f5ba230(at: int, top: int) -> int:
	var count := m.u16(at + 0x140)
	if top == 0:
		for i in range(count):
			var ref := m.u16(at + 2 + i * 20)
			f5b9170((ref << 15) | 10, (ref >> 1) & 31, i + 1, 0)
	else:
		var ref := m.u16(at - 0x12 + count * 20)
		f5b9170((ref << 15) | 11, (ref >> 1) & 31, count, 0)
	return 0

## 1 si f41f570() es 0 (la condicion invertida); lo usan el filtro y la resolucion para
## esperar.
func f5ba2c0() -> int:
	return int(f41f570() == 0)

## 1 en red (bit 0x10 de TURN) si el jugador de la entrada (bit 14 xor bit 0 de la
## referencia) no es el jugador local (bit 0 de MODE); 0 fuera de red o si coincide.
func f5ba2d0(at: int) -> int:
	if m.u8(JoeyMem.TURN) & 0x10 == 0:
		return 0
	var ref := m.u16(at + 2)
	return ((ref >> 14) ^ ref ^ m.u16(JoeyMem.MODE)) & 1

## Marca la zona de la entrada con el estado 2 (f579990(p, z, 1, 1)) si es del campo:
## zona <= 10 (bits 1-5 de la referencia < 0x15) y ubicacion 0 (bits 12-13 a 0).
func _jw_mark(at: int) -> void:
	var ref := m.u16(at + 2)
	if ref & 0x3e < 0x15 and ref & 0x3000 == 0:
		f579990(ref & 1, (ref >> 1) & 31, 1, 1)

# --- Entradas de la cadena y de la resolucion ---
## Encola una entrada de 20 bytes en la lista de `chain` (0: 0xa558c0 con contador
## 0xa55c84; 1: 0xa55b40 con contador 0xa55c80):
## - Si la entrada (32 bits) es 0, no hace nada.
## - En red (bit 0x10 de TURN) y con ((~MODE) ^ TURN) & 1 == 0 (el turno no es del jugador
##   local), envia el paquete 0xf072 (chain, entrada, extra, arg) en vez de encolarla.
## - Si no: escribe en +0 el indice, en +2 la referencia (bit 0 propietario, bits 1-5
##   zona, bits 6-11, 12-13 y 14 el resto), en +4 la identidad << 5 y en +16 el dato
##   extra, incrementa el contador y marca la zona (_jw_mark).
func f5ba310(chain: int, entry: int, arg: int, extra: int) -> int:
	entry &= 0xffffffff
	if entry & 0xffff == 0:
		return 0
	if m.u8(JoeyMem.TURN) & 0x10 and ((~m.u32(JoeyMem.MODE) ^ m.u8(JoeyMem.TURN)) & 1) == 0:
		var packet := m.local(12)
		m.set_u16(packet, chain)
		m.set_u32(packet + 2, entry)
		m.set_u32(packet + 6, extra)
		m.set_u16(packet + 10, arg)
		f5bd090(0xf072, packet, 12)
		return 0
	var counter := 0xa55c84 if chain == 0 else 0xa55c80
	var at := (0xa558c0 if chain == 0 else 0xa55b40) + m.u16(counter) * 20
	f5bddf0(at, 20)
	m.set_u16(at, entry)
	var ref := (((((entry >> 24) & 1) << 2) | ((entry >> 21) & 3)) << 6 | ((entry >> 25) & 63)) << 5 | ((entry >> 16) & 31)
	m.set_u16(at + 2, (ref << 1) | ((entry >> 31) & 1))
	m.set_u16(at + 4, (arg & 255) << 5)
	m.set_u32(at + 16, extra)
	m.set_u16(counter, m.u16(counter) + 1)
	_jw_mark(at)
	return 0

## Prueba la entrada con f57ee80 (validez): si acepta la encola con f5ba310(0, ...) y
## devuelve 1; si no, 0.
func f5ba490(entry: int, arg: int, extra: int) -> int:
	entry &= 0xffffffff
	if f57ee80(entry, arg, extra) != 0:
		f5ba310(0, entry, arg, extra)
		return 1
	return 0

## Descriptor local de 20 bytes para probar una entrada: +0 indice, +2 referencia (bit 0
## propietario, zona en 1-5, resto en 12-14; los bits 6-11 quedan a 0) y +4 identidad
## << 5. Mismo formato que encola f5ba310.
func _jw_candidate(entry: int, arg: int) -> int:
	var at := m.local(20)
	m.set_u16(at, entry)
	m.set_u16(at + 2, ((((((entry >> 24) & 1) << 2) | ((entry >> 21) & 3)) << 11) | ((entry >> 16) & 31)) << 1 | ((entry >> 31) & 1))
	m.set_u16(at + 4, (arg & 255) << 5)
	return at

## Recompone la entrada de 32 bits desde el descriptor `at`: indice en los bits 0-11 y el
## resto desde la referencia (+2). Con `targets` usa la referencia completa (tambien los
## bits 6-11); sin el, solo la zona, el jugador y los bits 12-14.
func _jw_entry(at: int, targets: bool) -> int:
	var ref := m.u16(at + 2)
	var bits := (((ref & 0xfc0) | (ref << 12)) << 4) | (ref & 0x3e) if targets else (ref & 0x3e) | (m.u32(at + 2) << 16)
	return (((((bits << 5) | (ref & 0x4000)) << 1) | (ref & 0x3000)) << 9 | m.u16(at)) & 0xffffffff

## Prueba el descriptor `at` contra f59dd90(effect, ...): 0 si ninguno pasa; 1 si pasa tal
## cual (sin avisos en la cola); i + 2 si pasa con el aviso i. En cada aviso copia a la
## referencia los bits 6-11 de su tipo (0xa55c96 + i, 6 bits) y a +16 sus datos
## (0xa55ca8 + i * 4); el numero de avisos es (0xa55c94 >> 8) & 127.
func _jw_choose(at: int, effect: int, mode: int) -> int:
	var count := (m.u32(0xa55c94) >> 8) & 127
	if count == 0:
		return int(f59dd90(at, effect, mode) != 0)
	for i in range(count):
		m.set_u16(at + 2, ((m.u8(0xa55c96 + i) & 63) << 6) | (m.u16(at + 2) & 0xf03f))
		m.set_u32(at + 16, m.u32(0xa55ca8 + i * 4))
		if f59dd90(at, effect, mode) != 0:
			return i + 2
	return 0

## Prueba la entrada como candidato (_jw_candidate) y, si _jw_choose elige con efecto 0,
## la encola con f5ba310(0, ...) y el extra del aviso elegido; devuelve 0.
func f5ba4d0(entry: int, arg: int, mode: int) -> int:
	var at := _jw_candidate(entry, arg)
	var chosen := _jw_choose(at, 0, mode)
	if chosen != 0:
		f5ba310(0, _jw_entry(at, chosen > 1), arg, m.u32(0xa55ca8 + (chosen - 2) * 4) if chosen > 1 else 0)
	return 0

## Igual que f5ba4d0 pero con `effect` en _jw_choose y encolando con f5ba310(1, ...).
func f5ba6b0(entry: int, arg: int, effect: int, mode: int) -> int:
	var at := _jw_candidate(entry, arg)
	var chosen := _jw_choose(at, effect, mode)
	if chosen != 0:
		f5ba310(1, _jw_entry(at, chosen > 1), arg, m.u32(0xa55ca8 + (chosen - 2) * 4) if chosen > 1 else 0)
	return 0

## Encola la entrada sin probarla (f5ba310(0, entry, arg, 0)).
func f5ba860(entry: int, arg: int) -> int:
	return f5ba310(0, entry, arg, 0)

## Si _jw_choose acepta el descriptor, lo envia con f5bd090: opcode 0xf056 si 0xa55cea
## tiene el bit 0x80 (cadena), 0xf053 si no; 20 bytes desde `at`.
func f5ba880(at: int, effect: int, mode: int) -> int:
	if _jw_choose(at, effect, mode) != 0:
		f5bd090(0xf056 if m.u8(0xa55cea) & 0x80 else 0xf053, at, 20)
	return 0

## Copia 20 bytes desde `source` al final de la lista `chain` (0: 0xa558c0 con contador
## 0xa55c84; 1: 0xa55b40 con contador 0xa55c80), limpia el bit 15 de la referencia y los
## bits 5-15 de +4 (la identidad), incrementa el contador y marca la zona.
func f5ba960(chain: int, source: int) -> int:
	var counter := 0xa55c84 if chain == 0 else 0xa55c80
	var at := (0xa558c0 if chain == 0 else 0xa55b40) + m.u16(counter) * 20
	f5bde10(at, source, 20)
	m.set_u16(at + 2, m.u16(at + 2) & 0x7fff)
	m.set_u16(at + 4, m.u16(at + 4) & 0xffe0)
	m.set_u16(counter, m.u16(counter) + 1)
	_jw_mark(at)
	return 0

# --- Validez y bombeo de las listas ---
## Validez de la accion `kind` para la carta `effect` del jugador p en la zona z; 8 si
## vale, 0 si no:
## - Tipos 0 y 5: f57e2b0(effect, MODE & 1, p, kind + z) distinto de 0.
## - Tipo 11: f57e3c0(effect, p, z) distinto de 0.
## - Tipos 12-15: f5a0010(p, kind).
func f5baa00(effect: int, p: int, kind: int, z: int) -> int:
	match kind:
		0, 5: return 8 if f57e2b0(effect, m.u16(JoeyMem.MODE) & 1, p, kind + z) != 0 else 0
		11: return 8 if f57e3c0(effect, p, z) != 0 else 0
		12, 13, 14, 15: return f5a0010(p, kind)
	return 0

## Predicado de la entrada usado en la fase 7 de la resolucion: 1 si la referencia no es
## de ubicacion 0x2000 y (+4 tiene el bit 3, o la carta es de tipo > 0x14 con subtipo
## fuera de 2-4 y un id distinto de 0x28a, 0x47, 0x15b, 0x291 y 0x4ce); 0 si no.
func f5bbda0(at: int) -> int:
	if m.u16(at + 2) & 0x3000 != 0x2000:
		if m.u8(at + 4) & 8:
			return 1
		var index := m.u16(at)
		if f4025d0(index) & 0xffff > 20:
			var kind := f402700(index) & 0xffff
			if kind < 2 or kind > 4:
				return int(f4022e0(index) & 0xffff not in [0x28a, 0x47, 0x15b, 0x291, 0x4ce])
	return 0

## Bombea la cadena y la resolucion; 1 si hizo algo.
## - Si la activacion esta en curso (bit 16 de 0xa55c84): f5bafd0 (filtro).
## - Si la resolucion esta en marcha (bit 0 de 0xa55c88): f5bb720.
## - Sin entradas en la cadena: atiende la activacion pedida (bit 13 de 0xa55ce8) con
##   f597e90 y baja el bit; 0 si no hay nada pedido.
## - Si no, traslada entradas de la cadena (0xa558c0) a la resolucion (0xa55b40) hasta
##   llenar 16 (0xa55c80 > 15 corta), desplaza el resto al principio de la cadena y deja
##   el bit 16 de 0xa55c84 si quedo alguna. La entrada 15 se copia y ademas queda la
##   primera de la cadena, porque `moved` no cuenta esa ultima copia.
func f5bbe40() -> int:
	if m.u32(0xa55c84) & 0x10000:
		return f5bafd0()
	if m.u8(0xa55c88) & 1:
		return f5bb720()
	if m.u16(0xa55c84) == 0:
		if m.u32(0xa55ce8) & 0x2000 == 0:
			return 0
		if f597e90() != 0:
			m.set_u32(0xa55ce8, m.u32(0xa55ce8) & 0xffffdfff)
		return 1
	m.set_u16(0xa55c80, 0)
	var moved := 0
	while moved < m.u16(0xa55c84):
		f5bde10(0xa55b40 + moved * 20, 0xa558c0 + moved * 20, 20)
		m.set_u16(0xa55c80, m.u16(0xa55c80) + 1)
		if m.u16(0xa55c80) > 15:
			break
		moved += 1
	var left := m.u16(0xa55c84) - moved
	for i in range(left):
		f5bde10(0xa558c0 + i * 20, 0xa558c0 + (moved + i) * 20, 20)
	m.set_u32(0xa55c84, (left & 0xffff) | (int(m.u16(0xa55c80) != 0) << 16))
	return 1

## Suma `amount` unidades de `mask` (su bit mas bajo) al campo de u16 en `at` que cubre
## `mask`, conservando el resto.
func _jw_step(at: int, mask: int, amount: int = 1) -> void:
	var value := m.u16(at)
	var unit := mask & -mask
	m.set_u16(at, (value & ~mask) | ((value + amount * unit) & mask))

## Escribe `(x & ~mask) | value` en el u32 de `at`: fija los bits de `mask` y ademas
## enciende los que `value` traiga fuera de ella.
func _jw_state(at: int, mask: int, value: int) -> void:
	m.set_u32(at, (m.u32(at) & ~mask) | value)

# --- Maquina de activacion ---
## Maquina de activacion de la entrada `at` para el jugador p (fase en los bits 0-4 de
## 0xa55ce8):
## 0: la deja en 1 y sigue en el caso 1.
## 1: humano: si el turno es de red y de otro jugador pasa a la fase 20; si no, muestra
##    el mensaje 7 u 8 segun el tipo con f402290(carta) y espera. CPU: si f5b3b90 acepta,
##    pasa a la fase 11; si no, termina (1).
## 2: con respuesta pendiente (0xa558b4 != 0) limpia los bits 0-1 de 0xa57804 y pasa a
##    la fase 10.
## 10: si f5beed0 es 0 o se pulsa 0x102, baja el bit 0 de 0xa57804 y el byte alto de
##    0xa57808, llama a f5bf4b0 y, con 0x102, vuelve a la fase 0. Si no: con la seleccion
##    cambiada o sin eleccion valida calcula 0xa57806 = f5baa00(entrada, dueno, tipo,
##    zona) para los tipos 12-15, o para 0/5/10/11 si f5beeb0 y f5beed0 lo permiten;
##    guarda la seleccion (f5b88a0) y, si no hay eleccion valida, termina; si la hay,
##    f5b8910 la atiende y avanza la fase si quedo confirmada (bit 1).
## 11: ejecuta la accion elegida: la 12 (0x78 == 0x60) prepara la lista (f41cea0,
##    f40c940) y retrocede un paso; los tipos 0 y 5 encolan con f5ba6b0 y `at` de
##    efecto; el 11 la juega (f59fd60); despues marca la fase como terminada (bit 14).
## 20: envia el paquete 0xf054 con la entrada, limpia las marcas de 0xa58260 y de
##    0xa55ce8 y avanza a la fase 21.
## 21: devuelve el bit 10 de 0xa58260 (0 espera, 1 termina).
## Otra fase: 1.
func f5baab0(at: int, p: int) -> int:
	var phase := m.u32(0xa55ce8) & 31
	if phase == 0:
		_jw_step(0xa55ce8, 31)
		phase = 1
	match phase:
		1:
			if not _jv_ai(p):
				if m.u8(JoeyMem.TURN) & 0x10 and p == (~m.u8(JoeyMem.MODE)) & 1:
					_jw_state(0xa55ce8, 0xb, 0x14)
					return 0
				var text := m.local(256)
				f5bdf40(text, 7 if f4025d0(m.u16(at)) & 0xffff < 21 else 8, f402290(m.u16(at)))
				f5bf800(text)
				f5bf9a0(1, 0)
				_jw_step(0xa55ce8, 31)
				return 0
			if f5b3b90(p, at) != 0:
				_jw_state(0xa55ce8, 0x14, 11)
				return 0
		2:
			if m.u16(0xa558b4) != 0:
				m.set_u16(0xa57804, m.u16(0xa57804) & 0xfffc)
				_jw_state(0xa55ce8, 0x15, 10)
				return 0
		10:
			if f5beed0() == 0 or m.u32(0xa54e54) & 2:
				m.set_u16(0xa57804, m.u16(0xa57804) & 0xfffe)
				m.set_u16(0xa57808, m.u16(0xa57808) & 0xff00)
				f5bf4b0()
				if m.u32(0xa54e54) & 0x102:
					_jw_state(0xa55ce8, 30, 1)
				return 0
			var changed := f5b88d0()
			var owner := m.u32(0xa55044)
			var kind := m.u32(0xa55048)
			var z := m.u32(0xa5504c)
			if changed != 0 or m.u16(0xa57804) & 1 == 0:
				var choose := kind in [12, 13, 14, 15]
				if kind in [0, 5, 10, 11]:
					choose = s16(f5beeb0()) != 0 and f5beed0() != 0
				if choose:
					m.set_u16(0xa57808, m.u16(0xa57808) & 0xff00)
					m.set_u16(0xa57806, f5baa00(at, owner, kind, z))
					m.set_u16(0xa57804, (m.u16(0xa57804) & 0xfffe) | int(m.u16(0xa57806) != 0))
				f5b88a0()
				if m.u16(0xa57804) & 1 == 0:
					m.set_u16(0xa57808, m.u16(0xa57808) & 0xff00)
					f5bf4b0()
					if m.u16(0xa57804) & 2:
						_jw_step(0xa55ce8, 31)
					return 0
			f5b8910()
			if m.u16(0xa57804) & 2:
				_jw_step(0xa55ce8, 31)
			return 0
		11:
			var p1 := (m.u16(0xa5780a) >> 8) & 1
			var kind := m.u16(0xa5780a) >> 9
			if m.u8(0xa57804) & 0x78 == 0x60:
				f41cea0(p1, kind)
				f40c940(p1, kind - 11, 0xffffffff, kind)
				_jw_clear_window()
				_jw_step(0xa55ce8, 31, -1)
				return 0
			if kind == 0 or kind == 5:
				_jw_clear_window()
				var z := m.u8(0xa5780c) + kind
				var face := int(m.u8(JoeyMem.zone(p1, z) + 6) & 2 != 0)
				if face == 0:
					f5b9170((m.u16(0xa5780a) & 0xff01) << 7 | 0x91, z, 0, 0)
				f5ba6b0(((z & 31) << 16) | ((((m.u16(0xa5780a) >> 8) << 10) | face) << 21) | m.u16(0xa57802), m.u8(0xa5780e), at, 0)
			elif kind == 11:
				f59fd60(1, 1, at)
				if m.u16(0xa57804) & 2:
					return 0
			_jw_state(0xa55ce8, 0x2000, 0x4000)
		20:
			f5bd090(0xf054, at, 20)
			_jw_state(0xa55ce8, 0x4000, 0)
			_jw_state(0xa58260, 0x400, 0)
			_jw_step(0xa55ce8, 31)
			return 0
		21: return (m.u32(0xa58260) >> 10) & 1
	return 1

# --- Filtro de la lista de resolucion ---
## Avanza `delta` pasos la fase del filtro (bits 1-7 de 0xa55c86).
func _jw_filter_step(delta: int = 1) -> void:
	_jw_step(0xa55c86, 0xfe, delta)

## Cierra el filtro: vacia la cola de avisos (bits 8-14 de 0xa55c94), baja el bit 13 de
## 0xa55ce8 y el 0 de 0xa55c86, marca la resolucion en marcha (0xa55c88 = 1) y deja el
## contador de entradas en las dos mitades de 0xa55c80 (asi el u32 marca que hay
## entradas). Devuelve 1.
func _jw_filter_finish() -> int:
	m.set_u32(0xa55c94, m.u32(0xa55c94) & 0xffff00ff)
	m.set_u32(0xa55ce8, m.u32(0xa55ce8) & 0xffffdfff)
	m.set_u16(0xa55c86, m.u16(0xa55c86) & 0xfffe)
	m.set_u16(0xa55c88, 1)
	m.set_u32(0xa55c80, m.u16(0xa55c80) * 0x10001)
	return 1

## Envia un paquete con la entrada `at` y, si `prev` no es 0, la anterior detras;
## `prefix` antepone el contador 0xa55c80. El opcode lo elige el llamador (0xf091,
## 0xf081, 0xf071).
func _jw_pair_packet(at: int, prev: int, opcode: int, prefix: bool = false) -> void:
	var packet := m.local(44)
	var start := int(prefix) * 2
	if prefix:
		m.set_u16(packet, m.u16(0xa55c80))
	f5bde10(packet + start, at, 20)
	if prev != 0:
		f5bde10(packet + start + 20, prev, 20)
	f5bd090(opcode, packet, start + (40 if prev != 0 else 20))

## Filtro de la lista de resolucion (fase en los bits 1-7 de 0xa55c86, indice en
## 0xa55c87). Trabaja sobre at = 0xa55b40 + indice * 20, su anterior y la ultima entrada:
## - Sin entradas (0xa55c80 == 0): limpia las marcas y termina (1).
## - Fase 0: retiene los avisos (bit 0x8000 de 0xa55c94), espera a f5bc050 y, en red
##   (bit 0x10 de TURN), envia 0xf059 con los avisos; pasa a la fase 1.
## - Fase 1: revela la carta (f5783c0 con el comando 0x72), limpia 0xa55c8c, 0xa55c8e y
##   los bits 0x10000/0x40000 de 0xa58260; termina (1).
## - Fases 2 y 4: primer y segundo efecto E de la tabla 0x5ed0a8 (0x5ed0b8 y 0x5ed0bc).
##   Si la bandera (0x8000 de +2, 1 de +4) ya esta, no hay efecto o falta el callback,
##   deja la bandera y salta dos pasos. Si la entrada es del lado contrario, envia la
##   pareja (0xf091 en la 2, 0xf081 en la 4). Avanza.
## - Fases 3 y 5: si no es del lado contrario, evalua f59de30 (3) o f59de70 (5); un
##   resultado distinto de 0 deja la bandera (0x8000 / 1) a 1 si es positivo y marca
##   0x40000 / 0x10000 de 0xa58260. Si la marca no esta, termina (1); si la entrada fue
##   rechazada ajusta la fase con _jw_state(0xf2, 12), si no avanza; termina (1).
## - Fase 6: si +2 no tiene 0x8000 o +4 no tiene el bit 0, marca el estado de la zona
##   (f579990 con 1, 0) si es del campo, descuenta 0xa55c80, marca la peticion de
##   activacion (bit 13 de 0xa55ce8) si queda a 0 y hay avisos, y desplaza la lista; si
##   no, pasa al indice siguiente. Vuelve a la fase 1 si quedan entradas o pasa a la 7.
## - Fase 7: espera a f5ba060 y f5bc050; con menos de 2 entradas ajusta la fase.
## - Fase 8: anuncia la lista (f5ba230 con top 0).
## - Fase 9: espera a f5ba2c0; avanza.
## - Fase 10: avanza y sigue en la 11 en la misma llamada.
## - Fases 12 y 14: juega la entrada con f5baab0 (el otro jugador en la 12, el suyo en
##   la 14); si espera, termina (1); si 0xa55ce8 tiene el bit 14 vuelve a la fase 1.
## - Fase 13: si f57ef90 rechaza la entrada avanza; si no, deja en 0xa55ce8 los bits 0-4
##   y 14.
## - Fase 11 (tras el match): termina si hay mas de 15 entradas; si f57ef90 rechaza la
##   ultima para el otro jugador avanza; si no, deja en 0xa55ce8 los bits 0-4 y 14.
## - Otras fases: _jw_filter_finish.
## Devuelve 1 mientras el filtro siga ocupado.
func f5bafd0() -> int:
	var index := m.u8(0xa55c87)
	var at := 0xa55b40 + index * 20
	var prev := at - 20 if index != 0 else 0
	var last := 0xa55b2c + m.u16(0xa55c80) * 20
	if m.u16(0xa55c80) == 0:
		m.set_u16(0xa55c88, m.u16(0xa55c88) & 0xfffe)
		m.set_u32(0xa55c94, m.u32(0xa55c94) & 0xffff7fff)
		m.set_u16(0xa55c86, m.u16(0xa55c86) & 0xfffe)
		return 1
	var phase := (m.u16(0xa55c86) & 0xfe) >> 1
	if phase == 0:
		m.set_u32(0xa55c94, m.u32(0xa55c94) | 0x8000)
		m.set_u16(0xa55c86, m.u16(0xa55c86) & 0xff)
		if f5bc050() != 0:
			return 1
		if m.u8(JoeyMem.TURN) & 0x10:
			var count := (m.u32(0xa55c94) >> 8) & 127
			var packet := m.local(1 + count * 5)
			m.set_u8(packet, count)
			for i in range(count):
				m.set_u8(packet + 1 + i * 5, m.u8(0xa55c96 + i))
				m.set_u32(packet + 2 + i * 5, m.u32(0xa55ca8 + i * 4))
			f5bd090(0xf059, packet, 1 + count * 5)
		_jw_filter_step()
		phase = 1
	if phase == 1:
		var ref := m.u16(at + 2)
		f5783c0(ref & 1, (ref >> 1) & 31, m.u16(at), (m.u16(at + 4) & 0x1fe0) >> 5)
		m.set_u16(0xa55c8c, m.u16(0xa55c8c) & 0xff)
		m.set_u32(0xa58260, m.u32(0xa58260) & 0xfffaffff)
		m.set_u16(0xa55c8e, m.u16(0xa55c8e) & 0xff00)
		_jw_filter_step()
		return 1
	if phase in [2, 4]:
		var effect := _s32(f59dbe0(m.u16(at)))
		var flags := m.u16(at + (2 if phase == 2 else 4))
		var mask := 0x8000 if phase == 2 else 1
		if flags & mask or effect == -1 or m.u32(0x5ed0b8 + effect * 24 + (0 if phase == 2 else 4)) == 0:
			m.set_u16(at + (2 if phase == 2 else 4), flags | mask)
			_jw_filter_step(2)
			return 1
		if f5ba2d0(at) != 0:
			_jw_pair_packet(at, prev, 0xf091 if phase == 2 else 0xf081)
		_jw_filter_step()
		m.set_u16(0xa55c8e, m.u16(0xa55c8e) & 0xff)
		phase += 1
	if phase in [3, 5]:
		var mask := 0x40000 if phase == 3 else 0x10000
		if f5ba2d0(at) == 0:
			var result := _s32(f59de30(at, prev) if phase == 3 else f59de70(at, prev))
			if result != 0:
				var off := 2 if phase == 3 else 4
				var flag := 0x8000 if phase == 3 else 1
				m.set_u16(at + off, (m.u16(at + off) & ~flag) | (flag if result > 0 else 0))
				m.set_u32(0xa58260, m.u32(0xa58260) | mask)
		if m.u32(0xa58260) & mask == 0:
			return 1
		var rejected := m.u16(at + 2) & 0x8000 if phase == 3 else m.u16(at + 4) & 1
		if rejected == 0:
			_jw_state(0xa55c86, 0xf2, 12)
		else:
			_jw_filter_step()
		return 1
	if phase == 6:
		var ref := m.u16(at + 2)
		if ref & 0x8000 == 0 or m.u8(at + 4) & 1 == 0:
			if ref & 0x3e < 21:
				f579990(ref & 1, (ref >> 1) & 31, 1, 0)
			m.set_u16(0xa55c80, m.u16(0xa55c80) - 1)
			if m.u16(0xa55c80) == 0 and m.u32(0xa55c94) & 0x7f00:
				_jw_state(0xa55ce8, 0x4000, 0x2000)
			for i in range(index, m.u16(0xa55c80)):
				f5bde10(0xa55b40 + i * 20, 0xa55b40 + (i + 1) * 20, 20)
		else:
			m.set_u8(0xa55c87, m.u8(0xa55c87) + 1)
		if m.u8(0xa55c87) < m.u16(0xa55c80):
			_jw_state(0xa55c86, 0xfc, 2)
			return 1
		_jw_filter_step()
		phase = 7
	match phase:
		7:
			if f5ba060() != 0 or f5bc050() != 0:
				return 1
			if m.u16(0xa55c80) < 2:
				_jw_state(0xa55c86, 0xe8, 22)
				return 1
		8: f5ba230(0xa55b40, 0)
		9:
			if f5ba2c0() != 0:
				_jw_filter_step()
			return 1
		10:
			_jw_filter_step()
			phase = 11
		12, 14:
			var owner := m.u8(last + 2) & 1
			if f5baab0(last, 1 - owner if phase == 12 else owner) == 0:
				return 1
			if m.u32(0xa55ce8) & 0x4000:
				_jw_state(0xa55c86, 0xfc, 2)
				return 1
		13:
			if f57ef90(last, m.u8(last + 2) & 1) == 0:
				_jw_filter_step()
			else:
				m.set_u32(0xa55ce8, m.u32(0xa55ce8) & 0xffffbfe0)
		_:
			if phase != 11:
				return _jw_filter_finish()
	if phase == 11:
		if m.u16(0xa55c80) > 15:
			return _jw_filter_finish()
		if f57ef90(last, 1 - (m.u8(last + 2) & 1)) == 0:
			_jw_filter_step()
		else:
			m.set_u32(0xa55ce8, m.u32(0xa55ce8) & 0xffffbfe0)
	_jw_filter_step()
	return 1

# --- Resolucion de la lista ---
## Avanza la fase de la resolucion (bits 1-7 de 0xa55c88).
func _jw_resolve_step() -> void:
	_jw_step(0xa55c88, 0xfe)

## Deja la fase de la resolucion en 100 (_jw_state(0x36, 200)) y devuelve 1 para que el
## filtro siga.
func _jw_resolve_end() -> int:
	_jw_state(0xa55c88, 0x36, 200)
	return 1

## Resolucion de la lista de entradas (fase en los bits 1-7 de 0xa55c88). Trabaja sobre
## la ultima entrada at = 0xa55b2c + 0xa55c80 * 20 y su anterior:
## - Fase 0: vacia la cola de avisos y el bit 13 de 0xa55ce8; con menos de 2 entradas
##   ajusta la fase y termina (1).
## - Fase 1: anuncia la lista (f5ba230 con top 1).
## - Fase 2: espera a f5ba2c0; avanza.
## - Fase 4: si la carta no es monstruo y la entrada no es de ubicacion 0x2000, avisa
##   0xb1 y deja el bit 2 de +4 cuando +4 lo pide o f598c40 la anula; si f567620 lo
##   pide y hay 0x5fa (o el bit 2) avisa 0xb1 y termina; si pide objetivo (bit 2 de +4)
##   la manda al cementerio con f5778b0 y termina. Despues marca el bit 23 de 0xa55c88.
## - Fase 5: sin fila o sin callback +0 en la tabla 0x5ed0a8 deja 0x100000 en 0xa58260
##   y ajusta la fase; si es del lado contrario envia la pareja 0xf071 con prefijo y
##   limpia la marca.
## - Fase 6: si es del lado contrario espera; si no, guarda en 0xa55c8a el resultado de
##   f59deb0 y, si es 0, marca 0x100000 en 0xa58260.
## - Fase 7: con la marca 0x100000: si f5bbda0 lo pide marca el estado 2 de la zona;
##   con +4 bit 1 a 0, zona de campo y f570c70 activo, revela (f578400 con 0x443) y paga
##   2000 de vida (f5784e0); termina con _jw_resolve_end.
## - Fase 100: si la zona tiene el estado 2 lo quita (f579990) y termina; si no, espera a
##   f5ba060.
## - Fase 101: f5bc050, descuenta 0xa55c80 y, si quedan entradas, reinicia el filtro
##   (fase 1); si no, avanza a la 102.
## - Fase 102: retiene los avisos y, de la ultima entrada a la primera (mitad alta de
##   0xa55c80), manda a f577c60 las cartas de zona con estado 4; avanza.
## - Fase 103: espera a f5ba060 para soltar los avisos (bit 0x8000) y avanzar.
## - Otras fases: baja el bit 0 de 0xa55c88.
## Las fases que no retornan antes acaban en el paso comun: avanzan la fase y devuelven 1.
func f5bb720() -> int:
	var n := m.u16(0xa55c80)
	var at := 0xa55b2c + n * 20
	var prev := at - 20 if n >= 2 else 0
	var phase := (m.u32(0xa55c88) >> 1) & 127
	match phase:
		0:
			m.set_u16(0xa55c94, m.u16(0xa55c94) & 0x80ff)
			m.set_u16(0xa55ce8, m.u16(0xa55ce8) & 0xdfff)
			if n < 2:
				_jw_state(0xa55c88, 0xf6, 8)
				return 1
		1: f5ba230(0xa55b40, 1)
		2:
			if f5ba2c0() != 0:
				_jw_resolve_step()
			return 1
		3: pass
		4:
			var ref := m.u16(at + 2)
			var card := m.u16(at)
			var flags := m.u16(at + 4)
			if f402690(card) == 0:
				if ref & 0x3000 != 0x2000 and (flags & 4 or f598c40(ref & 1, (ref >> 1) & 31, card) != 0):
					f5b9170(ref << 15 | 0xb1, (ref >> 1) & 31, 1, 0)
					m.set_u16(at + 4, m.u16(at + 4) | 4)
			elif f567620(card, 0) != 0 and (f5699c0(0x5fa) != 0 or flags & 4):
				f5b9170(ref << 15 | 0xb1, (ref >> 1) & 31, 1, 0)
				return _jw_resolve_end()
			ref = m.u16(at + 2)
			if ref & 0x3000 != 0x2000 and m.u8(at + 4) & 2:
				f5778b0(0xa55b40 + m.u16(0xa55c80) * 20, ref & 1, (ref >> 1) & 31)
				return _jw_resolve_end()
			m.set_u32(0xa55c88, 0x800000 | m.u16(0xa55c88))
		5:
			var effect := _s32(f59dbe0(m.u16(at)))
			if effect < 0 or m.u32(0x5ed0ac + effect * 24) == 0:
				m.set_u32(0xa58260, m.u32(0xa58260) | 0x100000)
				_jw_state(0xa55c88, 0xf0, 14)
				return 1
			if f5ba2d0(at) != 0:
				_jw_pair_packet(at, prev, 0xf071, true)
			m.set_u32(0xa58260, m.u32(0xa58260) & 0xffefffff)
		6:
			if f5ba2d0(at) != 0:
				_jw_resolve_step()
				return 1
			m.set_u8(0xa55c8a, f59deb0(at, prev))
			if m.u8(0xa55c8a) != 0:
				return 1
			m.set_u32(0xa58260, m.u32(0xa58260) | 0x100000)
		7:
			if m.u32(0xa58260) & 0x100000:
				var ref := m.u16(at + 2)
				if f5bbda0(at) != 0:
					f579990(ref & 1, (ref >> 1) & 31, 2, 1)
				if m.u16(at + 4) & 2 == 0 and ref & 0x3e < 21 and ref & 0x3000 == 0:
					if f570c70(ref & 1, (m.u16(at + 4) & 0x1fe0) >> 5) != 0:
						f578400(m.u8(at + 2) & 1, f402460(0x443))
						f5784e0(m.u8(at + 2) & 1, 2000)
				return _jw_resolve_end()
			return 1
		100:
			var ref := m.u16(at + 2)
			if ref & 0x3e < 21:
				var z := (ref >> 1) & 31
				if m.u8(JoeyMem.zone(ref & 1, z) + 0x8c) & 2:
					f579990(ref & 1, z, 1, 0)
					return 1
			if f5ba060() != 0:
				return 1
		101:
			f5bc050()
			m.set_u16(0xa55c80, m.u16(0xa55c80) - 1)
			if m.u16(0xa55c80) != 0:
				m.set_u16(0xa55c94, m.u16(0xa55c94) & 0x80ff)
				m.set_u16(0xa55ce8, m.u16(0xa55ce8) & 0xdfff)
				_jw_state(0xa55c88, 0xfc, 2)
				return 1
			_jw_resolve_step()
			phase = 102
		102: pass
		103:
			if f5ba060() == 0:
				m.set_u16(0xa55c94, m.u16(0xa55c94) & 0x7fff)
				_jw_resolve_step()
			return 1
		_:
			m.set_u32(0xa55c88, m.u32(0xa55c88) & 0xfffffffe)
			return 1
	if phase == 102:
		m.set_u16(0xa55c94, m.u16(0xa55c94) | 0x8000)
		for i in range((m.u32(0xa55c80) >> 16) - 1, -1, -1):
			var entry := 0xa55b40 + i * 20
			var ref := m.u16(entry + 2)
			if ref & 0x3e < 21:
				var obj := JoeyMem.zone(ref & 1, (ref >> 1) & 31)
				if m.u32(obj) & 0xfff and m.u8(obj + 0x8c) & 4:
					f577c60(entry, ref & 1, (ref >> 1) & 31)
	_jw_resolve_step()
	return 1

## Productores de peticiones (bloque NET por direccion; son trabajo local del motor):
## arman la peticion en 0xa57810/0xa57812/0xa57814 y la despachan con f5bccc0, que en red
## la envia como paquete 0xf0a1 cuando el turno no es local. f5bc9b0 (port V) reparte cada
## tipo a su rutina f5aXXXX.
func f5bcc70(p: int, kind: int, arg: int, extra: int) -> int:
	m.set_u16(0xa57814, extra)
	m.set_u32(0xa57810, ((arg & 0xffff) << 16) | (((kind & 63) << 1 | (p & 1)) << 2) | (m.u16(0xa57810) & 0xfe03))
	return f5bccc0()

## Marca la peticion como pendiente (bit 1) y, si es para el lado no local en red (bit
## 0x10 de TURN y lado igual a (~MODE) & 1) salvo el tipo 3, la envia como paquete 0xf0a1
## (tipo en los bits 3-8 y los 16 bytes de 0xa57812), limpia el bit 0x4000 de 0xa58260 y
## deja el bit 0 de 0xa57810 (atendida).
func f5bccc0() -> int:
	var old := m.u32(0xa57810)
	var flags := old & 0x1fc
	m.set_u32(0xa57810, (old & 0xffff0000) | flags | 2)
	if ((~m.u32(JoeyMem.MODE)) & 1) == ((flags >> 2) & 1) and m.u8(JoeyMem.TURN) & 0x10 and old & 0x1f8 != 0x18:
		var packet := m.local(20)
		m.set_u16(packet, (flags >> 3) & 63)
		f5bde10(packet + 2, 0xa57812, 16)
		f5bd090(0xf0a1, packet, 18)
		m.set_u32(0xa58260, m.u32(0xa58260) & 0xffffbfff)
		m.set_u32(0xa57810, m.u32(0xa57810) | 1)
	return 0

## Como f5bcc70 pero con un bloque de datos: acota `count` a 8, escribe tipo y jugador,
## copia count * 2 bytes de `source` en 0xa57812 y despacha.
func f5bcd60(p: int, kind: int, source: int, count: int) -> int:
	count = mini(_s32(count), 8)
	m.set_u16(0xa57810, (((kind & 63) << 1 | (p & 1)) << 2) | (m.u16(0xa57810) & 0xfe03))
	f5bde10(0xa57812, source, count * 2)
	return f5bccc0()

## Peticion tipo 1 (f5a90e0): `count` de argumento y los bits de a/b como extra.
func f5bcdc0(p: int, count: int, a: int, b: int) -> int:
	if count != 0:
		f5bcc70(p, 1, count, int(a != 0) | (int(b != 0) << 1))
	return 0

## Peticion tipo 2 (f5a91f0): `count` de argumento; extra con a (bit 0), 0x49c en juego
## (bit 2), b (bit 3) y 0x10 fijo.
func f5bce00(p: int, count: int, a: int, b: int) -> int:
	return f5bcc70(p, 2, count, int(a != 0) | (int(_s32(f5699c0(0x49c)) > 0) << 2) | (int(b != 0) << 3) | 0x10)

## Peticion tipo 3: si ya hay una del mismo jugador pendiente (bit 1, lado p y tipo 3),
## solo suma `count` a 0xa57814; si no, la arma con `arg` y `count`.
func f5bce50(p: int, arg: int, count: int) -> int:
	var request := m.u32(0xa57810)
	if request & 2 and ((request >> 2) & 1) == p and request & 0x1f8 == 0x18:
		m.set_u16(0xa57814, m.u16(0xa57814) + count)
		return 0
	return f5bcc70(p, 3, arg, count)

## Peticion tipo 4 (f5a93c0): argumento 0 y `count` de extra.
func f5bcea0(p: int, count: int) -> int:
	return f5bcc70(p, 4, 0, count)

## Peticion tipo 5 (f5a9b50): sin argumento ni extra.
func f5bcec0(p: int) -> int:
	return f5bcc70(p, 5, 0, 0)

## Peticion tipo 6 (f5a9d20): `arg` de argumento.
func f5bcee0(p: int, arg: int) -> int:
	return f5bcc70(p, 6, arg, 0)

## Peticion tipo 8 (f5a9500): `arg` de argumento y `count` de extra.
func f5bcf00(p: int, arg: int, count: int) -> int:
	return f5bcc70(p, 8, arg, count)

## Peticion tipo 7 (f5a9f50): sin argumento ni extra.
func f5bcf20(p: int) -> int:
	return f5bcc70(p, 7, 0, 0)

## Peticion tipo 13 (f5bc7d0): `arg` de argumento.
func f5bcf40(p: int, arg: int) -> int:
	return f5bcc70(p, 13, arg, 0)

## Peticion tipo 13 (f5bc7d0): `arg` de argumento y `extra` de extra.
func f5bcf60(p: int, arg: int, extra: int) -> int:
	return f5bcc70(p, 13, arg, extra)

## Peticion tipo 10 (f5a99c0): mascara y contador empaquetados en el argumento,
## ((mask & 255) << 8) | (count & 255).
func f5bcf80(p: int, count: int, mask: int) -> int:
	return f5bcc70(p, 10, ((mask & 255) << 8) | (count & 255), 0)

## Peticion tipo 9 (f5a9870): `arg` de argumento.
func f5bcfa0(p: int, arg: int) -> int:
	return f5bcc70(p, 9, arg, 0)

## Peticion tipo 12 (f5a9750): `arg` de argumento y `extra` de extra.
func f5bcfc0(p: int, arg: int, extra: int) -> int:
	return f5bcc70(p, 12, arg, extra)

## Peticion tipo 11 (f5aa020) con un bloque: arma un paquete local con `arg` (u16) y
## `count` u16 de `source`, y lo envia con f5bcd60 (tipo 11, count + 1).
func f5bcfe0(p: int, arg: int, source: int, count: int) -> int:
	var packet := m.local(maxi(16, 2 + _s32(count) * 2))
	m.set_u16(packet, arg)
	if _s32(count) > 0:
		f5bde10(packet + 2, source, count * 2)
	return f5bcd60(p, 11, packet, count + 1)

## Peticion tipo 14 (f5a40f0) para el jugador del turno (bit 0 de TURN): `arg` de
## argumento.
func f5bd030(arg: int) -> int:
	return f5bcc70(m.u8(JoeyMem.TURN) & 1, 14, arg, 0)

## Envia 6 bytes (a, b y c como u16) con el opcode dado a traves de f5bd090 (cabecera u16
## y carga).
func f5bd050(opcode: int, a: int, b: int, c: int) -> int:
	var packet := m.local(6)
	m.set_u16(packet, a)
	m.set_u16(packet + 2, b)
	m.set_u16(packet + 4, c)
	f5bd090(opcode, packet, 6)
	return 0