# 09 · Android 平台集成

> 本文覆盖 Android 独有的一切：版本/ABI/权限、存储（SAF/MediaStore）、前台服务类型与超时、保活与电池、进程死亡、通知、Intent 分享、自更新安装、崩溃日志、字体与原生库。桌面没有对应物的部分标注「Android 新增」。
> 标 **[spike]** 的条目在 M0 真机/模拟器验证后回填结论（见 11 / 12）。

## 1. 平台基线

| 项 | 值 | 说明 |
|---|---|---|
| `minSdk` | 26（Android 8.0） | 通知渠道、`Os.kill`、SAF/DocumentFile、FGS 基础 |
| `targetSdk` / `compileSdk` | 36（Android 16） | Android 14/15/16 行为全适用；每次升 target 审查行为变更清单 |
| ABI | `arm64-v8a`（发布 + 本机 Apple Silicon 模拟器）；`x86_64` 仅 Linux CI 调试模拟器 | 16KB 页兼容（§7）；本机 M4/arm64 模拟器只能跑 arm64-v8a 镜像（x86_64 无硬件加速） |
| 设备形态 | 手机（竖屏主）、折叠屏/平板（自适应）、无 TV 专用 UI | |
| 版本矩阵验证 | API 26/28（旧存储回退）、29（scoped storage 起点）、33（通知权限）、34（FGS 类型强制）、35（FGS 超时/16KB）、36 | 真机或 Gradle Managed Devices；真机至少一台 Android 12+ 与一台 Android 15+ |
| 桌面/平板/模拟器 | 真机为主；本机用 arm64-v8a 系统镜像调试（16KB 页验证用 `system-images;android-36;google_apis_ps16k;arm64-v8a`）；x86_64 仅 Linux KVM CI | 本机环境见 03 §7.1 |

## 2. 权限清单（Manifest 目标形态）

```xml
<!-- 网络与局域网 -->
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />

<!-- 前台服务（按 targetSdk 34+ 强制声明类型） -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />

<!-- v1.0.0.6 起：本地热点功能已移除，不再使用 CHANGE_WIFI_STATE / NEARBY_WIFI_DEVICES -->
<uses-permission android:name="android.permission.CHANGE_WIFI_STATE" />
<uses-permission android:name="android.permission.NEARBY_WIFI_DEVICES"
                 android:usesPermissionFlags="neverForLocation" />

<!-- 仅运行期需要（保活） -->
<uses-permission android:name="android.permission.WAKE_LOCK" />

<!-- 自更新安装（仅发布 sideload flavor；play flavor 已停止发布） -->
<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />

<!-- 运行时权限：仅通知（API 33+ 请求） -->
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<!-- API 26–28 旧机型保存到公共 Movies 的回退（maxSdkVersion=28；运行时请求） -->
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE"
                 android:maxSdkVersion="28" />
```

**不申请**：`READ_EXTERNAL_STORAGE`/`READ_MEDIA_VIDEO`（SAF 选文件即可，无需全库读取权限）、位置权限（`ACCESS_FINE_LOCATION` 不申请）、`NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE`（本地热点功能已于 v1.0.0.6 移除，见 §10）、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（用引导跳系统设置，Play 政策更安全）、`QUERY_ALL_PACKAGES`、任何设备标识权限。**后台/网络/热点能力边界见 §10**（普通热点与 VPN 系统限制）。

`application` 关键属性与 service 声明（示意）：
```xml
<application
    android:name=".RetroVidApp"
    android:allowBackup="true"                  <!-- v1.2.4.1 起 iid 由 Android ID 单向哈希确定性派生（主路径）；selective Auto Backup 仅作 ANDROID_ID 不可用时兜底，仅备份 files/install_id.txt，device-transfer 全排除 -->
    android:fullBackupContent="@xml/backup_rules"          <!-- API 23–30：只 include domain=file path=install_id.txt -->
    android:dataExtractionRules="@xml/data_extraction_rules" <!-- API 31+：cloud-backup 只 include install_id.txt；device-transfer 全 exclude -->
    android:usesCleartextTraffic="false"         <!-- 仅本机 127.0.0.1 桥与 LAN HTTP 服务端不需要客户端明文；配合 networkSecurityConfig 放行 loopback 明文 -->
    android:extractNativeLibs="true">            <!-- 或 packaging.jniLibs.useLegacyPackaging=true；ffmpeg 可执行 .so 必须解压到 nativeLibraryDir -->

  <service android:name=".ConversionService"
           android:exported="false"
           android:foregroundServiceType="mediaProcessing|dataSync" />  <!-- API 35+ 用 mediaProcessing；29–34 用 dataSync；按 SDK 选 startForeground 类型 -->
  <service android:name=".StreamServerService"
           android:exported="false"
           android:foregroundServiceType="specialUse">
    <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
              android:value="local media streaming server for retro game consoles" />
  </service>
  <service android:name=".UpdateService"
           android:exported="false"
           android:foregroundServiceType="dataSync" />  <!-- 短时 APK 下载（若独立于 ConversionService） -->
</application>
```
> `usesCleartextTraffic=false` 时需 `network_security_config.xml` 对 `127.0.0.1`/`localhost` 放行明文（OkHttp 连接本机桥），LAN HTTP 是**入站服务器**不受该配置限制。
>
> **安全加固（v1.3.0.1–1.3.0.2 全面审计，详见 `docs/APK_AUDIT.md`）**：`UpstreamBridge` key 改为 128-bit 随机 token；校验上游 `Content-Range` 并拒绝忽略 `Range` 的 200 响应/支持后缀范围；`LoopbackBridgeServer` 限制并发 16 与请求行/头大小；`RealProcessSupervisor` 统一 reap 子进程 pid；`KotlinResolver`/`UpdateProtocol` 有界流式读取响应（防 OOM）；字幕/预设/视频复制设字节与磁盘余量上限；ASS 颜色/字号/边距净化；`QueueController` 超时标志仅作用于当前 RUNNING 任务；`SettingsRepository` 端口/缓存上限夹紧。

## 3. 前台服务（FGS）

### 3.1 服务清单与类型

| 服务 | `foregroundServiceType` | 权限 | 触发 | 停止 | 返回语义 |
|---|---|---|---|---|---|
| `ConversionService` | API 35+：`mediaProcessing`（Android 15 新增）；API 29–34：`dataSync`；API 26–28：无类型概念（旧 FGS 语义）**[spike M0：各版本合法组合]** | 35+ `FOREGROUND_SERVICE_MEDIA_PROCESSING`；29–34 `FOREGROUND_SERVICE_DATA_SYNC`（+ `FOREGROUND_SERVICE`） | 用户点开始转换/开始单个（Activity 在前台时 `startForegroundService`） | 队列无 Running 且无待续时 `stopSelf` | `START_NOT_STICKY`；被杀后队列恢复=用户重点开始 |
| `StreamServerService` | `specialUse`（附 `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="local media streaming server for retro game consoles"/>`；**无系统超时**，不适用 `onTimeout`） | `FOREGROUND_SERVICE_SPECIAL_USE` | 用户在串流页/通知开服务器（须前台用户动作） | 用户点停止（UI/通知）、退出 App（Activity finish / 最近任务移除）、系统杀进程 | **`START_NOT_STICKY`**；`onStartCommand` 幂等；null intent 直接 stopSelf；退出任务清 `lan_server`、不自动恢复（v1.0.0.18 用户裁决） |
| 在线解析/下载 | 依附 `ConversionService`（转换任务内）或进行中的串流会话 | 同上 | 任务内 | 随任务 | — |
| APK 下载 | 依附转换服务或单独 `dataSync` 服务（短时） | `FOREGROUND_SERVICE_DATA_SYNC` | 用户确认升级 | 完成/取消/失败 | `START_NOT_STICKY` |
| 长探针/自动检测 | 不启 FGS（短任务 <10s，且由用户操作触发时在 Activity 生命周期内）；超过阈值并入转换服务 | — | — | — | — |

