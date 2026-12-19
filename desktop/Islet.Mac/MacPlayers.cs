using System.Globalization;

namespace Islet.Mac
{
    public enum PlayerApp
    {
        Spotify,
        Music
    }

    /// <summary>One reading of a player: what it is playing and where it is in it.</summary>
    public sealed record PlayerSnapshot(
        PlayerApp App,
        string Title,
        string Artist,
        string Album,
        TimeSpan Duration,
        Uri? ArtworkUrl,
        bool Playing,
        TimeSpan Position);

    /// <summary>How to ask Spotify and Apple Music what is playing, and how to read the answer.</summary>
    public static class MacPlayers
    {
        public const string Separator = "|||";

        public static string AppName(PlayerApp app) => app == PlayerApp.Spotify ? "Spotify" : "Music";

        /// <summary>The process name macOS lists the app under; asking an app that isn't running would launch it.</summary>
        public static string ProcessName(PlayerApp app) => AppName(app);

        const string SpotifyScript = """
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
            """;

        const string MusicScript = """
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
            """;

        public static string ReadScript(PlayerApp app) => app == PlayerApp.Spotify ? SpotifyScript : MusicScript;

        /// <summary>The answer to <see cref="ReadScript"/>, or null when nothing is playing or the answer isn't one.</summary>
        public static PlayerSnapshot? Parse(PlayerApp app, string? raw)
        {
            if (string.IsNullOrWhiteSpace(raw) || raw == "stopped")
                return null;

            var parts = raw.Split(Separator);

            if (parts.Length < 6)
                return null;

            // Spotify gives the length in milliseconds, Music in seconds
            double length = Number(parts[4]);
            var duration = TimeSpan.FromSeconds(app == PlayerApp.Spotify ? length / 1000 : length);

            Uri? art = null;

            if (parts.Length > 6 && parts[6].Length > 0)
                Uri.TryCreate(parts[6].Replace("http://", "https://"), UriKind.Absolute, out art);

            return new PlayerSnapshot(app, parts[1], parts[2], parts[3], duration, art, parts[0] == "playing",
                TimeSpan.FromSeconds(Number(parts[5])));
        }

        /// <summary>Some locales write 12,5 instead of 12.5.</summary>
        static double Number(string text) =>
            double.TryParse(text.Replace(',', '.').Trim(), NumberStyles.Float, CultureInfo.InvariantCulture, out var n) ? n : 0;

        public static string CommandScript(PlayerApp app, string command) =>
            $"tell application \"{AppName(app)}\" to {command}";

        public static string SeekCommand(TimeSpan position) =>
            string.Create(CultureInfo.InvariantCulture, $"set player position to {position.TotalSeconds:0.00}");
    }
}
