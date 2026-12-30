# 01 · 功能拆解总表

> 本文件是 Android 版的功能基线：**桌面版每一个可观察功能都落成一项带 ID 的条目**，标注优先级、里程碑、Android 落地方式与验收标准。
> 优先级：**P0** = v1.0 必须有（核心平价）；**P1** = v1.0 应有（完整平价/关键平台适配）；**P2** = 可延后到 v1.x（增强或平台受限项）。
> 里程碑：M0 技术验证 / M1 引擎+队列 / M2 3D+测试转换 / M3 局域网串流 / M4 在线中继 / M5 打磨发布（见 `11-roadmap.md`）。
> 状态列默认「规划」；实施时随任务进度更新为「进行中/完成（测试名）」。
> **实施状态（2026-12-27）**：A–I 全部 139 项功能已实现并通过 JVM/Robolectric 测试 + 模拟器 L3 E2E/UI 冒烟；逐项实现证据见 `docs/IMPLEMENTATION_LEDGER.md` 与最终交付报告。仅「需实体掌机/真机/外部线上服务」的验收项保留人工验收（见 §6）。

## 1. 功能地图

```
RetroVid Android
├─ A 输入与队列（14 项）
│   ├─ 文件/多选/分享接收/字幕配对/探测
│   ├─ 队列状态机/逐任务预设/控制/持久化恢复
│   └─ 输出发布（MediaStore）/去重命名/原子写/分享
├─ B 预设与样式（8 项）
│   ├─ 7 个内置预设（桌面 TOML 同源）
│   ├─ 用户 TOML 导入/覆盖/校验
│   └─ 默认预设/自定义字幕样式/大小估算
├─ C 转换引擎（25 项）
│   ├─ 捆绑 ffmpeg/参数构建/平面与 3D 管线
│   ├─ 3D 输入 15 型 / 输出 15 型 / Mono2D / 自动检测
│   ├─ 字幕（烧录/封装/转码/双眼深度/图片轨告警）
│   ├─ 音频（选轨/响度/声道）/隔行/zimg 偶数几何
│   └─ 进度/取消/试转/3DS 旧机 MPEG-4/3D 转换预设
├─ D 预览与测试转换（9 项）
│   ├─ 测试转换页（原片/成品双播放器/布局切换）
│   ├─ 区间与时长（3/5/10/30/自定义）
│   └─ 另存/分享/重测/在线源测试/临时文件清理
├─ E 局域网串流（28 项）
│   ├─ HTTP 服务器/端口/IP/QR/设备嗅探/SSR 页面
│   ├─ HLS 实时转码/设备档/观看门控/seek/位置保留重建
│   ├─ 并发上限 4/冻结上限 8/直发 remux 门控/缓存键
│   ├─ 浏览器字幕轨/立体 SEI/诊断页/残留清扫
│   ├─ 前台服务保活/Now Playing
│   └─ 热点引导/本地热点凭证与 VPN 共存
├─ F 在线中继（21 项）
│   ├─ URL 入队→书签→解析→窗口化桥（统一两站）
│   ├─ 机上搜索/相关推荐路由（无页面入口）/快捷词/已推送管理/多P
│   ├─ 代理三态分站/平台字幕/错误人话
│   ├─ 在线转换（临时下载→转码→蒸发）
│   └─ 解析器接口与可实现方案、HTTPS/头注入
├─ G 更新与发布（9 项）
│   ├─ 每日/手动检查（rv1 协议，os=android）
│   ├─ 三语公告/跳过版本
│   └─ APK 下载校验→系统安装器；服务端按 os 发布；Play 渠道变体
├─ H 设置与系统（11 项）
│   └─ 语言/主题/默认预设/输出位置/端口/代理/快捷词/清理/日志/隐私
└─ I Android 平台专项（14 项）
    ├─ 通知权限/三类前台服务/FGS 6 小时上限
    ├─ SAF 暂存/MediaStore 发布/进程死亡恢复
    ├─ WakeLock+WifiLock/省电引导/网络切换/热点
    └─ 16KB 对齐/ABI/旋转多窗/无障碍
```

## 2. 功能拆解详表

### A. 输入与队列

| ID | 功能 | 优先 | 里程碑 | Android 落地要点（桌面对照） | 验收标准 |
|---|---|---|---|---|---|
| A-01 | 多文件选择 | P0 | M1 | SAF `ACTION_OPEN_DOCUMENT` 多选（视频 MIME；不申请全盘存储权限）（桌面 `Add Files`） | 一次可选多个视频/字幕；返回后全部入队；取消不产生任务 |
| A-02 | 系统分享/打开方式接收 | P0 | M1 | `ACTION_SEND`/`SEND_MULTIPLE`/`ACTION_VIEW`（`video/*`）进同一入队通道；来自其他 App 的 B 站/YouTube 文本链接或短链打开首页「粘贴视频网址」弹层预填（与粘贴 URL 同流程）；`onNewIntent` 处理已运行实例 | 从相册/文件管理器分享 1–N 个视频到 RetroVid 即入队；分享在线视频链接弹出预填弹层并可解析入队；不产生重复任务 |
| A-03 | 外挂字幕选择与自动配对 | P0 | M1 | 详情页选 `.srt/.ass/.ssa`；本地多选时按主文件名配对同目录字幕（SAF 名称匹配；完整目录扫描 P2） | 选中视频+`movie.chs.srt` 自动挂载；手工换字幕立即生效于下一次转换 |
| A-04 | 文件夹/归档批量导入 | P2 | M5 | SAF 树选择目录递归展开（深度/数量上限）；对齐桌面 `expand_drop_paths` 语义 | 目录内视频按自然序入队；非视频忽略；上限保护生效 |
| A-05 | 文件探测与信息展示 | P0 | M1 | ffprobe 超时封装；展示时长/尺寸/帧率/编码/音轨/字幕轨/立体 side data；缓存探测摘要到 Job | 点击任务显示与桌面等价字段；损坏文件报错不阻塞队列；探测绝不无限挂起 |
| A-06 | 队列与逐任务预设 | P0 | M1 | 每任务独立 `presetId`，默认取全局默认预设；详情页可改；卡片以可点选 chips 显示 `自动（格式） -> 设备 输出格式`（如 `自动（2D） -> 3DS 2D`、`自动（3D HSBS） -> 3DS SBS`；点击格式 chip 弹底部选项可改输入/输出格式，同排右侧有音频/字幕选项 chips）；2D 源不强行转 3D（输出解析恒 Mono2D，不写 3D 元数据）；详情页有独立「原视频格式」手动覆盖（手动优先，重新自动识别可用）与联动去重的输出格式区，不再提供逐任务「输出预设」下拉；远程详情底部按来源显示「打开 YouTube/Bilibili」+「复制网址」（2D 固定 2D；SBS 预设仅 SBS/2D；3D Converter 全格式；不含重复 Auto） | 自动识别错时手动选原格式后卡片/转换更新；卡片格式/音频/字幕芯片弹出选项并写回；输出选项随预设/输入联动且无重复；2D 片在 3DS SBS 预设下输出为平 2D 且无 stereo_mode；卡片格式链与转换实际一致 |
| A-07 | 队列控制 | P0 | M1 | Android 首页无底部操作栏；单个任务从卡片最右侧「转换」按钮启动（Failed/Cancelled 同位置复用转换按钮，无单独重试按钮，失败原因留在卡片）；取消/打开/分享在卡片内；卡片右下角有「测试转换…」按钮（打开测试转换页，运行中或本地输入缺失时禁用）；移除通过左滑露出「删除」按钮+确认（同屏仅一张展开；点击其他卡片/空白收起；长按按住左滑提示、松手立即恢复）；卡片显示可点选输入/输出格式与音频/字幕选项（OptionChip 24dp 紧凑高度、4×0dp 内边距）；设置通过左滑「设置」按钮进入详情；**v1.2.5.1：Cancelled/Failed 仅临时显示，切换视图（离开首页）或重启 App 后经 clearTransientStatuses/启动清理归回中性 Queued，Done 保留** | 各按钮在对应状态可用性正确；取消后任务回到可重试状态；切换 Tab/重启后不再显示「已取消」或上次失败原因；卡片测试转换按钮进入测试页；左滑/长按引导/删除确认正确；Queued 卡不显示状态文案 |
| A-08 | 顺序执行状态机 | P0 | M1 | `Queued→Running→Done/Failed/Cancelled`；单 worker 顺序消费；状态与进度落库（桌面 `queue.rs`/`worker.rs`） | 状态机单测全转移通过；同一时刻至多一个转换 ffmpeg |
| A-09 | 输出目录/子目录/去重命名 | P0 | M1 | MediaStore `Movies/RetroVid/<preset.output.subdir>/<stem>.<ext>`；同名目标存在则 `_1.._n` 去重（试转例外覆盖）；文件名清洗非法字符 | 3DS 预设输出位于 `3DS/`，PSP 在 `PSP/`；重名不覆盖旧文件；产物在系统相册/文件管理器可见 |
| A-10 | 原子写与失败/残留清理 | P0 | M1 | 先写应用暂存 `*.part`（显式 `-f`），成功后发布；失败/取消删除 `.part`；启动清扫自有暂存（桌面 `.part` 纪律） | 任意时刻杀进程后无半成品出现在 MediaStore；残留下次启动被清 |
| A-11 | 队列持久化与进程恢复 | P0 | M1 | Room 存任务；进程被杀后 `Running` 任务重启时转 `Queued` 并提示可恢复；输出暂存清理 | 强制停止应用再启动，队列条目与参数仍在，无丢失/重复输出 |
| A-12 | 在线书签队列条目持久化 | P0 | M4 | 在线条目不存直链，存站点/vid/页面 URL/标题/时长/UP 主/用户参数；跨会话恢复（桌面 `online_pushes` 镜像） | 重启后在线条目仍在队列；播放/转换时重新解析，不因签名过期失效 |
| A-13 | 输出查看/分享/另存 | P0 | M1 | 详情页「打开/分享」经 MediaStore URI / FileProvider；试转片可「另存为/分享」到其他 App | 分享输出到聊天/网盘可用；打开调用系统播放器成功 |
| A-14 | 任务完成通知 | P1 | M1 | 全部完成/失败发通知（渠道：转换进度/完成）；点击回队列；Android 13+ 通知权限缺失时仍可用应用内状态 | 后台转换完成有通知；权限拒绝不崩溃仅无通知 |

