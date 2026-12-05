import Foundation

/// Reads and controls Spotify and Apple Music through AppleScript.
/// The first call makes macOS ask for permission (Automation).
enum AppleScriptBridge {
    private static let queue = DispatchQueue(label: "islet.applescript")

    private static let spotifyScript = """
    with timeout of 3 seconds
        tell application "Spotify"
            try
                set s to player state as text
                if s is "stopped" then return "stopped"
                set t to current track
                set art to ""
                try
                    set art to artwork url of t
                end try
                return s & "|||" & (name of t) & "|||" & (artist of t) & "|||" & (album of t) & "|||" & (duration of t) & "|||" & (player position) & "|||" & art
            on error
                return "stopped"
            end try
        end tell
    end timeout
    """

    private static let musicScript = """
    with timeout of 3 seconds
        tell application "Music"
            try
                set s to player state as text
                if s is "stopped" then return "stopped"
                set t to current track
                return s & "|||" & (name of t) & "|||" & (artist of t) & "|||" & (album of t) & "|||" & (duration of t) & "|||" & (player position)
            on error
                return "stopped"
            end try
        end tell
    end timeout
    """

    static func run(_ source: String) async -> String? {
        await withCheckedContinuation { (cont: CheckedContinuation<String?, Never>) in
            queue.async {
                var error: NSDictionary?
                let script = NSAppleScript(source: source)
                let result = script?.executeAndReturnError(&error)
                if error != nil {
                    NSLog("Islet: AppleScript error: \(String(describing: error))")
                    cont.resume(returning: nil)
                    return
                }
                cont.resume(returning: result?.stringValue)
            }
        }
    }

    static func snapshot(for app: PlayerApp) async -> PlayerSnapshot? {
        let source = app == .spotify ? spotifyScript : musicScript
        guard let raw = await run(source), raw != "stopped" else { return nil }

        let parts = raw.components(separatedBy: "|||")
        guard parts.count >= 6 else { return nil }

        func number(_ text: String) -> Double {
            // Some locales write 12,5 instead of 12.5
            Double(text.replacingOccurrences(of: ",", with: ".").trimmingCharacters(in: .whitespaces)) ?? 0
        }

        // Spotify gives the length in milliseconds, Music in seconds.
        let duration = app == .spotify ? number(parts[4]) / 1000 : number(parts[4])

        var artwork: URL?
        if parts.count > 6, !parts[6].isEmpty {
            artwork = URL(string: parts[6].replacingOccurrences(of: "http://", with: "https://"))
        }

        return PlayerSnapshot(
            app: app,
            track: Track(title: parts[1], artist: parts[2], album: parts[3], duration: duration, artworkURL: artwork),
            isPlaying: parts[0] == "playing",
            position: number(parts[5]),
            date: Date()
        )
    }
}
