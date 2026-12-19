using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Threading;
using Islet.Mac.Services;

namespace Islet.Mac.Views;

public sealed class MacFeaturesWindow : Window
{
    private readonly MacFeatureService _features = new();
    private readonly TextBlock _status = new() { Foreground = Brush("#9AA6BA"), TextWrapping = TextWrapping.Wrap };
    private readonly TextBox _city = new() { Text = "Kathmandu", Width = 220 };
    private readonly TextBox _file = new() { Watermark = "Full file path", Width = 440 };
    private readonly Slider _brightness = new() { Minimum = 0, Maximum = 1, Value = 0.7, Width = 260 };
    private readonly StackPanel _root = new() { Spacing = 14, Margin = new Thickness(22) };
    private readonly List<Border> _bars = new();
    private readonly DispatcherTimer _visualTimer = new() { Interval = TimeSpan.FromMilliseconds(90) };
    private readonly Random _random = new();
    private int _frame;

    public MacFeaturesWindow()
    {
        Title = "Islet — Mac Features";
        Width = 900; Height = 760; MinWidth = 700; MinHeight = 600;
        Background = Brush("#090A0F");
        var scroll = new ScrollViewer { Content = _root };
        Content = scroll;
        _root.Children.Add(Heading("Mac features", "macOS integrations, privacy controls and visual experiences."));
        BuildVisualizer();
        BuildWeatherCalendar();
        BuildScreenshotAndLocks();
        BuildHardwareAndPrivacy();
        BuildIslandDemo();
        _features.ScreenshotDetected += path => Dispatcher.UIThread.Post(() => _status.Text = "Screenshot detected: " + path);
        _visualTimer.Tick += (_, _) => AnimateBars();
        _visualTimer.Start();
        Closed += (_, _) => { _visualTimer.Stop(); _features.Dispose(); };
    }

