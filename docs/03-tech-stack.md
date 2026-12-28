# 03 · 技术栈、构建与原生打包

## 1. 选型总表

| 层 | 选型 | 理由 / 不选其他 |
|---|---|---|
| 语言 | **Kotlin**（K2 编译器；Java 工具链按 17 目标，Gradle 运行 JDK 21/25——AGP 9.x floor 17） | Android 一等公民；协程/密封类适合状态机；JVM 单测快 |
| UI | **Jetpack Compose + Material 3** | 声明式、适配横竖屏/平板；避免 XML 与 View 绑定层；无障碍语义可控 |
| 导航 | Navigation Compose（或类型安全 Compose Navigation） | 少量目的地（队列/详情/测试/串流/设置/更新弹窗） |
| 架构分层 | 模块化 + 单向数据流（ViewModel/Controller → StateFlow） | 见 `02-architecture.md` |
| 异步 | Kotlin Coroutines + Flow；`Dispatchers.IO` 执行子进程/网络；无 RxJava | 结构化并发，取消语义清晰 |
| 序列化 | kotlinx.serialization（JSON）/ 自研或成熟 TOML 解析器 | 预设必须兼容桌面 TOML；解析器 M0 选型（要求：保留字符串/数字/布尔、拒绝畸形、无反射阻塞） |
| 数据库 | **Room**（SQLite）+ 迁移测试 | 队列/书签持久化；WAL 默认；见 04 |
| 轻设置 | **DataStore Preferences**（键值） | 语言/主题/端口/代理/策略标志等；无 SharedPreferences |
| HTTP 客户端 | **OkHttp**（+ kotlinx 或自封装） | 连接池、HTTP/2、`ProxySelector`/per-route `proxy`、可取消、流式 body、Range 续传 |
| 内嵌服务器 | **Ktor Server CIO**（`ktor-server-cio`） | 纯 Kotlin/协程；路由简单；可控嵌入应用协程作用域；比手写 HTTP 稳（Range/keep-alive/HEAD/multipart 语义） |
| 视频预览 | **AndroidX Media3 ExoPlayer** | 硬件解码原片/成品；字幕/播放控制成熟；替代桌面自建 rawvideo+PCM 管线 |
| 图片/QR | ZXing core（生成矩阵→Bitmap）或等价纯 Kotlin 库；Coil（如展示封面，可选） | 桌面 `qrcode` 同款逻辑（QR 仅内容不同） |
| 日志 | 自研 `AppLog`（环形 + 文件）或 KotlinLogging/Timber 包装 | 需环形缓冲+可分享+崩溃文件；避免引入自动上报 SDK |
| 测试 | JUnit（JVM）、Turbine（Flow）、Robolectric、Ktor `testApplication`、MockWebServer、Compose UI Test、AndroidX Instrumentation | 见 10 |
| 原生引擎 | **FFmpeg 9.x 静态构建**（GPL，含 x264/libass/libvorbis/zimg 等）+ ffprobe | 见 §4；同桌面参数与行为；**不引入** ffmpeg-kit（已退役/停止发布、无法按需打补丁、16KB 风险） |
| 在线解析 | `RemoteResolver` 接口；默认候选 **内嵌 Python+yt-dlp**（如 `youtubedl-android` 或自打 Python 运行时包），备选纯 Kotlin 实现 | 见 §5；行为与桌面现役一致 |
| 构建 | Gradle Kotlin DSL + Version Catalog；AGP 9.x 与 Studio 配套（Studio 2026.1.2 上限 AGP 9.3 + Gradle ≥9.5.0；升 Rabbit 3 后可到 AGP 9.5.3 + Gradle 9.6.0；KGP ≥2.2.10）；Android SDK `compileSdk 36`、`targetSdk 36`、`minSdk 26` | target 36 对应 Android 16 行为；min 26 让 SAF/FGS/通知渠道/Os.kill 齐全；本机环境见 §7.1 |
| 原生交叉编译 | Android NDK r27+ 稳定版（16KB 页对齐支持；如 r29 `29.0.14206865` / r30 `30.0.16248370`；本机现装 `30.0.15729638` 是 r30-beta2 需换 stable）+ 自建脚本；不需要 Rust/CMake 工程（只在依赖库脚本里） | 见 §4、§7.1 |
| 代码质量 | ktlint（或 spotless）+ detekt + Android Lint | CI 门禁，零警告 |

