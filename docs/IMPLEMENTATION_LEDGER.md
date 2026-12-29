| 2026-12-29 | 2D 检测落定 + 粘贴自动预填（本地开发版 1.1.0.1） | 根因：StereoVote.result() 对 MONO 返回 null，RemoteDetect/LocalStereoDetector 只在立体格式时写 detected3d，普通 2D 片永久停在「检测中」；新增 StereoVote.mono()/detectedFormat()（MONO 多数→FLAT_2D）；RemoteDetect 对像素三分/未决/过短/解析失败统一落定 FLAT_2D（像素证据 source=pixel，其余 source=auto）；QueueController 本地 probe 无结果也落定 FLAT_2D；HomeScreen 顶部粘贴按钮打开弹层先读剪贴板，含受支持 B站/YouTube 链接或短链自动预填，普通文本留空；UiRegressionTest 更新自动预填/短链/清空覆盖 | 全量 ktlintCheck/detekt/lint/test/:app:assembleSideloadRelease SUCCESSFUL（首次 lint FIR 工具崩溃，--no-daemon 重跑绿）；connectedSideloadDebugAndroidTest 13/13 PASSED；BV1b7UQzYEkW 实际 6 帧全 MONO → detectedFormat=FLAT_2D（临时探针已删）；APK 30,475,002 bytes sha256 c0765f8c… zipalign -P16/签名/aapt2 1.1.0.1/10031 通过 | 交付本地开发版 APK 给用户验收；未经确认不发版（AGENTS 新规则已落盘） |
| 2026-12-29 | 卡片箭头+分享链接弹层+交付即 commit 规则（本地开发版 1.1.0.2） | 卡片格式链 `->` 文本改 `Icons.AutoMirrored.Outlined.ArrowForward`（contentDescription 三语 `to/至/→`）；`AppContainer.pendingSharedUrl` + `handleSharedText`：MainActivity 收到 B站/YouTube `ACTION_SEND`/`ACTION_VIEW` 文本链接或短链 → 切回首页并打开粘贴弹层预填，与粘贴 URL 同解析/错误流程；规则改：未经确认不发版、每次交付必须本地 git commit（不 push/tag/发版）；本次同时提交 1.1.0.1 的 2D 检测落定与剪贴板粘贴预填 | 全量 ktlintCheck/detekt/lint/test/:app:assembleSideloadRelease SUCCESSFUL；connectedSideloadDebugAndroidTest 14/14 PASSED（新增分享链接弹层测试、粘贴自动预填更新、箭头图标语义几何断言）；APK 30,475,314 bytes sha256 caf31a88… zipalign -P16/签名/aapt2 1.1.0.2/10032 通过；本地 git commit 完成 | 交付本地开发版 APK 给用户验收；后续每版交付即 commit，发版须用户确认 |
# 开发台账（上下文压缩恢复锚点）

> **每开发一步立即更新本文件**：先改「当前快照」，再往「进展流水」追加一行；长操作前写计划、完成后写结果与证据。
> **恢复/新会话第一件事**：读本文件顶部快照 + `AGENTS.md` → 按「下一步」继续；细节不清先查 `docs/00`–`12` 与桌面源码（只读 `../`），不要靠记忆猜。
> 本文件是活文档，允许频繁覆盖顶部快照；「进展流水」只追加。

## 1. 当前快照（永远保持最新）

- **最后更新**：2026-12-29（正式版 1.2.0/10036 准备完成：汇总 1.1.0.1–1.1.0.5 的界面美化与测试问题修复（2D 检测落定、粘贴/分享预填、矢量格式箭头、stringers 风格 UI 整理、左滑抖动/重影修复）；本地全门禁+仪器+签名 APK 校验通过，待 push/tag 触发 Release/CI/Pages 与更新 API）
- **当前阶段**：1.2.0 正式发布准备完成（已获用户明确批准发布 1.2.0；待 push main + tag v1.2.0 触发 CI/Release/Pages 并核验更新 API）
- **最终交付物（正式版 1.2.0，发布准备完成）**：
  - 本地构建 sideload：`dist/RetroVid-1.2.0-android.apk`（30,477,250 bytes，sha256 `35c52b761bf465400d7f6b1d3b9cc9daffbeca2aa9820265d473670345b0ef03`）；aapt2 1.2.0/10036，zipalign -P16/签名通过；`release-notes/v1.2.0.md` 三语 marker；site/CITATION 已更新 1.2.0
  - 历史本地开发版 1.1.0.5：`dist/RetroVid-1.1.0.5-android.apk`（30,477,342 bytes，sha256 `b3f2b9b2…`）
  - 历史本地开发版 1.1.0.4：`dist/RetroVid-1.1.0.4-android.apk`（30,476,970 bytes，sha256 `0f6a3fc9…`）
  - 历史本地开发版 1.1.0.3：`dist/RetroVid-1.1.0.3-android.apk`（30,475,822 bytes，sha256 `ff2fdc96…`）
  - 历史本地开发版 1.1.0.2：`dist/RetroVid-1.1.0.2-android.apk`（sideload release，30,475,314 bytes，sha256 `caf31a8864b1846354cbd657ab0c0930477b5ed67fbab2dcb52dbfa3d691d6ad`）；aapt2 1.1.0.2/10032，zipalign -P16/签名通过；site/CITATION 保持对外正式版 1.1.0
  - 历史本地开发版 1.1.0.1：`dist/RetroVid-1.1.0.1-android.apk`（30,475,002 bytes，sha256 `c0765f8c9a53207bbdfaf47be14833f21276a9375c5598745ba7ec5e3a720687`）
  - GitHub Release `https://github.com/terry2010/retrovid-android/releases/tag/v1.1.0`（线上正式版）：`RetroVid-1.1.0-android.apk`（30,474,874 bytes，sha256 `9530bd669c5604d0156871de5d0bfb63498569aa6ccf13a55cf92bc16e9c457d`）、`RetroVid-1.1.0-play-android.apk`（sha256 `4a430981ec46a347dc32dc47d898ba60623cc196c3836803bf665fa7cf757c49`）；线上更新 API latest=1.1.0
  - 本地 sideload（1.1.0）：`dist/RetroVid-1.1.0-android.apk`（30,474,874 bytes，sha256 `8462072694c2e5622f7e93727b4be94217ddb824275179c75528c21e4c9ff2d1`）；`UPDATE_ENDPOINT=https://api-site.zhuikan.com/retrovid/android/v1/check`
  - 历史本地 1.0.1.3：`dist/RetroVid-1.0.1.3-android.apk`（30,474,814 bytes，sha256 `99d2108036fc28c03182ab37cd95034233d1ed9f7a0ceebbe3dc6e4f47aa23a8`）
  - 历史本地重设计 1.0.1.2：`dist/RetroVid-1.0.1.2-android.apk`（30,474,690 bytes，sha256 `42e513eb9e6e4b80a7f46f0f81409ed854ef6cc1f83935f814e5e13d9df4ae3c`）
  - 历史本地修复 1.0.1.1：`dist/RetroVid-1.0.1.1-android.apk`（30,466,778 bytes，sha256 `645baec896a75fbe871528055fe8f6e5e424503b4447591f848ed38e43ed9be6`，已提交推送 2b48053）
  - 已发布 v1.0.1：`https://github.com/terry2010/retrovid-android/releases/tag/v1.0.1`（sideload 30,476,150 bytes sha256 `c49acbc94a77e3c6480bfc7320dee361060d28698929ef2d816e842ffb0f8f52`；play 30,473,594 bytes sha256 `3d97ee54eff66af7f2037aeb308878bc666042ff04b6d6d70d94fc34e365efc9`）；本地 1.0.1 sideload `dist/RetroVid-1.0.1-android.apk`（sha256 `31ac5365…`）保留历史核对
  - GitHub Release `https://github.com/terry2010/retrovid-android/releases/tag/v1.0.1`（run 52285139232 success 8m59s）：`RetroVid-1.0.1-android.apk`（30,476,150 bytes，sha256 `c49acbc94a77e3c6480bfc7320dee361060d28698929ef2d816e842ffb0f8f52`）、`RetroVid-1.0.1-play-android.apk`（30,473,594 bytes，sha256 `3d97ee54eff66af7f2037aeb308878bc666042ff04b6d6d70d94fc34e365efc9`）、`SHA256SUMS.txt`；下载资产校验 `shasum -a 256 -c` 通过、sideload zipalign -P16/apksigner 证书 `f989f7da…`、aapt2 1.0.1/10026 通过；CI run 52285134683 success、Pages run 52285134617 success，线上站点 `softwareVersion="1.0.1"`
  - 历史本地交付（保留核对）：1.0.0.25 `30,476,182 bytes` sha256 `6c19a4aa…`；1.0.0.24 `30,461,266 bytes` sha256 `8092e368…`（本地无 play APK）
  - 用户裁决（2026-12-28）：本地测试/交付只编译 sideloadRelease，不编译 play flavor（play 版仅由发布 CI 构建）；本次用户明确要求发布 1.0.1（语义版本跃迁，versionCode 仍 +1=10026；下次本地递增按 1.0.1 → 1.0.1.1 或后续裁决）。
  - **用户裁决（2026-12-29，硬性，同日修订）**：在用户明确要求发版之前禁止正式发版（不打 tag/推 tag、不触发 GitHub Release、不更新 site/CITATION 对外版本、不 push 发版提交）；日常只在本地编译末段 +0.0.0.1 的开发版 `sideloadRelease` APK 供验收，且**每次交付必须同步 git commit 本次改动**（本地提交，不 push/tag/发版）。发版时必须先呈报拟发版本号与发布内容（三语公告/变更摘要/门禁与 APK 校验/拟执行动作），用户明确确认后才可正式发版。
  - 版本递增规则（2026-12-27 用户裁决）：每次编译交付 APK `versionName` 加 `0.0.0.1`，`versionCode` 同步 +1；旧版本 APK 保留作历史核对；GitHub Release 历史为 `v1.0.0.23`。
  - 包名 `com.terry2010.retrovid`，当前版本 versionName 1.2.0 / versionCode 10036（上一线上正式版 1.1.0 / 10030），minSdk 26 / target 36 / compile 36，仅 `arm64-v8a`
  - 签名证书 SHA-256 `f989f7da0f238e3b4fe4619b08859c498e8d5946216f8c1f85d14837ad88ee89`（dev keystore，不入库）
  - APK 门禁：本地 1.1.0 sideload `zipalign -c -P 16 -v 4` 通过；签名/`aapt2` 1.1.0/10030 校验通过；ffmpeg/ffprobe PT_LOAD align 0x10000/0x4000；native NEEDED 无 openssl；三语资源/7 内置预设已打入
- **2026-12-28 1.0.0.25 修复（粘贴弹窗 + 卡片选项 + YouTube 误报地区/年龄）**：
  - **粘贴弹窗**：点「粘贴」仅当剪贴板含受支持 YouTube/Bilibili 视频链接（`RemoteUrls.extractSupportedVideoUrl`：`extractFirstUrl` + 站点/视频 id 校验，普通文本忽略）；打开/关闭弹窗重置输入框（关闭再开不回填旧链接）；输入框 trailing 一键「清空」图标按钮（contentDescription `Clear`）；底部 `confirmButton` 行同一行放「粘贴（左下）… 取消 / 添加（右侧）」，移除 `text` 内旧粘贴行；解析中禁用控件；写 UI 仪器回归测试验证行坐标顺序/过滤/清空/重开为空。
  - **视频卡片**：格式链改为 `FlowRow` 可点击 `OptionChip`（通用组件在 `Common.kt`，点开出底部 `ModalBottomSheet` 单选）：原片格式 chip（自动识别+全部手动输入格式）、目标格式 chip（跟随预设+当前预设允许输出格式）；右侧新增「音频：{}」「字幕：{}」chips（探测音轨/默认自动；无/内嵌/平台/已有外挂；选平台字幕触发 `fetchPlatformSubtitles`）；右下角新增「测试转换…」按钮（打开 TestConversion，运行中/本地输入不存在时禁用；`MainUi` 透传 `onOpenTest`）。三语新增 `clear_input`、`card_audio`、`card_subtitle`、`card_audio_auto`、`card_none`、`sub_platform_short`。
  - **YouTube `hjWq65eqlFg` 误报「受地区或年龄限制」根因/修复**：宿主实测 `ANDROID_VR` 返回 200 `LOGIN_REQUIRED` / `Sign in to confirm you're not a bot`（并非真正地区/年龄限制，yt-dlp 可匿名 53 formats），旧分类把所有 `LOGIN_REQUIRED` 一律映射 `REGION_OR_AGE`。改 `VISIONOS` InnerTube 客户端（clientVersion 1.02 / visionOS / Safari UA / X-Youtube-Client-Name 101 + Version 1.02 + Origin），`LOGIN_REQUIRED` 时 POST `/youtubei/v1/visitor_id` 取 `visitorData`（1h 内存缓存）并在 context + `X-Goog-Visitor-Id` 重试一次；仍要求验证报新 `RemoteErrorKind.VERIFICATION_REQUIRED` + 三语 `error_verification_required`（LAN 3DS 错误映射同步补分支）；只有 reason 含 country/region/age/inappropriate/member 才报 `REGION_OR_AGE`。live 测试（本地代理 127.0.0.1:7890）解析该视频成功：title `Avatar 3 Fire and Ash 2025 Trailer 1 4K AC3 5.1 in 3D SBS`、fps=24、height=358、分离音频，经桥 Range 首窗 1024B Ok；B 站 `b23.tv/uVWAubx` 仍 1920×1080/30fps 正常。
  - **验证**：`./gradlew ktlintCheck detekt lint test :app:assembleSideloadRelease` BUILD SUCCESSFUL；`connectedSideloadDebugAndroidTest` 13/13 PASSED（新增 2 项：粘贴弹窗过滤/清空/重开为空/按钮同行；卡片格式+音频+字幕选择器与测试转换入口）；临时 live 测试已删；APK `dist/RetroVid-1.0.0.25-android.apk` 30,476,182 bytes sha256 `6c19a4aa206f062da1ae570d1538a9082914e7245dd6fd4bea9ceea800f1943b`；文档/发布说明/站点版本同步 1.0.0.25。
- **2026-12-28 1.0.0.24 修复（B 站 3DS 串流画质 + YouTube VPN 网络失败）**：
  - **B 站选型**：`KotlinResolver` 优先 DASH `qn=80&fnval=4048&fnver=0&fourk=1&platform=pc&high_quality=1&try_look=1`，匿名拿到 1080P AVC id=80 + 分离音频（不再先拿 720P HTML5 durl / 不再 `id<=32`）；DASH 失败依次回退 durl qn64 → qn32 → DASH fnval16；解析 `frameRate` 与真实 width/height；B 站 API+CDN headers 改桌面 Chrome UA（实测 Android Chrome UA CDN 403、桌面 UA 206；经桥 Range 取首窗 1024 字节成功）。`SessionManager` 远程 `srcFps` 缺省回退 `inputProbe.fps`，保证 `-r 24` 生效。
  - **3DS 串流档**：`DeviceProfile` 新增 `preset` 字段；N3DS `veryfast` + CRF19（原 `superfast` + CRF23），其余设备保持 `superfast`；`profile.key()` 含 preset；`STREAM_CACHE_VERSION` a1→a2、ephemeral key 同步。
  - **YouTube**：旧 InnerTube `ANDROID` 客户端返回 HTTP 400 `Precondition check failed`（映射成「网络失败」，并非 Clash VPN 路由故障）；改 `ANDROID_VR` 客户端（1.60.29/Android 12L）用于 player/search/browse/subtitle，搜索兼容 `compactVideoRenderer` + `lengthText` runs 对象。真机宿主实测（本地代理 127.0.0.1:7890）：resolve/search 成功，googlevideo 直链经桥 Range 取流 Ok。
  - **3DS 页面 CSS 结论**：Nintendo 官方说明 + 桌面 43e0eda 回退证实播放由系统原生上屏播放器接管，元素盒宽度不是播放清晰度根因；保持 `width:100%` 不改，避免重蹈 800px 布局崩坏。
  - **验证**：`./gradlew ktlintCheck detekt lint test :app:assembleSideloadRelease :app:assemblePlayRelease` BUILD SUCCESSFUL；`connectedSideloadDebugAndroidTest` 11/11 PASSED；live probe B 站 resolve=1920×1080/30fps/audio + 桥 1024B Ok，YouTube resolve 480p/audio + 桥 1024B Ok + search=2；临时 live 测试文件已删。APK zipalign -P16/apksigner/`aapt2` 1.0.0.24/10024 通过。
