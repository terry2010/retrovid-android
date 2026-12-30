package com.terry2010.retrovid.i18n

import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat

data class I18nEntry(
    val en: String,
    val zh: String,
    val ja: String,
)

/** English canonical keys with full zh/ja translations; placeholders use "{}". */
object I18n {
    val entries: Map<String, I18nEntry> =
        mapOf(
            "nav_home" to I18nEntry("Queue", "队列", "キュー"),
            "nav_stream" to I18nEntry("Stream", "串流", "配信"),
            "nav_settings" to I18nEntry("Settings", "设置", "設定"),
            "app_tagline" to I18nEntry("Convert, stream and relay videos for retro handhelds", "为掌机转换、串流与中继视频", "レトロ携帯機向けに動画を変換・配信・リレー"),
            "default_preset" to I18nEntry("Default: {}", "默认：{}", "既定：{}"),
            "more" to I18nEntry("More", "更多", "その他"),
            "output_location" to I18nEntry("Output location: Movies/RetroVid", "输出位置：Movies/RetroVid", "出力先：Movies/RetroVid"),
            "url_hint" to I18nEntry("Paste YouTube / Bilibili link", "粘贴 YouTube / Bilibili 链接", "YouTube / Bilibili のリンクを貼り付け"),
            "paste_video_url" to I18nEntry("Paste video URL", "粘贴视频网址", "動画URLを貼り付け"),
            "paste_link" to I18nEntry("Paste link", "粘贴链接", "リンクを貼り付け"),
            "proxy" to I18nEntry("Proxy", "代理", "プロキシ"),
            "add" to I18nEntry("Add", "添加", "追加"),
            "add_videos" to I18nEntry("Add videos", "添加视频", "動画を追加"),
            "queue_title" to I18nEntry("Video queue ({})", "视频队列（{}）", "動画キュー（{}）"),
            "empty_title" to I18nEntry("Add videos, or share them from another app", "添加视频，或从其他 App 分享过来", "動画を追加するか、他のアプリから共有してください"),
            "empty_paste" to I18nEntry("Paste online link", "粘贴在线链接", "オンラインリンクを貼り付け"),
            "start_all" to I18nEntry("Start all", "开始转换", "すべて開始"),
            "start" to I18nEntry("Convert", "转换", "変換"),
            "more_options" to I18nEntry("More options", "更多选项", "その他のオプション"),
            "paste" to I18nEntry("Paste", "粘贴", "貼り付け"),
            "play" to I18nEntry("Play", "播放", "再生"),
            "pause" to I18nEntry("Pause", "暂停", "一時停止"),
            "rewind_5" to I18nEntry("Back 5 seconds", "快退 5 秒", "5 秒戻る"),
            "forward_5" to I18nEntry("Forward 5 seconds", "快进 5 秒", "5 秒進む"),
            "detail_title" to I18nEntry("Details", "详情", "詳細"),
            "remove_confirm_body" to
                I18nEntry(
                    "Remove this item from the queue? Published output files are kept.",
                    "从队列移除此任务？已发布的输出文件会保留。",
                    "キューからこの項目を削除しますか？公開済みの出力ファイルは保持されます。",
                ),
            "cancel" to I18nEntry("Cancel", "取消", "キャンセル"),
            "clear_finished" to I18nEntry("Clear finished", "清除已完成", "完了済みを削除"),
            "stop" to I18nEntry("Stop", "停止", "停止"),
            "remove" to I18nEntry("Remove", "移除", "削除"),
            "retry" to I18nEntry("Retry", "重试", "再試行"),
            "open" to I18nEntry("Open", "打开", "開く"),
            "share" to I18nEntry("Share", "分享", "共有"),
            "back" to I18nEntry("Back", "返回", "戻る"),
            "close" to I18nEntry("Close", "关闭", "閉じる"),
            "save" to I18nEntry("Save", "保存", "保存"),
            "delete" to I18nEntry("Delete", "删除", "削除"),
            "ok" to I18nEntry("OK", "确定", "OK"),
            "later" to I18nEntry("Later", "稍后", "後で"),
            "skip_version" to I18nEntry("Skip this version", "跳过此版本", "このバージョンをスキップ"),
            "upgrade_now" to I18nEntry("Upgrade now", "立即升级", "今すぐ更新"),
            "status_queued" to I18nEntry("Queued", "队列中", "待機中"),
            "status_running" to I18nEntry("Converting", "转换中", "変換中"),
            "status_done" to I18nEntry("Done", "完成", "完了"),
            "status_failed" to I18nEntry("Failed", "失败", "失敗"),
            "status_cancelled" to I18nEntry("Cancelled", "已取消", "キャンセル済み"),
            "interrupted" to I18nEntry("Interrupted (can resume)", "已中断（可继续）", "中断されました（再開可能）"),
            "demo_badge" to I18nEntry("DEMO", "试转", "DEMO"),
            "remaining" to I18nEntry("Remaining ~{}", "剩余 ~{}", "残り ~{}"),
            "card_format_chain" to I18nEntry("{} -> {}", "{} -> {}", "{} -> {}"),
            "card_format_arrow" to I18nEntry("to", "至", "→"),
            "clear_input" to I18nEntry("Clear", "清空", "クリア"),
            "card_audio" to I18nEntry("Audio: {}", "音频：{}", "音声：{}"),
            "card_subtitle" to I18nEntry("Subtitles: {}", "字幕：{}", "字幕：{}"),
            "card_audio_auto" to I18nEntry("Auto", "自动", "自動"),
            "card_none" to I18nEntry("None", "无", "なし"),
            "sub_platform_short" to I18nEntry("Platform", "平台", "プラットフォーム"),
            "auto_input_wrap" to I18nEntry("Auto ({})", "自动（{}）", "自動（{}）"),
            "detecting" to I18nEntry("detecting…", "检测中…", "検出中…"),
            "output_mono2d" to I18nEntry("2D (mono)", "2D（单眼）", "2D（単眼）"),
            "fmt_2d" to I18nEntry("2D", "2D", "2D"),
            "fmt_3d_sbs" to I18nEntry("3D SBS", "3D SBS", "3D SBS"),
            "fmt_3d_sbs_reversed" to I18nEntry("3D SBS (reversed)", "3D SBS（反序）", "3D SBS（反転）"),
            "fmt_3d_hsbs" to I18nEntry("3D HSBS", "3D HSBS", "3D HSBS"),
            "fmt_3d_hsbs_reversed" to I18nEntry("3D HSBS (reversed)", "3D HSBS（反序）", "3D HSBS（反転）"),
            "fmt_3d_ou" to I18nEntry("3D OU", "3D OU", "3D OU"),
            "fmt_3d_ou_reversed" to I18nEntry("3D OU (reversed)", "3D OU（反序）", "3D OU（反転）"),
            "fmt_3d_hou" to I18nEntry("3D HOU", "3D HOU", "3D HOU"),
            "fmt_3d_hou_reversed" to I18nEntry("3D HOU (reversed)", "3D HOU（反序）", "3D HOU（反転）"),
            "fmt_3d_red_cyan" to I18nEntry("3D Red-Cyan", "3D 红青", "3D 赤青"),
            "fmt_3d_red_blue" to I18nEntry("3D Red-Blue", "3D 红蓝", "3D 赤青（RB）"),
            "fmt_3d_red_green" to I18nEntry("3D Red-Green", "3D 红绿", "3D 赤緑"),
            "fmt_3d_interlaced_rows" to I18nEntry("3D Interlaced (rows)", "3D 交错（行）", "3D インターレース（行）"),
            "fmt_3d_interlaced_cols" to I18nEntry("3D Interlaced (columns)", "3D 交错（列）", "3D インターレース（列）"),
            "outfmt_2d" to I18nEntry("2D", "2D", "2D"),
            "outfmt_sbs" to I18nEntry("SBS", "SBS", "SBS"),
            "outfmt_sbs_reversed" to I18nEntry("SBS (reversed)", "SBS（反序）", "SBS（反転）"),
            "outfmt_hsbs" to I18nEntry("HSBS", "HSBS", "HSBS"),
            "outfmt_hsbs_reversed" to I18nEntry("HSBS (reversed)", "HSBS（反序）", "HSBS（反転）"),
            "outfmt_ou" to I18nEntry("OU", "OU", "OU"),
            "outfmt_ou_reversed" to I18nEntry("OU (reversed)", "OU（反序）", "OU（反転）"),
            "outfmt_hou" to I18nEntry("HOU", "HOU", "HOU"),
            "outfmt_hou_reversed" to I18nEntry("HOU (reversed)", "HOU（反序）", "HOU（反転）"),
            "outfmt_red_cyan" to I18nEntry("Red-Cyan", "红青", "赤青"),
            "outfmt_red_blue" to I18nEntry("Red-Blue", "红蓝", "赤青（RB）"),
            "outfmt_red_green" to I18nEntry("Red-Green", "红绿", "赤緑"),
            "outfmt_interlaced_rows" to I18nEntry("Interlaced (rows)", "交错（行）", "インターレース（行）"),
            "outfmt_interlaced_cols" to I18nEntry("Interlaced (columns)", "交错（列）", "インターレース（列）"),
            "auto_to" to I18nEntry("Auto-detected ({})", "自动识别（{}）", "自動検出（{}）"),
            "detected_2d" to I18nEntry("2D", "2D", "2D"),
            "detected_sbs" to I18nEntry("SBS 3D", "SBS 3D", "SBS 3D"),
            "detected_sbs_reversed" to I18nEntry("SBS 3D (reversed)", "SBS 3D（反序）", "SBS 3D（反転）"),
            "detected_hsbs" to I18nEntry("HSBS 3D", "HSBS 3D", "HSBS 3D"),
            "detected_hsbs_reversed" to I18nEntry("HSBS 3D (reversed)", "HSBS 3D（反序）", "HSBS 3D（反転）"),
            "detected_ou" to I18nEntry("OU 3D", "OU 3D", "OU 3D"),
            "detected_ou_reversed" to I18nEntry("OU 3D (reversed)", "OU 3D（反序）", "OU 3D（反転）"),
            "detected_hou" to I18nEntry("HOU 3D", "HOU 3D", "HOU 3D"),
            "detected_hou_reversed" to I18nEntry("HOU 3D (reversed)", "HOU 3D（反序）", "HOU 3D（反転）"),
            "detected_red_cyan" to I18nEntry("Red-Cyan 3D", "红青 3D", "赤青 3D"),
            "detected_red_blue" to I18nEntry("Red-Blue 3D", "红蓝 3D", "赤青（RB）3D"),
            "detected_red_green" to I18nEntry("Red-Green 3D", "红绿 3D", "赤緑 3D"),
            "detected_interlaced_rows" to I18nEntry("Interlaced 3D (rows)", "交错 3D（行）", "インターレース 3D（行）"),
            "detected_interlaced_cols" to I18nEntry("Interlaced 3D (columns)", "交错 3D（列）", "インターレース 3D（列）"),
            "subtitle_none" to I18nEntry("Subtitles: none", "字幕 无", "字幕なし"),
            "detail_input" to I18nEntry("Input", "输入", "入力"),
            "detail_input_removed" to I18nEntry(
                "Input copy was removed after conversion. Test conversion is available before full conversion.",
                "转换完成后已清理输入副本；测试转换请在转换前使用。",
                "変換完了後に変換元コピーは削除されました。テスト変換は変換前にお使いください。",
            ),
            "detail_output" to I18nEntry("Output", "输出", "出力"),
            "detail_preset" to I18nEntry("Output preset", "输出预设", "出力プリセット"),
            "detail_manage_presets" to I18nEntry("Manage presets…", "管理预设…", "プリセット管理…"),
            "detail_estimate" to I18nEntry("Estimate ~{}", "预估 ~{}", "推定 ~{}"),
            "detail_3d_input" to I18nEntry("3D input format", "3D 输入格式", "3D 入力形式"),
            "detail_3d_output" to I18nEntry("Output 3D format", "输出 3D 格式", "出力 3D 形式"),
            "detail_3d_warning" to I18nEntry("Warning: anaglyph → SBS output is grayscale", "⚠ 红蓝→SBS 输出为灰度", "⚠ アナグリフ→SBS 出力はグレースケール"),
            "detail_input_format_section" to I18nEntry("Original video format", "原视频格式", "元動画の形式"),
            "detail_input_format_help" to
                I18nEntry(
                    "Auto-detection wrong? Select the correct original format manually. Manual selection overrides auto-detection.",
                    "自动识别不准？可在下方手动选择原视频格式；手动选择优先于自动识别。",
                    "自動検出が正しくない場合は、下で元動画の形式を手動選択してください。手動設定が優先されます。",
                ),
            "detail_auto_option" to I18nEntry("Auto-detect (current: {})", "自动识别（当前：{}）", "自動検出（現在：{}）"),
            "detail_auto_pending_option" to I18nEntry("Auto-detect (detecting…)", "自动识别（检测中…）", "自動検出（検出中…）"),
            "detail_input_manual_status" to I18nEntry("Manual: {}", "手动指定：{}", "手動指定：{}"),
            "detail_input_auto_status" to I18nEntry("Auto-detected: {} ({})", "自动识别：{}（{}）", "自動検出：{}（{}）"),
            "detail_input_auto_pending_status" to I18nEntry("Auto-detect: detecting…", "自动识别：检测中…", "自動検出：検出中…"),
            "detect_source_pixel" to I18nEntry("pixel analysis", "像素检测", "画素解析"),
            "detect_source_metadata" to I18nEntry("metadata", "元数据", "メタデータ"),
            "detect_source_filename" to I18nEntry("filename", "文件名", "ファイル名"),
            "detect_source_auto" to I18nEntry("auto", "自动", "自動"),
            "detail_redetect_auto" to I18nEntry("Re-detect automatically", "重新自动识别", "自動検出をやり直す"),
            "detail_output_format_section" to I18nEntry("Output format", "输出格式", "出力形式"),
            "detail_output_current" to I18nEntry("Effective output: {}", "当前输出格式：{}", "現在の出力形式：{}"),
            "detail_output_auto_follow" to I18nEntry("Follows the output preset", "跟随输出预设", "出力プリセットに追従"),
            "detail_output_manual" to I18nEntry("Manual override", "手动指定", "手動指定"),
            "detail_output_restore_auto" to I18nEntry("Restore preset default", "恢复预设默认", "プリセット既定に戻す"),
            "detail_output_pending" to
                I18nEntry(
                    "Waiting for input format detection… (a 2D source stays 2D)",
                    "等待识别原视频格式…（2D 原片保持 2D）",
                    "元動画の形式を検出中です…（2D は 2D のまま）",
                ),
            "detail_output_fixed_2d" to
                I18nEntry(
                    "2D source stays 2D; 3D conversion is not forced.",
                    "原视频为 2D，将保持 2D 输出，不会强制转换为 3D。",
                    "2D 動画は 2D のまま出力します（3D へ強制変換しません）。",
                ),
            "detail_output_fixed_by_preset" to
                I18nEntry(
                    "This preset outputs 2D; stereo sources extract the left eye.",
                    "当前预设为 2D 输出：立体原片将自动提取左眼。",
                    "このプリセットは 2D 出力です。立体映像は左目を抽出します。",
                ),
            "detail_output_use_convert" to
                I18nEntry(
                    "To convert to another 3D layout, choose the 3D Format Converter preset.",
                    "如需转换到其他 3D 布局，请选择「3D Format Converter」预设。",
                    "別の 3D レイアウトに変換するには「3D Format Converter」プリセットを選択してください。",
                ),
            "detail_output_select_help" to
                I18nEntry(
                    "Only formats supported by this preset are listed. Selecting one saves a manual override.",
                    "仅列出当前预设支持的输出格式；选择后会保存为手动覆盖。",
                    "このプリセットで対応する形式のみ表示しています。選択すると手動指定として保存されます。",
                ),
            "detail_output_convert_help" to
                I18nEntry(
                    "3D Format Converter supports all output layouts.",
                    "3D 格式转换预设可选择任意目标 3D 格式。",
                    "3D 形式変換プリセットでは任意の 3D 出力形式を選択できます。",
                ),
            "detail_output_mono_hint" to
                I18nEntry(
                    "2D output keeps the left eye only.",
                    "已选择 2D 输出：仅保留左眼画面。",
                    "2D 出力は左目のみを使用します。",
                ),
            "detail_mono_hint" to
                I18nEntry(
                    "Mono2D extracts a single eye for 2D handheld screens",
                    "单眼平面（Mono2D）用于无 3D 屏的 PSP / PS Vita",
                    "Mono2D は 2D 画面向けに片目を抽出します",
                ),
            "detail_audio" to I18nEntry("Audio track", "音轨", "音声トラック"),
            "audio_default" to I18nEntry("Default (first track)", "默认（首轨）", "既定（先頭）"),
            "detail_subtitles" to I18nEntry("Subtitles", "字幕", "字幕"),
            "sub_source" to I18nEntry("Subtitle source", "字幕源", "字幕ソース"),
            "sub_mode" to I18nEntry("Subtitle mode", "字幕模式", "字幕モード"),
            "sub_mode_default" to I18nEntry("Default (preset: {})", "默认（预设：{}）", "既定（プリセット：{}）"),
            "sub_mode_burn" to I18nEntry("Burn into video", "烧录进画面", "映像に焼き込み"),
            "sub_mode_mux" to I18nEntry("Mux soft track", "封装软字幕", "ソフト字幕を格納"),
            "sub_external_file" to I18nEntry("External file…", "外部文件…", "外部ファイル…"),
            "sub_platform" to I18nEntry("Platform subtitles (download)", "平台字幕（下载）", "プラットフォーム字幕（ダウンロード）"),
            "sub_platform_loading" to I18nEntry("Downloading subtitles…", "字幕下载中…", "字幕をダウンロード中…"),
            "sub_platform_none" to I18nEntry("No subtitles available for this video", "该视频暂无可用字幕", "この動画に利用可能な字幕はありません"),
            "sub_platform_failed" to I18nEntry("Subtitle download failed", "字幕下载失败", "字幕のダウンロードに失敗しました"),
            "sub_image_warning" to
                I18nEntry(
                    "Image subtitles (PGS/VobSub) cannot be burned or shown as text",
                    "⚠ 图片字幕（PGS/VobSub）不支持烧录/显示",
                    "⚠ 画像字幕（PGS/VobSub）は焼き込み/テキスト表示できません",
                ),
            "sub_size" to I18nEntry("Size", "字号", "サイズ"),
            "sub_margin" to I18nEntry("Margin", "边距", "余白"),
            "sub_bold" to I18nEntry("Bold", "粗体", "太字"),
            "sub_primary_color" to I18nEntry("Text color", "文字色", "文字色"),
            "sub_outline_color" to I18nEntry("Outline color", "描边色", "縁取り色"),
            "sub_outline" to I18nEntry("Outline", "描边", "縁取り"),
            "sub_style_preset" to I18nEntry("Style preset", "样式预设", "スタイルプリセット"),
            "sub_new_style" to I18nEntry("New style", "新建样式", "新規スタイル"),
            "sub_style_name" to I18nEntry("Style name", "样式名称", "スタイル名"),
            "sub_depth" to I18nEntry("Depth", "深度", "深度"),
            "sub_depth_hint" to I18nEntry("Suggest 0..+4; ±8 exceeds fusible range", "建议 0~+4；超 ±8 不可融像", "推奨 0〜+4、±8 超は融像不可"),
            "sub_restore_default" to I18nEntry("Restore default", "恢复默认", "既定に戻す"),
            "detail_streaming" to I18nEntry("Streaming (display only)", "串流（仅显示）", "配信（表示のみ）"),
            "stream_remote_link" to I18nEntry("Copy page link", "复制页面链接", "ページリンクをコピー"),
            "detail_open_site" to I18nEntry("Open {}", "打开 {}", "{} を開く"),
            "detail_open_source_page" to I18nEntry("Open video page", "打开视频页面", "動画ページを開く"),
            "detail_copy_url" to I18nEntry("Copy URL", "复制网址", "URL をコピー"),
            "stream_local_info" to
                I18nEntry(
                    "Source: SAF copy in app inbox (use the share sheet to export)",
                    "来源：应用暂存的 SAF 副本（导出请用分享）",
                    "ソース：アプリ内の SAF コピー（書き出しは共有を使用）",
                ),
            "action_convert" to I18nEntry("Full convert", "完整转换", "フル変換"),
            "action_test10" to I18nEntry("Test 10s", "Test 10s", "Test 10s"),
            "action_test_page" to I18nEntry("Test conversion…", "测试转换…", "テスト変換…"),
            "action_open_output" to I18nEntry("Open output", "打开输出", "出力を開く"),
            "open_folder" to I18nEntry("Open folder", "打开文件夹", "フォルダーを開く"),
            "play_video" to I18nEntry("Play video", "用视频播放器播放", "動画プレーヤーで再生"),
            "error_no_file_manager" to
                I18nEntry("No file manager available", "未找到系统文件管理器", "ファイルマネージャーが見つかりません"),
            "error_no_video_player" to
                I18nEntry("No installed video player found", "未找到已安装的视频播放器", "インストール済みの動画プレーヤーが見つかりません"),
            "probe_refresh" to I18nEntry("Re-probe", "重新探测", "再プローブ"),
            "probe_failed" to I18nEntry("Probe failed", "探测失败", "プローブ失敗"),
            "detect_manual" to I18nEntry("Manual", "手动", "手動"),
            "detect_redetect" to I18nEntry("Re-detect", "重测", "再検出"),
            "detect_restore_auto" to I18nEntry("Restore auto", "恢复自动", "自動に戻す"),
            "error_invalid_url" to
                I18nEntry("Only YouTube and Bilibili links are supported", "仅支持 YouTube / Bilibili 链接", "YouTube と Bilibili のリンクのみ対応"),
            "error_resolve_failed" to I18nEntry("Resolve failed: {}", "解析失败：{}", "解析失敗：{}"),
            "error_network" to
                I18nEntry("Network error. Check connection or proxy settings", "网络失败，请检查网络或代理设置", "ネットワークエラー。接続またはプロキシ設定を確認してください"),
            "error_video_unavailable" to I18nEntry("Video not found or unavailable", "视频不存在或不可用", "動画が見つからないか利用できません"),
            "error_region_age" to I18nEntry("This video is region or age restricted", "该视频受地区或年龄限制", "この動画は地域または年齢制限があります"),
            "error_verification_required" to
                I18nEntry(
                    "YouTube requires sign-in or verification for this video",
                    "YouTube 要求登录或人机验证后才能解析此视频",
                    "この動画の取得には YouTube のログインまたは認証が必要です",
                ),
            "resolving" to I18nEntry("Resolving…", "解析中…", "解析中…"),
            "error_space" to I18nEntry("Not enough storage space", "存储空间不足", "空き容量が不足しています"),
            "error_no_output" to I18nEntry("Output not found", "输出不存在", "出力が見つかりません"),
            "proxy_title" to I18nEntry("Site proxy", "分站代理", "サイト別プロキシ"),
            "proxy_auto" to I18nEntry("Auto", "自动", "自動"),
            "proxy_direct" to I18nEntry("Direct", "直连", "直接"),
            "proxy_custom" to I18nEntry("Custom", "自定义", "カスタム"),
            "proxy_url_invalid" to
                I18nEntry(
                    "Invalid proxy URL (use http://host:port or socks5://host:port)",
                    "代理 URL 非法（http://host:port 或 socks5://host:port）",
                    "プロキシ URL が不正です（http://host:port または socks5://host:port）",
                ),
            "yes_no_yes" to I18nEntry("Yes", "是", "はい"),
            "no" to I18nEntry("No", "否", "いいえ"),
            "test_title" to I18nEntry("Test conversion", "测试转换", "テスト変換"),
            "test_original" to I18nEntry("Original", "原片", "元動画"),
            "test_result" to I18nEntry("Result", "成品", "結果"),
            "test_not_yet" to I18nEntry("Not tested yet", "尚未测试", "まだテストしていません"),
            "test_start" to I18nEntry("Test start", "测试起点", "テスト開始位置"),
            "test_duration" to I18nEntry("Duration", "时长", "長さ"),
            "test_custom" to I18nEntry("Custom", "自定义", "カスタム"),
            "test_seconds" to I18nEntry("seconds", "秒", "秒"),
            "test_start_btn" to I18nEntry("Start test conversion", "开始测试转换", "テスト変換を開始"),
            "test_save_share" to I18nEntry("Save / share", "另存为/分享", "保存/共有"),
            "test_preview_loading" to
                I18nEntry("Loading original preview…", "正在加载原片…", "元動画を読み込み中…"),
            "test_preview_failed" to
                I18nEntry("Failed to load original preview", "原片预览加载失败", "元動画プレビューの読み込みに失敗しました"),
            "test_online_preview_info" to
                I18nEntry(
                    "Original preview for online entries starts after download during test conversion",
                    "在线条目的原片预览在测试转换下载后可用",
                    "オンライン項目の元動画プレビューはテスト変換のダウンロード後に利用できます",
                ),
            "test_saved" to I18nEntry("Saved to Movies/RetroVid/Test", "已保存到 Movies/RetroVid/Test", "Movies/RetroVid/Test に保存しました"),
            "test_save_failed" to I18nEntry("Save failed", "保存失败", "保存に失敗しました"),
            "test_cancel_confirm" to I18nEntry("Cancel running test conversion?", "取消正在运行的测试转换？", "実行中のテスト変換をキャンセルしますか？"),
            "test_unsupported_preview" to
                I18nEntry("Preview unavailable for this format — conversion still works", "此格式暂不支持预览，仍可转换", "この形式はプレビュー非対応です（変換は可能）"),
            "stream_toggle_stop" to I18nEntry("Stop streaming", "停止串流", "配信を停止"),
            "stream_server" to I18nEntry("Server", "服务器", "サーバー"),
            "stream_running" to I18nEntry("Running", "运行中", "稼働中"),
            "stream_stopped" to I18nEntry("Stopped", "已停止", "停止中"),
            "stream_start_server" to I18nEntry("Start server", "启动服务器", "サーバー開始"),
            "stream_start_hint" to
                I18nEntry(
                    "Start the server to show the QR code and address",
                    "启动服务器后显示二维码和地址",
                    "サーバーを開始すると QR コードとアドレスが表示されます",
                ),
            "stream_stop_server" to I18nEntry("Stop server", "停止服务器", "サーバー停止"),
            "stream_copy_address" to I18nEntry("Copy address", "复制地址", "アドレスをコピー"),
            "stream_no_address" to
                I18nEntry(
                    "No Wi-Fi/hotspot address detected. Connect to Wi-Fi or enable personal hotspot.",
                    "未检测到 WiFi/热点地址，请连接 WiFi 或开启个人热点。",
                    "Wi-Fi/ホットスポットのアドレスが検出されません。Wi-Fi に接続するかテザリングを有効にしてください。",
                ),
            "stream_hotspot_ip" to I18nEntry("Hotspot IP", "热点 IP", "ホットスポット IP"),
            "stream_wifi_ip" to I18nEntry("Wi-Fi IP", "WiFi IP", "Wi-Fi IP"),
            "stream_other_ip" to I18nEntry("Other IP", "其他 IP", "その他 IP"),
            "stream_ip_not_detected" to I18nEntry("Not detected", "未检测到", "検出されません"),
            "stream_qr_content" to I18nEntry("QR content: {}", "二维码内容：{}", "QR の内容：{}"),
            "stream_qr_address" to I18nEntry("QR address", "二维码地址", "QR アドレス"),
            "stream_instructions_title" to I18nEntry("How to connect", "使用说明", "接続方法"),
            "stream_step1_title" to I18nEntry("1. Connect to the same network", "1. 连接同一网络", "1. 同じネットワークに接続"),
            "stream_step1_desc" to
                I18nEntry(
                    "Connect this phone and your handheld to the same Wi-Fi. When outside, turn on this phone's personal hotspot and connect the handheld to it.",
                    "手机与掌机连接同一 WiFi；外出时打开手机个人热点并让掌机连接。",
                    "スマートフォンと携帯機を同じ Wi-Fi に接続します。外出時はスマートフォンのテザリングを有効にして携帯機を接続してください。",
                ),
            "stream_step2_title" to I18nEntry("2. Scan the QR code or enter the address", "2. 扫码或输入地址", "2. QR をスキャンするかアドレスを入力"),
            "stream_step2_desc" to
                I18nEntry(
                    "Scan the QR code with the 3DS camera, or open the address above in the handheld browser.",
                    "用掌机相机扫描上方二维码，或在掌机浏览器打开上方地址。",
                    "携帯機のカメラで QR コードをスキャンするか、上のアドレスをブラウザで開きます。",
                ),
            "stream_clients_title" to I18nEntry("Supported handhelds", "支持的掌机", "対応携帯機"),
            "stream_client_3ds" to I18nEntry("Nintendo 3DS: camera QR scan or Internet Browser", "3DS：相机扫码或内置浏览器", "Nintendo 3DS：カメラで QR スキャンまたはブラウザ"),
            "stream_client_vita" to I18nEntry("PS Vita: Browser / NetStream", "PS Vita：浏览器 / NetStream", "PS Vita：ブラウザ / NetStream"),
            "stream_client_psp" to I18nEntry("PSP: Tilefinch browser", "PSP：Tilefinch 浏览器", "PSP：Tilefinch ブラウザ"),
            "stream_instructions" to
                I18nEntry(
                    "3DS: scan QR or open the address in Browser · PS Vita: Browser/NetStream · PSP: Tilefinch · Same Wi-Fi required; use your phone's personal hotspot when outside.",
                    "3DS：相机扫 QR 或浏览器输入地址；PS Vita：浏览器/NetStream；PSP：Tilefinch；需同一 WiFi，出门可用手机个人热点。",
                    "3DS：QR をスキャンまたはブラウザで開く／PS Vita：ブラウザ/NetStream／PSP：Tilefinch。同じ Wi-Fi に接続し、外出時はスマートフォンのテザリングを利用。",
                ),
            "stream_connect_card" to I18nEntry("Connect your handheld", "让掌机连上", "携帯機を接続"),
            "stream_step1" to
                I18nEntry(
                    "1. Hotspot: turn on your phone's personal hotspot and connect the handheld to it",
                    "① 热点：开启手机个人热点，让掌机连接该热点",
                    "① ホットスポット：スマートフォンのテザリングを有効にし、携帯機を接続",
                ),
            "stream_step2" to
                I18nEntry(
                    "2. Scan the URL QR code or enter the address",
                    "② 回来扫下方 URL QR / 输入地址",
                    "② URL QR をスキャンするかアドレスを入力",
                ),
            "hotspot_open_settings" to
                I18nEntry("Open personal hotspot settings", "打开系统个人热点设置", "システムのテザリング設定を開く"),
            "hotspot_launch" to I18nEntry("Start hotspot", "启动手机热点", "テザリングを開始"),
            "hotspot_settings_unavailable" to
                I18nEntry("Unable to open hotspot settings", "无法打开系统热点设置", "ホットスポット設定を開けません"),
            "vpn_warning" to
                I18nEntry(
                    "VPN detected: streaming to the handheld via local address is unaffected; online resolve needs RetroVid to go through VPN or an in-app proxy",
                    "检测到 VPN：3DS 访问本机地址不受影响；在线解析需 RetroVid 经 VPN 或 App 内代理",
                    "VPN を検出：携帯機からのローカルアクセスは影響を受けません。オンライン解析には RetroVid が VPN またはアプリ内プロキシ経由で通信する必要があります",
                ),
            "stream_now_playing" to I18nEntry("Now Playing ({})", "Now Playing（{}）", "再生中（{}）"),
            "stream_nothing_playing" to I18nEntry("Nothing playing", "暂无正在播放", "再生中の項目はありません"),
            "stream_diag" to I18nEntry("Diagnostics", "诊断", "診断"),
            "stream_diag_toggle" to I18nEntry("Diagnostics page / beacon", "诊断页与信标", "診断ページ・ビーコン"),
            "stream_view_log" to I18nEntry("View log", "查看日志", "ログを表示"),
            "stream_share_log" to I18nEntry("Share log", "分享日志", "ログを共有"),
            "session_transcoding" to I18nEntry("Transcoding", "转码中", "変換中"),
            "session_done" to I18nEntry("Done", "已完成", "完了"),
            "session_frozen" to I18nEntry("Frozen", "已冻结", "一時停止"),
            "session_failed" to I18nEntry("Failed", "失败", "失敗"),
            "session_last_seg" to I18nEntry("last seg {}", "最近分片 {}", "最終セグメント {}"),
            "stream_stop_confirm" to I18nEntry("Stop the server? Active streams will end.", "停止服务器？活动串流将结束。", "サーバーを停止しますか？再生中の配信は終了します。"),
            "settings_general" to I18nEntry("General", "通用", "一般"),
            "settings_language" to I18nEntry("Language", "语言", "言語"),
            "lang_auto" to I18nEntry("Follow system", "跟随系统", "システムに従う"),
            "lang_en" to I18nEntry("English", "English", "English"),
            "lang_zh" to I18nEntry("简体中文", "简体中文", "简体中文"),
            "lang_ja" to I18nEntry("日本語", "日本語", "日本語"),
            "settings_theme" to I18nEntry("Theme", "主题", "テーマ"),
            "theme_system" to I18nEntry("Follow system", "跟随系统", "システムに従う"),
            "theme_dark" to I18nEntry("Dark", "深色", "ダーク"),
            "theme_light" to I18nEntry("Light", "浅色", "ライト"),
            "settings_conversion" to I18nEntry("Conversion", "转换", "変換"),
            "settings_default_preset" to I18nEntry("Default preset", "默认预设", "既定のプリセット"),
            "settings_default_output" to I18nEntry("Default output", "默认输出", "既定の出力"),
            "settings_output" to I18nEntry("Output location", "输出位置", "出力先"),
            "settings_output_desc" to
                I18nEntry(
                    "Movies/RetroVid (visible in file managers and via USB)",
                    "Movies/RetroVid（可被文件管理器/USB 访问）",
                    "Movies/RetroVid（ファイルマネージャや USB から参照可能）",
                ),
            "settings_presets" to I18nEntry("Preset manager", "预设管理", "プリセット管理"),
            "settings_clear_stream_cache" to I18nEntry("Clear stream cache ({})", "清理串流缓存（{}）", "配信キャッシュを削除（{}）"),
            "settings_lan" to I18nEntry("LAN streaming", "局域网串流", "LAN 配信"),
            "settings_port" to I18nEntry("Port (1024-65535)", "端口（1024-65535）", "ポート（1024-65535）"),
            "settings_port_invalid" to
                I18nEntry("Port must be between 1024 and 65535", "端口需在 1024–65535 之间", "ポートは 1024〜65535 の範囲で入力してください"),
            "settings_port_restart_hint" to
                I18nEntry("Restart the server to apply a new port while running", "运行中修改端口需重启服务器生效", "稼働中のポート変更はサーバー再起動後に反映されます"),
            "settings_online" to I18nEntry("Online video", "在线视频", "オンライン動画"),
            "settings_proxy_youtube" to I18nEntry("YouTube proxy", "YouTube 代理", "YouTube プロキシ"),
            "settings_proxy_bilibili" to I18nEntry("Bilibili proxy", "Bilibili 代理", "Bilibili プロキシ"),
            "settings_proxy_hint" to
                I18nEntry(
                    "Edit YouTube / Bilibili proxy settings here",
                    "在此设置 YouTube / Bilibili 代理",
                    "ここで YouTube / Bilibili のプロキシを設定",
                ),
            "settings_quick_terms" to I18nEntry("Quick search terms", "快捷搜索词", "クイック検索語"),
            "settings_quick_terms_youtube" to
                I18nEntry("YouTube quick terms (one per line)", "YouTube 快捷词（每行一词）", "YouTube クイック語（1 行に 1 語）"),
            "settings_quick_terms_bilibili" to
                I18nEntry("Bilibili quick terms (one per line)", "Bilibili 快捷词（每行一词）", "Bilibili クイック語（1 行に 1 語）"),
            "settings_updates" to I18nEntry("Updates", "更新", "更新"),
            "settings_check_update" to I18nEntry("Check for updates", "检查更新", "更新を確認"),
            "settings_last_check" to I18nEntry("Last check: {}", "上次检查：{}", "前回確認：{}"),
            "settings_never" to I18nEntry("never", "从未", "未確認"),
            "settings_up_to_date" to I18nEntry("You are up to date", "已是最新版本", "最新です"),
            "settings_checking" to I18nEntry("Checking…", "检查中…", "確認中…"),
            "settings_skip_version" to I18nEntry("Skipped version: {}", "已跳过版本：{}", "スキップ中のバージョン：{}"),
            "settings_about" to I18nEntry("About", "关于", "情報"),
            "settings_version" to I18nEntry("Version {} ({})", "版本 {}（{}）", "バージョン {}（{}）"),
            "settings_resolver" to I18nEntry("Resolver: {}", "解析器：{}", "リゾルバ：{}"),
            "settings_ffmpeg" to I18nEntry("FFmpeg: {}", "FFmpeg：{}", "FFmpeg：{}"),
            "settings_license" to I18nEntry("License & NOTICE", "许可与 NOTICE", "ライセンスと NOTICE"),
            "settings_license_text" to
                I18nEntry(
                    "App: Apache-2.0. Bundled FFmpeg/x264 are GPL; libass/freetype/harfbuzz/fontconfig/fribidi/zimg/libvorbis/libogg/zlib under their respective licenses. Source: github.com/terry2010/retrovid-android",
                    "应用本体 Apache-2.0；捆绑的 FFmpeg/x264 为 GPL，libass/freetype/harfbuzz/fontconfig/fribidi/zimg/libvorbis/libogg/zlib 遵循各自许可。源码：github.com/terry2010/retrovid-android",
                    "アプリ本体 Apache-2.0。同梱の FFmpeg/x264 は GPL、libass/freetype/harfbuzz/fontconfig/fribidi/zimg/libvorbis/libogg/zlib は各ライセンスに従います。ソース：github.com/terry2010/retrovid-android",
                ),
            "settings_privacy" to I18nEntry("Privacy", "隐私", "プライバシー"),
            "settings_privacy_text" to
                I18nEntry(
                    "No telemetry. Update check sends only version, OS, arch, system language and a stable install ID derived from Android ID by one-way hash (signed); the raw Android ID is never sent. Reinstalling on the same device keeps the ID.",
                    "无遥测。更新检查仅上报版本、系统、架构、系统语言与安装 ID（由设备 Android ID 经单向哈希派生并签名），不会上传原始 Android ID；同一设备卸载重装后安装 ID 不变。",
                    "テレメトリはありません。更新確認はバージョン・OS・アーキテクチャ・言語と、端末の Android ID を一方向ハッシュで派生したインストール ID のみを署名付きで送信します。元の Android ID は送信されず、同じ端末では再インストールしても ID は変わりません。",
                ),
            "settings_diagnostics" to I18nEntry("Logs & diagnostics", "日志与诊断", "ログと診断"),
            "settings_crash_logs" to I18nEntry("Crash logs", "崩溃日志", "クラッシュログ"),
            "settings_no_crash" to I18nEntry("No crash logs", "无崩溃记录", "クラッシュログはありません"),
            "settings_crash_found" to
                I18nEntry("A previous crash was recorded and can be shared from Logs", "上次崩溃已记录，可在日志页分享", "前回のクラッシュが記録されました。ログ画面から共有できます"),
            "settings_battery" to I18nEntry("Background / battery", "电池与后台", "バッテリーとバックグラウンド"),
            "settings_battery_text" to
                I18nEntry(
                    "Allow background activity and disable battery optimization for RetroVid on OEMs (Xiaomi/Huawei/OPPO/vivo/Samsung) so locked-screen streaming keeps running.",
                    "小米/华为/OPPO/vivo/三星等机型请允许后台运行并关闭电池优化，保证锁屏串流不中断。",
                    "画面ロック中の配信を維持するため、Xiaomi/Huawei/OPPO/vivo/Samsung などでバックグラウンド実行を許可しバッテリー最適化を無効にしてください。",
                ),
            "settings_open_battery_settings" to I18nEntry("Open app settings", "打开应用设置", "アプリ設定を開く"),
            "settings_notifications_denied" to
                I18nEntry(
                    "Notifications permission denied. Long tasks still run; grant it in system settings to see progress.",
                    "通知权限被拒绝。长任务仍可运行；可在系统设置授权以显示进度。",
                    "通知権限が拒否されています。処理は継続しますが、進行状況表示にはシステム設定で許可してください。",
                ),
            "settings_retry_notifications" to I18nEntry("Grant notifications", "授权通知", "通知を許可"),
            "settings_logs_title" to I18nEntry("Logs", "日志", "ログ"),
            "settings_preset_builtin" to I18nEntry("Built-in", "内置", "組み込み"),
            "settings_preset_user" to I18nEntry("User", "用户", "ユーザー"),
            "settings_preset_import" to I18nEntry("Import TOML…", "导入 TOML…", "TOML をインポート…"),
            "settings_preset_import_ok" to I18nEntry("Imported preset: {}", "已导入预设：{}", "プリセットをインポートしました：{}"),
            "settings_preset_import_failed" to I18nEntry("Import failed: {}", "导入失败：{}", "インポート失敗：{}"),
            "settings_preset_export" to I18nEntry("Share", "分享", "共有"),
            "settings_preset_delete" to I18nEntry("Delete user preset", "删除用户预设", "ユーザープリセットを削除"),
            "settings_preset_delete_confirm" to
                I18nEntry(
                    "Delete this user preset?",
                    "删除这个用户预设？",
                    "このユーザープリセットを削除しますか？",
                ),
            "settings_preset_details" to I18nEntry("View details", "查看详情", "詳細を表示"),
            "update_new_version" to I18nEntry("New version {} (current {})", "发现新版本 {}（当前 {}）", "新しいバージョン {}（現在 {}）"),
            "update_downloading" to I18nEntry("Downloading APK… {}%", "正在下载 APK… {}%", "APK をダウンロード中… {}%"),
            "update_verifying" to I18nEntry("Verifying and preparing installer…", "校验并准备安装器…", "検証してインストーラを準備中…"),
            "update_open_browser" to I18nEntry("Open in browser", "浏览器打开", "ブラウザで開く"),
            "update_install_permission" to
                I18nEntry(
                    "Allow installing unknown apps for RetroVid, then return and retry",
                    "请允许 RetroVid 安装未知应用后返回重试",
                    "RetroVid に不明なアプリのインストールを許可してから再試行してください",
                ),
            "update_install_permission_btn" to I18nEntry("Open install permission settings", "打开安装权限设置", "インストール権限設定を開く"),
            "update_failed" to I18nEntry("Update failed: {}", "更新失败：{}", "更新失敗：{}"),
            "update_play_channel" to
                I18nEntry(
                    "This build updates through the app store. Open the release page for details.",
                    "此版本通过应用商店更新，可在发布页查看详情。",
                    "このビルドはアプリストア経由で更新されます。詳細はリリースページをご覧ください。",
                ),
            "update_sha_mismatch" to I18nEntry("Downloaded APK checksum mismatch — deleted", "APK 校验失败，已删除", "APK のチェックサム不一致のため削除しました"),
            "permission_notifications_title" to I18nEntry("Allow notifications?", "允许通知？", "通知を許可しますか？"),
            "permission_notifications_text" to
                I18nEntry(
                    "Conversion progress and the streaming server use a persistent notification. You can decline and still use the app.",
                    "转换进度与串流服务需要常驻通知。拒绝也可继续使用。",
                    "変換の進行状況と配信サーバーは常駐通知を使用します。拒否してもアプリは利用できます。",
                ),
            "url_pasted" to I18nEntry("Pasted from clipboard", "已从剪贴板粘贴", "クリップボードから貼り付けました"),
            "copied" to I18nEntry("Copied", "已复制", "コピーしました"),
            "undo" to I18nEntry("Undo", "撤销", "元に戻す"),
            "added_jobs" to I18nEntry("Added {} file(s)", "已添加 {} 个文件", "{} 件のファイルを追加しました"),
            "import_failed" to I18nEntry("Import failed: {}", "导入失败：{}", "インポート失敗：{}"),
            "select_subtitle" to I18nEntry("Select subtitle file", "选择字幕文件", "字幕ファイルを選択"),
            "probe_loading" to I18nEntry("Probing…", "探测中…", "プローブ中…"),
            "live_direct" to I18nEntry("Direct play", "直发", "直接再生"),
            "live_transcode" to I18nEntry("Live transcode", "实时转码", "ライブ変換"),
            "unavailable" to I18nEntry("unavailable", "不可用", "利用不可"),
            "ok_caps" to I18nEntry("OK", "确定", "OK"),
            "list_separator" to I18nEntry(", ", "，", "、"),
            "settings_exit" to I18nEntry("Exit RetroVid (stop server & tasks)", "退出 RetroVid（停止服务与任务）", "RetroVid を終了（サーバーとタスクを停止）"),
        )

