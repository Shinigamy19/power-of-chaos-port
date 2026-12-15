class_name JoeyPortZE
extends JoeyPortZD
## Etapa 5: IA central 5b1610..5b3fa0. Fuentes C y ASM del ejecutable Joey.
## Los predicados leen el descriptor nativo de 20 bytes; no sustituyen efectos E.
##
## Cada funcion conserva en su nombre la direccion de la rutina original (f5b1610 es
## FUN_005b1610) y opera sobre la memoria del ejecutable (JoeyMem) con los mismos
## desplazamientos que el original. Los helpers _je_* arman y anotan ese descriptor de
## 20 bytes (m.local(20)): _je_p lee el jugador, _je_local lo construye, _je_chosen
## guarda la eleccion en el bloque 0xa57800 y _je_target fija el objetivo elegido.


## Auxiliar local: jugador (0/1) del descriptor en `at`: bit 0 del u16 en at+2.
func _je_p(at: int) -> int:
	return m.u8(at + 2) & 1


## Auxiliar local: arma en la pila un descriptor de 20 bytes (m.local(20)) y devuelve su
## direccion: +0 u16 indice de carta, +2 u16 con el jugador en el bit 0 y la zona en los
## bits 1-5, +4 u16 ident(entry) << 5 (identidad de la entrada, ver JoeyMem.ident).
func _je_local(index: int, p: int, z: int, entry: int) -> int:
	var at := m.local(20)
	m.set_u16(at, index)
	m.set_u16(at + 2, (p & 1) | ((z & 0x1f) << 1))
	m.set_u16(at + 4, JoeyMem.ident(entry) << 5)
	return at


## Auxiliar local: anota la eleccion de la IA en el bloque 0xa57800. Escribe el indice en
## 0xa57802 (u16) y la identidad de la entrada en 0xa5780e (u8); en 0xa57808 (u16) conserva
## solo el byte bajo; en 0xa57804 (u32) limpia los bits 5-6 y fija 0x1a. En 0xa5780a (u16)
## conserva el byte bajo, pone el jugador en el bit 8 y aplica un XOR con 0x1600 si la carta
## salio de la mano o con (z / 5) * 0xa00 si salio del campo; 0xa5780c (u8) guarda z en la
## mano o z % 5 en el campo.
func _je_chosen(p: int, z: int, index: int, entry: int, hand: bool = false) -> void:
	m.set_u16(0xa57808, m.u16(0xa57808) & 0xff)
	m.set_u16(0xa57802, index)
	m.set_u8(0xa5780e, JoeyMem.ident(entry))
	var high := 0x1600 if hand else (z / 5) * 0xa00
	m.set_u16(0xa5780a, (m.u16(0xa5780a) & 0xff | ((p & 1) << 8)) ^ high)
	m.set_u8(0xa5780c, z if hand else z % 5)
	m.set_u32(0xa57804, (m.u32(0xa57804) & 0xffffff9f) | 0x1a)


## Joey FUN_005b1610: coloca la carta `index` de la mano de p en el campo. `refs` es un
## arreglo de pares u8 (jugador, zona) con las zonas de los tributos: se limpian `count`
## objetos de 0x90 bytes. La zona de destino z la da f56a030(p); en su entrada (u32) se
## escribe el indice en los bits 0-11 y se ponen las banderas de posicion de ataque (bit 0
## del u16 en +6 a 0) y boca arriba (bit 1 a 1). Devuelve z.
func f5b1610(p: int, index: int, count: int, refs: int) -> int:
	for i in range(maxi(0, count)):
		m.clear(JoeyMem.zone(m.u8(refs + i * 2), m.u8(refs + i * 2 + 1)), 0x90)
	var z := _s32(f56a030(p))
	var at := JoeyMem.zone(p, z)
	m.set_u32(at, m.u32(at) ^ ((m.u32(at) ^ index) & 0xfff))
	m.set_u16(at + 6, (m.u16(at + 6) & 0xfffe) | 2)
	return z


## Joey FUN_005b16c0: elige un indice de la mano de p o devuelve -1 (0xffffffff).
## Primero, solo si f5ae9c0(p, 0xffffffff, 1) da -1 (best_field) y f56a000(p), busca ids
## fijos que responden a la situacion del rival; f56d340(p, id) da el indice de esa carta
## en la mano o -1: 500 y 0x21c si el rival tiene monstruos (f569d50 > 0); 0x1ab y 0x65 si
## f56a8e0(p, 0x16) o f56a8e0(p, 0x15) son > 0; 0x21b y 0x24e con la mano corta (< 3
## cartas, o al menos dos menos que el rival); 0x246 y 0x27 si f5699a0(rival, 0x15b) o
## f5699a0(rival, 0x148) son > 0; 0x109 si f56a320(rival, 0, 0, 1) > 1; 0x249 y 0xdf si
## f56aa50(rival, 0) es > 1 o > 0; 0x48b y 0x452 si f5afe90(p) < 0.
## Despues puntua la mano: opponent es el mayor ATK (f56f690) de los monstruos rivales y
## best el mayor ATK propio del campo (f5affd0). Por cada carta util (f5aab90) que
## f5ae3e0(p, 2, id) no rechace actualiza la eleccion si su valor max(ATK, DEF base)
## supera a best y alcanza a opponent, o si es de nivel 5+; en ambos casos exige
## (nivel > 4 o f56a000(p)) y f5aee70(p, index, 0). Sin eleccion y con f56a000(p), acepta
## la primera carta de nivel < 5 util que f5ae3e0(p, 2 - peligro, id) no rechace, donde
## peligro es f5b3d30(p) != 0.
func f5b16c0(p: int) -> int:
	var best_field := _s32(f5ae9c0(p, 0xffffffff, 1))
	if best_field == -1 and f56a000(p):
		var q := 1 - p
		if _s32(f569d50(q)) > 0:
			for id in [500, 0x21c]:
				var hand := f56d340(p, id)
				if _s32(hand) >= 0:
					return hand
		for pair in [[0x16, 0x1ab], [0x15, 0x65]]:
			if _s32(f56a8e0(p, pair[0])) > 0:
				var hand := f56d340(p, pair[1])
				if _s32(hand) >= 0:
					return hand
		var own_hand := m.u8(JoeyMem.pl(p) + 8)
		if own_hand < 3 or own_hand + 2 < m.u8(JoeyMem.pl(q) + 8):
			for id in [0x21b, 0x24e]:
				var hand := f56d340(p, id)
				if _s32(hand) >= 0:
					return hand
		for pair in [[0x15b, 0x246], [0x148, 0x27]]:
			if _s32(f5699a0(q, pair[0])) > 0:
				var hand := f56d340(p, pair[1])
				if _s32(hand) >= 0:
					return hand
		if _s32(f56a320(q, 0, 0, 1)) > 1:
			var hand := f56d340(p, 0x109)
			if _s32(hand) >= 0:
				return hand
		if _s32(f56aa50(q, 0)) > 1:
			var hand := f56d340(p, 0x249)
			if _s32(hand) >= 0:
				return hand
		if _s32(f56aa50(q, 0)) > 0:
			var hand := f56d340(p, 0xdf)
			if _s32(hand) >= 0:
				return hand
		if _s32(f5afe90(p)) < 0:
			for id in [0x48b, 0x452]:
				var hand := f56d340(p, id)
				if _s32(hand) >= 0:
					return hand
	var opponent := 0
	for z in range(5):
		opponent = maxi(opponent, _s32(f56f690(1 - p, z)))
	var best := _s32(f5affd0(p, p, 0xffffffff, 1, 0))
	var chosen := -1
	for i in range(m.u8(JoeyMem.pl(p) + 8)):
		var index := m.u16(JoeyMem.pl(p) + 0x6d4 + i * 4) & 0xfff
		var value := maxi(f402800(index) & 0xffff, f4027b0(index) & 0xffff)
		if f5aab90(p, index) and f5ae3e0(p, 2, f4022e0(index)) == 0:
			if (best < value and opponent <= value) or (best_field != -1 and (f4026c0(index) & 0xffff) > 4):
				if ((f4026c0(index) & 0xffff) > 4 or f56a000(p)) and f5aee70(p, index, 0):
					chosen = i
					best = value
	if chosen >= 0:
		return chosen
	if f56a000(p):
		var danger := f5b3d30(p)
		for i in range(m.u8(JoeyMem.pl(p) + 8)):
			var index := m.u16(JoeyMem.pl(p) + 0x6d4 + i * 4) & 0xfff
			if (f4026c0(index) & 0xffff) < 5 and f5aab90(p, index):
				if f5ae3e0(p, 2 - int(danger != 0), f4022e0(index)) == 0:
					return i
	return 0xffffffff


