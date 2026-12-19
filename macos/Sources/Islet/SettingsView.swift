import AppKit
import ServiceManagement
import SwiftUI

struct SettingsView: View {
    @ObservedObject private var s = AppSettings.shared
    @State private var launchAtLogin = SMAppService.mainApp.status == .enabled

    private let retention: [(String, Int)] = [
        ("1 day", 24), ("3 days", 72), ("1 week", 168), ("2 weeks", 336), ("1 month", 720)
    ]

    var body: some View {
        Form {
            Section("The island") {
                Picker("Theme", selection: $s.theme) {
                    ForEach(IslandTheme.allCases) { Text($0.title).tag($0) }
                }
                Picker("While music plays", selection: $s.musicLook) {
                    ForEach(MusicLook.allCases) { Text($0.title).tag($0) }
                }
                Picker("When nothing plays", selection: $s.idleMode) {
                    ForEach(IdleMode.allCases) { Text($0.title).tag($0) }
                }
                Picker("Nepali date", selection: $s.nepaliDate) {
                    ForEach(NepaliDateStyle.allCases) { Text($0.title).tag($0) }
                }
                Toggle("Show synced lyrics", isOn: $s.showLyrics)
                Toggle("Scroll over the island to change the volume", isOn: $s.scrollVolume)
                Text("On a Mac with a notch the island grows out of the notch, so the circle and line views use the pill there.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }

            Section("File shelf") {
                Toggle("Drop files on the island to keep them for later", isOn: $s.shelfEnabled)
                Toggle("Put new screenshots on the shelf", isOn: $s.catchScreenshots)
                    .disabled(!s.shelfEnabled)
            }

            Section("Clipboard history") {
                Toggle("Remember what I copy", isOn: $s.clipboardEnabled)
                Picker("Keep it for", selection: $s.clipboardRetentionHours) {
                    ForEach(retention, id: \.1) { Text($0.0).tag($0.1) }
                }
                .disabled(!s.clipboardEnabled)
                Text("Pinned entries stay. What password managers copy is never kept. Saved encrypted, for this Mac only.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }

            Section("Timer") {
                Toggle("Play a sound when a timer ends", isOn: $s.timerSound)
            }

            Section("General") {
                Toggle("Launch at login", isOn: $launchAtLogin)
                    .onChange(of: launchAtLogin) { _, wanted in
                        do {
                            if wanted { try SMAppService.mainApp.register() } else { try SMAppService.mainApp.unregister() }
                        } catch {
                            NSLog("Islet: launch at login failed: \(error)")
                        }
                        launchAtLogin = SMAppService.mainApp.status == .enabled
                    }
            }
        }
        .formStyle(.grouped)
        .frame(width: 460, height: 620)
    }
}

/// Opens the app's own windows. There is no Dock icon, so they have to bring the app forward.
@MainActor
enum AuxWindows {
    private static var windows: [String: NSWindow] = [:]

    static func showSettings() {
        show(id: "settings", title: "Islet Settings", size: CGSize(width: 460, height: 620)) { SettingsView() }
    }

    static func showClipboard() {
        show(id: "clipboard", title: "Clipboard History", size: CGSize(width: 420, height: 480)) { ClipboardView() }
    }

    static func showStats() {
        show(id: "stats", title: "Listening Stats", size: CGSize(width: 440, height: 600)) { StatsView() }
    }

    private static func show<Content: View>(
        id: String, title: String, size: CGSize, @ViewBuilder content: () -> Content
    ) {
        if let existing = windows[id] {
            NSApp.activate(ignoringOtherApps: true)
            existing.makeKeyAndOrderFront(nil)
            return
        }

        let window = NSWindow(
            contentRect: NSRect(origin: .zero, size: size),
            styleMask: [.titled, .closable, .miniaturizable, .resizable],
            backing: .buffered,
            defer: false
        )
        window.title = title
        window.isReleasedWhenClosed = false
        window.contentView = NSHostingView(rootView: content())
        window.center()
        windows[id] = window

        NotificationCenter.default.addObserver(
            forName: NSWindow.willCloseNotification, object: window, queue: .main
        ) { _ in
            Task { @MainActor in AuxWindows.windows[id] = nil }
        }

        NSApp.activate(ignoringOtherApps: true)
        window.makeKeyAndOrderFront(nil)
    }
}