    fun keys(): Set<String> = entries.keys

    fun resolveLang(
        setting: String,
        systemLang: String,
    ): String =
        when (setting) {
            "en", "zh", "ja" -> setting
            else ->
                when {
                    systemLang.lowercase().startsWith("zh") -> "zh"
                    systemLang.lowercase().startsWith("ja") -> "ja"
                    else -> "en"
                }
        }

    /** Primary host language code (ISO 639-1/2, lowercase), independent of UI language setting. */
    fun hostLang(systemLang: String): String {
        val primary = systemLang.trim().lowercase().replace('_', '-').substringBefore('-').substringBefore('.')
        return if (primary.length in 2..3 && primary.all { it in 'a'..'z' } && primary != "und") {
            primary
        } else {
            "en"
        }
    }

    fun tr(
        lang: String,
        key: String,
        vararg args: Any?,
    ): String {
        val e = entries[key] ?: return key
        val raw =
            when (lang) {
                "zh" -> e.zh
                "ja" -> e.ja
                else -> e.en
            }
        var out = raw
        for (a in args) {
            val idx = out.indexOf("{}")
            if (idx < 0) break
            out = out.substring(0, idx) + (a?.toString() ?: "") + out.substring(idx + 2)
        }
        return out
    }

    fun check(): List<String> {
        val problems = ArrayList<String>()
        for ((k, e) in entries) {
            if (e.en.isBlank() || e.zh.isBlank() || e.ja.isBlank()) problems.add("$k: blank translation")
            val ce = Regex("\\{\\}").findAll(e.en).count()
            val cz = Regex("\\{\\}").findAll(e.zh).count()
            val cj = Regex("\\{\\}").findAll(e.ja).count()
            if (ce != cz || ce != cj) problems.add("$k: placeholder count mismatch")
        }
        return problems
    }

