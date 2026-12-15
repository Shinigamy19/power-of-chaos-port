class_name JoeyPortY
extends JoeyPortW
## Etapa 4 del port de Joey: recorridos reales de mantenimiento de fases y
## puentes de reglas. Hereda de JoeyPortW y usa sus helpers de memoria.
## Fuentes: las tablas 5dd010/5dd038 y las funciones C/ASM, identificadas por la
## direccion de su nombre.


## Invoca f5ba490 con un efecto tipo `kind` sobre la zona `z` de `p`.
## El argumento empaqueta en 32 bits: entrada de 12 bits abajo; zona (5 bits),
## jugador (bit 15) y `kind` arriba. JoeyMem.ident(entry) resuelve la identidad.
func _jy_chain(p: int, z: int, entry: int, kind: int) -> void:
	f5ba490((((z & 0x1f) | (p << 15) | kind) << 16) | (entry & 0xfff), JoeyMem.ident(entry), 0)


## Marca la entrada (12 bits) de la zona `z` de `p` llamando a f578390.
func _jy_mark(p: int, z: int, entry: int) -> void:
	f578390(p, entry & 0xfff, z)


## Comprueba que el enlace referenciado por `ref` (0xffff = vacio) sea de tipo 1.
## `target` son los bits 8..15 y `link` lo devuelve f56dc10; la tabla 0xa55dc0 se
## indexa por jugador ((ref & 1) * 0xd44), objetivo (target * 0x90) y enlace (link * 2),
## y solo cuenta el nibble bajo de cada u16.
func _jy_link(p: int, z: int, ref: int) -> bool:
	if ref & 0xffff == 0xffff:
		return false
	var target := (ref & 0xffff) >> 8
	var link := f56dc10(ref & 0xff, target, p, z)
	return m.u16(0xa55dc0 + (ref & 1) * 0xd44 + target * 0x90 + link * 2) & 0xf == 1


## Ejecuta la accion `action` sobre la zona `z` de `p`. Cada rama comprueba sus
## precondiciones (devuelve false si no se cumplen), marca la entrada con
## _jy_mark y aplica el efecto. Una accion desconocida no hace nada y devuelve true.
## Acciones: chain820/chain20 llaman a _jy_chain; final exige f56a400(p) >= 0;
## destroy marca y llama a f5779d0; return exige f569d50(p) == 1;
## heal_atk/heal_def exigen que el bit 0
## de zona+6 valga 0 y 1 respectivamente (heal800 no filtra) y curan 1000 u 800;
## damage300/damage_other/heal_other/heal_hand (heal_hand exige f56d240(1-p) != -1);
## linked y linked_heal/linked_destroy operan sobre la carta enlazada (f56fb40);
## insect cuenta las del rival (f56ce40) y pega 100 por cada una; token/jam montan
## una operacion temporal de 4 bytes locales y la envian con f5ada20.
func _jy_trigger(p: int, z: int, entry: int, action: String) -> bool:
	match action:
		"chain820", "chain20":
			_jy_chain(p, z, entry, 0x820 if action == "chain820" else 0x20)
		"final":
			if _s32(f56a400(p)) < 0:
				return false
			_jy_chain(p, z, entry, 0x820)
		"destroy":
			_jy_mark(p, z, entry)
			f5779d0(p, z, 0, 0)
		"return":
			if f569d50(p) != 1:
				return false
			_jy_mark(p, z, entry)
			if m.u8(JoeyMem.zone(p, z) + 6) & 1 == 0:
				f575190(p, z, 0, 0, 0)
			f579990(p, z, 0x11, 1)
		"heal_atk", "heal_def", "heal800":
			var def_mode := m.u8(JoeyMem.zone(p, z) + 6) & 1
			if (action == "heal_atk" and def_mode != 0) or (action == "heal_def" and def_mode == 0):
				return false
			_jy_mark(p, z, entry)
			f5787f0(p, 800 if action == "heal800" else 1000)
		"damage300", "damage_other", "heal_other", "heal_hand":
			if action == "heal_hand" and _s32(f56d240(1 - p)) == -1:
				return false
			_jy_mark(p, z, entry)
			match action:
				"damage300": f5784e0(p, 300)
				"damage_other": f5784e0(1 - p, 500)
				_: f5787f0(1 - p, 1000)
		"linked":
			var ref := f56fb40(p, z) & 0xffff
			if ref == 0xffff:
				return false
			_jy_mark(p, z, entry)
			f5784e0(ref & 0xff, 500)
		"linked_heal", "linked_destroy":
			var ref := f56fb40(p, z)
			if not _jy_link(p, z, ref):
				return false
			if action == "linked_destroy" and m.u8(JoeyMem.zone(p, z) + 6) & 0x3c:
				return false
			_jy_mark(p, z, entry)
			var q := ref & 0xff
			var target := (ref & 0xffff) >> 8
			if action == "linked_heal":
				f5787f0(p, f5be050(f56f690(q, target)))
			elif f56c460(q, target) == 0:
				var damage := f56f690(q, target)
				f577840(q, target, int(q != p), entry & 0xfff)
				f5784e0(1 - p, damage)
			else:
				f577840(p, z, 0, entry & 0xfff)
		"insect":
			var count := _s32(f56ce40(1 - p, 1))
			if count == 0:
				return false
			_jy_mark(p, z, entry)
			f5784e0(1 - p, count * 100)
		"token", "jam":
			if action == "token" and (f570af0(p) == 0 or f56a000(p) == 0):
				return false
			if action == "jam" and (f56db30(p, z, 0x2f9) == 0 or _s32(f56a030(p)) < 0 or f570b40(p) == 0):
				return false
			var at := m.local(4)
			m.set_u32(at, (f402460(0x783 if action == "token" else 0x780) & 0xfff) | ((p & 1) << 12))
			_jy_mark(p, z, entry)
			f5ada20(p, at, 1, 0, 1, 0, 0)
			if action == "jam":
				f574900(p, z, 0x2f9, 0)
				return true
	return true


