import Foundation
import UserNotifications

/// 通知：授权申请、前台展示、续火结果推送。
@MainActor
final class Notifications {
    static let shared = Notifications()

    private let center = UNUserNotificationCenter.current()
    private let presenter = NotificationPresenter()
    private var counter = 0

    func setup() {
        center.delegate = presenter
    }

    func requestPermission() async -> Bool {
        await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in
            center.requestAuthorization(options: [.alert, .sound, .badge]) { granted, _ in
                cont.resume(returning: granted)
            }
        }
    }

    func authorizationStatus() async -> UNAuthorizationStatus {
        await withCheckedContinuation { (cont: CheckedContinuation<UNAuthorizationStatus, Never>) in
            center.getNotificationSettings { settings in
                cont.resume(returning: settings.authorizationStatus)
            }
        }
    }

    /// 续火结果 / 需要用户处理的通知。
    func notifyResult(title: String, body: String) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        counter += 1
        let req = UNNotificationRequest(
            identifier: "result-\(Int(Date().timeIntervalSince1970))-\(counter)",
            content: content,
            trigger: nil
        )
        center.add(req, withCompletionHandler: nil)
    }
}

/// App 在前台时也照常显示横幅与声音。
private final class NotificationPresenter: NSObject, UNUserNotificationCenterDelegate {
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .sound, .list])
    }
}
