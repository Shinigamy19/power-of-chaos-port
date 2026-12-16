extends RefCounted
## Marca de cada juego para las placas: la silueta ya trazada de LogoContours,
## rasterizada a un icono cuadrado una sola vez por juego y tamano.
## El relleno es par-impar por scanline, asi los bucles interiores (los huecos de
## letras) quedan vacios y los bordes no dependen del orden de los bucles.

const Contours = preload("res://ui/launcher/logo_contours.gd")


## Mascara de tinta (1 = dentro) de `size` x `size`, con la silueta centrada y su
## proporcion original conservada.
static func mask(game: String, size: int) -> PackedByteArray:
	var ink := PackedByteArray()
	if size <= 0:
		return ink
	ink.resize(size * size)
	var shape: Dictionary = Contours.DATA.get(game, {})
	if shape.is_empty():
		return ink
	var dimensions: Vector2 = shape["size"]
	var fit := minf(size / dimensions.x, size / dimensions.y)
	var offset := (Vector2(size, size) - dimensions * fit) / 2.0
	var loops: Array = shape["loops"]
	for y in size:
		# Cruces de todos los bucles con la fila: los tramos pares rellenan (par-impar).
		var crossings: Array[float] = []
		var row := float(y) + 0.5
		for loop: Array in loops:
			var points := PackedVector2Array(loop)
			for i in points.size():
				var a: Vector2 = points[i] * fit + offset
				var b: Vector2 = points[(i + 1) % points.size()] * fit + offset
				if (a.y <= row) == (b.y <= row):
					continue
				crossings.append(a.x + (row - a.y) * (b.x - a.x) / (b.y - a.y))
		crossings.sort()
		for i in range(0, crossings.size() - 1, 2):
			var start_x := maxi(int(ceil(crossings[i] - 0.5)), 0)
			var end_x := mini(int(floor(crossings[i + 1] - 0.5)), size - 1)
			for x in range(start_x, end_x + 1):
				ink[y * size + x] = 1
	return ink


## Textura del icono: el borde de la silueta en `color` y el interior atenuado,
## para que la marca se lea al tamano de una placa.
static func texture(game: String, size: int, color: Color) -> Texture2D:
	var ink := mask(game, size)
	var image := Image.create(size, size, false, Image.FORMAT_RGBA8)
	image.fill(Color(0, 0, 0, 0))
	for y in size:
		for x in size:
			if ink[y * size + x] == 0:
				continue
			var edge := x == 0 or y == 0 or x == size - 1 or y == size - 1 \
					or ink[y * size + x - 1] == 0 or ink[y * size + x + 1] == 0 \
					or ink[(y - 1) * size + x] == 0 or ink[(y + 1) * size + x] == 0
			image.set_pixel(x, y, Color(color, 0.95 if edge else 0.4))
	return ImageTexture.create_from_image(image)
