# 11 · 里程碑与任务拆解（WBS）

> 估算按「1–2 名 Android 工程师 + 桌面版作者可咨询」给出，单位为**工程师周**（含测试，不含等待审批/商店审核）。顺序=风险优先：先 M0 打掉全部「可能推翻架构」的假设，再按依赖堆功能。
> 任务编号用于提交/看板关联功能 ID（`01-feature-breakdown.md`）。每个任务完成需满足 10 §9 DoD。

## 0. 总览与关键路径

```
M0 技术验证（2–3 周，风险清零）
   │  结论回填 03/06/07/09 的 [spike] 与 12 风险状态
   ▼
M1 引擎 + 队列 + 基础 UI + 存储（4–5 周）
   ├─► M2 3D/字幕进阶 + 预览/测试转换（3–4 周）
   └─► M3 局域网串流（4–5 周，依赖 M1 引擎与门控纯逻辑；可与 M2 并行）
          └─► M4 在线中继（3 周，依赖 M3 服务器与 M1 队列）
                 └─► M5 更新/打磨/发布（2–3 周）
```

关键依赖：
- S0-01/02/03/04/05/07/08 任一失败都可能改变 03 技术选型或 09 设计 → M1 之前必须全部有结论+回退决策（S0-02 与 01 合并验证；S0-06 外部依赖可不阻塞 M1 但发布前必须完成）。
- M1 的「纯逻辑金样 + 进程管理 + 预设/命令构建」是 M2/M3/M4 的共同底座。
- M3 需要 Ktor 路由与门控时钟注入测试先行（M1 末尾可并行搭骨架）。
- M4 依赖解析器方案裁决（S0-05）与服务端按 os 发布的协调（S0-06 接口对齐）。
- G-07（服务端支持 Android 更新发布）在 M4 结束前完成联调，否则 M5 自更新无真实端点可用（可用 mock 完成开发，发布前必须切真）。

## M0 · 技术验证 Spike（2–3 周，全部有明确通过/失败判据）

**M0 开工前环境准备（2026-12-26 本机核对，详见 03 §7.1）**：Studio 2026.1.2 可直接用，建议升 Rabbit 3 Patch 1（2026.2.3.7）；换稳定版 NDK（当前装的是 r30-beta2）；装 arm64-v8a 系统镜像/AVD（`system-images;android-36;google_apis_ps16k;arm64-v8a` 16KB + `google_apis;arm64-v8a` 通用）与 `cmdline-tools;latest`；`brew install autoconf automake meson ninja`（或 Linux 容器）；AGP/Gradle 按 Studio 锁（2026.1.2 → AGP 9.3.x + Gradle 9.5+；升 Rabbit 3 → AGP 9.5.3 + Gradle 9.6.0）。

