# 05 · 转换引擎规格

> 目标：Android 版转换行为与桌面版对齐到「同一输入 → 同参数/同几何/同时间轴 → 同可观察结果」。参数构造、几何、字幕、检测都先写金样测试（`10-testing.md` §4），再实现。
> 桌面源码：`../src/ffmpeg/*`、`../src/input3d.rs`、`../src/subtitles/*`、`../src/stereodetect.rs`、`../src/lanserver/{transcode,device}.rs`、`../src/app.rs`。

## 1. 管线总览

```
入队（本地：SAF 复制暂存 / 在线：书签）
  → 探测（ffprobe，超时 15s）→ ProbeSummary（缓存到 Job）
  → 构建 ConvertSpec（预设 + Job 参数覆盖 + 探测结果 + 输出路径 + 字幕准备）
  → CommandBuilder.buildArgs → List<String>
  → ProcessSupervisor.spawn(ffmpeg, argv, cwd=ASS 目录, env, TMPDIR)
      ├─ 进度：读 stdout 的 -progress key=value（并行读 stderr 收集日志尾）
      ├─ 取消：取消旗 + 100ms 看门狗（直接杀子进程）
  → 退出码 0 且产物非空 → 发布（MediaStore）→ Job.Done
  → 非 0 → 清理 .part → Job.Failed（类型化错误 + logTail）
  → 取消 → 清理 .part → Job.Cancelled（非失败）
```

与桌面不同的只有：输出发布步骤（MediaStore）与输入暂存（SAF 复制）；**参数/滤镜/时间轴/字幕逻辑不变**。

## 2. 探测（ffprobe）

- 命令：`ffprobe -v error -print_format json -show_format -show_streams <path>`；经 `ProcessSupervisor.capture(timeout=15s)`（并行排空 stdout/stderr；超时杀进程；绝无无限等待）。
- 解析输出（`ProbeSummary`）：
  - 容器：format_name、duration（回退 stream duration）、size、bit_rate。
  - 视频流：取 `codec_type=="video"` 且排除 `disposition.attached_pic==1` 的封面图流（与「`-map 0:V` 才不含封面」对应；探测计数与选择用同一语义）；width/height（rotation ±90/270 时宽高由构建器交换处理）、avg_frame_rate/r_frame_rate（分数解析，无效=0）、codec_name、profile、level、pix_fmt、`field_order`（`tt/bb/tb/bt` → interlaced=true；progressive/unknown → false）、`side_data_list`/`tags`/`stereo3d` 之类立体标记（存在则 `stereo_hint`）。
  - 音频流：index（相对 a 序号）、codec_name、channels、channel_layout、tags.language、bit_rate。
  - 字幕流：index（相对 s 序号）、codec_name、tags.language/title、`is_image = codec_name ∈ {hdmv_pgs_subtitle, dvd_subtitle, dvb_subtitle, xsub}`。
- 失败语义：退出码 0 但无视频流 → 仍视为不可转换错误（桌面实证：部分损坏容器 exit 0 + 空 json）；超时/进程错误区分。
- 探测错误不阻塞队列其它任务；未探测成功的任务不能开始转换，可重试探测。

## 3. 几何、旋转与 zimg 预算

1. **旋转**：ffmpeg autorotate 的 transpose 先于用户滤镜；构建器计算滤镜链尺寸时用「旋转后帧尺寸」（rotation 90/270 → 交换宽高）。`width/height==0`（未知）→ 走 legacy 回退。
2. **decrease-fit**（`legacy_post_chain` 同语义）：输入 AR ≥ 盒 AR → 宽撑满、高按比例；否则高撑满、宽按比例；输出宽高取偶、≥2、不超盒。
3. **zimg 后处理链**（尺寸/预算可用时）：`zimg_post_chain` 做 AR-conform 居中 crop + zscale（spline36, dither=error_diffusion, `min=bt709:m=bt709`）+ pad 到目标框 + `format=yuv420p,setsar=1`；整数预算 `zimg_eye_geometry(in_w,in_h,out_w,out_h)` 返回 `(crop_w,crop_h,scale_w)`：
   - `crop_h = in_h - in_h%2`（偶数）；`crop_w = min(in_w, floor(crop_h*out_w/out_h))` 再取偶、≥2；
   - scale_w 同理偶数且不低于 2；
   - 输入任一维度 <4、输出 <2、out_h 奇数、或预算失败 → 返回 None → 整个链回退 legacy swscale（`crop='(iw-ow)/2'` 语法：crop x/y 表达式中输出宽是 `ow` 不是 `w`）。