版本锁定：所有版本进 `gradle/libs.versions.toml`，Gradle wrapper 固定；升级走单独 PR 并跑全量仪器回归（桌面教训：依赖升级可能只在特定平台子树暴露编译问题——Android 最小回归=真机/模拟器 `connectedCheck`）。

## 2. 为何用 Kotlin 重写引擎而不是复用 Rust 核心（ADR-02）

备选：把桌面 `input3d.rs / stereodetect.rs / presets / command.rs / subtitles` 抽成 Rust crate，`cargo-ndk` 编 `.so` + UniFFI/JNI 调。评估：

| 维度 | Kotlin 重写（选定） | Rust 共享核（未选） |
|---|---|---|
| 构建链 | 只需 Android 工具链（+ffmpeg 原生脚本） | NDK + Rust + cargo-ndk + UniFFI + Rust/AGP 双构建缓存；CI 复杂度显著上升 |
| 维护者门槛 | Kotlin 全栈即可 | 需同时维护 Rust + Kotlin 两语言 |
| 与平台层测试 | JVM 单测直接测引擎 | 需交叉编译 JVM 库或 instrumentation 才能测 Rust 端 |
| 行为一致性风险 | 改写漂移 —— 用**金样向量**锁死（见 04 §6、05 §10、10 §5） | 一致性最高，但 FFI 边界/线程/错误映射仍有漂移 |
| UI/服务器/在线本来就是 Kotlin 重写 | 同一语言、同一测试框架 | 只有纯逻辑一小块复用，收益有限 |

**一致性保证手段**（不是靠记忆）：
1. 桌面测试中的输入→期望输出（argv 列表、几何值、检测判定、字幕事件、页面 HTML 关键片段）抽成 `core/engine/src/test/resources/golden/*.json`；来源标注桌面测试函数名（如 `xcode_args_fps_cap`、`build_args_seek_applies_per_media_input`、`setsar=1/2`）。
2. M1 起每个引擎能力先落金样断言再写实现（TDD 式移植）。
3. 新增桌面行为时，同步向金样集追加向量（人工或脚本从桌面仓导出），防止两项目漂移。

## 3. 应用构建与工程配置（规划）

```
retrovid-android/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/libs.versions.toml
├── gradle.properties
├── app/build.gradle.kts                 # applicationId = "com.terry2010.retrovid"
├── core/{model,engine,data,server,relay,update,platform}/build.gradle.kts
├── native/ffmpeg/                       # 构建脚本+产物清单+NOTICE（输入物，非 Gradle 模块）
└── tools/                               # 金样导出、16KB 检查、体积门禁
```