| 任务 | 内容 | 工期 | 通过判据 / 失败回退 |
|---|---|---|---|
| S0-01 | **ffmpeg for Android 构建与执行**：工具链前置＝稳定版 NDK + 宿主 autoconf/automake/meson/ninja（或 Linux 容器）；交叉编译脚本（x264/libass/fontconfig/vorbis/zimg，无 openssl）；PIE 静态；`libffmpeg.so`/`libffprobe.so` 打包 jniLibs + `useLegacyPackaging`；在 API 26/29/33/35/36 设备/模拟器 `exec` 并跑通 `-version`、滤镜/编码器清单 | 3–4d | 全部目标 API 可执行；无 SELinux 拒；16KB 页设备/模拟器通过（S0-02 合并验证）。失败 → 评估 libav* JNI 库化（R-01）并重估工期/范围 |
| S0-02 | **16KB 对齐与原生打包**：所有 `.so` PT_LOAD align≥0x4000、`zipalign -c -P 16`、16KB 模拟器镜像（`google_apis_ps16k;arm64-v8a`）安装+转换 | 1d | 安装+转换成功；失败 → 换 NDK/链接参数/依赖版本，仍失败则该 ABI/设备组合记不支持并公告风险 |
| S0-03 | **libass 中文烧录**：fontconfig 配置（系统字体 + CJK TTC），GBK/UTF-8 字幕烧录合成片，抽帧看像素；SBS 双眼深度 | 2d | 简中/日/英字幕渲染无豆腐；失败 → 改 fontsdir/内置字体子集（增体积）方案评估 |
| S0-04 | **前台服务与保活现实 + VPN/热点矩阵**：三类 service 在 API 26/29/34/35/36 合法组合；锁屏 15 分钟转换+串流；Android 15 6h 配额 adb 短超时实测 `onTimeout`（数秒内 `stopSelf`、无崩溃、可恢复）+ `specialUse` 无超时确认 + 系统 sticky 重启验证 + Doze `force-idle`；**VPN 开/关 × 系统热点/LocalOnlyHotspot（API33+ LOHS 拿 SSID/密码）下 3DS 访问本地端口实证**；一台 OEM（小米/华为/三星）实测 | 2–3d | 全部合规启动；锁屏存活 15 分钟；`onTimeout` 行为正确不崩；sticky 重启成功或降级；Doze 下可用；**VPN 开（全局/分应用）时 3DS 经热点可达且 QR 不含 tun 地址；API33+ LOHS 一键开启/释放通过；旧版仅引导不申请定位**；OEM 引导流程有效。失败 → 调整服务类型/回退仅系统热点引导/重评地址枚举 |
| S0-05 | **在线解析器原型**：`youtubedl-android` 或自打 Python+yt-dlp 在 arm64 设备执行 resolve/search，测体积/耗时/16KB/取消/大 JSON 排空；B 站/YouTube 各一例；同时写纯 Kotlin Bilibili 直连探测 | 3–5d | 方案 A 全通过（resolve ≤15s、输出正确、体积预算内、16KB 对齐）→ 采用 A；否则 B 降级方案评审（含能力差异公告）。输出最终实现选择写回 03 §5 |
| S0-06 | **更新协议服务端联调准备**：与 zhuikan-api 确认按 `os=android` 返回 latest/notes_i18n/assets 的字段方案与发布脚本（`publish_update_api.sh` 支持 `.apk`）；mock 端点跑通现有协议字段 | 1–2d | 字段/发布脚本方案评审通过（或确定 Android 独立 check 端点/参数）；mock 端点返回示例响应可被 Kotlin sanitize 解析；否则 M5 前必须完成（不阻塞 M1–M4） |
| S0-07 | **存储/MediaStore 原语**：API 29+ pending 写入-发布-去重-失败清理；API 26–28 回退；`openFileDescriptor` seek 服务器/ffprobe 可行性；`/proc/self/fd` 方案验证或确定回退「stream copy」 | 2–3d | 发布/去重/清理在 Android 8/11/15 真机/模拟器通过；串流读取路径二选一定稿（写回 09 §4） |
| S0-08 | **APK 自更新安装器原型**：Mock 下载→sha256→PackageInstaller 会话→系统确认→安装；`ACTION_VIEW` 备选；`canRequestPackageInstalls` 引导 | 1–2d | 真机完成一次真实升级（debug→debug 新 versionCode）；失败/取消路径清理正确；否则选 ACTION_VIEW 路径 |
| S0-09 | **Media3 预览与字幕渲染探针**：ExoPlayer 播 4K H264/HEVC/mkv、SRT/ASS 外挂/内嵌、3D SBS 源；SBS 输出播放 | 1d | 原片/成品基本播放与音轨选择可用；不支持的编码/容器记录并给「预览不可用，仍可转换」降级 |
| S0-10 | **工程脚手架与 CI 骨架**：Gradle 多模块、版本目录、Lint/Detekt/ktlint、JUnit/Robolectric/Ktor test、managed device、覆盖率脚本、Gradle Managed Device（本机 arm64-v8a 镜像；Linux CI 可 x86_64）调试 ffmpeg 构建；AGP/Gradle 版本按 Studio 锁（03 §7.1） | 2–3d | 空骨架 CI 全绿（含模拟器仪器一次）；门禁脚本可失败退出 |

**M0 退出条件**：S0-01/02/03/04/05/07/08 全部有通过记录或明确回退决策；结论回写本套文档对应 `[spike]` 段；M1 任务可无阻塞开工（S0-06 服务端联调可在 M4 前完成，S0-09/10 为工程准备）。

## M1 · 引擎 + 队列 + 基础 UI + 存储（4–5 周）

