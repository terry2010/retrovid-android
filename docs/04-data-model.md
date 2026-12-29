# 04 · 数据模型、持久化与预设

## 1. 实体总览

| 实体 | 存储 | 生命周期 | 说明 |
|---|---|---|---|
| `Job`（队列条目） | Room `jobs` | 持久；用户移除/清已完成才删 | 本地文件或在线书签（Remote）；含每任务参数覆盖与状态 |
| `JobEvent`（事件/日志尾） | 内存 Flow；`logTail` 落 Room 列 | 任务级 | 进度不逐条落库（节流）；状态转移落库 |
| `Preset`（内置） | `assets/presets/*.toml`（只读） | 随应用 | 桌面 7 个预设原样 |
| `Preset`（用户） | `filesDir/presets/<id>.toml` | 持久；可删 | 与内置同 id 覆盖内置（桌面语义） |
| `Settings` | DataStore Preferences | 持久 | 语言/主题/默认预设/端口/代理/策略标志/更新字段/iid/自定义字幕样式 |
| `SubtitleStylePreset` | 设置内（JSON 列表） | 持久 | 名称 + 主色 + 描边色（桌面 `custom_subtitle_styles`） |
| `OnlineBookmark`（投影） | `Job` 表 Remote 行的投影（不另存副本） | 随 Job | 桌面 `settings.online_pushes` 对应；以 `jobs` 为唯一真相，移除时同步 |
| `QuickTerms` | DataStore（每站列表） | 持久 | 分站快捷搜索词 |
| `StreamLibrary`（投影） | 内存（由 Job 表派生） | 不持久 | 串流 UI/服务器唯一文件清单（队列投影） |
| `RelaySession` / `StreamSession` | 内存 + 临时目录 | 会话级 | 不持久；重启清扫 |
| `ResolveCache` | 内存 | 按 pageUrl 为键，TTL 1h（桌面 `http.rs` 3600s；直链签名自然寿命约 6h） | 不持久，IP 绑定语义 |
| `AppLog` / crash 文件 | 内存环形 + `filesDir/logs` | 轮转 | 可分享 |

> 设计原则：**只持久化用户意图与可恢复事实**（队列、参数、设置、书签、样式）；派生/临时/缓存/会话全部可重建并在启动/退出清理。

## 2. Preset 模型（与桌面 TOML 完全兼容）

### 2.1 结构

```
Preset
├─ meta      : id(字符串，唯一主键) / name / description / category / requires_sbs(bool, 默认 false)
├─ video     : codec / preset? / crf? / bitrate? / profile? / level? / pix_fmt? / fps(u32,0=保持?) /
│              width(u32,0=未指定) / height(u32,0=未指定) / filter_complex? / vf? / x264_params? /
│              color_primaries? / color_trc? / colorspace? / stereo_mode?(保留兼容字段)
├─ audio     : codec / bitrate / sample_rate(u32) / channels(u8) / loudnorm(bool, 默认 true)
├─ container : format / movflags? / extension
├─ output    : subdir
└─ subtitle  : default_mode("burn"|"mux") / font_size(默认 32) / font_name(默认 "sans-serif") /
               primary_color(默认 "&H00FFFFFF") / outline_color(默认 "&H00000000") /
               outline_width(默认 2.0) / margin_v(默认 20) / bold(默认 true)
```

- 未知字段：解析器忽略（向前兼容）；缺失字段用默认（桌面 `#[serde(default)]` 语义）；类型错误整份拒载。
- `video.fps=0` 表示不设帧率（3d-convert）；`width/height=0` 表示不指定画布（保留源/由滤镜决定）。
- 所有字符串字段按原文保留（预设可含 `filter_complex` 等高级能力——**这是有意能力面**，信任边界=用户显式导入预设动作，同桌面；不消毒过滤表达式）。

### 2.2 字段校验（移植桌面 `Preset::validate_path_fields`）

