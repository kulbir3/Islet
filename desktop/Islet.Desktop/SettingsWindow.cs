using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;

namespace IsletDesktop;

/// <summary>The settings, saved as soon as one changes.</summary>
sealed class SettingsWindow : Window
{
    readonly IslandModel model;
    readonly AppSettings s = AppSettings.Current;
    readonly StackPanel list = new() { Spacing = 10, Margin = new Thickness(22) };

    public SettingsWindow(IslandModel model)
    {
        this.model = model;

        Title = "Islet Settings";
        Width = 440;
        Height = 640;
        CanResize = false;
        WindowStartupLocation = WindowStartupLocation.CenterScreen;
        Content = new ScrollViewer { Content = list };

        Heading("The island");
        Choice("Theme", Enum.GetValues<IslandTheme>(), s.Theme, v => s.Theme = v);
        Choice("While music plays", Enum.GetValues<MusicLook>(), s.MusicLook, v => s.MusicLook = v);
        Choice("When nothing plays", Enum.GetValues<IdleMode>(), s.IdleMode, v => s.IdleMode = v);
        Choice("Nepali date", Enum.GetValues<NepaliDateStyle>(), s.NepaliDate, v => s.NepaliDate = v);
        Toggle("Show synced lyrics", s.ShowLyrics, v => s.ShowLyrics = v);
        Toggle("Scroll over the island to change the volume", s.ScrollVolumeEnabled, v => s.ScrollVolumeEnabled = v);
        Toggle("24-hour clock", s.Use24HourClock, v => s.Use24HourClock = v);
        Note("On a Mac with a notch the island grows out of the notch, so the disc and line views use the pill there.");

        Heading("Weather");
        WeatherRow();
        Toggle("Use Fahrenheit", s.UseFahrenheit, v => { s.UseFahrenheit = v; _ = model.RefreshWeatherAsync(); });

        Heading("File shelf");
        Toggle("Drop files on the island to keep them for later", s.ShelfEnabled, v => s.ShelfEnabled = v);
        Toggle("Put new screenshots on the shelf", s.CatchScreenshots, v => s.CatchScreenshots = v);

        Heading("Clipboard history");
        Toggle("Remember what I copy", s.ClipboardHistoryEnabled, v => s.ClipboardHistoryEnabled = v);
        Choice("Keep it for", new[] { 24, 72, 168, 336, 720 }, s.ClipboardRetentionHours, v => s.ClipboardRetentionHours = v,
            h => h switch { 24 => "1 day", 72 => "3 days", 168 => "1 week", 336 => "2 weeks", _ => "1 month" });
        Note("Pinned entries stay. What password managers copy is never kept. Saved encrypted, with a key in your keychain.");

        Heading("Timer");
        Toggle("Play a sound when a timer ends", s.TimerSound, v => s.TimerSound = v);

        Heading("General");
        Toggle("Launch at login", LaunchAtLogin.IsEnabled(), v =>
            LaunchAtLogin.Set(v, Environment.ProcessPath ?? "/Applications/Islet.app/Contents/MacOS/Islet"));
    }

    void Heading(string text)
    {
        var heading = Ui.Text(text, 15, FontWeight.SemiBold);
        heading.Margin = new Thickness(0, 12, 0, 0);
        list.Children.Add(heading);
    }

    void Note(string text)
    {
        var note = Ui.Text(text, 11, FontWeight.Normal, Ui.Dim);
        note.TextWrapping = TextWrapping.Wrap;
        list.Children.Add(note);
    }

    void Toggle(string label, bool value, Action<bool> set)
    {
        var box = new CheckBox { Content = label, IsChecked = value };
        box.IsCheckedChanged += (_, _) =>
        {
            set(box.IsChecked == true);
            s.Save();
        };
        list.Children.Add(box);
    }

    void Choice<T>(string label, IEnumerable<T> options, T current, Action<T> set, Func<T, string>? name = null) where T : notnull
    {
        var items = options.ToList();
        var box = new ComboBox
        {
            ItemsSource = items.Select(o => name?.Invoke(o) ?? o.ToString() ?? "").ToList(),
            SelectedIndex = items.IndexOf(current),
            MinWidth = 170
        };
        box.SelectionChanged += (_, _) =>
        {
            if (box.SelectedIndex < 0)
                return;

            set(items[box.SelectedIndex]);
            s.Save();
        };

        var row = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        row.Children.Add(Ui.Text(label, 13));
        row.Children.Add(box);
        Grid.SetColumn(box, 1);
        list.Children.Add(row);
    }

    void WeatherRow()
    {
        var city = new TextBox { Text = s.WeatherCity, Watermark = "City", MinWidth = 170 };
        var status = Ui.Text("", 11, FontWeight.Normal, Ui.Dim);

        var find = Ui.Button("Set", async () =>
        {
            status.Text = "Looking…";
            var place = await WeatherService.GeocodeAsync(city.Text ?? "");

            if (place is not { } found)
            {
                status.Text = "Couldn't find that city";
                return;
            }

            s.WeatherCity = found.Name;
            s.WeatherLatitude = found.Latitude;
            s.WeatherLongitude = found.Longitude;
            s.Save();
            status.Text = found.Name;
            await model.RefreshWeatherAsync();
        }, height: 28, size: 12);

        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        row.Children.Add(city);
        row.Children.Add(find);
        list.Children.Add(row);
        list.Children.Add(status);
    }
}
