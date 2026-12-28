# 06 · 局域网串流（LAN Streaming）

> 掌机浏览器直接访问手机上的 HTTP 服务器，边看边转、拖动秒响应、不看就停。桌面源码：`../src/lanserver/{mod,http,pages,device,qr,transcode,mp4fast,subtitlevtt,diag}.rs`；设计与审计历史：`../docs/LAN_STREAMING.md`、`../AGENTS.md`。
> Android 版保留全部会话/门控/缓存/页面规则；替换的是 HTTP 框架（axum→Ktor）、进程管理（std::process→ProcessSupervisor+`Os.kill`）与保活外壳（前台服务）。

## 1. 目标与约束

**用户故事**：手机上已有（或刚转好）的片子，掌机开浏览器扫手机屏幕上的二维码（或输入地址）就能看；New 3DS 播 3D 片源自动切裸眼 3D；拖动进度 1–3 秒响应；不看了立刻停止占用 CPU/磁盘；全程不要求 root/homebrew（见设备矩阵）。

**硬约束（全部继承桌面，逐条测试锁死）**：
1. 观看才转，不看就停（watch-gated）：无观看活动 → 冻结（`SIGSTOP`）、不写盘、零 CPU；唯一唤醒源=新观看请求（touch）；永不自动恢复。
2. 并发活跃生产者 ≤ 4（转码+remux 合计）；冻结总数 ≤ 8（超出最老转 kill-suspend）；remux 豁免冻结（跑完分钟级自收敛，冻结的 remux 会永驻内存且 done 永不落盘）。
3. 无完整转码资产建设：不提供"后台把库全转完"的入口/逻辑；完整文件转换走主队列。
4. 串流 UI/服务器只有一份清单——队列投影（`stream_library`），不维护第二份文件列表。
5. 目录永不按规则重建：会话/缓存目录只能通过 `SessionManager.dirOf()`/键查询（hash 不可重建）。
6. 缓存键覆盖所有影响输出的维度；影响输出的参数变更必须 bump 版本串。
7. 请求等待循环绝不静态绑定会话目录（换代后目录变化）——每圈重解析。
8. 失败/取消/退出/被杀后无孤儿 ffmpeg、无残留挂载/临时目录（启动清扫 + 退出清扫）。

**设备支持矩阵（与桌面一致，真机清单见 10）**：

| 主机型 | 浏览器串流 | 文件转换路径 | 备注 |
|---|---|---|---|
| New 3DS / New 2DS（全尺寸） | ✅ 浏览器 HLS（Level 3.2，≤800×240 实证可播上限；自动 3D 靠 SEI） | ✅ 800×240 SBS MKV / 2D MP4 | 3DS 永远走 HLS（progressive seek 在其浏览器结构性失效） |
| 老 3DS / 2DS（2011） | ❌ 浏览器无 HTML5 video | ✅ 400×240 MPEG-4 MKV（o3ds 预设，homebrew 播放器） | 索引页仍可打开，但播放依赖 homebrew |
| PS Vita | ✅ 浏览器 / NetStream / SSSPlayer（HLS 自 2.50 起）；直接文件 URL 也可 | ✅ 960×544 High@3.1 MKV | 浏览器 `<video>` 需 `onclick=play` 规避起播怪癖 |
| PSP | ✅ 仅 homebrew Tilefinch 浏览器（极简 HTML 布局） | ✅ 480×272 Baseline@2.1 MP4（ref≤3、无 B 帧金字塔、AAC-LC） | 802.11b 带宽窄；实机首帧延迟长 |
| PC/未知 | ✅ 现代浏览器 | ✅（通用 720p 档直转） | 调试/兜底 |

## 2. HTTP 服务

### 2.1 启动/停止/端口

- 引擎：**Ktor Server CIO**（嵌入 `LanServer` 自己的 `CoroutineScope(SupervisorJob + Dispatchers.IO)`），绑定 `0.0.0.0`。
- 端口：设置 `lan_port` 默认 **8741**；占用时依次尝试 `base_port..base_port+9`（含首试共 **10 个**端口）；全部失败给明确错误（三语）；实际端口写入 `ServerStatus.port` 并用于 URL/QR。
- 启停：UI/通知开关 → `LanServerController.start()/stop()`；`stop` 取消服务作用域、等待 graceful shutdown（≤2s）→ **kill 所有会话 ffmpeg 及 remux 子进程** → 清活跃临时标记（保留缓存目录）→ 释放 WakeLock/WifiLock → 停前台服务（`ServerStatus.running=false`）。
- 状态（StateFlow）：`running, port, addresses(list), error, connections(active), sessions(now playing)`。连接计数用请求拦截/计数器中间件。
- 入口路由访问日志 `slog` 进应用日志（访问环：时间/客户端/设备/类型/条目标题/偏移/分片序号）供诊断 UI 查看。
- 仅局域网、无认证（同桌面）；串流页提示「同一 WiFi，公共网络慎用」；路径参数白名单（见下）与路径穿越校验照搬。

### 2.2 路由表（与桌面 `http.rs` 对齐）