| 任务 | 内容 / 产出 | 依赖 | 功能 ID |
|---|---|---|---|
| T1-01 模型与仓库 | `core:model`（Job/Preset/Settings/枚举/错误）；Room schema v1 + DAO + 迁移测试；DataStore SettingsRepository + 默认值；`AppContainer` 骨架 | S0-10 | A-11, H-10 |
| T1-02 预设系统 | 7 内置 TOML 资产原样；TOML 解析选型落地；`PresetValidator`（路径安全金样 9/5）；`PresetRegistry`（内置/用户覆盖）；导入测试 | T1-01 | B-01..B-05 |
| T1-03 探测 | `ffprobe` 超时/排空；`ProbeParser`（流/音轨/字幕/封面排除/interlace/rotation/立体 hint）；缓存 `probeJson` | T1-01, S0-01 | A-05, C-24 |
| T1-04 命令构建（平面） | `CommandBuilder` 基础：预设→argv；平面 vf；音频（loudnorm/copy）；映射；`-f`/movflags；色标；金样测试 V-01..V-03, V-08, V-09 | T1-02 | C-02, C-03, C-11..C-13, C-17 |
| T1-05 字幕管线（基础） | 编码检测/转码；SRT/ASS→ASS 生成；样式字段 sanitize；裸文件名+cwd；mux 外挂/内嵌；`-map -0:s`；金样 | T1-04 | C-13..C-16, C-18 |
| T1-06 ProcessSupervisor | spawn/capture（排空/超时/取消）；进度解析 `-progress`；取消看门狗；RAII 注册；真实 `nativeLibraryDir` 集成 | S0-01, S0-02 | C-01, C-19, C-20 |
| T1-07 QueueController | 状态机、顺序 worker、开始全部/单任务/取消/清完成/移除/重试；取消单次消费；进度节流；Room 持久化/恢复；ConversionService + 通知 + 权限引导 | T1-01, T1-06 | A-06..A-08, A-11, A-14, H-08, I-01, I-02 |
| T1-08 存储与发布 | 入队复制（SAF/Intent 接收）；inbox/staging 清理；MediaStore 发布/去重/失败清理/旧 API 回退；启动清扫；分享接收 Activity 路由 | S0-07 | A-01..A-03, A-09, A-10, A-13, I-06, I-07 |
| T1-09 基础 UI | 主题/三语资源骨架/i18n 检查；Home 队列页（卡/下拉/操作栏/URL 输入行非功能占位）；Settings 基础（语言/主题/默认预设/输出说明/日志入口）；空态 | T1-07 | H-01, H-02, UI |
| T1-10 JobDetail（基础） | 输入/输出信息；预设选择；音轨；字幕基础（源/模式/样式数值）；动作（完整转换/重试/打开/分享/移除） | T1-03..T1-05, T1-09 | A-06, C-12, C-16, B-06 |
| T1-11 试转 | 快捷 Test 10s（队列 demo 任务，61% 起点钳制、demo 隔离覆盖、DEMO 标记）+ 测试转换页选段（3/5/10/30/自定义，独立 worker）；输出打开/分享/清理 | T1-07 | C-21 |
| T1-12 3D 模型与检测（纯逻辑） | Input3D/Output3D 枚举 + 映射/几何/`eye_frame_dims`/mono 链/stack/split 金样；检测算法移植 + 夹具单测 | T1-01 | C-04, C-05, C-07, C-08 |
| T1-13 核心 e2e 与测试基建 | 合成资产生成器；仪器 e2e 平面四预设（3DS 2D/PSP/Vita/旧 3DS 2D）；3d-convert；进程取消/挂死/孤儿锁；覆盖率门禁接入 | T1-04..T1-07 | 测试 §5 |

**M1 退出条件**：能用手机选文件→探测→转换 4 类平面预设到 MediaStore；队列可取消/恢复/分享；核心金样与仪器 e2e 绿；三语 UI 基础齐全；覆盖率门禁上岗。

## M2 · 3D / 字幕进阶 / 预览与测试转换（3–4 周）