    fun stereoInLabel(
        lang: String,
        fmt: Input3DFormat,
    ): String = translate(lang, "stereo_in_${fmt.key}").let { if (it == "stereo_in_${fmt.key}") fmt.label else it }

    fun cardInputFormatLabel(
        lang: String,
        fmt: Input3DFormat,
    ): String =
        translate(
            lang,
            when (fmt) {
                Input3DFormat.AUTO -> "stereo_in_auto"
                Input3DFormat.FLAT_2D -> "fmt_2d"
                Input3DFormat.SBS -> "fmt_3d_sbs"
                Input3DFormat.SBS_REVERSED -> "fmt_3d_sbs_reversed"
                Input3DFormat.SBS_HALF -> "fmt_3d_hsbs"
                Input3DFormat.SBS_HALF_REVERSED -> "fmt_3d_hsbs_reversed"
                Input3DFormat.OU -> "fmt_3d_ou"
                Input3DFormat.OU_REVERSED -> "fmt_3d_ou_reversed"
                Input3DFormat.OU_HALF -> "fmt_3d_hou"
                Input3DFormat.OU_HALF_REVERSED -> "fmt_3d_hou_reversed"
                Input3DFormat.ANAGLYPH_RED_CYAN -> "fmt_3d_red_cyan"
                Input3DFormat.ANAGLYPH_RED_BLUE -> "fmt_3d_red_blue"
                Input3DFormat.ANAGLYPH_RED_GREEN -> "fmt_3d_red_green"
                Input3DFormat.INTERLEAVE_ROWS -> "fmt_3d_interlaced_rows"
                Input3DFormat.INTERLEAVE_COLS -> "fmt_3d_interlaced_cols"
            },
        )