## Recorre hasta `limit` zonas aplicando `action` a las cartas iguales a `card`
## (f569790). El cursor vive en _JS_WORK (bits 8..14) y se compara con limit * 0x100.
## `offset` desplaza el indice de zona. `owner` elige el jugador: 0 = p, 1 = 1 - p,
## 2 = reparte entre ambos: jugador (count / 5) ^ p, zona count % 5 + offset.
## Devuelve 0 al aplicar una accion (o un damage500, que siempre pega 500 y corta)
## y 1 si agota el recorrido sin aplicarla.
func _jy_scan(p: int, card: int, offset: int, limit: int, owner: int, action: String) -> int:
	while m.u16(_JS_WORK) & 0x7f00 < limit * 0x100:
		var count := (m.u32(_JS_WORK) >> 8) & 0x7f
		var q := p
		var z := count + offset
		if owner == 1:
			q = 1 - p
		elif owner == 2:
			q = (count / 5) ^ p
			z = count % 5 + offset
		var entry := m.u32(JoeyMem.zone(q, z))
		if f569790(q, z, card) != 0:
			if action == "damage500":
				_jy_mark(q, z, entry)
				f5784e0(p, 500)
				_js_next_zone()
				return 0
			if _jy_trigger(q, z, entry, action):
				# Jam no avanza al crear la ficha; el enlace que retira cambia el siguiente pase.
				if action != "jam":
					_js_next_zone()
				return 0
		_js_next_zone()
	return 1


## Joey FUN_005a4370: recorrido de 0x228 con chain820 sobre p (limite 5).
func f5a4370(p: int) -> int:
	return _jy_scan(p, 0x228, 0, 5, 0, "chain820")


## Joey FUN_005a4480: recorrido de 0x16 con destroy sobre p (limite 5).
func f5a4480(p: int) -> int:
	return _jy_scan(p, 0x16, 0, 5, 0, "destroy")


## Joey FUN_005a4ab0: recorrido de 0x2f9 con jam (owner 2: ambos jugadores, limite 10).
func f5a4ab0(p: int) -> int:
	return _jy_scan(p, 0x2f9, 0, 10, 2, "jam")


## Joey FUN_005a4860: recorrido de 0x5f8 con final sobre el rival desde la zona 5 (limite 5).
func f5a4860(p: int) -> int:
	return _jy_scan(p, 0x5f8, 5, 5, 1, "final")


## Joey FUN_005a4990: recorrido de 0x5ef con chain820 sobre el rival (limite 5).
func f5a4990(p: int) -> int:
	return _jy_scan(p, 0x5ef, 0, 5, 1, "chain820")


## Joey FUN_005a6120: recorrido de 0x459 con return sobre p (limite 5).
func f5a6120(p: int) -> int:
	return _jy_scan(p, 0x459, 0, 5, 0, "return")


## Joey FUN_005a6240: recorrido de 0x59d con heal_atk sobre p (limite 5).
func f5a6240(p: int) -> int:
	return _jy_scan(p, 0x59d, 0, 5, 0, "heal_atk")


## Joey FUN_005a6340: recorrido de 0x59e con heal_def sobre p (limite 5).
func f5a6340(p: int) -> int:
	return _jy_scan(p, 0x59e, 0, 5, 0, "heal_def")


## Joey FUN_005a6440: recorrido de 0x5a1 con heal800 sobre p (limite 5).
func f5a6440(p: int) -> int:
	return _jy_scan(p, 0x5a1, 0, 5, 0, "heal800")


## Joey FUN_005a6630: recorrido de 0x5fd con insect sobre p (limite 10).
## Si el cursor _JS_WORK esta vacio lo inicializa a 0x500 conservando el resto de bits.
func f5a6630(p: int) -> int:
	if m.u16(_JS_WORK) & 0x7f00 == 0:
		m.set_u16(_JS_WORK, (m.u16(_JS_WORK) & 0x85ff) | 0x500)
	return _jy_scan(p, 0x5fd, 0, 10, 0, "insect")


## Joey FUN_005a6870: recorrido de 0x589 con linked sobre p desde la zona 5 (limite 5).
func f5a6870(p: int) -> int:
	return _jy_scan(p, 0x589, 5, 5, 0, "linked")


## Joey FUN_005a6990: recorrido de 0x58b con linked sobre p desde la zona 5 (limite 5).
func f5a6990(p: int) -> int:
	return _jy_scan(p, 0x58b, 5, 5, 0, "linked")


## Joey FUN_005a7940: recorrido de 0x2db con chain20 sobre p (limite 5).
func f5a7940(p: int) -> int:
	return _jy_scan(p, 0x2db, 0, 5, 0, "chain20")