4. **铁律**：zimg 输入与输出维度都必须偶数（code 1027）；不满足 `min=bt709:m=bt709` + 输入色彩标注会 code 3074（"no path between colorspaces"）；因此滤镜表达式里永不写运行时 `min(iw, ih*ar)` 之类浮点裁剪——几何全在构建期整数算好。
5. **旋转/半幅与尺寸**：`eye_frame_dims(frame_w, frame_h)`：`Sbs/SbsReversed→(w/2,h)`；`Ou/OuReversed→(w,h/2)`；half 家族（unsquish 后）、红蓝、交错、平面 → `(w,h)`。half 家族 zimg 入口尺寸是全帧（不是半帧）。

## 4. 3D 输入 / 输出 / 自动检测

### 4.1 Input3DFormat（15 值，`AUTO` 占位 + 14 实值）

| 值 | 含义 | 眼帧尺寸（相对输入帧 `w,h`） | 立体元数据映射（`stereo_mode`） |
|---|---|---|---|
| `AUTO` | 未指定：由检测/预设推导（`requires_sbs` 预设 + 立体源 → SBS 输出；否则平面/Mono2D 语义） | — | 无（按解析结果） |
| `FLAT_2D` | 普通平面（纠正误判） | 全帧 | 无 |
| `SBS` | 左右并列全幅 | (w/2, h) | `left_right` |
| `SBS_REVERSED` | 右左并列 | (w/2, h) | `right_left` |
| `SBS_HALF` | 半宽 SBS（水平压扁，需解挤压 `scale=iw*2:ih` 还原全帧） | (w, h)（解挤压后） | `left_right` |
| `SBS_HALF_REVERSED` | 半宽反序 | (w, h) | `right_left` |
| `OU` | 上下 | (w, h/2) | `top_bottom` |
| `OU_REVERSED` | 下上 | (w, h/2) | `bottom_top` |
| `OU_HALF` | 半高 OU（垂直压扁，解挤压 `scale=iw:ih*2`） | (w, h) | `top_bottom` |
| `OU_HALF_REVERSED` | 半高反序 | (w, h) | `bottom_top` |
| `ANAGLYPH_RED_CYAN` | 红青（红蓝的 red-cyan 变体） | 全帧 | 无 |
| `ANAGLYPH_RED_BLUE` | 红蓝 | 全帧 | 无 |
| `ANAGLYPH_RED_GREEN` | 红绿 | 全帧 | 无 |
| `INTERLEAVE_ROWS` | 行交错（隔行立体，被动 3D 电视/广播） | 全帧 | 无 |
| `INTERLEAVE_COLS` | 列交错 | 全帧 | 无 |

**输入→双眼滤镜规则**（`split_filter_chain_sized(eye_w, eye_h)`）：
- SBS 族：`split=2` → 左/右半帧 crop（反序取右半为"左眼"）→ 各自 `eye_post`（zimg 或 legacy）→ 眼输出尺寸 `(eye_w, eye_h)`。
- OU 族（文件转换链）：上下半帧 `split → crop` → 解挤压（half `scale=iw:ih*2`）→ 眼后处理，直接得到两眼（**不**经 `stereo3d` 重排）。**串流链**才必须经 `stereo3d` 重排后恒输出 SBS：`Ou → stereo3d=abl:sbsl`、`OuReversed → stereo3d=abr:sbsl`、`OuHalf → stereo3d=abl:sbsl,scale=iw:ih*2:force_divisible_by=2`、`OuHalfReversed → stereo3d=abr:sbsl,scale=iw:ih*2:force_divisible_by=2`（见 06 §4.2；`ab2l/ab2r` 像素路径与 `abl/abr` 相同，差异仅 SAR 元数据——不用于防 SAR 污染；**直接 scale 上下堆叠帧=左右半幅各吞半幅上下眼=横向腰斩变形**）。
- 红蓝族：单帧立体 → `anaglyph_chain`（split → 每眼 `colorchannelmixer` 取通道：左眼=红通道权重全 1，右眼=其余通道——RedCyan：`g=0.5,b=0.5`；RedBlue：`g=0,b=1`；RedGreen：`g=1,b=0`——并复制到 RGB 三通道且 `format=gray` → `eye_post`；**红蓝→SBS 输出为灰度**，颜色即视差载体属平台限制）；交错族：`stereo3d` 前置解交织转 sbsl（`irl→sbsl` 输出 2W×H/2 眼纵向压扁、`icl→sbsl` 输出 W×H 眼横向压扁）后同 SBS split 链 crop 取眼再 unsquish（行交错 `scale=iw:ih*2`，列交错 `scale=iw*2:ih`）。
- 每眼后处理末尾 **`setsar=1`**（文件转换链）；最终合成后再按输出规则（§4.2）。
- Mono2D（`mono_eye_filter`，直接取单眼平面）：

