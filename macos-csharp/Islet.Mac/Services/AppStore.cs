using System.Text.Json;

namespace Islet.Mac.Services;

public sealed class AppSettings
{
    public bool ShowIsland { get; set; } = true;
    public bool StartAtLogin { get; set; }
    public bool ClipboardHistory { get; set; } = true;
    public bool Notifications { get; set; } = true;
    public bool SaveListeningStats { get; set; } = true;
    public string Accent { get; set; } = "#8B9CFF";
    public string Theme { get; set; } = "Midnight";
    public int IslandX { get; set; } = -1;
    public int IslandY { get; set; } = -1;
}

public sealed class ListeningEntry
{
    public string Title { get; set; } = "";
    public string Artist { get; set; } = "";
    public string Album { get; set; } = "";
    public DateTime StartedAt { get; set; }
    public int Seconds { get; set; }
    public int Plays { get; set; }
}

public sealed class ClipboardEntry
{
    public string Text { get; set; } = "";
    public DateTime CopiedAt { get; set; }
}

public static class AppStore
{
    public static string Root { get; } = OperatingSystem.IsMacOS()
        ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
            "Library", "Application Support", "Islet")
        : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Islet");
    private static readonly JsonSerializerOptions JsonOptions = new() { WriteIndented = true };

    public static string Shelf => Path.Combine(Root, "Shelf");
    public static string StatsPath => Path.Combine(Root, "listening.json");
    public static string ClipboardPath => Path.Combine(Root, "clipboard.json");
    public static string SettingsPath => Path.Combine(Root, "settings.json");

    static AppStore() { Directory.CreateDirectory(Root); Directory.CreateDirectory(Shelf); }

    public static T Load<T>(string path, T fallback)
    {
        try { return File.Exists(path) ? JsonSerializer.Deserialize<T>(File.ReadAllText(path)) ?? fallback : fallback; }
        catch { return fallback; }
    }

    public static void Save<T>(string path, T value)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        var temp = path + ".tmp";
        File.WriteAllText(temp, JsonSerializer.Serialize(value, JsonOptions));
        File.Move(temp, path, true);
    }
}