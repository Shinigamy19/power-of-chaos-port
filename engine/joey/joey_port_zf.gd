class_name JoeyPortZF
extends JoeyPortZE
## IA Joey: prioridades de cartas y maquinas de decision de las tablas 5efb50/5efb78.
## Fuente: re/out/joey/funcs/005b4860.c..005b7bd0.c, con operandos x86 de 32bits.
##
## Porta el tramo 5b4860..5b7bd0 sobre JoeyPortZE: los predicados de prioridad que
## valora la IA (5b4860..5b5da0) y la maquinaria de eleccion y despacho
## (5b5e00..5b7bd0).
##
## Convenciones: cada rutina portada se llama f<direccion> y las auxiliares propias
## _jzf_*. `at` es el descriptor nativo de 20 bytes que arman los manejadores de
## efecto: +0 u16 indice de la carta, +2 jugador en el bit 0 y zona << 1 en los bits
## 1-5 (la mano se codifica como zona 11: 0x16; el bit 0x1000 marca monstruo), +4
## identidad (JoeyMem.ident) << 5. `m` es la memoria del ejecutable y las zonas se
## leen con JoeyMem.zone. Los predicados reciben ese descriptor y devuelven 1 si
## se cumple la condicion, con p = _jzf_p(at) y el rival 1 - p.
##
## Estado compartido que leen y escriben estas rutinas:
## - 0xa579a2: paso de la maquina de decision en curso (byte bajo del u16).
## - 0xa579a1: cursor sobre la mano.
## - 0xa579a0: bloque de 0x5b4 bytes del despacho de manejadores; su byte 0 indexa
##   la tabla 0x5efb50 (5b7b50).
## - 0xa577fe: fase del turno (es la _JS_PHASE de joey_port_s) en el byte alto y
##   subpaso en el byte bajo, que indexa la tabla 0x5efb78 (5b7bd0).
## - 0xa577fc (PHASE_STEP): paso del combate; 5b7a50 borra su byte bajo.
## - 0xa577f8: contador de turno (4048c0 lo incrementa en cada cambio).
## - 0xa579ac: mascara de zonas que pueden atacar, copia de pl(p) + 0x10 (5b0950).
## - 0xa579a4: indice de la carta elegida (lo escribe 5b5650; 5af600 lo busca en la
##   mano y 5b3250 tambien lo usa).
## - 0xa56430 + p * 0xd44 (= pl(p) + 0x6d0): banderas del jugador; aqui se
##   consultan 0x20000, 0x800000 y 0x1000000 (5b0f40 documenta la proteccion
##   0x400000).
## - 0xa56434 + p * 0xd44 (= pl(p) + 0x6d4, P_HAND): mano, u32 por carta; el u16
##   bajo lleva el indice en los bits 0-11 y el propietario en el bit 12.
## - 0xa55c94: cabecera de los avisos continuos (_JQ_HOLD); el bit 15 (byte
##   0xa55c95 con 0x80) es la bandera de bloqueo.
##
## Tablas de filas de 8 bytes {u16 id de carta (via 402460), relleno, u32 del
## predicado} que recorre _jzf_scan: 0x5dd3c8..0x5dd4c0 (5b62f0),
## 0x5dd4c0..0x5dd850 y 0x5dd850..0x5dd858 (5b6630/5b6660), 0x5dd858..0x5dd8d0
## (5b6690) y 0x5dd8d0..0x5dd980 (5b69d0). La que recorre 5b5650 (desde
## 0x5dd4c0) termina en la fila de id 0x443.

## Jugador dueno del descriptor: bit 0 de at+2.
func _jzf_p(at: int) -> int:
	return m.u8(at + 2) & 1

## Puntos de vida de p (u16 en pl(p) + 4, P_LP).
func _jzf_lp(p: int) -> int:
	return m.u16(JoeyMem.pl(p) + 4)

## [ataque, defensa] efectivos de la carta de (p, z): 56dd30 deja un bloque de 12
## bytes por carta, con el s32 de +4 (ATK) y el de +8 (DEF).
func _jzf_stats(p: int, z: int) -> Array[int]:
	var at := m.local(12)
	f56dd30(p, z, at)
	return [_s32(m.u32(at + 4)), _s32(m.u32(at + 8))]

## Los dos s32 que 5aff10 deja en un bloque de 8 bytes para p; los llamadores usan
## maxi(ambos) como la mejor estadistica de ese lado del tablero.
func _jzf_max(p: int) -> Array[int]:
	var at := m.local(8)
	f5aff10(p, at, at + 4, 1)
	return [_s32(m.u32(at)), _s32(m.u32(at + 4))]

## Despacha el predicado de la direccion fn con callv("f%06x") y devuelve su
## resultado entero.
## Las rutinas que declaran un segundo parametro (_unused) reciben [at, 0]; las de
## la lista de 0x547ce0..0x583120 no reciben argumentos.
func _jzf_pred(fn: int, at: int) -> int:
	var args := [at, 0] if fn in [0x5b4c90,0x5b4df0,0x5b4ec0,0x5b4f70,0x5b5040,0x5b5ab0] else [at]
	# Estos predicados del PE nunca leen el contexto adicional que empuja el despachador.
	if fn in [0x547ce0,0x57fa90,0x57fac0,0x581040,0x581740,0x581b80,
		0x581de0,0x582080,0x582200,0x5826b0,0x582be0,0x583120]:
		args = []
	return int(callv("f%06x" % fn, args))

## 1 si 59dd20(at, el rival) > 0.
func f5b4860(at: int) -> int:
	return int(_s32(f59dd20(at, 1 - _jzf_p(at))) > 0)

## 1 si 569c50(p, id de la carta) no supera 1 cuando la carta esta en el campo
## (zona < 11: at+2 & 0x3e < 21) o no supera 0 cuando esta en la mano.
func f5b4890(at: int) -> int:
	var n := _s32(f569c50(_jzf_p(at), f4022e0(m.u16(at))))
	return int(n <= int(m.u8(at + 2) & 0x3e < 21))

## Devuelve 5aef10(p) sin normalizar (no tiene por que ser 0/1).
func f5b48d0(at: int) -> int:
	return f5aef10(_jzf_p(at))

## 1 si 5afe90(p) > 0.
func f5b48f0(at: int) -> int:
	return int(_s32(f5afe90(_jzf_p(at))) > 0)

## 1 si los LP del rival son menores que los de p + 500.
func f5b4910(at: int) -> int:
	var p := _jzf_p(at)
	return int(_jzf_lp(1 - p) < _jzf_lp(p) + 500)

## 1 si 56a320(el rival, 0, 0, 1) > 1.
func f5b4970(at: int) -> int:
	return int(_s32(f56a320(1 - _jzf_p(at), 0, 0, 1)) > 1)

## 1 si 56a320(el rival, 1, 0, 1) > 0.
func f5b49a0(at: int) -> int:
	return int(_s32(f56a320(1 - _jzf_p(at), 1, 0, 1)) > 0)

