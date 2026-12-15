class_name JoeyPortH
extends JoeyPortG
## Motor nativo de Joey, lote H de la etapa 2: manejadores de comandos 4067d0-4086c0.
## Cada funcion se llama f<direccion de Joey_Pc.exe> (o _c5b9470_XX para los casos del despacho)
## y sobrescribe su declaracion con la misma aridad. Cotejo: re/scripts/joey_specs/port_h.py.
## Todos los manejadores devuelven 0: el avance lo lleva el estado del comando (cmd_advance y
## cmd_finish) y las esperas de presentacion se consultan con visual_busy.
##
## Omisiones de presentacion (FRONTERA_JOEY.md 2.5 y 3): las esperas sobre la lista de efectos
## 5f3280+0x132c..0x1330, la lista de marcadores de 5f3404, los objetos de LP 5f3280+0xe68/0xea8
## y el objeto +0x310 cuentan como "nada ocupado"; desaparecen la infraestructura C++ (new,
## shared_ptr, insercion en la lista) y el metodo +0x24 del objeto 5f3280+0x3c.

## Objeto grafico global: base de los contadores de LP (+0xe68/+0xea8, uno por jugador cada
## 0x40) y del objeto de campo (+0x310).
const _JH_GRAPHICS := 0x5f3280
## Objeto de la mano visual (this de 41d050); los comandos esperan a que su byte bajo sea 0.
const _JH_HAND_OBJ := 0x5f300c
## Tres u32 consecutivos (+0, +4, +8) con los indices retenidos por e8 (408210); los lee la
## explosion 7a de e9 (408270).
const _JH_HELD := 0x5f25d8
## Cementerio del jugador 0 (u8 contador y lista u32; el 1 suma 0xd44) y carta en transito.
## _JH_GRAVE_N coincide con JoeyMem.P_GRAVE_N del jugador 0.
const _JH_GRAVE_N := 0xa55d6a
## Lista u32 del cementerio; se indexa con el contador * 4 + jugador.
const _JH_GRAVE_LAST := 0xa566ec
## Entrada que pasa entre rutinas (56c7c0/5675c0 la escriben y 40cdb0/40ce10/5686e0 la leen);
## aqui solo se usa su indice, u32 & 0xfff.
const _JH_MOVED := 0xa558b0


## Joey FUN_004067d0: comando 71, invocacion de una carta a la zona con su efecto (cinco pasos:
## efecto de invocacion, pausa de 8 ticks, buzon tipo 4 y colocacion con 568610).
## p es el bit 15 del comando; bc = c << 16 | b; card = f402460(bc & 0xfff) & 0xfff y entry
## conserva card junto al resto de bc. Con f44baa0() (s32) menor que 1000, sel/low salen de a
## (loc 0xe usa sel = 1); si no, para loc 0xc-0xe se fuerza sel = 1 y low = o4. El paso 1
## rellena el aviso de invocacion (f44fcc0) y marca la carta en el panel (f41b050); el 2 espera
## la pausa de 8 ticks (cmd_advance con 0xffffc07f borra el contador de ticks); el 3 emite el
## buzon tipo 4 (f40ce10); el 4 espera, llama a 56d190 con p y coloca con 568610.
func f4067d0() -> int:
	var op := m.u16(JoeyMem.CMD)
	var a := cmd_a()
	var bc := (cmd_c() << 16) | cmd_b()
	var lo := a & 0xff
	var hi := a >> 8
	var loc := lo & 0xf
	var o4 := lo >> 4
	var p := op >> 15
	var o8 := p
	var oc := hi & 1
	var o10 := (hi >> 1) & 1
	var o18 := hi >> 4
	var card := f402460(bc & 0xfff) & 0xfff
	var entry := card | (bc & 0xfffff000)
	var sel: int
	var low: int
	if _s32(f44baa0()) < 1000:
		if loc == 0xe:
			sel = 1
			low = o4
		else:
			sel = o4
			low = o8
	else:
		if loc == 0xd or loc == 0xc or loc == 0xe:
			o8 = o4
			o4 = 1
		sel = o4
		low = o8
	var step := cmd_step()
	if step > 4:
		return 0
	if step == 0:
		cmd_advance()
		step = 1
	match step:
		1:
			if visual_busy("effects", 0, 0, 0x406913):
				return 0
			var info := m.local(4)
			m.set_u32(info, o18)
			m.set_u16(info, (((((o10 & 1) | (oc << 1)) & 0xff) << 8) | (o18 & 0xff)) << 6 | (p & 1))
			f44fcc0(0, card, info)
			# Insercion en la lista de efectos omitida; 41b050 pone la carta en el panel de detalle.
			f41b050(card)
			cmd_advance(0xffffc07f)
		2:
			if (cmd_tick() & 0x3f80) >= 0x400:
				cmd_advance(0xffffc07f)
		3:
			var where := m.local(4)
			m.set_u32(where, (((((sel & 0xff) | (oc << 9)) << 5) | (loc & 0x1f)) << 1 | (low & 1)) & 0xffff)
			var info := m.local(4)
			m.set_u32(info, ((((((o10 & 1) | (oc << 1)) & 0xff) << 8) | (o18 & 0xff)) << 6 | (p & 1)) & 0xffff)
			f40ce10(card, where, info)
			cmd_advance()
		4:
			if visual_busy("effects", 0, 0, 0x406abf):
				return 0
			f56d190(p)
			var at := m.local(4)
			m.set_u32(at, entry)
			f568610(p, o18, at, o10, oc)
			cmd_finish()
	return 0


