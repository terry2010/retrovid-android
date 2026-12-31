# RetroVid Android APK / 自有代码审计报告（v1.3.0 / 修复于 v1.3.0.1–1.3.0.2）

> 范围：仅审计**自身代码**（`app` + `core:model/engine/relay/update/data/platform/server` 共 8 模块 Kotlin + Android 资源/Manifest/Gradle 配置/打包与签名结构）。**不审计第三方库**（AndroidX/Compose/Ktor/OkHttp/Media3/ZXing 等）与 FFmpeg/ffprobe 原生源码（仅检查 ELF 头/对齐/动态依赖）。
> 基线 APK：已发布 `RetroVid-1.3.0-android.apk`（sha256 `8a1defd3…`）；修复交付：`RetroVid-1.3.0.2-android.apk`（sha256 `cc51098a…`）。

## 1. 审计方法
- 逐文件源码审阅（核心安全/数据/网络/进程/服务/更新/分享/字幕/预设/队列/串流/服务器/Resolvers/Pages）+ 全库危险模式扫描（`ProcessBuilder`/`Intent`/`PendingIntent`/`File`/`readText`/`readBytes`/`copyTo`/`canonicalPath`/`queryParameter`/`!!` 等）。
- 成品 APK：`aapt2 dump badging/xmltree`、`apksigner verify --verbose`、`zipalign -c -P 16`、解包检查 `classes.dex`/`lib`/`META-INF`/资源、NDK `llvm-readelf` 检查 LOAD 对齐/BIND_NOW/TEXTREL/NEEDED。
- 回归测试：新增/扩展单测 + `connectedSideloadDebugAndroidTest` 20/20。

## 2. 发现并修复的问题

### v1.3.0.1 首轮审计（高危/中危）
| 级别 | 问题 | 修复 | 回归锁 |
|---|---|---|---|
| 高 | `OutputShareProvider` 将 `target`/`mime` 放在分享 URI query 中，获 URI 授权的应用可改写 query 借 RetroVid 身份读取任意 content/file URI（confused deputy） | 进程内 32 位随机 token + 有界 LRU(32) 映射保存 target/mime；URI `v/<token>/<safeName>`；忽略所有 query；`openFile` 严格 `mode == "r"` | `AppLogicTest.outputShareProviderUriCarriesRealFilenameForOemSharesheets`（无 query/不可篡改） |
| 中 | API 26–32 上 `ApkInstaller` 动态结果广播可被外部伪造 `EXTRA_INTENT`，借 RetroVid 身份 `startActivity` / 授予 URI | 每次安装生成随机 nonce 写入 mutable `PendingIntent` base intent，接收器校验 action + nonce（API 33+ 同时 `RECEIVER_NOT_EXPORTED`） | `ApkInstallerTest.validationPermissionInstallCallbackAndFallbackFailure`（伪造/错误 nonce 被忽略） |
| 低 | `/diag/hls/{seg}` canonical 路径前缀无分隔符边界 | 改为 `root.canonicalPath + File.separator` | 既有 `LanServerIntegrationTest` 路径穿越用例 |
| 加固 | Release APK 仅 v2 签名 | 启用 APK Signature Scheme v3 | `apksigner` 复验 v2+v3 |

