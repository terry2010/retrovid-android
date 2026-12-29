# 00 · 产品总览与范围

## 1. 背景

桌面版 RetroVid（v1.2.3，Rust + egui，约 3.9 万行）已验证并沉淀了三类核心能力：

1. **文件转换**：一键把任意视频转成掌机可播文件——3DS（800×240 SBS 3D MKV / 800×240 2D / 老 3DS 400×240 MPEG-4）、PSP（480×272 H.264 Baseline MP4）、PS Vita（960×544 H.264 High MKV）、通用 3D 格式转换。
2. **局域网串流**：内嵌 HTTP+HLS 服务器，New 3DS/2DS、PS Vita、PSP（Tilefinch）浏览器直接打开即可看；按需实时转码、拖动 1–3 秒响应、不看就停转、3D 片源自动切裸眼 3D。
3. **在线中继**：粘贴 YouTube / Bilibili 链接进入同一队列（书签语义），转换或串流时实时解析、只中转观看窗口，不落完整文件；远程 Auto 条目自动做内容级 3D 检测；掌机浏览器里还能搜索、快捷词（B 站相关推荐仅保留路由，桌面现役页面无入口）。

桌面版还包含：3D 输入格式内容级自动检测、15 种 3D 输入/输出变换、Mono2D 单眼输出、字幕烧录（含双眼深度偏移）/封装/浏览器字幕轨、试转与测试转换预览、响度归一化、多音轨、更新检查与三语公告、macOS/Windows 自升级、三语 UI 等（逐项拆解见 `01-feature-breakdown.md`）。

**Android 版的目标**：让上述能力脱离电脑运行在一台 Android 手机/平板上，APK 独立安装，功能与桌面版对齐（平台不允许的项做等价替代，并在文档中逐条标注）。

## 2. 产品定位与典型场景

- **随身转码站**：通勤/旅行前在手机上把几部片子转成 3DS/PSP/Vita 格式，经 USB 或文件管理器拷进掌机存储卡。
- **手机当串流服务器**：手机与掌机连同一 WiFi 或手机开热点（Android 热点默认不隔离客户端；需在 M0 真机验证），掌机浏览器扫手机屏幕上的 QR 码即可看手机里的片子，实时转码在手机上完成。
- **在线观看**：手机上粘贴 YouTube/Bilibili 链接进队列，掌机浏览器扫 QR 打开，点即看（只中转当前观看窗口，看完蒸发）。
- **沙发上搜索**：掌机浏览器打开手机串流地址，进入在线区搜索/点快捷词，结果点击入队转正后播放（B 站相关推荐路由存在但桌面页面无入口，Android 不自造入口）。

**非目标用户场景**：把在线视频下载留存；在手机上本地观看（用系统播放器即可）；root/刷机/越狱设备专属能力。

## 3. 范围

### 3.1 v1.0 必做（=桌面版功能平价）

以 `01-feature-breakdown.md` 中 P0 + P1 全部条目为准，概览：

- 输入/队列/持久化/分享接收；探测信息；输出到 MediaStore 公开目录（可被其他 App/电脑访问）。
- 7 个内置预设 + 桌面 TOML 预设兼容导入；自定义字幕样式。
- 完整转换引擎：3D 输入 15 型、3D 输出 15 型、Mono2D、自动 3D 检测、字幕烧录/封装/转码/双眼深度、音轨、响度、隔行、zimg 几何、进度/取消、试转。
- 预览与测试转换（Media3）。
- 局域网串流全量：设备适配页、HLS 会话、观看门控、seek 驱动、位置保留重建、并发/冻结上限、直发/remux 门控、缓存、浏览器字幕轨、帧封装 SEI、诊断页。
- 在线中继全量（按桌面现役架构：队列合并 + 书签 + 统一窗口化桥 + 机上搜索/快捷词/平台字幕 + 远程 Auto 内容 3D 检测 + 蒸发；B 站相关推荐仅路由）。
- 设置、三语、主题、更新检查与公告、APK 自更新（侧载渠道）。
- Android 必要件：前台服务、通知、SAF/MediaStore、电池与 WiFi 锁、进程死亡恢复、无障碍基础。

