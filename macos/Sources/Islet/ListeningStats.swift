import AppKit
import SwiftUI

struct PlayRecord: Codable, Identifiable, Equatable {
    var id = UUID()
    var title: String
    var artist: String
    var album: String
    var seconds: Double
    var date: Date
}

struct StatRow: Identifiable {
    let id: String
    let name: String
    let detail: String
    let count: Int
}

enum StatKind: String, CaseIterable, Identifiable {
    case songs = "Songs"
    case artists = "Artists"
    case albums = "Albums"

    var id: String { rawValue }
}

/// What you listened to, counted on this Mac only. A song counts once it has played for half
/// its length, or four minutes, or half a minute for a short one.
@MainActor
final class ListeningStats: ObservableObject {
    static let shared = ListeningStats()

    /// The window the stats look at.
    static let days = 35

    @Published private(set) var plays: [PlayRecord] = []

    private var fileURL: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return base.appendingPathComponent("Islet", isDirectory: true).appendingPathComponent("plays.json")
    }

    private init() {
        if let data = try? Data(contentsOf: fileURL),
           let saved = try? JSONDecoder().decode([PlayRecord].self, from: data) {
            plays = saved
        }
    }

    func record(_ track: Track) {
        plays.append(PlayRecord(
            title: track.title, artist: track.artist, album: track.album,
            seconds: track.duration, date: Date()
        ))
        // A year is plenty
        let cutoff = Date().addingTimeInterval(-365 * 86400)
        plays.removeAll { $0.date < cutoff }
        save()
    }

    func clear() {
        plays = []
        save()
    }

    private func save() {
        guard let data = try? JSONEncoder().encode(plays) else { return }
        let dir = fileURL.deletingLastPathComponent()
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try? data.write(to: fileURL, options: .atomic)
    }

    // MARK: Numbers

    var recent: [PlayRecord] {
        let cutoff = Date().addingTimeInterval(-Double(Self.days) * 86400)
        return plays.filter { $0.date >= cutoff }
    }

    func rows(_ kind: StatKind) -> [StatRow] {
        var counts: [String: (name: String, detail: String, count: Int)] = [:]
        for p in recent {
            let key: String, name: String, detail: String
            switch kind {
            case .songs:
                key = "\(p.artist)|\(p.title)"; name = p.title; detail = p.artist
            case .artists:
                key = p.artist; name = p.artist; detail = ""
            case .albums:
                if p.album.isEmpty { continue }
                key = "\(p.artist)|\(p.album)"; name = p.album; detail = p.artist
            }
            var entry = counts[key] ?? (name, detail, 0)
            entry.count += 1
            counts[key] = entry
        }
        return counts
            .map { StatRow(id: $0.key, name: $0.value.name, detail: $0.value.detail, count: $0.value.count) }
            .sorted { $0.count != $1.count ? $0.count > $1.count : $0.name < $1.name }
    }

    var totalMinutes: Int { Int(recent.reduce(0) { $0 + $1.seconds } / 60) }

    var busiestDay: (date: Date, count: Int)? {
        let cal = Calendar.current
        let byDay = Dictionary(grouping: recent) { cal.startOfDay(for: $0.date) }
        return byDay.map { ($0.key, $0.value.count) }.max { $0.1 < $1.1 }
    }
}

// MARK: - Window

struct StatsView: View {
    @ObservedObject private var stats = ListeningStats.shared
    @State private var kind: StatKind = .songs

