using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Platform.Storage;
using Avalonia.Threading;

namespace IsletDesktop;

/// <summary>A view and the small function that brings its moving parts (clock, progress, bars) up to date.</summary>
readonly record struct Built(Control View, Action? Update = null);

/// <summary>
/// The island: a borderless window at the top of the screen. It listens to the <see cref="IslandModel"/>,
/// draws whatever state it is in, and passes clicks, hover, scrolling and dropped files back.
/// </summary>
sealed class IslandWindow : Window
{
    readonly IslandModel model;
    readonly Border shell = new() { ClipToBounds = true };
    readonly DispatcherTimer ticker = new() { Interval = TimeSpan.FromMilliseconds(250) };
    readonly double notch = MacNative.NotchWidth();
    Action? update;
    string builtKey = "";
    CoverImage? paletteFor;
    Color accent = Colors.White;
    Color tint = Colors.Black;

    public IslandWindow(IslandModel model)
    {
        this.model = model;

        SystemDecorations = SystemDecorations.None;
        Topmost = true;
        ShowInTaskbar = false;
        ShowActivated = false;
        CanResize = false;
        Background = Brushes.Transparent;
        TransparencyLevelHint = new[] { WindowTransparencyLevel.Transparent };
        Content = shell;

        PointerEntered += (_, _) => model.Hover(true);
        PointerExited += (_, _) => model.Hover(false);
        PointerWheelChanged += (_, e) =>
        {
            if (model.Page == IslandPage.Now)
                model.ScrollVolume(e.Delta.Y);
        };

        DragDrop.SetAllowDrop(this, true);
        AddHandler(DragDrop.DragEnterEvent, (_, e) => { model.Reveal(IslandPage.Shelf, 8); e.DragEffects = DragDropEffects.Copy; });
        AddHandler(DragDrop.DragOverEvent, (_, e) => e.DragEffects = DragDropEffects.Copy);
        AddHandler(DragDrop.DropEvent, OnDrop);

        shell.ContextMenu = BuildMenu();

        model.Changed += () => Dispatcher.UIThread.Post(Render);
        ticker.Tick += (_, _) =>
        {
            model.Tick();
            update?.Invoke();
        };

        Opened += (_, _) =>
        {
            MacNative.FloatAboveMenuBar(TryGetPlatformHandle()?.Handle ?? IntPtr.Zero);
            ticker.Start();
            Render();
        };
    }

    void OnDrop(object? sender, DragEventArgs e)
    {
        var files = e.Data.GetFiles();

        if (files == null)
            return;

        model.Drop(files.Select(f => f.Path.LocalPath));
        e.Handled = true;
    }

    ContextMenu BuildMenu()
    {
        MenuItem Item(string header, Action click)
        {
            var item = new MenuItem { Header = header };
            item.Click += (_, _) => click();
            return item;
        }

        var timer = new MenuItem { Header = "Timer" };
        var presets = new List<Control>();
        foreach (int minutes in new[] { 5, 10, 15, 25, 45 })
            presets.Add(Item(minutes == 25 ? "Focus for 25 minutes" : $"{minutes} minutes", () => model.StartTimer(minutes, minutes == 25)));
        presets.Add(new Separator());
        presets.Add(Item("Cancel timer", () => model.Timer.Stop()));
        timer.ItemsSource = presets;

        return new ContextMenu
        {
            ItemsSource = new List<Control>
            {
                Item("Play / Pause", () => _ = model.PlayPauseAsync()),
                Item("Next song", () => _ = model.NextAsync()),
                Item("Previous song", () => _ = model.PreviousAsync()),
                new Separator(),
                timer,
                Item("File shelf", () => model.Reveal(IslandPage.Shelf)),
                Item("Clipboard history", () => model.Reveal(IslandPage.Clipboard, 10)),
                Item("Listening stats", () => model.Reveal(IslandPage.Stats, 10)),
                new Separator(),
                Item("Settings…", () => ((App)Application.Current!).ShowSettings()),
                Item("Quit Islet", () => (Application.Current!.ApplicationLifetime as Avalonia.Controls.ApplicationLifetimes.IClassicDesktopStyleApplicationLifetime)?.Shutdown())
            }
        };
    }

