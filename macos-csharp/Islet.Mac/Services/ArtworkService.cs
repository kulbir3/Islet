using System.Net.Http;
using System.Text.Json;

namespace Islet.Mac.Services;

public sealed class ArtworkService
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(12) };
    private readonly string _folder = Path.Combine(AppStore.Root, "Artwork");

    public async Task<string?> FindAsync(string artist, string title)
    {
        if (string.IsNullOrWhiteSpace(title)) return null;
        Directory.CreateDirectory(_folder);
        var key = Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(
            System.Text.Encoding.UTF8.GetBytes($"{artist}|{title}")))[..20];
        var file = Path.Combine(_folder, key + ".jpg");
        if (File.Exists(file) && new FileInfo(file).Length > 1000) return file;

        var url = "https://itunes.apple.com/search?entity=song&limit=8&term="
            + Uri.EscapeDataString($"{artist} {title}");
        using var response = await Http.GetAsync(url);
        response.EnsureSuccessStatusCode();
        using var json = JsonDocument.Parse(await response.Content.ReadAsStringAsync());
        foreach (var item in json.RootElement.GetProperty("results").EnumerateArray())
        {
            var track = item.TryGetProperty("trackName", out var t) ? t.GetString() ?? "" : "";
            var performer = item.TryGetProperty("artistName", out var a) ? a.GetString() ?? "" : "";
            if (!track.Contains(title, StringComparison.OrdinalIgnoreCase)
                && !title.Contains(track, StringComparison.OrdinalIgnoreCase)) continue;
            if (!string.IsNullOrWhiteSpace(artist)
                && !performer.Contains(artist, StringComparison.OrdinalIgnoreCase)
                && !artist.Contains(performer, StringComparison.OrdinalIgnoreCase)) continue;
            if (!item.TryGetProperty("artworkUrl100", out var image)) continue;
            var imageUrl = (image.GetString() ?? "").Replace("100x100bb", "600x600bb");
            if (string.IsNullOrWhiteSpace(imageUrl)) continue;
            var bytes = await Http.GetByteArrayAsync(imageUrl);
            if (bytes.Length < 1000) continue;
            await File.WriteAllBytesAsync(file, bytes);
            return file;
        }
        return null;
    }
}