## Joey FUN_005b1b50: 1 si el jugador del descriptor no coincide con el bit 0 de
## JoeyMem.TURN (turno), 0 si coincide.
func f5b1b50(at: int) -> int:
	return (m.u16(at + 2) ^ m.u16(JoeyMem.TURN)) & 1


## Joey FUN_005b1b70: 1 si el u16 en at+0x12 alcanza los LP del rival (u16 en
## JoeyMem.pl(1 - p) + 4, ver JoeyMem.P_LP) o no supera el u16 en at+0x10.
func f5b1b70(at: int) -> int:
	return int(m.u16(JoeyMem.pl(1 - _je_p(at)) + 4) <= m.u16(at + 0x12) or m.u16(at + 0x12) <= m.u16(at + 0x10))


## Joey FUN_005b1bb0: 1 si el rival tiene boca arriba alguna carta en las zonas 5-9
## (magia/trampa) que f598b50(q, z, carta) acepte.
func f5b1bb0(at: int) -> int:
	var q := 1 - _je_p(at)
	for z in range(5, 10):
		var card := m.u32(JoeyMem.zone(q, z)) & 0xfff
		if card and m.u8(JoeyMem.zone(q, z) + 6) & 2 and f598b50(q, z, card):
			return 1
	return 0


## Joey FUN_005b1c30: 1 si la lista de eventos (0xa55c94: contador en los bits 8-14, tipos
## u8 en 0xa55c96 + i, entradas u32 en 0xa55ca8 + i * 4) tiene un evento de tipo 0x15 en el
## que el jugador (bit 8 de la entrada) coincide con el del descriptor y su carta
## (f5687d0(event & 0xff) da la referencia, 0x1000 se salta, y f5700f0 la entrada) es de
## nivel > 4, o la carta es 0x2f/0x23d con el propietario (bit 12) en el jugador del
## descriptor.
func f5b1c30(at: int) -> int:
	for i in range((m.u32(0xa55c94) >> 8) & 0x7f):
		var event := m.u32(0xa55ca8 + i * 4)
		if m.u8(0xa55c96 + i) == 0x15:
			var ref := f5687d0(event & 0xff)
			if ref != 0x1000:
				var card := m.u32(f5700f0(ref & 0xff, (ref >> 8) & 0xff, ref >> 16))
				if (event >> 8) & 1 == _je_p(at) and (f4026c0(card & 0xfff) & 0xffff) > 4:
					return 1
				if s16(f4022e0(card & 0xfff)) in [0x2f, 0x23d] and (card >> 12) & 1 == _je_p(at):
					return 1
	return 0


## Joey FUN_005b1d30: 1 si el rival tiene algun monstruo en el campo (f569d50 > 0).
func f5b1d30(at: int) -> int:
	return int(_s32(f569d50(1 - _je_p(at))) > 0)


## Joey FUN_005b1d60: 1 si el rival tiene dos monstruos boca arriba con atributos
## distintos (f402650, solo valores < 7).
func f5b1d60(at: int) -> int:
	var attribute := 0
	var q := 1 - _je_p(at)
	for z in range(5):
		var card := m.u32(JoeyMem.zone(q, z)) & 0xfff
		if card and m.u8(JoeyMem.zone(q, z) + 6) & 2:
			var value := f402650(card) & 0xffff
			if value != attribute and value < 7:
				if attribute != 0:
					return 1
				attribute = value
	return 0


## Joey FUN_005b1e00: 0 solo si f5aef10(p) < 2, los LP propios (pl+4) superan 1000 y el
## u16 en at+0x10 es menor que 1500; 1 en cualquier otro caso.
func f5b1e00(at: int) -> int:
	var p := _je_p(at)
	return int(not (_s32(f5aef10(p)) < 2 and m.u16(JoeyMem.pl(p) + 4) > 1000 and m.u16(at + 0x10) < 1500))


