using System.Net.Http;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Islet.Mac.Services;

public sealed record LyricLine(TimeSpan Time, string Text);

public sealed class LyricsService
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(12) };
    private readonly string _cacheDirectory = Path.Combine(AppStore.Root, "Lyrics");

    public async Task<IReadOnlyList<LyricLine>> FindAsync(string artist, string title, string album, double duration)
    {
        Directory.CreateDirectory(_cacheDirectory);
        var key = Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(
            System.Text.Encoding.UTF8.GetBytes($"{artist}|{title}")))[..20];
        var cache = Path.Combine(_cacheDirectory, key + ".json");
        if (File.Exists(cache))
        {
            try
            {
                var saved = JsonSerializer.Deserialize<List<LyricLine>>(await File.ReadAllTextAsync(cache));
                if (saved is { Count: > 0 }) return saved;
            }
            catch { }
        }

        var query = "https://lrclib.net/api/search?track_name=" + Uri.EscapeDataString(title)
            + "&artist_name=" + Uri.EscapeDataString(artist);
        using var request = new HttpRequestMessage(HttpMethod.Get, query);
        request.Headers.UserAgent.ParseAdd("Islet-macOS/1.0 (https://github.com/kulbir3/Islet)");
        using var response = await Http.SendAsync(request);
        response.EnsureSuccessStatusCode();
        using var doc = JsonDocument.Parse(await response.Content.ReadAsStringAsync());

        JsonElement? best = null;
        var bestScore = double.MaxValue;
        foreach (var item in doc.RootElement.EnumerateArray())
        {
            if (!item.TryGetProperty("syncedLyrics", out var lyrics) || lyrics.ValueKind != JsonValueKind.String) continue;
            var a = item.TryGetProperty("artistName", out var artistValue) ? artistValue.GetString() ?? "" : "";
            var t = item.TryGetProperty("trackName", out var titleValue) ? titleValue.GetString() ?? "" : "";
            var d = item.TryGetProperty("duration", out var durationValue) ? durationValue.GetDouble() : 0;
            var score = (a.Equals(artist, StringComparison.OrdinalIgnoreCase) ? 0 : 20)
                + (t.Equals(title, StringComparison.OrdinalIgnoreCase) ? 0 : 10)
                + (duration > 0 && d > 0 ? Math.Abs(duration - d) : 0);
            if (score < bestScore) { best = item; bestScore = score; }
        }

        if (best is null) return Array.Empty<LyricLine>();
        var synced = best.Value.GetProperty("syncedLyrics").GetString() ?? "";
        var lines = Parse(synced);
        if (lines.Count > 0)
            await File.WriteAllTextAsync(cache, JsonSerializer.Serialize(lines));
        return lines;
    }

    private static IReadOnlyList<LyricLine> Parse(string text)
    {
        var result = new List<LyricLine>();
        var pattern = new Regex(@"\[(\d{1,2}):(\d{2}(?:\.\d{1,3})?)\](.*)");
        foreach (var line in text.Split('\n'))
        {
            var match = pattern.Match(line.Trim());
            if (!match.Success) continue;
            if (!double.TryParse(match.Groups[1].Value, out var minutes)
                || !double.TryParse(match.Groups[2].Value, System.Globalization.NumberStyles.Any,
                    System.Globalization.CultureInfo.InvariantCulture, out var seconds)) continue;
            var words = match.Groups[3].Value.Trim();
            if (words.Length > 0)
                result.Add(new LyricLine(TimeSpan.FromSeconds(minutes * 60 + seconds), words));
        }
        return result.OrderBy(x => x.Time).ToArray();
    }
}