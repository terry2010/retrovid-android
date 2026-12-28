# 07 · 在线中继（YouTube / Bilibili → 掌机）

> 现役桌面真相：`docs/URL_RELAY.md` §13（2026-12-24 架构合并）与 §11–12 实战验证。**在线条目就是队列条目（书签）**；播放/转换时重新解析（直链 6h 过期 + IP 绑定）；两站所有远程输入统一经**本机 loopback 窗口化桥**；临时数据观看/转换结束即蒸发。
> Android 版保留同一协议/选择规则/蒸发边界；网络客户端换 OkHttp；解析器做成可替换接口（见 `03` §5）。

## 1. 产品形状（现役）

```
入口 A Android 首页「粘贴视频网址」按钮（「添加视频」左侧）→ 弹窗输入/粘贴 YouTube/Bilibili 页面 URL（含短链/多P）→ 解析元数据 → 入队（队列合并）
入口 B 掌机站点页：/online/{site} 搜索框（SSR GET 表单）→ 结果点加入队 → 重定向播放页
入口 C 快捷搜索词：设置页分站预配 → 站点页显示为可点链接 → 点即搜
入口 D 已推送/书签列表：站点页「推送的片子」= 队列里 Remote 条目

出口：点条目 →（串流实时转码）或（转换任务：临时下载→转码→删临时）
```

- **在线条目与本地文件同队列、同详情页、同参数**：每条可独立改预设/输入 3D/输出 3D/字幕/音轨，并把参数写入书签持久化（`remote_projection_carries_layout` 语义）。
- **书签语义**：队列只存 `site + vid + 页面 URL + 标题 + 时长 + UP 主`，**不存签名直链**；每次播放/转换现解析（fresh URL）。
- **蒸发红线**：串流临时分片与转换临时下载都属于会话级临时数据，结束/失败/超时/启动清扫即删；TTL 是合规参数不是性能参数——**永不调大，永不把在线会话目录并入持久缓存**（代码注释标注）。
- 用户裁决（§13.1 旧文档已过期，以 v1.2 源码为准）：在线视频允许**用户显式**转换（下载临时→转码→删）；不做下载留存/归档；不支持直播；**远程 Auto 条目自动做内容级 3D 检测**（v1.2 独立串行 worker：新鲜解析+headers/代理抽帧投票，写回 `detected3d` 与共享 `remote_rv`；手工指定永远优先；详见 05 §4.3）；不导入 cookie/登录/付费内容、不绕 DRM。

## 2. 模块与接口

```
core:relay
├─ RemoteResolver (interface)               ← 唯一解析边界（mock 可替换）
│    suspend fun resolve(pageUrl): RemoteVideo
│    suspend fun search(site, query, limit): List<RemoteEntry>
│    suspend fun related(site, vid): List<RemoteEntry>
│    suspend fun expandMulti(url): List<RemoteEntry>?      // 多P/列表：null=单条
│    suspend fun fetchSubtitles(pageUrl, langs, destDir, stem): List<Path>  // 平台字幕
│    fun version(): ResolverVersion
├─ YtDlpPythonResolver (M0 首验) / KotlinResolver (备选)
├─ ProxyPolicy                              // 分站 auto/direct/url → OkHttp proxy 配置
├─ ResolveCache                             // 按 pageUrl 键的 RemoteVideo，TTL 1h（失效重解析）
├─ UpstreamBridge                           // 注册表 + /relay/up/{key} 窗口化代理
├─ RelaySessionStore / downloadToFile       // 临时目录注册/清理/顺序窗口下载
├─ EphemeralCleaner                         // TTL/结束/启动清理（绝不入持久缓存）
└─ OnlineService                            // 搜索/相关结果图（内存、按结果 id 点击自增）
```

### 2.1 解析数据类型（对齐桌面 `RemoteEntry` / `RemoteVideo`）

```kotlin
enum class Site(val key: String) { YOUTUBE("youtube"), BILIBILI("bilibili") }

data class RemoteEntry(
  val site: Site, val vid: String, val url: String,      // 页面 URL（书签真相）
  val title: String, val durationSecs: Long, val uploader: String
)
data class RemoteVideo(
  val entry: RemoteEntry,
  val videoUrl: String,            // 视频流直链（视频，或含音频的合并轨）
  val audioUrl: String?,           // 分离音频轨（视频为纯视频时）
  val headers: List<Pair<String,String>>,  // 上游所需头（UA/Referer/…；桥使用，不进 ffmpeg）
  val fps: Double, val width: Long, val height: Long
)
```

### 2.2 错误分类（三语人话）