- **2026-12-28 README GEO/AEO 修复与 PC/Android 互链（docs-only，版本保持不变）**：
  - **Android README（en/zh-CN/ja）**：修正 3DS 播放路径事实（删除“3DS Camera / Home Menu player”，改为 homebrew 播放器 topos / Video player for 3DS）；明确老 3DS/PSP 需要 homebrew 播放器/Tilefinch；新增“RetroVid Android vs RetroVid Desktop”对比表、顶部 Desktop 推荐与绝对链接、核心事实速答；FAQ 改为可抓取 `###` 问答并新增“两者关系/怎么选”问题；修复 `core/update` 重复文案。
  - **Desktop README（en/zh-CN/ja）**：H1/正文明确“RetroVid Desktop”实体；新增 Android 徽章、顶部互推、Desktop vs Android 对比表、速览事实、Android FAQ 与 Related project；弱化“唯一途径/唯一方法”为“少数实用方式之一/可靠方式”；`../../releases` 等相对链接改绝对 URL。
  - **llms/站点/FAQ**：两端 `llms.txt` 增加家族关系与选择建议；Android `FAQ.md` 增加与 Desktop 对比、修复 root/homebrew 回答；Android 站点 en/zh/ja 增加 Desktop 顶部推荐、对比表、FAQ 及 JSON-LD `sameAs`/中文日文 FAQPage；根 `llms.txt` 与 `site/llms.txt` 同步；GitHub 两仓 description/topics 更新（Desktop description 加 Android 链接与 `android` topic；Android description 加 Desktop 链接）。
  - **验证**：JSON-LD 解析通过；仅 docs/site 改动，无生产代码/APK 版本变化（仍 1.0.0.23）；推送后 Actions 验证见流水。

- **2026-12-28 开源发布准备（Apache-2.0 + GitHub CI/Release/Pages，1.0.0.23）**：
  - **许可与品牌**：新增根 `LICENSE`（Apache License 2.0）、`NOTICE`、`THIRD_PARTY_NOTICES.md`（FFmpeg 9.1 + x264 GPL 等原生组件及对应源码归档说明）、`native/ffmpeg/SOURCES.sha256`/`README.md`；About 三语许可文案与 GitHub 链接更新为 Apache-2.0 + `terry2010/retrovid-android`；docs 中 BSL 描述统一更新；版本升至 `1.0.0.23`/`10023`（下次 `1.0.0.24`/`10024`）。
  - **SEO/GEO/AEO**：三语 README（en/zh-CN/ja）、`FAQ.md`、`llms.txt`、`CITATION.cff`、`CONTRIBUTING.md`、`SECURITY.md`；`site/` 三语静态落地页（meta/OG/canonical/hreflang、SoftwareApplication + FAQPage JSON-LD）、`robots.txt`、`sitemap.xml`、`site/llms.txt`、`assets/`；GitHub Pages 工作流部署（`https://terry2010.github.io/retrovid-android/`）。
  - **CI/CD**：`.github/workflows/android-ci.yml`（ubuntu：JDK17 + Android 36/build-tools 36.0.0，`test detekt ktlintCheck lint :app:assembleSideloadDebug`）；`.github/workflows/release.yml`（tag `v*`：secrets 解码 keystore，测试/静态检查，构建签名 sideload + play release，zipalign `-P16`/apksigner 校验，生成 `SHA256SUMS.txt` 并 `gh release create`）；`.github/workflows/pages.yml`（Pages 站点部署）；`release-notes/v1.0.0.23.md` 三语发布说明。
  - **本机验证**：`./gradlew test detekt ktlintCheck lint :app:assembleSideloadRelease :app:assemblePlayRelease` BUILD SUCCESSFUL；本地 sideload APK 30,460,686 bytes，sha256 `e58f2720f0c7ed3e8bd123e4f01604818d2736f1c4d3a0abd6b300b886a123ba`；zipalign `-P16` OK；apksigner 证书 SHA-256 `f989f7da0f238e3b4fe4619b08859c498e8d5946216f8c1f85d14837ad88ee89`；aapt2 versionName 1.0.0.23/versionCode 10023。
  - **仓库与发布（实测）**：GitHub 仓库 `https://github.com/terry2010/retrovid-android`（public，Apache-2.0，20 topics）；GitHub Pages `https://terry2010.github.io/retrovid-android/` 已部署（en/zh/ja、robots、sitemap、llms.txt 均 200）；Android CI run `52229983768` 成功（7m18s）；tag `v1.0.0.23` Release run `52231001310` 成功（5m2s），发布资产 `RetroVid-1.0.0.23-android.apk`（30,460,758 bytes，sha256 `5d28826cd0060097e9ea61b85907a2cb893205ee8953b7f9f37dd3c7cb669109`）、`RetroVid-1.0.0.23-play-android.apk`（30,458,458 bytes，sha256 `e465183230db20741fa69164b44b2710a34a4afe5112096313c5a1c6a723d492`）、`SHA256SUMS.txt`；下载 CI 资产验证 `shasum -c`、zipalign `-P16`、apksigner（证书 SHA-256 `f989f7da…`）、aapt2 versionName 1.0.0.23/versionCode 10023 全通过。

