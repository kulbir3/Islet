import AppKit
import Combine

/// Files dropped on the island, kept as shortcuts to where they are, ready to be dragged out again.
@MainActor
final class FileShelf: ObservableObject {
    static let shared = FileShelf()

    struct Item: Identifiable, Equatable {
        let id = UUID()
        let url: URL
        var name: String { url.lastPathComponent }
    }

    @Published private(set) var items: [Item] = []

    private let key = "shelf.paths"

    private init() {
        let paths = UserDefaults.standard.stringArray(forKey: key) ?? []
        items = paths
            .map { URL(fileURLWithPath: $0) }
            .filter { FileManager.default.fileExists(atPath: $0.path) }
            .map { Item(url: $0) }
    }

    func add(_ urls: [URL]) {
        for url in urls where url.isFileURL {
            guard !items.contains(where: { $0.url == url }) else { continue }
            items.insert(Item(url: url), at: 0)
        }
        save()
    }

    func remove(_ item: Item) {
        items.removeAll { $0.id == item.id }
        save()
    }

    func clear() {
        items = []
        save()
    }

    /// Drops files that were deleted or moved since they were added.
    func prune() {
        let kept = items.filter { FileManager.default.fileExists(atPath: $0.url.path) }
        if kept.count != items.count {
            items = kept
            save()
        }
    }

    private func save() {
        UserDefaults.standard.set(items.map { $0.url.path }, forKey: key)
    }
}

/// Tells when a new screenshot is taken, so it can land on the shelf.
@MainActor
final class ScreenshotWatcher {
    private let query = NSMetadataQuery()
    private var observer: NSObjectProtocol?
    private let onScreenshot: (URL) -> Void

    init(onScreenshot: @escaping (URL) -> Void) {
        self.onScreenshot = onScreenshot
    }

    func start() {
        guard observer == nil else { return }
        query.predicate = NSPredicate(format: "kMDItemIsScreenCapture == 1")
        query.searchScopes = [NSMetadataQueryUserHomeScope]
        query.notificationBatchingInterval = 0.5

        observer = NotificationCenter.default.addObserver(
            forName: .NSMetadataQueryDidUpdate, object: query, queue: .main
        ) { [weak self] note in
            let added = note.userInfo?[NSMetadataQueryUpdateAddedItemsKey] as? [NSMetadataItem] ?? []
            let urls: [URL] = added.compactMap { item in
                guard let path = item.value(forAttribute: NSMetadataItemPathKey) as? String else { return nil }
                // Only what was just taken, not what the first search finds
                if let created = item.value(forAttribute: NSMetadataItemFSCreationDateKey) as? Date,
                   Date().timeIntervalSince(created) > 30 { return nil }
                return URL(fileURLWithPath: path)
            }
            guard !urls.isEmpty else { return }
            Task { @MainActor in
                for url in urls { self?.onScreenshot(url) }
            }
        }
        query.start()
    }

    func stop() {
        query.stop()
        if let observer { NotificationCenter.default.removeObserver(observer) }
        observer = nil
    }
}
