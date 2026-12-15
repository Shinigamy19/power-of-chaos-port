class_name JoeyPortT
extends JoeyPortS
## Etapa 4, bloque B. Flujo y registros de combate del ejecutable de Joey.
## Fuentes: re/out/joey/funcs/005a1200.c..005a4090.c y 005b7c50.c/005b8210.c.
##
## Las funciones se llaman f<direccion> y las auxiliares propias _jt_*. Estado
## compartido que leen y escriben estas rutinas:
## - BATTLE (a57840, _JT_B, u32): registro del combate. Bit 0 jugador atacante, bit 1
##   defensor; marcas 0x4 (sin monstruo defensor: 5b8210 no compara y da todo el
##   ataque como dano), 0x8 y 0x10 (trabajo ya hecho en 5a1a00 y 5a1e50), 0x20
##   (5b8210 anula el ataque), 0x40 (corta los avisos en 5a2740 y termina 5a22c0) y
##   0x80 (la pone 5a0f00 al repetir); zona de ataque en los bits 8-10 y de defensa en
##   los 11-13. El u16 de +2 es el indice de la carta asociada (5a2d60 lo pasa a
##   4022e0 y 567620).
## - PHASE_STEP (a577fc, _JT_STEP, u16): byte bajo, paso de la maquina de estados;
##   byte alto, se conserva al cambiar de paso.
## - TURN (a577fa, u16): byte bajo jugador del turno, byte alto fase; 5a4090 elige la
##   rutina de la fase en la tabla 5efa68.

## BATTLE y PHASE_STEP (ver la cabecera): registro del combate y contador de pasos.
const _JT_B := 0xa57840
const _JT_STEP := 0xa577fc


## Mitad de value con la formula del binario: (value * 5 + 4) / 10 en division de C
## (trunca hacia cero), recortada a 32 bits; para valores positivos es la mitad hacia
## abajo. 5a1a00 la usa como dano (578460) a partir de los LP (pl + 4).
func f5be070(value: int) -> int:
	return _cdiv(_s32(value * 5 + 4), 10) & 0xffffffff


## Avanza un paso: suma 1 al byte bajo de _JT_STEP.
func _jt_next() -> void:
	m.set_u8(_JT_STEP, m.u8(_JT_STEP) + 1)


## Fija el paso (byte bajo de _JT_STEP) en n.
func _jt_step(n: int) -> void:
	m.set_u8(_JT_STEP, n)


## Fija la fase del turno (byte alto de TURN) en n; es el indice de la tabla 5efa68.
func _jt_turn(n: int) -> void:
	m.set_u8(JoeyMem.TURN + 1, n)


## 1 si el jugador p lo controla la CPU: su bit en el campo de 2 bits de MODE (bits 1-2).
func _jt_ai(p: int) -> bool:
	return ((m.u32(JoeyMem.MODE) >> 1 & 3) >> (p & 31) & 1) != 0


## Zona de ataque: bits 8-10 de BATTLE.
func _jt_atk() -> int:
	return m.u32(_JT_B) >> 8 & 7


## Zona de defensa: bits 11-13 de BATTLE.
func _jt_def() -> int:
	return m.u32(_JT_B) >> 11 & 7


## Jugador defensor: bit 1 de BATTLE.
func _jt_other() -> int:
	return m.u32(_JT_B) >> 1 & 1


## Pareja de combate para los eventos 0x12/0x13: defensa << 24 | defensor << 16 |
## ataque << 8 | atacante.
func _jt_pair() -> int:
	return (_jt_def() << 8 | _jt_other()) << 16 | _jt_atk() << 8 | m.u8(_JT_B) & 1


## Joey 5a1200: emite los comandos 0x32 (1, 0, 0) y 0x53 (0, 0, 0) con el bit 15 del
## opcode si p != 0 (como _jq_op), y devuelve 1.
func f5a1200(p: int) -> int:
	var flag := 0x8000 if p != 0 else 0
	f5b9170(flag | 0x32, 1, 0, 0)
	f5b9170(flag | 0x53, 0, 0, 0)
	return 1


## Joey 5a1240: declaracion de ataque; los pasos estan en el byte bajo de PHASE_STEP.
## Fija el atacante en el bit 0 de BATTLE (XOR con p) y guarda el u16 en work.
## Paso 0: rearma ventanas (5798f0(0, 0)), recalcula la mascara de zonas atacables en
##   pl(p) + 0xe (5a0d60 con a55d64), limpia las marcas 0x4/0x20/0x40, fija la
##   seleccion pendiente (5bdbd0) si p es el jugador local y anuncia 0x56 con esa
##   mascara; pasa al paso 1.
## Paso 1: CPU: 5b1310 decide; sin objetivo vuelve al paso 0 con fase 12, y si hay
##   objetivo copia la zona desde a579a6 (bits 4-6) y termina (1). Humano: 5a0cd0 y
##   481a10 dan la entrada; las entradas 4/5 responden no/si (a558b4 = 0/1) y pasan al
##   paso 10; una accion valida (1/2) muestra 0xdc/0xdd, fija 5bf9a0(3, 2) y pasa al
##   paso 10.
## Paso 10: compara la respuesta con la eleccion valida 0x246 en 0/1: un 2 vuelve al
##   paso 1; una diferencia fuera de -1..1 se descarta; si no, guarda en el bit 15 de
##   a57800 si la respuesta esta por encima (delta 1), pasa a la fase 12 del turno y,
##   con delta 0, retira el vinculo 0x246 (5797c0).
## Cualquier otro paso: limpia 0x8/0x10/0x80 de BATTLE, llama a 413af0 con la zona
##   de ataque y termina (1).
func f5a1240(p: int) -> int:
	m.set_u16(_JT_B, m.u16(_JT_B) ^ ((m.u8(_JT_B) ^ p) & 1))
	var work := m.u16(_JT_B)
	match m.u8(_JT_STEP):
		0:
			f5798f0(0, 0)
			f5a0d60(0xa55d64, p, 0, 0)
			m.set_u16(_JT_B, m.u16(_JT_B) & 0xff9b)
			if p == (m.u32(JoeyMem.MODE) & 1):
				f5bdbd0(p, 0, 0)
			f5b9170(0x56, m.u16(JoeyMem.pl(p) + 0xe), 0, 0)
			_jt_next()
		1:
			if _jt_ai(p):
				if f5b1310(p) == 0:
					_jt_step(0)
					_jt_turn(12)
					return 0
				m.set_u16(_JT_B, (m.u8(0xa579a6) & 0x70) << 4 | m.u16(_JT_B) & 0xf8e7)
				return 1
			if f5a0cd0() != 0:
				return 0
			var input := _s32(f481a10())
			var action := 0
			if input >= 1 and f5709d0(p, 0x246) != 0:
				action = 2
			elif input == 4 or input == 5:
				f44ef40(1)
				m.set_u16(0xa558b4, input - 4)
				_jt_step(10)
				return 0
			if m.u32(0xa54e54) & 0x102:
				action = f5709d0(p, 0x246) + 1
			if action == 0:
				return 0
			f5bf800(0xdc if action == 2 else 0xdd)
			f5bf9a0(3, 2)
			_jt_step(10)
		10:
			var answer := m.u16(0xa558b4)
			if answer == 2:
				_jt_step(1)
				return 0
			var card := f5709d0(p, 0x246)
			var delta := answer - card
			if delta < -1 or delta > 1:
				return 0
			_jt_step(0)
			m.set_u16(0xa57800, (m.u16(0xa57800) | 0x8000) if delta == 1 else (m.u16(0xa57800) & 0x7fff))
			_jt_turn(12)
			if delta == 0:
				f5797c0(p, 0x246, 1)
		_:
			m.set_u32(_JT_B, m.u32(_JT_B) & 0xffffff67)
			f413af0(work >> 8 & 7)
			return 1
	return 0


