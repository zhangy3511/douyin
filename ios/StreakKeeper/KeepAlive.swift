import Foundation
import AVFoundation
import UIKit

/// iOS「常驻模式」：用后台音频播放（几乎无声的循环音频 + playback 音频会话）让 App 在锁屏 / 切后台后继续运行，
/// 这样常驻 WKWebView 里的抖音私信页和原生定时调度就不会被系统挂起。
///
/// 注意：这是本地自用工具的做法，不保证通过 App Store 审核；系统仍可能在低电量模式 / 强制回收时挂起 App。
/// 若不开启常驻模式，也可以配合「快捷指令 → 自动化 → 打开 App」在设定时间唤起本 App 补跑。
@MainActor
final class AudioKeepAlive {
    static let shared = AudioKeepAlive()

    private(set) var isRunning = false
    private var player: AVAudioPlayer?
    private var observing = false

    private init() {}

    func start() {
        if player == nil { makePlayer() }
        guard let p = player else {
            isRunning = false
            return
        }
        if !activateSession() {
            isRunning = false
            return
        }
        if !p.isPlaying { p.play() }
        isRunning = p.isPlaying
        observeIfNeeded()
    }

    func stop() {
        player?.stop()
        player = nil
        isRunning = false
        let session = AVAudioSession.sharedInstance()
        try? session.setActive(false, options: [.notifyOthersOnDeactivation])
    }

    private func makePlayer() {
        let data = Self.silentWAV(sampleRate: 8000, seconds: 1.0)
        guard let p = try? AVAudioPlayer(data: data) else {
            player = nil
            return
        }
        p.numberOfLoops = -1
        p.volume = 0.05
        p.prepareToPlay()
        player = p
    }

    @discardableResult
    private func activateSession() -> Bool {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try session.setActive(true)
            return true
        } catch {
            return false
        }
    }

    private func observeIfNeeded() {
        guard !observing else { return }
        observing = true
        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(handleInterruption(_:)), name: AVAudioSession.interruptionNotification, object: nil)
        nc.addObserver(self, selector: #selector(handleRouteChange(_:)), name: AVAudioSession.routeChangeNotification, object: nil)
    }

    // 系统通知可能在非主线程投递：先取数据，再切回主线程恢复播放
    @objc private nonisolated func handleInterruption(_ note: Notification) {
        let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt ?? 0
        guard let type = AVAudioSession.InterruptionType(rawValue: raw), type == .ended else { return }
        Task { @MainActor in self.resume() }
    }

    @objc private nonisolated func handleRouteChange(_ note: Notification) {
        Task { @MainActor in self.resume() }
    }

    private func resume() {
        guard player != nil else { return }
        if !activateSession() { return }
        if let p = player, !p.isPlaying { p.play() }
        isRunning = player?.isPlaying ?? false
    }

    /// 生成一段 16-bit 单声道 PCM WAV：极低振幅（约 -84dB）的 20Hz 正弦，肉耳基本听不到，但为非静音音频流。
    private static func silentWAV(sampleRate: Int, seconds: Double) -> Data {
        let count = max(1, Int(Double(sampleRate) * seconds))
        var samples = Data(capacity: count * 2)
        let twoPi = 2.0 * Double.pi
        for i in 0..<count {
            let v = Int16((sin(Double(i) * twoPi * 20.0 / Double(sampleRate)) * 2.0).rounded())
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { samples.append(contentsOf: $0) }
        }

        var out = Data()
        out.append(contentsOf: Array("RIFF".utf8))
        out.append(le32(UInt32(36 + samples.count)))
        out.append(contentsOf: Array("WAVE".utf8))
        out.append(contentsOf: Array("fmt ".utf8))
        out.append(le32(16))
        out.append(le16(1))                              // PCM
        out.append(le16(1))                              // 单声道
        out.append(le32(UInt32(sampleRate)))             // 采样率
        out.append(le32(UInt32(sampleRate * 2)))         // 字节率
        out.append(le16(2))                              // 块对齐
        out.append(le16(16))                             // 位深
        out.append(contentsOf: Array("data".utf8))
        out.append(le32(UInt32(samples.count)))
        out.append(samples)
        return out
    }

    private static func le16(_ v: UInt16) -> Data {
        var le = v.littleEndian
        return withUnsafeBytes(of: &le) { Data($0) }
    }

    private static func le32(_ v: UInt32) -> Data {
        var le = v.littleEndian
        return withUnsafeBytes(of: &le) { Data($0) }
    }
}