- **启动时序**：`ContextCompat.startForegroundService` → `Service.onStartCommand` 内**立即** `startForeground(NOTIF_ID, notification, type)`（≤5s 否则 ANR/崩溃）；foreground 类型参数 API 29+ 用 `ServiceInfo.FOREGROUND_SERVICE_TYPE_*`（API 34+ 必须与 manifest 一致）。
- **后台启动限制（Android 12+，target 31+）**：FGS 只能由用户可见动作（Activity 点击、通知操作、桌面快捷等）或平台豁免启动；**不**从广播/后台定时器启动（Android 15 起 `BOOT_COMPLETED` 启动 `dataSync` 等限制更严）。转换/串流的首次启动都在前台用户动作里。
  - **v1.0.0.18 起串流服务不使用 sticky 重启**：`StreamServerService` 返回 `START_NOT_STICKY`，系统杀进程/退出任务后不再自动拉起；用户重新进 App 必须手动点「启动服务器」。`MainActivity.onDestroy(isFinishing)` 与 `StreamServerService.onTaskRemoved` 均停止服务/释放锁/清 `lan_server`；切到后台（Home/锁屏、Activity 未 finishing）时 FGS 仍可继续锁屏串流。
  - **防御性降级**：`startForeground` 若抛 `ForegroundServiceStartNotAllowedException`（个别版本/OEM 差异），捕获后不崩溃：`stopSelf()`、`lan_server=false`、写日志；不再保留跨 App 启动的 sticky 自动恢复。
- **Android 15（API 35+，target 35+）FGS 6 小时配额（已核对 2026-12 官方文档）**：
  - `dataSync` 与 `mediaProcessing` 是受限类型：各自在任意 24h 窗口内累计**后台**运行最多 **6h**；同类型所有服务**共享**额度，两类型**分开计量**。`specialUse`/`mediaPlayback` 等不在此限。
  - 计时只针对应用在**后台**的运行；用户把应用带回前台时计时器**重置**（重新获得 6h）。额度耗尽后、回前台前不能启动新的该类型 FGS（抛 `ForegroundServiceStartNotAllowedException`）。
  - 到期回调：API 35+ 系统调用 `Service.onTimeout(int startId, int fgsType)`，服务只有**数秒**调用 `stopSelf()`（并 `stopForeground`）；未停 → 系统抛致命 `RemoteServiceException: A foreground service of type <type> did not stop within its timeout`（记录为 ANR 级崩溃）。运行在 API 34 及以下设备时无 `mediaProcessing` 类型、也无 `onTimeout` 与 6h 计时（29–34 用 `dataSync`；6h 计时是 Android 15+ 设备上的规则）。
  - 实现：`onTimeout` 内立即终止当前 ffmpeg（`ProcessSupervisor` 直杀 pid）、任务状态回 `QUEUED` 并置 `interrupted=true`（UI「已中断（可继续）」）、通知「转换已暂停：请重新打开应用继续」、立即 `stopSelf()`；**不自动重启**。用户回前台（额度重置）后点开始即从零重转该任务（不做分片断点续转——避免复杂度）。典型转换 10–60 分钟无影响；仅连续排队累计 >6h 才会被暂停。
  - 测试钩子（Android 15+，无需等 6h）：
    ```bash
    adb shell am compat enable FGS_INTRODUCE_TIME_LIMITS com.terry2010.retrovid
    adb shell device_config put activity_manager media_processing_fgs_timeout_duration 60000
    adb shell device_config put activity_manager data_sync_fgs_timeout_duration 60000
    ```
    （S0-04 实测 `onTimeout` 触发、无崩溃、队列可恢复；测试后删除/复位 `device_config`。）
- **Android 16（API 36）后台 Job 配额**：在 Android 16+ 设备上（不论 target），从 FGS 启动的后台作业（`JobScheduler`/`WorkManager`/`DownloadManager` 等）不再因 FGS 而在免配额状态，按 App Standby bucket 受运行时配额约束。本项目的转换/串流核心循环是 **FGS 内协程 + 直接 `Process` 子进程**，不用 JobScheduler/WorkManager，因此不受影响；后续如引入 WorkManager 做收尾/清理，按普通后台作业配额评估，不得当长任务执行器。S0-04 真机确认。
- **`onTaskRemoved`**：不主动停服务（FGS 语义：用户划掉任务卡后服务按系统默认继续；用户明确停止走通知/UI）；若想一键全停提供通知「停止服务器」（串流）与 UI「取消转换」。
- **进程被杀后重建**：`Application.onCreate` 重建 `AppContainer`；Room/DataStore 恢复；`StreamServerService` 为 `START_NOT_STICKY`，系统杀进程后不恢复串流；重新进入 App 时 `serverStatus` 为已停止，不会按 `lan_server` 自动启动（v1.0.0.18）。
- **FGS 类型申报**：`specialUse` 的 `<property>` 理由在 Play Console 需审核说明（sideload 不涉及）；`mediaProcessing` 官方定位即媒体转码类耗时操作；`dataSync` 仅用于 API 29–34 的转换服务与短时 APK 下载。

### 3.2 通知

| 渠道（`NotificationChannel`） | 重要性 | 内容/动作 |
|---|---|---|
| `conversion_progress`（低/默认） | LOW（进度常驻） | 标题「RetroVid 转换中」；文本当前任务名+百分比/剩余；`setProgress`；动作「取消」；不可清除（ongoing）；完成后改用 `conversion_result` 通知（可清除，点击回 Home） |
| `stream_server` | LOW | 标题「RetroVid 串流服务运行中」；文本 `http://ip:port/`；动作「停止」「复制地址」；点击开 Stream 页；ongoing |
| `updates` | DEFAULT | 「发现新版本」/下载进度（`setProgress`）/「安装」/失败「打开浏览器」；可取消下载 |
| `permission_help` | DEFAULT（可选） | 权限被拒/被系统停止的引导（一次性） |

- 全部渠道在 `Application.onCreate` 创建（幂等）；`POST_NOTIFICATIONS` 拒绝时通知不在抽屉显示，但 FGS 仍可合法启动运行（系统仍要求前台通知对象存在，只是不显示；功能可用，UI 内提示去授权）。通知文本随 UI 语言（资源重建后用 `LocaleManager` 当前语言；若应用内覆盖语言，用应用 locale 资源上下文）。
- 通知更新节流（09 与 05 §7 一致）；PendingIntent `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`；requestCode 按用途不同防覆盖。