## Joey 5a1580: resolucion del ataque declarado; empareja atacante y defensor.
## Paso 0: si 56bf20 da 1 (no hay choque posible) marca 0x4 y salta al paso 4.
##   Si la carta no es especial (56c460 == 0) y el rival tiene monstruos vinculados a
##   0x422 (56dcc0), avisa 0x1e y, con una sola copia, fija su zona como defensa
##   (56d740) y salta al paso 4; con varias, paso 2. Si 56bfd0 (ataque directo) da 0,
##   paso 2; si da 1, el humano ve 0xdf y espera en el paso 1 y la CPU marca 0x4 y va
##   al paso 4.
## Paso 1: espera la respuesta (a558b4): 0 avanza al paso 2; distinto de 0 marca 0x4
##   y va al paso 4.
## Paso 2: humano: 413b20 y paso 3. CPU: 5b1320 elige objetivo; sin el vuelve al paso
##   0 con fase 1 anunciando 0x35; si a579a6 tiene el bit 1 marca 0x4 y va al
##   paso 4; si no, copia la zona de defensa de a579a6 (bits 7-9), anuncia 0x33 con
##   ataque, defensa y defensor + 1, y termina (1).
## Paso 3: 5929d0 y sondeo del tablero (5aa440 con 0xf00000, 56bd80, 5aa480); si no
##   hay eleccion valida y se pulsa 0x102, vuelve al paso 0 con fase 1 (avisando 0x35
##   si BATTLE tiene 0x80); con eleccion valida copia la zona de a5504c en la defensa.
## Paso 4: anuncia 0x34 si hay bloqueo (0x4, dejando la defensa en 5) o 0x33 en ataque
##   normal, y termina (1). Otros pasos: 1.
func f5a1580(p: int) -> int:
	m.set_u16(_JT_B, m.u16(_JT_B) ^ (((p + 1) * -2 ^ m.u8(_JT_B)) & 2))
	match m.u8(_JT_STEP):
		0:
			if f56bf20(p, _jt_atk()) != 0:
				m.set_u32(_JT_B, m.u32(_JT_B) | 4)
				_jt_step(4)
				return 0
			if f56c460(p, _jt_atk()) == 0:
				var other := 1 - p
				var n := _s32(f56dcc0(other, 0x422))
				if n > 0:
					f5b9170(_jq_op(other, 0x1e), 0x422, 0, 0)
					if f56dcc0(other, 0x422) == 1:
						var z := 0
						while z < 5 and f56d740(other, z, 0x422) == 0:
							z += 1
						m.set_u16(_JT_B, (z & 7) << 11 | m.u16(_JT_B) & 0xc7ff)
						_jt_step(4)
						return 0
					_jt_step(2)
					return 0
			if f56bfd0(p, _jt_atk()) == 0:
				_jt_step(2)
			elif not _jt_ai(p):
				f5bf800(0xdf)
				f5bf9a0(1, 0)
				_jt_step(1)
			else:
				m.set_u32(_JT_B, m.u32(_JT_B) | 4)
				_jt_step(4)
		1:
			if m.u16(0xa558b4) != 0:
				m.set_u32(_JT_B, m.u32(_JT_B) | 4)
				_jt_step(4)
			else:
				_jt_next()
		2:
			if not _jt_ai(p):
				f413b20()
				_jt_next()
				return 0
			if f5b1320(p, _jt_atk()) == 0:
				f5b9170(_jq_op(p, 0x35), _jt_atk(), 1, 0)
				_jt_step(0)
				_jt_turn(1)
				return 0
			if m.u16(0xa579a6) & 2:
				m.set_u32(_JT_B, m.u32(_JT_B) | 4)
				_jt_step(4)
				return 0
			m.set_u16(_JT_B, (m.u16(0xa579a6) & 0x380) << 4 | m.u16(_JT_B) & 0xc7ff)
			f5b9170(_jq_op(p, 0x33), _jt_atk(), _jt_def(), _jt_other() + 1)
			return 1
		3:
			f5929d0()
			if f5aa440(0xf00000) == 0 or f56bd80(p, _jt_atk(), m.u32(0xa55044), m.u32(0xa5504c)) == 0 or f5aa480() == 0:
				if m.u32(0xa54e54) & 0x102:
					f44ef40(2)
					f5bdbd0(p, 0, _jt_atk())
					_jt_step(0)
					_jt_turn(1)
					if m.u32(_JT_B) & 0x80:
						f5b9170(m.u32(_JT_B) << 15 | 0x35, _jt_atk(), 1, 0)
				return 0
			m.set_u16(_JT_B, (m.u32(0xa5504c) & 7) << 11 | m.u16(_JT_B) & 0xc7ff)
			_jt_next()
		4:
			if m.u32(_JT_B) & 4:
				f5b9170(_jq_op(p, 0x34), _jt_atk(), 1, 0)
				m.set_u32(_JT_B, m.u32(_JT_B) & 0xffffefff | 0x2800)
			else:
				f5b9170(_jq_op(p, 0x33), _jt_atk(), _jt_def(), _jt_other() + 1)
			return 1
		_: return 1
	return 0


## Joey 5a1a00: activa al monstruo atacante y resuelve lo que pida su carta.
## Lee al entrar la entrada (u16) de la zona de ataque de p.
## Paso 0: con 0x8 ya hecho termina (1). Si 56b730 dice que no puede atacar, anuncia
##   0x35, fija la fase 1 y espera. Si no: 5a0e30 (contadores e identidades), marca
##   0x8 y segun el id (4022e0): 0x2e8/0x2f9 piden objetivo (humano: aviso 0xe0 y paso
##   100; CPU: 5aed60 elige y 577b30 lo manda al cementerio, o anuncia 0x35 y vuelve
##   al paso 0), 0x226 aplica 1000 de dano, 0x2d6/0x2d7/0x2d8/0x2fe aplican 500 y
##   0x16e muestra 0x38 + 5bf9a0(7, 0) (humano) o pone a558b4 = 0 (CPU) y pasa al
##   paso 200.
## Paso 100: espera una eleccion del tablero (5aa440 con 0xf000f0), comprueba 56a140
##   y que no sea la propia carta, y manda la elegida (q, a5504c + a55048) al
##   cementerio (577b30); avanza al 101.
## Paso 101: 1 cuando 5a0f00 valida.
## Paso 200: sortea 0 o 1 (5bddb0(2)), avisa 0xe0 con a558b4, el sorteo y la zona, y
##   si el sorteo no coincide con a558b4 aplica medio LP (5be070) de dano; termina (1).
func f5a1a00(p: int) -> int:
	var entry := m.u16(JoeyMem.zone(p, _jt_atk()))
	match m.u8(_JT_STEP):
		0:
			if m.u32(_JT_B) & 8:
				return 1
			if f56b730(p, _jt_atk(), 1) == 0:
				f5b9170(_jq_op(p, 0x35), _jt_atk(), 1, 0)
				_jt_turn(1)
				return 0
			f5a0e30()
			m.set_u32(_JT_B, m.u32(_JT_B) | 8)
			var card := f4022e0(entry & 0xfff) & 0xffff
			if card == 0x2e8 or card == 0x2f9:
				if not _jt_ai(p):
					f5bf800(0xe0)
					_jt_step(100)
					return 0
				var target := _s32(f5aed60(p, (_jt_atk() << 8 | p & 0xff) & 0x7ff, 0))
				if target >= 0:
					f577b30(target & 0xff, target >> 8 & 0xff)
					return 1
				f5b9170(m.u32(_JT_B) << 15 | 0x35, _jt_atk(), 1, 0)
				_jt_step(0)
				_jt_turn(1)
				return 0
			if card == 0x226:
				f578460(p, 1000)
			elif card in [0x2d6, 0x2d7, 0x2d8, 0x2fe]:
				f578460(p, 500)
			elif card == 0x16e:
				if not _jt_ai(p):
					f5bf800(0x38)
					f5bf9a0(7, 0)
				else:
					m.set_u16(0xa558b4, 0)
				_jt_step(200)
				return 0
		100:
			if f5aa440(0xf000f0) != 0:
				var q := m.u32(0xa55044)
				var z := (m.u32(0xa5504c) + m.u32(0xa55048)) & 0xffffffff
				if f56a140(p, q, z) != 0 and (q != p or z != _jt_atk()) and f5aa480() != 0:
					f577b30(q, z)
					_jt_next()
			return 0
		101: return int(f5a0f00() == 0)
		200:
			var result := f5bddb0(2)
			f5b9170(_jq_op(p, 0xe0), m.u16(0xa558b4), result, _jt_atk())
			if result != m.u16(0xa558b4):
				f578460(p, f5be070(m.u16(JoeyMem.pl(p) + 4)))
	return 1


