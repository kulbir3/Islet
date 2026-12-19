import AppKit
import Combine

enum CountdownState: String, Codable {
    case idle, running, paused, ringing
}

/// Counts down to an absolute end time, so a late tick or the Mac sleeping can't make it drift.
/// Knows nothing about how it is shown. Only a timer that is still counting is carried over a restart.
@MainActor
final class CountdownTimer: ObservableObject {
    static let shared = CountdownTimer()

    static let alertLength: TimeInterval = 30
    static let longest: TimeInterval = 24 * 3600
    /// A timer that ended this recently while the app was closed still rings at the next start.
    static let missedLimit: TimeInterval = 3600

    @Published private(set) var state: CountdownState = .idle
    @Published private(set) var remaining: TimeInterval = 0
    @Published private(set) var total: TimeInterval = 0
    /// A focus session: a timer with its own look. Cleared once the timer is idle again.
    @Published private(set) var focus = false

    var isActive: Bool { state != .idle }

    /// How much is left, from 1 at the start to 0 at the end.
    var fraction: Double { total > 0 ? min(max(remaining / total, 0), 1) : 0 }

    private var endsAt = Date()
    private var ringingSince = Date()
    private var ticker: Timer?
    private var lastBeep = Date.distantPast

    private struct Saved: Codable {
        var state: CountdownState
        var endsAt: Date
        var remaining: TimeInterval
        var total: TimeInterval
        var focus: Bool
    }

    private init() {
        restore()
    }

    // MARK: Controls

    func start(seconds: TimeInterval, focus: Bool = false) {
        let length = min(max(seconds, 1), Self.longest)
        total = length
        remaining = length
        self.focus = focus
        endsAt = Date().addingTimeInterval(length)
        state = .running
        changed()
    }

    func pause() {
        guard state == .running else { return }
        remaining = max(endsAt.timeIntervalSinceNow, 0)
        state = .paused
        changed()
    }

    func resume() {
        guard state == .paused else { return }
        endsAt = Date().addingTimeInterval(remaining)
        state = .running
        changed()
    }

    func add(seconds: TimeInterval) {
        switch state {
        case .running:
            endsAt = endsAt.addingTimeInterval(seconds)
            total = min(total + seconds, Self.longest)
            remaining = max(endsAt.timeIntervalSinceNow, 0)
        case .paused:
            remaining += seconds
            total = min(total + seconds, Self.longest)
        default:
            return
        }
        changed()
    }

    /// Stops the timer, or silences it once it's ringing.
    func cancel() {
        state = .idle
        remaining = 0
        total = 0
        focus = false
        changed()
    }

    // MARK: Ticking

    private func tick() {
        let now = Date()
        switch state {
        case .running:
            remaining = max(endsAt.timeIntervalSince(now), 0)
            if remaining <= 0 {
                state = .ringing
                ringingSince = now
                changed()
                beep()
            }
        case .ringing:
            if now.timeIntervalSince(ringingSince) >= Self.alertLength {
                cancel()
            } else {
                beep()
            }
        default:
            break
        }
    }

    private func beep() {
        guard AppSettings.shared.timerSound else { return }
        guard Date().timeIntervalSince(lastBeep) >= 2.5 else { return }
        lastBeep = Date()
        (NSSound(named: "Glass") ?? NSSound(named: "Ping"))?.play()
    }

    private func changed() {
        if state == .idle {
            ticker?.invalidate()
            ticker = nil
        } else if ticker == nil {
            ticker = Timer.scheduledTimer(withTimeInterval: 0.25, repeats: true) { [weak self] _ in
                Task { @MainActor in self?.tick() }
            }
        }
        save()
    }

    // MARK: Saving

    private func save() {
        let key = "timer.saved"
        guard state == .running || state == .paused else {
            UserDefaults.standard.removeObject(forKey: key)
            return
        }
        let saved = Saved(state: state, endsAt: endsAt, remaining: remaining, total: total, focus: focus)
        if let data = try? JSONEncoder().encode(saved) {
            UserDefaults.standard.set(data, forKey: key)
        }
    }

    private func restore() {
        guard let data = UserDefaults.standard.data(forKey: "timer.saved"),
              let saved = try? JSONDecoder().decode(Saved.self, from: data) else { return }

        total = saved.total
        focus = saved.focus
        switch saved.state {
        case .paused:
            remaining = saved.remaining
            state = .paused
        case .running:
            let left = saved.endsAt.timeIntervalSinceNow
            if left > 0 {
                endsAt = saved.endsAt
                remaining = left
                state = .running
            } else if -left <= Self.missedLimit {
                remaining = 0
                state = .ringing
                ringingSince = Date()
            } else {
                total = 0
                focus = false
            }
        default:
            break
        }
        if state != .idle { changed() }
    }
}

func formatClock(_ seconds: TimeInterval) -> String {
    let s = max(0, Int(seconds.rounded(.up)))
    if s >= 3600 {
        return String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    }
    return String(format: "%d:%02d", s / 60, s % 60)
}