## Joey FUN_005a6030: recorrido de 0x228 con damage300 sobre p (limite 5).
func f5a6030(p: int) -> int:
	return _jy_scan(p, 0x228, 0, 5, 0, "damage300")


## Joey FUN_005a6760: recorrido de 0x51f con damage500 (owner 2: ambos jugadores,
## desde la zona 5, limite 10).
func f5a6760(p: int) -> int:
	return _jy_scan(p, 0x51f, 5, 10, 2, "damage500")


## Joey FUN_005a6f90: recorrido de 0x492 con linked_heal sobre el rival desde la zona 5 (limite 5).
func f5a6f90(p: int) -> int:
	return _jy_scan(p, 0x492, 5, 5, 1, "linked_heal")


## Joey FUN_005a6dc0: recorrido de 0x2df con linked_destroy sobre el rival desde la zona 5 (limite 5).
func f5a6dc0(p: int) -> int:
	return _jy_scan(p, 0x2df, 5, 5, 1, "linked_destroy")


## Joey FUN_005a6cc0: recorrido de 0x516 con damage_other sobre el rival desde la zona 5 (limite 5).
func f5a6cc0(p: int) -> int:
	return _jy_scan(p, 0x516, 5, 5, 1, "damage_other")


## Joey FUN_005a6ab0: recorrido de 0x42c con heal_other sobre el rival desde la zona 5 (limite 5).
func f5a6ab0(p: int) -> int:
	return _jy_scan(p, 0x42c, 5, 5, 1, "heal_other")


## Joey FUN_005a6bb0: recorrido de 0x445 con heal_hand sobre el rival desde la zona 5 (limite 5).
func f5a6bb0(p: int) -> int:
	return _jy_scan(p, 0x445, 5, 5, 1, "heal_hand")


## Joey FUN_005a7800: recorrido de 0x592 con token sobre p desde la zona 5 (limite 5).
func f5a7800(p: int) -> int:
	return _jy_scan(p, 0x592, 5, 5, 0, "token")


## Joey FUN_005a76e0: recorrido de 0x5ed con chain20 sobre el rival (limite 5).
func f5a76e0(p: int) -> int:
	return _jy_scan(p, 0x5ed, 0, 5, 1, "chain20")


## Joey FUN_0059dbe0: busca la identidad de `index` (f4022e0 & 0xffff) en la tabla
## nativa de 0x5ed0a8 (443 filas de 24 bytes) con la misma busqueda binaria que el
## original, incluido su limite: cuando lo y hi convergen en mid fija lo = hi para
## forzar la salida. Devuelve el indice de fila, o 0xffffffff si no aparece.
func f59dbe0(index: int) -> int:
	var id := f4022e0(index) & 0xffff
	var lo := 0
	var hi := 0x1ba
	var mid := 0xdd
	while true:
		var value := m.u16(0x5ed0a8 + mid * 24)
		if id == value:
			return mid
		if lo == hi:
			return 0xffffffff
		if value < id:
			lo = mid
		if id < value:
			hi = mid
		if (hi + lo) / 2 == mid:
			lo = hi
		mid = (hi + lo) / 2
	return 0xffffffff


## Cache de aridades por nombre de efecto (f<direccion>).
## Las columnas E de la tabla tienen distinta aridad C; _jy_effect recorta los
## argumentos sobrantes del llamador y rellena con 0 los que faltan.
var _jy_arities: Dictionary = {}


## Invoca el efecto nativo f<address> por nombre. Si no existe en la jerarquia lo
## reporta con _unported; si existe, cachea su aridad y llama con callv ajustando
## `args` a esa aridad (recorta o rellena con 0).
func _jy_effect(address: int, args: Array) -> int:
	var name := StringName("f%06x" % address)
	if not _jy_arities.has(name):
		if not has_method(name):
			return _unported(address)
		# Consultar el método concreto evita enumerar toda la jerarquía en el turno.
		_jy_arities[name] = get_method_argument_count(name)
	var arity := int(_jy_arities[name])
	var actual := args.slice(0, arity)
	while actual.size() < arity:
		actual.append(0)
	return int(callv(name, actual))


## Evalua `effect` contra su fila de la tabla 0x5ed0a8. Si falta la fila devuelve 0.
## El filtro de la columna +12 debe aceptar (0 rechaza, 1 continua, > 1 acepta) y despues el
## candidato de la columna +8 debe aceptar al menos una de las 22 zonas
## (2 jugadores x 11), invocado como [effect, (z << 8) | p]; un candidato nulo
## cuenta como aceptado. Devuelve 1 si pasa y 0 si no.
func f59dd90(effect: int, target: int, flag: int) -> int:
	var row := _s32(f59dbe0(m.u16(effect)))
	if row < 0:
		return 0
	var at := 0x5ed0a8 + row * 24
	var filter := m.u32(at + 12)
	if filter != 0:
		var result := _s32(_jy_effect(filter, [effect, target, flag]))
		if result == 0:
			return 0
		if result > 1:
			return 1
	var candidate := m.u32(at + 8)
	if candidate == 0:
		return 1
	for p in 2:
		for z in 11:
			if _jy_effect(candidate, [effect, (z << 8) | p]) != 0:
				return 1
	return 0


