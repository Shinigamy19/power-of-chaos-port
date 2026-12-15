class_name JoeyPortZD
extends JoeyPortZC
## IA nativa, primera parte: 5ae0a0..5b1360. Fuentes C y ASM de Joey_Pc.exe.
##
## Cada funcion conserva en su nombre la direccion de la rutina original (f5ae0a0 es
## FUN_005ae0a0) y trabaja sobre la memoria del ejecutable (JoeyMem) con los mismos
## desplazamientos. El bloque principal es 5ae0a0..5b1360; las primeras rutinas
## (40caa0, 40cc60, 5be190, 57f130) son de apoyo de otros rangos y se usan aqui.


## Auxiliar local: estadisticas de la carta de (p, z) en un local de 12 bytes
## (u16 indice, u8 tipo, u8 atributo, s32 ATK, s32 DEF). mode elige la rutina:
## 0 = 56dd30 (efectivas), 1 = 5add60 (como 56dd30 con la carta boca arriba) y
## 2 = 5addc0 (estimacion de la IA para cartas boca abajo).
func _jzd_stats(p: int, z: int, mode: int = 0) -> int:
	var out := m.local(12)
	if mode == 1:
		f5add60(p, z, out)
	elif mode == 2:
		f5addc0(p, z, out)
	else:
		f56dd30(p, z, out)
	return out


## Auxiliar local: entrada i (u32) de la mano de p en el arreglo base:
## base + p * 0xd44 + 0x6d0 + i * 4. Con base 0xa55d64 coincide con JoeyMem.P_HAND.
func _jzd_hand(base: int, p: int, i: int) -> int:
	return base + (p & 1) * 0xd44 + 0x6d0 + i * 4


## Joey FUN_0040caa0: fija en 0xa582a2 (eleccion de la lista de la mano) el indice dado.
func f40caa0(index: int) -> int:
	m.set_u16(0xa582a2, index)
	return 0


## Joey FUN_0040cc60: fija el orden de la entrada `index` de la lista de la mano
## (< 0x80): conserva los 5 bits bajos de a584a4[index] y pone `value` (8 bits) en el
## byte alto, que es lo que lee 40cc90. Ignora los indices >= 0x80.
func f40cc60(index: int, value: int) -> int:
	if _s32(index) < 0x80:
		var a := 0xa584a4 + _s32(index) * 2
		m.set_u16(a, (m.u8(a) & 31) + (value & 0xffff) * 0x100)
	return 0


## Joey FUN_005be190: valor de la tabla de pares (id u16, valor u16) de
## 0x5efbcc..0x5efc64 para el id de la carta `index`; 3 si el id no esta.
## Con la bandera global 0xa54dae a 0, un valor 0 de la tabla se devuelve como 1.
func f5be190(index: int) -> int:
	var id := f4022e0(index) & 0xffff
	for a in range(0x5efbcc, 0x5efc64, 4):
		if m.u16(a) == id:
			var value := m.u16(a + 2)
			return 1 if m.u8(0xa54dae) == 0 and value == 0 else value
	return 3


## Joey FUN_0057f130: 1 si la mano de p tiene al menos `count` cartas utilizables.
## Descuenta una por carta valida: `exclude` salta un indice (solo la primera vez),
## monster_only exige monstruo, trap_only exige el tipo 0x16 y no_traps no lo
## admite; con 0x49c en juego (5699c0) se descartan las de tipo 0x16. 570be0 decide
## si la carta esta disponible.
func f57f130(p: int, count: int, exclude: int, monster_only: int, trap_only: int) -> int:
	var block := _s32(f5699c0(0x49c))
	for i in range(m.u8(JoeyMem.pl(p) + 8)):
		var a := _jzd_hand(0xa55d64, p, i)
		var index := m.u32(a) & 0xfff
		var valid := exclude != index
		if not valid:
			exclude = 0
		valid = valid and index != 0
		if monster_only != 0 and f402690(index) == 0:
			valid = false
		if trap_only != 0 and (f4025d0(index) & 0xffff) != 0x16:
			valid = false
		if block > 0 and (f4025d0(index) & 0xffff) == 0x16:
			valid = false
		if f570be0(p, a) == 0 and valid:
			count -= 1
	return int(_s32(count) < 1)


## Joey FUN_005ae0a0: evalua un ataque de p con `attack` y `defense` (ATK y DEF de la
## carta) contra el mejor monstruo del rival (5ade40). Devuelve 1 si pasa, 0 si una
## regla lo impide y -1 si queda indefinido (el llamador aplica su reserva).
## Sin monstruos rivales y con sus LP por debajo del ATK total del campo solo pasa
## attack == 0. Los umbrales literales son 999, 0x6a3 (1699), 0x5dc (1500) y 300.
func f5ae0a0(p: int, attack: int, defense: int) -> int:
	attack = _s32(attack)
	defense = _s32(defense)
	var other := 1 - p
	var enemy := _s32(f5ade40(other, -1))
	var own_atk := _s32(f5affd0(p, p, -1, 1, 0))
	var own_def := _s32(f5affd0(p, p, -1, 0, 1))
	if f569d50(other) == 0 and m.u16(JoeyMem.pl(other) + 4) <= _s32(f5b0330(p, p)):
		return int(attack == 0)
	if attack == 0:
		return 1
	if f5699a0(p, 0x590) != 0:
		return 0
	if enemy - attack > 999:
		return 1
	if attack < defense:
		if enemy <= attack and attack > 0x6a3:
			return 0
		if maxi(own_atk, own_def) <= defense and defense > 0x5dc:
			return 1
		if f569d90(other, 1, 0) != 0 and enemy <= attack:
			return 0
	else:
		if enemy <= attack:
			return 0
		if enemy - attack < 301 and m.u16(JoeyMem.pl(p) + 4) > 300:
			return 0
	return ((int(enemy <= attack + 300) - 1) & 2) - 1


## Joey FUN_005ae220: 1 si la carta de `index` se trata aparte en las decisiones:
## 567620 la marca o su id es 0x4db, 0x2df, 0x492 o 0x585.
func f5ae220(index: int) -> int:
	if f567620(index, -1) != 0:
		return 1
	return int((f4022e0(index) & 0xffff) in [0x4db, 0x2df, 0x492, 0x585])


## Joey FUN_005ae270: evalua el ataque de la carta `index` de p con sus valores base
## (4027b0 y 402800) en 5ae0a0 y devuelve el resultado, con `fallback` en lugar de -1.
## Con `condition` 0 aplica los atajos por id: 0x52e/0x531 se rechazan si hay 0x14d
## en juego, las cartas de la lista fija devuelven 0 y las que marca 5ae220, 1.
## Con 0x47f en el campo la condicion se fuerza a 1.
func f5ae270(p: int, index: int, condition: int, fallback: int) -> int:
	if _s32(f5699c0(0x47f)) > 0:
		condition = 1
	var id := f4022e0(index) & 0xffff
	var special := id in [0x4de, 0x2da, 499, 15, 0x77, 0x1ff, 0x455, 0x462,
			0x4d8, 0x534, 0x4e6, 0x536, 0x59a, 0x5f5]
	if id in [0x52e, 0x531] and condition == 0 and f56b220(0x14d) != 0:
		return 0
	if condition == 0:
		if special:
			return 0
		if f5ae220(index) != 0:
			return 1
	var defense := f402800(index) & 0xffff
	var attack := f4027b0(index) & 0xffff
	var result := _s32(f5ae0a0(p, attack, defense))
	return fallback if result == -1 else result


