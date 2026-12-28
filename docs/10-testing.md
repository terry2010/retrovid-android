# 10 · 测试策略与质量门禁

> 目标：功能平价不靠人肉记忆；**每个功能条目（01 表）至少一个自动化用例或一条真机记录**。桌面版 530+ 测试与大量「血泪回归锁」是 Android 测试设计的蓝本——把测试意图与金样搬到 JVM/仪器层，而不是把「单测绿」当完成。
> 桌面教训总纲：**测试绿≠覆盖着陆；实现即真相的陷阱**——期望值必须来自外部金样/合成片像素反验/真机记录，不能从当前实现反推。

## 1. 测试层级

| 层 | 运行位置 | 工具 | 覆盖 |
|---|---|---|---|
| L1 JVM 单元 | `./gradlew test`（任意机器） | JUnit4/5 + kotlinx-coroutines-test + Turbine | 纯引擎：预设/校验、命令构建 argv 金样、几何、zimg 预算、3D 映射、字幕生成/编码/平移、检测算法、HTML 渲染/转义、设备门控、缓存键、协议签名/公告规范化、状态机（注入时钟/进程 fake）、桥/解析纯逻辑、Room/DataStore（Robolectric） |
| L2 集成（JVM + Ktor testApplication + 假进程/假网络） | 同上 | Ktor `testApplication`、MockWebServer、OkHttp、Robolectric、Room in-memory | 路由/HTTP 语义、会话门控（4/8 上限、唤醒同闸、seek/回填/重建决策）、桥窗口字节流、在线入队链路、下载/取消/蒸发、更新下载器、设置/预设导入 |
| L3 仪器（Android + 真 ffmpeg/ffprobe） | 模拟器（本机 Apple Silicon 用 arm64-v8a 镜像；Linux CI 可 x86_64）/真机（arm64） | AndroidX Test + Instrumentation + Compose UI Test + MediaStore/ContentResolver | 进程打包执行、SAF/MediaStore 发布、真实转换端到端（合成片→ffprobe/像素反验）、真实 HLS 服务字节、FGS/通知、权限、Intent、自更新安装器路径（部分需手工确认） |
| L4 真机/掌机手测 | 真设备 | 清单（§7） | New 3DS（2D/3D 自动）、老 3DS 文件、PS Vita、PSP、Android 8/11/13/15/16、OEM（小米/三星/华为）熄屏/热点/自更新 |
| L5 Live 外部（手动/夜间任务） | 联网 | `@Ignore` 或 `liveTest` task | 真实 YouTube/Bilibili 解析/搜索/相关/字幕/播放/转换；更新 API 联调 |

> L1/L2 在 CI 每次 PR 必跑；L3 模拟器每次 PR（缓存 ffmpeg）；L3 真机/L4 按里程碑/发布门禁人工签字记录（结果写 `docs/test-runs/` 可选）。

## 2. 测试替身与注入点（架构前置要求）

- `Clock`（可手动推进）：门控超时/心跳/缓存 TTL/每日检查。
- `ProcessSupervisor` 接口：fake 记录 spawn argv/env/cwd，模拟进度输出/退出码/挂死/忽略取消；真实实现有独立仪器测试。
- `RemoteResolver` mock：确定性 resolve/search/related/subtitles/expand。
- 网络：MockWebServer（上游 CDN/403/短读/慢读/Range/416）；OkHttp 时间/连接注入。
- 文件系统：测试用临时目录（instrumented `context.cacheDir` 下唯一子目录；JVM 用 `@TempDir`）；`StreamCacheRoot` 可注入。
- 时间/线程：`runTest` 虚拟时间；进程/网络用真实 I/O 时不用虚拟时间断言墙钟。
- `AppLog` sink 可捕获（断言日志不含敏感/含诊断信标）。
- `MediaStore`/`ContentResolver` 抽象为 `MediaPublisher`（fake 可断言调用序列；真实实现 Robolectric/instrumented）。

## 3. 合成媒体资产（确定性、小型）

所有需要 ffmpeg 的测试用合成片源（**不提交 mp4/mkv 到 git**；运行时用捆绑 ffmpeg lavfi 生成到测试临时目录，一次性/幂等缓存）。