| 方法与路径 | 处理器职责 |
|---|---|
| `GET /` | UA 嗅探 → 对应设备索引页（302 无；直接渲染） |
| `GET /{dev}` | 手动设备索引页（`3ds\|vita\|psp\|pc`，其它 404 unknown device path） |
| `GET /healthz` | `200 ok` 自检 |
| `GET /player/{id}` | 播放器页：按设备决策源（直发/remux/HLS）、字幕轨、升级轮询 JS、跳转链接；`Cache-Control: no-cache, no-store`；`?seg=N` 起播窗 |
| `GET /file/{id}` | 渐进文件（直发原文件/产物）；Range/HEAD/ETag；访问日志偏移推断 |
| `GET /vod/{id}/{dev}` | remux 产物 progressive 服务（Range）；touch 活跃证据；日志 |
| `GET /vodstatus/{id}/{dev}` | `1`/`0` 文本：会话完成（HLS VOD 可拖）或 vod 就绪 |
| `GET /live/{id}/{dev}/index.m3u8` | HLS 清单：触发/复用/重建会话 → 等待首清单（有缓存：本地 12s / 在线 30s；失败提前返回）→ 清单手术/占位/伪 VOD；在线条目走远程分支 |
| `GET /live/{id}/{dev}/{seg}` | 分片（白名单字符，拒 `..`/`.tmp`）；解析 seq → `note_seg_req` → 每圈重取 `dirOf` → 存在即回；缺失走等待/seek 重启/回填链；等待上限 90s |
| `GET /jumpbar/{id}/{dev}` | 动态跳转刻度 HTML 片段（ES5 轮询替换用） |
| `GET /livestat/{id}/{dev}` | 文本 `已产秒数\|done\|分片数\|总秒数`（player 页扩窗轮询） |
| `GET /sub/{id}` | 字幕 VTT（懒转换+缓存；无字幕 404） |
| `GET /substatus/{id}` | `1`/`0` 字幕就绪（subwatch 轮询→提示重载） |
| `GET /diag` | 诊断资产页（测试视频/清单/脚本：3DS 能力探测） |
| `GET /diag/asset.mp4` `GET /diag/hls/index.m3u8` `GET /diag/hls/{seg}` | 诊断资产（现场合成 testsrc 等，缓存；分片白名单） |
| `GET /diag/log?m=...` | 信标写入日志（**消毒：剥控制字符、限 512 字符**；`[3DS-DIAG]` 行；防日志伪造/磁盘放大） |
| `GET /online/{site}` | 在线站点页（搜索框+快捷词+已推送书签；见 07） |
| `GET /online/{site}/search?q=` | 机上搜索（阻塞解析放 IO；结果列表） |
| `GET /online/enqueue/{oid}` | 结果点击 → 入队（幂等去重）→ 303 重定向统一播放页 `/player/{id}`（附 ASCII HTML meta-refresh/链接兜底给不跟随 303 的旧掌机浏览器） |
| `GET /online/related/{oid}` | B 站相关推荐页（`oid`=OnlineState 搜索/相关结果图 id，非队列 job id；B 站 API 直连最多 12 条；YouTube/未知 id 404；桌面页面当前无入口链接；见 07 §5.4） |
| `GET /relay/up/{key}` | 窗口化桥上游端点（注册表按 key 临时目标；仅本机/局域网可访问需防滥用：key 随机不可猜、会话结束注销） |

公共响应要求：
- `Content-Type`：`.m3u8→application/vnd.apple.mpegurl`、`.ts→video/mp2t`、`.mp4→video/mp4`、`.mkv→video/x-matroska`、`.vtt→text/vtt; charset=utf-8`、HTML `text/html; charset=utf-8`。
- 缓存头：清单/分片/播放页/状态端点 `no-cache` 或不缓存；直发文件 `no-cache`（转换产物会被覆盖）。
- 分段/Range：支持单区间 `Range`（206 + Content-Range）、`HEAD`、`If-Range`；越界 416；静态服务可复用 Ktor `respondFile`/自写 `ServeFile`（M1 验证 Ktor 版本对 HEAD/Range/ETag 的语义；必要时自写严格 Range 实现）。
- 路径/ID 校验：`id` 为十进制；`seg` 仅 `[A-Za-z0-9._-]` 且不含 `..`；`.tmp` 永远 404；`site` 仅 `youtube|bilibili`；所有文件访问都限制在 `SessionManager` 给出的目录或自有缓存之内。

### 2.3 Android 网络与保活（见 09 细目）

- 地址收集：枚举 `NetworkInterface` 非回环、up 的 IPv4（WiFi `wlan0`、热点 `ap*`/`swlan*`/`softap*`/`wlan1+` 等——实现按设备实测）；**必须排除 VPN/虚拟接口（`tun*`/`ppp*`/`wg*`/`utun*`/`ipsec*` 等；不能靠私网段区分）**；**手机同时连 WiFi 并开个人热点时，热点接口私网地址优先于 `wlan0` 作为主地址/QR**（3DS 连的是热点网段，WiFi LAN 地址不可达）；`wlan0` 与其它物理接口仍列出供手动切换；串流页把 **Hotspot IP / WiFi IP / Other IP 分组成独立小节分别显示**（`IP (接口名)` 可选 chips，无地址组显示「未检测到」）；**服务器运行时只显示一个全屏宽度自适应 QR（默认热点 IP → WiFi IP → 其他；点上方地址 chips 可切换单一 QR，附 `类型·接口名`、`二维码内容: http://ip:port/` 与切换提示；v1.0.0.12 取代 v1.0.0.9 的多 QR 列表）**；QR 生成不得设置 ZXing `CHARACTER_SET=UTF-8`（会产生 ECI 段，3DS 相机不识别），URL 为 ASCII 用默认字节模式；串流页每秒刷新地址/QR（开热点后无需重进页面）；不显示 `127.0.0.1`；`0.0.0.0` 绑定失败/无网络给三语引导。端口与地址拼成 `http://<ip>:<port>/`。细节与 API 依据见 09 §10.1。
- **VPN 共存（标准 VpnService）**：VPN 只按 UID 接管手机内应用出站，3DS 经热点/局域网访问手机 `:8741` 是入站本地连接，通常不受影响；3DS 客户端出网不经标准 VPN（本产品不依赖——在线中继由手机内 RetroVid 出网）；在线解析要求 RetroVid 的流量能经 VPN（分应用代理需纳入）或 App 内代理。VPN 客户端的“阻止局域网/防火墙”、OEM 例外需真机验证；QR 不得用 `tun` 地址。见 09 §10.1。
- 无网络/仅移动网络：仍可绑定但提示「掌机需与手机同一 WiFi/热点」；飞行模式报错清晰。
- 前台服务：`StreamServerService`（`specialUse`，见 09 §3）；通知包含地址/「停止服务」/「复制地址」；运行期持 `PARTIAL_WAKE_LOCK` + `WifiManager.WIFI_MODE_FULL_LOW_LATENCY`（API 29+；低版本 `WIFI_MODE_FULL_HIGH_PERF`），停止释放。
- 热点场景（E-28，v1.0.0.6 用户裁决后仅系统个人热点）：**应用内本地热点（LOHS）/凭证展示/手工 SSID 密码输入已移除**；串流页只保留两步引导（打开系统个人热点设置并让 3DS 连接 → 扫码/输地址），系统热点按钮直达个人热点页；应用不申请 `NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE`、不读写热点凭证。服务器继续监听 `0.0.0.0`；`StreamScreen` 每秒刷新地址列表使热点接口地址自动成为 QR 主地址。
- Doze：FGS + 锁保持；不承诺 OEM 强杀名单（见 09 §5 引导）。

## 3. 设备适配

### 3.1 UA 嗅探（`DeviceKind`）

顺序匹配（小写化）：`tilefinch` → **Psp**；`playstation vita` 或 `psvita` → **Vita**；`nintendo 3ds` → **N3ds**；否则 **Pc**。手动路径 `/3ds /vita /psp /pc` 绕过嗅探。

### 3.2 设备转码档（`DeviceProfile`，与桌面 `device.rs` 同值）