## 1 si p tiene 0x488 en juego; o el rival no tiene monstruos y p si, y
## 56a320(rival, 0, 0, 1) > 0; o p tiene 0x447 y su referencia (56b250) es -1 o
## apunta a una zona con 0x2f/0x23d (la referencia empaqueta jugador en el byte 0
## y zona en el 1).
func f5b49d0(at: int) -> int:
	var p := _jzf_p(at)
	if _s32(f569720(p, 0x488)) >= 0:
		return 1
	if f569d50(1 - p) == 0 and f569d50(p) != 0 and _s32(f56a320(1 - p, 0, 0, 1)) > 0:
		return 1
	var z := _s32(f569720(p, 0x447))
	if z >= 0:
		var ref := s16(f56b250(p, z))
		if ref == -1:
			return 1
		var card := s16(f4022e0(m.u16(JoeyMem.zone(ref & 1, (ref >> 8) & 255)) & 0xfff))
		if card in [0x2f, 0x23d]:
			return 1
	return 0

## 1 si p tiene menos monstruos que el rival (56a320(p, 0, 0, 1) < el del rival).
func f5b4ae0(at: int) -> int:
	var p := _jzf_p(at)
	var rival := _s32(f56a320(1 - p, 0, 0, 1))
	return int(_s32(f56a320(p, 0, 0, 1)) < rival)

## 1 si 59dd20(at, p) > 1.
func f5b4b30(at: int) -> int:
	return int(_s32(f59dd20(at, _jzf_p(at))) > 1)

## 1 si el rival tiene mas de 4 cartas en el cementerio (pl + 0x0a, P_GRAVE_N).
func f5b4b50(at: int) -> int:
	return int(m.u8(JoeyMem.pl(1 - _jzf_p(at)) + 10) > 4)

## 1 si algun monstruo boca arriba del rival tiene una estadistica por encima y la
## otra por debajo de la mejor de p (_jzf_max(p)[0]); la posicion de defensa
## (bit 0 de +6) intercambia ATK y DEF.
func f5b4b90(at: int) -> int:
	var p := _jzf_p(at)
	var best := _jzf_max(p)[0]
	for z in range(5):
		var obj := JoeyMem.zone(1 - p, z)
		if m.u32(obj) & 0xfff and m.u8(obj + 6) & 2:
			var stats := _jzf_stats(1 - p, z)
			var first := stats[1] if m.u8(obj + 6) & 1 else stats[0]
			var second := stats[0] if m.u8(obj + 6) & 1 else stats[1]
			if best < first and second < best:
				return 1
	return 0

## 1 si 5b4890 y alguna carta de la mano de p es toon (5675f0). _unused no se usa.
func f5b4c90(at: int, _unused: int) -> int:
	if f5b4890(at) != 0:
		var p := _jzf_p(at)
		for z in range(m.u8(JoeyMem.pl(p) + 8)):
			if f5675f0(m.u16(0xa56434 + p * 0xd44 + z * 4) & 0xfff) != 0:
				return 1
	return 0

## Si el rival no tiene 0x3ca en juego: 1 si algun monstruo suyo en posicion de
## ataque (bit 0 de +6 sin poner) tiene ATK (56f690) menor que el mejor valor de
## p (5affd0).
func f5b4d40(at: int) -> int:
	var p := _jzf_p(at)
	if f5709d0(1 - p, 0x3ca) == 0:
		var best := _s32(f5affd0(p, p, 0xffffffff, 1, 0))
		for z in range(5):
			var obj := JoeyMem.zone(1 - p, z)
			if m.u32(obj) & 0xfff and m.u8(obj + 6) & 1 == 0:
				if _s32(f56f690(1 - p, z)) < best:
					return 1
	return 0

## 1 si 5b4890 y 569d90(el rival, 0, 1) > 0. _unused no se usa.
func f5b4df0(at: int, _unused: int) -> int:
	return int(f5b4890(at) != 0 and _s32(f569d90(1 - _jzf_p(at), 0, 1)) > 0)

## 1 si el rival tiene mas de una zona de monstruo libre (56a000 > 1).
func f5b4e30(at: int) -> int:
	return int(_s32(f56a000(1 - _jzf_p(at))) > 1)

## 1 si el rival esta por debajo de 501 LP o p por encima de 1500.
func f5b4e60(at: int) -> int:
	var p := _jzf_p(at)
	return int(_jzf_lp(1 - p) < 501 or _jzf_lp(p) > 1500)

## 1 si 5b4890 y p tiene mas de 5 cartas en la mano (P_HAND_N). _unused no se usa.
func f5b4ec0(at: int, _unused: int) -> int:
	return int(f5b4890(at) != 0 and m.u8(JoeyMem.pl(_jzf_p(at)) + 8) > 5)

## Suma las copias en juego de 0x4ce y 0x15b: 0 si alcanzan el umbral (1 con la
## carta en el campo, 0 en la mano); si no, 1 si 5afe90(p) < 0.
func f5b4f10(at: int) -> int:
	var p := _jzf_p(at)
	var n := _s32(f569c50(p, 0x4ce)) + _s32(f569c50(p, 0x15b))
	if n >= int(m.u8(at + 2) & 0x3e < 21):
		return 0
	return int(_s32(f5afe90(p)) < 0)

## 1 si 5b4890 y 569bf0(el rival, 10) > 0. _unused no se usa.
func f5b4f70(at: int, _unused: int) -> int:
	return int(f5b4890(at) != 0 and _s32(f569bf0(1 - _jzf_p(at), 10)) > 0)

## 1 si 599e30(p, id de la carta del descriptor, 0) > 0.
func f5b4fb0(at: int) -> int:
	return int(_s32(f599e30(_jzf_p(at), f4022e0(m.u16(at)), 0)) > 0)

## Bit 0x1000000 de las banderas de p (pl + 0x6d0).
func f5b4fe0(at: int) -> int:
	return (m.u32(0xa56430 + _jzf_p(at) * 0xd44) >> 24) & 1

## 1 si el campo de 12 bits de pl(p) + 0x5b4 esta vacio.
func f5b5010(at: int) -> int:
	return int(m.u32(0xa56314 + _jzf_p(at) * 0xd44) & 0xfff == 0)

## 5b5010 si el descriptor no trae los bits 0x30 en at+3; si los trae, 1.
## _unused no se usa.
func f5b5040(at: int, _unused: int) -> int:
	return f5b5010(at) if m.u8(at + 3) & 0x30 == 0 else 1

## 1 si 5b3d30(p) (peligro) o 5afe90(p) < 0.
func f5b5060(at: int) -> int:
	var p := _jzf_p(at)
	return int(f5b3d30(p) != 0 or _s32(f5afe90(p)) < 0)

## Como 5b5060 y ademas 1 si el rival tiene mas de 2 monstruos.
func f5b50a0(at: int) -> int:
	var p := _jzf_p(at)
	return int(f5b3d30(p) != 0 or _s32(f5afe90(p)) < 0 or _s32(f569d50(1 - p)) > 2)

## 1 si 5afe90(p) < 0.
func f5b5100(at: int) -> int:
	return int(_s32(f5afe90(_jzf_p(at))) < 0)