## Joey FUN_005ae390: 1 si los LP de p superan 500 por cada 0x436 en juego.
func f5ae390(p: int) -> int:
	return int(_s32(f5699c0(0x436) * 500) < m.u16(JoeyMem.pl(p) + 4))


## Joey FUN_005ae3e0: veto de la carta `card` (id u16): 1 la descarta como objetivo,
## 0 la admite. Los ids 16-20 (0x10..0x14) se vetan siempre.
## Con mode > 0 se veta una lista fija de ids, 0x452 si 5afe90(p) es positivo y
## 0x23d/0x2f si mode == 1. Con mode >= 2 el match por id consulta los efectos en
## juego (cementerio, 0x52b, 0x148/0x15b del rival...).
func f5ae3e0(p: int, mode: int, card: int) -> int:
	card &= 0xffff
	if card > 15 and card < 21:
		return 1
	if _s32(mode) > 0:
		if card in [0x3f2, 0x403, 0x405, 0x406, 0x420, 0x425, 0x42c,
				0x3f0, 0x29f, 0x2da, 0x3ba, 0x15b, 0x14f, 0x150]:
			return 1
		if card == 0x452 and _s32(f5afe90(p)) > 0:
			return 1
		if card in [0x23d, 0x2f] and mode == 1:
			return 1
	if _s32(mode) < 2:
		return 0
	match card:
		0x1ab: return int(f56a8e0(p, 0x16) == 0)
		0xdf, 0x109, 0x249: return int(f56aa50(1 - p, 0) == 0)
		0x182, 0x18c, 0x18d, 0x1a5, 0x1e7, 0x27a: return int(f5699c0(0x52b) == 0)
		0xf: return int(_s32(f5afe90(p)) > 0)
		0x39, 0x76d: return 1
		0x65: return int(f56a8e0(p, 0x15) == 0)
		0x52e, 0x531:
			if f56b220(0x14d) != 0:
				return 0
			return int(_s32(f56d2c0(p, 0x14d) + f56cbd0(p, 0x14d)) > 0)
		0x4de: return int(f569d90(1 - p, 1, 0) == 0)
		0x27, 0x246:
			var other := 1 - p
			var id := 0x148 if card == 0x27 else 0x15b
			if f5699a0(other, id) != 0:
				return 0
			return int(_s32(f56d2c0(other, id) + f56cbd0(other, id)) > 0)
	return 0


## Joey FUN_005ae8f0: 1 si el id de la carta del indice esta en la lista fija de ids
## que las decisiones tratan aparte (0x414, 0x140, 0x136, 0x2f, 0x12f, 0x138, 0x139,
## 0x23d, 0x1cd, 0x1de, 0x412, 0x463, 0x454, 0x456, 0x45a-0x45d, 0x45f, 0x460,
## 0x4da, 0x4e9 y 0x57d).
func f5ae8f0(index: int) -> int:
	return int((f4022e0(index) & 0xffff) in [0x414, 0x140, 0x136, 0x2f,
			0x12f, 0x138, 0x139, 0x23d, 0x1cd, 0x1de, 0x412, 0x463,
			0x454, 0x456, 0x45a, 0x45b, 0x45c, 0x45d, 0x45f, 0x460,
			0x4da, 0x4e9, 0x57d])


## Control de la zona z de q por parte de p: 56a140, o 56a0d0 (56a140 salvo
## 0x781-0x782) si non_token != 0.
func f5aecb0(p: int, q: int, z: int, non_token: int) -> int:
	return f56a0d0(p, q, z) if non_token != 0 else f56a140(p, q, z)


## Joey FUN_005ae9c0: primera zona objetivo para p, como z << 8 | jugador, o -1.
## Prueba, en orden: zonas del rival que p controla (5aecb0); zonas propias
## vinculadas a 0x403 (56db30); propias de id 0x2f/0x23d; propias vinculadas a
## 0x60c/0x2df/0x58b/0x4dc/0x15c. Con non_token == 0 continua con una carta boca
## abajo de marco 0 (402740) y max(ATK, DEF) minimo, con tope inicial 0x514.
## `exclude` salta una referencia concreta.
func f5ae9c0(p: int, exclude: int, non_token: int) -> int:
	for z in range(5):
		var ref := z << 8 | (1 - p) & 0xff
		if f5aecb0(p, 1 - p, z, non_token) != 0 and exclude != ref:
			return ref
	for z in range(5):
		var entry := m.u32(JoeyMem.zone(p, z))
		if (entry & 0xfff) != 0 and (z << 8 | p & 0xff) != exclude and f56db30(p, z, 0x403) != 0 and f5aecb0(p, p, z, non_token) != 0:
			return z << 8 | p & 0xff
	for z in range(5):
		var entry := m.u32(JoeyMem.zone(p, z))
		if (entry & 0xfff) != 0 and (z << 8 | p & 0xff) != exclude and (entry >> 12 & 1) == p:
			var id := f4022e0(entry & 0xfff) & 0xffff
			if id in [0x2f, 0x23d] and f5aecb0(p, p, z, non_token) != 0:
				return z << 8 | p & 0xff
	for z in range(5):
		if (m.u32(JoeyMem.zone(p, z)) & 0xfff) == 0 or (z << 8 | p & 0xff) == exclude:
			continue
		if f56d790(p, z, 0x60c) != 0 or f56d790(p, z, 0x2df) != 0 or f56d790(p, z, 0x58b) != 0 or f56d790(p, z, 0x4dc) != 0 or f56d790(p, z, 0x15c) != 0:
			return z << 8 | p & 0xff
	if non_token != 0:
		return -1
	var limit := 0x514
	var result := -1
	for z in range(5):
		var index := m.u16(JoeyMem.zone(p, z)) & 0xfff
		var ref := z << 8 | p & 0xff
		if index != 0 and ref != exclude and f5aecb0(p, p, z, 0) != 0 and (f402740(index) & 0xffff) == 0:
			var stats := _jzd_stats(p, z)
			var maximum := maxi(_s32(m.u32(stats + 4)), _s32(m.u32(stats + 8)))
			if (maximum & 0xffffffff) <= limit:
				result = ref
				limit = maximum & 0xffffffff
	return result


## Joey FUN_005aece0: objetivo de tributo para `index`: el de 5ae9c0 (non_token si
## `normal` es 0) o, si no hay, el de 5aed60 con ATK efectivo menor que el ATK base de
## `index` (4027b0). -1 si no sirve ninguno.
func f5aece0(p: int, exclude: int, index: int, normal: int) -> int:
	var ref := f5ae9c0(p, exclude, int(normal == 0))
	if _s32(ref) == -1:
		ref = f5aed60(p, exclude, int(normal == 0))
		if _s32(ref) != -1 and _s32(f56f690(ref & 0xff, ref >> 8 & 0xff)) < (f4027b0(index) & 0xffff):
			return ref
		return -1
	return ref


