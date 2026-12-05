import AppKit

/// Sizes for the island. On a Mac with a notch it grows out of the notch;
/// on other Macs it hangs from the top of the screen.
struct IslandMetrics: Equatable {
    var compact: CGSize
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
                compact: CGSize(width: notch + 140, height: inset),
                expanded: CGSize(width: 420, height: top + 176),
                notchWidth: notch,
                contentTop: top
            )
        }

        let top: CGFloat = 30
        return IslandMetrics(
            compact: CGSize(width: 230, height: 32),
            expanded: CGSize(width: 420, height: top + 176),
            notchWidth: 0,
            contentTop: top
        )
    }
}