| 输入 | 左眼提取链 |
|---|---|
| Sbs/Auto | `crop=iw/2:ih:0:0` |
| SbsReversed | `crop=iw/2:ih:iw/2:0` |
| SbsHalf | `crop=iw/2:ih:0:0,scale=iw*2:ih` |
| SbsHalfReversed | `crop=iw/2:ih:iw/2:0,scale=iw*2:ih` |
| Ou | `crop=iw:ih/2:0:0` |
| OuReversed | `crop=iw:ih/2:0:ih/2` |
| OuHalf | `crop=iw:ih/2:0:0,scale=iw:ih*2` |
| OuHalfReversed | `crop=iw:ih/2:0:ih/2,scale=iw:ih*2` |
| InterleaveRows | `stereo3d=irl:sbsl,crop=iw/2:ih:0:0,scale=iw:ih*2` |
| InterleaveCols | `stereo3d=icl:sbsl,crop=iw/2:ih:0:0,scale=iw*2:ih` |
| 红蓝/平面 | `null`（无法几何分离，全帧直通） |

### 4.2 Output3DFormat（15 值）

`AUTO`、`SBS`、`SBS_REVERSED`、`SBS_HALF`、`SBS_HALF_REVERSED`、`OU`、`OU_REVERSED`、`OU_HALF`、`OU_HALF_REVERSED`、`MONO2D`、`ANAGLYPH_RED_CYAN`、`ANAGLYPH_GREEN_MAGENTA`、`ANAGLYPH_AMBER_BLUE`、`INTERLEAVE_ROWS`、`INTERLEAVE_COLS`。

- `AUTO` 解析：`requires_sbs` 预设 → `SBS`；普通预设 → 对面内容为立体输入时（`input3d` 非平面）`Mono2D`（即 3D 片在 2D 预设下自动单眼），平面输入 → 平面普通输出。
- **眼输出尺寸**：SBS/OU 家族每眼占输出帧 `(fw/2, fh)` 或 `(fw, fh/2)`；红蓝/交错/video 单帧立体是整帧几何：每眼 `(fw, fh)`。
- **stack_filter**（消费 `[Leye_raw][Reye_raw]`）：
  - `SBS → hstack`；`SBS_REVERSED → [R][L]hstack`；`SBS_HALF → hstack,scale=iw/2:ih:force_divisible_by=2`；反序同理交换；`OU → vstack`；`OU_REVERSED → [R][L]vstack`；`OU_HALF → vstack,scale=iw:ih/2:force_divisible_by=2`；反序同理；
  - 红青 → `hstack,stereo3d=sbsl:arcd`；绿品红 → `agmd`；琥珀蓝 → `aybd`；行交错 → `hstack,stereo3d=sbsl:irl`；列交错 → `hstack,stereo3d=sbsl:icl`；Mono2D → `[Leye_raw]null`（但实际走专用路径，不消费双眼标签）。
- **模板预设路径**（`3ds-sbs`/`o3ds-sbs`）：`filter_complex` 模板做占位符展开：
  - 旧模板 `[0:v]` 统一规范化为 `[0:V]`（小写含封面 attached_pic）；
  - `{SPLIT_TO_EYES}` → split 链；`{STACK}` → `out3d.stack_filter()`；缺 `{STACK}` 的旧模板把字面 `[Leye_raw][Reye_raw]hstack` 替换为 stack；`{SUBS}` → `,subtitles='<bare>'` 或空；
  - 模板遇平面输入或 Mono2D：绕开模板走合成链（模板只服务立体输出）。
- **输出信令（文件/预设链）**：
  - 立体（非 Mono2D）输出：
    - 3DS 预设模板链尾部保留预设的 `format=yuv420p,setsar=1`（每眼 `setsar=1` + 最终 `setsar=1` → 800×240 帧 SAR 1:1，每眼 400×240=5:3；**这是文件/homebrew 播放器语义**）；
    - 容器必须 MKV 用于立体（`-metadata:s:v:0 stereo_mode=<left_right|right_left|top_bottom|bottom_top>` 经 matroska muxer 转原生 StereoMode 元素；mp4 会丢，勿用）；`Sbs/SbsHalf→left_right`、反序→`right_left`、`Ou/OuHalf→top_bottom`、反序→`bottom_top`；红蓝/交错/Mono2D → 不注入；
    - `3ds-sbs` 与串流不同：**不**加 `frame-packing=3`（那是串流浏览器自动 3D 的 SEI，见 06 §4.2）；文件 3DS 3D 靠 MKV StereoMode 元数据。
  - Mono2D：输出平面化链，不设 `setsar` 立体信令、不注入 stereo_mode、`-metadata`；fps/几何按平面。
  - 合成链（无模板）统一：`[0:V]{split};{stack},format=yuv420p,setsar=1{SUBS}[v]`；每眼后处理 `eye_post` 末尾 `pad=<eye_w>:<eye_h>` 补齐眼框（`3ds-sbs` 眼框 400×240——窄幅内容不补黑边 topos 不认；其它预设按目标眼尺寸参数化，`zimg_post_chain`/`legacy_post_chain` 同源）。
