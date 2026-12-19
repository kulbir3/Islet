using System.Diagnostics;

namespace Islet.Mac.Services;

/// <summary>
/// Initial macOS media bridge. Uses AppleScript to control the Music app.
/// This is deliberately isolated so a future system-wide media-session
/// implementation can replace it without changing the UI.
/// </summary>
public sealed class MacMediaController
{
    public Task PlayPauseAsync() => RunMusicScriptAsync("tell application \"Music\" to playpause");
    public Task NextAsync() => RunMusicScriptAsync("tell application \"Music\" to next track");

    private static async Task RunMusicScriptAsync(string script)
    {
        if (!OperatingSystem.IsMacOS())
            throw new PlatformNotSupportedException("This media bridge is available on macOS only.");

        var start = new ProcessStartInfo
        {
            FileName = "/usr/bin/osascript",
            RedirectStandardError = true,
            RedirectStandardOutput = true,
            UseShellExecute = false
        };
        start.ArgumentList.Add("-e");
        start.ArgumentList.Add(script);

        using var process = Process.Start(start)
            ?? throw new InvalidOperationException("Could not start AppleScript.");

        var errorTask = process.StandardError.ReadToEndAsync();
        await process.WaitForExitAsync();
        var error = await errorTask;
        if (process.ExitCode != 0)
            throw new InvalidOperationException(string.IsNullOrWhiteSpace(error)
                ? "Apple Music did not accept the command."
                : error.Trim());
    }
}
