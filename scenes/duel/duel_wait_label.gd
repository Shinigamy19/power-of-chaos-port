class_name DuelWaitLabel
extends Node2D
## Duelo LAN de Joey (D17): cartel "El oponente esta haciendo un movimiento" (objeto con
## update 456360, duel/effect/layerfont.txt indice 1 = wait_?.bmp). Mientras se espera a la red
## (5bdad0) y no hay objetos de presentacion activos (44ba10), el contador sube de 4 en 4 hasta
## 0x100; si no, baja de 4 en 4 hasta 0. Por encima de 0xe0 el cartel baja desde arriba con la
## tabla de cosenos (a52ee8): x = 0x20d - ancho / 2, y = (alto + 0x10) * T >> 16 - alto, con
## T = cos[((c * 8 - 0x700) / 2 - 0x80) & 0x1ff]; queda en y = 16 con el contador lleno.

var waiting := false
var _tex: Texture2D
var _font: Font
var _text := ""
var _accent := Color.WHITE
var _shadow := Color.BLACK
var _counter := 0
var _clock := 0.0
var _blend := NativeBlend.new()

const FONT_SIZE := 17


func setup(game: String) -> void:
	# La imagen del cartel solo existe en Joey (wait_e/f/g/i/s). En Yugi y Kaiba se
	# dibuja el texto con su tipografia y su acento.
	_tex = Assets.texture("%s/duel/effect/wait_?.bmp" % game)
	_font = NativeFont.letters(Assets.lang, 700)
	_text = Assets.pick("Esperando al rival...", "Waiting for the opponent...", "相手の操作を待っています...")
	var themes: Array = preload("res://scenes/launcher/launcher.gd").THEMES
	var palette: Dictionary = themes[clampi(Game.GAMES.find(game), 0, themes.size() - 1)]
	_accent = palette["accent"]
	_shadow = Color(palette["top"]).darkened(0.65)
	z_index = 85


func _process(delta: float) -> void:
	_clock += NativeClock.ticks(delta)
	while _clock >= 1.0:
		_clock -= 1.0
		if waiting:
			if _counter <= 0xff: _counter += 4
		elif _counter >= 1:
			_counter -= 4
		_blend.tick()
	_blend.fraction = _clock
	queue_redraw()


func _draw() -> void:
	if _counter <= 0xe0:
		return
	var w := 0.0
	var h := 0.0
	if _tex != null:
		w = _tex.get_width()
		h = _tex.get_height()
	else:
		w = _font.get_string_size(_text, HORIZONTAL_ALIGNMENT_LEFT, -1, FONT_SIZE).x
		h = float(FONT_SIZE + 6)
	var t := DuelVisualMath.cos_fx((((_counter * 8 - 0x700) / 2) - 0x80) & 0x1ff)
	var y := float(int((h + 0x10) * t) >> 16) - h
	y = _blend.at("y", y)
	if _tex != null:
		draw_texture(_tex, Vector2(0x20d - w / 2, y))
		return
	var at := Vector2(0x20d - w / 2.0, y + h - 4)
	for offset in [Vector2(-1, 0), Vector2(1, 0), Vector2(0, -1), Vector2(0, 1)]:
		draw_string(_font, at + offset, _text, HORIZONTAL_ALIGNMENT_LEFT, -1, FONT_SIZE, _shadow)
	draw_string(_font, at, _text, HORIZONTAL_ALIGNMENT_LEFT, -1, FONT_SIZE, _accent)
