# 12 · 风险登记、开放问题与假设

> 状态：**规划期（2026-12-26）**。风险按「是否影响架构/工期/发布」分级；标 **[阻塞]** 的必须在 M0 解决或获得回退决策；每项注明触发/验证方式（对应 11 M0 任务）。
> 变更记录：每次 M0 spike/里程碑结束回填「实测结果/状态」。

## 1. 风险登记

| 编号 | 风险 | 概率 | 影响 | 缓解 / 回退 | 验证/触发 | 状态 |
|---|---|---|---|---|---|---|
| R-01 **[阻塞]** | Android 10+ W^X 限制导致 `nativeLibraryDir` 可执行 `.so` 在某些机型/未来版本被拒，ffmpeg CLI 方案不可行 | 低–中 | 高（架构） | S0-01 真机多 API 实测；打包 `useLegacyPackaging`、PIE、strip；失败回退：libav* 编成共享库 + JNI/自研 FFI 驱动（放弃 CLI 参数体系，成本大增，需重新估算 M1/M2） | S0-01 | 待验 |
| R-02 **[阻塞]** | 16 KB 页设备（Android 15+ 新机）上第三方 `.so`（ffmpeg/解析器 Python）未对齐或 4KB 段 → 安装/启动失败 | 中 | 高（发布阻断） | 稳定版 NDK r27+ `max-page-size=16384`（本机现装 r30-beta2 需换 stable）；CI `zipalign -c -P 16` + readelf 校验；解析器资产逐库检查；失败换构建/依赖（解析器方案 B） | S0-01/S0-02/S0-05 | 待验 |
| R-03 **[阻塞]** | ffmpeg 交叉编译链复杂（libass→fontconfig/freetype/harfbuzz/fribidi/unibreak、zimg C++、static libstdc++、构建耗时/可复现）导致长期无法稳定出包 | 中 | 高 | 脚本化+锁版本+CI 缓存产物+sha256 manifest；先跑最小可用组合（x264+ass+vorbis+zimg）；无 openssl 降低依赖；失败去掉 zimg 用 legacy swscale?（画质/几何回归需重验，记录为已知差异） | S0-01 | 待验 |
| R-04 **[阻塞]** | libass/fontconfig 在 Android 无法正确加载系统字体（CJK），中文烧录豆腐/失败；或 `fonts.conf` 路径/权限问题 | 中 | 高（核心能力） | S0-03 真机像素验证；字体缓存目录可写；必要时 `fontsdir=` 直指系统字体或内置一款 CJK 字体子集（+体积）；失败降级：平台字幕/英文优先需明确文档与发布限制 | S0-03 | 待验 |
| R-05 **[阻塞]** | 在线解析器方案 A（内嵌 Python+yt-dlp）在 arm64/16KB/包体/权限上不可行或维护成本超预期；方案 B 纯 Kotlin 对 YouTube 签名/JS 挑战维护困难 | 中–高 | 高（功能缺失/退回） | S0-05 双方案同日原型；接口隔离；若 A 不行且 B 不足：明确降级范围（B 站直连可用、YouTube 标注「等待版本」），或未来上 Deno/升级方案；不得私自引入远端解析代理 | S0-05 | 待验 |
| R-06 | 在线平台侧频繁变更（YouTube nsig/格式池、B 站风控/CDN 策略 403/567）导致 live 链路断裂 | 高（长期） | 中 | 与桌面共用解析器版本/格式选择规则；错误三分类；live 测试夜间告警；随应用发布升级解析器（修复版本）；文档说明非承诺 | 持续；夜间 live | 接受 |
| R-07 | FGS 限制/系统杀后台/OEM 省电（小米/华为/OPPO/vivo/三星）导致熄屏串流/转换被杀 | 高 | 中–高 | FGS 正确类型、通知、partial+wifi 锁；官方文档已确认「运行 FGS 的进程网络无限制、App Standby 不判 idle」；首次启动必须前台用户动作、系统 `START_STICKY` 重启不受 Android 12 后台启动限制（AOSP `Service.java`），仍 try/catch `ForegroundServiceStartNotAllowedException` 走通知降级；恢复提示、设置引导电池白名单/允许后台；真机清单含至少一台国产 OEM；不承诺名单外机型 | S0-04；M5 真机 | 待验 |
| R-08 | Android 15+ `dataSync`/`mediaProcessing` FGS 6h/24h 配额（同类型共享、两类型分开、只计后台、回前台重置）导致超长转换/批量中断；Android 16 从 FGS 启动的后台 Job 也受配额约束 | 中 | 中 | 已核对官方文档：`onTimeout` 后须数秒内 `stopSelf()` 否则致命 `RemoteServiceException`；实现 `onTimeout` 立即终止 ffmpeg + 任务回 `QUEUED` 置 `interrupted`（UI「已中断（可继续）」）+ 通知 + `stopSelf`，不自动重启；回前台重置额度后用户点开始从零重转；`specialUse` 串流无超时；核心循环不用 JobScheduler/WorkManager（Android 16 配额不影响）；S0-04 用 adb 短超时实测；不做不合规保活绕过 | S0-04；T5-08 | 待验 |
| R-09 | MediaStore/SAF 行为差异（不同 OEM/版本：pending 行残留、FD 不可寻址、重名、MTP 不可见） | 中 | 中 | S0-07 在 Android 8/11/15 真机验证；默认暂存+发布；去重使用查询+计数；失败清理；FD 方案仅作优化并有副本回退；测试列矩阵 | S0-07 | 待验 |
| R-10 | 存储峰值（输入复制+输出暂存+发布副本）导致空间不足/大文件失败 | 中 | 中 | 入队/开始前空间检查与预估；明确错误文案；大文件（>数 GB）提示；P2 探索 `/proc/self/fd` 直接写/流式直读减少复制；清理策略 | T1-08/T5-08 | 已知 |
| R-11 **[外部依赖]** | 更新检查服务端（zhuikan-api）当前按单一 latest 返回，未区分 os/未接收 APK 资产 → Android 无法用现有协议发现更新 | 中 | 中（自更新不可用） | S0-06 尽早与 api 侧定字段：`os=android` 分平台 latest/notes/assets；发布脚本接受 `.apk` 并计算 sha256；过渡方案：mock 联调 + 发布前必须上线，否则首发版本不含「检查更新」或只显示手动下载 | S0-06/T5-04 | 待验 |
| R-12 | Play 商店政策与自更新冲突（REQUEST_INSTALL_PACKAGES/内置 APK 更新不允许） | 中 | 中 | 双 flavor：`sideload`（GitHub APK，内置自更新）与 `play`（移除安装权限/自更新，靠商店更新）；发布渠道决策列入 OQ-02；Play 需声明隐私/数据安全 | T5-09 | 设计已覆盖 |
| R-13 | APK 体积超预算（ffmpeg+Python 超 80MB）影响分发/低端机安装 | 中 | 低–中 | 分项预算门禁；R8；ffmpeg 裁剪（只减无用组件，不删必需滤镜）；解析器方案 B 更小；可发「基础包+在线扩展包」但增加复杂度→先不做 | S0-01/S0-05；M5 门禁 | 待验 |
| R-14 | 长时转码发热/降频/耗电/low-memory killer 杀应用 | 中 | 中 | 前台服务+通知降低被杀；提示插电/散热；单任务顺序；完成后释放；`onTrimMemory` 释放预览/缓存；内存峰值由 ffmpeg 子进程（系统杀子进程优先）；OOM 恢复队列 | T5-08；真机压力 | 已知 |
| R-15 | 进程死亡/服务重建/并发竞态导致重复输出或孤儿 ffmpeg（尤其从桌面移植的复杂门控） | 中 | 中–高 | 所有桌面不变量/回归锁移植为 JVM fake 时钟+真机仪器测试；启动清扫；Room 单写者；RAII 配额；在途请求重解析；进程归因测试（10 §8） | T3-02/T3-08/T4-05 | 设计已覆盖 |
| R-16 | yt-dlp 输出大 JSON/搜索/下载与 ffmpeg 管道死锁、取消不及时（桌面血泪） | 中 | 中 | 强制并行排空+超时+取消旗+看门狗；Android 实现层审查清单；专门测试大输出桩/挂死桩 | T4-01/T4-04；10 §5 | 设计已覆盖 |
| R-17 | 代理三态在 Android 系统代理/OkHttp/解析器之间语义漂移（desktop 曾经事故） | 中 | 中（B 站绕路/YouTube 全灭类） | 单一 `ProxyPolicy.forSite` 输出给桥与解析器；`direct` 显式 NO_PROXY、`auto` 使用系统选择器；集成测试三态矩阵（模拟系统代理）；真机各一轮 | T4-02/T4-10 | 设计已覆盖 |
| R-18 | 在线合规风险（版权/平台条款/被要求下架）与桌面同源 | 低–中 | 高（产品） | 沿用桌面红线：只中转观看窗口/不下载留存/转完即删/TTL 不可调大/无 DRM/无登录/无下载留存；准备下架应急：移除在线功能模块的开关/版本（模块独立，可快速关停）；发布前法务咨询（与桌面相同口径） | M4 前评审；T5-09 发布评审 | 接受（需法务） |
| R-19 | 许可证合规（BSL + GPL ffmpeg/x264/NOTICE/源码提供；解析器第三方许可证） | 低 | 中 | 构建脚本/源码公开可复现；NOTICE 生成；发布资产附许可；审视方案 A 库许可证；不引入 GPLv3 的 extractor 未评审 | T5-09 | 待办 |
| R-20 | UI 在低分辨率/旧掌机/大字体/三语下溢出或误导（如 3DS 页面 Unicode 豆腐、宽溢出被裁切） | 中 | 中 | 3DS 页面固定英文为主/英日双语提示 + 禁简体中文 UI 与 dingbat/CSS 规范 + 渲染测试（`width:100%` 宽溢出方案已被源码回退）；字幕语言标签中文豆腐说明；Compose 字体缩放/多语言 UI 测试；真机拍照记录 | T3-09/T5-06/T5-10 | 设计已覆盖 |
| R-21 | 热点/网络可达性：手机开热点时掌机连接不可达（AP 隔离/OEM 接口名/IP 枚举含 VPN 虚拟接口）；普通热点不能由第三方一键开启/读取 SSID 密码；LocalOnlyHotspot 在部分 OEM/WiFi 并发下 `ERROR_INCOMPATIBLE_MODE` 或断开 WiFi；VPN 客户端可能阻止局域网/影响在线解析 | 中 | 中 | 按 09 §10：枚举排除 `tun*/ppp*/wg*`，展示多地址+手动备选；API33+ 一键 LOHS 显示系统生成 SSID/密码并处理失败降级系统热点设置引导（API26–32 仅引导，不申请定位）；系统热点让用户手动填凭证仅内存展示；VPN 矩阵真机验证（S0-04/I-13/T3-06）；在线解析提示 RetroVid 需经 VPN 或 App 内代理；文档写明已测机型/失败排查 | S0-04/T3-06；真机 | 待验 |
| R-27 | 热点/VPN 实现越界或用户预期落差（v1.0.0.6 起本地热点/LOHS 与手工凭证输入已删除；仅系统个人热点设置引导；不申请 `NEARBY_WIFI_DEVICES`/`CHANGE_WIFI_STATE`）：普通系统热点需手动开启、应用读不到名称/密码、也无法可靠检测系统热点是否开启（仅接口名启发式/API36+ TetheringManager 辅助）；手机同时连 WiFi+热点时若主地址选错则 QR 不可达（v1.0.0.7 已改热点接口优先+每秒刷新）；VPN 分应用排除 RetroVid 时在线解析失败；用户以为“开热点=3DS 也能上网” | 中 | 中 | UI 明确两步引导+VPN 提示；不显示虚假热点开关状态；不用 root/Shizuku/隐藏 API 读取热点；个人热点设置按 `WIFI_TETHER_SETTINGS` 优先直达并带 `NEW_TASK\|CLEAR_TOP`；地址 chips 可选+热点优先；真机矩阵与文案三语对齐（09 §10/08 §5/10 §6） | M3；T3-06 | 设计已覆盖；真机复验待用户 |
| R-22 | 构建工具/AGP/Compose/Kotlin 版本升级破坏（桌面「平台限定依赖子树」教训） | 低–中 | 低–中 | 版本锁定；升级单独 PR 并跑全量仪器/真机回归；依赖 verification；不随手 `cargo fix` 等价的盲目自动迁移 | 持续 | 已知 |
| R-23 | 桌面/Android 行为漂移（文档旧描述与代码真相不一致，例如 setsar=1 vs 1/2、在线自动检测 3D（v1.2 已实装远程检测而旧裁决说否决）、3DS 高度优先（43e0eda 已回退 width:100%）、解析缓存 TTL 6h（源码 1h）） | 中 | 中 | 本套文档已按桌面源码/AGENTS 现役真相编写并标注冲突（2026-12-26 审计修正旧文档漂移）；金样对照锁行为；桌面侧语义变更时同步金样/文档；实施者以源码为准并对可疑旧文档提问 | 每里程碑 | 已缓解 |
| R-24 | 桌面后续版本新增功能导致平价基线移动 | 中 | 低–中 | 以桌面 v1.2.3（2026-12-24 快照）为 Android v1 基线；后续桌面功能入 backlog 按优先级排期，不自动承诺同步 | 规划 | 接受 |
| R-25 | 时间估算偏乐观（首版 Android + 原生构建 + 两个复杂子系统） | 中 | 中–高 | 里程碑门禁分批交付；M0 先验；可缩小 v1（先不做 Play flavor/直播已排除/P2 延后）；WBS 任务粒度按周可重排 | 11 评审 | 已知 |
| R-26 | 效率/性能未达预期：手机软解 1080p+软编 x264 发热降频→实时串流跟不上 | 中 | 中 | 与桌面相同软件方案；设备档预设（crf/preset：3DS veryfast+CRF19，其余 superfast）；直发/remux 优先；让用户选轻量输入或先转换；性能真机基准记录；不引入硬编（SEI 约束）；4 并发上限保护 | M3 真机性能抽样 | 已知 |

