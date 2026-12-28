package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.stream.DeviceKind
import com.terry2010.retrovid.model.Site

data class RenderRow(
    val id: Long,
    val name: String,
    val playerUrl: String,
    val badge: String = "HD",
    val convertingPct: Int? = null,
)

data class SubTrack(
    val url: String,
    val label: String,
    val srclang: String,
)

data class PlayerUpgrade(
    val livestatUrl: String,
    val jumpbarUrl: String,
    val playlistUrl: String,
)

data class OnlineRow(
    val id: Long,
    val title: String,
    val duration: String,
    val uploader: String,
)

object PageRenderer {
    const val PLAY_TRI =
        "<span style=\"display:inline-block;width:0;height:0;border-style:solid;" +
            "border-width:5px 0 5px 9px;border-color:transparent transparent transparent currentColor;" +
            "vertical-align:middle;margin-right:3px\"></span>"

    fun esc(s: String): String =
        s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    fun escJs(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '\'' -> sb.append("\\'")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '<' -> sb.append("\\x3c")
                '>' -> sb.append("\\x3e")
                '\u2028' -> sb.append("\\u2028")
                '\u2029' -> sb.append("\\u2029")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun urlenc(s: String): String {
        val sb = StringBuilder(s.length)
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' ||
                ch in 'a'..'z' ||
                ch in '0'..'9' ||
                ch == '-' ||
                ch == '_' ||
                ch == '.' ||
                ch == '~' ||
                ch == '/'
            ) {
                sb.append(ch)
            } else {
                sb.append("%%%02X".format(c))
            }
        }
        return sb.toString()
    }

    fun siteLabel(site: Site): String =
        when (site) {
            Site.YOUTUBE -> "YouTube"
            Site.BILIBILI -> "bilibili"
        }

    fun siteBadge(site: Site): String =
        when (site) {
            Site.YOUTUBE -> "Y"
            Site.BILIBILI -> "B"
        }

    fun siteBadgeColor(site: Site): String =
        when (site) {
            Site.YOUTUBE -> "#c00"
            Site.BILIBILI -> "#f69"
        }

    private fun rowHtml(
        r: RenderRow,
        dev: DeviceKind,
        pspMinimal: Boolean,
    ): String {
        val name = esc(r.name)
        val url = esc(r.playerUrl)
        val pct = r.convertingPct
        val link =
            if (pct != null) {
                "<span>$PLAY_TRI $name <small>$pct%</small></span>"
            } else if (pspMinimal) {
                "<div><a href=\"$url\">$PLAY_TRI $name</a> <small>${esc(r.badge)}</small></div>"
            } else {
                "<div style=\"padding:8px 4px\"><a href=\"$url\" style=\"color:#8cf;text-decoration:none;" +
                    "display:block;padding:10px;background:#222;border-radius:8px;font-size:18px\">$PLAY_TRI $name</a> " +
                    "<small style=\"color:#888\">${esc(r.badge)}</small></div>"
            }
        return link
    }

    fun index(
        dev: DeviceKind,
        rows: List<RenderRow>,
        serverUrl: String,
    ): String {
        val head =
            "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<title>RetroVid</title></head><body style=\"margin:8px;font-family:sans-serif;background:#111;color:#eee\">"
        val body = StringBuilder()
        if (dev == DeviceKind.PSP) {
            body.append("<b>RetroVid</b><hr>")
            for (r in rows) body.append(rowHtml(r, dev, true))
            if (rows.isEmpty()) body.append("<p>No videos yet.</p>")
        } else {
            body.append("<h3 style=\"margin:4px 0\">RetroVid <small style=\"color:#888\">${dev.label}</small></h3>")
            for (r in rows) body.append(rowHtml(r, dev, false))
            if (rows.isEmpty()) {
                body.append("<p style=\"color:#888\">Drag videos into the RetroVid stream window.</p>")
            }
            body.append("<hr><div style=\"font-size:12px;color:#777\">manual: ")
            for (d in listOf(DeviceKind.N3DS, DeviceKind.VITA, DeviceKind.PSP)) {
                body.append("<a style=\"color:#69f\" href=\"$serverUrl/${d.key}\">${d.key}</a> ")
            }
            body.append("</div>")
        }
        if (dev != DeviceKind.PSP) {
            body.append(onlineSection())
        }
        body.append("<div style=\"font-size:12px;padding:4px 0\"><a style=\"color:#8a8\" href=\"/diag\">diag</a></div>")
        return head + body + "</body></html>"
    }

    fun indexManual(
        dev: DeviceKind,
        rows: List<RenderRow>,
    ): String = index(dev, rows, "")

    private fun onlineSection(): String {
        val sb = StringBuilder("<hr><div style=\"padding:6px 0\"><b>Online</b> ")
        for (site in listOf(Site.YOUTUBE, Site.BILIBILI)) {
            sb.append(
                "<a href=\"/online/${site.key}\" style=\"text-decoration:none\">" +
                    "<span style=\"display:inline-block;background:${siteBadgeColor(site)};color:#fff;font-weight:bold;" +
                    "width:22px;height:22px;line-height:22px;text-align:center;border-radius:4px;margin:0 2px\">" +
                    "${siteBadge(site)}</span>" +
                    "<span style=\"color:#69f;font-size:13px\">${siteLabel(site)}</span></a> ",
            )
        }
        sb.append("</div>")
        return sb.toString()
    }

    fun player(
        name: String,
        srcUrl: String,
        dev: DeviceKind,
        subtitleTrack: SubTrack?,
        upgrade: PlayerUpgrade?,
        stereo: Boolean,
        jumps: List<Pair<String, Int>>,
        tailHtml: String = "",
        nameHref: String = srcUrl,
    ): String {
        val nameE = esc(name)
        val src = esc(srcUrl)
        val srcJs = escJs(srcUrl)
        val onclick = if (dev == DeviceKind.VITA) " onclick=\"this.play()\"" else ""
        val track =
            subtitleTrack?.let {
                "<track kind=\"subtitles\" src=\"${esc(it.url)}\" srclang=\"${esc(it.srclang)}\" label=\"${esc(it.label)}\" default>"
            } ?: ""
        val subwatch =
            if (track.isEmpty()) {
                "<script>(function(){var pid=location.pathname.split('/').pop();" +
                    "setInterval(function(){try{var x=new XMLHttpRequest();" +
                    "x.open('GET','/substatus/'+pid,true);x.onreadystatechange=function(){" +
                    "if(x.readyState==4&&x.responseText.charAt(0)=='1'){" +
                    "if(document.getElementById('subhint'))return;" +
                    "var a=document.createElement('a');a.id='subhint';a.href='#';" +
                    "a.style.cssText='display:block;padding:10px;margin:6px 0;background:#532;color:#fd8;font-size:14px;text-align:center;text-decoration:none';" +
                    "a.innerHTML='Subtitle added - tap here to enable';" +
                    "a.onclick=function(){location.reload();return false;};" +
                    "document.body.insertBefore(a,document.body.firstChild);}};x.send(null);}catch(e){}},8000);})();</script>"
            } else {
                ""
            }
        val vstyle = "width:100%;background:#000"
        val btnstyle = "font-size:22px;padding:14px 28px;width:100%"
        val video =
            "$subwatch<video id=\"v\" controls autoplay$onclick style=\"$vstyle\" src=\"$src\">$track</video>" +
                "<div style=\"padding:8px\"><button style=\"$btnstyle\" " +
                "onclick=\"var v=document.getElementById('v');v.play();this.style.display='none'\">$PLAY_TRI PLAY</button></div>" +
                "<script>(function(){var v=document.getElementById('v');if(!v)return;" +
                "function beacon(m){try{var x=new XMLHttpRequest();x.open('GET','/diag/log?m='+encodeURIComponent(m),true);x.send(null);}catch(e){}}" +
                "v.addEventListener('error',function(){var c=v.error?(v.error.code||0):-1;" +
                "beacon('player-error code='+c+' src=$srcJs');" +
                "var d=document.createElement('div');" +
                "d.style.cssText='padding:8px;background:#522;color:#faa;font-size:13px';" +
                "d.innerHTML='playback error code='+c+' — エラー発生 / error';" +
                "document.body.insertBefore(d,v.parentNode.nextSibling);},true);" +
                "v.addEventListener('stalled',function(){beacon('player-stalled src=$srcJs');},true);" +
                "v.addEventListener('loadedmetadata',function(){var r=v.getBoundingClientRect?v.getBoundingClientRect():{left:0,top:0,width:0,height:0};" +
                "beacon('viddim vw='+v.videoWidth+'x'+v.videoHeight+' cw='+v.clientWidth+'x'+v.clientHeight" +
                "+' r='+Math.round(r.width)+'x'+Math.round(r.height)+'@'+Math.round(r.left)+','+Math.round(r.top)" +
                "+' iw='+(window.innerWidth||0)+'x'+(window.innerHeight||0)" +
                "+' sw='+(screen.width||0)+'x'+(screen.height||0)" +
                "+' bsw='+(document.body?document.body.scrollWidth:0)+'x'+(document.body?document.body.scrollHeight:0)" +
                "+' dpr='+(window.devicePixelRatio||1)+' src=$srcJs');},true);})();</script>"
        val hint3d =
            if (stereo) {
                "<div style=\"padding:6px 8px;background:#223;color:#adf;font-size:12px\">" +
                    "3D video: if not auto-detected, tap 3D Display (bottom-right) &rarr; Side by Side<br>" +
                    "3D映像：自動検出されない場合は右下の 3D Display &rarr; Side by Side</div>"
            } else {
                ""
            }
        val upgradeJs =
            if (upgrade != null) {
                "<div id=\"tcbar\" style=\"padding:6px 8px;background:#332;color:#fd8;font-size:12px\">" +
                    "transcoding — full timeline; seeking ahead buffers until ready<br>" +
                    "変換中——全長シーク可、未変換部は追いつくまでバッファ</div>" +
                    "<script>(function(){var v=document.getElementById('v');if(!v)return;" +
                    "var PL='${escJs(upgrade.playlistUrl)}';var ST='${escJs(upgrade.livestatUrl)}';" +
                    "function fmtT(s){s=Math.floor(s);var h=Math.floor(s/3600),m=Math.floor((s%3600)/60),x=s%60;var mm=(x<10?'0':'')+x;if(h>0)return h+':'+(m<10?'0':'')+m+':'+mm;return m+':'+mm;}" +
                    "var loadedEnd=0,lastReload=0,doneSeen=false,lastUserSeek=0;" +
                    "v.addEventListener('loadedmetadata',function(){if(v.duration>0)loadedEnd=v.duration;},true);" +
                    "v.addEventListener('seeking',function(){lastUserSeek=Date.now();},true);" +
                    "function reloadAt(t){var now=Date.now();lastReload=now;var paused=v.paused;var once=false;" +
                    "var h=function(){if(once)return;once=true;v.removeEventListener('loadedmetadata',h,true);" +
                    "try{v.currentTime=Math.max(0,t);}catch(e){}if(!paused){try{v.play();}catch(e2){}}};" +
                    "v.addEventListener('loadedmetadata',h,true);" +
                    "var sep=PL.indexOf('?')>=0?'&':'?';v.src=PL+sep+'w='+Math.floor(now/1000);try{if(v.load)v.load();}catch(e3){}}" +
                    "window.jumpTo=function(t){if(v.duration&&t<v.duration-1){try{v.currentTime=t;}catch(e){}}else{reloadAt(t);}};" +
                    "function poll(){var x=new XMLHttpRequest();x.open('GET',ST,true);x.onreadystatechange=function(){" +
                    "if(x.readyState==4){if(x.status==200){var p=x.responseText.split('|');var prod=parseInt(p[0],10)||0;" +
                    "var dn=(p[1]=='1');var now=Date.now();var busy=(now-lastUserSeek)<8000;var bar=document.getElementById('tcbar');" +
                    "if(bar&&p.length>3){var tot=parseInt(p[3],10)||0;if(dn){bar.style.display='none';}" +
                    "else if(tot>0){bar.innerHTML='transcoding '+fmtT(prod)+' / '+fmtT(tot)+' — full timeline, seek freely<br>変換中 '+fmtT(prod)+' / '+fmtT(tot)+'——全長シーク可';}}" +
                    "if(dn&&!doneSeen&&!busy){doneSeen=true;reloadAt(v.currentTime||0);}}" +
                    "if(!doneSeen)setTimeout(poll,5000);}};x.send(null);}setTimeout(poll,5000);})();</script>"
            } else {
                ""
            }
        val jumpbarJs =
            if (upgrade != null) {
                "<script>(function(){function refresh(){var x=new XMLHttpRequest();" +
                    "x.open('GET','${escJs(upgrade.jumpbarUrl)}',true);" +
                    "x.onreadystatechange=function(){if(x.readyState==4&&x.status==200){" +
                    "var jb=document.getElementById('jumpbar');if(jb&&x.responseText.length>0)jb.innerHTML=x.responseText;}};" +
                    "x.send(null);setTimeout(refresh,5000);}setTimeout(refresh,5000);})();</script>"
            } else {
                ""
            }
        val jumpInner =
            if (jumps.size > 1) {
                val sb = StringBuilder("jump: ")
                for ((label, secs) in jumps) {
                    sb.append(
                        "<a style=\"color:#8cf;text-decoration:none;padding:4px 6px\" href=\"#\" " +
                            "onclick=\"jumpTo($secs);return false\">${esc(label)}</a> ",
                    )
                }
                sb.toString()
            } else {
                ""
            }
        val jumpBar = "<div id=\"jumpbar\" style=\"padding:6px 8px;font-size:13px\">$jumpInner</div>"
        val tail =
            if (tailHtml.isEmpty()) {
                "<div style=\"padding:8px\"><a style=\"color:#69f\" href=\"${esc(nameHref)}\">$nameE</a></div>"
            } else {
                tailHtml
            }
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>$nameE</title></head>" +
            "<body style=\"margin:0;background:#000\">$video$hint3d$upgradeJs$jumpbarJs$jumpBar" +
            "$tail</body></html>"
    }

    private fun onlineHead(title: String): String =
        "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>${esc(title)}</title></head>" +
            "<body style=\"margin:8px;font-family:sans-serif;background:#111;color:#eee\">"

    fun onlineRowsHtml(
        rows: List<OnlineRow>,
        linkTemplate: String,
    ): String {
        val sb = StringBuilder()
        for (r in rows) {
            val up = if (r.uploader.isEmpty()) "" else " — ${esc(r.uploader)}"
            sb.append(
                "<div style=\"padding:8px 4px;border-bottom:1px solid #333\">" +
                    "<a style=\"color:#8cf;text-decoration:none;font-size:15px\" href=\"${linkTemplate.replace("{}", r.id.toString())}\">" +
                    "$PLAY_TRI ${esc(r.title)}</a>" +
                    "<span style=\"color:#888;font-size:12px\"> ${esc(r.duration)}$up</span></div>",
            )
        }
        return sb.toString()
    }

    fun onlineSite(
        site: Site,
        resolverAvailable: Boolean,
        terms: List<String>,
        pinned: List<OnlineRow>,
    ): String {
        val label = siteLabel(site)
        val body = StringBuilder(onlineHead(label))
        body.append(
            "<div style=\"padding:4px 0\"><a style=\"color:#69f;font-size:12px\" href=\"/\">&lt;&lt; library</a></div>" +
                "<h4 style=\"margin:6px 0\"><span style=\"display:inline-block;background:${siteBadgeColor(
                    site,
                )};color:#fff;font-weight:bold;" +
                "width:20px;height:20px;line-height:20px;text-align:center;border-radius:4px\">${siteBadge(site)}</span> $label</h4>",
        )
        if (!resolverAvailable) {
            body.append(
                "<div style=\"background:#422;color:#faa;padding:8px;font-size:13px\">yt-dlp missing — online playback unavailable</div>",
            )
        }
        body.append(
            "<form action=\"/online/${site.key}/search\" method=\"get\" style=\"margin:8px 0\">" +
                "<input type=\"text\" name=\"q\" size=\"18\" style=\"font-size:16px;padding:4px\">" +
                "<input type=\"submit\" value=\"Go\" style=\"font-size:16px;padding:4px 10px\"></form>",
        )
        if (terms.isNotEmpty()) {
            body.append("<div style=\"padding:4px 0;font-size:13px;color:#888\">quick: ")
            for (t in terms) {
                body.append(
                    "<a style=\"color:#8cf;text-decoration:none;padding:3px 6px\" " +
                        "href=\"/online/${site.key}/search?q=${urlenc(t)}\">${esc(t)}</a> ",
                )
            }
            body.append("</div>")
        }
        if (pinned.isNotEmpty()) {
            body.append("<div style=\"padding:6px 0;color:#888;font-size:13px\">— pushed —</div>")
            body.append(onlineRowsHtml(pinned, "/player/{}"))
        } else {
            body.append("<div style=\"padding:8px 0;color:#666;font-size:13px\">push videos from the RetroVid stream panel</div>")
        }
        body.append("</body></html>")
        return body.toString()
    }

    fun onlineResults(
        site: Site,
        query: String,
        rows: List<OnlineRow>,
        error: String? = null,
    ): String {
        val body = StringBuilder(onlineHead("results"))
        body.append(
            "<div style=\"padding:4px 0\"><a style=\"color:#69f;font-size:12px\" href=\"/online/${site.key}\">" +
                "&lt;&lt; ${site.key}</a></div>",
        )
        if (query != "related") {
            body.append(
                "<form action=\"/online/${site.key}/search\" method=\"get\" style=\"margin:6px 0\">" +
                    "<input type=\"text\" name=\"q\" size=\"18\" value=\"${esc(query)}\" style=\"font-size:16px;padding:4px\">" +
                    "<input type=\"submit\" value=\"Go\" style=\"font-size:16px;padding:4px 10px\"></form>",
            )
        } else {
            body.append("<div style=\"color:#888;font-size:13px;padding:4px 0\">related videos</div>")
        }
        if (error != null) {
            body.append("<div style=\"background:#422;color:#faa;padding:8px;font-size:13px\">${esc(error)}</div>")
        }
        if (rows.isEmpty() && error == null) {
            body.append("<div style=\"color:#666;padding:8px 0\">no results</div>")
        }
        body.append(onlineRowsHtml(rows, "/online/enqueue/{}"))
        body.append("</body></html>")
        return body.toString()
    }

    fun jumpbarFragment(jumps: List<Pair<String, Int>>): String {
        if (jumps.size <= 1) return ""
        val sb = StringBuilder("jump: ")
        for ((label, secs) in jumps) {
            sb.append(
                "<a style=\"color:#8cf;text-decoration:none;padding:4px 6px\" href=\"#\" " +
                    "onclick=\"jumpTo($secs);return false\">${esc(label)}</a> ",
            )
        }
        return sb.toString()
    }

    fun diagPage(): String =
        "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>RetroVid diag</title></head><body style=\"margin:8px;font-family:sans-serif;background:#111;color:#eee\">" +
            "<h3>RetroVid diagnostics</h3>" +
            "<div><a style=\"color:#8cf\" href=\"/diag/asset.mp4\">MP4 probe asset</a></div>" +
            "<div><a style=\"color:#8cf\" href=\"/diag/hls/index.m3u8\">HLS probe asset</a></div>" +
            "<div><a style=\"color:#8cf\" href=\"/\">back to library</a></div>" +
            "<video id=\"v\" controls playsinline style=\"width:100%;background:#000\" src=\"/diag/asset.mp4\"></video>" +
            "<script>(function(){var v=document.getElementById('v');if(!v)return;" +
            "function beacon(m){try{var x=new XMLHttpRequest();x.open('GET','/diag/log?m='+encodeURIComponent(m),true);x.send(null);}catch(e){}}" +
            "v.addEventListener('loadedmetadata',function(){var r=v.getBoundingClientRect?v.getBoundingClientRect():{width:0,height:0,left:0,top:0};" +
            "beacon('viddim vw='+v.videoWidth+'x'+v.videoHeight+' cw='+v.clientWidth+'x'+v.clientHeight" +
            "+' r='+Math.round(r.width)+'x'+Math.round(r.height)+'@'+Math.round(r.left)+','+Math.round(r.top)" +
            "+' iw='+(window.innerWidth||0)+'x'+(window.innerHeight||0)+' sw='+(screen.width||0)+'x'+(screen.height||0)" +
            "+' bsw='+(document.body?document.body.scrollWidth:0)+'x'+(document.body?document.body.scrollHeight:0)" +
            "+' dpr='+(window.devicePixelRatio||1));},true);" +
            "v.addEventListener('error',function(){beacon('diag-error code='+(v.error?(v.error.code||0):-1));},true);" +
            "setTimeout(function(){beacon('diag-probe complete');},1500);})();</script></body></html>"
}