## Joey FUN_005aed60: como 5ae9c0 y, si no da nada, la zona propia controlada con el
## menor marcador DEF + 2 * ATK (estadisticas de _jzd_stats); 0x2da y 0x536 se
## posponen con 0xfffffffe. -1 si no hay ninguna.
func f5aed60(p: int, exclude: int, non_token: int) -> int:
	var ref := f5ae9c0(p, exclude, non_token)
	if _s32(ref) != -1:
		return ref
	var best := 0xffffffff
	for z in range(5):
		var index := m.u16(JoeyMem.zone(p, z)) & 0xfff
		var candidate := z << 8 | p & 0xff
		if index != 0 and candidate != exclude and f5aecb0(p, p, z, non_token) != 0:
			var stats := _jzd_stats(p, z)
			var score := (m.u32(stats + 8) + m.u32(stats + 4) * 2) & 0xffffffff
			if (f4022e0(index) & 0xffff) in [0x2da, 0x536]:
				score = 0xfffffffe
			if score < best:
				best = score
				ref = candidate
	return ref


## Joey FUN_005aee70: 1 si hay objetivos de tributo suficientes para `index`: ninguno
## con nivel <= 4, uno con 5-6 y dos con 7+ (4026c0). `mode` 0 llama a 5aece0 con
## normal = 1.
func f5aee70(p: int, index: int, mode: int) -> int:
	var level := f4026c0(index) & 0xffff
	var count := 0 if level <= 4 else (1 if level <= 6 else 2)
	var ref := -1
	for i in range(count):
		ref = f5aece0(p, ref, index & 0xffff, int(mode == 0))
		if _s32(ref) == -1:
			return 0
	return 1


## Joey FUN_005aef10: 2 si p tiene 0x59a en el campo (5699a0); si no, 1 si no queda
## ninguna 0x59a en mano ni cementerio (56d2c0 + 56cbd0 < 1) y 0 si queda.
func f5aef10(p: int) -> int:
	if f5699a0(p, 0x59a) != 0:
		return 2
	return int(_s32(f56d2c0(p, 0x59a) + f56cbd0(p, 0x59a)) < 1)


## Indice de la mano de p (o -1) con menor suma DEF + ATK base que pasa el veto de
## 5ae3e0(p, 1, id), en tres pasadas: monstruos de marco 0, cualquier monstruo y
## cualquier carta. `base` se usa desde la segunda pasada (la primera lee 0xa55d64).
func f5aef60(base: int, p: int) -> int:
	var result := -1
	for pass_index in range(3):
		var best := 9999
		for i in range(m.u8(JoeyMem.pl(p) + 8)):
			var at := _jzd_hand(0xa55d64 if pass_index == 0 else base, p, i)
			var index := m.u16(at) & 0xfff
			if pass_index < 2 and (index == 0 or (f4025d0(index) & 0xffff) >= 0x15):
				continue
			if pass_index == 0 and (f402740(index) & 0xffff) != 0:
				continue
			if f5ae3e0(p, 1, f4022e0(index)) == 0:
				var defense := f402800(index) & 0xffff
				var value := defense + (f4027b0(index) & 0xffff)
				if value < best:
					best = value
					result = i
		if result >= 0:
			return result
	return result


## Indice de la mano de p (o -1) con mayor ATK base que pasa el veto de
## 5ae3e0(p, 1, id) y no esta marcado por 567a00: primera pasada solo monstruos de
## nivel > 4, segunda cualquiera.
func f5af1d0(base: int, p: int) -> int:
	var result := -1
	var best := -1
	for pass_index in range(2):
		for i in range(m.u8(JoeyMem.pl(p) + 8)):
			var index := m.u16(_jzd_hand(base, p, i)) & 0xfff
			if index == 0 or (f4025d0(index) & 0xffff) >= 0x15 or f567a00(index) != 0:
				continue
			if f5ae3e0(p, 1, f4022e0(index)) == 0:
				var attack := f4027b0(index) & 0xffff
				if best < attack and (pass_index != 0 or (f4026c0(index) & 0xffff) > 4):
					best = attack
					result = i
		if result >= 0:
			return result
	return result


## Indice de la mano preferido para atacar: con 0x3f0 o 0x488 en la mano (56d340) o
## 0x447 en juego (5b3c30) y alguna zona de monstruo libre (56a000), el de mayor ATK
## (5af1d0); luego un 0x1da; si no, el mas debil (5aef60).
func f5af370(p: int) -> int:
	if (_s32(f56d340(p, 0x3f0)) >= 0 or _s32(f56d340(p, 0x488)) >= 0 or f5b3c30(p, 0x447) != 0) and _s32(f56a000(p)) > 0:
		var target := _s32(f5af1d0(0xa55d64, p))
		if target >= 0:
			return target
	for i in range(m.u8(JoeyMem.pl(p) + 8)):
		if (f4022e0(m.u16(_jzd_hand(0xa55d64, p, i)) & 0xfff) & 0xffff) == 0x1da:
			return i
	return f5aef60(0xa55d64, p)


## Joey FUN_005af450: indice de la mano (o -1) de una carta que se puede jugar.
## 57f130 exige que haya alguna; el orden empieza por 5af370 y cae a una entrada al
## azar (5bddb0) mientras 570be0 la bloquee o no cumpla los filtros (monstruo,
## trampa, sin trampas). El bucle no tiene tope: si ninguna carta cumple, no termina.
func f5af450(p: int, monster_only: int, no_traps: int, trap_only: int) -> int:
	if f57f130(p, 1, 0, monster_only, trap_only) == 0:
		return -1
	var target := _s32(f5af370(p))
	if target < 0:
		target = f5bddb0(m.u8(JoeyMem.pl(p) + 8))
	while true:
		var at := _jzd_hand(0xa55d64, p, target)
		var index := m.u32(at) & 0xfff
		var valid := true
		if monster_only != 0 and f402690(index) == 0:
			valid = false
		if trap_only != 0 and (f4025d0(index) & 0xffff) != 0x16:
			valid = false
		if no_traps != 0 and (f4025d0(index) & 0xffff) == 0x16:
			valid = false
		if f570be0(p, at) == 0 and valid:
			return target
		target = f5bddb0(m.u8(JoeyMem.pl(p) + 8))
	return target


## Joey FUN_005af5a0: prepara la jugada de la carta `index`: 599e30 comprueba que se
## pueda activar (0 si no), 5af600 elige la entrada de la mano y 40caa0 la deja en
## 0xa582a2. Devuelve la entrada elegida o -1.
func f5af5a0(p: int, index: int, context: int) -> int:
	if f599e30(p, f4022e0(index), context & 0xffff) == 0:
		return -1
	var target := _s32(f5af600(p, index))
	if target < 0:
		return -1
	f40caa0(target)
	return target