    var body: some View {
        VStack(spacing: 0) {
            highlights
            Divider()

            Picker("", selection: $kind) {
                ForEach(StatKind.allCases) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .padding(12)

            let rows = stats.rows(kind)
            if rows.isEmpty {
                VStack {
                    Spacer()
                    Text("Nothing counted yet").font(.headline)
                    Text("Play something in Spotify or Music and it shows up here.")
                        .foregroundStyle(.secondary)
                    Spacer()
                }
                .frame(maxWidth: .infinity)
            } else {
                List(Array(rows.prefix(50).enumerated()), id: \.element.id) { index, row in
                    HStack(spacing: 12) {
                        Text("\(index + 1)")
                            .font(.system(size: 13, weight: .semibold).monospacedDigit())
                            .foregroundStyle(.secondary)
                            .frame(width: 26, alignment: .trailing)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(row.name).lineLimit(1)
                            if !row.detail.isEmpty {
                                Text(row.detail).font(.system(size: 11)).foregroundStyle(.secondary).lineLimit(1)
                            }
                        }
                        Spacer()
                        Text(row.count == 1 ? "1 play" : "\(row.count) plays")
                            .font(.system(size: 12).monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                }
                .listStyle(.plain)
            }

            Divider()
            HStack {
                Button("Copy recap picture") { copyRecap() }
                    .disabled(stats.recent.isEmpty)
                Button("Save recap picture…") { saveRecap() }
                    .disabled(stats.recent.isEmpty)
                Spacer()
                Button("Reset stats", role: .destructive) { stats.clear() }
                    .disabled(stats.plays.isEmpty)
            }
            .padding(12)
        }
        .frame(minWidth: 420, minHeight: 520)
    }

    private var highlights: some View {
        HStack(spacing: 0) {
            highlight("\(stats.recent.count)", "plays")
            highlight("\(stats.totalMinutes / 60)h \(stats.totalMinutes % 60)m", "listened")
            highlight(stats.rows(.artists).first?.name ?? "–", "top artist")
            highlight(
                stats.busiestDay.map { $0.date.formatted(.dateTime.month(.abbreviated).day()) } ?? "–",
                "busiest day"
            )
        }
        .padding(.vertical, 14)
    }

    private func highlight(_ value: String, _ label: String) -> some View {
        VStack(spacing: 3) {
            Text(value).font(.system(size: 17, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.6)
            Text(label).font(.system(size: 11)).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 6)
    }

    // MARK: Recap picture

    private func recapImage() -> NSImage? {
        let card = RecapCard(
            plays: stats.recent.count,
            minutes: stats.totalMinutes,
            songs: Array(stats.rows(.songs).prefix(5)),
            artists: Array(stats.rows(.artists).prefix(5))
        )
        let renderer = ImageRenderer(content: card)
        renderer.scale = 2
        return renderer.nsImage
    }

    private func copyRecap() {
        guard let image = recapImage() else { return }
        NSPasteboard.general.clearContents()
        NSPasteboard.general.writeObjects([image])
    }

    private func saveRecap() {
        guard let image = recapImage(),
              let tiff = image.tiffRepresentation,
              let png = NSBitmapImageRep(data: tiff)?.representation(using: .png, properties: [:]) else { return }
        let panel = NSSavePanel()
        panel.nameFieldStringValue = "Islet recap.png"
        panel.allowedContentTypes = [.png]
        if panel.runModal() == .OK, let url = panel.url {
            try? png.write(to: url)
        }
    }
}

/// The picture you can share.
struct RecapCard: View {
    let plays: Int
    let minutes: Int
    let songs: [StatRow]
    let artists: [StatRow]

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("My last \(ListeningStats.days) days")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(.white.opacity(0.7))
            Text("\(plays) plays · \(minutes / 60)h \(minutes % 60)m")
                .font(.system(size: 24, weight: .bold, design: .rounded))
                .foregroundStyle(.white)

            list("Top songs", songs)
            list("Top artists", artists)

            Spacer(minLength: 0)
            Text("Islet")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(.white.opacity(0.5))
        }
        .padding(26)
        .frame(width: 340, height: 460, alignment: .topLeading)
        .background(
            LinearGradient(
                colors: [Color(red: 0.36, green: 0.30, blue: 0.95), Color(red: 0.08, green: 0.07, blue: 0.20)],
                startPoint: .topLeading, endPoint: .bottomTrailing
            )
        )
    }

    private func list(_ title: String, _ rows: [StatRow]) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(title).font(.system(size: 12, weight: .semibold)).foregroundStyle(.white.opacity(0.6))
            ForEach(Array(rows.enumerated()), id: \.element.id) { i, row in
                HStack(spacing: 8) {
                    Text("\(i + 1)").frame(width: 14, alignment: .trailing).foregroundStyle(.white.opacity(0.6))
                    Text(row.name).lineLimit(1).foregroundStyle(.white)
                    Spacer(minLength: 4)
                    Text("\(row.count)").foregroundStyle(.white.opacity(0.6))
                }
                .font(.system(size: 13).monospacedDigit())
            }
        }
    }
}