| 资产 | 生成方式（示意） | 用途 |
|---|---|---|
| `flat_16x9.mp4` | `testsrc2=size=640x360:rate=24:duration=6` + `sine` + libx264/aac | 平面基础/预设/进度/取消 |
| `flat_43.mkv` | testsrc2 480x360 + 两路音轨（不同频率 sine）+ 内嵌 srt 字幕轨 | 多音轨/内嵌字幕 |
| `sbs_3d.mp4` | 左右各一不同图案（testsrc2 与 smptebars 或平移色块）800×240 源拼 1600×240 或直接 800×240 SBS 合成 | SBS→3DS/双眼字幕深度/Mono2D 像素左右验证 |
| `ou_3d.mkv` | 上下两眼不同色块/图案（1920×540 拼 1080 高或 640×720） | OU 重排/无腰斩/自动检测 |
| `hsbs_3d.mp4` | 半幅 SBS（1920×1080 含 HSBS 内容） | half unsquish/检测 |
| `anaglyph.mp4`、`interleave_rows.mp4` | 过滤生成 | 输入族覆盖 |
| `interlaced.ts` | 合成时用 `setfield=tff` / `tinterlace` 加 field_order | 隔行 yadif 生效（pixel 对比梳齿） |
| `hi10p.mkv` | libx264 `-pix_fmt yuv420p10le` | 8bit 门/remux 拒 |
| `short_6s.mp4` | 短时长 | 试转 3s/测试、检测时长地板 |
| `sub_gbk.srt` / `sub_utf8.srt` / `sub.ass` | 文本字节生成（GBK 编码由测试代码编码） | 字幕编码/样式/深度/seek 平移 |
| `multi_audio.mkv` | 2 音轨（440Hz/880Hz） | 音轨选择（频谱/音量断言或 output probe 声道） |
| `cover.mkv` | attached_pic mjpeg 前置 | 封面流不被当选/`-map 0:V` |
| 在线 mock：上游字节流 | MockWebServer 提供分段字节/自定义 403/416/Range | 桥、下载、蒸发 |

- 生成器放 **L3 仪器测试源集**（`app/src/androidTest/.../TestMedia.kt`，或作为测试资源由 `androidTest` 读取），用设备 `nativeLibraryDir` 的 ffmpeg 生成；仪器测试一次运行多断言（共享资产），失败时保留输出供检查（CI artifact）。**JVM 单测（L1/L2）不依赖本机 ffmpeg**（CI 无）：只读取已提交的**金样数值/字节**（小文本 JSON）做纯函数测试；若确需 host ffmpeg 冒烟，另设可选 `tools/ffmpeg-test` 任务并对缺失 ffmpeg 显式 skip/失败，不混入默认套件。

## 4. 金样一致性向量（从桌面移植）

放 `core/engine/src/test/resources/golden/`；来源标注桌面测试名（`command::tests::*`、`input3d::tests::*`、`transcode::tests::*`、`presets::tests::*`、`subtitles::*`、`stereodetect::*`、`device::*`）。**每条金样写「输入→期望」的独立数据**（JSON/文本），测试只读金样并断言实现输出；禁止从 Kotlin 实现生成期望。

