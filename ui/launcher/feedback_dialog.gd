extends AcceptDialog
## Ventana de feedback del hub: error o sugerencia con título y detalle, envío a
## feedback.json y lista de mis reportes con su estado y la respuesta del panel. La
## lectura de feedback es solo del panel (401), así que la lista degrada a un aviso
## neutro en vez de fallar.

const DialogTheme = preload("res://ui/launcher/dialog_theme.gd")
const FAILED_COLOR := Color(1.0, 0.45, 0.4)

var _type := OptionButton.new()
var _title := LineEdit.new()
var _description := TextEdit.new()
var _submit := Button.new()
var _status := Label.new()
var _hint := Label.new()
var _reports_hint := Label.new()
var _reports := VBoxContainer.new()
var _busy := false


func _ready() -> void:
	title = _t("Comentarios", "Feedback", "Feedback", "Retours", "Feedback", "ご意見", "Feedback")
	dialog_autowrap = true
	min_size = Vector2i(520, 0)
	max_size = Vector2i(get_tree().root.get_visible_rect().size)
	DialogTheme.apply(self)
	get_ok_button().text = _t("Cerrar", "Close", "Schließen", "Fermer", "Chiudi", "閉じる", "Fechar")
	# El contenido va en un scroll acotado: la lista de reportes crece con el uso.
	var scroll := ScrollContainer.new()
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	scroll.vertical_scroll_mode = ScrollContainer.SCROLL_MODE_SHOW_ALWAYS
	scroll.custom_minimum_size = Vector2(480, 440)
	add_child(scroll)
	var box := VBoxContainer.new()
	box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	box.add_theme_constant_override("separation", 8)
	scroll.add_child(box)

	var heading := Label.new()
	heading.text = _t("Reportar un error o sugerir algo", "Report a bug or suggest something",
			"Einen Fehler melden oder etwas vorschlagen", "Signaler un bug ou suggérer une idée",
			"Segnala un errore o proponi qualcosa", "不具合の報告や提案", "Relatar um erro ou sugerir algo")
	heading.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	heading.add_theme_font_size_override("font_size", 20)
	heading.add_theme_color_override("font_color", DialogTheme.accent())
	box.add_child(heading)

	_type.add_item(_t("Error", "Bug", "Fehler", "Bug", "Errore", "不具合", "Erro"))
	_type.set_item_metadata(0, "bug")
	_type.add_item(_t("Sugerencia", "Suggestion", "Vorschlag", "Suggestion", "Suggerimento", "提案", "Sugestão"))
	_type.set_item_metadata(1, "suggestion")
	box.add_child(_type)

	_title.placeholder_text = _t("Título", "Title", "Titel", "Titre", "Titolo", "タイトル", "Título")
	_title.max_length = Community.TITLE_MAX
	_style_field(_title)
	# Etiqueta fija: el placeholder desaparece al escribir y el campo queda sin nombre.
	box.add_child(_field_label(_t("Título", "Title", "Titel", "Titre", "Titolo", "タイトル", "Título")))
	box.add_child(_title)

	_description.placeholder_text = _t("Descripción", "Description", "Beschreibung", "Description",
			"Descrizione", "説明", "Descrição")
	_description.custom_minimum_size = Vector2(0, 120)
	_description.wrap_mode = TextEdit.LINE_WRAPPING_BOUNDARY
	_style_field(_description)
	box.add_child(_field_label(_t("Descripción", "Description", "Beschreibung", "Description",
			"Descrizione", "説明", "Descrição")))
	box.add_child(_description)

	_hint.text = _t("Título hasta %d caracteres y descripción hasta %d.",
			"Title up to %d characters and description up to %d.",
			"Titel bis %d Zeichen und Beschreibung bis %d.",
			"Titre jusqu'à %d caractères et description jusqu'à %d.",
			"Titolo fino a %d caratteri e descrizione fino a %d.",
			"タイトルは %d 文字、説明は %d 文字まで。",
			"Título até %d caracteres e descrição até %d.") % [Community.TITLE_MAX, Community.DESCRIPTION_MAX]
	_hint.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_hint.add_theme_font_size_override("font_size", 12)
	_hint.add_theme_color_override("font_color", Color(DialogTheme.accent(), 0.6))
	box.add_child(_hint)

	_submit.text = _t("Enviar", "Send", "Senden", "Envoyer", "Invia", "送信", "Enviar")
	_submit.pressed.connect(_submit_report)
	box.add_child(_submit)

	_status.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_status.visible = false
	box.add_child(_status)

	var reports_title := Label.new()
	reports_title.text = _t("Mis reportes", "My reports", "Meine Meldungen", "Mes signalements",
			"I miei report", "自分の報告", "Meus relatos")
	reports_title.add_theme_font_size_override("font_size", 17)
	reports_title.add_theme_color_override("font_color", DialogTheme.accent())
	box.add_child(reports_title)
	_reports_hint.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_reports_hint.add_theme_font_size_override("font_size", 13)
	box.add_child(_reports_hint)
	_reports.add_theme_constant_override("separation", 6)
	box.add_child(_reports)
	about_to_popup.connect(_refresh_reports)