## Joey 5a1f30: prepara el combate y avisa sus eventos.
## Paso 0: 5a0e30 (contadores e identidades de las cartas implicadas).
## Paso 1: si 0x602 esta en juego, 579790 lo anuncia con la identidad de la carta
##   atacante (402460 y JoeyMem.ident).
## Paso 2: recorre las magias/trampas del rival (zonas 5-9) y avisa la carta 1099
##   (0x44b) que cumpla la comprobacion de banderas (flags >> 1 & ~(estado >> 5) &
##   ~(estado >> 1) & 1) y que 56dc10 vea como objetivo: 578390 la revela y 5747e0
##   emite 0x86 con la zona y el tipo 6.
## Paso 3: si 5a0f00 pide repetir, espera. Si no: 5798f0(1, 1) cambia el bit 1 de
##   las reglas (a577ec), abre la cadena de 0x590 (5ba490) para cada copia del
##   rival y anuncia el evento 0x12 con la pareja de combate (598590).
## Otros pasos: 1 cuando 5a0f00 deja de pedir repeticion.
func f5a1f30(p: int) -> int:
	var other := _jt_other()
	match m.u8(_JT_STEP):
		0: f5a0e30()
		1:
			if f5699c0(0x602) != 0:
				f579790(p, f402460(0x602), (JoeyMem.ident(m.u32(JoeyMem.zone(p, _jt_atk()))) & 0xff) << 8 | 3)
		2:
			var q := 1 - p
			for z in range(5, 10):
				var a := JoeyMem.zone(q, z)
				var state := m.u32(a + 0x8c)
				if f4022e0(m.u16(a) & 0xfff) == 1099 and (m.u8(a + 6) >> 1 & ~(state >> 5) & ~(state >> 1) & 1) != 0 and _s32(f56dc10(p, _jt_atk(), q, z)) < 0:
					f578390(q, m.u16(a) & 0xfff, z)
					f5747e0(q, z << 8 | q & 0xff, (_jt_atk() << 8 | p & 0xff) & 0x7ff, 6)
		3:
			if f5a0f00() != 0:
				return 0
			f5798f0(1, 1)
			if f5699a0(other, 0x590) != 0:
				for z in range(5, 10):
					var a := JoeyMem.zone(other, z)
					var entry := m.u32(a)
					var state := m.u32(a + 0x8c)
					if f4022e0(entry & 0xfff) == 0x590 and (m.u8(a + 6) >> 1 & ~(state >> 5) & ~(state >> 1) & 1) != 0:
						f5ba490(((z & 31 | other << 15 | 0x2420) << 16 | entry & 0xfff) & 0xffffffff, JoeyMem.ident(entry), _jt_pair())
			f598590(m.u8(JoeyMem.TURN) & 1, 0x12, _jt_pair())
		_: return int(f5a0f00() == 0)
	_jt_next()
	return 0


## Joey 5a22c0: resolucion del combate; no recibe parametros.
## Lee al entrar el u16 de BATTLE (work), la pareja, y las entradas de las zonas de
## ataque y defensa (attack/defense) antes de modificarlas.
## Paso 0: 5798f0(0, 1) y anuncia 0x35 con la zona de ataque.
## Paso 1: limpia la mitad alta de BATTLE y, si no hay bloqueo (work & 4) ni la
##   defensa esta boca arriba (bandera 2), la voltea (574f70), la anuncia (578430) y
##   guarda su indice (12 bits) en la mitad alta de BATTLE.
## Paso 2: si la carta atacante es 0x540 y no tiene vinculo (56b440), avisa 0x94; si
##   la defensa es 0x4b1 y no tiene vinculo, con la bandera 0x1 de su zona emite 0x86;
##   con 0x40 termina (1).
## Paso 3: si no hay bloqueo y el defensor no es el atacante, y la carta de defensa es
##   0x5f2 (o 0x4db/0x2df/0x492 con BATTLE+2 ocupado), abre su cadena (5ba490);
##   anuncia siempre el evento 0x13 con la pareja.
## Otros pasos: 1.
func f5a22c0() -> int:
	var work := m.u32(_JT_B)
	var pair := _jt_pair()
	var attack := m.u32(JoeyMem.zone(work & 1, _jt_atk()))
	var other := _jt_other()
	var defense := m.u32(JoeyMem.zone(other, _jt_def()))
	match m.u8(_JT_STEP):
		0:
			f5798f0(0, 1)
			f5b9170(m.u32(_JT_B) << 15 | 0x35, _jt_atk(), 1, 0)
		1:
			m.set_u32(_JT_B, m.u32(_JT_B) & 0xffff)
			if (work & 4) == 0 and (m.u8(JoeyMem.zone(other, _jt_def()) + 6) & 2) == 0:
				f574f70(other, _jt_def(), 0, 0)
				f578430(_jt_other(), m.u16(JoeyMem.zone(_jt_other(), _jt_def())) & 0xfff)
				m.set_u32(_JT_B, (m.u16(JoeyMem.zone(_jt_other(), _jt_def())) << 16 | m.u16(_JT_B)) & 0xfffffff)
		2:
			if f56b440(attack & 0xfff, JoeyMem.ident(attack)) == 0 and f4022e0(attack & 0xfff) == 0x540:
				f5b9170(m.u32(_JT_B) << 15 | 0x94, _jt_atk(), 0, 0)
			if (m.u32(_JT_B) & 4) == 0 and f56b440(defense & 0xfff, JoeyMem.ident(m.u32(JoeyMem.zone(_jt_other(), _jt_def())))) == 0 and f4022e0(defense & 0xfff) == 0x4b1:
				if m.u8(JoeyMem.zone(_jt_other(), _jt_def()) + 6) & 1:
					f5747e0(_jt_other(), m.u16(JoeyMem.zone(_jt_other(), _jt_def())) & 0xfff, (_jt_def() << 8 | m.u8(_JT_B) >> 1) & 0x701, 3)
			if m.u32(_JT_B) & 0x40:
				return 1
		3:
			if (m.u32(_JT_B) & 4) == 0 and ((other ^ m.u8(_JT_B)) & 1) != 0:
				var card := f4022e0(m.u16(JoeyMem.zone(other, _jt_def())) & 0xfff) & 0xffff
				if card == 0x5f2 or (card in [0x4db, 0x2df, 0x492] and m.u16(_JT_B + 2) != 0):
					var z := _jt_def()
					var entry := m.u32(JoeyMem.zone(_jt_other(), z))
					f5ba490((((m.u32(_JT_B) & 0xfffe) << 14 | z | 0x2620) << 16 | entry & 0xfff) & 0xffffffff, JoeyMem.ident(entry), pair)
			f598590(m.u8(JoeyMem.TURN) & 1, 0x13, pair)
		_: return 1
	_jt_next()
	return 0


## Empaqueta en 5 bits las banderas de un registro de combate: bit 4 = bit 7 del byte
## en a, bit 3 = bit 6, bit 2 = (u32(a + 12) != 0), bit 1 = bit 4 y bit 0 = bit 5.
func _jt_flags(a: int) -> int:
	var f := m.u8(a)
	return (((((f >> 7) << 1 | f >> 6 & 1) << 1 | int(m.u32(a + 12) != 0)) << 1 | f >> 4 & 1) << 1 | f >> 5 & 1) & 0xff