## Clasifica la carta `index` en un valor de orden:
## tipo 0x15 -> 3 si el subtipo es 1 (2 si no);
## tipo 0x16 -> 2 si el subtipo es 5 (1 si no);
## resto -> 2 si la identidad esta en [0x5f5, 0x39, 0x172, 0x173, 0x174, 0x76d], 1 si no.
func f57e0c0(index: int) -> int:
	f4022e0(index)
	var kind := s16(f4025d0(index))
	f402740(index)
	var subtype := s16(f402700(index))
	if kind == 0x15:
		return 3 - int(subtype != 1)
	if kind == 0x16:
		return int(subtype == 5) + 1
	var id := f4022e0(index) & 0xffff
	return 2 if id in [0x5f5, 0x39, 0x172, 0x173, 0x174, 0x76d] else 1


## Coste base del efecto `index` para `p`, segun la identidad de la carta:
## 1000 (0x191, 0x3ba, 0x406, 0x42e, 0x42f, 0x49f), 800 (0x488), 500 (0x489, 0x3f9),
## 5000 (0x1a3), 3000 (0x1f9), f5be070(pl(p) + 4) (0x4bc, 0x404) y 0 en el resto.
func f57c450(p: int, index: int) -> int:
	match f4022e0(index) & 0xffff:
		0x191, 0x3ba, 0x406, 0x42e, 0x42f, 0x49f: return 1000
		0x488: return 800
		0x489, 0x3f9: return 500
		0x4bc, 0x404: return f5be070(m.u16(JoeyMem.pl(p) + 4))
		0x1a3: return 5000
		0x1f9: return 3000
	return 0


## Joey FUN_0057eac0: valida y resuelve un efecto invocado con dos argumentos
## (ABI cdecl; ECX en Ghidra solo era residuo de registro).
## Devuelve 0 sin resolver si la carta no es 0x51 ni 0x186 y f56b440 no la admite,
## si una restriccion de tipo/subtipo la bloquea, si el objetivo tiene mayor valor
## de orden (f57e0c0) o si el coste (f57c450, mas 500 por cada 0x436 cuando el tipo
## es especial) es al menos pl(p)+4. Los avisos f45e240(0x10/0x14/0x17) solo se
## emiten si `p` es el jugador del turno. Si pasa, delega en f59dd90.
func f57eac0(effect: int, target: int) -> int:
	var bits := m.u16(effect + 2)
	var p := ((bits >> 14) & 1) ^ (bits & 1)
	var special := bits & 0x3e == 0x16
	var id := s16(f4022e0(m.u16(effect)))
	if id != 0x51 and id != 0x186 and f56b440(m.u16(effect), (m.u16(effect + 4) & 0x1fe0) >> 5) != 0:
		if p == m.u32(JoeyMem.MODE) & 1:
			f45e240(0x10)
		return 0
	var kind := s16(f4025d0(m.u16(effect)))
	if (kind == 0x15 and f5699c0(0x2ef) != 0) or (f567620(m.u16(effect), 0xffffffff) != 0 and f5699c0(0x5fa) != 0):
		if p == m.u32(JoeyMem.MODE) & 1:
			f45e240(0x14)
		return 0
	if target != 0 and _s32(f57e0c0(m.u16(effect))) < _s32(f57e0c0(m.u16(target))):
		return 0
	var cost := _s32(f57c450(p, m.u16(effect)))
	if special:
		cost += _s32(f5699c0(0x436)) * 500
	if m.u16(JoeyMem.pl(p) + 4) <= cost:
		if p == m.u32(JoeyMem.MODE) & 1:
			f45e240(0x17)
		return 0
	return f59dd90(effect, target, int(special))


## Reconstruye en memoria local un efecto de 20 bytes a partir de `packed` (dos
## u16: identidad/tipo y bits de control), `ident` (8 bits en el campo +4) y `data`
## (32 bits repartidos en +14..+19), y lo valida con f57eac0(at, 0).
## Si el efecto es de ventana (bits & 0x3000 == 0x1000), el subtipo es < 0x15 y la
## zona tiene el flag 0x20 en +0x8c, lo descarta con 0.
func f57ee80(packed: int, ident: int, data: int) -> int:
	var at := m.local(20)
	var bits := (((((packed >> 24) & 1) << 2) | ((packed >> 21) & 3)) << 6) | ((packed >> 25) & 0x3f)
	bits = (((bits << 5) | ((packed >> 16) & 0x1f)) << 1) & 0xffff
	m.set_u16(at, packed)
	m.set_u16(at + 2, bits | ((packed >> 31) & 1))
	m.set_u16(at + 4, (ident & 0xff) << 5)
	m.set_u32(at + 14, data << 16)
	m.set_u16(at + 18, data >> 16)
	if bits & 0x3000 == 0x1000 and m.u8(at + 2) & 0x3e < 0x15:
		if m.u8(JoeyMem.zone(m.u16(at + 2) & 1, (bits >> 1) & 0x1f) + 0x8c) & 0x20:
			return 0
	return f57eac0(at, 0)