    // ---------- Drawing ----------

    AppSettings Settings => model.Settings;

    void Render()
    {
        if (!model.Visible)
        {
            if (IsVisible)
                Hide();

            return;
        }

        var (w, h) = model.Expanded
            ? IslandModel.ExpandedSize
            : IslandModel.CompactSize(model.Compact, Settings.MusicLook, Settings.IdleMode, notch);

        if (Math.Abs(Width - w) > 0.5 || Math.Abs(Height - h) > 0.5 || double.IsNaN(Width))
        {
            Width = w;
            Height = h;
        }

        Place(w);

        if (!IsVisible)
            Show();

        string key = BuildKey();

        if (key != builtKey)
        {
            builtKey = key;
            Rebuild(w, h);
        }

        update?.Invoke();
    }

    /// <summary>Top and centre of the main screen.</summary>
    void Place(double width)
    {
        var screen = Screens.Primary;

        if (screen == null)
            return;

        double scale = screen.Scaling;
        int x = screen.Bounds.X + (int)((screen.Bounds.Width - width * scale) / 2);
        var target = new PixelPoint(x, screen.Bounds.Y);

        if (Position != target)
            Position = target;
    }

    string BuildKey()
    {
        var t = model.Track;
        var s = Settings;

        return string.Join("|",
            model.Compact, model.Expanded, model.Page, t?.Title, t?.Artist, t?.Playing, t?.Artwork?.GetHashCode(),
            model.Lyrics?.Count, s.MusicLook, s.IdleMode, s.Theme, s.NepaliDate, s.ShowLyrics, s.ShelfEnabled,
            s.ClipboardHistoryEnabled, model.Hud?.Symbol, model.Hud?.Level != null, model.Shelf.Items.Count,
            model.Clipboard.Items.Count, model.Clipboard.Items.FirstOrDefault()?.Id, model.Timer.State, model.Timer.Focus,
            model.Weather?.Code);
    }

    void Rebuild(double w, double h)
    {
        UpdatePalette();

        var built = model.Expanded ? BuildExpanded() : BuildCompact(w, h);
        shell.Child = built.View;
        update = built.Update;

        double radius = model.Expanded ? 28 : Math.Min(14, h / 2);
        shell.CornerRadius = new CornerRadius(0, 0, radius, radius);
        shell.Background = ThemeBrush();
        shell.BorderThickness = new Thickness(0);
    }

    void UpdatePalette()
    {
        var cover = model.Track?.Artwork;

        if (ReferenceEquals(cover, paletteFor))
            return;

        paletteFor = cover;

        if (cover == null)
        {
            accent = Colors.White;
            tint = Colors.Black;
            return;
        }

        var (primary, _) = AlbumPalette.From(cover);
        accent = Color.FromRgb(primary.R, primary.G, primary.B);
        tint = Ui.Mix(primary, 0.32);
    }

    IBrush ThemeBrush() => Settings.Theme switch
    {
        IslandTheme.Graphite => new SolidColorBrush(Color.FromRgb(30, 30, 32)),
        IslandTheme.AlbumTint => new SolidColorBrush(tint),
        IslandTheme.Translucent => new SolidColorBrush(Color.FromArgb(205, 0, 0, 0)),
        IslandTheme.Glass => new SolidColorBrush(Color.FromArgb(150, 30, 32, 44)),
        _ => Brushes.Black
    };

    IBrush Accent => new SolidColorBrush(accent);

    // ---------- Closed ----------

    Built BuildCompact(double w, double h) => model.Compact switch
    {
        CompactKind.Music => CompactMusic(w, h),
        CompactKind.Timer => CompactTimer(),
        CompactKind.Message => CompactMessage(),
        _ => CompactIdle()
    };

    /// <summary>Content in the closed island: something at each end, and nothing in the middle where a notch is.</summary>
    Grid Ends(Control left, Control? right, double edge)
    {
        var grid = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"), Margin = new Thickness(edge, 0) };
        grid.Children.Add(left);
        Grid.SetColumn(left, 0);

        if (right != null)
        {
            right.HorizontalAlignment = HorizontalAlignment.Right;
            grid.Children.Add(right);
            Grid.SetColumn(right, 2);
        }

        return grid;
    }

