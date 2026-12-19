using System.Text.Json;

namespace Islet.Mac.Services;

public sealed record NowPlayingInfo(
    string Player, string Title, string Artist, string Album,
    bool IsPlaying, double PositionSeconds, double DurationSeconds)
{
    public static NowPlayingInfo Empty => new("None", "Nothing playing", "Open Music or Spotify", "", false, 0, 0);
    public bool HasTrack => !string.IsNullOrWhiteSpace(Title) && Title != "Nothing playing";
}

public sealed class MacMediaController
{
    private const string MusicQuery = """
        tell application "Music"
          if it is running then
            if player state is stopped then return "STOPPED"
            set t to current track
            return (name of t) & tab & (artist of t) & tab & (album of t) & tab & (player state as text) & tab & (player position as text) & tab & (duration of t as text)
          end if
          return "STOPPED"
        end tell
        """;

    private const string SpotifyQuery = """
        tell application "Spotify"
          if it is running then
            if player state is stopped then return "STOPPED"
            set t to current track
            return (name of t) & tab & (artist of t) & tab & (album of t) & tab & (player state as text) & tab & (player position as text) & tab & (duration of t as text)
          end if
          return "STOPPED"
        end tell
        """;

    public async Task<NowPlayingInfo> GetNowPlayingAsync()
    {
        foreach (var app in new[] { ("Spotify", SpotifyQuery), ("Music", MusicQuery) })
        {
            try
            {
                var raw = await MacProcess.AppleScriptAsync(app.Item2);
                if (string.IsNullOrWhiteSpace(raw) || raw == "STOPPED") continue;
                var p = raw.Split('\t');
                if (p.Length < 6) continue;
                return new NowPlayingInfo(app.Item1, p[0], p[1], p[2],
                    p[3].Contains("playing", StringComparison.OrdinalIgnoreCase),
                    Parse(p[4]), Parse(p[5]) / (app.Item1 == "Spotify" ? 1000d : 1d));
            }
            catch { /* The other player may still be available. */ }
        }
        return NowPlayingInfo.Empty;
    }

    public Task PlayPauseAsync(string player) => ControlAsync(player, "playpause");
    public Task NextAsync(string player) => ControlAsync(player, "next track");
    public Task PreviousAsync(string player) => ControlAsync(player, "previous track");

    public Task SetShuffleAsync(string player, bool enabled)
    {
        var app = player == "Spotify" ? "Spotify" : "Music";
        var command = app == "Spotify"
            ? $"tell application \\"Spotify\\" to set shuffling to {enabled.ToString().ToLowerInvariant()}"
            : $"tell application \\"Music\\" to set shuffle enabled to {enabled.ToString().ToLowerInvariant()}";
        return MacProcess.AppleScriptAsync(command);
    }

    public Task SetRepeatAsync(string player, bool enabled)
    {
        var app = player == "Spotify" ? "Spotify" : "Music";
        var command = app == "Spotify"
            ? $"tell application \\"Spotify\\" to set repeating to {enabled.ToString().ToLowerInvariant()}"
            : $"tell application \\"Music\\" to set song repeat to {(enabled ? "all" : "off")}";
        return MacProcess.AppleScriptAsync(command);
    }

    public Task SeekAsync(string player, double seconds)
    {
        var app = player == "Spotify" ? "Spotify" : "Music";
        var value = Math.Max(0, seconds).ToString("0.0", System.Globalization.CultureInfo.InvariantCulture);
        return MacProcess.AppleScriptAsync($"tell application \\"{app}\\" to set player position to {value}");
    }

    private static Task ControlAsync(string player, string command)
    {
        var app = player == "Spotify" ? "Spotify" : "Music";
        return MacProcess.AppleScriptAsync($"tell application \"{app}\" to {command}");
    }

    public async Task SetVolumeAsync(int volume)
    {
        volume = Math.Clamp(volume, 0, 100);
        await MacProcess.AppleScriptAsync($"set volume output volume {volume}");
    }

    public async Task<int> GetVolumeAsync()
    {
        var value = await MacProcess.AppleScriptAsync("output volume of (get volume settings)");
        return int.TryParse(value, out var volume) ? volume : 50;
    }

    private static double Parse(string value) =>
        double.TryParse(value, System.Globalization.NumberStyles.Any,
            System.Globalization.CultureInfo.InvariantCulture, out var number) ? number : 0;
}