### B. 预设与样式

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| B-01 | 7 个内置预设 | P0 | M1 | `assets/presets/*.toml` 原样拷贝桌面 7 文件：`3ds-sbs`(800×240 SBS MKV，libx264 High@3.1 CRF16 24fps + libvorbis 128k + 立体元数据)、`3ds-2d`(800×240 MP4 High@3.1 CRF20 30fps AAC)、`psp`(480×272 MP4 Baseline@2.1 CRF20 30fps AAC，`movflags=faststart`)、`psvita`(960×544 MKV High@3.2 CRF20 30fps AAC)、`o3ds-sbs`/`o3ds-2d`(400×240 MKV MPEG-4 + vorbis 24fps)、`3d-convert`(保持源分辨率/帧率/音频 copy，SBS 立体元数据) | 每个预设解析成功且生成参数符合桌面金样（见 05 §10）；转换产物在目标设备/模拟器可播 |
| B-02 | TOML 预设解析 | P0 | M1 | 保持桌面字段与语义完全兼容（`meta/video/audio/container/output/subtitle`，见 04 §2）；使用成熟 Kotlin TOML 库或自研受限解析器（M0 选型 [spike]） | 桌面 `presets/*.toml` 原样被解析；缺省字段默认值与桌面一致 |
| B-03 | 用户预设导入/覆盖/删除 | P1 | M5 | SAF 选 `.toml` → 复制进 `filesDir/presets/<id>.toml`；同 id 覆盖内置；列表标注「用户/内置」；可删除恢复内置；预设与桌面论坛分发兼容 | 导入 `custom.toml` 后下拉出现并可用；同 id 覆盖生效；删除后回内置 |
| B-04 | 预设字段校验与路径安全 | P0 | M1 | 移植 `validate_path_fields`：`meta.id` 非空、≤64 字符、禁 `/ \` 与控制字符（允许空格/CJK；**不**做纯点检查）；`output.subdir` ≤64 字符、禁 `\ :`/控制字符、禁绝对路径与**任意纯点路径成分**（`..`/`.`/`...`；空成分/尾斜杠允许）；`container.extension` 非空 ≤8 且仅 `[0-9a-zA-Z]`；校验失败整份拒载并提示（桌面 2026-12-20 审计根修） | 9 个病理样例全部拒载（subdir `../evil`/绝对路径/反斜杠/`a/./b`/冒号；extension 斜杠穿越/`.mkv`；id `/`/`\`）；5 个合法样例放行（CJK subdir/空 subdir/数字扩展/空格 id/CJK id） |
| B-05 | 默认输出 | P0 | M1 | 设置项默认 `3ds-sbs`；首页顶栏右上角紧凑「默认输出」底部单选选择器切换即保存（右上角三点菜单已移除） | 新任务使用默认输出；切换后立即生效并持久化 |
| B-06 | 输出参数摘要与大小估算 | P1 | M1 | 详情页展示容器/编码 profile@level/分辨率/帧率/CRF/音频/预估大小（桌面 `estimate_output_size` 同公式） | 摘要与预设一致；预估随片长变化合理 |
| B-07 | 自定义字幕样式预设 | P1 | M2 | 命名保存：名称 + 主色 + 描边色（桌面 `custom_subtitle_styles`）；可新建/编辑/删除/选用 | 新建样式后详情页可选；重启保留；删除选用中的样式回落默认 |
| B-08 | 预设导出/分享 | P2 | M5 | 用户预设经 FileProvider 分享 `text/plain` | 导出文件可被桌面版/另一台 Android 导入 |

### C. 转换引擎

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| C-01 | 捆绑 ffmpeg/ffprobe 与执行 | P0 | M0/M1 | 静态可执行 `libffmpeg.so`/`libffprobe.so` 置 `jniLibs/arm64-v8a`，`nativeLibraryDir` 绝对路径 `exec`；`FONTCONFIG_FILE`/`TMPDIR` env 显式注入；M0 验证 API 29–36 及 16KB 页设备（见 03 §4） | 真机 `ffmpeg -version` 输出（含 libass/x264/zimg/vorbis）；`ffprobe` 可跑；无 SELinux 拒绝 |
| C-02 | 命令参数构建（全字段） | P0 | M1 | 移植 `build_args`：`-hide_banner -loglevel error -nostats -progress pipe:1`、`-ss` 输入前、`-t`、map、编码器参数、`-pix_fmt`、profile/level/crf/bitrate/preset、x264_params、色标、`-movflags`、`-metadata:s:v:0 stereo_mode=...`、`-f`、输出路径；参数-值永不成对拆散 | 金样断言逐字段一致；每个预设 args 快照测试通过；`-f` 总在暂存输出前 |
| C-03 | 平面 2D 缩放链 | P0 | M1 | 预设 `vf` 原文使用（`scale=W:H:force_original_aspect_ratio=decrease:force_divisible_by=2,pad=...`）；平板/竖屏普通视频等比装盒 | 16:9 片源→预期分辨率；无拉伸；输出尺寸奇数不会出现 |
| C-04 | 3D 输入格式 → 输出链（15 型） | P0 | M2 | 移植 `Input3DFormat`：`Auto/Flat2D/Sbs/SbsReversed/SbsHalf/SbsHalfReversed/Ou/OuReversed/OuHalf/OuHalfReversed/AnaglyphRedCyan/AnaglyphRedBlue/AnaglyphRedGreen/InterleaveRows/InterleaveCols`；统一滤镜链构建、`split_filter_chain_sized`、模板占位符 `{SPLIT_TO_EYES}/{STACK}/{SUBS}` 展开 + `[0:v]→[0:V]` 规范化 | 13 类立体格式（SBS/OU 各 4、红蓝 3、交错 2；另 Auto/Flat2D）端到端合成片测试：每型输出几何/像素正确；红蓝→SBS 灰度符合；反序交换左右眼 |
| C-05 | 3D 输出格式（15 型） | P1 | M2 | `Output3DFormat`：Auto/Sbs/SbsReversed/SbsHalf/SbsHalfReversed/Ou/OuReversed/OuHalf/OuHalfReversed/Mono2D/红蓝×3/交错×2；`stack_filter`/`stereo_mode_metadata` 对齐桌面 | 每种输出的拼接/映射/元数据符合桌面金样；反转族交换两眼 |
| C-06 | 3DS 立体信令（文件链 vs 串流链） | P0 | M2 | **两条链不同**：文件转换立体（3ds-sbs/o3ds-sbs）用 MKV `-metadata:s:v:0 stereo_mode=left_right\|right_left\|top_bottom\|bottom_top` + 预设模板 `setsar=1`（每眼/末级 SAR 1:1，不吃 frame-packing SEI）；串流转码立体用 x264 `-x264-params ...:frame-packing=3`（唯一能写 SEI 45 type3 的编码器）+ 末尾 `setsar=1/2`，输出恒 SBS（OU 先 `stereo3d` 重排）；Mono2D/平面不注入立体信令；MP4 不用于 3D 输出 | 文件产物 ffprobe/比特扫描：MKV 含 StereoMode、无 frame-packing SEI、SAR 1:1；HLS 分片含 frame-packing SEI type3、SAR 1:2；New 3DS 浏览器实机自动 3D（真机清单） |
| C-07 | Mono2D 输出 | P0 | M2 | 左眼提取链：crop 左眼 + half 家族按封装方向解挤压 + 平面装盒；**无** `setsar=1/2`、**无** frame-packing SEI；fps 封顶按平面档裁决（吃 `fps_cap_flat`） | 3DS SBS 源输出为单眼 2D；像素对账左右眼选择正确；码流无立体信令；PSP/Vita 预设 3D 源自动 Mono2D |
| C-08 | 3D 格式自动检测 | P0 | M2 | 本地：probe 异步三层（流 side data/元数据 → 文件名（`.hsbs/.sbs/.hou/.ou` 等）→ **像素级内容检测**（`stereodetect.rs` 多帧 NCC 投票、半/全判别、seam、alpha-matte 守卫、时长地板、双轴）；远程：v1.2 独立串行 worker 对 `Remote`+`input3d==Auto`+未检测条目新鲜解析（带站点代理）→ 直链+headers 抽帧做内容检测（≥4.0s 地板、≥3 有效票且全票同向早停），写回 `detected3d` 并共享 `remote_rv` 缓存；仅 `Auto` 时填值，手工选择永远覆盖 | 桌面回归夹具（合成 3D 片+已知误判例）迁移后逐项通过；远程 Auto 条目（mock 解析+真 ffmpeg 抽帧）能检测并写回，手工指定后检测结果不覆盖；<4s 远程跳过 |
| C-09 | 隔行自动反交错 | P0 | M2 | probe `field_order∈{tt,bb,tb,bt}` → 滤镜链最前 `[0:V]yadif[deint]`，先于 split/crop/zscale；渐进/未知不插 | 合成隔行源输出无梳齿且链首为 yadif；渐进源参数不含 yadif |
| C-10 | zimg 偶数几何 | P1 | M2 | 整数预算 `zimg_eye_geometry`（crop_w/crop_h/scale_w 全偶，旋转宽高交换、half 家族解挤压后尺寸），zimg `min=bt709:m=bt709` + 色彩标注；不满足回退 swscale 链 | 奇数尺寸组合不触发 zimg 3074/1027 错；输出几何与桌面一致；色彩测试片不偏色 |
| C-11 | 响度归一化 | P0 | M1 | `loudnorm=true` 时先 `aformat=channel_layouts=...:sample_rates=...` 再 `loudnorm=I=-14:TP=-1.5:LRA=11`；单声道源修正 -3dB 能量；`codec=copy` 预设（3d-convert）关 loudnorm | 合成静音/响音源输出响度符合；单声道源响度不塌；copy 音频路径无 loudnorm 冲突 |
| C-12 | 音轨选择 | P0 | M1 | ffprobe 枚举音轨（索引/编码/声道/语言）；详情页可选「默认（首轨）/各轨」；映射：视频 `-map 0:V:0`（复杂链 `-map "[v]"`），单输入音频默认 `-map 0:a?`、指定音轨 `-map 0:a:<n>`（无 `?`）；在线分离音频双输入 `-map 1:a?`（桌面 `command.rs` 原样） | 多音轨源选第 2 轨输出确实为第 2 轨；单音轨/无音轨不报错 |
| C-13 | 硬字幕烧录 | P0 | M1 | 外挂/内嵌/平台字幕 → 生成 UTF-8 ASS（`ass_generate` 逻辑）→ `subtitles='gen.ass':force_style='...'`；字体名/样式串 sanitize（逗号/换行）；路径转义 `: ' % , [ ] ;` | 合成片烧录字幕像素出现在预期区域；SRT/ASS 均可用；含逗号字体名不破坏样式 |
| C-14 | 字幕编码检测与转码 | P0 | M1 | 检测 UTF-8/UTF-16/GBK/GB18030/BIG5/Shift-JIS/CP125x（chardetng+encoding_rs 等）；输入统一转 UTF-8 再交 libass | GBK/BIG5/UTF-16/CP1252 样例文件烧录无乱码；检测失败按 UTF-8 容错 |
| C-15 | 双视点字幕与深度偏移 | P1 | M2 | 立体输出时生成 SBS 双眼 ASS：每眼一份、水平位移由 `depth`（-8..+8，默认 0，建议 0~+4）计算；样式复用；单眼/平面输出不偏移 | SBS 输出左右眼字幕各自偏移正确；深度 0 时两眼对齐；样式与平面一致 |
| C-16 | 字幕样式 | P0 | M1 | 字号/字体（默认 `sans-serif`）/主色/描边色/描边宽/垂直边距/粗体，来自预设 subtitle 段 + Job 级覆盖 + 自定义样式预设 | 改字号/颜色输出对应变化；重启后 Job 覆盖保持；自定义样式可选用 |
| C-17 | 软字幕封装（mux） | P1 | M1 | 模式 `mux`：文本字幕转码为 `mov_text`(mp4) / `ass` 或 `srt`(mkv) 封装；PGS 等图形字幕检测后告警；`default_mode` 取预设 | mux 模式 `ffprobe` 显示字幕流；mp4 用 mov_text；图形字幕明确警告且不崩 |
| C-18 | 图片字幕检测告警 | P1 | M1 | ffprobe 字幕轨 `codec_name∈{hdmv_pgs_subtitle,dvd_subtitle,dvb_subtitle,xsub}` 标 `is_image`，UI 提示「图片字幕不支持烧录/播放」，仍可留轨或忽略 | 含 PGS 的样例 UI 显示警告；继续转换不因该轨失败 |
| C-19 | 进度解析/ETA/日志 | P0 | M1 | 解析 `-progress pipe:1` 的 `out_time_ms/out_time_us/total_size/progress`；按总时长算百分比/ETA；节流更新 UI（≥100ms）；日志环形缓冲 | 转换中进度单调递增到 100%；完成触发 Done；日志可查看 |
| C-20 | 取消与进程清理 | P0 | M1 | 每任务取消旗+看门狗（100ms 轮询直接 `destroy`/`kill` 子进程组）；EOF 前已发 kill 作用于未回收 pid，无复用误杀；app 退出/服务销毁杀全部子进程；取消错误为类型化 `Cancelled` | 挂死 ffmpeg（无输出）100ms 看门狗内被杀；取消后无 ffmpeg 残留（`ps` 归因测试）；取消不是失败 |
| C-21 | 试转（快捷 Test 10s / 测试页选段） | P1 | M1 | 详情页快捷按钮为 **Test 10s**（`start_job(id, Some(10))`，队列内 demo 任务，复用 worker/状态机）：默认起点 = **61% 片长**并钳制 `[0, duration-10-1]`（用户需求：片头黑屏/OP 不代表正片，可改为 0/测试页自选）；输出到隔离 `demo/` 空间固定名**覆盖**（不 dedupe、不产 `_1`）；`-ss` + `-t 10`，字幕按 `seek_secs` 平移；测试页另有 3/5/10/30/自定义（默认 10s，起点 0/当前播放位） | 试转产物时长为 10s（测试页按所选时长）；重复试转同一路径覆盖不产生 `_1` 副本；Mark DEMO、不进正式输出库；字幕对齐 |
| C-22 | 3D 格式转换预设 | P0 | M1 | `3d-convert`：保持分辨率/fps，`libx264` CRF15 preset slow High，音频 copy，MKV，注入对应 `stereo_mode` 元数据 | 立体→立体转换后 MKV 元数据正确、音频无损直通、分辨率不变 |
| C-23 | 老 3DS 预设（MPEG-4） | P0 | M1 | `o3ds-sbs`/`o3ds-2d`：400×240、`mpeg4` CRF5(qscale)、24fps、vorbis、MKV | 输出码流 ffprobe 报 mpeg4；尺寸 400×240；老 3DS 播放器可播（真机清单） |
| C-24 | 失败分类与错误信息 | P1 | M1 | 用户可读错误分类（不支持的源/空间不足/子进程退出码/路径无效）；保留日志原文供诊断；i18n 三语 | 空间不足/损坏源/取消三类信息正确显示；错误后队列继续可用 |
| C-25 | 字幕时间轴 seek 平移 | P0 | M1/M2 | `-ss` 输入 seek 后输出时间戳归零——ASS 生成把所有事件前移并把 `seek_secs` 前事件丢弃/跨界截断（桌面实证坑） | 在 00:30 起试转 10s，字幕在对应时刻出现而非永不出现/错位 |

