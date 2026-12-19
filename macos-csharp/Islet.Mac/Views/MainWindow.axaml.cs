using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using Islet.Mac.Services;

namespace Islet.Mac.Views;

public partial class MainWindow : Window
{
    private readonly MacMediaController _media = new();
    private readonly LyricsService _lyrics = new();
    private readonly ArtworkService _artwork = new();
    private readonly MacIntegrations _mac = new();
    private readonly MacSystemService _system = new();
    private AppSettings _settings = AppStore.Load(AppStore.SettingsPath, new AppSettings());
    private List<ListeningEntry> _history = AppStore.Load(AppStore.StatsPath, new List<ListeningEntry>());
    private List<ClipboardEntry> _clipboard = AppStore.Load(AppStore.ClipboardPath, new List<ClipboardEntry>());
    private NowPlayingInfo _current = NowPlayingInfo.Empty;
    private readonly DispatcherTimer _poll = new() { Interval = TimeSpan.FromSeconds(2) };
    private readonly DispatcherTimer _clock = new() { Interval = TimeSpan.FromSeconds(1) };
    private readonly DispatcherTimer _countdown = new() { Interval = TimeSpan.FromSeconds(1) };
    private DateTime _lastStatsWrite = DateTime.MinValue;
    private string _page = "Overview";
    private string _activePlayer = "Music";
    private DateTime? _timerEnds;
    private int _timerSeconds;
    private TextBlock? _status;
    private TextBlock? _headerDate;
    private TextBlock? _previewTitle;
    private TextBlock? _previewArtist;
    private TextBlock? _overlayTitle;
    private TextBlock? _overlayArtist;
    private TextBlock? _timerLabel;
    private StackPanel? _content;
    private Slider? _volume;
    private Slider? _seek;
    private TextBox? _lyricSearchArtist;
    private TextBox? _lyricSearchTitle;
    private TextBlock? _lyricsOutput;
    private Image? _artworkImage;
    private IReadOnlyList<LyricLine> _lyricLines = Array.Empty<LyricLine>();
    private Window? _islandWindow;

    public MainWindow()
    {
        InitializeComponent();
        BuildShell();
        _poll.Tick += async (_, _) => await RefreshMediaAsync();
        _clock.Tick += (_, _) => UpdateClock();
        _countdown.Tick += (_, _) => UpdateCountdown();
        OpenPage("Overview");
        if (_settings.ShowIsland) ToggleIsland();
        _poll.Start();
        _clock.Start();
        RefreshMediaAsync();
    }