| 字段 | 规则 | 病理例（拒载） |
|---|---|---|
| `meta.id` | 非空；≤64 字符；禁 `/`、`\`、控制字符；**不**做纯点检查（空格/CJK/`.` 可作 id 字符，因 id 只嵌在文件名内不是路径成分） | `a/b`、`a\b`、`""`、含 `\n`、65 字符 |
| `container.extension` | 仅 `[0-9a-zA-Z]`，非空，≤8 | `mkv/../../x`、`.mkv`、空 |
| `output.subdir` | ≤64 字符；禁反斜杠、冒号、控制字符；禁以 `/` 开头；**每个路径成分不得全为点**（拒 `..`/`.`/`...`）；允许空成分/尾 `/`、CJK、空格 | `../evil`、`/tmp/evil`、`..\..\evil`、`a/./b`、`a:b` |
| 整体 | 任一失败 → 该文件拒载并记录 warning；内置不受影响；其它用户预设继续加载 | — |

> 对应桌面回归 `validate_rejects_pathological_preset_fields`：9 个病理（subdir 前 5 + extension 2 + id 2）拒载，5 个合法（CJK subdir、空 subdir、数字开头 extension、空格 id、CJK id）放行。

- 输出文件名 = `sanitizeFileName(stem_of_input) + (dedupeSuffix) + "." + extension`；清洗 MediaStore 不允许的字符（`/ \ : * ? " < > |`、控制字符、首尾空白/点），空名回退 `video`；CJK 保留。
- 路径拼接永远在「MediaStore `RELATIVE_PATH`」或「自有暂存目录」内部进行；不把用户字符串直接拼成绝对文件系统路径。

### 2.3 内置预设（原样自桌面 `presets/`）

| id | 名称 | 视频 | 音频 | 容器/子目录 | 备注 |
|---|---|---|---|---|---|
| `3ds-sbs` | 3DS (SBS 3D) | libx264 slow CRF16 High@3.1 yuv420p 24fps 800×240；`filter_complex` 模板 `[0:V]{SPLIT_TO_EYES};{STACK},format=yuv420p,setsar=1{SUBS}[v]`；`x264_params=aq-mode=3:aq-strength=1.0:qcomp=0.65:ref=4:bframes=4:no-fast-pskip=1`；bt709 色标 | loudnorm=true，libvorbis 128k 48k 2ch | matroska / mkv；`3DS/`；default_mode burn；字幕 30 | `requires_sbs=true`；**文件转换链保留模板 `setsar=1`，不追加 `setsar=1/2`/`frame-packing`**（`setsar=1/2` 与 SEI 仅串流链，见 05 §4.2/06 §4.2） |
| `3ds-2d` | 3DS (2D) | libx264 medium CRF20 High@3.1 yuv420p 30fps 800×240；vf `scale=800:240:force_original_aspect_ratio=decrease:force_divisible_by=2,pad=800:240:(ow-iw)/2:(oh-ih)/2` | loudnorm，aac 128k 48k 2ch | mp4 + faststart；`3DS/`；burn；字幕 38 | 普通平面视频 |
| `psp` | PSP (PlayStation Portable) | libx264 medium CRF20 **baseline@2.1** yuv420p 30fps 480×272；vf 同款等比装盒（baseline profile 本身禁 B 帧；预设文件**无** `x264_params` 字段——ref/bpyramid 保险只在串流设备档 `Psp` 显式 `ref=3:bframes=0`，见 06 §3.2） | loudnorm，aac 128k 48k 2ch | mp4 + faststart；`PSP/`；burn；字幕 24/边距14 | — |
| `psvita` | PS Vita (PlayStation Vita) | libx264 medium CRF20 High@3.2 yuv420p 30fps 960×544；vf 等比装盒 | loudnorm，aac 128k 48k 2ch | matroska / mkv；`PSVita/`；**mux**；字幕 50 | — |
| `o3ds-sbs` | Old 3DS (SBS 3D) | mpeg4 CRF5(=qscale) 24fps 400×240；vorbis | loudnorm，libvorbis | matroska / mkv；`3DS/`；burn | 老 3DS 软件解码档 |
| `o3ds-2d` | Old 3DS (2D) | mpeg4 CRF5 24fps 400×240；vorbis | loudnorm，libvorbis | matroska / mkv；`3DS/`；burn | — |
| `3d-convert` | 3D Format Converter | libx264 slow CRF15 High，保持分辨率/fps 0，无 vf；音频 **copy**（loudnorm 必须关） | codec copy | matroska / mkv；`3DConvert/`；burn；字幕 30 | `requires_sbs=true`；立体→立体（含 stereo_mode 元数据） |

> 上述字段值与桌面 `presets/*.toml` 逐项一致；修改预设时两侧同步（Android 内置即拷贝桌面文件）。`psp` 的实际 ref/bframes 约束以 `05 §3` 与桌面 `presets/psp.toml` 为准。

### 2.4 用户预设导入/导出

- 导入：SAF 选择 `.toml`（可多选）→ 读文本（UTF-8，去 BOM）→ 解析+校验 → 写 `filesDir/presets/<id>.toml`（同名覆盖提示）；失败逐文件报错不中断其余。
- 列表：`PresetRegistry` 内存合并（内置 → 用户覆盖同 id → 用户新增按文件名序）；每项标注来源。
- 删除用户预设：删文件；若覆盖内置则恢复内置。
- 分享/导出（P2）：`FileProvider` 输出 `text/plain`。
- 预设更新不影响已排队 Job 的 `presetId` 解析结果（每次转换按当前解析；UI 刷新摘要）。