| 任务 | 内容 | 依赖 | 功能 ID |
|---|---|---|---|
| T2-01 3D 转换命令 | 接入 Input3D→输出链（合成链/模板占位符/split/stack/Ou stereo3d/红蓝/交错/half）；Mono2D；3D 预设元数据（MKV stereo_mode）；`frame-packing` 不用于文件；隔行 yadif；zimg 几何 | T1-12, T1-04 | C-04..C-07, C-09, C-10, C-22, C-23 |
| T2-02 自动 3D 检测接线（本地） | probe 异步 `detect_input3d`（元数据→文件名→像素）入队与「重测」；AUTO 不覆盖手工；进度/结果写回 Job；UI 置信展示（远程条目检测归 T4-05） | T2-01 | C-08 |
| T2-03 字幕双眼与 seek 平移 | SBS ASS 双眼+深度偏移公式金样；`seek_secs` 平移（试转已用）；图片字幕策略；字轨标签语言解析（供 06 也复用） | T1-05 | C-15, C-25 |
| T2-04 自定义字幕样式 | 命名样式 CRUD（名称/主色/描边色）；Job 级覆盖；预设默认；样式选择器/编辑 UI | T1-10 | B-07, C-16 |
| T2-05 JobDetail 3D/字幕完善 | 3D 输入/输出 15 项选择与可见性规则；深度滑条；视频字体缩放样式；Subtitle source（内嵌/外挂）；告警（PGS、红蓝灰度、图片字幕）；试转/测试入口 | T2-01..T2-04 | B-07, C-04/05/07/15/16/18 |
| T2-06 Media3 预览 | 原片/成品 ExoPlayer 控制；音轨跟随/切换；页面生命周期释放；不支持格式降级文案 | S0-09 | D-02, D-03 |
| T2-07 测试转换页 | 页面 UI/状态机（空闲/运行/完成/失败/取消）；区间滑块、时长 3/5/10/30/自定义；自动/手动布局；独立 worker/进度；另存/分享；关闭取消；清理；在线分支留口（M4 接） | T2-06, T1-11 | D-01..D-07, D-09 |
| T2-08 3D/字幕 e2e | SBS/OU/HSBS/红蓝/交错/隔行/Mono2D 像素/参数验证；字幕 GBK/双眼/seek 平移/字体名逗号；3d-convert；旧 3DS 3D | T2-01..T2-03 | 测试 §5.1 |
| T2-09 平台字幕入口（本地占位） | 详情页「平台字幕（下载）」UI/状态机与缓存目录接口（实现 M4 接解析器） | T2-05 | F-14, D-08 |

**M2 退出条件**：详情页能改 3D/字幕并转换出正确 3DS SBS/OU→SBS/MPEG-4 产物；自动检测与手工覆盖正确；测试转换页可跑全流程并预览/另存；3D/字幕仪器 e2e 绿。

## M3 · 局域网串流（4–5 周）

| 任务 | 内容 | 依赖 | 功能 ID |
|---|---|---|---|
| T3-01 设备档与门控纯逻辑 | `DeviceCatalog`/`DeviceProfile`/`direct_play_ok`/`remux_ok`/`mb_rate`/`is_8bit`；`jump_links` 逻辑；金样 | T1-12 | E-08, E-12 |
| T3-02 会话/清单引擎（纯逻辑） | `SessionManager` 状态机：准入 4（锁内+pending+RAII）、冻结/唤醒同闸、冻结上限 8（kill-suspend 最老、remux 豁免）、seek_restart、backfill 规划、位置保留重建（K/三态/携带原始 seq）、清单合并/fullwindow/vodify/rewrite/占位（纯函数+虚拟时钟 fake 进程测试） | T3-01 | E-09..E-11, E-13..E-17, E-27 |
| T3-03 Ktor 服务器与路由 | CIO 服务启停/端口重试/状态/访问日志/连接计数；路由全表（不含 online 占位）；Range/HEAD/416；`.tmp`/白名单/穿越防护；`/healthz`；字幕 `/sub` VTT 管线；`/diag` 资产与信标消毒 | T3-01, T1-05 | E-01..E-06, E-18, E-23, E-26 |
| T3-04 编码/remux 会话接线 | `xcode_args` 金样（立体/平面/Mono2D/隔行/fps cap/SEI/setsar/HLS flags/copyts/start_number/limit）；remux 会话；真实 ProcessSupervisor 信号；`dirOf`/缓存命中/目录布局/心跳/done.flag/`.tmp` 清理/孤儿清扫 | T3-02, T1-06, S0-01 | E-07, E-09, E-10, E-14..E-17, E-19, E-20, E-24 |
| T3-05 串流字幕 UI 与标签 | 浏览器字幕语言标签/帧字符串，subwatch 注入与 `/substatus`；中文字幕豆腐说明 | T3-03 | E-18 |
| T3-06 串流页与 QR（含热点引导 E-28） | 服务器开关/地址（多地址，排除 VPN）/QR 生成/复制/停止确认；**「让掌机连上」卡片：API33+ LOHS 一键+SSID/密码展示/释放；API26–32/系统热点引导+手动凭证展示；两步引导/VPN 提示**；Now Playing；诊断日志查看；权限/省电引导（首次） | T3-03, S0-04 | E-02, E-03, E-04, E-22, E-23, E-28 |
| T3-07 StreamServerService | specialUse FGS（无超时）、通知（地址/停止/复制）、START_STICKY 语义与降级路径、`lan_server` 标志、WakeLock/WifiLock、Doze、任务划掉、服务重建 | S0-04, T3-03 | E-25, I-03, I-05, I-13 |
| T3-08 串流 e2e | 仪器+Ktor 全路由；真实 HLS 会话/seek/占位/回填；并发 4/第 5 拒绝 ASCII；冻结/唤醒/上限；位置保留重建四回归锁；熄屏真机；浏览器三端手测前置 | T3-02..T3-07 | 06 §10, 10 §5.2/§6 |
| T3-09 诊断与页面完善 | `/diag` 页与资产回归、`/diag/log` 信标、viddim 脚本；3DS 页面文案测试（禁简体中文 UI/英日提示/转义/`width:100%` 无溢出方案）；PSP 极简页与首页无在线区；Vita onclick 测试 | T3-03 | E-06, E-23, E-27 |

