namespace Islet.Mac
{
    public enum IslandPage
    {
        Now,
        Timer,
        Shelf,
        Clipboard,
        Stats
    }

    /// <summary>What the closed island shows.</summary>
    public enum CompactKind
    {
        Music,
        Timer,
        Idle,
        Message
    }

    /// <summary>A short message or level that takes over the closed island for a moment, like a volume change.</summary>
    public sealed record Hud(string Text, string Symbol, double? Level = null);

    /// <summary>
    /// Everything the island knows and does, apart from how it looks. The window listens to <see cref="Changed"/>
    /// and draws; it calls these methods for clicks, hover and scrolling. All of it is called on the UI thread.
    /// </summary>
    public sealed class IslandModel : IDisposable
    {
        static readonly TimeSpan CollapseDelay = TimeSpan.FromMilliseconds(350);

        readonly MacMediaSource media = new();
        readonly ScreenshotFolderWatcher screenshots = new();
        DateTime collapseAt = DateTime.MaxValue;
        DateTime hudUntil = DateTime.MinValue;
        DateTime lastCounted = DateTime.Now;
        DateTime lastSaved = DateTime.Now;
        DateTime lastPruned = DateTime.Now;
        long clipboardChange;
        string lyricsKey = "";
        bool hovering;
        bool revealed;

        public IslandModel()
        {
            string folder = AppSettings.Folder;
            Directory.CreateDirectory(folder);

            Clipboard = new ClipboardHistory(folder) { Retention = TimeSpan.FromHours(AppSettings.Current.ClipboardRetentionHours) };
            Shelf = new FileShelf(folder);
            Stats = new ListeningStats(folder);
            Timer.Restore(CountdownStore.Load(CountdownStore.DefaultPath));
            Timer.Changed += OnTimerChanged;
        }

        public AppSettings Settings => AppSettings.Current;
        public CountdownTimer Timer { get; } = new();
        public ClipboardHistory Clipboard { get; }
        public FileShelf Shelf { get; }
        public ListeningStats Stats { get; }

        public TrackInfo? Track { get; private set; }
        public IReadOnlyList<LyricsService.Line>? Lyrics { get; private set; }
        public Hud? Hud { get; private set; }
        public IslandPage Page { get; private set; }
        public bool Expanded { get; private set; }
        public WeatherService.Weather? Weather { get; private set; }

        /// <summary>The state changed in a way the window should draw. May come from any thread; the window moves it to its own.</summary>
        public event Action? Changed;

        public void Start()
        {
            media.Changed += OnTrack;
            media.Start();

            screenshots.Taken += OnScreenshot;
            if (Settings.ShelfEnabled && Settings.CatchScreenshots)
                screenshots.Start();

            clipboardChange = MacPasteboard.ChangeCount;
            _ = RefreshWeatherAsync();
        }

        public void Dispose()
        {
            Save();
            media.Dispose();
            screenshots.Dispose();
            Clipboard.Dispose();
        }

        public void Save()
        {
            Stats.Save();
            Clipboard.Flush();
            CountdownStore.Save(CountdownStore.DefaultPath, Timer.Snapshot);
        }

        // ---------- What is shown ----------

        public CompactKind Compact =>
            Hud != null ? CompactKind.Message
            : Track != null ? CompactKind.Music
            : Timer.State != CountdownState.Idle ? CompactKind.Timer
            : CompactKind.Idle;

        /// <summary>Whether the island is on screen at all: not when nothing plays and idle is set to hide.</summary>
        public bool Visible =>
            Compact != CompactKind.Idle || Settings.IdleMode != IdleMode.Hide || revealed || Expanded;

        public string LyricText(DateTimeOffset now) =>
            Track != null && Lyrics != null && Settings.ShowLyrics
                ? LyricsService.LineAt(Lyrics, Track.PositionAt(now))?.Text ?? ""
                : "";