| 设备 | max_w×max_h | profile@level | preset | crf | x264_params | 音频 | max_mb_rate（宏块率上限） | fps_cap 立体/平面 |
|---|---|---|---|---|---|---|---|---|
| N3ds | 800×240 | main@3.2 | `veryfast` | 19 | `ref=3` | aac 128k | 18000 | 24 / 30 |
| Vita | 960×544 | high@3.1 | `superfast` | 22 | （空） | aac 128k | 61200 | 30 / 30 |
| Psp | 480×272 | baseline@2.1 | `superfast` | 23 | `ref=3:bframes=0` | aac 96k | 15300 | 30 / 30 |
| Pc | 1280×720 | high@4.0 | `superfast` | 21 | （空） | aac 128k | ∞ | 0 / 0（不封顶） |

- 固定编码：`libx264 -preset <prof.preset>`（3DS 用 veryfast/CRF19 保清晰度，其余档保持 superfast；不引入硬件编码）；RGB/色彩与音频 `aformat=channel_layouts=stereo:sample_rates=48000,loudnorm=I=-14:TP=-1.5:LRA=11` + `-c:a aac -b:a <prof> -ac 2 -ar 48000`。
- 3DS 实机上限依据（历史实证）：854×480@24 宏块率 38880 → 032-2902 解码失败；自家 800×240@24=18000 可播；fps 未知（0）放行=漏报优于误杀。

### 3.3 直发/remux 门控（`decide` 播放决策）

```
decide(item, dev):
  if item.remote: return LiveTranscode(input=remote placeholder; 后续走解析→桥分支)
  if dev == N3ds: return LiveTranscode(input=原文件)   // 3DS 恒 HLS，且永不吃转换产物作输入
  // 以下仅 Vita/PSP/PC：
  if 已有转换产物 output_path 且 direct_play_ok(dev, 产物probe): return Progressive(产物)
  if remux_vod 已就绪且存在:                                   return Progressive(remux 产物)
  if probe(input) 且 direct_play_ok(dev, input) 且 mp4 已 faststart: return Progressive(input)
  if 已有转换产物 output_path: return LiveTranscode(input=产物)   // 产物优先降低实时转码负载
  return LiveTranscode(input=原文件)
```

- `direct_play_ok(dev, container, vcodec, w,h, acodec, pix_fmt, fps)`：`vcodec=="h264"` 且 `pix_fmt∈{yuv420p,yuvj420p}`（8-bit 门：hi10p 一律拒；空 pix_fmt 保守拒）；`acodec∈{aac,mp3,""}`；容器含 `mp4`/`mov`（浏览器系不接受 mkv 直发）；宽高 ≤ 设备上限；宏块率 `ceil(w/16)*ceil(h/16)*fps ≤ max_mb_rate`（fps 未知放行）；空 acodec 放行。
- `remux_ok(dev, vcodec, w,h,pix_fmt,fps)`：`h264` + 8-bit + 尺寸 ≤ 上限 + 宏块率 ≤ 上限（容器无关：mkv/webm 的 h264 可 copy 进 TS）；不看音频（HLS 音频重编/混流由会话决定）。
- `mp4faststart`：直发原文件必须 moov 在 mdat 前（假兼容文件走转码，避免起播慢/seek 死）。
- **N3ds 特别注意**：`decide` 首部早退返回 `LiveTranscode(item.input_path)`，所以 3DS 的 `tc_input` 优先为原文件（即使 `output_path` 存在也不用产物）；是否 remux 仍按 `remux_ok` 对原文件 probe 判定。其他设备才在 fallback 分支使用产物作实时转码输入。
- **转换成功删除 inbox 后的本地条目（v1.0.0.7 修复）**：Android 转换成功会删 `filesDir/inbox` 源暂存；投影保留该本地 Job（`buildLocalLibraryItem`：输入不存在但已完成输出副本存在仍生成 `LibraryItem`，经 `ensureOutputCopy` 从 `outputUri` 复制到 `cache/library/<jobId>.<ext>`）。`SessionManager.computePlan` 当输入缺失但输出存在时以输出为 `tc_input`（`layout=output3d.asInput3d()`、`probe=outputProbe`）；**3DS 在输出回退时强制编码（不 remux）**以重新注入 `frame-packing` SEI（MKV stereo_mode 元数据在 TS/HLS 中丢失），源身份用输出文件标识避免错配缓存。
- 直发/remux 判定全部用 probe 缓存（key=文件+mtime，容量上限 512 满则清）；探测失败走转码。

## 4. HLS 会话（`SessionManager` / `Transcoder`）

### 4.1 会话模型

```
Session {
  key/scopeDir: cacheKey(见 §7) 或 relay 临时 key
  dir, playlist(index.m3u8), segPattern("seg%05d.ts")
  mode: Encode | Remux
  child: ManagedProcess?（pid 注册；可 SIGSTOP/SIGCONT）
  suspended, done, failed, remux, ephemeral
  inputSecs: Double?, srcFps, interlaced, layout(Input3DFormat), outMono, dev
  lastReq/lastSeq（最近请求序号+时间，供位置保留重建）
  pending reservation 状态（RAII 释放）
  stderrTail(最近 N 行), startedAt, lastTouchAt
}
```

- 键：`(itemId, devKey)` → `Session`；会话目录由 `cacheKey` 哈希（见 §7）决定——**不可从 itemId 反推**，必须查 `dirOf(itemId, dev)`。
- 会话输入选择（`tc_input`）：本地非 N3ds：经 `decide`——转码分支产物优先（已缩放+loudnorm，转码负载大降），否则回原始；Progressive 分支的 `tc_input` 取 `input_path`；**N3ds 例外：`decide` 早退使 `tc_input` 优先为原文件（不用转换产物作输入）；仅当原输入已被转换后清理删除时回退到已发布输出副本并强制编码注入 SEI**。远程条目：经桥的远程 URL（ephemeral 会话，见 07）。
- 布局真相：`tc_input == item.input_path` → `item.input3d`（resolve 后）；否则（产物）→ `item.output3d.as_input3d()`（产物布局自知，不猜容器元数据）。**N3ds 输入存在时始终用 `item.input3d`**；输出回退时用 `item.output3d.asInput3d()`；`out_mono = (item.output3d == Mono2D) && tc_layout.is_packed_stereo()`。
- **remux vs 编码**：`can_remux = remux_ok(dev, probe(tc_input))`；`out_mono` 时强制编码（copy 无 vf 挂单眼提取）；否则 remux 会话（HLS copy 切片 + 音频 AAC 重编；`ensure_remux`）。

### 4.2 编码会话命令（对齐 `xcode_args`）