关键配置（实施时落地）：
- `minSdk = 26`、`targetSdk = 36`、`compileSdk = 36`；`ndk.abiFilters += "arm64-v8a"`（本机 Apple Silicon 模拟器只能用 arm64-v8a 镜像，debug 同样用 arm64；Linux CI 可选加 `x86_64` 并同时构建 x86_64 ffmpeg 调试版）。
- `packaging { jniLibs { useLegacyPackaging = true } }`：**必须**解压 `.so` 到 `nativeLibraryDir` 才能执行 `libffmpeg.so`（Android 10+ W^X 限制）；确认 `extractNativeLibs` 生效且 `.so` 可执行位存在（S0-01/S0-02）。
- `android.buildFeatures.buildConfig = true`（版本号/端点覆盖/解析器标识）；release 开 R8（保留 kotlinx.serialization、Room、Ktor 需要的规则），R8 映射存档用于崩溃解读。
- 签名：release 用独立 keystore（不入库；CI secrets）；`versionCode` 单调递增（自更新要求新版 versionCode > 旧版）。debug 与 release 签名隔离。
- **版本递增规则（2026-12-27 起）**：每次编译交付 APK 前 `versionName` 末段加 1（加 `0.0.0.1`：`1.0.0` → `1.0.0.1` → `1.0.0.2` → `1.0.0.3` → `1.0.0.4` → `1.0.0.5` → `1.0.0.6` → `1.0.0.7` → `1.0.0.8` → `1.0.0.9` → `1.0.0.10` → `1.0.0.11` → `1.0.0.12` → `1.0.0.13` → `1.0.0.14` …），`versionCode` 同步 +1；当前交付版本 `1.0.0.14` / `10014`，下次 `1.0.0.15`；版本比较支持任意段数（`UpdateProtocol.compareSemver`），产物 `dist/RetroVid-<version>-android.apk`。
- Flavor：`sideload`（默认：内置 APK 自更新）与可选 `play`（关闭内置自更新/移除安装权限；G-09）。
- 依赖验证：Gradle dependency verification metadata；许可证清单脚本输出到 NOTICE。

## 4. FFmpeg for Android（核心交付件）

### 4.1 目标与组成

| 项 | 规格 |
|---|---|
| 版本 | FFmpeg **9.1 系列**（与桌面捆绑版本同代；具体 commit/版本固定并记录） |
| ABI | `arm64-v8a`（API 26+；发布 + 本机 arm64 模拟器）；`x86_64` 仅 Linux CI 可选调试 |
| 产物 | `libffmpeg.so`（ffmpeg CLI PIE）、`libffprobe.so`（ffprobe CLI PIE）→ `app/src/main/jniLibs/arm64-v8a/` |
| 静态依赖 | **x264**（含 `frame-packing` SEI 能力）、**libass** + freetype + fribidi + harfbuzz + libunibreak + **fontconfig**、**libvorbis** + libogg、**zimg**（zscale）、zlib |
| 明确不编 | openssl/gnutls（远程流量全走本机桥，见 05/07）、x265、fdk-aac、lame、vidstab、SDL、硬件加速后端（vaapi/vdpau/vulkan/mediacodec 编码封装）、libxcb/X11 |
| 编解码覆盖 | 解码依赖 ffmpeg 内置全部（h264/hevc/vp9/av1 软解、aac/mp3/ac3/dts/vorbis/flac/pcm 等）；编码只需 `libx264`、`mpeg4`、`aac`(native)、`libvorbis`、`copy` |
| 线程 | 默认自动（NEON）；不额外限制 |

### 4.2 构建要点（脚本放 `native/ffmpeg/`，CI 产出带 sha256 的预编译包）

1. 工具链：稳定版 NDK（r27+；本机见 §7.1，需把 r30-beta2 换为稳定版）`toolchains/llvm/prebuilt/<host>/bin/aarch64-linux-android26-clang`；`--host=aarch64-linux-android`、`--target-os=android`、`--arch=aarch64`、`--cpu=armv8-a`、`--enable-cross-compile`，`--sysroot` 指向 NDK sysroot。
2. 依赖按依赖序静态安装到 `--prefix=$OUT/aarch64`：zlib→x264→ogg/vorbis→zimg→freetype→fribidi→harfbuzz→libunibreak→fontconfig→libass→ffmpeg。全部 `--disable-shared --enable-static` + `-fPIC`；C++ 依赖（zimg/harfbuzz）用 `c++_static` 或最终 `-static-libstdc++` 合并，避免运行期依赖系统 `libc++_shared.so` 版本漂移。
3. FFmpeg configure 关键项（示意，以实际脚本为准）：
   ```
   --enable-gpl --enable-libx264 --enable-libass --enable-libfreetype \
   --enable-fontconfig --enable-libharfbuzz --enable-libfribidi \
   --enable-libvorbis --enable-libzimg --enable-zlib \
   --disable-shared --enable-static \
   --disable-doc --disable-debug --disable-symver \
   --pkg-config-flags=--static --extra-cflags="-O2 -fPIC" \
   --extra-ldflags="-Wl,-z,max-page-size=16384 -Wl,--gc-sections"
   ```
   保留 **ffmpeg** 与 **ffprobe** 程序；不编 ffplay；不启用 `--enable-version3`（避免引入非必要的 GPLv3 条款）。