        /// <summary>The size of the closed island in points. A Mac with a notch grows it from the notch, so its middle stays empty.</summary>
        public static (double Width, double Height) CompactSize(CompactKind kind, MusicLook look, IdleMode idle, double notchWidth)
        {
            bool notch = notchWidth > 0;
            double bar = notch ? 32 : 32;

            switch (kind)
            {
                case CompactKind.Message:
                    return (notch ? notchWidth + 220 : 240, bar);
                case CompactKind.Timer:
                    return (notch ? notchWidth + 140 : 170, bar);
                case CompactKind.Music:
                    // Behind a notch there's no room for a disc or a line
                    if (notch && look is MusicLook.Disc or MusicLook.Line)
                        look = MusicLook.Pill;

                    return look switch
                    {
                        MusicLook.Disc => (34, 34),
                        MusicLook.Small => (notch ? notchWidth + 100 : 170, 28),
                        MusicLook.Tiny => (notch ? notchWidth + 64 : 96, 24),
                        MusicLook.Line => (190, 6),
                        _ => (notch ? notchWidth + 140 : 230, bar)
                    };
                default:
                    return idle switch
                    {
                        IdleMode.Circle => (34, 34),
                        IdleMode.ClockWeather => (notch ? notchWidth + 230 : 210, 30),
                        IdleMode.Clock => (notch ? notchWidth + 150 : 120, 30),
                        _ => (notch ? notchWidth + 110 : 96, 28)
                    };
            }
        }

        public static (double Width, double Height) ExpandedSize => (420, 210);

        // ---------- Hover and pages ----------

        public void Hover(bool inside)
        {
            hovering = inside;

            if (inside)
            {
                collapseAt = DateTime.MaxValue;
                SetExpanded(true);
            }
            else
            {
                ScheduleCollapse(CollapseDelay);
            }
        }

        public void SetPage(IslandPage page)
        {
            Page = page;
            Changed?.Invoke();
        }

        /// <summary>Opens the island on a page for a few seconds, even when it is hidden.</summary>
        public void Reveal(IslandPage page, double seconds = 6)
        {
            revealed = true;
            Page = page;
            SetExpanded(true);
            ScheduleCollapse(TimeSpan.FromSeconds(seconds));
        }

        void SetExpanded(bool expanded)
        {
            if (Expanded == expanded)
            {
                Changed?.Invoke();
                return;
            }

            Expanded = expanded;

            if (!expanded)
            {
                Page = IslandPage.Now;
                revealed = false;
            }

            Changed?.Invoke();
        }

        void ScheduleCollapse(TimeSpan after) => collapseAt = DateTime.Now + after;

        // ---------- Messages ----------

        public void ShowHud(string text, string symbol, double? level = null, double seconds = 1.6)
        {
            Hud = new Hud(text, symbol, level);
            hudUntil = DateTime.Now.AddSeconds(seconds);
            Changed?.Invoke();
        }

        // ---------- Called by the window about four times a second ----------

        public void Tick()
        {
            var now = DateTime.Now;

            Timer.Update();

            if (Timer.State == CountdownState.Ringing && !(Expanded && Page == IslandPage.Timer))
            {
                // A timer that ends opens the island and keeps it open until it is dismissed
                revealed = true;
                Page = IslandPage.Timer;
                Expanded = true;
                collapseAt = DateTime.MaxValue;
            }

            if (Hud != null && now >= hudUntil)
                Hud = null;

            if (Expanded && !hovering && now >= collapseAt && Timer.State != CountdownState.Ringing)
            {
                collapseAt = DateTime.MaxValue;
                SetExpanded(false);
            }

            CountListening(now);
            PollClipboard(now);

            if (now - lastSaved > TimeSpan.FromMinutes(1))
            {
                lastSaved = now;
                Save();
            }

            Changed?.Invoke();
        }

        void CountListening(DateTime now)
        {
            double gap = (now - lastCounted).TotalSeconds;
            lastCounted = now;
            var track = Track;

            // A long gap means the Mac was asleep, not that music played all that time
            if (track is { Playing: true } && gap is > 0 and < 5 && ListeningStats.Counts(track))
            {
                Stats.Add(now, track.Artist, track.Title, TimeSpan.FromSeconds(gap), track.Album, track.Artwork,
                    track.Site ?? track.SourceName, track.PositionAt(DateTimeOffset.Now));
            }
        }

        // ---------- Clipboard ----------

        void PollClipboard(DateTime now)
        {
            if (now - lastPruned > TimeSpan.FromMinutes(10))
            {
                lastPruned = now;
                Clipboard.Retention = TimeSpan.FromHours(Settings.ClipboardRetentionHours);
                Clipboard.Prune();
            }

            if (!Settings.ClipboardHistoryEnabled)
                return;

            long change = MacPasteboard.ChangeCount;

            if (change == clipboardChange)
                return;

            clipboardChange = change;

            if (MacPasteboard.HasPrivateContent())
                return;

            Clipboard.Add(MacPasteboard.ReadText());
        }