### 3.2 明确不做（v1）

| 项 | 原因 |
|---|---|
| 后台/空闲自动转码、睡前挂机队列 | 桌面用户硬性禁令同样适用；转换只由显式用户动作触发 |
| 下载并保留在线视频 / 离线档案 | 桌面合规红线：只中转观看窗口；在线转换的临时下载转完即删 |
| 直播、付费/会员/登录/cookie 导入、DRM 绕过 | 桌面 URL Relay §3.6/§9 明确排除 |
| 3DS FTP 推送 | 桌面未实装，不在平价基线 |
| 硬件编码（MediaCodec/VideoToolbox 等价物） | 桌面已全平台退役 vt 编码（frame-packing SEI 只有 x264 能写，硬编也不能替）；Android 不引入 |
| HEVC/AV1 编码输出 | 桌面不做；掌机硬解不接受 |
| x86/x86_64 发布 ABI、iOS、Android TV 专门布局 | 手机/平板 arm64 优先；模拟器调试：本机 Apple Silicon 用 arm64-v8a 镜像，x86_64 仅 Linux CI |
| 免确认静默安装更新（root/设备所有者） | 普通应用不可能；统一走系统安装器 |
| 7×24 常驻服务器、开机自启 | 桌面无此承诺；Android 不挑战后台限制，改为前台服务 + 明示通知 |

### 3.3 里程碑粗览

M0 技术验证 → M1 引擎+队列+基础 UI → M2 3D/字幕进阶+测试转换 → M3 局域网串流 → M4 在线中继 → M5 更新/打磨/发布。详见 `11-roadmap.md`。

## 4. 关键架构裁决（ADR 摘要）