`VIDEO_UNAVAILABLE`（视频不存在/已删除/私有/格式池空）→「视频不存在或不可用」；`REGION_OR_AGE`（地区/年龄限制）→「该视频受地区或年龄限制」；`VERIFICATION_REQUIRED`（YouTube 要求登录/人机验证，如「Sign in to confirm you're not a bot」）→「YouTube 要求登录或人机验证后才能解析此视频」；`NETWORK`（网络/超时/代理/解析器失败/yt-dlp missing）→「网络失败，请检查网络或代理设置」；原文进日志。文案三语齐备；永不把堆栈/解析器原始 stderr 直接当 UI 文案（可展开诊断日志）。

## 3. 解析器（`RemoteResolver`）

### 3.1 行为规范（与桌面 `remote.rs` 对齐，无论底层实现 A/B）

- **resolve(pageUrl)**：
  - 桌面：`yt-dlp -j --no-playlist <url>`（超时 30s；输出必须并行排空——500KB+ JSON 会塞满 64KB 管道导致死锁；取消可杀）；
  - 解析 JSON 首行：`title`（缺省 `untitled`）、`id`、`duration`、`uploader|channel`；`formats[]` 为空 → `VIDEO_UNAVAILABLE`；
- **格式过滤**：`protocol` 含 `m3u8` 的整类排除（HLS 清单=播放列表文本，且分片是直链会绕过桥）；空 `url` 跳过；
  - **选型**：视频格式按 `height_score`（0：`0 < h ≤ 480`，1：其它含 0 未知）→ ≤480 池内**越高越好**，超 480/未知池内**按 height 越低越好**（0 未知最低）→ `avc*` 编码优先（0 vs 1）；取排序第一；若其 `acodec == "none"` 则补音频轨：纯音频按 `abr` 降序（`tbr` 次序）；
  - **headers**：选中的视频格式 `http_headers` 串（`"K: v\r\n"` 形式；ffmpeg `-headers` 同构）优先，空则取音频格式；**UAA/UA 原样使用，不手工拼**；
  - **B 站硬约束**：`site == Bilibili` 且 headers 非空 → 追加 `Range: bytes=0-\r\n`（无 Range 裸 GET 被 B 站 CDN 567 拒；桥自己管理 Range 时解析层不再需要，但桥上游恒带 Range 即可——Android 统一经桥，由桥在请求层始终发 Range，不依赖该补丁；**仍需保留 UA/Referer 原样头**）；
  - **B 站清晰度选型（KotlinResolver，1.0.0.24）**：优先请求 DASH `qn=80&fnval=4048&fnver=0&fourk=1&platform=pc&high_quality=1&try_look=1`（匿名可拿到 1080P AVC id=80 + 分离音频），同 id 优先 AVC、不设 `id<=32` 上限；DASH 失败再依次回退 HTML5 durl `qn=64`（720P）→ `qn=32` → DASH `fnval=16`。B 站 API 与 CDN headers 统一使用桌面 Chrome UA（实测 Android Chrome UA 在 CDN 被 403，桌面 UA 206）。选中的视频格式回填真实 `width/height` 与 `frameRate`（供给 N3DS `-r 24` 立体帧率封顶）；durl 回退 fps=0 时串流层用 probe fps 兜底。
  - **YouTube InnerTube 客户端（1.0.0.24 → 1.0.0.25）**：`ANDROID` 旧客户端被 YouTube 拒绝为 HTTP 400 `Precondition check failed`（App 曾统一映射成「网络失败」）；1.0.0.24 改 `ANDROID_VR`，但部分视频（如 `hjWq65eqlFg`）会返回 `LOGIN_REQUIRED / Sign in to confirm you're not a bot`，且旧分类把所有 `LOGIN_REQUIRED` 错当地区/年龄限制。1.0.0.25 改用 `VISIONOS` 客户端（1.02 / visionOS，client name header 101）并在 `LOGIN_REQUIRED` 时调用 `/youtubei/v1/visitor_id` 取 `visitorData` 带 `X-Goog-Visitor-Id` 重试一次；仍失败则报 `VERIFICATION_REQUIRED` 而不再谎称地区/年龄限制。player/search/browse/subtitle 均可用，视频直链为 googlevideo；搜索解析同时支持 `videoRenderer` 与 `compactVideoRenderer`（`lengthText` 为 runs 对象或字符串）。
  - 返回 `RemoteVideo`。
- **搜索 search(site, query, limit)**：
  - YouTube：`ytsearch<limit>:<query>` 扁平列表解析（`id/title/duration/uploader/channel/url`）；
  - Bilibili：`bilisearch<limit>:<query>` 扁平结果后对缺失元数据（duration 等）并行富化/降级（桌面 `search_bilibili`：flat 裸 id + 富化）；若实现 A 的 bilisearch 不稳，允许在解析器内部走 B 站公开搜索接口（输出同样是 `List<RemoteEntry>`，接口不变）；
  - 结果只存内存（`OnlineService`），点击入队转正。
