import AppKit
import ServiceManagement

@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate {
    private let model = NowPlayingModel()
    private var controller: IslandController?
    private var statusItem: NSStatusItem?
    private var launchItem: NSMenuItem?

    func applicationDidFinishLaunching(_ notification: Notification) {
        controller = IslandController(model: model)
        model.start()
        ClipboardHistory.shared.start()
        setUpStatusItem()
    }

    private func setUpStatusItem() {
        let item = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
        item.button?.image = NSImage(systemSymbolName: "music.note", accessibilityDescription: "Islet")

        let menu = NSMenu()

        let timer = NSMenuItem(title: "Timer", action: nil, keyEquivalent: "")
        let timerMenu = NSMenu()
        for minutes in [5, 10, 15, 25, 45] {
            let entry = NSMenuItem(
                title: minutes == 25 ? "Focus for 25 minutes" : "\(minutes) minutes",
                action: #selector(startTimer(_:)), keyEquivalent: ""
            )
            entry.target = self
            entry.tag = minutes
            timerMenu.addItem(entry)
        }
        timerMenu.addItem(.separator())
        let cancel = NSMenuItem(title: "Cancel timer", action: #selector(cancelTimer), keyEquivalent: "")
        cancel.target = self
        timerMenu.addItem(cancel)
        timer.submenu = timerMenu
        menu.addItem(timer)

        menu.addItem(makeItem("File Shelf", #selector(openShelf)))
        menu.addItem(makeItem("Clipboard History…", #selector(openClipboard)))
        menu.addItem(makeItem("Listening Stats…", #selector(openStats)))
        menu.addItem(makeItem("Pick a Colour", #selector(pickColor)))

        menu.addItem(.separator())
        menu.addItem(makeItem("Settings…", #selector(openSettings), key: ","))

        let launch = NSMenuItem(title: "Launch at Login", action: #selector(toggleLaunchAtLogin(_:)), keyEquivalent: "")
        launch.target = self
        launch.state = SMAppService.mainApp.status == .enabled ? .on : .off
        menu.addItem(launch)
        launchItem = launch

        menu.addItem(.separator())

        let quit = NSMenuItem(title: "Quit Islet", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        menu.addItem(quit)

        item.menu = menu
        statusItem = item
    }

    private func makeItem(_ title: String, _ action: Selector, key: String = "") -> NSMenuItem {
        let item = NSMenuItem(title: title, action: action, keyEquivalent: key)
        item.target = self
        return item
    }

    @objc private func startTimer(_ sender: NSMenuItem) {
        controller?.startTimer(minutes: sender.tag, focus: sender.tag == 25)
    }

    @objc private func cancelTimer() { CountdownTimer.shared.cancel() }
    @objc private func openShelf() { controller?.reveal(page: .shelf) }
    @objc private func openClipboard() { AuxWindows.showClipboard() }
    @objc private func openStats() { AuxWindows.showStats() }
    @objc private func openSettings() { AuxWindows.showSettings() }
    @objc private func pickColor() { controller?.pickColor() }

    @objc private func toggleLaunchAtLogin(_ sender: NSMenuItem) {
        do {
            if SMAppService.mainApp.status == .enabled {
                try SMAppService.mainApp.unregister()
            } else {
                try SMAppService.mainApp.register()
            }
        } catch {
            NSLog("Islet: launch at login failed: \(error)")
        }
        sender.state = SMAppService.mainApp.status == .enabled ? .on : .off
    }
}