```
ffmpeg -hide_banner -nostdin -copyts -hwaccel <auto（Android/Linux；桌面 macOS 为 videotoolbox）>
  [-ss <t>] -i <tc_input> [-map 0:V:0 -map 0:a:0?]（本地；远程双输入：再发一次 -ss + -i <aurl> 并 -map 0:V:0 -map 1:a:0?；远程经本机桥故不注 -headers）
  -c:v libx264 -preset <prof.preset> -profile:v <prof> -level <level> -crf <crf> -pix_fmt yuv420p
  - `-x264-params <prof.x264 + ":frame-packing=3"（layout.is_packed_stereo() && !out_mono；prof.x264 非空时以 `:` 连接，空则只写 frame-packing=3）>`
  [-r <fps_cap>（仅源 fps 超 cap；cap=立体 packed? stereo : flat；按输出几何裁决，Mono2D 吃 flat）]
  -vf <vf>（立体：scale+setsar=1/2；平面/Mono2D：见下；interlaced 时前缀 yadif,）
  -force_key_frames expr:gte(t,n_forced*<SEG_SECS>)   // SEG_SECS=4 常量，勿写字面量
  -c:a aac -b:a <prof.audio_bitrate> -ac 2
  -af aformat=channel_layouts=stereo:sample_rates=48000,loudnorm=I=-14:TP=-1.5:LRA=11
  -ar 48000
  -f hls -hls_time <SEG_SECS> -hls_list_size 0 -hls_playlist_type event
  -hls_flags independent_segments+temp_file
  -hls_segment_filename <dir>/seg%05d.ts   // 选项-值相邻
  [-start_number <n>] [-t <limit_secs>（回填限时，历史/续转）]
  <dir>/index.m3u8
```

- **`-copyts` + `-hwaccel`**：都是输入前的全局/输入前选项（桌面 `xcode_args` 紧随 `-nostdin`）；`-copyts` 保留输入时间戳，世代统一时间轴（缺它输出 PTS 归零→播放器进度条 00:00/与分片全脱节）。
- **`-hls_flags independent_segments+temp_file`**：每片可独立解码（无前片依赖）；`.tmp` 原子 rename，分片存在的瞬间即完整（等待循环以 existence 为就绪判据安全）。`.tmp` 永不服务。
- **vf 形态（串流专用，勿与文件转换混淆）**：
  - **全幅 SBS 黑边检测裁剪（v1.0.0.14）**：**不按宽高比猜测**——仅对 `SBS`/`SBS_REVERSED` 且源宽高比 <3.2 的候选，用 ffmpeg 在 30%/55%/80% 时长采样多帧 320×180 灰度图；`LetterboxDetect.detect` 逐行检测纯黑上下条带（≤2% 亮像素、总高 5%–60%），`combine` 要求至少 2 帧条带一致（±3% 高度）才采信；得到实际黑边后计算偶数 `ActiveArea`，在 `scale=800:240` 前插入精确 `crop=w:h:0:y`（mono 同路径先裁黑边）；结果按 source/tc identity 缓存；无黑边视频（整帧 16:9、标准 32:9 全幅）不裁剪；`SBS_HALF` 不裁。
  - 立体 packed（Sbs/Ou 族，`!out_mono`）：`[0:V]stereo3d=<…>,scale=<maxw>:<maxh>:force_divisible_by=2,setsar=1/2`；Ou 家族先重排：`Ou→stereo3d=abl:sbsl`、`OuReversed→stereo3d=abr:sbsl`、`OuHalf→stereo3d=abl:sbsl,scale=iw:ih*2:force_divisible_by=2`、`OuHalfReversed→stereo3d=abr:sbsl,scale=iw:ih*2:force_divisible_by=2`；Sbs 家族已 SBS。`frame-packing=3`（SEI 45 type3）注入 → 3DS 浏览器自动裸眼 3D。**输出恒 SBS**。
  - 平面/Flat2D 输入：`scale=<maxw>:<maxh>:force_original_aspect_ratio=decrease:force_divisible_by=2,pad=<maxw>:<maxh>:(ow-iw)/2:(oh-ih)/2`（等比装盒；**不**加 setsar）。
  - Mono2D（`out_mono`）：`mono_eye_filter()`（同 05 §4.1）→ 平面装盒；**无 setsar=1/2、无 frame-packing**；fps 封顶吃 flat。
  - `interlaced`：`yadif,<vf>`（链首，先于 scale/stereo3d）。
  - `-x264-params`：profile 参数 + `frame-packing=3` 拼接（冒号分隔）。
- **remux 会话**：`-c:v copy`（H264 8bit 直拷），音频按档 AAC（或保留兼容音轨则 copy 的桌面规则），HLS 参数同上；`-copyts` 同；不冻结、不占冻结上限。
- **`-start_number`**：续转/seek 重启从指定序号续写；**`-t limit_secs`** 仅回填（填到洞尾即停，防越界重重转覆盖/冲突）。

### 4.3 清单生成/手术（纯函数可测）

- ffmpeg 原生 `index.m3u8` 只在分片完成时更新（实时 → event）。
- **合并清单 `merged_playlist(dir)`**：取磁盘上所有已完成分片（`seg%05d.ts`，按序号排序，**忽略 `.tmp`**），合成确定性清单：`#EXTM3U`、`#EXT-X-VERSION:3`、`#EXT-X-TARGETDURATION:<SEG_SECS>`、`#EXT-X-MEDIA-SEQUENCE:<首条序号>`（**必须重写为首条实际序号**——照抄当前世代头会序号错位）、每条 `#EXTINF:4.0,` + `seg%05d.ts`；无 ENDLIST（未完成）。
- **全时间轴窗口 `fullwindow(text, totalSecs, minSeq)`**：以总时长 `totalSecs` 计算应有分片数；已产条目保留真实 EXTINF，**洞与尾部统一写占位条目**（占位也引用对应序号路径，客户端请求时走等待/回填链自愈）；回填后用真实 EXTINF 替换占位。只有尾部补洞是旧 bug（中洞缺片令清单覆盖的媒体时间缩短，seek 1:05:00 整体错位）。
- **`rewrite_playlist_text(merged, startSeq)`**：`?seg=N` 播放——从 N 起重写清单（`MEDIA-SEQUENCE=N`，只保留 ≥N 条目）。
- **`vodify`（伪 VOD 窗）**：写 `#EXT-X-PLAYLIST-TYPE:VOD` 并加 `#EXT-X-ENDLIST` 的"完整片"形态，使播放器把清单当点播、原生进度条从第一分钟可拖（全设备统一；`fake_vod=true`）。未来分片 = 等待/seek 重启/回填。
- **完成态**：会话 `done`（ffmpeg 退出 0 且清单含 ENDLIST / 全部段）后直接服务原生/合并清单（不再预写占位，避免 probe 时长误差污染完成态）。
- 首清单等待：轮询清单存在，100ms 间隔；上限本地 120×100ms=12s、在线（ephemeral）300×100ms=30s；ffmpeg `failed` 立即返回 500 + stderr 尾（≤300 字符倒序取尾）；超时 503 `transcode warmup timeout`。
- 清单/分片响应 `no-cache`。