    private void BuildShell()
    {
        Background = Brush("#090A0F");
        var layout = new Grid { ColumnDefinitions = new ColumnDefinitions("230,*"), RowDefinitions = new RowDefinitions("*,Auto") };
        var sidebar = new StackPanel { Spacing = 7, Margin = new Thickness(18, 22) };
        sidebar.Children.Add(new TextBlock { Text = "ISLET", FontSize = 13, FontWeight = FontWeight.Bold, Foreground = Brush("#AAB4C8"), LetterSpacing = 4, Margin = new Thickness(12, 8, 0, 3) });
        sidebar.Children.Add(new TextBlock { Text = "Your Mac, at a glance.", FontSize = 12, Foreground = Brush("#667187"), Margin = new Thickness(12, 0, 0, 22) });
        foreach (var item in new[] { ("⌂", "Overview"), ("♫", "Now Playing"), ("▤", "Listening Stats"), ("◷", "Timer & Focus"), ("▣", "Clipboard"), ("▧", "File Shelf"), ("◉", "Colour Studio"), ("▦", "System"), ("✦", "Mac Features"), ("⚙", "Settings") })
        {
            var button = new Button { Content = $"{item.Item1}    {item.Item2}", HorizontalContentAlignment = HorizontalAlignment.Left, Background = Brush("#141822"), Foreground = Brush("#D8DEEA"), Padding = new Thickness(14, 12), HorizontalAlignment = HorizontalAlignment.Stretch };
            button.Click += (_, _) => { if (item.Item2 == "Mac Features") new MacFeaturesWindow().Show(this); else OpenPage(item.Item2); };
            sidebar.Children.Add(button);
        }
        sidebar.Children.Add(new Border { Height = 1, Background = Brush("#282E3B"), Margin = new Thickness(4, 18) });
        _status = new TextBlock { Text = "Starting macOS services…", FontSize = 11, Foreground = Brush("#8B9CFF"), TextWrapping = TextWrapping.Wrap, Margin = new Thickness(10, 0) };
        sidebar.Children.Add(_status);

        var sidebarBorder = new Border { Background = Brush("#10141D"), CornerRadius = new CornerRadius(20), Margin = new Thickness(16, 16, 8, 12), Child = sidebar };
        Grid.SetColumn(sidebarBorder, 0);
        layout.Children.Add(sidebarBorder);

        var right = new Grid { RowDefinitions = new RowDefinitions("Auto,*"), Margin = new Thickness(12, 16, 18, 12) };
        var top = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), Margin = new Thickness(10, 4, 10, 16) };
        var titleStack = new StackPanel { Spacing = 3 };
        titleStack.Children.Add(new TextBlock { Text = "ISLET  /  MACOS", FontSize = 10, FontWeight = FontWeight.Bold, Foreground = Brush("#8793AA"), LetterSpacing = 2 });
        titleStack.Children.Add(new TextBlock { Text = "Desktop companion", FontSize = 24, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White });
        top.Children.Add(titleStack);
        var date = new TextBlock { Text = DateTime.Now.ToString("ddd, dd MMM  •  HH:mm"), Foreground = Brush("#9CA7BA"), VerticalAlignment = VerticalAlignment.Center };
        date.Name = "HeaderDate";
        _headerDate = date;
        Grid.SetColumn(date, 1); top.Children.Add(date);
        right.Children.Add(top);

        var scroll = new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto };
        _content = new StackPanel { Spacing = 16, Margin = new Thickness(8, 0, 8, 16) };
        scroll.Content = _content;
        Grid.SetRow(scroll, 1); right.Children.Add(scroll);
        Grid.SetColumn(right, 1); layout.Children.Add(right);

        var footer = new TextBlock { Text = "ISLET • Local-first • macOS", FontSize = 10, Foreground = Brush("#596276"), Margin = new Thickness(28, 0, 0, 10) };
        Grid.SetRow(footer, 1); layout.Children.Add(footer);
        Content = layout;
    }

    private void OpenPage(string page)
    {
        _page = page;
        if (_content is null) return;
        _content.Children.Clear();
        switch (page)
        {
            case "Overview": BuildOverview(); break;
            case "Now Playing": BuildNowPlaying(); break;
            case "Listening Stats": BuildStats(); break;
            case "Timer & Focus": BuildTimer(); break;
            case "Clipboard": BuildClipboard(); break;
            case "File Shelf": BuildShelf(); break;
            case "Colour Studio": BuildColors(); break;
            case "System": BuildSystem(); break;
            case "Settings": BuildSettings(); break;
        }
    }

    private void BuildOverview()
    {
        _content!.Children.Add(Heading("Good " + (DateTime.Now.Hour < 12 ? "morning" : DateTime.Now.Hour < 18 ? "afternoon" : "evening"), "Your music and Mac tools, in one place."));
        var island = Card("Dynamic Island");
        var preview = new Border { Background = Brush("#020305"), CornerRadius = new CornerRadius(28), Padding = new Thickness(24, 18), HorizontalAlignment = HorizontalAlignment.Stretch };
        var row = new Grid { ColumnDefinitions = new ColumnDefinitions("48,*,Auto"), ColumnSpacing = 14 };
        row.Children.Add(new Border { Width = 44, Height = 44, CornerRadius = new CornerRadius(12), Background = Brush("#252B38"), Child = CenterText("♫", 22, "#FFFFFF") });
        var song = new StackPanel { Spacing = 4, VerticalAlignment = VerticalAlignment.Center };
        _previewTitle = new TextBlock { Text = _current.Title, Foreground = Brushes.White, FontWeight = FontWeight.SemiBold, FontSize = 15 };
        _previewArtist = new TextBlock { Text = _current.Artist, Foreground = Brush("#A2AEC2"), FontSize = 12 };
        song.Children.Add(_previewTitle); song.Children.Add(_previewArtist);
        Grid.SetColumn(song, 1); row.Children.Add(song);
        var playing = new TextBlock { Text = "●", Foreground = Brush("#78D6A4"), VerticalAlignment = VerticalAlignment.Center };
        Grid.SetColumn(playing, 2); row.Children.Add(playing);
        preview.Child = row;
        island.Children.Add(preview);
        island.Children.Add(new TextBlock { Text = "A compact live preview of the active track. Use the toggle below to show the floating island window.", Foreground = Brush("#8995A9"), FontSize = 12, TextWrapping = TextWrapping.Wrap });
        var toggle = new Button { Content = _settings.ShowIsland ? "Hide floating island" : "Show floating island" };
        toggle.Click += (_, _) => { _settings.ShowIsland = !_settings.ShowIsland; SaveSettings(); ToggleIsland(); OpenPage("Overview"); };
        island.Children.Add(toggle);
        _content.Children.Add(island);

        var cards = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*,*"), ColumnSpacing = 12 };
        cards.Children.Add(Metric("Listening today", TodaySeconds().ToString("0") + " min", "Tracked while a supported player is playing"));
        Grid.SetColumn(cards.Children[^1], 0);
        var stats = _history.Sum(x => x.Plays);
        cards.Children.Add(Metric("Tracks recorded", stats.ToString(), "Local listening history")); Grid.SetColumn(cards.Children[^1], 1);
        cards.Children.Add(Metric("Clipboard items", _clipboard.Count.ToString(), "Saved on this Mac")); Grid.SetColumn(cards.Children[^1], 2);
        _content.Children.Add(cards);
        var quick = Card("Quick actions");
        var buttons = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        buttons.Children.Add(ActionButton("Open Now Playing", () => OpenPage("Now Playing")));
        buttons.Children.Add(ActionButton("Start 25 min focus", () => StartTimer(25 * 60, true)));
        buttons.Children.Add(ActionButton("Open file shelf", () => OpenPage("File Shelf")));
        quick.Children.Add(buttons); _content.Children.Add(quick);
    }

    private void BuildNowPlaying()
    {
        _content!.Children.Add(Heading("Now Playing", "Music controls, lyrics and playback details."));
        var card = Card("Current track");
        _artworkImage = new Image { Width = 180, Height = 180, Stretch = Stretch.UniformToFill, HorizontalAlignment = HorizontalAlignment.Left };
        card.Children.Add(_artworkImage);
        _ = LoadArtworkAsync(_current.Artist, _current.Title);
        card.Children.Add(new TextBlock { Text = _current.Title, FontSize = 25, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White, TextWrapping = TextWrapping.Wrap });
        card.Children.Add(new TextBlock { Text = $"{_current.Artist}  •  {_current.Album}", Foreground = Brush("#A6B1C3") });
        card.Children.Add(new TextBlock { Text = $"{_current.Player}  •  {(_current.IsPlaying ? "Playing" : "Paused")}", Foreground = Brush("#8B9CFF"), FontSize = 12 });
        var controls = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        controls.Children.Add(ActionButton("Previous", async () => await MediaAction(() => _media.PreviousAsync(_current.Player))));
        controls.Children.Add(ActionButton(_current.IsPlaying ? "Pause" : "Play", async () => await MediaAction(() => _media.PlayPauseAsync(_current.Player))));
        controls.Children.Add(ActionButton("Next", async () => await MediaAction(() => _media.NextAsync(_current.Player))));
        controls.Children.Add(ActionButton("Shuffle", async () => await MediaAction(() => _media.SetShuffleAsync(_current.Player, true))));
        controls.Children.Add(ActionButton("Repeat", async () => await MediaAction(() => _media.SetRepeatAsync(_current.Player, true))));
        card.Children.Add(controls);
        card.Children.Add(new TextBlock { Text = $"{Format(_current.PositionSeconds)} / {Format(_current.DurationSeconds)}", Foreground = Brush("#8D98AC") });
        _seek = new Slider { Minimum = 0, Maximum = Math.Max(1, _current.DurationSeconds), Value = Math.Clamp(_current.PositionSeconds, 0, Math.Max(1, _current.DurationSeconds)) };
        card.Children.Add(_seek);
        card.Children.Add(ActionButton("Seek to position", async () =>
        {
            if (_seek != null)
                await MediaAction(() => _media.SeekAsync(_current.Player, _seek.Value));
        }));
        _volume = new Slider { Minimum = 0, Maximum = 100, Value = 50 };
        card.Children.Add(new TextBlock { Text = "System output volume", Foreground = Brush("#AAB5C7"), FontSize = 12 });
        card.Children.Add(_volume);
        card.Children.Add(ActionButton("Apply volume", async () => { try { await _media.SetVolumeAsync((int)_volume.Value); SetStatus("Volume updated."); } catch (Exception ex) { SetStatus(ex.Message); } }));
        _content.Children.Add(card);

        var lyrics = Card("Synced lyrics • LRCLIB");
        var fields = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 8 };
        _lyricSearchArtist = new TextBox { Watermark = "Artist", Text = _current.Artist };
        _lyricSearchTitle = new TextBox { Watermark = "Song title", Text = _current.Title };
        fields.Children.Add(_lyricSearchArtist); fields.Children.Add(_lyricSearchTitle); Grid.SetColumn(_lyricSearchTitle, 1);
        lyrics.Children.Add(fields);
        lyrics.Children.Add(ActionButton("Find synced lyrics", async () => await FindLyricsAsync()));
        _lyricsOutput = new TextBlock { Text = "Lyrics are cached locally after the first lookup.", Foreground = Brush("#D8DEEA"), TextWrapping = TextWrapping.Wrap, LineHeight = 25 };
        lyrics.Children.Add(_lyricsOutput);
        _content.Children.Add(lyrics);
    }

    private async Task FindLyricsAsync()
    {
        try
        {
            _lyricsOutput!.Text = "Searching LRCLIB…";
            var lines = await _lyrics.FindAsync(_lyricSearchArtist?.Text ?? "", _lyricSearchTitle?.Text ?? "", _current.Album, _current.DurationSeconds);
            _lyricLines = lines;
            _lyricsOutput.Text = lines.Count == 0 ? "No synced lyrics found for this track." : "Lyrics loaded. Playback will highlight the current line.";
            UpdateSyncedLyrics();
        }
        catch (Exception ex) { _lyricsOutput!.Text = "Lyrics lookup failed: " + ex.Message; }
    }

    private void BuildStats()
    {
        _content!.Children.Add(Heading("Listening Stats", "Listening is counted locally while Music or Spotify is playing."));
        var today = _history.Where(x => x.StartedAt.Date == DateTime.Today).Sum(x => x.Seconds);
        var total = _history.Sum(x => x.Seconds);
        var cards = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*,*"), ColumnSpacing = 12 };
        cards.Children.Add(Metric("Today", TimeSpan.FromSeconds(today).ToString(@"h\:mm"), "Listening time"));
        cards.Children.Add(Metric("All time", TimeSpan.FromSeconds(total).ToString(@"d' days 'h' hr'"), "Recorded duration")); Grid.SetColumn(cards.Children[^1], 1);
        cards.Children.Add(Metric("Unique tracks", _history.Select(x => x.Title + x.Artist).Distinct().Count().ToString(), "Saved track records")); Grid.SetColumn(cards.Children[^1], 2);
        _content.Children.Add(cards);
        var recent = Card("Recently played");
        foreach (var item in _history.OrderByDescending(x => x.StartedAt).Take(20))
            recent.Children.Add(new TextBlock { Text = $"{item.StartedAt:g}   •   {item.Title} — {item.Artist}   •   {TimeSpan.FromSeconds(item.Seconds):mm\\:ss}", Foreground = Brush("#D3DAE7"), FontSize = 12, Margin = new Thickness(0, 4) });
        if (_history.Count == 0) recent.Children.Add(Help("Start playing music. Islet will record track time in this list."));
        recent.Children.Add(ActionButton("Export listening history (CSV)", ExportStats));
        _content.Children.Add(recent);

        var rankings = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*,*"), ColumnSpacing = 12 };
        rankings.Children.Add(TopList("Top 10 songs", _history
            .GroupBy(x => new { x.Title, x.Artist })
            .Select(g => (Name: g.Key.Title, Detail: g.Key.Artist, Plays: g.Sum(x => x.Plays), Seconds: g.Sum(x => x.Seconds)))
            .OrderByDescending(x => x.Plays).ThenByDescending(x => x.Seconds).Take(10)));
        Grid.SetColumn(rankings.Children[^1], 0);
        rankings.Children.Add(TopList("Top 10 artists", _history
            .GroupBy(x => x.Artist)
            .Select(g => (Name: g.Key, Detail: "Artist", Plays: g.Sum(x => x.Plays), Seconds: g.Sum(x => x.Seconds)))
            .OrderByDescending(x => x.Plays).ThenByDescending(x => x.Seconds).Take(10)));
        Grid.SetColumn(rankings.Children[^1], 1);
        rankings.Children.Add(TopList("Top 10 albums", _history
            .GroupBy(x => new { x.Album, x.Artist })
            .Select(g => (Name: string.IsNullOrWhiteSpace(g.Key.Album) ? "Unknown album" : g.Key.Album, Detail: g.Key.Artist, Plays: g.Sum(x => x.Plays), Seconds: g.Sum(x => x.Seconds)))
            .OrderByDescending(x => x.Plays).ThenByDescending(x => x.Seconds).Take(10)));
        Grid.SetColumn(rankings.Children[^1], 2);
        _content.Children.Add(rankings);
    }

    private void BuildTimer()
    {
        _content!.Children.Add(Heading("Timer & Focus", "A countdown that keeps running while the app is open."));
        var card = Card("Countdown");
        _timerLabel = new TextBlock { Text = _timerSeconds > 0 ? TimeSpan.FromSeconds(_timerSeconds).ToString(@"hh\:mm\:ss") : "00:25:00", FontSize = 42, FontWeight = FontWeight.Bold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center };
        card.Children.Add(_timerLabel);
        var input = new TextBox { Text = "25", Watermark = "Minutes", Width = 120, HorizontalAlignment = HorizontalAlignment.Center };
        card.Children.Add(input);
        var buttons = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, Spacing = 8 };
        buttons.Children.Add(ActionButton("Start timer", () => { if (int.TryParse(input.Text, out var m)) StartTimer(Math.Clamp(m, 1, 1440) * 60, false); }));
        buttons.Children.Add(ActionButton("Start focus", () => { if (int.TryParse(input.Text, out var m)) StartTimer(Math.Clamp(m, 1, 1440) * 60, true); }));
        buttons.Children.Add(ActionButton("Stop", StopTimer));
        card.Children.Add(buttons);
        card.Children.Add(Help("Focus mode is a local countdown. macOS Focus / Do Not Disturb is not changed automatically."));
        _content.Children.Add(card);
    }

    private void StartTimer(int seconds, bool focus)
    {
        _timerSeconds = seconds; _timerEnds = DateTime.Now.AddSeconds(seconds);
        _countdown.Start();
        SetStatus(focus ? "Focus session started." : "Timer started.");
        if (_page != "Timer & Focus") OpenPage("Timer & Focus");
    }
    private void StopTimer() { _countdown.Stop(); _timerEnds = null; _timerSeconds = 0; if (_timerLabel != null) _timerLabel.Text = "00:00:00"; }
    private async void UpdateCountdown()
    {
        if (_timerEnds is null) return;
        _timerSeconds = Math.Max(0, (int)Math.Ceiling((_timerEnds.Value - DateTime.Now).TotalSeconds));
        if (_timerLabel != null) _timerLabel.Text = TimeSpan.FromSeconds(_timerSeconds).ToString(@"hh\:mm\:ss");
        if (_timerSeconds == 0)
        {
            _countdown.Stop(); _timerEnds = null;
            if (_settings.Notifications) try { await _mac.NotifyAsync("Islet timer", "Your timer has finished."); } catch { }
            SetStatus("Timer finished.");
        }
    }

    private void BuildClipboard()
    {
        _content!.Children.Add(Heading("Clipboard History", "Save text snippets manually and copy them back when needed. Avoid capturing passwords or private information."));
        var card = Card("Clipboard");
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        row.Children.Add(ActionButton("Capture current clipboard", CaptureClipboardAsync));
        row.Children.Add(ActionButton("Clear history", () => { _clipboard.Clear(); SaveClipboard(); OpenPage("Clipboard"); }));
        card.Children.Add(row);
        foreach (var item in _clipboard.OrderByDescending(x => x.CopiedAt).Take(50))
        {
            var entry = new Border { Background = Brush("#191F2A"), CornerRadius = new CornerRadius(10), Padding = new Thickness(12), Margin = new Thickness(0, 4) };
            var stack = new StackPanel { Spacing = 6 };
            stack.Children.Add(new TextBlock { Text = item.Text.Length > 500 ? item.Text[..500] + "…" : item.Text, Foreground = Brush("#DCE2ED"), TextWrapping = TextWrapping.Wrap, FontSize = 12 });
            stack.Children.Add(ActionButton("Copy again", async () => { await _mac.WriteClipboardAsync(item.Text); SetStatus("Copied to clipboard."); }));
            entry.Child = stack; card.Children.Add(entry);
        }
        _content.Children.Add(card);
    }

    private async Task CaptureClipboardAsync()
    {
        if (!_settings.ClipboardHistory) { SetStatus("Clipboard history is disabled in Settings."); return; }
        try
        {
            var text = await _mac.ReadClipboardAsync();
            if (string.IsNullOrWhiteSpace(text)) { SetStatus("Clipboard is empty or contains no text."); return; }
            if (_clipboard.Count == 0 || _clipboard[0].Text != text)
                _clipboard.Insert(0, new ClipboardEntry { Text = text, CopiedAt = DateTime.Now });
            _clipboard = _clipboard.Take(100).ToList();
            SaveClipboard(); OpenPage("Clipboard"); SetStatus("Clipboard item saved.");
        }
        catch (Exception ex) { SetStatus("Clipboard access failed: " + ex.Message); }
    }

    private void BuildShelf()
    {
        _content!.Children.Add(Heading("File Shelf", "Keep useful files together in Islet's local app folder."));
        var card = Card("Saved files");
        card.Children.Add(ActionButton("Add files", AddFilesAsync));
        foreach (var file in Directory.GetFiles(AppStore.Shelf).OrderByDescending(File.GetLastWriteTime))
        {
            var row = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), Margin = new Thickness(0, 4) };
            row.Children.Add(new TextBlock { Text = Path.GetFileName(file), Foreground = Brush("#DCE2ED"), VerticalAlignment = VerticalAlignment.Center });
            var open = ActionButton("Open", async () => await MacProcess.RunAsync("/usr/bin/open", file));
            Grid.SetColumn(open, 1); row.Children.Add(open); card.Children.Add(row);
        }
        _content.Children.Add(card);
    }

    private async Task AddFilesAsync()
    {
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { AllowMultiple = true, Title = "Add files to Islet shelf" });
        foreach (var file in files)
        {
            var name = Path.GetFileName(file.Name);
            var target = Path.Combine(AppStore.Shelf, $"{DateTime.Now:yyyyMMddHHmmss}_{name}");
            await using var input = await file.OpenReadAsync();
            await using var output = File.Create(target);
            await input.CopyToAsync(output);
        }
        OpenPage("File Shelf");
    }

    private void BuildColors()
    {
        _content!.Children.Add(Heading("Colour Studio", "A small palette workspace. Copy any colour as a HEX value."));
        var card = Card("Palette");
        foreach (var color in new[] { "#8B9CFF", "#78D6A4", "#F2C879", "#FF8E9E", "#70C9E8", "#C49BFF", "#F1F3F8", "#252B38" })
        {
            var button = new Button { Content = $"     {color}     Copy", Background = Brush(color), Foreground = Brush(IsLight(color) ? "#10131A" : "#FFFFFF"), Margin = new Thickness(3), Padding = new Thickness(14, 10) };
            button.Click += async (_, _) => { await _mac.WriteClipboardAsync(color); SetStatus($"Copied {color}"); };
            card.Children.Add(button);
        }
        var custom = new TextBox { Watermark = "#RRGGBB", Text = _settings.Accent };
        card.Children.Add(custom);
        card.Children.Add(ActionButton("Save accent", () => { if (IsHex(custom.Text ?? "")) { _settings.Accent = custom.Text!; SaveSettings(); SetStatus("Accent colour saved."); } else SetStatus("Enter a valid #RRGGBB colour."); }));
        _content.Children.Add(card);
    }

    private void BuildSystem()
    {
        _content!.Children.Add(Heading("System", "A live snapshot of this Mac and the services Islet can access."));
        var card = Card("Mac information");
        card.Children.Add(Help("System information is read from macOS command-line tools. Islet does not upload this information."));
        var loading = new TextBlock { Text = "Reading system information…", Foreground = Brush("#AAB5C7"), TextWrapping = TextWrapping.Wrap };
        card.Children.Add(loading);
        card.Children.Add(ActionButton("Refresh system information", async () =>
        {
            loading.Text = "Refreshing…";
            try
            {
                var snapshot = await _system.GetSnapshotAsync();
                loading.Text = string.Join(Environment.NewLine + Environment.NewLine, new[]
                {
                    $"macOS: {snapshot.MacOSVersion}",
                    $"Model: {snapshot.Model}",
                    $"Processor: {snapshot.Processor}",
                    $"Memory: {snapshot.Memory}",
                    $"Startup disk: {snapshot.Storage}",
                    $"Power: {snapshot.Battery}",
                    $"Uptime: {snapshot.Uptime}"
                });
                SetStatus("System information updated.");
            }
            catch (Exception ex) { loading.Text = ex.Message; }
        }));
        _content.Children.Add(card);

        var privacy = Card("macOS permissions");
        privacy.Children.Add(Help("Music control and playback details use Apple Events. Clipboard access uses pbpaste/pbcopy. Notifications use AppleScript. macOS may ask for permission the first time each integration is used."));
        privacy.Children.Add(ActionButton("Open Privacy & Security settings", async () =>
            await MacProcess.RunAsync("/usr/bin/open", "x-apple.systempreferences:com.apple.preference.security")));
        privacy.Children.Add(Help("Some Windows-only features need different macOS APIs and are not active in this build yet: global notification interception, microphone/camera activity monitoring, brightness overlays, Windows file-lock inspection and taskbar integration."));
        _content.Children.Add(privacy);
    }

    private void BuildSettings()
    {
        _content!.Children.Add(Heading("Settings", "Local preferences and macOS integrations."));
        var card = Card("Preferences");
        AddSetting(card, "Show floating Dynamic Island", _settings.ShowIsland, value => { _settings.ShowIsland = value; SaveSettings(); ToggleIsland(); });
        AddSetting(card, "Clipboard history", _settings.ClipboardHistory, value => { _settings.ClipboardHistory = value; SaveSettings(); });
        AddSetting(card, "macOS notifications", _settings.Notifications, value => { _settings.Notifications = value; SaveSettings(); });
        AddSetting(card, "Listening statistics", _settings.SaveListeningStats, value => { _settings.SaveListeningStats = value; SaveSettings(); });
        AddSetting(card, "Launch at login", _settings.StartAtLogin, value => { _settings.StartAtLogin = value; try { _mac.ConfigureLoginItem(value); } catch (Exception ex) { SetStatus(ex.Message); } SaveSettings(); });
        var accent = new TextBox { Text = _settings.Accent, Watermark = "Accent HEX colour" };
        card.Children.Add(accent);
        card.Children.Add(ActionButton("Save accent colour", () => { if (IsHex(accent.Text ?? "")) { _settings.Accent = accent.Text!; SaveSettings(); SetStatus("Saved."); } }));
        card.Children.Add(Help("Clipboard history is captured only when you press Capture. macOS may ask for automation permissions when Islet controls Music, Spotify, notifications or the clipboard."));
        _content.Children.Add(card);
        var about = Card("About Islet");
        about.Children.Add(Help("C# desktop edition • Avalonia UI • macOS AppleScript and command-line integrations. Data is stored under ~/Library/Application Support/Islet (or the platform application-data folder)."));
        _content.Children.Add(about);
    }

    private void AddSetting(StackPanel card, string label, bool value, Action<bool> changed)
    {
        var check = new CheckBox { Content = label, IsChecked = value, Foreground = Brush("#DCE2ED"), Margin = new Thickness(0, 6) };
        check.IsCheckedChanged += (_, _) => changed(check.IsChecked == true);
        card.Children.Add(check);
    }

    private async Task RefreshMediaAsync()
    {
        try
        {
            var info = await _media.GetNowPlayingAsync();
            if (info.HasTrack && (_current.Title != info.Title || _current.Artist != info.Artist || _current.Player != info.Player))
            {
                _current = info;
                _activePlayer = info.Player;
                _lyricLines = Array.Empty<LyricLine>();
                _ = LoadArtworkAsync(info.Artist, info.Title);
                if (_settings.SaveListeningStats) RecordTrack(info);
                if (_settings.Notifications && _settings.ShowIsland)
                    try { await _mac.NotifyAsync("Now playing", $"{info.Title} — {info.Artist}"); } catch { }
                if (_page == "Overview") OpenPage("Overview");
                if (_page == "Now Playing") OpenPage("Now Playing");
            }
            else if (info.HasTrack)
            {
                _current = info;
                if (_seek != null && !_seek.IsPointerOver)
                {
                    _seek.Maximum = Math.Max(1, info.DurationSeconds);
                    _seek.Value = Math.Clamp(info.PositionSeconds, 0, Math.Max(1, info.DurationSeconds));
                }
                if (_settings.SaveListeningStats && info.IsPlaying) RecordSeconds(info);
                UpdateIslandText();
                UpdateSyncedLyrics();
            }
            if (_status != null) _status.Text = info.HasTrack ? $"{info.Player} connected • {(info.IsPlaying ? "Playing" : "Paused")}" : "No active music player";
        }
        catch (Exception ex) { SetStatus(ex.Message); }
    }

    private void RecordTrack(NowPlayingInfo info)
    {
        var found = _history.FirstOrDefault(x => x.Title == info.Title && x.Artist == info.Artist && x.StartedAt.Date == DateTime.Today);
        if (found == null)
            _history.Insert(0, new ListeningEntry { Title = info.Title, Artist = info.Artist, Album = info.Album, StartedAt = DateTime.Now, Plays = 1 });
        else
            found.Plays++;
        SaveStats();
    }

    private void RecordSeconds(NowPlayingInfo info)
    {
        var entry = _history.FirstOrDefault(x => x.Title == info.Title && x.Artist == info.Artist && x.StartedAt.Date == DateTime.Today);
        if (entry == null) { RecordTrack(info); entry = _history.FirstOrDefault(x => x.Title == info.Title && x.Artist == info.Artist); }
        if (entry != null)
        {
            entry.Seconds += 2;
            if (DateTime.Now - _lastStatsWrite > TimeSpan.FromSeconds(20)) { SaveStats(); _lastStatsWrite = DateTime.Now; }
        }
    }


    private async Task LoadArtworkAsync(string artist, string title)
    {
        try
        {
            var path = await _artwork.FindAsync(artist, title);
            if (path != null && _artworkImage != null && File.Exists(path))
                _artworkImage.Source = new Bitmap(path);
        }
        catch { /* Artwork is optional; the track controls remain usable without it. */ }
    }

    private void UpdateSyncedLyrics()
    {
        if (_lyricsOutput == null || _lyricLines.Count == 0) return;
        var index = -1;
        for (var i = 0; i < _lyricLines.Count; i++)
        {
            if (_lyricLines[i].Time.TotalSeconds <= _current.PositionSeconds) index = i;
            else break;
        }
        var start = Math.Max(0, index);
        var end = Math.Min(_lyricLines.Count, start + 4);
        _lyricsOutput.Text = string.Join(Environment.NewLine,
            _lyricLines.Skip(start).Take(end - start).Select((line, offset) =>
                (start + offset == index ? "▶  " : "   ") + line.Text));
    }

    private void UpdateIslandText()
    {
        if (_previewTitle != null) _previewTitle.Text = _current.Title;
        if (_previewArtist != null) _previewArtist.Text = _current.Artist;
        if (_overlayTitle != null) _overlayTitle.Text = _current.Title;
        if (_overlayArtist != null) _overlayArtist.Text = _current.Artist;
    }

    private void ToggleIsland()
    {
        if (!_settings.ShowIsland)
        {
            _islandWindow?.Close(); _islandWindow = null; return;
        }
        if (_islandWindow != null) return;
        var stack = new StackPanel { Spacing = 3, Margin = new Thickness(18, 10) };
        var title = new TextBlock { Text = _current.Title, Foreground = Brushes.White, FontWeight = FontWeight.SemiBold, FontSize = 12 };
        var artist = new TextBlock { Text = _current.Artist, Foreground = Brush("#A5AEC0"), FontSize = 10 };
        stack.Children.Add(title); stack.Children.Add(artist);
        var window = new Window
        {
            Width = 340, Height = 72, CanResize = false, Topmost = true,
            SystemDecorations = SystemDecorations.None, ShowInTaskbar = false,
            Background = Brush("#050609"), TransparencyLevelHint = new[] { WindowTransparencyLevel.None },
            Content = new Border { Background = Brush("#050609"), CornerRadius = new CornerRadius(24), Child = stack }, WindowStartupLocation = WindowStartupLocation.Manual
        };
        window.Position = new PixelPoint((int)((Screens.Primary?.Bounds.Width ?? 1440) / 2 - 170), 10);
        window.Closed += (_, _) => _islandWindow = null;
        _islandWindow = window; window.Show();
        _overlayTitle = title; _overlayArtist = artist;
    }

    private void UpdateClock()
    {
        if (FindDateText() is { } date) date.Text = DateTime.Now.ToString("ddd, dd MMM  •  HH:mm");
    }
    private TextBlock? FindDateText() => _headerDate;

    private void ExportStats()
    {
        var path = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Islet-listening-history.csv");
        var lines = new List<string> { "StartedAt,Title,Artist,Album,Seconds,Plays" };
        lines.AddRange(_history.Select(x => string.Join(",", new[] { x.StartedAt.ToString("O"), x.Title, x.Artist, x.Album, x.Seconds.ToString(), x.Plays.ToString() }.Select(Csv))));
        File.WriteAllLines(path, lines); SetStatus("Exported to Desktop: Islet-listening-history.csv");
    }

    private async Task MediaAction(Func<Task> action)
    {
        try { await action(); await RefreshMediaAsync(); SetStatus("Media command sent."); }
        catch (Exception ex) { SetStatus(ex.Message); }
    }

    private int TodaySeconds() => _history.Where(x => x.StartedAt.Date == DateTime.Today).Sum(x => x.Seconds);
    private void SaveStats() => AppStore.Save(AppStore.StatsPath, _history);
    private void SaveClipboard() => AppStore.Save(AppStore.ClipboardPath, _clipboard);
    private void SaveSettings() => AppStore.Save(AppStore.SettingsPath, _settings);
    private void SetStatus(string message) { if (_status != null) _status.Text = message; }

    private static Border Heading(string title, string subtitle)
    {
        var stack = new StackPanel { Spacing = 5 };
        stack.Children.Add(new TextBlock { Text = title, FontSize = 27, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White });
        stack.Children.Add(new TextBlock { Text = subtitle, FontSize = 13, Foreground = Brush("#9AA6BA") });
        return new Border { Child = stack, Margin = new Thickness(4, 2, 0, 8) };
    }
    private static StackPanel Card(string title)
    {
        var stack = new StackPanel { Spacing = 12 };
        stack.Children.Add(new TextBlock { Text = title, FontSize = 16, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White });
        return new StackPanel { Spacing = 12, Children = { new Border { Background = Brush("#121722"), CornerRadius = new CornerRadius(18), Padding = new Thickness(20), Child = stack } } };
    }
    private static Border Metric(string title, string value, string detail)
    {
        var stack = new StackPanel { Spacing = 8 };
        stack.Children.Add(new TextBlock { Text = title, Foreground = Brush("#A2AEC2"), FontSize = 12 });
        stack.Children.Add(new TextBlock { Text = value, Foreground = Brushes.White, FontSize = 25, FontWeight = FontWeight.Bold });
        stack.Children.Add(new TextBlock { Text = detail, Foreground = Brush("#727E92"), FontSize = 10, TextWrapping = TextWrapping.Wrap });
        return new Border { Background = Brush("#121722"), CornerRadius = new CornerRadius(16), Padding = new Thickness(16), Child = stack };
    }
    private static Border TopList(string title, IEnumerable<(string Name, string Detail, int Plays, int Seconds)> items)
    {
        var stack = new StackPanel { Spacing = 8 };
        stack.Children.Add(new TextBlock { Text = title, Foreground = Brushes.White, FontWeight = FontWeight.SemiBold, FontSize = 14 });
        var rows = items.ToList();
        if (rows.Count == 0)
            stack.Children.Add(Help("No listening data yet."));
        else
        {
            var rank = 1;
            foreach (var item in rows)
            {
                var row = new StackPanel { Spacing = 2 };
                row.Children.Add(new TextBlock { Text = $"{rank++}. {item.Name}", Foreground = Brush("#E0E6F0"), FontSize = 12, TextWrapping = TextWrapping.Wrap });
                row.Children.Add(new TextBlock { Text = $"{item.Detail}  •  {item.Plays} plays  •  {TimeSpan.FromSeconds(item.Seconds):h\\:mm}", Foreground = Brush("#7F8BA0"), FontSize = 10, TextWrapping = TextWrapping.Wrap });
                stack.Children.Add(row);
            }
        }
        return new Border { Background = Brush("#121722"), CornerRadius = new CornerRadius(16), Padding = new Thickness(14), Child = stack };
    }

    private static TextBlock Help(string text) => new() { Text = text, Foreground = Brush("#8995A9"), FontSize = 11, TextWrapping = TextWrapping.Wrap };
    private static TextBlock CenterText(string text, double size, string color) => new() { Text = text, FontSize = size, Foreground = Brush(color), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
    private static Button ActionButton(string text, Action action)
    {
        var button = new Button { Content = text, Background = Brush("#252D40"), Foreground = Brushes.White, Padding = new Thickness(14, 9), Margin = new Thickness(0, 2) };
        button.Click += (_, _) => action(); return button;
    }
    private static Button ActionButton(string text, Func<Task> action)
    {
        var button = new Button { Content = text, Background = Brush("#252D40"), Foreground = Brushes.White, Padding = new Thickness(14, 9), Margin = new Thickness(0, 2) };
        button.Click += async (_, _) => await action(); return button;
    }
    private static IBrush Brush(string hex) => new SolidColorBrush(Color.Parse(hex));
    private static string Format(double seconds) => TimeSpan.FromSeconds(Math.Max(0, seconds)).ToString(@"m\:ss");
    private static string Csv(string value) => "\"" + value.Replace("\"", "\"\"") + "\"";
    private static bool IsHex(string value) => System.Text.RegularExpressions.Regex.IsMatch(value, @"^#[0-9A-Fa-f]{6}$");
    private static bool IsLight(string hex) => hex is "#F1F3F8" or "#F2C879" or "#70C9E8" or "#78D6A4";
}