### D. 预览与测试转换

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| D-01 | 测试转换页 | P0 | M2 | 新屏幕（对应桌面 `test_dialog.rs`）：标题显示片名/时长/当前参数摘要；三态（空闲/转换中/完成） | 从详情页进入可用；返回不丢队列状态 |
| D-02 | 原片播放预览 | P0 | M2 | Media3 ExoPlayer + `PlayerView`/Compose；支持播放/暂停/±5s/拖动；选择音轨跟随 Job 所选（优选）；无音轨静默；在线源经 loopback bridge 播放（视频+音频 MergingMediaSource） | 原片可播放并出声；切换音轨预优化（若容器支持）；在线原片可预览（2026-12-27 实测 B 站） |
| D-03 | 成品播放预览 | P0 | M2 | 测试输出文件（暂存）用 ExoPlayer 播放；完成后自动可播 | 完成即能播放成品音画；无黑屏挂起 |
| D-04 | 区间与时长选择 | P0 | M2 | 起点滑块；时长快捷 3/5/10/30s + 自定义秒数；默认取合理点；起点与原片 ExoPlayer 位置双向同步（拖动进度条/播放/±5s/起点滑块） | 各时长生成正确时长产物；自定义秒数生效（上下限保护）；原片跳到中间后测试转换从该位置出片 |
| D-05 | 布局（仅上下） | P1 | M2 | 固定上下（原片上/成品下），移除左右布局与切换按钮（用户裁决，2026-12-27 二次迭代） | 测试转换页始终上下显示 |
| D-06 | 取消/重新测试 | P0 | M2 | 取消结束本次试转并清理临时；重测读取最新参数 | 取消即时停止 ffmpeg；改参数后重测使用新值 |
| D-07 | 另存/分享测试片 | P0 | M2 | 「另存/分享」把临时产物发布到 MediaStore 或 FileProvider 分享 | 分享后文件在其他 App 可播 |
| D-08 | 在线源测试预览 | P1 | M4 | 在线 job：解析后经桥取流供测试转换与预览；远程 ffprobe 写 probeJson；原片经 loopback bridge 用 ExoPlayer 预览；测试转换/Test 10s 经 loopback Range 流式只取所需片段（v1.0.0.3，不整段下载） | 在线 job 原片可预览、详情探测信息展示、测试转换数秒完成并预览成品 |
| D-09 | 测试产物临时性与清理 | P0 | M2 | 固定临时目录 `cache/test/`；关闭页面/下次覆盖；随缓存自动清；不进正式输出库 | 测试产物不出现在 MediaStore；重开页面旧文件被覆盖 |