- **2026-12-28 核心覆盖率提升至 ≥90%（test-only，无生产代码变更）**：
  - **口径**：JaCoCo 0.8.12 离线插桩（Robolectric 沙箱需离线插桩）+ debug/sideloadDebug 单元测试；`core:*` 行覆盖由 **75.03%（5996/7991）→ 91.67%（7325/7991）**，指令 84.63%（57300/67707），分支 67.83%（4370/6443）。
  - **分模块行覆盖**：model 87.07→**98.86%**、engine 90.25→**90.89%**、data 75.00→**90.78%**、platform 53.21→**90.50%**、relay 35.87→**94.72%**、server 80.63→**90.08%**、update 91.88%（保持）。全部 7 个核心模块均 ≥90%。
  - **新增/扩展测试**：relay `KotlinResolverTest` 14 项（本地 MockWebServer 拦截 OkHttp，B 站/YouTube resolve/search/related/expandMulti/fetchSubtitles/VTT→SRT 全流程与错误矩阵）；data `SubtitlePipelineTest` 7 项、`DataSupportTest` 6 项（JobEntity/AppLog/PresetRegistry/LocalStereoDetector/Settings/DirectoryPublisher）、`QueueControllerTest` 启动清理/清理完成/边界扩展；platform `PlatformProcessAndMiscTest`（RealManagedProcess/ChildPidRegistry/captureBytes/run 超时与异常分支/ffmpeg env/hotspot/power API28）、`MediaStoreModernTest`（Fake ContentProvider 驱动 modern publish/exists/去重/MediaStore 改名重试/覆盖/失败；API28 rename 失败）、`ApkInstallerTest`（SDK34/27 验证/权限/安装会话/回执回调/FileProvider fallback/异常注册）；server `LanServerIntegrationTest` 诊断资产生成/服务/路径穿越/不可用/禁用、路由错误分支、relay 416/502 映射 + `SessionManagerTest` cleanupStartup/snapshots/consumer/gates；model `ModelCoverageTest` 4 项（RemoteUrls/SubtitleSource/Job 解析/Stereo 全矩阵/接口默认值），`core/model/build.gradle.kts` 仅新增 testImplementation coroutines-core。
  - **验证**：`./gradlew ktlintFormat`、`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（JVM/Robolectric 279 次执行 0 失败）；`./gradlew connectedSideloadDebugAndroidTest` 11/11 PASSED（`DeviceE2ETest` 6 + `UiRegressionTest` 5）。无生产代码改动，未重建 APK（最新交付仍为 1.0.0.22）；`docs/10-testing.md` 同步实测基线。

- **2026-12-28 补全回归测试（test-only，无生产代码变更）**：
  - **JVM/Robolectric**：`AppLogicTest` 扩展格式链/详情文案/来源标签/`outputTargetLabel`/`detectSourceLabel`/`resolvedOutput3d` 全矩阵；新增 `StreamLifecycleTest`（4 项：companion start foreground intent / stopService intent；服务恒 `START_NOT_STICKY`、null intent stopSelf；`onTaskRemoved` 停服并清 `lan_server`；`stopServerInternal` 清标志与运行状态）；`QueueControllerTest` 新增 2 项端到端转换回归（2D 源在 3DS SBS 预设下走平 resize、无 split/hstack、无 `stereo_mode` 元数据；立体源仍 split/hstack + `stereo_mode=left_right`）。
  - **仪器 Compose UI**：新增 `UiRegressionTest`（5 项，Android 16 arm64 模拟器真实 Activity + Compose 测试规则）：首页卡片格式链/Convert/失败提示与无旧元素、点空白/他卡收起左滑、长按按住显示/松手恢复、详情原视频格式手动覆盖与输出联动/去重/来源按钮、串流页紧凑状态卡/一列多行地址/结构化使用说明/复制地址与 Stop；测试前自动授予通知权限、抑制真实更新弹窗干扰。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（JVM/Robolectric 195 次执行 0 失败：engine 60/server 20/data 14×2/relay 10/update 9/platform 8×2/app 13×4）；`./gradlew connectedSideloadDebugAndroidTest` 11/11 PASSED（`DeviceE2ETest` 6 + `UiRegressionTest` 5）。`ktlintFormat`/gate 通过；仅新增/修改测试文件与 docs，无生产代码变更，未重建 APK（最新交付仍为 1.0.0.22）。

- **2026-12-28 首页副标题精简 + 详情去输出预设 + 来源按钮（用户 3 项，1.0.0.22）**：
  - **首页卡片**：删除标题下方 `预设名 · 大小` 副标题行（如 `3DS (SBS 3D) · 0 B`），标题下直接显示格式链与标签。
  - **详情页**：移除 `Output preset / 输出预设` 下拉选择项（保留当前预设详情卡、管理预设入口与联动输出格式区）。
  - **远程来源动作**：详情页底部按 `remoteSite` 显示「打开 YouTube」/「打开 Bilibili」（未知来源「打开视频页面」）与新增「复制网址」按钮（复制 `remotePageUrl` + toast）；移除输入卡内重复的「复制页面链接」按钮。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（171 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.22 实测：首页卡片无 `3DS (SBS 3D) · 0 B` 副标题行；Gee 详情无「输出预设」下拉；底部显示「打开 Bilibili」与「复制网址」；APK zipalign -P16/签名通过。
  - **交付**：`dist/RetroVid-1.0.0.22-android.apk`（30,460,650 bytes，sha256 `a2e850aecac5a8ac895fb6543519132859a20a636140a2cf99cce0d882577abe`），play flavor 30,458,394 bytes；`docs/01/08` 同步。

- **2026-12-28 详情设置页 3D 逻辑重构（用户要求，1.0.0.21）**：
  - **原视频格式手动覆盖**：输入卡 3D 行改为「自动识别：3D SBS（像素检测）/ 手动指定：3D HSBS / 自动识别：检测中…」（来源本地化）；在输入与输出之间新增独立「原视频格式」卡片：说明手动优先、下拉 `自动识别（当前：…）+ 全部手动格式`、按钮「重新自动识别」。新增 `AppContainer.redetectInput`：重置 input3d=auto/detected3d=null 后本地 reDetect、远程 `RemoteDetect.forceRefresh`（修复旧版 remote 点击重测无效）。
  - **输出格式联动去重**：新增 model `allowedOutput3dFormats(presetRequiresSbs, presetId)`：2D 预设→仅 Mono2D；3DS SBS 系列→仅 [SBS, Mono2D]；3d-convert→全部 14 个具体格式（排除重复 Auto）；输出区显示「当前输出格式：… + 跟随输出预设/手动指定」，下拉 selectedKey=有效输出，无 Auto/显式重复项；提供「恢复预设默认」；更换预设自动 output3d=auto，旧不兼容显式输出经 LaunchedEffect 归一 auto；2D 输入固定显示 3DS 2D/不显示下拉并说明不强制转 3D；2D 预设+立体源固定 2D 并提示可改用 3D Converter；移除详情页重复 Retry 按钮（主「完整转换」仍可重跑失败任务）。
  - **测试/验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（171 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.21 实测：Gee 详情卡显示「自动识别：3D SBS（像素检测）」+ 原视频格式说明与下拉/重新自动识别；输出区「当前输出格式：3DS SBS / 跟随输出预设」，输出下拉仅「3DS SBS」「3DS 2D」；选 3DS 2D 后摘要/手动指定/恢复预设默认/2D 提示联动；输入下拉列出自动+手动格式，选 3D HSBS 后输入卡变「手动指定：3D HSBS」，点重新自动识别恢复「自动识别：3D SBS（像素检测）」；本地 2D 任务输出区固定「当前输出格式：3DS 2D」+「原视频为 2D，将保持 2D 输出，不会强制转换为 3D」且无下拉。
  - **交付**：`dist/RetroVid-1.0.0.21-android.apk`（30,460,578 bytes，sha256 `682e5b42bbedb3b21007206f6f667a9561399d9d4b2cb60cf7aa18cf0f5f4b65`），play flavor 30,458,082 bytes；`docs/01/08` 同步。

- **2026-12-28 卡片按钮文案改「转换」并去掉重试（用户要求，1.0.0.20）**：
  - **文案**：`I18n` `start` 三语从 Start/开始/開始 改为 Convert/转换/変換；卡片 Play 图标按钮在 Queued/Failed/Cancelled 统一显示「转换」。
  - **去掉重试按钮**：移除卡片底部 FAILED/CANCELLED 的 Retry 行；Failed/Cancelled 卡改为在卡片最右侧显示「转换」按钮（复用 `startJob` 重新开始）；失败原因红字保留（errorMessage 为空回退「失败」），取消状态保留「已取消」提示；组件/详情页其他 retry 文案不变。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（170 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.20 实测：Gee/Rick 卡按钮显示「转换」；将本地 2D 任务置 FAILED 后卡片显示红色失败提示「输入文件不存在，转换失败」且右上角为「转换」按钮、页面无「重试」；APK zipalign -P16/签名通过。
  - **交付**：`dist/RetroVid-1.0.0.20-android.apk`（30,455,610 bytes，sha256 `0c15dede4b2698009df07568c41db4e213ee8a8232d31d9ce5865be47b987da6`），play flavor 30,452,738 bytes；`docs/01`、`docs/08` 同步。

- **2026-12-27 卡片格式链 + 2D 不转 3D + 串流地址竖排（用户要求，1.0.0.19）**：
  - **卡片格式链**：删除「输入格式：/输出格式：」文案与旧自动识别 tag；卡片改为单行 `输入 -> 输出`（三语 `card_format_chain`、`auto_input_wrap`、`fmt_*`/`outfmt_*`）：自动输入显示 `自动（2D）` / `自动（3D SBS）` / `自动（3D HSBS）`（检测中 `自动（检测中…）`），手工输入显示 `3D SBS`/`3D HSBS`/`2D`；输出按预设名前缀 + 解析格式显示 `3DS 2D` / `3DS SBS` 等；详情页自动输入选项同步用详细标签。
  - **2D 不强行转 3D**：修复 `resolveOutput3d`/`Job.resolvedOutput3d`：有效输入为 flat/AUTO 时输出恒 `Mono2D`（不随 `requires_sbs` 强行 SBS）；`QueueController` 完整/测试转换与 `AppContainer.buildLibrary` 全部走该解析；`CommandBuilder` 对 flat 输入强制忽略 3D 输出（不写 `stereo_mode`/不 stack）；`JobDetailScreen` 仅立体输入显示输出 3D 格式选择；新增 `flat2dInputIsNeverForcedInto3dOutput`、`CommandBuilderTest` 断言 flat 输入无 3D 元数据、`AppLogicTest` 断言格式链与解析。
  - **串流二维码地址竖排**：`StreamScreen` 的「二维码地址」多地址 FilterChip 从横向滚动行改为单列多行（每行全宽 FilterChip）；保留单地址不显示、切换唯一 QR。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（170 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.19 实测：Gee 卡片显示 `自动（3D SBS） -> 3DS SBS`；本地 2D 卡片显示 `自动（2D） -> 3DS 2D`，点击开始转换产出 `local2d.mkv` ffprobe=800x240 h264 SAR 1:1 且无 stereo_mode/side_data（未强行 3D）；串流页两个地址 chips 单列多行（y=884/1021，同 x=74）；APK zipalign -P16/签名通过。
  - **交付**：`dist/RetroVid-1.0.0.19-android.apk`（30,455,822 bytes，sha256 `d1e01c1e24f8cf3f380546d80ee5453883f0cddcfa35c3201a63d767c448fb69`），play flavor 30,453,290 bytes；`docs/01/08/09` 同步。

- **2026-12-27 串流页生命周期与重排（用户 4 项要求，1.0.0.18）**：
  - **退出 App 停止串流**：移除 `MainUi` 的 `lan_server` 自动恢复启动块；`StreamServerService` 改为 `START_NOT_STICKY`，null intent 直接 `stopSelf`；`MainActivity.onDestroy` 在 `isFinishing` 时 `StreamServerService.stop(this)`（改用 `stopService`）；`StreamServerService.onTaskRemoved` 停止服务器/释放锁/取消通知/`stopSelf`；`stopServerInternal()` 总是清 `lan_server=false`；`BackHandler` 在首页根节点调用 Activity `finish()`，确保 Back 退出也触发停止；后台 Home/锁屏仍由 FGS 继续（仅退出任务停止）。
  - **服务器状态卡精简**：改为紧凑卡片：状态点 + 运行中/已停止 + 右侧启动/停止按钮同一行；运行时下方仅一行主地址 + 复制图标按钮；去掉卡片内空地址分组/多行按钮。
  - **地址切换提示移除**：删除「点击上方地址可切换二维码」文案；仅多地址时在 QR 上方显示紧凑「二维码地址」横向滚动 FilterChip 行（`类型 · IP (接口名)`），选中切换唯一全宽 QR；单地址不显示选择器。
  - **使用说明重排**：删除长段落 + 独立「让掌机连上」卡片的混排；改为单张结构化卡片：① 连接同一网络（说明 + `打开系统个人热点设置` 按钮 + 可选 VPN 警告）→ 分隔线 → ② 扫码或输入地址 → 分隔线 → 支持的掌机（3DS / PS Vita / PSP 分条）；三语新增 `stream_step1_title/desc`、`stream_step2_title/desc`、`stream_clients_title`、`stream_client_3ds/vita/psp`、`stream_qr_address`。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（169 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.18 实测：启动服务器 `/healthz` 200 → Stream 返回首页再按 Back 退出 → `/healthz` 拒绝（000）、服务记录消失 → 重新进入 App 串流页显示「已停止」且 `/healthz` 仍拒绝；运行中界面紧凑：状态行按钮 + 单行地址复制、无切换提示、紧凑二维码地址 chips、结构化使用说明卡片；APK zipalign -P16/签名通过。
  - **交付**：`dist/RetroVid-1.0.0.18-android.apk`（30,455,518 bytes，sha256 `2b093d9eb9cfa10e99d6acdad1b8199e1c16df3374eab4baa48010d81bbca37a`），play flavor 30,452,726 bytes；`docs/00/01/02/04/06/08/09` 同步退出即停与串流页新布局。

- **2026-12-27 卡片格式显示 + 左滑状态恢复（用户 3 项要求，1.0.0.17）**：
  - **输入/输出格式**：卡片新增一行 `输入格式：{}` / `输出格式：{}`（三语 `card_input_format` / `card_output_format`）；输入取有效输入格式（待检测时显示「自动」，检测后显示技术格式如 SBS 3D/2D/HSBS 3D），输出取 `job.resolvedOutput3d(preset.requiresSbs)` 的解析结果；新增 `I18n.output3dLabel`（SBS 3D/HSBS 3D/OU 3D/HOU 3D/2D（单眼）等）与 `output_mono2d` 三语；单测覆盖标签与格式化。
  - **左滑单张展开/点击恢复**：`HomeScreen` 提升 `revealedJobIdState` 单一展开状态；卡片展开时其他卡片经 `LaunchedEffect(revealedJobId)` 收起；点击其他卡片/已展开卡片会先收起并消费该次点击（不误进详情）；根 Column 非消费式手势检测空白点击，点击空白恢复关闭；动作按钮点击也清空全局状态。
  - **长按按住滑动/松手恢复**：JobCard 手势重写为 `awaitEachGesture` 状态机（tap / 水平左滑 / 长按按住）：长按超时后在按住期间左滑露出设置/删除；手指 UP/取消立即回弹归零并清空展开状态（不再延时 1.2s/不再松手后停留）；正常左滑仍按 35% 阈值吸附展开；竖向滑动让位列表滚动；子按钮消费事件不误触发卡片手势。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（169 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.17 实测：两张卡片均显示「输入格式：SBS 3D / 输出格式：SBS 3D」（第二张待检测时显示「输入格式：自动」）；左滑展开后点空白恢复、点另一张卡片先收起且不跳详情；长按 DOWN 保持时露出设置/删除、UP 后立即恢复；设置动作进详情、删除动作弹确认；APK zipalign -P16/签名通过。
  - **交付**：`dist/RetroVid-1.0.0.17-android.apk`（30,454,266 bytes，sha256 `7454fdc57c05a7f2e92180b55665ca19c8ddd906ef47afa6dd4cc109adf487c8`），play flavor 30,451,366 bytes；`docs/01`、`docs/08`、`docs/10` 同步。

- **2026-12-27 首页卡片左滑/长按引导与顶栏精简（用户 6 项要求，1.0.0.16）**：
  - **移除首页底部操作栏**：删除最下方「开始转换」按钮与清除已完成/删除图标按钮；任务从卡片开始/重试按钮启动。
  - **卡片左滑操作**：`HomeScreen::JobCard` 外层 Box 右侧背景提供「设置」「删除」两个按钮；水平左滑卡片露出（`detectHorizontalDragGestures` + 弹性吸附，阈值 35%，左滑 ≥168dp 全开），点击设置打开 JobDetail，点击删除弹确认后移除；卡片内所有旧删除图标按钮移除；整卡点击打开详情（卡片已展开时先收起）。**长按引导**：`combinedClickable` 长按触发卡片向左滑出展示设置/删除约 1.2s 后自动回弹（用户可随时点击/拖拽）。
  - **卡片开始按钮布局**：Queued 卡片去掉「队列中」状态文案；「开始」按钮移到卡片顶部行最右侧（非独立行）；Running/Done/Failed/Cancelled 保留状态文字与底部操作（取消 / 打开+分享 / 重试），均无删除按钮。
  - **顶栏**：移除右上角三点菜单及输出位置弹窗；品牌右侧放置紧凑 `DropdownSelect`，标签三语改为「默认输出 / Default output / 既定の出力」，点击底部单选面板切换默认预设并持久化；首页原独立默认预设行删除。
  - **3D 检测标签**：`I18n.detected3dLabel` 明确格式（2D/SBS 3D（反序）/HSBS 3D/OU 3D/HOU 3D/红青/红蓝/红绿/交错），`auto_to` 改为「自动识别（{}）」/「Auto-detected ({})」/「自動検出（{}）」；卡片显示如「自动识别（SBS 3D）」「自动识别（2D）」；新增单测断言。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（169 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.16 实测：首页无底栏/三点菜单，顶栏右上「默认输出」底部抽屉正常；导入真实 B 站条目卡片显示右侧「开始」+「自动识别（SBS 3D）」，无「队列中」文案/删除图标；左滑露出右侧「设置」「删除」；长按卡片左滑展示后自动回弹；点删除弹出确认框；APK zipalign -P16、签名 `f989f7d…` 校验通过。
  - **交付**：`dist/RetroVid-1.0.0.16-android.apk`（30,455,966 bytes，sha256 `09d6ba17914b138d347e5544e613ed96c3e7eb76c8ab1592bcaa9e0dd870d860`），play flavor 30,453,186 bytes；`docs/01`、`docs/08`、`docs/10` 同步卡片/顶栏/检测标签规则。

- **2026-12-27 首页与下拉框手机化（用户 4 项要求，1.0.0.15）**：
  - **下拉框手机逻辑**：`Common.kt::DropdownSelect` 从锚定 `ExposedDropdownMenuBox` 改为 Material3 底部 `ModalBottomSheet` 单选列表（`RadioButton` + 行点击，最高 420dp 可滚动，skipPartiallyExpanded），覆盖首页默认预设、设置语言/主题/默认预设、详情页各下拉、代理三态；不再使用桌面式输入框锚定下拉。
  - **首页精简**：移除顶部 URL 输入框/Proxy 按钮/Add 按钮整卡，以及列表上方「视频队列」标题；首页仅保留默认预设下拉、操作按钮与任务列表。
  - **粘贴视频网址弹窗**：任务非空时操作行与空态均固定「粘贴视频网址」按钮在左、「添加视频」按钮在右；点粘贴网址弹出 `AlertDialog`：输入框 + 显式「粘贴」按钮（读剪贴板并提取 URL） + 「添加」按钮（解析中转圈禁重复提交） + 取消；失败保留输入并红字显示错误；成功后清空并关闭；`AppContainer.clearUrlError()`。
  - **代理入口**：首页 Proxy 按钮移除后保留 Settings → Online video → Proxy 按钮（面版 Save/Cancel 校验）；更新三语 `paste_video_url` 与 `settings_proxy_hint`。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（169 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.15 安装启动：首页无 URL 输入框/队列标题，空态按钮左「Paste video URL」右「Add videos」；点默认预设弹底部抽屉显示 7 个 RadioButton 选项；点粘贴网址弹窗含标题/输入框/Paste/Add/Cancel；versionName 1.0.0.15/versionCode 10015；APK zipalign -P16、签名 `f989f7d…` 校验通过。
  - **交付**：`dist/RetroVid-1.0.0.15-android.apk`（30,453,938 bytes，sha256 `fdfab90d5dd9cdceda68e4aeec983eabc2a289941ba38d4ba0a6516b02613ce0`），play flavor 30,451,086 bytes；`docs/01`、`docs/07`、`docs/08`、`docs/09` 同步新入口/弹窗/底部选择器规则。

- **2026-12-27 黑边改为实际像素检测（用户纠偏 v1.0.0.13 宽高比 heuristic，1.0.0.14）**：
  - **纠偏**：v1.0.0.13 按“全幅 SBS 且宽高比<3.0 就裁成 32:9”是猜测，可能误裁本来无黑边的 16:9 全幅 SBS 或裁坏片头；现改为先采样检测上下是否真有黑边。
  - **实现**：新增 `LetterboxDetect`（`detect` 逐行扫描 320×180 灰度帧：行内亮像素(<25%，容忍黑边内小 logo/水印)>阈值则非黑边，总条带占比 5%–60%；`combine` 要求 30%/55%/80% 三帧中至少 2 帧 top/bottom 比例一致 ±3% 才采信）；`SessionManager` 对 `SBS`/`SBS_REVERSED` 且源宽高比<3.2 的候选（排除明显 32:9、SBS_HALF 不检测）通过 ffmpeg 采样帧并缓存结果，按测得黑边生成偶数 `ActiveArea`，在 `scale=800:240` 前插入精确 `crop=w:h:0:y`；无黑边则不加 crop。删除宽高比 heuristic `fullSbsLetterboxCropNeeded`。
  - **验证**：新增 `LetterboxDetectTest`（检测上下黑边/带小 logo 水印仍能检测/无黑边与全黑不误裁/多帧一致票决）；更新 `measuredLetterboxBarsCropFullSbsStreamBeforeScaling`（FakeSupervisor 注入灰度帧断言 crop=1280:360:0:180，HSBS 不裁）；`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（169 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 debug 实测 Gee 视频采样得到 `crop=1280:368:0:176`（真实检测到上下黑边且容忍顶部 logo；不再依赖宽高比猜测），spawn 参数含 crop+scale+setsar+frame-packing。
  - **交付**：`dist/RetroVid-1.0.0.14-android.apk`（30,409,258 bytes，sha256 `04b23ffe81f1198355d24538021a70575f1c3912ca26093c610977fa6ab52505`），play flavor 30,406,810 bytes；aapt2 确认 1.0.0.14/10014、minSdk 26/target 36/arm64-v8a；zipalign -P16、签名校验通过。
  - **文档**：`docs/06` 改为实际黑边采样检测规则；版本引用统一 1.0.0.14（下次 1.0.0.15）。