## Joey 5a2740: fases del combate ya declarado.
## Paso 0: anuncia 0x30 con los indices a57846/a57856; 5b7c50 calcula los registros;
##   si no esta cortado (0x40), anuncia el evento 13 con dos u32 del registro (el +4
##   o +8 de a57854 - p * 16, segun su bandera 0x20, y el ataque a57848 + p * 16).
## Paso 1: 5b8210 resuelve el dano.
## Paso 2: anuncia 0x31 con las cantidades a57850 y a57860 acotadas a 0xffff y las
##   banderas empaquetadas (_jt_flags) de a57854 y a57844.
## Paso 3: si la cabecera del registro de cada lado tiene la bandera 0x10, anuncia
##   0x3c con su zona (el bit 15 del opcode es el jugador).
## Otros pasos: 1.
func f5a2740(p: int) -> int:
	match m.u8(_JT_STEP):
		0:
			f5b9170(m.u32(_JT_B) << 15 | 0x30, m.u16(0xa57846), m.u16(0xa57856), 0)
			f5b7c50(1)
			if (m.u32(_JT_B) & 0x40) == 0:
				var a := 0xa57858 if (m.u8(0xa57854 - p * 16) & 0x20) == 0 else 0xa5785c
				f598590(m.u8(JoeyMem.TURN) & 1, 13, (m.u32(a - p * 16) << 16 | m.u32(0xa57848 + p * 16) & 0xffff) & 0xffffffff)
		1: f5b8210(1)
		2:
			f5b9170(m.u32(_JT_B) << 15 | 0x31, mini(m.u32(0xa57850), 0xffff), mini(m.u32(0xa57860), 0xffff), _jt_flags(0xa57854) << 8 | _jt_flags(0xa57844))
		3:
			var player := m.u32(_JT_B) & 1
			if m.u8(0xa57844 + player * 16) & 0x10:
				f5b9170(m.u32(_JT_B) << 15 | 0x3c, _jt_atk(), 0, 0)
			if m.u8(0xa57854 - player * 16) & 0x10:
				f5b9170((m.u32(_JT_B) & 0xfffe) << 14 | 0x3c, _jt_def(), 1, 0)
			return 1
		_: return 1
	_jt_next()
	return 0


## Joey 5a2990: efectos de cartas de la mano durante el combate.
## a = a57844 + p * 16 y b = a57854 - p * 16 son los dos registros del choque.
## Paso 0: si no hay bloqueo, ((u8(b) >> 6 & 1) ^ other) == 1 - p y b tiene dano
##   pendiente (u32(b + 12) != 0), recorre la mano del rival (0x6d4) buscando 0x39 o
##   0x76d, monta la estructura local de 20 bytes (indice, q | 0x356, identidad * 0x20)
##   y prueba su efecto (57eac0); si aplica pasa al paso 10.
## Paso 1: 579810 suspende los avisos, 578540 reparte el dano pendiente de cada
##   lado entre a y b, y 579890 los reanuda.
## Paso 2: 59d090.
## Paso 10: 5bcf40(other, 0x39).
## Paso 11: si a57822 lo pide, recorre la mano del rival y para su 0x39/0x76d:
##   anuncia 0x72 (5783c0), limpia b + 12, avisa 0xea, la descarta (575a10), 59d040 y
##   vuelve al paso 1.
## Otros pasos: 1.
func f5a2990(p: int) -> int:
	var a := 0xa57844 + p * 16
	var b := 0xa57854 - p * 16
	var other := _jt_other()
	match m.u8(_JT_STEP):
		0:
			if (m.u32(_JT_B) & 0x40) == 0 and (m.u8(b) >> 6 & 1 ^ other) == 1 - p and m.u32(b + 12) != 0:
				var q := (-p - 1) & 1
				for i in range(m.u8(JoeyMem.pl(q) + 8)):
					var entry := m.u32(JoeyMem.pl(q) + 0x6d4 + i * 4)
					if f4022e0(entry & 0xfff) == 0x39 or f4022e0(entry & 0xfff) == 0x76d:
						var local := m.local(20)
						m.set_u16(local, entry & 0xfff)
						m.set_u16(local + 2, q | 0x356)
						m.set_u16(local + 4, JoeyMem.ident(entry) * 0x20)
						if f57eac0(local, 0) != 0:
							_jt_step(10)
							return 0
		1:
			f579810()
			f578540(m.u8(a) >> 6 & 1 ^ p, m.u32(a + 12), b, a)
			f578540(m.u8(b) >> 6 & 1 ^ other, m.u32(b + 12), a, b)
			f579890()
		2: f59d090()
		10: f5bcf40(other, 0x39)
		11:
			if m.u16(0xa57822) != 0:
				for i in range(m.u8(JoeyMem.pl(other) + 8)):
					var entry := m.u32(JoeyMem.pl(other) + 0x6d4 + i * 4)
					var index := entry & 0xfff
					if f4022e0(index) == 0x39 or f4022e0(index) == 0x76d:
						f5783c0(other, 11, index, JoeyMem.ident(entry))
						m.set_u32(b + 12, 0)
						f5b9170(_jq_op(other, 0xea), 0, 0, 0)
						f575a10(other, i)
						f59d040(other)
						break
			_jt_step(1)
			return 0
		_: return 1
	_jt_next()
	return 0


## Joey 5a1e50: disparo unico. Si BATTLE ya tiene 0x10 termina (1); si no lo marca y,
## cuando el monstruo no es especial (56c460), aplica 0x427 (578bb0 con el numero) y
## 0x42a (500 de dano por copia, 578460) avisando 0x1e en cada caso.
func f5a1e50(p: int) -> int:
	var other := _jt_other()
	if m.u32(_JT_B) & 0x10:
		return 1
	m.set_u32(_JT_B, m.u32(_JT_B) | 0x10)
	if f56c460(p, _jt_atk()) == 0:
		var n := _s32(f5699a0(other, 0x427))
		if n > 0:
			f5b9170(_jq_op(other, 0x1e), 0x427, 0, 0)
			f578bb0(p, n, 1)
		n = _s32(f5699c0(0x42a))
		if n > 0:
			f5b9170(_jq_op(p, 0x1e), 0x42a, 1, 0)
			f578460(p, n * 500)
	return 1


## Joey 5a0e30: foto del combate para detectar cambios (la compara 5a0f00): deja en
## a57984 el numero de zonas del rival que el atacante puede batir (56bd80) << 8 |
## zonas de monstruo ocupadas del rival (569d50), y en a57986/a57988 las identidades
## (JoeyMem.ident) de las cartas atacante y defensora.
func f5a0e30() -> int:
	var n := 0
	for z in range(5):
		if f56bd80(m.u32(_JT_B) & 1, _jt_atk(), _jt_other(), z) != 0:
			n += 1
	var count := f569d50(_jt_other())
	m.set_u16(0xa57984, n << 8 | count & 0xff)
	m.set_u16(0xa57986, JoeyMem.ident(m.u32(JoeyMem.zone(m.u32(_JT_B) & 1, _jt_atk()))))
	m.set_u16(0xa57988, JoeyMem.ident(m.u32(JoeyMem.zone(_jt_other(), _jt_def()))))
	return 0


## Cancela el combate: quita 0x4 de BATTLE, vuelve al paso 0 y fija la fase 1; devuelve 1.
func _jt_cancel() -> int:
	m.set_u32(_JT_B, m.u32(_JT_B) & 0xfffffffb)
	m.set_u16(_JT_STEP, m.u16(_JT_STEP) & 0xff00)
	_jt_turn(1)
	return 1


## Repite el combate: vuelve al paso 0, cambia 0x4 por 0x80 en BATTLE, fija la fase 2,
## llama a 413af0 con la zona de ataque (work >> 8 & 7) y marca el bit 0x11 del estado
## de esa zona (579990); devuelve 1.
func _jt_replay() -> int:
	var work := m.u32(_JT_B)
	m.set_u16(_JT_STEP, m.u16(_JT_STEP) & 0xff00)
	m.set_u32(_JT_B, work & 0xfffffffb | 0x80)
	_jt_turn(2)
	f413af0(work >> 8 & 7)
	f579990(m.u32(_JT_B) & 1, _jt_atk(), 0x11, 1)
	return 1


