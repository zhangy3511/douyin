package com.streakkeeper.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 常驻 WebView 自动化引擎。
 *
 * - 用桌面 UA + 1280 CSS 像素视口加载 https://www.douyin.com/chat（与云端 Playwright 同页面、同 DOM）
 * - 共享脚本 shared/automation.js（assets/automation.js）通过 addDocumentStartJavaScript 尽早注入
 * - 原生 → JS：window.__sk.invoke(id, method, argsJson)；JS → 原生：window.SkNative.onResult(id, json)
 */
class AutomationEngine(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val seq = AtomicInteger(0)

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var pageLoaded: CompletableDeferred<Unit>? = null

    @Volatile
    var lastUrl: String = ""
        private set

    val isAttached: Boolean get() = webView != null

    @Volatile
    private var cachedScript: String? = null

    private fun script(): String {
        cachedScript?.let { return it }
        val text = context.assets.open("automation.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        cachedScript = text
        return text
    }

    /** 在 Activity 的 Compose 中创建并挂接常驻 WebView。必须在主线程调用。 */
    @SuppressLint("SetJavaScriptEnabled")
    fun createEngineWebView(host: Context): WebView {
        val density = host.resources.displayMetrics.density
        val wv = WebView(host)
        wv.layoutParams = ViewGroup.LayoutParams((1280 * density).toInt(), (900 * density).toInt())
        wv.setBackgroundColor(android.graphics.Color.WHITE)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            // 关键：桌面 UA + 不启用 wide viewport，使 CSS 视口 = WebView 宽 1280px
            userAgentString = DESKTOP_UA
            useWideViewPort = false
            loadWithOverviewMode = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(wv, true)
        }
        wv.addJavascriptInterface(Bridge(), "SkNative")
        wv.webChromeClient = WebChromeClient()
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url != null) lastUrl = url
                // 文档开始阶段通常 JS 上下文未就绪，失败也无妨；文档开始注入由 addDocumentStartJavaScript 兜底
                runCatching { view?.evaluateJavascript(script(), null) }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url != null) lastUrl = url
                runCatching { view?.evaluateJavascript(script(), null) }
                val p = pageLoaded
                if (p != null && !p.isCompleted) p.complete(Unit)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url?.toString() ?: return false
                // 留在 WebView 内加载 http/https；拦截唤起抖音 App 的自定义 scheme
                return !(u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:") || u.startsWith("data:"))
            }
        }
        // 触摸交给上层 Compose 界面，避免隐藏的自动化页面被误触
        wv.setOnTouchListener { _, _ -> true }
        attach(wv)
        return wv
    }

    private fun attach(wv: WebView) {
        webView = wv
        // 文档开始即注入，保证能尽早包装 fetch/XHR 以捕获发送回执
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(wv, script(), setOf("*"))
            }
        }
        loadChatNow(wv)
    }

    private fun loadChatNow(wv: WebView) {
        val d = CompletableDeferred<Unit>()
        pageLoaded = d
        wv.loadUrl(CHAT_URL)
    }

    /** 后台常驻时定期唤醒 WebView 的 JS 定时器（锁屏后部分 ROM 会冻结 WebView 计时器）。 */
    fun resumeTimers() {
        main.post { runCatching { webView?.resumeTimers() } }
    }

    /** 重新打开抖音私信页（登录完成后调用，让常驻 WebView 带上新 Cookie）。 */
    fun reloadChat() {
        main.post {
            val wv = webView ?: return@post
            loadChatNow(wv)
        }
    }

    /** 解除对 Activity 内 WebView 的引用（App 页面关闭时调用）。 */
    fun detach() {
        main.post {
            webView = null
            pageLoaded = null
            val err = jsError("App 页面已关闭，请重新打开 App")
            pending.values.forEach { if (!it.isCompleted) it.complete(err) }
            pending.clear()
        }
    }

    /** 当前是否持有抖音网页登录态（sessionid Cookie）。 */
    fun hasSessionCookie(): Boolean {
        val cookie = runCatching { CookieManager.getInstance().getCookie("https://www.douyin.com/chat") }.getOrNull() ?: return false
        return Regex("(^|;\\s*)sessionid(_ss)?=").containsMatchIn(cookie)
    }

    /**
     * 确保常驻 WebView 已加载 /chat 并等待页面加载完成。
     * 若当前已在 /chat 且加载完成则直接返回 true。
     */
    suspend fun prepareChat(timeoutMs: Long = 45_000L): Boolean {
        val d: CompletableDeferred<Unit>? = withContext<CompletableDeferred<Unit>?>(Dispatchers.Main.immediate) {
            val wv = webView ?: return@withContext null
            val cur = pageLoaded
            if (lastUrl.contains("douyin.com/chat") && cur != null && cur.isCompleted) {
                cur
            } else {
                val nd = CompletableDeferred<Unit>()
                pageLoaded = nd
                wv.loadUrl(CHAT_URL)
                nd
            }
        }
        if (d == null) return false
        if (d.isCompleted) return true
        val done = withTimeoutOrNull(timeoutMs) { d.await(); true }
        return done == true
    }

    /**
     * 调用页面自动化方法。返回统一信封：
     * 成功 { ok:true, data:{...} }；失败 { ok:false, error:"..." }。
     * 超时/未附加 WebView 也会以失败信封返回，不抛异常。
     */
    suspend fun call(method: String, args: JSONObject = JSONObject(), timeoutMs: Long = 60_000L): JSONObject {
        val envelope = withTimeoutOrNull(timeoutMs) {
            val def = CompletableDeferred<JSONObject>()
            val id = "c${seq.incrementAndGet()}"
            withContext(Dispatchers.Main.immediate) {
                val wv = webView
                if (wv == null) {
                    def.complete(jsError("App 未运行（常驻页面已关闭），请打开 App 后重试"))
                } else {
                    pending[id] = def
                    val invoke = "(function(){try{if(!window.__sk){return 'noengine';}" +
                        "window.__sk.invoke(${JSONObject.quote(id)},${JSONObject.quote(method)},${JSONObject.quote(args.toString())});" +
                        "return 'ok';}catch(e){return 'err:'+e;}})()"
                    wv.evaluateJavascript(script()) {
                        wv.evaluateJavascript(invoke) { ret ->
                            if (ret == null || !ret.contains("ok")) {
                                pending.remove(id)?.complete(jsError("页面脚本未就绪（$ret），请稍后重试"))
                            }
                        }
                    }
                }
            }
            try {
                def.await()
            } finally {
                pending.remove(id)
            }
        }
        return envelope ?: jsError("执行超时（${timeoutMs / 1000} 秒），请检查网络或抖音页面状态")
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onResult(id: String, json: String) {
            val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
            val rid = obj.optString("id", id)
            pending.remove(rid)?.complete(obj)
            if (rid != id) pending.remove(id)?.complete(obj)
        }
    }

    companion object {
        const val CHAT_URL = "https://www.douyin.com/chat"
        const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun jsError(message: String): JSONObject = JSONObject().put("ok", false).put("error", message)
    }
}