**M3 退出条件**：手机开服务器后 3DS/Vita/PSP 真机可看（先本地文件）；观看门控/seek/并发/上限/重建回归锁全绿；锁屏 15 分钟串流通过；停止释放全部资源。

## M4 · 在线中继（3 周）

| 任务 | 内容 | 依赖 | 功能 ID |
|---|---|---|---|
| T4-01 RemoteResolver 落地 | 按 S0-05 结论实现首选解析器（resolve/search/related/expandMulti/fetchSubtitles/version）；错误分类三语；超时/取消/并发上限；搜索结果固定 `limit=8`；相关推荐仅 B 站最多 12 条；`MockResolver` 测试驱动 | S0-05, T1-01 | F-02, F-03, F-10, F-14, F-15, F-21 |
| T4-02 代理策略 | `ProxyPolicy` 分站三态（auto/direct/url）；OkHttp 配置；解析器参数传入；设置存储/校验；测试矩阵（模拟系统代理） | T4-01 | F-13, H-06 |
| T4-03 队列 URL 入队 | Home URL 输入行功能；resolve 元数据（loading/错误/去重）；`Job.Remote` 书签持久化/恢复；站点徽标/摘要；移除同步站点页 | T4-01, T1-07 | A-12, F-01, F-04, F-18 |
| T4-04 窗口化桥 | `UpstreamBridge` 注册幂等/注销；`/relay/up/{key}` 首窗+流窗+钳制/截断/416/Content-*（仅回环来源）；`-reconnect` 自愈；`MAX_RELAY_BYTES`；溢出/错误日志；解析缓存按 pageUrl TTL 1h/切站点代理失效/网络变化清空；403 重解析一次作为可选增强（不阻塞平价，单测标注） | T3-03, T4-02 | F-11, F-12, F-19, F-20 |
| T4-05 在线串流接线 | playlist 远程分支：resolve_cache(pageUrl,1h)→bridge→localhost URL→ephemeral 会话（门控/seek/重建继承）；双输入（vurl/aurl）；临时目录/清单等待 30s；结束/15min TTL/停止清理 `relay-sessions`；**远程 Auto 条目 3D 检测串行 worker**（新鲜解析+headers/代理抽帧、内容检测、≥4s 地板、写回仅 Auto、`remote_rv` 共享缓存、手工优先） | T3-04, T4-04 | E-21, F-11, F-17, C-08 |
| T4-06 在线转换 | process 任务远程分支：resolve→`downloadToFile`（0–30%）→本地统一链（30–100%）→蒸发清理；失败/取消清理；音频第二输入；试转/测试转换在线分支；磁盘/空间预检 | T4-04, T4-05, T1-07, T2-07 | F-16, F-18, D-08 |
| T4-07 机上在线页面 | `/online/{site}`（搜索框/快捷词/书签列表/缺解析器横幅）；`/online/{site}/search` 执行搜索（limit 8）+结果图（LRU）；`/online/enqueue/{oid}` 入队幂等+**303** 跳 `/player/{id}`；`/online/related/{oid}`（仅 B 站/最多 12/YouTube/未知 404；不做自造入口）；首页在线区在片库后且 PSP 不渲染；页面错误/空态英文；HTML 转义 | T4-01, T3-03, T4-03 | F-05..F-09 |
| T4-08 平台字幕接线 | 详情页「平台字幕」→fetchSubtitles→websubs 缓存→External 源；烧录/mux/VTT 复用；B 站空结果提示；缓存清理 | T4-01, T2-09 | F-14 |
| T4-09 在线设置页 | URL 输入行 Proxy 面板（分站三态，选择即保存并失效该站缓存）；快捷词编辑（分站）；设置页策略展示/入口；书签/队列入口；解析器版本/诊断显示 | T4-02, T4-07 | H-06, H-07 |
| T4-10 在线测试与联调 | Mock 全链（桥 2.5MB 跨窗字节/403/取消/蒸发/入队幂等/303/limit 8/解析缓存 1h/切代理清单站/远程 Auto 检测写回）；live 手动链（YT+B 站播放/搜索/相关/字幕）；真机 3DS 站内搜索→点播→快捷词→Proxy 面板与远程检测展示 | T4-01..T4-08 | 07 §9, 10 §5.2/§6 |

