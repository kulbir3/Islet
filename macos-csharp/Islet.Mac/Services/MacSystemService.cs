namespace Islet.Mac.Services;

public sealed record SystemSnapshot(
    string MacOSVersion,
    string Model,
    string Processor,
    string Memory,
    string Storage,
    string Battery,
    string Uptime);

public sealed class MacSystemService
{
    public async Task<SystemSnapshot> GetSnapshotAsync()
    {
        if (!OperatingSystem.IsMacOS())
            throw new PlatformNotSupportedException("System details are available on macOS.");

        var version = await Safe("/usr/bin/sw_vers", "-productVersion");
        var model = await Safe("/usr/sbin/sysctl", "-n", "hw.model");
        var processor = await Safe("/usr/sbin/sysctl", "-n", "machdep.cpu.brand_string");
        var memory = await Safe("/usr/sbin/sysctl", "-n", "hw.memsize");
        var disk = await Safe("/bin/df", "-h", "/");
        var battery = await Safe("/usr/bin/pmset", "-g", "batt");
        var uptime = await Safe("/usr/bin/uptime");

        var totalMemory = long.TryParse(memory, out var bytes)
            ? $"{bytes / 1024d / 1024d / 1024d:0} GB"
            : "Unavailable";
        var storage = disk.Split('\n', StringSplitOptions.RemoveEmptyEntries).LastOrDefault() ?? "Unavailable";
        var batteryLine = battery.Split('\n', StringSplitOptions.RemoveEmptyEntries).LastOrDefault() ?? "Unavailable";

        return new SystemSnapshot(
            string.IsNullOrWhiteSpace(version) ? "Unknown" : version,
            string.IsNullOrWhiteSpace(model) ? "Mac" : model,
            string.IsNullOrWhiteSpace(processor) ? "Apple Silicon / Intel" : processor,
            totalMemory,
            storage,
            batteryLine.Replace("Now drawing from", "Power source:"),
            uptime);
    }

    private static async Task<string> Safe(string executable, params string[] args)
    {
        try { return await MacProcess.RunAsync(executable, args); }
        catch { return "Unavailable"; }
    }
}
