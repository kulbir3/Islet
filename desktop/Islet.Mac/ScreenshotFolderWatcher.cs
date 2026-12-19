using System.Diagnostics;

namespace Islet.Mac
{
    /// <summary>Tells when a screenshot is saved, so it can go on the shelf. macOS saves them to the Desktop unless told otherwise.</summary>
    public sealed class ScreenshotFolderWatcher : IDisposable
    {
        FileSystemWatcher? watcher;

        public event Action<string>? Taken;

        public void Start()
        {
            if (watcher != null)
                return;

            string folder = FolderSetting() ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Desktop");

            if (!Directory.Exists(folder))
                return;

            watcher = new FileSystemWatcher(folder) { EnableRaisingEvents = true };
            watcher.Renamed += (_, e) => Check(e.FullPath);
            watcher.Created += (_, e) => Check(e.FullPath);
        }

        public void Stop()
        {
            watcher?.Dispose();
            watcher = null;
        }

        public void Dispose() => Stop();

        /// <summary>
        /// The names macOS gives screenshots: "Screenshot 2026-12-19 at 10.15.30.png", and in older versions
        /// "Screen Shot ...". macOS first writes a hidden temporary file and renames it, which is why renames count too.
        /// </summary>
        public static bool LooksLikeScreenshot(string path)
        {
            string name = Path.GetFileName(path);
            string ext = Path.GetExtension(name).ToLowerInvariant();

            return !name.StartsWith('.')
                && (name.StartsWith("Screenshot", StringComparison.Ordinal) || name.StartsWith("Screen Shot", StringComparison.Ordinal))
                && ext is ".png" or ".jpg" or ".jpeg" or ".heic" or ".tiff";
        }

        void Check(string path)
        {
            if (LooksLikeScreenshot(path) && File.Exists(path))
                Taken?.Invoke(path);
        }

        static string? FolderSetting()
        {
            try
            {
                var info = new ProcessStartInfo("/usr/bin/defaults")
                {
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                info.ArgumentList.Add("read");
                info.ArgumentList.Add("com.apple.screencapture");
                info.ArgumentList.Add("location");

                using var process = Process.Start(info);
                string text = process?.StandardOutput.ReadToEnd().Trim() ?? "";
                process?.WaitForExit(2000);

                if (text.StartsWith('~'))
                    text = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), text[1..].TrimStart('/'));

                return text.Length > 0 && Directory.Exists(text) ? text : null;
            }
            catch
            {
                return null;
            }
        }
    }
}