        /// <summary>Copies an entry from the history back to the clipboard.</summary>
        public void CopyBack(ClipboardEntry entry)
        {
            MacPasteboard.WriteText(entry.Text);
            clipboardChange = MacPasteboard.ChangeCount;
            ShowHud("Copied", "doc.on.doc");
        }

        // ---------- Playback ----------

        void OnTrack(TrackInfo? track)
        {
            Track = track;
            string key = track == null ? "" : $"{track.Artist}|{track.Title}|{track.Album}";

            if (key != lyricsKey)
            {
                lyricsKey = key;
                Lyrics = null;

                if (track != null && Settings.ShowLyrics)
                    _ = LoadLyricsAsync(track, key);

                // A new song: open for a moment so you see it
                if (track?.Playing == true && !Expanded)
                {
                    revealed = true;
                    SetExpanded(true);
                    ScheduleCollapse(TimeSpan.FromSeconds(3.5));
                }
            }

            Changed?.Invoke();
        }

        async Task LoadLyricsAsync(TrackInfo track, string key)
        {
            try
            {
                var lines = await LyricsService.GetAsync(track.Artist, track.Title, track.Album, track.Duration, fromBrowser: false);

                if (key == lyricsKey)
                {
                    Lyrics = lines;
                    Changed?.Invoke();
                }
            }
            catch
            {
                // No connection: the song just has no lyrics for now
            }
        }

        public Task PlayPauseAsync() => media.PlayPauseAsync();
        public Task NextAsync() => media.NextAsync();
        public Task PreviousAsync() => media.PreviousAsync();
        public Task SeekAsync(TimeSpan position) => media.SeekAsync(position);

        // ---------- Timer ----------

        void OnTimerChanged()
        {
            CountdownStore.Save(CountdownStore.DefaultPath, Timer.Snapshot);
            Changed?.Invoke();
        }

        public void StartTimer(int minutes, bool focus = false)
        {
            Timer.Start(TimeSpan.FromMinutes(minutes), focus);
            Reveal(IslandPage.Timer);
        }

        // ---------- Shelf ----------

        public void Drop(IEnumerable<string> paths)
        {
            if (!Settings.ShelfEnabled)
                return;

            Shelf.Add(paths);
            Reveal(IslandPage.Shelf, 3);
        }

        void OnScreenshot(string path)
        {
            if (!Settings.ShelfEnabled || !Settings.CatchScreenshots)
                return;

            // The file may still be being written
            Task.Delay(400).ContinueWith(_ =>
            {
                Shelf.Add(new[] { path });
                ShowHud("Screenshot added", "photo", seconds: 2.2);
            });
        }

        // ---------- Volume ----------

        float volume = 0.5f;
        DateTime volumeKnownAt = DateTime.MinValue;
        double pendingVolume;
        bool volumeFetching;
        CancellationTokenSource? volumeSend;

        /// <summary>Scrolling up raises the volume. <paramref name="steps"/> is in "mouse wheel clicks", 1 being 5%.</summary>
        public async void ScrollVolume(double steps)
        {
            if (!Settings.ScrollVolumeEnabled)
                return;

            pendingVolume += steps * 0.05;

            if (DateTime.Now - volumeKnownAt > TimeSpan.FromSeconds(4))
            {
                if (volumeFetching)
                    return;

                volumeFetching = true;
                var current = await MacVolume.GetAsync();
                volumeFetching = false;
                volumeKnownAt = DateTime.Now;

                if (current is not float level)
                {
                    pendingVolume = 0;
                    return;
                }

                volume = level;
            }

            volume = Math.Clamp(volume + (float)pendingVolume, 0f, 1f);
            pendingVolume = 0;
            ShowHud($"{(int)Math.Round(volume * 100)}", volume <= 0.001f ? "speaker.slash.fill" : "speaker.wave.2.fill", volume, 1.4);

            volumeSend?.Cancel();
            var cts = volumeSend = new CancellationTokenSource();
            float target = volume;

            try
            {
                await Task.Delay(60, cts.Token);
                await MacVolume.SetAsync(target);
                volumeKnownAt = DateTime.Now;
            }
            catch (OperationCanceledException)
            {
            }
        }

        // ---------- Weather ----------

        public async Task RefreshWeatherAsync()
        {
            try
            {
                var s = Settings;

                if (s.WeatherLatitude is double lat && s.WeatherLongitude is double lon)
                {
                    Weather = await WeatherService.GetCurrentAsync(lat, lon, s.UseFahrenheit);
                    Changed?.Invoke();
                }
            }
            catch
            {
            }
        }
    }
}
