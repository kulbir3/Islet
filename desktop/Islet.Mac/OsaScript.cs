using System.Diagnostics;

namespace Islet.Mac
{
    /// <summary>Runs AppleScript through /usr/bin/osascript. The first call that touches Spotify or Music makes macOS ask for permission (Automation).</summary>
    public static class OsaScript
    {
        const string Tool = "/usr/bin/osascript";

        /// <summary>What the script returned, or null if it failed or took longer than the timeout.</summary>
        public static async Task<string?> RunAsync(string script, int timeoutMs = 4000)
        {
            var info = new ProcessStartInfo(Tool)
            {
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
                CreateNoWindow = true
            };
            info.ArgumentList.Add("-e");
            info.ArgumentList.Add(script);

            try
            {
                using var process = Process.Start(info);

                if (process == null)
                    return null;

                var output = process.StandardOutput.ReadToEndAsync();
                var errors = process.StandardError.ReadToEndAsync();
                using var limit = new CancellationTokenSource(timeoutMs);

                try
                {
                    await process.WaitForExitAsync(limit.Token);
                }
                catch (OperationCanceledException)
                {
                    try { process.Kill(true); } catch { }
                    return null;
                }

                _ = await errors;
                return process.ExitCode == 0 ? (await output).TrimEnd('\r', '\n') : null;
            }
            catch
            {
                // Not on a Mac, or osascript can't start
                return null;
            }
        }
    }
}
