import AppKit
import SwiftUI

enum IslandTheme: String, CaseIterable, Identifiable {
    case midnight, graphite, albumTint, glass

    var id: String { rawValue }

    var title: String {
        switch self {
        case .midnight: return "Midnight"
        case .graphite: return "Graphite"
        case .albumTint: return "Album tint"
        case .glass: return "Glass"
        }
    }
}

/// How the island looks while music plays and it isn't open.
enum MusicLook: String, CaseIterable, Identifiable {
    case pill, circle, small, tiny, line

    var id: String { rawValue }

    var title: String {
        switch self {
        case .pill: return "Pill"
        case .circle: return "Circle"
        case .small: return "Small pill"
        case .tiny: return "Tiny pill"
        case .line: return "Slim line"
        }
    }
}

enum IdleMode: String, CaseIterable, Identifiable {
    case hidden, clock, clockDate

    var id: String { rawValue }

    var title: String {
        switch self {
        case .hidden: return "Hide the island"
        case .clock: return "Clock"
        case .clockDate: return "Clock and date"
        }
    }
}

enum NepaliDateStyle: String, CaseIterable, Identifiable {
    case off, english, nepali

    var id: String { rawValue }

    var title: String {
        switch self {
        case .off: return "Off"
        case .english: return "Kartik 29"
        case .nepali: return "कात्तिक २९"
        }
    }
}

/// Everything set in Settings. Saved to UserDefaults as soon as it changes.
@MainActor
final class AppSettings: ObservableObject {
    static let shared = AppSettings()

    private let defaults = UserDefaults.standard

    @Published var theme: IslandTheme { didSet { defaults.set(theme.rawValue, forKey: "theme") } }
    @Published var musicLook: MusicLook { didSet { defaults.set(musicLook.rawValue, forKey: "musicLook") } }
    @Published var idleMode: IdleMode { didSet { defaults.set(idleMode.rawValue, forKey: "idleMode") } }
    @Published var nepaliDate: NepaliDateStyle { didSet { defaults.set(nepaliDate.rawValue, forKey: "nepaliDate") } }
    @Published var showLyrics: Bool { didSet { defaults.set(showLyrics, forKey: "showLyrics") } }
    @Published var scrollVolume: Bool { didSet { defaults.set(scrollVolume, forKey: "scrollVolume") } }
    @Published var shelfEnabled: Bool { didSet { defaults.set(shelfEnabled, forKey: "shelfEnabled") } }
    @Published var catchScreenshots: Bool { didSet { defaults.set(catchScreenshots, forKey: "catchScreenshots") } }
    @Published var clipboardEnabled: Bool { didSet { defaults.set(clipboardEnabled, forKey: "clipboardEnabled") } }
    @Published var clipboardRetentionHours: Int { didSet { defaults.set(clipboardRetentionHours, forKey: "clipboardRetentionHours") } }
    @Published var timerSound: Bool { didSet { defaults.set(timerSound, forKey: "timerSound") } }

    private init() {
        func flag(_ key: String, _ fallback: Bool) -> Bool {
            UserDefaults.standard.object(forKey: key) as? Bool ?? fallback
        }
        let d = UserDefaults.standard
        theme = IslandTheme(rawValue: d.string(forKey: "theme") ?? "") ?? .midnight
        musicLook = MusicLook(rawValue: d.string(forKey: "musicLook") ?? "") ?? .pill
        idleMode = IdleMode(rawValue: d.string(forKey: "idleMode") ?? "") ?? .hidden
        nepaliDate = NepaliDateStyle(rawValue: d.string(forKey: "nepaliDate") ?? "") ?? .off
        showLyrics = flag("showLyrics", true)
        scrollVolume = flag("scrollVolume", true)
        shelfEnabled = flag("shelfEnabled", true)
        catchScreenshots = flag("catchScreenshots", true)
        clipboardEnabled = flag("clipboardEnabled", true)
        let hours = d.integer(forKey: "clipboardRetentionHours")
        clipboardRetentionHours = hours > 0 ? hours : 168
        timerSound = flag("timerSound", true)
    }
}
