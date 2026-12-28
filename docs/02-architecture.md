# 02 · 系统架构

## 1. 架构原则

1. **UI 薄层**：Compose 只渲染状态与转发用户意图（对应桌面「UI 纯渲染薄层」铁律）；业务状态机、命令构建、门控规则全部在不依赖 Android UI 的模块里，JVM 单测可测。
2. **纯 Kotlin 核心**：引擎规则（预设、命令构建、几何、3D 检测、字幕生成、设备页 HTML、门控判断）不依赖 `android.*`，可在 JVM 上直接跑；Android 依赖隔离在平台模块。
3. **进程外引擎**：ffmpeg / ffprobe 是外部可执行进程（同桌面）；应用不把解码/编码塞进 JVM/Compose 进程内存。进程生命周期由统一 `ProcessSupervisor` 管理。
4. **远端输入统一本地桥**：ffmpeg 永远只吃本地文件或本机 loopback HTTP（`127.0.0.1`）；HTTPS、代理、上游头、重试全部在 `:core:relay` 的 OkHttp 层完成。
5. **结构化并发**：协程 + `SupervisorJob` 作用域；长任务不依赖 Activity 生命周期；服务与 UI 共用同一 `AppContainer` 单例。
6. **状态单源**：队列/服务器/更新状态由仓库暴露 `StateFlow`；Room/DataStore 为持久真相；UI 与服务是同一状态的两个观察者。
7. **显式失败**：错误类型化（`sealed interface`），UI 人话化三语；日志保留原文。
8. **可测试性优先**：时间、进程启动、网络、文件系统、DNS/IP 探测全部经接口注入；关键规则有金样向量与回归锁。

## 2. 分层与模块

### 2.1 Gradle 模块

```
retrovid-android/
├── app/                       # Android 应用：Activity、Compose、Service、通知、DI 壳
├── core/
│   ├── model/                 # 纯 Kotlin：Job、Preset、Settings、Input3D/Output3D、错误类型
│   ├── engine/                # 纯 Kotlin：探测解析、命令构建、几何/3D、字幕生成、检测算法
│   ├── data/                  # Android：Room、DataStore、MediaStore/SAF、预设文件仓库、日志
│   ├── platform/              # Android：ProcessSupervisor、前台服务、通知、权限、WakeLock、更新安装器
│   ├── server/                # Ktor 服务器：路由、SSR 页面、会话/门控/转码管理、缓存、HLS
│   ├── relay/                 # OkHttp：RemoteResolver 实现、窗口化桥、代理、在线状态
│   └── update/                # 更新检查协议、公告规范化、APK 下载校验
├── native/ffmpeg/             # ffmpeg 构建脚本、产物清单、sha256、NOTICE（不进 Gradle 编译）
├── docs/                      # 本文档集
└── tools/                     # 金样生成/一致性脚本、16KB 检查脚本
```

依赖方向（严格单向）：

```
app ──► core:server ──► core:engine ──► core:model
 │         │                ▲
 │         ├─► core:relay ──┤
 │         ├─► core:data ───┤
 │         └─► core:platform┤
 ├──────────────────────────┘
 └──► core:update, core:data, core:platform
```

规则（以 Gradle 约束/测试强制）：
- `core:model`、`core:engine` 不依赖 Android SDK（JVM 库）。
- `core:engine` 不依赖 Room/Ktor/OkHttp/Compose。
- `core:server` 不依赖 Compose；通过接口使用存储、进程、时钟、日志。
- `app` 不直接拼 ffmpeg 参数、不直接持有 ffmpeg 进程、不手写 HTTP 路由。
- 跨模块通信只用 `core:model` 类型与接口。

> 取舍：模块数适中（8 个 Gradle 模块）；若团队更小可合并为 `app/core/engine` 三个，但**引擎纯 Kotlin** 与 **服务器不依赖 UI** 这两条边界必须保留。

### 2.2 包结构（建议）