## 1 si 56a200(rival, -1) > 0, p no lleva la bandera 0x20000 y alguna carta de la
## mano (402690 != 0, 567a00 == 0) tiene nivel (4026c0 & 0xffff) 5 o 6, o 7 o mas
## si p ya tiene monstruos.
func f5b5120(at: int) -> int:
	var p := _jzf_p(at)
	if _s32(f56a200(1 - p, 0xffffffff)) > 0 and m.u32(0xa56430 + p * 0xd44) & 0x20000 == 0:
		for z in range(m.u8(JoeyMem.pl(p) + 8)):
			var index := m.u16(0xa56434 + p * 0xd44 + z * 4) & 0xfff
			if f402690(index) != 0 and f567a00(index) == 0 and f4026c0(index) & 0xffff > 4:
				if f4026c0(index) & 0xffff < 7 or f569d50(p) != 0:
					return 1
	return 0

## 1 si el rival tiene menos monstruos que p.
func f5b5230(at: int) -> int:
	var p := _jzf_p(at)
	var other := _s32(f569d50(1 - p))
	return int(other < _s32(f569d50(p)))

## 1 si p tiene mas de un monstruo.
func f5b5270(at: int) -> int:
	return int(_s32(f569d50(_jzf_p(at))) > 1)

## 1 si algun monstruo boca arriba del rival tiene ATK (56f690) > 0x707 (1799).
func f5b5290(at: int) -> int:
	var p := _jzf_p(at)
	for z in range(5):
		var obj := JoeyMem.zone(1 - p, z)
		if m.u32(obj) & 0xfff and m.u8(obj + 6) & 2 and _s32(f56f690(1 - p, z)) > 0x707:
			return 1
	return 0

## Prueba la eleccion en curso (f40cab0 da su direccion; el indice son los 12 bits
## bajos de la entrada) contra 5af5a0(p, ...) y el mejor valor del rival.
## Si el ATK (4027b0) del elegido supera 0x6a4 (1700), 1 cuando alcanza al mejor
## del rival (<= si inclusive, < si no). Si no, 1 solo si la carta es de tipo 1
## (402740) y 567620(index, -1) == 0.
func _jzf_choose(at: int, inclusive: bool) -> int:
	var p := _jzf_p(at)
	if _s32(f5af5a0(p, m.u16(at), 0)) < 0:
		return 0
	var chosen := m.u32(f40cab0()) & 0xfff
	var other := _jzf_max(1 - p)
	if f4027b0(chosen) & 0xffff > 0x6a4:
		var best := maxi(other[0], other[1])
		var attack := f4027b0(chosen) & 0xffff
		if best <= attack if inclusive else best < attack:
			return 1
	return int(s16(f402740(chosen)) == 1 and f567620(chosen, 0xffffffff) == 0)

## Variante de _jzf_choose con comparacion estricta y una condicion final
## distinta: si el ATK del elegido no supera al mejor del rival, solo sigue si la
## carta es de tipo 1 y 567620(index, -1) == 0. Devuelve 1 si el bit 12 de la
## entrada (propietario) es p o 5ae8f0(index) == 0.
func f5b5300(at: int) -> int:
	var p := _jzf_p(at)
	if _s32(f5af5a0(p, m.u16(at), 0)) < 0:
		return 0
	var entry := m.u32(f40cab0())
	var index := entry & 0xfff
	var other := _jzf_max(1 - p)
	var accepted := false
	if f4027b0(index) & 0xffff > 0x6a4:
		accepted = maxi(other[0], other[1]) < f4027b0(index) & 0xffff
	if not accepted and (s16(f402740(index)) != 1 or f567620(index, 0xffffffff) != 0):
		return 0
	return int(p == ((entry >> 12) & 1) or f5ae8f0(index) == 0)

## _jzf_choose con comparacion estricta (inclusive = false).
func f5b53e0(at: int) -> int:
	return _jzf_choose(at, false)

## Compara la eleccion en curso del rival con la de p.
## best arranca en el mayor de ATK/DEF (4027b0/402800) de la carta elegida por el
## rival (si puede elegir) y se sube al mejor valor de _jzf_max(rival) si hace
## falta. Con eleccion de p: 1 si su ATK supera 0x6a4 y best no supera su DEF, o
## si la carta es de tipo 1 (402740).
func f5b5490(at: int) -> int:
	var p := _jzf_p(at)
	var best := 0
	if _s32(f5af5a0(1 - p, m.u16(at), 0)) >= 0:
		var selected := m.u32(f40cab0()) & 0xfff
		var defense := f402800(selected) & 0xffff
		var attack := f4027b0(selected) & 0xffff
		best = (f4027b0(selected) if defense < attack else f402800(selected)) & 0xffff
	if _s32(f5af5a0(p, m.u16(at), 0)) >= 0:
		var index := m.u32(f40cab0()) & 0xfff
		var other := _jzf_max(1 - p)
		if best <= maxi(other[0], other[1]):
			best = maxi(other[0], other[1])
		if f4027b0(index) & 0xffff > 0x6a4 and best <= f402800(index) & 0xffff:
			return 1
		if s16(f402740(index)) == 1:
			return 1
	return 0

## _jzf_choose con comparacion inclusiva (inclusive = true).
func f5b55a0(at: int) -> int:
	return _jzf_choose(at, true)

## Con mas de 2000 LP, recorre la tabla 0x5dd4c0 (hasta la fila de id 0x443)
## buscando una carta de tipo 0x16 (4025d0) para la que 56cbd0(rival, id) != 0 y
## el predicado de la fila acepte el descriptor copiado en local (20 bytes, con
## el id de la fila via 402460 en +0). Si la encuentra, guarda el indice en
## 0xa579a4 y devuelve 1.
func f5b5650(at: int) -> int:
	var local := m.local(20)
	m.copy(local, at, 20)
	if _jzf_lp(_jzf_p(at)) > 2000:
		var table := 0x5dd4c0
		while true:
			m.set_u16(local, f402460(m.u16(table)))
			if s16(f4025d0(m.u32(local))) == 0x16 and f56cbd0(1 - _jzf_p(at), f4022e0(m.u32(local))) != 0:
				if _jzf_pred(m.u32(table + 4), local) != 0:
					m.set_u16(0xa579a4, m.u16(local))
					return 1
			table += 8
			if s16(m.u16(table)) == 0x443:
				break
	return 0

## Si el rival tiene monstruos: best = mayor ATK (56f690) de los monstruos de p
## en posicion de ataque. Despues, 1 si algun monstruo rival en ataque cumple
## DEF < best <= ATK (_jzf_stats).
func f5b5720(at: int) -> int:
	var p := _jzf_p(at)
	if _s32(f569d50(1 - p)) > 0:
		var best := 0
		for z in range(5):
			var obj := JoeyMem.zone(p, z)
			if m.u32(obj) & 0xfff and m.u8(obj + 6) & 1 == 0:
				if best <= _s32(f56f690(p, z)):
					best = _s32(f56f690(p, z))
		for z in range(5):
			var obj := JoeyMem.zone(1 - p, z)
			if m.u32(obj) & 0xfff and m.u8(obj + 6) & 1 == 0:
				var stats := _jzf_stats(1 - p, z)
				if best <= stats[0] and stats[1] < best:
					return 1
	return 0