- **相关推荐 related(site, vid)**：B 站：`site=Bilibili` 且 `vid` 非空时调相关推荐接口（桌面 `bilibili_related(aid_or_bvid)`，最多 12 条 `RemoteEntry`；失败返回错误/页面提示，不崩）。YouTube 不做（404）。**桌面仅存在 `/online/related/{oid}` 路由，页面当前无任何入口链接**（见 §5.4）。
- **多P/列表 expandMulti(url)**：`yt-dlp --flat-playlist -j <url>` 形态解析多条目（在有 >1 条时返回列表；单视频返回 null 走单条）；上限保护（如 ≤100 条）；标题缺失用 vid。
- **平台字幕 fetchSubtitles**：`yt-dlp --write-subs --write-auto-subs --convert-subs srt --sub-langs <优先列表：zh-Hans,zh-Hant,zh,en,ja 或按 UI/内容启发>` 到临时目录 → 找对应 `.srt` 文件返回。缓存到 `filesDir/websubs/<hash>.srt`（小文本持久）；调用后自动设为 Job 字幕源（External）。B 站：yt-dlp 一般只暴露弹幕 XML（CC 字幕为空）→ 返回空并 UI 提示「该平台暂无字幕」（不做弹幕烧录）。
- **版本**：`version()` 返回解析器名+版本+yt-dlp 版本（诊断/设置显示）；运行时**不自更新**（绑应用发布，桌面同裁决）。

### 3.2 实现选型（M0 裁决，详见 `03` §5）

- **首选 A：内嵌 Python + pinned yt-dlp**（youtubedl-android 类库或自打 Python-for-Android）。行为与桌面一致（同一解析器输出的 format 池/搜索/字幕/多P）。M0 必验：arm64 运行、16KB 页面、体积、超时/取消/并发、输出排空。
- **备选 B：纯 Kotlin**（B 站 API 直连 + YouTube 如不达标则能力降级——文档明示差异）。
- 上层永远只依赖 `RemoteResolver`；`MockResolver` 驱动所有非 live 测试。

### 3.3 超时、取消与并发

- resolve 超时 30s、搜索 30s、字幕 60s（可配置常量集中）；取消：协作取消 → 取消阻塞调用/杀子进程；解析并发上限（如 2–4）避免 CPU/流量尖刺；所有输出并行排空；**绝不** `.waitFor()` 后再读管道。
- 解析器不自动更新；解析失败 → 错误映射；重试仅由用户操作、缓存 TTL 1h 过期后的下一次请求，或 Android 可选增强的 403 重解析（§4.4）。

## 4. 窗口化桥（`UpstreamBridge`）

### 4.1 目标结构

```kotlin
data class UpstreamTarget(val url: String, val headers: List<Pair<String,String>>, val proxy: ProxyMode)
// 注册：幂等（同 url+headers+proxy 返回同 key）；键空间短十进制（URL 友好）
// 注销：随会话/条目结束；键过期可清
```

- 路由：`GET /relay/up/{key}`（服务器内）；**仅本机 ffmpeg 使用**：处理时校验 peer 为回环地址（非回环拒绝；掌机页面不引用该路由）；key 不可猜、仅注册表存在才有效、会话结束/超时注销、同 URL+headers+proxy 去重防膨胀。
- **无状态**：桥不缓存任何字节、不记会话；每个请求独立翻译；重连即新生。
- 常量：`WINDOW = 1 MiB`（googlevideo 实证：开/大窗 403，1MB 闭窗 206 稳定）；`MAX_RELAY_BYTES = 512 MiB` 单目标流量护栏（远超单片需求；异常上游/客户端不把桥变黑洞）。

### 4.2 请求翻译（对齐 `relay_upstream`/`stream_windows`）

1. 解析客户端 `Range: bytes=a-b` / `bytes=a-` / 无 Range → `(start, end?)`；畸形按无 Range（`(0,None)`）容错。
2. 首窗同步拉取（阻塞调用在 IO 线程；不能占用 Ktor 事件循环）：`start .. min(start+WINDOW-1, end ?: ∞)`；上游请求头：
   - `Range: bytes=<winStart>-<winEnd>`（**桥自己管 Range**，客户端 Range 不直接透传）；
   - 加上 `target.headers` 原样键值（剔除 `range` 大小写不敏感防重复；CRLF 清洗：头值不得含 `\r\n`）；
   - 代理：见 §4.5；TLS 由 OkHttp 系统信任库（不自定义 CA；B 站/YT 正规证书）。