## 1 si la entrada i de la lista de la mano ya tiene orden asignado (40cc90 > 0).
func f5afc10(i: int) -> int:
	return int(_s32(f40cc90(i)) > 0)


## Entrada de la lista de la mano (o -1) de la primera carta libre con el id `card`.
func f5afc30(card: int) -> int:
	var index := f402460(card) & 0xffff
	for i in range(m.u16(0xa585a4)):
		if f5afc10(i) == 0 and (m.u32(0xa582a4 + i * 4) & 0xfff) == index:
			return i
	return -1


## Entrada libre al azar (5bddb0) de la lista de la mano distinta del id `card`; si
## todas son de ese id, la primera libre. -1 si no hay ninguna.
func f5afca0(card: int) -> int:
	var index := f402460(card) & 0xffff
	var count := 0
	for i in range(m.u16(0xa585a4)):
		if f5afc10(i) == 0 and (m.u32(0xa582a4 + i * 4) & 0xfff) != index:
			count += 1
	if count != 0:
		var selected := f5bddb0(count)
		for i in range(m.u16(0xa585a4)):
			if f5afc10(i) == 0 and (m.u32(0xa582a4 + i * 4) & 0xfff) != index:
				if selected == 0:
					return i
				selected -= 1
		return -1
	for i in range(m.u16(0xa585a4)):
		if f5afc10(i) == 0:
			return i
	return -1


## Entrada libre de la lista de la mano con el id `card` y propietario p (bit 12 de
## la entrada), o -1.
func f5afd90(p: int, card: int) -> int:
	var index := f402460(card) & 0xffff
	for i in range(m.u16(0xa585a4)):
		var entry := m.u32(0xa582a4 + i * 4)
		if f5afc10(i) == 0 and (entry & 0xfff) == index and (entry >> 12 & 1) == p:
			return i
	return -1


## Joey FUN_005af600: entrada de la mano que p usa para jugar `index`, segun el id
## de la carta y los efectos en juego, o -1 si no hay ninguna.
## Con 0x14 en juego (5b0540) hay preferencias fijas; 0x443 busca la entrada de
## 0xa579a4 y 0x400 recorta la lista; 0x443/0x65/0x1ab buscan ids de la tabla
## 0x5efaf4; 0x5ea-0x5ef/0x5fc la de menor max(ATK, DEF); el resto busca la de mayor
## ATK que sirva contra el rival.
func f5af600(p: int, index: int) -> int:
	var count := m.u16(0xa585a4)
	if count == 0:
		return -1
	var card := f4022e0(index) & 0xffff
	if f5b0540(p, 0x14) != 0:
		# Con 0x14 en juego se prefieren cartas concretas de la mano.
		if card in [0x447, 0x3f0, 0x45c, 0x487, 0x488, 0x41e, 0x463]:
			for preferred in [0x2f, 0x23d]:
				var target := _s32(f5afd90(p, preferred))
				if target >= 0:
					return target
			if card in [0x41e, 0x463]:
				return f5afca0(0x14)
		elif card == 0x439:
			for preferred in [0x11, 0x12, 0x13]:
				var target := _s32(f5afc30(preferred))
				if target >= 0:
					return target
			return f5afca0(0x14)
		elif card in [0x2f, 0x23d, 0x47b]:
			for preferred in range(0x10, 0x15):
				var target := _s32(f5afc30(preferred))
				if target >= 0:
					return target
	if card == 0x443:
		for i in range(count - 1, -1, -1):
			if f5afc10(i) == 0 and (m.u32(0xa582a4 + i * 4) & 0xfff) == m.u16(0xa579a4):
				return i
	if card == 0x400:
		# 0x400 se queda con las entradas anteriores a la primera del rival.
		var first := 0
		while first < count:
			if f5afc10(first) == 0 and (m.u32(0xa582a4 + first * 4) >> 12 & 1) != 1 - p:
				break
			first += 1
		count = first
		if count == 0:
			return -1
	if card in [0x443, 0x65, 0x1ab]:
		# Ids de la tabla 0x5efaf4..0x5efb1c.
		for a in range(0x5efaf4, 0x5efb1c, 2):
			for i in range(count):
				if f5afc10(i) == 0 and (f4022e0(m.u16(0xa582a4 + i * 4) & 0xfff) & 0xffff) == m.u16(a):
					return i
	if card in [0x5ea, 0x5eb, 0x5ec, 0x5ed, 0x5ee, 0x5ef, 0x5fc]:
		# La entrada libre de menor max(ATK, DEF).
		var result := -1
		var best := -1
		for i in range(count):
			if f5afc10(i) == 0:
				var candidate := m.u16(0xa582a4 + i * 4) & 0xfff
				var defense := f402800(candidate) & 0xffff
				var attack := f4027b0(candidate) & 0xffff
				var maximum := maxi(defense, attack)
				if best < 0 or maximum < best:
					best = maximum
					result = i
		return result
	if card == 0x45c and f5699c0(0x47f) == 0:
		for i in range(count):
			if f5afc10(i) == 0 and (m.u16(0xa582a4 + i * 4) & 0xfff) == (index & 0xffff):
				return i
	if count < 1:
		return -1
	if card not in [0x447, 0x488]:
		var enemy_atk := 0
		var enemy_def := 0
		for z in range(5):
			var stats := _jzd_stats(1 - p, z)
			enemy_atk = maxi(enemy_atk, _s32(m.u32(stats + 4)))
			enemy_def = maxi(enemy_def, _s32(m.u32(stats + 8)))
		var result := -1
		var best := 0
		for i in range(count):
			if f5afc10(i) != 0:
				continue
			var candidate := m.u16(0xa582a4 + i * 4) & 0xfff
			var defense := f402800(candidate) & 0xffff
			var attack := f4027b0(candidate) & 0xffff
			var maximum := maxi(defense, attack)
			if best < maximum and (enemy_atk <= (f4027b0(candidate) & 0xffff) or enemy_def < (f4027b0(candidate) & 0xffff) or enemy_atk <= (f402800(candidate) & 0xffff)):
				best = maximum
				result = i
		if result >= 0:
			return result
	var best := 0
	var result := -1
	var available := 0
	for i in range(count):
		if f5afc10(i) == 0:
			var candidate := m.u16(0xa582a4 + i * 4) & 0xfff
			if best < f4027b0(candidate):
				best = f4027b0(candidate) & 0xffff
				result = i
			available += 1
	if result >= 0:
		return result
	# Sin candidata valida: una entrada libre al azar.
	var selected := _s32(f5bddb0(available))
	for i in range(count):
		if f5afc10(i) == 0:
			if selected == 0:
				return i
			selected -= 1
	return count


## Joey FUN_005afe10: selecciona hasta `limit` entradas de la mano para `index`
## (599e30 limita los candidatos): cada una se marca con 40caa0 y su orden con
## 40cc60. Deja el total en 0xa558b4 y lo devuelve.
func f5afe10(p: int, index: int, context: int, limit: int) -> int:
	var candidates := _s32(f599e30(p, f4022e0(index), context & 0xffff))
	var count := 0
	while count < _s32(limit) and count < candidates:
		var selected := _s32(f5af600(p, index))
		if selected < 0:
			break
		f40caa0(selected)
		count += 1
		f40cc60(selected, count)
	m.set_u16(0xa558b4, count)
	return count


