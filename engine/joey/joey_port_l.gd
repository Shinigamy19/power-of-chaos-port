class_name JoeyPortL
extends JoeyPortK
## Motor nativo de Joey, lote L de la etapa 2: los casos del despacho 5b9470 sin funcion propia
## de 0x59 a 0xac, implementados como _c5b9470_XX (XX = caso en hex).
## Cada funcion se llama f<direccion de Joey_Pc.exe> (o _c5b9470_XX para los casos del despacho)
## y sobrescribe su declaracion con la misma aridad. Cotejo: re/scripts/joey_specs/port_l.py.
##
## Todos los fragmentos de este lote (571670-573fa8) son cuerpos completos: abren su propio
## marco, leen el comando solo de a550a0-a550a6 (opcode en +0, con el jugador en el bit 15, y los
## argumentos a, b y c en +2, +4 y +6) y terminan con ret hacia el llamador de 5b9470, asi que
## los registros de entrada (EAX indice, ECX caso) no influyen salvo en bits altos de argumentos
## que los llamados enmascaran. Los casos 0x7e y 0x7f escriben c = 0x20 y saltan a los cuerpos de
## 0x75 y 0x76. Las palabras de ubicacion que se construyen sobre variables locales sin
## inicializar acaban con todos sus bits fijados por el codigo (comprobado en el ASM).
##
## Las auxiliares propias de este bloque llevan el prefijo _jl_: direccionan zonas y manos de un
## jugador, arman entradas locales, componen la palabra de buzon de 570420 y agrupan los pasos
## que comparten varios casos.

## Direcciones base del jugador 0; para el jugador 1 se suma JoeyMem.PLAYER_SIZE (0xd44).
## _JL_MOVED es la carta en transito: una ranura u32 contigua al estado del comando
## (CMD_STATE + 4) donde 5675c0 deja una entrada nativa. _JL_ZONE es la base de las zonas
## (JoeyMem.PLAYER + P_ZONES; 12 objetos de 0x90) y _JL_HAND la base de la mano
## (JoeyMem.PLAYER + P_HAND, entradas u32).
const _JL_MOVED := 0xa558b0
const _JL_ZONE := 0xa55d74
const _JL_HAND := 0xa56434


## Objeto de zona z (0-11; sin enmascarar) del jugador p & 1: _JL_ZONE mas el bloque del
## jugador y z * JoeyMem.ZONE_SIZE (0x90). Solo se mira el bit 0 de p.
static func _jl_zone(p: int, z: int) -> int:
	return _JL_ZONE + (p & 1) * JoeyMem.PLAYER_SIZE + z * JoeyMem.ZONE_SIZE


## Entrada i de la mano del jugador p & 1: _JL_HAND mas el bloque del jugador e i * 4 (cada
## entrada es un u32).
static func _jl_hand(p: int, i: int) -> int:
	return _JL_HAND + (p & 1) * JoeyMem.PLAYER_SIZE + i * 4


## Entrada local de 4 bytes para los casos que pasan (b << 16 | a) a una rutina de carta:
## arma la palabra y sustituye su indice de 12 bits por 402460(a & 0xfff), conservando los bits
## 12-31 (el nibble alto de a y todo b).
func _jl_entry_ab() -> int:
	var local := m.local(4)
	m.set_u32(local, (cmd_b() << 16) | cmd_a())
	var idx := f402460(cmd_a() & 0xfff)
	m.set_u32(local, (idx & 0xfff) | (m.u32(local) & 0xfffff000))
	return local


## Palabra de ubicacion que devuelve 570420: (r << 15) | (w & 0x7fff), con
## r = 570420(w & 1, (w >> 1) & 0x1f, (w >> 6) & 0xff). w se recorta antes a 16 bits.
func _jl_with_570420(w: int) -> int:
	w &= 0xffff
	var r := f570420(w & 1, (w >> 1) & 0x1f, (w >> 6) & 0xff)
	return ((r << 0xf) | (w & 0x7fff)) & 0xffff