3. 上游响应：
   - `416` → 桥回 416 空 body；
   - 非 2xx（2xx 之外）→ 首窗失败：返回 `502`（文本 `upstream: ...`），日志；流中失败：截断输出；
   - 读 `Content-Range` 尾段解析总长 `total`；2xx 无 content-range → total 未知；
   - 读取 body（首窗字节复用为响应首段，不重复请求）。
4. 响应头：`Accept-Ranges: bytes`、`Content-Type: video/mp4`；若客户端带 Range → `206` + 若 total 已知 `Content-Range: bytes start-reqEnd/total`；`Content-Length = reqEnd-start+1`（当 reqEnd 有限：客户端 end / total-1 / 未知都不带）；`reqEnd = end ?: (total-1) ?: ∞`。
5. 后续窗：流式线程（协程/专用线程 + channel 容量 4）从 `pos` 逐窗 `min(pos+WINDOW-1, hardEnd)` 拉取并推送；`hardEnd = min(end ?: ∞, total-1 ?: ∞)`（三源取严，防越界大窗被上游 403）；每窗推进 `pos += bytes.len`；短读（`< WINDOW` 且无 end）视为 EOF 结束；累计发送达 `MAX_RELAY_BYTES` 停止；客户端断开（channel 关闭）→ 立即弃疗。
6. **自愈截断**：承诺长度（Content-Length）未足额交付时结束响应 → ffmpeg `-reconnect` 家族把不完整 EOF 当可重试，自动携当前位置 Range 重连 → 新请求新窗序列。桥无需知道 ffmpeg 是否重连。
7. 重连头/双 Range：Android 桥对客户端（ffmpeg）请求只读取其单个 Range；ffmpeg 自发重连 Range 即正常输入。无需向 ffmpeg 注入 `-headers`（Android 无 `-headers` 装甲问题；所有头在桥上游加）。
8. 上限与取消：流式循环检查协程取消/服务停止；首窗阻塞读设置连接/读取超时（OkHttp call timeout 30s 级、read timeout 级；取消 cancel call）。

### 4.3 顺序下载（在线转换）

`downloadToFile(target, dest, cancel, progress)`：
- 同一窗口原语顺序消费：从 `pos=0` 逐窗拉取追加到 `dest`（`cache/relay-dl/<jobId>/<name>`）；首窗拿到 `total` 后稳定进度；每窗之间检查取消旗（1MB 粒度→取消亚秒级）；累计 ≤ `MAX_RELAY_BYTES`（达上限报错）；失败返回错误（取消=类型化 Cancelled）；进度回调 `(已下字节, total?)`，视频下载映射到总进度 0–30%。
- 下载完成后 `ConvertSpec.input` 指向本地视频临时文件；若 `audioUrl != null` 则顺序下载音频第二临时文件并设 `spec.audio_input`（视频+分离音频双本地输入，桌面 `process_task` 同款；**桌面音频下载不回调进度**，进度停留在视频完成时的数值，Android 可显示不定态/估算但不虚报百分比）。
- 进度权重：**下载 0–30%，转码 30–100%**（桌面 v1.2.2 语义；转码 `0.3 + p*0.7`）；完成后/失败/取消/启动清扫 → 删除 `relay-dl/<jobId>/`（蒸发）。

### 4.4 解析缓存、失效与 403 语义（先桌面真相，后 Android 增强）

- **桌面现役（`http.rs::hls_playlist_remote` + `lanserver/mod.rs`）**：`resolve_cache: HashMap<pageUrl, (RemoteVideo, Instant)>` 按**页面 URL** 做键（不是 job id），TTL **3600s（1h）**；命中直接复用 `RemoteVideo`（video/audio URL、headers、fps、宽高）；过期后下一次 playlist 请求重新 `resolve` 并注册新桥目标（自然自愈签名过期/IP 漂移；直链签名本身约 6h 寿命——文档别再把缓存 TTL 写成 6h）。**桌面没有**「上游 403 立即清缓存重解析并在同一 key 原子替换目标」的现成逻辑：上游首窗非 2xx 桥回 502 / 流中失败截断，ffmpeg 重连仍打同一 key 的上游目标直到会话失败或过期重解析。`OnlineEntry.resolved`（旧在线注册表）与此缓存并存但仅服务旧解析辅助；不是队列条目真相。
- **Android 基础语义**：移植上述按 pageUrl 键、TTL 1h 的解析缓存；网络切换（ConnectivityManager）清空缓存；切换某站代理时清除该站缓存（桌面 `set_proxy_setting` 亦然）；`ResolveCache` 不落盘。
- **Android 可选增强（须标注、单独测试）**：上游 401/403/410 时清该条目缓存并在下一次请求重解析一次；若已经启动的 ffmpeg 需自愈，可在桥内以相同 key 原子 `update(key, target)` 并由会话层重新 `ensure` 重建；未实现+测试前不得在文档/验收中声称具备该能力（M4 可选任务，默认不阻塞平价交付）。