| # | 裁决 | 理由（摘要） |
|---|---|---|
| ADR-01 | **Kotlin + Jetpack Compose** 原生重写，不移植 egui/Rust GUI | Android 生态、无障碍、后台服务、生命周期原生支持；Rust GUI 在 Android 无成熟路径 |
| ADR-02 | **引擎逻辑用 Kotlin 重写并做「一致性向量」对照**，不做 Rust JNI 共存 | 便于维护/招聘/调试；把桌面「参数构造/几何/检测」的测试意图与金样字面量搬到 JVM 单测，逐字节对账 ffmpeg args（详见 03 §2、10 §4） |
| ADR-03 | **ffmpeg 9.x 静态 CLI** 以可执行 `libffmpeg.so` / `libffprobe.so` 放进 `jniLibs`，`exec` 运行，保留 `-progress`/参数体系 | 与桌面完全同参数；避免 libav* JNI 封装与重编码逻辑分叉；Android 10+ 禁止执行可写目录文件，`nativeLibraryDir` 是受允许的可执行位置（M0 首验） |
| ADR-04 | 远程网络输入**一律经本机 loopback HTTP 桥**（OkHttp 负责 TLS/代理/头），ffmpeg 只读明文 `127.0.0.1` | 与桌面 relaybridge 统一两站的现役架构一致；省掉 ffmpeg 的 openssl/证书束/custom CA 整类问题；代理与证书信任集中到 Android 系统信任库 |
| ADR-05 | **无 openssl**；不编入 libx265 等不需要组件 | 减少体积与攻击面；在线流量全部走 ADR-04 |
| ADR-06 | **输入**：SAF 选取后复制进应用暂存；**输出**：暂存原子写完再发布到 MediaStore `Movies/RetroVid/<subdir>/` | 满足 scoped storage；ffmpeg 需要可寻址真实文件路径；公开目录可被 USB/MTP/文件管理器访问；保持桌面输出子目录/命名/去重语义 |
| ADR-07 | **Media3 ExoPlayer** 做预览（原片/成品/试转片），不自建 rawvideo+PCM 管线 | Android 已有硬解与字幕渲染；桌面自建管线是因为 egui/rodio 无视频播放器 |
| ADR-08 | **前台服务**：转换=API 35+ `mediaProcessing` / API 29–34 `dataSync` / 26–28 无类型，串流=`specialUse`（附 property，无系统超时），下载/解析短任务随发起服务；转换队列用 `START_NOT_STICKY` + Room 恢复；串流同样 `START_NOT_STICKY`，退出 App（Activity finish/任务移除）即停服并清 `lan_server`，重新进入不自动恢复（v1.0.0.18 用户裁决）。Android 15+ 配额细节见 `09` §3 | 符合 Android 14/15/16 FGS 类型/超时规则，用户可见、可停止；`onTimeout` 数秒内停服不崩；不依赖隐形后台；退出后无残留串流 |
| ADR-09 | 观看门控就用 **`Os.kill(pid, SIGSTOP/SIGCONT)`**（与桌面 macOS/Linux 完全同语义） | Android 内核即 Linux；冻结不丢进度、几乎零 CPU；配合冻结上限（8）防内存膨胀 |
| ADR-10 | 在线解析器做成 **`RemoteResolver` 接口**；M0 原型裁决默认实现：优先「内嵌 Python+yt-dlp」（行为与桌面完全一致），备选「纯 Kotlin」 | yt-dlp 是桌面现役且经实战验证；Android 上可行性与体积/16KB 对齐需先验证；接口隔离让替换不影响其它模块 |
| ADR-11 | 更新检查**沿用桌面 rv1 协议**（`pkg=retrovid&os=android&arch=arm64`），公告走已有 `notes_i18n`；APK 自更新=下载→sha256→系统安装器；另留 Play 渠道 flavor 关闭内置更新 | 信任模型与桌面一致（TLS API 为哈希信任根）；Android 不能静默装包；服务端需按 os 返回 latest/资产（外部依赖，见 12 风险 R-11） |
| ADR-12 | 三语齐全（en 为 canonical key，zh/ja 翻译），文案规则继承仓库「三语规则」；**3DS 页面文案以英文为主，按桌面现役 `pages.rs` 允许英日双语提示（`hint3d`/错误条），禁用简体中文 UI 文案与 dingbat/Unicode 符号**；字幕轨标签按 `sub_label`/`embedded_track_label` 语言名显示（含简体中文的豆腐风险在说明中注明） | 桌面门禁与 3DS 字体豆腐事实同样成立（旧文档「全 ASCII」与现役源码不符，见 12 §4） |

## 5. 非功能目标

| 维度 | 目标 |
|---|---|
| 功能平价 | 桌面 P0+P1 功能全部在 Android 有等价路径与验收用例（`01` 表） |
| 转码速度 | 同片源、同预设、同档 ffmpeg 参数下与手机 SoC 软解/软编能力成正比；不劣化参数（速度通过 preset/skip 保持桌面同款） |
| 体积 | APK（arm64，含 ffmpeg + 解析器）≤ 80 MB；基础包（不含 yt-dlp）≤ 45 MB |
| 内存 | UI+常驻服务空闲 < 120 MB；转码内存由 ffmpeg 单进程决定（与桌面同量级）；冻结上限 8 路防膨胀 |
| 后台存活 | 屏幕关闭 + 充电时：串流服务持续可用、转换继续；Doze 下有前台服务通知与 WiFi/partial 锁；不承诺 OEM 强杀名单机型（引导用户设置） |
| 冷启动 | 中端机 < 1.5 s 到队列页可用 |
| 崩溃率 | 发布门槛：无已知阻断崩溃；崩溃日志本地可分享 |
| 隐私 | 无遥测 SDK；更新检查仅上报版本/os/arch/语言与基于 Android ID 单向哈希派生的稳定 iid（不上传原始 ANDROID_ID）；卸载重装 iid 不变 |
| 无障碍 | TalkBack 可完成核心流程（添加→转换→开串流→停止）；触控目标 ≥48dp；支持字体缩放 |