## Filtro previo de un efecto de tipo 0x2000 (bits & 0x3000 == 0x2000):
## exige que no haya objetivo, que `p` sea el jugador del turno (TURN) y que
## 0xa577ec no este activo; despues comprueba f570b40(p), f56a000(p), el flag
## 0x1000000 de pl(p)+0x6d0 y la legalidad de la carta (f5709d0/f599e30).
## Devuelve 1 si pasa (tambien si el efecto no es de tipo 0x2000) y 0 si falla.
func f581050(effect: int, target: int) -> int:
	var bits := m.u16(effect + 2)
	if bits & 0x3000 == 0x2000:
		var p := bits & 1
		if target != 0 or (bits ^ m.u8(JoeyMem.TURN)) & 1 or m.u32(0xa577ec) & 1:
			return 0
		if f570b40(p) == 0 or f56a000(p) == 0 or m.u32(JoeyMem.pl(p) + 0x6d0) & 0x1000000 == 0:
			return 0
		var id := f4022e0(m.u16(effect))
		if f5709d0(p, id) == 0 or f599e30(p, id, 0) == 0:
			return 0
	return 1


## Como f581050 pero sin el flag 0x1000000 de pl(p)+0x6d0: para efectos 0x2000
## exige que no haya objetivo, turno de `p` y 0xa577ec inactivo, y valida la carta
## (f5709d0/f599e30); para el resto exige que f56a140 acepte el jugador, la zona y
## la columna derivados de los bits. Devuelve 1 si pasa y 0 si no.
func f582d80(effect: int, target: int) -> int:
	var bits := m.u16(effect + 2)
	if bits & 0x3000 == 0x2000:
		var p := bits & 1
		if target != 0 or (bits ^ m.u8(JoeyMem.TURN)) & 1 or m.u32(0xa577ec) & 1:
			return 0
		var id := f4022e0(m.u16(effect))
		if f5709d0(p, id) == 0 or f599e30(p, id, 0) == 0:
			return 0
	elif f56a140(((bits >> 14) & 1) ^ (bits & 1), bits & 1, (bits >> 1) & 0x1f) == 0:
		return 0
	return 1


## Puntero a la entrada actual de la tabla 0xa582a4, indexada por el contador u16
## de 0xa582a2 con paso de 4 bytes.
func f40cab0() -> int:
	return 0xa582a4 + m.u16(0xa582a2) * 4


## Avisa (f45e240(9)) si el valor de 0xa55048 esta en 0..11; siempre devuelve 0.
func f5929d0() -> int:
	var loc := _s32(m.u32(0xa55048))
	if loc >= 0 and loc < 12:
		f45e240(9)
	return 0


## Copia 12 bytes de 0xa55044 a 0xa5505c (m.copy toma dst, src y tamano) y devuelve 0.
func f5b88a0() -> int:
	m.copy(0xa5505c, 0xa55044, 12)
	return 0


## Devuelve 1 si alguno de los tres u32 de 0xa5505c (5c/60/64) difiere de su par
## en 0xa55044 (44/48/4c); 0 si coinciden todos.
func f5b88d0() -> int:
	return int(m.u32(0xa55064) != m.u32(0xa5504c) or m.u32(0xa5505c) != m.u32(0xa55044) or m.u32(0xa55060) != m.u32(0xa55048))


## Registra p/loc/n en 0xa55050/54/58 y prepara la resolucion de `n` elementos.
## Con loc 0 y n 10 guarda 54 = n y 58 = loc, llama a f5bee80(p, 0, 10) y devuelve 0.
## Con loc 0 y n > 4 guarda 54 = 5 y 58 = n - 5. Despues llama a f5bee80 con los
## valores (posiblemente ajustados) y devuelve 0.
func f5bdbd0(p: int, loc: int, n: int) -> int:
	m.set_u32(0xa55050, p)
	m.set_u32(0xa55054, loc)
	m.set_u32(0xa55058, n)
	if loc == 0:
		if n == 10:
			m.set_u32(0xa55054, n)
			m.set_u32(0xa55058, loc)
			f5bee80(p, 0, 10)
			return 0
		if _s32(n) > 4:
			m.set_u32(0xa55058, n - 5)
			m.set_u32(0xa55054, 5)
	f5bee80(p, loc, n)
	return 0


## Sincroniza 0xa57804/0xa57808 con el trabajo pendiente.
## Si f5beed0() esta activo y 0xa54e54 no tiene el bit 2: cuando la copia cambio
## (f5b88d0) o el bit 0 de 0xa57804 esta limpio, limpia el byte bajo de 0xa57808 y
## llama a f5bf4b0 y f5a0090. Despues refresca la copia (f5b88a0). Si el bit 0
## sigue limpio, limpia el byte bajo de 0xa57808 y llama a f5bf4b0; si esta puesto
## y f5b8910() encuentra trabajo nuevo, marca el bit 2. Devuelve 1.
## En otro caso limpia el bit 0 de 0xa57804 y el byte bajo de 0xa57808, llama a
## f5bf4b0 y devuelve 0.
func f5a0cd0() -> int:
	if f5beed0() != 0 and m.u8(0xa54e54) & 2 == 0:
		if f5b88d0() != 0 or m.u16(0xa57804) & 1 == 0:
			m.set_u16(0xa57808, m.u16(0xa57808) & 0xff00)
			f5bf4b0()
			f5a0090()
		f5b88a0()
		if m.u16(0xa57804) & 1 == 0:
			m.set_u16(0xa57808, m.u16(0xa57808) & 0xff00)
			f5bf4b0()
		elif f5b8910() != 0:
			m.set_u16(0xa57804, m.u16(0xa57804) | 4)
			return 1
		return 1
	m.set_u16(0xa57804, m.u16(0xa57804) & 0xfffe)
	m.set_u16(0xa57808, m.u16(0xa57808) & 0xff00)
	f5bf4b0()
	return 0