4. 链接与命名：PIE 可执行（NDK 默认 `-pie`）；`-Wl,-z,max-page-size=16384`（16KB 页对齐）；strip（`llvm-strip --strip-all`）；重命名 `ffmpeg → libffmpeg.so`、`ffprobe → libffprobe.so` 放 `jniLibs/arm64-v8a/`（满足打包为 native lib 且可执行；不依赖 soname）。`llvm-readelf -l` 确认 PT_LOAD `Align 0x4000`。
5. 运行期环境（`ProcessSpec.env`）：
   - `TMPDIR=<cacheDir>/fftmp`（必须可写；不要依赖 `/tmp`）。
   - `FONTCONFIG_FILE=<filesDir>/fonts/fonts.conf`：应用首启从 assets 解出 fonts.conf，指向系统字体目录 `/system/fonts`（CJK：`NotoSansCJK-Regular.ttc` 等）+ 可写缓存目录 `<cacheDir>/fontconfig`。**字体渲染（尤其简中）是 M0 必验项**。
   - 不设 `LD_LIBRARY_PATH`（静态链接）；不传用户 env；`HOME=<filesDir>`。
6. 产物校验（CI 脚本，全部必须绿）：
   - `ffmpeg -hide_banner -version` / `-buildconf`：存在 `--enable-libx264/libass/libvorbis/libzimg`，不存在 openssl；
   - `ffmpeg -hide_banner -filters | grep -E ' ass | subtitles | zscale | stereo3d | loudnorm | yadif '`；
   - `ffmpeg -hide_banner -encoders | grep -E 'libx264|libvorbis|mpeg4| aac '`；
   - `ffmpeg -hide_banner -muxers | grep -E 'matroska|mp4|hls'`；
   - 16KB 对齐检查、sha256 清单、NOTICE 生成。
7. 溯源：`native/ffmpeg/manifest.json` 记录 ffmpeg/各依赖版本、源码 URL、构建脚本 commit、产物 sha256、许可证；发布时 NOTICE 含 GPL/LGPL 组件与源码获取地址（继承桌面 `NOTICE` 义务）。

### 4.3 为什么不用 ffmpeg-kit / 动态下载 ffmpeg

- ffmpeg-kit 上游已停止维护并撤下二进制发布（2025）；无法保证 16KB、安全补丁、依赖版本与桌面同代；其 API 也遮蔽了我们需要的完整 CLI 参数（`-progress`、`-copyts`、`-hls_flags temp_file+independent_segments`、`-metadata:s:v:0 stereo_mode`、`x264-params`）。
- Android 10+ 禁止从可写目录执行下载来的二进制；从 `nativeLibraryDir` 运行受签名保护的随包 `.so` 是唯一合规、稳定的 CLI 运行方式。运行时下载/替换 ffmpeg 不可行也不做（安全红线）。

### 4.4 调试/测试构建

- 本机（Apple Silicon）模拟器用 **arm64-v8a** 系统镜像——debug 包已含 arm64 调试原生即可跑；Linux CI 可选编 `x86_64` 放入 `src/debug/jniLibs/x86_64/`（仅 x86_64 调试模拟器）；release 只含 arm64。
- 真实设备测试必须 arm64；模拟器 e2e（本机 arm64-v8a / Linux x86_64）只作 CI 快速回归，不替代真机门禁（见 10）。

## 5. 在线解析（YouTube / Bilibili）——Android 方案评审

桌面现役：捆绑 yt-dlp（Rust 侧子进程），解析/搜索/字幕/多 P + 远程 Auto 条目内容检测；B 站相关推荐仅 API 路由（页面无入口）；两站统一走窗口化桥；格式 ≤480p AVC 优先、排除 m3u8；代理三态（URL 输入行 Proxy 面板）。Android 必须重新选型：