## Joey FUN_005b1e50: 1 si es el turno del rival (bit 0 de JoeyMem.TURN) con los bits 1-3
## a 0, f5afe90(p) < 1 y f569d90(rival, 1, 1) no es 0.
func f5b1e50(at: int) -> int:
	var p := _je_p(at)
	if m.u8(JoeyMem.TURN) & 1 == 1 - p and m.u8(JoeyMem.TURN) & 0xe == 0:
		if _s32(f5afe90(p)) < 1 and f569d90(1 - p, 1, 1):
			return 1
	return 0


## Joey FUN_005b1eb0: 1 si p tiene menos monstruos (f569d50) que el rival.
func f5b1eb0(at: int) -> int:
	return int(_s32(f569d50(_je_p(at))) < _s32(f569d50(1 - _je_p(at))))


## Joey FUN_005b1ef0: f56ce40 con el rival (1 - p) y 1.
func f5b1ef0(at: int) -> int:
	return f56ce40(1 - _je_p(at), 1)


## Joey FUN_005b1f10: con JoeyMem.TURN & 0xe == 10, 1 si el rival tiene alguna carta en
## las zonas 5-10 sin el bit 2 del u8 en zona+7 (bandera 0x400 del u16 de banderas).
func f5b1f10(at: int) -> int:
	if m.u8(JoeyMem.TURN) & 0xe == 10:
		for z in range(5, 11):
			var zone := JoeyMem.zone(1 - _je_p(at), z)
			if m.u32(zone) & 0xfff and m.u8(zone + 7) & 4 == 0:
				return 1
	return 0


## Joey FUN_005b1f70: evalua con f5aff10, que deja dos s32 en un local de 8 bytes (se lee
## el primero). 1 si la estimacion del rival (f5aff10(1 - p)) es no negativa y menor que
## los LP propios, y alcanza los LP del rival o supera 1499 con rival - estimacion menor
## que los LP propios. Si no, repite con la estimacion propia (f5aff10(p)) y da 1 si es no
## negativa, menor que los LP propios y los del rival no la superan.
func f5b1f70(at: int) -> int:
	var p := _je_p(at)
	var out := m.local(8)
	f5aff10(1 - p, out, out + 4, 1)
	var score := _s32(m.u32(out))
	var life := m.u16(JoeyMem.pl(p) + 4)
	var enemy := m.u16(JoeyMem.pl(1 - p) + 4)
	if score >= 0 and score < life:
		if enemy <= score or (score > 1499 and enemy - score < life):
			return 1
	f5aff10(p, out, out + 4, 1)
	score = _s32(m.u32(out))
	return int(score >= 0 and score < life and enemy <= score)


## Joey FUN_005b2090: 1 si los LP del rival no superan f569d50(1 - p) * 500, o si el
## rival tiene mas de un monstruo (f569d50 > 1).
func f5b2090(at: int) -> int:
	var p := _je_p(at)
	if m.u16(JoeyMem.pl(1 - p) + 4) <= _s32(f569d50(1 - p)) * 500:
		return 1
	return int(_s32(f569d50(1 - p)) > 1)


## Joey FUN_005b2110: f5aef10(p) si f569d90(rival, 0, 0) + f569d90(p, 0, 0) > 2; 0 si no.
func f5b2110(at: int) -> int:
	var p := _je_p(at)
	if _s32(f569d90(1 - p, 0, 0)) + _s32(f569d90(p, 0, 0)) > 2:
		return f5aef10(p)
	return 0


## Joey FUN_005b2160: 1 si los LP del rival no superan 500 por cada carta de las zonas
## 0-4 (de ambos jugadores) que acepte f567990. Si no, cuenta los monstruos rivales boca
## abajo: 0 si alguno propio boca abajo pasa f567620 y, si no, 1 cuando hay alguno rival.
func f5b2160(at: int) -> int:
	var count := 0
	for p in range(2):
		for z in range(5):
			var card := m.u32(JoeyMem.zone(p, z)) & 0xfff
			if card and f567990(card):
				count += 1
	var p := _je_p(at)
	if m.u16(JoeyMem.pl(1 - p) + 4) <= count * 500:
		return 1
	count = 0
	for z in range(5):
		var enemy := JoeyMem.zone(1 - p, z)
		if m.u32(enemy) & 0xfff and m.u8(enemy + 6) & 2 == 0:
			count += 1
		var own := JoeyMem.zone(p, z)
		if m.u32(own) & 0xfff and m.u8(own + 6) & 2 == 0 and f567620(m.u16(own) & 0xfff, 0xffffffff):
			return 0
	return int(count > 0)


## Joey FUN_005b22a0: 1 si p tiene en las zonas 0-4 un monstruo boca arriba con
## f56aa70(p, z) > 0.
func f5b22a0(at: int) -> int:
	var p := _je_p(at)
	for z in range(5):
		var zone := JoeyMem.zone(p, z)
		if m.u32(zone) & 0xfff and m.u8(zone + 6) & 2 and _s32(f56aa70(p, z)) > 0:
			return 1
	return 0


## Joey FUN_005b2310: 1 si la lista de eventos (0xa55c94: contador en los bits 8-14, tipos
## en 0xa55c96 + i, u32 en 0xa55ca8 + i * 4) tiene un evento de tipo 5-7 del rival (bits 8
## y 9-12 de la entrada: jugador y zona) cuya zona esta boca arriba, f56c510 lo acepta, su
## ATK es < 2001 y f569300(p, id de la carta) tambien.
func f5b2310(at: int) -> int:
	for i in range((m.u32(0xa55c94) >> 8) & 0x7f):
		var kind := m.u8(0xa55c96 + i)
		var ref := m.u16(0xa55ca8 + i * 4)
		var p := (ref >> 8) & 1
		var z := (ref >> 9) & 15
		if kind > 4 and kind < 8 and p != _je_p(at):
			if m.u8(JoeyMem.zone(p, z) + 6) & 2 and f56c510(p, z):
				if _s32(f56f690(p, z)) < 2001 and f569300(p, f4022e0(m.u16(JoeyMem.zone(p, z)) & 0xfff)):
					return 1
	return 0


## Joey FUN_005b2450: 0 si hay un evento de tipo 5-7 del jugador del descriptor (bit 0 del
## byte 0xa55ca9 + i * 4); si no, 1 cuando f5afe90(p) < 0.
func f5b2450(at: int) -> int:
	for i in range((m.u32(0xa55c94) >> 8) & 0x7f):
		var kind := m.u8(0xa55c96 + i)
		if kind > 4 and kind < 8 and _je_p(at) == m.u8(0xa55ca9 + i * 4) & 1:
			return 0
	return int(_s32(f5afe90(_je_p(at))) < 0)