### 4.5 代理三态（分站）

| 设置值 | 语义 | OkHttp 实现 |
|---|---|---|
| `auto`（YouTube 默认） | 跟随系统：有系统代理则用，否则直连 | 默认 `ProxySelector`（读取系统 HTTP 代理；Android 无桌面 env 变量——以 `ProxySelector.getDefault()` / ConnectivityManager 为源）；解析器自身 HTTP 同样走该选择 |
| `direct`（Bilibili 默认） | **显式**直连，不受系统代理影响 | `OkHttpClient.Builder().proxy(Proxy.NO_PROXY)`；解析器子进程/HTTP 明确禁用代理 |
| `http://host:port`（或 `socks5://` 若支持） | 显式代理 | `Proxy(HTTP/SOCKS, InetSocketAddress(host, port))` + 必要 `proxyAuthenticator`（URL 带凭据） |

- 纪律：`direct` 必须真正覆盖系统代理（不能出现「设了直连但仍走系统代理」）；`auto` 不能在无系统代理时误连；解析器与桥**共用** `ProxyPolicy.forSite(site)`（同一出口=IP 绑定不破；桌面血泪：proxysense 三态语义两端严格对齐）。
- **入口与持久化（桌面 v1.2.x `f657274`；Android 主入口=Settings → Online video → Proxy 按钮弹层）**：分站列出 YouTube / bilibili 三态 `Auto / Direct / Custom`（Custom 显示 URL 输入框，`http://127.0.0.1:7890` 占位）；选择/输入即写 settings（YouTube 字段 `proxy_mode` 默认 `auto`；Bilibili 字段 `proxy_bilibili` 默认 `direct`）并落盘；**切换某站代理立即清该站解析缓存**（`resolve_cache` 按站点过滤、`job.remote_rv`、online entries），同步服务器镜像 `proxy_prefs`。桌面 `resolve_setting` 接受 `direct`、以 `http://`/`https://`/`socks` 开头的显式代理、其余（含 `auto`/非法）走 `detect_system_proxy().or(env_proxy)`；Android 可在 UI 校验拒绝非法 URL（标注差异）。

## 5. 掌机端页面（SSR，`PageRenderer` 在线部分）

全部页面：纯 HTML + 最简 CSS + ES5 兼容；**3DS 页面 UI 文案以英文为主，按桌面源码允许英日双语提示（`hint3d`/错误条），禁简体中文 UI 与 dingbat/Unicode 符号**；字幕目标签按 `sub_label` 语言名；无外部资源；所有用户文本 HTML 转义；表单用 GET；链接用 `<a>`；不依赖 JS 完成核心动作。

### 5.1 首页在线区（`renderIndex` 内）

- 在线区位于首页**片库列表之后**（`pages.rs::index` 逐行输出 rows 后调用 `online_section`；**PSP 极简首页不渲染该区**，`/online/{site}` 直达仍可用）：`<hr>` 后标题 `Online`，两个站点链：字符徽标 `Y`（底色 `#c00`）+ 文字 `YouTube` 链 `/online/youtube`、徽标 `B`（底色 `#f69`）+ 文字 `bilibili` 链 `/online/bilibili`（**不使用官方 logo**；CSS 色块）。
- 解析器不可用：首页卡片照常渲染（不显示额外提示）；进入 `/online/{site}` 时页顶显示 `yt-dlp missing — online playback unavailable` 提示，不崩页面。

### 5.2 站点页 `/online/{site}`（`online_site`）

```
[ Online · Bilibili ]
[搜索输入框 name=q] [Go]          ← <form method="get" action="/online/bilibili/search">
快捷: <a href="/online/bilibili/search?q=...">词1</a> <a ...>词2</a>   ← 设置页预配（URL 编码、ASCI 展示或转义原文）
── 推送的片子（Pinned）──
<a href="/player/{id}">・标题 (12:34) UP主</a>   ← 点标题？桌面：推送条目角色是队列条目；点击跳 /player/{id}（统一播放页）
（若无书签显示提示）
```

- 书签列表来源=队列 Remote 条目（按入队/推送序）；每条显示标题（截断）时长 `MM:SS`/UP 主；标题/UP 主原文转义；长列表截断/分页（上限保护）。
- 快捷词：`settings.quick_terms_<site>`；每词渲染为搜索链接（q=URL 编码）；空不显示该行。
- 「已推送/书签」管理：站点页「— pushed —」列表来自队列内 Remote 条目（`pages.rs::online_site` 实际渲染 `pinned` 行链接模板 `/player/{id}`）；无书签时显示桌面旧提示 `push videos from the RetroVid stream panel`（Android 可改为三语提示，不改变语义）；移除书签/队列条目后列表与投影同步（Android 队列✕/书签管理即真相；桌面 `unpin_online` 兼容入口同步删除 `settings.online_pushes`）。