## 1 si el mejor valor del rival (maxi de _jzf_max(1 - p)) esta a la vez por
## encima de la primera estadistica de p y por debajo de la segunda.
func f5b5830(at: int) -> int:
	var p := _jzf_p(at)
	var other := _jzf_max(1 - p)
	var own := _jzf_max(p)
	var best := maxi(other[0], other[1])
	return int(best >= own[0] and best < own[1])

## 1 si el rival tiene 2 o mas cartas en la mano y (5b0420(rival) >= 0 o p tiene
## 0x40e).
func f5b58b0(at: int) -> int:
	var p := _jzf_p(at)
	return int(m.u8(JoeyMem.pl(1 - p) + 8) >= 2 and (_s32(f5b0420(1 - p)) >= 0 or f5699a0(p, 0x40e) != 0))

## 1 si 5b0420(rival) >= 0.
func f5b5920(at: int) -> int:
	return int(_s32(f5b0420(1 - _jzf_p(at))) >= 0)

## 0 si el rival no tiene mas LP que p. Con el rival por delante: z = 5b0150(...);
## si z lleva 0x290 (56d660) se prueba la siguiente; 1 si al final z >= 0 y su ATK
## (56f690) supera 0x5db (1499).
func f5b5950(at: int) -> int:
	var p := _jzf_p(at)
	if _jzf_lp(1 - p) <= _jzf_lp(p):
		return 0
	var z := _s32(f5b0150(at, p, 0xffffffff, 0))
	if f56d660(p, z, 0x290) != 0:
		z = _s32(f5b0150(at, p, z, 0))
	return int(z >= 0 and _s32(f56f690(p, z)) > 0x5db)

## 1 si 5699a0(p, 0x51) > 0.
func f5b5a00(at: int) -> int:
	return int(_s32(f5699a0(_jzf_p(at), 0x51)) > 0)

## 1 si hay objetivo (5b0150) y su ATK supera 0x513 (1299).
func f5b5a20(at: int) -> int:
	var p := _jzf_p(at)
	var z := _s32(f5b0150(at, p, 0xffffffff, 0))
	return int(z >= 0 and _s32(f56f690(p, z)) > 0x513)

## Igual que 5b5a20 pero con el rival (p = 1 - jugador del descriptor).
func f5b5a60(at: int) -> int:
	var p := 1 - _jzf_p(at)
	var z := _s32(f5b0150(at, p, 0xffffffff, 0))
	return int(z >= 0 and _s32(f56f690(p, z)) > 0x513)

## 1 si 5b4890 y 5b5a20. _unused no se usa.
func f5b5ab0(at: int, _unused: int) -> int:
	return int(f5b4890(at) != 0 and f5b5a20(at) != 0)

## 1 si los LP del rival no superan 500 por monstruo de p o 5ae9c0(p, -1, 0) >= 0.
func f5b5af0(at: int) -> int:
	var p := _jzf_p(at)
	return int(_jzf_lp(1 - p) <= _s32(f569d50(p)) * 500 or _s32(f5ae9c0(p, 0xffffffff, 0)) >= 0)

## 1 si 5afe90(p) < 1.
func f5b5b60(at: int) -> int:
	return int(_s32(f5afe90(_jzf_p(at))) < 1)

## 1 si 59dd20(at, p) == 0.
func f5b5b80(at: int) -> int:
	return int(f59dd20(at, _jzf_p(at)) == 0)

## 1 si el rival esta por debajo de 0x4b1 (1201) LP o p tiene mas de 2 monstruos.
func f5b5ba0(at: int) -> int:
	var p := _jzf_p(at)
	return int(_jzf_lp(1 - p) < 0x4b1 or _s32(f569d50(p)) > 2)

## Con mas de un monstruo propio y eleccion disponible: 1 si la carta elegida
## (f40cab0) es jugable (567990) y no es la del propio descriptor (m.u16(at)).
func f5b5bf0(at: int) -> int:
	var p := _jzf_p(at)
	if _s32(f569d50(p)) > 1 and _s32(f5af5a0(p, m.u16(at), 0)) >= 0:
		var index := m.u32(f40cab0()) & 0xfff
		return int(f567990(index) != 0 and index != m.u16(at))
	return 0

## 1 si 5a0dd0(p), p puede usar la zona del descriptor ((at+2 >> 1) & 31) segun
## 56b730 y algun monstruo rival tiene una estadistica entre 1000 y 1999
## (999 < valor < 2000, con DEF si esta en defensa).
func f5b5c60(at: int) -> int:
	var p := _jzf_p(at)
	if f5a0dd0(p) != 0 and f56b730(p, (m.u16(at + 2) >> 1) & 31, 1) != 0:
		for z in range(5):
			var obj := JoeyMem.zone(1 - p, z)
			if m.u32(obj) & 0xfff:
				var stats := _jzf_stats(1 - p, z)
				var value := stats[1] if m.u8(obj + 6) & 1 else stats[0]
				if value > 999 and value < 2000:
					return 1
	return 0

## 1 si 5a0dd0(p) y el rival no tiene monstruos.
func f5b5d60(at: int) -> int:
	var p := _jzf_p(at)
	return int(f5a0dd0(p) != 0 and f569d50(1 - p) == 0)

## 1 si 5a0dd0(p) y (el rival no tiene monstruos o 5afe90(p) < 0).
func f5b5da0(at: int) -> int:
	var p := _jzf_p(at)
	return int(f5a0dd0(p) != 0 and (f569d50(1 - p) == 0 or _s32(f5afe90(p)) < 0))

## Avanza al siguiente paso de la maquina en curso: incrementa el byte bajo de
## 0xa579a2.
func _jzf_ai_next() -> void:
	m.set_u8(0xa579a2, m.u8(0xa579a2) + 1)

## Deja la eleccion en el registro que lee el ejecutor (joey_port_w): a57802
## indice, a57804 operacion (se limpian los bits 5-6), a57808 (se limpia su byte
## bajo), a5780a jugador en el byte alto y tipo desde el bit 9, a5780c zona y
## a5780e identidad. `kind` es el grupo de la zona: 0 monstruos, 5 magia/trampa,
## 11 mano.
func _jzf_select(index: int, p: int, z: int, kind: int, operation: int, identity: int) -> void:
	m.set_u16(0xa57808, m.u16(0xa57808) & 0xff)
	m.set_u16(0xa57802, index)
	m.set_u8(0xa5780e, identity)
	m.set_u16(0xa5780a, m.u8(0xa5780a) | ((p & 255) << 8) | ((kind & 127) << 9))
	m.set_u8(0xa5780c, z)
	m.set_u32(0xa57804, (m.u32(0xa57804) & 0xffffff9f) | operation)