## Maximo ATK y DEF de los monstruos de p en *attack_out y *defense_out (56dd30 via
## _jzd_stats). Las cartas boca abajo se consultan temporalmente boca arriba (bit 1
## de las banderas) y se restaura; con face_up_only se omiten.
func f5aff10(p: int, attack_out: int, defense_out: int, face_up_only: int) -> int:
	m.set_u32(attack_out, 0)
	m.set_u32(defense_out, 0)
	for z in range(5):
		var a := JoeyMem.zone(p, z)
		if (m.u32(a) & 0xfff) == 0:
			continue
		var hidden := (m.u16(a + 6) & 2) == 0
		if hidden and face_up_only != 0:
			continue
		if hidden:
			m.set_u16(a + 6, m.u16(a + 6) | 2)
		var stats := _jzd_stats(p, z)
		if hidden:
			m.set_u16(a + 6, m.u16(a + 6) & 0xfffd)
		m.set_u32(attack_out, maxi(_s32(m.u32(attack_out)), _s32(m.u32(stats + 4))))
		m.set_u32(defense_out, maxi(_s32(m.u32(defense_out)), _s32(m.u32(stats + 8))))
	return 0


## Joey FUN_005afe90: compara el mejor ATK/DEF del rival boca arriba (5aff10) con
## los de p: 2 si el mayor valor del rival es menor que el ATK propio, 0 si su ATK
## no supera el maximo propio y 0xfffffffe en el resto (los llamadores solo
## distinguen 0 de distinto de 0).
func f5afe90(p: int) -> int:
	var out := m.local(16)
	f5aff10(1 - p, out, out + 4, 1)
	f5aff10(p, out + 8, out + 12, 0)
	var enemy_atk := _s32(m.u32(out))
	var enemy_def := _s32(m.u32(out + 4))
	var own_atk := _s32(m.u32(out + 8))
	var own_def := _s32(m.u32(out + 12))
	if maxi(enemy_atk, enemy_def) < own_atk:
		return 2
	return (int(enemy_atk <= maxi(own_atk, own_def)) - 1) & 0xfffffffe


## Auxiliar local: mejor valor (o zona, si return_zone) entre las 5 zonas de q con
## estadisticas de _jzd_stats (modo 1 si q es p, 2 si es el rival). `attack` y
## `defense` eligen que valores cuentan (0 los ignora) y se queda con el mayor.
## -1 si no hay ninguna zona con carta.
func _jzd_best(p: int, q: int, excluded: int, attack: int, defense: int, return_zone: bool) -> int:
	var best := -1
	var result := -1
	for z in range(5):
		if z == _s32(excluded) or (m.u32(JoeyMem.zone(q, z)) & 0xfff) == 0:
			continue
		var stats := _jzd_stats(q, z, 1 if p == q else 2)
		var value := 0
		var atk := _s32(m.u32(stats + 4))
		var defe := _s32(m.u32(stats + 8))
		if attack != 0 and atk >= 0:
			value = atk
		if defense != 0 and value <= defe:
			value = defe
		if best < value:
			best = value
			result = z
	return result if return_zone else best


## Mejor ATK o DEF de las zonas de q segun attack/defense (valor).
func f5affd0(p: int, q: int, excluded: int, attack: int, defense: int) -> int:
	return _jzd_best(p, q, excluded, attack, defense, false)


## Mejor zona de q segun attack/defense (indice), o -1.
func f5b0090(p: int, q: int, excluded: int, attack: int, defense: int) -> int:
	return _jzd_best(p, q, excluded, attack, defense, true)


## Joey FUN_005b0150: zona de p (o -1) a la que se aplica `effect`: boca arriba,
## objetivo valido de 57a470 y con el mayor ATK efectivo (56f690) que 56b7d0 deje
## atacar. 0x1ec suma 500; 0x51/0x186 devuelven la zona si la carta de `effect` es
## 0x291; 0x547 vale -1. Con `fallback` != 0, si no hay ninguna, la primera valida.
func f5b0150(effect: int, p: int, exclude: int, fallback: int) -> int:
	var best := -1
	var result := -1
	for z in range(5):
		var a := JoeyMem.zone(p, z)
		if z == _s32(exclude) or (m.u32(a) & 0xfff) == 0 or (m.u8(a + 6) & 2) == 0 or f57a470(effect, z << 8 | p & 0xff) == 0:
			continue
		var attack := _s32(f56f690(p, z))
		if f56db30(p, z, 0x403) == 0 and f56b7d0(p, z, 1) != 0:
			var card := f4022e0(m.u16(a) & 0xfff) & 0xffff
			if card == 0x1ec:
				attack += 500
			elif card in [0x51, 0x186] and (f4022e0(m.u16(effect)) & 0xffff) == 0x291:
				return z
			elif card == 0x547:
				attack = -1
			if best < attack:
				best = attack
				result = z
	if fallback != 0 and result == -1:
		for z in range(5):
			var a := JoeyMem.zone(p, z)
			if z != _s32(exclude) and (m.u32(a) & 0xfff) != 0 and (m.u8(a + 6) & 2) != 0 and f57a470(effect, z << 8 | p & 0xff) != 0:
				return z
	return result


## Suma de ATK de las 5 zonas de q (estadisticas de _jzd_stats, modo 1 si q es p
## y 2 si es el rival).
func f5b0330(p: int, q: int) -> int:
	var total := 0
	for z in range(5):
		var stats := _jzd_stats(q, z, 1 if p == q else 2)
		total = _s32(total + m.u32(stats + 4))
	return total


## Joey FUN_005b0380: 1 si cabe la magia/trampa `index` en p: con subtipo 2
## (402700) se compara con la zona 10; si no, al menos dos zonas libres de 5-9 y
## la carta no puede estar ya colocada.
func f5b0380(p: int, index: int) -> int:
	if (f402700(index) & 0xffff) == 2:
		return int((m.u16(JoeyMem.zone(p, 10)) & 0xfff) != (index & 0xffff))
	var empty := 0
	for z in range(5, 10):
		var current := m.u32(JoeyMem.zone(p, z)) & 0xfff
		if current == (index & 0xffff):
			return 0
		if current == 0:
			empty += 1
	return int(empty > 1)


## Joey FUN_005b0420: indice de la mano de p (o -1) de una carta con 5be190 < 3,
## o de la primera que aparezca en la tabla 0x5efb1c..0x5efb4e.
func f5b0420(p: int) -> int:
	p &= 1
	for i in range(m.u8(JoeyMem.pl(p) + 8)):
		if _s32(f5be190(m.u16(_jzd_hand(0xa55d64, p, i)) & 0xfff)) < 3:
			return i
	for a in range(0x5efb1c, 0x5efb4e, 2):
		for i in range(m.u8(JoeyMem.pl(p) + 8)):
			if (f4022e0(m.u16(_jzd_hand(0xa55d64, p, i)) & 0xfff) & 0xffff) == m.u16(a):
				return i
	return -1