## 2. 开放问题（需产品/负责人裁决或外部确认）

| 编号 | 问题 | 选项/建议 | 期限 |
|---|---|---|---|
| OQ-01 | 应用名/包名/应用图标/品牌 | 建议显示名 `RetroVid`，`applicationId` `com.terry2010.retrovid`（占位，需确认未被占用；发布后不可改） | M1 前 |
| OQ-02 | 分发渠道：仅 GitHub Releases 侧载 / 同时上架 Google Play？ | 两类 flavor 均已设计；上架 Play 需隐私政策/数据安全/内容分级与 FGS 类型审核说明；建议 v1.0 侧载为主，Play 视需求启动（G-09） | M5 前 |
| OQ-03 | 最低 Android 版本 26 还是 29？ | 26 覆盖更广（Android 8/9 占比已低）但需旧存储回退/权限分支；29 简化存储与 API 但放弃 8/9 用户；建议保持 26 并测回退（成本 ~1 任务） | M0 |
| OQ-04 | 解析器实现 A/B 最终选择 | 由 S0-05 结果决定；若 A 通过采用 A；否则评审 B 降级范围 | M0 末 |
| OQ-05 | 自更新服务端方案：统一 check 端点按 os 返回 vs 独立 Android 端点/包名 | 建议统一端点+按 os 字段（公告管道复用）；需 zhuikan-api 侧确认改动量（S0-06） | M0 末 |
| OQ-06 | 输出默认位置是否永远锁定 MediaStore `Movies/RetroVid`；自定义 SAF 树是否 v1 需要 | 桌面允许任意输出目录；Android 公共目录 + 子目录映射已覆盖主场景；自定义树放 P2（H-04/H-10 已标） | M1 前 |
| OQ-07 | 「打开输出目录」在 Android 的替代 | MediaStore 无目录打开；方案：打开/分享文件 + 提示在「文件管理器→Movies/RetroVid」查看；是否需要应用内文件库浏览页（P2） | M1 前 |
| OQ-08 | 在线转换临时下载是否需要「先解析后让用户确认是否下载」的提示 | 桌面无确认（用户点转换即代表显式意图，且临时删除）；Android 保持同语义，建议首次可加一句说明（不改变行为） | M4 前 |
| OQ-09 | 是否支持 Android TV / 横屏大屏专用 | v1 不做 TV 遥控焦点专用；平板/折叠自适应归 I-12 | v1.x |
| OQ-10 | 3DS 浏览器中文字幕豆腐的 UX：转换页/串流页说明文案 | 桌面已有说明；Android 沿用并在首次进入字幕设置时提示（不新增烧录进串流） | M2 |
| OQ-11 | 退出应用后串流服务器是否保留 | 设计：FGS 通知明示+停止按钮；任务划掉后默认继续（Android FGS 语义）；用户可通过通知停止。如要求划卡即停，可改 `stopWithTask`——需产品确认 | M3 前 |
| OQ-12 | 手机转换时温度/电量警告阈值 | 是否需要 UI 提示（P2 I-11）与文案；默认仅在过热/低电给非阻断提示 | M5 前 |
| OQ-13 | 版本号策略：Android 独立 semver（从 1.0.0 起）还是跟随桌面版本号（1.2.3+） | **已决（2026-12-27）**：Android 独立版本；每次编译交付 APK 的 `versionName` 加 `0.0.0.1`（`1.0.0` → `1.0.0.1` → `1.0.0.2` …，当前 `1.0.0.14`，下次 `1.0.0.15`），`versionCode` 同步 +1（当前 10014）；`UpdateProtocol.compareSemver` 支持多段版本号；更新 API 按 os=android 返回最新版 | 已决 |
| OQ-14 | 真机测试设备/掌机清单负责人 | 需 New 3DS/New 2DS、老 3DS/2DS、PS Vita、PSP（Tilefinch）、Android 8/11/13/15/16 各一台+至少一台国产 OEM；M0 前确认可用性（缺设备则对应真机项延后并记风险） | M0 前 |
| OQ-15 | 签名密钥与发布权限归属 | 谁持有 keystore/更新 API token/发布流程；备份策略（丢失=无法升级） | M5 前 |
| OQ-16 | 热点功能权限/版本取舍 | **已决（2026-12-27，v1.0.0.6）**：删除应用内本地热点（LOHS）与手工 SSID/密码输入框，不申请邻近 Wi-Fi/定位权限；仅保留系统个人热点设置直达按钮（`com.android.settings.WIFI_TETHER_SETTINGS` 优先，带 `NEW_TASK\|CLEAR_TOP`） | 已决 |

