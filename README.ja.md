# RetroVid Android

[![Android CI](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/terry2010/retrovid-android?display_name=tag)](https://github.com/terry2010/retrovid-android/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
[![Website](https://img.shields.io/badge/website-terry2010.github.io%2Fretrovid--android-0f766e.svg)](https://terry2010.github.io/retrovid-android/)

**RetroVid Android は Android スマートフォンを、レトロ携帯ゲーム機（Nintendo 3DS / 2DS、PSP、PS Vita）向けの動画変換ツール・LAN HLS ストリーミングサーバー・オンライン動画リレーに変えるアプリです。** ローカル動画の変換、Wi‑Fi 経由の HLS 配信、立体視 3D（SBS/HSBS/OU/HOU）の自動検出、YouTube/Bilibili リンクの中継、字幕の焼き込み/格納、QR コードによるペアリングに対応します。New 3DS/2DS や PS Vita で root や homebrew は不要です。

[English](README.md) · [简体中文](README.zh-CN.md) · 日本語 · [プロジェクトサイト](https://terry2010.github.io/retrovid-android/) · [FAQ](FAQ.md) · [最新 APK をダウンロード](https://github.com/terry2010/retrovid-android/releases/latest)

## 主な機能

- **ローカル変換キュー**：3DS SBS 3D / 3DS 2D / Old 3DS / PS Vita / PSP / 3D Format Converter プリセット。キュー、取消、再試行、プレビュー、`Movies/RetroVid/` への出力。
- **LAN ストリーミング**：内蔵 Ktor HLS サーバー、3DS/Vita/PSP 向け端末別ページ、アイドル時の一時停止（SIGSTOP/SIGCONT）、視聴ゲート、同時実行上限、シーク位置を保持する再構築と永続キャッシュ。
- **オンライン中継**：YouTube/Bilibili の URL または共有テキストからタイトル・フォーマット・字幕を解決し、ループバック HTTP レンジブリッジ経由で HLS 配信。オンラインセッションは TTL で自動消去。
- **3D 対応**：メタデータ・ファイル名・ピクセル投票の 3 層検出。2D ソースは常に 2D のまま（3D へ強制変換しない）。3DS 向け HLS frame-packing SEI と MKV stereo_mode メタデータに対応。
- **字幕**：外部/埋め込み SRT/ASS を WebVTT 変換、libass 焼き込み、MKV 格納。
- **Android らしい設計**：SAF 取り込み、MediaStore 出力、Media3 プレビュー、Room キュー、DataStore 設定、フォアグラウンドサービスと復旧、sideload 版の任意アップデート確認。
- **3 言語 UI**：English / 简体中文 / 日本語。テレメトリなし・端末識別子の収集なし。

## ダウンロードとインストール

1. **[Releases](https://github.com/terry2010/retrovid-android/releases/latest)** から `RetroVid-<version>-android.apk` をダウンロード。
2. Android でブラウザ/ファイルマネージャーに「不明なアプリのインストール」を許可し、APK を開いてインストール。
3. **Android 8.0+（API 26+）、arm64-v8a 専用**。各リリースに SHA-256 チェックサムを添付します。

## クイックスタート

1. **ローカル変換**：動画を追加 → プリセット（`3DS (SBS 3D)` / `3DS (2D)` / `PSP` など）を選択 →「変換」→ `Movies/RetroVid/` に保存。
2. **LAN ストリーミング**：「ストリーミング」を開きサーバーを開始 → 携帯機を同じ Wi‑Fi/テザリングに接続 → QR コードまたは表示 URL をブラウザで開く。
3. **オンライン動画**：ストリーミング画面から YouTube/Bilibili を開き、URL を貼り付け（共有テキストも可）→ 結果をタップして再生。
4. **3DS 再生**：New 3DS/2DS のブラウザで HLS を直接再生可能。立体コンテンツでは 3D を自動有効化。

## ビルド

```bash
git clone https://github.com/terry2010/retrovid-android.git
cd retrovid-android
./gradlew test detekt ktlintCheck lint
./gradlew :app:assembleSideloadRelease
```

JDK 17+ と Android SDK 36 が必要です（Gradle wrapper 8.11.1）。FFmpeg/ffprobe は `app/src/main/jniLibs/arm64-v8a/` に同梱済みのため、通常の Gradle ビルドに NDK は不要です。署名はローカルの `keystore.properties`（git 管理外）を読み、CI ではリポジトリ secrets を注入します。

## テストとカバレッジ

- JVM/Robolectric テスト 279 回実行（model / engine / data / platform / relay / server / update / app）。
- `core:*` 行カバレッジ **91.67%**、7 つのコアモジュールすべて 90% 以上：model 98.86%、engine 90.89%、data 90.78%、platform 90.50%、relay 94.72%、server 90.08%、update 91.88%。
- Compose インスツルメンテーションテスト（`DeviceE2ETest` + `UiRegressionTest`）Android 16 arm64 エミュレーターで 11/11 成功。
- GitHub Actions：push/PR で `test detekt ktlintCheck lint`、`v*` タグでテスト後に署名済み APK をリリース。

## ライセンス

- **アプリ本体のソースコード：Apache License 2.0**（[LICENSE](LICENSE)）。
- APK に同梱される FFmpeg / x264 などのネイティブバイナリは GPL/LGPL など各ライセンスに従います。対応ソースアーカイブは `native/ffmpeg/src/`、ビルドスクリプトとマニフェストは `native/ffmpeg/build_all.sh` / `manifest.json` にあります（詳細は [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)）。
- 本プロジェクトは Nintendo、Sony、YouTube、Bilibili とは無関係です。適法にアクセスできるコンテンツのみに使用してください。

その他：[FAQ](FAQ.md) · [llms.txt](llms.txt) · [docs/](docs/) · [デスクトップ版](https://github.com/terry2010/retrovid)