### E. 局域网串流

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| E-01 | 内嵌 HTTP 服务器 | P0 | M3 | Ktor Server（CIO）嵌入应用进程；启动/停止由 UI 开关与前台服务协调；服务器状态 StateFlow（地址/端口/连接数/运行中） | 开启后局域网设备可访问 `/`；停止即不可访问；应用内可见运行状态 |
| E-02 | 端口与冲突重试 | P0 | M3 | 默认 8741；被占用依次尝试 `base..base+9`（共 10 个端口，至多 9 次 +1 重试）；最终端口回显与 QR 同步 | 占用 8741 时自动用 8742 并显示实际端口；10 个全占给三语错误 |
| E-03 | 本机地址探测 | P0 | M3 | 列举非回环 IPv4（WiFi + 热点接口，**排除 VPN/虚拟接口 `tun*`/`ppp*`/`wg*`/`utun*`/`ipsec*`**——不能靠私网段判断）；**v1.0.0.7：同时连 WiFi 并开个人热点时热点接口（wlan1+/swlan/softap/ap）私网地址优先于 wlan0**，其余地址仍可切换；**v1.0.0.8：界面把 Hotspot IP 与 WiFi IP 分开显示（另有 Other IP 分组，无地址组显示未检测到）**；串流页每秒刷新地址；无网络提示（不显示 `127.0.0.1`/`0.0.0.0`）；标准 VPN 下 3DS 访问本地端口通常不受影响（见 09 §10.1） | WiFi 下显示正确局域网地址；热点下主地址/QR 为热点网段地址（非 tun、非不可达 WiFi LAN）；VPN 开启时 QR 不含 VPN IP；无网络给明确引导 |
| E-04 | QR 码 | P0 | M3 | ZXing 生成 `http://<ip>:<port>/`（ECC M，**v1.2.5.5 起静区 0 模块、图片贴边无白边**）；缓存位图随地址变化重建；**v1.0.0.12：只显示一个全屏宽度自适应 QR（默认热点 IP，其次 WiFi/其他；上方地址 chips 点选切换单一 QR），下方标注类型·接口名+二维码内容 URL+切换提示**；串流页每秒刷新地址/QR，开热点后自动切到热点 IP；两步引导：先让 3DS 连手机个人热点 → 再扫 URL QR/输地址；**v1.2.5.2：首页操作行三按钮同排（粘贴 / 添加视频 / 宽版串流）——点击串流启动服务器并在按钮行下方内联显示紧凑 QR+两步说明，再次点击停止服务（面板不放进 LazyColumn 头部以免被滚动锚定隐藏）；v1.2.5.3：QR 去额外白框；「1. 连接同一网络」右侧小按钮「启动手机热点」复用串流页同一 HotspotGuidance 跳转；v1.2.5.4：首页 QR 面板的 `类型 · 接口名` 改方形按钮，点击按串流页同款候选顺序循环切到下一个地址并刷新 URL/QR；v1.2.5.5：首页 QR 放大到 160dp，二维码位图 MARGIN=0 贴边展示，`类型 · 接口名` 改 30dp 高单行长方形按钮；v1.2.5.6：首页 QR 卡片回到 LazyColumn 列表项，开始串流时 scrollToItem(0) 保证可见；v1.2.5.7：Home 顶栏（默认输出下拉）与按钮行随列表滚动消失，QR 卡片改 stickyHeader 吸顶，视频卡片在下方滚动** | 3DS 扫码打开正确页面（热点场景不再扫到不可达 WiFi LAN IP）；地址变化后 QR 更新；在 VPN/热点开启后 QR 使用物理热点/WiFi 地址；首页快捷启停与 QR 显示/隐藏正确 |
| E-05 | UA 嗅探与设备路由 | P0 | M3 | `DeviceKind{N3ds,Vita,Psp,Pc}` 匹配规则同桌面（tilefinch→Psp；playstation vita→Vita；nintendo 3ds→N3ds；否则 Pc）；支持手动 `/3ds /vita /psp` 逃生门 | 各 UA 请求 `/` 得到对应形态页面；未知 UA 得 PC 全功能页 |
| E-06 | 设备索引页/播放页（SSR HTML） | P0 | M3 | 移植 `pages.rs`：纯 HTML+最简 CSS；3DS 页 viewport 320×240、`<video style="width:100%">` + 普通流内按钮（**不做宽溢出/高度优先/固定浮层**：桌面 `43e0eda` 实证 800px 溢出被硬裁切、PLAY 消失已回退）；文案以英文为主、允许桌面同款英日双语提示条/错误条，禁简体中文 UI 与 dingbat/符号；Vita `onclick="this.play()"`；PSP 极简流式布局；文件名 URL 编码正确（CJK）；首页在线区在片库列表之后（PSP 不渲染）；播放页含 jumpbar/返回/字幕轨提示；**v1.0.0.7：转换完成删 inbox 的本地条目仍以已发布输出副本投影/播放（3DS 回退输出强制重编码注 SEI）；`/online/enqueue` 303 附 meta-refresh/链接兜底** | 在 New 3DS/Vita/PSP 实机浏览器可打开并点播；CJK 文件名链接正确；转换后的本地片仍出现在串流列表且可播；页面无豆腐块 UI 文案（字幕轨语言名风险见说明） |
| E-07 | HLS 实时转码 | P0 | M3 | `/live/{id}/{dev}/index.m3u8`、`/live/{id}/{dev}/{seg}`；Ktor 路由与桌面 `http.rs` 对齐（全表见 06 §2）；ffmpeg 产出 HLS event playlist 于会话目录 | 浏览器起播 <数秒；播放流畅；暂停无错 |
| E-08 | 设备转码档 | P0 | M3 | 移植 `DeviceProfile`：N3ds 800×240/max `main` L3.2/veryfast/crf19/aac128/x264 `ref=3`/cap stereo24 flat30/`max_mb_rate=18000`；Vita 960×544 High L3.1 crf22/aac128/`max_mb_rate=61200`；PSP 480×272 Baseline L2.1 crf23/aac 96k/x264 `ref=3:bframes=0`/`max_mb_rate=15300`；Pc 1280×720 High L4.0 crf21/不设防 | 各设备 args 断言通过；真机可播；3DS 3D 输出 SEI/SAR 与转换一致 |
| E-09 | 观看门控与冻结/恢复 | P0 | M3 | 后台优先级巡检（桌面 3s 节拍；活跃窗 `last_touch` 90s）→ 无观看超过 90s 的未完成会话对 ffmpeg `SIGSTOP`（`Os.kill`）；新分片/playlist/jumpbar 请求 touch → `SIGCONT`（经唤醒准入闸）；挂起永不自动恢复；退出/停止服务杀全部；心跳文件 30s 刷新 | 停止观看 ~90s 后进程进入 T 态（状态可测）零 CPU；再请片即恢复；停止服务无残留 |
| E-10 | seek 驱动重启 | P0 | M3 | 请求序号跳变 → 杀当前 ffmpeg 并自新位置 `-ss` 重启；`-copyts` 保持时间轴（不重置 PTS）；新世代入 `last_req` | 片中途拖到 60% 位置：1–3s 内新分片可播；时间轴连续 |
| E-11 | 位置保留重建 | P1 | M3 | 输入/输出 3D 格式或 Mono2D 切换 → 键失配弃旧会话前捕获位置并建立新会话，播种策略（洞/前沿/续转）；在途分片等待每圈重解析 `dir_of`，子进程按序号回缩 K=seq-2 缓冲 | 播放中改格式：不从头开始、不回退进度；在途请求不 404/不死等；快速双翻折无损 |
| E-12 | 直发/remux 门控 | P0 | M3 | `direct_play_ok`：H.264 + `yuv420p/yuvj420p` + 尺寸≤设备上限 + 容器 mp4/mov + 音频 aac/mp3 + 宏块率≤上限；`remux_ok`：H.264+8bit+尺寸+宏块率（容器无关）；其余走转码；fps 未知保守放行/空值保守拒按桌面规则 | hi10p 源不被直发；60fps 超宏块率源被转码；合规模拟源走直发/remux 路径（状态徽标可见） |
| E-13 | 并发上限 4 与唤醒同闸 | P0 | M3 | 活动生产者（转码+remux）≤4；`pending_producers` 预订与检查在会话锁内原子；满员拒绝新建、touch 拒醒；唤醒同样过闸；拒绝文案纯 ASCII | 5 路并发只见 4 路 ffmpeg 运行、第 5 路得到 ASCII 拒绝提示；释放后重试成功；无超发竞态（压力测试） |
| E-14 | 冻结上限 8（remux 豁免） | P1 | M3 | 冻结会话超 8 个：最老冻转 kill-suspend（丢弃进程保分片/progress，wake 时 respawn 续转）；remux 会话不冻结、不参与该上限（对齐桌面两平台裁决） | 冻结 10 路时最老 2 路变 kill-suspend、其余保留；remux 不被冻/杀 |
| E-15 | 分片原子写 | P0 | M3 | `-hls_flags independent_segments+temp_file`、`-hls_time`/`-hls_list_size 0`/`-hls_playlist_type event`；`-hls_segment_filename` 紧邻其值；客户端等待循环以存在性即就绪（不测 `.tmp`） | 等待循环从不返回截断 TS；分片 188 字节对齐且尺寸完成后稳定；`-hls_segment_filename` 相邻 |
| E-16 | 时间轴与占位回填 | P0 | M3 | 清单 `MEDIA-SEQUENCE`=首条目序号；全时间轴占位（中洞+尾部）；占位请求触发 seek_respawn 回填并替换真实 EXTINF；merged 血洞不漂移 | 中部跳转后 m3u8 条目数仍覆盖全时长；拖动到未转区 1–3s 后对齐；序号不漂移 |
| E-17 | 缓存键与版本 | P0 | M3 | 缓存键维度：源内容身份（URI+大小+mtime 或缓存路径）+设备+Input3DFormat 判别式+输出3D/Mono2D+布局+版本串（桌面当前 `v9`）；任何影响输出的参数变更必须 bump；缓存位于应用外部私有缓存/文件目录并由清扫管理 | 改变格式/设备得到独立目录；同参数二次播放命中缓存（零 ffmpeg 启动）；版本 bump 使旧缓存失效 |
| E-18 | 浏览器字幕轨与轮询 | P0 | M3 | `/sub/{id}` 输出 VTT（文本字幕 UTF-8 转码；语言标签从文件名解析 `chs/cht/eng` 等）；播放页 `<track>` 注入；无轨时 `subwatch` 轮询 `/substatus/{id}` 提示重载（3DS 不可动态加轨）；缺字幕时给出提示 | 播放页字幕可选且中文/英文标签正确；GBK 转 VTT 正确；字幕后到会提示重载 |
| E-19 | 3DS 自动 3D 播放 | P0 | M3 | 立体会话 x264 注入 `frame-packing=3`（SEI）；输出恒 SBS 规范；Ou 家族先 `stereo3d=abl/abr:sbsl` 再 scale；`setsar=1/2`；Mono2D 不注入 | 真机 New 3DS 打开 SBS 片源自动切 3D；OU 源无横向腰斩；Mono2D 为平面 |
| E-20 | Mono2D 串流与播放中修改输入 3D | P1 | M3 | 串流 vf 按 `item.input3d/output3d` 投影分支；Mono2D 输出平面化；用户详情页修改后下次请求失配重建（E-11） | PSP/Vita 播 3D 源得到正确平面单眼；修改后自动重建 |
| E-21 | 在线条目串流 | P0 | M4 | 串流链对 Remote Job：解析（TTL 1h 缓存/新鲜解析）→注册窗口化桥→本机 URL 进 HLS 会话（详见 07） | 在线 job 在掌机浏览器可播放、可 seek；临时数据蒸发；详情页改输入 3D 触发失配重建 |
| E-22 | Now Playing 与连接统计 | P1 | M3 | 串流页展示活动中播放列表（id/设备/进度）、连接数、服务器状态；仅服务器运行时渲染播放态徽标（桌面串流条语义） | 掌机播放时手机上可见对应条目；停止后消失 |
| E-23 | 诊断页与日志 | P1 | M3 | `/diag` 自检页（构造测试请求：3DS 视口/码流/解码探针）+ `/diag/log` 信标回写；应用内日志查看/分享 | 打开 `/diag` 可运行并回传日志；`viddim` 信标落日志（3DS 实测通道） |
| E-24 | 残留/孤儿清扫 | P0 | M3 | 启动清扫自有暂存与过期会话；孤儿 ffmpeg（同应用命令行标记）按 ppid==1 与 `retrovid-hls` 命令行双条件 SIGTERM 收割；互不误伤同机并存/存活实例 | 强杀应用后重启：孤儿 ffmpeg 被收、挂载/临时目录清理；存活会话不被误杀；测试按命令行唯一标记归因 |
| E-25 | 前台服务保活 | P0 | M3 | `specialUse` FGS（无系统超时）+ 常驻通知（地址/停止按钮）+ Partial WakeLock + WifiLock；用户前台动作开启；**`START_NOT_STICKY`**；退出 App（Activity finish/任务划掉）停止服务、释放锁、取消通知、清 `lan_server`；重新进入不自动恢复（v1.0.0.18） | 熄屏/后台串流仍可播；通知停止按钮即停服务并释放锁；退出 App 后端口/服务/通知无残留且重进为已停止；停止后无锁残留 |
| E-26 | 文件直链/Range/HEAD | P0 | M3 | 静态分片、VTT、直发/remux 文件正确支持 GET/HEAD/Range(单区间)/If-Range/Content-Type（m3u8/ts/mp4/mkv）；`no-cache`；路径穿越校验 | Range 请求返回 206 与正确字节；HEAD 无 body；越界/穿越请求被拒 |
| E-27 | 3DS 视口信标与详情 | P2 | M3 | 移植 `/diag/log` 结构化落盘（`[3DS-DIAG] viddim`）；串流页诊断计数（桌面 diag_block 等价） | 真机日志可看到 iw/sw/bsw 字段；诊断开关状态正确 |
| E-28 | 热点引导（仅系统个人热点） | P1 | M3 | **2026-12-27（v1.0.0.6 用户裁决）移除应用内本地热点（LOHS）与手工 SSID/密码输入**；串流页仅保留两步引导：① 提示打开手机个人热点并连接掌机 + 按钮「打开系统个人热点设置」（优先 `com.android.settings.WIFI_TETHER_SETTINGS` 直达 Wi-Fi 热点页 → `android.settings.TETHER_SETTINGS` → `Settings.ACTION_WIRELESS_SETTINGS` → `ACTION_WIFI_SETTINGS`，`NEW_TASK|CLEAR_TOP` 防止旧 Settings 任务停留在其他页面）；② 扫码/输入地址；保留 VPN 警告与地址接口选择；不申请 `NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE` | 点击按钮直达系统个人热点（Wi-Fi hotspot）页面；无本地热点开关/凭证/手工输入框；无定位/邻近 Wi-Fi 权限；VPN 警告可见 |

