using System.Diagnostics;

namespace Islet.Mac.Services;

internal static class MacProcess
{
    public static async Task<string> RunAsync(string executable, params string[] args)
    {
        if (!OperatingSystem.IsMacOS())
            throw new PlatformNotSupportedException("This integration requires macOS.");

        var info = new ProcessStartInfo(executable)
        {
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            UseShellExecute = false,
            CreateNoWindow = true
        };
        foreach (var arg in args) info.ArgumentList.Add(arg);

        using var process = Process.Start(info)
            ?? throw new InvalidOperationException($"Could not start {executable}.");
        var output = process.StandardOutput.ReadToEndAsync();
        var error = process.StandardError.ReadToEndAsync();
        await process.WaitForExitAsync();
        var result = await output;
        var problem = await error;
        if (process.ExitCode != 0)
            throw new InvalidOperationException(string.IsNullOrWhiteSpace(problem)
                ? $"{Path.GetFileName(executable)} exited with code {process.ExitCode}."
                : problem.Trim());
        return result.Trim();
    }

    public static Task<string> AppleScriptAsync(string script) =>
        RunAsync("/usr/bin/osascript", "-e", script);

    public static Task<string> ShellToolAsync(string tool, string value) =>
        RunAsync(tool, value);
}