### 5.3 搜索结果 `/online/{site}/search?q=`

- 服务端执行 `resolver.search(site, q, limit)`（IO 阻塞放协程；**桌面 `http.rs` 固定 `limit=8`**）；超时/网络失败显示错误行（ASCII 提示 + 返回链接），不 500。
- 结果每行：字符三角 + 标题链接 `href="/online/enqueue/{oid}"`（oid 为内存结果图引用：`OnlineService`/`OnlineState` 注册搜索结果图，幂等/容量与过期清理——**桌面注册表无淘汰，随会话累积；Android 加 LRU/上限防泄漏，标注为差异**）；显示时长/UP 主。
- 点击 `enqueue`：查结果（缺失 404 `no such online entry`）→ `QueueController.enqueueRemote(entry)`（同 URL 去重；已存在则直接取现有 id）→ **303 See Other（Axum `Redirect::to`；非 302）重定向 `/player/{id}`**（统一播放页；幂等——重复点击不产垃圾）；若解析器缺失/失效 → 提示页（ASCII）。
- 结果/相关推荐图上限（Android 设计）：内存上限如 256 个，LRU/时间过期；重启丢失无所谓——页面可重搜。

### 5.4 相关推荐 `/online/related/{oid}`（桌面现役路由）

- **参数语义（源码）**：`oid` 是 `OnlineState` 注册的临时搜索结果 id（`shared.online.get(oid)`），**不是队列 job id**；缺失/未知 → 404 `no such online entry`；仅 B 站（YouTube → 404 `related unavailable for this site`）。
- 调 `remote::bilibili_related(vid)`（B 站 `archive/related` API 直连；非 yt-dlp 通道）取最多 12 条，注册到结果图，渲染 `online_results(... "related" ...)`（标题行 `related videos`；无结果 `no results`；失败/空显示提示不崩），每行链接 `/online/enqueue/{oid}`。
- **桌面页面当前没有指向该路由的入口链接**（播放页/站点页均无 `Related` 链接；仅路由与探测测试存在）；Android 保持同路由/语义即可，若要在播放页增加入口属产品新增，需标注而非声称「与桌面一致」。队列书签无此路由直接入口，不存在「vid 来自书签持久化」链路。

### 5.5 入队与播放关系

- 入队后条目立即成为普通队列 Remote 条目：在首页索引可见（`stream_library` 投影）；用户点它 → `/player/{id}` → `/live/{id}/{dev}/index.m3u8`（远程分支强制 LiveTranscode，无直发/无 remux）；转换任务则走 `QueueController` 常规队列（§6）。
- **v1.0.0.11 新增链接即时播放修复**：`addUrlToQueue` 解析单条链接时立即把 `RemoteVideo` 持久化到新 Job 的 `remote_rv_json`（并写入 `ResolveCache`），`RemoteDetect` 通过 `requestDetect(jobId, preResolved)` 复用该结果不再重复请求 B 站；`KotlinResolver` 对 `/x/web-interface/view` 做 60s 内存缓存避免 `expandMulti`+`resolve` 双请求触发风控；`LibraryItem.remoteVideo` 携带已存解析结果，`SessionManager.resolveRemote` 在 fresh resolve 失败/限流时回退到已存 `remote_video`，因此新加 B 站链接在 3DS 端无需等待即可播放。

- 串流远程分支 `hls_playlist_remote`：`resolve_cache` 按 pageUrl 查（TTL 1h，未命中则 `remote::resolve(ytdlp, page_url, for_site(site, proxy_prefs))` 并插入）→ 若 `audioUrl != null`：ffmpeg 双输入（vurl 与 aurl 各注册桥目标，localhost URL 作输入；双输入 `-map 0:V:0 -map 1:a:0?`——转码 `transcode.rs` 实际参数）；否则单输入 vurl；`UpstreamBridge.register(target)`（video/audio 目标各得 key）→ `http://127.0.0.1:<port>/relay/up/<key>` 进 `ensure_relay` 创建**ephemeral 会话**（与普通会话同门控/冻结/上限/seek/位置保留重建机制，会话目录 `relay-sessions/<key>/`，`ephemeral=true` → 清单等待上限 30s）。`tc_layout=item.input3d`（resolved 后）；`out_mono` 按 `item.output3d==Mono2D && item.input3d.is_packed_stereo()`；`can_remux` 不适用（远程恒重编码）；`fps/input_secs` 来自 `RemoteVideo`（解析返回的 fps 与 entry duration）。
- 播放中用户改输入/输出 3D：投影更新 → 下次 playlist 请求按布局失配位置保留重建（06 §4.6）；在线同样成立（`bilibili_stereo_layout_live` 断言 800×240 SEG 几何）。
- 播放失败（过期签名 403/解析失败）：桌面现役靠 1h 缓存过期/下次 playlist 重新解析与用户重试（见 §4.4）；Android 可选增强按 §4.4，仍失败 → 页面错误提示/用户重新点条目。
- 会话结束/无观看 15min TTL/停止服务/应用被杀重启：`relay-sessions/*` 删除（蒸发）；`StreamCache` 不改动（在线不写持久缓存）。