## Si 0xa577f8 esta activo y `p` no tiene el flag 0x40000 en pl(p)+0x6d0,
## reconstruye las marcas de zona (f5a0d60 con base 0xa55d64 y fresh = 1) y
## devuelve 1 si pl(p)+0xe no es 0; en otro caso devuelve 0.
func f5a0dd0(p: int) -> int:
	if m.u16(0xa577f8) == 0 or m.u32(JoeyMem.pl(p) + 0x6d0) & 0x40000:
		return 0
	f5a0d60(0xa55d64, p, 0, 1)
	return int(m.u16(JoeyMem.pl(p) + 0xe) != 0)


## Recalcula la mascara de 5 bits de zonas de `p` en at+10 (at = base + (p & 1) * 0xd44):
## guarda el u16 de at+12, lo limpia si `fresh`, marca el bit z por cada
## f56b730(p, z, 1) distinto de 0 y restaura at+12. `_unused` no se usa. Devuelve 0.
func f5a0d60(base: int, p: int, _unused: int, fresh: int) -> int:
	var at := base + (p & 1) * 0xd44
	var old := m.u16(at + 12)
	m.set_u16(at + 10, 0)
	if fresh != 0:
		m.set_u16(at + 12, 0)
	for z in 5:
		if f56b730(p, z, 1) != 0:
			m.set_u16(at + 10, m.u16(at + 10) | (1 << z))
	m.set_u16(at + 12, old)
	return 0


## Aplica las ventanas activas (contador en 0xa55c94) al efecto antes de validarlo.
## Sin ventanas basta con que f57e880 y f57eac0 acepten. Con ventanas recorre cada
## entrada i: inyecta su valor en los bits 6..11 de effect+2 y copia 4 bytes de
## 0xa55ca8 + i * 4 a effect+16; devuelve 1 en cuanto una entrada valida y 0 si
## ninguna lo hace.
func _jy_windows(effect: int, target: int) -> int:
	if m.u32(0xa55c94) & 0x7f00 == 0:
		return int(f57e880(effect, target) != 0 and f57eac0(effect, target) != 0)
	var i := 0
	while i < ((m.u32(0xa55c94) >> 8) & 0x7f):
		m.set_u16(effect + 2, ((m.u8(0xa55c96 + i) & 0x3f) << 6) | (m.u16(effect + 2) & 0xf03f))
		m.copy(effect + 16, 0xa55ca8 + i * 4, 4)
		if f57e880(effect, target) != 0 and f57eac0(effect, target) != 0:
			return 1
		i += 1
	return 0


## Valida un efecto fijando el bit de ventana 0x1000 y limpiando 0x2000 en effect+2.
## Avisa con f45e240(4) si el jugador del efecto (bit 0 de effect+2) coincide con
## MODE. Exige que la zona tenga el bit 2 en +6 y que f568030 acepte; con el flag
## 0x40 en effect+3 exige ademas f568310. Las cartas no permanentes (f402690 == 0)
## necesitan subtipo >= 10, y si 0x520 esta activo avisa (0x14) cuando la zona es
## del jugador de MODE; las permanentes necesitan subtipo <= 9. Termina en _jy_windows.
func f57e490(effect: int, target: int) -> int:
	if (m.u8(JoeyMem.MODE) ^ m.u8(effect + 2)) & 1 == 0:
		f45e240(4)
	if m.u16(effect) == 0:
		return 0
	var bits := (m.u16(effect + 2) & 0xdfff) | 0x1000
	m.set_u16(effect + 2, bits)
	if m.u8(JoeyMem.zone(bits & 1, (bits >> 1) & 0x1f) + 6) & 2 == 0 or f568030(m.u16(effect)) == 0:
		return 0
	if m.u8(effect + 3) & 0x40 and f568310(m.u16(effect)) == 0:
		return 0
	if f402690(m.u16(effect)) == 0:
		if m.u8(effect + 2) & 0x3e < 10:
			return 0
		if f5709d0(0, 0x520) != 0 and (((m.u16(effect + 2) >> 14) & 1) ^ (m.u16(effect + 2) & 1)) == m.u8(JoeyMem.MODE) & 1:
			f45e240(0x14)
	elif m.u8(effect + 2) & 0x3e > 9:
		return 0
	return _jy_windows(effect, target)


## Valida un efecto limpiando los bits 0x3000 de effect+2 (sin forzar ventana).
## Avisa con f45e240(4) si el jugador del efecto coincide con MODE y rechaza los
## que tienen 0x4000. Para el subtipo 0x16: si la carta no es permanente exige
## f56a430, el turno (TURN), tipo 0x16 y 0x49c inactivo; si es permanente exige
## f5682d0. Para el resto exige subtipo >= 10 y que la zona no tenga el bit 2 y si
## el 0x400. Avisa (0x14) si 0x520 esta activo y la zona es del jugador de MODE, y
## termina en _jy_windows.
func f57e650(effect: int, target: int) -> int:
	if m.u16(effect) == 0:
		return 0
	if (m.u8(effect + 2) ^ m.u8(JoeyMem.MODE)) & 1 == 0:
		f45e240(4)
	m.set_u16(effect + 2, m.u16(effect + 2) & 0xcfff)
	var bits := m.u16(effect + 2)
	if bits & 0x4000:
		return 0
	if bits & 0x3e == 0x16:
		if f402690(m.u16(effect)) == 0:
			if f56a430(bits & 1, m.u16(effect)) == 0 or (bits ^ m.u8(JoeyMem.TURN)) & 1:
				return 0
			if s16(f4025d0(m.u16(effect))) != 0x16 or f5699c0(0x49c) != 0:
				return 0
		elif f5682d0(m.u16(effect)) == 0:
			return 0
	else:
		if f402690(m.u16(effect)) != 0 or bits & 0x3e < 10:
			return 0
		var flags := m.u16(JoeyMem.zone(bits & 1, (bits >> 1) & 0x1f) + 6)
		if flags & 2 or flags & 0x400 == 0:
			return 0
	if f402690(m.u16(effect)) == 0 and f5709d0(0, 0x520) != 0 and (((m.u16(effect + 2) >> 14) & 1) ^ (m.u16(effect + 2) & 1)) == m.u8(JoeyMem.MODE) & 1:
		f45e240(0x14)
	return _jy_windows(effect, target)