必须覆盖（对应 05 §10 V-01..V-20 与 06 §10）：
1. 7 预设解析→关键字段/默认值；病理/合法校验 9+5。
2. `buildArgs` 快照（按场景拆多个小快照而非巨串）：平面 2D 各预设、SBS 立体、OU 输入→SBS、half 输入、Mono2D、隔行、双输入 seek、外挂字幕 burn、mux 内嵌/外挂、copy 音频、默认字幕/自定义样式。
3. 断言片段：`-ss` 位置/次数、`-map 0:V:0`、`-map -0:s`、`-f <muxer>`、参数-值相邻（解析 argv 检查每个 flag 后随值）、`-metadata:s:v:0 stereo_mode=...`、无 `-stereo_mode`。
4. 几何/滤镜：`eye_frame_dims` 全族、`mono_eye_filter` 全族、`split_filter_chain` 关键片段（`pad=400:240`、crop 左右序、half unsquish、OU `stereo3d=abl:sbsl` 等）、`zimg_eye_geometry` 合法/回退矩阵（含奇数）、`decrease_fit_dims` 边界。
5. 串流 `xcode_args`：N3ds/Vita/Psp 立体/平面/Mono2D/隔行/超 fps cap/未超 cap、`frame-packing=3` 有/无、`setsar=1/2` 有/无、HLS flags、`-hls_segment_filename` 相邻、`-copyts`、`-start_number`、`-t`。
6. 字幕：编码检测样例（UTF-8 BOM/UTF-16LE/LE/GBK/BIG5/CP1252）、ASS 生成文本（样式行、PlayRes、事件、SBS 双眼+深度边界）、seek 平移（事件前移/丢弃/截断）。
7. 检测算法：合成数学样例向量（直接调纯函数/特征，不依赖视频解码）+ 真实验片夹具（live/仪器）；本地 `detect_input3d` 三层优先级与条件（≥640×240、时长≥1s、文件名短路/误命中由手工覆盖）；远程扫描资格（Remote+Auto+未检测/未派发；手工格式纯预解析写 `remote_rv`）、远程时长 <4s 跳过、`detect3d_queued` 不重试、写回仅当仍 Auto 且未检测。
8. 设备门控：`direct_play_ok/remux_ok` 真值表（含 hi10p、fps 0、acodec 空、容器 mkv 直发拒、宏块率边界 18000/18001 等）。
9. 页面渲染：`index/player/online/related/diag` 各设备的 HTML 快照关键片段 + 转义用例（`<script>`, `"`, `'`, `&`, 中文 URL 编码）；3DS 页面**禁简体中文 UI 文案**（如「转码中」不存在，桌面 v0.8.5 实证同款）；`hint3d` 英日双语、错误条 `エラー発生 / error`；字幕 `sub_label`/`embedded_track_label` 映射（简体中文/繁體中文/中文/English/日本語/한국어/未知回退）；播放页 `width:100%`、无 `height:240px`/`max-width:none`/`position:fixed`（源码 `43e0eda` 回退锁）；`index` 在线区在 rows 之后且 PSP 不渲染；`PlayerUpgrade` 仅 LiveTranscode 注入。
10. 更新协议：`report_sig` KAT 向量（桌面/Python 同 key/canon；跨语言测试向量）；`sanitize` 响应（非法 latest 字符集/超长/非法 assets hash/notes_i18n 过滤）；`compare_semver`；`pick_announcement` 回退链；`md_to_plain` 全部桌面夹具（粗体/链接/代码/标题/引用/HTML 注释/下划线/snake_case 不误伤）。
11. 门控/状态机（fake 进程/时钟）：取消旗单次消费、看门狗 100ms 触发、done 后不再发信号、进程退出后回收、队列状态迁移、顺序执行唯一运行、中断恢复。
12. 缓存键：含全部维度；版本常量变化使 key 变；在线不入持久缓存键。

**金样维护**：桌面语义变更时同步更新金样（走 PR 评审）；金样变更=行为变更，需在变更说明写明桌面源对应 commit。

## 5. 仪器测试与端到端（L3）