```
core/model   → com.terry2010.retrovid.model.{job,preset,settings,stereo,error}
core/engine  → com.terry2010.retrovid.engine.{probe,command,geometry,stereo,subtitle,detect,estimate}
core/data    → com.terry2010.retrovid.data.{db,datastore,presets,storage,log}
core/server  → com.terry2010.retrovid.server.{routes,pages,session,hls,cache,diag,html}
core/relay   → com.terry2010.retrovid.relay.{resolver,bridge,proxy,session,subtitles}
core/update  → com.terry2010.retrovid.update.{protocol,announcement,downloader,installer}
core/platform→ com.terry2010.retrovid.platform.{service,notify,process,storage,power,install}
app          → com.terry2010.retrovid.{MainActivity,RetroVidApp,AppContainer,ui.*}
```

## 3. 运行时视图

### 3.1 进程与线程

```
┌────────────────────────── 应用进程（单进程） ──────────────────────────┐
│                                                                        │
│  Main thread            Default/IO dispatchers        Ktor engine      │
│  ┌──────────────┐      ┌─────────────────────┐      ┌───────────────┐  │
│  │ Compose UI   │◄────►│ AppState / 仓库      │◄────►│ HTTP 路由     │  │
│  │ Activity     │State │ QueueController      │      │ 会话管理      │  │
│  └──────┬───────┘Flow  │ ProbeController      │      │ 观看门控      │  │
│         │              │ UpdateController     │      │ 缓存/清扫     │  │
│         │              │ RelayCoordinator     │      └──────┬────────┘  │
│         ▼              └──────────┬──────────┘             │           │
│  ┌──────────────┐                 │                        │           │
│  │ FGS 服务     │◄────────────────┤ ProcessSupervisor      │           │
│  │ 转换/串流    │  共享 AppContainer│  spawn/等待/取消/信号  │           │
│  └──────────────┘                 ▼                        ▼           │
│                      ┌────────────────────────────────────────────┐    │
│                      │ 子进程：ffmpeg / ffprobe（可执行 lib*.so）   │    │
│                      │ 多实例：1 转换 + ≤4 串流生产 + 探针         │    │
│                      └────────────────────────────────────────────┘    │
└────────────────────────────────────────────────────────────────────────┘
```

- **单应用进程**：UI 与服务同进程、共享 `AppContainer`（服务不是第二个进程——社区惯例的独立 `:server` 进程会引入 IPC/状态同步成本且不利于单实例约束）。因此 UI 被回收不影响服务；服务重启时通过 Room/DataStore 恢复。
- **每个 ffmpeg 消费/进度读取在线程池**（`Dispatchers.IO` 子集，避免阻塞计算线程）；子进程 stdout/stderr **必须并行排空**（桌面 `run_timeout`/管道死锁血泪，禁止 exit 后再读）。
- **Ktor CIO** 用独立 `CoroutineScope`（`SupervisorJob + Dispatchers.IO`）；所有会话状态用 `Mutex` 保护（见 §6 锁纪律）。
- **转换 worker**：`QueueController` 内单协程顺序消费；同时在跑最多 1 个转换 ffmpeg（与桌面一致）；探针用独立并发/队列，不阻塞转换。
- **串流**：每个活跃会话一个 ffmpeg 子进程 + 读协程；至多 `MAX_ACTIVE_PRODUCERS=4`。

### 3.2 生命周期与服务

| 组件 | 启动 | 结束 | 恢复 |
|---|---|---|---|
| `ConversionService`（FGS） | 队列开始转换且应用不在前台/或一直；`startForeground` | 队列无 Running 且无待开始 | `START_NOT_STICKY`；进度落 Room，重启后 Running→Queued 标「已中断」，用户点开始续 |
| `StreamServerService`（FGS） | 用户在前台打开串流开关（必须用户动作） | 用户点停止（通知/UI）、退出 App（Activity finish）或最近任务移除 | **`START_NOT_STICKY`** + 通知；退出/移除即停止服务、释放锁、取消通知并清 `lan_server`；不随系统杀进程 sticky 恢复（见 06 §9 / 09 §3） |
| `RelayDownloadService`（FGS） | 在线转换/大文件自更新下载；可与 ConversionService 合并（转换任务本来就在 FGS 内） | 任务结束 | 临时下载可丢弃，重启后任务回 Queued |
| `UpdateInstaller` | 用户确认升级 | 拉起系统安装器后结束 | 已下载 APK 保留在 cache 供重试/取消清理 |
| `AppContainer` | `Application.onCreate` | 进程死亡 | 单例重建，从 Room/DataStore 恢复；启动清扫暂存 |