## Como 5b0420 pero sobre la mano del rival (1 - p); -1 se sustituye por una
## entrada al azar (5bddb0).
func f5b04f0(p: int) -> int:
	var result := _s32(f5b0420(1 - p))
	return f5bddb0(m.u8(JoeyMem.pl(1 - p) + 8)) if result == -1 else result


## 1 si la carta `card` esta en juego para p: en el mazo (569300), en la mano
## (56d2c0) o en el cementerio (56cbd0).
func f5b0540(p: int, card: int) -> int:
	if f569300(p, card) != 0 or f56d2c0(p, card) != 0 or f56cbd0(p, card) != 0:
		return 1
	return int(f569300(p, card) != 0)


## Joey FUN_005b05a0: 1 si `attacker` ataca a `target` (0-4 zona rival, > 4 ataque
## directo) y 0 si conviene abstenerse. `caution` activa las comprobaciones
## conservadoras de 0x2f9/0x2e8 (no atacar sin otro monstruo mas debil) y 0x16e
## (si no puede atacar directo y los LP propios pasan de 4000, se abstiene). 0x540
## exige objetivo boca arriba con valor suficiente (0x76c o 2000); si el objetivo
## es 0x5f2 boca arriba, las demas zonas rivales ocupadas deben serlo tambien. Al
## final compara con 5ade40 del rival.
func f5b05a0(p: int, attacker: int, target: int, caution: int) -> int:
	var other := 1 - p
	var card := f4022e0(m.u16(JoeyMem.zone(p, attacker)) & 0xfff) & 0xffff
	if card in [0x2f9, 0x2e8]:
		if caution != 0:
			var attack := _s32(f56f690(p, attacker))
			var found := false
			for z in range(5):
				if (m.u32(JoeyMem.zone(p, z)) & 0xfff) != 0 and _s32(f56f690(p, z)) < attack:
					found = true
			if not found:
				return 0
	elif card == 0x16e:
		if (f56bf20(p, attacker) == 0 or _s32(f56f690(p, attacker)) < m.u16(JoeyMem.pl(other) + 4)) and caution != 0 and m.u16(JoeyMem.pl(p) + 4) > 4000:
			return 0
	var attack := 0
	if _s32(target) > 4:
		attack = _s32(f56f690(p, attacker))
		if m.u16(JoeyMem.pl(other) + 4) <= attack or f56b5a0(p, attacker) == 0:
			return 1
		attack = _s32(f56f690(p, attacker))
		if attack < 300:
			return 0
		attack = _s32(f56f690(p, attacker))
		target = -1
	else:
		var a := JoeyMem.zone(other, target)
		if card == 0x540:
			if (m.u8(a + 6) & 2) == 0:
				return 0
			var value := _s32(f56f690(other, target)) if (m.u8(a + 6) & 1) == 0 else _s32(f56f6b0(other, target))
			if value < (0x76c if (m.u8(a + 6) & 1) == 0 else 2000):
				return 0
		if (f4022e0(m.u16(a) & 0xfff) & 0xffff) == 0x5f2 and (m.u8(a + 6) & 2) != 0:
			for z in range(5):
				var zone := JoeyMem.zone(other, z)
				if (m.u32(zone) & 0xfff) != 0 and ((m.u8(zone + 6) & 2) == 0 or (f4022e0(m.u16(zone) & 0xfff) & 0xffff) != 0x5f2):
					return 0
		if f56b5a0(p, attacker) == 0:
			return 1
		attack = _s32(f56f690(p, attacker))
	return int(_s32(f5ade40(other, target)) < attack + 1000)


## Guarda el estado que toca el ensayo de batalla: las mascaras +0xe y +0x10 de p
## y las 5 zonas de monstruo (jugador 0 en 0xa579b4, jugador 1 en 0xa57c84).
func f5b08e0(p: int) -> int:
	m.set_u16(0xa579ae, m.u16(JoeyMem.pl(p) + 0xe))
	m.set_u16(0xa579b0, m.u16(JoeyMem.pl(p) + 0x10))
	m.copy(0xa579b4, 0xa55d74, 0x2d0)
	m.copy(0xa57c84, 0xa56ab8, 0x2d0)
	return 0


## Restaura lo guardado por 5b08e0: antes de reponer +0xe/+0x10 y las zonas, copia
## las banderas +0x10 vigentes (los ataques ya hechos) a 0xa579ac.
func f5b0950(p: int) -> int:
	m.set_u16(0xa579ac, m.u16(JoeyMem.pl(p) + 0x10))
	m.set_u16(JoeyMem.pl(p) + 0xe, m.u16(0xa579ae))
	m.set_u16(JoeyMem.pl(p) + 0x10, m.u16(0xa579b0))
	m.copy(0xa55d74, 0xa579b4, 0x2d0)
	m.copy(0xa56ab8, 0xa57c84, 0x2d0)
	return 0


## Voltea boca arriba (bit 1) los monstruos de p que pueden: los ocultos se
## saltan si 570a70 no permite mirarlos o 567620 los marca; los que tienen el
## bit 0 (posicion de defensa) y pueden cambiar (56b5a0) quedan boca arriba.
func f5b09c0(p: int) -> int:
	for z in range(5):
		var a := JoeyMem.zone(p, z)
		var entry := m.u16(a)
		if (entry & 0xfff) == 0:
			continue
		if (m.u16(a + 6) & 2) == 0:
			if f570a70(p) == 0:
				continue
			if (m.u16(a + 6) & 2) == 0 and f567620(entry & 0xfff, 0) != 0:
				continue
		if (m.u16(a + 6) & 1) != 0 and f56b5a0(p, z) != 0:
			m.set_u16(a + 6, m.u16(a + 6) & 0xfffe | 2)
	return 0


## Joey FUN_005b0b90: primer atacante util de p, en orden de prioridad; escribe la
## decision en 0xa579a6 (4 bytes: banderas y valor) y devuelve 1, o 0 si no hay.
## Ordena con una seleccion ascendente por prioridad << 16 | ATK: 0x5f3 primero,
## luego el resto y al final 0x2f9/0x226/0x2e8 (prioridad 3).
func f5b0b90(p: int) -> int:
	m.set_u16(0xa579a6, m.u16(0xa579a6) & 0xf3f9)
	m.set_u16(0xa579a8, 0)
	var attackers: Array[int] = []
	for z in range(5):
		if f56b730(p, z, 1) != 0:
			attackers.append(z)
	# Los ATK no cambian al ordenar. Conserva los intercambios y desempates nativos:
	# se permutan attackers[i]/attackers[chosen] y scores[chosen] = scores[i],
	# scores[i] = best.
	var scores: Array[int] = []
	for z in attackers:
		var attack := f56f690(p, z)
		var id := f4022e0(m.u16(JoeyMem.zone(p, z)) & 0xfff) & 0xffff
		var priority := 3 if id in [0x2f9, 0x226, 0x2e8] else (1 if id == 0x5f3 else 2)
		scores.append(priority << 16 | attack & 0xffff)
	for i in range(attackers.size() - 1):
		var best := 0xffffffff
		var chosen := i
		for j in range(i, attackers.size()):
			var score := scores[j]
			if score < best:
				best = score
				chosen = j
		var swap := attackers[i]
		attackers[i] = attackers[chosen]
		attackers[chosen] = swap
		scores[chosen] = scores[i]
		scores[i] = best
	var out := m.local(4)
	m.set_u32(out, p)
	for z in attackers:
		if f5b0d90(p, z, 1, out) != 0:
			m.copy(0xa579a6, out, 4)
			m.set_u16(0xa579a6, m.u16(0xa579a6) | 4)
			return 1
	return 0