## 3. 假设清单（若变化需重评审）

1. 桌面版 v1.2.3 是功能基线；桌面 `AGENTS.md` 记录的行为不变量适用于 Android（Unix 语义），除 Windows 专属退化（kill-suspend for freeze）不适用（Android 用 SIGSTOP）。
2. 用户设备以 arm64 Android 8+ 为主；官方只支持 arm64 发布；x86/x86_64 仅调试模拟器。
3. 用户掌机为 New 3DS/2DS（浏览器串流）、老 3DS（转换文件）、PS Vita（浏览器/Netstream）、PSP（Tilefinch/文件）；无破解要求。
4. 手机与掌机在同一 LAN/热点可互访（路由器不开启客户端隔离）；公共 WiFi 可用性不作保证。
5. 网络出口可访问 YouTube/Bilibili（用户自备网络/代理；应用不提供代理服务器）。
6. 更新 API（zhuikan-api）可扩展支持 Android os/资产（外部协调依赖）。
7. 允许捆绑 GPL ffmpeg/x264 并公开对应源码/构建脚本（与桌面相同分发模式）；应用本体 Apache-2.0。
8. 无账号/无登录/无付费墙绕过；不下载留存在线视频。
9. 不使用 root/Shizuku/设备所有者权限；系统安装器需用户确认。
10. 团队有 Android 开发能力（Kotlin/Compose/协程/Ktor/OkHttp/Media3/原生打包）并可咨询桌面作者；若团队强在 Rust 而 Android 弱，应重评 ADR-02（Rust 核心 + Kotlin UI）——但 03 §2 的结论基于常规全栈 Android 团队。
11. 不要求与桌面版共享设置/队列文件（预设 TOML 兼容、设置/队列各自独立存储）。
12. 测试可在 CI 模拟器跑调试 ffmpeg：Linux KVM 可用 x86_64 镜像，macOS（含本机 Apple Silicon）用 arm64-v8a 镜像；真机 e2e/掌机手测在发布前人工执行并有设备可用。
13. 体积/性能目标为可调整的工程目标，非硬合同；最终数值实测回填。
14. 应用显示语言三语（en/zh/ja）与桌面一致；Android 系统语言不在三者时回退 en。
15. 网络可达性按 09 §10 的模型：标准 VpnService 不阻断 3DS 访问手机本地端口、不接管热点客户端出网；普通系统热点无法程序化开关/读取凭证，产品接受系统设置引导；一键热点仅在 API 33+ 用 LocalOnlyHotspot（无互联网共享、不申请定位权限）。