> 前台服务类型/权限/超时细目见 `09-android-platform.md`。

## 4. 关键组件职责

### 4.1 核心引擎（`core:engine`，纯 Kotlin）

| 组件 | 职责 | 桌面对照 |
|---|---|---|
| `ProbeParser` | 解析 ffprobe JSON → `ProbeSummary`（尺寸/旋转/帧率/编码/音频轨/字幕轨/图片字幕/stereo side data/field_order/时长/大小） | `ffmpeg/probe.rs` |
| `PresetValidator` | TOML → `Preset` + 字段校验（路径字段、id、extension、subdir） | `presets/mod.rs` |
| `StereoGeometry` | `eye_frame_dims`、`zimg_eye_geometry` 整数预算、decrease-fit、旋转宽高交换 | `input3d.rs`、`ffmpeg/command.rs` |
| `CommandBuilder` | `ConvertSpec → List<String>`（含 3D/Mono2D/字幕/音频/隔行/容器/元数据） | `ffmpeg/command.rs` |
| `StereoDetector` | 像素级 3D 排布检测（取样帧输入，返回 SBS/OU × Full/Half × Reversed + 置信度） | `stereodetect.rs` |
| `SubtitlePipeline` | 字符检测/转码、SRT→ASS、ASS 生成、SBS 双眼+深度偏移、seek 平移、样式串消毒 | `subtitles/*` |
| `DeviceCatalog` | 设备档（N3ds/Vita/Psp/Pc）与 `direct_play_ok`/`remux_ok`/`mb_rate` | `lanserver/device.rs` |
| `PageRenderer` | 设备页/播放页/在线页 SSR HTML（纯函数） | `lanserver/pages.rs` |
| `HlsPlanner` | 全时间轴占位、序号修正、缺口回填判定、会话重建决策（位置保留/播种策略） | `lanserver/transcode.rs` 纯逻辑段 |
| `OutputNaming` | 文件名清洗、去重 `_1.._n`、输出相对路径 | `app.rs`、`presets` |

### 4.2 进程管理（`core:platform`）

`ProcessSupervisor` 接口（可 fake 供测试）：

```kotlin
interface ProcessSupervisor {
    fun spawn(spec: ProcessSpec): ManagedProcess   // 程序路径、argv、env、工作目录
    suspend fun capture(spec: ProcessSpec, timeout: Duration): CaptureResult // probe/短任务；并行排空
    fun killAll(reason: KillReason)                 // 退出/停止服务
    fun signal(pid: Int, sig: Signal)               // SIGSTOP/SIGCONT/SIGTERM/SIGKILL（Os.kill）
    fun isAlive(pid: Int): Boolean
    fun listOwnChildren(): List<ChildInfo>          // 诊断/清扫（按命令行标记归因）
}
```

规则：
- **绝不**使用无超时/无排空阻塞读（对应桌面 `.output()` 禁令）。
- 取消看门狗 100ms 轮询（挂死 ffmpeg 无输出时 kill 仍生效）。
- `ManagedProcess.waitFor()` 返回后才回收 pid；先置 done 再 kill 的竞态由「已发出 kill 只作用于未回收 pid」原则消除（见 05 §8）。
- 所有 ffmpeg 启动时注入受控 `TMPDIR`（应用缓存）、`FONTCONFIG_FILE`、必要的字体/缓存 env；不继承不可控的用户环境。
- Android 侧信号用 `android.system.Os.kill(pid, OsConstants.SIGSTOP/SIGCONT/SIGTERM/SIGKILL)`（API 21+）。

### 4.3 队列与状态（`core:data` + `app` 控制器）

```kotlin
sealed interface JobStatus { Queued; Running(progress: Float, etaSecs: Long?); Done(outputUri: String); Failed(message: UserError, logTail: String?); Cancelled }
data class Job(
  id: Long, source: JobSource, presetId: String,
  subtitle: SubtitleChoice, audioTrack: Int?, input3d: Input3DFormat, output3d: Output3DFormat,
  status: JobStatus, interrupted: Boolean = false, createdAt: Long, order: Int
)
sealed interface JobSource {
  data class Local(val displayName: String, val stagedPath: String, val originalUri: String?, val sizeBytes: Long, val probe: ProbeSummary?): JobSource
  data class Remote(val site: Site, val vid: String, val pageUrl: String, val title: String, val durationSecs: Long, val uploader: String): JobSource
}
```

