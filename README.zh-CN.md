# RetroVid Android

[![Android CI](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/terry2010/retrovid-android?display_name=tag)](https://github.com/terry2010/retrovid-android/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
[![Website](https://img.shields.io/badge/website-terry2010.github.io%2Fretrovid--android-0f766e.svg)](https://terry2010.github.io/retrovid-android/)

**RetroVid Android 把 Android 手机变成面向复古掌机（Nintendo 3DS / 2DS、PSP、PS Vita）的视频转码器、局域网 HLS 串流服务器与在线视频中继站。** 支持本地视频转码、Wi‑Fi HLS 串流、3D 立体格式自动识别（SBS/HSBS/OU/HOU）、YouTube/Bilibili 链接中继、字幕烧录/封装与二维码配对。New 3DS/2DS 与 PS Vita 无需破解或 homebrew。

[English](README.md) · 简体中文 · [日本語](README.ja.md) · [项目网站](https://terry2010.github.io/retrovid-android/) · [FAQ](FAQ.md) · [下载最新 APK](https://github.com/terry2010/retrovid-android/releases/latest)

## 功能亮点

- **本地转换队列**：内置 3DS SBS 3D / 3DS 2D / Old 3DS / PS Vita / PSP / 3D Format Converter 预设；队列、取消、重试、预览与 `Movies/RetroVid/` 发布。
- **局域网串流**：手机内置 Ktor HLS 服务器，3DS/Vita/PSP 自适应页面；闲时自动冻结转码（SIGSTOP/CONT），观看门控、并发上限、seek 位置保留重建与持久缓存。
- **在线中继**：粘贴 YouTube/Bilibili 链接或分享文本，解析标题/清晰度/字幕，经本机 loopback 范围桥接以 HLS 串流；在线会话临时目录按 TTL 自动蒸发。
- **3D 支持**：元数据、文件名与像素投票三层立体检测；2D 源始终保持 2D，不强行转 3D；支持 3DS HLS frame-packing SEI 与 MKV stereo_mode 元数据。
- **字幕**：外挂/内嵌 SRT/ASS 转 WebVTT、libass 烧录或 MKV 封装。
- **现代 Android**：SAF 导入、MediaStore 发布、Media3 预览、Room 队列、DataStore 设置、前台服务与恢复、可选自升级（sideload 包系统安装确认）。
- **三语界面**：English / 简体中文 / 日本語；无遥测、无设备标识收集。

## 下载安装

1. 打开 **[Releases](https://github.com/terry2010/retrovid-android/releases/latest)** 下载 `RetroVid-<版本>-android.apk`。
2. 在 Android 上允许浏览器/文件管理器“安装未知应用”，然后打开 APK 安装。
3. 要求 **Android 8.0+（API 26+）、arm64-v8a**；每个 release 同时发布 SHA-256 校验文件。

## 快速上手

1. **本地转换**：添加视频 → 使用关联预设（如 `3DS (SBS 3D)` / `3DS (2D)` / `PSP`）→ 点击「转换」，产物发布到 `Movies/RetroVid/`。
2. **局域网串流**：打开「串流」→ 启动服务器 → 掌机连接同一 Wi‑Fi/热点 → 扫码或输入页面地址。
3. **在线视频**：串流页打开 YouTube/Bilibili，粘贴 URL 或含链接的分享文本，点击结果直接串流。
4. **3DS 播放**：New 3DS/2DS 浏览器可直接播 HLS；检测到立体内容时自动启用 3D。

## 构建

```bash
git clone https://github.com/terry2010/retrovid-android.git
cd retrovid-android
./gradlew test detekt ktlintCheck lint
./gradlew :app:assembleSideloadRelease
```

需要 JDK 17+ 与 Android SDK 36；Gradle wrapper 为 8.11.1。原生 FFmpeg/ffprobe 已放 `app/src/main/jniLibs/arm64-v8a/`，常规 Gradle 构建不需要 NDK。签名读取本地 `keystore.properties`（已被 git 忽略）；CI 使用仓库 secrets 注入。

## 测试与覆盖率

- 279 次 JVM/Robolectric 测试执行，覆盖 model / engine / data / platform / relay / server / update / app。
- `core:*` 行覆盖率 **91.67%**，全部 7 个核心模块 ≥90%：model 98.86%、engine 90.89%、data 90.78%、platform 90.50%、relay 94.72%、server 90.08%、update 91.88%。
- Compose 仪器测试（`DeviceE2ETest` + `UiRegressionTest`）Android 16 arm64 模拟器 11/11 通过。
- GitHub Actions：push/PR 跑 `test detekt ktlintCheck lint`；推送 `v*` 标签运行测试并发布签名 APK。

## 许可

- **项目源码：Apache License 2.0**（见 [LICENSE](LICENSE)）。
- 随 APK 分发的 FFmpeg / x264 等原生二进制为 GPL/LGPL 等各自许可；对应源码归档位于 `native/ffmpeg/src/`，构建脚本与清单为 `native/ffmpeg/build_all.sh` / `manifest.json`，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- 本项目与 Nintendo、Sony、YouTube、Bilibili 无关联；请仅用于您有权访问的内容。

其他文档：[完整 FAQ](FAQ.md) · [llms.txt](llms.txt) · [docs/](docs/) · [桌面版](https://github.com/terry2010/retrovid)