## Placa oscura con el filete del tema para los campos de texto.
func _style_field(field: Control) -> void:
	var normal := StyleBoxFlat.new()
	normal.bg_color = Color(0.035, 0.025, 0.03, 0.9)
	normal.border_color = Color(DialogTheme.edge(), 0.25)
	normal.set_border_width_all(1)
	normal.set_corner_radius_all(6)
	normal.set_content_margin_all(8)
	var focus := normal.duplicate() as StyleBoxFlat
	focus.border_color = DialogTheme.edge()
	field.add_theme_stylebox_override("normal", normal)
	field.add_theme_stylebox_override("focus", focus)
	field.add_theme_color_override("font_color", DialogTheme.accent())
	field.add_theme_color_override("font_placeholder_color", Color(DialogTheme.accent(), 0.4))
	field.add_theme_color_override("caret_color", DialogTheme.edge())


## Etiqueta fija de un campo: el placeholder no sirve como label porque desaparece
## en cuanto se escribe y el campo queda sin nombre.
func _field_label(text: String) -> Label:
	var label := Label.new()
	label.text = text
	label.add_theme_font_size_override("font_size", 13)
	label.add_theme_color_override("font_color", DialogTheme.accent())
	return label


## Lista de mis reportes al abrir: si la lectura no está permitida queda el aviso neutro.
func _refresh_reports() -> void:
	for child in _reports.get_children():
		_reports.remove_child(child)
		child.queue_free()
	_reports_hint.text = _t("Consultando tus reportes…", "Checking your reports…",
			"Ihre Meldungen werden geladen…", "Chargement de vos signalements…",
			"Controllo dei tuoi report…", "報告を確認中…", "Consultando seus relatos…")
	var result: Dictionary = await Community.fetch_my_reports()
	if not is_inside_tree():
		return
	if not bool(result.get("ok", false)):
		_reports_hint.text = _t(
				"Tus envíos llegan al panel del desarrollador. La lista de reportes solo se puede leer desde ahí.",
				"Your submissions reach the developer panel. The report list can only be read there.",
				"Ihre Meldungen erreichen das Entwicklerpanel. Die Liste ist nur dort lesbar.",
				"Vos signalements arrivent au panneau du développeur. La liste ne se lit que là-bas.",
				"I tuoi report arrivano al pannello dello sviluppatore. La lista si legge solo lì.",
				"送信内容は開発者パネルに届きます。一覧はそちらでのみ確認できます。",
				"Seus relatos chegam ao painel do desenvolvedor. A lista só pode ser lida lá.")
		return
	var reports: Array = result.get("reports", [])
	if reports.is_empty():
		_reports_hint.text = _t("Todavía no enviaste reportes.", "You have not sent any reports yet.",
				"Noch keine Meldungen.", "Aucun signalement pour l'instant.", "Nessun report inviato.",
				"まだ報告はありません。", "Você ainda não enviou relatos.")
		return
	_reports_hint.text = ""
	for report: Dictionary in reports:
		var label := Label.new()
		label.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		label.add_theme_font_size_override("font_size", 13)
		var reply := str(report.get("reply", ""))
		label.text = "[%s] %s%s" % [_status_text(str(report.get("status", ""))),
				str(report.get("title", "")), ("\n" + reply) if not reply.is_empty() else ""]
		_reports.add_child(label)