### 5.1 引擎/转换 e2e（真 ffmpeg，arm64 真机或模拟器 debug 构建）
- 模拟器选择：**本机 Apple Silicon 只能跑 arm64-v8a 系统镜像**（如 `system-images;android-36;google_apis;arm64-v8a`；16KB 页验证用 `system-images;android-36;google_apis_ps16k;arm64-v8a`），debug 包已含 arm64 原生即可直接跑；`x86_64` 镜像仅 Linux KVM CI（可选）。本机工具链安装见 03 §7.1。
- 每个内置预设：合成片→完整转换→产物断言（ffprobe：codec/容器/尺寸/帧率/SAR/音频/时长；时长容差 ±0.5s；像素抽帧断言：尺寸/色块位置/字幕区域亮度/左右眼差异）。
- 关键行为回归锁（对应桌面 e2e/测试名意图）：
  - SBS 3D 输出 800×240 MKV + `stereo_mode` 元数据 + 双眼内容正确（左眼来自源左半）；
  - OU→SBS 无横向腰斩（左右眼均为正确画面，像素对账）；
  - HSBS→SBS 解挤压；
  - Mono2D：只取左眼、无 `setsar=1/2`、无 `frame-packing` SEI（ffprobe 边数据/码流扫描 SEI NAL 或 x264 参数验证）；
  - 串流立体：HLS 分片 800×240、SEI frame-packing type3 存在、SAR 1:2（ffprobe 流/side data 或码流解析）；Mono2D 分片平面；
  - 隔行源：yadif 生效（输出无梳齿；或 args 断言 + 画面帧对比）；
  - hi10p 源：3DS 串流走转码而非 remux/直发；
  - PSP：Baseline profile、level 2.1、ref≤3、无 B 帧金字塔（x264 info/mediainfo 级/ffprobe profile/level）；
  - 3d-convert：分辨率/fps 不变、音频 copy（音频包 bit-exact 或 ffprobe 时长/编码）、MKV 元数据正确；
  - 字幕：UTF-8/GBK 烧录像素（预期区域出现文字对比度）；**seek 平移**（00:30 起试转 10s，第 2s 处字幕像素出现）；SBS 双眼深度 0 与 +4 的两眼偏移差异可测；mux 模式 ffprobe 有字轨；图片字幕告警；字体名含逗号不破坏样式；
  - 音频：多音轨选第二轨（输出音轨内容/时长对应）；loudnorm 后响度接近 -14 LUFS（容差）或至少非静音/未削波；单声道源不塌；
  - 预设：`3d-convert` loudnorm 不生效（copy）；`movflags faststart`（mp4 moov 前置）可断言字节位置；
  - 测试/试转：时长正确、固定名覆盖、不发布到 MediaStore（fake/查询断言）；
  - 取消/孤儿：挂死模拟（假进程）；真实长转换取消后 `kill -0` 无子进程；启动清扫孤儿（唯一标记归因）；
  - 远程 Auto 检测 e2e：mock 解析器 + 本地 HTTP mock 媒体源（带 headers 断言）→ 抽帧内容检测写回 `detected3d`；手工指定后不被覆盖；<4s 跳过；`remote_rv` 缓存供试转/转换复用；
  - 3D 信令分链：文件 3ds-sbs 产物含 StereoMode、**无** SEI、SAR 1:1；同源串流 HLS 分片含 SEI type3、SAR 1:2、尺寸 800×240。

### 5.2 串流服务器 e2e（仪器 + 真机本地 HTTP）
- Ktor 启动→真实 HTTP 客户端（OkHttp）请求全路由：Range 206/416/HEAD、`.tmp` 404、白名单/穿越 400、`no-cache` 头、Content-Type；URL 编码中文文件名显示/链接。
- 真实会话：`/live/{id}/3ds/index.m3u8` 经等待→首清单含占位/伪 VOD 结构；分片 188 对齐、`ENDLIST` 在完成后/占位回填；`MEDIA-SEQUENCE` 首序号正确；seek 请求（`?seg=N` / 远未来分片）触发重启且 1–3s 内返回（真机在相对宽松阈值断言，不用脆弱墙钟；主要逻辑用 fake 进程虚拟时间测）。
- 门控：真实 ffmpeg 会话空闲（注入短阈值时钟）→ 进程状态 T/SIGSTOP；新请求→恢复；8 冻结超限最老 kill-suspend；remux 不冻结；`MAX_ACTIVE_PRODUCERS` 并发压力脚本（4 成功/更多 503 ASCII）。
- 三设备页面：UA → 对应 HTML（3DS 页 `width:100%` 视频+流内按钮/英日提示/禁简体中文 UI/无高度优先或 fixed 方案；PSP 无 flex/grid 且首页无在线区；Vita `onclick`；手动路径；`/online/{site}` 缺解析器横幅；`/online/enqueue` 303 重定向）。
- 字幕 VTT：`/sub/{id}` 正确 `WEBVTT`；`/substatus` 0/1；subwatch JS 仅在无轨时注入。
- 在线远程分支（mock 解析器 + MockWebServer）：playlist→桥→localhost URL→会话；会话结束/停止→`relay-sessions` 消失；持久缓存不含在线。
- 诊断：`/diag` 返回、`/diag/hls` 资产、`/diag/log?m=` 消毒（控制字符/512）写日志。
- 真实掌机（L4）：见 §7。