## Joey FUN_005b24c0: 1 si algun monstruo boca arriba del rival supera en ATK (f56f690)
## el mayor ATK o DEF (f56f690/f56f6b0) de los monstruos propios.
func f5b24c0(at: int) -> int:
	var p := _je_p(at)
	var maximum := 0
	for z in range(5):
		maximum = maxi(maximum, _s32(f56f690(p, z)))
		maximum = maxi(maximum, _s32(f56f6b0(p, z)))
	for z in range(5):
		if m.u8(JoeyMem.zone(1 - p, z) + 6) & 2 and maximum < _s32(f56f690(1 - p, z)):
			return 1
	return 0


## Joey FUN_005b2580: 1 si f56cdc0(p) no es 0 y algun monstruo boca arriba del rival
## tiene nivel (f4026c0) distinto de 0 y menor o igual que f56cdc0(p).
func f5b2580(at: int) -> int:
	var p := _je_p(at)
	var count := _s32(f56cdc0(p))
	if count:
		for z in range(5):
			var zone := JoeyMem.zone(1 - p, z)
			var card := m.u16(zone) & 0xfff
			if card and m.u8(zone + 6) & 2:
				var level := f4026c0(card) & 0xffff
				if level != 0 and level <= count:
					return 1
	return 0


## Joey FUN_005b2620: bit 0 de at+2 negado, XOR bit 0 de JoeyMem.TURN; es el complemento
## de f5b1b50.
func f5b2620(at: int) -> int:
	return ((~m.u16(at + 2)) & 1) ^ (m.u8(JoeyMem.TURN) & 1)


## Joey FUN_005b2640: predicado de batalla para el efecto 0x480 (bits 6-11 de at+2).
## Lee JoeyMem.BATTLE: atacante en el bit 0, defensor en el bit 1, zona atacante en los
## bits 8-10 y defensora en los bits 11-13 (ataque directo si la defensora es > 4).
## attack es el ATK del atacante (f56f690) y defense la DEF del defensor (f56f6b0) si
## esta en posicion de defensa (bit 0 de sus banderas), si no su ATK. Decide por id de
## carta (f4022e0) con enemy_attacking = el atacante es el rival:
## - 0x2ad, 0x3de: 1 si ataca el rival.
## - 0x3c0: 0 si no ataca el rival; si no, 1 si con ataque directo los LP propios son
##   <= attack, sin directo defense <= attack, o attack >= 1500.
## - 0x3b1: 0 si no ataca el rival o es directo; si el defensor no pasa f567620:
##   1 si attack >= defense y defense >= 1800; si pasa, 1 si el defensor esta boca
##   arriba (bit 1 de sus banderas).
## - 0x28a: 1 si ataca el rival, no es directo, attack >= defense y f569d90(p, 1, 0).
## - 0x15c, 0x44a: 0 si es 0x44a y f5aef10(p) == 0, o si no ataca el rival; 1 si
##   f5699a0(p, 0x15c); si no, con directo 1 si attack >= los LP propios y, sin directo,
##   si attack es igual a la estimacion f5aff10(1 - p) (primer s32).
## - 0x52b: 1 si ataca el rival y el nivel (f4026c0) de su carta es > 3.
## - 0x4be: si ataca el rival, 1 si los LP del rival son <= attack o attack > 1499; si
##   no, 1 si con directo los LP propios son <= attack y, sin directo, defense <= attack.
## - 0x447, 0x4dd, 0x76e: 1 si ataca el rival, es directo y p no tiene monstruos
##   (f569d50 == 0).
## - 0x525: 1 si ataca el rival, no es directo y defense <= attack, y hay otra zona
##   propia que no sea la defensora, no este en defensa y tenga ATK > attack.
## - 0x5f9: 0 si no ataca el rival, es directo o attack < defense; 1 si hay otra zona
##   rival boca arriba con ATK < defense.
## - 0x41f, 0x420, 1099, 0x590: si ataca el rival: con directo, 1 si los LP propios son
##   <= attack (y llama a f569d90(rival, 1, 1) si attack < 1500); sin directo, 1 si
##   defense <= attack o f5b3d30(p).
## Cualquier otro id devuelve 0.
func f5b2640(at: int) -> int:
	if m.u16(at + 2) & 0xfc0 != 0x480:
		return 0
	var p := _je_p(at)
	var battle := m.u16(JoeyMem.BATTLE)
	var attacker := battle & 1
	var defender := (battle >> 1) & 1
	var az := (battle >> 8) & 7
	var dz := (battle >> 11) & 7
	var direct := dz > 4
	var attack := _s32(f56f690(attacker, az))
	var defense := 0
	if not direct:
		defense = _s32(f56f6b0(defender, dz) if m.u8(JoeyMem.zone(defender, dz) + 6) & 1 else f56f690(defender, dz))
	var id := f4022e0(m.u16(at)) & 0xffff
	var enemy_attacking := attacker == 1 - p
	match id:
		0x2ad, 0x3de:
			return int(enemy_attacking)
		0x3c0:
			if not enemy_attacking:
				return 0
			return int((m.u16(JoeyMem.pl(p) + 4) <= attack if direct else defense <= attack) or attack >= 1500)
		0x3b1:
			if not enemy_attacking or direct:
				return 0
			if f567620(m.u32(JoeyMem.zone(defender, dz)) & 0xfff, 0xffffffff) == 0:
				return int(attack >= defense and defense >= 1800)
			return (m.u8(JoeyMem.zone(defender, dz) + 6) >> 1) & 1
		0x28a:
			return int(enemy_attacking and not direct and attack >= defense and f569d90(p, 1, 0) != 0)
		0x15c, 0x44a:
			if id == 0x44a and f5aef10(p) == 0:
				return 0
			if not enemy_attacking:
				return 0
			if f5699a0(p, 0x15c):
				return 1
			if direct:
				return int(attack >= m.u16(JoeyMem.pl(p) + 4))
			var local := m.local(8)
			f5aff10(1 - p, local, local + 4, 1)
			return int(attack == _s32(m.u32(local)))
		0x52b:
			return int(enemy_attacking and (f4026c0(m.u16(JoeyMem.zone(attacker, az)) & 0xfff) & 0xffff) > 3)
		0x4be:
			if enemy_attacking:
				if m.u16(JoeyMem.pl(1 - p) + 4) <= attack or attack > 1499:
					return 1
				return int(m.u16(JoeyMem.pl(p) + 4) <= attack if direct else defense <= attack)
		0x447, 0x4dd, 0x76e:
			return int(enemy_attacking and direct and f569d50(p) == 0)
		0x525:
			if enemy_attacking and not direct and defense <= attack:
				for z in range(5):
					var zone := JoeyMem.zone(p, z)
					if z != dz and m.u32(zone) & 0xfff and m.u8(zone + 6) & 1 == 0 and attack < _s32(f56f690(p, z)):
						return 1
		0x5f9:
			if not enemy_attacking or direct or attack < defense:
				return 0
			for z in range(5):
				var zone := JoeyMem.zone(1 - p, z)
				if z != az and m.u32(zone) & 0xfff and m.u8(zone + 6) & 2 and _s32(f56f690(1 - p, z)) < defense:
					return 1
		0x41f, 0x420, 1099, 0x590:
			if enemy_attacking:
				if direct:
					if m.u16(JoeyMem.pl(p) + 4) <= attack:
						return 1
					if attack < 1500:
						f569d90(1 - p, 1, 1)
					return 1
				if defense <= attack or f5b3d30(p):
					return 1
	return 0


