import SwiftUI
import WebKit

struct RootView: View {
    @EnvironmentObject var controller: StreakController
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("sk.askedNotifications") private var askedNotifications = false
    @State private var tab = 0
    @State private var loginOpen = false

    var body: some View {
        ZStack {
            // 常驻自动化舞台：1280×900 桌面视口的 WKWebView，几乎透明置底、不接收触摸
            Color.clear
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .overlay(alignment: .topLeading) {
                    ResidentStage(webView: controller.engine.webView)
                        .frame(width: 1280, height: 900)
                        .opacity(0.01)
                        .allowsHitTesting(false)
                }
                .ignoresSafeArea()

            // 上层是正常的 SwiftUI 界面（不透明，完全遮住常驻 WebView）
            VStack(spacing: 0) {
                ZStack {
                    switch tab {
                    case 0:
                        HomeView(
                            onOpenLogin: { loginOpen = true },
                            onGoFriends: { tab = 1 }
                        )
                    case 1:
                        FriendsView()
                    case 2:
                        LogsView()
                    default:
                        SettingsView()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                TabBar(tab: $tab)
            }
            .background(FK.pageBg.ignoresSafeArea())
        }
        .background(FK.pageBg.ignoresSafeArea())
        .sheet(isPresented: $loginOpen, onDismiss: {
            Task { await controller.onLoginFinished() }
        }) {
            LoginView()
        }
        .task {
            if !askedNotifications {
                askedNotifications = true
                _ = await Notifications.shared.requestPermission()
            }
            await controller.onAppBecameActive()
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 15_000_000_000)
                await controller.tick()
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                Task { await controller.onAppBecameActive() }
            }
        }
    }
}

/// 把引擎持有的常驻 WKWebView 放进视图层级（让它真正开始渲染、运行 JS 定时器）。
private struct ResidentStage: UIViewRepresentable {
    let webView: WKWebView

    func makeUIView(context: Context) -> WKWebView { webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

// MARK: - 底部导航

private struct TabBar: View {
    @Binding var tab: Int

    private let items: [(String, String)] = [
        ("首页", "house.fill"),
        ("好友", "person.2.fill"),
        ("记录", "list.bullet.rectangle.portrait.fill"),
        ("设置", "gearshape.fill"),
    ]

    var body: some View {
        HStack(spacing: 0) {
            ForEach(items.indices, id: \.self) { idx in
                Button {
                    tab = idx
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: items[idx].1)
                            .font(.system(size: 18, weight: tab == idx ? .semibold : .regular))
                        Text(items[idx].0)
                            .font(.system(size: 11, weight: .medium))
                    }
                    .foregroundColor(tab == idx ? FK.flame : FK.textTertiary)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 9)
                    .padding(.bottom, 4)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .background(
            FK.cardBg
                .overlay(alignment: .top) {
                    Rectangle().fill(FK.divider).frame(height: 1)
                }
                .ignoresSafeArea(edges: .bottom)
        )
    }
}