## Joey FUN_005b0a50: resuelve los ataques de p en bucle (5b0b90) mientras 5a0dd0
## lo permita: marca la zona atacada en +0x10, retira las cartas destruidas
## (0x400 la propia, 0x800 la rival), cuenta las retiradas de cada lado en los 3
## bits bajos (propias) y 3-5 (rivales) de 0xa579aa y acumula el valor s16 de
## 0xa579a8. Devuelve el total.
func f5b0a50(p: int) -> int:
	m.set_u16(0xa579aa, m.u16(0xa579aa) & 0xffc0)
	m.set_u16(JoeyMem.pl(p) + 0x10, 0)
	var total := 0
	if f5a0dd0(p) != 0:
		while f5b0b90(p) != 0:
			var flags := m.u16(0xa579a6)
			var z := flags >> 4 & 7
			m.set_u16(JoeyMem.pl(p) + 0x10, m.u16(JoeyMem.pl(p) + 0x10) | (1 << z))
			if flags & 0x400:
				# 0x400: se retira una carta propia.
				var a := JoeyMem.zone(p, z)
				m.set_u32(a, m.u32(a) & 0xfffff000)
				m.set_u8(0xa579aa, m.u8(0xa579aa) ^ ((m.u8(0xa579aa) + 1 ^ m.u8(0xa579aa)) & 7))
			if flags & 0x800:
				# 0x800: se retira una carta rival.
				var a := JoeyMem.zone(1 - p, flags >> 7 & 7)
				m.set_u32(a, m.u32(a) & 0xfffff000)
				var old := m.u8(0xa579aa)
				m.set_u8(0xa579aa, old ^ (((old & 0xf8) + 8 ^ old) & 0x38))
			total = _s32(total + m.s16(0xa579a8))
	return total


## Ensayo completo de los ataques de p sobre la copia guardada: guarda (5b08e0),
## voltea (5b09c0), resuelve (5b0a50) y restaura (5b0950). Devuelve el total de
## 5b0a50.
func f5b08b0(p: int) -> int:
	f5b08e0(p)
	f5b09c0(p)
	var value := f5b0a50(p)
	f5b0950(p)
	return value


## Resultado de un ataque de `attacker` (zona de p) sobre `target` (zona rival) en
## `out` (4 bytes: u16 banderas y s16 marcador). Ajusta ATK/DEF por los ids
## 0x1dd/0x4e5/0x11f y los vinculos 0x291, elige el valor rival segun la posicion
## del objetivo (bit 0: ATK o DEF), reparte la diferencia a cada lado, aplica las
## protecciones +0x6d0 (bit 0x400000) y 0x58f/0x14d, los casos 0x199/0x4cf/0x4e3 y
## deja en el bit 3 si el ataque es util.
func f5b0f40(p: int, attacker: int, target: int, out: int) -> int:
	var other := 1 - p
	var mode := m.u8(JoeyMem.zone(other, target) + 6)
	var own := _jzd_stats(p, attacker, 1)
	var enemy := _jzd_stats(other, target, 2)
	var attack := _s32(m.u32(own + 4))
	var own_defense := _s32(m.u32(own + 8))
	var enemy_attack := _s32(m.u32(enemy + 4))
	var enemy_defense := _s32(m.u32(enemy + 8))
	var card := f4022e0(m.u32(own)) & 0xffff
	if card == 0x1dd and m.u8(enemy + 2) == 6:
		# 0x1dd gana 1000 contra el tipo 6.
		attack = _s32(attack + 1000)
	elif card == 0x4e5 and m.u8(enemy + 2) == 15:
		# 0x4e5 gana 2000 de ATK y DEF contra el tipo 15.
		attack = _s32(attack + 2000)
		own_defense = _s32(own_defense + 2000)
	var enemy_card := f4022e0(m.u32(enemy)) & 0xffff
	if enemy_card == 0x11f and m.u8(own + 2) == 1:
		# 0x11f rival: redondea su DEF (5be050) si el tipo propio es 1.
		enemy_defense = _s32(f5be050(enemy_defense))
	elif enemy_card == 0x4e5 and m.u8(own + 2) == 15:
		enemy_attack = _s32(enemy_attack + 2000)
		enemy_defense = _s32(enemy_defense + 2000)
	# Cada 0x291 vinculado suma el ATK rival redondeado (5be050).
	var links := f56d790(p, attacker, 0x291)
	attack = _s32(attack + links * f5be050(enemy_attack))
	var flags := (((target & 7) << 3 | attacker & 7) << 4) | m.u16(out) & 0xf005
	m.set_u16(out, flags)
	m.set_u16(out + 2, 0)
	var enemy_value := enemy_attack if (mode & 1) == 0 else enemy_defense
	var to_enemy := 0
	var to_self := 0
	if attack == enemy_value:
		if (mode & 1) == 0 and attack > 0:
			m.set_u16(out, flags | 0xc00)
	elif enemy_value < attack:
		var difference := _s32(attack - enemy_value)
		if (mode & 1) == 0:
			m.set_u8(out + 1, m.u8(out + 1) | 8)
			to_enemy = difference
		else:
			if (f4022e0(m.u32(own)) & 0xffff) == 0x53d or f56d8d0(p, attacker, 0x521, p) != 0 or f56d8d0(p, attacker, 0x604, p) != 0:
				to_enemy = difference
			if f56d8d0(p, attacker, 0x521, other) != 0 or f56d8d0(p, attacker, 0x604, other) != 0:
				to_self = difference
			m.set_u8(out + 1, m.u8(out + 1) | 8)
	else:
		to_self = _s32(enemy_value - attack)
		if (mode & 1) == 0:
			m.set_u16(out, flags | 0x400)
	if m.u32(JoeyMem.pl(other) + 0x6d0) & 0x400000:
		# Proteccion del rival: anula lo que recibe.
		m.set_u16(out, m.u16(out) & 0xf7ff)
		to_enemy = 0
	if m.u32(JoeyMem.pl(p) + 0x6d0) & 0x400000:
		# Proteccion propia: anula lo que recibe.
		m.set_u16(out, m.u16(out) & 0xfbff)
		to_self = 0
	if to_enemy > 0 and _s32(f5699a0(other, 0x58f)) > 0 and f56b220(0x14d) != 0:
		# 0x58f del lado que recibe, con 0x14d en juego, anula el dano.
		to_enemy = 0
	if to_self > 0 and _s32(f5699a0(p, 0x58f)) > 0 and f56b220(0x14d) != 0:
		to_self = 0
	card = f4022e0(m.u32(own)) & 0xffff
	if card == 0x199 and m.u8(enemy + 3) == 2:
		m.set_u8(out + 1, m.u8(out + 1) | 8)
	elif card == 0x4cf:
		m.set_u16(out, m.u16(out) & 0xfbff)
		to_self = 0
		to_enemy = 0 if (mode & 1) != 0 else 500
	elif card == 0x4e3 and enemy_attack > 0x76b:
		m.set_u16(out, m.u16(out) & 0xfbff)
	var score := s16(to_enemy - to_self)
	m.set_u16(out + 2, score)
	# Util si el marcador es positivo o si el rival pierde mas (0x800) que p (0x400).
	var useful := score > 0 or (m.u16(out) >> 1 & 0x400) > (m.u16(out) & 0x400)
	m.set_u16(out, int(useful) << 3 | m.u16(out) & 0xfff7)
	return 0


