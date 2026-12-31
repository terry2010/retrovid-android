# RetroVid Android

[![Android CI](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/terry2010/retrovid-android?display_name=tag)](https://github.com/terry2010/retrovid-android/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)
[![Website](https://img.shields.io/badge/website-terry2010.github.io%2Fretrovid--android-0f766e.svg)](https://terry2010.github.io/retrovid-android/)

**RetroVid Android 把 Android 手机变成面向复古掌机（Nintendo 3DS / 2DS、PSP、PS Vita）的视频转码器、局域网 HLS 串流服务器与在线视频中继站。** 支持本地视频转码、Wi‑Fi HLS 串流、3D 立体格式自动识别（SBS/HSBS/OU/HOU）、YouTube/Bilibili 链接中继、字幕烧录/封装与二维码配对。手机无需 root；New 3DS/2DS 与 PS Vita 浏览器串流无需 homebrew。

[English](https://github.com/terry2010/retrovid-android/blob/main/README.md) · 简体中文 · [日本語](https://github.com/terry2010/retrovid-android/blob/main/README.ja.md) · [项目网站](https://terry2010.github.io/retrovid-android/) · [FAQ](https://github.com/terry2010/retrovid-android/blob/main/FAQ.md) · [下载最新 APK](https://github.com/terry2010/retrovid-android/releases/latest)

> **想在电脑上用？** 请使用 **[RetroVid Desktop](https://terry2010.github.io/retrovid/)**（[GitHub](https://github.com/terry2010/retrovid)，macOS / Windows / Linux）——同一套视频转换、局域网串流与 YouTube/Bilibili 中继流程的桌面兄弟项目。需要大屏批量处理选 Desktop；想完全不用电脑就选 RetroVid Android。

## RetroVid Android 与 RetroVid Desktop 对比

| | **RetroVid Android**（本仓库） | **[RetroVid Desktop](https://github.com/terry2010/retrovid)** |
|---|---|---|
| 运行平台 | Android 8.0+ 手机/平板（arm64-v8a） | macOS、Windows、Linux |
| 适合场景 | 无电脑/随身使用、手机热点、本地处理 | 大屏批量转换与桌面工作流 |
| 转换引擎 | 手机内置 FFmpeg 9.1（arm64） | 电脑内置静态 FFmpeg |
| 共同点 | 相同的 3DS/PSP/Vita 预设、3D 检测、HLS 串流、字幕与在线中继模型 | 桌面为行为基线，Android 与之对齐 |
| 许可证 | Apache-2.0 | Apache-2.0 |
| 下载 | [Android APK Releases](https://github.com/terry2010/retrovid-android/releases/latest) | [Desktop Releases](https://github.com/terry2010/retrovid/releases/latest) |
| 源码 | [terry2010/retrovid-android](https://github.com/terry2010/retrovid-android) | [terry2010/retrovid](https://github.com/terry2010/retrovid) |

## 快速回答

- **RetroVid Android 是什么？** 开源 Android 应用（`com.terry2010.retrovid`），为 Nintendo 3DS/2DS、PSP、PS Vita 转换视频并通过局域网串流 HLS，也可中继 YouTube/Bilibili 链接到掌机浏览器。
- **需要电脑或 homebrew 吗？** 不需要电脑。New 3DS/2DS 与 PS Vita 浏览器串流无需 homebrew；老 3DS 播放转换文件需要 homebrew 播放器；PSP 串流使用 homebrew 的 Tilefinch 浏览器。
- **会把 2D 强制转成 3D 吗？** 不会，2D 输入始终输出 2D（Mono2D）；立体输入按所选输出格式处理。
- **在线视频会被下载吗？** 不会，在线会话为临时目录，空闲 TTL 后自动蒸发。请仅用于您有权访问的内容。
- **许可证？** 应用源码为 Apache-2.0；内置 FFmpeg/x264 原生二进制为 GPL 系列，对应源码归档与构建脚本位于 `native/ffmpeg/`。

## 功能亮点

- **本地转换队列**：内置 3DS SBS 3D / 3DS 2D / Old 3DS / PS Vita / PSP / 3D Format Converter 预设；队列、取消、重试、预览与 `Movies/RetroVid/` 发布。
- **局域网串流**：手机内置 Ktor HLS 服务器，3DS/Vita/PSP 自适应页面；闲时自动冻结转码（SIGSTOP/CONT），观看门控、并发上限、seek 位置保留重建与持久缓存。
- **在线中继**：粘贴 YouTube/Bilibili 链接或分享文本，解析标题/清晰度/字幕，经本机 loopback 范围桥接以 HLS 串流；在线会话临时目录按 TTL 自动蒸发。
- **3D 支持**：元数据、文件名与像素投票三层立体检测；2D 源始终保持 2D，不强行转 3D；支持 3DS HLS frame-packing SEI 与 MKV stereo_mode 元数据。
- **字幕**：外挂/内嵌 SRT/ASS 转 WebVTT、libass 烧录或 MKV 封装。
- **现代 Android**：SAF 导入、MediaStore 发布、Media3 预览、Room 队列、DataStore 设置、前台服务与恢复、可选自升级（sideload 包系统安装确认）。
- **三语界面**：English / 简体中文 / 日本語；无遥测。

## 下载安装

1. 打开 **[Releases](https://github.com/terry2010/retrovid-android/releases/latest)** 下载 `RetroVid-<版本>-android.apk`。
2. 在 Android 上允许浏览器/文件管理器“安装未知应用”，然后打开 APK 安装。
3. 要求 **Android 8.0+（API 26+）、arm64-v8a**；每个 release 同时发布 SHA-256 校验文件。

> GitHub Releases 仅发布支持自更新的 sideload APK，不再发布 Play 版本；sideload APK 支持应用内检查更新。

## 快速上手

1. **本地转换**：添加视频 → 使用关联预设（如 `3DS (SBS 3D)` / `3DS (2D)` / `PSP`）→ 点击「转换」，产物发布到 `Movies/RetroVid/`。
2. **局域网串流**：打开「串流」→ 启动服务器 → 掌机连接同一 Wi‑Fi/热点 → 扫码或输入页面地址。
3. **在线视频**：串流页打开 YouTube/Bilibili，粘贴 URL 或含链接的分享文本，点击结果直接串流。
4. **3DS 播放**：New 3DS/2DS 浏览器可直接播 HLS；检测到立体内容时自动启用 3D。

## 环境要求

| 项 | 要求 |
|---|---|
| 系统 | Android 8.0+（API 26），target/compile API 36 |
| ABI | arm64-v8a |
| 构建 | JDK 17+、Android SDK 36、Gradle 8.11.1 wrapper |
| 原生 | FFmpeg 9.1 + ffprobe 已放 `app/src/main/jniLibs/arm64-v8a/`（常规构建无需 NDK） |

## 从源码构建

```bash
git clone https://github.com/terry2010/retrovid-android.git
cd retrovid-android
./gradlew test detekt ktlintCheck lint
./gradlew :app:assembleSideloadRelease
```

需要 JDK 17+ 与 Android SDK 36；Gradle wrapper 为 8.11.1。原生 FFmpeg/ffprobe 已放 `app/src/main/jniLibs/arm64-v8a/`，常规 Gradle 构建不需要 NDK。签名读取本地 `keystore.properties`（已被 git 忽略）；CI 使用仓库 secrets 注入。详见 [CONTRIBUTING.md](https://github.com/terry2010/retrovid-android/blob/main/CONTRIBUTING.md) 与 [docs/10-testing.md](https://github.com/terry2010/retrovid-android/blob/main/docs/10-testing.md)。

## 测试与覆盖率

- 279 次 JVM/Robolectric 测试执行，覆盖 model / engine / data / platform / relay / server / update / app。
- `core:*` 行覆盖率 **91.67%**，全部 7 个核心模块 ≥90%：model 98.86%、engine 90.89%、data 90.78%、platform 90.50%、relay 94.72%、server 90.08%、update 91.88%。
- Compose 仪器测试（`DeviceE2ETest` + `UiRegressionTest`）Android 16 arm64 模拟器 11/11 通过。
- GitHub Actions：push/PR 跑 `test detekt ktlintCheck lint`；推送 `v*` 标签运行测试并发布签名 APK。

## 常见问题

### RetroVid Android 需要 root 或 homebrew 吗？

Android 手机不需要 root。New 3DS/2DS 与 PS Vita 可直接用浏览器播放 HLS，无需 homebrew。老 3DS 浏览器不支持 HTML5 视频，无法直接串流；PSP 串流使用 homebrew 的 Tilefinch 浏览器。3DS 播放转换文件需要 homebrew 播放器（如 topos / Video player for 3DS），PSP 文件播放需要兼容播放器。

### 支持哪些 Android 设备？

Android 8.0（API 26）及以上，仅 arm64-v8a；发布 APK 仅包含 arm64 原生 FFmpeg/ffprobe。

### 为什么 APK 约 30MB？

内置静态 FFmpeg/ffprobe 9.1 与 x264、libass、fontconfig、HarfBuzz、FriBidi、zimg、libvorbis、zlib，离线可用。

### 2D 视频会被强制转 3D 吗？

不会。2D 输入始终输出 2D（Mono2D），即使选择 SBS 3D 预设；立体输入可用 3D Converter 转换。

### 在线视频会永久保存吗？

不会。在线中继使用临时目录，按 TTL 自动蒸发并在启动时清扫。请仅用于您有权访问的内容。

### 应用会收集数据吗？

无遥测。可选更新检查仅发送版本、系统、ABI、系统语言与安装 ID（由设备 Android ID 经单向哈希派生并签名），不会上传原始 Android ID；同一设备卸载重装后安装 ID 保持不变。

### 如何更新应用？

从 Releases 下载最新 APK 覆盖安装（同一签名密钥）；sideload 版也可在设置中检查更新。

### RetroVid Android 和 RetroVid Desktop 是同一个软件吗？

它们是 RetroVid 家族的两个兄弟应用：Android 是独立的 Kotlin/Jetpack Compose 手机应用（Apache-2.0），[RetroVid Desktop](https://terry2010.github.io/retrovid/) 是 Rust/egui 的 macOS/Windows/Linux 桌面应用（Apache-2.0）。两者共享预设、设备档位与串流行为；不用电脑选 Android，用电脑选 Desktop。

### 使用什么许可证？

项目源码为 **Apache-2.0**（见 [LICENSE](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)）。随 APK 分发的 FFmpeg/x264 原生二进制为 GPL 系列，对应源码归档与构建脚本位于 `native/ffmpeg/`，详见 [NOTICE](https://github.com/terry2010/retrovid-android/blob/main/NOTICE) 与 [THIRD_PARTY_NOTICES.md](https://github.com/terry2010/retrovid-android/blob/main/THIRD_PARTY_NOTICES.md)。

## SEO / GEO / AEO 资源

- [项目网站](https://terry2010.github.io/retrovid-android/) — 含结构化数据、FAQ 与 sitemap。
- [llms.txt](https://github.com/terry2010/retrovid-android/blob/main/llms.txt) — 面向 AI 答案引擎的机器可读项目概述。
- [FAQ.md](https://github.com/terry2010/retrovid-android/blob/main/FAQ.md) — 详细问答。
- [CITATION.cff](https://github.com/terry2010/retrovid-android/blob/main/CITATION.cff) — 引用元数据。
- [docs/](https://github.com/terry2010/retrovid-android/tree/main/docs) — 架构、串流、在线中继、测试与路线图文档。
- [RetroVid Desktop 桌面版网站](https://terry2010.github.io/retrovid/) — 落地页、FAQ、安装指南与结构化数据。
- [RetroVid Desktop 桌面版](https://github.com/terry2010/retrovid) — macOS/Windows/Linux 版本。
- [RetroVid Desktop llms.txt](https://github.com/terry2010/retrovid/blob/main/llms.txt) — 桌面版机器可读概述。

## 许可

- **项目源码：Apache License 2.0**（见 [LICENSE](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)）。
- 随 APK 分发的 FFmpeg / x264 等原生二进制为 GPL/LGPL 等各自许可；对应源码归档位于 `native/ffmpeg/src/`，构建脚本与清单为 `native/ffmpeg/build_all.sh` / `manifest.json`，详见 [THIRD_PARTY_NOTICES.md](https://github.com/terry2010/retrovid-android/blob/main/THIRD_PARTY_NOTICES.md)。
- 本项目与 Nintendo、Sony、YouTube、Bilibili 无关联；请仅用于您有权访问的内容。
