using System.Diagnostics;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;

namespace IsletDesktop;

/// <summary>The island's pages when it is open.</summary>
static class Pages
{
    // ---------- Now playing ----------

    public static Built Now(IslandModel model, IBrush accent)
    {
        var track = model.Track!;

        var title = Ui.Text(track.Title, 16, FontWeight.SemiBold);
        var artist = Ui.Text(track.Artist, 13, FontWeight.Normal, Ui.Dim);
        var names = new StackPanel { Spacing = 3, VerticalAlignment = VerticalAlignment.Center };
        names.Children.Add(title);
        names.Children.Add(artist);

        var top = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 14 };
        top.Children.Add(Ui.Art(track.Artwork, 56, 12));
        top.Children.Add(names);

        var lyric = new TextBlock
        {
            FontSize = 14,
            FontWeight = FontWeight.SemiBold,
            Foreground = accent,
            TextAlignment = TextAlignment.Center,
            TextWrapping = TextWrapping.Wrap,
            MaxLines = 2,
            Height = 36,
            VerticalAlignment = VerticalAlignment.Center
        };

        var fill = new Border { Background = accent, Height = 5, CornerRadius = new CornerRadius(2.5), HorizontalAlignment = HorizontalAlignment.Left };
        var bar = new Grid { Height = 16, Background = Brushes.Transparent };
        bar.Children.Add(new Border { Background = Ui.Faint, Height = 5, CornerRadius = new CornerRadius(2.5), VerticalAlignment = VerticalAlignment.Center });
        fill.VerticalAlignment = VerticalAlignment.Center;
        bar.Children.Add(fill);
        bar.PointerPressed += (_, e) =>
        {
            double width = bar.Bounds.Width;

            if (width > 0 && track.Duration > TimeSpan.Zero)
                _ = model.SeekAsync(track.Duration * Math.Clamp(e.GetPosition(bar).X / width, 0, 1));
        };

        var elapsed = Ui.Text("0:00", 11, FontWeight.Normal, Ui.Dim);
        var total = Ui.Text(Clock(track.Duration), 11, FontWeight.Normal, Ui.Dim);
        elapsed.Width = 34;
        elapsed.TextAlignment = TextAlignment.Right;
        total.Width = 34;

        var progress = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"), ColumnSpacing = 8 };
        progress.Children.Add(elapsed);
        progress.Children.Add(bar);
        progress.Children.Add(total);
        Grid.SetColumn(elapsed, 0);
        Grid.SetColumn(bar, 1);
        Grid.SetColumn(total, 2);