## Joey FUN_00406b20: comando 72, una carta del cementerio (o por identidad) vuelve a la cima:
## la reordena, crea el efecto de activacion y espera.
## key = b >> 8 (identidad) y loc = b & 0xff (zona); idx = c, salvo con key != 0 (pasa a -1 y
## luego al indice de f5687d0 si coinciden jugador y zona) o con loc 0xe (pasa a -1 si
## f56cbd0(p, f4022e0(card)) == 0). El paso 0 mueve el cementerio solo si hace falta: con key,
## si idx >= 0 y no es la ultima entrada (f56c9e0); sin key, si f56cbd0 != 0 y la cima (0xe) no
## es ya la carta (f56c910); al mover, f44ef40(7) y f43c730 actualizan la cima. El paso 1 espera
## a los efectos y a la mano y, si f402690(card) != 0, muestra el busto (f403bf0). El paso 2
## localiza el objeto de la zona (f41cf60; si falta, f41cee0 con idx o con loc + idx y 0xff) y
## emite f450730(0, card) si idx es -1, no hay objeto o su +0x10 no es la carta; si no,
## f450260(0, card, f418b50(obj, key)). Despues f41b050 pone la carta en el panel. El paso 3
## espera y termina.
func f406b20() -> int:
	var p := cmd_p()
	var card := f402460(cmd_a()) & 0xffff
	var b := cmd_b()
	var key := (b >> 8) & 0xff
	var loc := b & 0xff
	var idx := cmd_c()
	if key != 0:
		var v := f5687d0(key) & 0xffffffff
		idx = -1
		if (v & 0xff) == p and ((v >> 8) & 0xff) == loc:
			idx = v >> 16
	elif loc == 0xe:
		if f56cbd0(p, f4022e0(card)) == 0:
			idx = -1
	match cmd_step():
		0:
			if loc == 0xe:
				var moved := false
				if key != 0:
					if idx >= 0 and idx != m.u8(_JH_GRAVE_N + (p & 1) * JoeyMem.PLAYER_SIZE) - 1:
						f56c9e0(p, key)
						moved = true
				elif f56cbd0(p, f4022e0(card)) != 0:
					if obj_u32(f41cf60(p, 0xe), 0x10) != card:
						f56c910(p, card)
						moved = true
				if moved:
					f44ef40(7)
					f43c730(f41cf60(p, 0xe), card)
			cmd_advance()
		1:
			if not visual_busy("effects") and f41d050(m.u32(_JH_HAND_OBJ)) & 0xff == 0:
				if f402690(card) != 0:
					f403bf0(p, f4022e0(card) & 0xffff)
				cmd_advance()
		2:
			if visual_busy("effects", 0, 0, 0x406d03):
				return 0
			var obj := f41cf60(p, loc)
			if obj == 0:
				obj = f41cee0(p, loc, idx & 0xffffffff)
				if obj == 0 and loc + idx <= 4:
					obj = f41cee0(p, (loc + idx) & 0xffffffff, 0xff)
			if idx == -1 or obj == 0 or obj_u32(obj, 0x10) != card:
				f450730(0, card)
			else:
				var place := m.local(4)
				m.set_u32(place, key)
				f450260(0, card, f418b50(obj, place))
			# Insercion en la lista de efectos y functor temporal (vtable 5da440) omitidos; 41b050
			# pone la carta en el panel de detalle.
			f41b050(card)
			cmd_advance()
		3:
			if visual_busy("effects", 0, 0, 0x406f34):
				return 0
			cmd_finish()
	return 0


