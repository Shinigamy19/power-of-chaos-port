extends AcceptDialog
## Ventana de Google Drive del selector: vincular, sincronizar, desconectar y elegir partida
## cuando este dispositivo y Drive cambiaron por separado.

var _buttons: Array[Button] = []
var _copied_code := ""


func _ready() -> void:
	title = "Google Drive"
	min_size = Vector2i(470, 0)
	dialog_autowrap = true
	CloudSync.changed.connect(_refresh)
	custom_action.connect(_action)
	about_to_popup.connect(_refresh)


func _refresh() -> void:
	for button in _buttons:
		remove_button(button)
		button.queue_free()
	_buttons.clear()
	get_ok_button().text = Assets.pick("Cerrar", "Close", "閉じる")
	var lines := PackedStringArray()
	if not CloudSync.available():
		match CloudSync.unavailable_reason():
			"desktop_secret":
				lines.append(Assets.pick("Falta el secreto de tu cliente OAuth de escritorio. Completalo en PoC Data/cloud.cfg ([client] desktop_id y desktop_secret, sacados de Google Cloud Console) y volvé a abrir esta ventana.",
						"Your desktop OAuth client secret is missing. Fill PoC Data/cloud.cfg ([client] desktop_id and desktop_secret from Google Cloud Console) and reopen this window.",
						"デスクトップ用 OAuth クライアントのシークレットがありません。PoC Data/cloud.cfg の [client] desktop_id と desktop_secret（Google Cloud Console から）を設定して、このウィンドウを開き直してください。"))
			"android_client":
				lines.append(Assets.pick("La autorización de Drive no está disponible en esta compilación de Android.",
						"Drive authorization is not available in this Android build.",
						"この Android ビルドでは Drive の認証を利用できません。"))
			"mobile_client":
				lines.append(Assets.pick("Falta el cliente OAuth para Android: agregá [client] id y secret en PoC Data/cloud.cfg y volvé a abrir esta ventana.",
						"The Android OAuth client is missing: add [client] id and secret in PoC Data/cloud.cfg and reopen this window.",
						"Android 用 OAuth クライアントがありません。PoC Data/cloud.cfg に [client] id と secret を追加して、このウィンドウを開き直してください。"))
			"storage":
				lines.append(Assets.pick("No se puede escribir en la carpeta de datos del juego.",
						"The game data folder is not writable.",
						"ゲームのデータフォルダに書き込めません。"))
			_:
				lines.append(Assets.pick("Google Drive no está disponible en esta versión.",
						"Google Drive is unavailable in this build.",
						"このバージョンでは Google Drive を利用できません。"))
		if CloudSync.linked():
			if CloudSync.can_play_offline():
				lines.append(Assets.pick("Podés jugar con la partida guardada en este dispositivo.",
						"You can play using the save on this device.",
						"この端末のセーブデータでプレイできます。"))
				_add(Assets.pick("Jugar sin conexión", "Play offline", "オフラインでプレイ"), "offline")
			_add(Assets.pick("Desconectar", "Disconnect", "切断"), "unlink")
	else:
		match CloudSync.state:
			"off":
				lines.append(Assets.pick("Sincroniza cartas, barajas y resultados entre PC y Android con tu Google Drive. El juego solo puede ver los archivos que crea él mismo.",
						"Sync cards, decks and results between PC and Android through your Google Drive. The game can only see the files it creates.",
						"Google Drive でカード、デッキ、戦績を PC と Android の間で同期します。ゲームは自分が作成したファイルだけを見られます。"))
				if CloudSync.uses_android_accounts():
					lines.append(Assets.pick("En Android se usa la cuenta de Google abierta en el teléfono.",
							"On Android the Google account signed in on the phone is used.",
							"Android では端末にログイン済みの Google アカウントを使います。"))
				_add(Assets.pick("Conectar", "Connect", "接続"), "link")
			"linking":
				if CloudSync.uses_android_auth():
					lines.append(Assets.pick("Elige una cuenta de Google y permite el acceso a Drive.",
							"Choose a Google account and grant Drive access.",
							"Google アカウントを選んで Drive へのアクセスを許可してください。"))
				elif CloudSync.uses_android_accounts():
					if CloudSync.android_accounts.is_empty():
						lines.append(Assets.pick("Elegí tu cuenta de Google en la ventana del sistema y permití el acceso a Drive.",
								"Choose your Google account in the system window and allow Drive access.",
								"システムの画面で Google アカウントを選び、Drive へのアクセスを許可してください。"))
					else:
						lines.append(Assets.pick("Elegí la cuenta de Google que usa Drive:",
								"Choose the Google account that uses Drive:",
								"Drive を使う Google アカウントを選んでください:"))
						for account in CloudSync.android_accounts:
							_add(account, "account:" + account)
					lines.append(Assets.pick("La primera vez Google pide permiso para Drive.",
							"The first time, Google asks for Drive permission.",
							"初回は Google が Drive の許可を求めます。"))
					if CloudSync.detail != "":
						lines.append(CloudSync.detail)
				elif CloudSync.browser_mode:
					lines.append(Assets.pick("Se abrió tu navegador con la página de Google: elige tu cuenta y permite el acceso. Esta ventana se actualizará sola.",
							"Your browser opened Google's page: choose your account and allow access. This window updates by itself.",
							"ブラウザで Google のページが開きました。アカウントを選んでアクセスを許可してください。このウィンドウは自動で更新されます。"))
					if CloudSync.verification_url != "":
						_add(Assets.pick("Abrir de nuevo", "Open again", "もう一度開く"), "open")
				elif CloudSync.user_code == "":
					lines.append(Assets.pick("Conectando con Google…", "Contacting Google…", "Google に接続中…"))
				else:
					if _copied_code != CloudSync.user_code:
						_copied_code = CloudSync.user_code
						DisplayServer.clipboard_set(CloudSync.user_code)
					lines.append_array([Assets.pick("1. Abre %s", "1. Open %s", "1. %s を開く") % CloudSync.verification_url,
						Assets.pick("2. Escribe este código (ya copiado):", "2. Enter this code (already copied):", "2. このコードを入力（コピー済み）:"),
						"        %s" % CloudSync.user_code,
						Assets.pick("3. Elige tu cuenta, permite el acceso y vuelve al juego. La sincronización comenzará automáticamente.",
								"3. Choose your account, allow access, and return to the game. Sync will start automatically.",
								"3. アカウントを選んでアクセスを許可し、ゲームに戻ってください。同期は自動で始まります。")])
					_add(Assets.pick("Abrir página", "Open page", "ページを開く"), "open")
				_add(Assets.pick("Cancelar", "Cancel", "キャンセル"), "cancel")
			"conflict":
				lines.append(Assets.pick("Esta partida y la de Drive cambiaron por separado. ¿Cuál conservar? La descartada sigue disponible: aquí como respaldo .bak y en Drive en su historial de versiones.",
						"This save and the Drive save changed separately. Which one to keep? The other stays available: here as a .bak backup and in Drive's version history.",
						"このセーブデータと Drive のデータは別々に変更されました。どちらを残しますか？破棄した方は利用可能なままです: こちらは .bak バックアップ、Drive はバージョン履歴。"))
				lines.append("")
				lines.append(_describe(CloudSync.conflict.local, Assets.pick("Este dispositivo", "This device", "この端末")))
				lines.append(_describe(CloudSync.conflict.remote, "Drive"))
				_add(Assets.pick("Usar la de Drive", "Use Drive save", "Drive のデータを使う"), "remote")
				_add(Assets.pick("Usar la de este dispositivo", "Use this device", "この端末のデータを使う"), "local")
			_:
				match CloudSync.state:
					"syncing":
						lines.append(Assets.pick("Sincronizando…", "Syncing…", "同期中…"))
					"error":
						lines.append(Assets.pick("Error: ", "Error: ", "エラー: ") + CloudSync.detail)
					_:
						if CloudSync.offline_for_session:
							lines.append(Assets.pick("Jugando sin conexión durante esta sesión.",
									"Playing offline for this session.",
									"このセッションはオフラインでプレイ中です。"))
						else:
							lines.append(Assets.pick("Conectado. Última sincronización: %s", "Connected. Last sync: %s", "接続済み。最後の同期: %s")
									% (_date(CloudSync.last_sync) if CloudSync.last_sync > 0 else Assets.pick("nunca", "never", "なし")))
							if CloudSync.detail != "":
								lines.append(CloudSync.detail)
				if CloudSync.can_play_offline():
					lines.append(Assets.pick("Podés jugar con la partida guardada en este dispositivo.",
							"You can play using the save on this device.",
							"この端末のセーブデータでプレイできます。"))
					_add(Assets.pick("Jugar sin conexión", "Play offline", "オフラインでプレイ"), "offline")
				if CloudSync.state != "syncing":
					_add(Assets.pick("Sincronizar ahora", "Sync now", "今すぐ同期"), "sync")
					_add(Assets.pick("Desconectar", "Disconnect", "切断"), "unlink")
		if CloudSync.state == "off" and CloudSync.detail != "":
			lines.append(CloudSync.detail)
	dialog_text = "\n".join(lines)
	reset_size()


