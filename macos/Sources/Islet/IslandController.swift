import AppKit
import Combine
import SwiftUI

/// A borderless panel that floats above the menu bar and may sit over it.
final class IslandPanel: NSPanel {
    override var canBecomeKey: Bool { true }
    override var canBecomeMain: Bool { false }

    // Stop macOS from pushing the window down below the menu bar
    override func constrainFrameRect(_ frameRect: NSRect, to screen: NSScreen?) -> NSRect { frameRect }
}

final class FirstMouseHostingView<Content: View>: NSHostingView<Content> {
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
}

@MainActor
final class IslandUIState: ObservableObject {
    @Published var expanded = false
    @Published var metrics = IslandMetrics.current()
}

@MainActor
final class IslandController {
    private static let spring = Animation.spring(response: 0.42, dampingFraction: 0.78)

    private let model: NowPlayingModel
    private let ui = IslandUIState()
    private let panel: IslandPanel
    private var cancellables = Set<AnyCancellable>()

    private var isHovering = false
    private var collapseTask: Task<Void, Never>?
    private var shrinkTask: Task<Void, Never>?

    init(model: NowPlayingModel) {
        self.model = model

        panel = IslandPanel(
            contentRect: .zero,
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.level = .statusBar
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        panel.isMovable = false
        panel.hidesOnDeactivate = false
        panel.isReleasedWhenClosed = false
        // Not .fullScreenAuxiliary on purpose: the island stays out of full-screen apps
        panel.collectionBehavior = [.canJoinAllSpaces, .stationary, .ignoresCycle]

        let root = IslandView(model: model, ui: ui, onHover: { [weak self] hovering in
            self?.hoverChanged(hovering)
        })
        let hosting = FirstMouseHostingView(rootView: root)
        hosting.sizingOptions = []
        panel.contentView = hosting

        place(expanded: false)

        model.$track
            .sink { [weak self] track in self?.setVisible(track != nil) }
            .store(in: &cancellables)

        model.trackChanged
            .sink { [weak self] in self?.popUp() }
            .store(in: &cancellables)

        NotificationCenter.default.addObserver(
            forName: NSApplication.didChangeScreenParametersNotification, object: nil, queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                guard let self else { return }
                self.ui.metrics = IslandMetrics.current()
                self.place(expanded: self.ui.expanded)
            }
        }
    }

    // MARK: Showing and hiding

    private func setVisible(_ visible: Bool) {
        if visible {
            panel.orderFrontRegardless()
        } else {
            collapseTask?.cancel()
            ui.expanded = false
            place(expanded: false)
            panel.orderOut(nil)
        }
    }

    /// A new song: open for a few seconds so you see it.
    private func popUp() {
        guard model.isPlaying else { return }
        expand()
        scheduleCollapse(after: 3.5)
    }

    // MARK: Hover

    private func hoverChanged(_ hovering: Bool) {
        isHovering = hovering
        if hovering {
            expand()
        } else {
            scheduleCollapse(after: 0.35)
        }
    }

    private func expand() {
        collapseTask?.cancel()
        shrinkTask?.cancel()
        guard !ui.expanded else { return }
        place(expanded: true)
        withAnimation(Self.spring) { ui.expanded = true }
    }

    private func scheduleCollapse(after delay: TimeInterval) {
        collapseTask?.cancel()
        collapseTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(delay * 1_000_000_000))
            guard !Task.isCancelled else { return }
            self?.collapse()
        }
    }

    private func collapse() {
        guard !isHovering, ui.expanded else { return }
        withAnimation(Self.spring) { ui.expanded = false }

        // Shrink the window once the animation has settled, so it never blocks clicks underneath
        shrinkTask?.cancel()
        shrinkTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 600_000_000)
            guard !Task.isCancelled, let self, !self.ui.expanded else { return }
            self.place(expanded: false)
        }
    }

    // MARK: Position

    private func place(expanded: Bool) {
        guard let screen = NSScreen.screens.first ?? NSScreen.main else { return }
        let size = expanded ? ui.metrics.expanded : ui.metrics.compact
        let f = screen.frame
        let rect = NSRect(
            x: f.midX - size.width / 2,
            y: f.maxY - size.height,
            width: size.width,
            height: size.height
        )
        panel.setFrame(rect, display: true)
    }
}
