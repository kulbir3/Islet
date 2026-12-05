import AppKit

enum PlayerApp: CaseIterable, Sendable {
    case spotify, music

    var bundleID: String {
        switch self {
        case .spotify: return "com.spotify.client"
        case .music: return "com.apple.Music"
        }
    }

    var scriptName: String {
        switch self {
        case .spotify: return "Spotify"
        case .music: return "Music"
        }
    }

    /// Both apps post one of these whenever the song or play state changes.
    var notificationName: Notification.Name {
        switch self {
        case .spotify: return Notification.Name("com.spotify.client.PlaybackStateChanged")
        case .music: return Notification.Name("com.apple.Music.playerInfo")
        }
    }

    /// Never talk to an app that isn't running: AppleScript would launch it.
    var isRunning: Bool {
        !NSRunningApplication.runningApplications(withBundleIdentifier: bundleID).isEmpty
    }
}

struct Track: Equatable, Sendable {
    var title: String
    var artist: String
    var album: String
    var duration: TimeInterval
    var artworkURL: URL?

    var id: String { "\(artist)|\(title)|\(album)" }
}

struct PlayerSnapshot: Sendable {
    var app: PlayerApp
    var track: Track
    var isPlaying: Bool
    var position: TimeInterval
    var date: Date
}

struct LyricLine: Equatable, Sendable {
    let time: TimeInterval
    let text: String
}

enum LyricsStatus: Equatable {
    case idle, loading, found, missing
}