### 4.4 观看门控、冻结与唤醒（Android 使用 Unix 信号，语义同桌面 macOS/Linux）

- **touch**：分片请求（含 playlist/jumpbar/vod 请求）更新会话 `lastReq`/`lastTouchAt`；唤醒条件：
  - 会话已冻结（`suspended`）→ 尝试唤醒：**必须过唤醒准入闸**（`activeProducerCount + pendingReservations < 4`）；满员则拒醒（零代价，挂起态零 CPU，下次请求重试）。
  - 唤醒执行：有 child → `proc_resume`（`SIGCONT`）；无 child（kill-suspend 形态）→ 从磁盘 frontier 对应时间 `respawn` 续转（`respawn_locked`，走编码命令）；清 `suspended`。
  - remux 会话不冻结（`freeze_or_kill` 直接返回 false，不置 suspended），跑完即止。
- **冻结**：后台优先级巡检（桌面 3s 节拍；`reprioritize`）以 `last_touch` **90 秒活跃窗**判定：`now - last_touch < 90s` 视为活跃观看 → 保持运行/唤醒；超过 90s 且未完成 → 冻结：
  - 编码会话：`Os.kill(pid, SIGSTOP)`；置 `suspended`，**不杀**（保留内存进度，恢复瞬时）。**remux 会话豁免**（`freeze_or_kill_child` 直接返回 false，不置 suspended，分钟级自收敛跑完）。
  - 冻结总数超过 `MAX_FROZEN_PRODUCERS=8`（`enforce_frozen_cap_locked`：统计 suspended 且非 remux 的会话）→ 对最老的冻结会话执行 **kill-suspend**：杀进程并等待回收（`child=null`，保留已产分片与元数据，`suspended` 维持），唤醒走 respawn 从 frontier 续转（分片少转的几秒由回填/续转补齐）。remux 不冻结、不入此上限（`MAX_FROZEN_PRODUCERS` 注释：8 路≈1GB 上限内；remux 两平台豁免）。
  - 巡检/清理用注入时钟测试，不依赖真实 90s；完成/失败的会话从冻结计数移除。**完成产物是持久缓存资产，没有「完成后 30 分钟自动清」**（源码头注释与现役实现不符）：清理靠磁盘 LRU——`CAP_BYTES=8 GiB`、扫描节流 300s（见 §7）；失败会话 60s 后由 `evict` 清出内存。Android 保留同语义，可把上限做成按设备存储配置并显示在设置。
- **代码/测试要点**：冻结/唤醒/准入都在同一会话锁域内判定（`wake_admission_open` 持 map 锁）；任何对 pid 的信号只作用于未回收的 child；`suspended` 只能由门控置位（respawn 路径仅对 kill-suspend 会话）。
- 发送信号 API：`android.system.Os.kill(pid, OsConstants.SIGSTOP/SIGCONT/SIGKILL)`；子进程通过 `Process.pid()` 获取。

### 4.5 并发准入（严格 4）

- 常量：`MAX_ACTIVE_PRODUCERS = 4`。**活跃生产者定义（对齐桌面 `active_producer_count`）**：会话存在存活 child 且 `suspended == false` 且未终结（真实消耗 CPU 的单元；挂起态零 CPU 不计，done/failed 无 child 自然排除；remux 有 child 且未挂起=算活跃）；`pendingProducers` 是已过闸但尚未把会话写入 map 的预订数。
- 新建会话流程：**(同一 map 锁内)** 检查 `active_producer_count(map) + pending_producers < 4`；不满足 → 拒绝（返回 503 纯 ASCII 文本如 `busy: too many active streams`；**拒绝消息与所有串流转码错误信息只用 ASCII**——3DS 字体纪律）；满足 → `pending++`，**RAII `ProducerAdmission` guard**（异常/取消自动 `pending--`）；spawn 子进程 → 插入会话 map；guard Drop 时 `pending--`（入册后 child 计数接管，切换瞬间不重不漏）。
- 唤醒同闸（§4.4）；重试由客户端下次请求触发（合法并发观看天然低）。
- 现有会话的 seek/回填 respawn **不走**新建闸（同会话续持既有槽位）。
- 超时/失败/完成释放槽位；remux 完成即完成（不占）。
- 测试：并发 N=8 个 playlist 请求仅 4 个产生 ffmpeg；拒绝为 ASCII；释放后可成功；压力下无超发（锁内计数断言）。

### 4.6 seek 驱动、位置保留重建、请求等待

**(a) 顺序驱动（近未来分片）**：客户端请求 `seq` 尚不存在：
- 等待循环（上限 90s，**固定 120ms 轮询**，无退避）：每圈检查目标文件是否已存在（**存在性优先于 done 判断**——末片与 done 几乎同时，先判 done 会 404 错杀已存在的片尾分片）；每圈重取 `dir_of`（换代目录变化）并重解析路径；若会话状态（`state_of`）返回 done/failed 才 404，状态缺席=换代间隙瞬态继续等（90s 兜底）；`req_seq > 0` 且 `in_hole || req_seq - frontier > 45` 触发 `seek_restart`（远 future 阈值 45 片=3 分钟；seek_restart 返回 false 时防抖 1.5s 后重试；洞内或超阈值的 seek 无害回拉）。
- 缺口大（远未来/回填远）→ **seek_restart**：杀当前编码子进程（若在冻结则先解冻/KILL）、旧世代分片保留；以 `-ss <seq×SEG_SECS>` + `-start_number <seq>` + `-copyts` spawn 新进程（新世代）；记录缺口 `[0, seq)` 待回填；请求循环继续等目标文件出现。

**(b) 回填（backfill）**：当顺序编码自然退出（exit 0）后 `holes.txt` 非空，monitor 在同一会话槽位调用 `respawn_hole_locked`（`child` 替换，非并行第二编码器）：`-ss` 到洞头、`-start_number` 对应序号、`-t` 限时至洞尾（`limit_secs`，另加 `SEG_SECS` 余量防边界截断），产出原子 rename 进目录并核销洞；每次只取首个洞串行收敛。核心不变量：**同一会话任一时刻最多一个编码生产者**（seek/回填都是顺序替换）；洞边界与已产区域不重叠；回填 respawn 不额外占新会话配额。
- 清单占位自动指向这些缺口；回填完成替换 EXTINF。

