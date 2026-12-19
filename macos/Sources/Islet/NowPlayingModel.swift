import AppKit
import Combine
import SwiftUI

@MainActor
final class NowPlayingModel: ObservableObject {
    @Published private(set) var track: Track?
    @Published private(set) var isPlaying = false
    @Published private(set) var artwork: NSImage?
    @Published private(set) var accent: Color = .white
    @Published private(set) var lyrics: [LyricLine] = []
    @Published private(set) var lyricsStatus: LyricsStatus = .idle

    /// Fires when a different song starts, so the island can pop open for a moment.
    let trackChanged = PassthroughSubject<Void, Never>()

    private var snapshots: [PlayerApp: PlayerSnapshot] = [:]
    private var activeApp: PlayerApp?
    private var basePosition: TimeInterval = 0
    private var baseDate = Date()
    private var artworkTask: Task<Void, Never>?
    private var lyricsTask: Task<Void, Never>?
    private var resyncTimer: Timer?
    private var playedSeconds: TimeInterval = 0
    private var counted = false

    // MARK: Start

    func start() {
        let center = DistributedNotificationCenter.default()
        for app in PlayerApp.allCases {
            center.addObserver(forName: app.notificationName, object: nil, queue: .main) { [weak self] _ in
                Task { @MainActor in self?.refresh(app) }
            }
        }

        NSWorkspace.shared.notificationCenter.addObserver(
            forName: NSWorkspace.didTerminateApplicationNotification, object: nil, queue: .main
        ) { [weak self] note in
            let running = note.userInfo?[NSWorkspace.applicationUserInfoKey] as? NSRunningApplication
            guard let id = running?.bundleIdentifier else { return }
            Task { @MainActor in
                guard let self else { return }
                for app in PlayerApp.allCases where app.bundleID == id {
                    self.apply(nil, for: app)
                }
            }
        }

        // Catches seeks and anything the notifications miss.
        resyncTimer = Timer.scheduledTimer(withTimeInterval: 5, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.refreshAll()
                self?.countTick(5)
            }
        }
        refreshAll()
    }

    // MARK: Position

    func position(at date: Date = Date()) -> TimeInterval {
        var p = basePosition
        if isPlaying { p += max(0, date.timeIntervalSince(baseDate)) }
        if let d = track?.duration, d > 0 { p = min(p, d) }
        return max(p, 0)
    }

    func lyricText(at time: TimeInterval) -> String {
        switch lyricsStatus {
        case .idle: return ""
        case .loading: return "…"
        case .missing: return "No synced lyrics"
        case .found:
            // Look a little ahead so the line shows up on the beat
            guard let i = LyricsService.index(in: lyrics, at: time + 0.15) else { return "♪" }
            let text = lyrics[i].text
            return text.isEmpty ? "♪" : text
        }
    }

    /// Counts a song for the listening stats once it has played long enough.
    private func countTick(_ seconds: TimeInterval) {
        guard isPlaying, !counted, let track else { return }
        playedSeconds += seconds
        let needed = track.duration > 0 ? min(max(track.duration / 2, 30), 240) : 30
        if playedSeconds >= needed {
            counted = true
            ListeningStats.shared.record(track)
        }
    }

    // MARK: Controls

    func togglePlayPause() {
        guard let app = activeApp else { return }
        basePosition = position()
        baseDate = Date()
        isPlaying.toggle()
        send("playpause", to: app)
    }

    func next() {
        guard let app = activeApp else { return }
        send("next track", to: app)
    }

    func previous() {
        guard let app = activeApp else { return }
        send("previous track", to: app)
    }

    func seek(to time: TimeInterval) {
        guard let app = activeApp else { return }
        basePosition = time
        baseDate = Date()
        let seconds = String(format: "%.2f", time)
        send("set player position to \(seconds)", to: app, refreshAfter: 0.5)
    }

    private func send(_ command: String, to app: PlayerApp, refreshAfter delay: Double = 0.35) {
        guard app.isRunning else { return }
        Task {
            _ = await AppleScriptBridge.run("tell application \"\(app.scriptName)\" to \(command)")
            try? await Task.sleep(nanoseconds: UInt64(delay * 1_000_000_000))
            refresh(app)
        }
    }

    // MARK: Refresh

    private func refreshAll() {
        for app in PlayerApp.allCases { refresh(app) }
    }

    func refresh(_ app: PlayerApp) {
        guard app.isRunning else {
            apply(nil, for: app)
            return
        }
        Task {
            let snap = await AppleScriptBridge.snapshot(for: app)
            apply(snap, for: app)
        }
    }

    private func apply(_ snap: PlayerSnapshot?, for app: PlayerApp) {
        if snapshots[app] == nil && snap == nil { return }
        snapshots[app] = snap
        recompute()
    }

    private func recompute() {
        let all = Array(snapshots.values)
        let playing = all.filter { $0.isPlaying }.max { $0.date < $1.date }
        let sticky = activeApp.flatMap { snapshots[$0] }
        guard let chosen = playing ?? sticky ?? all.max(by: { $0.date < $1.date }) else {
            clearTrack()
            return
        }

        activeApp = chosen.app
        basePosition = chosen.position
        baseDate = chosen.date
        isPlaying = chosen.isPlaying

        if chosen.track.id != track?.id {
            track = chosen.track
            playedSeconds = 0
            counted = false
            artwork = nil
            accent = .white
            lyrics = []
            lyricsStatus = .loading
            loadArtwork(for: chosen.track)
            loadLyrics(for: chosen.track)
            trackChanged.send()
        }
    }

    private func clearTrack() {
        artworkTask?.cancel()
        lyricsTask?.cancel()
        activeApp = nil
        isPlaying = false
        artwork = nil
        lyrics = []
        lyricsStatus = .idle
        track = nil
    }

    // MARK: Artwork and lyrics

    private func loadArtwork(for track: Track) {
        artworkTask?.cancel()
        artworkTask = Task { [weak self] in
            var url = track.artworkURL
            if url == nil {
                url = await ArtworkService.lookup(artist: track.artist, title: track.title)
            }
            guard let url, !Task.isCancelled else { return }
            guard let result = try? await URLSession.shared.data(from: url),
                  let image = NSImage(data: result.0) else { return }
            guard !Task.isCancelled, let self, self.track?.id == track.id else { return }
            self.artwork = image
            if let color = image.accentColor() { self.accent = Color(nsColor: color) }
        }
    }

    private func loadLyrics(for track: Track) {
        lyricsTask?.cancel()
        lyricsTask = Task { [weak self] in
            let lines = await LyricsService.fetch(for: track)
            guard !Task.isCancelled, let self, self.track?.id == track.id else { return }
            self.lyrics = lines
            self.lyricsStatus = lines.isEmpty ? .missing : .found
        }
    }
}
