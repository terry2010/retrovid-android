#!/bin/bash
# 安卓发版后推送版本元数据到更新检查 API（zhuikan-api /retrovid/android/v1/publish）
# 用法: publish_update_api.sh <tag> <dist_dir>
# 需要 env: PUSH_TOKEN（与 VPS ZK_RETROVID_PUBLISH_TOKEN 一致）
# 未配置 token / 推送失败均不阻塞发布——客户端对 API 不可达按无新版处理。
set -uo pipefail

TAG="${1:?usage: publish_update_api.sh <tag> <dist_dir>}"
DIST="${2:?need dist dir}"
API="${RETROVID_UPDATE_API:-https://api-site.zhuikan.com/retrovid/android/v1/publish}"
VERSION="${TAG#v}"

[ -n "${PUSH_TOKEN:-}" ] || { echo "PUSH_TOKEN 未配置——跳过（不阻塞发布）"; exit 0; }

# 资产 sha256 汇总（只收 APK；sideload + play 都上行，由客户端过滤 play 变体）
assets_json=$(python3 - "$DIST" << 'PYEOF'
import hashlib, json, os, sys
out = {}
dist = sys.argv[1]
for root, _dirs, files in os.walk(dist):
    for name in sorted(files):
        if name.endswith(".apk"):
            h = hashlib.sha256()
            with open(os.path.join(root, name), "rb") as fh:
                for chunk in iter(lambda: fh.read(1 << 20), b""):
                    h.update(chunk)
            out[name] = h.hexdigest()
print(json.dumps(out))
PYEOF
)

# 升级公告提取：支持桌面同款 marker 与安卓 release-notes 的 `## English/简体中文/日本語`
# 章节；去掉安装说明子段，三语进 notes_i18n，en 作为 legacy notes。
notes_i18n_json="{}"
notes_legacy=""
notes_file="release-notes/${TAG}.md"
if [ -f "$notes_file" ]; then
  if notes_i18n_json=$(python3 - "$notes_file" << 'PYEOF'
import json, re, sys
path = sys.argv[1]
try:
    body = open(path, encoding="utf-8").read()
except OSError:
    print("{}")
    raise SystemExit(0)
out = {}
for lang in ("en", "zh", "ja"):
    m = re.search(
        r"<!--\s*announcement:%s:start\s*-->(.*?)<!--\s*announcement:%s:end\s*-->"
        % (lang, lang), body, re.DOTALL)
    if m and m.group(1).strip():
        out[lang] = m.group(1).strip()
if not out:
    headings = {
        "en": ("## English", "# English"),
        "zh": ("## 简体中文", "## 中文", "# 简体中文", "# 中文"),
        "ja": ("## 日本語", "# 日本語"),
    }
    for lang, pats in headings.items():
        for heading in pats:
            idx = body.find(heading)
            if idx < 0:
                continue
            rest = body[idx + len(heading):]
            m = re.search(
                r"\n##\s+(?:English|简体中文|中文|日本語)\b|"
                r"\n###\s+(?:Install|安装|インストール)\b", rest)
            section = (rest[:m.start()] if m else rest).strip()
            if section:
                out[lang] = section
            break
out = {k: v[:1600] for k, v in out.items() if v}
print(json.dumps(out, ensure_ascii=False))
PYEOF
  ); then
    notes_legacy=$(python3 -c 'import json,sys; d=json.loads(sys.argv[1]); print(d.get("en") or (next(iter(d.values())) if d else ""))' "$notes_i18n_json")
    echo "==> 升级公告已提取（三语结构化 $(printf '%s' "$notes_i18n_json" | wc -c | tr -d ' ') 字节）"
  else
    echo "::warning::公告提取失败——按无公告发布（不阻塞）"
    notes_i18n_json="{}"
  fi
else
  echo "::warning::$notes_file 不存在——按无公告发布（不阻塞）"
fi

payload=$(python3 - "$VERSION" "$TAG" "$assets_json" "$notes_legacy" "$notes_i18n_json" << 'PYEOF'
import json, sys
version, tag = sys.argv[1], sys.argv[2]
assets, notes, notes_i18n = json.loads(sys.argv[3]), sys.argv[4], json.loads(sys.argv[5])
print(json.dumps({
    "version": version,
    "url": f"https://github.com/terry2010/retrovid-android/releases/tag/{tag}",
    "notes": notes,
    "notes_i18n": notes_i18n,
    "assets": assets,
}, ensure_ascii=False))
PYEOF
)

echo "==> 推送安卓版本 $VERSION 到更新 API"
code=$(curl -sS -o /tmp/retrovid-android-push-resp.json -w "%{http_code}" \
  -X POST "$API" \
  -H "Authorization: Bearer $PUSH_TOKEN" \
  -H "Content-Type: application/json" \
  --max-time 20 \
  -d "$payload") || code="000"
if [ "$code" = "200" ]; then
  echo "✅ 安卓更新 API 已发布: $(cat /tmp/retrovid-android-push-resp.json)"
else
  echo "::warning::安卓更新 API 推送失败 HTTP $code——不阻塞发布（客户端按无新版处理）"
fi
exit 0