### 5.3 Android 平台测试
- Robolectric：Room 迁移/恢复（含 `interrupted` 标志）、DataStore、Intent 解析（SEND/VIEW）、通知构建、权限状态分支、MediaStore 调用（shadow）。
- 仪器：SAF 选择替身（用 `Instrumentation` 注册 activity result 较难→用接口 Fake + 手工真机清单覆盖；或 `ActivityScenario` + Espresso Intents 验合约）、MediaStore 真发布（测试目录独立子路径，用后删）、FGS 启动/通知（`ServiceScenario` 或 instrumentation）、`nativeLibraryDir` 执行 ffmpeg、`Os.kill` 信号、锁获取释放、网络接口枚举（含 fake `tun*` 过滤断言）、`FileProvider` URI、PackageInstaller 路径（真机手工完成安装确认；自动化验证会话创建/写入/取消/失败）。**本地热点（E-28）**：`HotspotController` 抽象成接口（fake 可测权限/回调/错误/释放状态机）；真机仅 API 33+ 仪器/手工验证 `startLocalOnlyHotspot` 拿凭证与 `onStopped`，API 26–32 验证只走系统设置引导不请求定位。
- Compose UI 测试（已自动化 `UiRegressionTest`）：首页格式链（`Auto (3D HSBS) -> 3DS SBS`/`Auto (2D) -> 3DS 2D`）、无 Preset·size 副标题/Queued/Retry/旧底栏、默认输出底部抽屉与默认值写入；卡片左滑露出并点击空白/其他卡片恢复（不误进详情）；长按按住左滑/松手恢复；详情页原视频格式手动覆盖、输出格式仅有效去重选项（3DS SBS/3DS 2D）与恢复预设默认、无输出预设下拉、来源按钮 `Open Bilibili`+`Copy URL`；串流页紧凑状态卡/结构化使用说明/无切换提示/运行态竖排二维码地址 chips/复制地址/停止恢复。**服务生命周期（`StreamLifecycleTest`）**：companion start/stop intent、`START_NOT_STICKY`、null intent/taskRemoved 停服、清 `lan_server`。**转换回归（`QueueControllerTest`/`CommandBuilderTest`/`AppLogicTest`）**：2D 源保持 2D 不写 stereo 元数据、3D 源保留 SBS 元数据、输出解析/允许集合/I18n 标签。其余待补：**
  - 队列空/有/运行/完成/失败态；添加→详情显示字段；**Settings → Proxy 按钮→分站三态面板（Save 落盘）**；远程 Auto 检测结果展示/手工覆盖后不被回写；**串流页热点引导卡片（E-28）：API33+ 本地热点开启后显示 SSID/密码/复制、失败降级系统设置引导、API<33/系统热点模式手动填 SSID/密码展示、权限拒绝提示、VPN 检测提示行、停止服务器释放热点**；改预设/字幕/深度→状态更新；测试页三态与布局切换；串流页 QR/地址/停止确认；设置修改持久化；三语切换；字体缩放 200% 不截断关键按钮（截图/布局断言）；TalkBack 语义（contentDescription/role 断言）。
- 重启/进程死亡：无法直接杀进程于仪器内——用 Robolectric/重建容器模拟 + 真机手工 `am force-stop` 清单；验证恢复逻辑本身在纯仓库测试。另测系统 sticky 重启（`am kill`/杀 app pid，非 force-stop）：`StreamServerService` 以 null intent 重建并重新 `startForeground`（或走通知降级不崩）。
- FGS 规则（Android 15+ 模拟器/真机）：`adb shell am compat enable FGS_INTRODUCE_TIME_LIMITS com.terry2010.retrovid` + `adb shell device_config put activity_manager media_processing_fgs_timeout_duration 60000`（`data_sync_fgs_timeout_duration` 同理）→ 后台运行触发 `onTimeout` 后数秒内 `stopSelf`、无 `RemoteServiceException`、任务回 `QUEUED` 置 `interrupted`（UI「已中断（可继续）」）、回前台重置额度可重转；`specialUse` 串流不超时；`adb shell dumpsys deviceidle force-idle` / `unforce` 下 FGS 仍可转换/串流（官方资源表：运行 FGS 的进程网络无限制）；`adb shell am set-inactive <pkg> true|false` 模拟 App Standby 不把 FGS 判 idle。