- `QueueController`：`StateFlow<QueueState>`；持久化（Room）在每次状态转移时写入；写失败记日志不崩 UI。
- 事件循环：`startAll()` → FGS 确保 → 顺序取 Queued → `convertJob()`；进度节流写内存态（每 ≥100ms）并在状态转移时落库；结束更新状态。
- **取消语义**（继承桌面）：取消旗是单次消费；worker 在任务起点消费清零，运行中置位必被观察（防「取消后立刻启动」竞态）；取消错误是类型化 `Cancelled` 而非字符串匹配。

### 4.4 串流服务器（`core:server`）

```
LanServer (接口：start/stop/status: StateFlow<ServerStatus>)
 ├─ KtorServer      路由表、Range/HEAD/Content-Type、静态/动态分片
 ├─ DeviceRouter    UA 嗅探、/3ds /vita /psp /pc 手动路径
 ├─ PageRenderer    index/player/online/diag HTML
 ├─ SessionManager  (item, dev) → StreamSession；锁内 check+预订；cap=4；wake 准入
 ├─ Transcoder      CommandBuilder(HLS 变体) + ProcessSupervisor；-progress 解析（日志）
 ├─ HlsAssets       分片/清单目录约定、占位 generation、序号、原子性
 ├─ SubtitleService VTT 抽取/轮询状态/语言标签
 ├─ CacheStore      缓存 key 计算、版本号、清扫
 └─ RelayBridge 接入点  远程输入走 core:relay 的 UpstreamBridge（server 仅保留 /relay/up/{key} 路由转发，见 4.5）
```

- 会话与门控规则在 `SessionManager` 纯 Kotlin（时钟/进程信号注入），HTTP 层只是映射。
- 服务器只读「队列投影」：`stream_library = 队列条目的投影`（桌面规则：串流 UI 不出现第二份文件清单）；Now Playing 从会话表生成。
- 路由全表、会话细节、缓存键、诊断页见 `06-lan-streaming.md`。

### 4.5 在线中继（`core:relay`）

```
RelayCoordinator
 ├─ RemoteResolver 接口（resolve / search / related / expandMulti / subtitles / versions）
 │    ├─ YtDlpPythonResolver（M0 首验：内嵌 Python + pinned yt-dlp；行为同桌面）
 │    └─ NativeKotlinResolver（备选：YouTube InnerTube/签名实现 + Bilibili API；第三方 GPLv3 extractor 未评审不引入）
 ├─ UpstreamBridge  loopback /relay/up/{key}：窗口化 range 代理（OkHttp）
 ├─ ProxyPolicy     分站三态解析 → OkHttp ProxySelector（direct 必须显式 None）
 ├─ ResolveCache    按 pageUrl 键，会话内 TTL 1h（桌面 http.rs 3600s）+ 签名 IP 绑定语义；网络变化/切站点代理清空（403 重解析为 Android 可选增强）
 └─ EphemeralStore  临时下载/字幕缓存（websubs 持久小文件；下载临时文件转码后删；relay 会话 TTL 15min）
```

- 远程 Job 的 `JobSource.Remote` 只存书签；播放/转换时由 `RelayCoordinator` 现解析（新鲜签名）。
- 远程 Auto 条目 3D 内容检测：独立串行 worker（不依赖 LAN 服务器），解析→带 headers/站点代理抽帧→`StereoDetector` 投票→仅当仍 `Auto` 且未检测时写回 `detected3d`；同时写回 `remote_rv` 共享解析缓存（详见 05 §4.3/07 §4.4）。
- 串流：解析 → 取流 URL 注册到 `UpstreamBridge` → `http://127.0.0.1:<serverPort>/relay/up/<key>` 作为 ffmpeg 输入。
- 转换：解析 → 经桥顺序下载到 `cache/relay-dl/<jobId>/`（进度 0–30%）→ 本地文件走统一转换（30–100%）→ 结束删临时（含失败）。
- 细节见 `07-online-relay.md`。

### 4.6 更新（`core:update`）