| 方案 | 说明 | 优点 | 风险/成本 | 结论 |
|---|---|---|---|---|
| **A. 内嵌 Python + yt-dlp（推荐先验）** | 用 `youtubedl-android` 类库或自打 Python-for-Android 资产（python 运行时 + yt-dlp zip），JNI 调 Python API/内置 CLI；产物从 assets 解压到 `filesDir`，原生库走 jniLibs | 与桌面同一解析器、同一格式池/搜索/字幕/多P逻辑；YT/B 站格式变化由上游维护；错误分类与桌面一致 | 包体 +15–30 MB；Python/原生库 16KB 对齐与 arm64 维护需 M0 验证；Python 进程内运行需注意 GIL/超时/取消（`-timeout`、可 kill） | **S0-05 首验**，通过即采用 |
| B. 纯 Kotlin 解析 | YouTube：自实现 InnerTube 客户端 + JS 挑战（nsig）/或第三方 extractor；Bilibili：公开 API + WBI 签名 | 无 Python，体积小、启动快 | YouTube JS 挑战/签名频繁变化维护重；第三方 extractor 许可证可能是 GPLv3（与 BSL 冲突需评估）；B 站反爬/风控（桌面已遇 412） | B 站部分作备选/辅助；YouTube 不作为首选 |
| C. 远端解析代理 | 自建服务器替客户端解析 | 客户端简单 | 隐私/离线/单点/合规与桌面定位相悖 | **否决** |
| D. 不内置在线功能 | 仅本地转换/串流 | 简单 | 丢失桌面核心差异化（YouTube on 3DS 唯一路径） | **否决** |

**接口隔离**：`RemoteResolver` 定义全部能力（`resolve(pageUrl)` / `search(site, q, limit)` / `related(site, vid)` / `expandMulti(url)` / `fetchSubtitles(url, langs, dir)` / `version`）。上层（队列、串流、桥、错误映射）只依赖接口，M0 用 mock 实现驱动全部测试；实现替换不涉及 UI/服务器。

**实现规范（无论 A/B）**：
- 版本随应用发布固定（无运行时自更新）；设置/诊断展示解析器版本。
- 解析输出字段与桌面 `RemoteEntry/RemoteVideo` 对齐；格式选择规则照搬（`protocol` 排除 m3u8/HLS；优先 ≤480p AVC，含音频；无则降级；`--no-playlist` 等）。
- 超时/取消：解析子调用独立超时（桌面 45s 级）并支持取消；大量输出必须并行排空（防管道死锁）。
- 网络出口：解析器自身的 HTTP 请求与桥共用同一站点代理策略；Android 系统代理（`ProxySelector.getDefault()`/ConnectivityManager）参与 `auto` 模式。
- 错误分类沿用：视频不存在 / 地区或年龄限制 / 网络失败。

## 6. 依赖清单（按模块，版本锁定于 catalog）

| 模块 | 依赖（名称为准） |
|---|---|
| core:model | kotlinx-serialization-core/json（可选） |
| core:engine | kotlinx-coroutines-core（仅 Flow/suspend 工具）；无第三方重依赖 |
| core:data | Room runtime/ktx/compiler(KSP)、DataStore preferences、kotlinx-serialization-json、DocumentFile |
| core:platform | AndroidX Core KTX、Lifecycle Service、Foreground Service 相关系统 API、ZXing core、OkHttp（下载 APK） |
| core:server | Ktor server CIO/core、kotlinx-coroutines、OkHttp（仅桥/上游或由 relay 注入接口） |
| core:relay | OkHttp (+ kotlinx-serialization-json)；解析器实现依赖（A：内嵌 Python 库/资产；B：自实现） |
| core:update | OkHttp、kotlinx-serialization-json、AndroidX PackageInstaller（系统 API）、FileProvider |
| app | Compose BOM（ui/material3/activity-compose/lifecycle-runtime-compose/navigation-compose）、Media3 exoplayer/ui、Coil(可选)、ZXing、Core KTX |