## Joey FUN_005b2e60: ajuste de ATK/DEF en batalla para el efecto 0x4c0 (bits 6-11 de
## at+2). Lee JoeyMem.BATTLE como f5b2640 y calcula attack/defense igual (las llamadas
## previas a f56f690/f56f6b0 descartan el resultado). Los bonus por id de carta son:
## 0x3f7 +500 ATK, 0x3f8 +500 DEF, 0x433 +700 ATK, 0x434 +700 DEF, 0x43a -500 DEF,
## 0x587 -700 ATK, 0x4b3 +400 a ATK y DEF, 0x4b4 -400 a ambos y 0x5fe ATK += f56cdc0(p).
## Con zona defensora < 5, atacante distinto del defensor y algun bonus: si p es el
## defensor, 1 si su estadistica (DEF si esta en defensa, ATK si no) queda por debajo del
## ATK rival y el rival no supera esa estadistica mas el ajuste (reduccion =
## max(0, -attack_bonus); aumento = DEF o ATK segun la posicion). Si p es el atacante,
## 1 si su ATK no supera la estadistica rival y el rival ajustado (max(0, -defense_bonus)
## + max(0, attack_bonus) + rival) queda por debajo. En ataque directo (zona defensora
## > 4), si la suma de f56b730(atacante, z, 1) en las zonas 0-4 supera 1, decide 0x4b3
## por p == atacante y 0x4b4 por p == defensor. Devuelve 0 en el resto de los casos.
func f5b2e60(at: int) -> int:
	if m.u16(at + 2) & 0xfc0 != 0x4c0:
		return 0
	var p := _je_p(at)
	var battle := m.u16(JoeyMem.BATTLE)
	var ap := battle & 1
	var dp := (battle >> 1) & 1
	var az := (battle >> 8) & 7
	var dz := (battle >> 11) & 7
	f56f690(ap, az)
	if dz < 5:
		if m.u8(JoeyMem.zone(dp, dz) + 6) & 1:
			f56f6b0(dp, dz)
		else:
			f56f690(dp, dz)
	var attack_bonus := 0
	var defense_bonus := 0
	match f4022e0(m.u16(at)) & 0xffff:
		0x3f7: attack_bonus = 500
		0x3f8: defense_bonus = 500
		0x433: attack_bonus = 700
		0x434: defense_bonus = 700
		0x43a: defense_bonus = -500
		0x587: attack_bonus = -700
		0x4b3:
			attack_bonus = 400
			defense_bonus = 400
		0x4b4:
			attack_bonus = -400
			defense_bonus = -400
		0x5fe: attack_bonus = _s32(f56cdc0(p))
	if dz < 5:
		if ap != dp and (attack_bonus != 0 or defense_bonus != 0):
			if p == dp:
				var position := m.u8(JoeyMem.zone(p, dz) + 6) & 1
				var other := _s32(f56f690(1 - p, az))
				var own := _s32(f56f6b0(p, dz) if position else f56f690(p, dz))
				var reduction := maxi(0, -attack_bonus)
				var increase := maxi(0, defense_bonus if position else attack_bonus)
				return int(own < other and other <= _s32(reduction + increase + own))
			var position := m.u8(JoeyMem.zone(1 - p, dz) + 6) & 1
			var own := _s32(f56f690(p, az))
			var other := _s32(f56f6b0(1 - p, dz) if position else f56f690(1 - p, dz))
			if position == 0:
				defense_bonus = attack_bonus
			return int(own <= other and _s32(maxi(0, -defense_bonus) + maxi(0, attack_bonus) + other) < own)
	else:
		var count := 0
		for z in range(5):
			count = _s32(count + f56b730(ap, z, 1))
		if count > 1:
			var id := s16(f4022e0(m.u16(at)))
			if id == 0x4b3:
				return int(p == ap)
			if id == 0x4b4:
				return int(p == dp)
	return 0


## Joey FUN_005b3210: 1 si `target` es del rival y su subtipo de magia/trampa (f402700,
## entre 2 y 4).
func f5b3210(at: int, target: int) -> int:
	if target and (_je_p(at) ^ _je_p(target)):
		var kind := f402700(m.u16(target)) & 0xffff
		return int(kind > 1 and kind < 5)
	return 0


## Joey FUN_005b3250: si `target` es del rival y es la carta 0x1ab, guarda sus banderas
## (u16 en target+6, 12 bits) en 0xa579a4 y devuelve 1.
func f5b3250(at: int, target: int) -> int:
	if target and (_je_p(at) ^ _je_p(target)) and s16(f4022e0(m.u16(target))) == 0x1ab:
		m.set_u16(0xa579a4, m.u16(target + 6) & 0xfff)
		return 1
	return 0