## 3. 队列数据模型

### 3.1 `Job` 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long PK 自增 | 也用于串流 `/player/{id}`、URL 路径与目录名（十进制安全） |
| `kind` | `LOCAL` / `REMOTE` | 决定参数与 UI 图标 |
| `displayName` | String | 原文件名或在线标题 |
| `sourceKey` | String | 本地：稳定内容身份（原始 URI 字符串 + 大小 + mtime，或暂存路径）；远程：`<site>:<vid>` |
| `stagedPath` | String? | 本地：`filesDir/inbox/<uuid>/<file>`（入队时复制）；远程：null（书签） |
| `originalUri` | String? | 原始 SAF URI（仅记录/诊断，不依赖持续授权） |
| `sizeBytes` | Long | 本地大小；远端 0（未知，进队后按解析补充时长不补大小） |
| `remoteSite` / `remoteVid` / `remotePageUrl` / `remoteUploader` / `remoteDurationSecs` | 文本/数值 | 远程元数据（书签） |
| `presetId` | String | 默认取设置；可改 |
| `subtitleSource` | String（编码） | `none` / `embedded:<trackIndex>` / `external:<stagedSubtitlePath>` / `platform:<lang?>` |
| `subtitleMode` | `DEFAULT`/`BURN`/`MUX` | DEFAULT 取预设 default_mode |
| `subtitleStyleJson` | String? | Job 级覆盖：字号/颜色/描边/边距/字体/粗体/深度/样式名（空=预设默认） |
| `audioTrackIndex` | Int? | null=默认首轨 |
| `input3d` | String enum | `AUTO` / `FLAT_2D` / …共 15 值（见 2/05） |
| `output3d` | String enum | `AUTO` / `SBS` / … 共 15 值；仅在 `requires_sbs` 或立体输入有意义，普通 2D 预设为 AUTO |
| `status` | String enum | `QUEUED`/`RUNNING`/`DONE`/`FAILED`/`CANCELLED` |
| `interrupted` | Bool | 默认 false；进程死亡或 FGS `onTimeout` 恢复时置 true（状态回 `QUEUED`，UI「已中断（可继续）」），重新开始/成功后清除 |
| `progress` | Float | 0..1（完成态 1） |
| `outputUri` | String? | 完成后 MediaStore URI（`content://media/...`） |
| `outputDisplayName` | String? | 最终文件名（含去重后缀） |
| `outputRelPath` | String? | `Movies/RetroVid/<subdir>/<name>` 便于展示 |
| `errorCode` / `errorMessage` / `logTail` | String? | 人话错误与诊断尾 |
| `createdAt` / `finishedAt` | Long | epoch ms；排序用 `orderKey` |
| `orderKey` | Long | 队列顺序（入队递增） |

- 探测摘要 `ProbeSummary` 可缓存为 JSON 列（`probeJson`），避免重启重新探测；失效则重探。
- 远程书签镜像：桌面 `settings.online_pushes` 在 Android 无需第二份——`jobs WHERE kind='REMOTE'` 即书签源；站点页/设置管理读取该表。

### 3.2 Room 模式（示意）

```sql
CREATE TABLE jobs (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  kind TEXT NOT NULL,
  display_name TEXT NOT NULL,
  source_key TEXT NOT NULL,
  staged_path TEXT,
  original_uri TEXT,
  size_bytes INTEGER NOT NULL DEFAULT 0,
  remote_site TEXT, remote_vid TEXT, remote_page_url TEXT, remote_uploader TEXT,
  remote_duration_secs INTEGER,
  preset_id TEXT NOT NULL,
  subtitle_source TEXT NOT NULL DEFAULT 'none',
  subtitle_mode TEXT NOT NULL DEFAULT 'DEFAULT',
  subtitle_style_json TEXT,
  audio_track_index INTEGER,
  input3d TEXT NOT NULL DEFAULT 'AUTO',
  output3d TEXT NOT NULL DEFAULT 'AUTO',
  status TEXT NOT NULL,
  interrupted INTEGER NOT NULL DEFAULT 0,
  progress REAL NOT NULL DEFAULT 0,
  output_uri TEXT, output_display_name TEXT, output_rel_path TEXT,
  error_code TEXT, error_message TEXT, log_tail TEXT,
  probe_json TEXT,
  created_at INTEGER NOT NULL, finished_at INTEGER,
  order_key INTEGER NOT NULL
);
CREATE INDEX idx_jobs_status ON jobs(status);
CREATE INDEX idx_jobs_order ON jobs(order_key);
CREATE UNIQUE INDEX idx_jobs_remote_key ON jobs(source_key) WHERE kind='REMOTE';  -- 可选去重（应用层亦做）
```