### F. 在线中继（YouTube / Bilibili）

> 现役桌面架构以 `docs/URL_RELAY.md` §13（2026-12-24 合并后）为准：**在线条目就是队列条目（书签）**，播放/转换时重新解析；所有远程输入统一经本机 loopback 桥；串流/转换临时数据蒸发。

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| F-01 | URL 粘贴入队 | P0 | M4 | Android 首页「粘贴链接」按钮（位于「添加视频」左侧；v1.2.5.8 文案 粘贴链接/Paste link/リンクを貼り付け）→ 弹窗含输入框（右端一键清空）/粘贴/取消/添加（粘贴左下角与取消/添加同行）；打开时输入框为空、关闭再开不回填；粘贴仅接受剪贴板中含 YouTube/Bilibili 视频链接（短链/b23.tv 自动提取归一）；提交后解析元数据并入队（与本地文件同队列） | 粘贴有效链接入队显示标题/时长/UP 主；非平台视频文本不填入；重开弹层为空；无效域名明确报「仅支持 YouTube/Bilibili」 |
| F-02 | 站点白名单 | P0 | M4 | 严格 host 匹配：`youtube.com/youtu.be/m.youtube.com`（及确切子域白名单）、`bilibili.com/b23.tv`（含 `www/m` 形态）；不匹配一律拒 | 仿冒域名（`youtube.com.evil`/`bilibili.com.cn.evil`）全部拒绝；大小写/端口处理安全 |
| F-03 | 元数据解析 | P0 | M4 | 解析器返回 site/title/duration/uploader/vid/pageUrl；不存直链；失败人话分类（视频不存在/地区或年龄限制/网络失败） | 三站点样例解析成功；错误分类符合样例；无直链落库 |
| F-04 | 去重与书签持久化 | P0 | M4 | 同 URL 去重即选中既有条目；书签字段持久化（含用户改过的 preset/input3d/output3d）；启动恢复 | 重复粘贴不新增；重启后书签与参数完整恢复 |
| F-05 | 机上首页与站点页 | P0 | M4 | 串流首页在线区（自制字符卡 Y/B，不用官方 logo）；`/online/{site}` 站内页：搜索框+快捷词+已推送列表；纯 `<a>` 导航 SSR | 3DS 浏览器首页看到两个站点卡；点进出现搜索框与书签列表 |
| F-06 | 机上搜索 | P0 | M4 | `/online/{site}/search?q=` 服务端执行解析器搜索（YouTube `ytsearch` / B 站搜索）；结果列表显示标题/时长/UP 主；点击 `/online/enqueue/{oid}` 入队并跳到 `/player/{id}`（幂等） | 搜索关键词返回可点结果；点击入队成功且播放页起播；重复点击不增条目 |
| F-07 | 快捷搜索词 | P1 | M4 | 设置页分站维护词表（每行一词）；站点页显示为可点链接（GET 搜索）；持久化 | 添加快捷词后刷新站点页出现并可点出结果；两站词表独立 |
| F-08 | 已推送/书签列表管理 | P1 | M4 | 站点页「推送的片子」列出书签；移除/取消书签同步队列（桌面 unpin 语义）；设置/队列页可管理 | 移除后站点页不再显示且队列条目移除；已入库条目行为可预期 |
| F-09 | 相关推荐（B 站） | P1 | M4 | 移植路由 `/online/related/{oid}`：`oid` 为 `OnlineState` 临时结果图 id（`/online/{site}/search` 注册的在线条目，**不是队列 job id**）；仅 B 站 API 直连（`archive/related`，最多 12 条），YouTube/未知 id 404；桌面页面当前无入口链接；Android 保持同路由/同 404 语义，不新增自造 UI 入口（如要加入播放页需产品裁决） | 直接访问 B 站结果 id 返回推荐并可点击入队（303 `/player/{id}`）；YouTube/未知 id 返回 404；重复点击不产垃圾；无 vid 旧书签与路由无关不报错 |
| F-10 | 多 P/播放列表展开 | P1 | M4 | 解析器 `expand_multi` 展开多 P/列表为多个条目（上限保护）；单视频保持单条 | 多 P 链接按预期间隔展开；普通单视频不多产条目 |
| F-11 | 统一窗口化桥 | P0 | M4 | 两站全部远程输入经 `http://127.0.0.1:<port>/relay/up/<key>`；OkHttp 负责 HTTPS/代理/重定向；ffmpeg 只读本机明文 | 抓包/单测证明 ffmpeg 只访问 127.0.0.1；两站播放与转换均经桥 |
| F-12 | 窗口化取流与重试 | P0 | M4 | 移植 `relaybridge::fetch_window`/`stream_windows`：ffmpeg 任意 Range（含无 Range）→ 改写为 1MB 闭合窗序列→按偏移拼回；头 CRLF 清洗并剔除客户端 Range/Accept-Encoding；排除 HLS/m3u8 格式；选择 ≤480p AVC 优先；上游 403/401/410 时桥返回错误（桌面不自动重解析；Android 可选增强见 F-20） | 跨多窗字节级吻合（mock 上游 2.5MB 校验）；上游 403 正确截断/报错；客户端带 Range 重连只发 1MB 窗；选中格式非 m3u8 |
| F-13 | 代理三态（分站；设置页 Proxy 面板） | P0 | M4 | 每站 `auto`（跟随系统代理，无则直连）/`direct`（强制无代理）/`url`（显式代理，桌面接受 `http://`/`https://`/`socks*` 前缀）；OkHttp `Proxy`/`ProxySelector` 精确实现空值语义（不能把 direct 当 auto）；B 站默认直连，YouTube 默认自动；**Android 入口在设置页 Online video → Proxy 按钮弹出分站面板**（首页 URL 行已移除；Save/Cancel 校验）；切换站点代理时清该站解析缓存（`resolve_cache`/`remote_rv`/online entries）并同步服务器 | 模拟系统代理/env 场景：direct 必直连、auto 跟随、url 走指定代理；切换某站代理另一站不变、对应缓存失效且下一次解析走新出口；三态矩阵测试通过 |
| F-14 | 平台字幕抓取 | P1 | M4 | 详情页「平台字幕」→ 解析器带字幕参数（`--write-subs --write-auto-subs --convert-subs srt`）导出字幕（语言优先 zh-Hans/zh-Hant/zh/en/ja）→ 缓存 `websubs/` → 自动设为外挂字幕源 | 有字幕的 YouTube 样例抓到 srt 并烧录/封装/VTT 可用；无字幕源给出提示不报错 |
| F-15 | 错误分类与人话化 | P0 | M4 | 类型化错误 + 三语字符串：视频不存在 / 地区或年龄限制 / 网络失败（含代理不可用）；保留原文日志 | 每种错误注入测试显示对应文案（三语）；不向用户抛堆栈 |
| F-16 | 在线视频转换（临时下载→转码→蒸发） | P0 | M4 | 转换流程：解析新鲜签名→经桥顺序下载临时文件（进度权重 0–30%）→本地文件走既有转换链（30–100%，分离音频轨双输入）→成功后删除临时文件；失败也删 | 在线 job 转换产物流派正确；进度从 0→30→100 单调；完成后缓存无残留临时视频 |
| F-17 | 蒸发 TTL 与会话清理 | P0 | M4 | 串流临时会话目录/下载文件为会话级，观看结束/超时即删；TTL 分钟级；启动清扫+退出清扫双兜底；**禁止调大 TTL**（代码注释标注合规红线） | 关闭页面/停止服务后临时数据被清；杀进程重启后残留被清；TTL 断言 |
| F-18 | 在线条目参数可改并持久化 | P0 | M4 | 在线条目可改预设/输入 3D/输出 3D/字幕/音轨，投影到串流布局并在重解析后仍生效（桌面 `remote_projection_carries_layout` 等价） | 改输入格式后串流布局变化（E-11 重建）；重启后参数保留 |
| F-19 | 远程请求头与 HTTPS 细节 | P0 | M4 | B 站反爬三件套：完整浏览器 UA、`Referer: https://www.bilibili.com`、`Range: bytes=0-` 补足；请求头由解析器结果原样携带；全部 TLS 由系统信任库/OkHttp 校验 | 本地 mock CDN 断言 UA/Referer/Range 存在且正确；mock 无 Range 请求按桌面规则补头 |
| F-20 | 网络切换与重新解析 | P1 | M4 | 解析缓存按 pageUrl 为键、会话内 TTL 1h（桌面 `http.rs` 3600s；直连签名自然寿命约 6h，IP 绑定）；过期/网络变化重解析；Android 可选在串流上游 401/403/410 时清该条目缓存并在下次请求重解析一次（标注为增强，不冒充桌面现役）；无网络给引导 | 断网→恢复后重新请求能自愈；TTL 过期/403 选项生效；飞行模式给出网络错误文案 |
| F-21 | 解析器接口与实现固定 | P0 | M4 | `RemoteResolver` 接口（resolve/search/related/expand/subtitles）；实现固定随应用发布，无运行时自更新通道；版本号显示在设置/诊断 | 接口替换不影响上层（mock 实现通过全部 F 测试）；解析器版本可查 |

