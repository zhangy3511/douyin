import Foundation
import WebKit

/// 常驻 WKWebView 自动化引擎。
///
/// - 桌面 UA + 1280×900 视口加载 https://www.douyin.com/chat（与云端 Playwright 同页面、同 DOM）
/// - 共享脚本 shared/automation.js 通过 WKUserScript 在文档开始阶段注入
/// - 原生 → JS：window.__sk.invoke(id, method, argsJson)
/// - JS → 原生：window.webkit.messageHandlers.skBridge.postMessage(json)
@MainActor
final class AutomationEngine: NSObject {
    static let chatURL = URL(string: "https://www.douyin.com/chat")!
    static let desktopUA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private(set) var webView: WKWebView!
    private(set) var attached = false
    private(set) var loadedURL = ""

    private let script: String
    private var pageLoaded = false
    private var pageWaiters: [CheckedContinuation<Bool, Never>] = []
    private var pending: [String: CheckedContinuation<[String: Any], Never>] = [:]
    private var timers: [String: DispatchWorkItem] = [:]
    private var seq = 0

    override init() {
        script = Self.loadScript()
        super.init()

        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .default()
        let ucc = WKUserContentController()
        if !script.isEmpty {
            ucc.addUserScript(WKUserScript(source: script, injectionTime: .atDocumentStart, forMainFrameOnly: false))
        }
        ucc.add(self, name: "skBridge")
        cfg.userContentController = ucc
        cfg.allowsInlineMediaPlayback = true
        cfg.mediaTypesRequiringUserActionForPlayback = []
        cfg.preferences.javaScriptCanOpenWindowsAutomatically = false

        let wv = WKWebView(frame: CGRect(x: 0, y: 0, width: 1280, height: 900), configuration: cfg)
        wv.customUserAgent = Self.desktopUA
        wv.navigationDelegate = self
        wv.uiDelegate = self
        wv.allowsBackForwardNavigationGestures = false
        wv.scrollView.isScrollEnabled = false
        wv.scrollView.bounces = false
        wv.isOpaque = true
        wv.backgroundColor = .white
        webView = wv
        attached = true
        loadChat()
    }

    private static func loadScript() -> String {
        guard let url = Bundle.main.url(forResource: "automation", withExtension: "js"),
              let text = try? String(contentsOf: url, encoding: .utf8) else { return "" }
        return text
    }

    // MARK: - 页面加载

    private func loadChat() {
        pageLoaded = false
        webView.load(URLRequest(url: Self.chatURL))
    }

    /// 重新打开抖音私信页（登录完成后调用，让常驻 WebView 带上新 Cookie）。
    func reloadChat() {
        loadChat()
    }

    /// 当前是否持有抖音网页登录态（sessionid / sessionid_ss Cookie）。
    func hasSessionCookie() async -> Bool {
        let cookies = await webView.configuration.websiteDataStore.httpCookieStore.allCookies()
        for c in cookies {
            let name = c.name.lowercased()
            guard name == "sessionid" || name == "sessionid_ss" else { continue }
            if c.domain.lowercased().contains("douyin.com") { return true }
        }
        return false
    }