**(c) 位置保留重建（改格式/布局）**：
- 触发：playlist 请求时发现会话当前布局 `(layout, out_mono)` 与投影要求 `(item.input3d/产物 as_input3d, item.output3d==Mono2D)` 不一致（用户在详情页改了输入 3D 格式、输出 3D 或 Mono2D 切换）→ **失配弃旧前先捕获位置**：`Session.lastReq`（`note_seg_req` 最近请求序号，来自分片请求）+ 缓冲前探回缩 `K = (seq - 2).max(0)`，钳制在片内/不越界；取消/杀旧会话（同 key 替换，新目录因 key 含布局/Mono2D 维度而不同），按 K 创建新会话并跳启（`start_number=K`，`-ss K*SEG_SECS`）。
- 三态播种：全新目录洞 `[0,K)`；部分目录前沿 `F<K` → 保留已有分片 + 洞 `[F,K)` + 跳启；前沿 ≥ K → 直接 K 起续转。
- **在途分片请求**：每圈重取 `dirOf(item, dev)`（绝不静态绑定旧目录）；新会话目录出现后按存在性/等待/seek 链继续，最终 200。
- 序号携带：**位置跨重建链必须携带原始请求序号**（跨多次快速翻转不得每翻一次回缩 2 片——用原始 `orig_seq` 而非本代 seq；`last_req: Option<(seq, Instant)>` 语义，桌面 v1.2 实证 `rapid_double_flip`）。跳启 `-start_number` 用回缩后的 K，但后续重建回缩基于携带的原始请求序号（钳制）。
- 回归锁：`flip_layout_rebuild_preserves_position`（改布局后不从零开始）、`flip_back_rebuild_jumps_past_partial_frontier`（F<K 保留+洞+跳启）、`rapid_double_flip_carries_position`（双翻不累损）、`inflight_segment_request_survives_rebuild`（在途 200 秒回而非 404/90s 死等）。

### 4.7 会话收尾与清扫

- ffmpeg 退出：成功（exit 0）→ `done=true`；失败 → `failed=true` 记录 stderr 尾。子进程 `waitFor` 回收由 supervisor 负责（不泄漏僵尸）。
- 退出码非 0 且因取消/替换 → 标记替换原因不写入错误给客户端（新会话接管）。
- **`.tmp` 残骸**：会话目录中结束/替换/启动清扫时删除 `*.tmp`。
- 会话目录清理：**没有按时间自动清完成品**（源码头注释「完成 30 分钟清」为过期描述）；由磁盘 LRU 按总上限 `CAP_BYTES=8 GiB` 驱逐最旧完成品（活跃度=done.flag/.warm 重写 mtime，无子进程的在内存会话跳过；扫描节流 300s）；失败会话内存 60s 清；Android 可按设备存储调整上限并显示在设置。**在线 ephemeral 会话另有 15 分钟无 touch 的 `relay_sweep` TTL**（见 07 §7；合规参数禁止调大）。巡检/清理用注入时钟测试，不依赖真实墙钟。
- 退出应用/停止服务：`SessionManager.shutdown()`（杀全部子进程 + join + 取消巡检），不删用户想要的持久缓存；只清在途 `.tmp`/活跃标记。
- **启动清扫 `sweepOrphanStreamProcs`**：Android 上被系统杀进程后子进程也可能变孤儿（ppid=1）。启动时列出进程（`/proc` 遍历或 `ProcessHandle`? Android 无 ProcessHandle API；用 `/proc/<pid>/stat` ppid + `/proc/<pid>/cmdline`），条件：**ppid==1 且 命令行含 ffmpeg 可执行路径/`retrovid` 标记与 `retrovid-hls`/会话目录标记**（给串流 ffmpeg 注入可识别的自定义参数/环境或路径特征；应用自己的存活子进程 ppid=本进程不匹配）→ `SIGTERM`（先礼后兵：保留分片收尾与 index 尾；超时再 KILL）。**绝不泛杀其它应用 ffmpeg**；多实例互不误伤（同包名另一实例的子进程 ppid=其进程 pid 非 1）。
- 测试：`tempclean_orphan` 类真实孤儿测试（无限输入 `-re` pacing 制造存活孤儿；静态 `-t 300` 会瞬间转完导致假阴性）；归因断言按命令行唯一标记过滤。

## 5. 串流字幕轨

- 源：Job 字幕源中 `EXTERNAL`（外挂/平台字幕文件）或 `EMBEDDED(trackIndex)`（文本轨）。图片字幕轨警告，不提供 VTT。
- `/sub/{id}`：懒转换 `ensureVtt`（缓存到会话外独立临时目录 keyed by item/更新）：外挂 SRT/ASS → 文本解码（UTF-8/GBK/BIG5 等，同 05 §5.2）→ 转 WebVTT（`WEBVTT` 头、cue id 可选、时间 `HH:MM:SS.mmm`、样式标签剥离/保留基本安全标签）；内嵌文本轨 → ffmpeg 提取为 srt/ass → 转 VTT；失败 404（浏览器静默忽略）。响应 `text/vtt; charset=utf-8`，`no-cache`。
- 播放页 `<track kind="subtitles" src="/sub/{id}" srclang label>`：
  - 外挂标签：文件名语言标记解析（`chs/zh-CN/zh-Hans/chi/zho` → 简体中文，`cht/zh-TW/zh-Hant` → 繁體中文，`eng/en` → English，`jpn/ja` → 日本語，`kor/ko` → 한국어 等；未标→`Subtitles`）；三语 UI 语言下友好名（桌面 `sub_label` 规则移植）。
  - 内嵌标签：probe `language`+`title` → 友好标签（`Track N`/`und` 兜底）。
- **3DS 限制**：中文（简体）字幕在 3DS 浏览器显示豆腐块（系统字体无字形）——索引/详情/设置给说明：中文可读字幕请用「文件转换·烧录」。不要试图在串流页提供字体/烧录（烧录只属转换链路）。
- **播放中挂载字幕（subwatch）**：页面加载时无 `<track>`（`SubtitleProjection==None`）的远程/本地条目，播放页 JS 轮询 `/substatus/{id}`（桌面 `setInterval(..., 8000)` = 8s 间隔）：由 0→1 时显示提示条「Subtitle added - tap here to enable」（点击重载页面启用）；动态注入 track 在 3DS 内核无解——严禁投入动态加轨。已有 track 的页面不注入 subwatch。
- 页面 JS 约束：ES5 兼容（3DS 内核 2012 时代）；不依赖 `fetch`/Promise/`let`；用 `XMLHttpRequest`/inline 轮询；内联脚本转义（`</script>`、引号、换行）；所有动态文本 HTML 转义。

