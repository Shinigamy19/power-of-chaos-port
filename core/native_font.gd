class_name NativeFont
extends RefCounted
## Tipografia de letras del original. No hay atlas propio: las hojas deck_c/font/*.bmp
## son numericas (font_big 110x17 = 11 glifos de 10 px), y las letras se piden a Windows
## con CreateFontA (FUN_0051b890: 0 MS Sans Serif, 1 Arial, 2 MS Gothic, 3 MS PGothic,
## 4 MS Mincho, 5 MS PMincho). En regiones occidentales usa Arial (468470, ya portado en
## tutorial_overlay/card_list/deck_editor) y en japones MS Gothic.

const WESTERN := ["Arial", "Liberation Sans", "Roboto", "sans-serif"]
const JAPANESE := ["MS Gothic", "MS PGothic", "Yu Gothic", "Meiryo", "Noto Sans JP", "sans-serif"]


## Caras del original segun el idioma activo del port (Assets.lang: "s", "e", ..., "j").
static func faces(lang: String) -> PackedStringArray:
	return PackedStringArray(JAPANESE if lang == "j" else WESTERN)


## Fuente de letras lista para usar: misma familia que pediria el EXE para ese idioma.
static func letters(lang: String, weight := 400) -> SystemFont:
	var font := SystemFont.new()
	font.font_names = faces(lang)
	font.font_weight = weight
	return font


## Igual que faces(), pero para textos con familia propia en occidente (cifras o el campo de
## nombre del LAN): en japones manda la cadena japonesa y en el resto se conserva la base.
static func faces_with_base(lang: String, base: PackedStringArray) -> PackedStringArray:
	return PackedStringArray(JAPANESE) if lang == "j" else base