## Joey FUN_00406f70: comando 73, busto de reaccion y efecto de activacion de la carta.
## El paso 0 muestra el busto (f403bf0) si f402690(card) != 0; el 1 espera a los efectos y
## emite f450730(0, card); el 2 espera al efecto de 0x407023 y termina.
func f406f70() -> int:
	var p := cmd_p()
	var card := f402460(cmd_a()) & 0xffff
	match cmd_step():
		0:
			if f402690(card) != 0:
				f403bf0(p, f4022e0(card) & 0xffff)
			cmd_advance()
		1:
			if visual_busy("effects", 0, 0, 0x406fdb):
				return 0
			f450730(0, card)
			cmd_advance()
		2:
			if visual_busy("effects", 0, 0, 0x407023):
				return 0
			cmd_finish()
	return 0


## Joey FUN_00407120: comandos 6e, 75 y 76; solo llaman al metodo +0x24 de 5f3280+0x3c (41b050)
## con el indice de la carta (f402460 de a), que pasa al panel de detalle, y terminan.
func f407120() -> int:
	f41b050(f402460(cmd_a()))
	cmd_finish()
	return 0


## Joey FUN_00407160: comando df, pone en la cima del cementerio la carta (por indice o, con b,
## por identidad) si no lo esta ya y espera a la mesa.
## Con b == 0 compara la cima (zona 0xe, campo +0x10) con card y mueve con f56c910; con b != 0
## compara b con la identidad de la ultima entrada,
## ((last >> 12) & 1) + ((last >> 24) & 0x7f) * 2, y mueve con f56c9e0. Al mover:
## f44ef40(7), f43c730 y f41b050 (panel de detalle). Con step 1 termina (cmd_finish) cuando
## f41d050(mano) & 0xff es 0; cualquier otro step distinto de 0 sale sin hacer nada.
func f407160() -> int:
	var p := cmd_p()
	var card := f402460(cmd_a()) & 0xffff
	var b := cmd_b()
	var step := cmd_step()
	if step == 0:
		if b == 0:
			if obj_u32(f41cf60(p, 0xe), 0x10) != card:
				f56c910(p, card)
				f44ef40(7)
				f43c730(f41cf60(p, 0xe), card)
				f41b050(card) # Metodo +0x24 de 5f3280+0x3c: panel de detalle.
		else:
			var pl := (p & 1) * JoeyMem.PLAYER_SIZE
			var last := m.u32(_JH_GRAVE_LAST + m.u8(_JH_GRAVE_N + pl) * 4 + pl)
			if ((last >> 12) & 1) + ((last >> 24) & 0x7f) * 2 != b:
				f56c9e0(p, b)
				f44ef40(7)
				f43c730(f41cf60(p, 0xe), card)
				f41b050(card) # Metodo +0x24 de 5f3280+0x3c: panel de detalle.
		cmd_advance()
	elif step != 1:
		return 0
	if f41d050(m.u32(_JH_HAND_OBJ)) & 0xff == 0:
		cmd_finish()
	return 0


## Joey FUN_004072b0: comando d8, saca del cementerio la ultima carta y la coloca en la zona
## (cima, buzon tipo 3 desde el cementerio y 5686e0).
## z = b >> 8 (zona) y owner = b & 0xff. El paso 0 asegura la cima (f56c910, f44ef40(7) y
## f43c730); el 1, con la mano libre, pasa la ultima entrada (contador - 1) a _JH_MOVED con
## f56c7c0 y emite el buzon tipo 3 (f40cdb0) con dos u16 contiguos: +2 = jugador | 0x805c y
## +0 = (z % 5) << 6 | (owner & 1) | 0x800a; el 2 coloca con 5686e0(owner, z, _JH_MOVED, 1).
func f4072b0() -> int:
	var p := cmd_p()
	var card := f402460(cmd_a()) & 0xffff
	var b := cmd_b()
	var z := (b >> 8) & 0xff
	var owner := b & 0xff
	match cmd_step():
		0:
			if obj_u32(f41cf60(p, 0xe), 0x10) != card:
				f56c910(p, card)
				f44ef40(7)
				f43c730(f41cf60(p, 0xe), card)
			cmd_advance()
		1:
			if f41d050(m.u32(_JH_HAND_OBJ)) & 0xff == 0:
				f56c7c0(p, (m.u8(_JH_GRAVE_N + (p & 1) * JoeyMem.PLAYER_SIZE) - 1) & 0xffffffff, _JH_MOVED)
				# local_8 en +0 y local_6 en +2, contiguas como en la pila del original; se
				# empaquetan en un unico local de 4 bytes (both) que se pasa a f40cdb0.
				var both := m.local(4)
				m.set_u16(both + 2, (p & 1) | 0x805c)
				m.set_u16(both, (((z % 5) & 0xff) << 6) | (owner & 1) | 0x800a)
				f40cdb0(m.u32(_JH_MOVED) & 0xfff, both + 2, both)
				cmd_advance()
		2:
			f5686e0(owner, z, _JH_MOVED, 1)
			cmd_finish()
	return 0