## 4. 存储策略（SAF / MediaStore）

### 4.1 输入（SAF）

- 选取：`ActivityResultContracts.OpenMultipleDocuments`（MIME `video/*` + `application/octet-stream` 不推荐——统一 `*/*` 后按扩展名过滤？桌面支持 avi/mov/wmv/flv/ts/m2ts/webm/mpg/mpeg/m4v/mp4/mkv；SAF 用 `arrayOf("video/*")` 通常覆盖，部分 mkv mime 不识别 → 用 `arrayOf("video/*", "application/octet-stream")` 或 `*/*` 配合后缀白名单；实现时按 M0 真机文件管理器实测）。字幕选 `.srt/.ass/.ssa`（`*/*` + 后缀过滤）。
- 入队即复制：打开 `ParcelFileDescriptor` → 流式复制 `filesDir/inbox/<uuid>/<displayName>`（校验可用空间 `StatFs`；复制可取消；显示进度/入队占位；失败清理）；复制完成才入队/探测。**不依赖持久化 URI 授权**（复制后即断）；`displayName` 经清洗；inbox 在任务完成/移除/取消后删除（run cleanup）。
- 大文件提醒：复制占额外空间（原文件仍在）；入队时若剩余空间 < 文件大小×1.1 + 预估输出×1.2，提示但仍允许用户确认（可通过共享/取消）。P2：探索直接读取 content URI（`/proc/self/fd`/pipe）减少复制——不作为 v1 依赖。
- 文件夹导入（P2）：SAF 树 `OpenDocumentTree`，递归 DocumentFile 枚举并复制；深度/数量上限。

### 4.2 输出（MediaStore 原子发布）

- Android 10+（API 29+）：`MediaStore.Video.Media`（或 `MediaStore.Downloads` 对非视频扩展？产物全是 mp4/mkv → Video 集合）：
  1. ffmpeg 输出到自有暂存 `cache/staging/<jobId>.<ext>.part`（真实路径 + 显式 `-f`）。
  2. 成功（exit 0 + 文件非空）→ `ContentValues`: `DISPLAY_NAME=<最终名>`、`MIME_TYPE`（mp4→`video/mp4`，mkv→`video/x-matroska`）、`RELATIVE_PATH = Movies/RetroVid/<preset.subdir>`（`Environment.DIRECTORY_MOVIES + "/RetroVid/" + subdir`，去尾多余斜杠）、`IS_PENDING=1` → `insert`。
  3. `openOutputStream(uri)` 复制暂存 → 文件（大文件流式，8KB–64KB buffer）；`update(IS_PENDING=0)`。
  4. 删除暂存与 inbox；记录 `outputUri`。
  - 同名去重：发布前查 `MediaStore` 同 `RELATIVE_PATH+DISPLAY_NAME` 是否存在（查询或依赖应用内自增 `_1.._n` 计数+查询核对）；与桌面一致 `stem_1.ext`。
  - 失败清理：`IS_PENDING=1` 行若失败/崩溃可能残留在 MediaStore 不可见（pending 行对其它应用不可见）；启动时可查询本应用 pending 行清理或让其自然过期（不同版本行为）——记录为 M1 验证项；复制失败删除该行。
  - 空间：发布需要「输入暂存 + 输出暂存 + 最终副本」峰值空间（约 2×输出 + 输入）；开始前预检剩余空间；不足报 `OutOfSpace`。
  - **备选优化 [spike S0-07]**：`insert` 后拿 `openFileDescriptor("rw")` 的 FD，ffmpeg 输出直接用 `/proc/self/fd/<fd>` 路径 + `-f`（若各机型 MediaStore FD 可寻址且 `/proc/self/fd` 可被 ffmpeg 重开）——省去二次复制；不成立就保留上述暂存+复制（v1 默认）。**不把媒体库路径当真实文件路径传给 ffmpeg**（scoped storage 不保证）。
- Android 8/9（API 26–28）回退：运行时请求 `WRITE_EXTERNAL_STORAGE`；写 `Environment.getExternalStoragePublicDirectory(DIRECTORY_MOVIES)/RetroVid/<subdir>/<name>`；写后 `MediaScannerConnection.scanFile`；去重/清理同语义；权限拒绝则提示仅可用应用私有目录/引导。
- `output` 读取（LAN 服务、探测、打开/分享）：
  - 分享/打开用 MediaStore `content://` URI（`ACTION_VIEW`/`ACTION_SEND` + `FLAG_GRANT_READ_URI_PERMISSION`）；FileProvider 仅用于自有 `filesDir/cache`（日志、APK、导出预设、websubs）。`OutputShareProvider`（v1.3.0.1 审计修复）用进程内不透明 token + 有界 LRU 映射保存 target/mime（URI 路径 `v/<32位token>/<安全文件名>`），忽略全部 query 参数、只允许 `mode == "r"`——防止获授权应用篡改旧 `target` query 造成 confused-deputy 任意 content/file 读取。
  - 串流/直发探测需要可寻址文件：方案 A **[spike S0-07]** `ContentResolver.openFileDescriptor(uri,"r")` 持 FD → 以 `/proc/self/fd/<fd>` 或 `FileInputStream/FileChannel` 供 ffprobe/ffmpeg/服务器 Range（验证 FFmpeg 能否读取/seek 该路径与 FD 生命周期）；方案 B 失败时：对**要串流的**已完成产物按需复制一份到 `cache/library/<jobId>.<ext>`（真实路径；按缓存清理；不复制到持久库），直发/实时转码/remux 全用该副本，删队列条目时清理。文档/实现二选一以 spike 为准。
- 清理按钮「清理串流缓存」清 `cache/stream-cache`、`cache/library` 可重建文件；**不**删 MediaStore 输出。

### 4.3 目录与清理（汇总，详见 04 §5）

| 目录 | 所有者 | 清理时机 |
|---|---|---|
| `filesDir/inbox/` | 输入暂存 | 任务结束/取消/移除；启动清扫无引用目录 |
| `cacheDir/staging/` | 输出暂存 | 发布成功/失败/取消；启动清 `*.part` |
| `cacheDir/test/` | 测试转换 | 覆盖/启动清 |
| `cacheDir/stream-cache/` | 串流缓存 | 版本 bump/LRU/手动清 |
| `cacheDir/relay-sessions/`、`cacheDir/relay-dl/` | 在线蒸发数据 | 会话/任务/启动清扫 |
| `cacheDir/update/` | 更新 APK | 安装完成后/失败/启动清 |
| `filesDir/logs/`、`filesDir/websubs/`、`filesDir/presets/` | 持久小文件 | 手动/设置 |
| `MediaStore Movies/RetroVid/` | 用户资产 | 仅用户删除（应用不自动删） |

- 启动清扫只动自有目录；不遍历/不删 MediaStore 用户文件。

## 5. 保活：WakeLock / WifiLock / Doze / OEM