## Joey 5b9470 caso 0x59 (opcodes 83, codigo en 571670): mueve la carta de la zona
## (a & 1, a >> 8) a la zona (b & 1, b >> 8).
## - Paso 0: si alguna de las dos zonas pasa de 10, termina; si no, avanza.
## - Paso 1: copia la entrada de origen a _JL_MOVED, compone las palabras de buzon del origen y
##   del destino (el destino hereda los bits 14-15 de la palabra de origen, que son los bits 0-1
##   de las banderas, y pierde el 14 si b >> 8 >= 5) y avisa a 40cdb0.
## - Paso 2 o mas: copia el objeto destino <- origen (0x90 bytes, 5bde10), pasa _JL_MOVED al
##   destino (5675c0), vacia el origen (5bddf0), apaga en la mascara a577f0 el bit
##   ((a_lo << 4) + a_hi) & 0x1f, borra el bit 17 del estado del destino, borra el bit 0 de sus
##   banderas si b >> 8 >= 5 y reescribe los vinculos (56b360); despues termina.
func _c5b9470_59() -> int:
	var a := cmd_a()
	var b := cmd_b()
	var a_lo := a & 0xff
	var a_hi := a >> 8
	var b_lo := b & 0xff
	var b_hi := b >> 8
	var step := cmd_step()
	if step == 0:
		if a_hi > 10 or b_hi > 10:
			cmd_finish()
		else:
			cmd_advance()
		return 0
	if step == 1:
		f5675c0(_JL_MOVED, f5700f0(a_lo, a_hi, 0))
		var w_from := ((((m.u16(_jl_zone(a_lo, a_hi) + JoeyMem.Z_FLAGS) << 0xd) & 0xffff) \
				| (a_hi & 0x1f)) << 1 | (a_lo & 1)) & 0xffff
		var w_to := ((b_hi & 0x1f) << 1) | (b_lo & 1) | (w_from & 0xc000)
		if b_hi >= 5:
			w_to &= 0xbfff
		var from := m.local(4)
		var to := m.local(4)
		m.set_u16(from, w_from)
		m.set_u16(to, w_to)
		f40cdb0(m.u32(_JL_MOVED) & 0xfff, from, to)
		cmd_advance()
		return 0
	var src := _jl_zone(a_lo, a_hi)
	var dst := _jl_zone(b_lo, b_hi)
	f5bde10(dst, src, 0x90)
	f5675c0(dst, _JL_MOVED)
	f5bddf0(src, 0x90)
	m.set_u32(0xa577f0, m.u32(0xa577f0) & ~(1 << (((a_lo << 4) + a_hi) & 0x1f)))
	m.set_u32(dst + JoeyMem.Z_STATUS, m.u32(dst + JoeyMem.Z_STATUS) & 0xfffdffff)
	if b_hi >= 5:
		m.set_u16(dst + JoeyMem.Z_FLAGS, m.u16(dst + JoeyMem.Z_FLAGS) & 0xfffe)
	f56b360((a_hi << 8) | a_lo, (b_hi << 8) | b_lo)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x5b (opcodes 85, codigo en 5718c0): intercambia los objetos de las zonas
## za = (a & 1, a >> 8) y zb = (b & 1, b >> 8), leidas directamente de a550a2-a550a5.
## - Paso 0: si za o zb no tienen carta, termina; si no, intercambia ambos objetos (5bde10 con
##   una copia temporal de 0x90 bytes), limpia el bit 17 del estado de los dos, rota las
##   referencias a -> ranura temporal (b_lo + 2) -> b -> a con 56b360, guarda el indice de a en
##   c (a550a6) y el de b en _JL_MOVED (a558b0), y borra el indice de ambas entradas.
## - Paso 1: avisa al buzon 40ced0 con las palabras de ubicacion de za y zb.
## - Paso 2: repone el indice de a desde c y el de b desde _JL_MOVED, y termina.
func _c5b9470_5b() -> int:
	var a_lo := m.u8(JoeyMem.CMD + 2)
	var a_hi := m.u8(JoeyMem.CMD + 3)
	var b_lo := m.u8(JoeyMem.CMD + 4)
	var b_hi := m.u8(JoeyMem.CMD + 5)
	var step := cmd_step()
	if step == 0:
		var za := _jl_zone(a_lo, a_hi)
		if (m.u32(za) & 0xfff) == 0:
			cmd_finish()
			return 0
		var zb := _jl_zone(b_lo, b_hi)
		if (m.u32(zb) & 0xfff) == 0:
			cmd_finish()
			return 0
		var tmp := m.local(0x90)
		f5bde10(tmp, zb, 0x90)
		f5bde10(zb, za, 0x90)
		f5bde10(za, tmp, 0x90)
		m.set_u32(za + JoeyMem.Z_STATUS, m.u32(za + JoeyMem.Z_STATUS) & 0xfffdffff)
		var status_b := m.u32(zb + JoeyMem.Z_STATUS) & 0xfffdffff
		m.set_u32(zb + JoeyMem.Z_STATUS, status_b)
		# Rotacion de referencias a -> ranura temporal (b_lo + 2) -> b -> a. El primer argumento
		# lleva en su mitad alta la del estado de b (56b360 la descarta).
		var x := (status_b & 0xffff0000) | (a_hi << 8) | a_lo
		var y := (b_hi << 8) | ((b_lo + 2) & 0xff)
		var z := (b_hi << 8) | b_lo
		f56b360(x, y)
		f56b360(z, x)
		f56b360(y, z)
		var entry_b := m.u32(zb)
		var moved := m.u32(_JL_MOVED)
		var entry_a := m.u32(za)
		m.set_u32(za, entry_a & 0xfffff000)
		var keep_b := m.u32(zb)
		m.set_u16(JoeyMem.CMD + 6, entry_a & 0xfff)
		m.set_u32(_JL_MOVED, moved ^ ((entry_b ^ moved) & 0xfff))
		m.set_u32(zb, keep_b & 0xfffff000)
	elif step == 1:
		var from := m.local(4)
		var to := m.local(4)
		m.set_u16(from, ((((m.u8(_jl_zone(a_lo, a_hi) + JoeyMem.Z_FLAGS) << 8) | a_hi) << 6) | (a_lo & 1)) & 0xffff)
		m.set_u16(to, ((((m.u8(_jl_zone(b_lo, b_hi) + JoeyMem.Z_FLAGS) << 8) | b_hi) << 6) | (b_lo & 1)) & 0xffff)
		f40ced0(from, to)
	else:
		if step == 2:
			var za := _jl_zone(a_lo, a_hi)
			m.set_u32(za, (cmd_c() & 0xfff) | (m.u32(za) & 0xfffff000))
			var zb := _jl_zone(b_lo, b_hi)
			var e := m.u32(zb)
			m.set_u32(zb, ((e ^ m.u32(_JL_MOVED)) & 0xfff) ^ e)
		cmd_finish()
		return 0
	cmd_advance()
	return 0