不引入：Sentry/Firebase/广告/统计 SDK（隐私承诺）；Room 以外的 ORM；RxJava；Hilt/Dagger（`AppContainer` 手写 DI 足够小，减少 KSP 构建成本；团队变大再评估）。

## 7. 构建环境与命令（目标形态）

- 环境：JDK 21（Studio JBR；AGP 9.x floor JDK 17；编译 toolchain 17/21 按需）；Android Studio 2026.1.2 可用，建议升 Rabbit 3 Patch 1（2026.2.3.7）；Android SDK Platform 36 + Build-Tools 36.0.0；NDK 稳定版 r27+（本机待换稳定版，见 §7.1）；无需 Python/Rust（解析器资产若涉及 Python 打包由脚本内 docker/预编译产出）。
- 常用命令（M0 脚手架建立后生效）：

```bash
./gradlew :core:engine:test                 # 纯 JVM 金样/单测
./gradlew testDebugUnitTest                 # 全部 JVM 单测（含 Robolectric）
./gradlew :app:assembleDebug                # debug APK（含 arm64 调试原生；Linux CI 可加 x86_64）
./gradlew :app:assembleSideloadRelease     # 发布 APK（arm64）
./gradlew :app:connectedDebugAndroidTest    # 真机/模拟器仪器测试
bash tools/check_apk_16kb.sh app/build/outputs/apk/.../app-release.apk
bash tools/check_apk_size.sh <apk> 80        # MB 预算门禁
bash native/ffmpeg/build-all.sh arm64-v8a    # 原生重建（CI 缓存产物+sha256）
```

- CI 产物：`native/ffmpeg` 预编译包（按版本+脚本 hash 缓存；含 sha256 manifest）；APK、mapping、lint/detekt 报告、测试报告。

### 7.1 本机开发环境核对（2026-12-26，工作机实测）

> 结论：**当前 Android Studio 2026.1.2 + SDK 36 可直接开工**；有 4 件不该拖到 M0 中段的事：① 建议把 Studio 更新到当前 Stable Rabbit 3（非阻塞）；② 安装稳定版 NDK 替换 r30-beta2；③ 下载 arm64-v8a 系统镜像并建 AVD（16KB 页验证用 `google_apis_ps16k`）；④ 补 FFmpeg 交叉编译宿主工具（autoconf/automake/meson/ninja 或 Linux 容器）。