## Joey FUN_00407440: comando ad, busto de reaccion (403c80) y espera de los efectos.
## b es el tercer argumento del busto; tras el paso 0 se espera al efecto de 0x4074cc y se
## termina.
func f407440() -> int:
	var p := cmd_p()
	var card := f402460(cmd_a()) & 0xffff
	var b := cmd_b()
	if cmd_step() == 0:
		f403c80(p, f4022e0(card) & 0xffff, b)
		cmd_advance()
	if visual_busy("effects", 0, 0, 0x4074cc):
		return 0
	cmd_finish()
	return 0


## Joey FUN_004074f0: comando 95, sacrificio: suelta el marcador y manda la carta de la zona al
## cementerio (o a excluidas con b) con buzon tipo 4.
## Los pasos 0 y 2 esperan a los marcadores (0x40754f y 0x4075f6); el 1 suelta el marcador con
## f486cc0 y avanza borrando el contador de ticks. El paso 3 lee la entrada de la zona con
## f5700f0, le limpia los bits 21-23 (0xff1fffff) y, si el jugador es el dueno ((e >> 12) & 1),
## a < 5, b == 0 y la carta (f4022e0) cae fuera de 0x780-0x783, marca el bit 24 de un campo por
## jugador en 0xa56430. Luego f5675c0(_JH_MOVED, ptr) guarda la entrada, from empaqueta jugador,
## zona a y banderas de la zona, y to el dueno de la entrada movida y la zona de destino (0xe,
## 0xf con b). f570790/5708d0/5703a0/570420 ajustan el destino y f40ce10 emite el buzon tipo 4
## con el indice de _JH_MOVED, from y to.
func f4074f0() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var b := cmd_b()
	match cmd_step():
		0:
			if visual_busy("markers", 0, 0, 0x40754f):
				return 0
			cmd_advance()
		1:
			# local_4 (sin uso posterior en este tick): ((banderas << 8 | a) << 6 | p).
			f486cc0(p, a)
			cmd_advance(0xffffc07f)
		2:
			if visual_busy("markers", 0, 0, 0x4075f6):
				return 0
			cmd_advance()
		3:
			var ptr := f5700f0(p, a, 0)
			var e := m.u32(ptr) & 0xff1fffff
			m.set_u32(ptr, e)
			if p == ((e >> 12) & 1) and a < 5 and b == 0:
				if (f4022e0(e & 0xfff) & 0xffff) < 0x780 or (f4022e0(m.u16(ptr) & 0xfff) & 0xffff) > 0x783:
					var at := 0xa56430 + (p & 1) * JoeyMem.PLAYER_SIZE
					m.set_u32(at, m.u32(at) | 0x1000000)
			f5675c0(_JH_MOVED, ptr)
			var flags := m.u16(JoeyMem.zone(p, a) + JoeyMem.Z_FLAGS)
			var from := (((((flags << 13) & 0xffff) | (a & 0x1f)) << 1) | (p & 1)) & 0xffff
			# local_c no se inicializa: sus bits 6-13 y 14-15 que se usan quedan fijados abajo
			# (bit 6 siempre 1, 14 y 15 los reescriben 5703a0 y 570420); se modela a 0.
			var to := (((m.u32(_JH_MOVED) >> 12) & 1) & 0xc041) | ((((int(b != 0) + 0xe) & 0x1f) | 0x20) << 1)
			f570790(p & 1, a & 0x1f, 0)
			var index := 0 if b != 0 else (to >> 6) & 0xff
			f5708d0(to & 1, (to >> 1) & 0x1f, index, _JH_MOVED)
			var r := f5703a0(to & 1, (to >> 1) & 0x1f, (to >> 6) & 0xff)
			to = ((r & 1) << 14) | (to & 0xbfff)
			var r2 := f570420(to & 1, (to >> 1) & 0x1f, (to >> 6) & 0xff)
			to = ((r2 << 15) & 0xffff) | (to & 0x7fff)
			var from_at := m.local(4)
			m.set_u32(from_at, from)
			var to_at := m.local(4)
			m.set_u32(to_at, to)
			f40ce10(m.u32(_JH_MOVED) & 0xfff, from_at, to_at)
			cmd_advance()
		_:
			cmd_finish()
	return 0