func _status_text(status: String) -> String:
	match status:
		"approved":
			return _t("Aprobado", "Approved", "Angenommen", "Approuvé", "Approvato", "承認済み", "Aprovado")
		"rejected":
			return _t("Rechazado", "Rejected", "Abgelehnt", "Refusé", "Rifiutato", "却下", "Rejeitado")
		_:
			return _t("Pendiente", "Pending", "Ausstehend", "En attente", "In attesa", "保留中", "Pendente")


## Valida con el mismo contrato del POST y muestra el resultado del envío.
func _submit_report() -> void:
	if _busy:
		return
	var type := str(_type.get_item_metadata(_type.selected))
	var problem := Community.validate_feedback(type, _title.text, _description.text)
	if not problem.is_empty():
		_show_status(_problem_text(problem), false)
		return
	_busy = true
	_submit.disabled = true
	_show_status(_t("Enviando…", "Sending…", "Wird gesendet…", "Envoi…", "Invio…", "送信中…", "Enviando…"), true)
	var result: Dictionary = await Community.submit_feedback(type, _title.text, _description.text)
	if not is_inside_tree():
		return
	_busy = false
	_submit.disabled = false
	if bool(result.get("ok", false)):
		_title.text = ""
		_description.text = ""
		_show_status(_t("¡Gracias! Tu reporte se envió.", "Thanks! Your report was sent.",
				"Danke! Ihre Meldung wurde gesendet.", "Merci ! Votre signalement a été envoyé.",
				"Grazie! Il tuo report è stato inviato.", "ありがとうございます。報告を送信しました。",
				"Obrigado! Seu relato foi enviado."), true)
		_refresh_reports()
	else:
		_show_status(_t("No se pudo enviar. Revisá la conexión e intentá de nuevo.",
				"Could not send. Check your connection and try again.",
				"Konnte nicht gesendet werden. Prüfen Sie die Verbindung und versuchen Sie es erneut.",
				"Envoi impossible. Vérifiez la connexion et réessayez.",
				"Invio non riuscito. Controlla la connessione e riprova.",
				"送信できませんでした。接続を確認して再試行してください。",
				"Não foi possível enviar. Verifique a conexão e tente de novo."), false)


func _show_status(text: String, ok: bool) -> void:
	_status.text = text
	_status.visible = true
	_status.add_theme_color_override("font_color", DialogTheme.accent() if ok else FAILED_COLOR)


func _problem_text(problem: String) -> String:
	match problem:
		"type":
			return _t("Elegí error o sugerencia.", "Choose bug or suggestion.", "Wählen Sie Fehler oder Vorschlag.",
					"Choisissez bug ou suggestion.", "Scegli errore o suggerimento.", "不具合か提案を選んでください。",
					"Escolha erro ou sugestão.")
		"title":
			return _t("Escribí un título.", "Write a title.", "Geben Sie einen Titel ein.", "Écrivez un titre.",
					"Scrivi un titolo.", "タイトルを入力してください。", "Escreva um título.")
		"description":
			return _t("Escribí una descripción.", "Write a description.", "Geben Sie eine Beschreibung ein.",
					"Écrivez une description.", "Scrivi una descrizione.", "説明を入力してください。",
					"Escreva uma descrição.")
		"title_long":
			return _t("El título es demasiado largo.", "The title is too long.", "Der Titel ist zu lang.",
					"Le titre est trop long.", "Il titolo è troppo lungo.", "タイトルが長すぎます。",
					"O título é longo demais.")
		_:
			return _t("La descripción es demasiado larga.", "The description is too long.",
					"Die Beschreibung ist zu lang.", "La description est trop longue.",
					"La descrizione è troppo lunga.", "説明が長すぎます。", "A descrição é longa demais.")


func _t(es: String, en: String, de := "", fr := "", it := "", ja := "", pt := "") -> String:
	match Assets.lang:
		"s": return es
		"g": return de if de != "" else en
		"f": return fr if fr != "" else en
		"i": return it if it != "" else en
		"j": return ja if ja != "" else en
		"p": return pt if pt != "" else en
	return en