- **2026-12-27 3DS 播放上下黑边全幅 SBS 视频比例修复（B 站 Gee 案例，1.0.0.13）**：
  - **根因**：示例视频 `BV1wVoFYWEZ2` 实际 1280×720 全幅 SBS：两个 640×360(16:9) 眼睛并排，上下各约 180px 黑边（有效画面 1280×360 ≈ 32:9），检测 `detected3d=sbs` 正确；但流式滤镜 `scale=800:240` 把整帧连黑边一起拉伸，有效画面高度被压到 125px → 3DS 上“很扁”。多数常规全幅 SBS 本身是 32:9 无黑边（如 3840×1080），所以此前正常。
  - **修复**：`fullSbsLetterboxCropNeeded(layout,width,height)`：仅当布局为 `SBS`/`SBS_REVERSED` 且源宽高比 < 3.0 时，在 `scale=800:240` 前插入 `crop=iw:'min(ih,trunc(iw*9/32/2)*2)':0:'(ih-oh)/2'` 裁成 32:9 有效画面（标准 32:9/半宽 SBS 不裁）；`XcodeParams` 新增 `cropFullSbsBars`，`SessionManager` 依据 probe（本地/输出回退）或 RemoteVideo 宽高/B 站 `dimension`（`KotlinResolver` 已解析）计算并随 Session 保存；mono 输出同路径先裁黑边再裁眼。`AppContainer.buildLibrary` 远程条目补传 `inputProbe`（probeJson）以在首播前即可判定。
  - **验证**：新增 `fullSbsLetterboxCropOnlyForTallFullSbsFrames`、`letterboxedFullSbsStreamingCropsBarsBeforeScaling`；`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（165 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 debug 实测该 B 站视频 `/live/1/3ds/index.m3u8` 200，spawn `-vf` 含上述 crop 表达式 + `scale=800:240` + `setsar=1/2` + `frame-packing=3`，分片 ffprobe 800×240 SAR 1:2，抽帧确认有效画面撑满高度不再压扁。
  - **交付**：`dist/RetroVid-1.0.0.13-android.apk`（30,407,254 bytes，sha256 `251fdbc93000b70f1a9d8cbace589667ef6d8a2c9945f78aceaae3af1d190510`），play flavor 30,404,782 bytes；aapt2 确认 1.0.0.13/10013、minSdk 26/target 36/arm64-v8a；zipalign -P16、签名校验通过。
  - **文档**：`docs/06` 流式立体滤镜增加黑边裁剪规则；版本引用统一 1.0.0.13（下次 1.0.0.14）。

- **2026-12-27 串流页合并为单一自适应二维码（用户要求，1.0.0.12）**：
  - **改动**：移除 `ServerUiStatus.qrTargets()` 多 QR 枚举和 `StreamScreen` 逐地址 QR 列表；只渲染当前 `primaryAddress` 一个全屏宽度 QR（默认排序 热点 IP → WiFi IP → 其他 IP），每个 QR 下方显示 `类型 · 接口名` 与 `二维码内容：URL`；保留 Hotspot IP / WiFi IP / Other IP 分组地址 chips，点击 chip 即 `selectAddress` 切换这唯一 QR（提示三语 `stream_qr_switch_hint`：「点击上方地址可切换二维码」）。
  - **兼容性**：单 URL 无法物理同时属于 WiFi 与热点不同网段，因此采用「自适应默认 + 一键 chip 切换」方案；热点开着也可点 WiFi IP chip 切到 WiFi QR。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（163 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.12 实测页面仅 1 个 QR（`content-desc` QR 计数=1，bounds 宽 1080=全屏宽），下方显示 `Wi-Fi IP · wlan0`、`QR content: http://10.0.2.16:8741/` 与切换提示。
  - **交付**：`dist/RetroVid-1.0.0.12-android.apk`（30,406,946 bytes，sha256 `e96fdb6f8fd1465f3879788d69a0eff363f92d684dd3828fca313643dd565d56`），play flavor 30,404,370 bytes；aapt2 确认 1.0.0.12/10012、minSdk 26/target 36/arm64-v8a；zipalign -P16、签名校验通过。
  - **文档**：`docs/08`、`docs/06`、`docs/09` §10.1、`docs/01` E-04；版本引用统一 1.0.0.12（下次 1.0.0.13）。

- **2026-12-27 新加 B 站链接 3DS 播放需等待约 10 分钟修复（1.0.0.11）**：
  - **根因**：新加链接时 `addUrlToQueue` 解析后只把 `RemoteEntry` 入队，丢弃已解析的 `RemoteVideo`；随后 `RemoteDetect` 又重复 resolve 一次（B 站 `/x/web-interface/view` 还会被 `expandMulti`+`resolve` 调两次），加上 3DS 点击时 `SessionManager.resolveRemote` 再 fresh resolve，短时间多次请求触发 B 站风控/限流（-412 等）导致 playlist 502 或卡住；约 10 分钟后风控解除才可播。旧已转换条目已存 `remote_rv_json` 且不再重复触发 detect，因此正常。
  - **修复**：`addUrlToQueue` 单链接解析后立即把 `RemoteVideo` 写入新 Job 的 `remote_rv_json` 并放入 `ResolveCache`，`RemoteDetect.requestDetect(jobId, preResolved)` 复用不再重复请求；`KotlinResolver` 对 `/x/web-interface/view` 加 60s 内存缓存避免 `expandMulti`+`resolve` 双请求；`LibraryItem.remoteVideo` 携带 `RemoteJson.decode(job.remoteRvJson)`，`SessionManager.resolveRemote` 在 fresh resolve 异常/限流时回退已存 `remoteVideo`（仍优先 fresh/cache，过期旧书签自动重解析）。
  - **验证**：新增 `remoteStreamFallsBackToStoredVideoWhenResolverRateLimited`（resolver 抛网络异常时已存 RemoteVideo 仍建立会话/桥）；`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（163 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.11 安装启动确认 1.0.0.11/10011。
  - **交付**：`dist/RetroVid-1.0.0.11-android.apk`（30,406,534 bytes，sha256 `7dd66ce2aa39523af5228d0bc2a34d94e8b5277d268ce182c90c0ef4e7e489d1`），play flavor 30,403,222 bytes；aapt2 确认 1.0.0.11/10011、minSdk 26/target 36/arm64-v8a；zipalign -P16、签名校验通过。
  - **文档**：`docs/07` 在线条目即时播放/回退说明；版本引用统一 1.0.0.11（下次 1.0.0.12）。

- **2026-12-27 3DS 扫不了 QR 根因修复：去除 ZXing ECI（1.0.0.10）**：
  - **根因**：`generateQrBitmap` 设置了 `EncodeHintType.CHARACTER_SET = "UTF-8"`；ZXing `Encoder` 检测到非默认字符集且在 BYTE 模式时会先写入一个 **ECI 段**（mode ECI=0111 + charset 26）。2011 年 3DS 系统相机 QR 解码器不识别 ECI，因此所有 URL QR 都无法被扫描识别（与 IP/宽度无关）。
  - **修复**：移除了 `CHARACTER_SET` hint（保留 ECC M、MARGIN 4）；URL 为纯 ASCII，默认 ISO-8859-1 字节模式编码结果相同但不再带 ECI 段；加注释锁死原因防止回归。新增单测 `qrBitmapIsCrispFullSizeAndDecodable`（512×512 黑白模块 + ZXing 解码回原 URL）。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（162 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.10 启动服务器后仍显示全屏宽度 QR（bounds 宽 1080）；3DS 真机扫码待用户复验。
  - **交付**：`dist/RetroVid-1.0.0.10-android.apk`（30,406,330 bytes，sha256 `d069d8c43521a3fd85fabf7a01787c3b1e4f619c82918bf6220b8bbf79132fe6`），play flavor 30,403,830 bytes；aapt2 确认 1.0.0.10/10010、minSdk 26/target 36/arm64-v8a；zipalign -P16、签名校验通过。
  - **文档**：`docs/08`、`docs/06` 标注不得设置 UTF-8 CHARACTER_SET/ECI 约束；版本引用统一 1.0.0.10（下次 1.0.0.11）。

- **2026-12-27 所有 IP 各生成全屏宽度二维码 + 内容说明（用户要求，1.0.0.9）**：
  - **界面**：`ServerUiStatus.qrTargets()` 为 `status.addresses` 中每个 IP 生成 `http://<ip>:<port>/`；`StreamScreen` 服务器运行时不再只显示主地址二维码，而是按地址列表逐个渲染 `AddressQrBlock`（每个 QR 宽度=手机屏幕宽度：`qrSizePx` 取 `screenWidthDp` 像素，`Box fillMaxWidth` 白底 + `Image fillMaxWidth().aspectRatio(1f)` + `FilterQuality.None`）；每个 QR 下方显示 `类型 · 接口名`（如 `Wi-Fi IP · wlan0` / `Other IP · eth0`）与 `二维码内容：http://ip:port/`（新三语 key `stream_qr_content`）。上一版热点/WiFi/Other IP 分组 chips 保留。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（158 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.9 启动服务器后实测两个地址各出一个 QR：`Wi-Fi IP · wlan0` 的 `QR content: http://10.0.2.16:8741/`（ImageView bounds 宽 1080 = 屏幕全宽）与 `Other IP · eth0` 的 `http://10.0.2.15:8741/`，说明文字均在各自 QR 下方。
  - **交付**：`dist/RetroVid-1.0.0.9-android.apk`（30,406,102 bytes，sha256 `7fc63705fbcd19761a03941fd9bee48fa7fb453ea0d84e0e2128842826276a92`），play flavor 30,403,614 bytes；aapt2 确认 1.0.0.9/10009、minSdk 26/target 36/arm64-v8a；zipalign -P16、签名校验通过。
  - **文档**：`docs/08`、`docs/06`、`docs/09` §10.1、`docs/01` E-04；版本引用统一 1.0.0.9（下次 1.0.0.10）。

- **2026-12-27 串流页热点 IP / WiFi IP 分组显示（用户要求，1.0.0.8）**：
  - **界面改动**：`ServerUiStatus` 新增 `hotspotAddresses`（`isHotspotCandidate`：热点/AP 私网地址）、`wifiAddresses`（非热点 `wlan*` station 地址）、`otherAddresses`（其余物理/蜂窝地址）；`StreamScreen` 服务器卡片不再用一条混合 chips 行，而是按 `Hotspot IP` / `WiFi IP` 两个独立小节显示，非 WiFi 接口存在时额外显示 `Other IP`；无地址小节明确显示「未检测到 / Not detected / 検出されません」；每个地址以 `IP (接口名)` FilterChip 展示并可点选为主地址/QR（选中高亮，默认仍热点优先）。
  - **三语**：`I18n.kt` 新增 `stream_hotspot_ip`（Hotspot IP/热点 IP/ホットスポット IP）、`stream_wifi_ip`（Wi-Fi IP/WiFi IP/Wi-Fi IP）、`stream_other_ip`（Other IP/其他 IP/その他 IP）、`stream_ip_not_detected`（Not detected/未检测到/検出されません）。
  - **测试/验证**：新增 `serverUiStatusSeparatesHotspotWifiAndOtherAddresses`（分组、hotspot 标记、主地址回退 WiFi）；`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（158 次执行 0 失败：app 28/data 24/engine 53/platform 16/relay 10/server 18/update 9）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 release 1.0.0.8 实拍 Stream 页确认分开显示 `Hotspot IP`（Not detected）、`Wi-Fi IP`（10.0.2.16 (wlan0)）、`Other IP`（10.0.2.15 (eth0)）。
  - **交付**：`dist/RetroVid-1.0.0.8-android.apk`（30,404,814 bytes，sha256 `3285ae301a92bebf0301c109277e98096b5fa996b19ecc039977fda700b43729`），play flavor 30,402,974 bytes；aapt2 确认 1.0.0.8/10008、minSdk 26/target 36/arm64-v8a；zipalign -P16、签名校验通过；无 `NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE`。
  - **文档**：`docs/08` Stream 地址分组显示、`docs/06` §2.3、`docs/09` §10.1、`docs/01` E-03；版本引用统一 1.0.0.8（下次 1.0.0.9）。

- **2026-12-27 3DS 串流修复：热点 QR 地址 + 转换后本地片消失 + 在线点击兜底（用户 2 项反馈，1.0.0.7）**：
  - **问题 1（3DS 扫 QR 停在弹窗，手工输 IP 可用）根因**：手机同时连 WiFi（`wlan0`）与个人热点时，原 `NetworkClassifier` 把 `wlan0` 私网地址排在热点接口前，QR 编码了 3DS 经热点不可达的 WiFi LAN IP；且 `StreamScreen` 仅在进入页面时 `refreshAddresses()` 一次，开热点返回后地址 chips/QR 不刷新。修复：`NetworkClassifier` 增加 `isWifiHotspotName()`（`wlanN` N>0、`swlan*`、`softap*`、`ap*`）并按 热点 WiFi 接口私网 → `wlan0` → 其他 wlan → USB tether → 其他私网 排序（仍排除 VPN/虚拟/loopback/link-local）；`StreamScreen` 的 1s 循环每次 `refreshAddresses()` 让热点地址自动成为主地址/QR 并刷新通知 URL。新增/更新 `PlatformTest` 断言同时连 WiFi+热点时首选 `swlan0/192.168.43.1`、`wlan2` 识别及顺序。
  - **问题 2（3DS 列表缺本地文件、只有 B 站条目）根因**：转换成功 `QueueController` 会删除 `filesDir/inbox` 源暂存；`AppContainer.buildLibrary()` 对本地 Job 只要 `stagedPath` 不存在就 `continue`，即使该 Job 已完成且有 MediaStore `outputUri`，导致转换过的本地片从串流片库消失，只剩不依赖输入文件的 REMOTE（B 站）条目。修复：新增 `buildLocalLibraryItem()`（内部纯投影）——输入/输出任一存在即保留条目，输出副本经 `ensureOutputCopy` 从 `outputUri` 复制到 `cache/library/<jobId>.<ext>`；`SessionManager.computePlan()` 输入缺失但输出存在时回退输出为 `tc_input`（`layout=output3d.asInput3d()`）；**3DS 输出回退强制 ENCODE（不 remux）**以重新注入 frame-packing SEI，源身份用输出文件标识。新增 `localLibraryProjectionKeepsConvertedOutputWhenInboxInputIsGone`、`localOutputFallbackWhenInboxInputWasDeleted` 回归锁。
  - **问题 2b（点击在线/B 站条目无法打开播放页）防御性修复**：模拟器实测 `/player/{id}` 200、远程 `/live/{id}/3ds/index.m3u8` 200、首分片 200（B 站真实 16:51 示例）；旧掌机浏览器不跟随 303 时 `/online/enqueue/{oid}` 原为空 body，改为 303 + Location 同时返回 HTML meta-refresh/可点 `/player/{id}` 链接兜底；`LanServerIntegrationTest` 断言兜底 body。3DS 真机 303/播放页路径仍待用户复验。
  - **验证**：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（154 次执行 0 失败：app 24/data 24/engine 53/platform 16/relay 10/server 18/update 9；0 warnings on changed compile）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；模拟器 debug 实测：真实 SAF 导入本地 mp4 → 转换 DONE/inbox 自动删除 → 打开 `/` 仍列出 `/player/3` → `cache/library/3.mkv` 复制成功 → `/player/3` 200 → `/live/3/3ds/index.m3u8` 200 + `seg00000.ts` 200（0x47 同步）且 spawn 参数为 `-i cache/library/3.mkv` + `frame-packing=3` + `setsar=1/2`；真实 B 站远程条目 `/` 列表 + `/player/1` + `/live/1/3ds/index.m3u8` + 分片 200；release 1.0.0.7 安装模拟器启动/Stream 页正常，`dumpsys package` 确认 versionName 1.0.0.7/10007。
  - **交付**：`dist/RetroVid-1.0.0.7-android.apk`（30,403,774 bytes，sha256 `85493e1791fdbf36da684d3aa7558475a3324cb7df4e35b3369f508b6f3a12e1`），play flavor 30,400,618 bytes；aapt2 确认 1.0.0.7/10007、minSdk 26/target 36、arm64-v8a；zipalign -P16 与签名指纹 `f989f7d…` 校验通过；无 `NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE`。
  - **文档**：`docs/06` 地址优先级/热点段/输出回退/303 兜底、`docs/09` §10.1 排序与刷新及 §10.2 历史标注、`docs/01` E-03/E-04/E-06、版本引用统一到 1.0.0.7（下次 1.0.0.8）。

- **2026-12-27 热点功能精简与系统设置直达修复（用户 3 项要求，1.0.0.6）**：
  - **删除应用内本地热点功能**：删除 `HotspotController`/`AndroidLocalHotspotDriver`/`HotspotState`/`HotspotCredentials`/`HotspotDriver`（文件重命名为 `HotspotGuidance.kt` 仅保留系统设置引导）；移除 `AppContainer.hotspot` 及停止/退出时释放调用；移除 StreamScreen 的一键本地热点、权限申请（`NEARBY_WIFI_DEVICES`）、热点状态/凭证显示/复制/停止、手工 SSID/密码输入框与手动凭证展示/复制；manifest 移除 `CHANGE_WIFI_STATE` 与 `NEARBY_WIFI_DEVICES` 权限；删除相关旧横幅/输入 i18n 键。
  - **修复「打开系统个人热点设置」不是个人热点页**：原实现为首个 `Settings.ACTION_WIRELESS_SETTINGS`（进入 Network & internet）。改为 `HotspotGuidance.settingsIntents()` 依次尝试 `com.android.settings.WIFI_TETHER_SETTINGS`（直达 Wi-Fi hotspot 页）→ `android.settings.TETHER_SETTINGS` → `Settings.ACTION_WIRELESS_SETTINGS` → `Settings.ACTION_WIFI_SETTINGS`，全部带 `NEW_TASK|CLEAR_TOP`（避免系统设置任务已有页面时停留在旧页）；`openHotspotSettings(context)` 逐个 startActivity 失败降级；按钮改为「Open personal hotspot settings」带 WifiTethering 图标。
  - **串流页仅保留两步引导**：① 开启手机个人热点并让掌机连接 + 直达个人热点设置按钮；② 扫码/输入地址；保留 VPN 警告与地址接口芯片；服务器停止时不再显示二维码/矛盾提示，改为「启动服务器后显示二维码和地址」提示；二维码仅在 server.running 时显示。
  - 测试：PlatformTest 删除 LOHS 控制器状态机用例，新增 `hotspotGuidanceTargetsSystemPersonalHotspotPage`（断言首选 action=`com.android.settings.WIFI_TETHER_SETTINGS`、次级 `android.settings.TETHER_SETTINGS`、flags 含 `NEW_TASK|CLEAR_TOP`）；模拟器实测：系统设置任务先停留在 Hotspot & tethering 页时点击应用按钮仍直达 `Settings$WifiTetherSettingsActivity`（标题 Wi-Fi hotspot）。
  - 文档更新：`docs/01` E-28/I-13、`docs/08` 热点引导卡片与权限说明、`docs/09` manifest/§10.2 标注本地热点已移除及新引导顺序、`docs/12` R-27/OQ-16 已决；版本规则升至 1.0.0.6 / 10006（下次 1.0.0.7 / 10007）。
  - 验证：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（149 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；release APK 1.0.0.6 aapt2 确认无 `NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE`、zipalign -P16/签名通过；模拟器启动日志 `RetroVid 1.0.0.6 (10006) ready`；交付 `dist/RetroVid-1.0.0.6-android.apk`（30,403,230 bytes，sha256 `5376f7f103fddbb493df28752bf772545bf96134a07a4b9145f3cb51e11a4f92`）

- **2026-12-27 原生 Android 操作习惯整改（用户反馈大部分操作与手机习惯不符，1.0.0.5）**：
  - **固定 TopAppBar + 返回箭头**：新增 `AppTopBar`（Material3 `TopAppBar`+`ArrowBack`），详情页/测试转换/预设管理/日志页删除滚动内容里的「← Back」文本按钮，改为固定顶栏返回；首页/Stream/Settings 均使用标准 TopAppBar；`windowInsets(0)` 避免父 Scaffold 安全区 padding 造成双重状态栏留白。
  - **全部 emoji 替换为 Material 图标**：底部导航/侧栏（VideoLibrary/WifiTethering/Settings）、顶栏更多（MoreVert）、粘贴（ContentPaste）、队列类型（Movie/Language）、添加（Add）、开始/重试（PlayArrow）、取消（Stop）、分享（Share）、打开输出（OpenInNew）、删除（Delete/DeleteSweep）、播放控制（PlayArrow/Pause/Replay5/Forward5）、空态（VideoLibrary）；UI 源码已无 emoji/▾/●/○/← 等字符图标。
  - **首页**：URL 输入框把粘贴变成 trailingIcon，增加 `ImeAction.Done` 提交并收起键盘；添加视频按钮带 Add 图标，空队列时隐藏重复的头部按钮只留空态 CTA；默认预设原生下拉框从拥挤顶栏移到内容区；打开文件选择器前清焦点。
  - **队列卡片**：去掉卡片内嵌整宽预设下拉框（改副标题显示预设·大小），避免误触/卡片过重；操作改为原生按钮组合（FilledTonal Start/Open/Retry + Outlined Cancel + IconButton Share/Delete，带 contentDescription）；移除任务增加二次确认；信息标签改为不可点击的 `InfoTag`（原 AssistChip 点击无动作）。
  - **底部操作栏**：`Surface(tonalElevation=3.dp)`；Start all 带 Play 图标，Cancel 仅运行中显示，清除已完成改为带 contentDescription 的 DeleteSweep IconButton。
  - **代理弹窗**：每个站点改为原生 ExposedDropdownMenu 选择 auto/direct/custom + 自定义地址输入，显式 Save/Cancel 统一校验（不再输入每个字符触发自动保存/报错），内容可滚动。
  - **测试转换页**：固定标题栏返回；原/成品播放控制从 PLAY/-5s/+5s 文本按钮改为 Material IconButton（Play/Pause/Replay5/Forward5）并保留起点双向同步；新增三语 contentDescription。
  - **其他**：切换 Stream/Settings 后系统返回键/手势先回 Queue 再退出；设置页端口输入 `ImeAction.Done` 直接保存并收键盘；预设删除加确认框；日志页分享改为顶栏/列表分享图标；Stream 状态圆点用真实圆形 Box，且**仅 server.running 时显示二维码**（修复停止状态仍显示二维码的误导）；`NumberStepper`/抽屉等控件使用 IconButton。
  - 验证：Android 16 模拟器实拍检查 Home/Settings/Stream/Detail/Test conversion/Proxy dialog 布局；`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（149 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；release APK 1.0.0.5 aapt2/zipalign -P16/签名校验通过；模拟器启动日志 `RetroVid 1.0.0.5 (10005) ready`；交付 `dist/RetroVid-1.0.0.5-android.apk`（30,407,686 bytes，sha256 `a12677ba5e92f694bfe7a8e878f869de7277f00e5c181863b8c3a7bcd3cce4d9`）