## Joey FUN_00407860: comando 56, apaga el objeto de batalla (413ad0) y termina, sin pasos.
func f407860() -> int:
	f413ad0()
	cmd_finish()
	return 0


## Joey FUN_00407880: comando 33, ataque: fija atacante (a), objetivo (b) y bando en a57840 y
## lanza el objeto de batalla.
## El bando es c - 1, o 1 - p si c es 0; queda en el bit 1, el atacante a en los bits 8-10 y el
## objetivo b en los 11-13, conservando el resto de a57840 (mascara 0xc0fd) y el jugador p en el
## bit 0. Despues f413af0(a) y f413b30(c - 1, b); el paso 0 solo corre una vez y el comando sigue
## mientras f413b80() no sea 0.
func f407880() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var b := cmd_b()
	var c := cmd_c()
	if cmd_step() == 0:
		var w := m.u16(JoeyMem.BATTLE) & 0xfffb
		w ^= ((w & 0xff) ^ p) & 1
		m.set_u16(JoeyMem.BATTLE, w)
		var side := c - 1 if c != 0 else 1 - p
		var bits := ((((((b & 7) << 3) | (a & 7)) << 7) | (side & 1)) << 1) | (m.u32(JoeyMem.BATTLE) & 0xc0fd)
		m.set_u16(JoeyMem.BATTLE, bits)
		f413af0(a)
		f413b30((c - 1) & 0xffffffff, b)
		cmd_advance()
	if f413b80() == 0:
		cmd_finish()
	return 0


## Joey FUN_00407960: comando 34, ataque directo: a57840 con el bit 2, atacante a y bando.
## El paso 0 pone el bit 2 (ataque directo), el jugador p en el bit 0 y el bando en el bit 1
## (2 con p par, 0 con p impar), y empaqueta (a & 7) | 0x28 en el byte alto. Despues f413af0(a),
## f413b30(1 - p, -1) y espera a f413b80() como en el ataque normal.
func f407960() -> int:
	var p := cmd_p()
	var a := cmd_a()
	if cmd_step() == 0:
		m.set_u8(JoeyMem.BATTLE, m.u8(JoeyMem.BATTLE) | 4)
		var w := m.u16(JoeyMem.BATTLE)
		w ^= ((w & 0xff) ^ p) & 1
		m.set_u16(JoeyMem.BATTLE, w)
		# imul de 8 bits: (p + 1) * -2, del que solo queda el bit 1 (2 con p par, 0 con p impar).
		var side := (((p + 1) & 0xff) * 0xfe) & 2
		m.set_u16(JoeyMem.BATTLE, (side ^ (m.u32(JoeyMem.BATTLE) & 0xe8fd)) | ((((a & 7) | 0x28) & 0xff) << 8))
		f413af0(a)
		f413b30(1 - p, 0xffffffff)
		cmd_advance()
	if f413b80() == 0:
		cmd_finish()
	return 0


## Joey FUN_00407a20: comando 31, dano de batalla: 5b8210(0) y el objeto de batalla con los
## valores de a57850/a57860 leidos antes de la llamada.
## Las dos lecturas (primero a57860 y luego a57850) se hacen antes de f5b8210(0), como en el
## original; c se parte en dos bytes para f413ba0(v50, v60, c & 0xff, c >> 8).
func f407a20() -> int:
	var c := cmd_c()
	var v60 := m.u32(0xa57860)
	var v50 := m.u32(0xa57850)
	if cmd_step() == 0:
		f5b8210(0)
		f413ba0(v50, v60, c & 0xff, c >> 8)
		cmd_advance()
	if f413b80() == 0:
		cmd_finish()
	return 0


## Joey FUN_00407a90: comando 57, crea el marcador de sacrificio en la zona a (f486ca0 con p y
## a) y termina.
func f407a90() -> int:
	f486ca0(cmd_p(), cmd_a())
	cmd_finish()
	return 0