## Joey FUN_005b32a0: acepta o rechaza `target` (del rival) como objetivo; 0 sin objetivo
## o si es propio. f583440(target, i) da una referencia con el jugador en el byte bajo y
## la zona en el siguiente. Por id de carta (f4022e0):
## - 0x3ec, 0x3f1, 0x437, 0x446, 0x46e, 0x46f, 0x486, 0x609: 1 salvo que la carta de la
##   zona referenciada sea 0x136 o 0x405.
## - 0x151-0x155, 0x3ee: 0.
## - 0x156-0x15a, 0x3ef, 0x40f: 1 si los LP propios no superan 1000.
## - Resto: 1.
func f5b32a0(at: int, target: int) -> int:
	if target == 0 or _je_p(at) == _je_p(target):
		return 0
	var id := f4022e0(m.u16(target)) & 0xffff
	if id in [0x3ec, 0x3f1, 0x437, 0x446, 0x46e, 0x46f, 0x486, 0x609]:
		var ref := f583440(target, 0)
		var card := s16(f4022e0(m.u16(JoeyMem.zone(ref & 1, (ref >> 8) & 0xff)) & 0xfff))
		return int(card not in [0x136, 0x405])
	if id in [0x151, 0x152, 0x153, 0x154, 0x155, 0x3ee]:
		return 0
	if id in [0x156, 0x157, 0x158, 0x159, 0x15a, 0x3ef, 0x40f]:
		return int(m.u16(JoeyMem.pl(_je_p(at)) + 4) <= 1000)
	return 1


## Joey FUN_005b3400: f5b32a0 si `target` es una magia (tipo 0x16, f4025d0); 0 si no.
func f5b3400(at: int, target: int) -> int:
	return f5b32a0(at, target) if target and s16(f4025d0(m.u16(target))) == 0x16 else 0


## Joey FUN_005b3440: f5b32a0 si `target` es una trampa (tipo 0x15, f4025d0); 0 si no.
func f5b3440(at: int, target: int) -> int:
	return f5b32a0(at, target) if target and s16(f4025d0(m.u16(target))) == 0x15 else 0


## Joey FUN_005b3480: 1 si `target` apunta a la misma zona y jugador que el descriptor
## (zona = bits 1-5 de at+2, ver _je_local; la referencia de f583440 trae el jugador en el
## byte bajo y la zona en el siguiente). 0x425, 0x426, 0x29f y 0x42b siempre valen 1; 0x249
## admite sus dos referencias; 0x53, 0xdf, 0x1d4, 0x3ec, 0x3f1, 0x437, 0x446, 0x46e,
## 0x46f, 0x486 y 0x609 usan la primera; el resto da 0.
func f5b3480(at: int, target: int) -> int:
	if target == 0:
		return 0
	var id := f4022e0(m.u16(target)) & 0xffff
	if id in [0x425, 0x426, 0x29f, 0x42b]:
		return 1
	if id == 0x249:
		for i in range(2):
			var ref := f583440(target, i)
			if ref & 0xff == _je_p(at) and (ref >> 8) & 0xff == (m.u16(at + 2) >> 1) & 0x1f:
				return 1
		return 0
	if id in [0x53, 0xdf, 0x1d4, 0x3ec, 0x3f1, 0x437, 0x446, 0x46e, 0x46f, 0x486, 0x609]:
		var ref := f583440(target, 0)
		return int(ref & 0xff == _je_p(at) and (ref >> 8) & 0xff == (m.u16(at + 2) >> 1) & 0x1f)
	return 0


## Joey FUN_005b35a0: f5b3480 si `target` y f59dd20(at, p); 0 si no.
func f5b35a0(at: int, target: int) -> int:
	return f5b3480(at, target) if target and f59dd20(at, _je_p(at)) else 0


## Joey FUN_005b35e0: f5b3480 si `target` y f59dd20(at, 1 - p); 0 si no.
func f5b35e0(at: int, target: int) -> int:
	return f5b3480(at, target) if target and f59dd20(at, 1 - _je_p(at)) else 0


## Joey FUN_005b3620: prueba la fila `row` de una tabla de efectos (u16 id de carta en
## row, u32 predicado en row+4) para p. index = f402460(u16(row)); se descarta si
## f598c40(p, 5, index) o si la carta ya esta en juego (contador u16 en 0xa55c80 y
## entradas de 20 bytes en 0xa55b40, con el jugador en el bit 0 de 0xa55b42 + i * 20).
## Si la carta no es monstruo (f402690 == 0) se busca en las zonas 5-10 (boca arriba:
## f57e490; boca abajo: f57e650) y luego en la mano (f56d340(p, u16(row)), zona 11 del
## descriptor, solo f57e650). Si es monstruo, en las zonas 0-4 boca arriba con f57e490.
## Con la entrada de zona igual a index y el predicado de efecto (_jy_effect) conforme
## con el descriptor local (_je_local) y el objetivo, anota la eleccion (_je_chosen) y
## devuelve 1.
func f5b3620(p: int, row: int, target: int) -> int:
	var index := f402460(m.u16(row)) & 0xffff
	if f598c40(p, 5, index):
		return 0
	for i in range(m.u16(0xa55c80)):
		if m.u8(0xa55b42 + i * 20) & 1 == p and m.u16(0xa55b40 + i * 20) == index:
			return 0
	var predicate := m.u32(row + 4)
	if f402690(index) == 0:
		for z in range(5, 11):
			var zone := JoeyMem.zone(p, z)
			var entry := m.u32(zone)
			if entry & 0xfff == index:
				var local := _je_local(index, p, z, entry)
				var allowed := f57e490(local, target) if m.u8(zone + 6) & 2 else f57e650(local, target)
				if allowed and _jy_effect(predicate, [local, target]):
					_je_chosen(p, z, index, m.u32(zone))
					return 1
		var hand := _s32(f56d340(p, m.u16(row)))
		if hand >= 0:
			var zone := JoeyMem.pl(p) + 0x6d4 + hand * 4
			var local := _je_local(index, p, 11, m.u32(zone))
			if f57e650(local, target) and _jy_effect(predicate, [local, target]):
				_je_chosen(p, hand, index, m.u32(zone), true)
				return 1
	else:
		for z in range(5):
			var zone := JoeyMem.zone(p, z)
			var entry := m.u32(zone)
			if entry & 0xfff == index and m.u8(zone + 6) & 2:
				var local := _je_local(index, p, z, entry)
				if f57e490(local, target) and _jy_effect(predicate, [local, target]):
					_je_chosen(p, z, index, m.u32(zone))
					return 1
	return 0


## Joey FUN_005b3b50: recorre las filas 0x5dd0a8..0x5dd308 (paso 8) sin objetivo y
## devuelve 1 con la primera que f5b3620 active.
func f5b3b50(p: int) -> int:
	for row in range(0x5dd0a8, 0x5dd308, 8):
		if f5b3620(p, row, 0):
			return 1
	return 0


