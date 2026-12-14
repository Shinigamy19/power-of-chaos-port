class_name DuelPortH
extends DuelPortG
## Rutinas de efectos del original Yugi, lote H.
## Cada función `fXXXXXX` corresponde a una rutina del binario original
## (FUN_00XXXXXX) que decide si un efecto puede activarse o cómo se resuelve.
## Los descriptores `e` son estructuras de memoria del juego: en +2 llevan el
## jugador (bit 0), la zona (bits 4-9) y el motivo (bits 10-15); otros
## desplazamientos (+4, +6, +7, +8...) guardan banderas y coordenadas.

## Dirección de memoria de una zona: `loc` codifica el jugador en el bit 0 y
## la zona en los bits 8+; base 0xa1195c, 0xd54 por jugador y 0x94 por zona.
func _h_zone(loc: int) -> int:
	return 0xa1195c + (loc & 1) * 0xd54 + (loc >> 8) * 0x94

## FUN_00551050: objetivo válido para una magia boca arriba.
## Acepta las zonas 5 a 10 (magia/trampa), con carta (bits 0-11 de +0),
## boca arriba (bit 1 de +6) y de tipo magia (22). `loc` = (zona << 8) |
## jugador.
func f551050(_effect: int, loc: int) -> int:
	var z := loc >> 8
	var a := _h_zone(loc)
	return int(z > 4 and z < 11 and (m.u32(a) & 0xfff) != 0 and (m.u8(a + 6) & 2) != 0 and ctype(m.u32(a) & 0xfff) == 22)

## FUN_005510b0: objetivo fuera de las zonas de monstruos (zona 5 o más),
## con carta y de un jugador distinto al del efecto (bit 0 de +2).
func f5510b0(effect: int, loc: int) -> int:
	return int((loc >> 8) > 4 and (m.u32(_h_zone(loc)) & 0xfff) != 0 and (m.u8(effect + 2) & 1) != (loc & 0xff))

## FUN_00551100: monstruo boca arriba en zona de monstruos (zona 0-4).
## Devuelve el bit 16 de la entrada de zona, leído como `m.u8(a + 2) & 1`;
## 0 si la zona está vacía o la carta está boca abajo.
func f551100(_effect: int, loc: int) -> int:
	var a := _h_zone(loc)
	if (loc >> 8) < 5 and (m.u32(a) & 0xfff) and (m.u8(a + 6) & 2):
		return m.u8(a + 2) & 1
	return 0

## FUN_00551150: magia o trampa colocada boca abajo en zona 5 a 9.
## Devuelve el bit 1 de +6 invertido, solo si la zona tiene carta.
func f551150(_effect: int, loc: int) -> int:
	var z := loc >> 8
	var a := _h_zone(loc)
	if z > 4 and z < 10 and (m.u32(a) & 0xfff):
		return (m.u8(a + 6) >> 1 & 1) ^ 1
	return 0

## FUN_005511a0: monstruo boca arriba de clase fusión susceptible al efecto.
## En zona 0-4 con carta: `f54f910` debe aceptarlo para el jugador del
## efecto, su tipo no puede ser magia/trampa (ctype < 21) y `f541950` debe
## clasificarlo como fusión (2).
func f5511a0(effect: int, loc: int) -> int:
	var z := loc >> 8
	var a := _h_zone(loc)
	var idx := m.u16(a) & 0xfff
	if z < 5 and idx != 0 and (m.u8(a + 6) & 2):
		if f54f910(m.u16(effect), loc & 0xff, z) != 0 and ctype(idx) < 21:
			return int(f541950(idx) == 2)
	return 0

## FUN_00551230: coste de LP original por ID de carta para el jugador `p`.
## IDs con coste fijo: 1000 (0x406, 0x42e, 0x42f, 0x49f, 0x3ba, 0x191),
## 800 (0x488), 500 (0x489, 0x3f9), 5000 (0x1a3) y 3000 (0x1f9); para
## 0x404 y 0x4bc devuelve la mitad redondeada de los LP del jugador.
## Cualquier otro ID no paga LP (0).
func f551230(p: int, idx: int) -> int:
	match f401a70(idx):
		0x406, 0x42e, 0x42f, 0x49f, 0x3ba, 0x191:
			return 1000
		0x488:
			return 800
		0x489, 0x3f9:
			return 500
		0x1a3:
			return 5000
		0x1f9:
			return 3000
		0x404, 0x4bc:
			return f53fbf0(m.u16(0xa11944 + (p & 1) * 0xd54))
	return 0

## FUN_00551390: emite el pago de LP del efecto.
## Calcula el coste con `f551230` y, si es mayor que 0, envía el mensaje
## 0x43 con el jugador (bits altos de +2) y el coste. Devuelve 1 siempre.
func f551390(effect: int) -> int:
	var cost := f551230(m.u8(effect + 2) & 1, m.u16(effect))
	if cost > 0:
		issue((m.u16(effect + 2) << 15) | 0x43, cost, 1, 0)
	return 1

## FUN_005513d0: envía al cementerio la carta del descriptor.
## Extrae jugador (bit 0) y zona (bits 4-9) de +2 y delega en `f54ea40`;
## devuelve 1.
func f5513d0(effect: int) -> int:
	var v := m.u16(effect + 2)
	f54ea40(v & 1, (v >> 4) & 0x3f)
	return 1

## FUN_00551400: retira la carta del descriptor solo durante la fase y el
## participante indicados.
## Exige que el jugador de +2 sea el del turno actual (bit 0 de 0xa133f2) y
## que el motivo sea 2 (bits 10-15 == 0x800); después llama a `f54ea40`.
## Devuelve 1 siempre.
func f551400(effect: int) -> int:
	var v := m.u16(effect + 2)
	if ((v ^ m.u8(0xa133f2)) & 1) == 0 and (v & 0xfc00) == 0x800:
		f54ea40(v & 1, (v >> 4) & 0x3f)
	return 1

## FUN_005515a0: registra ataques a monstruos por efecto con el modificador
## de las cartas 0x49c.
## Según el ID: 0x3ff/0x405 usan modo 1, 0x42b modo 5 y 0x430 modo 2; los
## demás no hacen nada. Cuenta las 0x49c de ambos jugadores (`f542f30`) y
## llama a `f53e870` con el jugador del descriptor, el modo y el total.
## Devuelve 1.
func f5515a0(effect: int) -> int:
	var mode := 0
	match f401a70(m.u16(effect)):
		0x3ff, 0x405:
			mode = 1
		0x42b:
			mode = 5
		0x430:
			mode = 2
		_:
			return 1
	var count := f542f30(1, 0x49c) + f542f30(0, 0x49c)
	f53e870(m.u8(effect + 2) & 1, mode, 0, count)
	return 1

## FUN_005518e0: inicia la selección de una carta para el efecto
## (`f53e870` con modo 1 y una carta). Devuelve 1.
func f5518e0(e: int) -> int:
	f53e870(m.u8(e + 2) & 1, 1, 1, 0)
	return 1

## FUN_00551910: solicita la selección de dos cartas y espera un fotograma.
## Usa 0xa15fe4 como estado: si ya está ocupado devuelve 1; si no, pide la
## selección (`f53e8f0`, 2 cartas), marca el estado y devuelve 0 para volver
## a entrar en el siguiente fotograma.
func f551910(e: int) -> int:
	if m.u8(0xa15fe4):
		return 1
	f53e8f0(m.u8(e + 2) & 1, 2)
	m.set_u8(0xa15fe4, 1)
	return 0

## FUN_00551950: prepara la selección de una carta (`f53e8b0`) y espera un
## fotograma.
## Comparte el estado 0xa15fe4 con 551910: devuelve 1 si ya hay una
## selección pendiente y 0 tras iniciarla.
func f551950(e: int) -> int:
	if m.u8(0xa15fe4):
		return 1
	f53e8b0(m.u8(e + 2) & 1, 0, 1)
	m.set_u8(0xa15fe4, 1)
	return 0

## FUN_00551c40: construye un descriptor temporal de 20 bytes y comprueba
## el efecto con `f551a40`.
## Coloca `idx` en +0 y, en +2, la zona (bits 4-9) y el jugador (bit 0); el
## tercer argumento `hand` vale 1 cuando `location` es 11 (mano).
func f551c40(p: int, idx: int, location: int) -> int:
	var e := m.local(20)
	m.clear(e, 20)
	m.set_u16(e, idx)
	m.set_u32(e + 2, ((location & 0x3f) << 4) | (p & 1))
	return f551a40(e, 0, int(location == 11))

## FUN_00551cb0: comprueba si la carta colocada en (jugador `p`, zona `z`)
## puede responder.
## Lee el ID de la zona, arma un descriptor temporal con ese ID, el jugador,
## la zona y el motivo en los bits 10-15 (`reason`). Devuelve 0 si la zona
## está vacía; si no, delega en `f551a40`.
func f551cb0(p: int, z: int, reason: int) -> int:
	var e := m.local(20)
	m.clear(e, 20)
	var idx := m.u16(0xa1195c + (p & 1) * 0xd54 + z * 0x94) & 0xfff
	m.set_u16(e, idx)
	m.set_u32(e + 2, (((z & 0x3f) | (reason << 6)) << 4) | (p & 1))
	if idx == 0:
		return 0
	return f551a40(e, 0, 0)

## FUN_00551d40: evita duplicar un participante/zona en las dos listas de
## efectos en curso.
## Recorre los pares (contador, base de entradas) 0xa15fc0/0xa15e82 y
## 0xa15fc2/0xa15c02; cada entrada ocupa 20 bytes y codifica el jugador en
## el bit 0 y la zona en los bits 4-9 de +2. Devuelve 1 si (p, z) ya está.
func f551d40(p: int, z: int) -> int:
	for pair in [[0xa15fc0, 0xa15e82], [0xa15fc2, 0xa15c02]]:
		for i in range(m.u16(pair[0])):
			var v := m.u16(pair[1] + i * 20)
			if (v & 1) == p and ((v >> 4) & 0x3f) == z:
				return 1
	return 0

## FUN_00552260: reacción de un monstruo marcado mientras existe monstruo
## contrario.
## Solo fuera de la mano y con el bit 4 de +7 de su zona activo: devuelve
## `_h_monsters` del jugador contrario.
func f552260(e: int, _unused: int, from_hand: int) -> int:
	var v := m.u16(e + 2)
	if from_hand == 0 and (m.u8(0xa11963 + (v & 1) * 0xd54 + ((v >> 4) & 0x3f) * 0x94) & 0x10):
		return _h_monsters(1 - (v & 1))
	return 0