    fun autoInputLabel(
        lang: String,
        fmt: Input3DFormat?,
    ): String {
        val detail = fmt?.let { cardInputFormatLabel(lang, it) } ?: translate(lang, "detecting")
        return translate(lang, "auto_input_wrap", detail)
    }

    fun outputTargetLabel(
        lang: String,
        presetName: String,
        fmt: Output3DFormat,
    ): String {
        val prefix = presetName.substringBefore(" (").trim().ifEmpty { "3DS" }
        return "$prefix ${cardOutputFormatLabel(lang, fmt)}"
    }

    fun detectSourceLabel(
        lang: String,
        source: String?,
    ): String =
        translate(
            lang,
            when (source) {
                "pixel" -> "detect_source_pixel"
                "metadata" -> "detect_source_metadata"
                "filename" -> "detect_source_filename"
                else -> "detect_source_auto"
            },
        )

    fun cardOutputFormatLabel(
        lang: String,
        fmt: Output3DFormat,
    ): String =
        translate(
            lang,
            when (fmt) {
                Output3DFormat.AUTO, Output3DFormat.MONO2D -> "outfmt_2d"
                Output3DFormat.SBS -> "outfmt_sbs"
                Output3DFormat.SBS_REVERSED -> "outfmt_sbs_reversed"
                Output3DFormat.SBS_HALF -> "outfmt_hsbs"
                Output3DFormat.SBS_HALF_REVERSED -> "outfmt_hsbs_reversed"
                Output3DFormat.OU -> "outfmt_ou"
                Output3DFormat.OU_REVERSED -> "outfmt_ou_reversed"
                Output3DFormat.OU_HALF -> "outfmt_hou"
                Output3DFormat.OU_HALF_REVERSED -> "outfmt_hou_reversed"
                Output3DFormat.ANAGLYPH_RED_CYAN -> "outfmt_red_cyan"
                Output3DFormat.ANAGLYPH_GREEN_MAGENTA -> "outfmt_red_green"
                Output3DFormat.ANAGLYPH_AMBER_BLUE -> "outfmt_red_blue"
                Output3DFormat.INTERLEAVE_ROWS -> "outfmt_interlaced_rows"
                Output3DFormat.INTERLEAVE_COLS -> "outfmt_interlaced_cols"
            },
        )