### G. 更新与发布

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| G-01 | 更新检查（每日自动+手动） | P1 | M5 | 每日至多一次（成败都计 UTC 日）；启动自动 + 设置页手动；任何失败按「无更新」静默处理；端点 `https://api-site.zhuikan.com/retrovid/android/v1/check`（Android 专用，BuildConfig 可覆盖）；上报 `pkg=retrovid&version&os=android&arch=arm64&lang&iid&d&t`（`rv1` 签名同时用于安装统计） | 每日最多一次请求；失败不打扰；手动检查有结果/失败反馈通道；上报被 Android 端点验签并计入安装统计 |
| G-02 | rv1 签名协议 | P1 | M5 | `t=rv1.<hex16>`，`canon=rv1\|iid\|day\|pkg\|version\|os\|arch`，HMAC-SHA256 key 与桌面/Python 一致（KAT 跨语言测试） | 桌面 `sig_known_answer_cross_language` 向量在 Kotlin 实现上逐字节复现；服务端验签通过 |
| G-03 | 三语升级公告弹窗 | P1 | M5 | 解析 `notes_i18n{en,zh,ja}` + legacy `notes` 回退；markdown→纯文本规范化与桌面 `extract_announcement.py::md_to_plain` 同规则（粗体/链接→text (url)/反引号/标题/引用/HTML 注释剥离）；按 UI 语言选段 | 桌面提取器夹具在 Kotlin 实现全部通过；弹窗显示对应语言纯文本；空公告不显示区块 |
| G-04 | 跳过此版本 | P1 | M5 | `update_skip_version` 持久化；跳过期间不弹窗；新版本自然解锁；手动检查可绕过 | 跳过 vX 后不再自动提示；出现 vY 再提示 |
| G-05 | APK 自更新安装 | P1 | M5 | 下载 APK（OkHttp，流式写 + 进度 + 可取消 + 断点续传可选）→校验 `assets` 中 APK 的 sha256→交给 `PackageInstaller` 会话（首选）或 `ACTION_VIEW`+FileProvider；校验失败/取消删临时；需要 `REQUEST_INSTALL_PACKAGES` 并在缺失时引导系统设置页；版本校验（不可降级） | 真机完整流程：发现新版→下载→校验→系统安装确认→安装后版本更新；sha 不符拒绝；取消清理 |
| G-06 | 失败回退与手动下载 | P1 | M5 | 任何失败给出三语原因 + 「浏览器打开 Release 页」按钮；失败后状态可重试 | 断网/校验失败/无安装权限均有明确出口 |
| G-07 | 服务端 Android 专用发布通道 | P1 | M4/M5 | zhuikan-api 新增 `/retrovid/android/v1/check`、`/retrovid/android/v1/publish`、`/retrovid/android/v1/stats`，独立 KV `retrovid.android.latest` 与独立 `retrovid_android_checks` 统计表；`release.yml` 发布后 `scripts/publish_update_api.sh` POST 版本/三语公告/APK sha256（与桌面端同为发版 CI 主动推送，无定时抓取）；Android URL 必须指向 `terry2010/retrovid-android` 且 tag 匹配版本 | 本地/线上 mock 全流程通过；发布 Android 测试版本后客户端能发现→下载 sideload APK→sha256 校验→安装；桌面端版本流/统计不受影响 |
| G-08 | 版本/许可/来源信息 | P1 | M5 | 设置「关于」：版本号/构建号/解析器版本/ffmpeg 版本；Apache-2.0 说明；GPL/LGPL 组件 NOTICE 与源码获取链接；版本规则：每次编译交付 APK `versionName` 加 `0.0.0.1`（当前 1.0.0.14，下次 1.0.0.15…），`versionCode` 同步 +1 | 页面信息与应用真实构建一致；链接可打开 |
| G-09 | Play 商店渠道变体（可选） | P2 | M5 | 若上架 Play：`play` flavor 移除内置 APK 更新与 `REQUEST_INSTALL_PACKAGES`，改由商店更新；保留公告弹窗 | `playRelease` 清单无安装权限、无自更新入口；侧载版不受影响 |