## 6. 在线转换（转换队列内）

```
Job(Remote) 点开始/开始全部
  → 确保 FGS（I-02）
  → 新鲜解析（桌面 process_task 每次转换都调用 resolve，不用 1h 播放缓存）
  → 经桥顺序下载：videoUrl → task work_dir/dl_<id>_v（进度 0–30%：已下字节/总量 × 0.3）
       若 audioUrl 非空：dl_<id>_a 紧随（桌面不回调进度，进度停在视频值）
  → ConvertSpec { input: 本地 v 文件, audio_input: 可选 a 文件, ... } + 对真文件补 probe 几何/隔行
  → 走 05 统一转换链（探测/几何/字幕/转码）——转码进度按 0.3 + p×0.7 映射到 30–100%
  → 输出发布（MediaStore）→ 删除 dl_* 临时（蒸发）
  → 失败/取消同样删除（finally）；启动清扫兜底
```
- 音轨：合并轨（选中视频含音轨）单输入；分离流双输入——转换命令用 `-map 0:V:0 -map 1:a?`（桌面 `command.rs`），串流转码双输入用 `-map 0:V:0 -map 1:a:0?`（`transcode.rs`）；试转 `-ss` 逐输入重复见 05 §6.3。
- 探测/几何/字幕：全部在本地下载文件上跑既有链（用户拖入/选择的外部字幕同样可用）；平台字幕先 `fetchSubtitles`→websubs→作为 External 源。
- 在线试转/测试转换：**v1.0.0.3 起走 loopback bridge 流式区间读取**（`AppRemotePreparer.prepareStream` 返回带代理/请求头的本机 loopback URL，ffmpeg `-ss`/`-t` 经 Range 只取需要的片段，不再整段下载）；Test 10s demo 同样走流式；主转换（完整转换）仍先下载完整临时输入再转码；进度权重仅主转换/下载回退链为 0–30/30–100；结束清理 bridge key 与临时目录。
- 进度总计 = 0–30%（下载，按已下字节/总量或估算）+ 30–100%（转码 out_time/时长）；未知总量时 0–30% 不显示百分比（不定态）。
- 多任务并发：转换队列单 worker 顺序；解析/下载占其任务时，串流仍可并发（独立会话）；`MAX_RELAY_BYTES` 护栏；磁盘空间预检（下载前估算/检查 cache 可用空间）。

## 7. 蒸发与生命周期（合规红线）

| 数据 | 位置 | 生命周期 | 清理点 |
|---|---|---|---|
| 串流分片（在线） | `cache/relay-sessions/<...>/` | 会话（无 touch **15 分钟** TTL，`relay_sweep`） | 会话结束/15min 无访问/停止服务/启动清扫/应用被杀重启清扫（启动时 relay 根归零） |
| 转换临时下载 | `cache/relay-dl/<jobId>/` | 单任务（桌面 task work_dir `dl_<id>_v/a`） | 任务成功/失败/取消/启动清扫 |
| 解析缓存 | 内存（按 pageUrl 键） | TTL **1h**（桌面 `http.rs` 3600s）/网络变化/切站点代理清该站/（可选增强 403） | 清空即失；不落盘 |
| 平台字幕缓存 | `filesDir/websubs/` | 持久（小文本） | 用户清缓存/可重抓 |
| 搜索/相关结果图 | 内存 | 短（页面可重搜） | LRU/过期/重启丢失 |
| 在线书签/参数 | Room `jobs` | 持久（用户书签） | 用户移除条目 |

- **禁止**：把在线输入分片写入 `stream-cache`（持久命中）；把临时下载另存/归档；在日志中记录完整签名直链（避免泄漏；日志只记 vid/站点/错误类别）。
- 启动清扫：`relay-sessions/*` 与 `relay-dl/*` 一律视为可删（除非当前进程活动会话——启动时无）；孤儿 ffmpeg 清扫见 06 §4.7。
- 退出清理：停止服务/退出动作时清活跃 `relay-sessions`。
- 测试：`relay_sweep_evaporates_ephemeral` 等价（会话结束/TTL 后目录消失；持久缓存目录不含在线项）；转换完成/失败/取消后无 `relay-dl` 残留。