## Joey FUN_005b3b90: prueba las filas 0x5dd308..0x5dd3c8 y luego 0x5dd0a8..0x5dd308
## (paso 8) con `target`. Antes descarta el objetivo si el XOR del bit 14 con el bit 0 de
## u16(target+2) da p, la carta no es monstruo (f402690 == 0) y su id no es 0x590.
func f5b3b90(p: int, target: int) -> int:
	var bits := m.u16(target + 2)
	if (((bits >> 14) & 1) ^ (bits & 1)) == p and f402690(m.u16(target)) == 0 and s16(f4022e0(m.u16(target))) != 0x590:
		return 0
	for row in range(0x5dd308, 0x5dd3c8, 8):
		if f5b3620(p, row, target):
			return 1
	for row in range(0x5dd0a8, 0x5dd308, 8):
		if f5b3620(p, row, target):
			return 1
	return 0


## Joey FUN_005b3c30: 1 si p tiene en las zonas 5-9 (magia/trampa) una carta con el id
## `id` (f4022e0 comparado en s16) y f57e160(local, p, p, z) la acepta, donde local es el
## descriptor _je_local con z=0 y z es la zona real.
func f5b3c30(p: int, id: int) -> int:
	for z in range(5, 10):
		var entry := m.u32(JoeyMem.zone(p, z))
		if entry & 0xfff:
			var local := _je_local(entry & 0xfff, p, 0, entry)
			if s16(f4022e0(entry & 0xfff)) == s16(id) and f57e160(local, p, p, z):
				return 1
	return 0


## Joey FUN_005b3d30: 1 si los LP propios (pl+4) no superan
## f5b0330(p, rival) - f5b0330(p, p).
func f5b3d30(p: int) -> int:
	var own := _s32(f5b0330(p, p))
	var other := _s32(f5b0330(p, 1 - p))
	return int(m.u16(JoeyMem.pl(p) + 4) <= _s32(other - own))


## Joey FUN_005b3d80: elige la zona de monstruo de p con mejor puntuacion y devuelve su
## indice (-1 si no hay). `exclude` salta una zona. f56dd30 deja las estadisticas de la
## carta en un local de 12 bytes: la puntuacion es el s32 en +8 si defense != 0; con
## attack != 0 pasa a ser el s32 en +4, o el mayor de +4 y +8 si defense tambien lo es.
## attack y defense marcan la direccion: > 0 maximiza, < 0 minimiza y 0 ignora. La fila
## f59dbe0(u16(at)) indexa la tabla de 24 bytes en 0x5ed0a8: si el callback (u32 en
## 0x5ed0b0 + row * 24) existe, la zona solo vale si _jy_effect(callback, [at,
## (z << 8) | p]) lo acepta.
func f5b3d80(at: int, p: int, attack: int, defense: int, exclude: int) -> int:
	attack = _s32(attack)
	defense = _s32(defense)
	exclude = _s32(exclude)
	var row := _s32(f59dbe0(m.u16(at)))
	var value := -1
	var chosen := -1
	var out := m.local(12)
	for z in range(5):
		if z == exclude or m.u32(JoeyMem.zone(p, z)) & 0xfff == 0:
			continue
		if row >= 0:
			var callback := m.u32(0x5ed0b0 + row * 24)
			if callback and _jy_effect(callback, [at, ((z & 0xff) << 8) | (p & 0xff)]) == 0:
				continue
		f56dd30(p, z, out)
		var score := _s32(m.u32(out + 8)) if defense != 0 else 0
		if attack != 0:
			score = _s32(m.u32(out + 4)) if defense == 0 else maxi(_s32(m.u32(out + 4)), _s32(m.u32(out + 8)))
		if value < 0:
			value = score
			chosen = z
		else:
			if (attack > 0 and value < score) or (attack < 0 and score < value) or (defense > 0 and value < score) or (defense < 0 and score < value):
				if (attack > 0 and value < score) or (attack < 0 and score < value) or (defense > 0 and value < score):
					value = score
				chosen = z
				if defense < 0 and score < value:
					value = score
	return chosen


## Joey FUN_005b3ef0: busca objetivo para `at` recorriendo las 11 zonas en orden
## permutado (mezcla con f5bddb0, que da un indice aleatorio en [0, n)). Para cada lado
## (p y luego 1 - p) toma la primera zona que f59dc50 acepte, la fija con f592a90 y
## devuelve 1; 0 si no encontro ninguna.
func f5b3ef0(at: int, p: int) -> int:
	var zones: Array[int] = []
	for z in range(11):
		zones.append(z)
	for i in range(10, 0, -1):
		var j := f5bddb0(i + 1)
		var temp := zones[i]
		zones[i] = zones[j]
		zones[j] = temp
	for side in range(2):
		for z in zones:
			if f59dc50(at, p, z):
				f592a90(at, p, z)
				return 1
		p ^= 1
	return 0


## Auxiliar local: fija el objetivo (f592a90) y devuelve 1 como exito.
func _je_target(at: int, p: int, z: int) -> int:
	f592a90(at, p, z)
	return 1