    Built CompactMusic(double w, double h)
    {
        var track = model.Track!;
        var look = Settings.MusicLook;

        if (notch > 0 && look is MusicLook.Disc or MusicLook.Line)
            look = MusicLook.Pill;

        if (look == MusicLook.Disc)
        {
            var disc = Ui.Art(track.Artwork, 34, 17);
            disc.HorizontalAlignment = HorizontalAlignment.Center;
            disc.VerticalAlignment = VerticalAlignment.Center;
            return new Built(disc);
        }

        if (look == MusicLook.Line)
        {
            var fill = new Border { Background = Accent, HorizontalAlignment = HorizontalAlignment.Left, Width = 0 };
            var line = new Grid { Background = Ui.Faint };
            line.Children.Add(fill);

            return new Built(line, () =>
            {
                var t = model.Track;
                double f = t is { Duration.TotalSeconds: > 0 } ? Math.Clamp(t.PositionAt(DateTimeOffset.Now) / t.Duration, 0, 1) : 0;
                fill.Width = f * w;
            });
        }

        double art = look == MusicLook.Pill ? 20 : look == MusicLook.Small ? 16 : 14;
        double edge = look == MusicLook.Pill ? 14 : look == MusicLook.Small ? 10 : 8;

        var left = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        left.Children.Add(Ui.Art(track.Artwork, art, 5));

        if (notch <= 0 && look != MusicLook.Tiny)
        {
            var title = Ui.Text(track.Title, look == MusicLook.Pill ? 12 : 11, FontWeight.Medium);
            title.MaxWidth = look == MusicLook.Pill ? 120 : 70;
            left.Children.Add(title);
        }

        var (right, tick) = Trailing();
        var content = Ends(left, right, edge);
        content.Height = h;
        return new Built(content, tick);
    }

    /// <summary>Animated bars while music plays, or the time left on a timer, if one is running.</summary>
    (Control, Action) Trailing()
    {
        if (model.Timer.State != CountdownState.Idle)
        {
            var text = Ui.Text("", 11, FontWeight.Medium);
            return (text, () => TimerLabel(text));
        }

        var bars = Enumerable.Range(0, 4)
            .Select(_ => new Border { Width = 2.5, Height = 3, CornerRadius = new CornerRadius(1.25), Background = Accent, VerticalAlignment = VerticalAlignment.Center })
            .ToArray();
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 2, Height = 16, VerticalAlignment = VerticalAlignment.Center };

        foreach (var bar in bars)
            row.Children.Add(bar);

