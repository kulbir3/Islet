using System.Diagnostics;

namespace Islet.Mac
{
    /// <summary>
    /// Follows Spotify and Apple Music. macOS only gives apps these two through AppleScript;
    /// web players (YouTube Music, SoundCloud) sit behind a private system API and aren't available.
    /// </summary>
    public sealed class MacMediaSource : IDisposable
    {
        static readonly HttpClient http = new() { Timeout = TimeSpan.FromSeconds(10) };

        readonly Dictionary<PlayerApp, PlayerSnapshot?> latest = new();
        readonly Dictionary<PlayerApp, DateTimeOffset> readAt = new();
        readonly CancellationTokenSource stop = new();
        PlayerApp? active;
        string artworkKey = "";
        CoverImage? artwork;

        /// <summary>Fires when what is playing, or whether it is, changes. On a background thread.</summary>
        public event Action<TrackInfo?>? Changed;

        public TrackInfo? Current { get; private set; }

        public void Start() => _ = Task.Run(Loop);

        public void Dispose() => stop.Cancel();

        async Task Loop()
        {
            while (!stop.IsCancellationRequested)
            {
                try
                {
                    await RefreshAsync();
                }
                catch
                {
                    // A bad reading is skipped; the next one fixes it
                }

                try
                {
                    await Task.Delay(Current?.Playing == true ? 1500 : 4000, stop.Token);
                }
                catch (OperationCanceledException)
                {
                    return;
                }
            }
        }

        public async Task RefreshAsync()
        {
            foreach (var app in Enum.GetValues<PlayerApp>())
            {
                if (!IsRunning(app))
                {
                    latest[app] = null;
                    continue;
                }

                latest[app] = MacPlayers.Parse(app, await OsaScript.RunAsync(MacPlayers.ReadScript(app)));
                readAt[app] = DateTimeOffset.UtcNow;
            }

            // Whoever is playing wins; otherwise the one we were following, otherwise any that has a song
            PlayerApp? chosen = null;

            foreach (var (app, snapshot) in latest)
            {
                if (snapshot?.Playing == true)
                {
                    chosen = app;
                    break;
                }
            }

            if (chosen == null && active is PlayerApp followed && latest.GetValueOrDefault(followed) != null)
                chosen = followed;

            if (chosen == null)
            {
                foreach (var (app, snapshot) in latest)
                {
                    if (snapshot != null)
                    {
                        chosen = app;
                        break;
                    }
                }
            }

            active = chosen;
            var current = chosen is PlayerApp c ? latest[c] : null;
            var track = current == null ? null : await BuildAsync(current);

            if (!Same(track, Current))
            {
                Current = track;
                Changed?.Invoke(track);
            }
        }

        static bool IsRunning(PlayerApp app)
        {
            var found = Process.GetProcessesByName(MacPlayers.ProcessName(app));
            bool running = found.Length > 0;

            foreach (var p in found)
                p.Dispose();

            return running;
        }

        async Task<TrackInfo> BuildAsync(PlayerSnapshot s)
        {
            string key = $"{s.Artist}|{s.Title}|{s.Album}";

            if (key != artworkKey)
            {
                artworkKey = key;
                artwork = null;
                artwork = await LoadArtworkAsync(s);
            }

            bool spotify = s.App == PlayerApp.Spotify;

            return new TrackInfo(s.Title, s.Artist, s.Album, s.Playing, artwork, s.Position, s.Duration,
                readAt.GetValueOrDefault(s.App, DateTimeOffset.UtcNow),
                spotify ? MediaSource.Spotify : MediaSource.AppleMusic,
                MacPlayers.AppName(s.App), MacPlayers.ProcessName(s.App));
        }

        async Task<CoverImage?> LoadArtworkAsync(PlayerSnapshot s)
        {
            try
            {
                if (s.ArtworkUrl != null)
                {
                    var bytes = await http.GetByteArrayAsync(s.ArtworkUrl);
                    var cover = await Task.Run(() => CoverImage.Decode(bytes));

                    if (cover != null)
                        return cover;
                }

                return await ArtworkService.FindAsync(s.Artist, s.Title, MacPlayers.AppName(s.App));
            }
            catch
            {
                return null;
            }
        }

        /// <summary>The same song in the same state: position moves on its own, so it doesn't count.</summary>
        static bool Same(TrackInfo? a, TrackInfo? b) =>
            a == null || b == null
                ? a == b
                : a.Title == b.Title && a.Artist == b.Artist && a.Album == b.Album && a.Playing == b.Playing
                    && a.Source == b.Source && a.Duration == b.Duration
                    && Math.Abs((a.PositionAt(DateTimeOffset.UtcNow) - b.PositionAt(DateTimeOffset.UtcNow)).TotalSeconds) < 3
                    && ReferenceEquals(a.Artwork, b.Artwork);

        // ---------- Controls ----------

        async Task SendAsync(string command)
        {
            if (active is not PlayerApp app || !IsRunning(app))
                return;

            await OsaScript.RunAsync(MacPlayers.CommandScript(app, command));
            await Task.Delay(350);
            await RefreshAsync();
        }

        public Task PlayPauseAsync() => SendAsync("playpause");

        public Task NextAsync() => SendAsync("next track");

        public Task PreviousAsync() => SendAsync("previous track");

        public Task SeekAsync(TimeSpan position) => SendAsync(MacPlayers.SeekCommand(position));
    }
}