    fun detected3dLabel(
        lang: String,
        fmt: Input3DFormat,
    ): String =
        translate(
            lang,
            when (fmt) {
                Input3DFormat.AUTO -> "stereo_in_auto"
                Input3DFormat.FLAT_2D -> "detected_2d"
                Input3DFormat.SBS -> "detected_sbs"
                Input3DFormat.SBS_REVERSED -> "detected_sbs_reversed"
                Input3DFormat.SBS_HALF -> "detected_hsbs"
                Input3DFormat.SBS_HALF_REVERSED -> "detected_hsbs_reversed"
                Input3DFormat.OU -> "detected_ou"
                Input3DFormat.OU_REVERSED -> "detected_ou_reversed"
                Input3DFormat.OU_HALF -> "detected_hou"
                Input3DFormat.OU_HALF_REVERSED -> "detected_hou_reversed"
                Input3DFormat.ANAGLYPH_RED_CYAN -> "detected_red_cyan"
                Input3DFormat.ANAGLYPH_RED_BLUE -> "detected_red_blue"
                Input3DFormat.ANAGLYPH_RED_GREEN -> "detected_red_green"
                Input3DFormat.INTERLEAVE_ROWS -> "detected_interlaced_rows"
                Input3DFormat.INTERLEAVE_COLS -> "detected_interlaced_cols"
            },
        )