## 4. 已识别的桌面文档冲突（实现时以源码为准）

| 冲突点 | 旧文档/记忆 | 现役源码/真相 | Android 文档采用 |
|---|---|---|---|
| 立体输出 SAR | AGENTS 简述「立体强拉末尾必须 setsar=1/2」 | 文件预设链（`command.rs` + `3ds-sbs.toml`）用 `setsar=1`；串流转码（`transcode.rs`）用 `setsar=1/2`（v1.0.3 反转） | 区分链路分别采用（05 §4.2、06 §4.2） |
| 3D 立体元数据 | 旧 DEV「`-stereo_mode` 选项已废/无元数据」 | 文件转换 `-metadata:s:v:0 stereo_mode=left_right/...`（matroska muxer 转原生 StereoMode 元素）；`-stereo_mode` 不是 muxer 选项 | 文件立体注入 `-metadata:s:v:0 stereo_mode`；串流用 x264 `frame-packing=3` SEI |
| 在线中继架构 | `URL_RELAY.md` §3–§5 旧旁路；§13.1 写「不做任何自动检测」 | §13 队列合并；**v1.2 源码 `app.rs`/`worker.rs`/`stereodetect.rs` 已实装远程 Auto 条目内容检测（串行 worker、新鲜解析+headers/代理抽帧、写回仅 Auto、`remote_rv` 共享）**；桌面页面无线相关推荐入口（仅路由存在）；`online.rs` 旧注释仍存但 http.rs 已无 id 分流 | 07 按 §13 + 现役源码写；远程自动检测纳入 Android；相关推荐仅移植路由（无自造入口）；不实现旧旁路 |
| 3DS 播放页尺寸/文案 | AGENTS #207「立体必须高度优先、PLAY fixed、页面仅 ASCII 英文」 | `pages.rs` 在 `43e0eda`（2026-12-15）实测回退 `width:100%` + 普通流内按钮（800px 溢出被 320px 视口裁切、PLAY 消失）；文案实际含英日双语提示（`hint3d`/错误条），字幕标签含中文友好名；旧文档/注释未同步 | 06 §6/08 §9 按源码写：`width:100%` 不溢出；英文为主允许英日双语、禁简体中文 UI 与 dingbat；字幕语言标签按 `sub_label` 并注明豆腐风险 |
| 解析缓存与清理常量 | 旧注释/记忆「解析缓存 6h」「完成 30 分钟清」「弃用 5 分钟冻结」 | 源码 `http.rs` resolve_cache TTL **3600s（1h）**；`last_touch` 活跃窗 **90s**（3s 巡检）；完成品仅 8GiB 磁盘 LRU（扫描节流 300s），无 30min 定时清；在线 ephemeral TTL **15min**；`psp` 预设无 x264_params | 04/06/07 按源码写；测试注入时钟/容量；不再沿用旧常量 |
| 图片字幕/字体字号等 | 各处旧段落 | `presets/*.toml` 现役值（如 3ds-2d 字号 38、psvita 50、psp 24 等）；图片字幕码集含 `xsub` | 以 TOML/源码现值为准（04/05 表） |
| 预设路径校验 | 旧记忆「meta.id 禁纯点名」等近似描述 | `validate_path_fields`：id 只拒空/超 64/`/`/`\`/控制字符；纯点检查在 `output.subdir` 每成分；extension `[0-9a-zA-Z]` ≤8 | 04 §2.2 按源码写 |
| 预览管线 | DEV §6.7 自建 rawvideo/PCM | 桌面现状仍自建；Android 改用 Media3（平台更优） | Android 09/08 明确替换 |

## 5. 变更记录

| 日期 | 变更 |
|---|---|
| 2026-12-26 | 初版：基于桌面 v1.2.3（`src/` 约 3.9 万行、`AGENTS.md`、`docs/{DEV,LAN_STREAMING,URL_RELAY,STEREO_DETECT}.md`、`presets/*.toml`、测试名）编写 13 份文档 |
| 2026-12-26 | 回填已核对的 Android 后台执行规则（官方 FGS 变更/超时/类型/启动限制/Doze 资源表 + AOSP `Service.java` START_STICKY 注释）：更新 09 §3/§5/§12/§13、R-07/R-08、假设 12；记录本机 Android 工具链核对（03 §7.1、模拟器 ABI 说明） |
| 2026-12-26 | **文档审计修复**：按桌面现役源码（v1.2.3+HEAD）校正 3DS 播放页（`width:100%` 回退、英/日双语提示、`sub_label`）、远程 Auto 条目 3D 检测、解析缓存 TTL 1h/90s 门控窗/15min relay TTL/8GiB LRU、303 重定向/搜索 limit 8/相关推荐路由语义、URL 输入行 Proxy 面板、`xsub` 图片字幕、预设校验规则、双输入音频映射与外挂字幕索引；统一任务号 `S0-xx`、`interrupted` 状态、`lan_server` 降级保留标志；修正 README 功能数与 00/01/02/03/04/05/06/07/08/09/10/11/12 的一致性问题 |
| 2026-12-26 | **VPN/热点能力核对（本机 SDK 36.1 源码）**：补充 09 §10（VpnService 入站本地可达/分应用出网、地址枚举排除 tun、普通热点第三方不可开关/不可读凭证、API33+ LocalOnlyHotspot 可开启并读取 SSID/密码/API26–32 需定位权限故仅系统设置引导、`TetheringManager` 需 `TETHER_PRIVILEGED`）；新增 E-28（功能总数 139：P0 92/P1 41/P2 6）并同步 01/06/08/09/10/11/12/OQ-16/假设 15 |
| 2026-12-26 | **热点检测能力补正**：普通热点状态无公共 API（`isWifiApEnabled/getWifiApState/registerSoftApCallback` 为 `@SystemApi`，tether 广播 hidden）；自身 LOHS 状态准确；API 36+ 公共 `TetheringManager.registerTetheringEventCallback`/`onTetheredInterfacesChanged(Set<TetheringInterface>)` 可作增强；全版本仅接口名/网段启发式提示“可能”，不显示虚假已开启状态；同步 09 §10.2/§12/§13、08 §5、01 E-28、10 §6、12 R-27 |
| （待） | M0 完成后回填各风险实测结果、R-01/02/03/04/05 关闭结论、03 §5 解析器选择、09 [spike] 定稿、11 工期修正 |