### H. 设置与系统

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| H-01 | 语言（自动/英/中/日） | P0 | M5 | `resources` 三套 + 应用内覆盖（Android 13+ 每应用语言 API，低版本自管 Configuration）；auto=系统语言，未知回退 en；所有 UI 键三语齐备 | 三语切换即时生效；缺译检查测试通过（CI 门禁） |
| H-02 | 主题（深/浅/跟随系统） | P1 | M5 | Material3 动态配色可配，默认品牌色；`dark/light/system` 持久化 | 切换立即生效并持久化；浅色对比度达标 |
| H-03 | 默认输出 | P0 | M1 | 同 B-05（顶栏右上角选择器切换即持久化，新任务默认取它） | 切换后新入队任务使用新默认；重启保持 |
| H-04 | 输出位置信息/自定义（SAF 树） | P0/P2 | M1/M5 | v1 固定发布到 MediaStore `Movies/RetroVid`（在设置页展示路径 + 说明）；P2 可选 SAF 自定义树（每任务写 DocumentFile） | 公共目录产物可见；设置展示与实际一致 |
| H-05 | 局域网端口 | P0 | M3 | 默认 8741，范围 1024–65535 校验；运行中修改提示重启服务器生效 | 改端口保存后下次开启使用新端口 |
| H-06 | 代理设置（分站） | P0 | M4 | YouTube/Bilibili 各自三态（自动/直连/自定义 URL）；**Android 主 UI=设置页 Online video → Proxy 按钮弹出分站面板**（Save 持久化；自定义 URL 文本输入）；首页不常驻 URL 输入框/Proxy 按钮；URL 校验 `http://host[:port]`（Android 按桌面 `proxysense` 兼容 `https`/`socks` 前缀，非法值 UI 拒绝保存） | 设置变化立即被桥/解析器读取且只失效该站解析缓存；非法 URL 拒绝 |
| H-07 | 快捷词设置 | P1 | M4 | 分站词表编辑（增删改排序；每行一词/条） | 与 F-07 联动生效 |
| H-08 | 退出/清理语义 | P0 | M1/M3 | 用户「退出应用」动作：停止服务器、杀转换子进程、删临时、保留队列与设置；不搞后台常驻隐式服务（FGS 明示） | 退出后无 ffmpeg/服务残留；重启数据仍在 |
| H-09 | 日志、崩溃记录与分享 | P1 | M5 | 环形日志（UI 查看 + 分享文本文件）；崩溃处理器写 `filesDir/logs/crash-<ts>.log`；不自动上传 | 手动触发崩溃记录生成并可分享；日志含版本/设备/操作线索 |
| H-10 | 队列恢复（进程重启） | P0 | M1 | 同 A-11；设置/书签独立恢复 | 强停后重启恢复一致 |
| H-11 | 隐私与安装 ID | P2 | M5 | `iid` 由 Android ID 经固定盐 SHA-256 单向派生的稳定 UUID，仅更新检查上报；不上传原始 ANDROID_ID，不采集 IMEI/序列号；设备不可用时回退旧值/随机 | 同设备卸载重装 iid 不变；不同设备/不同 ANDROID_ID 不同；断网无上报 |

### I. Android 平台专项

| ID | 功能 | 优先 | 里程碑 | Android 落地要点 | 验收标准 |
|---|---|---|---|---|---|
| I-01 | 通知权限（API 33+） | P0 | M1 | 首次启动或首次启动长任务前请求 `POST_NOTIFICATIONS`；拒绝后前台服务仍须运行（通知不显示）并给出应用内提示与重试入口 | 允许/拒绝两路径都无崩溃；长任务在拒绝时仍能完成（FGS 可用） |
| I-02 | 转换前台服务 | P0 | M1 | `mediaProcessing`（API 35+）/ API 29–34 `dataSync` / 26–28 无类型；`startForeground` 5s 内；进度通知（任务名/百分比/取消按钮）；完成/失败更新通知 | 息屏/切后台转换持续；通知进度实时且取消可用；任务完成服务自停 |
| I-03 | 串流前台服务 | P0 | M3 | `specialUse` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` 说明（无系统超时）；常驻通知（地址/停止/复制）；启动时 `startForeground`；仅前台用户动作首次开启；系统 sticky 重启可重新进入前台服务（异常则通知降级）；服务重绑 UI | 息屏串流可用；通知停止后立即停机释放端口；系统杀进程后 sticky 重启成功（或降级不崩）；系统设置可见应用正在运行 |
| I-04 | 下载/解析/自更新前台服务 | P1 | M4/M5 | 在线转换/更新下载复用转换 FGS 或独立 `dataSync` 短时服务；结束即停 | 后台下载不中断（未划掉任务）；完成服务自停 |
| I-05 | WakeLock/WifiLock/省电引导 | P0 | M3 | 仅运行期持 `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_LOW_LATENCY`（可用 API 检查），stop 释放；设置页提供 OEM 省电白名单设置入口说明（不强行要 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`） | 熄屏 15 分钟串流不断流；停止服务后锁全部释放（可测） |
| I-06 | 存储策略（SAF 入/MediaStore 出） | P0 | M1 | 输入：SAF URI→流式复制到 `filesDir/inbox/<jobId>/`（先查剩余空间）；输出：`cacheDir`/外部暂存 `.part` → MediaStore `Movies/RetroVid/<subdir>/<stem>.<ext>` 写入 → 删暂存；清理策略见 04 §4/09 §4 | 真机全流程（Android 11/13/15）不请求越权；输出在系统文件管理器可见；取消/失败无孤儿与零字节条目 |
| I-07 | 分享/打开（双向） | P0 | M1 | 接收：`ACTION_SEND*`/`ACTION_VIEW`；发送：`FileProvider` + MediaStore URI + `FLAG_GRANT_READ_URI_PERMISSION` | 接收/发送都可用；URI 授权有效；应用间无 `FileUriExposedException` |
| I-08 | 进程死亡/重建与服务重绑 | P0 | M1 | `Application` 级 `AppContainer` 单例；Activity 从 StateFlow 恢复；服务与容器共享仓库；被系统杀后重启恢复队列/服务器标志（按 FGS 语义） | 开发者选项「不保留活动」/后台进程限制下，返回界面状态一致；不重复启动服务/ffmpeg |
| I-09 | 16KB 页/ABI/原生库打包 | P0 | M0 | 稳定版 NDK r27+（非 beta；本机现装 r30-beta2 需换）；`-Wl,-z,max-page-size=16384`；`zipalign -c -P 16` 4 校验；`useLegacyPackaging=true` 保证 nativeLibraryDir 可执行；arm64-v8a 发布（本机 arm64 模拟器同用，x86_64 仅 Linux CI 调试）；shasum 管理 ffmpeg 二进制 | 16KB 模拟器（`google_apis_ps16k;arm64-v8a`）/真机启动并跑通转换；解压后 `.so` 有执行位且 `ffmpeg -version` 成功；APK 校验通过 |
| I-10 | FGS 6 小时上限与恢复 | P1 | M5 | Android 15+ `dataSync/mediaProcessing` 各 6h/24h（同类型共享、只计后台、回前台重置）；实现 `Service.onTimeout`：数秒内终止 ffmpeg、任务回 `QUEUED` 并置 `interrupted`（UI「已中断（可继续）」）、更新通知、`stopSelf`（不停会致命崩溃）；不自动重启，回前台额度重置后用户点开始从零重转；额度耗尽回前台前无法新启该类型；`specialUse` 串流无超时；Android 16 的 FGS 内后台 Job 配额不适用（核心循环不用 WorkManager） | adb 短超时（`FGS_INTRODUCE_TIME_LIMITS` + `media_processing_fgs_timeout_duration`）实测：无崩溃、服务停止、状态可恢复；重开可继续转换 |
| I-11 | 温度/电量提示 | P2 | M5 | 读取 `PowerManager.getCurrentThermalStatus()`（API 29+）/电量；过热或低电时详情/通知提示；不自动降低参数 | 阈值提示出现/消失正确，不阻断用户 |
| I-12 | 旋转/多窗口/自适应 | P1 | M5 | Compose 自适应（紧凑/中等/展开宽度）；播放器/列表横竖屏状态保留；平板双栏（队列+详情） | 旋转不丢正在编辑参数/播放位置；平板宽度下布局合理 |
| I-13 | 网络/热点场景提示 | P1 | M3 | 检测无 WiFi/热点、AP 隔离风险；串流页显示当前所有可用地址（WiFi+热点，**排除 VPN 虚拟接口**）、引导同一网络；不申请定位/邻近 Wi-Fi 权限（本地热点功能已移除，见 E-28）；VPN 共存提示（标准 VpnService 不挡 3DS 入站本地访问；在线需 RetroVid 走 VPN/App 内代理） | WiFi/热点下显示正确地址且不含 tun；VPN 开启时 3DS 仍可访问 `/healthz`+播放（真机记录）；无网络给明确说明且不崩 |
| I-14 | 无障碍/字体缩放 | P1 | M5 | 语义标签、48dp 触控、对比度、字体缩放适配；关键流程 TalkBack 可完成；3DS 页面不受影响 | 无障碍扫描（Accessibility Scanner）核心屏无阻断；200% 字体不截断关键按钮 |