        return (row, () =>
        {
            double t = (DateTime.Now - DateTime.Today).TotalSeconds;
            bool playing = model.Track?.Playing == true;

            for (int i = 0; i < bars.Length; i++)
                bars[i].Height = playing ? 4 + 10 * Math.Abs(Math.Sin(t * (2.2 + i * 0.7) + i * 1.3)) : 3;
        });
    }

    void TimerLabel(TextBlock label)
    {
        var timer = model.Timer;
        label.Text = TimerText.Clock(timer.Remaining);
        bool flash = (int)(DateTime.Now.TimeOfDay.TotalSeconds * 2) % 2 == 0;
        label.Foreground = timer.State switch
        {
            CountdownState.Ringing => flash ? Brushes.Red : Brushes.White,
            CountdownState.Paused => Ui.Dim,
            _ => Accent
        };
    }

    Built CompactTimer()
    {
        var label = Ui.Text("", 12, FontWeight.Medium);
        var name = Ui.Text(model.Timer.Focus ? "Focus" : "Timer", 12, FontWeight.Medium, Ui.Dim);
        var content = Ends(name, label, 14);
        return new Built(content, () => TimerLabel(label));
    }

    Built CompactMessage()
    {
        var hud = model.Hud!;
        var left = Symbol(hud.Symbol, Accent);
        left.VerticalAlignment = VerticalAlignment.Center;

        Control right;

        if (hud.Level is double level)
        {
            var fill = new Border { Background = Accent, HorizontalAlignment = HorizontalAlignment.Left, Width = 60 * level, Height = 4, CornerRadius = new CornerRadius(2) };
            var track = new Grid { Width = 60, Height = 4, VerticalAlignment = VerticalAlignment.Center };
            track.Children.Add(new Border { Background = Ui.Faint, CornerRadius = new CornerRadius(2) });
            track.Children.Add(fill);

            var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
            row.Children.Add(track);
            row.Children.Add(Ui.Text(hud.Text, 11, FontWeight.Medium));
            right = row;
        }
        else
        {
            var text = Ui.Text(hud.Text, 11, FontWeight.Medium);
            text.MaxWidth = 130;
            right = text;
        }

        return new Built(Ends(left, right, 14));
    }

    /// <summary>The picture for a message: a speaker for volume, a simple mark for the rest.</summary>
    static Control Symbol(string symbol, IBrush brush) =>
        symbol.StartsWith("speaker", StringComparison.Ordinal)
            ? Ui.Icon(symbol.Contains("slash") ? "M3 9v6h4l5 5V4L7 9H3z" : "M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02z", 14, brush)
            : Ui.Text(symbol switch { "photo" => "▣", "doc.on.doc" => "❐", _ => "●" }, 13, FontWeight.Normal, brush);

    Built CompactIdle()
    {
        var label = Ui.Text("", 12, FontWeight.SemiBold);
        var extra = Ui.Text("", 11, FontWeight.Normal, Ui.Dim);
        var mode = Settings.IdleMode;

        void Refresh()
        {
            var now = DateTime.Now;
            label.Text = Clock(now);

            extra.Text = mode switch
            {
                IdleMode.Clock => DateText.IslandShort(now),
                IdleMode.ClockWeather when model.Weather is { } w => $"{Math.Round(w.Temperature)}°  {w.Description}",
                _ => ""
            };
        }

        Control content;

        if (notch > 0)
            content = Ends(label, mode is IdleMode.Clock or IdleMode.ClockWeather ? extra : null, 14);
        else
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            row.Children.Add(label);

            if (mode is IdleMode.Clock or IdleMode.ClockWeather)
                row.Children.Add(extra);

            content = row;
        }

        return new Built(content, Refresh);
    }

    string Clock(DateTime now) => now.ToString(Settings.Use24HourClock ? "HH:mm" : "h:mm");

    // ---------- Open ----------

    Built BuildExpanded()
    {
        var built = model.Page switch
        {
            IslandPage.Timer => Pages.Timer(model, Accent),
            IslandPage.Shelf => Pages.Shelf(model),
            IslandPage.Clipboard => Pages.Clipboard(model),
            IslandPage.Stats => Pages.Stats(model),
            _ => model.Track != null ? Pages.Now(model, Accent) : Pages.Idle(model, Clock)
        };

        var grid = new Grid
        {
            RowDefinitions = new RowDefinitions("*,Auto"),
            Margin = new Thickness(20, notch > 0 ? 38 : 14, 20, 8)
        };
        grid.Children.Add(built.View);
        Grid.SetRow(built.View, 0);

        var tabs = Tabs();
        grid.Children.Add(tabs);
        Grid.SetRow(tabs, 1);

        return new Built(grid, built.Update);
    }

    Control Tabs()
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 6, 0, 0) };

        void Add(IslandPage page, string name)
        {
            bool on = model.Page == page;
            var tab = new Border
            {
                Padding = new Thickness(10, 4),
                CornerRadius = new CornerRadius(10),
                Background = on ? Ui.Chip : Brushes.Transparent,
                Cursor = new Cursor(StandardCursorType.Hand),
                Child = Ui.Text(name, 11, FontWeight.Medium, on ? Ui.White : Ui.Dim)
            };
            tab.Tapped += (_, _) => model.SetPage(page);
            row.Children.Add(tab);
        }

        Add(IslandPage.Now, model.Track != null ? "Now" : "Clock");
        Add(IslandPage.Timer, "Timer");

        if (Settings.ShelfEnabled)
            Add(IslandPage.Shelf, "Shelf");

        if (Settings.ClipboardHistoryEnabled)
            Add(IslandPage.Clipboard, "Clipboard");

        Add(IslandPage.Stats, "Stats");
        return row;
    }
}