## 6. 真机/掌机手测清单（L4，发布前逐项记录设备/系统/结果）

**掌机**
- [ ] New 3DS（或 New 2DS）浏览器：扫 QR → 首页（片库列表→在线区→diag）→ 点本地片播放；2D 流畅；播放页 `width:100%` 不被横向裁切、PLAY 按钮可见（旧高度优先/宽溢出已回退）；**SBS 3D 源自动切 3D**（上屏出双眼、无横向腰斩）；OU 源/HSBS 源；拖动进度 1–3s；字幕轨菜单显示语言标签（中文豆腐说明一致）；播放中挂载字幕提示重载；`/diag` 运行并回传日志。
- [ ] 老 3DS / 2DS：转换 `o3ds-*` 预设 → 拷 SD → homebrew 播放器播放（3D 元数据、播放）；浏览器首页可达但说明不播（真实表现记录）。
- [ ] PS Vita：浏览器打开 `/`→点播（`onclick` 起火）；直接 URL NetStream/其他客户端；960×544 2D；3D 源 Mono2D 正确平面（自动/手动）；拖进度。
- [ ] PSP：Tilefinch 打开极简页 → 直链/播放 HLS；480×272；拖动（HLS）；内置存储卡文件播放（`psp` 预设产物）；带宽延迟观察。
- [ ] 多设备同时播放同一片（会话共享）与不同片（并发 4）；第 5 路拒绝文案 ASCII；停止观看后约 90 秒内冻结（SIGSTOP，3s 巡检）/新请求恢复；长时间不暂停播完。
- [ ] 手机锁屏 15 分钟：串流不断、转换继续；通知仍可见（各 OEM）。
- [ ] 手机热点模式（E-28）：系统热点引导可达；API 33+ 一键本地热点（LOHS）显示 SSID/密码→3DS 手动连接→扫 URL QR 播放成功（记录接口/地址）；停止服务释放热点；权限拒绝/不兼容模式降级；LOHS 下 3DS 不能上网（符合预期）；系统热点开启/关闭两态下界面均不显示虚假“已开启”，仅候选接口提示带“可能”措辞。
- [ ] VPN 共存：VPN 关 / VPN 全局开 / VPN 分应用排除 RetroVid（记录代理 App 版本与规则、Always-on/阻止局域网设置）；3DS 经热点/同 WiFi 访问 `/healthz`+播放；QR 不含 tun IP；在线解析在 RetroVid 走 VPN 时成功；排除 RetroVid 时提示可读且本地串流仍可播。

**Android 平台**
- [ ] API 26/28：旧存储回退输出 + 扫描可见；权限拒绝路径。
- [ ] API 29/33/35/36（至少 3 档）：SAF 多选、大文件取消、MediaStore 输出可见/去重/失败无残留；通知权限允许/拒绝；FGS 各类型启动、锁屏存活、Android 15 超时行为/文档确认；16KB 页设备/模拟器（`google_apis_ps16k;arm64-v8a`）运行转换/串流；Android 15 6h 配额短超时实测（`onTimeout` 不崩、可恢复）；Doze `force-idle` 下存活。
- [ ] OEM（小米/三星/华为至少其一）：省电引导后熄屏保活；被系统杀后队列恢复；后台限制下 FGS 行为记录。
- [ ] 进程被杀（开发者选项/`am force-stop`）：重开恢复队列/书签/设置，无重复输出，无孤儿 ffmpeg（`ps` 检查）。
- [ ] 自升级：mock 端点→下载→sha 校验→PackageInstaller 系统确认→安装→新版启动；sha 错拒装；未知来源权限引导；取消/失败清理；`play` flavor 无入口。
- [ ] 分享接收：相册/文件管理器分享多个视频/字幕；从聊天 App 分享 URL；ACTION_VIEW。
- [ ] 崩溃日志：人为触发（debug 菜单）→ 生成并分享；重启提示。
- [ ] 横竖屏/小窗/折叠屏/平板 双栏；TalkBack 核心流程；200% 字体。
- [ ] 预设导入（桌面导出的 TOML/含 CJK id/病理文件拒绝）；三语切换完整。
- [ ] 在线：真实 YouTube/Bilibili 链接入队→（Auto 条目自动内容检测结果展示，手工覆盖生效）→串流到 3DS/Vita→转换→搜索/快捷词/平台字幕；队列 URL 行 Proxy 面板分站三态各一轮（切换后另一站不变、该站缓存失效）；断网/恢复；`/online/related/{oid}` 路由直测（页面无入口，不要求可点）。