## Prueba la fila `row` de una tabla de 8 bytes: si la carta que da 402460 en su
## u16 pasa las comprobaciones, deja la colocacion elegida y devuelve 1.
## - 598c40(p, 5, indice) != 0 la descarta.
## - f402690 distingue monstruo (zonas 0-4) de magia/trampa/campo (zonas 5-10):
##   recorre las zonas de p con esa carta y, si es monstruo, exige boca arriba
##   (bit 1 de +6); valida el descriptor local (57e490 monstruo, 57e160 magia) y
##   el predicado de la fila.
## - Magia/trampa que no esta en el campo: prueba su entrada de la mano
##   (56d340(row)) con 57e220.
func f5b5e00(p: int, row: int) -> int:
	var index := f402460(m.u16(row)) & 0xffff
	if f598c40(p, 5, index) != 0:
		return 0
	var monster := f402690(index) != 0
	var local := m.local(20)
	var zones := range(5) if monster else range(5, 11)
	for z in zones:
		var obj := JoeyMem.zone(p, z)
		var entry := m.u32(obj)
		if entry & 0xfff != index or (monster and m.u8(obj + 6) & 2 == 0):
			continue
		# Descriptor local: indice, jugador | zona << 1 (| 0x1000 si monstruo), identidad << 5.
		m.clear(local, 20)
		m.set_u16(local, index)
		m.set_u16(local + 2, (p & 1) | ((z & 31) << 1) | (0x1000 if monster else 0))
		m.set_u16(local + 4, JoeyMem.ident(entry) << 5)
		var valid := f57e490(local, 0) if monster else f57e160(local, p, p, z)
		if valid != 0 and _jzf_pred(m.u32(row + 4), local) != 0:
			_jzf_select(index, p, z % 5, (z / 5) * 5, 0x1e, JoeyMem.ident(m.u32(obj)))
			return 1
	if not monster:
		var z := _s32(f56d340(p, m.u16(row)))
		if z >= 0:
			var entry := m.u32(0xa56434 + (p & 1) * 0xd44 + z * 4)
			m.clear(local, 20)
			m.set_u16(local, index)
			m.set_u16(local + 2, (p & 1) | 0x16)
			m.set_u16(local + 4, JoeyMem.ident(entry) << 5)
			if f57e220(local, p, z) != 0 and _jzf_pred(m.u32(row + 4), local) != 0:
				_jzf_select(index, p & 1, z, 11, 0x1e, JoeyMem.ident(m.u32(0xa56434 + (p & 1) * 0xd44 + z * 4)))
				return 1
	return 0

## Recorre en orden las filas de 8 bytes de [first, last) y devuelve 1 en la
## primera que 5b5e00 acepta.
func _jzf_scan(p: int, first: int, last: int) -> int:
	var table := first
	while table < last:
		if f5b5e00(p, table) != 0:
			return 1
		table += 8
	return 0

## Deja en el registro de seleccion la colocacion de la carta `hand` de la mano de
## p: identidad de su entrada, zona = hand, tipo 11 (0x1600 = 11 << 9) y en
## a57804 los bits 3-6 = 10 o 11 (11 si defense) mas operation (6 por defecto).
func _jzf_place_hand(p: int, hand: int, index: int, defense: bool, operation: int = 6) -> void:
	var entry := m.u32(0xa56434 + (p & 1) * 0xd44 + hand * 4)
	m.set_u16(0xa57808, m.u16(0xa57808) & 0xff)
	m.set_u16(0xa57802, index)
	m.set_u8(0xa5780e, JoeyMem.ident(entry))
	m.set_u8(0xa5780c, hand)
	m.set_u16(0xa5780a, m.u8(0xa5780a) | ((p & 255) << 8) | 0x1600)
	m.set_u16(0xa57804, (m.u16(0xa57804) & 0xff87) | ((10 + int(defense)) * 8) | operation)

## Joey 5b62f0: maquina principal de decision (pasos en el byte bajo de 0xa579a2).
## Paso 0: escanea 0x5dd3c8..0x5dd4c0; si un predicado acepta, devuelve 0; si no,
##   avanza.
## Pasos 0-1: si p puede usar 0x1a8 (570a10, 56d2c0 y 599e30 > 0), marca el
##   bloqueo 0x8000 de los avisos (0xa55c95 |= 0x80), arma la carta (59d040,
##   575a10), escribe el comando 0x4e0000 con la carta, el turno en el bit 31 y la
##   identidad, y vuelve el paso a 0. Si no, avanza.
## Pasos 0-2: recorre la mano; para los ids especiales (0x546, 0x17a, 0x34d y
##   0x5ea-0x5ef, o 0x5f0 si el rival no tiene 56cdc0), si 5aae00 da opciones,
##   decide la posicion (defensa por defecto; el bit 0x400 la cambia y 0x800 manda
##   evaluar 5ae270) y coloca con _jzf_place_hand.
## Otro paso: termina (1). Si no coloco nada, avanza y devuelve 1.
func f5b62f0() -> int:
	var turn := m.u8(JoeyMem.TURN)
	var p := turn & 1
	var step := m.u8(0xa579a2)
	if step == 0:
		if _jzf_scan(p, 0x5dd3c8, 0x5dd4c0) != 0:
			return 0
		_jzf_ai_next()
	elif step != 1 and step != 2:
		return 1
	if step in [0, 1]:
		if f570a10(p, f402460(0x1a8)) != 0 and f56d2c0(p, 0x1a8) != 0 and _s32(f599e30(p, 0x1a8, 0)) > 0:
			var hand := _s32(f56d340(p, 0x1a8))
			m.set_u8(0xa55c95, m.u8(0xa55c95) | 0x80)
			f59d040(p)
			f575a10(p, hand)
			# El segundo argumento de ba860 sigue en la pila tras el getter de IntID.
			var identity := JoeyMem.ident(m.u32(0xa56434 + p * 0xd44 + hand * 4))
			f5ba860((f402460(0x1a8) & 0xffff) | (turn << 31) | 0x4e0000, identity)
			m.set_u8(0xa579a2, 0)
			return 0
		_jzf_ai_next()
	for hand in range(m.u8(JoeyMem.pl(p) + 8)):
		var index := m.u32(0xa56434 + p * 0xd44 + hand * 4) & 0xfff
		var id := f4022e0(index) & 0xffff
		var special := id in [0x546,0x17a,0x34d] or (id > 0x5e9 and (id < 0x5f0 or (id == 0x5f0 and f56cdc0(1 - p) == 0)))
		if special:
			var options := f5aae00(p, index)
			if options != 0:
				var defense := 1
				if options & 0x400:
					defense = 0 if options & 0x800 == 0 else f5ae270(p, index, 1, 0)
				_jzf_place_hand(p, hand, index, defense != 0)
				return 0
	_jzf_ai_next()
	return 1

## Escanea la tabla 0x5dd4c0..0x5dd850.
func f5b6630(p: int) -> int:
	return _jzf_scan(p, 0x5dd4c0, 0x5dd850)

## Escanea la tabla 0x5dd850..0x5dd858 (una sola fila).
func f5b6660(p: int) -> int:
	return _jzf_scan(p, 0x5dd850, 0x5dd858)