## 6. 术语表

| 术语 | 含义 |
|---|---|
| 预设（Preset） | TOML 描述的目标设备输出配方（视频/音频/容器/输出子目录/字幕默认样式） |
| Job / 队列条目 | 一次输入到输出的任务；输入可为本地文件或在线书签（Remote） |
| Input3DFormat | 输入立体/平面排布（Auto / Flat2D / SBS 家族 / OU 家族 / 红蓝家族 / 交错家族，共 15） |
| Output3DFormat | 输出排布（Auto / SBS 家族 / OU 家族 / Mono2D / 红蓝家族 / 交错家族，共 15） |
| Mono2D | 从立体输入提取单眼并按平面几何输出的模式（PSP/PS Vita 看 3D 片） |
| SBS / OU | Side-by-Side（左右）/ Over-Under（上下）；Half=半幅（眼被压缩） |
| frame-packing SEI | H.264 码流内 SEI 45（arrangement type 3）；New 3DS 浏览器据此自动切 3D；只有 x264 能写 |
| 观看门控（watch-gated） | 没有活跃观看请求就冻结/停止转码；唯一唤醒源是新的观看请求 |
| seek 驱动 | 拖动进度时杀掉并自新位置重启编码器（秒级响应），不做线性转码 |
| 位置保留重建 | 改变输入/输出 3D 格式导致布局失配时，在新布局下从当前位置附近重建分片 |
| 直发（direct play）/ remux | 比特流原样渐进投递 / 无重编码封装进 HLS 分片；需过设备包线门控 |
| 蒸发（evaporate） | 在线中继会话/临时下载在观看结束或转码完成后立即删除；TTL 是合规参数不可调大 |
| 窗口化桥（relay bridge） | 把 ffmpeg 的任意 Range 读取重写成对上游的闭合 1 MB 小窗序列，再按偏移拼回响应 |
| 设备页 | 串流服务器按 UA 生成的 SSR HTML（3DS/Vita/PSP/PC） |
| SAF / MediaStore / FGS | Storage Access Framework / 系统媒体库 / 前台服务 |

## 7. 桌面功能来源对照（实现时逐条对源码，不以旧文档为准）

| 领域 | 桌面来源（`../` 相对本目录） |
|---|---|
| 预设 | `presets/*.toml`、`src/presets/mod.rs` |
| 命令构建/探测 | `src/ffmpeg/{command,probe,progress,mod}.rs`、`src/input3d.rs` |
| 字幕 | `src/subtitles/{mod,ass_generate,sbs_ass,srt}.rs` |
| 3D 检测 | `src/stereodetect.rs`、`docs/STEREO_DETECT.md` |
| 队列/状态机 | `src/queue.rs`、`src/app.rs`、`src/worker.rs` |
| 串流 | `src/lanserver/{mod,http,pages,device,qr,transcode,mp4fast,subtitlevtt,diag}.rs`、`docs/LAN_STREAMING.md` |
| 在线 | `src/lanserver/{remote,online,relaybridge,relaysense,proxysense}.rs`、`docs/URL_RELAY.md`（现役以 §13 合并后为准） |
| 设置/更新/自升级 | `src/settings.rs`、`src/updatecheck.rs`、`src/selfupdate.rs`、`docs/DEV.md` §17–19 |
| 血泪不变量 | `../AGENTS.md`（实现者与审查者必读） |

> 注意：桌面旧文档（`DEV.md` 早期章节、`URL_RELAY.md` §3–§5）存在已被源码/后续章节修正的描述（如在线条目已合并进队列、两站统一走桥、`setsar=1/2` 而非 `setsar=1`、旧文档中的 `-stereo_mode` 实为 `-metadata:s:v:0 stereo_mode=...`）。**冲突时以桌面源码与 `AGENTS.md` 为准**，本套 Android 文档已按现役真相编写。
