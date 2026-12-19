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
    @Published var page: IslandPage = .now
    @Published var hud: HUD?
    @Published var dropTargeted = false
}

/// What the right-click menu can open.
struct IslandActions {
    var showSettings: () -> Void
    var showClipboard: () -> Void
    var showStats: () -> Void
    var pickColor: () -> Void
    var openShelf: () -> Void
    var quit: () -> Void
}

@MainActor
final class IslandController {
    private static let spring = Animation.spring(response: 0.42, dampingFraction: 0.78)

    private let model: NowPlayingModel
    private let settings = AppSettings.shared
    private let timer = CountdownTimer.shared
    private let shelf = FileShelf.shared
    private let ui = IslandUIState()
    private let panel: IslandPanel
    private var cancellables = Set<AnyCancellable>()

    private var isHovering = false
    private var forcedVisible = false
    private var refreshPending = false
    private var wasRinging = false
    private var collapseTask: Task<Void, Never>?
    private var shrinkTask: Task<Void, Never>?
    private var hudTask: Task<Void, Never>?

    private var scrollMonitor: Any?
    private var volumeValue = 50.0
    private var volumeFetchedAt = Date.distantPast
    private var volumeFetching = false
    private var pendingVolumeDelta = 0.0
    private var volumeSendTask: Task<Void, Never>?

    private var screenshots: ScreenshotWatcher?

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

        let actions = IslandActions(
            showSettings: { AuxWindows.showSettings() },
            showClipboard: { AuxWindows.showClipboard() },
            showStats: { AuxWindows.showStats() },
            pickColor: { [weak self] in self?.pickColor() },
            openShelf: { [weak self] in self?.reveal(page: .shelf) },
            quit: { NSApp.terminate(nil) }
        )
        let root = IslandView(model: model, ui: ui, actions: actions, onHover: { [weak self] hovering in
            self?.hoverChanged(hovering)
        })
        let hosting = FirstMouseHostingView(rootView: root)
        hosting.sizingOptions = []
        panel.contentView = hosting

        refreshLayout()

        model.$track
            .sink { [weak self] _ in self?.scheduleRefresh() }
            .store(in: &cancellables)

        model.trackChanged
            .sink { [weak self] in self?.popUp() }
            .store(in: &cancellables)

        timer.$state
            .sink { [weak self] state in self?.timerStateChanged(state) }
            .store(in: &cancellables)

        settings.objectWillChange
            .sink { [weak self] in
                self?.scheduleRefresh()
                self?.scheduleScreenshotWatch()
            }
            .store(in: &cancellables)

        ui.$hud
            .sink { [weak self] _ in self?.scheduleRefresh() }
            .store(in: &cancellables)

        ui.$dropTargeted
            .sink { [weak self] targeted in
                if targeted { self?.dropEntered() } else { self?.dropLeft() }
            }
            .store(in: &cancellables)

