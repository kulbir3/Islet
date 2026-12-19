using System.Diagnostics;
using System.Net.Http;
using System.Text.Json;

namespace Islet.Mac.Services;

public sealed record WeatherSnapshot(string Location, string Temperature, string Condition, string Wind);
public sealed record NepaliDateSnapshot(string Date, string Weekday);

public sealed class MacFeatureService : IDisposable
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(8) };
    private FileSystemWatcher? _desktopWatcher;
    private FileSystemWatcher? _picturesWatcher;
    public event Action<string>? ScreenshotDetected;

    public void StartScreenshotDetection()
    {
        if (!OperatingSystem.IsMacOS()) return;
        _desktopWatcher ??= Watch(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory));
        var pictures = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Pictures");
        _picturesWatcher ??= Watch(pictures);
    }

    private FileSystemWatcher? Watch(string path)
    {
        if (!Directory.Exists(path)) return null;
        var watcher = new FileSystemWatcher(path)
        {
            IncludeSubdirectories = false,
            NotifyFilter = NotifyFilters.FileName | NotifyFilters.CreationTime,
            EnableRaisingEvents = true
        };
        watcher.Created += (_, e) =>
        {
            var ext = Path.GetExtension(e.FullPath);
            var name = Path.GetFileName(e.FullPath);
            if (new[] { ".png", ".jpg", ".jpeg", ".heic", ".tiff" }.Contains(ext, StringComparer.OrdinalIgnoreCase)
                && (name.Contains("screenshot", StringComparison.OrdinalIgnoreCase)
                    || name.Contains("screen shot", StringComparison.OrdinalIgnoreCase)
                    || name.Contains("截屏", StringComparison.OrdinalIgnoreCase)))
                ScreenshotDetected?.Invoke(e.FullPath);
        };
        return watcher;
    }

    public async Task<IReadOnlyList<string>> FindFileLocksAsync(string path)
    {
        if (string.IsNullOrWhiteSpace(path) || !File.Exists(path))
            throw new FileNotFoundException("Choose an existing file first.", path);
        try
        {
            var output = await MacProcess.RunAsync("/usr/sbin/lsof", "-n", "--", path);
            return output.Split('\n', StringSplitOptions.RemoveEmptyEntries).Skip(1).Take(30).ToArray();
        }
        catch (InvalidOperationException)
        {
            return Array.Empty<string>();
        }
    }

    public async Task<IReadOnlyList<string>> GetBluetoothBatteryAsync()
    {
        var json = await MacProcess.RunAsync("/usr/sbin/system_profiler", "-json", "SPBluetoothDataType");
        using var doc = JsonDocument.Parse(json);
        var results = new List<string>();
        Walk(doc.RootElement, results);
        return results.Distinct().Take(30).ToArray();
    }

    private static void Walk(JsonElement element, List<string> results, string device = "")
    {
        if (element.ValueKind == JsonValueKind.Object)
        {
            var name = device;
            if (element.TryGetProperty("_name", out var n) && n.ValueKind == JsonValueKind.String)
                name = n.GetString() ?? device;
            foreach (var property in element.EnumerateObject())
            {
                if (property.Name.Contains("battery", StringComparison.OrdinalIgnoreCase)
                    && property.Value.ValueKind is JsonValueKind.String or JsonValueKind.Number)
                    results.Add($"{name}: {property.Value}");
                else Walk(property.Value, results, name);
            }
        }
        else if (element.ValueKind == JsonValueKind.Array)
            foreach (var item in element.EnumerateArray()) Walk(item, results, device);
    }

    public async Task SetBrightnessAsync(double value)
    {
        var binary = new[] { "/opt/homebrew/bin/brightness", "/usr/local/bin/brightness" }
            .FirstOrDefault(File.Exists);
        if (binary is null)
            throw new InvalidOperationException("Brightness control needs the optional 'brightness' command. Install it with: brew install brightness");
        await MacProcess.RunAsync(binary, Math.Clamp(value, 0, 1).ToString("0.00", System.Globalization.CultureInfo.InvariantCulture));
    }

    public async Task<WeatherSnapshot> GetWeatherAsync(string city)
    {
        var geoUrl = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=" + Uri.EscapeDataString(city);
        using var geo = JsonDocument.Parse(await Http.GetStringAsync(geoUrl));
        var first = geo.RootElement.GetProperty("results").EnumerateArray().FirstOrDefault();
        if (first.ValueKind == JsonValueKind.Undefined) throw new InvalidOperationException("Location not found.");
        var lat = first.GetProperty("latitude").GetDouble();
        var lon = first.GetProperty("longitude").GetDouble();
        var place = first.GetProperty("name").GetString() ?? city;
        var url = $"https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}&current=temperature_2m,weather_code,wind_speed_10m";
        using var weather = JsonDocument.Parse(await Http.GetStringAsync(url));
        var current = weather.RootElement.GetProperty("current");
        var code = current.GetProperty("weather_code").GetInt32();
        return new WeatherSnapshot(place,
            $"{current.GetProperty("temperature_2m").GetDouble():0.#} °C",
            WeatherText(code),
            $"{current.GetProperty("wind_speed_10m").GetDouble():0.#} km/h");
    }

    public async Task<NepaliDateSnapshot> GetNepaliDateAsync(DateTime date)
    {
        var url = $"https://trisambat.com/api/v1/ad/{date:yyyy/MM}.json";
        using var doc = JsonDocument.Parse(await Http.GetStringAsync(url));
        if (!doc.RootElement.TryGetProperty("days", out var days))
            throw new InvalidOperationException("Nepali calendar response was not recognized.");
        foreach (var day in days.EnumerateArray())
        {
            if (day.TryGetProperty("ad", out var ad) && ad.ValueKind == JsonValueKind.String
                && ad.GetString() == date.ToString("yyyy-MM-dd")
                && day.TryGetProperty("bs", out var bs))
            {
                var bsDate = bs.ValueKind == JsonValueKind.String ? bs.GetString()! : bs.ToString();
                if (bs.ValueKind == JsonValueKind.Object
                    && bs.TryGetProperty("year", out var year)
                    && bs.TryGetProperty("month", out var month)
                    && bs.TryGetProperty("day", out var dayNumber))
                    bsDate = $"{year.GetInt32():0000}-{month.GetInt32():00}-{dayNumber.GetInt32():00}";
                var weekday = day.TryGetProperty("weekday", out var wd) ? wd.ToString()
                    : day.TryGetProperty("weekday_en", out var wdEn) ? wdEn.ToString()
                    : date.ToString("dddd");
                return new NepaliDateSnapshot(bsDate, weekday);
            }
        }
        throw new InvalidOperationException("This date is outside the calendar data range.");
    }

    private static string WeatherText(int code) => code switch
    {
        0 => "Clear sky", 1 or 2 => "Mostly clear", 3 => "Cloudy",
        45 or 48 => "Fog", 51 or 53 or 55 => "Drizzle",
        61 or 63 or 65 => "Rain", 71 or 73 or 75 => "Snow",
        80 or 81 or 82 => "Rain showers", 95 or 96 or 99 => "Thunderstorm",
        _ => "Current conditions"
    };

    public void Dispose()
    {
        _desktopWatcher?.Dispose();
        _picturesWatcher?.Dispose();
    }
}