## 6. SSR 页面规格（`PageRenderer`，纯函数）

- 所有页面输出 `<meta charset="utf-8">`、`<meta name="viewport" content="width=device-width,initial-scale=1">`；**3DS 页面 UI 文案以英文为主，按桌面现役源码允许英日双语提示**（`hint3d` 为英/日两行；错误条 `エラー発生 / error`；测试断言禁止简体中文 UI 如「转码中」）；禁止 dingbat/emoji/Unicode 箭头符号（用 CSS border 三角 `PLAY_TRI`/纯文字）；不引入外部资源/CDN/字体/图片（不用内联 SVG）。用户内容（片名/标题）原文 HTML 转义；**字幕轨语言标签走 `sub_label`/`embedded_track_label` 映射**（`简体中文/繁體中文/中文/English/日本語/한국어…`，含中文时在 3DS 有豆腐风险，属桌面同款已知限制并在 UI 说明）。
- **首页/索引页**（`pages.rs::index`）：输出顺序 = 标题（`RetroVid` + 设备标签）→ 视频行（每行按 `decide` 的徽标：`direct`/`ready`/`live xx%`，链接 `/player/{id}`）→ `<hr>` + **在线区**（标题 `Online`，YouTube/bilibili 两个字符徽标+文字链接，**位于片库列表之下**——源码注释「站点卡在片库之上」与实现不符，以调用序为准；**PSP 分支不渲染在线区**，站点页 `/online/{site}` 仍直达）→ `/diag` 链接；非 PSP 还附手动设备入口 `/{3ds,vita,psp}`。
- 设备页形态：`/vita` 现代 `<video ... onclick="this.play()">` + 直链；`/3ds` 纵向单列大触控目标、裸 `<a>` 直链（点链接进播放页）；`/psp` 极简流式 HTML（无 flex/grid/复杂 CSS）；`/pc` 普通现代页（带时长/状态/直链/调试信息）。文件名显示经 HTML 转义，链接用 id，CJK 文件名不拼进 path。
- **播放页** `renderPlayer(name, src, dev, track, upgrade, stereo, jumps, tail)`：
  - `<video>`：**全设备统一 `width:100%;background:#000`**（桌面 `43e0eda` 回退：800×240 SBS 高度优先/宽溢出方案在 3DS 320px 视口被硬裁切、`bsw=800` 布局崩、PLAY 按钮消失、只见左眼局部；现役源码注释「暂回退 width:100% 保可用性，立体正确呈现路径待研究」）；PLAY 按钮是视频下方普通流内块（`width:100%` 样式），**不做 `position:fixed` 浮层、不做 `height:240px;width:auto;max-width:none`**（旧 AGENTS #207 与 43e0eda 后的源码冲突，以源码为准）。Vita 带 `onclick="this.play()"`；3DS 页面底部提供同名 `<a href="{src}">` 直链兜底。
  - 无 JS 依赖可播放；增强 JS（ES5，禁 ES6+ 语法）：`/livestat` 每 5s 轮询显示「transcoding 已产/全长」黄条；`done` 且用户未在 8s 内拖动过时以 `playlistUrl?w=<epoch>` cache-bust 重载当前 HLS 保持位置（不整页刷新）；`/jumpbar` 每 5s 轮询刻度（初始静态快照 + 动态生长）；`jumpTo(secs)` 窗内 `currentTime` 跳、窗外重载扩窗；subwatch；error/stalled/viddim 信标经 `/diag/log` 回传。
  - 状态提示：`direct`/`ready`/`live xx%`；3D 提示（`stereo` 标志：英日双语 `3D video: if not auto-detected, tap 3D Display (bottom-right) → Side by Side` / `3D映像：…`）；**升级机制 `PlayerUpgrade { livestatUrl, jumpbarUrl, playlistUrl }`**：初始为 LiveTranscode 时注入；完成态 HLS 重载后仍由同一页面 `decide` 判定——重新打开页面若命中 Progressive（`output_path`/`vod`/faststart 输入）则 src 直接给 `/vod/{id}/{dev}` 或 `/file/{id}`。
  - 跳转刻度（`jump_links`）：总时长优先（probe 已知）均分 8 个点，标签 `M:SS`，去重（短时长/异常跨度防溢出——u64 中间算术）；probe 失败退化已产区域；`?seg=N` 起播窗；跳转链接 UI 文本纯 ASCII。
  - `esc_js`/`esc_html` 函数级测试（防止 `</script>` 越狱/引号逃逸）。
- **在线页**（`/online/{site}`、搜索结果、入队、相关推荐）：见 07 §5。页面文件顶部旧注释写「无中文/日文宽字形保障」，但实际 `hint3d`/错误条按桌面真机经验用英日双语（3DS 日系字体可显示日文，简体中文豆腐）；Android 重写保持源码现役形态并补渲染锁。
- **诊断页 `/diag`**：生成探测用资产（合成测试 MP4/HLS：testsrc 色彩条/几何标记，缓存自有目录；分片白名单）；页面含在 3DS 上回传能力探针（viddim/seek/hls 等）的 ES5 脚本，结果经 `/diag/log?m=` 写日志。浏览器诊断自检项与桌面 `diag.rs` 对齐移植。
- 页面不缓存：`no-store, no-cache`（3DS 会缓存旧页）。

## 7. 缓存键与存储布局

```
StreamCache.VERSION = "a2"          # 任何输出规则改动 bump；a2=3DS veryfast/CRF19 与全链路 fps 封顶
cacheKey = sha256(
    "retrovid-stream" | VERSION |
    sourceIdentity |                 # 本地：稳定内容键（原始 URI + 大小 + mtime；或暂存路径+size+mtime）
                                     # 在线：不缓存持久分片（ephemeral），不参与此 key
    dev.key | tcInputIdentity |      # tc_input（产物或原文件）身份
    layout.name | outMono |          # Input3DFormat（判別式到变体）+ Mono2D
    profileSignature                 # 设备档关键参数摘要（可选；改档即 bump VERSION 亦可）
)
```