- **输出链尾部 yadif**：`input_interlaced` 为真时，若 fc 以 `[0:V]` 开头，改为 `[0:V]yadif[deint];<fc 首个 [0:V] 替换为 [deint]>`；simple `vf` 路径则 `yadif,<vf>`（yadif 永远在 split/crop/zscale 之前）。
- **bytes/参数断言**：见 §10 与桌面 `command.rs`/`transcode.rs` 测试 `xcode_mono_vf_args`、`xcode_args_*`（串流侧 setsar=1/2 规则在 06 §4.2，文件链 setsar=1 在 05 §4.2，别混用）。

### 4.3 自动 3D 检测（`input3d == AUTO` 时填 `detected3d`）

> **桌面现役 = v1.2 源码（`app.rs`/`worker.rs`/`stereodetect.rs`，commit `d60bfa9`）；旧文档 `URL_RELAY.md` §13.1「不做任何自动检测」与 AGENTS 已过期，以源码为准。**

- **仅 `input3d == Auto` 且 `detected3d == None` 时写回**；手工指定永远覆盖（写回前重查仍为 Auto 且未检测）；检测失败=保持未检测/平面默认，不弹错误。写回后刷新串流投影（布局失配重建随之生效）。
- **本地文件**（probe 线程，`detect_input3d`）三层链（优先级从高到低）：
  1. **元数据**：probe `stereo_mode` → `from_stereo_mode`（`left_right/sbs/side_by_side→Sbs`、`right_left→SbsReversed`、`top_bottom/top-bottom→Ou`、`bottom_top→OuReversed`；half 无法细分按全幅）。
  2. **文件名**：`from_filename` token 词边界匹配（避免 `hou` 命中 House、`3d` 命中 3days 等；**命中即短路内容分析**，文件名误命中由用户手工改）。
  3. **像素内容检测**（条件：宽≥640、高≥240、时长≥1.0s）：取 6 个时长比例采样 `[0.30,0.42,0.50,0.618,0.70,0.80]`，对每帧 `scale=320:-2,format=gray` 取 raw 帧 → `StereoVote`（`analyze_frame`：LR/TB 双轴 NCC 偏移、网格 96、三重门、seam、未知/弃权三态；OU 另有双峰 alpha-matte 守卫 + 跨轴伪峰遮蔽）→ 有效票 ≥3 且全票同向早停；多数决平局比置信度，再按胜轴 aspect 中位数判全/半。
- **远程书签条目**（v1.2 独立串行 worker；覆盖 URL 输入/机上入队/设置恢复三路径；不依赖 LAN 服务器；单次一条限速）：
  - 资格：`Remote` + `input3d == Auto` + `detected3d == None` + 未派发；若 `remote_rv` 缓存缺失，即使手工格式（`need_detect=false`）也派发一次**纯预解析**，把 `RemoteVideo` 写入 `job.remote_rv` 供预览/转换零等待复用。
  - worker：`resolve` 页面 URL（用当前设置的分站代理快照；超时 30s）→ 若 `need_detect` 且 `duration_secs ≥ 4.0` → `detect_content_stereo(remote video_url, duration, headers)`：逐帧 `ffmpeg -ss t -i URL -frames:v 1 -vf scale=320:-2,format=gray -f rawvideo`，有 headers 时注入 `-headers`+`-reconnect` 三件套+`SSL_CERT_FILE` 证书束 env，远程单帧超时 30s（本地 15s）；采样比例/投票/早停同本地（时长 <4s 不检）。
  - 写回：`detected3d` 仅在仍 Auto 且未检测时写入；`remote_rv` 写回与检测结果独立（手工格式用户也享解析缓存）；`detect3d_queued` 记录会话内已派发，失败/未决本会话不重试（重启可再试）。
  - 结果仅限 `Sbs/SbsHalf/Ou/OuHalf`（反向族不自动判定，由用户手工指定）；检测完成后 UI 显示「自动→格式」并可「重测」/手工覆盖。

## 5. 字幕管线

### 5.1 源

`NONE` / `EMBEDDED(trackIndex)`（ffprobe 字幕轨序号，图片字幕轨标警）/ `EXTERNAL(暂存路径)` / `PLATFORM(lang?)`（websubs 缓存路径，见 07）。

### 5.2 预处理