## FUN_005522d0: carta de mano utilizable si no se consumió la invocación
## normal y queda espacio de monstruo.
## Exige `from_hand`, el bit 4 de 0xa1194c libre y zona disponible
## (`f543330`).
func f5522d0(e: int, _unused: int, from_hand: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(from_hand != 0 and not (m.u8(0xa1194c + p * 0xd54) & 0x10) and f543330(p) != 0)

## FUN_00552310: comprueba invocación disponible y presencia de cartas
## 0x4e1/0x3d.
## Requiere `f56e660` (permiso de invocación) y zona libre (`f543330`);
## suma las copias de ambos IDs en los dos jugadores con `f542f30`.
func f552310(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if f56e660(p) == 0 or f543330(p) == 0:
		return 0
	return int(f542f30(1, 0x4e1) + f542f30(0, 0x4e1) + f542f30(1, 0x3d) + f542f30(0, 0x3d) != 0)

## Devuelve 1 si el jugador `p` tiene al menos un monstruo en sus zonas 0-4
## (entrada de zona con ID distinto de 0).
func _h_monsters(p: int) -> int:
	for z in range(5):
		if m.u32(0xa1195c + (p & 1) * 0xd54 + z * 0x94) & 0xfff:
			return 1
	return 0

## FUN_00552390: existe cualquier monstruo en el campo (propio o
## contrario).
func f552390() -> int:
	return int(_h_monsters(0) != 0 or _h_monsters(1) != 0)

## FUN_005523d0: existe algún monstruo del jugador contrario al del
## descriptor (bit 0 de +2).
func f5523d0(e: int) -> int:
	return _h_monsters(1 - (m.u16(e + 2) & 1))

## FUN_00552410: existe un monstruo boca abajo del jugador contrario.
## Mira sus zonas 0-4 y exige entrada ocupada sin el bit 1 de +6 (boca
## arriba).
func f552410(e: int) -> int:
	var p := 1 - (m.u16(e + 2) & 1)
	for z in range(5):
		var a := 0xa1195c + p * 0xd54 + z * 0x94
		if (m.u32(a) & 0xfff) and not (m.u8(a + 6) & 2):
			return 1
	return 0

## FUN_00552460: exige al menos 1000 LP y un candidato válido del efecto.
## Comprueba los LP del jugador del descriptor y que `f56ba50` encuentre
## objetivos para el ID de la carta.
func f552460(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if m.u16(0xa11944 + p * 0xd54) < 1000:
		return 0
	return int(f56ba50(p, f401a70(m.u16(e)), 0) > 0)

## FUN_00552560: requisitos de LP y fusión para los efectos 0x1a3 y 0x1f9.
## 0x1a3 exige más de 4999 LP, fusión disponible (byte 0xa11949), permiso
## de invocación (`f56e660`) y zona libre (`f543330`); 0x1f9 exige más de
## 2999 LP y fusión. Otros IDs devuelven 0.
func f552560(e: int) -> int:
	var p := m.u8(e + 2) & 1
	var id := s16(f401a70(m.u16(e)))
	var lp := m.u16(0xa11944 + p * 0xd54)
	var fusion := m.u8(0xa11949 + p * 0xd54)
	if id == 0x1a3:
		return int(lp > 4999 and fusion != 0 and f56e660(p) != 0 and f543330(p) != 0)
	if id == 0x1f9:
		return int(lp > 2999 and fusion != 0)
	return 0

## FUN_00552610: bandera bit 12 de la entrada de zona del efecto.
## Lee el u16 en +6 de la zona (0xa11962...) y devuelve su bit 12; una
## carta jugada desde la mano siempre devuelve 0.
func f552610(e: int, _unused: int, from_hand: int) -> int:
	if from_hand:
		return 0
	var v := m.u16(e + 2)
	return (m.u16(0xa11962 + (v & 1) * 0xd54 + ((v >> 4) & 0x3f) * 0x94) >> 12) & 1

## FUN_00552650: exige más de un objetivo contando ambos jugadores
## (`f543480` para el jugador 1 y para el 0).
func f552650() -> int:
	return int(f543480(1, 0, 1, 1) + f543480(0, 0, 1, 1) > 1)

## FUN_00552680: reacción a un ataque o presencia de monstruos en la
## posición indicada.
## Fuera de la mano: con motivo 16 (ataque, 0x4000), si el monstruo
## indicado por +6/+7 está boca arriba, en posición de ataque (bit 0 de su
## +6 a 0) y su dueño no es el jugador del descriptor, devuelve 1. En otro
## caso cuenta con `f5431f0` los monstruos del jugador en la posición 1.
func f552680(e: int, _unused: int, from_hand: int) -> int:
	if from_hand:
		return 0
	var v := m.u16(e + 2)
	if (v & 0xfc00) == 0x4000:
		var p := m.u8(e + 6) & 1
		var a := 0xa1195c + p * 0xd54 + m.u8(e + 7) * 0x94
		if (m.u32(a) & 0xfff) and not (m.u8(a + 6) & 1) and (v & 1) != m.u8(e + 6):
			return 1
	return int(f5431f0(v & 1, 1, 0) > 0)

## FUN_005527d0: hay objetivos válidos en el campo contrario; delega en
## `f543480` con el jugador rival.
func f5527d0(e: int) -> int:
	return int(f543480(1 - (m.u8(e + 2) & 1), 0, 0, 1) > 0)

## FUN_005529b0: invocación de carta sin equipos y con material
## disponible.
## Fuera de la mano, exige que `f5451f0` no devuelva equipo (-1) y que
## `f543570` sea distinto de -1; devuelve el bit 12 de la entrada de la
## zona (la misma bandera que 552610).
func f5529b0(e: int, _unused: int, hand: int) -> int:
	var v := m.u16(e + 2)
	var p := v & 1
	var z := (v >> 4) & 0x3f
	if hand == 0 and s16(f5451f0(p, z)) == -1 and f543570(p) != -1:
		return (m.u16(0xa11962 + p * 0xd54 + z * 0x94) >> 12) & 1
	return 0

## FUN_00552a20: comprueba la bandera de turno salvo en la fase inicial
## propia.
## Fuera de la mano: si el jugador no es el del turno o el motivo no es 2
## (0x800), devuelve 1. Si es el turno propio con motivo 2, exige que el
## monstruo no esté marcado (bit 4 de +7) y que no haya cartas 0x58a.
func f552a20(e: int, _unused: int, hand: int) -> int:
	if hand:
		return 0
	var v := m.u16(e + 2)
	if ((v ^ m.u8(0xa133f2)) & 1) != 0 or (v & 0xfc00) != 0x800:
		return 1
	return int(not (m.u8(0xa11963 + (v & 1) * 0xd54 + ((v >> 4) & 0x3f) * 0x94) & 0x10) and f542f30(0, 0x58a) < 1 and f542f30(1, 0x58a) < 1)

## FUN_00552ab0: exige tres cartas concretas y dos zonas vacías sin
## bloqueo 0x58a.
## Fuera de la mano, con al menos dos zonas libres (`f543330 > 1`) y sin
## cartas 0x58a, requiere tener 0x2e1, 0x2f4 y 800 (0x320) según
## `f544a00`.
func f552ab0(e: int, _unused: int, hand: int) -> int:
	var p := m.u8(e + 2) & 1
	if hand or f543330(p) <= 1 or f542f30(0, 0x58a) >= 1 or f542f30(1, 0x58a) >= 1:
		return 0
	return int(f544a00(p, 0x2e1) != 0 and f544a00(p, 0x2f4) != 0 and f544a00(p, 800) != 0)

## FUN_00552b90: exige al menos 1000 LP (u16 de LP > 999).
func f552b90(e: int) -> int:
	return int(m.u16(0xa11944 + (m.u8(e + 2) & 1) * 0xd54) > 999)

## FUN_00552cc0: monstruo invocado, boca arriba y con ATK máximo 2000.
## Exige motivo 5-7 (invocación), zona ocupada y visible, y que `f547c60`
## (ATK actual) sea menor que 2001.
func f552cc0(e: int) -> int:
	var reason := m.u16(e + 2) >> 10
	var p := m.u8(e + 6)
	var z := m.u8(e + 7)
	var a := 0xa1195c + (p & 1) * 0xd54 + z * 0x94
	return int(reason > 4 and reason < 8 and (m.u32(a) & 0xfff) != 0 and (m.u8(a + 6) & 2) != 0 and f547c60(p, z) < 2001)

## FUN_00552eb0: al menos dos monstruos propios y uno contrario
## (`f5431b0` cuenta los monstruos de cada jugador).
func f552eb0(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f5431b0(p) >= 2 and f5431b0(1 - p) > 0)

## FUN_00552f00: candidato de invocación sin bloqueo por la carta 0x402.
## Requiere zona libre, permiso de invocación, ausencia de 0x402 en ambos
## jugadores (`f543a30`) y un candidato válido del efecto (`f56ba50`).
func f552f00(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if f543330(p) == 0 or f56e660(p) == 0 or f543a30(0, 0x402) >= 1 or f543a30(1, 0x402) >= 1:
		return 0
	return int(f56ba50(p, f401a70(m.u16(e)), 0) > 0)

## FUN_00552f90: hay candidatos del efecto y el rival no tiene la carta
## 0x5e7 (`f542f30`).
func f552f90(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if f542f30(1 - p, 0x5e7) > 0:
		return 0
	return int(f56ba50(p, f401a70(m.u16(e)), 0) > 0)

## FUN_00553280: posibilidad de pagar descartes según el origen del
## efecto: pide `hand + 1` descartes a `f5521a0` (2 si se juega desde la
## mano, 1 si no).
func f553280(e: int, _unused: int, hand: int) -> int:
	return int(f5521a0(m.u8(e + 2) & 1, hand + 1) != 0)

## FUN_005532b0: hay cartas en algún cementerio y el rival no tiene 0x5e7.
## Lee los contadores 0xa11948 (jugador 0) y 0xa1269c (jugador 1).
func f5532b0(e: int) -> int:
	if f542f30(1 - (m.u8(e + 2) & 1), 0x5e7) > 0:
		return 0
	return int(m.u8(0xa11948) != 0 or m.u8(0xa1269c) != 0)

## FUN_00553300: hay un monstruo (ctype < 21) en la mano propia; recorre
## las cartas con el contador 0xa11946.
func f553300(e: int) -> int:
	var p := m.u8(e + 2) & 1
	for i in range(m.u8(0xa11946 + p * 0xd54)):
		if ctype(m.u16(0xa11fb8 + p * 0xd54 + i * 4) & 0xfff) < 21:
			return 1
	return 0

## FUN_00553390: existe un monstruo contrario (`f5431b0` > 0) y una zona
## propia libre (`f543330` != 0).
func f553390(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f5431b0(1 - p) != 0 and f543330(p) != 0)

## Valida una carta enlazada (`other`, descriptor de 20 bytes) para
## reaccionar: exige descriptor no nulo, zona 0-10 (bits 4-9 de +2) y una
## velocidad (bits 1-3) distinta de 3 y 4.
func _h_chain_card_valid(other: int) -> bool:
	if other == 0:
		return false
	var v := m.u16(other + 2)
	var speed := (v >> 1) & 7
	return (v & 0x3f0) <= 0xa0 and speed != 3 and speed != 4

## FUN_005533d0: reacción contra una magia/trampa o una carta colocada,
## salvo la 0x603.
## Fuera de la mano: con motivo 31-33 y zona ocupada devuelve 1; si no,
## exige una carta enlazada válida (`_h_chain_card_valid`), de tipo >= 21 y
## distinta de 0x603.
func f5533d0(e: int, other: int, hand: int) -> int:
	if hand:
		return 0
	var reason := m.u16(e + 2) >> 10
	var a := 0xa1195c + (m.u8(e + 6) & 1) * 0xd54 + m.u8(e + 7) * 0x94
	if reason > 30 and reason < 34 and (m.u32(a) & 0xfff):
		return 1
	return int(_h_chain_card_valid(other) and ctype(m.u16(other)) >= 21 and s16(f401a70(m.u16(other))) != 0x603)

## FUN_00553490: reacción a una magia si puede pagar un descarte.
## Exige no venir de la mano, carta enlazada válida, tipo magia (22),
## capacidad de descartar 1 (`f5521a0`) y que no sea la 0x603.
func f553490(e: int, other: int, hand: int) -> int:
	return int(hand == 0 and _h_chain_card_valid(other) and ctype(m.u16(other)) == 22 and f5521a0(m.u8(e + 2) & 1, 1) != 0 and s16(f401a70(m.u16(other))) != 0x603)

## FUN_00553520: reacción a una trampa (tipo 21) con más de 1000 LP.
## También exige carta enlazada válida y no venir de la mano.
func f553520(e: int, other: int, hand: int) -> int:
	return int(hand == 0 and _h_chain_card_valid(other) and ctype(m.u16(other)) == 21 and m.u16(0xa11944 + (m.u8(e + 2) & 1) * 0xd54) > 1000)

## FUN_005535a0: reacciona a una carta colocada (motivo 31-33) si existe un
## objetivo propio legal.
## Fuera de la mano, con zona 0-10 ocupada: si la carta es del mismo
## jugador exige `f543400` para esa zona; si es del rival, exige algún
## objetivo propio en cualquier zona.
func f5535a0(e: int, _unused: int, hand: int) -> int:
	var p := m.u8(e + 6)
	var z := m.u8(e + 7)
	var reason := m.u16(e + 2) >> 10
	if hand or reason <= 30 or reason >= 34 or z >= 11 or not (m.u32(0xa1195c + (p & 1) * 0xd54 + z * 0x94) & 0xfff):
		return 0
	var own := m.u16(e + 2) & 1
	if p == own and f543400(own, z) == 0:
		return 0
	own = m.u8(e + 2) & 1
	if p != own and f543400(own, 0xffffffff) == 0:
		return 0
	return 1

## FUN_00553630: la mano del jugador contrario (contador 0xa11946) no está
## vacía.
func f553630(e: int) -> int:
	return int(m.u8(0xa11946 + (1 - (m.u16(e + 2) & 1)) * 0xd54) != 0)

## FUN_00553660: la lista de candidatos del efecto no está vacía
## (`f56ba50` > 0 para el jugador y el ID de la carta).
func f553660(e: int) -> int:
	return int(f56ba50(m.u8(e + 2) & 1, f401a70(m.u16(e)), 0) > 0)

## FUN_005536a0: invocación por efecto 0x41e con la bandera 0x80 del
## jugador activa.
## Exige permiso de invocación, zona libre y candidato 0x41e (`f56ba50`);
## la bandera se lee en 0xa11955 + 0xd54 * jugador.
func f5536a0(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f56e660(p) != 0 and (m.u8(0xa11955 + p * 0xd54) & 0x80) != 0 and f543330(p) != 0 and f56ba50(p, 0x41e, 0) != 0)

## FUN_005538e0: ambos jugadores tienen objetivos elegibles (`f543400` con
## 0xffffffff en cada lado).
func f5538e0(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f543400(p, 0xffffffff) != 0 and f543400(1 - p, 0xffffffff) != 0)

## FUN_00553920: hay monstruos durante la fase de robo indicada (bits 1-3
## de 0xa133f2 == 2).
## Si la fase no es esa, devuelve 0; si lo es, basta con que un jugador
## tenga monstruos.
func f553920(e: int) -> int:
	if (m.u8(0xa133f2) & 14) != 2:
		return 0
	var p := m.u8(e + 2) & 1
	return int(f5431b0(p) >= 1 or f5431b0(1 - p) > 0)

## FUN_00553970: puede pagar cinco descartes y existe alguna carta en el
## campo.
## Usa `f5521a0` con `hand + 5` y recorre las 11 zonas de ambos jugadores.
func f553970(e: int, _unused: int, hand: int) -> int:
	if f5521a0(m.u8(e + 2) & 1, hand + 5) == 0:
		return 0
	for p in range(2):
		for z in range(11):
			if m.u32(0xa1195c + p * 0xd54 + z * 0x94) & 0xfff:
				return 1
	return 0

## FUN_005539d0: puede pagar dos descartes además de la carta jugada
## (`f5521a0` con `hand + 2`).
func f5539d0(e: int, _unused: int, hand: int) -> int:
	return int(f5521a0(m.u8(e + 2) & 1, hand + 2) != 0)

## FUN_00553a00: los LP propios superan estrictamente el coste de
## `f551230` y la mano contraria no está vacía.
func f553a00(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(m.u16(0xa11944 + p * 0xd54) > f551230(p, m.u16(e)) and m.u8(0xa11946 + (1 - p) * 0xd54) != 0)

## FUN_00553a60: reacción a una magia/trampa contraria en zona 5-10 con
## objetivos alternativos para la 0x431 (`f554bc0`).
## Exige que la carta enlazada sea del otro jugador y no venir de la mano.
func f553a60(e: int, other: int, hand: int) -> int:
	if hand or other == 0:
		return 0
	var z := (m.u16(other + 2) >> 4) & 0x3f
	if z > 4 and z < 11 and ((m.u16(e + 2) ^ m.u16(other + 2)) & 1):
		return int(f554bc0(0x431, m.u16(e + 2) & 1, other) > 0)
	return 0

## FUN_00553ac0: quedan más de cuatro cartas en el mazo del jugador
## (contador 0xa11947).
func f553ac0(e: int) -> int:
	return int(m.u8(0xa11947 + (m.u8(e + 2) & 1) * 0xd54) > 4)

## FUN_00553ae0: hay una magia (tipo 22) en el cementerio contrario.
## Recorre las entradas de 0xa12238 del rival.
func f553ae0(e: int) -> int:
	var p := 1 - (m.u8(e + 2) & 1)
	for i in range(m.u8(0xa11948 + p * 0xd54)):
		if ctype(m.u16(0xa12238 + p * 0xd54 + i * 4) & 0xfff) == 22:
			return 1
	return 0

## FUN_00553b80: invocación especial con permiso, zona libre y candidato
## del efecto (`f56e660`, `f543330`, `f56ba50`).
func f553b80(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f56e660(p) != 0 and f543330(p) != 0 and f56ba50(p, f401a70(m.u16(e)), 0) > 0)

## FUN_00553be0: existe un monstruo boca arriba (bit 1 de +6) del jugador
## contrario.
func f553be0(e: int) -> int:
	var p := 1 - (m.u16(e + 2) & 1)
	for z in range(5):
		var a := 0xa1195c + p * 0xd54 + z * 0x94
		if (m.u32(a) & 0xfff) and (m.u8(a + 6) & 2):
			return 1
	return 0

## FUN_00553f80: hay al menos cinco monstruos (ctype < 21) en el cementerio
## propio; corta en cuanto supera cuatro.
func f553f80(e: int) -> int:
	var p := m.u8(e + 2) & 1
	var count := 0
	for i in range(m.u8(0xa11948 + p * 0xd54)):
		if ctype(m.u16(0xa12238 + p * 0xd54 + i * 4) & 0xfff) < 21:
			count += 1
		if count > 4:
			return 1
	return 0

## FUN_00554010: hay algún monstruo boca abajo en cualquier zona de ambos
## jugadores (entrada ocupada sin bit 1 de +6).
func f554010() -> int:
	for z in range(5):
		for p in range(2):
			var a := 0xa1195c + p * 0xd54 + z * 0x94
			if (m.u32(a) & 0xfff) and not (m.u8(a + 6) & 2):
				return 1
	return 0

## FUN_00554070: el jugador del efecto puede invocar y ambos jugadores
## tienen zona libre y candidatos del efecto.
func f554070(e: int) -> int:
	if f56e660(m.u8(e + 2) & 1) == 0:
		return 0
	for p in range(2):
		if f543330(p) == 0 or f56ba50(p, f401a70(m.u16(e)), 0) == 0:
			return 0
	return 1

## FUN_005540d0: invocación especial pagando 800 LP, solo con saldo mayor
## que el coste (LP >= 801); delega en `f553b80`.
func f5540d0(e: int) -> int:
	return f553b80(e) if m.u16(0xa11944 + (m.u8(e + 2) & 1) * 0xd54) >= 801 else 0

## FUN_00554130: hay más de un monstruo en la posición 1 contando ambos
## jugadores (`f5431f0`).
func f554130() -> int:
	return int(f5431f0(1, 1, 0) + f5431f0(0, 1, 0) > 1)

## FUN_00554160: hay una carta contraria boca abajo y al menos 1000 LP.
## Recorre las 11 zonas del rival y exige entrada ocupada sin el bit 1 de
## +6.
func f554160(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if m.u16(0xa11944 + p * 0xd54) < 1000:
		return 0
	for z in range(11):
		var a := 0xa1195c + (1 - p) * 0xd54 + z * 0x94
		if (m.u32(a) & 0xfff) and not (m.u8(a + 6) & 2):
			return 1
	return 0

## FUN_005541c0: hay un monstruo propio en la posición 1 (`f5431f0`).
func f5541c0(e: int) -> int:
	return int(f5431f0(m.u8(e + 2) & 1, 1, 0) > 0)

## FUN_005541f0: hay un monstruo contrario en la posición 1.
func f5541f0(e: int) -> int:
	return int(f5431f0(1 - (m.u8(e + 2) & 1), 1, 0) > 0)

## FUN_00554220: la mano propia supera el coste y la contraria no está
## vacía. Compara el contador de mano con `cost`.
func f554220(e: int, _unused: int, cost: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(m.u8(0xa11946 + (1 - p) * 0xd54) != 0 and m.u8(0xa11946 + p * 0xd54) > (cost & 0xffffffff))

## FUN_00554270: existe un monstruo contrario y al menos una de las cartas
## 0x22, 0x4ba o 0x7f2 en el campo propio (`f542f30`).
func f554270(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if f5431f0(1 - p, 0, 0) == 0:
		return 0
	return int(f542f30(p, 0x22) >= 1 or f542f30(p, 0x4ba) >= 1 or f542f30(p, 0x7f2) > 0)

## FUN_005542f0: invocación especial antes de consumir la invocación
## normal: zona libre, permiso, bit 4 de 0xa1194c libre y candidato.
func f5542f0(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f543330(p) != 0 and f56e660(p) != 0 and not (m.u8(0xa1194c + p * 0xd54) & 0x10) and f56ba50(p, f401a70(m.u16(e)), 0) > 0)

## FUN_00554370: ambos jugadores tienen monstruos en la posición 0
## (`f5431f0` con posición 0).
func f554370(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f5431f0(1 - p, 0, 0) != 0 and f5431f0(p, 0, 0) != 0)

## FUN_005545b0: hay una carta 0x39 propia (`f543010`) y ninguna 0x58a en
## juego.
func f5545b0(e: int) -> int:
	return int(f542f30(0, 0x58a) < 1 and f542f30(1, 0x58a) < 1 and f543010(m.u8(e + 2) & 1, 0x39) > 0)

## FUN_00554600: hay más de tres zonas libres y el bit 5 de 0xa1194c
## (marca de invocación) está libre.
func f554600(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(not (m.u8(0xa1194c + p * 0xd54) & 0x20) and f543330(p) > 3)

## FUN_00554640: es la fase principal (bits 1-3 de 0xa133f2 == 4).
func f554640() -> int:
	return int((m.u8(0xa133f2) & 14) == 4)

## FUN_00554650: el jugador contrario tiene como máximo 3000 LP
## (u16 < 3001).
func f554650(e: int) -> int:
	return int(m.u16(0xa11944 + (1 - (m.u16(e + 2) & 1)) * 0xd54) < 3001)

## FUN_00554680: la mano contraria tiene más de cinco cartas y la propia
## menos de tres; exige además no venir de la mano.
func f554680(e: int, _unused: int, hand: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(hand == 0 and m.u8(0xa11946 + (1 - p) * 0xd54) > 5 and m.u8(0xa11946 + p * 0xd54) < 3)

## FUN_005546e0: fase principal y banderas de invocación libres.
## Exige fase principal, el bit 1 de 0xa11954 libre y devuelve el bit 4 de
## 0xa1194c invertido.
func f5546e0(e: int) -> int:
	var base := (m.u8(e + 2) & 1) * 0xd54
	if (m.u8(0xa133f2) & 14) == 4 and not (m.u8(0xa11954 + base) & 2):
		return (m.u8(0xa1194c + base) >> 4 & 1) ^ 1
	return 0

## FUN_00554720: hay monstruos propios y todas las cartas de la mano
## conservan a su propietario (bit 12 de la entrada coincide con `p`).
func f554720(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if f5431b0(p) == 0:
		return 0
	for i in range(m.u8(0xa11946 + p * 0xd54)):
		if ((m.u32(f5419b0(p, 11, i)) >> 12) & 1) != p:
			return 0
	return 1

## FUN_00554b30: objetivo alternativo de magia/equipo distinto del actual.
## Exige carta enlazada, que 0x431 solo acepte magias (tipo 22), que
## `f554910` acepte el ID y una zona ocupada distinta de la que guarda el
## descriptor (+12/+13); delega en `f56e5b0`.
func f554b30(id: int, other: int, p: int, z: int) -> int:
	if other == 0 or (s16(id) == 0x431 and ctype(m.u16(other)) != 22):
		return 0
	if f554910(m.u16(other)) != 0 and (m.u32(0xa1195c + (p & 1) * 0xd54 + z * 0x94) & 0xfff) and (p != m.u8(other + 12) or z != m.u8(other + 13)):
		return f56e5b0(other, p, z)
	return 0

## FUN_00554bc0: cuenta objetivos alternativos para 0x431 (las 5 zonas de
## ambos jugadores) o 0x525 (solo las 5 zonas del jugador `p`), usando
## `f554b30`.
func f554bc0(id: int, p: int, other: int) -> int:
	var count := 0
	if (id & 0xffff) == 0x431:
		for q in range(2):
			for z in range(5):
				if f554b30(id, other, q, z):
					count += 1
	elif (id & 0xffff) == 0x525:
		for z in range(5):
			if f554b30(id, other, p, z):
				count += 1
	return count

## FUN_00554c60: reacción a un ataque o a una magia contraria redirigible.
## Si el motivo es 16 (ataque) y +6 no es el jugador del descriptor, exige
## más de un monstruo del jugador; si la carta enlazada está en zona 5-10
## del rival, cuenta objetivos con `f554bc0(0x525)`.
func f554c60(e: int, other: int) -> int:
	var v := m.u16(e + 2)
	if (v & 0xfc00) == 0x4000 and m.u8(e + 6) != (v & 1):
		return int(f5431b0(v & 1) > 1)
	if other:
		var z := (m.u16(other + 2) >> 4) & 0x3f
		if z > 4 and z < 11 and ((m.u16(other + 2) ^ v) & 1):
			return int(f554bc0(0x525, v & 1, other) > 0)
	return 0

## FUN_00554cf0: hay más de una zona libre sumando ambos jugadores
## (`f543330`).
func f554cf0() -> int:
	return int(f543330(1) + f543330(0) > 1)

## FUN_00554d60: hay una magia (tipo 22) en la mano propia.
## Fuera de la mano, recorre las cartas de 0xa11fb8.
func f554d60(e: int, _unused: int, hand: int) -> int:
	if hand:
		return 0
	var p := m.u8(e + 2) & 1
	for i in range(m.u8(0xa11946 + p * 0xd54)):
		if ctype(m.u16(0xa11fb8 + p * 0xd54 + i * 4) & 0xfff) == 22:
			return 1
	return 0

## FUN_00554e00: monstruo contrario boca abajo y en defensa durante el
## evento 0x2000 (motivo 8).
## Fuera de la mano, con el monstruo del rival: exige el bit 0 de +6
## (defensa) y estar boca abajo.
func f554e00(e: int, _unused: int, hand: int) -> int:
	if hand or (m.u16(e + 2) & 0xfc00) != 0x2000 or m.u8(e + 6) == (m.u16(e + 2) & 1):
		return 0
	var a := 0xa1195c + (m.u8(e + 6) & 1) * 0xd54 + m.u8(e + 7) * 0x94
	if (m.u32(a) & 0xfff) and (m.u16(a + 6) & 1):
		return (m.u8(a + 6) >> 1 & 1) ^ 1
	return 0

## FUN_00554e70: hay un monstruo invocable y al menos dos magias/trampas
## para pagar.
## Recorre la mano: cuenta monstruos sin restricción (`f5421c0` == 0) y
## descarta una carta si el efecto viene de la mano.
func f554e70(e: int, _unused: int, hand: int) -> int:
	var p := m.u8(e + 2) & 1
	if f543330(p) == 0:
		return 0
	var monsters := 0
	var others := 0
	for i in range(m.u8(0xa11946 + p * 0xd54)):
		var idx := m.u16(0xa11fb8 + p * 0xd54 + i * 4) & 0xfff
		if ctype(idx) < 21:
			if f5421c0(idx) == 0:
				monsters += 1
		else:
			others += 1
	if hand != 0 and others != 0:
		others -= 1
	return int(monsters != 0 and others > 1)

## FUN_00554f50: se cumple el requisito de campo (`f544be0`) y hay
## candidatos para la carta 0x58d.
func f554f50(e: int) -> int:
	var p := m.u8(e + 2) & 1
	return int(f544be0(p) != 0 and f56ba50(p, 0x58d, 0) > 0)

## FUN_00554f90: el campo actual (`f543fc0`) es el 0x14d.
func f554f90() -> int:
	return int(s16(f543fc0()) == 0x14d)

## FUN_00554fa0: reacción a una invocación (motivo 5-7) cuando existe
## algún monstruo; fuera de la mano.
func f554fa0(e: int, _unused: int, hand: int) -> int:
	var reason := m.u16(e + 2) >> 10
	return f552390() if hand == 0 and reason > 4 and reason < 8 else 0

## FUN_00554fe0: reacción a un ataque propio si se controla la carta
## 0x57d.
## Exige evento 0x4000, monstruo atacante propio y zona ocupada.
func f554fe0(e: int, other: int, hand: int) -> int:
	if hand or other or (m.u16(e + 2) & 0xfc00) != 0x4000:
		return 0
	var p := m.u8(e + 8)
	var a := 0xa1195c + (p & 1) * 0xd54 + m.u8(e + 9) * 0x94
	return int((m.u32(a) & 0xfff) != 0 and p == (m.u16(e + 2) & 1) and f543010(p, 0x57d) > 0)

## Devuelve 1 si no hay cartas 0x58a en juego y `f56ba50` encuentra
## candidatos para `id` con el jugador del descriptor.
func _h_no_58a_candidate(e: int, id: int) -> int:
	return int(f542f30(0, 0x58a) < 1 and f542f30(1, 0x58a) < 1 and f56ba50(m.u8(e + 2) & 1, id, 0) > 0)

## FUN_00555060: hay candidato para 0x58d sin bloqueo 0x58a
## (`_h_no_58a_candidate`).
func f555060(e: int) -> int:
	return _h_no_58a_candidate(e, 0x58d)

## FUN_005550b0: hay más de un objetivo propio (`f543400`).
func f5550b0(e: int) -> int:
	return int(f543400(m.u8(e + 2) & 1, 0xffffffff) > 1)

## FUN_005550e0: hay candidato para 0x59f sin bloqueo 0x58a.
func f5550e0(e: int) -> int:
	return _h_no_58a_candidate(e, 0x59f)

## FUN_00555130: la mano propia tiene al menos dos cartas.
func f555130(e: int) -> int:
	return int(m.u8(0xa11946 + (m.u8(e + 2) & 1) * 0xd54) > 1)

## FUN_00555160: la mano propia no está vacía; exige no venir de la mano.
func f555160(e: int, _unused: int, hand: int) -> int:
	return int(hand == 0 and m.u8(0xa11946 + (m.u8(e + 2) & 1) * 0xd54) != 0)

## FUN_005551a0: hay más de un objetivo contando ambos jugadores con
## `f543480(..., 0, 0, 1)`.
func f5551a0() -> int:
	return int(f543480(1, 0, 0, 1) + f543480(0, 0, 0, 1) > 1)

## FUN_005551d0: reacción a una magia (tipo 22) distinta de 0x603 y sin
## cartas 0x58a en juego; fuera de la mano.
func f5551d0(_e: int, other: int, hand: int) -> int:
	return int(hand == 0 and other != 0 and ctype(m.u16(other)) == 22 and f542f30(0, 0x58a) < 1 and f542f30(1, 0x58a) < 1 and s16(f401a70(m.u16(other))) != 0x603)

## FUN_00555380: ataque contrario y al menos dos atacantes posibles.
## Exige motivo 16 (0x4000), que +6 no coincida con el jugador del
## descriptor y más de un monstruo del otro jugador en posición 1
## (`f5431f0`).
func f555380(e: int) -> int:
	var v := m.u16(e + 2)
	return int((v & 0xfc00) == 0x4000 and m.u8(e + 6) != (v & 1) and f5431f0(1 - (v & 1), 1, 0) > 1)

## FUN_005554c0: posición del objetivo contrario durante el evento 0x3800
## (motivo 14).
## Fuera de la mano, si +8 indica otro jugador: interpreta +9 como jugador
## (bit 0) y zona (bits 4+) y devuelve el bit 0 de +6 de esa zona
## (posición).
func f5554c0(e: int, _unused: int, hand: int) -> int:
	if hand == 0 and (m.u16(e + 2) & 0xfc00) == 0x3800 and (m.u8(e + 8) & 15) != (m.u16(e + 2) & 1):
		var v := m.u8(e + 9)
		return m.u8(0xa11962 + (v & 1) * 0xd54 + (v >> 4) * 0x94) & 1
	return 0

## FUN_00555520: hay más de cuatro candidatos 0x60d y ninguna carta 0x453
## en juego (`f543010`).
func f555520(e: int) -> int:
	return int(f543010(0, 0x453) < 1 and f543010(1, 0x453) < 1 and f56ba50(m.u8(e + 2) & 1, 0x60d, 0) > 4)

## FUN_00555570: destruye el objetivo de la zona.
## Si su ID es 0x4d9, 0x2f, 0x23d o 0x4e9, primero emite el mensaje 0x92
## (con el jugador en el bit 15) y marca la entrada con 0x4000; después
## destruye con `f54e250`. Devuelve 0 también si no hay objetivo.
func f555570(p: int, z: int) -> int:
	var a := 0xa1195c + (p & 1) * 0xd54 + z * 0x94
	var idx := m.u16(a) & 0xfff
	if idx == 0:
		return 0
	var id := f401a70(idx)
	if id in [0x4d9, 0x2f, 0x23d, 0x4e9]:
		issue((0x8000 if p != 0 else 0) | 0x92, z, 1, 0)
		m.set_u32(a, m.u32(a) | 0x4000)
	f54e250(p, z, 1)
	return 0

## FUN_00555d30: máquina de estados 0x80/0x7f/0x7e para seleccionar y
## barajar el mazo.
## 0x80: solo el jugador 0 pide la selección (0xf5) y pasa a 0x7f.
## 0x7f: baraja con `f407580` y pasa a 0x7e. 0x7e: aplica `f542a20`.
## Cualquier otro estado devuelve 0.
func f555d30(e: int) -> int:
	var p := m.u8(e + 2) & 1
	match m.u32(0xa15fe0) & 0xff:
		0x7e:
			f542a20(p)
		0x7f:
			f407580(p, -1, 0xaa, 0)
			return 0x7e
		0x80:
			if p == 0:
				f5417e0(0xf5)  # 0x555d30: FUN_005417e0 + FUN_00540d60(0, 0): pide la selección del mazo.
				f540d60(0, 0)
				return 0x7f
	return 0

## FUN_00555db0: emite la reorganización y el barajado según el estado
## 0x80/0x7f/0x7e.
## 0x7e: mensaje 0x60. 0x7f: mensaje 0xd6 y pasa a 0x7e. 0x80: pasa a 0x7f.
## Otro estado: 0.
func f555db0(e: int) -> int:
	match m.u32(0xa15fe0) & 0xff:
		0x7e:
			issue((m.u16(e + 2) << 15) | 0x60, 1, 0, 0)
		0x7f:
			issue((m.u16(e + 2) << 15) | 0xd6, 1, 0, 0)
			return 0x7e
		0x80:
			return 0x7f
	return 0


## FUN_00554e45: cola interna de 554e00; recibe desplazamientos en EAX/EDX
## y la entrada en ECX.
## Comprueba que la entrada tenga ID (bits 0-11), que la zona tenga el bit 0
## de +6 (defensa) y no el bit 1 (boca abajo).
func f554e45(player_offset: int, entry: int, zone_offset: int) -> int:
	var v := m.u16(0xa11962 + player_offset + zone_offset)
	return int((entry & 0xfff) != 0 and (v & 1) != 0 and (v & 2) == 0)

## FUN_00555c20: devuelve una carta del mazo a la mano y la anuncia.
## Solo si el descriptor no está marcado (bit 2 de +4) y su modo (+10, bits
## 0-2) es 2: si `f544a00` permite el ID, emite 0xdf (carta), 0xd2 (entrada)
## y 0x1f (tamaño de mano).
func f555c20(e: int) -> int:
	if not (m.u8(e + 4) & 4) and (m.u8(e + 10) & 7) == 2:
		var entry := m.u32(e + 12)
		var idx := entry & 0xfff
		var p := m.u8(e + 2) & 1
		if f544a00(p, f401a70(idx)) > 0:
			issue(((entry >> 12) << 15) | 0xdf, f401a70(idx), 0, 0)
			issue((m.u16(e + 2) << 15) | 0xd2, m.u16(e + 12), 0, 0)
			issue((m.u16(e + 2) << 15) | 0x1f, f401a70(idx), m.u8(0xa11946 + p * 0xd54), 0)
	return 0

## FUN_00555d00: emite el barajado (0x60) del jugador del efecto salvo que
## el descriptor esté marcado (bit 2 de +4).
func f555d00(e: int) -> int:
	if not (m.u8(e + 4) & 4):
		issue((m.u16(e + 2) << 15) | 0x60, 0, 0, 0)
	return 0

## FUN_00555e20: retira los dos objetivos guardados en el descriptor
## (+6/+7 y +8/+9) con `f54e340`.
func f555e20(e: int) -> int:
	var p := m.u8(e + 8)
	var z := m.u8(e + 9)
	f54e340(m.u8(e + 6), m.u8(e + 7), 0)
	f54e340(p, z, 0)
	return 0

## FUN_00555e60: retira un objetivo visible y añade su carta como equipo.
## Con modo 1 en +10: si la zona (+12/+13) está ocupada y `f54ea40` la
## retira, `f54c860` equipa la carta del descriptor a ese objetivo.
func f555e60(e: int) -> int:
	if (m.u8(e + 10) & 7) == 1:
		var p := m.u8(e + 12)
		var z := m.u8(e + 13)
		if (m.u16(0xa1195c + (p & 1) * 0xd54 + z * 0x94) & 0xfff) and f54ea40(p, z) != 0:
			var v := m.u16(e + 2)
			f54c860(v & 1, m.u16(e), (((v >> 4) & 0x3f) << 8) | (v & 1), 3)
	return 0

## FUN_00555ee0: causa 500 de daño por cada objetivo contrario válido.
## Cuenta con `f543480` y, salvo descriptor marcado (bit 2 de +4), llama a
## `f54ef90`.
func f555ee0(e: int) -> int:
	var p := 1 - (m.u8(e + 2) & 1)
	var count := f543480(p, 0, 0, 1)
	if not (m.u8(e + 4) & 4) and count > 0:
		f54ef90(p, count * 500)
	return 0

## FUN_00551a40: validador central de un efecto.
## Comprueba, en orden: que la carta no esté anulada (`f583e00`), que la
## velocidad (`f551990`) no sea menor que la de la carta enlazada ni 1, que
## el motivo 17 (0x4400) pertenezca a la lista blanca de IDs, que los LP
## superen el coste (`f551230`, más 500 por cada 0x436 si se juega desde la
## mano) y que el campo de la tabla de efectos exista.
## Después ejecuta la condición (+0x0c) y, si hay rutina de objetivo
## (+0x08), la prueba con las 11 zonas de ambos jugadores.
func f551a40(e: int, other: int, hand: int) -> int:
	var idx := m.u16(e)
	var row := f56e540(idx)
	if f583e00(idx) != 0:
		return 0
	if other:
		var speed := f551990(idx)
		if speed < f551990(m.u16(other)) or speed == 1:
			return 0
	if (m.u16(e + 2) & 0xfc00) == 0x4400:
		var id := f401a70(idx)
		if not (id in [1099, 0x28a, 0x291, 0x2b0, 0x3f7, 0x3f8, 0x433, 0x434, 0x43a, 0x522, 0x49a, 0x4b3, 0x4b4, 0x587, 0x5fe]):
			return 0
	var p := m.u8(e + 2) & 1
	var cost := f551230(p, idx)
	if hand:
		cost += (f542f30(1, 0x436) + f542f30(0, 0x436)) * 500
	if m.u16(0xa11944 + p * 0xd54) <= cost or row < 0:
		return 0
	var target_fn := effect_column(row, 0x8)
	var condition_fn := effect_column(row, 0xc)
	if condition_fn and invoke_original(condition_fn, [e, other, hand]) == 0:
		return 0
	if target_fn == 0:
		return 1
	for q in range(2):
		for z in range(11):
			if invoke_original(target_fn, [e, (z << 8) | q]):
				return 1
	return 0

## FUN_00551dc0: valida una respuesta desde una magia/trampa colocada en la
## zona indicada.
## Copia la carta enlazada en un descriptor temporal y le impone jugador y
## zona. Rechaza zona vacía, tipos < 21, velocidad menor que la de `other` o
## si (p, z) ya está en las listas. Ciertos IDs pueden estar boca abajo (bit
## 1 de +6); si el jugador es 0 pide ayuda al original (`f4437a0(4)`) y, con
## las marcas 0x200 (sin 0x400) de la zona, delega en `f551a40`.
func f551dc0(other: int, p: int, z: int) -> int:
	var a := 0xa1195c + (p & 1) * 0xd54 + z * 0x94
	var flags := m.u8(a + 6)
	var idx := m.u16(a) & 0xfff
	var e := m.local(20)
	m.copy(e, other, 20)
	var v := m.u16(e + 2)
	v = (v & 0xfc0e) | (p & 1) | ((z << 4) & 0x3f0)
	m.set_u16(e + 2, v)
	if idx == 0:
		return 0
	m.set_u16(e, idx)
	if ctype(idx) < 21 or f551990(idx) < f551990(m.u16(other)) or f551d40(p, z):
		return 0
	var id := f401a70(idx)
	if not (id in [0x594, 0x3f9, 0x52c, 0x5fc]) and (flags & 2):
		return 0
	if p == 0:
		f4437a0(4)  # FUN_004437a0: ayuda del original (solo jugador 0).
	var marks := m.u16(a + 0x8e)
	if (marks & 0x200) and not (marks & 0x400) and (ctype(idx) != 21 or (f542f30(0, 0x2ef) == 0 and f542f30(1, 0x2ef) == 0)):
		return f551a40(e, other, 0)
	return 0

## FUN_00551f50: valida una magia rápida de la mano propia durante su
## turno.
## Con carta tipo 22 y subtipo 5, velocidad suficiente, `f5435a0`
## habilitado, turno del jugador y sin cartas 0x49c, comprueba el descriptor
## temporal con `f551a40(..., hand = 1)`.
func f551f50(other: int, p: int, i: int) -> int:
	var idx := m.u16(0xa11fb8 + (p & 1) * 0xd54 + i * 4) & 0xfff
	var e := m.local(20)
	m.copy(e, other, 20)
	m.set_u32(e + 2, (m.u32(e + 2) & 0xfffffcbe) | (p & 1) | 0xb0)
	m.set_u16(e, idx)
	if ctype(idx) == 22 and csub(idx) == 5 and f551990(m.u16(other)) <= f551990(idx):
		if f5435a0(p, idx) != 0 and (m.u8(0xa133f2) & 1) == p and f542f30(0, 0x49c) == 0 and f542f30(1, 0x49c) == 0:
			return f551a40(e, other, 1)
	return 0

## FUN_00552090: busca una respuesta legal en el campo, la mano o un
## monstruo 0x5f5.
## Primero prueba las zonas 5-9 con `f551dc0`; después, si es el turno del
## jugador, las magias rápidas de la mano (`f551f50`), y si no, los monstruos
## boca arriba 0x5f5 del jugador.
func f552090(other: int, p: int) -> int:
	for z in range(5, 10):
		if f551dc0(other, p, z):
			return 1
	if p == (m.u8(0xa133f2) & 1):
		for i in range(m.u8(0xa11946 + (p & 1) * 0xd54)):
			if f551f50(other, p, i):
				return 1
	elif ctype(m.u16(other)) == 22:
		for z in range(5):
			var a := 0xa1195c + (p & 1) * 0xd54 + z * 0x94
			var idx := m.u16(a) & 0xfff
			if (m.u8(a + 6) & 2) and idx != 0 and f551d40(p, z) == 0 and s16(f401a70(idx)) == 0x5f5:
				return 1
	return 0

## FUN_005521a0: indica si se pueden pagar `count` descartes.
## Sin cartas 0x49c en juego basta con que la mano tenga al menos `count`.
## Con 0x49c, cada carta que no sea magia (tipo 22) descuenta uno y devuelve
## 1 si la cuenta queda por debajo de 1.
func f5521a0(p: int, count: int) -> int:
	var n := m.u8(0xa11946 + (p & 1) * 0xd54)
	if f542f30(1, 0x49c) + f542f30(0, 0x49c) == 0:
		return int(count <= n)
	for i in range(n):
		if ctype(m.u16(0xa11fb8 + (p & 1) * 0xd54 + i * 4) & 0xfff) != 22:
			count -= 1
	return int(count < 1)

## FUN_005524b0: hay al menos dos objetivos válidos en la fase propia con la
## carta boca arriba.
## Exige motivo 2 (0x800), jugador del turno, carta boca arriba (bit 1 de
## +6) y cuenta con `f550400` las zonas de monstruos de ambos jugadores.
func f5524b0(e: int, _unused: int, hand: int) -> int:
	var v := m.u16(e + 2)
	if hand or ((v ^ m.u8(0xa133f2)) & 1) != 0 or (v & 0xfc00) != 0x800 or not (m.u8(0xa11962 + (v & 1) * 0xd54 + ((v >> 4) & 0x3f) * 0x94) & 2):
		return 0
	var count := 0
	for p in range(2):
		for z in range(5):
			if f550400(e, (z << 8) | p):
				count += 1
				if count > 1:
					return 1
	return 0

## Devuelve 1 si el jugador del descriptor tiene un monstruo con ATK menor
## que 1001 (`_s32c` de +4) y los bits 5-7 de +2 iguales a 0x40 (atributo
## requerido).
func _h_small_monster(e: int) -> int:
	var p := m.u8(e + 2) & 1
	var tmp := m.local(12)
	for z in range(5):
		var idx := m.u16(0xa1195c + p * 0xd54 + z * 0x94) & 0xfff
		if idx and ctype(idx) < 21:
			f546470(p, z, tmp)
			if _s32c(m.u32(tmp + 4)) < 1001 and (m.u8(tmp + 2) & 0xe0) == 0x40:
				return 1
	return 0

## FUN_00552700: hay un monstruo pequeño de atributo requerido y sin bloqueo
## 0x58a; devuelve `_h_small_monster`.
func f552700(e: int) -> int:
	return _h_small_monster(e) if f542f30(0, 0x58a) < 1 and f542f30(1, 0x58a) < 1 else 0

## FUN_0055272f: cola interna de 552700, ya comprobado 0x58a: devuelve
## `_h_small_monster`.
func f55272f(e: int) -> int:
	return _h_small_monster(e)

## FUN_00552800: valida una reacción que protege otra trampa de
## destrucción.
## Fuera de la mano y entre jugadores distintos: si la carta enlazada es
## 0x425/0x426/0x42b/0x29f busca otra trampa (tipo 21) en las zonas 5-9
## propias distinta de la actual; si es 0x437/0x46e/0x46f/0x53/0xdf/0x3ec
## exige una trampa en la zona indicada por +12/+13.
func f552800(e: int, other: int, hand: int) -> int:
	if hand or other == 0 or ((m.u8(other + 2) ^ m.u8(e + 2)) & 1) == 0:
		return 0
	var id := f401a70(m.u16(other))
	var p := m.u16(e + 2) & 1
	var own_z := (m.u16(e + 2) >> 4) & 0x3f
	if id in [0x425, 0x426, 0x42b, 0x29f]:
		for z in range(5, 10):
			var idx := m.u16(0xa1195c + p * 0xd54 + z * 0x94) & 0xfff
			if idx != 0 and z != own_z and ctype(idx) == 21:
				return 1
	elif id in [0x437, 0x46e, 0x46f, 0x53, 0xdf, 0x3ec]:
		var q := m.u8(other + 12)
		var z := m.u8(other + 13)
		var idx := m.u16(0xa1195c + (q & 1) * 0xd54 + z * 0x94) & 0xfff
		return int(idx != 0 and (q != p or z != own_z) and ctype(idx) == 21)
	return 0

## FUN_00552bb0: invocación de un monstruo tipo 1 habilitada por la carta
## 0x2e4.
## Requiere zona libre, permiso y la 0x2e4 en juego; después acepta el
## primer monstruo tipo 1 de la mano que no tenga restricción (`f541ce0`) o
## si `f542fb0` lo permite.
func f552bb0(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if f543330(p) == 0 or f56e660(p) == 0 or (f543010(0, 0x2e4) < 1 and f543010(1, 0x2e4) < 1):
		return 0
	for i in range(m.u8(0xa11946 + p * 0xd54)):
		var idx := m.u16(0xa11fb8 + p * 0xd54 + i * 4) & 0xfff
		if ctype(idx) == 1 and (f541ce0(f401a70(idx)) == 0 or f542fb0(p) != 0):
			return 1
	return 0

## FUN_00552d30: reacción a una invocación contraria con umbrales de
## ATK/DEF por ID.
## Solo motivo 5-6 y monstruo contrario boca arriba: 0x2a8 exige
## `f547c80 < 501`; 0x2a9, `f547c60 < 501`; 0x3ea, `f547c60 > 999`.
func f552d30(e: int) -> int:
	var reason := m.u16(e + 2) >> 10
	if reason != 5 and reason != 6:
		return 0
	var p := m.u8(e + 6)
	var z := m.u8(e + 7)
	var a := 0xa1195c + (p & 1) * 0xd54 + z * 0x94
	if not (m.u32(a) & 0xfff) or not (m.u8(a + 6) & 2) or p == (m.u16(e + 2) & 1):
		return 0
	match s16(f401a70(m.u16(e))):
		0x2a8:
			return int(f547c80(p, z) < 501)
		0x2a9:
			return int(f547c60(p, z) < 501)
		0x3ea:
			return int(f547c60(p, z) > 999)
	return 0

## FUN_00552e00: hay una fusión realizable en el mazo de fusión.
## Pide ayuda al original para el jugador 0 (`f4437a0(14)`), exige permiso de
## fusión y prueba cada carta del mazo de fusión con `f563e50`.
func f552e00(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if p == 0:
		f4437a0(14)  # FUN_004437a0: ayuda del original (solo jugador 0).
	if f56e660(p) == 0:
		return 0
	var tmp := m.local(8)
	for i in range(m.u8(0xa11949 + p * 0xd54)):
		if f563e50(p, m.u16(0xa12378 + p * 0xd54 + i * 4) & 0xfff, tmp):
			return 1
	return 0

## FUN_00552ff0: invocación pagando 500 LP en fases permitidas del turno
## propio o contrario.
## Fuera de la mano y con más de 499 LP: en el turno propio solo en las
## fases 2 o 4; en el contrario solo en la fase 3 (bits 1-3 == 6). Después
## exige `f56e600` y un candidato de la mano (`f57a490`, sin restricción).
func f552ff0(e: int, _unused: int, hand: int) -> int:
	var p := m.u16(e + 2) & 1
	if hand or m.u16(0xa11944 + p * 0xd54) <= 499:
		return 0
	var turn := m.u8(0xa133f2)
	if ((p ^ turn) & 1) == 0:
		var phase := (turn >> 1) & 7
		if phase != 2 and phase != 4:
			return 0
	elif (turn & 14) != 6:
		return 0
	if f56e600(p) == 0:
		return 0
	for i in range(m.u8(0xa11946 + p * 0xd54)):
		var idx := m.u16(0xa11fb8 + p * 0xd54 + i * 4) & 0xfff
		if f57a490(p, idx) != 0 and f5421c0(idx) == 0:
			return 1
	return 0

## FUN_00551450: tributa un monstruo con ATK <= 1000 y atributo requerido.
## Para el jugador 1 recorre sus zonas con `f5419b0` y tributa el primero
## que cumpla. Para el 0 usa el estado 0xa15fe4: pide la selección (0x11),
## espera `f57a060(0xf0)`, valida la zona elegida (0xa161ac) y tributa. Si
## la entrada 0x102 de 0xa114a8 está activa, reinicia el estado.
func f551450(e: int) -> int:
	var p := m.u8(e + 2) & 1
	var tmp := m.local(12)
	if p:
		for z in range(5):
			var idx := m.u16(f5419b0(p, z, 0)) & 0xfff
			if idx != 0 and ctype(idx) < 21:
				f546470(p, z, tmp)
				if _s32c(m.u32(tmp + 4)) < 1001 and (m.u8(tmp + 2) & 0xe0) == 0x40:
					f54ea40(p, z)
					return 1
		return 0
	if m.u8(0xa15fe4) == 0:
		f5417e0(0x11)  # FUN_005417e0 del original.
		m.set_u8(0xa15fe4, 1)
	elif m.u8(0xa15fe4) == 1:
		if f57a060(0xf0):
			var z := m.u32(0xa161ac)
			f546470(p, z, tmp)
			if _s32c(m.u32(tmp + 4)) < 1001 and (m.u8(tmp + 2) & 0xe0) == 0x40 and f579890():
				f54ea40(p, z)
				return 1
		if m.u32(0xa114a8) & 0x102:
			m.set_u8(0xa15fe4, 0)
	return 0

## FUN_00551670: tributa el objetivo humano o CPU, excluyendo el objetivo
## de la carta 0x407.
## Si el descriptor es del jugador 1 y la carta no es 0x407, tributa
## directamente (`f53e950`). Si no, usa el estado 0xa15fe4: pide la
## selección (0x12), espera `f57a060(0xf0)` y tributa la zona elegida
## (0xa161a4/0xa161ac) salvo que la 0x407 apunte a otra.
func f551670(e: int) -> int:
	var id := s16(f401a70(m.u16(e)))
	if (m.u8(e + 2) & 1) and id != 0x407:
		f53e950(1)
		return 1
	if m.u8(0xa15fe4) == 0:
		f5417e0(0x12)  # FUN_005417e0 del original.
		m.set_u8(0xa15fe4, 1)
	elif m.u8(0xa15fe4) == 1 and f57a060(0xf0):
		var p := m.u32(0xa161a4)
		var z := m.u32(0xa161ac)
		if (id != 0x407 or m.u8(e + 6) != p or m.u8(e + 7) != z) and f579890():
			f54ea40(p, z)
			return 1
	return 0

## FUN_00551740: tributa un monstruo seleccionado con ID 0x39 o 0x76d.
## Estado 0xa15fe4: pide la selección (0x13, mostrando el nombre de 0x39),
## espera `f57a060(0xe0)` y tributa la zona elegida si está boca arriba y su
## ID es 0x39 o 0x76d.
func f551740() -> int:
	if m.u8(0xa15fe4) == 0:
		dialog_format(0x13, [{"card": f401ad0(0x39)}])  # 0x551740: FUN_0053fac0 + FUN_005417e0 (diálogo 0x13 con la carta 0x39).
		m.set_u8(0xa15fe4, 1)
	elif m.u8(0xa15fe4) == 1 and f57a060(0xe0):
		var p := m.u32(0xa161a4)
		var z := m.u32(0xa161ac)
		var a := 0xa1195c + (p & 1) * 0xd54 + z * 0x94
		var idx := m.u16(a) & 0xfff
		if idx != 0 and (m.u8(a + 6) & 2) and s16(f401a70(idx)) in [0x39, 0x76d] and f579890():
			f54ea40(p, z)
			return 1
	return 0

## FUN_00551840: descarta una magia elegida de la mano.
## Estado 0xa15fe4: pide la selección (0x14), espera `f57a060(1)` y descarta
## la carta elegida (0xa161a4/0xa161ac) si es tipo 22.
func f551840() -> int:
	if m.u8(0xa15fe4) == 0:
		f5417e0(0x14)  # FUN_005417e0 del original.
		m.set_u8(0xa15fe4, 1)
	elif m.u8(0xa15fe4) == 1 and f57a060(1):
		var p := m.u32(0xa161a4)
		var i := m.u32(0xa161ac)
		var idx := m.u16(0xa11fb8 + (p & 1) * 0xd54 + i * 4) & 0xfff
		if ctype(idx) == 22 and f579890():
			f54e680(p, i, 0, 1)
			return 1
	return 0


## FUN_00553710: condiciones de trampas que responden a un ataque
## contrario.
## Fuera de la mano, con motivo 16 (0x4000) y +6 de otro jugador:
## 0x3c0/0x587/0x44a/0x4be/0x590 siempre responden; 0x3de exige zona <= 4,
## monstruos propios, zona libre y más de un monstruo rival en posición 1;
## 0x3b1 exige zona <= 4, monstruos propios, dos zonas libres y más de un
## candidato 0x3b1; 0x420/0x2ad exigen una carta rival en las zonas 0-9 sin
## el bit 0 (posición de ataque).
func f553710(e: int, _unused: int, hand: int) -> int:
	var p := m.u8(e + 2) & 1
	f5431b0(p)
	f5431b0(1 - p)
	if hand or m.u8(e + 6) == p or (m.u16(e + 2) & 0xfc00) != 0x4000:
		return 0
	var id := f401a70(m.u16(e))
	match id:
		0x3c0, 0x587, 0x44a, 0x4be, 0x590:
			return 1
		0x3de:
			return int(m.u8(e + 9) <= 4 and f5431b0(p) != 0 and f543330(p) != 0 and f5431f0(1 - p, 1, 0) > 1)
		0x3b1:
			return int(m.u8(e + 9) <= 4 and f5431b0(p) != 0 and f543330(p) >= 2 and f56ba50(p, 0x3b1, 0) > 1)
		0x420, 0x2ad:
			for z in range(10):
				var a := 0xa1195c + (1 - p) * 0xd54 + z * 0x94
				if (m.u32(a) & 0xfff) and not (m.u8(a + 6) & 1):
					return 1
	return 0

## FUN_00553c30: predicados de eventos de carta por ID y motivo del
## descriptor; fuera de la mano.
## 0x46e/0x46f: el jugador +6 coincide y el motivo es 20 o 21
## (0x5000/0x5400). 0x470: motivo 25 (0x6400). 0x471/0x472: la carta
## enlazada es magia con `f53b880` 2 o 4. 0x473: trampa con 4.
## 0x474/0x518: motivo 13-15 y el jugador +8 coincide (para el 15, exacto;
## si no, en sus 4 bits). 0x475: +6 es el rival, este no controla otra 0x475
## y motivo 26 (0x6800). 0x476: +6 propio, rival sin 0x476 y motivo 29
## (0x7400). 0x47d: +6 propio y motivo 27 (0x6c00). 0x515: motivo 30 con +6
## propio, o motivo 19 con +6 u +8 propios.
func f553c30(e: int, other: int, hand: int) -> int:
	if hand:
		return 0
	var p := m.u16(e + 2) & 1
	var q := m.u8(e + 6)
	var r := m.u16(e + 2) & 0xfc00
	match f401a70(m.u16(e)):
		0x46e:
			return int(q == p and r == 0x5000)
		0x46f:
			return int(q == p and r == 0x5400)
		0x470:
			return int(r == 0x6400)
		0x471:
			return int(other != 0 and ctype(m.u16(other)) == 22 and s16(f53b880(m.u16(other))) == 2)
		0x472:
			return int(other != 0 and ctype(m.u16(other)) == 22 and s16(f53b880(m.u16(other))) == 4)
		0x473:
			return int(other != 0 and ctype(m.u16(other)) == 21 and s16(f53b880(m.u16(other))) == 4)
		0x474, 0x518:
			var reason := m.u16(e + 2) >> 10
			if reason < 13 or reason > 15:
				return 0
			return int(m.u8(e + 8) == p) if reason == 15 else int((m.u8(e + 8) & 15) == p)
		0x475:
			return int(q != p and f542e60(1 - p, 0x475, 0xffffffff) <= 0 and r == 0x6800)
		0x476:
			return int(q == p and f542e60(1 - p, 0x476, 0xffffffff) <= 0 and r == 0x7400)
		0x47d:
			return int(q == p and r == 0x6c00)
		0x515:
			var reason := m.u16(e + 2) >> 10
			if reason == 30:
				return int(q == p)
			if reason == 19:
				return int(q == p or m.u8(e + 8) == p)
	return 0

## FUN_005543c0: invocación por tributo usando el campo contrario en fase
## principal.
## Exige fase principal, monstruos rivales y sin 0x58a. Para el jugador 0,
## si controla 0x58/0x105/0x1ff boca arriba, ya es válido. Después exige
## invocación normal libre (bit 4 de 0xa1194c) y `f544280` del rival.
## Recorre la mano: monstruos de nivel > 4 (bits 25-28 de `f401a20`) sin
## restricción; nivel 5-6 requieren `f543360` y nivel 7+ `f544280` propio.
func f5543c0(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if (m.u8(0xa133f2) & 14) != 4 or f5431b0(1 - p) == 0 or f542f30(0, 0x58a) >= 1 or f542f30(1, 0x58a) >= 1:
		return 0
	if p == 0:
		for z in range(5):
			var a := 0xa1195c + z * 0x94
			var idx := m.u16(a) & 0xfff
			if idx and (m.u8(a + 6) & 2) and s16(f401a70(idx)) in [0x58, 0x105, 0x1ff]:
				return 1
	if (m.u8(0xa1194c + p * 0xd54) & 0x10) or f544280(1 - p, 0xffffffff) == 0:
		return 0
	for i in range(m.u8(0xa11946 + p * 0xd54)):
		var idx := m.u16(0xa11fb8 + p * 0xd54 + i * 4) & 0xfff
		var level := (f401a20(idx) >> 25) & 15
		if ctype(idx) < 21 and f5421c0(idx) == 0 and level > 4:
			if level < 7:
				if f543360(p) != -1:
					return 1
			elif f544280(p, 0xffffffff) > 0:
				return 1
	return 0

## FUN_00555240: existe un equipo transferible a otro monstruo boca arriba.
## Para cada monstruo boca arriba de ambos campos busca una equipada (zonas
## 5-9) que `f545fb0` acepte, `f550b10` valide y cuyo destino actual
## (`f546020`) no sea ya ese monstruo.
func f555240(e: int, _unused: int, hand: int) -> int:
	if hand:
		return 0
	for target_p in range(2):
		for target_z in range(5):
			var a := 0xa1195c + target_p * 0xd54 + target_z * 0x94
			if not (m.u32(a) & 0xfff) or not (m.u8(a + 6) & 2):
				continue
			for p in range(2):
				for z in range(5, 10):
					var valid := f550b10(e, (z << 8) | p)
					var accepts := f545fb0(p, z, target_p, target_z)
					var old := s16(f546020(p, z))
					if old != ((target_z << 8) | target_p) and accepts != 0 and valid != 0:
						return 1
	return 0

## FUN_005553d0: exige que no haya respuesta (`other == 0`) ni efecto desde
## la mano, y material suficiente para el nivel del objetivo; delega en
## 5553e3.
func f5553d0(e: int, other: int, hand: int) -> int:
	if hand or other:
		return 0
	return f5553e3(e)

## FUN_005553e3: cola interna de 5553d0.
## Sin bloqueo rival 0x5e7 y con material disponible (`f544b70`), compara ese
## material con el nivel de cada monstruo boca arriba: los tipos 21-23
## cuentan nivel 0, el tipo 24 cuenta 10 y el resto usa los bits 25-28 de
## `f401a20`.
func f5553e3(e: int) -> int:
	var p := m.u8(e + 2) & 1
	if f542f30(1 - p, 0x5e7) >= 1:
		return 0
	var amount := f544b70(p)
	if amount == 0:
		return 0
	for q in range(2):
		for z in range(5):
			var a := 0xa1195c + q * 0xd54 + z * 0x94
			var idx := m.u16(a) & 0xfff
			if idx and (m.u8(a + 6) & 2):
				var prop := f401a20(idx)
				var typ := (prop >> 20) & 31
				var level := (prop >> 25) & 15
				if typ > 20 and typ < 24:
					level = 0
				elif typ == 24:
					level = 10
				if level <= amount:
					return 1
	return 0

## FUN_00555620: destruye las magias 0x148 y después los monstruos tipo 1
## visibles en defensa.
## Salvo descriptor marcado (bit 2 de +4). En estado 0x80 destruye las 0x148
## boca arriba de las zonas 5-9 y pasa a 0x7f (o devuelve 1 si no había
## ninguna); en 0x7f destruye los monstruos con +6 bits 0-1 == 3 y
## `f545c40` == 1.
func f555620(e: int) -> int:
	if m.u8(e + 4) & 4:
		return 0
	var state := m.u32(0xa15fe0) & 0xff
	if state != 0x7f:
		if state != 0x80:
			return 0
		var found := false
		for p in range(2):
			for z in range(5, 10):
				var a := 0xa1195c + p * 0xd54 + z * 0x94
				var idx := m.u16(a) & 0xfff
				if idx and (m.u8(a + 6) & 2) and s16(f401a70(idx)) == 0x148:
					f54e250(p, z, 1)
					found = true
		return 0x7f if found else 1
	for p in range(2):
		for z in range(5):
			var a := 0xa1195c + p * 0xd54 + z * 0x94
			if (m.u32(a) & 0xfff) and (m.u16(a + 6) & 3) == 3 and s16(f545c40(p, z)) == 1:
				f54e660(p, z, 0, 0)
	return 1

## FUN_00555730: selecciona una carta del mazo por efecto, la lleva a la mano
## y baraja.
## Salvo descriptor marcado (bit 2 de +4). Máquina de estados de 0xa15fe0:
## 100: emite 0x60 y devuelve 1. 0x77: roba 13 con `f407580` (jugador
## distinto de 0 con mazo) y devuelve 100. 0x78: pide selección (0xf9) y
## devuelve 0x77. 0x7e: saca la carta de `f4073b0`, y si `f54dc60` la acepta
## la pasa a la mano (`f54ef30`) y anuncia ID y tamaño de mano; devuelve 100.
## 0x7f: baraja por ID y devuelve 0x7e. 0x80: sin candidatos, avisa (0x15) y
## devuelve 120 (jugador 1) o 100; con candidatos, el jugador 1 usa
## `f57d330`/`f4073a0` y devuelve 0x7e, mientras el 0 avisa (0x16) y devuelve
## 0x7f. Otro estado: 0.
func f555730(e: int) -> int:
	if m.u8(e + 4) & 4:
		return 0
	var p := m.u16(e + 2) & 1
	var state := m.u32(0xa15fe0) & 0xff
	match state:
		100:
			issue((m.u16(e + 2) << 15) | 0x60, 0, 0, 0)
			return 1
		0x77:
			if p != 0 and m.u8(0xa11947 + p * 0xd54) != 0:
				f407580(p, 13, 0, 0)
		0x78:
			if p != 0 and m.u8(0xa11947 + p * 0xd54) != 0:
				f5417e0(0xf9)  # FUN_005417e0 del original.
			return 0x77
		0x7e:
			var entry := f4073b0()
			var idx := m.u16(entry) & 0xfff
			if f54dc60(p, f401a70(idx)) != 0:
				f54ef30(p, idx)
				issue((m.u16(e + 2) << 15) | 0x1f, f401a70(idx), m.u8(0xa11946 + p * 0xd54), 0)
		0x7f:
			f407580(p, -1, f401a70(m.u16(e)), 0)
			return 0x7e
		0x80:
			var n := f56ba50(p, f401a70(m.u16(e)), 0)
			if n == 0:
				f5417e0(0x15)  # FUN_005417e0 del original.
				return 120 if p != 0 else 100
			if p:
				f57d330(m.u16(e))
				f4073a0(m.u16(0xa14f02))
				return 0x7e
			f5417e0(0x16)  # FUN_005417e0 del original.
			return 0x7f
		_:
			return 0
	return 100

## FUN_00555980: enlaza la carta visible propia a los monstruos tipo 2 de
## ambos campos.
## Salvo descriptor marcado. Si la carta del descriptor está boca arriba,
## emite 0x94 y, por cada monstruo visible con `f545c40` == 2, lo equipa con
## `f54c860` (tipo 2).
func f555980(e: int) -> int:
	if m.u8(e + 4) & 4:
		return 0
	var v := m.u16(e + 2)
	var p := v & 1
	var z := (v >> 4) & 0x3f
	var a := 0xa1195c + p * 0xd54 + z * 0x94
	if (m.u32(a) & 0xfff) and (m.u8(a + 6) & 2):
		issue((v << 15) | 0x94, z, 0, 0)
		for q in range(2):
			for target in range(5):
				var b := 0xa1195c + q * 0xd54 + target * 0x94
				if (m.u32(b) & 0xfff) and (m.u8(b + 6) & 2) and s16(f545c40(q, target)) == 2:
					f54c860(p, (z << 8) | p, (target << 8) | q, 2)
	return 0

## FUN_00555a80: revela un objetivo boca abajo, lo anuncia y lo destruye si
## es trampa.
## Salvo descriptor marcado, con modo 1 en +10 y zona +12/+13 ocupada: si
## está boca abajo emite 0x80, lo revela (`f54ef30`), emite 0xf1 y destruye
## la trampa (tipo 21) o vuelve a anunciar 0x80 si no lo es. Si ya estaba
## boca arriba y es trampa, la destruye directamente.
func f555a80(e: int) -> int:
	if not (m.u8(e + 4) & 4) and (m.u8(e + 10) & 7) == 1:
		var p := m.u8(e + 12)
		var z := m.u8(e + 13)
		var a := 0xa1195c + (p & 1) * 0xd54 + z * 0x94
		var idx := m.u16(a) & 0xfff
		if idx:
			if not (m.u8(a + 6) & 2):
				var flag := 0x8000 if p != 0 else 0
				issue(flag | 0x80, z, 0, 0)
				f54ef30(p, idx)
				issue(flag | 0xf1, 15, 0, 0)
				if ctype(idx) == 21:
					f54e250(p, z, 1)
				else:
					issue(flag | 0x80, z, 0, 0)
			elif ctype(idx) == 21:
				f54e250(p, z, 1)
	return 0

## FUN_00555b70: tributa un objetivo y causa daño según la carta de origen.
## Con modo 1 en +10 y zona ocupada: la 0x58 causa la mitad del ATK
## (`f53fbd0(f547c60)`), la 0x1ff causa 500; si `f54ea40` tributa, aplica el
## daño al jugador contrario con `f54ef90`.
func f555b70(e: int) -> int:
	if (m.u8(e + 10) & 7) == 1:
		var p := m.u8(e + 12)
		var z := m.u8(e + 13)
		if m.u16(0xa1195c + (p & 1) * 0xd54 + z * 0x94) & 0xfff:
			var damage := 0
			var id := s16(f401a70(m.u16(e)))
			if id == 0x58:
				damage = f53fbd0(f547c60(p, z))
			elif id == 0x1ff:
				damage = 500
			if f54ea40(p, z):
				f54ef90(1 - (m.u8(e + 2) & 1), damage)
	return 0

## FUN_00555f40: asocia un objetivo de equipo y marca el descriptor como
## inválido si no se puede.
## Exige zona ocupada. Si `f54fc80` falla, activa el bit 3 de +4; si es
## trampa (tipo 21) con el bit 2 de +4, también. Con modo 1 en +10 equipa con
## `f54e730`; para la 0x3c2 con modo 2 equipa y emite 0x88.
func f555f40(e: int) -> int:
	var v := m.u16(e + 2)
	var p := v & 1
	var z := (v >> 4) & 0x3f
	if not (m.u32(0xa1195c + p * 0xd54 + z * 0x94) & 0xfff):
		return 0
	if f54fc80(e, m.u16(e + 12)) == 0:
		m.set_u8(e + 4, m.u8(e + 4) | 8)
		return 0
	if ctype(m.u16(e)) == 21 and (m.u16(e + 4) & 4):
		m.set_u16(e + 4, m.u16(e + 4) | 8)
		return 0
	var origin := (z << 8) | p
	if (m.u8(e + 10) & 7) == 1:
		f54e730(p, origin, m.u16(e + 12))
	elif s16(f401a70(m.u16(e))) == 0x3c2 and (m.u8(e + 10) & 7) == 2:
		f54e730(p, origin, m.u16(e + 12))
		issue((v << 15) | 0x88, z, m.u16(e + 14), 0)
	return 0

## FUN_00556070: variante de equipo con confirmación humana y posible
## descarte.
## Si los bits 1-3 de +2 no valen 6, delega en 555f40. Si valen 6, según el
## estado 0xa15fe0: 0x7d descarta el objetivo (+12/+13) y anuncia 0xd0; 0x7e
## llama a `invoke_original(0x565380)` y ajusta el estado; 0x7f espera la
## respuesta del cuadro (0xa16178); 0x80, para el jugador 0 con objetivo
## propio, muestra el cuadro Sí/No (mensaje 0x17, carta 0x12f) y pasa a 0x7f.
func f556070(e: int, _unused: int) -> int:
	var v := m.u16(e + 2)
	if (v & 14) != 6:
		return f555f40(e)
	match m.u32(0xa15fe0) & 0xff:
		0x7d:
			if f54ea40(m.u8(e + 12), m.u8(e + 13)):
				issue((v << 15) | 0xd0, f401a70(m.u16(e)), 0, 0)
		0x7e:
			return 0x7e - int(invoke_original(0x565380, [e, 0]) != 0)
		0x7f:
			# Respuesta del cuadro pedido en el estado 0x80.
			if m.u16(0xa16178) != 0:
				m.set_u8(0xa15fe5, 0)
				return 0x7e
		0x80:
			if v & 1:
				return 0
			if f543400(v & 1, 0xffffffff):
				# Cuadro Sí/No: mensaje 0x17 con el nombre de la carta 0x12f (confirmación).
				dialog_format(0x17, [{"card": f401ad0(0x12f)}])
				f540d60(1, 0)
				return 0x7f

		_:
			return 0
	return 100



## FUN_0053fbf0: la mitad redondeada de `value`: (value * 5 + 4) / 10 con
## división entera de C.
func f53fbf0(value: int) -> int:
	return int((value * 5 + 4) / 10)


## FUN_005547b0: 1 si la carta (`index`) está en la lista del original
## 0x5547b0 (comparaciones del C).
## Acepta una lista de IDs, el rango 0x140-0x147 y el rango 300-0x13c.
func f5547b0(index: int) -> int:
	var id := f401a70(index) & 0xffff
	if id in [0x422, 0x290, 0x291, 0x13e, 0x28a, 0x28b, 0x28d, 0x412, 0x416, 0x417, 0x3f4, 0x3f5,
			0x29b, 0x3c2, 0x5a8, 0x5a9, 0x5aa, 0x604, 0x60c, 0x60e, 0x58e, 0x521, 0x58b, 0x58c,
			0x49e, 0x424, 0x42c]:
		return 1
	if (id >= 0x140 and id < 0x148) or (id >= 300 and id < 0x13d):
		return 1
	return 0


## FUN_00552600: condición (+0x0c) de la carta 0x1a8: solo responde desde la
## mano.
func f552600(_e: int, _unused: int, hand: int) -> int:
	return int(hand != 0)


## FUN_00552b60: condición (+0x0c) de la carta 0x3b6: fuera de la mano y
## motivo 0x13 (0x4c00).
func f552b60(e: int, _unused: int, hand: int) -> int:
	if hand:
		return 0
	return int((m.u16(e + 2) & 0xfc00) == 0x4c00)


## FUN_005530f0: condición (+0x0c) de reacciones a una carta del rival
## (0x426, 0x3fb, 0x3fd, 0x3fe, 0x4df, 0x5fb): cada ID exige su lista de
## cartas que la provocan.
## Fuera de la mano y entre jugadores distintos: 0x426 responde a 0x29f;
## 0x3fb a 0x14f; 0x3fd a 0x3f0; 0x3fe a 0x150; 0x4df a una lista y al rango
## 0x151-0x159; 0x5fb a una magia (tipo 22) aceptada por `f554910`.
func f5530f0(e: int, other: int, hand: int) -> int:
	if hand or other == 0 or ((m.u8(e + 2) ^ m.u8(other + 2)) & 1) == 0:
		return 0
	var target := f401a70(m.u16(other)) & 0xffff
	match f401a70(m.u16(e)) & 0xffff:
		0x426:
			return int(target == 0x29f)
		0x3fb:
			return int(target == 0x14f)
		0x3fd:
			return int(target == 0x3f0)
		0x3fe:
			return int(target == 0x150)
		0x4df:
			return int(target in [0x3c8, 0x3ee, 0x3ef, 0x3f2, 0x401, 0x40f, 0x42e, 0x42f, 0x439]
					or (target >= 0x151 and target < 0x15a))
		0x5fb:
			return int(ctype(m.u16(other)) == 0x16 and f554910(m.u16(other)) != 0)
	return 0


## FUN_00554100: condición (+0x0c) de la carta 0x49b: motivo 0x0d (0x3400) y
## el jugador del byte +8 (bits 0-3) distinto del dueño de la entrada.
func f554100(e: int) -> int:
	if (m.u16(e + 2) & 0xfc00) != 0x3400:
		return 0
	return int((m.u8(e + 8) & 0xf) != (m.u16(e + 2) & 1))


## FUN_00554d10: condición (+0x0c) de la carta 0x529: responde a una magia
## (tipo 0x16) que no sea la 0x603, fuera de la mano.
func f554d10(_e: int, other: int, hand: int) -> int:
	if hand or other == 0 or ctype(m.u16(other)) != 0x16:
		return 0
	return int((f401a70(m.u16(other)) & 0xffff) != 0x603)


## FUN_00554910: 1 si FUN_005547b0 (`f5547b0`) acepta la carta o su ID
## está en la segunda lista del original.
func f554910(index: int) -> int:
	if f5547b0(index) != 0:
		return 1
	var id := f401a70(index) & 0xffff
	if id in [0x4bb, 0x403, 0x413, 0x430, 0x433, 0x434, 0x43a, 0x485, 0x3ff, 0x3ab, 0x13f, 0x15c,
			0x2ac, 0x3de, 0x3f7, 0x3f8, 0x5ab, 0x5f7, 0x5f9, 0x5fc, 0x5fe, 0x60a, 0x587, 0x4c4,
			0x4dc, 0x4e0, 0x515, 0x524, 0x527]:
		return 1
	return 0


## FUN_0056e5b0: llama a la rutina de objetivo (+0x08) de la entrada de la
## tabla de efectos de la carta `e` con (zona << 8) | jugador.
## Devuelve 1 si la carta no tiene entrada o rutina, y 0 si `e` es 0.
func f56e5b0(e: int, p: int, z: int) -> int:
	if e == 0:
		return 0
	var row := f56e540(m.u16(e))
	if row < 0 or effect_column(row, 0x8) == 0:
		return 1
	return invoke_original(effect_column(row, 0x8), [e, ((z & 0xff) << 8) | (p & 0xff)])
