import AppKit

/// Which of the island's pages is open.
enum IslandPage: Equatable {
    case now, timer, shelf
}

/// What the island shows while it's closed.
enum CompactKind: Equatable {
    case music, idle, timer, hud
}

/// A short message that takes over the closed island for a moment.
enum HUD: Equatable {
    case volume(Int)
    case message(String, String)   // text, SF Symbol
}

enum IslandLayout {
    /// What the closed island shows: a message first, then the song, then a running timer, then the clock.
    static func kind(hud: HUD?, hasTrack: Bool, timerActive: Bool) -> CompactKind {
        if hud != nil { return .hud }
        if hasTrack { return .music }
        if timerActive { return .timer }
        return .idle
    }
}

/// Sizes for the island. On a Mac with a notch it grows out of the notch;
/// on other Macs it hangs from the top of the screen.
struct IslandMetrics: Equatable {
    var barHeight: CGFloat
    var expanded: CGSize
    var notchWidth: CGFloat   // 0 when there is no notch
    var contentTop: CGFloat   // where the card's content starts

    static func current() -> IslandMetrics {
        let screen = NSScreen.screens.first ?? NSScreen.main
        let inset = screen?.safeAreaInsets.top ?? 0

        if let screen, inset > 0,
           let left = screen.auxiliaryTopLeftArea,
           let right = screen.auxiliaryTopRightArea {
            let notch = max(0, screen.frame.width - left.width - right.width)
            let top = inset + 4
            return IslandMetrics(
                barHeight: inset,
                expanded: CGSize(width: 420, height: top + 176),
                notchWidth: notch,
                contentTop: top
            )
        }

        let top: CGFloat = 30
        return IslandMetrics(
            barHeight: 32,
            expanded: CGSize(width: 420, height: top + 176),
            notchWidth: 0,
            contentTop: top
        )
    }

    /// Behind a notch there's no room for a circle or a line, so those fall back to the pill.
    func effectiveLook(_ look: MusicLook) -> MusicLook {
        notchWidth > 0 && (look == .circle || look == .line) ? .pill : look
    }

    /// The size of the closed island.
    @MainActor
    func compact(for kind: CompactKind, settings: AppSettings) -> CGSize {
        let notch = notchWidth > 0
        switch kind {
        case .music:
            switch effectiveLook(settings.musicLook) {
            case .pill: return CGSize(width: notch ? notchWidth + 140 : 230, height: barHeight)
            case .small: return CGSize(width: notch ? notchWidth + 100 : 170, height: notch ? barHeight : 28)
            case .tiny: return CGSize(width: notch ? notchWidth + 64 : 96, height: notch ? barHeight : 24)
            case .circle: return CGSize(width: 34, height: 34)
            case .line: return CGSize(width: 190, height: 6)
            }
        case .timer:
            return CGSize(width: notch ? notchWidth + 140 : 170, height: barHeight)
        case .hud:
            return CGSize(width: notch ? notchWidth + 220 : 240, height: barHeight)
        case .idle:
            let withDate = settings.idleMode == .clockDate
            let nepali = withDate && settings.nepaliDate != .off
            if notch {
                return CGSize(width: notchWidth + (nepali ? 290 : withDate ? 230 : 150), height: barHeight)
            }
            return CGSize(width: nepali ? 290 : withDate ? 220 : 110, height: 30)
        }
    }
}