## Comprueba la legalidad del objetivo del efecto.
## Sin objetivo, para cartas de valor < 2 (f57e0c0) exige que los bits 6..11 esten
## limpios (o carta permanente de subtipo distinto de 0x16) y que la identidad este
## en [0x428, 0x1a0, 0x243, 0x489] o que sea el turno de `p` en fase 4/8; avisa
## (0x16) si `p` es el jugador de MODE.
## Con objetivo exige valor no menor que el del objetivo y >= 2, y que f57ea00 no
## encuentre la carta en las colas. Si 0xa577ec esta activo y f5683f0 falla, avisa
## (0x15). Devuelve 1 si es legal y 0 si no.
func f57e880(effect: int, target: int) -> int:
	var bits := m.u16(effect + 2)
	var p := ((bits >> 14) & 1) ^ (bits & 1)
	if target == 0:
		if _s32(f57e0c0(m.u16(effect))) < 2:
			var valid := false
			if bits & 0xfc0 == 0 or (f402690(m.u16(effect)) != 0 and m.u8(effect + 2) & 0x3e != 0x16):
				var id := f4022e0(m.u16(effect)) & 0xffff
				valid = id in [0x428, 0x1a0, 0x243, 0x489]
				valid = valid or (m.u8(JoeyMem.TURN) & 1 == p and m.u32(JoeyMem.TURN) & 0xe in [4, 8])
			if not valid:
				if p == m.u32(JoeyMem.MODE) & 1:
					f45e240(0x16)
				return 0
	else:
		if _s32(f57e0c0(m.u16(effect))) < _s32(f57e0c0(m.u16(target))) or _s32(f57e0c0(m.u16(effect))) < 2:
			return 0
		if f57ea00(bits & 1, (bits >> 1) & 0x1f) != 0:
			return 0
	if m.u32(0xa577ec) & 1 and f5683f0(m.u16(effect), (m.u16(effect + 2) & 0xfc0) >> 6) == 0:
		if p == m.u32(JoeyMem.MODE) & 1:
			f45e240(0x15)
		return 0
	return 1


## Ejecuta la columna +0x10 (0x5ed0b8) de la fila del efecto: sin fila o sin
## funcion devuelve 1 (aceptado); si no, el resultado de _jy_effect.
func f59de30(effect: int, target: int) -> int:
	var row := _s32(f59dbe0(m.u16(effect)))
	if row < 0:
		return 1
	var address := m.u32(0x5ed0b8 + row * 24)
	return 1 if address == 0 else _jy_effect(address, [effect, target])


## Ejecuta la columna +0x14 (0x5ed0bc) de la fila del efecto: sin fila o sin
## funcion devuelve 1 (aceptado); si no, el resultado de _jy_effect.
func f59de70(effect: int, target: int) -> int:
	var row := _s32(f59dbe0(m.u16(effect)))
	if row < 0:
		return 1
	var address := m.u32(0x5ed0bc + row * 24)
	return 1 if address == 0 else _jy_effect(address, [effect, target])


## Ejecuta la columna +4 (0x5ed0ac) de la fila del efecto y trunca el resultado a
## 16 bits: sin fila o sin funcion devuelve 0.
func f59deb0(effect: int, target: int) -> int:
	var row := _s32(f59dbe0(m.u16(effect)))
	if row < 0:
		return 0
	var address := m.u32(0x5ed0ac + row * 24)
	return 0 if address == 0 else _jy_effect(address, [effect, target]) & 0xffff


## Puentes de presentacion: conservan las escrituras de reglas; el texto y las
## ventanas son eventos. El controlador sin pantalla aporta las mismas elecciones
## que la interfaz.
## `phase_choice` es la eleccion de fase que f481a10 usa en lugar de la interfaz.
var phase_choice := 0


## Puente de 0x481a10: delega en _frontier con la eleccion de fase actual.
func f481a10() -> int:
	return _frontier(0x481a10, [], phase_choice)


## Muestra el texto `text`: limpia 0xa558b4 y 0xa53770, marca 0xa53774 = 1 y
## delega en _frontier (0x5bf800).
func f5bf800(text: int) -> int:
	m.set_u16(0xa558b4, 0)
	m.set_u32(0xa53770, 0)
	m.set_u8(0xa53774, 1)
	return _frontier(0x5bf800, [text], 0)