    private void BuildVisualizer()
    {
        var card = Card("Live visualizer & album-art screensaver");
        var bars = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 7, Height = 105, VerticalAlignment = VerticalAlignment.Bottom };
        for (var i = 0; i < 32; i++)
        {
            var bar = new Border { Width = 14, Height = 12 + (i % 5) * 7, CornerRadius = new CornerRadius(5), Background = Brush("#8B9CFF"), VerticalAlignment = VerticalAlignment.Bottom };
            _bars.Add(bar); bars.Children.Add(bar);
        }
        card.Children.Add(bars);
        card.Children.Add(Help("Animated playback-style bars are included. True system-output loopback needs a signed virtual audio driver on macOS; this build does not pretend to capture system audio."));
        card.Children.Add(Button("Open album-art screensaver", () => new AlbumScreensaverWindow().Show()));
        _root.Children.Add(card);
    }

    private void BuildWeatherCalendar()
    {
        var card = Card("Weather & Nepali date");
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        row.Children.Add(_city);
        row.Children.Add(Button("Refresh", async () =>
        {
            try
            {
                var weather = await _features.GetWeatherAsync(_city.Text ?? "Kathmandu");
                var nepali = await _features.GetNepaliDateAsync(DateTime.Now);
                _status.Text = $"{weather.Location}: {weather.Temperature}, {weather.Condition}, wind {weather.Wind}\nBikram Sambat: {nepali.Date} • {nepali.Weekday}";
            }
            catch (Exception ex) { _status.Text = "Weather/calendar: " + ex.Message; }
        }));
        card.Children.Add(row);
        card.Children.Add(Help("Weather uses Open-Meteo. Nepali date uses Trisambat's published calendar data and needs an internet connection."));
        _root.Children.Add(card);
    }

    private void BuildScreenshotAndLocks()
    {
        var card = Card("Screenshot detection & file locks");
        card.Children.Add(Button("Start automatic screenshot detection", () =>
        {
            _features.StartScreenshotDetection();
            _status.Text = "Watching Desktop and Pictures for new screenshot files. Detection runs only while this window is open.";
        }));
        card.Children.Add(_file);
        card.Children.Add(Button("Check which process is locking this file", async () =>
        {
            try
            {
                var locks = await _features.FindFileLocksAsync(_file.Text ?? "");
                _status.Text = locks.Count == 0 ? "No open file handles found." : string.Join(Environment.NewLine, locks);
            }
            catch (Exception ex) { _status.Text = "File lock check: " + ex.Message; }
        }));
        card.Children.Add(Help("File-lock detection uses macOS lsof. Screenshot monitoring currently watches the standard Desktop and Pictures folders."));
        _root.Children.Add(card);
    }

    private void BuildHardwareAndPrivacy()
    {
        var card = Card("Brightness, Bluetooth & privacy");
        card.Children.Add(new TextBlock { Text = "Display brightness (0–100%)", Foreground = Brushes.White });
        card.Children.Add(_brightness);
        card.Children.Add(Button("Apply brightness", async () =>
        {
            try { await _features.SetBrightnessAsync(_brightness.Value); _status.Text = "Brightness changed."; }
            catch (Exception ex) { _status.Text = ex.Message; }
        }));
        card.Children.Add(Button("Read Bluetooth battery levels", async () =>
        {
            try
            {
                var values = await _features.GetBluetoothBatteryAsync();
                _status.Text = values.Count == 0 ? "No Bluetooth battery values were reported by macOS." : string.Join(Environment.NewLine, values);
            }
            catch (Exception ex) { _status.Text = "Bluetooth: " + ex.Message; }
        }));
        card.Children.Add(Help("Microphone and camera access indicators are controlled by macOS (orange/green status indicators). Third-party apps cannot reliably read a global live-use state through a supported public API. Open Privacy & Security to review app permissions."));
        card.Children.Add(Button("Open Microphone & Camera privacy settings", async () =>
        {
            try { await MacProcess.RunAsync("/usr/bin/open", "x-apple.systempreferences:com.apple.preference.security?Privacy_Camera"); }
            catch (Exception ex) { _status.Text = ex.Message; }
        }));
        card.Children.Add(Help("System-wide notification interception is restricted by macOS and has no supported public API for ordinary apps. Islet can send its own notifications but cannot safely read every app's notifications."));
        _root.Children.Add(card);
    }

    private void BuildIslandDemo()
    {
        var card = Card("Dynamic Island — animated and draggable");
        card.Children.Add(Button("Show floating animated island", () => new AnimatedIslandWindow().Show()));
        card.Children.Add(Help("Drag the floating island to reposition it. The compact and expanded modes animate between sizes."));
        _root.Children.Add(card);
    }

    private void AnimateBars()
    {
        _frame++;
        foreach (var bar in _bars)
            bar.Height = 12 + _random.Next(8, 84);
    }

    private static Border Heading(string title, string subtitle)
    {
        var panel = new StackPanel { Spacing = 5 };
        panel.Children.Add(new TextBlock { Text = title, FontSize = 26, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White });
        panel.Children.Add(new TextBlock { Text = subtitle, Foreground = Brush("#9AA6BA") });
        return new Border { Child = panel };
    }
    private static StackPanel Card(string title)
    {
        var panel = new StackPanel { Spacing = 12 };
        panel.Children.Add(new TextBlock { Text = title, FontSize = 16, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White });
        return new StackPanel { Spacing = 12, Children = { new Border { Background = Brush("#121722"), CornerRadius = new CornerRadius(18), Padding = new Thickness(18), Child = panel } } };
    }
    private static TextBlock Help(string text) => new() { Text = text, Foreground = Brush("#8995A9"), FontSize = 11, TextWrapping = TextWrapping.Wrap };
    private static Button Button(string label, Action action)
    {
        var button = new Button { Content = label, Background = Brush("#252D40"), Foreground = Brushes.White, Padding = new Thickness(14, 9) };
        button.Click += (_, _) => action(); return button;
    }
    private static Button Button(string label, Func<Task> action)
    {
        var button = new Button { Content = label, Background = Brush("#252D40"), Foreground = Brushes.White, Padding = new Thickness(14, 9) };
        button.Click += async (_, _) => await action(); return button;
    }
    private static IBrush Brush(string hex) => new SolidColorBrush(Color.Parse(hex));
}