## Joey 5b9470 caso 0x5c (opcodes 86, codigo en 571bc0): anade a la zona b el vinculo (a, c)
## con 56ab60(b, a, c) y termina.
func _c5b9470_5c() -> int:
	f56ab60(cmd_b(), cmd_a(), cmd_c())
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x5d (opcodes 87, codigo en 571c40): quita de la zona b el vinculo de
## referencia a. Si c & 0xff es 3 o queda fuera de 1-8 usa 56aca0 (tipos 3 y 0xb-0xd) y si no
## 56abe0 (el resto); el tercer argumento es 1 (todos los que coincidan) cuando c >> 8 es 0 y 0
## si no. Termina.
func _c5b9470_5d() -> int:
	var c := cmd_c()
	var all := 1 if (c >> 8) == 0 else 0
	var kind := c & 0xff
	if kind >= 1 and kind <= 8 and kind != 3:
		f56abe0(cmd_b(), cmd_a(), all)
	else:
		f56aca0(cmd_b(), cmd_a(), all)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x5e (opcodes 88, codigo en 571cd0): sobre el contador u16 (+8) de la zona
## a & 0xff de p, suma b si c no es 0 o lo fija a b si c es 0. Termina.
func _c5b9470_5e() -> int:
	var at := _jl_zone(cmd_p(), cmd_a() & 0xff) + JoeyMem.Z_COUNTER
	if cmd_c() != 0:
		m.set_u16(at, m.u16(at) + cmd_b())
	else:
		m.set_u16(at, cmd_b())
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x5f (opcodes 8a, codigo en 571d70): si la zona a de p tiene carta (indice
## distinto de 0), pone (b & 0xf) en los bits 2-5 de sus banderas (+6) conservando el resto.
## Termina siempre.
func _c5b9470_5f() -> int:
	var at := _jl_zone(cmd_p(), cmd_a())
	if (m.u32(at) & 0xfff) != 0:
		var flags := m.u16(at + JoeyMem.Z_FLAGS)
		m.set_u16(at + JoeyMem.Z_FLAGS, ((cmd_b() & 0xf) << 2) | (flags & 0xffc3))
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x61 (opcodes 8d, codigo en 571de0): vacia los vinculos (+0xa) de la zona
## a de p (ver _jl_clear_links).
func _c5b9470_61() -> int:
	return _jl_clear_links()


## Joey 5b9470 caso 0x6b (opcodes a2, codigo en 571de0, el mismo que 0x61): vacia los vinculos
## de la zona a de p (ver _jl_clear_links).
func _c5b9470_6b() -> int:
	return _jl_clear_links()


## Cuerpo comun de 0x61 y 0x6b: pone a 0 el contador de vinculos (u16 +0xa) de la zona a de p y
## termina el comando.
func _jl_clear_links() -> int:
	m.set_u16(_jl_zone(cmd_p(), cmd_a()) + JoeyMem.Z_LINKS_N, 0)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x66 (opcodes 92, codigo en 573c30): marca la zona a de p: pone el bit 14
## de la entrada si b & 1; en el estado suma 8 si b & 4 y 0x10000 si no; y toca el bit 1 del
## estado con 570710(p, a, 1, 0). Ademas, en las fases 6-7 del turno de p (turno & 0xe == 6 y p
## es el jugador del turno), quita el bit a de la mascara u16 +0x10 del jugador. Termina.
func _c5b9470_66() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var at := _jl_zone(p, a)
	if (m.u8(JoeyMem.CMD + 4) & 1) != 0:
		m.set_u32(at, m.u32(at) | 0x4000)
	var status := m.u32(at + JoeyMem.Z_STATUS)
	if (m.u8(JoeyMem.CMD + 4) & 4) != 0:
		status |= 8
	else:
		status |= 0x10000
	m.set_u32(at + JoeyMem.Z_STATUS, status)
	f570710(p, a, 1, 0)
	var turn := m.u8(JoeyMem.TURN)
	if (turn & 0xe) == 6 and p == (turn & 1):
		var mask_at := JoeyMem.PLAYER + 0x10 + (p & 1) * JoeyMem.PLAYER_SIZE
		m.set_u16(mask_at, m.u16(mask_at) & ~(1 << (a & 0x1f)))
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x67 (opcodes 94, codigo en 573cf0): pone el bit 9 de las banderas del
## objeto de la zona a + c de p a (b & 1), conservando el resto. Si a + c pasa de 10 usa la
## carta separada (JoeyMem.DETACHED) cuando a57840 la situa en (p, a), o el objeto vacio
## (DETACHED_EMPTY) si no. Termina.
func _c5b9470_67() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var z := cmd_c() + a
	var obj := 0
	if z > 10:
		var battle := m.u32(JoeyMem.BATTLE) & 0xffff
		if p == (battle & 1) and a == ((battle >> 8) & 7):
			obj = JoeyMem.DETACHED
		else:
			obj = JoeyMem.DETACHED_EMPTY
	else:
		obj = _jl_zone(p, z)
	m.set_u16(obj + JoeyMem.Z_FLAGS, ((cmd_b() & 1) << 9) | (m.u16(obj + JoeyMem.Z_FLAGS) & 0xfdff))
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x6d (opcodes a6, codigo en 573da0): escribe en la zona a & 0xff de p la
## entrada (c << 16 | b) con el indice de 12 bits de la carta b sustituido por 402460(b & 0xfff)
## (5675c0) y termina.
func _c5b9470_6d() -> int:
	var local := m.local(4)
	m.set_u32(local, (cmd_c() << 16) | cmd_b())
	var at := _jl_zone(cmd_p(), cmd_a() & 0xff)
	var idx := f402460(cmd_b() & 0xfff)
	m.set_u32(local, (idx & 0xfff) | (m.u32(local) & 0xfffff000))
	f5675c0(at, local)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x6e (opcodes a7, codigo en 573e30): solo en el paso 0 (en otro paso
## termina). Toma la entrada de la zona a de p (5700f0), la marca para el cementerio (quita el
## bit 19 y pone el 20) y, si es un monstruo propio (zona a < 5 y propietario p) cuya carta no
## es 0x780-0x783 y b es 0, pone el bit 24 de a56430 del jugador; despues 56a650(p, a, b) y avisa
## al buzon 40cdb0 con la entrada movida (destino 0xe si b es 0 y 0xf si no). Termina.
func _c5b9470_6e() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var b := cmd_b()
	if cmd_step() != 0:
		cmd_finish()
		return 0
	var entry := f5700f0(p, a, 0)
	m.set_u32(entry, (m.u32(entry) & 0xfff7ffff) | 0x100000)
	var at := _jl_zone(p, a)
	if p == ((m.u32(at) >> 0xc) & 1) and a < 5:
		var card_id := f4022e0(m.u16(at) & 0xfff) & 0xffff
		if card_id < 0x780 or (f4022e0(m.u16(at) & 0xfff) & 0xffff) > 0x783:
			if b == 0:
				var flag_at := 0xa56430 + (p & 1) * JoeyMem.PLAYER_SIZE
				m.set_u32(flag_at, m.u32(flag_at) | 0x1000000)
	f5675c0(_JL_MOVED, at)
	f56a650(p, a, b)
	var moved := m.u32(_JL_MOVED)
	var from := m.local(4)
	var to := m.local(4)
	m.set_u16(from, ((((m.u8(at + JoeyMem.Z_FLAGS) << 8) | (a & 0xff)) << 6) | (p & 1)) & 0xffff)
	m.set_u16(to, (((((1 if b != 0 else 0) + 0xe) & 0x1f) | 0xc020) << 1) | ((moved >> 0xc) & 1))
	f40cdb0(moved & 0xfff, from, to)
	cmd_advance()
	return 0


## Joey 5b9470 caso 0x71 (opcodes b0, codigo en 573bd0): salvo en el turno remoto (bit 4 de
## a577fa con distinto jugador que a54e5c), si la cadena a55c80 tiene mas de un eslabon marca el
## ultimo (a55b1c + n * 20) con el bit 2 y, si a no es 0, tambien el 3. Termina.
func _c5b9470_71() -> int:
	var turn := m.u8(JoeyMem.TURN)
	if (turn & 0x10) == 0 or ((m.u8(JoeyMem.MODE) ^ turn) & 1) == 0:
		var n := m.u16(0xa55c80)
		if n > 1:
			var at := 0xa55b1c + n * 20
			m.set_u8(at, m.u8(at) | 4)
			if cmd_a() != 0:
				m.set_u16(at, m.u16(at) | 8)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x75 (opcodes c0, codigo en 5732d0): saca la carta a de la mano de p (paso
## 1: _jl_send_hand, buzon 40cdb0 hacia 0x5c) y la manda al cementerio con 56c590 (paso 2), con
## las banderas de c (0x20 cara abajo, 1 bit 22). Con b = 0 no hace nada y el comando no
## termina. Ver _jl_hand_to_grave.
func _c5b9470_75() -> int:
	return _jl_hand_to_grave(cmd_c())


## Joey 5b9470 caso 0x7e (opcodes cc, codigo en 573bb0): escribe c = 0x20 en el comando y hace
## el caso 0x75 (cara abajo).
func _c5b9470_7e() -> int:
	m.set_u16(JoeyMem.CMD + 6, 0x20)
	return _jl_hand_to_grave(cmd_c())


## Cuerpo comun de 0x75 y 0x7e: con b = 0 no hace nada; el paso 0 solo avanza, el 1 envia la
## entrada a de la mano de p al buzon hacia 0x5c (_jl_send_hand) y el 2 la retira (56d190),
## ajusta la entrada movida segun c (0x20: quita el bit 19 y pone el 20; 1: pone el 22) y la
## manda al cementerio (56c590); despues termina.
func _jl_hand_to_grave(c: int) -> int:
	var p := cmd_p()
	var a := cmd_a()
	if cmd_b() == 0:
		return 0
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		return 0
	if step == 1:
		_jl_send_hand(p, a, 0x805c)
		return 0
	if step == 2:
		f56d190(p)
		var moved := m.u32(_JL_MOVED)
		if (c & 0x20) != 0:
			moved = (moved & 0xfff7ffff) | 0x100000
			m.set_u32(_JL_MOVED, moved)
		if (c & 1) != 0:
			m.set_u32(_JL_MOVED, moved | 0x400000)
		f56c590(_JL_MOVED)
	cmd_finish()
	return 0


## Paso 1 comun de 0x75/0x76: copia la entrada a de la mano de p a _JL_MOVED (5675c0) y borra
## el indice de la entrada original; avisa al buzon 40cdb0 con origen
## ((a & 0xff) << 6) | (p & 1) | 0x8016 y destino ((movida >> 12) & 1) | to_base (0x805c en 0x75,
## 0x805e en 0x76); avanza el paso.
func _jl_send_hand(p: int, a: int, to_base: int) -> void:
	var hand := _jl_hand(p, a)
	f5675c0(_JL_MOVED, hand)
	m.set_u32(hand, m.u32(hand) & 0xfffff000)
	var moved := m.u32(_JL_MOVED)
	var from := m.local(4)
	var to := m.local(4)
	m.set_u16(from, ((a & 0xff) << 6) | (p & 1) | 0x8016)
	m.set_u16(to, ((moved >> 0xc) & 1) | to_base)
	f40cdb0(moved & 0xfff, from, to)
	cmd_advance()


## Joey 5b9470 caso 0x76 (opcodes c1, codigo en 573430): saca la carta a de la mano de p (paso
## 1: _jl_send_hand, buzon 40cdb0 hacia 0x5e) y, cuando 44ba10 no esta ocupado, la retira con
## 56d190 y la excluye con 56c640 (paso 2), aplicando a la entrada movida las banderas de c
## (0x10, 0x20, 1). Con b = 0 o del paso 3 en adelante no hace nada y el comando no termina.
## Ver _jl_hand_to_banish.
func _c5b9470_76() -> int:
	return _jl_hand_to_banish(cmd_c())


## Joey 5b9470 caso 0x7f (opcodes cd, codigo en 573bc0): escribe c = 0x20 en el comando y hace
## el caso 0x76.
func _c5b9470_7f() -> int:
	m.set_u16(JoeyMem.CMD + 6, 0x20)
	return _jl_hand_to_banish(cmd_c())


## Cuerpo comun de 0x76 y 0x7f: con b = 0 no hace nada; el paso 0 solo avanza, el 1 envia la
## entrada a de la mano de p al buzon hacia 0x5e (_jl_send_hand) y el 2, cuando 44ba10 esta
## libre, la retira (56d190, solo si b != 0), ajusta la entrada movida segun c (0x10: quita el
## bit 20 y pone el 19; 0x20: quita el 19 y pone el 20; 1: pone el 22) y la excluye con
## 56c640(movida, 0). Despues termina; del paso 3 en adelante no hace nada.
func _jl_hand_to_banish(c: int) -> int:
	var p := cmd_p()
	var a := cmd_a()
	if cmd_b() == 0:
		return 0
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		return 0
	if step == 1:
		_jl_send_hand(p, a, 0x805e)
		return 0
	if step != 2 or f44ba10() != 0:
		return 0
	if cmd_b() != 0:
		f56d190(p)
	var moved := m.u32(_JL_MOVED)
	if (c & 0x10) != 0:
		moved = (moved & 0xffefffff) | 0x80000
		m.set_u32(_JL_MOVED, moved)
	if (c & 0x20) != 0:
		moved = (moved & 0xfff7ffff) | 0x100000
		m.set_u32(_JL_MOVED, moved)
	if (c & 1) != 0:
		m.set_u32(_JL_MOVED, moved | 0x400000)
	f56c640(_JL_MOVED, 0)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x77 (opcodes c2, codigo en 573720): 56d010(p, entrada) con la entrada
## local (b << 16 | a) y el indice de la carta a (402460). Termina.
func _c5b9470_77() -> int:
	var local := _jl_entry_ab()
	f56d010(cmd_p(), local)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x78 (opcodes c3, codigo en 5735d0): saca la carta a de la mano de p (los
## pasos 0 y 1 en el mismo tick: el 0 avanza y cae en el 1; buzon 40cdb0 hacia 0x1a, con el bit
## 6 puesto si b es 0) y, del paso 2 en adelante, la coloca con 568c00 si b != 0 o con 568ca0 si
## no; entonces termina.
func _c5b9470_78() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		step = 1
	if step == 1:
		var hand := _jl_hand(p, a)
		f5675c0(_JL_MOVED, hand)
		m.set_u32(hand, m.u32(hand) & 0xfffff000)
		var moved := m.u32(_JL_MOVED)
		var from := m.local(4)
		var to := m.local(4)
		m.set_u16(from, ((a & 0xff) << 6) | (p & 1) | 0x8016)
		m.set_u16(to, ((1 if cmd_b() == 0 else 0) << 6) | ((moved >> 0xc) & 1) | 0x1a)
		f40cdb0(moved & 0xfff, from, to)
		cmd_advance()
		return 0
	if step == 2:
		f56d190(p)
		if cmd_b() != 0:
			f568c00((m.u32(_JL_MOVED) >> 0xc) & 1, _JL_MOVED)
		else:
			f568ca0((m.u32(_JL_MOVED) >> 0xc) & 1, _JL_MOVED)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x7c (opcodes c7, codigo en 573800): intercambio de cartas de mano entre p
## y el rival q = ~p & 1. Paso 0: la b del rival pasa a p (56cef0) y el buzon 40cdb0 avisa de la
## mano rival a la propia. Paso 1: esa entrada se quita de la mano rival (56d010). Pasos 2 y 3:
## la a de p pasa al rival (56cef0) y se quita de la mano de p (56d010). Del paso 4 en adelante
## termina.
func _c5b9470_7c() -> int:
	var p := cmd_p()
	var q := (~p) & 1
	var step := cmd_step()
	if step > 3:
		cmd_finish()
		return 0
	match step:
		0:
			f56cef0(p, _jl_hand(q, cmd_b()))
			_jl_swap_mail(q, cmd_b() & 0xff, p)
		1:
			f56d010(1 - p, _jl_hand(q, cmd_b()))
		2:
			f56cef0(1 - p, _jl_hand(p, cmd_a()))
			_jl_swap_mail(p & 1, cmd_a() & 0xff, q)
		3:
			f56d010(p, _jl_hand(p, cmd_a()))
	cmd_advance()
	return 0


## Buzon 40cdb0(1) de 0x7c: aviso desde la posicion `pos` de la mano de `from_p` hasta el final
## de la mano de `to_p`. Las palabras son from_p | 0x16 | (pos << 6) y
## (to_p & 1) | 0x16 | ((((cartas & 0x3ff) + 0x3ff) << 6) & 0x3fc0), ambas pasadas por 570420;
## `cartas` es el u16 +8 de la mano de destino.
func _jl_swap_mail(from_p: int, pos: int, to_p: int) -> void:
	var from := m.local(4)
	var to := m.local(4)
	m.set_u16(from, _jl_with_570420(from_p | 0x16 | (pos << 6)))
	var count := m.u16(JoeyMem.PLAYER + JoeyMem.P_HAND_N + (to_p & 1) * JoeyMem.PLAYER_SIZE)
	var w := (to_p & 1) | 0x16 | ((((count & 0x3ff) + 0x3ff) << 6) & 0x3fc0)
	m.set_u16(to, _jl_with_570420(w))
	f40cdb0(1, from, to)


## Joey 5b9470 caso 0x7d (opcodes cb, codigo en 573790): 56cef0(p, entrada) con la entrada
## local (b << 16 | a) y el indice de la carta a (402460). Termina.
func _c5b9470_7d() -> int:
	var local := _jl_entry_ab()
	f56cef0(cmd_p(), local)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x82 (opcodes d0, codigo en 572cd0): busca la carta a de p con 56cac0
## (paso 1; si no esta, termina), la retira (56c870) con buzon 40cdb0 de 0x5c a 0x1a y la
## coloca con 568c00 tras 5674a0 (paso 2). Ver _jl_place_found.
func _c5b9470_82() -> int:
	return _jl_place_found(0x1a, true)


## Joey 5b9470 caso 0x83 (opcodes d1, codigo en 572db0): como 0x82 (ver _jl_place_found) pero
## con el buzon hacia 0x5a y la colocacion con 568ca0.
func _c5b9470_83() -> int:
	return _jl_place_found(0x5a, false)


## Cuerpo comun de 0x82 y 0x83: el paso 0 avanza; el 1 busca la carta a de p (indice 402460)
## con 56cac0 y, si aparece, la retira (56c870), avisa al buzon 40cdb0 de 0x5c a `to_base` y
## avanza, y si no aparece termina; el paso 2 la coloca tras 5674a0 con 568c00 (`face_up`) o
## 568ca0, y termina.
func _jl_place_found(to_base: int, face_up: bool) -> int:
	var p := cmd_p()
	var idx := f402460(cmd_a())
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		return 0
	if step == 1:
		if f56cac0(p, idx, _JL_MOVED) != 0:
			f56c870(p, _JL_MOVED)
			var from := m.local(4)
			var to := m.local(4)
			m.set_u16(from, (p & 1) | 0x805c)
			m.set_u16(to, (p & 1) | to_base)
			f40cdb0(m.u32(_JL_MOVED) & 0xfff, from, to)
			cmd_advance()
			return 0
		cmd_finish()
		return 0
	f5674a0(_JL_MOVED)
	if face_up:
		f568c00(p, _JL_MOVED)
	else:
		f568ca0(p, _JL_MOVED)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x84 (opcodes d2, codigo en 572ae0): retira de p la entrada local
## (b << 16 | a) con 56c870 y avisa al buzon 40cdb0 de 0x5c al final de la mano (o a 0x58 si la
## carta es de clase 2); los pasos 0 y 1 corren en el mismo tick. En el paso 2 la anade con
## 568d10 (clase 2) o 56cef0 tras 5674a0.
func _c5b9470_84() -> int:
	var p := cmd_p()
	var local := _jl_entry_ab()
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		step = 1
	if step == 1:
		f56c870(p, local)
		f5675c0(_JL_MOVED, local)
		var moved := m.u32(_JL_MOVED)
		var from := m.local(4)
		var to := m.local(4)
		m.set_u16(from, (p & 1) | 0x805c)
		var count := m.u8(JoeyMem.PLAYER + JoeyMem.P_HAND_N + (p & 1) * JoeyMem.PLAYER_SIZE)
		var w := ((moved >> 0xc) & 1) | 0x16 | (count << 6)
		w = _jl_with_570420(w)
		if (f402740(m.u32(_JL_MOVED) & 0xfff) & 0xffff) == 2:
			w = (w & 0x4001) | 0x58
		m.set_u16(to, w)
		f40cdb0(m.u32(_JL_MOVED) & 0xfff, from, to)
		cmd_advance()
		return 0
	f5674a0(local)
	if (f402740(m.u32(_JL_MOVED) & 0xfff) & 0xffff) == 2:
		f568d10(p, local)
	else:
		f56cef0(p, local)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x85 (opcodes d3, codigo en 572fb0): retira (56c870) la entrada local
## (b << 16 | a) con el indice de la carta a, del jugador que indica el bit 12 de a. Termina.
func _c5b9470_85() -> int:
	var local := _jl_entry_ab()
	f56c870((m.u32(local) >> 0xc) & 1, local)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x86 (opcodes d4, codigo en 572e90): retira de p la entrada local
## (b << 16 | a) (56c870, buzon 40cdb0 de 0x5c a 0x5e; paso 1) y, cuando 44ba10 no esta ocupado,
## la excluye con 56c640 (paso 2, que termina). Del paso 3 en adelante no hace nada y el comando
## no termina.
func _c5b9470_86() -> int:
	var p := cmd_p()
	var local := _jl_entry_ab()
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		return 0
	if step == 1:
		f56c870(p, local)
		f5675c0(_JL_MOVED, local)
		var from := m.local(4)
		var to := m.local(4)
		m.set_u16(from, (p & 1) | 0x805c)
		m.set_u16(to, (p & 1) | 0x805e)
		f40cdb0(m.u32(_JL_MOVED) & 0xfff, from, to)
		cmd_advance()
		return 0
	if step == 2 and f44ba10() == 0:
		f56c640(local, 0)
		cmd_finish()
	return 0


## Joey 5b9470 caso 0x87 (opcodes d6, codigo en 573010): solo con el paso a 0 (con otro paso no
## hace nada). Mientras el contador de cementerio de p (u16 +0xa; se mira su byte bajo) no sea
## 0, cada tick toma la carta de arriba (5700f0(p, 0xe, (n & 0xff) - 1)), la quita con 570790,
## la mete con 5708d0 en 0xc (fusion) o 0xd (mazo) segun 567ad0 y avisa al buzon 40cdb0 hacia
## ese destino; cuando el contador queda a 0, la siguiente llamada termina.
func _c5b9470_87() -> int:
	if cmd_step() != 0:
		return 0
	var p := cmd_p()
	var counts := JoeyMem.PLAYER + JoeyMem.P_GRAVE_N + (p & 1) * JoeyMem.PLAYER_SIZE
	var n := m.u16(counts)
	if (n & 0xff) == 0:
		cmd_finish()
		return 0
	f5675c0(_JL_MOVED, f5700f0(p, 0xe, (n & 0xff) - 1))
	var from := m.local(4)
	var to := m.local(4)
	m.set_u16(from, (((((n & 0x3ff) + 0x3ff) << 6) & 0x3fc0) | (p & 1) | 0x1c) | 0x8000)
	var r := f567ad0(m.u32(_JL_MOVED) & 0xfff)
	var w := ((((0xc if r != 0 else 0xd) & 0x1f) << 1) | (p & 1)) & 0xffff
	m.set_u16(to, w)
	f570790(p, 0xe, m.u8(counts) - 1)
	f5708d0(w & 1, (w >> 1) & 0x1f, (w >> 6) & 0xff, _JL_MOVED)
	f40cdb0(m.u32(_JL_MOVED) & 0xfff, from, to)
	return 0


## Joey 5b9470 caso 0x88 (opcodes d7, codigo en 573270): 56c590 de la entrada local
## (b << 16 | a) con el indice de la carta a (402460). Termina.
func _c5b9470_88() -> int:
	f56c590(_jl_entry_ab())
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x8a (opcodes dc, codigo en 572a70): 569200(p, entrada) con la entrada
## local (b << 16 | a) y el indice de la carta a (402460). Termina.
func _c5b9470_8a() -> int:
	var local := _jl_entry_ab()
	f569200(cmd_p(), local)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x8b (opcodes dd, codigo en 572780): retira de p la entrada local
## (b << 16 | a) con 569200 (paso 1; si no esta, termina) y avisa al buzon 40cdb0 de 0x18 a
## 0x1c/0x1e segun c & 1; en el paso 2, cuando 44ba10 no esta ocupado, la manda con 56c640
## (c & 1) o 56c590 y termina.
func _c5b9470_8b() -> int:
	var p := cmd_p()
	var c1 := cmd_c() & 1
	var local := _jl_entry_ab()
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		return 0
	if step == 1:
		if f569200(p, local) == 0:
			cmd_finish()
			return 0
		f5675c0(_JL_MOVED, local)
		var from := m.local(4)
		var to := m.local(4)
		m.set_u16(from, (p & 1) | 0x8018)
		m.set_u16(to, (((((1 if c1 != 0 else 0) + 0xe) & 0x1f) | 0xc020) << 1) | (p & 1))
		f40cdb0(m.u32(_JL_MOVED) & 0xfff, from, to)
		cmd_advance()
		return 0
	if f44ba10() != 0:
		return 0
	if c1 != 0:
		f56c640(_JL_MOVED, 0)
	else:
		f56c590(_JL_MOVED)
	cmd_finish()
	return 0


## Joey 5b9470 caso 0x8c (opcodes de, codigo en 573170): retira la entrada local (b << 16 | a)
## del jugador que indica el bit 12 de a con 56cd20 (paso 1, buzon 40cdb0 de 0x5e a 0x5c) y la
## manda con 56c590 (paso 2, que termina).
func _c5b9470_8c() -> int:
	var local := _jl_entry_ab()
	var owner := (m.u32(local) >> 0xc) & 1
	var step := cmd_step()
	if step == 0:
		cmd_advance()
		return 0
	if step == 1:
		f56cd20(owner, local)
		f5675c0(_JL_MOVED, local)
		var from := m.local(4)
		var to := m.local(4)
		m.set_u16(from, owner | 0x805e)
		m.set_u16(to, owner | 0x805c)
		f40cdb0(m.u32(_JL_MOVED) & 0xfff, from, to)
		cmd_advance()
		return 0
	f56c590(local)
	cmd_finish()
	return 0