    /// 确保常驻 WebView 已加载完 /chat；已在 /chat 且加载完成时立即返回 true。
    func prepareChat(timeoutMs: TimeInterval = 45) async -> Bool {
        if loadedURL.contains("douyin.com/chat") && pageLoaded { return true }
        return await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in
            pageWaiters.append(cont)
            loadChat()
            DispatchQueue.main.asyncAfter(deadline: .now() + timeoutMs) { [weak self] in
                Task { @MainActor in self?.resumePageWaiters(false) }
            }
        }
    }

    private func resumePageWaiters(_ value: Bool) {
        let waiters = pageWaiters
        pageWaiters.removeAll()
        waiters.forEach { $0.resume(returning: value) }
    }

    // MARK: - 原生 → JS 调用

    /// 调用页面自动化方法。返回统一信封：
    /// 成功 { ok:true, data:{...} }；失败 { ok:false, error:"..." }。
    /// 超时 / 未附加 WebView 同样以失败信封返回，不抛异常。
    func call(_ method: String, args: [String: Any] = [:], timeout: TimeInterval = 60) async -> [String: Any] {
        guard attached else { return Self.jsError("App 未运行（常驻页面已关闭），请打开 App 后重试") }
        seq += 1
        let id = "c\(seq)"
        let argsJson = Self.jsonString(args)
        let invoke = "(function(){try{if(!window.__sk){return 'noengine';}"
            + "window.__sk.invoke(\(Self.jsString(id)),\(Self.jsString(method)),\(Self.jsString(argsJson)));"
            + "return 'ok';}catch(e){return 'err:'+e;}})()"
        let timeoutError = Self.jsError("执行超时（\(Int(timeout)) 秒），请检查网络或抖音页面状态")
        let script = self.script

        return await withCheckedContinuation { (cont: CheckedContinuation<[String: Any], Never>) in
            pending[id] = cont
            let timer = DispatchWorkItem { [weak self] in
                Task { @MainActor in self?.finish(id: id, result: timeoutError) }
            }
            timers[id] = timer
            DispatchQueue.main.asyncAfter(deadline: .now() + timeout, execute: timer)

            Task { @MainActor [weak self] in
                guard let self else { return }
                do {
                    var ret = try await self.webView.evaluateJavaScript(invoke)
                    if let s = ret as? String, s == "noengine" {
                        // 页面脚本尚未注入（极端情况）：补注一次再调
                        _ = try? await self.webView.evaluateJavaScript(script)
                        ret = try await self.webView.evaluateJavaScript(invoke)
                    }
                    if let s = ret as? String, s != "ok" {
                        self.finish(id: id, result: Self.jsError(s == "noengine" ? "页面脚本未就绪，请稍后重试" : "页面脚本未就绪（\(s)），请稍后重试"))
                    }
                } catch {
                    self.finish(id: id, result: Self.jsError("页面脚本未就绪（\(error.localizedDescription)），请稍后重试"))
                }
            }
        }
    }

    /// 解除对常驻页面的引用（App 页面关闭 / 测试用）。
    func detach() {
        attached = false
        let err = Self.jsError("App 页面已关闭，请重新打开 App")
        for (id, cont) in pending {
            timers.removeValue(forKey: id)?.cancel()
            cont.resume(returning: err)
        }
        pending.removeAll()
        resumePageWaiters(false)
    }

    private func finish(id: String, result: [String: Any]) {
        timers.removeValue(forKey: id)?.cancel()
        if let cont = pending.removeValue(forKey: id) {
            cont.resume(returning: result)
        }
    }

    private func complete(id: String, result: [String: Any]) {
        let resultId = (result["id"] as? String) ?? ""
        let rid = resultId.isEmpty ? id : resultId
        finish(id: rid, result: result)
        if rid != id { finish(id: id, result: result) }
    }

    // MARK: - 工具

    static func jsError(_ message: String) -> [String: Any] {
        ["ok": false, "error": message]
    }

    static func jsonString(_ obj: [String: Any]) -> String {
        guard JSONSerialization.isValidJSONObject(obj),
              let data = try? JSONSerialization.data(withJSONObject: obj, options: []),
              let s = String(data: data, encoding: .utf8) else { return "{}" }
        return s
    }

    /// 把任意 Swift 字符串编码成合法的 JS 字符串字面量（含引号）。
    static func jsString(_ s: String) -> String {
        if let data = try? JSONSerialization.data(withJSONObject: [s], options: []),
           let arr = String(data: data, encoding: .utf8), arr.count >= 2 {
            return String(arr.dropFirst().dropLast())
        }
        return "\"\""
    }
}

// MARK: - WKNavigationDelegate / WKUIDelegate

extension AutomationEngine: WKNavigationDelegate, WKUIDelegate {
    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        pageLoaded = false
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        loadedURL = webView.url?.absoluteString ?? ""
        pageLoaded = true
        // 少数单页路由不会重新注入文档开始脚本，这里补一次（脚本内部有幂等判断）
        if !script.isEmpty {
            webView.evaluateJavaScript(script, completionHandler: nil)
        }
        resumePageWaiters(true)
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        resumePageWaiters(false)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        // 被取消（如重定向）不算失败；只有页面真正没加载出来才放行等待者
        let ns = error as NSError
        if ns.code == NSURLErrorCancelled { return }
        resumePageWaiters(false)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        // WebContent 进程被系统回收：立刻重载私信页
        reloadChat()
    }

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        // 常驻页面不面向用户，直接放行所有导航（含唤起 App 的自定义 scheme 会自然失败，不影响页面）
        decisionHandler(.allow)
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        // 屏蔽 target=_blank 的新窗口
        nil
    }
}

// MARK: - WKScriptMessageHandler

extension AutomationEngine: WKScriptMessageHandler {
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == "skBridge",
              let body = message.body as? String,
              let data = body.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
        let id = obj["id"] as? String ?? ""
        complete(id: id, result: obj)
    }
}