- **WakeLock**：`PARTIAL_WAKE_LOCK`，tag `"retrovid:stream"` / `"retrovid:convert"`；仅在活动期间持有（串流=服务器运行且至少一个生产会话/或服务器运行中保持；转换=任务运行中）；停止/完成/异常 `finally` 释放；不设超时依赖（由生命周期保证）+ 兜底 `acquire(timeout)` 可选（长任务需续）。测试/诊断提供「当前持锁」状态。
- **WifiLock**：`WifiManager.WIFI_MODE_FULL_LOW_LATENCY`（API 29+；低版本 `WIFI_MODE_FULL_HIGH_PERF`）；tag `"retrovid:stream"`；仅串流服务运行期间；不支持 WiFi 仍继续（移动网络/热点场景可能无线程意义但 API 仍可获取）。释放于 stop。
- **Doze/App Standby（2026-12 官方资源限制表）**：应用进程状态为「运行前台服务」时**网络无限制**（Jobs/Alarms 仍受 App Standby bucket 配额约束）；App Standby 判定 idle 时，拥有前台进程/前台服务/可见通知的应用不算 idle。设备级 Doze（熄屏+静止+未充电）仍会暂停普通应用网络、忽略普通 wake lock 并延迟 Job——FGS 是官方允许的持续工作方式，我们核心循环在 FGS 内并持 `PARTIAL_WAKE_LOCK` + `WifiLock`，不依赖 Job/ExactAlarm。**OEM 省电/后台限制仍可能杀**；**不做** `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 自动请求（Play 政策限制），设置页/首次引导给「去设置」按钮：打开应用详情或电池优化列表（`Settings.ACTION_APPLICATION_DETAILS_SETTINGS` / `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`）；文案说明常见 OEM 需允许「后台运行/自启动/锁屏运行」。测试：`adb shell dumpsys deviceidle force-idle` / `unforce`；`adb shell am set-inactive com.terry2010.retrovid true|false`。
- **OEM 已知风险机型**（小米/红米、华为/荣耀、OPPO/一加、vivo、三星）在 `12-risks` 登记；发布前做至少小米+华为/三星中一台实测（§12 真机清单）。
- **充电/温度**：转换期间提示插电与发热；热量读数 `PowerManager.getCurrentThermalStatus`（API 29+）可展示警告/暂停建议（P2），不自动降速改变输出参数。
- **锁屏场景验证**：熄屏 15 分钟串流可播 + 转换继续（真机清单）；系统闹钟/低电自动省电模式可能杀——测试记录。

## 6. 进程死亡、状态恢复与崩溃

- `AppContainer`（Application 单例）持有：SettingsRepository、Database、QueueController、ProbeController、LanServerController、RelayCoordinator、UpdateController、ProcessSupervisor、AppLog、scope(`SupervisorJob + Dispatchers.Default` 长期) + 每服务/UI 作用域。
- Activity 通过 `ViewModel`/`AppContainer` 订阅 StateFlow；进程被杀 → 重建 Activity/AppContainer → 从 Room 恢复：`Running` jobs → `Queued` + `interrupted=true`（UI 标签「已中断（可继续）」；重新开始时清零）；`inbox` 无引用清理；`staging *.part` 清；`relay-*` 清；`update` 未完成清；`stream-cache` 保留（按版本/完整性：缺 done.flag 视为未完成→清或续）；串流服务 `START_NOT_STICKY` 不自动恢复。
- **进程内崩溃**：`Thread.setDefaultUncaughtExceptionHandler`（主线程/任意线程）→ 写 `filesDir/logs/crash-<ts>.log`（应用版本/构建/Android/设备/线程名/栈；先写临时再 rename；异常抛出后仍让系统杀进程/或 `Process.killProcess`）+ 立即 flush `AppLog` 尾到 `retrovid.log`。启动检测到新 crash 文件→设置/首页轻提示「上次崩溃已记录，可分享日志」。
- 原生 ffmpeg 崩溃不在应用进程（外部进程），应用只看到退出码/stderr；记录 `ProcessFailed(step, exitCode, logTail)`。
- `StrictMode` debug 开启检测泄漏；LeakCanary 仅 debug（optional）；应用退出/服务销毁释放 Player/锁/流/进程。

## 7. 原生库打包、执行与 16KB

- 打包：`app/src/main/jniLibs/arm64-v8a/libffmpeg.so`、`libffprobe.so`（PIE 可执行）；`packaging.jniLibs.useLegacyPackaging = true`（保证 `.so` 解压到 `applicationInfo.nativeLibraryDir` 且保留可执行位）；`applicationInfo.nativeLibraryDir` 下路径 `exec`。
- Android 10+ **W^X**：禁止从应用可写数据目录执行二进制；`nativeLibraryDir`（APK 安装时解压/只读）可执行——**S0-01/S0-02 首验**（API 29/33/35/36 真机/模拟器 `ffmpeg -version` + 16KB 对齐）。若某机型拒绝（SELinux/noexec），回退方案评估见 12 R-01（JNI 库化，非 v1 预期路径）。
- 运行环境（每个 ffmpeg/ffprobe `ProcessBuilder`）：
  - `environment()["TMPDIR"] = <cacheDir>/fftmp`（先 `mkdirs`）；`HOME = filesDir`；`FONTCONFIG_FILE = filesDir/fonts/fonts.conf`；`XDG_CACHE_HOME = cacheDir/fontconfig`；清掉 `LD_PRELOAD` 等不安全变量；``不传**用户输入；不依赖 `/tmp`。
  - `directory(assDir)`（烧录字幕时 cwd 设为裸 ASS 文件所在目录；否则任意自有目录）。
  - argv 首项=ffmpeg 绝对路径；不经过 shell；无拼接命令字符串。
- **16KB 页**：稳定版 NDK r27+ 链接 `-Wl,-z,max-page-size=16384`；检查所有 `.so`（ffmpeg/ffprobe/Python 若有）`llvm-objdump/readelf` PT_LOAD align ≥0x4000；APK `zipalign -c -P 16 -v 4`（构建后门禁脚本）；Android 15+ 16KB 设备/模拟器上安装并跑转换（本机可用 `system-images;android-36;google_apis_ps16k;arm64-v8a`）。**不满足的第三方库（解析器方案 A 若含未对齐 .so）是 M0 阻塞项**。
- 子进程信号：`Os.kill(pid, SIGSTOP/SIGCONT/SIGKILL/SIGTERM)`；SIGTERM 用于孤儿清扫（给其收尾机会）；`Process.waitFor()`/`destroy()` 通过 `ProcessSupervisor` 封装。
- 子进程可识别标记：ffmpeg 命令行/环境加入固定标记（如 `-metadata comment=retrovid` 不合适；用私有环境变量 `RETROVID=1` 不可见 `ps`；更稳：把输出的 `index.m3u8`/`seg%05d.ts` 路径含应用目录根 `.../retrovid-hls/...`，孤儿清扫按 cmdline 含 `retrovid-hls` + ppid==1 判定；或统一在 TMPDIR/cache 路径含 `retrovid`；测试归因用唯一输入文件名）。
- 字体：启动解出 `assets/fontconfig/fonts.conf` → `filesDir/fonts/fonts.conf`；`<dir>/system/fonts</dir>` 系统字体；CJK 用系统 `NotoSansCJK-Regular.ttc`（libass FreeType 支持 TTC；桌面 egui 不支持 TTC 是 egui 限制，不适用于 libass）；真机必须验证中文烧录无豆腐（S0-03）；Fontconfig 缓存目录可写。备选：直接把 `fontsdir=` 传给 subtitles 滤镜（S0-03 二选一验证后定）。

## 8. Intent 接收、分享与通知动作

- `MainActivity` `launchMode="singleTop"`；`onNewIntent` 处理：`ACTION_SEND` 文本中的受支持 B 站/YouTube 链接或短链（`RemoteUrls.extractSupportedVideoUrl`）→ 写入 `pendingSharedUrl`，切回首页并打开「粘贴视频网址」弹层预填，与粘贴 URL 同一解析/错误/确认流程（不静默后台解析）；`EXTRA_STREAM` 视频/字幕 → 直接入队、`ACTION_SEND_MULTIPLE`（多个流）、`ACTION_VIEW`（`video/*` 文件入队 / `text/plain` URL 同样进粘贴弹层）。
  - 流 URI 读取：立即复制到 inbox（带临时读授权 `FLAG_GRANT_READ_URI_PERMISSION` 在 Intent 内有效）；大批量在协程；复制中 UI 显示入队占位/进度通知（大文件）。类型按 `contentResolver.getType(uri)` + 显示名后缀判定：字幕文件→作为字幕附加到本次视频（或提示选择目标）；视频→Job。
  - `EXTRA_TEXT` 仅当地址能解析为白名单站点 URL 才入队；非 URL 文本忽略/提示。
- Manifest intent-filter（MainActivity）：`VIEW`（`content`/`file` scheme；`video/*`；`text/plain` 可选——只处理白名单 URL，不处理任意文本）、`SEND`（`video/*`、`text/plain`、`application/octet-stream`? 保守：`video/*` + `text/plain`）、`SEND_MULTIPLE`（`video/*` 或 `*/*`? 保守 `video/*` + 文档选择兜底）。不抢默认打开所有文件（避免系统「打开方式」噪音）。
- 分享输出：`ShareCompat.IntentBuilder` / `Intent.ACTION_SEND`，`type` 精确；`FLAG_GRANT_READ_URI_PERMISSION`；`ClipData`；文件不存在/Gone 给提示。
- 剪贴板：粘贴视频网址弹窗内的「粘贴」按钮点击时读剪贴板并提取首个 URL（Android 10+ 仅前台聚焦时可读）；不后台轮询剪贴板。
- 通知「复制地址」：`ClipboardManager.setPrimaryClip`（服务中也可写；Android 13 会显示系统剪贴板浮层，正常）。

## 9. 自更新安装器（sideload）

流程（G-05）：
- **端点与校验（v1.1.0）**：检查走 Android 专用端点 `https://api-site.zhuikan.com/retrovid/android/v1/check`（响应 `latest/url/notes/notes_i18n/assets`）；`url` 必须是 `https://github.com/terry2010/retrovid-android/releases/tag/<latest>`（桌面仓 URL 直接拒收）；资产下载地址由 `/releases/tag/<tag>` 变换为 `/releases/download/<tag>/<asset>`（GitHub 资产契约）；资产选择排除 `-play-` APK（Play 变体 `SELF_UPDATE=false`），优先 `-android.apk`；检查请求带 `os=android&arch=arm64&iid&d&t`，由服务端验签并计入 Android 独立安装统计。**仅 release 构建启动自动检查**（v1.3.1.1：`BuildConfig.DEBUG` 为真时不自动上报，手动检查仍可用）——避免 instrumentation/调试包把未发布版本号写入生产 `retrovid_android_checks` 安装统计。
1. `UpdateController` 发现新版且非 skip → 弹窗（公告）；用户点「立即升级」。
2. 下载 `assets` 表中 Android 资产（文件名如 `RetroVid-<ver>-android.apk`，由用户确认/服务端返回；选择规则：`.apk` + 与 `arch` 匹配且非 play；无匹配→失败回退浏览器）到 `cacheDir/update/<latest>/`；OkHttp 流式写 + 进度通知 + 可取消；断点续传可选（`Range` 若服务器支持，GitHub Release 支持重定向到 CDN；失败重下）。
3. 下载完成 `sha256(file)` 与更新 API `assets[name]`（64 位小写 hex）比对；不符删除+失败。
4. 安装：
   - 首选 `PackageInstaller`：`createSession(SessionParams(MODE_FULL_INSTALL))` → `openWrite` 写入 APK（从下载文件流式复制）→ `commit(PendingIntent)`；系统弹出安装确认（用户点安装）→ 回调 `STATUS_PENDING_USER_ACTION` 会发 `Intent`（安装确认 Activity）→ `startActivity`；后续 `STATUS_SUCCESS`/`FAILURE` 广播/回调；失败映射原因。**结果回调防伪造（v1.3.0.1 审计修复）**：每次 `install` 生成随机 nonce 写入 mutable `PendingIntent` base intent，接收器校验 action + nonce（API 33+ 同时 `RECEIVER_NOT_EXPORTED`），拒绝外部伪造广播借 RetroVid 身份 `startActivity` 任意 Intent/URI 授权（API 26–32 防护）。
   - 备选：`Intent(ACTION_VIEW)` + `FileProvider.getUriForFile(cacheDir/update/...apk)` + `setDataAndType(uri, "application/vnd.android.package-archive")` + `FLAG_GRANT_READ_URI_PERMISSION`（部分 OEM 对 PackageInstaller 会话有差异，保留两条路径）。FileProvider 需配 `cache-path` + 只暴露 update 目录。
   - 权限：`canRequestPackageInstalls()`（API 26+；API 26 为 `allowInstallUnknownApps`）为 false → 引导 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`（`package:` URI）并说明；返回后重试。
   - 校验版本：`versionCode`（`PackageManager.getPackageInfo` 自身 vs 解析 APK 的 `PackageManager.getPackageArchiveInfo`）必须大于或按服务端 allowDowngrade 规则；签名不一致由系统拒装（同签名键保证）；不降级。
5. 系统安装确认后本进程可能被替换/杀死；无需清理正在运行的转换？转换 FGS 会被安装流程杀（系统杀）；安装前提示「升级将结束正在运行的转换/串流」。安装结束后用户从桌面图标启动新版；可选 `ACTION_MY_PACKAGE_REPLACED` 广播后发通知/打开应用（不自动重启服务，避免用户未预期）。
6. 取消/失败：删除 staging APK（或保留？失败保留可「重试安装」不重下，校验仍在；启动清扫旧的过期版本目录）；状态回弹窗/设置页可重试/浏览器打开。
7. `play` flavor：无 `REQUEST_INSTALL_PACKAGES`、无下载/安装代码路径（编译期 `BuildConfig.SELF_UPDATE` 或 source set）；检查更新只提示「在应用商店更新」或依赖商店自动更新。

## 10. 网络、地址与热点（含 VPN / 热点平台限制，2026-12-26 核对 SDK 36.1 源码）

### 10.1 地址枚举与 VPN 共存（结论：标准 VPN 下 3DS 访问手机本地端口通常可行）

- 地址枚举（I-13/E-03）：`NetworkInterface.getNetworkInterfaces()` 遍历非 loopback、up 的接口，收集非链路本地 `Inet4Address`；**必须排除 VPN/虚拟接口**（名字前缀 `tun*`、`ppp*`、`wg*`、`utun*`、`ipsec*`、`dummy*` 等；不能仅凭私网段判断——VPN tun 常也是 10.x/172.16.x/192.168.x）。排序（v1.0.0.7）：WiFi 热点接口私网优先（`wlan1+` → `swlan*` → `softap*` → `ap*`）→ `wlan0` 私网 → 其它 `wlan*` 私网 → USB tethering（`rndis*`/`usb*`）→ 其它私网 → 公网；**手机同时连 WiFi 并开个人热点时 QR/主地址采用热点网段 IP**（否则 3DS 扫到的 WiFi LAN 地址不可达）；界面只在多候选地址时显示「二维码地址」单列多行 FilterChip（每行 `类型 · IP (接口名)`，v1.0.0.19 起由横向行改为一列多行）可切换；**服务器运行时只显示一个全屏宽度二维码，默认热点 IP→WiFi IP→其他，选中地址切换该唯一 QR；下方标注 `类型·接口名` 与 `二维码内容: URL`（v1.0.0.12 取代多 QR 列表）**；`StreamScreen` 每秒刷新地址，开热点返回后自动更新。不用 `WifiManager.getConnectionInfo().ipAddress/SSID`（API 31+ 位置/受限）。
- **标准 Android `VpnService` 代理（Clash/v2rayNG 等）的行为**：
  - VPN 通过 `tun` + 按 UID 策略路由拦截**手机内应用发出的流量**；`RetroVid` 监听 `0.0.0.0:<port>` 收到的**入站**局域网连接（3DS→热点网关 IP/局域网 IP 的 `:8741`）不经过 VPN，通常不受影响；3DS 作为热点/同 LAN 客户端直连手机本地地址即可看片。
  - 共享/热点的客户端出网流量（3DS 自己访问互联网）**标准 VpnService 不会自动接管**（需要特权/“VPN 热点”类非标准方案）；本产品只要求 3DS 访问手机本地服务，不要求 3DS 出网，因此不构成功能问题。在线中继时是 **RetroVid/OkHttp** 自己访问上游（URL 解析/字幕/3D 检测/桥），需要手机内 RetroVid 的流量能经 VPN（或 App 内分站代理）出网：若 VPN 为分应用代理，用户需把 RetroVid 纳入 VPN 或改用 App 内 Proxy 自定义代理；若 VPN 排除 RetroVid 且无 App 内代理，在线解析会报网络错误（本地面板/串流仍可用）。
  - **例外（需真机验证/文档告知）**：VPN 客户端自带防火墙/“阻止局域网访问”/kill-switch；Always-on VPN 的 “Block connections without VPN” 在 VPN 未就绪时影响手机出网；个别 OEM 的 VPN 路由/省电策略可能影响热点接口；这些不是 Android 框架阻断入站 LAN，但必须列入排查清单。**不要**把服务器的 QR 地址取成 VPN `tun` 的 IP，也不要把服务绑定到某个接口地址（始终 `0.0.0.0`）。
  - M0/S0-04 真机矩阵：VPN 关 / VPN 全局开 / VPN 分应用排除 RetroVid × 手机 WiFi / 手机热点（系统热点或 LocalOnlyHotspot）→ 检查 `/healthz`、播放列表、分片、在线解析；至少一台国产 OEM。
- 网络监听：`ConnectivityManager.registerDefaultNetworkCallback`（变化时刷新地址显示、清 ResolveCache、重置无网络提示；不因网络切换重启服务器——监听 `0.0.0.0`）。不要用 `activeNetwork` 的 `LinkProperties` 当唯一局域网地址（VPN 开启时 activeNetwork 可能是 VPN）。
- 无权限/无网络提示：`error` 状态显示三语提示；不显示 `0.0.0.0`/`127.0.0.1` 给用户扫码；本地热点功能与 `NEARBY_WIFI_DEVICES` 权限已于 v1.0.0.6 移除。

### 10.2 手机热点：平台能力与可做方案

> **v1.0.0.6 用户裁决更新**：删除应用内「开启本地热点（LOHS）」功能与手工 SSID/密码输入框；不申请 `NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE`；仅保留「打开系统个人热点设置」入口。`HotspotGuidance` 按 `com.android.settings.WIFI_TETHER_SETTINGS`（直达 Wi-Fi hotspot 页）→ `android.settings.TETHER_SETTINGS` → `Settings.ACTION_WIRELESS_SETTINGS` → `Settings.ACTION_WIFI_SETTINGS` 顺序尝试，带 `NEW_TASK|CLEAR_TOP`（避免系统设置任务停留在旧页面）。以下 A/B 平台调研为历史背景，B 方案已不实现。

> **v1.0.0.6 起以下 §10.2 A/B 平台调研与 LOHS 方案仅作历史背景；产品已删除本地热点/LOHS 与手工凭证输入，只保留系统个人热点设置直达按钮。**

**A. 普通可上网热点（系统热点）——第三方应用不能一键开关/读取凭证**
- 公共 SDK **没有**给普通应用直接开关系统热点或读取其 SSID/密码的 API：`TetheringManager.startTethering/stopTethering` 受 `android.permission.TETHER_PRIVILEGED` 限制（signature/privileged，普通应用拿不到）；`WifiManager.startSoftAp/startTetheredHotspot/getSoftApConfiguration/getWifiApConfiguration` 是 `@SystemApi/@hide`（需 `NETWORK_SETTINGS`/`OVERRIDE_WIFI_CONFIG` 等）；`Settings.ACTION_WIFI_TETHER_SETTINGS`/`com.android.settings.WIFI_TETHER_SETTINGS` 不是公共 API，`Settings.Panel.ACTION_INTERNET_CONNECTIVITY`（API 29+）只是网络面板入口，OEM 可能不同。
- 因此普通热点模式只能做**引导**：按钮 `Intent(Settings.ACTION_WIRELESS_SETTINGS)`（兜底 `Settings.ACTION_WIFI_SETTINGS`，API 29+ 可先试 `Settings.Panel.ACTION_INTERNET_CONNECTIVITY`）打开系统设置让用户手动开热点/设名称密码；应用**无法读取**系统热点名称/密码，也不能检测“是否已开启系统热点”（只能通过接口枚举到 `ap*` 地址推断网络可用）。可在界面让用户**手动输入**热点 SSID/密码用于大字显示/指导 3DS 连接（仅内存展示，不持久化密码、不写日志）；无法验证真伪。
- root/Shizuku/设备所有者/厂商私有 Intent 能绕过，但不纳入基线（不可移植、Play 政策/安全风险；最多作为用户自担的 P2 外部工具说明，不承诺）。

**B. 本地专用热点 LocalOnlyHotspot（LOHS，公共 API 26+）——可程序化开启并拿到 SSID/密码**
- `WifiManager.startLocalOnlyHotspot(LocalOnlyHotspotCallback, Handler)`（API 26+）启动**无互联网共享**的本地热点；回调 `onStarted(reservation)` 后读取凭证：
  - API 30+：`reservation.getSoftApConfiguration()` → `getWifiSsid()`/`getSsid()`（SSID）与 `getPassphrase()`；
  - API 26–29：`reservation.getWifiConfiguration()`（已 deprecated，可能返回 null；SSID=`SSID`，密码=`preSharedKey`）。
  - `startLocalOnlyHotspotWithConfiguration(SoftApConfiguration)`（自定义 SSID/密码）仅 API 36+ 且 `@FlaggedApi(FLAG_PUBLIC_BANDS_FOR_LOHS)`（构建器 `setWifiSsid/setPassphrase` 也带 flag/API 33+）——**不能作为基线依赖**；基线用无参 `startLocalOnlyHotspot`，由系统生成随机 SSID/密码并读取显示（API 36+ 可探测支持后可选自定义友好名称，失败回退随机）。
- **权限**：`CHANGE_WIFI_STATE`（普通权限）+ API 33+ `NEARBY_WIFI_DEVICES`（运行时；点击开启本地热点时请求，manifest `neverForLocation`）；API 26–32 该 API 要求 `ACCESS_FINE_LOCATION` 运行时权限——按当前“不申请定位权限”原则，**一键 LOHS 只在 API 33+ 提供**；API 26–32 只显示系统热点设置引导（若产品接受旧版请求定位权限可另评，记为 OQ-16，默认不做）。权限拒绝：清晰三语提示并提供系统设置引导，不崩溃。
- **能力边界**：LOHS 是 **local-only**：3DS 连上后**不能经手机上网**，但只需访问手机本地串流服务（本机内存/缓存视频、在线中继由手机自己的 WiFi/移动数据 + VPN 抓上游）——这与产品模型完全吻合。代价/风险：`ERROR_INCOMPATIBLE_MODE`/`ERROR_NO_CHANNEL`/`ERROR_TETHERING_DISALLOWED`（已有系统热点、WiFi Direct/某些并发模式、厂商限制）；部分机型开 SoftAP 会断开 WiFi station 或需要关闭 WiFi（若手机靠 WiFi 上网且不支持并发，开热点期间手机失去上游网络→在线解析失败；移动数据可继续）；LOHS 网络可能与其他应用/设备共享（无认证串流页提醒仅自己的掌机连接）；用户可在系统设置手动关闭（`onStopped` 回调）；Reservation 生命周期：停止服务器/退出应用/空闲超时/用户取消时 `reservation.close()` 释放（应用进程被杀自动释放）；需 FGS + 锁保持。
- **热点状态检测（能否判断“手机已经开了热点”）**：
  - **自己启动的 LOHS：可以准确知道**（`onStarted` 后持有 reservation，`onStopped`/用户系统设置关闭/自己 `close()` 都有回调/状态）。
  - **普通系统热点：API 26–35 没有可靠的公共 API 查询“当前是否开启”**——`WifiManager.isWifiApEnabled()/getWifiApState()/getSoftApConfiguration()/getWifiApConfiguration()/registerSoftApCallback()` 全是 `@SystemApi/@hide`（需 `ACCESS_WIFI_STATE`+系统权限/NETWORK_SETTINGS），`WIFI_AP_STATE_CHANGED` 广播与 `ConnectivityManager.ACTION_TETHER_STATE_CHANGED`/`EXTRA_ACTIVE_TETHER` 也是 hidden（非 SDK 反射不可依赖，Android 9+ 非 SDK 限制/OEM 差异）；`ConnectivityManager.isTetheringSupported()` 只表示“设备支持热点”，不是“已开启”。
  - **API 36+ 可选增强**：公共 `TetheringManager.registerTetheringEventCallback(Executor, TetheringEventCallback)`（`ACCESS_NETWORK_STATE`）→ `onTetheredInterfacesChanged(Set<TetheringInterface>)`，可由 `TetheringInterface.getType()==TETHERING_WIFI` 与 `getInterface()` 得知当前 WiFi tethering 接口（类/回调 since API 36，仅 Android 16+；不覆盖更早系统；本地专用热点由自己的 reservation 状态掌握）。仅在 `Build.VERSION.SDK_INT >= 36` 注册，作为辅助信号，不作为旧版 UI 依赖。
  - **全版本启发式（仅提示，不作权威）**：枚举 `NetworkInterface` 排除 loopback/VPN，若发现 up 且有 IPv4 的候选热点接口（名字匹配 `ap*`/`swlan*`/`softap*`/`wlan1` 等，或地址为热点网关 `.1` 私网）→ UI 可提示「检测到可能的热点接口（名称/IP）」。局限：OEM 接口名不统一/可能复用 `wlan0`/被隐藏、USB tethering（`rndis*`/`usb*`）与 WiFi 双频并发会混淆，可能误报/漏报。
  - **产品准则**：不显示虚假的“热点已开启”布尔；系统热点模式固定保留引导按钮与「我已开启热点」确认；未检测到候选接口不阻止用户操作；3DS 真正来访时服务器可从连接来源（`/healthz`/会话访问）知道有客户端接入，但这不是热点状态检测。
  - 测试：LOHS 状态转换 fake + 真机；API 36 TetheringManager 回调通过接口注入 fake；启发式用 fake 接口清单（含 VPN/`ap0`/`wlan1`/`rndis0`/异常名）矩阵；真机记录各 OEM 候选接口名。
- **UI 接口建议（E-28）**：串流页「让掌机连上」卡片：
  1. 主按钮：API 33+ `开启本地热点（无需互联网）`（LOHS；开启中/已开启/失败态；成功后大字显示 SSID + 密码 + 复制按钮；显示「仅本机串流，3DS 不能上网」；再次点击/停止服务器释放）；API 26–32 或 LOHS 失败时：`打开系统热点设置` 引导 + 用户可手动填 SSID/密码供展示。
  2. 两步指引：① 3DS：设置→互联网设置→连接热点（显示 SSID/密码）→ ② 3DS 浏览器扫二维码/输入地址。二维码仍是 URL QR（3DS 已联网后扫）；Wi-Fi 二维码 `WIFI:T:WPA;S:<ssid>;P:<pass>;;` 仅作辅助（3DS 相机/浏览器不保证支持 Wi-Fi QR，必须保留大字凭证路径）。
  3. VPN 提示行：检测到 VPN 接口（`tun*` 等）时显示「检测到 VPN：3DS 走本机地址不受影响；在线解析需 RetroVid 可经 VPN 或设置 App 内代理」。
  4. 服务端继续监听 `0.0.0.0`；LOHS 启用后重新枚举非 VPN 地址并刷新 QR/地址 chips（可能新增 `ap*` 接口）。

**权限/实现清单**：新增 `CHANGE_WIFI_STATE` 与 `NEARBY_WIFI_DEVICES`(neverForLocation, API33+)；不申请定位权限；不使用 `TetheringManager` 特权写接口/隐藏 API/root（仅 API 36+ 可选用公共只读 `registerTetheringEventCallback` 作系统热点辅助检测，失败忽略）。

## 11. 状态栏/窗口/系统 UI

- Edge-to-edge（Android 15 强制全面屏）；`WindowInsets` 处理状态栏/导航栏/IME（输入 URL/快捷词时）；`imePadding` 保证输入框/按钮可见。
- 横屏/大屏：Compose 自适应；不锁方向（除测试页可选跟随系统）；折叠屏姿态变化不丢播放/选择。
- `android:configChanges` 不额外拦截（让 Compose/ViewModel 处理配置变更）；进程级服务不因旋转重启。
- 状态栏颜色跟随主题（浅色/深色）；通知图标单色矢量（SmallIcon）。
- 保持屏幕常亮？仅测试转换播放时 `FLAG_KEEP_SCREEN_ON` 可选（P2）；转换/串流不强制亮屏。

## 12. 验证清单（平台专项 DoD，M0/M5/发布前）

- [ ] S0-01/S0-02：API 29/33/35/36 设备或模拟器 `libffmpeg.so` 从 `nativeLibraryDir` 执行成功，ffprobe 成功；16KB 页设备/模拟器通过
- [ ] S0-03：真机烧录简体中文 ASS 无豆腐（系统字体+fontconfig）；英/日/中字幕均渲染
- [ ] S0-07：MediaStore pending 发布/去重；`openFileDescriptor` 可寻址 FD 供 ffprobe/ffmpeg/服务（或回退库副本方案确定）
- [ ] S0-04：FGS 类型在 API 26/28/29/33/34/35/36 合法启动并在锁屏后存活 ≥15 分钟（转换与串流各一轮）；OEM 至少一台（小米/三星/华为）实测并记录
- [ ] 通知权限允许/拒绝两种路径无崩溃；拒绝时 FGS 仍运行
- [ ] 前后台切换、旋转、多窗、进程被杀重建、开发者选项「不保留活动」全流程状态一致
- [ ] SAF 多选/分享接收（视频+字幕）；取消复制/空间不足清理
- [ ] 锁释放测试：停止服务/转换结束后无 WakeLock/WifiLock 持有；端口关闭
- [ ] 自更新全链（含未授权安装未知来源→引导→安装→新版启动）；sha 不符拒装；取消清理
- [ ] Android 15 6h 配额（adb 短超时：`am compat enable FGS_INTRODUCE_TIME_LIMITS` + `device_config put activity_manager media_processing_fgs_timeout_duration 60000`）触发 `onTimeout`：服务数秒内 `stopSelf` 不崩溃、任务标「已中断（可继续）」、回前台可重新开始；`specialUse` 串流不触发超时
- [x] 退出 App 停止串流（v1.0.0.18 模拟器验证）：Back 根页 finish → `MainActivity.onDestroy(isFinishing)` 调 `StreamServerService.stop`，`/healthz` 从 200 变拒绝；重新进入 App 为已停止且不自动恢复；`START_NOT_STICKY`/`onTaskRemoved` 清理（真机最近任务划掉待复验）
- [ ] Doze：`adb shell dumpsys deviceidle force-idle` 进入空闲后熄屏 15 分钟串流/转换继续（FGS 网络无限制），`unforce` 恢复；App Standby 下不因 idle 被杀
- [ ] VPN 共存（S0-04）：VPN 关/全局开/分应用排除 RetroVid × WiFi/热点，3DS 经局域网 IP 访问 `/healthz`+播放成功；QR 不含 `tun` 地址；在线解析在 RetroVid 经 VPN 时成功（被排除时给出可读错误/提示）
- [ ] 热点引导（E-28）：API 33+ LOHS 一键开启→显示 SSID/密码→3DS 手动连接→扫 URL QR 播放；停止服务/退出释放热点；权限拒绝/`ERROR_INCOMPATIBLE_MODE` 降级系统设置引导；API 26–32 仅系统设置引导（不弹定位权限）；系统热点模式下手动输入 SSID/密码展示；3DS 不能经 LOHS 上网但本地串流正常；**热点检测：LOHS 状态准确，系统热点不显示虚假“已开启”，启发式提示带“可能”措辞，API36 TetheringManager 回调（若实现）不阻断旧版**
- [ ] 崩溃日志生成/分享；启动清理不误删用户输出
- [ ] `playRelease` 不含 `REQUEST_INSTALL_PACKAGES` 与内置自更新路径

## 13. 官方依据（核对日期 2026-12-26）

| 主题 | 来源 | 采用结论 |
|---|---|---|
| VpnService/网络能力 | `~/Library/Android/sdk/sources/android-36.1/android/net/wifi/WifiManager.java`、`SoftApConfiguration.java`、`TetheringManager.java`、`provider/Settings.java`（2026-12-26 本机 SDK 核对） | `startLocalOnlyHotspot` API 26+（API 33+ 需 `CHANGE_WIFI_STATE`+`NEARBY_WIFI_DEVICES`；API 26–32 需 `ACCESS_FINE_LOCATION`）；`startLocalOnlyHotspotWithConfiguration`/`SoftApConfiguration` 自定义 SSID/密码仅 API 36+ 且 FlaggedApi；`TetheringManager` 公共 sdk 类/`registerTetheringEventCallback`/`TetheringEventCallback.onTetheredInterfacesChanged(Set)`/`TetheringInterface` 均为 API 36+（`startTethering` 仍需 `TETHER_PRIVILEGED`）；`WifiManager.getSoftApConfiguration/getWifiApState/isWifiApEnabled/registerSoftApCallback` 为 `@SystemApi`；`ConnectivityManager.ACTION_TETHER_STATE_CHANGED` 为 hidden；`Settings.Panel.ACTION_INTERNET_CONNECTIVITY`/`ACTION_WIRELESS_SETTINGS` 公共入口，`ACTION_WIFI_TETHER_SETTING(S)` 为隐藏/厂商路径 |
| FGS 行为变更（12/14/15/16） | https://developer.android.com/develop/background-work/services/fgs/changes | Android 12 后台启动限制；14 类型+权限强制；15 6h 超时与 `BOOT_COMPLETED` 限制；16 从 FGS 启动的后台 Job 受配额 |
| FGS 超时规则 | https://developer.android.com/develop/background-work/services/fgs/timeout | `dataSync`/`mediaProcessing` 6h/24h、同类型共享、分开计量、只计后台、回前台重置；`onTimeout` 须数秒内 `stopSelf` 否则致命异常；耗尽后回前台前不能新启该类型；adb 短超时命令 |
| FGS 类型定义 | https://developer.android.com/develop/background-work/services/fgs/service-types | `mediaProcessing`（API 35+，6h，`onTimeout`）；`specialUse`（无超时，需 manifest `<property>`，Play 审核看理由）；`dataSync`（6h，29–34 转换/短时下载用）；API 34+ 必须声明类型与权限 |
| 后台启动限制与豁免 | https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start | Android 12+ 仅前台用户动作等豁免；`PendingIntent` 通知点击属用户动作；`SYSTEM_ALERT_WINDOW` 在 Android 15+ 需有可见浮窗 |
| `START_STICKY` 系统重启 | https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/app/Service.java | `START_STICKY` javadoc：自 Android S 起后台启动 FGS 受限，但**不影响 sticky foreground service 的 restart**；从后台首次启动 sticky FGS 仍受限 |
| 电源/资源限制 | https://developer.android.com/topic/performance/power/power-details | 进程「运行 FGS」→ Network 无限制；Jobs/Alarms 仍按 standby bucket；Android 16 起 FGS 内 Job 也按配额 |
| Doze 与 App Standby | https://developer.android.com/training/monitoring-device-state/doze-standby | Doze 限制普通应用网络/忽略 wake lock/延迟 Job；有 FGS 的进程不算 idle；`force-idle` / `set-inactive` 测试法 |