## Joey FUN_005b0d90: decide el ataque de `attacker` en `out` (banderas u16 y valor
## s16) y devuelve el bit 3 (1 si hay ataque util). Si 56bf20/56bfd0 permiten el
## ataque directo, lo prueba contra la zona 5 (5b05a0) y escribe el ATK; si no,
## recorre las 5 zonas rivales con 56bd80/5b05a0, evalua cada una con 5b0f40 y se
## queda con el mejor marcador: en empate prefiere el nuevo objetivo salvo que
## este boca arriba y su DEF no supere la del anterior.
func f5b0d90(p: int, attacker: int, caution: int, out: int) -> int:
	if f56bf20(p, attacker) != 0 or f56bfd0(p, attacker) != 0:
		if f5b05a0(p, attacker, 5, caution) == 0:
			return 0
		m.set_u8(out, m.u8(out) | 2)
		var attack := f56f690(p, attacker) & 0xffff
		m.set_u16(out, (attacker & 7) << 4 | m.u16(out) & 0xf38f)
		m.set_u16(out + 2, attack)
		return int(s16(attack) > 0)
	m.set_u16(out, m.u16(out) & 0xfff5)
	m.set_u16(out + 2, 0)
	var other := 1 - p
	var local := m.local(4)
	m.set_u32(local, p)
	for target in range(5):
		if f56bd80(p, attacker, other, target) == 0 or f5b05a0(p, attacker, target, caution) == 0:
			continue
		f5b0f40(p, attacker, target, local)
		if (m.u32(local) & 8) == 0:
			continue
		var old := m.u16(out)
		var copy := (old & 8) == 0 or m.s16(out + 2) < m.s16(local + 2)
		if not copy and m.u16(local + 2) == m.u16(out + 2):
			# Empate: con el objetivo nuevo boca arriba, solo si su DEF es mayor.
			var new_target := m.u32(local) >> 7 & 7
			copy = true
			if m.u8(JoeyMem.zone(other, new_target) + 6) & 2:
				copy = _s32(f56f6b0(other, new_target)) > _s32(f56f6b0(other, old >> 7 & 7))
		if copy:
			m.copy(out, local, 4)
	return m.u8(out) >> 3 & 1


## Alias de 5b0b90 (el original 5b1310).
func f5b1310(p: int) -> int:
	return f5b0b90(p)


## Como 5b0d90 con caution 0 sobre 0xa579a6; guarda el resultado en el bit 2 de
## las banderas y lo devuelve.
func f5b1320(p: int, attacker: int) -> int:
	var result := f5b0d90(p, attacker, 0, 0xa579a6) & 1
	m.set_u16(0xa579a6, result << 2 | m.u16(0xa579a6) & 0xfffb)
	return result


## Joey FUN_005b1360: elige la carta de la mano que p coloca. `mode` 1 prueba los
## niveles 5+ (con 1 o 2 tributos) y 0 los niveles 1-4.
## Para cada candidata (5aab90, 5ae3e0 y 5ae220 filtran) simula la colocacion
## (5b1610, de JoeyPortZE) sobre la copia guardada, resuelve la batalla (5b0a50) y
## se queda con la de mejor marcador, desempatando por bajas del rival. Exige
## ATK > 899, que la zona pueda atacar (0xa579ac) y mejorar el marcador (o empatar
## con mas bajas rivales). Devuelve el indice de la mano o -1.
func f5b1360(p: int, mode: int) -> int:
	var result := -1
	var best := _s32(f5b08b0(p))
	var killed := m.u8(0xa579aa) >> 3 & 7
	var tribute_refs := m.local(4)
	m.set_u32(tribute_refs, p)
	for i in range(m.u8(JoeyMem.pl(p) + 8)):
		var index := m.u16(_jzd_hand(0xa55d64, p, i)) & 0xfff
		if f5aab90(p, index) == 0 or f5ae3e0(p, 2, f4022e0(index)) != 0 or f5ae220(index) != 0:
			continue
		var level := f4026c0(index) & 0xffff
		var tributes := 0
		# Niveles 1-4: solo en mode 0.
		if level in [1, 2, 3, 4]:
			if mode == 1:
				continue
		# Niveles 5-6: un tributo.
		elif level in [5, 6]:
			if mode == 0:
				continue
			var ref := f5aece0(p, -1, index, 0) & 0xffff
			m.set_u16(tribute_refs, ref)
			if ref == 0xffff:
				continue
			tributes = 1
		else:
			if mode == 0:
				continue
			var ref := f5aece0(p, -1, index, 0) & 0xffff
			m.set_u16(tribute_refs, ref)
			# Nivel 7+: segundo tributo.
			ref = f5aece0(p, ref, index, 0) & 0xffff
			m.set_u16(tribute_refs + 2, ref)
			if ref == 0xffff:
				continue
			tributes = 2
		f5b08e0(p)
		f5b09c0(p)
		var placed := f5b1610(p, index, tributes, tribute_refs)
		var stats := _jzd_stats(p, placed)
		var attack := _s32(m.u32(stats + 4))
		var score := _s32(f5b0a50(p))
		var count := f569d50(p)
		# Monstruos propios (bits 6-8) y rivales (9-11) para el desempate.
		m.set_u16(0xa579aa, (count & 7) << 6 | m.u16(0xa579aa) & 0xfe3f)
		count = f569d50(1 - p)
		m.set_u16(0xa579aa, (count & 7) << 9 | m.u16(0xa579aa) & 0xf1ff)
		f5b0950(p)
		var new_killed := m.u8(0xa579aa) >> 3 & 7
		# Solo cuenta si el colocado puede atacar y el marcador mejora, o si empata
		# con mas bajas rivales y quedan monstruos propios.
		if attack > 899 and (m.u16(0xa579ac) & (1 << (placed & 31))) != 0 and ((score == best and killed < new_killed and (m.u16(0xa579aa) & 0x1c0) != 0) or best < score):
			killed = new_killed
			result = i
			best = score
	return result
