# Power of Chaos - Godot 移植

言語: [Español](README.md) · [English](README.en.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Italiano](README.it.md) · **日本語** · [Português (Brasil)](README.pt.md)

Yu-Gi-Oh! Power of Chaos 三部作(Yugi the Destiny、Kaiba the Revenge、Joey the Passion)の非公式 Godot 移植で、デスクトップと Android に対応します。オリジナルのデュエルエンジンと演出を Godot に移植し、実行時に自分が所有するゲームのリソースを読み込みます。

このリポジトリはオリジナルゲームのデータを配布しません。カード画像、音声、音楽、テキスト、実行ファイルのいずれも含みません。プレイするには自分でゲームを所有している必要があります。

## このリポジトリの内容

| パス | 内容 |
| --- | --- |
| `.` (ルート) | プレイ可能な移植版: ランチャー、デュエルエンジン、LAN デュエル、デッキエディター、カードリスト、ヘッドレステスト。 |
| `android/` | Android ネイティブ移植版: C++ コアを持つ Kotlin アプリで、Gradle でビルドします。その履歴は 2026-10-21 に始まります。 |
| `web/` | TypeScript によるブラウザ移植版。 |
| `server/` | 2 つのクライアントを組み合わせる WebSocket ルームリレー。 |
| `godot/` | 以前の Godot デスクトッププロジェクト。 |

ルートがプレイ可能なプロジェクトです。4 つのフォルダーは、参照とデコードの証拠として保存された別々のプロジェクトで、それぞれ独自のビルドとツール群を持ちます(`android/` は Gradle、`web/` と `server/` は npm、`godot/` は Godot エディター)。ルートの移植版を遊んだり開発したりするのに必要ありません。

## 動作環境

- Godot 4.7 以降(GL Compatibility レンダラー)。
- 自分が所有する Power of Chaos のゲームを変換したローカルリソースフォルダー(`PoC Data`)。移植版は実行時にそのリソースを読み込み、リポジトリには含まれません。

## 実行方法

1. 変換済みの `PoC Data` フォルダーをこのプロジェクトの隣に置くか、ランチャーに場所を指定します。
2. Godot で `project.godot` を開き、プロジェクトを実行します。
3. リソースが利用できるゲームを選びます。

## Android へのエクスポート

Android ビルドにはアプリが含まれ、ゲームデータは含まれません。ランチャーが変換済みリソースから作成したコンテンツパック(`.pck`)を一度だけインポートし、設定とセーブデータはアプリのストレージに保存されます。`export_presets.cfg` には Windows ランチャーと Android タブレットのプリセットが含まれます。

## 機能

- 3 つのゲームそれぞれに専用テーマを持つランチャー。
- オリジナルのルールと演出によるデュエル、デッキエディター、カードリスト、リプレイ、オプション。
- ENet を使った 2 つのインスタンス間の LAN デュエル、UDP によるセッション検出。
- 表示設定: アスペクト比、FPS 上限、シミュレーション速度、高速プレイ。
- `Assets.pick` による UI のローカライズ。改善されたスペイン語カードテキストは任意。
- セーブデータとリプレイの Google Drive 同期は任意。
- デスクトップではマウス、Android ではタッチ操作。

## プロジェクト構成

- `autoload/` - `project.godot` に登録されたグローバルサービス: パス、アップデート、アセット、オーディオ、カードデータベース、セーブデータ、ランチャー設定、クラウド同期、カード翻訳、ゲームフロー、プラットフォーム入力、デバッグ、LAN。
- `core/` - ゲーム状態を持たない小さな共有ヘルパー。
- `engine/` - デュエルエンジン: ゲームルールと移植されたオリジナルのルーチン。
- `ui/` - プレイヤーが見るすべての画面: 起動、ランチャー、タイトル、デュエル、LAN、デッキエディター、カードリスト。
- `tests/` - ヘッドレスチェック。

`docs/ARCHITECTURE.md` にはレイヤー、シーンとエンジンの境界、LAN プロトコルが書かれています。

## テスト

ヘッドレスで、チェックごとに 1 スクリプト。例:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`tests/duel_trace.gd` は決定論的なオラクルです。固定シードと自動応答でデュエルを進め、数フレームごとにエンジンメモリの指紋を書き出します。リファクタリングの前後で実行して 2 つのトレースを比較し、一致すれば変更が正確な挙動を保ったことになります。

Android パッケージのテスト(`android_bundle_test.gd`、`android_engine_bundle_test.gd`)はエクスポート済みパッケージを検査し、`-- --report=<path>` 引数を必要とします。

## ライセンス

MIT。著作権表示を保持していれば、誰でもこのプロジェクトを使用、コピー、変更、配布できます。Copyright (c) 2026 Shinigamy19。全文は [LICENSE](LICENSE) にあります。

## 法的表記

非公式のファンプロジェクトであり、Konami とは提携も承認もしていません。Yu-Gi-Oh! と Power of Chaos はそれぞれの所有者の商標です。このリポジトリはオリジナルゲームのデータ(画像、音声、音楽、テキスト、実行ファイル)を配布しません。この移植版を使うにはゲームを所有している必要があります。

## バージョン

0.1.0-alpha.85