## 2b. 实施状态总览（2026-12-27）

| 域 | 条目 | 实现状态 | 自动化/模拟器证据摘要 |
|---|---|---|---|
| A 输入与队列 | 14 | 完成 | SAF 入队/分享接收/探测/Room 持久化/MediaStore 原子发布+去重（含重装碰撞）仪器与单测 |
| B 预设与样式 | 8 | 完成 | 7 预设转换金样+模拟器真实转换（ffprobe/像素/stereo 标签）；自定义预设校验/导入单测 |
| C 转换引擎 | 25 | 完成 | 命令金样、15 型 3D/几何/字幕/探测/进度/HLS 命令/试转 Test10s+测试页真实转换 |
| D 预览与测试 | 9 | 完成 | 模拟器 ExoPlayer 原片/成品播放、3/5/10/30 时长、布局切换、另存发布/分享、临时清理 |
| E 局域网串流 | 28 | 完成（真机掌机待验） | 服务端 Ktor 路由/页面/HLS 合并/会话门控 4+8/冻结/seek/位置保留重建单测+仪器真实 LAN 服务 SIGSTOP 门控 |
| F 在线中继 | 21 | 完成（真实站点待验） | 桥 1MiB 窗/512MiB 上限/Proxy 三态/缓存 1h/在线 LRU/蒸发/远程 Auto 3D 检测单测+模拟端到端 |
| G 更新与发布 | 9 | 完成（服务端 android 发布待外部） | rv1 KAT 跨语言/Skip/手动检查/md_to_plain/notes_i18n/签名校验/PackageInstaller 单测+模拟器真实端点弹窗 |
| H 设置与系统 | 11 | 完成 | 三语 i18n 完整性测试+真机 UI 切换、预设/日志/关于/退出、FGS 类型/6h onTimeout、通知 |
| I 平台专项 | 14 | 完成（真机 OEM 待验） | 16KB 对齐/无 openssl/NDK 构建、FGS mediaProcessing/specialUse 实机启动、MediaStore/权限/媒体交付 |

## 3. 桌面 → Android 能力映射与差异裁决

| 桌面能力/机制 | Android 等价与差异 | 影响的功能条目 |
|---|---|---|
| 拖放/文件对话框（rfd） | SAF 多选 + 系统分享/打开接收 + 剪贴板粘贴 URL | A-01/02 |
| 直接写文件系统输出目录（含子目录/去重） | 暂存文件 → MediaStore `Movies/RetroVid/<subdir>`；打开目录用系统文件管理器/分享 | A-09/13, H-04 |
| 内置 rawvideo+PCM 预览管线（rodio） | Media3 ExoPlayer 播放原片与成品；不再自建同步/背压管道 | D-02/03 |
| 外部 ffmpeg 可执行文件定位（捆绑/PATH/custom） | 仅捆绑 `nativeLibraryDir/libffmpeg.so`；不提供自定义路径（可显示版本/诊断） | C-01 |
| 进程退出/关闭窗清理 | 前台服务停止 + 应用退出动作 + 进程被杀后启动清扫 | C-20, E-24, H-08 |
| 暂停/冻结（Unix SIGSTOP；Windows kill+resume） | Unix 语义完整保留（`Os.kill` SIGSTOP/SIGCONT） | E-09 |
| 自升级（替换安装目录 + 健康握手 + 回滚） | 下载 APK → sha256 → 系统 `PackageInstaller`/安装确认（无法静默，无法自证健康回滚） | G-05/06 |
| 在线解析（捆绑 yt-dlp CLI） | `RemoteResolver`：内嵌 Python+yt-dlp 或纯 Kotlin（M0 裁决）；行为/优先级/错误分类一致 | F-03/06/14/21 |
| 远程 HTTPS 由 ffmpeg/ureq 处理 | 全部经本机 loopback 桥 + OkHttp 系统 TLS；ffmpeg 不含 openssl | F-11/19 |
| 更新检查 os/arch = macos/windows/linux | `os=android&arch=arm64`；服务端需按 os 返回（外部依赖） | G-01/07 |
| 托盘/无控制台静默 | 通知栏常驻 FGS 通知；无「开机自启」 | I-02/03 |
| 多语言（egui `i18n.rs`） | Android `strings.xml` en/zh/ja + 每应用语言；3DS 页面 UI 英文为主、允许英日双语提示（禁简体中文 UI 与 dingbat；`sub_label` 语言名含中文时按源码显示并注明豆腐风险） | H-01, E-06 |

## 4. 明确不做（不列入任务，防止范围爬行）

- 后台自动转码 / 空闲预转 / 睡前挂机完成整库（用户硬性禁令，桌面/Android 一致）。
- 下载并保留在线视频、离线档案库、直播流、录屏。
- 登录、cookie 导入、付费内容/DRM、弹幕烧录。
- 3DS FTP 推送（桌面未实装）、开机自启、常驻守护进程、隐藏通知。
- 硬件编码器输出（MediaCodec）与 VC-1/HEVC/AV1 输出。
- root/Shizuku 静默安装或静默更新。
- 自定义输出到 SAF 树（列 P2 延后，不阻断 v1）。
- 非 arm64 ABI 发布、iOS、Android TV 专用遥控布局。
- 桌面播放器「远程控制 PC」类能力——Android 版本体即服务器。

## 5. 优先级统计（规划基线）

| 域 | 条目数 | P0 | P1 | P2 |
|---|---|---|---|---|
| A 输入与队列 | 14 | 12 | 1 | 1 |
| B 预设与样式 | 8 | 4 | 3 | 1 |
| C 转换引擎 | 25 | 18 | 7 | 0 |
| D 预览与测试 | 9 | 7 | 2 | 0 |
| E 局域网串流 | 28 | 21 | 6 | 1 |
| F 在线中继 | 21 | 15 | 6 | 0 |
| G 更新与发布 | 9 | 0 | 8 | 1 |
| H 设置与系统 | 11 | 7 | 3 | 1 |
| I 平台专项 | 14 | 8 | 5 | 1 |
| **合计** | **139** | **92** | **41** | **6** |

> 注：统计以本表实际行数为准（含 P0 中的部分依赖项如 G-07）；**H-04 为 P0/P2 混合条目（v1 固定 MediaStore 路径为 P0，可选 SAF 自定义树为 P2），在 P0/P2 列只计入 P0，故 92+41+6=139**。实施时新增条目必须先入表并标注优先级与验收标准。

## 6. 平价验收清单（v1.0.0 发布门）

发布前逐项打勾（每项须有自动化测试或真机记录支撑）：

- [x] 7 个内置预设全部产出与桌面一致的正确格式（ffprobe 参数 + 模拟器可播；7 预设模拟器真实转换通过）
- [ ] 3D 输入 15 型/输出 15 型/本地三层自动检测/远程 Auto 内容检测/Mono2D 测试矩阵通过
- [x] 字幕：SRT/ASS、GBK/BIG5/UTF-8、样式、双眼深度、mux、图片轨告警、seek 平移（JVM 全测 + 模拟器中文真字形/GBK/seek）
- [x] 队列：多文件/分享接收、持久化、取消无残留、原子输出、MediaStore 发布（单测+模拟器通知取消/前台转换/去重）
- [x] 测试转换页：原片/成品预览、区间/时长、另存（模拟器实测）
- [ ] 串流：New 3DS（2D/3D 自动）、PS Vita（浏览器/NetStream）、PSP（Tilefinch）真机可播；seek 1–3s；停止观看冻结；并发 4/冻结 8；字幕轨可用
- [ ] 在线：YouTube/Bilibili 真实链接播放+转换+搜索+快捷词+平台字幕+远程 Auto 3D 检测（手工覆盖）；蒸发无残留；相关推荐仅路由直测
- [ ] 代理三态矩阵通过；更新检查/公告/跳过/APK 自更新全链通过
- [ ] 三语 UI 齐全（已过）；通知/前台服务/权限流程在 Android 11、13、15 三个大版本真机待验
- [x] 16KB 页面模拟器通过（API36 ps16k）；APK 体积达标（28.95 MiB）；README 三语+发布说明三语