- **2026-12-27 测试转换起点同步修复（用户反馈：原片进度跳到中间后测试 10s 仍从头开始）**：
  - 根因：TestScreen 的起点状态 `startSecs` 只由下方「Test start」滑块维护，原片 ExoPlayer 的拖动/播放位置从未回写 `startSecs`，因此用户把原片进度条跳到中间再点开始，`runTestConversion` 仍收到 0（并非流式 `-ss` 失效；`Test 10s` 的 61% seek 与流式 `-ss 485.368` 已验证取到正确片段）。
  - 修复（`ui/TestScreen.kt`）：`Player.Listener.onPositionDiscontinuity(SEEK)` 同步原片拖动/±5s/我们的 seek 到 `startSecs`；原片播放期间每 200ms 将当前位置同步到 `startSecs`；「Test start」滑块 `onValueChangeFinished` 反向 seek 原片预览；开始转换使用 `startSecs.coerceIn(0f, duration-1f)`。
  - 模拟器真实 B 站示例实测：Test start 滑块拖到 `08:05` → 原片预览立即 seek 到 `08:05`（画面标题栏/画面切换）；点开始后 ffmpeg 参数 `-ss 485.368`，约 1.2s 产出 `preview_1.mkv`（710,158 bytes，10.003s，800×240 h264+vorbis），首帧即 08:05 内容（非片头），仍无 `relay-dl` 整段下载；播放原片 1s 时 Test start 同步为 00:01。
  - 版本按规则升至 1.0.0.4 / 10004（下次 1.0.0.5 / 10005）；`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（149 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；release APK 1.0.0.4 `aapt2`/zipalign -P16/签名校验通过；模拟器 release 启动日志 `RetroVid 1.0.0.4 (10004) ready`；交付 `dist/RetroVid-1.0.0.4-android.apk`（30,391,294 bytes，sha256 `8162387e0c9576f334d97492c44914422f5a8253b5cefeeceac424d845c9d813`）

- **2026-12-27 测试转换在线源提速（用户反馈 8 Gen 2 手机 2-3s 仅 1%）**：
  - 根因：此前在线 job 的测试转换（以及 Test 10s demo）复用了完整转换的 `AppRemotePreparer.prepare`，会先把整段在线视频+音频下载到 `cache/relay-dl/` 后再转 10s；进度映射为下载 0–30% + 转码 70%，所以 2-3s 才 1%（仅下载了整片 ~3%），并非 8 Gen 2 CPU 慢。实测 B 站 16:51 720p 约 100MB，旧链路在模拟器需下载整片。
  - 修复：新增 `RemoteJobPreparer.prepareStream` + `AppRemotePreparer.prepareStream`：fresh resolve → 注册 video/audio UpstreamTarget（带站点代理/Referer 头）→ 返回 `LoopbackBridgeServer` 本机 URL（probe 复用 `probeJson` 或经 loopback ffprobe）；`QueueController.runTestConversion` 与远程 demo `runJob` 优先走该流式链，ffmpeg 用 `-ss`/`-t` 经 Range 只取所需片段；结束 `cleanup` 注销 bridge key；保留 `prepare` 整段下载作为不实现 `prepareStream` 的兼容回退；完整转换仍走整段下载。进度在流式链直接反映转码进度（remoteWeight 0）。
  - 实测（模拟器 + 真实 B 站示例 16:51 720p）：测试转换页 10s 产物 `preview_1.mkv`（10.003s 800×240 h264+vorbis，645,994 bytes）约 3.4s 完成，`cache/relay-dl` 不存在（无整段下载）；Test 10s demo 约 4.08s 完成（`cache/demo/2.mkv` 1,066,608 bytes，`-ss 617.003`），无 `relay-dl`；原片预览正常。
  - 新增单测：`onlineTestConversionStreamsLoopbackWithoutFullDownload`（断言输入为 loopback URL、双输入 -i、cleanup 调用、download 0 次）、`onlineDemoTest10sStreamsLoopbackWithoutFullDownload`（远程 demo 走流式+seek 61s+cleanup）
  - 版本按规则升至 1.0.0.3 / 10003（下次 1.0.0.4 / 10004）；`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（149 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；release APK 1.0.0.3 `aapt2`/zipalign -P16/签名校验通过；模拟器 release 启动日志 `RetroVid 1.0.0.3 (10003) ready`；交付 `dist/RetroVid-1.0.0.3-android.apk`（30,390,482 bytes，sha256 `53059acec6fa4f8d8bed6f1dea4ca78ed05c9c08e5ad9894ab751bcef1f3a5a7`）

- **2026-12-27 二次反馈修复（用户实测截图：分享文件名 + B 站 probe/原片预览）**：
  1. **分享文件名 OEM 兼容**：新增只读 `OutputShareProvider`（`${applicationId}.outshare`，URI 路径末段=真实文件名，query 返回 DISPLAY_NAME/SIZE、getType 返回 MIME、openFile 透传底层 MediaStore/FileProvider 流）；`shareUri` 改为分享该包装 URI 并设置 ClipData label/EXTRA_SUBJECT/EXTRA_TITLE；`savePreviewToLibrary` 返回 `PublishedFile`（带真实保存文件名）；`jobOutputName` 过滤纯数字/空名并用 outputRelPath 文件名兜底；不会再回退成 MediaStore 行号。模拟器实测分享面板显示 `dedupe_probe_3.mkv`（不再显示行号）且可发送到 Messages（无权限/崩溃）
  2. **在线 probe 一直「探测中」**：根因是 remote job 从不写 probeJson 且 RemoteDetect 直接写 Room 后未刷新 QueueController._jobs StateFlow。已为 `RemoteDetectCoordinator` 增加 `probeUrl` + `onJobUpdated`：解析后经 loopback bridge（含站点代理/Referer 头）执行 ffprobe，持久化 probeJson/remoteDurationSecs，成功清除 probe_failed、失败只标一次 `probe_failed` 避免无限 loading；所有 store 写入后 `queueController.reload()`；`forceRefresh` 支持详情页 Re-probe。真实 B 站示例实测 probeJson 写入成功：1280×720 25fps h264 yuv420p，详情页即时显示 Video/Duration 不再探测中
  3. **测试转换原片不显示（在线源）**：新增 `AppContainer.prepareRemotePreview/releaseRemotePreview`：fresh resolve（失败回退 remote_rv）→ 注册 video/audio 到 UpstreamBridge + LoopbackBridgeServer → 返回本机 loopback URL；TestScreen 用 ExoPlayer `ProgressiveMediaSource` 播放，DASH 分离音频用 `MergingMediaSource` 合并，新增「加载原片/加载失败」三语文案，离页注销 bridge key；真实 B 站示例实测原片画面 00:00/16:51 正常显示，播放推进至 00:02 且初始化音频轨道
  4. 版本按新规增至 1.0.0.2 / 10002（下次 1.0.0.3 / 10003）；新增单测 `outputShareProviderUriCarriesRealFilenameForOemSharesheets`、`remoteDetectProbesOnlineSourceAndNotifiesUi`
  - 验证：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（145 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；release APK 1.0.0.2 aapt2 校验通过、zipalign -P16 通过、签名指纹不变；模拟器安装 release 启动日志 `RetroVid 1.0.0.2 (10002) ready`；交付 `dist/RetroVid-1.0.0.2-android.apk`（30,387,430 bytes，sha256 `28edeb97af73c307b6147313b4df4d780f1d0c9a8881652bed7027c6621dd470`）

- **2026-12-27 版本递增规则（用户新规）**：
  - `app/build.gradle.kts`：`versionName` 1.0.0 → **1.0.0.1**，`versionCode` 10000 → **10001**；规则写入 `AGENTS.md` 硬性约束、`docs/03`、`docs/11`、`docs/12` OQ-13、`docs/01` G-08 与本台账：每次编译交付 APK 的 versionName 加 0.0.0.1（末段递增），当前 1.0.0.1，下次 1.0.0.2，以此类推，versionCode 同步 +1
  - `UpdateProtocol.compareSemver` 升级为任意段数数字比较（3 段与 4 段对齐补零：1.2.2 > 1.0.0.1、1.0.0.1 > 1.0.0、1.0.0.2 > 1.0.0.1），新增单测；避免 4 段版本导致更新检查失效
  - 复验：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（137 次执行 0 失败，update 模块 9 项含新断言）；`./gradlew :app:assembleSideloadRelease :app:assemblePlayRelease` 成功；APK `aapt2` 确认 `versionName='1.0.0.1' versionCode='10001'`；`zipalign -c -P 16` 通过；签名指纹不变；模拟器安装新 APK 启动日志 `RetroVid 1.0.0.1 (10001) ready, ffmpeg available=true`
  - 新交付物：`dist/RetroVid-1.0.0.1-android.apk`（30,381,738 bytes，sha256 `14e6528c295b3274bf61701892bc9cb46acdfa0462f9bdeae8b246c9c4d1634c`）
