/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.net.toUri
import java.lang.reflect.Proxy
import org.json.JSONObject

/** Let the webpage reserve its scrolling safe area while the WebView fills the window. */
internal class WebNavigationInsets private constructor(private val activity: Activity, private val page: Page) {
    private enum class Page(val host: String, val path: String, val diagnostic: String) {
        LiveFollowing("live.bilibili.com", "/p/html/live-app-my-focus/index.html", "LIVE_WEB_EDGE"),
        NewFans("www.bilibili.com", "/h5/follow/newFans", "NEW_FANS_WEB_EDGE"),
        AuthorSpace("", "", "AUTHOR_SPACE_WEB_EDGE"),
        Column("www.bilibili.com", "/read/native", "COLUMN_WEB_EDGE");

        fun matches(uri: Uri?): Boolean = uri?.scheme == "https" && uri.host == host && uri.path == path
    }

    private val webViewId = when (page) {
        Page.NewFans -> activity.resources.externalIdentifier("webview", "id", activity.packageName)
        Page.AuthorSpace -> activity.resources.externalIdentifier("web_view", "id", activity.packageName)
        else -> View.NO_ID
    }
    private var spaceReady = false
    private var web: View? = null
    private var lastScript = 0L
    private var generation = 0
    private var lastGeometry = ""
    private var color: Int? = null
    private val padding = LinkedHashMap<View, Int>()
    private val margins = LinkedHashMap<View, Int>()
    private val touchInset = NavigationTouchSafety.Reservation()

    fun color(): Int? = color

    fun findView(content: View): View? {
        if (page == Page.Column) return ColumnReaderPage.find(activity, content)
        val candidate = when (page) {
            Page.LiveFollowing -> runCatching { Reflector.callMethod(activity, "getLiveWeb") as? View }.getOrNull()
            Page.NewFans -> if (webViewId > 0) content.findViewById<View>(webViewId) else null
            Page.AuthorSpace -> {
                val frame = if (webViewId > 0) content.findViewById<View>(webViewId) as? ViewGroup else null
                return if (frame != null && frame.isShown && frame.childCount == 1) frame.getChildAt(0) as? WebView else null
            }
            Page.Column -> null
        } ?: return null
        val url = runCatching { Reflector.callMethod(candidate, "getUrl") as? String }.getOrNull() ?: return null
        return candidate.takeIf { page.matches(url.toUri()) && javascriptMethod(it) != null }
    }

    val needsPageInset get() = page == Page.AuthorSpace && !spaceReady