## Joey FUN_00407ac0: comando 58, suelta el marcador de la zona a + b (f486cc0) y espera a los
## marcadores (f486d30) para terminar.
func f407ac0() -> int:
	if cmd_step() == 0:
		f486cc0(cmd_p(), cmd_b() + cmd_a())
		cmd_advance()
	if f486d30() == 0:
		cmd_finish()
	return 0


## Joey FUN_00407b30: comando 59, marcador de material en (a, b) con f486ce0 y termina.
func f407b30() -> int:
	f486ce0(cmd_p(), cmd_a(), cmd_b())
	cmd_finish()
	return 0


## Joey FUN_00407b70: comando 5a, otro marcador en (a, b) (f486d00) y espera a los marcadores
## (f486d30) para terminar.
func f407b70() -> int:
	if cmd_step() == 0:
		f486d00(cmd_p(), cmd_a(), cmd_b())
		cmd_advance()
	if f486d30() == 0:
		cmd_finish()
	return 0


## Joey FUN_00407be0: comando e6, busto de reaccion (403c20), espera y musica segun LP.
## El paso 0 lanza el busto con p, a y c; despues se espera al efecto de 0x407c4d y f44ba00
## elige la musica.
func f407be0() -> int:
	if cmd_step() == 0:
		f403c20(cmd_p(), cmd_a(), cmd_c())
		cmd_advance()
	if visual_busy("effects", 0, 0, 0x407c4d):
		return 0
	f44ba00()
	cmd_finish()
	return 0


## Joey FUN_00407c70: comando 7f, voltea la carta de la zona a (buzon tipo 1) y cambia su
## posicion segun b.
## Una zona sin carta (u16 & 0xfff == 0) termina de inmediato. El paso 0, con c != 0 y b == 0,
## gira el busto (f403e10 con el bit 0 invertido); el 1, tras esperar al efecto de 0x407d86,
## manda f40cd70 tipo 1 con el byte alto = (bit 1 de +6) ^ b y el bajo = bit 0 invertido, y con
## c != 0 y b != 0 suelta la colocacion (f570710); el 2 actualiza las banderas +6 (bit 1 ^= b,
## bit 0 invertido) y llama a f56af90 si la carta queda boca abajo (bit 1 a 0) y b != 0.
func f407c70() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var b := cmd_b()
	var c := cmd_c()
	var z := JoeyMem.zone(p, a)
	if (m.u16(z) & 0xfff) == 0:
		cmd_finish()
		return 0
	match cmd_step():
		0:
			if c != 0 and b == 0:
				f403e10(p, 1 - (m.u8(z + 6) & 1))
			cmd_advance()
		1:
			if visual_busy("effects", 0, 0, 0x407d86):
				return 0
			var f := m.u8(z + 6)
			var hi := ((((f >> 1) & 1) ^ b) & 0xff) << 8 | ((1 - (f & 1)) & 0xff)
			f40cd70(1, (hi << 16) | ((a & 0xff) << 8) | (p & 0xff))
			if c != 0 and b != 0:
				f570710(p, a, 1, 1)
			cmd_advance()
		2:
			var flags := m.u16(z + 6)
			var w := ((((b & 1) << 1) ^ (flags & 2)) | ((flags ^ 1) & 0xfffd)) & 0xffff
			m.set_u16(z + 6, w)
			if (w & 2) == 0 and b != 0:
				f56af90(p, a)
			cmd_finish()
	return 0


## Joey FUN_00407e60: comando 80, voltea boca arriba o abajo la carta de la zona a (buzon tipo
## 2); sin c >> 8 alterna el bit 1 y renumera la colocacion.
## Una zona sin carta (u32 & 0xfff == 0) termina de inmediato. El paso 0 gira el busto si c & 1
## (f403dd0); el 1 emite f40cd70 tipo 2 (con c >> 8 != 0 el byte alto es b, si no el bit 1
## invertido; el bajo conserva el bit 0) y con c & 2 suelta la colocacion (f570710); el 2, solo
## sin c >> 8, alterna el bit 1: si queda boca arriba toma el numero de colocacion de
## JoeyMem.PLAYER y lo incrementa, y si no llama a f56af90.
func f407e60() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var b := cmd_b()
	var c := cmd_c()
	var z := JoeyMem.zone(p, a)
	if (m.u32(z) & 0xfff) == 0:
		cmd_finish()
		return 0
	match cmd_step():
		0:
			if c & 1:
				f403dd0(p)
			cmd_advance()
		1:
			var f := m.u8(z + 6)
			var hi: int
			if (c >> 8) != 0:
				hi = ((b & 0xff) << 8) | (f & 1)
			else:
				hi = (((1 - ((f >> 1) & 1)) & 0xff) << 8) | (f & 1)
			f40cd70(2, (hi << 16) | ((a & 0xff) << 8) | (p & 0xff))
			if c & 2:
				f570710(p, a, 1, 1)
			cmd_advance()
		2:
			if (c >> 8) == 0:
				var w := m.u16(z + 6) ^ 2
				m.set_u16(z + 6, w)
				if w & 2:
					m.set_u16(z + 4, m.u16(JoeyMem.PLAYER))
					m.set_u16(JoeyMem.PLAYER, m.u16(JoeyMem.PLAYER) + 1)
					cmd_finish()
					return 0
				f56af90(p, a)
			cmd_finish()
	return 0