## Escanea 0x5dd858..0x5dd8d0 y, si no elige, repasa los monstruos de p.
## Boca abajo (sin el bit 1 de +6) y con 570a70: actua sobre la zona (5ad960) si
## el id pide voltear: siempre 0x231/0x2fa; con monstruos rivales 0x21c/500/
## 0x259/0x280; 0x53/0xdf si 56aa50(rival, 0) + 56a880(rival) > 0; 0x249/0x5f1 si
## 56a320(rival, 0, 0, 1) > 1; 0x24e si la mano de p tiene menos de 5; 0x48b/0x452
## si 5afe90(p) < 0; 0x4e7 si 569bf0(rival, 7) > 0; 0x53a si algun monstruo rival
## es de nivel 4 (4026c0).
## Boca arriba: cambia de posicion (575210) si 0x5e esta en defensa o 0x77 en
## ataque y el rival tiene monstruos.
func f5b6690(p: int) -> int:
	if _jzf_scan(p, 0x5dd858, 0x5dd8d0) != 0:
		return 1
	for z in range(5):
		var obj := JoeyMem.zone(p, z)
		var index := m.u32(obj) & 0xfff
		if f56b5a0(p, z) == 0:
			continue
		if m.u16(obj + 6) & 2 == 0 and f570a70(p) != 0:
			var id := f4022e0(index) & 0xffff
			var flip := false
			match id:
				0x231, 0x2fa: flip = true
				0x21c, 500, 0x259, 0x280: flip = _s32(f569d50(1 - p)) > 0
				0x53, 0xdf: flip = _s32(f56aa50(1 - p, 0)) + _s32(f56a880(1 - p)) > 0
				0x249, 0x5f1: flip = _s32(f56a320(1 - p, 0, 0, 1)) > 1
				0x24e: flip = m.u8(JoeyMem.pl(p) + 8) < 5
				0x48b, 0x452: flip = _s32(f5afe90(p)) < 0
				0x4e7: flip = _s32(f569bf0(1 - p, 7)) > 0
				0x53a:
					for other in range(5):
						var rival := JoeyMem.zone(1 - p, other)
						if m.u32(rival) & 0xfff and m.u8(rival + 6) & 2 and s16(f4026c0(m.u16(rival) & 0xfff)) == 4:
							flip = true
			if flip:
				f5ad960(p, z)
				return 1
		if m.u16(obj + 6) & 2:
			var id := s16(f4022e0(index))
			if (m.u16(obj + 6) & 1 and id == 0x5e) or (m.u16(obj + 6) & 1 == 0 and id == 0x77):
				if f569d50(1 - p) != 0:
					f575210(p, z, 0, 0, 1)
					return 1
	return 0

## Joey 5b69d0: maquina de colocacion de magias/trampas y monstruos de ritual.
## Paso 0: escanea 0x5dd8d0..0x5dd980; si acepta, devuelve 0; si no, avanza.
## Paso 1: recorre la mano desde 0xa579a1. Acepta una carta si 570a10 y 5b0380 dan
##   distinto de 0 y 5685c0 == 0, su tipo (4025d0) es 21, o 22 con subtipo 5
##   (402700) o con 0x49c en juego, y la entrada pertenece a p (bit 12). Coloca si
##   el id no es 0x49b, y siempre el 0x136: escribe el registro con la operacion
##   0x26. Cada vuelta avanza el cursor; al agotar la mano avanza de paso y
##   devuelve 0.
## Paso 2: recorre la mano y coloca los ids 0x2d6-0x2d8 o 0x2fe que 5aee70 acepte,
##   con la misma decision de posicion que 5b62f0; despues avanza y termina (1).
## Otro paso: 1.
func f5b69d0() -> int:
	var p := m.u8(JoeyMem.TURN) & 1
	var step := m.u8(0xa579a2)
	if step == 0:
		if _jzf_scan(p, 0x5dd8d0, 0x5dd980) != 0:
			return 0
		_jzf_ai_next()
	elif step != 1:
		if step == 2:
			for hand in range(m.u8(JoeyMem.pl(p) + 8)):
				var index := m.u32(0xa56434 + p * 0xd44 + hand * 4) & 0xfff
				var id := f4022e0(index) & 0xffff
				if id > 0x2d5 and (id < 0x2d9 or id == 0x2fe) and f5aee70(p, index, 1) != 0:
					var options := f5aae00(p, index)
					if options != 0:
						var defense := 1
						if options & 0x400:
							defense = 0 if options & 0x800 == 0 else f5ae270(p, index, 1, 0)
						_jzf_place_hand(p, hand, index, defense != 0)
						return 0
			_jzf_ai_next()
		return 1
	while m.u8(0xa579a1) < m.u8(JoeyMem.pl(p) + 8):
		var hand := m.u8(0xa579a1)
		var index := m.u16(0xa56434 + p * 0xd44 + hand * 4) & 0xfff
		if f570a10(p, index) != 0 and f5b0380(p, index) != 0 and f5685c0(index) == 0:
			var kind := s16(f4025d0(index))
			var accepted := kind == 21 or (kind == 22 and (s16(f402700(index)) == 5 or f5699c0(0x49c) != 0))
			if ((m.u32(0xa56434 + p * 0xd44 + hand * 4) >> 12) & 1) != p:
				accepted = false
			var id := s16(f4022e0(index))
			if id == 0x136 or (id != 0x49b and accepted):
				m.set_u16(0xa57808, m.u16(0xa57808) & 0xff)
				m.set_u16(0xa57802, index)
				m.set_u8(0xa5780e, JoeyMem.ident(m.u32(0xa56434 + p * 0xd44 + hand * 4)))
				m.set_u16(0xa5780a, m.u8(0xa5780a) | (p << 8) | 0x1600)
				m.set_u8(0xa5780c, hand)
				m.set_u32(0xa57804, (m.u32(0xa57804) & 0xffffffa7) | 0x26)
				return 0
		m.set_u8(0xa579a1, m.u8(0xa579a1) + 1)
	_jzf_ai_next()
	return 0

## Emite el comando 0x52 con el jugador del turno en el bit 15 y termina (1).
func f5b6e10() -> int:
	f5b9170((m.u16(JoeyMem.TURN) << 15) | 0x52, 0, 0, 0)
	return 1

## Decision de voltear el monstruo z de p (la usan las colocaciones con tributos).
## 0 si la zona no se puede tocar (56b5a0) o mirar (570a70), si esta boca arriba o
## si 567620(index, 0) == 0. Si no, por id: 0x24e si la mano tiene menos de 6;
## 0x53/0xdf si 56aa50(rival, 0) + 56a880(rival) != 0; 0x249 si 56a320(rival, 0,
## 0, 1) > 1; 500/0x21c/0x259/0x280 si el rival tiene monstruos; 0x48b/0x452 si
## 5afe90(p) < 0; el resto, 1.
func f5b6e40(z: int) -> int:
	var p := m.u8(JoeyMem.TURN) & 1
	if f56b5a0(p, z) == 0 or f570a70(p) == 0:
		return 0
	var obj := JoeyMem.zone(p, z)
	var index := m.u32(obj) & 0xfff
	if m.u8(obj + 6) & 2 or f567620(index, 0) == 0:
		return 0
	var id := f4022e0(index) & 0xffff
	match id:
		0x24e: return int(m.u8(JoeyMem.pl(p) + 8) < 6)
		0x53, 0xdf: return int(_s32(f56aa50(1 - p, 0)) + _s32(f56a880(1 - p)) != 0)
		0x249: return int(_s32(f56a320(1 - p, 0, 0, 1)) > 1)
		500, 0x21c, 0x259, 0x280: return int(f569d50(1 - p) != 0)
		0x48b, 0x452: return int(_s32(f5afe90(p)) < 0)
	return 1

