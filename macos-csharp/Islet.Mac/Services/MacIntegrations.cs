using System.Diagnostics;

namespace Islet.Mac.Services;

public sealed class MacIntegrations
{
    public async Task<string> ReadClipboardAsync() =>
        await MacProcess.RunAsync("/usr/bin/pbpaste");

    public async Task WriteClipboardAsync(string text)
    {
        if (!OperatingSystem.IsMacOS()) throw new PlatformNotSupportedException();
        var info = new ProcessStartInfo("/usr/bin/pbcopy")
        {
            RedirectStandardInput = true, UseShellExecute = false, CreateNoWindow = true
        };
        using var process = Process.Start(info) ?? throw new InvalidOperationException("Could not access clipboard.");
        await process.StandardInput.WriteAsync(text);
        process.StandardInput.Close();
        await process.WaitForExitAsync();
    }

    public Task NotifyAsync(string title, string message) =>
        MacProcess.AppleScriptAsync($"display notification {AppleQuote(message)} with title {AppleQuote(title)}");

    public void ConfigureLoginItem(bool enabled)
    {
        if (!OperatingSystem.IsMacOS()) return;
        var folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
            "Library", "LaunchAgents");
        var file = Path.Combine(folder, "com.islet.mac.plist");
        if (!enabled) { if (File.Exists(file)) File.Delete(file); return; }
        Directory.CreateDirectory(folder);
        var executable = Environment.ProcessPath ?? "";
        var arguments = new List<string> { executable };
        if (Path.GetFileNameWithoutExtension(executable).Equals("dotnet", StringComparison.OrdinalIgnoreCase))
        {
            var assembly = System.Reflection.Assembly.GetEntryAssembly()?.Location;
            if (!string.IsNullOrWhiteSpace(assembly)) arguments.Add(assembly);
        }
        var programArguments = string.Join("", arguments.Select(x =>
            $"<string>{System.Security.SecurityElement.Escape(x)}</string>"));
        var plist = $"""
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0"><dict>
            <key>Label</key><string>com.islet.mac</string>
            <key>ProgramArguments</key><array>{programArguments}</array>
            <key>RunAtLoad</key><true/>
            </dict></plist>
            """;
        File.WriteAllText(file, plist);
    }

    private static string AppleQuote(string value) =>
        "\"" + value.Replace("\\", "\\\\").Replace("\"", "\\\"").Replace("\n", " ") + "\"";
}