## Prepara una ventana de tipo `kind`: guarda kind en 0xa53770 y `argument` en
## 0xa53758, y delega en _frontier (0x5bf9a0).
func f5bf9a0(kind: int, argument: int) -> int:
	m.set_u32(0xa53770, kind)
	m.set_u32(0xa53758, argument)
	return _frontier(0x5bf9a0, [kind, argument], 0)


## Puente de 0x5bf9c0: delega en _frontier sin argumentos.
func f5bf9c0() -> int:
	return _frontier(0x5bf9c0, [], 0)


## Busca la zona (jugador `p`, zona `z`) en las colas de activacion/resolucion
## (entradas de 20 bytes). Recorre dos pares contador/base ([0xa55c80, 0xa55b42] y
## [0xa55c84, 0xa558c2]) y devuelve 1 si alguna entrada coincide en jugador (bit 0)
## y zona (bits 1..5); en zonas de hechizo (5..10) ignora las entradas con 0x3000.
func f57ea00(p: int, z: int) -> int:
	var spell_zone := _s32(z) >= 5 and _s32(z) <= 10
	for pair in [[0xa55c80, 0xa55b42], [0xa55c84, 0xa558c2]]:
		for i in range(m.u16(pair[0])):
			var bits := m.u16(pair[1] + i * 20)
			if (bits & 1) == p and (bits >> 1 & 31) == z and (not spell_zone or (bits & 0x3000) == 0):
				return 1
	return 0


## Empaqueta un mensaje en un buffer local de 256 bytes: cabecera u16 con `op` y,
## si `count` > 0, `count` bytes copiados de `source` detras. Contabiliza el ACK
## (f5bd0f0) y envia op + carga con f443e40; el transporte 443e40 pertenece a la red.
func f5bd090(op: int, source: int, count: int) -> int:
	var packet := m.local(256)
	m.set_u16(packet, op)
	if _s32(count) > 0:
		m.copy(packet + 2, source, count)
	f5bd0f0(op & 0xffff, 1)
	f443e40(packet, (count + 2) & 0xffffffff)
	return 0


## Ajusta el contador de ACK de cuatro bits (bits 21..24 de 0xa58260) solo para
## los `op` de la lista: suma 0x200000 (1 en el campo) si `sent` no es 0 y resta
## 0x200000 si no, tratando el campo como entero con signo y conservando el
## desbordamiento. El resto de bits de 0xa58260 no cambia. Devuelve 0.
func f5bd0f0(op: int, sent: int) -> int:
	if op in [0xf002, 0xf003, 0xf041, 0xf042, 0xf051, 0xf052, 0xf053,
			0xf054, 0xf055, 0xf056, 0xf05a, 0xf05b, 0xf071, 0xf073,
			0xf081, 0xf082, 0xf091, 0xf092, 0xf0a1, 0xf0a2]:
		var state := m.u32(0xa58260)
		var signed_counter := _s32((state & 0xffe00000) << 7) >> 7
		var delta := 0x200000 if sent != 0 else -0x200000
		m.set_u32(0xa58260, state ^ ((signed_counter + delta ^ state) & 0x1e00000))
	return 0


## Resultado del duelo en el estado de la aplicacion: f44b9e0 solo reenvia a f44baf0.
## No persiste archivos; ademas deja registrada la diferencia de victorias de un match.
func f44b9e0(result: int) -> int:
	return f44baf0(result)


## Registra `result` en 0x5f3257 + indice (0x5f325b) si el modo 0x5f3294 es 0, 1 o 3.
## En los modos 0 y 3 guarda tambien el resultado en 0x5f3254. En el modo 1 cuenta
## las victorias por jugador (indice de 0x5f3258.. & 3), calcula la diferencia y
## fija 0x5f3254 a 1 (ventaja +2, o +1 con 3 partidas), 2 (-2, o -1 con 3) o
## 3 (empate con 3). Devuelve 0.
func f44baf0(result: int) -> int:
	var kind := m.u32(0x5f3294)
	if kind not in [0, 1, 3]:
		return 0
	m.set_u8(0x5f3257 + m.u8(0x5f325b), result)
	if kind != 1:
		m.set_u32(0x5f3254, result)
		return 0
	var count := m.u8(0x5f325b)
	var wins := [0, 0, 0, 0]
	for i in range(count):
		wins[m.u8(0x5f3258 + i) & 3] += 1
	var lead: int = wins[1] - wins[2]
	if lead == 2 or (count == 3 and lead == 1):
		m.set_u32(0x5f3254, 1)
	elif lead == -2 or (count == 3 and lead == -1):
		m.set_u32(0x5f3254, 2)
	elif count == 3 and lead == 0:
		m.set_u32(0x5f3254, 3)
	return 0


## Wrappers de 0x5b9470 que el decompilado fusiona con otras ramas
## (ASM 0x5b9570..0x5b95cc): cada sufijo llama a f408470 o f404920 con un
## argumento fijo.
func _c5b9470_2a() -> int:
	return f408470(1)


func _c5b9470_2b() -> int:
	return f408470(0)


func _c5b9470_2d() -> int:
	return f404920(0)


func _c5b9470_2e() -> int:
	return f404920(1)


func _c5b9470_2f() -> int:
	return f404920(2)


func _c5b9470_30() -> int:
	return f404920(3)


func _c5b9470_31() -> int:
	return f404920(4)


func _c5b9470_32() -> int:
	return f404920(5)