| 项 | 实测现状 | 结论 / 动作 |
|---|---|---|
| 主机 | Apple M4 Pro / 12 核 / 64 GB / macOS 27.0.1（arm64）；`/Volumes/2t` 余 ~397 GiB，系统卷余 ~55 GiB | 满足构建+模拟器；Gradle 缓存默认在系统卷（`~/.gradle`），紧张时设 `GRADLE_USER_HOME=/Volumes/2t/...` |
| Android Studio | `/Applications/Android Studio.app`：2026.1.2（Quail 2；build `AI-261.25134.95.2612.15822958`，JBR 21.0.10），2026-07-10 安装；`updates.xml` 上次检查 2026-07-20 | **可直接用**（AGP 上限 9.3）。当前 Stable 为 **Rabbit 3 Patch 1（2026.2.3.7，2026-12-17，build `AI-262.10968.63.2623.17261753`，JBR 25，支持 AGP 9.5.x）**；**建议更新**。注意 Quail 2 的 IDE 内更新到 JBR 25 版本有已知静默失败（issue #561685242）→ 失败则官网下 DMG 手动覆盖安装（保留 SDK/配置） |
| JDK | 无系统 JDK 注册（`/usr/libexec/java_home` 失败）；`JAVA_HOME` 与 PATH 的 `java` 均指向 Studio JBR 21.0.10 | Studio/Gradle 可用；脚本若用 `java_home` 需显式 `JAVA_HOME` 或装 Temurin 21；升 Studio 后 JBR=25（AGP/Gradle 均兼容） |
| Android SDK | 配置根 `~/Library/Android/sdk`；已接受 `android-sdk-license` + `android-sdk-preview-license`；已装 `platforms;android-36`、`platforms;android-36.1`、`sources;android-36.1`、`build-tools;34/35/36.0.0`、`platform-tools;37.0.0`、`emulator;36.6.11`（最新 37.3.10） | `compileSdk 36` + `buildToolsVersion "36.0.0"` 已齐备；可立即起 M0 脚手架；emulator 更新可选 |
| NDK | 仅 `ndk;30.0.15729638`，`source.properties` = **r30-beta2 / rc2** | **换稳定版**：`ndk;30.0.16248370`（r30 stable）或 `ndk;29.0.14206865`（r29 stable）/ AGP 9.5 默认 `28.2.13676358`；在 `build.gradle.kts` 固定 `ndkVersion`，发布 manifest 记录版本；`llvm-readelf -l` 校验 PT_LOAD 16KB 对齐 |
| 命令行工具 | SDK 内无 `cmdline-tools/`；Homebrew `sdkmanager` v20.0（`/opt/homebrew/bin/sdkmanager`，提示 SDK XML v4 超出其支持但仍可列出/安装） | 建议 `sdkmanager --sdk_root="$HOME/Library/Android/sdk" "cmdline-tools;latest"`（当前仓为 24.0）或 `brew upgrade android-commandlinetools` 消警告；脚本统一显式 `ANDROID_HOME`/`--sdk_root` |
| 模拟器/镜像 | `emulator` 已装但不在 PATH；**无任何系统镜像、无 AVD** | Apple Silicon 只能跑 **arm64-v8a** 镜像（x86_64 无加速）。装：`system-images;android-36;google_apis_ps16k;arm64-v8a`（16KB 页，S0-02 必用）+ `system-images;android-36;google_apis;arm64-v8a`（通用；API 33/35 及旧 API 按需）；`avdmanager create avd`；Gradle Managed Device 用同 ABI |
| 原生构建宿主工具 | 有 Xcode/CLT、make、cmake、pkg-config、python3、libtool；**缺 autoconf、automake、meson、ninja、docker** | FFmpeg 依赖交叉编译前 `brew install autoconf automake meson ninja`（或 Docker/OrbStack Linux 容器）；先跑 S0-01 最小组合 |
| Gradle | 无独立 `gradle`；`~/.gradle/wrapper/dists` 仅缓存 8.11.1 | 不用 8.11.1；新工程 wrapper 用 **Gradle ≥9.5.0**（Studio 2026.1.2 + AGP 9.3）/ **9.6.0**（升 Rabbit 3 + AGP 9.5.3）；首次构建联网拉取 |

建议安装命令（由开发者按需执行，非自动下载）：

```bash
SDK="$HOME/Library/Android/sdk"
sdkmanager --sdk_root="$SDK" \
  "cmdline-tools;latest" "ndk;30.0.16248370" \
  "system-images;android-36;google_apis_ps16k;arm64-v8a" \
  "system-images;android-36;google_apis;arm64-v8a"
sdkmanager --sdk_root="$SDK" --licenses
# 建 16KB 页/通用 AVD（示例；设备 id 以 avdmanager list device 实测为准）
avdmanager create avd -n retrovid-36-16k -k "system-images;android-36;google_apis_ps16k;arm64-v8a" -d pixel_7
avdmanager create avd -n retrovid-36     -k "system-images;android-36;google_apis;arm64-v8a"      -d pixel_7
brew install autoconf automake meson ninja
```

> 路径/版本为 2026-12-26 核对；Studio 更新只替换 `/Applications/Android Studio.app`，不动 `~/Library/Android/sdk`。升级 Studio 后按 `03 §3` 的对应 AGP/Gradle 版本锁 catalog；若继续用 2026.1.2，锁 AGP 9.3.x + Gradle 9.5.0。