**M4 退出条件**：真实 YouTube/Bilibili 链接在队列入队→（真机）串流到 3DS/Vita→（转换）产出文件→临时数据全清；搜索/相关/快捷词/平台字幕可用；代理三态矩阵通过；在线 mock 全链绿。

## M5 · 更新 / 打磨 / 发布（2–3 周）

| 任务 | 内容 | 依赖 | 功能 ID |
|---|---|---|---|
| T5-01 更新检查 | `UpdateProtocol`（rv1 签名/URL/消毒/semver/公告选取/回退）金样与 KAT；每日节流 DataStore；启动自动+设置手动；失败静默；mock 端点联调 | T1-01, S0-06 | G-01, G-02 |
| T5-02 公告弹窗 | md→plain 规范化（桌面夹具全过）；弹窗 UI（三语选段/回退/空态）；跳过版本；立即升级/稍后 | T5-01 | G-03, G-04 |
| T5-03 APK 自更新 | 下载器（进度/取消/断点可选/校验 sha256/staging 清理）；安装器（PackageInstaller + 回退 ACTION_VIEW、未知来源权限引导、版本/签名容错）；失败回退浏览器；`play` flavor 关闭 | S0-08, T5-01 | G-05, G-06, G-09, I-04 |
| T5-04 服务端按 os 发布联调 | 与 zhuikan-api 完成 Android 资产发布/按 os 最新版/公告字段；发布一个内部测试版走通真机检查→下载→安装 | S0-06, T5-03 | G-07 |
| T5-05 设置/关于/日志完善 | 主题/语言全套；关于/版本/解析器/ffmpeg 版本/许可/NOTICE；日志查看/分享；崩溃文件提示；重置 iid；清缓存；省电引导 | T1-09 | H-01..H-11, G-08, I-12, I-14 |
| T5-06 全量三语与无障碍 | strings 三语补齐/门禁；TalkBack 核心流；200% 字体；对比度；高对比/深色检查；3DS 页面文案测试（禁简体中文 UI/英日提示/转义） | T1-09 起 | H-01, I-14 |
| T5-07 自适应/多窗 | 平板/横屏双栏；折叠屏；旋转状态保持；输入法 insets | T1-09 | I-12 |
| T5-08 平台健壮性 | FGS 超时处理与提示；OEM 引导；进程死亡恢复演练；孤儿清扫；存储低空间/满盘；权限拒绝路径；网络切换；崩溃日志 | T5-03 | I-08, I-10, I-11 |
| T5-09 发布工程 | R8 规则/映射；签名/Play flavor；APK 门禁（16KB/体积/权限/证书）；三语 README + release notes（模板同桌面两段式）；NOTICE/许可；版本号策略；tag 触发 CI；真机发布清单 | 全部 | G-08, G-09, 10 §7 |
| T5-10 全量回归与真机验收 | 执行 10 §6 掌机+平台全清单；性能/耗电/温度抽样（1 小时转换、30 分钟串流）；`01 §6` 平价清单逐项打勾；缺陷清零评审 | 全部 | 01 §6 |

**M5 退出条件（v1.0.0 发布门）**：
1. `01 §6` 平价验收清单全部勾选并有证据；
2. 10 §7 门禁全绿（测试/覆盖率/lint/APK 检查/三语）；
3. 掌机三机型 + Android 三版本 + 一个 OEM 真机清单签字；
4. 更新链路真实端点通过；签名密钥/发布流程确定；
5. 文档/发布说明/README 三语齐备；风险登记剩余项有明确接受/缓解说明。