    fun output3dLabel(
        lang: String,
        fmt: Output3DFormat,
    ): String =
        translate(
            lang,
            when (fmt) {
                Output3DFormat.AUTO -> "stereo_out_auto"
                Output3DFormat.SBS -> "detected_sbs"
                Output3DFormat.SBS_REVERSED -> "detected_sbs_reversed"
                Output3DFormat.SBS_HALF -> "detected_hsbs"
                Output3DFormat.SBS_HALF_REVERSED -> "detected_hsbs_reversed"
                Output3DFormat.OU -> "detected_ou"
                Output3DFormat.OU_REVERSED -> "detected_ou_reversed"
                Output3DFormat.OU_HALF -> "detected_hou"
                Output3DFormat.OU_HALF_REVERSED -> "detected_hou_reversed"
                Output3DFormat.MONO2D -> "output_mono2d"
                Output3DFormat.ANAGLYPH_RED_CYAN -> "stereo_out_anaglyph_red_cyan"
                Output3DFormat.ANAGLYPH_GREEN_MAGENTA -> "stereo_out_anaglyph_green_magenta"
                Output3DFormat.ANAGLYPH_AMBER_BLUE -> "stereo_out_anaglyph_amber_blue"
                Output3DFormat.INTERLEAVE_ROWS -> "stereo_out_interleave_rows"
                Output3DFormat.INTERLEAVE_COLS -> "stereo_out_interleave_cols"
            },
        )