## 8. APK 体积预算（v1.0 目标 ≤80 MB）

| 组成 | 预估（arm64，未压缩 APK 内） | 控体积手段 |
|---|---|---|
| ffmpeg + ffprobe（静态，含 x264/libass/fontconfig/harfbuzz/vorbis/zimg） | 14–22 MB | `--disable-everything` 之外的裁剪需谨慎；strip；`-Os`/LTO 评估（M0 实测）；不编不需要组件 |
| 内嵌 Python + yt-dlp（若方案 A） | 15–30 MB | 仅 arm64；剔除 Python 标准库无用模块/测试；zlib 压缩资产 |
| Compose/Material3/AndroidX/Lifecycle | 6–10 MB | R8 收缩/混淆；不用动态特性模块也能接受 |
| Ktor/OkHttp/Media3/ZXing/Room | 5–8 MB | R8；Media3 仅引 exoplayer+ui（不引全部扩展） |
| 资源/字体/预设/图标/三语 | 1–2 MB | 矢量图标；不内置 CJK 字体（用系统字体+fontconfig） |
| 合计（APK 压缩后约） | ~40–70 MB（压缩前分量上界相加 ~72 MB） | 超 80 MB 触发评审（先看解析器资产与 ffmpeg 裁剪）；基础包（不含 Python+yt-dlp）按分量约 26–42 MB |

另：`play` flavor 不含解析器 Python 时更小；不发布 split ABI（单 ABI 无必要）。

## 9. 许可证与合规清单

- 应用本体：Apache-2.0（本仓根 LICENSE 规则沿用；Android 项目独立后需复制 LICENSE 并按发布策略声明）。
- ffmpeg（GPL 构建，含 x264 GPL）：分发须附 NOTICE、许可证文本与对应源码获取方式（与桌面 `NOTICE` 同类）；本项目仓库公开源码 + 构建脚本即满足可复现获取。
- libass（ISC）、freetype（FTL/GPLv2）、fribidi（LGPLv2.1+）、harfbuzz（MIT）、fontconfig（MIT 类）、zimg（LGPLv2.1?/WTFPL 以实际版本为准）、libvorbis/libogg（BSD）、zlib、Ktor（Apache-2.0）、OkHttp（Apache-2.0）、Media3（Apache-2.0）、ZXing（Apache-2.0）、AndroidX（Apache-2.0）。
- 若采用方案 A：Python PSF License、yt-dlp Unlicense、youtubedl-android 的许可证（实际采用时核对）与 GPL 静态链接影响评估。
- 第三方库许可证清单在发布前由脚本生成并与桌面 `NOTICE` 对齐；不引入许可证不兼容的 extractor（如 GPLv3）而未经评审。
- 在线中继合规边界与桌面一致（只中转、不下载留存、不绕 DRM/登录/付费、TTL 不可调大）；法律文本不复制到代码库，只在 README/发布说明按桌面口径说明。

## 10. 与桌面工具/协议的版本对齐

| 项 | 桌面现役 | Android 要求 |
|---|---|---|
| 预设 TOML | `presets/*.toml`（7 个） | 原样拷贝（含注释/字段）；解析语义一致 |
| ffmpeg | 9.1 静态（x264/libass/zimg 等） | 同代、同滤镜/编码器选项；关键参数金样一致 |
| 更新检查 | `rv1` 签名、`notes_i18n`、`assets` sha256、semver 比较、`latest` 字符集消毒 | 逐字节同协议；`os=android&arch=arm64`；客户端消毒规则同等严格 |
| 公告 md→纯文本 | `extract_announcement.py::md_to_plain` | 同规则实现 + 夹具测试 |
| 3DS 页面 | `pages.rs` SSR HTML + 英文为主/英日双语提示约束（`hint3d` 英日、错误条英日；禁简体中文 UI 与 dingbat） | 同规范重写（结构/行为一致即可，不要求字节相同） |
| HLS 不变量 | `transcode.rs` 全套（§05/06 不变量清单） | 全部保留并由仪器/单测锁死 |