- **2026-12-27 二次迭代（用户 5 项要求，已实现并模拟器实测）**：
  1. 所有下拉框改为 Material3 原生样式：`DropdownSelect` 重写为 `ExposedDropdownMenuBox + OutlinedTextField(readOnly) + ExposedDropdownMenuDefaults.TrailingIcon + ExposedDropdownMenu`；覆盖设置页（语言/主题/默认预设）、任务详情（预设/3D/音轨/字幕源/模式/样式）、顶栏默认预设与队列卡片预设，无自绘 `▾` 下拉
  2. 测试转换页仅保留上下布局：移除 `Toggle layout` 按钮与横向分支及 `test_layout_toggle` 文案；原片在上、成品在下
  3. 「打开输出」改为弹窗二选一：`Open folder` 用 `DocumentsContract` primary 文档 URI + `NEW_DOCUMENT|MULTIPLE_TASK` 调系统文件管理器直达目标目录（模拟器验证 3DS 目录及新任务）；`Play video` 经系统 chooser 且 `EXTRA_EXCLUDE_COMPONENTS` 排除 RetroVid 自身，直接唤起已装视频播放器（模拟器实测 Google Photos 播放）
  4. 分享面板文件名修复：`shareUri` 设置 `ClipData.newUri(resolver, displayName, uri)` + `EXTRA_SUBJECT/EXTRA_TITLE`，并支持从 ContentResolver 查询 DISPLAY_NAME；模拟器分享预览由行号 `54` 修正为 `dedupe_probe_2.mkv`，测试另存分享显示 `dedupe_probe_2_test.mkv`
  5. 粘贴/分享文本支持带文案短链：新增 `RemoteUrls.extractFirstUrl`（剥离中文标题/全角标点/URL 尾标点/无 scheme 兜底）；MainActivity 分享文本、Home 粘贴按钮、`AppContainer.addUrlToQueue` 统一先提 URL；`KotlinResolver` 对 `b23.tv` 短链跟随 302 取最终 URL 并提取 BV/av（缓存短链）；单测覆盖提取/短链归一，模拟器真实 `ACTION_SEND` 用户示例文本（中文标题+b23.tv/HU9UMMy）→ 重定向 BV1b7UQzYEkW → 解析真实标题并加入 REMOTE 队列
  - 顺手修复 `SessionManager.finishDoneLocked` 先写 `done.flag` 再置 `session.done=true` 的顺序竞态（全量门禁并行时曾捕获）
  - 复验：`./gradlew test detekt ktlintCheck lint` BUILD SUCCESSFUL（137 次执行 0 失败）；`connectedSideloadDebugAndroidTest` 6/6 PASSED；APK 门禁复验通过
- **最终验证（2026-12-27）**：
  - 全量门禁：`./gradlew test detekt ktlintCheck lint` → BUILD SUCCESSFUL；JVM/Robolectric 测试 149 次执行 0 失败（各模块 debug/release 变体计数：app 20/data 24/engine 53/platform 16/relay 10/server 17/update 9）
  - 模拟器 instrumentation：`./gradlew connectedSideloadDebugAndroidTest` → 6/6 PASSED（Android 16 API36 `google_apis_ps16k` arm64-v8a，16KB 页；真 ffmpeg/ffprobe、7 预设转换、中文字幕/GBK/seek、HLS SBS SEI+SAR/Mono/OU、MediaStore、LAN 服务+观看门控 SIGSTOP/SIGCONT）
  - release APK UI/FGS 冒烟（模拟器安装启动，非真机）：
    - 更新检查真实端点返回 1.2.2 弹窗（Upgrade now / Skip / Later），UI 三语切换（en/zh/ja）正常
    - SAF 选片入队→探测→详情页；Test conversion 页原片/成品 ExoPlayer 真实播放（00:02/00:10）与布局切换；测试转换 10s 产物 ffprobe 校验；Save/share 发布到 `Movies/RetroVid/Test` 并拉起系统分享
    - Test 10s demo：61% 起点 73.251s、10.003s 产物、cache/demo 固定名；Full convert 前台服务（`types=0x00002000` mediaProcessing）通知实时进度 13→14→32→36%→Done；切后台转换完成并发布；通知 Cancel 取消→CANCELLED/服务停/无 ffmpeg/无 staging/无 MediaStore 残留；Retry 从取消恢复成功
    - MediaStore 去重：PM clear 后对外部历史同名文件碰撞，最终落库 `dedupe_probe_1.mkv`（非媒体库自动 `(1)`）且 DB 名/URI 一致
    - 串流页 Start/Stop：FGS `specialUse` 前台通知、`/healthz` 200、Stop 确认后服务与端口关闭；本地热点按钮触发 NEARBY_WIFI_DEVICES 权限并在模拟器不支持时降级提示系统热点设置
    - 预设管理/日志页/设置页（端口保存、关于/更新检查/退出）可见可用
  - **冒烟中发现并修复的真机级缺陷**：
    1. `ConversionService` 经 `androidx.core 1.17.0 ServiceCompat` 传 `MEDIA_PROCESSING(0x2000)` 被其 `0x40000FFF` 掩码抹成 0 → Android 16/target 36 禁止 FGS type none 抛 SecurityException 导致转换立即取消。修复：API 29+ 直接调用平台三参 `startForeground`（Conversion/Stream/Update 三服务同改）
    2. `MediaStorePublisher` 在无 READ_MEDIA_VIDEO 下看不到他代/重装前的同名文件，insert 被系统自动改名 `name (n).ext` 且 pending 期查询仍返回请求名。修复：完成 `IS_PENDING=0` 后查询实际 DISPLAY_NAME，不匹配则删除该行并以 `_1/_2...` 重试（真实模拟器验证 `dedupe_probe_1.mkv`）
    3. `ProbeParser` 把 ffprobe 人类可读 `side_data_list.type`（"side by side" 等）当成 stereo_mode 原样传递→`fromStereoMode` 不识别→元数据层丢失 SBS 提示，回退像素检测把合成 SBS 误判 HOU。修复：解析 type+inverted 归一为 left_right/right_left/top_bottom/bottom_top，并保留 tags 回退；单测覆盖
    4. 测试转换页横向布局下控件行挤压时间文本竖排裁切 + 起点 `--:--`；修复：控制行横向滚动、时间独立行、起点用 `formatClock` 显示 `00:00`，preset 应用 `withSourceDimensions`
    5. 转换成功清理 inbox 后详情页测试按钮仍可点会报输入丢失；修复：输入不可用时禁用 Test 10s/Test conversion 并显示三语提示；Startup 清理孤儿 demo 缓存
- **早前完成**：
  - FFmpeg 9.1 + 静态依赖交叉编译成功（NDK 30.0.16248370；x264 SVE/SVE2 关闭避免模拟器/部分 CPU SIGILL）；manifest 见 `native/ffmpeg/manifest.json`（libffmpeg.so 27,754,416 bytes sha256 `e8266061...`；libffprobe.so 27,604,800 bytes sha256 `550a9d25...`）
  - 8 模块（core:model/engine/relay/update/data/platform/server + app）与全 UI/服务/三语 i18n 完成；全量 JVM/Robolectric 测试覆盖（详见各模块 test 目录与 `tests/QUALITY.md` 若存在）
- **当前阻塞/未决问题（仅剩用户手工验收面）**：
  - 真机/掌机：New 3DS 热点 QR 扫码、串流列表（本地文件+在线）、在线/本地播放页、303 重定向兼容、2D/3D、PSP/Vita；实体机 APK 安装/自更新系统安装确认；Android 11/13/15 真机权限与 OEM 后台策略、个人热点/VPN 真实切换（LOHS 已移除）
  - 外部服务：真实 YouTube/Bilibili 链接解析/播放/转换/搜索、更新服务端 android 版本发布（客户端已对真实端点验证自动检查弹窗）
- **关键决策/约束速查**：见 `AGENTS.md` §1；完整规格见 `docs/00`–`12`。

## 2. 压缩恢复清单（每次恢复先做这 6 件）

1. 读本文件「当前快照」与 `AGENTS.md` §0–§1；
2. 看「下一步」第 1 条，不要从零重新规划；
3. 需要改某模块前，打开对应 `docs/` 章节 + 桌面源码/测试（只读）核对契约；
4. 跑一次当前相关测试/构建确认工作树实际状态（勿信记忆）；
5. 在每个小步骤结束后更新本文件（快照 + 流水）；
6. 若发现文档与桌面源码冲突：以桌面源码为准，记录到「未决问题/决策」并同步修正 Android 文档。

## 3. 进展流水（只追加；每步一行）