- 缓存目录：`cacheDir/stream-cache/<cacheKey>/`；结构：分片 `seg%05d.ts`、`index.m3u8`、标记 `done.flag`、`in-progress.flag`（**内容=写入方 pid**；巡检 30s 节流刷新 mtime 心跳）、`meta.json`（输入时长/布局/dev/版本）。并行/重启时 `in-progress.flag` mtime 新鲜（<120s）**且其 pid 存活** → 他方正在活跃转码：建立「消费端会话」共享产物（child=null，不占生产者槽、不 spawn）；flag 老化或 pid 已死 → 视为孤儿残骸，清理重开（mtime 只是粗略代理，真判据是 pid 存活——app 退出立即重开场景的实证根修）。**在线会话**目录：`cacheDir/relay-sessions/<relayKey>/`（key 含 site/vid/job id/dev/layout/mono/version；**无 touch 15 分钟后 `relay_sweep` 整目录删**，结束即删）——与持久缓存物理分离。
- 完成判据：`done.flag` + 清单含 ENDLIST（双条件）；`in-progress.flag` mtime<120s 视为活跃生产（他实例/重启判活）；超时无心跳视为孤儿可清。
- 命中：`ensure` 发现缓存目录 done 且版本/布局匹配 → **不 spawn ffmpeg**，直接服务（观察：客户端起播零延迟、无新进程）。
- 缓存失效/清理：版本 bump 清理旧版本目录；清缓存按钮；磁盘 LRU 上限默认 **8 GiB**（`CAP_BYTES=8*1024^3`，扫描节流 300s，跳过内存中活跃会话；按设备存储可配置并显示设置）——LRU/超限清；**完成品没有时间过期**，只有 LRU 淘汰；不在线持久缓存。
- 路径不可重建：`dirOf(itemId, dev)` 查会话/缓存索引；测试断言不手拼缓存路径。

## 8. 诊断与可观测性

- 统一 `slog`（内存环形 + 可选文件）：访问日志环（最近 N 条：ts/peer/device/type/item/offset/seq）；会话事件（spawn argv 完整一行、seek、freeze、wake、respawn、cap 拒绝、缓存命中、失败 stderr 尾）；`[3DS-DIAG] <sanitized>` 信标。
- `/diag/log?m=` 消毒：控制字符剥离、限 512 字符；写入日志与访问环。
- 串流页（应用内）诊断（`diagnostics_enabled`）：展示状态/会话/最近日志/信标；可分享日志文本。
- 关键排查入口：`/livestat`（产速/完成）、`/jumpbar`（刻度可见性）、`/vodstatus`、`/healthz`。

## 9. Android 宿主服务与生命周期

- `StreamServerService`：`onStartCommand` → `startForeground(notification)` 立即（<5s）；启动 `LanServerController.start(port)`；**`START_NOT_STICKY`**（绝不因系统 sticky 重建自动恢复串流）；`specialUse` **无系统超时**（不实现/不依赖 `onTimeout`）。
- **退出 App 即停串流（v1.0.0.18 用户裁决）**：`MainActivity.onDestroy` 且 `isFinishing` → `StreamServerService.stop(context)`；根页面按 Back 由 `BackHandler` 调 `finish()` 真正退出；`StreamServerService.onTaskRemoved`（最近任务划掉）→ 停止服务器/释放锁/取消通知/`stopSelf`；`stopServerInternal` 总是清 `lan_server=false`；系统杀进程后因 `START_NOT_STICKY` 不重启，且 `MainUi` 不再按 `lan_server` 自动恢复；重新进入 App 必须手动点「启动服务器」。
- **后台存活（Home/锁屏）保持**：仅按 Home/熄屏（Activity 未 finishing、任务未移除）时前台服务继续，锁屏串流可用；进程被系统回收不再 sticky 恢复。
- 通知：标题 `RetroVid streaming`/运行中；文本地址；动作「停止」（PendingIntent → Service stop）「复制地址」；点击打开应用串流页；退出/停止时取消。
- 屏幕关闭：保持 partial wakelock + wifi lock；锁只在 `running==true` 期间持有；`stop`/`onDestroy`/`onTaskRemoved` 必须释放（try/finally）。
- 系统低内存杀 UI（Activity）：若进程未死且服务仍存活，Activity 重建后从 `AppContainer.serverStatus` 恢复界面；若进程被杀则服务不再 sticky 重启，UI 回到已停止。

## 10. 测试与验收（对应 01-E 与 10）

- 单元（JVM，无网络/进程）：UA 嗅探；`direct_play_ok/remux_ok` 门控矩阵（含 hi10p、60fps 宏块率、fps 未知）；`DeviceProfile` 常量与 xcode argv 金样（立体/平面/Mono2D/隔行/fps 封顶/`frame-packing=3`/`setsar=1/2`/`yadif`）；HLS 清单合并（MEDIA-SEQUENCE/忽略 .tmp/缺号）；`fullwindow` 中洞/尾部占位；`rewrite_playlist_text`/`vodify`；`jump_links` 去重与溢出；页面渲染转义（`</script>`/引号/中文 URL 编码）；`mono_eye_filter` 全族；准入计数（模拟锁内并发）；缓存键含全部维度与版本；3DS 播放页断言 `width:100%`、无 `height:240px`/`max-width:none`/`position:fixed` 溢出方案、`hint3d` 英日形态、禁简体中文 UI 文案（如「转码中」不存在）；首页在线区在片库列表之后且 PSP 不渲染。
- 集成（JVM + Ktor testApplication + fake supervisor）：
  - 4 并发上限/第 5 拒绝 ASCII/释放后再成功；唤醒同闸（满员拒醒，空位后下次 touch 醒）；
  - 状态机/门控：全局 3s 巡检、`last_touch` 90s 活跃窗、挂起→冻结→新请求唤醒（注入时钟触发巡检）、8 冻结上限转 kill-suspend 最老优先、remux 不冻结不计数、在线 ephemeral 15min TTL 清扫、完成品磁盘 LRU 8GiB（注入容量测试不扫真实缓存）；
  - seek_restart 请求链（`-ss`/`-start_number` 参数出现）；回填洞不越界（`-t`）；位置保留重建（三态播种、在途请求换目录后 200、快速双翻不自损）；
  - 会话替换/取消/停止服务无残留 child；
  - `/file` `/vod` Range/HEAD/416；`.tmp` 拒绝；路径穿越拒绝；`/diag/log` 消毒（控制字符剥离/512 截断）。
- 仪器/真机（arm64 真 ffmpeg）：新 3DS 实机 2D/3D/自动 SEI/字幕轨/拖动 1–3s/首播 <数秒；Vita 浏览器/NetStream；PSP Tilefinch；熄屏 10 分钟不断流；停止服务无 ffmpeg 残留；切后台/杀 UI 后服务继续；热点场景地址可达。
- 手测清单：`/diag` 在真机跑一遍（viddim/seek 探针）并回传日志；中文字幕烧录 vs 浏览器豆腐说明一致。