- `UpdateProtocol`：URL 构造、`rv1` 签名、响应消毒、semver 比较、公告选择（与桌面 `updatecheck.rs` 等价）。
- `AnnouncementNormalizer`：markdown→纯文本（与 `extract_announcement.py::md_to_plain` 同规则，金样测试）。
- `ApkUpdater`：状态机 `Idle → Prompt → Downloading(progress) → Verifying → ReadyToInstall → Installing → (Done/Failed)`；sha256 流式校验；失败清理暂存；调 `ApkInstaller`（PackageInstaller/Intent）。
- 每日最多一次：`DataStore.updateLastAttemptDay`（UTC 日）；自动检查失败静默；手动检查有反馈。

## 5. 端到端数据流

### 5.1 本地文件转换

```
用户 SAF 多选 / 系统分享
  → QueueController.addLocal(uris)
      → 复制到 filesDir/inbox/<uuid>/（查空间、进度可取消）
      → ProbeController 排队 ffprobe（超时 15s）
      → ProbeParser → Job(Queued, probe)
  → 用户点「开始转换」
      → 确保 ConversionService 前台
      → 取首个 Queued（跳过已取消）
      → 计算输出相对路径（preset.subdir/stem.ext，去重）
      → CommandBuilder.build(ConvertSpec) → argv
      → ProcessSupervisor.spawn(ffmpeg, argv, TMPDIR=staging)
      → 读 -progress 事件 → 进度节流更新 StateFlow/通知
      → 退出码 0 → 校验暂存产物存在/非空 → MediaStore 发布（RELATIVE_PATH，DISPLAY_NAME）
                    → 删除 inbox 暂存与 .part → Job.Done(outputUri)
      → 非 0/取消 → 删 .part；Job.Failed/Cancelled
```

### 5.2 局域网串流（本地文件）

```
掌机浏览器 GET / → UA → 设备索引页（读 stream_library 投影）
  → 点条目 → /player/{id} → <video src=/live/{id}/{dev}/index.m3u8>（Vita/PC）或直链（3DS/PSP）
  → GET /live/{id}/{dev}/index.m3u8
       → SessionManager.ensure(item, dev)：
            命中会话？touch（解除冻结）: 新建（准入检查 cap=4，锁内预订）
       → HlsPlanner 返回全时间轴清单（已转真实 EXTINF + 缺口占位）
  → 播放器请求 /live/{id}/{dev}/{seg}
       → ensure 会话已存在且分片就绪 → 返回 TS（若缺口→触发 seek_respawn/touch→等待）
       → 无分片请求超过门控超时 → 冻结会话（SIGSTOP）→ 零 CPU
  → 请求序号跳跃 → 杀旧 ffmpeg → 新 -ss 重启（-copyts 保时间轴）→ 位置保留重建（如布局变）
```

### 5.3 在线条目转换/串流

```
粘贴 URL → RemoteResolver.resolve → RemoteEntry(metadata) → Job.Remote（书签持久化）
播放（串流）: 请求 playlist → RelayCoordinator.resolveFresh(job) → 签名流 URL（vurl/aurl）
   → UpstreamBridge.register(target) → localhost relay URL → StreamSession(ffmpeg 输入=该 URL)
   → 临时分片目录（会话级 TTL）→ 观看结束/超时/停止服务 → 删除目录
转换: resolveFresh → UpstreamBridge.downloadToFile（窗口化顺序）→ 本地临时输入
   → 普通转换链 → 发布输出 → 删除下载临时
```

### 5.4 测试转换

```
详情页「测试转换」→ TestConversionScreen（只读参数摘要）
  → 点开始 → 读最新参数（当前 Job 的 preset/字幕/音轨/3D）→ 生成 ConvertSpec(seek=start, duration=len)
  → 输出 cache/test/preview_<preset>.<ext>（固定名覆盖）
  → 同一 ProcessSupervisor/进度事件，但独立 worker（不占队列）
  → 完成 → 成品 ExoPlayer 播放；另存→发布/分享；取消→kill；关闭/重开→覆盖清理
```

## 6. 并发与锁纪律（继承桌面审计教训）

