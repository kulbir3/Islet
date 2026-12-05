import Foundation

/// Synced lyrics from LRCLIB (https://lrclib.net).
enum LyricsService {
    private struct Item: Decodable {
        let syncedLyrics: String?
        let duration: Double?
    }

    static func fetch(for track: Track) async -> [LyricLine] {
        var items = [
            URLQueryItem(name: "artist_name", value: track.artist),
            URLQueryItem(name: "track_name", value: track.title),
        ]
        if !track.album.isEmpty { items.append(URLQueryItem(name: "album_name", value: track.album)) }
        if track.duration > 0 { items.append(URLQueryItem(name: "duration", value: String(Int(track.duration.rounded())))) }

        if let exact: Item = await request(path: "get", items: items),
           let synced = exact.syncedLyrics, !synced.isEmpty {
            return parse(synced)
        }

        // No exact match: search and take the closest one that has synced lyrics.
        let searchItems = [
            URLQueryItem(name: "artist_name", value: track.artist),
            URLQueryItem(name: "track_name", value: track.title),
        ]
        if let results: [Item] = await request(path: "search", items: searchItems) {
            let best = results.first { item in
                guard let synced = item.syncedLyrics, !synced.isEmpty else { return false }
                guard track.duration > 0, let d = item.duration else { return true }
                return abs(d - track.duration) <= 3
            }
            if let synced = best?.syncedLyrics { return parse(synced) }
        }
        return []
    }

    private static func request<T: Decodable>(path: String, items: [URLQueryItem]) async -> T? {
        var comps = URLComponents(string: "https://lrclib.net/api/\(path)")!
        comps.queryItems = items
        guard let url = comps.url else { return nil }

        var req = URLRequest(url: url, timeoutInterval: 8)
        req.setValue("Islet-macOS/0.1 (https://github.com/Prathambist/Islet)", forHTTPHeaderField: "User-Agent")

        guard let (data, response) = try? await URLSession.shared.data(for: req),
              (response as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return try? JSONDecoder().decode(T.self, from: data)
    }

    /// Turns "[01:23.45] some words" lines into timed lyrics. A line can have several timestamps.
    static func parse(_ lrc: String) -> [LyricLine] {
        var out: [LyricLine] = []
        for rawLine in lrc.split(whereSeparator: \.isNewline) {
            var line = Substring(rawLine)
            var times: [TimeInterval] = []

            while line.hasPrefix("["), let close = line.firstIndex(of: "]") {
                let tag = line[line.index(after: line.startIndex)..<close]
                let bits = tag.split(separator: ":")
                // Tags like [ar:Artist] fail the number check and are just dropped
                if bits.count == 2, let m = Double(bits[0]), let s = Double(bits[1]) {
                    times.append(m * 60 + s)
                }
                line = line[line.index(after: close)...]
            }

            let text = line.trimmingCharacters(in: .whitespaces)
            for t in times { out.append(LyricLine(time: t, text: text)) }
        }
        out.sort { $0.time < $1.time }
        return out
    }

    /// Index of the last line that has started by `time` (binary search).
    static func index(in lines: [LyricLine], at time: TimeInterval) -> Int? {
        var lo = 0, hi = lines.count - 1
        var answer: Int?
        while lo <= hi {
            let mid = (lo + hi) / 2
            if lines[mid].time <= time {
                answer = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return answer
    }
}