## 7. CI 与门禁

- 触发：PR/push → `lint`、`ktlintCheck`、`detekt`、`testDebugUnitTest`（L1+L2）、`assembleDebug`、`connectedDebugAndroidTest`（Gradle Managed Device：本机 Apple Silicon 用 arm64-v8a 镜像，Linux KVM CI 可 x86_64；缓存对应 ABI 的调试 ffmpeg 构建；API 33/35 + 16KB 镜像按里程碑）。
- 夜间/标签：arm64 真机或 ARM 模拟器跑 L3 e2e + 16KB 检查；可选 live tests（需网络，失败不阻断主分支但日报）。
- 发布标签（`v*`）：全量 L1–L3 + 真机清单签字 + 门禁：
  - 单测/Lint 零错误；零新增警告（detekt 基线不恶化）；
  - **覆盖率**：起步目标 `core:*` 指令/行覆盖 ≥75%，v1.0 目标 ≥85%；关键模块（engine、server 门控/清单、relay 桥、update 协议）≥90%；**2026-12-28 实测 `core:*` 行覆盖 91.67%，各核心模块行覆盖均 ≥90%**；用 JaCoCo/Kover 报告；门禁脚本 `scripts/check_coverage.py` 等价（失败退出非零）；
  - APK 检查：`zipalign -c -P 16 -v 4`、体积 ≤80MB 门禁脚本、`apksigner verify --print-certs`（发布证书一致）、无权限越界（`aapt2 dump permissions` 对比清单）、`play` flavor 无 `REQUEST_INSTALL_PACKAGES`；
  - 原生清单 sha256 与 `native/ffmpeg/manifest.json` 一致；
  - 三语资源完整性检查（key 集相等/占位符/空值）；3DS 页面文案测试（禁简体中文 UI/英日提示/`width:100%`/禁 dingbat）；
  - 更新协议 KAT 跨语言向量通过；公告 `md_to_plain` 夹具通过；
  - release notes/README 三语（沿用本仓三语规则；Android README 三份）。
- 门禁阈值调整纪律（继承桌面教训）：改阈值/常量必须全库 grep 引用（fixture/注释/文档/测试名）并**重跑全量回归**后再提交；门禁脚本自检通过 ≠ 测试套件通过。

### 7.1 覆盖率工具（目标形态与 2026-12-28 实测基线）
```bash
./gradlew :core:engine:testDebugUnitTest :core:server:testDebugUnitTest :app:testDebugUnitTest
./gradlew jacocoMergedReport      # 或 Kover 合并报告 xml/html
python3 scripts/check_coverage.py --report build/reports/jacoco/merged.xml --fail-under 85
./gradlew :app:lintDebug detekt ktlintCheck
bash tools/check_apk.sh app/build/outputs/apk/sideload/release/*.apk
```
- **实测基线（JaCoCo 0.8.12 离线插桩，debug/sideloadDebug 单元测试口径；Robolectric 沙箱需离线插桩，普通 JVM agent 抓不到）**：
  - `core:*` 合并行覆盖 **91.67%**（7325/7991），指令 84.63%（57300/67707），分支 67.83%（4370/6443）；全部 7 个 core 模块行覆盖 ≥90%：
    - model 98.86%（520/526）・engine 90.89%（1985/2184）・data 90.78%（1300/1432）・platform 90.50%（648/716）・relay 94.72%（932/984）・server 90.08%（1725/1915）・update 91.88%（215/234）
  - `app` 行覆盖 21.25%（1153/5427，不含模拟器 Compose 仪器测试覆盖数据；UI 回归见 `UiRegressionTest` 11/11 仪器通过）。
  - 新增测试：`KotlinResolverTest`（relay 解析器全链 mock 网络）、`SubtitlePipelineTest`/`DataSupportTest`/`QueueControllerTest` 生命周期扩展（data）、`PlatformProcessAndMiscTest`/`MediaStoreModernTest`/`ApkInstallerTest`（platform）、`LanServerIntegrationTest` 诊断资产/路由错误/SessionManager 清理扩展（server）、`ModelCoverageTest`（model）。