func _add(text: String, action: String) -> void:
	_buttons.append(add_button(text, false, action))


func _action(action: StringName) -> void:
	var text := str(action)
	if text.begins_with("account:"):
		CloudSync.link_android_account(text.trim_prefix("account:"))
		return
	match action:
		"link":
			CloudSync.link()
		"open":
			OS.shell_open(CloudSync.verification_url)
		"cancel":
			CloudSync.cancel_link()
		"sync":
			CloudSync.retry_entry_sync()
		"offline":
			CloudSync.play_offline()
			if CloudSync.offline_for_session:
				hide()
		"unlink":
			CloudSync.unlink()
		"local", "remote":
			CloudSync.resolve_conflict(action)


func _describe(side: Dictionary, label: String) -> String:
	return Assets.pick("%s (%s, %s): %d cartas, %d distintas, %d victorias, %d derrotas",
			"%s (%s, %s): %d cards, %d distinct, %d wins, %d losses",
			"%s (%s, %s): %d 枚のカード、%d 種類、%d 勝、%d 敗") % [label, side.device, _date(side.time),
			side.cards, side.distinct, side.wins, side.losses]


static func _date(unix: int) -> String:
	var local := unix + int(Time.get_time_zone_from_system().get("bias", 0)) * 60
	return Time.get_datetime_string_from_unix_time(local, true).left(16)