## Coloca la carta `hand` de p pagando tributos:
## - Si 570a70(p) == 0, defense pasa a 1 (a 5ad740 se le pasa int(defense == 0)).
## - Nivel (4026c0) 0: termina (1).
## - Nivel 1-4: destino, la zona libre (56a030).
## - Nivel 5-6: un tributo de 5aece0 (jugador en el byte 0, zona en el 1). Si es
##   propio y 5b6e40 lo pide, actua sobre esa zona (5ad960) y devuelve 0. El
##   destino es la zona del tributo si es propia y 569e10 la admite; si no, la
##   libre.
## - Nivel 7+: dos tributos, con la misma decision para cada uno; el destino es
##   la zona propia que 569e10 admita, o la libre.
## Si no hay destino (56a030 < 0) termina (1). Coloca con 5ad740, avisa 0x11 con
## 579930 y termina (1). El tributo empaqueta zona (bits 0-3), jugador (bit 4) y
## la marca 0x80; con dos, cada uno ocupa un byte del u16.
func f5b6ff0(p: int, hand: int, defense: int) -> int:
	var index := m.u16(0xa56434 + (p & 1) * 0xd44 + hand * 4) & 0xfff
	if f570a70(p) == 0:
		defense = 1
	var level := f4026c0(index) & 0xffff
	if level == 0:
		return 1
	var tribute := 0
	var dest: int
	if level <= 4:
		dest = f56a030(p)
	elif level <= 6:
		var ref := f5aece0(p, 0xffffffff, index, 0) & 0xffffffff
		if ref == 0xffffffff:
			return 1
		var owner := ref & 255
		var z := (ref >> 8) & 255
		if owner == p and f5b6e40(z) != 0:
			f5ad960(p, z)
			return 0
		dest = z if owner == p and f569e10(p, z) != 0 else f56a030(p)
		if _s32(dest) < 0:
			return 1
		tribute = ((owner << 4) | z | 0x80) & 0xffffffff
	else:
		var ref := f5aece0(p, 0xffffffff, index, 0) & 0xffffffff
		var ref2 := f5aece0(p, ref, index, 0) & 0xffffffff
		if ref == 0xffffffff or ref2 == 0xffffffff:
			return 1
		var owner := ref & 255
		var z := (ref >> 8) & 255
		var owner2 := ref2 & 255
		var z2 := (ref2 >> 8) & 255
		if owner == p and f5b6e40(z) != 0:
			f5ad960(owner, z)
			return 0
		if owner2 == p and f5b6e40(z2) != 0:
			f5ad960(owner2, z2)
			return 0
		if owner == p and f569e10(p, z) != 0:
			dest = z
		elif owner2 == p and f569e10(p, z2) != 0:
			dest = z2
		else:
			dest = f56a030(p)
		if _s32(dest) < 0:
			return 1
		tribute = (((((ref2 & 255) | 0xf8) << 4 | z2) & 255) << 8) | ((((ref & 255) | 0xf8) << 4) & 255) | z
	f5ad740(p, hand, dest, tribute, int(defense == 0))
	f579930(p, 0x11, 1)
	return 1

## Se puede invocar: 5ae390 (LP altos), sin la bandera 0x20000 de p y con 570a70
## o 570ac0.
func _jzf_can_summon(p: int) -> bool:
	return f5ae390(p) != 0 and m.u32(0xa56430 + (p & 1) * 0xd44) & 0x20000 == 0 and (f570a70(p) != 0 or f570ac0(p) != 0)

## Joey 5b72a0: maquina de invocacion (pasos en el byte bajo de 0xa579a2).
## Paso 0: si el contador de turno (0xa577f8) es 0, termina (1). Si no puede
##   invocar o el rival tiene 0x15b (569820 > 0), avanza y devuelve 0. Elige con
##   5b1360: con 5b08b0 != 0 prueba el modo 0 y si no el -1; si la eleccion es -1
##   repite con el modo -1. Coloca con 5b6ff0; si no se coloco, devuelve 0.
## Paso 1: si 5b08b0 != 0, termina (1); si no, limpia el byte bajo de 0xa579a0
##   (indice de manejador) y sigue.
## Paso 2: si 5b6690 elige algo, reinicia el paso y devuelve 0.
## Paso 3: si 5b6630 elige algo, reinicia el paso y devuelve 0.
## Paso 4: si no puede invocar, avanza y devuelve 0. Elige con 5b16c0; sin carta o
##   si 5ae270(p, index, 0, 0) != 0, termina (1); si 5b6ff0 no la coloca, devuelve
##   0; si la coloca, deja el paso en 1.
## Otro paso: 1. Si nada termino: avanza y devuelve 0.
func f5b72a0() -> int:
	var p := m.u32(JoeyMem.TURN) & 1
	match m.u8(0xa579a2):
		0:
			if m.u16(0xa577f8) == 0:
				return 1
			if not _jzf_can_summon(p) or _s32(f569820(1 - p, 0x15b, 0xffffffff)) > 0:
				_jzf_ai_next()
				return 0
			var hand: int
			if _s32(f5ae9c0(p, 0xffffffff, 1)) < 0:
				hand = _s32(f5b1360(p, 0)) if f5b08b0(p) != 0 else _s32(f5b1360(p, 0xffffffff))
				if hand == -1:
					hand = _s32(f5b1360(p, 0xffffffff))
			else:
				hand = _s32(f5b1360(p, 1))
				if hand == -1:
					hand = _s32(f5b1360(p, 0xffffffff))
			if hand >= 0 and f5b6ff0(p, hand, 0) == 0:
				return 0
		1:
			if f5b08b0(p) != 0:
				return 1
			m.set_u16(0xa579a0, m.u16(0xa579a0) & 0xff)
		2:
			if f5b6690(p) != 0:
				m.set_u16(0xa579a2, m.u16(0xa579a2) & 0xff00)
				return 0
		3:
			if f5b6630(p) != 0:
				m.set_u16(0xa579a2, m.u16(0xa579a2) & 0xff00)
				return 0
		4:
			if not _jzf_can_summon(p):
				_jzf_ai_next()
				return 0
			var hand := _s32(f5b16c0(p))
			if hand < 0:
				return 1
			var index := m.u32(0xa56434 + p * 0xd44 + hand * 4) & 0xfff
			if f5ae270(p, index, 0, 0) != 0:
				return 1
			if f5b6ff0(p, hand, 0) == 0:
				return 0
			m.set_u16(0xa579a2, (m.u16(0xa579a2) & 0xff01) | 1)
			return 0
		_: return 1
	_jzf_ai_next()
	return 0

## Joey 5b75a0: un unico paso (0): si puede invocar, elige con 5b16c0 (sin carta
## avanza y devuelve 0) y coloca con 5b6ff0 y la decision de 5ae270; si no se
## coloco, devuelve 0. Despues avanza y devuelve 0. Con otro paso, 1.
func f5b75a0() -> int:
	var p := m.u32(JoeyMem.TURN) & 1
	if m.u8(0xa579a2) != 0:
		return 1
	if _jzf_can_summon(p):
		var hand := _s32(f5b16c0(p))
		if hand < 0:
			_jzf_ai_next()
			return 0
		var index := m.u32(0xa56434 + p * 0xd44 + hand * 4) & 0xfff
		if f5b6ff0(p, hand, f5ae270(p, index, 0, 0)) == 0:
			return 0
	_jzf_ai_next()
	return 0