        NotificationCenter.default.addObserver(
            forName: NSApplication.didChangeScreenParametersNotification, object: nil, queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                guard let self else { return }
                self.ui.metrics = IslandMetrics.current()
                self.refreshLayout()
            }
        }

        scrollMonitor = NSEvent.addLocalMonitorForEvents(matching: .scrollWheel) { [weak self] event in
            guard event.window is IslandPanel else { return event }
            let handled = MainActor.assumeIsolated { self?.handleScroll(event) ?? false }
            return handled ? nil : event
        }

        screenshots = ScreenshotWatcher { [weak self] url in
            guard let self, self.settings.shelfEnabled, self.settings.catchScreenshots else { return }
            self.shelf.add([url])
            self.showHUD(.message("Screenshot added", "photo"), seconds: 2.2)
        }
        scheduleScreenshotWatch()
    }

    // MARK: Used from the menu bar and the right-click menu

    func pickColor() {
        ColorPicking.pick { [weak self] hex in
            self?.showHUD(.message("Copied \(hex)", "eyedropper"), seconds: 2.2)
        }
    }

    func startTimer(minutes: Int, focus: Bool) {
        timer.start(seconds: Double(minutes) * 60, focus: focus)
        reveal(page: .timer)
    }

    /// Opens the island on a page for a few seconds, even when it's hidden.
    func reveal(page: IslandPage) {
        forcedVisible = true
        ui.page = page
        refreshLayout()
        expand()
        scheduleCollapse(after: 6)
    }

    // MARK: Showing and hiding

    private var shouldShow: Bool {
        model.track != nil || timer.isActive || settings.idleMode != .hidden || forcedVisible || ui.hud != nil
    }

    /// Several things change at once (a song, a setting); this waits until they have, then looks once.
    private func scheduleRefresh() {
        guard !refreshPending else { return }
        refreshPending = true
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                self?.refreshPending = false
                self?.refreshLayout()
            }
        }
    }

    private func refreshLayout() {
        if shouldShow {
            place(expanded: ui.expanded)
            if !panel.isVisible { panel.orderFrontRegardless() }
        } else {
            collapseTask?.cancel()
            shrinkTask?.cancel()
            ui.expanded = false
            ui.page = .now
            place(expanded: false)
            panel.orderOut(nil)
        }
    }

    /// A new song: open for a few seconds so you see it.
    private func popUp() {
        guard model.isPlaying else { return }
        refreshLayout()
        expand()
        scheduleCollapse(after: 3.5)
    }

    private func showHUD(_ hud: HUD, seconds: TimeInterval = 1.5) {
        ui.hud = hud
        hudTask?.cancel()
        hudTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
            guard !Task.isCancelled else { return }
            self?.ui.hud = nil
        }
    }

    // MARK: Timer

    private func timerStateChanged(_ state: CountdownState) {
        scheduleRefresh()
        if state == .ringing {
            wasRinging = true
            forcedVisible = true
            ui.page = .timer
            Task { @MainActor [weak self] in
                self?.refreshLayout()
                self?.expand()
            }
        } else if wasRinging {
            wasRinging = false
            scheduleCollapse(after: 1)
        }
    }

    // MARK: Files dropped on the island

    private func dropEntered() {
        guard settings.shelfEnabled else { return }
        collapseTask?.cancel()
        ui.page = .shelf
        expand()
    }

    private func dropLeft() {
        guard ui.expanded, ui.page == .shelf else { return }
        scheduleCollapse(after: 2)
    }

    private func scheduleScreenshotWatch() {
        Task { @MainActor [weak self] in
            guard let self else { return }
            if self.settings.shelfEnabled && self.settings.catchScreenshots {
                self.screenshots?.start()
            } else {
                self.screenshots?.stop()
            }
        }
    }

    // MARK: Volume

    private func handleScroll(_ event: NSEvent) -> Bool {
        guard settings.scrollVolume, ui.page == .now else { return false }

        // Scrolling up raises the volume, whichever way the Mac is set to scroll
        var dy = event.scrollingDeltaY
        if event.isDirectionInvertedFromDevice { dy = -dy }
        pendingVolumeDelta += dy * (event.hasPreciseScrollingDeltas ? 0.12 : 1.2)

        if Date().timeIntervalSince(volumeFetchedAt) > 4 {
            guard !volumeFetching else { return true }
            volumeFetching = true
            Task { @MainActor [weak self] in
                let current = await SystemVolume.get()
                guard let self else { return }
                self.volumeFetching = false
                self.volumeFetchedAt = Date()
                if let current {
                    self.volumeValue = Double(current)
                    self.applyPendingVolume()
                } else {
                    self.pendingVolumeDelta = 0
                }
            }
        } else {
            applyPendingVolume()
        }
        return true
    }

    private func applyPendingVolume() {
        guard pendingVolumeDelta != 0 else { return }
        volumeValue = min(100, max(0, volumeValue + pendingVolumeDelta))
        pendingVolumeDelta = 0

        let target = Int(volumeValue.rounded())
        showHUD(.volume(target), seconds: 1.4)

        volumeSendTask?.cancel()
        volumeSendTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 60_000_000)
            guard !Task.isCancelled else { return }
            await SystemVolume.set(target)
            self?.volumeFetchedAt = Date()
        }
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
        guard !isHovering, ui.expanded, timer.state != .ringing, !ui.dropTargeted else { return }
        withAnimation(Self.spring) { ui.expanded = false }

        // Shrink the window once the animation has settled, so it never blocks clicks underneath
        shrinkTask?.cancel()
        shrinkTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 600_000_000)
            guard !Task.isCancelled, let self, !self.ui.expanded else { return }
            self.ui.page = .now
            self.forcedVisible = false
            self.refreshLayout()
        }
    }

    // MARK: Position

    private func place(expanded: Bool) {
        guard let screen = NSScreen.screens.first ?? NSScreen.main else { return }
        let kind = IslandLayout.kind(hud: ui.hud, hasTrack: model.track != nil, timerActive: timer.isActive)
        let size = expanded ? ui.metrics.expanded : ui.metrics.compact(for: kind, settings: settings)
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