## Joey 5a0f00: valida el combate preparado; 0 si nada cambio y 1 si hay que cancelar
## o repetir.
## - Cancela (_jt_cancel) si la identidad del atacante no es la de la foto (a57986) o
##   si ya no puede atacar (56b730; antes anuncia 0x35).
## - Con bloqueo (0x4), repite (_jt_replay) si al rival le quedan monstruos y el
##   atacante ya no puede atacar (56bf20 y 56bfd0). Sin bloqueo, repite si la defensa
##   esta vacia o su identidad no es a57988, o si la defensa no tiene el vinculo 0x422
##   (56d740) y otra zona si.
## - Si los contadores (ataques posibles y monstruos) coinciden con la foto, 0.
func f5a0f00() -> int:
	var p := m.u32(_JT_B) & 1
	if m.u32(0xa57984) >> 16 != JoeyMem.ident(m.u32(JoeyMem.zone(p, _jt_atk()))):
		return _jt_cancel()
	if f56b730(p, _jt_atk(), 0) == 0:
		f5b9170(m.u32(_JT_B) << 15 | 0x35, _jt_atk(), 1, 0)
		return _jt_cancel()
	var n := 0
	for z in range(5):
		if f56bd80(p, _jt_atk(), _jt_other(), z) != 0:
			n += 1
	var count := f569d50(_jt_other())
	var old := m.u32(0xa57984)
	if (m.u32(_JT_B) & 4) == 0:
		var other := _jt_other()
		var target := _jt_def()
		var entry := m.u32(JoeyMem.zone(other, target))
		if (entry & 0xfff) == 0 or m.u16(0xa57988) != JoeyMem.ident(entry):
			return _jt_replay()
		if f56d740(other, target, 0x422) == 0:
			for z in range(5):
				if z != _jt_def() and (m.u32(JoeyMem.zone(_jt_other(), z)) & 0xfff) != 0 and f56d740(_jt_other(), z, 0x422) != 0:
					return _jt_replay()
	elif _s32(f569d50(_jt_other())) > 0 and f56bf20(m.u32(_JT_B) & 1, _jt_atk()) == 0 and f56bfd0(m.u32(_JT_B) & 1, _jt_atk()) == 0:
		return _jt_replay()
	if n == (old >> 8 & 0xff) and count == (old & 0xff):
		return 0
	return _jt_replay()


## Joey 5a2d60: efectos al resolver el choque entre las cartas de los registros
## a = a57844 + p * 16 y b = a57854 - p * 16 (rival).
## Si la atacante no tiene un vinculo que la cubra (56b440): 0x18e/0x188 avisan 0x97
## con la zona de defensa, 0xff abren cadena con la entrada empaquetada y 0x5f3 (con
## 0x10 en la defensa y zona ocupada) revela y emite 0x86.
## Si la defensa esta cubierta, termina (1). Para la defensa: 0x261 (tipo efectivo del
## atacante != 2) y 0x189 (!= 7) avisan, 0xff/0x419 abren cadena, 0x5f3 (con 0x10 en
## la atacante y zona ocupada) repite con ella. Si BATTLE+2 tiene una carta de la
## lista de 567620, prueba 57ee80 y abre su cadena con 0xad.
func f5a2d60(p: int) -> int:
	if m.u32(_JT_B) & 4:
		return 1
	var a := 0xa57844 + p * 16
	var b := 0xa57854 - p * 16
	var other := _jt_other()
	if f56b440(m.u16(a + 2), m.u16(a) >> 8) == 0:
		var card := f4022e0(m.u16(a + 2)) & 0xffff
		if card == 0x18e or card == 0x188:
			f578390(p, m.u16(a + 2), _jt_atk())
			f5b9170(_jq_op(other, 0x97), _jt_def(), 5, 0)
		elif card == 0xff:
			f5ba490((((m.u32(_JT_B) & 0x700 | p << 23 | 0x282000) << 8) | m.u16(a + 2)) & 0xffffffff, m.u8(a + 1), 0)
		elif card == 0x5f3 and (m.u16(b) & 0x10) != 0 and (m.u32(JoeyMem.zone(p, _jt_atk())) & 0xfff) != 0:
			f578390(p, m.u16(a + 2), _jt_atk())
			f5747e0(p, f402460(0x5f3), (_jt_atk() << 8 | p & 0xff) & 0x7ff, 11)
	if f56b440(m.u16(b + 2), m.u16(b) >> 8) != 0:
		return 1
	var packed := (((m.u32(_JT_B) & 0x3800 | other << 26 | 0x1410000) << 5) | m.u16(b + 2)) & 0xffffffff
	var card := f4022e0(m.u16(b + 2)) & 0xffff
	if card == 0x261:
		if (f56f6d0(p, _jt_atk()) & 0xffff) != 2:
			f578390(other, m.u16(b + 2), _jt_def())
			f5747e0(m.u32(_JT_B) & 1, m.u16(b + 2), m.u32(_JT_B) & 0x701, 0x23)
	elif card == 0xff or card == 0x419:
		f5ba490(packed, m.u8(b + 1), 0)
	elif card == 0x189:
		if (f56f6d0(p, _jt_atk()) & 0xffff) != 7:
			f578390(other, m.u16(b + 2), _jt_def())
			f5b9170(_jq_op(p, 0x97), _jt_atk(), 3, 0)
	elif card == 0x5f3 and (m.u8(a) & 0x10) != 0 and (m.u32(JoeyMem.zone(other, _jt_def())) & 0xfff) != 0:
		f578390(other, m.u16(b + 2), _jt_def())
		f5747e0(other, f402460(0x5f3), (_jt_def() << 8 | other) & 0x7ff, 11)
	if m.u16(_JT_B + 2) != 0 and f567620(m.u16(_JT_B + 2), 1) != 0:
		var ident := m.u8(b + 1)
		var arg := ((m.u8(b) & 0x2e | other) << 8 | ident | 0x4000 | p & 0xc000) & 0xffff
		if f57ee80(packed, ident, arg) != 0:
			f5b9170(_jq_op(other, 0xad), f4022e0(m.u16(_JT_B + 2)), 1, 0)
			f5ba490(packed, m.u8(b + 1), arg)
	return 1


## Joey 5a3a10: si la defensa tiene el vinculo 0x4b1 lo quita (574900) y, con la
## bandera 0x1 de su zona, la revela (578390) y llama a 575190. Despues rearma
## ventanas (5798f0(0, 0)), limpia el paso y fija la fase 1; devuelve 0.
func f5a3a10(p: int) -> int:
	var other := _jt_other()
	if f56db30(other, _jt_def(), 0x4b1) != 0:
		f574900(other, _jt_def(), 0x4b1, 0)
		if m.u8(JoeyMem.zone(other, _jt_def()) + 6) & 1:
			f578390(other, m.u16(0xa57856 - p * 16), _jt_def())
			f575190(other, _jt_def(), 0, 0, 0)
	f5798f0(0, 0)
	m.set_u16(_JT_STEP, m.u16(_JT_STEP) & 0xff00)
	_jt_turn(1)
	return 0


## Joey 5a4010: quita de ambos lados los vinculos hacia las magias/trampas 0x590
## (574b50) y marca el bit 0x12 de las banderas de p (579930); devuelve 1.
func f5a4010(p: int) -> int:
	for q in range(2):
		for z in range(5, 10):
			if f4022e0(m.u16(JoeyMem.zone(q, z)) & 0xfff) == 0x590:
				f574b50(q, z)
	f579930(p, 0x12, 1)
	return 1


## Joey 5a4090: despacha la fase del turno. La tabla 5efa68 se indexa con el byte alto
## de TURN y da la direccion de la rutina (0 termina, 1). Las rutinas reciben p salvo
## 5a22c0; si devuelven distinto de 0 se limpia el paso y se suma 0x100 a la fase del
## turno conservando su byte bajo.
func f5a4090(p: int) -> int:
	var target := m.u32(0x5efa68 + (m.u16(JoeyMem.TURN) >> 8) * 4)
	if target == 0:
		return 1
	# 5a22c0 no lee el argumento sobrante que la tabla cdecl le pasa por pila.
	var result := f5a22c0() if target == 0x5a22c0 else int(callv("f%06x" % target, [p]))
	if result != 0:
		m.set_u16(_JT_STEP, m.u16(_JT_STEP) & 0xff00)
		# Suma 0x100 a la fase (byte alto) y conserva el jugador del byte bajo.
		m.set_u16(JoeyMem.TURN, ((m.u16(JoeyMem.TURN) & 0xff00) + 0x100) ^ m.u16(JoeyMem.TURN) & 0xff)
	return 0