## 8. 测试质量守则（桌面血泪在 Android 的对应物）

1. **异步/超时**：任何等待都有上限且失败信息含状态（进程/文件/日志尾）；测试里禁用无界 `delay`/`runBlocking` 墙钟假设；逻辑超时用注入时钟（虚拟时间）测，真机用宽松上限只作冒烟。
2. **进程归因**：并行测试中计数子进程必须按「本测试唯一输入文件名/唯一环境标记 + 父/自身条件」过滤，不数裸总数；测试夹具占位进程 `Process.waitFor()` 回收（僵尸陷阱）；不要用 shell 脚本模拟 ffmpeg（`sh` 的孙进程使 kill/pipe 语义不同于 ffmpeg）。
3. **管道**：真实子进程输出大（探测 JSON/日志）必须并行排空；测试用大输出桩验证不死锁。
4. **挂死测试要能超时**：用带超时断言（JUnit timeout/Rule）防「测试自己挂死 100s 才被 CI 杀」；阴性对照（故意拆掉看门狗确认会挂/红）在开发期做一次并记录。
5. **不写会假绿的门**：`asset.exists()` 静默跳过 → 用统一 `TestMedia.ensure` 失败即败（除非显式 `assumeTrue` 且 CI 报告 skipped）；取消/跳过路径显式断言，不靠「无错误即过」。
6. **测试隔离**：每个测试用唯一临时目录（pid/UUID）；JVM 单测不写真实用户目录/不依赖 HOME env；测试输出目录独立；不会污染 MediaStore（用自有子目录并在 `@After` 清）；共享进程内全局状态（单例/时钟/字体缓存）按需 reset；并行类不共享可变静态。
7. **反例先红**：新增回归锁先证明移除修复会失败（至少一次开发记录）；「预期值」从外部规格/金样来。
8. **参数构造测试**必须断言产物或解析后的 argv 语义（选项-值成对、位置约束），不仅断言退出码/包含子串；`-hls_segment_filename` 与值之间不得插入任何 flag 类测试必须存在。
9. **不可见的 UI 状态**：Compose 测试用语义树+状态断言；不要靠截图文字模糊匹配关键布局（截图可用于人工审阅）。
10. **L3 别用生产时间常量做假设**：如「转码肯定超过 120s」在快机不成立（桌面 `in-progress.flag` 教训）——需要长耗时用注入/暂停/慢速桩，不靠真实编码耗时；Apple Silicon/旗舰机更快，CI 慢机更快超时——先论证并发/时间窗口再用。
11. **live 测试独立标记**：网络测试不进默认套件；标记 `@Ignore`/`liveTest`；失败能区分环境不可达 vs 逻辑破；不得因 live 失败而让常规 PR 红灯（但夜间任务告警）。
12. **Mock 忠实度**：MockWebServer 模拟 B 站/CDN 必须复刻真实约束（无 Range→567 等）作为单独「对抗」测试；生产代码不得对 mock 特判。
13. **golden 不漂移**：金样文件改动需评审；生成脚本只读不自动覆写；CI 检测金样目录与预期 hash 变化提醒。
14. **权限/服务测试**：最易漏的边角（拒绝通知、未知来源、电池受限、厂商杀后台）用手测清单兜底并保持清单最新；每个 bug 修复补对应层测试或手测项。

## 9. 完成定义（DoD，每个任务）

- 代码 + 对应层测试（纯逻辑 L1；服务/路由 L2；平台/文件/进程 L3；掌机/系统 L4 手工项入清单并执行/记录）。
- 金样/文档同步（本套 docs 若行为变化更新；三语 UI 字符串齐；受影响的不变量清单核对）。
- `./gradlew test lint detekt ktlintCheck` 本地/CI 绿；新增无警告；覆盖率不降（关键模块阈值达标）。
- 涉及输出/参数/缓存/协议改动：bump 版本常量并更新相关金样/测试；涉及平台权限/服务/存储：更新 09 清单与 peril 手测项。
- 提交说明写明对应功能 ID（如 `feat(engine): C-04 3D input transforms`）与桌面参照。