1. **编码检测与转码**：原始字节 → 检测编码（UTF-8 BOM/UTF-16 LE/BE、GB18030/GBK、BIG5、Shift_JIS、Windows-125x 等；检测失败按 UTF-8 容错）→ 统一转 UTF-8；去 BOM；换行归一化。
2. **内嵌文本轨抽取**：ffmpeg 抽为 srt/ass 文本（经受控临时目录）或由解析器直接读；PGS/VobSub 等图片轨不参与文本处理。
3. **生成 ASS**（烧录与 mux 用同一生成器；桌面 `ass_generate.rs`/`sbs_ass.rs` 逻辑移植）：
   - `[Script Info]`：`PlayResX/PlayResY` 取预设输出画布（宽高 0 时按源/默认），`WrapStyle`、`ScaledBorderAndShadow: yes`。
   - `[V4+ Styles]`：样式名、字体 `font_name`（清洗逗号/换行等破坏 Style 行字段的字符）、字号、主色（`&HAABBGGRR`）、描边色、Outline、Shadow=0、MarginV、Bold；字段完全来自预设 subtitle 段 + Job 覆盖 + 自定义样式；**样式烘焙进 ASS 文本**（不靠 `force_style`，规避 filtergraph 转义地狱）。
   - 事件：SRT `HH:MM:SS,mmm` / ASS `H:MM:SS.cc` 解析；时间轴按 `seek_secs` 平移（见 5.4）。
   - **SBS 双眼**：立体输出时每个事件生成两条字幕：左眼与右眼；水平偏移由 `depth`（浮点，-8..+8，默认 0，UI 建议 0~+4）计算（桌面 `sbs_ass.rs` 公式移植，单测夹住 0 深度与正负边界）；平面/Mono2D 输出只生成单份（不偏移）；字体/描边/位置按每眼画布（眼宽=输出宽/2；OU 输出按桌面逻辑处理）。
4. **路径安全与转义**：烧录时把生成 ASS 写到临时目录，文件名恒安全（`burn_<n>.ass`，仅 `[a-z0-9_.]`），ffmpeg **cwd=该目录**，filter 内只给裸文件名并做恰一次 `escape_filter_path`（`\ : '` 等）；不把用户路径放进 filtergraph（桌面八轮审计结论）。`subtitles='<escaped>'` 本身仍按桌面规则单引号+转义。
5. **mux 模式**：外挂/生成 ASS 作为第二输入（紧跟主输入），`-map 1:s:0`，按容器选编码：mp4→`mov_text`；mkv→`ass`（若输入是 ASS）或 `srt`/原扩展对应；内嵌轨 mux：`-map 0:s:<track>`；无字幕/烧录时显式 `-map -0:s` 防自动带轨。
6. **回退**：ASS 生成失败保留原字幕源作 best-effort；任何字幕失败不使无字幕转换整体失败（记 warning 进日志）。

### 5.3 烧录接线

- 烧录激活条件：`mode.needs_burn() && has_subtitles && burn_ass_file != null`；
- 滤镜后缀：`,subtitles='burn_<n>.ass'`（不含 force_style；样式已烘焙）；
- 隔行链头插入、split/stack 链与 `{SUBS}` 位置按模板；平面 simple `vf` 路径为 `[0:V]<vf>,subtitles='...'[v]`（以桌面 `build_args` 实现为准）。
- 样式覆盖串（历史 `force_style` 场景）不再使用；自定义样式在生成 ASS 时合并。

### 5.4 seek 平移（`-ss` 时间轴）

- `-ss S` 输入 seek 后输出时间戳归零：字幕事件必须按 `S` 平移——丢弃 `end ≤ S` 的事件；`start < S < end` 的截断为 `0..(end-S)`；其余整体 `-S`。
- ASS 生成输入 `seek_secs` 参数（试转/测试转换/在线转换分段）。**金样测试**：在 30s 处试转 10s，字幕在第 2s 出现（对应源 32s）而非永不出现/错位。

## 6. 音频与视频编码参数（对齐桌面 `build_args`）

### 6.1 视频

| 字段 | 行为 |
|---|---|
| `codec` | `-c:v <codec>`（libx264 / mpeg4 等） |
| `preset` | 仅 libx264/libx265 才发 `-preset` |
| `crf` | libx264/x265 → `-crf N`；mpeg4/mpeg2video → `-q:v N`；否则 `bitrate` 存在时 `-b:v` |
| `profile`/`level` | 仅 264/265 发 `-profile:v` / `-level` |
| `pix_fmt` | `-pix_fmt` |
| `fps` | >0 时 `-r N`（文件转换恒按预设；串流转码仅源超设备 cap 才加，见 06 §5） |
| 色标 | `-color_primaries` / `-color_trc` / `-colorspace`（bt709 三件套入图） |
| `x264_params` | 仅 libx264 发 `-x264-params`；串流立体追加 `frame-packing=3`（文件转换不追加，见 §4.2） |