        var playPause = Ui.IconButton(track.Playing ? Ui.PausePath : Ui.PlayPath, 24, () => _ = model.PlayPauseAsync(), 48);
        var controls = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 22, HorizontalAlignment = HorizontalAlignment.Center };
        controls.Children.Add(Ui.IconButton(Ui.PreviousPath, 18, () => _ = model.PreviousAsync()));
        controls.Children.Add(playPause);
        controls.Children.Add(Ui.IconButton(Ui.NextPath, 18, () => _ = model.NextAsync()));

        var column = new StackPanel { Spacing = 4 };
        column.Children.Add(top);
        column.Children.Add(lyric);
        column.Children.Add(progress);
        column.Children.Add(controls);

        return new Built(column, () =>
        {
            var t = model.Track;

            if (t == null)
                return;

            var now = DateTimeOffset.Now;
            var position = t.PositionAt(now);
            double f = t.Duration > TimeSpan.Zero ? Math.Clamp(position / t.Duration, 0, 1) : 0;

            elapsed.Text = Clock(position);
            fill.Width = Math.Max(0, bar.Bounds.Width * f);
            lyric.Text = model.LyricText(now);
        });
    }

    static string Clock(TimeSpan time)
    {
        int s = Math.Max(0, (int)time.TotalSeconds);
        return $"{s / 60}:{s % 60:00}";
    }

    // ---------- Clock when nothing plays ----------

    public static Built Idle(IslandModel model, Func<DateTime, string> clock)
    {
        var time = Ui.Text("", 48, FontWeight.Light);
        time.HorizontalAlignment = HorizontalAlignment.Center;
        var date = Ui.Text("", 13, FontWeight.Normal, Ui.Dim);
        date.HorizontalAlignment = HorizontalAlignment.Center;
        var weather = Ui.Text("", 13, FontWeight.Normal, Ui.Dim);
        weather.HorizontalAlignment = HorizontalAlignment.Center;

        var column = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
        column.Children.Add(time);
        column.Children.Add(date);
        column.Children.Add(weather);

        return new Built(column, () =>
        {
            var now = DateTime.Now;
            time.Text = clock(now);
            date.Text = DateText.IslandLong(now);
            weather.Text = model.Weather is { } w ? $"{Math.Round(w.Temperature)}°{(model.Settings.UseFahrenheit ? "F" : "C")}  {w.Description}" : "";
        });
    }

    // ---------- Timer and focus ----------

    public static Built Timer(IslandModel model, IBrush accent)
    {
        var timer = model.Timer;

        if (timer.State == CountdownState.Idle)
            return TimerSetup(model, accent);

        var remaining = Ui.Text("", 18, FontWeight.SemiBold);
        remaining.HorizontalAlignment = HorizontalAlignment.Center;

        var track = new Avalonia.Controls.Shapes.Ellipse { Width = 92, Height = 92, Stroke = Ui.Faint, StrokeThickness = 6 };
        var arc = new Avalonia.Controls.Shapes.Arc
        {
            Width = 92,
            Height = 92,
            Stroke = accent,
            StrokeThickness = 6,
            StartAngle = -90,
            SweepAngle = 360,
            StrokeLineCap = PenLineCap.Round
        };

        var ring = new Grid { Width = 92, Height = 92 };
        ring.Children.Add(track);
        ring.Children.Add(arc);
        ring.Children.Add(remaining);

        var buttons = new StackPanel { Spacing = 8, VerticalAlignment = VerticalAlignment.Center };

        if (timer.State == CountdownState.Running)
            buttons.Children.Add(Ui.Button("Pause", timer.Pause));

        if (timer.State == CountdownState.Paused)
            buttons.Children.Add(Ui.Button("Resume", timer.Resume));

        if (timer.State != CountdownState.Ringing)
            buttons.Children.Add(Ui.Button("+1 min", () => timer.AddTime(TimeSpan.FromMinutes(1))));

        buttons.Children.Add(Ui.Button(timer.State == CountdownState.Ringing ? "Dismiss" : "Cancel", timer.Stop));

        var title = Ui.Text(timer.State == CountdownState.Ringing ? "Time's up" : timer.Focus ? "Focus" : "Timer", 15, FontWeight.SemiBold);

        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 26, HorizontalAlignment = HorizontalAlignment.Center };
        row.Children.Add(ring);
        row.Children.Add(buttons);

        var column = new StackPanel { Spacing = 8 };
        column.Children.Add(title);
        column.Children.Add(row);

        return new Built(column, () =>
        {
            remaining.Text = TimerText.Clock(timer.Remaining);
            arc.SweepAngle = timer.State == CountdownState.Ringing ? 359.9 : Math.Max(0.1, 360 * timer.Fraction);
            arc.Stroke = timer.State == CountdownState.Ringing ? Brushes.Red : accent;
        });
    }

    static Built TimerSetup(IslandModel model, IBrush accent)
    {
        var presets = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Center };

        foreach (int minutes in new[] { 5, 10, 15, 25, 45 })
        {
            bool focus = minutes == 25;
            presets.Children.Add(Ui.Button(focus ? "Focus 25" : $"{minutes}m", () => model.StartTimer(minutes, focus),
                foreground: focus ? accent : Ui.White));
        }

        int custom = 20;
        var amount = Ui.Text($"{custom} min", 14, FontWeight.Medium);
        amount.MinWidth = 64;
        amount.TextAlignment = TextAlignment.Center;

        var custom_row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10, HorizontalAlignment = HorizontalAlignment.Center };
        custom_row.Children.Add(Ui.Button("−", () => { custom = Math.Max(1, custom - 5); amount.Text = $"{custom} min"; }));
        custom_row.Children.Add(amount);
        custom_row.Children.Add(Ui.Button("+", () => { custom = Math.Min(240, custom + 5); amount.Text = $"{custom} min"; }));
        custom_row.Children.Add(Ui.Button("Start", () => model.StartTimer(custom), background: accent, foreground: Brushes.Black));

        var column = new StackPanel { Spacing = 16, VerticalAlignment = VerticalAlignment.Center };
        column.Children.Add(Ui.Text("Timer", 15, FontWeight.SemiBold));
        column.Children.Add(presets);
        column.Children.Add(custom_row);
        return new Built(column);
    }

    // ---------- File shelf ----------

    public static Built Shelf(IslandModel model)
    {
        var column = new StackPanel { Spacing = 8 };

        var header = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        header.Children.Add(Ui.Text("File shelf", 15, FontWeight.SemiBold));

        if (model.Shelf.Items.Count > 0)
        {
            var clear = Ui.Button("Clear", model.Shelf.Clear, height: 24, size: 11);
            header.Children.Add(clear);
            Grid.SetColumn(clear, 1);
        }

        column.Children.Add(header);

        if (model.Shelf.Items.Count == 0)
        {
            column.Children.Add(new Border
            {
                Height = 96,
                CornerRadius = new CornerRadius(12),
                BorderBrush = Ui.Faint,
                BorderThickness = new Thickness(1),
                Child = Centered(Ui.Text("Drop files here to keep them for later", 13, FontWeight.Normal, Ui.Dim))
            });
            return new Built(column);
        }

        var chips = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10 };

        foreach (string path in model.Shelf.Items)
            chips.Children.Add(Chip(model, path));

        column.Children.Add(new ScrollViewer
        {
            HorizontalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Auto,
            VerticalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Disabled,
            Content = chips
        });

        return new Built(column);
    }

    static Control Centered(Control child)
    {
        child.HorizontalAlignment = HorizontalAlignment.Center;
        child.VerticalAlignment = VerticalAlignment.Center;
        return child;
    }

    static Border Chip(IslandModel model, string path)
    {
        string ext = System.IO.Path.GetExtension(path).TrimStart('.').ToUpperInvariant();

        var badge = new Border
        {
            Width = 44,
            Height = 44,
            CornerRadius = new CornerRadius(9),
            Background = Ui.Chip,
            Child = Centered(Ui.Text(ext.Length > 0 ? (ext.Length > 4 ? ext[..4] : ext) : "FILE", 11, FontWeight.Bold))
        };

        var name = Ui.Text(System.IO.Path.GetFileName(path), 10, FontWeight.Normal, Ui.Dim);
        name.TextWrapping = TextWrapping.Wrap;
        name.MaxLines = 2;
        name.TextAlignment = TextAlignment.Center;
        name.Width = 70;

        var stack = new StackPanel { Spacing = 5 };
        stack.Children.Add(badge);
        stack.Children.Add(name);

        var chip = new Border
        {
            Width = 80,
            Padding = new Thickness(5),
            CornerRadius = new CornerRadius(10),
            Background = Ui.Faint,
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = stack
        };
        ToolTip.SetTip(chip, path);

        // A click shows the file in Finder: macOS can't be asked to start a drag from a window that isn't active
        chip.Tapped += (_, _) => Run("/usr/bin/open", "-R", path);

        var remove = new MenuItem { Header = "Remove from shelf" };
        remove.Click += (_, _) => model.Shelf.Remove(path);
        var open = new MenuItem { Header = "Open" };
        open.Click += (_, _) => Run("/usr/bin/open", path);
        chip.ContextMenu = new ContextMenu { ItemsSource = new[] { open, remove } };

        return chip;
    }

    static void Run(string tool, params string[] args)
    {
        try
        {
            var info = new ProcessStartInfo(tool) { UseShellExecute = false };

            foreach (string a in args)
                info.ArgumentList.Add(a);

            Process.Start(info);
        }
        catch
        {
        }
    }

    // ---------- Clipboard history ----------

    public static Built Clipboard(IslandModel model)
    {
        var search = new TextBox { Watermark = "Search what you copied", FontSize = 12, Height = 30 };
        var list = new StackPanel { Spacing = 4 };

        void Fill()
        {
            list.Children.Clear();
            var found = model.Clipboard.Search(search.Text).Take(30).ToList();

            if (found.Count == 0)
            {
                list.Children.Add(Ui.Text(search.Text is { Length: > 0 } ? "No matches" : "Text you copy shows up here", 13, FontWeight.Normal, Ui.Dim));
                return;
            }

            foreach (var entry in found)
                list.Children.Add(ClipRow(model, entry));
        }

        search.TextChanged += (_, _) => Fill();
        Fill();

        var column = new DockPanel();
        DockPanel.SetDock(search, Dock.Top);
        column.Children.Add(search);
        column.Children.Add(new ScrollViewer
        {
            Margin = new Thickness(0, 8, 0, 0),
            VerticalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Auto,
            Content = list
        });

        return new Built(column);
    }

    static Border ClipRow(IslandModel model, ClipboardEntry entry)
    {
        string text = string.Join(" ", entry.Text.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries));

        var label = Ui.Text(text, 12);
        label.MaxLines = 1;

        var row = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*") };
        var pin = Ui.Text(entry.Pinned ? "★" : "", 11, FontWeight.Normal, Ui.Dim);
        pin.Margin = new Thickness(0, 0, 6, 0);
        row.Children.Add(pin);
        row.Children.Add(label);
        Grid.SetColumn(label, 1);

        var border = new Border
        {
            Padding = new Thickness(10, 6),
            CornerRadius = new CornerRadius(8),
            Background = Ui.Faint,
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = row
        };
        border.Tapped += (_, _) => model.CopyBack(entry);

        var pinItem = new MenuItem { Header = entry.Pinned ? "Unpin" : "Pin" };
        pinItem.Click += (_, _) => model.Clipboard.SetPinned(entry.Id, !entry.Pinned);
        var delete = new MenuItem { Header = "Delete" };
        delete.Click += (_, _) => model.Clipboard.Remove(entry.Id);
        border.ContextMenu = new ContextMenu { ItemsSource = new[] { pinItem, delete } };
        return border;
    }

    // ---------- Listening stats ----------

    public static Built Stats(IslandModel model)
    {
        var today = DateTime.Today;
        var week = model.Stats.Period(today.AddDays(-6), today);

        var column = new StackPanel { Spacing = 6 };
        column.Children.Add(Ui.Text("Last 7 days", 15, FontWeight.SemiBold));

        if (week.Total.TotalMinutes < 1)
        {
            column.Children.Add(Ui.Text("Play something in Spotify or Music and it shows up here.", 13, FontWeight.Normal, Ui.Dim));
            return new Built(column);
        }

        column.Children.Add(Ui.Text($"{ListeningStats.Duration(week.Total)} of music · {week.Plays} plays", 13, FontWeight.Normal, Ui.Dim));

        var lists = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 18, Margin = new Thickness(0, 6, 0, 0) };
        var songs = RankList("Top songs", week.Songs);
        var artists = RankList("Top artists", week.Artists);
        lists.Children.Add(songs);
        lists.Children.Add(artists);
        Grid.SetColumn(artists, 1);
        column.Children.Add(lists);
        return new Built(column);
    }

    static StackPanel RankList(string title, IReadOnlyList<Ranked> items)
    {
        var list = new StackPanel { Spacing = 3 };
        list.Children.Add(Ui.Text(title, 11, FontWeight.SemiBold, Ui.Dim));

        for (int i = 0; i < Math.Min(5, items.Count); i++)
            list.Children.Add(Ui.Text($"{i + 1}  {items[i].Name}", 12));

        return list;
    }
}