## Joey 5a3af0: limpieza y preparacion antes de la batalla, por fases (byte bajo del
## paso).
## 0: anuncia 0x16.
## 1: por jugadores en orden de turno y zonas de monstruo 0-4: los 0x540 que 569790
##    acepta (boca arriba, sin los bits 1/5 del estado ni bloqueo) y sin las banderas
##    0x201 se revelan, se descartan (575190), se desvinculan (574900) y se emite 0x86
##    (5747e0 con 0x2c).
## 2: los 0x49e se avisan (578400) y se destruyen (577840).
## 3: los 0x52f boca arriba cuya referencia apunta a una carta en el cementerio
##    (f5687d0: ubicacion 0xe) y con hueco de magia/trampa libre (56a400) se anuncian,
##    se mueven (576110 emite 0x90 y 5749b0 modo 4) y se desvinculan (574900); sale
##    con 0.
## 4: con vinculo 0x53c se intenta abrir su cadena (5ba490); si no se abre se retira
##    (5797c0); en ambos casos sale sin avanzar.
## 5: quita los vinculos 0x3de de las zonas de monstruo ocupadas (574900).
## 6: junta en una mascara los bits ((q << 4) + z) de las zonas ocupadas con 0x3b1 y
##    las destruye (5777f0) por el lado 1 - p.
## Otros: retira 0x602 y, si hay 0x246, tambien, limpia la fase de TURN y vuelve al
##    paso 0; si no, termina (1).
func f5a3af0(p: int) -> int:
	var phase := m.u8(_JT_STEP)
	match phase:
		0: f598590(m.u8(JoeyMem.TURN) & 1, 0x16, 0)
		1:
			for order in range(2):
				var q := (m.u8(JoeyMem.TURN) & 1) ^ order
				for z in range(5):
					var a := JoeyMem.zone(q, z)
					var entry := m.u16(a)
					if f569790(q, z, 0x540) != 0 and (m.u16(a + 6) & 0x201) == 0:
						f578390(q, entry & 0xfff, z)
						f575190(q, z, 0, 0, 0)
						f574900(q, z, 0x540, 1)
						f5747e0(q, entry & 0xfff, z << 8 | q & 0xff, 0x2c)
		2:
			for order in range(2):
				var q := (m.u8(JoeyMem.TURN) & 1) ^ order
				for z in range(5):
					if f56db30(q, z, 0x49e) != 0:
						f578400(q, f402460(0x49e))
						f577840(q, z, 1, f402460(0x49e) & 0xffff)
		3:
			for q in range(2):
				for z in range(5):
					var a := JoeyMem.zone(q, z)
					var entry := m.u16(a)
					if f4022e0(entry & 0xfff) == 0x52f and (m.u8(a + 6) & 2) != 0:
						var link := _s32(f56da10(q, z, 0x52f))
						if link >= 0:
							var ref := m.u16(a + 0x4c + link * 2)
							var ident := ref >> 8
							var owner := ref >> 4 & 15
							var free := _s32(f56a400(owner))
							var card := f5687d0(ident)
							if free >= 0 and (card >> 8 & 0xff) == 14:
								f578390(q, entry & 0xfff, z)
								f576110(card & 0xff, 14, ident, owner, free, 1, 0)
								f5749b0(owner, (free & 0xff) << 8 | owner & 0xff, z << 8 | q, 4)
								f574900(q, z, 0x52f, 0)
								return 0
		4:
			for q in range(2):
				if f5709d0(q, 0x53c) != 0:
					var card := f402460(0x53c)
					if f5ba490(card & 0xffff | q << 31 | 0x5f0000, 0, 0) != 0:
						return 0
					f5797c0(q, 0x53c, 0)
					return 0
		5:
			for order in range(2):
				var q := (m.u8(JoeyMem.TURN) & 1) ^ order
				for z in range(5):
					if m.u32(JoeyMem.zone(q, z)) & 0xfff:
						f574900(q, z, 0x3de, 1)
		6:
			var mask := 0
			for order in range(2):
				var q := (m.u8(JoeyMem.TURN) & 1) ^ order
				for z in range(5):
					if (m.u32(JoeyMem.zone(q, z)) & 0xfff) != 0 and f56db30(q, z, 0x3b1) != 0:
						mask |= 1 << ((q << 4) + z & 31)
			f5777f0(1 - p, 0, mask)
		_:
			f5797c0(p, 0x602, 1)
			if f5709d0(p, 0x246) != 0:
				f5797c0(p, 0x246, 1)
				m.set_u16(JoeyMem.TURN, m.u16(JoeyMem.TURN) & 0xff)
				_jt_step(0)
				return 0
			return 1
	_jt_next()
	return 0


## Joey 5a31a0: resuelve las cartas destruidas en el combate.
## a = a57844 + p * 16 y b = a57854 - p * 16. La cabecera fa/fb de cada registro lleva
## el jugador en el bit 0, la zona en los bits 1-3, una bandera en el bit 4 y la
## identidad en los bits 8-15 (por eso la zona es fa >> 1 & 7). src/dst son la zona o
## las cartas separadas a57864/a578f4 cuando la cabecera lleva 0x10; dead_a/dead_b
## marcan carta destruida y valid_a/valid_b que la identidad guardada coincide con la
## de la zona.
## Paso 0: efectos de las muertas: se mira la otra carta y, si es valida, 0x4e6-0x4e8
##   se revelan y emiten 0x86 (tipo 11), 0x2f9 emite 0x86 (tipo 3), 0x52f (con la
##   atacante monstruo) emite 0x86 (tipo 11) y 0x53c se anuncia (579790).
## Paso 1: suspende avisos (579810), avisa el efecto al cementerio de cada muerta
##   (577cf0 con tipo 15 si es 0x780-0x783 o hay 0x453, 14 si no), quita los vinculados
##   a 0x2da (574eb0), aplica 0x5ff y 0x199 (578400/577840/578390) y reanuda (579890).
## Otros pasos: 1.
func f5a31a0(p: int) -> int:
	var a := 0xa57844 + p * 16
	var b := 0xa57854 - p * 16
	var fa := m.u16(a)
	var fb := m.u16(b)
	var other := _jt_other()
	var za := fa >> 1 & 7
	var zb := fb >> 1 & 7
	var src := JoeyMem.zone(p, za) if (fa & 0x10) == 0 else 0xa57864
	var dst := JoeyMem.zone(other, zb) if (fb & 0x10) == 0 else 0xa578f4
	var dead_a := (fa & 0x10) != 0 and (m.u32(0xa57864) & 0xfff) != 0
	var dead_b := (fb & 0x10) != 0 and (m.u32(0xa578f4) & 0xfff) != 0
	var valid_a := JoeyMem.ident(m.u32(JoeyMem.zone(p, za))) == fa >> 8
	var valid_b := JoeyMem.ident(m.u32(JoeyMem.zone(other, zb))) == fb >> 8
	if m.u32(_JT_B) & 4:
		return 1
	match m.u8(_JT_STEP):
		0:
			if dead_a:
				if f56b440(m.u16(a + 2), fa >> 8) == 0:
					var card := f4022e0(m.u16(a + 2)) & 0xffff
					if card > 0x4e5 and card < 0x4e9 and valid_b:
						f578390(p, m.u16(a + 2), _jt_atk())
						f5747e0(p, m.u16(a + 2), (_jt_def() << 8 | other) & 0x7ff, 11)
				if f56b440(m.u16(b + 2), m.u16(b) >> 8) == 0:
					var card := f4022e0(m.u16(b + 2)) & 0xffff
					if card == 0x2f9 and valid_b:
						f5747e0(other, m.u16(b + 2), (_jt_def() << 8 | other) & 0x7ff, 3)
					elif card == 0x52f and valid_b and f402690(m.u16(a + 2)) != 0:
						f5747e0(other, f402460(0x52f), (_jt_def() << 8 | other) & 0x7ff, m.u8(a + 1) << 8 | (other << 4) | 11)
					elif card == 0x53c:
						f579790(other, f402460(0x53c), (JoeyMem.ident(m.u32(src)) & 0xff) << 8 | 3)
			if dead_b:
				if f56b440(m.u16(b + 2), m.u16(b) >> 8) == 0:
					var card := f4022e0(m.u16(b + 2)) & 0xffff
					if card > 0x4e5 and card < 0x4e9 and valid_a:
						f578390(other, m.u16(b + 2), _jt_def())
						f5747e0(other, m.u16(b + 2), (_jt_atk() << 8 | p & 0xff) & 0x7ff, 11)
				if f56b440(m.u16(a + 2), m.u16(a) >> 8) == 0:
					var card := f4022e0(m.u16(a + 2)) & 0xffff
					if card == 0x2f9 and valid_a:
						f5747e0(p, m.u16(a + 2), (_jt_atk() << 8 | p & 0xff) & 0x7ff, 3)
					elif card == 0x52f and valid_a and f402690(m.u16(b + 2)) != 0:
						var arg := m.u8(b + 1) << 8 | (p << 4) | 11
						f5747e0(p, f402460(0x52f), (_jt_atk() << 8 | p & 0xff) & 0x7ff, arg)
					elif card == 0x53c:
						f579790(p, f402460(0x53c), (JoeyMem.ident(m.u32(dst)) & 0xff) << 8 | 3)
		1:
			f579810()
			fa = m.u16(a)
			if fa & 0x10:
				var card := f4022e0(m.u16(a + 2)) & 0xffff
				var kind := 15 if (card >= 0x780 and card <= 0x783) or _s32(f5699c0(0x453)) > 0 else 14
				f577cf0(p & 1, fa >> 1 & 7, src, int(p != other), (kind << 18 | (other << 9 | fa & 0x2e | p & 1 | 0x1c0) << 8 | fa >> 8) & 0xffffffff)
			fb = m.u16(b)
			if fb & 0x10:
				var card := f4022e0(m.u16(b + 2)) & 0xffff
				var kind := 15 if (card >= 0x780 and card <= 0x783) or _s32(f5699c0(0x453)) > 0 else 14
				f577cf0(other, fb >> 1 & 7, dst, int(p != other), (kind << 18 | (fb & 0x2e | (p & 1) << 9 | other | 0x1c0) << 8 | fb >> 8) & 0xffffffff)
			if f56db30(p, _jt_atk(), 0x2da) != 0 and (f56d560(p, _jt_atk()) & 0xffff) != 0xffff:
				f574eb0(p, _jt_atk())
			if f56db30(other, _jt_def(), 0x2da) != 0 and (f56d560(other, _jt_def()) & 0xffff) != 0xffff:
				f574eb0(other, _jt_def())
			if f56db30(other, _jt_def(), 0x5ff) != 0 and valid_a:
				f578400(other, f402460(0x5ff))
				f577840(p, _jt_atk(), 1, f402460(0x5ff) & 0xffff)
			if f56db30(other, _jt_def(), 0x199) != 0 and valid_b:
				f578390(p, m.u16(a + 2), _jt_atk())
				f577840(other, _jt_def(), 1, m.u16(a + 2))
			f579890()
		_: return 1
	_jt_next()
	return 0