### 6.2 音频

- `codec == "copy"`（3d-convert）：只 `-c:a copy`，**不**发 `-af`/`-b:a`/`-ar`/`-ac`（loudnorm 必须关）。
- 否则：
  - `loudnorm == true`：`-af aformat=channel_layouts=<mono|stereo|5.1|7.1>:sample_rates=<sr>,loudnorm=I=-14:TP=-1.5:LRA=11`（先 aformat 后 loudnorm，目标 -14 LUFS、TP -1.5、LRA 11；单声道→立体声 -3dB 能量补偿修正）。
  - `-c:a <codec>`（aac/libvorbis）、`-b:a <bitrate>`、`-ar <sample_rate>`、`-ac <channels>`。

### 6.3 映射与输入顺序（ffmpeg 选项位置敏感！）

1. 参数顺序：全局 `-hide_banner -y -nostats -progress pipe:1` → 主输入的 `-ss S`（若 >0，`%.3f`，在 `-i` 之前）→ `-i <input>`。
2. **分离音频第二输入**（在线双流或当需要独立音频输入时）：**紧跟主输入**（输入序号 1）；第二输入的 `-ss` 必须逐输入重复（输入选项按 `-i` 生效；漏则试转后音画不同步/片头静音）；`-i <audio_input>`；音频映射为 `-map 1:a?`（桌面 `command.rs` 原样）；单输入默认 `-map 0:a?`，指定音轨为 `-map 0:a:<n>`（非可选）。
3. **外挂 mux 字幕输入**：位于所有音频输入之后（无音频时为输入 1，有分离音频时为输入 2）；映射使用该实际输入序号（桌面 `command.rs` 现役硬编码 `-map 1:s:0` 仅在无音频第二输入时成立；Android 按实际输入索引生成并补「分离音频+外挂字幕 mux」回归测试）。
4. `-t <secs>`（若有）在输入之后（`%.3f`）。
5. 视频映射：复杂链 `-map "[v]"`；简单链 `-map 0:V:0`（大写 `V`——小写 `v` 含 attached_pic 封面）；音频映射见第 2 条（单输入默认 `0:a?`/指定 `0:a:<n>`；双输入 `1:a?`）。不使用 `-map 0` 全选。
6. 字幕映射：mux 见 §5.2；否则 `-map -0:s`。
7. 编码参数、容器参数（`-movflags <movflags>`；`-metadata:s:v:0 stereo_mode=...`）→ **`-f <container.format>`** → 输出路径（暂存 `.part`；无后缀必须以 `-f` 显式指定 muxer）。
8. 任何选项-值对永远相邻（`-hls_segment_filename <val>` 之类教训）；`-x264-params` 值内冒号拼接 `frame-packing=3`。

### 6.4 参数金样示例（3ds-sbs 平面/立体，示意，终值以测试断言为准）

```
-hide_banner -y -nostats -progress pipe:1 -i <input>
-map 0:V:0 -map 0:a? -map -0:s
-filter_complex [0:V]<split>;[Leye_raw][Reye_raw]hstack,format=yuv420p,setsar=1[v]
-c:v libx264 -preset slow -crf 16 -profile:v high -level 3.1 -pix_fmt yuv420p -r 24
-color_primaries bt709 -color_trc bt709 -colorspace bt709
-x264-params aq-mode=3:aq-strength=1.0:qcomp=0.65:ref=4:bframes=4:no-fast-pskip=1
-af aformat=channel_layouts=stereo:sample_rates=48000,loudnorm=I=-14:TP=-1.5:LRA=11
-c:a libvorbis -b:a 128k -ar 48000 -ac 2
-metadata:s:v:0 stereo_mode=left_right -f matroska <staging>.part
```

> 注意：`-filter_complex` 最终映射标签 `[v]` 需 `-map "[v]"`（桌面 `build_args` 中已含；金样测试覆盖）。

## 7. 进度、时长与 ETA

- 读取 stdout 行：`out_time_ms` / `out_time_us`（现代 ffmpeg 两者可能同时；优先 `out_time_us`）、`out_time`（HH:MM:SS.micro）、`total_size`、`progress=continue/end`、`speed`、`fps`、`bitrate`。
- 进度 = clamp(out_time / effective_duration, 0, 1)；`effective_duration = min(probe.duration, seek+duration if 试转)`；未知时长用进度不定态（UI 转圈 + 已处理时间）。
- ETA：以最近窗口平均速度估计；小于 1s 不显示；完成事件置 1。
- 仅 `progress=end` 或进程退出 0 视为完成（退出后以输出文件存在/非空复核）。
- 进度更新节流：内存状态每 ≥100ms 或 ≥1% 推送；通知更新 ≥1s 或 ≥5% 或状态变化，避免 ANR/耗电。