## Joey FUN_005b3fa0: elige objetivo para la carta de `at`. Limpia los bits 13-15 del
## u16 en at+4 y, si f59dca0(at) == 0, devuelve 1. `mode` (s32) elige la regla; `_target`
## no se usa:
## - 0x4de: la zona rival con mayor ATK base (f4027b0) entre las que f59dc50 acepte.
## - 0x413: maximo ATK (f56f690) de los monstruos propios en ataque, o el mayor del
##   campo (f5affd0) si es 0; vuelve a limpiar los bits 13-15 y elige la zona rival que
##   f59dc50 acepte con ATK (s32 en +4 de f56dd30) >= maximo y DEF (s32 en +8) < maximo.
## - 0x430: f5b3ef0(at, p).
## - 0x5f9: la zona rival que devuelve f5b3d80(at, rival, -1, 1, -1).
## - 0x3f7: para 0x3f7, 0x433, 0x5fe, 0x3f8 y 0x434 toma la zona propia indicada en
##   at+0x11 (si at+0x10 == p) o at+0x13, y la fija si su posicion (bit 0 de banderas)
##   coincide con que el id sea de DEF (0x3f8, 0x434) y f59dc50 la acepte; si no,
##   f5b3ef0(at, p). Para 0x43a toma la zona rival indicada en at+0x11 (si at+0x10 ==
##   rival) o at+0x13, exige posicion de defensa y f59dc50, y la fija.
## - 500: f5b3d80(at, rival, 1, 1, -1); si no hay, f5b3d80(at, p, -1, -1, -1).
## - 0x3ab: f5b3d80(at, rival, 1, 0, -1); si no hay, f5b3d80(at, p, 1, 0, -1).
## - 0x1d4: por prioridad 0-2 sobre las zonas rivales 5-10: 0) estado (u8 en +0x8c) con
##   bit 1 y subtipo (f402700) 2-4; 1) boca arriba sin ese bit; 2) boca abajo y sin la
##   bandera 0x400 o con f57e0c0(index) < 2. La primera que f59dc50 acepte.
## - 0x5e: si la carta es 0x15c, la zona indicada en at+0x13 (si at+0x10 == p) o at+0x11;
##   si no, f5b3d80(at, rival, 1, 0, -1). Fija la zona rival elegida.
## - 300: lado p, salvo los ids 0x4e9, 0x4ea, 0x416, 0x417, 0x58b y 0x60c, y 0x290 con
##   mas LP que el rival, que usan el rival; f5b0150(at, lado, -1, 1) y, si no hay, el
##   otro lado.
## - Otro mode: f5b3ef0(at, rival).
## Los modos sin objetivo propio terminan en f5b3ef0(at, rival).
func f5b3fa0(at: int, _target: int, mode: int) -> int:
	m.set_u16(at + 4, m.u16(at + 4) & 0x1fff)
	if f59dca0(at) == 0:
		return 1
	mode = _s32(mode)
	var p := _je_p(at)
	var q := 1 - p
	if mode == 0x4de:
		var value := -1
		var chosen := -1
		for z in range(5):
			var index := m.u32(JoeyMem.zone(q, z)) & 0xfff
			if index and f59dc50(at, q, z):
				var stat := f4027b0(index) & 0xffff
				if value < stat:
					value = stat
					chosen = z
		if chosen >= 0:
			return _je_target(at, q, chosen)
	elif mode == 0x413:
		var maximum := 0
		for z in range(5):
			var zone := JoeyMem.zone(p, z)
			if m.u32(zone) & 0xfff and m.u8(zone + 6) & 1 == 0:
				var stat := _s32(f56f690(p, z))
				if maximum <= stat:
					maximum = _s32(f56f690(p, z))
		if maximum == 0:
			maximum = _s32(f5affd0(p, p, 0xffffffff, 1, 0))
		m.set_u16(at + 4, m.u16(at + 4) & 0x1fff)
		var out := m.local(12)
		for z in range(5):
			if f59dc50(at, q, z):
				f56dd30(q, z, out)
				if maximum <= _s32(m.u32(out + 4)) and _s32(m.u32(out + 8)) < maximum:
					return _je_target(at, q, z)
	elif mode == 0x430:
		return f5b3ef0(at, p)
	elif mode == 0x5f9:
		var chosen := _s32(f5b3d80(at, q, 0xffffffff, 1, 0xffffffff))
		if chosen >= 0:
			return _je_target(at, q, chosen)
	elif mode == 0x3f7:
		var id := f4022e0(m.u16(at)) & 0xffff
		if id in [0x3f7, 0x433, 0x5fe, 0x3f8, 0x434]:
			var chosen := m.u8(at + 0x11) if m.u8(at + 0x10) == p else m.u8(at + 0x13)
			var defense := m.u8(JoeyMem.zone(p, chosen) + 6) & 1 != 0
			if defense == (id in [0x3f8, 0x434]) and f59dc50(at, p, chosen):
				return _je_target(at, p, chosen)
			return f5b3ef0(at, p)
		if id == 0x43a:
			var chosen := m.u8(at + 0x11) if m.u8(at + 0x10) == q else m.u8(at + 0x13)
			if m.u8(JoeyMem.zone(q, chosen) + 6) & 1 and f59dc50(at, q, chosen):
				return _je_target(at, q, chosen)
	elif mode == 500:
		var side := q
		var chosen := _s32(f5b3d80(at, side, 1, 1, 0xffffffff))
		if chosen < 0:
			side = 1 - side
			chosen = _s32(f5b3d80(at, side, 0xffffffff, 0xffffffff, 0xffffffff))
		if chosen >= 0:
			return _je_target(at, side, chosen)
	elif mode == 0x3ab:
		var side := q
		var chosen := _s32(f5b3d80(at, side, 1, 0, 0xffffffff))
		if chosen < 0:
			side = 1 - side
			chosen = _s32(f5b3d80(at, side, 1, 0, 0xffffffff))
		if chosen >= 0:
			return _je_target(at, side, chosen)
	elif mode == 0x1d4:
		for priority in range(3):
			for z in range(5, 11):
				var zone := JoeyMem.zone(q, z)
				var index := m.u32(zone) & 0xfff
				if index == 0:
					continue
				var flags := m.u16(zone + 6)
				var status := m.u8(zone + 0x8c)
				var eligible := false
				if priority == 0 and status & 2:
					var kind := f402700(index) & 0xffff
					eligible = kind > 1 and kind < 5
				elif priority == 1:
					eligible = flags & 2 != 0 and status & 2 == 0
				elif priority == 2 and flags & 2 == 0:
					eligible = flags & 0x400 == 0 or _s32(f57e0c0(index)) < 2
				if eligible and f59dc50(at, q, z):
					return _je_target(at, q, z)
	elif mode == 0x5e:
		var chosen := -1
		if s16(f4022e0(m.u16(at))) == 0x15c:
			chosen = m.u8(at + 0x13) if p == m.u8(at + 0x10) else m.u8(at + 0x11)
		else:
			chosen = _s32(f5b3d80(at, q, 1, 0, 0xffffffff))
		if chosen >= 0:
			return _je_target(at, q, chosen)
	elif mode == 300:
		var side := p
		var id := f4022e0(m.u16(at)) & 0xffff
		if id in [0x4e9, 0x4ea, 0x416, 0x417, 0x58b, 0x60c]:
			side = q
		elif id == 0x290 and m.u16(JoeyMem.pl(p) + 4) > m.u16(JoeyMem.pl(q) + 4):
			side = q
		var chosen := _s32(f5b0150(at, side, 0xffffffff, 1))
		if chosen >= 0:
			return _je_target(at, side, chosen)
		chosen = _s32(f5b0150(at, 1 - side, 0xffffffff, 1))
		if chosen >= 0:
			return _je_target(at, 1 - side, chosen)
	return f5b3ef0(at, q)