## 8. 代理与网络细节（Android）

- **代理面板（桌面现役，§4.5）**：Android 首页移除 URL 行/Proxy 按钮后，主编辑入口改为 Settings → Online video → Proxy 按钮弹出分站三态面板（Save 落盘）；切换只清该站缓存并立即落盘。
- 系统代理读取：OkHttp 默认 `ProxySelector` 读取 Android 系统代理（WiFi 代理设置/全局代理应用）；`auto`=系统选择器；`direct`=NO_PROXY；自定义=显式 Proxy。解析器（方案 A 的 Python/yt-dlp 或方案 B 的 OkHttp）：A 实现需把代理策略映射到 yt-dlp 的 `--proxy ""`（direct）/`--proxy url`/省略（auto 时跟随环境——Android 无 env，由实现传入系统代理 URL 或直连；把策略以参数/环境显式传给解析器，不能依赖 env 自动探测）。
- 所有远程解析/抓取/下载/字幕/**3D 检测抽帧**请求共享同一站点代理快照与超时；**HTTPS 一律系统信任库**（不自定义 TrustManager/不 pin 证书——桌面 TLS 私 CA/证书束问题在 Android 不存在）。
- 网络切换（`ConnectivityManager.NetworkCallback`）：清 ResolveCache、更新系统代理、未完成的下载可失败重试（错误=NETWORK 人话）；不自动后台重试（用户点重试/重新播放）。
- 移动数据使用提示：在线串流/下载在蜂窝网络下仅通过系统流量提示（不做额外弹窗；设置无必要——保持最小设置面，同桌面 §3.6）。

## 9. 测试矩阵

- 代理三态决策（auto/direct/url 各站默认；`for_site` 独立；`http`/`https`/`socks` 前缀与空直连哨兵）；`ResolveCache` 按 pageUrl 键/TTL 1h 命中与过期、切站点代理只清该站缓存；`OnlineService` 结果图 LRU/幂等入队；UI：URL 输入行 Proxy 按钮→面板→分站切换落盘且另一站不变（桌面回归 `queue_proxy_button_opens_per_site_panel_and_saves_independent` 同款）。
- 远程 3D 检测：`scan_detect3d` 资格（Remote+Auto+未检测/未派发；手工格式仅纯预解析）/`need_resolve` 缓存写回/写回仅仍 Auto/`detect3d_queued` 不重试/时长 <4s 跳过/代理与 headers 传递。
- 集成（MockWebServer 模拟上游 + mock 解析器）：
  - 桥：2.5MB 跨 3 窗字节级吻合；短读/EOF；416；上游 403 截断触发重试（客户端带 Range 重连只发 1MB 窗）；大窗请求被钳制；`Content-Length`/`Content-Range` 头正确；客户端断开结束上传流；`MAX_RELAY_BYTES` 截断；
  - 下载：进度单调/取消旗每窗响应/失败清理/音频第二文件；
  - 页面：`/online/{site}` 渲染（快捷词/书签/空态/缺解析器横幅）；搜索（limit=8）→点击 enqueue→**303** 重定向 `/player/{id}` 且重复点击幂等；`/online/related/{oid}`（OnlineState id；仅 B 站；未知/YouTube 404；最多 12 条）；HTML 转义；
  - 解析缓存 TTL 1h（注入时钟）/切代理失效单站；远程 Auto 条目检测写回与手工覆盖（mock 解析+抽帧替身或小型 mock CDN 真 ffmpeg）；
  - 蒸发：会话/任务结束清目录；持久缓存无在线污染；
  - 全链 mock：在线 job 转换→产物正确→临时删；在线 job 串流→m3u8/分片由桥取流→无残留。
- Live（真链，`@Ignore`/手动 CI 任务，需网络）：YouTube 解析/播放/搜索/字幕/多P；Bilibili 解析/播放/搜索/相关/字幕（预期空）/立体几何 800×240；真实用户代理/网络环境（代理直连/自动/自定义矩阵）。桌面已具现的测试名可映射：`bilibili_bridge_path_live`、`youtube_bridge_path_live`、`bilibili_stereo_layout_live`、`relay_sweep_evaporates_ephemeral` 等。
- 真机：3DS 站内搜索→点结果直接起播、快捷词、长列表滚动（桌面现役页面无相关推荐入口——不测“相关推荐可点”，仅路由直测）；Vita 搜索播放；弱网/切网恢复；远程 Auto 条目自动检测展示。