## Aplica 5be050 (redondeo (x * 5 + 5) / 10) n veces, con n tratado como s32, y
## devuelve el resultado como s32.
func _jt_half_n(value: int, n: int) -> int:
	while _s32(n) > 0:
		value = f5be050(value)
		n -= 1
	return _s32(value)


## Joey 5b7c50: calcula los dos registros de combate (a57844 + q * 16) antes de
## resolver el choque.
## Para las ranuras q = 0 y 1 (el jugador q, con la zona de ataque si q es el
## atacante y la de defensa si no) guarda en el registro la cabecera (jugador |
## zona << 1 | bandera << 4 | identidad << 8), el indice de la carta, limpia +4/+8/+12
## y copia las estadisticas efectivas de 56dd30 en un bloque local de 24 bytes (dos de
## 12: s32 ATK, s32 DEF y otro valor, indexados por jugador).
## Despues aplica los modificadores de las cartas reveladas: 0x1dd (atributo de la
## defensa 6) y 0x4e5 (tipo efectivo del rival 15) suman o restan mitades de 1000/2000
## (el signo lo da el bit 0x100000 de a577ec y el numero de mitades es el de vinculos
## 0x44b que cuenta 56d740); 0x11f (atributo del atacante 1) divide a la mitad la
## defensa del defensor (5be050) y 0x4e5 de la defensa suma mitades de 2000 a su
## ataque y a su defensa. Luego suma al ataque del atacante equipos 0x291 (56d790) *
## mitad del ataque del defensor.
## Con announce != 0 revela (578390) cada 0x291 de tipo 1 vinculado al atacante.
## Termina dejando en a57848/a5784c el ataque y la defensa de cada registro
## recortados a >= 0.
func f5b7c50(announce: int) -> int:
	var attacker := m.u32(_JT_B) & 1
	var defender := _jt_other()
	var stats := m.local(24)
	for q in range(2):
		var p := attacker if q == attacker else defender
		var z := _jt_atk() if q == attacker else _jt_def()
		var a := 0xa57844 + q * 16
		var zone := JoeyMem.zone(p, z)
		var entry := m.u32(zone)
		m.set_u16(a, (((m.u8(zone + 6) & 1) << 4 | z) << 1 | p) ^ JoeyMem.ident(entry) * 0x100) # Cabecera: jugador | zona << 1 | bandera << 4 | identidad << 8.
		m.set_u16(a + 2, m.u16(zone) & 0xfff)
		m.set_u32(a + 4, 0)
		m.set_u32(a + 8, 0)
		m.set_u32(a + 12, 0)
		f56dd30(p, z, stats + q * 12)
	var a := 0xa57844 + attacker * 16
	var b := 0xa57854 - attacker * 16
	if m.u32(_JT_B) & 4:
		m.set_u16(b + 2, 0)
		m.set_u32(b + 4, 0)
		m.set_u32(b + 8, 0)
	else:
		if f56b440(m.u16(a + 2), m.u16(a) >> 8) == 0:
			var halves := f56d740(attacker, _jt_atk(), 1099)
			var card := f4022e0(m.u16(a + 2)) & 0xffff
			if card == 0x1dd and (f56f9e0(defender, _jt_def()) & 0xffff) == 6:
				var value := _jt_half_n(-1000 if m.u32(0xa577ec) & 0x100000 else 1000, halves)
				m.set_u32(stats + attacker * 12 + 4, m.u32(stats + attacker * 12 + 4) + value)
				if announce != 0:
					f578390(attacker, m.u16(a + 2), _jt_atk())
			elif card == 0x4e5 and (f56f6d0(defender, _jt_def()) & 0xffff) == 15:
				var value := _jt_half_n(-2000 if m.u32(0xa577ec) & 0x100000 else 2000, halves)
				m.set_u32(stats + attacker * 12 + 4, m.u32(stats + attacker * 12 + 4) + value)
				m.set_u32(stats + attacker * 12 + 8, m.u32(stats + attacker * 12 + 8) + value)
				if announce != 0:
					f578390(attacker, m.u16(a + 2), _jt_atk())
		if f56b440(m.u16(b + 2), m.u16(b) >> 8) == 0:
			var halves := f56d740(defender, _jt_def(), 1099)
			var card := f4022e0(m.u16(b + 2)) & 0xffff
			if card == 0x11f and (f56f9e0(attacker, _jt_atk()) & 0xffff) == 1:
				m.set_u32(stats + defender * 12 + 8, f5be050(m.u32(stats + defender * 12 + 8)))
				if announce != 0:
					f578390(defender, m.u16(b + 2), _jt_def())
			elif card == 0x4e5 and (f56f6d0(attacker, _jt_atk()) & 0xffff) == 15:
				var value := _jt_half_n(-2000 if m.u32(0xa577ec) & 0x100000 else 2000, halves)
				m.set_u32(stats + defender * 12 + 4, m.u32(stats + defender * 12 + 4) + value)
				m.set_u32(stats + defender * 12 + 8, m.u32(stats + defender * 12 + 8) + value)
				if announce != 0:
					f578390(defender, m.u16(b + 2), _jt_def())
		var halves := f56d740(attacker, _jt_atk(), 1099)
		var equips := f56d790(attacker, _jt_atk(), 0x291)
		var value := _jt_half_n((equips * f5be050(m.u32(stats + defender * 12 + 4))) & 0xffffffff, halves)
		m.set_u32(stats + attacker * 12 + 4, m.u32(stats + attacker * 12 + 4) + value)
		if announce != 0:
			var i := 0
			while i < m.u16(JoeyMem.zone(attacker, _jt_atk()) + 10):
				var zone := JoeyMem.zone(attacker, _jt_atk())
				var ref := m.u16(zone + 12 + i * 2)
				if (m.u16(zone + 0x4c + i * 2) & 15) == 1 and f569790(ref & 0xff, ref >> 8, 0x291) != 0:
					f578390(ref & 0xff, m.u16(JoeyMem.zone(ref & 0xff, ref >> 8)) & 0xfff, ref >> 8)
				i += 1
	for q in range(2):
		m.set_u32(0xa57848 + q * 16, maxi(_s32(m.u32(stats + q * 12 + 4)), 0))
		m.set_u32(0xa5784c + q * 16, maxi(_s32(m.u32(stats + q * 12 + 8)), 0))
	return 0