| 时间 | 步骤/功能 ID | 做了什么（改动文件） | 验证/证据 | 下一步 |
|---|---|---|---|---|
| 2026-12-26 | 文档阶段 | 完成 `docs/00`–`12` + README；审计并修正与桌面源码漂移；新增 E-28 热点/VPN、总计 139 项 | 文档链接/表格/ID 校验通过（无代码） | M0：补工具链 + 脚手架 |
| 2026-12-26 | 启动准备 | 新增 `AGENTS.md` 与本台账；确立每步更新台账、遇疑先查文档/台账的纪律 | — | 新开发会话按「下一步」1 开始 |
| 2026-12-26 | M0 开工 | 读完 13 份文档 + 桌面 presets；核对网络/工具链；写开工计划入台账 | `curl` github/ffmpeg.org 200；`sdkmanager` 存在；brew 缺 autoconf/automake/meson/ninja；NDK 仅 r30-beta2 | 安装 NDK/工具 + FFmpeg 交叉编译 + Gradle 脚手架 |
| 2026-12-26 | M0 FFmpeg/工具链 | NDK 30.0.16248370 + FFmpeg 9.1 及依赖交叉编译、x264 SVE 关闭、strip 拷贝 jniLibs；Gradle/AGP/Kotlin 脚手架与 8 模块 | 模拟器 16KB 实跑 `-version`/filter/encoder/muxer；APK 对齐门禁 | 写测试与 release 构建 |
| 2026-12-26 | M1–M5 实现 | 完成 model/engine/relay/update/data/platform/server/app 全部功能与 UI/服务/i18n；编写 JVM/Robolectric 测试 | `./gradlew test detekt ktlintCheck lint` 绿；release APK 可构建启动 | 模拟器 L3 仪器验证 |
| 2026-12-27 | L3 模拟器 E2E | 编写并跑通 `DeviceE2ETest` 6 项；修复 x264 SIGILL、Android Process.pid（/proc 发现）、STEREO3D side data 泄漏（sidedata delete）、3d-convert 源尺寸解析 | `connectedSideloadDebugAndroidTest` 6/6 PASSED（16KB API36 AVD） | release UI/FGS 冒烟 |
| 2026-12-27 | UI/FGS 冒烟 + 终验修复 | 模拟器真实点按全流程；修 ServiceCompat FGS mask、MediaStore 他代碰撞去重、ffprobe stereo type 解析、TestScreen 布局、JobDetail 禁用与 startup demo 清理；复跑门禁与 APK 门禁 | 全门禁绿；6/6 仪器；APK zipalign -P16/签名/权限/ABI/体积通过；产出 `dist/RetroVid-1.0.0-android.apk` | 用户真机/掌机手工验收 |
| 2026-12-27 | 二次迭代 5 项 | 原生下拉框；测试转换仅上下；打开输出弹窗（文件夹/系统播放器）；分享文件名 ClipData 修复；带文案 b23/YouTube 短链提取+短链重定向解析；SessionManager done.flag 顺序修复 | 全量门禁绿 137 测试；仪器 6/6；模拟器实测下拉/竖向测试页/打开文件夹/Photos 播放/分享文件名/真实 b23 短链解析；APK 重建校验通过（sha256 da0dbc6e…） | 交付用户真机/掌机验收 |
| 2026-12-27 | 版本递增规则 0.0.0.1 | versionName 1.0.0.1 / versionCode 10001；compareSemver 支持多段版本并补测；规则写入 AGENTS.md + docs/01/03/11/12 + 台账；重建双 flavor APK | 全量门禁绿 137 测试；aapt2 version 1.0.0.1/10001；zipalign -P16/签名通过；模拟器安装启动日志确认新版本；sha256 14e6528c… | 下次编译前先升到 1.0.0.2 / 10002 |
| 2026-12-27 | 分享+远程probe/预览修复 1.0.0.2 | 新增 OutputShareProvider 修 OEM 分享文件名；RemoteDetect 经 loopback ffprobe 写 probeJson+reload UI+Re-probe；TestScreen 在线原片经 loopback ExoPlayer+MergingMediaSource 预览；版本升至 1.0.0.2/10002 | 门禁绿 145 测试；仪器 6/6；模拟器实测分享面板 dedupe_probe_3.mkv、真实 B 站详情 1280×720/25fps/h264、测试转换原片显示播放+音频轨；APK 校验通过 sha256 28edeb97…；release 启动日志 1.0.0.2/10002 | 下次编译前先升到 1.0.0.3 / 10003；用户真机复验 |
| 2026-12-27 | 在线测试转换流式取流 1.0.0.3 | 根因整段下载（0–30% 下载进度）；新增 RemoteJobPreparer.prepareStream/AppRemotePreparer.prepareStream，测试转换与 Test 10s demo 走 loopback Range 取 10s 片段；版本升至 1.0.0.3/10003 | 门禁绿 149 测试；仪器 6/6；模拟器真实 B 站 16:51 测试转换 3.4s（无 relay-dl）+ demo 4.08s（-ss 617s）+ 原片正常；APK 校验通过 sha256 53059ace…；release 启动日志 1.0.0.3/10003 | 下次编译前先升到 1.0.0.4 / 10004；用户真机复验 |
| 2026-12-27 | 测试转换起点同步 1.0.0.4 | TestScreen 原片 ExoPlayer seek/播放位置与原「Test start」滑块双向同步（Player.Listener SEEK + 200ms 播放轮询 + 滑块反向 seek），开始转换使用同步起点；版本升至 1.0.0.4/10004 | 门禁绿 149 测试；仪器 6/6；模拟器真实 B 站拖到 08:05→args -ss 485.368→1.2s 出片且首帧为 08:05 内容、无 relay-dl；APK 校验通过 sha256 8162387e…；release 启动日志 1.0.0.4/10004 | 下次编译前先升到 1.0.0.5 / 10005；用户真机复验 |
| 2026-12-27 | 原生手机操作习惯整改 1.0.0.5 | 新增固定 AppTopBar+返回箭头并修双重状态栏 inset；全量 emoji→Material 图标；首页粘贴 trailingIcon/IME Done/默认预设移位；队列卡片去嵌套下拉+原生图标按钮+删除确认+InfoTag；代理弹窗原生下拉+显式保存；测试页图标控制；Tab 返回先回 Queue；修复停止状态仍显二维码；升至 1.0.0.5/10005 | 门禁绿 149 测试；仪器 6/6；模拟器实拍 Home/Settings/Stream/Detail/Test/Proxy 原生样式；APK 校验通过 sha256 a12677ba…；release 启动日志 1.0.0.5/10005 | 下次编译前先升到 1.0.0.6 / 10006；用户真机复验 |
| 2026-12-27 | 删除本地热点+修复个人热点设置直达 1.0.0.6 | 移除 HotspotController/LOHS UI/手工 SSID 密码/NEARBY+CHANGE_WIFI 权限；HotspotGuidance 改为 WIFI_TETHER_SETTINGS→TETHER_SETTINGS→WIRELESS/WIFI + NEW_TASK\|CLEAR_TOP；Stream 页仅两步引导+启动提示；PlatformTest 新引导断言；升至 1.0.0.6/10006 | 门禁绿 149 测试；仪器 6/6；模拟器实测点击按钮直达 Settings$WifiTetherSettingsActivity（Wi-Fi hotspot，旧任务停留 Tether 页仍正确）；APK 权限移除校验/sha256 5376f7f1…；release 启动日志 1.0.0.6/10006 | 下次编译前先升到 1.0.0.7 / 10007；用户真机复验 |
| 2026-12-27 | 3DS 串流修复 1.0.0.7 | 热点 QR 主地址改热点接口优先（NetworkClassifier wlanN/swlan/softap/ap 私网→wlan0→…）+ StreamScreen 每秒 refreshAddresses；buildLocalLibraryItem 保留转换后本地条目并从 MediaStore 输出复制；SessionManager 输出回退 tc_input（3DS 强制编码注 SEI）；/online/enqueue 303 加 HTML meta-refresh/链接兜底；升至 1.0.0.7/10007 | 门禁绿 154 测试；仪器 6/6；模拟器 debug 实测本地转换删 inbox 后仍列 `/player/3`、`cache/library/3.mkv`、live playlist+segment 200 且含 frame-packing=3/setsar=1/2；B 站真实远程 playlist+分片 200；release 1.0.0.7 启动/Stream 页正常；APK 校验通过 sha256 85493e17… | 下次编译前先升到 1.0.0.8 / 10008；用户 3DS 真机复验 QR 扫码/本地+在线播放页 |
| 2026-12-27 | 串流页热点/WiFi IP 分组显示 1.0.0.8 | ServerUiStatus 分组 hotspot/wifi/other 地址；StreamScreen 改为 Hotspot IP、WiFi IP 独立小节+Other IP（有则显示）+未检测到占位；新三语 4 键；AppLogicTest 分组断言；升至 1.0.0.8/10008 | 门禁绿 158 测试；仪器 6/6；模拟器实拍 Stream 页分开显示 Hotspot IP/Wi-Fi IP/Other IP 与地址；APK 校验通过 sha256 3285ae30…；release 1.0.0.8 启动/Stream 页正常 | 下次编译前先升到 1.0.0.9 / 10009；用户真机复验 |
| 2026-12-27 | 所有 IP 全屏宽度二维码 1.0.0.9 | qrTargets() 为全部 addresses 生成 URL；StreamScreen 逐地址显示全屏宽度 QR（FilterQuality.None）+ 类型·接口名 + 二维码内容说明；新增 stream_qr_content 三语；分组 chips 保留；升至 1.0.0.9/10009 | 门禁绿 158 测试；仪器 6/6；模拟器 release 实测两个地址各一 QR，bounds 宽 1080=屏幕全宽，分别标注 `Wi-Fi IP · wlan0`/`Other IP · eth0` 与 URL 内容；APK 校验通过 sha256 7fc63705… | 下次编译前先升到 1.0.0.10 / 10010；用户逐个手机 IP 扫码复验 |
| 2026-12-27 | 修复 3DS QR ECI 兼容 1.0.0.10 | 移除 ZXing CHARACTER_SET=UTF-8（避免 ECI 段导致旧 3DS 相机解码失败），保留 ECC M/MARGIN 4；新增 QR 解码单测；升至 1.0.0.10/10010 | 门禁绿 162 测试；仪器 6/6；单测 512×512 QR 解码回 URL；模拟器 release 实测全屏 QR 显示正常；APK 校验通过 sha256 d069d8c4… | 下次编译前先升到 1.0.0.11 / 10011；用户 3DS 真机扫码复验 |
| 2026-12-27 | 新加在线链接即时播放修复 1.0.0.11 | addUrlToQueue 持久化 RemoteVideo 到 remote_rv_json+ResolveCache；RemoteDetect preResolved 复用；KotlinResolver view API 60s 缓存；LibraryItem.remoteVideo + SessionManager 解析失败回退已存视频；升至 1.0.0.11/10011 | 门禁绿 163 测试；仪器 6/6；新增 resolver 限流回退会话单测；模拟器 release 1.0.0.11 安装启动；APK 校验通过 sha256 7dd66ce2… | 下次编译前先升到 1.0.0.12 / 10012；用户真机新加 B 站链接 3DS 即时复验 |
| 2026-12-27 | 单一自适应二维码 1.0.0.12 | 移除 qrTargets 多 QR 列表；只显示 primaryAddress 单个全宽 QR（默认热点→WiFi→其他），下方类型/接口/URL+切换提示；保留地址 chips 点击切换唯一 QR；新增 stream_qr_switch_hint 三语；升至 1.0.0.12/10012 | 门禁绿 163 测试；仪器 6/6；模拟器 release 实测页面仅 1 个 QR（计数=1，宽 1080 全屏）并有切换提示；APK 校验通过 sha256 e96fdb6f… | 下次编译前先升到 1.0.0.13 / 10013；用户真机复验单 QR 切换 |
| 2026-12-27 | 全幅 SBS 黑边裁剪修复 1.0.0.13 | 新增 fullSbsLetterboxCropNeeded：SBS/SBS_REVERSED 宽高比<3.0 时 scale 前 crop 32:9 有效画面；XcodeParams/Session 传递 cropFullSbsBars；SessionManager 用 probe 或 RemoteVideo/ B站 dimension、buildLibrary 远程补 inputProbe；KotlinResolver 解析 dimension；升至 1.0.0.13/10013 | 门禁绿 165 测试；仪器 6/6；模拟器实测 Gee 视频 spawn 含 crop+scale+setsar+frame-packing，分片 800×240 SAR 1:2 抽帧比例正常；APK 校验通过 sha256 251fdbc9… | 下次编译前先升到 1.0.0.14 / 10014；用户 3DS 真机复验比例 |
| 2026-12-27 | 实际黑边检测修复 1.0.0.14 | 删除宽高比猜测；新增 LetterboxDetect 多帧黑边检测（容忍水印、≥2 帧一致票决）+ SessionManager 采样缓存 + ActiveArea 精确 crop；无黑边不裁/HSBS 不裁；更新测试；升至 1.0.0.14/10014 | 门禁绿 169 测试；仪器 6/6；模拟器实测 Gee 黑边检测得 crop=1280:368:0:176（含 logo 容错）；APK 校验通过 sha256 04b23ffe… | 下次编译前先升到 1.0.0.15 / 10015；用户 3DS 真机复验比例 |
| 2026-12-27 | 首页与下拉框手机化 1.0.0.15 | DropdownSelect 改底部 ModalBottomSheet 单选；删首页顶部 URL 输入/Proxy/队列标题；操作按钮行左粘贴视频网址右添加视频；粘贴网址 AlertDialog（输入+粘贴+添加+取消，解析中禁用，clearUrlError）；代理入口移至设置；更新三语文案/文档；升至 1.0.0.15/10015 | 门禁绿 169 测试；仪器 6/6；模拟器 release 1.0.0.15 实测首页无输入框/标题、底部抽屉 7 项、粘贴弹窗控件齐全；APK zipalign -P16/签名通过；sha256 fdfab90d… | 下次编译前先升到 1.0.0.16 / 10016；用户真机复验 |
| 2026-12-27 | 首页卡片左滑/顶栏精简 1.0.0.16 | 删底栏开始转换/清除已完成；卡片左滑露出设置+删除、长按左滑引导、移除卡片删除图标；Queued 去状态文案+开始按钮右置顶部行；顶栏删三点菜单并放紧凑默认输出选择器；自动检测标签改自动识别（SBS 3D/2D/HSBS/OU/HOU）；升 1.0.0.16/10016 | 门禁绿 169 测试；仪器 6/6；模拟器 release 实测顶栏默认输出底部抽屉、卡片开始按钮最右/无队列文案/自动识别（SBS 3D）、左滑与长按引导/删除确认；APK zipalign -P16/签名通过 sha256 09d6ba17… | 下次编译前先升到 1.0.0.17 / 10017；用户真机复验 |
| 2026-12-27 | 卡片格式+左滑恢复 1.0.0.17 | 卡片显示输入/输出格式（有效解析值，新增 output3dLabel）；左滑单张展开、点其他卡片/空白收起、长按按住左滑松手即恢复（awaitEachGesture 重写）；升 1.0.0.17/10017 | 门禁绿 169 测试；仪器 6/6；模拟器 release 实测卡片输入/输出格式、左滑点空白/他卡恢复、长按 DOWN 露出/UP 立即恢复、设置/删除动作正常；APK zipalign -P16/签名通过 sha256 7454fdc5… | 下次编译前先升到 1.0.0.18 / 10018；用户真机复验 |
| 2026-12-27 | 串流页生命周期+重排 1.0.0.18 | StreamServerService START_NOT_STICKY + onTaskRemoved 停服；MainActivity finish 停服；移除自动恢复；根页 Back finish；服务器卡精简（状态+按钮/地址+复制）；删切换二维码提示；使用说明单卡结构化；升 1.0.0.18/10018 | 门禁绿 169 测试；仪器 6/6；模拟器 release 实测启动健康 200→退出后拒绝/服务消失→重进已停止且不自动恢复；运行界面紧凑重排；APK zipalign -P16/签名通过 sha256 2b093d9e… | 下次编译前先升到 1.0.0.19 / 10019；用户真机复验 |
| 2026-12-27 | 卡片格式链+2D不转3D+地址竖排 1.0.0.19 | 删输入/输出格式文案，卡片显示 自动（2D/3D SBS/3D HSBS）-> 3DS 2D/SBS；resolveOutput3d/Job/Queue/CommandBuilder 对 2D 恒 Mono2D 且禁 3D 元数据；详情仅立体显示输出3D；串流二维码地址列表改单列多行；升 1.0.0.19/10019 | 门禁绿 170 测试；仪器 6/6；模拟器 release 实测 Gee 自动（3D SBS）->3DS SBS、本地 2D 自动（2D）->3DS 2D 且转换产物 800×240 无 stereo_mode；串流地址 chips 单列多行；APK zipalign -P16/签名通过 sha256 d1e01c1e… | 下次编译前先升到 1.0.0.20 / 10020；用户真机复验 |
| 2026-12-28 | 卡片按钮文案+去重试 1.0.0.20 | start 键改 Convert/转换/変換；Queued/Failed/Cancelled 统一用最右「转换」按钮（startJob）；删卡片重试行，失败红字/取消提示保留；升 1.0.0.20/10020 | 门禁绿 170 测试；仪器 6/6；模拟器 release 实测卡片「转换」按钮、FAILED 卡显示红字失败提示+转换按钮且无重试；APK zipalign -P16/签名通过 sha256 0c15dede… | 下次编译前先升到 1.0.0.21 / 10021；用户真机复验 |
| 2026-12-28 | 详情 3D 设置重构 1.0.0.21 | 独立原视频格式卡（自动状态/手动覆盖/重新自动识别含远程 forceRefresh）；输出格式联动去重（2D固定2D；SBS预设仅SBS/2D；3D Converter全格式；无重复Auto；跟随/手动/恢复默认；换预设重置auto）；移除详情重复Retry；升1.0.0.21/10021 | 门禁绿 171 测试；仪器 6/6；模拟器 release 实测输入手动/自动切换与重测、输出选项仅3DS SBS/3DS 2D、2D任务固定3DS 2D无下拉、摘要联动；APK zipalign -P16/签名通过 sha256 682e5b42… | 下次编译前先升到 1.0.0.22 / 10022；用户真机复验 |
| 2026-12-28 | 卡片副标题精简+详情按钮 1.0.0.22 | 首页卡片删 预设·大小 副标题行；详情移除输出预设下拉；远程底部按来源 Open YouTube/Bilibili + 新增复制网址按钮，去掉输入卡重复复制链接；升 1.0.0.22/10022 | 门禁绿 171 测试；仪器 6/6；模拟器 release 实测首页无 3DS(SBS3D)·0B 行、详情无输出预设、底部打开 Bilibili/复制网址正常；APK zipalign -P16/签名通过 sha256 a2e850ae… | 下次编译前先升到 1.0.0.23 / 10023；用户真机复验 |
| 2026-12-28 | 补全回归测试（test-only） | 新增 AppLogic 断言、StreamLifecycleTest 4 项、QueueControllerTest 2 项、UiRegressionTest Compose 仪器 5 项（首页/左滑/长按/详情联动/串流布局）；docs/10 更新 | JVM 门禁全绿 195 次；仪器 11/11 PASSED；未改生产代码/未重建 APK（最新交付 1.0.0.22） | 下次发版按 1.0.0.23 递增并重跑全量门禁 |
| 2026-12-28 | 核心覆盖率≥90%（test-only） | 新增 KotlinResolverTest、SubtitlePipelineTest、DataSupportTest、PlatformProcessAndMiscTest、MediaStoreModernTest、ApkInstallerTest、ModelCoverageTest；扩展 QueueController/Server/Maintenance 测试；docs/10 记实测基线 | `core:*` 行覆盖 91.67% 各模块 ≥90%（model 98.86/engine 90.89/data 90.78/platform 90.50/relay 94.72/server 90.08/update 91.88）；门禁 279 次 0 失败；仪器 11/11；未改生产代码/未重建 APK（仍 1.0.0.22） | 下次发版按 1.0.0.23 递增并重跑全量门禁 |
| 2026-12-28 | 开源仓库/许可/SEO/CI 发布 1.0.0.23 | Apache-2.0 LICENSE/NOTICE/THIRD_PARTY；三语 README+FAQ+llms+site（JSON-LD/robots/sitemap）；CI/Release/Pages 工作流；About 许可与链接；版本 1.0.0.23/10023；公共仓库 terry2010/retrovid-android | 本地门禁+构建成功；CI run 52229983768 绿（7m18s）；Release v1.0.0.23 run 52231001310 绿（5m2s），资产 SHA256SUMS/签名/zipalign/versionName 核验通过（sideload sha 5d28826cd006…）；Pages en/zh/ja/robots/sitemap/llms 200 | 下次发布递增 1.0.0.24/10024 并推送 v1.0.0.24 标签 |
| 2026-12-28 | README GEO/AEO 修复 + PC/Android 互链（docs） | Android/Desktop 三语 README 互推与对比表、实体消歧、绝对链接、事实修正、FAQ 速答；llms.txt/FAQ/site（en/zh/ja + JSON-LD sameAs/FAQPage）；两仓 GitHub description/topics | README/site 链接与 JSON-LD 校验通过；无生产代码/APK 变更（版本保持 1.0.0.23）；推送主分支 | 观察 Actions CI/Pages 部署与页面 200 可达 |
| 2026-12-28 | B站3DS画质+YouTube VPN修复 1.0.0.24 | B站解析改 DASH 1080P AVC + try_look + fps/真实宽高 + 桌面UA（CDN 403 根修），回退 durl；远程 fps 缺省用 probe；N3DS 档 veryfast/CRF19 + preset 字段 + cache a2；YouTube 改 ANDROID_VR InnerTube + compactVideoRenderer 搜索；升 1.0.0.24/10024；release notes/docs/site/CITATION 更新 | 全量门禁绿（JVM+detekt+ktlint+lint）；仪器 11/11；live probe B站 1920×1080/30fps+桥1024B Ok、YouTube 480p+桥1024B Ok+search 2；APK zipalign -P16/签名/版本通过，sideload sha256 8092e368… | 交付用户手机/3DS 实测；如需发布再推送 v1.0.0.24 标签 |
| 2026-12-28 | 本地交付规则 | 用户裁决本地测试不编译 play 版；删除 dist 1.0.0.24 play APK；AGENTS 交付规则写明本地只编 sideloadRelease（play 仅 CI 发布构建） | docs/AGENTS 更新；dist 仅保留 1.0.0.24 sideload；无代码/版本变更 | 后续本地只跑 `:app:assembleSideloadRelease` |
| 2026-12-28 | 粘贴弹窗+卡片选项+YouTube误报修复 1.0.0.25 | 粘贴仅填平台视频链接/清空按钮/重开为空/粘贴左下同行；卡片格式+音频+字幕 chips 底部选择器+右下测试转换按钮；YouTube 改 VISIONOS+visitorData 重试 + VERIFICATION_REQUIRED 专用错误（不再把 bot check 报成地区/年龄）；升 1.0.0.25/10025；release notes/docs/site/CITATION 更新 | 全量 JVM 门禁绿；仪器 13/13（含 2 新 UI 用例）；live hjWq65eqlFg 解析+桥1024B Ok、B站仍1080p/30fps；APK 仅 sideload，zipalign -P16/签名/版本通过 sha256 6c19a4aa… | 交付用户手机实测；如需发布再推送 v1.0.0.25 标签 |
| 2026-12-28 | 提交推送并发布 1.0.1 | 版本 1.0.1 / 10026；新增 release-notes/v1.0.1.md（三语汇总 1.0.0.24 B站1080p/3DS veryfast CRF19、1.0.0.25 粘贴弹窗/卡片选项/测试转换按钮/YouTube VISIONOS+visitorData）；site/CITATION 同步；本地仅构建 sideload APK 校验通过 | 本地 JVM/静态/构建门禁 SUCCESSFUL；APK 30,476,150 bytes sha256 31ac5365…，zipalign/签名/aapt2 1.0.1 通过 | git commit/push main + tag v1.0.1，等待并验证 GitHub Actions CI/Release/Pages 与发布资产 |
| 2026-12-28 | v1.0.1 发布验证 | GitHub Release v1.0.1 run 52285139232 success（8m59s）；Android CI 52285134683 / Pages 52285134617 均 success；下载 release 资产校验 SHA256SUMS/签名/zipalign/aapt2（1.0.1/10026）全通过；线上站 version=1.0.1 | release 资产 sha256：sideload `c49acbc9…`、play `3d97ee54…`；本地 sideload sha `31ac5365…` | 交付用户使用最终 GitHub Release 资产 |
| 2026-12-28 | 视频卡片排版修复 1.0.1.1 | 删 FlowRow 改固定两行等宽：格式行（原片 chip weight1 + 箭头 + 目标 chip weight1）+ 音频/字幕行（各 weight1）；OptionChip 改 Surface+clickable 紧凑 padding 10×6、文本 weight1 ellipsis；UiRegressionTest 加同行/不重叠/箭头居中/次行下方几何断言；升 1.0.1.1/10027 | 仪器 13/13 PASSED（新增几何锁）；全量 JVM+detekt+ktlint+lint BUILD SUCCESSFUL；APK zipalign -P16/签名/aapt2 1.0.1.1/10027 通过 | 交付用户手机验收 |
| 2026-12-28 | 提交推送 1.0.1.1 并由 ui-taste 重设计 UI 1.0.1.2 | 用户要求先提交推送再重设计；`2b48053` push origin main；初版暖奶油+柿橙被用户否掉（"黄不唧唧"）→ 改中性冷灰 Professional Slate + 单一 Cobalt（浅 #2563EB/深 #7AAEFF，全 M3 角色显式）；Theme Typography/Shapes、AppCard、SectionTitle 强调条、PickerSheet、OptionChip、StatusPill；首页空态/卡片/URL 弹窗、JobDetail、Settings 分组卡、Stream 服务器/QR/说明、Test 页重构；SystemBarsAppearance 同步深色状态栏图标；用图片工具生成目标稿失败（余额为空）已记录不宣称 1:1 | 全量 ktlintCheck/detekt/lint/test/:app:assembleSideloadRelease SUCCESSFUL；connectedSideloadDebugAndroidTest 13/13 PASSED；模拟器 1080×2400 实测浅/深首页、详情、设置、串流截图；APK zipalign -P16/签名/aapt2 1.0.1.2/10028 通过 sha256 42e513eb…；docs/08/ledger/release-notes/site/CITATION 同步 | 交付用户手机验收（本地重设计改动尚未 commit/push） |
| 2026-12-28 | 安卓更新链路+专用端点对接 1.0.1.3 | 客户端 `UPDATE_ENDPOINT`/`UpdateProtocol.ENDPOINT` 改 `api-site.zhuikan.com/retrovid/android/v1/check`；`releasePageMatchesVersion` 改 `terry2010/retrovid-android` 仓；修复 `assetUrl` 为 `/releases/download/<tag>/<asset>`；`pickAndroidAsset` 排除 play APK；`release.yml` 新增 publish_update_api.sh 推送（secret RETROVID_PUBLISH_TOKEN）；新增 release-notes/v1.0.1.3.md（三语 marker）；同步 zhuikan-api Android 端点/独立表（与 PC 同款 CI 推送逻辑，无定时抓取）与 zhuikan.net 报表统计 | 全量 ktlintCheck/detekt/lint/test/:app:assembleSideloadRelease SUCCESSFUL；connectedSideloadDebugAndroidTest 13/13；跨栈本地 uvicorn：publish 脚本→check 返回 1.0.1.3 三语公告+APK assets，Kotlin UpdateProtocol.checkOnce 实连验签 sig_ok=1、assetUrl/pickAndroidAsset 断言通过；APK zipalign -P16/签名/aapt2 1.0.1.3/10029 通过 sha256 99d21080… | 交付用户手机验收（本地改动尚未 commit/push） |
| 2026-12-28 | 发布 1.1.0（UI 重设计 + 更新链路） | 版本 1.1.0/10030；汇总 1.0.1.1 卡片排版修复、1.0.1.2 专业石板灰钴蓝全局 UI 重设计、1.0.1.3 更新专用端点/URL 校验/下载地址/排除 play APK/安装统计；新增 release-notes/v1.1.0.md 三语 marker；site/CITATION/docs 同步 1.1.0；API 端点+独立统计与 zhuikan.net 报表改动一并推送 | 全量 ktlintCheck/detekt/lint/test/:app:assembleSideloadRelease SUCCESSFUL；APK 30,474,874 bytes sha256 84620726…；zipalign -P16/签名/aapt2 1.1.0/10030 通过；待 push/tag 后核验 GitHub Release/CI/Pages 与线上更新 API | 推送三仓并发布 GitHub Release v1.1.0；用户在 retrovid-android 仓库配置 RETROVID_PUBLISH_TOKEN secret 使 release CI 自动发布到安卓更新 API |
| 2026-12-28 | 发布 1.1.0 并核验 GitHub Release | push 三仓：zhuikan-api `b380369`、zhuikan.net `0815437`、retrovid-android `5bf5549` + tag `v1.1.0`；Android release run 首轮因 Maven Central 429 失败，重跑 52321690063 success 5m29s；Android CI 52321683405 success、Pages 52321683680 success；线上 API `/retrovid/android/v1/check` 已自动部署返回 `no release published yet`；发版 publish 步骤因 Android 仓库无 `RETROVID_PUBLISH_TOKEN` secret 跳过（PUSH_TOKEN 为空） | release 资产 sha256 已验证（sideload `0ac6572d…`、play `e0085c41…`）、zipalign -P16/签名/aapt2 1.1.0/10030 通过；线上站 softwareVersion=1.1.0；本地 sideload sha256 `84620726…` | 用户在 Android 仓库配置 secret RETROVID_PUBLISH_TOKEN 后重跑 release workflow 完成更新 API 发布 |
| 2026-12-28 | v1.1.0 更新 API 发布成功 | 用户更新 VPS `.env` 的 `ZK_RETROVID_PUBLISH_TOKEN` 并重启；GitHub 两仓 secret 同步新 token；重跑 run 52321690063 success（5m57s），publish 日志 `✅ 安卓更新 API 已发布`；线上 Android check 返回 latest 1.1.0 + 三语公告 + `RetroVid-1.1.0-android.apk`/play APK sha256；重新下载 Release 资产 `shasum -c` OK，哈希与 API 一致；PC 接口仍返回 1.2.2 正常 | 重跑最终资产 sha256：sideload `9530bd66…`、play `4a430981…`；本地 dist 仍为 `84620726…`（本地构建独立哈希） | v1.1.0 发布完成；后续发版直接由 CI publish |