- 写入串行化（单写者协程/Mutex）；状态转移先内存后落库，落库失败记日志并保留内存态重试。
- 启动恢复：`Running → Queued` 并置 `interrupted=true`（UI 标「已中断（可继续）」），`Done` 保持；`interrupted` 在重新开始/成功后清零；暂存/inbox 清理孤儿（无 Job 引用即删）；`.part` 清空。
- 迁移：Room schema 导出（`room.schemaLocation` 入仓）；每个版本迁移测试（`MigrationTestHelper`）；destructive 不允许。

## 4. 设置（DataStore）

| 键 | 类型 | 默认 | 说明 |
|---|---|---|---|
| `language` | String | `auto` | `auto`/`en`/`zh`/`ja`（未知回退 en） |
| `theme` | String | `system` | `system`/`dark`/`light`（桌面仅 dark/light；Android 默认跟随系统） |
| `default_preset` | String | `3ds-sbs` | 与桌面默认一致 |
| `lan_port` | Int | `8741` | 校验 1024..65535 |
| `lan_server` | Bool | `false` | 串流服务器运行标记（仅当前运行态；退出 App/停止服务清 false；不用于自动恢复） |
| `lan_autostart_on_app_start` | Bool | `false` | 可选：启动应用时开服务器（不是开机自启） |
| `proxy_youtube` | String | `auto` | `auto`/`direct`/URL（桌面语义：auto=省略/默认；direct=显式无代理；URL=显式代理） |
| `proxy_bilibili` | String | `direct` | 与桌面一致：B 站默认显式直连不参与代理 |
| `quick_terms_youtube` | String[] | `[]` | 快捷词（每行一词） |
| `quick_terms_bilibili` | String[] | `[]` | 同上 |
| `custom_subtitle_styles` | JSON | `[]` | `[{name, primary_color:"&HAABBGGRR", outline_color}]` |
| `install_id` | String? | Android ID 经单向哈希派生的稳定 UUID | 仅更新统计去重；v1.2.4.1 起由 Android ID（固定盐 SHA-256）确定性派生，同设备卸载重装不变；原始 Android ID 不上传；仍落盘到专用文件 `files/install_id.txt`（Auto Backup 作为兜底），device-transfer 排除 |
| `update_last_attempt_day` | String | `""` | UTC `YYYY-MM-DD`；每日至多一次（成败都计） |
| `update_skip_version` | String | `""` | 跳过版本（空=无） |
| `update_auto_check` | Bool? | true | 可选（桌面无开关；若加需三语） |
| `notif_prompted` | Bool | false | 通知权限引导是否已展示（平台流程） |
| `battery_guide_shown` | Bool | false | 省电设置引导是否已展示 |
| `diagnostics_enabled` | Bool | false | `/diag` 诊断页/信标开关（对应桌面诊断开关） |
| `schema_version` | Int | 1 | 设置迁移用（DataStore 自身无结构） |

- 设置读写接口同步缓存于 `SettingsRepository.state: StateFlow<Settings>`；写入立即持久（乐观看）。
- 代理 URL 校验：桌面 `proxysense::resolve_setting` 接受 `direct`、`http://`/`https://`/`socks*` 前缀 URL、其余按 `auto`（系统→env 探测）；B 站默认 `direct`、YouTube 默认 `auto`；Android 采用同三态及前缀集合，设置 UI 对非法 URL 拒绝保存（Android 的显式校验增强，标注差异）。
- `lan_server` 与前台服务：仅表示**当前运行标记**。启动成功写 true；用户停止、退出 App（Activity finish / 任务移除）、服务销毁或启动失败均清 false；v1.0.0.18 起 `StreamServerService` 使用 `START_NOT_STICKY`，不再按该标志 sticky 重启或自动恢复（见 06 §9 / 09 §3）。`specialUse` 串流无 `onTimeout`（6h 配额只影响 35+ 的 `mediaProcessing`/`dataSync` 转换服务，见 09 §3）。

## 5. 目录布局（应用存储）