## Joey FUN_00408030: comando 91, pone boca arriba la carta de la zona a (buzon tipo 2 si
## estaba boca abajo), renumera la colocacion y muestra el busto.
## Una zona sin carta termina de inmediato. El paso 0 llama a f403bc0; el 1, tras esperar al
## efecto de 0x4080ee, emite f40cd70 tipo 2 si el bit 1 estaba a 0; el 2 marca el bit 1, toma el
## numero de colocacion de JoeyMem.PLAYER y lo incrementa, suelta la colocacion (f570710) y
## llama a f403bf0; el 3 espera al efecto de 0x4081d1 y termina.
func f408030() -> int:
	var p := cmd_p()
	var a := cmd_a()
	var z := JoeyMem.zone(p, a)
	var card := m.u32(z) & 0xfff
	if card == 0:
		cmd_finish()
		return 0
	match cmd_step():
		0:
			f403bc0(p, f4022e0(card) & 0xffff)
			cmd_advance()
		1:
			if visual_busy("effects", 0, 0, 0x4080ee):
				return 0
			var w := m.u16(z + 6)
			if (w & 2) == 0:
				var hi := (((1 - ((w >> 1) & 1)) & 0xff) << 8) | (m.u8(z + 6) & 1)
				f40cd70(2, (hi << 16) | ((a & 0xff) << 8) | (p & 0xff))
			cmd_advance()
		2:
			m.set_u8(z + 6, m.u8(z + 6) | 2)
			m.set_u16(z + 4, m.u16(JoeyMem.PLAYER))
			m.set_u16(JoeyMem.PLAYER, m.u16(JoeyMem.PLAYER) + 1)
			f570710(p, a, 1, 1)
			f403bf0(p, f4022e0(card) & 0xffff)
			cmd_advance()
		3:
			if visual_busy("effects", 0, 0, 0x4081d1):
				return 0
			cmd_finish()
	return 0


## Joey FUN_00408210: comando e8, guarda en 5f25d8/dc/e0 los indices de los ids a, b y c (los
## lee la explosion de 408270).
## f402460 convierte cada id y el & 0xffff deja el indice de 16 bits en _JH_HELD + 0, + 4 y + 8.
func f408210() -> int:
	m.set_u32(_JH_HELD, f402460(cmd_a()) & 0xffff)
	m.set_u32(_JH_HELD + 4, f402460(cmd_b()) & 0xffff)
	m.set_u32(_JH_HELD + 8, f402460(cmd_c()) & 0xffff)
	cmd_finish()
	return 0


## Joey FUN_00408270: comando e9, busto (403d40) y efecto con las tres cartas retenidas en
## 5f25d8 (4520e0).
## El paso 0 llama a f403d40 y sale; los pasos distintos de 1 esperan al efecto de 0x4082d5 y
## terminan; el paso 1 espera al de 0x408319 y lanza f4520e0(0, p, card, held + 0, + 4, + 8).
func f408270() -> int:
	var p := cmd_p()
	var card := f402460(cmd_a()) & 0xffff
	var step := cmd_step()
	if step == 0:
		f403d40(p, f4022e0(card) & 0xffff)
		cmd_advance()
		return 0
	if step != 1:
		if visual_busy("effects", 0, 0, 0x4082d5):
			return 0
		cmd_finish()
		return 0
	if visual_busy("effects", 0, 0, 0x408319):
		return 0
	# Efecto con p, la carta y los tres indices retenidos; la insercion en la lista se omite.
	f4520e0(0, p, card, m.u32(_JH_HELD), m.u32(_JH_HELD + 4), m.u32(_JH_HELD + 8))
	cmd_advance()
	return 0


