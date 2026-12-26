import SwiftUI
import WebKit

/// 全屏登录页：独立可见的 WKWebView（与常驻引擎共享默认 Cookie 存储），桌面 UA + 缩小显示。
struct LoginView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var reloadToken = 0

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Button {
                    reloadToken += 1
                } label: {
                    Text("刷新")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundColor(FK.textSecondary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                VStack(spacing: 1) {
                    Text("登录抖音")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(FK.textMain)
                    Text("扫码或验证码登录，完成后点右侧「已完成」")
                        .font(.system(size: 10))
                        .foregroundColor(FK.textTertiary)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)

                Button {
                    dismiss()
                } label: {
                    Text("已完成")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(FK.flame)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 4)
            .padding(.top, 10)
            .padding(.bottom, 6)
            .background(FK.cardBg)

            LoginWebView(reloadToken: reloadToken, chatURL: AutomationEngine.chatURL)
                .background(Color.white)
        }
        .background(Color.white.ignoresSafeArea())
    }
}

private struct LoginWebView: UIViewRepresentable {
    let reloadToken: Int
    let chatURL: URL

    func makeCoordinator() -> Coordinator { Coordinator(token: reloadToken) }

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .default()
        cfg.allowsInlineMediaPlayback = true
        let wv = WKWebView(frame: .zero, configuration: cfg)
        wv.customUserAgent = AutomationEngine.desktopUA
        wv.allowsBackForwardNavigationGestures = true
        wv.navigationDelegate = context.coordinator
        wv.pageZoom = 0.5
        wv.load(URLRequest(url: chatURL))
        return wv
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        if context.coordinator.lastToken != reloadToken {
            context.coordinator.lastToken = reloadToken
            webView.reload()
        }
    }

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate {
        var lastToken: Int

        init(token: Int) {
            self.lastToken = token
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            // 桌面版页面较宽，缩放后整页可见；每次导航完成后重新应用
            webView.pageZoom = 0.5
        }
    }
}