```
filesDir/                                  # 应用私有（备份排除）
├── presets/<id>.toml                      # 用户预设
├── inbox/<jobUuid>/<originalName>         # 本地输入暂存（入队时复制；完成/移除/取消后删）
├── fonts/fonts.conf                       # 从 assets 解出的 fontconfig 配置
├── logs/{retrovid.log, crash-<ts>.log}    # 日志/崩溃
└── websubs/<hash>.srt                     # 平台字幕缓存（持久小文件，可随清理重置）

cacheDir/
├── test/preview_<presetId>.<ext>          # 测试转换固定名（覆盖）
├── staging/<jobId>.<ext>.part             # 转换输出暂存（显式 -f，成功发布后删）
├── relay-dl/<jobId>/<uuid>.mp4            # 在线转换临时下载（完成/失败/启动清理即删）
├── relay-sessions/<sessionKey>/           # 在线串流会话分片（会话/TTL 级，蒸发）
├── stream-cache/<cacheKey>/               # 持久串流缓存（跨会话复用，按 key 清理）
│     ├── done.flag  ├─ in-progress.flag  ├─ index.m3u8  └─ seg-*.ts / .tmp
├── fonts/ (fontconfig cache), fftmp/      # ffmpeg TMPDIR
└── update/<version>/RetroVid-<ver>.apk     # 更新下载暂存（校验后安装/失败清理）

filesDir/stream 缓存？  # 见下说明
```

**缓存位置取舍**：`stream-cache` 可能被长时间保留（跨会话命中收益大）且体积可观。放 `getExternalCacheDir()`/`cacheDir` 会被系统在存储紧张时清理——可接受（缓存可重建）；若希望更稳可放 `filesDir/stream-cache`。v1 采用 **`cacheDir/stream-cache`**（不占用户存储配额、系统可清），并在设置页提供「清理串流缓存」按钮；任何清理不影响队列/预设/书签。

- `stream-cache` 键含所有影响内容的维度（见 06 §7），与 `relay-sessions`（在线临时）物理分离——**在线会话永不复用持久缓存目录**（合规蒸发红线）。
- 所有 FFmpeg 输出写入自有暂存目录内的真实路径，成功后才 `MediaStore` 发布；不在外部公共目录直接写半成品。
- 外部存储输出（MediaStore）：`RELATIVE_PATH = Movies/RetroVid/<preset.output.subdir>`（Android 10+；API 26–28 用 `WRITE_EXTERNAL_STORAGE` 兼容路径或最小化为 `Environment.getExternalStoragePublicDirectory(DIRECTORY_MOVIES)`；M1 处理并在 Android 8/9 真机验证）。

## 6. 缓存键与版本纪律

| 键 | 组成 | 失效策略 |
|---|---|---|
| 串流缓存 `cacheKey` | 源内容身份（本地：稳定内容键/路径+大小+mtime；在线：页面 URL + vid + 解析后流标识或无缓存）+ `dev.key` + `Input3DFormat` + `Output3DFormat`（含 Mono2D）+ 布局档 + **版本串**（当前桌面 `"v9"`；Android 起 `"a1"`，随任何影响输出的参数变化 bump） | 版本 bump 后旧目录由清扫删除；用户清缓存 |
| Relay 会话目录 | `relay:<site>:<vid>:<jobId>` + `dev` + layout + 版本 | 会话结束/超时/TTL/启动清扫；不入持久缓存 |
| 平台字幕 | URL/vid + 语言列表 hash | 可手动清；文件存在即命中 |
| 测试输出 | `cache/test/preview_<presetId>.<ext>` | 覆盖/启动清理 |
| 更新暂存 | `cache/update/<latest>/<asset>` + 资产 sha256 | 校验完成安装后/失败清理/启动清不完整 |

- 所有输出相关规则改动（滤镜/参数/几何/元数据）必须 bump 版本串并在 PR 描述注明（桌面血泪：缓存 key 漏维度=旧缓存冷命中错内容）。
- 版本串常量化：`StreamCache.VERSION`；测试断言 key 含版本与格式维度。

## 7. 持久化与迁移测试清单

- Room：`Job` CRUD、状态恢复（Running→Queued）、书签去重、迁移 `v1→v2` 夹具。
- DataStore：缺键默认值、损坏/类型不符回退默认（类似桌面 `serde(default)` 健壮性）、并发写入串行。
- 预设：内置全部可解析；字段默认；9 个病理校验拒载/5 个合法放行（同桌面 `validate_rejects_pathological_preset_fields` 向量）；用户覆盖/删除。
- 设置：序列化往返；`custom_subtitle_styles` 增删改；`update_skip_version` 语义；`install_id` 重置。
- 目录/清理：孤儿 inbox/staging/relay 清理；清缓存不动队列。