    fun apply(content: View, candidate: View, inset: Int): Boolean {
        if (web !== candidate) {
            restore()
            web = candidate
        }
        if (page == Page.NewFans) touchInset.place(content, inset)
        var changed = false
        var child: View? = candidate
        while (child != null && page != Page.AuthorSpace) {
            val current = child
            // Remove only a native navigation-sized gap. Keep the host toolbar/status inset.
            if (current.paddingBottom == inset && !padding.containsKey(current)) {
                padding[current] = current.paddingBottom
                current.setPadding(current.paddingLeft, current.paddingTop, current.paddingRight, 0)
                changed = true
            }
            val lp = current.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp?.bottomMargin == inset && !margins.containsKey(current)) {
                margins[current] = lp.bottomMargin
                lp.bottomMargin = 0
                current.layoutParams = lp
                changed = true
            }
            if (current === content) break
            child = current.parent as? View
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastScript >= 500) {
            lastScript = now
            val token = generation
            val location = IntArray(2)
            candidate.getLocationOnScreen(location)
            val geometry = "${location[1]}..${location[1] + candidate.height}/${activity.window.decorView.height}"
            val dp = inset.toFloat() / activity.resources.displayMetrics.density
            val code = when (page) {
                Page.Column -> columnScript(dp)
                Page.AuthorSpace -> spaceScript(dp)
                else -> script(dp)
            }
            evaluate(candidate, code) { value ->
                if (token != generation || web !== candidate) return@evaluate
                if (page == Page.AuthorSpace) {
                    val ready = value.startsWith("{")
                    if (ready != spaceReady) {
                        spaceReady = ready
                        content.requestLayout()
                    }
                }
                try {
                    val json = JSONObject(value)
                    val rgb = json.optString("color")
                    Regex("rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)").find(rgb)?.let {
                        color = Color.rgb(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt())
                    }
                    val evidence = "$geometry ${json.optString("scroll")} viewport=${json.optInt("height")} safe=${json.optInt("safe")}"
                    if (lastGeometry != evidence) {
                        lastGeometry = evidence
                        HookRuntime.log("[BiliCharm] ${page.diagnostic} $evidence")
                    }
                } catch (_: Exception) { /* Page may be navigating; retry on the next tick. */ }
            }
        }
        return changed
    }

    fun restore() {
        generation++
        web?.let { evaluate(it, "(function(){var s=window.__bilicharmWebInsets;if(s){s.restore();delete window.__bilicharmWebInsets;}})()") {} }
        touchInset.release()
        web = null
        spaceReady = false
        color = null
        lastScript = 0L
        lastGeometry = ""
        padding.forEach { (view, original) ->
            if (view.paddingBottom == 0) view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, original)
        }
        margins.forEach { (view, original) ->
            val lp = view.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp?.bottomMargin == 0) { lp.bottomMargin = original; view.layoutParams = lp }
        }
        padding.clear()
        margins.clear()
    }

    private fun evaluate(view: View, script: String, result: (String) -> Unit) {
        if (view is WebView) {
            try { view.evaluateJavascript(script) { result(it) } }
            catch (e: RuntimeException) { HookRuntime.log("[BiliCharm] WEB_SCRIPT_BYPASS ${e.javaClass.simpleName}") }
            return
        }
        val method = javascriptMethod(view) ?: return
        val type = method.parameterTypes[1]
        val callback = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, called, args ->
            when (called.name) {
                "onReceiveValue" -> { (args?.firstOrNull() as? String)?.let(result); null }
                "toString" -> "BiliCharmWebInsetsCallback"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                else -> null
            }
        }
        try { method.invoke(view, script, callback) }
        catch (e: Exception) { HookRuntime.log("[BiliCharm] WEB_SCRIPT_BYPASS ${e.javaClass.simpleName}") }
    }

    private fun javascriptMethod(view: View) = view.javaClass.methods.firstOrNull {
        it.name == "evaluateJavascript" && it.parameterTypes.size == 2 &&
            it.parameterTypes[0] == String::class.java &&
            it.parameterTypes[1].name == "com.bilibili.app.comm.bhwebview.api.interfaces.ValueCallback"
    }

    // The space page measures each panel body to size its shared scroll container.
    private fun spaceScript(dp: Float): String = """
        (() => {
            const root = document.getElementById('space-common-sticky-tabs');
            let state = window.__bilicharmWebInsets;
            if (!root?.querySelector('.sticky-tabs__tab-panel-inner')) {
                if (state) { state.restore(); delete window.__bilicharmWebInsets; }
                return null;
            }
            if (!state) {
                const style = document.createElement('style');
                document.head.appendChild(style);
                state = window.__bilicharmWebInsets = {style, restore() { style.remove(); }};
            }
            const safe = $dp / (window.visualViewport?.scale || 1);
            const css = '#space-common-sticky-tabs .sticky-tabs__tab-panel-inner{padding-bottom:' + safe + 'px}';
            if (state.style.textContent !== css) state.style.textContent = css;
            return {height:innerHeight,safe:Math.round(safe),color:getComputedStyle(root).backgroundColor,scroll:'space'};
        })()
    """.trimIndent()

    private fun columnScript(dp: Float): String = """
        (() => {
            if (location.origin !== 'https://www.bilibili.com' || location.pathname !== '/read/native' || !document.body) return null;
            let state = window.__bilicharmWebInsets;
            if (!state) {
                const style = document.createElement('style');
                style.textContent =
                    '.outside-tabbar-box > #read-tabbar{padding-bottom:var(--bilicharm-column-nav)!important}' +
                    '#read-list-main .read-list-btn{translate:0 calc(var(--bilicharm-catalog-offset,0px) - var(--bilicharm-column-nav,0px))}';
                const tail = document.createElement('div');
                tail.setAttribute('aria-hidden', 'true');
                document.head.appendChild(style);
                document.body.appendChild(tail);
                state = window.__bilicharmWebInsets = {
                    tail, restore() {
                        style.remove(); tail.remove();
                        document.documentElement.style.removeProperty('--bilicharm-column-nav');
                    }
                };
            }
            const safe = $dp / (window.visualViewport?.scale || 1);
            const gap = safe + 'px';
            const root = document.documentElement;
            if (root.style.getPropertyValue('--bilicharm-column-nav') !== gap) {
                root.style.setProperty('--bilicharm-column-nav', gap);
                state.tail.style.height = gap;
            }
            return {height:innerHeight,safe:Math.round(safe),
                    color:getComputedStyle(document.body).backgroundColor,scroll:'column'};
        })()
    """.trimIndent()

    private fun script(dp: Float): String = """
        (function(){
          if(location.protocol!=='https:'||location.hostname!=='${page.host}'||location.pathname!=='${page.path}'||!document.body)return null;
          var s=window.__bilicharmWebInsets;
          if(!s){
            var meta=document.querySelector('meta[name="viewport"]'),created=!meta;
            if(!meta){meta=document.createElement('meta');meta.name='viewport';document.head.appendChild(meta);}
            var original=meta.getAttribute('content');
            var content=(original||'width=device-width,initial-scale=1').replace(/,?\s*viewport-fit\s*=\s*[^,]+/g,'');
            meta.setAttribute('content',content+',viewport-fit=cover');
            s={target:null,bottom:null,priority:'',base:0,
              clear:function(){if(this.target){if(this.bottom)this.target.style.setProperty('padding-bottom',this.bottom,this.priority);else this.target.style.removeProperty('padding-bottom');this.target=null;}},
              restore:function(){this.clear();if(created)meta.remove();else if(original===null)meta.removeAttribute('content');else meta.setAttribute('content',original);}
            };window.__bilicharmWebInsets=s;
          }
          var nodes=[document.scrollingElement].concat(Array.from(document.querySelectorAll('body *')));
          var target=document.scrollingElement,score=0;
          nodes.forEach(function(e){if(!e)return;var c=getComputedStyle(e),r=e.getBoundingClientRect();
            if(/auto|scroll/.test(c.overflowY)&&r.height>innerHeight*.4&&r.width>innerWidth*.6&&r.top<innerHeight&&r.bottom>innerHeight*.5){
              var n=r.height*r.width;if(n>score){score=n;target=e;}}
          });
          if(s.target!==target){s.clear();s.target=target;s.bottom=target.style.getPropertyValue('padding-bottom');s.priority=target.style.getPropertyPriority('padding-bottom');s.base=parseFloat(getComputedStyle(target).paddingBottom)||0;}
          var safe=Math.max(s.base,$dp/(window.visualViewport?visualViewport.scale:1));
          var wanted=safe+'px';if(target.style.getPropertyValue('padding-bottom')!==wanted)target.style.setProperty('padding-bottom',wanted,'important');
          var color=getComputedStyle(document.body).backgroundColor;
          if(color==='rgba(0, 0, 0, 0)')color=getComputedStyle(document.documentElement).backgroundColor;
          return {height:innerHeight,safe:Math.round(safe),color:color,scroll:target.tagName+'.'+target.className};
        })()
    """.trimIndent()

    companion object {
        fun forActivity(activity: Activity): WebNavigationInsets? {
            val page = when (activity.javaClass.name) {
                "com.bililive.bililive.infra.hybrid.ui.WebViewActivity" -> Page.LiveFollowing
                "tv.danmaku.bili.ui.webview.MWebActivity" ->
                    Page.NewFans.takeIf { it.matches(activity.intent?.data) }
                "com.bilibili.app.authorspace.local.LocalAuthorSpaceActivity" -> Page.AuthorSpace
                ColumnReaderPage.activityName -> Page.Column
                else -> null
            } ?: return null
            return WebNavigationInsets(activity, page)
        }
    }
}
