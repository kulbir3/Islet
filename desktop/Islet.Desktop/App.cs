using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Media.Imaging;
using Avalonia.Styling;
using Avalonia.Themes.Fluent;

namespace IsletDesktop;

public sealed class App : Application
{
    IslandModel? model;
    IslandWindow? island;

    public override void Initialize()
    {
        Styles.Add(new FluentTheme());
        RequestedThemeVariant = ThemeVariant.Dark;
    }

    public override void OnFrameworkInitializationCompleted()
    {
        if (ApplicationLifetime is IClassicDesktopStyleApplicationLifetime desktop)
        {
            // Closing a window never quits: Islet lives in the menu bar
            desktop.ShutdownMode = ShutdownMode.OnExplicitShutdown;

            model = new IslandModel();
            model.Start();

            island = new IslandWindow(model);
            island.Show();

            SetUpTrayIcon(desktop);
            desktop.Exit += (_, _) => model.Dispose();
        }

        base.OnFrameworkInitializationCompleted();
    }

    void SetUpTrayIcon(IClassicDesktopStyleApplicationLifetime desktop)
    {
        var menu = new NativeMenu();

        var timers = new NativeMenu();
        foreach (int minutes in new[] { 5, 10, 15, 25, 45 })
        {
            var item = new NativeMenuItem(minutes == 25 ? "Focus for 25 minutes" : $"{minutes} minutes");
            item.Click += (_, _) => model!.StartTimer(minutes, focus: minutes == 25);
            timers.Add(item);
        }
        menu.Add(new NativeMenuItem("Timer") { Menu = timers });

        menu.Add(Item("File Shelf", () => model!.Reveal(Islet.Mac.IslandPage.Shelf)));
        menu.Add(Item("Clipboard History", () => model!.Reveal(Islet.Mac.IslandPage.Clipboard, 10)));
        menu.Add(Item("Listening Stats", () => model!.Reveal(Islet.Mac.IslandPage.Stats, 10)));
        menu.Add(new NativeMenuItemSeparator());
        menu.Add(Item("Settings…", ShowSettings));
        menu.Add(new NativeMenuItemSeparator());
        menu.Add(Item("Quit Islet", () => desktop.Shutdown()));

        var icon = new TrayIcon
        {
            Icon = new WindowIcon(new Bitmap(new MemoryStream(TrayGlyph.Png()))),
            ToolTipText = "Islet",
            Menu = menu
        };

        TrayIcon.SetIcons(this, new TrayIcons { icon });
    }

    static NativeMenuItem Item(string header, Action click)
    {
        var item = new NativeMenuItem(header);
        item.Click += (_, _) => click();
        return item;
    }

    SettingsWindow? settings;

    public void ShowSettings()
    {
        if (settings == null)
        {
            settings = new SettingsWindow(model!);
            settings.Closed += (_, _) => settings = null;
            settings.Show();
        }

        settings.Activate();
    }
}

/// <summary>A small pill and dot for the menu bar, drawn here so the app needs no image files.</summary>
static class TrayGlyph
{
    public static byte[] Png()
    {
        const int size = 44;
        var pixels = new byte[size * size * 4];

        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                // A pill across the middle, with a dot at its left
                bool pill = y is >= 14 and < 30 && x is >= 4 and < 40 && InPill(x, y);
                bool dot = (x - 12) * (x - 12) + (y - 22) * (y - 22) < 25;
                int i = (y * size + x) * 4;

                if (pill && !dot)
                    pixels[i + 3] = 255;
            }
        }

        return new CoverImage(size, size, pixels).ToPng();
    }

    static bool InPill(int x, int y)
    {
        // Round the ends: the pill is 16 high, so its ends are circles of radius 8
        if (x < 12) return (x - 12) * (x - 12) + (y - 22) * (y - 22) <= 64;
        if (x >= 32) return (x - 31) * (x - 31) + (y - 22) * (y - 22) <= 64;
        return true;
    }
}