public sealed class AnimatedIslandWindow : Window
{
    private readonly Border _pill;
    private readonly TextBlock _label;
    private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromMilliseconds(16) };
    private readonly AppSettings _settings = AppStore.Load(AppStore.SettingsPath, new AppSettings());
    private double _targetWidth = 300;
    private double _targetHeight = 68;
    private bool _expanded;
    private PixelPoint _dragOrigin;
    private PixelPoint _windowOrigin;

    public AnimatedIslandWindow()
    {
        Width = 300; Height = 68; CanResize = false; Topmost = true;
        SystemDecorations = SystemDecorations.None; ShowInTaskbar = false;
        Background = Brushes.Transparent; TransparencyLevelHint = new[] { WindowTransparencyLevel.Transparent };
        _label = new TextBlock { Text = "♫  ISLET  •  NOW PLAYING", Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        _pill = new Border { Background = Brush("#050609"), BorderBrush = Brush("#303849"), BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(32), Padding = new Thickness(22, 16), Child = _label };
        Content = _pill;
        if (_settings.IslandX >= 0 && _settings.IslandY >= 0)
            Position = new PixelPoint(_settings.IslandX, _settings.IslandY);
        else
            WindowStartupLocation = WindowStartupLocation.CenterScreen;
        PointerPressed += OnPressed;
        PointerMoved += OnMoved;
        PointerReleased += (_, _) =>
        {
            _settings.IslandX = Position.X;
            _settings.IslandY = Position.Y;
            AppStore.Save(AppStore.SettingsPath, _settings);
        };
        _pill.PointerPressed += (_, e) =>
        {
            _expanded = !_expanded;
            _targetWidth = _expanded ? 460 : 300;
            _targetHeight = _expanded ? 126 : 68;
            _label.Text = _expanded ? "♫  ISLET  •  PLAYING  •  CONTROLS  •  LYRICS" : "♫  ISLET  •  NOW PLAYING";
            _timer.Start();
            e.Handled = true;
        };
        _timer.Tick += (_, _) =>
        {
            Width += (_targetWidth - Width) * 0.24;
            Height += (_targetHeight - Height) * 0.24;
            if (Math.Abs(_targetWidth - Width) < 1 && Math.Abs(_targetHeight - Height) < 1)
            {
                Width = _targetWidth;
                Height = _targetHeight;
                _timer.Stop();
            }
        };
    }

    private void OnPressed(object? sender, PointerPressedEventArgs e)
    {
        _dragOrigin = e.GetPosition(this) is var p ? new PixelPoint((int)p.X, (int)p.Y) : default;
        _windowOrigin = Position;
    }
    private void OnMoved(object? sender, PointerEventArgs e)
    {
        if (!e.GetCurrentPoint(this).Properties.IsLeftButtonPressed) return;
        var p = e.GetPosition(this);
        Position = new PixelPoint(_windowOrigin.X + (int)p.X - _dragOrigin.X, _windowOrigin.Y + (int)p.Y - _dragOrigin.Y);
    }
    private static IBrush Brush(string hex) => new SolidColorBrush(Color.Parse(hex));
}

public sealed class AlbumScreensaverWindow : Window
{
    private readonly Image _cover = new() { Width = 360, Height = 360, Stretch = Stretch.UniformToFill, HorizontalAlignment = HorizontalAlignment.Center };
    private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromMilliseconds(120) };
    private readonly Random _random = new();
    private readonly StackPanel _bars = new() { Orientation = Orientation.Horizontal, Spacing = 5, HorizontalAlignment = HorizontalAlignment.Center };
    private async Task LoadCurrentArtworkAsync()
    {
        try
        {
            var track = await new MacMediaController().GetNowPlayingAsync();
            if (!track.HasTrack) return;
            var path = await new ArtworkService().FindAsync(track.Artist, track.Title);
            if (path != null && File.Exists(path)) _cover.Source = new Bitmap(path);
        }
        catch { /* The screensaver still works when no artwork is available. */ }
    }

    public AlbumScreensaverWindow()
    {
        Title = "Islet Screensaver";
        WindowState = WindowState.FullScreen;
        Background = new SolidColorBrush(Color.Parse("#050609"));
        var panel = new StackPanel { VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center, Spacing = 22 };
        panel.Children.Add(new TextBlock { Text = "ISLET", FontSize = 18, LetterSpacing = 7, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center });
        panel.Children.Add(_cover);
        panel.Children.Add(new TextBlock { Text = "Now Playing", FontSize = 32, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center });
        _ = LoadCurrentArtworkAsync();
        for (var i = 0; i < 42; i++) _bars.Children.Add(new Border { Width = 9, Height = 18, CornerRadius = new CornerRadius(5), Background = new SolidColorBrush(Color.Parse("#8B9CFF")), VerticalAlignment = VerticalAlignment.Bottom });
        panel.Children.Add(_bars);
        panel.Children.Add(new TextBlock { Text = "Press Escape to close", Foreground = Brushes.Gray, HorizontalAlignment = HorizontalAlignment.Center });
        Content = panel;
        KeyDown += (_, e) => { if (e.Key == Key.Escape) Close(); };
        _timer.Tick += (_, _) => { foreach (Border bar in _bars.Children) bar.Height = _random.Next(10, 100); };
        _timer.Start();
        Closed += (_, _) => _timer.Stop();
    }
}