| 2026-12-29 | stringers 设计原则 UI 整理（本地开发版 1.1.0.3） | 依据 stringers craft-floor + Linear/Letterboxd/Criterion 分析落地：Theme 降低 CJK 标题字重/字号、新增 `tabular` 等宽数字与 `hairline`、圆角层级收拢（卡 18/弹层 24）；Common `SectionTitle` 去掉蓝色竖条改弱化标签+发丝线并支持尾部动作，新增 `StatusDot`/`Hairline`/`PropertyChip`，`OptionChip` 48dp 触控目标，`PickerSheet`/下拉/卡片简化；Home 空态去彩色大图标改中性圆环+tagline+主 CTA/次按钮，任务卡去彩色图标块、状态焦点收敛为小点/低面积容器、完成触觉反馈、自定义左滑尊重系统减弱动效；MainUi 顶栏/导航选中态降强调面积；Detail 顶部状态点+格式属性 chips+运行进度大数字，输入/输出/预设元数据由多张卡片改为细线表/plain 分区，底部动作保留；Settings 组内行发丝线、预设管理去重复卡片改列表行；Stream 状态点用语义绿/灰、Now Playing 改细线列表行；Test 时间/百分比等宽数字 | 全量 `ktlintCheck detekt lint test :app:assembleSideloadRelease` BUILD SUCCESSFUL；`connectedSideloadDebugAndroidTest` 14/14 PASSED；APK 30,475,822 bytes sha256 `ff2fdc96…`，zipalign -P16/签名（f989f7da…）/aapt2 1.1.0.3/10033 通过 | 交付本地开发版 APK 给用户验收；未经确认不发版，每版交付即本地 commit |

| 2026-12-29 | 修复左滑半途松手闪动重影（本地开发版 1.1.0.4） | 根因：卡片 offsetX 存在两条独立动画路径（`settleOffset` 与 `LaunchedEffect(revealedJobId)` 各起一次 `animate`），释放/收起竞态会取消重启互相抢写 `offsetX` 造成反复闪动；修复：新增 `targetOffset` 目标状态，所有动画只走 `settleOffset`（取消旧 job+同一目标去重），`LaunchedEffect` 仅在外部收起且无拖动/无在途目标时调用同一入口，pointerInput 增加 `draggingActive` + finally 清理，拖动中同步 targetOffset；新增 `partialSwipeSettlesBackCleanlyAndFullSwipeStillOpens` Compose 仪器回归测试 | 全量 `ktlintCheck detekt lint test :app:assembleSideloadRelease` BUILD SUCCESSFUL；`connectedSideloadDebugAndroidTest` 15/15 PASSED；APK 30,476,970 bytes sha256 `0f6a3fc9…`，zipalign -P16/签名（f989f7da…）/aapt2 1.1.0.4/10034 通过 | 交付本地开发版 APK 给用户验收；PC 端 UI 评估见文档/回复（已有自定义设计系统，无需整体重做） |

| 2026-12-29 | 根治慢速左拖高频抖动（本地开发版 1.1.0.5） | 根因：`pointerInput` 挂在随 `offsetX` 平移的 `AppCard` 上，慢速拖动时手指在节点局部坐标系中的位置被卡片自身位移反向改写，`dx = position.x - lastX` 形成正反馈 → 卡片来回高频抖动（快速滑动/测试注入因事件成批到达未暴露）；修复：把 `pointerInput` 迁到静止外层 `Box`（`AppCard` 只保留 offset），并对外露动作面板区域跳过手势交由按钮处理；保留 1.1.0.4 单一动画入口/targetOffset 防重影修复 | 全量 `ktlintCheck detekt lint test :app:assembleSideloadRelease` BUILD SUCCESSFUL；`connectedSideloadDebugAndroidTest` 15/15 PASSED；APK 30,477,342 bytes sha256 `b3f2b9b2…`，zipalign -P16/签名（f989f7da…）/aapt2 1.1.0.5/10035 通过 | 交付本地开发版 APK 给用户验收慢速拖动；未经确认不发版 |

| 2026-12-29 | 发布 1.2.0 准备（用户明确批准） | 版本 `1.2.0/10036`；新增 `release-notes/v1.2.0.md` 三语 announcement marker/安装说明（内容：美化 App 界面 + 修复测试中发现的问题）；更新 `site/` 三语 JSON-LD `softwareVersion=1.2.0` 与 `CITATION.cff version=1.2.0`；汇总 1.1.0.1–1.1.0.5 变更（2D 检测落定、粘贴/分享链接预填、矢量格式箭头、stringers 风格 UI 整理、左滑抖动/重影修复） | 本地 `ktlintCheck detekt lint test :app:assembleSideloadRelease` BUILD SUCCESSFUL；`connectedSideloadDebugAndroidTest` 15/15 PASSED；本地 APK 30,477,250 bytes sha256 `35c52b76…`，zipalign -P16/签名（f989f7da…）/aapt2 1.2.0/10036 通过 | 本地 commit → push main + tag v1.2.0；核验 CI/Release/Pages/更新 API |

## 4. M0/M1–M5 任务勾选（与 `docs/11-roadmap.md` 同步）

> 状态：`[ ]` 未开始 / `[~]` 进行中 / `[x]` 完成（必须在流水里有验证证据）。

### M0 环境与 Spike
- [x] 工具链安装（stable NDK、cmdline-tools、arm64 镜像/AVD、autotools/meson/ninja 或容器）
- [x] S0-01 ffmpeg 交叉编译与可执行（`libffmpeg.so`/`libffprobe.so`）
- [x] S0-02 16KB 对齐与打包/模拟器验证
- [x] S0-03 libass 中文烧录/fontconfig
- [~] S0-04 FGS/保活 + VPN/热点/LOHS 真机矩阵（模拟器 FGS mediaProcessing/specialUse、通知取消、热点权限/降级通过；真机 VPN/LOHS 待手工）
- [x] S0-05 在线解析器原型 A/B
- [x] S0-06 更新协议服务端联调准备（mock）
- [x] S0-07 存储/MediaStore 原语
- [x] S0-08 APK 自更新安装器原型（代码/模拟器测试，不装用户手机）
- [x] S0-09 Media3 预览探针
- [x] S0-10 工程脚手架与 CI/门禁骨架（release 可构建）

### M1–M5
- [x] M1 引擎+队列+基础 UI+存储（T1-01..T1-13）
- [x] M2 3D/字幕进阶+预览/测试转换（T2-01..T2-09）
- [x] M3 局域网串流（T3-01..T3-09, 含 E-28 热点引导）
- [x] M4 在线中继（T4-01..T4-10）
- [x] M5 更新/打磨/发布（T5-01..T5-10）
- [x] 最终交付：签名 `sideloadRelease` APK → `dist/RetroVid-<version>-android.apk` + sha256 + 报告（不安装）