## Efectos de supervivencia de una carta del choque (a es su registro, p su jugador,
## z su zona, opponent el rival, opposite_record el registro contrario):
## - 0x4cf se salva (quita 0x10, y el dano si no hay banderas 0xc0) si es su turno
##   ((u8(TURN) & 1) == p y (u8(TURN) & 14) == 6) y, al atacar con announce, se
##   revela (578390) y se emite 0x86 (5747e0) con 12.
## - 0x199, solo al atacar, si el atributo del rival (56f9e0) es 2: emite 0x86 (con
##   announce).
## - 0x4e3 se salva si el registro contrario supera 0x76b en +4.
## - 0x2da/0x536 se salvan si estan marcadas (0x10) y no tienen vinculo 0xffff
##   (56d560), emitiendo 0x86 (con announce).
func _jt_survive(a: int, p: int, z: int, opponent: int, opposite_record: int, announce: int, attacking: bool) -> void:
	var card := f4022e0(m.u16(a + 2)) & 0xffff
	if card == 0x4cf:
		if (m.u8(JoeyMem.TURN) & 1) == p and (m.u8(JoeyMem.TURN) & 14) == 6:
			m.set_u16(a, m.u16(a) & 0xffef)
			if (m.u8(a) & 0xc0) == 0:
				m.set_u32(a + 12, 0)
			if attacking and announce != 0:
				f578390(p, m.u16(a + 2), _jt_atk())
				f5747e0(p, m.u16(a + 2), (_jt_def() << 8 | opponent) & 0x7ff, 12)
	elif attacking and card == 0x199:
		if (f56f9e0(opponent, _jt_def()) & 0xffff) == 2 and announce != 0:
			f5747e0(opponent, m.u16(a + 2), _jt_def() << 8 | opponent, 3)
	elif card == 0x4e3:
		if m.u32(opposite_record + 4) > 0x76b:
			m.set_u16(a, m.u16(a) & 0xffef)
	elif card == 0x2da or card == 0x536:
		if (m.u16(a) & 0x10) != 0 and (f56d560(p, z) & 0xffff) != 0xffff:
			m.set_u16(a, m.u16(a) & 0xffef)
			if announce != 0:
				f5747e0(p, f402460(0x2da), (z << 8 | p) & 0x7ff, 3)


## Joey 5b8210: resuelve el dano del choque entre el registro a (atacante) y el b
## (defensor) que calculo 5b7c50.
## attack = ATK de a; defense = ATK o DEF de b (si la defensa esta en modo defensa,
## bit 0x20 de b). Si son iguales y se ataca, marca 0x10 en ambos (se destruyen). Si
## la defensa es menor, el dano (diferencia) va a b + 12 o, en modo defensa, se
## reparte segun los efectos 0x53d/0x521/0x604. Si la defensa es mayor, el dano va a
## a + 12. Con bloqueo (0x4) todo el ataque va a b + 12.
## Acota los danos a 0xffff, los anula por la bandera 0x400000 del jugador y por
## 0x58f (si 56b220(0x14d)), aplica los efectos de supervivencia (_jt_survive) de
## cada carta no cubierta y, con announce, avisa 0x49e. Devuelve 0.
func f5b8210(announce: int) -> int:
	var attacker := m.u32(_JT_B) & 1
	var defender := _jt_other()
	var a := 0xa57844 + attacker * 16
	var b := 0xa57854 - attacker * 16
	var blocked_a := f56b440(m.u16(a + 2), m.u16(a) >> 8)
	var blocked_b := 0
	if (m.u32(_JT_B) & 4) == 0:
		blocked_b = f56b440(m.u16(b + 2), m.u16(b) >> 8)
	if m.u32(_JT_B) & 0x20:
		m.set_u32(a + 4, 0)
	for record in [0xa57844, 0xa57854]:
		m.set_u16(record, m.u16(record) & 0xff2f)
		m.set_u32(record + 12, 0)
	var attack := _s32(m.u32(a + 4))
	if (m.u32(_JT_B) & 4) == 0:
		var in_defense := (m.u16(b) & 0x20) != 0
		var defense := _s32(m.u32(b + 8 if in_defense else b + 4))
		if attack == defense:
			if not in_defense and attack > 0:
				m.set_u16(a, m.u16(a) | 0x10)
				m.set_u16(b, m.u16(b) | 0x10)
		elif defense < attack:
			var damage := attack - defense
			if not in_defense:
				m.set_u8(b, m.u8(b) | 0x10)
				m.set_u32(b + 12, damage)
			else:
				if (blocked_a == 0 and f4022e0(m.u16(a + 2)) == 0x53d) or f56d8d0(attacker, _jt_atk(), 0x521, attacker) != 0 or f56d8d0(attacker, _jt_atk(), 0x604, attacker) != 0:
					m.set_u32(b + 12, damage)
					m.set_u16(b, int(attacker == defender) << 6 | m.u16(b) & 0xffbf)
				if f56d8d0(attacker, _jt_atk(), 0x521, 1 - attacker) != 0 or f56d8d0(attacker, _jt_atk(), 0x604, 1 - attacker) != 0:
					m.set_u8(a, m.u8(a) | 0x80)
					m.set_u32(a + 12, damage)
				m.set_u8(b, m.u8(b) | 0x10)
		else:
			m.set_u32(a + 12, defense - attack)
			if not in_defense:
				m.set_u16(a, m.u16(a) | 0x10)
	else:
		m.set_u32(b + 12, attack)
	m.set_u32(a + 12, mini(m.u32(a + 12), 0xffff))
	m.set_u32(b + 12, mini(m.u32(b + 12), 0xffff))
	if attacker != defender:
		if m.u32(0xa56430 + defender * 0xd44) & 0x400000:
			m.set_u16(b, m.u16(b) & 0xffef)
			m.set_u32(b + 12, 0)
		if m.u32(0xa56430 + attacker * 0xd44) & 0x400000:
			m.set_u16(a, m.u16(a) & 0xffef)
			m.set_u32(a + 12, 0)
	if f56b220(0x14d) != 0:
		if m.u32(b + 12) != 0 and _s32(f5699a0(m.u8(b) >> 6 & 1 ^ defender, 0x58f)) > 0:
			m.set_u32(b + 12, 0)
		if m.u32(a + 12) != 0 and _s32(f5699a0(m.u8(a) >> 6 & 1 ^ attacker, 0x58f)) > 0:
			m.set_u32(a + 12, 0)
	if m.u32(_JT_B) & 4:
		return 0
	if blocked_a == 0:
		_jt_survive(a, attacker, _jt_atk(), defender, b, announce, true)
	if blocked_b == 0:
		_jt_survive(b, defender, _jt_def(), attacker, a, announce, false)
	if announce != 0:
		if f56d790(attacker, _jt_atk(), 0x49e) != 0 and (f56f6d0(defender, _jt_def()) & 0xffff) == 1:
			f5747e0(defender, f402460(0x49e), (_jt_def() << 8 | defender) & 0x7ff, 3)
		if f56d790(defender, _jt_def(), 0x49e) != 0 and (f56f6d0(attacker, _jt_atk()) & 0xffff) == 1:
			f5747e0(attacker, f402460(0x49e), (_jt_atk() << 8 | attacker) & 0x7ff, 3)
	return 0