## 8. 取消、看门狗与进程清理

```
spawn → pid 注册到 task
读循环（协程） ← 取消旗/看门狗（100ms 轮询）
  ├─ 取消旗置位 或 进程内部挂死（无输出且超过挂死阈值——由取消旗驱动，不自动杀正常慢任务）
  │     → ProcessSupervisor.kill(pid)（SIGKILL）
  ├─ 退出：waitFor 完成（回收 pid）
  │     → 置 done（此后绝不再对该 pid 发信号）
  ├─ 置 done 前已发出的 kill：只作用于尚未回收的本体 → 无 pid 复用误杀窗口
  ├─ join 读协程（drain 线程必须退出；stdout/stderr 都读到 EOF）
  └─ 清理：join 后确认退出码 → Cancelled / Done / Failed
```

- **绝不**只在读循环里轮询取消旗：ffmpeg 挂死零输出时读阻塞，唯一通道是看门狗独立协程直接 kill（桌面 v1.0.1 审计根修）。
- 取消后任务回到 `Cancelled` 状态，可重试；`.part` 删除；通知更新。
- 应用退出/服务销毁：杀所有注册子进程（转换 + 串流 + 探针 + 看门狗所在作用域 cancel）；启动时清扫遗留（§10 不变量）。
- 取消分类类型化（`Cancelled` 不按字符串匹配）。

## 9. 试转 / 测试转换

- 触发（桌面现役）：详情页只有快捷按钮 **Test 10s**（队列内 demo 任务：`demo_secs=Some(10)`，复用主 worker/状态机，独立于测试弹窗）；测试转换页（D 类，独立 worker，不占主队列运行槽，可并行）。
- 参数：快捷 Test 10s 的 `seek_secs` 默认 = `duration×0.61` 并钳制 `[0, duration-10-1]`（测试点：片头不代表正片；用户可在测试页拖到任意位置）；测试页 `seek_secs` 初始 0/播放器当前位置（点击开始时取 `play_pos` 钳制到 `duration-1`），`duration_secs` 默认 10s、选项 3/5/10/30/自定义（Android 上限 600s 保护）；`-ss` 输入 seek + `-t` 输出时长；ASS 生成传入同一 `seek_secs` 平移；双输入时 `-ss` 逐输入重复（§6.3）。
- 输出/清理：demo 任务产物落隔离 `demo/` 空间固定路径覆盖（`overwrite_ok=true`，跳过 dedupe，不发布正式输出库，UI 标 DEMO；仍可打开/分享）；测试页产物临时唯一名（`preview_<preset>_<job>_<nanos>.<ext>`，Android 可简化为固定临时名覆盖，但不得进 MediaStore 正式库）；取消/关闭/重开清理；桌面 demo 任务仍投影到串流（产物为半截不得直发，回退实时转码原始输入）。
- 文案/结果：进度与 ETA 同主流程；完成后 ExoPlayer 可播；「另存/分享」发布到 MediaStore 或分享 URI；关闭/重开/取消清理；成功产物下次覆盖。
- 在线 job 试转/测试转换（v1.0.0.3 起）：解析后注册 loopback bridge，ffmpeg 直接读 `http://127.0.0.1:...` 并用 `-ss`/`-t` 经 Range 只取所需片段，不下载整段（桌面下载整段为旧语义）；Test 10s demo 同流式；完整转换仍先下载完整临时文件再转码（进度 0–30/30–100 仅该链/下载回退）；bridge key 与临时目录结束清理。

## 10. 一致性向量与验收锁（必须移植为 Kotlin 测试）

金样来源 = 桌面测试名与 `AGENTS.md` 血泪条；Android 测试命名可映射原测试名便于追溯。