    fun stereoOutLabel(
        lang: String,
        fmt: Output3DFormat,
    ): String = translate(lang, "stereo_out_${fmt.key}").let { if (it == "stereo_out_${fmt.key}") fmt.label else it }

    // Additional stereo labels registered programmatically into the same table.
    private val stereoEntries: Map<String, I18nEntry> =
        buildMap {
            fun add(
                key: String,
                en: String,
                zh: String,
                ja: String,
            ) {
                put(key, I18nEntry(en, zh, ja))
            }
            add("stereo_in_auto", "Auto", "自动", "自動")
            add("stereo_in_flat2d", "2D (flat)", "普通平面", "2D（フラット）")
            add("stereo_in_sbs", "SBS", "左右", "左右")
            add("stereo_in_sbs_reversed", "SBS Reversed", "左右反序", "左右反転")
            add("stereo_in_sbs_half", "HSBS", "左右半幅", "左右ハーフ")
            add("stereo_in_sbs_half_reversed", "HSBS Reversed", "左右半幅反序", "左右ハーフ反転")
            add("stereo_in_ou", "OU", "上下", "上下")
            add("stereo_in_ou_reversed", "OU Reversed", "上下反序", "上下反転")
            add("stereo_in_ou_half", "HOU", "上下半高", "上下ハーフ")
            add("stereo_in_ou_half_reversed", "HOU Reversed", "上下半高反序", "上下ハーフ反転")
            add("stereo_in_anaglyph_red_cyan", "Red-Cyan", "红青", "赤青")
            add("stereo_in_anaglyph_red_blue", "Red-Blue", "红蓝", "赤青（RB）")
            add("stereo_in_anaglyph_red_green", "Red-Green", "红绿", "赤緑")
            add("stereo_in_interleave_rows", "Interlaced rows", "行交错", "行インターレース")
            add("stereo_in_interleave_cols", "Interlaced cols", "列交错", "列インターレース")
            add("stereo_out_auto", "Auto", "自动", "自動")
            add("stereo_out_sbs", "SBS", "左右", "左右")
            add("stereo_out_sbs_reversed", "SBS Reversed", "左右反序", "左右反転")
            add("stereo_out_sbs_half", "HSBS", "左右半幅", "左右ハーフ")
            add("stereo_out_sbs_half_reversed", "HSBS Reversed", "左右半幅反序", "左右ハーフ反転")
            add("stereo_out_ou", "OU", "上下", "上下")
            add("stereo_out_ou_reversed", "OU Reversed", "上下反序", "上下反転")
            add("stereo_out_ou_half", "HOU", "上下半高", "上下ハーフ")
            add("stereo_out_ou_half_reversed", "HOU Reversed", "上下半高反序", "上下ハーフ反転")
            add("stereo_out_mono2d", "2D (mono)", "单眼平面", "2D（単眼）")
            add("stereo_out_anaglyph_red_cyan", "Red-Cyan glasses", "红青眼镜", "赤青メガネ")
            add("stereo_out_anaglyph_green_magenta", "Green-Magenta glasses", "绿品红眼镜", "緑マゼンタメガネ")
            add("stereo_out_anaglyph_amber_blue", "Amber-Blue glasses", "琥珀蓝眼镜", "アンバー青メガネ")
            add("stereo_out_interleave_rows", "Interlaced rows", "行交错", "行インターレース")
            add("stereo_out_interleave_cols", "Interlaced cols", "列交错", "列インターレース")
        }

    private val all: Map<String, I18nEntry> = entries + stereoEntries

    fun lookup(key: String): I18nEntry? = all[key]

    fun translate(
        lang: String,
        key: String,
        vararg args: Any?,
    ): String {
        val e = all[key] ?: return key
        val raw =
            when (lang) {
                "zh" -> e.zh
                "ja" -> e.ja
                else -> e.en
            }
        var out = raw
        for (a in args) {
            val idx = out.indexOf("{}")
            if (idx < 0) break
            out = out.substring(0, idx) + (a?.toString() ?: "") + out.substring(idx + 2)
        }
        return out
    }

    fun fullCheck(): List<String> {
        val problems = ArrayList<String>(check())
        for ((k, e) in stereoEntries) {
            if (e.en.isBlank() || e.zh.isBlank() || e.ja.isBlank()) problems.add("$k: blank translation")
        }
        return problems
    }
}