## 里程碑产出与验收一览

| 里程碑 | 周期（估） | 可演示能力 | 强制证据 |
|---|---|---|---|
| M0 | 2–3 周 | 真机跑 ffmpeg/中文烧录/解析器原型/FGS 存活/APK 自装 | spike 记录 + 文档回填 |
| M1 | 4–5 周 | 选文件→转 3DS 2D/PSP/Vita/旧 3DS→MediaStore；队列/取消/恢复/试转 | JVM 金样 + 仪器 e2e 绿 |
| M2 | 3–4 周 | 3D 自动检测+15 型输入输出+Mono2D+双眼字幕+测试转换预览 | 3D/字幕 e2e 像素/SEI 证据 |
| M3 | 4–5 周 | 手机开串流→3DS/Vita/PSP 浏览器看；3D 自动；字幕轨；门控/上限/重建；VPN 共存与热点引导/LOHS 凭证展示 | 三设备真机 + 门控回归锁 + 锁屏测试 + VPN/热点矩阵 |
| M4 | 3 周 | 在线链接入队→串流/转换；掌机搜索/相关/快捷词/平台字幕 | live 手动链 + mock 全链 + 蒸发断言 |
| M5 | 2–3 周 | 更新/公告/自更新/设置/三语/无障碍/发布包 | 门禁全绿 + 真机清单 + 联调记录 |

## 排期建议（并行度）

- 1 名工程师：M0→M1→M2→M3→M4→M5 顺序，约 18–24 周（含缓冲）。
- 2 名工程师：M0 共同验证后，A 负责引擎/3D/在线（T1-02..T1-06, T1-12, M2 引擎、M4）；B 负责平台/UI/服务器（T1-07..T1-11, M3 服务器与 FGS）；M2 与 M3 可部分并行（M3 纯逻辑 T3-01/02 可先写）；约 12–15 周。
- 外部依赖提前启动：S0-06/T5-04 服务端协调（越早越好）；真机/掌机设备就位（M0 就要有 New 3DS/Vita/PSP/至少 3 台 Android）；签名密钥/Play 开发者账号（若走 Play，M5 前数周准备，审核周期不确定）。

## 发布检查单（v1.0.0，借鉴桌面流程但适配 Android）

- [ ] 版本号与 versionCode 定稿；`CHANGELOG`/release notes 三语（公告三语标记格式如用 `notes_i18n` 可沿用桌面解析管线）
- [x] **版本递增规则（2026-12-27 用户裁决）**：每次编译交付 APK 前 `versionName` 加 `0.0.0.1`（当前 `1.0.0.14`，下次 `1.0.0.15`，以此类推），`versionCode` 同步 +1；产物 `dist/RetroVid-<version>-android.apk`；多段版本号比较（`compareSemver`）保持可用
- [ ] 主分支全量门禁绿（含模拟器仪器、16KB、体积、权限、证书检查）
- [ ] 真机验收清单签字；已知问题/限制写入发布说明（如：老 3DS 不能浏览器串流；中文字幕在 3DS 浏览器豆腐需烧录；**远程 Auto 条目的 3D 检测结果仅 `SBS/HSBS/OU/HOU`，反向族需手工指定**；OEM 省电白名单说明）
- [ ] 签名：发布 keystore 安全存放/备份；上传证书/Play App Signing 配置（如适用）；APK 文件名 `RetroVid-<ver>-android.apk`；sha256 记录
- [ ] 更新 API 发布（按 os=android）与 GitHub Release 资产上传；检查端点实际返回 Android 最新版/公告/assets sha256
- [ ] 真机从 v1.0.0-rc 升级到 v1.0.0（或上一个小版本）验证自更新
- [ ] README 三语/文档站/使用说明（含 3DS/Vita/PSP 步骤、权限与省电引导、隐私说明、许可/NOTICE/源码链接）
- [ ] 商店（若上架）：隐私政策、数据安全表（仅更新上报字段）、前台服务类型声明说明（specialUse 理由）、权限声明（安装未知应用不在 Play 包）、内容分级/截图/三语描述；审核前测试轨道
- [ ] 发布后验证：真实新装、升级、卸载重装；监控用户反馈渠道（GitHub issues）；崩溃日志用户可自愿分享