| # | 金样/断言 | 来源 |
|---|---|---|
| V-01 | `build_args_seek_applies_per_media_input`：双输入时 `-ss` 出现两次且各在某 `-i` 前；单输入一次；值等 `%.3f` | 桌面 command 测试（v1.2.2 实证根修） |
| V-02 | `-map 0:V:0`/`0:V` 大写；封面图不入选；模板 `[0:v]` 自动改 `[0:V]` | AGENTS 流选择 |
| V-03 | `filter_complex` 模板占位符展开（`{SPLIT_TO_EYES}/{STACK}/{SUBS}`）；旧字面 hstack 替换；平面/Mono2D 绕开模板 | command tests |
| V-04 | 立体输出：`setsar=1`（文件链）/`setsar=1/2`（串流链）分别正确；Mono2D 无立体信令、无 SEI | 转码测试 `xcode_mono_vf_args`、`xcode_args_*` |
| V-05 | 串流链 OU 家族重排：`Ou→stereo3d=abl:sbsl` 等；直接 scale 禁止；half 额外 `scale=iw:ih*2`（文件链按 split/crop/眼后处理，不重排） | AGENTS #9/#10、command/transcode 测试 |
| V-06 | 3DS 串流 `-x264-params` 含 `frame-packing=3`（仅立体 packed 输出）；Mono2D/平面不含 | transcode 回归锁 |
| V-07 | 元数据 `-metadata:s:v:0 stereo_mode=left_right/right_left/top_bottom/bottom_top`；mp4 不用于 3D；`-stereo_mode` 不存在 | command 测试 |
| V-08 | 音频响度串 `aformat=channel_layouts=...:sample_rates=...,loudnorm=I=-14:TP=-1.5:LRA=11`；copy 时无音频滤镜 | command 测试 |
| V-09 | mpeg4 `-q:v`（非 `-crf`）；libx264 `-crf`；`-preset` 仅 264/265；`-level 3.1` 字符串 | command tests |
| V-10 | 试转 `-ss` 在 `-i` 前、`-t` 在输入后；字幕事件按 seek 平移（跨边界截断） | ass_generate 测试 + 05 §5.4 |
| V-11 | 隔行判定集合 `tt/bb/tb/bt` → 链首 yadif；先于 split/crop/zscale | v1.0.1 参考 |
| V-12 | zimg 偶数几何/回退 None；`crop=x='(iw-ow)/2'` 变量 `ow`；轨道 `min=bt709:m=bt709` | AGENTS #9 |
| V-13 | `3ds-sbs` 立体眼框 `pad=400:240` 保底（通用规则=eye_w×eye_h） | command 测试 |
| V-14 | `eye_frame_dims` 全族断言（half 家族全帧） | input3d 测试 |
| V-15 | 预设路径校验 9 拒/5 放 | presets 测试 |
| V-16 | `fps` 串流封顶：超顶才 `-r`；Mono2D 吃 flat cap；立体吃 stereo cap；`-r` 与 `force_key_frames` 表达式用 `SEG_SECS` 常量 | transcode 测试 |
| V-17 | HLS：`independent_segments+temp_file`、`hls_playlist_type event`、`-start_number`、参数-值相邻；`-copyts` 位于输入前；`-t` 回填限时 | transcode 测试 |
| V-18 | 8bit 门：仅 `yuv420p/yuvj420p` 放行；hi10p 拒直发/remux/转码兜底 | device 测试 |
| V-19 | `-progress` 解析键值全集/未知键忽略/`progress=end` 完成 | progress 测试 |
| V-20 | `3d-convert`：音频 copy + 无 loudnorm；保持分辨率/fps；MKV 立体元数据 | preset/command 测试 |

**引擎完成定义**：上述全部金样 + 端到端合成片用例（`10-testing.md` §4 表）在真机 ffmpeg 上通过；新增/修改参数先改金样再实现。

## 11. 必须继承的桌面不变量（速查清单）

- 参数-值相邻；`-map` 用大写 `V`；`-map` 存在时音频/视频成对显式映射。
- 输入选项逐输入生效（`-ss` 复制到第二输入）；输出选项须在输入之后。
- `-ss` 前置于 `-i` 且字幕时间轴必须平移。
- `-f` 显式指定输出格式（暂存无后缀/`.part` 也安全）。
- 立体几何：OU 先 `stereo3d` 重排再 scale；half 家族解挤压；zimg 全偶；`min=bt709:m=bt709`；crop 用 `ow`；SBS 眼 pad 400×240；串流立体 `setsar=1/2`、文件立体按预设 `setsar=1`；`frame-packing=3` 只在串流 packed 立体；MKV `stereo_mode` 元数据在文件立体。
- 3D 判定：`Auto` 不覆盖手工；**远程 Auto 条目走独立串行内容检测 worker（v1.2，见 05 §4.3）**，手工优先；检测失败保持未检测/平面兜底。
- 字幕：样式烘焙进 ASS；裸安全文件名 + cwd；`-map -0:s` 防双字幕；图片字幕告警；GBK/BIG5 转码；`mov_text` 仅 mp4。
- 音频：copy 时零音频参数；loudnorm 前 aformat。
- 进程：并行排空；超时封装；取消看门狗直杀；退出后回收 pid；不留孤儿；`-progress` 解析为唯一进度源。
- 失败：原子 `.part`；失败/取消清理；错误类型化；不把堆栈/裸 ffmpeg 错误丢给用户但保留日志尾。