## Joey 5b76c0: ataques y cambios de posicion guiados por la mascara 0xa579ac.
## Paso 0: si 5b6690 no elige, limpia el byte 1 de 0xa579a0 y avanza.
## Paso 1: por cada zona 0-4 llama a 5b77f0 con use_rules = 0; si alguna actua,
##   termina (0). Despues avanza.
## Paso 2: si 5b6690 no elige, avanza.
## Otro paso: 1.
func f5b76c0() -> int:
	var p := m.u8(JoeyMem.TURN) & 1
	match m.u8(0xa579a2):
		0:
			if f5b6690(p) == 0:
				m.set_u32(0xa579a0, m.u32(0xa579a0) & 0xffff00ff)
				_jzf_ai_next()
		1:
			while m.u8(0xa579a1) < 5:
				if f5b77f0(p, m.u8(0xa579a1), 0) != 0:
					return 0
				m.set_u8(0xa579a1, m.u8(0xa579a1) + 1)
			_jzf_ai_next()
		2:
			if f5b6690(p) == 0:
				_jzf_ai_next()
		_: return 1
	return 0

## Intenta actuar con el monstruo z de p.
## mode: con use_rules == 0 se refresca la mascara (5b08b0) y vale 0 si la zona
## puede atacar (bit z de 0xa579ac) o -1 si no; con use_rules != 0 es el veredicto
## de 5adec0 (1 = intocable).
## Si la zona se puede tocar (56b5a0):
## - mode 0 y boca abajo: arma la accion 3 sobre la zona (5ad960) si 570a70 y (no
##   hay carta o (570b40 y 569cb0)).
## - mode 0, boca arriba y en defensa: cambia de posicion (575210).
## - mode 1 y en ataque: cambia de posicion.
## Devuelve 1 si actuo.
func f5b77f0(p: int, z: int, use_rules: int) -> int:
	var turn := m.u8(JoeyMem.TURN) & 1
	var mode: int
	if use_rules == 0:
		f5b08b0(turn)
		mode = int((m.u16(0xa579ac) >> (z & 31)) & 1 != 0) - 1
	else:
		mode = _s32(f5adec0(p, z))
	if f56b5a0(p, z) != 0:
		var flags := m.u16(JoeyMem.zone(turn, z) + 6)
		if mode == 0:
			if flags & 2 == 0:
				if f570a70(turn) != 0 and (f5675f0(m.u16(JoeyMem.zone(turn, z)) & 0xfff) == 0 or (f570b40(turn) != 0 and f569cb0(turn) != 0)):
					f5ad960(turn, z)
					return 1
			elif flags & 1:
				f575210(turn, z, 0, 0, 1)
				return 1
		elif mode == 1 and flags & 1 == 0:
			f575210(turn, z, 0, 0, 1)
			return 1
	return 0

## Igual que 5b76c0 pero con el veredicto de 5adec0 (use_rules = 1) y dos pasos:
## 0: si 5b6690 no elige, limpia el byte 1 de 0xa579a0 y avanza; devuelve 0.
## 1: recorre las zonas 0-4 con 5b77f0(p, z, 1) y avanza; devuelve 0.
## Otro paso: 1.
func f5b7960() -> int:
	var p := m.u8(JoeyMem.TURN) & 1
	match m.u8(0xa579a2):
		0:
			if f5b6690(p) == 0:
				m.set_u32(0xa579a0, m.u32(0xa579a0) & 0xffff00ff)
				_jzf_ai_next()
			return 0
		1:
			while m.u8(0xa579a1) < 5:
				if f5b77f0(p, m.u8(0xa579a1), 1) != 0:
					return 0
				m.set_u8(0xa579a1, m.u8(0xa579a1) + 1)
			_jzf_ai_next()
			return 0
	return 1

## Joey 5b7a50: fase de batalla.
## Paso 0: limpia la mascara +0x10 de p (pl + 0x10, los ataques ya hechos). Si
##   5a0dd0(p) o 5b1310(p) dan 0, termina (1). Si 5b6660 elige algo, devuelve 0.
##   Si no, borra la fase de TURN y el paso de PHASE_STEP (0xa577fc).
## Paso 1: despacha la fase (5a4090); si devuelve 0, sigue (0); si no, avanza.
## Paso 2: avisa 0x54 con el jugador y termina (1).
## Otro paso: 0. Si no termino, avanza y devuelve 0.
func f5b7a50() -> int:
	var p := m.u8(JoeyMem.TURN) & 1
	match m.u8(0xa579a2):
		0:
			m.set_u16(0xa55d70 + p * 0xd44, 0)
			if f5a0dd0(p) == 0 or f5b1310(p) == 0:
				return 1
			if f5b6660(p) != 0:
				return 0
			m.set_u16(JoeyMem.TURN, m.u16(JoeyMem.TURN) & 0xff)
			m.set_u16(0xa577fc, m.u16(0xa577fc) & 0xff00)
		1:
			if f5a4090(p) == 0:
				return 0
		2:
			f5b9170((m.u16(JoeyMem.TURN) << 15) | 0x54, 0, 0, 0)
			return 1
		_: return 0
	_jzf_ai_next()
	return 0

## Joey 5b7b50: despacha el manejador del byte 0 de 0xa579a0 (tabla 0x5efb50).
## Termina (1) si p lleva la bandera 0x800000 o el manejador es 0. Si el
## manejador devuelve distinto de 0, conserva los bytes 0 y 3 de 0xa579a0, pasa al
## siguiente (byte 0 + 1) y devuelve 0.
func f5b7b50() -> int:
	var p := m.u8(JoeyMem.TURN) & 1
	var handler := m.u32(0x5efb50 + m.u8(0xa579a0) * 4)
	if m.u32(0xa56430 + p * 0xd44) & 0x800000 or handler == 0:
		return 1
	if int(callv("f%06x" % handler, [])) != 0:
		m.set_u32(0xa579a0, m.u32(0xa579a0) & 0xff0000ff)
		m.set_u8(0xa579a0, m.u8(0xa579a0) + 1)
	return 0

## Joey 5b7bd0: despacha el manejador del byte 0 de 0xa577fe (tabla 0x5efb78).
## Si el u16 de 0xa577fe es 0, reinicia el bloque de 0xa579a0 (0x5b4 bytes). Con
## manejador: si devuelve distinto de 0, limpia el byte 1 de 0xa577fe, pasa al
## siguiente (byte 0 + 1) y devuelve 0. Sin manejador: limpia el byte 0 y termina
## (1).
func f5b7bd0() -> int:
	if m.u16(0xa577fe) == 0:
		f5bddf0(0xa579a0, 0x5b4)
	var handler := m.u32(0x5efb78 + m.u8(0xa577fe) * 4)
	if handler != 0:
		if int(callv("f%06x" % handler, [])) != 0:
			m.set_u32(0xa577fe, m.u32(0xa577fe) & 0xffff00ff)
			m.set_u8(0xa577fe, m.u8(0xa577fe) + 1)
		return 0
	m.set_u32(0xa577fe, m.u32(0xa577fe) & 0xffffff00)
	return 1