1. **锁内不做 I/O、不调外部子系统**；会话锁内只做计数/预订/状态更新。
2. **check+预订必须同一锁**：并发上限不得「先查后插」；`pendingProducers` 预订在 map 锁内原子完成，RAII 式释放确保异常不泄漏配额（对应桌面 `ProducerAdmission`）。
3. **唤醒同闸**：touch/reprioritize 的解除冻结也受活动上限约束（满员拒醒，留挂起等下次请求）；拒绝文本纯 ASCII。
4. **进程状态与信号**：任何「对 pid 发信号」必须先确认该 pid 尚未 `waitFor` 回收；进程死亡后置 done 再回收；看门狗/取消/冻结共享同一 `ProcessHandle` 状态机。
5. **在途等待循环不静态绑定目录**：串流分片请求每圈重查 `session.dir`（位置保留重建后目录会变）。
6. **KV 版本纪律**：缓存键版本常量集中定义并在参数变更时 bump（见 06 §7）。
7. **单写者**：队列状态只由 `QueueController` 写；Room 写入串行化（Mutex/单线程 dispatcher）。
8. **进度通知节流**：避免高频 `notify`/重绘（≥100ms 或 1% 变化）。
9. **测试用进程归因**：进程计数断言必须按唯一命令行标记 + 父进程归属过滤（并行测试不数裸总数）。

## 7. 错误处理模型

```kotlin
sealed interface UserError {
  data class Network(val detail: String): UserError
  data class UnsupportedSource(val reason: String): UserError
  data class RegionOrAgeRestricted(val detail: String): UserError
  data class VideoUnavailable(val detail: String): UserError
  data class OutOfSpace(val needed: Long): UserError
  data class InvalidPreset(val message: String): UserError
  data class PermissionDenied(val which: PermissionKind): UserError
  data class ProcessFailed(val step: String, val exitCode: Int?, val logTail: String?): UserError
  data object Cancelled: UserError        // 非错误，展示为已取消
  data class Unknown(val detail: String): UserError
}
```

- 每层只抛类型化错误；UI 用三语映射展示（保留 `logTail` 可展开）。
- 进程失败必带失败步骤（spawn/参数/退出码），日志行包含完整 argv 的安全展示（长路径截断）。
- 与桌面一致：更新检查任何失败=无更新；在线解析错误人话化三类。
- 永不把堆栈直接暴露给用户；崩溃由全局处理器写文件。

## 8. 日志与诊断

- `AppLog`：内存环形缓冲（最近 2000 行）+ 可选持久文本（`filesDir/logs/retrovid.log`，轮转 2×1MB）；每行 `ts level tag msg`；含版本、任务 id 关联。
- 子进程 stderr 行收集进该任务 logTail（最近 N 行）。
- 崩溃日志：`filesDir/logs/crash-<epoch>.log`（设备型号/系统/版本/线程栈；无用户文件路径脱敏可选——保留便于排障）。
- 分享日志：设置页生成 `retrovid-diagnostics-<ts>.txt` 经 FileProvider 分享；不自动上传。
- 串流诊断：`/diag` 页与 `[3DS-DIAG]` 信标写入同一日志缓冲。

## 9. 与桌面模块对照

| Android 模块 | 桌面来源 | 移植策略 |
|---|---|---|
| core:model | `queue.rs` / `presets/mod.rs` / `input3d.rs` / `settings.rs` | 数据形状对齐；平台/序列化适配 |
| core:engine | `ffmpeg/{command,probe}.rs`、`subtitles/*`、`stereodetect.rs`、`input3d.rs`、`lanserver/device.rs`、`pages.rs`（纯函数段） | 逐函数改写 + 金样测试；参数/公式/常量不改语义 |
| core:server | `lanserver/{mod,http,transcode,mp4fast,subtitlevtt,qr,diag}.rs` | 规则/常量/不变量照搬；框架换 Ktor；进程换 ProcessSupervisor |
| core:relay | `lanserver/{remote,online,relaybridge,proxysense}.rs` | 协议与语义照搬；HTTP 客户端换 OkHttp；解析器可替换 |
| core:data | `settings.rs`、`tempclean.rs`、配置目录 | Room/DataStore/MediaStore 原生设计 |
| core:platform | `procx.rs`、`selfupdate.rs` 安装段、`worker.rs` 进程管理 | Android 平台实现 |
| core:update | `updatecheck.rs`、`selfupdate.rs` 下载段 | 协议逐字节一致；安装替换为系统安装器 |
| app/ui | `app.rs`、`ui/*` | Compose 重写；业务逻辑不落 UI |