## Joey FUN_00408410: comando 40, LP del jugador a 0, contador de LP y fin del duelo (0x240).
## Pone a 0 la vida (0xa55d64, JoeyMem.P_LP del jugador) y su contador de LP (graphics + 0xe68
## + p * 0x40, f47c4d0), y activa los bits 0x240 de JoeyMem.MODE.
func f408410() -> int:
	var p := cmd_p()
	m.set_u16(0xa55d64 + (p & 1) * JoeyMem.PLAYER_SIZE, 0)
	f47c4d0(m.u32(_JH_GRAPHICS) + 0xe68 + (p << 6), 0)
	m.set_u16(JoeyMem.MODE, m.u16(JoeyMem.MODE) | 0x240)
	cmd_finish()
	return 0


## Joey FUN_00408470: cambio de LP de los comandos 42 (gain = 0, resta a) y 43 (suma a):
## contador de LP, busto, pausa de 11 ticks y musica segun LP.
## amount = a, negado en complemento a dos cuando gain es 0; this_lp es el contador del jugador
## (graphics + 0xe68 + p * 0x40). El paso 0 aplica f47c4f0 con el ultimo argumento a 1; el 1
## espera a los dos contadores y llama a f403ce0(p, amount) cuando c no es 0; el 2 espera al
## efecto de 0x40858a y a que el contador de ticks pase de 0x500; el 3 repite f47c4f0 con el
## ultimo argumento a 0; el 4 espera y elige la musica (f44ba00).
func f408470(gain: int) -> int:
	var p := cmd_p()
	var amount := cmd_a()
	if gain == 0:
		amount = (-amount) & 0xffffffff
	var this_lp := m.u32(_JH_GRAPHICS) + 0xe68 + (p << 6)
	match cmd_step():
		0:
			# 408470 lee primero graphics+ed8 y luego +e98 (LP held+30).
			if not visual_busy("lp_held", 1) and not visual_busy("lp_held", 0):
				f47c4f0(this_lp, amount, 0xffffffff, 1)
			cmd_advance()
		1:
			# Ambas consultas originales se ejecutan antes del AND de resultados.
			var busy1 := visual_busy("lp", 1)
			var busy0 := visual_busy("lp", 0)
			if busy1 or busy0:
				return 0
			if cmd_c() != 0:
				f403ce0(p, amount)
			cmd_advance(0xffffc07f)
		2:
			if visual_busy("effects", 0, 0, 0x40858a):
				return 0
			if (cmd_tick() & 0x3f80) > 0x500:
				cmd_advance()
		3:
			f47c4f0(this_lp, amount, 0xffffffff, 0)
			cmd_advance()
		4:
			var busy0 := visual_busy("lp", 0)
			var busy1 := visual_busy("lp", 1)
			if busy0 or busy1:
				return 0
			f44ba00()
			cmd_finish()
	return 0


## Joey FUN_00408670: comando ea, borra el dano de batalla del bando (a57860 o a57850) y apaga
## los dos contadores de LP.
## El bando es el bit 0 de JoeyMem.BATTLE: 0xa57860 - 16 lo lleva a 0xa57850. f47c550 se aplica
## a graphics + 0xe68 y + 0xea8, los contadores de LP de los dos jugadores.
func f408670() -> int:
	m.set_u32(0xa57860 - (m.u32(JoeyMem.BATTLE) & 1) * 16, 0)
	f47c550(m.u32(_JH_GRAPHICS) + 0xe68)
	f47c550(m.u32(_JH_GRAPHICS) + 0xea8)
	cmd_finish()
	return 0


## Joey FUN_004086c0: comando 11, fija el terreno (nibble bajo de a577f4) con a, lo pasa al
## objeto de campo (449740) y espera su efecto (+0x140, vtable+4 = 403080).
## El XOR conserva el byte alto y cambia solo el nibble bajo. El paso 0 avanza y llama a
## f449740(graphics + 0x310, a); despues se espera al efecto de campo de 0x40871d y se termina.
func f4086c0() -> int:
	var a := cmd_a()
	var w := m.u16(0xa577f4)
	m.set_u16(0xa577f4, w ^ (((w & 0xff) ^ (a & 0xff)) & 0xf))
	if cmd_step() == 0:
		cmd_advance()
		f449740(m.u32(_JH_GRAPHICS) + 0x310, a)
		return 0
	if visual_busy("field_effect", 0, 0, 0x40871d): return 0
	cmd_finish()
	return 0

