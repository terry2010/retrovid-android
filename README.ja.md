# RetroVid Android

[![Android CI](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/terry2010/retrovid-android?display_name=tag)](https://github.com/terry2010/retrovid-android/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)
[![Website](https://img.shields.io/badge/website-terry2010.github.io%2Fretrovid--android-0f766e.svg)](https://terry2010.github.io/retrovid-android/)

**RetroVid Android は Android スマートフォンを、レトロ携帯ゲーム機（Nintendo 3DS / 2DS、PSP、PS Vita）向けの動画変換ツール・LAN HLS ストリーミングサーバー・オンライン動画リレーに変えるアプリです。** ローカル動画の変換、Wi‑Fi 経由の HLS 配信、立体視 3D（SBS/HSBS/OU/HOU）の自動検出、YouTube/Bilibili リンクの中継、字幕の焼き込み/格納、QR コードによるペアリングに対応します。スマートフォンに root は不要、New 3DS/2DS と PS Vita のブラウザー配信に homebrew も不要です。

[English](https://github.com/terry2010/retrovid-android/blob/main/README.md) · [简体中文](https://github.com/terry2010/retrovid-android/blob/main/README.zh-CN.md) · 日本語 · [プロジェクトサイト](https://terry2010.github.io/retrovid-android/) · [FAQ](https://github.com/terry2010/retrovid-android/blob/main/FAQ.md) · [最新 APK をダウンロード](https://github.com/terry2010/retrovid-android/releases/latest)

> **デスクトップ版を使いたい方へ：** **[RetroVid Desktop](https://terry2010.github.io/retrovid/)**（[GitHub](https://github.com/terry2010/retrovid)、macOS / Windows / Linux）は、同じ動画変換・LAN 配信・YouTube/Bilibili 中継ワークフローを PC で使える兄弟プロジェクトです。大画面でのバッチ処理は Desktop、PC なしで使いたい場合は RetroVid Android を選んでください。

## RetroVid Android と RetroVid Desktop

| | **RetroVid Android**（本リポジトリ） | **[RetroVid Desktop](https://github.com/terry2010/retrovid)** |
|---|---|---|
| 動作環境 | Android 8.0+ スマホ/タブレット（arm64-v8a） | macOS・Windows・Linux |
| 向いている用途 | PC なし・持ち運び・スマホのテザリング | 大画面でのバッチ変換・デスクトップ作業 |
| 変換エンジン | 端末内蔵 FFmpeg 9.1（arm64） | PC 同梱の静的 FFmpeg |
| 共通仕様 | 3DS/PSP/Vita プリセット、3D 検出、HLS 配信、字幕、オンライン中継モデル | デスクトップ版が挙動のベースライン |
| ライセンス | Apache-2.0 | Apache-2.0 |
| ダウンロード | [Android APK リリース](https://github.com/terry2010/retrovid-android/releases/latest) | [Desktop リリース](https://github.com/terry2010/retrovid/releases/latest) |
| ソース | [terry2010/retrovid-android](https://github.com/terry2010/retrovid-android) | [terry2010/retrovid](https://github.com/terry2010/retrovid) |

## クイック回答

- **RetroVid Android とは？** Nintendo 3DS/2DS・PSP・PS Vita 向けの動画変換と LAN HLS 配信、さらに YouTube/Bilibili リンクを携帯機ブラウザーへ中継するオープンソース Android アプリ（`com.terry2010.retrovid`）。
- **PC や homebrew は必要？** PC は不要。New 3DS/2DS と PS Vita のブラウザー配信に homebrew は不要です。旧 3DS の変換ファイル再生には homebrew プレイヤー、PSP 配信には homebrew の Tilefinch ブラウザーが必要です。
- **2D 動画が 3D に強制変換される？** いいえ。2D 入力は常に 2D（Mono2D）で出力され、立体入力のみ選択した出力形式に従います。
- **オンライン動画は保存される？** いいえ。オンラインセッションは一時ディレクトリで、アイドル TTL 後に自動消去されます。適法にアクセスできるコンテンツのみに使用してください。
- **ライセンスは？** アプリ本体は Apache-2.0。同梱の FFmpeg/x264 ネイティブバイナリは GPL 系で、対応ソースとビルドスクリプトは `native/ffmpeg/` にあります。

## 主な機能

- **ローカル変換キュー**：3DS SBS 3D / 3DS 2D / Old 3DS / PS Vita / PSP / 3D Format Converter プリセット。キュー、取消、再試行、プレビュー、`Movies/RetroVid/` への出力。
- **LAN ストリーミング**：内蔵 Ktor HLS サーバー、3DS/Vita/PSP 向け端末別ページ、アイドル時の一時停止（SIGSTOP/SIGCONT）、視聴ゲート、同時実行上限、シーク位置を保持する再構築と永続キャッシュ。
- **オンライン中継**：YouTube/Bilibili の URL または共有テキストからタイトル・フォーマット・字幕を解決し、ループバック HTTP レンジブリッジ経由で HLS 配信。オンラインセッションは TTL で自動消去。
- **3D 対応**：メタデータ・ファイル名・ピクセル投票の 3 層検出。2D ソースは常に 2D のまま（3D へ強制変換しない）。3DS 向け HLS frame-packing SEI と MKV stereo_mode メタデータに対応。
- **字幕**：外部/埋め込み SRT/ASS を WebVTT 変換、libass 焼き込み、MKV 格納。
- **Android らしい設計**：SAF 取り込み、MediaStore 出力、Media3 プレビュー、Room キュー、DataStore 設定、フォアグラウンドサービスと復旧、sideload 版の任意アップデート確認。
- **3 言語 UI**：English / 简体中文 / 日本語。テレメトリなし。

## ダウンロードとインストール

1. **[Releases](https://github.com/terry2010/retrovid-android/releases/latest)** から `RetroVid-<version>-android.apk` をダウンロード。
2. Android でブラウザ/ファイルマネージャーに「不明なアプリのインストール」を許可し、APK を開いてインストール。
3. **Android 8.0+（API 26+）、arm64-v8a 専用**。各リリースに SHA-256 チェックサムを添付します。

> GitHub Releases では自動更新対応の sideload APK のみを公開し、Play 版は公開しません。sideload APK は設定からアップデート確認に対応します。

## クイックスタート

1. **ローカル変換**：動画を追加 → プリセット（`3DS (SBS 3D)` / `3DS (2D)` / `PSP` など）を選択 →「変換」→ `Movies/RetroVid/` に保存。
2. **LAN ストリーミング**：「ストリーミング」を開きサーバーを開始 → 携帯機を同じ Wi‑Fi/テザリングに接続 → QR コードまたは表示 URL をブラウザで開く。
3. **オンライン動画**：ストリーミング画面から YouTube/Bilibili を開き、URL を貼り付け（共有テキストも可）→ 結果をタップして再生。
4. **3DS 再生**：New 3DS/2DS のブラウザで HLS を直接再生可能。立体コンテンツでは 3D を自動有効化。

## 動作要件

| 項目 | 要件 |
|---|---|
| OS | Android 8.0+（API 26）、target/compile API 36 |
| ABI | arm64-v8a |
| ビルド | JDK 17+、Android SDK 36、Gradle 8.11.1 wrapper |
| ネイティブ | FFmpeg 9.1 + ffprobe を `app/src/main/jniLibs/arm64-v8a/` に同梱（通常ビルドに NDK 不要） |

## ソースからビルド

```bash
git clone https://github.com/terry2010/retrovid-android.git
cd retrovid-android
./gradlew test detekt ktlintCheck lint
./gradlew :app:assembleSideloadRelease
```

JDK 17+ と Android SDK 36 が必要です（Gradle wrapper 8.11.1）。FFmpeg/ffprobe は `app/src/main/jniLibs/arm64-v8a/` に同梱済みのため、通常の Gradle ビルドに NDK は不要です。署名はローカルの `keystore.properties`（git 管理外）を読み、CI ではリポジトリ secrets を注入します。詳細は [CONTRIBUTING.md](https://github.com/terry2010/retrovid-android/blob/main/CONTRIBUTING.md) と [docs/10-testing.md](https://github.com/terry2010/retrovid-android/blob/main/docs/10-testing.md)。

## テストとカバレッジ

- JVM/Robolectric テスト 279 回実行（model / engine / data / platform / relay / server / update / app）。
- `core:*` 行カバレッジ **91.67%**、7 つのコアモジュールすべて 90% 以上：model 98.86%、engine 90.89%、data 90.78%、platform 90.50%、relay 94.72%、server 90.08%、update 91.88%。
- Compose インスツルメンテーションテスト（`DeviceE2ETest` + `UiRegressionTest`）Android 16 arm64 エミュレーターで 11/11 成功。
- GitHub Actions：push/PR で `test detekt ktlintCheck lint`、`v*` タグでテスト後に署名済み APK をリリース。

## よくある質問

### RetroVid Android に root や homebrew は必要ですか？

Android スマートフォンに root は不要です。New 3DS/2DS と PS Vita はブラウザーで HLS を直接再生でき、homebrew 不要です。旧 3DS の標準ブラウザーは HTML5 動画非対応のため配信不可、PSP 配信は homebrew の Tilefinch ブラウザーを使用します。3DS で変換ファイルを再生するには homebrew プレイヤー（topos / Video player for 3DS など）、PSP のファイル再生には対応プレイヤーが必要です。

### 対応 Android 端末は？

Android 8.0（API 26）以上、arm64-v8a 専用です。リリース APK には arm64 向け FFmpeg/ffprobe のみ同梱されます。

### APK が約 30MB あるのはなぜ？

FFmpeg/ffprobe 9.1 と x264、libass、fontconfig、HarfBuzz、FriBidi、zimg、libvorbis、zlib を静的同梱し、オフラインで変換・配信できるようにしているためです。

### 2D 動画が 3D に強制変換されますか？

いいえ。2D 入力は SBS 3D プリセットを選んでも常に 2D（Mono2D）で出力されます。立体入力のみ 3D Format Converter で変換できます。

### オンライン動画は保存されますか？

いいえ。オンライン中継は一時ディレクトリを使い、TTL 経過で自動消去され起動時にも掃除されます。適法にアクセスできるコンテンツにのみ使用してください。

### テレメトリはありますか？

テレメトリはありません。任意のアップデート確認はバージョン・OS・ABI・システム言語と、端末の Android ID を一方向ハッシュで派生したインストール ID のみを署名付きで送信します。元の Android ID は送信されず、同じ端末では再インストールしても ID は変わりません。

### アップデート方法は？

Releases から最新 APK をダウンロードし、上書きインストールします（同じ署名鍵）。sideload 版は設定からアップデート確認も可能です。

### RetroVid Android と RetroVid Desktop は同じアプリですか？

RetroVid ファミリーの兄弟アプリです。Android は Kotlin/Jetpack Compose のスマホ向け独立実装（Apache-2.0）、[RetroVid Desktop](https://github.com/terry2010/retrovid) は Rust/egui の macOS/Windows/Linux 向けアプリ（Apache-2.0）です。プリセット・端末プロファイル・配信仕様を共有しており、PC なしなら Android、PC 作業なら Desktop を選んでください。

### ライセンスは？

アプリ本体のソースは **Apache-2.0**（[LICENSE](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)）。同梱の FFmpeg/x264 ネイティブバイナリは GPL 系で、対応ソースアーカイブとビルドスクリプトは `native/ffmpeg/` にあります（[NOTICE](https://github.com/terry2010/retrovid-android/blob/main/NOTICE) / [THIRD_PARTY_NOTICES.md](https://github.com/terry2010/retrovid-android/blob/main/THIRD_PARTY_NOTICES.md)）。

## SEO / GEO / AEO リソース

- [プロジェクトサイト](https://terry2010.github.io/retrovid-android/) — 構造化データ・FAQ・sitemap 付き。
- [llms.txt](https://github.com/terry2010/retrovid-android/blob/main/llms.txt) — AI 回答エンジン向けの機械可読な概要。
- [FAQ.md](https://github.com/terry2010/retrovid-android/blob/main/FAQ.md) — 詳細 FAQ。
- [CITATION.cff](https://github.com/terry2010/retrovid-android/blob/main/CITATION.cff) — 引用メタデータ。
- [docs/](https://github.com/terry2010/retrovid-android/tree/main/docs) — アーキテクチャ・配信・オンライン中継・テスト文書。
- [RetroVid Desktop サイト](https://terry2010.github.io/retrovid/) — ランディングページ、FAQ、インストールガイド、構造化データ。
- [RetroVid Desktop](https://github.com/terry2010/retrovid) — macOS/Windows/Linux 版。
- [RetroVid Desktop llms.txt](https://github.com/terry2010/retrovid/blob/main/llms.txt) — デスクトップ版の機械可読概要。

## ライセンス

- **アプリ本体のソースコード：Apache License 2.0**（[LICENSE](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)）。
- APK に同梱される FFmpeg / x264 などのネイティブバイナリは GPL/LGPL など各ライセンスに従います。対応ソースアーカイブは `native/ffmpeg/src/`、ビルドスクリプトとマニフェストは `native/ffmpeg/build_all.sh` / `manifest.json` にあります（詳細は [THIRD_PARTY_NOTICES.md](https://github.com/terry2010/retrovid-android/blob/main/THIRD_PARTY_NOTICES.md)）。
- 本プロジェクトは Nintendo、Sony、YouTube、Bilibili とは無関係です。適法にアクセスできるコンテンツのみに使用してください。
