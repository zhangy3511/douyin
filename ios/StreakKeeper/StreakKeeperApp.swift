import SwiftUI

@main
@MainActor
struct StreakKeeperApp: App {
    @StateObject private var controller: StreakController

    init() {
        Notifications.shared.setup()
        _controller = StateObject(wrappedValue: StreakController())
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(controller)
                .preferredColorScheme(.light)
                .tint(FK.flame)
        }
    }
}