### v1.3.0.2 全面审计（自有代码）
| 级别 | 问题 | 修复 | 回归锁 |
|---|---|---|---|
| 高 | `UpstreamBridge` 桥接 key 为递增数字（1,2,3…），本机任意 App 扫描 `127.0.0.1` 端口即可猜测 `/relay/up/{key}` 借 RetroVid 代理/headers 取远端流 | key 改为 128-bit 随机 UUID token，并保持幂等注册 | `RelayTest.bridgeReadsAcrossWindows…`（key 长度/非数字断言） |
| 高 | `UpstreamBridge` 不校验上游 `Content-Range`；上游忽略 `Range` 返回 200 时按窗口起始位置当作请求偏移 → 重复/错位数据与无限重复流；`bytes=-N` 后缀范围按 0 处理 | 解析/校验 `Content-Range` start；206 start 必须匹配请求 start；200 且 start>0 或实体大于单窗口时 fail closed（`upstream ignored Range`）；支持后缀范围（先探测 total）；修复 `readAll` 上限重复计数 | `RelayTest.bridgeHonoursClientRangeAnd416AndUpstreamErrors`（后缀 100B）、`bridgeRejectsUpstreamIgnoringRangeAndAcceptsSmallFullResponse` |
| 中 | `LoopbackBridgeServer` 每连接无限开线程且 `readLine` 无长度/头数量上限，本机恶意应用可打爆线程/内存 | 16 并发 Semaphore；请求行/头行 8KB 上限；头 ≤64 行；超限关闭连接；路径 key 长度上限 | 既有 `AppLogicTest` RemoteDetect 集成用例 |
| 中 | `RealProcessSupervisor` 的 `capture`/`captureBytes`/`run` 直接 wait 底层 `Process` 而未走 `RealManagedProcess.waitFor()`，导致 `ChildPidRegistry.known` 永不回收（内存泄漏 + pid 复用后子进程发现失效） | 新增 `reapIfExited()`；所有路径结束后统一 `waitFor()`/`reapIfExited()` 触发 `onReaped` 移除已知 pid | 既有进程测试 + 代码路径统一 |
| 中 | `KotlinResolver` 所有 HTTP 响应 `body.string()` 无上限（恶意/异常大响应可 OOM）；B 站 API URL 直接拼接 `vid/cid` 未编码 | 统一 `readBodyCapped`（JSON 4 MiB、字幕 8 MiB）；`urlEnc()` 编码 bilibili `bvid/avid/cid` 参数；`biliShortCache` 上限 64 | `KotlinResolverTest`（全部既有解析用例） |
| 中 | `UpdateProtocol.checkOnce` 先 `body.string()` 再检查 16KB 上限（超限响应已整包进内存） | 流式读取到 `RESPONSE_CAP+1` 即拒绝；优先检查 Content-Length | `UpdateTest.httpCheckOnceAndDownloader`（超限响应返回 null） |
| 中 | 外部字幕/平台字幕/字幕文件路径 `readBytes` 无上限；外部字幕导入 `copyTo` 无上限；预设导入 `readBytes` 无上限 | 新增 `MAX_SUBTITLE_FILE_BYTES=16MiB` / `MAX_PRESET_FILE_BYTES=512KiB`；`SubtitlePipeline`/`AppContainer` 读取与复制上限；`PresetRegistry` 加载上限 + 原子写入（tmp+rename） | `DataSupportTest.presetImportRejectsOversizedPayloadAndSanitizeSettingsClamps` + 既有 `SubtitlePipelineTest` |
| 中 | 导入视频/字幕/库输出缓存复制无磁盘余量循环检查；导入失败残留 inbox 目录 | 新增 `copyStreamLimited` 周期检查可用空间（8MiB 步进预留 8–64MiB）；失败删除未入队 inbox；`ensureOutputCopy` 流式上限+余量；`deleteDemoFile`/demo 清理限制在 `cache/demo/` 内 | 既有导入/发布/队列测试 |
| 中 | ASS 样式颜色字段直接拼入 `Style:` 行，恶意预设/覆写含换行可注入额外 ASS 行；字号/边距/描边无界；`sanitizeFontName` 未滤控制字符 | `sanitizeColor` 仅接受 `^&H[0-9A-Fa-f]{1,8}&?$`（非法回退默认色）；字号 1–512、边距 0–4096、描边 0–100；过滤控制字符 | `SubtitleTest.assGenerationStyleLayoutAndEscaping`（注入用例） |
| 中 | `QueueController.handleServiceTimeout()` 在无运行任务时也置位 `interruptedByTimeout`，污染下一次用户取消（被误记为“超时中断”而非 CANCELLED） | 仅在当前 RUNNING 任务上置位并持久化，否则清除；专门回归 | `QueueControllerTest.timeoutWhileIdleDoesNotMisclassifyNextManualCancel` |
| 低 | `QueueController` inbox/demo 路径前缀检查缺分隔符边界；demo 清理未限制目录 | 统一 `+ File.separator` 边界；demo 输出仅允许删除 `cache/demo/` 内文件 | 既有队列清理测试 |
| 低 | `SettingsRepository.decode` 不校验 `lanPort`/`streamCacheCapBytes`，损坏/异常值可传入 Ktor 绑定或清理逻辑 | 读取/保存/更新统一 clamp：非法端口回退 8741，缓存上限 64MiB–64GiB | `DataSupportTest…SanitizeSettingsClamps` |
| 低 | `UpdateController.retryInstall` 权限返回后直接用缓存 APK 安装（未复验 sha256，且在主线程执行安装）；`openReleaseInBrowser` 兜底指向桌面仓库 | 安装前 IO 线程重算 sha256 比对 API 摘要，失配删除并重下；安装移到 IO 线程；兜底 URL 改 `retrovid-android/releases` | 既有更新控制器测试（编译/行为保持） |
| 低 | `LanServer` 搜索参数 `q` 无长度上限；`openBrowser` 不限制 URL scheme；`ensureOutputCopy` 扩展名来自 DB 未过滤 | `q` 限 200 字符；`openBrowser` 仅允许 http/https；扩展名仅 `[A-Za-z0-9]{1,8}` 否则 `mp4` | 既有 LanServer/Common 测试 |

## 3. 检查通过项
- **Manifest/权限/组件**：minSdk 26 / target 36；仅必要权限（含 sideload 专属 `REQUEST_INSTALL_PACKAGES`）；业务 Activity/Service/Provider 仅 `MainActivity` 按需 exported；`ProfileInstallReceiver` 受 `DUMP` 权限保护；`usesCleartextTraffic=false` 仅放行 127.0.0.1/localhost；备份仅 `install_id.txt` 且 device-transfer 全排除；`extractNativeLibs=true` 与 legacy packaging 匹配 ffmpeg 可执行需求。
- **签名/打包**：v2+v3 签名、证书 `f989f7da…`、`zipalign -P16` 通过；4 个 `.so` LOAD `p_align` 均 ≥0x4000，PIE/BIND_NOW，无 TEXTREL，无 openssl NEEDED；`META-INF/version-control-info.textproto` 仅含构建 revision，无密钥；keystore/keystore.properties 未入库。
- **UI/HTML**：3DS 页面所有外部字符串经 `esc`/`escJs`/`urlenc`；`onclick` 秒数为整数；LAN 响应文本 ASCII 化；文件名/标题均转义。
- **明文/密钥**：代码中仅公开客户端常量（YouTube InnerTube 公开 key、B 站 UA/公开 API、更新统计 HMAC key 为公开报表签名非机密）；无硬编码账号/令牌/私钥。

## 4. 未覆盖/残余说明
- 第三方库源码与 FFmpeg/ffprobe 原生源码不在本次范围（仅成品 ELF 属性/对齐/依赖检查）。
- 真机/掌机（New 3DS/Vita/PSP）实机行为与 OEM 后台策略、实体机自更新安装仍需用户手工验收。
- 二维码 `MARGIN=0` 为用户指定贴边设计，ZXing 解码单测通过但 3DS 相机实机扫码未本轮复验。
- 审计为黑盒 + 源码审阅 + 定向 fuzz/回归锁，非形式化证明；后续新增网络/文件/Intent 边界代码须沿用本报告模式并补测试。
